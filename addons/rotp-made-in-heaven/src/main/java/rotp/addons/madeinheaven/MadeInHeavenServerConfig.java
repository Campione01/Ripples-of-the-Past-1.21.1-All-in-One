package rotp.addons.madeinheaven;

import javax.annotation.Nullable;

import rotp.addons.madeinheaven.state.RerollRules;
import rotp.addons.madeinheaven.state.TimeAccelerationMode;
import rotp.addons.madeinheaven.state.UniverseGateRules;
import net.neoforged.neoforge.common.ModConfigSpec;

public final class MadeInHeavenServerConfig {
    public static final TimeAccelerationMode DEFAULT_MODE =
            TimeAccelerationMode.WORLD_ACCELERATES;
    public static final int DEFAULT_TOP_PHASE_HOLD_TICKS = 150;
    public static final int DEFAULT_CATCH_UP_MAX_MINUTES = 15;
    public static final int DEFAULT_CATCH_UP_TICK_BUDGET_MILLIS = 40;
    public static final ModConfigSpec SPEC;
    public static final ModConfigSpec.EnumValue<TimeAccelerationMode>
            ACCELERATION_MODE;
    public static final ModConfigSpec.IntValue TOP_PHASE_HOLD_TICKS;
    public static final ModConfigSpec.IntValue CATCH_UP_MAX_MINUTES;
    public static final ModConfigSpec.IntValue CATCH_UP_TICK_BUDGET_MILLIS;
    public static final ModConfigSpec.BooleanValue CATCH_UP_ALL_DIMENSIONS;
    public static final ModConfigSpec.BooleanValue DEAD_KEEP_ITEMS;
    public static final ModConfigSpec.BooleanValue DEAD_KEEP_PLAYER_DATA;
    public static final ModConfigSpec.IntValue MAX_RESETS_MULTIPLAYER;
    public static final ModConfigSpec.IntValue MAX_RESETS_SINGLEPLAYER;
    public static final ModConfigSpec.DoubleValue REROLL_SHARE;
    public static final ModConfigSpec.BooleanValue RESET_OTHER_PLAYERS_INVENTORY;
    public static final ModConfigSpec.BooleanValue FATE_ENABLED;
    public static final ModConfigSpec.IntValue FATE_LEAD_SECONDS;
    public static final ModConfigSpec.IntValue FATE_MINUTES_AFTER_COMPLETION;
    public static final ModConfigSpec.IntValue FATE_INTERVAL_SECONDS;
    public static final ModConfigSpec.IntValue FATE_BUDGET_MILLIS_PER_TICK;
    public static final ModConfigSpec.IntValue FATE_CLUSTER_RADIUS;
    public static final ModConfigSpec.IntValue FATE_MAX_TARGETS;

    @Nullable private static volatile Universe universeOverride;
    @Nullable private static volatile Fate fateOverride;

