package rotp.core.powersystem.entityaction;

import java.util.concurrent.atomic.AtomicLong;

import javax.annotation.Nullable;

import org.jetbrains.annotations.ApiStatus;

import rotp.core.api.timestop.TimeStopRestrictions;
import rotp.core.entityattachment.TickingEntityData;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.ability.input.ActionInputBuffer;
import rotp.core.powersystem.ability.input.InputKeyId;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.subsystems.timestop.TimeStopStands;
import rotp.core.subsystems.timestop.TimeStopState;

import it.unimi.dsi.fastutil.ints.Int2ObjectArrayMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import it.unimi.dsi.fastutil.ints.Int2LongArrayMap;
import it.unimi.dsi.fastutil.ints.Int2LongMap;
import net.minecraft.world.entity.LivingEntity;

@ApiStatus.Internal
public class EntityActionInputState implements TickingEntityData {
	private static final AtomicLong CLIENT_INPUT_GENERATION =
			new AtomicLong();

	public final LivingEntity user;
	/** The Stand power's input buffer (and that of any ability of no power class). */
	public final ActionInputBuffer inputBuffer = new ActionInputBuffer();
	/** The non-Stand power's input buffer: 1.16 kept a press per power, so each power's press waits on its own. */
	@ApiStatus.Internal
	public final ActionInputBuffer playerPowerInputBuffer = new ActionInputBuffer();

	public ActionInputBuffer inputBuffer(@Nullable PowerClass<?> powerClass) {
		return powerClass == PowerClass.PLAYER_POWER ? playerPowerInputBuffer : inputBuffer;
	}

	public EntityActionInputState(LivingEntity entity) {
		this.user = entity;
		addTicking(entity);
	}

	@Override
	public void tick() {
		// An ordinary stop keeps the queued press. An absolute stop must not deliver it on thaw.
		// A Stand the stop leaves moving is not skipped: it acts for its user, who stands still.
		if (TimeStopState.shouldFreezeOnServer(user) && !standMovesInStop()) {
			discardBlockedBuffers();
			return;
		}
		// 1.16's power order: the non-Stand power first
		playerPowerInputBuffer.tickInputBuffer(this);
		inputBuffer.tickInputBuffer(this);
	}

	public void discardBlockedBuffers() {
		if (!TimeStopRestrictions.isHeldByAbsoluteStop(user)) return;
		timeStopFirstPressTime = NO_PRESS;
		timeStopHeldBackPressTime = NO_PRESS;
		playerPowerInputBuffer.discardBlockedInput(this);
		inputBuffer.discardBlockedInput(this);
	}

	private boolean standMovesInStop() {
		StandPower power = StandPower.get(user);
		StandEntity stand = power != null ? power.getSummonedStandEntity() : null;
		return stand != null && TimeStopStands.moves(stand);
	}

	// TODO (entity action 2) if the player logs out and the action gets saved in NBT, after relog they won't be able to stop the action - fix that
	@ApiStatus.Internal
	public final Int2ObjectMap<HeldInputEntry> heldKeys = new Int2ObjectArrayMap<>();
	private final InputGenerationTracker inputGenerations =
			new InputGenerationTracker();

	/** No press yet: far enough from any game time that a difference with it does not overflow. */
	@ApiStatus.Internal
	public static final long NO_PRESS = Long.MIN_VALUE / 2;
	/** Game time of the press that began a time stop's charge and may become a double press's first (TimeStopAbility). */
	@ApiStatus.Internal
	public long timeStopFirstPressTime = NO_PRESS;
	/** Game time of the last time stop press the Stand power's held action kept in the input buffer (TimeStopAbility). */
	@ApiStatus.Internal
	public long timeStopHeldBackPressTime = NO_PRESS;
	/** Game time of the press that last resumed the user's own time stop. */
	@ApiStatus.Internal
	public long timeStopResumePressTime = NO_PRESS;

	private boolean pressByArms;

	/** Ends the press {@link #pressByArms(boolean)} marked. */
	public interface ArmsPress extends AutoCloseable {
		@Override
		void close();
	}

	/**
	 * Marks the press handled until the result is closed as one of the arms' mode, or not (StandEntityAbility#armsForm). For
	 * an add-on too, whose own packet carries a press on. Server side.
	 */
	public ArmsPress pressByArms(boolean byArms) {
		boolean before = pressByArms;
		pressByArms = byArms;
		return () -> pressByArms = before;
	}

