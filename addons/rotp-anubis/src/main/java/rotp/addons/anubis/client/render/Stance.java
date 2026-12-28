package rotp.addons.anubis.client.render;

import org.joml.Matrix3f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * How a sword is held before its owner's eyes.
 *
 * @param grip the middle of the fist: to the right, up and toward the eye, in blocks of the hand's picture
 * @param turn takes a sword whose edge looks along x and whose point looks along y to how this one is held
 */
record Stance(Vector3f grip, Quaternionf turn) {
    /** The same with the other hand. */
    Stance mirrored() {
        Matrix3f held = turn.get(new Matrix3f());
        Vector3f edge = held.getColumn(0, new Vector3f()).mul(-1, 1, 1);
        Vector3f point = held.getColumn(1, new Vector3f()).mul(-1, 1, 1);
        Vector3f flat = edge.cross(point, new Vector3f());
        return new Stance(new Vector3f(grip).mul(-1, 1, 1), new Matrix3f(edge, point, flat).getNormalizedRotation(new Quaternionf()));
    }

    /** The way from another one to this. */
    Stance from(Stance other) {
        Quaternionf way = new Quaternionf(turn).mul(new Quaternionf(other.turn).conjugate());
        return new Stance(new Vector3f(grip).sub(other.grip), way.w < 0 ? way.set(-way.x, -way.y, -way.z, -way.w) : way);
    }

    /** Where one gets to from here on a part of that way, 0 to 1. */
    Stance along(Stance way, float share) {
        Quaternionf turned = new Quaternionf().slerp(way.turn, share).mul(turn);
        return new Stance(new Vector3f(way.grip).mul(share).add(grip), turned);
    }

    Stance toward(Stance other, float share) {
        return along(other.from(this), share);
    }
}
