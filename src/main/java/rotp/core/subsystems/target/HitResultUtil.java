package rotp.core.subsystems.target;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.function.Predicate;

import javax.annotation.Nullable;

import rotp.core.api.entity.TargetContacts;
import rotp.core.api.perception.PerceptionBlockers;
import rotp.core.api.stand.StandSkillWalls;
import rotp.core.util.functions.AABBUtil;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

public class HitResultUtil {

	public static ActionTarget clipEntityLook(LivingEntity aiming, Predicate<Entity> entityFilter, double standPrecision) {
		return HitResultUtil.clip(aiming.getEyePosition(), aiming.getLookAngle(), 
				aiming.getAttributeValue(Attributes.BLOCK_INTERACTION_RANGE), aiming.getAttributeValue(Attributes.ENTITY_INTERACTION_RANGE), 
				aiming.level(), entityFilter, aiming, standPrecision);
	}

	public static boolean isTargetWithinRange(ActionTarget target, LivingEntity aiming,
			Level level, double blockMaxRange, double entityMaxRange) {
		return aiming != null && isTargetWithinRange(target, aiming.getEyePosition(), level, blockMaxRange, entityMaxRange);
	}

	public static boolean isTargetWithinRange(ActionTarget target, Vec3 startingPos,
			Level level, double blockMaxRange, double entityMaxRange) {
		if (target == null || target.isEmpty(level)) {
			return false;
		}
		double maxRange = switch (target.getType()) {
			case BLOCK -> blockMaxRange;
			case ENTITY -> entityMaxRange;
			default -> 0.0D;
		};
		if (maxRange <= 0.0D) {
			return false;
		}
		double maxRangeSqr = maxRange * maxRange;
		return target.getBoundingBox(level)
				.map(aabb -> aabb.distanceToSqr(startingPos) <= maxRangeSqr)
				.orElse(false);
	}

	public static List<ActionTarget> clipMultipleEntities(Entity aiming, double entityMaxRange, @Nullable Predicate<Entity> entityFilter, 
			double rayTraceInflate, double standPrecision) {
		return HitResultUtil.clipMultipleEntities(aiming.getEyePosition(), aiming.getLookAngle(), entityMaxRange, 
				aiming.level(), aiming, entityFilter, rayTraceInflate, standPrecision);
	}

	public static List<ActionTarget> clipMultipleTargets(Entity aiming, double maxRange, @Nullable Predicate<Entity> entityFilter,
			double rayTraceInflate, double standPrecision) {
		return HitResultUtil.clipMultipleTargets(aiming.getEyePosition(), aiming.getLookAngle(), maxRange,
				aiming.level(), aiming, entityFilter, rayTraceInflate, standPrecision);
	}

	public static List<ActionTarget> clipMultipleTargets(Vec3 startingPos, Vec3 directionVec, double maxRange,
			Level level, @Nullable Entity aiming, @Nullable Predicate<Entity> entityFilter,
			double rayTraceInflate, double standPrecision) {
		List<ActionTarget> entityTargets = clipMultipleEntities(startingPos, directionVec, maxRange,
				level, aiming, entityFilter, rayTraceInflate, standPrecision);
		if (!entityTargets.isEmpty() || directionVec.lengthSqr() < 1.0E-7) {
			return entityTargets;
		}

		Vec3 rayVec = directionVec.normalize().scale(maxRange);
		Vec3 endPos = startingPos.add(rayVec);
		CollisionContext entityCtx = aiming != null ? CollisionContext.of(aiming) : CollisionContext.empty();
		BlockHitResult blockHitResult = clipBlocks(new ClipContext(startingPos, endPos,
				ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, entityCtx), level);
		ActionTarget blockTarget = ActionTarget.fromVanilla(blockHitResult);
		return blockTarget.isEmpty(level) ? List.of() : List.of(blockTarget);
	}

	public static List<ActionTarget> clipMultipleEntities(Vec3 startingPos, Vec3 directionVec, double entityMaxRange, 
			Level level, @Nullable Entity aiming, @Nullable Predicate<Entity> entityFilter, 
			double rayTraceInflate, double standPrecision) {
		return clipContacts(startingPos, directionVec, entityMaxRange, level, aiming, entityFilter,
				rayTraceInflate, standPrecision, target -> true);
	}

