package rotp.addons.twoh;

import java.util.List;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;

import rotp.addons.twoh.fx.WhirlwindFxOptions;
import java.util.Set;
import java.util.stream.Collectors;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.GameRules.Category;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.event.config.ModConfigEvent;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.server.ServerLifecycleHooks;
import rotp.addons.twoh.api.EraseProbe;
import rotp.addons.twoh.overwrite.rewind.TwohRewindJournal;
import rotp.addons.twoh.realm.RealmEvolution;
import rotp.addons.twoh.worldrules.TwohWorldRules;
import rotp.addons.twoh.worldrules.TwohWorldRules.Policy;
import rotp.addons.twoh.worldrules.WorldRuleCatalog;
import rotp.addons.twoh.worldrules.WorldRuleGameRuleIndex;

@EventBusSubscriber(modid = "rotp_twoh", bus = EventBusSubscriber.Bus.MOD)
public final class TwohConfig {
    public static final int UNLIMITED = -1;
    /** The server file's own note which old defaults were replaced in it: no setting, so no screen shows it and it has no words. */
    public static final String RULE_LIMITS_NOTE = "worldRuleLimitsVersion";
    public static final ModConfigSpec COMMON;
    public static final ModConfigSpec SERVER;

    public static final ModConfigSpec.BooleanValue CRAFTABLE_DIARY;
    public static final ModConfigSpec.BooleanValue ANNOUNCE_ASCENSION;
    public static final ModConfigSpec.BooleanValue ALLOW_PLAYER_ERASE;
    public static final ModConfigSpec.BooleanValue THE_WORLD_ONLY_THROUGH_SHADOW;
    public static final ModConfigSpec.IntValue SOUL_PASSIVE_INTERVAL_SECONDS;
    public static final ModConfigSpec.DoubleValue SOUL_GAIN_MULTIPLIER;
    public static final ModConfigSpec.DoubleValue SOUL_COST_MULTIPLIER;
    public static final ModConfigSpec.BooleanValue FALL_RESCUE;
    public static final ModConfigSpec.IntValue TIME_STOP_OVERTIME_BASE;
    public static final ModConfigSpec.IntValue TIME_STOP_OVERTIME_DOUBLING_SECONDS;

