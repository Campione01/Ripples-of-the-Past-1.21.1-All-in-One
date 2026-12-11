package rotp.addons.kingcrimson.shatter;

import org.joml.Matrix4fc;
import org.joml.Vector3f;

import rotp.core.client.cosmos.CosmosPlateMotion;

/** The entity shader subtracts this view-space pivot delta from its current position: the core plate renderer's law. */
public final class KingCrimsonShatterMotion {
    private KingCrimsonShatterMotion() {}

    public static Vector3f pivotDelta(
            boolean hasPreviousFrame,
            Matrix4fc view, Matrix4fc pose,
            Matrix4fc previousView, Matrix4fc previousPose,
            Vector3f result, Vector3f previous) {
        return CosmosPlateMotion.pivotDelta(hasPreviousFrame, view, pose, previousView, previousPose, result, previous);
    }
}
