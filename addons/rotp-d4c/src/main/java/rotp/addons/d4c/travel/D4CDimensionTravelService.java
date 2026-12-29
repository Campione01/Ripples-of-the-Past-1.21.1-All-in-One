package rotp.addons.d4c.travel;

import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

import javax.annotation.Nullable;

import rotp.core.api.entity.TargetContacts;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.subsystems.timestop.TimeStopState;

import rotp.addons.d4c.D4CAddon;
import rotp.addons.d4c.D4CInfiniteSpin;
import rotp.addons.d4c.D4CPhase2ASpec;
import rotp.addons.d4c.D4CPhase2BSpec;
import rotp.addons.d4c.D4CRuntimeRules;
import rotp.addons.d4c.block.D4CPortalBlockEntity;
import rotp.addons.d4c.network.D4CPayloads;
import rotp.addons.d4c.network.OpenDimensionSelectorPayload;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.BushBlock;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.FlowerBlock;
import net.minecraft.world.level.block.TallGrassBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.border.WorldBorder;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;

public final class D4CDimensionTravelService {
    private static final String PORTAL_COOLDOWN =
            "rotp_d4c.portal_cooldown";
    private static final String SELECTED_TARGET =
            "rotp_d4c.phase2a.selected_dimension";
    private static final String SESSION_ID =
            "rotp_d4c.phase2a.selector_session";
    private static final String SESSION_EXPIRY =
            "rotp_d4c.phase2a.selector_expiry";
    private static final String SESSION_DIMENSION =
            "rotp_d4c.phase2a.selector_dimension";

    private D4CDimensionTravelService() {}

    public static boolean openSelector(ServerPlayer player) {
        if (!hasD4CState(player, D4CAddon.DIMENSION_SELECTOR_NAME)) {
            return false;
        }

        List<ResourceLocation> targets = availableTargets(player);
        if (targets.isEmpty()) {
            player.displayClientMessage(
                    Component.translatable(
                            "rotp_d4c.message.no_dimensions_available"),
                    true);
            return false;
        }
        if (!D4CPayloads.canReceive(player, OpenDimensionSelectorPayload.TYPE)) {
            return false;
        }

        ResourceLocation selected = selectedTarget(player, targets);
        UUID sessionId = UUID.randomUUID();
        long expiry = player.serverLevel().getGameTime()
                + D4CPhase2ASpec.SELECTOR_SESSION_TICKS;
        CompoundTag data = player.getPersistentData();
        data.putString(SESSION_ID, sessionId.toString());
        data.putLong(SESSION_EXPIRY, expiry);
        data.putString(
                SESSION_DIMENSION,
                player.level().dimension().location().toString());

        PacketDistributor.sendToPlayer(
                player,
                new OpenDimensionSelectorPayload(
                        sessionId,
                        expiry,
                        targets,
                        selected));
        return true;
    }

    public static boolean consumeSelection(
            ServerPlayer player,
            UUID sessionId,
            ResourceLocation targetId) {
        CompoundTag data = player.getPersistentData();
        boolean sessionMatches = sessionId.toString().equals(
                data.getString(SESSION_ID));
        if (!sessionMatches) {
            selectionExpired(player);
            return false;
        }

        long expiry = data.getLong(SESSION_EXPIRY);
        String sourceDimension = data.getString(SESSION_DIMENSION);
        clearSelectorSession(data);
        boolean valid = player.isAlive()
                && !player.isSpectator()
                && player.serverLevel().getGameTime() <= expiry
                && player.level().dimension().location().toString()
                        .equals(sourceDimension)
                && hasD4CState(
                        player,
                        D4CAddon.DIMENSION_SELECTOR_NAME)
                // the server's own list: a locked, excluded or foreign
                // dimension in a crafted packet is refused
                && availableTargets(player).contains(targetId)
                && player.getServer().getLevel(
                        D4CDimensionTargets.levelKey(targetId))
                        != null;
        if (!valid) {
            selectionExpired(player);
            return false;
        }

        data.putString(SELECTED_TARGET, targetId.toString());
        return true;
    }

    @Nullable
    public static Component validateSelectedTarget(ServerPlayer player) {
        if (!hasD4CState(
                player,
                D4CAddon.PARALLEL_WORLD_TRAVEL_NAME)) {
            return Component.translatable(
                    "rotp_d4c.message.travel_unavailable");
        }
        if (!isCaughtBetween(player.level(), player)) {
            return Component.translatable(
                    "rotp_d4c.message.not_caught_between");
        }

        List<ResourceLocation> available = availableTargets(player);
        if (available.isEmpty()) {
            return Component.translatable(
                    "rotp_d4c.message.no_dimensions_available");
        }
        ResourceLocation selected = selectedTarget(player, available);
        ResourceLocation actual = actualDestination(
                player.level().dimension().location(),
                selected);
        if (actual == null) {
            return Component.translatable(
                    "rotp_d4c.message.already_in_dimension",
                    D4CDimensionTargets.label(selected));
        }
        Component closed = closedParallel(player.getServer(), actual);
        if (closed != null) {
            return closed;
        }
        if (player.getServer().getLevel(
                D4CDimensionTargets.levelKey(actual)) == null) {
            return Component.translatable(
                    "rotp_d4c.message.dimension_unavailable",
                    D4CDimensionTargets.label(actual));
        }
        return null;
    }

