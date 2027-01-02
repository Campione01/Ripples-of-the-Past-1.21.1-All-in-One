package rotp.addons.ger.state;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import rotp.core.powersystem.standpower.entity.StandEntity;
import com.mojang.logging.LogUtils;

import rotp.addons.ger.GoldExperienceRequiemAddon;
import rotp.addons.ger.network.GerRtzPayloads;
import rotp.addons.ger.network.GerRtzPayloads.GhostPose;
import rotp.addons.ger.network.GerRtzPayloads.GhostTrail;
import rotp.addons.ger.network.GerRtzPayloads.StartPayload;
import rotp.addons.ger.network.GerRtzPayloads.StopPayload;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;
import org.slf4j.Logger;

/** What everybody in the level sees and hears of a rewind, and the lockdown that lasts as long. */
final class GerRtzPresentations {
    private static final Logger LOGGER = LogUtils.getLogger();

    record Presentation(
            UUID owner,
            ResourceKey<Level> dimension,
            long startTick,
            long endTick,
            Set<UUID> disabledLiving,
            StartPayload payload) {}

    record PendingEndSound(
            ResourceKey<Level> dimension,
            long playTick,
            Vec3 center,
            UUID owner) {}

    private GerRtzPresentations() {}

    static void tick(MinecraftServer server, GerRtzHistory history) {
        List<UUID> completed = new ArrayList<>();
        for (Map.Entry<UUID, Presentation> entry :
                history.presentations.entrySet()) {
            Presentation presentation = entry.getValue();
            ServerLevel level =
                    server.getLevel(presentation.dimension());
            if (level == null
                    || level.getGameTime()
                            >= presentation.endTick()) {
                completed.add(entry.getKey());
            }
        }
        for (UUID owner : completed) {
            closePresentation(server, history, owner, true);
        }

        List<UUID> dueSounds = new ArrayList<>();
        for (Map.Entry<UUID, PendingEndSound> entry :
                history.pendingEndSounds.entrySet()) {
            PendingEndSound pending = entry.getValue();
            ServerLevel level =
                    server.getLevel(pending.dimension());
            if (level != null
                    && level.getGameTime()
                            >= pending.playTick()) {
                playEndSound(level, pending);
                dueSounds.add(entry.getKey());
            }
        }
        dueSounds.forEach(history.pendingEndSounds::remove);
    }

    /** Shows a player who comes into a level what runs there. */
    static void sync(ServerPlayer player, GerRtzHistory history) {
        for (Presentation presentation :
                history.presentations.values()) {
            if (!presentation.dimension().equals(
                            player.serverLevel().dimension())) {
                continue;
            }
            StartPayload payload = presentation.payload();
            int elapsed = (int) Math.min(
                    Integer.MAX_VALUE,
                    Math.max(
                            0L,
                            player.serverLevel().getGameTime()
                                    - presentation.startTick()));
            sendToPlayer(
                    player,
                    new StartPayload(
                            payload.owner(),
                            payload.sourceEntityId(),
                            payload.expandTicks(),
                            payload.keepTicks(),
                            payload.closeTicks(),
                            payload.fadeInTicks(),
                            payload.fadeOutTicks(),
                            elapsed,
                            payload.mode(),
                            payload.center(),
                            payload.walkTicks(),
                            payload.trails()));
        }
    }

    static void beginPresentation(
            GerRtzHistory history,
            ServerLevel level,
            ServerPlayer owner,
            LivingEntity performer,
            GerRtzMark mark,
            Set<UUID> held,
            Map<UUID, List<GhostPose>> ways,
            int walkTicks,
            int keepTicks,
            int mode,
            Set<UUID> erasingAfterRewind) {
        Set<UUID> disabled = new HashSet<>();
        for (UUID uuid : held) {
            Entity entity = level.getEntity(uuid);
            if (entity instanceof LivingEntity living
                    && !erasesOn(living, erasingAfterRewind)) {
                // the mark can have been noted while another show led them
                GoldExperienceRequiemAddon.livingState(living).settleReturnToZeroDisable(living);
                disabled.add(uuid);
            }
        }
        int sourceEntityId = performer != null
                ? performer.getId()
                : owner.getId();
        StartPayload payload = new StartPayload(
                owner.getUUID(),
                sourceEntityId,
                GerRtzRewindService.VFX_EXPAND_TICKS,
                keepTicks,
                GerRtzRewindService.VFX_CLOSE_TICKS,
                GerRtzRewindService.VFX_FADE_IN_TICKS,
                GerRtzRewindService.VFX_FADE_OUT_TICKS,
                0,
                mode,
                Vec3.atCenterOf(mark.center()),
                walkTicks,
                trails(level, disabled, ways));
        hold(level, disabled, payload);
        history.presentations.put(
                owner.getUUID(),
                new Presentation(
                        owner.getUUID(),
                        level.dimension(),
                        level.getGameTime(),
                        level.getGameTime()
                                + presentationTicks(payload),
                        Set.copyOf(disabled),
                        payload));
        GoldExperienceRequiemAddon.playerState(owner)
                .setReturnToZeroPresentationActive(true);
        broadcast(level, payload);
    }

    // The Time Erase action may run in the eraser's Stand slot, so his
    // summoned Stand stays free as well.
    private static boolean erasesOn(
            LivingEntity living, Set<UUID> erasers) {
        if (erasers.isEmpty()) {
            return false;
        }
        LivingEntity body = living instanceof StandEntity stand
                ? stand.getUser() : living;
        return body != null && erasers.contains(body.getUUID());
    }

