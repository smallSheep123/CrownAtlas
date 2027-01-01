package cn.crownatlas;

import java.util.LinkedHashMap;
import java.util.Map;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundBlockUpdatePacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeverBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.EventPriority;

import static cn.crownatlas.ReedVault.*;
import cn.crownatlas.ReedChamberData.Outcome;
import cn.crownatlas.ReedSluice.Action;
import cn.crownatlas.ReedSluice.Snapshot;

/** Server-side controls of the original, sealed Reed Bay room. All moving
 * parts are in the same loaded chunk. No player position is ever set. */
final class ReedChamber {
    private ReedChamber() {}
    private static final String TEXT = "journey.crownatlas.reed.";
    private static final int FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;

    static void register() {
        MinecraftForge.EVENT_BUS.addListener(EventPriority.HIGH, ReedChamber::use);
        ReedVaultProtection.register();
        ReedSword.register();
        ReedWatch.register();
    }

    static boolean generated(ServerLevel level) {
        return level.dimension() == Level.OVERWORLD
                && level.getChunkSource().getGenerator() instanceof MapGenerator
                && level.getChunkSource().hasChunk(SIGNATURE.getX() >> 4, SIGNATURE.getZ() >> 4)
                && level.getBlockState(SIGNATURE).is(Blocks.CRYING_OBSIDIAN);
    }

    static Action action(BlockPos pos) {
        if (WEST.equals(pos)) return Action.INLET;
        if (EAST.equals(pos)) return Action.OUTLET;
        if (RETURN.equals(pos)) return Action.DOOR;
        if (RELIC.equals(pos)) return Action.CLAIM;
        return null;
    }

    // Centre of the player's feet, in blocks. The thin wall at x=745
    // separates the return corridor from the public side of the latch.
    static boolean inside(Action a, Vec3 feet) {
        if (feet == null || !(feet.y >= 59 && feet.y < 64)) return false;
        return switch (a) {
            case DOOR -> feet.x >= 746 && feet.x < 750 && feet.z >= 116 && feet.z < 124;
            case CLAIM -> feet.x >= 737 && feet.x < 750 && feet.z >= 125 && feet.z < 130;
            case INLET, OUTLET -> feet.x >= 737 && feet.x < 745 && feet.z >= 116 && feet.z < 124;
        };
    }

    private static boolean reachable(ServerPlayer player, BlockPos pos) {
        var level = player.serverLevel();
        var shape = level.getBlockState(pos).getShape(level, pos);
        if (shape.isEmpty()) return false;
        var point = Vec3.atLowerCornerOf(pos).add(shape.bounds().getCenter());
        var eye = player.getEyePosition();
        if (eye.distanceToSqr(point) > 25) return false;
        var hit = level.clip(new ClipContext(eye, point, ClipContext.Block.OUTLINE,
                ClipContext.Fluid.NONE, player));
        return hit.getType() == HitResult.Type.BLOCK && pos.equals(hit.getBlockPos());
    }

    private static void use(PlayerInteractEvent.RightClickBlock event) {
        var pos = event.getPos();
        var action = action(pos);
        if (action == null || !(event.getEntity() instanceof ServerPlayer player)
                || event.getLevel() != player.serverLevel() || !generated(player.serverLevel())) return;
        var level = player.serverLevel();
        // Consume both hands. A rejected action must not fall through to a
        // vanilla lever toggle, a compass binding or a second hand packet.
        event.setCanceled(true);
        event.setCancellationResult(InteractionResult.SUCCESS);
        try {
            if (event.getHand() != InteractionHand.MAIN_HAND || !player.isAlive()
                    || player.gameMode.getGameModeForPlayer() != GameType.SURVIVAL
                    || player.isPassenger() || !level.isPositionEntityTicking(pos)
                    || !reachable(player, pos)) return;
            var data = ReedChamberData.get(level);
            if (data.locked()) {
                tell(player, "failed");
                return;
            }
            if (!data.begin(level.getGameTime())) return;
            if (!inside(action, player.position())) {
                tell(player, "inside");
                return;
            }
            activate(player, data, pos, action);
        } finally {
            // Restore the predicted state on refusal, including a full pack.
            player.connection.send(new ClientboundBlockUpdatePacket(level, pos));
        }
    }

