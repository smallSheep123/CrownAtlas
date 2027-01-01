package cn.crownatlas;

import java.nio.file.Path;
import java.util.*;
import java.util.function.BiPredicate;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import cn.crownatlas.conflict.Conflict.Phase;
import static cn.crownatlas.AtlasSmoke.*;
import static cn.crownatlas.SandFront.LIMIT;
import static cn.crownatlas.SandMarch.*;

/** An ordinary onlooker. Walk from the southbound road. Pause a moving
 * column, resume it, save at the short halt and see the same four files
 * open out into a shield line, reserves and archers. No orders or writes. */
final class AtlasSmokeSandMarch implements AtlasSmokeRegional {
    private enum Step { ROAD, EAST, NORTH, PAUSE, SOUTH, SAVE, RETURN, ADVANCE, RANKS, CLASH, DONE }
    private static final String PREFIX="regional_sand_march_";
    private static final Vec3 WATCH=SandField.watch(),CENTER=SandField.center();
    private static final AABB YARD=new AABB(CENTER,CENTER).inflate(60);
    private final Path save;
    private final String scratch;
    private final long seed;
    private final UUID player;
    private final AtlasSmokeTrailWalk walk=new AtlasSmokeTrailWalk(false);
    private final UUID[] id=new UUID[LIMIT];
    private final RoadFighter[] actor=new RoadFighter[LIMIT];
    private final Vec3[] feet=new Vec3[LIMIT],stopped=new Vec3[LIMIT];
    private final double[] stroke=new double[LIMIT];
    private ServerLevel level;
    private UUID batch;
    private Vec3 at;
    private double walked,nearest=100;
    private int stable;
    private boolean opened,changed;
    private long opening;
    private volatile long clock;
    private volatile Step step=Step.ROAD;
    private volatile boolean walking,halted,returned,formed,impact;
    private volatile int visibility;
    private long frozen;
    private int age,paused;
    private boolean writing;
    private AtlasSmokeFreeMarchSave reload;

