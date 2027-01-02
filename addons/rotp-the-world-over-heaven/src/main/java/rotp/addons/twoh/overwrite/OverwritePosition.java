package rotp.addons.twoh.overwrite;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.LongFunction;
import javax.annotation.Nullable;

import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.vehicle.VehicleEntity;
import net.minecraft.world.level.portal.DimensionTransition;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import rotp.addons.twoh.StandProof;
import rotp.addons.twoh.TwohConfig;
import rotp.addons.twoh.TwohRealm;
import rotp.addons.twoh.net.PositionEchoPayloads.Trace;
import rotp.addons.twoh.overwrite.OverwriteOperationDefinition.Handler;
import rotp.addons.twoh.overwrite.OverwriteOperationDefinition.Target;
import rotp.addons.twoh.overwrite.PositionLanding.Safety;
import rotp.addons.twoh.overwrite.limits.TwohCorpseLimits;
import rotp.addons.twoh.overwrite.limits.TwohCorpseLimits.Limits;
import rotp.addons.twoh.overwrite.limits.TwohCorpseLimits.Params;
import rotp.addons.twoh.overwrite.position.PositionInput;
import rotp.addons.twoh.realm.RealmArrivalChunks;
import rotp.addons.twoh.realm.RealmService;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;

import static rotp.addons.twoh.TheWorldOverHeavenAddon.id;

public final class OverwritePosition {
    private static final TagKey<EntityType<?>> IMMUNE = TagKey.create(Registries.ENTITY_TYPE, id("overwrite/immune"));
    private static final String RETURN_POINTS = "rotp_twoh:return_points";
    private static final double EPSILON = 1.0E-7;

    private OverwritePosition() {}

    public enum Status {
        OK, WRONG_TARGET, DISABLED, NO_PERMISSION, PVP_OFF, IMMUNE, PROTECTED, CORPSE_PART_REQUIRED, OUT_OF_REACH, LIMIT_REACHED, SPECIAL,
        POSITION_UNSAFE, POSITION_RETURN_LOCKED, POSITION_HISTORY_UNAVAILABLE, POSITION_RETURN_POINT_UNAVAILABLE
    }

    public record Check(Status status, @Nullable Plan plan) {}

    /** How a target goes: moved, sent away, or sent away into the air, from where it falls. */
    public enum Way { MOVED, SENT, DROPPED }

    /** Use the ordinary target, realm and config factors with this per-target base and position factor. */
    public record Charge(Entity target, double baseCost, double factor, Way way) {
        private Charge(Entity target, double baseCost, double factor) {
            this(target, baseCost, factor, Way.MOVED);
        }
    }

    public record Applied(boolean changed, List<Entity> targets, boolean unsafe) {
        private static final Applied REFUSED = new Applied(false, List.of());
        private static final Applied UNSAFE = new Applied(false, List.of(), true);
        private static final Applied SAVED = new Applied(true, List.of());

        public Applied {
            targets = List.copyOf(targets);
        }

        private Applied(boolean changed, List<Entity> targets) {
            this(changed, targets, false);
        }
    }

    /** {@code session} is the Heaven whose price was paid: what stays written ends with it. */
    private interface Effect {
        Applied apply(long paid, @Nullable UUID session);
    }

    public static final class Plan {
        private final List<Charge> charges;
        private final Effect effect;

        private Plan(List<Charge> charges, Effect effect) {
            this.charges = List.copyOf(charges);
            this.effect = effect;
        }

        public List<Charge> charges() {
            return charges;
        }
    }

    public record SavedPoint(int slot, ResourceLocation dimension, Vec3 position) {}

    private record Move(Entity target, ServerLevel source, ServerLevel level, Vec3 destination, float yaw, float pitch, Vec3 velocity,
                        int returnBlockTicks, boolean allowMidair) {}

    /**
     * The caller resolves and authorizes selected marks, contact or tracking rows before calling.
     * Replan on release with the current target identities and corpse parts, then apply on the server thread.
     */
    public static Check plan(ServerPlayer author, OverwriteOperationDefinition operation, List<? extends Entity> targets,
            PositionInput input) {
        return plan(author, operation, targets, input, TwohCorpseLimits.limitsFor(author, operation.id()));
    }

