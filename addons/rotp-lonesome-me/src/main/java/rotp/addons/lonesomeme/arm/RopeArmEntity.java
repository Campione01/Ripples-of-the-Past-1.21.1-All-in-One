package rotp.addons.lonesomeme.arm;

import java.util.Arrays;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.GameMasterBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.CommonHooks;
import net.neoforged.neoforge.common.util.TriState;
import rotp.addons.lonesomeme.LonesomeMeAddon;
import rotp.addons.lonesomeme.rope.LonesomeRopeEntity;
import rotp.addons.lonesomeme.rope.RopeCurve;
import rotp.addons.lonesomeme.travel.BodyTravelEffect;
import rotp.addons.lonesomeme.travel.RopePath;
import rotp.core.api.simulation.EntitySimulations;
import rotp.core.subsystems.timestop.TimeStopState;

/** Unsaved arm; only the owning server player can submit its held input. */
public final class RopeArmEntity extends Entity {
    public static final int TRAVEL_TICKS = 8;
    public static final InteractionHand HAND = InteractionHand.MAIN_HAND;
    private static final Map<ServerPlayer, RopeArmEntity> ACTIVE_ARMS = new IdentityHashMap<>();
    private static final EntityDataAccessor<Integer> OWNER_ID = SynchedEntityData.defineId(RopeArmEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> ROPE_ID = SynchedEntityData.defineId(RopeArmEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Optional<UUID>> OWNER_UUID = SynchedEntityData.defineId(RopeArmEntity.class, EntityDataSerializers.OPTIONAL_UUID);
    private static final EntityDataAccessor<Optional<UUID>> ROPE_UUID = SynchedEntityData.defineId(RopeArmEntity.class, EntityDataSerializers.OPTIONAL_UUID);
    private static final EntityDataAccessor<Long> PHASE_START = SynchedEntityData.defineId(RopeArmEntity.class, EntityDataSerializers.LONG);
    private static final EntityDataAccessor<Boolean> RETURNING = SynchedEntityData.defineId(RopeArmEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Boolean> VIEWING = SynchedEntityData.defineId(RopeArmEntity.class, EntityDataSerializers.BOOLEAN);
    // Settled by the server where a way begins, never on the way, so that the arm does not jump between the two.
    private static final EntityDataAccessor<Boolean> STRAIGHT = SynchedEntityData.defineId(RopeArmEntity.class, EntityDataSerializers.BOOLEAN);
    // The place where the way back began.
    private static final EntityDataAccessor<Float> RETURN_FROM = SynchedEntityData.defineId(RopeArmEntity.class, EntityDataSerializers.FLOAT);
    private static final double LOADED_MARGIN_BLOCKS = 0.4;
    // The view begins 0.05 before the eye, and further out toward the corners of the screen.
    private static final double EYE_MARGIN_BLOCKS = 0.15;

    private @Nullable ServerPlayer serverOwner;
    private @Nullable LonesomeRopeEntity serverRope;
    private int returnTicks;
    // Places on the way at the last tick and at this one: 0 at the hand, 1 at the hook.
    private float placeOld;
    private float place;
    private boolean attackHeld;
    private boolean useHeld;
    private boolean useRequested;
    private boolean waitForUseRelease;
    private @Nullable Dispatch dispatch;
    private @Nullable Entity dispatchEntity;
    private @Nullable BlockPos dispatchBlock;
    private @Nullable ItemStack dispatchItem;
    private @Nullable BlockPos miningPos;
    private @Nullable BlockState miningState;
    private @Nullable ItemStack miningTool;
    private float miningProgress;

    public RopeArmEntity(EntityType<? extends RopeArmEntity> type, Level level) {
        super(type, level);
        noPhysics = true;
        setNoGravity(true);
    }

    /** Called by the server ability after the normal cost/ownership admission checks. */
    public static boolean toggle(LivingEntity user) {
        if (!(user instanceof ServerPlayer owner) || !validOwner(owner)) return false;
        RopeArmEntity existing = getArmOf(owner);
        if (existing != null) return existing.beginReturn();
        LonesomeRopeEntity rope = LonesomeRopeEntity.getAttachedRope(owner);
        if (rope == null || rope.getOwner() != owner || rope.level() != owner.level()) return false;
        ServerLevel level = owner.serverLevel();
        Vec3 hand = rope.getStartPos(1.0F);
        if (!loadedAt(level, hand)) return false;
        RopeArmEntity arm = new RopeArmEntity(LonesomeMeAddon.ARM.get(), level);
        arm.serverOwner = owner;
        arm.serverRope = rope;
        arm.entityData.set(OWNER_ID, owner.getId());
        arm.entityData.set(ROPE_ID, rope.getId());
        arm.entityData.set(OWNER_UUID, Optional.of(owner.getUUID()));
        arm.entityData.set(ROPE_UUID, Optional.of(rope.getUUID()));
        arm.entityData.set(PHASE_START, level.getGameTime());
        arm.entityData.set(STRAIGHT, !isLineLoaded(level, rope));
        arm.absMoveTo(hand.x, hand.y, hand.z, owner.getYRot(), owner.getXRot());
        if (!level.addFreshEntity(arm)) return false;
        ACTIVE_ARMS.put(owner, arm);
        return true;
    }

    public static @Nullable RopeArmEntity getArmOf(LivingEntity user) {
        if (user instanceof ServerPlayer owner) {
            RopeArmEntity arm = ACTIVE_ARMS.get(owner);
            return arm != null && arm.isAlive() && arm.level() == owner.level() && arm.serverOwner == owner ? arm : null;
        }
        if (!user.level().isClientSide()) return null;
        // Asked each tick, and each frame for each player that is drawn.
        for (RopeArmEntity arm : user.level().getData(LonesomeMeAddon.ARMS)) {
            if (arm.isAlive() && arm.getOwner() == user) return arm;
        }
        return null;
    }

    /** The server has stopped: whoever is still in the map belongs to a world that is gone. */
    public static void forgetAll() { ACTIVE_ARMS.clear(); }

    public static void end(LivingEntity user) {
        if (user instanceof ServerPlayer owner) {
            RopeArmEntity arm = ACTIVE_ARMS.get(owner);
            if (arm != null && arm.serverOwner == owner) arm.retire();
        }
    }

    public int getOwnerId() { return entityData.get(OWNER_ID); }
    public int getRopeId() { return entityData.get(ROPE_ID); }

    public @Nullable LivingEntity getOwner() {
        if (!level().isClientSide()) return serverOwner;
        return level().getEntity(getOwnerId()) instanceof LivingEntity owner
                && entityData.get(OWNER_UUID).filter(owner.getUUID()::equals).isPresent() ? owner : null;
    }

    public @Nullable LonesomeRopeEntity getRope() {
        if (!level().isClientSide()) return serverRope;
        return level().getEntity(getRopeId()) instanceof LonesomeRopeEntity rope
                && entityData.get(ROPE_UUID).filter(rope.getUUID()::equals).isPresent() ? rope : null;
    }

    public boolean isReturning() { return entityData.get(RETURNING); }

    public boolean isActive() {
        return isAlive() && !isReturning() && elapsed() > TRAVEL_TICKS;
    }

    public boolean beginReturn() {
        if (level().isClientSide() || isReturning() || !isAlive()) return false;
        clearInput();
        float from = getProgress(0.0F);
        entityData.set(RETURN_FROM, from);
        // Only at the hook do both ways begin at the same point.
        if (from >= 1.0F && serverRope != null) entityData.set(STRAIGHT, !isLineLoaded((ServerLevel) level(), serverRope));
        returnTicks = 0;
        entityData.set(PHASE_START, level().getGameTime());
        entityData.set(RETURNING, true);
        entityData.set(VIEWING, false);
        return true;
    }

    /** Donor Arm View: only the camera follows this flag; input and authority do not depend on it. */
    public boolean isViewing() { return entityData.get(VIEWING); }

    public boolean toggleViewing() {
        if (level().isClientSide() || isReturning() || !isAlive()) return false;
        entityData.set(VIEWING, !isViewing());
        return true;
    }

    /** The place on the way, from 0 at the hand to 1 at the hook. Either way takes {@link #TRAVEL_TICKS}, wherever it begins. */
    public float getProgress(float partialTick) {
        float progress = Mth.clamp((elapsed() + partialTick) / TRAVEL_TICKS, 0.0F, 1.0F);
        return isReturning() ? entityData.get(RETURN_FROM) * (1.0F - progress) : progress;
    }

    /** Whether it goes straight from hand to hook although the rope hangs, as a part of the rope is not loaded. */
    public boolean goesStraight() { return entityData.get(STRAIGHT); }

    private Vec3 onTheWay(LonesomeRopeEntity rope, float place, float partialTick) {
        if (goesStraight() || place <= 0.0F || place >= 1.0F) {
            return rope.getStartPos(partialTick).lerp(rope.getEndPos(partialTick), place);
        }
        return RopePath.along(rope.getLine(partialTick), place);
    }

    /**
     * Where it is drawn between two ticks. A tick is an eighth of the rope, and the straight piece between two of its places
     * cuts off what the rope bends in between. Client side.
     */
    public Vec3 getDrawnPosition(float partialTick) {
        LonesomeRopeEntity rope = getRope();
        return tickCount < 2 || placeOld == place || rope == null || getOwner() == null ? getPosition(partialTick)
                : onTheWay(rope, Mth.lerp(partialTick, placeOld, place), partialTick);
    }

    /** Where its palm is drawn: on the rope, and beside a block the rope touches, never in it. Client side. */
    public Vec3 getPalm(float partialTick) {
        return ArmPose.palm(level(), getDrawnPosition(partialTick));
    }

    /**
     * The eye of who looks through the arm: along the rope as the arm is drawn, and beside a block, never in it.
     *
     * @param eye the eye over the straight piece between the last two places of the arm
     */
    public Vec3 getDrawnEye(Vec3 eye, float partialTick) {
        return RopeCurve.clearOf(level(), eye.add(getDrawnPosition(partialTick)).subtract(getPosition(partialTick)),
                EYE_MARGIN_BLOCKS);
    }

    /**
     * Where the arm sees, aims and strikes from, the same place for all three. {@link #getEyePosition(float)} is in the ceiling
     * the arm hangs from, or in an overhang above its hook, and what starts there meets nothing but that block. Both sides.
     */
    public Vec3 getEye(float partialTick) {
        return getDrawnEye(getEyePosition(partialTick), partialTick);
    }

    // The client's crosshair asks here for blocks, and RopeArmPickMixin for creatures.
    @Override
    public HitResult pick(double distance, float partialTick, boolean hitFluids) {
        Vec3 eye = getEye(partialTick);
        return level().clip(new ClipContext(eye, eye.add(getViewVector(partialTick).scale(distance)), ClipContext.Block.OUTLINE,
                hitFluids ? ClipContext.Fluid.ANY : ClipContext.Fluid.NONE, this));
    }

    // At the hook its own place is in the block the hook is in, where it is dark.
    @Override
    public Vec3 getLightProbePosition(float partialTick) {
        return getPalm(partialTick);
    }

    // A client that knows owner and rope places the arm itself. The server's place comes only with a change of its data and
    // is some ticks old: it would throw the arm, and the camera on it, back for a moment.
    @Override
    public void lerpTo(double x, double y, double z, float yRot, float xRot, int steps) {
        if (getOwner() == null || getRope() == null) super.lerpTo(x, y, z, yRot, xRot, steps);
    }

    private long elapsed() {
        if (level().isClientSide()) return Math.max(0L, level().getGameTime() - entityData.get(PHASE_START));
        return isReturning() ? returnTicks : tickCount;
    }

    /** Only authenticated key state; no client positions, reach, items or targets. */
    public static boolean acceptInput(ServerPlayer sender, UUID exactArm, boolean attackHeld, boolean useHeld) {
        RopeArmEntity arm = getArmOf(sender);
        if (arm == null || !arm.getUUID().equals(exactArm) || arm.isReturning() || !arm.hasAttachedRope(sender)) return false;
        if (!canUseInputs(sender)) {
            arm.clearInput();
            arm.waitForUseRelease = useHeld;
            return false;
        }
        if (!useHeld) arm.waitForUseRelease = false;
        if (useHeld && !arm.useHeld && !arm.waitForUseRelease) arm.useRequested = true;
        arm.attackHeld = attackHeld;
        arm.useHeld = useHeld;
        if (!attackHeld) arm.resetMining();
        return true;
    }

    @Override
    public void tick() {
        super.tick();
        LivingEntity owner = getOwner();
        LonesomeRopeEntity rope = getRope();
        if (level() instanceof ServerLevel level) {
            // A copy King Crimson's Epitaph room ticks (EntitySimulations) has no owner: an arm keeps its owner only while it
            // lives. It does nothing, as its removal would be replayed on the real arm.
            if (serverOwner == null && EntitySimulations.isSimulated(this)) return;
            if (serverOwner == null || !validOwner(serverOwner) || ACTIVE_ARMS.get(serverOwner) != this
                    || rope == null || !rope.isAlive() || rope.level() != level || rope.getOwner() != serverOwner) {
                retire();
                return;
            }
            if (!isReturning() && (!hasAttachedRope(serverOwner) || BodyTravelEffect.isTravelling(serverOwner))) beginReturn();
            if (isReturning() && ++returnTicks > TRAVEL_TICKS) {
                retire();
                return;
            }
            if (!canUseInputs(serverOwner)) clearInput();
        }
        if (owner == null || rope == null) return;
        placeOld = place;
        place = getProgress(0.0F);
        Vec3 next = onTheWay(rope, place, 1.0F);
        if (level() instanceof ServerLevel level && !loadedAt(level, next)) {
            retire();
            return;
        }
        setPos(next.x, next.y, next.z);
        setYRot(owner.getYRot());
        setXRot(owner.getXRot());
        if (serverOwner != null && isActive()) performInteractions(serverOwner);
    }

    private static boolean validOwner(ServerPlayer owner) {
        return owner.isAlive() && !owner.hasDisconnected() && !owner.isSpectator()
                && owner.serverLevel().getEntity(owner.getUUID()) == owner && LonesomeMeAddon.ownsStand(owner);
    }

    private boolean hasAttachedRope(ServerPlayer owner) {
        return validOwner(owner) && serverOwner == owner && owner.level() == level()
                && serverRope != null && serverRope.isAlive() && serverRope.level() == level()
                && serverRope.getOwner() == owner && LonesomeRopeEntity.getAttachedRope(owner) == serverRope;
    }

    private static boolean canUseInputs(ServerPlayer owner) {
        return owner.containerMenu == owner.inventoryMenu && !BodyTravelEffect.isTravelling(owner)
                && !TimeStopState.shouldFreezeOnServer(owner);
    }

    private void performInteractions(ServerPlayer owner) {
        if (!attackHeld && !useRequested) return;
        if (!hasAttachedRope(owner) || !canUseInputs(owner)) {
            clearInput();
            return;
        }
        ServerLevel level = owner.serverLevel();
        double reach = LonesomeMeAddon.armReach(owner);
        Vec3 from = getEye(1.0F), to = from.add(owner.getLookAngle().scale(reach));
        AABB area = new AABB(from, to).inflate(1.0);
        boolean use = useRequested;
        useRequested = false;
        if (!loaded(level, area)) {
            resetMining();
            return;
        }
        BlockHitResult hit = level.clip(new ClipContext(from, to, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, this));
        BlockHitResult block = hit.getType() == HitResult.Type.BLOCK ? hit : null;
        double closest = block == null ? Double.POSITIVE_INFINITY : from.distanceToSqr(block.getLocation());
        Entity ahead = null, containing = null;
        for (Entity candidate : level.getEntities(this, area, entity -> entity != owner && entity.isAlive()
                && entity.isPickable() && !entity.isSpectator() && !(entity instanceof LonesomeRopeEntity)
                && !(entity instanceof RopeArmEntity) && level.getWorldBorder().isWithinBounds(entity.blockPosition()))) {
            AABB box = candidate.getBoundingBox().inflate(candidate.getPickRadius() + 0.1);
            if (box.contains(from)) {
                containing = candidate;
                continue;
            }
            var contact = box.clip(from, to);
            if (contact.isEmpty()) continue;
            double distance = from.distanceToSqr(contact.get());
            if (distance < closest) {
                closest = distance;
                ahead = candidate;
            }
        }
        if (attackHeld) {
            Entity target = ahead != null ? ahead : containing;
            if (target != null) attack(owner, target);
            else if (block != null) mine(owner, level, block);
            else resetMining();
        }
        if (use && isActive() && hasAttachedRope(owner) && canUseInputs(owner)) {
            if (ahead != null) use(owner, level, ahead, null);
            else if (block != null) use(owner, level, null, block);
            else use(owner, level, containing, null);
        }
    }

    private void attack(ServerPlayer owner, Entity target) {
        resetMining();
        if (owner.getAttackStrengthScale(0.5F) < 0.9F || !target.isAlive() || !target.isAttackable()
                || target instanceof ItemEntity || target instanceof ExperienceOrb
                || target instanceof Player player && !owner.canHarmPlayer(player)
                || !owner.getMainHandItem().isItemEnabled(owner.serverLevel().enabledFeatures())) return;
        owner.swing(HAND, true);
        beginDispatch(Dispatch.ATTACK, target, null);
        try {
            owner.attack(target);
            owner.resetAttackStrengthTicker();
        }
        finally {
            endDispatch();
        }
    }

    private void mine(ServerPlayer owner, ServerLevel level, BlockHitResult hit) {
        BlockPos pos = hit.getBlockPos();
        if (!canTouchBlock(owner, level, pos) || owner.blockActionRestricted(level, pos, owner.gameMode.getGameModeForPlayer())) {
            resetMining();
            return;
        }
        BlockState state = level.getBlockState(pos);
        ItemStack tool = owner.getMainHandItem();
        if (state.isAir() || state.getDestroySpeed(level, pos) < 0.0F
                || state.getBlock() instanceof GameMasterBlock && !owner.canUseGameMasterBlocks()
                || !tool.isItemEnabled(level.enabledFeatures()) || !tool.getItem().canAttackBlock(state, level, pos, owner)) {
            resetMining();
            return;
        }
        beginDispatch(Dispatch.BLOCK_ATTACK, null, pos);
        try {
            if (!pos.equals(miningPos) || state != miningState || tool != miningTool) {
                resetMining();
                var start = CommonHooks.onLeftClickBlock(owner, pos, hit.getDirection(),
                        ServerboundPlayerActionPacket.Action.START_DESTROY_BLOCK);
                if (start.isCanceled() || start.getUseItem() == TriState.FALSE) return;
                miningPos = pos.immutable();
                miningState = state;
                miningTool = tool;
            }
            float progress = owner.isCreative() ? 1.0F : state.getDestroyProgress(owner, level, pos);
            if (!(progress > 0.0F) || !Float.isFinite(progress)) {
                resetMining();
                return;
            }
            miningProgress += progress;
            level.destroyBlockProgress(getId(), pos, Math.min(9, (int) (miningProgress * 10.0F)));
            if (miningProgress >= 1.0F) {
                owner.swing(HAND, true);
                owner.gameMode.destroyBlock(pos);
                resetMining();
            }
        }
        finally {
            endDispatch();
        }
    }

    private void use(ServerPlayer owner, ServerLevel level, @Nullable Entity target, @Nullable BlockHitResult hit) {
        ItemStack stack = owner.getMainHandItem();
        if (!stack.isItemEnabled(level.enabledFeatures()) || target != null && !target.isAlive()) return;
        if (hit != null && !canUseBlock(owner, level, stack, hit)) return;
        owner.swing(HAND, true);
        InteractionResult result = InteractionResult.PASS;
        if (target != null || hit != null) {
            beginDispatch(target != null ? Dispatch.ENTITY_USE : Dispatch.BLOCK_USE, target,
                    hit == null ? null : hit.getBlockPos());
            try {
                result = target != null ? owner.interactOn(target, HAND) : owner.gameMode.useItemOn(owner, level, stack, HAND, hit);
            }
            finally {
                endDispatch();
            }
        }
        if (result.consumesAction() || result == InteractionResult.FAIL || !isActive()
                || !hasAttachedRope(owner) || !canUseInputs(owner)) return;
        ItemStack actual = owner.getMainHandItem();
        if (actual.isEmpty() || !actual.isItemEnabled(level.enabledFeatures())) return;
        beginDispatch(Dispatch.ITEM_USE, null, null);
        try {
            owner.gameMode.useItem(owner, level, actual, HAND);
        }
        finally {
            endDispatch();
        }
    }

    private static boolean canUseBlock(ServerPlayer owner, ServerLevel level, ItemStack stack, BlockHitResult hit) {
        BlockPos pos = hit.getBlockPos();
        if (!canTouchBlock(owner, level, pos) || !loadedBlock(level, pos.relative(hit.getDirection()))) return false;
        if (level.getBlockState(pos).getBlock() instanceof GameMasterBlock && !owner.canUseGameMasterBlocks()) return false;
        if (stack.getItem() instanceof BlockItem blockItem) {
            if (blockItem.getBlock() instanceof GameMasterBlock && !owner.canUseGameMasterBlocks()) return false;
            return canTouchBlock(owner, level, new BlockPlaceContext(owner, HAND, stack, hit).getClickedPos());
        }
        return true;
    }

    private static boolean canTouchBlock(ServerPlayer owner, ServerLevel level, BlockPos pos) {
        return !level.isOutsideBuildHeight(pos) && loadedBlock(level, pos)
                && level.getWorldBorder().isWithinBounds(pos) && level.mayInteract(owner, pos);
    }

    private static boolean loadedBlock(ServerLevel level, BlockPos pos) {
        return level.getChunkSource().getChunkNow(SectionPos.blockToSectionCoord(pos.getX()),
                SectionPos.blockToSectionCoord(pos.getZ())) != null;
    }

    private static boolean isLineLoaded(ServerLevel level, LonesomeRopeEntity rope) {
        return Arrays.stream(rope.getLine()).allMatch(point -> loadedAt(level, point));
    }

    private static boolean loadedAt(ServerLevel level, Vec3 place) {
        return loaded(level, new AABB(place, place).inflate(LOADED_MARGIN_BLOCKS));
    }

    private static boolean loaded(ServerLevel level, AABB bounds) {
        for (int x = SectionPos.blockToSectionCoord(Mth.floor(bounds.minX)); x <= SectionPos.blockToSectionCoord(Mth.floor(bounds.maxX)); x++) {
            for (int z = SectionPos.blockToSectionCoord(Mth.floor(bounds.minZ)); z <= SectionPos.blockToSectionCoord(Mth.floor(bounds.maxZ)); z++) {
                if (level.getChunkSource().getChunkNow(x, z) == null) return false;
            }
        }
        return true;
    }

    /** The root listener suppresses body use and allows only the corresponding remote dispatch below. */
    public static boolean blocksBodyInteraction(LivingEntity user) { return getArmOf(user) != null; }

    public static boolean allowsRemoteAttack(LivingEntity user, Entity target) {
        RopeArmEntity arm = getArmOf(user);
        return arm != null && arm.dispatch == Dispatch.ATTACK && arm.dispatchEntity == target;
    }

    public static boolean allowsRemoteEntityUse(LivingEntity user, Entity target) {
        RopeArmEntity arm = getArmOf(user);
        return arm != null && arm.dispatch == Dispatch.ENTITY_USE && arm.dispatchEntity == target;
    }

    public static boolean allowsRemoteBlockAttack(LivingEntity user, BlockPos pos) {
        RopeArmEntity arm = getArmOf(user);
        return arm != null && arm.dispatch == Dispatch.BLOCK_ATTACK && pos.equals(arm.dispatchBlock);
    }

    public static boolean allowsRemoteBlockUse(LivingEntity user, BlockPos pos) {
        RopeArmEntity arm = getArmOf(user);
        return arm != null && arm.dispatch == Dispatch.BLOCK_USE && pos.equals(arm.dispatchBlock);
    }

    public static boolean allowsRemoteItemUse(LivingEntity user) {
        RopeArmEntity arm = getArmOf(user);
        return arm != null && arm.dispatch == Dispatch.ITEM_USE;
    }

    public static boolean allowsRemoteItemUseStart(LivingEntity user, ItemStack item) {
        RopeArmEntity arm = getArmOf(user);
        return arm != null && arm.dispatchItem == item && (arm.dispatch == Dispatch.ITEM_USE
                || arm.dispatch == Dispatch.BLOCK_USE || arm.dispatch == Dispatch.ENTITY_USE);
    }

    private void beginDispatch(Dispatch dispatch, @Nullable Entity target, @Nullable BlockPos pos) {
        this.dispatch = dispatch;
        dispatchEntity = target;
        dispatchBlock = pos;
        dispatchItem = serverOwner == null ? null : serverOwner.getMainHandItem();
    }

    private void endDispatch() {
        dispatch = null;
        dispatchEntity = null;
        dispatchBlock = null;
        dispatchItem = null;
    }

    private void clearInput() {
        if (useHeld) waitForUseRelease = true;
        attackHeld = useHeld = useRequested = false;
        resetMining();
    }

    private void resetMining() {
        if (miningPos != null && level() instanceof ServerLevel level) level.destroyBlockProgress(getId(), miningPos, -1);
        miningPos = null;
        miningState = null;
        miningTool = null;
        miningProgress = 0.0F;
    }

    private void retire() {
        clearInput();
        discard();
    }

    @Override
    public void onAddedToLevel() {
        super.onAddedToLevel();
        level().getData(LonesomeMeAddon.ARMS).add(this);
    }

    @Override
    public void onRemovedFromLevel() {
        level().getData(LonesomeMeAddon.ARMS).remove(this);
        clearInput();
        if (serverOwner != null && ACTIVE_ARMS.get(serverOwner) == this) ACTIVE_ARMS.remove(serverOwner);
        super.onRemovedFromLevel();
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(OWNER_ID, -1).define(ROPE_ID, -1).define(OWNER_UUID, Optional.empty()).define(ROPE_UUID, Optional.empty())
                .define(PHASE_START, 0L).define(RETURNING, false).define(VIEWING, false)
                .define(STRAIGHT, false).define(RETURN_FROM, 1.0F);
    }

    @Override public boolean shouldBeSaved() { return false; }
    // An arm is never restored. King Crimson's Epitaph copies are loaded too, and are simulated before they load: their
    // removal would be replayed on the real arm.
    @Override protected void readAdditionalSaveData(CompoundTag tag) { if (!EntitySimulations.isSimulated(this)) discard(); }
    @Override protected void addAdditionalSaveData(CompoundTag tag) {}
    @Override public boolean shouldRenderAtSqrDistance(double distance) { return distance < 36864.0; }

    private enum Dispatch { ATTACK, BLOCK_ATTACK, ENTITY_USE, BLOCK_USE, ITEM_USE }
}
