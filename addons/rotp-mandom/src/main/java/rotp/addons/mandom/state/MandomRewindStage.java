package rotp.addons.mandom.state;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;

import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import rotp.addons.mandom.MandomRollbackGate;
import rotp.addons.mandom.state.MandomLevelHistory.WorldSnapshot;
import rotp.addons.mandom.state.MandomRewindPlan.Mutation;
import rotp.addons.mandom.state.MandomRewindPlan.Operation;
import rotp.core.api.history.BlockCopy;
import rotp.core.api.history.BlockRestore;
import rotp.core.api.history.ProofItems;
import rotp.core.api.history.WorldCopies;
import rotp.core.api.time.TimeImmunities;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.subsystems.history.copy.Halves;
import rotp.core.subsystems.history.image.StandProofHistory;
import rotp.core.subsystems.timestop.TimeStopState;

/**
 * Settles what a rewind does. Of the world nothing changes, but players in range have menus of other mods closed: what lies
 * in one is theirs, and nobody could tell afterwards which of its slots hold something.
 *
 * <p>One block or entity that cannot go back is left out and the rest goes on. The whole is refused only where the user,
 * another player or a changed block would have to go back into a chunk that is not loaded.</p>
 */
final class MandomRewindStage {
    private static final double RANGE_SQUARED = (double) MandomRollbackGate.RANGE_BLOCKS * MandomRollbackGate.RANGE_BLOCKS;
    /** The game tells a block that changed to its neighbours, and redstone dust to theirs. */
    private static final int RIM_BLOCKS = 2;
    private static final double RIM_SQUARED = (double) (MandomRollbackGate.RANGE_BLOCKS + RIM_BLOCKS)
            * (MandomRollbackGate.RANGE_BLOCKS + RIM_BLOCKS);

    /** @param result SUCCESS with a plan, else why there is none */
    record Staged(@Nullable MandomRewindPlan plan, MandomRewindService.Result result) {}

    private static final class Refusal extends Exception {
        private static final long serialVersionUID = 1L;
        private final MandomRewindService.Result result;

        private Refusal(MandomRewindService.Result result) {
            super(result.name(), null, false, false);
            this.result = result;
        }
    }

    private final ServerLevel level;
    private final MandomLevelHistory history;
    private final WorldSnapshot world;
    private final LivingEntity user;
    private final TimeImmunities.Rewinder rewinder;
    private final MandomEntitySnapshot userTarget;
    @Nullable private final UUID performer;
    private final Vec3 origin;
    private final Map<UUID, MandomEntitySnapshot> present;
    private final ContinuingStops stops;

    private final List<Mutation> mutations = new ArrayList<>();
    private final Set<UUID> staged = new HashSet<>();
    private final Set<UUID> excluded = new HashSet<>();
    /** By the id they have now or had last, the one under which those who turned since come back. */
    private final Map<UUID, UUID> turnedBack = new HashMap<>();

    private MandomRewindStage(ServerLevel level, MandomLevelHistory history, WorldSnapshot world, LivingEntity user,
            MandomEntitySnapshot userTarget, @Nullable LivingEntity performer, Vec3 origin, AABB region) {
        this.level = level;
        this.history = history;
        this.world = world;
        this.user = user;
        rewinder = new TimeImmunities.Rewinder(MandomRewindService.REWIND_SOURCE, user.getUUID());
        this.userTarget = userTarget;
        this.performer = performer != null ? performer.getUUID() : null;
        this.origin = origin;
        for (ServerPlayer player : List.copyOf(level.players())) {
            if (inRange(player.position())) {
                WorldCopies.closeMenuOfAnotherMod(player);
            }
        }
        // The cast can precede ServerTickEvent.Post, including after a transfer in this same tick.
        present = history.observeCurrent(level, origin);
        stops = ContinuingStops.of(level, world.tick(), region,
                stopper -> TimeImmunities.exemptFromRewind(stopper, world.tick(), rewinder));
    }

    static Staged stage(ServerLevel level, MandomLevelHistory history, WorldSnapshot world, LivingEntity user,
            MandomEntitySnapshot userTarget, @Nullable LivingEntity performer, Vec3 origin, AABB region) {
        try {
            return new Staged(new MandomRewindStage(level, history, world, user, userTarget, performer, origin, region).settle(),
                    MandomRewindService.Result.SUCCESS);
        }
        catch (Refusal refusal) {
            return new Staged(null, refusal.result);
        }
    }

