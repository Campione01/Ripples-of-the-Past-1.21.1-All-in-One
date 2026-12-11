package rotp.addons.twoh.blackhole;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;
import rotp.addons.twoh.net.BlackHoleDebrisPayload;
import rotp.addons.twoh.net.BlackHoleDebrisPayload.Body;
import rotp.addons.twoh.net.BlackHoleDebrisPayload.Correction;
import rotp.addons.twoh.net.BlackHoleDebrisPayload.Delta;
import rotp.addons.twoh.net.BlackHoleDebrisPayload.End;
import rotp.addons.twoh.net.BlackHoleDebrisPayload.EndReason;
import rotp.addons.twoh.net.BlackHoleDebrisPayload.HoleView;
import rotp.addons.twoh.net.BlackHoleDebrisPayload.Motion;
import rotp.addons.twoh.net.BlackHoleDebrisPayload.Removal;
import rotp.addons.twoh.net.BlackHoleDebrisPayload.RemovalReason;
import rotp.addons.twoh.net.BlackHoleDebrisPayload.Snapshot;
import rotp.addons.twoh.net.BlackHoleDebrisPayload.Spawn;

final class BlackHoleDebrisTransport {
    private static final double TRACKING_RANGE_SQR = 64 * 64;
    private static final AtomicLong GENERATIONS = new AtomicLong();

    private final long generation = GENERATIONS.incrementAndGet();
    private final BlackHoleDebris debris = new BlackHoleDebris();
    private final Set<ServerPlayer> viewers = new LinkedHashSet<>();
    private final Map<Integer, Spawn> births = new LinkedHashMap<>();
    private final Map<Integer, BlackHoleDebris.Change> changes = new LinkedHashMap<>();
    private long sequence;
    private int terrainHints;
    private boolean frozen;
    private boolean ending;

    int size() {
        return debris.size();
    }

    void spawn(BlackHoleRuntime.ActiveHole state, BlockPos pos, BlockState original, boolean underCap) {
        var born = underCap ? debris.spawn(pos, original, generation, state.terrain.removed(),
                state.hole.age(), state.hole.position(), yaw(state), spin(state), tick(state)) : null;
        if (born == null) {
            terrainHints++;
        } else {
            births.put(born.localId(), spawnRow(state, born));
        }
    }

    void advance(BlackHoleRuntime.ActiveHole state) {
        for (var change : debris.advance(state.level, state.hole.position(), state.captureRadius(), state.hole.age())) {
            changed(state, change);
        }
    }

    void stopForBudget(BlackHoleRuntime.ActiveHole state) {
        for (var fragment : debris.snapshot()) {
            changed(state, new BlackHoleDebris.Change(fragment, BlackHoleDebris.Termination.BUDGET));
        }
        debris.clear();
    }

    private void changed(BlackHoleRuntime.ActiveHole state, BlackHoleDebris.Change change) {
        var row = change.snapshot();
        int id = row.localId();
        if (births.containsKey(id)) {
            if (change.terminal()) {
                births.remove(id);
                terrainHints++;
            } else {
                births.put(id, spawnRow(state, row));
            }
        } else {
            changes.put(id, change);
        }
    }

