package cn.crownatlas;

import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Local directions away from the compass. A name on a sign is not a visit:
 * the player's personal chart and permission to leave a pin never change. */
@Mod.EventBusSubscriber(modid="crownatlas",value=Dist.CLIENT)
public final class RoadGuideClient {
    private RoadGuideClient(){}
    private static final RoadGuide guide=new RoadGuide();
    private static RoadGuide.View view;
    private static Component first,second;
    private static int x,y,z,dir=-1,quiet;
    private static boolean shown,advice;

    private static Component label(String key,Object... args){
        return Component.translatable("journey.crownatlas.roads."+key,args);
    }
    private static Component place(int id){return ChartScreen.text("site."+id);}
    private static void describe(){
        var compass=label(RegionalRoads.direction(view.dir()));
        var road=view.exit();
        first=road==null?label("junction",compass):
                label("board",compass,place(road.to()),view.gate()?road.gateMetres():road.metres());
        var next=view.onward();
        second=next==null?null:label("city",place(next.city()),place(next.via()));
    }
    private static void hide(){
        shown=advice=false;
        dir=-1;
        view=null;
        first=second=null;
        guide.glance(null);
    }
    @SubscribeEvent public static void session(ClientPlayerNetworkEvent event){
        quiet=0;
        hide();
    }
    private static boolean ready(Minecraft mc){
        var p=mc.player;
        return p!=null&&mc.level!=null&&mc.screen==null&&mc.getOverlay()==null&&!mc.isPaused()
                &&mc.getCameraEntity()==p&&!mc.options.hideGui&&!mc.options.renderDebug
                &&!p.isSpectator()&&p.isAlive()&&!p.isPassenger()&&!p.getAbilities().flying
                &&!p.isFallFlying()&&!p.isShiftKeyDown()&&!p.isUsingItem()&&!p.isSleeping()
                &&Math.abs(p.getXRot())<50&&!EscortClient.active()&&!SailClient.onDeck()
                &&!SailClient.ashore();
    }
    @SubscribeEvent public static void tick(TickEvent.ClientTickEvent e){
        if(e.phase!=TickEvent.Phase.END)return;
        var mc=Minecraft.getInstance();
        var p=mc.player;
        if(p!=null&&(p.hurtTime>0||p.swinging||mc.options.keyAttack.isDown()))quiet=45;
        if(quiet>0)quiet--;
        if(quiet>0||!ready(mc)){hide();return;}
        int d=RoadGuide.facing(p.getYRot());
        int bx=p.getBlockX(),by=p.getBlockY(),bz=p.getBlockZ();
        if(d<0||!ChartClient.known(bx,bz)){hide();return;}
        // Cache empty cells too. Only a visible, unstudied outbound road
        // needs the extra sky and sight check for the optional gesture.
        if(d!=dir||bx!=x||by!=y||bz!=z){
            advice=false;
            dir=d;x=bx;y=by;z=bz;
            var near=RoadGuide.near(x,y,z,dir);
            if(!java.util.Objects.equals(view,near)){
                view=near;
                if(view!=null)describe();
            }
        }
        shown=guide.glance(view);
        var lore=ChartClient.lore();
        if(!shown||lore==null||!lore.needs(view.town()))advice=false;
        else if((p.tickCount&3)==0)advice=TrailLore.at(view,x,z)!=null&&TrailLore.clear(p);
    }
    @SubscribeEvent public static void draw(RenderGuiEvent.Post e){
        if(!shown||first==null)return;
        var mc=Minecraft.getInstance();
        if(!ready(mc)||dir!=RoadGuide.facing(mc.player.getYRot()))return;
        var g=e.getGuiGraphics();
        var font=mc.font;
        int top=7,left=7;
        int bottom=top+(second==null?16:27);
        int right=left+10+Math.max(font.width(first),second==null?0:font.width(second));
        if(right>g.guiWidth()-148||bottom>=g.guiHeight()/2-8)return;
        var hint=advice?TrailLore.text("button"):null;
        if(hint!=null){
            int fit=left+10+font.width(hint);
            if(fit>g.guiWidth()-148||bottom+11>=g.guiHeight()/2-8)hint=null;
            else {right=Math.max(right,fit);bottom+=11;}
        }
        g.fill(left,top,right,bottom,0xd21d1a16);
        g.fill(left,top,left+2,bottom,0xffc29c5c);
        g.drawString(font,first,left+6,top+4,0xffffe6a8,false);
        if(second!=null)g.drawString(font,second,left+6,top+15,0xffede3c6,false);
        if(hint!=null)g.drawString(font,hint,left+6,bottom-12,0xffc1e29d,false);
    }
}