    AtlasSmokeSandMarch(ServerPlayer p,Path save,String scratch,long seed){
        this.save=save;this.scratch=scratch;this.seed=seed;
        level=p.serverLevel();player=p.getUUID();at=p.position();
        check(Boolean.getBoolean("atlas.smoke")&&level.getServer().isSingleplayerOwner(p.getGameProfile())&&
                level.getServer().getPlayerCount()==1&&p.distanceToSqr(11721.5,71,8124.5)<.01,"not a new Sandford observer");
    }
    @Override public List<String> frames(){
        return List.of(PREFIX+"north",PREFIX+"south",PREFIX+"return",PREFIX+"advance",PREFIX+"ranks",PREFIX+"clash");
    }
    static void checkpoint(VoyageBook b,SandFront f,UUID player,long now){
        check(!b.locked()&&b.coins(player)==6&&b.escorts.live(player)==null&&b.contract(player)==null&&
                !f.locked()&&f.phase()==Phase.STANDOFF&&f.allegiance(player)==0&&now-f.opened()<RESUME&&
                remaining(now-f.opened())==HALT&&f.alive(1)==12&&f.alive(2)==12&&
                f.arrows(1)==32&&f.arrows(2)==32,"not a neutral assembly halt");
        for(int i=0;i<LIMIT;i++)check(f.last(i)!=null&&f.hp(i)==20&&
                f.last(i).distanceToSqr(point(i,HALT))<1.5,"missing file at halt "+i);
    }
    private void count(SandFront f){
        int n=0;
        for(var u:level.getEntitiesOfClass(RoadFighter.class,YARD,a->a.isAlive()&&a.gateSide()>=3)){
            int i=u.sandIndex();
            check(i>=0&&i<LIMIT&&f.scene.fighter(i)==u&&actor[i]==u,"extra field body "+i);
            n++;
        }
        check(n==f.alive(1)+f.alive(2),"wrong physical roster "+n);
    }
    private void columns(ServerPlayer p,SandFront f,long now){
        boolean first=!opened,login=changed&&!returned;
        long elapsed=now-opening;
        if(!f.scene.active()){
            check(first&&elapsed<STEP||login&&elapsed<RESUME,"lost or late column "+elapsed);
            return;
        }
        boolean rest=remaining(elapsed)==HALT,posted=elapsed>RESUME,advancing=elapsed<RESUME;
        for(int i=0;i<LIMIT;i++){
            var u=f.scene.fighter(i);var group=SandFront.group(batch,i);
            check(u!=null&&u.isAlive()&&u.owner().equals(player)&&u.run().equals(group)&&u.sandIndex()==i&&
                    u.slot()==i%6&&u.gateSide()==2+SandFront.side(i)&&!u.gateHostile(p)&&!u.visibleEnemy()&&
                    u.getHealth()==20&&f.hp(i)==20&&f.spent(i)==0&&u.arrowsSpent()==0&&
                    u.getMainHandItem().is(Items.BOW)==SandFront.bow(i)&&u.gear()==(i%6==0||i%6==3?1:0)&&
                    level.getEntity(u.getUUID())==u&&u.getUUID().equals(RoadFighter.id(level,group,i%6)),"changed rank "+i);
            Vec3 pos=u.position();
            if(first){
                check(elapsed<STEP&&pos.distanceToSqr(point(i,OUT))<.01,"wrong marching origin "+i+" "+pos);
                nearest=Math.min(nearest,p.distanceTo(u));
                id[i]=u.getUUID();
            }else if(login){
                check(actor[i]!=u&&stopped[i]!=null&&pos.distanceToSqr(stopped[i])<.04,"moved saved soldier "+i);
            }else check(actor[i]==u,"replaced actor "+i);
            check(id[i].equals(u.getUUID())&&f.deployment(i,pos),"lost file or identity "+i+" "+pos);
            if(feet[i]!=null){
                double d=pos.subtract(feet[i]).horizontalDistance();
                check(d<.85&&Math.abs(pos.y-feet[i].y)<=1.01,"jumping soldier "+i+" "+feet[i]+" -> "+pos);
                stroke[i]+=d;
            }
            actor[i]=u;feet[i]=pos;
            double progress=Math.abs(pos.z-point(i,OUT).z);
            advancing&=progress>1&&progress<OUT-HALT-1;
            rest&=u.onGround()&&pos.distanceToSqr(point(i,HALT))<1.5&&f.last(i)!=null&&pos.distanceToSqr(f.last(i))<.0001;
            posted&=u.onGround()&&pos.distanceToSqr(SandField.post(i))<1.5&&stroke[i]>30&&
                    Math.abs(pos.z-point(i,OUT).z)>30;
            if(now%8==0&&elapsed>STEP&&elapsed<RESUME&&p.distanceToSqr(WATCH)<1&&p.hasLineOfSight(u))
                visibility|=SandFront.side(i);
        }
        walking=advancing;
        if(first||login||now%20==0)count(f);
        if(first){
            check(nearest>=35&&new HashSet<>(Arrays.asList(id)).size()==24,"close or duplicate formation "+nearest);
            log("MARCH_ENTER batch="+batch+" opening="+opening+" at="+now+" bodies=24 shields=8 reserve=8 bows=8 nearest="+nearest);
            opened=true;
        }
        if(login){
            check(remaining(elapsed)==HALT,"late reinforcements after login");
            log("MARCH_BACK batch="+batch+" at="+now+" uuid=24 feet=24 bodies=24");
            returned=true;
        }
        stable=rest?stable+1:0;
        if(stable>=14&&!halted){
            checkpoint(VoyageBook.get(level),f,player,now);
            System.arraycopy(feet,0,stopped,0,LIMIT);
            log("MARCH_HALT batch="+batch+" at="+now+" bodies=24 depth=15");
            halted=true;
        }
        if(posted&&!formed){
            check(returned&&visibility==3,"second march without a view of both files");
            log("MARCH_RANKS batch="+batch+" at="+now+" bodies=24 north=12 south=12 shortest="+
                    Arrays.stream(stroke).min().orElseThrow());
            formed=true;
        }
    }
    @Override public void sample(ServerPlayer p){
        if(step==Step.SAVE||p.isRemoved())return;
        boolean rejoin=level!=p.serverLevel();
        if(rejoin){
            check(!changed&&halted&&p.position().distanceToSqr(at)<.04,"wrong returning witness");
            level=p.serverLevel();changed=true;
        }
        long now=level.getGameTime();
        if(now==clock&&(step==Step.PAUSE||step==Step.SOUTH&&now==frozen))return;
        var b=VoyageBook.get(level);var f=SandFront.get(level);
        double stride=p.position().subtract(at).horizontalDistance();
        check(p.getUUID().equals(player)&&p.isAlive()&&p.getHealth()==20&&p.getInventory().isEmpty()&&
                !p.isPassenger()&&!p.isInWaterOrBubble()&&!p.isInWall()&&!p.getAbilities().mayfly&&
                p.gameMode.getGameModeForPlayer()==GameType.SURVIVAL&&stride<1.3&&!b.locked()&&b.coins(player)==6&&
                b.contract(player)==null&&b.escorts.live(player)==null&&!f.locked()&&f.allegiance(player)==0&&
                now==level.getDayTime()&&(clock==0||rejoin||now==clock+1),"observer or clock changed "+clock+" -> "+now);
        at=p.position();walked+=stride;
        if(f.phase()==Phase.PEACE){check(batch==null,"lost muster");clock=now;return;}
        if(batch==null){
            check(now==f.opened()&&f.remaining(now)==SandFront.MUSTER,"missed muster");
            opening=now;batch=f.batch();
        }
        check(batch.equals(f.batch()),"second encounter");
        if(f.phase()==Phase.STANDOFF)columns(p,f,now);
        else {
            check(formed&&f.phase()==Phase.WAR&&f.scene.active()&&f.tick()==opening+SandFront.MUSTER,"premature battle");
            if(now==f.tick()){
                count(f);
                log("MARCH_WAR batch="+batch+" at="+now+" bodies=24");
            }
            if(!impact){
                int volley=0;boolean hit=false;
                for(int i=0;i<LIMIT;i++){
                    if(f.spent(i)>0)volley|=SandFront.side(i);
                    if(f.hp(i)<20)hit=true;
                }
                impact=volley==3&&hit;
            }
        }
        clock=now;
    }
    private boolean go(Minecraft mc,double x,double z){
        if(walk.go(mc,x,z,.32)&&mc.player.onGround())return true;
        if(mc.options.keyUp.isDown()&&mc.player.onGround()&&mc.player.horizontalCollision)mc.options.keyJump.setDown(true);
        return false;
    }
    private boolean photo(Minecraft mc,BiPredicate<Minecraft,String> shot,String name,boolean ready){
        if(!writing&&!ready)return false;
        writing=!shot.test(mc,PREFIX+name);
        return !writing;
    }
    private void move(Step next){step=next;age=0;}
    @Override public boolean drive(Minecraft mc,BiPredicate<Minecraft,String> shot){
        if(step==Step.SAVE){
            if(reload.rejoin(mc))move(Step.RETURN);
            return false;
        }
        if(mc.player==null||mc.level==null||mc.getOverlay()!=null)return false;
        walk.stop(mc);mc.options.keyJump.setDown(false);
        if(++age%240==0)log("MARCH_WAIT step="+step+" elapsed="+(clock-opening)+" feet="+mc.player.position()+" stable="+stable+" seen="+visibility);
        check(age<1800,"march stalled "+step+" elapsed="+(clock-opening));
        long elapsed=clock-opening;
        switch(step){
            case ROAD->{if(go(mc,11721.5,WATCH.z))move(Step.EAST);}
            case EAST->{if(go(mc,WATCH.x,WATCH.z))move(Step.NORTH);}
            case NORTH->{
                boolean aim=walk.face(mc,11764.5,73,8174.5);
                if(photo(mc,shot,"north",aim&&elapsed>=STEP+20&&walking&&(visibility&1)!=0)){
                    move(Step.PAUSE);mc.pauseGame(false);
                }
            }
            case PAUSE->{
                if(!(mc.screen instanceof PauseScreen)||!mc.isPaused()||age<6)break;
                if(paused==0)frozen=clock;
                check(clock==frozen&&walking,"muster advanced in pause");
                if(++paused==16){
                    log("MARCH_PAUSE batch="+batch+" at="+clock+" paused=16");
                    mc.screen.onClose();move(Step.SOUTH);
                }
            }
            case SOUTH->{
                boolean aim=walk.face(mc,11768.5,68.7,8238.5);
                if(photo(mc,shot,"south",aim&&halted&&visibility==3)){
                    reload=AtlasSmokeFreeMarchSave.marching(mc,save,scratch,seed);
                    move(Step.SAVE);
                }
            }
            case RETURN->{
                boolean aim=walk.face(mc,11762.5,73,8179.5);
                if(photo(mc,shot,"return",aim&&returned&&age>=8))move(Step.ADVANCE);
            }
            case ADVANCE->{
                boolean aim=walk.face(mc,11764.5,72,8186.5);
                if(photo(mc,shot,"advance",aim&&elapsed>=RESUME+40))move(Step.RANKS);
            }
            case RANKS,CLASH->{
                boolean aim=walk.face(mc,CENTER.x,CENTER.y+1.4,CENTER.z);
                if(step==Step.RANKS){
                    if(photo(mc,shot,"ranks",aim&&formed&&mc.level.getEntitiesOfClass(RoadFighter.class,YARD,
                            u->u.isAlive()&&u.gateSide()>=3).size()==24))move(Step.CLASH);
                }else if(photo(mc,shot,"clash",aim&&impact))move(Step.DONE);
            }
            case DONE->{return age>=10&&mc.screen==null;}
            default->throw new AssertionError(step);
        }
        return false;
    }
    @Override public void verify(ServerPlayer p){
        check(step==Step.DONE&&formed&&returned&&paused==16&&reload.done()&&impact&&walked>103&&
                p.distanceToSqr(WATCH)<1&&p.getInventory().isEmpty(),"incomplete neutral march");
        log("REGIONAL_SAND_MARCH_OK batch="+batch+" bodies=24 paused=true saved=true volleys=2 hit=true neutral=true silver=6 natural=true walked="+walked);
    }
}
