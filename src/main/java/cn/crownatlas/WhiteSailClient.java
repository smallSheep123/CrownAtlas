package cn.crownatlas;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import static cn.crownatlas.WhiteSailRelay.*;

/** The map reads one optional objective. Use is intercepted only on its
 * actual block. The receipt is a short, wrapped HUD note, never chat. */
@Mod.EventBusSubscriber(modid="crownatlas",value=Dist.CLIENT)
public final class WhiteSailClient {
    private WhiteSailClient(){}
    private static Marker goal;
    private static Component message;
    private static int ticks,delay;
    private static boolean shown;
    static BlockPos destination(){return goal==null?null:goal.destination();}
    static Component objective(){return goal==null?null:line("goal",goal.kind());}
    static Component line(String key,QuayRelay.Kind kind){
        return TravellerClient.text("relay."+key+(kind==QuayRelay.Kind.LETTER?"Letter":"Herbs"));
    }
    @SubscribeEvent public static void session(ClientPlayerNetworkEvent event){
        goal=null;message=null;ticks=delay=0;shown=false;
    }
    static void accept(WhiteSailWire.Update state){
        var p=Minecraft.getInstance().player;
        if(p==null||!p.getUUID().equals(state.player()))return;
        goal=p.level().dimension()==Level.OVERWORLD?state.marker():null;
        if(state.result()==null){
            ticks=delay=0;message=null;shown=false;
            return;
        }
        message=switch(state.result()){
            case ACCEPTED -> goal==null?null:line("carrying",goal.kind());
            case PAID -> Component.translatable("journey.crownatlas.relay.paid",QuayRelay.PAYMENT);
            case RETURNED -> TravellerClient.text("relay.returned");
            case TAKEN -> TravellerClient.text("relay.taken");
            case UNAVAILABLE -> TravellerClient.text("relay.unavailable");
        };
        ticks=state.result()==Result.ACCEPTED?150:65;
        if(state.result()==Result.ACCEPTED)shown=false;
    }
    private static boolean aiming(){
        if(goal==null)return false;
        var mc=Minecraft.getInstance();
        return mc.screen==null&&mc.player!=null&&mc.level!=null&&mc.level.dimension()==Level.OVERWORLD
                &&mc.player.isAlive()&&!mc.player.isSpectator()&&mc.hitResult instanceof BlockHitResult hit
                &&hit.getType()==HitResult.Type.BLOCK&&goal.destination().equals(hit.getBlockPos())
                &&mc.level.getBlockState(hit.getBlockPos()).is(Blocks.STRIPPED_DARK_OAK_LOG);
    }
    @SubscribeEvent public static void use(InputEvent.InteractionKeyMappingTriggered e){
        if(!e.isUseItem()||e.getHand()!=InteractionHand.MAIN_HAND||!aiming())return;
        e.setSwingHand(false);
        e.setCanceled(true);
        if(delay==0){delay=20;WhiteSailWire.deliver(goal.serial());}
    }
    @SubscribeEvent public static void tick(TickEvent.ClientTickEvent e){
        if(e.phase!=TickEvent.Phase.END)return;
        if(delay>0)delay--;
        if(ticks>0&&Minecraft.getInstance().screen==null)ticks--;
        if(!shown&&aiming()){
            message=line("drop",goal.kind());
            shown=true;ticks=75;
        }
    }
    @SubscribeEvent public static void render(RenderGuiEvent.Post e){
        if(ticks<=0||message==null)return;
        var mc=Minecraft.getInstance();
        if(mc.player==null||mc.options.hideGui||mc.screen!=null)return;
        var g=e.getGuiGraphics();
        int maxWidth=Math.min(300,g.guiWidth()-24);
        var lines=mc.font.split(message,maxWidth);
        int x=g.guiWidth()/2,y=g.guiHeight()-68-lines.size()*11;
        int width=0;
        for(var line:lines)width=Math.max(width,mc.font.width(line));
        g.fill(x-width/2-6,y-5,x+width/2+6,y+lines.size()*11+2,0xd4191715);
        for(var line:lines){
            g.drawString(mc.font,line,x-mc.font.width(line)/2,y,0xfff2d69b,false);
            y+=11;
        }
    }
}
