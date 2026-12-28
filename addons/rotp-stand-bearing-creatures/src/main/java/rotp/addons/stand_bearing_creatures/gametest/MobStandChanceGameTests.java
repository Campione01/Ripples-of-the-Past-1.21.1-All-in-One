package rotp.addons.stand_bearing_creatures.gametest;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;

import com.mojang.authlib.GameProfile;

import io.netty.buffer.Unpooled;

import rotp.core.api.stand.StandArrowPoolOverrides;
import rotp.core.config.editor.CommonConfigEditor;
import rotp.core.config.editor.ConfigEntry;
import rotp.core.init.power.ModStands;
import rotp.core.powersystem.standpower.type.StandType;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.stand_bearing_creatures.MobsWithPowersAddon;
import rotp.addons.stand_bearing_creatures.config.MobPoolPreviewPayloads;
import rotp.addons.stand_bearing_creatures.config.MobPoolPreviewPayloads.Reply;
import rotp.addons.stand_bearing_creatures.config.MobPoolPreviewPayloads.Request;
import rotp.addons.stand_bearing_creatures.config.MobPowerConfig;
import rotp.addons.stand_bearing_creatures.config.MobStandChanceTable;
import rotp.addons.stand_bearing_creatures.util.MobPowerUtil;
import rotp.addons.stand_bearing_creatures.util.MobStandPoolPreview;
import rotp.addons.stand_bearing_creatures.util.MobStandPoolPreview.Pool;
import rotp.addons.stand_bearing_creatures.util.MobStandPoolPreview.Reason;
import rotp.addons.stand_bearing_creatures.util.MobStandPoolPreview.Row;
import rotp.addons.stand_bearing_creatures.util.MobStandTiers;
import rotp.addons.stand_bearing_creatures.util.MobStandTiers.Draft;
import rotp.addons.stand_bearing_creatures.util.MobStandTiers.Entry;
import rotp.addons.stand_bearing_creatures.util.MobStandTiers.Tier;

/**
 * standTierOverrides with weights of their own and the settings screen's chance table (R775): a number is the Stand's
 * weight in a creature's roll (0 keeps it out) and a tier name weighs as before; the table's preview weighs every Stand as
 * the draw does and says why a Stand is left out; the server answers the table's request with it.
 */
