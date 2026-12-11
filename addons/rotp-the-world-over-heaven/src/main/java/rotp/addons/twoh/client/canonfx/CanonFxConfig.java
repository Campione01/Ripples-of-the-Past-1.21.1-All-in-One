package rotp.addons.twoh.client.canonfx;

import net.minecraft.util.Mth;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import net.neoforged.neoforge.common.ModConfigSpec;

/**
 * The client's own choices for the canon FX (CANON-FX.md 6, 12.2): how strong the Haze film is (an accessibility cap; it
 * never blinds), whether the rifts of Heaven are drawn at all, and whether the skill effects are drawn the realistic
 * way (on by default; read every frame, so it takes effect at once). The new key carries no translation of its own:
 * the configuration screen derives rotp_twoh.configuration.realisticSkillEffects from it. The server's {@code realmRifts} decides whether rift
 * messages are sent; this one only hides them here.
 */
@OnlyIn(Dist.CLIENT)
public final class CanonFxConfig {
    public static final double HAZE_MIN = 0.2;
    public static final double HAZE_MAX = 1.0;
    public static final ModConfigSpec SPEC;
    static final ModConfigSpec.DoubleValue HAZE_STRENGTH;
    static final ModConfigSpec.BooleanValue REALM_RIFTS;
    static final ModConfigSpec.BooleanValue REALISTIC_SKILL_EFFECTS;

    static {
        ModConfigSpec.Builder b = new ModConfigSpec.Builder();
        HAZE_STRENGTH = b.comment("How strongly the film of Haze covers your view (0.2 to 1.0). It never fully blinds.")
                .translation("rotp_twoh.configuration.hazeStrength")
                .defineInRange("hazeStrength", 1.0, HAZE_MIN, HAZE_MAX);
        REALM_RIFTS = b.comment("Show the rifts where Heaven seeps into the real world. Pictures only.")
                .translation("rotp_twoh.configuration.realmRifts")
                .define("realmRifts", true);
        REALISTIC_SKILL_EFFECTS = b.comment("Draw the skill effects (lightning, whirlwind, wind pressure, the Haze film, "
                + "dark fog, erosion, rifts, infuse) with realistic shaders. Off: the pixel-art version. The black hole is "
                + "not affected.")
                .define("realisticSkillEffects", true);
        SPEC = b.build();
    }

    private CanonFxConfig() {}

    /** The film's strength, 0.2 to 1.0; the design value before the config is loaded. */
    public static float hazeStrength() {
        double v = SPEC.isLoaded() ? HAZE_STRENGTH.get() : HAZE_MAX;
        return (float) Mth.clamp(v, HAZE_MIN, HAZE_MAX);
    }

    public static boolean realmRifts() {
        return !SPEC.isLoaded() || REALM_RIFTS.get();
    }

    /** The skill effects drawn the realistic way (CANON-FX.md 12); the default before the config is loaded. */
    public static boolean realisticSkillEffects() {
        return !SPEC.isLoaded() || REALISTIC_SKILL_EFFECTS.get();
    }
}
