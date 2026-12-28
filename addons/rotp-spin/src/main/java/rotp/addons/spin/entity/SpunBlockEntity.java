package rotp.addons.spin.entity;

import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import rotp.addons.spin.SpinAddon;
import rotp.addons.spin.cholla.ChollaBlock;
import rotp.addons.spin.cholla.ChollaBlockEntity;
import rotp.addons.spin.cholla.ChollaContent;
import rotp.addons.spin.cholla.ChollaLessons;
import rotp.addons.spin.cholla.ChollaVolley;
import rotp.addons.spin.config.ChollaConfig;
import rotp.addons.spin.config.ChollaLessonConfig;
import rotp.addons.spin.config.SpinConfig;
import rotp.addons.spin.power.SpinData;

public final class SpunBlockEntity extends SpunProjectileEntity {
    private static final EntityDataAccessor<BlockState> BLOCK =
            SynchedEntityData.defineId(SpunBlockEntity.class, EntityDataSerializers.BLOCK_STATE);
    private static final EntityDataAccessor<Boolean> FRAGMENT =
            SynchedEntityData.defineId(SpunBlockEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDimensions FRAGMENT_SIZE = EntityDimensions.fixed(0.25F, 0.25F);
    private boolean payloadCommitted;
    private boolean canDropLoot;
    private int chollaNeedles;
    private int shedTicks;

    public SpunBlockEntity(EntityType<? extends SpunBlockEntity> type, Level level) {
        super(type, level);
    }

    private SpunBlockEntity(ServerLevel level, LivingEntity thrower, BlockState state) {
        super(SpinAddon.SPUN_BLOCK.get(), level, thrower, new ItemStack(state.getBlock()), SpinConfig.BLOCK_SPIN_DAMAGE.get());
        entityData.set(BLOCK, state);
        pickup = Pickup.DISALLOWED;
    }

    public static SpunBlockEntity prepare(ServerLevel level, LivingEntity thrower, BlockState state) {
        SpunBlockEntity projectile = new SpunBlockEntity(level, thrower, state);
        projectile.shootFromRotation(thrower, thrower.getXRot(), thrower.getYRot(), 0,
                SpinConfig.BLOCK_SPIN_VELOCITY.get().floatValue(), SpinConfig.BALL_INACCURACY.get().floatValue());
        return projectile;
    }

    public static SpunBlockEntity shard(ServerLevel level, LivingEntity owner, Entity origin, BlockState state) {
        SpunBlockEntity projectile = new SpunBlockEntity(level, owner, state);
        projectile.entityData.set(FRAGMENT, true);
        projectile.setBaseDamage(2);
        var eye = origin.getEyePosition();
        projectile.setPos(eye.x, eye.y, eye.z);
        projectile.shootFromRotation(origin, origin.getXRot(), origin.getYRot(), 0, 1.0F, 10.0F);
        return projectile;
    }

    /** An intact block item has a full reserve. Uprooted plants pass their exact remaining stock instead. */
    public void commitPayload(boolean spentSource) {
        commitPayload(spentSource, getBlockState().is(ChollaContent.CACTUS.get()) ? ChollaConfig.MAX_NEEDLES.get() : 0);
    }

    public void commitPayload(boolean spentSource, int needles) {
        if (level().isClientSide() || isFragment() || payloadCommitted || isRemoved()) {
            return;
        }
        payloadCommitted = true;
        if (isThrownCholla()) {
            // A recovered block item would regain all the needles it just fired.
            pickup = Pickup.DISALLOWED;
            setChollaNeedles(needles);
            return;
        }
        canDropLoot = spentSource;
        if (spentSource && getOwner() instanceof Player player && !new ItemStack(getBlockState().getBlock()).isEmpty()) {
            pickup = player.hasInfiniteMaterials() ? Pickup.CREATIVE_ONLY : Pickup.ALLOWED;
        }
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(BLOCK, Blocks.AIR.defaultBlockState()).define(FRAGMENT, false);
    }

    @Override
    public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
        super.onSyncedDataUpdated(key);
        if (FRAGMENT.equals(key)) refreshDimensions();
    }

    public boolean isFragment() {
        return entityData.get(FRAGMENT);
    }

    @Override
    public EntityDimensions getDimensions(Pose pose) {
        return isFragment() ? FRAGMENT_SIZE : super.getDimensions(pose);
    }

