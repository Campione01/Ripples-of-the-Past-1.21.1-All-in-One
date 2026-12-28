package rotp.addons.sugarmountain;

import java.util.UUID;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Its expiry runs in server game time even if the sapling's chunk unloads. */
public final class PortableSpring extends Entity {
    public static final int LIFETIME = 1200;
    private UUID owner;

    PortableSpring(EntityType<? extends PortableSpring> type, Level level) {
        super(type, level);
        noPhysics = true;
        setNoGravity(true);
    }

    public static boolean plant(LivingEntity user, BlockPos ground) {
        if (!(user.level() instanceof ServerLevel level) || !user.isAlive()) {
            return false;
        }
        BlockPos source = ground.above();
        if (!level.isInWorldBounds(source) || !level.getWorldBorder().isWithinBounds(source)
                || !level.isPositionEntityTicking(source) || !level.hasChunkAt(source)
                || !level.getBlockState(ground).isFaceSturdy(level, ground, Direction.UP)
                || !level.getBlockState(source).canBeReplaced() || !level.getFluidState(source).isEmpty()
                || !level.getEntitiesOfClass(PortableSpring.class, new AABB(source),
                        spring -> !user.getUUID().equals(spring.owner)).isEmpty()) {
            return false;
        }

        PortableSpring spring = new PortableSpring(Guardian.PORTABLE_SPRING.get(), level);
        spring.owner = user.getUUID();
        spring.setPos(Vec3.atBottomCenterOf(source));
        if (!level.addFreshEntity(spring)) {
            return false;
        }
        PortableSpringIndex.get(level).replace(level, spring.owner, new PortableSpringIndex.Site(
                GlobalPos.of(level.dimension(), source), spring.getUUID(), level.getGameTime() + LIFETIME));
        return true;
    }

    @Override
    public void tick() {
        super.tick();
        if (!(level() instanceof ServerLevel level)) {
            return;
        }
        BlockPos pos = blockPosition();
        GlobalPos source = GlobalPos.of(level.dimension(), pos);
        if (!PortableSpringIndex.get(level).active(owner, source, getUUID(), level.getGameTime())
                || !level.getBlockState(pos.below()).isFaceSturdy(level, pos.below(), Direction.UP)
                || !level.getBlockState(pos).canBeReplaced() || !level.getFluidState(pos).isEmpty()) {
            discard();
            return;
        }
        if (tickCount % 8 == 0) {
            level.sendParticles(ParticleTypes.SPLASH, getX(), getY() + 0.10D, getZ(), 1, 0.15D, 0.02D, 0.15D, 0.01D);
        }
        AABB pool = new AABB(getX() - 0.45D, getY(), getZ() - 0.45D,
                getX() + 0.45D, getY() + 0.2D, getZ() + 0.45D);
        for (ItemEntity drop : level.getEntitiesOfClass(ItemEntity.class, pool, ItemEntity::isAlive)) {
            SpringTrial.offer(level, pos, drop, true);
        }
    }

    @Override
    public void remove(RemovalReason reason) {
        if (reason.shouldDestroy() && level() instanceof ServerLevel level && owner != null) {
            PortableSpringIndex.get(level).forget(owner, getUUID());
        }
        super.remove(reason);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {}

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        if (owner != null) {
            tag.putUUID("Owner", owner);
        }
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        owner = tag.hasUUID("Owner") ? tag.getUUID("Owner") : null;
    }
}
