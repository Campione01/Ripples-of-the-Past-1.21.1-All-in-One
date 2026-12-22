package rotp.core.client.timeflow;

import javax.annotation.Nullable;

import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.event.EventHooks;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;

import rotp.core.api.time.EntityTimeRates;
import rotp.core.core.JojoMod;
import rotp.core.customobjects.entity_projectile.OwnerBoundProjectileEntity;
import rotp.core.network.s2c.TrTimeFlowEntityPacket;
import rotp.core.subsystems.time.PersonalTime;
import rotp.core.subsystems.time.TimeFlowEntityClock;
import rotp.core.subsystems.time.TimeFlowEntitySync;
import rotp.core.subsystems.time.TimeFlowSlowEntry;
import rotp.core.subsystems.time.TimeFlowStepIndex;
import rotp.core.subsystems.timestop.TimeStopState;

/**
 * The entities of this client's level whose whole ticks the server runs at a rate, by network id, each with its
 * {@link TimeFlowEntityClock}. Such an entity takes its client ticks as the server takes its own: it waits below rate
 * 1, and above it an entity whose motion a client simulates itself ticks again in the same client tick. An entity that
 * only follows the server's positions is never ticked again: that would use its interpolation up at once. Between two
 * steps of a slowed entity its frames go on, by the partial tick its clock gives. A new or newly slowed entity may
 * wait for the tracker before its next step. Nothing here outlives its level, its entity or the connection.
 * Client thread only.
 */
@EventBusSubscriber(modid = JojoMod.MOD_ID, value = Dist.CLIENT)
public final class ClientEntityTimeFlow {
	private static final Int2ObjectOpenHashMap<PacedEntity> CLOCKS = new Int2ObjectOpenHashMap<>();
	@Nullable private static ClientLevel level;
	// Client ticks of the level, counted here: the game time can be set back or forward by the server.
	private static long tick;
	// The server's step index of the level tick under way, and what the frame said of its ticks
	private static final TimeFlowStepIndex STEP_INDEX = new TimeFlowStepIndex();
	private static long index;
	private static int frameTicks = 1;
	private static int lostTicks;
	private static int extraTicks;
	@Nullable private static Entity repeating;
	private static int repeats;

	private record PacedEntity(TimeFlowEntityClock clock, @Nullable TimeFlowSlowEntry entry) {}

	private ClientEntityTimeFlow() {}

	public static void onRate(TrTimeFlowEntityPacket packet) {
		if (!inLevel()) {
			return;
		}
		int id = packet.entityId();
		TimeFlowEntityClock clock = clockFor(id);
		Entity entity = level.getEntity(id);
		boolean ownerTimed = entity instanceof OwnerBoundProjectileEntity part && part.usesOwnerTimeSteps();
		if (entity != null) PersonalTime.syncClientRate(entity, packet.isPaced() && (packet.rate() == 0.0F || ownerTimed)
				? packet.rate() : 1.0F);
		if (!packet.isPaced() || ownerTimed && packet.rate() != 0.0F) {
			CLOCKS.remove(id);
			return;
		}
		if (clock != null && clock.rate() == packet.rate()) {
			return;
		}
		float partialTick = Minecraft.getInstance().getTimer().getGameTimeDeltaPartialTick(true);
		float shown = clock == null ? partialTick : clock.partialTick(tick, partialTick);
		boolean slowingFromNormal = clock == null && !packet.fresh() && packet.rate() < 1.0F;
		long upcoming = STEP_INDEX.upcoming(sentTime(level));
		if (clock == null) {
			clock = new TimeFlowEntityClock(packet.rate(), upcoming, tick, partialTick);
			if (packet.fresh() && entity != null && simulatesItsMotion(entity)) {
				clock.holdUntilPlaced();
			}
		}
		else {
			clock.retime(packet.rate(), upcoming, tick, partialTick);
		}
		TimeFlowSlowEntry entry = null;
		if (slowingFromNormal && entity != null
				&& !entity.isPassenger() && !entity.isVehicle() && simulatesItsMotion(entity)) {
			entry = new TimeFlowSlowEntry(entity, clock, tick);
		}
		if (entity != null && packet.rate() == 0.0F) {
			entity.setOldPosAndRot();
		}
		else if (entity != null && !entity.isPassenger()) {
			// Sample the whole previous step before changing the render endpoint.
			carryOnFrom(entity, shown);
		}
		CLOCKS.put(id, new PacedEntity(clock, entry));
	}

	/** A frame begins that runs this many ticks by its timer, of which the game runs ten at most. */
	public static void beginFrame(int timerTicks) {
		frameTicks = Math.min(10, timerTicks);
		lostTicks = Math.max(0, timerTicks - 10);
	}

	/** The server's tracker sent this entity's position. */
	public static void onTrackerPosition(int id, boolean teleport) {
		if (!CLOCKS.isEmpty() && inLevel()) {
			PacedEntity paced = CLOCKS.get(id);
			if (paced != null) {
				if (teleport && paced.entry() != null) {
					paced.entry().relocated();
				}
				paced.clock().placed();
				if (paced.clock().rate() == 0.0F) {
					Entity entity = level.getEntity(id);
					if (entity != null) entity.setOldPosAndRot();
				}
			}
		}
	}

	/** A relative position can describe the start of the step the client has already taken into a slower rate. */
	public static boolean keepPrediction(Entity entity, double x, double y, double z, boolean onGround) {
		PacedEntity paced = entity.level() == level ? CLOCKS.get(entity.getId()) : null;
		return paced != null && paced.entry() != null && paced.entry().keepPrediction(entity, x, y, z, onGround, tick);
	}