    public static boolean isCaughtBetween(
            Level level, LivingEntity entity) {
        BlockPos feet = entity.blockPosition();
        if (level instanceof ServerLevel serverLevel && !readyAround(serverLevel, feet, 1)) {
            return false;
        }
        BlockPos head = feet.above();
        boolean east = constrained(level, feet, head, 1, 0);
        boolean west = constrained(level, feet, head, -1, 0);
        boolean south = constrained(level, feet, head, 0, 1);
        boolean north = constrained(level, feet, head, 0, -1);
        boolean northwest = constrained(level, feet, head, -1, -1);
        boolean southeast = constrained(level, feet, head, 1, 1);
        boolean northeast = constrained(level, feet, head, 1, -1);
        boolean southwest = constrained(level, feet, head, -1, 1);
        boolean up = !isReplaceableForCatch(
                level.getBlockState(head.above()));
        boolean down = !isReplaceableForCatch(
                level.getBlockState(feet.below()));
        return hasOpposingConstraints(
                east,
                west,
                up,
                down,
                south,
                north,
                northwest,
                southeast,
                northeast,
                southwest);
    }

    public static boolean hasOpposingConstraints(
            boolean east,
            boolean west,
            boolean up,
            boolean down,
            boolean south,
            boolean north,
            boolean northwest,
            boolean southeast,
            boolean northeast,
            boolean southwest) {
        return D4CRuntimeRules.hasOpposingConstraints(
                east,
                west,
                up,
                down,
                south,
                north,
                northwest,
                southeast,
                northeast,
                southwest);
    }

    private static boolean constrained(
            Level level,
            BlockPos feet,
            BlockPos head,
            int x,
            int z) {
        return !isReplaceableForCatch(
                        level.getBlockState(feet.offset(x, 0, z)))
                || !isReplaceableForCatch(
                        level.getBlockState(head.offset(x, 0, z)));
    }

    private static boolean isReplaceableForCatch(BlockState state) {
        return state.isAir()
                || state.getBlock() instanceof BushBlock
                || state.getBlock() instanceof CropBlock
                || state.getBlock() instanceof FlowerBlock
                || state.getBlock() instanceof TallGrassBlock;
    }

    public static void prepareTravel(ServerPlayer player, Consumer<TravelPlanResult> completed) {
        Component failure = validateSelectedTarget(player);
        if (failure != null) {
            completed.accept(TravelPlanResult.failure(failure));
            return;
        }
        ServerLevel source = player.serverLevel();
        ResourceLocation targetId = selectedDestinationId(player);
        ServerLevel target = player.getServer().getLevel(D4CDimensionTargets.levelKey(targetId));
        BlockPos feet = player.blockPosition();
        D4CTravelPreparation.submit(player, source,
                () -> {
                    Set<D4CTravelChunks.Position> needed = arrivalChunks(target, player, scaledPosition(target, player));
                    D4CTravelChunks.addBox(needed, source, feet, 2);
                    return needed;
                },
                () -> player.isAlive() && player.level() == source && player.blockPosition().equals(feet)
                        && targetId.equals(selectedDestinationId(player)) && D4CTravelChunks.available(target),
                () -> {
                    completed.accept(planTravel(player));
                    return true;
                },
                () -> completed.accept(TravelPlanResult.failure(noSafeDestination(targetId))), true);
    }

    private static Component noSafeDestination(ResourceLocation target) {
        return Component.translatable("rotp_d4c.message.no_safe_destination", D4CDimensionTargets.label(target));
    }

    public static TravelPlanResult planTravel(ServerPlayer player) {
        Component failure = validateSelectedTarget(player);
        if (failure != null) {
            return TravelPlanResult.failure(failure);
        }

        ResourceLocation selected = selectedTarget(
                player,
                availableTargets(player));
        ResourceLocation actual = actualDestination(
                player.level().dimension().location(),
                selected);
        ServerLevel target = actual != null
                ? player.getServer().getLevel(
                        D4CDimensionTargets.levelKey(actual))
                : null;
        if (target == null) {
            return TravelPlanResult.failure(Component.translatable(
                    "rotp_d4c.message.dimension_unavailable",
                    actual != null
                            ? D4CDimensionTargets.label(actual)
                            : Component.literal("?")));
        }

        BlockPos destination = findSafeDestination(target, player);
        if (destination == null) {
            return TravelPlanResult.failure(noSafeDestination(actual));
        }
        return TravelPlanResult.success(new TravelPlan(
                player.level().dimension(),
                target,
                actual,
                destination));
    }

    @Nullable
    public static ResourceLocation selectedDestinationId(
            ServerPlayer player) {
        List<ResourceLocation> available = availableTargets(player);
        if (available.isEmpty()) {
            return null;
        }
        ResourceLocation selected = selectedTarget(player, available);
        ResourceLocation actual = actualDestination(
                player.level().dimension().location(), selected);
        return actual != null
                        && closedParallel(player.getServer(), actual) == null
                ? actual
                : null;
    }

