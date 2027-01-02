package rotp.addons.scarymonsters.entity;

import java.util.EnumSet;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import javax.annotation.Nullable;

import rotp.addons.scarymonsters.ScaryMonstersAddon;
import rotp.addons.scarymonsters.ScaryMonstersConfig;
import rotp.addons.scarymonsters.ScaryMonstersService;
import rotp.addons.scarymonsters.attack.AttackBorn;
import rotp.addons.scarymonsters.kind.DinosaurKind;
import rotp.addons.scarymonsters.kind.DinosaurKinds;
import rotp.addons.scarymonsters.kind.DinosaurVariants;
import rotp.addons.scarymonsters.kind.SourceClass;
import rotp.addons.scarymonsters.object.SourcePose;
import rotp.addons.scarymonsters.state.SkillDinosaurData;
import rotp.core.api.creature.AnswersUsersHand;
import rotp.core.api.creature.CreatureBackpacks;
import rotp.core.api.creature.CreatureBonds;
import rotp.core.api.entity.MobAiPause;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import rotp.addons.scarymonsters.entity.goal.HerdHurtByTargetGoal;
import rotp.addons.scarymonsters.entity.goal.InstinctHuntGoal;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

public class ScaryDinosaurEntity extends PathfinderMob implements AnswersUsersHand {
    /**
     * The 1.16 {@code SOURCE_WIDTH}/{@code SOURCE_HEIGHT} synched data: the bounding box of the creature
     * (or the 1.7x player) the dinosaur was made from; the renderer scales the model by it. 0 = native size.
     */
    private static final EntityDataAccessor<Float> SOURCE_WIDTH =
            SynchedEntityData.defineId(ScaryDinosaurEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> SOURCE_HEIGHT =
            SynchedEntityData.defineId(ScaryDinosaurEntity.class, EntityDataSerializers.FLOAT);
    /** The 1.16 {@code PLAYER_CONTROLLED} synched data: the client leaves a ridden form dinosaur out of the revert marker. */
    private static final EntityDataAccessor<Boolean> PLAYER_CONTROLLED =
            SynchedEntityData.defineId(ScaryDinosaurEntity.class, EntityDataSerializers.BOOLEAN);

    private static final EntityDataAccessor<Boolean> POSSESSED =
            SynchedEntityData.defineId(ScaryDinosaurEntity.class, EntityDataSerializers.BOOLEAN);

    private static final EntityDataAccessor<String> DINOSAUR_TYPE =
            SynchedEntityData.defineId(ScaryDinosaurEntity.class, EntityDataSerializers.STRING);
    private static final EntityDataAccessor<Float> SIZE_FACTOR =
            SynchedEntityData.defineId(ScaryDinosaurEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> SOURCE_SCALE =
            SynchedEntityData.defineId(ScaryDinosaurEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Boolean> CURING =
            SynchedEntityData.defineId(ScaryDinosaurEntity.class, EntityDataSerializers.BOOLEAN);
    /** The kind's id ({@link DinosaurKind}); empty for old saves, which take today's kind of their size. */
    private static final EntityDataAccessor<String> KIND =
            SynchedEntityData.defineId(ScaryDinosaurEntity.class, EntityDataSerializers.STRING);
    /** Its kind's variant for its source (art v3: raptor_hybrid by source type); empty for a kind without variants. */
    private static final EntityDataAccessor<String> VARIANT =
            SynchedEntityData.defineId(ScaryDinosaurEntity.class, EntityDataSerializers.STRING);
    /** Its owner, for the clients: the full form's motion sight never hides a player's own dinosaurs. */
    private static final EntityDataAccessor<Optional<UUID>> OWNER =
            SynchedEntityData.defineId(ScaryDinosaurEntity.class, EntityDataSerializers.OPTIONAL_UUID);
    /** An object dinosaur's material: its source's map colour (RGB), which tints its carved model; -1 for a creature's. */
    private static final EntityDataAccessor<Integer> MATERIAL =
            SynchedEntityData.defineId(ScaryDinosaurEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Long> EMERGE_TICK =
            SynchedEntityData.defineId(ScaryDinosaurEntity.class, EntityDataSerializers.LONG);
    private static final EntityDataAccessor<CompoundTag> EMERGE_SOURCE =
            SynchedEntityData.defineId(ScaryDinosaurEntity.class, EntityDataSerializers.COMPOUND_TAG);
    private static final EntityDataAccessor<Integer> FLIGHT_STAMINA =
            SynchedEntityData.defineId(ScaryDinosaurEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> MAX_FLIGHT_STAMINA =
            SynchedEntityData.defineId(ScaryDinosaurEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Long> CRUMBLE_TICK =
            SynchedEntityData.defineId(ScaryDinosaurEntity.class, EntityDataSerializers.LONG);
    /**
     * The server game tick its latest melee swing started (-1: none yet): every client picks the swing's clip, bite or
     * attack, from it, and a client that starts tracking mid-swing receives it with the rest (CONTROLLER-SPEC 4).
     */
    private static final EntityDataAccessor<Long> MELEE_TICK =
            SynchedEntityData.defineId(ScaryDinosaurEntity.class, EntityDataSerializers.LONG);
    /** Whether its source had a seat, of all its source classes the one thing a client decides a click by. */
    private static final EntityDataAccessor<Boolean> SEATED_SOURCE =
            SynchedEntityData.defineId(ScaryDinosaurEntity.class, EntityDataSerializers.BOOLEAN);
    private static final ResourceLocation PACK_ALPHA_HEALTH = ScaryMonstersAddon.id("pack_alpha_health");
    private static final String CURE_TICKS = "ScaryCureTicks";
    /** Overworld game time a player became this dinosaur, for the server's cap (possessedPlayerMaxTicks). */
    public static final String POSSESSED_SINCE = "ScaryPossessedSince";

    /** Persistent-data key of the dinosaur snapshot a camouflage stone carries (the 1.16 name). */
    public static final String CAMOUFLAGE_TAG = "DinoSourceNBT";

    private UUID ownerUuid;
    private UUID possessedPlayerUuid;
    private boolean sizeFactorInitialized;
    private boolean riderWasJumping;
    private boolean flightExhausted;
    private boolean glideLaunch;
    private boolean discardWithoutDrops;
    @Nullable private AttackBorn attackBorn;
    /** Made by the virus from a creature (owner 2026-11-25): its health and attack take virusStatFactor. */
    private boolean virusMade;
    /** What its source was (design 0.6.1), as its conversion read it: its pack and the skill's caps go by it. */
    private Set<SourceClass> sourceClasses = Set.of();
    private CompoundTag sourceEntityNbt;
    /** A non-living source (owner 2026-11-25): {Kind: entity|block|item, Data}; null for a creature. */
    public static final String OBJECT_SOURCE = "ObjectSource";
    @Nullable private CompoundTag objectSource;

    public ScaryDinosaurEntity(
            EntityType<? extends ScaryDinosaurEntity> type,
            Level level) {
        super(type, level);
        xpReward = 12;
        refreshDimensions();
        if (!level.isClientSide() && ScaryMonstersConfig.SPEC.isLoaded()) {
            applyDinosaurType(ScaryDinosaurType.MEDIUM, null, true);
        }
    }

    public static AttributeSupplier.Builder createDinosaurAttributes() {
        return createMobAttributes()
                .add(Attributes.MAX_HEALTH, 40.0D)
                .add(Attributes.ATTACK_DAMAGE, 8.0D)
                .add(Attributes.MOVEMENT_SPEED, 0.35D)
                .add(Attributes.FLYING_SPEED, 0.6D)
                .add(Attributes.FOLLOW_RANGE, 32.0D)
                .add(Attributes.KNOCKBACK_RESISTANCE, 0.2D);
    }

    /**
     * 1.16 DinosaurEntity.registerGoals with its NearestAttackableTargetGoal (every living thing) replaced by the kind's
     * instinct (owner 2026-11-25: 「保留物種本能」): it hunts what its kind hunts, never its owner or his friends. It answers
     * what hurts it, and a herd or pack answers for its members; it takes its owner's side only under his orders
     * (owner: 「超出相應指令時間後不再維持保護玩家的本能」; the core's creature layer, DinosaurBonds).
     */
    @Override
    protected void registerGoals() {
        goalSelector.addGoal(1, new MeleeAttackGoal(this, 1.2D, true));
        goalSelector.addGoal(2, wanderGoal());
        goalSelector.addGoal(3, new LookAtPlayerGoal(this, Player.class, 8.0F));
        targetSelector.addGoal(1, new HerdHurtByTargetGoal(this));
        targetSelector.addGoal(2, new InstinctHuntGoal(this));
    }

    /** Called from the constructor of Mob, before a subclass's own fields are set. */
    protected Goal wanderGoal() {
        return new WaterAvoidingRandomStrollGoal(this, 0.8D);
    }

    private boolean isOwner(@Nullable Entity entity) {
        return entity != null && ownerUuid != null && ownerUuid.equals(entity.getUUID());
    }

    @Override
    public boolean doHurtTarget(Entity target) {
        if (attackBorn != null) return attackBorn.bite(this, target);
        return !isOwner(target) && super.doHurtTarget(target);
    }

    @Override
    public void setTarget(@Nullable LivingEntity target) {
        if (attackBorn == null || target == null || attackBorn.canTarget(this, target)) super.setTarget(target);
    }

    @Override
    public boolean fireImmune() {
        return entityData != null && getKindId().equals("scary_monsters:ember_raptor") || super.fireImmune();
    }

    public boolean isAttackBorn() {
        return attackBorn != null || level().isClientSide() && getKind().list() == DinosaurKind.KindList.ATTACK;
    }

    @Nullable
    public AttackBorn getAttackBorn() {
        return attackBorn;
    }

    public void setAttackBorn(AttackBorn state) {
        attackBorn = state;
        setCrumbleTick(state.crumbleTick());
    }

    public long getCrumbleTick() {
        return entityData.get(CRUMBLE_TICK);
    }

    public void setCrumbleTick(long tick) {
        entityData.set(CRUMBLE_TICK, tick);
    }

    public long getMeleeTick() {
        return entityData.get(MELEE_TICK);
    }

    @Override
    public void swing(InteractionHand hand, boolean updateSelf) {
        super.swing(hand, updateSelf);
        // vanilla started (and broadcast) a swing only when it set swingTime to -1
        if (!level().isClientSide() && swinging && swingTime == -1) entityData.set(MELEE_TICK, level().getGameTime());
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(SOURCE_WIDTH, 0.0F);
        builder.define(SOURCE_HEIGHT, 0.0F);
        builder.define(PLAYER_CONTROLLED, false);
        builder.define(POSSESSED, false);
        builder.define(CURING, false);
        builder.define(DINOSAUR_TYPE, ScaryDinosaurType.MEDIUM.id());
        builder.define(KIND, "");
        builder.define(VARIANT, "");
        builder.define(OWNER, Optional.empty());
        builder.define(MATERIAL, -1);
        builder.define(EMERGE_TICK, -1L);
        builder.define(EMERGE_SOURCE, new CompoundTag());
        builder.define(FLIGHT_STAMINA, 0);
        builder.define(MAX_FLIGHT_STAMINA, 0);
        builder.define(CRUMBLE_TICK, -1L);
        builder.define(MELEE_TICK, -1L);
        builder.define(SEATED_SOURCE, false);
        builder.define(SIZE_FACTOR, 1.0F);
        builder.define(SOURCE_SCALE, 1.0F);
    }

    /** The kind this dinosaur was made as; an unknown or missing id reads as today's kind of its size class. */
    public DinosaurKind getKind() {
        return DinosaurKinds.resolve(level().isClientSide(), ResourceLocation.tryParse(entityData.get(KIND)),
                getDinosaurType());
    }

    /** The saved kind id as it is, even one no data defines any more (kept so a returning datapack finds it). */
    public String getKindId() {
        return entityData.get(KIND);
    }

    public void setSourceSize(float width, float height) {
        entityData.set(SOURCE_WIDTH, width);
        entityData.set(SOURCE_HEIGHT, height);
        if (!level().isClientSide()) updateSourceScale();
    }

    public ScaryDinosaurType getDinosaurType() {
        return ScaryDinosaurType.fromId(entityData.get(DINOSAUR_TYPE));
    }

    public float getSourceScale() {
        return entityData.get(SOURCE_SCALE);
    }

    public float getSizeFactor() {
        return entityData.get(SIZE_FACTOR);
    }

    public void initializeFromSource(LivingEntity source, DinosaurKind kind) {
        initialize(ScaryDinosaurType.byMaxHealth(source.getMaxHealth()), kind, source.getBbWidth(),
                source.getBbHeight());
        setVariant(DinosaurVariants.pick(kind, source, getDinosaurType()));
        if (isPackAlpha()) setHealth(getMaxHealth());
    }

    public boolean isVirusMade() {
        return virusMade;
    }

    /** Set before {@link #initializeFromSource}, whose stats take it. */
    public void setVirusMade(boolean virusMade) {
        this.virusMade = virusMade;
    }

    /** Server only: always empty on a client, which knows {@link #hasSeatedSource} alone. */
    public Set<SourceClass> sourceClasses() {
        return sourceClasses;
    }

    public void setSourceClasses(Set<SourceClass> classes) {
        sourceClasses = classes.isEmpty() ? Set.of() : Set.copyOf(EnumSet.copyOf(classes));
        entityData.set(SEATED_SOURCE, DinosaurRiding.hasSeat(sourceClasses));
    }

    /** Whether it was made from a mount, a vehicle or a seat. Both sides. */
    public boolean hasSeatedSource() {
        return entityData.get(SEATED_SOURCE);
    }

    public String getVariant() {
        return entityData.get(VARIANT);
    }

    public void setVariant(String variant) {
        entityData.set(VARIANT, variant);
        if (level().isClientSide()) return;
        var health = getAttribute(Attributes.MAX_HEALTH);
        var modifier = health.getModifier(PACK_ALPHA_HEALTH);
        if (isPackAlpha() && modifier == null) {
            health.addPermanentModifier(new AttributeModifier(PACK_ALPHA_HEALTH, 0.15D, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
        } else if (!isPackAlpha() && modifier != null) {
            health.removeModifier(PACK_ALPHA_HEALTH);
            setHealth(Math.min(getHealth(), getMaxHealth()));
        }
    }

    public boolean isPackAlpha() {
        return getKindId().equals("scary_monsters:deinonychus") && getVariant().equals("alpha");
    }

    /** A new dinosaur of this size class and kind, sized by its source's box (a creature's or an object's). */
    public void initialize(ScaryDinosaurType size, DinosaurKind kind, float sourceWidth, float sourceHeight) {
        initializeSizeFactor();
        applyDinosaurType(size, kind, true);
        setSourceSize(sourceWidth, sourceHeight);
    }

    /** Client display only (the Choose Dinosaur screen): this kind at this size class, nothing saved. */
    public void showAs(DinosaurKind kind, ScaryDinosaurType size) {
        entityData.set(DINOSAUR_TYPE, size.id());
        entityData.set(KIND, kind.id().toString());
        entityData.set(SOURCE_SCALE, 1.0F);
        refreshDimensions();
    }

    @Override
    public void onAddedToLevel() {
        super.onAddedToLevel();
        if (!level().isClientSide() && !sizeFactorInitialized) {
            initializeSizeFactor();
            updateSourceScale();
        }
    }

    private void initializeSizeFactor() {
        if (sizeFactorInitialized) return;
        double variation = ScaryMonstersConfig.SIZE_VARIATION.get();
        entityData.set(SIZE_FACTOR, (float) (1.0D + (2.0D * random.nextDouble() - 1.0D) * variation));
        sizeFactorInitialized = true;
    }

    private void updateSourceScale() {
        entityData.set(SOURCE_SCALE, getDinosaurType().scaleForSource(getSourceWidth(), getSourceHeight()) * getSizeFactor());
    }

    @Override
    protected EntityDimensions getDefaultDimensions(Pose pose) {
        if (entityData == null || (isPlayerControlled() && !hasPossessedPlayer())) {
            return super.getDefaultDimensions(pose);
        }
        EntityDimensions standing = getKind().dimensions();
        return (standing != null ? standing : getDinosaurType().standingDimensions()).scale(getSourceScale());
    }

    @Override
    public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
        super.onSyncedDataUpdated(key);
        if (DINOSAUR_TYPE.equals(key) || SOURCE_SCALE.equals(key) || PLAYER_CONTROLLED.equals(key)
                || POSSESSED.equals(key) || KIND.equals(key)) {
            refreshDimensions();
        }
    }

    /** The size class's config stats times the kind's multipliers, plus the kind's armour. A null kind keeps the saved one. */
    private void applyDinosaurType(ScaryDinosaurType type, @Nullable DinosaurKind kind, boolean newDinosaur) {
        entityData.set(DINOSAUR_TYPE, type.id());
        if (kind != null) entityData.set(KIND, kind.id().toString());
        DinosaurKind stats = getKind();
        var settings = type.settings();
        double weaker = virusMade ? ScaryMonstersConfig.VIRUS_STAT_FACTOR.get() : 1.0D;
        getAttribute(Attributes.MAX_HEALTH).setBaseValue(settings.health().get() * stats.health() * weaker);
        getAttribute(Attributes.ATTACK_DAMAGE).setBaseValue(settings.attackDamage().get() * stats.attack() * weaker);
        getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(settings.speed().get() * stats.speed());
        getAttribute(Attributes.ARMOR).setBaseValue(stats.armor());
        setHealth(newDinosaur ? getMaxHealth() : getHealth());
        syncFlightCapacity();
        updateSourceScale();
    }

    public float getSourceWidth() { return entityData.get(SOURCE_WIDTH); }
    public float getSourceHeight() { return entityData.get(SOURCE_HEIGHT); }

    public void setOwnerUuid(@Nullable UUID owner) {
        ownerUuid = owner;
        entityData.set(OWNER, Optional.ofNullable(owner));
        if (!level().isClientSide()) CreatureBonds.invalidate(this);
    }
    public UUID getOwnerUuid() { return ownerUuid; }
    /** The owner as the clients know it. */
    @Nullable
    public UUID getSyncedOwner() { return entityData.get(OWNER).orElse(null); }

    public void setMaterialColor(int rgb) { entityData.set(MATERIAL, rgb < 0 ? -1 : rgb & 0xFFFFFF); }
    public int getMaterialColor() { return entityData.get(MATERIAL); }
    public void setPossessedPlayerUuid(@Nullable UUID player) {
        possessedPlayerUuid = player;
        entityData.set(POSSESSED, player != null);
    }

    public boolean hasPossessedPlayer() {
        return entityData.get(POSSESSED);
    }
    public UUID getPossessedPlayerUuid() { return possessedPlayerUuid; }
    @Override
    public boolean requiresCustomPersistence() {
        return ownerUuid != null || possessedPlayerUuid != null || isCuring() || super.requiresCustomPersistence();
    }

    /** Owner 2026-11-25 (恐龍化無持續時間限制): an owned dinosaur never despawns, however far every player is. */
    @Override
    public boolean removeWhenFarAway(double distanceToClosestPlayer) {
        return ownerUuid == null && super.removeWhenFarAway(distanceToClosestPlayer);
    }
    public void setPlayerControlled(boolean value) {
        entityData.set(PLAYER_CONTROLLED, value);
        if (!level().isClientSide()) CreatureBonds.invalidate(this);
    }
    public boolean isPlayerControlled() { return entityData.get(PLAYER_CONTROLLED); }
    public void setSourceEntityNbt(CompoundTag value) {
        sourceEntityNbt = value != null ? value.copy() : null;
    }
    public CompoundTag getSourceEntityNbt() {
        return sourceEntityNbt != null ? sourceEntityNbt.copy() : new CompoundTag();
    }

    public long getEmergeTick() {
        return entityData.get(EMERGE_TICK);
    }

    public CompoundTag getEmergeSource() {
        return entityData.get(EMERGE_SOURCE).copy();
    }

    public void markEmerged(CompoundTag source) {
        entityData.set(EMERGE_SOURCE, source.copy());
        entityData.set(EMERGE_TICK, level().getGameTime());
    }

    public void setObjectSource(String kind, CompoundTag data) {
        objectSource = new CompoundTag();
        objectSource.putString("Kind", kind);
        objectSource.put("Data", data.copy());
    }

    public boolean hasObjectSource() {
        return objectSource != null;
    }

    public CompoundTag getObjectSource() {
        return objectSource != null ? objectSource.copy() : new CompoundTag();
    }

    public boolean isOrdinaryMount() {
        return !isPlayerControlled() && getFirstPassenger() instanceof Player;
    }

    public int getFlightStaminaTicks() {
        return entityData.get(FLIGHT_STAMINA);
    }

    public int getMaxFlightStaminaTicks() {
        return entityData.get(MAX_FLIGHT_STAMINA);
    }

    private void syncFlightCapacity() {
        int max = DinosaurRiding.flightCapacity(this);
        if (max == getMaxFlightStaminaTicks()) return;
        int current = getMaxFlightStaminaTicks() == 0 ? max : Math.min(max, getFlightStaminaTicks());
        entityData.set(MAX_FLIGHT_STAMINA, max);
        entityData.set(FLIGHT_STAMINA, current);
    }

    boolean spendFlightTick() {
        int stamina = getFlightStaminaTicks();
        if (stamina == 0 || flightExhausted) return false;
        entityData.set(FLIGHT_STAMINA, stamina - 1);
        if (stamina == 1) flightExhausted = true;
        return true;
    }

    boolean consumesGlideLaunch() {
        boolean launch = glideLaunch;
        glideLaunch = false;
        return launch;
    }

    @Override
    protected boolean canAddPassenger(Entity passenger) {
        if (isPlayerControlled()) return super.canAddPassenger(passenger);
        return passenger instanceof Player rider && getPassengers().size() < DinosaurRiding.seats(this).size()
                && (level().isClientSide() || DinosaurRiding.canMount(this, rider));
    }

    @Override
    public boolean isControlledByLocalInstance() {
        return isOrdinaryMount() ? !level().isClientSide() : super.isControlledByLocalInstance();
    }

    @Nullable
    @Override
    public LivingEntity getControllingPassenger() {
        Entity passenger = getFirstPassenger();
        if (isOrdinaryMount()) return (Player) passenger;
        return isPlayerControlled()
                && passenger instanceof Player player
                && ownerUuid != null
                && ownerUuid.equals(player.getUUID())
                ? player : super.getControllingPassenger();
    }

    @Override
    protected void tickRidden(Player player, Vec3 travelVector) {
        super.tickRidden(player, travelVector);
        setRot(player.getYRot(), player.getXRot() * 0.5F);
        yRotO = yBodyRot = yHeadRot = getYRot();
        if (!isOrdinaryMount() || level().isClientSide()) return;
        boolean jumping = DinosaurRiding.jumping(player);
        if (onGround() && !jumping) flightExhausted = false;
        if (jumping && !riderWasJumping && onGround()) {
            if (getKind().body() == DinosaurKind.Body.FLYING) {
                glideLaunch = getMaxFlightStaminaTicks() == 0 && player.zza > 0.65F
                        && getDeltaMovement().horizontalDistance() > 0.10D;
            } else if (!isInWater()) {
                jumpFromGround();
                if (horizontalCollision && getKindId().equals("scary_monsters:raptor_steed")) {
                    setDeltaMovement(getDeltaMovement().x, 0.57D, getDeltaMovement().z);
                }
            }
        }
        riderWasJumping = jumping;
    }

    @Override
    protected Vec3 getRiddenInput(Player player, Vec3 travelVector) {
        return isOrdinaryMount() ? DinosaurRiding.input(this, player) : new Vec3(player.xxa, 0.0D, player.zza);
    }

    @Override
    protected float getRiddenSpeed(Player player) {
        return isOrdinaryMount() ? (level().isClientSide() ? getSpeed() : DinosaurRiding.speed(this)) : 1.3F;
    }

    @Override
    public void travel(Vec3 input) {
        if (level().isClientSide() || !isOrdinaryMount() || !(getControllingPassenger() instanceof Player rider)
                || !DinosaurRiding.moveSpecial(this, rider, input)) super.travel(input);
    }

    @Override
    public boolean shouldRiderSit() { return isOrdinaryMount(); }

    @Override
    protected void positionRider(
            Entity passenger, MoveFunction callback) {
        if (hasPassenger(passenger)) {
            if (isOrdinaryMount()) {
                // the seat bone is on the back; vanilla seats a rider by its own attachment (a player's feet 0.6 lower)
                Vec3 seat = DinosaurRiding.seatPosition(this, passenger);
                Vec3 lift = passenger.getVehicleAttachmentPoint(this);
                callback.accept(passenger, seat.x - lift.x, seat.y - lift.y, seat.z - lift.z);
                return;
            }
            callback.accept(
                    passenger,
                    getX(),
                    getY() + getBbHeight() * 0.75D,
                    getZ());
        }
    }

    public boolean isCuring() {
        return entityData.get(CURING);
    }

    @Override
    public boolean answersHandOf(LivingEntity user) {
        return DinosaurRiding.answersItsOwner(this, user);
    }

    @Override
    protected InteractionResult mobInteract(Player player, InteractionHand hand) {
        ItemStack item = player.getItemInHand(hand);
        if (!ScaryMonstersConfig.DINOSAUR_CURE.get() || !item.is(Items.GOLDEN_APPLE) || isPlayerControlled() || isCuring()
                || !hasEffect(MobEffects.WEAKNESS)
                || possessedPlayerUuid == null && sourceEntityNbt == null && objectSource == null) {
            // vanilla's name tag, spawn egg and lead have had the click already; the cure above comes first
            if (DinosaurRiding.mountOnClick(this, player, hand)) return InteractionResult.sidedSuccess(level().isClientSide());
            return super.mobInteract(player, hand);
        }
        if (!level().isClientSide()) {
            int min = ScaryMonstersConfig.MIN_CURE_TICKS.get();
            int max = Math.max(min, ScaryMonstersConfig.MAX_CURE_TICKS.get());
            int duration = min + random.nextInt(max - min + 1);
            item.consume(1, player);
            getPersistentData().putInt(CURE_TICKS, duration);
            entityData.set(CURING, true);
            removeEffect(MobEffects.WEAKNESS);
            addEffect(new MobEffectInstance(MobEffects.DAMAGE_BOOST, duration));
        }
        return InteractionResult.sidedSuccess(level().isClientSide());
    }

    @Override
    public void tick() {
        if (level() instanceof ServerLevel level) {
            if (ScaryMonstersService.revertDinosaurAfterOwnerDeath(this, level)) return;
            if (attackBorn != null && !attackBorn.tick(this, level)) return;
            if (onGround() && getFlightStaminaTicks() < getMaxFlightStaminaTicks()) {
                entityData.set(FLIGHT_STAMINA, Math.min(getFlightStaminaTicks() + 3, getMaxFlightStaminaTicks()));
            }
            if (isOrdinaryMount()) MobAiPause.pause(this, 2);
            else riderWasJumping = false;
            if (possessedPlayerUuid != null) {
                int cap = ScaryMonstersConfig.POSSESSED_PLAYER_MAX_TICKS.get();
                long now = level.getServer().overworld().getGameTime();
                if (!getPersistentData().contains(POSSESSED_SINCE)) {
                    getPersistentData().putLong(POSSESSED_SINCE, now);
                } else if (cap > 0 && now - getPersistentData().getLong(POSSESSED_SINCE) >= cap
                        && ScaryMonstersService.cureDinosaur(this)) {
                    return;
                }
            }
            int remaining = getPersistentData().getInt(CURE_TICKS);
            entityData.set(CURING, remaining > 0);
            if (remaining == 1 && ScaryMonstersService.cureDinosaur(this)) return;
            if (remaining > 1) getPersistentData().putInt(CURE_TICKS, remaining - 1);
            if (remaining > 0 && tickCount % 20 == 0) {
                level.sendParticles(ParticleTypes.HAPPY_VILLAGER, getX(), getY() + getBbHeight() * 0.5,
                        getZ(), 3, getBbWidth() * 0.5, getBbHeight() * 0.5, getBbWidth() * 0.5, 0.0);
            }
        }
        super.tick();
    }

    public void discardConsumedSource() {
        discardWithoutDrops = true;
        discard();
    }

    @Override
    public void remove(RemovalReason reason) {
        // every end of a dinosaur but its death (the core drops then) and unloading is its turning back
        if (reason == RemovalReason.DISCARDED && !level().isClientSide() && !discardWithoutDrops) {
            CreatureBackpacks.dropAll(this);
        }
        // Make Dinosaur's caps count its live dinosaurs only (design 0.6.4)
        if (reason.shouldDestroy() && level() instanceof ServerLevel server) {
            SourcePose.leaveSource(this);
            SkillDinosaurData.get(server).remove(getUUID());
            if (attackBorn != null) AttackBorn.untrack(server, this);
        }
        super.remove(reason);
    }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        if (ownerUuid != null) tag.putUUID("OwnerUUID", ownerUuid);
        if (possessedPlayerUuid != null) tag.putUUID("PossessedPlayerUUID", possessedPlayerUuid);
        tag.putBoolean("PlayerControlled", isPlayerControlled());
        if (sourceEntityNbt != null) tag.put("SourceEntityNBT", sourceEntityNbt.copy());
        if (objectSource != null) tag.put(OBJECT_SOURCE, objectSource.copy());
        if (attackBorn != null) tag.put("AttackBorn", attackBorn.save(this));
        tag.putString("DinosaurType", getDinosaurType().id());
        if (!getKindId().isEmpty()) tag.putString("Kind", getKindId());
        if (!getVariant().isEmpty()) tag.putString("Variant", getVariant());
        if (virusMade) tag.putBoolean("VirusMade", true);
        if (!sourceClasses.isEmpty()) {
            ListTag classes = new ListTag();
            for (SourceClass sourceClass : sourceClasses) classes.add(StringTag.valueOf(sourceClass.id()));
            tag.put("SourceClasses", classes);
        }
        tag.putFloat("SizeFactor", getSizeFactor());
        tag.putFloat("SourceScale", getSourceScale());
        tag.putFloat("SourceWidth", getSourceWidth());
        tag.putFloat("SourceHeight", getSourceHeight());
        if (getMaterialColor() >= 0) tag.putInt("MaterialColor", getMaterialColor());
        if (getMaxFlightStaminaTicks() > 0) {
            tag.putInt("FlightStamina", getFlightStaminaTicks());
            if (flightExhausted) tag.putBoolean("FlightExhausted", true);
        }
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        setOwnerUuid(tag.hasUUID("OwnerUUID") ? tag.getUUID("OwnerUUID") : null);
        setPossessedPlayerUuid(tag.hasUUID("PossessedPlayerUUID") ? tag.getUUID("PossessedPlayerUUID") : null);
        setPlayerControlled(tag.getBoolean("PlayerControlled"));
        sourceEntityNbt = tag.contains("SourceEntityNBT")
                ? tag.getCompound("SourceEntityNBT") : null;
        objectSource = tag.contains(OBJECT_SOURCE) ? tag.getCompound(OBJECT_SOURCE) : null;
        attackBorn = AttackBorn.load(this, tag.getCompound("AttackBorn"));
        setCrumbleTick(attackBorn != null ? attackBorn.crumbleTick() : -1L);
        setMaterialColor(tag.contains("MaterialColor") ? tag.getInt("MaterialColor") : -1);
        float factor = tag.getFloat("SizeFactor");
        entityData.set(SIZE_FACTOR, Float.isFinite(factor) && factor > 0.0F ? factor : 1.0F);
        sizeFactorInitialized = true;
        entityData.set(KIND, tag.getString("Kind"));
        setVariant(tag.getString("Variant"));
        virusMade = tag.getBoolean("VirusMade");
        Set<SourceClass> classes = EnumSet.noneOf(SourceClass.class);
        for (Tag entry : tag.getList("SourceClasses", Tag.TAG_STRING)) {
            SourceClass sourceClass = SourceClass.byId(entry.getAsString());
            if (sourceClass != null) classes.add(sourceClass);
        }
        setSourceClasses(classes);
        applyDinosaurType(ScaryDinosaurType.fromId(tag.getString("DinosaurType")), null, false);
        if (tag.contains("FlightStamina", Tag.TAG_INT)) {
            entityData.set(FLIGHT_STAMINA, Math.clamp(tag.getInt("FlightStamina"), 0, getMaxFlightStaminaTicks()));
        }
        flightExhausted = tag.getBoolean("FlightExhausted");
        setSourceSize(tag.getFloat("SourceWidth"), tag.getFloat("SourceHeight"));
        float scale = tag.getFloat("SourceScale");
        if (Float.isFinite(scale) && scale > 0.0F) entityData.set(SOURCE_SCALE, scale);
    }

    @Override
    public void die(net.minecraft.world.damagesource.DamageSource source) {
        boolean wasDead = dead;
        super.die(source);
        if (!wasDead && dead) {
            ScaryMonstersService.onPossessedDinosaurTerminal(this, source);
            // Owner 2026-11-25 (coordinator's call): a killed object dinosaur drops what its object drops when mined.
            if (objectSource != null && level() instanceof ServerLevel level) {
                ScaryMonstersService.dropObject(this, level);
                objectSource = null;
                sourceEntityNbt = null;
            }
        }
    }

    /** A camouflage stone of an older save (1.16's camouflage, now the core's Disguise order) back to its dinosaur. */
    public static boolean revertFromBlock(
            ItemEntity item, ServerLevel level) {
        CompoundTag nbt = item.getPersistentData()
                .getCompound(CAMOUFLAGE_TAG);
        if (nbt.isEmpty()) return false;
        Entity entity = EntityType.loadEntityRecursive(
                nbt, level, loaded -> {
                    loaded.moveTo(item.position());
                    return loaded;
                });
        if (!(entity instanceof ScaryDinosaurEntity) || !level.addFreshEntity(entity)) return false;
        // Without its snapshot the stone leaves as plain stone, not as a destroyed camouflage.
        item.getPersistentData().remove(CAMOUFLAGE_TAG);
        item.discard();
        return true;
    }
}
