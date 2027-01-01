package cn.crownatlas;

import java.lang.ref.WeakReference;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.BiPredicate;
import net.minecraft.client.Minecraft;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientChatReceivedEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import static cn.crownatlas.AtlasSmoke.*;
import static cn.crownatlas.WestPack.*;
import static cn.crownatlas.WestRoute.Plan;

/** Same unassisted opening as WEST_DAWN. Choose by walking through
 * one side of the fork. Never write the purse, mules, orders or time. */
@Mod.EventBusSubscriber(modid="crownatlas",value=Dist.CLIENT)
public final class AtlasSmokeWestPack implements AtlasSmokeRegional {
    private static volatile WeakReference<AtlasSmokeWestPack> active=new WeakReference<>(null);
    private static final String KEY="journey.crownatlas.west.pack.";
    private enum Step { DAWN,HANDOFF,NORTH,LOAD,READ,SIGN,FORK,UP,LEAD,TURN,PATH,MERGE,EAST,ARRIVE,RECEIVE,SAVE,CHECK,DONE }
    private final AtlasSmokeTrailWalk walk=new AtlasSmokeTrailWalk(false);
    private final List<String> frames;
    private AtlasSmokeWestDawn dawn;
    private final UUID owner;
    private final Path save;
    private final String scratch;
    private final long seed;
    private final boolean shelf;
    private volatile Step step=Step.DAWN;
    private volatile String fault;
    private UUID batch,animal;
    private long start,ended,asked,taken,paid;
    private Vec3 feet,pack;
    private double distance,hauled;
    private boolean crossed,again;
    private volatile long tick;
    private volatile int id=-1,side=-1,fee,clicks;
    private volatile boolean shift,signed,chosen,arrived,settled;
    private int hinted,preview,offers,started,turned,reached,received,repeat,age;
    private boolean writing;
    private long clicked=-1;
    private AtlasSmokeFreeMarchSave reload;