    /** A refusal when the destination is a parallel that is turned off. */
    @Nullable
    public static Component closedParallel(
            MinecraftServer server, ResourceLocation destination) {
        ResourceLocation source = D4CParallelLevels.sourceIdOf(destination);
        if (source == null
                || D4CParallelLevels.isOpen(server, destination)
                || server.getLevel(D4CDimensionTargets.levelKey(destination))
                        == null) {
            return null;
        }
        return Component.translatable(
                "rotp_d4c.message.parallel_closed",
                D4CDimensionTargets.label(source));
    }

    public static boolean teleportTarget(
            ServerPlayer owner, Entity targetEntity) {
        ResourceLocation targetId = selectedDestinationId(owner);
        if (targetId == null || !targetEntity.isAlive() || TargetContacts.owner(targetEntity) != targetEntity) {
            return false;
        }
        ServerLevel targetLevel = owner.getServer().getLevel(
                D4CDimensionTargets.levelKey(targetId));
        if (targetLevel == null) {
            return false;
        }
        BlockPos destination =
                findSafeDestination(targetLevel, targetEntity);
        if (destination == null) {
            return false;
        }
        D4CPullTravel.Trip trip = D4CPullTravel.capture(
                owner.serverLevel(), targetLevel, owner.getUUID(), targetEntity);
        if (trip != null && !D4CPullTravel.allowsDrag(targetEntity, owner)) {
            return false;
        }
        BooleanSupplier teleport = () -> targetEntity.teleportTo(
                targetLevel,
                destination.getX() + 0.5D,
                destination.getY(),
                destination.getZ() + 0.5D,
                Set.of(),
                targetEntity.getYRot(),
                targetEntity.getXRot());
        boolean teleported = D4CPullTravel.crossWithTrip(targetEntity, trip, teleport);
        if (teleported) {
            D4CInfiniteSpin.follow(targetEntity, targetLevel.getEntity(targetEntity.getUUID()));
            D4CPullTravel.arrived(targetLevel, targetEntity.getUUID(), trip);
            targetLevel.sendParticles(
                    net.minecraft.core.particles.ParticleTypes.PORTAL,
                    destination.getX() + 0.5D,
                    destination.getY() + targetEntity.getBbHeight() * 0.5D,
                    destination.getZ() + 0.5D,
                    48,
                    0.45D,
                    0.8D,
                    0.45D,
                    0.15D);
        }
        return teleported;
    }

    public static boolean placeSelectedPortal(
            ServerPlayer owner,
            Entity targetEntity) {
        ResourceLocation targetId = selectedDestinationId(owner);
        return targetId != null
                && placePortal(owner.serverLevel(), targetEntity, targetId);
    }

    // 1.16 aa/aj.java:119-121: pull-in writes the portal at the target's
    // block position whatever is there, and picks it from the selection
    // alone
    public static boolean placePulledPortal(
            ServerPlayer owner,
            Entity targetEntity) {
        if (!targetEntity.isAlive() || targetEntity.level() != owner.serverLevel()
                || !D4CPullTravel.allowsDrag(targetEntity, owner)) {
            return false;
        }
        ResourceLocation targetId = resolvePulledDestination(
                owner, owner.serverLevel());
        return placePulledPortal(owner.serverLevel(), targetEntity.blockPosition(), targetId, owner.getUUID());
    }

    @Nullable
    public static ResourceLocation resolvePulledDestination(
            ServerPlayer owner, ServerLevel sourceLevel) {
        List<ResourceLocation> available = availableTargets(owner);
        if (available.isEmpty()) {
            return null;
        }
        // D-rotp-d4c-06 applies the same destination table to every target kind.
        ResourceLocation destination = pulledDestination(
                sourceLevel.getServer(),
                sourceLevel.dimension().location(),
                selectedTarget(owner, available));
        return closedParallel(sourceLevel.getServer(), destination) == null
                ? destination
                : null;
    }

    // The Overworld pair's rows for every ticked pair: inside a dimension
    // with a parallel its own selection leads there, inside a parallel it
    // leads back; elsewhere the table below
    public static ResourceLocation pulledDestination(
            MinecraftServer server,
            ResourceLocation current,
            ResourceLocation selected) {
        if (!current.equals(selected)) {
            return selected;
        }
        ResourceLocation source = D4CParallelLevels.sourceIdOf(current);
        if (source != null) {
            return source;
        }
        ResourceLocation paired =
                D4CParallelLevels.pairedParallel(server, current);
        return paired != null
                ? paired
                : pulledDestination(current, selected, false);
    }

    public static boolean placePulledPortal(
            ServerLevel sourceLevel, BlockPos position,
            ResourceLocation destination, @Nullable UUID owner) {
        return destination != null
                && placePortal(sourceLevel, position, destination, true, owner);
    }

