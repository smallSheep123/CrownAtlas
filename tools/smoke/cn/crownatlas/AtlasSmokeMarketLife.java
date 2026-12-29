package cn.crownatlas;

import cn.crownatlas.AtlasSmokeViews.View;
import java.util.HashSet;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import static cn.crownatlas.AtlasSmoke.*;
import static cn.crownatlas.MarketLife.Job.*;
import static cn.crownatlas.Wayfarer.Activity.*;
import static net.minecraft.world.level.block.Blocks.*;
import static java.lang.Math.*;

/** Workday in a single throwaway world. Observe regular schedules through
 * loaded entities, including the transition from the square to the gate.
 * A real shop interaction must be accepted before its release is checked. */
@Mod.EventBusSubscriber(modid="crownatlas",value=Dist.CLIENT)
public final class AtlasSmokeMarketLife {
    private static volatile Tour active;
    @SubscribeEvent
    public static void stopped(net.minecraftforge.event.server.ServerStoppedEvent event){
        var prior=active;
        if(prior!=null&&prior.level.getServer()==event.getServer())active=null;
    }
    static void visit(ServerPlayer p,View v){
        if(!v.name().contains("_redlife_")){active=null;return;}
        if(active==null)active=new Tour(p);
        var t=active;
        if(t.failure!=null)throw t.failure;
        check(t.stop==null||t.stop.done,"incomplete city observation");
        t.stop=new Stop(v.name());
    }
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void sample(TickEvent.ServerTickEvent e){
        var t=active;
        if(t==null||t.failure!=null||t.stop==null||e.phase!=TickEvent.Phase.END||t.level.getServer()!=e.getServer())return;
        try{t.watch();}catch(RuntimeException failure){t.failure=failure;}
    }
    static boolean ready(Minecraft mc,View v){
        var t=active;
        if(t==null||!t.stop.name.equals(v.name()))return true;
        var s=t.stop;
        if(t.failure!=null)throw t.failure;
        if(!(mc.level.getEntity(s.body) instanceof Wayfarer mob)||!mob.identity().equals(s.job.id))return false;
        var to=mob.position().add(0,1.1,0).subtract(mc.player.getEyePosition());
        mc.player.setYRot((float)toDegrees(atan2(-to.x,to.z)));
        mc.player.setYHeadRot(mc.player.getYRot());
        mc.player.setXRot((float)-toDegrees(atan2(to.y,to.horizontalDistance())));
        if(!s.voice(mc,mob))return false;
        if(s.job==SMITH&&s.atBench&&!t.requested&&mc.player.distanceToSqr(mob)<7.84&&
                mc.hitResult instanceof EntityHitResult target&&target.getEntity()==mob&&mc.player.hasLineOfSight(mob)){
            t.requested=true;
            check(mc.gameMode.interact(mc.player,mob,InteractionHand.MAIN_HAND).consumesAction(),"smith refused");
            mc.player.swing(InteractionHand.MAIN_HAND);
        }
        if(!s.done)return false;
        if(t.named.add(s.job)){
            String name=mob.line("name").getString();
            check(t.names.add(name),"duplicate worker name "+name);
            for(String key:new String[]{"name","title","question","greet","talk","rain","night"})
                check(!mob.line(key).getString().startsWith("journey."),"missing "+s.job+" "+key);
        }
        return true;
    }
    // This hook runs before AtlasSmoke's normal !live() screen guard.
    static boolean dialogue(Minecraft mc,View view){
        var t=active;
        if(t==null||!view.name().equals("sky_redlife_smith"))return false;
        if(t.failure!=null)throw t.failure;
        if(!(mc.screen instanceof TravellerClient.Conversation ui))return false;
        check(t.requested&&mc.level.getEntity(t.stop.body) instanceof Wayfarer actor&&
                actor.line("name").getString().equals(ui.getTitle().getString()),"wrong worker dialogue");
        if(t.accepted>=8)check(MarketVoice.current()==null,"work sound during conversation");
        if(t.accepted>=8&&!t.asked){
            click(ui,SMITH.stem+".question");
            t.asked=true;t.answerAt=t.accepted;
        }
        if(t.asked&&!t.released&&t.accepted>=t.answerAt+24){
            t.released=true;
            click(ui,"stop");
        }
        return true;
    }
    private static void click(TravellerClient.Conversation ui,String key){
        String text=TravellerClient.text(key).getString();
        for(var child:ui.children())if(child instanceof TravellerClient.Reply b&&b.getMessage().getString().equals(text)){
            int x=b.getX()+b.getWidth()/2,y=b.getY()+b.getHeight()/2;
            check(b.visible&&b.active&&ui.mouseClicked(x,y,0),"disabled "+key);
            ui.mouseReleased(x,y,0);return;
        }
        throw new IllegalStateException("missing "+key);
    }

