package rotp.addons.anubis.client.render;

import org.joml.Vector3f;

/**
 * What a coat is made of: a texel of the sword in another tone, one that stands a little out of its flat side, a block of the same size
 * beside its outline, and a small picture that faces whoever looks at it. They take the light of the place; what gives light itself is
 * seen in its own colour from every side.
 */
final class CoatBrush {
    /** Where nobody knows the colour of the steel, a thinner coat than this is left out and a thicker one covers it. */
    private static final float COVERS_FROM_SHARE = 0.6F;
    private static final float[] SPRITE_US = {0, 0, 1, 1};
    private static final float[] SPRITE_VS = {0, 1, 1, 0};

    private final CoatGrid grid;
    private final CoatCanvas canvas;

    CoatBrush(CoatGrid grid, CoatCanvas canvas) {
        this.grid = grid;
        this.canvas = canvas;
    }

    /** @param share how much of the tone lies over the texel's own */
    void tone(CoatGrid.Steel texel, int rgb, float share, int ownLight) {
        tone(texel.corners(), texel.normal(), texel.rgb(), rgb, share, ownLight);
    }

    void tone(CoatGrid.Rim texel, int rgb, float share, int ownLight) {
        tone(texel.corners(), texel.normal(), texel.rgb(), rgb, share, ownLight);
    }

    private void tone(Vector3f[] corners, Vector3f normal, int own, int rgb, float share, int ownLight) {
        canvas.at(middle(corners));
        if (own != CoatGrid.UNKNOWN) {
            canvas.texel(corners, normal, Tones.mix(own, rgb, share), ownLight);
        } else if (share >= COVERS_FROM_SHARE) {
            canvas.texel(corners, normal, rgb, ownLight);
        }
    }

    /** @param high in texels @param size 1 for all of the texel, less for a smaller piece in the middle of it */
    void raise(CoatGrid.Steel texel, float high, float size, int rgb, int ownLight) {
        Vector3f[] corners = texel.corners();
        Vector3f middle = middle(corners);
        canvas.at(middle);
        Vector3f up = new Vector3f(texel.normal()).mul(high * grid.texelBlocks);
        Vector3f[] top = new Vector3f[4];
        Vector3f[] foot = new Vector3f[4];
        for (int i = 0; i < 4; i++) {
            foot[i] = new Vector3f(corners[i]).sub(middle).mul(size).add(middle);
            top[i] = new Vector3f(foot[i]).add(up);
        }
        canvas.texel(top, texel.normal(), rgb, ownLight);
        for (int i = 0; i < 4; i++) {
            int next = (i + 1) % 4;
            Vector3f outward = new Vector3f(foot[i]).add(foot[next]).div(2).sub(middle).normalize();
            canvas.texel(new Vector3f[] {foot[i], foot[next], top[next], top[i]}, outward, rgb, ownLight);
        }
    }

    /** @param size of all of the place @param thickBlocks to either side of the middle of the blade */
    void block(CoatGrid.Air air, float size, float thickBlocks, int rgb, int ownLight) {
        Vector3f one = new Vector3f(air.one()).mul(size);
        Vector3f other = new Vector3f(air.other()).mul(size);
        box(air.middle(), one, other, new Vector3f(grid.across).mul(thickBlocks), rgb, ownLight);
    }

    /** @param one, other, third from its middle to its sides, at right angles to one another */
    void box(Vector3f middle, Vector3f one, Vector3f other, Vector3f third, int rgb, int ownLight) {
        canvas.at(middle);
        sides(middle, one, other, third, rgb, ownLight);
        sides(middle, other, third, one, rgb, ownLight);
        sides(middle, third, one, other, rgb, ownLight);
    }

    /** The two that look along the last of the three. */
    private void sides(Vector3f middle, Vector3f one, Vector3f other, Vector3f out, int rgb, int ownLight) {
        for (int way = -1; way <= 1; way += 2) {
            Vector3f at = new Vector3f(out).mul(way).add(middle);
            canvas.texel(around(at, one, other), new Vector3f(out).mul(way).normalize(), rgb, ownLight);
        }
    }

    /** The same in the colour of one texel of a picture. @param u, v its middle, in shares of the picture */
    void box(Vector3f middle, Vector3f one, Vector3f other, Vector3f third, CoatPicture picture, float u, float v) {
        canvas.at(middle);
        float[] us = {u, u, u, u};
        float[] vs = {v, v, v, v};
        sides(middle, one, other, third, picture, us, vs);
        sides(middle, other, third, one, picture, us, vs);
        sides(middle, third, one, other, picture, us, vs);
    }

    private void sides(Vector3f middle, Vector3f one, Vector3f other, Vector3f out, CoatPicture picture, float[] us, float[] vs) {
        for (int way = -1; way <= 1; way += 2) {
            Vector3f at = new Vector3f(out).mul(way).add(middle);
            canvas.picture(picture, around(at, one, other), us, vs, Tones.WHITE, 1, new Vector3f(out).mul(way).normalize(), CoatCanvas.NO_LIGHT);
        }
    }

    /** @param halfBlocks of its side */
    void sprite(CoatPicture picture, Vector3f middle, float halfBlocks, int tint, float alpha, int ownLight) {
        canvas.at(middle);
        Vector3f right = new Vector3f(canvas.right()).mul(halfBlocks);
        Vector3f above = new Vector3f(canvas.above()).mul(halfBlocks);
        Vector3f[] corners = {new Vector3f(middle).sub(right).add(above), new Vector3f(middle).sub(right).sub(above),
                new Vector3f(middle).add(right).sub(above), new Vector3f(middle).add(right).add(above)};
        canvas.picture(picture, corners, SPRITE_US, SPRITE_VS, tint, alpha, null, ownLight);
    }

    static Vector3f middle(Vector3f[] corners) {
        return new Vector3f(corners[0]).add(corners[2]).div(2);
    }

    static Vector3f[] around(Vector3f middle, Vector3f one, Vector3f other) {
        return new Vector3f[] {new Vector3f(middle).sub(one).sub(other), new Vector3f(middle).add(one).sub(other),
                new Vector3f(middle).add(one).add(other), new Vector3f(middle).sub(one).add(other)};
    }
}
