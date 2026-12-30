package rotp.core.impl.stands.goldexperience;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import javax.annotation.Nullable;

import rotp.core.api.history.AreaHistory;
import rotp.core.api.history.WorldCopies;
import rotp.core.api.world.FinishedChunks;
import rotp.core.client.ClientGlobals;
import rotp.core.core.JojoMod;
import rotp.core.init.ModDamageTypes;
import rotp.core.init.ModEntityTypes;
import rotp.core.init.ModSoundEvents;
import rotp.core.init.ModStatusEffects;
import rotp.core.mechanics.BleedingEffect;
import rotp.core.mrpresident.CocoJumboTurtleEntity;
import rotp.core.subsystems.history.items.ItemWatcher;
import rotp.core.subsystems.nullification.StandStatusOrigins;
import rotp.core.util.functions.NBTUtil;
import rotp.core.util.functions.DamageUtil;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.Container;
import net.minecraft.world.Containers;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseFireBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.BlockSnapshot;
import net.neoforged.neoforge.entity.IEntityWithComplexSpawn;
import net.neoforged.neoforge.event.EventHooks;

public class GETransformationEntity extends Entity implements IEntityWithComplexSpawn {
    private static final int TURN_BACK_TICKS = 10;
    /** Saved names, those of the source also in the record of {@link GECreatedLifeformEffect}. */
    static final String SOURCE_ITEM = "GESourceItem";
    static final String SOURCE_ENTITY = "GESourceEntity";
    static final String SOURCE_LOOK = "GESourceEntityItemView";
    static final String SOURCE_BLOCK_ENTITY = "GESourceBlockEntity";
    private static final String TARGET = "GETargetEntity";
    private static final String TURNING_BACK = "GETurningBack";
    private static final String SOURCE_RESTORED = "GESourceRestored";
    private static final EntityDataAccessor<Boolean> DATA_TURNING_BACK = SynchedEntityData.defineId(GETransformationEntity.class,
            EntityDataSerializers.BOOLEAN);

    public enum FollowTargetMode {
        TRACK,
        AGGRO_TRACK,
        AGGRO_FORGETFUL,
        DELIVERY
    }

    private ItemStack sourceItem = ItemStack.EMPTY;
    private ItemStack sourceEntityItemView = ItemStack.EMPTY;
    @Nullable private CompoundTag sourceEntityNbt;
    @Nullable private BlockState sourceBlock;
    @Nullable private CompoundTag sourceBlockEntityNbt;
    @Nullable private Entity transformationTarget;
    @Nullable private Entity clientSourceEntity;
    @Nullable private UUID followTarget;
    @Nullable private FollowTargetMode followTargetMode;
    @Nullable private UUID hostId;
    @Nullable private UUID hostEffectOwner;
    @Nullable private UUID restoreOwnerId;
    // A return from a living creature still posts its placement event as the shell.
    @Nullable private UUID blockMaker;
    @Nullable private Vec3 hostFollowOffset;
    private boolean sourceRestored;
    private boolean keepReturnDropOutOfFire;
    private boolean turningBack;
    private boolean startSoundPlayed;
    private boolean revertSoundPlayed;
    private int duration;
    private float renderAsItemTime;
    private boolean targetSpawned;
    public int actionCooldown;

    public GETransformationEntity(EntityType<? extends GETransformationEntity> type, Level level) {
        super(type, level);
    }

    /** Tells the history of the world what of the saved data here only looks like an item. Once, at the start. */
    public static void nameShownItems() {
        WorldCopies.nameShownItems(SOURCE_LOOK, TARGET);
        // until the body turns back, its creator's record is what holds the source
        for (String source : List.of(SOURCE_ITEM, SOURCE_ENTITY, SOURCE_BLOCK_ENTITY)) {
            WorldCopies.nameShownItem(source, saved -> saved.contains(TURNING_BACK)
                    && (!saved.getBoolean(TURNING_BACK) || saved.getBoolean(SOURCE_RESTORED)));
        }
    }

    public GETransformationEntity withSourceItem(ItemStack sourceItem) {
        return withSourceItem(sourceItem, false);
    }

    public GETransformationEntity withSourceItem(ItemStack sourceItem, boolean wholeStack) {
        this.sourceItem = sourceItem.copy();
        if (!wholeStack && !this.sourceItem.isEmpty()) {
            this.sourceItem.setCount(1);
        }
        return this;
    }

    public GETransformationEntity withSourceBlock(BlockState sourceBlock) {
        return withSourceBlock(sourceBlock, null);
    }

    public GETransformationEntity withSourceBlock(BlockState sourceBlock, @Nullable CompoundTag sourceBlockEntityNbt) {
        this.sourceBlock = sourceBlock;
        this.sourceBlockEntityNbt = sourceBlockEntityNbt != null ? sourceBlockEntityNbt.copy() : null;
        return this;
    }

    public GETransformationEntity withSourceEntity(CompoundTag sourceEntityNbt, ItemStack sourceEntityItemView) {
        this.sourceEntityNbt = sourceEntityNbt.copy();
        this.sourceEntityItemView = sourceEntityItemView.copy();
        if (!this.sourceEntityItemView.isEmpty()) {
            this.sourceEntityItemView.setCount(1);
        }
        return this;
    }

    public GETransformationEntity withTransformationTarget(Entity transformationTarget) {
        this.transformationTarget = transformationTarget;
        return this;
    }

    public GETransformationEntity withDuration(int duration) {
        this.duration = Math.max(duration, 1);
        this.renderAsItemTime = Math.min(this.duration / 3.0F, 20.0F);
        return this;
    }

