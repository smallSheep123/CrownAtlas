package cn.crownatlas;

import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.ItemTooltipEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** A held use key normally repeats every few ticks. Limit it to a single
 * physical press at the four marked controls. The server still checks reach,
 * side, geometry and both receipts before any operation. */
@Mod.EventBusSubscriber(modid = "crownatlas", value = Dist.CLIENT)
public final class ReedControlClient {
    private static boolean held;

    private ReedControlClient() {}

    @SubscribeEvent
    public static void input(InputEvent.InteractionKeyMappingTriggered event) {
        if (!event.isUseItem() || event.getHand() != InteractionHand.MAIN_HAND) return;
        var mc = Minecraft.getInstance();
        if (mc.level == null || mc.level.dimension() != Level.OVERWORLD
                || !(mc.hitResult instanceof BlockHitResult hit) || hit.getType() != HitResult.Type.BLOCK
                || ReedChamber.action(hit.getBlockPos()) == null
                || !mc.level.getBlockState(ReedVault.SIGNATURE).is(Blocks.CRYING_OBSIDIAN)) return;
        if (held) {
            event.setSwingHand(false);
            event.setCanceled(true);
        }
        held = mc.options.keyUse.isDown();
    }

    @SubscribeEvent
    public static void release(TickEvent.ClientTickEvent event) {
        if (held && event.phase == TickEvent.Phase.START && !Minecraft.getInstance().options.keyUse.isDown())
            held = false;
    }

    @SubscribeEvent
    public static void disconnect(ClientPlayerNetworkEvent.LoggingOut event) { held = false; }

    @SubscribeEvent
    public static void tooltip(ItemTooltipEvent event) {
        if (ReedSword.applies(event.getItemStack()))
            event.getToolTip().add(Component.translatable("journey.crownatlas.reed.balance"));
    }
}