    AtlasSmokeWestPack(ServerPlayer p,Path save,String scratch,long seed,boolean shelf){
        this.save=save;this.scratch=scratch;this.seed=seed;this.shelf=shelf;owner=p.getUUID();
        dawn=new AtlasSmokeWestDawn(p);
        var all=new ArrayList<>(dawn.frames());
        for(String s:List.of("offer","lead","fork","haul","lamp","pay","again"))all.add("regional_west_pack_"+s);
        frames=List.copyOf(all);active=new WeakReference<>(this);
    }
    @Override public List<String> frames(){return frames;}
    private void amount(TranslatableContents text,int arg,int n){
        if(text.getArgs().length<=arg||!Integer.toString(n).equals(String.valueOf(text.getArgs()[arg])))
            fault="wrong pack quote "+text.getKey();
    }
    @SubscribeEvent public static void message(ClientChatReceivedEvent.System e){
        var a=active.get();
        if(a==null||e.isCanceled()||!(e.getMessage().getContents() instanceof TranslatableContents m)||
                !m.getKey().startsWith(KEY))return;
        switch(m.getKey().substring(KEY.length())){
            case "hint"->a.hinted++;
            case "normal","risk"->{
                if(m.getKey().equals(KEY+"risk")!=(a.side==2))a.fault="reversed road demand";
                a.amount(m,0,a.side==2?2:3);a.amount(m,1,a.side==2?3:2);a.preview++;
            }
            case "take"->a.offers++;
            case "start"->a.started++;
            case "lane"->{a.amount(m,1,a.fee);a.turned++;}
            case "ready"->a.reached++;
            case "paid"->{a.amount(m,0,a.fee);a.amount(m,1,6+a.fee);a.received++;}
            case "done"->a.repeat++;
            default->a.fault="unexpected freight reply "+m.getKey();
        }
    }
    @SubscribeEvent(priority=EventPriority.HIGHEST)
    public static void inspect(PlayerInteractEvent.EntityInteract e){
        var a=active.get();
        if(a==null||!(e.getEntity() instanceof ServerPlayer p)||!a.owner.equals(p.getUUID()))return;
        var l=p.serverLevel();var c=WestCampaign.get(l);var b=VoyageBook.get(l);
        long now=l.getGameTime();int n=++a.clicks;var row=b.westPack.current(c);
        var body=c.scene.freight.mule();
        if(n>4||a.step!=switch(n){case 1->Step.READ;case 2->Step.SIGN;case 3->Step.RECEIVE;default->Step.CHECK;}||
                e.getHand()!=InteractionHand.MAIN_HAND||!p.getMainHandItem().isEmpty()||!p.onGround()||
                p.isShiftKeyDown()!=(n==2)||body==null||e.getTarget()!=body||!body.onGround()||body.getId()!=a.id||
                !body.getUUID().equals(a.animal)||!p.hasLineOfSight(body)||p.distanceToSqr(body)>3.3*3.3||
                l.getEntitiesOfClass(RoadMule.class,p.getBoundingBox().inflate(6)).size()!=1||
                b.coins(a.owner)!=(n==4?6+a.fee:6)||n<=2&&(row!=null||body.distanceToSqr(LOAD)>.1)||
                n>=3&&(row==null||!row.arrived()||!a.crossed||body.distanceToSqr(LAMP)>.85*.85||
                        (row.paid()>0)!=(n==4))||n==2&&(now-a.asked<8||now-a.asked>200))
            a.fault="wrong saddlebag interaction "+n+" at "+p.position();
        if(n==1)a.asked=now;
        if(n==2)a.taken=now;
        if(n==3)a.paid=now;
        log("WEST_PACK_HAND step="+a.step+" at="+now+" index="+n+" low="+p.isShiftKeyDown()+
                " mule="+a.animal+" silver="+b.coins(a.owner));
    }
    @Override public void sample(ServerPlayer p){
        if(step==Step.SAVE||p.isRemoved())return;
        var l=p.serverLevel();var c=WestCampaign.get(l);var b=VoyageBook.get(l);long now=l.getGameTime();
        if(dawn!=null){
            dawn.sample(p);
            if(step!=Step.HANDOFF)return;
            dawn.verify(p);dawn=null;
            check(hinted==1&&b.westPack.current(c)==null&&b.westPack.vacant(c),"missing lead at the pass");
            batch=c.batch();animal=RoadMule.id(l,batch);feet=p.position();ended=c.fight().ended();
            side=c.fight().winner();fee=(side==2)==shelf?3:2;
            log("WEST_PACK_OPEN west="+batch+" end="+ended+" side="+side+" shelf="+shelf+
                    " fee="+fee+" mule="+animal+" hint=1");
            start=tick=now;return;
        }
        var stride=p.position().subtract(feet).horizontalDistance();
        check(fault==null&&owner.equals(p.getUUID())&&p.getHealth()==20&&p.isAlive()&&!p.isPassenger()&&
                !p.isInWall()&&!p.isInWaterOrBubble()&&!p.getAbilities().mayfly&&!p.getAbilities().invulnerable&&
                p.getInventory().isEmpty()&&p.gameMode.getGameModeForPlayer()==GameType.SURVIVAL&&
                rest(c,now)&&batch.equals(c.batch())&&side==c.fight().winner()&&ended==c.fight().ended()&&
                c.fight().ally(owner)==0&&!c.met(owner)&&!b.locked()&&b.contract(owner)==null&&b.escorts.live(owner)==null&&
                now==l.getDayTime()&&(now==tick+1||step==Step.CHECK&&now>tick&&now-tick<300)&&stride<1.3&&
                Math.abs(p.getY()-feet.y)<2,"unnatural freight walk "+p.position()+" now="+now+" prev="+tick+" "+fault);
        distance+=stride;feet=p.position();shift=p.isShiftKeyDown();
        var row=b.westPack.current(c);var body=c.scene.freight.mule();
        check((row!=null)==(clicks>=2)&&b.coins(owner)==(clicks>=3?6+fee:6)&&!WestArrows.sold(b,c),
                "free cargo, wrong fare or unrelated payment");
        if(body!=null){
            check(body.isAlive()&&body.getHealth()==20&&body.getUUID().equals(animal)&&body.owner().equals(owner)&&
                    body.run().equals(batch)&&body.hasChest()&&!body.isInWall()&&!body.isInWaterOrBubble()&&
                    body.getPassengers().isEmpty()&&body.hasCustomName()&&l.getEntity(animal)==body,
                    "missing, obstructed or wrong animal");
            if(id<0){id=body.getId();pack=body.position();}
            check(id==body.getId()&&body.position().subtract(pack).horizontalDistance()<.75&&
                    Math.abs(body.getY()-pack.y)<1.3,"moved or reset mule "+pack+" -> "+body.position());
            hauled+=body.position().subtract(pack).horizontalDistance();pack=body.position();
            if(row==null)check(body.distanceToSqr(LOAD)<.1,"left without an escort");
            if(row!=null&&pack.x>=11458&&pack.x<=11463&&!crossed){
                check(chosen&&sameLane(pack.z)&&sameLane(feet.z)&&p.distanceToSqr(body)<=11*11&&hauled>=42,
                        "cut across the wrong lane "+pack+" player="+feet);
                log("WEST_PACK_PASS at="+now+" muleX="+pack.x+" muleZ="+pack.z+" heroZ="+feet.z+
                        " walked="+distance+" led="+hauled);
                crossed=true;
            }
        }else check(id<0,"mule despawned in view");
        if(row!=null){
            check(row.who().equals(owner)&&row.signed()==taken&&row.paid()==paid&&
                    (row.route()==null||row.route()==(shelf?Plan.DETOUR:Plan.PASS)&&row.wage()==fee),
                    "wrong physical route, signature or price");
            signed=true;
            if(row.route()!=null&&!chosen){
                check(pack.x<11429&&sameLane(feet.z),"wrong fork "+pack+" "+feet);
                var restored=VoyageBook.read(b.save(new CompoundTag()));
                check(!restored.locked()&&row.equals(restored.westPack.current(c)),"lost first turn on encode");
                log("WEST_PACK_LANE at="+now+" path="+row.route()+" fee="+row.wage()+" foot="+feet);
                chosen=true;
            }
            arrived=row.arrived();settled=row.paid()!=0;
            if(arrived)check(crossed&&hauled>=110,"skipped crossing");
        }
        tick=now;
    }
    private boolean sameLane(double z){return shelf?z<7995.6:z>=7995.6;}

