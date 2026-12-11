package com.cheaptrick.addon.config;

import java.util.Arrays;
import java.util.List;
import net.minecraft.world.entity.MobCategory;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.common.ModConfigSpec.BooleanValue;
import net.neoforged.neoforge.common.ModConfigSpec.Builder;
import net.neoforged.neoforge.common.ModConfigSpec.ConfigValue;
import net.neoforged.neoforge.common.ModConfigSpec.DoubleValue;
import net.neoforged.neoforge.common.ModConfigSpec.IntValue;

public final class CheapTrickConfig {
    public static final ModConfigSpec SPEC;
    private static final BooleanValue ENABLED;
    private static final DoubleValue ARROW_WEIGHT;
    private static final DoubleValue GAZE_MAX_DISTANCE;
    private static final DoubleValue GAZE_BACK_HALF_ANGLE;
    private static final DoubleValue GAZE_AREA_WIDTH;
    private static final DoubleValue GAZE_AREA_HEIGHT;
    private static final DoubleValue GAZE_TOLERANCE;
    private static final DoubleValue MOB_GAZE_TOLERANCE;
    private static final IntValue GAZE_CHECK_INTERVAL;
    private static final IntValue TRANSFER_GRACE_TICKS;
    private static final IntValue RESPAWN_GRACE_TICKS;
    private static final BooleanValue IGNORE_CREATIVE_OBSERVERS;
    private static final BooleanValue COEXIST_WITH_OTHER_STANDS;
    private static final IntValue PHRASE_MIN_SECONDS;
    private static final IntValue PHRASE_MAX_SECONDS;
    private static final IntValue PHRASE_MEMORY;
    private static final BooleanValue GLOBAL_CHAT;
    private static final IntValue GLOBAL_MESSAGE_COOLDOWN_SECONDS;
    private static final IntValue WHISPER_MIN_MINUTES;
    private static final IntValue WHISPER_MAX_MINUTES;
    private static final DoubleValue WHISPER_CHANCE;
    private static final IntValue WHISPER_GLOBAL_COOLDOWN_SECONDS;
    private static final IntValue WHISPER_RECIPIENT_COOLDOWN_SECONDS;
    private static final IntValue WHISPER_MAX_RECIPIENTS;
    private static final BooleanValue HOSTILITY_ALL_PLAYERS;
    private static final BooleanValue HOSTILITY_AFFECTS_TAMED;
    private static final IntValue HOSTILITY_RADIUS;
    private static final IntValue HOSTILITY_INTERVAL;
    private static final ConfigValue<List<? extends String>> MOB_CATEGORIES;
    private static final BooleanValue VISUAL_MODEL;
    private static final BooleanValue DEBUG_LOGGING;

    private CheapTrickConfig() {
    }

    private static <T> T get(ConfigValue<T> option) {
        return SPEC.isLoaded() ? option.get() : option.getDefault();
    }

    public static boolean enabled() {
        return get(ENABLED);
    }

    public static double arrowWeight() {
        return get(ARROW_WEIGHT);
    }

    public static boolean coexist() {
        return get(COEXIST_WITH_OTHER_STANDS);
    }

    public static double gazeMaxDistance() {
        return get(GAZE_MAX_DISTANCE);
    }

    public static double gazeHalfAngle() {
        return get(GAZE_BACK_HALF_ANGLE);
    }

    public static double gazeAreaWidth() {
        return get(GAZE_AREA_WIDTH);
    }

    public static double gazeAreaHeight() {
        return get(GAZE_AREA_HEIGHT);
    }

    public static double playerTolerance() {
        return get(GAZE_TOLERANCE);
    }

    public static double mobTolerance() {
        return get(MOB_GAZE_TOLERANCE);
    }

    public static int gazeCheckInterval() {
        return get(GAZE_CHECK_INTERVAL);
    }

    public static int transferGraceTicks() {
        return get(TRANSFER_GRACE_TICKS);
    }

    public static int respawnGraceTicks() {
        return get(RESPAWN_GRACE_TICKS);
    }

    public static boolean ignoreCreativeObservers() {
        return get(IGNORE_CREATIVE_OBSERVERS);
    }

    public static int phraseMinSeconds() {
        return Math.min(get(PHRASE_MIN_SECONDS), phraseMaxSeconds());
    }

    public static int phraseMaxSeconds() {
        return Math.max(get(PHRASE_MAX_SECONDS), 5);
    }

