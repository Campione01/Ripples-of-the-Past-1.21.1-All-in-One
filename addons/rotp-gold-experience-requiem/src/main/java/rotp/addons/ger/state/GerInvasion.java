package rotp.addons.ger.state;

import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;

import com.mojang.logging.LogUtils;
import org.slf4j.Logger;

import rotp.addons.ger.GoldExperienceRequiemAddon;
import rotp.addons.ger.entity.GerStandEntity;
import rotp.addons.ger.network.GerInvasionPayloads.OverlayPayload;
import rotp.core.impl.stands._entitybase.StandEntityManualControlToggle;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.subsystems.entity_puppetcontrol.EntityComponentController;
import rotp.core.subsystems.timestop.TimeStopState;

import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * The owner's Requiem takes its holder into the time that holds him (R773). A holder whom a stop holds, or in whose four
 * chunks an eraser runs his erase, has his Stand summoned if it is not out and his control moved to it, once, at that
 * moment; where he goes on from there is his own: he may press O back to his body, summon again, take the Stand again. The
 * Stand then sees and acts in the stop and the erase by what the core and the eraser's add-on already let a free Stand and
 * a witness do. At the end, control that this moved is handed back and the Stand stays summoned.
 *
 * <p>While the holder controls the Stand in a stop that holds him, or an erase near him, the background of the stop or the
 * erase is Requiem's cosmos, for him and for the stopper or the eraser, and for no one else; under an absolute stop (Over
 * Heaven's) it is not, whatever the Stand does.
 */
public final class GerInvasion {
    private static final Logger LOGGER = LogUtils.getLogger();
    // The erase is posted in each tick it runs; it is over when it has not been heard in this tick or the one before.
    private static final long HEARD_TICKS = 1L;
    private static final Map<MinecraftServer, State> STATES = new WeakHashMap<>();

    private GerInvasion() {}

    /** An erase of this eraser runs now, where he stands. */
    public static void eraseHeard(LivingEntity eraser, Vec3 position) {
        if (!(eraser.level() instanceof ServerLevel level)) {
            return;
        }
        state(level.getServer()).erases.put(
                eraser.getUUID(),
                new Heard(
                        GerReach.Point.of(level.dimension(), position),
                        level.getServer().getTickCount()));
    }

    /**
     * Whether the witness has taken his Requiem into this eraser's erase: he controls his own Stand, and it is within
     * Requiem's four chunks of the eraser. Asked on the server and on the client by the eraser's add-on, so it reads
     * nothing but the entities.
     */
    public static boolean invadesErase(Player witness, LivingEntity eraser) {
        return witness != eraser
                && EntityComponentController.getControlTarget(witness) instanceof GerStandEntity stand
                && stand.getUser() == witness
                && stand.isAlive()
                && !stand.isRemoved()
                && GerReach.within(stand, eraser);
    }

    public static void tick(MinecraftServer server) {
        State state = state(server);
        long now = server.getTickCount();
        state.erases.values().removeIf(heard -> now - heard.tick() > HEARD_TICKS);
        Set<UUID> present = new HashSet<>();
        for (ServerLevel level : server.getAllLevels()) {
            for (ServerPlayer user : List.copyOf(level.players())) {
                if (user.isAlive()
                        && !user.isSpectator()
                        && GoldExperienceRequiemAddon.isGerUser(user)) {
                    present.add(user.getUUID());
                    followSafely(server, state, level, user);
                }
            }
        }
        for (UUID gone : List.copyOf(state.sessions.keySet())) {
            if (!present.contains(gone)) {
                finish(server, state, gone);
            }
        }
    }

    /** A player who logs out or changes dimension leaves what he was in: the overlays that were his or for him end. */
    public static void playerLeft(ServerPlayer player) {
        MinecraftServer server = player.server;
        State state = state(server);
        finish(server, state, player.getUUID());
        for (Session session : state.sessions.values()) {
            if (session.recipients.remove(player.getUUID())) {
                hide(server, state, player.getUUID());
            }
        }
    }

    public static void clear(MinecraftServer server) {
        synchronized (STATES) {
            STATES.remove(server);
        }
    }

    /** Who is shown Requiem's cosmos for this holder's invasion now; empty when there is none. */
    public static Set<UUID> overlayRecipients(MinecraftServer server, UUID holder) {
        Session session = state(server).sessions.get(holder);
        return session == null ? Set.of() : Set.copyOf(session.recipients);
    }

