package rotp.addons.catchtherainbow.ability;

import net.minecraft.world.entity.LivingEntity;
import rotp.addons.catchtherainbow.CatchTheRainbowAddon;
import rotp.addons.catchtherainbow.effect.RainPrisonEffect;
import rotp.addons.catchtherainbow.effect.RainShieldEffect;
import rotp.addons.catchtherainbow.util.RainExposure;
import rotp.core.mechanics.resolve.ResolveModeEffect;
import rotp.core.powersystem.Power;
import rotp.core.powersystem.ability.AbilityId;
import rotp.core.powersystem.ability.AbilityType;
import rotp.core.powersystem.ability.AbilityUsageGroup;
import rotp.core.powersystem.ability.condition.ConditionCheck;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.entityaction.type.EntityActionType;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntityAbility;

/** The two holds fire at full charge. Releasing the prison is a separate click even during its cooldown. */
public final class RainControlAbility extends StandEntityAbility {
    private enum Move { SHIELD, PRISON, RELEASE }

    private final Move move;

    private RainControlAbility(AbilityType<?> type, AbilityId id, Move move, int hold, int recovery) {
        super(type, id, RainAction::new);
        this.move = move;
        if (move != Move.RELEASE) {
            usageGroup = AbilityUsageGroup.COMBAT;
        }
        setDefaultPhaseLength(ActionPhase.BUTTON_CHARGE, hold);
        setDefaultPhaseLength(ActionPhase.PERFORM, 1);
        setDefaultPhaseLength(ActionPhase.RECOVERY, recovery);
        if (move == Move.PRISON) {
            cooldown(60);
        }
    }

    public static RainControlAbility shield(AbilityType<?> type, AbilityId id) {
        return new RainControlAbility(type, id, Move.SHIELD, 20, 8);
    }

    public static RainControlAbility prison(AbilityType<?> type, AbilityId id) {
        return new RainControlAbility(type, id, Move.PRISON, 12, 10);
    }

    public static RainControlAbility release(AbilityType<?> type, AbilityId id) {
        return new RainControlAbility(type, id, Move.RELEASE, 0, 8);
    }

    @Override
    public boolean performsInUsersStandPowerSlot() {
        return true;
    }

    @Override
    public boolean shouldSetCooldownOnKeyPress(InputMethod input) {
        return false;
    }

    @Override
    public boolean isAbilityAvailable(Power<?> context) {
        return super.isAbilityAvailable(context) && (move != Move.RELEASE
                || context instanceof StandPower power && power.userStandEffects
                        .getEffectsOfType(CatchTheRainbowAddon.PRISON.get()).anyMatch(effect -> !effect.isStopped()));
    }

    @Override
    public ConditionCheck checkSpecificConditions(Power<?> context) {
        ConditionCheck base = super.checkSpecificConditions(context);
        if (!base.isPositive() || move == Move.RELEASE) {
            return base;
        }
        LivingEntity user = context.getUser();
        if (!CatchTheRainbowAddon.isCreative(user) && !RainExposure.isExposedToRain(user)) {
            return ConditionCheck.createNegative("needs_rain");
        }
        if (!(context instanceof StandPower power)) return ConditionCheck.NEGATIVE;
        if (move == Move.SHIELD) {
            return power.userStandEffects.getEffectOfType(CatchTheRainbowAddon.SHIELD.get()).isPresent()
                    ? base : checkFirstPayment(power, 0.0F, RainShieldEffect.firstUpkeep(power));
        }
        return checkFirstPayment(power, RainPrisonEffect.CAST_COST, RainPrisonEffect.firstUpkeep(power));
    }

    // Ticking upkeep posts next tick, so the same balance must meet both the floor and the first debit.
    static ConditionCheck checkFirstPayment(StandPower power, float activation, float upkeep) {
        return power.isStaminaInfinite() || power.getStamina() - power.getStaminaCostShare(activation) >= upkeep
                || ResolveModeEffect.getResolveEffectLvl(power.getUser()) >= 0
                ? ConditionCheck.POSITIVE : ConditionCheck.createNegative("not_enough_stamina");
    }

    @Override
    protected ConditionCheck checkHeldSpecificConditions(EntityActionInstance action, Power<?> context) {
        return checkSpecificConditions(context);
    }

    private static final class RainAction extends EntityActionInstance {
        RainAction(EntityActionType ability) {
            super(ability);
        }

        @Override
        public boolean isHeldBackBySummonLock() {
            return false;
        }

        @Override
        public void onButtonStopHold() {
            if (getPhase() == ActionPhase.BUTTON_CHARGE) {
                forceStop();
                syncPhaseChanges();
            }
        }

        @Override
        public void actionPerformStart() {
            if (level().isClientSide()) return;
            RainControlAbility control = (RainControlAbility) ability;
            StandPower power = StandPower.get(getPowerUser());
            if (power == null || !power.isSummoned() || !control.checkSpecificConditions(power).isPositive()) return;
            switch (control.move) {
                case SHIELD -> RainShieldEffect.toggle(power);
                case PRISON -> {
                    RainPrisonEffect.cast(power);
                    control.setCooldownOnUse(power);
                }
                case RELEASE -> RainPrisonEffect.releaseAll(power);
            }
        }
    }
}
