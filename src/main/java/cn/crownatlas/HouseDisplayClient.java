package cn.crownatlas;

import com.mojang.blaze3d.vertex.BufferBuilder;
import java.lang.ref.WeakReference;
import java.util.Objects;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.ContainerScreen;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.item.AxeItem;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.SwordItem;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.client.event.ScreenEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerContainerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;

import static cn.crownatlas.HouseSite.CHEST;

/** Private integrated server only. The original chest owns the sole stack.
 * The render thread sees only detached slot data from this visit. */
@Mod.EventBusSubscriber(modid = "crownatlas", value = Dist.CLIENT)
public final class HouseDisplayClient {
    private HouseDisplayClient() {}

    static final Vec3 MOUNT = Vec3.atBottomCenterOf(CHEST).add(0, 1.8, -.34);
    private static final AABB VIEW = AABB.ofSize(MOUNT, 1.3, 1.3, .3);

    record Frame(WeakReference<?> world, UUID owner, int actor, int menu, CompoundTag slot,
                 WeakReference<?> source) {
        boolean sameChest(Object chest) {
            return chest != null && source.get() == chest;
        }

        boolean matches(Object server, UUID player, int entity, int window) {
            return server != null && world.get() == server && owner.equals(player)
                    && actor == entity && menu == window && source.get() != null;
        }
    }

    private static volatile Frame current;
    private static Frame drawn;
    private static ItemStack model;

    static boolean inside(Vec3 point) {
        var lo = HouseSite.plan().min();
        var hi = HouseSite.plan().max();
        return point.x >= lo.x() + 1 && point.x < hi.x() && point.z >= lo.z() + 1 && point.z < hi.z()
                && point.y >= lo.y() + 1 && point.y < hi.y();
    }

    private static boolean reserved(CompoundTag contents) {
        return contents.contains("LootTable") || contents.contains("Lock");
    }

    // Reading getItem on an unopened legacy loot chest would generate loot.
    // saveWithoutMetadata is read-only. Retain neither the chest nor other slots.
    static CompoundTag first(CompoundTag contents) {
        if (reserved(contents)) return null;
        CompoundTag slot = null;
        int used = 0;
        for (var entry : contents.getList("Items", Tag.TAG_COMPOUND)) {
            var tag = (CompoundTag) entry;
            // Missing or wrongly typed indices can also decode as slot zero.
            if (!tag.contains("Slot", Tag.TAG_BYTE)) return null;
            int index = tag.getByte("Slot");
            if (index < 0 || index >= 27 || (used & (1 << index)) != 0) return null;
            used |= 1 << index;
            if (index != 0) continue;
            if (!tag.contains("Count", Tag.TAG_BYTE) || tag.getByte("Count") != 1
                    || tag.contains("tag") && !tag.contains("tag", Tag.TAG_COMPOUND)
                    || tag.contains("ForgeCaps") && !tag.contains("ForgeCaps", Tag.TAG_COMPOUND)) return null;
            var id = tag.getString("id");
            var key = ResourceLocation.tryParse(id);
            if (key == null || key.getPath().isEmpty() || !id.equals(key.toString())) return null;
            slot = tag;
        }
        return slot == null ? null : slot.copy();
    }

    static boolean weapon(Class<?> type) {
        return SwordItem.class.isAssignableFrom(type) || AxeItem.class.isAssignableFrom(type)
                || BowItem.class.isAssignableFrom(type);
    }

    private static boolean clear(Player player, Vec3 eye) {
        return player.level().clip(new ClipContext(eye, MOUNT, ClipContext.Block.OUTLINE,
                ClipContext.Fluid.NONE, player)).getType() == HitResult.Type.MISS;
    }

