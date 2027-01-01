package cn.crownatlas;

import java.util.List;
import java.util.UUID;
import java.util.function.BiPredicate;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import static cn.crownatlas.AtlasSmoke.*;
import static cn.crownatlas.AtlasSmokeHunt.press;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_M;

/** Walk the original village cross lanes. A known address can be marked
 * behind the wall, but the official must not appear through the wall. */
final class AtlasSmokeReeve implements AtlasSmokeRegional {
    private static final List<String> SHOTS=List.of("regional_reeve_office","regional_reeve_door",
            "regional_reeve_contact","regional_reeve_greet","regional_reeve_grain","regional_reeve_ledger","regional_reeve_back");
    private enum Step { NORTH,EAST,MAP,LANE,DOOR,VISIBLE,ENTER,TALK,GREET,GRAIN,RETURN,LEDGER,BACK,FINISH }
    private final AtlasSmokeTrailWalk walk=new AtlasSmokeTrailWalk(false);
    private final UUID owner,official;
    private final BlockPos door=GreenReeve.door();
    private final BlockPos pin=new BlockPos(door.getX(),0,door.getZ());
    private Step step=Step.NORTH;
    private int age;
    private Vec3 last;
    private double walked;
    private volatile boolean spoke,released,working,moved,resumed;
    private Vec3 first;
    private int actor=-1;