	/** Whether the press handled now came in the arms' mode, false outside a press. Server side. */
	public boolean isPressByArms() {
		return pressByArms;
	}

	@ApiStatus.Internal
	public long nextInputGeneration(short keyId) {
		return user.level().isClientSide()
				? inputGenerations.nextSessionInputGeneration(keyId)
				: inputGenerations.nextInputGeneration(keyId);
	}

	@ApiStatus.Internal
	public boolean acceptNetworkPressGeneration(
			short keyId, long generation) {
		return inputGenerations.acceptNetworkPressGeneration(
				keyId, generation);
	}

	@ApiStatus.Internal
	public boolean adoptInputGeneration(short keyId, long generation) {
		return inputGenerations.adoptInputGeneration(keyId, generation);
	}

	@ApiStatus.Internal
	public void observeInputGeneration(short keyId, long generation) {
		inputGenerations.observeInputGeneration(keyId, generation);
	}

	@ApiStatus.Internal
	public long latestInputGeneration(short keyId) {
		return inputGenerations.latestInputGeneration(keyId);
	}

	@ApiStatus.Internal
	public static final class InputGenerationTracker {
		private final Int2LongMap latestInputGenerations =
				new Int2LongArrayMap();
		private long inputGenerationCounter;

		public long nextInputGeneration(short keyId) {
			if (inputGenerationCounter == Long.MAX_VALUE) {
				throw new IllegalStateException(
						"Ability input generation exhausted");
			}
			long generation = ++inputGenerationCounter;
			remember(keyId, generation);
			return generation;
		}

		public long nextSessionInputGeneration(short keyId) {
			long generation = nextClientSessionGeneration(
					inputGenerationCounter);
			observeInputGeneration(keyId, generation);
			return generation;
		}

		public boolean acceptNetworkPressGeneration(
				short keyId, long generation) {
			if (generation <= latestInputGeneration(keyId)) {
				return false;
			}
			observeInputGeneration(keyId, generation);
			return true;
		}

		public boolean adoptInputGeneration(short keyId, long generation) {
			if (generation <= 0L
					|| generation < latestInputGeneration(keyId)) {
				return false;
			}
			observeInputGeneration(keyId, generation);
			return true;
		}

		public void observeInputGeneration(short keyId, long generation) {
			if (generation <= 0L) {
				throw new IllegalArgumentException(
						"Ability input generation must be positive");
			}
			if (generation > latestInputGeneration(keyId)) {
				remember(keyId, generation);
			}
			inputGenerationCounter = Math.max(
					inputGenerationCounter, generation);
		}

		public long latestInputGeneration(short keyId) {
			return latestInputGenerations.getOrDefault(keyId, 0L);
		}

		// A press that no key made has an id of its own: nothing comes later that would have to be compared with it.
		private void remember(short keyId, long generation) {
			if (!InputKeyId.isWithoutKey(keyId)) {
				latestInputGenerations.put(keyId, generation);
			}
		}
	}

	private static long nextClientSessionGeneration(long localFloor) {
		while (true) {
			long current = CLIENT_INPUT_GENERATION.get();
			long floor = Math.max(current, localFloor);
			if (floor == Long.MAX_VALUE) {
				throw new IllegalStateException(
						"Ability input generation exhausted");
			}
			if (CLIENT_INPUT_GENERATION.compareAndSet(
					current, floor + 1L)) {
				return floor + 1L;
			}
		}
	}

	public static class HeldInputEntry {
		public final short keyId;
		public final long generation;
		public final PowerClass<?> powerClass;
		@Nullable public HeldInput action;
		@Nullable public Ability ability;
		@Nullable public net.minecraft.resources.ResourceLocation abilitySource;

		public HeldInputEntry(
				short keyId,
				PowerClass<?> powerClass,
				HeldInput action) {
			this(keyId, 0L, powerClass, action);
		}

		public HeldInputEntry(
				short keyId,
				long generation,
				PowerClass<?> powerClass,
				HeldInput action) {
			this.keyId = keyId;
			this.generation = generation;
			this.powerClass = powerClass;
			this.action = action;
		}
	}

}
