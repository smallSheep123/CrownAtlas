package cn.crownatlas;

import net.minecraft.client.renderer.BiomeColors;
import net.minecraft.world.level.GrassColor;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterColorHandlersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** The sloping bank shares the biome tint of the adjoining grass block. */
@Mod.EventBusSubscriber(modid="crownatlas",bus=Mod.EventBusSubscriber.Bus.MOD,value=Dist.CLIENT)
public final class TurfTint {
    @SubscribeEvent public static void register(RegisterColorHandlersEvent.Block e){
        e.register((s,level,pos,i)->level==null||pos==null?GrassColor.getDefaultColor():
                BiomeColors.getAverageGrassColor(level,pos),SlopingStreet.turf());
    }
}