    public static final ModConfigSpec.BooleanValue ENABLE_THE_WORLD_OVER_HEAVEN;
    public static final ModConfigSpec.BooleanValue DISABLED_KEEPS_ENFORCING;
    public static final ModConfigSpec.BooleanValue PLAYER_FISTS_MARK;
    public static final ModConfigSpec.BooleanValue ALLOW_HARDCORE_REVIVE;
    public static final ModConfigSpec.BooleanValue ALLOW_BOSS_REVIVE;
    public static final ModConfigSpec.BooleanValue REVIVE_FOLLOWERS;
    public static final ModConfigSpec.BooleanValue ALLOW_BOSS_ERASE;
    public static final ModConfigSpec.BooleanValue ALLOW_BOSS_COMMANDS;
    public static final ModConfigSpec.BooleanValue ALLOW_BOSS_ALLIES;
    public static final ModConfigSpec.BooleanValue OVERWRITE_HOSTILE_ON_PLAYERS;
    public static final ModConfigSpec.BooleanValue OVERWRITE_ENDS_ON_DEATH;
    public static final ModConfigSpec.BooleanValue AURA_ARMOR_BLOCK_STAND_DAMAGE;
    public static final ModConfigSpec.BooleanValue OVERWRITE_LOG;
    public static final ModConfigSpec.IntValue ASCENSION_SOULS;
    public static final ModConfigSpec.IntValue ASCENSION_FRIEND_RANGE;
    public static final ModConfigSpec.IntValue ASCENSION_HOLD_TICKS;
    public static final ModConfigSpec.ConfigValue<List<? extends String>> ASCENSION_ADVANCEMENTS;
    public static final ModConfigSpec.BooleanValue ASCENSION_NEEDS_PLACE;
    public static final ModConfigSpec.IntValue HEAVEN_PLACE_X;
    public static final ModConfigSpec.IntValue HEAVEN_PLACE_Z;
    public static final ModConfigSpec.IntValue HEAVEN_PLACE_RADIUS;
    public static final ModConfigSpec.ConfigValue<String> HEAVEN_PLACE_DIMENSION;
    public static final ModConfigSpec.BooleanValue ASCENSION_NEEDS_NEW_MOON;
    public static final ModConfigSpec.IntValue SOUL_FLOOR_MONSTER;
    public static final ModConfigSpec.IntValue SOUL_FLOOR_PLAYER;
    public static final ModConfigSpec.IntValue SOUL_FLOOR_STAND_USER;
    public static final ModConfigSpec.IntValue SOUL_FLOOR_BOSS;
    public static final ModConfigSpec.ConfigValue<Integer> MAX_ENTITY_MARKS;
    public static final ModConfigSpec.IntValue REWIND_JOURNAL_MAX_ENTRIES;
    public static final ModConfigSpec.DoubleValue OVERWRITE_OBJECT_REACH;
    public static final ModConfigSpec.BooleanValue ALLOW_BLACK_HOLE;
    public static final ModConfigSpec.IntValue BLACK_HOLE_OPEN_SOULS;
    public static final ModConfigSpec.IntValue BLACK_HOLE_SOULS_PER_SECOND;
    public static final ModConfigSpec.IntValue BLACK_HOLE_MAX_SECONDS;
    public static final ModConfigSpec.DoubleValue BLACK_HOLE_RANGE;
    public static final ModConfigSpec.DoubleValue BLACK_HOLE_PULL_RADIUS;
    public static final ModConfigSpec.DoubleValue BLACK_HOLE_CORE_RADIUS;
    public static final ModConfigSpec.DoubleValue BLACK_HOLE_DAMAGE;
    public static final ModConfigSpec.BooleanValue BLACK_HOLE_BREAKS_BLOCKS;
    public static final ModConfigSpec.IntValue BLACK_HOLE_TERRAIN_BLOCKS_PER_SECOND;
    public static final ModConfigSpec.DoubleValue BLACK_HOLE_TERRAIN_RADIUS;
    public static final ModConfigSpec.BooleanValue BLACK_HOLE_SWALLOWS_PLAYER_ITEMS;
    public static final ModConfigSpec.BooleanValue ALLOW_BLOCK_OVERWRITE;
    public static final ModConfigSpec.IntValue MAX_BLOCKS_PER_OVERWRITE;
    public static final ModConfigSpec.IntValue MAX_CREATED_ENTITIES_PER_AUTHOR;
    public static final ModConfigSpec.DoubleValue COST_MULTIPLIER_BLOCK;
    public static final ModConfigSpec.BooleanValue BARRAGE_ERASES_PROJECTILES;
    public static final ModConfigSpec.IntValue FIST_ERASE_MAX_SECONDS;
    public static final ModConfigSpec.BooleanValue ALLOW_FORM_CHANGE;
    public static final ModConfigSpec.IntValue FORM_MAX_SECONDS;
    public static final ModConfigSpec.DoubleValue ITEM_CREATION_UNIT;
    public static final ModConfigSpec.BooleanValue ALLOW_ITEM_OVERWRITE;
    public static final ModConfigSpec.BooleanValue ALLOW_ENCHANT_OVERWRITE;
    public static final ModConfigSpec.IntValue ENCHANT_OVERWRITE_MAX_LEVEL;
    public static final ModConfigSpec.IntValue ITEM_EFFECT_MAX_SECONDS;
    public static final ModConfigSpec.DoubleValue LASTING_ITEM_EFFECT_FACTOR;
    public static final ModConfigSpec.IntValue ITEM_EFFECT_MAX_LEVEL;
    public static final ModConfigSpec.IntValue ITEM_EFFECT_MAX_PER_ITEM;
    public static final ModConfigSpec.IntValue ITEM_AURA_MAX_ACTIVE;
    public static final ModConfigSpec.IntValue ITEM_EXTRA_DURABILITY_MAX_FACTOR;
    public static final ModConfigSpec.BooleanValue ALLOW_NEVER_CONSUMED;
    public static final ModConfigSpec.BooleanValue ALLOW_PROJECTILE_OVERWRITE;
    public static final ModConfigSpec.BooleanValue ALLOW_STAND_OVERWRITE;
    public static final ModConfigSpec.BooleanValue ALLOW_WORLD_EFFECT_OVERWRITE;
    public static final ModConfigSpec.BooleanValue RESPECT_LAND_PROTECTION;
    public static final ModConfigSpec.EnumValue<EraseProbe.Mode> ERASE_PROTECTION_PROBE;
    public static final ModConfigSpec.IntValue MAX_DEAD_RECORDS;
    public static final ModConfigSpec.IntValue MAX_FOLLOWER_SNAPSHOTS;
    public static final ModConfigSpec.IntValue MAX_PLAYER_SNAPSHOTS;
    public static final ModConfigSpec.ConfigValue<Integer> MAX_OVERWRITES_PER_TARGET;
    public static final ModConfigSpec.ConfigValue<Integer> MAX_OVERWRITES_PER_AUTHOR;
    public static final ModConfigSpec.IntValue PLAYER_STATE_AUTO_END_SECONDS;
    public static final ModConfigSpec.IntValue TIME_STOP_TICKS;
    public static final ModConfigSpec.IntValue TIME_STOP_TICKS_ENHANCED;
    public static final ModConfigSpec.IntValue TIME_STOP_OVERTIME_MAX_SECONDS;
    public static final ModConfigSpec.BooleanValue TRUE_TIME_STOP;
    public static final ModConfigSpec.BooleanValue TIME_IMMUNITY;
    public static final ModConfigSpec.BooleanValue CONTACT_NEGATION;
    public static final ModConfigSpec.BooleanValue STAND_EFFECT_IMMUNITY;
    private static final List<ModConfigSpec.ConfigValue<Integer>> MARK_DURATIONS;
    public static final ModConfigSpec.DoubleValue MARK_OVERWRITE_MAX_DISTANCE;
    public static final ModConfigSpec.DoubleValue PLAYER_HARM_CAP_FRACTION;
    public static final ModConfigSpec.DoubleValue RESTORE_OWN_FACTOR;
    public static final ModConfigSpec.DoubleValue COST_MULTIPLIER_LIVING;
    public static final ModConfigSpec.DoubleValue AURA_ARMOR_REDUCTION;
    public static final ModConfigSpec.DoubleValue AURA_ARMOR_BLOCK_THRESHOLD;
    public static final ModConfigSpec.DoubleValue REALM_SOUL_COST_FACTOR;
    public static final ModConfigSpec.IntValue REALM_SECONDS;
    public static final ModConfigSpec.IntValue REALM_CAST_SOULS;
    public static final ModConfigSpec.IntValue REALM_OVERTIME_BASE;
    public static final ModConfigSpec.IntValue REALM_OVERTIME_DOUBLING_SECONDS;
    public static final ModConfigSpec.IntValue REALM_OVERTIME_MAX_SECONDS;
    public static final ModConfigSpec.IntValue REALM_MAX_PULLED;
    public static final ModConfigSpec.BooleanValue REALM_ALLOW_PLAYERS;
    public static final ModConfigSpec.BooleanValue REALM_HOME_FIELD;
    public static final ModConfigSpec.DoubleValue REALM_SOUL_REGEN_FACTOR;
    public static final ModConfigSpec.DoubleValue REALM_SOUL_REGEN_CORPSE_BASE;
    public static final ModConfigSpec.IntValue REALM_COOLDOWN_FACTOR;
    public static final ModConfigSpec.DoubleValue REALM_REMOTE_SPEED_FACTOR;
    public static final ModConfigSpec.BooleanValue REALM_INFINITE_STAMINA;
    public static final ModConfigSpec.BooleanValue REALM_UNBOUND_RANGE;
    public static final ModConfigSpec.BooleanValue REALM_INSTANT_STEP;
    public static final ModConfigSpec.DoubleValue REALM_AURA_ARMOR_REDUCTION;
    public static final ModConfigSpec.BooleanValue REALM_AURA_ARMOR_BLOCK_STAND_DAMAGE;
    public static final ModConfigSpec.IntValue REALM_RADIUS_BASE;
    public static final ModConfigSpec.IntValue REALM_RADIUS_PER_CORPSE_PART;
    public static final ModConfigSpec.IntValue REALM_RADIUS_MIN;
    public static final ModConfigSpec.IntValue REALM_COPY_RADIUS;
    public static final ModConfigSpec.IntValue REALM_COPY_DEPTH;
    public static final ModConfigSpec.IntValue REALM_COPY_HEIGHT;
    public static final ModConfigSpec.IntValue REALM_COPY_BLOCKS_PER_TICK;
    public static final ModConfigSpec.DoubleValue REALM_COPY_MILLIS_PER_TICK;
    public static final ModConfigSpec.ConfigValue<List<? extends String>> DISABLED_OPERATIONS;
    public static final ModConfigSpec.ConfigValue<List<? extends String>> DISABLED_OPERATIONS_ON_PLAYERS;
    public static final ModConfigSpec.ConfigValue<List<? extends String>> WHITESNAKE_PATH_STANDS;
    public static final ModConfigSpec.BooleanValue DIARY_PROGRESS_VOICE;
    public static final ModConfigSpec.BooleanValue CORPSE_EMPOWERMENT;
    public static final ModConfigSpec.BooleanValue CORPSE_UNLOCKS;
    public static final ModConfigSpec.ConfigValue<List<? extends Integer>> TIME_FLOW_AREA_RADIUS_BY_CORPSE_PARTS;
    public static final ModConfigSpec.DoubleValue TIME_FLOW_MAX_ACCELERATION;
    public static final ModConfigSpec.DoubleValue MORPH_BOSS_MAX_HEALTH;
    public static final ModConfigSpec.BooleanValue WIND_PRESSURE;
    public static final ModConfigSpec.BooleanValue MELEE_POISON;
    public static final ModConfigSpec.DoubleValue CORPSE_POWER_SCALE;
    public static final ModConfigSpec.IntValue FULL_POWER_PARTS;
    public static final ModConfigSpec.IntValue EROSION_INTERVAL_TICKS;
    public static final ModConfigSpec.ConfigValue<List<? extends Number>> EROSION_DAMAGE_PERCENTS;
    public static final ModConfigSpec.ConfigValue<List<? extends Integer>> EROSION_TIER_PARTS;
    public static final ModConfigSpec.IntValue DARK_FOG_EFFECT_SECONDS;
    public static final ModConfigSpec.IntValue DARK_FOG_LEVEL_TWO_PARTS;
    public static final ModConfigSpec.DoubleValue ANNIHILATION_SECONDS;
    public static final ModConfigSpec.DoubleValue EXECUTE_THRESHOLD_PERCENT;
    public static final ModConfigSpec.IntValue EXECUTION_VOICE_COOLDOWN_SECONDS;
    public static final ModConfigSpec.BooleanValue EXECUTE_PLAYERS;
    public static final ModConfigSpec.BooleanValue EXECUTE_BOSSES;
    public static final ModConfigSpec.IntValue ARMAMENT_SECONDS;
    public static final ModConfigSpec.IntValue HEAVEN_PEERLESS_COOLDOWN_SECONDS;
    public static final ModConfigSpec.IntValue ARMAMENT_BOLTS_PER_SECOND;
    public static final ModConfigSpec.IntValue ARMAMENT_TORNADO_INTERVAL_TICKS;
    public static final ModConfigSpec.DoubleValue ARMAMENT_TORNADO_RADIUS;
    public static final ModConfigSpec.IntValue ARMAMENT_TORNADO_TICKS;
    public static final ModConfigSpec.IntValue LIGHTNING_MAX_HITS_PER_TARGET;
    public static final ModConfigSpec.IntValue ARMAMENT_RIGHT_ARM_BOLTS_PER_SECOND;
    public static final ModConfigSpec.DoubleValue ARMAMENT_RIGHT_ARM_TORNADO_RADIUS;
    public static final ModConfigSpec.IntValue ARMAMENT_RIGHT_ARM_TORNADO_TICKS;
    public static final ModConfigSpec.DoubleValue GRAB_BLINK_RANGE;
    public static final ModConfigSpec.IntValue GRAB_BLINK_OUT_TICKS;
    public static final ModConfigSpec.IntValue GRAB_BLINK_BACK_TICKS;
    public static final ModConfigSpec.IntValue GRAB_BLINK_EXTRA_COOLDOWN_TICKS;
    public static final ModConfigSpec.DoubleValue GRAB_BLINK_LEGS_RANGE;
    public static final ModConfigSpec.ConfigValue<List<? extends String>> OVERWRITE_BLOCKED_DIMENSIONS;

