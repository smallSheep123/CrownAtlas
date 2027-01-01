package cn.crownatlas;

import java.lang.ref.WeakReference;
import java.nio.file.Path;
import java.util.*;
import java.util.function.BiPredicate;
import net.minecraft.client.Minecraft;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientChatReceivedEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import static cn.crownatlas.AtlasSmoke.*;
import static cn.crownatlas.SandFront.side;
import static cn.crownatlas.WestRoute.*;
import static java.lang.Math.*;

/** Run the original battle intact, including its client views, real damage
 * accounting and result. Start tracking the survivors on the deciding tick,
 * before the final original views finish. No second clock or combat fixture. */
@Mod.EventBusSubscriber(modid="crownatlas",value=Dist.CLIENT)
public final class AtlasSmokeWestRally implements AtlasSmokeRegional {
    private static final int N=WestCampaign.COUNT;
    private static final String PREFIX="regional_west_rally_",KEY="journey.crownatlas.west.";
    private static final AABB FIELD=new AABB(11427,60,8007,11494,100,8042);
    private static volatile WeakReference<AtlasSmokeWestRally> active=new WeakReference<>(null);
    private enum Step { BATTLE,HANDOVER,FALL,FORMED,SAVE,BACK,WALK,ASK,DONE }
    private AtlasSmokeWestBattle battle;
    private final List<String> frames;
    private final AtlasSmokeTrailWalk walk=new AtlasSmokeTrailWalk(false);
    private final UUID owner;
    private final Path save;
    private final String scratch;
    private final long seed;
    private final UUID[] ids=new UUID[N];
    private final RoadFighter[] bodies=new RoadFighter[N];
    private final Vec3[] start=new Vec3[N],goal=new Vec3[N],last=new Vec3[N],saved=new Vec3[N],seen=new Vec3[N];
    private final float[] health=new float[N];
    private final int[] spent=new int[N],network=new int[N];
    private final double[] walked=new double[N];
    private volatile Step step=Step.BATTLE;
    private volatile long tick,ended;
    private volatile int selected=-1,clicks;
    private volatile boolean aligned,back;
    private volatile String fault;
    private volatile TranslatableContents fall,answer;
    private int winner,loser,live,steady,survivors,movedHome,movedOut;
    private double maxStep,retreat,regroup,returnError;
    private UUID batch;
    private Vec3 feet;
    private AtlasSmokeFreeMarchSave reload;
    private int age,focus=-1;
    private boolean writing,clicked;
    private double sight;

