package rotp.addons.tubularbells;

import java.util.Optional;
import java.util.UUID;

import javax.annotation.Nullable;

import net.minecraft.core.particles.ItemParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.TraceableEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.phys.Vec3;
import rotp.core.api.history.WorldCopies;
import rotp.core.api.stand.StandUserSize;
import rotp.core.powersystem.standpower.StandDamageContext;
import rotp.core.powersystem.standpower.StandPower;

/** A real piece of inflated metal. Only the server steers it and commits its single reversion. */
public final class BalloonEntity extends Entity implements TraceableEntity {
    private static final BalloonForm[] FORMS = BalloonForm.values();
    private static final int LIFETIME = 600;
    private static final int SNAP_TICKS = 5;
    private static final EntityDataAccessor<Optional<UUID>> OWNER =
            SynchedEntityData.defineId(BalloonEntity.class, EntityDataSerializers.OPTIONAL_UUID);
    private static final EntityDataAccessor<Integer> FORM =
            SynchedEntityData.defineId(BalloonEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> REVERT =
            SynchedEntityData.defineId(BalloonEntity.class, EntityDataSerializers.INT);

    private static final EntityDataAccessor<ItemStack> MATERIAL =
            SynchedEntityData.defineId(BalloonEntity.class, EntityDataSerializers.ITEM_STACK);
    private static final int ASCENT = 12;
    private static final int BURROW = 4;
    private float integrity;
    private boolean shared;
    private boolean ruptured;
    private boolean dropMetal;
    @Nullable private Vec3 anchor;
    private int rise;
    @Nullable private Scent scent;
    @Nullable private UUID lodged;
    private int burrow;
    private Vec3 entry = Vec3.ZERO;

    private final BalloonFlight flight = new BalloonFlight();
    @Nullable private LivingEntity cachedOwner;
    private int age;
    private boolean needsTracking;

    public BalloonEntity(EntityType<? extends BalloonEntity> type, Level level) {
        super(type, level);
        setNoGravity(true);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(OWNER, Optional.empty());
        builder.define(FORM, BalloonForm.DOG.ordinal());
        builder.define(REVERT, 0);
        builder.define(MATERIAL, ItemStack.EMPTY);
    }

    public void launch(LivingEntity user, BalloonForm form, Vec3 origin) {
        cachedOwner = user;
        scent = Scent.capture(user);
        integrity = strength(form);
        entityData.set(OWNER, Optional.of(user.getUUID()));
        entityData.set(FORM, form.ordinal());
        moveTo(origin.x, origin.y, origin.z, user.getYHeadRot(), 0);
        StandDamageContext.claim(this, StandPower.get(user));
    }

    private static float strength(BalloonForm form) {
        return switch (form) {
            case DOG -> 4.0F;
            case SWAN -> 5.0F;
            case SPIKE, PLATE -> 8.0F;
            case CUSHION -> 0.0F;
        };
    }

    void shape(ItemStack material, @Nullable Vec3 anchor, boolean shared) {
        entityData.set(MATERIAL, material.copy());
        this.shared = shared;
        this.anchor = anchor;
        rise = anchor == null ? 0 : ASCENT;
    }

    public ItemStack material() {
        return entityData.get(MATERIAL);
    }

    @Nullable
    Scent scent() {
        return scent;
    }

    boolean rising() {
        return rise > 0;
    }

    boolean canLaunch(Metal.Stock payment) {
        Vec3 center = getBoundingBox().getCenter();
        if (!rising()) return BalloonFlight.clearSweep(this, center, Vec3.ZERO, payment);
        Vec3 step = anchor.subtract(position()).scale(1.0 / rise);
        for (int i = 0; i < rise; i++) {
            if (!BalloonFlight.clearSweep(this, center, step, payment)) return false;
            center = center.add(step);
        }
        return true;
    }

    public BalloonForm form() {
        return FORMS[entityData.get(FORM)];
    }

    public int revertTicks() {
        return entityData.get(REVERT);
    }

    public boolean reverting() {
        return revertTicks() > 0;
    }

    public boolean ownedBy(LivingEntity user) {
        return user.getUUID().equals(entityData.get(OWNER).orElse(null));
    }

    @Nullable
    UUID ownerId() {
        return entityData.get(OWNER).orElse(null);
    }

    @Override
    @Nullable
    public LivingEntity getOwner() {
        if (cachedOwner != null && !cachedOwner.isRemoved() && cachedOwner.level() == level() && ownedBy(cachedOwner)) {
            return cachedOwner;
        }
        UUID id = entityData.get(OWNER).orElse(null);
        if (id == null) {
            return null;
        }
        Entity owner = level() instanceof ServerLevel server ? server.getEntity(id) : level().getPlayerByUUID(id);
        cachedOwner = owner instanceof LivingEntity living ? living : null;
        return cachedOwner;
    }

    @Override
    public EntityDimensions getDimensions(Pose pose) {
        return switch (form()) {
            case DOG -> EntityDimensions.scalable(0.70F, 0.64F);
            case SWAN -> EntityDimensions.scalable(0.90F, 0.74F);
            case SPIKE -> EntityDimensions.scalable(0.96F, 0.96F);
            case PLATE -> EntityDimensions.scalable(1.50F, 0.56F);
            case CUSHION -> EntityDimensions.scalable(1.00F, 0.90F);
        };
    }

    @Override
    public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
        super.onSyncedDataUpdated(key);
        if (FORM.equals(key)) {
            refreshDimensions();
        }
    }

