package rotp.addons.softandwet.entity;

import static rotp.addons.softandwet.SoftAndWetTuning.*;

import java.util.Optional;
import java.util.UUID;

import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.ThrowableItemProjectile;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.ExplosionDamageCalculator;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.Tags;
import rotp.addons.softandwet.SoftAndWetAddon;
import rotp.addons.softandwet.SoftAndWetConfig;
import rotp.addons.softandwet.SoftAndWetTargets;
import rotp.addons.softandwet.shooting.Shooting;
import rotp.addons.softandwet.shooting.ShootingDamage;
import rotp.core.JojoModConfig;
import rotp.core.api.entity.TargetContacts;
import rotp.core.api.stand.StandUserSize;
import rotp.core.customobjects.entity_projectile.ModdedProjectileEntity;
import rotp.core.customobjects.entity_projectile.ThrownBlockEntity;
import rotp.core.subsystems.target.ActionTarget.TargetType;
import rotp.core.subsystems.target.ActionTargetRange;

public final class CombatBubbleEntity extends ModdedProjectileEntity {
    private static final EntityDataAccessor<Optional<UUID>> OWNER = SynchedEntityData.defineId(
            CombatBubbleEntity.class, EntityDataSerializers.OPTIONAL_UUID);
    private static final EntityDataAccessor<ItemStack> CARRIED = SynchedEntityData.defineId(
            CombatBubbleEntity.class, EntityDataSerializers.ITEM_STACK);
    private static final EntityDataAccessor<Integer> PHASE = SynchedEntityData.defineId(
            CombatBubbleEntity.class, EntityDataSerializers.INT);
    private static final HitResult[] NO_HIT = new HitResult[0];

    private long createdAt;
    private double distanceTraveled;
    private boolean recoverable = true;
    private CompoundTag capturedProjectile;

    public CombatBubbleEntity(EntityType<? extends CombatBubbleEntity> type, Level level) {
        super(type, level);
        setNoGravity(true);
    }

    public void initialize(LivingEntity owner, Vec3 origin) {
        setOwner(owner);
        entityData.set(OWNER, Optional.of(owner.getUUID()));
        createdAt = level().getGameTime();
        setPos(origin);
    }

    public void contain(ItemStack stack) {
        entityData.set(CARRIED, stack.copy());
    }

    public ItemStack getCarriedItem() {
        return entityData.get(CARRIED);
    }

    @Nullable
    public UUID ownerId() {
        return entityData.get(OWNER).orElse(null);
    }

    public long createdAt() {
        return createdAt;
    }

    public boolean isExplosive() {
        return getType() == SoftAndWetAddon.EXPLOSIVE_BUBBLE.get();
    }

    private boolean isChargedBomb() {
        return getType() == SoftAndWetAddon.CHARGED_BOMB_BUBBLE.get();
    }

    public boolean isShieldCapture() {
        return capturedProjectile != null;
    }

    public boolean isReleasedShot() {
        return phase() == Phase.LAUNCHED;
    }

    public boolean isPopCandidate() {
        return !isRemoved() && phase() != Phase.LAUNCHED && phase() != Phase.RELEASING;
    }

    public boolean capture(Projectile projectile) {
        CompoundTag snapshot = new CompoundTag();
        if (!projectile.save(snapshot)) {
            return false;
        }
        snapshot.remove("UUID");
        snapshot.remove("Owner");
        snapshot.remove("LeftOwner");
        snapshot.remove("HasBeenShot");
        capturedProjectile = snapshot;
        if (projectile instanceof AbstractArrow arrow) {
            contain(arrow.getPickupItem());
            recoverable = arrow.pickup == AbstractArrow.Pickup.ALLOWED;
        } else if (projectile instanceof ThrowableItemProjectile throwable) {
            contain(throwable.getItem());
        }
        setPhase(Phase.ORBIT);
        setDeltaMovement(Vec3.ZERO);
        return true;
    }

    @Override
    public void tick() {
        if (level() instanceof ServerLevel level) {
            LivingEntity owner = serverOwner(level);
            if (owner == null || phase() == Phase.RELEASING) {
                releaseInPlace();
                return;
            }
            if (phase() == Phase.ORBIT) {
                double angle = tickCount * WATER_SHIELD_ORBIT_SPEED + getId() * Math.TAU / WATER_SHIELD_CAP;
                double radius = WATER_SHIELD_ORBIT_RADIUS * StandUserSize.stand(owner).moveSizeScale();
                Vec3 point = owner.position().add(Math.cos(angle) * radius,
                        owner.getBbHeight() * 0.5, Math.sin(angle) * radius);
                setDeltaMovement(point.subtract(position()));
            } else if (phase() == Phase.RETURNING) {
                Vec3 point = owner.getEyePosition();
                Vec3 remaining = point.subtract(position());
                if (remaining.lengthSqr() <= ITEM_BUBBLE_RECALL_SPEED * ITEM_BUBBLE_RECALL_SPEED) {
                    returnPayload(owner);
                    return;
                }
                setDeltaMovement(remaining.normalize().scale(ITEM_BUBBLE_RECALL_SPEED));
            } else if (isExplosive()) {
                double remaining = explosiveRange() - distanceTraveled;
                if (remaining <= 0) {
                    discard();
                    return;
                }
                Vec3 movement = getDeltaMovement();
                if (movement.lengthSqr() > remaining * remaining) {
                    setDeltaMovement(movement.normalize().scale(remaining));
                }
            }
        }
        super.tick();
    }