    public int getDuration() {
        return duration;
    }

    /** A Delayed birth (延時誕生): the object stays itself this many ticks before it starts to turn. */
    public GETransformationEntity withDormantTicks(int ticks) {
        if (ticks > 0) {
            tickCount = -ticks;
        }
        return this;
    }

    public boolean isTurningBack() {
        return turningBack || entityData.get(DATA_TURNING_BACK);
    }

    @Nullable
    public Entity getTransformationTarget() {
        return transformationTarget;
    }

    @Nullable
    public Entity getSourceEntityForRender() {
        if (clientSourceEntity != null) {
            return clientSourceEntity;
        }
        if (sourceEntityNbt != null) {
            clientSourceEntity = EntityType.create(sourceEntityNbt, level()).orElse(null);
        }
        return clientSourceEntity;
    }

    @Nullable
    public BlockState getSourceBlockState() {
        return sourceBlock;
    }

    public float getTfProgressTime(float partialTick) {
        // a Delayed birth's object waits as itself first (tickCount starts below 0)
        float time = Mth.clamp(tickCount + partialTick, 0.0F, duration);
        return isTurningBack() ? duration - time : time;
    }

    public float getRenderAsItemTime() {
        return renderAsItemTime;
    }

    @Override
    public void refreshDimensions() {
        double x = getX();
        double y = getY();
        double z = getZ();
        super.refreshDimensions();
        setPos(x, y, z);
    }

    @Override
    public EntityDimensions getDimensions(Pose pose) {
        EntityDimensions dimensions = super.getDimensions(pose);
        float progressTime = getTfProgressTime(0.0F);
        float renderAsItemTime = getRenderAsItemTime();
        if (progressTime < renderAsItemTime) {
            float scale = 1.0F - progressTime / Math.max(renderAsItemTime, 1.0F);
            if (scale > 0.0F) {
                Entity sourceEntity = getSourceEntityForRender();
                if (sourceEntity != null) {
                    return sourceEntity.getDimensions(pose).scale(scale);
                }
                if (sourceBlock != null) {
                    return EntityDimensions.scalable(1.0F, 1.0F).scale(scale);
                }
            }
        }
        else if (transformationTarget != null) {
            float targetPhase = Math.max(duration - renderAsItemTime, 1.0F);
            float scale = 1.0F - (duration - progressTime) / targetPhase;
            if (scale > 0.0F) {
                return transformationTarget.getDimensions(pose).scale(scale);
            }
        }
        return dimensions;
    }

    public GETransformationEntity withFollowTarget(@Nullable UUID entity, @Nullable FollowTargetMode mode,
            @Nullable LivingEntity standUser) {
        if (entity == null || mode == null) {
            this.followTarget = null;
            this.followTargetMode = null;
            return this;
        }
        if (standUser != null && standUser.getUUID().equals(entity)) {
            mode = switch (mode) {
                case AGGRO_TRACK -> FollowTargetMode.TRACK;
                case AGGRO_FORGETFUL -> null;
                default -> mode;
            };
        }
        this.followTarget = mode != null ? entity : null;
        this.followTargetMode = mode;
        return this;
    }

    @Nullable
    public UUID getFollowTarget() {
        return followTarget;
    }

    @Nullable
    public FollowTargetMode getFollowTargetMode() {
        return followTargetMode;
    }

    public ItemStack getSourceItemView() {
        if (!sourceEntityItemView.isEmpty()) {
            return sourceEntityItemView.copy();
        }
        return sourceItem.copy();
    }

    public GETransformationEntity withHost(@Nullable LivingEntity host) {
        return withHost(host, null);
    }

    GETransformationEntity withHost(@Nullable LivingEntity host, @Nullable LivingEntity user) {
        if (host == null) {
            clearHost();
            return this;
        }
        this.hostId = host.getUUID();
        this.hostEffectOwner = user != null ? user.getUUID() : null;
        this.hostFollowOffset = new Vec3(0.0D, host.getBbHeight() - 0.5D, 0.0D);
        startRiding(host, true);
        return this;
    }

    @Override
    public void tick() {
        playTransformationSound();
        if (!level().isClientSide() && transformationTarget != null && !targetSpawned && duration > 0
                && tickCount >= duration) {
            finishTransformation();
            return;
        }
        if (isTurningBack() && sourceEntityNbt == null && sourceBlock != null) {
            int timeLeft = duration - tickCount;
            float timeAsBlock = getRenderAsItemTime();
            if (timeLeft - 1 <= timeAsBlock && timeLeft > timeAsBlock) {
                Vec3 pos = Vec3.atBottomCenterOf(blockPosition());
                moveTo(pos.x, pos.y, pos.z, getYRot(), getXRot());
            }
        }
        if (!level().isClientSide() && !isTurningBack() && !targetSpawned) {
            tickHost();
        }
        if (!isRemoved()) {
            tickMovement();
            refreshDimensions();
        }
        super.tick();
    }