    private MandomRewindPlan settle() throws Refusal {
        Map<BlockPos, BlockCopy> changed = history.blocks.since(world.tick(), pos -> distanceSquared(pos) <= RIM_SQUARED);
        Map<BlockPos, BlockCopy> returning = new LinkedHashMap<>();
        List<BlockCopy> loaded = new ArrayList<>();
        changed.forEach((pos, before) -> {
            if (distanceSquared(pos) <= RANGE_SQUARED && !isExempt(pos)) {
                returning.put(pos, before);
                if (level.isLoaded(pos)) {
                    loaded.add(before);
                }
            }
        });
        Set<BlockPos> kept = new HashSet<>();
        loaded.forEach(before -> kept.add(before.pos()));
        WorldCopies.returnable(level, loaded, ProofItems.STAY).forEach(before -> kept.remove(before.pos()));
        returning.keySet().removeAll(kept);

        List<Entity> entities = new ArrayList<>();
        level.getAllEntities().forEach(entities::add);
        for (Entity entity : entities) {
            if (MandomEntitySnapshot.isTracked(entity) && inRange(entity.position())) {
                stage(entity);
            }
        }
        for (MandomEntitySnapshot then : history.endedSince(world.tick())) {
            if (then.kind() != MandomEntitySnapshot.Kind.PLAYER && inRange(then.position())
                    && level.getEntity(then.uuid()) == null && !staged.contains(then.uuid())) {
                if (history.turns.goesOnAsAnother(then.uuid())) {
                    excluded.add(then.uuid());
                }
                else if (stageEnded(then) && !history.turns.last(then.uuid()).equals(then.uuid())) {
                    turnedBack.put(history.turns.last(then.uuid()), then.uuid());
                }
            }
        }

        Set<Object> retained = retained(returning, kept);
        turnedBack.entrySet().removeIf(turn -> {
            // neither goes back, see MandomRewindService.turned
            boolean stays = retained.contains(turn.getKey());
            if (stays) {
                excluded.addAll(List.of(turn.getKey(), turn.getValue()));
            }
            return stays;
        });
        returning.keySet().removeAll(retained);
        returning.keySet().removeAll(kept);
        BlockRestore blocks = WorldCopies.prepareBlocks(level, returning.values(), ProofItems.STAY);
        if (!blocks.ready()) {
            throw new Refusal(MandomRewindService.Result.UNLOADED_TARGET);
        }
        Set<BlockPos> rim = new HashSet<>(changed.keySet());
        rim.removeAll(returning.keySet());
        return new MandomRewindPlan(world.tick(), world.dayTime(), blocks, List.copyOf(returning.keySet()), Set.copyOf(rim),
                withoutRetained(retained), Set.copyOf(excluded), Set.copyOf(retained), Map.copyOf(turnedBack));
    }

    /**
     * Who keeps what they hold now, because something went from or to them that leaves this rewind's reach.
     *
     * @param kept blocks that do not go back; gets the other halves of those that keep what they hold
     */
    private Set<Object> retained(Map<BlockPos, BlockCopy> returning, Set<BlockPos> kept) {
        Set<Object> retained;
        boolean torn;
        do {
            retained = history.transfers.retained(world.tick(), endpoint -> endpoint instanceof BlockPos pos
                    ? distanceSquared(pos) <= RANGE_SQUARED && level.isLoaded(pos) && !kept.contains(pos) && !isExempt(pos)
                    : takesPart((UUID) endpoint));
            torn = false;
            for (Object holder : retained) {
                if (holder instanceof BlockPos pos && level.isLoaded(pos)) {
                    BlockCopy then = returning.get(pos);
                    torn |= keepOtherHalf(pos, level.getBlockState(pos), returning, kept)
                            | then != null && keepOtherHalf(pos, then.state(), returning, kept);
                }
            }
        }
        while (torn);
        return retained;
    }

    /** @return whether that half is one more that does not go back */
    private boolean keepOtherHalf(BlockPos pos, BlockState state, Map<BlockPos, BlockCopy> returning, Set<BlockPos> kept) {
        BlockPos half = Halves.other(pos, state);
        BlockCopy then = half != null ? returning.get(half) : null;
        // two chests side by side hold their things apart, only their shapes belong together
        return then != null && level.isLoaded(half) && then.state() != level.getBlockState(half) && kept.add(half);
    }

    private double distanceSquared(BlockPos pos) {
        return pos.distToCenterSqr(origin.x, origin.y, origin.z);
    }

    private boolean inRange(Vec3 position) {
        return position.distanceToSqr(origin) <= RANGE_SQUARED;
    }

    private boolean isExempt(BlockPos pos) {
        return TimeImmunities.exemptFromRewind(level, pos, world.tick(), rewinder);
    }

    // ---- entities

