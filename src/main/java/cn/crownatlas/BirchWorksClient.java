package cn.crownatlas;

import java.util.EnumMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import static cn.crownatlas.BirchWorks.*;
import static cn.crownatlas.BirchWorksWire.*;

/** Continues the smith's original conversation. Browsing and declining a
 * deed are local UI operations, only a second press submits the purchase. */
final class BirchWorksClient extends Screen {
    private static final int HEIGHT=206,GOLD=0xfff4d49a,INK=0xfff0e9d8,MUTED=0xffc8c2b0,
            GREEN=0xffa4d6b1,WARN=0xfff0aa89;
    private final Wayfarer actor;
    private final EnumMap<Act,Button> buttons=new EnumMap<>(Act.class);
    private Page page;
    private Act selected;
    private Button cancel;
    private boolean confirming;
    private Component notice;
    private int age,wait,x,y,w,portrait,left,room;

    private BirchWorksClient(Page page,Wayfarer actor){
        super(msg("title"));
        this.page=page;this.actor=actor;
    }
    boolean talkingTo(Entity e){return e==actor;}
    boolean confirming(){return confirming;}
    boolean waiting(){return wait>0;}
    long token(){return page.token();}
    long cash(){return page.cash();}
    int tomorrow(){return page.tomorrow();}
    View snapshot(){return page.view();}
    Button action(Act a){return buttons.get(a);}
    Button cancel(){return cancel;}

