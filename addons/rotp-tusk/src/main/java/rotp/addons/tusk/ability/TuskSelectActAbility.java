package rotp.addons.tusk.ability;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.neoforged.neoforge.network.PacketDistributor;
import rotp.addons.tusk.TuskAddon;
import rotp.addons.tusk.network.TuskOpenActScreenPayload;
import rotp.core.powersystem.Power;
import rotp.core.powersystem.ability.AbilityId;
import rotp.core.powersystem.ability.AbilityType;
import rotp.core.powersystem.ability.EntityActionAbility;
import rotp.core.powersystem.ability.condition.ConditionCheck;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.entityaction.type.EntityActionType;

public final class TuskSelectActAbility extends EntityActionAbility {
    public TuskSelectActAbility(AbilityType<?> type, AbilityId id) {
        super(type, id, SelectActAction::new);
        setDefaultPhaseLength(ActionPhase.PERFORM, 1);
        setDefaultPhaseLength(ActionPhase.RECOVERY, 8);
        resolveLevelToUnlock(1);
    }

    @Override
    public ConditionCheck checkSpecificConditions(Power<?> power) {
        if (!(power.getUser() instanceof Player player) || !player.isAlive()
                || !TuskAddon.isTuskUser(player) || TuskAddon.state(player).isChangingAct()) {
            return ConditionCheck.NEGATIVE;
        }
        return super.checkSpecificConditions(power);
    }

    public static final class SelectActAction extends EntityActionInstance {
        public SelectActAction(EntityActionType ability) {
            super(ability);
        }

        @Override
        public void actionPerformStart() {
            if (getPerformer() instanceof ServerPlayer player) {
                PacketDistributor.sendToPlayer(player, TuskOpenActScreenPayload.INSTANCE);
            }
        }
    }
}