	static List<ActionTarget> clipContacts(Vec3 startingPos, Vec3 directionVec, double entityMaxRange,
			Level level, @Nullable Entity aiming, @Nullable Predicate<Entity> entityFilter,
			double rayTraceInflate, double standPrecision, Predicate<ActionTarget> visible) {
		if (directionVec.lengthSqr() < 1.0E-7) {
			return List.of();
		}
		Vec3 rayVec = directionVec.normalize().scale(entityMaxRange);
		Vec3 requested = startingPos.add(rayVec);
		Vec3 endPos = loadedEnd(level, startingPos, requested);
		if (endPos == startingPos) return List.of();
		if (endPos != requested) {
			rayVec = endPos.subtract(startingPos);
			entityMaxRange = rayVec.length();
		}
		AABB boundingBox = aiming != null ? aiming.getBoundingBox().expandTowards(rayVec).inflate(1.0D) : 
			new AABB(startingPos, endPos).inflate(1.0D);
		double maxDistanceSqr = entityMaxRange * entityMaxRange;
		List<EntityClip> clippedTargets = new ArrayList<>();
		Predicate<Entity> perceived = PerceptionBlockers.perceivedBy(aiming, entityFilter, PerceptionBlockers.Sight.AIM);
		for (Entity potentialTarget : TargetContacts.candidates(level, aiming, boundingBox, e -> !e.isSpectator() && e.isPickable() &&
				(perceived == null || perceived.test(e)))) {
			AABB targetAABB = potentialTarget.getBoundingBox().inflate(potentialTarget.getPickRadius() + rayTraceInflate);
			AABB precisionAABB = standPrecisionTargetHitbox(targetAABB, standPrecision);
			Optional<Vec3> clipOptional = precisionAABB.clip(startingPos, endPos);
			if (precisionAABB.contains(startingPos)) {
				clippedTargets.add(new EntityClip(
						new ActionTarget(potentialTarget).withClipPos(Optional.of(clipOptional.orElse(startingPos))), 0.0D));
			}
			else if (clipOptional.isPresent()) {
				Vec3 clipVec = clipOptional.get();
				double clipDistanceSqr = startingPos.distanceToSqr(clipVec);
				if (clipDistanceSqr < maxDistanceSqr || maxDistanceSqr == 0.0D) {
					if (aiming != null && potentialTarget.getRootVehicle() == aiming.getRootVehicle() && !potentialTarget.canRiderInteract()) {
						if (maxDistanceSqr == 0.0D) {
							clippedTargets.add(new EntityClip(
									new ActionTarget(potentialTarget).withClipPos(Optional.of(clipVec)), 0.0D));
						}
					}
					else {
						clippedTargets.add(new EntityClip(
								new ActionTarget(potentialTarget).withClipPos(Optional.of(clipVec)), clipDistanceSqr));
					}
				}
			}
		}
		clippedTargets.sort(Comparator.comparingDouble(EntityClip::distanceSqr));
		// An occluded part must not consume its body's place in the result.
		var seen = new HashSet<Entity>();
		return clippedTargets.stream()
				.map(EntityClip::target)
				.filter(visible)
				.filter(hit -> seen.add(hit.getMainEntity()))
				.toList();
	}

	/**
	 * What the ray meets first. Blocks stop it unless the skill in progress goes through walls
	 * ({@link StandSkillWalls#wallsHideEntities(Entity)}).
	 */
	public static ActionTarget clip(Vec3 startingPos, Vec3 directionVec, double blockMaxRange, double entityMaxRange, 
			Level level, Predicate<Entity> entityFilter, @Nullable Entity aiming, double standPrecision) {
		return clip(startingPos, directionVec, blockMaxRange, entityMaxRange, level, entityFilter, aiming, standPrecision,
				StandSkillWalls.wallsHideEntities(aiming));
	}

	/** @param blockMode as in {@link #clip(Vec3, Vec3, double, double, Level, Predicate, Entity, double, boolean, double, ClipContext.Block)} */
	public static ActionTarget clip(Vec3 startingPos, Vec3 directionVec, double blockMaxRange, double entityMaxRange,
			Level level, Predicate<Entity> entityFilter, @Nullable Entity aiming, double standPrecision,
			ClipContext.Block blockMode) {
		return clip(startingPos, directionVec, blockMaxRange, entityMaxRange, level, entityFilter, aiming, standPrecision,
				StandSkillWalls.wallsHideEntities(aiming), 0, blockMode);
	}

