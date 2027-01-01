package cn.crownatlas;

import java.util.Collections;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.ThreadLocalRandom;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

/** An in-person sale at the existing doorpost. Only a menu token and a yes/no
 * answer cross back to the server. Neither the owner nor the price comes from the client. */
final class HouseOffer {
    private HouseOffer() {}
    private static final String VERSION = "1";
    private static SimpleChannel wire;
    private static final Map<ServerPlayer, Pending> pending = new WeakHashMap<>();
    private static final Set<ServerPlayer> hinted = Collections.newSetFromMap(new WeakHashMap<>());

    record View(long token, BlockPos sign, long cash, int price, boolean owned) {}
    private record Choice(long token, boolean buy) {}
    private record Pending(long token, HousePurchase house, HousePurchase.Quote quote) {}

    static Component msg(String key, Object... args) {
        return Component.translatable("journey.crownatlas.house." + key, args);
    }

    static void register() {
        wire = NetworkRegistry.newSimpleChannel(ResourceLocation.tryParse("crownatlas:house"),
                () -> VERSION, VERSION::equals, VERSION::equals);
        wire.registerMessage(0, View.class, (m, b) -> {
            b.writeLong(m.token); b.writeBlockPos(m.sign); b.writeVarLong(m.cash);
            b.writeVarInt(m.price); b.writeBoolean(m.owned);
        }, b -> new View(b.readLong(), b.readBlockPos(), b.readVarLong(), b.readVarInt(), b.readBoolean()),
                (m, source) -> {
                    var ctx = source.get();
                    ctx.enqueueWork(() -> HouseOfferClient.open(m));
                    ctx.setPacketHandled(true);
                }, Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        wire.registerMessage(1, Choice.class, (m, b) -> {
            b.writeLong(m.token); b.writeBoolean(m.buy);
        }, b -> new Choice(b.readLong(), b.readBoolean()), (m, source) -> {
            var ctx = source.get();
            var p = ctx.getSender();
            if (p != null) ctx.enqueueWork(() -> answer(p, m));
            ctx.setPacketHandled(true);
        }, Optional.of(NetworkDirection.PLAY_TO_SERVER));
        MinecraftForge.EVENT_BUS.addListener(HouseOffer::inspect);
        MinecraftForge.EVENT_BUS.addListener(HouseOffer::hint);
    }

    static void choose(View view, boolean buy) {
        if (!view.owned) wire.sendToServer(new Choice(view.token, buy));
    }

    private static boolean supported(ServerLevel level) {
        return HouseSite.active(level) && RoadCamp.single(level);
    }

    private static boolean customer(ServerPlayer p) {
        return p.gameMode.getGameModeForPlayer() == GameType.SURVIVAL && p.isAlive() && !p.isRemoved()
                && !p.hasDisconnected() && !p.isPassenger() && !p.isSleeping();
    }

    // Once per visit to this world. No persistent flag, sign block or chunk request.
    private static void hint(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer p)
                || p.tickCount % 20 != 0 || hinted.contains(p) || !customer(p)
                || p.distanceToSqr(Vec3.atCenterOf(HouseSite.sign())) > 81) return;
        var level = p.serverLevel();
        if (!supported(level)) return;
        var book = VoyageBook.get(level);
        if (!book.locked() && !book.house.sold() && HouseSite.present(level)
                && HouseSurvey.original(level) && hinted.add(p))
            p.displayClientMessage(msg("hint", HousePurchase.PRICE), true);
    }

    /** Recheck the same loaded post and line of sight at both ends of the sale. */
    static boolean local(ServerPlayer p) {
        var level = p.serverLevel();
        var post = HouseSite.sign();
        Vec3 eye = p.getEyePosition(), goal = Vec3.atCenterOf(post);
        if (!level.getServer().isSameThread() || !customer(p) || !supported(level)
                || !RoadFooting.finite(eye) || eye.distanceToSqr(goal) > 25 || !level.isPositionEntityTicking(post)
                || !RoadFooting.loaded(level, eye, goal, 0) || !HouseSite.present(level)) return false;
        var hit = level.clip(new ClipContext(eye, goal, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, p));
        return hit.getType() == HitResult.Type.BLOCK && post.equals(hit.getBlockPos())
                && (HouseInterior.claimed(VoyageBook.get(level)) || HouseSurvey.original(level));
    }

    private static void inspect(PlayerInteractEvent.RightClickBlock event) {
        if (!(event.getEntity() instanceof ServerPlayer p) || !HouseSite.sign().equals(event.getPos())
                || !supported(p.serverLevel()) || !customer(p)) return;
        var level = p.serverLevel();
        var book = VoyageBook.get(level);
        // Do not swallow a repair against the post or a replacement block.
        // Crouching always bypasses the offer before sale.
        if (book.locked() || !book.house.sold() && p.isSecondaryUseActive()) return;
        if (!local(p)) {
            if (event.getHand() == InteractionHand.MAIN_HAND && event.getItemStack().isEmpty())
                p.displayClientMessage(msg("unavailable"), true);
            return;
        }
        event.setCanceled(true);
        event.setCancellationResult(InteractionResult.SUCCESS);
        if (event.getHand() != InteractionHand.MAIN_HAND) return;
        var buyer = p.getUUID();
        boolean owned = book.ownsHouse(buyer);
        long token = ThreadLocalRandom.current().nextLong();
        if (!owned) {
            var quote = book.house.offer(book, buyer, level.getGameTime());
            if (quote == null) { p.displayClientMessage(msg("unavailable"), true); return; }
            pending.put(p, new Pending(token, book.house, quote));
        }
        var view = new View(token, HouseSite.sign(), book.coins(buyer), HousePurchase.PRICE, owned);
        wire.send(PacketDistributor.PLAYER.with(() -> p), view);
    }

    private static void answer(ServerPlayer p, Choice choice) {
        var sale = pending.get(p);
        if (sale == null || sale.token != choice.token) return;
        pending.remove(p);
        if (!choice.buy || !local(p)) {
            sale.house.cancel(sale.quote);
            if (choice.buy) p.displayClientMessage(msg("expired"), true);
            return;
        }
        var level = p.serverLevel();
        var book = VoyageBook.get(level);
        if (!sale.house.buy(book, p.getUUID(), sale.quote, level.getGameTime())) {
            p.displayClientMessage(msg("expired"), true);
            return;
        }
        FreightWire.sync(p);
        p.displayClientMessage(msg("done", book.coins(p.getUUID())), false);
    }
}