    static Check plan(ServerPlayer author, OverwriteOperationDefinition operation, List<? extends Entity> targets,
            PositionInput input, Limits limits) {
        if (!TwohConfig.enabled() || !author.isAlive() || !operation.enabled() || operation.handler() != Handler.POSITION
                || disabledDimension(author.serverLevel())
                || TwohConfig.value(TwohConfig.DISABLED_OPERATIONS).contains(operation.id().toString())
                || TwohConfig.value(TwohConfig.DISABLED_OPERATIONS).contains("#" + operation.group())) {
            return fail(Status.DISABLED);
        }
        int markLimit = TwohConfig.maxEntityMarks();
        if (input == null || targets.isEmpty() || markLimit >= 0 && targets.size() > (long) markLimit + 1) {
            return fail(Status.WRONG_TARGET);
        }
        var unique = new HashSet<UUID>();
        for (Entity target : targets) {
            Status status = targetStatus(author, operation, target);
            if (status != Status.OK) {
                return fail(status);
            }
            if (!unique.add(target.getUUID())) {
                return fail(Status.WRONG_TARGET);
            }
            if (!operation.defaultOption().equals("pull") && OverwriteMarks.isTrace(author, target.getUUID())) {
                return fail(Status.WRONG_TARGET);
            }
        }
        return switch (operation.defaultOption()) {
            case "pull" -> pull(author, operation, targets, input, limits);
            case "swap" -> swap(author, operation, targets, input, limits);
            case "banish" -> banish(author, operation, targets, input, limits);
            case "recall" -> recall(author, operation, targets, input, limits);
            case "anchor" -> anchor(author, operation, targets, input, limits);
            case "rewind" -> rewind(author, operation, targets, input, limits);
            case "momentum" -> momentum(author, operation, targets, input, limits);
            default -> fail(Status.WRONG_TARGET);
        };
    }

    public static Applied apply(Plan plan, long soulsPaid) {
        return apply(plan, soulsPaid, null);
    }

    public static Applied apply(Plan plan, long soulsPaid, @Nullable UUID session) {
        return soulsPaid < 0 ? Applied.REFUSED : plan.effect.apply(soulsPaid, session);
    }

    private static Status targetStatus(ServerPlayer author, OverwriteOperationDefinition op, @Nullable Entity target) {
        if (target == null || target instanceof StandEntity || !target.isAlive() || target.isRemoved()
                || target.isSpectator() || !(target.level() instanceof ServerLevel level)
                || level.getServer() != author.server || !level.hasChunkAt(target.blockPosition())) {
            return Status.WRONG_TARGET;
        }
        if (disabledDimension(level)) {
            return Status.DISABLED;
        }
        if (target.getType().is(IMMUNE)) {
            return Status.IMMUNE;
        }
        if (HostileWrites.hasWholeCorpse(author, target)) {
            return Status.PROTECTED;
        }
        var kind = switch (target) {
            case Player player -> player == author ? Target.SELF : Target.PLAYER;
            case LivingEntity ignored -> Target.MOB;
            case ItemEntity ignored -> Target.ITEM_ENTITY;
            case VehicleEntity ignored -> Target.OBJECT;
            default -> null;
        };
        var stand = target instanceof LivingEntity living ? StandPower.get(living) : null;
        if (kind == null || !OverwriteAvailability.matchesTarget(op,
                new OverwriteAvailability.Facts(kind, stand != null && stand.hasPower(), false, true,
                        OverwriteAvailability.Code.OK))) {
            return Status.WRONG_TARGET;
        }
        if (target.isVehicle() && switch (op.defaultOption()) {
            case "pull", "swap", "banish", "recall", "rewind" -> true;
            default -> false;
        }) {
            return Status.NO_PERMISSION;
        }
        if (target instanceof ServerPlayer player) {
            Set<String> disabled = TwohConfig.disabledOperationsOnPlayers();
            if (disabled.contains(op.id().toString()) || disabled.contains("#" + op.group())) {
                return Status.DISABLED;
            }
            if (!op.isBeneficial(op.defaultMagnitude(), op.defaultOption()) && !HostileWrites.allowed(author, player)) {
                return TwohConfig.overwriteHostileOnPlayers() ? Status.PVP_OFF : Status.DISABLED;
            }
        }
        if (target != author && target.level() == author.level()) {
            double reach = TwohConfig.value(TwohConfig.MARK_OVERWRITE_MAX_DISTANCE);
            if (reach > 0 && target.distanceToSqr(author) > reach * reach) {
                return Status.OUT_OF_REACH;
            }
        }
        return Status.OK;
    }

