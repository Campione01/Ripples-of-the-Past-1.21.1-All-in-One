package rotp.addons.bnrwk.entity;

import java.util.UUID;

import javax.annotation.Nullable;

import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.entity.IEntityWithComplexSpawn;
import rotp.addons.bnrwk.BnrwkAddon;
import rotp.addons.bnrwk.BombUtil;
import rotp.addons.bnrwk.PinPause;
import rotp.addons.bnrwk.network.UseKeyTracker;
import rotp.core.api.stand.StandUserSize;
import rotp.core.powersystem.standpower.entity.StandEntity;

/** The donor's clock pin: flies, sticks to a block point or rides an entity, ticks down and blows up with BombUtil's blast. */
public class ClockBombEntity extends Entity implements IEntityWithComplexSpawn {
    public static final int SPRING_TICKS = 12;
    public static final byte STATE_FLYING = 0;
    public static final byte STATE_STUCK = 1;
    public static final byte STATE_ATTACHED = 2;
    public static final double HOLD_RANGE = 12.0;
    public static final float MAX_RADIUS = 8.0F;
    public static final int HOLD_GRACE_TICKS = 6;

    private static final EntityDataAccessor<Integer> FUSE_TOTAL =
            SynchedEntityData.defineId(ClockBombEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> TARGET_ID =
            SynchedEntityData.defineId(ClockBombEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Byte> STATE =
            SynchedEntityData.defineId(ClockBombEntity.class, EntityDataSerializers.BYTE);
    private static final EntityDataAccessor<Direction> FACING =
            SynchedEntityData.defineId(ClockBombEntity.class, EntityDataSerializers.DIRECTION);
    private static final EntityDataAccessor<Boolean> SMALL =
            SynchedEntityData.defineId(ClockBombEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Boolean> HELD =
            SynchedEntityData.defineId(ClockBombEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Integer> HOLDER_ID =
            SynchedEntityData.defineId(ClockBombEntity.class, EntityDataSerializers.INT);

    @Nullable private UUID ownerUUID;
    @Nullable private UUID targetUUID;
    @Nullable private UUID holderUUID;
    // A dropped stack gets a new entity, but its pin keeps its identity through pickup.
    private long pinUid = getUUID().getLeastSignificantBits();
    @Nullable private PinPause pause;
    private int holdGrace;
    private Vec3 attachOffset = Vec3.ZERO;
    private float damage = 18.0F;
    private float radius = 3.0F;

    public ClockBombEntity(EntityType<? extends ClockBombEntity> type, Level level) {
        super(type, level);
        this.noPhysics = true;
    }

    public ClockBombEntity(Level level) {
        this(BnrwkAddon.CLOCK_BOMB.get(), level);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(FUSE_TOTAL, 60);
        builder.define(TARGET_ID, -1);
        builder.define(STATE, STATE_FLYING);
        builder.define(FACING, Direction.UP);
        builder.define(SMALL, false);
        builder.define(HELD, false);
        builder.define(HOLDER_ID, -1);
    }

    public void setOwner(@Nullable LivingEntity owner) {
        this.ownerUUID = owner == null ? null : owner.getUUID();
    }

    @Nullable
    public UUID getOwnerUUID() {
        return ownerUUID;
    }

    @Nullable
    public LivingEntity getOwner() {
        if (ownerUUID != null && level() instanceof ServerLevel serverLevel
                && serverLevel.getEntity(ownerUUID) instanceof LivingEntity living) {
            return living;
        }
        return null;
    }

    public boolean isOwnedBy(@Nullable Entity entity) {
        return entity != null && ownerUUID != null && ownerUUID.equals(entity.getUUID());
    }

    public void configure(float damage, float radius, int fuseTicks, boolean small) {
        this.damage = damage;
        this.radius = radius;
        entityData.set(FUSE_TOTAL, fuseTicks);
        entityData.set(SMALL, small);
    }

    public void launch(Vec3 velocity) {
        entityData.set(STATE, STATE_FLYING);
        setDeltaMovement(velocity);
    }

    public void stickAt(Vec3 point, Direction face) {
        entityData.set(STATE, STATE_STUCK);
        entityData.set(FACING, face);
        entityData.set(TARGET_ID, -1);
        targetUUID = null;
        setDeltaMovement(Vec3.ZERO);
        setCenter(point);
    }

    public void attachTo(Entity target, Vec3 hitPoint, Direction face) {
        attachTo(target, hitPoint, face, true);
    }

    public void attachTo(Entity target, Vec3 hitPoint, Direction face, boolean scaleToSize) {
        entityData.set(STATE, STATE_ATTACHED);
        entityData.set(FACING, face);
        entityData.set(TARGET_ID, target.getId());
        targetUUID = target.getUUID();
        attachOffset = hitPoint.subtract(target.position());
        setDeltaMovement(Vec3.ZERO);
        setCenter(hitPoint);
        if (scaleToSize && !isSmall()) {
            float f = sizeFactor(target);
            damage *= f;
            radius = Math.min(radius * f, MAX_RADIUS * StandUserSize.moveSizeScale(getOwner()));
        }
    }

    public static float sizeFactor(Entity target) {
        if (target instanceof ItemEntity) {
            return 1.0F;
        }
        double volume = target.getBbWidth() * target.getBbWidth() * target.getBbHeight();
        return (float) Mth.clamp(Math.cbrt(volume / 0.648), 0.7, 2.5);
    }

    public byte getState() {
        return entityData.get(STATE);
    }

    public Direction getFacing() {
        return entityData.get(FACING);
    }

    public boolean isSmall() {
        return entityData.get(SMALL);
    }

    public boolean isHeld() {
        return entityData.get(HELD);
    }

    public static boolean hasUseKeyContext(Player player) {
        double searchRange = Math.max(HOLD_RANGE, player.entityInteractionRange() + 1.0);
        return !player.level().getEntitiesOfClass(ClockBombEntity.class, player.getBoundingBox().inflate(searchRange),
                pin -> pin.isAlive() && pin.canUseKey(player)).isEmpty();
    }

    private boolean canUseKey(Player player) {
        return isAttachedTo(player)
                || entityData.get(HOLDER_ID) == player.getId() && isWithinHoldRange(player)
                || isPickable() && player.canInteractWithEntity(this, 1.0);
    }

    private boolean isWithinHoldRange(Player player) {
        return player.distanceToSqr(this) <= HOLD_RANGE * HOLD_RANGE;
    }

    public float getDamage() {
        return damage;
    }

    public float getRadius() {
        return radius;
    }

    @Nullable
    public UUID getTargetUUID() {
        return targetUUID;
    }

    public int getFuseTotal() {
        return entityData.get(FUSE_TOTAL);
    }

    public int getFuseLeft() {
        return entityData.get(FUSE_TOTAL) - tickCount;
    }

    public float getSpringProgress(float partialTick) {
        float left = getFuseLeft() - partialTick;
        return Mth.clamp(1.0F - left / SPRING_TICKS, 0.0F, 1.0F);
    }

    private void setCenter(Vec3 c) {
        setPos(c.x, c.y - getBbHeight() * 0.5, c.z);
    }

    public Vec3 getCenter() {
        return position().add(0, getBbHeight() * 0.5, 0);
    }

    @Override
    public void tick() {
        super.tick();
        switch (getState()) {
            case STATE_FLYING -> tickFlying();
            case STATE_ATTACHED -> tickAttached();
            default -> {}
        }
        if (isRemoved()) {
            return;
        }
        if (!level().isClientSide()) {
            updateHold();
        }

        int left = getFuseLeft();
        if (level().isClientSide()) {
            if (isHeld() && tickCount % 10 == 0) {
                Vec3 c = getCenter();
                level().addParticle(ParticleTypes.ENCHANT, c.x, c.y + 0.2, c.z, 0.0, 0.1, 0.0);
            }
            if (!isHeld() && left <= SPRING_TICKS && left > 0 && tickCount % 2 == 0) {
                Vec3 c = getCenter();
                level().addParticle(ParticleTypes.CRIT, c.x, c.y, c.z, 0.0, 0.12, 0.0);
            }
        }
        else if (!isHeld()) {
            if (left == SPRING_TICKS) {
                playSound(BnrwkAddon.PIN_SPRING.get(), isSmall() ? 0.5F : 1.0F, 1.0F);
            }
            else if (left > SPRING_TICKS) {
                int interval = !isSmall() && left <= 60 ? (left > 30 ? 10 : 5) : 20;
                if (left % interval == 0) {
                    boolean tick = left / interval % 2 == 0;
                    float pitch = 1.0F + (left <= 30 ? 0.08F : 0.0F);
                    playSound(tick ? BnrwkAddon.TICK.get() : BnrwkAddon.TOCK.get(), isSmall() ? 0.35F : 0.8F, pitch);
                }
            }
            // 1.16's -64 was its world bottom less 64, where Entity.baseTick dropped an entity as out of the world
            if (left <= 0 || getY() < level().getMinBuildHeight() - 64.0) {
                explode();
            }
        }
    }

    private void tickFlying() {
        // drag and gravity first: the hit is tested along the very step the pin then takes
        Vec3 motion = getDeltaMovement().scale(0.99).add(0, -0.04, 0);
        setDeltaMovement(motion);
        if (!level().isClientSide()) {
            if (isInWaterOrBubble() || isInLava()) {
                stickAt(getCenter(), Direction.UP);
                return;
            }
            HitResult hit = ProjectileUtil.getHitResultOnMoveVector(this, this::canHitEntity);
            if (hit.getType() == HitResult.Type.BLOCK) {
                BlockHitResult block = (BlockHitResult) hit;
                Direction face = block.getDirection();
                stickAt(block.getLocation().add(face.getStepX() * 0.04, face.getStepY() * 0.04, face.getStepZ() * 0.04), face);
                return;
            }
            if (hit.getType() == HitResult.Type.ENTITY) {
                Entity target = ((EntityHitResult) hit).getEntity();
                attachTo(target, hit.getLocation(), BombUtil.faceFromEntityHit(target, hit.getLocation()));
                return;
            }
        }
        setPos(getX() + motion.x, getY() + motion.y, getZ() + motion.z);
    }

    private void tickAttached() {
        Entity target = level().getEntity(entityData.get(TARGET_ID));
        if (!level().isClientSide()) {
            // the synced id is per session: a saved pin finds its host again by UUID
            if ((target == null || !target.getUUID().equals(targetUUID)) && targetUUID != null
                    && level() instanceof ServerLevel serverLevel) {
                target = serverLevel.getEntity(targetUUID);
                if (target != null) {
                    entityData.set(TARGET_ID, target.getId());
                }
            }
            if (target != null && target.isAlive()) {
                setCenter(target.position().add(attachOffset));
            }
            else {
                stickAt(getCenter(), getFacing());
            }
        }
    }

    @Nullable
    private Player getHolder() {
        if (holderUUID != null && level() instanceof ServerLevel serverLevel
                && serverLevel.getEntity(holderUUID) instanceof Player player) {
            return player;
        }
        return null;
    }

    private boolean isHeldByCarrier() {
        if (getState() == STATE_ATTACHED && targetUUID != null && level() instanceof ServerLevel serverLevel
                && serverLevel.getEntity(targetUUID) instanceof Player carrier && carrier.isAlive()) {
            return carrier.getMainHandItem().isEmpty() && carrier.getOffhandItem().isEmpty()
                    && UseKeyTracker.isDown(carrier);
        }
        return false;
    }

    public long pinUid() { return pinUid; }

    @Nullable
    public PinPause pause() { return pause; }

    public void setPause(@Nullable PinPause value) {
        pause = value;
        if (value != null) value.track(this, "live");
        entityData.set(HELD, value != null || isHeldByCarrier() || holderUUID != null);
    }

    private void updateHold() {
        PinPause pausedThisTick = pause;
        if (pause != null) {
            var server = level().getServer();
            if (server.overworld().getGameTime() >= pause.until()) {
                var ended = pause;
                setPause(null);
                ended.finish(server);
            } else {
                pause.track(this, "live");
            }
        }
        if (isHeldByCarrier()) {
            entityData.set(FUSE_TOTAL, entityData.get(FUSE_TOTAL) + 1);
            entityData.set(HELD, true);
        }
        else if (holderUUID == null) {
            entityData.set(HELD, pause != null);
        }
        else {
            Player holder = getHolder();
            if (holdGrace > 0) {
                holdGrace--;
            }
            boolean valid = holder != null && holder.isAlive() && !holder.isSpectator()
                    && isWithinHoldRange(holder);
            if (valid && (holdGrace > 0 || UseKeyTracker.isDown(holder))) {
                entityData.set(FUSE_TOTAL, entityData.get(FUSE_TOTAL) + 1);
                entityData.set(HELD, true);
            }
            else {
                setHolder(null);
            }
        }
        // Both holds together still stop only one tick of fuse time.
        if (pausedThisTick != null) entityData.set(FUSE_TOTAL, tickCount + pausedThisTick.left());
    }

    private void setHolder(@Nullable Player player) {
        holderUUID = player == null ? null : player.getUUID();
        holdGrace = player == null ? 0 : HOLD_GRACE_TICKS;
        entityData.set(HOLDER_ID, player == null ? -1 : player.getId());
        entityData.set(HELD, player != null || pause != null);
    }

    @Override
    public InteractionResult interact(Player player, InteractionHand hand) {
        if (isSmall() || hand != InteractionHand.MAIN_HAND) {
            return InteractionResult.PASS;
        }
        if (level().isClientSide()) {
            return InteractionResult.SUCCESS;
        }
        if (holderUUID != null && holderUUID.equals(player.getUUID())) {
            holdGrace = HOLD_GRACE_TICKS;
        }
        else {
            setHolder(player);
            playSound(SoundEvents.IRON_DOOR_CLOSE, 0.6F, 1.7F);
        }
        return InteractionResult.CONSUME;
    }

    @Override
    public boolean isPickable() {
        return !isSmall() && getState() != STATE_FLYING;
    }

    @Override
    public boolean skipAttackInteraction(Entity attacker) {
        return true;
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        return false;
    }

    @Override
    public boolean fireImmune() {
        return true;
    }

    public CompoundTag writeStored() {
        CompoundTag tag = new CompoundTag();
        tag.putLong("Detonate", level().getGameTime() + Math.max(getFuseLeft(), 1));
        tag.putFloat("Damage", damage);
        tag.putFloat("Radius", radius);
        if (ownerUUID != null) {
            tag.putUUID("Owner", ownerUUID);
        }
        tag.putLong("Uid", pinUid);
        if (pause != null) pause.save(tag);
        return tag;
    }

    public void readStored(CompoundTag tag, long now) {
        if (tag.contains("Uid")) pinUid = tag.getLong("Uid");
        int fuse = tag.contains(BombUtil.HELD_FUSE_TAG) ? tag.getInt(BombUtil.HELD_FUSE_TAG)
                : (int) (tag.getLong("Detonate") - now);
        pause = PinPause.read(tag);
        if (pause != null && now >= pause.until()) {
            // The pause ran out while the item lay where nothing ticks it: the clock has run since then.
            if (!tag.contains(BombUtil.HELD_FUSE_TAG)) fuse = (int) Math.max(1L, pause.until() + pause.left() - now);
            PinPause ended = pause;
            pause = null;
            if (level().getServer() != null) ended.finish(level().getServer());
        }
        if (pause != null) {
            fuse = pause.left();
            entityData.set(HELD, true);
        }
        configure(tag.getFloat("Damage"), tag.getFloat("Radius"), Math.max(fuse, 1), false);
        ownerUUID = tag.hasUUID("Owner") ? tag.getUUID("Owner") : null;
    }

    public boolean isAttachedTo(Entity e) {
        return getState() == STATE_ATTACHED && (entityData.get(TARGET_ID) == e.getId()
                || targetUUID != null && targetUUID.equals(e.getUUID()));
    }

    private boolean canHitEntity(Entity e) {
        if (!e.isAlive() || e.isSpectator() || e instanceof ClockBombEntity) {
            return false;
        }
        if (!e.isPickable() && !(e instanceof ItemEntity)) {
            return false;
        }
        if (e instanceof StandEntity stand && isOwnedBy(stand.getUser())) {
            return false;
        }
        return tickCount >= 6 || !isOwnedBy(e);
    }

    private void explode() {
        if (level() instanceof ServerLevel serverLevel) {
            if (pause != null) pause.finish(serverLevel.getServer());
            BombUtil.detonate(serverLevel, getCenter(), radius, damage, getOwner(), this, isSmall());
        }
        discard();
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        pause = PinPause.read(tag);
        entityData.set(HELD, pause != null);
        pinUid = tag.contains("Uid") ? tag.getLong("Uid") : getUUID().getLeastSignificantBits();
        if (tag.hasUUID("Owner")) {
            ownerUUID = tag.getUUID("Owner");
        }
        if (tag.hasUUID("Target")) {
            targetUUID = tag.getUUID("Target");
        }
        entityData.set(FUSE_TOTAL, tag.getInt("FuseTotal"));
        entityData.set(STATE, tag.getByte("State"));
        entityData.set(FACING, Direction.from3DDataValue(tag.getByte("Facing")));
        entityData.set(SMALL, tag.getBoolean("Small"));
        tickCount = tag.getInt("Age");
        damage = tag.getFloat("Damage");
        radius = tag.getFloat("Radius");
        attachOffset = new Vec3(tag.getDouble("OffX"), tag.getDouble("OffY"), tag.getDouble("OffZ"));
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        if (pause != null) pause.save(tag);
        tag.putLong("Uid", pinUid);
        if (ownerUUID != null) {
            tag.putUUID("Owner", ownerUUID);
        }
        if (targetUUID != null) {
            tag.putUUID("Target", targetUUID);
        }
        tag.putInt("FuseTotal", entityData.get(FUSE_TOTAL));
        tag.putByte("State", getState());
        tag.putByte("Facing", (byte) getFacing().get3DDataValue());
        tag.putBoolean("Small", isSmall());
        tag.putInt("Age", tickCount);
        tag.putFloat("Damage", damage);
        tag.putFloat("Radius", radius);
        tag.putDouble("OffX", attachOffset.x);
        tag.putDouble("OffY", attachOffset.y);
        tag.putDouble("OffZ", attachOffset.z);
    }

    // 1.16 sent no age, so a client that started tracking late drew a full fuse; the age makes its spring match.
    @Override
    public void writeSpawnData(RegistryFriendlyByteBuf buffer) {
        buffer.writeVarInt(tickCount);
    }

    @Override
    public void readSpawnData(RegistryFriendlyByteBuf buffer) {
        tickCount = buffer.readVarInt();
    }
}
