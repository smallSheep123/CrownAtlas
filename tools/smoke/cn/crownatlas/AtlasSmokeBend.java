package cn.crownatlas;

import java.lang.ref.WeakReference;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.function.BiPredicate;
import net.minecraft.client.Minecraft;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientChatReceivedEvent;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import static cn.crownatlas.AtlasSmoke.*;
import static cn.crownatlas.BendJourney.*;
import static java.lang.Math.*;

/** Each walk starts in Sandford, with the original purse, sun and game clock.
 * A visitor buying real arrows first waits for the next dispatch. */
@Mod.EventBusSubscriber(modid="crownatlas",value=Dist.CLIENT)
public final class AtlasSmokeBend implements AtlasSmokeRegional {
    private enum Step { SHOP,NORTH,WEST,ROAD,LOOK,APPROACH,ASK,WARN,RETURN,WAIT,SEE,FOLLOW,TRADE,SAVE,REJOIN,REPEAT,DONE }
    private static final String KEY="journey.crownatlas.bend.";
    private static volatile WeakReference<AtlasSmokeBend> active=new WeakReference<>(null);
    private record Hit(RoadFighter target,float health){}
    private final List<Hit> blows=new ArrayList<>();
    private final AtlasSmokeTrailWalk walk=new AtlasSmokeTrailWalk(false);
    private final CoachMotion.Line road=CoachMotion.route(134,123);
    private final String prefix,scratch;
    private final boolean warn;
    private final AtlasSmokePannier trade;
    private final long start;
    private final List<String> frames;
    private final Path save;
    private final long seed;
    private final UUID owner;
    private final UUID[] actors=new UUID[SIZE];
    private final int[] ids=new int[SIZE],before=new int[SIZE];
    private final Vec3[] pos=new Vec3[SIZE];
    private final float[] lost=new float[SIZE];
    private final double[] travel=new double[SIZE];
    private UUID batch;
    private Vec3 feet;
    private double walked,clearance=100,target;
    private long line=-1,last,asked;
    private int hitSides,photos,age,offers,orders;
    private boolean north,station,writing;
    private volatile int clicks,hits,apex,live;
    private volatile String fault,news;
    private volatile boolean shift,ordered,ready,seen,rejoined;
    private volatile long now;
    private volatile Result result=Result.RUNNING;
    private volatile Step step=Step.NORTH;
    private AtlasSmokeFreeMarchSave reload;
    private long sent=-1;