    AtlasSmokeWestRally(ServerPlayer p,Path save,String scratch,long seed){
        battle=new AtlasSmokeWestBattle(p,save,scratch,seed);
        this.save=save;this.scratch=scratch;this.seed=seed;owner=p.getUUID();
        var list=new ArrayList<String>();
        battle.frames().forEach(label->list.add(rename(label)));
        for(var s:List.of("withdraw","formed","back","reply"))list.add(PREFIX+s);
        frames=List.copyOf(list);
        active=new WeakReference<>(this);
    }
    private static String rename(String label){return label.replace("regional_west_battle_",PREFIX);}
    private static String fmt(double d){return String.format(Locale.ROOT,"%.3f",d);}
    @Override public List<String> frames(){return frames;}
    @SubscribeEvent public static void message(ClientChatReceivedEvent.System e){
        var a=active.get();
        if(a==null||e.isCanceled()||!(e.getMessage().getContents() instanceof TranslatableContents line))return;
        if(line.getKey().equals(KEY+"fall")){
            if(a.fall!=null||a.step!=Step.BATTLE)a.fault="late or duplicate rout message";
            a.fall=line;
        }else if(line.getKey().equals(KEY+"yield")){
            if(a.answer!=null||a.step!=Step.ASK||!a.clicked)a.fault="unsolicited response";
            a.answer=line;
        }
    }
    private boolean valid(TranslatableContents line){
        if(line==null)return false;
        var args=line.getArgs();
        return args.length==2&&args[0] instanceof Component who&&who.getString().equals(SandColors.name(loser).getString())&&
                String.valueOf(survivors).equals(String.valueOf(args[1]));
    }
    @SubscribeEvent(priority=EventPriority.HIGHEST)
    public static void talk(PlayerInteractEvent.EntityInteract e){
        var a=active.get();
        if(a==null||!(e.getEntity() instanceof ServerPlayer p)||!a.owner.equals(p.getUUID()))return;
        int i=a.selected;
        if(a.step!=Step.ASK||!a.back||i<0||e.getTarget()!=a.bodies[i]||side(i)!=a.loser||!p.onGround()||
                p.isShiftKeyDown()||!p.getInventory().isEmpty()||e.getHand()!=InteractionHand.MAIN_HAND||
                p.distanceTo(e.getTarget())>3.4||!p.hasLineOfSight(e.getTarget())||++a.clicks!=1)
            a.fault="not the chosen surviving soldier";
    }
    private static double gap(Vec3 a,Vec3 b){return a.subtract(b).horizontalDistance();}
    private void decide(ServerPlayer p,WestCampaign c,WestClash w,long now){
        batch=c.batch();winner=w.winner();loser=w.withdrawing();
        check(now==w.ended()&&loser>=1&&loser<=2&&winner==3-loser&&!w.pact()&&w.alive(loser)>0&&
                w.alive(winner)>w.alive(loser),"no witnessed retreat with survivors at "+now);
        survivors=w.alive(loser);live=survivors+w.alive(winner);
        for(int i=0;i<N;i++){
            health[i]=w.hp(i);spent[i]=w.spent(i);
            if(health[i]<=0)continue;
            var f=c.scene.fighter(i);var group=SandFront.group(batch,i);
            ids[i]=RoadFighter.id(p.serverLevel(),group,i%6);
            check(f!=null&&f.getUUID().equals(ids[i]),"missing original survivor "+i);
            bodies[i]=f;network[i]=f.getId();
            start[i]=last[i]=f.position();goal[i]=WestRally.post(w,i);
            check(goal[i]!=null&&WestMelee.inside(goal[i]),"invalid rally destination "+i);
        }
        tick=now-1;feet=p.position();ended=now;
        log("RALLY_RESULT batch="+batch+" end="+now+" winner="+winner+" withdrawing="+loser+
                " remaining="+survivors+" home="+(live-survivors)+" dead="+(N-live));
    }
    private void unchanged(VoyageBook b,WestCampaign c,long now,long day){
        var w=c.fight();
        check(!b.locked()&&!c.locked()&&c.plan()==Plan.BATTLE&&c.phase()==WestCampaign.Phase.REST&&
                batch.equals(c.batch())&&w!=null&&w.ended()==ended&&!w.pact()&&w.winner()==winner&&w.withdrawing()==loser&&
                w.alive(loser)==survivors&&w.alive(winner)==live-survivors&&w.ally(owner)==0&&!w.withdrawn(owner)&&
                now-day==12000&&now>=ended&&now<ended+WestCampaign.CAMP&&b.coins(owner)==6&&b.escorts.live(owner)==null&&
                !WestArrows.sold(b,c)&&b.contract(owner)==null,"changed allegiance, camp, clock or purse");
        for(int i=0;i<N;i++)
            check(w.hp(i)==health[i]&&w.spent(i)==spent[i],"changed life or ammunition "+i);
    }

