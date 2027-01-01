package cn.crownatlas;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.concurrent.ThreadLocalRandom;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.Level;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;
import static cn.crownatlas.CompanionPact.Choice;

/** The server owns both the decision and the identity. The reply only
 * confirms the one action offered in this particular face-to-face meeting. */
final class CompanionWire {
    private CompanionWire() {}
    record Offer(long token, int actor, UUID npc, int session, Choice choice) {}
    private record Pending(Offer offer, long revision, long expires) {}
    private record Accept(long token) {}
    private static final Map<ServerPlayer, Pending> pending = new WeakHashMap<>();
    private static SimpleChannel wire;

    static Component msg(String key, Object... args) {
        return Component.translatable("journey.crownatlas.companion." + key, args);
    }

    static void register(SimpleChannel channel) {
        wire = channel;
        // Journey 17 is reserved for the hunter on the other integration branch.
        wire.registerMessage(18, Offer.class, (m, b) -> {
            b.writeLong(m.token);
            b.writeVarInt(m.actor).writeUUID(m.npc).writeVarInt(m.session).writeEnum(m.choice);
        },
                b -> new Offer(b.readLong(), b.readVarInt(), b.readUUID(), b.readVarInt(), b.readEnum(Choice.class)),
                (m, source) -> {
                    var ctx = source.get();
                    ctx.enqueueWork(() -> CompanionClient.open(m));
                    ctx.setPacketHandled(true);
                }, Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        wire.registerMessage(19, Accept.class, (m, b) -> b.writeLong(m.token), b -> new Accept(b.readLong()),
                (m, source) -> {
                    var ctx = source.get();
                    var player = ctx.getSender();
                    if (player != null) ctx.enqueueWork(() -> confirm(player, m.token));
                    ctx.setPacketHandled(true);
                }, Optional.of(NetworkDirection.PLAY_TO_SERVER));
    }

    static void accept(Offer offer) { wire.sendToServer(new Accept(offer.token)); }
    static void release(ServerPlayer player) { pending.remove(player); }

    private static boolean valid(ServerPlayer player, Wayfarer actor) {
        var level = player.serverLevel();
        return level.dimension() == Level.OVERWORLD && level.getChunkSource().getGenerator() instanceof MapGenerator
                && RoadCamp.single(level) && player.isAlive() && !player.isRemoved() && !player.hasDisconnected()
                && !player.isSpectator() && !player.isCreative() && level.getEntity(player.getUUID()) == player
                && actor.level() == level && actor.speakingTo(player) && actor.identity().equals(Companion.ID)
                && actor.getUUID().equals(Wayfarer.stableId(level, Companion.ID))
                && level.getEntity(actor.getUUID()) == actor && level.isPositionEntityTicking(actor.blockPosition())
                && player.distanceToSqr(actor) <= 25 && player.hasLineOfSight(actor) && actor.hasLineOfSight(player)
                && Companion.get(level).present(actor);
    }

    private static boolean danger(ServerPlayer player, VoyageBook book) {
        if (player.hurtTime > 0 || book.march.free.fighting(player)) return true;
        int hurt = player.getLastHurtByMobTimestamp();
        if (hurt > 0 && player.tickCount - hurt < 80) return true;
        // A solo traveller has no FreeMarch leader or alert clock.
        var level = player.serverLevel();
        return !level.getEntitiesOfClass(Mob.class, player.getBoundingBox().inflate(12), mob ->
                mob.isAlive() && (mob.getTarget() == player || mob instanceof RoadFighter f && f.visibleEnemy())
                        && player.distanceToSqr(mob) <= 12 * 12 && player.hasLineOfSight(mob)).isEmpty();
    }

    static Choice choice(ServerPlayer player, CompanionPact pact) {
        var level = player.serverLevel();
        var book = VoyageBook.get(level);
        var id = player.getUUID();
        // A locked voyage ledger cannot vouch for a new invitation.
        // Ending an existing agreement only needs its own owner and revision.
        if (book.locked()) return pact.partOnly(id);
        boolean occupied = !player.onGround() || player.isPassenger() || player.isSleeping() || player.isFallFlying()
                || player.isInWaterOrBubble() || book.escorts.active(id) || book.assigned(player)
                || id.equals(book.packWork.helper());
        return pact.offer(id, HouseholdPlan.daytime(level.getDayTime()), danger(player, book), occupied);
    }

    static void show(ServerPlayer player, Wayfarer actor) {
        if (!valid(player, actor)) {
            actor.endConversation();
            return;
        }
        var level = player.serverLevel();
        var pact = Companion.get(level).pact();
        var offer = new Offer(ThreadLocalRandom.current().nextLong(1, Long.MAX_VALUE), actor.getId(),
                actor.getUUID(), actor.conversation(), choice(player, pact));
        if (offer.choice.actionable())
            pending.put(player, new Pending(offer, pact.revision(), level.getGameTime() + 900));
        wire.send(PacketDistributor.PLAYER.with(() -> player), offer);
    }

    private static void confirm(ServerPlayer player, long token) {
        var request = pending.get(player);
        if (request == null || request.offer.token != token) return;
        pending.remove(player);
        var offer = request.offer;
        var level = player.serverLevel();
        if (!(level.getEntity(offer.actor) instanceof Wayfarer actor) || !actor.getUUID().equals(offer.npc)
                || actor.conversation() != offer.session || !actor.speakingTo(player)) return;
        try {
            boolean changed = level.getGameTime() < request.expires && valid(player, actor)
                    && Companion.get(level).agree(player, actor, request.revision, offer.choice);
            player.displayClientMessage(msg(!changed ? "expired" : offer.choice == Choice.INVITE ? "joined" : "parted"), true);
        } finally {
            actor.endConversation();
        }
    }
}