    // 1.16 ab/af.java:140-152, ab/ae.java:137-149, ab/ac.java:139-149: a
    // portal used inside its own dimension leads to the parallel world
    // from the Overworld and to the Overworld from anywhere else.
    // Owner decision D-rotp-d4c-06: that holds for every target kind. The
    // donor's ab/af.java:215-257 kept a non-player in the Overworld and
    // moved it to the shared spawn; that is deliberately not followed
    public static ResourceLocation pulledDestination(
            ResourceLocation current,
            ResourceLocation selected,
            boolean playerTarget) {
        if (!current.equals(selected)) {
            return selected;
        }
        return selected.equals(D4CDimensionTargets.OVERWORLD)
                ? D4CDimensionTargets.PARALLEL_WORLD
                : D4CDimensionTargets.OVERWORLD;
    }

    // Where a portal block sends an entity that touches it, or null when
    // it does nothing. Owner decision D-rotp-d4c-06: the overworld portal
    // inside the Overworld sends every living entity to the parallel
    // world, by whatever route it got there; nothing is relocated inside
    // the Overworld. As in 1.16 ab/af.java:216 it ignores non-living ones
    @Nullable
    public static ResourceLocation portalDestination(
            ResourceLocation current,
            ResourceLocation portalTarget,
            Entity entity) {
        // A contact with a limb cannot transfer it as a new copy of its parent.
        if (TargetContacts.owner(entity) != entity) {
            return null;
        }
        if (!current.equals(portalTarget)) {
            return portalTarget;
        }
        return portalTarget.equals(D4CDimensionTargets.OVERWORLD)
                        && entity instanceof LivingEntity
                ? D4CDimensionTargets.PARALLEL_WORLD
                : null;
    }

    public static boolean placePortal(
            ServerLevel level,
            Entity targetEntity,
            ResourceLocation targetId) {
        return placePortal(level, targetEntity, targetId, false);
    }

    private static boolean placePortal(
            ServerLevel level,
            Entity targetEntity,
            ResourceLocation targetId,
            boolean overwrite) {
        if (!targetEntity.isAlive() || targetEntity.level() != level) {
            return false;
        }
        return placePortal(level, targetEntity.blockPosition(), targetId, overwrite, null);
    }

    private static boolean placePortal(
            ServerLevel level, BlockPos position,
            ResourceLocation targetId, boolean overwrite, @Nullable UUID pullOwner) {
        if (level.getServer().getLevel(
                D4CDimensionTargets.levelKey(targetId)) == null
                || closedParallel(level.getServer(), targetId) != null) {
            return false;
        }
        if (!readyAround(level, position, 2)) {
            return false;
        }
        BlockState previous = level.getBlockState(position);
        if (!overwrite
                && (!previous.canBeReplaced()
                        || !previous.getFluidState().isEmpty())) {
            return false;
        }

        var portal = D4CAddon.portalBlockFor(targetId);
        if (!level.setBlockAndUpdate(
                position, portal.defaultBlockState())) {
            return false;
        }
        // a dimension without a portal block of its own rides on one
        if (level.getBlockEntity(position) instanceof D4CPortalBlockEntity entity) {
            entity.setTarget(portal.targetDimension().equals(targetId) ? null : targetId);
            entity.setPullOwner(pullOwner);
        }
        level.scheduleTick(
                position,
                portal,
                D4CPhase2BSpec.PORTAL_LIFESPAN_TICKS);
        level.sendParticles(
                net.minecraft.core.particles.ParticleTypes.PORTAL,
                position.getX() + 0.5D,
                position.getY() + 0.5D,
                position.getZ() + 0.5D,
                32,
                0.45D,
                0.6D,
                0.45D,
                0.12D);
        return true;
    }

    public static boolean teleportThroughPortal(
            ServerLevel sourceLevel, BlockPos portalPosition, Entity entity, ResourceLocation portalTargetId) {
        if (!canUsePortal(sourceLevel, entity)) {
            return false;
        }
        D4CPortalBlockEntity portal = portalAt(sourceLevel, portalPosition);
        if (portal == null) {
            return false;
        }
        ResourceLocation override = portal.target();
        ResourceLocation portalTarget = override != null ? override : portalTargetId;
        ResourceLocation targetId = portalDestination(sourceLevel.dimension().location(), portalTarget, entity);
        if (targetId == null && entity instanceof LivingEntity
                && sourceLevel.dimension().location().equals(portalTarget)) {
            targetId = D4CParallelLevels.pairedParallel(sourceLevel.getServer(), portalTarget);
        }
        if (targetId == null) {
            return false;
        }
        Component closed = closedParallel(sourceLevel.getServer(), targetId);
        if (closed != null) {
            if (entity instanceof ServerPlayer player) {
                player.displayClientMessage(closed, true);
            }
            return false;
        }
        ServerLevel target = sourceLevel.getServer().getLevel(D4CDimensionTargets.levelKey(targetId));
        if (target == null) {
            return false;
        }
        UUID pullOwner = portal.pullOwner();
        if (!allowsPortalDrag(sourceLevel, target, entity, pullOwner)) {
            sourceLevel.removeBlock(portalPosition, false);
            return false;
        }
        BlockPos position = portalPosition.immutable();
        return D4CTravelPreparation.submit(portal, sourceLevel,
                () -> {
                    Set<D4CTravelChunks.Position> needed = arrivalChunks(target, entity, scaledPosition(target, entity));
                    D4CTravelChunks.addBox(needed, sourceLevel, position, 2);
                    if (D4CParallelTerrainMirror.shouldPrepare(entity, sourceLevel, target)) {
                        D4CParallelTerrainMirror.addNearChunks(needed, sourceLevel, target, entity.blockPosition());
                    }
                    return needed;
                },
                () -> canUsePortal(sourceLevel, entity) && entity.level() == sourceLevel
                        && entity.getBoundingBox().deflate(1.0E-7).intersects(new AABB(position))
                        && portalAt(sourceLevel, position) == portal && Objects.equals(pullOwner, portal.pullOwner())
                        && Objects.equals(override, portal.target()) && D4CTravelChunks.available(target)
                        && closedParallel(sourceLevel.getServer(), target.dimension().location()) == null,
                () -> crossPendingPortal(sourceLevel, position, entity, target, pullOwner, portal), () -> {}, false);
    }

