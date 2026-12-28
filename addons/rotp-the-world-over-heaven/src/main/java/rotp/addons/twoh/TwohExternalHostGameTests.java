package rotp.addons.twoh;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.ServerboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.GameTestHooks;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.Logger;
import org.apache.logging.log4j.core.appender.AbstractAppender;
import org.apache.logging.log4j.core.config.Property;
import rotp.addons.twoh.TwohOverwriteRuntime.Bound;
import rotp.addons.twoh.net.OverwriteChargeV2Payload;
import rotp.addons.twoh.net.OverwriteClientPayloads;
import rotp.addons.twoh.net.OverwriteFxPayload;
import rotp.addons.twoh.net.OverwritePagePayload;
import rotp.addons.twoh.net.OverwriteQuotes;
import rotp.addons.twoh.net.OverwriteWire.ChargePhase;
import rotp.addons.twoh.net.OverwriteWire.ChargeResult;
import rotp.addons.twoh.net.OverwriteWire.FxKind;
import rotp.addons.twoh.net.OverwriteWire.ResultCode;
import rotp.addons.twoh.net.OverwriteWire.TargetKind;
import rotp.addons.twoh.net.OverwriteWire.TargetMode;
import rotp.addons.twoh.net.OverwriteWire.TargetRef;
import rotp.addons.twoh.overwrite.DisplacedPlayers;
import rotp.addons.twoh.overwrite.ExternalLedger;
import rotp.addons.twoh.overwrite.FollowingProvider;
import rotp.addons.twoh.overwrite.LivingOverwriteHandlers;
import rotp.addons.twoh.overwrite.OverwriteAvailability.Code;
import rotp.addons.twoh.overwrite.OverwriteDefinitions;
import rotp.addons.twoh.overwrite.OverwriteMarks;
import rotp.addons.twoh.overwrite.OverwriteStates;
import rotp.addons.twoh.realm.RealmArrivalFixtures;
import rotp.addons.twoh.realm.RealmService;
import rotp.addons.twoh.selfoverwrite.SelfOverwriteAct;
import rotp.core.api.overwrite.ApplyContext;
import rotp.core.api.overwrite.OperationSchema;
import rotp.core.api.overwrite.OperationSchema.Intent;
import rotp.core.api.overwrite.OperationSchema.SelfAccess;
import rotp.core.api.overwrite.OverwriteLifecycle;
import rotp.core.api.overwrite.OverwriteProviders;
import rotp.core.api.overwrite.PriceTerms;
import rotp.core.api.overwrite.Receipt;
import rotp.core.api.overwrite.Refusal;
import rotp.core.api.overwrite.RestoreContext;
import rotp.core.api.overwrite.RestoreOutcome;
import rotp.core.api.overwrite.SubjectRef;
import rotp.core.api.overwrite.WritePlan;
import rotp.core.api.overwrite.WriteRequest;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandInstance;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
@EventBusSubscriber(modid = TheWorldOverHeavenAddon.MOD_ID, bus = EventBusSubscriber.Bus.MOD)
public final class TwohExternalHostGameTests {
    private static final String BATCH = "twohExternalHost";
    private static final String OWNER = "rotp_twoh_gametest";
    static final ResourceLocation HANDLER = ResourceLocation.fromNamespaceAndPath(OWNER, "host");
    private static final ResourceLocation CHARGE = HANDLER.withSuffix("_charge");
    private static final ResourceLocation ALLY = HANDLER.withSuffix("_ally");
    private static final ResourceLocation HELD = HANDLER.withSuffix("_held");
    private static final ResourceLocation STAMINA = ResourceLocation.fromNamespaceAndPath("jojo_ripples", "stand_stamina");
    private static final Bound SELF = new Bound(TargetKind.SELF, null, false);
    private static final TargetRef SELF_ROW = new TargetRef(TargetKind.SELF, -1);
    private static final Map<String, WriteRequest.Input> INPUT = Map.of("code", new WriteRequest.Text("007"));
    private static final int SOULS = 1_000;
    private static final int PRICE = 21;
    /** From the page's button on what he makes of himself until the write is done. */
    private static final int SPOKEN_TICKS = SelfOverwriteAct.LONG.chargeTicks() + 1;

    private TwohExternalHostGameTests() {}

