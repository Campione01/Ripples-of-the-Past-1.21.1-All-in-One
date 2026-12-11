package rotp.addons.twoh.client.realm;

/**
 * The seamless transfer's picture in numbers (ADDENDUM-63, REALM-FX.md 12): where Heaven's front stands while the new
 * world loads and while it is revealed, and how far from the caster each part of the old picture lies. Pure: the
 * contract checks it directly, and {@link HeavenSeamlessPaint}'s shader takes every number from here as a uniform.
 * <p>
 * Distances are measured from the caster ({@code s}): on the ground, the flat distance to where the eye's ray meets the
 * caster's floor; past the arena's edge the far ground runs on toward the horizon, and above it the sky climbs from the
 * horizon to the zenith. Entering, the new world shows where {@code s} is below the front; on the way back the old
 * (realm) picture stays where {@code s} is below it.
 */
public final class HeavenSeamlessTimeline {
    /** The front crosses the ground out to the arena's edge in this many ticks, easing out like the ending's dome. */
    public static final int GROUND_TICKS = 18;
    /** Then the far ground and the sky, horizon to zenith. */
    public static final int SKY_TICKS = 8;
    public static final int REVEAL_TICKS = GROUND_TICKS + SKY_TICKS;
    /** The far ground (past the edge, to the horizon) and the sky (horizon to zenith), as shares of the edge's distance. */
    public static final float K_FAR = 0.15F;
    public static final float K_SKY = 0.6F;
    /** The seed's first growth while the world loads: this far in this many ticks, then a slow creep, never past a share. */
    public static final float SEED_RADIUS = 2.5F;
    public static final int SEED_TICKS = 10;
    public static final float SEED_CREEP = 0.12F;
    public static final float SEED_SHARE = 0.35F;
    /** Behind the waiting seed the old picture takes this much warm light. */
    public static final float WASH = 0.28F;

    private HeavenSeamlessTimeline() {}

    /** Where the front stops on the ground: the realm's arena edge and the ending dome's margin. */
    public static float edge(float arenaRadius) {
        return Math.max(1.0F, arenaRadius) + HeavenRealmTimeline.DOME_MARGIN;
    }

    /** The farthest distance any part of the picture can have: the zenith. */
    public static float zenith(float edge) {
        return edge * (1.0F + K_FAR + K_SKY);
    }

    /** How much the front's blocks are pushed either way at distance {@code s} (the dissolving edge). */
    public static float jitter(float s) {
        return 0.8F + 0.035F * Math.max(0.0F, s);
    }

    /** The light band's width ahead of the front at distance {@code s}. */
    public static float bandWidth(float s) {
        return 1.5F + 0.03F * Math.max(0.0F, s);
    }

    /** A front past every jittered block of the picture. */
    public static float top(float edge) {
        float z = zenith(edge);
        return z + 0.5F * jitter(z) + 0.01F;
    }

    /** A front short of every jittered block near the caster. */
    public static float bottom() {
        return -0.5F * jitter(0.0F) - 0.01F;
    }

    /** The waiting seed's reach after {@code holdTicks}: quick at first, then creeping, never past a share of the edge. */
    public static float seed(float holdTicks, float edge) {
        float t = Math.max(0.0F, holdTicks);
        float r = SEED_RADIUS * easeOutCubic(t / SEED_TICKS) + SEED_CREEP * Math.max(0.0F, t - SEED_TICKS);
        return Math.min(r, SEED_SHARE * edge);
    }

    /** The front while the new world loads: the seed around the caster, or on the way back the zenith's first light. */
    public static float holdFront(float holdTicks, boolean entering, float edge) {
        float seed = seed(holdTicks, edge);
        return entering ? seed : top(edge) - seed;
    }

    /**
     * The front {@code ticks} into the reveal, starting where the hold left it ({@code from}). Entering: over the ground
     * to the edge (easing out), then the far ground and the sky to the top. Back: the sky first, down to the edge, then
     * the ground pulled in to the caster, quickening at the end (the entering curve run backwards).
     */
    public static float revealFront(float ticks, boolean entering, float edge, float from) {
        float t = Math.max(0.0F, ticks);
        if (entering) {
            if (t <= GROUND_TICKS) return from + (edge - from) * easeOutCubic(t / GROUND_TICKS);
            return edge + (top(edge) - edge) * smooth((t - GROUND_TICKS) / SKY_TICKS);
        }
        if (t <= SKY_TICKS) return from + (edge - from) * smooth(t / SKY_TICKS);
        float x = clamp01((t - SKY_TICKS) / GROUND_TICKS);
        return bottom() + (edge - bottom()) * easeOutCubic(1.0F - x);
    }

    public static boolean revealDone(float ticks) {
        return ticks >= REVEAL_TICKS;
    }

    /**
     * How far from the caster the part of the picture seen along the eye's ray {@code (dx, dy, dz)} lies (the shader's
     * revealDistance, line for line). {@code (cx, cy, cz)} is the caster's foot relative to the eye; the floor is at
     * {@code groundY} relative to the eye, below it.
     */
    public static float revealDistance(float dx, float dy, float dz, float cx, float cz, float groundY, float edge) {
        float len = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (len <= 0.0F) return zenith(edge);
        dx /= len;
        dy /= len;
        dz /= len;
        if (dy < -1.0E-4F) {
            float t = groundY / dy;
            float hx = dx * t - cx;
            float hz = dz * t - cz;
            float h = (float) Math.sqrt(hx * hx + hz * hz);
            if (h <= edge) return h;
            return edge * (1.0F + K_FAR * (1.0F - edge / h));
        }
        float elevation = (float) Math.asin(clamp01(dy)) * 0.63661977F;
        return edge * (1.0F + K_FAR + K_SKY * elevation);
    }

    /** The floor the front runs on, relative to the eye: the caster's foot, and never above the eye. */
    public static float groundY(float casterY) {
        return Math.min(casterY, -0.25F);
    }

    /** The side of the picture's blocks in screen pixels: one GUI pixel at the owner's 4K layout (2400 high, 6). */
    public static int block(int viewportHeight) {
        return Math.max(2, Math.round(viewportHeight / 400.0F));
    }

    /** The old picture's share while a given-up transfer lets go of it where it is. */
    public static float releaseFade(float ticks) {
        return 1.0F - smooth(ticks / HeavenSeamless.RELEASE_TICKS);
    }

    static float clamp01(float x) {
        return x < 0.0F ? 0.0F : Math.min(x, 1.0F);
    }

    static float smooth(float x) {
        float t = clamp01(x);
        return t * t * (3.0F - 2.0F * t);
    }

    static float easeOutCubic(float x) {
        float t = 1.0F - clamp01(x);
        return 1.0F - t * t * t;
    }
}
