package rotp.addons.oasis.entity;

import javax.annotation.Nullable;

import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.ProjectileDeflection;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import rotp.addons.oasis.OasisAddon;
import rotp.addons.oasis.OasisSpec;
import rotp.core.customobjects.entity_projectile.BlockShardEntity;
import rotp.core.customobjects.entity_projectile.ModdedProjectileEntity;

/** A piece of the ground out of the wearer's mouth. It turns an arrow or a bullet it meets back to whoever shot it. */
public final class SpatStoneEntity extends BlockShardEntity {
    @Nullable private Volley volley;

    public SpatStoneEntity(EntityType<? extends SpatStoneEntity> type, Level level) {
        super(type, level);
    }

    public SpatStoneEntity(LivingEntity wearer, Level level, BlockState ground, Volley volley) {
        super(OasisAddon.SPAT_STONE.get(), wearer, level, ground);
        this.volley = volley;
    }

    @Override
    public int ticksLifespan() {
        return Mth.ceil(OasisSpec.STONE_RANGE_BLOCKS / OasisSpec.STONE_BLOCKS_PER_TICK);
    }

    @Override
    protected float getBaseDamage() {
        return OasisSpec.STONE_DAMAGE;
    }

    @Override
    protected boolean constVelocity() {
        return true;
    }

    @Override
    protected boolean canHitEntity(Entity entity) {
        return super.canHitEntity(entity) && (volley == null || volley.mayHit(entity));
    }

    @Override
    protected void onHitEntity(EntityHitResult hit) {
        if (volley != null) {
            volley.hit(hit.getEntity());
        }
        super.onHitEntity(hit);
    }

    @Override
    public void tick() {
        if (!level().isClientSide() && turnsBack()) {
            level().playSound(null, getX(), getY(), getZ(), OasisAddon.STONE_HIT.get(), getSoundSource(), 1, 1.2F);
            discard();
            return;
        }
        super.tick();
    }

    private boolean turnsBack() {
        AABB way = getBoundingBox().expandTowards(getDeltaMovement()).inflate(OasisSpec.STONE_MEETS_BLOCKS);
        for (Projectile shot : level().getEntitiesOfClass(Projectile.class, way, this::meets)) {
            Entity shooter = shot.getOwner();
            shot.deflect(backTo(shooter), this, getOwner(), false);
            if (shot instanceof ModdedProjectileEntity modded) {
                modded.setIsDeflected();
            }
            return true;
        }
        return false;
    }

    private boolean meets(Projectile shot) {
        return shot != this && shot.isAlive() && !(shot instanceof SpatStoneEntity) && shot.getOwner() != getOwner()
                && shot.getBbWidth() <= OasisSpec.STONE_TURNS_UP_TO_BLOCKS && shot.getDeltaMovement().lengthSqr() > 0.01
                // One that sticks keeps the speed of its last step.
                && !(shot instanceof AbstractArrow arrow && arrow.inGround)
                && (!(shot instanceof ModdedProjectileEntity modded) || modded.canBeDeflected(this));
    }

    // At its own speed, on which the damage of an arrow hangs.
    private static ProjectileDeflection backTo(@Nullable Entity shooter) {
        return (shot, stone, random) -> {
            double speed = shot.getDeltaMovement().length();
            Vec3 back = shooter != null && shooter.level() == shot.level()
                    ? shooter.getEyePosition().subtract(shot.position()).normalize() : shot.getDeltaMovement().normalize().reverse();
            shot.setDeltaMovement(back.scale(speed));
            shot.setYRot((float) (Mth.atan2(back.x, back.z) * Mth.RAD_TO_DEG));
            shot.setXRot((float) (Mth.atan2(back.y, back.horizontalDistance()) * Mth.RAD_TO_DEG));
            shot.yRotO = shot.getYRot();
            shot.xRotO = shot.getXRot();
            shot.hasImpulse = true;
        };
    }
}