    @Override
    public void tick() {
        super.tick();
        if (!(level() instanceof ServerLevel server) || isRemoved()) {
            return;
        }
        if (reverting()) {
            if (ruptured) {
                setDeltaMovement(getDeltaMovement().add(0, -0.08, 0));
                move(MoverType.SELF, getDeltaMovement());
            }
            if (revertTicks() == 1) {
                if (dropMetal) spawnAtLocation(material().copy());
                discard();
            } else {
                entityData.set(REVERT, revertTicks() - 1);
            }
            return;
        }

        LivingEntity user = getOwner();
        if (form() == BalloonForm.CUSHION) {
            if (user == null || !user.isAlive() || !BellActions.guarding(user)) {
                discard();
            } else {
                setPos(cushionOrigin(user));
                setRot(user.getYHeadRot(), 0);
            }
            return;
        }
        if (++age >= LIFETIME || user != null && !user.isAlive()) {
            discard();
            return;
        }
        if (user == null) {
            // A chunk can arrive before its owner. Do not pursue or hurt anyone without the owner's bonds.
            needsTracking = true;
            setDeltaMovement(Vec3.ZERO);
            return;
        }
        if (needsTracking) {
            restoreOwner(user);
        }
        if (rise > 0) {
            // Close a fraction of the remaining distance, including after a save during ascent.
            Vec3 next = position().lerp(anchor, 1.0 / rise);
            if (!BalloonFlight.clearSweep(this, getBoundingBox().getCenter(), next.subtract(position()))) {
                // The way was clear at payment. A new wall stops the metal on this side.
                ruptured = true;
                dropMetal = !material().isEmpty();
                revert(user);
                return;
            }
            setDeltaMovement(next.subtract(position()));
            setPos(next);
            if (--rise == 0) {
                setDeltaMovement(Vec3.ZERO);
                anchor = null;
            }
            return;
        }
        if (lodged != null) {
            burrow(server, user);
        } else if (form().trap()) {
            Entity trigger = MetalReversion.trigger(server, this, user);
            if (trigger != null) {
                setPos(trigger.getX(), Math.min(getY(), trigger.getBoundingBox().maxY - 0.2), trigger.getZ());
                revert(user);
                MetalReversion.impact(this, user, trigger);
            }
        } else {
            hunt(user);
        }
    }

    static Vec3 cushionOrigin(LivingEntity user) {
        // Keep the top edge just below the gaze line, including when the player turns in place.
        return user.getEyePosition().add(Vec3.directionFromRotation(0, user.getYHeadRot()).scale(0.85))
                .add(0, -1.01, 0);
    }