    private static boolean canUsePortal(ServerLevel source, Entity entity) {
        return entity.isAlive() && !entity.isPassenger() && !entity.isVehicle()
                && entity.getPersistentData().getLong(PORTAL_COOLDOWN) <= source.getGameTime()
                && !TimeStopState.shouldFreezeOnServer(entity);
    }

    @Nullable
    private static D4CPortalBlockEntity portalAt(ServerLevel level, BlockPos pos) {
        var chunk = D4CTravelChunks.loaded(level, pos.getX() >> 4, pos.getZ() >> 4);
        return chunk != null && chunk.getBlockEntity(pos) instanceof D4CPortalBlockEntity portal ? portal : null;
    }

    private static boolean allowsPortalDrag(ServerLevel source, ServerLevel target, Entity entity, @Nullable UUID owner) {
        return owner == null || source == target || !(entity instanceof LivingEntity) || owner.equals(entity.getUUID())
                || D4CPullTravel.allowsDrag(entity, D4CPullTravel.owner(source, owner));
    }

    private static boolean crossPendingPortal(ServerLevel sourceLevel, BlockPos portalPosition, Entity entity,
            ServerLevel targetLevel, @Nullable UUID pullOwner, D4CPortalBlockEntity portal) {
        if (!allowsPortalDrag(sourceLevel, targetLevel, entity, pullOwner)) {
            sourceLevel.removeBlock(portalPosition, false);
            return false;
        }
        D4CPullTravel.Trip trip = D4CPullTravel.capture(sourceLevel, targetLevel, pullOwner, entity);
        D4CParallelTerrainMirror.prepareCrossing(entity, sourceLevel, targetLevel);
        try {
            BlockPos destination = findSafeDestination(targetLevel, entity);
            if (destination == null || !D4CPullTravel.crossWithTrip(entity, trip,
                    () -> crossPortal(sourceLevel, portalPosition, entity, targetLevel, destination,
                            entity.getYRot(), entity.getXRot()))) {
                return false;
            }
            D4CPullTravel.arrived(targetLevel, entity.getUUID(), trip);
            if (portalAt(sourceLevel, portalPosition) == portal) {
                sourceLevel.removeBlock(portalPosition, false);
            }
            return true;
        } finally {
            D4CParallelTerrainMirror.finishCrossing(entity);
        }
    }

    static boolean returnFromPull(LivingEntity victim, LivingEntity canceler, ServerLevel origin, D4CPullTravel.Trip trip) {
        ServerLevel from = (ServerLevel) victim.level();
        Vec3 departure = trip.departure();
        BlockPos originalFeet = BlockPos.containing(departure);
        return D4CTravelPreparation.submit(victim, from,
                () -> {
                    Set<D4CTravelChunks.Position> exact = new HashSet<>();
                    addDestinationChunks(exact, origin, victim, originalFeet, 0);
                    addNativeSpawnChunk(exact, origin, victim);
                    if (D4CTravelChunks.ready(exact)
                            && isSafeDestinationLoaded(origin, victim, originalFeet, origin.getMaxBuildHeight() - 2)) {
                        return exact;
                    }
                    exact.addAll(arrivalChunks(origin, victim, departure));
                    return exact;
                },
                () -> victim.isAlive() && victim.level() == from && D4CTravelChunks.available(origin)
                        && D4CPullTravel.canReturn(victim, canceler, origin, trip),
                () -> {
                    BlockPos destination = isSafeDestinationLoaded(origin, victim, originalFeet, origin.getMaxBuildHeight() - 2)
                            ? originalFeet : findSafeDestination(origin, victim, departure);
                    if (destination == null || !D4CPullTravel.afterPass(victim,
                            () -> crossPortal(from, victim.blockPosition(), victim, origin, destination,
                                    trip.yaw(), trip.pitch()))) {
                        return false;
                    }
                    D4CPullTravel.returned(victim, origin);
                    return true;
                }, () -> {}, true);
    }