    // Validate the exact same campaign and all 24 ledger entries before
    // leaving, from the compressed file, and again on the new server.
    CompoundTag snapshot(VoyageBook b,WestCampaign c,long now,long day){
        unchanged(b,c,now,day);
        var w=c.fight();
        var proof=c.save(new CompoundTag());
        for(int i=0;i<N;i++)if(health[i]>0){
            var at=w.feet(i);
            check(at!=null&&saved[i]!=null&&gap(at,saved[i])<1&&abs(at.y-saved[i].y)<=1&&
                    gap(at,goal[i])<1&&WestRally.post(w,i).distanceToSqr(goal[i])<.001,
                    "lost position of "+i+" "+at+" vs "+saved[i]);
            // The terrain decides the foot height. Small settling adjustments
            // have just been bounded, compare every other field exactly.
            var row=proof.getCompound("clash").getList("men",Tag.TAG_COMPOUND).getCompound(i);
            row.remove("x");row.remove("y");row.remove("z");
        }
        return proof;
    }
    private static boolean nearby(RoadFighter u){
        return u.isAlive()&&(u.gateSide()==3||u.gateSide()==4);
    }
    private void roster(ServerPlayer p,WestCampaign c,long now){
        var l=p.serverLevel();
        boolean rejoined=step==Step.BACK&&!back;
        double far=0,speed=0;int missing=0,waiting=-1;
        for(int i=0;i<N;i++){
            var u=c.scene.fighter(i);
            if(health[i]<=0){check(u==null,"casualty returned "+i);continue;}
            if(rejoined&&u==null&&bodies[i]==null){missing++;continue;}
            check(u!=null&&ids[i].equals(u.getUUID())&&l.getEntity(ids[i])==u&&c.scene.belongs(u)&&
                    u.getHealth()==health[i]&&u.arrowsSpent()==spent[i]&&u.sandIndex()==i&&u.slot()==i%6&&
                    u.gateSide()==side(i)+2&&owner.equals(u.owner())&&!u.gateHostile(p)&&!u.visibleEnemy(),
                    "lost, hostile or changed survivor "+i);
            Vec3 at=u.position();
            if(rejoined&&bodies[i]==null){
                check(gap(at,saved[i])<1&&abs(at.y-saved[i].y)<=1,"restarted from another position "+i+" "+at);
                returnError=max(returnError,gap(at,saved[i]));
                bodies[i]=u;network[i]=u.getId();last[i]=at;
            }
            check(u==bodies[i]&&u.getId()==network[i],"replaced survivor "+i);
            double dx=gap(last[i],at),dy=abs(last[i].y-at.y);
            check(dx<(now-ended<20?2:.8)&&dy<=(now-ended<20?2:1.01),
                    "non-walking step "+i+" at "+now+" "+last[i]+" -> "+at);
            if(now-ended>=20){
                maxStep=max(maxStep,dx);walked[i]+=dx;
            }
            speed=max(speed,dx);last[i]=at;
            double d=gap(at,goal[i]);
            if(d>far){far=d;waiting=i;}
            if(!u.onGround())speed=max(.1,speed);
        }
        if(!aligned)check(now-ended<450,"formation stalled, slowest "+waiting+" remaining "+far+
                (waiting<0?"":" "+last[waiting]+" -> "+goal[waiting]));
        if(missing>0){check(rejoined,"missing soldiers");return;}
        var group=l.getEntitiesOfClass(RoadFighter.class,FIELD,AtlasSmokeWestRally::nearby);
        check(group.size()==live&&group.stream().allMatch(c.scene::belongs),"extra or missing survivors "+group.size());
        if(aligned&&!rejoined){
            check(far<1,"left assembled position "+waiting);
            return;
        }
        steady=far<1&&speed<.05?steady+1:0;
        if(steady<10)return;
        if(rejoined){
            int target=-1;
            for(int i=0;i<N;i++)if(health[i]>0&&side(i)==loser&&
                    (target<0||p.distanceToSqr(bodies[i])<p.distanceToSqr(bodies[target])))target=i;
            check(target>=0&&p.distanceToSqr(WATCH)<1,"no retreating witness");
            selected=target;
            log("RALLY_BACK batch="+batch+" tick="+now+" live="+live+" drift="+fmt(returnError)+
                    " target="+target+" uuid="+ids[target]);
            back=true;return;
        }
        for(int i=0;i<N;i++)if(health[i]>0){
            saved[i]=last[i];
            double closing=gap(start[i],goal[i])-gap(last[i],goal[i]);
            if(closing>1&&walked[i]>1){
                if(side(i)==loser){
                    double away=(loser==1?-1:1)*(last[i].x-start[i].x);
                    if(away>1){movedOut++;retreat=max(retreat,away);}
                }else{movedHome++;regroup=max(regroup,closing);}
            }
        }
        check(movedOut>0&&movedHome>0&&retreat>2,"no genuine two-sided movement "+retreat+" "+regroup);
        log("RALLY_ALIGNED batch="+batch+" at="+now+" out="+movedOut+" home="+movedHome+" retreat="+fmt(retreat)+
                " regroup="+fmt(regroup)+" maxStep="+fmt(maxStep)+" maxGap="+fmt(far)+" live="+live);
        aligned=true;
    }

