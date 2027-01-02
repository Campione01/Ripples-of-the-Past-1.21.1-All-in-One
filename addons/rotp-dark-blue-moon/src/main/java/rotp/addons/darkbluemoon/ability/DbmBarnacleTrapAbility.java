package rotp.addons.darkbluemoon.ability;

import javax.annotation.Nullable;

import rotp.addons.darkbluemoon.entity.DarkBlueMoonEntity;
import rotp.addons.darkbluemoon.util.BarnacleItemHelper;
import rotp.addons.darkbluemoon.util.DbmWater;
import rotp.core.powersystem.ability.AbilityId;
import rotp.core.powersystem.ability.AbilityType;
import rotp.core.powersystem.ability.condition.ConditionCheck;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.LivingEntity;

/**
 * 1.16 DarkBlueMoonBarnacleTrapAction ("whirlpool" pose, 10 ticks, 150 stamina, cooldown 40, pressed at a block): with a
 * trap already set it clears it; otherwise, on land for 15-20 held barnacles, it lays the trap on the block if the user
 * or the block is in water or water lies within 5 blocks of it. 1.16 took the barnacles without water too.
 */
public class DbmBarnacleTrapAbility extends DbmStandAction {
    private static final int TRAP_WATER_RADIUS_BLOCKS = 5;

    public DbmBarnacleTrapAbility(AbilityType<?> abilityType, AbilityId abilityId) {
        super(abilityType, abilityId, "whirlpool", 10, 150.0F, 40, TargetRequirement.BLOCK);
    }

    @Override
    public boolean shouldSetCooldownOnKeyPress(InputMethod inputMethod) {
        return false;
    }

    @Override
    protected ConditionCheck checkDbmConditions(LivingEntity user, @Nullable StandPower power) {
        StandEntity stand = power != null ? power.getSummonedStandEntity() : null;
        if (stand instanceof DarkBlueMoonEntity dbm && dbm.hasBarnacleTrap()) {
            return ConditionCheck.POSITIVE;
        }
        return checkPlacement(user, getAimedTarget(stand != null ? stand : user, user).getBlockPos());
    }

    private static ConditionCheck checkPlacement(LivingEntity user, @Nullable BlockPos aimed) {
        ConditionCheck barnacles = BarnacleItemHelper.checkBarnacleSkill(user);
        if (!barnacles.isPositive()) {
            return barnacles;
        }
        return aimed != null && hasWaterForTrap(user, aimed)
                ? ConditionCheck.POSITIVE : BarnacleItemHelper.refusal("message.darkbluemoon.no_water_nearby");
    }

    private static boolean hasWaterForTrap(LivingEntity user, BlockPos trap) {
        return DbmWater.isInWater(user) || DbmWater.isWater(user.level().getBlockState(trap))
                || DbmWater.hasWaterNearby(user.level(), trap, TRAP_WATER_RADIUS_BLOCKS);
    }

    @Override
    protected void standPerform(DbmAction action, StandEntity stand, LivingEntity user) {
        if (!(stand instanceof DarkBlueMoonEntity dbm)) {
            action.forceStop();
            return;
        }
        if (dbm.hasBarnacleTrap()) {
            dbm.clearBarnacleTrap();
        }
        else {
            BlockPos pos = action.getPressedTarget().getBlockPos();
            ConditionCheck placement = checkPlacement(user, pos);
            if (!placement.isPositive()) {
                ConditionCheck.sendActionFailedMessage(this, placement, user);
                action.forceStop();
                return;
            }
            int cost = DbmWater.isInWater(user) ? 0 : BarnacleItemHelper.getRandomCost(user);
            if (cost > 0 && BarnacleItemHelper.countBarnacle(user) < cost) {
                ConditionCheck.sendActionFailedMessage(this,
                        BarnacleItemHelper.refusal("message.darkbluemoon.not_enough_barnacles"), user);
                action.forceStop();
                return;
            }
            dbm.setBarnacleTrapPos(pos);
            if (cost > 0) BarnacleItemHelper.consumeBarnacle(user, cost);
        }
        setCooldownOnUse(StandPower.get(user));
    }
}
