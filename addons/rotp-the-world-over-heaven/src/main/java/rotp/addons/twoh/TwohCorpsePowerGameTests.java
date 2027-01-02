package rotp.addons.twoh;

import java.util.List;
import java.util.Set;

import io.netty.buffer.Unpooled;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.twoh.net.CorpsePowerPayload;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TwohCorpsePowerGameTests {
    private TwohCorpsePowerGameTests() {}

    @GameTest(template = "empty", batch = "twohCorpsePower")
    public static void b30CorpsePowerScaleMatchesTable(GameTestHelper helper) {
        assertTableColumn(helper, new TwohCorpsePower(0, 2.0, 5),
                new Expected(false, 8, 8.0, 1.0, 400, 32, 8, 900,
                        3.0, 100, 2.5, 200, 0, 2400, 1200, 0.9));
        assertTableColumn(helper, new TwohCorpsePower(5, 2.0, 5),
                new Expected(true, 20, 17.1875, 0.655, 262, 78, 14, 2050,
                        8.75, 215, 5.375, 430, 80, 600, 3500, 1.245));
        assertTableColumn(helper, new TwohCorpsePower(10, 2.0, 5),
                new Expected(true, 27, 21.811563, 0.433045, 173, 108, 17, 2790,
                        12.449251, 289, 7.224625, 578, 117, 600, 4980, 1.466955));
        assertTableColumn(helper, new TwohCorpsePower(11, 2.0, 5),
                new Expected(true, 28, 22.514688, 0.399295, 160, 112, 18, 2902,
                        13.011751, 300, 7.505875, 600, 123, 600, 5205, 1.500705));
        assertTableColumn(helper, new TwohCorpsePower(11, 1.0, 5),
                new Expected(true, 18, 16.257344, 0.699647, 280, 72, 13, 1901,
                        8.005875, 200, 5.002938, 400, 123, 798, 3202, 1.200353));
        helper.succeed();
    }

    // The owner, R778: no cap, each part adds less than the one before, and the first five add the most.
    @GameTest(template = "empty", batch = "twohCorpsePower")
    public static void everyPartAddsLessThanTheOneBefore(GameTestHelper helper) {
        double[] effective = {0, 1.25, 2.45, 3.6, 4.7, 5.75, 6.65, 7.453571, 8.179378, 8.841143, 9.449251, 10.011751};
        helper.assertValueEqual(effective.length, CorpsePower.PART_COUNT + 1, "Every count has its number here");
        for (int parts = 0; parts < effective.length; parts++) {
            assertNear(helper, TwohCorpsePower.effectiveParts(parts), effective[parts], parts + " parts count for");
        }
        for (int parts = 1; parts <= 20; parts++) {
            double added = TwohCorpsePower.effectiveParts(parts) - TwohCorpsePower.effectiveParts(parts - 1);
            double next = TwohCorpsePower.effectiveParts(parts + 1) - TwohCorpsePower.effectiveParts(parts);
            helper.assertTrue(next > 0 && next < added, "Part " + (parts + 1) + " adds " + next + " after " + added);
        }
        for (double scale : new double[] {0.5, 1, 2, 4}) {
            for (int parts = 1; parts <= CorpsePower.PART_COUNT; parts++) {
                var less = new TwohCorpsePower(parts - 1, scale, 5);
                var more = new TwohCorpsePower(parts, scale, 5);
                helper.assertTrue(more.lightningBolts() >= less.lightningBolts() && more.markCapacity() >= less.markCapacity()
                                && more.maxOverwritesPerTarget() >= less.maxOverwritesPerTarget()
                                && more.hazeTicks() >= less.hazeTicks() && more.traceTicks() >= less.traceTicks()
                                && more.cooldownTicks(400) <= less.cooldownTicks(400),
                        "Part " + parts + " takes something away at scale " + scale);
            }
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohCorpsePower")
    public static void b30CorpsePowerFloorsAndFullPowerThreshold(GameTestHelper helper) {
        var biggest = new TwohCorpsePower(11, 4.0, 5);
        assertNear(helper, biggest.cooldownMultiplier(), 0.25, "Cooldown multiplier floor");
        assertNear(helper, biggest.overwriteChargeMultiplier(), 0.25, "Overwrite charge multiplier floor");
        helper.assertValueEqual(biggest.cooldownTicks(400), 100, "Cooldown floor in ticks");

        for (int parts = 5; parts <= 11; parts++) {
            helper.assertValueEqual(new TwohCorpsePower(parts, 2.0, 5).passiveSoulIntervalTicks(2400), 600L,
                    "Passive soul interval floor at " + parts + " parts");
        }

        var below = new TwohCorpsePower(6, 2.0, 7);
        helper.assertTrue(!below.fullPower(), "Six parts reached a configured threshold of seven");
        assertNear(helper, below.lightningDamage(), 14.65, "Non-red damage below the configured threshold");
        helper.assertValueEqual(below.hazeTicks(), 0, "Haze below the threshold");

        var at = new TwohCorpsePower(7, 2.0, 7);
        helper.assertTrue(at.fullPower(), "Seven parts did not reach a configured threshold of seven");
        assertNear(helper, at.lightningDamage(), 19.316964, "Red damage at the configured threshold");
        helper.assertValueEqual(at.hazeTicks(), 97, "Haze bonus counts parts above five");

        var earlier = new TwohCorpsePower(4, 2.0, 4);
        helper.assertTrue(earlier.fullPower(), "Four parts did not reach a configured threshold of four");
        helper.assertValueEqual(earlier.hazeTicks(), 80, "Base haze duration below five parts");
        helper.succeed();
    }

    private static void assertTableColumn(GameTestHelper helper, TwohCorpsePower power, Expected expected) {
        String column = power.parts() + " parts at scale " + power.scale();
        helper.assertValueEqual(power.fullPower(), expected.fullPower(), "Full power for " + column);
        helper.assertValueEqual(power.lightningBolts(), expected.lightningBolts(), "Lightning bolts for " + column);
        assertNear(helper, power.lightningDamage(), expected.lightningDamage(), "Lightning damage for " + column);
        assertNear(helper, power.cooldownMultiplier(), expected.timeMultiplier(), "Cooldown multiplier for " + column);
        helper.assertValueEqual(power.cooldownTicks(400), expected.cooldownTicks(), "Cooldown ticks for " + column);
        assertNear(helper, power.overwriteChargeMultiplier(), expected.timeMultiplier(), "Overwrite charge for " + column);
        helper.assertValueEqual(power.markCapacity(), expected.markCapacity(), "Mark capacity for " + column);
        helper.assertValueEqual(power.maxOverwritesPerTarget(), expected.maxOverwrites(), "Overwrite cap for " + column);
        helper.assertValueEqual(power.realmFreeTicks(), expected.realmFreeTicks(), "Realm free time for " + column);
        assertNear(helper, power.windPressureReach(), expected.windReach(), "Wind pressure reach for " + column);
        helper.assertValueEqual(power.heavyPoisonTicks(), expected.heavyPoisonTicks(), "Heavy poison for " + column);
        assertNear(helper, power.darkFogRadius(), expected.fogRadius(), "Dark fog radius for " + column);
        helper.assertValueEqual(power.erosionTicks(), expected.erosionTicks(), "Erosion for " + column);
        helper.assertValueEqual(power.hazeTicks(), expected.hazeTicks(), "Haze for " + column);
        helper.assertValueEqual(power.passiveSoulIntervalTicks(2400), (long) expected.passiveTicks(),
                "Passive soul interval for " + column);
        helper.assertValueEqual(power.traceTicks(), expected.traceTicks(), "Trace length for " + column);
        assertNear(helper, power.whirlwindLift(), expected.whirlwindLift(), "Whirlwind lift for " + column);
    }

    private static void assertNear(GameTestHelper helper, double actual, double expected, String label) {
        // the expected numbers have six places, and the damage is a float
        helper.assertTrue(Math.abs(actual - expected) <= 2.0e-6, label + " expected " + expected + " but got " + actual);
    }

    private record Expected(
            boolean fullPower, int lightningBolts, double lightningDamage,
            double timeMultiplier, int cooldownTicks, int markCapacity, int maxOverwrites, int realmFreeTicks,
            double windReach, int heavyPoisonTicks, double fogRadius, int erosionTicks, int hazeTicks,
            int passiveTicks, int traceTicks, double whirlwindLift) {}

    @GameTest(template = "empty", batch = "twohA50CorpsePayload")
    public static void a50CorpsePartMaskUsesD4cOrder(GameTestHelper helper) {
        List<String> names = List.of("ears", "left_eye", "head", "heart", "left_arm", "right_arm", "left_leg", "thorax", "spine", "right_eye", "right_leg");
        List<ResourceLocation> parts = names.stream()
                .map(name -> ResourceLocation.fromNamespaceAndPath("rotp_d4c", "saint_corpse_" + name))
                .toList();

        for (int bit = 0; bit < parts.size(); bit++) {
            helper.assertValueEqual(CorpsePowerPayload.maskOf(Set.of(parts.get(bit))), 1 << bit,
                    "A50 part-mask bit for " + parts.get(bit));
        }
        helper.assertValueEqual(CorpsePowerPayload.maskOf(Set.copyOf(parts)), 0x7ff, "A50 all eleven part-mask bits");
        helper.assertValueEqual(CorpsePowerPayload.maskOf(Set.of()), 0, "A50 empty corpse part mask");
        helper.assertValueEqual(CorpsePowerPayload.RIGHT_ARM, 1 << 5, "A50 right-arm mask constant");

        var mixed = Set.of(parts.get(3), parts.get(8),
                ResourceLocation.fromNamespaceAndPath("other_addon", "saint_corpse_right_arm"),
                ResourceLocation.fromNamespaceAndPath("rotp_d4c", "saint_corpse_tail"),
                ResourceLocation.fromNamespaceAndPath("rotp_d4c", "saint_corpse_legs"));
        helper.assertValueEqual(CorpsePowerPayload.maskOf(mixed), (1 << 3) | (1 << 8),
                "A50 part mask ignores foreign and unknown IDs and the pair of legs");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohA50CorpsePayload")
    public static void a50CorpsePartMaskWireRoundTrip(GameTestHelper helper) {
        var buffer = new FriendlyByteBuf(Unpooled.buffer());
        try {
            var expected = new CorpsePowerPayload(3, false, 0x205);
            CorpsePowerPayload.STREAM_CODEC.encode(buffer, expected);

            helper.assertValueEqual(buffer.readVarInt(), 3, "A50 wire corpse count first");
            helper.assertTrue(!buffer.readBoolean(), "A50 wire full-power flag second");
            helper.assertValueEqual(buffer.readVarInt(), 0x205, "A50 wire part mask after full-power flag");
            helper.assertTrue(!buffer.isReadable(), "A50 corpse payload has trailing wire data");

            buffer.readerIndex(0);
            helper.assertValueEqual(CorpsePowerPayload.STREAM_CODEC.decode(buffer), expected,
                    "A50 corpse payload round-trip preserves a nonzero part mask");
        } finally {
            buffer.release();
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohA45CorpsePayload")
    public static void b29CorpsePayloadsRoundTrip(GameTestHelper helper) {
        var buffer = new FriendlyByteBuf(Unpooled.buffer());
        try {
            for (int parts : new int[] {0, 4, 5, 10, 11}) {
                var expected = new CorpsePowerPayload(parts, parts >= 5);
                CorpsePowerPayload.STREAM_CODEC.encode(buffer, expected);
                helper.assertValueEqual(CorpsePowerPayload.STREAM_CODEC.decode(buffer),
                        expected, "Holder corpse payload");
                buffer.clear();
            }
            for (boolean full : new boolean[] {false, true}) {
                var expected = new rotp.addons.twoh.net.StandFullPowerPayload(4170, full);
                rotp.addons.twoh.net.StandFullPowerPayload.STREAM_CODEC.encode(buffer, expected);
                helper.assertValueEqual(rotp.addons.twoh.net.StandFullPowerPayload.STREAM_CODEC.decode(buffer),
                        expected, "Tracker full-power payload");
                buffer.clear();
            }
        } finally {
            buffer.release();
        }
        helper.succeed();
    }
}
