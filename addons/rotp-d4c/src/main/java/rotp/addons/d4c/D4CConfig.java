package rotp.addons.d4c;

import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Supplier;

import org.slf4j.Logger;

import com.mojang.logging.LogUtils;

import net.minecraft.resources.ResourceLocation;
import net.neoforged.fml.event.config.ModConfigEvent;
import net.neoforged.neoforge.common.ModConfigSpec;

// COMMON, not SERVER: a server config is corrected through a relative
// world path, and NightConfig 3.8.2 then fails to write it (seen in the
// game-test server); read once per world start either way
public final class D4CConfig {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final List<Double> DEFAULT_RECOVERY_RATES = List.of(2.0D, 1.0D, 0.5D, 0.5D);
    private static final AtomicBoolean INVALID_RECOVERY_WARNED = new AtomicBoolean();
    public static final String OVERWORLD = "minecraft:overworld";
    public static final ModConfigSpec SPEC;
    public static final ModConfigSpec.ConfigValue<List<? extends String>>
            PARALLEL_DIMENSIONS;
    public static final ModConfigSpec.BooleanValue CORPSE_UNIQUENESS;
    public static final ModConfigSpec.BooleanValue CORPSE_ATTRACTION;
    public static final ModConfigSpec.DoubleValue CORPSE_ATTRACTION_BONUS_PER_PART;
    public static final ModConfigSpec.DoubleValue CORPSE_ATTRACTION_MAX_MULTIPLIER;
    public static final ModConfigSpec.IntValue CORPSE_ABSORB_TICKS;
    public static final ModConfigSpec.BooleanValue EROSION_OVERRIDES_KEEP_INVENTORY;
    public static final ModConfigSpec.BooleanValue THE_WORLD_OVER_HEAVEN_DROPS_PARTS;
    public static final ModConfigSpec.IntValue CORPSE_RESCUE_COOLDOWN_TICKS;
    public static final ModConfigSpec.IntValue CORPSE_EXTRACT_HOLD_TICKS;
    public static final ModConfigSpec.DoubleValue CORPSE_EXTRACT_RANGE;
    public static final ModConfigSpec.DoubleValue CORPSE_EXTRACT_DAMAGE;
    public static final ModConfigSpec.IntValue CORPSE_EXTRACT_COOLDOWN_TICKS;
    public static final ModConfigSpec.IntValue CORPSE_REMAINS_TICKS;
    public static final ModConfigSpec.IntValue CORPSE_REMAINS_DRAW_TICKS;
    public static final ModConfigSpec.IntValue CORPSE_GUIDANCE_INTERVAL_TICKS;
    public static final ModConfigSpec.IntValue CORPSE_GUIDANCE_MIN_GAP_TICKS;
    public static final ModConfigSpec.IntValue CORPSE_GUIDANCE_MAX_GAP_TICKS;
    public static final ModConfigSpec.IntValue CORPSE_RESERVATION_LAPSE_TICKS;
    public static final ModConfigSpec.DoubleValue CORPSE_PART_AWAKEN_CHANCE;
    public static final ModConfigSpec.DoubleValue CORPSE_AWAKEN_HEALTH_FRACTION;
    public static final ModConfigSpec.DoubleValue CORPSE_SEAL_RADIUS;
    public static final ModConfigSpec.DoubleValue SUS_BLOCK_LEFT_ARM_CHANCE;
    public static final ModConfigSpec.DoubleValue DEVIL_PALM_LEFT_ARM_CHANCE;
    public static final ModConfigSpec.BooleanValue DEVIL_PALM_LEFT_ARM_PITY;
    public static final ModConfigSpec.DoubleValue CORPSE_CHEST_PART_CHANCE;
    public static final ModConfigSpec.IntValue PALM_SPACING_CHUNKS;
    public static final ModConfigSpec.IntValue PALM_SEPARATION_CHUNKS;
    public static final ModConfigSpec.IntValue PALM_FOOTPRINT_RADIUS;
    public static final ModConfigSpec.DoubleValue PALM_AWAKEN_CHANCE;
    public static final ModConfigSpec.DoubleValue PALM_RUMOR_MAP_CHANCE;
    public static final ModConfigSpec.BooleanValue LOVE_TRAIN_MANGA_MODE;
    public static final ModConfigSpec.DoubleValue LOVE_TRAIN_VESSEL_RADIUS;
    public static final ModConfigSpec.DoubleValue LOVE_TRAIN_TETHER_BREAK_RADIUS;
    public static final ModConfigSpec.IntValue LOVE_TRAIN_TETHER_GRACE_TICKS;
    public static final ModConfigSpec.DoubleValue LOVE_TRAIN_TETHER_PULL;
    public static final ModConfigSpec.ConfigValue<List<? extends Integer>> LOVE_TRAIN_MUMMIFICATION_MINUTES;
    public static final ModConfigSpec.ConfigValue<Object> LOVE_TRAIN_MUMMIFICATION_RECOVERY_RATES;

