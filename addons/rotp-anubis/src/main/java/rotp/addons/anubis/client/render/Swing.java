package rotp.addons.anubis.client.render;

import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * How a stiff thing gets from one place to another: a blade between two frames turns about one axis and slides along it, so what its
 * edge sweeps over is a bow and no chord.
 */
final class Swing {
    private static final float HARDLY_TURNED_RADIANS = 1e-3F;

    /** Where a thing is: its own zero, its turn and its size. */
    record Place(Vector3f at, Quaternionf turn, float scale) {
        /** @param toWorld turns, moves and scales alike in all directions */
        static Place of(Matrix4f toWorld, Vector3f zero) {
            float scale = toWorld.getScale(new Vector3f()).x;
            return new Place(toWorld.transformPosition(new Vector3f(zero)), toWorld.getUnnormalizedRotation(new Quaternionf()), scale);
        }

        /** @param point from the thing's zero, unscaled */
        Vector3f out(Vector3f point) {
            return turn.transform(new Vector3f(point).mul(scale)).add(at);
        }

        /** From the thing's own space to where it is. @param zero its zero, as in {@link #of} */
        Matrix4f matrix(Vector3f zero) {
            return new Matrix4f().translation(at).rotate(turn).scale(scale).translate(new Vector3f(zero).negate());
        }
    }

    private final Place from;
    private final Place to;
    private final float radians;
    private final Vector3f axis = new Vector3f(0, 1, 0);
    private final Vector3f slide = new Vector3f();
    /** From where it was to a point on the axis. */
    private final Vector3f centre = new Vector3f();

    Swing(Place from, Place to) {
        this.from = from;
        this.to = to;
        Quaternionf turn = new Quaternionf(to.turn).mul(new Quaternionf(from.turn).invert()).normalize();
        if (turn.w < 0) {
            turn.set(-turn.x, -turn.y, -turn.z, -turn.w);
        }
        float sine = (float) Math.sqrt(turn.x * turn.x + turn.y * turn.y + turn.z * turn.z);
        radians = 2 * (float) Math.atan2(sine, turn.w);
        Vector3f way = new Vector3f(to.at).sub(from.at);
        if (radians < HARDLY_TURNED_RADIANS) {
            slide.set(way);
            return;
        }
        axis.set(turn.x, turn.y, turn.z).div(sine);
        slide.set(axis).mul(way.dot(axis));
        Vector3f aside = way.sub(slide);
        centre.set(axis).cross(aside).mul(turn.w / sine).add(aside).mul(0.5F);
    }

    float radians() {
        return radians;
    }

    /** @param share 0 for where it was, 1 for where it is now */
    Place at(float share) {
        Quaternionf turn = new Quaternionf().rotateAxis(radians * share, axis);
        Vector3f at = turn.transform(new Vector3f(centre).negate()).add(centre).add(from.at).add(new Vector3f(slide).mul(share));
        return new Place(at, turn.mul(from.turn), from.scale + (to.scale - from.scale) * share);
    }
}
