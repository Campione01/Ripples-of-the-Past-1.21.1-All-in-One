package rotp.addons.tusk.util;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

public final class ExecutionCombatMotion {
    public static final int BURST_MOVE_TICKS = 8;
    public static final float STRIKE_TILT = 42.5F;

    public static Vec3 strikeDirection(Vec3 forward) {
        double a = Math.toRadians(42.5);
        return forward.scale(Math.cos(a)).add(0.0, Math.sin(a), 0.0);
    }

    public static Vec3 barrage(Vec3 origin, Vec3 forward, float age) {
        return continuedRise(origin, forward, Math.max(0.0F, Math.min((float)ExecutionCombatTiming.length(1), age)));
    }

    public static Vec3 continuedRise(Vec3 origin, Vec3 forward, float age) {
        return origin.add(forward.scale(0.034 / Math.tan(Math.toRadians(42.5)) * (double)age)).add(0.0, 0.034 * (double)age, 0.0);
    }

    public static Vec3 afterHeavyRise(Vec3 origin, Vec3 forward, float age) {
        return origin.add(forward.scale(0.01 / Math.tan(Math.toRadians(42.5)) * (double)age)).add(0.0, 0.01 * (double)age, 0.0);
    }

    public static float breachEntry(float age) {
        float p = Math.max(0.0F, Math.min(1.0F, age / 10.0F));
        return p * p * (3.0F - 2.0F * p);
    }

    public static Vec3 belly(LivingEntity target) {
        return target.position().add(0.0, (double)target.getBbHeight() * 0.44, 0.0);
    }

    public static Vec3 strikingEye(Vec3 belly, Vec3 forward) {
        return belly.subtract(forward.scale(0.85)).add(0.0, -0.35, 0.0);
    }

    public static Vec3 burst(Vec3 origin, Vec3 forward, float age) {
        double p = (double)Math.max(0.0F, Math.min(1.0F, age / 8.0F));
        double ease = p * (2.0 - p);
        return origin.add(forward.scale(1.4 * ease)).add(0.0, 3.4 * ease, 0.0);
    }

    public static Vec3 backNormal(float bodyYaw) {
        return Vec3.directionFromRotation(0.0F, bodyYaw).scale(-1.0);
    }

    public static Vec3 backSurface(Vec3 center, Vec3 normal, float width) {
        return center.add(normal.scale((double)width * 0.5 + 0.06));
    }

    public static Vec3 exitSurface(Vec3 center, Vec3 direction, float width, float height) {
        double d = Double.POSITIVE_INFINITY;
        if (Math.abs(direction.x) > 1.0E-6) {
            d = Math.min(d, (double)width * 0.5 / Math.abs(direction.x));
        }

        if (Math.abs(direction.y) > 1.0E-6) {
            d = Math.min(d, (double)height * 0.5 / Math.abs(direction.y));
        }

        if (Math.abs(direction.z) > 1.0E-6) {
            d = Math.min(d, (double)width * 0.5 / Math.abs(direction.z));
        }

        return center.add(direction.scale(Double.isFinite(d) ? d + 0.06 : 0.0));
    }

    public static Vec3 head(Vec3 anchor, Vec3 normal, float age) {
        double p = Math.max(0.0, Math.min(1.0, (double)(age - 0.6F) / ((double)ExecutionCombatTiming.length(6) - 0.6F)));
        return anchor.add(normal.scale(2.6 * p * (2.0 - p)));
    }

    public static Vec3 ringOrigin(Vec3 standEye, Vec3 drillDirection, float age) {
        float scale = ExecutionCombatTiming.shrink(age);
        return standEye.subtract(drillDirection.scale(0.25 * (double)scale)).add(0.0, -0.45 * (double)scale, 0.0);
    }

    private ExecutionCombatMotion() {
    }
}
