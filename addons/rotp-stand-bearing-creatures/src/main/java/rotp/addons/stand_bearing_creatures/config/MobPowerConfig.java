package rotp.addons.stand_bearing_creatures.config;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.Set;

import rotp.core.config.editor.ConfigChoices;

import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.config.ModConfigEvent;
import net.neoforged.neoforge.common.ModConfigSpec;
import rotp.addons.stand_bearing_creatures.MobsWithPowersAddon;
import rotp.addons.stand_bearing_creatures.util.MobStandTiers;

@EventBusSubscriber(modid = MobsWithPowersAddon.MOD_ID, bus = EventBusSubscriber.Bus.MOD)
public final class MobPowerConfig {
    private static final Set<String> UNCHECKED_BY_DEFAULT = Set.of(
            "jojo_ripples:star_platinum",
            "jojo_ripples:the_world",
            "rotp_theworld:the_world",
            "rotp_ova_addon:the_world_ova",
            "rotp_shadowtheworld:shadowtheworld",
            "rotp_mandom:mandom",
            "rotp_twoh:the_world_over_heaven",
            "rotp_mih:made_in_heaven",
            "geraddon:ger_stand",
            "rotp_ctr:catch_the_rainbow");

    public static final ModConfigSpec SPEC;

    public static final ModConfigSpec.DoubleValue
            PERCENTAGE_CHANCE_TO_GETTING_A_STAND_FOR_MOB;
    public static final ModConfigSpec.DoubleValue ARROW_AWAKENING_CHANCE;
    public static final ModConfigSpec.BooleanValue USE_ENTITY_WHITELIST;
    public static final ModConfigSpec.ConfigValue<List<? extends String>>
            ENTITY_LIST;
    public static final ModConfigSpec.ConfigValue<List<? extends String>>
            ALLOWED_STANDS_FOR_MOBS;
    public static final ModConfigSpec.ConfigValue<List<? extends String>>
            BLOCKED_STANDS_FOR_MOBS;
    public static final ModConfigSpec.ConfigValue<List<? extends String>>
            BLOCKED_STAND_ACTIONS_FOR_MOBS;
    public static final ModConfigSpec.ConfigValue<List<? extends String>>
            LONG_RANGE_STANDS;
    public static final ModConfigSpec.BooleanValue USE_ADDON_STANDS;
    public static final ModConfigSpec.BooleanValue SMALL_ANARCHY_WITH_STANDS;
    public static final ModConfigSpec.BooleanValue
            DROP_STAND_DISC_FROM_MOBS;
    public static final ModConfigSpec.BooleanValue SPAWN_BOY_2_MAN;
    public static final ModConfigSpec.BooleanValue USE_WIP_COMBO_SYSTEM;
    public static final ModConfigSpec.BooleanValue
            REQUIRE_STAND_ADVANCEMENT_TO_SPAWN_MOBS_WITH_POWERS;
    public static final ModConfigSpec.DoubleValue COMMON_STAND_WEIGHT;
    public static final ModConfigSpec.DoubleValue UNCOMMON_STAND_WEIGHT;
    public static final ModConfigSpec.DoubleValue RARE_STAND_WEIGHT;
    public static final ModConfigSpec.DoubleValue VERY_RARE_STAND_WEIGHT;
    public static final ModConfigSpec.DoubleValue KILLED_STAND_WEIGHT_MULTIPLIER;
    public static final ModConfigSpec.BooleanValue NATURAL_STANDS_APPEAR_ONCE;
    public static final ModConfigSpec.ConfigValue<String> DEFAULT_STAND_TIER;
    public static final ModConfigSpec.ConfigValue<List<? extends String>>
            STAND_TIER_OVERRIDES;

