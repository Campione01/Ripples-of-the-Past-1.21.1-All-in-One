package rotp.addons.anubis.flight;

import java.util.Optional;
import java.util.UUID;

import javax.annotation.Nullable;

import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.ThrowableItemProjectile;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import rotp.addons.anubis.api.Dwelling;
import rotp.addons.anubis.api.SwordIdentity;
import rotp.addons.anubis.api.SwordStacks;
import rotp.addons.anubis.ground.GroundKeeper;
import rotp.addons.anubis.ledger.Sighting;
import rotp.addons.anubis.ledger.SpiritLedger;
import rotp.addons.anubis.sword.AntiqueSwordState;
import rotp.addons.anubis.sword.Edge;
import rotp.addons.anubis.sword.SwordSetup;
import rotp.core.powersystem.standpower.StandUtil;

/**
 * A blade in the air: the broken-off point that somebody has thrown, or whatever has been knocked out of a hand. The stack in it is
 * the real one. Where it comes down it stands in the ground ({@code LooseBlade}).
 */
public final class FlyingBlade extends ThrowableItemProjectile {
    private static final EntityDataAccessor<Boolean> AIMED =
            SynchedEntityData.defineId(FlyingBlade.class, EntityDataSerializers.BOOLEAN);
    /** Whom alone it hits, or their Stand; it passes everybody else. Empty for whoever is in its way. */
    private static final EntityDataAccessor<Optional<UUID>> ONLY_AT =
            SynchedEntityData.defineId(FlyingBlade.class, EntityDataSerializers.OPTIONAL_UUID);
    private static final String AIMED_KEY = "Aimed";
    private static final String ONLY_AT_KEY = "OnlyAt";
    /** As the game saves its stack. */
    private static final String ITEM_KEY = "Item";

    private static final double THROWN_BLOCKS_PER_TICK = 2;
    private static final double FALLS_FASTER_BLOCKS_PER_TICK = 0.03;
    private static final double LEAVES_BELOW_THE_EYES_BLOCKS = 0.3;
    /** So that it does not come down inside the block it has met. */
    private static final double BEFORE_THE_BLOCK_BLOCKS = 0.01;

    /** Time was turned back to when this one flew, but the sword that was in it has stayed where it is now. */
    private boolean isEmptyImage;

    FlyingBlade(EntityType<? extends FlyingBlade> type, Level level) {
        super(type, level);
    }

    private FlyingBlade(LivingEntity from, ItemStack blade, Vec3 velocity) {
        super(FlightSetup.FLYING_BLADE.get(), from.getX(), from.getEyeY() - LEAVES_BELOW_THE_EYES_BLOCKS, from.getZ(), from.level());
        setItem(blade);
        shoot(velocity.x, velocity.y, velocity.z, (float) velocity.length(), 0);
    }

    // -- How it gets into the air. Server only; the stack must belong to nobody else any more -----------------------------------

    /**
     * Somebody throws the broken-off point.
     *
     * @param way where to; how far that is does not matter
     * @param onlyAt whom it means, or null for whoever comes into its way; it never hits its thrower
     */
    public static void throwPoint(LivingEntity thrower, ItemStack point, Vec3 way, @Nullable LivingEntity onlyAt) {
        Vec3 carries = thrower.getKnownMovement();
        FlyingBlade blade = new FlyingBlade(thrower, point, way.normalize().scale(THROWN_BLOCKS_PER_TICK)
                .add(carries.x, thrower.onGround() ? 0 : carries.y, carries.z));
        blade.setOwner(thrower);
        blade.entityData.set(ONLY_AT, Optional.ofNullable(onlyAt).map(Entity::getUUID));
        blade.entityData.set(AIMED, true);
        thrower.level().playSound(null, thrower.getX(), thrower.getY(), thrower.getZ(), SoundEvents.TRIDENT_THROW,
                thrower.getSoundSource(), 1, 1);
        blade.takeOff();
    }

    /**
     * A sword, or half of one, is knocked out of this body's hand. It whirls away and harms nobody.
     *
     * @param velocity in blocks a tick
     */
    public static void knockAway(LivingEntity body, ItemStack sword, Vec3 velocity) {
        new FlyingBlade(body, sword, velocity).takeOff();
    }

    /** Which way to throw from this body so that it comes down on the middle of that one, as far as they stay where they are. */
    public static Vec3 wayTo(LivingEntity thrower, LivingEntity target) {
        Vec3 way = target.getBoundingBox().getCenter()
                .subtract(thrower.getX(), thrower.getEyeY() - LEAVES_BELOW_THE_EYES_BLOCKS, thrower.getZ());
        double ticks = way.length() / THROWN_BLOCKS_PER_TICK;
        return way.add(0, FALLS_FASTER_BLOCKS_PER_TICK * ticks * ticks / 2, 0);
    }

