package rotp.addons.twoh.overwrite.limits;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import io.netty.buffer.Unpooled;
import io.netty.handler.codec.DecoderException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.twoh.CorpsePower;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.net.CorpsePowerPayload;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TwohEyeLimitsGameTests {
    private TwohEyeLimitsGameTests() {}

    @GameTest(template = "empty", batch = "twoh_eyes_split")
    public static void splitEyeUpgradesFollowTheirOwnSide(GameTestHelper helper) {
        var left = CorpsePower.LEFT_EYE;
        var right = CorpsePower.RIGHT_EYE;
        assertUpgrade(helper, "world_effect_cancel", "whole_dimension", 0, 1, left, right);
        assertUpgrade(helper, "negate_field", "max", 4, 16, left, right);
        assertUpgrade(helper, "attr/follow_range", "min", -50, -100, left, right);
        assertUpgrade(helper, "attr/follow_range", "max", 50, 100, left, right);
        assertUpgrade(helper, "attr/interaction_range", "max", 50, 100, left, right);
        assertUpgrade(helper, "stand_training/xp", "max", 1000, 10000, left, right);
        assertUpgrade(helper, "seal_ability", "duration_seconds", 60, 0, right, left);
        assertUpgrade(helper, "seal_ability", "max_abilities", 1, 3, right, left);
        assertUpgrade(helper, "will_forbid", "stand_duration_seconds", 30, 0, right, left);
        assertUpgrade(helper, "recall_stand", "lock_seconds", 3, 10, right, left);
        assertUpgrade(helper, "seal_all", "max_ticks", 0, 1200, right, left);
        assertUpgrade(helper, "stand_training/ability", "max", 50, 90, right, left);
        assertUpgrade(helper, "stand_training/resolve", "max", 50, 90, right, left);

        var sealAll = TheWorldOverHeavenAddon.id("seal_all");
        var leftGrade = TwohCorpseLimits.forParts(sealAll, Set.of(left));
        var rightGrade = TwohCorpseLimits.forParts(sealAll, Set.of(right));
        var fullGrade = TwohCorpseLimits.forParts(sealAll, CorpsePower.allPartIds());
        helper.assertTrue(!leftGrade.gates().get("").available() && rightGrade.gates().get("").available()
                        && rightGrade.gates().get("").requirement().part().equals(right)
                        && !rightGrade.enabled("permanent") && fullGrade.enabled("permanent"),
                "EYE_SPLIT_SEAL: only the right eye grants the timed seal, and the full set grants permanence");
        var alter = TheWorldOverHeavenAddon.id("world_effect_alter");
        for (var missing : CorpsePower.PART_IDS) {
            var ten = new java.util.HashSet<>(CorpsePower.allPartIds());
            ten.remove(missing);
            helper.assertFalse(TwohCorpseLimits.forParts(alter, ten).gates().get("").available(),
                    "Alteration stays locked without " + missing);
        }
        helper.assertTrue(TwohCorpseLimits.forParts(alter, CorpsePower.allPartIds()).gates().get("").available(),
                "The complete corpse unlocks alteration");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_eyes_split")
    public static void legacyEyesRequireBothAndDoNotCountAsPart(GameTestHelper helper) {
        var rule = TwohCorpseLimits.Rule.read(JsonParser.parseString("""
                {
                  "base": {"max": 5},
                  "parts": {"eyes": {"max": 25}},
                  "tiers": [
                    {"require": {"part": "rotp_d4c:saint_corpse_eyes"}, "values": {"legacy_tier": true}}
                  ],
                  "gates": {"legacy_gate": {"part": "eyes"}}
                }
                """).getAsJsonObject());
        helper.assertTrue(rule.usesLegacyEyes(), "EYE_LEGACY_WARN: parser must flag this file for the reload warning");
        for (var held : List.of(Set.of(CorpsePower.LEFT_EYE), Set.of(CorpsePower.RIGHT_EYE),
                Set.of(TwohCorpseLimits.LEGACY_EYES))) {
            var restricted = TwohCorpseLimits.resolve(rule, held, false);
            helper.assertTrue(restricted.number("max", -1) == 5 && !restricted.enabled("legacy_tier")
                            && !restricted.gates().get("legacy_gate").available(),
                    "EYE_LEGACY_BOTH: a single eye or the obsolete item cannot open legacy rules");
        }
        var upgraded = TwohCorpseLimits.resolve(rule, Set.of(CorpsePower.LEFT_EYE, CorpsePower.RIGHT_EYE), false);
        helper.assertTrue(upgraded.number("max", -1) == 25 && upgraded.enabled("legacy_tier")
                        && upgraded.gates().get("legacy_gate").available() && upgraded.upgrades().isEmpty(),
                "EYE_LEGACY_BOTH: two eyes satisfy the old upgrade, explicit tier and gate");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_eyes_split")
    public static void theLegsAreAskedForAsBothOfThem(GameTestHelper helper) {
        var rule = TwohCorpseLimits.Rule.read(JsonParser.parseString("""
                {
                  "base": {"max": 5},
                  "parts": {"legs": {"max": 25}, "left_leg": {"min": 1}},
                  "gates": {"far": {"part": "legs"}}
                }
                """).getAsJsonObject());
        helper.assertFalse(rule.usesLegacyEyes(), "The legs are no old word: nothing to warn of");
        for (var held : List.of(Set.of(CorpsePower.LEFT_LEG), Set.of(CorpsePower.RIGHT_LEG), Set.of(TwohCorpseLimits.LEGS))) {
            var limits = TwohCorpseLimits.resolve(rule, held, false);
            helper.assertTrue(limits.number("max", -1) == 5 && !limits.gates().get("far").available(),
                    "What takes both legs opened with " + held);
        }
        helper.assertValueEqual(TwohCorpseLimits.resolve(rule, Set.of(CorpsePower.LEFT_LEG), false).number("min", -1), 1.0,
                "A single leg has its own step");
        var both = TwohCorpseLimits.resolve(rule, CorpsePower.BOTH_LEGS, false);
        helper.assertTrue(both.number("max", -1) == 25 && both.gates().get("far").available(), "Both legs open nothing");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_eyes_split")
    public static void stackedOverlaysAreCheckedAndPartUpgradesApplyInBitOrder(GameTestHelper helper) {
        boolean rejected = false;
        try {
            TwohCorpseLimits.Rule.read(JsonParser.parseString("""
                    {
                      "base": {"min": 0, "max": 10},
                      "parts": {"head": {"min": 8}},
                      "tiers": [{"require": {"minimum_parts": 2}, "values": {"max": 4}}]
                    }
                    """).getAsJsonObject());
        } catch (IllegalArgumentException expected) {
            rejected = true;
        }
        helper.assertTrue(rejected, "Overlays that are valid alone but reverse min and max when held together were accepted");
        var upgrades = new JsonObject();
        for (int index = 0; index < CorpsePower.PART_IDS.size(); index++) {
            var change = new JsonObject();
            change.addProperty("max", index + 1);
            upgrades.add(CorpsePower.PART_IDS.get(index).toString(), change);
        }
        var json = new JsonObject();
        json.add("parts", upgrades);
        var rule = TwohCorpseLimits.Rule.read(json);
        helper.assertValueEqual(TwohCorpseLimits.resolve(rule, CorpsePower.allPartIds(), false).number("max", -1),
                (double) CorpsePower.PART_IDS.size(),
                "Part upgrades of one key must resolve in wire bit order, the right leg last, on every launch");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_eyes_split")
    public static void corpseWireCarriesElevenUpgradesAndAPairBesideTheTiers(GameTestHelper helper) {
        var id = TheWorldOverHeavenAddon.id("test_eyes");
        var upgrades = new HashMap<ResourceLocation, Map<String, Double>>();
        for (var part : CorpsePower.PART_IDS) upgrades.put(part, Map.of("max", 10D));
        var legacy = new TwohCorpseLimits.Requirement(TwohCorpseLimits.LEGACY_EYES, 0, false);
        var tiers = new ArrayList<TwohCorpseLimits.Tier>();
        tiers.add(new TwohCorpseLimits.Tier(legacy, Map.of("max", 30D)));
        tiers.add(new TwohCorpseLimits.Tier(new TwohCorpseLimits.Requirement(TwohCorpseLimits.LEGS, 0, false), Map.of("max", 40D)));
        for (int count = 1; count <= 9; count++) {
            tiers.add(new TwohCorpseLimits.Tier(new TwohCorpseLimits.Requirement(null, count, false), Map.of()));
        }
        var limits = new TwohCorpseLimits.Limits(Map.of(), upgrades, tiers, Map.of(),
                Map.of("eyes", new TwohCorpseLimits.Gate(legacy, true)));
        var expected = new CorpseLimitsPayload(Map.of(id, limits));
        var buffer = new FriendlyByteBuf(Unpooled.buffer());
        try {
            CorpseLimitsPayload.STREAM_CODEC.encode(buffer, expected);
            helper.assertValueEqual(CorpseLimitsPayload.STREAM_CODEC.decode(buffer), expected,
                    "Eleven independent upgrades and both pairs beside nine tiers round-trip");
        } finally {
            buffer.release();
        }
        upgrades.put(TwohCorpseLimits.LEGACY_EYES, Map.of("max", 20D));
        var tooMany = new TwohCorpseLimits.Limits(Map.of(), upgrades, List.of(), Map.of(), Map.of());
        var invalid = new FriendlyByteBuf(Unpooled.buffer());
        boolean rejected = false;
        try {
            CorpseLimitsPayload.STREAM_CODEC.encode(invalid, new CorpseLimitsPayload(Map.of(id, tooMany)));
            CorpseLimitsPayload.STREAM_CODEC.decode(invalid);
        } catch (DecoderException expectedFailure) {
            rejected = true;
        } finally {
            invalid.release();
        }
        helper.assertTrue(rejected, "A twelfth upgrade must be rejected");
        helper.assertValueEqual(CorpsePowerPayload.maskOf(Set.of(CorpsePower.LEFT_EYE)), 1 << 1, "EYE_MASK_LEFT");
        helper.assertValueEqual(CorpsePowerPayload.maskOf(Set.of(CorpsePower.RIGHT_EYE)), 1 << 9, "EYE_MASK_RIGHT");
        helper.assertValueEqual(CorpsePowerPayload.maskOf(Set.of(TwohCorpseLimits.part("right_arm"))), 1 << 5,
                "EYE_MASK_ARM");
        helper.assertValueEqual(CorpsePowerPayload.maskOf(CorpsePower.allPartIds()), 0x7ff, "EYE_MASK_FULL");
        helper.assertValueEqual(CorpsePowerPayload.maskOf(Set.of(TwohCorpseLimits.LEGACY_EYES)), 0, "EYE_MASK_LEGACY");
        helper.succeed();
    }

    private static void assertUpgrade(GameTestHelper helper, String operation, String field, double base, double full,
            ResourceLocation expectedEye, ResourceLocation otherEye) {
        var id = TheWorldOverHeavenAddon.id(operation);
        helper.assertValueEqual(TwohCorpseLimits.forParts(id, Set.of(otherEye)).number(field, Double.NaN), base,
                "EYE_SPLIT_UPGRADE: the other eye changed " + operation + "/" + field);
        helper.assertValueEqual(TwohCorpseLimits.forParts(id, Set.of(expectedEye)).number(field, Double.NaN), full,
                "EYE_SPLIT_UPGRADE: the required eye did not change " + operation + "/" + field);
    }
}
