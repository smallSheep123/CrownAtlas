package cn.crownatlas;

import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.server.level.ServerPlayer;
import static cn.crownatlas.AtlasSmoke.*;
import static cn.crownatlas.SailOrder.*;

/** Start on the original pier with the actual hull from the previous row
 * still at sea. No commands, direct orders or ledger mutations. */
final class AtlasSmokeQuayRelease {
    private final UUID old;
    private final AtlasSmokeHelm ui;
    private int tick,since,shots;
    private double firstX;
    private boolean committed;
    private enum Phase {START,AWAY,NEGATIVE,RETURN,DETAIL,DOUBLE,REOPEN,ARM,DISMISS,FINAL,CONFIRM,ACK,CROSS,TICKET,CANCEL,END}
    private Phase phase=Phase.START;
    AtlasSmokeQuayRelease(Minecraft mc,UUID old){
        check(old!=null,"quay_release requires helm_posts");
        this.old=old;
        ui=new AtlasSmokeHelm(mc,true,false);
        AtlasSmokeHelm.language(mc,"zh_cn");
        firstX=mc.player.getX();
    }
    private void next(Phase target){phase=target;since=tick;log("QUAY_STAGE phase="+phase+" tick="+tick);}
    private boolean photo(Minecraft mc,String name){
        if(!ui.photo(mc,"quay_"+name))return false;
        shots++;return true;
    }
    private static void text(Minecraft mc,boolean confirm){
        var loss=SailText.get("quayLoss");
        var title=SailText.get(confirm?"confirmAbandon":"outstandingHint");
        check(!loss.getString().startsWith("journey.")&&
                mc.font.split(title.copy().append("\n").append(loss),216).size()*mc.font.lineHeight<70,"missing or clipped warning");
    }
    private void walk(Minecraft mc,float yaw){
        mc.player.setYRot(yaw);mc.player.setYHeadRot(yaw);mc.player.setXRot(6);
        mc.options.keyUp.setDown(true);
    }
    private static void doubleClick(Minecraft mc){
        check(mc.screen instanceof SailClientPanel,"no warning screen");
        var panel=mc.screen;
        for(var child:panel.children())if(child instanceof Button button&&button.active&&button.visible&&
                button.getMessage().getString().equals(SailText.get("abandon").getString())){
            int x=button.getX()+button.getWidth()/2,y=button.getY()+button.getHeight()/2;
            for(int i=0;i<2;i++){check(panel.mouseClicked(x,y,0),"repeated press");panel.mouseReleased(x,y,0);}
            check(mc.screen==null,"double press did not back out");
            return;
        }
        throw new IllegalStateException("missing abandon action");
    }
    void restore(Minecraft mc){ui.restore(mc);}
    boolean tick(Minecraft mc){
        int age=++tick-since;
        var p=mc.player;
        mc.options.hideGui=false;
        mc.options.keyUp.setDown(false);
        check(age<320&&!mc.isPaused()&&p.isAlive()&&!p.isPassenger()&&!p.isInWater(),"quay "+phase+" feet="+p.position());
        switch(phase){
            case START -> {
                if(age>18&&SailClient.ashore()&&photo(mc,"prompt"))next(Phase.AWAY);
            }
            case AWAY -> {
                if(p.getX()>firstX-2.25)walk(mc,90);
                else if(!SailClient.ashore()){ui.board(mc);next(Phase.NEGATIVE);}
            }
            case NEGATIVE -> {
                check(mc.screen==null&&!SailClient.ashore(),"could abandon away from the plank");
                if(age>15)next(Phase.RETURN);
            }
            case RETURN -> {
                if(p.getX()<firstX-.35)walk(mc,-90);
                else if(SailClient.ashore()){ui.board(mc);next(Phase.DETAIL);}
            }
            case DETAIL -> {
                if(age>10&&mc.screen instanceof SailClientPanel&&photo(mc,"terms_zh")){
                    text(mc,false);next(Phase.DOUBLE);
                }
            }
            case DOUBLE -> {doubleClick(mc);next(Phase.REOPEN);}
            case REOPEN -> {
                if(age>=16&&SailClient.ashore()){ui.board(mc);next(Phase.ARM);}
            }
            case ARM -> {
                if(age>=10&&ui.clicked(mc,ABANDON))next(Phase.DISMISS);
            }
            case DISMISS -> {
                if(age>18&&photo(mc,"review_zh")){
                    text(mc,true);ui.board(mc);
                    check(mc.screen==null,"B failed to cancel");
                    AtlasSmokeHelm.language(mc,"en_us");next(Phase.FINAL);
                }
            }
            case FINAL -> {
                if(age>=16&&mc.screen==null&&SailClient.ashore())ui.board(mc);
                if(age>=26&&ui.clicked(mc,ABANDON))next(Phase.CONFIRM);
            }
            case CONFIRM -> {
                if(age>=18&&photo(mc,"review_en")){
                    text(mc,true);
                    check(ui.clicked(mc,ABANDON)&&mc.screen==null,"confirmation did not complete");
                    committed=true;next(Phase.ACK);
                }
            }
            case ACK -> {
                if(age>=24&&photo(mc,"receipt")){
                    check(!SailClient.ashore()&&Math.abs(p.getX()-firstX)<1.2&&p.onGround(),"still bound or moved");
                    next(Phase.CROSS);
                }
            }
            case CROSS -> {
                for(var e:mc.level.entitiesForRendering())if(e instanceof Windship ship&&ship.distanceToSqr(p)<24*24){
                    check(!ship.getUUID().equals(old),"former ship still here");
                    if(ui.walk(mc,ship,-1.5,0)&&ship.aboard(p)&&p.onGround()){ui.board(mc);next(Phase.TICKET);}
                    break;
                }
            }
            case TICKET -> {
                if(age>=15&&ui.clicked(mc,PASSAGE))next(Phase.CANCEL);
            }
            case CANCEL -> {
                if(age>=15&&ui.clicked(mc,CANCEL))next(Phase.END);
            }
            case END -> {
                if(age>=16&&SailClient.receipt()!=null&&SailClient.receipt().key().equals("refund")&&photo(mc,"rebook")){
                    ui.board(mc);restore(mc);return true;
                }
            }
        }
        return false;
    }
    int verify(ServerPlayer player){
        var book=VoyageBook.get(player.serverLevel());
        check(committed&&shots==6&&book.find(old)==null&&player.serverLevel().getEntity(old)==null&&
                !book.assigned(player)&&!book.occupied(7)&&book.coins(player.getUUID())==6&&book.completed(player.getUUID())==0,
                "quay settlement");
        log("QUAY_END pass=true old="+old+" shots="+shots+" cash="+book.coins(player.getUUID())+
                " outsideRejected=true doubleTapRejected=true closeRejected=true rebooked=true");
        return shots;
    }
}