@GameTestHolder(MobsWithPowersAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class MobStandChanceGameTests {
    private static final String CRAZY_DIAMOND = "jojo_ripples:crazy_diamond";

    private MobStandChanceGameTests() {}

    @GameTest(template = "empty", timeoutTicks = 20, batch = "mwp_stand_roll")
    public static void anOverrideTakesATierNameOrAWeightAndNothingElse(GameTestHelper helper) {
        List<String> broken = new ArrayList<>();
        Map<String, Entry> good = new HashMap<>();
        good.put("7.5", Entry.number(7.5D));
        good.put("0", Entry.number(0.0D));
        good.put(" 12 ", Entry.number(12.0D));
        good.put("1000", Entry.number(1000.0D));
        good.put("0.000001", Entry.number(0.000001D));
        good.put("rare", Entry.of(Tier.RARE));
        good.put("VERY_RARE", Entry.of(Tier.VERY_RARE));
        good.put("out", Entry.of(Tier.OUT));
        good.forEach((text, expected) -> {
            Entry parsed = MobStandTiers.parseOverride(text);
            if (!expected.equals(parsed)) {
                broken.add("\"" + text + "\" reads as " + parsed + ", not " + expected);
            }
        });
        for (String bad : List.of("-1", "+5", "1e3", "NaN", "Infinity", "1000.5", "10000", ".5", "5.", "0x10", "1,5",
                "legendary", "", "7.1234567")) {
            if (MobStandTiers.parseOverride(bad) != null) {
                broken.add("\"" + bad + "\" is taken as " + MobStandTiers.parseOverride(bad));
            }
        }
        if (!MobStandTiers.isOverrideEntry("a:x=7.5") || !MobStandTiers.isOverrideEntry("a:x=rare")
                || !MobStandTiers.isOverrideEntry("a:x=0") || MobStandTiers.isOverrideEntry("a:x=-1")
                || MobStandTiers.isOverrideEntry("a:x=1e3") || MobStandTiers.isOverrideEntry("=7")
                || MobStandTiers.isOverrideEntry(7)) {
            broken.add("the setting's own check does not take a weight, or takes a bad one");
        }
        Map<ResourceLocation, Entry> lines = MobStandTiers.parseOverrides(List.of("a:x=rare", "a:x=3", "a:y=bad", "a:z=common"));
        if (!lines.equals(Map.of(ResourceLocation.parse("a:x"), Entry.number(3.0D), ResourceLocation.parse("a:z"),
                Entry.of(Tier.COMMON)))) {
            broken.add("a later line does not win, or a bad one is kept: " + lines);
        }
        if (!MobStandTiers.overrideLine(ResourceLocation.parse("a:x"), Entry.number(7.50D)).equals("a:x=7.5")
                || !MobStandTiers.overrideLine(ResourceLocation.parse("a:x"), Entry.number(10.0D)).equals("a:x=10")
                || !MobStandTiers.overrideLine(ResourceLocation.parse("a:x"), Entry.of(Tier.VERY_RARE)).equals("a:x=very_rare")) {
            broken.add("an override is not written back as the setting reads it");
        }
        helper.assertTrue(broken.isEmpty(), "standTierOverrides values: " + String.join("; ", broken));
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 20, batch = "mwp_stand_roll")
    public static void aWeightOfItsOwnIsWhatTheStandWeighsAndZeroKeepsItOut(GameTestHelper helper) {
        try (MobStandPoolGameTests.PoolConfig config = new MobStandPoolGameTests.PoolConfig()) {
            StandType crazyDiamond = ModStands.CRAZY_DIAMOND.get();
            MobPowerConfig.STAND_TIER_OVERRIDES.set(List.of(CRAZY_DIAMOND + "=7.5"));
            helper.assertTrue(MobPowerUtil.randomStandWeight(crazyDiamond) == 7.5D
                            && MobPowerUtil.randomStandPool().contains(crazyDiamond)
                            && MobStandTiers.tierOf(crazyDiamond) == null && MobStandTiers.overrides().isEmpty(),
                    "with a weight of 7.5 Crazy Diamond weighs " + MobPowerUtil.randomStandWeight(crazyDiamond)
                            + " and is tier " + MobStandTiers.tierOf(crazyDiamond));
            MobPowerConfig.COMMON_STAND_WEIGHT.set(40.0D);
            MobPowerConfig.RARE_STAND_WEIGHT.set(40.0D);
            helper.assertTrue(MobPowerUtil.randomStandWeight(crazyDiamond) == 7.5D,
                    "a weight of its own follows the tier weights: " + MobPowerUtil.randomStandWeight(crazyDiamond));
            MobPowerConfig.STAND_TIER_OVERRIDES.set(List.of(CRAZY_DIAMOND + "=0"));
            helper.assertTrue(MobPowerUtil.randomStandWeight(crazyDiamond) == 0.0D
                            && !MobPowerUtil.randomStandPool().contains(crazyDiamond)
                            && MobStandPoolPreview.reason(crazyDiamond) == Reason.NO_WEIGHT,
                    "a weight of 0 does not keep Crazy Diamond out of the roll");
        }
        helper.succeed();
    }

    /** The weights a config of tier names gave before R775, worked out here as the old code did. */
    private static double weightBefore(StandType stand) {
        Map<ResourceLocation, Tier> overrides = MobStandTiers.overrides();
        double own = stand.getStandStats().getRandomWeight();
        Tier tier = MobStandTiers.tierOf(stand.getId(), Double.isFinite(own) && own > 0.0D ? own : 0.0D, MobStandTiers.table(),
                overrides, MobStandTiers.defaultTier());
        if (tier == Tier.OUT) {
            return 0.0D;
        }
        return MobStandTiers.weight(tier, overrides.containsKey(stand.getId()) ? null : MobStandTiers.table().get(stand.getId()));
    }

    @GameTest(template = "empty", timeoutTicks = 20, batch = "mwp_stand_roll")
    public static void aConfigOfTierNamesWeighsEveryStandAsBefore(GameTestHelper helper) {
        List<String> broken = new ArrayList<>();
        try (MobStandPoolGameTests.PoolConfig config = new MobStandPoolGameTests.PoolConfig()) {
            for (List<String> lines : List.of(List.<String>of(), List.of(CRAZY_DIAMOND + "=common",
                    MobStandPoolGameTests.KING_CRIMSON + "=out", "jojo_ripples:star_platinum=rare", "jojo_ripples:the_world=uncommon",
                    "not an id=rare", "a:b=legendary"))) {
                MobPowerConfig.STAND_TIER_OVERRIDES.set(lines);
                for (String tier : List.of("uncommon", "rare")) {
                    MobPowerConfig.DEFAULT_STAND_TIER.set(tier);
                    for (StandType stand : StandType.getAllEnabledStands().toList()) {
                        double before = MobPowerUtil.allowsStand(null, stand.getId()) ? weightBefore(stand) : 0.0D;
                        if (MobPowerUtil.randomStandWeight(stand) != before) {
                            broken.add(stand.getId() + " weighs " + MobPowerUtil.randomStandWeight(stand) + ", not " + before
                                    + " (" + lines + ", default " + tier + ")");
                        }
                    }
                }
            }
        }
        helper.assertTrue(broken.isEmpty(), "A config of tier names weighs Stands differently: " + broken);
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 20, batch = "mwp_stand_roll")
    public static void thePreviewWeighsEveryStandAsTheDrawDoes(GameTestHelper helper) {
        List<String> broken = new ArrayList<>();
        try (MobStandPoolGameTests.PoolConfig config = new MobStandPoolGameTests.PoolConfig()) {
            MobPowerConfig.STAND_TIER_OVERRIDES.set(List.of(CRAZY_DIAMOND + "=7.5", "jojo_ripples:magicians_red=common",
                    "jojo_ripples:silver_chariot=0"));
            Pool preview = MobStandPoolPreview.now();
            List<StandType> pool = MobPowerUtil.randomStandPool();
            Set<String> drawn = new TreeSet<>(MobStandPoolGameTests.ids(pool));
            Set<String> shown = new TreeSet<>();
            double sum = 0.0D;
            for (Row row : preview.rows()) {
                StandType stand = MobPowerUtil.findStand(row.id().toString());
                if (row.reason() == null) {
                    shown.add(row.id().toString());
                }
                if (stand == null || row.weight() != (row.reason() == null ? MobPowerUtil.randomStandWeight(stand) : 0.0D)) {
                    broken.add(row.id() + " weighs " + row.weight() + " in the preview");
                }
                sum += row.weight();
            }
            if (!shown.equals(drawn)) {
                broken.add("the preview draws " + shown + " but the roll draws from " + drawn);
            }
            if (Math.abs(sum - preview.total()) > 1.0E-9D) {
                broken.add("the preview's total " + preview.total() + " is not its rows' " + sum);
            }
            double total = 0.0D;
            for (StandType stand : pool) {
                total += MobStandTiers.weight(stand);
            }
            if (Math.abs(total - preview.total()) > 1.0E-9D) {
                broken.add("the draw shares out " + total + ", the preview " + preview.total());
            }
            // a roll falling in a Stand's share of the draw draws that Stand
            double from = 0.0D;
            for (StandType stand : pool) {
                Row row = preview.rows().stream().filter(it -> it.id().equals(stand.getId())).findFirst().orElse(null);
                double share = row != null ? row.weight() : 0.0D;
                if (row == null || MobPowerUtil.drawn(pool, from + share / 2.0D) != stand
                        || Math.abs(preview.chance(row) - share / preview.total()) > 1.0E-12D) {
                    broken.add(stand.getId() + " does not get its preview share of the draw");
                }
                from += share;
            }
            Row crazyDiamond = preview.rows().stream().filter(row -> row.id().toString().equals(CRAZY_DIAMOND)).findFirst()
                    .orElseThrow();
            if (crazyDiamond.weight() != 7.5D || !crazyDiamond.entry().equals(Entry.number(7.5D))
                    || crazyDiamond.defaultEntry().tier() != Tier.RARE) {
                broken.add("Crazy Diamond's row is " + crazyDiamond);
            }
        }
        helper.assertTrue(broken.isEmpty(), "The chance table's preview and the draw: " + String.join("; ", broken));
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 20, batch = "mwp_stand_roll")
    public static void thePreviewSaysWhyAStandIsLeftOut(GameTestHelper helper) {
        ResourceLocation owner = MobsWithPowersAddon.id("chance_test");
        StandType crazyDiamond = ModStands.CRAZY_DIAMOND.get();
        StandType magiciansRed = ModStands.MAGICIANS_RED.get();
        StandType silverChariot = ModStands.SILVER_CHARIOT.get();
        StandType goldExperience = ModStands.GOLD_EXPERIENCE.get();
        StandType hierophant = ModStands.HIEROPHANT_GREEN.get();
        Map<String, Reason> found = new HashMap<>();
        try (MobStandPoolGameTests.PoolConfig config = new MobStandPoolGameTests.PoolConfig()) {
            StandType kingCrimson = MobPowerUtil.findStand(MobStandPoolGameTests.KING_CRIMSON);
            helper.assertTrue(kingCrimson != null, "Setup: King Crimson is not in the test server");
            helper.assertTrue(MobStandPoolPreview.reason(crazyDiamond) == null, "Setup: Crazy Diamond is drawn");
            List<String> allowed = new ArrayList<>(MobPowerConfig.ALLOWED_STANDS_FOR_MOBS.get());
            allowed.remove(hierophant.getId().toString());
            MobPowerConfig.ALLOWED_STANDS_FOR_MOBS.set(allowed);
            MobStandPoolGameTests.coreBannedStands().set(List.of(magiciansRed.getId().toString()));
            StandArrowPoolOverrides.exclude(owner, goldExperience.getId());
            MobPowerConfig.BLOCKED_STANDS_FOR_MOBS.set(List.of(silverChariot.getId().toString()));
            MobPowerConfig.STAND_TIER_OVERRIDES.set(List.of(CRAZY_DIAMOND + "=out"));
            MobPowerConfig.USE_ADDON_STANDS.set(false);
            Pool preview = MobStandPoolPreview.now();
            for (Row row : preview.rows()) {
                if (row.reason() != null) {
                    found.put(row.id().toString(), row.reason());
                }
            }
            helper.assertTrue(found.get(hierophant.getId().toString()) == Reason.NOT_ALLOWED
                            && found.get(magiciansRed.getId().toString()) == Reason.BANNED
                            && found.get(goldExperience.getId().toString()) == Reason.EVOLUTION_ONLY
                            && found.get(silverChariot.getId().toString()) == Reason.BLOCKED
                            && found.get(CRAZY_DIAMOND) == Reason.NO_WEIGHT
                            && found.get(MobStandPoolGameTests.KING_CRIMSON) == Reason.ADDONS_OFF,
                    "The reasons the preview gives: " + found);
            helper.assertTrue(preview.rows().stream().filter(row -> row.reason() != null).allMatch(row -> row.weight() == 0.0D),
                    "a Stand left out of the roll weighs something in the preview");
        }
        finally {
            MobStandPoolGameTests.releaseArrowExclusions(owner);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 20, batch = "mwp_stand_roll")
    public static void aDraftChangesThePreviewAndNotTheConfig(GameTestHelper helper) {
        try (MobStandPoolGameTests.PoolConfig config = new MobStandPoolGameTests.PoolConfig()) {
            StandType crazyDiamond = ModStands.CRAZY_DIAMOND.get();
            StandType magiciansRed = ModStands.MAGICIANS_RED.get();
            Draft draft = new Draft(Map.of(crazyDiamond.getId(), Entry.number(50.0D)), 1.0D, 1.0D, 30.0D, 1.0D, Tier.UNCOMMON);
            Pool preview = MobStandPoolPreview.with(draft);
            Row diamond = preview.rows().stream().filter(row -> row.id().equals(crazyDiamond.getId())).findFirst().orElseThrow();
            Row red = preview.rows().stream().filter(row -> row.id().equals(magiciansRed.getId())).findFirst().orElseThrow();
            helper.assertTrue(diamond.weight() == 50.0D && red.weight() == 30.0D,
                    "the draft's weights are not the preview's: " + diamond + " / " + red);
            helper.assertTrue(MobPowerUtil.randomStandWeight(crazyDiamond) == 2.0D && MobStandTiers.tierWeight(Tier.RARE) == 2.0D
                            && MobPowerConfig.STAND_TIER_OVERRIDES.get().isEmpty(),
                    "the draft is still read after the preview, or was saved");
            Draft outer = new Draft(Map.of(), 3.0D, 3.0D, 3.0D, 3.0D, Tier.COMMON);
            double[] seen = new double[2];
            MobStandTiers.withDraft(outer, () -> {
                MobStandTiers.withDraft(draft, () -> seen[0] = MobStandTiers.tierWeight(Tier.RARE));
                seen[1] = MobStandTiers.tierWeight(Tier.RARE);
                return null;
            });
            helper.assertTrue(seen[0] == 30.0D && seen[1] == 3.0D && MobStandTiers.tierWeight(Tier.RARE) == 2.0D,
                    "a draft inside another does not give the outer one back: " + seen[0] + ", " + seen[1]);
        }
        helper.succeed();
    }

    /** The settings screen lists the settings the table opens on and reads, by the paths the table names them. */
    @GameTest(template = "empty", timeoutTicks = 20, batch = "mwp_stand_roll")
    public static void theTableReadsTheSettingsTheScreenLists(GameTestHelper helper) {
        Map<String, ConfigEntry> entries = new HashMap<>();
        CommonConfigEditor.entries().forEach(entry -> entries.put(entry.key(), entry));
        String mod = MobsWithPowersAddon.MOD_ID + "/";
        ConfigEntry overrides = entries.get(mod + MobStandChanceTable.PATH);
        helper.assertTrue(overrides != null && overrides.kind() == ConfigEntry.Kind.LIST
                        && overrides.elementKind() == ConfigEntry.Kind.STRING,
                "the settings screen has no list of strings at " + mod + MobStandChanceTable.PATH + ": " + overrides);
        List<Double> defaults = new ArrayList<>();
        for (String path : MobStandChanceTable.WEIGHT_PATHS) {
            ConfigEntry weight = entries.get(mod + path);
            helper.assertTrue(weight != null && weight.kind() == ConfigEntry.Kind.DECIMAL,
                    "the settings screen has no decimal at " + mod + path);
            defaults.add(weight.defaultValue().getAsDouble());
        }
        helper.assertTrue(defaults.equals(MobStandChanceTable.WEIGHT_DEFAULTS),
                "the tier weights are not read in the tiers' order, or the table's defaults are not theirs: " + defaults);
        ConfigEntry tier = entries.get(mod + MobStandChanceTable.DEFAULT_TIER_PATH);
        helper.assertTrue(tier != null && MobStandChanceTable.DEFAULT_TIER.equals(tier.defaultValue().getAsString()),
                "the settings screen has no default tier at " + mod + MobStandChanceTable.DEFAULT_TIER_PATH);
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 20, batch = "mwp_stand_roll")
    public static void theServerAnswersTheTablesRequestOnceInAWhile(GameTestHelper helper) {
        ServerPlayer player = FakePlayerFactory.get(helper.getLevel(), new GameProfile(UUID.randomUUID(), "mwp_chance"));
        try (MobStandPoolGameTests.PoolConfig config = new MobStandPoolGameTests.PoolConfig()) {
            Request request = new Request(41, List.of(CRAZY_DIAMOND + "=7.5", "jojo_ripples:magicians_red=out"), -5.0D,
                    Double.NaN, 5000.0D, 0.5D, "legendary");
            Draft draft = MobPoolPreviewPayloads.draftOf(request);
            helper.assertTrue(draft.common() == 0.0D && draft.uncommon() == 0.0D && draft.rare() == MobStandTiers.MAX_WEIGHT
                            && draft.veryRare() == 0.5D && draft.defaultTier() == Tier.UNCOMMON
                            && draft.overrides().get(ResourceLocation.parse(CRAZY_DIAMOND)).equals(Entry.number(7.5D)),
                    "the server does not read the request within the settings' bounds: " + draft);
            Reply reply = MobPoolPreviewPayloads.answer(player, request);
            helper.assertTrue(reply != null && reply.id() == 41 && reply.pool().equals(MobStandPoolPreview.with(draft)),
                    "the reply is not the preview of the request's settings");
            helper.assertTrue(MobPoolPreviewPayloads.answer(player, request) == null,
                    "a request right after the last is answered too");
            // R775: a single player game paused behind the settings screen does not tick, yet answers a later request
            int tick = helper.getLevel().getServer().getTickCount();
            try {
                Thread.sleep(150L);
            }
            catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
            }
            helper.assertTrue(helper.getLevel().getServer().getTickCount() == tick
                            && MobPoolPreviewPayloads.answer(player, request) != null,
                    "a request a while after the last, in the same server tick, is not answered");
            FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
            Reply.STREAM_CODEC.encode(buf, reply);
            Reply back = Reply.STREAM_CODEC.decode(buf);
            helper.assertTrue(back.equals(reply) && !buf.isReadable(), "the reply does not cross the wire unchanged");
            Request.STREAM_CODEC.encode(buf, request);
            Request requestBack = Request.STREAM_CODEC.decode(buf);
            helper.assertTrue(requestBack.id() == 41 && requestBack.overrides().equals(request.overrides())
                            && requestBack.rare() == 5000.0D && Double.isNaN(requestBack.uncommon()) && !buf.isReadable(),
                    "the request does not cross the wire unchanged");
        }
        helper.succeed();
    }
}
