package rotp.addons.softandwet.entity;

import java.util.Optional;
import java.util.UUID;

import javax.annotation.Nullable;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.TraceableEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import rotp.addons.softandwet.SoftAndWetAddon;
import rotp.addons.softandwet.SoftAndWetTuning;
import rotp.addons.softandwet.encasement.Encasement;
import rotp.core.api.stand.StandNullificationEvent;
import rotp.core.powersystem.standpower.StandPower;

public final class EncasementBubbleEntity extends Entity implements TraceableEntity {
    private static final byte PLACED = 0;
    private static final byte FRIENDLY = 1;
    private static final byte HOSTILE = 2;
    private static final EntityDataAccessor<Optional<UUID>> OWNER = SynchedEntityData.defineId(
            EncasementBubbleEntity.class, EntityDataSerializers.OPTIONAL_UUID);
    private static final EntityDataAccessor<Integer> OCCUPANT = SynchedEntityData.defineId(
            EncasementBubbleEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Byte> MODE = SynchedEntityData.defineId(
            EncasementBubbleEntity.class, EntityDataSerializers.BYTE);
    private static final EntityDataAccessor<Float> RISE_CEILING = SynchedEntityData.defineId(
            EncasementBubbleEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Boolean> LIFTING = SynchedEntityData.defineId(
            EncasementBubbleEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Float> PLACED_SCALE = SynchedEntityData.defineId(
            EncasementBubbleEntity.class, EntityDataSerializers.FLOAT);

    @Nullable
    private LivingEntity occupant;
    private int remainingTicks = SoftAndWetTuning.ENCASE_PLACED_TICKS;
    private long lastLiftRequest;

    public EncasementBubbleEntity(EntityType<? extends EncasementBubbleEntity> type, Level level) {
        super(type, level);
        noPhysics = true;
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(OWNER, Optional.empty());
        builder.define(OCCUPANT, -1);
        builder.define(MODE, PLACED);
        builder.define(RISE_CEILING, 0F);
        builder.define(LIFTING, false);
        builder.define(PLACED_SCALE, 1F);
    }

    public void setPlacedScale(float scale) {
        entityData.set(PLACED_SCALE, scale);
    }

    public void setOwner(LivingEntity owner) {
        entityData.set(OWNER, Optional.of(owner.getUUID()));
    }

    @Nullable
    public UUID ownerId() {
        return entityData.get(OWNER).orElse(null);
    }

    @Override
    @Nullable
    public LivingEntity getOwner() {
        UUID owner = ownerId();
        return owner != null && level() instanceof ServerLevel level && level.getEntity(owner) instanceof LivingEntity user
                ? user : null;
    }

    public boolean isOwnedBy(LivingEntity user) {
        return user.getUUID().equals(ownerId());
    }

    @Nullable
    public LivingEntity getOccupant() {
        return occupant;
    }

    public boolean isPlaced() {
        return entityData.get(MODE) == PLACED;
    }

    public boolean isFriendly() {
        return entityData.get(MODE) == FRIENDLY;
    }

    public boolean isLifting() {
        return entityData.get(LIFTING);
    }

    public double riseCeiling() {
        return entityData.get(RISE_CEILING);
    }

    public void attach(LivingEntity target, boolean friendly) {
        occupant = target;
        remainingTicks = friendly ? SoftAndWetTuning.ENCASE_FRIENDLY_TICKS
                : target instanceof Player ? SoftAndWetTuning.ENCASE_HOSTILE_PLAYER_TICKS
                        : SoftAndWetTuning.ENCASE_HOSTILE_MOB_TICKS;
        entityData.set(OCCUPANT, target.getId());
        entityData.set(RISE_CEILING, (float) (target.getY() + SoftAndWetTuning.ENCASE_HOSTILE_RISE_CAP));
        entityData.set(MODE, friendly ? FRIENDLY : HOSTILE);
        follow(target);
    }

    public boolean requestLift() {
        if (isRemoved() || !isFriendly()) {
            return false;
        }
        lastLiftRequest = level().getGameTime();
        entityData.set(LIFTING, true);
        return true;
    }

    public void stopLift() {
        if (isLifting()) {
            entityData.set(LIFTING, false);
            if (occupant != null && !occupant.onGround()) {
                Encasement.slowFall(occupant);
            }
        }
    }

    @Override
    public void tick() {
        super.tick();
        if (level().isClientSide) {
            syncOccupant();
            if (occupant != null) {
                follow(occupant);
            }
            return;
        }

        LivingEntity owner = getOwner();
        StandPower power = owner == null ? null : StandPower.get(owner);
        if (--remainingTicks <= 0 || owner == null || !owner.isAlive()
                || power == null || power.getPowerType() != SoftAndWetAddon.SOFT_AND_WET.get()) {
            pop();
        }
        else if (isPlaced()) {
            for (Mob target : level().getEntitiesOfClass(Mob.class, getBoundingBox(), LivingEntity::isAlive)) {
                if (Encasement.touch(this, owner, target)) {
                    break;
                }
            }
        }
        else if (occupant == null || occupant.level() != level() || !occupant.isAlive()) {
            pop();
        }
        else {
            follow(occupant);
            if (isLifting() && level().getGameTime() - lastLiftRequest > 1) {
                stopLift();
            }
        }
    }

    private void syncOccupant() {
        if (isPlaced()) {
            return;
        }
        Entity entity = level().getEntity(entityData.get(OCCUPANT));
        if (entity instanceof LivingEntity target && target != occupant) {
            release(null);
            occupant = target;
            Encasement.track(target, this);
        }
    }

    private void follow(LivingEntity target) {
        double y = target.getY() + (target.getBbHeight() - getBbHeight()) / 2;
        setPos(target.getX(), y, target.getZ());
    }

    @Override
    public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
        super.onSyncedDataUpdated(key);
        if (MODE.equals(key) || PLACED_SCALE.equals(key)) {
            refreshDimensions();
        }
        if (level().isClientSide && (OCCUPANT.equals(key) || MODE.equals(key))) {
            syncOccupant();
        }
    }

    @Override
    public EntityDimensions getDimensions(Pose pose) {
        return isPlaced() ? super.getDimensions(pose).scale(entityData.get(PLACED_SCALE))
                : EntityDimensions.fixed(SoftAndWetTuning.ENCASE_WRAPPED_SIZE, SoftAndWetTuning.ENCASE_WRAPPED_SIZE);
    }

    @Override
    public boolean isPickable() {
        return !isRemoved();
    }

    @Override
    public InteractionResult interact(Player player, InteractionHand hand) {
        if (!isPlaced()) {
            return InteractionResult.PASS;
        }
        if (level().isClientSide) {
            return InteractionResult.SUCCESS;
        }
        return Encasement.enter(this, player) ? InteractionResult.CONSUME : InteractionResult.PASS;
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        if (!isRemoved() && !isInvulnerableTo(source) && Encasement.breaksBubble(source, amount)) {
            if (!level().isClientSide) {
                pop();
            }
            return true;
        }
        return false;
    }

    public void pop() {
        pop(null);
    }

    public void pop(@Nullable StandNullificationEvent.Others event) {
        if (!isRemoved()) {
            release(event);
            if (level() instanceof ServerLevel level) {
                level.playSound(null, getX(), getY(), getZ(), SoftAndWetAddon.BUBBLE_POP_SOUND.get(),
                        SoundSource.PLAYERS, 1, 1);
            }
            discard();
        }
    }

    private void release(@Nullable StandNullificationEvent.Others event) {
        if (occupant != null) {
            LivingEntity target = occupant;
            occupant = null;
            Encasement.untrack(target, this);
            if (!level().isClientSide && target.level() == level()) {
                Encasement.protectRelease(target, event);
            }
        }
    }

    @Override
    public void remove(RemovalReason reason) {
        release(null);
        super.remove(reason);
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {}

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {}
}
