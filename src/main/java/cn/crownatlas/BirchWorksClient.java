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
    private Button cancel,officeButton;
    private boolean confirming,office;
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
    Button officeButton(){return officeButton;}
    BirchOffice.Status status(){return page.office();}
    BirchOffice.Aid aid(){return page.aid();}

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
            case TAKE,LEAVE,FIT,RELIEVE->null;
            default->msg("changed",order(next.view().mode()));
        };
        page=next;confirming=false;selected=null;wait=0;
        rebuildWidgets();
    }
    private void send(Act a){
        if(waiting()||!allowed(page,a))return;
        if(confirming&&selected!=a)return;
        if((a==Act.BUY||a==Act.SELL||a==Act.FIT||a==Act.RELIEVE)&&!confirming){
            selected=a;confirming=true;rebuildWidgets();return;
        }
        selected=a;wait=80;notice=null;
        for(var b:buttons.values())b.active=false;
        if(officeButton!=null)officeButton.active=false;
        if(cancel!=null)cancel.active=false;
        choose(page,a);
    }
    private void decline(){
        if(waiting())return;
        selected=null;confirming=false;
        rebuildWidgets();
    }
    private void office(boolean open){
        if(waiting())return;
        office=open;confirming=false;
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
        buttons.clear();cancel=officeButton=null;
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
        if(office){
            if(confirming){
                add(selected,0,2,179,msg(selected==Act.RELIEVE?"office.relieve":"office.forge"));
                cancel=slot(1,2,179,msg("cancel"),b->decline());
                cancel.active=!waiting();
            }else{
                if(status().serving()){
                    add(Act.FIT,0,2,155,msg("office.forge"));
                    add(Act.RELIEVE,1,2,155,msg("office.relieve"));
                    add(Act.LEAVE,1,2,179,msg("office.leave"));
                }else add(Act.TAKE,0,1,155,msg("office.take"));
                officeButton=slot(0,status().serving()?2:1,179,msg("office.back"),b->office(false));
                officeButton.active=!waiting();
            }
            return;
        }
        if(confirming){
            add(Act.SELL,0,2,179,msg("sellConfirm"));
            cancel=slot(1,2,179,msg("cancel"),b->decline());
            cancel.active=!waiting();
            return;
        }
        officeButton=slot(2,3,132,msg("office.open"),b->office(true));
        officeButton.active=!waiting();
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
        forecastLine(g,90,MUTED);
        pair(g,msg("supply"),111,MUTED);
        g.drawString(font,ChartFrame.shorten(font,msg("mode",order(v.mode())),officeButton.getX()-left-4),
                left,y+137,GOLD,false);
    }
    private void appointment(GuiGraphics g){
        var state=status();
        if(!state.serving()){
            pair(g,msg("office.need"),29,state.qualified()?INK:WARN);
            pair(g,msg("office.offer"),54,MUTED);
            pair(g,msg("office.effect"),79,INK);
            pair(g,msg("office.aidOffer"),104,MUTED);
        }else{
            pair(g,msg("office.stock",snapshot().stock()),29,snapshot().stock()==0?WARN:MUTED);
            pair(g,msg("office.effect"),54,INK);
            if(aid().offered()){
                pair(g,msg("office.aidReady"),79,INK);
                pair(g,msg("office.aidQuote",aid().before,aid().before-1),104,GREEN);
            }else{
                pair(g,msg("office.current"),79,GREEN);
                boolean paid=aid()==BirchOffice.Aid.PAID;
                pair(g,msg(paid?"office.aidPaid":"office.aidOffer"),104,paid?GREEN:MUTED);
            }
        }
        if(confirming)pair(g,msg(selected==Act.RELIEVE?"office.aidConfirm":"office.confirm"),129,GOLD);
        else if(aid().offered()&&cash()<BirchOffice.RELIEF_COST)pair(g,msg("office.aidPoor"),129,WARN);
        else if(state.ready()||state.used())pair(g,msg("office."+(state.ready()?"ready":"used")),129,GREEN);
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
        g.drawString(font,ChartFrame.shorten(font,office?msg("office.title"):getTitle(),room-span-8),left,y+9,GOLD,false);
        g.drawString(font,purse,left+room-span,y+9,GOLD,false);
        g.fill(left,y+22,left+room,y+23,0xff715c40);
        if(snapshot().owner()==null)deed(g);
        else if(office)appointment(g);
        else if(confirming)transfer(g);
        else shop(g);
        super.render(g,mx,my,dt);
    }
}