    /** Whether the control this holder has was moved to his Stand here and is still to be handed back. */
    public static boolean holdsGivenControl(MinecraftServer server, UUID holder) {
        Session session = state(server).sessions.get(holder);
        return session != null && session.gaveControl;
    }

    // One holder's trouble must neither stop the others nor the server's tick; it is told once for as long as it lasts.
    private static void followSafely(MinecraftServer server, State state, ServerLevel level, ServerPlayer user) {
        try {
            follow(server, state, level, user);
        }
        catch (RuntimeException failure) {
            if (state.failed.add(user.getUUID())) {
                LOGGER.error("Could not follow the Requiem holder {} into the time he is in", user.getGameProfile().getName(), failure);
            }
            return;
        }
        state.failed.remove(user.getUUID());
    }

    private static void follow(MinecraftServer server, State state, ServerLevel level, ServerPlayer user) {
        Session session = state.sessions.computeIfAbsent(user.getUUID(), id -> new Session());
        boolean held = TimeStopState.shouldFreezeOnServer(user);
        GerReach.Point at = GerReach.Point.of(GerReach.reference(user));
        Set<UUID> near = new HashSet<>();
        for (Map.Entry<UUID, Heard> erase : state.erases.entrySet()) {
            if (!erase.getKey().equals(user.getUUID()) && at.within(erase.getValue().point())) {
                near.add(erase.getKey());
            }
        }
        Set<UUID> arrivals = new HashSet<>(near);
        arrivals.removeAll(session.near);
        boolean heldNow = held && !session.held;
        session.held = held;
        session.near = near;
        session.triggered.addAll(arrivals);
        session.triggered.retainAll(state.erases.keySet());
        if (heldNow || !arrivals.isEmpty()) {
            bring(session, level, user, heldNow);
        }

        GerStandEntity controlled = controlled(user);
        if (session.gaveControl) {
            if (controlled == null) {
                session.gaveControl = false;
            }
            else if (!held && session.triggered.isEmpty()) {
                StandEntityManualControlToggle.off(level, controlled, false);
                session.gaveControl = false;
                controlled = null;
            }
        }
        Set<UUID> recipients = controlled != null
                ? recipients(level, user, controlled, held, near)
                : Set.of();
        switchOverlay(server, state, session, recipients);
    }

    private static void bring(Session session, ServerLevel level, ServerPlayer user, boolean stopped) {
        StandPower power = StandPower.get(user);
        if (power == null
                || !power.hasPower()
                || power.getPowerType() != GoldExperienceRequiemAddon.GER_STAND.get()) {
            return;
        }
        GerStandEntity stand = GoldExperienceRequiemAddon.activeStand(user);
        // The summon command toggles: only a Stand that is not out, or is out as arms alone, is called by it.
        if (stand == null && !power.isSummoned()
                || stand != null && stand.isArmsOnlyMode()) {
            power.getPowerType().onUserSummonCommand(user, power);
            stand = GoldExperienceRequiemAddon.activeStand(user);
        }
        if (stand == null || EntityComponentController.getControlTarget(user) == stand) {
            return;
        }
        StandEntityManualControlToggle.on(level, stand);
        if (EntityComponentController.getControlTarget(user) == stand) {
            session.gaveControl = true;
            // the camera jumps to the Stand with no input of his own, so he is told why
            user.displayClientMessage(Component.translatable(stopped
                    ? "geraddon.invasion.taken.stop" : "geraddon.invasion.taken.erase"), true);
        }
    }

    private static GerStandEntity controlled(LivingEntity user) {
        GerStandEntity stand = GoldExperienceRequiemAddon.activeStand(user);
        return stand != null && EntityComponentController.getControlTarget(user) == stand ? stand : null;
    }

