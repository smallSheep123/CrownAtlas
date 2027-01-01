package cn.crownatlas;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.PlayerModelPart;
import net.minecraft.world.item.Items;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Both skin widths share the body pivot. No injected first-person arms,
 * player inventory writes, or change to the player's cape/elytra renderer. */
@Mod.EventBusSubscriber(modid="crownatlas",value=Dist.CLIENT,bus=Mod.EventBusSubscriber.Bus.MOD)
public final class FreightRenderer extends RenderLayer<AbstractClientPlayer,PlayerModel<AbstractClientPlayer>> {
    private FreightRenderer(PlayerRenderer parent){super(parent);}
    @SubscribeEvent public static void register(EntityRenderersEvent.AddLayers event){
        for(String skin:event.getSkins()){
            if(event.getPlayerSkin(skin) instanceof PlayerRenderer renderer)
                renderer.addLayer(new FreightRenderer(renderer));
        }
    }

    static void deck(PoseStack stack,VertexConsumer out,int light,int code,boolean far){
        for(int i=0;i<2;i++){
            var batch=FreightMesh.lot(code,i,far);
            if(batch==null)continue;
            stack.pushPose();
            stack.translate(ShipFrame.parcelX(i),0,ShipFrame.parcelZ(i));
            WindshipRenderer.draw(out,stack,light,batch);
            stack.popPose();
        }
    }
    @Override public void render(PoseStack stack,MultiBufferSource buffers,int light,AbstractClientPlayer player,
            float stride,float speed,float partial,float age,float yaw,float pitch){
        if(player.isSpectator()||player.isInvisible()||!player.isAlive()||!getParentModel().body.visible)return;
        int code=FreightClient.carried(player);
        var provisions=FreightClient.provisions(player);
        var parcel=FreightClient.shape(player);
        if(code==0&&provisions==null&&parcel==null)return;
        double dist=Minecraft.getInstance().getEntityRenderDispatcher().distanceToSqr(player);
        if(dist>=48*48)return;
        var chest=player.getItemBySlot(EquipmentSlot.CHEST);
        boolean breast=chest.is(Items.ELYTRA)||(player.isCapeLoaded()&&player.isModelPartShown(PlayerModelPart.CAPE)
                &&player.getCloakTextureLocation()!=null);
        // The cape swings independently of the torso. Keep its full swept
        // volume clear by moving small satchels to the front of the harness.
        boolean pair=Freight.kind(code,1)!=null||(provisions!=null||parcel!=null)&&code!=0;
        boolean far=dist>=17*17;
        float scale=breast?(pair?.38f:.55f):(pair?.61f:.69f);
        float skin=chest.isEmpty()?.149f:.199f;
        var out=buffers.getBuffer(WindshipRenderer.SHEET);
        stack.pushPose();
        getParentModel().body.translateAndRotate(stack);
        stack.translate(0,0,breast?-skin:skin);
        stack.mulPose((breast?Axis.XP:Axis.ZP).rotationDegrees(180));
        if(!far)WindshipRenderer.draw(out,stack,light,FreightMesh.HARNESS);
        for(int i=0;i<2;i++){
            boolean local=i==(code==0?0:1);
            var batch=local&&parcel!=null?FreightMesh.parcel(parcel,far):
                    local&&provisions!=null?FreightMesh.meal(provisions,far):FreightMesh.lot(code,i,far);
            if(batch==null)continue;
            stack.pushPose();
            double x=breast&&pair?(i==0?-.123:.123):0;
            double y=breast?-.545:pair?-.707+i*.327:-.575;
            stack.translate(x,y,.24*scale+.018);
            stack.scale(scale,scale,scale);
            WindshipRenderer.draw(out,stack,light,batch);
            stack.popPose();
        }
        stack.popPose();
    }
}