    static Map<BlockPos, BlockState> layout(Snapshot s) {
        var blocks = new LinkedHashMap<BlockPos, BlockState>();
        blocks.put(WEST, Part.HANDLE_E.state().setValue(LeverBlock.POWERED, !s.inletOpen()));
        blocks.put(EAST, Part.HANDLE_W.state().setValue(LeverBlock.POWERED, s.outletOpen()));
        blocks.put(RETURN, Part.HANDLE_E.state().setValue(LeverBlock.POWERED, s.doorOpen()));
        for (var p : WATER) blocks.put(p, (s.lowWater() ? Blocks.MOSSY_STONE_BRICKS : Blocks.WATER).defaultBlockState());
        for (var p : GATE) blocks.put(p, (s.lowWater() ? Part.VOID : Part.SHUT).state());
        for (var p : SHORTCUT) blocks.put(p, (s.doorOpen() ? Part.VOID : Part.SHUT).state());
        return blocks;
    }

    private static void activate(ServerPlayer player, ReedChamberData data, BlockPos pos, Action action) {
        var level = player.serverLevel();
        var before = data.snapshot();
        if (before.revision() == Long.MAX_VALUE || !level.getBlockState(RELIC).is(Blocks.LODESTONE)) {
            tell(player, "failed");
            return;
        }
        var old = layout(before);
        for (var e : old.entrySet()) {
            if (level.getBlockState(e.getKey()) != e.getValue()) {
                tell(player, "stuck");
                return;
            }
        }
        long expected = before.revision(), ticket = expected + 1;
        var plan = new ReedSluice(before);
        var change = plan.use(expected, ticket, action, player.getUUID(), true);
        var writes = new LinkedHashMap<BlockPos, BlockState>();
        if (change == ReedSluice.Result.CHANGED) {
            for (var e : layout(plan.snapshot()).entrySet()) {
                if (old.get(e.getKey()) == e.getValue()) continue;
                if (!e.getValue().isAir() && !e.getValue().is(Blocks.LEVER)
                        && !level.getEntities((Entity) null, new AABB(e.getKey()), v -> !v.isSpectator()).isEmpty()) {
                    tell(player, "stuck");
                    return;
                }
                writes.put(e.getKey(), e.getValue());
            }
        }
        // Check every changed cell first. No fluid updates, drops or neighbour
        // power callbacks while the six floor cells and passage change together.
        var applied = new LinkedHashMap<BlockPos, BlockState>();
        Outcome result;
        try {
            for (var e : writes.entrySet()) {
                var at = e.getKey();
                if (!level.setBlock(at, e.getValue(), FLAGS)) {
                    tell(player, "stuck");
                    return;
                }
                applied.put(at, old.get(at));
            }
            result = data.use(player, expected, ticket, action, true);
            if (result == Outcome.CHANGED) applied.clear();
        } finally {
            applied.forEach((at, state) -> level.setBlock(at, state, FLAGS));
        }

        switch (result) {
            case CHANGED -> {
                var now = data.snapshot();
                level.playSound(null, pos, SoundEvents.LEVER_CLICK, SoundSource.BLOCKS, .65f,
                        level.getBlockState(pos).getValue(LeverBlock.POWERED) ? .6f : .5f);
                if (now.lowWater() != before.lowWater() || action == Action.DOOR)
                    level.playSound(null, pos, SoundEvents.PISTON_EXTEND, SoundSource.BLOCKS, .55f, .7f);
                tell(player, action == Action.DOOR ? "gate" : now.lowWater() ? "low" : before.lowWater() ? "high" : "shift");
            }
            case RECEIPT -> {
                player.displayClientMessage(Component.translatable(TEXT + "taken",
                        Component.translatable(TEXT + "loot")), true);
                level.playSound(null, pos, SoundEvents.ITEM_PICKUP, SoundSource.PLAYERS, .55f, 1.1f);
            }
            case FULL -> tell(player, "full");
            case HIGH_WATER -> tell(player, "high");
            case ALREADY_CLAIMED -> tell(player, "empty");
            case ALREADY_OPEN -> tell(player, "gate");
            case OUTSIDE -> tell(player, "inside");
            default -> tell(player, "failed");
        }
    }

    private static void tell(ServerPlayer player, String key) {
        player.displayClientMessage(Component.translatable(TEXT + key), true);
    }
}
