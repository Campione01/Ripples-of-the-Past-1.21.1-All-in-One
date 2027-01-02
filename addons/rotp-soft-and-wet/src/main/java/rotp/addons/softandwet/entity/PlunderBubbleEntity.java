package rotp.addons.softandwet.entity;

import static rotp.addons.softandwet.SoftAndWetTuning.*;

import java.util.Optional;
import java.util.UUID;
import java.util.function.Predicate;

import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.EntityTypeTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.AreaEffectCloud;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.AbstractGolem;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.EventHooks;
import rotp.addons.softandwet.SoftAndWetAddon;
import rotp.addons.softandwet.SoftAndWetConfig;
import rotp.addons.softandwet.SoftAndWetTargets;
import rotp.addons.softandwet.SoftAndWetTargets.Kind;
import rotp.addons.softandwet.plunder.PlunderContents;
import rotp.addons.softandwet.plunder.PlunderContents.Liquid;
import rotp.addons.softandwet.plunder.PlunderDirectEffects;
import rotp.addons.softandwet.plunder.PlunderEvents;
import rotp.addons.softandwet.plunder.PlunderKind;
import rotp.addons.softandwet.plunder.PlunderedState;
import rotp.core.api.entity.TargetContacts;
import rotp.core.api.perception.PerceptionBlockers;
import rotp.core.api.stand.StandUserSize;
import rotp.core.customobjects.EntityStandVisibility;
import rotp.core.powersystem.standpower.StandUtil;
import rotp.core.subsystems.target.ActionTargetRange;

