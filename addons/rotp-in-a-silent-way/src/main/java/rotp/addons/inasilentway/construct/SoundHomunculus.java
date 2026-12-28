package rotp.addons.inasilentway.construct;

import java.util.Comparator;

import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import rotp.addons.inasilentway.InASilentWayAddon;
import rotp.addons.inasilentway.SoundKind;
import rotp.core.api.creature.MobStandAI;
import rotp.core.api.stand.StandUserSize;
import rotp.core.customobjects.entity_projectile.ModdedProjectileEntity;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.util.functions.DamageUtil;

/** Ch. 41-43. Only contact with the chosen foe discharges the captured sound. */
public final class SoundHomunculus extends ModdedProjectileEntity {
    static final double RANGE = 20.0D;
    private static final double SPEED = 0.35D;
    private static final int LIFETIME = 160;
    private static final HitResult[] NO_HIT = new HitResult[0];
    private static final EntityDataAccessor<Integer> SOUND =
            SynchedEntityData.defineId(SoundHomunculus.class, EntityDataSerializers.INT);
    private static final SoundKind[] KINDS = SoundKind.values();

    private SoundMedium amplitude = SoundMedium.AIR;
    @Nullable private LivingEntity target;
    private int nextSearchTick;
    private boolean directedByMob;
    @Nullable private BlockPos lastBounce;
    @Nullable private Rebound rebound;

    private record Rebound(Vec3 point, Vec3 step) {}

    public SoundHomunculus(EntityType<? extends SoundHomunculus> type, Level level) {
        super(type, level);
        setNoGravity(true);
        noPhysics = true;
    }

    SoundHomunculus(LivingEntity user, BlockHitResult hit, SoundKind kind) {
        this(ConstructAbilities.CHASER.get(), user.level());
        setOwner(user);
        entityData.set(SOUND, kind.ordinal());
        amplitude = SoundMedium.at(level(), hit.getBlockPos());
        double offset = amplitude == SoundMedium.WATER ? -0.05D : 0.05D;
        Vec3 center = hit.getLocation().add(Vec3.atLowerCornerOf(hit.getDirection().getNormal()).scale(offset));
        setPos(center.subtract(0.0D, getBbHeight() / 2, 0.0D));
    }

    void pursue(LivingEntity foe) {
        directedByMob = true;
        target = foe;
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(SOUND, SoundKind.WHOOSH.ordinal());
    }

    public SoundKind sound() {
        return KINDS[entityData.get(SOUND)];
    }

    @Override
    public void tick() {
        if (!level().isClientSide()) {
            LivingEntity user = getOwner();
            if (user == null || !user.isAlive() || user.level() != level() || !InASilentWayAddon.isUser(user)) {
                discard();
                return;
            }
            if (!eligible(user, target)) {
                target = choose(user);
            }
            steer();
        }
        super.tick();
        if (!level().isClientSide() && tickCount >= LIFETIME) {
            discard();
        }
    }

    static double range(LivingEntity user) {
        return RANGE * StandUserSize.stand(user).rangeScale();
    }

    @Nullable
    private LivingEntity choose(LivingEntity user) {
        if (user instanceof Mob mob) {
            LivingEntity commanded = MobStandAI.target(mob);
            if (eligible(user, commanded)) return commanded;
        }
        if (eligible(user, user.getLastHurtMob())) {
            return user.getLastHurtMob();
        }
        if (eligible(user, user.getLastHurtByMob())) {
            return user.getLastHurtByMob();
        }
        if (tickCount < nextSearchTick) return null;
        Mob nearest = level().getEntitiesOfClass(Mob.class, getBoundingBox().inflate(range(user)),
                mob -> (mob instanceof Enemy || mob.getTarget() == user) && eligible(user, mob))
                .stream().min(Comparator.comparingDouble((Mob mob) -> distanceToSqr(mob))
                        .thenComparingInt(Entity::getId)).orElse(null);
        if (nearest == null) nextSearchTick = tickCount + 5;
        return nearest;
    }

    private boolean eligible(LivingEntity user, @Nullable LivingEntity victim) {
        return victim != null && victim != user && victim.level() == level() && victim.isAlive()
                && !(victim instanceof StandEntity) && !victim.isSpectator() && !victim.isInvulnerable()
                && distanceToSqr(victim) <= range(user) * range(user) && !victim.isPassengerOfSameVehicle(user)
                && (!(victim instanceof Player player) || !player.isCreative()
                        && (!(user instanceof Player caster) || caster.canHarmPlayer(player)))
                && !SoundKind.friendly(user, victim) && DamageUtil.isNotFriendlyFire(user, victim) && !user.isAlliedTo(victim)
                && (!directedByMob || !(user instanceof Mob mob) || MobStandAI.mayStandStrike(mob, victim));
    }

