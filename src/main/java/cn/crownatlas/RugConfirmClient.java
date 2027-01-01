package cn.crownatlas;

import net.minecraft.client.Minecraft;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import static org.lwjgl.glfw.GLFW.GLFW_RELEASE;

/** Sneaking during a held price enquiry must not turn a vanilla repeat into a purchase. */
@Mod.EventBusSubscriber(modid = "crownatlas", value = Dist.CLIENT)
public final class RugConfirmClient {
    private static boolean held;

    private RugConfirmClient() {}

    @SubscribeEvent
    public static void input(InputEvent.InteractionKeyMappingTriggered event) {
        if (!event.isUseItem() || event.getHand() != InteractionHand.MAIN_HAND) return;
        var mc = Minecraft.getInstance();
        // Remember the press even if the player was initially looking past the stall.
        boolean repeat = held;
        held = mc.options.keyUse.isDown();
        if (!repeat || !held || mc.level == null || mc.level.dimension() != Level.OVERWORLD
                || mc.player == null || !mc.player.getMainHandItem().isEmpty()
                || mc.gameMode == null || mc.gameMode.getPlayerMode() != GameType.SURVIVAL
                || !(mc.hitResult instanceof BlockHitResult hit) || hit.getType() != HitResult.Type.BLOCK
                || !RugStall.SAMPLE.equals(hit.getBlockPos())) return;

        var server = mc.getSingleplayerServer();
        var sample = RugStall.SAMPLE;
        var awning = sample.south().above(3);
        if (server == null || server.isPublished() || !mc.level.getBlockState(sample).is(Blocks.WHITE_CARPET)
                || !mc.level.getBlockState(sample.below()).is(Blocks.STRIPPED_OAK_LOG)
                || !mc.level.getBlockState(awning).is(Blocks.RED_WOOL)
                || !mc.level.getBlockState(awning.east()).is(Blocks.WHITE_WOOL)) return;
        event.setSwingHand(false);
        event.setCanceled(true);
    }

    // A release and a fresh press can land between two client ticks.
    @SubscribeEvent
    public static void mouse(InputEvent.MouseButton.Post event) {
        if (held && event.getAction() == GLFW_RELEASE
                && Minecraft.getInstance().options.keyUse.matchesMouse(event.getButton())) held = false;
    }

    @SubscribeEvent
    public static void key(InputEvent.Key event) {
        if (held && event.getAction() == GLFW_RELEASE
                && Minecraft.getInstance().options.keyUse.matches(event.getKey(), event.getScanCode())) held = false;
    }

    @SubscribeEvent
    public static void tick(TickEvent.ClientTickEvent event) {
        if (held && event.phase == TickEvent.Phase.START && !Minecraft.getInstance().options.keyUse.isDown())
            held = false;
    }

    @SubscribeEvent
    public static void disconnect(ClientPlayerNetworkEvent.LoggingOut event) { held = false; }
}
