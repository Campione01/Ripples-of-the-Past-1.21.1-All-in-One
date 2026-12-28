package rotp.addons.thefool.entity;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import rotp.addons.thefool.TheFoolAddon;
import rotp.addons.thefool.TheFoolConfig;
import rotp.addons.thefool.sand.SandUtil;
import rotp.core.api.stand.StandUserSize;
import rotp.core.customobjects.entity_projectile.ModdedProjectileEntity;

/** The user's straight, gravity-free sand shot: physical damage, no Stand damage or debuffs, breaks no block. */
public class SandBulletEntity extends ModdedProjectileEntity {
    public static final float SPEED = 1.6F;

    public SandBulletEntity(EntityType<? extends SandBulletEntity> type, Level level) {
        super(type, level);
    }

    public SandBulletEntity(LivingEntity shooter, Level level) {
        super(TheFoolAddon.SAND_BULLET.get(), shooter, level);
    }

    @Override
    protected float getBaseDamage() {
        return TheFoolConfig.COMMON.bulletDamage.get().floatValue();
    }

    @Override
    protected float getMaxHardnessBreakable() {
        return -1.0F;
    }

    @Override
    public boolean standDamage() {
        return false;
    }

    @Override
    protected boolean debuffsFromStand() {
        return false;
    }

    @Override
    public int ticksLifespan() {
        return (int) Math.ceil(TheFoolConfig.COMMON.bulletRangeBlocks.get()
                * StandUserSize.stand(getOwner()).rangeScale() / SPEED) + 1;
    }

    @Override
    protected boolean hasGravity() {
        return false;
    }

    @Override
    public void tick() {
        super.tick();
        if (level().isClientSide() && tickCount % 2 == 0) {
            level().addParticle(ParticleTypes.CRIT, getX(), getY(), getZ(), 0.0, 0.0, 0.0);
        }
    }

    @Override
    protected void afterEntityHit(EntityHitResult result, boolean entityHurt) {
        SandUtil.sandBurst(level(), getX(), getY(), getZ(), 8, 0.15, 0.05);
    }

    @Override
    protected void afterBlockHit(BlockHitResult result, boolean blockDestroyed) {
        SandUtil.sandBurst(level(), getX(), getY(), getZ(), 6, 0.1, 0.03);
    }
}
