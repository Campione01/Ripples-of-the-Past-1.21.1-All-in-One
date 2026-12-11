package rotp.addons.tusk.util;

import java.util.function.BinaryOperator;
import javax.annotation.Nullable;
import net.minecraft.world.phys.Vec3;

/**
 * How far the mounted execution may move the camera's eye: along its displacement until any of eight rays from the
 * corners of a 0.2 cube round the eye meets a block (as Camera.getMaxZoom tests the detached view), measured from that
 * corner so the eye stays a corner's width out of the block.
 */
public final class ExecutionCameraClip {
    static final double CORNER = 0.1;

    private ExecutionCameraClip() {}

    /** {@code firstHit} returns where the segment first meets a block, or null when it meets none. */
    public static Vec3 clip(Vec3 from, Vec3 offset, BinaryOperator<Vec3> firstHit) {
        double length = offset.length();
        if (length < 1.0E-6) {
            return from;
        }
        Vec3 direction = offset.scale(1.0 / length);
        double reach = length;
        for (int i = 0; i < 8; i++) {
            Vec3 corner = from.add(((i & 1) * 2 - 1) * CORNER, ((i >> 1 & 1) * 2 - 1) * CORNER,
                    ((i >> 2 & 1) * 2 - 1) * CORNER);
            @Nullable Vec3 hit = firstHit.apply(corner, corner.add(offset));
            if (hit != null) {
                reach = Math.min(reach, Math.max(0.0, hit.subtract(corner).dot(direction)));
            }
        }
        return from.add(direction.scale(reach));
    }
}