    private static Check pull(ServerPlayer author, OverwriteOperationDefinition op, List<? extends Entity> targets,
            PositionInput input, Limits limits) {
        if (!(input instanceof PositionInput.Default) || targets.contains(author)) {
            return fail(Status.WRONG_TARGET);
        }
        if (targets.size() > 1 && !pullAllowed(author, op, limits, "multiple_targets", targets.size())) {
            return fail(Status.CORPSE_PART_REQUIRED);
        }
        ServerLevel level = author.serverLevel();
        Vec3 origin = author.position().add(Vec3.directionFromRotation(0, author.getYRot()).scale(2));
        var moves = new ArrayList<Move>();
        var charges = new ArrayList<Charge>();
        var occupied = new ArrayList<AABB>();
        for (Entity target : targets) {
            boolean across = target.level() != level;
            boolean trace = OverwriteMarks.isTrace(author, target.getUUID());
            if ((across || trace) && (!op.id().equals(id("pos_pull"))
                    || OverwriteMarks.resolveTrace(author, target.getUUID()) != target)) {
                return fail(Status.WRONG_TARGET);
            }
            if (trace && !pullAllowed(author, op, limits, "cross_dimension", targets.size())) {
                return fail(Status.CORPSE_PART_REQUIRED);
            }
            if (across && StandProof.carriesProtected(target)) {
                return fail(Status.SPECIAL);
            }
            if (across && !target.canChangeDimensions(target.level(), level)) {
                return fail(Status.NO_PERMISSION);
            }
            AABB bounds = PositionLanding.bounds(target);
            Vec3 point = PositionLanding.find(level, origin, bounds, target, null, occupied);
            if (point == null) {
                return fail(Status.POSITION_UNSAFE);
            }
            if (!PositionRestrictions.canTeleport(target, level.dimension(), point)) {
                return fail(Status.POSITION_RETURN_LOCKED);
            }
            if (across && level.dimension().equals(TwohRealm.DIMENSION)
                    && !RealmService.canAdmitSummonedTrace(author, (LivingEntity) target, point)) {
                return fail(Status.NO_PERMISSION);
            }
            moves.add(move(target, level, point, Vec3.ZERO, 0, false));
            charges.add(new Charge(target, baseCost(op, target, limits), trace ? 2 : 1));
            occupied.add(bounds.move(point));
        }
        return approve(charges, paid -> applyMoves(moves, author));
    }

    private static boolean pullAllowed(ServerPlayer author, OverwriteOperationDefinition op, Limits limits,
            String variant, int count) {
        var decision = TwohCorpseLimits.check(author, op, new Params(op.defaultMagnitude(), variant, count));
        return limits.enabled(variant) && decision.status() != TwohCorpseLimits.Status.DENY
                && decision.params().targetCount() == count;
    }

    private static Check swap(ServerPlayer author, OverwriteOperationDefinition op, List<? extends Entity> targets,
            PositionInput input, Limits limits) {
        if (!(input instanceof PositionInput.Default) || targets.contains(author) || targets.size() > 2
                || !inAuthorLevel(author, targets)) {
            return fail(Status.WRONG_TARGET);
        }
        if (targets.size() == 2 && !limits.enabled("marked_pair")) {
            return fail(Status.CORPSE_PART_REQUIRED);
        }
        Entity first = targets.getFirst();
        Entity second = targets.size() == 2 ? targets.getLast() : author;
        var level = author.serverLevel();
        var firstBounds = PositionLanding.bounds(first);
        var secondBounds = PositionLanding.bounds(second);
        var firstPoint = PositionLanding.find(level, second.position(), firstBounds, first, second, List.of());
        if (firstPoint == null) {
            return fail(Status.POSITION_UNSAFE);
        }
        var secondPoint = PositionLanding.find(level, first.position(), secondBounds, second, first,
                List.of(firstBounds.move(firstPoint)));
        if (secondPoint == null) {
            return fail(Status.POSITION_UNSAFE);
        }
        if (!PositionRestrictions.canTeleport(first, level.dimension(), firstPoint)
                || !PositionRestrictions.canTeleport(second, level.dimension(), secondPoint)) {
            return fail(Status.POSITION_RETURN_LOCKED);
        }
        var firstMove = move(first, level, firstPoint, Vec3.ZERO, 0, false);
        var secondMove = move(second, level, secondPoint, Vec3.ZERO, 0, false);
        return approve(targets.stream().map(target -> charge(op, target, 1)).toList(),
                paid -> applySwap(firstMove, secondMove));
    }

