package rotp.core.subsystems.history.area;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;

import javax.annotation.Nullable;

import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.subsystems.history.apply.Recovery;

import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.monster.Shulker;
import net.minecraft.world.entity.vehicle.DismountHelper;
import net.minecraft.world.entity.vehicle.VehicleEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Takes living bodies and vehicles out of blocks that have come to stand where they are: to the nearest free spot with
 * a floor, else straight up to the surface. Who was in a block before the write is none of its business; loose items the
 * game pushes out by itself.
 */
final class AreaRoom {
	private static final int NEAR_BLOCKS = 3;
	private static final int FAR_BLOCKS = 8;
	/** Touching a wall is not standing in it. */
	private static final double TOUCH_BLOCKS = 1.0E-3;
	private static final List<BlockPos> OFFSETS = BlockPos.betweenClosedStream(-FAR_BLOCKS, -FAR_BLOCKS, -FAR_BLOCKS,
			FAR_BLOCKS, FAR_BLOCKS, FAR_BLOCKS).map(BlockPos::immutable)
			.filter(offset -> offset.distSqr(BlockPos.ZERO) <= FAR_BLOCKS * FAR_BLOCKS)
			// of two as near as each other the higher one: people climb out more easily than they dig
			.sorted(Comparator.<BlockPos>comparingDouble(offset -> offset.distSqr(BlockPos.ZERO))
					.thenComparingInt(offset -> -offset.getY())).toList();

	private record Moved(Entity body, Vec3 from) {}

	private final ServerLevel level;
	/** Everything the write changes lies in here; null if it changes no block. */
	@Nullable private final AABB changed;
	private final Set<Entity> stuckBefore = Collections.newSetFromMap(new IdentityHashMap<>());
	private final List<Moved> moved = new ArrayList<>();

	/** Before the write. */
	AreaRoom(ServerLevel level, AreaDelta delta) {
		this.level = level;
		this.changed = bounds(delta);
		if (changed != null) {
			for (Entity body : bodies()) {
				if (isStuck(level, body)) {
					stuckBefore.add(body);
				}
			}
		}
	}

	@Nullable
	private static AABB bounds(AreaDelta delta) {
		AABB bounds = null;
		for (ChunkDelta part : delta.cells()) {
			if (part.size() == 0) {
				continue;
			}
			// the cells run from the bottom up
			AABB own = new AABB(part.chunk.getMinBlockX(), part.pos(0).getY(), part.chunk.getMinBlockZ(),
					part.chunk.getMaxBlockX() + 1, part.pos(part.size() - 1).getY() + 1, part.chunk.getMaxBlockZ() + 1);
			bounds = bounds == null ? own : bounds.minmax(own);
		}
		return bounds;
	}

	/** Each once, with its riders, by whatever carries them all. */
	private List<Entity> bodies() {
		return level.getEntities((Entity) null, changed, entity -> !entity.isPassenger() && !entity.isSpectator()
				&& !entity.noPhysics && !entity.isMultipartEntity()
				&& (entity instanceof LivingEntity || entity instanceof VehicleEntity)
				&& !(entity instanceof StandEntity) && !(entity instanceof Shulker)
				&& !(entity instanceof ArmorStand stand && stand.isMarker()));
	}

	private static boolean isStuck(ServerLevel level, Entity body) {
		return !fits(level, body, Vec3.ZERO);
	}

	private static boolean fits(ServerLevel level, Entity body, Vec3 shift) {
		return body.getSelfAndPassengers().allMatch(entity -> {
			AABB box = entity.getBoundingBox().deflate(TOUCH_BLOCKS).move(shift);
			return entity.noPhysics || level.noBlockCollision(entity, box);
		});
	}

	/**
	 * After the write.
	 *
	 * @param belongs who stands where they are by the same right as the blocks around them, stuck or not
	 */
	void make(Predicate<Entity> belongs) {
		if (changed == null) {
			return;
		}
		for (Entity body : bodies()) {
			if (stuckBefore.contains(body) || belongs.test(body) || !isStuck(level, body)) {
				continue;
			}
			Vec3 spot = freeSpot(level, body);
			if (spot != null) {
				moved.add(new Moved(body, body.position()));
				move(body, spot);
			}
		}
	}

	/** Takes a body out of the blocks it is in, if it is in any, with its riders and apart from any write. */
	static void free(ServerLevel level, Entity body) {
		Vec3 spot = isStuck(level, body) ? freeSpot(level, body) : null;
		if (spot != null) {
			move(body, spot);
		}
	}

	private static void move(Entity body, Vec3 spot) {
		body.getSelfAndPassengers().forEach(entity -> {
			if (entity instanceof ServerPlayer player && player.isSleeping()) {
				player.stopSleepInBed(true, true);
			}
			else if (entity instanceof LivingEntity living && living.isSleeping()) {
				living.stopSleeping();
			}
		});
		body.teleportTo(spot.x, spot.y, spot.z);
		body.getSelfAndPassengers().forEach(Entity::resetFallDistance);
	}

	/** Null if there is none: then they stay where they are, as somebody buried alive would. */
	@Nullable
	private static Vec3 freeSpot(ServerLevel level, Entity body) {
		BlockPos feet = body.blockPosition();
		// nobody who was below the roof of the Nether comes to stand on it
		int roof = level.getMinBuildHeight() + level.getLogicalHeight();
		int top = feet.getY() < roof ? Math.min(roof, level.getMaxBuildHeight()) : level.getMaxBuildHeight();
		Vec3 spot = nearest(level, body, feet, NEAR_BLOCKS, top);
		for (BlockPos above = feet.above(); spot == null && above.getY() < top; above = above.above()) {
			spot = freeAt(level, body, above, top);
		}
		return spot != null ? spot : nearest(level, body, feet, FAR_BLOCKS, top);
	}

	@Nullable
	private static Vec3 nearest(ServerLevel level, Entity body, BlockPos feet, int blocks, int top) {
		for (BlockPos offset : OFFSETS) {
			if (offset.distSqr(BlockPos.ZERO) > blocks * blocks) {
				return null;
			}
			Vec3 spot = freeAt(level, body, feet.offset(offset), top);
			if (spot != null) {
				return spot;
			}
		}
		return null;
	}

	@Nullable
	private static Vec3 freeAt(ServerLevel level, Entity body, BlockPos pos, int top) {
		if (pos.getY() < level.getMinBuildHeight() || pos.getY() >= top
				|| level.getChunkSource().getChunkNow(SectionPos.blockToSectionCoord(pos.getX()),
						SectionPos.blockToSectionCoord(pos.getZ())) == null) {
			return null;
		}
		Vec3 spot = DismountHelper.findSafeDismountLocation(body.getType(), level, pos, true);
		return spot != null && fits(level, body, spot.subtract(body.position())) ? spot : null;
	}

	void undo() {
		Recovery recovery = new Recovery();
		for (int index = moved.size() - 1; index >= 0; index--) {
			Moved step = moved.get(index);
			recovery.attempt(() -> step.body().teleportTo(step.from().x, step.from().y, step.from().z));
		}
		moved.clear();
		recovery.throwIfFailed();
	}

	/** The bodies that were moved, by whatever carries them. */
	List<Entity> moved() {
		return moved.stream().map(Moved::body).toList();
	}
}
