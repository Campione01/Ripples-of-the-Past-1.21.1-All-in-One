package rotp.core.impl.stands.goldexperience;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import javax.annotation.Nullable;

import com.google.gson.JsonParseException;

import rotp.core.api.creature.BirthOrder;
import rotp.core.api.creature.LifeformPoints;
import rotp.core.api.creature.LifeformTier;
import rotp.core.api.history.MadeOf;
import rotp.core.api.simulation.EntitySimulations;
import rotp.core.api.stand.StandUserSize;
import rotp.core.core.JojoMod;
import rotp.core.impl.stands.goldexperience.returneffect.LifeformReturnEffect;
import rotp.core.customobjects.ObjectEntity;
import rotp.core.entityattachment.custom_effect.EntityCustomEffectType;
import rotp.core.init.ModEntityTypes;
import rotp.core.powersystem.standpower.effect.StandEffectInstance;
import rotp.core.util.functions.NBTUtil;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.DoubleTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/*
 * One lifeform its user created, and the server's record of it: the creature is followed wherever it goes, through
 * unloaded chunks and other dimensions, and the record ends when it dies, is reverted or no longer exists.
 */
public class GECreatedLifeformEffect extends StandEffectInstance {
    // the owner: a lifeform that has lived 7 minutes no longer takes one of its creator's 16 places
    public static final int COUNTED_TICKS = 7 * 60 * 20;
    public static final int MAX_COPY_TICKS = 300 * 20;
    public static final String GENE_COPY_TAG = "jojo_ripples:ge_lifeform_copy";
    static final String BORN_TAG = "jojo_ripples:ge_lifeform_born";
    static final String BORN_WITH_STAND_TAG = "jojo_ripples:ge_lifeform_stand";
    /** The modifier of its maximum health its creator's tier gives a lifeform at birth (LifeformTier#birthHealthFactor). */
    public static final ResourceLocation BIRTH_HEALTH = JojoMod.resLoc("lifeform_birth_health");
    private static final int RELOCATE_INTERVAL = 20;
    private static final Map<UUID, GECreatedLifeformEffect> BY_CREATURE = new ConcurrentHashMap<>();
    @Nullable private UUID indexedId;
    private ItemStack sourceItem = ItemStack.EMPTY;
    private ItemStack sourceEntityItemView = ItemStack.EMPTY;
    @Nullable private CompoundTag sourceEntityNbt;
    private BlockState sourceBlock;
    @Nullable private CompoundTag sourceBlockEntityNbt;
    private UUID followTarget;
    private GETransformationEntity.FollowTargetMode followTargetMode;
    private Component sourceName = Component.empty();
    private boolean productEffectsApplied;
    private boolean toothSource;
    private long createdGameTime = -1;
    // a record saved before the creation time was kept: its age is guessed until the creature tells it
    private boolean createdTimeGuessed;
    @Nullable private ResourceKey<Level> lastDimension;
    @Nullable private Vec3 lastPos;
    @Nullable private ResourceLocation lifeformType;
    @Nullable private Component lifeformName;
    @Nullable private String kindId;
    private int lifeformPoints;
    @Nullable private UUID geneCopy;
    private long copyEndsAt = -1;
    private boolean weakened;
    private boolean budgetReleased;
    @Nullable private ResourceLocation copyStandId;
    private int copyStandResolveLevel;
    // taken off its creator's panel: the record ends and the creature stays as it is
    private boolean forgotten;
    private boolean usingReturnSource;
    private boolean returnedByOrder;
    @Nullable private PendingReturnCast pendingReturnCast;

    private record PendingReturnCast(Mob caster, LifeformReturnEffect.Cast cast) {}
    // the orders it is born with (GoldExperienceBirthOrders): given once, when the creature first stands there
    private final List<BirthOrder> birthOrders = new ArrayList<>();
    private boolean bornOrdersGiven;

    public GECreatedLifeformEffect(EntityCustomEffectType<?> effectType) {
        super(effectType);
        needsTarget = true;
    }

    public void setSourceItem(ItemStack sourceItem) {
        setSourceItem(sourceItem, false);
    }

    public void setSourceItem(ItemStack sourceItem, boolean wholeStack) {
        this.sourceItem = sourceItem.copy();
        if (!wholeStack && !this.sourceItem.isEmpty()) {
            this.sourceItem.setCount(1);
        }
        this.toothSource = false;
        refreshSourceName();
    }

    public void setSourceBlock(BlockState sourceBlock) {
        setSourceBlock(sourceBlock, null);
    }