    AtlasSmokeReeve(ServerPlayer p){
        owner=p.getUUID();official=Wayfarer.stableId(p.serverLevel(),GreenReeve.ID);
        last=p.position();
        var lot=SettlementPlan.get(0).plots.stream().filter(l->l.use()==SettlementPlan.Use.BARN).findFirst().orElseThrow();
        check(door.equals(new BlockPos(lot.doorX(),Atlas.at(lot.doorX(),lot.doorZ()).y()+1,lot.doorZ()))&&
                p.blockPosition().equals(FirstStop.MAIN.feet())&&p.getInventory().isEmpty(),"wrong granary or start");
    }
    @Override public List<String> frames(){return SHOTS;}
    @Override public void sample(ServerPlayer p){
        var l=p.serverLevel();
        double distance=last.subtract(p.position()).horizontalDistance();
        check(owner.equals(p.getUUID())&&p.isAlive()&&distance<1.3&&!p.isPassenger()&&!p.getAbilities().mayfly&&
                !p.isInWaterOrBubble()&&!p.isInWall()&&GreenReeve.daytime(l.getDayTime()),"invalid village walk "+p.position());
        walked+=distance;last=p.position();
        if(!(l.getEntity(official) instanceof Wayfarer w)){
            check(actor==-1,"village reeve vanished");
            return;
        }
        check(w.isAlive()&&GreenReeve.ID.equals(w.identity())&&(actor==-1||actor==w.getId())&&
                w.getX()>12&&w.getX()<19&&Math.abs(w.getY()-84)<.1&&Math.abs(w.getZ()-49.5)<.45,
                "wrong village official or location "+w.position());
        actor=w.getId();
        if(first==null)first=w.position();
        if(w.activity()==Wayfarer.Activity.WORK&&w.getMainHandItem().is(Items.WRITABLE_BOOK))working=true;
        if(w.activity()==Wayfarer.Activity.WALK&&first.distanceToSqr(w.position())>4)moved=true;
        if(w.speakingTo(p)){
            check(p.hasLineOfSight(w)&&w.activity()==Wayfarer.Activity.TALK&&w.distanceToSqr(p)<25,
                    "unreachable visitor");
            spoke=true;
        }else if(spoke){
            released=true;
            if(w.activity()==Wayfarer.Activity.WORK||w.activity()==Wayfarer.Activity.WALK)resumed=true;
        }
    }
    private void next(){age=0;step=Step.values()[step.ordinal()+1];}
    private void go(Minecraft mc,double x,double z){
        if(walk.go(mc,x,z,.32)&&mc.player.onGround())next();
        else if(mc.options.keyUp.isDown()&&mc.player.onGround()&&mc.player.horizontalCollision)
            mc.options.keyJump.setDown(true);
    }
    private Wayfarer find(Minecraft mc){
        for(var e:mc.level.entitiesForRendering())
            if(e instanceof Wayfarer w&&official.equals(w.getUUID()))return w;
        return null;
    }
    private void map(Minecraft mc,BiPredicate<Minecraft,String> capture,boolean contact){
        if(age<8||!(mc.screen instanceof ChartScreen ui)||ui.view()==null)return;
        var visible=ui.source.symbols();
        var office=visible.stream().filter(s->s.kind()==ChartScreen.Kind.OFFICE).toList();
        var reeve=visible.stream().filter(s->s.kind()==ChartScreen.Kind.REEVE).toList();
        check(office.size()==1&&office.get(0).x()==door.getX()+.5&&office.get(0).z()==door.getZ()+.5&&
                reeve.size()==(contact?1:0)&&!ui.source.known(-88,-766),"office or line of sight error "+visible);
        if(!contact){
            int x=(int)Math.floor(ui.view().screenX(door.getX()+.5)),y=(int)Math.floor(ui.view().screenY(door.getZ()+.5));
            check(pin.equals(ui.destination(x,y)),"wrong door hitbox");
        }
        if(capture.test(mc,SHOTS.get(contact?2:0))){
            AtlasSmokeMap.key(mc,GLFW_KEY_M);next();
        }
    }
    @Override public boolean drive(Minecraft mc,BiPredicate<Minecraft,String> capture){
        walk.stop(mc);mc.options.keyJump.setDown(false);
        if(mc.player==null||mc.level==null||mc.getOverlay()!=null)return false;
        var w=find(mc);
        if(++age>=850)throw new IllegalStateException("reeve timeout "+step+" at="+mc.player.position()+
                " actor="+(w==null?"absent":w.position())+" menu="+mc.screen);
        switch(step){
            case NORTH->go(mc,.5,33.5);
            case EAST->{
                if(!walk.go(mc,33.5,33.5,.3)){
                    if(mc.options.keyUp.isDown()&&mc.player.onGround()&&mc.player.horizontalCollision)
                        mc.options.keyJump.setDown(true);
                }else if(w!=null&&working&&moved&&mc.player.onGround()&&ChartClient.known(door.getX(),door.getZ())){
                    check(!mc.player.hasLineOfSight(w),"side wall transparent");
                    AtlasSmokeMap.key(mc,GLFW_KEY_M);next();
                }
            }
            case MAP,VISIBLE->map(mc,capture,step==Step.VISIBLE);
            case LANE->go(mc,33.5,48.5);
            case DOOR->{
                if(!walk.go(mc,30.5,48.5,.3)||!walk.face(mc,door.getX()+.5,85.4,door.getZ()+.5)||
                        w==null||!mc.player.hasLineOfSight(w)||!ChartClient.known(w.getBlockX(),w.getBlockZ()))break;
                check(ChartClient.miniMode()==0,"expected default minimap");
                if(capture.test(mc,SHOTS.get(1))){AtlasSmokeMap.key(mc,GLFW_KEY_M);next();}
            }
            case ENTER->go(mc,15.5,48.5);
            case TALK->{
                if(w==null||!walk.face(mc,w.getX(),w.getY()+1.3,w.getZ())||!mc.player.hasLineOfSight(w)||
                        !(mc.hitResult instanceof EntityHitResult hit)||hit.getEntity()!=w)break;
                check(mc.gameMode.interact(mc.player,w,InteractionHand.MAIN_HAND).consumesAction(),"reeve refused");
                next();
            }
            case GREET,GRAIN,RETURN,LEDGER,BACK->{
                if(age<10||!spoke||!(mc.screen instanceof TravellerClient.Conversation ui))break;
                int page=step==Step.GRAIN?1:step==Step.LEDGER?2:0;
                check(ui.talkingTo(w)&&!released&&ui.reevePage()==page,"wrong village answer "+step);
                if(page==0)check(ui.reeveGrain()!=null&&ui.reeveLedger()!=null,"missing village questions");
                if(step!=Step.RETURN&&!capture.test(mc,SHOTS.get(switch(step){
                    case GREET->3;case GRAIN->4;case LEDGER->5;default->6;
                })))break;
                switch(step){
                    case GREET->press(ui,ui.reeveGrain());
                    case GRAIN,LEDGER->press(ui,ui.reeveBack());
                    case RETURN->press(ui,ui.reeveLedger());
                    case BACK->ui.onClose();
                    default->throw new IllegalStateException("unknown question");
                }
                next();
            }
            case FINISH->{return age>14&&mc.screen==null&&released&&resumed;}
        }
        return false;
    }
    @Override public void verify(ServerPlayer p){
        var book=VoyageBook.get(p.serverLevel());
        check(working&&moved&&spoke&&released&&resumed&&walked>91&&p.getInventory().isEmpty()&&
                !book.locked()&&book.coins(owner)==6&&SurveyMap.pin(p)==null,"incomplete reeve visit");
        log("REGIONAL_REEVE_OK office=true sight=true worked=true grain=true ledger=true back=true silver=6 walked="+walked);
    }
}