    AtlasSmokeBend(ServerPlayer p,Path save,String scratch,long seed,boolean warn){
        this(p,save,scratch,seed,warn,null);
    }
    AtlasSmokeBend(ServerPlayer p,Path save,String scratch,long seed,boolean warn,AtlasSmokePannier trade){
        this.save=save;this.scratch=scratch;this.seed=seed;this.warn=warn;
        this.trade=trade;start=trade==null?0:PERIOD;
        if(trade!=null){check(warn,"barter requires the safe path");step=Step.SHOP;}
        prefix=trade!=null?"regional_bend_barter_":warn?"regional_bend_warn_":"regional_bend_";
        frames=(trade!=null?AtlasSmokePannier.SHOTS:warn?List.of("look","offer","warn","train","terrace","result","back"):
                List.of("look","train","melee","result","back")).stream().map(s->prefix+s).toList();
        feet=p.position();owner=p.getUUID();
        check(road!=null&&p.distanceToSqr(11721.5,71,8124.5)<.01,"fresh Sandford start required");
        active=new WeakReference<>(this);
    }
    @Override public List<String> frames(){return frames;}
    @SubscribeEvent public static void message(ClientChatReceivedEvent.System e){
        var a=active.get();
        if(a==null||e.isCanceled()||!(e.getMessage().getContents() instanceof TranslatableContents m))return;
        if(a.trade!=null)a.trade.message(m);
        if(!m.getKey().startsWith(KEY)||a.step.ordinal()>=Step.SAVE.ordinal())return;
        String key=m.getKey().substring(KEY.length());
        switch(key){
            case "offer"->a.offers++;
            case "warn"->a.orders++;
            case "win","loss","safe","hold"->a.news=key;
            case "late"->a.fault="missed the fork";
        }
    }
    @SubscribeEvent(priority=EventPriority.HIGHEST)
    public static void table(PlayerInteractEvent.RightClickBlock e){
        var a=active.get();
        if(a!=null&&a.trade!=null&&e.getEntity() instanceof ServerPlayer p&&a.owner.equals(p.getUUID()))
            a.trade.table(e,p);
    }
    @SubscribeEvent(priority=EventPriority.HIGHEST)
    public static void inspect(PlayerInteractEvent.EntityInteract e){
        var a=active.get();
        if(a==null||!(e.getEntity() instanceof ServerPlayer p)||!a.owner.equals(p.getUUID()))return;
        var r=BendJourney.get(p.serverLevel());var lead=r.scene.body(0);
        if(a.trade!=null&&e.getTarget() instanceof RoadMule mule){
            a.trade.inspect(e,p,mule,r);return;
        }
        long t=p.level().getGameTime();
        int n=++a.clicks;
        if(!a.warn||n>2||!r.choice(t)||r.warned()||a.step!=(n==1?Step.ASK:Step.WARN)||
                e.getHand()!=InteractionHand.MAIN_HAND||!p.getMainHandItem().isEmpty()||
                !p.onGround()||p.isShiftKeyDown()!=(n==2)||e.getTarget()!=lead||lead==null||
                !lead.getUUID().equals(a.actors[0])||p.distanceToSqr(lead)>3.4*3.4||!p.hasLineOfSight(lead)||
                n==2&&(t-a.asked<8||t-a.asked>200))
            a.fault="invalid warning "+n+" at "+t;
        if(n==1)a.asked=t;
        log("BEND_HAND batch="+r.batch()+" index="+n+" low="+p.isShiftKeyDown()+" at="+t+" lead="+a.actors[0]);
    }
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void hurt(LivingDamageEvent e){
        var a=active.get();
        if(a==null||!(e.getEntity() instanceof RoadFighter f)||f.level().isClientSide||
                !f.run().equals(a.batch)||e.getAmount()<=0||e.isCanceled())return;
        if(a.warn||!(e.getSource().getEntity() instanceof RoadFighter u)||!u.run().equals(a.batch)||
                !f.gateHostile(u)||!u.gateHostile(f)||u.gateSide()==f.gateSide()||
                e.getSource().getDirectEntity()!=u||!u.hasLineOfSight(f)||u.distanceTo(f)>2.4)
            a.fault="unauthorized encounter damage";
        a.blows.add(new Hit(f,f.getHealth()));
    }
    private void roster(ServerPlayer p,BendJourney r,long t){
        var l=p.serverLevel();
        for(var h:blows){
            float delta=h.health()-h.target().getHealth();
            if(delta>0){
                int i=h.target().slot();
                lost[i]+=delta;hitSides|=i<PACK?1:2;hits++;
            }
        }
        blows.clear();
        int count=0;
        for(int i=0;i<SIZE;i++){
            var body=r.scene.body(i);
            check(abs(20-lost[i]-r.hp(i))<.01,"nonphysical loss for "+i+" at "+t+" paid="+lost[i]+" hp="+r.hp(i));
            if(r.hp(i)==0){
                check(body==null||!body.isAlive(),"revived combatant "+i);
                continue;
            }
            if(body==null){
                check(!ready||step==Step.REJOIN,"visible body lost "+i+" tick="+t+" at "+p.position());
                continue;
            }
            count++;
            check(body.isAlive()&&body.level()==l&&l.getEntity(body.getUUID())==body&&
                    body.getHealth()==r.hp(i)&&!body.getBoundingBox().intersects(p.getBoundingBox()),"wrong body "+i);
            if(actors[i]==null){
                actors[i]=i==PACK?RoadMule.id(l,batch):RoadFighter.id(l,batch,i);
                check(body.distanceTo(p)>17&&t<start+DEPART,"materialized on top of traveller "+i+" at "+t);
            }
            check(actors[i].equals(body.getUUID())&&before[i]!=body.getId()&&
                    (ids[i]==0||ids[i]==body.getId()),"replaced body "+i);
            ids[i]=body.getId();
            if(i==PACK){
                check(body instanceof RoadMule m&&m.run().equals(batch)&&m.owner().equals(owner)&&
                        m.hasChest()&&!m.isVehicle(),"not the same loaded mule");
            }else{
                check(body instanceof RoadFighter f&&f.run().equals(batch)&&f.owner().equals(owner)&&
                        f.slot()==i&&f.gateSide()==BendScene.banner(i)&&!f.gateHostile(p)&&!f.visibleEnemy()&&
                        f.getCustomName()!=null&&f.getCustomName().getContents() instanceof TranslatableContents name&&
                        name.getKey().equals(KEY+(i<PACK?"guard":"raider")),"bad designation "+i);
            }
            var v=body.position();
            if(pos[i]!=null){
                double move=pos[i].subtract(v).horizontalDistance();
                check(move<(i==PACK?.65:1.3)&&abs(v.y-pos[i].y)<1.6,"nonwalking step "+i+" "+pos[i]+" -> "+v);
                travel[i]+=move;
            }
            pos[i]=v;
            var s=BendRoad.mile(v);
            if(i<=PACK){
                double u=BendRoad.side(v);
                if(warn&&s>1810&&s<1824&&u>14.5)apex|=1<<i;
                if(i==PACK||r.opened()<0)clearance=min(clearance,u);
            }
        }
        live=count;
        if(!ready&&live==SIZE){
            check(north&&station&&walked>706&&t<start+DEPART&&r.choice(t)&&r.hp(PACK)==20,"skipped public road");
            line=t;
            log("BEND_LINE batch="+batch+" at="+t+" early=true walked="+walked+" guards=2 pack=1 band=2");
            ready=true;
        }
        if(ready&&t%10==0&&step!=Step.REJOIN){
            int n=0;
            var area=p.getBoundingBox().inflate(95);
            for(var f:l.getEntitiesOfClass(Mob.class,area,e->e.isAlive()&&(e instanceof RoadFighter u&&
                    batch.equals(u.run())||e instanceof RoadMule m&&batch.equals(m.run())))){
                n++;check(ids[f instanceof RoadFighter u?u.slot():PACK]==f.getId(),"duplicate");
            }
            check(n==live,"duplicate count "+n+"/"+live);
        }
        if(!seen&&ready&&(warn?apex==7:hits>0)){
            log("BEND_CONTACT batch="+batch+" at="+t+" warn="+warn+" hits="+hits+
                    " terrace="+apex+" metre="+BendRoad.mile(pos[PACK]));
            seen=true;
        }
        if(result==Result.RUNNING&&r.result()!=Result.RUNNING){
            check(seen&&r.warned()==warn&&(r.opened()<0)==warn&&(r.result()==Result.SAFE)==warn&&
                    r.ended()==t&&(warn?hits==0&&apex==7&&live==SIZE:hits>0),"unwitnessed result "+r.result());
            log("BEND_RESULT batch="+batch+" at="+t+" result="+r.result()+" attackers="+hitSides+
                    " hits="+hits+" guards="+r.alive(false)+" band="+r.alive(true));
            result=r.result();
        }
    }
    @Override public void sample(ServerPlayer p){
        if(step==Step.SAVE||p.isRemoved())return;
        var l=p.serverLevel();var b=VoyageBook.get(l);var r=BendJourney.get(l);
        long t=l.getGameTime();
        double stride=p.position().subtract(feet).horizontalDistance();
        check(fault==null&&t==l.getDayTime()&&(last==0||t==last+1||step==Step.REJOIN&&t>last&&t-last<300)&&
                p.getUUID().equals(owner)&&p.isAlive()&&p.getHealth()==20&&!p.isPassenger()&&
                !p.getAbilities().mayfly&&!p.getAbilities().invulnerable&&p.gameMode.getGameModeForPlayer()==GameType.SURVIVAL&&
                (trade!=null||p.getInventory().isEmpty()&&b.coins(owner)==6)&&!p.isInWall()&&!p.isInWaterOrBubble()&&!b.locked()&&
                b.escorts.live(owner)==null&&b.contract(owner)==null&&stride<1.3&&abs(feet.y-p.getY())<2&&
                !r.locked()&&t<start+PERIOD,"unnatural trip "+last+" -> "+t+" "+feet+" -> "+p.position()+" "+fault);
        if(trade!=null){
            if(step==Step.REJOIN&&last+1<t){
                var saved=r.save(new CompoundTag()).getCompound("body"+PACK);
                log("RETURN_SPOT at="+t+" seen="+saved.getLong("seen")+" recent="+r.recent(PACK,t)+
                        " returning="+r.returning(PACK,t)+" feet="+r.placement(PACK,t));
            }
            trade.sample(p,b,r);
        }
        if(t<start){
            check(r.start()==0&&p.getX()>11240,"already at the bend on the first shift");
        }else{
            if(batch==null)batch=r.batch();
            check(r.start()==start&&batch.equals(r.batch())&&r.warned()==(clicks==2)&&(!r.warned()||warn),
                    "shift or order changed "+t);
        }
        if(p.distanceToSqr(11721.5,p.getY(),7996.5)<1)north=true;
        if(north&&p.distanceToSqr(11601.5,71.5,7996.5)<1.45)station=true;
        walked+=stride;last=t;feet=p.position();ordered=r.warned();shift=p.isShiftKeyDown();
        if(station&&p.getX()<11240)roster(p,r,t);
        if(step==Step.REJOIN&&live==r.alive(true)+r.alive(false)+1){
            snapshot(r,t,l.getDayTime());
            rejoined=true;
        }
        now=t;
    }
    CompoundTag snapshot(BendJourney r,long time,long day){
        check(!r.locked()&&r.ended()>=0&&r.result()==result&&r.warned()==warn&&batch.equals(r.batch())&&
                r.start()==start&&time==day&&time>=r.ended()&&time<start+PERIOD,"changed dispatch after outcome");
        var data=r.save(new CompoundTag());var receipt=new CompoundTag();
        receipt.putUUID("batch",batch);receipt.putString("result",result.name());receipt.putBoolean("warn",warn);
        receipt.putLong("opened",r.opened());receipt.putLong("end",r.ended());
        for(int i=0;i<SIZE;i++){
            check(abs(20-lost[i]-r.hp(i))<.01,"restored injury "+i);
            receipt.putFloat("hp"+i,r.hp(i));
            if(i!=PACK)receipt.putLong("swings"+i,data.getCompound("body"+i).getLongArray("effort")[2]);
        }
        return receipt;
    }
    boolean kit(ServerPlayer p,VoyageBook b){
        return trade==null?p.getInventory().isEmpty()&&b.coins(owner)==6:trade.saved(p,b);
    }
    boolean kit(CompoundTag player,BendJourney r)throws java.io.IOException{
        if(trade==null)return player.getList("Inventory",net.minecraft.nbt.Tag.TAG_COMPOUND).isEmpty();
        var path=save.resolve("data/crownatlas_voyages_v1.dat");
        var t=net.minecraft.nbt.NbtIo.readCompressed(path.toFile());
        return trade.disk(player,r,owner,VoyageBook.read(t.getCompound("data")));
    }
    private void next(Step to){age=0;sent=-1;step=to;}
    private boolean go(Minecraft mc,double x,double z,double radius){
        var done=walk.go(mc,x,z,radius);var p=mc.player;
        if(mc.options.keyUp.isDown()){
            mc.options.keySprint.setDown(step!=Step.APPROACH);
            mc.options.keyJump.setDown(p.onGround()&&p.horizontalCollision);
        }
        return done&&p.onGround();
    }
    private boolean road(Minecraft mc){
        var p=mc.player;
        double end=road.length()-1818;
        var a=road.at(134,target);
        while(target<end&&hypot(a.x()-p.getX(),a.z()-p.getZ())<4.7){
            target=min(end,target+.5);a=road.at(134,target);
        }
        return go(mc,a.x(),a.z(),.44)&&target==end;
    }
    private boolean point(Minecraft mc,double s,double u){
        var stop=BendRoad.point(s,u);
        return go(mc,stop.x,stop.z,.32);
    }
    private boolean photo(Minecraft mc,BiPredicate<Minecraft,String> shot,boolean positioned){
        if(!writing&&!positioned)return false;
        writing=!shot.test(mc,frames.get(photos));
        if(!writing)photos++;
        return !writing;
    }
    private Mob actor(Minecraft mc,int i){
        return ids[i]!=0&&mc.level.getEntity(ids[i]) instanceof Mob f&&f.isAlive()&&f.getUUID().equals(actors[i])?f:null;
    }
    private boolean face(Minecraft mc,Mob f){
        return f!=null&&walk.face(mc,f.getX(),f.getEyeY()-.19,f.getZ())&&mc.player.hasLineOfSight(f);
    }
    private void interact(Minecraft mc,BiPredicate<Minecraft,String> shot){
        boolean low=step==Step.WARN;
        mc.options.keyShift.setDown(low);
        var p=mc.player;var guard=actor(mc,0);
        boolean aim=face(mc,guard);
        if(sent<0){
            if(!aim||age<10||!p.onGround()||p.isShiftKeyDown()!=low||shift!=low||
                    !(mc.hitResult instanceof EntityHitResult h)||h.getEntity()!=guard)return;
            check(p.distanceTo(guard)<3.3&&mc.gameMode.interact(p,guard,InteractionHand.MAIN_HAND).consumesAction(),
                    "guard unavailable");
            sent=now;return;
        }
        if(photo(mc,shot,aim&&now>=sent+10&&offers==1&&orders==(low?1:0)&&ordered==low))
            next(low?Step.RETURN:Step.WARN);
    }
    private boolean fighting(Minecraft mc){
        if(!ready)return false;
        var aim=BendRoad.point(1812,7);
        if(!walk.face(mc,aim.x,aim.y+1.2,aim.z))return false;
        int sides=0;
        for(int i:new int[]{0,1,3,4}){
            var f=actor(mc,i);
            if(f!=null&&mc.player.hasLineOfSight(f))sides|=i<PACK?1:2;
        }
        return sides==3;
    }
    private boolean advanced(Mob pack){
        if(pack==null)return false;
        double s=BendRoad.mile(pack.position());
        return switch(result){
            case WIN->s>1817;case LOSS->BendRoad.side(pack.position())>13;
            case SAFE->s>1844;case HOLD->s<1786;
            default->false;
        };
    }
    @Override public boolean drive(Minecraft mc,BiPredicate<Minecraft,String> shot){
        if(step==Step.SAVE&&reload!=null){
            if(reload.rejoin(mc)){
                System.arraycopy(ids,0,before,0,SIZE);
                Arrays.fill(ids,0);Arrays.fill(pos,null);next(Step.REJOIN);
            }
            return false;
        }
        var p=mc.player;
        if(p==null||mc.level==null||mc.getOverlay()!=null)return false;
        walk.stop(mc);mc.options.keySprint.setDown(false);mc.options.keyJump.setDown(false);mc.options.keyShift.setDown(false);
        var pack=actor(mc,PACK);
        if(++age%240==0)log("BEND_WALK step="+step+" at="+now+" feet="+p.position()+" hp="+p.getHealth()+
                " live="+live+" pack="+(pack==null?"-":pack.position())+" result="+result+" shots="+photos);
        check(mc.screen==null&&fault==null&&RoadPulse.meter()<0&&age<(step==Step.SHOP?PERIOD:3000)&&now<start+PERIOD-80,
                "stuck "+step+" "+p.position()+" at "+now+" "+fault);
        switch(step){
            case SHOP->{if(trade.shop(mc,now,()->photo(mc,shot,true)))next(Step.NORTH);}
            case NORTH->{if(go(mc,11721.5,7996.5,.31))next(Step.WEST);}
            case WEST->{if(go(mc,11601.5,7996.5,.31))next(Step.ROAD);}
            case ROAD->{if(road(mc))next(Step.LOOK);}
            case LOOK->{
                if(photo(mc,shot,ready&&face(mc,actor(mc,3))&&age>=6))
                    next(warn?Step.APPROACH:Step.RETURN);
            }
            case APPROACH->{if(point(mc,1775,3.15))next(Step.ASK);}
            case ASK,WARN->interact(mc,shot);
            case RETURN->{if(point(mc,1808.5,0))next(Step.WAIT);}
            case WAIT->{
                if(photo(mc,shot,face(mc,pack)&&BendRoad.mile(pack.position())>1786&&now>start+DEPART))next(Step.SEE);
            }
            case SEE->{
                boolean view=warn?face(mc,pack)&&BendRoad.side(pack.position())>14.5:fighting(mc);
                if(photo(mc,shot,view&&seen))next(Step.FOLLOW);
            }
            case FOLLOW->{
                if(result==Result.RUNNING){
                    if(warn)face(mc,pack);else fighting(mc);
                    break;
                }
                boolean arrived=switch(result){
                    case LOSS->point(mc,1794,8);case HOLD->point(mc,1775,0);
                    case WIN,SAFE->point(mc,1841,0);default->false;
                };
                if(photo(mc,shot,arrived&&advanced(pack)&&face(mc,pack)&&
                        result.name().toLowerCase(Locale.ROOT).equals(news)))next(trade==null?Step.SAVE:Step.TRADE);
            }
            case TRADE->{if(trade.negotiate(mc,pack,now,()->photo(mc,shot,true)))next(Step.SAVE);}
            case SAVE->{
                if(age>12&&p.onGround())reload=AtlasSmokeFreeMarchSave.bend(mc,save,scratch,seed,this);
            }
            case REJOIN->{
                if(photo(mc,shot,rejoined&&age>12&&advanced(pack)&&face(mc,pack)))next(trade==null?Step.DONE:Step.REPEAT);
            }
            case REPEAT->{if(trade.retry(mc,pack,now,()->photo(mc,shot,true)))next(Step.DONE);}
            case DONE->{return age>5;}
        }
        return false;
    }
    @Override public void verify(ServerPlayer p){
        active.clear();
        var r=BendJourney.get(p.serverLevel());
        snapshot(r,p.level().getGameTime(),p.level().getDayTime());
        check(step==Step.DONE&&fault==null&&rejoined&&reload.done()&&seen&&ready&&north&&station&&
                line>0&&walked>824&&clearance>1.5&&travel[PACK]>(warn?73:30)&&photos==frames.size()&&
                clicks==(warn?2:0)&&offers==(warn?1:0)&&orders==(warn?1:0)&&
                (warn?hits==0&&apex==7&&result==Result.SAFE:hits>0&&result!=Result.SAFE)&&
                live==r.alive(false)+r.alive(true)+1&&VoyageBook.get(p.serverLevel()).coins(owner)==(trade==null?6:5),
                "incomplete observer "+travel[PACK]+" walked="+walked+" centre="+clearance+" clicks="+clicks);
        if(trade!=null)trade.verify(p,r,actors[PACK]);
        log("REGIONAL_BEND_OK batch="+batch+" result="+result+" mule="+actors[PACK]+" walked="+walked+
                " pack="+travel[PACK]+" clearance="+clearance+" clicks="+clicks+" hits="+hits+
                " terrace="+apex+" hp=20 silver="+(trade==null?6:5)+" neutral=true rejoined=true natural=true fixture=false");
    }
}
