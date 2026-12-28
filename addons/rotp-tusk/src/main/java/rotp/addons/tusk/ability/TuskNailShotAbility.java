package rotp.addons.tusk.ability;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import rotp.addons.tusk.TuskAddon;
import rotp.addons.tusk.TuskConfig;
import rotp.addons.tusk.entity.TuskEntity;
import rotp.addons.tusk.state.TuskState;
import rotp.addons.tusk.time.TuskTimeStop;
import rotp.core.impl.stands._entitybase.StandAbilityStamina;
import rotp.core.powersystem.Power;
import rotp.core.powersystem.ability.AbilityId;
import rotp.core.powersystem.ability.AbilityType;
import rotp.core.powersystem.ability.EntityActionAbility;
import rotp.core.powersystem.ability.condition.ConditionCheck;
import rotp.core.powersystem.entityaction.ActionAnimIdentifier;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.entityaction.type.EntityActionType;
import rotp.core.powersystem.standpower.StandPower;

public final class TuskNailShotAbility extends EntityActionAbility {
    static final ResourceLocation PLAYER_ANIM_SET =
            ResourceLocation.fromNamespaceAndPath("jojo_ripples", "addons/rotp_t/tusk_player");
    private static final ActionAnimIdentifier SHOT_LEFT = ActionAnimIdentifier.getOrCreate("tusk_nail_shot_left", false);
    private static final ActionAnimIdentifier SHOT_RIGHT = ActionAnimIdentifier.getOrCreate("tusk_nail_shot_right", false);

    private final boolean quick;

    public TuskNailShotAbility(AbilityType<?> type, AbilityId id) {
        this(type, id, false);
    }

    public TuskNailShotAbility(AbilityType<?> type, AbilityId id, boolean quick) {
        super(type, id, quick ? QuickShot::new : NailShotAction::new);
        this.quick = quick;
        if (!quick) {
            setButtonHoldPhase(ActionPhase.PERFORM);
        }
        setDefaultPhaseLength(ActionPhase.RECOVERY, 4);
    }

    @Override
    public boolean canUserSeeInStoppedTime(LivingEntity user, Power<?> context) {
        return TuskAddon.isTuskUser(user);
    }

    @Override
    public boolean canBeUsedInStoppedTime(Power<?> context) {
        return context instanceof StandPower power && TuskTimeStop.powered(power.getUser())
                && power.getSummonedStandEntity() instanceof TuskEntity stand
                && !stand.isManuallyControlled() && !stand.isNailAssaultBusy();
    }

    @Override
    public ConditionCheck checkSpecificConditions(Power<?> power) {
        LivingEntity user = power.getUser();
        TuskState state = TuskAddon.state(user);
        boolean ready = state != null && power instanceof StandPower stand && stand.isSummoned()
                && !TuskTimeStop.blocked(user) && !state.isChangingAct() && !state.isShockwaving()
                && !user.isUsingItem() && (quick ? state.canFireAct2() : state.canCharge());
        return ready ? StandAbilityStamina.check(power, getStaminaCost(power)) : ConditionCheck.NEGATIVE;
    }

    @Override
    public float getStaminaCost(Power<?> power) {
        return TuskConfig.nailStamina(TuskAddon.act(power.getUser()));
    }

    // ACT1's toenails only leave with a charged burst.
    @Override
    public Component getName(Power<?> power) {
        TuskState state = power != null ? TuskAddon.state(power.getUser()) : null;
        if (state == null) {
            return Component.translatable(getTranslationKey(), 0, Act1Nails.MAX_NAILS);
        }
        return Component.translatable(getTranslationKey(), quick ? state.getFingernailCount() : state.getNailCount(),
                state.getAct() == TuskAddon.ACT_1 && !quick ? Act1Nails.MAX_NAILS : state.holes().nailCapacity());
    }

    @Override
    public ResourceLocation getEntityAnimSet(LivingEntity user) {
        return PLAYER_ANIM_SET;
    }

    @Override
    public ActionAnimIdentifier getEntityAnim(EntityActionInstance action) {
        TuskState state = TuskAddon.state(action.getPerformer());
        return state != null && state.getFiringArm() == HumanoidArm.LEFT ? SHOT_LEFT : SHOT_RIGHT;
    }

    private static final class QuickShot extends EntityActionInstance {
        private QuickShot(EntityActionType ability) {
            super(ability);
        }

        @Override
        public void actionPerformStart() {
            if (!getPerformer().level().isClientSide()) {
                TuskAddon.state(getPerformer()).fireQuickNail();
            }
        }
    }

    private static final class NailShotAction extends EntityActionInstance {
        private boolean charging;

        private NailShotAction(EntityActionType ability) {
            super(ability);
        }

        @Override
        public void actionPerformStart() {
            if (!getPerformer().level().isClientSide()) {
                TuskAddon.state(getPerformer()).beginCharge();
                charging = true;
            }
        }

        @Override
        public void actionTick() {
            if (charging && getPhase() == ActionPhase.PERFORM) {
                TuskAddon.state(getPerformer()).chargeTick((int) getPhaseTick());
            }
        }

        @Override
        public void onButtonStopHold() {
            if (charging) {
                charging = false;
                TuskAddon.state(getPerformer()).endCharge(true, (int) getPhaseTick());
            }
            startRecovery();
        }

        @Override
        public void onActionCleared(EntityActionInstance newAction) {
            if (charging) {
                charging = false;
                TuskAddon.state(getPerformer()).endCharge(false, (int) getPhaseTick());
            }
        }
    }
}
