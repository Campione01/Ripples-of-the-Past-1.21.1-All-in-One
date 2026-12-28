package rotp.addons.spin.cholla;

import java.util.List;
import javax.annotation.Nullable;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.breeze.Breeze;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.windcharge.AbstractWindCharge;
import net.minecraft.world.level.ClipBlockStateContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import rotp.addons.spin.config.ChollaConfig;
import rotp.addons.spin.entity.SteelBallEntity;

/** Sample ordinary airflow once per occupied chunk. Ball impacts and rotating wakes have their own priority. */
public final class ChollaAirflow {
    private ChollaAirflow() {}

    static int range() {
        return Math.max(Math.max(ChollaConfig.FAST.get(), ChollaConfig.WALK.get()),
                Math.max(ChollaConfig.WIND.get(), Math.max(ChollaConfig.WILD_RANGE.get(), ChollaConfig.INSECT.get())));
    }

    static boolean insect(Entity source) {
        var type = source.getType();
        return type == EntityType.BEE || type == EntityType.SILVERFISH || type == EntityType.ENDERMITE || type == EntityType.BAT;
    }

    static boolean candidate(Entity source) {
        return source.isAlive() && !source.isSpectator() && !(source instanceof ChollaNeedleEntity)
                && !(source instanceof SteelBallEntity) && !ChollaSpin.tagged(source)
                && (source instanceof LivingEntity || source instanceof Projectile);
    }

    static Vec3 movement(Entity source) {
        Vec3 known = source.getKnownMovement();
        Vec3 delta = source.getDeltaMovement();
        return delta.horizontalDistanceSqr() > known.horizontalDistanceSqr() ? delta : known;
    }

    private static boolean strongGust(Entity source) {
        return source instanceof LivingEntity living && !(living.isSprinting() || living.isFallFlying()
                || living.isVehicle() || living.isPassenger()) && living.hasImpulse
                && ChollaConfig.GUST_SPEED.get() > 0 && movement(source).horizontalDistance() >= ChollaConfig.GUST_SPEED.get();
    }

    public static int radius(Entity source) {
        if (!candidate(source)) return 0;
        if (source instanceof AbstractWindCharge || source instanceof Breeze || strongGust(source)) return ChollaConfig.WIND.get();
        Vec3 velocity = movement(source);
        double speed = source instanceof Projectile || insect(source) ? velocity.length() : velocity.horizontalDistance();
        if (speed < ChollaConfig.MIN_SPEED.get() && !(source instanceof LivingEntity living && living.isFallFlying())) return 0;
        if (insect(source)) return ChollaConfig.INSECT.get();
        if (source instanceof Projectile) return speed >= ChollaConfig.SPEED.get() ? ChollaConfig.FAST.get() : 0;
        if (source.isShiftKeyDown() || source.getBlockStateOn().is(BlockTags.WOOL)) return 0;
        return source.isSprinting() || source instanceof LivingEntity living && living.isFallFlying()
                || speed >= ChollaConfig.SPEED.get() ? ChollaConfig.FAST.get() : ChollaConfig.WALK.get();
    }

    @Nullable
    public static ChollaVolley detect(ServerLevel level, Vec3 center, List<Entity> nearby) {
        ChollaVolley best = null;
        double nearest = Double.POSITIVE_INFINITY;
        for (Entity source : nearby) {
            int radius = radius(source);
            if (radius <= 0) continue;
            Vec3 pos = source.position();
            double distance = center.distanceToSqr(pos);
            if (distance > radius * radius) continue;
            boolean wind = source instanceof AbstractWindCharge || source instanceof Breeze || strongGust(source);
            boolean indirect = insect(source) || source instanceof Projectile;
            int priority = wind ? 3 : indirect || source.isSprinting() || movement(source).horizontalDistance() >= ChollaConfig.SPEED.get()
                    || source instanceof LivingEntity living && living.isFallFlying() ? 2 : 1;
            if (best != null && (best.priority() > priority || best.priority() == priority && distance >= nearest)) continue;
            if (!wind && level.isBlockInLine(new ClipBlockStateContext(center, source.getBoundingBox().getCenter(),
                    state -> state.is(BlockTags.OCCLUDES_VIBRATION_SIGNALS))).getType() == HitResult.Type.BLOCK) continue;
            if (wind) {
                best = ChollaVolley.wind(level, pos, movement(source), !(source instanceof AbstractWindCharge));
            } else {
                LivingEntity victim = indirect ? startledTarget(center, nearby, source) : (LivingEntity) source;
                if (victim == null || !ChollaVolley.valid(victim)) continue;
                best = ChollaVolley.at(priority, victim);
            }
            nearest = distance;
        }
        return best;
    }

    @Nullable
    static LivingEntity startledTarget(ServerLevel level, Vec3 center) {
        var area = new AABB(center, center).inflate(ChollaConfig.WILD_RANGE.get());
        return startledTarget(center, level.getEntities((Entity) null, area, ChollaAirflow::candidate), null);
    }

    @Nullable
    private static LivingEntity startledTarget(Vec3 center, List<Entity> nearby, @Nullable Entity source) {
        LivingEntity victim = null;
        double distance = ChollaConfig.WILD_RANGE.get() * ChollaConfig.WILD_RANGE.get();
        for (Entity candidate : nearby) {
            if (candidate == source || !(candidate instanceof LivingEntity living) || !ChollaVolley.valid(living)) continue;
            double d = candidate.distanceToSqr(center);
            if (d <= distance) {
                distance = d;
                victim = living;
            }
        }
        return victim;
    }
}
