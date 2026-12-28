package rotp.addons.novemberrain.entity;

import rotp.core.powersystem.standpower.entity.StandEntity;

import rotp.addons.novemberrain.NovemberRainAddon;
import rotp.addons.novemberrain.ability.RainBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.ThrowableProjectile;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;

/**
 * The remake's rain_drop (RainDropEntity): a throwable without gravity that lives 20 ticks and hurts the first entity it
 * meets that is neither its thrower nor a Stand. A block it meets takes ordinary rain's damage (RainBlocks.dropHit): a
 * dry sponge is soaked, a single slab shatters with its drop where the server lets the thrower break it, anything else
 * stays (the remake broke any block of hardness 10 or less; only the rain thread digs now).
 */
public class RainDropEntity extends ThrowableProjectile {
    public static final float DEFAULT_DAMAGE = 3.5F;
    public static final int LIFETIME_TICKS = 20;

    private float damage = DEFAULT_DAMAGE;

    public RainDropEntity(EntityType<? extends RainDropEntity> type, Level level) {
        super(type, level);
    }

    public RainDropEntity(Level level, LivingEntity owner) {
        super(NovemberRainAddon.RAIN_DROP.get(), owner, level);
        setNoGravity(true);
    }

    public void setDamage(float damage) {
        this.damage = damage;
    }

    public float getDamage() {
        return damage;
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {}

    // the remake replaced the whole of onHit
    @Override
    protected void onHit(HitResult result) {
        if (level().isClientSide()) {
            return;
        }
        if (hitsWaterFirst(result.getLocation())) {
            discard();
            return;
        }
        if (result.getType() == HitResult.Type.ENTITY) {
            Entity target = ((EntityHitResult) result).getEntity();
            Entity owner = getOwner();
            if (target != owner && !(target instanceof StandEntity)) {
                target.hurt(damageSources().thrown(this, owner), damage);
                discard();
            }
        }
        else if (result.getType() == HitResult.Type.BLOCK) {
            BlockPos pos = ((BlockHitResult) result).getBlockPos();
            if (getOwner() instanceof LivingEntity thrower) {
                RainBlocks.dropHit(level(), pos, this, thrower);
            }
            discard();
        }
    }

    private boolean hitsWaterFirst(Vec3 end) {
        BlockHitResult first = level().clip(new ClipContext(position(), end,
                ClipContext.Block.COLLIDER, ClipContext.Fluid.WATER, this));
        return first.getType() == HitResult.Type.BLOCK
                && level().getFluidState(first.getBlockPos()).is(FluidTags.WATER)
                && first.getLocation().distanceToSqr(position()) < end.distanceToSqr(position());
    }

    @Override
    public void tick() {
        boolean crossedWater = !level().isClientSide() && hitsWaterFirst(position().add(getDeltaMovement()));
        super.tick();
        if (crossedWater || tickCount > LIFETIME_TICKS) {
            discard();
        }
    }
}
