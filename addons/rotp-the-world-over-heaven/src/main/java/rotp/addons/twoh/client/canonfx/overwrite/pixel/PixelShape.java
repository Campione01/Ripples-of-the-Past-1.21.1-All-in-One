package rotp.addons.twoh.client.canonfx.overwrite.pixel;

import java.util.Arrays;

import org.joml.Vector3f;

/**
 * A body as the viewer sees it, laid on the plane of its flame, as numbers for the worker thread; filled on the render thread,
 * then only read. All places are in blocks from the plane's origin, x right and y up.
 */
final class PixelShape {
    /** x and y of the four corners of a face. */
    static final int FACE = 8;
    private static final float NEAREST = 0.05F;
    /** People, for a player's height, in blocks: half the width of the trunk and of the head, and from where to where. */
    private static final float PLAYER_HEIGHT = 1.8F;
    private static final float TRUNK = 0.24F;
    private static final float SHOULDERS = 1.40F;
    private static final float HANDS = 0.64F;
    private static final float CHIN = 1.36F;
    private static final float CROWN = 1.84F;
    /** What is known of no other body but its box: this much of it is surely filled. */
    private static final float SURELY_WIDE = 0.40F;
    private static final float SURELY_HIGH = 0.42F;
    private static final int ROUND_FACES = 8;

    float[] faces = new float[96 * FACE];
    int count;
    /** The face, which stays to be read: its middle and half its side. */
    float faceX;
    float faceY;
    float faceHalf;
    /** From behind it is hair, and has its full share of the veil. */
    boolean faceSeen;
    /** 0 to 1: how far the veil has come out of the breast. */
    float shown = 1.0F;

    private final Vector3f origin;
    private final Vector3f right;
    private final Vector3f up;
    private final Vector3f forward;
    private final Vector3f feet;
    private final float depth;

    /** @param origin the plane's, camera-relative, as are {@code feet}; the others are the camera's axes */
    PixelShape(Vector3f origin, Vector3f right, Vector3f up, Vector3f forward, Vector3f feet) {
        this.origin = origin;
        this.right = right;
        this.up = up;
        this.forward = forward;
        this.feet = feet;
        depth = origin.dot(forward);
    }

    /** The faces of its model. */
    PixelShape of(BodyOutlines.Outline outline) {
        int corners = 4 * outline.faces();
        for (int i = 0; i < corners; i++) {
            corner(outline.corners[3 * i], outline.corners[3 * i + 1], outline.corners[3 * i + 2]);
        }
        return this;
    }

    /** One whose model cannot be had, but who stands upright as people do. @param arms half the width there, as it is turned */
    PixelShape ofPeople(float height, float arms) {
        float size = height / PLAYER_HEIGHT;
        flat(size * TRUNK, 0.0F, size * SHOULDERS);
        flat(size * arms, size * HANDS, size * SHOULDERS);
        flat(size * TRUNK, size * CHIN, size * CROWN);
        return this;
    }

    /** Any other: a round patch well within its box. */
    PixelShape ofBox(float width, float height) {
        for (int i = 0; i < ROUND_FACES; i++) {
            across(0.0F, 0.5F * height);
            for (int k = 0; k <= 2; k++) {
                double turn = (2 * i + k) * Math.PI / ROUND_FACES;
                across(SURELY_WIDE * width * (float) Math.cos(turn), (0.5F + SURELY_HIGH * (float) Math.sin(turn)) * height);
            }
        }
        return this;
    }

    /** @param middle camera-relative; {@code half} in blocks, as large as it is there */
    PixelShape withFace(Vector3f middle, float half, boolean seen) {
        faceSeen = seen;
        float scale = depth / Math.max(middle.dot(forward), NEAREST);
        faceX = scale * middle.dot(right) - origin.dot(right);
        faceY = scale * middle.dot(up) - origin.dot(up);
        faceHalf = scale * half;
        return this;
    }

    private void flat(float half, float low, float high) {
        across(-half, low);
        across(half, low);
        across(half, high);
        across(-half, high);
    }

    private void across(float x, float y) {
        corner(right.x * x, right.y * x + y, right.z * x);
    }

    /** From the feet, in the world's directions. */
    private void corner(float fromX, float fromY, float fromZ) {
        float x = feet.x + fromX;
        float y = feet.y + fromY;
        float z = feet.z + fromZ;
        float away = forward.dot(x, y, z);
        float scale = depth / Math.max(away, NEAREST);
        int o = 2 * count;
        if (o + 2 > faces.length) {
            faces = Arrays.copyOf(faces, 2 * faces.length);
        }
        faces[o] = scale * right.dot(x, y, z) - origin.dot(right);
        faces[o + 1] = scale * up.dot(x, y, z) - origin.dot(up);
        count++;
    }

    /** How many faces there are; a corner that is left over is none. */
    int size() {
        return count / 4;
    }
}
