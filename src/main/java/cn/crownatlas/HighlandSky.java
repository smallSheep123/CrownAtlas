package cn.crownatlas;

import net.minecraft.client.renderer.DimensionSpecialEffects;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterDimensionSpecialEffectsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

// Keep the cloud deck clear of high ridges. RoadWeather handles the air below.
@Mod.EventBusSubscriber(modid="crownatlas",value=Dist.CLIENT,bus=Mod.EventBusSubscriber.Bus.MOD)
public final class HighlandSky {
    static final ResourceLocation KEY=ResourceLocation.tryParse("crownatlas:sky");
    @SubscribeEvent public static void register(RegisterDimensionSpecialEffectsEvent event){
        event.register(KEY,
                new DimensionSpecialEffects.OverworldEffects(){
                    @Override public float getCloudHeight(){return 464f;}
                });
    }
}