    static {
        ModConfigSpec.Builder builder = new ModConfigSpec.Builder();
        builder.push("Settings");

        // DoubleValue reads Number, including whole percentages from the original TOML keys.
        PERCENTAGE_CHANCE_TO_GETTING_A_STAND_FOR_MOB = builder
                .comment("Percent chance on the first eligible join, in steps of 0.01%.")
                .defineInRange("percentageChanceToGettingAStandForMob", 5.0D, 0.0D, 100.0D);
        ARROW_AWAKENING_CHANCE = builder
                .comment("Base Arrow chance in steps of 0.01%. Set -1 to copy the wild chance on load.")
                .defineInRange("arrowAwakeningChance", -1.0D, -1.0D, 100.0D);
        USE_ENTITY_WHITELIST = builder
                .comment("False treats entityList as a blacklist; true treats it as a whitelist.")
                .define("useEntityWhitelist", false);
        ENTITY_LIST = stringList(
                builder,
                "entityList",
                List.of(
                        "rotp_harvest:harvest",
                        "rotp_zbc:bad_soldier",
                        "rotp_zbc:bad_tank",
                        "rotp_zbc:bad_helicopter",
                        "rotp_pj:pearljam",
                        "rotp_zkq:sheer_heart",
                        "rotp_stfn:player_arm",
                        "rotp_stfn:player_leg",
                        "rotp_stfn:player_head"));
        ALLOWED_STANDS_FOR_MOBS = builder
                .comment("Registered Stand IDs that mobs may receive. Maid in Heaven maids ignore this list.")
                .defineListAllowEmpty("allowedStandsForMobs", MobPowerConfig::defaultStands,
                        () -> "", value -> value instanceof String);
        BLOCKED_STANDS_FOR_MOBS = stringList(
                builder,
                "blockedStandsForMobs",
                List.of(
                        "rotp_wr:weather_report",
                        "rotp_lovers:lovers"));
        BLOCKED_STAND_ACTIONS_FOR_MOBS = stringList(
                builder,
                "blockedStandActions",
                List.of(
                        "rotp_harvest:search",
                        "go_to_this_place",
                        "set_target",
                        "forget_target",
                        "rotp_zbc:set_target",
                        "rotp_harvest:stay_with",
                        "carry_up"));
        LONG_RANGE_STANDS = stringList(
                builder,
                "longRangeStands",
                List.of(
                        "rotp_harvest:harvest_stand",
                        "rotp_zbc:bad_company",
                        "rotp_zgd:green_day"));
        USE_ADDON_STANDS = builder
                .define("useAddonStands", true);
        COMMON_STAND_WEIGHT = builder
                .comment("Weight of a COMMON Stand (a minor character's) in a mob's Stand roll.")
                .defineInRange("commonStandWeight", 10.0D, 0.0D, 1000.0D);
        UNCOMMON_STAND_WEIGHT = builder
                .comment("Weight of an UNCOMMON Stand (a notable side character's or a mid-tier villain's).")
                .defineInRange("uncommonStandWeight", 5.0D, 0.0D, 1000.0D);
        RARE_STAND_WEIGHT = builder
                .comment("Weight of a RARE Stand (the protagonist groups' and the main villains').")
                .defineInRange("rareStandWeight", 2.0D, 0.0D, 1000.0D);
        VERY_RARE_STAND_WEIGHT = builder
                .comment("Weight of a VERY RARE Stand, such as King Crimson.")
                .defineInRange("veryRareStandWeight", 0.5D, 0.0D, 1000.0D);
        KILLED_STAND_WEIGHT_MULTIPLIER = builder
                .comment("Scale a mob Stand's roll weight once a player kills a mob holding it. Zero excludes it.")
                .defineInRange("killedStandWeightMultiplier", 0.25D, 0.0D, 1.0D);
        NATURAL_STANDS_APPEAR_ONCE = builder
                .comment("A Stand a wild mob has been given by nature is given to no other wild mob of that world.")
                .define("naturalStandsAppearOnce", true);
        DEFAULT_STAND_TIER = builder
                .comment("Tier used when the mob Stand pool has no entry: common, uncommon, rare, very_rare or out.")
                .define("defaultStandTier", "uncommon",
                        value -> value instanceof String text
                                && MobStandTiers.Tier.parse(text) != null);
        STAND_TIER_OVERRIDES = builder
                .comment("One \"namespace:path=tier\" entry per Stand to change its tier in the mob pool,",
                        "or \"namespace:path=weight\" to give it a weight of its own from 0 to 1000 (0 keeps it out).")
                .defineListAllowEmpty(
                        "standTierOverrides",
                        List.of(),
                        () -> "",
                        MobStandTiers::isOverrideEntry);
        SMALL_ANARCHY_WITH_STANDS = builder
                .comment(
                        "Allows Stand entities to receive Stand and player-power "
                                + "attachments for Debug Stand nested-power actions. "
                                + "This never adds mob goals or spawn rolls.")
                .define("smallAnarchyWithStands", false);
        DROP_STAND_DISC_FROM_MOBS = builder
                .define("dropStandDiscFromMobs", false);
        SPAWN_BOY_2_MAN = builder
                .define("spawnBoy2Man", false);
        USE_WIP_COMBO_SYSTEM = builder
                .define("useWIPComboSystem", true);
        REQUIRE_STAND_ADVANCEMENT_TO_SPAWN_MOBS_WITH_POWERS = builder
                .define(
                        "requireStandAdvancementToSpawnMobsWithPowers",
                        true);

        builder.pop();
        SPEC = builder.build();
    }

    static List<String> defaultStands() {
        return MobStandChecklist.ids().filter(id -> !UNCHECKED_BY_DEFAULT.contains(id)).sorted().toList();
    }

    @SubscribeEvent
    public static void onConfigLoad(ModConfigEvent.Loading event) {
        if (event.getConfig().getSpec() != SPEC) {
            return;
        }
        // Registration reads the default list. COMMON loads after every add-on has registered its Stands.
        ConfigChoices.register(ALLOWED_STANDS_FOR_MOBS, MobStandChecklist::choices);
        normalizeChances();
    }

    @SubscribeEvent
    public static void onConfigReload(ModConfigEvent.Reloading event) {
        if (event.getConfig().getSpec() == SPEC) {
            normalizeChances();
        }
    }

    private static void normalizeChances() {
        double wild = PERCENTAGE_CHANCE_TO_GETTING_A_STAND_FOR_MOB.getRaw();
        double arrow = ARROW_AWAKENING_CHANCE.getRaw();
        double roundedWild = hundredths(wild);
        double roundedArrow = arrow == -1.0D ? roundedWild : hundredths(Math.max(0.0D, arrow));
        if (wild != roundedWild || arrow != roundedArrow) {
            PERCENTAGE_CHANCE_TO_GETTING_A_STAND_FOR_MOB.set(roundedWild);
            ARROW_AWAKENING_CHANCE.set(roundedArrow);
            SPEC.save();
        }
    }

    private static double hundredths(double percent) {
        return BigDecimal.valueOf(percent).setScale(2, RoundingMode.HALF_UP).doubleValue();
    }

    public static double arrowAwakeningChance() {
        double chance = ARROW_AWAKENING_CHANCE.getAsDouble();
        return chance == -1.0D ? PERCENTAGE_CHANCE_TO_GETTING_A_STAND_FOR_MOB.getAsDouble() : chance;
    }

    private static ModConfigSpec.ConfigValue<List<? extends String>> stringList(
            ModConfigSpec.Builder builder,
            String key,
            List<String> defaults) {
        return builder.defineListAllowEmpty(
                key,
                defaults,
                () -> "",
                value -> value instanceof String);
    }

    private MobPowerConfig() {}
}
