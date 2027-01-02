package rotp.addons.ger.state;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;

import javax.annotation.Nullable;

import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.subsystems.timestop.TimeStopState;

import rotp.addons.ger.state.GerRtzTimeStopPolicy.GenerationTracker;
import rotp.addons.ger.state.GerRtzTimeStopPolicy.InstanceKey;
import rotp.addons.ger.state.GerRtzTimeStopPolicy.InstanceRegion;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ChunkPos;

/** Stopped time and Return to Zero: which stops ran at a mark, and which of them a rewind ends. */
final class GerRtzTimeStops {
    private GerRtzTimeStops() {}

    static void timeStopAdded(
            ServerLevel level,
            TimeStopState.Instance instance) {
        if (!instance.isActive()) {
            return;
        }
        registerTimeStopAdded(
                GerRtzHistory.of(level.getServer()), level, instance);
    }

    static void timeStopRemoved(
            ServerLevel level,
            TimeStopState.Instance instance) {
        GerRtzHistory history = GerRtzHistory.of(level.getServer());
        boolean replacementActive = level.hasData(
                        ModDataAttachmentTypes.TIME_STOP.get())
                && level.getData(ModDataAttachmentTypes.TIME_STOP.get())
                        .getInstance(instance.id())
                        .isPresent();
        GenerationTracker<TimeStopState.Instance> active =
                history.activeTimeStops.get(level.dimension());
        if (active == null) {
            return;
        }
        active.removed(instance.id(), replacementActive);
        if (active.isEmpty()) {
            history.activeTimeStops.remove(level.dimension());
        }
    }

    /** @param beginning one that runs already but counts as begun after the mark; null for none */
    static Set<InstanceKey> captureTimeStopInstances(
            ServerLevel level,
            GerRtzHistory history,
            @Nullable TimeStopState.Instance beginning) {
        if (!level.hasData(
                ModDataAttachmentTypes.TIME_STOP.get())) {
            return Set.of();
        }
        TimeStopState state = level.getData(
                ModDataAttachmentTypes.TIME_STOP.get());
        Set<InstanceKey> instances = new HashSet<>();
        for (TimeStopState.Instance instance :
                state.getInstances()) {
            if (instance.isActive() && (beginning == null || instance.id() != beginning.id())) {
                instances.add(ensureTimeStopGeneration(
                        history, level, instance));
            }
        }
        return Set.copyOf(instances);
    }

    static void terminatePostMarkTimeStops(
            GerRtzHistory history,
            ServerLevel level,
            GerRtzMark mark,
            Set<Integer> reachedStops) {
        if (!level.hasData(
                ModDataAttachmentTypes.TIME_STOP.get())) {
            return;
        }
        TimeStopState state = level.getData(
                ModDataAttachmentTypes.TIME_STOP.get());
        List<InstanceRegion> currentInstances = new ArrayList<>();
        for (TimeStopState.Instance instance :
                state.getInstances()) {
            if (instance.isActive() && !instance.absolute()
                    && reachedStops.contains(instance.id())) {
                currentInstances.add(instanceRegion(
                        history, level, instance));
            }
        }
        GerRtzTimeStopPolicy.terminatePostMarkInstances(
                mark.timeStopInstances(),
                mark.centerChunkX(),
                mark.centerChunkZ(),
                mark.chunkRadius(),
                currentInstances,
                state::removeInstance);
    }

    // Owner Q9: a Return to Zero that goes off frees its frozen owner, past rule
    // G1, whatever the age of the stop that holds him and its place to the mark.
    // The owner, R773: only a stop whose stopper is within Requiem's four chunks.
    static void terminateTimeStopsHolding(
            ServerLevel level,
            ServerPlayer owner,
            Set<Integer> reachedStops) {
        if (!TimeStopState.shouldFreezeOnServer(owner)) {
            return;
        }
        TimeStopState state = level.getData(
                ModDataAttachmentTypes.TIME_STOP.get());
        ChunkPos ownerChunk = new ChunkPos(owner.blockPosition());
        for (TimeStopState.Instance instance :
                List.copyOf(state.getInstances())) {
            if (instance.isActive() && !instance.absolute() && instance.covers(ownerChunk)
                    && reachedStops.contains(instance.id())) {
                state.removeInstance(instance.id());
            }
        }
    }

    /**
     * What Requiem's four chunks take of the times that run in the level, as they stand before the rewind: the ordinary
     * stops whose stopper is within them, the stoppers and the erasers who are not (the rewind leaves their stops and
     * erases alone). A stop with no stopper to be found (held without a user, or his entity is gone) is taken, as it was
     * before the reach counted; an eraser who cannot be found is beyond it, and so is anyone exempt from the rewind.
     */
    record ReachedTimes(
            Set<Integer> stops,
            Set<UUID> farStoppers,
            Set<UUID> farErasers) {}

    static ReachedTimes reachedTimes(
            ServerLevel level,
            GerReach.Point reach,
            Set<UUID> erasing,
            Predicate<Entity> exempt) {
        Set<Integer> stops = new HashSet<>();
        Set<UUID> farStoppers = new HashSet<>();
        if (level.hasData(ModDataAttachmentTypes.TIME_STOP.get())) {
            for (TimeStopState.Instance instance :
                    level.getData(ModDataAttachmentTypes.TIME_STOP.get())
                            .getInstances()) {
                if (!instance.isActive() || instance.absolute()) {
                    continue;
                }
                Entity stopper = instance.userId() >= 0
                        ? level.getEntity(instance.userId())
                        : null;
                if (stopper == null
                        || !exempt.test(stopper) && reach.within(GerReach.Point.of(stopper))) {
                    stops.add(instance.id());
                }
                else {
                    farStoppers.add(stopper.getUUID());
                }
            }
        }
        Set<UUID> farErasers = new HashSet<>();
        for (UUID id : erasing) {
            Entity eraser = level.getEntity(id);
            if (eraser == null
                    || exempt.test(eraser)
                    || !reach.within(GerReach.Point.of(eraser))) {
                farErasers.add(id);
            }
        }
        return new ReachedTimes(
                Set.copyOf(stops),
                Set.copyOf(farStoppers),
                Set.copyOf(farErasers));
    }

    private static InstanceRegion instanceRegion(
            GerRtzHistory history,
            ServerLevel level,
            TimeStopState.Instance instance) {
        return new InstanceRegion(
                ensureTimeStopGeneration(
                        history, level, instance),
                instance.centerPos().x,
                instance.centerPos().z,
                instance.chunkRange());
    }

    // Added is the generation authority. The awaiting flag prevents a mark
    // captured in the same event stack from incrementing that generation.
    private static InstanceKey registerTimeStopAdded(
            GerRtzHistory history,
            ServerLevel level,
            TimeStopState.Instance instance) {
        GenerationTracker<TimeStopState.Instance> active =
                history.activeTimeStops.computeIfAbsent(
                        level.dimension(),
                        ignored -> new GenerationTracker<>());
        return active.added(instance.id(), instance);
    }

    private static InstanceKey ensureTimeStopGeneration(
            GerRtzHistory history,
            ServerLevel level,
            TimeStopState.Instance instance) {
        GenerationTracker<TimeStopState.Instance> active =
                history.activeTimeStops.computeIfAbsent(
                        level.dimension(),
                        ignored -> new GenerationTracker<>());
        return active.observe(instance.id(), instance);
    }
}
