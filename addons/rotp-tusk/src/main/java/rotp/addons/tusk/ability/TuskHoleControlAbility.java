package rotp.addons.tusk.ability;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import rotp.addons.tusk.TuskAddon;
import rotp.addons.tusk.state.HoleControl;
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

public final class TuskHoleControlAbility extends EntityActionAbility {
    private static final ActionAnimIdentifier ENTER = ActionAnimIdentifier.getOrCreate("tusk_hole_enter", false);
    private final boolean self;

    public TuskHoleControlAbility(AbilityType<?> type, AbilityId id) {
        this(type, id, false);
    }

    public TuskHoleControlAbility(AbilityType<?> type, AbilityId id, boolean self) {
        super(type, id, ability -> new ControlAction(ability, self));
        this.self = self;
        setDefaultPhaseLength(ActionPhase.PERFORM, 1);
        resolveLevelToUnlock(2);
    }

    @Override
    public boolean isAbilityAvailable(Power<?> power) {
        return TuskAddon.act(power.getUser()) == TuskAddon.ACT_3 && super.isAbilityAvailable(power);
    }

    @Override
    public ConditionCheck checkSpecificConditions(Power<?> power) {
        LivingEntity user = power.getUser();
        TuskState state = TuskAddon.state(user);
        if (state == null || state.getAct() != TuskAddon.ACT_3 || !(power instanceof StandPower stand) || !stand.isSummoned()) {
            return ConditionCheck.NEGATIVE;
        }
        HoleControl holes = state.holes();
        return ConditionCheck.noMessage(holes.active() || !state.isCharging() && !state.isChangingAct()
                && !state.isShockwaving() && !user.isUsingItem() && !user.isPassenger()
                && (self ? holes.canSelfEnter() : HoleControl.selected(user) != null));
    }

    @Override
    public ResourceLocation getEntityAnimSet(LivingEntity user) {
        return TuskNailShotAbility.PLAYER_ANIM_SET;
    }

    @Override
    public ActionAnimIdentifier getEntityAnim(EntityActionInstance action) {
        return self ? ENTER : super.getEntityAnim(action);
    }

    private static final class ControlAction extends EntityActionInstance {
        private final boolean self;

        private ControlAction(EntityActionType ability, boolean self) {
            super(ability);
            this.self = self;
        }

        @Override
        public void actionPerformStart() {
            if (getPerformer().level().isClientSide()) {
                return;
            }
            HoleControl holes = TuskAddon.state(getPerformer()).holes();
            if (holes.active()) {
                holes.switchSelected();
            } else if (self) {
                holes.startSelf();
            } else {
                holes.start();
            }
        }
    }
}