    @Nullable
    private LivingEntity serverOwner(ServerLevel level) {
        UUID id = ownerId();
        return id != null && level.getEntity(id) instanceof LivingEntity owner && owner.isAlive()
                && Shooting.hasStand(owner) ? owner : null;
    }

    private double explosiveRange() {
        return EXPLOSIVE_BUBBLE_RANGE * StandUserSize.stand(getOwner()).rangeScale();
    }

    @Override
    protected void moveProjectile() {
        if (isRemoved() || phase() == Phase.RELEASING) {
            return;
        }
        if (!level().isClientSide() && isExplosive()) {
            // A final shortened step still covers only the configured range.
            double range = explosiveRange();
            distanceTraveled = Math.min(range, distanceTraveled + getDeltaMovement().length());
            if (range - distanceTraveled < 1.0E-6) {
                distanceTraveled = range;
            }
        }
        super.moveProjectile();
    }

    @Override
    protected HitResult[] rayTrace() {
        if (level().isClientSide() || phase() != Phase.FLYING && phase() != Phase.LAUNCHED) {
            return NO_HIT;
        }
        Vec3 start = position();
        Vec3 motion = getDeltaMovement();
        BlockHitResult block = level().clip(new ClipContext(start, start.add(motion),
                isExplosive() ? ClipContext.Block.OUTLINE : ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this));
        // Keep the fixed move-vector margin even when the shooter's size changes.
        HitResult hit = TargetContacts.projectileRay(level(), this, start, block.getLocation(),
                getBoundingBox().expandTowards(motion).inflate(1), 0.3F, (contact, body) -> canHitEntity(contact))
                // ProjectileUtil centers ordinary impacts on the entity. Keep multipart impacts local.
                .<HitResult>map(result -> result.contact() == result.owner() && !result.owner().isMultipartEntity()
                        ? new EntityHitResult(result.contact())
                        : new EntityHitResult(result.contact(), result.hitPoint())).orElse(block);
        return new HitResult[] { hit };
    }

    @Override
    protected boolean canHitEntity(Entity entity) {
        LivingEntity owner = getOwner();
        return TargetContacts.owner(entity) instanceof LivingEntity body && owner != null && super.canHitEntity(entity)
                && SoftAndWetTargets.mayAffect(owner, body, SoftAndWetTargets.Kind.DAMAGE);
    }

    @Override
    protected void onHitEntity(EntityHitResult hit) {
        setPos(hit.getLocation());
        super.onHitEntity(hit);
    }

    @Override
    protected void onHitBlock(BlockHitResult hit) {
        setPos(hit.getLocation());
        super.onHitBlock(hit);
    }

    @Override
    protected boolean hurtTarget(Entity target, @Nullable LivingEntity owner) {
        if (owner == null || !SoftAndWetTargets.mayAffect(owner, TargetContacts.owner(target), SoftAndWetTargets.Kind.DAMAGE)) {
            return false;
        }
        return isChargedBomb() ? target.hurt(getDamageSource(owner), getBaseDamage()
                * JojoModConfig.getCommonConfigInstance(false).standDamageMultiplier.get().floatValue())
                : super.hurtTarget(target, owner);
    }

    @Override
    protected void afterEntityHit(EntityHitResult hit, boolean hurt) {
        LivingEntity owner = getOwner();
        if (!(level() instanceof ServerLevel level) || owner == null) {
            return;
        }
        if (hurt && !isReleasedShot()) {
            Shooting.hit(owner);
            if (hit.getEntity() instanceof LivingEntity target && !isChargedBomb()) {
                Vec3 direction = getDeltaMovement();
                target.knockback(isExplosive() ? EXPLOSIVE_BUBBLE_KNOCKBACK : ITEM_BUBBLE_KNOCKBACK,
                        -direction.x, -direction.z);
            }
        }
        if (isChargedBomb()) {
            explode(level, owner, CHARGED_BOMB_ENTITY_RADIUS);
        } else if (isExplosive()) {
            Shooting.playSound(level, position(), SoftAndWetAddon.EXPLOSIVE_POP_SOUND.get());
        }
    }

