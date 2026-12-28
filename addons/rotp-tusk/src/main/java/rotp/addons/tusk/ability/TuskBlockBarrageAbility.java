package rotp.addons.tusk.ability;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.UUID;

import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import rotp.addons.tusk.TuskAddon;
import rotp.addons.tusk.entity.TuskEntity;
import rotp.addons.tusk.overwrite.TuskOverwriteProvider;
import rotp.core.api.overwrite.OverwriteLifecycle;
import rotp.core.api.overwrite.RestoreOutcome;
import rotp.core.api.stand.StandBlockBreaking;
import rotp.core.impl.stands._entitybase.StandEntityBarrageAbility;
import rotp.core.init.ModSpecialActions;
import rotp.core.powersystem.Power;
import rotp.core.powersystem.ability.AbilityId;
import rotp.core.powersystem.ability.AbilityType;
import rotp.core.powersystem.ability.AbilityUsageGroup;
import rotp.core.powersystem.ability.condition.ConditionCheck;
import rotp.core.powersystem.entityaction.ActionAnimIdentifier;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.entityaction.type.EntityActionType;
import rotp.core.powersystem.standpower.StandUtil;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.util.functions.JojoModUtil;

/** The block branch of the ridden nail. The shot already paid for the attack. */
public final class TuskBlockBarrageAbility extends StandEntityBarrageAbility {
    public static final String NAME = "tusk_block_barrage";
    public static final int WINDUP = 4;
    private static final int STRIKE_INTERVAL = 2;
    private static final int CELLS = 30;
    private static final int PERFORM = CELLS * STRIKE_INTERVAL;
    private static final int RECOVERY = 8;
    private static final ActionAnimIdentifier ANIMATION = ActionAnimIdentifier.getOrCreate("tusk_barrage", true);

    public TuskBlockBarrageAbility(AbilityType<?> type, AbilityId id) {
        super(type, id, BlockAction::new);
        usageGroup = AbilityUsageGroup.SPECIAL;
        standAutoSummonMode(AutoSummonMode.DISABLED);
        setDefaultPhaseLength(ActionPhase.WINDUP, WINDUP);
        setDefaultPhaseLength(ActionPhase.PERFORM, PERFORM);
        setDefaultPhaseLength(ActionPhase.RECOVERY, RECOVERY);
    }

    @Override
    public void initActionFromConfig(EntityActionInstance action, Level level, LivingEntity user, LivingEntity performer) {
        super.initActionFromConfig(action, level, user, performer);
        action.phasesLength.put(ActionPhase.PERFORM, PERFORM);
        action.phasesLength.put(ActionPhase.RECOVERY, RECOVERY);
    }

    @Override
    public boolean addToControlSchemeEditing() {
        return false;
    }

    @Override
    public ConditionCheck checkSpecificConditions(Power<?> power) {
        return ConditionCheck.NEGATIVE;
    }

    @Override
    public boolean isHoldAction() {
        return false;
    }

    @Override
    public boolean isActionHeld(EntityActionInstance action) {
        return false;
    }

    @Override
    public ActionAnimIdentifier getEntityAnim(EntityActionInstance action) {
        return ANIMATION;
    }

    public static final class BlockAction extends StandEntityBarrage {
        private record Interruption(UUID recordId, ActionPhase phase, int tick, float partialTick) {}

        private final UUID generation = UUID.randomUUID();
        private final Deque<BlockPos> path = new ArrayDeque<>();
        private Vec3 direction;
        @Nullable private Interruption interruption;

        private BlockAction(EntityActionType ability) {
            super(ability);
        }

        public UUID generation() {
            return generation;
        }

        public int remainingCells() {
            return path.size();
        }

        private boolean isLiveBarrage() {
            return getPerformer() instanceof TuskEntity stand && stand.level() instanceof ServerLevel
                    && stand.isAlive() && stand.getAct() == TuskAddon.ACT_4 && stand.isBlockBarrage()
                    && stand.getCurStandAction() == this && direction != null;
        }

        public boolean canInterrupt() {
            return interruption == null && isLiveBarrage()
                    && (getPhase() == ActionPhase.WINDUP || getPhase() == ActionPhase.PERFORM);
        }

        @Nullable
        public CompoundTag interrupt(UUID recordId) {
            if (recordId == null || !canInterrupt()) {
                return null;
            }
            interruption = new Interruption(recordId, getPhase(), curPhaseTick, phasePartialTick);
            CompoundTag data = recoveryData(interruption);
            startRecovery();
            return data;
        }

        private CompoundTag recoveryData(Interruption saved) {
            CompoundTag data = new CompoundTag();
            data.putUUID("Generation", generation);
            data.putUUID("RecoveryRecord", saved.recordId());
            data.putString("Phase", saved.phase().name());
            data.putInt("PhaseTick", saved.tick());
            data.putFloat("PartialTick", saved.partialTick());
            data.putLongArray("Remaining", path.stream().mapToLong(BlockPos::asLong).toArray());
            return data;
        }