    static {
        ModConfigSpec.Builder builder = new ModConfigSpec.Builder();
        PARALLEL_DIMENSIONS = builder
                .comment(
                        "Dimensions that get a parallel world, by id. The "
                                + "Overworld's is rotp_d4c:parallel_world; "
                                + "each other dimension listed gets one more "
                                + "world, made at the next start, which is "
                                + "ticked and saved like any dimension. "
                                + "Removing an id never deletes what was "
                                + "saved. Mods that act on a dimension by "
                                + "its id may not treat its parallel the "
                                + "same way.")
                .translation("rotp_d4c.configuration.parallelDimensions")
                .worldRestart()
                .defineListAllowEmpty(
                        "parallelDimensions",
                        List.of(OVERWORLD),
                        () -> OVERWORLD,
                        D4CConfig::isDimensionId);
        builder.comment("The Saint's Corpse.").push("saintCorpse");
        CORPSE_UNIQUENESS = builder
                .comment("One of each part per world. A copy beyond the one real part becomes an inert labelled "
                        + "replica (never deleted). False: parts work as before, any number of copies.")
                .translation("rotp_d4c.configuration.saintCorpseUniqueness")
                .define("uniqueness", true);
        CORPSE_ATTRACTION = builder
                .comment("Raise the chance of finding a Saint's Corpse part in loot for a player who already holds parts.")
                .translation("rotp_d4c.configuration.saintCorpseAttraction")
                .define("corpseAttraction", true);
        CORPSE_ATTRACTION_BONUS_PER_PART = builder
                .comment("Add this fraction of the base chance per distinct part carried, worn, or absorbed (0.5 is +50%).")
                .translation("rotp_d4c.configuration.saintCorpseAttractionBonusPerPart")
                .defineInRange("corpseAttractionBonusPerPart", 0.5D, 0.0D, Double.MAX_VALUE);
        CORPSE_ATTRACTION_MAX_MULTIPLIER = builder
                .comment("Maximum multiplier for the base chance to find a part through attraction (1 disables the bonus).")
                .translation("rotp_d4c.configuration.saintCorpseAttractionMaxMultiplier")
                .defineInRange("corpseAttractionMaxMultiplier", 5.0D, 1.0D, Double.MAX_VALUE);
        CORPSE_ABSORB_TICKS = builder
                .comment("Ticks of held use to absorb the held corpse parts.")
                .translation("rotp_d4c.configuration.saintCorpseAbsorbTicks")
                .defineInRange("absorbTicks", 20, 1, 1200);
        EROSION_OVERRIDES_KEEP_INVENTORY = builder
                .comment("Allow a valid erosion claim to take corpse parts when keepInventory is enabled.")
                .define("erosionOverridesKeepInventory", false);
        THE_WORLD_OVER_HEAVEN_DROPS_PARTS = builder
                .comment("Whether a player with The World Over Heaven drops their corpse parts on death. False: they still "
                        + "have them after the respawn. A hardcore world always drops them.")
                .translation("rotp_d4c.configuration.saintCorpseTheWorldOverHeavenDropsParts")
                .define("theWorldOverHeavenDropsParts", false);
        CORPSE_RESCUE_COOLDOWN_TICKS = builder
                .comment("Whoever has a corpse part drops one instead of dying: ticks until that can save them again.")
                .translation("rotp_d4c.configuration.saintCorpseRescueCooldownTicks")
                .defineInRange("rescueCooldownTicks", 30000, 0, 720000);
        CORPSE_EXTRACT_HOLD_TICKS = builder
                .comment("D4C's corpse_extract: ticks the button is held before one part is pulled out.")
                .translation("rotp_d4c.configuration.saintCorpseExtractHoldTicks")
                .defineInRange("extractHoldTicks", 40, 1, 1200);
        CORPSE_EXTRACT_RANGE = builder
                .comment("D4C's corpse_extract: reach in blocks from the D4C user's eyes.")
                .translation("rotp_d4c.configuration.saintCorpseExtractRange")
                .defineInRange("extractRange", 4.0D, 1.0D, 16.0D);
        CORPSE_EXTRACT_DAMAGE = builder
                .comment("D4C's corpse_extract: magic damage dealt to the body a part is pulled from.")
                .translation("rotp_d4c.configuration.saintCorpseExtractDamage")
                .defineInRange("extractDamage", 4.0D, 0.0D, 100.0D);
        CORPSE_EXTRACT_COOLDOWN_TICKS = builder
                .comment("D4C's corpse_extract: cooldown in ticks after a pull.")
                .translation("rotp_d4c.configuration.saintCorpseExtractCooldownTicks")
                .defineInRange("extractCooldownTicks", 600, 0, 72000);
        CORPSE_REMAINS_TICKS = builder
                .comment("Ticks the remains of a dead player who had absorbed parts stay at the death spot.")
                .translation("rotp_d4c.configuration.saintCorpseRemainsTicks")
                .defineInRange("remainsTicks", 1200, 20, 72000);
        CORPSE_REMAINS_DRAW_TICKS = builder
                .comment("Ticks another player holds use on the remains to draw one part out.")
                .translation("rotp_d4c.configuration.saintCorpseRemainsDrawTicks")
                .defineInRange("remainsDrawTicks", 40, 1, 1200);
        CORPSE_GUIDANCE_INTERVAL_TICKS = builder
                .comment("Ticks between two guidance checks for a holder of a part.")
                .translation("rotp_d4c.configuration.saintCorpseGuidanceIntervalTicks")
                .defineInRange("guidanceIntervalTicks", 200, 20, 72000);
        CORPSE_GUIDANCE_MIN_GAP_TICKS = builder
                .comment("Guidance is shown at most this often, and only when the direction or distance changed.")
                .translation("rotp_d4c.configuration.saintCorpseGuidanceMinGapTicks")
                .defineInRange("guidanceMinGapTicks", 200, 20, 72000);
        CORPSE_GUIDANCE_MAX_GAP_TICKS = builder
                .comment("The heartbeat is felt at least this often while there is a part to point at.")
                .translation("rotp_d4c.configuration.saintCorpseGuidanceMaxGapTicks")
                .defineInRange("guidanceMaxGapTicks", 1200, 20, 720000);
        CORPSE_RESERVATION_LAPSE_TICKS = builder
                .comment("A part the Corpse Finder chose for a player waits this many ticks before it is free again.")
                .translation("rotp_d4c.configuration.saintCorpseReservationLapseTicks")
                .defineInRange("reservationLapseTicks", 168000, 1200, 10_000_000);
        CORPSE_PART_AWAKEN_CHANCE = builder
                .comment("Chance that a player's first receipt of a part awakens a Stand (the complete corpse "
                        + "always does).")
                .translation("rotp_d4c.configuration.saintCorpsePartAwakenChance")
                .defineInRange("partAwakenChance", 0.2D, 0.0D, 1.0D);
        CORPSE_AWAKEN_HEALTH_FRACTION = builder
                .comment("The left arm with the Spin power, and the absorbed heart, awaken a Standless player at or "
                        + "below this share of his maximum health.")
                .translation("rotp_d4c.configuration.saintCorpseAwakenHealthFraction")
                .defineInRange("awakenHealthFraction", 0.5D, 0.05D, 1.0D);
        CORPSE_SEAL_RADIUS = builder
                .comment("A Stand user dying within this many blocks of the eyeballs' carrier is sealed into them.")
                .translation("rotp_d4c.configuration.saintCorpseSealRadius")
                .defineInRange("sealRadius", 16.0D, 1.0D, 128.0D);
        SUS_BLOCK_LEFT_ARM_CHANCE = builder
                .comment("Chance to find the unissued Left Arm outside a Devil's Palm after a Stand Arrow roll misses.")
                .defineInRange("susBlockLeftArmChance", 0.20D, 0.0D, 1.0D);
        DEVIL_PALM_LEFT_ARM_CHANCE = builder
                .comment("Chance to find the unissued Left Arm in Devil's Palm archaeology before the Stand Arrow roll.")
                .defineInRange("devilPalmLeftArmChance", 0.35D, 0.0D, 1.0D);
        DEVIL_PALM_LEFT_ARM_PITY = builder
                .comment("Guarantee the unissued Left Arm on the last unbrushed suspicious block of a Devil's Palm.")
                .define("devilPalmLeftArmPity", true);
        CORPSE_CHEST_PART_CHANCE = builder
                .comment("Chance of a corpse part in a chest of the structures that hold one, before corpse attraction.")
                .translation("rotp_d4c.configuration.saintCorpseChestPartChance")
                .defineInRange("chestPartChance", 0.09D, 0.0D, 1.0D);
        builder.pop();
        builder.comment("Natural Devil's Palms: about one per 10000 x 10000 blocks of vanilla terrain (1.03 measured "
                + "over four seeds with these defaults), never two within 2048 blocks. Candidates sit one per cell; a "
                + "candidate whose middle and four points around it are desert holds a Palm unless the candidate of a "
                + "neighbouring cell that comes first (west, north-west, north, north-east) is desert too. Every value "
                + "here takes effect at the next start and only for chunks generated from then on.").push("devilPalm");
        PALM_SPACING_CHUNKS = builder
                .comment("Side of a candidate cell in chunks; at least half the separation plus one (a smaller "
                        + "value is raised). Smaller cells find more deserts. A change takes effect at the next start "
                        + "and only for chunks generated from then on.")
                .translation("rotp_d4c.configuration.devilPalmSpacingChunks")
                .worldRestart()
                .defineInRange("spacingChunks", 64, 32, 4096);
        PALM_SEPARATION_CHUNKS = builder
                .comment("Two Palms are more than this many chunks apart (127: at least 2048 blocks), so never in "
                        + "one desert of usual size or in a neighbouring one. A change takes effect at the next start "
                        + "and only for chunks generated from then on.")
                .translation("rotp_d4c.configuration.devilPalmSeparationChunks")
                .worldRestart()
                .defineInRange("separationChunks", 127, 16, 4095);
        PALM_FOOTPRINT_RADIUS = builder
                .comment("0: a Palm needs desert at its centre. Above 0 it also needs desert at the four corners "
                        + "this many blocks diagonally away, which keeps it off the very edge of a desert (24 reaches "
                        + "the template's corners). Palms per 10000 x 10000 blocks of vanilla terrain: radius 0 1.24, "
                        + "8 1.03, 12 0.91, 16 0.83, 24 0.66. A change takes effect at the next start and only for "
                        + "chunks generated from then on.")
                .translation("rotp_d4c.configuration.devilPalmFootprintRadius")
                .worldRestart()
                .defineInRange("footprintRadius", 8, 0, 512);
        PALM_AWAKEN_CHANCE = builder
                .comment("Chance that a player's first entry into a Devil's Palm awakens a Stand in him if he has "
                        + "none.")
                .translation("rotp_d4c.configuration.devilPalmAwakenChance")
                .defineInRange("awakenChance", 0.25D, 0.0D, 1.0D);
        PALM_RUMOR_MAP_CHANCE = builder
                .comment("Chance of a Desert Rumor Map in a desert pyramid chest. A change counts at once.")
                .translation("rotp_d4c.configuration.devilPalmRumorMapChance")
                .defineInRange("rumorMapChance", 0.04D, 0.0D, 1.0D);
        builder.pop();
        builder.comment("D4C's Love Train in manga mode (Steel Ball Run): with Ticket to Ride (rotp_ttr) loaded, Love "
                + "Train needs a vessel, a Ticket to Ride user close by, and the complete corpse held by the D4C user "
                + "or by the vessel; the corpse goes into the vessel, which slowly turns into the Corpse.")
                .push("loveTrain");
        LOVE_TRAIN_MANGA_MODE = builder
                .comment("On: manga mode whenever rotp_ttr is loaded. Off: Love Train only spends the user's complete "
                        + "corpse, as without Ticket to Ride.")
                .translation("rotp_d4c.configuration.loveTrainMangaMode")
                .define("mangaMode", true);
        LOVE_TRAIN_VESSEL_RADIUS = builder
                .comment("The vessel must be within this many blocks when the charge starts and through it. Beyond it "
                        + "during Love Train the D4C user is pulled toward the vessel.")
                .translation("rotp_d4c.configuration.loveTrainVesselRadius")
                .defineInRange("vesselRadius", 8.0D, 2.0D, 64.0D);
        LOVE_TRAIN_TETHER_BREAK_RADIUS = builder
                .comment("Beyond this many blocks from the vessel, or in another dimension, Love Train ends at once.")
                .translation("rotp_d4c.configuration.loveTrainTetherBreakRadius")
                .defineInRange("tetherBreakRadius", 16.0D, 2.0D, 128.0D);
        LOVE_TRAIN_TETHER_GRACE_TICKS = builder
                .comment("Love Train ends after this many ticks spent beyond the vessel radius without a break.")
                .translation("rotp_d4c.configuration.loveTrainTetherGraceTicks")
                .defineInRange("tetherGraceTicks", 100, 0, 1200);
        LOVE_TRAIN_TETHER_PULL = builder
                .comment("Speed in blocks per tick at which the vessel pulls the D4C user back, 0 for none.")
                .translation("rotp_d4c.configuration.loveTrainTetherPull")
                .defineInRange("tetherPull", 0.6D, 0.0D, 2.0D);
        LOVE_TRAIN_MUMMIFICATION_MINUTES = builder
                .comment("Minutes a vessel carries Love Train before mummification stages 1, 2, 3 and 4 (the last: "
                        + "unconscious, never lethal).")
                .translation("rotp_d4c.configuration.loveTrainMummificationMinutes")
                .defineList("mummificationMinutes", List.of(1, 3, 6, 10), () -> 1,
                        value -> value instanceof Integer minutes && minutes > 0 && minutes <= 600);
        LOVE_TRAIN_MUMMIFICATION_RECOVERY_RATES = builder
                .comment("Four positive recovery rates for stages 1 to 4, relative to the buildup rate. "
                        + "Stage 1's rate also applies below stage 1.")
                .translation("rotp_d4c.configuration.loveTrainMummificationRecoveryRates")
                .define("mummificationRecoveryRates", (Object) DEFAULT_RECOVERY_RATES, value -> value != null);
        builder.pop();
        SPEC = builder.build();
    }

