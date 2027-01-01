package cn.crownatlas;

import java.util.Locale;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import static cn.crownatlas.Freight.*;

/** Seated in the conversation, to retain the person, their pose and the
 * harbour behind them. Never predicts a change to the purse or cargo. */
final class FreightClient {
    private static final Map<Player,FreightWire.Pack> worn=new WeakHashMap<>();
    private static int stamp(Player p){var pack=worn.get(p);return pack==null?0:pack.stamp();}
    static MarchDelivery.Ticket parcel(Player p){var pack=worn.get(p);return pack==null?null:pack.parcel();}
    static MarchDelivery.Kind shape(Player p){var pack=worn.get(p);return pack==null?null:pack.shape();}
    private static final int INK=0xffeee3c7,FADED=0xffc1bcaa,HONEY=0xfff3c577,GREEN=0xffa4d6b1,
            IRON=0xff615945,ERR=0xfff0aa89;
    private static final int[] COLORS={0xffda694e,0xff6eadd7,0xff67b88c};
    static int receipt(Player p){return Rations.freight(stamp(p));}
    static Rations.Kind provisions(Player p){return Rations.parcel(stamp(p));}
    static int carried(Player p){return Freight.worn(receipt(p));}
    static void wear(FreightWire.Pack pack){
        var mc=Minecraft.getInstance();
        if(mc.level!=null&&mc.level.getEntity(pack.id()) instanceof Player p&&p.getUUID().equals(pack.player())){
            if(pack.stamp()==0&&pack.shape()==null)worn.remove(p);
            else worn.put(p,pack);
        }
    }
    static void receive(FreightWire.View v){
        if(Minecraft.getInstance().screen instanceof TravellerClient.Conversation ui)ui.counter(v);
    }
    static Component msg(String suffix,Object... values){
        return Component.translatable("journey.crownatlas.freight."+suffix,values);
    }
    static Component name(Enum<?> item){return msg(item.name().toLowerCase(Locale.ROOT));}
    static int colour(Cord cord){return COLORS[cord.ordinal()];}
    private FreightWire.View view;
    private Cord selected=Cord.RED;
    private CarrierPanel carrier;
    FreightWire.View snapshot(){return view;}
    void send(CarrierDesk.Action action,int row){
        if(waiting())return;
        sent=60;
        FreightWire.dispatch(view,action,row);
    }
    private int sent;
    private int x,y,w,h,step,verb,buttons,count,margin;
    private int slots(){
        // Keep controls anchored when one or both slots are sold or filled.
        return view.port()==7?4:3;
    }
    int height(){return carrier==null?103+35*slots():224;}
    private Font font;
    void update(FreightWire.View v){
        view=v;sent=0;
        if(v.token()==0)carrier=null;
        if(carrier!=null)carrier.update();
    }
    boolean waiting(){return sent>0;}
    boolean tick(){return (carrier!=null&&carrier.tick())||sent>0&&--sent==0;}
    private void button(Consumer<TravellerClient.Reply> add,int at,int top,int width,Component text,Runnable use,boolean enabled){
        var b=new TravellerClient.Reply(at,top,width,text,ignored->use.run());
        b.active=enabled;
        add.accept(b);
    }
    void init(Font face,int left,int top,int width,int height,Consumer<TravellerClient.Reply> add,Runnable redraw,Runnable close){
        font=face;x=left;y=top;w=width;h=height;
        if(carrier!=null){
            carrier.init(face,x,y,w,h,add,redraw,()->{carrier=null;redraw.run();},close);
            return;
        }
        if(view.token()!=0){
            int mid=Math.min(91,w/3);
            button(add,x+(w-mid)/2,y+26,mid,CarrierDesk.msg("open"),()->{
                carrier=new CarrierPanel(this);
                carrier.update();
                redraw.run();
            },!waiting());
        }
        buttons=top+h-26;
        step=Math.min(35,(buttons-y-75)/slots());
        margin=w>216?30:23;
        verb=Math.min(127,(w-margin-5)/2);
        int current=provisions(Minecraft.getInstance().player)==null?0:1;
        for(var item:view.rows())if(!item.buying())current++;
        count=current;
        for(int i=0;i<view.rows().size();i++){
            int index=i;var item=view.rows().get(i);
            String action=item.buying()?"buy":view.port()==item.good().home?"return":"sell";
            button(add,x+margin,y+47+i*step,verb,msg(action,name(item.good()),item.unit()),()->{
                if(waiting())return;
                sent=60;
                FreightWire.choose(view,index,selected);
                redraw.run();
            },!waiting()&&item.left()>0&&(!item.buying()||count<2&&view.cash()>=item.unit()));
        }
        int part=(width-12)/4;
        if(view.token()!=0)for(var cord:CORDS){
            int at=x+cord.ordinal()*(part+4);
            button(add,at,buttons,part,msg("color",name(cord)),()->{
                selected=cord;
                redraw.run();
            },!waiting()&&cord!=selected);
        }
        button(add,x+w-part,buttons,part,msg("close"),close,true);
    }
    private void line(GuiGraphics g,Component label,int at,int row,int span,int color){
        if(span<6)return;
        if(font.width(label)<=span)g.drawString(font,label,at,row,color,false);
        else{
            float scale=Math.max(.68f,(float)span/font.width(label));
            g.pose().pushPose();g.pose().translate(at,row+1,0);g.pose().scale(scale,scale,1);
            g.drawString(font,font.substrByWidth(label,(int)(span/scale)).getString(),0,0,color,false);
            g.pose().popPose();
        }
    }
    private void models(GuiGraphics g){
        if(view.rows().isEmpty())return;
        var stack=g.pose();
        g.flush();
        var buffers=Minecraft.getInstance().renderBuffers().bufferSource();
        var out=buffers.getBuffer(WindshipRenderer.SHEET);
        int i=0;
        for(var row:view.rows()){
            var binding=row.buying()?selected:row.cord();
            int code=(row.good().ordinal()+1)|(binding.ordinal()<<3);
            stack.pushPose();
            stack.translate(x+margin*.53,y+61+i*step,64);
            float scale=margin<25?22:26;
            stack.scale(scale,-scale,scale);
            stack.mulPose(com.mojang.math.Axis.XP.rotationDegrees(25));
            stack.mulPose(com.mojang.math.Axis.YP.rotationDegrees(-32));
            WindshipRenderer.draw(out,stack,0xf000f0,FreightMesh.lot(code,0,false));
            stack.popPose();
            i++;
        }
        buffers.endBatch(WindshipRenderer.SHEET);
    }
    void render(GuiGraphics g,int mx,int my){
        if(carrier!=null){carrier.render(g);return;}
        var cash=msg("purse",view.cash());
        int purse=Math.min(w/2,font.width(cash));
        line(g,msg("here",SailText.port(view.port())),x,y+10,w-purse-5,HONEY);
        line(g,cash,x+w-purse,y+10,purse,INK);
        g.fill(x,y+24,x+w,y+25,IRON);
        line(g,msg("title"),x,y+31,w/3-2,INK);
        var total=msg("pack",count,2);
        line(g,total,x+w-Math.min(w/3-1,font.width(total)),y+31,w/3-1,GREEN);
        Component hover=null;
        int n=0;
        for(var item:view.rows()){
            int top=y+46+n*step;
            boolean buy=item.buying();
            boolean over=mx>=x&&mx<x+w&&my>=top-1&&my<top+step-1;
            int color=colour(buy?selected:item.cord());
            g.fill(x,top-1,x+w,top+19,over?0xff3d4035:0xff2b2b25);
            g.fill(x,top-1,x+2,top+19,color);
            var first=buy?msg("stock",item.left()):msg("carry",name(item.cord()),name(item.good()));
            line(g,first,x+verb+margin+7,top+6,w-verb-margin-9,buy?FADED:color);
            Component detail=buy?msg("rumor",SailText.port(item.good().buyer),item.rumour(),name(item.good())):
                    view.port()==item.good().home?msg("local"):msg("offer",item.left());
            if(step>=30)line(g,detail,x+4,top+21,w-5,buy?FADED:GREEN);
            if(over)hover=item.left()==0?msg("wait"):buy&&count>=2?msg("full"):
                    buy&&view.cash()<item.unit()?msg("poor"):detail;
            n++;
        }
        models(g);
        if(count==0&&view.token()!=0&&n<3){
            line(g,msg("empty"),x+3,y+53+n*step,w-6,FADED);
            if(step>=30)line(g,msg("come"),x+3,y+68+n*step,w-6,INK);
        }
        var result=view.result();
        var speech=result==Result.OPEN?msg("tally"):result==Result.AWAY?msg("contract"):name(result);
        boolean problem=result.ordinal()>=Result.FULL.ordinal();
        if(hover!=null&&(step<30||result==Result.OPEN))speech=hover;
        g.fill(x,buttons-25,x+w,buttons-24,IRON);
        line(g,speech,x,buttons-18,w,problem?ERR:INK);
        if(view.token()!=0){
            int part=(w-12)/4;
            int start=x+selected.ordinal()*(part+4);
            g.fill(start,buttons-2,start+part,buttons,colour(selected));
        }
    }
}
