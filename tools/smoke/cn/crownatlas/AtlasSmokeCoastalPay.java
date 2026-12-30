package cn.crownatlas;

import java.util.UUID;
import java.util.function.BiPredicate;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import static cn.crownatlas.AtlasSmoke.*;
import static cn.crownatlas.SailOrder.SETTLE;
import static java.lang.Math.*;
import static org.lwjgl.glfw.GLFW.*;

/** Continue the native first coastal watch until the same hull has arrived.
 * Server callbacks only read the voyage. The ordinary B menu pays the guard. */
final class AtlasSmokeCoastalPay {
    private static final double DISTANCE=SailingLane.between(6,7).length();
    private static final int BASE=5,EXTRA=6,WALLET=6+BASE+EXTRA;
    volatile boolean running;
    private volatile boolean landed,pressed,paid;
    private volatile double progress;
    private long revision,arrivedAt;
    private int backed,seen,after;
    private boolean closed,crossed;
    private int tick,lastOpen=-50,menu,quarter=1,walking,shore;
    private enum Part { EARNED, CROSS, CLAIM, RECEIPT, EXIT, ASHORE }
    private Part part=Part.EARNED;

    static boolean matches(AtlasSmokeViews.View view){return view.name().equals("coastal_pay");}

    // Continue using the complete coastal_watch checks on every sailing tick.
    // Only the final approach and the payout transitions need new checks.
    boolean sample(ServerPlayer p,VoyageBook book,UUID id,double previous,int atSea){
        var level=p.serverLevel();var who=p.getUUID();var v=book.find(id);
        check(!book.locked()&&v!=null&&level.getEntity(id) instanceof Windship&&v.run==1,"changed hull, ledger or voyage");
        Windship ship=(Windship)level.getEntity(id);
        check(ship.hook()==0&&v.load==0&&v.delivered==0&&v.work==0&&!v.drillPassed&&
                v.assist.pay()==0&&v.guard.wage()==0&&book.market().pack(who).size()==0,"extra work or cargo");
        if(v.free()){
            check(landed&&pressed&&v.revision==revision+1&&v.port()==7&&v.customer==null&&!book.assigned(p)&&
                    v.wage()==0&&!v.protection&&v.protectionPay()==0&&book.completed(who)==1&&
                    book.coins(who)==WALLET&&ship.mooring(),"missed, early or repeated pay");
            if(!paid)log("COASTAL_PAID base="+BASE+" premium="+EXTRA+" wallet=6->"+WALLET+" completed=1");
            paid=true;after++;
            var gate=SeaBerth.gate(7);
            if(p.blockPosition().getX()==gate.getX()&&p.blockPosition().getY()==gate.getY()&&
                    p.onGround()&&p.getBlockStateOn().is(Blocks.STRIPPED_SPRUCE_LOG)){
                AtlasSmokeArrival.gates(level,7,true);
                check(!p.horizontalCollision,"pier collision");
                if(!crossed)log("COASTAL_GATE "+p.position());
                crossed=true;
            }
            return true;
        }
        check(!paid&&book.coins(who)==6&&book.completed(who)==0&&v.owns(p)&&v.job==ShipRecord.Job.WATCH&&
                v.protection&&v.raidState==3&&v.protectionPay()==EXTRA&&v.course.from()==6&&v.course.to()==7&&
                !v.course.manual()&&ship.aboard(p)&&abs(p.getY()-67)<.02,"lost protection or premature pay");
        progress=v.course.progress();
        if(v.onDuty()){
            check(!landed&&v.wage()==0,"wages available at sea");
            if(++seen%1200==1)log("COASTAL_PASSAGE t="+v.sailingTicks+" along="+progress+" remaining="+v.remaining()+
                    " due=6 wallet=6 position="+p.position());
            if(v.course.speed()<0&&v.course.pilotage())backed++;
            if(v.remaining()<12&&v.remaining()>3){AtlasSmokeArrival.gates(level,7,false);closed=true;}
            return false;
        }
        check(v.stage==ShipRecord.Stage.ARRIVAL&&v.course.arrived()&&v.port()==7&&v.remaining()<.00001&&
                round(DISTANCE)==15148&&progress==DISTANCE&&progress>=previous&&progress-previous<=.501&&
                atSea>=30295&&v.sailingTicks>=30296&&closed&&backed>350&&v.wage()==BASE+EXTRA,
                "incomplete approach "+v.course+" elapsed="+atSea+" back="+backed+" wage="+v.wage());
        AtlasSmokeArrival.gates(level,7,true);
        if(!landed){
            revision=v.revision;arrivedAt=v.sailingTicks;
            log("COASTAL_LAND distance="+progress+" time="+arrivedAt+" base=5 premium=6 due=11 wallet=6");
            landed=true;
        }
        check(v.revision==revision,"changed invoice");
        return true;
    }