    private static Check banish(ServerPlayer author, OverwriteOperationDefinition op, List<? extends Entity> targets,
            PositionInput input, Limits limits) {
        if (targets.contains(author) || !inAuthorLevel(author, targets)) {
            return fail(Status.WRONG_TARGET);
        }
        if (targets.size() > 1 && !limits.enabled("multiple_targets")) {
            return fail(Status.CORPSE_PART_REQUIRED);
        }
        ServerLevel level;
        Vec3 origin;
        if (input instanceof PositionInput.Coordinates coordinates && coordinates.dimension() != null) {
            if (recallCloses(author.level().dimension().location(), coordinates.dimension())) {
                return fail(Status.NO_PERMISSION);
            }
            level = author.server.getLevel(ResourceKey.create(Registries.DIMENSION, coordinates.dimension()));
            origin = coordinates.position();
        } else if (input instanceof PositionInput.Crosshair) {
            level = author.serverLevel();
            var power = StandPower.get(author);
            var stand = power == null ? null : power.getSummonedStandEntity();
            origin = PositionLanding.crosshair(level, stand != null && stand.level() == level
                    && stand.isManuallyControlled() ? stand : author);
        } else {
            return fail(Status.WRONG_TARGET);
        }
        if (level == null || origin == null || !PositionLanding.finite(origin)) {
            return fail(Status.POSITION_UNSAFE);
        }
        boolean across = level != author.serverLevel();
        if (across && !limits.enabled("cross_dimension")) {
            return fail(Status.CORPSE_PART_REQUIRED);
        }
        if (disabledDimension(level)) {
            return fail(Status.DISABLED);
        }
        var moves = new ArrayList<Move>();
        var charges = new ArrayList<Charge>();
        var occupied = new ArrayList<AABB>();
        boolean allowMidair = limits.enabled("midair");
        int returnTicks = (int) limits.number("return_block_ticks", 0);
        for (Entity target : targets) {
            if (across && StandProof.carriesProtected(target)) {
                return fail(Status.SPECIAL);
            }
            if (across && !target.canChangeDimensions(target.level(), level)) {
                return fail(Status.NO_PERMISSION);
            }
            AABB bounds = PositionLanding.bounds(target);
            Vec3 point = origin;
            Safety safety = PositionLanding.safety(level, point, bounds, target, null, occupied);
            if (!occupied.isEmpty() && safety == Safety.UNSAFE) {
                point = PositionLanding.beside(level, origin, bounds, target, occupied, allowMidair);
                if (point != null) {
                    safety = PositionLanding.safety(level, point, bounds, target, null, occupied);
                }
            }
            if (point == null || safety == Safety.UNSAFE) {
                return fail(Status.POSITION_UNSAFE);
            }
            if (safety == Safety.MIDAIR && !allowMidair) {
                return fail(Status.CORPSE_PART_REQUIRED);
            }
            if (!PositionRestrictions.canTeleport(target, level.dimension(), point)) {
                return fail(Status.POSITION_RETURN_LOCKED);
            }
            moves.add(move(target, level, point, Vec3.ZERO, returnTicks, allowMidair));
            charges.add(new Charge(target, baseCost(op, target, limits),
                    banishFactor(target.position().distanceTo(point), across), safety == Safety.MIDAIR ? Way.DROPPED : Way.SENT));
            occupied.add(bounds.move(point));
        }
        return approve(charges, paid -> applyMoves(moves));
    }

    /** Counted in steps of 64 blocks: whoever walks on while the price is shown is sent away at that price. */
    static double banishFactor(double distance, boolean across) {
        return Math.min(8, 1 + Math.floor(distance / 64) / 4) * (across ? 2 : 1);
    }

