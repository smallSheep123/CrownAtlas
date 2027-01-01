package cn.crownatlas;

import java.util.UUID;
import java.util.function.BiPredicate;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;

import static cn.crownatlas.AtlasSmoke.*;
import static cn.crownatlas.AtlasSmokeHunt.press;

/** The first-term driver supplies the road, fight and promotion. Before its
 * single logout, compare the two flags and collect through the visible file. */
final class AtlasSmokeFrontPay {
    private enum Step { ENEMY, BLOCKED, HOME, OFFER, ASK, CANCELLED, AGREED, SENT, PAID }
    private volatile Step step=Step.ENEMY;
    private volatile boolean credited,reopened,wrongAmount;
    private volatile int hints;
    private int ticks;

    void hint(Object[] args){
        // Keep the Forge chat listener observational; fail in verify.
        hints++;
        if(args.length!=1||!"6".equals(String.valueOf(args[0])))wrongAmount=true;
    }
    boolean paid(){return step==Step.PAID;}

    // Server thread. The normal combat sampler compares this with the real
    // purse every tick, including the interval between cancellation and consent.
    int purse(VoyageBook b,ReedFront f,UUID who){
        boolean receipt=b.payments.paid(who,f.batch());
        if(!receipt){
            check(!credited,"missing post payment after collection");
            return 6;
        }
        if(!credited){
            check(step==Step.SENT&&f.service(who,1).won()&&b.coins(who)==12,"unrequested victory payment");
            log("FRONT_PAY_CREDIT batch="+f.batch()+" silver=12 merit=1");
            credited=true;
        }
        return 12;
    }
    private static boolean ready(Button b){return b!=null&&b.active&&b.visible;}
    private void click(ReedGateClient ui,Button button,Step next){
        if(!ready(button))return;
        ticks=0;step=next;press(ui,button);
    }
    private static void file(ReedGateClient ui,int side,int due,int cash){
        check(ui.side()==side&&ui.truce()&&ui.owner()==1&&ui.allegiance()==0&&
                ui.rank()==ReedService.Rank.REGULAR&&ui.merit()==1&&ui.silver()==cash&&ui.unpaid()==due&&
                (due==0||ui.payAmount()==6),"wrong post, purse, merit or pending pay");
    }
    boolean visit(Minecraft mc,ReedGateClient ui,BiPredicate<Minecraft,String> shot){
        if(++ticks<5)return false;
        boolean enemy=step==Step.ENEMY||step==Step.BLOCKED;
        if(step==Step.SENT){
            if(!credited||ui.silver()!=12||!ready(ui.retireButton()))return false;
            file(ui,1,0,12);
            check(ui.payButton()==null&&ui.confirmButton()==null,"repeat payment after confirmation");
            if(!shot.test(mc,"regional_front_pay_paid"))return false;
            ui.onClose();step=Step.PAID;
            return true;
        }
        file(ui,enemy?2:1,enemy?0:1,6);
        switch(step){
            case ENEMY->click(ui,ui.fileButton(),Step.BLOCKED);
            case BLOCKED->{
                check(ui.fileButton()==null&&ui.payButton()==null&&ui.confirmButton()==null,
                        "enemy post can issue military pay");
                if(!shot.test(mc,"regional_front_pay_enemy"))return false;
                log("FRONT_PAY_ENEMY side=2 due=0 silver=6");
                ui.onClose();step=Step.HOME;
                return true;
            }
            case HOME->click(ui,ui.fileButton(),Step.OFFER);
            case OFFER->click(ui,ui.payButton(),Step.ASK);
            case ASK->{
                if(ready(ui.confirmButton())&&ready(ui.backButton())&&shot.test(mc,"regional_front_pay_ask"))
                    click(ui,ui.backButton(),Step.CANCELLED);
            }
            case CANCELLED->{
                if(!ready(ui.payButton())||!shot.test(mc,"regional_front_pay_cancel"))return false;
                check(ui.confirmButton()==null&&!credited,"cancel changed purse or stayed in confirm panel");
                log("FRONT_PAY_CANCEL side=1 due=1 amount=6 silver=6");
                click(ui,ui.payButton(),Step.AGREED);
            }
            case AGREED->click(ui,ui.confirmButton(),Step.SENT);
            default->throw new AssertionError("unexpected military pay page "+step);
        }
        return false;
    }
    void reopened(ReedGateClient ui){
        file(ui,1,0,12);
        check(ui.payButton()==null,"same battle offered a second payment on login");
        reopened=true;
    }
    void verify(VoyageBook b,ReedFront f,UUID who){
        check(hints==1&&!wrongAmount,"wrong or duplicate military pay notice "+hints);
        check(credited&&paid()&&reopened&&b.coins(who)==12&&b.payments.paid(who,f.batch())&&
                b.payments.quote(b,f,who,1)==null&&b.payments.quote(b,f,who,2)==null&&
                f.service(who,1).merit()==1,"lost or duplicated post receipt");
        log("FRONT_PAY_OK batch="+f.batch()+" hints=1 silver=12 merit=1 unpaid=0 enemy=false repeated=false");
    }
}
