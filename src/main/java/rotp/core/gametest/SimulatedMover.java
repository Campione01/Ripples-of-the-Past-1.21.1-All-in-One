package rotp.core.gametest;

import java.io.IOException;
import java.io.InputStream;
import java.util.function.Consumer;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.commons.ClassRemapper;
import org.objectweb.asm.commons.SimpleRemapper;

import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/**
 * Stands in for another mod's own movement of a player: each method is what such a mod does in one tick. The moves
 * themselves run in a copy of {@link ForeignMover} renamed out of the core's packages and defined by a class loader of
 * its own, so that the core takes them, as it takes another mod's, for none of its own or its add-ons', while the jar
 * holds no package outside the core's.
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
	private static final String IMPLEMENTATION = "rotp/core/gametest/ForeignMover";
	private static final String STAND_IN = "foreignmotion/ForeignMover";
	// The same code under another name: another mod's class, apart from the first.
	private static final String HANDLER = "foreignmotion/ForeignHandler";
	private static final Moves MOVES = standIn(STAND_IN);
	private static final Moves ANOTHER = standIn(HANDLER);

	private SimulatedMover() {}

	/** What another mod does to a player in a tick: {@link ForeignMover}. */
	public interface Moves {
		void dash(Player player);

		void thrust(Player player);

		void thrustByWrite(Player player);

		void steer(Player player);

		double verticalSpeed(Player player);

		double hover(Player player);

		double jetpack(Player player);

		void lift(Player player);

		void support(Player player);

		void supportByWrite(Player player);

		void brake(Player player);

		void zipline(Player player);

		void shove(Player player);

		void hold(Player player);

		void doubleJump(Player player);

		void writeBack(Player player, Vec3 kept);

		void atTickStart(Player player, Consumer<Player> move);

		void stopAll();

		void sendMotion(Player player, Vec3 motion);

		void sendOwnMotion(Player player);

		void sendReadMotion(Player player);

		void sendMotionToAll(Player player, Vec3 motion);

		void sendMotionToTrackers(Player player, Vec3 motion);
	}

	/** The class the moves run in, as a stack shows it. */
	public static Class<?> foreignClass() {
		return MOVES.getClass();
	}

	/** Sets the velocity along z, keeping the vertical. */
	public static void dash(Player player) {
		MOVES.dash(player);
	}

	public static void thrust(Player player) {
		MOVES.thrust(player);
	}

	/** The thrust as a write of what it read with the push added. */
	public static void thrustByWrite(Player player) {
		MOVES.thrustByWrite(player);
	}

	/** Steers the player forward as its own input would. */
	public static void steer(Player player) {
		MOVES.steer(player);
	}

	/** Reads the vertical velocity, as such a mod does before it decides what to do. */
	public static double verticalSpeed(Player player) {
		return MOVES.verticalSpeed(player);
	}

	/** Keeps a fall no faster than HOVER. Returns the vertical velocity it read. */
	public static double hover(Player player) {
		return MOVES.hover(player);
	}

	/** A jetpack's thrust: what it read raised by its push, up to its cap. Returns the vertical velocity it read. */
	public static double jetpack(Player player) {
		return MOVES.jetpack(player);
	}

	/** Lifts against gravity. */
	public static void lift(Player player) {
		MOVES.lift(player);
	}

	/** Holds up half the weight. */
	public static void support(Player player) {
		MOVES.support(player);
	}

	/** The support as a write of what it read with the lift added. */
	public static void supportByWrite(Player player) {
		MOVES.supportByWrite(player);
	}

	/** A drag of its own on the fall: the vertical velocity it read, times BRAKE. */
	public static void brake(Player player) {
		MOVES.brake(player);
	}

	public static void zipline(Player player) {
		MOVES.zipline(player);
	}

	/** Shoves the player along z as a shulker box's lid does: a push from the world, not the player's own move. */
	public static void shove(Player player) {
		MOVES.shove(player);
	}

	/** Sets the vertical velocity to HOLD, keeping the horizontal. */
	public static void hold(Player player) {
		MOVES.hold(player);
	}

	public static void doubleJump(Player player) {
		MOVES.doubleJump(player);
	}

	/**
	 * Writes back a velocity it was handed as it is kept, not as another mod reads it: a mixin handler of another mod
	 * that takes vanilla's own read of the velocity as a captured local and sets it again.
	 */
	public static void writeBack(Player player, Vec3 kept) {
		MOVES.writeBack(player, kept);
	}

	/** {@link #writeBack} by another mod than the one the other moves stand in for. */
	public static void writeBackByAnother(Player player, Vec3 kept) {
		ANOTHER.writeBack(player, kept);
	}

	/** Runs the move at the start of each of the player's ticks, from PlayerTickEvent.Pre, until {@link #stopAll}. */
	public static void atTickStart(Player player, Consumer<Player> move) {
		MOVES.atTickStart(player, move);
	}

	public static void stopAll() {
		MOVES.stopAll();
	}

	/**
	 * Sends the player a motion packet of this vector, in vanilla's units, leaving the server's velocity as it was: a
	 * kick or a dash its client makes, as SlashBlade's kick jump sends it.
	 */
	public static void sendMotion(Player player, Vec3 motion) {
		MOVES.sendMotion(player, motion);
	}

	/** Sends the player a motion packet built from the player itself. */
	public static void sendOwnMotion(Player player) {
		MOVES.sendOwnMotion(player);
	}

	/** Sends the player a motion packet of the velocity it reads. */
	public static void sendReadMotion(Player player) {
		MOVES.sendReadMotion(player);
	}

	/** Sends a motion packet of the player and this vector to every player in the server's list. */
	public static void sendMotionToAll(Player player, Vec3 motion) {
		MOVES.sendMotionToAll(player, motion);
	}

	/** Sends a motion packet of the player and this vector through its entity tracker: to its watchers and itself. */
	public static void sendMotionToTrackers(Player player, Vec3 motion) {
		MOVES.sendMotionToTrackers(player, motion);
	}

	private static Moves standIn(String name) {
		return standIn(IMPLEMENTATION, name, Moves.class);
	}

	/** An object of this class of the core's tests, renamed as another mod's; it may name no other class of theirs but its interface. */
	static <T> T standIn(String implementation, String name, Class<T> as) {
		try (InputStream in = SimulatedMover.class.getClassLoader().getResourceAsStream(implementation + ".class")) {
			if (in == null) {
				throw new IllegalStateException("No class file for " + implementation);
			}
			ClassWriter writer = new ClassWriter(0);
			new ClassReader(in).accept(new ClassRemapper(writer, new SimpleRemapper(implementation, name)), 0);
			byte[] renamed = writer.toByteArray();
			Class<?> type = new StandInLoader(SimulatedMover.class.getClassLoader()).define(name.replace('/', '.'),
					renamed);
			return as.cast(type.getDeclaredConstructor().newInstance());
		}
		catch (IOException | ReflectiveOperationException e) {
			throw new IllegalStateException(implementation + " could not stand in for another mod", e);
		}
	}

	private static final class StandInLoader extends ClassLoader {
		private StandInLoader(ClassLoader parent) {
			super("foreign-motion-stand-in", parent);
		}

		private Class<?> define(String name, byte[] bytes) {
			return defineClass(name, bytes, 0, bytes.length);
		}
	}
}
