package rotp.addons.spin.cholla;

import java.util.UUID;
import java.util.function.Supplier;
import javax.annotation.Nullable;

import com.google.common.base.Suppliers;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import rotp.addons.spin.ability.SpinScan;
import rotp.addons.spin.config.ChollaConfig;
import rotp.addons.spin.config.ChollaNeedleConfig;
import rotp.addons.spin.power.SpinData;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.subsystems.target.HitResultUtil;

/** A ground pulse shares one target decision across the whole patch. */
public record ChollaVolley(int priority, int count, @Nullable LivingEntity owner, @Nullable UUID throwId,
        int lesson, boolean golden, boolean superSpin, boolean hamon, Vec3 direction, Supplier<? extends Entity> target) {
    static ChollaVolley at(int priority, @Nullable Entity target) {
        return new ChollaVolley(priority, ChollaConfig.VOLLEY.get(), null, null, 0, false, false, false,
                Vec3.ZERO, () -> target);
    }

    static ChollaVolley wind(ServerLevel level, Vec3 from, Vec3 motion, boolean gust) {
        int count = gust ? ChollaConfig.WIND_BURST.get() : ChollaConfig.VOLLEY.get();
        Vec3 axis = motion.normalize();
        return new ChollaVolley(gust ? 4 : 3, count, null, null, 0, false, false, false, axis,
                axis.equals(Vec3.ZERO) ? () -> null : aim(level, from, axis, ChollaConfig.TARGET.get(), null));
    }

    static Supplier<LivingEntity> aim(ServerLevel level, Vec3 origin, Vec3 axis, int radius, @Nullable LivingEntity owner) {
        return Suppliers.memoize(() -> {
            double cosine = Math.cos(Math.toRadians(ChollaConfig.CONE.get() / 2));
            LivingEntity best = null;
            double distance = Double.POSITIVE_INFINITY;
            boolean marked = false;
            for (LivingEntity candidate : level.getEntitiesOfClass(LivingEntity.class, new AABB(origin, origin).inflate(radius))) {
                if (!valid(candidate) || owner != null && ChollaNeedleEntity.friendly(owner, candidate)) continue;
                Vec3 offset = candidate.getBoundingBox().getCenter().subtract(origin);
                double d = offset.lengthSqr();
                if (d > radius * radius || !axis.equals(Vec3.ZERO) && offset.normalize().dot(axis) < cosine) continue;
                boolean scan = owner instanceof ServerPlayer viewer && SpinScan.isMarked(viewer, candidate);
                if (scan == marked ? d < distance : scan) {
                    best = candidate;
                    distance = d;
                    marked = scan;
                }
            }
            return best;
        });
    }

    static ChollaVolley hamon(ServerLevel level, Vec3 center, LivingEntity user) {
        int range = ChollaConfig.TARGET.get();
        LivingEntity target = null;
        Entity aimed = LivingComponentAction.getAimTarget(user).getMainEntity();
        if (aimed instanceof LivingEntity living && valid(living) && !ChollaNeedleEntity.friendly(user, living)
                && living.level() == level && user.hasLineOfSight(living)) {
            target = living;
        } else {
            for (var hit : HitResultUtil.clipMultipleEntities(user, range,
                    e -> e instanceof LivingEntity living && valid(living) && !ChollaNeedleEntity.friendly(user, living), 0, 0)) {
                if (hit.getMainEntity() instanceof LivingEntity living && user.hasLineOfSight(living)) {
                    target = living;
                    break;
                }
            }
        }
        if (target == null) {
            double nearest = range * range;
            for (LivingEntity other : level.getEntitiesOfClass(LivingEntity.class, new AABB(center, center).inflate(range))) {
                double distance = other.distanceToSqr(center);
                if (distance <= nearest && valid(other) && !ChollaNeedleEntity.friendly(user, other)) {
                    nearest = distance;
                    target = other;
                }
            }
        }
        LivingEntity victim = target;
        return new ChollaVolley(5, ChollaConfig.VOLLEY.get(), user, null, 0, false, false, true,
                Vec3.ZERO, () -> victim);
    }

    static boolean valid(LivingEntity entity) {
        return entity.isAlive() && !entity.isSpectator() && !(entity instanceof ArmorStand);
    }

    public static void thrown(ServerLevel level, Vec3 origin, LivingEntity owner, UUID throwId, int count) {
        int lesson = SpinData.effectiveLessonOf(owner);
        new ChollaVolley(5, count, owner, throwId, lesson, false, false, false, Vec3.ZERO,
                aim(level, origin, Vec3.ZERO, ChollaConfig.TARGET.get(), owner)).fire(level, origin, count);
    }

    public static void recoil(ServerLevel level, Vec3 center, int count) {
        new ChollaVolley(0, count, null, null, 0, false, false, false, Vec3.ZERO, () -> null).fire(level, center, count);
    }

    void fire(ServerLevel level, Vec3 center, int amount) {
        if (amount <= 0 || !ChollaNeedleConfig.ENABLED.get()) return;
        Entity victim = target.get();
        Vec3 axis = direction;
        if (victim != null && victim.level() == level
                && (victim instanceof LivingEntity living ? valid(living) : victim.isAlive() && !victim.isSpectator())) {
            Vec3 offset = victim.getBoundingBox().getCenter().subtract(center);
            double flight = offset.length() / ChollaNeedleConfig.speed(lesson);
            axis = offset.add(victim.getKnownMovement().scale(flight))
                    .add(0, ChollaNeedleConfig.NEEDLE_GRAVITY.get() * flight * flight / 2, 0).normalize();
        }
        boolean radial = axis.lengthSqr() == 0;
        if (radial) axis = new Vec3(1, 0, 0);
        double spread = Math.toRadians(ChollaConfig.SPREAD.get());
        for (int i = 0; i < amount; i++) {
            double angle = radial ? i * Math.PI * 2 / amount : (i % 2 == 0 ? 1 : -1) * ((i + 1) / 2) * spread;
            Vec3 velocity = axis.yRot((float) angle);
            ChollaNeedleEntity.fire(level, center, velocity, owner, throwId, lesson, golden, superSpin);
        }
        level.playSound(null, center.x, center.y, center.z, SoundEvents.ARROW_SHOOT, SoundSource.BLOCKS, 0.5F, 1.8F);
    }
}
