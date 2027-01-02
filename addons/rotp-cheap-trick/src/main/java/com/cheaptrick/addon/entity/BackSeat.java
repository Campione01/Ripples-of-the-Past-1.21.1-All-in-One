package com.cheaptrick.addon.entity;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.phys.Vec3;

/** Where Cheap Trick's body hangs on somebody, the same on both sides. Lengths are in blocks, of a player's size. */
public final class BackSeat {
    public static final float WIDTH = 0.6F;
    public static final float HEIGHT = 1.2F;
    public static final double ABOVE_FEET = 0.8;
    private static final float PLAYER_HEIGHT = 1.8F;
    private static final double PLAYER_REAR = 0.3;
    /** How far its middle is behind the rear of the host's hit box: from behind one meets it first, from the front the host. */
    private static final double BEHIND = 0.05;
    /** How far its middle is behind a player's. */
    public static final double BEHIND_PLAYER = PLAYER_REAR + BEHIND;
    /** From its host's feet, where their Stand stands that pulls at it: behind them, with its hand at the back. */
    public static final Vec3 HOLDER = new Vec3(0, 0.2, -1.2);
    private static final double CROUCH_DROP = 0.3;
    private static final double LYING_SINK = 0.2;

    private BackSeat() {}

    /** Its size on this host, 1 on a player. */
    public static float scale(LivingEntity host) {
        return host.getDimensions(Pose.STANDING).height() / PLAYER_HEIGHT;
    }

    /** The middle of the underside of its hit box. */
    public static Vec3 on(LivingEntity host) {
        double scale = scale(host);
        Pose pose = host.getPose();
        if (pose == Pose.SWIMMING || pose == Pose.FALL_FLYING || pose == Pose.SLEEPING) {
            return host.position().add(0, host.getBbHeight() - LYING_SINK * scale, 0);
        }
        double height = (pose == Pose.CROUCHING ? ABOVE_FEET - CROUCH_DROP : ABOVE_FEET) * scale;
        return host.position().subtract(Vec3.directionFromRotation(0, host.yBodyRot)
                .scale(host.getBbWidth() / 2 + BEHIND * scale)).add(0, height, 0);
    }
}
