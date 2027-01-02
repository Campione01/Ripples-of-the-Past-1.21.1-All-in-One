package rotp.core.api.entity;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;

/**
 * Whether a body stands against a wall, for a move that holds on to one. The server cannot ask
 * {@link Entity#horizontalCollision} of a player: movement packets carry places already clipped at the wall, and a straight
 * climb up does not set it on the client either.
 */
public final class WallContact {
	/** Blocks: wider than what a clipped place is off the wall. */
	private static final double SIDE_REACH = 1.0E-3D;
	/** Blocks: floor and ceiling are no wall. */
	private static final double FLOOR_GAP = 1.0E-4D;

	private WallContact() {}

	/** Whether a block's shape touches the body at one of its sides. Either side, with the same answer. */
	public static boolean besideBody(Entity body) {
		AABB sides = body.getBoundingBox().deflate(0.0D, FLOOR_GAP, 0.0D).inflate(SIDE_REACH, 0.0D, SIDE_REACH);
		return body.level().getBlockCollisions(body, sides).iterator().hasNext();
	}
}
