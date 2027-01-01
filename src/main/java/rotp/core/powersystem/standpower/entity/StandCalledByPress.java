package rotp.core.powersystem.standpower.entity;

import java.util.Set;
import java.util.function.Supplier;

import javax.annotation.Nullable;

import rotp.core.impl.stands._entitybase.StandEntityManualControlToggle;
import rotp.core.powersystem.Power;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.ability.condition.AvailableAbilities.AbilityConditionCheck;
import rotp.core.powersystem.ability.condition.ConditionCheck;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.type.NoSummonStandType;
import rotp.core.powersystem.standpower.type.StandType;

import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.world.entity.LivingEntity;

/**
 * A skill of the Stand's bar that its own conditions refuse while the Stand is away: it is asked again with the Stand there,
 * and the Stand comes out in the same press and does it (owner, R778 #812
 * 「在同一次操作裡瞬間將替身一併召喚出來並無縫施放該技能」, #819). Skills that {@link StandEntityAbility} summons for and those
 * that need no Stand are never refused for that, so they do not come here. No mouse button does: with the Stand away the
 * clicks are the player's own.
 * <p>
 * The question is put with a body nobody hears of ({@link #ask}). Only when it is allowed then does the Stand come, by its
 * type's own summon; a skill that does not begin even so takes it back, as one an auto-summon made for a refused press. Arms
 * that the arms' mode has out become the whole Stand. A Stand without a body, or one that hands over a tool as it comes
 * ({@link EntityStandType#handsOverItsTool}), cannot be asked that way: it comes out and stays, whatever it answers. Server
 * side but for {@link #isRefusedForIt} and {@link #isDrawnUsable}.
 */
public final class StandCalledByPress implements AutoCloseable {
	private final LivingEntity user;
	private final StandPower power;
	/** Null for a Stand that has come out to stay. */
	@Nullable private final StandEntity stand;
	/** What {@link StandEntity#armsState} was, or -1 for a Stand made anew. */
	private final int armsBefore;
	private boolean goesOff;

	private StandCalledByPress(LivingEntity user, StandPower power, @Nullable StandEntity stand, int armsBefore) {
		this.user = user;
		this.power = power;
		this.stand = stand;
		this.armsBefore = armsBefore;
	}

	/** Whether this refusal may be for want of the Stand alone, so that a press calls it. On either side. */
	public static boolean isRefusedForIt(Ability ability, ConditionCheck refusal, Power<?> power) {
		if (refusal.isPositive() || refusal.isCooldownOnly() || !(power instanceof StandPower standPower)
				|| !standPower.hasPower() || standPower.getPowerType() instanceof NoSummonStandType) {
			return false;
		}
		// the key that steers the Stand: no skill, and with the Stand away it does nothing as before
		if (ability instanceof StandEntityManualControlToggle) {
			return false;
		}
		StandEntity stand = standPower.getSummonedStandEntity();
		boolean away = stand != null ? stand.isArmsOfMode() : !standPower.isSummoned();
		return away && ability.checkMainModLogicConditions(power).isPositive();
	}

	/** The add-ons' own refusals that name nothing but the Stand that is away or its tool, by what their text keys end with. */
	private static final Set<String> ASKS_FOR_STAND = Set.of("not_summoned", "summon_first", "needs_stand", "message.summon",
			"no_cream", "no_cream.main", "no_tears_blade");

	/**
	 * Whether the refused skill is drawn usable for that: its refusal gives no reason or that one. One that says something
	 * else (no stamina, no target) would stand with the Stand out as well. Client side.
	 */
	public static boolean isDrawnUsable(Ability ability, ConditionCheck refusal, Power<?> power) {
		boolean forStand = refusal.getWarning() == null || refusal.getWarning().getContents() instanceof TranslatableContents text
				&& ASKS_FOR_STAND.stream().anyMatch(text.getKey()::endsWith);
		return forStand && isRefusedForIt(ability, refusal, power);
	}

	/**
	 * What the skill answers with the whole Stand there.
	 *
	 * @param question works out the skill of the press from the power's moves; null counts as refused
	 */
	public static ConditionCheck ask(LivingEntity user, StandPower power, Supplier<AbilityConditionCheck> question) {
		if (!(power.getPowerType() instanceof EntityStandType type) || type.handsOverItsTool()) {
			return ConditionCheck.POSITIVE;
		}
		StandEntity body = type.bodyToAsk(user);
		return power.askAsIfOut(body, () -> {
			StandEntityAbility.takeUsersPressAim(user, body);
			AbilityConditionCheck answer = question.get();
			return answer != null ? answer.conditionCheck : ConditionCheck.NEGATIVE;
		});
	}

	/**
	 * Calls the Stand for the skill that is allowed with it; the power's moves are worked out anew.
	 *
	 * @return null when it cannot come
	 */
	@Nullable
	public static StandCalledByPress call(LivingEntity user, StandPower power, Ability ability) {
		StandType type = power.getPowerType();
		StandEntity arms = power.getSummonedStandEntity();
		StandCalledByPress called;
		if (arms != null) {
			called = new StandCalledByPress(user, power, arms, arms.armsState());
			arms.joinBodyToArms();
		}
		else if (type instanceof EntityStandType entityType && entityType.handsOverItsTool()) {
			if (!type.onTrySummon(user, power) || !type.summon(user, power)) {
				return null;
			}
			called = new StandCalledByPress(user, power, null, -1);
		}
		else if (type instanceof EntityStandType entityType) {
			if (!entityType.summon(user, power, entity -> {}, false, ability) || power.getSummonedStandEntity() == null) {
				return null;
			}
			StandEntityAbility.takeUsersPressAim(user, power.getSummonedStandEntity());
			called = new StandCalledByPress(user, power, power.getSummonedStandEntity(), -1);
		}
		else if (type != null && type.summon(user, power)) {
			called = new StandCalledByPress(user, power, null, -1);
		}
		else {
			return null;
		}
		power.recomputeAvailableMoves();
		return called;
	}

	/** The skill is not refused any more. Its Stand is in the world before what is no action of the Stand itself begins. */
	public void allowed(Ability ability) {
		if (stand != null && armsBefore < 0 && !(ability instanceof StandEntityAbility)) {
			enter();
			goesOff = true;
		}
	}

	/** After the press. @param started whether the skill has begun, else the Stand goes again as after a refusal */
	public void pressed(boolean started) {
		goesOff |= started;
		if (goesOff && stand != null && armsBefore < 0) {
			enter();
		}
		else if (goesOff && stand != null && power.getPowerType() instanceof EntityStandType type) {
			// no other arms count as a Stand that is away (isRefusedForIt)
			stand.playSoundOfBodyAtArmsOfMode();
			type.triggerFullSummonAdvancement(user, stand);
		}
	}

	private void enter() {
		if (!stand.isAddedToLevel() && !stand.isRemoved() && power.getSummonedStandEntity() == stand
				&& power.getPowerType() instanceof EntityStandType type) {
			type.finalizeStandSummonFromAction(user, power, stand, true);
		}
	}

	@Override
	public void close() {
		if (goesOff || stand == null || power.getSummonedStandEntity() != stand) {
			return;
		}
		if (armsBefore >= 0) {
			stand.restoreArmsState((byte) armsBefore);
		}
		else if (!stand.isAddedToLevel() && power.getPowerType() instanceof EntityStandType type) {
			type.finalizeStandSummonFromAction(user, power, stand, false);
		}
		power.recomputeAvailableMoves();
	}
}