    public static final ModConfigSpec.BooleanValue ALLOW_WORLD_RULES;
    public static final ModConfigSpec.IntValue WORLD_RULE_MAX_RADIUS;
    public static final ModConfigSpec.EnumValue<Policy> DIMENSION_RULES;
    public static final ModConfigSpec.EnumValue<Policy> UNIVERSE_RULES;
    public static final ModConfigSpec.EnumValue<Policy> INSCRIBED_RULES;
    public static final ModConfigSpec.ConfigValue<List<? extends String>> WORLD_RULE_BLOCKED_DIMENSIONS;
    public static final ModConfigSpec.IntValue MAX_WORLD_RULES_PER_USER;
    public static final ModConfigSpec.IntValue MAX_WORLD_RULES_PER_DIMENSION;
    public static final ModConfigSpec.IntValue MAX_UNIVERSE_RULES;
    private static final ModConfigSpec.LongValue WORLD_RULE_LIMITS_VERSION;
    public static final ModConfigSpec.EnumValue<Policy> GAMERULE_RULES;
    private static final ModConfigSpec.ConfigValue<List<? extends String>> GAMERULE_EXCLUDE;
    private static final ModConfigSpec.ConfigValue<List<? extends String>> GAMERULE_ADMIN_ALLOW;
    private static final ModConfigSpec.ConfigValue<List<? extends String>> GAMERULE_INTEGER_BOUNDS;
    private static final ModConfigSpec.ConfigValue<List<? extends String>> GAMERULE_SOURCE_OVERRIDES;
    private static final Map<Category, ModConfigSpec.DoubleValue> GAMERULE_BASE_COSTS;