    private boolean panel(Minecraft mc){
        if(mc.screen==null){
            menu=0;
            if(tick-lastOpen>=20){lastOpen=tick;AtlasSmokeMap.key(mc,GLFW_KEY_B);}
            return false;
        }
        check(mc.screen instanceof SailClientPanel,"unexpected panel");
        return ++menu>=6;
    }
    boolean client(Minecraft mc,UUID id,BiPredicate<Minecraft,String> photo){
        var p=mc.player;tick++;
        check(p.isAlive()&&!p.isInWaterOrBubble()&&!p.isPassenger()&&!p.getAbilities().flying&&
                p.getY()>=65.94,"guard left deck "+p.position());
        var s=AtlasSmokeHooks.received();
        Windship ship=null;
        if(s!=null&&id.equals(s.ship())&&mc.level.getEntity(s.entity()) instanceof Windship w&&id.equals(w.getUUID()))ship=w;
        if(ship==null){
            for(var e:mc.level.entitiesForRendering())if(e instanceof Windship w&&w.getUUID().equals(id))ship=w;
        }
        check(ship!=null,"lost tracked vessel");
        switch(part){
            case EARNED -> {
                check(tick<260,"no earned amount at sea");
                if(!panel(mc))break;
                check(s!=null&&id.equals(s.ship())&&s.owner()&&s.stage()==ShipRecord.Stage.SAILING&&s.protection()&&
                        s.protectionPay()==EXTRA&&s.balance()==6&&s.wage()==0&&!s.has(SETTLE),"client paid at sea");
                if(photo.test(mc,"coastal_pay_earned")){
                    mc.screen.onClose();part=Part.CROSS;
                }
            }
            case CROSS -> {
                check(mc.screen==null,"unexpected UI during passage");
                float yaw=ship.getYRot();
                if(progress>DISTANCE-180)yaw=-SailingLane.gangway(7).yaw();
                p.setYRot(yaw);p.setYHeadRot(yaw);p.setXRot(4);
                if(quarter<=3&&progress>=DISTANCE*quarter/4){
                    if(photo.test(mc,"coastal_pay_sea"+quarter))quarter++;
                    break;
                }
                if(landed&&ship.mooring()&&p.onGround()&&ship.aboard(p)){
                    var gate=mc.level.getBlockState(SeaBerth.gate(7));
                    if(gate.is(Blocks.SPRUCE_FENCE_GATE)&&gate.getValue(BlockStateProperties.OPEN)){
                        AtlasSmokeArrival.gates(mc.level,7,true);
                        menu=0;part=Part.CLAIM;
                    }
                }
            }
            case CLAIM -> {
                if(!panel(mc))break;
                check(s!=null&&s.ship().equals(id)&&s.revision()==revision&&s.has(SETTLE)&&s.owner()&&
                        s.stage()==ShipRecord.Stage.ARRIVAL&&s.job()==ShipRecord.Job.WATCH&&s.balance()==6&&
                        s.wage()==BASE+EXTRA&&s.protectionPay()==EXTRA&&s.escortPay()==0,"wrong arrival invoice");
                var ui=mc.screen;
                for(var child:ui.children())if(child instanceof AbstractWidget button&&button.active&&button.visible&&
                        button.getMessage().getString().equals(SailText.action(SETTLE).getString())){
                    int x=button.getX()+button.getWidth()/2,y=button.getY()+button.getHeight()/2;
                    check(button.isMouseOver(x,y)&&x>0&&y>0&&x<ui.width&&y<ui.height,"claim offscreen");
                    if(!photo.test(mc,"coastal_pay_claim"))return false;
                    pressed=true;
                    check(ui.mouseClicked(x,y,0),"claim rejected");ui.mouseReleased(x,y,0);
                    menu=0;part=Part.RECEIPT;
                    return false;
                }
                throw new IllegalStateException("missing claim button");
            }
            case RECEIPT -> {
                if(!paid||!panel(mc))break;
                check(s!=null&&s.ship().equals(id)&&s.stage()==ShipRecord.Stage.BERTH&&!s.owner()&&!s.has(SETTLE)&&
                        s.protectionPay()==0&&s.wage()==0&&s.balance()==WALLET,"wrong receipt");
                if(photo.test(mc,"coastal_pay_receipt")){mc.screen.onClose();part=Part.EXIT;}
            }
            case EXIT -> {
                check(++walking<175&&!p.horizontalCollision&&paid&&mc.screen==null,"blocked pier "+p.position());
                var gate=SeaBerth.gate(7);
                double ahead=gate.getX()+.5+8-p.getX(),dz=gate.getZ()+.5+.65-p.getZ();
                if(ahead>0){
                    float yaw=(float)toDegrees(atan2(-max(.85,min(2,ahead)),dz));
                    p.setYRot(yaw);p.setYHeadRot(yaw);p.setXRot(9);mc.options.keyUp.setDown(true);
                }else part=Part.ASHORE;
            }
            case ASHORE -> {
                float yaw=SailingLane.gangway(7).yaw();
                p.setYRot(yaw);p.setYHeadRot(yaw);p.setXRot(-6);
                if(++shore>=30&&p.onGround()&&!ship.aboard(p))return photo.test(mc,"coastal_pay_ashore");
            }
        }
        return false;
    }
    void verify(ServerPlayer p,UUID id,int atSea,int photos){
        var book=VoyageBook.get(p.serverLevel());var ship=(Windship)p.serverLevel().getEntity(id);
        check(landed&&paid&&after>40&&crossed&&quarter==4&&part==Part.ASHORE&&walking>25&&photos==7&&
                ship!=null&&ship.mooring()&&!ship.aboard(p)&&p.onGround()&&abs(p.getY()-66)<.05&&
                p.getX()>SeaBerth.gate(7).getX()+7&&book.completed(p.getUUID())==1&&book.coins(p.getUUID())==WALLET,
                "partial first voyage photos="+photos+" crossed="+crossed+" after="+after);
        log("COASTAL_PAY_OK first=true naturalClock=true along="+progress+" ticks="+atSea+" voyage="+arrivedAt+
                " backing="+backed+" earned=11 premium=6 wallet=17 completed=1 ashore="+p.position());
    }
}
