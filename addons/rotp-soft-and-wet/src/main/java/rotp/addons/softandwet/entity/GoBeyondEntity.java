package rotp.addons.softandwet.entity;

import static rotp.addons.softandwet.SoftAndWetTuning.*;

import java.util.UUID;

import javax.annotation.Nullable;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import rotp.addons.softandwet.SoftAndWetAddon;
import rotp.addons.softandwet.SoftAndWetConfig;
import rotp.addons.softandwet.SoftAndWetTargets;
import rotp.addons.softandwet.shooting.Shooting;
import rotp.addons.softandwet.shooting.ShootingDamage;
import rotp.core.init.ModStatusEffects;

public final class GoBeyondEntity extends Entity {
    private UUID ownerId;
    private UUID targetId;

    public GoBeyondEntity(EntityType<? extends GoBeyondEntity> type, Level level) {
        super(type, level);
        noPhysics = true;
        setNoGravity(true);
        setInvisible(true);
    }

    public void launch(LivingEntity owner, LivingEntity target) {
        ownerId = owner.getUUID();
        targetId = target.getUUID();
        Vec3 left = Vec3.directionFromRotation(0, owner.yBodyRot - 90);
        setPos(owner.getEyePosition().add(left.scale(owner.getBbWidth() * 0.5))
                .subtract(0, owner.getBbHeight() * GO_BEYOND_SHOULDER_DROP, 0));
        setDeltaMovement(owner.getLookAngle().scale(GO_BEYOND_SPEED));
    }

    @Nullable
    public UUID ownerId() {
        return ownerId;
    }

    @Override
    public void tick() {
        super.tick();
        if (!(level() instanceof ServerLevel level)) {
            return;
        }
        if (tickCount > GO_BEYOND_LIFETIME || ownerId == null || targetId == null
                || !(level.getEntity(ownerId) instanceof LivingEntity owner) || !owner.isAlive()
                || !Shooting.hasStand(owner)
                || !(level.getEntity(targetId) instanceof LivingEntity target) || !target.isAlive()
                || !SoftAndWetTargets.mayAffect(owner, target, SoftAndWetTargets.Kind.DAMAGE)) {
            discard();
            return;
        }

        Vec3 before = position();
        Vec3 direction = target.getEyePosition().subtract(before).normalize();
        if (direction.lengthSqr() == 0) {
            direction = getDeltaMovement().normalize();
        }
        Vec3 velocity = direction.scale(GO_BEYOND_SPEED);
        Vec3 after = before.add(velocity);
        setDeltaMovement(velocity);
        AABB targetBounds = target.getBoundingBox().inflate(getBbWidth() * 0.5);
        if (tickCount >= GO_BEYOND_ARM_TICKS && (targetBounds.contains(before)
                || targetBounds.clip(before, after).isPresent())) {
            hit(level, owner, target, direction);
            discard();
            return;
        }
        setPos(after);
        if (tickCount % GO_BEYOND_PARTICLE_INTERVAL == 0) {
            level.sendParticles(ParticleTypes.CLOUD, getX(), getY(), getZ(), 1, 0, 0, 0, 0);
        }
    }

    private void hit(ServerLevel level, LivingEntity owner, LivingEntity target, Vec3 direction) {
        if (target.hurt(ShootingDamage.withoutKnockback(ShootingDamage.GO_BEYOND, this, owner),
                (float) SoftAndWetConfig.goBeyondDamage())) {
            target.addEffect(new MobEffectInstance(ModStatusEffects.BLEEDING,
                    GO_BEYOND_BLEEDING_TICKS, GO_BEYOND_BLEEDING_AMPLIFIER), owner);
            target.setDeltaMovement(direction.x * GO_BEYOND_KNOCKBACK, GO_BEYOND_LIFT,
                    direction.z * GO_BEYOND_KNOCKBACK);
            target.hurtMarked = true;
        }
        Shooting.playSound(level, position(), SoftAndWetAddon.GO_BEYOND_HIT_SOUND.get());
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        return false;
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {}

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        ownerId = tag.hasUUID("Owner") ? tag.getUUID("Owner") : null;
        targetId = tag.hasUUID("Target") ? tag.getUUID("Target") : null;
        tickCount = tag.getInt("Age");
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        if (ownerId != null) {
            tag.putUUID("Owner", ownerId);
        }
        if (targetId != null) {
            tag.putUUID("Target", targetId);
        }
        tag.putInt("Age", tickCount);
    }
}
