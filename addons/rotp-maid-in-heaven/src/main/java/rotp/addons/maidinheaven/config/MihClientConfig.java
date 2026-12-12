package rotp.addons.maidinheaven.config;

import rotp.addons.maidinheaven.monologue.MonologuePacer;
import rotp.addons.maidinheaven.monologue.MonologuePacer.SegmentLines;

import net.neoforged.neoforge.common.ModConfigSpec;

/** Client settings (rotp_maid_in_heaven-client.toml): how this player sees and hears the monologue. */
public final class MihClientConfig {
    public static final ModConfigSpec SPEC;
    public static final ModConfigSpec.BooleanValue VOICE_ENABLED;
    public static final ModConfigSpec.DoubleValue VOICE_VOLUME;
    public static final ModConfigSpec.EnumValue<SegmentLines> SEGMENT_LINES;
    public static final ModConfigSpec.IntValue READING_MS_PER_UNIT;
    public static final ModConfigSpec.IntValue MIN_LINE_MS;
    public static final ModConfigSpec.IntValue MAX_LINE_MS;
    public static final ModConfigSpec.IntValue PAUSE_MS;

    static {
        ModConfigSpec.Builder builder = new ModConfigSpec.Builder();
        builder.translation("rotp_maid_in_heaven.configuration.monologue").push("monologue");
        VOICE_ENABLED = builder
                .comment("Play the maid's voice with her lines (off by default).")
                .translation("rotp_maid_in_heaven.configuration.voiceEnabled")
                .define("voiceEnabled", false);
        VOICE_VOLUME = builder
                .comment("The voice's volume, on top of the Voice/Speech slider.")
                .translation("rotp_maid_in_heaven.configuration.voiceVolume")
                .defineInRange("voiceVolume", 1.0D, 0.0D, 1.0D);
        SEGMENT_LINES = builder
                .comment("ALL: every line of a timed segment; FIRST or LAST: one line of each.")
                .translation("rotp_maid_in_heaven.configuration.segmentLines")
                .defineEnum("segmentLines", SegmentLines.ALL);
        READING_MS_PER_UNIT = builder
                .comment("Untimed lines: milliseconds per character unit (a CJK character is 1, others 0.5).")
                .translation("rotp_maid_in_heaven.configuration.readingMsPerUnit")
                .defineInRange("readingMsPerUnit", 220, 50, 1000);
        MIN_LINE_MS = builder
                .comment("Untimed lines: the least time a line stays, in milliseconds.")
                .translation("rotp_maid_in_heaven.configuration.minLineMs")
                .defineInRange("minLineMs", 1200, 100, 20000);
        MAX_LINE_MS = builder
                .comment("Untimed lines: the most time a line stays, in milliseconds.")
                .translation("rotp_maid_in_heaven.configuration.maxLineMs")
                .defineInRange("maxLineMs", 8000, 500, 60000);
        PAUSE_MS = builder
                .comment("The wait at a pause mark of a script before the next line, in milliseconds.")
                .translation("rotp_maid_in_heaven.configuration.pauseMs")
                .defineInRange("pauseMs", 1000, 0, 20000);
        builder.pop();
        SPEC = builder.build();
    }

    private MihClientConfig() {}

    public static boolean voiceEnabled() {
        return SPEC.isLoaded() && VOICE_ENABLED.get();
    }

    public static float voiceVolume() {
        return SPEC.isLoaded() ? VOICE_VOLUME.get().floatValue() : 1.0F;
    }

    public static MonologuePacer.Settings pacing() {
        if (!SPEC.isLoaded()) {
            return MonologuePacer.Settings.DEFAULT;
        }
        int min = MIN_LINE_MS.get();
        return new MonologuePacer.Settings(SEGMENT_LINES.get(), READING_MS_PER_UNIT.get(), min,
                Math.max(min, MAX_LINE_MS.get()), PAUSE_MS.get());
    }
}