    static {
        var common = new ModConfigSpec.Builder();
        CRAFTABLE_DIARY = common.define("craftableDiary", true);
        COMMON = common.build();

        var server = new ModConfigSpec.Builder();
        ANNOUNCE_ASCENSION = server.define("announceAscension", false);
        ALLOW_PLAYER_ERASE = server.define("allowPlayerErase", true);
        THE_WORLD_ONLY_THROUGH_SHADOW = server.define("theWorldOnlyThroughShadow", true);
        SOUL_PASSIVE_INTERVAL_SECONDS = server.defineInRange("soulPassiveIntervalSeconds", 10, 1, Integer.MAX_VALUE);
        SOUL_GAIN_MULTIPLIER = server.defineInRange("soulGainMultiplier", 1.0, 0.0, Double.MAX_VALUE);
        SOUL_COST_MULTIPLIER = server.defineInRange("soulCostMultiplier", 1.0, 0.0, Double.MAX_VALUE);
        FALL_RESCUE = server.define("fallRescue", true);
        TIME_STOP_OVERTIME_BASE = server.defineInRange("timeStopOvertimeBase", 2, 1, Integer.MAX_VALUE);
        TIME_STOP_OVERTIME_DOUBLING_SECONDS = server.comment("Seconds before adding one base price to the overtime rate.")
                .defineInRange("timeStopOvertimeDoublingSeconds", 5, 1, Integer.MAX_VALUE);
        ENABLE_THE_WORLD_OVER_HEAVEN = server.define("enableTheWorldOverHeaven", true);
        DISABLED_KEEPS_ENFORCING = server.define("disabledKeepsEnforcing", true);
        PLAYER_FISTS_MARK = server.define("playerFistsMark", true);
        ALLOW_HARDCORE_REVIVE = server.define("allowHardcoreRevive", true);
        ALLOW_BOSS_REVIVE = server.define("allowBossRevive", true);
        REVIVE_FOLLOWERS = server.define("reviveFollowers", true);
        ALLOW_BOSS_ERASE = server.define("allowBossErase", true);
        ALLOW_BOSS_COMMANDS = server.comment("Bosses can be calmed, ordered and given their own time.")
                .define("allowBossCommands", true);
        ALLOW_BOSS_ALLIES = server.comment("Bosses can become allies: by an overwrite, by Over Heaven and by a revival.")
                .define("allowBossAllies", true);
        OVERWRITE_HOSTILE_ON_PLAYERS = server.define("overwriteHostileOnPlayers", true);
        OVERWRITE_ENDS_ON_DEATH = server.define("overwriteEndsOnDeath", false);
        AURA_ARMOR_BLOCK_STAND_DAMAGE = server.define("auraArmorBlockStandDamage", false);
        OVERWRITE_LOG = server.define("overwriteLog", true);
        ASCENSION_SOULS = server.defineInRange("ascensionSouls", 5000, 0, Integer.MAX_VALUE);
        ASCENSION_FRIEND_RANGE = server.defineInRange("ascensionFriendRange",
                TwohAscensionRequirements.DEFAULT_FRIEND_RANGE, 1, 256);
        ASCENSION_HOLD_TICKS = server.defineInRange("ascensionHoldTicks",
                TwohAscensionRequirements.DEFAULT_HOLD_TICKS, 1, 72_000);
        ASCENSION_ADVANCEMENTS = server.defineListAllowEmpty("ascensionAdvancements",
                TwohAscensionRequirements.DEFAULT_ADVANCEMENTS, TwohAscensionRequirements::isAdvancementId);
        ASCENSION_NEEDS_PLACE = server.define("ascensionNeedsPlace", true);
        HEAVEN_PLACE_X = server.defineInRange("heavenPlaceX", -8036, Integer.MIN_VALUE, Integer.MAX_VALUE);
        HEAVEN_PLACE_Z = server.defineInRange("heavenPlaceZ", -2824, Integer.MIN_VALUE, Integer.MAX_VALUE);
        HEAVEN_PLACE_RADIUS = server.defineInRange("heavenPlaceRadius", 32, 1, 256);
        HEAVEN_PLACE_DIMENSION = server.define("heavenPlaceDimension", "minecraft:overworld",
                value -> value instanceof String id && ResourceLocation.tryParse(id) != null);
        ASCENSION_NEEDS_NEW_MOON = server.define("ascensionNeedsNewMoon", true);
        SOUL_FLOOR_MONSTER = server.defineInRange("soulFloorMonster", 12, 0, Integer.MAX_VALUE);
        SOUL_FLOOR_PLAYER = server.defineInRange("soulFloorPlayer", 30, 0, Integer.MAX_VALUE);
        SOUL_FLOOR_STAND_USER = server.defineInRange("soulFloorStandUser", 200, 0, Integer.MAX_VALUE);
        SOUL_FLOOR_BOSS = server.defineInRange("soulFloorBoss", 500, 0, Integer.MAX_VALUE);
        MAX_ENTITY_MARKS = listLimit(server, "maxEntityMarks");
        MARK_DURATIONS = List.of(
                server.define("markDuration0Seconds", 30, TwohConfig::markSeconds),
                server.define("markDuration1Seconds", 60, TwohConfig::markSeconds),
                server.define("markDuration2Seconds", 120, TwohConfig::markSeconds),
                server.define("markDuration3Seconds", 240, TwohConfig::markSeconds),
                server.define("markDuration4Seconds", 480, TwohConfig::markSeconds),
                server.define("markDuration5Seconds", 960, TwohConfig::markSeconds),
                server.define("markDuration6Seconds", 1920, TwohConfig::markSeconds),
                server.define("markDuration7Seconds", 3840, TwohConfig::markSeconds),
                server.define("markDuration8Seconds", 7680, TwohConfig::markSeconds),
                server.define("markDuration9Seconds", 15360, TwohConfig::markSeconds),
                server.define("markDuration10Seconds", 30720, TwohConfig::markSeconds),
                server.define("markDuration11Seconds", UNLIMITED, TwohConfig::markSeconds));
        REWIND_JOURNAL_MAX_ENTRIES = server.defineInRange("rewindJournalMaxEntries",
                TwohRewindJournal.DEFAULT_MAX_ENTRIES, 1, Integer.MAX_VALUE);
        OVERWRITE_OBJECT_REACH = server.defineInRange("overwriteObjectReach", 4.5, 0.0, 32.0);
        ALLOW_BLACK_HOLE = server.define("allowBlackHole", true);
        BLACK_HOLE_OPEN_SOULS = server.defineInRange("blackHoleOpenSouls", 130, 0, Integer.MAX_VALUE);
        BLACK_HOLE_SOULS_PER_SECOND = server.defineInRange("blackHoleSoulsPerSecond", 10, 0, Integer.MAX_VALUE);
        BLACK_HOLE_MAX_SECONDS = server.defineInRange("blackHoleMaxSeconds", 20, 1, Integer.MAX_VALUE / 20);
        BLACK_HOLE_RANGE = server.defineInRange("blackHoleRange", 24.0, 1.0, 24.0);
        BLACK_HOLE_PULL_RADIUS = server.defineInRange("blackHolePullRadius", 16.0, 1.0, 64.0);
        BLACK_HOLE_CORE_RADIUS = server.defineInRange("blackHoleCoreRadius", 2.5, 0.0, 64.0);
        BLACK_HOLE_DAMAGE = server.defineInRange("blackHoleDamage", 20.0, 0.0, (double) Float.MAX_VALUE);
        BLACK_HOLE_BREAKS_BLOCKS = server.define("blackHoleBreaksBlocks", true);
        BLACK_HOLE_TERRAIN_BLOCKS_PER_SECOND = server.defineInRange("blackHoleTerrainBlocksPerSecond", 16, 0, 40);
        BLACK_HOLE_TERRAIN_RADIUS = server.defineInRange("blackHoleTerrainRadius", 6.0, 0.0, 12.0);
        BLACK_HOLE_SWALLOWS_PLAYER_ITEMS = server.define("blackHoleSwallowsPlayerItems", false);
        ALLOW_BLOCK_OVERWRITE = server.define("allowBlockOverwrite", true);
        MAX_BLOCKS_PER_OVERWRITE = server.defineInRange("maxBlocksPerOverwrite", 512, 1, 4096);
        MAX_CREATED_ENTITIES_PER_AUTHOR = server.defineInRange("maxCreatedEntitiesPerAuthor", 32, 0, Integer.MAX_VALUE);
        COST_MULTIPLIER_BLOCK = server.defineInRange("costMultiplierBlock", 1.0, 0.0, Double.MAX_VALUE);
        BARRAGE_ERASES_PROJECTILES = server.define("barrageErasesProjectiles", true);
        FIST_ERASE_MAX_SECONDS = server.defineInRange("fistEraseMaxSeconds", 60, 1, 60);
        ALLOW_FORM_CHANGE = server.define("allowFormChange", true);
        FORM_MAX_SECONDS = server.defineInRange("formMaxSeconds", 600, 1, 86_400);
        ITEM_CREATION_UNIT = server.defineInRange("itemCreationUnit", 0.05, 0.0, Double.MAX_VALUE);
        ALLOW_ITEM_OVERWRITE = server.define("allowItemOverwrite", true);
        ALLOW_ENCHANT_OVERWRITE = server.define("allowEnchantOverwrite", true);
        ENCHANT_OVERWRITE_MAX_LEVEL = server.defineInRange("enchantOverwriteMaxLevel", 0, 0,
                net.minecraft.world.item.enchantment.Enchantment.MAX_LEVEL);
        ITEM_EFFECT_MAX_SECONDS = server.defineInRange("itemEffectMaxSeconds", 600, 1, 86_400);
        LASTING_ITEM_EFFECT_FACTOR = server.comment("A lasting effect on an item costs this many times the longest timed one.")
                .defineInRange("lastingItemEffectFactor", 1.25, Double.MIN_VALUE, Double.MAX_VALUE);
        ITEM_EFFECT_MAX_LEVEL = server.defineInRange("itemEffectMaxLevel", 3, 1, 10);
        ITEM_EFFECT_MAX_PER_ITEM = server.defineInRange("itemEffectMaxPerItem", 3, 1, 256);
        ITEM_AURA_MAX_ACTIVE = server.defineInRange("itemAuraMaxActive", 4, 1, 6);
        ITEM_EXTRA_DURABILITY_MAX_FACTOR = server.defineInRange("itemExtraDurabilityMaxFactor", 10, 1, 100);
        ALLOW_NEVER_CONSUMED = server.define("allowNeverConsumed", true);
        ALLOW_PROJECTILE_OVERWRITE = server.define("allowProjectileOverwrite", true);
        ALLOW_STAND_OVERWRITE = server.define("allowStandOverwrite", true);
        ALLOW_WORLD_EFFECT_OVERWRITE = server.define("allowWorldEffectOverwrite", true);
        RESPECT_LAND_PROTECTION = server.define("respectLandProtection", false);
        ERASE_PROTECTION_PROBE = server.defineEnum("eraseProtectionProbe", EraseProbe.Mode.BREAK_EVENT);
        MAX_DEAD_RECORDS = snapshotLimit(server, "maxDeadRecords");
        MAX_FOLLOWER_SNAPSHOTS = snapshotLimit(server, "maxFollowerSnapshots");
        MAX_PLAYER_SNAPSHOTS = snapshotLimit(server, "maxPlayerSnapshots");
        MAX_OVERWRITES_PER_TARGET = listLimit(server, "maxOverwritesPerTarget");
        MAX_OVERWRITES_PER_AUTHOR = listLimit(server, "maxOverwritesPerAuthor");
        PLAYER_STATE_AUTO_END_SECONDS = server.defineInRange("playerStateAutoEndSeconds", 0, 0, Integer.MAX_VALUE);
        TIME_STOP_TICKS = server.defineInRange("timeStopTicks", 200, 1, 1200);
        TIME_STOP_TICKS_ENHANCED = server.defineInRange("timeStopTicksEnhanced", 360, 1, 1200);
        TIME_STOP_OVERTIME_MAX_SECONDS = server.defineInRange("timeStopOvertimeMaxSeconds", 60, 0, 3600);
        TRUE_TIME_STOP = server.define("trueTimeStop", true);
        TIME_IMMUNITY = server.define("timeImmunity", true);
        CONTACT_NEGATION = server.define("contactNegation", true);
        STAND_EFFECT_IMMUNITY = server.define("standEffectImmunity", true);
        MARK_OVERWRITE_MAX_DISTANCE = server.defineInRange("markOverwriteMaxDistance", 0.0, 0.0, Double.MAX_VALUE);
        PLAYER_HARM_CAP_FRACTION = server.defineInRange("playerHarmCapFraction", 1.0, 0.0, 1.0);
        RESTORE_OWN_FACTOR = server.defineInRange("restoreOwnFactor", 0.25, 0.0, 1.0);
        COST_MULTIPLIER_LIVING = server.defineInRange("costMultiplierLiving", 1.0, 0.0, Double.MAX_VALUE);
        AURA_ARMOR_REDUCTION = server.defineInRange("auraArmorReduction", 0.2, 0.0, 1.0);
        AURA_ARMOR_BLOCK_THRESHOLD = server.defineInRange("auraArmorBlockThreshold", 35.0, 0.0, Double.MAX_VALUE);
        REALM_SOUL_COST_FACTOR = server.defineInRange("realmSoulCostFactor", 0.1, 0.0, 1.0);
        REALM_RADIUS_BASE = server.defineInRange("realmRadiusBase", 45, 16, 256);
        REALM_RADIUS_PER_CORPSE_PART = server.defineInRange("realmRadiusPerCorpsePart", 24, 0, 64);
        REALM_RADIUS_MIN = server.defineInRange("realmRadiusMin", 38, 16, 64);
        var realm = TwohRealm.Settings.DEFAULT;
        REALM_SECONDS = server.defineInRange("realmSeconds", realm.seconds(), 1, 3600);
        REALM_CAST_SOULS = server.defineInRange("realmCastSouls", realm.castSouls(), 0, Integer.MAX_VALUE);
        REALM_OVERTIME_BASE = server.defineInRange("realmOvertimeBase", realm.overtimeBase(), 0, Integer.MAX_VALUE);
        REALM_OVERTIME_DOUBLING_SECONDS = server.comment("Seconds before adding one base price to the overtime rate.")
                .defineInRange("realmOvertimeDoublingSeconds", realm.overtimeDoublingSeconds(), 1, Integer.MAX_VALUE);
        REALM_OVERTIME_MAX_SECONDS = server.defineInRange("realmOvertimeMaxSeconds", realm.overtimeMaxSeconds(), 0, 3600);
        REALM_MAX_PULLED = server.defineInRange("realmMaxPulled", realm.maxPulled(), 0, 512);
        REALM_ALLOW_PLAYERS = server.define("realmAllowPlayers", realm.allowPlayers());
        REALM_HOME_FIELD = server.define("realmHomeField", realm.homeField());
        REALM_SOUL_REGEN_FACTOR = server.defineInRange("realmSoulRegenFactor", realm.soulRegenFactor(), 1.0, 64.0);
        REALM_SOUL_REGEN_CORPSE_BASE = server.defineInRange("realmSoulRegenCorpseBase", 2.0, 1.0, 64.0);
        REALM_COOLDOWN_FACTOR = server.defineInRange("realmCooldownFactor", realm.cooldownFactor(), 1, 64);
        REALM_REMOTE_SPEED_FACTOR = server.defineInRange("realmRemoteSpeedFactor", realm.remoteSpeedFactor(), 1.0, 64.0);
        REALM_INFINITE_STAMINA = server.define("realmInfiniteStamina", realm.infiniteStamina());
        REALM_UNBOUND_RANGE = server.define("realmUnboundRange", realm.unboundRange());
        REALM_INSTANT_STEP = server.define("realmInstantStep", realm.instantStep());
        REALM_AURA_ARMOR_REDUCTION = server.defineInRange("realmAuraArmorReduction", realm.auraReduction(), 0.0, 1.0);
        REALM_AURA_ARMOR_BLOCK_STAND_DAMAGE = server.define("realmAuraArmorBlockStandDamage", realm.auraBlocksStandDamage());
        var copy = TwohRealm.CopySettings.DEFAULT;
        REALM_COPY_RADIUS = server.defineInRange("realmCopyRadius", copy.radius(), 0, 256);
        REALM_COPY_DEPTH = server.defineInRange("realmCopyDepth", copy.depth(), 0, 4096);
        REALM_COPY_HEIGHT = server.defineInRange("realmCopyHeight", copy.height(), 0, 4096);
        REALM_COPY_BLOCKS_PER_TICK = server.defineInRange("realmCopyBlocksPerTick", copy.blocksPerTick(),
                1, Integer.MAX_VALUE);
        REALM_COPY_MILLIS_PER_TICK = server.defineInRange("realmCopyMillisPerTick", copy.millisPerTick(),
                0.001, Long.MAX_VALUE / 1_000_000.0);
        DISABLED_OPERATIONS = server.defineListAllowEmpty("disabledOperations", List.of(), value -> value instanceof String);
        DISABLED_OPERATIONS_ON_PLAYERS = server.defineListAllowEmpty(
                "disabledOperationsOnPlayers", List.of(), value -> value instanceof String);
        WHITESNAKE_PATH_STANDS = server.defineListAllowEmpty("whitesnakePathStands",
                List.of(DiaryPaths.WHITESNAKE.toString(), DiaryPaths.C_MOON.toString(),
                        DiaryPaths.MADE_IN_HEAVEN.toString()), value -> value instanceof String);
        DIARY_PROGRESS_VOICE = server.define("diaryProgressVoice", true);
        CORPSE_EMPOWERMENT = server.define("corpseEmpowerment", true);
        CORPSE_UNLOCKS = server.define("corpseUnlocks", true);
        TIME_FLOW_AREA_RADIUS_BY_CORPSE_PARTS = server.define("timeFlowAreaRadiusByCorpseParts",
                rotp.addons.twoh.overwrite.limits.TimeFlowScopeLimits.DEFAULT_AREA_RADII,
                rotp.addons.twoh.overwrite.limits.TimeFlowScopeLimits::validTable);
        TIME_FLOW_MAX_ACCELERATION = server.defineInRange("timeFlowMaxAcceleration", 8.0, 1.0, 8.0);
        MORPH_BOSS_MAX_HEALTH = server.defineInRange("morphBossMaxHealth", 100.0, 0.0, Double.MAX_VALUE);
        WIND_PRESSURE = server.define("windPressure", true);
        MELEE_POISON = server.define("meleePoison", true);
        CORPSE_POWER_SCALE = server.defineInRange("corpsePowerScale", 2.0, 0.0, 4.0);
        FULL_POWER_PARTS = server.defineInRange("fullPowerParts", 5, 1, CorpsePower.PART_COUNT);
        EROSION_INTERVAL_TICKS = server.defineInRange("erosionIntervalTicks", 15, 1, Integer.MAX_VALUE);
        EROSION_DAMAGE_PERCENTS = server.defineList("erosionDamagePercents", List.<Number>of(1, 2, 3, 5),
                value -> value instanceof Number n && n.doubleValue() >= 0 && n.doubleValue() <= 100);
        EROSION_TIER_PARTS = server.defineList("erosionTierParts", List.of(1, 4, CorpsePower.PART_COUNT),
                value -> value instanceof Integer n && n >= 1 && n <= CorpsePower.PART_COUNT);
        DARK_FOG_EFFECT_SECONDS = server.defineInRange("darkFogEffectSeconds", 3, 1, Integer.MAX_VALUE / 20);
        DARK_FOG_LEVEL_TWO_PARTS = server.defineInRange("darkFogLevelTwoParts", 3, 0, CorpsePower.PART_COUNT);
        ANNIHILATION_SECONDS = server.defineInRange("annihilationSeconds", 2.5, 0.05, Integer.MAX_VALUE / 20.0);
        EXECUTE_THRESHOLD_PERCENT = server.defineInRange("executeThresholdPercent", 8.0, 0.0, 100.0);
        EXECUTION_VOICE_COOLDOWN_SECONDS = server.defineInRange("executionVoiceCooldownSeconds", 60, 0, Integer.MAX_VALUE / 20);
        EXECUTE_PLAYERS = server.define("executePlayers", true);
        // Under its old name, executeBosses, every server file still holds the old default.
        EXECUTE_BOSSES = server.translation("rotp_twoh.configuration.executeBosses").define("allowBossExecution", true);
        ARMAMENT_SECONDS = server.defineInRange("armamentSeconds", 10, 1, Integer.MAX_VALUE / 20);
        HEAVEN_PEERLESS_COOLDOWN_SECONDS = server.defineInRange("heavenPeerlessCooldownSeconds", 30, 0, Integer.MAX_VALUE / 20);
        ARMAMENT_BOLTS_PER_SECOND = server.defineInRange("armamentBoltsPerSecond", 2, 0, 20);
        ARMAMENT_TORNADO_INTERVAL_TICKS = server.defineInRange("armamentTornadoIntervalTicks", 40, 1, Integer.MAX_VALUE);
        ARMAMENT_TORNADO_RADIUS = server.defineInRange("armamentTornadoRadius", 1.5, 0.25, WhirlwindFxOptions.MAX_RADIUS);
        ARMAMENT_TORNADO_TICKS = server.defineInRange("armamentTornadoTicks", 30, 1, WhirlwindFxOptions.MAX_TICKS);
        LIGHTNING_MAX_HITS_PER_TARGET = server.defineInRange("lightningMaxHitsPerTarget", 4, 1, Integer.MAX_VALUE);
        ARMAMENT_RIGHT_ARM_BOLTS_PER_SECOND = server.defineInRange("armamentRightArmBoltsPerSecond", 2, 0, 20);
        ARMAMENT_RIGHT_ARM_TORNADO_RADIUS = server.defineInRange("armamentRightArmTornadoRadius", 1.5, 0.25, WhirlwindFxOptions.MAX_RADIUS);
        ARMAMENT_RIGHT_ARM_TORNADO_TICKS = server.defineInRange("armamentRightArmTornadoTicks", 30, 1, WhirlwindFxOptions.MAX_TICKS);
        GRAB_BLINK_RANGE = server.defineInRange("grabBlinkRange", 15.0, 0.0, 64.0);
        GRAB_BLINK_OUT_TICKS = server.defineInRange("grabBlinkOutTicks", 2, 1, 200);
        GRAB_BLINK_BACK_TICKS = server.defineInRange("grabBlinkBackTicks", 2, 1, 200);
        GRAB_BLINK_EXTRA_COOLDOWN_TICKS = server.defineInRange("grabBlinkExtraCooldownTicks", 60, 0, Integer.MAX_VALUE / 2);
        GRAB_BLINK_LEGS_RANGE = server.defineInRange("grabBlinkLegsRange", 25.0, 0.0, 64.0);
        OVERWRITE_BLOCKED_DIMENSIONS = server.defineListAllowEmpty(
                "overwriteBlockedDimensions", List.of(), value -> value instanceof String);
        var world = TwohWorldRules.Settings.DEFAULT;
        ALLOW_WORLD_RULES = server.define("allowWorldRules", world.enabled());
        WORLD_RULE_MAX_RADIUS = server.defineInRange("worldRuleMaxRadius", world.maxRadius(), 0, world.maxRadius());
        DIMENSION_RULES = server.defineEnum("dimensionRules", world.dimensionRules());
        UNIVERSE_RULES = server.defineEnum("universeRules", world.universeRules());
        INSCRIBED_RULES = server.defineEnum("inscribedRules", world.inscribedRules());
        WORLD_RULE_BLOCKED_DIMENSIONS = server.defineListAllowEmpty("worldRuleBlockedDimensions", List.of(),
                value -> value instanceof String id && ResourceLocation.tryParse(id) != null);
        MAX_WORLD_RULES_PER_USER = ruleLimit(server, "maxWorldRulesPerUser");
        MAX_WORLD_RULES_PER_DIMENSION = ruleLimit(server, "maxWorldRulesPerDimension");
        MAX_UNIVERSE_RULES = ruleLimit(server, "maxUniverseRules");
        // A long, because the core's settings screen lists every kind of entry an owner could choose, and this is none.
        // Its name stands in a list: verifyAddonConfigText asks for the words of every name given directly.
        WORLD_RULE_LIMITS_VERSION = server.comment("Written by the mod itself.")
                .defineInRange(List.of(RULE_LIMITS_NOTE), 0L, 0L, Long.MAX_VALUE);
        GAMERULE_RULES = server.comment("ALL, ADMINS, or OFF for game rules cast at Universe scope.")
                .defineEnum("gameruleRules", world.gameruleRules());
        GAMERULE_EXCLUDE = server.comment("Exact registered gamerule keys excluded from all TWOH gamerule definitions.")
                .defineListAllowEmpty("gameruleExclude", List.of(),
                        value -> value instanceof String key && WorldRuleGameRuleIndex.validKey(key));
        GAMERULE_ADMIN_ALLOW = server.comment("Exact registered keys allowed only for administrators. Can enable "
                + "technical keys, except doDaylightCycle and doWeatherCycle. gameruleExclude takes precedence.")
                .defineListAllowEmpty("gameruleAdminAllow", List.of(),
                        value -> value instanceof String key && WorldRuleGameRuleIndex.validKey(key));
        GAMERULE_INTEGER_BOUNDS = server.comment("Per-mod integer intervals as rawKey=min..max.")
                .defineListAllowEmpty("gameruleIntegerBounds", List.of(),
                        value -> value instanceof String entry && gameruleBounds(entry) != null);
        GAMERULE_SOURCE_OVERRIDES = server.comment("Confirmed source mod IDs for unidentifiable keys, as rawKey=mod_id.")
                .defineListAllowEmpty("gameruleSourceOverrides", List.of(),
                        value -> value instanceof String entry && gameruleSource(entry) != null);
        var costs = new EnumMap<Category, ModConfigSpec.DoubleValue>(Category.class);
        server.push("gameruleBaseCosts");
        costs.put(Category.PLAYER, server.translation("rotp_twoh.configuration.gameruleBaseCosts.player")
                .defineInRange("player", WorldRuleGameRuleIndex.defaultCost(Category.PLAYER), 0, Double.MAX_VALUE));
        costs.put(Category.MOBS, server.translation("rotp_twoh.configuration.gameruleBaseCosts.mobs")
                .defineInRange("mobs", WorldRuleGameRuleIndex.defaultCost(Category.MOBS), 0, Double.MAX_VALUE));
        costs.put(Category.SPAWNING, server.translation("rotp_twoh.configuration.gameruleBaseCosts.spawning")
                .defineInRange("spawning", WorldRuleGameRuleIndex.defaultCost(Category.SPAWNING), 0, Double.MAX_VALUE));
        costs.put(Category.DROPS, server.translation("rotp_twoh.configuration.gameruleBaseCosts.drops")
                .defineInRange("drops", WorldRuleGameRuleIndex.defaultCost(Category.DROPS), 0, Double.MAX_VALUE));
        costs.put(Category.UPDATES, server.translation("rotp_twoh.configuration.gameruleBaseCosts.updates")
                .defineInRange("updates", WorldRuleGameRuleIndex.defaultCost(Category.UPDATES), 0, Double.MAX_VALUE));
        costs.put(Category.CHAT, server.translation("rotp_twoh.configuration.gameruleBaseCosts.chat")
                .defineInRange("chat", WorldRuleGameRuleIndex.defaultCost(Category.CHAT), 0, Double.MAX_VALUE));
        costs.put(Category.MISC, server.translation("rotp_twoh.configuration.gameruleBaseCosts.misc")
                .defineInRange("misc", WorldRuleGameRuleIndex.defaultCost(Category.MISC), 0, Double.MAX_VALUE));
        server.pop();
        GAMERULE_BASE_COSTS = Map.copyOf(costs);

        SERVER = server.build();
    }

