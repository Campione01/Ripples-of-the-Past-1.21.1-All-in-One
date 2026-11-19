package rotp.core.impl.stands.boyiiman;

import javax.annotation.Nullable;

import rotp.core.impl.stands.boyiiman.BoyIIManTheft.StolenRef;
import rotp.core.powersystem.Power;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.ability.AbilityId;
import rotp.core.powersystem.ability.AbilityType;
import rotp.core.powersystem.ability.condition.AvailableAbilities;
import rotp.core.powersystem.ability.condition.ConditionCheck;

/**
 * The donor's Stolen Ability slots: each becomes the ability its user took in that order (BoyIIManTheft), held in his
 * moveset under that ability's own name, and is used as that ability.
 */
public class BoyIIManStolenAbility extends Ability {
	public static final String FIRST = "stolen_ability";
	public static final String SECOND = "stolen_ability_second";
	public static final String THIRD = "stolen_ability_third";
	private final int slot;

	public BoyIIManStolenAbility(AbilityType<?> abilityType, AbilityId abilityId) {
		super(abilityType, abilityId);
		this.slot = slotOf(abilityId.nameInMoveset());
	}

	static int slotOf(String name) {
		return switch (name) {
			case SECOND -> 1;
			case THIRD -> 2;
			default -> 0;
		};
	}

	@Override
	@Nullable
	public Ability replaceWithSubAbility(Power<?> context, AvailableAbilities abilities) {
		StolenRef ref = BoyIIManTheft.heldRef(context.getUser(), slot);
		Ability stolen = ref != null && context.hasPower() ? context.getMoveset().getAbility(ref.name()) : null;
		return stolen != null && stolen.getBorrowedFromStand() != null ? stolen : this;
	}

	@Override
	public ConditionCheck checkSpecificConditions(Power<?> context) {
		return ConditionCheck.createNegative("no_stolen_ability");
	}
}
