package rotp.addons.tubularbells.client;

import static rotp.addons.tubularbells.client.BalloonMesh.box;
import static rotp.addons.tubularbells.client.BalloonUv.*;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;

import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import rotp.addons.tubularbells.BalloonForm;

/**
 * Centres in 1/32 blocks, +Y up, +Z forward. Rotations in degrees, in XYZ order.
 * Boxes that would share a face plane are 0.04 apart along its normal, or they flicker.
 */
enum BalloonModel {
    DOG(
        // The centre of the inflated nail is wider than the two twisted ends.
        fixed(
            box(DOG_BODY, 0, -2.5, -1.5, 0, 0, 0),
            box(DOG_SWELL, 0, -2.5, -1.5, 0, 0, 0),
            box(TWIST, 0, -2.5, -6.7, -24, 0, 4),
            box(DOG_PINCH, 0, -1.5, 3.3, 14, 0, 0),
            box(DOG_NECK, 0, 0.25, 4.43, 10, 0, 0),
            box(DOG_PINCH, 0, -3.85, 2.7, -7, 0, 0),
            box(DOG_PINCH, 0, -3.85, -5.7, 7, 0, 0)),
        // Keep the muzzle tie, eyes and ears on the nodding side of the waist.
        hinge(Axis.XP, 0, 2.2, 4.3, 6, 0.34, 0,
            box(DOG_PINCH, 0, 2.2, 4.3, 6, 0, 0),
            box(DOG_HEAD, 0, 4.35, 6.6, 2, 0, 0),
            box(NOSE_KNOT, 0, 3.95, 10.5, 2, 0, 12),
            box(EAR, -1.65, 7.04, 4.0, -18, 0, 12),
            box(EAR, 1.65, 7.0524, 4.038, -18, 0, -12),
            box(EYE, -2.025, 4.78, 8.62, 2, -90, 0),
            box(EYE, 2.025, 4.78, 8.62, 2, 90, 0)),
        hinge(Axis.XP, -1.45, -3.6, 2.7, -14, 0.37, 0,
            box(LEG, -1.68, -6.48, 3.05, -7, 0, -9)),
        hinge(Axis.XP, 1.45, -3.6, 2.7, 14, 0.37, 0,
            box(LEG, 1.68, -6.4751, 3.0897, -7, 0, 9)),
        hinge(Axis.XP, -1.45, -3.6, -5.7, 14, 0.37, 0,
            box(LEG, -1.68, -6.48, -5.98, 7, 0, -9)),
        hinge(Axis.XP, 1.45, -3.6, -5.7, -14, 0.37, 0,
            box(LEG, 1.68, -6.4849, -5.9403, 7, 0, 9)),
        hinge(Axis.YP, 0, -2.5, -6.7, 22, 0.42, 0.4,
            box(TAIL, 0, 0.44, -8.98, -36, 0, 0))),

    SWAN(
        fixed(
            box(SWAN_BODY, 0, -6, -2.5, 0, 0, 0),
            box(SWAN_SWELL, 0, -5.8, -2, 0, 0, 0),
            box(SWAN_PINCH, 0, -5, -8.8, 27, 0, 0),
            box(FAN, 0, -4.08, -11.36, 30, 0, 0),
            // Both fans hinge on one continuous fold in the shutter.
            box(FOLD, 0, -3.85, -0.6, 6, 0, 0)),
        hinge(Axis.XP, 0, -4.8, 3.6, 3.6, 0.23, 0.7,
            box(SWAN_PINCH, 0, -4.8, 3.6, 16, 0, 0),
            box(NECK, 0, -2.78, 5.46, 32, 0, 0),
            box(SWAN_PINCH, 0, -0.3, 6.18, 5, 0, 0),
            box(BEND, 0, 2.42, 5.93, -22, 0, 0),
            box(CROWN, 0, 6.38, 5.42, 22, 0, 4),
            box(SWAN_HEAD, 0, 8.41, 7.55, 4, 0, 0),
            box(BILL, 0, 7.66, 11.85, 12, 0, 0),
            box(EYE, -1.525, 8.805, 9.081, 4, -90, 0),
            box(EYE, 1.525, 8.805, 9.081, 4, 90, 0)),
        hinge(Axis.ZP, -3.02, -4.05, 0, -25, 0.31, 0,
            box(WING_A, -7.38, -1.95, 0.24, 32, 52, 0),
            box(WING_B, -7.25, -2.43, -2.5, 25, 46, 0),
            box(WING_C, -6.16, -3.1, -5.12, 18, 39, 0)),
        hinge(Axis.ZP, 3.02, -4.05, 0, 25, 0.31, 0,
            box(WING_A, 7.38, -1.95, 0.24, 32, -52, 0),
            box(WING_B, 7.25, -2.43, -2.5, 25, -46, 0),
            box(WING_C, 6.16, -3.1, -5.12, 18, -39, 0))),

    SPIKE(
        fixed(
            box(BULB, 0, 0, 0, 0, 0, 0),
            box(PINCH, 0, 0, 0, 4, 37, -6),
            box(BUD, -5.92, 7.5, 5.85, 29, 0, 33),
            box(BUD, 5.92, 7.5, 5.85, 29, 0, -33),
            box(BUD, -5.92, 7.5, -5.85, -29, 0, 33),
            box(BUD, 5.92, 7.5, -5.85, -29, 0, -33),
            box(BUD, -6.42, -6.65, 5.45, -31, 0, -43),
            box(BUD, 6.42, -6.65, 5.45, -31, 0, 43),
            box(BUD, -6.42, -6.65, -5.45, 31, 0, -43),
            box(BUD, 6.42, -6.65, -5.45, 31, 0, 43),
            box(BUD, 0, 8.45, 0, 0, 0, 7))),

