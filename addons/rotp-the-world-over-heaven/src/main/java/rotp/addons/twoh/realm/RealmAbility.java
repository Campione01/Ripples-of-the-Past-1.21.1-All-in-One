package rotp.addons.twoh.realm;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import rotp.core.powersystem.ability.AbilityId;
import rotp.core.powersystem.ability.AbilityType;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.ability.input.ActionInputBuffer.BufferingState;
import rotp.core.powersystem.entityaction.ActionAnimIdentifier;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.entityaction.HeldInput;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.entityaction.netcode.SyncType;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.powersystem.standpower.entity.StandEntityAbility;

public final class RealmAbility extends StandEntityAbility {
    /** The owner's time-stop pose for calling the realm down (ADDENDUM-56 2), for the realm and its reality copy alike. */
    static final ActionAnimIdentifier CAST_ANIM = ActionAnimIdentifier.getOrCreate("realm_cast", false);
    private final boolean copyReality;

    public RealmAbility(AbilityType<?> type, AbilityId id) {
        this(type, id, false);
    }

    public RealmAbility(AbilityType<?> type, AbilityId id, boolean copyReality) {
        super(type, id, EntityActionInstance::new);
        this.copyReality = copyReality;
        standAutoSummonMode(AutoSummonMode.DISABLED);
        setDefaultPhaseLength(ActionPhase.PERFORM, RealmService.CAST_TICKS + 1);
    }

    @Override
    public HeldInput onKeyPress(Level level, LivingEntity user, FriendlyByteBuf input, InputMethod method,
            float clickHoldResolveTime, BufferingState buffering) {
        if (user instanceof ServerPlayer player) {
            RealmService.toggle(player, this, copyReality);
        }
        return null;
    }

    @Override
    public ActionAnimIdentifier getEntityAnim(EntityActionInstance action) {
        return CAST_ANIM;
    }

    EntityActionInstance beginPose(ServerPlayer player, StandEntity stand) {
        EntityActionInstance action = initActionOnAbilityUse(stand.level(), player, stand, null);
        LivingComponentAction.getComponent(stand).setAction(action, player, SyncType.TRACKING_AND_SELF);
        return action;
    }
}
