package rotp.addons.anubis.client.render;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import javax.annotation.Nullable;

import org.joml.Vector3f;

/** Keeps what is drawn into it, for a coat or the part of one that does not move: it is worked out once for a sword. */
final class CoatRecord implements CoatCanvas {
    /** @param picture null for a texel in the colour {@code tint} */
    private record Quad(Vector3f place, @Nullable CoatPicture picture, Vector3f[] corners, float[] us, float[] vs, int tint, float alpha, @Nullable Vector3f normal,
            int ownLight) {}

    private static final float[] NOWHERE = {};

    private final List<Quad> quads = new ArrayList<>();
    private Vector3f place = new Vector3f();

    /** What is drawn in the same way comes together, or the game would end a batch at every other texel; what is seen through comes last. */
    void sort() {
        quads.sort(Comparator.comparingInt(quad -> quad.picture == null ? -1 : quad.picture.how.ordinal()));
    }

    void drawInto(CoatCanvas canvas) {
        Vector3f last = null;
        for (Quad quad : quads) {
            if (quad.place != last) {
                last = quad.place;
                canvas.at(last);
            }
            if (quad.picture == null) {
                canvas.texel(quad.corners, quad.normal, quad.tint, quad.ownLight);
            } else {
                canvas.picture(quad.picture, quad.corners, quad.us, quad.vs, quad.tint, quad.alpha, quad.normal, quad.ownLight);
            }
        }
    }

    @Override
    public void at(Vector3f place) {
        this.place = place;
    }

    @Override
    public void texel(Vector3f[] corners, Vector3f normal, int rgb, int ownLight) {
        quads.add(new Quad(place, null, corners, NOWHERE, NOWHERE, rgb, 1, normal, ownLight));
    }

    @Override
    public void picture(CoatPicture picture, Vector3f[] corners, float[] us, float[] vs, int tint, float alpha, @Nullable Vector3f normal,
            int ownLight) {
        quads.add(new Quad(place, picture, corners, us, vs, tint, alpha, normal, ownLight));
    }

    @Override
    public Vector3f right() {
        throw new IllegalStateException("What faces whoever looks at it cannot be kept");
    }

    @Override
    public Vector3f above() {
        return right();
    }
}
