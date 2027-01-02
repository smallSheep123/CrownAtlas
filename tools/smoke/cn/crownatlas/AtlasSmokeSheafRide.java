package cn.crownatlas;

import java.lang.ref.WeakReference;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.BiPredicate;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.animal.horse.Horse;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientChatReceivedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import static cn.crownatlas.AtlasSmoke.*;
import static java.lang.Math.*;

/** Whole first day. Nothing here issues a world order, creates a rider or
 * sets the clock. The same horse and inventory cross a real server restart. */
@Mod.EventBusSubscriber(modid="crownatlas",value=Dist.CLIENT)
public final class AtlasSmokeSheafRide implements AtlasSmokeRegional {
    private static final String PREFIX="regional_sheaf_ride_",DEAL="journey.crownatlas.west.arrows.";
    private static volatile WeakReference<AtlasSmokeSheafRide> active=new WeakReference<>(null);
    private static final List<String> EXTRA=List.of("road","ridge","file","watch","fight","return","rider","offer","paid","done");
    private enum Step { SHOP, CHECK, MOUNT, RIDE, RIDGE, ROAD, TURN, WATCH, FIGHT, CAMP, CLOSE,
                        RIDER, DOWN, NEAR, OFFER, PAID, DONE, FINISH }
    private final AtlasSmokeSheafMount market;
    private final List<String> shots;
    private final CoachMotion.Line road=CoachMotion.route(123,134);
    private final AtlasSmokeTrailWalk walk=new AtlasSmokeTrailWalk(false);
    private final UUID owner;
    private volatile Step step=Step.SHOP;
    private volatile long tick;
    private long began,ended;
    private UUID horse,batch,recipient;
    private volatile int animal,customer=-1,actor;
    private int winner,full;
    private volatile int neighbours;
    private Vec3 last;
    private volatile boolean ready,riding,down,sold,low,engaged;
    private volatile String reply;
    private double trail,target=126;
    private boolean pending;
    private int age,number;
    private long sent=-1,lookout;

    AtlasSmokeSheafRide(ServerPlayer p,Path save,String scratch,long seed){
        market=new AtlasSmokeSheafMount(p,save,scratch,seed,new AtlasSmokeGoldArrows());
        owner=p.getUUID();
        var list=new ArrayList<>(market.frames());
        for(var label:EXTRA)list.add(PREFIX+label);
        shots=List.copyOf(list);
    }
    @Override public List<String> frames(){return shots;}

