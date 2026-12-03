package rotp.core.subsystems.time;

import java.util.Map;
import java.util.Objects;
import java.util.WeakHashMap;

import javax.annotation.Nullable;

import org.jetbrains.annotations.ApiStatus;

import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.vehicle.Boat;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import rotp.core.core.JojoMod;
import rotp.core.network.s2c.TrTimeFlowVehiclePacket;
import rotp.core.network.s2c.TrTimeFlowVehiclePosePacket;

/**
 * Tells the clients tracking a boat or minecart when a time-flow field moves it, at which rate, and where each server
 * tick left it. A client cannot tell from the tracker's packets that the server took a driven boat over, nor play back
 * a vehicle that moves several steps a tick or one step in several. Called by the vehicles' own ticks on the server
 * thread.
 */
@ApiStatus.Internal
@EventBusSubscriber(modid = JojoMod.MOD_ID)
public final class TimeFlowVehicleSync {
	/** Where the packets go. */
	public interface Transport {
		void toTrackers(Entity vehicle, CustomPacketPayload payload);

		void toPlayer(ServerPlayer player, CustomPacketPayload payload);
	}

	private static final Transport NETWORK = new Transport() {
		@Override
		public void toTrackers(Entity vehicle, CustomPacketPayload payload) {
			PacketDistributor.sendToPlayersTrackingEntity(vehicle, payload);
		}

		@Override
		public void toPlayer(ServerPlayer player, CustomPacketPayload payload) {
			if (player.connection != null) {
				PacketDistributor.sendToPlayer(player, payload);
			}
		}
	};

	/** How a field let a vehicle go. */
	public enum Release {
		/** The server moves it on. */
		PLAIN,
		/** Its driver's client moves it on, from what the server handed back. */
		HANDED_BACK
	}

	private static final Map<Entity, Announced> ANNOUNCED = new WeakHashMap<>();
	// The vehicles a field let go since the entity tracker last sent their position
	private static final Map<Entity, Release> RELEASED = new WeakHashMap<>();
	private static Transport transport = NETWORK;

	private TimeFlowVehicleSync() {}

	/** Where the packets of the time-flow syncs go now. */
	static Transport transport() {
		return transport;
	}

	/** For GameTests, which have no tracking client: the packets go to the given transport until it is put back. */
	public static Transport swapTransport(Transport next) {
		Transport previous = transport;
		transport = Objects.requireNonNull(next, "next");
		return previous;
	}

	/** The rate the tracking clients were last told for this vehicle, NaN when they were told none. */
	public static float announcedRate(Entity vehicle) {
		Announced state = ANNOUNCED.get(vehicle);
		return state == null ? Float.NaN : state.rate;
	}

	/**
	 * Each server tick of a boat or minecart before it moves, with the field rate that moves it this tick, NaN for none.
	 */
	public static void beforeMotion(Entity vehicle, float rate) {
		if (Float.isNaN(rate)) {
			if (!ANNOUNCED.isEmpty() && ANNOUNCED.remove(vehicle) != null) {
				RELEASED.put(vehicle, Release.PLAIN);
				transport.toTrackers(vehicle, TrTimeFlowVehiclePacket.released(vehicle.getId(), null));
			}
			return;
		}
		Announced state = ANNOUNCED.get(vehicle);
		if (state == null) {
			state = new Announced();
			ANNOUNCED.put(vehicle, state);
		}
		if (state.rate != rate) {
			state.rate = rate;
			transport.toTrackers(vehicle, TrTimeFlowVehiclePacket.moved(vehicle.getId(), rate));
		}
		state.startX = vehicle.getX();
		state.startY = vehicle.getY();
		state.startZ = vehicle.getZ();
	}

	/**
	 * A boat's first tick out of the field that moved it: its driver's client takes up its motion from this pose, the
	 * velocity the next step would have started from and this turn a step.
	 */
	public static void handBack(Boat boat, float turnVelocity) {
		if (ANNOUNCED.remove(boat) == null) {
			return;
		}
		RELEASED.put(boat, boat.getControllingPassenger() instanceof Player ? Release.HANDED_BACK : Release.PLAIN);
		Vec3 velocity = boat.getDeltaMovement();
		transport.toTrackers(boat, TrTimeFlowVehiclePacket.released(boat.getId(), new TimeFlowPlayback.Handoff(
				boat.getX(), boat.getY(), boat.getZ(), boat.getYRot(), velocity.x, velocity.y, velocity.z, turnVelocity)));
	}

	/** Each server tick of a boat or minecart after a field moved it: the pose, if the tick changed it. */
	public static void afterMotion(Entity vehicle) {
		Announced state = ANNOUNCED.isEmpty() ? null : ANNOUNCED.get(vehicle);
		if (state == null) {
			return;
		}
		double x = vehicle.getX();
		double y = vehicle.getY();
		double z = vehicle.getZ();
		float yRot = vehicle.getYRot();
		float xRot = vehicle.getXRot();
		if (state.posed && x == state.x && y == state.y && z == state.z && yRot == state.yRot && xRot == state.xRot) {
			return;
		}
		// Between two ticks only something other than its own motion moves it: a teleport, a piston, a command.
		boolean relocated = state.posed
				&& TimeFlowPlayback.isRelocation(state.startX - state.x, state.startY - state.y, state.startZ - state.z);
		state.posed = true;
		state.x = x;
		state.y = y;
		state.z = z;
		state.yRot = yRot;
		state.xRot = xRot;
		transport.toTrackers(vehicle, new TrTimeFlowVehiclePosePacket(vehicle.getId(), x, y, z, yRot, xRot, relocated));
	}

	/**
	 * Asked by the entity tracker before it sends a vehicle's position: how a field let the vehicle go since the last
	 * time, once, null when none did. Its clients dropped the tracker's steps while they followed the pose stream, so
	 * the next position has to be a whole one.
	 */
	@Nullable
	public static Release takeRelease(Entity vehicle) {
		return RELEASED.isEmpty() ? null : RELEASED.remove(vehicle);
	}

	@SubscribeEvent
	public static void startTracking(PlayerEvent.StartTracking event) {
		if (!(event.getEntity() instanceof ServerPlayer player) || ANNOUNCED.isEmpty()) {
			return;
		}
		Announced state = ANNOUNCED.get(event.getTarget());
		if (state != null) {
			transport.toPlayer(player, TrTimeFlowVehiclePacket.moved(event.getTarget().getId(), state.rate));
		}
	}

	@SubscribeEvent
	public static void entityLeft(EntityLeaveLevelEvent event) {
		if (!event.getLevel().isClientSide()) {
			if (!ANNOUNCED.isEmpty()) {
				ANNOUNCED.remove(event.getEntity());
			}
			if (!RELEASED.isEmpty()) {
				RELEASED.remove(event.getEntity());
			}
		}
	}

	@SubscribeEvent
	public static void serverStopped(ServerStoppedEvent event) {
		ANNOUNCED.clear();
		RELEASED.clear();
	}

	private static final class Announced {
		private float rate = Float.NaN;
		private boolean posed;
		private double x;
		private double y;
		private double z;
		private float yRot;
		private float xRot;
		private double startX;
		private double startY;
		private double startZ;
	}
}