    private D4CConfig() {}

    static boolean isDimensionId(Object value) {
        return value instanceof String text
                && text.indexOf(':') > 0
                && ResourceLocation.tryParse(text) != null;
    }

    /** The ticked ids as written; the default list where none is loaded. */
    public static List<String> parallelDimensions() {
        if (!SPEC.isLoaded()) {
            return List.of(OVERWORLD);
        }
        // raw, here and for the Palms: get() keeps a world-restart value from the first world until the game closes
        return List.copyOf(PARALLEL_DIMENSIONS.getRaw());
    }

    /** A value as configured; its default where no config is loaded (a client in a menu, a contract run). */
    public static <T> T get(Supplier<T> value, T fallback) {
        return SPEC.isLoaded() ? value.get() : fallback;
    }

    public static boolean corpseUniqueness() {
        return get(CORPSE_UNIQUENESS, true);
    }

    public static boolean corpseAttraction() {
        return get(CORPSE_ATTRACTION, true);
    }

    public static double corpseAttractionBonusPerPart() {
        return get(CORPSE_ATTRACTION_BONUS_PER_PART, 0.5D);
    }

    public static double corpseAttractionMaxMultiplier() {
        return get(CORPSE_ATTRACTION_MAX_MULTIPLIER, 5.0D);
    }

