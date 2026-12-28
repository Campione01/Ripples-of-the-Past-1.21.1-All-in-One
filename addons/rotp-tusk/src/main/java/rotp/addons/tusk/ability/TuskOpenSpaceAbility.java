package rotp.addons.tusk.ability;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import rotp.addons.tusk.TuskAddon;
import rotp.addons.tusk.state.TuskOpenSpaceLeaseData;
import rotp.core.api.stand.StandUserSize;
import rotp.core.impl.stands._entitybase.StandAbilityStamina;
import rotp.core.impl.stands._entitybase.StandEntityPunchAbility;
import rotp.core.powersystem.Power;
import rotp.core.powersystem.ability.AbilityId;
import rotp.core.powersystem.ability.AbilityType;
import rotp.core.powersystem.ability.condition.ConditionCheck;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.entityaction.type.EntityActionType;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.StandUtil;
import rotp.core.powersystem.standpower.entity.NoPoseStandEntityAbility;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.subsystems.target.ActionTarget;
import rotp.core.subsystems.target.AimingEntity;
import rotp.core.subsystems.target.StandPrecisionRay;

/**
 * 1.16 TuskOpenSpace: ACT4 opens a passage up to 12 blocks deep into the block it aims at, for 200 ticks
 * ({@link TuskOpenSpaceLeaseData}).
 */
public final class TuskOpenSpaceAbility extends NoPoseStandEntityAbility {
    public static final String NAME = "tusk_open_space";
    public static final float STAMINA_COST = 225.0F;
    public static final double TARGET_RANGE = 6.0D;
    public static final int MAX_BLOCKS = 12;

    public TuskOpenSpaceAbility(AbilityType<?> abilityType, AbilityId abilityId) {
        super(abilityType, abilityId, OpenSpaceAction::new);
        resolveLevelToUnlock(3);
        setDefaultPhaseLength(ActionPhase.WINDUP, 0);
        setDefaultPhaseLength(ActionPhase.PERFORM, 1);
        setDefaultPhaseLength(ActionPhase.RECOVERY, 4);
        standAutoSummonMode(AutoSummonMode.FULL);
    }

    @Override
    public boolean isAbilityAvailable(Power<?> power) {
        return TuskAddon.isAct4User(power.getUser()) && super.isAbilityAvailable(power);
    }

    // 1.16 getTargetRequirement BLOCK: PowerBaseImpl.checkTarget refused the press without a message, before any cost,
    // unless the target was a block.
    @Override
    public ConditionCheck checkSpecificConditions(Power<?> context) {
        ConditionCheck check = super.checkSpecificConditions(context);
        if (!check.isPositive()) {
            return check;
        }
        LivingEntity user = context.getUser();
        if (user == null) {
            return ConditionCheck.NEGATIVE;
        }
        ActionTarget target = pressTarget(user, StandUtil.getSummonedStand(context));
        return target.getType() == ActionTarget.TargetType.BLOCK && target.getBlockPos() != null
                && !user.level().getBlockState(target.getBlockPos()).isAir()
                ? ConditionCheck.POSITIVE : ConditionCheck.NEGATIVE;
    }

    @Override
    protected boolean keepsTaskTargetType(StandEntity standEntity, ActionTarget target) {
        return target.getType() == ActionTarget.TargetType.BLOCK;
    }

    @Override
    public boolean takesPressedTarget(StandEntity standEntity, ActionTarget target) {
        return target.getType() == ActionTarget.TargetType.BLOCK;
    }

    // 1.16 overrideVanillaMouseTarget ran only for actions that take an entity: a pressed torch or grass stays the target.
    @Override
    public boolean pressedBlockGivesWayToEntity() {
        return false;
    }

    // 1.16 EntityStandType.clientHitResult: the pick of whoever aims (the Stand under manual control), else the Stand's
    // precision ray at the user's reach.
    private static ActionTarget pressTarget(LivingEntity user, StandEntity stand) {
        Level level = user.level();
        LivingEntity aiming = stand != null && stand.isManuallyControlled() ? stand : user;
        ActionTarget target = LivingComponentAction.getAimTarget(aiming);
        if (target.isEmpty(level) && aiming == user && stand != null) {
            target = StandPrecisionRay.trace(user, stand);
        }
        return target;
    }

    public static final class OpenSpaceAction extends EntityActionInstance {
        public OpenSpaceAction(EntityActionType ability) {
            super(ability);
        }

        @Override
        public void onActionSet(EntityActionInstance previousAction) {
            if (getPerformer() instanceof StandEntity stand) {
                ActionTarget target = captureActionTargetFromAim(stand);
                keepStandAimedAtTarget(target);
                aimAs = AimingEntity.STAND;
            }
        }

        @Override
        public void actionPerformStart() {
            if (!(level() instanceof ServerLevel level) || !(getPerformer() instanceof StandEntity stand)) {
                return;
            }
            LivingEntity user = getPowerUser();
            if (user == null || !user.isAlive()) {
                return;
            }
            ActionTarget target = aimWithThisOrUser(stand, user, getActionTargetSnapshot(level));
            setActionTargetSnapshot(target);
            if (target.getType() != ActionTarget.TargetType.BLOCK || target.getBlockPos() == null
                    || target.getFace() == null) {
                return;
            }
            TuskOpenSpaceLeaseData leases = TuskOpenSpaceLeaseData.get(level);
            List<BlockPos> positions = collectPositions(level, leases, user, target.getBlockPos(),
                    target.getFace().getOpposite());
            if (positions.isEmpty()) {
                return;
            }
            // 1.16 StandEntityTask paid the cost and ignored the result: a short bar just drops to 0.
            StandAbilityStamina.consume(ability, StandPower.get(user), STAMINA_COST, false);
            leases.open(level, user, positions);
        }

        // 1.16 StandEntity.aimWithThisOrUser(6, task target, false): the task's target while the Stand reaches it, else
        // the precision ray from the user's eyes, else from the Stand's.
        private static ActionTarget aimWithThisOrUser(StandEntity stand, LivingEntity user, ActionTarget current) {
            ActionTarget target = StandEntityPunchAbility.validatePunchTarget(stand, current);
            if (!target.isEmpty(stand.level())) {
                return target;
            }
            if (!stand.isManuallyControlled()) {
                target = StandPrecisionRay.trace(user, stand, targetRange(user), 0.0D, false, true);
                if (!target.isEmpty(stand.level())) {
                    return target;
                }
            }
            return StandPrecisionRay.trace(stand, stand, targetRange(user), 0.0D, false, true);
        }

        private static double targetRange(LivingEntity user) {
            return TARGET_RANGE * StandUserSize.stand(user).reachScale();
        }

        private static List<BlockPos> collectPositions(ServerLevel level, TuskOpenSpaceLeaseData leases,
                LivingEntity owner, BlockPos start, Direction direction) {
            int depth = Math.round(MAX_BLOCKS * StandUserSize.stand(owner).rangeScale());
            List<BlockPos> positions = new ArrayList<>(depth);
            for (int index = 0; index < depth; index++) {
                BlockPos position = start.relative(direction, index);
                if (!leases.canOpen(level, owner, position)) {
                    break;
                }
                positions.add(position);
                BlockPos next = position.relative(direction);
                BlockState nextState = level.getBlockState(next);
                if (nextState.is(Blocks.BEDROCK) || !nextState.isSolidRender(level, next)) {
                    break;
                }
            }
            return positions;
        }
    }
}
