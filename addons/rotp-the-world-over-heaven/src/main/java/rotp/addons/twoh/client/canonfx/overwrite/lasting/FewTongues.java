package rotp.addons.twoh.client.canonfx.overwrite.lasting;

import org.joml.Vector3f;

import rotp.addons.twoh.client.canonfx.CanonRandom;

/**
 * A few of the aura's tongues that stand for its whole flame on a body: beside the head, at each shoulder and on the crown.
 * They stand on a plane that faces the camera and lick out of the outline the viewer sees, so from no side do they all lie
 * behind the body; and they only sway and breathe, so at no moment are all of them going out.
 */
final class FewTongues {
    /** For a player's body: the root in half widths of the outline and in heights, where it leans, its length in blocks. */
    private record Place(float across, float high, float leanAcross, float leanUp, float length) {}

    private static final Place[] PLACES = {
            new Place(-0.80F, 0.74F, -0.85F, 0.60F, 0.68F),
            new Place(0.80F, 0.74F, 0.85F, 0.60F, 0.68F),
            new Place(-0.75F, 0.90F, -0.45F, 0.90F, 0.68F),
            new Place(0.75F, 0.90F, 0.45F, 0.90F, 0.68F),
            new Place(0.10F, 0.97F, 0.05F, 1.00F, 0.60F)};
    private static final float PLAYER_HEIGHT = 1.8F;
    private static final float HALF_WIDE = 0.20F;
    private static final float MUCH = 0.40F;

    private FewTongues() {}

    /**
     * @param feet   camera-relative
     * @param right  the camera's, as is {@code up}
     * @param width  of the body's box in blocks, as is the height
     * @param longer times their length
     * @param much   0 to 1
     * @param clock  by which they move, in ticks
     */
    static void lay(TongueSink tongues, Vector3f feet, Vector3f right, Vector3f up, float width, float height, float longer, float much,
                    double clock, long seed) {
        float size = height / PLAYER_HEIGHT;
        // a box seen over its corner is wider than from the front
        float outline = 0.5F * width * (Math.abs(right.x) + Math.abs(right.z));
        tongues.runBy((float) clock);
        for (int i = 0; i < PLACES.length; i++) {
            Place place = PLACES[i];
            CanonRandom random = new CanonRandom(seed * 6151L + i * 104729L + 97L);
            double begins = 6.28 * random.f();
            float sway = (float) Math.sin(0.30 * clock + begins);
            float breath = (float) Math.sin(0.23 * clock + 6.28 * random.f());
            // each body's own, and no two alike: five even ones would be a crown
            float far = size * longer * place.length() * (0.70F + 0.80F * random.f()) * (0.88F + 0.12F * breath);
            float across = place.leanAcross() + 0.36F * (random.f() - 0.5F);
            float high = (place.high() - 0.10F * random.f()) * height;
            Vector3f root = new Vector3f(feet).add(0.0F, high, 0.0F).fma(place.across() * outline, right);
            Vector3f mid = new Vector3f(root).fma(0.5F * far * across + 0.09F * far * sway, right).fma(0.5F * far * place.leanUp(), up);
            Vector3f tip = new Vector3f(root).fma(far * across - 0.14F * far * sway, right).fma(far * (place.leanUp() + 0.15F), up);
            tongues.add(root, mid, tip, size * HALF_WIDE, MUCH * much * (0.88F + 0.12F * breath), 0.71F * i + 0.13F * (seed % 31));
        }
    }
}