    private void steer() {
        rebound = null;
        Vec3 center = getBoundingBox().getCenter();
        SoundMedium medium = sample(center);
        if (target == null) {
            setDeltaMovement(Vec3.ZERO);
            return;
        }
        Vec3 direction = target.getBoundingBox().getCenter().subtract(center).normalize();
        double speed = medium == SoundMedium.WATER ? SPEED * 1.30D : SPEED;
        Vec3 motion = direction.scale(speed);
        if (!level().hasChunkAt(BlockPos.containing(center.add(motion)))) {
            setDeltaMovement(Vec3.ZERO);
            return;
        }
        // The first contact rebounds. On return the sound passes through that barrier.
        BlockHitResult wall = level().clip(new ClipContext(center, center.add(motion),
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this));
        if (wall.getType() == HitResult.Type.BLOCK && !wall.isInside()
                && !wall.getBlockPos().equals(lastBounce)
                && SoundMedium.at(level(), wall.getBlockPos()) == SoundMedium.AIR) {
            lastBounce = wall.getBlockPos();
            Vec3 normal = Vec3.atLowerCornerOf(wall.getDirection().getNormal());
            Vec3 unspent = center.add(motion).subtract(wall.getLocation());
            rebound = new Rebound(wall.getLocation(), motion.subtract(normal.scale(2.0D * unspent.dot(normal))));
            motion = motion.subtract(normal.scale(2.0D * motion.dot(normal)));
        }
        setDeltaMovement(motion);
        rotateTowardsMovement(1.0F);
        if (sound() == SoundKind.MACE) {
            fallDistance = motion.y < 0 ? fallDistance - (float) motion.y : 0;
        }
    }

    @Override
    protected void moveProjectile() {
        if (rebound == null) {
            super.moveProjectile();
            return;
        }
        // The core takes one displacement, but the next tick needs the outgoing velocity.
        Vec3 outgoing = getDeltaMovement();
        setDeltaMovement(rebound.step());
        super.moveProjectile();
        setDeltaMovement(outgoing);
    }

    private SoundMedium sample(Vec3 center) {
        SoundMedium medium = SoundMedium.at(level(), BlockPos.containing(center));
        if (medium != SoundMedium.AIR) {
            amplitude = medium;
        }
        return medium;
    }

    @Override
    protected HitResult[] rayTrace() {
        if (target == null || !target.isAlive()) {
            return NO_HIT;
        }
        Vec3 center = getBoundingBox().getCenter();
        AABB contact = target.getBoundingBox().inflate(getBbWidth() * 0.5D);
        Vec3 hit = firstContact(contact, center, rebound == null ? center.add(getDeltaMovement()) : rebound.point());
        if (hit == null && rebound != null) {
            hit = firstContact(contact, rebound.point(), center.add(rebound.step()));
        }
        if (hit == null) {
            return NO_HIT;
        }
        sample(hit);
        return new HitResult[] {new EntityHitResult(target, hit)};
    }

    @Nullable
    private static Vec3 firstContact(AABB box, Vec3 from, Vec3 to) {
        return box.contains(from) ? from : box.clip(from, to).orElse(null);
    }

    @Override
    protected boolean hurtTarget(Entity victim, @Nullable LivingEntity owner) {
        if (owner != null && victim instanceof LivingEntity living && eligible(owner, living)) {
            sound().strike(owner, this, living, amplitude.damage());
            return true;
        }
        return false;
    }

    @Override
    public boolean isPushedByFluid() {
        return false;
    }

    @Override
    public boolean canBeDeflected(@Nullable Entity context) {
        // A self-guided creature would immediately steer back to its own target.
        return false;
    }

    @Override
    public int ticksLifespan() {
        return LIFETIME;
    }

    @Override
    public boolean standDamage() {
        return true;
    }

    @Override
    protected float getBaseDamage() {
        // The selected sound supplies the entire hit, including its damage type.
        return 0;
    }

    @Override
    protected float getMaxHardnessBreakable() {
        return -1;
    }
}
