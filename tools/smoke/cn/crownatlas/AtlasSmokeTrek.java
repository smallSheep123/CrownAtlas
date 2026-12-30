package cn.crownatlas;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.concurrent.CompletableFuture;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stats;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import static cn.crownatlas.AtlasSmoke.*;
import static java.lang.Math.*;

/** Walk from the fresh spawn to the bow of the moored merchant ship.
 * Only forward input may move the player. Each picture is taken after
 * braking in place, with no camera placement or vehicle transitions. */
final class AtlasSmokeTrek {
    private record Step(double x,double z,String shot,float yaw,float pitch){}
    private static final int PHOTOS=25;
    private final ArrayList<Step> plan=new ArrayList<>();
    private final ServerPlayer owner;
    private final int cm,jumpStart;
    private final float hp;
    private final long start;
    private Vec3 serverLast,clientLast;
    private double travelled,maxClientStep,maxServerStep;
    private int current,stand,stillFrames,captures,stuck,wet,blocked,offFoot;
    private boolean crossed,aboard;
    private boolean render;
    private final Frames all=new Frames(),leg=new Frames();
    private long previousFrame,tickStart;
    private final Frames ticks=new Frames();
    // Time spent between Forge START and END, excluding server pacing sleep.
    void tick(boolean start){
        if(start)tickStart=System.nanoTime();
        else if(tickStart!=0){ticks.add(System.nanoTime()-tickStart);tickStart=0;}
    }
    private static final class Frames {
        // Millisecond histogram only. No allocations or file access per frame.
        private final int[] buckets=new int[1002];
        private int n,longFrames;
        private long elapsed,worst;
        void add(long ns){
            n++;elapsed+=ns;worst=max(worst,ns);
            int ms=(int)min(1001,(ns+500000)/1000000);
            buckets[ms]++;
            if(ns>100000000L)longFrames++;
        }
        private int percentile(double share){
            int limit=(int)ceil(n*share);
            for(int i=0;i<buckets.length;i++)if((limit-=buckets[i])<=0)return i;
            return 1001;
        }
        void report(String label){
            if(n==0)return;
            log("TREK_FRAMES to="+label+" frames="+n+" seconds="+elapsed/1e9+" fps="+round(n*1e10/elapsed)/10.0+
                    " p50ms="+percentile(.5)+" p95ms="+percentile(.95)+" p99ms="+percentile(.99)+
                    " maxMs="+round(worst/1e5)/10.0+" over100ms="+longFrames);
            java.util.Arrays.fill(buckets,0);n=longFrames=0;elapsed=worst=0;
        }
    }
    private CompletableFuture<String> image;
    private Path output;

