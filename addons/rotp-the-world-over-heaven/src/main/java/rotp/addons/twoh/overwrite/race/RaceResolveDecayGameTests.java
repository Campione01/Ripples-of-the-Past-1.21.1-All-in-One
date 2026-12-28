package rotp.addons.twoh.overwrite.race;

import java.util.Map;
import java.util.UUID;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.connection.ConnectionType;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.TwohConfig;
import rotp.addons.twoh.TwohSoulEnergy;
import rotp.addons.twoh.TwohTestIsolation;
import rotp.addons.twoh.overwrite.IndividualTimeOverwrite;
import rotp.addons.twoh.overwrite.OverwriteMarks;
import rotp.addons.twoh.overwrite.OverwriteStates;
import rotp.addons.twoh.overwrite.race.RaceOrder.Field;
import rotp.addons.twoh.overwrite.race.RaceOrder.Operation;
import rotp.addons.twoh.overwrite.race.RaceOverwrites.Code;
import rotp.addons.twoh.overwrite.race.ResolveDecay.Reading;
import rotp.core.init.power.ModStands;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.type.StandType;
import rotp.core.subsystems.uniqueness.StandUniqueness;

/**
 * UF4-DS-D01 (R773f4, the real client): writing a Stand's resolve gauge while it still decays came back as a changed
 * quote, since the price the player confirmed was made from a gauge the core takes 2 units off each tick. The write now
 * stands at the confirmed price when decay alone moved the gauge, and every other change of the quote stays one.
 * The decay is the core's own (ResolveCounter.tick, run in the test); the time between is the confirmed reading's age.
 * A holder whose individual time runs faster than the server's takes that decay once for each tick it runs: the rate of
 * its clock is part of the reading, and the decay it allows grows with it.
 */
