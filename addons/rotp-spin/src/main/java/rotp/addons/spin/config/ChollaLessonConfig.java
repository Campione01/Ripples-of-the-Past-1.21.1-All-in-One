package rotp.addons.spin.config;

import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.common.ModConfigSpec.BooleanValue;
import net.neoforged.neoforge.common.ModConfigSpec.DoubleValue;
import net.neoforged.neoforge.common.ModConfigSpec.IntValue;

public final class ChollaLessonConfig {
    public static BooleanValue MEDICINE_ENABLED;
    public static BooleanValue BLOCK_THROW_ENABLED;
    public static IntValue SHED_INTERVAL_TICKS;
    public static IntValue SHED_NEEDLES;
    public static BooleanValue GOLDEN_REFERENCE_ENABLED;
    public static IntValue GOLDEN_REFERENCE_RANGE;
    public static DoubleValue GOLDEN_REFERENCE_ENERGY;
    public static IntValue GOLDEN_REFERENCE_DURATION;
    public static IntValue GOLDEN_REFERENCE_COOLDOWN;

    private ChollaLessonConfig() {}

    public static void define(ModConfigSpec.Builder b) {
        MEDICINE_ENABLED = b.comment("Let Zeppeli Medicine remove Cholla snags when harmful effect cures are enabled.")
                .define("medicineCuresBarbs", true);
        BLOCK_THROW_ENABLED = b.comment("Let Lesson 3 users uproot a Cholla or throw one from the hand. Requires Spin triggers.")
                .define("spinBlockThrowEnabled", true);
        SHED_INTERVAL_TICKS = b.comment("Ticks between mid-flight bursts. Zero saves all needles for impact.")
                .defineInRange("spinBlockShedIntervalTicks", 3, 0, 1200);
        SHED_NEEDLES = b.comment("Needles shed per mid-flight burst. Zero saves all needles for impact.")
                .defineInRange("spinBlockShedNeedles", 1, 0, 64);
        GOLDEN_REFERENCE_ENABLED = b.comment("Allow Golden Frame to use a visible or carried Cholla as a tagged reference.")
                .define("goldenReferenceEnabled", true);
        GOLDEN_REFERENCE_RANGE = b.comment("Sight range in blocks for a planted Cholla. Zero allows carried plants only.")
                .defineInRange("goldenReferenceRange", 16, 0, 48);
        GOLDEN_REFERENCE_ENERGY = b.comment("Spin energy spent on instant Cholla calibration.")
                .defineInRange("goldenReferenceEnergy", 10.0, 0.0, 10000.0);
        GOLDEN_REFERENCE_DURATION = b.comment("Ticks of Golden Spin calibration granted by a Cholla.")
                .defineInRange("goldenReferenceDurationTicks", 300, 1, 72000);
        GOLDEN_REFERENCE_COOLDOWN = b.comment("Golden Frame cooldown in ticks after using a Cholla.")
                .defineInRange("goldenReferenceCooldownTicks", 40, 0, 72000);
    }
}
