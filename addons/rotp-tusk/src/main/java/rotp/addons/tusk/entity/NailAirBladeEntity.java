package rotp.addons.tusk.entity;

import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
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
import org.joml.Vector3f;
import rotp.addons.tusk.TuskAddon;
import rotp.addons.tusk.util.Act4AutoTargets;
import rotp.addons.tusk.util.NailAirSlashMotion;
import rotp.core.api.entity.TargetContacts;
import rotp.core.api.stand.StandUserSize;
import rotp.core.customobjects.DamageSourceModified;
import rotp.core.customobjects.entity_projectile.ModdedProjectileEntity;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;

public final class NailAirBladeEntity extends ModdedProjectileEntity {
    private static final EntityDataAccessor<Integer> ACT =
            SynchedEntityData.defineId(NailAirBladeEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Float> DISTANCE =
            SynchedEntityData.defineId(NailAirBladeEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Integer> MODE =
            SynchedEntityData.defineId(NailAirBladeEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> FINGERS =
            SynchedEntityData.defineId(NailAirBladeEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Boolean> CARRY_READY =
            SynchedEntityData.defineId(NailAirBladeEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Vector3f> CARRY_OFFSET =
            SynchedEntityData.defineId(NailAirBladeEntity.class, EntityDataSerializers.VECTOR3);
    private static final EntityDataAccessor<Float> SCALE =
            SynchedEntityData.defineId(NailAirBladeEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> SCRATCH_YAW =
            SynchedEntityData.defineId(NailAirBladeEntity.class, EntityDataSerializers.FLOAT);

    private static final int HAND_BLADE = 0;
    private static final int CHARGED_BLADE = 1;
    private static final int CHARGE_BURST = 2;
    private static final int SCRATCH_SHEET = 3;
    private static final int LEAP_BLADE = 4;
    private static final int LEAP_BURST = 5;

    private int burstTicks;
    private int emitted;
    private Vec3 ownerPosition;
    private Vec3 releaseFacing;

    public NailAirBladeEntity(EntityType<? extends NailAirBladeEntity> type, Level level) {
        super(type, level);
    }

    public NailAirBladeEntity(LivingEntity owner, Level level) {
        super(TuskAddon.NAIL_AIR_BLADE_ENTITY.get(), owner, level);
        entityData.set(ACT, TuskAddon.act(owner));
        ownerPosition = owner.position();
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(ACT, TuskAddon.ACT_1);
        builder.define(DISTANCE, 0.0F);
        builder.define(MODE, HAND_BLADE);
        builder.define(FINGERS, 5);
        builder.define(CARRY_READY, false);
        builder.define(CARRY_OFFSET, new Vector3f());
        builder.define(SCALE, 1.0F);
        builder.define(SCRATCH_YAW, 0.0F);
    }

    public void attachToHand() {
        LivingEntity owner = getOwner();
        if (owner != null) {
            Vec3 offset = position().subtract(ownerPosition == null ? owner.position() : ownerPosition);
            entityData.set(CARRY_OFFSET, new Vector3f((float) offset.x, (float) offset.y, (float) offset.z));
            entityData.set(CARRY_READY, true);
        }
    }

    public boolean chargeBurst() {
        return entityData.get(MODE) == CHARGE_BURST;
    }

    public boolean visualOnly() {
        return entityData.get(MODE) == SCRATCH_SHEET;
    }

    public boolean leapBurst() {
        return entityData.get(MODE) == LEAP_BURST;
    }

    public void setChargeBurst(int count) {
        entityData.set(MODE, CHARGE_BURST);
        entityData.set(FINGERS, Math.clamp(count, 1, 5));
        LivingEntity owner = getOwner();
        releaseFacing = owner == null ? new Vec3(0.0, 0.0, 1.0) : owner.getLookAngle();
        setDeltaMovement(Vec3.ZERO);
    }

    public void setChargedBlade() {
        entityData.set(MODE, CHARGED_BLADE);
        entityData.set(SCALE, 3.0F);
    }

    public void setScratchSheet(float length, float yaw) {
        entityData.set(MODE, SCRATCH_SHEET);
        entityData.set(SCALE, Math.max(1.0F, length));
        entityData.set(SCRATCH_YAW, yaw);
        setDeltaMovement(Vec3.ZERO);
    }

    public float scratchLength() {
        return entityData.get(SCALE);
    }

    public float scratchYaw() {
        return entityData.get(SCRATCH_YAW);
    }

    public float visualScale() {
        return entityData.get(SCALE) * size();
    }

    public float size() {
        return StandUserSize.moveSizeScale(getOwner());
    }

    public void setLeapBlade() {
        entityData.set(MODE, LEAP_BLADE);
    }

    public void setLeapBurst() {
        entityData.set(MODE, LEAP_BURST);
    }

    public double range() {
        return size() * switch (entityData.get(MODE)) {
            case CHARGED_BLADE -> 3.5;
            case SCRATCH_SHEET -> 1.2;
            case LEAP_BLADE -> 3.0;
            default -> NailAirSlashMotion.RANGE;
        };
    }

    public int getAct() {
        return entityData.get(ACT);
    }

    public float distance() {
        return entityData.get(DISTANCE);
    }

    @Override
    public boolean shouldBeSaved() {
        return false;
    }

    @Override
    public boolean isPickable() {
        return false;
    }

    @Override
    public float getPickRadius() {
        return 0.0F;
    }

    @Override
    public boolean canBeDeflected(Entity context) {
        return false;
    }

    @Override
    public int ticksLifespan() {
        return switch (entityData.get(MODE)) {
            case LEAP_BURST -> 12;
            case CHARGE_BURST -> 18;
            case SCRATCH_SHEET -> 14;
            default -> 10;
        };
    }

    @Override
    public AABB getBoundingBoxForCulling() {
        if (visualOnly()) {
            Vec3 end = position().add(Vec3.directionFromRotation(0.0F, scratchYaw()).scale(scratchLength()));
            return new AABB(position(), end).inflate(0.25, 5.0, 0.25);
        }
        return super.getBoundingBoxForCulling();
    }

    @Override
    public boolean standDamage() {
        return true;
    }

    @Override
    protected float getBaseDamage() {
        if (chargeBurst() || visualOnly() || leapBurst()) {
            return 0.0F;
        }
        return NailAirSlashMotion.damage(getAct()) * (entityData.get(MODE) == CHARGED_BLADE ? 2 : 1);
    }

    @Override
    protected float getMaxHardnessBreakable() {
        return -1.0F;
    }

    @Override
    protected boolean hurtTarget(Entity contact, LivingEntity owner) {
        Entity target = TargetContacts.owner(contact);
        float damage = getDamageAmount();
        if (target instanceof Player || target instanceof HoleBodyEntity body && body.owner() instanceof Player) {
            damage *= getAct() == TuskAddon.ACT_1 ? 0.23333333F : 0.6F;
        }
        boolean hurt = hurtTarget(contact, getDamageSource(owner), damage);
        if (hurt && owner != null && target instanceof LivingEntity living) {
            owner.setLastHurtMob(living);
        }
        return hurt;
    }

    @Override
    protected float knockbackMultiplier() {
        return 0.0F;
    }

    @Override
    protected DamageSource getDamageSource(LivingEntity owner) {
        DamageSource source = super.getDamageSource(owner);
        if (owner != null) {
            ((DamageSourceModified) source).jojo_ripples$setStandPower(StandPower.get(owner));
        }
        return source;
    }

    @Override
    protected boolean canHitEntity(Entity contact) {
        Entity target = TargetContacts.owner(contact);
        LivingEntity owner = getOwner();
        if (owner == null || target == owner || target instanceof NailAirBladeEntity
                || target instanceof StandEntity stand && stand.getUser() == owner) {
            return false;
        }
        for (Entity mount = owner.getVehicle(); mount != null; mount = mount.getVehicle()) {
            if (target == mount) {
                return false;
            }
        }

        return (!(target instanceof LivingEntity living) || !Act4AutoTargets.protectedTeam(owner, living))
                && super.canHitEntity(contact);
    }

    @Override
    protected HitResult[] rayTrace() {
        if (leapBurst() || chargeBurst() || visualOnly()) {
            return new HitResult[0];
        }

        Vec3 start = position();
        Vec3 movement = getDeltaMovement();
        Vec3 end = start.add(movement);
        BlockHitResult block = level().clip(new ClipContext(start, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this));
        boolean hitBlock = block.getType() == HitResult.Type.BLOCK;
        Vec3 limit = hitBlock ? block.getLocation() : end;
        double padding = entityData.get(MODE) == CHARGED_BLADE ? NailAirSlashMotion.BLADE_WIDTH * visualScale() * 0.5 : 0.1;

        AABB search = getBoundingBox().expandTowards(movement).inflate(Math.max(0.24, padding));
        EntityHitResult nearest = TargetContacts.nearestRay(level(), this, start, limit, search, padding,
                (contact, body) -> canHitEntity(contact))
                .filter(hit -> hit.distanceSq() < start.distanceToSqr(limit))
                .map(hit -> new EntityHitResult(hit.contact(), hit.hitPoint())).orElse(null);

        if (nearest != null) {
            return new HitResult[]{nearest};
        }
        return hitBlock ? new HitResult[]{block} : new HitResult[0];
    }

    @Override
    public void tick() {
        if (visualOnly()) {
            super.tick();
            if (++burstTicks >= 12) {
                discard();
            }
            return;
        }

        LivingEntity owner = getOwner();
        if (entityData.get(MODE) == HAND_BLADE && owner != null) {
            Vec3 now = owner.position();
            if (ownerPosition != null && now.distanceToSqr(ownerPosition) > 64.0) {
                discard();
                return;
            }
            if (!entityData.get(CARRY_READY)) {
                attachToHand();
            }

            Vector3f offset = entityData.get(CARRY_OFFSET);
            setPos(now.add(offset.x, offset.y, offset.z).add(getDeltaMovement().normalize().scale(distance())));
            ownerPosition = now;
        }

        if (leapBurst() || chargeBurst()) {
            tickBurst(owner);
        } else {
            tickBlade();
        }
    }

    private void tickBlade() {
        double left = range() - distance();
        if (left < 1.0E-5) {
            discard();
            return;
        }

        Vec3 movement = getDeltaMovement();
        double speed = movement.length();
        double move = Math.min(left, speed);
        if (speed > left) {
            setDeltaMovement(movement.normalize().scale(left));
        }

        super.tick();
        if (!isRemoved()) {
            entityData.set(DISTANCE, (float) Math.min(range(), distance() + move));
            if (distance() >= range() - 1.0E-5) {
                discard();
            }
        }
    }

    private void tickBurst(LivingEntity owner) {
        boolean charged = chargeBurst();
        if (charged && owner != null) {
            setPos(owner.position().add(0.0, owner.getBbHeight() * 0.5, 0.0));
        }

        super.tick();
        if (isRemoved()) {
            return;
        }
        if (!level().isClientSide() && owner != null) {
            if (leapBurst() && burstTicks % 5 == 0) {
                for (int i = 0; i < 10; i++) {
                    double angle = (i + (burstTicks == 0 ? 0.0 : 0.5)) * Math.PI / 5.0;
                    Vec3 direction = new Vec3(Math.cos(angle), random.nextDouble() * 0.7 - 0.35, Math.sin(angle));
                    emit(owner, direction.normalize(), false);
                }
            }
            if (charged && NailAirSlashMotion.shouldEmit(burstTicks + 5, entityData.get(FINGERS))) {
                double y = random.nextDouble() * 2.0 - 1.0;
                double angle = random.nextDouble() * Math.PI * 2.0;
                double radius = Math.sqrt(1.0 - y * y);
                Vec3 direction = new Vec3(radius * Math.cos(angle), y, radius * Math.sin(angle));
                Vec3 facing = releaseFacing == null ? owner.getLookAngle() : releaseFacing;
                if ((direction.dot(facing) >= 0.0) != ((emitted & 1) == 0)) {
                    direction = direction.scale(-1.0);
                }
                emit(owner, direction, true);
                emitted++;
            }
        }

        if (++burstTicks >= (charged ? 16 : 10)) {
            discard();
        }
    }

    private void emit(LivingEntity owner, Vec3 direction, boolean charged) {
        NailAirBladeEntity blade = new NailAirBladeEntity(owner, level());
        blade.entityData.set(ACT, getAct());
        if (charged) {
            blade.setChargedBlade();
        } else {
            blade.setLeapBlade();
        }

        blade.setPos(charged ? position().add(direction.scale(0.35)) : position());
        blade.shoot(direction.x, direction.y, direction.z, (float) NailAirSlashMotion.SPEED * size(), 0.0F);
        level().addFreshEntity(blade);
    }

    @Override
    protected MovementEmission getMovementEmission() {
        return MovementEmission.NONE;
    }
}