    private TwohConfig() {}

    private static boolean markSeconds(Object value) {
        return value instanceof Integer seconds && (seconds == UNLIMITED || seconds > 0);
    }

    /** Every target uses the same held-part stage. */
    public static long markDurationTicks(int heldParts) {
        int seconds = value(MARK_DURATIONS.get(heldParts));
        return seconds == UNLIMITED ? Long.MAX_VALUE : seconds * 20L;
    }

    private static ModConfigSpec.ConfigValue<Integer> listLimit(ModConfigSpec.Builder builder, String key) {
        return builder.comment("-1 = unlimited (default); use a positive count to set a limit.")
                .define(key, UNLIMITED, value -> value instanceof Integer count && (count == UNLIMITED || count > 0));
    }

    private static ModConfigSpec.IntValue snapshotLimit(ModConfigSpec.Builder builder, String key) {
        return builder.comment("-1 = unlimited (default); 0 = do not keep records.")
                .defineInRange(key, UNLIMITED, UNLIMITED, Integer.MAX_VALUE);
    }

    private static ModConfigSpec.IntValue ruleLimit(ModConfigSpec.Builder builder, String key) {
        return builder.comment("-1 = unlimited (default); 0 = none.")
                .defineInRange(key, UNLIMITED, UNLIMITED, Integer.MAX_VALUE);
    }

