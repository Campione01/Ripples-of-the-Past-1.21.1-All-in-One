package rotp.core.subsystems.target;

import javax.annotation.Nullable;

import rotp.core.api.stand.StandUserSize;
import rotp.core.api.world.FinishedChunks;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;

import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * The 1.16 range rule of an action with an entity target (Action.checkRangeAndTarget).
 */
public final class ActionTargetRange {
	/** 1.16 Action.getMaxRangeSqEntityTarget and getMaxRangeSqBlockTarget, unless an action overrides them. */
	public static final double DEFAULT_ENTITY_RANGE_SQ = 64.0D;
	public static final double DEFAULT_BLOCK_RANGE_SQ = 100.0D;

	private ActionTargetRange() {}

	public static double scaledRangeSq(LivingEntity user, double baseSq) {
		double scale = StandUserSize.power(user).reachScale();
		return baseSq * scale * scale;
	}

	/** For a Stand's own move, whose performer is the Stand while it is out and its user otherwise. */
	public static double scaledStandRangeSq(LivingEntity performer, double baseSq) {
		double scale = StandUserSize.stand(performer).reachScale();
		return baseSq * scale * scale;
	}

	public static double scaledLongRangeSq(LivingEntity user, double baseSq) {
		double scale = StandUserSize.power(user).rangeScale();
		return baseSq * scale * scale;
	}

	/** 1.16 StandAction.getPerformer: the Stand while it is out, its user otherwise. */
	public static LivingEntity standPerformer(LivingEntity user) {
		StandPower power = user != null ? StandPower.get(user) : null;
		StandEntity stand = power != null ? power.getSummonedStandEntity() : null;
		return stand != null ? stand : user;
	}

	/**
	 * Whose eyes and look a Stand's move goes by: the Stand's own while its user steers it from afar, whose body then
	 * stands level and still, and its user's otherwise. Every read of a look for a Stand's move asks here. Both sides.
	 * @param user the Stand's user
	 * @return null only for a null user
	 */
	public static LivingEntity standLooker(LivingEntity user) {
		return standPerformer(user) instanceof StandEntity stand ? standLooker(stand, user) : user;
	}

	/**
	 * {@link #standLooker(LivingEntity)} for a move that knows its Stand, one of another Stand slot too.
	 * @param stand null for none out: its user then
	 */
	public static LivingEntity standLooker(@Nullable StandEntity stand, LivingEntity user) {
		return stand != null && stand.isManuallyControlled() ? stand : user;
	}

	/**
	 * 1.16 JojoModUtil.getDistance: from the entity's eyes to where a line towards the box's centre, taken at the
	 * entity's proportional eye height, enters the box, less half the entity's width. -1 when that line misses.
	 */
	public static double getDistance(Entity entity, AABB targetAabb) {
		Vec3 startPos = entity.getEyePosition(1.0F);
		if (targetAabb.contains(startPos)) {
			return 0.0D;
		}
		Vec3 endPos = new Vec3(
				Mth.lerp(0.5D, targetAabb.minX, targetAabb.maxX),
				Mth.lerp(entity.getBbHeight() == 0.0F ? 0.0D : entity.getEyeHeight() / entity.getBbHeight(),
						targetAabb.minY, targetAabb.maxY),
				Mth.lerp(0.5D, targetAabb.minZ, targetAabb.maxZ));
		return targetAabb.clip(startPos, endPos)
				.map(clipVec -> startPos.distanceTo(clipVec) - entity.getBbWidth() / 2)
				.orElse(-1.0D);
	}

	/**
	 * 1.16 Action.checkRangeAndTarget with getMaxRangeSqEntityTarget() == maxRangeSq:
	 * the squared range is quartered when the performer has no line of sight to the target.
	 */
	public static boolean isEntityWithinRange(LivingEntity performer, Entity target, double maxRangeSq) {
		double rangeSq = performer.hasLineOfSight(target) ? maxRangeSq : maxRangeSq / 4.0D;
		double distance = getDistance(performer, target.getBoundingBox());
		return distance * distance <= rangeSq;
	}

	/**
	 * 1.16 Action.checkRangeAndTarget for a block target: the distance to the bounds of the block's shape, with no
	 * line of sight rule. A block without a shape is out of range, and so is one in a chunk the level has not loaded,
	 * which is not read: a client's aim can name any block, and reading it would load its chunk.
	 */
	public static boolean isBlockWithinRange(LivingEntity performer, Level level, BlockPos pos, double maxRangeSq) {
		if (!FinishedChunks.isReady(level, pos)) {
			return false;
		}
		VoxelShape shape = level.getBlockState(pos).getShape(level, pos);
		if (shape.isEmpty()) {
			return false;
		}
		double distance = getDistance(performer, shape.bounds().move(pos));
		return distance * distance <= maxRangeSq;
	}

	public static boolean isTargetWithinRange(LivingEntity performer, ActionTarget target, Level level) {
		return isTargetWithinRange(performer, target, level, DEFAULT_ENTITY_RANGE_SQ, DEFAULT_BLOCK_RANGE_SQ);
	}

	/** The default ranges of a Stand's own move, which grow and shrink with its user. */
	public static boolean isStandTargetWithinRange(LivingEntity performer, ActionTarget target, Level level) {
		return isTargetWithinRange(performer, target, level,
				scaledStandRangeSq(performer, DEFAULT_ENTITY_RANGE_SQ), scaledStandRangeSq(performer, DEFAULT_BLOCK_RANGE_SQ));
	}

	/** 1.16 Action.checkRangeAndTarget for the target under the crosshair; nothing is in range of an empty one. */
	public static boolean isTargetWithinRange(LivingEntity performer, ActionTarget target, Level level,
			double entityRangeSq, double blockRangeSq) {
		if (performer == null || target == null || target.isEmpty(level)) {
			return false;
		}
		return switch (target.getType()) {
			case ENTITY -> isEntityWithinRange(performer, target.getEntity(), entityRangeSq);
			case BLOCK -> isBlockWithinRange(performer, level, target.getBlockPos(), blockRangeSq);
			default -> false;
		};
	}

	/**
	 * 1.16 Action.checkRangeAndTarget answers an entity target beyond the range with "target_too_far", before the
	 * action looks at what kind of entity it is. False without an entity target.
	 */
	public static boolean isEntityTargetOutOfRange(LivingEntity performer, ActionTarget target, double maxRangeSq) {
		if (target == null || target.getType() != ActionTarget.TargetType.ENTITY) {
			return false;
		}
		Entity entity = target.getEntity();
		return entity != null && !isEntityWithinRange(performer, entity, maxRangeSq);
	}
}
