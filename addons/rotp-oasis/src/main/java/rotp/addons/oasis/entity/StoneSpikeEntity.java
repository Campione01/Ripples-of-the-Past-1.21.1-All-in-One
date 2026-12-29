package rotp.addons.oasis.entity;

import javax.annotation.Nullable;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import rotp.addons.oasis.OasisAddon;
import rotp.addons.oasis.OasisSpec;
import rotp.core.customobjects.entity_projectile.BlockShardEntity;
import rotp.core.subsystems.target.ActionTarget.TargetType;

/** A spike of the ground on its way down. It waits high up until its time, falls, and stands where it struck until it crumbles. */
public final class StoneSpikeEntity extends BlockShardEntity {
    private static final EntityDataAccessor<Boolean> STANDS =
            SynchedEntityData.defineId(StoneSpikeEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Boolean> WAITS =
            SynchedEntityData.defineId(StoneSpikeEntity.class, EntityDataSerializers.BOOLEAN);
    private static final String WAITS_TICKS = "WaitsTicks";
    private static final String STOOD_TICKS = "StoodTicks";
    private static final String STANDS_NOW = "Stands";
    private static final String BLOCKS_PER_TICK = "BlocksPerTick";

    @Nullable private Volley volley;
    private int waitsTicks;
    private int stoodTicks;
    private double blocksPerTick;

    public StoneSpikeEntity(EntityType<? extends StoneSpikeEntity> type, Level level) {
        super(type, level);
    }

    public StoneSpikeEntity(LivingEntity wearer, Level level, BlockState ground, Volley volley, int waitsTicks, double blocksPerTick) {
        super(OasisAddon.STONE_SPIKE.get(), wearer, level, ground);
        this.volley = volley;
        this.blocksPerTick = blocksPerTick;
        this.waitsTicks = waitsTicks;
        entityData.set(WAITS, waitsTicks > 0);
    }

    /** Whether it has struck the ground and stands in it. */
    public boolean stands() {
        return entityData.get(STANDS);
    }

    /** Whether it is still up there, where nobody sees it. */
    public boolean waits() {
        return entityData.get(WAITS);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(STANDS, false);
        builder.define(WAITS, false);
    }

    @Override
    public int ticksLifespan() {
        return OasisSpec.SPIKES_WAIT_TICKS + OasisSpec.SPIKES_FALL_TICKS * 2 + OasisSpec.SPIKES_STAND_TICKS;
    }

    @Override
    protected float getBaseDamage() {
        return OasisSpec.SPIKE_DAMAGE;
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
    public void tick() {
        if (waits() || stands()) {
            baseTick();
            if (level().isClientSide()) {
                return;
            }
            if (waits() && --waitsTicks <= 0) {
                entityData.set(WAITS, false);
                setDeltaMovement(0, -blocksPerTick, 0);
                hasImpulse = true;
            }
            else if (stands() && ++stoodTicks > OasisSpec.SPIKES_STAND_TICKS) {
                discard();
            }
            return;
        }
        super.tick();
    }

    @Override
    protected void onHitEntity(EntityHitResult hit) {
        if (volley != null) {
            volley.hit(hit.getEntity());
        }
        super.onHitEntity(hit);
    }

    @Override
    protected void onHitBlock(BlockHitResult hit) {
        super.onHitBlock(hit);
        if (!level().isClientSide()) {
            setPos(hit.getLocation());
            setDeltaMovement(Vec3.ZERO);
            entityData.set(STANDS, true);
            level().playSound(null, getX(), getY(), getZ(), OasisAddon.SPIKE_LAND.get(), getSoundSource(), 0.8F, 1);
        }
    }

    // On a body it breaks, in the ground it stays.
    @Override
    protected void breakProjectile(TargetType type, HitResult hit) {
        if (type != TargetType.BLOCK) {
            super.breakProjectile(type, hit);
        }
    }

    // It has come to rest: the step it was hit in must not carry it on.
    @Override
    protected void moveProjectile() {
        if (!stands()) {
            super.moveProjectile();
        }
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putInt(WAITS_TICKS, waitsTicks);
        tag.putInt(STOOD_TICKS, stoodTicks);
        tag.putBoolean(STANDS_NOW, stands());
        tag.putDouble(BLOCKS_PER_TICK, blocksPerTick);
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        waitsTicks = tag.getInt(WAITS_TICKS);
        stoodTicks = tag.getInt(STOOD_TICKS);
        blocksPerTick = tag.getDouble(BLOCKS_PER_TICK);
        entityData.set(WAITS, waitsTicks > 0);
        entityData.set(STANDS, tag.getBoolean(STANDS_NOW));
    }
}