    void flush(BlackHoleRuntime.ActiveHole state) {
        boolean nowFrozen = state.frozen();
        boolean nowEnding = state.hole.ending();
        if (state.level.dimension().location().toString().length() <= BlackHoleDebrisPayload.MAX_DIMENSION_BYTES) {
            Set<ServerPlayer> current = new LinkedHashSet<>();
            Vec3 centre = state.hole.position();
            for (ServerPlayer player : state.level.players()) {
                if (player.distanceToSqr(centre) <= TRACKING_RANGE_SQR && hasChannel(player)) {
                    current.add(player);
                }
            }
            for (ServerPlayer player : viewers) {
                if (!current.contains(player) && hasChannel(player)) {
                    send(player, packet(state, nowFrozen, nowEnding, new BlackHoleDebrisPayload.Detach()));
                }
            }
            viewers.retainAll(current);
            if (!viewers.isEmpty() && (!births.isEmpty() || !changes.isEmpty() || terrainHints > 0
                    || frozen != nowFrozen || ending != nowEnding)) {
                var delta = packet(state, nowFrozen, nowEnding, delta(state));
                viewers.forEach(player -> send(player, delta));
            }
            current.removeAll(viewers);
            if (!current.isEmpty()) {
                var view = new HoleView(centre, yaw(state), spin(state), state.hole.pullRadius(), state.hole.coreRadius(),
                        (float) state.captureRadius(), (float) BlackHolePhysics.strength(state.hole.age()));
                var snapshot = new Snapshot(view, debris.snapshot().stream().map(fragment -> spawnRow(state, fragment)).toList());
                var payload = packet(state, nowFrozen, nowEnding, snapshot);
                current.forEach(player -> send(player, payload));
                viewers.addAll(current);
            }
        }
        frozen = nowFrozen;
        ending = nowEnding;
        clearChanges();
    }

    void end(BlackHoleRuntime.ActiveHole state, String reason) {
        if (!viewers.isEmpty()) {
            var payload = packet(state, state.frozen(), state.hole.ending(), new End(EndReason.valueOf(reason)));
            for (ServerPlayer player : viewers) {
                if (hasChannel(player)) send(player, payload);
            }
        }
        viewers.clear();
        debris.clear();
        clearChanges();
    }

    private Delta delta(BlackHoleRuntime.ActiveHole state) {
        var corrections = new ArrayList<Correction>();
        var removed = new ArrayList<Removal>();
        for (var entry : changes.values()) {
            var row = entry.snapshot();
            Motion motion = motion(state, row);
            if (entry.terminal()) {
                removed.add(new Removal(row.localId(), RemovalReason.valueOf(entry.termination().name()), motion));
            } else {
                corrections.add(new Correction(row.localId(), motion, row.remaining()));
            }
        }
        return new Delta(List.copyOf(births.values()), corrections, removed, terrainHints);
    }

    private void clearChanges() {
        births.clear();
        changes.clear();
        terrainHints = 0;
    }

    private BlackHoleDebrisPayload packet(BlackHoleRuntime.ActiveHole state, boolean frozen, boolean ending, Body body) {
        return new BlackHoleDebrisPayload(state.level.dimension().location(), state.hole.getId(), generation, sequence++,
                tick(state), state.hole.age(), frozen, ending, body);
    }

    private static Spawn spawnRow(BlackHoleRuntime.ActiveHole state, BlackHoleDebris.Snapshot fragment) {
        return new Spawn(fragment.localId(), fragment.birthTick(), fragment.birthAge(), fragment.state(),
                motion(state, fragment), BlackHoleDebrisPayload.quantizeSize(fragment.size()), fragment.seed(),
                fragment.ttl(), fragment.remaining());
    }

    private static Motion motion(BlackHoleRuntime.ActiveHole state, BlackHoleDebris.Snapshot fragment) {
        return Motion.quantize(fragment.position().subtract(state.hole.position()), fragment.velocity(), fragment.frozen());
    }

    private static long tick(BlackHoleRuntime.ActiveHole state) {
        return Integer.toUnsignedLong(state.level.getServer().getTickCount());
    }

    private static float yaw(BlackHoleRuntime.ActiveHole state) {
        return Float.isFinite(state.hole.getYRot()) ? state.hole.getYRot() : 0;
    }

    private static int spin(BlackHoleRuntime.ActiveHole state) {
        return (state.hole.getId() & 1) == 0 ? 1 : -1;
    }

    private static boolean hasChannel(ServerPlayer player) {
        return player.connection != null && player.connection.getConnection().isConnected()
                && player.connection.hasChannel(BlackHoleDebrisPayload.TYPE);
    }

    private static void send(ServerPlayer player, BlackHoleDebrisPayload payload) {
        PacketDistributor.sendToPlayer(player, payload);
    }
}