public final class PlunderBubbleEntity extends Projectile implements EntityStandVisibility {
    private static final EntityDataAccessor<Integer> KIND = SynchedEntityData.defineId(
            PlunderBubbleEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> PHASE = SynchedEntityData.defineId(
            PlunderBubbleEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Boolean> SPREAD = SynchedEntityData.defineId(
            PlunderBubbleEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Optional<UUID>> OWNER = SynchedEntityData.defineId(
            PlunderBubbleEntity.class, EntityDataSerializers.OPTIONAL_UUID);
    private static final EntityDataAccessor<Optional<BlockPos>> ZONE_CENTER = SynchedEntityData.defineId(
            PlunderBubbleEntity.class, EntityDataSerializers.OPTIONAL_BLOCK_POS);
    private static final EntityDataAccessor<Integer> ZONE_RADIUS = SynchedEntityData.defineId(
            PlunderBubbleEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> ZONE_TICKS = SynchedEntityData.defineId(
            PlunderBubbleEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<ItemStack> ITEM = SynchedEntityData.defineId(
            PlunderBubbleEntity.class, EntityDataSerializers.ITEM_STACK);
    private static final EntityDataAccessor<Integer> LIQUID = SynchedEntityData.defineId(
            PlunderBubbleEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Boolean> FIRE = SynchedEntityData.defineId(
            PlunderBubbleEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Integer> GAS_COLOR = SynchedEntityData.defineId(
            PlunderBubbleEntity.class, EntityDataSerializers.INT);

    private final PlunderContents contents = new PlunderContents();
    private int flightTicks;
    private int remainingTicks;
    private long createdAt;
    @Nullable private UUID targetId;
    @Nullable private Vec3 redirectTarget;
    private boolean detached;
    private boolean popping;

    public PlunderBubbleEntity(EntityType<? extends PlunderBubbleEntity> type, Level level) {
        super(type, level);
        createdAt = level.getGameTime();
        setNoGravity(true);
    }

    public static PlunderBubbleEntity launch(LivingEntity owner, Vec3 origin, Vec3 direction, PlunderKind kind,
                                             boolean spread) {
        PlunderBubbleEntity bubble = new PlunderBubbleEntity(SoftAndWetAddon.PLUNDER_BUBBLE.get(), owner.level());
        bubble.setOwner(owner);
        bubble.setPos(origin);
        bubble.entityData.set(KIND, kind.id());
        bubble.entityData.set(SPREAD, spread);
        bubble.setDeltaMovement(direction.normalize().scale(spread ? PLUNDER_SPREAD_SPEED : kind.speed()));
        return bubble;
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(KIND, PlunderKind.SOUND.id());
        builder.define(PHASE, Phase.FLYING.ordinal());
        builder.define(SPREAD, false);
        builder.define(OWNER, Optional.empty());
        builder.define(ZONE_CENTER, Optional.empty());
        builder.define(ZONE_RADIUS, 0);
        builder.define(ZONE_TICKS, 0);
        builder.define(ITEM, ItemStack.EMPTY);
        builder.define(LIQUID, Liquid.NONE.ordinal());
        builder.define(FIRE, false);
        builder.define(GAS_COLOR, 0);
    }

    @Override
    public void setOwner(@Nullable Entity owner) {
        super.setOwner(owner);
        if (owner != null) {
            entityData.set(OWNER, Optional.of(owner.getUUID()));
        }
    }

    @Nullable
    @Override
    public LivingEntity getOwner() {
        return super.getOwner() instanceof LivingEntity owner && owner.level() == level() ? owner : null;
    }

    @Nullable
    public UUID ownerId() {
        return entityData.get(OWNER).orElse(null);
    }

    public long createdAt() {
        return createdAt;
    }

    public PlunderKind getPlunderKind() {
        return PlunderKind.byId(entityData.get(KIND));
    }

    public Phase getPhase() {
        return Phase.byId(entityData.get(PHASE));
    }

    public boolean isFlying() {
        return getPhase() == Phase.FLYING;
    }

    public boolean isCarrying() {
        Phase phase = getPhase();
        return phase == Phase.CARRYING || phase == Phase.RETURNING;
    }

    public boolean isSpread() {
        return entityData.get(SPREAD);
    }

    public int getRemainingTicks() {
        return remainingTicks;
    }

    public ItemStack getCarriedItem() {
        return entityData.get(ITEM);
    }

    public Liquid getCarriedLiquid() {
        return Liquid.values()[entityData.get(LIQUID)];
    }

    public boolean carriesFire() {
        return entityData.get(FIRE);
    }

    public int getGasColor() {
        return entityData.get(GAS_COLOR);
    }

    @Nullable
    public Zone getZone() {
        return isCarrying() && entityData.get(ZONE_TICKS) > 0 && entityData.get(ZONE_CENTER).isPresent()
                ? new Zone(entityData.get(ZONE_CENTER).get(), entityData.get(ZONE_RADIUS), entityData.get(ZONE_TICKS))
                : null;
    }

    @Override
    public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
        super.onSyncedDataUpdated(key);
        if (ZONE_CENTER.equals(key) && isAddedToLevel()) {
            if (entityData.get(ZONE_CENTER).isPresent()) {
                PlunderEvents.trackZone(this);
            } else {
                PlunderEvents.untrackZone(this);
            }
        }
    }

    @Override
    public void onAddedToLevel() {
        super.onAddedToLevel();
        if (entityData.get(ZONE_CENTER).isPresent()) {
            PlunderEvents.trackZone(this);
        }
    }

    @Override
    public void onRemovedFromLevel() {
        super.onRemovedFromLevel();
        if (entityData.get(ZONE_CENTER).isPresent()) {
            PlunderEvents.untrackZone(this);
        }
    }

    @Override
    public boolean onlyVisibleToStandUsers() {
        return true;
    }

    @Override
    public boolean isInvisible() {
        return !level().isClientSide() || clientCantSeeThisStand() || super.isInvisible();
    }

    @Override
    public boolean isInvisibleTo(Player player) {
        return isInvisibleToStandViewer(player, super.isInvisible());
    }

    @Override
    public boolean isPickable() {
        return !isRemoved() && getPhase() != Phase.POPPED;
    }

    @Override
    public float getPickRadius() {
        return 0.0F;
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        if (!level().isClientSide() && !isInvulnerableTo(source)) {
            pop();
            return true;
        }
        return false;
    }

    public void redirect(Vec3 target) {
        if (!level().isClientSide() && !isRemoved() && getPhase() != Phase.POPPED) {
            redirectTarget = target;
        }
    }

    public void recall() {
        if (!level().isClientSide() && getPhase() == Phase.CARRYING) {
            detached = true;
            setPhase(Phase.RETURNING);
        }
    }

    public void pop() {
        release(null, null);
    }

    public boolean clearTargetWithin(Predicate<Vec3> isInRange) {
        if (level() instanceof ServerLevel level) {
            LivingEntity target = target(level);
            if (target != null && isInRange.test(target.position())) {
                pop();
                return true;
            }
        }
        return false;
    }

    public boolean controlsTarget(LivingEntity target) {
        return isCarrying() && target.getUUID().equals(targetId);
    }

    public void captureSound(Holder<SoundEvent> sound, SoundSource source, float volume, float pitch,
                             boolean standHearersOnly) {
        if (isCarrying() && getPlunderKind() == PlunderKind.SOUND) {
            contents.capture(sound, source, volume, pitch, standHearersOnly);
        }
    }

    @Override
    public void tick() {
        super.tick();
        if (!(level() instanceof ServerLevel level)) {
            setPos(position().add(getDeltaMovement()));
            return;
        }

        LivingEntity owner = getOwner();
        if (owner == null || !owner.isAlive() || !SoftAndWetAddon.hasSoftAndWet(owner)) {
            pop();
            return;
        }
        Vec3 redirected = redirectTarget;
        redirectTarget = null;
        if (isFlying()) {
            tickFlight(level, owner, redirected);
        } else if (isCarrying()) {
            tickCarry(level, owner, redirected);
        }
    }

    private void tickFlight(ServerLevel level, LivingEntity owner, @Nullable Vec3 redirected) {
        double range = PLUNDER_RANGE * StandUserSize.stand(owner).rangeScale();
        double rangeSq = range * range;
        if (flightTicks >= PLUNDER_FLIGHT_TICKS || distanceToSqr(owner) > rangeSq) {
            pop();
            return;
        }

        Vec3 motion;
        if (redirected != null) {
            motion = toward(redirected, getPlunderKind().speed());
        } else if (isSpread()) {
            motion = flightTicks < PLUNDER_SPREAD_DRIFT_TICKS ? getDeltaMovement().normalize()
                    .scale(PLUNDER_SPREAD_SPEED * Math.pow(PLUNDER_SPREAD_DRAG, flightTicks + 1)) : Vec3.ZERO;
        } else {
            Vec3 blended = getDeltaMovement().normalize()
                    .lerp(ActionTargetRange.standLooker(owner).getLookAngle(), PLUNDER_STEERING).normalize();
            motion = blended.scale(getPlunderKind().speed());
        }
        flightTicks++;

        // A submerged user can send an oxygen bubble out into breathable air and recover it.
        if (getPlunderKind() == PlunderKind.OXYGEN && owner.isEyeInFluid(FluidTags.WATER)
                && level.getBlockState(BlockPos.containing(center())).isAir()) {
            contents.takeAir();
            startCarry(PLUNDER_CARRY_TICKS);
            recall();
            return;
        }

        Vec3 fromOwner = position().subtract(owner.position());
        boolean reachedRange = fromOwner.add(motion).lengthSqr() > rangeSq;
        if (reachedRange) {
            double along = fromOwner.dot(motion);
            double speedSq = motion.lengthSqr();
            double distance = rangeSq - fromOwner.lengthSqr();
            double fraction = (Math.sqrt(along * along + speedSq * distance) - along) / speedSq;
            motion = motion.scale(fraction);
        }

        HitResult contact = contact(motion, candidate -> mayCollide(owner, candidate), true);
        if (contact != null && !EventHooks.onProjectileImpact(this, contact)) {
            moveBubble(contact.getLocation().subtract(0, getBbHeight() / 2.0, 0), Vec3.ZERO);
            boolean took = contact instanceof BlockHitResult block ? takeFromBlock(level, owner, block)
                    : takeFromEntity(level, owner, ((EntityHitResult) contact).getEntity());
            if (!took) {
                pop();
            } else {
                if (!isCarrying()) {
                    startCarry(PLUNDER_CARRY_TICKS);
                }
                syncContents();
                if (getPlunderKind() == PlunderKind.ITEMS) {
                    recall();
                }
            }
        } else {
            moveBubble(position().add(motion), motion);
            if (reachedRange || flightTicks >= PLUNDER_FLIGHT_TICKS) {
                pop();
            }
        }
    }

    private void tickCarry(ServerLevel level, LivingEntity owner, @Nullable Vec3 redirected) {
        if (remainingTicks <= 0 || --remainingTicks == 0) {
            pop();
            return;
        }
        if (entityData.get(ZONE_CENTER).isPresent()) {
            entityData.set(ZONE_TICKS, remainingTicks);
        }
        LivingEntity target = target(level);
        if (targetId != null && (target == null || !target.isAlive()
                || !hasTargetState(target))) {
            pop();
            return;
        }

        if (redirected != null) {
            detached = true;
            Vec3 motion = toward(redirected, PLUNDER_REDIRECT_SPEED);
            HitResult contact = contact(motion,
                    candidate -> transfersOnContact() && candidate instanceof LivingEntity living
                            && mayAffect(owner, living), false);
            if (contact != null && transfersOnContact() && !EventHooks.onProjectileImpact(this, contact)) {
                moveBubble(contact.getLocation().subtract(0, getBbHeight() / 2.0, 0), Vec3.ZERO);
                release(contact instanceof BlockHitResult block ? block : null,
                        contact instanceof EntityHitResult hit ? (LivingEntity) TargetContacts.owner(hit.getEntity()) : null);
            } else if (contact instanceof BlockHitResult) {
                setDeltaMovement(Vec3.ZERO);
            } else {
                moveBubble(position().add(motion), motion);
            }
        } else if (getPhase() == Phase.RETURNING) {
            returnToOwner(level, owner);
        } else if (!detached && getPlunderKind() == PlunderKind.SIGHT && target != null) {
            moveBubble(target.getEyePosition().add(0, PLUNDER_SIGHT_HEIGHT, 0), Vec3.ZERO);
        } else {
            Vec3 drift = new Vec3(0, PLUNDER_FLOAT_SPEED, 0);
            moveBubble(position().add(drift), drift);
        }
    }

    private void returnToOwner(ServerLevel level, LivingEntity owner) {
        Vec3 destination = owner.position().add(0, owner.getBbHeight() / 2.0, 0);
        if (distanceToSqr(destination) > PLUNDER_DELIVERY_RADIUS * PLUNDER_DELIVERY_RADIUS) {
            Vec3 motion = toward(destination, PLUNDER_RECALL_SPEED);
            moveBubble(position().add(motion), motion);
            return;
        }
        if (getPlunderKind() == PlunderKind.ITEMS) {
            if (contents.deliverItem(level, owner)) {
                pop();
            } else {
                syncContents();
            }
        } else if (contents.hasAir()) {
            owner.setAirSupply(owner.getMaxAirSupply());
            pop();
        } else {
            moveBubble(position(), Vec3.ZERO);
            setPhase(Phase.CARRYING);
        }
    }

    private boolean takeFromEntity(ServerLevel level, LivingEntity owner, Entity contact) {
        Entity target = TargetContacts.owner(contact);
        if (!mayAffect(owner, target)) {
            return false;
        }
        if (getPlunderKind() == PlunderKind.ITEMS) {
            return contents.takeItem(target, owner, level);
        }
        if (getPlunderKind() == PlunderKind.GAS) {
            return contents.takeGas(target);
        }
        if (!(target instanceof LivingEntity living)) {
            return false;
        }
        if (getPlunderKind() == PlunderKind.SIGHT && !(living instanceof Mob || living instanceof Player)) {
            return false;
        }
        if (getPlunderKind() == PlunderKind.OXYGEN) {
            if (living.getRemainingFireTicks() > 0) {
                contents.takeFire(living);
                return true;
            }
            if (living.getType().is(EntityTypeTags.UNDEAD) || living.getType().is(EntityTypeTags.AQUATIC)
                    || living.getType().is(EntityTypeTags.CAN_BREATHE_UNDER_WATER) || living instanceof AbstractGolem) {
                return false;
            }
        }
        int duration = Math.clamp(SoftAndWetConfig.duration(getPlunderKind(), living instanceof Player),
                1, PLUNDER_CARRY_TICKS);
        if (!PlunderDirectEffects.start(contact, this, duration)) {
            return false;
        }
        targetId = living.getUUID();
        startCarry(duration);
        if (getPlunderKind() == PlunderKind.SIGHT) {
            moveBubble(living.getEyePosition().add(0, PLUNDER_SIGHT_HEIGHT, 0), Vec3.ZERO);
        }
        return true;
    }

    private boolean takeFromBlock(ServerLevel level, LivingEntity owner, BlockHitResult hit) {
        BlockPos pos = hit.getBlockPos();
        BlockState state = level.getBlockState(pos);
        return switch (getPlunderKind()) {
            case FRICTION -> {
                if (hit.getDirection() != Direction.UP) {
                    yield false;
                }
                startZone(pos, zoneRadius(owner, PLUNDER_FRICTION_RADIUS), PLUNDER_FRICTION_ZONE_TICKS);
                yield true;
            }
            case SOUND -> {
                startZone(pos, zoneRadius(owner, PLUNDER_SOUND_RADIUS), PLUNDER_SOUND_ZONE_TICKS);
                yield true;
            }
            case MOISTURE -> contents.takeLiquid(level, pos, state, owner);
            case OXYGEN -> contents.takeFire(level, pos, state, owner);
            case HEAT -> contents.takeHeat(level, pos, state, owner);
            default -> false;
        };
    }

    private static int zoneRadius(LivingEntity owner, int radius) {
        return Math.round(radius * StandUserSize.stand(owner).moveSizeScale());
    }

    private void startZone(BlockPos pos, int radius, int duration) {
        startCarry(duration);
        entityData.set(ZONE_CENTER, Optional.of(pos.immutable()));
        entityData.set(ZONE_RADIUS, radius);
        entityData.set(ZONE_TICKS, duration);
    }

    private void startCarry(int duration) {
        remainingTicks = duration;
        setPhase(Phase.CARRYING);
        setDeltaMovement(Vec3.ZERO);
        level().playSound(null, getX(), getY(), getZ(),
                SoftAndWetAddon.PLUNDER_TAKE_SOUND.get(), SoundSource.NEUTRAL, 1, 1);
    }

    private void setPhase(Phase phase) {
        entityData.set(PHASE, phase.ordinal());
    }

    private void syncContents() {
        entityData.set(ITEM, contents.item().copy());
        entityData.set(LIQUID, contents.liquid().ordinal());
        entityData.set(FIRE, contents.hasFire());
        entityData.set(GAS_COLOR, contents.gasColor());
    }

    private boolean mayAffect(LivingEntity owner, Entity target) {
        return SoftAndWetTargets.mayAffect(owner, target, Kind.valueOf(getPlunderKind().name()));
    }

    private boolean mayCollide(LivingEntity owner, Entity candidate) {
        if (candidate == owner || !candidate.isAlive() || candidate.isSpectator()
                || candidate == owner.getVehicle() || owner.hasPassenger(candidate)
                || candidate == StandUtil.getSummonedStand(owner) || PerceptionBlockers.isBlocked(owner, candidate)) {
            return false;
        }
        if (getPlunderKind() == PlunderKind.ITEMS && (candidate instanceof ItemEntity
                || candidate instanceof AbstractArrow arrow && arrow.inGround)) {
            return true;
        }
        if (candidate instanceof Projectile other && other.getOwner() == owner) {
            return false;
        }
        return candidate instanceof LivingEntity || candidate instanceof Projectile
                || getPlunderKind() == PlunderKind.GAS && candidate instanceof AreaEffectCloud;
    }

    private boolean hasTargetState(LivingEntity target) {
        PlunderedState.Entry state = PlunderedState.get(target).entry(getPlunderKind());
        return state != null && state.bubbleId().equals(getUUID());
    }

    @Nullable
    private LivingEntity target(ServerLevel level) {
        return targetId != null && level.getEntity(targetId) instanceof LivingEntity living ? living : null;
    }

    private boolean transfersOnContact() {
        return switch (getPlunderKind()) {
            case MOISTURE -> contents.liquid() != Liquid.NONE;
            case OXYGEN -> contents.hasFire();
            case HEAT, GAS -> true;
            default -> false;
        };
    }

    private void release(@Nullable BlockHitResult block, @Nullable LivingEntity entity) {
        if (!(level() instanceof ServerLevel level) || isRemoved() || getPhase() == Phase.POPPED || popping) {
            return;
        }
        popping = true;
        try {
            if (!contents.dropItem(level, position())) {
                remainingTicks = 0;
                return;
            }
            boolean carrying = isCarrying();
            setPhase(Phase.POPPED);
            LivingEntity affected = target(level);
            if (affected != null) {
                PlunderDirectEffects.release(affected, getPlunderKind(), getUUID());
            }
            if (carrying) {
                releaseContents(level, block, entity);
            }
            discard();
            if (carrying) {
                level.playSound(null, getX(), getY(), getZ(),
                        SoftAndWetAddon.PLUNDER_RELEASE_SOUND.get(), SoundSource.NEUTRAL, 1, 1);
            }
        } finally {
            popping = false;
        }
    }

    private void releaseContents(ServerLevel level, @Nullable BlockHitResult block, @Nullable LivingEntity entity) {
        LivingEntity owner = getOwner();
        if (transfersOnContact() && owner != null) {
            if (block == null) {
                block = touchingBlock();
            }
            if (block == null && entity == null) {
                entity = TargetContacts.partContacts(level, getBoundingBox(), center(),
                        (contact, body) -> body instanceof LivingEntity && (body == contact || contact.isPickable())
                                && mayAffect(owner, body))
                        .stream().findFirst().map(hit -> (LivingEntity) hit.owner()).orElse(null);
            }
        }
        switch (getPlunderKind()) {
            case SOUND -> contents.replaySounds(level, position());
            case MOISTURE -> contents.releaseLiquid(level, position(), block, owner);
            case OXYGEN -> contents.releaseFire(level, block, entity, owner);
            case HEAT -> contents.releaseHeat(level, block, entity, owner);
            case GAS -> contents.releaseGas(level, position(), entity, owner);
            default -> {}
        }
    }

    private Vec3 toward(Vec3 target, double speed) {
        Vec3 difference = target.subtract(position());
        return difference.lengthSqr() <= speed * speed ? difference : difference.normalize().scale(speed);
    }

    private Vec3 center() {
        return position().add(0, getBbHeight() / 2.0, 0);
    }

    private void moveBubble(Vec3 position, Vec3 motion) {
        setPos(position);
        setDeltaMovement(motion);
    }

    @Nullable
    private HitResult contact(Vec3 motion, Predicate<Entity> entities, boolean acquiring) {
        Vec3 start = center();
        Vec3 end = start.add(motion);
        PlunderKind kind = getPlunderKind();
        ClipContext.Block shape = acquiring && (kind == PlunderKind.OXYGEN || kind == PlunderKind.HEAT)
                ? ClipContext.Block.OUTLINE : ClipContext.Block.COLLIDER;
        ClipContext.Fluid fluid = acquiring && (kind == PlunderKind.MOISTURE || kind == PlunderKind.HEAT)
                ? ClipContext.Fluid.SOURCE_ONLY : ClipContext.Fluid.NONE;
        BlockHitResult block = level().clip(new ClipContext(start, end, shape, fluid, this));
        HitResult nearest = block.getType() == HitResult.Type.BLOCK ? block : null;
        double distance = nearest != null ? start.distanceToSqr(nearest.getLocation()) : Double.POSITIVE_INFINITY;
        double halfWidth = getBbWidth() / 2.0;
        AABB sweep = getBoundingBox().expandTowards(motion).inflate(halfWidth);
        // Keep the raw impact for event listeners, including non-pickable drops, clouds and projectiles.
        for (Entity entity : TargetContacts.candidates(level(), this, sweep, contact -> {
            Entity body = TargetContacts.owner(contact);
            return (body == contact && !contact.isMultipartEntity() || contact.isPickable()) && entities.test(body);
        })) {
            AABB box = entity.getBoundingBox().inflate(halfWidth);
            Vec3 hit = box.contains(start) ? start : box.clip(start, end).orElse(null);
            if (hit != null && start.distanceToSqr(hit) < distance) {
                distance = start.distanceToSqr(hit);
                nearest = new EntityHitResult(entity, hit);
            }
        }
        return nearest;
    }

    @Nullable
    private BlockHitResult touchingBlock() {
        Vec3 center = center();
        for (Direction direction : Direction.values()) {
            Vec3 face = Vec3.atLowerCornerOf(direction.getNormal()).scale(getBbWidth() / 2.0 + 1.0E-3);
            BlockHitResult contact = level().clip(new ClipContext(center, center.add(face),
                    ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this));
            if (contact.getType() == HitResult.Type.BLOCK) {
                return contact;
            }
        }
        return null;
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putInt("Kind", getPlunderKind().id());
        tag.putInt("Phase", getPhase().ordinal());
        tag.putBoolean("Spread", isSpread());
        tag.putInt("FlightTicks", flightTicks);
        tag.putInt("RemainingTicks", remainingTicks);
        tag.putLong("CreatedAt", createdAt);
        tag.putBoolean("Detached", detached);
        if (targetId != null) {
            tag.putUUID("Target", targetId);
        }
        Zone zone = getZone();
        if (zone != null) {
            tag.putLong("ZoneCenter", zone.center().asLong());
            tag.putInt("ZoneRadius", zone.radius());
        }
        contents.save(tag, registryAccess());
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        entityData.set(OWNER, tag.hasUUID("Owner") ? Optional.of(tag.getUUID("Owner")) : Optional.empty());
        entityData.set(KIND, PlunderKind.byId(tag.getInt("Kind")).id());
        entityData.set(SPREAD, tag.getBoolean("Spread"));
        setPhase(Phase.byId(tag.getInt("Phase")));
        flightTicks = tag.getInt("FlightTicks");
        remainingTicks = tag.getInt("RemainingTicks");
        createdAt = tag.getLong("CreatedAt");
        detached = tag.getBoolean("Detached");
        targetId = tag.hasUUID("Target") ? tag.getUUID("Target") : null;
        if (tag.contains("ZoneCenter")) {
            entityData.set(ZONE_CENTER, Optional.of(BlockPos.of(tag.getLong("ZoneCenter"))));
            entityData.set(ZONE_RADIUS, tag.getInt("ZoneRadius"));
            entityData.set(ZONE_TICKS, remainingTicks);
        }
        contents.load(tag, registryAccess());
        syncContents();
    }

    public enum Phase {
        FLYING, CARRYING, RETURNING, POPPED;

        private static final Phase[] VALUES = values();

        static Phase byId(int id) {
            return id >= 0 && id < VALUES.length ? VALUES[id] : FLYING;
        }
    }

    public record Zone(BlockPos center, int radius, int remainingTicks) {
        public boolean contains(Vec3 position) {
            return Vec3.atCenterOf(center).distanceToSqr(position) <= radius * radius;
        }

        public boolean containsGround(LivingEntity entity) {
            Vec3 centerPoint = Vec3.atCenterOf(center);
            double x = centerPoint.x - entity.getX();
            double z = centerPoint.z - entity.getZ();
            int y = entity.getBlockPosBelowThatAffectsMyMovement().getY() - center.getY();
            return y >= 0 && y < PLUNDER_FRICTION_HEIGHT && x * x + z * z <= radius * radius;
        }
    }
}