    @Override public void sample(ServerPlayer p){
        if(step==Step.SAVE||p.isRemoved())return;
        var l=p.serverLevel();var c=WestCampaign.get(l);
        if(step==Step.BATTLE||step==Step.HANDOVER){
            battle.sample(p);
            if(c.fight()==null||c.fight().ended()==0)return;
            if(step==Step.HANDOVER){
                battle.verify(p);battle=null;
                next(Step.FALL);
            }
        }
        long now=l.getGameTime();
        if(ended==0)decide(p,c,c.fight(),now);
        check(owner.equals(p.getUUID())&&p.gameMode.getGameModeForPlayer()==GameType.SURVIVAL&&p.getHealth()==20&&
                p.isAlive()&&!p.isPassenger()&&!p.getAbilities().mayfly&&!p.getAbilities().invulnerable&&
                p.getInventory().isEmpty()&&!p.isInWall()&&!p.isInWaterOrBubble()&&fault==null&&
                (now==tick+1||step==Step.BACK&&!back&&now>tick&&now-tick<300)&&
                gap(feet,p.position())<1.3&&abs(feet.y-p.getY())<2,"witness, contact or time gap "+tick+" -> "+now+" "+fault);
        unchanged(VoyageBook.get(l),c,now,l.getDayTime());
        if(!back)check(p.distanceToSqr(WATCH)<1,"left the lookout before restart");
        feet=p.position();
        roster(p,c,now);
        tick=now;
    }

