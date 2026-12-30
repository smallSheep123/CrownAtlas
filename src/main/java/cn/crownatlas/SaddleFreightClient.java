package cn.crownatlas;

import java.util.Arrays;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.animal.horse.Horse;
import static cn.crownatlas.SaddleFreightWire.Page;
import static cn.crownatlas.SaddleFreightWire.msg;

/** Two stable columns. The server moves a single lot and replies with both
 * columns together. Late replies may update this screen but never reopen it. */
final class SaddleFreightClient extends Screen {
    private static final int GOLD=0xfff3c577,INK=0xffeee3c7,FADED=0xffc1bcaa,
            GREEN=0xffa4d6b1,ERR=0xfff0aa89,HEIGHT=166;
    private final Horse horse;
    private final Button[] buttons=new Button[4];
    private Button road;
    private Page page;
    private int x,y,w,column,age,wait;
    private Freight.Bale selected;
    private boolean loading;
    private Component notice;
    private SaddleFreightClient(Page page,Horse horse){
        super(msg("title"));this.page=page;this.horse=horse;
    }
    SaddleFreight.View snapshot(){return page.view();}
    boolean waiting(){return wait>0;}
    Button action(boolean load,int slot){return buttons[(load?0:2)+slot];}
    Button roadButton(){return road;}
    boolean openingRoad(long previous){return page.token()==previous&&waiting()&&selected==null;}
    private void openRoad(){
        if(waiting())return;
        wait=80;
        road.active=false;
        for(var b:buttons)if(b!=null)b.active=false;
        LandTradeWire.open(page.token());
    }

