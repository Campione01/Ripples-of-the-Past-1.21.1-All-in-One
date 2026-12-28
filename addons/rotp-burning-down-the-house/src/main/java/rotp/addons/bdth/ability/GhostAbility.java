package rotp.addons.bdth.ability;

import javax.annotation.Nullable;

import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import rotp.core.api.stand.StandUserSize;
import rotp.core.powersystem.Power;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.ability.AbilityId;
import rotp.core.powersystem.ability.AbilityType;
import rotp.core.powersystem.ability.condition.ConditionCheck;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.subsystems.target.ActionTarget;
import rotp.core.subsystems.target.ActionTargetRange;

/**
 * A Burning Down the House action: a 1.16 StandAction of a Stand with no body, so its user is its performer and the
 * target is the user's own aim (on the server, the aim its press carried).
 */
abstract class GhostAbility extends Ability {
    GhostAbility(AbilityType<?> type, AbilityId id, int cooldown) {
        super(type, id);
        if (cooldown > 0) {
            // 1.16 Action.Builder.cooldown(n): cooldown(0, n), gone in Resolve and in Creative
            cooldown(cooldown);
        }
    }

    @Override
    public final ConditionCheck checkSpecificConditions(Power<?> context) {
        LivingEntity user = context != null ? context.getUser() : null;
        if (user == null) {
            return ConditionCheck.NEGATIVE;
        }
        ConditionCheck stun = checkPerformerStun(context);
        if (!stun.isPositive()) {
            return stun;
        }
        ConditionCheck target = checkTarget(user, aim(user));
        return target.isPositive() ? checkGhostConditions(user, aim(user)) : target;
    }

    /** 1.16 checkRangeAndTarget and checkTarget, which ran before the action's own conditions. */
    protected ConditionCheck checkTarget(LivingEntity user, ActionTarget target) {
        return ConditionCheck.POSITIVE;
    }

    protected ConditionCheck checkGhostConditions(LivingEntity user, ActionTarget target) {
        return ConditionCheck.POSITIVE;
    }

    static ActionTarget aim(LivingEntity user) {
        return LivingComponentAction.getAimTarget(user);
    }

    /** 1.16 TargetRequirement.ENTITY: no entity aimed at fails without a message, one beyond 8 blocks is too far. */
    static ConditionCheck checkEntityTarget(LivingEntity user, ActionTarget target) {
        if (target.getType() != ActionTarget.TargetType.ENTITY || target.getEntity() == null) {
            return ConditionCheck.NEGATIVE;
        }
        if (ActionTargetRange.isEntityTargetOutOfRange(user, target,
                ActionTargetRange.DEFAULT_ENTITY_RANGE_SQ * Mth.square(StandUserSize.stand(user).reachScale()))) {
            return ConditionCheck.createNegative("target_too_far");
        }
        return ConditionCheck.POSITIVE;
    }

    /** 1.16 TargetRequirement.BLOCK: a block within 10 blocks of the user. */
    static ConditionCheck checkBlockTarget(LivingEntity user, ActionTarget target) {
        if (target.getType() != ActionTarget.TargetType.BLOCK || target.getFace() == null) {
            return ConditionCheck.NEGATIVE;
        }
        if (!ActionTargetRange.isBlockWithinRange(user, user.level(), target.getBlockPos(),
                ActionTargetRange.DEFAULT_BLOCK_RANGE_SQ * Mth.square(StandUserSize.stand(user).reachScale()))) {
            return ConditionCheck.createNegative("target_too_far");
        }
        return ConditionCheck.POSITIVE;
    }

    /** The server's own recheck before it changes anything: the aim the press carried, against the same rules. */
    @Nullable
    final ActionTarget serverTarget(Level level, LivingEntity user) {
        if (level.isClientSide()) {
            return null;
        }
        ActionTarget target = aim(user);
        return checkTarget(user, target).isPositive() && checkGhostConditions(user, target).isPositive() ? target : null;
    }
}
