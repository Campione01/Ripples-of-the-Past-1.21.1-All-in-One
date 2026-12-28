package rotp.addons.anubis.ground;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForgeMod;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.fluids.FluidType;
import rotp.addons.anubis.api.Dwelling;
import rotp.addons.anubis.api.HostKind;
import rotp.addons.anubis.api.SwordStacks;
import rotp.addons.anubis.dwelling.Dwellings;
import rotp.addons.anubis.host.Hosts;
import rotp.addons.anubis.net.AnubisActs;
import rotp.addons.anubis.sword.SwordSetup;
import rotp.core.api.simulation.EntitySimulations;

/**
 * A sword out of everybody's hands: a thing of its own, neither alive nor an item. It flies the way it was thrown, comes down and
 * stays there until somebody takes it up with an empty hand ({@link GroundKeeper#takeUp}); nothing else takes it and nothing harms
 * it. With its blade out it stands in the ground; in its scabbard it lies or leans there, and the spirit sleeps. Steel of ours is
 * always such a thing, any other sword only as long as the spirit lives in it.
 */
public final class LooseBlade extends Entity {
    public static final String NAME = "loose_blade";

    private static final EntityDataAccessor<ItemStack> SWORD =
            SynchedEntityData.defineId(LooseBlade.class, EntityDataSerializers.ITEM_STACK);
    private static final EntityDataAccessor<Boolean> BARE =
            SynchedEntityData.defineId(LooseBlade.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Boolean> LEANS =
            SynchedEntityData.defineId(LooseBlade.class, EntityDataSerializers.BOOLEAN);

    /** Whoever turns time back looks for a stack under this name only. */
    private static final String SWORD_KEY = "Item";
    private static final String BARE_KEY = "Bare";
    private static final String LEANS_KEY = "Leans";
    private static final String SOAKED_TICKS_KEY = "SoakedTicks";

    /** It falls, slides and floats up in lava as an item does. */
    private static final double FALLS_FASTER_BLOCKS_PER_TICK = 0.04;
    /** Of its speed, with every tick; its picture on the clients looks ahead with it. */
    public static final double KEEPS_IN_THE_AIR = 0.98;
    private static final double KEEPS_IN_LAVA = 0.95;
    private static final double RISES_IN_LAVA_BLOCKS_PER_TICK = 5.0E-4;
    private static final double RISES_AT_MOST_BLOCKS_PER_TICK = 0.06;
    private static final double SWIMS_FROM_DEPTH_BLOCKS = 0.1;
    private static final double SLIDES_FROM_SQUARED = 1.0E-5;
    private static final int LOOKS_FOR_GROUND_EVERY_TICKS = 4;
    /** Slower it has only been let down, and makes no sound. */
    private static final double HEARD_FROM_BLOCKS_PER_TICK = 0.1;

    /** What one can grasp of it: more than the room it takes. */
    private static final double UPRIGHT_WIDTH_BLOCKS = 0.7;
    private static final double UPRIGHT_HEIGHT_BLOCKS = 1.3;
    private static final double LYING_WIDTH_BLOCKS = 1.3;
    private static final double LYING_HEIGHT_BLOCKS = 0.4;
    /** From the end of its scabbard to the pommel, as it leans on the edge of its rest in the ruin. */
    private static final double LEANS_OVER_BLOCKS = 0.8;
    private static final double LEANS_UP_BLOCKS = 1.4;
    private static final double LEANING_WIDTH_BLOCKS = 0.4;
    private static final double SEEN_WITHIN_BLOCKS = 64;
    private static final int RESTS_LOOKS_EVERY_TICKS = 20;

    /** For {@link InWater}. */
    private int soakedTicks;

    LooseBlade(EntityType<? extends LooseBlade> type, Level level) {
        super(type, level);
    }

    /** @param out see {@link #put} */
    LooseBlade(ServerLevel level, Vec3 at, ItemStack sword, boolean out) {
        this(GroundKeeper.LOOSE_BLADE.get(), level);
        setPos(at);
        put(sword, out);
    }

    // -- The sword --------------------------------------------------------------------------------------------------------

    /** The real stack; only {@link GroundKeeper} changes it. Both sides. */
    public ItemStack sword() {
        return entityData.get(SWORD);
    }

    /** Whether its blade is out. If the spirit lives in it, it is awake then. Both sides. */
    public boolean isBare() {
        return entityData.get(BARE);
    }

    /** Whether it stands or leans there, its hilt towards {@link #getYRot}; if not, it lies. Both sides. */
    public boolean isUpright() {
        return isBare() || entityData.get(LEANS);
    }

    /**
     * Server.
     *
     * @param out whether the blade was out when it was let go; only asked of a sword whose own mod gives it a scabbard, for of every
     *            other one tells by the stack
     */
    void put(ItemStack sword, boolean out) {
        HostKind kind = Hosts.kindOf(sword);
        entityData.set(SWORD, sword);
        entityData.set(BARE, kind.hasScabbard() ? kind.isBare(sword) : out || !kind.hasScabbardOfItsOwn());
    }

    /** Server. @param sword another stack than before, or the clients are not told */
    void setSword(ItemStack sword) {
        entityData.set(SWORD, sword);
    }

    /** Server: set down on purpose, so that it leans there in its scabbard as well. @param yawDegrees where its hilt is */
    void lean(float yawDegrees) {
        setYRot(yawDegrees);
        entityData.set(LEANS, true);
    }

    /** Server: it is gone, and whoever calls this has the sword. */
    ItemStack takeOut() {
        // Not by our own remove, which has it come back; and the sword is still in it as it goes, for whoever writes down what
        // leaves the world, to turn time back later.
        super.remove(RemovalReason.DISCARDED);
        ItemStack sword = sword();
        entityData.set(SWORD, ItemStack.EMPTY);
        return sword;
    }

    /** Server: it lies, leans or stands there as that one did. */
    void takesThePlaceOf(LooseBlade before) {
        setYRot(before.getYRot());
        entityData.set(LEANS, before.entityData.get(LEANS));
        soakedTicks = before.soakedTicks;
    }

    int soakedTicks() {
        return soakedTicks;
    }

    void setSoakedTicks(int ticks) {
        soakedTicks = ticks;
    }

    // -- Every tick -------------------------------------------------------------------------------------------------------

    @Override
    public void tick() {
        if (level() instanceof ServerLevel level && !staysHere(level)) {
            return;
        }
        setBoundingBox(makeBoundingBox());
        super.tick();
        if (isRemoved()) {
            return;
        }
        fall();
        if (level().isClientSide()) {
            // Only there somebody aims at it: large for the eyes, small for whatever moves it.
            setBoundingBox(grasp());
            return;
        }
        if (EntitySimulations.isSimulated(this)) {
            // In somebody's foresight it only moves; the rest tells the world and whoever it knows what has become of it.
            return;
        }
        GroundKeeper.follow(this);
        if (isInWater() && tickCount % InWater.LOOKS_EVERY_TICKS == 0) {
            InWater.soak(this);
        }
        if (onGround() && tickCount % RESTS_LOOKS_EVERY_TICKS == 0) {
            GroundKeeper.rests(this);
        }
    }

    private boolean staysHere(ServerLevel level) {
        if (sword().isEmpty()) {
            // Time was turned back to when it was here, and somebody has the sword now.
            discard();
            return false;
        }
        if (SwordSetup.isOurs(sword()) || Dwelling.of(sword()) != null) {
            return true;
        }
        Vec3 way = getDeltaMovement();
        ItemEntity item = new ItemEntity(level, getX(), getY(), getZ(), takeOut(), way.x, way.y, way.z);
        item.setDefaultPickUpDelay();
        level.addFreshEntity(item);
        return false;
    }

    /** As the game lets an item fall, but water does not carry it, and a bare blade stays where it has come down. */
    private void fall() {
        Vec3 before = getDeltaMovement();
        if (isInWater() && getFluidTypeHeight(NeoForgeMod.WATER_TYPE.value()) > SWIMS_FROM_DEPTH_BLOCKS) {
            setDeltaMovement(InWater.sinks(before));
        } else if (isInLava() && getFluidTypeHeight(NeoForgeMod.LAVA_TYPE.value()) > SWIMS_FROM_DEPTH_BLOCKS) {
            setDeltaMovement(before.x * KEEPS_IN_LAVA,
                    before.y + (before.y < RISES_AT_MOST_BLOCKS_PER_TICK ? RISES_IN_LAVA_BLOCKS_PER_TICK : 0), before.z * KEEPS_IN_LAVA);
        } else {
            applyGravity();
        }
        noPhysics = !level().isClientSide() && !level().noCollision(this, getBoundingBox().deflate(1.0E-7));
        if (noPhysics) {
            moveTowardsClosestSpace(getX(), getBoundingBox().getCenter().y, getZ());
        }
        if (!onGround() || getDeltaMovement().horizontalDistanceSqr() > SLIDES_FROM_SQUARED
                || (tickCount + getId()) % LOOKS_FOR_GROUND_EVERY_TICKS == 0) {
            boolean comesDown = !onGround() && getDeltaMovement().y < -HEARD_FROM_BLOCKS_PER_TICK;
            move(MoverType.SELF, getDeltaMovement());
            comesToRest(comesDown && onGround());
        }
        hasImpulse |= updateInWaterStateAndDoFluidPushing()
                || !level().isClientSide() && getDeltaMovement().subtract(before).lengthSqr() > 0.01;
    }

    private void comesToRest(boolean hasFallen) {
        if (onGround() && isBare()) {
            setDeltaMovement(Vec3.ZERO);
            if (hasFallen && !level().isClientSide()) {
                playSound(SoundEvents.TRIDENT_HIT_GROUND, 0.5F, 1);
            }
            return;
        }
        double keeps = KEEPS_IN_THE_AIR;
        if (onGround()) {
            BlockPos below = getBlockPosBelowThatAffectsMyMovement();
            keeps *= level().getBlockState(below).getFriction(level(), below, this);
        }
        setDeltaMovement(getDeltaMovement().multiply(keeps, KEEPS_IN_THE_AIR, keeps));
        if (hasFallen && !level().isClientSide()) {
            // What it leaned against is not there any more.
            entityData.set(LEANS, false);
        }
    }

    @Override
    protected double getDefaultGravity() {
        return FALLS_FASTER_BLOCKS_PER_TICK;
    }

    @Override
    public BlockPos getBlockPosBelowThatAffectsMyMovement() {
        return getOnPos(0.999999F);
    }

    @Override
    protected MovementEmission getMovementEmission() {
        return MovementEmission.NONE;
    }

    @Override
    public boolean isPushedByFluid(FluidType type) {
        return !(isBare() && onGround()) && super.isPushedByFluid(type);
    }

    // -- Whoever has an empty hand can take it ----------------------------------------------------------------------------

    @Override
    public InteractionResult interact(Player player, InteractionHand hand) {
        if (hand != InteractionHand.MAIN_HAND || !player.getMainHandItem().isEmpty() || player instanceof FakePlayer) {
            return InteractionResult.PASS;
        }
        if (!(player instanceof ServerPlayer taker)) {
            return InteractionResult.SUCCESS;
        }
        return AnubisActs.takeUp(taker, this).tell(taker).done() ? InteractionResult.CONSUME : InteractionResult.FAIL;
    }

    /** Only for the eyes of a player with an empty hand: whatever anybody has in it goes past, as do all blows and projectiles. */
    @Override
    public boolean isPickable() {
        return level().isClientSide() && level().players().stream()
                .anyMatch(player -> player.isLocalPlayer() && !player.isSpectator() && player.getMainHandItem().isEmpty());
    }

    private AABB grasp() {
        if (isUpright() && !isBare()) {
            // It leans far over, and whoever wants it reaches for the hilt.
            return AABB.ofSize(position().add(0, LEANS_UP_BLOCKS / 2, 0), LEANING_WIDTH_BLOCKS, LEANS_UP_BLOCKS, LEANING_WIDTH_BLOCKS)
                    .expandTowards(Vec3.directionFromRotation(0, getYRot()).scale(LEANS_OVER_BLOCKS));
        }
        double width = isUpright() ? UPRIGHT_WIDTH_BLOCKS : LYING_WIDTH_BLOCKS;
        double height = isUpright() ? UPRIGHT_HEIGHT_BLOCKS : LYING_HEIGHT_BLOCKS;
        return AABB.ofSize(position().add(0, height / 2, 0), width, height, width);
    }

    /** A creative hand gets one like it, never a second home of the spirit. */
    @Override
    public ItemStack getPickResult() {
        return Dwellings.plainCopyOf(sword());
    }

    @Override
    protected Component getTypeName() {
        return sword().isEmpty() ? super.getTypeName() : sword().getHoverName();
    }

    // -- Nothing harms it -------------------------------------------------------------------------------------------------

    @Override
    public boolean isAttackable() {
        return false;
    }

    @Override
    public boolean skipAttackInteraction(Entity attacker) {
        return true;
    }

    @Override
    public boolean canBeHitByProjectile() {
        return false;
    }

    @Override
    public boolean isInvulnerableTo(DamageSource source) {
        return true;
    }

    @Override
    public boolean ignoreExplosion(Explosion explosion) {
        return true;
    }

    // -- Coming and going -------------------------------------------------------------------------------------------------

    @Override
    public void onAddedToLevel() {
        super.onAddedToLevel();
        if (!level().isClientSide()) {
            GroundKeeper.comes(this);
        }
    }

    @Override
    public void onRemovedFromLevel() {
        super.onRemovedFromLevel();
        if (!level().isClientSide()) {
            GroundKeeper.goes(this);
        }
    }

    /** Whatever takes it out of the world without having it (the void, a command) does not take the spirit's sword with it. */
    @Override
    public void remove(RemovalReason reason) {
        super.remove(reason);
        ItemStack sword = sword();
        if (reason.shouldDestroy() && !level().isClientSide() && SwordStacks.identity(sword) != null) {
            entityData.set(SWORD, ItemStack.EMPTY);
            GroundKeeper.comeBack(this, sword, isBare());
        }
    }

    // -- What is saved and what clients see -------------------------------------------------------------------------------

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(SWORD, ItemStack.EMPTY);
        builder.define(BARE, false);
        builder.define(LEANS, false);
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        if (!sword().isEmpty()) {
            tag.put(SWORD_KEY, sword().save(registryAccess()));
        }
        tag.putBoolean(BARE_KEY, isBare());
        tag.putBoolean(LEANS_KEY, entityData.get(LEANS));
        tag.putInt(SOAKED_TICKS_KEY, soakedTicks);
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        put(ItemStack.parseOptional(registryAccess(), tag.getCompound(SWORD_KEY)), tag.getBoolean(BARE_KEY));
        entityData.set(LEANS, tag.getBoolean(LEANS_KEY));
        soakedTicks = tag.getInt(SOAKED_TICKS_KEY);
    }

    @Override
    public AABB getBoundingBoxForCulling() {
        return super.getBoundingBoxForCulling().inflate(1);
    }

    @Override
    public boolean shouldRenderAtSqrDistance(double distance) {
        double seenWithin = SEEN_WITHIN_BLOCKS * getViewScale();
        return distance < seenWithin * seenWithin;
    }
}