    public static void tick() {
        D4CTravelPreparation.tick();
    }

    public static void clear() {
        D4CTravelPreparation.clear();
    }

    private static boolean crossPortal(
            ServerLevel sourceLevel, BlockPos portalPosition, Entity entity, ServerLevel targetLevel,
            BlockPos destination, float yaw, float pitch) {
        sourceLevel.playSound(
                null,
                portalPosition,
                D4CAddon.D4C_TELEPORT.get(),
                net.minecraft.sounds.SoundSource.BLOCKS,
                1.0F,
                1.0F);
        sourceLevel.sendParticles(
                net.minecraft.core.particles.ParticleTypes.PORTAL,
                entity.getX(),
                entity.getY(0.5D),
                entity.getZ(),
                48,
                0.45D,
                0.8D,
                0.45D,
                0.15D);
        if (entity instanceof ServerPlayer player) {
            StandPower power = StandPower.get(player);
            if (power != null && power.hasPower()) {
                // recalled here, the Stand would drop what it holds in the world its user leaves
                power.returnHeldItems();
                power.getPowerType().forceUnsummon(player, power);
            }
        }

        CompoundTag data = entity.getPersistentData();
        var previousCooldown = data.get(PORTAL_COOLDOWN);
        data.putLong(PORTAL_COOLDOWN, targetLevel.getGameTime() + 60L);
        boolean teleported = false;
        try {
            teleported = entity.teleportTo(targetLevel, destination.getX() + 0.5D, destination.getY(),
                    destination.getZ() + 0.5D, Set.of(), yaw, pitch)
                    && (!(entity instanceof ServerPlayer player) || player.level() == targetLevel);
            if (!teleported) {
                return false;
            }
        } finally {
            if (!teleported) {
                if (previousCooldown == null) {
                    data.remove(PORTAL_COOLDOWN);
                } else {
                    data.put(PORTAL_COOLDOWN, previousCooldown);
                }
            }
        }
        Entity arrived = targetLevel.getEntity(entity.getUUID());
        if (arrived == null) {
            return true;
        }
        D4CInfiniteSpin.follow(entity, arrived);
        if (!(arrived instanceof ServerPlayer) && sourceLevel != targetLevel) {
            // Entity.teleportTo has no native arrival ticket of its own.
            targetLevel.getChunkSource().addRegionTicket(TicketType.POST_TELEPORT, arrived.chunkPosition(), 0,
                    arrived.getId());
        }
        targetLevel.sendParticles(
                net.minecraft.core.particles.ParticleTypes.PORTAL,
                arrived.getX(),
                arrived.getY(0.5D),
                arrived.getZ(),
                48,
                0.45D,
                0.8D,
                0.45D,
                0.15D);
        targetLevel.playSound(
                null,
                arrived.blockPosition(),
                D4CAddon.D4C_TRAVERSE_ON.get(),
                entity.getSoundSource(),
                1.0F,
                1.0F);
        return true;
    }

    public static boolean executeTravel(
            ServerPlayer player,
            StandPower power,
            TravelPlan plan) {
        if (!player.isAlive()
                || !player.level().dimension().equals(plan.source())
                || player.getServer().getLevel(
                        D4CDimensionTargets.levelKey(plan.targetId()))
                        != plan.target()
                || !isSafeDestination(
                        plan.target(),
                        player,
                        plan.destination())) {
            return false;
        }

        ServerLevel sourceLevel = player.serverLevel();
        sourceLevel.sendParticles(
                net.minecraft.core.particles.ParticleTypes.PORTAL,
                player.getX(),
                player.getY(0.5D),
                player.getZ(),
                48,
                0.45D,
                0.8D,
                0.45D,
                0.15D);
        sourceLevel.playSound(
                null,
                player.blockPosition(),
                D4CAddon.D4C_TRAVERSE.get(),
                net.minecraft.sounds.SoundSource.PLAYERS,
                1.0F,
                1.0F);

        power.getPowerType().forceUnsummon(player, power);
        BlockPos destination = plan.destination();
        boolean teleported = player.teleportTo(
                plan.target(),
                destination.getX() + 0.5D,
                destination.getY(),
                destination.getZ() + 0.5D,
                Set.of(),
                player.getYRot(),
                player.getXRot());
        if (!teleported) {
            return false;
        }

        plan.target().sendParticles(
                net.minecraft.core.particles.ParticleTypes.PORTAL,
                player.getX(),
                player.getY(0.5D),
                player.getZ(),
                48,
                0.45D,
                0.8D,
                0.45D,
                0.15D);
        plan.target().playSound(
                null,
                player.blockPosition(),
                D4CAddon.D4C_TRAVERSE_ON.get(),
                net.minecraft.sounds.SoundSource.PLAYERS,
                1.0F,
                1.0F);
        plan.target().playSound(
                null,
                player.blockPosition(),
                D4CAddon.VALENTINE_TRAVEL.get(),
                net.minecraft.sounds.SoundSource.VOICE,
                1.0F,
                1.0F);
        return true;
    }

