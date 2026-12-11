package rotp.addons.bdth.ability;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import rotp.addons.bdth.data.GhostPocket;
import rotp.addons.bdth.data.GhostUserData;
import rotp.addons.bdth.entity.GhostObjectEntity;
import rotp.core.powersystem.ability.AbilityId;
import rotp.core.powersystem.ability.AbilityType;
import rotp.core.powersystem.ability.condition.ConditionCheck;
import rotp.core.subsystems.target.ActionTarget;

/** Takes the aimed ghost object into the pocket. */
public final class GrabAbility extends GhostAbility {
    public static final int COOLDOWN = 5;

    public GrabAbility(AbilityType<?> type, AbilityId id) {
        super(type, id, COOLDOWN);
    }

    @Override
    protected ConditionCheck checkTarget(LivingEntity user, ActionTarget target) {
        ConditionCheck check = checkEntityTarget(user, target);
        if (!check.isPositive()) {
            return check;
        }
        return target.getEntity() instanceof GhostObjectEntity ? ConditionCheck.POSITIVE
                : ConditionCheck.createNegative("bdth_ghost_only");
    }

    @Override
    protected ConditionCheck checkGhostConditions(LivingEntity user, ActionTarget target) {
        if (!(user instanceof Player player)
                || GhostUserData.get(player).getPocketStacks(user.level().isClientSide()) >= GhostPocket.SIZE) {
            return ConditionCheck.createNegative("bdth_pocket_full");
        }
        return ConditionCheck.POSITIVE;
    }

    @Override
    public void onClick(Level level, LivingEntity user, FriendlyByteBuf extraClientInput) {
        ActionTarget target = serverTarget(level, user);
        if (target == null || !(user instanceof Player player) || !(target.getEntity() instanceof GhostObjectEntity ghost)
                || !ghost.isAlive()) {
            return;
        }
        // the object leaves the world only after the pocket really took its stack
        if (GhostUserData.get(player).getPocket().addItem(ghost.getStack().copy()).isEmpty()) {
            level.playSound(null, ghost.getX(), ghost.getY(), ghost.getZ(), SoundEvents.ENDERMAN_TELEPORT, SoundSource.PLAYERS, 0.3F, 2.0F);
            ghost.discard();
        }
    }
}
