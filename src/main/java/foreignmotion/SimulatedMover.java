package foreignmotion;

import java.util.Map;
import java.util.WeakHashMap;
import java.util.function.Consumer;

import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

/**
 * Stands in for another mod's own movement of a player, outside the core's packages: the core takes what it does to a
 * player's motion as another mod's. Each method is what such a mod does in one tick.
 */
public final class SimulatedMover {
	public static final double DASH = 0.5;
	public static final double THRUST = 0.02;
	public static final float STEERING = 0.02F;
	public static final double HOVER = -0.05;
	public static final double JETPACK_PUSH = 0.1;
	public static final double JETPACK_CAP = 0.3;
	public static final double LIFT = 0.08;
	public static final double SUPPORT = 0.04;
	public static final double BRAKE = 0.5;
	public static final double ZIPLINE = 0.2;
	public static final double SHOVE = 0.2;
	public static final double HOLD = 0.1;
	public static final double DOUBLE_JUMP = 0.42;
	private static final Map<Player, Consumer<Player>> AT_TICK_START = new WeakHashMap<>();
	private static final Consumer<PlayerTickEvent.Pre> LISTENER = SimulatedMover::onTickStart;

	private SimulatedMover() {}

	/** Sets the velocity along z, keeping the vertical. */
	public static void dash(Player player) {
		Vec3 motion = player.getDeltaMovement();
		player.setDeltaMovement(0.0, motion.y, DASH);
	}

	public static void thrust(Player player) {
		player.push(0.0, 0.0, THRUST);
	}

	/** The thrust as a write of what it read with the push added. */
	public static void thrustByWrite(Player player) {
		player.setDeltaMovement(player.getDeltaMovement().add(0.0, 0.0, THRUST));
	}

	/** Steers the player forward as its own input would. */
	public static void steer(Player player) {
		player.moveRelative(STEERING, new Vec3(0.0, 0.0, 1.0));
	}

	/** Reads the vertical velocity, as such a mod does before it decides what to do. */
	public static double verticalSpeed(Player player) {
		return player.getDeltaMovement().y;
	}

	/** Keeps a fall no faster than HOVER. Returns the vertical velocity it read. */
	public static double hover(Player player) {
		Vec3 motion = player.getDeltaMovement();
		if (motion.y < HOVER) {
			player.setDeltaMovement(motion.x, HOVER, motion.z);
		}
		return motion.y;
	}

	/** A jetpack's thrust: what it read raised by its push, up to its cap. Returns the vertical velocity it read. */
	public static double jetpack(Player player) {
		Vec3 motion = player.getDeltaMovement();
		player.setDeltaMovement(motion.x, Math.min(motion.y + JETPACK_PUSH, JETPACK_CAP), motion.z);
		return motion.y;
	}

	/** Lifts against gravity. */
	public static void lift(Player player) {
		player.addDeltaMovement(new Vec3(0.0, LIFT, 0.0));
	}

	/** Holds up half the weight. */
	public static void support(Player player) {
		player.addDeltaMovement(new Vec3(0.0, SUPPORT, 0.0));
	}

	/** The support as a write of what it read with the lift added. */
	public static void supportByWrite(Player player) {
		player.setDeltaMovement(player.getDeltaMovement().add(0.0, SUPPORT, 0.0));
	}

	/** A drag of its own on the fall: the vertical velocity it read, times BRAKE. */
	public static void brake(Player player) {
		Vec3 motion = player.getDeltaMovement();
		player.setDeltaMovement(motion.x, motion.y * BRAKE, motion.z);
	}

	public static void zipline(Player player) {
		player.move(MoverType.SELF, new Vec3(0.0, 0.0, ZIPLINE));
	}

	/** Shoves the player along z as a shulker box's lid does: a push from the world, not the player's own move. */
	public static void shove(Player player) {
		player.move(MoverType.SHULKER_BOX, new Vec3(0.0, 0.0, SHOVE));
	}

	/** Sets the vertical velocity to HOLD, keeping the horizontal. */
	public static void hold(Player player) {
		Vec3 motion = player.getDeltaMovement();
		player.setDeltaMovement(motion.x, HOLD, motion.z);
	}

	public static void doubleJump(Player player) {
		Vec3 motion = player.getDeltaMovement();
		player.setDeltaMovement(motion.x, DOUBLE_JUMP, motion.z);
	}

	/** Runs the move at the start of each of the player's ticks, from PlayerTickEvent.Pre, until {@link #stopAll}. */
	public static void atTickStart(Player player, Consumer<Player> move) {
		if (AT_TICK_START.isEmpty()) {
			NeoForge.EVENT_BUS.addListener(PlayerTickEvent.Pre.class, LISTENER);
		}
		AT_TICK_START.put(player, move);
	}

	public static void stopAll() {
		if (!AT_TICK_START.isEmpty()) {
			AT_TICK_START.clear();
			NeoForge.EVENT_BUS.unregister(LISTENER);
		}
	}

	private static void onTickStart(PlayerTickEvent.Pre event) {
		Consumer<Player> move = AT_TICK_START.get(event.getEntity());
		if (move != null) {
			move.accept(event.getEntity());
		}
	}
}
