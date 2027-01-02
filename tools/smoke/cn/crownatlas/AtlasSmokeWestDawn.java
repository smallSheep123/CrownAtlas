package cn.crownatlas;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.UUID;
import java.util.function.BiPredicate;
import net.minecraft.client.Minecraft;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientChatReceivedEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import static cn.crownatlas.AtlasSmoke.*;
import static cn.crownatlas.WestCampaign.Phase;
import static cn.crownatlas.SandFront.side;

/** Exactly the default Sandford survival start. Nothing issued, no orders
 * entered by the driver, no paid travel and no time or daylight changes. */
@Mod.EventBusSubscriber(modid="crownatlas",value=Dist.CLIENT)
public final class AtlasSmokeWestDawn implements AtlasSmokeRegional {
    private static volatile WeakReference<AtlasSmokeWestDawn> active=new WeakReference<>(null);
    private static final List<String> FRAMES=List.of("flags","ridge","ranks","arrows","contact","rest")
            .stream().map(n->"regional_west_dawn_"+n).toList();
    private enum Step { SOUTH,EAST,FLAGS,WEST,CLIMB,RIDGE,OUTER,STAGE,HOLD,CROSS,RANKS,ARROWS,CONTACT,REST,DONE }
    private final AtlasSmokeWestCross cross;
    private final AtlasSmokeTrailWalk walk=new AtlasSmokeTrailWalk(false);
    private final ServerLevel level;
    private final UUID owner;
    private final HashSet<UUID> flights=new HashSet<>();
    private final HashSet<UUID> seen=new HashSet<>();
    private final int[] ids=new int[WestCampaign.COUNT];
    private final float[] losses=new float[WestCampaign.COUNT];
    private record Hit(RoadFighter target,float health,float damage,boolean arrow){}
    private final List<Hit> blows=new ArrayList<>();
    private volatile String problem;
    private UUID ford,west;
    private Vec3 feet;
    private double metres;
    private long first;
    private int struck;
    private volatile int hint,seconds,away,arrows,melee,hit,reported;
    private volatile long tick=-1,muster=-1,joined,closed;
    private volatile boolean watch,ready;
    private int age;
    private boolean writing;
    private Step step=Step.SOUTH;
    AtlasSmokeWestDawn(ServerPlayer p){this(p,null);}
    AtlasSmokeWestDawn(ServerPlayer p,AtlasSmokeWestCross cross){
        this.cross=cross;
        level=p.serverLevel();feet=p.position();owner=p.getUUID();
        active=new WeakReference<>(this);
    }
    @Override public List<String> frames(){return cross==null?FRAMES:
            FRAMES.stream().map(n->n.replace("_dawn_","_cross_")).toList();}

