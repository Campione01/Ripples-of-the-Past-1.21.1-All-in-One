package rotp.addons.tusk.client.execution;

import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.model.geom.ModelPart;
import org.joml.Matrix3f;
import org.joml.Quaternionf;
import rotp.addons.tusk.util.ExecutionCombatTiming;

/**
 * 0.8.0 ExecutionPoseBlend: the combat execution's barrage hands over to the heavy punch's windup through a 3-tick
 * blend from the barrage's last drawn pose, not a cut. One per model; the barrage pose is kept per Stand entity.
 */
public final class ExecutionPoseBlend {
    static final float BLEND_TICKS = 3.0F;
    private static final int VALUES = 9;
    private static final int MAX_TRACKED = 64;
    private final ModelPart[] parts;
    private final Map<Integer, float[]> last = new HashMap<>();

    public ExecutionPoseBlend(ModelPart root) {
        parts = root.getAllParts().toArray(ModelPart[]::new);
    }

    /** After the model is posed: keeps the barrage's pose, or blends the windup's first ticks from it. */
    public void apply(int entityId, int stage, float age) {
        if (stage == ExecutionCombatTiming.BARRAGE) {
            if (last.size() >= MAX_TRACKED && !last.containsKey(entityId)) {
                last.clear();
            }
            capture(last.computeIfAbsent(entityId, id -> new float[parts.length * VALUES]));
        } else if (stage == ExecutionCombatTiming.HEAVY_WINDUP) {
            float[] from = last.get(entityId);
            if (from != null && age < BLEND_TICKS) {
                blend(from, weight(age));
            }
        } else {
            last.remove(entityId);
        }
    }

    static float weight(float age) {
        float p = Math.max(0.0F, Math.min(1.0F, age / BLEND_TICKS));
        return p * p * (3.0F - 2.0F * p);
    }

    private void capture(float[] values) {
        for (int n = 0; n < parts.length; n++) {
            ModelPart p = parts[n];
            int i = n * VALUES;
            values[i] = p.x;
            values[i + 1] = p.y;
            values[i + 2] = p.z;
            values[i + 3] = p.xRot;
            values[i + 4] = p.yRot;
            values[i + 5] = p.zRot;
            values[i + 6] = p.xScale;
            values[i + 7] = p.yScale;
            values[i + 8] = p.zScale;
        }
    }

    private void blend(float[] from, float weight) {
        for (int n = 0; n < parts.length; n++) {
            ModelPart p = parts[n];
            int i = n * VALUES;
            p.x = lerp(from[i], p.x, weight);
            p.y = lerp(from[i + 1], p.y, weight);
            p.z = lerp(from[i + 2], p.z, weight);
            Quaternionf q = new Quaternionf().rotationZYX(from[i + 5], from[i + 4], from[i + 3])
                    .slerp(new Quaternionf().rotationZYX(p.zRot, p.yRot, p.xRot), weight);
            Matrix3f m = new Matrix3f().rotation(q);
            float sy = Math.max(-1.0F, Math.min(1.0F, -m.m02()));
            p.yRot = (float) Math.asin(sy);
            if (Math.abs(sy) < 0.999999F) {
                p.xRot = (float) Math.atan2(m.m12(), m.m22());
                p.zRot = (float) Math.atan2(m.m01(), m.m00());
            } else {
                p.xRot = 0.0F;
                p.zRot = (float) Math.atan2(-m.m10(), m.m11());
            }
            p.xScale = lerp(from[i + 6], p.xScale, weight);
            p.yScale = lerp(from[i + 7], p.yScale, weight);
            p.zScale = lerp(from[i + 8], p.zScale, weight);
        }
    }

    private static float lerp(float a, float b, float w) {
        return a + (b - a) * w;
    }
}