    @SubscribeEvent public static void sample(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer player)) return;
        current = sample(player, current);
    }

    private static Frame sample(ServerPlayer player, Frame last) {
        var level = player.serverLevel();
        if (!inside(player.position()) || !HouseSite.active(level) || !BerthPassage.privateTrip(player)
                || player.isRemoved() || player.hasDisconnected() || !HouseStorage.canOpen(player, CHEST)
                || !level.getBlockState(CHEST.above(2)).isAir()
                || !level.getBlockState(CHEST.north().above()).is(Blocks.STRIPPED_SPRUCE_LOG)
                || !clear(player, player.getEyePosition())
                || !(level.getBlockEntity(CHEST) instanceof ChestBlockEntity chest)
                || chest.isRemoved() || chest.getLevel() != level) return null;
        int menu = 0;
        if (player.containerMenu != player.inventoryMenu) {
            if (!(player.containerMenu instanceof ChestMenu open) || open.getContainer() != chest
                    || open.containerId <= 0) return null;
            menu = open.containerId;
        }
        boolean same = last != null && last.sameChest(chest)
                && last.matches(level.getServer(), player.getUUID(), player.getId(), menu);
        // Refresh on entry and immediately on closing the private chest. No slot
        // data while its menu is open. Poll once a second for other changes.
        if (same && (menu != 0 || player.tickCount % 20 != 0)) return last;
        var contents = chest.saveWithoutMetadata();
        if (menu != 0 && reserved(contents)) return null;
        CompoundTag slot = menu == 0 ? first(contents) : null;
        // Never publish the contents of a satchel, book or other private item
        // to the renderer or reconstruct its Forge capabilities just to test
        // its type. first() has already checked the canonical registry name.
        if (slot != null) {
            var item = ForgeRegistries.ITEMS.getValue(ResourceLocation.tryParse(slot.getString("id")));
            if (item == null || !weapon(item.getClass())) slot = null;
        }
        if (same && Objects.equals(slot, last.slot)) return last;
        return new Frame(new WeakReference<>(level.getServer()), player.getUUID(), player.getId(), menu, slot,
                new WeakReference<>(chest));
    }

    // An open, click and close can all arrive between consecutive player ticks.
    @SubscribeEvent public static void closed(PlayerContainerEvent.Close event) {
        if (event.getEntity() instanceof ServerPlayer && event.getContainer() instanceof ChestMenu menu
                && menu.getContainer() instanceof ChestBlockEntity chest && CHEST.equals(chest.getBlockPos()))
            current = null;
    }

    @SubscribeEvent public static void leave(ClientPlayerNetworkEvent.LoggingOut event) {
        current = drawn = null;
        model = null;
    }

    private static boolean local(Minecraft mc, Frame frame) {
        var server = mc.getSingleplayerServer();
        var p = mc.player;
        return frame != null && p != null && mc.level != null && mc.level == p.level()
                && mc.level.dimension() == Level.OVERWORLD && mc.isLocalServer() && server != null
                && !server.isPublished() && p.isAlive() && !p.isSpectator() && !p.isRemoved()
                && frame.matches(server, p.getUUID(), p.getId(), p.containerMenu.containerId)
                && (frame.menu == 0 ? p.containerMenu == p.inventoryMenu : p.containerMenu instanceof ChestMenu)
                && inside(p.position()) && mc.getCameraEntity() == p;
    }

    @SubscribeEvent public static void hint(ScreenEvent.Render.Post event) {
        var mc = Minecraft.getInstance();
        var frame = current;
        if (!(event.getScreen() instanceof ContainerScreen screen) || screen != mc.screen || !local(mc, frame)
                || frame.menu == 0 || screen.getMenu() != mc.player.containerMenu) return;
        var text = HouseOffer.msg("display");
        int x = screen.width / 2, y = Math.max(3, screen.getGuiTop() - 14), w = mc.font.width(text) / 2 + 4;
        var g = event.getGuiGraphics();
        g.fill(x - w, y - 2, x + w, y + mc.font.lineHeight + 2, 0xb0000000);
        g.drawCenteredString(mc.font, text, x, y, 0xfff5dbac);
    }

    private static boolean visible(Minecraft mc, Frame frame, Vec3 eye) {
        if (mc.screen != null || !local(mc, frame) || frame.menu != 0 || !inside(eye)) return false;
        var at = BlockPos.containing(eye);
        int x = at.getX(), z = at.getZ(), cx = CHEST.getX(), cz = CHEST.getZ();
        if (WetRoadClient.loaded(mc.level, cx, cz) == null
                || (x >> 4) != (cx >> 4) && WetRoadClient.loaded(mc.level, x, cz) == null
                || (z >> 4) != (cz >> 4) && WetRoadClient.loaded(mc.level, cx, z) == null
                || WetRoadClient.loaded(mc.level, x, z) == null) return false;
        var state = mc.level.getBlockState(CHEST);
        return state.is(Blocks.CHEST) && state.getValue(ChestBlock.TYPE) == ChestType.SINGLE
                && mc.level.getBlockState(CHEST.below()).is(Blocks.SPRUCE_PLANKS)
                && mc.level.getBlockState(CHEST.above()).isAir()
                && mc.level.getBlockState(CHEST.above(2)).isAir()
                && mc.level.getBlockState(CHEST.north().above()).is(Blocks.STRIPPED_SPRUCE_LOG)
                && clear(mc.player, eye);
    }

    private static final class Buffers {
        static final MultiBufferSource.BufferSource ITEMS = MultiBufferSource.immediate(new BufferBuilder(4096));
    }

    @SubscribeEvent public static void draw(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_BLOCK_ENTITIES) return;
        var mc = Minecraft.getInstance();
        var frame = current;
        var eye = event.getCamera().getPosition();
        if (frame == null || !event.getFrustum().isVisible(VIEW) || !visible(mc, frame, eye)) {
            drawn = null;
            model = null;
            return;
        }
        if (frame != drawn) {
            var icon = frame.slot == null ? ItemStack.EMPTY : ItemStack.of(frame.slot.copy());
            model = !icon.isEmpty() && weapon(icon.getItem().getClass()) ? icon : ItemStack.EMPTY;
        }
        if (!model.isEmpty()) {
            var pose = event.getPoseStack();
            pose.pushPose();
            try {
                pose.translate(MOUNT.x - eye.x, MOUNT.y - eye.y, MOUNT.z - eye.z);
                pose.scale(1.15f, 1.15f, 1.15f);
                int light = LevelRenderer.getLightColor(mc.level, CHEST.above());
                mc.getItemRenderer().renderStatic(model, ItemDisplayContext.FIXED, light, OverlayTexture.NO_OVERLAY,
                        pose, Buffers.ITEMS, mc.level, 0);
            } finally {
                pose.popPose();
                Buffers.ITEMS.endBatch();
            }
        }
        drawn = frame;
    }

    // A hidden or stale frame is not evidence that the weapon was taken back.
    static boolean showing(Minecraft mc, ItemStack expected) {
        var frame = current;
        return frame != null && frame == drawn && visible(mc, frame, mc.gameRenderer.getMainCamera().getPosition())
                && ItemStack.matches(model, expected);
    }
}
