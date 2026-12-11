package rotp.addons.tusk.client;

import javax.annotation.Nullable;
import net.minecraft.world.entity.LivingEntity;
import rotp.addons.tusk.TuskAddon;
import rotp.addons.tusk.entity.TuskEntity;
import rotp.addons.tusk.state.TuskState;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.standpower.StandPower;

/** Client-side questions 0.8.0 asked of IStandPower and TuskCapability. */
public final class TuskClientState {
    /** 0.8.0 Act1ClientEvents.enabled: a living, visible Tusk user with the Stand out and no item in use. */
    public static boolean enabled(@Nullable LivingEntity user) {
        if (user == null || !user.isAlive() || user.isInvisible() || user.isSpectator() || user.isUsingItem()) {
            return false;
        }
        StandPower power = StandPower.get(user);
        return power != null && power.isSummoned() && power.getPowerType() == TuskAddon.TUSK.get();
    }

    /** 0.8.0 IStandPower isActive with the Tusk type: the Stand is out, whatever the user is doing. */
    public static boolean summoned(@Nullable LivingEntity user) {
        StandPower power = user != null ? StandPower.get(user) : null;
        return power != null && power.isSummoned() && power.getPowerType() == TuskAddon.TUSK.get();
    }

    @Nullable
    public static TuskState state(@Nullable LivingEntity user) {
        return user != null ? TuskAddon.state(user) : null;
    }

    /** 0.8.0 MountedSkillClient.stand: the user's summoned ACT4 Tusk. */
    @Nullable
    public static TuskEntity act4Stand(@Nullable LivingEntity user) {
        StandPower power = user != null ? StandPower.get(user) : null;
        return power != null && power.isSummoned() && power.getSummonedStandEntity() instanceof TuskEntity stand
                && stand.getAct() == TuskAddon.ACT_4 ? stand : null;
    }

    /** 0.8.0 MountedExecutionClient.stand: the user's ACT4 Tusk while it executes. */
    @Nullable
    public static TuskEntity executingStand(@Nullable LivingEntity user) {
        TuskEntity stand = act4Stand(user);
        return stand != null && stand.isExecuting() ? stand : null;
    }

    /** Whether the user's own current entity action belongs to the named Tusk ability. */
    public static boolean performing(@Nullable LivingEntity user, String abilityName) {
        StandPower power = user != null ? StandPower.get(user) : null;
        if (power == null || power.getPowerType() != TuskAddon.TUSK.get()) {
            return false;
        }
        EntityActionInstance action = LivingComponentAction.getCurEntityAction(user);
        return action != null && action.isOfAbility(power.getAbility(abilityName));
    }

    private TuskClientState() {}
}