    private static final class Stop {
        final String name,kind;
        final MarketLife.Job job;
        volatile boolean done,atBench;
        volatile int body=-1;
        int ticks,held,heardAt=-1;
        boolean voice(Minecraft mc,Wayfarer mob){
            if(!kind.equals("smith")&&!kind.equals("arrow")&&!kind.equals("cloth")&&!kind.equals("ink")){
                if(done&&(mc.level.isRaining()||kind.equals("watch")||kind.equals("closed")))
                    check(MarketVoice.current()==null,"sound after closing "+kind);
                return true;
            }
            if(heardAt<0){
                var hit=MarketVoice.last();
                var playing=MarketVoice.current();
                if(hit==null||playing==null||hit.actor()!=body||hit.job()!=job)return false;
                check(MarketVoice.beat(job,hit.age())&&hit.height()==1&&hit.volume()>0,"wrong work cue");
                boolean audible=mc.getSoundManager().isActive(playing);
                log("MARKET_SOUND stop="+kind+" hit="+hit+" file="+playing.getLocation()+" live="+audible);
                heardAt=mob.tickCount;
            }
            return mob.tickCount-heardAt>=6;
        }
        Stop(String name){
            this.name=name;kind=name.substring(name.lastIndexOf('_')+1);
            job=switch(kind){
                case "gate","watch" -> WATCH;
                case "load","home","back","closed" -> PORTER;
                case "smith" -> SMITH;
                case "arrow" -> FLETCHER;
                case "cloth" -> TAILOR;
                case "book","ink" -> SCRIBE;
                default -> throw new IllegalArgumentException(name);
            };
        }
    }
    private static final class Person {
        final UUID uuid;
        int body=-1,seen=-1,arrivals,stuck;
        Vec3 last;
        double walk;
        Person(ServerLevel level,String key){uuid=Wayfarer.stableId(level,key);}
        void note(Wayfarer actor,int now){
            check(seen!=now&&uuid.equals(actor.getUUID())&&actor.isAlive()&&!actor.isInWaterOrBubble(),"identity or water");
            if(seen!=now-1){
                check(body!=actor.getId(),"old body resurrected");
                arrivals++;body=actor.getId();stuck=0;
            }else{
                check(body==actor.getId(),"worker swapped in view");
                var d=actor.position().subtract(last);
                double step=d.horizontalDistance();
                check(step<.45&&abs(d.y)<.75,"street jump "+last+" by "+d);
                stuck=actor.activity()==WALK&&step<.01?stuck+1:0;
                check(stuck<80,"stuck "+actor.identity()+" at "+last);
                walk+=step;
            }
            last=actor.position();seen=now;
        }
    }
    private static final class Tour {
        final ServerLevel level;
        final ServerPlayer player;
        final Person[] people=new Person[MarketLife.Job.values().length];
        final HashSet<MarketLife.Job> named=new HashSet<>();
        final HashSet<String> names=new HashSet<>();
        volatile Stop stop;
        volatile RuntimeException failure;
        volatile boolean requested,asked,released;
        volatile int accepted;
        int answerAt,tick,peak,exits;
        boolean loaded,returned,parked;
        Vec3 heldAt,porterAt;
        Tour(ServerPlayer p){
            player=p;level=p.serverLevel();
            for(var j:MarketLife.Job.values())people[j.ordinal()]=new Person(level,j.id);
        }
        static boolean working(Wayfarer mob,double x,double y,double z,Direction facing){
            return mob.activity()==WORK&&mob.distanceToSqr(x,y,z)<.8
                    &&abs(Mth.wrapDegrees(mob.getYRot()-facing.toYRot()))<=8;
        }
        BlockState fixture(int x,int y,int z,Block expected){
            var c=level.getChunkSource().getChunkNow(x>>4,z>>4);
            check(c!=null,"missing market chunk "+x+","+z);
            var state=c.getBlockState(new BlockPos(x,y,z));
            check(state.is(expected),"wrong market fixture "+x+","+y+","+z+" got "+state);
            return state;
        }
        void watch(){
            tick++;
            var s=stop;
            check(++s.ticks<1550,"market timeout "+s.kind+" at "+people[s.job.ordinal()].last+" talk="+accepted);
            Wayfarer target=null;
            int count=0;
            for(var e:level.getAllEntities())if(e instanceof Wayfarer mob){
                var duty=MarketLife.job(mob.identity());
                if(duty==null)continue;
                count++;
                var who=people[duty.ordinal()];
                who.note(mob,tick);
                check(level.getEntity(who.uuid)==mob,"duplicate UUID");
                if(s.ticks>3)check(player.distanceToSqr(mob)<101*101,"unretired worker");
                if(duty==s.job)target=mob;
                if(duty==PORTER&&mob.activity()==WALK){
                    if(mob.hauling())loaded=true;
                    else if(loaded)returned=true;
                }
                if(duty==PORTER&&s.kind.equals("back")&&s.body<0){
                    check(parked&&porterAt.distanceTo(mob.position())<.2,"lost porter position");
                }
            }
            for(var who:people)if(who.seen==tick-1)exits++;
            peak=max(peak,count);
            check(count<=6&&level.getForcedChunks().isEmpty(),"market budget");
            if(s.done)return;
            var track=people[s.job.ordinal()];
            if(s.ticks%200==0)log("MARKET_TRACE stop="+s.kind+" at="+track.last+" live="+count+
                    " action="+(target==null?"absent":target.activity())+" walked="+track.walk);
            if(target==null){check(s.body<0&&s.ticks<380,"missing "+s.kind);return;}
            if(s.body<0)s.body=target.getId();
            check(s.body==target.getId(),"replaced target");
            var a=target;
            var action=a.activity();
            if(!a.getMainHandItem().is(s.job.prop(action)))throw new IllegalStateException("wrong prop "+s.kind+" "+action);
            switch(s.kind){
                case "gate" -> {
                    if(action!=WALK||a.getZ()>-1381)return;
                    check(track.walk>10&&count==1,"gate crowd or short patrol");
                }
                case "load" -> {
                    if(action!=WALK||!a.hauling()||a.getZ()>-1508)return;
                    fixture(-41,159,-1510,RAW_COPPER_BLOCK);
                }
                case "smith" -> {
                    fixture(-41,161,-1528,ANVIL);
                    fixture(-41,162,-1528,AIR);
                    s.atBench=working(a,-39.5,161,-1527.5,Direction.WEST);
                    if(a.speakingTo(player)){
                        check(requested&&action==TALK,"not speaking to visitor");
                        if(accepted++==0)heldAt=a.position();
                        else check(heldAt.distanceToSqr(a.position())<.01,"working while talking");
                        return;
                    }
                    if(!released||!s.atBench)return;
                    check(accepted>=30&&asked&&!a.busy(),"not released after actual conversation");
                }
                case "arrow" -> {
                    if(!working(a,-39.5,164,-1546.5,Direction.WEST))return;
                    fixture(-41,164,-1547,FLETCHING_TABLE);
                    fixture(-41,166,-1546,TARGET);
                }
                case "cloth" -> {
                    if(!working(a,-76.5,161,-1516.5,Direction.EAST))return;
                    check(fixture(-76,161,-1517,LOOM).getValue(HORIZONTAL_FACING)==Direction.WEST,"loom backwards");
                }
                case "book" -> {
                    if(!working(a,-82.5,170,-1577.5,Direction.EAST))return;
                    fixture(-82,171,-1578,BOOKSHELF);
                    fixture(-82,172,-1578,LECTERN);
                }
                case "ink" -> {
                    if(!working(a,-95.5,170,-1575.5,Direction.NORTH))return;
                    fixture(-96,170,-1577,CARTOGRAPHY_TABLE);
                    fixture(-96,171,-1577,AIR);
                    for(int x=-94;x<=-93;x++)for(int y=170;y<=171;y++)fixture(x,y,-1577,AIR);
                }
                case "home","back" -> {
                    if(!level.isRaining()||action!=SHELTER||a.hauling())return;
                    check(!level.canSeeSky(a.blockPosition().above())&&!level.isRainingAt(a.blockPosition()),"wet shelter");
                    if(++s.held<16)return;
                    if(s.kind.equals("home")){
                        check(loaded&&returned,"missing empty return leg");
                        porterAt=a.position();parked=true;
                    }else check(track.arrivals>=2&&porterAt.distanceTo(a.position())<.2,"lost porter");
                }
                case "watch" -> {
                    if(action!=GUARD||s.ticks<45)return;
                    check(track.arrivals>=2&&count==1&&!level.canSeeSky(a.blockPosition().above()),"night watch");
                }
                case "closed" -> {
                    if(action!=REST||a.hauling()||s.ticks<40)return;
                    check(!level.canSeeSky(a.blockPosition().above()),"uncovered lodging");
                    double metres=0;
                    for(var who:people){
                        check(who.walk>2,"never walked "+who.uuid);metres+=who.walk;
                    }
                    check(accepted>=30&&exits>=5,"insufficient coverage");
                    log("MARKET_PASS jobs="+people.length+" peak="+peak+" exits="+exits+" walk="+metres+
                            " talk="+accepted+" porterReturned="+returned+" elapsed="+tick);
                }
                default -> throw new IllegalArgumentException(s.kind);
            }
            log("MARKET_STOP id="+s.job.id+" stop="+s.kind+" body="+s.body+" feet="+a.position()+
                    " state="+action+" distances="+track.walk+" births="+track.arrivals+" ticks="+s.ticks);
            s.done=true;
        }
    }
}