    @SubscribeEvent public static void message(ClientChatReceivedEvent.System e){
        var a=active.get();
        if(a==null||e.isCanceled()||!(e.getMessage().getContents() instanceof TranslatableContents msg))return;
        switch(msg.getKey()){
            case "journey.crownatlas.west.dawn.order"->{
                try{
                    if(msg.getArgs().length!=2)throw new IllegalArgumentException();
                    a.away=Integer.parseInt(String.valueOf(msg.getArgs()[0]));
                    a.seconds=Integer.parseInt(String.valueOf(msg.getArgs()[1]));a.hint++;
                }catch(IllegalArgumentException ex){a.problem="bad road hint";}
            }
            case "journey.crownatlas.west.win","journey.crownatlas.west.tie"->a.reported++;
        }
    }
    private boolean member(RoadFighter f){
        return west!=null&&f.sandIndex()>=0&&f.sandIndex()<WestCampaign.COUNT&&
                f.gateSide()==side(f.sandIndex())+2&&owner.equals(f.owner())&&
                SandFront.group(west,f.sandIndex()).equals(f.run());
    }
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void flight(EntityJoinLevelEvent e){
        var a=active.get();
        if(a==null||e.getLevel()!=a.level||!(e.getEntity() instanceof AbstractArrow arrow)||
                !(arrow.getOwner() instanceof RoadFighter f)||!a.member(f))return;
        if(e.loadedFromDisk()||!SandFront.bow(f.sandIndex())||arrow.getDeltaMovement().length()<=.5||
                !a.flights.add(arrow.getUUID()))a.problem="unpaid or repeated flight";
        a.arrows++;
        if(a.cross!=null)a.cross.released(f);
    }
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void hit(LivingDamageEvent e){
        var a=active.get();
        if(a==null||e.getEntity().level()!=a.level||e.getAmount()<=0||
                !(e.getEntity() instanceof RoadFighter target)||!a.member(target))return;
        var source=e.getSource();
        if(!(source.getEntity() instanceof RoadFighter u)||!a.member(u)||
                side(u.sandIndex())==side(target.sandIndex()))a.problem="noncombatant intervened";
        if(source.getDirectEntity() instanceof AbstractArrow arrow&&!a.flights.contains(arrow.getUUID()))
            a.problem="arrow arrived from nowhere";
        a.blows.add(new Hit(target,target.getHealth(),e.getAmount(),source.getDirectEntity() instanceof AbstractArrow));
    }
    private void checkRestored(WestCampaign c,SandFront f){
        var r=WestCampaign.read(c.save(new CompoundTag()));
        var m=SandFront.read(f.save(new CompoundTag()));
        check(!r.locked()&&!m.locked()&&west.equals(r.batch())&&ford.equals(m.batch())&&WestTransfer.paired(m,r)&&
                r.early()!=null&&r.early().ford().equals(ford)&&r.fight().ally(owner)==0&&
                r.fight().save().equals(c.fight().save()),"lost paired field order on NBT read");
    }
    private void observe(ServerPlayer p,WestCampaign c,SandFront f,long now){
        var w=c.fight();
        check(ford.equals(f.batch())&&c.plan()==WestRoute.Plan.BATTLE&&c.started()==muster+400&&
                w!=null&&!w.pact()&&w.opened()==muster+1400&&WestTransfer.paired(f,c)&&
                w.ally(owner)==0&&!w.withdrawn(owner)&&!c.met(owner),"bad detachment at "+now);
        if(west==null){
            west=c.batch();
            check(now==c.started()&&now<WestCampaign.FIRST&&!west.equals(ford),"delayed dispatch");
            checkRestored(c,f);
            log("WEST_DAWN_MARCH ford="+ford+" west="+west+" issued="+now+" opens="+w.opened());
        }
        check(west.equals(c.batch()),"west column replaced at "+now);
        if(now<w.opened())check(c.phase()==Phase.MARCH,"premature fighting");
        if(now==w.opened())check(c.phase()==Phase.WAR&&f.phase()==cn.crownatlas.conflict.Conflict.Phase.WAR,
                "not one shared declaration");
        if(cross!=null)cross.track(p,c,now,arrows,blows.isEmpty(),losses);
        if(p.distanceToSqr(WestRoute.CENTER)>66*66)return;
        int count=0,paid=0;
        for(int i=0;i<WestCampaign.COUNT;i++){
            var body=c.scene.fighter(i);
            if(body==null)continue;
            check(member(body)&&body.sandIndex()==i&&body.getUUID().equals(RoadFighter.id(level,body.run(),i%6))&&
                    !body.visibleEnemy()&&!body.gateHostile(p)&&!p.getBoundingBox().intersects(body.getBoundingBox()),
                    "hostile, duplicate or misplaced man "+i);
            if(ids[i]==0){
                check(seen.add(body.getUUID()),"repeated unit");ids[i]=body.getId();
            }else check(ids[i]==body.getId(),"recreated soldier");
            count++;
        }
        if(joined==0&&count==WestCampaign.COUNT){
            check(w.alive(1)==12&&w.alive(2)==12&&watch&&metres>300&&
                    (cross==null?now<w.opened()+100:cross.assembled(now,w)),"missed both ranks");
            joined=now;ready=true;
            log("WEST_DAWN_LINE west="+west+" at="+now+" wheat=12 copper=12 walked="+metres);
        }
        if(now<w.opened()||!ready)return;
        check(c.scene.attended(west)==(c.phase()==Phase.WAR)&&count==w.alive(1)+w.alive(2),"lost the live field");
        for(var h:blows){
            float amount=Math.min(h.damage,h.health-h.target.getHealth());
            if(amount<=0)continue;
            int i=h.target.sandIndex();struck|=side(i);losses[i]+=amount;
            if(h.arrow)hit++;else melee++;
        }
        blows.clear();
        for(int i=0;i<WestCampaign.COUNT;i++){
            check(Math.abs(w.hp(i)+losses[i]-20)<.01,"unseen blow at "+i);
            paid+=w.spent(i);
        }
        check(paid==arrows+(cross==null?0:cross.remote()),"phantom arrows");
        if(closed==0&&w.ended()!=0){
            check(w.ended()==now&&c.phase()==Phase.REST&&struck==3&&arrows>0&&hit>0&&melee>0&&count<24,
                    "not a live two-way battle");
            checkRestored(c,f);closed=now;
            log("WEST_DAWN_END west="+west+" at="+closed+" side="+w.winner()+" left="+count+
                    " arrows="+arrows+" pierced="+hit+" melee="+melee);
        }
    }
    @Override public void sample(ServerPlayer p){
        check(problem==null,"invalid local event "+problem);
        var b=VoyageBook.get(level);var c=WestCampaign.get(level);var f=SandFront.get(level);
        long now=level.getGameTime();double stride=p.position().subtract(feet).horizontalDistance();
        check(p.serverLevel()==level&&owner.equals(p.getUUID())&&p.isAlive()&&p.getHealth()==20&&
                p.getInventory().isEmpty()&&p.gameMode.getGameModeForPlayer()==GameType.SURVIVAL&&
                !p.isPassenger()&&!p.getAbilities().invulnerable&&!p.getAbilities().mayfly&&!p.isInWall()&&
                stride<1.3&&now==level.getDayTime()&&(tick<0||now==tick+1)&&!f.locked()&&!c.locked()&&
                f.pledgedSide(owner)==0&&!b.locked()&&b.coins(owner)==6&&b.escorts.live(owner)==null&&
                b.contract(owner)==null,"unnatural observer, clock or supplies at "+p.position()+" tick="+now);
        if(tick<0){
            check(now<400&&p.distanceToSqr(11721.5,71,8124.5)<.01&&f.batch()==null&&c.started()<0&&
                    level.getChunkSource().getGenerator() instanceof MapGenerator map&&map.start==FirstStop.SANDFORD,
                    "expected fresh Sandford survival start");
            first=now;
            log("WEST_DAWN_START at="+now+" day="+level.getDayTime()+" silver=6 items=0");
        }
        feet=p.position();metres+=stride;
        if(ford==null&&f.batch()!=null){
            ford=f.batch();muster=f.opened();
            if(cross!=null)cross.muster(muster);
            check(muster==now&&now>first&&now-first<250&&feet.subtract(SandField.center()).horizontalDistance()<=88,
                    "not a first southbound muster");
            log("WEST_DAWN_MUSTER ford="+ford+" at="+muster+" walked="+metres);
        }
        if(!watch&&p.distanceToSqr(SandField.watch())<.65&&f.scene.active()&&f.alive(1)+f.alive(2)==24)watch=true;
        if(ford!=null&&now>=muster+400)observe(p,c,f,now);
        else check(c.batch()==null,"preemptive hostile party");
        tick=now;
    }
    private boolean go(Minecraft mc,double x,double z,boolean jump){
        boolean there=walk.go(mc,x,z,jump?1:.32);
        if(mc.options.keyUp.isDown()){
            var p=mc.player;
            mc.options.keySprint.setDown(true);
            mc.options.keyJump.setDown(jump&&p.distanceToSqr(x,p.getY(),z)>100||p.onGround()&&p.horizontalCollision);
        }
        return there&&mc.player.onGround();
    }
    private void next(Step s){age=0;step=s;}
    private boolean photo(Minecraft mc,BiPredicate<Minecraft,String> shot,String label,boolean ok){
        if(!writing&&!ok)return false;
        writing=!shot.test(mc,(cross==null?"regional_west_dawn_":"regional_west_cross_")+label);return !writing;
    }
    private boolean ranks(Minecraft mc){
        if(!ready)return false;
        int visible=0;
        for(int i=0;i<ids.length;i++){
            if(mc.level.getEntity(ids[i]) instanceof RoadFighter f&&f.isAlive()&&!f.visibleEnemy()&&mc.player.hasLineOfSight(f))
                visible|=side(i);
        }
        return visible==3;
    }
    @Override public boolean drive(Minecraft mc,BiPredicate<Minecraft,String> shot){
        if(tick<0||mc.player==null||mc.level==null||mc.getOverlay()!=null)return false;
        walk.stop(mc);mc.options.keySprint.setDown(false);mc.options.keyJump.setDown(false);mc.options.keyShift.setDown(false);
        if(++age%220==0)log("WEST_DAWN_WALK at="+tick+" step="+step+" feet="+mc.player.position()+" hint="+hint+
                " ready="+ready+" arrows="+arrows+" hits="+hit+" melee="+melee);
        check(mc.screen==null&&mc.options.renderDistance().get()>=8&&age<1900&&tick-first<3650,
                "stalled dawn route "+step+" "+mc.player.position());
        boolean aim;
        switch(step){
            case SOUTH->{if((cross==null||cross.depart(tick))&&go(mc,11721.5,8209.5,false))next(Step.EAST);}
            case EAST->{if(go(mc,11742.5,8209.5,false))next(Step.FLAGS);}
            case FLAGS->{
                aim=walk.face(mc,11765.5,69,8209.5);
                if(photo(mc,shot,"flags",aim&&watch&&hint==1)){
                    check(away>=220&&away<=380&&seconds>0&&seconds<=70,"impossible dispatch hint");
                    log("WEST_DAWN_HINT westMetres="+away+" seconds="+seconds);
                    next(Step.WEST);
                }
            }
            case WEST->{if(go(mc,11726.5,8209.5,false))next(Step.CLIMB);}
            case CLIMB->{if(go(mc,11588.5,8107.1,true))next(Step.RIDGE);}
            case RIDGE->{if(photo(mc,shot,"ridge",walk.face(mc,11483.5,79,8029.1)))next(cross==null?Step.CROSS:Step.OUTER);}
            case OUTER->{if(go(mc,11536,8068,true))next(Step.STAGE);}
            case STAGE->{if(tick>=muster+1401&&go(mc,11520.47,8056.56,false))next(Step.HOLD);}
            case HOLD->{if(cross.approach(tick,muster,mc.player.position()))next(Step.CROSS);}
            case CROSS->{if(go(mc,11483.5,8029.1,cross==null||ready))next(Step.RANKS);}
            case RANKS->{if(photo(mc,shot,"ranks",walk.face(mc,11460.5,79.5,8024.5)&&ranks(mc)))next(Step.ARROWS);}
            case ARROWS->{if(photo(mc,shot,"arrows",walk.face(mc,11454,79.7,8023)&&arrows>=2))next(Step.CONTACT);}
            case CONTACT->{if(photo(mc,shot,"contact",walk.face(mc,11457,79,8021)&&hit>0&&melee>0))next(Step.REST);}
            case REST->{if(photo(mc,shot,"rest",walk.face(mc,11460.5,79,8024.5)&&closed>0&&reported==1&&tick>closed+24))
                next(Step.DONE);}
            case DONE->{return age>=8;}
        }
        return false;
    }
    @Override public void verify(ServerPlayer p){
        active.clear();
        var b=VoyageBook.get(level);
        if(cross!=null)cross.finish(WestCampaign.get(level),arrows);
        check(step==Step.DONE&&ready&&hint==1&&reported==1&&closed>joined&&seen.size()==24&&flights.size()==arrows&&
                !WestArrows.sold(b,WestCampaign.get(level))&&!b.wages.earned(owner,ford,1)&&!b.wages.earned(owner,ford,2)&&
                !b.wages.earned(owner,west,1)&&!b.wages.earned(owner,west,2)&&metres>400&&
                p.getInventory().isEmpty()&&b.coins(owner)==6&&p.getHealth()==20,"hidden enlistment or reward");
        log("REGIONAL_WEST_DAWN_OK ford="+ford+" west="+west+" at="+tick+" day="+level.getDayTime()+
                " walked="+metres+" neutral=true items=0 silver=6");
    }
}
