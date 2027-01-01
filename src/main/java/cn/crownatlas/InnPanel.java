package cn.crownatlas;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

/** A leaf of the conversation. Clicks name a source slot, never a client item. */
final class InnPanel {
    private static final int WIDTH=314,HEIGHT=206,LEFT=124,RIGHT=304,PITCH=20;
    private static final int GOLD=0xfff2cd8c,INK=0xffeee1c7,QUIET=0xffbbbcae,
            GOOD=0xffa4d6b1,WARN=0xffffad83,RULE=0xff745e3e;
    // Share the same one-use exchange between innkeepers and coachmen.
    // Back resumes the existing conversation, not a new offer/session.
    private final Wayfarer host;
    private final int session;
    private final Runnable rebuild;
    private InnWire.View page;
    private int request,wait;
    InnPanel(Wayfarer host,int session,Runnable rebuild){
        this.host=host;this.session=session;this.rebuild=rebuild;
    }
    boolean waiting(){return wait>0;}
    InnWire.View page(){return page;}
    void receive(InnWire.View view){
        if(!waiting()||view.request()!=request||view.actor()!=host.getId()||
                !view.npc().equals(host.getUUID())||view.session()!=session)return;
        wait=0;page=view;
        rebuild.run();
    }
    void tick(Minecraft mc){
        if(wait>0&&--wait==0){
            back();
            if(mc.player!=null)mc.player.displayClientMessage(text("timeout"),true);
        }
    }
    void back(){
        InnWire.send(host,session,++request,page,-2,false);
        wait=0;page=null;
        rebuild.run();
    }
    void open(){
        if(page==null&&!waiting()&&InnLocker.site(host.identity())!=null){
            wait=100;
            InnWire.send(host,session,++request,null,-1,false);
        }
    }
    boolean click(int width,int height,double mx,double my,int button){
        if(page==null)return false;
        int slot=hit(width,height,mx,my);
        if(slot==-1||button!=0&&button!=1)return true;
        if(slot==-2){back();return true;}
        if(waiting()||(slot<36?page.pack().get(slot):page.slots().get(slot-36)).isEmpty())return true;
        wait=100;
        InnWire.send(host,session,++request,page,slot,button==1);
        return true;
    }

    private record Layout(int x,int y,float scale){
        static Layout of(int width,int height){
            float scale=Math.max(.01f,Math.min(1f,Math.min((width-8f)/WIDTH,(height-8f)/HEIGHT)));
            return new Layout((width-Math.round(WIDTH*scale))/2,(height-Math.round(HEIGHT*scale))/2,scale);
        }
    }
    // MC inventory 9..35, then hotbar 0..8. Storage occupies the top row.
    private static int left(int slot){return slot==-2?240:LEFT+slot%9*PITCH;}
    private static int top(int slot){
        if(slot==-2)return 181;
        if(slot>=36)return 23;
        return slot<9?125:61+(slot/9-1)*PITCH;
    }
    static int centerX(int width,int height,int slot){
        var box=Layout.of(width,height);
        return box.x+Math.round((left(slot)+(slot==-2?32:10))*box.scale);
    }
    static int centerY(int width,int height,int slot){
        var box=Layout.of(width,height);
        return box.y+Math.round((top(slot)+(slot==-2?9:10))*box.scale);
    }
    int hit(int width,int height,double mx,double my){
        var box=Layout.of(width,height);
        double x=(mx-box.x)/box.scale,y=(my-box.y)/box.scale;
        if(x>=left(-2)&&x<RIGHT&&y>=top(-2)&&y<top(-2)+18)return -2;
        if(x<LEFT||x>=RIGHT)return -1;
        int column=(int)(x-LEFT)/PITCH;
        for(int row=0;row<5;row++){
            int slot=9*row+column;
            if(y>=top(slot)&&y<top(slot)+PITCH)return slot;
        }
        return -1;
    }

