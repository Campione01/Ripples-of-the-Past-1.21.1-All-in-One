package rotp.core.api.entity;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/**
 * Motion that an entity action or a projectile, ticked on both sides, gives a body each tick. A player, and a vehicle a
 * player steers, is moved by that player's own client alone: a motion the server sends there comes a tick late, already cut
 * by the server's own gravity and friction, so that hanging still becomes a slow fall. 1.16 sent none.
 */
public final class SteeredMotion {
	private SteeredMotion() {}

	/**
	 * Sets the body's motion, in blocks per tick. Called on both sides with the same motion: a client sets it on what it
	 * moves itself, the server on every body, and tells the clients as {@link #tellClients} does.
	 */
	public static void set(Entity body, Vec3 motion) {
		if (body.level().isClientSide() && !body.isControlledByLocalInstance()) {
			return;
		}
		body.setDeltaMovement(motion);
		tellClients(body);
	}

	/** Has the server send the body's motion to the clients, unless a player's client moves it. Nothing on a client. */
	public static void tellClients(Entity body) {
		if (!body.level().isClientSide() && !isMovedByItsClient(body)) {
			body.hurtMarked = true;
		}
	}

	/** Whether the body is a player or steered by one. Either side. */
	public static boolean isMovedByItsClient(Entity body) {
		return body instanceof Player || body.getControllingPassenger() instanceof Player;
	}
}