    private static Check recall(ServerPlayer author, OverwriteOperationDefinition op, List<? extends Entity> targets,
            PositionInput input, Limits limits) {
        if (!(input instanceof PositionInput.ReturnPoint point) || targets.size() != 1 || point.slot() < 0
                || !inAuthorLevel(author, targets)) {
            return fail(Status.WRONG_TARGET);
        }
        Entity target = targets.getFirst();
        if (point.slot() >= returnSlots(limits) || (target != author && !limits.enabled("marked_target"))) {
            return fail(Status.CORPSE_PART_REQUIRED);
        }
        if (point.save()) {
            if (target != author) {
                return fail(Status.WRONG_TARGET);
            }
            return approve(List.of(), paid -> {
                savePoint(author, point.slot());
                return Applied.SAVED;
            });
        }
        SavedPoint saved = savedPoint(author, point.slot());
        if (saved == null) {
            return fail(Status.POSITION_RETURN_POINT_UNAVAILABLE);
        }
        var here = author.level().dimension().location();
        if (recallCloses(here, saved.dimension())) {
            return fail(Status.NO_PERMISSION);
        }
        boolean across = !here.equals(saved.dimension());
        if (across && !limits.enabled("cross_dimension")) {
            return fail(Status.CORPSE_PART_REQUIRED);
        }
        ServerLevel level = across ? author.server.getLevel(ResourceKey.create(Registries.DIMENSION, saved.dimension()))
                : author.serverLevel();
        if (level == null) {
            return fail(Status.POSITION_RETURN_POINT_UNAVAILABLE);
        }
        if (disabledDimension(level)) {
            return fail(Status.DISABLED);
        }
        if (across) {
            if (target != author && StandProof.carriesProtected(target)) {
                return fail(Status.SPECIAL);
            }
            if (!target.canChangeDimensions(target.level(), level)) {
                return fail(Status.NO_PERMISSION);
            }
        } else {
            double range = limits.number("same_dimension_range", 256);
            if (saved.position().distanceToSqr(target.position()) > range * range) {
                return fail(Status.OUT_OF_REACH);
            }
        }
        var move = move(target, level, saved.position(), Vec3.ZERO, 0, false);
        var landing = PositionLanding.bounds(target).move(saved.position());
        if (PositionLanding.chunksReady(level, landing)) {
            return singleMove(op, move);
        }
        if (!PositionRestrictions.canPlanTeleport(target, level.dimension(), saved.position())) {
            return fail(Status.POSITION_RETURN_LOCKED);
        }
        // A quote never loads the destination. The write waits for it before checking and paying again.
        return approve(List.of(charge(op, target, 1)), paid -> applyMoves(List.of(move)));
    }

    /** For an approved recall on the server, before payment. True if a cold destination will call back on a later tick. */
    public static boolean awaitReturn(ServerPlayer author, LivingEntity target, PositionInput.ReturnPoint point,
            Consumer<Status> resume) {
        var saved = savedPoint(author, point.slot());
        if (point.save() || saved == null) return false;
        var level = author.server.getLevel(ResourceKey.create(Registries.DIMENSION, saved.dimension()));
        return level != null && RecallGround.await(author, target, level, saved, resume);
    }

    /** D4C's parallel worlds and a Heaven are entered and left by their own ways only. */
    public static boolean recallCloses(ResourceLocation from, ResourceLocation to) {
        return !from.equals(to) && (hasOwnWays(from) || hasOwnWays(to));
    }

    private static boolean hasOwnWays(ResourceLocation world) {
        return world.equals(TwohRealm.DIMENSION.location()) || world.getNamespace().equals("rotp_d4c")
                && (world.getPath().equals("parallel_world") || world.getPath().startsWith("parallel/"));
    }

    private static Check anchor(ServerPlayer author, OverwriteOperationDefinition op, List<? extends Entity> targets,
            PositionInput input, Limits limits) {
        if (!(input instanceof PositionInput.Default) || targets.size() != 1 || targets.contains(author)
                || !inAuthorLevel(author, targets) || !(targets.getFirst() instanceof LivingEntity target)) {
            return fail(Status.WRONG_TARGET);
        }
        if (!OverwriteStates.canWrite(author, target, op.id(), Handler.POSITION, "anchor")) {
            return fail(Status.LIMIT_REACHED);
        }
        double radius = limits.number("radius", 6);
        boolean strict = limits.enabled("deny_teleports");
        boolean resisted = CorpseMiracles.resists(author, target);
        long duration = resisted ? CorpseMiracles.resistedDuration(0) : 0;
        return new Check(Status.OK, new Plan(List.of(charge(op, target, OverwriteCost.timeFactor(duration, true))), (paid, session) -> {
            if (!OverwriteStates.write(author, target, op.id(), Handler.POSITION, "anchor", radius, paid, true,
                    List.of(), duration, 0, session)) {
                return Applied.REFUSED;
            }
            var written = OverwriteStates.records(target).getLast();
            PositionRestrictions.anchor(target, written, target.position(), radius, strict);
            if (resisted) CorpseMiracles.showResistance(author, target);
            return new Applied(true, List.of(target));
        }));
    }

