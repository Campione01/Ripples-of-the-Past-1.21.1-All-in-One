package rotp.addons.tusk.ability;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import rotp.addons.tusk.TuskAddon;
import rotp.addons.tusk.state.TuskState;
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

public final class TuskNailScratchAbility extends EntityActionAbility {
    private static final ActionAnimIdentifier LEAP = ActionAnimIdentifier.getOrCreate("tusk_nail_leap", false);
    private final boolean leap;

    public TuskNailScratchAbility(AbilityType<?> type, AbilityId id) {
        this(type, id, false);
    }

    public TuskNailScratchAbility(AbilityType<?> type, AbilityId id, boolean leap) {
        super(type, id, ability -> new ScratchAction(ability, leap));
        this.leap = leap;
        setDefaultPhaseLength(ActionPhase.PERFORM, 1);
        cooldown(leap ? 200 : 140);
    }

    @Override
    public boolean isAbilityAvailable(Power<?> power) {
        return TuskAddon.act(power.getUser()) < TuskAddon.ACT_4 && super.isAbilityAvailable(power);
    }

    @Override
    public ConditionCheck checkSpecificConditions(Power<?> power) {
        LivingEntity user = power.getUser();
        TuskState state = TuskAddon.state(user);
        return ConditionCheck.noMessage(state != null && state.getAct() < TuskAddon.ACT_4
                && power instanceof StandPower stand && stand.isSummoned()
                && !user.isUsingItem() && user.onGround() && (!leap || !user.isPassenger())
                && !state.isNailLeaping() && !state.holes().active() && !state.isChangingAct()
                && !state.isCharging() && !state.isShockwaving());
    }

    @Override
    public ResourceLocation getEntityAnimSet(LivingEntity user) {
        return TuskNailShotAbility.PLAYER_ANIM_SET;
    }

    @Override
    public ActionAnimIdentifier getEntityAnim(EntityActionInstance action) {
        return leap ? LEAP : super.getEntityAnim(action);
    }

    private static final class ScratchAction extends EntityActionInstance {
        private final boolean leap;

        private ScratchAction(EntityActionType ability, boolean leap) {
            super(ability);
            this.leap = leap;
        }

        @Override
        public void actionPerformStart() {
            if (!getPerformer().level().isClientSide()) {
                TuskState state = TuskAddon.state(getPerformer());
                if (leap) {
                    state.startNailLeap();
                } else {
                    state.startShockwave();
                }
            }
        }
    }
}
