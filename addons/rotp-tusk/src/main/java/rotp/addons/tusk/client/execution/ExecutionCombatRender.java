package rotp.addons.tusk.client.execution;

import javax.annotation.Nullable;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import rotp.addons.tusk.entity.TuskEntity;
import rotp.addons.tusk.util.ExecutionCombatMotion;
import rotp.addons.tusk.util.ExecutionCombatTiming;

/**
 * 0.8.0 ExecutionCombatRender: as the drill goes in, ACT4 straightens along the strike (entry blend), spins about it
 * and shrinks into the victim; once the head is out of the far side the body is not drawn.
 */
public final class ExecutionCombatRender {
    /** Our ACT4 rig at rest, model space in blocks: the trunk's pivot, and the line from the hips up to the head. */
    private static final Vector3f TRUNK = new Vector3f(0.03864F, 1.66804F, -0.26133F).div(16.0F);
    private static final Vector3f SPINE = new Vector3f(0.0F, -8.56874F, -0.42334F).normalize();
    static final float HEAD_CUE = ExecutionCombatTiming.HEAD_CUE;

    private ExecutionCombatRender() {}

    public static boolean drilling(TuskEntity stand, float partial) {
        return stand.isExecutionCombat() && stand.getExecutionCombatStage() < ExecutionCombatTiming.RETURN
                && stand.isExecutionDrilling(partial);
    }

    public static float drillAge(TuskEntity stand, float partial) {
        return stand.getExecutionVisualCue(partial) - ExecutionCombatTiming.DRILL_CUE;
    }

    /** How far the body has straightened for the drill (TuskStandModel), 0 when it is not drilling. */
    public static float entryBlend(TuskEntity stand, float partial) {
        if (!drilling(stand, partial) || stand.getExecutionVisualCue(partial) >= HEAD_CUE) {
            return 0.0F;
        }
        return ExecutionCombatTiming.entryBlend(drillAge(stand, partial));
    }

    public static Matrix4f combatRoot(float yaw, float sx, float sy, boolean upward) {
        Matrix4f root = new Matrix4f().rotateY((float) Math.toRadians(180.0F - yaw)).scale(-sx, -sy, sx);
        if (upward) {
            root.translate(0.0F, -1.3F, 0.0F).rotateX((float) Math.toRadians(-42.5)).translate(0.0F, 1.3F, 0.0F);
        }
        return root.translate(0.0F, -1.501F, 0.0F);
    }

    /** The drilled model root, or null when the body is gone (the head flies on its own). */
    @Nullable
    public static Matrix4f root(TuskEntity stand, float partial, float sx, float sy) {
        float age = drillAge(stand, partial);
        if (stand.getExecutionVisualCue(partial) >= HEAD_CUE || ExecutionCombatTiming.shrink(age) <= 1.0E-4F) {
            return null;
        }
        float yaw = stand.getExecutionFacingForCombat(partial);
        Matrix4f root = combatRoot(yaw, sx, sy, stand.executionUpward());
        Vector3f center = root.transformPosition(new Vector3f(TRUNK));
        Vec3 d = ExecutionCombatMotion.strikeDirection(Vec3.directionFromRotation(0.0F, yaw));
        Vector3f direction = new Vector3f((float) d.x, (float) d.y, (float) d.z);
        Vector3f actual = root.transformDirection(new Vector3f(SPINE)).normalize();
        Quaternionf align = new Quaternionf().slerp(new Quaternionf().rotationTo(actual, direction),
                ExecutionCombatTiming.entryBlend(age));
        Matrix4f entry = new Matrix4f().translation(center).rotate(align).translate(new Vector3f(center).negate()).mul(root);
        Matrix4f drill = new Matrix4f().translation(center)
                .rotate(ExecutionCombatTiming.drillAngle(age), direction)
                .scale(ExecutionCombatTiming.shrink(age))
                .translate(new Vector3f(center).negate());
        return drill.mul(entry);
    }
}
