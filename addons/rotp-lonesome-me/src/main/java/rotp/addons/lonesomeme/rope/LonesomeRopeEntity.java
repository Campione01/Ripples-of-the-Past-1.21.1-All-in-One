package rotp.addons.lonesomeme.rope;

import java.util.Comparator;
import java.util.Optional;
import java.util.UUID;

import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import rotp.addons.lonesomeme.LonesomeMeAddon;
import rotp.addons.lonesomeme.arm.RopeArmEntity;
import rotp.core.api.simulation.EntitySimulations;
import rotp.core.api.time.TimeFlowMotion;
import rotp.core.customobjects.entity_projectile.ModdedProjectileEntity;
import rotp.core.subsystems.target.ActionTarget.TargetType;

public final class LonesomeRopeEntity extends ModdedProjectileEntity {
    private static final String ACTIVE_ROPE = "rotp_lonesomeme.active_rope";
    private static final Vec3 HAND_OFFSET = new Vec3(-0.35, -0.3, 0.4);
    private static final int OWNER_LOAD_GRACE = 200;
    private static final double LIGHT_MARGIN_BLOCKS = 0.05;

    private static final EntityDataAccessor<Integer> STATE = SynchedEntityData.defineId(
            LonesomeRopeEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Float> DEPLOYED = SynchedEntityData.defineId(
            LonesomeRopeEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Optional<UUID>> ROPE_OWNER = SynchedEntityData.defineId(
            LonesomeRopeEntity.class, EntityDataSerializers.OPTIONAL_UUID);
    private static final EntityDataAccessor<Optional<BlockPos>> ATTACHED_BLOCK = SynchedEntityData.defineId(
            LonesomeRopeEntity.class, EntityDataSerializers.OPTIONAL_BLOCK_POS);
    private static final EntityDataAccessor<Direction> ATTACH_FACE = SynchedEntityData.defineId(
            LonesomeRopeEntity.class, EntityDataSerializers.DIRECTION);
    private static final EntityDataAccessor<Optional<UUID>> ATTACHED_UUID = SynchedEntityData.defineId(
            LonesomeRopeEntity.class, EntityDataSerializers.OPTIONAL_UUID);
    private static final EntityDataAccessor<Integer> ATTACHED_ID = SynchedEntityData.defineId(
            LonesomeRopeEntity.class, EntityDataSerializers.INT);

    private boolean bindMode;
    private int unresolvedOwnerTicks;
    private @Nullable RopeCurve curve;

    // The attached phase has separate block and entity states, as in 1.0.
    public enum State { FLYING, ATTACHED_BLOCK, ATTACHED_ENTITY, DROPPED, LYING, RETRACTING }
    private static final State[] STATES = State.values();

    public LonesomeRopeEntity(EntityType<? extends LonesomeRopeEntity> type, Level level) {
        super(type, level);
    }

    private LonesomeRopeEntity(LivingEntity owner) {
        super(LonesomeMeAddon.ROPE.get(), owner, owner.level());
        entityData.set(ROPE_OWNER, Optional.of(owner.getUUID()));
    }

    public static boolean throwRope(LivingEntity user, boolean bindMode) {
        return throwRope(user, bindMode, null);
    }

    public static boolean throwCreatureRope(Mob owner, LivingEntity target) {
        return target != owner && target.level() == owner.level() && target.isAlive() && !owner.isAlliedTo(target)
                && throwRope(owner, true, target);
    }

    private static boolean throwRope(LivingEntity user, boolean bindMode, @Nullable LivingEntity target) {
        if (!(user.level() instanceof ServerLevel level) || !user.isAlive()
                || level.getEntity(user.getUUID()) != user
                || !LonesomeMeAddon.ownsStand(user)) return false;
        LonesomeRopeEntity old = getRopeOf(user);
        LonesomeRopeEntity rope = new LonesomeRopeEntity(user);
        rope.bindMode = bindMode;
        Vec3 look = target == null ? user.getLookAngle() : target.getBoundingBox().getCenter().subtract(rope.position());
        rope.shoot(look.x, look.y, look.z, (float) LonesomeMeAddon.throwVelocity(), target == null ? 0.5F : 0.0F);
        if (target == null) {
            Vec3 motion = TimeFlowMotion.velocityInVanillaUnits(user);
            rope.setDeltaMovement(rope.getDeltaMovement().add(motion.x, user.onGround() ? 0 : motion.y, motion.z));
        }
        if (!level.addFreshEntity(rope)) return false;
        user.getPersistentData().putUUID(ACTIVE_ROPE, rope.getUUID());
        if (old != null) old.discard();
        level.playSound(null, user.getX(), user.getY(), user.getZ(), SoundEvents.FISHING_BOBBER_THROW,
                SoundSource.PLAYERS, 1.0F, 0.6F);
        return true;
    }

    @Nullable
    public static LonesomeRopeEntity getRopeOf(LivingEntity user) {
        if (user.level() instanceof ServerLevel level) {
            CompoundTag data = user.getPersistentData();
            return data.hasUUID(ACTIVE_ROPE) && level.getEntity(data.getUUID(ACTIVE_ROPE)) instanceof LonesomeRopeEntity rope
                    && rope.hasActiveOwner(user) ? rope : null;
        }
        double range = 2.0 * LonesomeMeAddon.totalRopeLength(user) + 8.0;
        return user.level().getEntitiesOfClass(LonesomeRopeEntity.class, user.getBoundingBox().inflate(range),
                rope -> rope.isAlive() && rope.getOwner() == user).stream()
                .min(Comparator.comparingDouble(rope -> rope.distanceToSqr(user))).orElse(null);
    }

    @Nullable
    public static LonesomeRopeEntity getAttachedRope(LivingEntity user) {
        LonesomeRopeEntity rope = getRopeOf(user);
        return rope != null && rope.isAttached() ? rope : null;
    }

    @Override
    @Nullable
    public LivingEntity getOwner() {
        UUID ownerId = entityData.get(ROPE_OWNER).orElse(null);
        if (ownerId == null) return null;
        if (level() instanceof ServerLevel level) {
            return level.getEntity(ownerId) instanceof LivingEntity owner ? owner : null;
        }
        return level().getEntity(this.ownerId) instanceof LivingEntity owner
                && owner.isAlive() && owner.getUUID().equals(ownerId) ? owner : null;
    }

    boolean hasActiveOwner(@Nullable LivingEntity user) {
        if (user == null || user.level() != level() || !user.isAlive() || !isAlive()
                || getOwner() != user
                || !LonesomeMeAddon.ownsStand(user)) return false;
        CompoundTag data = user.getPersistentData();
        return data.hasUUID(ACTIVE_ROPE) && getUUID().equals(data.getUUID(ACTIVE_ROPE));
    }

    public State getRopeState() {
        return STATES[entityData.get(STATE)];
    }

    public float getDeployedLength() {
        return entityData.get(DEPLOYED);
    }

    public Vec3 getStartPos(float partialTick) {
        LivingEntity owner = getOwner();
        return owner == null ? getEndPos(partialTick) : getPos(owner, partialTick,
                Mth.rotLerp(partialTick, owner.yRotO, owner.getYRot()),
                Mth.lerp(partialTick, owner.xRotO, owner.getXRot()));
    }

    public Vec3 getEndPos(float partialTick) {
        return getPosition(partialTick);
    }

    // A hook in a wall is in the wall's own block, where it is dark, and the whole rope is drawn in the light of its hook.
    @Override
    public Vec3 getLightProbePosition(float partialTick) {
        return RopeCurve.clearOf(level(), super.getLightProbePosition(partialTick), LIGHT_MARGIN_BLOCKS);
    }

    public double getRopeLength() {
        return getStartPos(1.0F).distanceTo(position());
    }

    /** How the rope hangs, on both sides; null before its first tick, and on the server for a rope no body could travel along. */
    @Nullable
    public RopeCurve getCurve() {
        return curve;
    }

    /** Whether it is drawn out straight whatever its length: while it flies or is reeled in. Both sides. */
    public boolean isPulledStraight() {
        return getRopeState() == State.FLYING || isRetracting();
    }

    /** Where the rope lies now, from the hand to the hook: both ends alone while it is straight. Both sides. */
    public Vec3[] getLine() {
        return getLine(1.0F);
    }

    /** {@link #getLine()} between the last tick (0) and this one (1), as it is drawn. */
    public Vec3[] getLine(float partialTick) {
        Vec3 hand = getStartPos(partialTick);
        Vec3 end = getEndPos(partialTick);
        if (curve == null || curve.isStraight() || isPulledStraight()) return new Vec3[] {hand, end};
        int tail = curve.nodes() - 1;
        Vec3[] line = new Vec3[tail + 1];
        for (int i = 1; i < tail; i++) {
            line[i] = curve.node(tail - i, partialTick);
        }
        line[0] = hand;
        line[tail] = end;
        return line;
    }

    public boolean isAttached() {
        return getBlockPosAttachedTo().isPresent() || getEntityAttachedTo() != null;
    }

    public boolean isRetracting() {
        return getRopeState() == State.RETRACTING;
    }

    public Optional<BlockPos> getBlockPosAttachedTo() {
        if (getRopeState() != State.ATTACHED_BLOCK) return Optional.empty();
        return entityData.get(ATTACHED_BLOCK).filter(pos -> !(level() instanceof ServerLevel) || isSolidAnchor(pos));
    }

    public Direction getAttachFace() {
        return entityData.get(ATTACH_FACE);
    }

    @Nullable
    public LivingEntity getEntityAttachedTo() {
        if (getRopeState() != State.ATTACHED_ENTITY) return null;
        UUID id = entityData.get(ATTACHED_UUID).orElse(null);
        if (id == null) return null;
        Entity target = level() instanceof ServerLevel server ? server.getEntity(id) : level().getEntity(entityData.get(ATTACHED_ID));
        return target instanceof LivingEntity living && living.isAlive() && living.level() == level()
                && living.getUUID().equals(id) ? living : null;
    }

    public boolean bindAttachedTarget() {
        LivingEntity owner = getOwner();
        LivingEntity target = getEntityAttachedTo();
        return !level().isClientSide() && target != null && hasActiveOwner(owner)
                && RopeBindEffect.bind(owner, this, target);
    }

    public boolean pullCreatureTarget() {
        LivingEntity target = getEntityAttachedTo();
        if (!(level() instanceof ServerLevel) || !(getOwner() instanceof Mob owner)
                || target == null || !RopeBindEffect.isBoundTo(target, this)) {
            return false;
        }
        Vec3 before = target.position();
        Vec3 toward = owner.position().subtract(before);
        double distance = toward.length();
        if (distance <= 1.0D) {
            return false;
        }
        target.move(MoverType.SELF, toward.scale(Math.min(1.0D, distance - 1.0D) / distance));
        target.hurtMarked = true;
        return !target.position().equals(before);
    }

    public boolean startReeling() {
        if (level().isClientSide() || isRetracting() || !hasActiveOwner(getOwner())) return false;
        clearAnchor();
        setState(State.RETRACTING);
        playSound(SoundEvents.LEASH_KNOT_BREAK, 1.0F, 1.2F);
        return true;
    }

    @Override
    public void tick() {
        if (level() instanceof ServerLevel) {
            LivingEntity owner = getOwner();
            if (owner == null) {
                // A restored rope is inert until its owner resolves in this level. A copy King Crimson's Epitaph room ticks
                // (EntitySimulations) whose owner is not in the room waits as long as the room lasts: its removal would be
                // replayed on the real rope.
                if (entityData.get(ROPE_OWNER).isEmpty()
                        || ++unresolvedOwnerTicks > OWNER_LOAD_GRACE && !EntitySimulations.isSimulated(this)) discard();
                return;
            }
            if (!hasActiveOwner(owner)) {
                discard();
                return;
            }
            unresolvedOwnerTicks = 0;
            State state = getRopeState();
            LivingEntity attached = getEntityAttachedTo();
            if (state == State.ATTACHED_BLOCK && getBlockPosAttachedTo().isEmpty()
                    || state == State.ATTACHED_ENTITY && attached == null) {
                clearAnchor();
                setState(State.DROPPED);
            }
            else if (attached != null) {
                if (owner instanceof Mob mob && mob.getTarget() != attached) {
                    startReeling();
                }
                else {
                    entityData.set(ATTACHED_ID, attached.getId());
                }
            }
        }
        super.tick();
        LivingEntity owner = isAlive() ? getOwner() : null;
        if (owner != null && !level().isClientSide()) updateTension(owner);
        updateCurve(owner);
    }

    // The server asks for the curve only when a body or an arm goes along the rope: that takes a hook, and a creature only
    // dodges. An arm still comes back along a rope whose hook is gone.
    private void updateCurve(@Nullable LivingEntity owner) {
        State state = getRopeState();
        if (owner == null || !isAlive() || !level().isClientSide()
                && (owner instanceof Mob || state != State.ATTACHED_BLOCK && state != State.ATTACHED_ENTITY
                        && RopeArmEntity.getArmOf(owner) == null)) {
            curve = null;
            return;
        }
        if (curve == null) curve = new RopeCurve();
        curve.tick(level(), getEndPos(1.0F), getStartPos(1.0F), getDeployedLength(), isPulledStraight());
    }

    private void updateTension(LivingEntity owner) {
        double capacity = LonesomeMeAddon.totalRopeLength(owner);
        Vec3 hand = getStartPos(1.0F);
        Vec3 fromHand = position().subtract(hand);
        double distance = fromHand.length();
        State state = getRopeState();
        boolean fixedLength = state == State.FLYING || state == State.RETRACTING;
        entityData.set(DEPLOYED, (float) Mth.clamp(fixedLength ? distance : Math.max(distance, getDeployedLength()), 0, capacity));

        switch (state) {
            case FLYING, DROPPED, LYING -> {
                if (distance > capacity || state == State.FLYING && distance >= capacity) {
                    setPos(hand.add(fromHand.scale(capacity / distance)));
                    if (state != State.DROPPED) setState(State.DROPPED);
                }
            }
            case ATTACHED_BLOCK, ATTACHED_ENTITY -> {
                if (distance > capacity) {
                    Vec3 towardAnchor = position().subtract(owner.position()).normalize();
                    Vec3 movement = owner.getDeltaMovement();
                    double correction = Math.max(0, -movement.dot(towardAnchor)) + Math.min(0.4, (distance - capacity) * 0.25);
                    owner.setDeltaMovement(movement.add(towardAnchor.scale(correction)));
                    owner.hurtMarked = true;
                }
            }
            case RETRACTING -> {
                if (distance < 1.2) discard();
            }
        }
    }

    @Override
    protected void moveProjectile() {
        switch (getRopeState()) {
            case FLYING, DROPPED -> super.moveProjectile();
            case ATTACHED_ENTITY -> {
                LivingEntity target = getEntityAttachedTo();
                if (target != null) setPos(target.getX(), target.getY(0.5), target.getZ());
            }
            case RETRACTING -> {
                if (getOwner() != null) {
                    Vec3 towardHand = getStartPos(1.0F).subtract(position());
                    setPos(position().add(towardHand.normalize().scale(Math.min(towardHand.length(), LonesomeMeAddon.reelSpeed()))));
                }
            }
            case ATTACHED_BLOCK, LYING -> {}
        }
    }

    @Override
    protected HitResult[] rayTrace() {
        State state = getRopeState();
        if (state == State.DROPPED) return super.rayTrace();
        if (state != State.FLYING) return new HitResult[0];
        Vec3 movement = getDeltaMovement();
        Vec3 offset = position().subtract(getStartPos(1.0F));
        double capacitySq = Mth.square(LonesomeMeAddon.totalRopeLength(getOwner()));
        double startSq = offset.lengthSqr();
        if (startSq >= capacitySq) return new HitResult[0];
        if (offset.add(movement).lengthSqr() <= capacitySq) return super.rayTrace();

        // Match the native sweep up to the exact point where the line runs out.
        double a = movement.lengthSqr();
        double b = offset.dot(movement);
        double fraction = (-b + Math.sqrt(b * b + a * (capacitySq - startSq))) / a;
        Vec3 clipped = movement.scale(Mth.clamp(fraction, 0, 1));
        Vec3 start = position();
        BlockHitResult block = level().clip(new ClipContext(start, start.add(clipped), ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE, this));
        EntityHitResult entity = ProjectileUtil.getEntityHitResult(level(), this, start, block.getLocation(),
                getBoundingBox().expandTowards(clipped).inflate(1), this::canHitEntity);
        return new HitResult[]{entity != null ? entity : block};
    }

    @Override
    protected boolean canHitEntity(Entity entity) {
        return getRopeState() == State.FLYING && entity instanceof LivingEntity && entity != getOwner() && super.canHitEntity(entity);
    }

    @Override
    protected void onHitEntity(EntityHitResult hit) {
        if (level().isClientSide() || getRopeState() != State.FLYING || !canHitEntity(hit.getEntity())) return;
        LivingEntity target = (LivingEntity) hit.getEntity();
        if (!target.isAlive() || !hasActiveOwner(getOwner())) return;
        entityData.set(ATTACHED_UUID, Optional.of(target.getUUID()));
        entityData.set(ATTACHED_ID, target.getId());
        setState(State.ATTACHED_ENTITY);
        playSound(SoundEvents.LEASH_KNOT_PLACE, 1.0F, 1.0F);
        if (bindMode) bindAttachedTarget();
    }

    @Override
    protected void afterBlockHit(BlockHitResult hit, boolean blockDestroyed) {
        if (blockDestroyed || !isSolidAnchor(hit.getBlockPos()) || !hasActiveOwner(getOwner())) return;
        if (getRopeState() == State.FLYING) {
            entityData.set(ATTACHED_BLOCK, Optional.of(hit.getBlockPos().immutable()));
            entityData.set(ATTACH_FACE, hit.getDirection());
            setPos(hit.getLocation());
            setState(State.ATTACHED_BLOCK);
            playSound(SoundEvents.LEASH_KNOT_PLACE, 1.0F, 1.0F);
        }
        else if (getRopeState() == State.DROPPED) {
            setPos(hit.getLocation().add(Vec3.atLowerCornerOf(hit.getDirection().getNormal()).scale(0.05)));
            setState(State.LYING);
            playSound(SoundEvents.WOOL_FALL, 0.8F, 1.0F);
        }
    }

    private boolean isSolidAnchor(BlockPos pos) {
        return level().hasChunkAt(pos) && !level().getBlockState(pos).getCollisionShape(level(), pos).isEmpty();
    }

    private void clearAnchor() {
        entityData.set(ATTACHED_BLOCK, Optional.empty());
        entityData.set(ATTACHED_UUID, Optional.empty());
        entityData.set(ATTACHED_ID, -1);
        entityData.set(ATTACH_FACE, Direction.UP);
    }

    private void setState(State state) {
        entityData.set(STATE, state.ordinal());
        setNoGravity(state != State.FLYING && state != State.DROPPED);
        setDeltaMovement(Vec3.ZERO);
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        if (!level().isClientSide() && source.is(DamageTypeTags.IS_EXPLOSION)
                && hasActiveOwner(getOwner()) && isAttached()) {
            playSound(SoundEvents.LEASH_KNOT_BREAK, 1.0F, 1.0F);
            discard();
            return true;
        }
        return false;
    }

    @Override
    public void remove(RemovalReason reason) {
        if (level() instanceof ServerLevel && reason.shouldDestroy()) {
            LivingEntity owner = getOwner();
            if (owner != null) {
                CompoundTag data = owner.getPersistentData();
                if (data.hasUUID(ACTIVE_ROPE) && getUUID().equals(data.getUUID(ACTIVE_ROPE))) data.remove(ACTIVE_ROPE);
            }
        }
        super.remove(reason);
    }

    @Override protected void breakProjectile(TargetType type, @Nullable HitResult hit) {}
    @Override protected boolean constVelocity() { return false; }
    @Override protected boolean hasGravity() { return true; }
    @Override protected Vec3 getOwnerRelativeOffset() { return HAND_OFFSET; }
    @Override protected float getBaseDamage() { return 0; }
    @Override protected float getMaxHardnessBreakable() { return -1; }
    @Override public boolean standDamage() { return false; }
    @Override public boolean isPickable() { return false; }
    @Override public int ticksLifespan() { return Integer.MAX_VALUE; }
    @Override public boolean shouldRenderAtSqrDistance(double distance) { return distance < 36_864.0; }

    @Override
    public AABB getBoundingBoxForCulling() {
        Vec3 hand = getStartPos(1.0F);
        return new AABB(hand, position()).inflate(2.0 + 0.6 * Math.max(0, getDeployedLength() - hand.distanceTo(position())));
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(STATE, State.FLYING.ordinal());
        builder.define(DEPLOYED, 0F);
        builder.define(ROPE_OWNER, Optional.empty());
        builder.define(ATTACHED_BLOCK, Optional.empty());
        builder.define(ATTACH_FACE, Direction.UP);
        builder.define(ATTACHED_UUID, Optional.empty());
        builder.define(ATTACHED_ID, -1);
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putInt("RopeState", getRopeState().ordinal());
        tag.putFloat("Deployed", getDeployedLength());
        tag.putInt("AttachFace", getAttachFace().get3DDataValue());
        tag.putBoolean("BindMode", bindMode);
        entityData.get(ROPE_OWNER).ifPresent(id -> tag.putUUID("RopeOwner", id));
        entityData.get(ATTACHED_UUID).ifPresent(id -> tag.putUUID("AttachedEntity", id));
        entityData.get(ATTACHED_BLOCK).ifPresent(pos -> tag.putLong("AttachedBlock", pos.asLong()));
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        int stateIndex = tag.getInt("RopeState");
        State state = stateIndex >= 0 && stateIndex < STATES.length ? STATES[stateIndex] : State.DROPPED;
        clearAnchor();
        entityData.set(STATE, state.ordinal());
        setNoGravity(state != State.FLYING && state != State.DROPPED);
        float length = tag.getFloat("Deployed");
        entityData.set(DEPLOYED, Float.isFinite(length) ? Math.max(length, 0F) : 0F);
        bindMode = tag.getBoolean("BindMode");
        entityData.set(ROPE_OWNER, tag.hasUUID("RopeOwner") ? Optional.of(tag.getUUID("RopeOwner")) : Optional.empty());
        if (state == State.ATTACHED_BLOCK && tag.contains("AttachedBlock", Tag.TAG_LONG)) {
            entityData.set(ATTACHED_BLOCK, Optional.of(BlockPos.of(tag.getLong("AttachedBlock"))));
            entityData.set(ATTACH_FACE, Direction.from3DDataValue(tag.getInt("AttachFace")));
        }
        else if (state == State.ATTACHED_ENTITY && tag.hasUUID("AttachedEntity")) {
            entityData.set(ATTACHED_UUID, Optional.of(tag.getUUID("AttachedEntity")));
        }
    }
}