    AtlasSmokeTrek(ServerPlayer p){
        owner=p;
        var level=p.serverLevel();
        var here=p.position();
        check(hypot(here.x-.5,here.z-64.5)<.25&&p.onGround(),"fresh spawn "+here);
        check(p.gameMode.getGameModeForPlayer()==GameType.ADVENTURE&&!p.isPassenger()&&!p.getAbilities().flying,
                "invalid walking start");
        hp=p.getHealth();
        cm=p.getStats().getValue(Stats.CUSTOM.get(Stats.WALK_ONE_CM));
        jumpStart=p.getStats().getValue(Stats.CUSTOM.get(Stats.JUMP));
        start=level.getGameTime();
        serverLast=here;
        level.setDayTime(40L);
        level.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(true,level.getServer());
        at(0,64,"start",180,1);
        at(0,19,"inn",90,-5);
        at(0,0,"east",-90,3);
        road(0,3);
        at(800,38,"reed",-90,0);
        road(3,158);
        at(2170,38,"white",-90,1);
        at(2266,38,"sail",-90,-3);
        at(2315,38,"quay",-51,-10);
        at(2328,38,"fork",-56.31f,0);
        at(2339,38,null,0,0);
        // Port-local (u,v): follow the T-head to (-27,169),
        // along the pier to (-27,186), then up the middle gangway file.
        at(2339,65,"rig",-54,-24);
        at(2356,65,"gangway",0,16);
        at(2356,74,"deck",-90,6);
        // Follow the aisle beside the sailcloth, passing inside the lamp at (-35,199).
        at(2367,74,null,0,0);
        at(2372,77,"bow",-130,3);
        check(plan.stream().map(Step::shot).filter(java.util.Objects::nonNull).distinct().count()==PHOTOS,
                "trek photo anchors changed");
        log("TREK_START anchors="+plan.size()+" xyz="+here+" tick="+start);
    }
    private void at(double x,double z,String shot,float yaw,float pitch){
        plan.add(new Step(x+.5,z+.5,shot,yaw,pitch));
    }
    private void road(int a,int b){
        var g=Atlas.graph;
        var here=g.towns.get(a).gate(0);
        var end=g.towns.get(b).gate(2);
        at(here.x(),here.z(),a==0?"village":null,-90,2);
        boolean following=false;
        for(var l:g.legs){
            if(!following){
                if(l.offset()!=0||!l.a().equals(here)||l.b().x()<=here.x())continue;
                following=true;
            }
            check(l.a().equals(here),"east road changed "+a);
            here=l.b();
            int x=(int)round(here.x());
            if(x==386){at(387,10,"note",180,2);continue;}
            if(x==1186){at(1186,44,"mile",0,3);continue;}
            if(x==1204){at(here.x(),here.z(),"timber",-90,-10);continue;}
            if(x==1610){at(here.x(),here.z(),"snag",-39,8);continue;}
            var caption=switch(x){
                case 220 -> "lane";
                case 506 -> "bend";
                case 635 -> "reedgate";
                case 932 -> "bridge";
                case 1071 -> "toll";
                case 1454 -> "hill";
                case 1783 -> "valley";
                case 1986 -> "coast";
                default -> null;
            };
            at(here.x(),here.z(),caption,-90,2);
            if(here.equals(end))return;
        }
        throw new IllegalStateException("unreachable gate "+b);
    }
    // Integrated-server thread only. Never move the player here.
    void record(ServerPlayer p){
        if(p!=owner)return;
        if(p.getAbilities().flying||p.isPassenger()||p.gameMode.getGameModeForPlayer()!=GameType.ADVENTURE)offFoot++;
        double step=serverLast.subtract(p.position()).horizontalDistance();
        maxServerStep=max(maxServerStep,step);travelled+=step;serverLast=p.position();
        if(p.onGround()&&abs(p.getY()-67)<.06&&abs(p.getX()-2356.5)<.8){
            if(p.getZ()>=70&&p.getZ()<73&&p.getBlockStateOn().is(Blocks.STRIPPED_SPRUCE_LOG))crossed=true;
            if(crossed&&abs(p.getZ()-74.5)<.5&&p.getBlockStateOn().is(Blocks.STRIPPED_OAK_LOG))aboard=true;
        }
        if(p.isInWaterOrBubble())wet++;
        if(p.level().getBlockCollisions(p,p.getBoundingBox().deflate(.015)).iterator().hasNext())blocked++;
    }
    int arrive(ServerPlayer p){
        int walked=p.getStats().getValue(Stats.CUSTOM.get(Stats.WALK_ONE_CM))-cm;
        int jumps=p.getStats().getValue(Stats.CUSTOM.get(Stats.JUMP))-jumpStart;
        log("TREK_SERVER samples="+ticks.n+" p50ms="+ticks.percentile(.5)+" p95ms="+ticks.percentile(.95)+
                " p99ms="+ticks.percentile(.99)+" maxMs="+round(ticks.worst/1e5)/10.0+" over100ms="+ticks.longFrames);
        var here=p.position();
        var level=p.serverLevel();
        level.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(false,level.getServer());
        boolean bow=p.onGround()&&abs(here.y-67)<.06&&hypot(here.x-2372.5,here.z-77.5)<.47
                &&p.getBlockStateOn().is(Blocks.OAK_PLANKS);
        boolean pass=p==owner&&crossed&&aboard&&bow&&p.getHealth()>=hp&&offFoot==0&&wet==0&&blocked==0&&
                jumps==0&&ticks.n>0&&maxClientStep<1&&walked>200000&&travelled>2400&&travelled<2600&&captures==PHOTOS;
        log("TREK_DECK gangway="+crossed+" deck="+aboard+" bow="+bow);
        log("TREK pass="+pass+" distance="+travelled+" walkCm="+walked+" ticks="+(level.getGameTime()-start)+
            " end="+here+" hp="+p.getHealth()+" wet="+wet+" blocked="+blocked+" offFoot="+offFoot+
            " clientStep="+maxClientStep+" serverStep="+maxServerStep+" jumps="+jumps+" pictures="+captures);
        check(pass,"incomplete walk to merchant bow");
        return captures;
    }
    // Client thread only. Pause at a few landmarks to look at the road.
    boolean drive(Minecraft mc) throws IOException {
        var p=mc.player;
        check(mc.screen==null&&p!=null&&!p.isPassenger()&&!p.getAbilities().flying,"walking interrupted");
        mc.options.hideGui=true;
        var at=p.position();
        double delta=clientLast==null?0:at.subtract(clientLast).horizontalDistance();
        maxClientStep=max(maxClientStep,delta);clientLast=at;
        mc.options.keyUp.setDown(false);
        mc.options.keyJump.setDown(false);
        var step=plan.get(current);
        var dx=step.x-at.x;var dz=step.z-at.z;
        if(stand>0||hypot(dx,dz)<(step.shot==null?.48:.35)){
            stuck=0;
            if(step.shot==null){current++;return false;}
            p.setYRot(step.yaw);p.setYHeadRot(step.yaw);p.setXRot(step.pitch);
            check(++stand<600,"camera did not settle at "+step.shot);
            if(stand<(current==0?95:24)||stillFrames<4||!p.onGround()||delta>.01)return false;
            check(hypot(dx,dz)<.85,"missed trek stop "+step.shot+" at "+at);
            if(image==null){render=true;return false;}
            if(!image.isDone())return false;
            String message=image.join();
            check(Files.isRegularFile(output,LinkOption.NOFOLLOW_LINKS)&&Files.size(output)>100,
                    "missing trek photo "+output+" "+message);
            captures++;
            leg.report(step.shot);
            if(step.shot.equals("bow"))all.report("all");
            log("TREK_VIEW name="+step.shot+" xyz="+at+" day="+mc.level.getDayTime()+" frame="+captures);
            current++;stand=stillFrames=0;image=null;
            return current==plan.size();
        }
        stuck=delta<.01?stuck+1:0;
        check(stuck<64,"stalled at "+at+" heading to "+step);
        float yaw=(float)toDegrees(atan2(-dx,dz));
        p.setYRot(yaw);p.setYHeadRot(yaw);
        p.setXRot("deck".equals(step.shot)?16:4);
        mc.options.keyUp.setDown(true);
        return false;
    }
    void render(Minecraft mc){
        if(stand>0)stillFrames++;
        // Exclude standing and the screenshot saves.
        // Count long intervals while travelling, including a stalled frame.
        if(stand==0&&mc.options.keyUp.isDown()){
            long now=System.nanoTime();
            if(previousFrame!=0){
                long duration=now-previousFrame;
                leg.add(duration);all.add(duration);
            }
            previousFrame=now;
        }else previousFrame=0;
        if(!render)return;
        var folder=mc.gameDirectory.toPath().resolve("screenshots").toAbsolutePath().normalize();
        check(!Files.isSymbolicLink(folder),"redirected trek photos");
        output=folder.resolve("atlas-trek_"+plan.get(current).shot+".png");
        check(Files.notExists(output),"duplicate trek photo");
        var next=new CompletableFuture<String>();
        image=next;render=false;
        Screenshot.grab(mc.gameDirectory,output.getFileName().toString(),mc.getMainRenderTarget(),
                msg->next.complete(msg.getString()));
    }
}
