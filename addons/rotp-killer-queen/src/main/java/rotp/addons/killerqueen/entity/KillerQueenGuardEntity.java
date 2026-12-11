package rotp.addons.killerqueen.entity;

import java.util.UUID;

import javax.annotation.Nullable;

import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.Level;

/**
 * Killer Queen's guard of a Bites the Dust host (DESIGN 3.18): an entity of its own, not the user's Stand, because the
 * host may be far from the user or in another dimension. The server drives it from {@code btd.BitesTheDustGuard};
 * the client draws it from the synced pose, its start, the user's skin and the host.
 */
public class KillerQueenGuardEntity extends PathfinderMob {
    public static final byte POSE_HIDDEN = 0;
    public static final byte POSE_EMERGING = 1;
    public static final byte POSE_IDLE = 2;
    public static final byte POSE_BLOCK = 3;
    public static final byte POSE_PUNCH = 4;
    public static final byte POSE_PUNCH2 = 5;
    public static final byte POSE_BARRAGE = 6;
    public static final byte POSE_HEAVY_PUNCH = 7;
    public static final byte POSE_RETURNING = 8;

    public static final EntityDataAccessor<Byte> DATA_POSE =
            SynchedEntityData.defineId(KillerQueenGuardEntity.class, EntityDataSerializers.BYTE);
    public static final EntityDataAccessor<Integer> DATA_POSE_START =
            SynchedEntityData.defineId(KillerQueenGuardEntity.class, EntityDataSerializers.INT);
    public static final EntityDataAccessor<String> DATA_SKIN =
            SynchedEntityData.defineId(KillerQueenGuardEntity.class, EntityDataSerializers.STRING);
    public static final EntityDataAccessor<Integer> DATA_HOST =
            SynchedEntityData.defineId(KillerQueenGuardEntity.class, EntityDataSerializers.INT);

    @Nullable
    private UUID ownerUuid;

    public KillerQueenGuardEntity(EntityType<? extends KillerQueenGuardEntity> type, Level level) {
        super(type, level);
        setInvulnerable(true);
        setPersistenceRequired();
    }

    public static AttributeSupplier.Builder createAttributes() {
        return PathfinderMob.createMobAttributes()
                .add(Attributes.MAX_HEALTH, 20.0D)
                .add(Attributes.MOVEMENT_SPEED, 0.45D)
                .add(Attributes.FOLLOW_RANGE, 16.0D)
                .add(Attributes.ATTACK_DAMAGE, 1.0D);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(DATA_POSE, POSE_HIDDEN);
        builder.define(DATA_POSE_START, 0);
        builder.define(DATA_SKIN, "");
        builder.define(DATA_HOST, -1);
    }

    public byte guardPose() {
        return entityData.get(DATA_POSE);
    }

    /** Sets the pose and stamps its start with this entity's tick count, so the client plays the clip from there. */
    public void setGuardPose(byte pose) {
        if (entityData.get(DATA_POSE) != pose) {
            entityData.set(DATA_POSE, pose);
            entityData.set(DATA_POSE_START, tickCount);
        }
    }

    public int guardPoseStart() {
        return entityData.get(DATA_POSE_START);
    }

    public String skinId() {
        return entityData.get(DATA_SKIN);
    }

    public void setSkinId(String skin) {
        entityData.set(DATA_SKIN, skin != null ? skin : "");
    }

    public int hostId() {
        return entityData.get(DATA_HOST);
    }

    @Nullable
    public Entity host() {
        int id = hostId();
        return id >= 0 ? level().getEntity(id) : null;
    }

    public void bind(LivingEntity host, @Nullable UUID owner) {
        entityData.set(DATA_HOST, host.getId());
        ownerUuid = owner;
    }

    @Nullable
    public UUID ownerUuid() {
        return ownerUuid;
    }

    @Override
    public boolean isInvulnerableTo(DamageSource source) {
        return !source.is(net.minecraft.tags.DamageTypeTags.BYPASSES_INVULNERABILITY);
    }

    // LivingEntity.hurt returns before its incoming-damage event for an invulnerable entity, so the blows on the guard
    // are handed to Bites the Dust's attack count here
    @Override
    public boolean hurt(DamageSource source, float amount) {
        if (!level().isClientSide() && isInvulnerableTo(source)) {
            rotp.addons.killerqueen.btd.BitesTheDustService.guardAttacked(this, source, amount);
            return false;
        }
        return super.hurt(source, amount);
    }

    @Override
    public boolean isPushable() {
        return false;
    }

    // over its host or beside it, Killer Queen never shoves him (owner G4: it never drives the host)
    @Override
    protected void pushEntities() {}

    @Override
    public boolean removeWhenFarAway(double distance) {
        return false;
    }

    // Rebuilt from the bomb's state whenever it is needed: a saved guard would outlive its binding
    @Override
    public boolean shouldBeSaved() {
        return false;
    }
}
