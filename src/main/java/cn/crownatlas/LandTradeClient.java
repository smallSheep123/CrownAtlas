package cn.crownatlas;

import java.util.EnumMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.animal.horse.Horse;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import static cn.crownatlas.LandLedger.*;
import static cn.crownatlas.LandTradeWire.*;

/** One horse, two shared slots. Distant stops still show their quotes, but
 * only the server can acknowledge an order and return a fresh manifest. */
final class LandTradeClient extends Screen {
    private static final int GOLD=0xfff3c577,INK=0xffeee3c7,FADED=0xffc1bcaa,
            GREEN=0xffa4d6b1,RED=0xfff0aa89,HEIGHT=214;
    private final Horse horse;
    private final EnumMap<Action,Button> buttons=new EnumMap<>(Action.class);
    private Page page;
    private Action selected,last;
    private Component notice;
    private int x,y,w,age,wait;

    private LandTradeClient(Page page,Horse horse){
        super(msg("title"));
        this.page=page;this.horse=horse;
    }
    View snapshot(){return page.view();}
    long token(){return page.token();}
    long cash(){return page.cash();}
    boolean waiting(){return wait>0;}
    Button action(Action a){return buttons.get(a);}

    static void receive(Page next){
        var mc=Minecraft.getInstance();
        if(mc.player==null||mc.level==null)return;
        var from=mc.screen instanceof SaddleFreightClient s&&s.openingRoad(next.previous())?s:null;
        var road=mc.screen instanceof LandTradeClient r&&r.token()==next.previous()&&r.waiting()?r:null;
        var v=next.view();
        if(v==null){
            if(from!=null||road!=null){
                mc.player.displayClientMessage(next.result()==Result.AWAY?msg("face"):SaddleFreightWire.msg("stale"),true);
                mc.screen.onClose();
            }
            return;
        }
        if(mc.player.getUUID().equals(v.owner())&&mc.level.getEntity(next.actor()) instanceof Horse h&&
                h.getUUID().equals(v.horse())){
            if(from!=null&&next.result()==Result.OPEN&&from.snapshot().horse().equals(v.horse())&&
                    from.snapshot().actor()==next.actor()){
                mc.setScreen(new LandTradeClient(next,h));return;
            }
            if(road!=null&&road.horse==h&&next.result()==Result.MOVED){
                road.update(next);return;
            }
        }
        // Esc or another click won the race. Do not reopen a closed screen.
        if(mc.getConnection()!=null)choose(next,null);
    }
    private void update(Page next){
        var before=snapshot();
        notice=switch(selected){
            case ACCEPT->msg("accepted");
            case RETURN->msg("returned");
            case DELIVER->msg("delivered",before.wage());
            case BUY_IRON->msg("bought",before.buy());
            case SELL_IRON->msg("sold",before.sell());
        };
        last=selected;selected=null;page=next;wait=age=0;
        rebuildWidgets();
    }
    private void send(Action a){
        if(waiting()||page.duty()||!allowed(snapshot(),cash(),a))return;
        selected=a;notice=null;wait=80;
        for(var b:buttons.values())b.active=false;
        choose(page,a);
    }
    private void add(Action a,Component title,int col,int n,int top){
        int start=x+8+col*(w-13)/n;
        int end=x+8+(col+1)*(w-13)/n-3;
        var b=addRenderableWidget(new TravellerClient.Reply(start,y+top,end-start,title,ignored->send(a)));
        b.active=!waiting()&&!page.duty()&&allowed(snapshot(),cash(),a);
        if(a==Action.ACCEPT&&FreightClient.parcel(minecraft.player)!=null){
            b.active=false;
            b.setTooltip(net.minecraft.client.gui.components.Tooltip.create(MarchWire.msg("busy")));
        }
        buttons.put(a,b);
    }
    @Override protected void init(){
        w=Math.min(width-10,388);x=(width-w)/2;y=Math.max(3,(height-HEIGHT)/2);
        addRenderableWidget(new TravellerClient.Reply(x+w-78,y+5,70,FreightClient.msg("close"),b->onClose()));
        var v=snapshot();
        buttons.clear();
        add(Action.ACCEPT,msg("accept"),0,3,94);
        add(Action.RETURN,msg("return"),1,3,94);
        add(Action.DELIVER,msg("deliver",v.wage()),2,3,94);
        add(Action.BUY_IRON,msg("buy",v.buy()),0,2,142);
        add(Action.SELL_IRON,msg("sell",v.sell()),1,2,142);
    }
    @Override public boolean isPauseScreen(){return false;}
    @Override public void tick(){
        var p=minecraft.player;
        if(p==null||!p.isAlive()||p.isPassenger()||!p.getMainHandItem().isEmpty()||p.level()!=horse.level()||
                !horse.isAlive()||horse.isRemoved()||!SaddleFreight.near(p.distanceToSqr(horse))){
            onClose();return;
        }
        if(++age>=SaddleFreightWire.LIFETIME-40||wait>0&&--wait==0){
            p.displayClientMessage(SaddleFreightWire.msg("stale"),true);onClose();
        }
    }
    @Override public void removed(){if(minecraft.getConnection()!=null)choose(page,null);}

