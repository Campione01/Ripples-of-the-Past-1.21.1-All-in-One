package rotp.addons.tusk.ability;

import net.minecraft.world.entity.LivingEntity;
import rotp.addons.tusk.TuskAddon;
import rotp.addons.tusk.TuskConfig;
import rotp.addons.tusk.entity.TuskEntity;
import rotp.addons.tusk.state.TuskState;
import rotp.addons.tusk.time.TuskTimeStop;
import rotp.core.config.client.PlayerClientBroadcastedSettings;
import rotp.core.powersystem.Power;
import rotp.core.powersystem.ability.AbilityId;
import rotp.core.powersystem.ability.AbilityType;
import rotp.core.powersystem.ability.EntityActionAbility;
import rotp.core.powersystem.ability.condition.ConditionCheck;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.entityaction.type.EntityActionType;
import rotp.core.powersystem.standpower.StandPower;

public final class TuskAdvanceAbility extends EntityActionAbility {
    public static final String NAME = "tusk_advance";

    public TuskAdvanceAbility(AbilityType<?> type, AbilityId id) {
        super(type, id, AdvanceAction::new);
        resolveLevelToUnlock(3);
        setDefaultPhaseLength(ActionPhase.PERFORM, 1);
    }

    @Override
    public boolean isAbilityAvailable(Power<?> power) {
        return TuskAddon.isAct4User(power.getUser()) && super.isAbilityAvailable(power);
    }

    @Override
    public boolean canUserSeeInStoppedTime(LivingEntity user, Power<?> power) {
        return TuskAddon.isTuskUser(user);
    }

    @Override
    public boolean canBeUsedInStoppedTime(Power<?> power) {
        return power != null && TuskTimeStop.powered(power.getUser());
    }

    @Override
    public ConditionCheck checkSpecificConditions(Power<?> power) {
        if (!(power instanceof StandPower standPower)
                || !(standPower.getSummonedStandEntity() instanceof TuskEntity stand)
                || !standPower.isSummoned() || stand.getAct() != TuskAddon.ACT_4) {
            return ConditionCheck.NEGATIVE;
        }
        if (advancing(stand)) {
            return ConditionCheck.POSITIVE;
        }

        LivingEntity user = power.getUser();
        TuskState state = TuskAddon.state(user);
        return ConditionCheck.noMessage(state != null && !state.isChangingAct() && !state.isCharging()
                && !state.isShockwaving() && !user.isUsingItem() && !stand.isManuallyControlled()
                && !stand.isNailAssaultBusy());
    }

    @Override
    public int getCooldown(Power<?> power, int ticksHeld) {
        return power instanceof StandPower standPower ? cooldownTicks(standPower) : 0;
    }

    @Override
    public void setCooldownOnUse(Power<?> power, int ticksHeld) {
        // The controller takes the cooldown when Advance ends, including a cancelled grab.
    }

    public static int cooldownTicks(StandPower power) {
        return power.isUserCreative() || PlayerClientBroadcastedSettings.isNoStandAbilityCooldownEnabled(power)
                ? 0 : TuskConfig.assaultCooldownTicks(0);
    }

    private static boolean advancing(TuskEntity stand) {
        return stand.getNailPhase() == 4 || stand.getNailPhase() == 5;
    }

    private static final class AdvanceAction extends EntityActionInstance {
        private AdvanceAction(EntityActionType ability) {
            super(ability);
        }

        @Override
        public void actionPerformStart() {
            if (!level().isClientSide() && ability instanceof TuskAdvanceAbility advance) {
                StandPower power = StandPower.get(getPowerUser());
                if (power != null && advance.checkConditions(power).isPositive()
                        && power.getSummonedStandEntity() instanceof TuskEntity stand) {
                    if (advancing(stand)) {
                        stand.cancelNailAssault();
                    } else {
                        stand.beginAdvance();
                    }
                }
            }
        }
    }
}