    static {
        ModConfigSpec.Builder builder =
                new ModConfigSpec.Builder();
        builder.translation(
                        "rotp_mih.config.server.timeAcceleration")
                .comment("Made in Heaven's time acceleration.")
                .push("timeAcceleration");
        ACCELERATION_MODE = builder
                .translation(
                        "rotp_mih.config.server.accelerationMode")
                .comment(
                        "WORLD_ACCELERATES: living beings keep their own "
                                + "time; non-living things, random "
                                + "ticks, fluids, block entities and "
                                + "the weather run m times faster; the "
                                + "owner's attacks, mining, item use, "
                                + "Stand actions and cooldowns run m "
                                + "times faster.",
                        "OTHERS_FALL_BEHIND: the owner and non-living "
                                + "things keep normal speed; every other "
                                + "living being runs m times slower.",
                        "An acceleration keeps the mode it started "
                                + "with.")
                .defineEnum("accelerationMode", DEFAULT_MODE);
        TOP_PHASE_HOLD_TICKS = builder
                .translation("rotp_mih.config.server.topPhaseHoldTicks")
                .comment("Ticks the climb holds its top rate (phase 31) before the universe ends; 150 is 1.16's 7.5 s.")
                .defineInRange("topPhaseHoldTicks", DEFAULT_TOP_PHASE_HOLD_TICKS, 0, 72000);
        builder.pop();

        builder.translation("rotp_mih.config.server.catchUp")
                .comment("The new universe's catch-up to the moment the acceleration began.")
                .push("catchUp");
        CATCH_UP_MAX_MINUTES = builder
                .translation("rotp_mih.config.server.catchUpMaxMinutes")
                .comment("The longest a catch-up may last, in minutes: an older world's date grows faster to fit. "
                        + "0: no limit.")
                .defineInRange("maxMinutes", DEFAULT_CATCH_UP_MAX_MINUTES, 0, 1440);
        CATCH_UP_TICK_BUDGET_MILLIS = builder
                .translation("rotp_mih.config.server.catchUpTickBudgetMillis")
                .comment("Above this average server tick time the catch-up halves its random ticks, block entities "
                        + "and non-living entities (never below 2x); the date is never slowed.")
                .defineInRange("tickBudgetMillis", DEFAULT_CATCH_UP_TICK_BUDGET_MILLIS, 5, 1000);
        CATCH_UP_ALL_DIMENSIONS = builder
                .translation("rotp_mih.config.server.catchUpAllDimensions")
                .comment("The catch-up accelerates every dimension, not the Overworld alone.")
                .define("allDimensions", true);
        builder.pop();

        builder.translation("rotp_mih.config.server.dead")
                .comment("Players who died during the acceleration, reborn when the catch-up ends.")
                .push("dead");
        DEAD_KEEP_ITEMS = builder
                .translation("rotp_mih.config.server.deadKeepItems")
                .comment("The reborn get back the items they had and dropped when they died.")
                .define("keepItems", false);
        DEAD_KEEP_PLAYER_DATA = builder
                .translation("rotp_mih.config.server.deadKeepPlayerData")
                .comment("The reborn keep their player data. Off: they come back as a brand-new player, "
                        + "advancements, statistics and every mod's data on them reset.")
                .define("keepPlayerData", false);
        builder.pop();

        builder.translation("rotp_mih.config.server.limits")
                .comment("How many times Made in Heaven may reset the universe of this world. There is no cooldown.")
                .push("limits");
        MAX_RESETS_MULTIPLAYER = builder
                .translation("rotp_mih.config.server.maxResetsMultiplayer")
                .comment("On a dedicated server or a world opened to LAN. -1: no limit, 0: never.")
                .defineInRange("maxResetsMultiplayer", UniverseGateRules.DEFAULT_MAX_RESETS_MULTIPLAYER, -1, 100000);
        MAX_RESETS_SINGLEPLAYER = builder
                .translation("rotp_mih.config.server.maxResetsSingleplayer")
                .comment("In single player. -1: no limit, 0: never.")
                .defineInRange("maxResetsSingleplayer", UniverseGateRules.DEFAULT_MAX_RESETS_SINGLEPLAYER, -1, 100000);
        builder.pop();

        builder.translation("rotp_mih.config.server.inventoryReset")
                .comment("Inventory changes at the universe's critical crossing.")
                .push("inventoryReset");
        RESET_OTHER_PLAYERS_INVENTORY = builder
                .translation("rotp_mih.config.server.resetOtherPlayersInventory")
                .comment("Clear affected players' items at the crossing. Stand-proof items and Creative and Spectator inventories are kept.")
                .define("resetOtherPlayersInventory", true);
        builder.pop();

        builder.translation("rotp_mih.config.server.reroll")
                .comment("Small differences in nature: some animals of the old universe look different in the new one.")
                .push("reroll");
        REROLL_SHARE = builder
                .translation("rotp_mih.config.server.rerollShare")
                .comment("The share of vanilla animals that take another coat they could have been born with, at the "
                        + "cut or when they next load. Tame, named, leashed and bucket animals never change. 0: none.")
                .defineInRange("share", RerollRules.DEFAULT_SHARE, 0.0D, 1.0D);
        builder.pop();

        builder.translation("rotp_mih.config.server.fate")
                .comment("Visions of fate in the new universe: gold phantoms of what is about to happen to its survivors, "
                        + "which only King Crimson's Time Erase and Gold Experience Requiem's Return to Zero can change. "
                        + "They need King Crimson installed.")
                .push("fate");
        FATE_ENABLED = builder
                .translation("rotp_mih.config.server.fateEnabled")
                .comment("Show the visions of fate.")
                .define("enabled", Fate.DEFAULTS.enabled());
        FATE_LEAD_SECONDS = builder
                .translation("rotp_mih.config.server.fateLeadSeconds")
                .comment("How far ahead a vision foresees, in seconds.")
                .defineInRange("leadSeconds", Fate.DEFAULTS.leadSeconds(), 1, 30);
        FATE_MINUTES_AFTER_COMPLETION = builder
                .translation("rotp_mih.config.server.fateMinutesAfterCompletion")
                .comment("How long the visions go on after the new universe has caught up, in minutes. "
                        + "0: until the next reset.")
                .defineInRange("minutesAfterCompletion", Fate.DEFAULTS.minutesAfterCompletion(), 0, 10080);
        FATE_INTERVAL_SECONDS = builder
                .translation("rotp_mih.config.server.fateIntervalSeconds")
                .comment("How often each group of survivors is shown a vision, in seconds; longer when the budget "
                        + "below runs short.")
                .defineInRange("intervalSeconds", Fate.DEFAULTS.intervalSeconds(), 5, 3600);
        FATE_BUDGET_MILLIS_PER_TICK = builder
                .translation("rotp_mih.config.server.fateBudgetMillisPerTick")
                .comment("Milliseconds of each server tick all visions together may spend foreseeing.")
                .defineInRange("budgetMillisPerTick", Fate.DEFAULTS.budgetMillisPerTick(), 1, 50);
        FATE_CLUSTER_RADIUS = builder
                .translation("rotp_mih.config.server.fateClusterRadius")
                .comment("Survivors this close to one another, in blocks, share one vision.")
                .defineInRange("clusterRadius", Fate.DEFAULTS.clusterRadius(), 4, 128);
        FATE_MAX_TARGETS = builder
                .translation("rotp_mih.config.server.fateMaxTargets")
                .comment("How many creatures around each group are foreseen with it, the nearest first.")
                .defineInRange("maxTargets", Fate.DEFAULTS.maxTargets(), 0, 64);
        builder.pop();
        AgingConfig.define(builder);
        SPEC = builder.build();
    }

