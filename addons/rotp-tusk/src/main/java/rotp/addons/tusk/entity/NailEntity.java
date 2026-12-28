package rotp.addons.tusk.entity;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntArrayTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import rotp.addons.tusk.TuskAddon;
import rotp.addons.tusk.TuskConfig;
import rotp.addons.tusk.ability.Act2Nails;
import rotp.addons.tusk.ability.Act4Nails;
import rotp.addons.tusk.ability.TuskShockwave;
import rotp.addons.tusk.compat.TuskGoldenSpin;
import rotp.addons.tusk.compat.TuskSpinApi;
import rotp.addons.tusk.overwrite.BarrageSeals;
import rotp.addons.tusk.time.TuskTimeStop;
import rotp.addons.tusk.util.Act4AutoTargets;
import rotp.addons.tusk.util.ExecutionDeathLock;
import rotp.addons.tusk.util.ExecutionShot;
import rotp.addons.tusk.util.TuskMultipartTargets;
import rotp.addons.tusk.util.TuskParticleEmitter;
import rotp.core.api.entity.TargetContacts;
import rotp.core.api.interplay.Element;
import rotp.core.api.interplay.Interplay;
import rotp.core.api.stand.StandUserSize;
import rotp.core.customobjects.DamageSourceModified;
import rotp.core.customobjects.entity_projectile.ModdedProjectileEntity;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.subsystems.target.ActionTarget.TargetType;