    public void setSourceBlock(BlockState sourceBlock, @Nullable CompoundTag sourceBlockEntityNbt) {
        this.sourceBlock = sourceBlock;
        this.sourceBlockEntityNbt = sourceBlockEntityNbt != null ? sourceBlockEntityNbt.copy() : null;
        this.toothSource = false;
        refreshSourceName();
    }

    public void setSourceEntity(CompoundTag sourceEntityNbt, ItemStack sourceEntityItemView) {
        this.sourceEntityNbt = sourceEntityNbt.copy();
        this.sourceEntityItemView = sourceEntityItemView.copy();
        if (!this.sourceEntityItemView.isEmpty()) {
            this.sourceEntityItemView.setCount(1);
        }
        this.toothSource = ObjectEntity.isToothSourceTag(this.sourceEntityNbt);
        refreshSourceName();
    }

    public void setFollowTarget(UUID followTarget, GETransformationEntity.FollowTargetMode followTargetMode) {
        this.followTarget = followTarget;
        this.followTargetMode = followTargetMode;
    }

    /** The birth orders its creator picked (創生後指令), begun when the creature is born. */
    public void setBirthOrders(List<BirthOrder> orders) {
        birthOrders.clear();
        birthOrders.addAll(orders);
    }

    /**
     * Its transformation has just put the creature in the world: the record follows the creature from now on (its bond
     * and its orders with it), before its user's next tick would find it.
     */
    static void creatureBorn(GETransformationEntity transformation, Entity creature) {
        GECreatedLifeformEffect effect = BY_CREATURE.get(transformation.getUUID());
        if (effect != null && !effect.isStopped() && effect.getTarget() == transformation) {
            effect.setTargetEntity(creature);
            effect.applyLifeformSpawnEffects(creature);
            effect.remember(creature);
            effect.index();
        }
    }

    public ItemStack getItemView() {
        if (!sourceItem.isEmpty()) {
            return sourceItem.copy();
        }
        if (!sourceEntityItemView.isEmpty()) {
            return sourceEntityItemView.copy();
        }
        if (sourceBlock != null) {
            return new ItemStack(sourceBlock.getBlock());
        }
        return ItemStack.EMPTY;
    }

    public Component getSourceName() {
        return sourceName;
    }

    public boolean isToothSource() {
        return toothSource;
    }

    /** The game time it was created at, -1 when not known (a client that was not sent it). */
    public long getCreatedGameTime() {
        return createdGameTime;
    }

    public long getAge(long gameTime) {
        return createdGameTime < 0 ? 0 : Math.max(gameTime - createdGameTime, 0);
    }

    public boolean countsTowardLimit(long gameTime) {
        return isGeneCopy() || createdGameTime < 0 || gameTime - createdGameTime < COUNTED_TICKS;
    }

    public void setLifeformPoints(@Nullable String kindId, int points) {
        if (points < 1 || points > LifeformTier.MAX_POINT_CAP) {
            throw new IllegalArgumentException("Invalid lifeform point cost: " + points);
        }
        this.kindId = kindId;
        this.lifeformPoints = points;
    }

    public int lifeformPoints() {
        if (lifeformPoints == 0 && level instanceof ServerLevel serverLevel) {
            Entity target = getTarget();
            Entity body = target instanceof GETransformationEntity forming ? forming.getTransformationTarget() : target;
            ResourceLocation remembered = lifeformType != null ? lifeformType : body != null ? EntityType.getKey(body.getType()) : null;
            String id = kindId != null ? kindId : remembered != null ? remembered.toString() : null;
            var kind = GoldExperienceLifeforms.subtypeFromId(id);
            if (kind.isPresent()) {
                lifeformPoints = LifeformPoints.of(kind.get(), serverLevel);
            }
            else {
                lifeformPoints = 1;
                JojoMod.getLogger().warn("Missing lifeform kind {} for a saved record. Counting one point.", id);
            }
        }
        return Math.max(1, lifeformPoints);
    }

    public void setGeneCopy(UUID geneId, long endsAt, boolean weakened, @Nullable ResourceLocation standId, int resolveLevel) {
        this.geneCopy = Objects.requireNonNull(geneId);
        this.copyEndsAt = endsAt;
        this.weakened = weakened;
        this.copyStandId = standId;
        this.copyStandResolveLevel = resolveLevel;
    }

    public boolean isGeneCopy() { return geneCopy != null; }
    @Nullable public UUID geneCopyId() { return geneCopy; }
    public long copyEndsAt() { return copyEndsAt; }
    public boolean weakened() { return weakened; }
    @Nullable public ResourceLocation copyStandId() { return copyStandId; }
    public int copyStandResolveLevel() { return copyStandResolveLevel; }

