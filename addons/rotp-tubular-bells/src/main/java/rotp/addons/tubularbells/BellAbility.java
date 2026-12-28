package rotp.addons.tubularbells;

import static rotp.addons.tubularbells.TubularBellsAddon.*;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import rotp.core.powersystem.Power;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.ability.AbilityId;
import rotp.core.powersystem.ability.AbilityType;
import rotp.core.powersystem.ability.condition.ConditionCheck;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.ability.input.ActionInputBuffer.BufferingState;
import rotp.core.powersystem.entityaction.HeldInput;
import rotp.core.powersystem.standpower.StandPower;

final class BellAbility extends Ability {
    private final int stamina;
    private final ResourceLocation move;

    BellAbility(AbilityType<?> type, AbilityId id, int stamina, int delay) {
        super(type, id);
        this.stamina = stamina;
        move = type.registryKey;
        cooldown(delay, 0);
        useAbilityTypeResourceNamespace();
    }

    @Override
    public String getSpriteName(Power<?> context) {
        if (TRAP.equals(move) && context != null && context.getUser() instanceof Player player
                && player.level().isClientSide() && spikePreview(player)) {
            return "balloon_spike";
        }
        return super.getSpriteName(context);
    }

    // Select artwork only. The server still selects and consumes the actual stock at the ability boundary.
    private static boolean spikePreview(Player player) {
        if (player.pick(Metal.reach(player), 1, false) instanceof BlockHitResult hit
                && hit.getType() == HitResult.Type.BLOCK) {
            var state = player.level().getBlockState(hit.getBlockPos());
            if (state.is(Blocks.IRON_BARS) || state.is(Blocks.CHAIN)) return true;
            if (state.is(Blocks.IRON_DOOR) || state.is(Blocks.IRON_TRAPDOOR)
                    || state.is(Blocks.HEAVY_WEIGHTED_PRESSURE_PLATE)) return false;
        }
        var carried = Metal.select(player, BalloonForm.PLATE);
        return carried != null && carried.form() == BalloonForm.SPIKE;
    }

    @Override
    public float getStaminaCost(Power<?> power) {
        return stamina;
    }

    @Override
    public boolean isGuard() {
        return GUARD.equals(move);
    }

    @Override
    public boolean shouldSetCooldownOnKeyPress(InputMethod method) {
        return false;
    }

    @Override
    public ConditionCheck checkSpecificConditions(Power<?> power) {
        return power instanceof StandPower stand && stand.isSummoned() ? checkPerformerStun(power) : ConditionCheck.NEGATIVE;
    }

    @Override
    public HeldInput onKeyPress(Level level, LivingEntity user, FriendlyByteBuf input,
            InputMethod method, float threshold, BufferingState result) {
        result.isActionSuccess = true;
        if (level.isClientSide()) return method == InputMethod.HOLD ? ignored -> {} : null;
        if (move.equals(TRAP)) {
            HeldInput hold = BellActions.beginTrap(user);
            result.isActionSuccess = hold != null;
            return hold;
        }
        if (move.equals(GUARD)) {
            result.isActionSuccess = BellActions.inflate(user, BalloonForm.CUSHION, user.position());
            return result.isActionSuccess ? BellActions::stopGuard : null;
        }
        if (move.equals(SCENT)) {
            result.isActionSuccess = BellActions.tag(user, Scent.aim(user));
        } else if (move.equals(REVERT)) {
            result.isActionSuccess = BellActions.revert(user);
        } else {
            BalloonForm form = move.equals(DOG) ? BalloonForm.DOG : BalloonForm.SWAN;
            result.isActionSuccess = BellActions.inflate(user, form, Vec3.ZERO);
        }
        return null;
    }
}
