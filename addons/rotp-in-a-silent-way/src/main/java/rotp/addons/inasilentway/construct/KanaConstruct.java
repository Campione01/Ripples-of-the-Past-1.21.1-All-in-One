package rotp.addons.inasilentway.construct;

import javax.annotation.Nullable;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.TraceableEntity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import rotp.addons.inasilentway.InASilentWayAddon;
import rotp.addons.inasilentway.SoundKind;
import rotp.core.api.stand.StandNullificationEvent;
import rotp.core.api.stand.StandUserSize;
import rotp.core.customobjects.EntityStandVisibility;
import rotp.core.subsystems.target.ActionTargetRange;

/** Ch. 44: the stroke stays where it was cut into the air. No temporary blocks or movement packets. */
public final class KanaConstruct extends Entity implements TraceableEntity, EntityStandVisibility {
    public static final float SIZE = 3.0F;
    public static final float THICKNESS = 3.0F / 16.0F;
    private static final int SHIELD_TICKS = 15;
    private static final int PLATFORM_TICKS = 80;
    private static final EntityDataAccessor<Boolean> PLATFORM =
            SynchedEntityData.defineId(KanaConstruct.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Float> SCALE =
            SynchedEntityData.defineId(KanaConstruct.class, EntityDataSerializers.FLOAT);

    @Nullable private LivingEntity owner;

    public KanaConstruct(EntityType<? extends KanaConstruct> type, Level level) {
        super(type, level);
        setNoGravity(true);
    }

    /** The caster's size when the letter was cut. */
    public float scale() {
        return entityData.get(SCALE);
    }

    private static KanaConstruct cut(LivingEntity user) {
        KanaConstruct letter = new KanaConstruct(ConstructAbilities.KANA.get(), user.level());
        letter.owner = user;
        letter.entityData.set(SCALE, StandUserSize.stand(user).moveSizeScale());
        letter.refreshDimensions();
        return letter;
    }

    @Override
    public EntityDimensions getDimensions(Pose pose) {
        return super.getDimensions(pose).scale(scale());
    }

    @Override
    public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
        super.onSyncedDataUpdated(key);
        if (SCALE.equals(key)) refreshDimensions();
    }

    static KanaConstruct shield(LivingEntity user) {
        KanaConstruct shield = cut(user);
        LivingEntity looker = ActionTargetRange.standLooker(user);
        shield.setXRot(looker.getXRot());
        shield.setYRot(looker.getYRot());
        shield.setPos(user.getBoundingBox().getCenter().add(shield.normal().scale(1.5D * shield.scale())));
        return shield;
    }

    static KanaConstruct protect(LivingEntity user, LivingEntity ally, Vec3 towardsShot) {
        KanaConstruct shield = shield(user);
        Vec3 normal = towardsShot.normalize();
        shield.setYRot((float) Math.toDegrees(Math.atan2(-normal.x, normal.z)));
        shield.setXRot((float) -Math.toDegrees(Math.asin(normal.y)));
        shield.setPos(ally.getBoundingBox().getCenter().add(normal.scale(1.5D * shield.scale())));
        return shield;
    }

    static KanaConstruct platform(LivingEntity user) {
        KanaConstruct step = cut(user);
        step.entityData.set(PLATFORM, true);
        Vec3 ahead = user.getLookAngle().multiply(0.75D, 0.0D, 0.75D).scale(step.scale());
        step.setPos(user.position().add(ahead).subtract(0.0D, THICKNESS * step.scale(), 0.0D));
        return step;
    }

    @Override
    @Nullable
    public LivingEntity getOwner() {
        return owner;
    }

    public boolean isPlatform() {
        return entityData.get(PLATFORM);
    }

    Vec3 normal() {
        return Vec3.directionFromRotation(getXRot(), getYRot()).normalize();
    }

    @Nullable
    Vec3 intersection(Projectile shot) {
        LivingEntity shooter = StandNullificationEvent.standUserOf(shot);
        if (!isAlive() || !hasCaster() || shooter == owner || shooter != null && SoundKind.friendly(owner, shooter)) {
            return null;
        }
        Vec3 normal = normal();
        double approach = -shot.getDeltaMovement().dot(normal);
        double distance = shot.position().subtract(position()).dot(normal);
        if (approach <= 0 || distance < 0 || distance > approach) {
            return null;
        }
        Vec3 point = shot.position().add(shot.getDeltaMovement().scale(distance / approach));
        Vec3 offset = point.subtract(position());
        Vec3 right = Vec3.directionFromRotation(0.0F, getYRot() - 90.0F);
        Vec3 up = normal.cross(right);
        double reach = SIZE * scale() / 2;
        return Math.abs(offset.dot(right)) <= reach && Math.abs(offset.dot(up)) <= reach ? point : null;
    }

    @Override
    public boolean canBeCollidedWith() {
        return isPlatform() && isAlive();
    }

    private boolean hasCaster() {
        return owner != null && owner.isAlive() && owner.level() == level() && InASilentWayAddon.isUser(owner);
    }

    @Override
    public boolean onlyVisibleToStandUsers() {
        return true;
    }

    @Override
    public AABB getBoundingBoxForCulling() {
        return isPlatform() ? getBoundingBox() : getBoundingBox()
                .inflate(0.65D * scale(), 2.15D * scale(), 0.65D * scale());
    }

    @Override
    public void tick() {
        super.tick();
        if (!level().isClientSide() && (!hasCaster()
                || tickCount >= (isPlatform() ? PLATFORM_TICKS : SHIELD_TICKS))) {
            discard();
        }
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(PLATFORM, false);
        builder.define(SCALE, 1.0F);
    }

    // Both forms are temporary, nonsummonable and registered with noSave().
    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {}

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {}
}