public final class NailEntity extends ModdedProjectileEntity {
    private static final EntityDataAccessor<Integer> ACT =
            SynchedEntityData.defineId(NailEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Boolean> GUARD_BREAK =
            SynchedEntityData.defineId(NailEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Boolean> POINT_SHOT =
            SynchedEntityData.defineId(NailEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Boolean> GOLDEN =
            SynchedEntityData.defineId(NailEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Float> CHARGE_FRACTION =
            SynchedEntityData.defineId(NailEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Integer> SPIN_CHARGE =
            SynchedEntityData.defineId(NailEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Boolean> INFINITE =
            SynchedEntityData.defineId(NailEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Integer> HOMING_TARGET =
            SynchedEntityData.defineId(NailEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Boolean> TIME_STOP_SLOW =
            SynchedEntityData.defineId(NailEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Boolean> MOUNTED_CONDUIT =
            SynchedEntityData.defineId(NailEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Boolean> EXECUTION_NAIL =
            SynchedEntityData.defineId(NailEntity.class, EntityDataSerializers.BOOLEAN);
    private static final double HIT_PADDING = 0.45;
    private static final double HOMING_SEARCH_RANGE = 32.0;
    private static final double HOMING_SEARCH_COS = Math.cos(Math.toRadians(30.0));
    private static final double HOMING_TURN_COS = Math.cos(Math.toRadians(15.0));
    private static final double HOMING_TURN_SIN = Math.sin(Math.toRadians(15.0));
    private static final int INFINITE_LIFESPAN = 1200;

    private final List<Vec3> trail = new ArrayList<>();
    private final Set<UUID> piercedTargets = new HashSet<>();
    private UUID homingTarget;
    private Entity homingPart;
    private Entity impactContact;
    private boolean executionSpinEligible;
    // A fully charged ordinary nail also has GOLDEN, but carries no mounted Spin.
    private boolean carrierGolden;
    private boolean blockBarrage;

    public NailEntity(EntityType<? extends NailEntity> type, Level level) {
        super(type, level);
        TuskTimeStop.trackSlowFlag(this, slow -> entityData.set(TIME_STOP_SLOW, slow));
    }

    public NailEntity(LivingEntity shooter, Level level) {
        super(TuskAddon.NAIL_ENTITY.get(), shooter, level);
        entityData.set(ACT, TuskAddon.act(shooter));
        TuskTimeStop.trackSlowFlag(this, slow -> entityData.set(TIME_STOP_SLOW, slow));
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(ACT, TuskAddon.ACT_1);
        builder.define(GUARD_BREAK, false);
        builder.define(POINT_SHOT, false);
        builder.define(GOLDEN, false);
        builder.define(CHARGE_FRACTION, 0.0F);
        builder.define(SPIN_CHARGE, 0);
        builder.define(INFINITE, false);
        builder.define(HOMING_TARGET, -1);
        builder.define(TIME_STOP_SLOW, false);
        builder.define(MOUNTED_CONDUIT, false);
        builder.define(EXECUTION_NAIL, false);
    }

    public int getAct() {
        return entityData.get(ACT);
    }

    @Override
    public void shoot(double x, double y, double z, float velocity, float inaccuracy) {
        super.shoot(x, y, z, velocity, inaccuracy);
        if (getAct() >= TuskAddon.ACT_2) {
            addTag(TuskSpinApi.SPIN_NAIL_TAG);
            if (!level().isClientSide()) {
                LivingEntity owner = getOwner();
                int strength = isInfiniteNail() ? 3 : isGolden() || carrierGolden ? 2 : 1;
                Interplay.charge(this, Element.SPIN, strength, ticksLifespan(),
                        owner != null ? owner.getUUID() : getUUID());
            }
        }
        if (carrierGolden) {
            addTag(TuskSpinApi.GOLDEN_SPIN_TAG);
        }
    }

    public boolean isPointShot() {
        return entityData.get(POINT_SHOT);
    }

    public void setPointShot(boolean pointShot) {
        entityData.set(POINT_SHOT, pointShot);
    }

    public void setGuardBreak(boolean guardBreak) {
        entityData.set(GUARD_BREAK, guardBreak);
    }

    public boolean isGolden() {
        return entityData.get(GOLDEN);
    }

    public void setGolden(boolean golden) {
        setChargeFraction(golden ? 1.0F : 0.0F);
    }

    public float getChargeFraction() {
        return entityData.get(CHARGE_FRACTION);
    }

    public void setChargeTicks(int ticks) {
        setChargeFraction((float) Math.clamp(ticks, 0, Act2Nails.FULL_CHARGE) / Act2Nails.FULL_CHARGE);
    }

    private void setChargeFraction(float fraction) {
        float value = Float.isFinite(fraction) ? Math.clamp(fraction, 0.0F, 1.0F) : 0.0F;
        entityData.set(CHARGE_FRACTION, value);
        entityData.set(GOLDEN, value >= 1.0F);
    }

    public int getSpinCharge() {
        return entityData.get(SPIN_CHARGE);
    }

    public void setSpinCharge(int spinCharge) {
        entityData.set(SPIN_CHARGE, Math.max(0, spinCharge));
    }

    public boolean isInfiniteNail() {
        return entityData.get(INFINITE);
    }

    public void setBlockBarrage(boolean blockBarrage) {
        this.blockBarrage = blockBarrage;
    }

    public boolean hasBlockBarrageTrigger() {
        return getAct() == TuskAddon.ACT_4 && blockBarrage && carrierGolden && isInfiniteNail();
    }

    public boolean carrierGolden() {
        return carrierGolden;
    }

    public void setInfiniteNail(boolean active) {
        LivingEntity owner = getOwner();
        setInfiniteNail(active, owner != null && TuskGoldenSpin.active(owner));
    }

    /** {@code golden}: the shot carries the Perfect Golden Spin and homes in on its target. */
    public void setInfiniteNail(boolean active, boolean golden) {
        setInfiniteNail(active, golden, null);
    }

    /** {@code eye}: where the shooter aims from, or null for the shooter's eyes. */
    public void setInfiniteNail(boolean active, boolean golden, Vec3 eye) {
        setInfiniteNail(active, golden, eye, null);
    }

    public void prepareExecution(boolean spinEligible, ExecutionShot.Aim aim) {
        setExecutionNail(true, spinEligible);
        setInfiniteNail(true, spinEligible, aim.eye(), aim);
    }

    private void setInfiniteNail(boolean active, boolean golden, Vec3 eye, ExecutionShot.Aim execution) {
        if (active == isInfiniteNail()) {
            return;
        }
        entityData.set(INFINITE, active);
        carrierGolden = active && golden;
        if (level() instanceof ServerLevel) {
            LivingEntity owner = getOwner();
            if (carrierGolden && owner != null) {
                ExecutionShot.Aim aim = execution != null ? execution
                        : ExecutionShot.directAim(owner, eye != null ? eye : owner.getEyePosition());
                setHomingTarget(aim.target() != null ? aim.target() : nearestHomingTarget(owner, aim.eye()));
                if (aim.contact() != aim.target()) {
                    homingPart = aim.contact();
                }
            } else {
                setHomingTarget(null);
            }
        }
    }

    public int getHomingTargetId() {
        int id = entityData.get(HOMING_TARGET);
        // Stopped time checks the lock before the first steering tick can sync a reloaded target.
        if (id < 0 && isExecutionNail() && homingTarget != null && level() instanceof ServerLevel server
                && server.getEntity(homingTarget) instanceof LivingEntity target) {
            LivingEntity owner = getOwner();
            if (owner != null && validHomingTarget(owner, target)) {
                return target.getId();
            }
        }
        return id;
    }

    public boolean tracks(LivingEntity target) {
        return target.getUUID().equals(homingTarget);
    }

    private void setHomingTarget(LivingEntity target) {
        homingPart = null;
        homingTarget = target != null ? target.getUUID() : null;
        entityData.set(HOMING_TARGET, target != null ? target.getId() : -1);
    }

    private LivingEntity nearestHomingTarget(LivingEntity owner, Vec3 eye) {
        Vec3 look = owner.getLookAngle().normalize();
        LivingEntity nearest = null;
        double range = HOMING_SEARCH_RANGE * StandUserSize.stand(owner).rangeScale();
        double closest = range * range;
        for (LivingEntity candidate : TuskMultipartTargets.livingIn(level(),
                new AABB(eye, eye).inflate(range), target -> validHomingTarget(owner, target))) {
            Vec3 center = candidate.getBoundingBox().getCenter();
            Vec3 direction = center.subtract(eye);
            double distance = direction.lengthSqr();
            if (distance <= closest && direction.normalize().dot(look) >= HOMING_SEARCH_COS
                    && SurfacePath.clear(level(), eye, center)) {
                nearest = candidate;
                closest = distance;
            }
        }
        return nearest;
    }

    private boolean validHomingTarget(LivingEntity owner, LivingEntity target) {
        return target != owner && target.isAlive() && !target.isRemoved() && !target.isSpectator()
                && target.level() == level() && (!(target instanceof StandEntity stand) || stand.getUser() != owner)
                && !Act4AutoTargets.protectedTeam(owner, target);
    }

    private void steerTowardTarget(ServerLevel server) {
        LivingEntity owner = getOwner();
        Entity entity = server.getEntity(homingTarget);
        if (owner == null || !(entity instanceof LivingEntity target) || !validHomingTarget(owner, target)) {
            setHomingTarget(null);
            return;
        }
        if (entityData.get(HOMING_TARGET) != target.getId()) {
            entityData.set(HOMING_TARGET, target.getId());
        }

        if (homingPart != null && (homingPart.isRemoved() || homingPart.level() != server || !homingPart.isPickable()
                || TargetContacts.owner(homingPart) != target)) {
            setHomingTarget(null);
            return;
        }
        Entity aim = homingPart != null ? homingPart : target;
        Vec3 movement = getDeltaMovement();
        Vec3 desired = aim.getBoundingBox().getCenter().subtract(position()).normalize();
        double speed = movement.length();
        if (speed < 1.0E-4 || desired.lengthSqr() < 1.0E-8) {
            return;
        }

        Vec3 forward = movement.scale(1.0 / speed);
        double alignment = Mth.clamp(forward.dot(desired), -1.0, 1.0);
        if (alignment >= HOMING_TURN_COS) {
            setDeltaMovement(desired.scale(speed));
        } else {
            Vec3 tangent = desired.subtract(forward.scale(alignment));
            if (tangent.lengthSqr() < 1.0E-8) {
                Vec3 axis = Math.abs(forward.y) < 0.9 ? new Vec3(0.0, 1.0, 0.0) : new Vec3(1.0, 0.0, 0.0);
                tangent = forward.cross(axis);
            }
            setDeltaMovement(forward.scale(HOMING_TURN_COS * speed)
                    .add(tangent.normalize().scale(HOMING_TURN_SIN * speed)));
        }
        rotateTowardsMovement(1.0F);
        hasImpulse = true;
    }

    public boolean isMountedConduit() {
        return entityData.get(MOUNTED_CONDUIT);
    }

    public void setMountedConduit(boolean active) {
        entityData.set(MOUNTED_CONDUIT, active);
    }

    @Override
    public boolean shouldBeSaved() {
        return !isMountedConduit() && super.shouldBeSaved();
    }

    public boolean isExecutionNail() {
        return entityData.get(EXECUTION_NAIL);
    }

    public void setExecutionNail(boolean active, boolean spinEligible) {
        entityData.set(EXECUTION_NAIL, active);
        executionSpinEligible = active && spinEligible;
    }

    public boolean executionSpinEligible() {
        return executionSpinEligible;
    }

    public boolean timeStopSlow() {
        return entityData.get(TIME_STOP_SLOW);
    }

    public List<Vec3> getTrail() {
        return trail;
    }

    @Override
    public boolean isPickable() {
        return false;
    }

    @Override
    public float getPickRadius() {
        return 0.0F;
    }

    public boolean piercesEntities() {
        return getAct() != TuskAddon.ACT_1 && !isInfiniteNail() && !isMountedConduit();
    }

    @Override
    protected boolean canHitEntity(Entity contact) {
        Entity target = TargetContacts.owner(contact);
        if (protectedAlly(target)) {
            return false;
        }
        LivingEntity owner = getOwner();
        if (getAct() != TuskAddon.ACT_1 && owner != null) {
            if (target == owner || target instanceof StandEntity stand && stand.getUser() == owner) {
                return false;
            }
            for (Entity mount = owner.getVehicle(); mount != null; mount = mount.getVehicle()) {
                if (target == mount) {
                    return false;
                }
            }
        }

        return (!(target instanceof HoleBodyEntity body) || body.owner() != owner)
                && (!piercesEntities() || !piercedTargets.contains(target.getUUID()))
                && super.canHitEntity(contact);
    }

    @Override
    protected HitResult[] rayTrace() {
        if (isMountedConduit()) {
            return new HitResult[0];
        }
        if (getAct() == TuskAddon.ACT_1) {
            return super.rayTrace();
        }

        Vec3 start = position();
        Vec3 end = start.add(getDeltaMovement());
        BlockHitResult block = level().clip(new ClipContext(start, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this));
        boolean hitBlock = block.getType() == HitResult.Type.BLOCK;
        Vec3 limit = hitBlock ? block.getLocation() : end;
        double limitDistance = start.distanceToSqr(limit);
        List<HitResult> hits = new ArrayList<>();
        AABB search = getBoundingBox().expandTowards(limit.subtract(start)).inflate(1.0);
        for (Entity target : TargetContacts.candidates(level(), this, search, this::canHitEntity)) {
            AABB box = target.getBoundingBox().inflate(HIT_PADDING);
            Vec3 hit = box.contains(start) ? start : box.clip(start, limit).orElse(null);
            if (hit != null && (!hitBlock || start.distanceToSqr(hit) < limitDistance)) {
                hits.add(new EntityHitResult(target, hit));
            }
        }

        hits.sort(Comparator.comparingDouble(hit -> start.distanceToSqr(hit.getLocation())));
        if (hitBlock) {
            hits.add(block);
        }
        if (!piercesEntities() && !hits.isEmpty()) {
            return new HitResult[] { hits.getFirst() };
        }
        return hits.toArray(HitResult[]::new);
    }

    @Override
    protected void onHitEntity(EntityHitResult hit) {
        Entity target = TargetContacts.owner(hit.getEntity());
        if (protectedAlly(target) || piercesEntities() && !piercedTargets.add(target.getUUID())) {
            return;
        }
        // The core reports the body to afterEntityHit. The nail ride attaches to the part actually struck.
        Entity previous = impactContact;
        impactContact = hit.getEntity();
        try {
            super.onHitEntity(hit);
        } finally {
            impactContact = previous;
        }
    }

    // With friendly fire off, a nail passes the owner's teammates, their Stands and hole bodies without a hit (0.8.1).
    private boolean protectedAlly(Entity target) {
        LivingEntity owner = getOwner();
        return owner != null && (target instanceof StandEntity || target instanceof Player || target instanceof HoleBodyEntity)
                && Act4AutoTargets.protectedTeam(owner, target);
    }

    @Override
    protected void afterEntityHit(EntityHitResult hit, boolean hurt) {
        if (hurt && isInfiniteNail() && getAct() == TuskAddon.ACT_4) {
            LivingEntity owner = getOwner();
            if (owner != null) {
                Entity contact = impactContact != null ? impactContact : hit.getEntity();
                if (isExecutionNail()) {
                    TuskEntity stand = Act4Nails.stand(owner);
                    if (stand != null && !stand.beginNailImpact(this, contact, false)) {
                        LivingEntity victim = TuskMultipartTargets.living(hit.getEntity());
                        if (victim != null) {
                            ExecutionDeathLock.release(victim, stand);
                        }
                    }
                } else {
                    Act4Nails.impact(owner, this, contact);
                }
            }
        }
    }

    @Override
    protected void breakProjectile(TargetType type, HitResult hit) {
        if (type != TargetType.ENTITY || !piercesEntities()) {
            super.breakProjectile(type, hit);
        }
    }

    @Override
    protected float getBaseDamage() {
        int act = getAct();
        float damage = act == TuskAddon.ACT_1 ? 3.0F : 5.0F * (1.0F + getChargeFraction());
        return (float) (damage * TuskConfig.damage(act)) + getSpinCharge();
    }

    @Override
    protected DamageSource getDamageSource(LivingEntity owner) {
        DamageSource source = super.getDamageSource(owner);
        if (getAct() != TuskAddon.ACT_1 && owner != null) {
            ((DamageSourceModified) source).jojo_ripples$setStandPower(StandPower.get(owner));
        }
        return source;
    }

    @Override
    protected boolean hurtTarget(Entity contact, LivingEntity owner) {
        Entity target = TargetContacts.owner(contact);
        Vec3 before = target.getDeltaMovement();
        float damage = getDamageAmount();
        if (target instanceof Player || target instanceof HoleBodyEntity body && body.owner() instanceof Player) {
            damage *= getAct() == TuskAddon.ACT_1 ? 0.23333333F : 0.6F;
        }
        LivingEntity victim = isExecutionNail() ? TuskMultipartTargets.living(target) : null;
        TuskEntity stand = victim != null ? Act4Nails.stand(owner) : null;
        boolean held = stand != null && stand.executionCarrier(this);
        if (held) {
            ExecutionDeathLock.acquire(victim, stand);
        }
        boolean hurt = hurtTarget(contact, getDamageSource(owner), isExecutionNail() ? 1.0F : damage);
        if (held && !hurt) {
            ExecutionDeathLock.release(victim, stand);
        }

        if (hurt) {
            if (owner != null && target instanceof LivingEntity living) {
                owner.setLastHurtMob(living);
            }
            if (getAct() != TuskAddon.ACT_1 && !isInfiniteNail() && owner != null) {
                double strength = isGolden() ? 0.045 : 0.03;
                Vec3 horizontal = before.multiply(1.0, 0.0, 1.0);
                if (horizontal.length() < strength) {
                    horizontal = getDeltaMovement().multiply(1.0, 0.0, 1.0).normalize().scale(strength);
                }
                target.setDeltaMovement(horizontal.x, before.y, horizontal.z);
                target.hurtMarked = true;
            }
        } else if (entityData.get(GUARD_BREAK) && target instanceof LivingEntity living && living.isBlocking()) {
            TuskShockwave.disableBlock(living, 60);
        }
        return hurt;
    }

    @Override
    protected void onHitBlock(BlockHitResult hit) {
        if (!(level() instanceof ServerLevel server)) {
            return;
        }
        LivingEntity owner = getOwner();
        int act = getAct();
        if (act != TuskAddon.ACT_1 && owner != null && !isRemoved()) {
            if (hasBlockBarrageTrigger() && !BarrageSeals.blocksBarrage(server, this)) {
                TuskEntity stand = Act4Nails.stand(owner);
                if (stand != null && stand.beginBlockBarrage(this, hit.getBlockPos())) {
                    discard();
                    return;
                }
            }
            NailHoleEntity hole = new NailHoleEntity(owner, hit, isGolden(), getDamageAmount());
            if (act == TuskAddon.ACT_4) {
                hole.setAct4(isInfiniteNail());
                hole.inheritShot(homingTarget, carrierGolden);
                hole.setExecutionNail(isExecutionNail(), executionSpinEligible);
            } else if (act == TuskAddon.ACT_3) {
                hole.setAct3();
            }
            if (SurfacePath.exposed(level(), hole.getSurface()) && server.addFreshEntity(hole)) {
                hole.playSpawnSound();
                if (isInfiniteNail()) {
                    TuskEntity stand = Act4Nails.stand(owner);
                    if (stand != null && stand.carriesNail(this)) {
                        stand.attachNailCarrier(hole);
                    }
                }
            }
        }

        Vec3 position = hit.getLocation();
        server.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, level().getBlockState(hit.getBlockPos())),
                position.x, position.y, position.z, 15, 0.1, 0.02, 0.1, 0.1);
        discard();
    }

    @Override
    public void remove(RemovalReason reason) {
        if (!level().isClientSide() && isInfiniteNail()) {
            if (blockBarrage && reason.shouldDestroy()) {
                BarrageSeals.spent((ServerLevel) level(), getUUID());
            }
            TuskEntity.onNailCarrierRemoved(getOwner(), this);
        }
        super.remove(reason);
    }

    @Override
    protected void moveProjectile() {
        if (isMountedConduit() && tickCount > 3) {
            setDeltaMovement(Vec3.ZERO);
        } else {
            super.moveProjectile();
        }
    }

    @Override
    public int ticksLifespan() {
        if (isMountedConduit()) {
            return 5;
        }
        if (isInfiniteNail()) {
            return INFINITE_LIFESPAN;
        }
        return getAct() == TuskAddon.ACT_1 ? 7 : 100;
    }

    @Override
    protected float getMaxHardnessBreakable() {
        return 0.5F;
    }

    @Override
    protected MovementEmission getMovementEmission() {
        return MovementEmission.NONE;
    }

    @Override
    public boolean standDamage() {
        return true;
    }

    @Override
    protected float knockbackMultiplier() {
        return getAct() != TuskAddon.ACT_1 && !isInfiniteNail() ? 0.0F : super.knockbackMultiplier();
    }

    @Override
    protected double getGravityAcceleration() {
        return 1.5;
    }

    @Override
    public void tick() {
        if (!TuskTimeStop.step(this)) {
            --tickCount;
            return;
        }
        if (homingTarget != null && level() instanceof ServerLevel server) {
            steerTowardTarget(server);
        }
        Vec3 previous = position();
        if (level().isClientSide() && isPointShot() && trail.isEmpty()) {
            trail.add(previous);
        }

        super.tick();
        if (level().isClientSide() && !isRemoved()) {
            Vec3 current = position();
            trail.add(current.add(0.0, isPointShot() ? 0.0 : 0.3, 0.0));
            if (trail.size() > 10) {
                trail.removeFirst();
            }
            if (isInfiniteNail()) {
                int samples = Math.min(8, (int) Math.ceil(previous.distanceTo(current) / 0.22));
                for (int i = 0; i < samples; i++) {
                    Vec3 sample = previous.lerp(current, (i + 0.5) / samples);
                    level().addParticle(TuskAddon.STEEL_SPIN_TRAIL.get(), sample.x, sample.y, sample.z,
                            0.0, getId(), 0.0);
                }
            } else if (getAct() != TuskAddon.ACT_1 && tickCount % 2 == 0 && previous.distanceToSqr(current) > 1.0E-6) {
                Vec3 center = previous.lerp(current, 0.5);
                Vec3 direction = current.subtract(previous);
                SimpleParticleType type = isGolden() ? TuskAddon.GOLDEN_NAIL_RING.get() : TuskAddon.BLUE_NAIL_RING.get();
                Entity previousEmitter = TuskParticleEmitter.begin(this);
                try {
                    level().addParticle(type, center.x, center.y, center.z, direction.x, direction.y, direction.z);
                } finally {
                    TuskParticleEmitter.end(previousEmitter);
                }
            }
        }
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putInt("TuskAct", getAct());
        tag.putBoolean("GuardBreak", entityData.get(GUARD_BREAK));
        tag.putBoolean("PointShot", isPointShot());
        tag.putBoolean("Golden", isGolden());
        tag.putFloat("ChargeFraction", getChargeFraction());
        tag.putInt("SpinCharge", getSpinCharge());
        if (isInfiniteNail()) {
            tag.putBoolean("InfiniteNail", true);
            tag.putBoolean("CarrierGolden", carrierGolden);
            tag.putBoolean("BlockBarrage", blockBarrage);
            tag.putBoolean("ExecutionNail", isExecutionNail());
            tag.putBoolean("ExecutionSpinEligible", executionSpinEligible);
            tag.putInt("FlightTicks", tickCount);
            if (homingTarget != null) {
                tag.putUUID("HomingTarget", homingTarget);
            }
        }

        ListTag pierced = new ListTag();
        for (UUID target : piercedTargets) {
            pierced.add(NbtUtils.createUUID(target));
        }
        tag.put("PiercedTargets", pierced);
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        entityData.set(ACT, Math.clamp(tag.getInt("TuskAct"), TuskAddon.ACT_1, TuskAddon.ACT_4));
        setGuardBreak(tag.getBoolean("GuardBreak"));
        setPointShot(tag.getBoolean("PointShot"));
        setSpinCharge(tag.getInt("SpinCharge"));
        entityData.set(INFINITE, getAct() == TuskAddon.ACT_4 && tag.getBoolean("InfiniteNail"));
        carrierGolden = isInfiniteNail() && tag.getBoolean("CarrierGolden");
        blockBarrage = carrierGolden && tag.getBoolean("BlockBarrage");
        setExecutionNail(isInfiniteNail() && tag.getBoolean("ExecutionNail"), tag.getBoolean("ExecutionSpinEligible"));
        homingPart = null;
        homingTarget = isInfiniteNail() && tag.hasUUID("HomingTarget") ? tag.getUUID("HomingTarget") : null;
        entityData.set(HOMING_TARGET, -1);
        if (isInfiniteNail()) {
            tickCount = Mth.clamp(tag.getInt("FlightTicks"), 0, INFINITE_LIFESPAN);
        }
        if (tag.contains("ChargeFraction")) {
            setChargeFraction(tag.getFloat("ChargeFraction"));
        } else {
            setGolden(tag.getBoolean("Golden"));
        }

        piercedTargets.clear();
        for (Tag target : tag.getList("PiercedTargets", Tag.TAG_INT_ARRAY)) {
            if (target instanceof IntArrayTag ids && ids.getAsIntArray().length == 4) {
                piercedTargets.add(NbtUtils.loadUUID(ids));
            }
        }
        if (getAct() == TuskAddon.ACT_3) {
            setNoGravity(true);
            setPointShot(true);
        }
    }
}
