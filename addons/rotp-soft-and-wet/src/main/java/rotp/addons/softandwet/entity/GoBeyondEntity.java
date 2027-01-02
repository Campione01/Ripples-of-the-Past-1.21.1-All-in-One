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
import net.neoforged.fml.ModList;
import rotp.addons.softandwet.SoftAndWetAddon;
import rotp.addons.softandwet.SoftAndWetConfig;
import rotp.addons.softandwet.SoftAndWetTargets;
import rotp.addons.softandwet.shooting.Shooting;
import rotp.addons.softandwet.shooting.ShootingDamage;
import rotp.core.api.entity.TargetContacts;
import rotp.core.init.ModStatusEffects;
import rotp.core.subsystems.target.ActionTargetRange;

public final class GoBeyondEntity extends Entity {
    private UUID ownerId;
    private UUID targetId;
    private UUID targetPartId;

    public GoBeyondEntity(EntityType<? extends GoBeyondEntity> type, Level level) {
        super(type, level);
        noPhysics = true;
        setNoGravity(true);
        setInvisible(true);
    }

    public void launch(LivingEntity owner, LivingEntity target) {
        launch(owner, (Entity) target);
    }

    public void launch(LivingEntity owner, Entity contact) {
        Entity target = TargetContacts.owner(contact);
        ownerId = owner.getUUID();
        targetId = target.getUUID();
        targetPartId = target == contact ? null : contact.getUUID();
        LivingEntity looker = ActionTargetRange.standLooker(owner);
        Vec3 left = Vec3.directionFromRotation(0, looker.yBodyRot - 90);
        setPos(looker.getEyePosition().add(left.scale(looker.getBbWidth() * 0.5))
                .subtract(0, looker.getBbHeight() * GO_BEYOND_SHOULDER_DROP, 0));
        setDeltaMovement(looker.getLookAngle().scale(GO_BEYOND_SPEED));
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

        Entity aim = trackedContact(target);
        if (aim == null) {
            discard();
            return;
        }
        Vec3 before = position();
        Vec3 point = aim == target ? target.getEyePosition() : aim.getBoundingBox().getCenter();
        Vec3 direction = point.subtract(before).normalize();
        if (direction.lengthSqr() == 0) {
            direction = getDeltaMovement().normalize();
        }
        Vec3 velocity = direction.scale(GO_BEYOND_SPEED);
        Vec3 after = before.add(velocity);
        setDeltaMovement(velocity);
        Entity contact = tickCount >= GO_BEYOND_ARM_TICKS ? impact(target, before, after) : null;
        if (ModList.get().isLoaded("rotp_t")) {
            GoBeyondTusk.cross(this, before, after, contact);
            if (contact != null) {
                GoBeyondTusk.clear(target);
            }
        }
        if (contact != null) {
            hit(level, owner, target, contact, direction);
            discard();
            return;
        }
        setPos(after);
        if (tickCount % GO_BEYOND_PARTICLE_INTERVAL == 0) {
            level.sendParticles(ParticleTypes.CLOUD, getX(), getY(), getZ(), 1, 0, 0, 0, 0);
        }
    }

    @Nullable
    private Entity trackedContact(LivingEntity target) {
        if (targetPartId == null) {
            return target;
        }
        var parts = target.getParts();
        if (parts != null) {
            for (var part : parts) {
                if (part != null && targetPartId.equals(part.getUUID()) && TargetContacts.owner(part) == target
                        && part.level() == level() && !part.isRemoved() && part.isPickable()) {
                    return part;
                }
            }
        }
        return null;
    }

    @Nullable
    private Entity impact(LivingEntity target, Vec3 before, Vec3 after) {
        double radius = getBbWidth() * 0.5;
        if (!target.isMultipartEntity()) {
            AABB bounds = target.getBoundingBox().inflate(radius);
            return bounds.contains(before) || bounds.clip(before, after).isPresent() ? target : null;
        }
        // A different part of the same target may cross the path before the tracked part.
        return TargetContacts.nearestRay(level(), this, before, after, new AABB(before, after).inflate(radius),
                radius, (contact, body) -> body == target).map(hit -> hit.contact()).orElse(null);
    }

    private void hit(ServerLevel level, LivingEntity owner, LivingEntity target, Entity contact, Vec3 direction) {
        if (contact.hurt(ShootingDamage.withoutKnockback(ShootingDamage.GO_BEYOND, this, owner),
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
        targetPartId = tag.hasUUID("TargetPart") ? tag.getUUID("TargetPart") : null;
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
        if (targetPartId != null) {
            tag.putUUID("TargetPart", targetPartId);
        }
        tag.putInt("Age", tickCount);
    }
}
