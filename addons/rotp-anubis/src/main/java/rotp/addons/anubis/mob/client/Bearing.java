package rotp.addons.anubis.mob.client;

import java.util.List;

import net.minecraft.util.Mth;

/**
 * How a body bears itself behind the sword that has it, all in degrees, for a sword in the right hand; the left one is its mirror.
 *
 * @param raised the sword arm: 0 hangs, 90 is straight ahead, 180 up, as the world sees it however the body leans
 * @param outward the sword arm away from the middle, below 0 across the body
 * @param along how far the blade turns from a right angle to the arm toward the arm's own line; at 90 both are one line
 * @param shoulderBack how far the shoulder of the sword arm is turned back
 * @param leans the whole body forward about its feet
 * @param otherRaised the other arm, below 0 behind the body
 * @param otherOutward the other arm away from the body
 * @param swordLeg the leg below the sword arm forward, against the line of the body
 * @param otherLeg the other leg forward, likewise
 * @param strides how far the legs swing at full pace
 */
record Bearing(float raised, float outward, float along, float shoulderBack, float leans, float otherRaised, float otherOutward,
        float swordLeg, float otherLeg, float strides) {
    static final Bearing STANDS = new Bearing(86, 4, 62, -14, 5, -14, 5, 9, -13, 14);
    /** At full pace the blade is ahead and drags the body after it. */
    static final Bearing COMES = new Bearing(92, 4, 70, -22, 19, -30, 8, -7, -11, 22);
    static final Bearing LIFTED = new Bearing(166, 8, 46, 20, -4, 26, 12, 12, -16, 14);
    static final Bearing HANGS_LOW = new Bearing(36, 16, 74, 10, 11, 4, 6, 4, -12, 14);
    static final Bearing GUARDS = new Bearing(74, -26, 8, -24, 2, -20, 12, 10, -14, 12);

    /** A stroke: where the arm draws back to, and where the blade has gone through. */
    record Cut(Bearing drawnBack, Bearing through) {
        /** The three that follow one another: down across the body, back up from there, and wide from the side. */
        static final List<Cut> SLASHES = List.of(
                new Cut(LIFTED, new Bearing(34, -48, 66, -34, 16, -40, 14, 22, -24, 8)),
                new Cut(new Bearing(46, -84, 86, -44, 10, -30, 14, 20, -22, 8), new Bearing(116, 52, 66, 18, 6, 10, 24, 20, -22, 8)),
                new Cut(new Bearing(88, 92, 80, 42, 2, 30, 6, 16, -20, 8), new Bearing(76, -66, 82, -42, 15, -44, 18, 24, -26, 8)));
        /** From behind the hip straight ahead. */
        static final Cut PHASING = new Cut(new Bearing(-22, 10, -14, 34, 8, 52, -14, 18, -26, 8),
                new Bearing(90, -4, 84, -36, 20, -46, 14, 34, -34, 0));
        /** From the other hip outward. */
        static final Cut DRAW_SLASH = new Cut(new Bearing(40, -104, 84, -52, 20, 8, -26, 26, -30, 0),
                new Bearing(92, 58, 74, 16, 22, -20, 26, 32, -36, 0));
    }

    /** @param share 0 for this one, 1 for the other */
    Bearing toward(Bearing other, float share) {
        return new Bearing(Mth.lerp(share, raised, other.raised), Mth.lerp(share, outward, other.outward), Mth.lerp(share, along, other.along),
                Mth.lerp(share, shoulderBack, other.shoulderBack), Mth.lerp(share, leans, other.leans),
                Mth.lerp(share, otherRaised, other.otherRaised), Mth.lerp(share, otherOutward, other.otherOutward),
                Mth.lerp(share, swordLeg, other.swordLeg), Mth.lerp(share, otherLeg, other.otherLeg), Mth.lerp(share, strides, other.strides));
    }
}
