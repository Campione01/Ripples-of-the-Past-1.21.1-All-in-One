package rotp.addons.thefool.entity;

import rotp.core.api.entity.TargetContacts;
import rotp.core.api.interplay.Elements;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.world.damagesource.DamageTypes;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

import javax.annotation.Nullable;

import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import rotp.addons.thefool.TheFoolAddon;
import rotp.addons.thefool.sand.SandUtil;
import rotp.core.api.stand.StandUserSize;

/** A sand spike: it rises for 8 ticks, strikes once at age 8 and crumbles at 24. One hit per target over a whole cast. */
public class SandSpikeEntity extends Entity {
    public static final int WARMUP = 8;
    public static final int LIFETIME = 24;
    private static final EntityDataAccessor<Float> SIZE =
            SynchedEntityData.defineId(SandSpikeEntity.class, EntityDataSerializers.FLOAT);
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
        entityData.set(SIZE, StandUserSize.moveSizeScale(owner));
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
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(SIZE, 1.0F);
    }

    /** The size of its caster's moves when it was raised. */
    public float getSize() {
        return entityData.get(SIZE);
    }

    @Override
    public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
        super.onSyncedDataUpdated(key);
        if (SIZE.equals(key)) {
            refreshDimensions();
        }
    }

    @Override
    public EntityDimensions getDimensions(Pose pose) {
        return super.getDimensions(pose).scale(getSize());
    }

    @Override
    public void tick() {
        super.tick();
        Level level = level();
        if (level.isClientSide()) {
            if (tickCount < WARMUP) {
                level.addParticle(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.SAND.defaultBlockState()),
                        getX() + (random.nextDouble() - 0.5) * 0.6 * getSize(), getY(),
                        getZ() + (random.nextDouble() - 0.5) * 0.6 * getSize(),
                        0.0, 0.1, 0.0);
            }
            return;
        }
        if (tickCount == WARMUP) {
            strike((ServerLevel) level);
        }
        if (tickCount >= LIFETIME) {
            SandUtil.sandBurst(level, getX(), getY() + 0.8 * getSize(), getZ(), 10, 0.3 * getSize(), 0.05);
            discard();
        }
    }

    private void strike(ServerLevel level) {
        Entity ownerEntity = ownerId != null ? level.getEntity(ownerId) : null;
        LivingEntity owner = ownerEntity instanceof LivingEntity living ? living : null;
        double side = 0.6 * getSize();
        AABB box = new AABB(getX() - side, getY(), getZ() - side, getX() + side, getY() + 2.0 * getSize(), getZ() + side);
        for (var hit : TargetContacts.partContacts(level, box, position(),
                (contact, body) -> body instanceof LivingEntity)) {
            LivingEntity target = (LivingEntity) hit.owner();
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
                var type = owner instanceof Player ? DamageTypes.PLAYER_ATTACK
                        : owner != null ? DamageTypes.MOB_ATTACK : DamageTypes.GENERIC;
                Elements.hurtAs(hit.contact(), type, damage, owner, this);
                target.setDeltaMovement(target.getDeltaMovement().add(0.0, 0.35, 0.0));
                target.hurtMarked = true;
            }
        }
        SandUtil.sandBurst(level, getX(), getY() + getSize(), getZ(), 14, 0.3 * getSize(), 0.08);
        SandUtil.crumbleSound(level, getX(), getY(), getZ());
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag nbt) {
        if (nbt.hasUUID("Owner")) {
            ownerId = nbt.getUUID("Owner");
        }
        damage = nbt.getFloat("Damage");
        tickCount = nbt.getInt("Age");
        entityData.set(SIZE, nbt.contains("Size") ? nbt.getFloat("Size") : 1.0F);
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag nbt) {
        if (ownerId != null) {
            nbt.putUUID("Owner", ownerId);
        }
        nbt.putFloat("Damage", damage);
        nbt.putInt("Age", tickCount);
        nbt.putFloat("Size", getSize());
    }

    @Override
    public boolean isPickable() {
        return false;
    }
}
