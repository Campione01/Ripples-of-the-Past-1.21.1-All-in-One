package rotp.addons.thefool.entity;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

import javax.annotation.Nullable;

import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import rotp.addons.thefool.TheFoolAddon;
import rotp.addons.thefool.sand.SandUtil;

/** A sand spike: it rises for 8 ticks, strikes once at age 8 and crumbles at 24. One hit per target over a whole cast. */
public class SandSpikeEntity extends Entity {
    public static final int WARMUP = 8;
    public static final int LIFETIME = 24;
    @Nullable private UUID ownerId;
    private float damage;
    private final Set<Integer> alreadyHit = new HashSet<>();
    @Nullable private Set<Integer> sharedHits;

    public SandSpikeEntity(EntityType<? extends SandSpikeEntity> type, Level level) {
        super(type, level);
        noPhysics = true;
    }

    public SandSpikeEntity(Level level, LivingEntity owner, double x, double y, double z, float damage, @Nullable Set<Integer> sharedHits) {
        this(TheFoolAddon.SAND_SPIKE.get(), level);
        this.ownerId = owner.getUUID();
        this.damage = damage;
        this.sharedHits = sharedHits;
        setPos(x, y, z);
    }

    public int getRise() {
        return Math.min(tickCount, WARMUP);
    }

    @Nullable
    public UUID getOwnerId() {
        return ownerId;
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {}

    @Override
    public void tick() {
        super.tick();
        Level level = level();
        if (level.isClientSide()) {
            if (tickCount < WARMUP) {
                level.addParticle(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.SAND.defaultBlockState()),
                        getX() + (random.nextDouble() - 0.5) * 0.6, getY(), getZ() + (random.nextDouble() - 0.5) * 0.6,
                        0.0, 0.1, 0.0);
            }
            return;
        }
        if (tickCount == WARMUP) {
            strike((ServerLevel) level);
        }
        if (tickCount >= LIFETIME) {
            SandUtil.sandBurst(level, getX(), getY() + 0.8, getZ(), 10, 0.3, 0.05);
            discard();
        }
    }

    private void strike(ServerLevel level) {
        Entity ownerEntity = ownerId != null ? level.getEntity(ownerId) : null;
        LivingEntity owner = ownerEntity instanceof LivingEntity living ? living : null;
        AABB box = new AABB(getX() - 0.6, getY(), getZ() - 0.6, getX() + 0.6, getY() + 2.0, getZ() + 0.6);
        for (LivingEntity target : level.getEntitiesOfClass(LivingEntity.class, box)) {
            if (ownerId != null && target.getUUID().equals(ownerId)) {
                continue;
            }
            if (target instanceof SandCloneEntity clone && ownerId != null && ownerId.equals(clone.getOwnerId())) {
                continue;
            }
            if (target instanceof Player player && (player.isCreative() || player.isSpectator())) {
                continue;
            }
            Set<Integer> hits = sharedHits != null ? sharedHits : alreadyHit;
            if (hits.add(target.getId())) {
                DamageSource src = owner instanceof Player player ? damageSources().playerAttack(player)
                        : owner != null ? damageSources().mobAttack(owner) : damageSources().generic();
                target.hurt(src, damage);
                target.setDeltaMovement(target.getDeltaMovement().add(0.0, 0.35, 0.0));
                target.hurtMarked = true;
            }
        }
        SandUtil.sandBurst(level, getX(), getY() + 1.0, getZ(), 14, 0.3, 0.08);
        SandUtil.crumbleSound(level, getX(), getY(), getZ());
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag nbt) {
        if (nbt.hasUUID("Owner")) {
            ownerId = nbt.getUUID("Owner");
        }
        damage = nbt.getFloat("Damage");
        tickCount = nbt.getInt("Age");
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag nbt) {
        if (ownerId != null) {
            nbt.putUUID("Owner", ownerId);
        }
        nbt.putFloat("Damage", damage);
        nbt.putInt("Age", tickCount);
    }

    @Override
    public boolean isPickable() {
        return false;
    }
}