    public static List<ResourceLocation> availableTargets(
            ServerPlayer player) {
        return D4CDimensionTargets.offeredTargets(player);
    }

    private static ResourceLocation selectedTarget(
            ServerPlayer player,
            List<ResourceLocation> available) {
        ResourceLocation selected = ResourceLocation.tryParse(
                player.getPersistentData().getString(SELECTED_TARGET));
        if (selected != null && available.contains(selected)) {
            return selected;
        }
        for (ResourceLocation id : available) {
            if (D4CParallelLevels.isParallel(id)) {
                return id;
            }
        }
        return available.contains(D4CDimensionTargets.OVERWORLD)
                ? D4CDimensionTargets.OVERWORLD
                : available.getFirst();
    }

    // inside a parallel its own entry leads back to its source
    @Nullable
    private static ResourceLocation actualDestination(
            ResourceLocation current,
            ResourceLocation selected) {
        if (!current.equals(selected)) {
            return selected;
        }
        return D4CParallelLevels.sourceIdOf(selected);
    }

    private static boolean hasD4CState(
            ServerPlayer player,
            String abilityName) {
        StandPower power = StandPower.get(player);
        return power != null
                && power.hasPower()
                && power.getPowerType() == D4CAddon.D4C.get()
                && power.isAbilityUnlocked(abilityName);
    }

    private static void selectionExpired(ServerPlayer player) {
        player.displayClientMessage(
                Component.translatable(
                        "rotp_d4c.message.dimension_selection_expired"),
                true);
    }

    private static void clearSelectorSession(CompoundTag data) {
        data.remove(SESSION_ID);
        data.remove(SESSION_EXPIRY);
        data.remove(SESSION_DIMENSION);
    }

    private static Vec3 scaledPosition(ServerLevel target, Entity entity) {
        double scale = DimensionType.getTeleportationScale(entity.level().dimensionType(), target.dimensionType());
        return new Vec3(entity.getX() * scale, entity.getY(), entity.getZ() * scale);
    }

    private static BlockPos searchCenter(ServerLevel target, Vec3 near) {
        WorldBorder border = target.getWorldBorder();
        return BlockPos.containing(
                Mth.clamp(near.x, border.getMinX() + 1.0D, border.getMaxX() - 1.0D),
                Mth.clamp(Mth.floor(near.y), target.getMinBuildHeight() + 1, topFeetY(target)),
                Mth.clamp(near.z, border.getMinZ() + 1.0D, border.getMaxZ() - 1.0D));
    }

    private static Set<D4CTravelChunks.Position> arrivalChunks(ServerLevel target, Entity entity, Vec3 near) {
        Set<D4CTravelChunks.Position> positions = new HashSet<>();
        addDestinationChunks(positions, target, entity, searchCenter(target, near), SAFE_SEARCH_RADIUS);
        addNativeSpawnChunk(positions, target, entity);
        return positions;
    }

    private static void addDestinationChunks(Set<D4CTravelChunks.Position> positions,
            ServerLevel target, Entity entity, BlockPos feet, int searchRadius) {
        // Block collision reads extend beyond the translated entity box.
        AABB box = entity.getBoundingBox();
        double reach = Math.max(Math.max(entity.getX() - box.minX, box.maxX - entity.getX()),
                Math.max(entity.getZ() - box.minZ, box.maxZ - entity.getZ()));
        D4CTravelChunks.addBox(positions, target, feet, searchRadius + Mth.ceil(reach + 2.0D),
                !(entity instanceof ServerPlayer) && entity.level() != target);
    }

    private static void addNativeSpawnChunk(Set<D4CTravelChunks.Position> positions, ServerLevel target, Entity entity) {
        // The player level-info packet resolves spawn through the border-center heightmap when spawn is outside.
        WorldBorder border = target.getWorldBorder();
        if (entity instanceof ServerPlayer && entity.level() != target
                && !border.isWithinBounds(target.getLevelData().getSpawnPos())) {
            BlockPos center = BlockPos.containing(border.getCenterX(), 0.0D, border.getCenterZ());
            positions.add(new D4CTravelChunks.Position(target, new ChunkPos(center)));
        }
    }

    @Nullable
    private static BlockPos findSafeDestination(ServerLevel target, Entity entity) {
        return findSafeDestination(target, entity, scaledPosition(target, entity));
    }

    @Nullable
    private static BlockPos findSafeDestination(ServerLevel target, Entity entity, Vec3 near) {
        if (!D4CTravelChunks.ready(arrivalChunks(target, entity, near))) {
            return null;
        }
        BlockPos center = searchCenter(target, near);
        int minY = target.getMinBuildHeight() + 1;
        int maxY = topFeetY(target);
        int originY = center.getY();
        int xBlock = center.getX();
        int zBlock = center.getZ();

        // that column first, then rings around it out to the search radius
        for (int ring = 0; ring <= SAFE_SEARCH_RADIUS; ring++) {
            for (int dx = -ring; dx <= ring; dx++) {
                for (int dz = -ring; dz <= ring; dz++) {
                    if (Math.max(Math.abs(dx), Math.abs(dz)) != ring) {
                        continue;
                    }
                    BlockPos found = searchColumn(
                            target, entity, xBlock + dx, zBlock + dz,
                            originY, minY, maxY);
                    if (found != null) {
                        return found;
                    }
                }
            }
        }
        return null;
    }