    private static int ruleLimit(ModConfigSpec.IntValue entry) {
        int limit = value(entry);
        return limit == UNLIMITED ? Integer.MAX_VALUE : limit;
    }

    public static boolean limitReached(long size, int limit) {
        return limit >= 0 && size >= limit;
    }

    public static boolean announceAscension() {
        return SERVER.isLoaded() && ANNOUNCE_ASCENSION.get();
    }

    public static <T> T value(ModConfigSpec.ConfigValue<T> entry) {
        return SERVER.isLoaded() ? entry.get() : entry.getDefault();
    }

    public static boolean allowPlayerErase() {
        return value(ALLOW_PLAYER_ERASE);
    }

    public static boolean allowStandOverwrite() {
        return value(ALLOW_STAND_OVERWRITE);
    }

    public static boolean allowWorldEffectOverwrite() {
        return value(ALLOW_WORLD_EFFECT_OVERWRITE);
    }

    /** Entries are read as resource locations, like worldRuleBlockedDimensions, so "the_nether" names minecraft:the_nether. */
    public static Set<ResourceLocation> overwriteBlockedDimensions() {
        return value(OVERWRITE_BLOCKED_DIMENSIONS).stream().map(ResourceLocation::tryParse).filter(Objects::nonNull)
                .collect(Collectors.toUnmodifiableSet());
    }

