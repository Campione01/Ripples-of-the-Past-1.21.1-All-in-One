package rotp.addons.jumpingjackflash.entity;

import java.util.Optional;
import java.util.UUID;

import rotp.core.api.entity.TargetContacts;
import rotp.core.api.simulation.EntitySimulations;
import rotp.core.api.stand.StandUserSize;
import rotp.core.customobjects.entity_projectile.TommyGunBulletEntity;
import rotp.core.powersystem.standpower.entity.StandEntity;

import rotp.addons.jumpingjackflash.JumpingJackFlashAddon;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

// 1.16 TrackingBulletEntity extended TommyGunBulletEntity and was drawn as
// its bright trace; an item sprite at 3 blocks a tick read as "nothing fired".
public final class TrackingBulletEntity extends TommyGunBulletEntity {
    public static final int VOLLEY_COUNT = 16;
    public static final float BASE_DAMAGE = 8.0F;
    public static final float TRACKING_RANGE = 20.0F;
    public static final float TRACKING_BLEND = 0.1F;

    private static final EntityDataAccessor<Optional<UUID>> TARGET_UUID =
            SynchedEntityData.defineId(
                    TrackingBulletEntity.class,
                    EntityDataSerializers.OPTIONAL_UUID);

    public TrackingBulletEntity(
            EntityType<? extends TrackingBulletEntity> type,
            Level level) {
        super(type, level);
        setNoGravity(true);
    }

    public TrackingBulletEntity(LivingEntity shooter, Level level) {
        this(JumpingJackFlashAddon.TRACKING_BULLET.get(), level);
        setOwner(shooter);
    }

    @Override
    public void tick() {
        super.tick();
        if (isRemoved()) {
            return;
        }
        setNoGravity(true);
        if (level().isClientSide()) {
            return;
        }
        if (!(getOwner() instanceof LivingEntity owner)
                || !owner.isAlive()
                || owner.level() != level()
                || !JumpingJackFlashAddon.isUser(owner)) {
            // A copy King Crimson's Epitaph room ticks (EntitySimulations) whose owner is not in the room stays: its
            // removal would be replayed on the real bullet.
            if (getOwner() != null || !EntitySimulations.isSimulated(this)) {
                discard();
            }
            return;
        }
        LivingEntity target = target();
        if (target == null || !validTarget(target)) {
            target = findTarget();
            setTarget(target);
        }
        if (getDeltaMovement().lengthSqr() < 1.0E-4D) {
            discard();
        }
    }

    @Override
    protected void moveProjectile() {
        super.moveProjectile();
        LivingEntity target = target();
        if (target == null || !validTarget(target)) {
            return;
        }
        Vec3 velocity = getDeltaMovement();
        double speed = velocity.length();
        Vec3 toTarget = target.getBoundingBox().getCenter()
                .subtract(position());
        if (speed <= 1.0E-4D || toTarget.lengthSqr() <= 0.25D) {
            return;
        }
        Vec3 current = velocity.normalize();
        Vec3 desired = toTarget.normalize();
        Vec3 steered = current.add(
                desired.subtract(current).scale(TRACKING_BLEND));
        if (steered.lengthSqr() > 1.0E-7D) {
            setDeltaMovement(steered.normalize().scale(speed));
        }
    }

    private LivingEntity findTarget() {
        AABB search = getBoundingBox().inflate(TRACKING_RANGE
                * StandUserSize.stand(getOwner() instanceof LivingEntity owner ? owner : null).rangeScale());
        return TargetContacts.partContacts(level(), search, position(),
                        (contact, body) -> body instanceof LivingEntity living && validTarget(living)
                                && (contact == body || contact.isPickable()))
                .stream()
                .min(java.util.Comparator.comparingDouble(hit -> distanceToSqr(hit.contact())))
                .map(hit -> (LivingEntity) hit.owner())
                .orElse(null);
    }

    private boolean validTarget(LivingEntity target) {
        Entity owner = getOwner();
        if (!target.isAlive()
                || target.isRemoved()
                || target == owner
                || target.level() != level()) {
            return false;
        }
        return !(target instanceof StandEntity stand
                && stand.getUser() == owner);
    }

    private void setTarget(LivingEntity target) {
        entityData.set(
                TARGET_UUID,
                target != null
                        ? Optional.of(target.getUUID())
                        : Optional.empty());
    }

    public boolean tracks(UUID target) {
        return entityData.get(TARGET_UUID).filter(target::equals).isPresent();
    }

    private LivingEntity target() {
        if (!(level() instanceof ServerLevel serverLevel)) {
            return null;
        }
        Entity target = entityData.get(TARGET_UUID)
                .map(serverLevel::getEntity)
                .orElse(null);
        return target instanceof LivingEntity living ? living : null;
    }

    @Override
    protected boolean canHitEntity(Entity entity) {
        return super.canHitEntity(entity)
                && (!(TargetContacts.owner(entity) instanceof LivingEntity living)
                        || validTarget(living));
    }

    @Override
    protected float getBaseDamage() {
        return BASE_DAMAGE;
    }

    // Kept from the tommy gun bullet the 1.16 volley was: seen by everyone,
    // non-Stand damage, 40-tick life, breaks blocks up to hardness 0.3.
    @Override
    public boolean standDamage() {
        return false;
    }

    @Override
    protected boolean constVelocity() {
        return true;
    }

    @Override
    protected boolean hasGravity() {
        return false;
    }

    @Override
    protected double getGravityAcceleration() {
        return 0.0D;
    }

    @Override
    protected void defineSynchedData(
            SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(TARGET_UUID, Optional.empty());
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        entityData.get(TARGET_UUID)
                .ifPresent(uuid -> tag.putUUID("Target", uuid));
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        entityData.set(
                TARGET_UUID,
                tag.hasUUID("Target")
                        ? Optional.of(tag.getUUID("Target"))
                        : Optional.empty());
    }
}
