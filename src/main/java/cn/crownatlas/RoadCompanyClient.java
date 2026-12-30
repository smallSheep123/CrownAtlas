package cn.crownatlas;

import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.renderer.entity.ChestedHorseRenderer;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid="crownatlas",value=Dist.CLIENT,bus=Mod.EventBusSubscriber.Bus.MOD)
public final class RoadCompanyClient {
    private RoadCompanyClient(){}
    private static final ResourceLocation MULE=ResourceLocation.fromNamespaceAndPath("minecraft","textures/entity/horse/mule.png");

    @SubscribeEvent public static void register(EntityRenderersEvent.RegisterRenderers e){
        e.registerEntityRenderer(RoadCompany.FIGHTER.get(),RoadFighterRenderer::new);
        e.registerEntityRenderer(RoadCompany.MULE.get(),context->new ChestedHorseRenderer<RoadMule>(context,.92f,ModelLayers.MULE){
            @Override public ResourceLocation getTextureLocation(RoadMule mule){return MULE;}
        });
    }
}
