package rotp.addons.anubis.will;

import rotp.addons.anubis.api.Weight;
import rotp.addons.anubis.grip.Grip;
import rotp.addons.anubis.ledger.HolderRecord;

/**
 * How the sword works its way into a holder it does not obey, in points of {@link Grip#MAX_EROSION}. It lives on fights: merely
 * holding it changes nothing, and in its sleep it lets go little by little.
 */
final class Erosion {
    /** From here on it pulls at them. */
    static final float PULLS_FROM = 35;
    /** From here on it takes them. */
    static final float TAKES_FROM = 75;
    /** From here on it wants also those who have done nothing. */
    static final float WANTS_ANYBODY_FROM = 85;
    /** So far below {@link #PULLS_FROM} the pull ends, so that it does not come and go with every blow. */
    static final float SLACK = 5;

    static final float FOR_A_STROKE = 2.5F;
    static final float FOR_A_KILL = 5;
    static final float FOR_A_BLOW_TAKEN = 3;
    static final float A_TICK_BADLY_HURT = 0.1F;
    /** Below this share of their health a holder is badly hurt. */
    static final float BADLY_HURT_SHARE = 0.35F;

    static final float AFTER_A_FIT = -15;
    static final float AFTER_A_STRUGGLE = -35;
    /** The holder has struck along with a stroke of its own. */
    static final float FOR_STRIKING_ALONG = -5;

    private static final float FADES_A_TICK_ASLEEP = 0.025F;
    private static final float SHARE_FOR_THE_STRONG = 0.7F;

    private Erosion() {}

    /** What a fight adds, less for a holder who carries weight with it. */
    static float grown(float points, float added, Weight weight) {
        return points + added * (weight.atLeast(Weight.SLOWS) ? SHARE_FOR_THE_STRONG : 1);
    }

    /** What is left of its hold on them after its sleep. */
    static float left(HolderRecord record, long nowGameTick) {
        // Time that has been turned back is no time.
        long asleepTicks = Math.max(0, nowGameTick - record.erosionAtGameTick());
        return Math.max(0, record.erosion() - asleepTicks * FADES_A_TICK_ASLEEP);
    }

    /** From 0 where the pull begins to 1 where the fits begin. */
    static float pullShare(float points) {
        return Math.clamp((points - PULLS_FROM) / (TAKES_FROM - PULLS_FROM), 0, 1);
    }
}
