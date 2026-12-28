package rotp.addons.spin.cholla;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import javax.annotation.Nullable;

import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;
import rotp.addons.spin.config.ChollaConfig;
import rotp.addons.spin.config.ChollaNeedleConfig;
import rotp.addons.spin.config.ChollaThrowConfig;
import rotp.addons.spin.power.SpinData;
import rotp.core.powersystem.standpower.StandUtil;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.util.functions.DamageUtil;

public final class ChollaNeedleEntity extends AbstractArrow {
    private static final EntityDataAccessor<Float> GRAVITY =
            SynchedEntityData.defineId(ChollaNeedleEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Boolean> GOLDEN =
            SynchedEntityData.defineId(ChollaNeedleEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Integer> TRAIL =
            SynchedEntityData.defineId(ChollaNeedleEntity.class, EntityDataSerializers.INT);
    private static final DustParticleOptions GOLD_DUST = new DustParticleOptions(new Vector3f(0.76F, 0.56F, 0.25F), 0.65F);
    private static final String THROWS = "rotp_spin:cholla_throws";
    private static final String SPENT = "rotp_spin:cholla_mastery";

    private int remainingTicks;
    private int handPierce;
    @Nullable private Set<UUID> pierced;
    private float armorPierce;
    @Nullable private UUID throwId;

    public ChollaNeedleEntity(EntityType<? extends ChollaNeedleEntity> type, Level level) {
        super(type, level);
    }

    static ChollaNeedleEntity fromHand(ServerLevel level, Player owner, int lesson) {
        var shot = new ChollaNeedleEntity(ChollaContent.NEEDLE.get(), level);
        shot.setOwner(owner);
        shot.setPos(owner.getEyePosition());
        double golden = lesson > 0 ? SpinData.goldenMultiplier(level, owner, false) : 1.0;
        if (golden > 1) {
            shot.addTag(ChollaSpin.GOLDEN);
            shot.entityData.set(GOLDEN, true);
            if (ChollaNeedleConfig.TRAIL_ENABLED.get()) shot.entityData.set(TRAIL, ChollaNeedleConfig.TRAIL_PARTICLES.get());
        }
        shot.setBaseDamage((ChollaThrowConfig.DAMAGE.get() + lesson * ChollaThrowConfig.DAMAGE_GAIN.get()) * golden);
        shot.remainingTicks = ChollaThrowConfig.LIFETIME.get() + lesson * ChollaThrowConfig.LIFE_GAIN.get();
        shot.handPierce = ChollaThrowConfig.piercing(lesson);
        double gravity = ChollaThrowConfig.GRAVITY.get() - lesson * ChollaThrowConfig.GRAVITY_DROP.get();
        shot.entityData.set(GRAVITY, (float) Math.max(0.0, gravity));
        double speed = ChollaThrowConfig.SPEED.get() + lesson * ChollaThrowConfig.SPEED_GAIN.get();
        shot.shootFromRotation(owner, owner.getXRot(), owner.getYRot(), 0, (float) speed, 0);
        return shot;
    }

    public static ChollaNeedleEntity fire(ServerLevel level, Vec3 origin, Vec3 direction, @Nullable LivingEntity owner,
            @Nullable UUID throwId, int lesson, boolean golden, boolean superSpin) {
        var needle = new ChollaNeedleEntity(ChollaContent.NEEDLE.get(), level);
        if (!ChollaNeedleConfig.ENABLED.get()) {
            needle.discard();
            return needle;
        }
        needle.setPos(origin);
        needle.setOwner(owner);
        int guidedLesson = owner == null ? 0 : lesson;
        boolean surge = owner != null && superSpin && ChollaNeedleConfig.SUPER_ENABLED.get();
        boolean calibrated = owner != null && golden && ChollaNeedleConfig.GOLDEN_ENABLED.get();
        double damage = ChollaNeedleConfig.NEEDLE_DAMAGE.get();
        if (ChollaNeedleConfig.hasBonus(guidedLesson)) damage += ChollaNeedleConfig.BONUS_DAMAGE.get();
        if (surge) {
            damage *= ChollaNeedleConfig.SUPER_DAMAGE.get();
            needle.armorPierce = ChollaNeedleConfig.SUPER_PIERCE.get().floatValue();
        } else if (calibrated) {
            damage *= ChollaNeedleConfig.GOLDEN_DAMAGE.get();
            needle.armorPierce = ChollaNeedleConfig.GOLDEN_PIERCE.get().floatValue();
        }
        needle.setBaseDamage(damage);
        needle.remainingTicks = ChollaNeedleConfig.NEEDLE_LIFESPAN.get();
        needle.entityData.set(GRAVITY, ChollaNeedleConfig.NEEDLE_GRAVITY.get().floatValue());
        needle.entityData.set(GOLDEN, calibrated || surge);
        if (needle.isGolden() && ChollaNeedleConfig.TRAIL_ENABLED.get()) {
            needle.entityData.set(TRAIL, ChollaNeedleConfig.TRAIL_PARTICLES.get());
        }
        needle.shoot(direction.x, direction.y, direction.z, (float) ChollaNeedleConfig.speed(guidedLesson), 0);
        if (!level.addFreshEntity(needle)) {
            needle.discard();
        } else if (needle.isGolden() && owner != null && throwId != null && ChollaNeedleConfig.MASTERY_ENABLED.get()
                && SpinData.of(owner).isPresent()) {
            needle.rememberThrow(level, owner, throwId);
        }
        return needle;
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(GRAVITY, 0F).define(GOLDEN, false).define(TRAIL, 0);
    }

    public boolean isGolden() {
        return entityData.get(GOLDEN);
    }

    public int trailParticles() {
        return entityData.get(TRAIL);
    }

    @Override
    protected double getDefaultGravity() {
        return entityData.get(GRAVITY);
    }

    @Override
    public void tick() {
        Vec3 start = position();
        super.tick();
        if (isRemoved()) return;
        if (level().isClientSide()) {
            int count = trailParticles();
            for (int i = 0; i < count; i++) {
                Vec3 point = start.lerp(position(), i / (double) count);
                level().addParticle(GOLD_DUST, point.x, point.y, point.z, 0, 0, 0);
            }
        } else if (inGround || --remainingTicks <= 0) {
            discard();
        }
    }

    @Override
    public void setOwner(@Nullable Entity owner) {
        super.setOwner(owner);
        // AbstractArrow makes a player-owned projectile collectible, including on deflection.
        pickup = Pickup.DISALLOWED;
    }

    @Override
    protected ItemStack getDefaultPickupItem() {
        // AbstractArrow saves a nonempty stack even for projectiles that cannot be picked up.
        return new ItemStack(ChollaContent.NEEDLE_ITEM.get());
    }

    @Override
    public ItemStack getPickupItem() {
        return ItemStack.EMPTY;
    }

    @Override
    public ItemStack getPickupItemStackOrigin() {
        return ItemStack.EMPTY;
    }

    public static boolean friendly(LivingEntity owner, Entity candidate) {
        LivingEntity user = StandUtil.getStandUser(owner);
        Entity target = candidate instanceof LivingEntity living ? StandUtil.getStandUser(living) : candidate;
        return user.getUUID().equals(target.getUUID()) || user.isPassengerOfSameVehicle(target)
                || user.isAlliedTo(target) || target.isAlliedTo(user)
                || target instanceof OwnableEntity pet && user.getUUID().equals(pet.getOwnerUUID())
                || target instanceof Projectile projectile && projectile.ownedBy(user)
                || user instanceof Player player && target instanceof Player other && !player.canHarmPlayer(other);
    }

    @Override
    public byte getPierceLevel() {
        // Vanilla repeats collision detection within this tick for a piercing arrow.
        // Only the server consumes hits. An ordinary plant volley always stops at its first hit.
        return isNoPhysics() ? 0 : (byte) handPierce;
    }

    @Override
    protected boolean canHitEntity(Entity target) {
        if (pierced != null && pierced.contains(target.getUUID())) return false;
        if (!super.canHitEntity(target)) return false;
        // A guided volley never becomes a wild hazard while its owner is away.
        return ownerUUID == null || getOwner() instanceof LivingEntity owner
                && owner.level() == level() && !friendly(owner, target);
    }

    @Override
    protected void onHitBlock(BlockHitResult hit) {
        super.onHitBlock(hit);
        discard();
    }

    @Override
    protected void onHitEntity(EntityHitResult hit) {
        if (!(level() instanceof ServerLevel level)) return;
        Entity target = hit.getEntity();
        if (!canHitEntity(target)) return;
        Entity owner = getOwner();
        // All hits use the normal projectile damage path, including hand throws.
        var source = damageSources().arrow(this, owner == null ? this : owner);
        float amount = DamageUtil.addArmorPiercing((float) getBaseDamage(), armorPierce,
                target instanceof LivingEntity living ? living : null, source);
        if (amount > 0 && target.hurt(source, amount) && owner instanceof LivingEntity user) {
            user.setLastHurtMob(target);
            if (target instanceof LivingEntity && !(target instanceof ArmorStand) && !(target instanceof StandEntity)) {
                reward(level, user);
            }
            if (handPierce > 0) {
                if (pierced == null) pierced = new HashSet<>();
                pierced.add(target.getUUID());
                if (pierced.size() <= handPierce) return;
            }
        }
        discard();
    }

    // A single ball can arm many plants, then return before the last needle arrives.
    // Keep the shared count on its owner during flight and on the source across later pulses.
    private void rememberThrow(ServerLevel level, LivingEntity owner, UUID id) {
        throwId = id;
        long now = level.getGameTime();
        CompoundTag ledger = owner.getPersistentData().getCompound(THROWS);
        String key = id.toString();
        if (!ledger.contains(key)) {
            ledger.getAllKeys().removeIf(old -> ledger.getCompound(old).getLong("Until") < now);
            CompoundTag entry = new CompoundTag();
            Entity source = level.getEntity(id);
            if (source != null) entry.putInt("Points", source.getPersistentData().getInt(SPENT));
            ledger.put(key, entry);
            owner.getPersistentData().put(THROWS, ledger);
        }
        ledger.getCompound(key).putLong("Until", now + remainingTicks + ChollaConfig.TELL.get() + ChollaConfig.PULSE.get());
    }

    private void reward(ServerLevel level, LivingEntity owner) {
        if (throwId == null || !ChollaNeedleConfig.MASTERY_ENABLED.get()) return;
        CompoundTag ledger = owner.getPersistentData().getCompound(THROWS);
        String key = throwId.toString();
        if (!ledger.contains(key)) return;
        CompoundTag entry = ledger.getCompound(key);
        int spent = entry.getInt("Points");
        int gain = Math.min(ChollaNeedleConfig.MASTERY_PER_HIT.get(), ChollaNeedleConfig.MASTERY_PER_THROW.get() - spent);
        if (gain <= 0) return;
        SpinData.of(owner).ifPresent(data -> {
            entry.putInt("Points", spent + gain);
            Entity source = level.getEntity(throwId);
            if (source != null) source.getPersistentData().putInt(SPENT, spent + gain);
            data.awardMastery(owner, gain);
        });
    }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putInt("RemainingTicks", remainingTicks);
        if (handPierce > 0) tag.putInt("HandPierce", handPierce);
        if (pierced != null) {
            ListTag hits = new ListTag();
            for (UUID id : pierced) hits.add(NbtUtils.createUUID(id));
            tag.put("PiercedTargets", hits);
        }
        tag.putFloat("NeedleGravity", entityData.get(GRAVITY));
        tag.putFloat("ArmorPierce", armorPierce);
        tag.putBoolean("Golden", isGolden());
        tag.putInt("TrailParticles", trailParticles());
        if (throwId != null) tag.putUUID("Throw", throwId);
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        pickup = Pickup.DISALLOWED;
        remainingTicks = tag.getInt("RemainingTicks");
        handPierce = tag.getInt("HandPierce");
        if (handPierce > 0) {
            pierced = new HashSet<>();
            for (Tag id : tag.getList("PiercedTargets", Tag.TAG_INT_ARRAY)) pierced.add(NbtUtils.loadUUID(id));
        }
        entityData.set(GRAVITY, tag.getFloat("NeedleGravity"));
        armorPierce = Mth.clamp(tag.getFloat("ArmorPierce"), 0, 1);
        entityData.set(GOLDEN, tag.getBoolean("Golden"));
        entityData.set(TRAIL, Mth.clamp(tag.getInt("TrailParticles"), 0, ChollaNeedleConfig.MAX_TRAIL_PARTICLES));
        throwId = tag.hasUUID("Throw") ? tag.getUUID("Throw") : null;
    }
}
