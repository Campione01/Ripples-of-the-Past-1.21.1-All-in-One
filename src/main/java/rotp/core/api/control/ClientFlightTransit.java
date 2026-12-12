package rotp.core.api.control;

import java.util.List;
import java.util.function.Consumer;
import java.util.function.IntConsumer;
import java.util.function.Predicate;

import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientChunkCache;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.phys.Vec3;
import rotp.core.api.control.FlightTransitHandoff.Body;

/** The local player's movement and view while a server holds its authoritative body. */
public final class ClientFlightTransit {
	private static Flight flight;

	private ClientFlightTransit() {}

	public static void offer(LocalPlayer player, long session, Consumer<Vec3> accept, SampleSender samples) {
		if (flightFor(player) == null) flight = new Flight(player, session, accept, samples);
	}

	public static void begin(long session, Vec3 position, float yaw, float pitch) {
		Flight active = flightFor(session);
		if (active != null && active.phase == Phase.WAITING_FOR_BEGIN) {
			active.body = new Body(position, yaw, pitch);
			active.phase = Phase.TRANSIT;
		}
	}

	public static void approach(long session) {
		Flight active = flightFor(session);
		if (active != null && active.phase == Phase.TRANSIT) {
			active.phase = Phase.APPROACH;
			active.player.setDeltaMovement(Vec3.ZERO);
		}
	}

	public static void commit(long session, int teleportId, ChunkPos center, List<ChunkPos> requiredChunks,
			IntConsumer sendReady) {
		Flight active = flightFor(session);
		if (active == null || active.body == null || active.handoff != null && active.handoff.matchesTeleport(teleportId)) return;
		active.phase = Phase.HANDOFF;
		active.handoff = new FlightTransitHandoff(teleportId, center, requiredChunks);
		active.sendReady = () -> sendReady.accept(teleportId);
		active.readySent = false;
	}

	public static void finish(long session) {
		Flight active = flightFor(session);
		if (active == null) return;
		if (active.handoff != null) {
			active.handoff.confirmServerFinish();
			checkLanding(active);
			return;
		}
		if (active.body != null) {
			Body body = active.body;
			Vec3 position = body.position();
			active.player.absMoveTo(position.x, position.y, position.z, body.yaw(), body.pitch());
			active.player.setOldPosAndRot();
			clearFlightMotion(active.player);
		}
		flight = null;
	}

	public static void tick(LocalPlayer player) {
		Flight active = flightFor(player);
		if (active == null || !player.isAlive()) {
			flight = null;
		} else if (active.handoff != null) {
			checkLanding(active);
		}
	}

	public static void reset() {
		flight = null;
	}

	/** Called after vanilla updates sprint and shift, before it sends position. */
	public static boolean sendFlightPosition(LocalPlayer player) {
		Flight active = flightFor(player);
		if (active == null) return false;
		return switch (active.phase) {
			case OFFERED -> {
				if (player.getY() <= player.level().getMaxBuildHeight()) yield false;
				player.connection.send(new ServerboundMovePlayerPacket.PosRot(player.getX(), player.getY(),
						player.getZ(), player.getYRot(), player.getXRot(), player.onGround()));
				active.accept.accept(player.position());
				active.phase = Phase.WAITING_FOR_BEGIN;
				yield true;
			}
			case WAITING_FOR_BEGIN, TRANSIT -> {
				active.samples.send(++active.sequence, player.position(), player.getYRot(), player.getXRot(), active.landingIntent);
				active.landingIntent = false;
				yield true;
			}
			case APPROACH, HANDOFF -> true;
		};
	}

