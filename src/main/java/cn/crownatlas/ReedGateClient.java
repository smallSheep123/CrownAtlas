package cn.crownatlas;

import cn.crownatlas.conflict.Conflict.Phase;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.ChatVisiblity;
import net.minecraft.world.phys.Vec3;
import static cn.crownatlas.ReedGateDesk.*;

/** Only an inspected stone post opens this sheet. The world keeps running.
 * Returning to the road or pressing Esc never signs up for a battle. */
final class ReedGateClient extends Screen {
    private static final int TEXT=0xfff2e6d2,GOLD=0xffedc681,MUTED=0xffc8c2ab;
    private Page page;
    private int x,y,w,h,age,waiting;
    private Button join,withdraw,supply,confirm,back,bows;
    private Button file,enlist,promote,retire;
    private Button terms,report,decline,review;
    private boolean fileOpen;
    private Action proposal;
    private Action sent;

    private ReedGateClient(Page page){
        super(msg("place"));
        this.page=page;
    }
    int side(){return page.side();}
    int owner(){return page.owner();}
    boolean truce(){return page.phase()==Phase.TRUCE;}
    int allegiance(){return page.allegiance();}
    int food(){return page.food();}
    int supplied(){return page.supplied();}
    Button joinButton(){return join;}
    Button withdrawButton(){return withdraw;}
    Button supplyButton(){return supply;}
    Button bowsButton(){return bows;}
    boolean bows(){return page.bows();}
    int arrows(int side){return side==1?page.redArrows():page.bayArrows();}
    Button confirmButton(){return confirm;}
    Button backButton(){return back;}
    Button fileButton(){return file;}
    Button enlistButton(){return enlist;}
    Button promoteButton(){return promote;}
    Button retireButton(){return retire;}
    Button termsButton(){return terms;}
    Button reportButton(){return report;}
    Button declineButton(){return decline;}
    Button reviewButton(){return review;}
    ReedMuster.View muster(){return page.service().muster();}
    int merit(){return page.service().merit();}
    ReedService.Rank rank(){return page.service().rank();}

    static void announce(ReedDispatch.Letter letter){
        var mc=Minecraft.getInstance();
        if(mc.player==null||mc.level==null||mc.getConnection()==null||mc.options.hideGui||
                mc.options.chatVisibility().get()==ChatVisiblity.HIDDEN||mc.getOverlay()!=null)return;
        if(letter.ticks()>0){
            if(mc.screen!=null)return;
            var post=ReedGate.post(letter.side());
            mc.gui.getChat().addMessage(msg("call.order",name(letter.side()),post.getX(),post.getZ(),(letter.ticks()+19)/20));
        }else if(!mc.isWindowActive()||mc.screen!=null&&!(mc.screen instanceof ReedGateClient))return;
        ReedDispatch.seen(letter);
    }
    static void receive(Page next){
        var mc=Minecraft.getInstance();
        if(mc.level==null||mc.player==null||mc.getConnection()==null)return;
        if(next.previous()==0&&mc.screen==null){
            mc.setScreen(new ReedGateClient(next));
        }else if(mc.screen instanceof ReedGateClient ui&&ui.waiting>0&&ui.page.token()==next.previous()
                &&ui.page.batch().equals(next.batch())&&next.side()==ui.side()){
            if(ui.sent!=Action.REFRESH||ui.page.phase()!=next.phase()||
                    ui.page.allegiance()!=next.allegiance()||ui.page.supplied()!=next.supplied()||ui.page.bows()!=next.bows()||
                    !next.active()||ui.page.food()!=next.food()||!ui.page.service().equals(next.service())||
                    ui.proposal==Action.DECLINE&&!next.permits(Action.DECLINE))ui.proposal=null;
            ui.page=next;
            ui.age=ui.waiting=0;
            ui.rebuildWidgets();
        }else send(next,Action.BACK);
    }

