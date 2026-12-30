package cn.crownatlas;

import java.nio.file.Path;
import java.util.concurrent.CompletableFuture;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

import static cn.crownatlas.AtlasSmoke.*;
import static cn.crownatlas.AtlasSmokeFreight.*;
import static cn.crownatlas.CarrierDesk.*;
import static cn.crownatlas.Freight.*;
import static cn.crownatlas.FreightClient.name;

/** One native salt purchase, cancellation and re-order. Only the wait for
 * the round trip is compressed. The courier alone settles the sale. */
final class AtlasSmokeBill {
    private enum Step { WALK, MARKET, COLOUR, BUY, OPEN, PRICE, CANCEL, AGAIN, LEAVE,
        CLOSE, AWAY, LIST, READ, CHECK, RELOAD, END }
    private AtlasSmokeWharf pier=AtlasSmokeWharf.salt(false);
    private final AtlasSmokeBillSave save;
    private Step step=Step.WALK;
    private int age,photos,round;
    private Vec3 desk;
    private long serial,voided,number,silver;
    private CompletableFuture<Boolean> writing;
    private CompletableFuture<Long> crossed;
    private static final Good SALT=Good.SALT;
    private static final Cord BLUE=Cord.BLUE;

    AtlasSmokeBill(Minecraft mc,Path world,String scratch,long seed){
        save=new AtlasSmokeBillSave(mc,world,scratch,seed);
    }
    private void next(Step at){age=0;step=at;}
    private boolean photo(Minecraft mc,String key){
        if(writing==null)writing=AtlasSmokePackTurn.capture(mc,"bill_"+key);
        if(!writing.isDone())return false;
        check(writing.join(),"missing bill photo "+key);
        log("BILL_SHOT "+key);writing=null;photos++;return true;
    }
    private static boolean button(Minecraft mc,String key,boolean click){
        if(mc.screen==null)return false;
        String text=CarrierDesk.msg(key).getString();
        for(var w:mc.screen.children())if(w instanceof Button b&&b.active&&b.visible&&b.getMessage().getString().equals(text)){
            int x=b.getX()+b.getWidth()/2,y=b.getY()+b.getHeight()/2;
            check(b.getX()>=0&&b.getY()>=0&&b.getX()+b.getWidth()<=mc.screen.width&&
                    b.getY()+b.getHeight()<=mc.screen.height,"off-screen bill control "+key);
            if(click){
                var screen=mc.screen;
                check(screen.mouseClicked(x,y,0),"no bill click "+key);
                screen.mouseReleased(x,y,0);
                log("BILL_CLICK "+key+" text="+text);
            }
            return true;
        }
        return false;
    }
    private static FreightWire.View view(Minecraft mc){
        return mc.screen instanceof TravellerClient.Conversation c?c.freight():null;
    }
    private boolean pack(Minecraft mc,FreightWire.View v){
        if(v==null||v.cash()!=4||v.port()!=6||v.page().active()!=null||FreightClient.carried(mc.player)==0)return false;
        int receipt=FreightClient.receipt(mc.player);
        check(kind(receipt,0)==SALT&&cord(receipt,0)==BLUE&&kind(receipt,1)==null&&note(receipt,0)==5,
                "not carrying the original blue salt");
        var lots=v.rows().stream().filter(x->!x.buying()).toList();
        check(lots.size()==1&&lots.get(0).cord()==BLUE&&lots.get(0).good()==SALT,"different cargo in market");
        if(serial==0)serial=lots.get(0).serial();
        check(serial>0&&serial==lots.get(0).serial(),"replaced cancelled lot");
        return true;
    }
    private static boolean signed(Minecraft mc,FreightWire.View v){
        if(v==null||v.page().reply()!=Reply.SIGNED||FreightClient.carried(mc.player)!=0)return false;
        var a=v.page().active();
        check(a!=null&&a.good()==SALT&&a.cord()==BLUE&&a.stage()==Consignment.Stage.OUT&&a.untilCast()>0&&
                v.cash()==4&&v.rows().stream().allMatch(FreightWire.Line::buying),"incomplete sign");
        return true;
    }
    private boolean report(Minecraft mc){
        if(!(mc.screen instanceof EscortClient.Panel ui)||ui.actor!=null)return false;
        var page=ui.offer.cargo();
        var slip=round==0?page.active():page.report();
        check(slip!=null&&slip.number()==number&&slip.good()==SALT&&slip.cord()==BLUE&&
                ui.offer.cash()==(round==0?4:silver)&&FreightClient.carried(mc.player)==0,"wrong remote bill "+page);
        if(round==0)check(slip.stage()==Consignment.Stage.OUT&&slip.untilBack()>0,"missing outgoing bill");
        else check(page.active()==null&&slip.stage()==Consignment.Stage.PAID&&slip.payout()+4==silver&&
                slip.price()==5&&slip.fee()==1&&slip.loss()>=0&&slip.loss()<=1,"bad paid report "+page);
        return true;
    }
    boolean drive(Minecraft mc){
        if(step==Step.RELOAD){
            if(save.rejoin(mc))next(Step.LIST);
            return false;
        }
        check(++age<2600,"bill timeout: "+step+" ui="+mc.screen+" view="+view(mc));
        mc.options.hideGui=false;
        var v=view(mc);
        switch(step){
            case WALK->{if(pier.open(mc))next(Step.MARKET);}
            case MARKET->{if(age>4&&has(mc,"open")){click(mc,"open");next(Step.COLOUR);}}
            case COLOUR->{
                if(age>5&&has(mc,"buy",name(SALT),2)){
                    check(v!=null&&v.cash()==6,"not a fresh purse");
                    click(mc,"color",name(BLUE));next(Step.BUY);
                }
            }
            case BUY->{if(age>4){click(mc,"buy",name(SALT),2);next(Step.OPEN);}}
            case OPEN->{if(age>6&&pack(mc,v)&&button(mc,"open",true))next(Step.PRICE);}
            case PRICE->{
                if(age>6&&button(mc,"confirm",false)&&photo(mc,"quote")){
                    check(button(mc,"confirm",true),"cannot sign");next(Step.CANCEL);
                }
            }
            case CANCEL->{
                if(age>6&&signed(mc,v)&&button(mc,"cancel",false)&&photo(mc,"signed")){
                    voided=v.page().active().number();
                    check(button(mc,"cancel",true),"cannot cancel");next(Step.AGAIN);
                }
            }
            case AGAIN->{
                if(age>6&&pack(mc,v)&&v.page().reply()==Reply.ABORTED&&button(mc,"confirm",false)&&photo(mc,"returned")){
                    check(voided>0&&v.page().report()!=null&&v.page().report().number()==voided&&
                            v.page().report().cancelled(),"missing cancelled receipt");
                    check(button(mc,"confirm",true),"cannot sign the same lot again");next(Step.LEAVE);
                }
            }
            case LEAVE->{
                if(age>6&&signed(mc,v)){
                    number=v.page().active().number();
                    check(number>voided,"same order replayed");
                    desk=mc.player.position();
                    click(mc,"close");next(Step.CLOSE);
                }
            }
            case CLOSE->{if(pier.close(mc))next(Step.AWAY);}
            case AWAY->{
                if(desk.distanceToSqr(mc.player.position())<81){
                    check(!pier.board(mc)&&mc.screen==null,"expected a walk back, not boarding");
                }else{
                    mc.options.keyUp.setDown(false);
                    pier=null;next(Step.LIST);
                }
            }
            case LIST->{
                if(age==10){
                    check(mc.screen==null&&!EscortClient.PARTY.isUnbound()&&mc.player.onGround(),"cannot inspect bill here");
                    KeyMapping.click(EscortClient.PARTY.getKey());
                }
                if(age>15&&report(mc)&&button(mc,"show",true))next(Step.READ);
            }
            case READ->{
                if(age<8||!report(mc))break;
                var enabled=mc.screen.children().stream().filter(w->w instanceof Button b&&b.visible&&b.active).toList();
                check(enabled.size()==1&&((Button)enabled.get(0)).getMessage().getString().equals(EscortWire.msg("back").getString()),
                        "remote journal must offer only Back");
                if(photo(mc,round==0?"out":round==1?"paid":"rejoin")){
                    mc.screen.onClose();next(Step.CHECK);
                }
            }
            case CHECK->{
                if(age<8||mc.screen!=null)break;
                if(crossed==null)crossed=save.audit(mc,desk,serial,number,round==0);
                if(!crossed.isDone())break;
                long cash=crossed.join();crossed=null;
                check(round==0||cash==silver,"repeated payout");
                silver=cash;
                next(switch(++round){case 1->Step.LIST;case 2->Step.RELOAD;default->Step.END;});
            }
            case END->{return true;}
        }
        return false;
    }
    int verify(ServerPlayer p){
        check(save.verified(p)==silver&&photos==6&&round==3&&step==Step.END,"incomplete bill run");
        log("BILL_OK serial="+serial+" cancelled="+voided+" order="+number+" paid="+(silver-4)+
                " silver="+silver+" passageTicks=65000 rejoin=true photos="+photos);
        return photos;
    }
}