    private MadeInHeavenServerConfig() {}

    public static TimeAccelerationMode accelerationMode() {
        return SPEC.isLoaded() ? ACCELERATION_MODE.get() : DEFAULT_MODE;
    }

    public static boolean resetOtherPlayersInventory() {
        return !SPEC.isLoaded() || RESET_OTHER_PLAYERS_INVENTORY.get();
    }

    /** The universe reset's settings in force. */
    public static Universe universe() {
        Universe override = universeOverride;
        if (override != null) {
            return override;
        }
        if (!SPEC.isLoaded()) {
            return Universe.DEFAULTS;
        }
        return new Universe(
                TOP_PHASE_HOLD_TICKS.get(),
                CATCH_UP_MAX_MINUTES.get(),
                CATCH_UP_TICK_BUDGET_MILLIS.get(),
                CATCH_UP_ALL_DIMENSIONS.get(),
                DEAD_KEEP_ITEMS.get(),
                DEAD_KEEP_PLAYER_DATA.get(),
                MAX_RESETS_MULTIPLAYER.get(),
                MAX_RESETS_SINGLEPLAYER.get(),
                REROLL_SHARE.get());
    }

    /** Game tests run the reset under their own settings; null goes back to the config file. */
    public static void overrideUniverse(@Nullable Universe settings) {
        universeOverride = settings;
    }

    /** The visions of fate's settings in force. */
    public static Fate fate() {
        Fate override = fateOverride;
        if (override != null) {
            return override;
        }
        if (!SPEC.isLoaded()) {
            return Fate.DEFAULTS;
        }
        return new Fate(
                FATE_ENABLED.get(),
                FATE_LEAD_SECONDS.get(),
                FATE_MINUTES_AFTER_COMPLETION.get(),
                FATE_INTERVAL_SECONDS.get(),
                FATE_BUDGET_MILLIS_PER_TICK.get(),
                FATE_CLUSTER_RADIUS.get(),
                FATE_MAX_TARGETS.get());
    }

    /** Game tests run the visions under their own settings; null goes back to the config file. */
    public static void overrideFate(@Nullable Fate settings) {
        fateOverride = settings;
    }

    /** DESIGN D.2's settings: the owner's three (off, lead, duration) and the server's tuning. */
    public record Fate(
            boolean enabled,
            int leadSeconds,
            int minutesAfterCompletion,
            int intervalSeconds,
            int budgetMillisPerTick,
            int clusterRadius,
            int maxTargets) {
        public static final Fate DEFAULTS = new Fate(true, 5, 20, 300, 8, 32, 24);

        public Fate withSchedule(int lead, int interval, int radius) {
            return new Fate(enabled, lead, minutesAfterCompletion, interval, budgetMillisPerTick, radius, maxTargets);
        }
    }

    public record Universe(
            int topPhaseHoldTicks,
            int catchUpMaxMinutes,
            int catchUpTickBudgetMillis,
            boolean catchUpAllDimensions,
            boolean deadKeepItems,
            boolean deadKeepPlayerData,
            int maxResetsMultiplayer,
            int maxResetsSingleplayer,
            double rerollShare) {
        public static final Universe DEFAULTS = new Universe(
                DEFAULT_TOP_PHASE_HOLD_TICKS,
                DEFAULT_CATCH_UP_MAX_MINUTES,
                DEFAULT_CATCH_UP_TICK_BUDGET_MILLIS,
                true,
                false,
                false,
                UniverseGateRules.DEFAULT_MAX_RESETS_MULTIPLAYER,
                UniverseGateRules.DEFAULT_MAX_RESETS_SINGLEPLAYER,
                RerollRules.DEFAULT_SHARE);

        public Universe withDead(boolean keepItems, boolean keepPlayerData) {
            return new Universe(topPhaseHoldTicks, catchUpMaxMinutes, catchUpTickBudgetMillis, catchUpAllDimensions,
                    keepItems, keepPlayerData, maxResetsMultiplayer, maxResetsSingleplayer, rerollShare);
        }

        public Universe withLimits(int multiplayer, int singleplayer) {
            return new Universe(topPhaseHoldTicks, catchUpMaxMinutes, catchUpTickBudgetMillis, catchUpAllDimensions,
                    deadKeepItems, deadKeepPlayerData, multiplayer, singleplayer, rerollShare);
        }

        public Universe withRerollShare(double share) {
            return new Universe(topPhaseHoldTicks, catchUpMaxMinutes, catchUpTickBudgetMillis, catchUpAllDimensions,
                    deadKeepItems, deadKeepPlayerData, maxResetsMultiplayer, maxResetsSingleplayer, share);
        }

        public long catchUpMaxTicks() {
            return (long) catchUpMaxMinutes * 1200L;
        }
    }
}