    /** Until the show is over everybody it holds is led along the way their clients are told, or stands at their goal. */
    private static void hold(ServerLevel level, Set<UUID> held, StartPayload show) {
        Map<Integer, List<GhostPose>> ways = new HashMap<>();
        show.trails().forEach(trail -> ways.put(trail.entityId(), trail.poses()));
        List<LivingEntity> bodies = held.stream().map(level::getEntity).map(LivingEntity.class::cast).toList();
        for (LivingEntity body : bodies) {
            List<GhostPose> way = ways.getOrDefault(body.getId(), List.of(GhostPose.of(body)));
            if (body instanceof StandEntity stand && stand.getUser() != null
                    && ways.getOrDefault(stand.getUser().getId(), List.of()).size() > 1) {
                way = List.of();
            }
            GoldExperienceRequiemAddon.livingState(body)
                    .startReturnToZeroDisable(show.owner(), body, presentationTicks(show), way, show.walkTicks());
        }
    }

    /** At the beginning of a tick, before anybody is sent where the others are. */
    static void placeHeld(MinecraftServer server, GerRtzHistory history) {
        for (Presentation show : history.presentations.values()) {
            ServerLevel level = server.getLevel(show.dimension());
            if (level == null) {
                continue;
            }
            for (UUID uuid : show.disabledLiving()) {
                if (level.getEntity(uuid) instanceof LivingEntity body && body.isAlive()) {
                    GoldExperienceRequiemAddon.livingState(body).enforceReturnToZeroDisable(body);
                }
            }
        }
    }

    /** One for each the show holds, whoever has a way back first. */
    private static List<GhostTrail> trails(
            ServerLevel level, Set<UUID> held, Map<UUID, List<GhostPose>> ways) {
        List<GhostTrail> walking = new ArrayList<>();
        List<GhostTrail> standing = new ArrayList<>();
        for (UUID uuid : held) {
            if (!(level.getEntity(uuid) instanceof LivingEntity being)) {
                continue;
            }
            GhostPose goal = GhostPose.of(being);
            List<GhostPose> way = being instanceof StandEntity ? null : ways.get(uuid);
            if (way != null && !being.isPassenger() && !being.isVehicle() && hasMoved(way, goal)) {
                List<GhostPose> poses = new ArrayList<>(GerRtzPath.evenly(way, GerRtzPayloads.MAX_TRAIL_POINTS));
                // where the core has put them, which can be a tick from the first place noted
                poses.set(poses.size() - 1, goal);
                walking.add(new GhostTrail(being.getId(), poses));
            }
            else {
                standing.add(new GhostTrail(being.getId(), List.of(goal)));
            }
        }
        walking.addAll(standing);
        return List.copyOf(walking.subList(0, Math.min(walking.size(), GerRtzPayloads.MAX_TRAIL_ENTITIES)));
    }

    private static boolean hasMoved(List<GhostPose> way, GhostPose goal) {
        return way.stream().anyMatch(pose -> pose.position().distanceToSqr(goal.position()) >= 1.0D);
    }

    static boolean closePresentation(
            MinecraftServer server,
            GerRtzHistory history,
            UUID owner,
            boolean broadcastStop) {
        Presentation presentation =
                history.presentations.remove(owner);
        if (presentation == null) {
            return false;
        }
        ServerPlayer presentationOwner =
                server.getPlayerList()
                        .getPlayer(owner);
        if (presentationOwner != null) {
            GoldExperienceRequiemAddon
                    .playerState(presentationOwner)
                    .setReturnToZeroPresentationActive(false);
        }
        ServerLevel level =
                server.getLevel(presentation.dimension());
        if (level == null) {
            return true;
        }
        for (UUID uuid : presentation.disabledLiving()) {
            Entity entity = level.getEntity(uuid);
            if (entity instanceof LivingEntity living) {
                GoldExperienceRequiemAddon
                        .livingState(living)
                        .clearReturnToZeroDisable(owner, living);
            }
        }
        if (broadcastStop) {
            broadcast(level, new StopPayload(owner));
        }
        return true;
    }

    private static int presentationTicks(StartPayload payload) {
        long ticks = (long) payload.expandTicks()
                + payload.keepTicks()
                + Math.max(
                        payload.closeTicks(),
                        payload.fadeOutTicks());
        return (int) Math.min(
                Integer.MAX_VALUE,
                Math.max(1L, ticks));
    }

    private static void playEndSound(
            ServerLevel level, PendingEndSound pending) {
        ServerPlayer owner = level.getServer()
                .getPlayerList()
                .getPlayer(pending.owner());
        Vec3 position = owner != null
                        && owner.serverLevel() == level
                ? owner.position()
                : pending.center();
        level.playSound(
                null,
                position.x,
                position.y,
                position.z,
                GoldExperienceRequiemAddon.RTZ_END_SOUND.get(),
                SoundSource.PLAYERS,
                1.0F,
                1.0F);
    }

    private static void broadcast(
            ServerLevel level,
            net.minecraft.network.protocol.common.custom
                    .CustomPacketPayload payload) {
        for (ServerPlayer player : level.players()) {
            sendToPlayer(player, payload);
        }
    }

    static void sendToPlayer(
            ServerPlayer player,
            net.minecraft.network.protocol.common.custom
                    .CustomPacketPayload payload) {
        try {
            PacketDistributor.sendToPlayer(player, payload);
        }
        catch (RuntimeException exception) {
            LOGGER.warn(
                    "Could not send GER RTZ payload {} to {}",
                    payload.type().id(),
                    player.getGameProfile().getName(),
                    exception);
        }
    }
}