    private void hunt(LivingEntity user) {
        double range = (form() == BalloonForm.DOG ? 32.0 : 36.0) * StandUserSize.stand(user).rangeScale();
        Entity target = Scent.target(user, getBoundingBox().getCenter(), range, scent, true);
        if (target == null) {
            flight.clear();
            setDeltaMovement(Vec3.ZERO);
            return;
        }
        if (!getBoundingBox().intersects(target.getBoundingBox())) {
            Vec3 step = flight.step(this, target);
            setDeltaMovement(step);
            if (step.lengthSqr() > 0) {
                setPos(position().add(step));
                float yaw = step.horizontalDistanceSqr() > 1.0E-8
                        ? (float) Math.toDegrees(Math.atan2(-step.x, step.z)) : getYRot();
                setRot(yaw, (float) -Math.toDegrees(Math.atan2(step.y, step.horizontalDistance())));
            }
        }
        if (getBoundingBox().intersects(target.getBoundingBox())) {
            if (form() == BalloonForm.DOG && target instanceof LivingEntity) {
                lodged = target.getUUID();
                burrow = BURROW;
                entry = getBoundingBox().getCenter().subtract(target.getBoundingBox().getCenter()).normalize();
                setDeltaMovement(Vec3.ZERO);
            } else {
                revert(user);
                MetalReversion.impact(this, user, target);
            }
        }
    }

    private void burrow(ServerLevel server, LivingEntity user) {
        if (!(server.getEntity(lodged) instanceof LivingEntity victim) || !Scent.canHarm(user, victim)) {
            revert(user);
            return;
        }
        Vec3 surface = victim.getBoundingBox().getCenter().add(entry.scale(victim.getBbWidth() * 0.5));
        setPos(surface.add(0, -getBbHeight() * 0.5, 0).add(entry.scale(-0.04 * (BURROW - burrow))));
        server.sendParticles(ParticleTypes.CRIT, surface.x, surface.y, surface.z, 2, 0.08, 0.08, 0.08, 0.02);
        if (--burrow == 0) {
            revert(user);
            MetalReversion.impact(this, user, victim);
        }
    }

    public void snap(LivingEntity user) {
        if (level() instanceof ServerLevel server && user.level() == server && ownedBy(user) && user.isAlive()
                && !isRemoved() && !reverting() && form() != BalloonForm.CUSHION) {
            revert(user);
            MetalReversion.shards(server, this, user);
        }
    }

    private void revert(@Nullable LivingEntity user) {
        entityData.set(REVERT, SNAP_TICKS);
        setDeltaMovement(Vec3.ZERO);
        BellState.forget(this);
        playSound(SoundEvents.IRON_TRAPDOOR_CLOSE, 0.8F, 1.4F);
        Vec3 origin = getBoundingBox().getCenter();
        ItemStack fragments = material().isEmpty() ? new ItemStack(Items.IRON_NUGGET) : material();
        ((ServerLevel) level()).sendParticles(new ItemParticleOption(ParticleTypes.ITEM, fragments),
                origin.x, origin.y, origin.z, 12, 0.12, 0.12, 0.12, 0.14);
    }

    @Override
    public boolean isPickable() {
        return !isRemoved() && !reverting() && form() != BalloonForm.CUSHION;
    }

    @Override
    public ItemStack getPickResult() {
        if (!(level() instanceof ServerLevel)) return super.getPickResult();
        boolean held = isPickable() && (!shared || BellState.holdsStock(this));
        return held || dropMetal && !isRemoved() ? material().copy() : ItemStack.EMPTY;
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        if (!(level() instanceof ServerLevel) || !isPickable() || amount <= 0 || isInvulnerableTo(source)) {
            return false;
        }
        LivingEntity user = getOwner();
        if (user != null && source.getEntity() instanceof LivingEntity attacker && !Scent.canHarm(user, attacker)) {
            return false;
        }
        integrity -= amount;
        if (integrity > 0) {
            playSound(SoundEvents.SLIME_SQUISH_SMALL, 0.5F, 1.6F);
            return true;
        }
        // A puncture makes the metal fall harmlessly. Never turn gear wear into a whole tool.
        ruptured = true;
        dropMetal = !material().isEmpty() && (!shared || BellState.claimStock(user, this));
        revert(user);
        return true;
    }