	/**
	 * @param wallsHideEntities false: the entity search runs the whole entity range through blocks, as the 1.16
	 * entity rays did, and an entity it finds comes before the block
	 */
	public static ActionTarget clip(Vec3 startingPos, Vec3 directionVec, double blockMaxRange, double entityMaxRange, 
			Level level, Predicate<Entity> entityFilter, @Nullable Entity aiming, double standPrecision,
			boolean wallsHideEntities) {
		return clip(startingPos, directionVec, blockMaxRange, entityMaxRange, level, entityFilter, aiming, standPrecision,
				wallsHideEntities, 0);
	}

	/**
	 * @param entityInflate added to each entity's pick radius, as 1.16 JojoModUtil.rayTraceMultipleEntities grew the
	 * boxes by its rayTraceInflate
	 */
	public static ActionTarget clip(Vec3 startingPos, Vec3 directionVec, double blockMaxRange, double entityMaxRange,
			Level level, Predicate<Entity> entityFilter, @Nullable Entity aiming, double standPrecision,
			boolean wallsHideEntities, double entityInflate) {
		return clip(startingPos, directionVec, blockMaxRange, entityMaxRange, level, entityFilter, aiming, standPrecision,
				wallsHideEntities, entityInflate, ClipContext.Block.COLLIDER);
	}