    private void tickMovement() {
        double fluidHeight = getEyeHeight() - 0.11111111D;
        Vec3 deltaMovement = getDeltaMovement();
        if (isInWater() && getFluidHeight(FluidTags.WATER) > fluidHeight) {
            setDeltaMovement(
                    deltaMovement.x * 0.99D,
                    deltaMovement.y + (deltaMovement.y < 0.06D ? 5.0E-4D : 0.0D),
                    deltaMovement.z * 0.99D);
        }
        else if (isInLava() && getFluidHeight(FluidTags.LAVA) > fluidHeight) {
            setDeltaMovement(
                    deltaMovement.x * 0.95D,
                    deltaMovement.y + (deltaMovement.y < 0.06D ? 5.0E-4D : 0.0D),
                    deltaMovement.z * 0.95D);
        }
        else if (!isNoGravity()) {
            setDeltaMovement(deltaMovement.add(0.0D, -0.04D, 0.0D));
        }

        deltaMovement = getDeltaMovement();
        if (!onGround() || deltaMovement.horizontalDistanceSqr() > 1.0E-5D || (tickCount + getId()) % 4 == 0) {
            move(MoverType.SELF, deltaMovement);
            double inertia = 0.98D;
            if (onGround()) {
                BlockPos below = BlockPos.containing(getX(), getY() - 1.0D, getZ());
                inertia = level().getBlockState(below).getBlock().getFriction() * 0.98D;
            }
            deltaMovement = deltaMovement.multiply(inertia, 0.98D, inertia);
            if (onGround() && deltaMovement.y < 0.0D) {
                deltaMovement = deltaMovement.multiply(1.0D, -0.5D, 1.0D);
            }
            setDeltaMovement(deltaMovement);
        }
    }

    @Override
    public void rideTick() {
        super.rideTick();
        Entity vehicle = getVehicle();
        if (vehicle instanceof LivingEntity host && isHost(host) && hostFollowOffset != null) {
            Vec3 position = host.position().add(hostFollowOffset);
            setPos(position.x, position.y, position.z);
        }
    }

    @Override
    public boolean isPickable() {
        Entity vehicle = getVehicle();
        return super.isPickable() && !(vehicle instanceof LivingEntity host && isHost(host));
    }

    private void tickHost() {
        LivingEntity host = getHost();
        if (hostId == null || host == null || !host.isAlive()) {
            clearHost();
            return;
        }
        if (getVehicle() != host && !startRiding(host, true)) {
            clearHost();
            return;
        }
        if (tickCount > 40) {
            hostBleeding(host);
            clearHost();
        }
        else if (tickCount > 0 && tickCount % 10 == 9) {
            dealDamageToHost(host);
        }
    }

    @Nullable
    private LivingEntity getHost() {
        Entity vehicle = getVehicle();
        if (vehicle instanceof LivingEntity living && isHost(living)) {
            return living;
        }
        if (level() instanceof ServerLevel serverLevel && hostId != null) {
            Entity entity = serverLevel.getEntity(hostId);
            if (entity instanceof LivingEntity living) {
                return living;
            }
        }
        return null;
    }

    private boolean isHost(Entity entity) {
        return hostId != null && entity.getUUID().equals(hostId);
    }

    private void clearHost() {
        if (getVehicle() instanceof LivingEntity host && isHost(host)) {
            stopRiding();
        }
        hostId = null;
        hostEffectOwner = null;
        hostFollowOffset = null;
    }

    private void hostBleeding(LivingEntity host) {
        if (hostFollowOffset != null) {
            BleedingEffect.setNextParticlesPos(host, host.position().add(hostFollowOffset).add(0.0D, 0.5D, 0.0D));
        }
        StandStatusOrigins.applyFromOwner(host, new MobEffectInstance(ModStatusEffects.BLEEDING, 200, 1, false, false, true), hostEffectOwner, null);
    }

    private void dealDamageToHost(LivingEntity host) {
        DamageUtil.hurtThroughInvulTicks(host, DamageUtil.make(level(), ModDamageTypes.STAND_ARROW, this), 2.0F);
    }

    private void playTransformationSound() {
        if (!level().isClientSide() || !ClientGlobals.canHearStands) {
            return;
        }
        if (isTurningBack()) {
            playRevertSound();
        }
        else if (tickCount == 1 && !startSoundPlayed) {
            level().playLocalSound(getX(), getY(), getZ(),
                    ModSoundEvents.GOLD_EXPERIENCE_LIFE_START.get(), getSoundSource(), 1.0F, 1.0F, false);
            startSoundPlayed = true;
        }
    }

    private void playRevertSound() {
        if (level().isClientSide() && ClientGlobals.canHearStands && !revertSoundPlayed) {
            level().playLocalSound(getX(), getY(), getZ(),
                    ModSoundEvents.GOLD_EXPERIENCE_LIFE_REVERT.get(), getSoundSource(), 1.0F, 1.0F, false);
            revertSoundPlayed = true;
        }
    }

    @Nullable
    private Entity finishTransformation() {
        if (level().isClientSide() || transformationTarget == null || targetSpawned) {
            return null;
        }

        if (turningBack) {
            restoreSourceFromTransformation();
            if (transformationTarget.isAlive()) {
                transformationTarget.discard();
            }
            targetSpawned = true;
            discard();
            return null;
        }

        Entity target = transformationTarget;
        target.moveTo(getX(), getY(), getZ(), getYRot(), getXRot());
        target.setDeltaMovement(getDeltaMovement());
        target.setOnGround(onGround());
        if (target instanceof Mob mob) {
            mob.setPersistenceRequired();
            mob.playAmbientSound();
        }
        else if (target instanceof ItemEntity itemEntity) {
            itemEntity.setNoPickUpDelay();
        }
        copyStatus(this, target);

        if (level().addFreshEntity(target)) {
            AreaHistory.turnedInto(this, target);
            // its record takes the creature now, and with it its bond and the orders it is born with
            GECreatedLifeformEffect.creatureBorn(this, target);
            targetSpawned = true;
            discard();
            return target;
        }
        return null;
    }

