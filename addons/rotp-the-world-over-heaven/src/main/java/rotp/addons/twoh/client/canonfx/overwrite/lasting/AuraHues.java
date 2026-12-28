package rotp.addons.twoh.client.canonfx.overwrite.lasting;

import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import rotp.addons.twoh.client.canonfx.real.RealFxProgram;
import rotp.addons.twoh.client.canonfx.refvideo.real.RealRefAura;

/** The Stand's aura's own colours for the programs of what lasts. */
@OnlyIn(Dist.CLIENT)
final class AuraHues {
    private AuraHues() {}

    static void set(RealFxProgram p) {
        set(p, "MidGlow", RealRefAura.MID_GLOW);
        set(p, "LiteGlow", RealRefAura.LITE_GLOW);
        set(p, "MidVeil", RealRefAura.MID_VEIL);
        set(p, "DeepVeil", RealRefAura.DEEP_VEIL);
        set(p, "Ink", RealRefAura.INK);
    }

    private static void set(RealFxProgram p, String uniform, float[] c) {
        p.set(uniform, c[0], c[1], c[2]);
    }
}