    public static int absorbTicks() {
        return get(CORPSE_ABSORB_TICKS, 20);
    }

    static boolean erosionOverridesKeepInventory() {
        return get(EROSION_OVERRIDES_KEEP_INVENTORY, false);
    }

    static boolean theWorldOverHeavenDropsParts() {
        return get(THE_WORLD_OVER_HEAVEN_DROPS_PARTS, false);
    }

    static int rescueCooldownTicks() {
        return get(CORPSE_RESCUE_COOLDOWN_TICKS, 30000);
    }

    public static int extractHoldTicks() {
        return get(CORPSE_EXTRACT_HOLD_TICKS, 40);
    }

    public static double extractRange() {
        return get(CORPSE_EXTRACT_RANGE, 4.0D);
    }

    public static float extractDamage() {
        return get(CORPSE_EXTRACT_DAMAGE, 4.0D).floatValue();
    }

    public static int extractCooldownTicks() {
        return get(CORPSE_EXTRACT_COOLDOWN_TICKS, 600);
    }

    public static int remainsTicks() {
        return get(CORPSE_REMAINS_TICKS, 1200);
    }

    public static int remainsDrawTicks() {
        return get(CORPSE_REMAINS_DRAW_TICKS, 40);
    }

    public static int guidanceIntervalTicks() {
        return get(CORPSE_GUIDANCE_INTERVAL_TICKS, 200);
    }

