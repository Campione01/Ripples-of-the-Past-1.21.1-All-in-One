package rotp.addons.madeinheaven.state;

import java.util.List;
import java.util.Set;
import java.util.UUID;

import com.mojang.logging.LogUtils;
import org.slf4j.Logger;

import rotp.addons.madeinheaven.network.CriticalPointPayload;
import rotp.addons.madeinheaven.network.CriticalPointPayload.Phase;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.level.portal.DimensionTransition;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.entity.living.LivingBreatheEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/** The merged climb's critical crossing, kept independently of the legacy rewind. */
public final class CriticalPointService {
    private static final Logger LOGGER = LogUtils.getLogger();
    static final int COSMIC_TICKS = 150;
    static final int WHITE_TICKS = 50;
    static final int END_TICK = COSMIC_TICKS + WHITE_TICKS;

    private CriticalPointService() {}

    static void begin(ServerPlayer owner, UniverseSavedData data, UUID session) {
        if (session.equals(data.criticalSession)) {
            return;
        }
        MinecraftServer server = owner.getServer();
        long point = server.overworld().getGameTime();
        data.beginCritical(session, owner.getUUID(), point, server.getTickCount());
        data.resetOrbit.begin(owner, point);
        Set<UUID> knownPlayers = knownPlayers(server);
        knownPlayers.forEach(data::trackCriticalParticipant);
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            data.trackCriticalParticipant(player.getUUID());
        }
        syncAll(server, data);
        UniverseInventoryReset.onCosmicEntry(owner, data, knownPlayers);
    }

    private static Set<UUID> knownPlayers(MinecraftServer server) {
        try {
            return UniverseArchive.knownPlayers(server);
        }
        catch (RuntimeException error) {
            LOGGER.error("Could not list offline players for the critical crossing", error);
            return Set.of();
        }
    }

    static void tick(MinecraftServer server, UniverseSavedData data) {
        int serverTick = server.getTickCount();
        if (!data.criticalInProgress() || data.criticalLastTick == serverTick) {
            return;
        }
        List<ServerPlayer> online = List.copyOf(server.getPlayerList().getPlayers());
        for (ServerPlayer player : online) {
            data.trackCriticalParticipant(player.getUUID());
        }
        int elapsed = data.stepCritical(serverTick);
        data.resetOrbit.tick(server, END_TICK - elapsed);
        if (elapsed == COSMIC_TICKS) {
            syncAll(server, data);
        }
        if (elapsed >= END_TICK) {
            ServerLevel overworld = server.overworld();
            overworld.setDayTime(0L);
            overworld.setWeatherParameters(ServerLevel.RAIN_DELAY.sample(overworld.getRandom()), 0, false, false);
            data.resetOrbit.prepare(server);
            data.resetOrbit.finish(server, data.resetCount() + 1);
            data.queueCriticalArrivals();
            for (ServerPlayer player : online) {
                arrive(player, data);
            }
            data.finishCritical();
            UniverseHistoryBarrier.mark(server, UniverseHistoryBarrier.Point.CRITICAL);
            syncAll(server, data);
        }
    }

    public static void onBreathe(LivingBreatheEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && protects(player)) {
            event.setCanBreathe(false);
            event.setConsumeAirAmount(0);
            event.setRefillAirAmount(0);
        }
    }

    private static boolean isOnlinePlayer(ServerPlayer player) {
        MinecraftServer server = player.serverLevel().getServer();
        return server.getPlayerList().getPlayer(player.getUUID()) == player;
    }

    public static boolean protects(ServerPlayer player) {
        return isOnlinePlayer(player) && UniverseSavedData.get(player.serverLevel().getServer()).criticalInProgress();
    }

    public static boolean protectsDuringWhite(ServerPlayer player) {
        if (!isOnlinePlayer(player)) {
            return false;
        }
        UniverseSavedData data = UniverseSavedData.get(player.serverLevel().getServer());
        return data.criticalInProgress() && data.criticalElapsed >= COSMIC_TICKS;
    }

    public static boolean shieldsFromEnvironment(ServerPlayer player, DamageSource source) {
        return protects(player) && (source.is(DamageTypes.DROWN) || source.is(DamageTypes.IN_WALL)
                || source.is(DamageTypes.FALL) || source.is(DamageTypes.LAVA) || source.is(DamageTypes.IN_FIRE)
                || source.is(DamageTypes.ON_FIRE) || source.is(DamageTypes.CAMPFIRE) || source.is(DamageTypes.HOT_FLOOR));
    }

    static void onPlayerLogin(ServerPlayer player, UniverseSavedData data) {
        UniverseInventoryReset.onPlayerLogin(player, data);
        data.trackCriticalParticipant(player.getUUID());
        arrive(player, data);
    }

    private static void arrive(ServerPlayer player, UniverseSavedData data) {
        UUID uuid = player.getUUID();
        if (!data.awaitsCriticalArrival(uuid)) {
            return;
        }
        if (player.isAlive() && !data.exemptFromCrossing(player)) {
            DimensionTransition target = player.findRespawnPositionAndUseSpawnBlock(true, DimensionTransition.DO_NOTHING);
            Vec3 position = target.pos();
            player.stopRiding();
            player.ejectPassengers();
            player.teleportTo(target.newLevel(), position.x, position.y, position.z, target.yRot(), target.xRot());
            player.setDeltaMovement(Vec3.ZERO);
            player.resetFallDistance();
        }
        // A player already on the death screen arrives through the vanilla respawn.
        data.finishCriticalArrival(uuid);
    }

    static void syncTo(ServerPlayer player, UniverseSavedData data) {
        PacketDistributor.sendToPlayer(player, snapshot(data));
    }

    private static void syncAll(MinecraftServer server, UniverseSavedData data) {
        CriticalPointPayload payload = snapshot(data);
        // This snapshot belongs to one server-wide session. Encode one packet for all recipients.
        server.getPlayerList().broadcastAll(new ClientboundCustomPayloadPacket(payload));
    }

    static CriticalPointPayload snapshot(UniverseSavedData data) {
        if (!data.criticalInProgress()) {
            return new CriticalPointPayload(data.criticalSession, Phase.INACTIVE, data.criticalLastTick, 0, 0);
        }
        boolean white = data.criticalElapsed >= COSMIC_TICKS;
        int elapsed = white ? data.criticalElapsed - COSMIC_TICKS : data.criticalElapsed;
        return new CriticalPointPayload(data.criticalSession, white ? Phase.WHITE : Phase.COSMIC,
                data.criticalLastTick - elapsed, elapsed, white ? WHITE_TICKS : COSMIC_TICKS);
    }
}