    @SubscribeEvent public static void message(ClientChatReceivedEvent.System event){
        var a=active.get();
        if(a==null||event.isCanceled()||!(event.getMessage().getContents() instanceof TranslatableContents msg))return;
        String key=msg.getKey();
        if(!key.startsWith(DEAL)||key.equals(DEAL+"hint"))return;
        a.reply=key.substring(DEAL.length());
    }
    @Override public void sample(ServerPlayer p){
        if(step==Step.SHOP){market.sample(p);return;}
        var l=p.serverLevel();
        var b=VoyageBook.get(l);
        long now=l.getGameTime();
        if(!ready){
            market.verify(p);
            horse=b.mounts.owned(owner);animal=l.getEntity(horse).getId();
            began=now;
            active=new WeakReference<>(this);
            log("SHEAF_RIDE_OUT horse="+horse+" at="+now+" silver=0 arrows=12 feet="+p.position());
        }else{
            var d=p.position().subtract(last);
            check(now==tick+1&&d.horizontalDistance()<2&&abs(d.y)<2.5,
                    "ride gap "+tick+" -> "+now+" at "+last+" -> "+p.position());
            if(p.isPassenger())trail+=d.horizontalDistance();
        }
        last=p.position();tick=now;low=p.isShiftKeyDown();
        check(p.getUUID().equals(owner)&&p.isAlive()&&!p.isInWall()&&!p.isInWaterOrBubble()&&
                l.getGameRules().getBoolean(GameRules.RULE_DAYLIGHT)&&l.getDayTime()==now&&
                !p.getAbilities().mayfly&&!p.getAbilities().invulnerable&&
                p.gameMode.getGameModeForPlayer()==GameType.SURVIVAL&&!b.locked()&&
                b.contract(owner)==null&&b.escorts.live(owner)==null&&b.parcels.ticket(owner)==null&&
                horse.equals(b.mounts.owned(owner))&&l.getEntity(horse) instanceof Horse h&&
                h.getId()==animal&&h.isAlive()&&h.isSaddled()&&SaddleYard.owned(owner,h)&&
                !h.isInWall()&&!h.isInWaterOrBubble(),"wrong rider, clock or animal at "+last+" t="+now+
                " hp="+p.getHealth()+" food="+p.getFoodData().getFoodLevel()+" day="+l.getDayTime());
        if(p.isPassenger()){
            check(!down&&p.getVehicle().getId()==animal&&p.getVehicle().getControllingPassenger()==p,
                    "wrong animal");
            riding=true;
        }else if(riding){
            check(step.ordinal()>=Step.DOWN.ordinal(),"lost horse at "+last);
            down=true;
        }
        var c=WestCampaign.get(l);var ford=SandFront.get(l);
        check(!ford.locked()&&!c.locked()&&ford.allegiance(owner)==0,"unexpected enlistment");
        if(!sold&&b.coins(owner)>0){
            check(step==Step.PAID&&low&&down&&p.onGround()&&customer>=0&&p.distanceToSqr(c.scene.fighter(customer))<21,
                    "unearned money");
            sold=true;
        }
        var bag=p.getInventory();
        check(b.coins(owner)==(sold?4:0)&&bag.countItem(Items.ARROW)==(sold?0:12)&&
                (sold?bag.isEmpty():bag.getItem(0).getCount()==12&&!bag.getItem(0).hasTag())&&
                WestArrows.sold(b,c)==sold&&p.getMainHandItem().isEmpty(),"wrong purse or bundle");
        if((now-began)%500==1)log("SHEAF_RIDE_STEP step="+step+" at="+now+" metres="+round(trail)+
                " feet="+last+" plan="+c.plan()+" phase="+c.phase());
        if(now>=16400&&c.fight()!=null)observe(p,c,now);
        check(now<=16620||batch!=null,"no independent call at "+last);
        ready=true;
    }

    private void observe(ServerPlayer p,WestCampaign c,long now){
        var w=c.fight();
        check(w.ally(owner)==0&&!w.withdrawn(owner)&&!w.pact()&&
                c.started()==16400&&w.opened()==17400,"wrong natural order");
        if(batch==null){
            batch=c.batch();
            log("SHEAF_RIDE_CALL batch="+batch+" at="+c.started()+" war="+w.opened()+" rider="+last);
        }
        check(batch.equals(c.batch()),"switched battle");
        if(w.ended()==0){
            int men=0;
            for(int i=0;i<24;i++){
                var u=c.scene.fighter(i);
                if(u==null)continue;
                men++;
                if(SandFront.side(i)==1&&now<17400&&p.isPassenger()&&p.distanceToSqr(u)<26*26&&p.hasLineOfSight(u)){
                    neighbours++;
                    break;
                }
            }
            if(now>=17400&&c.scene.attended(batch)){
                full=max(full,men);
                engaged=w.startedFighting();
            }
            return;
        }
        if(ended==0){
            ended=w.ended();winner=w.winner();
            check(neighbours>0&&full>=20&&winner>0&&w.alive(winner)>0&&w.alive(1)+w.alive(2)<24,
                    "missed column or unconfirmed result "+neighbours+" "+full+" "+winner);
            log("SHEAF_RIDE_END batch="+batch+" at="+ended+" side="+winner+" alive="+w.alive(winner)+
                    " beside="+neighbours+" peak="+full+" neutral=true");
        }
        check(w.ended()==ended&&winner==w.winner()&&now<ended+WestCampaign.CAMP,"camp expired");
        if(customer<0&&step==Step.CAMP&&now-ended>=320){
            int chosen=-1;double distance=Double.MAX_VALUE;
            for(int i=0;i<24;i++){
                var u=c.scene.fighter(i);
                if(u==null||SandFront.side(i)!=winner||!WestMelee.inside(u.position())||!p.hasLineOfSight(u))continue;
                if(p.distanceToSqr(u)<distance){chosen=i;distance=p.distanceToSqr(u);}
            }
            if(chosen<0)return;
            var u=c.scene.fighter(chosen);
            recipient=u.getUUID();actor=u.getId();
            check(u.run().equals(SandFront.group(batch,chosen))&&u.owner().equals(owner),"not the same company");
            customer=chosen;
            log("SHEAF_RIDE_UNIT batch="+batch+" index="+chosen+" id="+recipient+" at="+now);
        }
        if(customer>=0){
            var u=c.scene.fighter(customer);
            check(u!=null&&u.getId()==actor&&u.getUUID().equals(recipient)&&!u.gateHostile(p)&&
                    w.hp(customer)>0&&SandFront.side(customer)==winner,"lost customer");
        }
    }