    public int remainingCountedTicks(long now) {
        return isGeneCopy() ? (int) Math.clamp(copyEndsAt - now, 0, MAX_COPY_TICKS)
                : (int) Math.max(0, COUNTED_TICKS - getAge(now));
    }

    public static boolean hasBirthStamp(Entity creature) {
        return creature.getPersistentData().contains(BORN_TAG, Tag.TAG_LONG);
    }

    /**
     * Whether the Stand is part of the life it was given (Coco Jumbo with Mr. President): then it is no second user's. One
     * born before that was written down has the stamp of its birth alone.
     */
    public static boolean isBornWithStand(Entity creature) {
        return creature.getPersistentData().getBoolean(BORN_WITH_STAND_TAG)
                || creature.getType() == ModEntityTypes.COCO_JUMBO_TURTLE.get() && hasBirthStamp(creature);
    }

    /** The creature's own birth stamp survives unloading and removal of its roster record. */
    public static boolean isPermanent(Entity creature) {
        CompoundTag data = creature.getPersistentData();
        return data.contains(BORN_TAG, Tag.TAG_LONG)
                && !data.getBoolean(GENE_COPY_TAG) && creature.level().getGameTime() - data.getLong(BORN_TAG) >= COUNTED_TICKS;
    }

    // as in 1.16 a lifeform that still counts turns back when its creator dies, leaves a published server or loses
    // his Stand (a Temp Disc's loan and return included); one past the 7 minutes is free of him and stays
    @Override
    public boolean removedOnUserDeath() {
        return super.removedOnUserDeath() && countsTowardLimit(level.getGameTime());
    }

    @Override
    public boolean removedOnUserLogout() {
        return super.removedOnUserLogout() && countsTowardLimit(level.getGameTime());
    }

    // its creator's Stand becoming another that reverts lifeforms (Gold Experience to Requiem) keeps it his
    @Override
    public boolean removedOnStandChanged() {
        return super.removedOnStandChanged() && countsTowardLimit(level.getGameTime())
                && GoldExperienceLifeformRoster.revertAbility(getUserPower()) == null;
    }

    @Override
    public void onStandChanged() {
        rotp.core.api.creature.CreatureBonds.invalidate(getTarget());
    }

    /**
     * The owner's permanence: a lifeform past its counting time can no longer be turned back, only taken off its
     * creator's panel, which ends the record and leaves the creature as it is.
     */
    public void forget() {
        if (getTarget() == null && !level.isClientSide()) {
            relocate();
        }
        if (getTarget() instanceof LivingEntity creature) {
            stampBirth(creature);
        }
        forgotten = true;
        remove();
    }

    // owner decision 2 (R773): one free of its creator is reality and stays
    @Override
    public boolean endsOnNullification() {
        return countsTowardLimit(level.getGameTime());
    }

    @Override
    public boolean helpsTarget() {
        return getTargetLiving() != null && !(getTargetLiving() instanceof Enemy);
    }

    @Nullable
    public ResourceKey<Level> getLastDimension() {
        return lastDimension;
    }

    @Nullable
    public Vec3 getLastPos() {
        return lastPos;
    }

    /** What the lifeform is, or is turning into while it forms. */
    @Nullable
    public ResourceLocation getLifeformType() {
        return lifeformType;
    }

    @Nullable
    public Component getLifeformName() {
        return lifeformName;
    }

    @Override
    protected void start() {
        if (level != null && !level.isClientSide()) {
            if (createdGameTime < 0) {
                createdGameTime = level.getGameTime() - tickCount;
                createdTimeGuessed = tickCount > 0;
            }
            index();
        }
    }

    @Override
    public void updateTarget(Level effectLevel) {
        // a player keeps his effects through a portal: his lifeforms are looked for from where he is now
        LivingEntity user = getStandUser();
        if (user != null && user.level() != level) {
            level = user.level();
        }
        if (!level.isClientSide()) {
            Entity target = getTarget();
            Entity born = target instanceof GETransformationEntity transformation && !target.isAlive()
                    ? transformation.getTransformationTarget() : null;
            if (born != null && born.isAlive() && born.isAddedToLevel()) {
                setTargetEntity(born);
            }
            else if (target instanceof LivingEntity living && living.isDeadOrDying()) {
                // 1.16: keep the killed body as target so stop() turns it back into its source
                remove();
                return;
            }
            else if (target != null && target.isRemoved()) {
                Entity.RemovalReason reason = target.getRemovalReason();
                boolean isTakenOut = reason == Entity.RemovalReason.KILLED || reason == Entity.RemovalReason.DISCARDED;
                // a rewind that does not reach its creator puts a new object with its id in its place
                if (isTakenOut && findTarget() == null) {
                    // gone without the death that turns it back: nothing is left to revert
                    if (!isGeneCopy()) clearTarget();
                    remove();
                    return;
                }
                setTargetEntity(null);
                if (isTakenOut || reason == Entity.RemovalReason.CHANGED_DIMENSION) {
                    relocate();
                }
            }
        }
        super.updateTarget(level);
        if (!level.isClientSide()) {
            if (getTarget() == null && getTargetUUID() != null && tickCount % RELOCATE_INTERVAL == 0) {
                relocate();
            }
            Entity target = getTarget();
            applyLifeformSpawnEffects(target);
            remember(target);
            index();
        }
    }

