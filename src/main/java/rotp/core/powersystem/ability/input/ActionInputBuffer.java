package rotp.core.powersystem.ability.input;

import java.util.Iterator;

import org.jetbrains.annotations.ApiStatus;

import rotp.core.api.power.AbilityRefusals;
import rotp.core.api.timestop.TimeStopRestrictions;
import rotp.core.event.RipplesAbilityKeyPressEvent;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.network.NetworkPayloadValidation;
import rotp.core.network.s2c.TrAbilityUsePacket;
import rotp.core.powersystem.Power;
import rotp.core.powersystem.PowerClass;
import rotp.core.api.stand.ZeroingSpectatorAccess;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.ability.AbilityId;
import rotp.core.powersystem.ability.EntityActionAbility;
import rotp.core.powersystem.ability.condition.AvailableAbilities;
import rotp.core.powersystem.ability.condition.AvailableAbilities.AbilityConditionCheck;
import rotp.core.powersystem.ability.condition.ConditionCheck;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.entityaction.EntityActionInputState;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.entityaction.HeldInput;
import rotp.core.powersystem.entityaction.EntityActionInputState.HeldInputEntry;
import rotp.core.api.stand.StandAbilityFatigue;
import rotp.core.powersystem.standpower.StandDamageContext;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntityAbility;
import rotp.core.subsystems.powerimmunity.PowerAbilitySources;

import io.netty.buffer.Unpooled;
import javax.annotation.Nullable;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.network.PacketDistributor;

public class ActionInputBuffer {
	protected BufferedInputEntry buffered;

	public void bufferClickInput(AbilityId abilityToBuffer) {
		bufferClickInput(abilityToBuffer, null);
	}

	public void bufferClickInput(AbilityId abilityToBuffer, @Nullable byte[] extraInput) {
		bufferClickInput(abilityToBuffer, extraInput, (short) 0, 0L);
	}

	/** The press's key and input generation let its replay reach tracking players as the press itself did. */
	@ApiStatus.Internal
	public void bufferClickInput(AbilityId abilityToBuffer, @Nullable byte[] extraInput, short keyId, long inputGeneration) {
		this.buffered = new BufferedInputEntry(abilityToBuffer, InputMethod.CLICK, extraInput, keyId, inputGeneration);
	}

	public HeldInput bufferHeldInput(AbilityId abilityToBuffer) {
		return bufferHeldInput(abilityToBuffer, null);
	}

	public HeldInput bufferHeldInput(AbilityId abilityToBuffer, @Nullable byte[] extraInput) {
		return bufferHeldInput(abilityToBuffer, extraInput, (short) 0, 0L);
	}

	@ApiStatus.Internal
	public HeldInput bufferHeldInput(AbilityId abilityToBuffer, @Nullable byte[] extraInput, short keyId, long inputGeneration) {
		this.buffered = new BufferedInputEntry(abilityToBuffer, InputMethod.HOLD, extraInput, keyId, inputGeneration);
		return buffered;
	}

	/** Makes the waiting press one of the arms' mode: its replay goes to the Stand's arms as the press itself would have. */
	HeldInput keepByArms() {
		BufferedInputEntry press = buffered;
		buffered = new BufferedInputEntry(press.baseAbilityId, press.inputMethod, press.extraInput, press.keyId, press.inputGeneration, true);
		return buffered;
	}

	public static class BufferingState {
		protected boolean canBuffer;
		protected boolean isAlreadyBuffered;
		public boolean shouldBuffer;
		public boolean isActionSuccess;
		
		public static BufferingState clickCanBuffer() {
			BufferingState obj = new BufferingState();
			obj.canBuffer = true;
			return obj;
		}
		
		public static BufferingState clickOnly() {
			return new BufferingState();
		}
		
		public static BufferingState buffered() {
			BufferingState obj = new BufferingState();
			obj.isAlreadyBuffered = true;
			return obj;
		}

		// a replay: shouldBuffer then tells a press still held back from one refused
		static BufferingState replay() {
			BufferingState obj = buffered();
			obj.canBuffer = true;
			return obj;
		}
		