	/**
	 * @param blockMode the shapes the block target is found by: OUTLINE for what a crosshair meets (the vanilla pick, so
	 * grass, a flower or a torch) and for 1.16's OUTLINE rays, COLLIDER for 1.16's COLLIDER rays. The walls that hide
	 * entities are the blocks with a collision shape in either mode.
	 */
	public static ActionTarget clip(Vec3 startingPos, Vec3 directionVec, double blockMaxRange, double entityMaxRange,
			Level level, Predicate<Entity> entityFilter, @Nullable Entity aiming, double standPrecision,
			boolean wallsHideEntities, double entityInflate, ClipContext.Block blockMode) {
		boolean hitFluids = false;
		CollisionContext entityCtx = aiming != null ? CollisionContext.of(aiming) : CollisionContext.empty();

		double maxRange = Math.max(blockMaxRange, entityMaxRange);


		// raytrace blocks

		Vec3 endPosBlocks = startingPos.add(directionVec.x * blockMaxRange, directionVec.y * blockMaxRange, directionVec.z * blockMaxRange);
		ClipContext.Fluid fluidMode = hitFluids ? ClipContext.Fluid.ANY : ClipContext.Fluid.NONE;
		BlockHitResult blockHitResult = clipBlocks(new ClipContext(startingPos, endPosBlocks, blockMode, fluidMode, entityCtx), level);
		BlockHitResult wallHitResult = blockMode == ClipContext.Block.COLLIDER || !wallsHideEntities ? blockHitResult
				: clipBlocks(new ClipContext(startingPos, endPosBlocks, ClipContext.Block.COLLIDER, fluidMode, entityCtx), level);

		maxRange = entityMaxRange;
		AABB blockHitAABB = null;

		if (blockHitResult.getType() != HitResult.Type.MISS) {
			blockHitAABB = new AABB(blockHitResult.getBlockPos());
		}
		if (wallsHideEntities && wallHitResult.getType() != HitResult.Type.MISS) {
			Vec3 wallClipPos = new AABB(wallHitResult.getBlockPos()).clip(startingPos, endPosBlocks).orElse(wallHitResult.getLocation());
			maxRange = Math.min(maxRange, Math.sqrt(wallClipPos.distanceToSqr(startingPos)));
		}


		// raytrace entities
		
		Vec3 requested = startingPos.add(directionVec.x * maxRange, directionVec.y * maxRange, directionVec.z * maxRange);
		Vec3 endPosEntities = loadedEnd(level, startingPos, requested);
		if (endPosEntities == startingPos) return ActionTarget.EMPTY;
		if (endPosEntities != requested) maxRange = startingPos.distanceTo(endPosEntities);
		AABB boundingBox = new AABB(startingPos, endPosEntities).inflate(1.0, 1.0, 1.0);

		double closestEntityDistSqr = maxRange * maxRange;
		Entity closestEntity = null;
		Vec3 closestEntityPos = null;
		AABB entityHitAABB = null;

		for (Entity potentialTarget : TargetContacts.candidates(level, aiming, boundingBox,
				PerceptionBlockers.perceivedBy(aiming, entityFilter, PerceptionBlockers.Sight.AIM))) {
			AABB targetAABB = potentialTarget.getBoundingBox().inflate(potentialTarget.getPickRadius() + entityInflate);
			AABB precisionAABB = standPrecisionTargetHitbox(targetAABB, standPrecision);
			
			if (targetAABB.contains(startingPos)) {
				if (closestEntityDistSqr >= 0.0) {
					closestEntity = potentialTarget;
					Optional<Vec3> clip = targetAABB.clip(startingPos, endPosEntities);
					closestEntityPos = clip.orElse(startingPos);
					closestEntityDistSqr = 0.0;
					entityHitAABB = targetAABB;
				}
			}
			else {
				Optional<Vec3> precisionClip;
				if (precisionAABB.contains(startingPos)) {
					precisionClip = Optional.of(startingPos);
				}
				else {
					precisionClip = precisionAABB.clip(startingPos, endPosEntities);
				}
				if (precisionClip.isPresent()) {
					Optional<Vec3> clip = targetAABB.clip(startingPos, endPosEntities);
					Vec3 clipPos;
					if (clip.isPresent()) clipPos = clip.get();
					else {
						Vec3 point = precisionClip.get();
						clipPos = new Vec3(
								Mth.clamp(point.x, targetAABB.minX, targetAABB.maxX),
								Mth.clamp(point.y, targetAABB.minY, targetAABB.maxY),
								Mth.clamp(point.z, targetAABB.minZ, targetAABB.maxZ));
					}
					
					double distSqr = startingPos.distanceToSqr(clipPos);
					if (distSqr < closestEntityDistSqr) {
						closestEntity = potentialTarget;
						closestEntityPos = clipPos;
						closestEntityDistSqr = distSqr;
						entityHitAABB = targetAABB;
					}
				}
			}
		}

		ActionTarget entityHitResult = closestEntity == null ? null : new ActionTarget(closestEntity).withClipPos(Optional.ofNullable(closestEntityPos));


		ActionTarget hitResult;
		AABB hitResultAABB;
		if (entityHitResult != null) {
			hitResult = entityHitResult;
			maxRange = entityMaxRange;
			hitResultAABB = entityHitAABB;
		}
		else {
			hitResult = ActionTarget.fromVanilla(blockHitResult);
			maxRange = blockMaxRange;
			hitResultAABB = blockHitAABB;
		}

		// filter out if it's too far

		if (hitResult.getType() != ActionTarget.TargetType.EMPTY) {
			if (hitResultAABB.distanceToSqr(startingPos) > maxRange * maxRange) {
//				Vec3 pos = hitResultAABB.getCenter();
//				Direction direction = Direction.getApproximateNearest(pos.x - startingPos.x, pos.y - startingPos.y, pos.z - startingPos.z);
				hitResult = ActionTarget.EMPTY;
			}
		}

		return hitResult;
	}
	
	public static AABB standPrecisionTargetHitbox(AABB aabb, double precision) {
		if (precision > 4) {
			double scale = precision / 5 + 0.2;

			double xSize = aabb.getXsize();
			double ySize = aabb.getYsize();
			double zSize = aabb.getZsize();

			aabb = AABBUtil.scale(aabb, 
					Math.min(scale, 1 + 4 / xSize), 
					Math.min(scale, 1 + 4 / ySize), 
					Math.min(scale, 1 + 4 / zSize));
		}
		return aabb;
	}
	
