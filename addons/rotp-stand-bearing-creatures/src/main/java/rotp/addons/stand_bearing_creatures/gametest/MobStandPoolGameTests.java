package rotp.addons.stand_bearing_creatures.gametest;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;

import rotp.core.JojoModConfig;
import rotp.core.api.stand.StandArrowPoolOverrides;
import rotp.core.api.stand.StandUniquenessApi.MobStandSource;
import rotp.core.api.stand.StandVirusMobGiverContext;
import rotp.core.config.editor.CommonConfigEditor;
import rotp.core.config.editor.ConfigChoices;
import rotp.core.core.JojoRegistries;
import rotp.core.init.power.ModStands;
import rotp.core.mechanics.standdisc.StandDiscItem;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.StandUtil;
import rotp.core.powersystem.standpower.datapack.DataDrivenStandsLoader;
import rotp.core.powersystem.standpower.type.StandType;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.stand_bearing_creatures.MobsWithPowersAddon;
import rotp.addons.stand_bearing_creatures.config.MobPowerConfig;
import rotp.addons.stand_bearing_creatures.mechanics.virus.GenericMobStandGiver;
import rotp.addons.stand_bearing_creatures.util.MobPowerUtil;
import rotp.addons.stand_bearing_creatures.util.MobStandTiers;
import rotp.addons.stand_bearing_creatures.util.MobStandTiers.Entry;
import rotp.addons.stand_bearing_creatures.util.MobStandTiers.Tier;

/**
 * The Stands a creature's roll draws from and what each weighs there (R773 STANDPOOL): a mob-only tier table, the core's
 * bans and Arrow exclusions, useAddonStands, blockedStandsForMobs and the config's overrides. The test server holds the
 * core and King Crimson; every test sets the values it relies on and puts them back.
 */
