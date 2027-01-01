package cn.crownatlas;

import cn.crownatlas.conflict.Conflict.Phase;
import java.nio.file.Path;
import java.util.UUID;
import java.util.function.BiPredicate;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.server.level.ServerPlayer;

import static cn.crownatlas.AtlasSmoke.*;
import static cn.crownatlas.AtlasSmokeHunt.press;
import static cn.crownatlas.ReedService.Rank.*;

/** Voluntary service is separate from fighting for a banner. Observe both the
 * server receipt and the screen after each choice, including the refusal. */
final class AtlasSmokeFrontService {
    enum Next { WAIT, LINE, SAVE, DONE }
    private enum Page { OPEN,FILE,DECLINE,REFUSED,SIGN,RECRUITED,JOIN,CONFIRM,JOINED,
        RESULT,MERIT,PROMOTE,PROMOTED,RETURN,REGULAR_FILE,RETIRE,RETIRED_FILE,DONE }

    final boolean stay;
    private final Path save;
    private final String scratch;
    private final long seed;
    private volatile Page page=Page.OPEN;
    private volatile ReedService.Rank rank=CIVILIAN;
    private volatile boolean refused,earned,restored;
    private boolean witnessed;
    private volatile AtlasSmokeFreeMarchSave reload;
    private int ticks;

    AtlasSmokeFrontService(Path save,String scratch,long seed,boolean stay){
        this.save=save;this.scratch=scratch;this.seed=seed;this.stay=stay;
    }
    boolean requested(){return page==Page.JOINED;}
    boolean rejoin(Minecraft mc,boolean paid){
        if(reload==null)reload=new AtlasSmokeFreeMarchSave(mc,save,scratch,seed,
                paid?AtlasSmokeFreeMarchSave.Stop.PAY:AtlasSmokeFreeMarchSave.Stop.SERVICE);
        return reload.rejoin(mc);
    }
    boolean loading(ServerPlayer p){return reload!=null&&(!reload.done()||p.isRemoved());}
    boolean returned(){return reload!=null&&reload.done()&&!restored;}

    void sample(UUID id,ReedFront f,int blows){
        var s=f.service(id,1);
        var phase=f.phase();
        int side=f.allegiance(id);
        if(page==Page.REFUSED&&!refused){
            check(s.rank()==CIVILIAN&&side==0&&s.merit()==0,"refusal enlisted the visitor");
            refused=true;log("SERVICE_DECLINE rank=CIVILIAN side=0 merit=0");
        }
        if(rank!=s.rank()){
            boolean valid=switch(s.rank()){
                case RECRUIT->refused&&rank==CIVILIAN&&page==Page.RECRUITED&&phase==Phase.STANDOFF;
                case REGULAR->earned&&rank==RECRUIT&&page==Page.PROMOTED&&phase==Phase.TRUCE;
                case RETIRED->restored&&rank==REGULAR&&page==Page.RETIRED_FILE&&phase==Phase.TRUCE;
                default->false;
            };
            check(valid&&s.banner()==1&&side==0,"unrequested service change "+page+" "+s);
            log("SERVICE_RANK rank="+s.rank()+" side="+side+" merit="+s.merit());
            rank=s.rank();
        }
        if(phase!=Phase.TRUCE){
            check(s.merit()==0&&!s.won()&&s.pending()==(blows>0),"early, missing or repeated merit "+s);
            if(s.pending()&&!witnessed){
                check(blows>0&&side==1&&phase==Phase.WAR&&rank==RECRUIT,"invalid evidence "+s);
                witnessed=true;
                log("SERVICE_PENDING batch="+f.batch()+" rank=RECRUIT side=1 merit=0");
            }
        }else{
            check(witnessed&&f.owner()==1&&side==0&&s.won()&&s.merit()==1&&!s.pending(),
                    "expected a single earned Red Ridge victory "+s+" owner="+f.owner());
            if(!earned){
                check(rank==RECRUIT&&s.mayPromote(),"automatic promotion");
                log("SERVICE_AWARD batch="+f.batch()+" owner=1 rank=RECRUIT merit=1");
                earned=true;
            }
            if(returned()){
                check(rank==REGULAR&&s.mayRetire()&&!s.mayPromote(),"lost rank or repeated promotion");
                restored=true;
            }
        }
    }

    private boolean ready(Button b){return b!=null&&b.active&&b.visible;}
    private void click(ReedGateClient ui,Button button,Page after){
        if(!ready(button))return;
        page=after;ticks=0;
        press(ui,button);
    }
    private boolean photo(Minecraft mc,BiPredicate<Minecraft,String> shot,String suffix){
        return shot.test(mc,"regional_front_"+suffix);
    }