    private void stage(Entity entity) throws Refusal {
        UUID uuid = entity.getUUID();
        boolean isUser = entity == user;
        MandomEntitySnapshot now = present.get(uuid);
        MandomEntitySnapshot target = history.entityAt(uuid, world.tick());
        if (isUser && now != null) {
            target = userTarget.withCargo(target != null ? target : now);
        }
        if (now == null || target == null && history.isUntaken(uuid)) {
            leave(uuid, isUser, MandomRewindService.Result.UNSAFE_HISTORY);
            return;
        }
        if (StandProofHistory.isItself(entity) || target != null && target.wasItself(level.registryAccess())
                || TimeImmunities.exemptFromRewind(entity, isUser ? target.tick() : world.tick(), rewinder)) {
            excluded.add(uuid);
            return;
        }
        if (stops.holds(entity, target == null)) {
            return;
        }
        if (target == null) {
            if (!(entity instanceof Player) && !uuid.equals(performer)) {
                UUID before = history.turns.at(uuid, world.tick());
                MandomEntitySnapshot then = before.equals(uuid) ? null : history.entityAt(before, world.tick());
                if (then != null) {
                    if (!stageEnded(then)) {
                        // it cannot be again what it was, so it stays what it is
                        excluded.add(uuid);
                        return;
                    }
                    turnedBack.put(uuid, before);
                }
                mutations.add(Mutation.remove(entity, now));
                staged.add(uuid);
            }
            return;
        }
        if (!target.typeId().equals(now.typeId())) {
            leave(uuid, isUser, MandomRewindService.Result.UNSAFE_HISTORY);
            return;
        }
        if (!isReachable(target)) {
            leave(uuid, entity instanceof Player || isUser, MandomRewindService.Result.UNLOADED_TARGET);
            return;
        }
        if (!now.isAsIn(target)) {
            mutations.add(Mutation.restore(entity, now, target));
        }
        staged.add(uuid);
    }

    private void leave(UUID uuid, boolean refuse, MandomRewindService.Result why) throws Refusal {
        if (refuse) {
            throw new Refusal(why);
        }
        excluded.add(uuid);
    }

    /** @return whether it comes back */
    private boolean stageEnded(MandomEntitySnapshot then) {
        if (then.kind() == MandomEntitySnapshot.Kind.STAND) {
            // without its user's call it would go at once, and drop a second time what it held
            return false;
        }
        UUID uuid = then.uuid();
        if (then.wasItself(level.registryAccess())
                || TimeImmunities.exemptFromRewind(level, uuid, world.tick(), rewinder)
                || !isReachable(then) || !canComeBack(then)) {
            excluded.add(uuid);
            return false;
        }
        mutations.add(Mutation.recreate(then));
        staged.add(uuid);
        return true;
    }

    private boolean isReachable(MandomEntitySnapshot target) {
        BlockPos position = target.blockPosition();
        return level.isLoaded(position) && level.getWorldBorder().isWithinBounds(position);
    }

    private boolean canComeBack(MandomEntitySnapshot then) {
        if (then.copy() != null) {
            return WorldCopies.findEntity(level.getServer(), then.copy()) == null && WorldCopies.canMake(level, then.copy());
        }
        ResourceLocation type = ResourceLocation.tryParse(then.typeId());
        return type != null && BuiltInRegistries.ENTITY_TYPE.containsKey(type) && then.tag().contains("id", Tag.TAG_STRING);
    }

    /** Whether an entity's side of a transfer goes back. */
    private boolean takesPart(UUID uuid) {
        if (staged.contains(uuid)) {
            return true;
        }
        // A stack may have existed only between the two endpoints (e.g. toss and pickup).
        return level.getEntity(uuid) == null && history.entityAt(uuid, world.tick()) == null && !excluded.contains(uuid)
                && !TimeImmunities.exemptFromRewind(level, uuid, world.tick(), rewinder);
    }

    /** What left the reach stays gone from here: its holder keeps what it holds now, and a living one's body goes back. */
    private List<Mutation> withoutRetained(Set<Object> retained) {
        List<Mutation> left = new ArrayList<>();
        for (Mutation mutation : mutations) {
            if (!retained.contains(mutation.uuid())) {
                left.add(mutation);
            }
            else if (mutation.operation() == Operation.RESTORE && mutation.live() instanceof LivingEntity) {
                MandomEntitySnapshot target = mutation.target().withCargo(mutation.present());
                if (target != mutation.present()) {
                    left.add(Mutation.restore(mutation.live(), mutation.present(), target));
                }
            }
        }
        left.sort(Comparator.comparing(mutation -> mutation.uuid().toString()));
        return List.copyOf(left);
    }

    /**
     * The time stops a rewind to this point in this region leaves running (rule G1 ends the others): what they hold
     * stays as it is. Asks the core's TimeStopState.endsOnRewind, the rule it applies when the rewind's event is posted.
     */
    private record ContinuingStops(@Nullable TimeStopState state, List<TimeStopState.Instance> instances) {
        private static ContinuingStops of(ServerLevel level, long point, AABB region, Predicate<Entity> spared) {
            if (!level.hasData(ModDataAttachmentTypes.TIME_STOP.get())) {
                return new ContinuingStops(null, List.of());
            }
            TimeStopState state = level.getData(ModDataAttachmentTypes.TIME_STOP.get());
            return new ContinuingStops(state, state.getInstances().stream()
                    .filter(instance -> instance.isActive() && !state.endsOnRewind(instance, point, region, spared))
                    .toList());
        }

        // Frozen in a stop that goes on, or inside one with no sample of its own (unsampled because time stopped).
        private boolean holds(Entity entity, boolean unsampled) {
            ChunkPos chunk = new ChunkPos(entity.blockPosition());
            return instances.stream().anyMatch(instance -> instance.covers(chunk))
                    && (unsampled || state.shouldFreeze(entity));
        }
    }
}
