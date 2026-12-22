package rotp.core.subsystems.time;

import java.util.Map;
import java.util.WeakHashMap;

import org.jetbrains.annotations.ApiStatus;

import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.entity.projectile.EyeOfEnder;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;

import rotp.core.api.time.EntityTimeRates;
import rotp.core.core.JojoMod;
import rotp.core.customobjects.entity_projectile.OwnerBoundProjectileEntity;
import rotp.core.network.s2c.TrTimeFlowEntityPacket;
import rotp.core.subsystems.soul.SoulEntity;

/**
 * Tells the clients tracking an entity the rate the server runs its whole ticks at, whenever that rate changes and to
 * each client that comes to track it. A client cannot work the rate out: the fields, their exemptions and the other
 * providers are the server's. Players' positive action and motion rates travel in their attributes, and boats and
 * minecarts in a field use {@link TimeFlowVehicleSync}. With the rate the tracker sends where the entity is, so that
 * a client that moves it itself starts the new rate from the server's place. Called on the server thread.
 */
@ApiStatus.Internal
@EventBusSubscriber(modid = JojoMod.MOD_ID)
public final class TimeFlowEntitySync {
	private static final Map<Entity, Float> TOLD = new WeakHashMap<>();

	private TimeFlowEntitySync() {}

	/** The rate the tracking clients were last told for this entity, NaN when they were told none. */
	public static float toldRate(Entity entity) {
		Float rate = TOLD.get(entity);
		return rate == null ? Float.NaN : rate;
	}

	/** Whether the clients were told a rate for any entity of this server. */
	public static boolean anyTold() {
		return !TOLD.isEmpty();
	}

	/** Whether the clients were told a rate for any entity of this level. */
	public static boolean anyToldIn(Level level) {
		for (Entity entity : TOLD.keySet()) {
			if (entity.level() == level) {
				return true;
			}
		}
		return false;
	}

	/**
	 * Whether a client moves this entity by its own ticks, as the server does, rather than follow the positions the
	 * server sends: an item, a projectile, an orb, a falling block, primed TNT and an eye of ender.
	 */
	public static boolean simulatedByClients(Entity entity) {
		return entity instanceof ItemEntity || entity instanceof Projectile || entity instanceof ExperienceOrb
				|| entity instanceof FallingBlockEntity || entity instanceof PrimedTnt || entity instanceof EyeOfEnder;
	}

	/**
	 * Whether a client takes every one of this entity's ticks where the server runs several in one of its own: what it
	 * simulates, and a soul, whose place follows from its age. A soul waits for no position of the tracker.
	 */
	public static boolean tickedInFullByClients(Entity entity) {
		return simulatedByClients(entity) || entity instanceof SoulEntity;
	}

	/** Each server tick of a non-passenger entity, before the level decides whether it ticks. */
	public static void beforeTick(Entity entity) {
		if (TOLD.isEmpty() && !EntityTimeRates.hasProviders()) {
			return;
		}
		float rate = rateFor(entity);
		Float told = TOLD.isEmpty() ? null : TOLD.get(entity);
		if (rate == 1.0F) {
			if (told != null) {
				TOLD.remove(entity);
				send(entity, TrTimeFlowEntityPacket.released(entity.getId()));
				resumePlayerMotion(entity, told);
				placeAfresh(entity);
			}
			return;
		}
		if (told == null || told != rate) {
			TOLD.put(entity, rate);
			send(entity, TrTimeFlowEntityPacket.paced(entity.getId(), rate));
			resumePlayerMotion(entity, told);
			placeAfresh(entity);
		}
	}

	/** A stopped mount or stopped time can keep the entity out of the level's normal tick path. */
	public static void refreshPersonalStop(Entity entity) {
		Float previous = TOLD.get(entity);
		if (previous != null && previous == 0.0F || EntityTimeRates.isPersonallyFrozen(entity)) beforeTick(entity);
	}

	private static void send(Entity entity, TrTimeFlowEntityPacket packet) {
		TimeFlowVehicleSync.transport().toTrackers(entity, packet);
		if (entity instanceof ServerPlayer player) {
			if (packet.rate() == 0.0F) player.setPlayerInput(0, 0, false, false);
			TimeFlowVehicleSync.transport().toPlayer(player, packet);
		}
	}

	private static void resumePlayerMotion(Entity entity, Float previous) {
		if (previous != null && previous == 0.0F && entity instanceof ServerPlayer player
				&& player.isAlive() && player.connection != null) {
			player.connection.send(new ClientboundSetEntityMotionPacket(player));
		}
	}

	// The tracker sends the entity's place and motion before its next tick, not at its own next turn, which may be
	// a second off. A client that moves the entity itself is a step ahead of the server or behind it as often as
	// not: at a quick rate that is several steps, at a slow one a step that stays in sight for many ticks.
	private static void placeAfresh(Entity entity) {
		entity.hasImpulse = true;
	}

	/** The rate a client keeps this entity's ticks to: the level's own for it, 1 for one a client ticks as ever. */
	public static float rateFor(Entity entity) {
		if (EntityTimeRates.isPersonallyFrozen(entity)) return 0.0F;
		// A rider ticks with what it rides. A part that keeps its owner's time ticks once a tick on a client whatever
		// rate the level holds it to, and scales its own steps; one that counts plain ticks is told its rate.
		float personal = EntityTimeRates.personalRate(entity);
		if (entity instanceof OwnerBoundProjectileEntity part && part.usesOwnerTimeSteps()) {
			return personal;
		}
		if (entity.isPassenger() && personal == 1.0F) {
			return 1.0F;
		}
		float rate = LevelTickRateState.scheduledRate(entity);
		return Float.isFinite(rate) && rate >= 0.0F ? Math.min(rate, EntityTimeRates.MAX_RATE) : 1.0F;
	}

	// A new entity has not ticked yet when its first clients come: they hear its rate before its first step.
	@SubscribeEvent
	public static void startTracking(PlayerEvent.StartTracking event) {
		if (!(event.getEntity() instanceof ServerPlayer player) || TOLD.isEmpty() && !EntityTimeRates.hasProviders()) {
			return;
		}
		float rate = rateFor(event.getTarget());
		if (rate != 1.0F) {
			TimeFlowVehicleSync.transport().toPlayer(player, TrTimeFlowEntityPacket.paced(event.getTarget().getId(), rate,
					event.getTarget().tickCount == 0));
		}
	}

	@SubscribeEvent
	public static void entityLeft(EntityLeaveLevelEvent event) {
		if (!event.getLevel().isClientSide() && !TOLD.isEmpty()) {
			TOLD.remove(event.getEntity());
		}
	}

	@SubscribeEvent
	public static void serverStopped(ServerStoppedEvent event) {
		TOLD.clear();
	}
}
