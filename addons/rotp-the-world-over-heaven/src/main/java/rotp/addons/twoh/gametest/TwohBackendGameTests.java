package rotp.addons.twoh;

import java.math.BigDecimal;
import java.util.Arrays;

import io.netty.buffer.Unpooled;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.TwohTimeStop;
import rotp.addons.twoh.net.AscensionFxPayload;
import rotp.addons.twoh.net.OverwriteChargePayload;
import rotp.addons.twoh.net.SoulEnergyPayload;
import rotp.addons.twoh.net.TouchMarksPayload;
import rotp.addons.twoh.net.TwohOvertimePayload;
import rotp.core.api.timestop.TimeStopAudioContext;
import rotp.core.api.timestop.TimeStopAudioCue;
import rotp.core.api.timestop.TimeStopAudioDecision;
import rotp.core.api.timestop.TimeStopBehaviorPolicies;
import rotp.core.core.JojoMod;
import rotp.core.powersystem.standpower.StandUtil;
import rotp.core.subsystems.uniqueness.StandFamilies;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.level.GameType;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TwohBackendGameTests {
    private TwohBackendGameTests() {}

    @GameTest(template = "empty")
    public static void b1StandRegistrationFamilyAndArrow(GameTestHelper helper) {
        var stand = TheWorldOverHeavenAddon.TWOH.get();
        helper.assertTrue(stand.getId().equals(TheWorldOverHeavenAddon.STAND_ID), "Wrong TWOH stand id");
        helper.assertTrue(StandUtil.standsForPlayerArrow().noneMatch(type -> type == stand), "TWOH entered the arrow pool");
        var stats = stand.getStandStats();
        helper.assertTrue(stats.power() == 22 && stats.power(1) == 35 && stats.speed() == 18 && stats.speed(1) == 23
                && stats.rangeEffective() == 6 && stats.rangeMax() == 12 && stats.durability() == 17
                && stats.durability(1) == 21 && stats.precision() == 20 && stats.randomWeight() == 0, "TWOH stats");
        var policy = TwohTimeStop.progression();
        helper.assertTrue(policy.humanMaxTicks() == 200 && policy.enhancedMaxTicks() == 360
                && policy.learningPerTick() == 0.25F, "TWOH learned caps and growth");
        var families = StandFamilies.families().familyOfMember();
        var worldFamily = families.get(JojoMod.resLoc("the_world"));
        helper.assertTrue(worldFamily != null && worldFamily.equals(families.get(stand.getId())), "Missing shared Stand family");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void o23OvertimeUsesLinearStepsAndCarriesRealmFractions(GameTestHelper helper) {
        int[] seconds = {5, 10, 20, 30, 40, 60};
        long[] totals = {10, 30, 100, 210, 360, 780};
        long[] realmTotals = {1, 3, 10, 21, 36, 78};
        int checkpoint = 0;
        long total = 0L;
        long realmTotal = 0L;
        BigDecimal carry = BigDecimal.ZERO;
        for (int k = 0; k < seconds[seconds.length - 1]; k++) {
            long rate = TwohTimeStop.overtimeCost(2, 5, k);
            var realmPayment = TwohOvertimePricing.quote(rate, 1.0, 0.1, carry);
            total += rate;
            realmTotal += realmPayment.souls();
            carry = realmPayment.carry();
            if (k + 1 == seconds[checkpoint]) {
                helper.assertValueEqual(total, totals[checkpoint], "Overtime total after " + (k + 1) + " seconds");
                helper.assertValueEqual(realmTotal, realmTotals[checkpoint], "Realm-price total after " + (k + 1) + " seconds");
                checkpoint++;
            }
        }
        helper.assertValueEqual(TwohTimeStop.overtimeCost(2, 5, 4), 2L, "Base rate before the first step");
        helper.assertValueEqual(TwohTimeStop.overtimeCost(2, 5, 5), 4L, "First price step");
        helper.assertValueEqual(TwohTimeStop.overtimeCost(2, 5, 10), 6L, "Second price step");
        long largeBase = Long.MAX_VALUE / 2;
        helper.assertValueEqual(TwohTimeStop.overtimeCost(largeBase, 1, 1), Long.MAX_VALUE - 1,
                "Largest tested in-range product");
        helper.assertValueEqual(TwohTimeStop.overtimeCost(largeBase, 1, 2), Long.MAX_VALUE,
                "The price must saturate at long maximum");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void timeStopStartVoiceUsesTwohShout(GameTestHelper helper) {
        var player = helper.makeMockPlayer(GameType.SURVIVAL);
        var voice = new TimeStopAudioContext(TimeStopAudioCue.START_VOICE, player, null, null, null, true);
        var sound = new TimeStopAudioContext(TimeStopAudioCue.START_SOUND, player, null, null, null, true);
        var decision = TimeStopBehaviorPolicies.resolveAudio(TheWorldOverHeavenAddon.STAND_ID, voice);
        helper.assertTrue(decision.kind() == TimeStopAudioDecision.Kind.SOUND
                && decision.sound() == TheWorldOverHeavenAddon.sound("the_world_shout"), "Wrong TWOH time-stop voice");
        helper.assertTrue(TimeStopBehaviorPolicies.resolveAudio(TheWorldOverHeavenAddon.STAND_ID, sound).kind()
                == TimeStopAudioDecision.Kind.PASS, "TWOH replaced the core time-stop sound selector");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void b21PayloadCodecs(GameTestHelper helper) {
        var souls = new SoulEnergyPayload(Long.MAX_VALUE, -2, 5_000_000_000L, 97);
        helper.assertTrue(souls.equals(roundTrip(SoulEnergyPayload.STREAM_CODEC, souls)), "Active soul packet fields");
        var idle = new SoulEnergyPayload(0, 0, 0, -1);
        helper.assertTrue(idle.equals(roundTrip(SoulEnergyPayload.STREAM_CODEC, idle)), "Idle soul packet fields");

        var marks = roundTrip(TouchMarksPayload.STREAM_CODEC, new TouchMarksPayload(new int[]{2, 5}, new long[]{500, 800}));
        helper.assertTrue(Arrays.equals(marks.entityIds(), new int[]{2, 5})
                && Arrays.equals(marks.expiryGameTimes(), new long[]{500, 800}), "Mark packet fields");

        var charge = roundTrip(OverwriteChargePayload.STREAM_CODEC, new OverwriteChargePayload(
                3, 10_000L, 75, 26, true, new int[]{7, 23}, true));
        helper.assertTrue(charge.mode() == 3 && charge.cost() == 10_000 && charge.requiredTicks() == 75
                && charge.heldTicks() == 26 && charge.affordable() && charge.end()
                && Arrays.equals(charge.targetIds(), new int[]{7, 23}), "Provisional charge packet fields");

        var fx = new AscensionFxPayload(1, 8, 2000L, 60);
        helper.assertTrue(fx.equals(roundTrip(AscensionFxPayload.STREAM_CODEC, fx)), "Ascension packet fields");
        var overtime = new TwohOvertimePayload(TwohOvertimePayload.Kind.TIME_STOP, true, 3, 0, 5, 3, true, 12, 0);
        helper.assertValueEqual(roundTrip(TwohOvertimePayload.STREAM_CODEC, overtime), overtime, "Active overtime payload");
        var overtimeEnd = new TwohOvertimePayload(TwohOvertimePayload.Kind.REALM, false, 0, 0, 10, 0, false,
                Long.MAX_VALUE, 66);
        helper.assertValueEqual(roundTrip(TwohOvertimePayload.STREAM_CODEC, overtimeEnd), overtimeEnd,
                "Overtime end payload with a refund");
        helper.succeed();
    }

    private static <T> T roundTrip(StreamCodec<FriendlyByteBuf, T> codec, T packet) {
        var buffer = new FriendlyByteBuf(Unpooled.buffer());
        try {
            codec.encode(buffer, packet);
            T decoded = codec.decode(buffer);
            if (buffer.isReadable()) {
                throw new AssertionError("Trailing bytes in TWOH payload");
            }
            return decoded;
        }
        finally {
            buffer.release();
        }
    }
}