	public static Vec3 limitMotion(LocalPlayer player, Vec3 motion) {
		Flight active = flightFor(player);
		if (active == null || active.phase == Phase.OFFERED) return motion;
		if (active.phase == Phase.APPROACH || active.phase == Phase.HANDOFF) {
			player.setDeltaMovement(Vec3.ZERO);
			return Vec3.ZERO;
		}
		// Leave room for rounding when Minecraft adds the clipped movement to the position.
		double floor = player.level().getMaxBuildHeight() + 1.0E-4;
		if (motion.y < 0.0 && player.getY() + motion.y <= floor) {
			active.landingIntent = true;
			return new Vec3(motion.x, Math.min(0.0, floor - player.getY()), motion.z);
		}
		return motion;
	}

	public static ClientboundPlayerPositionPacket beforeTeleport(LocalPlayer player, Camera camera,
			ClientboundPlayerPositionPacket packet) {
		Flight active = flightFor(player);
		if (active == null || active.body == null) return packet;
		if (active.handoff != null && active.handoff.matchesTeleport(packet.getId()) && active.view == null) {
			active.view = camera.isInitialized() && camera.getEntity() == player
					? new ViewPose(camera.getPosition(), camera.getYRot(), camera.getXRot(), camera.getRoll())
					: new ViewPose(player.getEyePosition(), player.getYRot(), player.getXRot(), 0.0F);
		}
		return active.body.resolve(packet);
	}

	/** Invoked after vanilla has moved the body and queued its own teleport confirmation. */
	public static void afterTeleport(LocalPlayer player, int teleportId) {
		Flight active = flightFor(player);
		if (active == null) return;
		if (active.body != null) clearFlightMotion(player);
		if (active.handoff != null && active.handoff.matchesTeleport(teleportId)) {
			active.body = new Body(player.position(), player.getYRot(), player.getXRot());
			active.handoff.receiveTeleport(teleportId);
		} else {
			flight = null;
		}
	}

	public static ViewPose heldView(Entity focused) {
		return flight != null && focused == flight.player && focused.isAlive() ? flight.view : null;
	}

	private static void checkLanding(Flight active) {
		ClientChunkCache chunks = active.player.clientLevel.getChunkSource();
		if (!(chunks instanceof CacheView cacheView)) return;
		ChunkPos center = cacheView.rotp$flightTransitViewCenter();
		Predicate<ChunkPos> isReceived = pos -> chunks.getChunk(pos.x, pos.z, ChunkStatus.FULL, false) != null;
		if (!active.readySent && active.handoff.clientReady(center, isReceived)) {
			active.readySent = true;
			clearFlightMotion(active.player);
			active.sendReady.run();
		}
		if (active.handoff.canReleaseView(center, isReceived)) flight = null;
	}

	private static void clearFlightMotion(LocalPlayer player) {
		player.setDeltaMovement(Vec3.ZERO);
		player.resetFallDistance();
		if (player.isFallFlying()) player.stopFallFlying();
	}

	private static Flight flightFor(long session) {
		return flight != null && flight.session == session ? flight : null;
	}

	private static Flight flightFor(LocalPlayer player) {
		return flight != null && flight.player == player ? flight : null;
	}

	@FunctionalInterface
	public interface SampleSender {
		void send(long sequence, Vec3 position, float yaw, float pitch, boolean land);
	}

	public interface CacheView {
		ChunkPos rotp$flightTransitViewCenter();
	}

	public record ViewPose(Vec3 position, float yaw, float pitch, float roll) {}

	private enum Phase { OFFERED, WAITING_FOR_BEGIN, TRANSIT, APPROACH, HANDOFF }

	private static final class Flight {
		private final LocalPlayer player;
		private final long session;
		private final Consumer<Vec3> accept;
		private final SampleSender samples;
		private Phase phase = Phase.OFFERED;
		private long sequence;
		private boolean landingIntent;
		private Body body;
		private FlightTransitHandoff handoff;
		private Runnable sendReady;
		private boolean readySent;
		private ViewPose view;

		private Flight(LocalPlayer player, long session, Consumer<Vec3> accept, SampleSender samples) {
			this.player = player;
			this.session = session;
			this.accept = accept;
			this.samples = samples;
		}
	}
}