    public static int phraseMemory() {
        return get(PHRASE_MEMORY);
    }

    public static boolean globalChat() {
        return get(GLOBAL_CHAT);
    }

    public static int globalMessageCooldownSeconds() {
        return get(GLOBAL_MESSAGE_COOLDOWN_SECONDS);
    }

    public static int whisperMinMinutes() {
        return Math.min(get(WHISPER_MIN_MINUTES), whisperMaxMinutes());
    }

    public static int whisperMaxMinutes() {
        return Math.max(get(WHISPER_MAX_MINUTES), 1);
    }

    public static double whisperChance() {
        return get(WHISPER_CHANCE);
    }

    public static int whisperGlobalCooldownSeconds() {
        return get(WHISPER_GLOBAL_COOLDOWN_SECONDS);
    }

    public static int whisperRecipientCooldownSeconds() {
        return get(WHISPER_RECIPIENT_COOLDOWN_SECONDS);
    }

    public static int whisperMaxRecipients() {
        return get(WHISPER_MAX_RECIPIENTS);
    }

    public static boolean hostilityAllPlayers() {
        return get(HOSTILITY_ALL_PLAYERS);
    }

    public static boolean hostilityAffectsTamed() {
        return get(HOSTILITY_AFFECTS_TAMED);
    }

    public static int hostilityRadius() {
        return get(HOSTILITY_RADIUS);
    }

    public static int hostilityInterval() {
        return get(HOSTILITY_INTERVAL);
    }

    public static boolean isMobCategorySupported(MobCategory category) {
        return get(MOB_CATEGORIES).contains(category.name());
    }

    public static boolean visualModel() {
        return get(VISUAL_MODEL);
    }

    public static boolean debug() {
        return get(DEBUG_LOGGING);
    }

