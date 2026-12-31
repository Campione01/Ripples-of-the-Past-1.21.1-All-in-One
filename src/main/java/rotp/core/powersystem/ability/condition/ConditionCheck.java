package rotp.core.powersystem.ability.condition;

import javax.annotation.Nullable;

import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.entityaction.EntityActionInstance;

import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;

public class ConditionCheck {
	private final boolean positive;
	private final Component warning;
	private final boolean continueHold;
	private final boolean cooldownOnly;
	private final boolean callsStand;

	public static final ConditionCheck POSITIVE = new ConditionCheck(true, null, false);
	public static final ConditionCheck NEGATIVE = new ConditionCheck(false, null, false);
	public static final ConditionCheck NEGATIVE_CONTINUE_HOLD = new ConditionCheck(false, null, true);
	/**
	 * The silent refusal of the running action's own ability pressed again while its power still holds that action by
	 * the key: a press is refused as by {@link #NEGATIVE}, but the slot is drawn usable
	 * ({@link AvailableAbilities.AbilityConditionCheck#drawnCondition}), as 1.16 refused that press in
	 * PowerBaseImpl.onClickAction and not by the action's checkRequirements.
	 */
	public static final ConditionCheck NEGATIVE_OWN_HELD_PRESSED_AGAIN = new ConditionCheck(false, null, false);
	/**
	 * Only a drawn condition ({@link AvailableAbilities.AbilityConditionCheck#drawnCondition}), never a slot's own check:
	 * a press that would wait in the input buffer behind its Stand's task, as 1.16 queued it (NEGATIVE_QUEUEABLE), drawn
	 * at brightness 0.75 and alpha 0.75.
	 */
	public static final ConditionCheck NEGATIVE_QUEUED = new ConditionCheck(false, null, false);

	public static ConditionCheck createNegative(Component warning) {
		return new ConditionCheck(false, warning, false);
	}
	
	public static ConditionCheck createNegative(String warningPostfix) {
		return new ConditionCheck(false, message(warningPostfix), false);
	}
	
	public static MutableComponent message(String warningPostfix) {
		return Component.translatable("jojo.message.action_condition." + warningPostfix);
	}
	
	public static ConditionCheck noMessage(boolean isPositive) {
		return isPositive ? POSITIVE : NEGATIVE;
	}
	
	private ConditionCheck(boolean positive, Component warning, boolean continueHold) {
		this(positive, warning, continueHold, false, false);
	}

	private ConditionCheck(boolean positive, Component warning, boolean continueHold, boolean cooldownOnly, boolean callsStand) {
		this.positive = positive;
		this.warning = warning;
		this.continueHold = continueHold;
		this.cooldownOnly = cooldownOnly;
		this.callsStand = callsStand;
	}
	
	public boolean isPositive() {
		return positive;
	}
	
	@Nullable
	public Component getWarning() {
		return warning;
	}

	public ConditionCheck setContinueHold() {
		return setContinueHold(true);
	}

	public ConditionCheck setContinueHold(boolean continueHold) {
		return new ConditionCheck(positive, warning, continueHold, cooldownOnly, callsStand);
	}

	public boolean shouldContinueHold() {
		return !positive && continueHold;
	}

	/** The same refusal, known to have the ability's own cooldown for its one reason. */
	public ConditionCheck asCooldownOnly() {
		return positive || cooldownOnly ? this : new ConditionCheck(false, warning, continueHold, true, false);
	}

	/** The same refusal of a skill whose Stand is away: a press calls the Stand and asks again (StandCalledByPress). */
	public ConditionCheck asCallingStand() {
		return positive || callsStand ? this : new ConditionCheck(false, warning, continueHold, cooldownOnly, true);
	}

	/**
	 * Whether a press may still go off, its Stand coming with it. Told on the client for its own player alone, where the
	 * skill is drawn usable ({@link Ability#onConditionCheck}); false anywhere else.
	 */
	public boolean isCallingStand() {
		return callsStand;
	}

	/**
	 * Whether only the ability's own cooldown refuses it. Told on the client for its own player alone, where the ability is
	 * drawn ({@link Ability#onConditionCheck}); false anywhere else.
	 */
	public boolean isCooldownOnly() {
		return cooldownOnly;
	}
	
	/**
	 * Shows the refusal's message on a player's action bar. Silent in a held charge's firing tick when sent from that
	 * action's canContinueAction or own tick (EntityActionInstance#isChargeFiringTick): 1.16 checked that tick only
	 * through stopHeldAction(true), which said nothing.
	 */
	public static void sendActionFailedMessage(@Nullable Ability ability, ConditionCheck result, LivingEntity user) {
		if (!user.level().isClientSide() && (ability == null || ability.sendsConditionMessage())
				&& !EntityActionInstance._isOwnTickSilent()) {
			Component message = result.getWarning();
			
			if (message != null && user instanceof ServerPlayer player) {
				player.displayClientMessage(message, true);
			}
		}
	}

}