    public static int guidanceMinGapTicks() {
        return get(CORPSE_GUIDANCE_MIN_GAP_TICKS, 200);
    }

    public static int guidanceMaxGapTicks() {
        return get(CORPSE_GUIDANCE_MAX_GAP_TICKS, 1200);
    }

    public static int reservationLapseTicks() {
        return get(CORPSE_RESERVATION_LAPSE_TICKS, 168000);
    }

    public static double partAwakenChance() {
        return get(CORPSE_PART_AWAKEN_CHANCE, 0.2D);
    }

    public static double awakenHealthFraction() {
        return get(CORPSE_AWAKEN_HEALTH_FRACTION, 0.5D);
    }

    public static double sealRadius() {
        return get(CORPSE_SEAL_RADIUS, 16.0D);
    }

    public static int palmSpacingChunks() {
        return get(PALM_SPACING_CHUNKS::getRaw, 64);
    }

    public static int palmSeparationChunks() {
        return get(PALM_SEPARATION_CHUNKS::getRaw, 127);
    }

    public static int palmFootprintRadius() {
        return get(PALM_FOOTPRINT_RADIUS::getRaw, 8);
    }

    public static double palmAwakenChance() {
        return get(PALM_AWAKEN_CHANCE, 0.25D);
    }

    public static boolean loveTrainMangaMode() {
        return get(LOVE_TRAIN_MANGA_MODE, true);
    }