@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class RaceResolveDecayGameTests {
    private static final long FUNDS = 20_000;
    /** The charge the tests hold unless they say another: three seconds, so the decay of 160 ticks counts at most. */
    private static final int CHARGE = 60;

    private RaceResolveDecayGameTests() {}

    private record Scene(StandPower power, float bar, RaceJobs.Edit edit, RaceJobs.Quote armed, Reading confirmed) {}

    private static RaceJobs.Edit resolveTo(ResourceLocation stand, double percent) {
        return new RaceJobs.Train(new RaceOrder(Operation.STAND_RESOLVE, stand, 0, "", Map.of(Field.RESOLVE, percent)));
    }

    private static void decay(StandPower power, int ticks) {
        for (int tick = 0; tick < ticks; tick++) {
            power.resolveCounter.tick(power);
        }
    }

    private static Reading earlier(Reading reading, long ticks) {
        return new Reading(reading.gameTime() - ticks, reading.percent(), reading.span(), reading.rate());
    }

    private static boolean usesCoreClock(GameTestHelper helper) {
        if (IndividualTimeOverwrite.available()) return true;
        helper.assertTrue(!Boolean.getBoolean("rotp.twoh.gametest.requirePersonalClock"),
                "The core personal clock is required for this test");
        helper.succeed();
        return false;
    }

    private static void clearClock(LivingEntity target) {
        var record = IndividualTimeOverwrite.state(target);
        if (record != null) OverwriteStates.restore(target, record.id());
    }

    private static Scene confirm(GameTestHelper helper, Fixture author, StandPower power, RaceJobs.Edit edit, LivingEntity target) {
        float bar = power.resolveCounter.getMaxResolveValue(power);
        power.resolveCounter.setResolveValue(power, bar * 0.40F);
        power.resolveCounter.noResolveDecayTicks = 0;
        var armed = RaceJobs.preview(author, target, edit);
        var confirmed = RaceJobs.reading(target, edit);
        helper.assertTrue(armed.code() == Code.OK && confirmed != null && confirmed.span() == bar
                        && Math.abs(confirmed.percent() - 40) < 1e-6 && confirmed.gameTime() == target.level().getGameTime(),
                "D01_PREMISE: the gauge at 40 percent was not quoted and read: " + armed + " " + confirmed);
        return new Scene(power, bar, edit, armed, confirmed);
    }

    private static Scene confirmOther(GameTestHelper helper, Fixture actor, Fixture target) {
        actor.author();
        StandPower power = target.stand(ModStands.THE_WORLD.get());
        helper.assertTrue(OverwriteMarks.contact(actor, target), "Fixture could not mark the other player");
        var stand = ModStands.THE_WORLD.getId();
        return confirm(helper, actor, power, resolveTo(stand, 50), target);
    }

    @GameTest(template = "empty", batch = "twohResolveDecay")
    public static void aGaugeThatDecayedSinceTheConfirmedPriceIsWrittenAtThatPrice(GameTestHelper helper) {
        try (Fixture actor = new Fixture(helper, "ResolveActor"); Fixture target = new Fixture(helper, "ResolveHolder")) {
            Scene scene = confirmOther(helper, actor, target);
            decay(scene.power(), 100);
            var now = RaceJobs.preview(actor, target, scene.edit());
            helper.assertTrue(now.code() == Code.OK && now.souls() > scene.armed().souls(),
                    "D01_PREMISE: a hundred ticks of decay did not make the quote dearer: " + now + " against " + scene.armed());
            Reading confirmed = earlier(scene.confirmed(), 100);
            helper.assertTrue(RaceJobs.holds(actor, target, scene.edit(), scene.armed(), confirmed, CHARGE) == Code.OK,
                    "D01 a gauge that only decayed was a changed quote when the charge began");
            long funds = TwohSoulEnergy.get(actor);
            helper.assertTrue(RaceJobs.release(actor, target, scene.edit(), scene.armed(), confirmed, CHARGE) == Code.OK,
                    "D01 a gauge that only decayed was a changed quote when the write was released");
            helper.assertTrue(TwohSoulEnergy.get(actor) == funds - scene.armed().souls(),
                    "D01 the write did not charge the price the player confirmed: " + (funds - TwohSoulEnergy.get(actor))
                            + " instead of " + scene.armed().souls() + " (the decayed gauge would cost " + now.souls() + ")");
            helper.assertTrue(scene.power().resolveCounter.getResolveValue() == scene.bar() / 2,
                    "D01 the gauge was not written to the half of its bar the player asked for: "
                            + scene.power().resolveCounter.getResolveValue());
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohResolveDecay")
    public static void theAuthorsOwnStandIsWrittenAtTheConfirmedPriceToo(GameTestHelper helper) {
        try (Fixture actor = new Fixture(helper, "ResolveSelf")) {
            actor.author();
            StandPower power = StandPower.get(actor);
            var stand = TheWorldOverHeavenAddon.TWOH.getId();
            Scene scene = confirm(helper, actor, power, resolveTo(stand, 50), actor);
            decay(power, 60);
            Reading confirmed = earlier(scene.confirmed(), 60);
            long funds = TwohSoulEnergy.get(actor);
            helper.assertTrue(RaceJobs.release(actor, actor, scene.edit(), scene.armed(), confirmed, CHARGE) == Code.OK
                            && TwohSoulEnergy.get(actor) == funds - scene.armed().souls()
                            && power.resolveCounter.getResolveValue() == scene.bar() / 2,
                    "D01 the author's own decaying gauge was not written at the confirmed price");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohResolveDecay")
    public static void withoutTheConfirmedReadingAChangedGaugeIsStillAChangedQuote(GameTestHelper helper) {
        try (Fixture actor = new Fixture(helper, "ResolveActor"); Fixture target = new Fixture(helper, "ResolveHolder")) {
            Scene scene = confirmOther(helper, actor, target);
            decay(scene.power(), 100);
            float gauge = scene.power().resolveCounter.getResolveValue();
            long funds = TwohSoulEnergy.get(actor);
            helper.assertTrue(RaceJobs.holds(actor, target, scene.edit(), scene.armed(), null, CHARGE) == Code.QUOTE_CHANGED
                            && RaceJobs.release(actor, target, scene.edit(), scene.armed()) == Code.QUOTE_CHANGED
                            && RaceJobs.release(actor, target, scene.edit(), scene.armed(), null, CHARGE) == Code.QUOTE_CHANGED,
                    "D01 a quote with no confirmed reading stood over a gauge that changed");
            helper.assertTrue(TwohSoulEnergy.get(actor) == funds && scene.power().resolveCounter.getResolveValue() == gauge,
                    "D01 a changed quote still charged or wrote");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohResolveDecay")
    public static void aGaugeThatLostMoreThanDecayTakesIsAChangedQuote(GameTestHelper helper) {
        try (Fixture actor = new Fixture(helper, "ResolveActor"); Fixture target = new Fixture(helper, "ResolveHolder")) {
            Scene scene = confirmOther(helper, actor, target);
            decay(scene.power(), 100);
            Reading confirmed = earlier(scene.confirmed(), 10);
            float gauge = scene.power().resolveCounter.getResolveValue();
            long funds = TwohSoulEnergy.get(actor);
            helper.assertTrue(RaceJobs.holds(actor, target, scene.edit(), scene.armed(), confirmed, CHARGE) == Code.QUOTE_CHANGED
                            && RaceJobs.release(actor, target, scene.edit(), scene.armed(), confirmed, CHARGE) == Code.QUOTE_CHANGED,
                    "D01 a gauge that lost 8 percent in ten ticks (decay takes 0.8) was taken for decay");
            helper.assertTrue(TwohSoulEnergy.get(actor) == funds && scene.power().resolveCounter.getResolveValue() == gauge,
                    "D01 a changed quote still charged or wrote");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohResolveDecay")
    public static void aGaugeThatGrewIsAChangedQuote(GameTestHelper helper) {
        try (Fixture actor = new Fixture(helper, "ResolveActor"); Fixture target = new Fixture(helper, "ResolveHolder")) {
            Scene scene = confirmOther(helper, actor, target);
            scene.power().resolveCounter.setResolveValue(scene.power(), scene.bar() * 0.45F);
            Reading confirmed = earlier(scene.confirmed(), 100);
            long funds = TwohSoulEnergy.get(actor);
            helper.assertTrue(RaceJobs.holds(actor, target, scene.edit(), scene.armed(), confirmed, CHARGE) == Code.QUOTE_CHANGED
                            && RaceJobs.release(actor, target, scene.edit(), scene.armed(), confirmed, CHARGE) == Code.QUOTE_CHANGED,
                    "D01 a gauge that grew from 40 to 45 percent was taken for decay");
            helper.assertTrue(TwohSoulEnergy.get(actor) == funds && scene.power().resolveCounter.getResolveValue() == scene.bar() * 0.45F,
                    "D01 a changed quote still charged or wrote");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohResolveDecay")
    public static void aConfirmedPriceIsNotHeldPastTheWindowOrOverAnotherBar(GameTestHelper helper) {
        try (Fixture actor = new Fixture(helper, "ResolveActor"); Fixture target = new Fixture(helper, "ResolveHolder")) {
            Scene scene = confirmOther(helper, actor, target);
            decay(scene.power(), 100);
            Reading old = earlier(scene.confirmed(), 601);
            Reading otherBar = new Reading(scene.confirmed().gameTime() - 100, scene.confirmed().percent(), scene.bar() / 4);
            long funds = TwohSoulEnergy.get(actor);
            helper.assertTrue(RaceJobs.holds(actor, target, scene.edit(), scene.armed(), old, CHARGE) == Code.QUOTE_CHANGED
                            && RaceJobs.holds(actor, target, scene.edit(), scene.armed(), otherBar, CHARGE) == Code.QUOTE_CHANGED
                            && RaceJobs.release(actor, target, scene.edit(), scene.armed(), old, CHARGE) == Code.QUOTE_CHANGED
                            && RaceJobs.release(actor, target, scene.edit(), scene.armed(), otherBar, CHARGE) == Code.QUOTE_CHANGED
                            && TwohSoulEnergy.get(actor) == funds,
                    "D01 a confirmed price was held past thirty seconds or over a bar of another size");
            helper.assertTrue(RaceJobs.holds(actor, target, scene.edit(), scene.armed(), earlier(scene.confirmed(), 600), CHARGE) == Code.OK,
                    "D01 a confirmed price was not held for thirty seconds");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohResolveDecay")
    public static void anotherChangeOfThePriceIsNotHiddenBehindTheDecay(GameTestHelper helper) {
        double multiplier = TwohConfig.SOUL_COST_MULTIPLIER.get();
        try (Fixture actor = new Fixture(helper, "ResolveActor"); Fixture target = new Fixture(helper, "ResolveHolder")) {
            Scene scene = confirmOther(helper, actor, target);
            TwohConfig.SOUL_COST_MULTIPLIER.set(multiplier * 2);
            var dearer = RaceJobs.preview(actor, target, scene.edit());
            helper.assertTrue(dearer.code() == Code.OK && dearer.souls() > scene.armed().souls(),
                    "D01_PREMISE: doubling the soul cost multiplier did not make the quote dearer: " + dearer + " against " + scene.armed());
            Reading confirmed = earlier(scene.confirmed(), 100);
            decay(scene.power(), 100);
            float gauge = scene.power().resolveCounter.getResolveValue();
            long funds = TwohSoulEnergy.get(actor);
            helper.assertTrue(RaceJobs.holds(actor, target, scene.edit(), scene.armed(), confirmed, CHARGE) == Code.QUOTE_CHANGED
                            && RaceJobs.release(actor, target, scene.edit(), scene.armed(), confirmed, CHARGE) == Code.QUOTE_CHANGED,
                    "D01 a price that rose for another reason stood because the gauge also decayed");
            helper.assertTrue(TwohSoulEnergy.get(actor) == funds && scene.power().resolveCounter.getResolveValue() == gauge,
                    "D01 a changed quote still charged or wrote");
        } finally {
            TwohConfig.SOUL_COST_MULTIPLIER.set(multiplier);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohResolveDecay")
    public static void aRefusalOfAnotherKindIsToldAsItself(GameTestHelper helper) {
        try (Fixture actor = new Fixture(helper, "ResolveActor"); Fixture target = new Fixture(helper, "ResolveHolder")) {
            Scene scene = confirmOther(helper, actor, target);
            decay(scene.power(), 100);
            Reading confirmed = earlier(scene.confirmed(), 100);
            helper.assertTrue(OverwriteMarks.forget(actor, target.getUUID()), "Fixture could not forget the mark");
            long funds = TwohSoulEnergy.get(actor);
            helper.assertTrue(RaceJobs.holds(actor, target, scene.edit(), scene.armed(), confirmed, CHARGE) == Code.NEEDS_MARK
                            && RaceJobs.release(actor, target, scene.edit(), scene.armed(), confirmed, CHARGE) == Code.NEEDS_MARK
                            && TwohSoulEnergy.get(actor) == funds,
                    "D01 the mark of the target was lost and the refusal was not its own");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohResolveDecay")
    public static void onlyTheGaugeKeepsItsConfirmedPrice(GameTestHelper helper) {
        try (Fixture actor = new Fixture(helper, "ResolveActor"); Fixture target = new Fixture(helper, "ResolveHolder")) {
            actor.author();
            StandPower power = target.stand(ModStands.THE_WORLD.get());
            helper.assertTrue(OverwriteMarks.contact(actor, target), "Fixture could not mark the other player");
            var stand = ModStands.THE_WORLD.getId();
            var experience = new RaceJobs.Train(new RaceOrder(Operation.STAND_XP, stand, 0, "", Map.of(Field.XP, 100D)));
            power.getCurTypeData().setExp(20, power);
            var armed = RaceJobs.preview(actor, target, experience);
            helper.assertTrue(armed.code() == Code.OK && RaceJobs.reading(target, experience) == null,
                    "D01 an order of experience was read as a gauge: " + armed + " " + RaceJobs.reading(target, experience));
            power.getCurTypeData().setExp(30, power);
            Reading gauge = new Reading(target.level().getGameTime() - 1, 40, power.resolveCounter.getMaxResolveValue(power));
            long funds = TwohSoulEnergy.get(actor);
            helper.assertTrue(RaceJobs.holds(actor, target, experience, armed, gauge, CHARGE) == Code.QUOTE_CHANGED
                            && RaceJobs.release(actor, target, experience, armed, gauge, CHARGE) == Code.QUOTE_CHANGED
                            && TwohSoulEnergy.get(actor) == funds && power.getCurTypeData().getExp() == 30,
                    "D01 a confirmed gauge reading let an order of experience stand over a changed quote");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohResolveDecay")
    public static void theCoreDecayIsTheOneTheRuleTakesOff(GameTestHelper helper) {
        try (Fixture actor = new Fixture(helper, "ResolveActor"); Fixture target = new Fixture(helper, "ResolveHolder")) {
            Scene scene = confirmOther(helper, actor, target);
            float before = scene.power().resolveCounter.getResolveValue();
            decay(scene.power(), 100);
            float lost = before - scene.power().resolveCounter.getResolveValue();
            helper.assertTrue(lost == ResolveDecay.UNITS_PER_TICK * 100,
                    "D01_CORE: the core no longer takes " + ResolveDecay.UNITS_PER_TICK + " units off a gauge a tick: 100 ticks took " + lost);
            var then = new Reading(0, 100.0 * before / scene.bar(), scene.bar());
            var now = new Reading(100, 100.0 * scene.power().resolveCounter.getResolveValue() / scene.bar(), scene.bar());
            helper.assertTrue(ResolveDecay.decayedOnly(then, now, CHARGE) && !ResolveDecay.decayedOnly(new Reading(1, then.percent(), then.span()), now, CHARGE),
                    "D01_CORE: what the core took in a hundred ticks is not what the rule allows in exactly a hundred ticks");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohResolveDecay")
    public static void aGaugeOnADoubledClockThatLostTwiceTheDecayIsWrittenAtThePriceConfirmed(GameTestHelper helper) {
        if (!usesCoreClock(helper)) return;
        try (Fixture actor = new Fixture(helper, "ResolveActor"); Fixture target = new Fixture(helper, "ResolveHolder")) {
            actor.author();
            StandPower power = target.stand(ModStands.THE_WORLD.get());
            helper.assertTrue(OverwriteMarks.contact(actor, target), "Fixture could not mark the other player");
            helper.assertTrue(IndividualTimeOverwrite.write(actor, target, 2, 0, null),
                    "D01_PREMISE: the holder's clock was not raised to x2");
            Scene scene = confirm(helper, actor, power, resolveTo(ModStands.THE_WORLD.getId(), 50), target);
            helper.assertTrue(scene.confirmed().rate() == 2,
                    "D01 the reading of a holder on a clock of x2 did not carry its rate: " + scene.confirmed());
            decay(power, 200);
            Reading confirmed = earlier(scene.confirmed(), 100);
            var now = RaceJobs.preview(actor, target, scene.edit());
            helper.assertTrue(now.code() == Code.OK && now.souls() > scene.armed().souls(),
                    "D01_PREMISE: two hundred ticks of decay did not make the quote dearer: " + now + " against " + scene.armed());
            helper.assertTrue(RaceJobs.holds(actor, target, scene.edit(), scene.armed(), confirmed, CHARGE) == Code.OK,
                    "D01 the decay of a hundred ticks on a clock of x2 was a changed quote when the charge began");
            long funds = TwohSoulEnergy.get(actor);
            helper.assertTrue(RaceJobs.release(actor, target, scene.edit(), scene.armed(), confirmed, CHARGE) == Code.OK,
                    "D01 the decay of a hundred ticks on a clock of x2 was a changed quote when the write was released");
            helper.assertTrue(TwohSoulEnergy.get(actor) == funds - scene.armed().souls()
                            && power.resolveCounter.getResolveValue() == scene.bar() / 2,
                    "D01 the write on a clock of x2 did not charge the confirmed price and write the gauge asked for");
            clearClock(target);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohResolveDecay")
    public static void aGaugeThatLostTwiceTheDecayOnTheServersClockIsAChangedQuote(GameTestHelper helper) {
        try (Fixture actor = new Fixture(helper, "ResolveActor"); Fixture target = new Fixture(helper, "ResolveHolder")) {
            Scene scene = confirmOther(helper, actor, target);
            helper.assertTrue(scene.confirmed().rate() == 1,
                    "D01 the reading of a holder whose clock nobody wrote did not carry the rate 1: " + scene.confirmed());
            decay(scene.power(), 200);
            Reading confirmed = earlier(scene.confirmed(), 100);
            float gauge = scene.power().resolveCounter.getResolveValue();
            long funds = TwohSoulEnergy.get(actor);
            helper.assertTrue(RaceJobs.holds(actor, target, scene.edit(), scene.armed(), confirmed, CHARGE) == Code.QUOTE_CHANGED
                            && RaceJobs.release(actor, target, scene.edit(), scene.armed(), confirmed, CHARGE) == Code.QUOTE_CHANGED,
                    "D01 a gauge that lost 16 percent in a hundred ticks (decay takes 8) was taken for decay");
            helper.assertTrue(TwohSoulEnergy.get(actor) == funds && scene.power().resolveCounter.getResolveValue() == gauge,
                    "D01 a changed quote still charged or wrote");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohResolveDecay")
    public static void aClockRaisedAfterThePriceWasConfirmedCountsWhenTheGaugeIsReadAgain(GameTestHelper helper) {
        if (!usesCoreClock(helper)) return;
        try (Fixture actor = new Fixture(helper, "ResolveActor"); Fixture target = new Fixture(helper, "ResolveHolder")) {
            Scene scene = confirmOther(helper, actor, target);
            helper.assertTrue(scene.confirmed().rate() == 1, "D01_PREMISE: the clock was raised before the price was confirmed");
            helper.assertTrue(IndividualTimeOverwrite.write(actor, target, 2, 0, null),
                    "D01_PREMISE: the holder's clock was not raised to x2");
            decay(scene.power(), 200);
            Reading confirmed = earlier(scene.confirmed(), 100);
            long funds = TwohSoulEnergy.get(actor);
            helper.assertTrue(RaceJobs.holds(actor, target, scene.edit(), scene.armed(), confirmed, CHARGE) == Code.OK
                            && RaceJobs.release(actor, target, scene.edit(), scene.armed(), confirmed, CHARGE) == Code.OK
                            && TwohSoulEnergy.get(actor) == funds - scene.armed().souls(),
                    "D01 a clock raised after the price was confirmed was not counted when the gauge was read again");
            clearClock(target);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohResolveDecay")
    public static void aGaugeThatDecayedFarPastTheChargeAndItsGraceIsAChangedQuoteAndNotADiscount(GameTestHelper helper) {
        try (Fixture actor = new Fixture(helper, "ResolveActor"); Fixture target = new Fixture(helper, "ResolveHolder")) {
            Scene scene = confirmOther(helper, actor, target);
            helper.assertTrue(scene.bar() == 2500F, "D01_PREMISE: the bar of the gauge is not 2500 units: " + scene.bar());
            decay(scene.power(), 300);
            var now = RaceJobs.preview(actor, target, scene.edit());
            helper.assertTrue(now.code() == Code.OK && now.souls() > scene.armed().souls(),
                    "D01_PREMISE: three hundred ticks of decay did not make the quote dearer: " + now + " against " + scene.armed());
            Reading confirmed = earlier(scene.confirmed(), 300);
            float gauge = scene.power().resolveCounter.getResolveValue();
            long funds = TwohSoulEnergy.get(actor);
            helper.assertTrue(RaceJobs.holds(actor, target, scene.edit(), scene.armed(), confirmed, CHARGE) == Code.QUOTE_CHANGED
                            && RaceJobs.release(actor, target, scene.edit(), scene.armed(), confirmed, CHARGE) == Code.QUOTE_CHANGED
                            && RaceJobs.holds(actor, target, scene.edit(), scene.armed(), confirmed, 160) == Code.QUOTE_CHANGED
                            && RaceJobs.release(actor, target, scene.edit(), scene.armed(), confirmed, 160) == Code.QUOTE_CHANGED,
                    "D01 a price confirmed three hundred ticks ago stood over all their decay (24 percent), which neither a charge of "
                            + "three seconds nor the longest one (eight) and five seconds of grace allow");
            helper.assertTrue(TwohSoulEnergy.get(actor) == funds && scene.power().resolveCounter.getResolveValue() == gauge,
                    "D01 a changed quote still charged or wrote");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohResolveDecay")
    public static void theDecayOfExactlyTheChargeAndItsGraceStandsAndATickMoreDoesNot(GameTestHelper helper) {
        try (Fixture actor = new Fixture(helper, "ResolveActor"); Fixture target = new Fixture(helper, "ResolveHolder")) {
            Scene scene = confirmOther(helper, actor, target);
            decay(scene.power(), 160);
            Reading confirmed = earlier(scene.confirmed(), 160);
            helper.assertTrue(RaceJobs.holds(actor, target, scene.edit(), scene.armed(), confirmed, CHARGE) == Code.OK,
                    "D01 the decay of a charge of three seconds and the grace (160 ticks) was a changed quote");
            Scene late = confirm(helper, actor, scene.power(), scene.edit(), target);
            decay(late.power(), 161);
            Reading old = earlier(late.confirmed(), 161);
            float gauge = late.power().resolveCounter.getResolveValue();
            long funds = TwohSoulEnergy.get(actor);
            helper.assertTrue(RaceJobs.holds(actor, target, late.edit(), late.armed(), old, CHARGE) == Code.QUOTE_CHANGED
                            && RaceJobs.release(actor, target, late.edit(), late.armed(), old, CHARGE) == Code.QUOTE_CHANGED,
                    "D01 the decay of a tick past a charge of three seconds and the grace (161 ticks) was taken for decay");
            helper.assertTrue(TwohSoulEnergy.get(actor) == funds && late.power().resolveCounter.getResolveValue() == gauge,
                    "D01 a changed quote still charged or wrote");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohResolveDecay")
    public static void aClockThatTheCoreDoesNotRunIsNotCountedForTheDecay(GameTestHelper helper) {
        if (!usesCoreClock(helper)) return;
        try (Fixture actor = new Fixture(helper, "ResolveActor"); Fixture target = new Fixture(helper, "ResolveHolder")) {
            actor.author();
            StandPower power = target.stand(ModStands.THE_WORLD.get());
            helper.assertTrue(OverwriteMarks.contact(actor, target), "Fixture could not mark the other player");
            helper.assertTrue(IndividualTimeOverwrite.write(actor, target, 2, 0, UUID.randomUUID()),
                    "D01_PREMISE: the holder's clock was not written at x2 for a realm session");
            var record = IndividualTimeOverwrite.state(target);
            helper.assertTrue(record != null && record.magnitude() == 2 && Float.isNaN(IndividualTimeOverwrite.nominalRate(target)),
                    "D01_PREMISE: a clock written for a realm session that does not stand was in force: " + record);
            Scene scene = confirm(helper, actor, power, resolveTo(ModStands.THE_WORLD.getId(), 50), target);
            helper.assertTrue(scene.confirmed().rate() == 1,
                    "D01 a clock the core does not run (its realm session is over) was counted in the rate of the reading: " + scene.confirmed());
            decay(power, 200);
            Reading confirmed = earlier(scene.confirmed(), 100);
            float gauge = power.resolveCounter.getResolveValue();
            long funds = TwohSoulEnergy.get(actor);
            helper.assertTrue(RaceJobs.holds(actor, target, scene.edit(), scene.armed(), confirmed, CHARGE) == Code.QUOTE_CHANGED
                            && RaceJobs.release(actor, target, scene.edit(), scene.armed(), confirmed, CHARGE) == Code.QUOTE_CHANGED,
                    "D01 the decay of a clock of x2 that the core does not run was taken for the decay of the server's clock");
            helper.assertTrue(TwohSoulEnergy.get(actor) == funds && power.resolveCounter.getResolveValue() == gauge,
                    "D01 a changed quote still charged or wrote");
            clearClock(target);
        }
        helper.succeed();
    }

    /** A real player in the player list, as the race stage tests make them, with its own Stand to write or to hold. */
    private static final class Fixture extends ServerPlayer implements AutoCloseable {
        private final EmbeddedChannel channel;

        Fixture(GameTestHelper helper, String name) {
            super(helper.getLevel().getServer(), helper.getLevel(), new GameProfile(UUID.randomUUID(), name),
                    ClientInformation.createDefault());
            var connection = new Connection(PacketFlow.SERVERBOUND);
            channel = new EmbeddedChannel(connection);
            NetworkRegistry.configureMockConnection(connection);
            var cookie = new CommonListenerCookie(getGameProfile(), 0, ClientInformation.createDefault(), false, ConnectionType.NEOFORGE);
            server.getPlayerList().placeNewPlayer(connection, this, cookie);
            TwohTestIsolation.of(helper).guard(this);
            setGameMode(GameType.SURVIVAL);
            setPos(helper.absoluteVec(new Vec3(1.5, 2, 1.5)));
        }

        void author() {
            var power = stand(TheWorldOverHeavenAddon.TWOH.get());
            power.getPowerType().summon(this, power);
            TwohSoulEnergy.set(this, FUNDS);
        }

        StandPower stand(StandType type) {
            var power = PowerClass.STAND.attachGet(this);
            try (var ignored = StandUniqueness.override()) {
                power.setStand(type);
            }
            return power;
        }

        @Override
        public void close() {
            var power = StandPower.get(this);
            if (power != null) {
                power.setStand(null);
            }
            server.getPlayerList().remove(this);
            discard();
            channel.finishAndReleaseAll();
        }
    }
}
