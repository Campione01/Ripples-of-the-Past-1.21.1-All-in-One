package rotp.addons.twoh.client.canonfx.overwrite.real;

import rotp.addons.twoh.client.canonfx.bolt.real.ElectricColours;
import rotp.addons.twoh.client.canonfx.refvideo.RefAura;

/**
 * The colours of a write's dust and lamps, linear: the violet black of the Stand's aura, from {@link RefAura}'s own colours
 * (what the shaders take of it comes from RealRefAura itself).
 */
final class WriteHues {
    static final float[] VIOLET = ElectricColours.hexUnit(RefAura.LITE);
    /** Dust that has gone out and is seen by the light of the place alone. */
    static final float[] INK = ElectricColours.hexLinear(RefAura.INK);
    /** What the light of a flame goes towards whose body's time stands still ({@link FlameStance#pale}). */
    static final float[] PALE = {0.70F, 0.70F, 0.86F};

    private WriteHues() {}
}