    static void cargo(GuiGraphics g,Font font,int x,int y,int w,String id){
        var item=switch(id){
            case "feed"->Items.WHEAT;
            case "iron"->Items.IRON_INGOT;
            default->Items.CHEST;
        };
        g.renderItem(new ItemStack(item),x+5,y);
        g.drawString(font,ChartFrame.shorten(font,msg(id),w-32),x+26,y+4,INK,false);
    }
    private void line(GuiGraphics g,Component c,int left,int top,int room,int colour){
        g.drawString(font,ChartFrame.shorten(font,c,room),x+left,y+top,colour,false);
    }
    private void pair(GuiGraphics g,Component c,int left,int top,int colour){
        int lines=0;
        for(var row:font.split(c,w-left-10)){
            g.drawString(font,row,x+left,y+top,colour,false);
            if(++lines==2)break;
            top+=font.lineHeight+1;
        }
    }
    private void route(GuiGraphics g,String id,int top,Component line){
        int label=Math.min(w/3,font.width(msg(id))+35);
        cargo(g,font,x+6,y+top,label,id);
        int left=label+9;
        pair(g,line,left,top+(font.width(line)<=w-left-10?4:0),INK);
    }
    @Override public void render(GuiGraphics g,int mx,int my,float dt){
        var v=snapshot();int used=v.portSlots()+v.feed()+v.iron();
        g.fill(x-1,y-1,x+w+1,y+HEIGHT+1,0xff22180f);
        g.fill(x,y,x+w,y+HEIGHT,0xffbd995f);
        g.fill(x+2,y+2,x+w-2,y+HEIGHT-2,0xff211f19);
        g.fill(x+6,y+25,x+w-6,y+26,0xff615945);
        line(g,getTitle(),10,10,w-95,GOLD);
        var purse=EscortWire.msg("purse",cash());
        int edge=w-Math.min(font.width(purse),w/2)-10;
        line(g,purse,edge,30,w-10-edge,GOLD);
        String place=switch(v.stop()){case NORTH->"north";case BRIDGE->"bridge";case ROAD->"road";};
        line(g,msg(place),10,30,edge-15,v.stop()==Stop.ROAD?FADED:GREEN);
        var space=msg("space",used,2);
        int start=Math.min(w/3,font.width(space)+20);
        line(g,space,10,51,start-12,FADED);
        for(int i=0;i<2;i++){
            int left=x+start+i*(w-start-5)/2;
            int width=(w-start-5)/2-3;
            g.fill(left,y+43,left+width,y+65,0xff322f26);
            if(i>=used)line(g,SaddleFreightWire.msg("empty"),left-x+6,51,width-9,FADED);
            else cargo(g,font,left,y+46,width,i<v.portSlots()?"port":i<v.portSlots()+v.feed()?"feed":"iron");
        }
        route(g,"feed",72,msg("routeFeed",v.wage()));
        route(g,"iron",120,msg("routeIron",v.buy(),v.sell()));
        g.fill(x+8,y+166,x+w-8,y+167,0xff615945);
        var tip=notice;
        int colour=GREEN;
        if(page.duty()){
            tip=EscortWire.msg("other");colour=FADED;
        }else if(tip==null&&v.stop()==Stop.BRIDGE&&used<2&&cash()<v.buy()&&v.feed()==0){
            tip=EscortWire.msg("funds");colour=RED;
        }else if(tip==null&&used==2){
            tip=SaddleFreightWire.msg("full");colour=FADED;
        }
        if(tip!=null)pair(g,tip,10,172,colour);
        pair(g,last==Action.ACCEPT||v.feed()>0&&v.stop()==Stop.NORTH?msg("way"):msg("range",RANGE),10,193,FADED);
        super.render(g,mx,my,dt);
    }
}