        public RestoreOutcome recoverWrite(UUID recordId, CompoundTag data, boolean undo) {
            if (!data.hasUUID("Generation")) {
                return RestoreOutcome.CONFLICT;
            }
            if (!generation.equals(data.getUUID("Generation"))) {
                return RestoreOutcome.SUPERSEDED;
            }
            Interruption resume = interruption;
            if (resume == null || isOver()) {
                return RestoreOutcome.FINISHED;
            }
            if (!resume.recordId().equals(recordId) || !isLiveBarrage() || getPhase() != ActionPhase.RECOVERY) {
                return RestoreOutcome.SUPERSEDED;
            }
            // The queue stays on this action. Never rebuild it from a receipt or revisit a spent cell.
            CompoundTag expected = recoveryData(resume);
            for (String key : expected.getAllKeys()) {
                if (!expected.get(key).equals(data.get(key))) {
                    return RestoreOutcome.CONFLICT;
                }
            }
            if (!undo) {
                return RestoreOutcome.ACTIVE;
            }
            interruption = null;
            setPhase(resume.phase(), resume.tick());
            phasePartialTick = resume.partialTick();
            syncPhaseChanges();
            return RestoreOutcome.RESTORED;
        }

        @Override
        public void onActionCleared(@Nullable EntityActionInstance newAction) {
            super.onActionCleared(newAction);
            if (interruption != null && level() instanceof ServerLevel serverLevel) {
                UUID recordId = interruption.recordId();
                interruption = null;
                OverwriteLifecycle.complete(serverLevel.getServer(), TuskOverwriteProvider.HANDLER, recordId);
            }
        }

        public void launch(TuskEntity stand, BlockPos first, Vec3 velocity) {
            direction = velocity.normalize();
            Vec3 center = Vec3.atCenterOf(first);
            BlockGetter.traverseBlocks(center, center.add(direction.scale(CELLS)), path, (cells, pos) -> {
                cells.addLast(pos.immutable());
                return cells.size() == CELLS ? Boolean.TRUE : null;
            }, cells -> Boolean.FALSE);
            aim(stand, center);
        }

        private void aim(TuskEntity stand, Vec3 center) {
            stand.setPos(center.subtract(direction.scale(1.6)).subtract(0, stand.getEyeHeight(), 0));
            stand.setDeltaMovement(Vec3.ZERO);
            stand.lookAtPos(center, true);
            stand.yBodyRot = stand.getYRot();
        }

        @Override
        public void onActionSet(EntityActionInstance previous) {
            // The nail supplies the path instead of the user's current aim.
        }

        @Override
        public void updateStandOffset(StandEntity stand) {
        }

        @Override
        public boolean canBeCancelledInto(EntityActionType cancellingAbility) {
            return cancellingAbility == ModSpecialActions.STAND_UNSUMMON.get();
        }

        @Override
        public void actionTick() {
            if (getPhase() != ActionPhase.PERFORM || !(getPerformer() instanceof TuskEntity stand)
                    || !stand.isBlockBarrage() || (int) getPhaseTick() % STRIKE_INTERVAL != 0) {
                return;
            }
            stand.setBarrageHitsThisTick(1);
            if (!(stand.level() instanceof ServerLevel level)) {
                return;
            }
            BlockPos pos = path.pollFirst();
            if (pos == null || level.isOutsideBuildHeight(pos) || !level.hasChunkAt(pos)) {
                startRecovery();
                return;
            }
            Vec3 center = Vec3.atCenterOf(pos);
            aim(stand, center);
            BlockState state = level.getBlockState(pos);
            if (state.isAir()) {
                return;
            }
            if (state.getDestroySpeed(level, pos) < 0 || !JojoModUtil.canEntityDestroy(level, pos, state, stand)
                    || !StandBlockBreaking.handsMayBreak(stand, pos)
                    || !StandBlockBreaking.canBreak(level, pos, stand)) {
                startRecovery();
                return;
            }
            if (!StandBlockBreaking.hit(level, pos, stand)) {
                path.addFirst(pos);
                return;
            }
            if (!level.destroyBlock(pos, JojoModUtil.dropBrokenBlock(stand.getUser()), stand)) {
                startRecovery();
                return;
            }
            level.sendParticles(ParticleTypes.CRIT, center.x, center.y, center.z, 6, 0.3, 0.3, 0.3, 0.2);
            StandUtil.broadcastSound(level, center, TuskAddon.TUSK_PUNCH_LIGHT,
                    true, stand.getUserPower(), stand.getSoundSource(), 1, 1);
        }
    }
}