    public void turnBackIntoSource(@Nullable LivingEntity owner) {
        if (!level().isClientSide() && !sourceRestored) {
            if (owner != null) {
                restoreOwnerId = owner.getUUID();
            }
            if (!isTurningBack()) returning(owner);
            beginTurningBack();
        }
    }

    private void returning(@Nullable LivingEntity owner) {
        ItemWatcher.returning(this, owner, sourceEntityNbt == null ? sourceItem : sourceEntityItemView, sourceEntityNbt);
    }

    public static void turnEntityBack(net.minecraft.world.entity.Entity entity, @Nullable LivingEntity owner) {
        if (entity instanceof GETransformationEntity transformation) {
            transformation.turnBackIntoSource(owner);
        }
        else {
            restoreEntitySource(entity, owner, ItemStack.EMPTY, null, null, null, ItemStack.EMPTY);
        }
    }

    public static void restoreEntitySource(Entity entity, @Nullable LivingEntity owner, ItemStack sourceItem,
            @Nullable BlockState sourceBlock, @Nullable CompoundTag sourceBlockEntityNbt,
            @Nullable CompoundTag sourceEntityNbt) {
        restoreEntitySource(entity, owner, sourceItem, sourceBlock, sourceBlockEntityNbt, sourceEntityNbt, ItemStack.EMPTY);
    }

    public static void restoreEntitySource(Entity entity, @Nullable LivingEntity owner, ItemStack sourceItem,
            @Nullable BlockState sourceBlock, @Nullable CompoundTag sourceBlockEntityNbt,
            @Nullable CompoundTag sourceEntityNbt, ItemStack sourceEntityItemView) {
        restoreEntitySource(entity, owner, sourceItem, sourceBlock, sourceBlockEntityNbt, sourceEntityNbt,
                sourceEntityItemView, false);
    }

    static void restoreEntitySource(Entity entity, @Nullable LivingEntity owner, ItemStack sourceItem,
            @Nullable BlockState sourceBlock, @Nullable CompoundTag sourceBlockEntityNbt,
            @Nullable CompoundTag sourceEntityNbt, ItemStack sourceEntityItemView, boolean keepDropOutOfFire) {
        if (GECreatedLifeformEffect.isPermanent(entity)) {
            return;
        }
        if (!entity.level().isClientSide()) {
            if (entity instanceof GETransformationEntity transformation) {
                transformation.turnBackIntoSource(owner);
                return;
            }
            GETransformationEntity reverse = ModEntityTypes.GE_LIFEFORM_TRANSFORMATION.get().create(entity.level());
            if (reverse != null) {
                reverse.withTransformationTarget(entity).withDuration(TURN_BACK_TICKS);
                reverse.keepReturnDropOutOfFire = keepDropOutOfFire;
                if (!sourceItem.isEmpty()) {
                    reverse.withSourceItem(sourceItem);
                }
                if (sourceEntityNbt != null) {
                    reverse.withSourceEntity(sourceEntityNbt, sourceEntityItemView);
                }
                if (sourceBlock != null) {
                    reverse.withSourceBlock(rotateDirectionalBlockToward(sourceBlock, entity), sourceBlockEntityNbt);
                    if (owner != null) reverse.blockMaker = owner.getUUID();
                }
                copyStatus(entity, reverse);
                reverse.moveTo(entity.getX(), entity.getY(), entity.getZ(), entity.getYRot(), entity.getXRot());
                reverse.beginTurningBack();
                if (entity.level().addFreshEntity(reverse)) {
                    reverse.returning(owner);
                    AreaHistory.turnedInto(entity, reverse);
                    dropRevertedEntityContents(entity);
                    entity.discard();
                    return;
                }
            }
            restoreSourceImmediately(entity, owner, sourceItem, sourceBlock, sourceBlockEntityNbt, sourceEntityNbt,
                    keepDropOutOfFire);
        }
        dropRevertedEntityContents(entity);
        entity.discard();
    }

    private static void dropRevertedEntityContents(Entity entity) {
        if (entity.level().isClientSide()) {
            return;
        }
        if (entity instanceof LivingEntity living) {
            for (EquipmentSlot slot : EquipmentSlot.values()) {
                ItemStack stack = living.getItemBySlot(slot);
                if (!stack.isEmpty()) {
                    living.spawnAtLocation(stack.copy());
                    living.setItemSlot(slot, ItemStack.EMPTY);
                }
            }
        }
        if (entity instanceof CocoJumboTurtleEntity turtle) {
            turtle.dropKey();
        }
        if (entity instanceof net.minecraft.world.entity.Mob mob) {
            rotp.core.api.creature.CreatureBackpacks.dropAll(mob);
        }
    }

    private void beginTurningBack() {
        if (turningBack || entityData.get(DATA_TURNING_BACK)) {
            return;
        }
        clearHost();
        turningBack = true;
        entityData.set(DATA_TURNING_BACK, true);
        if (!targetSpawned && transformationTarget != null && transformationTarget.isAlive()) {
            transformationTarget.discard();
        }
        reverseTransformationProgress();
        playRevertSound();
    }