		public boolean canBuffer() {
			return canBuffer;
		}
		
		public boolean isBuffered() {
			return isAlreadyBuffered;
		}
		
		public void setToBuffer() {
			this.shouldBuffer = true;
		}
		
		public void setActionSuccess() {
			this.isActionSuccess = true;
		}
	}

	/** Forgets the press waiting in this buffer, if any. */
	public void clear() {
		buffered = null;
	}

	@ApiStatus.Internal
	public void discardBlockedInput(EntityActionInputState userInput) {
		BufferedInputEntry pending = buffered;
		if (pending == null || !TimeStopRestrictions.isHeldByAbsoluteStop(userInput.user)) return;
		AbilityId id = pending.baseAbilityId;
		Power<?> power = id.powerClass() != null ? id.powerClass().get(userInput.user) : null;
		Ability ability = power != null ? power.getAbility(id.nameInMoveset()) : null;
		if (ability == null || !id.equals(ability.abilityId)) {
			clearFailedBufferedInput(userInput, pending);
			return;
		}
		// the replay presses the key's variation, which the stop may forbid where it allows the base ability
		AbilityConditionCheck pressed = power.updateAvailableMoves().getContextVariationContainer(id.nameInMoveset());
		if (TimeStopRestrictions.blocksAbility(userInput.user, pressed != null ? pressed.ability : ability)) {
			clearFailedBufferedInput(userInput, pending);
		}
	}

	public void tickInputBuffer(EntityActionInputState userInput) {
		LivingEntity user = userInput.user;
		if (user.level().isClientSide()) return;

		discardBlockedInput(userInput);
		if (buffered != null) {
			BufferedInputEntry replaying = buffered;
			AbilityId baseAbilityId = replaying.baseAbilityId;
			Power<?> power = baseAbilityId.powerClass().get(user);
			if (power != null && power.hasPower() && baseAbilityId.powerTypeId().equals(power.getPowerType().getId())) {
				AvailableAbilities abilities = power.updateAvailableMoves();
				Ability ability = abilities.inMovesetAndCanBeUsed.get(baseAbilityId.nameInMoveset());
				if (replaying.byArms && ability instanceof StandEntityAbility move && power instanceof StandPower standPower
						&& move.armsForm(standPower, user) == null) {
					// what the ring turned the move into since is none for the arms: they do the key's own one, as at a press
					Ability own = power.getAbility(baseAbilityId.nameInMoveset());
					ability = own != null && abilities.getCheckedContainerFor(power, own).conditionCheck.isPositive() ? own : null;
				}
				// 1.16 StandEntity.checkInputBuffer clicked a queued action again only once its Stand could take it.
				if (ability != null && TimeStopRestrictions.blocksAbility(user, ability)) {
					clearFailedBufferedInput(userInput, replaying);
				}
				else if (ability != null && !(ability instanceof EntityActionAbility entityAction
						&& entityAction.wouldBufferInput(user))) {
					replay(userInput, replaying, ability);
				}
				else if (ability == null) {
					resendAddonRefusal(user, power, abilities.getContextVariationContainer(baseAbilityId.nameInMoveset()));
				}
			}
			else {
				clearFailedBufferedInput(userInput, replaying);
			}
		}
	}

	/**
	 * 1.16 StandEntity.checkInputBuffer clicked a queued action again every tick, and a click an add-on refused at the head
	 * of its checkConditions (Gold Experience Requiem's lockdown, on_disable) sent that refusal's message each time; the
	 * press stays queued as there. The port's own refusals keep it waiting silently.
	 */
	private static void resendAddonRefusal(LivingEntity user, Power<?> power, @Nullable AbilityConditionCheck container) {
		if (container == null) {
			return;
		}
		ConditionCheck addonRefusal = AbilityRefusals.refusal(container.ability, power);
		if (addonRefusal == null || addonRefusal.getWarning() == null) {
			return;
		}
		ConditionCheck check = container.ability.checkConditions(power);
		if (!check.isPositive() && addonRefusal.getWarning().equals(check.getWarning())) {
			ConditionCheck.sendActionFailedMessage(container.ability, check, user);
		}
	}