    @Override
    protected boolean canBreakBlock(BlockPos pos, BlockState state) {
        return isExplosive() && state.getDestroySpeed(level(), pos) >= 0
                && (state.is(Tags.Blocks.GLASS_BLOCKS) || state.is(Tags.Blocks.GLASS_PANES)
                || state.is(BlockTags.LEAVES) || state.is(BlockTags.ICE) || state.canBeReplaced());
    }

    @Override
    protected void afterBlockHit(BlockHitResult hit, boolean blockDestroyed) {
        LivingEntity owner = getOwner();
        if (!(level() instanceof ServerLevel level) || owner == null) {
            return;
        }
        if (isChargedBomb()) {
            explode(level, owner, CHARGED_BOMB_BLOCK_RADIUS);
        } else if (isExplosive()) {
            pushNearby(owner, EXPLOSIVE_BUBBLE_BLOCK_KNOCKBACK_RADIUS, EXPLOSIVE_BUBBLE_KNOCKBACK);
            Shooting.playSound(level, position(), SoftAndWetAddon.EXPLOSIVE_POP_SOUND.get());
        }
    }

    private void explode(ServerLevel level, LivingEntity owner, float radius) {
        ExplosionDamageCalculator damage = new ExplosionDamageCalculator() {
            @Override
            public boolean shouldDamageEntity(Explosion explosion, Entity entity) {
                return SoftAndWetTargets.mayAffect(owner, TargetContacts.owner(entity), SoftAndWetTargets.Kind.DAMAGE);
            }

            @Override
            public float getKnockbackMultiplier(Entity entity) {
                return SoftAndWetTargets.mayAffect(owner, TargetContacts.owner(entity), SoftAndWetTargets.Kind.DAMAGE) ? 1 : 0;
            }
        };
        level.explode(this, ShootingDamage.source(ShootingDamage.CHARGED_BOMB, this, owner), damage, position(),
                radius * StandUserSize.stand(owner).moveSizeScale(), false, Level.ExplosionInteraction.NONE);
    }

    private void pushNearby(LivingEntity owner, double baseRadius, float strength) {
        double radius = baseRadius * StandUserSize.stand(owner).moveSizeScale();
        Vec3 center = position();
        for (LivingEntity target : level().getEntitiesOfClass(LivingEntity.class, new AABB(center, center).inflate(radius),
                entity -> entity.distanceToSqr(center) <= radius * radius
                        && SoftAndWetTargets.mayAffect(owner, entity, SoftAndWetTargets.Kind.DAMAGE))) {
            Vec3 away = target.position().subtract(center);
            target.knockback(strength, -away.x, -away.z);
        }
    }

    @Override
    protected void breakProjectile(TargetType type, @Nullable HitResult hit) {
        releaseInPlace();
    }

    public boolean releaseInPlace() {
        if (!(level() instanceof ServerLevel level) || isRemoved()) {
            return false;
        }
        ItemStack stack = getCarriedItem();
        if (recoverable && !stack.isEmpty()) {
            ItemEntity item = new ItemEntity(level, getX(), getY(), getZ(), stack.copy());
            item.setDefaultPickUpDelay();
            if (!level.addFreshEntity(item)) {
                setPhase(Phase.RELEASING);
                setDeltaMovement(Vec3.ZERO);
                return false;
            }
        }
        discard();
        return true;
    }

    public void pop(LivingEntity user) {
        if (!(level() instanceof ServerLevel level) || !isPopCandidate() || !user.getUUID().equals(ownerId())) {
            return;
        }
        if (getType() == SoftAndWetAddon.ITEM_BUBBLE.get() && !getCarriedItem().isEmpty()) {
            if (launchPayload(level, user)) {
                Shooting.playSound(level, position(), SoftAndWetAddon.BUBBLE_POP_SOUND.get());
            }
            return;
        }
        if (isExplosive() || isChargedBomb()) {
            pushNearby(user, EXPLOSIVE_BUBBLE_POP_RADIUS, EXPLOSIVE_BUBBLE_POP_KNOCKBACK);
            Shooting.playSound(level, position(), SoftAndWetAddon.EXPLOSIVE_POP_SOUND.get());
        }
        releaseInPlace();
    }

