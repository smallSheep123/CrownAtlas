package cn.crownatlas;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.network.chat.Component;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ContainerScreenEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import static cn.crownatlas.RationWire.msg;
import static cn.crownatlas.Rations.*;

@Mod.EventBusSubscriber(modid="crownatlas",value=Dist.CLIENT)
public final class RationClient {
    private RationClient(){}
    // This is the surveyed tally station, never the foreman's current
    // position. The pin belongs to the player. Neither can reveal terrain.
    private static final class Quay {
        static final HarbourPlan PORT=HarbourPlan.ALL[7];
        static final int X=PORT.x(-23,179),Z=PORT.z(-23,179);
        static final ChartScreen.Symbol SIGN=new ChartScreen.Symbol(X+.5,Z+.5,
                ChartScreen.Kind.LANDMARK,msg("quay"),0);
    }
    static ChartScreen.Symbol destination(){
        return FreightClient.provisions(Minecraft.getInstance().player)!=null&&
                ChartClient.known(Quay.X,Quay.Z)?Quay.SIGN:null;
    }
    static Component button(Offer o){
        return msg(o.action().key,msg(o.kind().key),Math.abs(o.action().delta()));
    }
    static Component note(Offer o){
        var name=msg(o.kind().key);
        if(o.action()==Action.GIVE)return null;
        if(o.action()==Action.CARRY||o.action()==Action.RETURN){
            var seller=CounterFolk.member(o.kind().seller);
            return msg("carrying",name,TravellerClient.text(seller.stem()+".name"));
        }
        if(o.action()==Action.BUY||o.action()==Action.POOR||o.action()==Action.FULL){
            var offered=Component.empty().append(msg("offer",name,PRICE,PAY,PAY-PRICE))
                    .append("\n").append(msg("wallet",o.cash(),o.left()));
            if(!o.action().enabled())offered.append("\n").append(msg(o.action().key));
            return offered;
        }
        return msg(o.action().key);
    }
    // Keep a complete paragraph together where possible. If the full route
    // needs both margins, put the first half above the inventory. Neither
    // margin can steal space from slots, the recipe book or the tooltip.
    static int rows(int free,int lineHeight){return Math.max(0,(free-6)/lineHeight);}
    static int upper(int count,int above,int below){
        if(count<=above)return count;
        if(count<=below)return 0;
        if(count>above+below)return -1;
        return Math.min(above,Math.max((count+1)/2,count-below));
    }
    @SubscribeEvent public static void pack(ContainerScreenEvent.Render.Foreground e){
        if(!(e.getContainerScreen() instanceof InventoryScreen screen))return;
        var mc=Minecraft.getInstance();
        var meal=FreightClient.provisions(mc.player);
        var parcel=FreightClient.parcel(mc.player);
        if(meal==null&&parcel==null||screen.width<100)return;
        var font=mc.font;
        int top=screen.getGuiTop(),height=screen.getYSize(),step=font.lineHeight;
        int above=rows(top,step),below=rows(screen.height-top-height,step);
        if(above+below==0)return;
        var lines=font.split(parcel!=null?MarchWire.carry(parcel):msg("route",msg(meal.key)),screen.width-14);
        if(meal!=null&&lines.size()>above+below)lines=font.split(msg("short",msg(meal.key)),screen.width-14);
        int split=upper(lines.size(),above,below);
        if(split<0)return;
        // Forge fires after the slot labels at the translated container origin.
        // Subtract the current left edge, including the open recipe book offset.
        var g=e.getGuiGraphics();
        for(int i=0;i<lines.size();i++){
            var line=lines.get(i);
            int width=font.width(line),x=(screen.width-width)/2-screen.getGuiLeft();
            int y=i<split?-4-(split-i)*step:height+4+(i-split)*step;
            g.fill(x-3,y-1,x+width+3,y+step,0xcd241c14);
            g.drawString(font,line,x,y,0xffffe4ab,false);
        }
    }
}