    PLATE(
        fixed(
            box(SHEET, 0, 0, 0, 0, 0, 0),
            box(SWELL, 0, 4, 0, 0, 0, 0),
            box(SWELL, 0, -4, 0, 0, 0, 0),
            box(TIE, 0, 0, 14, 0, 0, 7))),

    CUSHION(
        fixed(
            box(RIM, 0, 0, 0, 0, 0, 0),
            box(PAD, 0, 0, 0, 0, 0, 0),
            box(DOME, 0, 0, 0, 0, 0, 0),
            box(TIE, 0, -12.9, 0, 0, 0, -6))),

    NAIL(
        fixed(
            box(SHAFT, 0, 0, -1, 0, 0, 0),
            box(NAIL_HEAD, 0, 0, -7.5, 0, 0, 0),
            box(POINT, 0, 0, 7, 0, 0, 0))),

    LOUVRES(
        fixed(
            box(RAIL, -8.35, 0, 0, 0, 0, 0),
            box(RAIL, 8.35, 0, 0, 0, 0, 0),
            box(SLAT, 0, 0, -6.4, 17, 0, 0),
            box(SLAT, 0, 0, -3.2, 17, 0, 0),
            box(SLAT, 0, 0, 0, 17, 0, 0),
            box(SLAT, 0, 0, 3.2, 17, 0, 0),
            box(SLAT, 0, 0, 6.4, 17, 0, 0))),

    BAR_CLUSTER(
        fixed(
            box(ROD, 0, 0, 0.23, 0, 0, 35),
            box(ROD, 0, 0, -0.23, 0, 0, -35),
            box(ROD, 0.21, 0, 0, 38, 0, 0),
            box(ROD, -0.21, 0, 0, -38, 0, 0),
            box(CROSS, 0, 3.8, 0.5, 0, 0, 0),
            box(CROSS, 0, -3.8, -0.5, 0, 0, 0),
            box(CROSS, 0, 0, 0, 0, 85, 0))),

    CHAIN_CLUSTER(
        // Three open links. The central link turns a quarter turn through both end links.
        fixed(
            box(LINK, -2.2248, -5.4732, -0.468, 22, 36, 0),
            box(LINK, 2.2248, -4.2622, -3.4654, 22, 36, 0),
            box(END, 0.0235, -1.4678, -0.5581, 22, 36, 0),
            box(END, 0.0235, -8.2919, -3.3152, 22, 36, 0),
            box(LINK, -1.6164, 0.8334, -2.0628, 22, -54, 0),
            box(LINK, 1.6164, -0.8334, 2.0628, 22, -54, 0),
            box(END, -0.0324, 3.4032, 1.4004, 22, -54, 0),
            box(END, -0.0324, -3.4208, -1.3568, 22, -54, 0),
            box(LINK, -2.2248, 4.2622, 3.4654, 22, 36, 0),
            box(LINK, 2.2248, 5.4732, 0.468, 22, 36, 0),
            box(END, 0.0235, 8.2677, 3.3752, 22, 36, 0),
            box(END, 0.0235, 1.4436, 0.6181, 22, 36, 0))),

    SLAB(
        fixed(
            box(BLADE, 0, 0, 0, 0, 0, 0),
            box(EDGE, 0, 0, 14.8, 0, 0, 0),
            box(EDGE, 0, 0, -14.8, 0, 0, 0)));

    private final Joint[] joints;

    BalloonModel(Joint... joints) {
        this.joints = joints;
    }

    static BalloonModel forState(BalloonForm form, boolean reverting, ItemStack material) {
        return switch (form) {
            case DOG -> reverting ? NAIL : DOG;
            case SWAN -> reverting ? LOUVRES : SWAN;
            case SPIKE -> !reverting ? SPIKE : material.is(Items.CHAIN) ? CHAIN_CLUSTER : BAR_CLUSTER;
            case PLATE -> reverting ? SLAB : PLATE;
            case CUSHION -> CUSHION;
        };
    }

    void draw(PoseStack poses, VertexConsumer out, int light, float time) {
        for (Joint joint : joints) {
            joint.draw(poses, out, light, time);
        }
    }

    private static Joint fixed(BalloonMesh... parts) {
        return new Joint(Axis.XP, 0, 0, 0, 0, 0, 0, parts);
    }

    private static Joint hinge(Axis axis, double x, double y, double z, double amplitude,
            double speed, double phase, BalloonMesh... parts) {
        return new Joint(axis, x, y, z, (float) amplitude, (float) speed, (float) phase, parts);
    }

    private record Joint(Axis axis, double x, double y, double z, float amplitude, float speed,
            float phase, BalloonMesh[] parts) {
        void draw(PoseStack poses, VertexConsumer out, int light, float time) {
            poses.pushPose();
            try {
                if (amplitude != 0) {
                    poses.translate(x, y, z);
                    poses.mulPose(axis.rotationDegrees(amplitude * Mth.sin(time * speed + phase)));
                    poses.translate(-x, -y, -z);
                }
                for (BalloonMesh part : parts) {
                    part.draw(poses.last(), out, light);
                }
            } finally {
                poses.popPose();
            }
        }
    }
}