    public static double loveTrainVesselRadius() {
        return get(LOVE_TRAIN_VESSEL_RADIUS, 8.0D);
    }

    public static double loveTrainTetherBreakRadius() {
        return get(LOVE_TRAIN_TETHER_BREAK_RADIUS, 16.0D);
    }

    public static int loveTrainTetherGraceTicks() {
        return get(LOVE_TRAIN_TETHER_GRACE_TICKS, 100);
    }

    public static double loveTrainTetherPull() {
        return get(LOVE_TRAIN_TETHER_PULL, 0.6D);
    }

    static void validateRecoveryConfig(ModConfigEvent event) {
        if (event.getConfig().getSpec() == SPEC) {
            mummificationRecoveryRate(1);
        }
    }

    static double mummificationRecoveryRate(int stage) {
        int index = Math.max(0, stage - 1);
        Object configured = get(LOVE_TRAIN_MUMMIFICATION_RECOVERY_RATES, DEFAULT_RECOVERY_RATES);
        // Validate as a unit so a malformed element replaces the whole list with the defaults.
        if (configured instanceof List<?> rates && rates.size() == DEFAULT_RECOVERY_RATES.size()
                && rates.stream().allMatch(D4CConfig::isRecoveryRate)) {
            INVALID_RECOVERY_WARNED.set(false);
            return ((Number) rates.get(index)).doubleValue();
        }
        if (INVALID_RECOVERY_WARNED.compareAndSet(false, true)) {
            LOGGER.warn("Invalid loveTrain.mummificationRecoveryRates, using {}.", DEFAULT_RECOVERY_RATES);
        }
        return DEFAULT_RECOVERY_RATES.get(index);
    }

    private static boolean isRecoveryRate(Object value) {
        return value instanceof Number number && number.doubleValue() > 0.0D
                && Double.isFinite(number.doubleValue());
    }

    /** Ticks of exposure at which stages 1 to 4 begin, rising; the default 1, 3, 6, 10 minutes where a value is bad. */
    public static int[] mummificationStageTicks() {
        List<? extends Integer> minutes = get(LOVE_TRAIN_MUMMIFICATION_MINUTES, List.of(1, 3, 6, 10));
        int[] ticks = new int[4];
        int previous = 0;
        for (int stage = 0; stage < 4; stage++) {
            int value = stage < minutes.size() ? minutes.get(stage) * 1200 : 0;
            if (value <= previous) {
                return new int[] {1200, 3600, 7200, 12000};
            }
            ticks[stage] = value;
            previous = value;
        }
        return ticks;
    }
}