    private void takeOff() {
        ServerLevel level = (ServerLevel) level();
        SwordIdentity identity = SwordStacks.identity(getItem());
        if (!level.addFreshEntity(this)) {
            // Another mod will not have it in the air.
            comeDown(level, position());
        } else if (identity != null) {
            SpiritLedger.get(level.getServer()).alone(identity, Sighting.of(this, getItem()));
        }
    }

    // -- In the air -------------------------------------------------------------------------------------------------------

    @Override
    public void tick() {
        if (isEmptyImage || tickCount == 1 && isASecondOne()) {
            setItem(ItemStack.EMPTY);
            discard();
        } else {
            super.tick();
        }
    }

    /** Whoever turns time back may make it anew as it flew then, with a sword in it that somebody has now. */
    private boolean isASecondOne() {
        SwordIdentity identity = level().isClientSide() ? null : SwordStacks.identity(getItem());
        return identity != null && GroundKeeper.isThere(level().getServer(), identity);
    }

    /** Whether it flies point first at somebody; if not, it whirls and harms nobody. Both sides. */
    public boolean isAimed() {
        return entityData.get(AIMED);
    }

    @Override
    protected double getDefaultGravity() {
        return FALLS_FASTER_BLOCKS_PER_TICK;
    }

    @Override
    protected boolean canHitEntity(Entity target) {
        if (!isAimed() || !super.canHitEntity(target)) {
            return false;
        }
        Entity who = target instanceof LivingEntity being ? StandUtil.getStandUser(being) : target;
        return who != getOwner() && entityData.get(ONLY_AT).map(who.getUUID()::equals).orElse(true);
    }

    @Override
    protected void onHitEntity(EntityHitResult result) {
        super.onHitEntity(result);
        if (!level().isClientSide()) {
            ItemStack blade = getItem();
            result.getEntity().hurt(damageSources().trident(this, getOwner()),
                    Edge.thrownDamagePoints(Dwelling.of(blade) != null, AntiqueSwordState.of(blade).rustStage()));
            playSound(SoundEvents.TRIDENT_HIT, 1, 1);
        }
        // It falls down where it has struck; the client does the same, or it would fly on until the server's word arrives.
        entityData.set(AIMED, false);
        setDeltaMovement(getDeltaMovement().multiply(-0.01, -0.1, -0.01));
        hasImpulse = true;
    }

    @Override
    protected void onHitBlock(BlockHitResult result) {
        super.onHitBlock(result);
        if (!(level() instanceof ServerLevel level)) {
            setPos(result.getLocation());
            setDeltaMovement(Vec3.ZERO);
            return;
        }
        Direction side = result.getDirection();
        EntityType<?> down = GroundKeeper.LOOSE_BLADE.get();
        float room = side == Direction.DOWN ? down.getHeight() : side == Direction.UP ? 0 : down.getWidth() / 2;
        playSound(SoundEvents.TRIDENT_HIT_GROUND, 1, 1);
        comeDown(level, result.getLocation().relative(side, room + BEFORE_THE_BLOCK_BLOCKS));
    }

    // -- Where it ends ----------------------------------------------------------------------------------------------------

    private void comeDown(ServerLevel level, Vec3 at) {
        ItemStack blade = getItem();
        setItem(ItemStack.EMPTY);
        discard();
        // Leaning to where it came from: a projectile turns the other way round than everything else.
        if (!blade.isEmpty() && !GroundKeeper.setDown(level, at, 180 - getYRot(), blade, true).isAddedToLevel()) {
            GroundKeeper.leaveAsItem(level, at, blade);
        }
    }

    /** Whatever takes it out of the air without letting it come down (the void, a command) does not take the spirit's sword with it. */
    @Override
    public void remove(RemovalReason reason) {
        super.remove(reason);
        ItemStack blade = getItem();
        if (reason.shouldDestroy() && !level().isClientSide() && SwordStacks.identity(blade) != null) {
            setItem(ItemStack.EMPTY);
            GroundKeeper.comeBack(this, blade, true);
        }
    }

    // -- What is saved and what clients see -------------------------------------------------------------------------------

    @Override
    protected Item getDefaultItem() {
        return SwordSetup.POINT.get();
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(AIMED, false);
        builder.define(ONLY_AT, Optional.empty());
    }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putBoolean(AIMED_KEY, isAimed());
        entityData.get(ONLY_AT).ifPresent(being -> tag.putUUID(ONLY_AT_KEY, being));
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        isEmptyImage = !tag.contains(ITEM_KEY, Tag.TAG_COMPOUND);
        entityData.set(AIMED, tag.getBoolean(AIMED_KEY));
        entityData.set(ONLY_AT, tag.hasUUID(ONLY_AT_KEY) ? Optional.of(tag.getUUID(ONLY_AT_KEY)) : Optional.empty());
    }
}