    static void receive(Page next){
        var mc=Minecraft.getInstance();
        if(mc.player==null||mc.level==null)return;
        if(next.previous()!=0){
            if(mc.screen instanceof SaddleFreightClient screen&&screen.page.token()==next.previous()&&
                    screen.waiting()&&screen.selected!=null){
                screen.update(next);return;
            }
        }else if(mc.screen==null&&mc.player.getUUID().equals(next.view().owner())&&
                mc.level.getEntity(next.view().actor()) instanceof Horse h&&h.getUUID().equals(next.view().horse())){
            mc.setScreen(new SaddleFreightClient(next,h));return;
        }
        if(next.view()!=null&&mc.getConnection()!=null)SaddleFreightWire.choose(next,0,false);
    }
    private void update(Page next){
        notice=switch(next.result()){
            case MOVED->msg(loading?"loaded":"unloaded",FreightClient.name(selected.good()));
            case FULL->msg("full");
            case STALE->msg("stale");
            case AWAY->msg("away");
            case LOCKED->msg("locked");
        };
        var v=next.view();
        if(v==null||!v.horse().equals(horse.getUUID())||v.actor()!=horse.getId()||!v.owner().equals(snapshot().owner())){
            minecraft.player.displayClientMessage(notice,true);
            onClose();return;
        }
        page=next;selected=null;wait=age=0;
        rebuildWidgets();
    }
    private void send(Freight.Bale lot,boolean load){
        if(waiting()||full(load))return;
        wait=80;selected=lot;loading=load;notice=null;
        road.active=false;
        for(var button:buttons)if(button!=null)button.active=false;
        SaddleFreightWire.choose(page,lot.serial(),load);
    }
    private boolean full(boolean load){
        return load?snapshot().used()>=2:snapshot().hand().size()>=snapshot().handSlots();
    }
    private int left(boolean hand){return hand?x+8:x+12+column;}
    private int top(int slot){return y+42+44*slot;}
    private List<Freight.Bale> lots(boolean hand){return hand?snapshot().hand():snapshot().cargo();}
    @Override protected void init(){
        w=Math.min(width-12,348);
        x=(width-w)/2;y=Math.max(3,height-HEIGHT-14);column=(w-20)/2;
        road=addRenderableWidget(new TravellerClient.Reply(x+w-167,y+5,85,LandTradeWire.msg("button"),b->openRoad()));
        road.active=!waiting();
        addRenderableWidget(new TravellerClient.Reply(x+w-78,y+5,70,FreightClient.msg("close"),b->onClose()));
        Arrays.fill(buttons,null);
        for(int i=0;i<4;i++){
            boolean hand=i<2;int slot=i%2;
            var lots=lots(hand);
            if(slot>=lots.size())continue;
            var lot=lots.get(slot);
            buttons[i]=addRenderableWidget(new TravellerClient.Reply(left(hand)+30,top(slot)+21,column-34,
                    msg(hand?"load":"unload"),b->send(lot,hand)));
            buttons[i].active=!waiting()&&!full(hand);
        }
    }
    @Override public boolean isPauseScreen(){return false;}
    @Override public void tick(){
        var p=minecraft.player;
        if(p==null||!p.isAlive()||horse.level()!=p.level()||!horse.isAlive()||horse.isRemoved()||
                !SaddleFreight.near(p.distanceToSqr(horse))||p.isPassenger()||!p.getMainHandItem().isEmpty()){
            onClose();return;
        }
        if(++age>=SaddleFreightWire.LIFETIME-40||wait>0&&--wait==0){
            p.displayClientMessage(msg("stale"),true);onClose();
        }
    }
    @Override public void removed(){
        if(minecraft.getConnection()!=null)SaddleFreightWire.choose(page,0,false);
    }
    private void text(GuiGraphics g,Component line,int at,int top,int span,int color){
        g.drawString(font,ChartFrame.shorten(font,line,span),at,top,color,false);
    }
    private void column(GuiGraphics g,boolean hand){
        int l=left(hand);
        var rows=lots(hand);int slots=hand?snapshot().handSlots():2;
        text(g,msg(hand?"hand":"horse",hand?rows.size():snapshot().used(),slots),l+4,y+30,column-6,hand?INK:GREEN);
        for(int i=0;i<2;i++){
            int t=top(i);var button=action(hand,i);
            g.fill(l,t,l+column,t+42,button!=null&&button.isHoveredOrFocused()?0xff3d4035:0xff2b2b25);
            if(i>=rows.size()){
                if(!hand&&i<snapshot().used()){
                    LandTradeClient.cargo(g,font,l,t+13,column,i-rows.size()<snapshot().feed()?"feed":"iron");
                    continue;
                }
                text(g,msg(i<slots?"empty":"ration"),l+10,t+17,column-16,FADED);continue;
            }
            var lot=rows.get(i);
            g.fill(l,t,l+2,t+42,FreightClient.colour(lot.cord()));
            var label=FreightClient.msg("carry",FreightClient.name(lot.cord()),FreightClient.name(lot.good()));
            text(g,label,l+30,t+7,column-32,INK);
        }
    }
    private void models(GuiGraphics g){
        if(snapshot().hand().isEmpty()&&snapshot().cargo().isEmpty())return;
        var stack=g.pose();
        g.flush();
        var buffers=minecraft.renderBuffers().bufferSource();
        var out=buffers.getBuffer(WindshipRenderer.SHEET);
        for(int i=0;i<4;i++){
            boolean hand=i<2;int slot=i%2;
            var lots=lots(hand);
            if(slot>=lots.size())continue;
            stack.pushPose();
            stack.translate(left(hand)+16,top(slot)+28,64);
            stack.scale(30,-30,30);
            stack.mulPose(com.mojang.math.Axis.XP.rotationDegrees(25));
            stack.mulPose(com.mojang.math.Axis.YP.rotationDegrees(-32));
            WindshipRenderer.draw(out,stack,0xf000f0,FreightMesh.lot(lots.get(slot).stamp(),0,false));
            stack.popPose();
        }
        buffers.endBatch(WindshipRenderer.SHEET);
    }
    @Override public void render(GuiGraphics g,int mx,int my,float dt){
        g.fill(x-1,y-1,x+w+1,y+HEIGHT+1,0xff22180f);
        g.fill(x,y,x+w,y+HEIGHT,0xffbd995f);
        g.fill(x+2,y+2,x+w-2,y+HEIGHT-2,0xff211f19);
        g.fill(x+6,y+25,x+w-6,y+26,0xff615945);
        text(g,getTitle(),x+10,y+10,w-183,GOLD);
        column(g,true);column(g,false);
        models(g);
        var status=notice;
        int tone=page.result()==SaddleFreight.Result.MOVED?GREEN:ERR;
        for(int i=0;i<4;i++)if((notice==null||age>30)&&buttons[i]!=null&&buttons[i].isHoveredOrFocused()&&!waiting()){
            var lot=lots(i<2).get(i%2);
            boolean blocked=full(i<2);
            status=blocked?msg("full"):FreightClient.msg("rumor",SailText.port(lot.good().buyer),
                    lot.rumour(),FreightClient.name(lot.good()));
            tone=blocked?ERR:INK;
        }
        g.fill(x+8,y+132,x+w-8,y+133,0xff615945);
        if(status!=null)text(g,status,x+10,y+137,w-20,tone);
        text(g,msg("hint"),x+10,y+150,w-20,FADED);
        super.render(g,mx,my,dt);
    }
}