    static void receive(Page next){
        var mc=Minecraft.getInstance();
        if(mc.player==null||mc.level==null||!next.customer().equals(mc.player.getUUID())||
                !(mc.level.getEntity(next.actor()) instanceof Wayfarer w)||!w.getUUID().equals(next.smith())||
                !HouseholdPlan.SMITH.equals(w.identity()))return;
        if(next.previous()==0){
            if(TravellerClient.forWorks(w,next.session()))mc.setScreen(new BirchWorksClient(next,w));
            return;
        }
        if(!(mc.screen instanceof BirchWorksClient ui)||!ui.waiting()||!ui.talkingTo(w)||
                ui.token()!=next.previous()||ui.page.session()!=next.session())return;
        if(next.view()==null){
            mc.player.displayClientMessage(msg("stale"),true);
            ui.onClose();return;
        }
        ui.update(next);
    }
    private static Component order(Mode mode){
        return msg(switch(mode){case TOOLS->"tools";case ARMS->"arms";case PAUSE->"pause";});
    }
    private void update(Page next){
        notice=switch(selected){
            case BUY->msg("bought");
            case COLLECT->msg("paid",snapshot().till());
            case SELL->msg("sold",next.cash()-page.cash());
            default->msg("changed",order(next.view().mode()));
        };
        page=next;confirming=false;selected=null;wait=0;
        rebuildWidgets();
    }
    private void send(Act a){
        if(waiting()||!allowed(page,a))return;
        if((a==Act.BUY||a==Act.SELL)&&!confirming){
            confirming=true;rebuildWidgets();return;
        }
        selected=a;wait=80;notice=null;
        for(var b:buttons.values())b.active=false;
        if(cancel!=null)cancel.active=false;
        choose(page,a);
    }
    private void decline(){
        if(waiting())return;
        confirming=false;
        rebuildWidgets();
    }
    private Button slot(int col,int n,int top,Component title,Button.OnPress press){
        int start=left+col*(room+3)/n;
        int end=left+(col+1)*(room+3)/n-3;
        return addRenderableWidget(new TravellerClient.Reply(start,y+top,end-start,title,press));
    }
    private void add(Act a,int col,int n,int top,Component title){
        var b=slot(col,n,top,title,ignored->send(a));
        b.active=!waiting()&&allowed(page,a);
        if(a==Act.TOOLS||a==Act.ARMS)b.setTooltip(Tooltip.create(msg(a==Act.TOOLS?"toolsRate":"armsRate")));
        buttons.put(a,b);
    }
    @Override protected void init(){
        w=Math.min(width-10,454);portrait=Math.min(105,w/4);
        x=(width-w)/2;y=Math.max(3,height-HEIGHT-14);
        left=x+portrait+11;room=w-portrait-22;
        buttons.clear();cancel=null;
        if(snapshot().owner()==null){
            if(confirming){
                // Swap the purchase and cancel sides. A rapid second click
                // on the original button must not complete a purchase.
                add(Act.BUY,0,2,179,msg("yes",snapshot().price()));
                cancel=slot(1,2,179,msg("cancel"),b->decline());
                cancel.active=!waiting();
            }else{
                slot(0,2,179,FreightClient.msg("close"),b->onClose());
                add(Act.BUY,1,2,179,msg("buy",snapshot().price()));
            }
            return;
        }
        if(confirming){
            add(Act.SELL,0,2,179,msg("sellConfirm"));
            cancel=slot(1,2,179,msg("cancel"),b->decline());
            cancel.active=!waiting();
            return;
        }
        add(Act.TOOLS,0,3,155,order(Mode.TOOLS));
        add(Act.ARMS,1,3,155,order(Mode.ARMS));
        add(Act.PAUSE,2,3,155,order(Mode.PAUSE));
        add(Act.COLLECT,0,3,179,msg("collect",snapshot().till()));
        slot(1,3,179,FreightClient.msg("close"),b->onClose());
        add(Act.SELL,2,3,179,msg("sell"));
        if(!waiting()&&!allowed(page,Act.SELL))
            buttons.get(Act.SELL).setTooltip(Tooltip.create(msg("saleBlocked")));
    }
    @Override public boolean isPauseScreen(){return false;}
    @Override public void tick(){
        var p=minecraft.player;
        if(p==null||!p.isAlive()||p.isPassenger()||actor.level()!=p.level()||!actor.isAlive()||actor.isRemoved()||
                p.distanceToSqr(actor)>25||age>12&&actor.activity()!=Wayfarer.Activity.TALK){
            onClose();return;
        }
        if(++age>=LIFE-30||wait>0&&--wait==0){
            p.displayClientMessage(msg("stale"),true);onClose();
        }
    }
    @Override public void removed(){
        if(minecraft.getConnection()!=null)Travellers.close(actor,page.session());
    }
    private void line(GuiGraphics g,Component c,int top,int colour){
        g.drawString(font,ChartFrame.shorten(font,c,room),left,y+top,colour,false);
    }
    private void pair(GuiGraphics g,Component c,int top,int colour){
        int count=0;
        for(var row:font.split(c,room)){
            g.drawString(font,row,left,y+top,colour,false);
            if(++count==2)break;
            top+=font.lineHeight+1;
        }
    }
    private void work(GuiGraphics g,int top,Item item,Mode mode){
        g.renderItem(new ItemStack(item),left,y+top);
        var label=order(mode);
        int span=Math.max(font.width(order(Mode.TOOLS)),font.width(order(Mode.ARMS)))+28;
        g.drawString(font,label,left+20,y+top+4,GOLD,false);
        var rate=msg(mode==Mode.TOOLS?"toolsRate":"armsRate");
        int dy=font.width(rate)>room-span?0:4;
        g.drawWordWrap(font,rate,left+span,y+top+dy,room-span,INK);
    }
    private void forecastLine(GuiGraphics g,int top,int colour){
        int iron=tomorrow();
        pair(g,iron==0?msg("stop"):msg("next",iron),top,iron==0?WARN:colour);
    }
    private void deed(GuiGraphics g){
        var v=snapshot();
        if(!confirming&&notice!=null)pair(g,notice,29,GREEN);
        else pair(g,msg(confirming?"confirm":"offer",v.price()),29,confirming?GOLD:INK);
        line(g,msg("resources"),54,MUTED);
        work(g,71,Items.IRON_HOE,Mode.TOOLS);
        work(g,95,Items.IRON_SWORD,Mode.ARMS);
        pair(g,msg("supply"),121,MUTED);
        if(cash()<v.price())line(g,EscortWire.msg("funds"),156,WARN);
        else forecastLine(g,151,GREEN);
    }
    private void transfer(GuiGraphics g){
        var v=snapshot();
        pair(g,msg("transfer"),29,GOLD);
        pair(g,msg("salePrice",SALE),55,INK);
        pair(g,msg("saleTill",v.till()),78,INK);
        pair(g,msg("saleTotal",SALE+v.till()),103,GREEN);
        pair(g,msg("saleStock",v.stock()),128,WARN);
        pair(g,msg("saleAgain",v.price()),152,MUTED);
    }
    private void shop(GuiGraphics g){
        var v=snapshot();
        pair(g,notice==null?msg("managed"):notice,29,notice==null?INK:GREEN);
        var stock=msg("stock",v.stock(),6);
        line(g,stock,54,INK);
        if(font.width(stock)+70<room)for(int i=0;i<6;i++){
            int l=left+room-60+10*i;
            g.fill(l,y+54,l+8,y+61,i<v.stock()?0xffa9bcc0:0xff494a45);
        }
        line(g,msg("made",v.made()),67,MUTED);
        line(g,msg("till",v.till()),80,GOLD);
        forecastLine(g,93,MUTED);
        pair(g,msg("supply"),115,MUTED);
        line(g,msg("mode",order(v.mode())),140,GOLD);
    }
    @Override public void render(GuiGraphics g,int mx,int my,float dt){
        g.fillGradient(0,0,width,height,0x10090a09,0x8b0e100f);
        g.fill(x-2,y-2,x+w+2,y+HEIGHT+2,0xeb14110f);
        g.fill(x-1,y-1,x+w+1,y+HEIGHT+1,0xffab8853);
        g.fillGradient(x,y,x+w,y+HEIGHT,0xf1252420,0xf6171918);
        g.fillGradient(x+4,y+4,x+portrait,y+HEIGHT-4,0xff4d534a,0xff222320);
        g.fill(x+portrait,y+4,x+portrait+1,y+HEIGHT-4,0xff745e3e);
        int center=x+portrait/2+2,feet=y+HEIGHT-31;
        int size=Math.min((HEIGHT-43)/2,(portrait-14)*3/4);
        g.enableScissor(x+4,y+4,x+portrait,y+HEIGHT-25);
        InventoryScreen.renderEntityInInventoryFollowsMouse(g,center,feet,size,
                Math.max(-20,Math.min(20,center-mx)),Math.max(-11,Math.min(11,feet-size*1.6f-my)),actor);
        g.disableScissor();
        g.fill(x+5,y+HEIGHT-24,x+portrait,y+HEIGHT-23,0xff876944);
        g.drawCenteredString(font,ChartFrame.shorten(font,actor.line("name"),portrait-8),center,y+HEIGHT-18,GOLD);
        var purse=ChartFrame.shorten(font,EscortWire.msg("purse",cash()),room/2);
        int span=font.width(purse);
        g.drawString(font,ChartFrame.shorten(font,getTitle(),room-span-8),left,y+9,GOLD,false);
        g.drawString(font,purse,left+room-span,y+9,GOLD,false);
        g.fill(left,y+22,left+room,y+23,0xff715c40);
        if(snapshot().owner()==null)deed(g);
        else if(confirming)transfer(g);
        else shop(g);
        super.render(g,mx,my,dt);
    }
}
