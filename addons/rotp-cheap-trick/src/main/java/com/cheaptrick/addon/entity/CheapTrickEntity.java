package com.cheaptrick.addon.entity;

import com.cheaptrick.addon.CheapTrickAddon;
import com.cheaptrick.addon.logic.CheapTrickBodies;
import com.cheaptrick.addon.logic.CheapTrickManager;
import com.cheaptrick.addon.logic.CheapTrickRescue;
import com.cheaptrick.addon.logic.ServerEvents;
import com.cheaptrick.addon.util.CheapTrickDamage;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;
import javax.annotation.Nullable;
import net.minecraft.Util;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityEvent;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.Vec3;
import rotp.core.api.entity.HeldInPlace;
import rotp.core.api.simulation.EntitySimulations;

/**
 * Cheap Trick's body, on somebody's back or loose. It is the shadow of the record in {@code CheapTrickData}: never saved,
 * put where the record says once a tick by {@link CheapTrickBodies}, and gone as soon as the record knows nothing of it.
 */
public final class CheapTrickEntity extends LivingEntity implements HeldInPlace {
    public static final float MAX_HEALTH = 20;
    private static final int NOBODY = -1;
    private static final EntityDataAccessor<Integer> HOST =
            SynchedEntityData.defineId(CheapTrickEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Float> SIZE =
            SynchedEntityData.defineId(CheapTrickEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Integer> LEAN =
            SynchedEntityData.defineId(CheapTrickEntity.class, EntityDataSerializers.INT);
    private static final int LEAN_TICKS = 5;
    /**
     * From the eyes of a host of a player's size to its hit box. Its model reaches up to 0.3 beyond that, and the 0.4 left
     * are where the core has nothing left of one's own Stand at one's camera (StandViewFade).
     */
    private static final double CLEAR_OF_EYES_BLOCKS = 0.7;
    private static volatile Predicate<CheapTrickEntity> pickableHere = body -> true;
    /** How the loose body is to hold itself. {@code AS_IT_IS}: something holds it, in whatever moment of its flight. */
    public enum Lean { UPRIGHT, FORWARD, AS_IT_IS }

    /** Server, until the end of the tick: the blows on it, and what its host was hurt by meanwhile. */
    public final List<CheapTrickBodies.Wound> wounds = new ArrayList<>();
    public final List<DamageSource> hostHurtBy = new ArrayList<>();
    /** Server: for how long its host's own Stand has pulled at it without letting go. */
    public int pulledTicks;
    private float lean;
    private float leanBefore;
    /** The id of whose back it is on or came off last, until it is clear of their eyes. */
    private int comingOff = NOBODY;

    public CheapTrickEntity(EntityType<? extends CheapTrickEntity> type, Level level) {
        super(type, level);
        blocksBuilding = false;
        noPhysics = true;
        setNoGravity(true);
    }

    public static AttributeSupplier.Builder createAttributes() {
        return LivingEntity.createLivingAttributes().add(Attributes.MAX_HEALTH, MAX_HEALTH);
    }

    /** Client only: whether the crosshair of this client's player may meet the body. */
    public static void pickableWhen(Predicate<CheapTrickEntity> rule) {
        pickableHere = rule;
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(HOST, NOBODY);
        builder.define(SIZE, 1.0F);
        builder.define(LEAN, Lean.UPRIGHT.ordinal());
    }

    @Override
    public void onSyncedDataUpdated(EntityDataAccessor<?> changed) {
        super.onSyncedDataUpdated(changed);
        if (SIZE.equals(changed)) {
            refreshDimensions();
        }
    }

    /** Whose back it is on, both sides; null when it is loose, or when a client does not have the host. */
    @Nullable
    public LivingEntity host() {
        int id = entityData.get(HOST);
        return id != NOBODY && level().getEntity(id) instanceof LivingEntity host ? host : null;
    }

    public boolean isLoose() {
        return entityData.get(HOST) == NOBODY;
    }

    /** On a back it stays there, whoever holds it. */
    @Override
    @Nullable
    public Vec3 holderPlace() {
        return isLoose() ? null : BackSeat.HOLDER;
    }

    /** Server: on this back, as hurt as its host is. */
    public void rideOn(LivingEntity host) {
        entityData.set(HOST, host.getId());
        entityData.set(SIZE, BackSeat.scale(host));
        hold(Lean.UPRIGHT);
        follow(host);
        setHealth(MAX_HEALTH * host.getHealth() / host.getMaxHealth());
    }

    /** Server: off every back, at this place, with a health of its own. */
    public void hangAt(Vec3 place, float health) {
        entityData.set(HOST, NOBODY);
        entityData.set(SIZE, 1.0F);
        setPos(place);
        setHealth(health);
    }

    /** Server. */
    public void hold(Lean lean) {
        entityData.set(LEAN, lean.ordinal());
    }

    /** How far it leans into its flight: 0 upright, 1 all the way. It takes some ticks from one to the other. */
    public float lean(float partialTick) {
        return Mth.lerp(partialTick, leanBefore, lean);
    }

    /** Whether it is on this one's back, or has just come off it and is still at their eyes. Both sides. */
    public boolean isAtTheEyesOf(LivingEntity viewer, float partialTick) {
        return comingOff == viewer.getId()
                && (!isLoose() || blocksFromTheEyesOf(viewer, partialTick) < CLEAR_OF_EYES_BLOCKS * BackSeat.scale(viewer));
    }

    /** From these eyes to its hit box, in blocks. */
    public double blocksFromTheEyesOf(LivingEntity viewer, float partialTick) {
        return Math.sqrt(getDimensions(getPose()).makeBoundingBox(getPosition(partialTick))
                .distanceToSqr(viewer.getEyePosition(partialTick)));
    }

    private void follow(LivingEntity host) {
        setPos(BackSeat.on(host));
        face(host.yBodyRot);
    }

    public void face(float yaw) {
        setYRot(yaw);
        setYBodyRot(yaw);
        setYHeadRot(yaw);
    }

    @Override
    public void tick() {
        // A copy of it lives in the room of a prediction, where the record does not go along.
        boolean acts = level() instanceof ServerLevel && !EntitySimulations.isSimulated(this);
        if (acts && !CheapTrickBodies.isKnown(this)) {
            discard();
            return;
        }
        super.tick();
        leanBefore = lean;
        int wanted = entityData.get(LEAN);
        if (wanted != Lean.AS_IT_IS.ordinal()) {
            lean = Mth.approach(lean, wanted == Lean.FORWARD.ordinal() ? 1 : 0, 1F / LEAN_TICKS);
        }
        LivingEntity host = host();
        if (host != null) {
            comingOff = host.getId();
            if (level().isClientSide()) {
                follow(host);
            }
        }
        else if (!(level().getEntity(comingOff) instanceof LivingEntity last && isAtTheEyesOf(last, 0))) {
            // Clear of them where the last tick ended: from now on they see it, however near it comes again.
            comingOff = NOBODY;
        }
        if (acts && isAlive()) {
            ServerEvents.act((ServerLevel) level(), this);
        }
    }

    // In stopped time the body does not tick, but its host may walk.
    @Override
    public void lerpTo(double x, double y, double z, float yRot, float xRot, int steps) {
        if (isLoose()) {
            super.lerpTo(x, y, z, yRot, xRot, steps);
        }
        else {
            setPos(x, y, z);
            setYRot(yRot);
        }
    }

    /** Only a blow with somebody or something behind it does anything to it, and on a back only one that could harm its host. */
    @Override
    public boolean isInvulnerableTo(DamageSource source) {
        if (source.is(DamageTypes.GENERIC_KILL)) {
            return isRemoved();
        }
        LivingEntity host = host();
        return source.getDirectEntity() == null && source.getEntity() == null
                || host != null && (CheapTrickBodies.isHostsOwn(source, host) || CheapTrickDamage.isProof(host, source))
                || super.isInvulnerableTo(source);
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        if (source.is(DamageTypes.GENERIC_KILL) && !level().isClientSide() && !isRemoved()) {
            die(source);
            return true;
        }
        LivingEntity host = level().isClientSide() ? null : host();
        if (host != null && CheapTrickRescue.isRestoredBy(source) && !CheapTrickBodies.isHostsOwn(source, host)
                && !host.isInvulnerableTo(CheapTrickDamage.shared(host, source))) {
            return CheapTrickRescue.sendHome(host);
        }
        return super.hurt(source, amount);
    }

    @Override
    protected void actuallyHurt(DamageSource source, float amount) {
        float before = getHealth();
        super.actuallyHurt(source, amount);
        if (isLoose()) {
            CheapTrickBodies.looseHurt(this);
        }
        else {
            // The wound is its host's, whose percentage it shows.
            float taken = damageContainers.peek().getNewDamage();
            setHealth(before);
            if (taken > 0) {
                CheapTrickBodies.wounded(this, source, taken / MAX_HEALTH);
            }
        }
    }

    @Override
    public void die(DamageSource source) {
        super.die(source);
        if (dead && level() instanceof ServerLevel level && !isRemoved()) {
            CheapTrickManager.assign(level.getServer(), null);
            level.broadcastEntityEvent(this, EntityEvent.POOF);
            remove(RemovalReason.KILLED);
        }
    }

    @Override
    public void igniteForTicks(int ticks) {}

    @Override
    public void setRemainingFireTicks(int ticks) {}

    @Override
    public void lavaHurt() {}

    @Override
    protected Component getTypeName() {
        return Component.translatable(Util.makeDescriptionId("stand", CheapTrickAddon.CHEAP_TRICK.getId()));
    }

    @Override
    protected EntityDimensions getDefaultDimensions(Pose pose) {
        return EntityDimensions.scalable(BackSeat.WIDTH, BackSeat.HEIGHT).scale(entityData.get(SIZE));
    }

    @Override
    public boolean isPickable() {
        return super.isPickable() && (!level().isClientSide() || pickableHere.test(this));
    }

    // It stands in nobody's way, and neither fluid, block nor potion does anything to it.

    @Override
    public void travel(Vec3 input) {}

    @Override
    protected void pushEntities() {}

    @Override
    public void push(Entity entity) {}

    @Override
    public void knockback(double strength, double x, double z) {}

    @Override
    public boolean isPushable() {
        return false;
    }

    @Override
    public boolean isPushedByFluid() {
        return false;
    }

    @Override
    public PushReaction getPistonPushReaction() {
        return PushReaction.IGNORE;
    }

    @Override
    public boolean isIgnoringBlockTriggers() {
        return true;
    }

    @Override
    public boolean dampensVibrations() {
        return true;
    }

    @Override
    public boolean canUsePortal(boolean allowPassengers) {
        return false;
    }

    @Override
    protected boolean canRide(Entity vehicle) {
        return false;
    }

    @Override
    public boolean isInWall() {
        return false;
    }

    @Override
    public boolean canFreeze() {
        return false;
    }

    @Override
    protected void checkFallDamage(double y, boolean onGround, BlockState state, BlockPos pos) {}

    @Override
    protected void onBelowWorld() {}

    @Override
    public boolean canBeAffected(MobEffectInstance effect) {
        return false;
    }

    @Override
    public boolean canBeSeenAsEnemy() {
        return false;
    }

    @Override
    protected void createWitherRose(@Nullable LivingEntity killer) {}

    @Override
    protected boolean shouldDropLoot() {
        return false;
    }

    @Override
    public boolean shouldDropExperience() {
        return false;
    }

    @Override
    public Iterable<ItemStack> getArmorSlots() {
        return List.of();
    }

    @Override
    public ItemStack getItemBySlot(EquipmentSlot slot) {
        return ItemStack.EMPTY;
    }

    @Override
    public void setItemSlot(EquipmentSlot slot, ItemStack stack) {}

    @Override
    public HumanoidArm getMainArm() {
        return HumanoidArm.RIGHT;
    }
}