    public static boolean overwriteBlocked(Level level) {
        return overwriteBlockedDimensions().contains(level.dimension().location());
    }

    public static Set<String> disabledOperationsOnPlayers() {
        return Set.copyOf(value(DISABLED_OPERATIONS_ON_PLAYERS));
    }

    public static Set<ResourceLocation> whitesnakePathStands() {
        return SERVER.isLoaded() ? DiaryPaths.parseWhitesnakeStands(WHITESNAKE_PATH_STANDS.get()) : Set.of();
    }

    public static boolean diaryProgressVoice() {
        return value(DIARY_PROGRESS_VOICE);
    }

    public static boolean enabled() {
        return value(ENABLE_THE_WORLD_OVER_HEAVEN);
    }

    public static boolean trueTimeStop() {
        return value(TRUE_TIME_STOP);
    }

    public static boolean timeImmunity() {
        return value(TIME_IMMUNITY);
    }

    public static boolean contactNegation() {
        return value(CONTACT_NEGATION);
    }

    public static boolean standEffectImmunity() {
        return value(STAND_EFFECT_IMMUNITY);
    }

    public static boolean disabledKeepsEnforcing() {
        return value(DISABLED_KEEPS_ENFORCING);
    }

    public static boolean playerFistsMark() {
        return value(PLAYER_FISTS_MARK);
    }

    public static boolean allowHardcoreRevive() {
        return value(ALLOW_HARDCORE_REVIVE);
    }

    public static boolean allowBossRevive() {
        return value(ALLOW_BOSS_REVIVE);
    }

    public static boolean reviveFollowers() {
        return value(REVIVE_FOLLOWERS);
    }

    public static boolean allowBossErase() {
        return value(ALLOW_BOSS_ERASE);
    }

    public static boolean allowBossCommands() {
        return value(ALLOW_BOSS_COMMANDS);
    }

    public static boolean allowBossAllies() {
        return value(ALLOW_BOSS_ALLIES);
    }

    public static boolean overwriteHostileOnPlayers() {
        return value(OVERWRITE_HOSTILE_ON_PLAYERS);
    }

    public static boolean overwriteEndsOnDeath() {
        return value(OVERWRITE_ENDS_ON_DEATH);
    }

    public static int maxEntityMarks() {
        return value(MAX_ENTITY_MARKS);
    }

    public static int maxDeadRecords() {
        return value(MAX_DEAD_RECORDS);
    }

    public static int maxFollowerSnapshots() {
        return value(MAX_FOLLOWER_SNAPSHOTS);
    }

    public static int maxPlayerSnapshots() {
        return value(MAX_PLAYER_SNAPSHOTS);
    }

    public static int maxOverwritesPerTarget() {
        return value(MAX_OVERWRITES_PER_TARGET);
    }

    public static int maxOverwritesPerAuthor() {
        return value(MAX_OVERWRITES_PER_AUTHOR);
    }

    public static int playerStateAutoEndSeconds() {
        return value(PLAYER_STATE_AUTO_END_SECONDS);
    }

    public static double playerHarmCapFraction() {
        return value(PLAYER_HARM_CAP_FRACTION);
    }

    static TwohArmament.Settings armamentSettings() {
        return new TwohArmament.Settings(value(ARMAMENT_SECONDS), value(HEAVEN_PEERLESS_COOLDOWN_SECONDS),
                value(ARMAMENT_TORNADO_INTERVAL_TICKS), value(LIGHTNING_MAX_HITS_PER_TARGET),
                new TwohArmament.ProcTuning(value(ARMAMENT_BOLTS_PER_SECOND), value(ARMAMENT_TORNADO_RADIUS),
                        value(ARMAMENT_TORNADO_TICKS)),
                new TwohArmament.ProcTuning(value(ARMAMENT_RIGHT_ARM_BOLTS_PER_SECOND),
                        value(ARMAMENT_RIGHT_ARM_TORNADO_RADIUS), value(ARMAMENT_RIGHT_ARM_TORNADO_TICKS)));
    }

    static TwohGrabBlinkAbility.Settings grabBlinkSettings() {
        return new TwohGrabBlinkAbility.Settings(value(GRAB_BLINK_RANGE), value(GRAB_BLINK_OUT_TICKS),
                value(GRAB_BLINK_BACK_TICKS), value(GRAB_BLINK_EXTRA_COOLDOWN_TICKS), value(GRAB_BLINK_LEGS_RANGE));
    }

    static TwohErosion.Settings erosionSettings() {
        var defaults = TwohErosion.Settings.DEFAULTS;
        List<Double> percentages = value(EROSION_DAMAGE_PERCENTS).stream().map(Number::doubleValue).toList();
        List<Integer> tiers = List.copyOf(value(EROSION_TIER_PARTS));
        if (percentages.size() != 4) {
            percentages = defaults.erosionDamagePercents();
        }
        if (tiers.size() != 3 || tiers.get(0) >= tiers.get(1) || tiers.get(1) >= tiers.get(2)) {
            tiers = defaults.erosionTierParts();
        }
        return new TwohErosion.Settings(value(EROSION_INTERVAL_TICKS), percentages, tiers,
                value(DARK_FOG_EFFECT_SECONDS), value(DARK_FOG_LEVEL_TWO_PARTS));
    }

