package cn.crownatlas;

import cn.crownatlas.conflict.Conflict.Phase;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.Vec3;
import static cn.crownatlas.ReedGateDesk.*;

/** Only an inspected stone post opens this sheet. The world keeps running.
 * Returning to the road or pressing Esc never signs up for a battle. */
final class ReedGateClient extends Screen {
    private static final int TEXT=0xfff2e6d2,GOLD=0xffedc681,MUTED=0xffc8c2ab;
    private Page page;
    private int x,y,w,h,age,waiting;
    private Button join,withdraw,supply,confirm,back;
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
    Button confirmButton(){return confirm;}
    Button backButton(){return back;}

    static void receive(Page next){
        var mc=Minecraft.getInstance();
        if(mc.level==null||mc.player==null||mc.getConnection()==null)return;
        if(next.previous()==0&&mc.screen==null){
            mc.setScreen(new ReedGateClient(next));
        }else if(mc.screen instanceof ReedGateClient ui&&ui.waiting>0&&ui.page.token()==next.previous()
                &&ui.page.batch().equals(next.batch())&&next.side()==ui.side()){
            if(ui.sent!=Action.REFRESH||ui.page.phase()!=next.phase()||
                    ui.page.allegiance()!=next.allegiance()||ui.page.supplied()!=next.supplied()||
                    !next.active()||ui.page.food()!=next.food())ui.proposal=null;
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
        join=withdraw=supply=confirm=back=null;
        if(proposal!=null){
            confirm=option(left,bottom,pair,msg("yes"),()->request(proposal));
            back=option(left+pair+5,bottom,pair,msg("no"),()->propose(null));
            return;
        }
        if(page.joinable()){
            join=option(left,bottom-22,page.maySupply()?pair:available,msg("join",name(side())),()->propose(Action.JOIN));
            if(page.maySupply()){
                supply=option(left+pair+5,bottom-22,pair,msg("supply",name(side())),()->propose(Action.SUPPLY));
                supply.active=page.food()>=ReedPledge.BAGS;
            }
        }else if(page.active()&&allegiance()>0){
            withdraw=option(left,bottom-22,available,msg("leave"),()->request(Action.LEAVE));
        }
        back=option(left,bottom,available,msg(allegiance()==0&&page.phase()!=Phase.TRUCE?"wait":"back"),this::onClose);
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
        if(proposal==Action.SUPPLY)return msg("confirmFood");
        if(proposal==Action.JOIN)return msg("confirm");
        if(page.notice()!=Notice.NONE)return msg(switch(page.notice()){
            case BUSY->"busy";case NOFOOD->"nofood";default->"stale";
        });
        if(page.phase()==Phase.TRUCE)return msg("truce",name(page.owner()));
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
    @Override public void render(GuiGraphics g,int mx,int my,float partial){
        g.fill(x-1,y-1,x+w+1,y+h+1,0xffc09759);
        g.fillGradient(x,y,x+w,y+h,0xfb322b23,0xfb1e211f);
        g.fill(x+8,y+30,x+w-8,y+31,0xff8f754d);
        pennant(g,x+12,y+6,side());
        g.drawString(font,title,x+33,y+11,GOLD,false);
        var country=name(side());
        g.drawString(font,country,x+w-12-font.width(country),y+11,TEXT,false);
        line(g,phase(),38,GOLD);
        line(g,page.phase()==Phase.TRUCE?msg("alive",page.red(),page.bay()):
                msg("rows",name(page.owner()),name(page.attacker())),53,TEXT);
        if(page.phase()!=Phase.TRUCE)line(g,msg("alive",page.red(),page.bay()),69,MUTED);
        if(page.supplied()!=0)line(g,msg("supplied",name(page.supplied())),86,0xff9cd2b5);
        else if(page.phase()==Phase.STANDOFF)line(g,msg("food",page.food()),86,MUTED);
        if(page.phase()!=Phase.TRUCE)line(g,standing(),h-75,TEXT);
        super.render(g,mx,my,partial);
    }
}