	/** The level's entities are about to tick. */
	public static void beginLevelTick(ClientLevel ticking) {
		if (ticking == Minecraft.getInstance().level) {
			tick++;
			extraTicks = 0;
			repeating = null;
			if (inLevel()) {
				index = STEP_INDEX.next(sentTime(ticking), frameTicks, lostTicks);
				lostTicks = 0;
			}
		}
	}

	/** At the head of a non-passenger entity's client tick: false if its rate holds it back this tick. */
	public static boolean beginTick(Entity entity) {
		repeating = null;
		if (EntityTimeRates.isPersonallyFrozen(entity)) return false;
		if (CLOCKS.isEmpty() || entity.isVehicle() || !inLevel() || entity.level() != level) {
			return true;
		}
		TimeFlowEntityClock clock = clockFor(entity.getId());
		if (clock == null) {
			return true;
		}
		int steps = clock.steps(index, tick);
		if (steps <= 0) {
			return false;
		}
		clock.stepped(index, tick);
		if (steps > 1 && TimeFlowEntitySync.tickedInFullByClients(entity)) {
			repeating = entity;
			repeats = steps - 1;
		}
		return true;
	}

	public static boolean beginPassengerTick(Entity entity) {
		TimeFlowEntityClock clock = clockFor(entity.getId());
		if (clock == null || !inLevel() || entity.level() != level) return true;
		if (clock.steps(index, tick) <= 0) return false;
		clock.stepped(index, tick);
		return true;
	}

	/** At the tail of its client tick: the further ticks {@link #beginTick} gave it. */
	public static void endTick(Entity entity) {
		if (repeating != entity) {
			return;
		}
		repeating = null;
		// The frames draw the whole client tick, from before its first step to after its last.
		double x = entity.xOld;
		double y = entity.yOld;
		double z = entity.zOld;
		for (int i = 0; i < repeats && extraTicks < EntityTimeRates.MAX_EXTRA_ENTITY_TICKS; i++) {
			if (entity.isRemoved() || entity.isPassenger() || entity.isVehicle()) {
				break;
			}
			extraTicks++;
			entity.setOldPosAndRot();
			entity.tickCount++;
			if (!EventHooks.fireEntityTickPre(entity).isCanceled()) {
				entity.tick();
				EventHooks.fireEntityTickPost(entity);
			}
		}
		entity.xOld = x;
		entity.yOld = y;
		entity.zOld = z;
		entity.xo = x;
		entity.yo = y;
		entity.zo = z;
	}

	/** The partial tick to draw this entity with in a frame of the given one. */
	public static float partialTick(Entity entity, float partialTick) {
		if (EntityTimeRates.isPersonallyFrozen(entity)) return 0.0F;
		if (CLOCKS.isEmpty() || entity.isPassenger() || entity.isVehicle() || level == null || entity.level() != level
				|| TimeStopState.shouldFreezeClientEntity(entity)) {
			return partialTick;
		}
		TimeFlowEntityClock clock = clockFor(entity.getId());
		return clock == null ? partialTick : clock.partialTick(tick, partialTick);
	}

	/** Whether this client keeps the entity's ticks to a rate. */
	public static boolean isPaced(Entity entity) {
		return !CLOCKS.isEmpty() && level != null && entity.level() == level && CLOCKS.containsKey(entity.getId());
	}

	@Nullable
	private static TimeFlowEntityClock clockFor(int id) {
		PacedEntity paced = CLOCKS.get(id);
		return paced == null ? null : paced.clock();
	}

	private static boolean simulatesItsMotion(Entity entity) {
		return TimeFlowEntitySync.simulatedByClients(entity);
	}

	// The Overworld's time is sent before the server moves it on, every other level's after.
	private static long sentTime(ClientLevel level) {
		return TimeFlowStepIndex.sentTime(level.getGameTime(), level.dimension() == Level.OVERWORLD);
	}

	private static void carryOnFrom(Entity entity, float shown) {
		entity.xOld = Mth.lerp(shown, entity.xOld, entity.getX());
		entity.yOld = Mth.lerp(shown, entity.yOld, entity.getY());
		entity.zOld = Mth.lerp(shown, entity.zOld, entity.getZ());
		entity.xo = entity.xOld;
		entity.yo = entity.yOld;
		entity.zo = entity.zOld;
		entity.yRotO = Mth.rotLerp(shown, entity.yRotO, entity.getYRot());
		entity.xRotO = Mth.lerp(shown, entity.xRotO, entity.getXRot());
	}

	// Network ids belong to one level: another level starts with nothing.
	private static boolean inLevel() {
		ClientLevel current = Minecraft.getInstance().level;
		if (current != level) {
			level = current;
			CLOCKS.clear();
			repeating = null;
			STEP_INDEX.forget();
		}
		return current != null;
	}

	@SubscribeEvent
	public static void onEntityLeave(EntityLeaveLevelEvent event) {
		if (event.getLevel().isClientSide()) PersonalTime.syncClientRate(event.getEntity(), 1.0F);
		if (event.getLevel().isClientSide() && !CLOCKS.isEmpty()) {
			CLOCKS.remove(event.getEntity().getId());
		}
	}

	@SubscribeEvent
	public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
		level = null;
		CLOCKS.clear();
		repeating = null;
		STEP_INDEX.forget();
	}
}