    private Button option(int left,int top,int width,Component label,Runnable run){
        return addRenderableWidget(new TravellerClient.Reply(left,top,width,label,b->run.run()));
    }
    private void propose(Action action){
        proposal=action;
        rebuildWidgets();
    }
    private void request(Action action){
        if(waiting!=0||action==null)return;
        sent=action;
        waiting=70;
        send(page,action);
        for(var child:children())if(child instanceof Button b&&b!=back)b.active=false;
    }
    @Override protected void init(){
        w=Math.min(380,width-12);
        h=Math.min(186,height-8);
        x=(width-w)/2;y=height-h-Math.max(4,(height-h)/6);
        int left=x+11,bottom=y+h-27,available=w-22,pair=(available-5)/2;
        join=withdraw=supply=confirm=back=bows=null;
        file=enlist=promote=retire=null;
        terms=report=decline=review=null;
        if(proposal!=null){
            confirm=option(left,bottom,pair,msg("yes"),()->request(proposal));
            back=option(left+pair+5,bottom,pair,msg("no"),()->propose(null));
            return;
        }
        if(fileOpen){
            var s=page.service();
            if(page.active()&&s.mayEnlist())
                enlist=option(left,bottom-22,available,msg("enlist",name(side())),()->propose(Action.ENLIST));
            if(page.active()&&s.mayPromote())
                promote=option(left,bottom-22,s.mayRetire()?pair:available,msg("raise"),()->propose(Action.PROMOTE));
            if(page.active()&&s.mayRetire())
                retire=option(left+(promote==null?0:pair+5),bottom-22,promote==null?available:pair,msg("retire"),()->propose(Action.RETIRE));
            int row=bottom-(retire!=null||promote!=null?44:22);
            if(page.permits(Action.SIGN))
                terms=option(left,row,available,msg("call.sign"),()->propose(Action.SIGN));
            if(page.permits(Action.REVIEW))
                review=option(left,row,available,msg("call.review"),()->propose(Action.REVIEW));
            if(page.permits(Action.REPORT)){
                boolean canDecline=page.permits(Action.DECLINE);
                report=option(left,row,canDecline?pair:available,msg("call.report"),()->propose(Action.REPORT));
                if(canDecline)decline=option(left+pair+5,row,pair,msg("call.decline"),()->propose(Action.DECLINE));
            }
            back=option(left,bottom,available,msg("menuReturn"),()->{fileOpen=false;rebuildWidgets();});
            return;
        }
        if(page.joinable()){
            join=option(left,bottom-22,page.maySupply()?pair:available,msg("join",name(side())),()->propose(Action.JOIN));
            if(page.maySupply()){
                supply=option(left+pair+5,bottom-22,pair,msg("supply",name(side())),()->propose(Action.SUPPLY));
                supply.active=page.food()>=ReedPledge.BAGS;
            }
        }else if(page.active()&&allegiance()>0){
            if(page.mayCall())bows=option(left+pair+5,bottom-22,pair,msg("callBows"),()->propose(Action.BOWS));
            withdraw=option(left,bottom-22,bows==null?available:pair,msg("leave"),()->{
                if(page.service().pending())propose(Action.LEAVE);
                else request(Action.LEAVE);
            });
        }
        file=option(left,bottom,pair,msg("file"),()->{fileOpen=true;rebuildWidgets();});
        back=option(left+pair+5,bottom,pair,msg(allegiance()==0&&page.phase()!=Phase.TRUCE?"wait":"back"),this::onClose);
    }
    @Override public boolean isPauseScreen(){return false;}
    @Override public void removed(){
        if(minecraft.getConnection()!=null)send(page,Action.BACK);
    }
    @Override public void tick(){
        if(minecraft.player==null||!minecraft.player.isAlive()||!minecraft.player.getMainHandItem().isEmpty()||
                minecraft.player.distanceToSqr(Vec3.atCenterOf(ReedGate.post(side())))>49||waiting>0&&--waiting==0){
            onClose();return;
        }
        if(++age>=40&&waiting==0)request(Action.REFRESH);
    }
    @Override public boolean keyPressed(int key,int scan,int mods){
        if(key==org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE&&proposal!=null){propose(null);return true;}
        if(key==org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE&&fileOpen){fileOpen=false;rebuildWidgets();return true;}
        return super.keyPressed(key,scan,mods);
    }
    private Component phase(){
        int seconds=(Math.max(0,page.ticks()-age)+19)/20;
        return switch(page.phase()){
            case STANDOFF->msg("standoff",seconds);
            case WAR->msg("fight",seconds);
            default->msg("truce",name(page.owner()));
        };
    }
    private Component standing(){
        if(proposal==Action.BOWS)return msg("askBows");
        if(proposal==Action.SUPPLY)return msg("confirmFood");
        if(proposal==Action.JOIN)return msg("confirm");
        if(proposal==Action.LEAVE)return msg("leaveFile");
        if(page.notice()!=Notice.NONE)return msg(switch(page.notice()){
            case BUSY->"busy";case NOFOOD->"nofood";default->"stale";
        });
        if(page.phase()==Phase.TRUCE)return msg("truce",name(page.owner()));
        if(!page.service().mayBack())return msg(rank()==ReedService.Rank.RETIRED?"clearance":"hold");
        if(muster().active()||muster().held())return dispatch();
        if(allegiance()==0&&(rank()==ReedService.Rank.RECRUIT||rank()==ReedService.Rank.REGULAR))
            return msg("serving",name(page.service().banner()));
        if(allegiance()==0)return msg("neutral");
        return msg(allegiance()>0?"joined":"out",name(Math.abs(allegiance())));
    }
    private void pennant(GuiGraphics g,int left,int top,int side){
        int colour=side==1?0xffa03830:0xff237987;
        int bright=side==1?0xffcc5640:0xff3a9caa;
        g.fill(left-1,top-1,left+15,top+14,0xffb99a63);
        g.fill(left,top,left+14,top+13,colour);
        g.fill(left,top,left+3,top+13,bright);
        for(int i=0;i<6;i++)g.fill(left+i,top+13+i,left+14-i,top+14+i,colour);
        if(side==1){
            for(int i=0;i<5;i++)g.fill(left+6-i,top+3+i,left+8+i,top+4+i,TEXT);
            g.fill(left+6,top+6,left+8,top+12,TEXT);
        }else{
            g.fill(left+7,top+2,left+8,top+12,TEXT);
            for(int i=0;i<5;i++)g.fill(left+3+i,top+8-i,left+7,top+9-i,TEXT);
            g.fill(left+3,top+10,left+12,top+12,TEXT);
        }
    }
    private void line(GuiGraphics g,Component label,int at,int colour){
        g.drawWordWrap(font,label,x+12,y+at,w-24,colour);
    }
    private Component detail(){
        var s=page.service();
        if(proposal==Action.SIGN)return msg("call.legacy");
        if(proposal==Action.REPORT)return msg("call.askReport");
        if(proposal==Action.DECLINE)return msg("call.askDecline");
        if(proposal==Action.REVIEW)return msg("call.askReview");
        if(proposal==Action.ENLIST)
            return msg(rank()==ReedService.Rank.RETIRED&&s.banner()==side()?"again":"enlistAsk",name(side()));
        if(proposal==Action.RETIRE)return msg("retireAsk");
        if(proposal==Action.PROMOTE)return msg("regularAsk");
        if(page.notice()==Notice.BUSY)return msg("busy");
        if(page.notice()==Notice.STALE)return msg("stale");
        if(s.pending())return msg("evidence");
        if(!s.mayBack())return msg(rank()==ReedService.Rank.RETIRED?"clearance":"hold");
        if(allegiance()!=0&&Math.abs(allegiance())!=side())return msg("opposition");
        if(page.phase()==Phase.WAR)return msg("peace");
        if(s.mayPromote())return msg("ready");
        if(!page.bows()&&page.phase()==Phase.STANDOFF)return msg("bowRule");
        if(rank()==ReedService.Rank.RETIRED&&s.banner()!=side())return msg("change");
        if(s.won())return msg("settled");
        return msg(page.phase()==Phase.TRUCE?"restService":"confirmTerms");
    }
    private Component dispatch(){
        if(page.notice()==Notice.RESTORED)return msg("call.restored");
        var m=muster();
        int seconds=(Math.max(0,page.ticks()-age)+19)/20;
        return switch(m.stage()){
            case NONE->null;
            case UNSIGNED->msg("call.legacy");
            case FREE->msg("call.next",m.next(),m.reports());
            case MAJOR->msg("call.major");
            case CALLED->msg("call.due",seconds);
            case REFUSED->msg("call.refused",seconds);
            case REPORTED->msg("call.reported",m.reports());
            case EXCUSED,VOLUNTARY->msg("call.excused");
            case SUSPENDED->msg("call.held");
        };
    }
    private Component record(){
        var s=page.service();
        return switch(rank()){
            case CIVILIAN->msg("civilian");
            case RETIRED->msg("retiredRank",name(s.banner()),merit());
            default->msg("record",name(s.banner()),msg(rank()==ReedService.Rank.REGULAR?"regular":"recruit"),merit());
        };
    }
    @Override public void render(GuiGraphics g,int mx,int my,float partial){
        g.fill(x-1,y-1,x+w+1,y+h+1,0xffc09759);
        g.fillGradient(x,y,x+w,y+h,0xfb322b23,0xfb1e211f);
        g.fill(x+8,y+30,x+w-8,y+31,0xff8f754d);
        pennant(g,x+12,y+6,side());
        g.drawString(font,fileOpen?msg("file"):title,x+33,y+11,GOLD,false);
        var country=name(side());
        g.drawString(font,country,x+w-12-font.width(country),y+11,TEXT,false);
        if(fileOpen){
            line(g,record(),38,GOLD);
            if(proposal==Action.ENLIST||proposal==Action.SIGN){
                line(g,detail(),55,TEXT);
                line(g,msg("call.terms"),61+font.wordWrapHeight(detail(),w-24),GOLD);
            }else if(proposal!=null||muster().stage()==ReedMuster.Stage.NONE){
                line(g,msg("basis"),59,TEXT);
                line(g,msg("benefit"),80,MUTED);
                line(g,detail(),102,proposal==null?TEXT:GOLD);
            }else{
                line(g,dispatch(),56,GOLD);
                if(!muster().held()&&report==null&&terms==null){
                    line(g,msg("benefit"),80,MUTED);
                    line(g,detail(),104,TEXT);
                }else if(page.notice()==Notice.BUSY||page.notice()==Notice.STALE||!page.service().mayBack())
                    line(g,detail(),88,MUTED);
            }
            super.render(g,mx,my,partial);
            return;
        }
        line(g,phase(),38,GOLD);
        line(g,page.phase()==Phase.TRUCE||page.bows()?msg("alive",page.red(),page.bay()):
                msg("rows",name(page.owner()),name(page.attacker())),53,TEXT);
        if(page.bows()){
            if(page.supplied()!=0)line(g,msg("supplied",name(page.supplied())),69,0xff9cd2b5);
            line(g,msg("bowStock",arrows(1),arrows(2)),85,MUTED);
        }else{
            if(page.phase()!=Phase.TRUCE)line(g,msg("alive",page.red(),page.bay()),69,MUTED);
            if(page.supplied()!=0)line(g,msg("supplied",name(page.supplied())),86,0xff9cd2b5);
            else if(page.phase()==Phase.STANDOFF)line(g,msg("food",page.food()),86,MUTED);
        }
        if(page.phase()!=Phase.TRUCE)line(g,standing(),h-75,TEXT);
        else if(page.service().won())line(g,msg("won"),h-75,GOLD);
        super.render(g,mx,my,partial);
    }
}