	// Entity picks can travel farther than the block ray, even through walls. Stop at the first missing column.
	private static Vec3 loadedEnd(Level level, Vec3 from, Vec3 to) {
		if (level.isClientSide()) return to;
		int x = Mth.floor(from.x) >> 4, z = Mth.floor(from.z) >> 4;
		if (x == (Mth.floor(to.x) >> 4) && z == (Mth.floor(to.z) >> 4)) {
			return level.getChunkSource().getChunkNow(x, z) == null ? from : to;
		}
		return BlockGetter.traverseBlocks(new Vec3(from.x / 16, 0, from.z / 16), new Vec3(to.x / 16, 0, to.z / 16),
				level.getChunkSource(), (chunks, column) -> chunks.getChunkNow(column.getX(), column.getZ()) != null
						? null : beforeColumn(from, to, column.getX(), column.getZ()), chunks -> to);
	}

	@Nullable
	private static Vec3 beforeColumn(Vec3 from, Vec3 to, int x, int z) {
		double dx = to.x - from.x, dz = to.z - from.z;
		double tx = dx == 0 ? Double.NEGATIVE_INFINITY : (16.0 * (dx > 0 ? x : x + 1) - from.x) / dx;
		double tz = dz == 0 ? Double.NEGATIVE_INFINITY : (16.0 * (dz > 0 ? z : z + 1) - from.z) / dz;
		double entry = Math.max(tx, tz);
		// traverseBlocks probes a little behind the start, including when facing away from a border.
		if (entry < 0 && (x != (Mth.floor(from.x) >> 4) || z != (Mth.floor(from.z) >> 4))) return null;
		if (entry <= 0) return from;
		if (entry > 1) return to;
		return from.lerp(to, Math.max(0, entry - 1.0E-7 / Math.max(Math.abs(dx), Math.abs(dz))));
	}

	public static BlockHitResult clipBlocks(ClipContext blockClipCtx, Level level) {
		return BlockGetter.traverseBlocks(blockClipCtx.getFrom(), blockClipCtx.getTo(), blockClipCtx, 
				(ClipContext ctx, BlockPos blockPos) -> {
					int x = blockPos.getX() >> 4, z = blockPos.getZ() >> 4;
					if (!level.isClientSide() && level.getChunkSource().getChunkNow(x, z) == null) {
						Vec3 end = beforeColumn(ctx.getFrom(), ctx.getTo(), x, z);
						if (end == null) return null;
						Vec3 back = ctx.getFrom().subtract(ctx.getTo());
						return BlockHitResult.miss(end, Direction.getNearest(back.x, back.y, back.z), BlockPos.containing(end));
					}
					BlockState blockState = level.getBlockState(blockPos);
					FluidState fluidState = level.getFluidState(blockPos);
					Vec3 from = ctx.getFrom();
					Vec3 to = ctx.getTo();

					VoxelShape blockShape = ctx.getBlockShape(blockState, level, blockPos);
					BlockHitResult blockClip = blockShape.clip(from, to, blockPos);
					if (blockClip != null) {
						BlockHitResult blockI9nClip = blockState.getInteractionShape(level, blockPos).clip(from, to, blockPos);
						if (blockI9nClip != null
								&& blockI9nClip.getLocation().subtract(from).lengthSqr() < blockClip.getLocation().subtract(from).lengthSqr()) {
							blockClip = blockClip.withDirection(blockI9nClip.getDirection());
						}
					}

					VoxelShape fluidShape = ctx.getFluidShape(fluidState, level, blockPos);
					BlockHitResult fluidClip = fluidShape.clip(from, to, blockPos);

					double blockDist = blockClip == null ? Double.MAX_VALUE : ctx.getFrom().distanceToSqr(blockClip.getLocation());
					double fluidDist = fluidClip == null ? Double.MAX_VALUE : ctx.getFrom().distanceToSqr(fluidClip.getLocation());
					return blockDist <= fluidDist ? blockClip : fluidClip;
				}, 
				(ClipContext ctx) -> {
					Vec3 clipVec = ctx.getFrom().subtract(ctx.getTo());
					return BlockHitResult.miss(ctx.getTo(), Direction./*getApproximateNearest*/getNearest(clipVec.x, clipVec.y, clipVec.z), BlockPos.containing(ctx.getTo()));
				});
	}

	private static class EntityClip {
		private final ActionTarget target;
		private final double distanceSqr;

		private EntityClip(ActionTarget target, double distanceSqr) {
			this.target = target;
			this.distanceSqr = distanceSqr;
		}

		private ActionTarget target() {
			return target;
		}

		private double distanceSqr() {
			return distanceSqr;
		}
	}

}
