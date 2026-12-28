package rotp.addons.tusk.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import rotp.addons.tusk.TuskAddon;
import rotp.addons.tusk.ability.Act2Nails;
import rotp.addons.tusk.ability.Act4Nails;
import rotp.addons.tusk.ability.TuskBlockBarrageAbility;
import rotp.addons.tusk.ability.TuskExecutionAbility;
import rotp.addons.tusk.ability.TuskExecutionAttackAbility;
import rotp.addons.tusk.ability.TuskMountedBarrageAbility;
import rotp.addons.tusk.compat.HorseRearing;
import rotp.addons.tusk.compat.TuskGoldenSpin;
import rotp.addons.tusk.state.TuskState;
import rotp.addons.tusk.stand.TuskActStats;
import rotp.addons.tusk.time.TuskTimeStop;
import rotp.addons.tusk.util.ExecutionAnimationClock;
import rotp.addons.tusk.util.ExecutionCombatMotion;
import rotp.addons.tusk.util.ExecutionCombatTiming;
import rotp.addons.tusk.util.ExecutionShot;
import rotp.addons.tusk.util.ExecutionVoiceTimeline;
import rotp.addons.tusk.util.LoveTrainBreachTiming;
import rotp.addons.tusk.util.MountedExecutionAnimation;
import rotp.addons.tusk.util.TuskMultipartTargets;
import rotp.core.api.stand.MeleeReachProfile;
import rotp.core.api.timestop.TimeStopRestrictions;
import rotp.core.impl.stands._entitybase.StandEntityManualControlToggle;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.entityaction.netcode.SyncType;
import rotp.core.powersystem.entityaction.type.EntityActionType;
import rotp.core.subsystems.target.ActionTarget;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.powersystem.standpower.entity.StandOffsetFromUser;
import rotp.core.util.functions.JojoModUtil;

