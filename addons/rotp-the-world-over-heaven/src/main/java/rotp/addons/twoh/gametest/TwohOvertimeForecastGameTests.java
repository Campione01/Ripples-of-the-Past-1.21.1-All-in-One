package rotp.addons.twoh;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import rotp.core.api.timestop.TimeStopBehaviorPolicies;
import rotp.core.api.timestop.TimeStopOvertimePolicy;
import rotp.core.event.ModEventHooks;
import rotp.core.impl.stands.theworld.TimeStopAbility;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.subsystems.timestop.TimeStopLearning;
import rotp.core.subsystems.timestop.TimeStopState;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.PacketSendListener;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.entity.EntityType;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * The core asks, every tick of a stop that may be extended, whether the owner could pay for the next second, and a client
 * keeps the picture of the stop past its end only while the answer is yes. The answer is
 * {@link TwohTimeStop#canAffordExtension}: the answer the purchase gives for the same state, from a read that changes nothing.
 */
@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TwohOvertimeForecastGameTests {
    private static final String BATCH = "twoh_overtime_forecast";
    /** What the second after n bought ones costs at a base of 2 that grows by one base every 5 seconds, by n. */
    private static final long[] RATE = {2, 2, 2, 2, 2, 4, 4, 4, 4, 4, 6};

    private TwohOvertimeForecastGameTests() {}

    @GameTest(template = "empty", batch = BATCH)
    public static void theForecastSaysYesAtThePriceOfTheNextSecondAndNoAtOneSoulLess(GameTestHelper helper) {
        try (var prices = new Prices(1.0); var owner = new Owner(helper)) {
            owner.start(helper);
            var segment = owner.segment();
            for (int prior : new int[] {0, 2, 5, 10}) {
                long price = RATE[prior];
                TwohSoulEnergy.set(owner, price - 1);
                helper.assertTrue(!TwohTimeStop.canAffordExtension(owner, segment, prior),
                        "TWOH-2 an owner of " + (price - 1) + " souls was forecast to pay " + price + " for the second after " + prior);
                TwohSoulEnergy.set(owner, price);
                helper.assertTrue(TwohTimeStop.canAffordExtension(owner, segment, prior),
                        "TWOH-2 an owner of exactly " + price + " souls was forecast not to pay them for the second after " + prior);
                TwohSoulEnergy.set(owner, price + 1000);
                helper.assertTrue(TwohTimeStop.canAffordExtension(owner, segment, prior),
                        "TWOH-2 an owner of more than " + price + " souls was forecast not to pay them for the second after " + prior);
            }
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void anOwnerWhoSwitchedOvertimeOffIsForecastNotToPay(GameTestHelper helper) {
        try (var prices = new Prices(1.0); var owner = new Owner(helper)) {
            owner.start(helper);
            var segment = owner.segment();
            TwohSoulEnergy.set(owner, 1000);
            helper.assertTrue(TwohTimeStop.canAffordExtension(owner, segment, 0),
                    "TWOH-2_PREMISE: an owner with overtime on and 1000 souls was forecast not to pay");
            TwohOvertimePreferences.update(owner, false, true, false);
            helper.assertTrue(!TwohTimeStop.canAffordExtension(owner, segment, 0)
                            && !TwohTimeStop.canAffordExtension(owner, segment, 7),
                    "TWOH-2 an owner who switched automatic overtime off was forecast to pay");
            TwohOvertimePreferences.update(owner, true, true, false);
            helper.assertTrue(TwohTimeStop.canAffordExtension(owner, segment, 0),
                    "TWOH-2 an owner who switched automatic overtime on again was forecast not to pay");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void aSecondPastTheConfiguredCapIsForecastNotToBePaidFor(GameTestHelper helper) {
        try (var prices = new Prices(1.0); var owner = new Owner(helper)) {
            TwohConfig.TIME_STOP_OVERTIME_MAX_SECONDS.set(3);
            owner.start(helper);
            var segment = owner.segment();
            TwohSoulEnergy.set(owner, 1000);
            for (int prior : new int[] {0, 1, 2}) {
                helper.assertTrue(TwohTimeStop.canAffordExtension(owner, segment, prior),
                        "TWOH-2 the second after " + prior + " of a cap of 3 was forecast not to be paid for");
            }
            for (int prior : new int[] {3, 4, 100}) {
                helper.assertTrue(!TwohTimeStop.canAffordExtension(owner, segment, prior),
                        "TWOH-2 the second after " + prior + " of a cap of 3 was forecast to be paid for");
            }
            TwohConfig.TIME_STOP_OVERTIME_MAX_SECONDS.set(0);
            helper.assertTrue(!TwohTimeStop.canAffordExtension(owner, segment, 0),
                    "TWOH-2 a cap of no seconds was forecast to be paid for");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void aForecastSpendsNothingTellsNothingAndStartsNoLedger(GameTestHelper helper) {
        try (var prices = new Prices(1.0); var owner = new Owner(helper)) {
            int duration = owner.start(helper);
            var level = owner.serverLevel();
            Runnable putBack = TwohTimeStop.takeOvertimeLedger(level);
            try {
                for (long souls : new long[] {1000, 0}) {
                    TwohSoulEnergy.set(owner, souls);
                    var before = snapshot(owner);
                    helper.assertTrue(!before.ledger(), "TWOH-2_PREMISE: the ledger of the paid seconds was not taken off the level");
                    helper.assertTrue(TwohTimeStop.canAffordExtension(owner, owner.segment(), 0) == souls > 0,
                            "TWOH-2 the forecast of an owner of " + souls + " souls was not " + (souls > 0));
                    helper.assertValueEqual(snapshot(owner), before,
                            "TWOH-2 a forecast changed what the level, the owner or the connection holds (" + souls + " souls, no ledger)");
                }
            }
            finally {
                putBack.run();
            }
            TwohSoulEnergy.set(owner, 1000);
            owner.advance(duration);
            helper.assertValueEqual(TwohSoulEnergy.get(owner), 998L, "TWOH-2_PREMISE: the first second was not bought for 2 souls");
            helper.assertTrue(snapshot(owner).ledger(), "TWOH-2_PREMISE: the purchase kept no ledger");
            for (long souls : new long[] {1000, 0}) {
                TwohSoulEnergy.set(owner, souls);
                var before = snapshot(owner);
                TwohTimeStop.canAffordExtension(owner, owner.segment(), 1);
                helper.assertValueEqual(snapshot(owner), before,
                        "TWOH-2 a forecast changed what the level, the owner or the connection holds (" + souls + " souls, a ledger)");
            }
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void twentyForecastsInARowLeaveTheSoulsTheLedgerAndTheLevelAsTheyWere(GameTestHelper helper) {
        try (var prices = new Prices(1.0); var owner = new Owner(helper)) {
            int duration = owner.start(helper);
            var level = owner.serverLevel();
            Runnable putBack = TwohTimeStop.takeOvertimeLedger(level);
            try {
                twentyForecasts(helper, owner, 0, 1000, true);
                twentyForecasts(helper, owner, 0, 0, false);
            }
            finally {
                putBack.run();
            }
            TwohSoulEnergy.set(owner, 1000);
            owner.advance(duration);
            helper.assertValueEqual(TwohSoulEnergy.get(owner), 998L, "TWOH-2_PREMISE: the first second was not bought for 2 souls");
            twentyForecasts(helper, owner, 1, 1000, true);
            twentyForecasts(helper, owner, 1, 1, false);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void theForecastPricesTheNextSecondWithTheCarryOfTheSecondsAlreadyBought(GameTestHelper helper) {
        var previous = TwohTimeStop.ownRealmSessionCheck();
        try (var prices = new Prices(1.0); var owner = new Owner(helper)) {
            TwohTimeStop.setOwnRealmSessionCheck(player -> player == owner);
            int duration = owner.start(helper);
            TwohSoulEnergy.set(owner, 10);
            // 0.2 souls a second in the realm: four seconds carry 0.8, and the fifth makes the whole soul
            owner.advance(duration + 3 * TimeStopOvertimePolicy.EXTENSION_TICKS);
            var segment = owner.segment();
            helper.assertTrue(TwohSoulEnergy.get(owner) == 10 && TwohTimeStop.processElapsedSeconds(owner) == 3,
                    "TWOH-2_PREMISE: four seconds at a tenth of the price were not bought for nothing");
            TwohSoulEnergy.set(owner, 0);
            helper.assertTrue(!TwohTimeStop.canAffordExtension(owner, segment, 4),
                    "TWOH-2 the fifth second, which the carry of the four before it makes a whole soul, was forecast to be paid for with none");
            var foreign = TimeStopState.Instance.of(owner.getId() + 1000, 20, 20, owner.chunkPosition(), 1, owner, "the_world_time_stop");
            helper.assertTrue(TwohTimeStop.canAffordExtension(owner, foreign, 4),
                    "TWOH-2 the carry of the seconds bought in one stop was charged to the forecast of another");
            helper.assertTrue(!TwohTimeStop.payForOvertime(owner, segment, 4) && TwohSoulEnergy.get(owner) == 0
                            && TwohTimeStop.processElapsedSeconds(owner) == 3,
                    "TWOH-2 the purchase the forecast refused was made, or changed the ledger");
            TwohSoulEnergy.set(owner, 1);
            helper.assertTrue(TwohTimeStop.canAffordExtension(owner, segment, 4),
                    "TWOH-2 the fifth second was forecast not to be paid for with the soul it costs");
            helper.assertTrue(TwohTimeStop.payForOvertime(owner, segment, 4) && TwohSoulEnergy.get(owner) == 0,
                    "TWOH-2 the purchase the forecast allowed was not made for the one soul the forecast asked for");
        }
        finally {
            TwohTimeStop.setOwnRealmSessionCheck(previous);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void aForecastThatSaysYesIsAPurchaseThatSucceedsAndOneThatSaysNoIsNot(GameTestHelper helper) {
        for (double multiplier : new double[] {1.0, 2.5}) {
            try (var prices = new Prices(multiplier); var owner = new Owner(helper)) {
                owner.start(helper);
                var segment = owner.segment();
                for (int prior = 0; prior < RATE.length; prior++) {
                    long price = (long) Math.ceil(RATE[prior] * multiplier);
                    for (long souls : new long[] {price - 1, price}) {
                        TwohSoulEnergy.set(owner, souls);
                        boolean forecast = TwohTimeStop.canAffordExtension(owner, segment, prior);
                        boolean bought = TwohTimeStop.payForOvertime(owner, segment, prior);
                        String where = "(x" + multiplier + ", the second after " + prior + ", " + souls + " souls, price " + price + ")";
                        helper.assertTrue(forecast == souls >= price, "TWOH-2 the forecast was not by the price " + where);
                        helper.assertTrue(bought == forecast, "TWOH-2 the purchase did not answer as the forecast did " + where);
                        helper.assertTrue(TwohSoulEnergy.get(owner) == souls - (bought ? price : 0),
                                "TWOH-2 the purchase did not take the price it was forecast at, and only it " + where);
                    }
                }
            }
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void onlyALivePlayerWhoHoldsTheStandIsForecastToPay(GameTestHelper helper) {
        try (var prices = new Prices(1.0); var owner = new Owner(helper)) {
            owner.join(helper);
            var segment = owner.plainSegment(100);
            TwohSoulEnergy.set(owner, 1000);
            helper.assertTrue(!TwohTimeStop.canAffordExtension(owner, segment, 0),
                    "TWOH-2 a player without the Stand was forecast to pay for a second");
            owner.giveStand();
            helper.assertTrue(TwohTimeStop.canAffordExtension(owner, segment, 0),
                    "TWOH-2_PREMISE: a live owner of the Stand with 1000 souls was forecast not to pay");
            var pig = helper.spawnWithNoFreeWill(EntityType.PIG, 2, 1, 2);
            TwohSoulEnergy.set(pig, 1000);
            helper.assertTrue(!TwohTimeStop.canAffordExtension(pig, segment, 0),
                    "TWOH-2 a mob with 1000 souls was forecast to pay for a second");
            pig.discard();
            owner.setHealth(0.0F);
            helper.assertTrue(!TwohTimeStop.canAffordExtension(owner, segment, 0),
                    "TWOH-2 a player who is no longer alive was forecast to pay for a second");
            owner.setHealth(owner.getMaxHealth());
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void theForecastOfThePolicyTheStandRegistersIsTheForecastOfTheHelper(GameTestHelper helper) {
        try (var prices = new Prices(1.0); var owner = new Owner(helper)) {
            owner.start(helper);
            var segment = owner.segment();
            var policy = TimeStopBehaviorPolicies.overtime(TheWorldOverHeavenAddon.STAND_ID, owner, segment);
            helper.assertTrue(policy instanceof TwohTimeStop.ForecastingOvertime,
                    "TWOH-2_PREMISE: the Stand's time stop gave its owner no overtime policy that forecasts: " + policy);
            var forecasting = (TwohTimeStop.ForecastingOvertime) policy;
            for (long souls : new long[] {0, 2, 4, 1000}) {
                TwohSoulEnergy.set(owner, souls);
                for (int prior : new int[] {0, 2, 5}) {
                    helper.assertTrue(forecasting.canPayForExtension(owner, segment, prior)
                                    == TwohTimeStop.canAffordExtension(owner, segment, prior),
                            "TWOH-2 the policy of the Stand forecast otherwise than the helper does (" + souls + " souls, the second after " + prior + ")");
                }
            }
        }
        helper.succeed();
    }

    private static void twentyForecasts(GameTestHelper helper, Owner owner, int prior, long souls, boolean expected) {
        TwohSoulEnergy.set(owner, souls);
        var before = snapshot(owner);
        for (int call = 1; call <= 20; call++) {
            helper.assertTrue(TwohTimeStop.canAffordExtension(owner, owner.segment(), prior) == expected,
                    "TWOH-2 the call " + call + " of twenty answered otherwise than the first (" + souls + " souls)");
        }
        helper.assertValueEqual(snapshot(owner), before,
                "TWOH-2 twenty forecasts changed what the level, the owner or the connection holds (" + souls + " souls)");
    }

    /** Everything a forecast could change: the souls, the ledger of the paid seconds, what the owner was sent. */
    private record Snapshot(long souls, long processId, int seconds, TwohTimeStop.Drain drain, boolean ledger, int sent) {}

    private static Snapshot snapshot(Owner owner) {
        return new Snapshot(TwohSoulEnergy.get(owner), TwohTimeStop.runningProcessId(owner), TwohTimeStop.processElapsedSeconds(owner),
                TwohTimeStop.currentDrain(owner), TwohTimeStop.hasOvertimeLedger(owner.serverLevel()), owner.sent.size());
    }

    /** The prices of the overtime as the test needs them; the values of the server config are put back on close. */
    private static final class Prices implements AutoCloseable {
        private final int base = TwohConfig.TIME_STOP_OVERTIME_BASE.get();
        private final int doubling = TwohConfig.TIME_STOP_OVERTIME_DOUBLING_SECONDS.get();
        private final int cap = TwohConfig.TIME_STOP_OVERTIME_MAX_SECONDS.get();
        private final double multiplier = TwohConfig.SOUL_COST_MULTIPLIER.get();
        private final double realm = TwohConfig.REALM_SOUL_COST_FACTOR.get();

        private Prices(double multiplier) {
            TwohConfig.TIME_STOP_OVERTIME_BASE.set(2);
            TwohConfig.TIME_STOP_OVERTIME_DOUBLING_SECONDS.set(5);
            TwohConfig.TIME_STOP_OVERTIME_MAX_SECONDS.set(60);
            TwohConfig.SOUL_COST_MULTIPLIER.set(multiplier);
            TwohConfig.REALM_SOUL_COST_FACTOR.set(0.1);
        }

        @Override
        public void close() {
            TwohConfig.TIME_STOP_OVERTIME_BASE.set(base);
            TwohConfig.TIME_STOP_OVERTIME_DOUBLING_SECONDS.set(doubling);
            TwohConfig.TIME_STOP_OVERTIME_MAX_SECONDS.set(cap);
            TwohConfig.SOUL_COST_MULTIPLIER.set(multiplier);
            TwohConfig.REALM_SOUL_COST_FACTOR.set(realm);
        }
    }

    private static final class Owner extends FakePlayer implements AutoCloseable {
        private final TimeStopState state;
        private final EmbeddedChannel channel;
        private final List<Packet<?>> sent = new ArrayList<>();

        private Owner(GameTestHelper helper) {
            super(helper.getLevel(), new GameProfile(UUID.randomUUID(), "TwohForecastTest"));
            state = serverLevel().getData(ModDataAttachmentTypes.TIME_STOP.get());
            setPos(helper.absolutePos(new BlockPos(2, 3, 2)).getCenter());
            setNoGravity(true);
            noPhysics = true;
            Connection transport = new Connection(PacketFlow.SERVERBOUND);
            channel = new EmbeddedChannel(transport);
            connection = new ServerGamePacketListenerImpl(serverLevel().getServer(), transport, this,
                    CommonListenerCookie.createInitial(getGameProfile(), false)) {
                @Override
                public void send(Packet<?> packet, PacketSendListener listener) {
                    sent.add(packet);
                }
            };
        }

        /** Puts the player in the level, without the Stand and without a stop. */
        private void join(GameTestHelper helper) {
            helper.assertTrue(serverLevel().addFreshEntity(this), "Could not track the time-stop owner");
        }

        private void giveStand() {
            var power = PowerClass.STAND.attachGet(this);
            power.setStandInstance(Optional.of(new StandInstance(TheWorldOverHeavenAddon.TWOH.get())));
            power.setStamina(power.getMaxStamina());
        }

        /** A stop of the owner that the state does not hold. */
        private TimeStopState.Instance plainSegment(int ticks) {
            return TimeStopState.Instance.of(getId(), ticks, ticks, chunkPosition(), 1, this, "the_world_time_stop");
        }

        /** Gives the owner the Stand and starts its ordinary stop; returns the length of the stop in ticks. */
        private int start(GameTestHelper helper) {
            join(helper);
            giveStand();
            var power = PowerClass.STAND.attachGet(this);
            var ability = (TimeStopAbility) power.getAbility(TimeStopLearning.TIME_STOP);
            int duration = TimeStopLearning.getTimeStopTicks(power);
            var instance = plainSegment(duration).withStaminaCostTick(0.0F);
            var starter = power.getAbility(TimeStopLearning.TIME_STOP);
            helper.assertTrue(ability != null && ability.isAbilityUnlocked(power)
                            && state.commitPreStart(ModEventHooks.onTimeStopPreStart(serverLevel(), instance), starter, 0, 0, null),
                    "The ordinary time stop was refused");
            return duration;
        }

        private TimeStopState.Instance segment() {
            return state.getInstance(getId()).orElseThrow();
        }

        private void advance(int ticks) {
            for (int i = 0; i < ticks; i++) {
                state.tickLifecycle();
            }
        }

        @Override
        public void close() {
            state.endSuspension(this);
            state.removeInstance(getId());
            discard();
            channel.finishAndReleaseAll();
        }
    }
}
