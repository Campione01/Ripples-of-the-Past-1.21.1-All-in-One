package rotp.addons.whitealbum.ability;

import rotp.core.mechanics.resolve.ResolveModeEffect;
import rotp.core.powersystem.Power;
import rotp.core.powersystem.ability.AbilityId;
import rotp.core.powersystem.ability.AbilityType;
import rotp.core.powersystem.ability.condition.ConditionCheck;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.entityaction.type.EntityActionType;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.StandUtil;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.powersystem.standpower.entity.StandEntityAbility;

import rotp.addons.whitealbum.WhiteAlbumAddon;
import rotp.addons.whitealbum.WhiteAlbumSpec;
import rotp.addons.whitealbum.entity.WhiteAlbumControllerEntity;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;

public final class FreezeFloorAbility
        extends StandEntityAbility {
    public FreezeFloorAbility(
            AbilityType<?> abilityType,
            AbilityId abilityId) {
        super(
                abilityType,
                abilityId,
                FreezeFloorAction::new);
        setDefaultPhaseLength(ActionPhase.PERFORM, 1);
        setDefaultPhaseLength(ActionPhase.RECOVERY, 0);
        cooldown(
                WhiteAlbumSpec
                        .FREEZE_FLOOR_COOLDOWN_TICKS);
    }

    @Override
    protected ConditionCheck checkStandEntityConditions(StandPower power, StandEntity stand) {
        ConditionCheck check = super.checkStandEntityConditions(power, stand);
        if (!check.isPositive() || !(stand instanceof WhiteAlbumControllerEntity controller)
                || controller.isFreezeFloorActive()) {
            return check;
        }
        return power.isStaminaInfinite()
                || power.getStamina() >= power.getStaminaCostShare(WhiteAlbumSpec.FREEZE_FLOOR_STAMINA_PER_TICK)
                || ResolveModeEffect.getResolveEffectLvl(power.getUser()) >= 0
                ? check : ConditionCheck.createNegative("not_enough_stamina");
    }

    @Override
    public String getSpriteName(Power<?> context) {
        LivingEntity user =
                context != null ? context.getUser() : null;
        WhiteAlbumControllerEntity controller =
                user != null
                        ? WhiteAlbumAddon.controller(user)
                        : null;
        return controller != null
                && controller.isFreezeFloorActive()
                ? WhiteAlbumAddon.UNFREEZE_NAME
                : WhiteAlbumAddon.FREEZE_FLOOR_NAME;
    }

    private static final class FreezeFloorAction
            extends EntityActionInstance {
        private FreezeFloorAction(EntityActionType ability) {
            super(ability);
            userWalkSpeed = 1.0F;
        }

        @Override
        public void actionPerformStart() {
            if (!(level() instanceof ServerLevel)
                    || !(getPerformer()
                            instanceof WhiteAlbumControllerEntity
                            controller)) {
                return;
            }
            LivingEntity user = getPowerUser();
            if (user == null
                    || WhiteAlbumAddon.controller(user)
                            != controller) {
                return;
            }

            boolean enabled =
                    !controller.isFreezeFloorActive();
            controller.setFreezeFloorActive(enabled);
            StandUtil.playStandEntitySound(
                    controller,
                    enabled
                            ? WhiteAlbumAddon.WA_WALKER
                            : WhiteAlbumAddon.WA_UNFREEZE,
                    1.0F,
                    1.0F);
        }
    }
}