    @SubscribeEvent
    public static void registerFixture(FMLCommonSetupEvent event) {
        // Only the TWOH GameTest run installs the matching datapack.
        if (GameTestHooks.isGametestServer() && Arrays.asList(System.getProperty(
                "neoforge.enabledGameTestNamespaces", "").split(",")).contains(TheWorldOverHeavenAddon.MOD_ID)) {
            event.enqueueWork(() -> OverwriteProviders.register(OWNER, HANDLER, new Provider()));
        }
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void externalPriceTierAndStamina(GameTestHelper helper) {
        var writer = writer(helper);
        var power = PowerClass.STAND.attachGet(writer);
        var full = charge(8);
        var gated = new TwohOverwriteOrder(CHARGE, TargetMode.SELF, 1, "", "boost", false, null)
                .withExternal(INPUT, null);
        helper.assertValueEqual(write(writer, gated).code(), ResultCode.CORPSE_PART_REQUIRED, "Heart gate");
        power.setStamina(39);
        helper.assertTrue(TwohOverwriteChecks.check(writer, SELF, full).code() == Code.NO_PERMISSION
                        && power.getStamina() == 39 && state(writer).getInt("calls") == 0,
                "A 40-stamina plan was offered on 39 stamina");
        power.setStamina(100);
        var plan = ExternalOverwrite.plan(writer, SELF, full);
        var quote = TwohOverwriteChecks.check(writer, SELF, charge(2));
        // 7 per unit, two units at 0.75 each, magnitude clamped to 2. Round only the combined 21.
        helper.assertTrue(plan.check().code() == Code.OK && plan.check().cost() == PRICE && quote.cost() == PRICE
                        && plan.ready().effective().magnitude() == 2 && plan.ready().effective().inputs().equals(INPUT)
                        && plan.ready().price().resourceCosts().equals(Map.of(STAMINA, 40D))
                        && plan.ready().durationTicks() == 6 && plan.request().tier().number("max", 0) == 2
                        && plan.request().tier().heldParts().isEmpty() && !plan.request().tier().allows("boost"),
                "The quote lost the tier, selector, native cost or clamped amount: " + plan.check());
        helper.assertTrue(TwohSoulEnergy.get(writer) == SOULS && power.getStamina() == 100
                        && state(writer).getInt("calls") == 0 && OverwriteStates.authored(writer).isEmpty(),
                "A preview or gate refusal committed a change");
        var posts = new AtomicInteger();
        Consumer<RealityOverwriteEvent.Post> post = event -> {
            if (event.user() == writer && event.operation().equals(CHARGE) && event.target() == writer
                    && event.souls() == PRICE) posts.incrementAndGet();
        };
        NeoForge.EVENT_BUS.addListener(RealityOverwriteEvent.Post.class, post);
        try {
            var result = write(writer, full);
            helper.assertTrue(result.code() == ResultCode.CLAMPED && Double.valueOf(2).equals(result.number())
                            && posts.get() == 1 && state(writer).getInt("calls") == 1
                            && value(writer) == 19 && TwohSoulEnergy.get(writer) == SOULS - PRICE
                            && power.getStamina() == 60, "Incorrect external settlement: " + result);
            var id = record(helper, writer);
            var row = OverwriteStates.visibleFind(writer, id);
            helper.assertTrue(row != null && row.magnitude() == 2 && row.soulsPaid() == PRICE
                            && row.expiresGameTime() - row.createdGameTime() == 6,
                    "The visible state disagrees with the settlement");
            undo(helper, writer, id);
        } finally {
            NeoForge.EVENT_BUS.unregister(post);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void externalFailedCommitRefunds(GameTestHelper helper) {
        var writer = writer(helper);
        var posts = new AtomicInteger();
        Consumer<RealityOverwriteEvent.Post> post = event -> {
            if (event.user() == writer) posts.incrementAndGet();
        };
        NeoForge.EVENT_BUS.addListener(RealityOverwriteEvent.Post.class, post);
        try {
            TwohSoulEnergy.set(writer, PRICE - 1);
            helper.assertTrue(write(writer, charge(2)).code() == ResultCode.NO_SOULS
                            && TwohSoulEnergy.get(writer) == PRICE - 1 && state(writer).getInt("calls") == 0,
                    "Insufficient souls reached the provider");
            TwohSoulEnergy.set(writer, SOULS);
            var cancelled = duringPre(helper, writer, event -> event.setCanceled(true), () -> write(writer, charge(2)));
            helper.assertTrue(cancelled.code() == ResultCode.REFUSED_PROTECTED && state(writer).getInt("calls") == 0
                            && TwohSoulEnergy.get(writer) == SOULS, "Cancelled Pre spent souls or reached apply");
            state(writer).putBoolean("reject", true);
            var result = write(writer, charge(2));
            helper.assertTrue(result.code() == ResultCode.TARGET_LOST && state(writer).getInt("calls") == 1
                            && state(writer).getLong("balance") == SOULS - PRICE && posts.get() == 0
                            && value(writer) == 17 && TwohSoulEnergy.get(writer) == SOULS
                            && PowerClass.STAND.attachGet(writer).getStamina() == 100
                            && OverwriteStates.authored(writer).isEmpty(),
                    "Native refusal did not refund exactly one reservation: " + result);

            // The provider debits its bar and applies the overlay, then returns a receipt the host cannot publish.
            state(writer).remove("reject");
            state(writer).putBoolean("badVersion", true);
            var rejected = write(writer, charge(2));
            helper.assertTrue(rejected.code() == ResultCode.REFUSED && state(writer).getInt("calls") == 2
                            && state(writer).getString("reason").equals("CLEANUP")
                            && state(writer).getInt("restores") == 1 && value(writer) == 17
                            && !state(writer).hasUUID("record") && TwohSoulEnergy.get(writer) == SOULS
                            && PowerClass.STAND.attachGet(writer).getStamina() == 100
                            && OverwriteStates.authored(writer).isEmpty() && posts.get() == 0,
                    "Rejected receipt left a debit, overlay or success publication: " + rejected);
        } finally {
            NeoForge.EVENT_BUS.unregister(post);
        }
        helper.succeed();
    }

    // A provider's "nothing of mine on this" is not the target gone: the page must not read it as "target lost"
    @GameTest(template = "empty", batch = BATCH)
    public static void externalPlanWithNoEffectOnALiveTargetIsNotTargetLost(GameTestHelper helper) {
        var writer = writer(helper);
        state(writer).putUUID("partner", UUID.randomUUID());
        var plan = ExternalOverwrite.plan(writer, SELF, charge(2));
        helper.assertTrue(plan.check().code() == Code.WRONG_TARGET && state(writer).getInt("calls") == 0,
                "A live target was refused as " + plan.check().code());
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void externalPlanThatThrowsIsLoggedOncePerCause(GameTestHelper helper) {
        var writer = writer(helper);
        var logger = (Logger) LogManager.getLogger(ExternalOverwrite.class);
        var log = new Log();
        log.start();
        logger.addAppender(log);
        try {
            for (int asked = 1; asked <= 4; asked++) {
                state(writer).putInt("throws", asked);
                var code = ExternalOverwrite.plan(writer, SELF, charge(2)).check().code();
                helper.assertTrue(code == Code.DISABLED, "A plan that throws was answered with " + code);
            }
        } finally {
            logger.removeAppender(log);
            log.stop();
        }
        helper.assertTrue(log.lines.size() == 2 && log.lines.stream().allMatch(line -> line.contains(CHARGE.toString())),
                "Four plans that threw for two causes wrote " + log.lines);
        helper.succeed();
    }

    private static final class Log extends AbstractAppender {
        private final List<String> lines = new ArrayList<>();

        Log() {
            super("twoh-external-host-test", null, null, false, Property.EMPTY_ARRAY);
        }

        @Override
        public void append(LogEvent event) {
            lines.add(event.getMessage().getFormattedMessage());
        }
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void externalRechecksAfterPre(GameTestHelper helper) {
        var writer = writer(helper);
        var partner = partner(helper, writer);
        var result = duringPre(helper, writer, event -> state(partner).putInt("value", 70),
                () -> write(writer, charge(2)));
        helper.assertTrue(result.code() == ResultCode.TARGET_LOST && state(writer).getInt("calls") == 0
                        && OverwriteStates.authored(writer).isEmpty() && TwohSoulEnergy.get(writer) == SOULS
                        && value(writer) == 17 && value(partner) == 70,
                "A changed second participant reached native apply: " + result);
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void externalUndoRestoresReceipt(GameTestHelper helper) {
        var writer = writer(helper);
        var id = committed(helper, writer);
        var rows = TwohOverwriteView.authored(writer);
        helper.assertTrue(rows.size() == 1 && rows.getFirst().operation().equals(CHARGE)
                        && rows.getFirst().id() == TwohOverwriteView.authoredStateId(id),
                "My Writes omitted the external record");
        var other = writer(helper);
        TwohOverwriteRuntime.restoreOwn(other, rows.getFirst().id());
        helper.assertTrue(ExternalLedger.restoreOwn(other, id) != RestoreOutcome.RESTORED
                        && ExternalLedger.contains(writer.server, id) && value(writer) == 19,
                "A different writer could release the record");
        // This write is over long before he could have said his line for the list.
        helper.assertTrue(ExternalLedger.restoreOwn(writer, id) == RestoreOutcome.RESTORED
                        && ExternalLedger.restoreOwn(writer, id) != RestoreOutcome.RESTORED
                        && value(writer) == 17 && state(writer).getInt("restores") == 1
                        && state(writer).getString("reason").equals("MANUAL")
                        && TwohSoulEnergy.get(writer) == SOULS - PRICE
                        && PowerClass.STAND.attachGet(writer).getStamina() == 60,
                "Own undo replayed, refunded, charged or lost the native receipt");
        closed(helper, writer, id);
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void whatAnAddonWroteOnHimselfGoesBackOnceHeHasSpoken(GameTestHelper helper) {
        var writer = writer(helper);
        writtenOnHimself(helper, writer);
        long row = TwohOverwriteView.authored(writer).getFirst().id();
        TwohOverwriteRuntime.restoreOwn(writer, row);
        helper.runAfterDelay(SPOKEN_TICKS - 1, () -> helper.assertValueEqual(value(writer), 18, "What is on him while he speaks"));
        helper.runAfterDelay(SPOKEN_TICKS, () -> {
            helper.assertTrue(value(writer) == 17 && state(writer).getInt("restores") == 1
                    && state(writer).getString("reason").equals("MANUAL"), "It did not go back when he had spoken: " + state(writer));
            helper.succeed();
        });
    }

    /** His page shows both as written on him. Only what is on his body has the act. */
    @GameTest(template = "empty", batch = BATCH)
    public static void onHisPageAWriteOnTheThingInHisHandGoesBackAtOnce(GameTestHelper helper) {
        var ofThing = new ArrayList<CustomPacketPayload>();
        var ofBody = new ArrayList<CustomPacketPayload>();
        var onThing = player(helper, ofThing);
        var onBody = player(helper, ofBody);
        onThing.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.CLOCK));
        state(onThing).putBoolean("inHand", true);
        var order = new TwohOverwriteOrder(HELD, TargetMode.SELF, 0, "", "", false, null).withExternal(INPUT, null);
        for (var writer : List.of(onThing, onBody)) {
            give(helper, writer);
            helper.assertValueEqual(write(writer, order).code(), ResultCode.SUCCESS, "External write");
            var page = open(helper, writer, writer == onThing ? ofThing : ofBody);
            TwohOverwriteWrites.arm(writer, new OverwriteClientPayloads.Arm(page.nonce(), SELF_ROW,
                    TwohBlockUndoGameTests.operation("restore_truth", page.self().snapshot().states().getFirst().index()), -1));
        }
        helper.assertTrue(!TwohOverwriteCharges.speaking(onThing) && value(onThing) == 17 && state(onThing).getInt("restores") == 1,
                "The thing in his hand did not go back at once: " + state(onThing));
        helper.assertTrue(ofThing.stream().noneMatch(packet -> packet instanceof OverwriteChargeV2Payload charge
                && charge.phase() == ChargePhase.START), "His book was closed for a thing in his hand");
        helper.assertTrue(TwohOverwriteCharges.speaking(onBody) && value(onBody) == 18, "He does not speak for his own body: " + state(onBody));
        helper.runAfterDelay(SPOKEN_TICKS - 1, () -> helper.assertValueEqual(value(onBody), 18, "What is on him while he speaks"));
        helper.runAfterDelay(SPOKEN_TICKS, () -> {
            helper.assertTrue(value(onBody) == 17 && state(onBody).getInt("restores") == 1, "It did not go back when he had spoken: " + state(onBody));
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void externalFinishAndSupersedeClose(GameTestHelper helper) {
        var writer = writer(helper);
        var first = committed(helper, writer);
        state(writer).remove("record");
        state(writer).putInt("value", 0);
        helper.assertTrue(ExternalLedger.restoreOwn(writer, first) == RestoreOutcome.FINISHED && value(writer) == 0,
                "Undo treated a consumed effect as a restoration");
        closed(helper, writer, first);
        var second = committed(helper, writer);
        state(writer).putUUID("record", UUID.randomUUID());
        state(writer).putInt("value", 71);
        helper.assertTrue(ExternalLedger.restoreOwn(writer, second) == RestoreOutcome.SUPERSEDED
                        && value(writer) == 71 && state(writer).getInt("restores") == 0,
                "A stale write overwrote a newer generation");
        closed(helper, writer, second);
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void externalUnavailableAndConflictRetry(GameTestHelper helper) {
        var writer = writer(helper);
        var partner = partner(helper, writer);
        var id = committed(helper, writer);
        var detached = state(partner);
        partner.getPersistentData().remove(HANDLER.toString());
        helper.assertTrue(ExternalLedger.restoreOwn(writer, id) == RestoreOutcome.UNAVAILABLE
                        && ExternalLedger.contains(writer.server, id) && value(writer) == 19,
                "Missing secondary state consumed the receipt or undid only the first member");
        partner.getPersistentData().put(HANDLER.toString(), detached);
        detached.putInt("value", 70);
        helper.assertTrue(ExternalLedger.restoreOwn(writer, id) == RestoreOutcome.CONFLICT
                        && record(helper, writer).equals(id) && value(writer) == 19 && value(partner) == 70,
                "A conflicting group restore was reported as finished");
        detached.putInt("value", 31);
        undo(helper, writer, id);
        helper.assertTrue(value(writer) == 17 && value(partner) == 29 && OverwriteStates.visibleFind(partner, id) == null,
                "The retry did not restore the complete group");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void externalWriteWaitsOutItsParticipantsErasure(GameTestHelper helper) {
        var writer = writer(helper);
        var partner = partner(helper, writer);
        var id = committed(helper, writer);
        UUID partnerId = partner.getUUID();
        TwohSoulEnergy.grantAscension(writer);
        try {
            int reconciles = state(writer).getInt("reconciles");
            helper.assertTrue(DisplacedPlayers.erase(writer, partner, 0), "Could not erase the participant");
            helper.assertTrue(ExternalLedger.contains(writer.server, id) && state(writer).getInt("reconciles") == reconciles,
                    "Erasing a participant reported it to the ledger as a death");
            var row = DisplacedPlayers.rows(writer).getFirst();
            helper.assertTrue(DisplacedPlayers.restore(writer, row.id())
                            && helper.getLevel().getEntity(partnerId) instanceof LivingEntity returned
                            && value(returned) == 31, "The participant did not come back with the write's state");
            undo(helper, writer, id);
        } finally {
            var returned = helper.getLevel().getEntity(partnerId);
            if (returned != null) returned.discard();
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void externalLifecycleBoundToHandler(GameTestHelper helper) {
        var writer = writer(helper);
        var id = committed(helper, writer);
        helper.assertTrue(!OverwriteLifecycle.complete(writer.server, CHARGE, id)
                        && !OverwriteLifecycle.complete(writer.server, HANDLER, UUID.randomUUID())
                        && ExternalLedger.contains(writer.server, id), "An unrelated notification closed the write");
        state(writer).remove("record");
        state(writer).putInt("value", 0);
        helper.assertTrue(OverwriteLifecycle.complete(writer.server, HANDLER, id)
                        && !OverwriteLifecycle.complete(writer.server, HANDLER, id)
                        && value(writer) == 0 && state(writer).getInt("restores") == 0,
                "Completion replayed the original action, ran undo or accepted a duplicate");
        closed(helper, writer, id);
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void externalReconcilesWithoutReplay(GameTestHelper helper) {
        var writer = writer(helper);
        var id = committed(helper, writer);
        var viewer = player(helper, new ArrayList<>());
        int before = state(writer).getInt("reconciles");
        NeoForge.EVENT_BUS.post(new PlayerEvent.StartTracking(viewer, writer));
        helper.assertTrue(state(writer).getInt("reconciles") > before
                        && id.equals(state(viewer).getUUID("tracked"))
                        && record(helper, writer).equals(id) && state(writer).getInt("calls") == 1
                        && value(writer) == 19 && TwohSoulEnergy.get(writer) == SOULS - PRICE,
                "An ACTIVE tracking reconciliation lost the overlay, skipped sync or replayed payment");
        undo(helper, writer, id);
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void externalExpiresThroughProvider(GameTestHelper helper) {
        var writer = writer(helper);
        var id = committed(helper, writer);
        helper.runAfterDelay(8, () -> {
            helper.assertTrue(state(writer).getString("reason").equals("EXPIRED")
                            && value(writer) == 17 && state(writer).getInt("restores") == 1,
                    "The native deadline did not trigger exactly one expiration");
            closed(helper, writer, id);
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void externalExpiryRetriesAfterAFailedTeardown(GameTestHelper helper) {
        var writer = writer(helper);
        var partner = partner(helper, writer);
        var id = committed(helper, writer);
        var detached = state(partner);
        partner.getPersistentData().remove(HANDLER.toString());
        helper.runAfterDelay(10, () -> {
            helper.assertTrue(ExternalLedger.contains(writer.server, id) && value(writer) == 19,
                    "Fixture: the expiry must fail while the participant's state is missing");
            partner.getPersistentData().put(HANDLER.toString(), detached);
        });
        helper.runAfterDelay(60, () -> {
            helper.assertTrue(!ExternalLedger.contains(writer.server, id) && value(writer) == 17 && value(partner) == 29
                            && state(writer).getString("reason").equals("EXPIRED"),
                    "A failed expiry was never retried while its targets stayed loaded");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void externalParticipantCapacity(GameTestHelper helper) {
        var writer = writer(helper);
        var partner = partner(helper, writer);
        var other = writer(helper);
        int targetLimit = TwohConfig.maxOverwritesPerTarget();
        int authorLimit = TwohConfig.maxOverwritesPerAuthor();
        try {
            TwohConfig.MAX_OVERWRITES_PER_TARGET.set(1);
            TwohConfig.MAX_OVERWRITES_PER_AUTHOR.set(1);
            var effect = OverwriteDefinitions.current().operation(TheWorldOverHeavenAddon.id("effect_beneficial"));
            helper.assertTrue(LivingOverwriteHandlers.apply(other, partner, effect, "minecraft:speed", 1, null, 20),
                    "Could not fill the second participant's capacity");
            var existing = OverwriteStates.records(partner).getFirst().id();
            helper.assertTrue(TwohOverwriteChecks.check(writer, SELF, charge(2)).code() == Code.LIMIT_REACHED
                            && write(writer, charge(2)).code() != ResultCode.SUCCESS
                            && OverwriteStates.authored(writer).isEmpty() && state(writer).getInt("calls") == 0
                            && TwohSoulEnergy.get(writer) == SOULS, "A full secondary target allowed part of the group");
            helper.assertTrue(OverwriteStates.restore(other, partner, existing), "Could not free secondary capacity");
            partner.getAttribute(Attributes.MAX_HEALTH).setBaseValue(80);
            helper.assertValueEqual(TwohOverwriteChecks.check(writer, SELF, charge(2)).cost(), 32L,
                    "Each member's mass must contribute before the final ceiling");
            partner.getAttribute(Attributes.MAX_HEALTH).setBaseValue(20);
            var id = committed(helper, writer);
            helper.assertTrue(OverwriteStates.authorLimitReached(writer)
                            && !OverwriteStates.canWrite(other, partner, effect.id())
                            && OverwriteStates.visibleFind(partner, id) != null
                            && TwohSoulEnergy.get(writer) == SOULS - PRICE,
                    "A group did not occupy one author row and each subject's slot at one rounded price");
            helper.assertTrue(OverwriteStates.restore(writer, partner, id)
                            && !OverwriteStates.authorLimitReached(writer)
                            && OverwriteStates.canWrite(other, partner, effect.id())
                            && value(writer) == 17 && value(partner) == 29,
                    "Undo through a participant left part of the group active");
            closed(helper, writer, id);
        } finally {
            TwohConfig.MAX_OVERWRITES_PER_TARGET.set(targetLimit);
            TwohConfig.MAX_OVERWRITES_PER_AUTHOR.set(authorLimit);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void externalRealmBinding(GameTestHelper helper) throws IOException {
        TwohRealmGameTests.heavenLevel(helper.getLevel());
        var owner = player(helper, new ArrayList<>());
        try {
            helper.assertTrue(RealmArrivalFixtures.sendPrepared(List.of(owner), 45), "Could not start the host realm");
            var session = TwohRealm.ownSessionId(owner).orElseThrow();
            give(helper, owner);
            var full = TwohOverwriteChecks.check(owner, SELF, charge(2).withPermanent(true));
            var bound = TwohOverwriteChecks.check(owner, SELF, charge(2));
            helper.assertTrue(full.code() == Code.OK && full.cost() == PRICE && bound.code() == Code.OK
                            && bound.cost() == 3, "Realm or permanent price incorrect: " + full + " / " + bound);
            var id = committed(helper, owner);
            var row = OverwriteStates.visibleFind(owner, id);
            helper.assertTrue(row != null && row.realm() != null && session.equals(row.realm().session())
                            && row.soulsPaid() == 3 && TwohSoulEnergy.get(owner) == SOULS - 3,
                    "The realm discount was not paired with its session");
            helper.assertTrue(RealmService.back(owner) && value(owner) == 17
                            && state(owner).getString("reason").equals("REALM_EXIT"),
                    "Leaving the realm failed to remove the native overlay");
            closed(helper, owner, id);
        } finally {
            RealmService.back(owner);
        }
        helper.succeed();
    }

    /** A provider that knows no lasting write is asked for its ordinary one: the price and the end of the arena are the host's. */
    @GameTest(template = "empty", batch = BATCH)
    public static void externalWriteThatShallLastOutlivesTheRealm(GameTestHelper helper) throws IOException {
        TwohRealmGameTests.heavenLevel(helper.getLevel());
        for (boolean ordinaryOnly : List.of(false, true)) {
            var owner = player(helper, new ArrayList<>());
            try {
                helper.assertTrue(RealmArrivalFixtures.sendPrepared(List.of(owner), 45), "Could not start the host realm");
                give(helper, owner);
                state(owner).putBoolean("ordinaryOnly", ordinaryOnly);
                helper.assertValueEqual(write(owner, charge(2).withPermanent(true)).code(), ResultCode.SUCCESS, "The lasting write");
                var id = record(helper, owner);
                helper.assertTrue(TwohSoulEnergy.get(owner) == SOULS - PRICE && OverwriteStates.visibleFind(owner, id).realm() == null,
                        "He paid " + (SOULS - TwohSoulEnergy.get(owner)) + " for " + OverwriteStates.visibleFind(owner, id));
                helper.assertTrue(RealmService.back(owner) && value(owner) == 19 && ExternalLedger.contains(owner.server, id),
                        "It ended with the realm");
                undo(helper, owner, id);
            } finally {
                RealmService.back(owner);
            }
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void externalPageQuoteBindsGeneration(GameTestHelper helper) {
        var packets = new ArrayList<CustomPacketPayload>();
        var writer = player(helper, packets);
        give(helper, writer);
        var partner = partner(helper, writer);
        var page = open(helper, writer, packets);
        var operation = charge(8).wire(-1);
        var quote = quote(writer, packets, page, new OverwriteQuotes.Selection(SELF_ROW, operation));
        helper.assertTrue(quote.status() == Code.OK && quote.souls() == PRICE && quote.quoteId() != null
                        && quote.detail().effective().magnitude() == 2 && quote.detail().affectedCount() == 2
                        && quote.detail().durationTicks() == 6 && quote.detail().effective().inputs().equals(INPUT)
                        && quote.detail().resourceCosts().equals(Map.of(STAMINA, 40D)),
                "External quote lost effective inputs or grouped costs");
        var forged = charge(8).withExternal(Map.of("code", new WriteRequest.Text("7")), quote.quoteId());
        TwohOverwriteWrites.arm(writer, new OverwriteClientPayloads.Arm(page.nonce(), SELF_ROW, forged.wire(-1), -1));
        TwohOverwriteWrites.arm(writer, new OverwriteClientPayloads.Arm(page.nonce(), SELF_ROW,
                operation.withQuoteId(UUID.randomUUID()), -1));
        helper.assertTrue(state(writer).getInt("calls") == 0 && TwohSoulEnergy.get(writer) == SOULS,
                "A changed input or unrelated quote ID authorized the write");
        TwohOverwriteOrder.store(writer, charge(8).withExternal(INPUT, quote.quoteId()), 2);
        helper.assertValueEqual(TwohOverwriteOrder.preset(writer, 2), charge(8),
                "A saved preset lost its typed input or retained temporary authority");
        var arm = new OverwriteClientPayloads.Arm(page.nonce(), SELF_ROW, operation.withQuoteId(quote.quoteId()), -1);
        state(partner).putInt("value", 72);
        TwohOverwriteWrites.arm(writer, arm);
        state(partner).putInt("value", 29);
        TwohOverwriteWrites.arm(writer, arm);
        helper.assertTrue(state(writer).getInt("calls") == 0 && OverwriteStates.authored(writer).isEmpty()
                        && TwohSoulEnergy.get(writer) == SOULS, "An expired or replayed selection reached apply");
        var fresh = quote(writer, packets, page, quote.selection());
        TwohOverwriteWrites.arm(writer, new OverwriteClientPayloads.Arm(page.nonce(), SELF_ROW,
                operation.withQuoteId(fresh.quoteId()), -1));
        helper.runAfterDelay(SPOKEN_TICKS, () -> {
            helper.assertTrue(value(writer) == 19 && value(partner) == 31 && TwohSoulEnergy.get(writer) == SOULS - PRICE,
                    "A fresh quote did not commit its displayed group");
            undo(helper, writer, record(helper, writer));
            helper.succeed();
        });
    }

    /** What an add-on keeps of those a write is about moves on while he speaks. It may only cost no more than he was told. */
    @GameTest(template = "empty", batch = BATCH)
    public static void externalWriteOnHimselfOutlastsItsGeneration(GameTestHelper helper) {
        var moving = new ArrayList<CustomPacketPayload>();
        var growing = new ArrayList<CustomPacketPayload>();
        var moved = player(helper, moving);
        var dearer = player(helper, growing);
        var selection = new OverwriteQuotes.Selection(SELF_ROW, charge(2).wire(-1));
        var partners = new ArrayList<LivingEntity>();
        for (var writer : List.of(moved, dearer)) {
            var packets = writer == moved ? moving : growing;
            give(helper, writer);
            partners.add(partner(helper, writer));
            var page = open(helper, writer, packets);
            var quote = quote(writer, packets, page, selection);
            helper.assertTrue(quote.souls() == PRICE && press(writer, packets, page, selection, quote.quoteId()).isEmpty(),
                    "He was refused at the press: " + quote);
        }
        helper.runAfterDelay(20, () -> {
            state(partners.getFirst()).putInt("value", 72);
            partners.getLast().getAttribute(Attributes.MAX_HEALTH).setBaseValue(80);
        });
        helper.runAfterDelay(SPOKEN_TICKS, () -> {
            helper.assertTrue(value(moved) == 19 && value(partners.getFirst()) == 74
                    && TwohSoulEnergy.get(moved) == SOULS - PRICE, "What moved on meanwhile stopped the write he spoke for");
            undo(helper, moved, record(helper, moved));
            var refused = last(growing, OverwriteChargeV2Payload.class);
            helper.assertTrue(refused.phase() == ChargePhase.END && refused.results().size() == 1
                            && refused.results().getFirst().code() == ResultCode.PRICE_CHANGED
                            && refused.results().getFirst().number() > PRICE
                            && state(dearer).getInt("calls") == 0 && TwohSoulEnergy.get(dearer) == SOULS,
                    "A write that has grown dearer than he was told: " + refused);
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void everyPriceThePageShowedStillCounts(GameTestHelper helper) {
        var packets = new ArrayList<CustomPacketPayload>();
        var writer = player(helper, packets);
        give(helper, writer);
        var page = open(helper, writer, packets);
        var selection = new OverwriteQuotes.Selection(SELF_ROW, charge(2).wire(-1));
        double multiplier = TwohConfig.SOUL_COST_MULTIPLIER.get();
        var cheaper = quote(writer, packets, page, selection);
        TwohConfig.SOUL_COST_MULTIPLIER.set(multiplier * 2);
        try {
            var dearer = press(writer, packets, page, selection, cheaper.quoteId());
            helper.assertTrue(dearer.size() == 1 && dearer.getFirst().results().size() == 1
                            && dearer.getFirst().results().getFirst().code() == ResultCode.PRICE_CHANGED
                            && Double.valueOf(PRICE * 2).equals(dearer.getFirst().results().getFirst().number())
                            && state(writer).getInt("calls") == 0 && TwohSoulEnergy.get(writer) == SOULS,
                    "A write that costs more than the page showed: " + dearer);
        } finally {
            TwohConfig.SOUL_COST_MULTIPLIER.set(multiplier);
        }
        var shown = quote(writer, packets, page, selection);
        quote(writer, packets, page, selection);
        int pressed = packets.size();
        helper.assertTrue(press(writer, packets, page, selection, shown.quoteId()).isEmpty(), "He did not speak for it");
        helper.runAfterDelay(SPOKEN_TICKS, () -> {
            var written = ends(packets, pressed);
            helper.assertTrue(written.size() == 1 && written.getFirst().results().size() == 1
                            && written.getFirst().results().getFirst().code() == ResultCode.SUCCESS
                            && state(writer).getInt("calls") == 1 && TwohSoulEnergy.get(writer) == SOULS - PRICE,
                    "The price he pressed for was shown, and only asked again since: " + written);
            var again = press(writer, packets, page, selection, shown.quoteId());
            helper.assertTrue(again.isEmpty() && !TwohOverwriteCharges.speaking(writer) && state(writer).getInt("calls") == 1
                            && TwohSoulEnergy.get(writer) == SOULS - PRICE,
                    "The same press once more must do nothing and leave its answer standing: " + again);
            var unknown = press(writer, packets, page, selection, UUID.randomUUID());
            helper.assertTrue(unknown.size() == 1 && unknown.getFirst().results().size() == 1
                            && unknown.getFirst().results().getFirst().code() == ResultCode.TARGET_LOST
                            && state(writer).getInt("calls") == 1, "A price the page never showed: " + unknown);
            undo(helper, writer, record(helper, writer));
            helper.succeed();
        });
    }

    /** What the server answers at once to a press for the price of {@code quote}: nothing when he begins to speak. */
    private static List<OverwriteChargeV2Payload> press(ServerPlayer writer, List<CustomPacketPayload> packets,
            OverwritePagePayload page, OverwriteQuotes.Selection selection, UUID quote) {
        int before = packets.size();
        TwohOverwriteWrites.arm(writer, new OverwriteClientPayloads.Arm(page.nonce(), selection.target(),
                selection.operation().withQuoteId(quote), -1));
        return ends(packets, before);
    }

    private static List<OverwriteChargeV2Payload> ends(List<CustomPacketPayload> packets, int from) {
        return packets.subList(from, packets.size()).stream().filter(OverwriteChargeV2Payload.class::isInstance)
                .map(OverwriteChargeV2Payload.class::cast).filter(end -> end.phase() == ChargePhase.END).toList();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void beneficialPlayerWritesDoNotPrompt(GameTestHelper helper) {
        try (var pair = new MarkedPlayers(helper)) {
            var heal = new TwohOverwriteOrder(TheWorldOverHeavenAddon.id("heal"), TargetMode.CROSSHAIR,
                    5, "", "normal", false, null);
            var cow = helper.spawn(EntityType.COW, new BlockPos(2, 1, 2));
            cow.getAttribute(Attributes.MAX_HEALTH).setBaseValue(20);
            cow.setHealth(10);
            pair.other.setHealth(10);
            helper.assertTrue(OverwriteMarks.contact(pair.writer, cow), "Could not mark the control");
            var control = TwohOverwriteChecks.check(pair.writer, new Bound(TargetKind.MARK, cow.getUUID(), false), heal);
            var price = TwohOverwriteChecks.check(pair.writer, pair.mark, heal);
            helper.assertTrue(price.code() == Code.OK && control.code() == Code.OK && price.cost() == control.cost(),
                    "Healing a marked player changed the price or required permission");
            var result = TwohOverwriteWrites.write(pair.writer, pair.mark, pair.target, heal);
            helper.assertTrue(result.code() == ResultCode.SUCCESS && pair.other.getHealth() == 15
                            && TwohSoulEnergy.get(pair.writer) == SOULS - price.cost(),
                    "Healing another player did not apply immediately");
            helper.assertTrue(TwohOverwriteChecks.check(pair.writer, pair.mark, pair.order).code() == Code.OK
                            && pair.received.stream().noneMatch(packet -> packet.type().id().getPath().contains("consent")),
                    "A beneficial write still needs a reply");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void externalDirectPlayerQuoteAndUndo(GameTestHelper helper) {
        try (var pair = new MarkedPlayers(helper)) {
            var plan = ExternalOverwrite.plan(pair.writer, pair.mark, pair.order);
            helper.assertTrue(plan.check().code() == Code.OK && plan.request().target() instanceof SubjectRef.Entity target
                            && target.kind() == SubjectRef.Kind.PLAYER && target.entityId().equals(pair.other.getUUID()),
                    "The selected player was not a direct participant");
            var selection = new OverwriteQuotes.Selection(pair.target, pair.order.wire(-1));
            var quote = quote(pair.writer, pair.inbox, pair.page, selection);
            helper.assertTrue(quote.status() == Code.OK && quote.souls() == 0 && quote.quoteId() != null,
                    "The selected player did not get a free quote");
            var arm = new OverwriteClientPayloads.Arm(pair.page.nonce(), pair.target,
                    pair.order.wire(-1).withQuoteId(quote.quoteId()), -1);
            TwohOverwriteWrites.arm(pair.writer, arm);
            TwohOverwriteWrites.arm(pair.writer, arm);
            helper.assertTrue(value(pair.other) == 18 && value(pair.writer) == 17
                            && TwohSoulEnergy.get(pair.writer) == SOULS && state(pair.writer).getInt("calls") == 1,
                    "The write affected the wrong player, charged souls or replayed");
            undo(helper, pair.writer, record(helper, pair.writer));
            helper.assertTrue(value(pair.other) == 17, "Undo missed the selected player");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void undoingAnotherAddonsWriteFromTheListIsSeenOnItsTarget(GameTestHelper helper) {
        try (var pair = new MarkedPlayers(helper)) {
            helper.assertValueEqual(TwohOverwriteWrites.write(pair.writer, pair.mark, pair.target, pair.order).code(),
                    ResultCode.SUCCESS, "External write");
            var id = record(helper, pair.writer);
            pair.other.setPos(pair.writer.position().add(5, 0, 0));
            pair.inbox.clear();
            NetworkRegistry.handleModdedPayload(pair.writer.connection, new ServerboundCustomPayloadPacket(
                    new OverwriteClientPayloads.EndProcess(TwohOverwriteView.authored(pair.writer).getFirst().id())));
            closed(helper, pair.writer, id);
            var shown = pair.inbox.stream().filter(OverwriteFxPayload.class::isInstance).map(OverwriteFxPayload.class::cast)
                    .filter(fx -> fx.kind() == FxKind.SUCCESS).toList();
            helper.assertTrue(shown.size() == 1 && shown.getFirst().targets().size() == 1
                            && shown.getFirst().targets().getFirst().entityId() == pair.other.getId()
                            && shown.getFirst().operations().getFirst().operationId()
                                    .equals(TheWorldOverHeavenAddon.id("restore_truth")),
                    "The undoing must show on entity " + pair.other.getId() + ", not on its author " + pair.writer.getId()
                            + ": " + shown);
        }
        helper.succeed();
    }

    /** Its target may be gone by then, and an add-on need not have told the page who it was. */
    @GameTest(template = "empty", batch = BATCH)
    public static void undoingAnotherAddonsWriteWithoutItsTargetIsSeenAtItsPlace(GameTestHelper helper) {
        try (var pair = new MarkedPlayers(helper)) {
            var place = helper.absolutePos(new BlockPos(2, 1, 2));
            for (var target : new UUID[] {UUID.randomUUID(), null}) {
                pair.inbox.clear();
                TwohWriteFx.undone(pair.writer.server, pair.writer, new OverwriteStates.AuthoredRecord(UUID.randomUUID(),
                        pair.writer.getUUID(), TheWorldOverHeavenAddon.id("will_ally"), target, Component.empty(),
                        helper.getLevel().dimension().location(), place, 0), null, TargetRef.NONE);
                var shown = pair.inbox.stream().filter(OverwriteFxPayload.class::isInstance).map(OverwriteFxPayload.class::cast)
                        .filter(fx -> fx.kind() == FxKind.SUCCESS).toList();
                helper.assertTrue(shown.size() == 1 && shown.getFirst().targets().getFirst().entityId() == -1
                                && place.equals(shown.getFirst().targets().getFirst().position()),
                        "The undoing must show at the place of the write " + place + ": " + shown);
            }
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void externalMarkedPlayerRechecked(GameTestHelper helper) {
        try (var pair = new MarkedPlayers(helper)) {
            var result = duringPre(helper, pair.writer, event -> OverwriteMarks.forget(pair.writer, pair.other.getUUID()),
                    () -> TwohOverwriteWrites.write(pair.writer, pair.mark, pair.target, pair.order));
            helper.assertTrue(result.code() != ResultCode.SUCCESS && state(pair.writer).getInt("calls") == 0
                            && value(pair.other) == 17 && OverwriteStates.authored(pair.writer).isEmpty(),
                    "A write survived the removal of its target mark in Pre");
        }
        helper.succeed();
    }

    private static final class MarkedPlayers implements AutoCloseable {
        final List<CustomPacketPayload> inbox = new ArrayList<>();
        final List<CustomPacketPayload> received = new ArrayList<>();
        final TwohMockPlayer writer;
        final TwohMockPlayer other;
        final Bound mark;
        final TargetRef target;
        final OverwritePagePayload page;
        final TwohOverwriteOrder order = new TwohOverwriteOrder(ALLY, TargetMode.CROSSHAIR, 0, "", "", false, null)
                .withExternal(INPUT, null);

        MarkedPlayers(GameTestHelper helper) {
            writer = player(helper, inbox);
            other = player(helper, received);
            give(helper, writer);
            helper.assertTrue(OverwriteMarks.contact(writer, other), "Could not mark the other player");
            page = open(helper, writer, inbox);
            target = new TargetRef(TargetKind.MARK, page.marks().getFirst().row());
            mark = TwohOverwriteRuntime.state(writer).session.resolve(target);
        }

        @Override public void close() {
            OverwriteMarks.clear(writer);
            TwohOverwriteRuntime.clear(writer);
        }
    }

    private static <T extends CustomPacketPayload> T last(List<CustomPacketPayload> packets, Class<T> type) {
        return packets.reversed().stream().filter(type::isInstance).map(type::cast).findFirst()
                .orElseThrow(() -> new AssertionError("No " + type.getSimpleName() + " sent"));
    }

    private static OverwritePagePayload open(GameTestHelper helper, ServerPlayer writer, List<CustomPacketPayload> packets) {
        helper.assertTrue(new TwohOverwriteRuntime().openPage(writer), "Could not open a live page");
        return last(packets, OverwritePagePayload.class);
    }

    private static OverwriteQuotes.Quote quote(ServerPlayer writer, List<CustomPacketPayload> packets,
            OverwritePagePayload page, OverwriteQuotes.Selection selection) {
        int id = packets.size();
        TwohOverwriteChecks.quoteOperations(writer, new OverwriteQuotes.Request(page.nonce(), id, List.of(selection)));
        var reply = last(packets, OverwriteQuotes.Reply.class);
        if (reply.requestId() != id || !reply.nonce().equals(page.nonce()) || reply.quotes().size() != 1
                || !reply.quotes().getFirst().selection().equals(selection)) {
            throw new AssertionError("Quote did not echo the current selection");
        }
        return reply.quotes().getFirst();
    }

    private static TwohMockPlayer player(GameTestHelper helper, List<CustomPacketPayload> packets) {
        var player = new TwohMockPlayer(helper, packet -> {
            if (packet instanceof ClientboundCustomPayloadPacket custom) packets.add(custom.payload());
        });
        NetworkRegistry.configureMockConnection(player.connection.getConnection());
        initialize(player, 17);
        // TwohMockPlayer registers its own success/failure listener to clear runtime state, unsummon and discard.
        helper.getLevel().addNewPlayer(player);
        return player;
    }

    private static TwohMockPlayer writer(GameTestHelper helper) {
        var writer = player(helper, new ArrayList<>());
        give(helper, writer);
        return writer;
    }

    private static void give(GameTestHelper helper, ServerPlayer writer) {
        var type = TheWorldOverHeavenAddon.TWOH.get();
        var power = PowerClass.STAND.attachGet(writer);
        helper.assertTrue(StandPowerTransitions.insert(power, new StandInstance(type)).applied()
                        && type.summon(writer, power), "Could not summon TWOH");
        power.setStamina(100);
        TwohSoulEnergy.set(writer, SOULS);
    }

    private static LivingEntity partner(GameTestHelper helper, ServerPlayer writer) {
        var cow = helper.spawn(EntityType.COW, new BlockPos(2, 1, 2));
        cow.getAttribute(Attributes.MAX_HEALTH).setBaseValue(20);
        cow.setHealth(20);
        initialize(cow, 29);
        state(writer).putUUID("partner", cow.getUUID());
        return cow;
    }

    /** The ledger round trip starts from the same runtime commit as the live group tests. */
    public record Group(ServerPlayer writer, LivingEntity partner, UUID id) {
        public boolean active() { return value(writer) == 19 && value(partner) == 31; }
        public boolean restored() { return value(writer) == 17 && value(partner) == 29; }
    }

    public static Group committedGroup(GameTestHelper helper) {
        var writer = writer(helper);
        var partner = partner(helper, writer);
        return new Group(writer, partner, committed(helper, writer));
    }

    /** A write of 40 ticks on himself. */
    static void writtenOnHimself(GameTestHelper helper, ServerPlayer writer) {
        initialize(writer, 17);
        var order = new TwohOverwriteOrder(ALLY, TargetMode.SELF, 0, "", "", false, null).withExternal(INPUT, null);
        helper.assertValueEqual(write(writer, order).code(), ResultCode.SUCCESS, "External write");
    }

    /** The same write on another player. Its handler cannot undo it while the {@link #HANDLER} data of that player is away. */
    static void writtenOn(GameTestHelper helper, ServerPlayer writer, ServerPlayer other) {
        initialize(other, 17);
        helper.assertTrue(OverwriteMarks.contact(writer, other), "Could not mark the other player");
        var order = new TwohOverwriteOrder(ALLY, TargetMode.CROSSHAIR, 0, "", "", false, null).withExternal(INPUT, null);
        helper.assertValueEqual(TwohOverwriteWrites.write(writer, new Bound(TargetKind.MARK, other.getUUID(), false),
                new TargetRef(TargetKind.MARK, 0), order).code(), ResultCode.SUCCESS, "External write");
    }

    /** The same write on both of them. */
    static void writtenOnBoth(GameTestHelper helper, ServerPlayer writer, ServerPlayer other, LivingEntity partner) {
        initialize(writer, 17);
        initialize(partner, 29);
        state(writer).putUUID("partner", partner.getUUID());
        writtenOn(helper, writer, other);
    }

    /** Only the undo of that write can bring him back now, and the handler needs a moment for it. */
    static void partnerDies(GameTestHelper helper, ServerPlayer writer, LivingEntity partner) {
        var body = new CompoundTag();
        helper.assertTrue(partner.save(body), "The fixture's creature has no saved form");
        state(writer).put("dead", body);
        partner.remove(Entity.RemovalReason.KILLED);
    }

    private static TwohOverwriteOrder charge(int amount) {
        return new TwohOverwriteOrder(CHARGE, TargetMode.SELF, amount, "", "tune", false, null)
                .withExternal(INPUT, null);
    }

    private static ChargeResult write(ServerPlayer writer, TwohOverwriteOrder order) {
        return TwohOverwriteWrites.write(writer, SELF, SELF_ROW, order);
    }

    private static ChargeResult duringPre(GameTestHelper helper, ServerPlayer writer,
            Consumer<RealityOverwriteEvent.Pre> action, java.util.function.Supplier<ChargeResult> write) {
        var calls = new AtomicInteger();
        Consumer<RealityOverwriteEvent.Pre> pre = event -> {
            if (event.user() == writer) {
                calls.incrementAndGet();
                action.accept(event);
            }
        };
        NeoForge.EVENT_BUS.addListener(RealityOverwriteEvent.Pre.class, pre);
        try {
            var result = write.get();
            helper.assertValueEqual(calls.get(), 1, "External Pre count for " + result);
            return result;
        } finally {
            NeoForge.EVENT_BUS.unregister(pre);
        }
    }

    private static UUID committed(GameTestHelper helper, ServerPlayer writer) {
        var result = write(writer, charge(2));
        helper.assertValueEqual(result.code(), ResultCode.SUCCESS, "External write");
        return record(helper, writer);
    }

    private static UUID record(GameTestHelper helper, ServerPlayer writer) {
        var rows = OverwriteStates.authored(writer);
        helper.assertValueEqual(rows.size(), 1, "External author rows");
        var id = rows.getFirst().id();
        helper.assertTrue(ExternalLedger.contains(writer.server, id), "Missing external receipt");
        return id;
    }

    private static void undo(GameTestHelper helper, ServerPlayer writer, UUID id) {
        helper.assertValueEqual(ExternalLedger.restoreOwn(writer, id), RestoreOutcome.RESTORED, "Native undo");
        closed(helper, writer, id);
    }

    private static void closed(GameTestHelper helper, ServerPlayer writer, UUID id) {
        helper.assertTrue(!ExternalLedger.contains(writer.server, id) && OverwriteStates.authored(writer).isEmpty()
                        && OverwriteStates.visibleFind(writer, id) == null, "A closed write remained indexed");
    }

    private static void initialize(Entity entity, int value) {
        var data = new CompoundTag();
        data.putInt("value", value);
        entity.getPersistentData().put(HANDLER.toString(), data);
    }

    static CompoundTag state(Entity entity) { return entity.getPersistentData().getCompound(HANDLER.toString()); }
    static int value(Entity entity) { return state(entity).getInt("value"); }

    /** A per-entity counter with a generation and one owner. No static player, level or receipt storage. */
    private static final class Provider implements FollowingProvider {
        @Override public List<OperationSchema> schema() {
            var fields = Map.of("code", new OperationSchema.Field(OperationSchema.InputKind.TEXT, true,
                    Optional.empty(), Set.of()));
            var charge = new OperationSchema.Mode(Set.of(SubjectRef.Kind.SELF), Intent.BENEFICIAL, SelfAccess.DIRECT,
                    Optional.of(new OperationSchema.Magnitude(1, 8, 1, "level")), Set.of(), fields);
            var selected = new OperationSchema.Mode(Set.of(SubjectRef.Kind.SELF, SubjectRef.Kind.PLAYER),
                    Intent.BENEFICIAL, SelfAccess.DIRECT, Optional.empty(), Set.of(), fields);
            return List.of(new OperationSchema(CHARGE, 2, OperationSchema.Kind.STATE, Map.of("tune", charge, "boost", charge)),
                    new OperationSchema(ALLY, 2, OperationSchema.Kind.STATE, Map.of("", selected)),
                    new OperationSchema(HELD, 2, OperationSchema.Kind.STATE, Map.of("", new OperationSchema.Mode(
                            Set.of(SubjectRef.Kind.SELF, SubjectRef.Kind.HELD_ITEM), Intent.BENEFICIAL, SelfAccess.DIRECT,
                            Optional.empty(), Set.of(), fields))));
        }

        /** Asked for on himself, it may have found what it is for in his hand. */
        private static SubjectRef found(SubjectRef.Entity target, Entity entity) {
            if (!(entity instanceof ServerPlayer holder) || !state(holder).getBoolean("inHand")) return target;
            return new SubjectRef.Item(SubjectRef.Kind.HELD_ITEM, target.dimension(), holder.getUUID(), "mainhand",
                    BuiltInRegistries.ITEM.getKey(holder.getMainHandItem().getItem()), Optional.empty());
        }

        private static WritePlan.Participant member(SubjectRef ref, Entity entity) {
            return new WritePlan.Participant(ref, HANDLER, Integer.toString(value(entity)), OptionalLong.empty());
        }

        @Override public WritePlan plan(WriteRequest request) {
            int thrown = state(request.writer()).getInt("throws");
            if (thrown == 4) throw new UnsupportedOperationException("the other cause");
            if (thrown > 0) throw new IllegalStateException("asked " + thrown + " times");
            if (!(request.target() instanceof SubjectRef.Entity target)) return new Refusal(Refusal.Code.WRONG_TARGET);
            if (request.parameters().permanent() && state(request.writer()).getBoolean("ordinaryOnly")) {
                return new Refusal(Refusal.Code.WRONG_TARGET);
            }
            var primary = request.level().getEntity(target.entityId());
            if (primary == null) return new Refusal(Refusal.Code.TARGET_LOST);
            var parts = new ArrayList<WritePlan.Participant>();
            parts.add(member(found(target, primary), primary));
            var author = state(request.writer());
            if (author.hasUUID("partner")) {
                var other = request.level().getEntity(author.getUUID("partner"));
                if (other == null) return new Refusal(Refusal.Code.TARGET_LOST);
                parts.add(member(new SubjectRef.Entity(SubjectRef.Kind.MOB, target.dimension(), other.getUUID()), other));
            }
            var price = CHARGE.equals(request.operationId())
                    ? new PriceTerms(request.parameters().option(), 2, 0.75, Map.of(STAMINA, 40D), Intent.BENEFICIAL)
                    : new PriceTerms("", 1, 1, Map.of(), Intent.BENEFICIAL);
            return new WritePlan.Ready(request.parameters(), (long) request.tier().number("duration_ticks", 0), price,
                    parts, Optional.empty(), Optional.empty(), new CompoundTag());
        }

        private static UUID subject(WritePlan.Participant member) {
            return member.subject() instanceof SubjectRef.Item item ? item.holder() : ((SubjectRef.Entity) member.subject()).entityId();
        }

        @Override public ApplyResult apply(ApplyContext context, WritePlan.Ready plan) {
            var writer = context.request().writer();
            var author = state(writer);
            author.putInt("calls", author.getInt("calls") + 1);
            author.putLong("balance", TwohSoulEnergy.get(writer));
            if (author.getBoolean("reject")) return new Refusal(Refusal.Code.TARGET_LOST);
            var receipt = new CompoundTag();
            receipt.putUUID("id", context.recordId());
            receipt.putString("code", ((WriteRequest.Text) plan.effective().inputs().get("code")).value());
            receipt.putInt("count", plan.participants().size());
            var before = new CompoundTag();
            var targets = new ArrayList<Entity>();
            for (var part : plan.participants()) {
                Entity entity = context.request().level().getEntity(subject(part));
                if (entity == null || !member(part.subject(), entity).equals(part)) {
                    return new Refusal(Refusal.Code.TARGET_LOST);
                }
                before.putInt(entity.getStringUUID(), value(entity));
                targets.add(entity);
            }
            receipt.put("before", before);
            int delta = Math.max(1, (int) plan.effective().magnitude());
            receipt.putInt("delta", delta);
            if (plan.price().resourceCosts().containsKey(STAMINA)) {
                var power = PowerClass.STAND.attachGet(writer);
                if (power.getStamina() < power.getStaminaCostShare(40)) {
                    return new Refusal(Refusal.Code.INSUFFICIENT_RESOURCE);
                }
                power.consumeStamina(40);
            }
            for (var entity : targets) {
                state(entity).putUUID("record", context.recordId());
                state(entity).putInt("value", value(entity) + delta);
            }
            return new Receipt(author.getBoolean("badVersion") ? 1 : 2, receipt);
        }

        private static Entity resolve(MinecraftServer server, UUID id) {
            for (var level : server.getAllLevels()) {
                var entity = level.getEntity(id);
                if (entity != null) return entity;
            }
            return null;
        }

        /** A dead partner is back the second time this is asked for, as when his place has to be loaded first. */
        private static void bringBack(MinecraftServer server, UUID author) {
            var writer = resolve(server, author);
            if (writer == null || !state(writer).contains("dead")) return;
            var data = state(writer);
            if (!data.getBoolean("placeLoaded")) {
                data.putBoolean("placeLoaded", true);
                return;
            }
            writer.level().addFreshEntity(EntityType.loadEntityRecursive(data.getCompound("dead"), writer.level(), body -> body));
            data.remove("dead");
        }

        @Override public Receipt follow(UUID recordId, Receipt receipt, LivingEntity former, LivingEntity body) {
            var saved = receipt.data();
            var before = saved.getCompound("before");
            before.putInt(body.getStringUUID(), before.getInt(former.getStringUUID()));
            before.remove(former.getStringUUID());
            body.getPersistentData().put(HANDLER.toString(), state(former).copy());
            return new Receipt(receipt.version(), saved);
        }

        @Override public RestoreOutcome restore(RestoreContext context, Receipt receipt) {
            var saved = receipt.data();
            var before = saved.getCompound("before");
            boolean rollback = context.reason() == RestoreContext.Reason.CLEANUP && receipt.version() == 1;
            if ((!rollback && receipt.version() != 2) || !context.recordId().equals(saved.getUUID("id"))
                    || !context.handlerId().equals(HANDLER) || saved.getInt("count") != context.participants().size()
                    || !new WriteRequest.Text(saved.getString("code")).equals(context.effective().inputs().get("code"))) {
                return RestoreOutcome.UNAVAILABLE;
            }
            bringBack(context.server(), context.authorId());
            var targets = new ArrayList<Entity>();
            for (var part : context.participants()) {
                var entity = resolve(context.server(), subject(part));
                if (entity == null || !state(entity).contains("value") || !before.contains(entity.getStringUUID())) {
                    return RestoreOutcome.UNAVAILABLE;
                }
                var data = state(entity);
                if (!data.hasUUID("record")) return RestoreOutcome.FINISHED;
                if (!data.getUUID("record").equals(context.recordId())) return RestoreOutcome.SUPERSEDED;
                int old = before.getInt(entity.getStringUUID());
                if (!part.generation().equals(Integer.toString(old)) || value(entity) != old + saved.getInt("delta")) {
                    return RestoreOutcome.CONFLICT;
                }
                targets.add(entity);
            }
            for (var entity : targets) {
                var data = state(entity);
                data.putInt("value", before.getInt(entity.getStringUUID()));
                data.remove("record");
                data.putString("reason", context.reason().name());
                data.putInt("restores", data.getInt("restores") + 1);
            }
            return RestoreOutcome.RESTORED;
        }

        @Override public RestoreOutcome reconcile(RestoreContext context, Receipt receipt) {
            var entity = resolve(context.server(), context.authorId());
            if (entity == null) return RestoreOutcome.UNAVAILABLE;
            var data = state(entity);
            data.putInt("reconciles", data.getInt("reconciles") + 1);
            return RestoreOutcome.ACTIVE;
        }

        @Override public void sync(RestoreContext context, Receipt receipt, ServerPlayer viewer) {
            if (context.reason() == RestoreContext.Reason.TRACKING) state(viewer).putUUID("tracked", context.recordId());
        }
    }
}
