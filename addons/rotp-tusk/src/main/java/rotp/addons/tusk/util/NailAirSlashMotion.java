package rotp.addons.tusk.util;

import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import rotp.addons.tusk.TuskAddon;
import rotp.addons.tusk.TuskConfig;
import rotp.addons.tusk.state.TuskState;

public final class NailAirSlashMotion {
    public static final int MAX_HOLD_TICKS = 60;
    public static final double RANGE = 2.0;
    public static final double SPEED = 0.4;
    public static final float BLADE_WIDTH = 0.48F;
    public static final float COLUMN_HEIGHT = 0.125F;
    public static final double CONE_HALF_ANGLE = Math.toRadians(37.5);

    private NailAirSlashMotion() {}

    public static float damage(int act) {
        int uncharged = act == TuskAddon.ACT_1 ? 3 : 5;
        return (float) (uncharged * TuskConfig.damage(act) / 5.0 * TuskConfig.airSlashDamage(act));
    }

    public static float bob(int finger, float time) {
        return 0.018F * (float) Math.sin(time * 0.62F + finger * Math.PI * 2.0 / 5.0);
    }

    public static float ringProgress(int ring, int finger, float time) {
        float progress = time * 0.22F + (float) ring / 4.0F + finger * 0.17F;
        return progress - (float) Math.floor(progress);
    }

    public static float ringRadius(float progress) {
        return 0.009F + 0.036F * progress;
    }

    public static int readyMask(LivingEntity player, TuskState state, HumanoidArm arm) {
        if (state.getAct() == TuskAddon.ACT_1) {
            return arm == HumanoidArm.RIGHT ? 31 : 0;
        }

        int base = arm == player.getMainArm() ? 0 : 5;
        int mask = 0;
        for (int finger = 0; finger < 5; finger++) {
            if (state.isNailReady(base + (finger == 4 ? 4 : 3 - finger))) {
                mask |= 1 << finger;
            }
        }
        return mask;
    }

    public static HumanoidArm arm(LivingEntity player, TuskState state) {
        if (readyMask(player, state, HumanoidArm.RIGHT) != 0) {
            return HumanoidArm.RIGHT;
        }
        return readyMask(player, state, HumanoidArm.LEFT) != 0 ? HumanoidArm.LEFT : null;
    }

    public static int readyCount(LivingEntity player) {
        TuskState state = TuskAddon.state(player);
        if (state == null) {
            return 0;
        }
        HumanoidArm arm = arm(player, state);
        return arm == null ? 0 : Integer.bitCount(readyMask(player, state, arm));
    }

    public static boolean shouldEmit(int tick, int count) {
        return count > 0 && Math.floorMod(tick * count, 5) < count;
    }

    public static Vec3 muzzle(LivingEntity player) {
        Vec3 forward = player.getLookAngle().normalize();
        Vec3 right = Vec3.directionFromRotation(0.0F, player.getYRot() + 90.0F);
        Vec3 up = right.cross(forward).normalize();
        TuskState state = TuskAddon.state(player);
        int side = state != null && arm(player, state) == HumanoidArm.LEFT ? -1 : 1;
        return player.getEyePosition().add(forward.scale(0.68)).add(right.scale(0.25 * side)).add(up.scale(-0.2));
    }

    public static Vec3 direction(LivingEntity player, double spread, double azimuth) {
        Vec3 forward = player.getLookAngle().normalize();
        Vec3 right = Vec3.directionFromRotation(0.0F, player.getYRot() + 90.0F);
        return direction(forward, right, spread, azimuth);
    }

    public static Vec3 direction(Vec3 axis, double spread, double azimuth) {
        Vec3 forward = axis.normalize();
        Vec3 reference = Math.abs(forward.y) > 0.99 ? new Vec3(1.0, 0.0, 0.0) : new Vec3(0.0, 1.0, 0.0);
        return direction(forward, forward.cross(reference).normalize(), spread, azimuth);
    }

    private static Vec3 direction(Vec3 forward, Vec3 right, double spread, double azimuth) {
        Vec3 up = right.cross(forward).normalize();
        double cosine = 1.0 - spread * (1.0 - Math.cos(CONE_HALF_ANGLE));
        double sine = Math.sqrt(Math.max(0.0, 1.0 - cosine * cosine));
        double angle = azimuth * Math.PI * 2.0;
        return forward.scale(cosine).add(right.scale(sine * Math.cos(angle))).add(up.scale(sine * Math.sin(angle))).normalize();
    }
}
