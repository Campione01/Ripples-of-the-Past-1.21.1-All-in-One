package rotp.core.api.control;

import java.util.Objects;
import java.util.function.IntConsumer;
import javax.annotation.Nullable;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;
import rotp.core.api.time.EntityTimeRates;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.subsystems.timestop.TimeStopState;

/** Server hooks for an anchored flight owned by an addon. All flight state belongs to its controller. */
public final class PlayerFlightTransit {
	private static Controller controller;

	private PlayerFlightTransit() {}

	public static void register(Controller flightController) {
		if (controller != null) {
			throw new IllegalStateException("A player flight transit controller is already registered");
		}
		controller = Objects.requireNonNull(flightController);
	}

	public static boolean holdsBody(Entity entity) {
		return controller != null && entity instanceof ServerPlayer player && controller.holdsBody(player);
	}

	public static boolean blocksMove(ServerPlayer player) {
		return controller != null && controller.blocksMove(player);
	}

	/** Null selects original body motion. Zero is a transit tick without accepted displacement. */
	@Nullable
	public static Vec3 displacement(ServerPlayer player) {
		return controller == null ? null : controller.displacement(player);
	}

	public static void acceptedMove(ServerPlayer player, Vec3 displacement) {
		if (controller != null) {
			controller.acceptedMove(player, displacement);
		}
	}

	public static boolean movementPermitted(ServerPlayer player, ChunkPos chunk) {
		return !TimeStopState.shouldFreezeOnServer(player) && !EntityTimeRates.isPersonallyFrozen(player)
				&& !player.serverLevel().getData(ModDataAttachmentTypes.TIME_STOP).isTimeStopped(chunk);
	}

	public static boolean awaitingTeleport(ServerPlayer player) {
		return ((ConnectionAccess) player.connection).rotp$awaitingFlightTeleport();
	}

	public static double speedLimitSquared(ServerPlayer player) {
		float base = player.isFallFlying() ? 300.0F : 100.0F;
		return ((MotionLimit) player.connection).rotp$scaledFlightLimit(base);
	}

	public static void teleport(ServerPlayer player, Vec3 position, float yaw, float pitch, IntConsumer beforePacket) {
		((ConnectionAccess) player.connection).rotp$flightTeleport(position, yaw, pitch, beforePacket);
	}

	public static void confirmedTeleport(ServerPlayer player, int id) {
		if (controller != null) {
			controller.confirmedTeleport(player, id);
		}
	}

	public static boolean resendingTeleport(ServerPlayer player, int id) {
		return controller != null && controller.resendingTeleport(player, id);
	}

	@Nullable
	public static ExternalTeleport externalTeleport(ServerPlayer player) {
		return controller == null ? null : controller.externalTeleport(player);
	}

	/** An in-flight correction may supersede admission before the client receives its authoritative base. */
	public record ExternalTeleport(boolean absolute, Runnable afterPacket) {}

	public static void forceDeath(Entity entity) {
		if (controller != null && entity instanceof ServerPlayer player) {
			controller.forceDeath(player);
		}
	}

	public static void timeEraseTakesOver(ServerLevel level) {
		if (controller != null) {
			controller.timeEraseTakesOver(level);
		}
	}

	public interface Controller {
		boolean holdsBody(ServerPlayer player);
		boolean blocksMove(ServerPlayer player);
		@Nullable Vec3 displacement(ServerPlayer player);
		void acceptedMove(ServerPlayer player, Vec3 displacement);
		void confirmedTeleport(ServerPlayer player, int id);
		boolean resendingTeleport(ServerPlayer player, int id);
		@Nullable ExternalTeleport externalTeleport(ServerPlayer player);
		void forceDeath(ServerPlayer player);
		void timeEraseTakesOver(ServerLevel level);
	}

	public interface ConnectionAccess {
		boolean rotp$awaitingFlightTeleport();
		void rotp$flightTeleport(Vec3 position, float yaw, float pitch, IntConsumer beforePacket);
	}

	public interface MotionLimit {
		float rotp$scaledFlightLimit(float limit);
	}
}