    /**
     * The holder, the stoppers of the stops that hold him and the erasers within his four chunks, who see Requiem's cosmos
     * in place of the time they are in. An absolute stop over him or his Stand takes it from all.
     */
    private static Set<UUID> recipients(
            ServerLevel level,
            ServerPlayer user,
            StandEntity stand,
            boolean held,
            Set<UUID> near) {
        boolean invaded = !near.isEmpty();
        Set<UUID> shown = new LinkedHashSet<>();
        if (level.hasData(ModDataAttachmentTypes.TIME_STOP.get())) {
            TimeStopState stops = level.getData(ModDataAttachmentTypes.TIME_STOP.get());
            ChunkPos body = user.chunkPosition();
            ChunkPos hand = stand.chunkPosition();
            for (TimeStopState.Instance stop : stops.getInstances()) {
                if (stop.isActive() && stop.absolute() && (stop.covers(body) || stop.covers(hand))) {
                    return Set.of();
                }
            }
            if (held) {
                for (TimeStopState.Instance stop : stops.getInstances()) {
                    if (!stop.isActive() || stop.absolute() || !stop.covers(body)) {
                        continue;
                    }
                    invaded = true;
                    Entity stopper = stop.userId() >= 0 ? level.getEntity(stop.userId()) : null;
                    if (stopper instanceof ServerPlayer player && shows(user, player)) {
                        shown.add(player.getUUID());
                    }
                }
            }
        }
        if (!invaded) {
            return Set.of();
        }
        for (UUID id : near) {
            if (level.getEntity(id) instanceof ServerPlayer player && shows(user, player)) {
                shown.add(id);
            }
        }
        shown.add(user.getUUID());
        return shown;
    }

    private static boolean shows(ServerPlayer holder, ServerPlayer other) {
        return other != holder && other.isAlive() && !other.isSpectator();
    }

    private static void switchOverlay(MinecraftServer server, State state, Session session, Set<UUID> wanted) {
        for (UUID id : List.copyOf(session.recipients)) {
            if (!wanted.contains(id)) {
                session.recipients.remove(id);
                hide(server, state, id);
            }
        }
        for (UUID id : wanted) {
            if (session.recipients.add(id)) {
                show(server, state, id);
            }
        }
    }

    // A player can be shown the cosmos by several holders' invasions at once (one stopper over two holders): he is told
    // when the first begins and when the last ends.
    private static void show(MinecraftServer server, State state, UUID id) {
        if (state.audience.merge(id, 1, Integer::sum) == 1) {
            ServerPlayer player = player(server, id);
            if (player != null) {
                send(player, true);
            }
        }
    }

    private static void hide(MinecraftServer server, State state, UUID id) {
        Integer shown = state.audience.get(id);
        if (shown == null) {
            return;
        }
        if (shown > 1) {
            state.audience.put(id, shown - 1);
            return;
        }
        state.audience.remove(id);
        ServerPlayer player = player(server, id);
        if (player != null) {
            send(player, false);
        }
    }

    private static void finish(MinecraftServer server, State state, UUID holder) {
        Session session = state.sessions.remove(holder);
        if (session == null) {
            return;
        }
        for (UUID id : session.recipients) {
            hide(server, state, id);
        }
        ServerPlayer user = player(server, holder);
        if (session.gaveControl && user != null) {
            GerStandEntity stand = controlled(user);
            if (stand != null) {
                StandEntityManualControlToggle.off(stand.level(), stand, false);
            }
        }
    }

    private static ServerPlayer player(MinecraftServer server, UUID id) {
        for (ServerLevel level : server.getAllLevels()) {
            if (level.getPlayerByUUID(id) instanceof ServerPlayer player) {
                return player;
            }
        }
        return null;
    }

    private static void send(ServerPlayer player, boolean on) {
        PacketDistributor.sendToPlayer(player, new OverlayPayload(on));
    }

    private static State state(MinecraftServer server) {
        synchronized (STATES) {
            return STATES.computeIfAbsent(server, key -> new State());
        }
    }

    private record Heard(GerReach.Point point, long tick) {}

    private static final class State {
        private final Map<UUID, Session> sessions = new HashMap<>();
        private final Map<UUID, Heard> erases = new HashMap<>();
        private final Set<UUID> failed = new HashSet<>();
        // How many holders' invasions show each player the cosmos.
        private final Map<UUID, Integer> audience = new HashMap<>();
    }

    private static final class Session {
        private boolean held;
        private Set<UUID> near = new HashSet<>();
        // The erasers whose arrival moved control and whose erase still runs.
        private final Set<UUID> triggered = new HashSet<>();
        private boolean gaveControl;
        private final Set<UUID> recipients = new LinkedHashSet<>();
    }
}