    private static Check rewind(ServerPlayer author, OverwriteOperationDefinition op, List<? extends Entity> targets,
            PositionInput input, Limits limits) {
        if (!(input instanceof PositionInput.Default) || targets.size() != 1 || !inAuthorLevel(author, targets)
                || !(targets.getFirst() instanceof LivingEntity target)) {
            return fail(Status.WRONG_TARGET);
        }
        var level = author.serverLevel();
        int age = rewindAge(limits);
        var frame = PositionHistory.at(target, now(level) - age);
        if (frame == null) {
            return fail(Status.POSITION_HISTORY_UNAVAILABLE);
        }
        boolean restoreMotion = limits.enabled("restore_motion_and_facing");
        var movement = restoreMotion
                ? new Move(target, level, level, frame.position(), frame.yaw(), frame.pitch(), frame.velocity(), 0, false)
                : move(target, level, frame.position(), target.getDeltaMovement(), 0, false);
        return singleMove(op, movement);
    }

    private static int rewindAge(Limits limits) {
        return Math.clamp((int) limits.number("ticks", 60), 1, PositionHistory.MAX_AGE);
    }

    /**
     * The runtime has checked this exact order, binding and record on the server thread. Rewind uses the same
     * tick as the checked move. Removing a standing effect normally leaves the body where it is.
     */
    @Nullable
    public static Trace echo(ServerPlayer author, LivingEntity target, boolean rewind,
            @Nullable OverwriteStates.StateRecord restore) {
        var level = author.serverLevel();
        int age = rewindAge(TwohCorpseLimits.limitsFor(author, id("pos_rewind")));
        var samples = PositionHistory.samples(target, now(level), age);
        Vec3 landing;
        if (rewind) {
            if (samples.isEmpty() || samples.getFirst().age() != age) return null;
            landing = samples.getFirst().position();
        } else {
            landing = restore == null ? target.position() : BodyScaleOverwrite.restoreLanding(target, restore);
        }
        if (landing == null || !PositionLanding.finite(landing)) return null;
        return new Trace(level.dimension().location(), target.getId(), target.getUUID(), landing, samples);
    }

    private static Check momentum(ServerPlayer author, OverwriteOperationDefinition op, List<? extends Entity> targets,
            PositionInput input, Limits limits) {
        if (targets.size() != 1 || !inAuthorLevel(author, targets)) {
            return fail(Status.WRONG_TARGET);
        }
        Entity target = targets.getFirst();
        Vec3 velocity;
        double baseCost;
        if (input instanceof PositionInput.Throw thrown) {
            if (!limits.enabled("throw")) {
                return fail(Status.CORPSE_PART_REQUIRED);
            }
            Vec3 direction = thrown.direction();
            if (direction == null || !PositionLanding.finite(direction)) {
                return fail(Status.WRONG_TARGET);
            }
            double axis = Math.max(Math.max(Math.abs(direction.x), Math.abs(direction.y)), Math.abs(direction.z));
            if (axis == 0) {
                return fail(Status.WRONG_TARGET);
            }
            velocity = new Vec3(direction.x / axis, direction.y / axis, direction.z / axis)
                    .normalize().scale(limits.number("throw_speed", 1.5));
            baseCost = limits.number("throw_base_cost", 20);
        } else if (input instanceof PositionInput.Default) {
            velocity = Vec3.ZERO;
            baseCost = op.baseCost();
        } else {
            return fail(Status.WRONG_TARGET);
        }
        return approve(List.of(new Charge(target, baseCost, 1)), paid -> {
            setMomentum(target, velocity);
            return new Applied(true, List.of(target));
        });
    }

    private static Check singleMove(OverwriteOperationDefinition op, Move move) {
        var target = move.target();
        Safety safety = PositionLanding.safety(move.level(), move.destination(), PositionLanding.bounds(target),
                target, null, List.of());
        if (safety == Safety.UNSAFE || (safety == Safety.MIDAIR && !move.allowMidair())) {
            return fail(Status.POSITION_UNSAFE);
        }
        if (!PositionRestrictions.canPlanTeleport(target, move.level().dimension(), move.destination())) {
            return fail(Status.POSITION_RETURN_LOCKED);
        }
        return approve(List.of(charge(op, target, 1)), paid -> applyMoves(List.of(move)));
    }

