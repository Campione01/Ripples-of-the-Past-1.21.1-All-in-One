package rotp.core.api.world;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.Predicate;

import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Server-thread landing queries on finished terrain. Coordinates are feet in blocks. Supply the dimensions after
 * the move and the body for collision and breathing rules. A null body is assumed to drown with its eyes submerged.
 * No query moves the body or loads land.
 */
public final class StandingPlaces {
	private static final double CONTACT = 1.0E-5D;

	private StandingPlaces() {}

	/** Server side. Upper bound in blocks for the top of a body starting at startY, including starts above a roof. */
	public static int ceiling(Level level, double startY) {
		int roof = level.getMinBuildHeight() + level.dimensionType().logicalHeight();
		return startY < roof ? roof : level.getMaxBuildHeight();
	}

	/** Server side. Is the whole box in bounds for startY in blocks, on terrain ready for collision queries? */
	public static boolean withinBounds(Level level, AABB box, double startY) {
		var border = level.getWorldBorder();
		if (box.minY <= level.getMinBuildHeight() || box.maxY > ceiling(level, startY)
				|| box.minX < border.getMinX() || box.maxX > border.getMaxX()
				|| box.minZ < border.getMinZ() || box.maxZ > border.getMaxZ()) {
			return false;
		}
		return FinishedChunks.areReadyForCollision(level, BlockPos.containing(box.minX - CONTACT, box.minY, box.minZ - CONTACT),
				BlockPos.containing(box.maxX + CONTACT, box.maxY, box.maxZ + CONTACT));
	}

	/** Server side. Can the body stand here without burning or drowning? Feet and startY are in blocks. */
	public static boolean canStand(Level level, @Nullable Entity body, EntityDimensions size, Vec3 feet, double startY) {
		AABB box = size.makeBoundingBox(feet);
		return clear(level, body, box, startY, feet.y + size.eyeHeight())
				&& !level.noBlockCollision(body, box.move(0, -CONTACT, 0));
	}

	/** Server side. For moves that permit air, check the same body, feet and startY in blocks without requiring ground. */
	public static boolean isClear(Level level, @Nullable Entity body, EntityDimensions size, Vec3 feet, double startY) {
		return clear(level, body, size.makeBoundingBox(feet), startY, feet.y + size.eyeHeight());
	}

	/**
	 * Server side. For a move that already allows submersion, check a free box and no lava at or under it.
	 * Feet and startY are in blocks. A null body uses ordinary block collision. No floor is required.
	 */
	public static boolean freeWithoutLava(Level level, @Nullable Entity body, EntityDimensions size, Vec3 feet, double startY) {
		return clear(level, body, size.makeBoundingBox(feet), startY, null);
	}

	private static boolean clear(Level level, @Nullable Entity body, AABB box, double startY, @Nullable Double eyeY) {
		if (!withinBounds(level, box, startY) || !level.noCollision(body, box)) {
			return false;
		}
		BlockPos low = BlockPos.containing(box.minX, box.minY - CONTACT, box.minZ);
		BlockPos high = BlockPos.containing(Math.nextDown(box.maxX), Math.nextDown(box.maxY), Math.nextDown(box.maxZ));
		for (BlockPos pos : BlockPos.betweenClosed(low, high)) {
			var state = level.getBlockState(pos);
			if (state.getFluidState().is(FluidTags.LAVA)) return false;
			if (eyeY != null && (state.is(Blocks.MAGMA_BLOCK) || state.is(BlockTags.FIRE)
					|| body != null && body.getType().isBlockDangerous(state))) {
				return false;
			}
		}
		if (eyeY == null) return true;
		Vec3 center = box.getCenter();
		BlockPos eyes = BlockPos.containing(center.x, eyeY, center.z);
		var fluid = level.getFluidState(eyes);
		if (fluid.isEmpty() || eyeY >= eyes.getY() + fluid.getHeight(level, eyes)) return true;
		if (body instanceof LivingEntity living) return !living.canDrownInFluidType(fluid.getFluidType());
		return body != null;
	}

	/**
	 * Server side. Try the exact feet, then the nearest supported cell center. Bounds count cells each way in X/Z,
	 * down and up from the requested cell. startY is the initial feet height in blocks. Returns null if none fits.
	 */
	@Nullable
	public static Vec3 find(Level level, @Nullable Entity body, EntityDimensions size, Vec3 near,
			double startY, int horizontal, int down, int up) {
		return find(level, body, size, near, startY, horizontal, down, up, feet -> true);
	}

	/**
	 * As {@link #find(Level, Entity, EntityDimensions, Vec3, double, int, int, int)} on the server, with an additional
	 * caller rule on safe feet in blocks, nearest first. Returns null if no place meets both rules.
	 */
	@Nullable
	public static Vec3 find(Level level, @Nullable Entity body, EntityDimensions size, Vec3 near,
			double startY, int horizontal, int down, int up, Predicate<Vec3> accept) {
		if (canStand(level, body, size, near, startY) && accept.test(near)) {
			return near;
		}
		BlockPos center = BlockPos.containing(near);
		List<Vec3> places = new ArrayList<>();
		for (BlockPos cell : BlockPos.betweenClosed(center.offset(-horizontal, -down, -horizontal),
				center.offset(horizontal, up, horizontal))) {
			if (!level.isInWorldBounds(cell) || !FinishedChunks.areReadyForCollision(level, cell, cell)) {
				continue;
			}
			double floor = level.getBlockFloorHeight(cell);
			if (!Double.isFinite(floor) || floor < 0 || floor >= 1) {
				continue;
			}
			Vec3 feet = Vec3.atBottomCenterOf(cell).add(0, floor, 0);
			if (!feet.equals(near)) {
				places.add(feet);
			}
		}
		places.sort(Comparator.comparingDouble(near::distanceToSqr));
		for (Vec3 feet : places) {
			if (canStand(level, body, size, feet, startY) && accept.test(feet)) {
				return feet;
			}
		}
		return null;
	}
}
