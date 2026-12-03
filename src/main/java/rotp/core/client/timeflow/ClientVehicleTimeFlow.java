package rotp.core.client.timeflow;

import javax.annotation.Nullable;

import it.unimi.dsi.fastutil.ints.Int2FloatOpenHashMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.vehicle.Boat;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;

import rotp.core.core.JojoMod;
import rotp.core.network.s2c.TrTimeFlowVehiclePacket;
import rotp.core.network.s2c.TrTimeFlowVehiclePosePacket;
import rotp.core.subsystems.time.TimeFlowPlayback;
import rotp.core.subsystems.time.TimeFlowPlayerActions;

/**
 * The boats and minecarts of this client's level that a time-flow field moves on the server, by network id. Such a
 * vehicle follows the server's pose stream instead of the tracker's packets; a boat this client's player drives also
 * stops computing its own motion, and takes it up again from what the server hands back when the field lets go.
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
			RATES.put(id, packet.rate());
			HANDOFFS.remove(id);
			return;
		}
		boolean played = RATES.containsKey(id);
		RATES.remove(id);
		TimeFlowPlayback.Handoff handoff = packet.handoff();
		if (played && handoff != null && handoff.isValid()
				&& level.getEntity(id) instanceof Boat boat && drivenByLocalPlayer(boat)) {
			// Taken up at the boat's next tick, so that the frames in between do not show it jump ahead of its rider.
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
		if (packet.relocated()) {
			target.jojo_ripples$stopLerp();
			vehicle.absMoveTo(packet.x(), packet.y(), packet.z(), packet.yRot(), packet.xRot());
			return;
		}
		target.jojo_ripples$lerpToward(packet.x(), packet.y(), packet.z(), packet.yRot(), packet.xRot(),
				TimeFlowPlayback.lerpSteps(RATES.get(packet.entityId()), drivenByLocalPlayer(vehicle)));
	}

	/** Whether this client vehicle follows the server's pose stream. */
	public static boolean playsBack(Entity vehicle) {
		return inLevel() && vehicle.level() == level && RATES.containsKey(vehicle.getId());
	}

	/** Whether this is a boat this client's player drives while the server computes its motion. */
	public static boolean isServerDriven(@Nullable Entity vehicle) {
		return vehicle instanceof Boat && vehicle.level().isClientSide() && playsBack(vehicle) && drivenByLocalPlayer(vehicle);
	}

	/** What the server handed back for this boat, once, if this client's player still drives it. */
	@Nullable
	public static TimeFlowPlayback.Handoff takeHandoff(Boat boat) {
		if (HANDOFFS.isEmpty() || !inLevel() || boat.level() != level) {
			return null;
		}
		TimeFlowPlayback.Handoff handoff = HANDOFFS.remove(boat.getId());
		return handoff != null && drivenByLocalPlayer(boat) ? handoff : null;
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
	public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
		level = null;
		RATES.clear();
		HANDOFFS.clear();
		TimeFlowPlayerActions.forgetSyncedRates();
	}
}
