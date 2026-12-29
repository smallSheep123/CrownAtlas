package cn.crownatlas;

import net.minecraft.client.renderer.DimensionSpecialEffects;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterDimensionSpecialEffectsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

// Keep vanilla weather and terrain fog. Only the cloud deck moves so that
// the gatehouses and the high road don't end up inside a sheet of cloud.
@Mod.EventBusSubscriber(modid="crownatlas",value=Dist.CLIENT,bus=Mod.EventBusSubscriber.Bus.MOD)
public final class HighlandSky {
    @SubscribeEvent public static void register(RegisterDimensionSpecialEffectsEvent event){
        event.register(ResourceLocation.tryParse("crownatlas:sky"),
                new DimensionSpecialEffects.OverworldEffects(){
                    @Override public float getCloudHeight(){return 464f;}
                });
    }
}