@GameTestHolder(MobsWithPowersAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class MobStandPoolGameTests {
    static final String KING_CRIMSON = "rotp_kingcrimson:kingcrimson";
    private static final String DEBUG_STAND = "rotp_mwp:debug_stand";

    private MobStandPoolGameTests() {}

    /** Combat fixtures need their specific Stand even when its box starts unticked. */
    public static boolean grantForTest(Mob mob, StandType stand) {
        var allowed = MobPowerConfig.ALLOWED_STANDS_FOR_MOBS;
        var before = allowed.get();
        try {
            allowed.set(List.of(stand.getId().toString()));
            return MobPowerUtil.grantStand(mob, stand, true);
        }
        finally {
            allowed.set(before);
        }
    }

    /** Saves the pool's config values, sets the defaults this test reads against, and puts them back. */
    static final class PoolConfig implements AutoCloseable {
        private final boolean useAddons = MobPowerConfig.USE_ADDON_STANDS.get();
        private final List<? extends String> allowed = MobPowerConfig.ALLOWED_STANDS_FOR_MOBS.get();
        private final List<? extends String> blocked = MobPowerConfig.BLOCKED_STANDS_FOR_MOBS.get();
        private final List<? extends String> overrides = MobPowerConfig.STAND_TIER_OVERRIDES.get();
        private final String defaultTier = MobPowerConfig.DEFAULT_STAND_TIER.get();
        private final List<Double> weights = List.of(MobPowerConfig.COMMON_STAND_WEIGHT.get(),
                MobPowerConfig.UNCOMMON_STAND_WEIGHT.get(), MobPowerConfig.RARE_STAND_WEIGHT.get(),
                MobPowerConfig.VERY_RARE_STAND_WEIGHT.get());
        private final ModConfigSpec.ConfigValue<List<? extends String>> banned = coreBannedStands();
        private final List<? extends String> bannedBefore = banned.get();
        private final boolean once = MobPowerConfig.NATURAL_STANDS_APPEAR_ONCE.get();

        PoolConfig() {
            // these scenes are about the pool, not about what other scenes' creatures have had from it in this world
            MobPowerConfig.NATURAL_STANDS_APPEAR_ONCE.set(false);
            MobPowerConfig.USE_ADDON_STANDS.set(true);
            MobPowerConfig.ALLOWED_STANDS_FOR_MOBS.set(MobPowerConfig.ALLOWED_STANDS_FOR_MOBS.getDefault());
            MobPowerConfig.BLOCKED_STANDS_FOR_MOBS.set(List.of());
            MobPowerConfig.STAND_TIER_OVERRIDES.set(List.of());
            MobPowerConfig.DEFAULT_STAND_TIER.set("uncommon");
            MobPowerConfig.COMMON_STAND_WEIGHT.set(10.0D);
            MobPowerConfig.UNCOMMON_STAND_WEIGHT.set(5.0D);
            MobPowerConfig.RARE_STAND_WEIGHT.set(2.0D);
            MobPowerConfig.VERY_RARE_STAND_WEIGHT.set(0.5D);
            banned.set(List.of());
        }

        @Override
        public void close() {
            MobPowerConfig.USE_ADDON_STANDS.set(useAddons);
            MobPowerConfig.ALLOWED_STANDS_FOR_MOBS.set(allowed);
            MobPowerConfig.BLOCKED_STANDS_FOR_MOBS.set(blocked);
            MobPowerConfig.STAND_TIER_OVERRIDES.set(overrides);
            MobPowerConfig.DEFAULT_STAND_TIER.set(defaultTier);
            MobPowerConfig.COMMON_STAND_WEIGHT.set(weights.get(0));
            MobPowerConfig.UNCOMMON_STAND_WEIGHT.set(weights.get(1));
            MobPowerConfig.RARE_STAND_WEIGHT.set(weights.get(2));
            MobPowerConfig.VERY_RARE_STAND_WEIGHT.set(weights.get(3));
            banned.set(bannedBefore);
            MobPowerConfig.NATURAL_STANDS_APPEAR_ONCE.set(once);
        }
    }

    static ModConfigSpec.ConfigValue<List<? extends String>> coreBannedStands() {
        // memory only, put back by the caller
        return JojoModConfig.COMMON_SPEC.getValues().get(List.of("Stand settings", "bannedStands"));
    }

    static List<String> ids(List<StandType> stands) {
        return stands.stream().map(stand -> stand.getId().toString()).toList();
    }

    @GameTest(template = "empty", timeoutTicks = 20, batch = "mwp_stand_roll")
    public static void theDefaultPoolHoldsTheTieredStandsAndNoneOfTheOutOnes(GameTestHelper helper) {
        try (PoolConfig config = new PoolConfig()) {
            List<String> pool = ids(MobPowerUtil.randomStandPool());
            List<String> broken = new ArrayList<>();
            for (String in : List.of("jojo_ripples:crazy_diamond",
                    "jojo_ripples:hierophant_green", "jojo_ripples:magicians_red", "jojo_ripples:silver_chariot",
                    "jojo_ripples:gold_experience", KING_CRIMSON)) {
                if (!pool.contains(in)) {
                    broken.add("missing " + in);
                }
            }
            for (String out : List.of("jojo_ripples:mr_president", "jojo_ripples:boy_ii_man", "jojo_ripples:the_world",
                    "jojo_ripples:star_platinum", "rotp_theworld:the_world",
                    "rotp_ova_addon:the_world_ova", "rotp_shadowtheworld:shadowtheworld", "rotp_mandom:mandom",
                    "rotp_twoh:the_world_over_heaven", "rotp_mih:made_in_heaven", "geraddon:ger_stand",
                    "rotp_ctr:catch_the_rainbow", DEBUG_STAND)) {
                if (pool.contains(out)) {
                    broken.add("OUT but drawn " + out);
                }
            }
            helper.assertTrue(broken.isEmpty(), "The default creature pool: " + broken + " in " + pool);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 20, batch = "mwp_stand_roll")
    public static void defaultRestrictionsMatchTheMobPool(GameTestHelper helper) {
        List<? extends String> blocked = MobPowerConfig.BLOCKED_STANDS_FOR_MOBS.getDefault();
        helper.assertTrue(!blocked.contains("rotp_ctr:catch_the_rainbow") && blocked.containsAll(List.of("rotp_wr:weather_report",
                        "rotp_lovers:lovers"))
                        && !blocked.contains("rotp_harvest:harvest_stand") && !blocked.contains("rotp_zbc:bad_company")
                        && !blocked.contains("rotp_metallica:metallica") && !blocked.contains("rotp_zwa:white_album")
                        && !blocked.contains("rotp_wou:wonder_of_you") && !blocked.contains("rotp_wonderofu:wonderofu"),
                "Obsolete default bans still override the mob Stand pool");
        helper.assertTrue(java.util.Collections.frequency(MobPowerConfig.BLOCKED_STAND_ACTIONS_FOR_MOBS.getDefault(),
                        "forget_target") == 1,
                "The default action bans list forget_target twice");
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 20, batch = "mwp_stand_roll")
    public static void withAddOnStandsOffOnlyTheCoresStandsAreDrawn(GameTestHelper helper) {
        try (PoolConfig config = new PoolConfig()) {
            MobPowerConfig.USE_ADDON_STANDS.set(false);
            List<StandType> pool = MobPowerUtil.randomStandPool();
            helper.assertTrue(!pool.isEmpty()
                            && pool.stream().allMatch(stand -> stand.getId().getNamespace().equals("jojo_ripples")),
                    "useAddonStands off keeps every add-on Stand out, King Crimson too: " + ids(pool));
        }
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 20, batch = "mwp_stand_roll")
    public static void aStandTheCoreBansIsNeverDrawn(GameTestHelper helper) {
        try (PoolConfig config = new PoolConfig()) {
            StandType crazyDiamond = ModStands.CRAZY_DIAMOND.get();
            helper.assertTrue(MobPowerUtil.randomStandPool().contains(crazyDiamond),
                    "Setup: Crazy Diamond is in the unbanned pool");
            coreBannedStands().set(List.of(crazyDiamond.getId().toString()));
            helper.assertFalse(MobPowerUtil.randomStandPool().contains(crazyDiamond),
                    "A Stand in the core's bannedStands is in a creature's pool");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 20, batch = "mwp_stand_roll")
    public static void theConfigsTierOverrideBeatsTheTable(GameTestHelper helper) {
        try (PoolConfig config = new PoolConfig()) {
            StandType crazyDiamond = ModStands.CRAZY_DIAMOND.get();
            helper.assertTrue(MobPowerUtil.randomStandWeight(crazyDiamond) == 2.0D,
                    "Crazy Diamond is RARE in the table: " + MobPowerUtil.randomStandWeight(crazyDiamond));
            MobPowerConfig.STAND_TIER_OVERRIDES.set(List.of("jojo_ripples:crazy_diamond=common"));
            helper.assertTrue(MobPowerUtil.randomStandWeight(crazyDiamond) == 10.0D,
                    "overridden to common, Crazy Diamond weighs " + MobPowerUtil.randomStandWeight(crazyDiamond));
            MobPowerConfig.STAND_TIER_OVERRIDES.set(List.of("jojo_ripples:crazy_diamond=out"));
            helper.assertFalse(MobPowerUtil.randomStandPool().contains(crazyDiamond),
                    "overridden to out, Crazy Diamond is still drawn");
            MobPowerConfig.BLOCKED_STANDS_FOR_MOBS.set(List.of(KING_CRIMSON));
            helper.assertFalse(ids(MobPowerUtil.randomStandPool()).contains(KING_CRIMSON),
                    "listed in blockedStandsForMobs, King Crimson is still drawn");
            MobPowerConfig.STAND_TIER_OVERRIDES.set(List.of("jojo_ripples:star_platinum=common"));
            helper.assertFalse(MobPowerUtil.randomStandPool().contains(ModStands.STAR_PLATINUM.get()),
                    "A tier override put a disruptive Stand back in the ordinary pool");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 20, batch = "mwp_stand_roll")
    public static void aStandInNoTableIsUncommonUnlessItsOwnWeightIsZero(GameTestHelper helper) {
        try (PoolConfig config = new PoolConfig()) {
            ResourceLocation id = ResourceLocation.fromNamespaceAndPath("some_later_addon", "some_stand");
            Map<ResourceLocation, Tier> none = Map.of();
            helper.assertTrue(MobStandTiers.tierOf(id, 2.0D, Map.of(), none, MobStandTiers.defaultTier()) == Tier.UNCOMMON,
                    "an unlisted Stand with its own weight is not UNCOMMON by default");
            helper.assertTrue(MobStandTiers.tierOf(id, 0.0D, Map.of(), none, MobStandTiers.defaultTier()) == Tier.OUT,
                    "an unlisted Stand whose own weight is 0 is not OUT");
            helper.assertTrue(MobStandTiers.tierOf(id, 0.0D, Map.of(id, Entry.of(Tier.RARE)), none,
                    MobStandTiers.defaultTier()) == Tier.RARE, "a listed Stand does not take its table tier");
            helper.assertTrue(MobStandTiers.tierOf(id, 2.0D, Map.of(id, Entry.of(Tier.RARE)), Map.of(id, Tier.COMMON),
                    MobStandTiers.defaultTier()) == Tier.COMMON, "the override does not beat the table");
            MobPowerConfig.DEFAULT_STAND_TIER.set("rare");
            helper.assertTrue(MobStandTiers.tierOf(id, 2.0D, Map.of(), none, MobStandTiers.defaultTier()) == Tier.RARE,
                    "defaultStandTier rare is not used");
        }
        helper.succeed();
    }

    /** The shipped table: the owner's tiers and exclusions (R773 STANDPOOL design, section 4). */
    @GameTest(template = "empty", timeoutTicks = 20, batch = "mwp_stand_roll")
    public static void theShippedTableTiersEveryKnownStand(GameTestHelper helper) {
        Map<ResourceLocation, Entry> table = MobStandTiers.table();
        Map<String, Tier> expected = new LinkedHashMap<>();
        expected.put("jojo_ripples:star_platinum", Tier.VERY_RARE);
        expected.put("jojo_ripples:crazy_diamond", Tier.RARE);
        expected.put("jojo_ripples:hierophant_green", Tier.RARE);
        expected.put("jojo_ripples:magicians_red", Tier.RARE);
        expected.put("jojo_ripples:silver_chariot", Tier.RARE);
        expected.put("jojo_ripples:gold_experience", Tier.RARE);
        expected.put("jojo_ripples:the_world", Tier.OUT);
        expected.put("jojo_ripples:boy_ii_man", Tier.OUT);
        expected.put("jojo_ripples:mr_president", Tier.OUT);
        expected.put(KING_CRIMSON, Tier.VERY_RARE);
        expected.put("cheaptrickaddon:cheap_trick", Tier.OUT);
        expected.put(DEBUG_STAND, Tier.OUT);
        // owner rule R1: a Stand that needs a special condition never awakens on a creature
        for (String special : List.of("geraddon:ger_stand", "rotp_nextalbum:silver_chariot_requiem",
                "rotp_echoes:echoes_act1", "rotp_echoes:echoes_act2", "rotp_echoes:echoes_act3", "rotp_cm:cmoon",
                "cmoon_rm:cmoon", "rotp_mih:made_in_heaven", "rotp_nextalbum:the_grateful_dead",
                "rotp_nextalbum:the_sun", "rotp_spin:ball_breaker")) {
            expected.put(special, Tier.OUT);
        }
        // owner 2026-11-25: kept at their tiers, each to get its own creature AI
        expected.put("rotp_justice:justice", Tier.UNCOMMON);
        expected.put("rotp_echoes:echoes_act0", Tier.RARE);
        expected.put("rotp_ab:achtung_baby", Tier.COMMON);
        List<String> broken = new ArrayList<>();
        expected.forEach((id, tier) -> {
            Entry entry = table.get(ResourceLocation.parse(id));
            if (entry == null || entry.tier() != tier) {
                broken.add(id + " is " + (entry == null ? "missing" : entry.tier()) + ", not " + tier);
            }
        });
        helper.assertTrue(table.size() == 86, "the shipped table lists " + table.size() + " Stands, not 86");
        helper.assertTrue(broken.isEmpty(), "The shipped mob Stand table: " + broken);
        // the owner's numbers, 2026-11-25: 「10/5/2/0.5（稍平均）」; add-on Stands on by default; unlisted = uncommon
        helper.assertTrue(MobPowerConfig.COMMON_STAND_WEIGHT.getDefault() == 10.0D
                        && MobPowerConfig.UNCOMMON_STAND_WEIGHT.getDefault() == 5.0D
                        && MobPowerConfig.RARE_STAND_WEIGHT.getDefault() == 2.0D
                        && MobPowerConfig.VERY_RARE_STAND_WEIGHT.getDefault() == 0.5D,
                "the tier weights' defaults are not 10 / 5 / 2 / 0.5");
        helper.assertTrue(MobPowerConfig.USE_ADDON_STANDS.getDefault()
                        && "uncommon".equals(MobPowerConfig.DEFAULT_STAND_TIER.getDefault())
                        && MobPowerConfig.STAND_TIER_OVERRIDES.getDefault().isEmpty(),
                "useAddonStands is not on, or defaultStandTier is not uncommon, or overrides are not empty by default");
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 20, batch = "mwp_stand_roll")
    public static void filesMergeInIdOrderAndReplaceDropsWhatCameBefore(GameTestHelper helper) {
        try (PoolConfig config = new PoolConfig()) {
            helper.assertTrue(MobStandTiers.weight(Tier.RARE, new Entry(Tier.RARE, 7.0D)) == 7.0D
                            && MobStandTiers.weight(Tier.RARE, Entry.of(Tier.RARE)) == 2.0D
                            && MobStandTiers.weight(Tier.COMMON, null) == 10.0D
                            && MobStandTiers.weight(Tier.OUT, new Entry(Tier.OUT, 7.0D)) == 0.0D,
                    "an entry's own weight, the tier's weight, or OUT's 0 is not what a Stand weighs");
        }
        Map<ResourceLocation, JsonElement> files = new LinkedHashMap<>();
        files.put(ResourceLocation.parse("zz:late"), JsonParser.parseString(
                "{\"stands\": {\"a:x\": \"rare\", \"a:y\": {\"tier\": \"common\", \"weight\": 7}, \"bad id!\": \"rare\","
                        + " \"a:z\": \"legendary\"}}"));
        files.put(ResourceLocation.parse("aa:early"), JsonParser.parseString(
                "{\"stands\": {\"a:x\": \"common\", \"a:w\": \"uncommon\"}}"));
        Map<ResourceLocation, Entry> merged = MobStandTiers.merge(files);
        helper.assertTrue(merged.get(ResourceLocation.parse("a:x")).tier() == Tier.RARE,
                "the later file (by id) does not win: " + merged);
        helper.assertTrue(merged.get(ResourceLocation.parse("a:w")).tier() == Tier.UNCOMMON
                        && merged.get(ResourceLocation.parse("a:y")).weight() == 7.0D
                        && !merged.containsKey(ResourceLocation.parse("a:z")) && merged.size() == 3,
                "merge kept a bad entry or lost a good one: " + merged);
        files.put(ResourceLocation.parse("zz:late"), JsonParser.parseString(
                "{\"replace\": true, \"stands\": {\"a:y\": \"out\"}}"));
        merged = MobStandTiers.merge(files);
        helper.assertTrue(merged.size() == 1 && merged.get(ResourceLocation.parse("a:y")).tier() == Tier.OUT,
                "replace does not drop the earlier files: " + merged);
        helper.succeed();
    }

    // R775: a file that cannot be read leaves the earlier ones, and a bad entry only itself
    @GameTest(template = "empty", timeoutTicks = 20, batch = "mwp_stand_roll")
    public static void aMalformedPoolFileOrEntryLosesNothingElse(GameTestHelper helper) {
        Map<ResourceLocation, JsonElement> files = new LinkedHashMap<>();
        files.put(ResourceLocation.parse("aa:early"), JsonParser.parseString(
                "{\"stands\": {\"a:b\": {\"tier\": \"rare\", \"weight\": {}}, \"a:c\": \"rare\"}}"));
        files.put(ResourceLocation.parse("zz:malformed_on_purpose"), JsonParser.parseString("{\"replace\": true, \"stands\": []}"));
        Map<ResourceLocation, Entry> merged = MobStandTiers.merge(files);
        helper.assertTrue(merged.equals(Map.of(ResourceLocation.parse("a:c"), Entry.of(Tier.RARE))),
                "a malformed replacing file emptied the pool, or a malformed entry took the rest of its file: " + merged);
        helper.succeed();
    }

    /**
     * The Arrow's exclusions keep a Stand out of a creature's pool. The test's own exclusions are taken back without
     * touching anyone else's: the core itself excludes The World (owner jojo_ripples:core_arrow_pool), and a reset
     * left in place would give the rest of the test run a state players never have. A second test owner's exclusion
     * stands in for those and must survive the cleanup.
     */
    @GameTest(template = "empty", timeoutTicks = 20, batch = "mwp_stand_roll")
    public static void aStandTheArrowExcludesIsNotDrawn(GameTestHelper helper) {
        ResourceLocation testOwner = MobsWithPowersAddon.id("pool_test");
        ResourceLocation otherOwner = MobsWithPowersAddon.id("pool_test_other");
        StandType crazyDiamond = ModStands.CRAZY_DIAMOND.get();
        StandType magiciansRed = ModStands.MAGICIANS_RED.get();
        Map<ResourceLocation, Set<ResourceLocation>> initial = arrowExclusions();
        Map<ResourceLocation, Set<ResourceLocation>> withOther;
        Map<ResourceLocation, Set<ResourceLocation>> afterRelease;
        StandArrowPoolOverrides.exclude(otherOwner, magiciansRed.getId());
        try {
            withOther = arrowExclusions();
            try (PoolConfig config = new PoolConfig()) {
                StandArrowPoolOverrides.exclude(testOwner, crazyDiamond.getId());
                helper.assertFalse(MobPowerUtil.randomStandPool().contains(crazyDiamond),
                        "A Stand StandArrowPoolOverrides excludes (an evolution-only form) is in a creature's pool");
            }
            finally {
                releaseArrowExclusions(testOwner);
            }
            afterRelease = arrowExclusions();
        }
        finally {
            releaseArrowExclusions(otherOwner);
        }
        helper.assertTrue(afterRelease.equals(withOther),
                "Taking back the test's Arrow exclusion took others' too: before " + withOther + ", after " + afterRelease);
        helper.assertTrue(arrowExclusions().equals(initial),
                "The Arrow's exclusions are not what they were before the test: " + initial + " / " + arrowExclusions());
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 20, batch = "mwp_stand_roll")
    public static void thePlayersArrowBlacklistIsNotTheCreatures(GameTestHelper helper) {
        ModConfigSpec.ConfigValue<List<? extends String>> blacklist = JojoModConfig.COMMON_SPEC.getValues()
                .get(List.of("Stand settings", "playerArrowPoolBlacklist"));
        List<? extends String> before = blacklist.get();
        StandType diamond = ModStands.CRAZY_DIAMOND.get();
        try (PoolConfig config = new PoolConfig()) {
            blacklist.set(List.of(diamond.getId().toString()));
            helper.assertTrue(StandUtil.standsForPlayerArrow().noneMatch(stand -> stand == diamond)
                            && MobPowerUtil.randomStandPool().contains(diamond),
                    "A Stand kept from the players' Arrow is kept from creatures too");
        }
        finally {
            blacklist.set(before);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 20, batch = "mwp_stand_roll")
    public static void mobChecklistOffersEveryStandWithTheOriginalTenUnticked(GameTestHelper helper) {
        var row = CommonConfigEditor.entries().stream()
                .filter(entry -> entry.key().equals("rotp_mwp/Settings.allowedStandsForMobs"))
                .findFirst().orElseThrow();
        Set<String> registered = new TreeSet<>();
        JojoRegistries.DEFAULT_STANDS_REG.keySet().forEach(id -> registered.add(id.toString()));
        DataDrivenStandsLoader.serverDatapackStandIds().forEach(id -> registered.add(id.toString()));
        helper.assertTrue(row.listChoices() != null && row.listChoices().size() == registered.size()
                        && registered.equals(new TreeSet<>(row.listChoices().stream().map(ConfigChoices.Choice::id).toList())),
                "The editor must offer one checkbox per registered Stand");
        registered.removeAll(List.of("jojo_ripples:star_platinum", "jojo_ripples:the_world", "rotp_theworld:the_world",
                "rotp_ova_addon:the_world_ova", "rotp_shadowtheworld:shadowtheworld", "rotp_mandom:mandom",
                "rotp_twoh:the_world_over_heaven", "rotp_mih:made_in_heaven", "geraddon:ger_stand",
                "rotp_ctr:catch_the_rainbow"));
        Set<String> checked = new TreeSet<>();
        row.defaultValue().getAsJsonArray().forEach(id -> checked.add(id.getAsString()));
        helper.assertTrue(checked.equals(registered), "Wrong default ticks: " + checked + " expected " + registered);
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 20, batch = "mwp_stand_roll")
    public static void mobChecklistControlsSpawnAndArrowAwakening(GameTestHelper helper) {
        Mob mob = EntityType.ZOMBIE.create(helper.getLevel());
        StandType star = ModStands.STAR_PLATINUM.get();
        var giver = new GenericMobStandGiver();
        var arrow = new StandVirusMobGiverContext(MobsWithPowersAddon.id("generic_mobs"), mob,
                ItemStack.EMPTY, null, 0, 0.0F);
        try (PoolConfig config = new PoolConfig()) {
            MobPowerConfig.ALLOWED_STANDS_FOR_MOBS.set(List.of());
            helper.assertTrue(MobPowerUtil.randomStandPool(mob, MobStandSource.SPAWN).isEmpty()
                            && MobPowerUtil.randomStand(mob, MobStandSource.SPAWN) == null,
                    "An empty checklist still allows a spawn roll");
            helper.assertTrue(!giver.giveStand(arrow) && !MobPowerUtil.hasStand(mob),
                    "The Arrow gave an unchecked Stand");
            helper.assertFalse(MobPowerUtil.grantStand(mob, ModStands.BOY_II_MAN.get(), true),
                    "A fixed grant bypassed the empty checklist");
            MobPowerConfig.ALLOWED_STANDS_FOR_MOBS.set(List.of(star.getId().toString()));
            // Even a one-Stand roll visits the pool, total and draw. Those passes share one read of the setting.
            List<String> lines = List.of(star.getId() + "=7.5");
            int[] reads = {0};
            MobPowerConfig.STAND_TIER_OVERRIDES.set(new java.util.AbstractList<String>() {
                @Override public int size() { return lines.size(); }
                @Override public String get(int index) {
                    reads[0]++;
                    return lines.get(index);
                }
            });
            reads[0] = 0;
            helper.assertTrue(MobPowerUtil.randomStand(mob, MobStandSource.SPAWN) == star,
                    "Ticking only Star Platinum must let the mob roll it");
            helper.assertTrue(reads[0] == 1, "One spawn roll read its single override " + reads[0] + " times");
            MobPowerConfig.STAND_TIER_OVERRIDES.set(List.of(star.getId() + "=0"));
            helper.assertTrue(MobPowerUtil.randomStand(mob, MobStandSource.SPAWN) == null,
                    "The next roll kept the previous override");
            MobPowerConfig.STAND_TIER_OVERRIDES.set(List.of());
            helper.assertTrue(giver.giveStand(arrow) && StandPower.get(mob).getPowerType() == star,
                    "The Arrow did not give the only checked Stand");
        }
        finally {
            mob.discard();
        }
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 20, batch = "mwp_stand_roll")
    public static void mobChecklistGuardsDiscInsertionAndReplacement(GameTestHelper helper) {
        Mob mob = EntityType.ZOMBIE.create(helper.getLevel());
        MobPowerUtil.attachPowers(mob);
        StandType diamond = ModStands.CRAZY_DIAMOND.get();
        ItemStack disc = StandDiscItem.withStand(new StandInstance(diamond));
        try (PoolConfig config = new PoolConfig()) {
            MobPowerConfig.ALLOWED_STANDS_FOR_MOBS.set(List.of());
            helper.assertFalse(StandDiscItem.giveStandFromDisc(mob, disc), "A dispenser inserted an unchecked Stand");
            helper.assertFalse(MobPowerUtil.grantStand(mob, diamond, false), "A Debug disc gave an unchecked Stand");
            MobPowerConfig.ALLOWED_STANDS_FOR_MOBS.set(List.of(diamond.getId().toString()));
            helper.assertTrue(StandDiscItem.giveStandFromDisc(mob, disc), "The checked disc was refused");
            helper.assertTrue(!MobPowerUtil.grantStand(mob, ModStands.GOLD_EXPERIENCE.get(), true)
                            && StandPower.get(mob).getPowerType() == diamond,
                    "An unchecked replacement displaced the mob's Stand");
        }
        finally {
            mob.discard();
        }
        helper.succeed();
    }

    /** Every registered Stand's excluding owners (the pinned core can only be asked per Stand id). */
    static Map<ResourceLocation, Set<ResourceLocation>> arrowExclusions() {
        Set<ResourceLocation> ids = new TreeSet<>(JojoRegistries.DEFAULT_STANDS_REG.keySet());
        StandType.getAllEnabledStands().forEach(stand -> ids.add(stand.getId()));
        Map<ResourceLocation, Set<ResourceLocation>> owners = new TreeMap<>();
        for (ResourceLocation id : ids) {
            Set<ResourceLocation> excluding = StandArrowPoolOverrides.ownersExcluding(id);
            if (!excluding.isEmpty()) {
                owners.put(id, new TreeSet<>(excluding));
            }
        }
        return owners;
    }

    /**
     * Takes back one owner's Arrow exclusions and keeps every other (owner, Stand) pair: the pinned core has no
     * per-owner release, so it records the pairs, resets, and excludes the others again.
     */
    static void releaseArrowExclusions(ResourceLocation owner) {
        Map<ResourceLocation, Set<ResourceLocation>> kept = arrowExclusions();
        StandArrowPoolOverrides.resetForTests();
        kept.forEach((stand, owners) -> owners.stream()
                .filter(other -> !other.equals(owner))
                .forEach(other -> StandArrowPoolOverrides.exclude(other, stand)));
    }
}
