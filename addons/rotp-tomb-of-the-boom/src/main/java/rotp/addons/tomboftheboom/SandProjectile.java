package rotp.addons.tomboftheboom;

import java.util.Optional;
import java.util.UUID;

import javax.annotation.Nullable;

import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import rotp.core.customobjects.entity_projectile.ModdedProjectileEntity;
import rotp.core.api.entity.TargetContacts;
import rotp.core.powersystem.standpower.StandUtil;
import rotp.core.powersystem.standpower.entity.StandEntity;

/** Physical shavings keep the user's identity even after the Stand is recalled. */
public final class SandProjectile extends ModdedProjectileEntity {
    private static final DeferredRegister<EntityType<?>> ENTITIES =
            DeferredRegister.create(Registries.ENTITY_TYPE, TombOfTheBoomAddon.MOD_ID);
    public static final DeferredHolder<EntityType<?>, EntityType<SandProjectile>> TYPE =
            ENTITIES.register("sand_projectile", key -> EntityType.Builder.<SandProjectile>of(SandProjectile::new, MobCategory.MISC)
                    .sized(0.125F, 0.125F).noSummon().fireImmune().clientTrackingRange(8).updateInterval(1).build(key.toString()));
    private static final EntityDataAccessor<Optional<UUID>> BLOOD_VOLLEY =
            SynchedEntityData.defineId(SandProjectile.class, EntityDataSerializers.OPTIONAL_UUID);
    private static final String HIT_HISTORY = TombOfTheBoomAddon.MOD_ID + ":volley_hits";
    private double travelled;

    public static void register(IEventBus modBus) {
        ENTITIES.register(modBus);
    }

    public SandProjectile(EntityType<? extends SandProjectile> type, Level level) {
        super(type, level);
    }

    private SandProjectile(LivingEntity user) {
        super(TYPE.get(), user, user.level());
    }

    public static boolean volley(LivingEntity user) {
        return volley(user, null, false);
    }

    static boolean volley(LivingEntity user, @Nullable LivingEntity quarry) {
        return volley(user, quarry, false);
    }

    public static boolean volley(LivingEntity user, @Nullable LivingEntity quarry, boolean blood) {
        if (!(user.level() instanceof ServerLevel level) || !user.isAlive() || !TombOfTheBoomAddon.hasStand(user)) {
            return false;
        }
        if (quarry != null && (!quarry.isAlive() || quarry.level() != level || quarry == user
                || TombCombat.protectedFromMob(user, quarry))) return false;
        if (blood && !Blood.affordsVolley(user)) return false;

        // Spread in the plane of the user's view, so the fan also opens when looking straight up or down.
        StandEntity stand = StandUtil.getSummonedStand(user);
        LivingEntity shooter = stand != null && stand.isManuallyControlled() ? stand : user;
        // Aim from the same origin as the central shard without turning a STAND_ONLY mob.
        SandProjectile center = new SandProjectile(user);
        if (shooter != user) center.setShootingPosOf(shooter);
        Vec3 forward = quarry == null ? shooter.getLookAngle()
                : quarry.getBoundingBox().getCenter().subtract(center.position()).normalize();
        Vec3 lateral = quarry == null || forward.horizontalDistanceSqr() == 0
                ? Vec3.directionFromRotation(0.0F, shooter.getYRot() + 90.0F)
                : new Vec3(-forward.z, 0, forward.x).normalize();
        int count = VolleyConfig.count.get();
        double fan = Math.toRadians(VolleyConfig.fanDegrees.get());
        float speed = VolleyConfig.speed.get().floatValue();
        Optional<UUID> cast = blood ? Optional.of(center.getUUID()) : Optional.empty();
        boolean fired = false;
        for (int i = 0; i < count; i++) {
            double angle = count == 1 ? 0 : fan * ((double) i / (count - 1) - 0.5);
            Vec3 direction = forward.scale(Math.cos(angle)).add(lateral.scale(Math.sin(angle)));
            SandProjectile shard = i == count / 2 ? center : new SandProjectile(user);
            if (shard != center && shooter != user) shard.setShootingPosOf(shooter);
            shard.entityData.set(BLOOD_VOLLEY, cast);
            shard.shoot(direction.x, direction.y, direction.z, speed, 0.0F);
            boolean added = level.addFreshEntity(shard);
            // Blood is spent with the first shard that actually leaves, never for a volley stopped at spawn.
            if (added && blood && !fired) Blood.payVolley(user);
            fired |= added;
        }
        if (fired) {
            center.playSound(SoundEvents.TRIDENT_THROW.value(), 0.8F, 1.45F);
            center.playSound(SoundEvents.PLAYER_ATTACK_SWEEP, 0.6F, 1.6F);
        }
        return fired;
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(BLOOD_VOLLEY, Optional.empty());
    }

    public boolean isBloodLaced() {
        return entityData.get(BLOOD_VOLLEY).isPresent();
    }

    @Override
    public void tick() {
        // Cap the sweep before the core traces it. A deflection can change both speed and direction.
        double range = TombCombat.range(getOwner(), VolleyConfig.range());
        double remaining = range - travelled;
        if (remaining <= 1.0E-6 || tickCount > ticksLifespan()) {
            discard();
            return;
        }
        if (level() instanceof ServerLevel level && isBloodLaced()) steer(level);
        Vec3 velocity = getDeltaMovement();
        if (velocity.lengthSqr() > remaining * remaining) {
            setDeltaMovement(velocity.normalize().scale(remaining));
        }
        Vec3 start = position();
        super.tick();
        travelled += position().distanceTo(start);
        if (!level().isClientSide() && travelled >= range - 1.0E-6) {
            discard();
        }
        if (level().isClientSide() && isAlive()) {
            level().addParticle(TombOfTheBoomAddon.IRON_SAND.get(), start.x, start.y, start.z, 0.0, 0.0, 0.0);
        }
    }