	/**
	 * 1.16 replayed a queued action through clickAction, as a new click: its conditions, its cooldown on perform
	 * (PowerBaseImpl.performAction) and its sync. Here the replay is asked to the key press listeners again, marked
	 * as a replay (a listener may still cancel or replace it), and a press that starts gets its cooldown (a held action
	 * takes it after its hold, as from a press) and reaches tracking players, which AbilityInput.keyPress left to this
	 * moment. A replay its own checks refuse is dropped.
	 */
	private void replay(EntityActionInputState userInput, BufferedInputEntry replaying, Ability ability) {
		LivingEntity user = userInput.user;
		BufferingState bufferingState = BufferingState.replay();
		FriendlyByteBuf replayInput = null;
		try {
			RipplesAbilityKeyPressEvent event = NeoForge.EVENT_BUS.post(new RipplesAbilityKeyPressEvent(
					user, ability, replaying.inputMethod, 0, true));
			ability = event.ability;
			if (ability == null) {
				throw new IllegalStateException(
						"Ability key press event returned a null ability");
			}
			if (TimeStopRestrictions.blocksAbility(user, ability)) {
				clearFailedBufferedInput(userInput, replaying);
				return;
			}
			if (!user.level().isClientSide() && !ZeroingSpectatorAccess.allowsExecution(user, ability, replaying.inputMethod)) {
				return;
			}
			if (event.isCanceled()) {
				rebindHeldKey(userInput, replaying, ability, event.newHeldInput);
				return;
			}
			byte[] extraInput = replaying.extraInput;
			replayInput = new FriendlyByteBuf(extraInput != null
					? Unpooled.wrappedBuffer(extraInput)
					: Unpooled.buffer(
							256,
							NetworkPayloadValidation.MAX_ABILITY_EXTRA_BYTES));
			if (extraInput == null) {
				ability.writeExtraInput(replayInput, user, false);
				NetworkPayloadValidation.requireOutboundByteLength(
						replayInput.readableBytes(),
						NetworkPayloadValidation.MAX_ABILITY_EXTRA_BYTES,
						"buffered ability replay input");
			}
			HeldInput newAction;
			try (var stand = StandDamageContext.enter(StandDamageContext.of(ability.abilityId.powerClass(), user));
					var use = StandAbilityFatigue.enterUse(user, ability);
					var arms = userInput.pressByArms(replaying.byArms);
					var scope = PowerAbilitySources.open(user, ability, user)) {
				newAction = ability.onKeyPress(
						user.level(), user, replayInput,
						replaying.inputMethod, 0, bufferingState);
			}
			if (bufferingState.isActionSuccess) {
				Power<?> abilityPower = ability.abilityId.powerClass() != null
						? ability.abilityId.powerClass().get(user) : null;
				if (abilityPower != null && ability.shouldSetCooldownOnKeyPress(replaying.inputMethod)) {
					EntityActionInstance holdTakingCooldown = EntityActionAbility.getHoldTakingCooldown(ability, newAction);
					if (holdTakingCooldown != null) {
						holdTakingCooldown.takeCooldownAfterHold();
					}
					else {
						ability.setCooldownOnUse(abilityPower);
					}
				}
				rebindHeldKey(userInput, replaying, ability, newAction);
				sendReplayToTracking(userInput, replaying, ability);
			}
			else if (!bufferingState.shouldBuffer) {
				rebindHeldKey(userInput, replaying, ability, newAction);
			}
		}
		catch (RuntimeException error) {
			clearFailedBufferedInput(userInput, replaying);
			throw error;
		}
		finally {
			if (replayInput != null) {
				replayInput.release();
			}
		}
	}