    private static Applied applyMoves(List<Move> moves) {
        return applyMoves(moves, null);
    }

    private static Applied applyMoves(List<Move> moves, @Nullable ServerPlayer pullAuthor) {
        var applied = new ArrayList<Entity>();
        boolean unsafe = false;
        for (Move move : moves) {
            var source = move.target();
            if (!source.isAlive() || source.level() != move.source()) {
                continue;
            }
            var safety = PositionLanding.safety(move.level(), move.destination(), PositionLanding.bounds(source),
                    source, null, List.of());
            if (safety == Safety.UNSAFE || (safety == Safety.MIDAIR && !move.allowMidair())) {
                unsafe = true;
                continue;
            }
            var origin = source.position();
            var dimension = source.level().dimension().location();
            Entity result;
            if (pullAuthor != null && source.level() != move.level()) {
                if (pullAuthor.serverLevel() != move.level() || !pullAuthor.isAlive()
                        || OverwriteMarks.resolveTrace(pullAuthor, source.getUUID()) != source
                        || StandProof.carriesProtected(source)
                        || source.isVehicle() || !source.canChangeDimensions(source.level(), move.level())
                        || !PositionRestrictions.canTeleport(source, move.level().dimension(), move.destination())) {
                    continue;
                }
                result = move.level().dimension().equals(TwohRealm.DIMENSION)
                        ? RealmService.admitSummonedTrace(pullAuthor, (LivingEntity) source, move.destination())
                        : teleport(move);
            } else {
                result = teleport(move);
            }
            if (result != null) {
                setMomentum(result, move.velocity());
                if (move.returnBlockTicks() > 0) {
                    PositionRestrictions.blockReturn(result, dimension, origin, now(move.level()) + move.returnBlockTicks());
                }
                applied.add(result);
            }
        }
        if (applied.isEmpty()) return unsafe ? Applied.UNSAFE : Applied.REFUSED;
        return new Applied(true, applied);
    }

    private static Applied applySwap(Move first, Move second) {
        var firstEntity = first.target();
        var secondEntity = second.target();
        if (!firstEntity.isAlive() || !secondEntity.isAlive() || firstEntity.level() != first.level()
                || secondEntity.level() != second.level()) {
            return Applied.REFUSED;
        }
        var firstBounds = PositionLanding.bounds(firstEntity);
        if (PositionLanding.safety(first.level(), first.destination(), firstBounds, firstEntity, secondEntity,
                    List.of()) != Safety.SUPPORTED
                || PositionLanding.safety(second.level(), second.destination(), PositionLanding.bounds(secondEntity),
                    secondEntity, firstEntity, List.of(firstBounds.move(first.destination()))) != Safety.SUPPORTED
                || !PositionRestrictions.canTeleport(secondEntity, second.level().dimension(), second.destination())) {
            return Applied.REFUSED;
        }
        var origin = firstEntity.position();
        if (teleport(first) == null) {
            return Applied.REFUSED;
        }
        if (teleport(second) == null) {
            teleport(move(firstEntity, first.level(), origin, firstEntity.getDeltaMovement(), 0, false));
            return Applied.REFUSED;
        }
        setMomentum(firstEntity, first.velocity());
        setMomentum(secondEntity, second.velocity());
        return new Applied(true, List.of(firstEntity, secondEntity));
    }

    @Nullable
    private static Entity teleport(Move move) {
        Entity target = move.target();
        Vec3 destination = move.destination();
        if (target.isVehicle() || !PositionRestrictions.canTeleport(target, move.level().dimension(), destination)) {
            return null;
        }
        target.stopRiding();
        if (target.level() != move.level()) {
            var way = new DimensionTransition(move.level(), destination, move.velocity(),
                    move.yaw(), move.pitch(), DimensionTransition.PLACE_PORTAL_TICKET);
            Entity result = target instanceof ServerPlayer player
                    ? RealmArrivalChunks.offHisBlock(player, () -> player.changeDimension(way)) : target.changeDimension(way);
            if (result == null || result.level() != move.level() || !result.isAddedToLevel()) {
                return null;
            }
            result.setXRot(move.pitch());
            result.setYHeadRot(move.yaw());
            return result;
        }
        return target.teleportTo(move.level(), destination.x, destination.y, destination.z, Set.of(),
                move.yaw(), move.pitch()) && target.position().distanceToSqr(destination) < EPSILON ? target : null;
    }