    private void reverseTransformationProgress() {
        int ticks = TURN_BACK_TICKS;
        if (tickCount < ticks) {
            tickCount = duration - tickCount;
            return;
        }

        float prevItemTime = getRenderAsItemTime();
        if (tickCount > prevItemTime) {
            renderAsItemTime = ticks / 3.0F;
            duration = (int) ((duration - prevItemTime) * (ticks - renderAsItemTime)
                    / (tickCount - prevItemTime) + renderAsItemTime);
        }
        else {
            renderAsItemTime = ticks * prevItemTime / Math.max(tickCount, 1);
            duration = Mth.ceil(renderAsItemTime);
        }
        tickCount = duration - ticks;
    }

    private void restoreSourceFromTransformation() {
        if (sourceRestored) {
            return;
        }
        if (sourceEntityNbt != null && restoreSourceEntity(this, sourceEntityNbt, this)) {
            sourceRestored = true;
        }
        else if (!sourceItem.isEmpty()) {
            dropSourceItem(this, sourceItem, keepReturnDropOutOfFire, this);
            sourceRestored = true;
        }
        else if (sourceBlock != null) {
            restoreSourceBlock(getRestoreEventEntity(), this, sourceBlock, sourceBlockEntityNbt,
                    blockMaker != null ? blockMaker : restoreOwnerId);
            sourceRestored = true;
        }
    }

    private Entity getRestoreEventEntity() {
        if (restoreOwnerId != null && level() instanceof ServerLevel serverLevel) {
            Entity owner = serverLevel.getEntity(restoreOwnerId);
            if (owner != null) {
                return owner;
            }
        }
        return this;
    }

    private static void restoreSourceImmediately(Entity entity, @Nullable LivingEntity owner, ItemStack sourceItem,
            @Nullable BlockState sourceBlock, @Nullable CompoundTag sourceBlockEntityNbt,
            @Nullable CompoundTag sourceEntityNbt, boolean keepDropOutOfFire) {
        if (sourceEntityNbt != null) {
            restoreSourceEntity(entity, sourceEntityNbt, owner);
        }
        else if (!sourceItem.isEmpty()) {
            dropSourceItem(entity, sourceItem, keepDropOutOfFire, owner);
        }
        else if (sourceBlock != null) {
            restoreSourceBlock(owner != null ? owner : entity, entity, sourceBlock,
                    sourceBlockEntityNbt, owner != null ? owner.getUUID() : null);
        }
    }

    private static Vec3 safeReturnDrop(Level level, Vec3 origin) {
        BlockPos center = BlockPos.containing(origin);
        if (!isBurningDropPosition(level, center)) {
            return origin;
        }
        for (Direction direction : Direction.Plane.HORIZONTAL) {
            BlockPos side = center.relative(direction);
            if (FinishedChunks.isReady(level, side) &&level.isEmptyBlock(side) && !isBurningDropPosition(level, side)) {
                return Vec3.atBottomCenterOf(side);
            }
        }
        BlockPos above = center.above();
        return level.isEmptyBlock(above) ? Vec3.atBottomCenterOf(above) : origin;
    }

    private static boolean isBurningDropPosition(Level level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        return state.is(BlockTags.FIRE) || state.getFluidState().is(FluidTags.LAVA)
                || state.is(BlockTags.CAMPFIRES) && state.getOptionalValue(BlockStateProperties.LIT).orElse(false);
    }

    private static void dropSourceItem(Entity currentEntity, ItemStack sourceItem, boolean keepDropOutOfFire,
            @Nullable Entity from) {
        Level level = currentEntity.level();
        Vec3 origin = currentEntity.position();
        Vec3 drop = keepDropOutOfFire ? safeReturnDrop(level, origin) : origin;
        ItemEntity itemEntity = new ItemEntity(level, drop.x, drop.y, drop.z, sourceItem.copy());
        if (drop != origin) {
            itemEntity.setDeltaMovement(Vec3.ZERO);
        }
        itemEntity.setNoPickUpDelay();
        if (level.addFreshEntity(itemEntity)) {
            ItemWatcher.returned(itemEntity, from);
            AreaHistory.turnedInto(currentEntity, itemEntity);
        }
    }

    private static boolean restoreSourceEntity(Entity currentEntity, CompoundTag sourceEntityNbt, @Nullable Entity from) {
        Entity sourceEntity = EntityType.create(sourceEntityNbt, currentEntity.level()).orElse(null);
        if (sourceEntity == null) {
            return false;
        }
        if (sourceEntity instanceof ItemEntity itemEntity) {
            itemEntity.setNoPickUpDelay();
        }
        copyStatus(currentEntity, sourceEntity);
        sourceEntity.moveTo(currentEntity.getX(), currentEntity.getY(), currentEntity.getZ(),
                currentEntity.getYRot(), currentEntity.getXRot());
        if (!currentEntity.level().addFreshEntity(sourceEntity)) {
            return false;
        }
        if (sourceEntity instanceof ItemEntity item) {
            ItemWatcher.returned(item, from);
        }
        else if (from != null) {
            ItemWatcher.lifeformEntity(from, sourceEntity, GoldExperienceCreateLifeformAbility.sourceEntityItemView(sourceEntity),
                    sourceEntityNbt);
        }
        AreaHistory.turnedInto(currentEntity, sourceEntity);
        return true;
    }

    private static void copyStatus(Entity from, Entity to) {
        if (from.isOnFire()) {
            to.setRemainingFireTicks(from.getRemainingFireTicks());
        }
        if (from.hasCustomName() && !(to instanceof ItemEntity)) {
            to.setCustomName(from.getCustomName());
        }
        if (from.isPassenger() && from.getVehicle() != null) {
            to.startRiding(from.getVehicle(), true);
        }
        if (from.isVehicle()) {
            from.getPassengers().forEach(passenger -> passenger.startRiding(to, true));
        }
        to.setDeltaMovement(from.getDeltaMovement());
    }