    static {
        Builder b = new Builder();
        b.comment("General settings").push("general");
        ENABLED = b.comment("Enable Cheap Trick. false: the arrow never grants the Stand and the curse mechanics do not work.").define("enabled", true);
        ARROW_WEIGHT = b.comment(
                new String[] {
                    "Weight of Cheap Trick in the arrow's random Stand pick (most RotP Stands have weight 2.0).",
                    "The higher it is, the higher the chance. 0: the arrow never grants Cheap Trick.",
                    "While a carrier exists, Cheap Trick is left out of the arrow pool automatically (the Stand is unique)."
                }
            )
            .defineInRange("arrowWeight", 2.0, 0.0, 1000.0);
        COEXIST_WITH_OTHER_STANDS = b.comment(
                new String[] {
                    "Allow coexistence: an observer who has another Stand still becomes the carrier of Cheap Trick",
                    "(their own Stand is not touched). If false, such an observer does not get the curse and the carrier does not die."
                }
            )
            .define("coexistWithOtherStands", true);
        b.pop();
        b.comment("Detection of looks at the back (checked on the server)").push("gaze");
        GAZE_MAX_DISTANCE = b.comment("Maximum distance from the observer's eyes to the back, in blocks.").defineInRange("maxDistance", 24.0, 2.0, 128.0);
        GAZE_BACK_HALF_ANGLE = b.comment("Half-angle of the cone \"behind the carrier\", in degrees. 60 = the observer is in the 120° sector behind the back.")
            .defineInRange("backHalfAngleDegrees", 60.0, 5.0, 89.0);
        GAZE_AREA_WIDTH = b.comment("Width of the back area, in blocks (a player's body is 0.5 wide).").defineInRange("backAreaWidth", 0.6, 0.2, 1.5);
        GAZE_AREA_HEIGHT = b.comment("Height of the back area from the lower edge of the torso, in blocks (the torso is 0.75).").defineInRange("backAreaHeight", 0.75, 0.2, 0.75);
        GAZE_TOLERANCE = b.comment("Tolerance for a player's look to hit the back area, in blocks.").defineInRange("playerTolerance", 0.1, 0.0, 0.6);
        MOB_GAZE_TOLERANCE = b.comment("Tolerance for mobs (their heads turn in discrete steps), in blocks.").defineInRange("mobTolerance", 0.3, 0.0, 1.0);
        GAZE_CHECK_INTERVAL = b.comment("How often to check looks, in ticks (1–20).").defineInRange("checkIntervalTicks", 4, 1, 20);
        TRANSFER_GRACE_TICKS = b.comment("Protection of a new carrier from another transfer right after a transfer, in ticks (prevents chain kills).")
            .defineInRange("transferGraceTicks", 100, 0, 12000);
        RESPAWN_GRACE_TICKS = b.comment("Protection of the carrier after respawning / after a death caused by a mob, in ticks.").defineInRange("respawnGraceTicks", 100, 0, 12000);
        IGNORE_CREATIVE_OBSERVERS = b.comment("Do not count players in creative mode as observers.").define("ignoreCreativeObservers", false);
        b.pop();
        b.comment("Cheap Trick's lines in the carrier's chat").push("phrases");
        PHRASE_MIN_SECONDS = b.comment("Minimum interval between lines, in seconds.").defineInRange("minIntervalSeconds", 45, 5, 86400);
        PHRASE_MAX_SECONDS = b.comment("Maximum interval between lines, in seconds.").defineInRange("maxIntervalSeconds", 240, 5, 86400);
        PHRASE_MEMORY = b.comment("How many of the latest lines are not repeated.").defineInRange("noRepeatMemory", 12, 0, 100);
        GLOBAL_CHAT = b.comment("Show the lines in the global chat (to all players). By default only the carrier sees them.").define("sendToGlobalChat", false);
        GLOBAL_MESSAGE_COOLDOWN_SECONDS = b.comment("Minimum pause between any Cheap Trick messages on the server, in seconds.")
            .defineInRange("globalMessageCooldownSeconds", 15, 0, 3600);
        b.pop();
        b.comment("Rare private messages to random players (with the carrier's coordinates)").push("whispers");
        WHISPER_MIN_MINUTES = b.comment("Minimum base interval, in minutes.").defineInRange("minIntervalMinutes", 10, 1, 1440);
        WHISPER_MAX_MINUTES = b.comment("Maximum base interval, in minutes.").defineInRange("maxIntervalMinutes", 30, 1, 1440);
        WHISPER_CHANCE = b.comment("Chance of sending once the timer has run out (otherwise the event is postponed by about a minute).").defineInRange("chance", 0.6, 0.0, 1.0);
        WHISPER_GLOBAL_COOLDOWN_SECONDS = b.comment("Server-wide cooldown between private messages, in seconds.")
            .defineInRange("globalCooldownSeconds", 300, 0, 86400);
        WHISPER_RECIPIENT_COOLDOWN_SECONDS = b.comment("Cooldown for each single recipient, in seconds.")
            .defineInRange("recipientCooldownSeconds", 1200, 0, 86400);
        WHISPER_MAX_RECIPIENTS = b.comment("How many players receive the message per event.").defineInRange("maxRecipientsPerEvent", 1, 1, 10);
        b.pop();
        b.comment("Mob hostility").push("hostility");
        HOSTILITY_ALL_PLAYERS = b.comment("true: neutral mobs are hostile to all players; false: only to the carrier.").define("affectAllPlayers", false);
        HOSTILITY_AFFECTS_TAMED = b.comment("Tamed creatures (wolves and the like) attack too.").define("affectTamedMobs", true);
        HOSTILITY_RADIUS = b.comment("Radius around the target within which mobs turn hostile, in blocks.").defineInRange("radius", 32, 4, 128);
        HOSTILITY_INTERVAL = b.comment("How often the hostility is applied again, in ticks.").defineInRange("intervalTicks", 40, 10, 400);
        MOB_CATEGORIES = b.comment(
                new String[] {
                    "Mob categories the curse applies to (looks and hostility).",
                    "Allowed: " + Arrays.toString(MobCategory.values())
                }
            )
            .defineListAllowEmpty(
                "supportedMobCategories",
                List.of("MONSTER", "CREATURE", "AMBIENT", "WATER_CREATURE", "WATER_AMBIENT", "MISC"),
                () -> "MONSTER",
                o -> o instanceof String name && Arrays.stream(MobCategory.values()).anyMatch(c -> c.name().equals(name))
            );
        b.pop();
        b.comment("Miscellaneous").push("misc");
        VISUAL_MODEL = b.comment("Draw the Cheap Trick model on the carrier's back (client setting).").define("visualModel", true);
        DEBUG_LOGGING = b.comment("Detailed log for debugging.").define("debugLogging", false);
        b.pop();
        SPEC = b.build();
    }
}
