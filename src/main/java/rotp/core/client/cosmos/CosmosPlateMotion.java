package rotp.core.client.cosmos;

import org.joml.Matrix4fc;
import org.joml.Vector3f;

/** A plate's motion vector for a renderer that wants one: the entity shader subtracts this view-space pivot delta. Pure. */
public final class CosmosPlateMotion {
    private CosmosPlateMotion() {}

    public static Vector3f pivotDelta(
            boolean hasPreviousFrame,
            Matrix4fc view, Matrix4fc pose,
            Matrix4fc previousView, Matrix4fc previousPose,
            Vector3f result, Vector3f previous) {
        if (!hasPreviousFrame) {
            return result.zero();
        }
        previousPose.getTranslation(previous).mulPosition(previousView);
        return pose.getTranslation(result).mulPosition(view).sub(previous);
    }
}