    Next visit(Minecraft mc,ReedGateClient ui,BiPredicate<Minecraft,String> shot,int changes){
        if(++ticks<6)return Next.WAIT;
        switch(page){
            case OPEN->{
                check(!ui.truce()&&ui.allegiance()==0&&ui.rank()==CIVILIAN&&ui.merit()==0,"not a civilian");
                click(ui,ui.fileButton(),Page.FILE);
            }
            case FILE->{
                if(ready(ui.enlistButton())&&photo(mc,shot,"file"))click(ui,ui.enlistButton(),Page.DECLINE);
            }
            case DECLINE->{
                if(ready(ui.confirmButton())&&photo(mc,shot,"decline"))click(ui,ui.backButton(),Page.REFUSED);
            }
            case REFUSED->{
                check(ui.rank()==CIVILIAN&&ui.allegiance()==0&&ui.merit()==0,"refusal changed the roll");
                if(refused)click(ui,ui.enlistButton(),Page.SIGN);
            }
            case SIGN->click(ui,ui.confirmButton(),Page.RECRUITED);
            case RECRUITED->{
                if(ui.rank()!=RECRUIT||rank!=RECRUIT)return Next.WAIT;
                check(ui.allegiance()==0&&changes==0&&ui.merit()==0,"enlisting volunteered for the fight");
                if(photo(mc,shot,"enlisted"))click(ui,ui.backButton(),Page.JOIN);
            }
            case JOIN->{
                check(ui.allegiance()==0&&changes==0,"automatic volunteer");
                click(ui,ui.joinButton(),Page.CONFIRM);
            }
            case CONFIRM->{
                check(ui.allegiance()==0&&changes==0,"joined before confirming");
                if(ready(ui.confirmButton())&&photo(mc,shot,"confirm"))click(ui,ui.confirmButton(),Page.JOINED);
            }
            case JOINED->{
                if(ui.allegiance()!=1||changes!=1||!photo(mc,shot,"joined"))return Next.WAIT;
                ui.onClose();page=Page.RESULT;return Next.LINE;
            }
            case RESULT,RETURN->{
                if(page==Page.RETURN&&!restored)return Next.WAIT;
                check(earned&&ui.truce()&&ui.owner()==1&&ui.allegiance()==0&&ui.merit()==1&&ui.rank()==rank,
                        "wrong truce at the post");
                click(ui,ui.fileButton(),page==Page.RESULT?Page.MERIT:Page.REGULAR_FILE);
            }
            case MERIT->{
                check(rank==RECRUIT&&ui.rank()==RECRUIT&&ui.merit()==1,"unearned or missing promotion");
                if(ready(ui.promoteButton())&&photo(mc,shot,"merit"))click(ui,ui.promoteButton(),Page.PROMOTE);
            }
            case PROMOTE->click(ui,ui.confirmButton(),Page.PROMOTED);
            case PROMOTED->{
                if(rank!=REGULAR||ui.rank()!=REGULAR||!photo(mc,shot,"promoted"))return Next.WAIT;
                check(ui.merit()==1&&!ready(ui.promoteButton()),"merit spent or repeated promotion");
                ui.onClose();page=Page.RETURN;return Next.SAVE;
            }
            case REGULAR_FILE->{
                check(restored&&rank==REGULAR&&ui.rank()==REGULAR&&ui.merit()==1,"lost military file");
                if(!ready(ui.retireButton())||!photo(mc,shot,"reopened"))return Next.WAIT;
                if(stay){
                    ui.onClose();page=Page.DONE;return Next.DONE;
                }
                click(ui,ui.retireButton(),Page.RETIRE);
            }
            case RETIRE->click(ui,ui.confirmButton(),Page.RETIRED_FILE);
            case RETIRED_FILE->{
                if(rank!=RETIRED||ui.rank()!=RETIRED||!photo(mc,shot,"retired"))return Next.WAIT;
                check(ui.merit()==1&&!ready(ui.retireButton()),"retirement lost the award");
                ui.onClose();page=Page.DONE;return Next.DONE;
            }
            default->throw new AssertionError("unexpected service screen "+page);
        }
        return Next.WAIT;
    }
    void verify(){
        check(page==Page.DONE&&rank==(stay?REGULAR:RETIRED)&&refused&&witnessed&&earned&&restored&&reload.done(),
                "incomplete service journey");
    }
}
