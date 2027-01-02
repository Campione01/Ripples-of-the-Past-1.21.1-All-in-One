package rotp.addons.ger.client;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.world.phys.Vec3;

/**
 * How the rewind's ghost copies of one entity look and leave (owner,
 * 2026-11-08: "保留，改成金色並淡得更快"): gold, the oldest copies going
 * first, and the whole trail gone two seconds after the rewind, however long
 * its presentation lasts. An ordinary Return to Zero leads its opponents back along their way: there the copies stand evenly
 * on the whole of it, and each goes as the body reaches it. Plain numbers, with nothing of the client in them.
 */
public final class GerRtzGhostFade {
    /** The rewind's gold, the colour of its storm. */
    public static final int GOLD = 0xFFE650;
    public static final int MAX_COPIES = 12;
    /** When the newest copy is gone. Before, every copy stayed for the whole presentation. */
    public static final int TRAIL_CLEAR_TICKS = 40;
    public static final float COPY_FADE_TICKS = 6.0F;
    public static final float NEWEST_ALPHA = 0.42F;
    public static final float ALPHA_RANGE = 0.28F;
    /** Of all bodies together: every copy is a whole body drawn once more. */
    public static final int MOST_COPIES_AT_ONCE = 64;
    /** In the cosmos a body has at least so many, or none: one alone is no trail. */
    private static final int LEAST_COPIES_IN_THE_COSMOS = 2;
    public static final double WAY_SEEN_WITHIN_BLOCKS = 96.0;
    private static final double LEAST_GAP_BLOCKS = 0.75;

    /**
     * A copy nearer than this to the body, or to the copy drawn before it, is left out: lying on each other they are no trail
     * but a coat of gold, and a shader pack that filters light through each layer turns the body orange.
     */
    public static final double LEAST_APART_BLOCKS = 0.5;
    /** Over so much of the way before that a copy fades as the body comes: with the least gap the first one is whole at first. */
    private static final double GOING_BLOCKS = LEAST_GAP_BLOCKS - LEAST_APART_BLOCKS;

    private GerRtzGhostFade() {}

    /**
     * Which copies are drawn, by their places in {@code points}.
     *
     * @param points where the copies would stand, the newest first
     * @param body   where the body is drawn now
     */
    public static List<Integer> standingApart(List<Vec3> points, Vec3 body) {
        List<Integer> drawn = new ArrayList<>(points.size());
        Vec3 last = body;
        for (int copy = 0; copy < points.size(); copy++) {
            Vec3 at = points.get(copy);
            if (!at.closerThan(body, LEAST_APART_BLOCKS) && !at.closerThan(last, LEAST_APART_BLOCKS)) {
                drawn.add(copy);
                last = at;
            }
        }
        return drawn;
    }

    /**
     * How many copies each body has in the cosmos at most.
     *
     * @param bodies how many are in view with a trail
     * @return one number for each of them, the nearest body first: the same for all, what is over one by one from the nearest on,
     *         and none for the farthest of a great crowd
     */
    public static int[] sharesInTheCosmos(int bodies) {
        int[] shares = new int[bodies];
        if (bodies == 0) {
            return shares;
        }
        int each = Math.clamp(MOST_COPIES_AT_ONCE / bodies, LEAST_COPIES_IN_THE_COSMOS, MAX_COPIES);
        int left = MOST_COPIES_AT_ONCE;
        for (int body = 0; body < bodies && left >= each; body++) {
            shares[body] = each;
            left -= each;
        }
        for (int body = 0; body < bodies && left > 0 && shares[body] > 0 && shares[body] < MAX_COPIES; body++) {
            shares[body]++;
            left--;
        }
        return shares;
    }

    /**
     * The share of itself a copy on the way still has with the body so many blocks away: it fades before
     * {@link #standingApart} leaves it out, and does not go in one frame.
     */
    public static float leftBefore(double blocksAway) {
        return (float) Math.clamp((blocksAway - LEAST_APART_BLOCKS) / GOING_BLOCKS, 0.0, 1.0);
    }

    /** How many copies stand on a way: fewer on a short one, for a broad body and among many bodies, 0 for whoever does not walk. */
    public static int copiesOnWay(int poses, double wayBlocks, double bodyWidth, int walkers) {
        if (poses < 2 || walkers < 1) {
            return 0;
        }
        int most = Math.min(MAX_COPIES, Math.max(1, MOST_COPIES_AT_ONCE / walkers));
        int fit = Math.max(1, (int) (wayBlocks / Math.max(LEAST_GAP_BLOCKS, bodyWidth)));
        return Math.min(Math.min(most, fit), poses - 1);
    }

    /** Which pose of the way copy 0, 1, … stands on: evenly, none where the body starts, the last one at its goal. */
    public static int poseOnWay(int copy, int copies, int poses) {
        return Math.round((copy + 1) * (poses - 1) / (float) copies);
    }

    /** Strongest next to the start, fainter towards the goal, and gone when the body gets to {@code pose}. */
    public static float alphaOnWay(int copy, int pose, int poses, int walkTicks, float elapsedTicks) {
        float left = pose * walkTicks / (float) (poses - 1) - elapsedTicks;
        return left <= 0.0F ? 0.0F : base(copy) * Math.min(left / COPY_FADE_TICKS, 1.0F);
    }

    /** The ticks a copy is drawn for: copy 0 is the newest, the last one the oldest and the first to go. */
    public static float lifeTicks(
            int copy, int copies, int presentationTicks) {
        if (copies <= 0 || copy < 0 || copy >= copies) {
            return 0.0F;
        }
        int clear = Math.min(TRAIL_CLEAR_TICKS, presentationTicks);
        return clear * (copies - copy) / (float) copies;
    }

    public static float alpha(
            int copy,
            int copies,
            float elapsedTicks,
            int presentationTicks) {
        float left =
                lifeTicks(copy, copies, presentationTicks) - elapsedTicks;
        if (left <= 0.0F) {
            return 0.0F;
        }
        return base(copy) * Math.min(left / COPY_FADE_TICKS, 1.0F);
    }

    private static float base(int copy) {
        return NEWEST_ALPHA - copy * ALPHA_RANGE / MAX_COPIES;
    }

    public static float red() {
        return (GOLD >> 16 & 0xFF) / 255.0F;
    }

    public static float green() {
        return (GOLD >> 8 & 0xFF) / 255.0F;
    }

    public static float blue() {
        return (GOLD & 0xFF) / 255.0F;
    }
}