	private void rebindHeldKey(EntityActionInputState userInput, BufferedInputEntry replayed, Ability ability, @Nullable HeldInput newAction) {
		// as a direct press, a replay that holds nothing leaves its key holding nothing
		if (newAction == null) {
			clearFailedBufferedInput(userInput, replayed);
			return;
		}
		HeldInputEntry rebound = null;
		for (HeldInputEntry heldKeyAction : userInput.heldKeys.values()) {
			if (heldKeyAction.action == replayed) {
				rebound = heldKeyAction;
				break;
			}
		}
		if (rebound != null) {
			// the release opens its scope with the ability that was replayed, which a listener may have replaced
			PowerClass<?> powerClass = ability.abilityId.powerClass();
			if (rebound.powerClass != powerClass) {
				rebound = new HeldInputEntry(rebound.keyId, rebound.generation, powerClass, newAction);
				userInput.heldKeys.put(rebound.keyId, rebound);
			}
			rebound.ability = ability;
			rebound.action = newAction;
			rebound.abilitySource = PowerAbilitySources.id(ability.abilityId);
		}
		if (buffered == replayed) {
			buffered = null;
		}
	}

	// A later press of the same key has already reached tracking players; a replay of the older one would be stale there.
	private static void sendReplayToTracking(EntityActionInputState userInput, BufferedInputEntry replayed, Ability ability) {
		if (replayed.inputGeneration <= 0L
				|| replayed.inputGeneration < userInput.latestInputGeneration(replayed.keyId)) {
			return;
		}
		LivingEntity user = userInput.user;
		PacketDistributor.sendToPlayersTrackingEntity(
				user,
				TrAbilityUsePacket.keyPress(
						user.getId(), replayed.keyId, replayed.inputGeneration,
						ability, replayed.inputMethod, 0, user));
	}

	private void clearFailedBufferedInput(
			EntityActionInputState userInput,
			BufferedInputEntry failed) {
		if (buffered == failed) {
			buffered = null;
		}
		Iterator<HeldInputEntry> iterator =
				userInput.heldKeys.values().iterator();
		while (iterator.hasNext()) {
			if (iterator.next().action == failed) {
				iterator.remove();
			}
		}
	}

	@Nullable
	public static byte[] copyRemainingBytes(@Nullable FriendlyByteBuf source) {
		if (source == null || source.readableBytes() <= 0) {
			return null;
		}
		int length = NetworkPayloadValidation.requireOutboundByteLength(
				source.readableBytes(),
				NetworkPayloadValidation.MAX_ABILITY_EXTRA_BYTES,
				"buffered ability input");
		byte[] bytes = new byte[length];
		source.getBytes(source.readerIndex(), bytes);
		return bytes;
	}
	
	public static ActionInputBuffer get(LivingEntity user) {
		EntityActionInputState inputState = user.getData(ModDataAttachmentTypes.ENTITY_ABILITY_INPUT.get());
		return inputState != null ? inputState.inputBuffer : null;
	}


	/** @param byArms a click of the arms' mode (StandEntityAbility#armsForm) */
	public static record BufferedInputEntry(AbilityId baseAbilityId, InputMethod inputMethod, @Nullable byte[] extraInput,
			short keyId, long inputGeneration, boolean byArms) implements HeldInput {

		public BufferedInputEntry(AbilityId baseAbilityId, InputMethod inputMethod, @Nullable byte[] extraInput,
				short keyId, long inputGeneration) {
			this(baseAbilityId, inputMethod, extraInput, keyId, inputGeneration, false);
		}

		public BufferedInputEntry(AbilityId baseAbilityId, InputMethod inputMethod, @Nullable byte[] extraInput) {
			this(baseAbilityId, inputMethod, extraInput, (short) 0, 0L);
		}

		@Override
		public void onKeyRelease(LivingEntity user) {
			ActionInputBuffer inputBuffer = ActionInputBuffer.get(user);
			if (inputBuffer == null) return;
			
			// Remove itself from the input buffer, if the key was released before the queued action could start

			if (inputMethod == InputMethod.HOLD) {
				EntityActionInputState inputState = user.getData(ModDataAttachmentTypes.ENTITY_ABILITY_INPUT.get());
				if (inputState != null) {
					ActionInputBuffer own = inputState.inputBuffer(baseAbilityId.powerClass());
					if (own.buffered == this) {
						own.buffered = null;
					}
				}
			}
		}

	}
}