    private void steer(ServerLevel level) {
        LivingEntity user = getOwner();
        Vec3 velocity = getDeltaMovement();
        double radius = TombCombat.size(user, VolleyConfig.seekRadius.get());
        double limit = Math.toRadians(VolleyConfig.turnDegrees.get());
        if (user == null || !user.isAlive() || radius <= 0 || limit <= 0 || velocity.lengthSqr() < 1.0E-8) return;

        Vec3 nearest = null;
        double nearestSqr = radius * radius;
        for (Entity contact : TargetContacts.candidates(level, this, getBoundingBox().inflate(radius), Entity::isPickable)) {
            if (!(TargetContacts.owner(contact) instanceof LivingEntity target) || target.isSpectator()) continue;
            if (target == user || target instanceof StandEntity || !target.isAlive()) continue;
            Vec3 offset = contact.getBoundingBox().getCenter().subtract(position());
            if (offset.lengthSqr() > nearestSqr || offset.dot(velocity) <= 0) continue;
            if (!Magnetism.isMarked(user, target) && Blood.tier(user, target) == 0) continue;
            if (!canHitEntity(contact)) continue;
            nearest = offset;
            nearestSqr = offset.lengthSqr();
        }
        if (nearest == null) return;

        // Rotate in the plane of the two vectors. Capping yaw and pitch separately would turn too fast.
        Vec3 forward = velocity.normalize();
        Vec3 desired = nearest.normalize();
        double cosine = forward.dot(desired);
        if (cosine < Math.cos(limit)) {
            Vec3 side = desired.subtract(forward.scale(cosine)).normalize();
            desired = forward.scale(Math.cos(limit)).add(side.scale(Math.sin(limit)));
        }
        setDeltaMovement(desired.scale(velocity.length()));
        hasImpulse = true;
    }

    @Override
    protected boolean canHitEntity(Entity entity) {
        Entity body = TargetContacts.owner(entity);
        if (body instanceof StandEntity stand && stand.getUser() == getOwner()) {
            return false;
        }
        if (body instanceof LivingEntity living && TombCombat.protectedFromMob(getOwner(), living)) return false;
        return super.canHitEntity(entity);
    }

    @Override
    protected void afterEntityHit(EntityHitResult hit, boolean hurt) {
        impact(hit.getLocation());
        LivingEntity user = getOwner();
        if (hurt && user != null && hit.getEntity() instanceof LivingEntity living) {
            LivingEntity victim = StandUtil.getStandUser(living);
            // Magnetism resolves immunity in the projectile's active ability scope.
            if (victim != user && victim.isAlive() && TombOfTheBoomAddon.hasStand(user)) {
                Optional<UUID> cast = entityData.get(BLOOD_VOLLEY);
                if (cast.isEmpty()) {
                    Magnetism.mark(user, victim);
                } else if (firstHit(victim, cast.get())) {
                    Blood.volleyHit(user, victim);
                }
            }
        }
    }

    // Keep the receipt on the victim so interleaved volleys and individually reloaded shards stay distinct.
    private boolean firstHit(LivingEntity victim, UUID cast) {
        CompoundTag data = victim.getPersistentData();
        CompoundTag hits = data.getCompound(HIT_HISTORY);
        // A shard may resume after stopped time or a chunk unload. Check its own cast before pruning old ones.
        if (hits.contains(cast.toString())) return false;
        long now = level().getGameTime();
        hits.getAllKeys().removeIf(key -> hits.getLong(key) < now);
        hits.putLong(cast.toString(), now + ticksLifespan());
        data.put(HIT_HISTORY, hits);
        return true;
    }

    @Override
    protected void afterBlockHit(BlockHitResult hit, boolean destroyed) {
        impact(hit.getLocation());
    }

    private void impact(Vec3 point) {
        if (level() instanceof ServerLevel level) {
            level.sendParticles(TombOfTheBoomAddon.IRON_SAND.get(), point.x, point.y, point.z,
                    6, 0.09, 0.09, 0.09, 0.07);
        }
    }

    @Override
    protected boolean constVelocity() {
        return false;
    }

    @Override
    protected boolean hasGravity() {
        return true;
    }

    @Override
    protected double getGravityAcceleration() {
        return VolleyConfig.gravity.get();
    }

    @Override
    protected double getInertia() {
        return 1.0;
    }

    @Override
    public int ticksLifespan() {
        // Bound stalled or deflected shots even if they never exhaust their distance budget.
        return (int) Math.ceil(2 * TombCombat.range(getOwner(), VolleyConfig.range()) / VolleyConfig.speed.get());
    }

    @Override
    protected float getBaseDamage() {
        return VolleyConfig.damage.get().floatValue();
    }

    @Override
    protected float getMaxHardnessBreakable() {
        return -1.0F;
    }

    @Override
    protected float knockbackMultiplier() {
        return VolleyConfig.knockback.get().floatValue();
    }

    @Override
    public boolean standDamage() {
        return true;
    }

    @Override
    public boolean onlyVisibleToStandUsers() {
        return false;
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putDouble("Travelled", travelled);
        entityData.get(BLOOD_VOLLEY).ifPresent(id -> tag.putUUID("BloodVolley", id));
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        travelled = tag.getDouble("Travelled");
        entityData.set(BLOOD_VOLLEY, tag.hasUUID("BloodVolley") ? Optional.of(tag.getUUID("BloodVolley")) : Optional.empty());
    }
}
