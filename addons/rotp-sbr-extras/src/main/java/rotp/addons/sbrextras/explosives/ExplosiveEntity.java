package rotp.addons.sbrextras.explosives;

import javax.annotation.Nullable;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.projectile.ItemSupplier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.ExplosionDamageCalculator;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import rotp.addons.sbrextras.ExtrasAddon;
import rotp.core.api.entity.TargetContacts;
import rotp.core.customobjects.entity_projectile.ModdedProjectileEntity;
import rotp.core.subsystems.itemtracking.ItemTracking;
import rotp.core.subsystems.itemtracking.KnownItemState;
import rotp.core.util.functions.DamageUtil;

public final class ExplosiveEntity extends ModdedProjectileEntity implements ItemSupplier {
    public static final ResourceKey<DamageType> DAMAGE = ResourceKey.create(Registries.DAMAGE_TYPE, ExtrasAddon.id("explosion"));
    private static final EntityDataAccessor<ItemStack> ITEM =
            SynchedEntityData.defineId(ExplosiveEntity.class, EntityDataSerializers.ITEM_STACK);
    private static final EntityDataAccessor<Boolean> SOAKED =
            SynchedEntityData.defineId(ExplosiveEntity.class, EntityDataSerializers.BOOLEAN);
    /**
     * Damage falls off over the blast radius, while vanilla visits entities out to twice the radius. Those beyond the
     * radius only take the knockback; a negative exposure would otherwise hurt them for nothing or turn back upwards.
     */
    public static final ExplosionDamageCalculator IMPACT = new ExplosionDamageCalculator() {
        @Override
        public float getKnockbackMultiplier(Entity entity) {
            return 0.1F;
        }

        @Override
        public boolean shouldDamageEntity(Explosion explosion, Entity target) {
            return reach(explosion, target) > 0 && super.shouldDamageEntity(explosion, target);
        }

        @Override
        public float getEntityDamageAmount(Explosion explosion, Entity target) {
            double exposure = reach(explosion, target) * Explosion.getSeenPercent(explosion.center(), target);
            return (float) ((exposure * exposure + exposure) * 3.5 * explosion.radius() + 1);
        }
    };
    private int lifetime = 90;

    public ExplosiveEntity(EntityType<? extends ExplosiveEntity> type, Level level) {
        super(type, level);
    }

    ExplosiveEntity(Level level, @Nullable LivingEntity owner, ItemStack stack, int lifetime) {
        super(ExplosivesFeature.EXPLOSIVE.get(), owner, level);
        this.lifetime = lifetime;
        ItemStack single = stack.copyWithCount(1);
        entityData.set(ITEM, single);
        if (!level.isClientSide()) {
            var tracker = ItemTracking.getItemTracker(single, level);
            if (tracker != null) tracker.setAtEntity(single, getId(), level, KnownItemState.ENTITY_IS_ITEM, null);
        }
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(ITEM, ExtrasItems.EXPLOSIVE.toStack());
        // Synced, so a player who starts tracking an inert charge later sees no smoke either.
        builder.define(SOAKED, false);
    }

    @Override
    public ItemStack getItem() {
        return entityData.get(ITEM);
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.put("Item", getItem().save(registryAccess()));
        tag.putInt("Lifetime", lifetime);
        tag.putBoolean("Soaked", soaked());
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        ItemStack.parse(registryAccess(), tag.getCompound("Item")).ifPresent(stack -> entityData.set(ITEM, stack));
        lifetime = tag.getInt("Lifetime");
        entityData.set(SOAKED, tag.getBoolean("Soaked"));
    }

    @Override
    public void tick() {
        super.tick();
        if (isRemoved()) return;
        if (!soaked() && isInWaterRainOrBubble()) entityData.set(SOAKED, true);
        if (soaked() || getDeltaMovement().lengthSqr() < 0.005) ++tickCount;
        if (tickCount >= lifetime - 1) finish();
        if (level().isClientSide() && !soaked() && random.nextInt(5) == 0) {
            level().addParticle(ParticleTypes.SMOKE, getX(), getY() + 2 * getBbHeight(), getZ(), 0, 0, 0);
        }
    }

    private void finish() {
        if (level().isClientSide()) return;
        if (!soaked() && !isInWaterRainOrBubble()) {
            LivingEntity owner = getOwner();
            DamageSource source = new DamageSource(DamageUtil.type(level(), DAMAGE), this, owner, position());
            // NeoForge asks the actual mob about griefing. The hit still identifies the projectile.
            level().explode(owner instanceof Mob ? owner : this, source, IMPACT, position(), 2, false,
                    ExtrasEvents.interaction(owner));
        }
        discard();
    }

    @Override
    protected void onHitEntity(EntityHitResult hit) {
        if (TargetContacts.owner(hit.getEntity()) instanceof LivingEntity && !soaked() && !isInWaterRainOrBubble()) {
            setPos(hit.getLocation());
            finish();
        }
    }

    @Override
    protected void onHitBlock(BlockHitResult hit) {
        Vec3 normal = Vec3.atLowerCornerOf(hit.getDirection().getNormal());
        Vec3 motion = getDeltaMovement();
        double incoming = motion.dot(normal);
        if (incoming >= 0) return;
        setPos(position().add(normal.scale(hit.getLocation().subtract(position()).dot(normal))));
        if (-incoming * 0.6 < 0.05) {
            setDeltaMovement(motion.subtract(normal.scale(incoming)).scale(0.5));
        } else {
            setDeltaMovement(motion.subtract(normal.scale(1.6 * incoming)));
            if (!level().isClientSide()) {
                hasImpulse = true;
                setIsDeflected(getDeltaMovement(), position());
                onDeflection(null, false);
            }
        }
    }

    private static double reach(Explosion explosion, Entity target) {
        double distance = Math.sqrt(target.getBoundingBox().distanceToSqr(explosion.center()));
        return Math.max(0, 1 - distance / explosion.radius());
    }

    public boolean soaked() {
        return entityData.get(SOAKED);
    }

    @Override public int ticksLifespan() { return lifetime; }
    @Override protected float getBaseDamage() { return 0; }
    @Override protected float getMaxHardnessBreakable() { return 0; }
    @Override public boolean standDamage() { return false; }
    @Override protected boolean hasGravity() { return true; }
    @Override protected double getGravityAcceleration() { return 0.02; }
    @Override protected double getInertia() { return 0.9; }
    @Override protected boolean constVelocity() { return false; }
    @Override public boolean ignoreExplosion(Explosion explosion) { return true; }
}