    private static BlockState rotateDirectionalBlockToward(BlockState state, Entity entity) {
        for (Property<?> property : state.getProperties()) {
            if (property instanceof DirectionProperty directionProperty) {
                Direction bestDirection = null;
                double bestDot = -Double.MAX_VALUE;
                Vec3 look = entity.getLookAngle();
                for (Direction direction : directionProperty.getPossibleValues()) {
                    double dot = look.dot(new Vec3(direction.getStepX(), direction.getStepY(), direction.getStepZ()));
                    if (dot > bestDot) {
                        bestDot = dot;
                        bestDirection = direction;
                    }
                }
                if (bestDirection != null) {
                    return state.setValue(directionProperty, bestDirection);
                }
            }
        }
        return state;
    }

    private static void restoreSourceBlock(Entity eventEntity, Entity shell, BlockState sourceBlock,
            @Nullable CompoundTag sourceBlockEntityNbt, @Nullable UUID maker) {
        Level level = shell.level();
        BlockPos blockPos = shell.blockPosition();
        sourceBlock = Block.updateFromNeighbourShapes(sourceBlock, level, blockPos);
        BlockState currentState = level.getBlockState(blockPos);
        if ((currentState.isAir() || currentState.canBeReplaced()) && sourceBlock.canSurvive(level, blockPos)) {
            if (!EventHooks.onBlockPlace(eventEntity, BlockSnapshot.create(level.dimension(), level, blockPos), Direction.UP)) {
                if (eventEntity != null && eventEntity.isOnFire()) {
                    sourceBlock.onCaughtFire(level, blockPos, Direction.UP,
                            eventEntity instanceof LivingEntity living ? living : null);
                }
                else {
                    boolean placed = level.setBlock(blockPos, sourceBlock, Block.UPDATE_ALL);
                    if (sourceBlockEntityNbt != null) {
                        BlockEntity blockEntity = BlockEntity.loadStatic(blockPos, sourceBlock, sourceBlockEntityNbt, level.registryAccess());
                        if (blockEntity != null) {
                            level.setBlockEntity(blockEntity);
                        }
                    }
                    if (placed && maker != null && level instanceof ServerLevel serverLevel) {
                        ItemWatcher.lifeformBlock(serverLevel, blockPos, sourceBlock, sourceBlockEntityNbt, maker, true, null);
                    }
                }
            }
            return;
        }

        BlockEntity sourceBlockEntity = sourceBlockEntityNbt != null
                ? BlockEntity.loadStatic(blockPos, sourceBlock, sourceBlockEntityNbt, level.registryAccess())
                : null;
        if (!(sourceBlock.getBlock() instanceof BaseFireBlock)) {
            level.levelEvent(2001, blockPos, Block.getId(sourceBlock));
        }
        if (maker != null && level instanceof ServerLevel serverLevel) {
            ItemWatcher.lifeformBlock(serverLevel, blockPos, sourceBlock, sourceBlockEntityNbt, maker, true, shell);
        }
        Block.dropResources(sourceBlock, level, blockPos, sourceBlockEntity);
        if (sourceBlockEntity instanceof Container container) {
            Containers.dropContents(level, blockPos, container);
        }
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(DATA_TURNING_BACK, false);
    }