    @Override
    public boolean canUsePortal(boolean allowPassengers) {
        return false;
    }

    @Override
    public void onAddedToLevel() {
        super.onAddedToLevel();
        if (needsTracking && !reverting() && level() instanceof ServerLevel) {
            LivingEntity user = getOwner();
            if (user != null) {
                restoreOwner(user);
            }
        }
    }

    private void restoreOwner(LivingEntity user) {
        StandDamageContext.claim(this, StandPower.get(user));
        BellState.track(user, this);
        needsTracking = false;
    }

    @Override
    public void remove(RemovalReason reason) {
        if (reason.shouldDestroy() && !isRemoved() && !reverting() && level() instanceof ServerLevel) {
            BellState.forget(this);
        }
        super.remove(reason);
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        entityData.get(OWNER).ifPresent(owner -> tag.putUUID("Owner", owner));
        tag.putString("Form", form().name());
        tag.putInt("Age", age);
        tag.putInt("RevertTicks", revertTicks());
        tag.putFloat("Integrity", integrity);
        tag.putBoolean("Ruptured", ruptured);
        tag.putBoolean("DropMetal", dropMetal);
        tag.putBoolean("Shared", shared);
        if (!material().isEmpty()) tag.put("Material", material().save(registryAccess()));
        Scent.save(tag, scent);
        if (anchor != null) {
            tag.putInt("Rise", rise);
            putVector(tag, "Anchor", anchor);
        }
        if (lodged != null) {
            tag.putUUID("Lodged", lodged);
            tag.putInt("Burrow", burrow);
            putVector(tag, "Entry", entry);
        }
    }

    /** A balloon that will not drop its metal only looks like it. */
    static void nameShownMetal() {
        WorldCopies.nameShownItem("Material", balloon -> balloon.contains("DropMetal") && !balloon.getBoolean("DropMetal"));
    }

    private static void putVector(CompoundTag tag, String name, Vec3 point) {
        tag.putDouble(name + "X", point.x);
        tag.putDouble(name + "Y", point.y);
        tag.putDouble(name + "Z", point.z);
    }

    private static Vec3 vector(CompoundTag tag, String name) {
        return new Vec3(tag.getDouble(name + "X"), tag.getDouble(name + "Y"), tag.getDouble(name + "Z"));
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        cachedOwner = null;
        flight.clear();
        entityData.set(OWNER, tag.hasUUID("Owner") ? Optional.of(tag.getUUID("Owner")) : Optional.empty());
        age = Math.clamp(tag.getInt("Age"), 0, LIFETIME);
        entityData.set(REVERT, Math.clamp(tag.getInt("RevertTicks"), 0, SNAP_TICKS));
        entityData.set(MATERIAL, ItemStack.parseOptional(registryAccess(), tag.getCompound("Material")));
        ruptured = tag.getBoolean("Ruptured");
        dropMetal = tag.getBoolean("DropMetal");
        shared = tag.getBoolean("Shared");
        scent = Scent.load(tag);
        rise = tag.getInt("Rise");
        anchor = rise > 0 ? vector(tag, "Anchor") : null;
        lodged = tag.hasUUID("Lodged") ? tag.getUUID("Lodged") : null;
        burrow = tag.getInt("Burrow");
        entry = vector(tag, "Entry");
        String name = tag.getString("Form");
        for (BalloonForm form : FORMS) {
            if (form.name().equals(name)) {
                entityData.set(FORM, form.ordinal());
                integrity = tag.contains("Integrity") ? tag.getFloat("Integrity") : strength(form);
                needsTracking = form != BalloonForm.CUSHION && !reverting();
                return;
            }
        }
        // An unknown saved form must not become a fresh attacking dog.
        age = LIFETIME;
    }
}