    static void setMomentum(Entity entity, Vec3 velocity) {
        entity.setDeltaMovement(velocity);
        entity.resetFallDistance();
        entity.hurtMarked = true;
    }

    private static Move move(Entity target, ServerLevel level, Vec3 point, Vec3 velocity, int returnTicks,
            boolean allowMidair) {
        return new Move(target, (ServerLevel) target.level(), level, point, target.getYRot(), target.getXRot(), velocity,
                returnTicks, allowMidair);
    }

    private static Check approve(List<Charge> charges, LongFunction<Applied> effect) {
        return new Check(Status.OK, new Plan(charges, (paid, session) -> effect.apply(paid)));
    }

    private static Check fail(Status status) {
        return new Check(status, null);
    }

    private static Charge charge(OverwriteOperationDefinition op, Entity target, double factor) {
        return new Charge(target, op.baseCost(), factor);
    }

    /** The operation's own price is for beings; a stack and any other thing have theirs. */
    private static double baseCost(OverwriteOperationDefinition op, Entity target, Limits limits) {
        return target instanceof LivingEntity ? op.baseCost()
                : limits.number(target instanceof ItemEntity ? "item_base_cost" : "object_base_cost", op.baseCost());
    }

    private static boolean disabledDimension(ServerLevel level) {
        return TwohConfig.overwriteBlocked(level);
    }

    private static boolean inAuthorLevel(ServerPlayer author, List<? extends Entity> targets) {
        return targets.stream().allMatch(target -> author.level() == target.level());
    }

    static long now(ServerLevel level) {
        return level.getServer().overworld().getGameTime();
    }

    private static int returnSlots(Limits limits) {
        return Math.clamp((int) limits.number("slots", 1), 1, 4);
    }

    public static List<SavedPoint> returnPoints(ServerPlayer author) {
        int slots = returnSlots(TwohCorpseLimits.limitsFor(author, id("pos_recall")));
        var points = new ArrayList<SavedPoint>(slots);
        for (int slot = 0; slot < slots; slot++) {
            var point = savedPoint(author, slot);
            if (point != null) {
                points.add(point);
            }
        }
        return List.copyOf(points);
    }

    @Nullable
    static SavedPoint savedPoint(ServerPlayer author, int slot) {
        var data = author.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG).getCompound(RETURN_POINTS);
        if (!data.contains(Integer.toString(slot), Tag.TAG_COMPOUND)) {
            return null;
        }
        var point = data.getCompound(Integer.toString(slot));
        var dimension = ResourceLocation.tryParse(point.getString("dimension"));
        return dimension == null ? null : new SavedPoint(slot, dimension, PositionRestrictions.position(point));
    }

    private static void savePoint(ServerPlayer author, int slot) {
        CompoundTag persistent = author.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG);
        CompoundTag points = persistent.getCompound(RETURN_POINTS);
        points.put(Integer.toString(slot), PositionRestrictions.point(author.level().dimension().location(), author.position()));
        persistent.put(RETURN_POINTS, points);
        author.getPersistentData().put(Player.PERSISTED_NBT_TAG, persistent);
    }

    @Nullable
    public static Vec3 find(ServerLevel level, Vec3 origin, AABB boundsRelativeToFeet, @Nullable Entity moving) {
        return find(level, origin, boundsRelativeToFeet, moving, null);
    }

    @Nullable
    public static Vec3 find(ServerLevel level, Vec3 origin, AABB boundsRelativeToFeet, @Nullable Entity moving,
            @Nullable Entity otherMoving) {
        return PositionLanding.find(level, origin, boundsRelativeToFeet, moving, otherMoving, List.of());
    }

    /** A place at somebody's feet, or as near to him as a body fits that is too wide for that; null where there is none. */
    @Nullable
    public static Vec3 findBeside(ServerLevel level, Vec3 origin, AABB boundsRelativeToFeet, @Nullable Entity moving) {
        return PositionLanding.findBeside(level, origin, boundsRelativeToFeet, moving);
    }
}
