package cn.crownatlas;

import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.stats.Stats;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import static cn.crownatlas.AtlasSmoke.*;
import static cn.crownatlas.Rations.*;
import static java.lang.Math.*;

/** One observer in adventure mode. No injected offer, stock, clock, inventory,
 * player motion, actor placement, experience or settlement. */
@Mod.EventBusSubscriber(modid="crownatlas",value=Dist.CLIENT)
public final class AtlasSmokeRations {
    private static volatile AtlasSmokeRations active;
    private final ServerLevel level;
    private final UUID id;
    private final Kind meal;
    private final String surveyView;
    private final UUID seller,worker;
    private Vec3 last,clientLast;
    private volatile double clientPeak,clientWalking;
    private final int startCm,startJumps;
    private static int onFoot(ServerPlayer p){
        return p.getStats().getValue(Stats.CUSTOM.get(Stats.WALK_ONE_CM))+
                p.getStats().getValue(Stats.CUSTOM.get(Stats.SPRINT_ONE_CM));
    }
    private int ticks;
    private double walked,loaded,peak;
    private boolean gate,road,pier;
    private volatile int shop=-1,rosa=-1,confirmed;
    private volatile RuntimeException failed;
    private int step,age,leg,aimed,idle,pictures,waiting;
    private boolean crossed,seenBag;
    private int bagAge;
    private CompletableFuture<Boolean> bagFrame;
    private CompletableFuture<Boolean> photo;
    private static final double[][] ROUTE={
        {-12308.5,11683.5},{-12304.5,11683.5},{-12304.5,11796.5},
        {-12304.5,11902.5},{-12304.5,11945.5},{-12278.5,11945.5}
    };
    static boolean matches(AtlasSmokeViews.View view){return view.name().equals("sky_ration_walk")||view.name().equals("sky_ration_apple")||AtlasSmokeMealShift.matches(view);}
    static void begin(ServerPlayer p,AtlasSmokeField.Mark mark){
        if(AtlasSmokeMealShift.matches(mark.view()))AtlasSmokeMealShift.begin(p,mark);
        else active=new AtlasSmokeRations(p,mark);
    }
    private AtlasSmokeRations(ServerPlayer p,AtlasSmokeField.Mark mark){
        level=p.serverLevel();id=p.getUUID();last=mark.position();
        surveyView=mark.view().name();
        meal=surveyView.equals("sky_ration_apple")?Kind.APPLE:Kind.BREAD;
        startCm=onFoot(p);startJumps=p.getStats().getValue(Stats.CUSTOM.get(Stats.JUMP));
        seller=Wayfarer.stableId(level,meal.seller);
        worker=Wayfarer.stableId(level,DESTINATION);
        check(VoyageBook.get(level).rations.revision()==0,"fresh provision ledger required");
    }
    @SubscribeEvent public static void close(net.minecraftforge.event.server.ServerStoppedEvent event){
        if(active!=null&&active.level.getServer()==event.getServer())active=null;
    }
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void sample(TickEvent.ServerTickEvent e){
        var s=active;
        if(s==null||s.failed!=null||e.phase!=TickEvent.Phase.END||s.level.getServer()!=e.getServer())return;
        try{s.observe(e.getServer().getPlayerList().getPlayer(s.id));}catch(RuntimeException ex){s.failed=ex;}
    }
    private void observe(ServerPlayer p){
        check(++ticks<3260&&p!=null&&p.level()==level&&p.isAlive()&&!p.getAbilities().flying&&
                p.gameMode.getGameModeForPlayer()==GameType.ADVENTURE&&!p.isInWaterOrBubble()&&!p.isPassenger()&&
                level.getForcedChunks().isEmpty(),"ration walk t="+ticks+" at="+last+" step="+step+" leg="+leg);
        var here=p.position();
        double move=here.subtract(last).horizontalDistance();
        peak=max(move,peak);walked+=move;
        // The integrated server sometimes receives two or more ordinary
        // steps in one poll. Test each actual step on the client and verify
        // cumulative displacement plus the server's own walk statistics.
        check(move<1.32&&abs(here.y-last.y)<1.1&&walked<=clientWalking+.77&&
                p.getStats().getValue(Stats.CUSTOM.get(Stats.JUMP))==startJumps,
                "ration shortcut "+last+" -> "+here+" client="+clientWalking+" server="+walked);
        last=here;
        var book=VoyageBook.get(level);
        var r=book.rations;
        int rev=(int)r.revision();
        check(!book.locked()&&rev>=confirmed&&rev<=confirmed+1&&rev<=4&&!book.assigned(p)&&
                book.market().pack(id).isEmpty(),"unrelated port transaction");
        boolean worn=rev==1||rev==3;
        long expected=rev==4?8:worn?5:6;
        check(book.coins(id)==expected&&Rations.parcel(r.emblem(id))==(worn?meal:null)&&
                r.left(meal,level.getDayTime())==(rev==0||rev==2?4:3),"wrong wallet or slot rev="+rev);
        if(rev==3){
            loaded+=move;
            if(abs(here.x+12304.5)<1.4){
                if(abs(here.z-11821.5)<1.5)gate=true;
                if(abs(here.z-11860)<1.5&&gate)road=true;
                if(abs(here.z-11945.5)<1.5&&road)pier=true;
            }
        }
        if(level.getEntity(seller) instanceof Wayfarer w&&w.isAlive()){
            if(rev<=3&&here.z<11684)check(shop<0||shop==w.getId(),"seller replaced mid-round");
            shop=w.getId();
        }
        if(level.getEntity(worker) instanceof Wayfarer w&&w.isAlive()){
            check(rosa<0||rosa==w.getId(),"foreman replaced in sight");
            rosa=w.getId();
        }
        if(confirmed!=rev||ticks%180==0)
            log("RATION_MARK t="+ticks+" receipt="+rev+" silver="+expected+" carried="+loaded+" here="+here+
                    " seller="+shop+" foreman="+rosa+" leg="+leg);
        confirmed=rev;
    }
    static boolean drive(Minecraft mc){
        var s=active;
        if(s==null)return AtlasSmokeMealShift.drive(mc);
        if(s.failed!=null)throw s.failed;
        if(mc.level==null||mc.player==null||mc.gameMode==null||mc.getOverlay()!=null)return false;
        return s.client(mc);
    }
    private boolean face(Minecraft mc,double dx,double dy,double dz){
        var p=mc.player;
        float yaw=(float)toDegrees(atan2(-dx,dz));
        p.setYRot(Mth.approachDegrees(p.getYRot(),yaw,16));p.setYHeadRot(p.getYRot());
        p.setXRot((float)toDegrees(atan2(-dy,hypot(dx,dz))));
        return abs(Mth.wrapDegrees(yaw-p.getYRot()))<2;
    }
    private boolean walk(Minecraft mc,double x,double z){
        double dx=x-mc.player.getX(),dz=z-mc.player.getZ(),distance=hypot(dx,dz);
        if(distance<.37)return ++idle>=3;
        idle=0;
        if(face(mc,dx,-distance*.079,dz))mc.options.keyUp.setDown(true);
        return false;
    }
    private void advance(){step++;age=aimed=waiting=0;}
    private void take(Minecraft mc,String key){
        check(photo==null,"parallel evidence");
        photo=AtlasSmokePackTurn.capture(mc,AtlasSmokeSeries.photo(surveyView,"ration_"+key));
    }
    private void bag(Minecraft mc){
        check(++bagAge<200,"inventory key not accepted");
        if(bagAge==1){
            check(mc.screen==null,"dialogue still active");
            net.minecraft.client.KeyMapping.click(mc.options.keyInventory.getKey());
            return;
        }
        if(mc.screen==null)return;
        check(mc.screen instanceof net.minecraft.client.gui.screens.inventory.InventoryScreen,"unexpected inventory overlay");
        var ui=(net.minecraft.client.gui.screens.inventory.InventoryScreen)mc.screen;
        if(bagAge<10)return;
        if(bagFrame==null){
            int top=ui.getGuiTop(),fontHeight=mc.font.lineHeight;
            int above=RationClient.rows(top,fontHeight),below=RationClient.rows(ui.height-top-ui.getYSize(),fontHeight);
            var name=RationWire.msg(meal.key);
            int full=mc.font.split(RationWire.msg("route",name),ui.width-14).size();
            int rows=full<=above+below?full:mc.font.split(RationWire.msg("short",name),ui.width-14).size();
            int split=RationClient.upper(rows,above,below);
            check(split>=0&&rows>0,"route will not fit");
            log("RATION_BAG width="+ui.width+" height="+ui.height+" full="+full+" rows="+rows+" above="+split+
                    " below="+(rows-split)+" binding="+mc.options.keyInventory.getTranslatedKeyMessage().getString());
            bagFrame=AtlasSmokePackTurn.capture(mc,AtlasSmokeSeries.photo(surveyView,"ration_bag"));
            return;
        }
        if(!bagFrame.isDone())return;
        check(bagFrame.join(),"inventory evidence");
        var key=mc.options.keyInventory.getKey();
        check(ui.keyPressed(key.getValue(),-1,0)&&mc.screen==null,"inventory did not close");
        seenBag=true;
    }
    private static void target(TravellerClient.Conversation ui,net.minecraft.network.chat.Component label,boolean dock){
        TravellerClient.Reply button=null,prices=null;
        for(var child:ui.children())if(child instanceof TravellerClient.Reply b&&b.visible){
            if(b.getMessage().getString().equals(label.getString()))button=b;
            if(b.getMessage().getString().equals(FreightClient.msg("open").getString()))prices=b;
        }
        check(button!=null&&button.active&&button.getX()>=0&&button.getY()>=0&&
                button.getX()+button.getWidth()<=ui.width&&button.getY()+button.getHeight()<=ui.height,
                "delivery button outside visible area");
        int x=button.getX()+button.getWidth()/2,y=button.getY()+button.getHeight()/2;
        check(ui.getChildAt(x,y).orElse(null)==button,"button centre obstructed");
        if(dock)check(prices!=null&&prices.active&&prices.getY()>=button.getY()+button.getHeight(),"harbour quote overlaps");
        for(var child:ui.children())if(child instanceof TravellerClient.Reply b&&b.visible&&b!=button)
            check(b.getX()+b.getWidth()<=button.getX()||b.getX()>=button.getX()+button.getWidth()||
                    b.getY()+b.getHeight()<=button.getY()||b.getY()>=button.getY()+button.getHeight(),"overlapping reply");
        log("RATION_BUTTON width="+ui.width+" height="+ui.height+" centre="+x+","+y+" dock="+dock);
    }
    private boolean client(Minecraft mc){
        mc.options.keyUp.setDown(false);
        var p=mc.player;
        if(confirmed>0||meal==Kind.APPLE&&(clientLast!=null||p.distanceToSqr(-12309.5,83.5,11656.5)<.15)){
            var here=p.position();
            if(clientLast!=null){
                double stepLength=here.subtract(clientLast).horizontalDistance();
                check(stepLength<.39&&abs(here.y-clientLast.y)<.65&&!mc.options.keyJump.isDown()&&
                        !p.getAbilities().flying&&!p.isInWaterOrBubble()&&!p.isPassenger(),
                        "client skipped a step "+clientLast+" -> "+here);
                clientWalking+=stepLength;clientPeak=max(clientPeak,stepLength);
            }
            clientLast=here;
        }
        age++;
        if(photo!=null){
            if(!photo.isDone())return false;
            check(photo.join(),"missing ration frame");photo=null;pictures++;
        }
        if(step==3){
            if(!seenBag){bag(mc);return false;}
            if(leg==0)check(RationClient.destination()==null,"delivery exposed unseen land");
            check(FreightClient.provisions(p)==meal&&FreightClient.receipt(p)==0&&mc.screen==null,"lost shoulder meal");
            if(leg==2&&p.getZ()>=11702&&pictures==1){
                mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
                if(++waiting>=12)take(mc,"shoulder");
                return false;
            }
            if(pictures>=2)mc.options.setCameraType(CameraType.FIRST_PERSON);
            if(leg==4&&!crossed){
                // Look inland from the shore. Off-screen citizens are admitted
                // by the regular street clock; never create a visible target.
                if(face(mc,-1,-.07,0)&&++aimed>=45){aimed=0;crossed=true;}
                return false;
            }
            if(leg<ROUTE.length){
                if(walk(mc,ROUTE[leg][0],ROUTE[leg][1])){leg++;idle=0;}
                return false;
            }
            if(!(mc.level.getEntity(rosa) instanceof Wayfarer w)){
                face(mc,-1,-.07,0);return false;
            }
            if(p.distanceToSqr(w)>2.65*2.65||!p.hasLineOfSight(w)){
                if(p.getZ()<11953.5)walk(mc,-12278.5,11954.5);
                else walk(mc,w.getX()<-12280?-12279.6:-12278.5,w.getZ());
                return false;
            }
            advance();
        }
        boolean dock=step>=4;
        var action=step==1?Action.RETURN:dock?Action.GIVE:Action.BUY;
        int targetId=dock?rosa:shop;
        if(mc.screen==null&&step<5&&confirmed==(dock?4:step+1)){
            boolean held=step==0||step==2;
            if(FreightClient.provisions(p)!=(held?meal:null))return false;
            advance();return false;
        }
        if(!(mc.level.getEntity(targetId) instanceof Wayfarer actor))return false;
        if(mc.screen==null){
            if(actor.activity()==Wayfarer.Activity.TALK||age<10)return false;
            if(meal==Kind.APPLE&&!dock&&p.distanceToSqr(actor)>2.78*2.78){
                check(clientLast!=null,"initial buyer not at fruit stall");
                walk(mc,-12308.5,actor.getZ());
                return false;
            }
            var v=actor.position().add(0,1.14,0).subtract(p.getEyePosition());
            if(!face(mc,v.x,v.y,v.z)||p.distanceToSqr(actor)>2.9*2.9||!p.hasLineOfSight(actor)||
                    !(mc.hitResult instanceof EntityHitResult hit)||hit.getEntity()!=actor)return false;
            check(mc.gameMode.interact(p,actor,InteractionHand.MAIN_HAND).consumesAction(),"ration conversation refused");
            p.swing(InteractionHand.MAIN_HAND);
            return false;
        }
        if(!(mc.screen instanceof TravellerClient.Conversation ui))return false;
        check(ui.talkingTo(actor),"wrong merchant");
        if(++waiting<8)return false;
        if(dock)check(AtlasSmokeFreight.has(mc,"open"),"port cargo trading disappeared");
        var label=RationClient.button(new Offer(meal,action,0,0,1));
        if(step==5){
            check(RationClient.destination()==null,"retained delivery after payment");
            check(!AtlasSmokeFreight.button(ui,label,false),"second collection offered");
            ui.onClose();
            return true;
        }
        check(AtlasSmokeFreight.button(ui,label,false),"missing option "+label.getString()+" stage="+step);
        if(step==0&&pictures==0){take(mc,"price");return false;}
        if(step==4)check(RationClient.destination()!=null,"surveyed quay not marked");
        if(step==4&&pictures==2){take(mc,"delivery");return false;}
        target(ui,label,dock);
        check(AtlasSmokeFreight.button(ui,label,true),"failed to submit choice");
        return false;
    }
    static int arrive(ServerPlayer p){
        var s=active;
        if(s==null)return AtlasSmokeMealShift.arrive(p);
        var book=VoyageBook.get(p.serverLevel());
        check(s!=null&&s.failed==null&&s.confirmed==4&&s.pier&&s.seenBag&&s.pictures==3&&s.loaded>295&&s.loaded<380&&
                abs(s.clientWalking-s.walked)<1.1&&onFoot(p)-s.startCm>s.loaded*80&&
                book.coins(s.id)==8&&book.rations.ticket(s.id)==null&&book.rations.served(s.id,s.meal,p.level().getDayTime()),
                "incomplete ration route");
        log("RATION_OK kind="+s.meal+" t="+s.ticks+" walking="+s.walked+" carry="+s.loaded+" peak="+s.peak+
                " clientPeak="+s.clientPeak+" walkCm="+(onFoot(p)-s.startCm)+" silver=6>5>6>5>8 photos="+(s.pictures+1)+" till="+p.position());
        active=null;return 4;
    }
}