    static void register(ModContainer container) {
        container.registerConfig(ModConfig.Type.COMMON, COMMON);
        container.registerConfig(ModConfig.Type.SERVER, SERVER);
        rotp.addons.twoh.overwrite.limits.TwohCorpseLimits.configure(() -> value(CORPSE_UNLOCKS));
        TwohAscensionRequirements.installSettings(TwohConfig::ascensionRiteSettings);
        TwohWorldRules.configureSettings(TwohConfig::worldRuleSettings);
        WorldRuleCatalog.configureAuto(TwohConfig::gameruleCatalogueSettings);
        TwohWorldRules.configureLimits(rotp.addons.twoh.overwrite.limits.TwohCorpseLimits::worldRuleLimits);
        TwohRealm.configure(TwohConfig::realmSettings);
        TwohRealm.configureRealityCopy(TwohConfig::realmCopySettings);
        RealmEvolution.configure(() -> value(CORPSE_UNLOCKS), () -> value(REALM_SOUL_REGEN_CORPSE_BASE));
    }

    private static TwohRealm.Settings realmSettings() {
        var defaults = TwohRealm.Settings.DEFAULT;
        // RealmService resolves both radii at cast time from the player's RealmRadius preference and corpse limit.
        return new TwohRealm.Settings(defaults.pullRadius(), defaults.arenaRadius(),
                value(REALM_SECONDS), value(REALM_CAST_SOULS), value(REALM_OVERTIME_BASE),
                value(REALM_OVERTIME_DOUBLING_SECONDS), value(REALM_OVERTIME_MAX_SECONDS), value(REALM_MAX_PULLED),
                value(REALM_ALLOW_PLAYERS), value(REALM_HOME_FIELD), value(REALM_SOUL_REGEN_FACTOR),
                value(REALM_COOLDOWN_FACTOR), value(REALM_REMOTE_SPEED_FACTOR), value(REALM_INFINITE_STAMINA),
                value(REALM_UNBOUND_RANGE), value(REALM_INSTANT_STEP), value(REALM_SOUL_COST_FACTOR),
                value(REALM_AURA_ARMOR_REDUCTION), value(REALM_AURA_ARMOR_BLOCK_STAND_DAMAGE));
    }

    private static TwohRealm.CopySettings realmCopySettings() {
        return new TwohRealm.CopySettings(value(REALM_COPY_RADIUS), value(REALM_COPY_DEPTH), value(REALM_COPY_HEIGHT),
                value(REALM_COPY_BLOCKS_PER_TICK), value(REALM_COPY_MILLIS_PER_TICK));
    }

    private static TwohWorldRules.Settings worldRuleSettings() {
        List<? extends String> blocked = value(WORLD_RULE_BLOCKED_DIMENSIONS);
        Set<ResourceLocation> dimensions = blocked.isEmpty() ? Set.of()
                : blocked.stream().map(ResourceLocation::parse).collect(Collectors.toUnmodifiableSet());
        return new TwohWorldRules.Settings(enabled(), value(ALLOW_WORLD_RULES), disabledKeepsEnforcing(),
                value(DIMENSION_RULES), value(UNIVERSE_RULES), value(INSCRIBED_RULES),
                value(WORLD_RULE_MAX_RADIUS), ruleLimit(MAX_WORLD_RULES_PER_USER), ruleLimit(MAX_WORLD_RULES_PER_DIMENSION),
                ruleLimit(MAX_UNIVERSE_RULES), dimensions, value(GAMERULE_RULES),
                value(REALM_SOUL_COST_FACTOR), value(SOUL_COST_MULTIPLIER));
    }

    private static WorldRuleGameRuleIndex.Settings gameruleCatalogueSettings() {
        var costs = new EnumMap<Category, Double>(Category.class);
        GAMERULE_BASE_COSTS.forEach((category, config) -> costs.put(category, value(config)));
        var bounds = new HashMap<String, WorldRuleGameRuleIndex.Bounds>();
        var sources = new HashMap<String, String>();
        for (String entry : value(GAMERULE_INTEGER_BOUNDS)) {
            var interval = gameruleBounds(entry);
            if (interval != null) bounds.put(interval.getKey(), interval.getValue());
        }
        for (String entry : value(GAMERULE_SOURCE_OVERRIDES)) {
            var source = gameruleSource(entry);
            if (source != null) sources.put(source.getKey(), source.getValue());
        }
        return new WorldRuleGameRuleIndex.Settings(Set.copyOf(value(GAMERULE_EXCLUDE)),
                Set.copyOf(value(GAMERULE_ADMIN_ALLOW)), costs, bounds, sources);
    }

    private static Map.Entry<String, WorldRuleGameRuleIndex.Bounds> gameruleBounds(String entry) {
        int equals = entry.lastIndexOf('=');
        int dots = entry.indexOf("..", equals + 1);
        if (equals <= 0 || dots <= equals || !WorldRuleGameRuleIndex.validKey(entry.substring(0, equals))) return null;
        try {
            return Map.entry(entry.substring(0, equals), new WorldRuleGameRuleIndex.Bounds(
                    Integer.parseInt(entry.substring(equals + 1, dots)), Integer.parseInt(entry.substring(dots + 2))));
        } catch (IllegalArgumentException invalid) {
            return null;
        }
    }

    private static Map.Entry<String, String> gameruleSource(String entry) {
        int equals = entry.lastIndexOf('=');
        if (equals <= 0) return null;
        String key = entry.substring(0, equals);
        String source = entry.substring(equals + 1);
        return WorldRuleGameRuleIndex.validKey(key) && source.matches("[a-z][a-z0-9_]{1,63}")
                ? Map.entry(key, source) : null;
    }

    @SubscribeEvent
    static void replaceOldDefaults(ModConfigEvent.Loading event) {
        if (event.getConfig().getSpec() == SERVER) replaceOldDefaults();
    }

    /** A file keeps the defaults it was made with. Each step replaces, once, the ones that are wrong by now. */
    private static void replaceOldDefaults() {
        long version = WORLD_RULE_LIMITS_VERSION.get();
        if (version >= 2) return;
        // from before the parts alone set the limits: they would keep everybody below his parts
        if (version < 1) {
            Map.of(MAX_WORLD_RULES_PER_USER, 3, MAX_WORLD_RULES_PER_DIMENSION, 32, MAX_UNIVERSE_RULES, 8).forEach((limit, old) -> {
                if (limit.get().equals(old)) limit.set(UNLIMITED);
            });
        }
        // from when the Corpse had ten parts: they would give ten what takes the whole
        if (EROSION_TIER_PARTS.get().equals(List.of(1, 4, 10))) EROSION_TIER_PARTS.set(EROSION_TIER_PARTS.getDefault());
        var lastBeforeWhole = MARK_DURATIONS.get(CorpsePower.PART_COUNT - 1);
        if (lastBeforeWhole.get() == UNLIMITED) lastBeforeWhole.set(lastBeforeWhole.getDefault());
        WORLD_RULE_LIMITS_VERSION.set(2L);
        // This posts a reload at once, even while the server is only starting.
        SERVER.save();
    }

    @SubscribeEvent
    static void reloadGamerules(ModConfigEvent.Reloading event) {
        if (!event.getConfig().getModId().equals("rotp_twoh") || event.getConfig().getSpec() != SERVER) return;
        replaceOldDefaults();
        var server = ServerLifecycleHooks.getCurrentServer();
        if (server != null && server.overworld() != null) server.execute(() -> {
            WorldRuleCatalog.refresh();
            TwohPayloads.sendWorldRuleDefinitions(server);
        });
    }

    private static TwohAscensionRequirements.Settings ascensionRiteSettings() {
        return TwohAscensionRequirements.Settings.fromConfig(value(ASCENSION_FRIEND_RANGE),
                value(ASCENSION_HOLD_TICKS), value(ASCENSION_ADVANCEMENTS));
    }
}