    private RoadFighter client(Minecraft mc,int i){
        return i>=0&&mc.level.getEntity(network[i]) instanceof RoadFighter f&&f.isAlive()&&
                ids[i].equals(f.getUUID())&&f.gateSide()==side(i)+2?f:null;
    }
    private void observe(Minecraft mc){
        if(ended==0||mc.player==null||mc.level==null)return;
        for(int i=0;i<N;i++)if(health[i]>0&&side(i)==loser){
            var f=client(mc,i);var p=mc.player;
            if(f==null||!p.hasLineOfSight(f)||p.getLookAngle().dot(f.getEyePosition().subtract(p.getEyePosition()).normalize())<.89)continue;
            if(seen[i]==null)seen[i]=f.position();
            double dx=(loser==1?-1:1)*(f.getX()-seen[i].x);
            if(dx>sight&&!writing){focus=i;sight=dx;}
        }
    }
    private void next(Step target){age=0;step=target;}
    private boolean photo(Minecraft mc,BiPredicate<Minecraft,String> shot,String key,boolean trigger){
        if(!writing&&!trigger)return false;
        writing=!shot.test(mc,PREFIX+key);
        return !writing;
    }
    @Override public boolean drive(Minecraft mc,BiPredicate<Minecraft,String> shot){
        if(step==Step.BATTLE){
            observe(mc);
            if(battle.drive(mc,(game,label)->shot.test(game,rename(label))))next(Step.HANDOVER);
            return false;
        }
        if(step==Step.HANDOVER)return false;
        if(step==Step.SAVE){
            if(reload.rejoin(mc)){
                Arrays.fill(bodies,null);steady=0;next(Step.BACK);
            }
            return false;
        }
        var p=mc.player;
        if(mc.level==null||p==null||mc.getOverlay()!=null)return false;
        walk.stop(mc);mc.options.keyJump.setDown(false);mc.options.keyShift.setDown(false);
        check(fault==null&&mc.screen==null&&p.getInventory().isEmpty()&&++age<650,
                "rally stalled "+step+" tick="+tick+" focus="+focus+" visible="+sight+" ready="+aligned+" "+fault);
        switch(step){
            case FALL->{
                observe(mc);
                // An archer on a flank may be the last survivor. Turn
                // toward a real runner before counting visible displacement.
                if(focus<0){
                    double far=0;
                    for(int i=0;i<N;i++)if(health[i]>0&&side(i)==loser&&client(mc,i)!=null){
                        double dx=(loser==1?-1:1)*(goal[i].x-start[i].x);
                        if(dx>far){far=dx;focus=i;}
                    }
                }
                var f=client(mc,focus);
                double x=f!=null?f.getX():CENTER.x+(loser==1?-9:9);
                boolean aim=walk.face(mc,x,f!=null?f.getY()+1.2:79,f!=null?f.getZ():CENTER.z);
                if(photo(mc,shot,"withdraw",valid(fall)&&sight>1&&aim&&f!=null&&p.hasLineOfSight(f))){
                    log("RALLY_VIEW batch="+batch+" side="+loser+" alive="+survivors+" index="+focus+
                            " outward="+fmt(sight)+" fall=1");
                    next(Step.FORMED);
                }
            }
            case FORMED->{
                boolean aim=walk.face(mc,CENTER.x+(winner==1?-14:14),79,CENTER.z);
                if(photo(mc,shot,"formed",aligned&&aim&&age>12)){
                    reload=AtlasSmokeFreeMarchSave.westRally(mc,save,scratch,seed,this);
                    next(Step.SAVE);
                }
            }
            case BACK->{
                if(!back)break;
                var f=client(mc,selected);
                if(f==null)break;
                int present=0;
                for(int i=0;i<N;i++)if(health[i]>0&&client(mc,i)!=null)present++;
                if(photo(mc,shot,"back",present==live&&walk.face(mc,f.getX(),f.getEyeY(),f.getZ())))
                    next(Step.WALK);
            }
            case WALK->{
                var f=client(mc,selected);
                check(f!=null,"lost the returning soldier");
                if(walk.go(mc,f.getX(),f.getZ(),2.25)&&p.onGround())next(Step.ASK);
                else mc.options.keyJump.setDown(mc.options.keyUp.isDown()&&p.horizontalCollision&&p.onGround());
            }
            case ASK->{
                var f=client(mc,selected);
                check(f!=null,"no soldier to answer");
                boolean aim=walk.face(mc,f.getX(),f.getY()+1.2,f.getZ());
                if(!clicked){
                    if(age<10||!aim||!p.onGround()||!(mc.hitResult instanceof EntityHitResult hit)||hit.getEntity()!=f)break;
                    clicked=true;
                    check(p.distanceTo(f)<3.3&&p.hasLineOfSight(f)&&
                            mc.gameMode.interact(p,f,InteractionHand.MAIN_HAND).consumesAction(),"retreating soldier refused");
                }else if(photo(mc,shot,"reply",valid(answer)&&clicks==1&&aim&&age>=18))next(Step.DONE);
            }
            case DONE->{return age>6;}
        }
        return false;
    }
    @Override public void verify(ServerPlayer p){
        active.clear();
        var l=p.serverLevel();
        snapshot(VoyageBook.get(l),WestCampaign.get(l),l.getGameTime(),l.getDayTime());
        check(step==Step.DONE&&reload.done()&&fault==null&&valid(fall)&&valid(answer)&&clicks==1&&
                aligned&&back&&side(selected)==loser&&p.distanceTo(bodies[selected])<3.4&&p.distanceToSqr(WATCH)>25,
                "incomplete retreat and rejoin "+fault);
        log("REGIONAL_WEST_RALLY_OK batch="+batch+" winner="+winner+" withdrawing="+loser+" live="+live+
                " dead="+(N-live)+" yield="+survivors+" target="+selected+" uuid="+ids[selected]+
                " interactions=1 neutral=true hp=20 silver=6 rejoined=true");
    }
}