    /** Columns searched on each side of the scaled arrival column. */
    public static final int SAFE_SEARCH_RADIUS = 8;

    // feet may stand up to two blocks under the build or logical top, so
    // a Nether arrival never lands on its bedrock roof
    private static int topFeetY(ServerLevel target) {
        return Math.min(
                target.getMaxBuildHeight(),
                target.getMinBuildHeight() + target.getLogicalHeight()) - 2;
    }

    @Nullable
    private static BlockPos searchColumn(
            ServerLevel target, Entity entity, int x, int z,
            int originY, int minY, int maxY) {
        if (!target.getWorldBorder().isWithinBounds(x, z)) {
            return null;
        }
        for (int offset = 0; offset <= maxY - minY; offset++) {
            int above = originY + offset;
            if (above <= maxY) {
                BlockPos candidate = new BlockPos(x, above, z);
                if (isSafeDestinationLoaded(target, entity, candidate, maxY)) {
                    return candidate;
                }
            }
            int below = originY - offset;
            if (offset > 0 && below >= minY) {
                BlockPos candidate = new BlockPos(x, below, z);
                if (isSafeDestinationLoaded(target, entity, candidate, maxY)) {
                    return candidate;
                }
            }
        }
        return null;
    }

    /** Public for the game tests: where findSafeDestination would land. */
    @Nullable
    public static BlockPos safeArrival(ServerLevel target, Entity entity) {
        return findSafeDestination(target, entity);
    }

    public static boolean isSafeDestination(
            ServerLevel target,
            Entity entity,
            BlockPos feetPos) {
        Set<D4CTravelChunks.Position> positions = new HashSet<>();
        addDestinationChunks(positions, target, entity, feetPos, 0);
        addNativeSpawnChunk(positions, target, entity);
        return D4CTravelChunks.ready(positions)
                && isSafeDestinationLoaded(target, entity, feetPos, topFeetY(target));
    }

    private static boolean readyAround(ServerLevel level, BlockPos center, int margin) {
        Set<D4CTravelChunks.Position> positions = new HashSet<>();
        D4CTravelChunks.addBox(positions, level, center, margin);
        return D4CTravelChunks.ready(positions);
    }

    private static boolean isSafeDestinationLoaded(ServerLevel target, Entity entity, BlockPos feetPos, int maxFeetY) {
        int entityBlocks = Math.max(
                1, Mth.ceil(entity.getBbHeight()));
        if (feetPos.getY() <= target.getMinBuildHeight()
                || feetPos.getY() > maxFeetY
                || !target.getWorldBorder().isWithinBounds(feetPos)) {
            return false;
        }
        BlockPos floorPos = feetPos.below();
        BlockState feet = target.getBlockState(feetPos);
        BlockState floor = target.getBlockState(floorPos);
        if (!feet.getCollisionShape(target, feetPos).isEmpty()
                || isHazard(feet)
                || isHazard(floor)
                || !floor.isFaceSturdy(
                        target,
                        floorPos,
                        Direction.UP)) {
            return false;
        }
        for (int offset = 1; offset < entityBlocks; offset++) {
            BlockPos occupied = feetPos.above(offset);
            BlockState state = target.getBlockState(occupied);
            if (!state.getCollisionShape(target, occupied).isEmpty()
                    || isHazard(state)) {
                return false;
            }
        }
        BlockPos head = feetPos.above(entityBlocks - 1);
        if (!target.getFluidState(head).isEmpty()) {
            return false;
        }

        AABB destinationBounds = entity.getBoundingBox().move(
                feetPos.getX() + 0.5D - entity.getX(),
                feetPos.getY() - entity.getY(),
                feetPos.getZ() + 0.5D - entity.getZ());
        return target.noCollision(entity, destinationBounds);
    }

    private static boolean isHazard(BlockState state) {
        return state.getFluidState().is(FluidTags.LAVA)
                || state.is(BlockTags.FIRE)
                || state.is(Blocks.MAGMA_BLOCK)
                || state.is(Blocks.SWEET_BERRY_BUSH)
                || state.is(Blocks.WITHER_ROSE)
                || state.is(Blocks.POWDER_SNOW)
                || state.is(Blocks.CACTUS)
                || CampfireBlock.isLitCampfire(state);
    }

    public record TravelPlan(
            ResourceKey<Level> source,
            ServerLevel target,
            ResourceLocation targetId,
            BlockPos destination) {}

    public record TravelPlanResult(
            @Nullable TravelPlan plan,
            @Nullable Component failure) {
        public static TravelPlanResult success(TravelPlan plan) {
            return new TravelPlanResult(plan, null);
        }

        public static TravelPlanResult failure(Component failure) {
            return new TravelPlanResult(null, failure);
        }

        public boolean successful() {
            return plan != null;
        }
    }
}
