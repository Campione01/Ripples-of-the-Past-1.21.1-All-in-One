package rotp.core.subsystems.time;

import java.util.function.BiConsumer;

import javax.annotation.Nullable;

import org.jetbrains.annotations.ApiStatus;

import rotp.core.api.time.EntityTimeRates;
import rotp.core.api.time.LevelTimeRates;
import rotp.core.api.time.TimeFlowFields;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.subsystems.timestop.TimeStopState;

import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.vehicle.AbstractMinecart;
import net.minecraft.world.entity.vehicle.Boat;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.ticks.ScheduledTick;
import net.neoforged.neoforge.event.EventHooks;

/**
 * A level's clocks and extra work. The nominal steps at rate r and game time t are floor((t + 1) r) - floor(t r).
 * The actual phase also includes any work carried over from earlier ticks and excludes what still has to wait.
 */
@ApiStatus.Internal
public final class LevelTickRateState {
	/** The most positions the extra random ticks of all chunks of a level together look at in one server tick. */
	public static final int MAX_EXTRA_REGIONAL_RANDOM_TICKS = 8192;
	/**
	 * A chunk is owed no more random ticks than the game itself gives it in this time, one minute. The rest is written off:
	 * nobody misses a random tick, but everybody sees a field that grows for half an hour after the time field has gone.
	 */
	public static final int RANDOM_DEBT_TICKS = 1200;
	private static final int MAX_EXTRA_STEPS = (int) EntityTimeRates.MAX_RATE - 1;

	/** Implemented by ServerLevel. */
	public interface Holder {
		LevelTickRateState jojo_ripples$tickRateState();
	}

	/** Implemented by LevelTicks: the level and channel whose rate scales the delays scheduled in it. */
	public interface ScheduledTicks {
		void jojo_ripples$bindTickRate(ServerLevel level, LevelTimeRates.Channel channel);

		/** The level whose block or fluid ticks these are, once bound; null before. */
		@Nullable
		ServerLevel jojo_ripples$tickLevel();

		/** Whether these are fluid ticks. */
		boolean jojo_ripples$isFluidTicks();
	}

	private long tick = Long.MIN_VALUE;
	private final TimeFlowBudget<Entity> entities = new TimeFlowBudget<>(EntityTimeRates.MAX_EXTRA_ENTITY_TICKS, MAX_EXTRA_STEPS);
	private final TimeFlowBudget<BlockEntity> machines = new TimeFlowBudget<>(LevelTimeRates.MAX_EXTRA_BLOCK_ENTITY_TICKS, MAX_EXTRA_STEPS);
	private final TimeFlowBudget<LevelChunk> random = new TimeFlowBudget<>(MAX_EXTRA_REGIONAL_RANDOM_TICKS, MAX_EXTRA_REGIONAL_RANDOM_TICKS);
	private int blockEntitySteps = -1;
	private int randomTickSpeedIn = -1;
	private int randomTickSpeedOut;
	private boolean chunkFaster;
	@Nullable private Entity pendingEntity;
	private int pendingExtraTicks;
	@Nullable private Entity pendingTimeSubject;

	public static LevelTickRateState of(ServerLevel level) {
		return ((Holder) level).jojo_ripples$tickRateState();
	}

	public static TimeFlowBudget.Phase entityPhase(ServerLevel level, Entity entity) {
		return of(level).entities.phase(level.getGameTime(), entity);
	}

	/** On the server thread after simulation. Includes requests that could not take even one extra step. */
	public static void forEachEntityPhase(ServerLevel level, BiConsumer<Entity, TimeFlowBudget.Phase> visitor) {
		of(level).entities.forEach(level.getGameTime(), visitor);
	}

	public static TimeFlowBudget.Phase blockEntityPhase(ServerLevel level, BlockPos pos) {
		LevelChunk chunk = level.getChunkSource().getChunkNow(SectionPos.blockToSectionCoord(pos.getX()),
				SectionPos.blockToSectionCoord(pos.getZ()));
		return of(level).machines.phase(level.getGameTime(), chunk == null ? null : chunk.getBlockEntities().get(pos));
	}

