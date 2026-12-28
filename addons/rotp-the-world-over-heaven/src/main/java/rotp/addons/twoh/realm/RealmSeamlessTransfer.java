package rotp.addons.twoh.realm;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.portal.DimensionTransition;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;
import rotp.addons.twoh.TwohRealm;
import rotp.addons.twoh.net.RealmSeamlessPayload;

/** Keeps the destination ticket and handshake alive until the native chunk sender finishes. */
final class RealmSeamlessTransfer {
    private static final int SEND_IDLE_TIMEOUT = 80;
    private static final int TRANSFER_TIMEOUT = 180;
    private final Map<UUID, Delivery> deliveries = new HashMap<>();

    static boolean supported(ServerPlayer player) {
        return player.connection != null && player.connection.hasChannel(RealmSeamlessPayload.Before.TYPE)
                && player.connection.hasChannel(RealmSeamlessPayload.Ready.TYPE);
    }

    Entity move(ServerPlayer player, ServerLevel level, Vec3 at, Vec3 velocity, float yaw, float pitch) {
        if (!RealmArrivalChunks.loaded(level, at, player)) return null;
        cancel(player);
        ServerLevel source = player.serverLevel();
        var chunks = RealmArrivalChunks.hold(level, at);
        var center = new ChunkPos(BlockPos.containing(at));
        Delivery delivery = null;
        if (supported(player)) {
            delivery = new Delivery(player, level, center, chunks,
                    level.getServer().getTickCount());
            deliveries.put(player.getUUID(), delivery);
        }
        boolean handedOff = false;
        try {
            if (delivery != null) {
                chunks.observe(player);
                PacketDistributor.sendToPlayer(player, new RealmSeamlessPayload.Before(delivery.id,
                        level.dimension().equals(TwohRealm.DIMENSION), level.dimension().location(),
                        delivery.center, velocity));
                delivery.announced = true;
            }
            if (player.isSleeping()) player.stopSleepInBed(true, true);
            Entity moved = RealmArrivalChunks.offHisBlock(player, () -> player.changeDimension(
                    new DimensionTransition(level, at, velocity, yaw, pitch, DimensionTransition.DO_NOTHING)));
            if (moved != player || player.level() != level || !player.isAddedToLevel()) return null;
            level.getChunkSource().addRegionTicket(TicketType.POST_TELEPORT, center, 1, player.getId());
            player.setYHeadRot(yaw);
            player.setDeltaMovement(velocity);
            player.connection.send(new ClientboundSetEntityMotionPacket(player));
            ((RealmChunkUnloadBudget) source.getChunkSource().chunkMap).twoh$spreadTransferUnloads();
            ((RealmChunkUnloadBudget) level.getChunkSource().chunkMap).twoh$spreadTransferUnloads();
            handedOff = true;
            return player;
        } finally {
            if (delivery == null) chunks.close();
            else if (!handedOff) finish(delivery, false);
        }
    }

    void tick(int tick) {
        for (Delivery delivery : List.copyOf(deliveries.values())) {
            if (!delivery.connected() || !delivery.player.isAlive() || delivery.player.level() != delivery.level
                    || delivery.level.getServer().getLevel(delivery.level.dimension()) != delivery.level) {
                finish(delivery, false);
            } else if (delivery.chunks.complete()) {
                finish(delivery, true);
            } else if (tick - delivery.startedAt >= TRANSFER_TIMEOUT
                    || sendStalled(delivery, tick)) {
                finish(delivery, false);
            }
        }
    }

    private static boolean sendStalled(Delivery delivery, int tick) {
        if (!delivery.chunks.ready()) {
            delivery.sendWindowOpen = false;
            return false;
        }
        if (!delivery.sendWindowOpen) {
            delivery.sendWindowOpen = true;
            delivery.sendableSince = tick;
        }
        return tick - delivery.sendableSince >= SEND_IDLE_TIMEOUT
                && tick - delivery.chunks.lastProgressAt() >= SEND_IDLE_TIMEOUT;
    }

    void cancel(ServerPlayer player) {
        Delivery delivery = deliveries.get(player.getUUID());
        if (delivery != null) finish(delivery, false);
    }

    void close() {
        for (Delivery delivery : List.copyOf(deliveries.values())) finish(delivery, false);
    }


    private void finish(Delivery delivery, boolean complete) {
        if (!deliveries.remove(delivery.player.getUUID(), delivery)) return;
        try {
            if (delivery.announced && delivery.connected()) {
                PacketDistributor.sendToPlayer(delivery.player, new RealmSeamlessPayload.Ready(delivery.id,
                        delivery.level.dimension().location(), delivery.center, complete));
            }
        } finally {
            delivery.chunks.close();
        }
    }

    private static final class Delivery {
        final UUID id = UUID.randomUUID();
        final ServerPlayer player;
        final ServerGamePacketListenerImpl connection;
        final ServerLevel level;
        final ChunkPos center;
        final RealmArrivalChunks chunks;
        final int startedAt;
        boolean announced;
        boolean sendWindowOpen;
        int sendableSince;

        Delivery(ServerPlayer player, ServerLevel level, ChunkPos center, RealmArrivalChunks chunks, int startedAt) {
            this.player = player;
            this.connection = player.connection;
            this.level = level;
            this.center = center;
            this.chunks = chunks;
            this.startedAt = startedAt;
        }

        boolean connected() {
            return player.connection == connection && connection.getConnection().isConnected();
        }
    }
}