    CompoundTag snapshot(VoyageBook b,WestCampaign c,long time,long day){
        var r=b.westPack.current(c);
        check(!b.locked()&&time==day&&rest(c,time)&&batch.equals(c.batch())&&c.fight().ended()==ended&&
                c.fight().winner()==side&&c.fight().ally(owner)==0&&r!=null&&r.arrived()&&r.paid()==paid&&paid>0&&
                r.who().equals(owner)&&r.signed()==taken&&r.wage()==fee&&r.route()==(shelf?Plan.DETOUR:Plan.PASS)&&
                b.coins(owner)==6+fee&&!WestArrows.sold(b,c),"missing payment or changed branch across save");
        var saved=b.save(new CompoundTag());
        check(saved.getInt("version")==25&&saved.contains("westPack"),"missing wrapped receipt");
        return saved.getCompound("westPack");
    }
    private void next(Step s){age=0;clicked=-1;step=s;}
    private boolean photo(Minecraft mc,BiPredicate<Minecraft,String> shot,String title,boolean ok){
        if(!writing&&!ok)return false;
        writing=!shot.test(mc,"regional_west_pack_"+title);return !writing;
    }
    private RoadMule visible(Minecraft mc){
        return id>=0&&mc.level.getEntity(id) instanceof RoadMule m&&m.getUUID().equals(animal)&&m.isAlive()?m:null;
    }
    private boolean go(Minecraft mc,double x,double z,boolean escort){
        var p=mc.player;var m=visible(mc);
        if(escort&&(m==null||p.distanceTo(m)>6.8&&p.getX()>=m.getX()))return false;
        boolean there=walk.go(mc,x,z,.45);
        if(mc.options.keyUp.isDown()){
            mc.options.keySprint.setDown(!escort||p.getX()<m.getX()+2);
            mc.options.keyJump.setDown(p.onGround()&&p.horizontalCollision);
        }
        return there&&p.onGround();
    }
    private void read(Minecraft mc,BiPredicate<Minecraft,String> shot){
        var p=mc.player;var m=visible(mc);boolean low=step==Step.SIGN;
        mc.options.keyShift.setDown(low);
        if(m==null)return;
        boolean aim=walk.face(mc,m.getX(),m.getY()+1.05,m.getZ());
        if(clicked<0){
            if(age<12||!p.onGround()||!aim||p.isShiftKeyDown()!=low||shift!=low||
                    !p.getMainHandItem().isEmpty()||!(mc.hitResult instanceof EntityHitResult h)||h.getEntity()!=m)return;
            check(p.distanceTo(m)<3.3&&p.hasLineOfSight(m)&&
                    mc.gameMode.interact(p,m,InteractionHand.MAIN_HAND).consumesAction(),"unreachable saddlebags");
            clicked=tick;return;
        }
        if(tick-clicked<12)return;
        switch(step){
            case READ->{if(photo(mc,shot,"offer",aim&&preview==1&&offers==1&&!signed))next(Step.SIGN);}
            case SIGN->{if(photo(mc,shot,"lead",aim&&started==1&&signed))next(Step.FORK);}
            case RECEIVE->{if(photo(mc,shot,"pay",aim&&received==1&&settled))next(Step.SAVE);}
            case CHECK->{if(photo(mc,shot,"again",aim&&repeat==1&&settled))next(Step.DONE);}
            default->throw new IllegalStateException();
        }
    }
    @Override public boolean drive(Minecraft mc,BiPredicate<Minecraft,String> shot){
        if(step==Step.DAWN){
            if(dawn.drive(mc,shot))next(Step.HANDOFF);
            return false;
        }
        if(step==Step.HANDOFF){if(tick>0)next(Step.NORTH);return false;}
        if(step==Step.SAVE&&reload!=null){
            if(reload.rejoin(mc)){id=-1;again=true;next(Step.CHECK);}
            return false;
        }
        var p=mc.player;
        if(p==null||mc.level==null||mc.getOverlay()!=null)return false;
        walk.stop(mc);mc.options.keyJump.setDown(false);mc.options.keyShift.setDown(false);mc.options.keySprint.setDown(false);
        var m=visible(mc);
        if(++age%125==0)log("WEST_PACK_WALK step="+step+" at="+tick+" feet="+p.position()+
                " mule="+(m==null?"absent":m.position())+" clicked="+clicked+" chosen="+chosen);
        check(fault==null&&age<760&&tick-start<3200,"stalled haul "+step+" "+p.position()+" "+fault);
        switch(step){
            case NORTH->{if(go(mc,11484.5,7998.45,false))next(Step.LOAD);}
            case LOAD->{if(go(mc,11415.65,8002.8,false))next(Step.READ);}
            case READ,SIGN,RECEIVE,CHECK->read(mc,shot);
            case FORK->{if(go(mc,11426.5,8000.3,true))next(shelf?Step.UP:Step.LEAD);}
            case UP->{if(go(mc,11426.5,7991.45,true))next(Step.LEAD);}
            case LEAD->{if(go(mc,11442.5,shelf?7990.9:8000.25,true))next(Step.TURN);}
            case TURN->{
                if(m!=null&&photo(mc,shot,"fork",chosen&&turned==1&&walk.face(mc,m.getX(),m.getY()+1,m.getZ())))
                    next(Step.PATH);
            }
            case PATH->{
                if(go(mc,11480.5,shelf?7992.5:7998.45,true))next(Step.MERGE);
            }
            case MERGE->{
                if(m!=null&&photo(mc,shot,"haul",walk.face(mc,m.getX(),m.getY()+1,m.getZ())))next(Step.EAST);
            }
            case EAST->{if(go(mc,11526.5,7997.7,true))next(Step.ARRIVE);}
            case ARRIVE->{
                if(m!=null&&photo(mc,shot,"lamp",walk.face(mc,m.getX(),m.getY()+1.1,m.getZ())&&
                        age>25&&arrived&&reached==1&&!settled))next(Step.RECEIVE);
            }
            case SAVE->{
                if(age>10&&p.onGround()&&!p.isShiftKeyDown())reload=AtlasSmokeFreeMarchSave.westPack(mc,save,scratch,seed,this);
            }
            case DONE->{return age>6;}
        }
        return false;
    }
    @Override public void verify(ServerPlayer p){
        active.clear();
        var l=p.serverLevel();var c=WestCampaign.get(l);var b=VoyageBook.get(l);
        snapshot(b,c,l.getGameTime(),l.getDayTime());
        check(fault==null&&step==Step.DONE&&reload.done()&&again&&id>=0&&clicks==4&&crossed&&
                hinted==1&&preview==1&&offers==1&&started==1&&turned==1&&reached==1&&received==1&&repeat==1&&
                distance>200&&hauled>110&&p.getInventory().isEmpty(),"incomplete cartage "+fault);
        log("REGIONAL_WEST_PACK_OK west="+batch+" mule="+animal+" route="+(shelf?"DETOUR":"PASS")+
                " walked="+distance+" led="+hauled+" clicks=4 paid="+fee+" silver="+b.coins(owner)+
                " rejoined=true duplicate=false neutral=true fixture=false");
    }
}