	public static TimeFlowBudget.Phase randomPhase(ServerLevel level, int chunkX, int chunkZ) {
		return of(level).random.phase(level.getGameTime(), level.getChunkSource().getChunkNow(chunkX, chunkZ));
	}

	/** Whole steps at game time {@code time} of a clock that runs {@code perTick} steps a tick at rate 1. */
	public static int stepsAt(long time, float rate, int perTick) {
		if (rate == 1.0F) {
			return perTick;
		}
		double stepsPerTick = (double) Math.min(rate, EntityTimeRates.MAX_RATE) * perTick;
		return (int) (Math.floor((time + 1) * stepsPerTick) - Math.floor(time * stepsPerTick));
	}

	private void roll(ServerLevel level) {
		long time = level.getGameTime();
		if (time != tick) {
			tick = time;
			entities.roll(time);
			machines.roll(time);
			random.roll(time);
			blockEntitySteps = -1;
			randomTickSpeedIn = -1;
			pendingEntity = null;
			pendingTimeSubject = null;
		}
	}

	/**
	 * At the head of a non-passenger entity's server tick, once stopped time let it tick: false if its rate holds it
	 * back this tick; remembers its extra ticks for {@link #endEntityTick}.
	 */
	public static boolean beginEntityTick(ServerLevel level, Entity entity) {
		LevelTickRateState state = of(level);
		state.roll(level);
		boolean owes = state.entities.owes(entity, false);
		if (!owes && !EntityTimeRates.hasProviders()) {
			return true;
		}
		Entity subject = EntityTimeRates.timeSubject(entity);
		float rate = entityTickRate(entity, subject, EntityTimeRates.personalRate(entity));
		if (rate == 1.0F && !owes) {
			return true;
		}
		int steps = stepsAt(state.tick, rate, 1);
		if (steps <= 0) {
			return false;
		}
		if (steps > 1 || owes) {
			state.pendingEntity = entity;
			state.pendingExtraTicks = steps - 1;
			state.pendingTimeSubject = subject;
		}
		return true;
	}

	private static float entityTickRate(Entity entity, Entity subject, float personal) {
		if (TimeFlowFields.isStill(entity)) return 0.0F;
		return entityTickRate(entity, subject, personal, Float.NaN, Float.NaN);
	}

	/** Also used to sample a projected field. A missing base asks the registered providers lazily, as during a tick. */
	public static float entityTickRate(Entity entity, Entity subject, float personal, float field, float baseRate) {
		if (personal == 0.0F) return 0.0F;
		boolean motionVehicle = entity instanceof Boat || entity instanceof AbstractMinecart;
		if (entity instanceof Player || personal != 1.0F && motionVehicle
				|| personal == 1.0F && (entity.isVehicle() || entity instanceof StandEntity && subject != entity)) {
			return 1.0F;
		}
		if (entity instanceof Projectile && subject != entity) {
			return PersonalTime.combine(Float.isNaN(baseRate)
					? EntityTimeRates.baseRateExcluding(EntityTimeRates.Channel.ENTITY_TICK, entity, null) : baseRate, personal);
		}
		if (Float.isNaN(baseRate)) field = EntityTimeRates.fieldRate(EntityTimeRates.Channel.ENTITY_TICK, entity);
		if (!Float.isNaN(field) && motionVehicle) return 1.0F;
		float base = !Float.isNaN(field) ? field : entity instanceof LivingEntity ? 1.0F
				: Float.isNaN(baseRate) ? EntityTimeRates.baseRateExcluding(EntityTimeRates.Channel.ENTITY_TICK, entity, null) : baseRate;
		return PersonalTime.combine(base, personal);
	}

