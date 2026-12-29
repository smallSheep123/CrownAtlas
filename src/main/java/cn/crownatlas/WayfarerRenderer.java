package cn.crownatlas;

import com.mojang.blaze3d.vertex.PoseStack;
import java.util.Locale;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.HumanoidMobRenderer;
import net.minecraft.client.renderer.entity.layers.HumanoidArmorLayer;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid="crownatlas",bus=Mod.EventBusSubscriber.Bus.MOD,value=Dist.CLIENT)
public final class WayfarerRenderer extends HumanoidMobRenderer<Wayfarer,WayfarerModel> {
    private static final ModelLayerLocation LAYER=new ModelLayerLocation(ResourceLocation.fromNamespaceAndPath("crownatlas","wayfarer"),"main");
    private static final ResourceLocation[][] SKINS=new ResourceLocation[Wayfarer.Role.values().length][];
    static {
        for(var r:Wayfarer.Role.values()){
            int count=switch(r){
                case FOREMAN,COURIER -> 5;
                case HERB -> 6;
                case NETTER -> 7;
                case PORTER -> 8;
                case TRAVELLER -> 3;
                default -> 2;
            };
            var row=SKINS[r.ordinal()]=new ResourceLocation[count];
            String name=r.name().toLowerCase(Locale.ROOT);
            for(int i=0;i<count;i++)
                row[i]=ResourceLocation.fromNamespaceAndPath("crownatlas","textures/entity/wayfarer/"+name+i+".png");
        }
    }
    @SubscribeEvent public static void bake(EntityRenderersEvent.RegisterLayerDefinitions e){
        e.registerLayerDefinition(LAYER,WayfarerModel::definition);
    }
    public WayfarerRenderer(EntityRendererProvider.Context context){
        super(context,new WayfarerModel(context.bakeLayer(LAYER)),.38f);
        addLayer(new HumanoidArmorLayer<>(this,
                new HumanoidModel<>(context.bakeLayer(ModelLayers.PLAYER_INNER_ARMOR)),
                new HumanoidModel<>(context.bakeLayer(ModelLayers.PLAYER_OUTER_ARMOR)),context.getModelManager()));
        addLayer(new RoadLanternLayer(this,context.getBlockRenderDispatcher()));
    }
    @Override protected int getBlockLightLevel(Wayfarer actor,BlockPos at){
        int light=super.getBlockLightLevel(actor,at);
        return RoadLanternLayer.carried(actor)?Math.max(8,light):light;
    }
    @Override public ResourceLocation getTextureLocation(Wayfarer npc){
        var row=SKINS[npc.role().ordinal()];
        return row[row.length==2?npc.identity().hashCode()&1:npc.variant()];
    }
    @Override protected void scale(Wayfarer npc,PoseStack pose,float partialTick){
        float height=switch(npc.role()){
            case NETTER -> .899f;
            case PORTER,WATCH -> .964f;
            case MATE -> .95f;
            default -> .931f;
        };
        float width=npc.role()==Wayfarer.Role.PORTER?1.025f:height;
        pose.scale(width,height,width);
    }
}
