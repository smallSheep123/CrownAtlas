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
    private static final ResourceLocation SALTER=ResourceLocation.fromNamespaceAndPath(
            "crownatlas","textures/entity/wayfarer/salter.png");
    private static final ResourceLocation FACTOR=ResourceLocation.fromNamespaceAndPath(
            "crownatlas","textures/entity/wayfarer/factor.png");
    private static final ResourceLocation SAILMAKER=ResourceLocation.fromNamespaceAndPath(
            "crownatlas","textures/entity/wayfarer/sailmaker.png");
    private static final ResourceLocation CHANDLER=ResourceLocation.fromNamespaceAndPath(
            "crownatlas","textures/entity/wayfarer/chandler.png");
    private static final ResourceLocation POST=ResourceLocation.fromNamespaceAndPath(
            "crownatlas","textures/entity/wayfarer/northpost.png");
    private static final ResourceLocation PACK=ResourceLocation.fromNamespaceAndPath(
            "crownatlas","textures/entity/wayfarer/northpack.png");
    private static final ResourceLocation[] COUNTER=new ResourceLocation[CounterFolk.ALL.size()];
    private static final ResourceLocation[] ROUND=new ResourceLocation[5];
    private static final ResourceLocation[] SOUTH=new ResourceLocation[FootTraffic.Purpose.values().length];
    private static final ResourceLocation[] RIDGE=new ResourceLocation[MarketLife.Job.values().length];
    static {
        for(var member:CounterFolk.ALL)
            COUNTER[member.number()-1]=ResourceLocation.fromNamespaceAndPath("crownatlas",
                    "textures/entity/wayfarer/stall"+member.number()+".png");
        for(int p=4;p<=8;p++)ROUND[p-4]=ResourceLocation.fromNamespaceAndPath(
                "crownatlas","textures/entity/wayfarer/pierlamp"+p+".png");
        for(int n=0;n<SOUTH.length;n++)SOUTH[n]=ResourceLocation.fromNamespaceAndPath(
                "crownatlas","textures/entity/wayfarer/southwalk"+n+".png");
        for(int n=0;n<RIDGE.length;n++)RIDGE[n]=ResourceLocation.fromNamespaceAndPath(
                "crownatlas","textures/entity/wayfarer/redwork"+n+".png");
    }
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
        for(int i=0;i<layers.size();i++){
            if(layers.get(i).getClass()==net.minecraft.client.renderer.entity.layers.ItemInHandLayer.class){
                layers.set(i,new NorthStaff(this,context.getItemInHandRenderer()));
                break;
            }
        }
        addLayer(new RoadLanternLayer(this,context.getBlockRenderDispatcher()));
        addLayer(new ShoreParcelLayer(this));
        addLayer(new BlacktideLayer(this));
    }
    @Override protected boolean shouldShowName(Wayfarer actor){
        // Keep the raised blade and the last part of the climb legible.
        return !actor.identity().startsWith("deck/raid/")&&super.shouldShowName(actor);
    }
    @Override protected int getBlockLightLevel(Wayfarer actor,BlockPos at){
        int light=super.getBlockLightLevel(actor,at);
        return RoadLanternLayer.carried(actor)?Math.max(8,light):light;
    }
    @Override public ResourceLocation getTextureLocation(Wayfarer npc){
        // The grain trader uses the greying courier's face with a wool
        // bonnet, cloak and bedroll. His HAND role never borrows a deck kit.
        if(BridgeParty.is(npc.identity()))return SKINS[Wayfarer.Role.COURIER.ordinal()][2];
        // Both keep their traveller role. These two sheets share its UVs.
        if(Companion.ID.equals(npc.identity()))return SKINS[Wayfarer.Role.COURIER.ordinal()][1];
        if(GreyHunter.ID.equals(npc.identity()))return SKINS[Wayfarer.Role.TRAVELLER.ordinal()][1];
        int lamp=PierWatch.port(npc.identity());
        if(lamp!=0)return ROUND[lamp-4];
        if(NorthWay.POST.equals(npc.identity()))return POST;
        if(NorthWay.PACK.equals(npc.identity()))return PACK;
        var seller=CounterFolk.member(npc.identity());
        if(seller!=null)return COUNTER[seller.number()-1];
        if(GuestRoute.SAILMAKER.knows(npc.identity()))return SAILMAKER;
        if(GuestRoute.CHANDLER.knows(npc.identity()))return CHANDLER;
        if(SaltStreet.SALTER.equals(npc.identity()))return SALTER;
        if(SaltStreet.FACTOR.equals(npc.identity()))return FACTOR;
        var guild=MarketLife.job(npc.identity());
        if(guild!=null)return RIDGE[guild.ordinal()];
        var passer=FootTraffic.job(npc.identity());
        if(passer!=null)return SOUTH[passer.ordinal()];
        var row=SKINS[npc.role().ordinal()];
        return row[row.length==2?npc.identity().hashCode()&1:npc.variant()];
    }
    @Override protected void scale(Wayfarer npc,PoseStack pose,float partialTick){
        if(BridgeParty.is(npc.identity())){
            pose.scale(.98f,.969f,.955f);
            return;
        }
        var seller=CounterFolk.member(npc.identity());
        if(seller!=null){
            float width=switch(seller.craft()){
                case FORGE,COLD -> 1.008f;
                case CLERK,FINE -> .89f;
                default -> .934f;
            };
            int key=seller.number();
            float broad=width+(key%5-2)*.019f;
            pose.scale(broad,CounterTools.height(key),.95f+(key%4)*.02f);
            return;
        }
        int lamp=PierWatch.port(npc.identity());
        if(lamp!=0){
            switch(lamp){
                case 4 -> pose.scale(1.026f,.932f,.982f);
                case 5 -> pose.scale(.883f,.966f,.921f);
                case 6 -> pose.scale(1.041f,.974f,1.008f);
                case 7 -> pose.scale(.893f,.901f,.918f);
                case 8 -> pose.scale(.953f,.978f,.958f);
            }
            return;
        }
        if(SaltStreet.SALTER.equals(npc.identity())){
            pose.scale(1.039f,.939f,.984f);
            return;
        }
        if(SaltStreet.FACTOR.equals(npc.identity())){
            pose.scale(.875f,.965f,.921f);
            return;
        }
        if(GuestRoute.SAILMAKER.knows(npc.identity())){
            pose.scale(GuestRoute.NORTH_WIDTH,.955f,.984f);
            return;
        }
        if(GuestRoute.CHANDLER.knows(npc.identity())){
            pose.scale(.909f,.924f,.92f);
            return;
        }
        var guild=MarketLife.job(npc.identity());
        if(guild!=null){
            switch(guild){
                case PORTER -> pose.scale(1.013f,.94f,.963f);
                case SMITH -> pose.scale(1.052f,.968f,1.012f);
                case FLETCHER -> pose.scale(.881f,.912f,.901f);
                case WATCH -> pose.scale(.983f,.987f,.974f);
                case TAILOR -> pose.scale(.921f,.893f,.947f);
                case SCRIBE -> pose.scale(.897f,.921f,.916f);
            }
            return;
        }
        var passer=FootTraffic.job(npc.identity());
        if(passer!=null){
            switch(passer){
                case RUNNER -> pose.scale(.884f,.969f,.898f);
                case FLOWERS -> pose.scale(.907f,.897f,.91f);
                case PEDDLER -> pose.scale(1.03f,.943f,1.014f);
                case WEAVER -> pose.scale(.889f,.976f,.91f);
                case WATER -> pose.scale(1.045f,.96f,.986f);
            }
            return;
        }
        float height=switch(npc.role()){
            case NETTER -> .899f;
            case PORTER,WATCH -> .964f;
            case MATE -> .95f;
            default -> .931f;
        };
        float width=npc.role()==Wayfarer.Role.PORTER?1.025f:height;
        pose.scale(width,height,width);
        if(BlacktideLayer.rower(npc)!=0)pose.translate(0,BlacktideLayer.SEATED,0);
    }
}