    private static Component text(String key,Object... args){
        return Component.translatable("journey.crownatlas.inn."+key,args);
    }
    private static void label(GuiGraphics g,Font f,Component msg,int x,int y,int room,int color){
        g.drawString(f,ChartFrame.shorten(f,msg,room),x,y,color,false);
    }
    private static void right(GuiGraphics g,Font f,Component msg,int y,int room,int color){
        var fit=ChartFrame.shorten(f,msg,room);
        g.drawString(f,fit,RIGHT-f.width(fit),y,color,false);
    }
    private void portrait(GuiGraphics g,Font f,int mx,int my){
        g.fillGradient(4,4,114,HEIGHT-4,0xff4d534a,0xff222320);
        g.fill(114,4,115,HEIGHT-4,RULE);
        InventoryScreen.renderEntityInInventoryFollowsMouse(g,59,175,70,
                Math.max(-20,Math.min(20,59-mx)),Math.max(-11,Math.min(11,63-my)),host);
        g.fill(4,181,114,HEIGHT-4,0xff22231f);
        g.fill(4,181,114,182,RULE);
        g.drawCenteredString(f,ChartFrame.shorten(f,host.line("name"),100),59,187,GOLD);
    }
    private static void cell(GuiGraphics g,Font f,ItemStack item,int slot,boolean hot){
        int x=left(slot),y=top(slot);
        boolean stored=slot>=36;
        g.fill(x,y,x+19,y+19,hot?GOLD:stored?0xffa0804e:0xff615945);
        g.fill(x+1,y+1,x+18,y+18,hot?0xff455850:stored?0xff372f24:0xff22241f);
        if(item.isEmpty())return;
        g.renderItem(item,x+2,y+2);
        g.renderItemDecorations(f,item,x+2,y+2);
    }
    void render(GuiGraphics g,Font f,int width,int height,int mx,int my){
        var view=page;
        boolean pending=waiting();
        var box=Layout.of(width,height);
        int hover=hit(width,height,mx,my);
        g.fillGradient(0,0,width,height,0x10090a09,0x8b0e100f);
        g.pose().pushPose();
        g.pose().translate(box.x,box.y,0);
        g.pose().scale(box.scale,box.scale,1);
        g.fill(-2,-2,WIDTH+2,HEIGHT+2,0xeb14110f);
        g.fill(-1,-1,WIDTH+1,HEIGHT+1,0xffab8853);
        g.fillGradient(0,0,WIDTH,HEIGHT,0xf7252420,0xfc171918);
        portrait(g,f,(int)((mx-box.x)/box.scale),(int)((my-box.y)/box.scale));
        int free=0;
        ItemStack focus=ItemStack.EMPTY;
        for(int i=0;i<45;i++){
            var item=i<36?view.pack().get(i):view.slots().get(i-36);
            if(i>=36&&item.isEmpty())free++;
            if(hover==i)focus=item;
            cell(g,f,item,i,!pending&&hover==i);
        }
        var site=InnLocker.site(host.identity());
        if(site!=null)label(g,f,text(site.title),LEFT,8,112,GOLD);
        right(g,f,text("free",free),8,65,free==0?WARN:GOOD);
        label(g,f,text("pack"),LEFT,48,47,INK);
        var load=new RoadLoad.View(view.grams());
        if(!pending&&!focus.isEmpty()){
            // Estimate a full stack only. The server may transfer fewer items or refuse.
            long delta=RoadLoadItems.stack(focus)*(hover>=36?1L:-1L);
            int grams=(int)Math.max(0L,Math.min(Integer.MAX_VALUE,view.grams()+delta));
            var after=new RoadLoad.View(grams);
            var estimate=text("estimate",after.kg()).copy().append("  ").append(text("slow",after.slowPercent()));
            right(g,f,estimate,48,132,after.slowPercent()>0?WARN:GOOD);
        }
        label(g,f,text("load",load.kg(),load.limitKg()),LEFT,150,115,INK);
        right(g,f,text("slow",load.slowPercent()),150,64,load.slowPercent()>0?WARN:GOOD);
        g.fill(LEFT,162,RIGHT,163,RULE);
        String status=pending?"pending":view.status();
        if(status.equals("ok")&&site!=null&&site.station())status="stationOk";
        if(!status.isEmpty())label(g,f,text(status),LEFT,167,RIGHT-LEFT,
                pending?GOLD:view.status().equals("ok")?GOOD:WARN);
        label(g,f,text("hint"),LEFT,186,left(-2)-LEFT-3,QUIET);
        boolean back=hover==-2;
        g.fill(left(-2),top(-2),RIGHT,top(-2)+18,back?GOLD:RULE);
        g.fill(left(-2)+1,top(-2)+1,RIGHT-1,top(-2)+17,back?0xff374b44:0xff292c28);
        g.drawCenteredString(f,ChartFrame.shorten(f,text("back"),60),272,186,back?GOLD:INK);
        g.pose().popPose();
        if(!focus.isEmpty())g.renderTooltip(f,focus,mx,my);
    }
}
