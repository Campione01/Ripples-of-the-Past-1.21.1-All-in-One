package rotp.core.client.timeflow;

import javax.annotation.Nullable;

import it.unimi.dsi.fastutil.ints.Int2FloatOpenHashMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.vehicle.AbstractMinecart;
import net.minecraft.world.entity.vehicle.Boat;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.level.LevelEvent;

import rotp.core.core.JojoMod;
import rotp.core.network.s2c.TrTimeFlowVehiclePacket;
import rotp.core.network.s2c.TrTimeFlowVehiclePosePacket;
import rotp.core.subsystems.time.MinecartRailPlayback;
import rotp.core.subsystems.time.TimeFlowPlayback;
import rotp.core.subsystems.time.TimeFlowPlayerActions;

/**
 * The boats and minecarts of this client's level that a time-flow field moves on the server, by network id. Such a
 * vehicle follows the server's pose stream instead of the tracker's packets; a boat this client's player drives also
 * stops computing its own motion, and takes it up again from what the server hands back when the field lets go,
 * once it has reached that pose.
 * Nothing here outlives its level, its vehicle or the connection. Client thread only.
 */
@EventBusSubscriber(modid = JojoMod.MOD_ID, value = Dist.CLIENT)
public final class ClientVehicleTimeFlow {
	private static final Int2FloatOpenHashMap RATES = new Int2FloatOpenHashMap();
	private static final Int2ObjectOpenHashMap<TimeFlowPlayback.Handoff> HANDOFFS = new Int2ObjectOpenHashMap<>();
	@Nullable private static ClientLevel level;

	private ClientVehicleTimeFlow() {}

	public static void onVehicle(TrTimeFlowVehiclePacket packet) {
		if (!inLevel()) {
			return;
		}
		int id = packet.entityId();
		if (packet.isMoved()) {
			boolean played = RATES.containsKey(id);
			RATES.put(id, packet.rate());
			HANDOFFS.remove(id);
			if (!played && packet.rate() < 1.0F && level.getEntity(id) instanceof Boat boat && drivenByLocalPlayer(boat)
					&& boat instanceof TimeFlowLerpTarget target) {
				// Its first pose is up to a pose interval away: until then it glides on, at about the pace it will have.
				Vec3 motion = boat.getDeltaMovement();
				target.jojo_ripples$glideOn(boat.getX() + motion.x, boat.getY() + motion.y, boat.getZ() + motion.z,
						boat.getYRot(), boat.getXRot(), TimeFlowPlayback.entrySteps(packet.rate()));
			}
			return;
		}
		boolean played = RATES.containsKey(id);
		RATES.remove(id);
		TimeFlowPlayback.Handoff handoff = packet.handoff();
		if (played && handoff != null && handoff.isValid()
				&& level.getEntity(id) instanceof Boat boat && drivenByLocalPlayer(boat)) {
			// Taken up by the boat's own ticks, once what its playback had left is covered.
			HANDOFFS.put(id, handoff);
		}
	}

	public static void onPose(TrTimeFlowVehiclePosePacket packet) {
		if (!inLevel() || !packet.isValid() || !RATES.containsKey(packet.entityId())) {
			return;
		}
		Entity vehicle = level.getEntity(packet.entityId());
		if (!(vehicle instanceof TimeFlowLerpTarget target)) {
			return;
		}
		boolean covered = target.jojo_ripples$coversNextPose();
		if (packet.relocated()) {
			target.jojo_ripples$stopLerp();
			vehicle.absMoveTo(packet.x(), packet.y(), packet.z(), packet.yRot(), packet.xRot());
			return;
		}
		if (covered) {
			// Where the boat was when the field took it over: it is gliding on from there.
			return;
		}
		if (vehicle instanceof AbstractMinecart cart
				&& MinecartRailPlayback.wouldCutTrack(level, vehicle.position(), packet, RATES.get(packet.entityId()))) {
			target.jojo_ripples$stopLerp();
			MinecartRailPlayback.placeAtRailPose(cart, packet);
			return;
		}
		target.jojo_ripples$lerpToward(packet.x(), packet.y(), packet.z(), packet.yRot(), packet.xRot(),
				TimeFlowPlayback.lerpSteps(RATES.get(packet.entityId()), drivenByLocalPlayer(vehicle)));
	}

	/** Whether this client vehicle follows the server's pose stream. */
	public static boolean playsBack(Entity vehicle) {
		return inLevel() && vehicle.level() == level && RATES.containsKey(vehicle.getId());
	}

	/**
	 * Whether this is a boat this client's player drives while the server computes its motion, or until it has reached
	 * the pose the server handed it back at.
	 */
	public static boolean isServerDriven(@Nullable Entity vehicle) {
		return vehicle instanceof Boat && vehicle.level().isClientSide() && (playsBack(vehicle) || isHandedBack(vehicle))
				&& drivenByLocalPlayer(vehicle);
	}

	private static boolean isHandedBack(Entity vehicle) {
		return !HANDOFFS.isEmpty() && inLevel() && vehicle.level() == level && HANDOFFS.containsKey(vehicle.getId());
	}

	/** What the server handed back for this boat and the boat has not taken up yet; null once another drives it. */
	@Nullable
	public static TimeFlowPlayback.Handoff pendingHandoff(Boat boat) {
		if (HANDOFFS.isEmpty() || !inLevel() || boat.level() != level) {
			return null;
		}
		TimeFlowPlayback.Handoff handoff = HANDOFFS.get(boat.getId());
		if (handoff != null && !drivenByLocalPlayer(boat)) {
			HANDOFFS.remove(boat.getId());
			return null;
		}
		return handoff;
	}

	/** The boat moves itself again from what the server handed back. */
	public static void handoffTaken(Boat boat) {
		HANDOFFS.remove(boat.getId());
	}

	private static boolean drivenByLocalPlayer(Entity vehicle) {
		LocalPlayer player = Minecraft.getInstance().player;
		return player != null && vehicle.getControllingPassenger() == player;
	}

	// Network ids belong to one level: another level starts with nothing.
	private static boolean inLevel() {
		ClientLevel current = Minecraft.getInstance().level;
		if (current != level) {
			level = current;
			RATES.clear();
			HANDOFFS.clear();
		}
		return current != null;
	}

	@SubscribeEvent
	public static void onEntityLeave(EntityLeaveLevelEvent event) {
		if (event.getLevel().isClientSide() && !(RATES.isEmpty() && HANDOFFS.isEmpty())) {
			RATES.remove(event.getEntity().getId());
			HANDOFFS.remove(event.getEntity().getId());
		}
	}

	@SubscribeEvent
	static void onLevelUnload(LevelEvent.Unload event) {
		if (level == event.getLevel()) level = null;
	}

	@SubscribeEvent
	public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
		level = null;
		RATES.clear();
		HANDOFFS.clear();
		TimeFlowPlayerActions.forgetSyncedRates();
	}
}