    // the lifeform in another dimension than its user's, or back in his
    private void relocate() {
        Entity found = findTarget();
        if (found != null) {
            setTargetEntity(found);
        }
    }

    @Nullable
    private Entity findTarget() {
        UUID id = getTargetUUID();
        MinecraftServer server = level.getServer();
        if (id == null || server == null) {
            return null;
        }
        for (ServerLevel candidate : server.getAllLevels()) {
            Entity found = candidate.getEntity(id);
            if (found != null && found.isAlive()) {
                return found;
            }
        }
        for (ServerLevel candidate : server.getAllLevels()) {
            Entity found = findFormerTarget(candidate);
            if (found != null) {
                return found;
            }
        }
        return null;
    }

    // a struck pig is the same lifeform as a zombified piglin, and turns back into the same source
    @Override
    public void onTargetTurned(LivingEntity into) {
        super.onTargetTurned(into);
        if (getTarget() == into) {
            remember(into);
            index();
        }
    }

    private void remember(@Nullable Entity target) {
        if (target == null) {
            return;
        }
        lastDimension = target.level().dimension();
        lastPos = target.position();
        Entity creature = target instanceof GETransformationEntity transformation
                ? transformation.getTransformationTarget() : target;
        if (creature != null) {
            lifeformType = BuiltInRegistries.ENTITY_TYPE.getKey(creature.getType());
            lifeformName = creature.getCustomName();
            if (creature == target) {
                stampBirth(creature);
            }
        }
    }

    // the age is kept with the creature too, so a record that lost its own takes it back
    private void stampBirth(Entity creature) {
        CompoundTag data = creature.getPersistentData();
        if (isGeneCopy()) {
            data.putBoolean(GENE_COPY_TAG, true);
        }
        if (data.contains(BORN_TAG, Tag.TAG_LONG)) {
            if (createdTimeGuessed) {
                createdGameTime = data.getLong(BORN_TAG);
                createdTimeGuessed = false;
            }
        }
        else if (createdGameTime >= 0) {
            data.putLong(BORN_TAG, createdGameTime);
        }
    }

    // the server's records by their creature, for an arrival to find its record without a look at every entity's data;
    // a copy of the record on a copy of its user outside the world (EntitySimulations) would take the real one's place
    private void index() {
        if (EntitySimulations.isSimulated(getStandUser())) {
            return;
        }
        UUID id = getTargetUUID();
        if (!Objects.equals(id, indexedId)) {
            if (indexedId != null) {
                BY_CREATURE.remove(indexedId, this);
            }
            if (id != null) {
                BY_CREATURE.put(id, this);
            }
            indexedId = id;
        }
    }

    private void unindex() {
        if (indexedId != null) {
            BY_CREATURE.remove(indexedId, this);
            indexedId = null;
        }
    }

    void detachOnLogout() {
        remember(getTarget());
        setTargetEntity(null);
        // The normal login sync runs updateTarget and indexes the record again.
        unindex();
    }

    /**
     * A creature came into a level of the server, as its chunk loaded or it arrived from another dimension, maybe where
     * nobody has the chunk loaded: if it is a lifeform, its record learns where it is before it can be reached.
     */
    static void noteArrival(Entity creature) {
        GECreatedLifeformEffect effect = BY_CREATURE.get(creature.getUUID());
        if (effect == null || effect.isStopped()) {
            return;
        }
        Entity target = effect.getTarget();
        // through a portal the record still holds the creature that left until its next tick
        if (target == null || target.isRemoved()) {
            effect.lastDimension = creature.level().dimension();
            effect.lastPos = creature.position();
        }
    }

    static void forgetServerRecords() {
        BY_CREATURE.clear();
    }

