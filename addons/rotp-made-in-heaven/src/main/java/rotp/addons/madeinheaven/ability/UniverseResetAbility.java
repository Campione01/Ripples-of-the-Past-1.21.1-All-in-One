package rotp.addons.madeinheaven.ability;

import javax.annotation.Nullable;

import rotp.core.powersystem.Power;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.ability.AbilityId;
import rotp.core.powersystem.ability.AbilityType;
import rotp.core.powersystem.ability.condition.ConditionCheck;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.entityaction.type.EntityActionType;
import rotp.core.powersystem.standpower.StandInstance.StandPart;
import rotp.core.powersystem.standpower.entity.StandEntityAbility;
import rotp.core.util.functions.JojoModUtil;

import rotp.addons.madeinheaven.MadeInHeavenAddon;
import net.minecraft.server.level.ServerPlayer;

/**
 * The 5,000-point skill that lets a climb end the universe (UniverseResetService.onClimbEnd). The universe ends only
 * at the top of the climb, so the action cannot be pressed; 1.16's burst (Resistance, the 60 s locks, Mining Fatigue)
 * and its 300-stamina condition are gone, replaced by the new universe's arrival (DECISIONS round 3, I.10).
 */
public final class UniverseResetAbility
        extends StandEntityAbility {

    public UniverseResetAbility(
            AbilityType<?> abilityType, AbilityId abilityId) {
        super(
                abilityType,
                abilityId,
                UniverseResetAction::new);
        partsRequired(StandPart.MAIN_BODY);
        resolveLevelToUnlock(4);
        setDefaultPhaseLength(ActionPhase.WINDUP, 0);
        setDefaultPhaseLength(ActionPhase.PERFORM, 1);
        setDefaultPhaseLength(ActionPhase.RECOVERY, 0);
    }

    @Override
    public ConditionCheck checkSpecificConditions(
            Power<?> context) {
        ConditionCheck base =
                super.checkSpecificConditions(context);
        return base.isPositive() ? ConditionCheck.noMessage(false) : base;
    }

    /** The user's line as the universe ends; shoutingAbility, when pressed, follows the 1.16 sneak rule. */
    public static void shout(
            ServerPlayer owner, @Nullable EntityActionType shoutingAbility) {
        // 1.16 mih_universe_reset .shout(MIH_UNIVERSE_RESET_USER): a user voice line
        if (shoutingAbility != null) {
            Ability.sayShoutOf(
                    shoutingAbility,
                    owner,
                    MadeInHeavenAddon.MIH_UNIVERSE_RESET_USER);
        }
        else {
            JojoModUtil.sayVoiceLine(
                    owner,
                    MadeInHeavenAddon.MIH_UNIVERSE_RESET_USER);
        }
    }

    private static final class UniverseResetAction
            extends EntityActionInstance {
        private UniverseResetAction(
                EntityActionType ability) {
            super(ability);
        }
    }
}
