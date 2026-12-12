package rotp.addons.twoh;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import com.mojang.logging.LogUtils;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestInfo;
import net.minecraft.gametest.framework.GameTestListener;
import net.minecraft.gametest.framework.GameTestRunner;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import net.neoforged.neoforge.registries.NeoForgeRegistries;
import rotp.addons.twoh.net.RealmFxPayload;
import rotp.addons.twoh.net.TwohOvertimePayload;
import rotp.addons.twoh.realm.RealmArrivalFixtures;
import rotp.addons.twoh.realm.RealmService;
import rotp.core.api.time.EntityTimeRates;
import rotp.core.api.time.TimeFlowFields;
import rotp.core.powersystem.PowerClass;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TwohRealmClockGameTests {
    private static final float LOCAL_RATE = 1.0F / 3.0F;
    private static final ResourceLocation HEART = part("heart");
    private static final Set<ResourceLocation> NINE_PARTS = List.of(
            "ears", "left_eye", "head", "heart", "left_arm", "right_arm", "legs", "thorax", "spine")
            .stream().map(TwohRealmClockGameTests::part).collect(Collectors.toUnmodifiableSet());
    private static final List<Integer> OVERTIME_COSTS = List.of(1, 1, 1, 1, 1, 2, 2, 2, 2, 2, 3);

    private TwohRealmClockGameTests() {}

    @GameTest(template = "empty", batch = "twoh_g6_realm_base_clock", timeoutTicks = 1800)
    public static void g6d9BaseRealmChargesAfter45ServerSecondsUnderLocalSlowdown(GameTestHelper helper) throws IOException {
        var realm = new BillingFixture(helper, Set.of(), 45);
        helper.startSequence()
                .thenWaitUntil(realm::awaitPayments)
                .thenExecute(realm::verify)
                .thenSucceed();
    }

    @GameTest(template = "empty", batch = "twoh_g6_realm_corpse_clock", timeoutTicks = 3800)
    public static void g6d9HeldPartsExtendFreeTimeAndKeepTheSameRenewalClock(GameTestHelper helper) throws IOException {
        if (!CorpsePower.hasD4cPublication()) {
            LogUtils.getLogger().info("G6-D9 held-part case is inactive without D4C");
            helper.succeed();
            return;
        }
        var one = new BillingFixture(helper, Set.of(HEART), 55);
        var nine = new BillingFixture(helper, NINE_PARTS, 135);
        var ten = new BillingFixture(helper, TwohCorpsePartIdsGameTests.FULL_CORPSE, 145);
        helper.startSequence()
                .thenWaitUntil(ten::awaitPayments)
                .thenExecute(one::verify)
                .thenExecute(nine::verify)
                .thenExecute(ten::verify)
                .thenSucceed();
    }

    private static ResourceLocation part(String name) {
        return ResourceLocation.fromNamespaceAndPath("rotp_d4c", "saint_corpse_" + name);
    }

    @SuppressWarnings("unchecked")
    private static void publish(TwohMockPlayer player, String attachment, Set<ResourceLocation> parts) {
        var type = NeoForgeRegistries.ATTACHMENT_TYPES.get(ResourceLocation.fromNamespaceAndPath("rotp_d4c", attachment));
        if (type == null) throw new IllegalStateException("Missing D4C attachment " + attachment);
        player.setData((AttachmentType<Set<ResourceLocation>>) type, parts);
    }

    private record Payment(long tick, TwohOvertimePayload payload) {}

    private static final class BillingFixture implements GameTestListener {
        private final GameTestHelper helper;
        private final List<Integer> advertised = new ArrayList<>();
        private final List<Long> overtimeCues = new ArrayList<>();
        private final List<Payment> payments = new ArrayList<>();
        private final int heldParts;
        private final int freeSeconds;
        private final TwohMockPlayer caster;
        private final long openedAt;
        private UUID field;

        BillingFixture(GameTestHelper helper, Set<ResourceLocation> held, int seconds) throws IOException {
            this.helper = helper;
            heldParts = held.size();
            freeSeconds = seconds;
            var source = helper.getLevel();
            var heaven = TwohRealmGameTests.heavenLevel(source);
            var server = source.getServer();
            helper.testInfo.addListener(this);
            caster = new TwohMockPlayer(helper, packet -> {
                if (packet instanceof ClientboundCustomPayloadPacket custom) {
                    long tick = server.overworld().getGameTime();
                    if (custom.payload() instanceof RealmFxPayload cue) {
                        if (cue.stage() == RealmFxPayload.Phase.SESSION) advertised.add(cue.nominalSeconds());
                        if (cue.stage() == RealmFxPayload.Phase.OVERTIME) overtimeCues.add(tick);
                    } else if (custom.payload() instanceof TwohOvertimePayload overtime
                            && overtime.kind() == TwohOvertimePayload.Kind.REALM && overtime.active()) {
                        payments.add(new Payment(tick, overtime));
                    }
                }
            });
            NetworkRegistry.configureMockConnection(caster.connection.getConnection());
            caster.setPos(helper.absoluteVec(new Vec3(0.5, 6, 0.5)));
            caster.setNoGravity(true);
            source.addNewPlayer(caster);
            PowerClass.STAND.attachGet(caster).setStand(TheWorldOverHeavenAddon.TWOH.get());
            TwohSoulEnergy.set(caster, 10_000);
            if (!held.isEmpty()) {
                // The D4C publication contains every held part. Only the heart is absorbed in these fixtures.
                publish(caster, "held_saint_corpse", held);
                publish(caster, "absorbed_saint_corpse", Set.of(HEART));
            }

            boolean empowerment = TwohConfig.value(TwohConfig.CORPSE_EMPOWERMENT);
            double scale = TwohConfig.value(TwohConfig.CORPSE_POWER_SCALE);
            try {
                TwohConfig.CORPSE_EMPOWERMENT.set(true);
                TwohConfig.CORPSE_POWER_SCALE.set(2.0);
                CorpsePower.refresh(caster);
                helper.assertValueEqual(CorpsePower.parts(caster), heldParts, "G6-D9 held-part fixture");
                openedAt = server.overworld().getGameTime();
                helper.assertTrue(RealmArrivalFixtures.sendPrepared(List.of(caster), 0) && caster.serverLevel() == heaven,
                        "G6-D9 could not open the default-duration realm");
            } finally {
                TwohConfig.CORPSE_POWER_SCALE.set(scale);
                TwohConfig.CORPSE_EMPOWERMENT.set(empowerment);
            }
            helper.assertValueEqual(advertised, List.of(freeSeconds), "G6-D9 advertised free seconds");
            UUID casterId = caster.getUUID();
            field = TimeFlowFields.add(server, new TimeFlowFields.Field(TheWorldOverHeavenAddon.id("g6d9_clock_fixture"),
                    TimeFlowFields.Scope.area(heaven.dimension(), caster.chunkPosition(), 0), LOCAL_RATE,
                    entity -> entity.getUUID().equals(casterId)));
            double rate = EntityTimeRates.rate(EntityTimeRates.Channel.MOTION, caster);
            helper.assertTrue(Math.abs(rate - LOCAL_RATE) < 1.0e-6, "G6-D9 local time-flow fixture");
        }

        void awaitPayments() {
            helper.assertTrue(payments.size() >= OVERTIME_COSTS.size(),
                    "G6-D9 waiting for the first payment and price steps, held parts=" + heldParts);
        }

        void verify() {
            awaitPayments();
            long firstBill = openedAt + 20L * freeSeconds;
            helper.assertValueEqual(overtimeCues, List.of(firstBill), "G6-D9 overtime cue must match first bill");
            for (int second = 0; second < OVERTIME_COSTS.size(); second++) {
                Payment bill = payments.get(second);
                helper.assertValueEqual(bill.tick(), firstBill + 20L * second, "G6-D9 renewal server tick " + second);
                helper.assertValueEqual(bill.payload().secondsInOvertime(), second + 1, "G6-D9 paid second");
                helper.assertValueEqual(bill.payload().costPerSecond(),
                        TwohSoulEnergy.scaledCost(OVERTIME_COSTS.get(second)), "G6-D9 overtime fee " + second);
                helper.assertValueEqual(bill.payload().secondsToDoubling(), 5 - second % 5,
                        "G6-D9 seconds until the next price step");
            }
            LogUtils.getLogger().info("G6-D9 held_parts={} free_ticks={} first_charge_tick={} next_charge_tick={}",
                    heldParts, firstBill - openedAt, payments.get(0).tick(), payments.get(1).tick());
        }

        private void close() {
            if (field != null) {
                TimeFlowFields.remove(caster.server, field);
                field = null;
            }
            if (TwohRealm.isInOwnRealm(caster)) RealmService.back(caster);
        }

        @Override public void testStructureLoaded(GameTestInfo test) {}
        @Override public void testPassed(GameTestInfo test, GameTestRunner runner) { close(); }
        @Override public void testFailed(GameTestInfo test, GameTestRunner runner) { close(); }
        @Override public void testAddedForRerun(GameTestInfo test, GameTestInfo rerun, GameTestRunner runner) {}
    }
}
