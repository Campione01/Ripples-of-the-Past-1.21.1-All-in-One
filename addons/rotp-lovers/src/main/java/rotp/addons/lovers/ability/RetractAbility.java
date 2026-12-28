package rotp.addons.lovers.ability;

import rotp.core.powersystem.ability.AbilityId;
import rotp.core.powersystem.ability.AbilityType;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.entityaction.type.EntityActionType;
import rotp.core.powersystem.standpower.StandInstance.StandPart;
import rotp.core.powersystem.standpower.entity.NoPoseStandEntityAbility;

import rotp.addons.lovers.LoversAddon;
import rotp.addons.lovers.state.LoversLinkService;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;

public final class RetractAbility
        extends NoPoseStandEntityAbility {
    public static final int COOLDOWN_TICKS = 6;

    public RetractAbility(
            AbilityType<?> abilityType, AbilityId abilityId) {
        super(abilityType, abilityId, RetractAction::new);
        setDefaultPhaseLength(ActionPhase.PERFORM, 1);
        partsRequired(StandPart.MAIN_BODY);
        cooldown(COOLDOWN_TICKS);
    }

    @Override
    public boolean cl_runsWithStandRecalled(LivingEntity user) {
        return user.hasData(LoversAddon.LINK_STATE)
                && LoversAddon.linkState(user).isActive();
    }

    public static final class RetractAction
            extends EntityActionInstance {
        public RetractAction(EntityActionType ability) {
            super(ability);
        }

        @Override
        public void actionPerformStart() {
            if (!level().isClientSide()
                    && getPowerUser()
                            instanceof ServerPlayer owner) {
                if (!LoversLinkService.clearOwner(owner)) {
                    owner.displayClientMessage(
                            Component.translatable(
                                    "rotp_lovers.message.no_link"),
                            true);
                }
            }
        }
    }
}