    private boolean launchPayload(ServerLevel level, LivingEntity user) {
        Vec3 aim = ActionTargetRange.standLooker(user).getLookAngle();
        ItemStack carried = getCarriedItem();
        if (capturedProjectile != null) {
            Entity loaded = EntityType.create(capturedProjectile.copy(), level).orElse(null);
            if (!(loaded instanceof Projectile projectile)) {
                return releaseInPlace();
            }
            if (projectile instanceof AbstractArrow arrow) {
                AbstractArrow.Pickup originalPickup = arrow.pickup;
                arrow.setOwner(user);
                arrow.pickup = originalPickup;
            } else {
                projectile.setOwner(user);
            }
            projectile.setPos(position());
            projectile.shoot(aim.x, aim.y, aim.z, ITEM_BUBBLE_LAUNCH_SPEED, 0);
            if (!level.addFreshEntity(projectile)) {
                return false;
            }
            discard();
        } else if (carried.is(SoftAndWetAddon.STAND_PROOF)) {
            return false;
        } else if (carried.getItem() instanceof BlockItem) {
            ThrownBlockEntity block = new ThrownBlockEntity(level, user, carried);
            block.setPos(position());
            block.shoot(aim.x, aim.y, aim.z, ITEM_BUBBLE_LAUNCH_SPEED, 0);
            if (!level.addFreshEntity(block)) {
                return false;
            }
            discard();
        } else {
            setPhase(Phase.LAUNCHED);
            shoot(aim.x, aim.y, aim.z, ITEM_BUBBLE_LAUNCH_SPEED, 0);
        }
        return true;
    }

    public void recall(LivingEntity user) {
        if (level() instanceof ServerLevel && isPopCandidate() && !getCarriedItem().isEmpty()
                && user.getUUID().equals(ownerId())) {
            setPhase(Phase.RETURNING);
        }
    }

    private void returnPayload(LivingEntity owner) {
        if (recoverable && owner instanceof Player player) {
            ItemStack remainder = getCarriedItem().copy();
            player.getInventory().add(remainder);
            contain(remainder);
        }
        releaseInPlace();
    }

    @Override
    public int ticksLifespan() {
        return isChargedBomb() ? CHARGED_BOMB_LIFETIME : Integer.MAX_VALUE;
    }

    @Override
    protected float getBaseDamage() {
        if (isExplosive()) {
            return (float) SoftAndWetConfig.explosiveBubbleDamage();
        }
        if (isChargedBomb()) {
            return CHARGED_BOMB_DAMAGE;
        }
        return isReleasedShot() ? ITEM_BUBBLE_LAUNCH_DAMAGE : ITEM_BUBBLE_HIT_DAMAGE;
    }

    @Override
    protected float getDamageAmount() {
        return getBaseDamage();
    }

    @Override
    protected ResourceKey<DamageType> getDamageTypeKey() {
        if (isExplosive()) {
            return ShootingDamage.EXPLOSIVE_BUBBLE;
        }
        return isChargedBomb() ? ShootingDamage.CHARGED_BOMB : ShootingDamage.ITEM_BUBBLE;
    }

    @Override
    protected float knockbackMultiplier() {
        return isChargedBomb() ? 1 : 0;
    }

    @Override
    protected float getMaxHardnessBreakable() {
        return -1;
    }

    @Override
    public boolean standDamage() {
        return true;
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(OWNER, Optional.empty());
        builder.define(CARRIED, ItemStack.EMPTY);
        builder.define(PHASE, Phase.FLYING.ordinal());
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        if (ownerId() != null) {
            tag.putUUID("BubbleOwner", ownerId());
        }
        tag.putLong("CreatedAt", createdAt);
        tag.putDouble("DistanceTraveled", distanceTraveled);
        tag.putInt("Phase", entityData.get(PHASE));
        tag.putBoolean("Recoverable", recoverable);
        if (!getCarriedItem().isEmpty()) {
            tag.put("Carried", getCarriedItem().save(registryAccess()));
        }
        if (capturedProjectile != null) {
            tag.put("Capture", capturedProjectile.copy());
        }
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        if (tag.hasUUID("BubbleOwner")) {
            entityData.set(OWNER, Optional.of(tag.getUUID("BubbleOwner")));
        }
        createdAt = tag.getLong("CreatedAt");
        distanceTraveled = tag.getDouble("DistanceTraveled");
        int phase = tag.getInt("Phase");
        entityData.set(PHASE, phase >= 0 && phase < Phase.VALUES.length ? phase : Phase.FLYING.ordinal());
        recoverable = !tag.contains("Recoverable") || tag.getBoolean("Recoverable");
        contain(ItemStack.parseOptional(registryAccess(), tag.getCompound("Carried")));
        capturedProjectile = tag.contains("Capture") ? tag.getCompound("Capture") : null;
    }

    private Phase phase() {
        return Phase.VALUES[entityData.get(PHASE)];
    }

    private void setPhase(Phase phase) {
        entityData.set(PHASE, phase.ordinal());
    }

    private enum Phase {
        FLYING, ORBIT, RETURNING, LAUNCHED, RELEASING;

        private static final Phase[] VALUES = values();
    }
}
