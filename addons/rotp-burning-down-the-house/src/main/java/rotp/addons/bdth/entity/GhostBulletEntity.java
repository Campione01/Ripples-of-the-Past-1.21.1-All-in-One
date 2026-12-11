package rotp.addons.bdth.entity;

import java.util.HashSet;
import java.util.Set;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import rotp.addons.bdth.BdthAddon;
import rotp.addons.bdth.event.GhostBulletPassThroughEvent;
import rotp.core.customobjects.entity_projectile.ModdedProjectileEntity;
import rotp.core.subsystems.target.ActionTarget;

public class GhostBulletEntity extends ModdedProjectileEntity {
    private final Set<Integer> passedThrough = new HashSet<>();

    public GhostBulletEntity(LivingEntity shooter, Level level) {
        super(BdthAddon.GHOST_BULLET.get(), shooter, level);
    }

    public GhostBulletEntity(EntityType<? extends GhostBulletEntity> type, Level level) {
        super(type, level);
    }

    @Override
    public int ticksLifespan() {
        return 40;
    }

    @Override
    protected float getBaseDamage() {
        return 0.0F;
    }

    @Override
    protected float getMaxHardnessBreakable() {
        return -1.0F;
    }

    @Override
    public boolean standDamage() {
        return true;
    }

    @Override
    protected boolean canHitEntity(Entity entity) {
        return entity instanceof GhostObjectEntity && super.canHitEntity(entity);
    }

    @Override
    public void tick() {
        super.tick();
        if (!level().isClientSide() && isAlive()) {
            for (LivingEntity target : level().getEntitiesOfClass(LivingEntity.class, getBoundingBox().inflate(0.15),
                    e -> e.isAlive() && e != getOwner() && !e.isSpectator())) {
                if (!passedThrough.add(target.getId())) continue;
                GhostBulletPassThroughEvent event = new GhostBulletPassThroughEvent(this, target);
                NeoForge.EVENT_BUS.post(event);
                if (event.isHandled()) continue;
                ((ServerLevel) level()).sendParticles(ParticleTypes.END_ROD, getX(), getY(), getZ(), 6, 0.1, 0.1, 0.1, 0.03);
            }
        }
    }

    @Override
    protected boolean hurtTarget(Entity target, LivingEntity owner) {
        return false;
    }

    @Override
    protected void onHitEntity(EntityHitResult result) {
        Entity target = result.getEntity();
        if (!level().isClientSide() && target instanceof GhostObjectEntity) {
            Vec3 push = getDeltaMovement().normalize().scale(0.6);
            target.setPos(target.getX() + push.x, target.getY(), target.getZ() + push.z);
            level().playSound(null, target.getX(), target.getY(), target.getZ(), SoundEvents.GLASS_BREAK, SoundSource.NEUTRAL,
                    0.4F, 1.8F);
            Vec3 hit = result.getLocation();
            ((ServerLevel) level()).sendParticles(ParticleTypes.CRIT, hit.x, hit.y, hit.z, 8, 0.1, 0.1, 0.1, 0.1);
        }
        super.onHitEntity(result);
    }

    @Override
    protected void breakProjectile(ActionTarget.TargetType targetType, HitResult hitTarget) {
        if (!level().isClientSide()) {
            ((ServerLevel) level()).sendParticles(ParticleTypes.SOUL, getX(), getY(), getZ(), 4, 0.05, 0.05, 0.05, 0.02);
        }
        super.breakProjectile(targetType, hitTarget);
    }
}