public final class TuskEntity extends StandEntity {
    private static final EntityDataAccessor<Boolean> TIME_STOP_SLOW =
            SynchedEntityData.defineId(TuskEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Integer> ACT =
            SynchedEntityData.defineId(TuskEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> NAIL_PHASE =
            SynchedEntityData.defineId(TuskEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> NAIL_TICKS =
            SynchedEntityData.defineId(TuskEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> NAIL_ENTITY =
            SynchedEntityData.defineId(TuskEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Boolean> NAIL_RETURNING =
            SynchedEntityData.defineId(TuskEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Boolean> ADVANCE_GOLDEN =
            SynchedEntityData.defineId(TuskEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Boolean> MOUNT_GOLDEN =
            SynchedEntityData.defineId(TuskEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Float> MOUNT_YAW =
            SynchedEntityData.defineId(TuskEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<CompoundTag> BREACH_DATA =
            SynchedEntityData.defineId(TuskEntity.class, EntityDataSerializers.COMPOUND_TAG);
    private static final EntityDataAccessor<Integer> EXECUTION_AGE =
            SynchedEntityData.defineId(TuskEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> EXECUTION_MOUNT =
            SynchedEntityData.defineId(TuskEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> EXECUTION_COMBAT =
            SynchedEntityData.defineId(TuskEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Float> EXECUTION_YAW =
            SynchedEntityData.defineId(TuskEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> EXECUTION_ATTACK_YAW =
            SynchedEntityData.defineId(TuskEntity.class, EntityDataSerializers.FLOAT);
    private static final int NAIL_IDLE = 0;
    private static final int NAIL_RIDING = 2;
    private static final int BLOCK_BARRAGE = 13;
    private static final Vec3 ACT_1_OFFSET = new Vec3(-0.75D, 1.5D, -0.75D);
    private static final Vec3 ACT_2_OFFSET = new Vec3(-0.75D, 0.75D, -0.75D);
    private static final Vec3 ACT_3_OFFSET = new Vec3(-0.75D, 0.2D, -0.75D);
    private static final Vec3 ACT_4_OFFSET = new Vec3(0.75D, 0.2D, -0.75D);
    // owner 2026-12-17 (D-rotp-tusk-01): ACT4 strikes as an attack distance Stand, ACT1-3 are not melee
    private static final MeleeReachProfile ACT_4_REACH = MeleeReachProfile.attackDistance(11.0D);

    private final TuskAdvanceController advance = new TuskAdvanceController(this);
    private final TuskNailAssaultController nailAssault = new TuskNailAssaultController(this);
    private final TuskMountedAssaultController mountedAssault = new TuskMountedAssaultController(this);
    private final LoveTrainBreach breach = new LoveTrainBreach(this);
    private final TuskExecutionCombat executionCombat = new TuskExecutionCombat(this);
    private final ExecutionAnimationClock executionClock = new ExecutionAnimationClock();
    private Entity nailCarrier;
    private long nailRideDeadline;
    private Vec3 executionOrigin = Vec3.ZERO;
    private HorseRearing executionHorse;
    private boolean executionSpinEligible;

    public TuskEntity(EntityType<? extends TuskEntity> type, Level level) {
        super(type, level);
        offsetFromUser = new TuskFollowOffset(this);
        updateFollowOffset();
        TuskTimeStop.trackSlowFlag(this, slow -> entityData.set(TIME_STOP_SLOW, slow));
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(TIME_STOP_SLOW, false);
        builder.define(ACT, TuskAddon.ACT_1);
        builder.define(NAIL_PHASE, NAIL_IDLE);
        builder.define(NAIL_TICKS, 0);
        builder.define(NAIL_ENTITY, -1);
        builder.define(NAIL_RETURNING, false);
        builder.define(ADVANCE_GOLDEN, false);
        builder.define(MOUNT_GOLDEN, false);
        builder.define(MOUNT_YAW, 0.0F);
        builder.define(BREACH_DATA, new CompoundTag());
        builder.define(EXECUTION_AGE, -1);
        builder.define(EXECUTION_MOUNT, -1);
        builder.define(EXECUTION_COMBAT, -1);
        builder.define(EXECUTION_YAW, 0.0F);
        builder.define(EXECUTION_ATTACK_YAW, 0.0F);
    }

    public int getAct() {
        return entityData.get(ACT);
    }

    public boolean timeStopSlow() {
        return entityData.get(TIME_STOP_SLOW);
    }

    public int getNailPhase() {
        return entityData.get(NAIL_PHASE);
    }

    public int getNailTicks() {
        return entityData.get(NAIL_TICKS);
    }

    public int getNailEntityId() {
        return entityData.get(NAIL_ENTITY);
    }

    public boolean isNailAssaultBusy() {
        return getNailPhase() != NAIL_IDLE || isExecuting();
    }

    public boolean isReturningFromNail() {
        return entityData.get(NAIL_RETURNING);
    }

    public boolean isNailModelHidden() {
        if (isManuallyControlled()) {
            return false;
        }
        if (getNailPhase() == NAIL_RIDING || getNailPhase() == 7) {
            return true;
        }
        if (level().isClientSide() && getAct() == TuskAddon.ACT_4) {
            TuskState state = TuskAddon.state(getUser());
            return state != null && state.isStandInNail();
        }
        return false;
    }

    public float getNailPreparation(float partial) {
        if (isExecutionStandAttached()) {
            return ExecutionShot.preparation(getExecutionTicks(partial));
        }
        if (getAct() != TuskAddon.ACT_4 || isNailAssaultBusy() || isManuallyControlled()
                || isBeingRetracted() || getCurStandAction() != null) {
            return 0.0F;
        }
        TuskState state = TuskAddon.state(getUser());
        if (state != null && state.getAct() == TuskAddon.ACT_4
                && state.isCharging() && !state.hasFired() && state.isInfiniteSpinning()) {
            float progress = Mth.clamp((state.getChargeTicks() + partial - 25.0F) / 10.0F, 0.0F, 1.0F);
            return progress * progress * (3.0F - 2.0F * progress);
        }
        return 0.0F;
    }

    public float getNailAnimationTicks(float partial) {
        return getNailTicks() + slowPartial(partial);
    }

    public float slowPartial(float partial) {
        return TuskTimeStop.partial(this, partial);
    }

    public boolean isLoveTrainBreach() {
        return getNailPhase() == LoveTrainBreachTiming.PHASE;
    }

    public float getBreachYaw() {
        return entityData.get(BREACH_DATA).getFloat("Yaw");
    }

    public Vec3 getBreachOrigin() {
        CompoundTag data = entityData.get(BREACH_DATA);
        return new Vec3(data.getDouble("X"), data.getDouble("Y"), data.getDouble("Z"));
    }

    public boolean isExecutionBreach() {
        return isLoveTrainBreach() && entityData.get(BREACH_DATA).getBoolean("Execution");
    }

    public boolean isBreachFollowup() {
        return getNailPhase() == 3 && entityData.get(BREACH_DATA).getBoolean("Followup");
    }

    public boolean beginLoveTrainBreach(Entity carrier, Player target) {
        return !level().isClientSide() && getAct() == TuskAddon.ACT_4 && carriesNail(carrier)
                && breach.begin(carrier, target);
    }

    void breachSnapshot(LivingEntity target, Vec3 origin, float yaw, boolean execution) {
        CompoundTag data = new CompoundTag();
        data.putDouble("X", origin.x);
        data.putDouble("Y", origin.y);
        data.putDouble("Z", origin.z);
        data.putFloat("Yaw", yaw);
        data.putBoolean("Execution", execution);
        entityData.set(BREACH_DATA, data);
        nailCarrier = null;
        entityData.set(NAIL_ENTITY, target.getId());
        mountedSnapshot(true, 0.0F);
        setNailPhase(LoveTrainBreachTiming.PHASE);
    }

    boolean resumeAfterBreach(Entity carrier, LivingEntity target, boolean execution) {
        if (!isLoveTrainBreach()) {
            return false;
        }
        CompoundTag data = entityData.get(BREACH_DATA).copy();
        data.putBoolean("Followup", true);
        entityData.set(BREACH_DATA, data);
        entityData.set(NAIL_ENTITY, target.getId());
        setNailPhase(3);
        boolean started = execution ? executionCombat.begin(carrier, target, true)
                : nailAssault.begin(carrier, target, target, false);
        if (!started) {
            finishNailAssault();
            return false;
        }
        StandPower power = getUserPower();
        if (power != null) {
            power.consumeStamina(power.getStamina() / 3.0F);
        }
        return true;
    }

    public boolean isExecuting() {
        return entityData.get(EXECUTION_AGE) >= 0;
    }

    public boolean isExecutionCharging() {
        return isExecuting() && entityData.get(EXECUTION_AGE) < TuskExecutionAbility.SHOT_TICK;
    }

    public boolean isExecutionStandAttached() {
        return isExecutionCharging() && getNailPhase() == NAIL_IDLE;
    }

    public boolean executionSpinEligible() {
        return executionSpinEligible;
    }

    public float getExecutionTicks(float partial) {
        if (level().isClientSide() && executionClock.active()) {
            return executionClock.sample(partial);
        }
        return entityData.get(EXECUTION_AGE) + slowPartial(partial);
    }

    public float getExecutionYaw() {
        return entityData.get(EXECUTION_YAW);
    }

    public float getExecutionFacing(float partial) {
        LivingEntity user = getUser();
        return user == null ? getExecutionYaw() : Mth.rotLerp(partial, user.yRotO, user.getYRot());
    }

    public float getExecutionFacingForCombat(float partial) {
        return isExecutionCombat() ? entityData.get(EXECUTION_ATTACK_YAW) : Mth.rotLerp(partial, yBodyRotO, yBodyRot);
    }

    void lockExecutionHeading(Vec3 forward) {
        entityData.set(EXECUTION_ATTACK_YAW, (float) Math.toDegrees(Math.atan2(-forward.x, forward.z)));
    }

    public int getExecutionCombatStage() {
        return entityData.get(EXECUTION_COMBAT);
    }

    public boolean isExecutionCombat() {
        return getExecutionCombatStage() >= 0;
    }

    void setExecutionStage(int stage) {
        entityData.set(EXECUTION_COMBAT, stage);
        entityData.set(NAIL_TICKS, 0);
    }

    void setExecutionBreach(boolean active) {
        CompoundTag data = entityData.get(BREACH_DATA).copy();
        data.putBoolean("AlternateExecution", active);
        entityData.set(BREACH_DATA, data);
    }

    public boolean isBreachExecution() {
        return isExecutionCombat() && entityData.get(BREACH_DATA).getBoolean("AlternateExecution");
    }

    public float getExecutionVisualCue(float partial) {
        return ExecutionCombatTiming.visualCue(getExecutionCombatStage(), getNailAnimationTicks(partial), isBreachExecution());
    }

    public float getExecutionPoseAge(float partial) {
        return ExecutionCombatTiming.poseAge(getExecutionCombatStage(), getNailAnimationTicks(partial), isBreachExecution());
    }

    public boolean isExecutionDrilling(float partial) {
        return getExecutionCombatStage() >= 5 || isBreachExecution()
                && ExecutionCombatTiming.cueTicks(getExecutionCombatStage(), getNailAnimationTicks(partial), true)
                        >= ExecutionCombatTiming.BREACH_DRILL_CUE;
    }

    public boolean executionUpward() {
        return isExecutionCombat();
    }

    Vec3 getExecutionTargetLookAt(LivingEntity victim) {
        Vec3 forward = Vec3.directionFromRotation(0.0F, getExecutionFacingForCombat(1.0F));
        return ExecutionCombatMotion.strikingEye(ExecutionCombatMotion.belly(victim), forward);
    }

    public boolean executionHolds(LivingEntity victim) {
        return isExecutionCombat() && executionCombat.holds(victim);
    }

    public boolean executionLocked() {
        if (isExecutionCombat() || isExecutionBreach()) {
            return true;
        }
        if (getNailPhase() != NAIL_RIDING) {
            return false;
        }
        Entity carrier = level().isClientSide() ? level().getEntity(getNailEntityId()) : nailCarrier;
        return carrier instanceof NailEntity nail && nail.isExecutionNail() && nail.getHomingTargetId() >= 0
                || carrier instanceof NailHoleEntity hole && hole.executionLocked();
    }

    public boolean executionCarrier(Entity carrier) {
        return carriesNail(carrier) && (carrier instanceof NailEntity nail && nail.isExecutionNail()
                || carrier instanceof NailHoleEntity hole && hole.isExecutionNail());
    }

    public void executionBarrageTick(TuskExecutionAttackAbility.ExecutionAttackAction action) {
        executionCombat.barrage(action);
    }

    public boolean beginExecution() {
        if (level().isClientSide() || !TuskExecutionAbility.canStart(this)) {
            return false;
        }
        LivingEntity user = getUser();
        executionSpinEligible = true;
        TuskGoldenSpin.spend(user, 1.0F);
        ExecutionVoiceTimeline.stopFor(this);
        executionOrigin = position().subtract(user.position());
        stopRetraction();
        getStandActionComponent().setAction(null, SyncType.TRACKING_AND_SELF);
        entityData.set(NAIL_RETURNING, false);
        entityData.set(EXECUTION_MOUNT, user.getVehicle().getId());
        entityData.set(EXECUTION_YAW, user.getYRot());
        if (executionHorse != null) {
            executionHorse.close();
        }
        executionHorse = HorseRearing.begin(user.getVehicle());
        setExecutionAge(0);
        ExecutionVoiceTimeline.play(this, user, TuskAddon.JOHNNY_LESSON5.get());
        return true;
    }

    private void tickExecution(ServerLevel level) {
        LivingEntity user = getUser();
        Entity mount = level.getEntity(entityData.get(EXECUTION_MOUNT));
        int age = entityData.get(EXECUTION_AGE);
        if (user == null || !user.isAlive() || user.isRemoved() || getAct() != TuskAddon.ACT_4
                || isManuallyControlled() || mount == null || !mount.isAlive() || user.getVehicle() != mount
                || isBeingRetracted() || getCurStandAction() != null
                        && !(age >= TuskExecutionAbility.SHOT_TICK && isExecutionCombat())) {
            ExecutionVoiceTimeline.stopFor(this, "johnny_lesson5");
            endExecution();
            return;
        }
        if (executionHorse != null) {
            executionHorse.tick();
        }
        setExecutionAge(++age);
        if (age == TuskExecutionAbility.SHOT_TICK) {
            TuskExecutionAbility.fire(this, user, level);
        }
        if (isExecutionStandAttached()) {
            updateExecutionPosition(user);
        }
        if (age >= TuskExecutionAbility.INTRO_TICKS) {
            endExecution();
        }
    }

    private void setExecutionAge(int age) {
        boolean charging = isExecutionCharging();
        entityData.set(EXECUTION_AGE, age);
        if (charging != isExecutionCharging()) {
            TuskState state = TuskAddon.state(getUser());
            if (state != null) {
                state.sync();
            }
        }
    }

    private void endExecution() {
        if (executionHorse != null) {
            executionHorse.close();
            executionHorse = null;
        }
        setExecutionAge(-1);
        entityData.set(EXECUTION_MOUNT, -1);
    }

    private void updateExecutionPosition(LivingEntity user) {
        float age = entityData.get(EXECUTION_AGE);
        var pose = MountedExecutionAnimation.at(age);
        float yaw = getExecutionFacing(1.0F);
        Vec3 forward = Vec3.directionFromRotation(0.0F, yaw);
        Vec3 right = forward.cross(new Vec3(0.0, 1.0, 0.0));
        float ready = MountedExecutionAnimation.ready(age);
        Vec3 offset = forward.scale(pose.back() - 0.12 - 0.23 * ready)
                .add(right.scale(-0.22 - 0.43 * ready))
                .add(0.0, pose.lift() - 0.12 + 0.3 * ready, 0.0);
        setPos(user.position().add(executionOrigin.lerp(offset, pose.weight())));
        setYRot(yaw);
        setXRot(0.0F);
        yBodyRot = yaw;
        setYHeadRot(yaw);
        setDeltaMovement(Vec3.ZERO);
    }

    public boolean beginAdvance() {
        return !level().isClientSide() && !isNailAssaultBusy() && advance.begin();
    }

    public boolean beginMountedAssault() {
        return !level().isClientSide() && !isNailAssaultBusy() && mountedAssault.begin();
    }

    public boolean isMountedAssault() {
        return getNailPhase() >= 6 && getNailPhase() <= 12;
    }

    public boolean isAdvanceGolden() {
        return entityData.get(ADVANCE_GOLDEN);
    }

    public boolean isMountedGolden() {
        return entityData.get(MOUNT_GOLDEN);
    }

    public float getMountedYaw() {
        return entityData.get(MOUNT_YAW);
    }

    public float getAlpha(float partialTick) {
        if (getNailPhase() == 8) {
            return Mth.clamp(getNailAnimationTicks(partialTick) / 6.0F, 0.0F, 1.0F);
        }
        return isExecuting() || getNailPhase() >= 3 || isReturningFromNail() || clientStuff == null
                ? 1.0F : clientStuff.getAlpha(this, partialTick);
    }

    void setAdvanceGolden(boolean golden) {
        entityData.set(ADVANCE_GOLDEN, golden);
    }

    void mountedSnapshot(boolean golden, float yaw) {
        entityData.set(MOUNT_GOLDEN, golden);
        entityData.set(MOUNT_YAW, yaw);
    }

    void mountedTracked(int entityId) {
        entityData.set(NAIL_ENTITY, entityId);
    }

    public void mountedBarrageTick(TuskMountedBarrageAbility.MountedBarrageAction action) {
        mountedAssault.barrage(action);
    }

    @Override
    public boolean aimsWithoutUser() {
        return getNailPhase() >= 3 || super.aimsWithoutUser();
    }

    @Override
    public double getStandEfficiency() {
        return getNailPhase() >= 3 ? 1.0D : super.getStandEfficiency();
    }

    boolean startAssaultAction(String name, ActionTarget target, ActionPhase phase, int duration) {
        LivingEntity user = getUser();
        StandPower power = user != null ? StandPower.get(user) : null;
        if (level().isClientSide() || power == null
                || !(power.getAbility(name) instanceof EntityActionType ability)) {
            return false;
        }
        EntityActionInstance action = ability.initActionOnAbilityUse(level(), user, this, null);
        if (action == null) {
            return false;
        }
        action.phasesLength.put(phase, duration);
        action.setPhaseStart(phase);
        getStandActionComponent().setAction(action, user, SyncType.TRACKING_AND_SELF);
        if (getCurStandAction() != action) {
            return false;
        }
        action.setTaskTarget(target);
        action.keepStandAimedAtTarget(target);
        return true;
    }

    boolean isAssaultAction(String name) {
        LivingEntity user = getUser();
        EntityActionInstance action = getCurStandAction();
        StandPower power = user != null ? StandPower.get(user) : null;
        return action != null && power != null && action.isOfAbility(power.getAbility(name));
    }

    public boolean beginNailShot(int ticks, int slot) {
        LivingEntity user = getUser();
        if (level().isClientSide() || user == null || !user.isAlive() || isRemoved()
                || getAct() != TuskAddon.ACT_4 || isManuallyControlled() || isNailAssaultBusy()
                || ticks < Act2Nails.FULL_CHARGE || !TuskGoldenSpin.active(user)) {
            return false;
        }

        NailEntity nail = Act4Nails.spawn(user, ticks, slot, true);
        if (nail == null) {
            return false;
        }

        if (getCurStandAction() != null) {
            getStandActionComponent().setAction(null, SyncType.TRACKING_AND_SELF);
        }
        stopRetraction();
        attachNailCarrier(nail);
        return true;
    }

    public void attachNailCarrier(Entity carrier) {
        if (level().isClientSide() || carrier.level() != level() || carrier.isRemoved()) {
            return;
        }
        nailCarrier = carrier;
        if (carrier instanceof NailEntity nail) {
            nailRideDeadline = level().getGameTime() + nail.ticksLifespan() - nail.tickCount;
        }
        nailAssault.snapshot(Act4Nails.carrierGolden(carrier));
        entityData.set(NAIL_ENTITY, carrier.getId());
        entityData.set(NAIL_TICKS, 0);
        entityData.set(NAIL_RETURNING, false);
        setNailPhase(NAIL_RIDING);
    }

    // Neither the nail nor its rider ticks outside simulation distance. Execution keeps
    // the original flight deadline when its nail turns into a moving surface hole.
    public void expireNailRide(Player user) {
        if (getNailPhase() != NAIL_RIDING) {
            return;
        }
        // The server checks recall even when the stand and its carrier cannot tick.
        if (TimeStopRestrictions.isHeldByAbsoluteStop(this)) {
            nailRideDeadline++;
            return;
        }
        if (level().getGameTime() < nailRideDeadline) {
            return;
        }
        if (nailCarrier instanceof NailHoleEntity hole && !hole.isExecutionNail()) {
            // Ordinary cavalry holes have their own configurable lifetime, including unlimited.
            return;
        }
        cancelNailAssault();
        // A normal retract needs another Stand tick to move. Return to the ticking owner now.
        var chunks = ((ServerLevel) level()).getChunkSource();
        var tracker = chunks.chunkMap.entityMap.get(getId());
        stopRetraction();
        entityData.set(NAIL_RETURNING, false);
        setDeltaMovement(Vec3.ZERO);
        setPos(user.position());
        setOldPosAndRot();

        // ChunkMap pairs before sending movement. An existing tracker would spawn ACT4 at
        // its last flight position, where the client cannot tick the teleport interpolation.
        // Moving out of a hidden section already creates a fresh tracker.
        if (tracker != null && tracker == chunks.chunkMap.entityMap.get(getId())) {
            chunks.removeEntity(this);
            chunks.addEntity(this);
        }
    }

    public boolean carriesNail(Entity carrier) {
        return carrier != null && getNailPhase() == NAIL_RIDING
                && (level().isClientSide() ? getNailEntityId() == carrier.getId() : nailCarrier == carrier);
    }

    public boolean isBlockBarrage() {
        return getNailPhase() == BLOCK_BARRAGE;
    }

    boolean beginBlockBarrage(NailEntity carrier, BlockPos first) {
        if (!carriesNail(carrier) || getCurStandAction() != null || !JojoModUtil.breakingBlocksEnabled(level(), this)
                || level().getBlockState(first).getDestroySpeed(level(), first) < 0
                || !startAssaultAction(TuskBlockBarrageAbility.NAME, ActionTarget.EMPTY,
                        ActionPhase.WINDUP, TuskBlockBarrageAbility.WINDUP)) {
            return false;
        }
        nailCarrier = null;
        entityData.set(NAIL_ENTITY, -1);
        setNailPhase(BLOCK_BARRAGE);
        ((TuskBlockBarrageAbility.BlockAction) getCurStandAction()).launch(this, first, carrier.getDeltaMovement());
        return true;
    }

    public boolean beginNailImpact(Entity carrier, Entity hit, boolean spinAppliedEarly) {
        LivingEntity target = TuskMultipartTargets.living(hit);
        if (level().isClientSide() || !carriesNail(carrier) || target == null || !target.isAlive()) {
            return false;
        }
        boolean execution = executionCarrier(carrier);
        nailCarrier = null;
        entityData.set(NAIL_ENTITY, target.getId());
        setNailPhase(3);
        boolean started = execution ? executionCombat.begin(carrier, target, false)
                : nailAssault.begin(carrier, target, hit, spinAppliedEarly);
        if (!started) {
            finishNailAssault();
            return false;
        }
        StandPower power = StandPower.get(getUser());
        if (power != null) {
            power.consumeStamina(power.getStamina() / 3.0F);
        }
        return true;
    }

    public boolean nailCarrierGolden() {
        return nailAssault.carrierGolden();
    }

    public boolean hasGoldenAssault() {
        return isExecuting() && executionSpinEligible || nailAssault.carrierGolden()
                || isAdvanceGolden() || isMountedGolden();
    }

    public boolean nailSpinAppliedEarly(LivingEntity victim) {
        return getNailPhase() == 3 && nailAssault.appliedEarly(victim);
    }

    public void stoppedNailBarrageHit(LivingEntity victim) {
        if (getNailPhase() == 3 && isAssaultAction("tusk_nail_barrage")) {
            nailAssault.stoppedBarrageHit(victim);
        }
    }

    static void onNailCarrierRemoved(LivingEntity user, Entity carrier) {
        TuskEntity stand = Act4Nails.stand(user);
        if (stand != null && stand.carriesNail(carrier)) {
            stand.finishNailAssault();
        }
    }

    public void cancelNailAssault() {
        cancelNailAssault(true);
    }

    public void cancelNailAssaultAgainst(LivingEntity target) {
        boolean ridingAttack = (getNailPhase() == 3 || isLoveTrainBreach()) && getNailEntityId() == target.getId();
        if (ridingAttack || advance.tracks(target) || mountedAssault.tracks(target)) {
            cancelNailAssault(false);
        }
    }

    private void cancelNailAssault(boolean endDefenderLoveTrain) {
        if (!level().isClientSide()) {
            ExecutionVoiceTimeline.stopFor(this);
        }
        clearNailAssault(true, endDefenderLoveTrain);
    }

    public void finishNailAssault() {
        clearNailAssault(false, true);
    }

    private void clearNailAssault(boolean discardCarrier, boolean endDefenderLoveTrain) {
        if (level().isClientSide() || !isNailAssaultBusy()) {
            return;
        }
        if (discardCarrier) {
            endExecution();
        }
        Entity carrier = nailCarrier;
        nailCarrier = null;
        if (discardCarrier && carrier != null && !carrier.isRemoved()) {
            setPos(carrier.position());
            carrier.discard();
        } else if (getNailPhase() == 3) {
            if (isExecutionCombat()) {
                executionCombat.follow();
            } else {
                nailAssault.updatePosition();
            }
        }

        executionCombat.clear();
        setExecutionStage(-1);
        advance.clear();
        nailAssault.clear();
        mountedAssault.clear();
        if (isAssaultAction("tusk_nail_impact") || isAssaultAction("tusk_nail_barrage")
                || isAssaultAction(TuskBlockBarrageAbility.NAME)
                || isAssaultAction("tusk_advance_barrage") || isAssaultAction("tusk_mounted_barrage")
                || isAssaultAction("tusk_mounted_heavy") || isAssaultAction(TuskExecutionAttackAbility.NAME)) {
            getStandActionComponent().setAction(null, SyncType.TRACKING_AND_SELF);
        }
        breach.clear();
        breach.followupEnded(endDefenderLoveTrain);
        entityData.set(BREACH_DATA, new CompoundTag());
        entityData.set(NAIL_ENTITY, -1);
        setAdvanceGolden(false);
        mountedSnapshot(false, 0);
        setNailPhase(NAIL_IDLE);
        if (getUser() != null && !isCloseToUser() && !isManuallyControlled() && !isBeingRetracted()) {
            entityData.set(NAIL_RETURNING, true);
            retract();
        }
    }

    void setNailPhase(int phase) {
        entityData.set(NAIL_TICKS, 0);
        if (getNailPhase() == phase) {
            return;
        }
        entityData.set(NAIL_PHASE, phase);
        TuskState state = TuskAddon.state(getUser());
        if (state != null) {
            state.sync();
        }
    }

    @Override
    public void tick() {
        if (!TuskTimeStop.step(this)) {
            --tickCount;
            return;
        }
        if (!level().isClientSide()) {
            if (isReturningFromNail() && (!isBeingRetracted() || isCloseToUser())) {
                entityData.set(NAIL_RETURNING, false);
            }
        }
        super.tick();
        if (!(level() instanceof ServerLevel level)) {
            executionClock.tick(1.0F);
            return;
        }
        if (isExecuting()) {
            tickExecution(level);
        }
        if (getNailPhase() == NAIL_IDLE) {
            return;
        }
        LivingEntity user = getUser();
        if (user == null || !user.isAlive() || user.isRemoved() || isManuallyControlled()) {
            cancelNailAssault();
            return;
        }
        int age = getNailTicks() + 1;
        entityData.set(NAIL_TICKS, age);
        switch (getNailPhase()) {
            case NAIL_RIDING -> {
                if (nailCarrier == null || nailCarrier.isRemoved() || getCurStandAction() != null) {
                    cancelNailAssault();
                }
            }
            case 3 -> {
                if (isExecutionCombat()) {
                    executionCombat.tick(age);
                } else {
                    nailAssault.tick(age);
                }
            }
            case 4, 5 -> advance.tick(age);
            case 6, 7, 8, 9, 10, 11, 12 -> mountedAssault.tick(age);
            case BLOCK_BARRAGE -> {
                if (!isAssaultAction(TuskBlockBarrageAbility.NAME)) {
                    finishNailAssault();
                }
            }
            case LoveTrainBreachTiming.PHASE -> breach.tick(age);
            default -> {}
        }
    }

    @Override
    public void updatePosition(LivingEntity user) {
        int phase = getNailPhase();
        if (phase == NAIL_IDLE) {
            if (isExecutionStandAttached()) {
                if (!level().isClientSide()) {
                    updateExecutionPosition(user);
                }
            } else {
                super.updatePosition(user);
            }
        } else if (phase == NAIL_RIDING) {
            Entity carrier = level().isClientSide() ? level().getEntity(getNailEntityId()) : nailCarrier;
            if (carrier != null && !carrier.isRemoved()) {
                setPos(carrier.position());
            }
            setDeltaMovement(Vec3.ZERO);
        } else if (!level().isClientSide()) {
            switch (phase) {
                case 3 -> {
                    if (isExecutionCombat()) {
                        executionCombat.follow();
                    } else {
                        nailAssault.updatePosition();
                    }
                }
                case 4, 5 -> advance.updatePosition();
                case 6, 7, 8, 9, 10, 11, 12 -> mountedAssault.updatePosition();
                case LoveTrainBreachTiming.PHASE -> breach.follow();
                default -> {}
            }
        }
    }

    @Override
    public void travel(Vec3 input) {
        if (isNailAssaultBusy()) {
            setDeltaMovement(Vec3.ZERO);
        } else {
            super.travel(input);
        }
    }

    @Override
    public void onUnsummonUserInput() {
        cancelNailAssault();
        super.onUnsummonUserInput();
    }

    @Override
    public void remove(RemovalReason reason) {
        cancelNailAssault();
        super.remove(reason);
    }

    public void applyAct(int act) {
        if (!level().isClientSide()) {
            if (act != TuskAddon.ACT_4) {
                cancelNailAssault();
                if (isManuallyControlled()) {
                    StandEntityManualControlToggle.off(level(), this, false);
                }
            }
            entityData.set(ACT, Mth.clamp(act, TuskAddon.ACT_1, TuskAddon.ACT_4));
            updateStandStatAttributes(this, getUser());
        }
    }

    @Override
    public MeleeReachProfile getMeleeReachProfile() {
        return getAct() == TuskAddon.ACT_4 ? ACT_4_REACH : MeleeReachProfile.NOT_MELEE;
    }

    /** Only ACT4 is taken over with the manual control key (owner 2026-12-17, D-rotp-tusk-01). */
    public static boolean blocksManualControl(LivingEntity user, StandEntity stand) {
        return stand instanceof TuskEntity tusk && tusk.getAct() != TuskAddon.ACT_4;
    }

    @Override
    public void setUserAndPower(LivingEntity user, StandPower power) {
        super.setUserAndPower(user, power);
        if (!level().isClientSide()) {
            onStandSummonServerSide();
        }
    }

    public void onStandSummonServerSide() {
        LivingEntity user = getUser();
        if (user != null) {
            TuskActStats.apply(user);
        }
        applyAct(user != null ? TuskAddon.act(user) : TuskAddon.ACT_1);
    }

    @Override
    public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
        super.onSyncedDataUpdated(key);
        if (EXECUTION_AGE.equals(key) && level().isClientSide() && executionClock != null) {
            executionClock.sync(entityData.get(EXECUTION_AGE));
        }
        if (ACT.equals(key)) {
            refreshDimensions();
            updateFollowOffset();
        }
    }

    @Override
    public EntityDimensions getDefaultDimensions(Pose pose) {
        return super.getDefaultDimensions(pose).scale((getAct() + 1) / 4.0F);
    }

    @Override
    public float getLeapStrength() {
        LivingEntity user = getUser();
        return user != null && TuskAddon.TUSK.get().canLeap(user) ? super.getLeapStrength() : 0.0F;
    }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putInt("TuskAct", getAct());
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        entityData.set(ACT, Mth.clamp(tag.getInt("TuskAct"), TuskAddon.ACT_1, TuskAddon.ACT_4));
    }

    private void updateFollowOffset() {
        Vec3 offset = switch (getAct()) {
            case TuskAddon.ACT_2 -> ACT_2_OFFSET;
            case TuskAddon.ACT_3 -> ACT_3_OFFSET;
            case TuskAddon.ACT_4 -> ACT_4_OFFSET;
            default -> ACT_1_OFFSET;
        };
        Y_OFFSET = offset.y;
        offsetFromUser.idleOffset = offset;
        offsetFromUser.grabOffset(new Vec3(-1.0D, Y_OFFSET, 1.5D));
        offsetFromUser.resetToIdle();
    }

    private static final class TuskFollowOffset extends StandOffsetFromUser {
        private final TuskEntity stand;

        private TuskFollowOffset(TuskEntity stand) {
            super(stand, ACT_1_OFFSET, Rotations.HEAD);
            this.stand = stand;
            armsOnlyIdleOffset(stand.offsetFromUser.armsOnlyIdleOffset,
                    stand.offsetFromUser.armsOnlyIdleRotations);
        }

        @Override
        public void resetToIdle() {
            if (!stand.isArmsOnlyMode() && stand.getAct() == TuskAddon.ACT_4) {
                setOffset(idleOffset, idleRotations, false);
                standAbility = null;
            } else {
                super.resetToIdle();
            }
        }
    }
}
