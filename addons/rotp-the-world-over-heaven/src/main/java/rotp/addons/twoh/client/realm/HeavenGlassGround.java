package rotp.addons.twoh.client.realm;

/**
 * What the realm's glass pass (heaven_paint.fsh, glass mode) does to a surface a given depth under the floor plane, by
 * what the surface is. The copied ground is seen from the floor's top, and the tops a player stands on are not all in that
 * plane: a dirt path and farmland are 1/16 under it, soul sand and mud 1/8, a bottom slab 1/2. They were painted as glass
 * over the star ocean, a dark, star-lit groove along every village path (TW-REALM-2). So the TOP of a block within
 * {@link #CLEAR} of the plane is not veiled, the glass comes in over the next {@link #RAMP} as the shader's smoothstep, and
 * from there down it is the whole glass of the buried ground. A SIDE (the wall of a pit, a step, the rim of the copy) is
 * glass from the plane down, covered gradually over its first {@link #SIDE_RAMP} (nothing at the plane, about 0.47 of the
 * glass 1/16 under it, nearly all of it at 1/8), so that the 1/16 to 1/8 high edge of a path beside the ground is only
 * lightly veiled (a first version weighed every surface by its depth alone and left the top half block of every wall
 * bare). Whether a texel is a top is the shader's reading of its surface normal: {@link #isTop}. Pure: the shader carries
 * the same numbers, and TwohSourceContract holds them equal.
 */
public final class HeavenGlassGround {
    /** Depth under the plane, in blocks, down to which the top of a block is the ground itself. */
    public static final float CLEAR = 0.55F;
    /** The depth over which the glass fades in on a top below {@link #CLEAR}. */
    public static final float RAMP = 0.30F;
    /** The depth over which the glass fades in on a side below the plane. */
    public static final float SIDE_RAMP = 0.13F;
    /** The least share of the vertical in a top's normal (cos 60 degrees). */
    public static final float TOP_FACE = 0.5F;

    private HeavenGlassGround() {}

    /**
     * How much of the glass a surface {@code below} blocks under the plane gets: 0 for none, 1 for all of it. {@code top}
     * is whether it is the top (or underside) of a block, not a side.
     */
    public static float weight(float below, boolean top) {
        return top ? smoothstep(CLEAR, CLEAR + RAMP, below) : smoothstep(0.0F, SIDE_RAMP, below);
    }

    /** Whether a surface with this normal (of any length) is a top: it leans at most 60 degrees from the vertical. */
    public static boolean isTop(float nx, float ny, float nz) {
        return Math.abs(ny) >= TOP_FACE * (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
    }

    private static float smoothstep(float from, float to, float x) {
        float t = (x - from) / (to - from);
        if (t <= 0.0F) {
            return 0.0F;
        }
        if (t >= 1.0F) {
            return 1.0F;
        }
        return t * t * (3.0F - 2.0F * t);
    }
}