    @Override
    protected void tick() {
        if (level instanceof ServerLevel serverLevel) {
            Entity target = getTarget();
            long now = level.getGameTime();
            if (isGeneCopy() && now >= copyEndsAt) {
                remove();
                return;
            }
            if (isGeneCopy() && copyEndsAt - now <= 100 && target instanceof Mob && tickCount % 5 == 0) {
                serverLevel.sendParticles(ParticleTypes.WAX_ON, target.getX(), target.getY() + target.getBbHeight() * 0.5,
                        target.getZ(), 2, target.getBbWidth() * 0.3, target.getBbHeight() * 0.25, target.getBbWidth() * 0.3, 0.02);
            }
            // 1.16 ties a lifeform to its creator while it still takes one of the 16 places: it costs him stamina every
            // tick and turns back when he has none, or when he is too far in its own dimension. Past the 7 minutes it is
            // free of him and goes on existing wherever he goes
            boolean tied = countsTowardLimit(now);
            if (!tied && !budgetReleased) {
                budgetReleased = true;
                GoldExperienceLifeformState.onBudgetMayHaveChanged(getStandUser());
            }
            if (tied) {
                Entity lifeform = target instanceof GETransformationEntity transformation
                        && transformation.getTransformationTarget() != null ? transformation.getTransformationTarget() : target;
                LifeformTier tier = LifeformTier.of(userPower);
                if (userPower != null
                        && !userPower.consumeStamina(GoldExperienceCreateLifeformAbility.getStaminaCostTicking(lifeform, tier), true)) {
                    remove();
                    return;
                }
                double leash = tier.leash() * StandUserSize.stand(getStandUser()).rangeScale();
                if (target != null && target.level() == getStandUser().level()
                        && target.distanceToSqr(getStandUser()) > leash * leash) {
                    remove();
                    return;
                }
            }
            if (tied && target != null && followTarget != null && followTargetMode != null && target.level() instanceof ServerLevel targetLevel) {
                Entity followTargetEntity = targetLevel.getEntity(followTarget);
                // the pigeon's letter has arrived: its way there is its automatic Follow of the addressee
                if (followTargetMode == GETransformationEntity.FollowTargetMode.DELIVERY
                        && followTargetEntity != null && followTargetEntity.distanceToSqr(target) < 4.0) {
                    remove();
                    return;
                }
            }
        }
    }

    // its creator is its owner by its bond (api.creature.CreatureBonds), which keeps it off him while it counts
    private void applyLifeformSpawnEffects(@Nullable Entity target) {
        if (target instanceof Mob mob) {
            giveOrdersAtBirth(mob);
        }
        applyProductEffects(target);
    }

    private void giveOrdersAtBirth(Mob creature) {
        LivingEntity user = getStandUser();
        if (bornOrdersGiven || user == null) {
            return;
        }
        bornOrdersGiven = true;
        if (countsTowardLimit(level.getGameTime())) {
            if (!isGeneCopy()) giveBirthHealth(creature, LifeformTier.of(getUserPower()).birthHealthFactor());
            GoldExperienceBirthOrders.give(creature, user, getUserPower(), followTarget, followTargetMode, birthOrders);
        }
    }