    @Override
    public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
        super.onSyncedDataUpdated(key);
        if (DATA_TURNING_BACK.equals(key) && entityData.get(DATA_TURNING_BACK) && !turningBack) {
            turningBack = true;
            reverseTransformationProgress();
            playRevertSound();
        }
    }

    @Override
    public boolean isInvisible() {
        return super.isInvisible() || targetSpawned;
    }

    @Override
    public void writeSpawnData(RegistryFriendlyByteBuf buffer) {
        buffer.writeVarInt(tickCount);
        buffer.writeVarInt(duration);
        buffer.writeFloat(renderAsItemTime);
        buffer.writeBoolean(isTurningBack());
        buffer.writeBoolean(targetSpawned);
        ItemStack.OPTIONAL_STREAM_CODEC.encode(buffer, sourceItem);
        ItemStack.OPTIONAL_STREAM_CODEC.encode(buffer, sourceEntityItemView);
        buffer.writeNbt(sourceEntityNbt != null ? sourceEntityNbt.copy() : null);
        CompoundTag sourceBlockNbt = new CompoundTag();
        NBTUtil.put(sourceBlockNbt, "Block", sourceBlock, BlockState.CODEC);
        buffer.writeNbt(sourceBlockNbt);
        buffer.writeNbt(sourceBlockEntityNbt != null ? sourceBlockEntityNbt.copy() : null);
        writeRenderEntity(buffer, !targetSpawned ? transformationTarget : null);
        writeRenderEntity(buffer, createSourceEntityForRender());
        buffer.writeBoolean(hostId != null);
        if (hostId != null) {
            buffer.writeUUID(hostId);
            buffer.writeBoolean(hostFollowOffset != null);
            if (hostFollowOffset != null) {
                buffer.writeDouble(hostFollowOffset.x);
                buffer.writeDouble(hostFollowOffset.y);
                buffer.writeDouble(hostFollowOffset.z);
            }
            Entity vehicle = getVehicle();
            buffer.writeVarInt(vehicle instanceof LivingEntity host && isHost(host) ? vehicle.getId() : -1);
        }
    }

    @Override
    public void readSpawnData(RegistryFriendlyByteBuf buffer) {
        tickCount = buffer.readVarInt();
        duration = buffer.readVarInt();
        renderAsItemTime = buffer.readFloat();
        turningBack = buffer.readBoolean();
        entityData.set(DATA_TURNING_BACK, turningBack);
        targetSpawned = buffer.readBoolean();
        sourceItem = ItemStack.OPTIONAL_STREAM_CODEC.decode(buffer);
        sourceEntityItemView = ItemStack.OPTIONAL_STREAM_CODEC.decode(buffer);
        sourceEntityNbt = buffer.readNbt();
        clientSourceEntity = null;
        CompoundTag sourceBlockNbt = buffer.readNbt();
        sourceBlock = sourceBlockNbt != null ? NBTUtil.getOptional(sourceBlockNbt, "Block", BlockState.CODEC).orElse(null) : null;
        sourceBlockEntityNbt = buffer.readNbt();
        transformationTarget = readRenderEntity(buffer, level());
        clientSourceEntity = readRenderEntity(buffer, level());
        if (buffer.readBoolean()) {
            hostId = buffer.readUUID();
            hostFollowOffset = buffer.readBoolean()
                    ? new Vec3(buffer.readDouble(), buffer.readDouble(), buffer.readDouble())
                    : null;
            int hostEntityId = buffer.readVarInt();
            Entity host = hostEntityId >= 0 ? level().getEntity(hostEntityId) : null;
            if (host instanceof LivingEntity livingHost && isHost(livingHost)) {
                startRiding(livingHost, true);
            }
        }
        else {
            clearHost();
        }
    }

    @Nullable
    private Entity createSourceEntityForRender() {
        return sourceEntityNbt != null ? EntityType.create(sourceEntityNbt, level()).orElse(null) : null;
    }

    private static void writeRenderEntity(RegistryFriendlyByteBuf buffer, @Nullable Entity entity) {
        ResourceLocation entityTypeId = entity != null ? BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()) : null;
        buffer.writeBoolean(entityTypeId != null);
        if (entityTypeId == null || entity == null) {
            return;
        }

        buffer.writeResourceLocation(entityTypeId);
        buffer.writeByte(Mth.floor(entity.getXRot() * 256.0F / 360.0F));
        buffer.writeByte(Mth.floor(entity.getYRot() * 256.0F / 360.0F));
        buffer.writeByte((byte) (entity.getYHeadRot() * 256.0F / 360.0F));
        if (entity instanceof IEntityWithComplexSpawn complexSpawn) {
            complexSpawn.writeSpawnData(buffer);
        }

        List<SynchedEntityData.DataValue<?>> values = entity.getEntityData().getNonDefaultValues();
        if (values != null) {
            for (SynchedEntityData.DataValue<?> value : values) {
                value.write(buffer);
            }
        }
        buffer.writeByte(255);
    }

    @Nullable
    private static Entity readRenderEntity(RegistryFriendlyByteBuf buffer, Level level) {
        if (!buffer.readBoolean()) {
            return null;
        }

        ResourceLocation entityTypeId = buffer.readResourceLocation();
        EntityType<?> type = BuiltInRegistries.ENTITY_TYPE.get(entityTypeId);
        Entity entity = type != null ? type.create(level) : null;
        float pitch = (buffer.readByte() * 360.0F) / 256.0F;
        float yaw = (buffer.readByte() * 360.0F) / 256.0F;
        float headYaw = (buffer.readByte() * 360.0F) / 256.0F;

        if (entity instanceof IEntityWithComplexSpawn complexSpawn) {
            complexSpawn.readSpawnData(buffer);
        }

        List<SynchedEntityData.DataValue<?>> values = new ArrayList<>();
        int id;
        while ((id = buffer.readUnsignedByte()) != 255) {
            values.add(SynchedEntityData.DataValue.read(buffer, id));
        }

        if (entity == null) {
            JojoMod.getLogger().warn("Failed to read Gold Experience transformation render entity {}", entityTypeId);
            return null;
        }

        entity.setYRot(yaw % 360.0F);
        entity.setXRot(Mth.clamp(pitch, -90.0F, 90.0F) % 360.0F);
        entity.yRotO = entity.getYRot();
        entity.xRotO = entity.getXRot();
        entity.setYHeadRot(headYaw);
        entity.setYBodyRot(headYaw);
        if (entity instanceof LivingEntity living) {
            living.yHeadRotO = living.yHeadRot;
            living.yBodyRotO = living.yBodyRot;
        }
        if (!values.isEmpty()) {
            try {
                entity.getEntityData().assignValues(values);
            }
            catch (RuntimeException e) {
                JojoMod.getLogger().warn("Failed to apply Gold Experience transformation render entity data for {}", entityTypeId, e);
            }
        }
        return entity;
    }

    @Nullable
    private CompoundTag writeTransformationTargetNbt() {
        if (transformationTarget == null || targetSpawned) {
            return null;
        }
        String targetId = transformationTarget.getEncodeId();
        if (targetId == null) {
            return null;
        }
        CompoundTag targetTag = new CompoundTag();
        targetTag.putString("id", targetId);
        transformationTarget.saveWithoutId(targetTag);
        targetTag.remove("Passengers");
        return targetTag;
    }

    @Override
    public void addAdditionalSaveData(CompoundTag nbt) {
        nbt.putInt("GEAge", tickCount);
        nbt.putInt("GEDuration", duration);
        nbt.putFloat("GERenderAsItemTime", renderAsItemTime);
        nbt.putBoolean("GETargetSpawned", targetSpawned);
        nbt.putBoolean(TURNING_BACK, turningBack);
        nbt.putBoolean("GEStartSoundPlayed", startSoundPlayed);
        nbt.putBoolean("GERevertSoundPlayed", revertSoundPlayed);
        if (!sourceItem.isEmpty()) {
            nbt.put(SOURCE_ITEM, sourceItem.save(registryAccess()));
        }
        if (sourceEntityNbt != null) {
            nbt.put(SOURCE_ENTITY, sourceEntityNbt.copy());
        }
        if (!sourceEntityItemView.isEmpty()) {
            nbt.put(SOURCE_LOOK, sourceEntityItemView.save(registryAccess()));
        }
        NBTUtil.put(nbt, "GESourceBlock", sourceBlock, BlockState.CODEC);
        if (sourceBlockEntityNbt != null) {
            nbt.put(SOURCE_BLOCK_ENTITY, sourceBlockEntityNbt.copy());
        }
        nbt.putBoolean(SOURCE_RESTORED, sourceRestored);
        if (keepReturnDropOutOfFire) {
            nbt.putBoolean("GEReturnDropOutOfFire", true);
        }
        nbt.putInt("GEActionCooldown", actionCooldown);
        if (followTarget != null && followTargetMode != null) {
            nbt.putUUID("GEFollowTarget", followTarget);
            nbt.putString("GEFollowMode", followTargetMode.name());
        }
        if (hostId != null) {
            nbt.putUUID("GEHost", hostId);
            if (hostEffectOwner != null) {
                nbt.putUUID("GEHostEffectOwner", hostEffectOwner);
            }
            if (hostFollowOffset != null) {
                nbt.putDouble("GEHostOffsetY", hostFollowOffset.y);
            }
        }
        if (restoreOwnerId != null) {
            nbt.putUUID("GERestoreOwner", restoreOwnerId);
        }
        if (blockMaker != null) nbt.putUUID("GEBlockMaker", blockMaker);
        if (transformationTarget != null && !targetSpawned) {
            CompoundTag targetTag = writeTransformationTargetNbt();
            if (targetTag != null) nbt.put(TARGET, targetTag);
        }
    }

    @Override
    public void readAdditionalSaveData(CompoundTag nbt) {
        tickCount = nbt.getInt("GEAge");
        duration = nbt.getInt("GEDuration");
        renderAsItemTime = nbt.contains("GERenderAsItemTime", Tag.TAG_FLOAT)
                ? nbt.getFloat("GERenderAsItemTime")
                : Math.min(duration / 3.0F, 20.0F);
        targetSpawned = nbt.getBoolean("GETargetSpawned");
        turningBack = nbt.getBoolean(TURNING_BACK);
        startSoundPlayed = nbt.getBoolean("GEStartSoundPlayed");
        revertSoundPlayed = nbt.getBoolean("GERevertSoundPlayed");
        if (nbt.contains(SOURCE_ITEM, Tag.TAG_COMPOUND)) {
            sourceItem = ItemStack.parseOptional(registryAccess(), nbt.getCompound(SOURCE_ITEM));
        }
        sourceEntityNbt = nbt.contains(SOURCE_ENTITY, Tag.TAG_COMPOUND)
                ? nbt.getCompound(SOURCE_ENTITY).copy() : null;
        if (nbt.contains(SOURCE_LOOK, Tag.TAG_COMPOUND)) {
            sourceEntityItemView = ItemStack.parseOptional(registryAccess(), nbt.getCompound(SOURCE_LOOK));
        }
        clientSourceEntity = null;
        sourceBlock = NBTUtil.getOptional(nbt, "GESourceBlock", BlockState.CODEC).orElse(null);
        sourceBlockEntityNbt = nbt.contains(SOURCE_BLOCK_ENTITY, Tag.TAG_COMPOUND)
                ? nbt.getCompound(SOURCE_BLOCK_ENTITY).copy() : null;
        sourceRestored = nbt.getBoolean(SOURCE_RESTORED);
        keepReturnDropOutOfFire = nbt.getBoolean("GEReturnDropOutOfFire");
        actionCooldown = nbt.getInt("GEActionCooldown");
        followTarget = nbt.hasUUID("GEFollowTarget") ? nbt.getUUID("GEFollowTarget") : null;
        followTargetMode = null;
        if (followTarget != null && nbt.contains("GEFollowMode", Tag.TAG_STRING)) {
            try {
                followTargetMode = FollowTargetMode.valueOf(nbt.getString("GEFollowMode"));
            }
            catch (IllegalArgumentException ignored) {
                followTarget = null;
            }
        }
        hostId = nbt.hasUUID("GEHost") ? nbt.getUUID("GEHost") : null;
        hostEffectOwner = hostId != null && nbt.hasUUID("GEHostEffectOwner") ? nbt.getUUID("GEHostEffectOwner") : null;
        hostFollowOffset = hostId != null && nbt.contains("GEHostOffsetY", Tag.TAG_DOUBLE)
                ? new Vec3(0.0D, nbt.getDouble("GEHostOffsetY"), 0.0D) : null;
        restoreOwnerId = nbt.hasUUID("GERestoreOwner") ? nbt.getUUID("GERestoreOwner") : null;
        blockMaker = nbt.hasUUID("GEBlockMaker") ? nbt.getUUID("GEBlockMaker") : null;
        if (nbt.contains(TARGET, Tag.TAG_COMPOUND)) {
            transformationTarget = EntityType.create(nbt.getCompound(TARGET), level()).orElse(null);
        }
    }
}
