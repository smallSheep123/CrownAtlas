package cn.crownatlas;

import java.util.Locale;
import java.util.function.Consumer;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import static cn.crownatlas.CarrierDesk.*;
import static cn.crownatlas.Consignment.Stage.*;
import static java.lang.Math.*;

/** A second leaf of the merchant's counter. A quote is a preview, never a
 * debit. All commands return through the live conversation's one-use token. */
final class CarrierPanel {
    private static final int BISCUIT=0xffefdfc2,MUTED=0xffc6bea8,GOLD=0xfff3c577,
            SEA=0xffa4d6b1,RED=0xffffad83,RULE=0xff745e3e;
    private final FreightClient counter;
    private int index=-1,age;
    private long chosen;
    private int x,y,w,h;
    private FreightWire.View v;
    private Font font;
    private Consumer<TravellerClient.Reply> add;
    private Runnable redraw;
    private final int[] options=new int[2];
    private int count;
    CarrierPanel(FreightClient counter){this.counter=counter;}
    void update(){
        v=counter.snapshot();age=0;
        int prior=index;index=-1;count=0;
        for(int i=0;i<v.rows().size();i++){
            var l=v.rows().get(i);
            if(!l.buying()&&l.good().home==v.port()&&count<options.length){
                options[count++]=i;
                if(l.serial()==chosen)index=i;
            }
        }
        if(v.page().active()!=null)index=-1;
        else if(count==1)index=options[0];
        if(index<0||prior!=index)chosen=0;
    }
    boolean tick(){
        var s=v.page().active();
        age++;
        return s!=null&&age==s.untilCast()&&s.stage()==OUT;
    }
    private void button(int left,int top,int width,Component title,Runnable action){
        var b=new TravellerClient.Reply(left,top,width,title,ignored->{if(!counter.waiting())action.run();});
        b.active=!counter.waiting();
        add.accept(b);
    }
    private void act(Action op){
        counter.send(op,index);
        redraw.run();
    }
    void init(Font f,int left,int top,int width,int height,Consumer<TravellerClient.Reply> output,
              Runnable redraw,Runnable market,Runnable close){
        this.redraw=redraw;add=output;font=f;x=left;y=top;w=width;h=height;
        int foot=y+h-26,part=(w-8)/3;
        button(x,foot,part,msg("market"),market);
        button(x+w-part,foot,part,FreightClient.msg("close"),close);
        var s=v.page().active();
        if(s!=null){
            button(x+part+4,foot,w-2*part-8,msg("refresh"),()->act(Action.REFRESH));
            if(v.port()==s.good().home){
                if(s.stage()==OUT&&s.untilCast()>age)
                    button(x,foot-24,w,msg("cancel"),()->act(Action.CANCEL));
                if(s.stage()==READY)
                    button(x,foot-24,w,msg("claim"),()->act(Action.TAKE));
            }
        }else if(index>=0){
            if(count>1)button(x+part+4,foot,w-2*part-8,msg("back"),()->{chosen=0;index=-1;redraw.run();});
            button(x,foot-24,w,msg("confirm"),()->act(Action.SIGN));
        }else for(int j=0;j<count;j++){
            int n=options[j];var l=v.rows().get(n);
            button(x,y+45+j*23,w,FreightClient.msg("carry",label(l.cord()),label(l.good())),()->{
                chosen=l.serial();index=n;redraw.run();
            });
        }
    }
    private void line(GuiGraphics g,Component text,int top,int color){
        int size=font.width(text);
        if(size<=w){g.drawString(font,text,x,top,color,false);return;}
        // Contract terms, including the maximum loss, must remain visible.
        float scale=(w-1f)/size;
        g.pose().pushPose();g.pose().translate(x,top+1,0);g.pose().scale(scale,scale,1);
        g.drawString(font,text,0,0,color,false);g.pose().popPose();
    }
    void render(GuiGraphics g){
        var page=v.page();
        var s=page.active();
        var current=FreightClient.msg("purse",v.cash());
        g.drawString(font,msg("header"),x,y+9,GOLD,false);
        g.drawString(font,current,x+w-font.width(current),y+9,GOLD,false);
        g.fill(x,y+23,x+w,y+24,RULE);
        int top=y+30,foot=y+h-26,dy=min(18,max(11,(h-99)/6));
        if(s!=null){
            line(g,s.heading(),top,GOLD);
            line(g,s.summary(age),top+dy,SEA);
            line(g,msg("manifest",label(s.good()),SailText.port(s.good().buyer)),top+2*dy,BISCUIT);
            if(s.stage()==BACK&&s.price()>0)line(g,s.costs(),top+3*dy,BISCUIT);
            else if(s.stage()==BACK)line(g,msg("refusal"),top+3*dy,MUTED);
            else if(s.stage()==READY||s.untilCast()>age)line(g,msg("atHome",SailText.port(s.good().home)),top+3*dy,MUTED);
            if(s.stage()==OUT||s.stage()==BACK)line(g,msg("watch"),top+4*dy,MUTED);
            line(g,msg("reportKey",EscortWire.key()),top+5*dy,GOLD);
        }else if(index>=0){
            var row=v.rows().get(index);
            var good=row.good();
            int price=0;
            for(var r:v.rows())if(r.buying()&&r.good()==good)price=r.rumour();
            int minutes=(2*Consignment.duration(good)+600+1199)/1200;
            line(g,FreightClient.msg("carry",label(row.cord()),label(good)),top,GOLD);
            line(g,msg("route",SailText.port(good.home),SailText.port(good.buyer),minutes),top+dy,BISCUIT);
            line(g,msg("price",good.cost,price,1),top+2*dy,BISCUIT);
            line(g,price>good.cost?msg("profit",price-1,price-1-good.cost):msg("noSale"),top+3*dy,SEA);
            line(g,msg("short"),top+4*dy,RED);
            line(g,msg("refusal"),top+5*dy,MUTED);
        }else{
            boolean owns=v.rows().stream().anyMatch(r->!r.buying());
            line(g,msg(count>0?"pick":owns?"other":"none"),top,BISCUIT);
            var last=page.report();
            int at=count>0?y+96:top+dy+8;
            if(last!=null){
                line(g,msg("report"),at,GOLD);
                line(g,last.summary(age),at+dy,SEA);
                if(last.stage()==PAID){
                    line(g,last.costs(),at+2*dy,BISCUIT);
                    line(g,last.receipt(v.cash()),at+3*dy,BISCUIT);
                }
            }
        }
        var reply=page.reply();
        boolean warn=reply==Reply.CHANGED||reply==Reply.BLOCKED||reply==Reply.CLEAR;
        int hint=s==null&&index<0?foot-17:foot-38;
        if(reply!=Reply.NONE&&age<90)line(g,msg(reply.name().toLowerCase(Locale.ROOT)),hint,warn?RED:SEA);
        else if(s==null&&index>=0)line(g,msg("window"),hint,GOLD);
    }
}