	/**
	 * At the tail of its server tick: the extra ticks {@link #beginEntityTick} gave it, within the level's budget. The
	 * steps of a tick are those of the rate it began at, as its clients count them: an entity that leaves a field in the
	 * middle of its steps takes the rest of them, just as one that enters a field mid-tick waits for its next tick.
	 */
	public static void endEntityTick(ServerLevel level, Entity entity) {
		LevelTickRateState state = of(level);
		state.roll(level);
		if (state.pendingEntity != entity) {
			return;
		}
		int extra = state.entities.offer(entity, state.pendingExtraTicks, 1, false);
		Entity subject = state.pendingTimeSubject;
		state.pendingEntity = null;
		state.pendingTimeSubject = null;
		state.pendingExtraTicks = 0;
		for (int i = 0; i < extra; i++) {
			if (entity.isRemoved() || entity.level() != level || entity.isPassenger()
					|| entity.isVehicle() && EntityTimeRates.personalRate(entity) == 1.0F
					|| TimeStopState.shouldFreezeOnServer(entity) || EntityTimeRates.isPersonallyFrozen(entity)) {
				return;
			}
			if (EntityTimeRates.timeSubject(entity) != subject) {
				return;
			}
			if (state.entities.take(entity, 1, false) == 0) {
				return;
			}
			entity.setOldPosAndRot();
			entity.tickCount++;
			if (!EventHooks.fireEntityTickPre(entity).isCanceled()) {
				entity.tick();
				EventHooks.fireEntityTickPost(entity);
			}
		}
	}

	/** Shares a level's extra-entity-work budget with vehicle motion substeps. */
	public static boolean takeExtraEntityTick(ServerLevel level) {
		LevelTickRateState state = of(level);
		state.roll(level);
		return state.entities.takeFree(1) != 0;
	}

	static boolean owesMotion(ServerLevel level, Entity vehicle) {
		return of(level).entities.owes(vehicle, true);
	}

	static int extraMotionSteps(ServerLevel level, Entity vehicle, int wanted) {
		LevelTickRateState state = of(level);
		state.roll(level);
		return state.entities.offer(vehicle, wanted, 1, true);
	}

	static boolean takeMotionStep(ServerLevel level, Entity vehicle) {
		return of(level).entities.take(vehicle, 1, true) != 0;
	}

	/** The random tick speed a chunk of the level gets this tick. */
	public static int randomTickSpeed(ServerLevel level, int randomTickSpeed) {
		if (randomTickSpeed <= 0 || !LevelTimeRates.hasProviders()) {
			return randomTickSpeed;
		}
		LevelTickRateState state = of(level);
		state.roll(level);
		if (randomTickSpeed != state.randomTickSpeedIn) {
			state.randomTickSpeedIn = randomTickSpeed;
			state.randomTickSpeedOut = stepsAt(state.tick,
					LevelTimeRates.rate(LevelTimeRates.Channel.RANDOM_TICKS, level), randomTickSpeed);
		}
		return state.randomTickSpeedOut;
	}

	/** Uses the chunk's field rate and budgets only the extra work it adds to existing providers. */
	public static int randomTickSpeed(ServerLevel level, LevelChunk chunk, int randomTickSpeed) {
		LevelTickRateState state = of(level);
		state.chunkFaster = false;
		if (TimeFlowFields.isStill(level, chunk.getPos())) return 0;
		int baseline = randomTickSpeed(level, randomTickSpeed);
		if (randomTickSpeed <= 0) return baseline;
		state.roll(level);
		int scoped = TimeFlowFields.hasFields(level.getServer())
				? stepsAt(state.tick, LevelTimeRates.rateAt(LevelTimeRates.Channel.RANDOM_TICKS, level,
						chunk.getPos().x, chunk.getPos().z), randomTickSpeed) : baseline;
		state.chunkFaster = scoped > randomTickSpeed;
		int extra = Math.max(0, scoped - baseline);
		if (extra == 0 && !state.random.owes(chunk, false)) return scoped;
		int passes = 1; // Precipitation also makes one attempt per point of random tick speed.
		for (var section : chunk.getSections()) {
			if (section.isRandomlyTicking()) passes++;
		}
		// before this tick's work is added, so a debt that was saved with the chunk is written off as well
		state.random.keepAtMost(chunk, (long) RANDOM_DEBT_TICKS * randomTickSpeed);
		int granted = state.random.offer(chunk, extra, passes, false);
		int given = Math.min(scoped, baseline) + state.random.take(chunk, granted, false);
		// what a field that has gone still owes comes at the world's own pace
		state.chunkFaster |= given > randomTickSpeed;
		return given;
	}

