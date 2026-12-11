package rotp.addons.bdth.ability;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import rotp.addons.bdth.entity.GhostCrackEntity;
import rotp.addons.bdth.ghost.GhostUtil;
import rotp.addons.bdth.room.GhostCracks;
import rotp.core.powersystem.ability.AbilityId;
import rotp.core.powersystem.ability.AbilityType;
import rotp.core.powersystem.ability.condition.ConditionCheck;
import rotp.core.subsystems.target.ActionTarget;

public final class OpenCrackAbility extends GhostAbility {
    public static final int COOLDOWN = 40;

    public OpenCrackAbility(AbilityType<?> type, AbilityId id) {
        super(type, id, COOLDOWN);
    }

    @Override
    protected ConditionCheck checkTarget(LivingEntity user, ActionTarget target) {
        return checkBlockTarget(user, target);
    }

    @Override
    protected ConditionCheck checkGhostConditions(LivingEntity user, ActionTarget target) {
        if (GhostUtil.isInGhostRoom(user)) {
            return ConditionCheck.createNegative("bdth_not_in_room");
        }
        Direction face = target.getFace();
        if (face == null || face.getAxis().isVertical()) {
            return ConditionCheck.createNegative("bdth_wall_only");
        }
        BlockPos wall = GhostCracks.settleToFloor(user.level(), target.getBlockPos(), face);
        if (!GhostCracks.canHoldCrack(user.level(), wall, face)) {
            return ConditionCheck.createNegative("bdth_no_space");
        }
        return ConditionCheck.POSITIVE;
    }

    @Override
    public void onClick(Level level, LivingEntity user, FriendlyByteBuf extraClientInput) {
        ActionTarget target = serverTarget(level, user);
        if (target == null || !(user instanceof ServerPlayer player)) {
            return;
        }
        Direction face = target.getFace();
        BlockPos wall = GhostCracks.settleToFloor(level, target.getBlockPos(), face);
        GhostCrackEntity crack = GhostCracks.open(player, wall, face);
        if (crack == null) {
            return;
        }
        level.playSound(null, crack.getX(), crack.getY() + 1.0, crack.getZ(), SoundEvents.GLASS_BREAK, SoundSource.PLAYERS, 0.7F, 0.5F);
        ((ServerLevel) level).sendParticles(ParticleTypes.SOUL, crack.getX(), crack.getY() + 1.0, crack.getZ(), 12, 0.1, 0.8, 0.1, 0.02);
    }
}
