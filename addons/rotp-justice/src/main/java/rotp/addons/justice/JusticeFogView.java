package rotp.addons.justice;

/** How thick a fog is for somebody else's eyes, by how far they are from its user. Plain numbers, no game classes. */
public final class JusticeFogView {
    /** How far one sees in the thick of it; the donor's far plane. */
    public static final float THICK_SIGHT_BLOCKS = 10.0F;
    /** The share of the fog's grey that its user and their team mates see; their sight stays clear. */
    public static final float OWN_SIDE_TINT = 0.18F;
    /** The fog closes in and opens again over a second. */
    public static final float FADE_PER_TICK = 1.0F / 20.0F;

    private JusticeFogView() {}

    /** 1 up to half the reach, from there evenly down to 0 at the edge. */
    public static float density(double distanceBlocks, double reachBlocks) {
        if (reachBlocks <= 0.0 || distanceBlocks >= reachBlocks) {
            return 0.0F;
        }
        return (float) Math.min(1.0, (reachBlocks - distanceBlocks) / (reachBlocks / 2.0));
    }

    /** The far plane at that density; never farther than what the game itself lets through, in lava for instance. */
    public static float farPlane(float density, float normalFar) {
        return Math.min(normalFar, normalFar + (THICK_SIGHT_BLOCKS - normalFar) * density);
    }

    public static float nearPlane(float density, float normalNear) {
        return Math.min(normalNear, normalNear * (1.0F - density));
    }

    /** One tick of the fade towards what is to be seen. */
    public static float fade(float shown, float wanted) {
        return shown < wanted ? Math.min(wanted, shown + FADE_PER_TICK) : Math.max(wanted, shown - FADE_PER_TICK);
    }
}