    @Override
    protected double getDefaultGravity() {
        return isFragment() ? 0.015D : super.getDefaultGravity();
    }

    public BlockState getBlockState() {
        return entityData.get(BLOCK);
    }

    private boolean isThrownCholla() {
        return payloadCommitted && getBlockState().is(ChollaContent.CACTUS.get());
    }

    @Override
    public void setOwner(@Nullable Entity owner) {
        super.setOwner(owner);
        if (isThrownCholla()) pickup = Pickup.DISALLOWED;
    }

    private void setChollaNeedles(int count) {
        chollaNeedles = Mth.clamp(count, 0, ChollaConfig.MAX_NEEDLES.get());
        entityData.set(BLOCK, getBlockState().setValue(ChollaBlock.BARBS, ChollaBlockEntity.barbs(chollaNeedles)));
    }

    @Override
    public void tick() {
        super.tick();
        if (!(level() instanceof ServerLevel server) || isRemoved() || inGround || chollaNeedles <= 0 || !isThrownCholla()) return;
        int interval = ChollaLessonConfig.SHED_INTERVAL_TICKS.get();
        if (interval > 0 && ++shedTicks >= interval) {
            shedTicks = 0;
            releaseNeedles(server, getBoundingBox().getCenter(), ChollaLessonConfig.SHED_NEEDLES.get());
        }
    }

    @Override
    protected void onHit(HitResult hit) {
        if (level() instanceof ServerLevel server && !isRemoved() && isThrownCholla()) {
            // The lower face of a solid block belongs to its collision box. Start the burst in open air.
            Vec3 origin = hit instanceof BlockHitResult block ? hit.getLocation().relative(block.getDirection(), 0.01)
                    : hit instanceof EntityHitResult entity ? entity.getEntity().getBoundingBox().getCenter() : hit.getLocation();
            releaseNeedles(server, origin, chollaNeedles);
        }
        super.onHit(hit);
    }

    private void releaseNeedles(ServerLevel server, Vec3 origin, int requested) {
        if (requested <= 0 || !ChollaLessons.canThrow() || !(getOwner() instanceof LivingEntity owner)) return;
        int available = Math.min(chollaNeedles, ChollaConfig.MAX_NEEDLES.get());
        int amount = Math.min(requested, available);
        setChollaNeedles(available - amount);
        ChollaVolley.thrown(server, origin, owner, getUUID(), amount);
    }

    @Override
    protected void onSuccessfulHit(Entity target, Entity owner) {
        if (payloadCommitted && owner instanceof LivingEntity living) {
            SpinData.practiceHit(living, target);
        }
    }

    @Override
    protected void changeMovementAfterHit() {
        dropAndDiscard(blockPosition());
    }

    @Override
    protected void onHitBlock(BlockHitResult hit) {
        dropAndDiscard(hit.getBlockPos().relative(hit.getDirection()));
    }

    private void dropAndDiscard(BlockPos pos) {
        if (level() instanceof ServerLevel server && !isRemoved()) {
            if (payloadCommitted && canDropLoot) {
                Block.dropResources(getBlockState(), server, pos);
            }
            discard();
        }
    }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.put("Block", NbtUtils.writeBlockState(getBlockState()));
        tag.putBoolean("PayloadCommitted", payloadCommitted);
        tag.putBoolean("CanDropLoot", canDropLoot);
        tag.putBoolean("Fragment", isFragment());
        if (isThrownCholla()) {
            tag.putInt("ChollaNeedles", chollaNeedles);
            tag.putInt("ChollaShedTicks", shedTicks);
        }
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        if (tag.contains("Block", CompoundTag.TAG_COMPOUND)) {
            entityData.set(BLOCK, NbtUtils.readBlockState(level().holderLookup(Registries.BLOCK), tag.getCompound("Block")));
        }
        entityData.set(FRAGMENT, tag.getBoolean("Fragment"));
        payloadCommitted = !isFragment() && tag.getBoolean("PayloadCommitted");
        canDropLoot = payloadCommitted && !isThrownCholla() && tag.getBoolean("CanDropLoot");
        if (isThrownCholla()) {
            setChollaNeedles(tag.getInt("ChollaNeedles"));
            shedTicks = Mth.clamp(tag.getInt("ChollaShedTicks"), 0, ChollaLessonConfig.SHED_INTERVAL_TICKS.get());
        }
        if (!canDropLoot) {
            pickup = Pickup.DISALLOWED;
        }
    }
}