    private void next(Step s){sent=-1;age=0;reply=null;step=s;}
    private boolean photo(Minecraft mc,BiPredicate<Minecraft,String> take,boolean ok){
        if(!pending&&!ok)return false;
        pending=!take.test(mc,PREFIX+EXTRA.get(number));
        if(pending)return false;
        number++;return true;
    }
    private boolean advance(Minecraft mc,double end){
        var p=mc.player;
        var a=road.at(123,target);
        while(target<end&&hypot(a.x()-p.getX(),a.z()-p.getZ())<4.9){
            target=min(end,target+.5);
            a=road.at(123,target);
        }
        return walk.go(mc,a.x(),a.z(),.62)&&target==end;
    }
    private RoadFighter buyer(Minecraft mc){
        return customer>=0&&mc.level.getEntity(actor) instanceof RoadFighter u&&
                u.getUUID().equals(recipient)&&u.isAlive()?u:null;
    }
    private void deal(Minecraft mc,BiPredicate<Minecraft,String> take){
        var p=mc.player;var u=buyer(mc);
        boolean crouch=step==Step.PAID||step==Step.DONE;
        mc.options.keyShift.setDown(crouch);
        if(u==null)return;
        boolean aim=walk.face(mc,u.getX(),u.getY()+1.18,u.getZ());
        boolean saddle=step==Step.RIDER;
        check(p.isPassenger()==saddle,"wrong seat for "+step);
        if(sent<0){
            if(!aim||age<14||!saddle&&!p.onGround()||low!=crouch||p.isShiftKeyDown()!=crouch||
                    !(mc.hitResult instanceof EntityHitResult hit)||hit.getEntity()!=u)return;
            sent=tick;
            check(p.distanceToSqr(u)<20.25&&p.getMainHandItem().isEmpty()&&p.hasLineOfSight(u)&&
                    mc.gameMode.interact(p,u,InteractionHand.MAIN_HAND).consumesAction(),"interaction failed");
            return;
        }
        if(reply==null||tick-sent<10)return;
        String k=step.name().toLowerCase(java.util.Locale.ROOT);
        boolean paid=step==Step.PAID||step==Step.DONE;
        check(k.equals(reply)&&paid==sold,"wrong reply "+step+" "+reply+" "+sold);
        if(photo(mc,take,aim&&p.getInventory().countItem(Items.ARROW)==(sold?0:12))){
            log("SHEAF_RIDE_DEAL step="+step+" at="+sent+" index="+customer+" mounted="+saddle+
                    " crouched="+crouch+" arrows="+(paid?0:12)+" silver="+(paid?4:0)+" answer="+reply);
            next(switch(step){case RIDER->Step.DOWN;case OFFER->Step.PAID;case PAID->Step.DONE;default->Step.FINISH;});
        }
    }
    @Override public boolean drive(Minecraft mc,BiPredicate<Minecraft,String> take){
        if(step==Step.SHOP){
            if(market.drive(mc,take))next(Step.CHECK);
            return false;
        }
        if(mc.player==null||mc.level==null||mc.getOverlay()!=null)return false;
        var p=mc.player;
        walk.stop(mc);mc.options.keyShift.setDown(false);mc.options.keyJump.setDown(false);
        check(++age<(step==Step.RIDE?6800:2300)&&mc.screen==null,
                "ride timeout "+step+" target="+target+" feet="+p.position()+" reply="+reply+" at="+tick);
        switch(step){
            case CHECK->{if(ready)next(Step.MOUNT);}
            case MOUNT->{
                if(p.isPassenger()&&riding){next(Step.RIDE);break;}
                if(!(mc.level.getEntity(animal) instanceof Horse h)||!walk.face(mc,h.getX(),h.getY()+1.1,h.getZ()))break;
                if(!p.isPassenger()&&age%15==1&&mc.hitResult instanceof EntityHitResult hit&&hit.getEntity()==h)
                    mc.gameMode.interact(p,h,InteractionHand.MAIN_HAND);
            }
            case RIDE->{
                if(number==0&&target>1160){
                    if(photo(mc,take,true))log("SHEAF_RIDE_MID t="+tick+" ridden="+trail);
                }else if(advance(mc,2029)){
                    lookout=tick;next(Step.RIDGE);
                }
            }
            case RIDGE->{
                boolean view=walk.face(mc,11364,91,8005);
                if(number==1)photo(mc,take,age>10&&view);
                // A short lookout above the road. Stay clear of the old
                // patrol's tents. The game keeps ticking throughout.
                if(number==2&&tick>=16400){
                    log("SHEAF_RIDE_RIDGE from="+lookout+" to="+tick+" feet="+p.position());
                    next(Step.ROAD);
                }
            }
            case ROAD->{
                if(number==2&&target>2169&&neighbours>0){
                    if(photo(mc,take,true))log("SHEAF_RIDE_FILE at="+tick+" seen="+neighbours+" ridden="+trail);
                }else if(advance(mc,2228.2)){
                    check(number==3,"did not pass the advancing file");next(Step.TURN);
                }
            }
            case TURN->{if(walk.go(mc,WestRoute.WATCH.x,WestRoute.WATCH.z,.6))next(Step.WATCH);}
            case WATCH->{
                boolean aim=walk.face(mc,11460.5,79.8,8024.5);
                if(photo(mc,take,age>18&&aim))next(Step.FIGHT);
            }
            case FIGHT->{
                boolean aim=walk.face(mc,11460.5,79.6,8024.5);
                if(photo(mc,take,aim&&engaged&&tick>17580))next(Step.CAMP);
            }
            case CAMP->{
                var u=buyer(mc);
                if(u!=null&&photo(mc,take,walk.face(mc,u.getX(),u.getEyeY(),u.getZ())&&p.hasLineOfSight(u)))next(Step.CLOSE);
            }
            case CLOSE,NEAR->{
                var u=buyer(mc);
                if(u!=null&&walk.go(mc,u.getX(),u.getZ(),step==Step.CLOSE?2.9:2.15))
                    next(step==Step.CLOSE?Step.RIDER:Step.OFFER);
            }
            case DOWN->{
                if(p.isPassenger())mc.options.keyShift.setDown(true);
                else if(down&&p.onGround()&&age>10)next(Step.NEAR);
            }
            case RIDER,OFFER,PAID,DONE->deal(mc,take);
            case FINISH->{return age>=10&&p.onGround()&&!low;}
            default->throw new IllegalStateException("bad rider step "+step);
        }
        return false;
    }

    @Override public void verify(ServerPlayer p){
        var b=VoyageBook.get(p.serverLevel());
        var tag=b.save(new net.minecraft.nbt.CompoundTag()).getCompound("westArrows");
        check(step==Step.FINISH&&number==EXTRA.size()&&riding&&down&&sold&&customer>=0&&
                batch.equals(tag.getUUID("batch"))&&owner.equals(tag.getUUID("owner"))&&
                tag.getInt("index")==customer&&tag.getInt("side")==winner&&tag.getLong("end")==ended&&
                p.getInventory().isEmpty()&&b.coins(owner)==4&&trail>=2080&&trail<2190&&
                horse.equals(b.mounts.owned(owner))&&p.distanceToSqr(p.serverLevel().getEntity(horse))<36&&
                tick-began>4500&&tick<24000,"incomplete field sale "+trail);
        active.clear();
        log("REGIONAL_SHEAF_RIDE_OK horse="+horse+" batch="+batch+" at="+tick+" ridden="+trail+
                " arrows=0 silver=4 owner=true neutral=true duplicate=false natural=true fixture=false");
    }
}