    // a stronger life than its kind's (Requiem's tier), for good: the creature keeps it past its counting time
    private static void giveBirthHealth(Mob creature, float factor) {
        AttributeInstance maxHealth = creature.getAttribute(Attributes.MAX_HEALTH);
        if (factor == 1.0F || maxHealth == null || maxHealth.hasModifier(BIRTH_HEALTH)) {
            return;
        }
        maxHealth.addPermanentModifier(new AttributeModifier(BIRTH_HEALTH, factor - 1.0F,
                AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
        creature.setHealth(creature.getMaxHealth());
    }

    private void applyProductEffects(@Nullable Entity target) {
        if (productEffectsApplied || target instanceof GETransformationEntity || !(target instanceof LivingEntity living)) {
            return;
        }

        List<MobEffectInstance> effects = GEProductEffectsState.getItemEffects(sourceItem);
        if (effects.isEmpty() && !sourceEntityItemView.isEmpty()) {
            effects = GEProductEffectsState.getItemEffects(sourceEntityItemView);
        }
        if (!effects.isEmpty()) {
            GEProductEffectsState.get(living).setProductEffects(effects);
        }
        productEffectsApplied = true;
    }

    @Nullable
    public static GECreatedLifeformEffect returnRecord(Mob creature, UUID issuer) {
        GECreatedLifeformEffect record = BY_CREATURE.get(creature.getUUID());
        if (record == null || record.isStopped() || record.getStandUser() == null
                || !record.getStandUser().getUUID().equals(issuer)
                || record.level.getServer() != creature.level().getServer()
                || !record.countsTowardLimit(creature.level().getGameTime()) || isPermanent(creature)) {
            return null;
        }
        return record;
    }

    /** Returns true while a scroll is being cast and the creature must stay. */
    public boolean useSourceAndReturn(Mob creature, @Nullable Entity returnTarget, boolean touched) {
        if (usingReturnSource || returnedByOrder || isStopped()) {
            return false;
        }
        if (isGeneCopy()) {
            remove();
            return false;
        }
        if (pendingReturnCast != null) {
            return true;
        }
        ItemStack item = sourceItem.isEmpty() ? sourceEntityItemView : sourceItem;
        usingReturnSource = true;
        try {
            var result = LifeformReturnEffect.use(creature, getStandUser().getUUID(), returnTarget, touched, item);
            if (result.cast() != null) {
                pendingReturnCast = new PendingReturnCast(creature, result.cast());
                if (result.cast().consumed()) {
                    setReturnLeftover(ItemStack.EMPTY);
                }
                return true;
            }
            if (!item.isEmpty()) {
                setReturnLeftover(result.leftover());
            }
            finishOrderReturn(creature);
            return false;
        } finally {
            usingReturnSource = false;
        }
    }

    public boolean tickReturnCast(Mob creature) {
        PendingReturnCast pending = pendingReturnCast;
        if (pending != null && pending.caster() == creature) {
            LifeformReturnEffect.CastProgress progress = pending.cast().tick();
            if (progress == LifeformReturnEffect.CastProgress.USED || pending.cast().consumed()) {
                setReturnLeftover(ItemStack.EMPTY);
            }
            if (progress == LifeformReturnEffect.CastProgress.RUNNING) {
                return false;
            }
            pendingReturnCast = null;
        } else {
            cancelReturnCast();
        }
        finishOrderReturn(creature);
        return true;
    }

    public void cancelReturnCast() {
        PendingReturnCast pending = pendingReturnCast;
        pendingReturnCast = null;
        if (pending != null) {
            if (pending.cast().consumed()) {
                setReturnLeftover(ItemStack.EMPTY);
            }
            pending.cast().cancel();
        }
    }

    private void setReturnLeftover(ItemStack leftover) {
        sourceItem = leftover;
        sourceEntityNbt = null;
        sourceEntityItemView = ItemStack.EMPTY;
    }

    private void finishOrderReturn(Mob creature) {
        if (!returnedByOrder) {
            returnedByOrder = true;
            remove();
            GETransformationEntity.restoreEntitySource(creature, getStandUser(), sourceItem, sourceBlock,
                    sourceBlockEntityNbt, sourceEntityNbt, sourceEntityItemView, true);
        }
    }

    // the source of a gene copy lies down by itself, see LifeformCopyReturns
    @Override
    @Nullable
    public MadeOf targetMadeOf() {
        return isGeneCopy() || forgotten || usingReturnSource || returnedByOrder || !countsTowardLimit(level.getGameTime())
                ? null : new MadeOf(sourceEntityNbt, sourceItem, sourceBlock, sourceBlockEntityNbt);
    }

    @Override
    protected void stop() {
        if (level instanceof ServerLevel serverLevel) {
            unindex();
            cancelReturnCast();
            Entity target = getTarget();
            if (isGeneCopy() && getTargetUUID() != null) {
                LifeformCopyReturns.restore(serverLevel, getTargetUUID(), target, sourceItem, getStandUser());
            }
            else if (target != null && !forgotten && !usingReturnSource && !returnedByOrder
                    && countsTowardLimit(level.getGameTime())) {
                GETransformationEntity.restoreEntitySource(target, getStandUser(), sourceItem, sourceBlock,
                        sourceBlockEntityNbt, sourceEntityNbt, sourceEntityItemView);
            }
            GoldExperienceLifeformState.onBudgetMayHaveChanged(getStandUser());
        }
    }

    @Override
    public void writeAdditionalPacketData(FriendlyByteBuf buf, boolean sendingToUser) {
        super.writeAdditionalPacketData(buf, sendingToUser);
        if (sendingToUser) {
            writeSourceItem(buf);
            if (buf instanceof RegistryFriendlyByteBuf registryBuf) {
                ComponentSerialization.TRUSTED_STREAM_CODEC.encode(registryBuf, getSourceName());
            }
            buf.writeBoolean(toothSource);
            // the user's client counts its lifeforms toward the limit by age, as the server does
            buf.writeLong(createdGameTime);
        }
    }

    @Override
    public void readAdditionalPacketData(FriendlyByteBuf buf, boolean clientIsUser) {
        super.readAdditionalPacketData(buf, clientIsUser);
        if (clientIsUser) {
            sourceItem = readSourceItem(buf);
            if (buf instanceof RegistryFriendlyByteBuf registryBuf) {
                sourceName = ComponentSerialization.TRUSTED_STREAM_CODEC.decode(registryBuf);
            }
            toothSource = buf.readBoolean();
            createdGameTime = buf.readLong();
        }
    }

    @Override
    protected void writeAdditionalSaveData(CompoundTag nbt) {
        super.writeAdditionalSaveData(nbt);
        if (!sourceItem.isEmpty()) {
            nbt.put(GETransformationEntity.SOURCE_ITEM, sourceItem.save(level.registryAccess()));
        }
        if (sourceEntityNbt != null) {
            nbt.put(GETransformationEntity.SOURCE_ENTITY, sourceEntityNbt.copy());
        }
        if (!sourceEntityItemView.isEmpty()) {
            nbt.put(GETransformationEntity.SOURCE_LOOK, sourceEntityItemView.save(level.registryAccess()));
        }
        NBTUtil.put(nbt, "GESourceBlock", sourceBlock, BlockState.CODEC);
        if (sourceBlockEntityNbt != null) {
            nbt.put(GETransformationEntity.SOURCE_BLOCK_ENTITY, sourceBlockEntityNbt.copy());
        }
        if (followTarget != null && followTargetMode != null) {
            nbt.putUUID("GEFollowTarget", followTarget);
            nbt.putString("GEFollowMode", followTargetMode.name());
        }
        nbt.putBoolean("GEProductEffectsApplied", productEffectsApplied);
        nbt.putInt("GELifeformPoints", lifeformPoints());
        if (kindId != null) nbt.putString("GELifeformKind", kindId);
        if (geneCopy != null) {
            nbt.putUUID("GEGeneCopy", geneCopy);
            nbt.putLong("GEGeneEndsAt", copyEndsAt);
            nbt.putBoolean("GEGeneWeakened", weakened);
            if (copyStandId != null) nbt.putString("GEGeneStand", copyStandId.toString());
            nbt.putInt("GEGeneResolve", copyStandResolveLevel);
        }
        nbt.putBoolean("GEBornOrdersGiven", bornOrdersGiven);
        if (!birthOrders.isEmpty()) {
            ListTag orders = new ListTag();
            birthOrders.forEach(order -> orders.add(order.save()));
            nbt.put("GEBirthOrders", orders);
        }
        nbt.putBoolean("GEToothSource", toothSource);
        if (createdGameTime >= 0 && !createdTimeGuessed) {
            nbt.putLong("GECreatedTime", createdGameTime);
        }
        if (lastDimension != null && lastPos != null) {
            nbt.putString("GELastDimension", lastDimension.location().toString());
            nbt.put("GELastPos", newDoubleList(lastPos.x, lastPos.y, lastPos.z));
        }
        if (lifeformType != null) {
            nbt.putString("GELifeformType", lifeformType.toString());
        }
        if (lifeformName != null) {
            nbt.putString("GELifeformName", Component.Serializer.toJson(lifeformName, level.registryAccess()));
        }
    }

    private static ListTag newDoubleList(double... values) {
        ListTag list = new ListTag();
        for (double value : values) {
            list.add(DoubleTag.valueOf(value));
        }
        return list;
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag nbt) {
        super.readAdditionalSaveData(nbt);
        if (nbt.contains(GETransformationEntity.SOURCE_ITEM, Tag.TAG_COMPOUND)) {
            sourceItem = ItemStack.parseOptional(level.registryAccess(), nbt.getCompound(GETransformationEntity.SOURCE_ITEM));
        }
        sourceEntityNbt = nbt.contains(GETransformationEntity.SOURCE_ENTITY, Tag.TAG_COMPOUND)
                ? nbt.getCompound(GETransformationEntity.SOURCE_ENTITY).copy() : null;
        if (nbt.contains(GETransformationEntity.SOURCE_LOOK, Tag.TAG_COMPOUND)) {
            sourceEntityItemView = ItemStack.parseOptional(level.registryAccess(), nbt.getCompound(GETransformationEntity.SOURCE_LOOK));
        }
        sourceBlock = NBTUtil.getOptional(nbt, "GESourceBlock", BlockState.CODEC).orElse(null);
        sourceBlockEntityNbt = nbt.contains(GETransformationEntity.SOURCE_BLOCK_ENTITY, Tag.TAG_COMPOUND)
                ? nbt.getCompound(GETransformationEntity.SOURCE_BLOCK_ENTITY).copy() : null;
        followTarget = nbt.hasUUID("GEFollowTarget") ? nbt.getUUID("GEFollowTarget") : null;
        followTargetMode = null;
        if (followTarget != null && nbt.contains("GEFollowMode", Tag.TAG_STRING)) {
            try {
                followTargetMode = GETransformationEntity.FollowTargetMode.valueOf(nbt.getString("GEFollowMode"));
            }
            catch (IllegalArgumentException ignored) {
                followTarget = null;
            }
        }
        productEffectsApplied = nbt.getBoolean("GEProductEffectsApplied");
        lifeformPoints = Math.clamp(nbt.getInt("GELifeformPoints"), 0, LifeformTier.MAX_POINT_CAP);
        kindId = nbt.contains("GELifeformKind", Tag.TAG_STRING) ? nbt.getString("GELifeformKind") : null;
        geneCopy = nbt.hasUUID("GEGeneCopy") ? nbt.getUUID("GEGeneCopy") : null;
        copyEndsAt = nbt.getLong("GEGeneEndsAt");
        weakened = nbt.getBoolean("GEGeneWeakened");
        copyStandId = nbt.contains("GEGeneStand", Tag.TAG_STRING) ? ResourceLocation.tryParse(nbt.getString("GEGeneStand")) : null;
        copyStandResolveLevel = Math.max(0, nbt.getInt("GEGeneResolve"));
        // a record from before the orders was born long ago: none are given to it now
        bornOrdersGiven = !nbt.contains("GEBornOrdersGiven", Tag.TAG_BYTE) || nbt.getBoolean("GEBornOrdersGiven");
        birthOrders.clear();
        ListTag orders = nbt.getList("GEBirthOrders", Tag.TAG_COMPOUND);
        for (int i = 0; i < orders.size(); i++) {
            BirthOrder order = BirthOrder.load(orders.getCompound(i));
            if (order != null) {
                birthOrders.add(order);
            }
        }
        toothSource = nbt.contains("GEToothSource", Tag.TAG_BYTE)
                ? nbt.getBoolean("GEToothSource")
                : ObjectEntity.isToothSourceTag(sourceEntityNbt);
        createdGameTime = nbt.contains("GECreatedTime", Tag.TAG_LONG) ? nbt.getLong("GECreatedTime") : -1;
        lastDimension = null;
        lastPos = null;
        ResourceLocation dimensionId = ResourceLocation.tryParse(nbt.getString("GELastDimension"));
        ListTag pos = nbt.getList("GELastPos", Tag.TAG_DOUBLE);
        if (dimensionId != null && pos.size() == 3) {
            lastDimension = ResourceKey.create(Registries.DIMENSION, dimensionId);
            lastPos = new Vec3(pos.getDouble(0), pos.getDouble(1), pos.getDouble(2));
        }
        lifeformType = nbt.contains("GELifeformType", Tag.TAG_STRING)
                ? ResourceLocation.tryParse(nbt.getString("GELifeformType")) : null;
        lifeformName = null;
        if (nbt.contains("GELifeformName", Tag.TAG_STRING)) {
            try {
                lifeformName = Component.Serializer.fromJson(nbt.getString("GELifeformName"), level.registryAccess());
            }
            catch (JsonParseException unreadable) {
                // the lifeform then bears the name of its kind
                lifeformName = null;
            }
        }
        refreshSourceName();
    }

    private void writeSourceItem(FriendlyByteBuf buf) {
        ItemStack itemView = getItemView();
        buf.writeBoolean(!itemView.isEmpty());
        if (!itemView.isEmpty()) {
            buf.writeNbt(itemView.save(level.registryAccess()));
        }
    }

    private ItemStack readSourceItem(FriendlyByteBuf buf) {
        if (!buf.readBoolean()) {
            return ItemStack.EMPTY;
        }
        CompoundTag itemTag = buf.readNbt();
        return itemTag != null ? ItemStack.parseOptional(level.registryAccess(), itemTag) : ItemStack.EMPTY;
    }

    private void refreshSourceName() {
        sourceName = makeSourceName();
    }

    private Component makeSourceName() {
        if (sourceEntityNbt != null && level != null) {
            Entity sourceEntity = EntityType.create(sourceEntityNbt, level).orElse(null);
            if (sourceEntity != null) {
                return sourceEntity.getDisplayName();
            }
        }
        if (!sourceEntityItemView.isEmpty()) {
            return sourceEntityItemView.getHoverName();
        }
        if (!sourceItem.isEmpty()) {
            return sourceItem.getHoverName();
        }
        if (sourceBlock != null) {
            return sourceBlock.getBlock().getName();
        }
        return Component.empty();
    }
}