	/** Whether the chunk asked about last is due, granted or not, or gets more random ticks this tick than the game gives it. */
	public static boolean isLastChunkFaster(ServerLevel level) {
		return of(level).chunkFaster;
	}

	/** How many times the level's ticking block entities run this tick: 1 at rate 1, 0 while they wait. */
	public static int blockEntitySteps(ServerLevel level) {
		if (!LevelTimeRates.hasProviders()) {
			return 1;
		}
		LevelTickRateState state = of(level);
		state.roll(level);
		if (state.blockEntitySteps < 0) {
			state.blockEntitySteps = stepsAt(state.tick, LevelTimeRates.rate(LevelTimeRates.Channel.BLOCK_ENTITIES, level), 1);
		}
		return state.blockEntitySteps;
	}

	public static int blockEntitySteps(ServerLevel level, int chunkX, int chunkZ) {
		if (!TimeFlowFields.hasFields(level.getServer())) {
			return blockEntitySteps(level);
		}
		return stepsAt(level.getGameTime(), LevelTimeRates.rateAt(LevelTimeRates.Channel.BLOCK_ENTITIES,
				level, chunkX, chunkZ), 1);
	}

	/** Takes up to {@code wanted} extra block entity ticks from the level's budget of this tick. */
	public static int takeExtraBlockEntityTicks(ServerLevel level, int wanted) {
		LevelTickRateState state = of(level);
		state.roll(level);
		return state.machines.takeFree(wanted);
	}

	public static int extraBlockEntitySteps(ServerLevel level, BlockEntity machine, int wanted) {
		LevelTickRateState state = of(level);
		state.roll(level);
		return state.machines.offer(machine, wanted, 1, false);
	}

	public static boolean takeBlockEntityStep(ServerLevel level, BlockEntity machine) {
		return of(level).machines.take(machine, 1, false) != 0;
	}

	/**
	 * The rate {@link #beginEntityTick} holds this entity's whole ticks to, 1 for an entity it lets tick once a tick as
	 * ever: a player, a Stand that keeps its user's time, a vehicle with a rider. Its clients are told this rate, so
	 * the two ask the same function.
	 */
	public static float scheduledRate(Entity entity) {
		if (!EntityTimeRates.hasProviders()) {
			return 1.0F;
		}
		return entityTickRate(entity, EntityTimeRates.timeSubject(entity), EntityTimeRates.personalRate(entity));
	}

	public static int personalPassengerSteps(ServerLevel level, Entity rider) {
		if (TimeFlowFields.isStill(rider)) return 0;
		return EntityTimeRates.personalRate(rider) == 1.0F ? 1
				: stepsAt(level.getGameTime(), scheduledRate(rider), 1);
	}

	public static void extraPersonalPassengerSteps(ServerLevel level, Entity vehicle, Entity rider) {
		LevelTickRateState state = of(level);
		state.roll(level);
		int wanted = Math.max(0, personalPassengerSteps(level, rider) - 1);
		int extra = state.entities.offer(rider, wanted, 1, false);
		for (int step = 0; step < extra; step++) {
			if (rider.isRemoved() || rider.getVehicle() != vehicle || EntityTimeRates.isPersonallyFrozen(rider)
					|| TimeStopState.shouldFreezeOnServer(rider) || state.entities.take(rider, 1, false) == 0) return;
			rider.setOldPosAndRot();
			rider.tickCount++;
			rider.rideTick();
		}
	}

	/** A scheduled tick moved to {@code triggerTick}. */
	public static <T> ScheduledTick<T> rescheduled(ScheduledTick<T> tick, long triggerTick) {
		return new ScheduledTick<>(tick.type(), tick.pos(), triggerTick, tick.priority(), tick.subTickOrder());
	}
}
