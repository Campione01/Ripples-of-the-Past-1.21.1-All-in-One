package rotp.addons.twoh;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import java.util.stream.Collectors;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestInfo;
import net.minecraft.gametest.framework.GameTestListener;
import net.minecraft.gametest.framework.GameTestRunner;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.ServerboundCustomPayloadPacket;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import net.neoforged.neoforge.registries.NeoForgeRegistries;
import rotp.addons.twoh.net.OverwriteChargeV2Payload;
import rotp.addons.twoh.net.OverwriteClientPayloads;
import rotp.addons.twoh.net.OverwritePagePayload;
import rotp.addons.twoh.net.OverwriteWire.*;
import rotp.addons.twoh.overwrite.OverwriteDefinitions;
import rotp.addons.twoh.overwrite.OverwriteAvailability.Code;
import rotp.addons.twoh.overwrite.LivingOverwriteHandlers;
import rotp.addons.twoh.overwrite.OverwriteMarks;
import rotp.addons.twoh.overwrite.OverwriteStates;
import rotp.addons.twoh.overwrite.OverwriteTraceGameTests;
import rotp.addons.twoh.overwrite.limits.TwohCorpseLimits;
import rotp.addons.twoh.realm.RealmArrivalFixtures;
import rotp.addons.twoh.realm.RealmService;
import rotp.addons.twoh.timeflow.TimeFlowPayloads;
import rotp.addons.twoh.timeflow.TimeFlowSpec;
import rotp.addons.twoh.timeflow.TimeFlowSpec.Thought;
import rotp.addons.twoh.timeflow.TwohTimeFlow;
import rotp.addons.twoh.worldrules.TwohWorldRules;
import rotp.addons.twoh.worldrules.WorldRuleDefinition.Scope;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.api.time.LevelTimeRates;
import rotp.core.api.time.LevelTimeRates.Channel;
import rotp.core.api.time.TimeFlowFields;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandInstance;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TwohOverwriteRuntimeGameTests {
    private TwohOverwriteRuntimeGameTests() {}

    @GameTest(template = "empty", batch = "twoh_overwrite_runtime")
    public static void a53PartialPositionSettlesOnlySuccessfulTargets(GameTestHelper helper) {
        var moved = helper.spawn(EntityType.COW, new BlockPos(2, 4, 2));
        var refused = helper.spawn(EntityType.COW, new BlockPos(3, 4, 2));
        var amounts = java.util.Map.of(moved.getUUID(), 19L, refused.getUUID(), 37L);
        helper.assertTrue(TwohOverwriteRuntime.settledPositionPrice(amounts, java.util.List.of(moved, moved)) == 19,
                "A53 position settlement charged a refused target or counted one moved target twice");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_overwrite_runtime")
    public static void a53RuntimeClampsQuotesAndRefusesBeforeCharge(GameTestHelper helper) {
        var player = new TwohMockPlayer(helper);
        give(player);
        var cow = helper.spawn(EntityType.COW, new BlockPos(2, 4, 2));
        var wither = helper.spawn(EntityType.WITHER, new BlockPos(3, 4, 2));
        try {
            var cowTarget = new TwohOverwriteRuntime.Bound(TargetKind.CROSSHAIR, cow.getUUID(), false);
            var harm = TheWorldOverHeavenAddon.id("harm");
            var full = new TwohOverwriteOrder(harm, TargetMode.CROSSHAIR, 40, "", "", false, null);
            var capped = new TwohOverwriteOrder(harm, TargetMode.CROSSHAIR, 20, "", "", false, null);
            var fullQuote = TwohOverwriteRuntime.check(player, cowTarget, full);
            var cappedQuote = TwohOverwriteRuntime.check(player, cowTarget, capped);
            boolean restricted = rotp.addons.twoh.overwrite.limits.TwohCorpseLimits.restrictionsEnabled();
            helper.assertTrue(fullQuote.code() == Code.OK && cappedQuote.code() == Code.OK
                    && (restricted ? fullQuote.cost() == cappedQuote.cost() : fullQuote.cost() > cappedQuote.cost()),
                    "A53 runtime did not use the effective damage when quoting");
            if (restricted) {
                var boss = new TwohOverwriteRuntime.Bound(TargetKind.CROSSHAIR, wither.getUUID(), false);
                var erase = new TwohOverwriteOrder(TheWorldOverHeavenAddon.id("erase"), TargetMode.CROSSHAIR,
                        0, "", "", false, null);
                TwohSoulEnergy.set(player, 10_000);
                TwohOverwriteRuntime.state(player).assignments.put(boss, erase);
                helper.assertTrue(TwohOverwriteRuntime.check(player, boss, erase).code() == Code.CORPSE_SPINE_AND_THREE_REQUIRED
                        && !new TwohOverwriteRuntime().startCharge(player)
                        && !TwohOverwriteRuntime.charging(player) && wither.isAlive()
                        && PowerClass.STAND.attachGet(player).getAbilityCooldown("reality_overwrite") == 0
                        && TwohSoulEnergy.get(player) == 10_000,
                        "A53 corpse refusal reached charge, cooldown or payment");
            }
            helper.succeed();
        } finally {
            TwohOverwriteRuntime.clear(player);
            wither.discard();
            cow.discard();
            player.discard();
        }
    }

    @GameTest(template = "empty", batch = "twoh_overwrite_runtime")
    public static void o6AndO7PageRowsAndNonceGate(GameTestHelper helper) {
        var player = new TwohMockPlayer(helper);
        give(player);
        var a = helper.spawn(EntityType.COW, new BlockPos(2, 1, 2));
        var b = helper.spawn(EntityType.COW, new BlockPos(3, 1, 2));
        var c = helper.spawn(EntityType.COW, new BlockPos(4, 1, 2));
        OverwriteMarks.contact(player, a);
        OverwriteMarks.contact(player, b);
        var runtime = new TwohOverwriteRuntime();
        var data = TwohOverwriteRuntime.state(player);
        helper.assertTrue(runtime.openPage(player), "The actual page input did not open");
        var page = data.session.open(player, data);
        helper.assertTrue(page.marks().size() == 2 && page.marks().getFirst().entityId() == b.getId(),
                "Page omitted a mark, included an unmarked entity, or changed order");
        var target = new TargetRef(TargetKind.MARK, page.marks().getFirst().row());
        var operation = op("harm", TargetMode.CROSSHAIR, 4);
        TwohOverwriteRuntime.arm(player, new OverwriteClientPayloads.Arm(
                SessionNonce.from(UUID.randomUUID()), target, operation, -1));
        helper.assertTrue(data.assignments.isEmpty(), "Wrong nonce wrote an assignment");
        TwohOverwriteRuntime.arm(player, new OverwriteClientPayloads.Arm(page.nonce(), target, operation, -1));
        helper.assertTrue(data.assignments.size() == 1, "Live row did not accept an assignment");
        OverwriteMarks.forget(player, b.getUUID());
        helper.assertTrue(b.isAlive() && data.session.resolve(target) != null,
                "The stale client row must still resolve before the page update");
        TwohOverwriteRuntime.arm(player, new OverwriteClientPayloads.Arm(page.nonce(), target, operation, -1));
        helper.assertTrue(data.assignments.isEmpty(), "A stale row accepted a new assignment after its mark ended");
        var update = data.session.update(player, data);
        helper.assertTrue(update.removedMarks().contains(target.row()), "Lost row remained in update");
        var old = page.nonce();
        runtime.openPage(player);
        helper.assertTrue(!data.session.matches(player, old), "New page did not invalidate old one");
        TwohOverwriteRuntime.clear(player);
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_overwrite_runtime")
    public static void livingStateRowsCarryExactGameTime(GameTestHelper helper) {
        List<OverwritePagePayload> pages = new ArrayList<>();
        var player = new TwohMockPlayer(helper, packet -> {
            if (packet instanceof ClientboundCustomPayloadPacket custom
                    && custom.payload() instanceof OverwritePagePayload page) {
                pages.add(page);
            }
        });
        NetworkRegistry.configureMockConnection(player.connection.getConnection());
        give(player);
        var definitions = OverwriteDefinitions.current();
        try {
            helper.assertTrue(LivingOverwriteHandlers.apply(player, player,
                    definitions.operation(TheWorldOverHeavenAddon.id("effect_beneficial")),
                    "minecraft:speed", 1, null, 20), "R9_LIVING_FIXTURE_PERMANENT_WRITE");
            var permanent = OverwriteStates.records(player).getFirst();
            helper.assertTrue(LivingOverwriteHandlers.apply(player, player,
                    definitions.operation(TheWorldOverHeavenAddon.id("will_forbid")),
                    "attack", 0, null, 20), "R9_LIVING_FIXTURE_TIMED_WRITE");
            var timed = OverwriteStates.records(player).getLast();
            long expiry = timed.createdGameTime() + 1_200;
            if (!TwohCorpseLimits.restrictionsEnabled()) {
                // The unrestricted rules give this write no deadline. Keep a timed native record in this fixture.
                @SuppressWarnings("unchecked")
                var attachment = (AttachmentType<List<OverwriteStates.StateRecord>>)
                        NeoForgeRegistries.ATTACHMENT_TYPES.get(TheWorldOverHeavenAddon.id("overwrites"));
                timed = new OverwriteStates.StateRecord(timed.id(), timed.author(), timed.authorName(),
                        timed.operation(), timed.handler(), timed.option(), timed.magnitude(), timed.target(),
                        timed.createdGameTime(), timed.soulsPaid(), timed.hostile(), timed.modifiers(),
                        expiry, timed.effectValue(), timed.realm());
                player.setData(attachment, List.of(permanent, timed));
            }
            helper.assertTrue(expiry > 0 && timed.expiresGameTime() == expiry && permanent.expiresGameTime() == 0,
                    "R9_LIVING_FIXTURE_NATIVE_DEADLINES");

            var runtime = new TwohOverwriteRuntime();
            helper.assertTrue(runtime.openPage(player) && pages.size() == 1, "R9_LIVING_FIXTURE_PAGE_OPENED");
            var expected = Map.of(permanent.operation(), 0L, timed.operation(), expiry);
            var states = pages.getFirst().self().snapshot().states();
            helper.assertTrue(states.stream().collect(Collectors.toMap(StateRow::operation, StateRow::expiresGameTime))
                    .equals(expected), "R9_LIVING_ROW_EXPIRY page");
            var data = TwohOverwriteRuntime.state(player);
            var updated = data.session.update(player, data).self().snapshot().states();
            helper.assertTrue(updated.stream().collect(Collectors.toMap(StateRow::operation, StateRow::expiresGameTime))
                    .equals(expected), "R9_LIVING_ROW_EXPIRY update");
        } finally {
            for (var record : OverwriteStates.records(player)) {
                OverwriteStates.restore(player, record.id());
            }
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_overwrite_runtime")
    public static void o35PacketRateIsPerSenderAndExpires(GameTestHelper helper) {
        var player = new TwohMockPlayer(helper);
        var other = new TwohMockPlayer(helper);
        give(player);
        give(other);
        for (int i = 0; i < 10; i++) {
            helper.assertTrue(TwohOverwriteRuntime.acceptRequest(player), "A request inside the quota was denied");
        }
        helper.assertTrue(!TwohOverwriteRuntime.acceptRequest(player),
                "The eleventh request within a second bypassed the quota");
        helper.assertTrue(TwohOverwriteRuntime.acceptRequest(other), "One player's quota denied another player");
        helper.runAtTickTime(21, () -> {
            helper.assertTrue(TwohOverwriteRuntime.acceptRequest(player), "The request quota did not expire");
            TwohOverwriteRuntime.clear(player);
            TwohOverwriteRuntime.clear(other);
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "twoh_overwrite_runtime", timeoutTicks = 80)
    public static void o8ContactAndMarksHaveTheSamePrice(GameTestHelper helper) {
        var player = new TwohMockPlayer(helper);
        give(player);
        var target = helper.spawn(EntityType.COW, new BlockPos(2, 4, 2));
        target.getAttribute(Attributes.MAX_HEALTH).setBaseValue(20);
        target.setHealth(20);
        var stand = PowerClass.STAND.attachGet(player).getSummonedStandEntity();
        stand.moveTo(target.position().add(-0.5, 0, 0));
        var order = new TwohOverwriteOrder(TheWorldOverHeavenAddon.id("harm"), TargetMode.CROSSHAIR,
                20, "", "", false, null);
        var contact = TwohOverwriteRuntime.check(player,
                new TwohOverwriteRuntime.Bound(TargetKind.CROSSHAIR, target.getUUID(), true), order);
        helper.assertTrue(OverwriteMarks.contact(player, target), "Could not mark the contacted cow");
        var marked = TwohOverwriteRuntime.check(player,
                new TwohOverwriteRuntime.Bound(TargetKind.MARK, target.getUUID(), false), order);
        helper.assertTrue(contact.code() == Code.OK && marked.code() == Code.OK
                && contact.cost() == 20 && marked.cost() == contact.cost(),
                "Contact and marking must both quote the full 20 souls: " + contact + ", " + marked);
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_overwrite_runtime", timeoutTicks = 80)
    public static void o8BrokenContactCannotFire(GameTestHelper helper) {
        var player = new TwohMockPlayer(helper);
        give(player);
        TwohSoulEnergy.set(player, 100);
        var target = helper.spawn(EntityType.COW, new BlockPos(2, 4, 2));
        target.setNoGravity(true);
        var stand = PowerClass.STAND.attachGet(player).getSummonedStandEntity();
        stand.moveTo(target.position().add(-0.5, 0, 0));
        var runtime = new TwohOverwriteRuntime();
        var data = TwohOverwriteRuntime.state(player);
        var bound = new TwohOverwriteRuntime.Bound(TargetKind.CROSSHAIR, target.getUUID(), true);
        var order = new TwohOverwriteOrder(TheWorldOverHeavenAddon.id("harm"),
                TargetMode.CROSSHAIR, 4, "", "", false, null);
        data.assignments.put(bound, order);
        helper.assertTrue(runtime.startCharge(player), "In-reach contact charge did not start");
        helper.runAtTickTime(55, () -> {
            stand.moveTo(target.position().add(20, 0, 0));
            helper.assertTrue(target.isAlive() && TwohOverwriteRuntime.charging(player)
                    && !OverwriteMarks.hasMark(player, target)
                    && TwohOverwriteRuntime.check(player, bound, order).code() == Code.TARGET_LOST,
                    "Fixture did not break contact while charging a living, unmarked target");
            float healthBefore = target.getHealth();
            long soulsBefore = TwohSoulEnergy.get(player);
            runtime.releaseCharge(player, true);
            helper.assertTrue(target.getHealth() == healthBefore && TwohSoulEnergy.get(player) == soulsBefore
                    && data.assignments.containsKey(bound), "Broken contact changed health, souls or the assignment: "
                    + target.getHealth() + ", " + TwohSoulEnergy.get(player) + ", " + data.assignments.containsKey(bound));
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "twoh_overwrite_runtime", timeoutTicks = 80)
    public static void o13RestoringAnotherBodyRechecksItsMark(GameTestHelper helper) {
        var player = new TwohMockPlayer(helper);
        give(player);
        TwohSoulEnergy.set(player, 100);
        var target = helper.spawn(EntityType.COW, new BlockPos(2, 4, 2));
        target.setNoGravity(true);
        var definitions = OverwriteDefinitions.current();
        helper.assertTrue(LivingOverwriteHandlers.apply(player, target,
                definitions.operation(TheWorldOverHeavenAddon.id("effect_beneficial")),
                "minecraft:speed", 1, null, 20), "Could not write the standing effect");
        var stateId = OverwriteStates.records(target).getFirst().id();
        helper.assertTrue(OverwriteMarks.contact(player, target), "Could not mark the state target");
        var runtime = new TwohOverwriteRuntime();
        var data = TwohOverwriteRuntime.state(player);
        helper.assertTrue(runtime.openPage(player), "The restore page did not open");
        var page = data.session.open(player, data);
        var row = new TargetRef(TargetKind.MARK, page.marks().getFirst().row());
        var order = new TwohOverwriteOrder(TheWorldOverHeavenAddon.id("restore_truth"), TargetMode.CROSSHAIR,
                0, "", "", false, stateId);
        TwohOverwriteRuntime.arm(player, new OverwriteClientPayloads.Arm(page.nonce(), row,
                order.wire(0), -1));
        helper.assertTrue(data.assignments.containsValue(order) && runtime.startCharge(player),
                "Marked restore could not charge");
        helper.runAtTickTime(55, () -> {
            OverwriteMarks.forget(player, target.getUUID());
            runtime.releaseCharge(player, true);
            helper.assertTrue(OverwriteStates.records(target).stream().anyMatch(record -> record.id().equals(stateId))
                    && TwohSoulEnergy.get(player) == 100, "Restore succeeded or spent souls after the mark was lost");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "twoh_overwrite_runtime", timeoutTicks = 80)
    public static void o13EndProcessCannotRemoveAStandingRecord(GameTestHelper helper) {
        var player = new TwohMockPlayer(helper);
        give(player);
        var definitions = OverwriteDefinitions.current();
        helper.assertTrue(LivingOverwriteHandlers.apply(player, player,
                definitions.operation(TheWorldOverHeavenAddon.id("effect_beneficial")),
                "minecraft:speed", 1, null, 20), "Could not write the standing effect");
        var stateId = OverwriteStates.records(player).getFirst().id();
        var request = new OverwriteClientPayloads.EndProcess(stateId.getLeastSignificantBits() & Long.MAX_VALUE);
        NetworkRegistry.configureMockConnection(player.connection.getConnection());
        NetworkRegistry.handleModdedPayload(player.connection, new ServerboundCustomPayloadPacket(request));
        helper.assertTrue(TwohOverwriteRuntime.state(player).acceptedRequests.size() == 1,
                "End Process did not reach the registered request handler");
        helper.assertTrue(OverwriteStates.records(player).stream().anyMatch(record -> record.id().equals(stateId)),
                "End Process removed a standing state");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_overwrite_runtime", timeoutTicks = 80)
    public static void o8EarlyReleaseAndO9ExactPaidApply(GameTestHelper helper) {
        var player = new TwohMockPlayer(helper);
        give(player);
        player.setHealth(1);
        TwohSoulEnergy.set(player, 100);
        var runtime = new TwohOverwriteRuntime();
        var data = TwohOverwriteRuntime.state(player);
        helper.assertTrue(runtime.openPage(player), "Could not open page");
        var page = data.session.open(player, data);
        TwohOverwriteRuntime.arm(player, new OverwriteClientPayloads.Arm(page.nonce(),
                new TargetRef(TargetKind.SELF, -1), op("heal", TargetMode.SELF, 20), -1));
        helper.assertTrue(data.assignments.size() == 1 && runtime.startCharge(player), "No valid charge");
        runtime.releaseCharge(player, true);
        helper.assertTrue(player.getHealth() == 1 && TwohSoulEnergy.get(player) == 100 && data.assignments.size() == 1,
                "Early release changed health, souls or the assignment");
        helper.assertTrue(runtime.startCharge(player), "Could not start again after early release");
        var negator = new TwohMockPlayer(helper);
        rotp.core.api.stand.StandNullificationEvent.post(negator, player.position(), 4,
                TheWorldOverHeavenAddon.id("test_nullification"));
        helper.assertTrue(TwohOverwriteRuntime.charging(player),
                "Ordinary Stand nullification cancelled an overwrite charge");
        helper.runAtTickTime(55, () -> {
            runtime.releaseCharge(player, true);
            helper.assertTrue(player.getHealth() == 20 && TwohSoulEnergy.get(player) == 81 && data.assignments.isEmpty(),
                    "Heal release did not consume exactly the missing health quote");
            runtime.releaseCharge(player, true);
            helper.assertTrue(TwohSoulEnergy.get(player) == 81, "Second release charged twice");
            TwohOverwriteRuntime.clear(player);
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "twoh_overwrite_runtime", timeoutTicks = 200)
    public static void o65BatchSkipsFavoritesButSingleRowStillWorks(GameTestHelper helper) {
        var player = new TwohMockPlayer(helper);
        give(player);
        TwohSoulEnergy.set(player, 1000);
        var targets = new java.util.ArrayList<net.minecraft.world.entity.animal.Cow>();
        for (int i = 0; i < 5; i++) {
            var target = helper.spawn(EntityType.COW, new BlockPos(2 + i, 1, 2));
            helper.assertTrue(OverwriteMarks.contact(player, target), "Fixture did not mark cow " + i);
            targets.add(target);
        }
        var runtime = new TwohOverwriteRuntime();
        var data = TwohOverwriteRuntime.state(player);
        helper.assertTrue(runtime.openPage(player), "Could not open marks");
        var page = data.session.open(player, data);
        var rows = page.marks().stream().map(MarkRow::row).toList();
        helper.assertTrue(rows.size() == 5, "Five fixture marks must be visible");
        int favorite = rows.getFirst();
        UUID favoriteId = targets.getLast().getUUID();
        TwohOverwriteRuntime.favorite(player, new OverwriteClientPayloads.Favorite(page.nonce(), favorite, true));
        helper.assertTrue(data.session.open(player, data).marks().getFirst().favorite(),
                "Favorite flag did not reach the page");
        TwohOverwriteRuntime.arm(player, new OverwriteClientPayloads.Arm(page.nonce(), rows,
                op("erase", TargetMode.CROSSHAIR, 0), -1));
        helper.assertTrue(data.assignments.size() == 4
                && !data.assignments.containsKey(new TwohOverwriteRuntime.Bound(TargetKind.MARK, favoriteId, false)),
                "Bulk action included a favorite");
        TwohOverwriteRuntime.arm(player, new OverwriteClientPayloads.Arm(page.nonce(), java.util.List.of(favorite),
                op("erase", TargetMode.CROSSHAIR, 0), -1));
        helper.assertTrue(data.assignments.size() == 5, "Favorite could not be assigned alone");
        TwohOverwriteRuntime.arm(player, new OverwriteClientPayloads.Arm(page.nonce(), rows,
                op("will_forbid", TargetMode.CROSSHAIR, 0), -1));
        helper.assertTrue(data.assignments.values().stream().allMatch(order -> order.id().getPath().equals("erase")),
                "An operation with batch disabled overwrote the batch");
        helper.assertTrue(runtime.startCharge(player), "Bulk erase charge did not start");
        helper.runAtTickTime(170, () -> {
            runtime.releaseCharge(player, true);
            helper.assertTrue(targets.stream().allMatch(net.minecraft.world.entity.Entity::isRemoved)
                    && data.assignments.isEmpty(), "One release did not finish all five assigned actions");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "twoh_overwrite_runtime")
    public static void o65FavoritePersistsAndBulkForgetSkipsIt(GameTestHelper helper) {
        var player = new TwohMockPlayer(helper);
        give(player);
        var a = helper.spawn(EntityType.COW, new BlockPos(2, 1, 2));
        var b = helper.spawn(EntityType.COW, new BlockPos(3, 1, 2));
        OverwriteMarks.contact(player, a);
        OverwriteMarks.contact(player, b);
        var runtime = new TwohOverwriteRuntime();
        var data = TwohOverwriteRuntime.state(player);
        runtime.openPage(player);
        var page = data.session.open(player, data);
        var rows = page.marks().stream().map(MarkRow::row).toList();
        TwohOverwriteRuntime.favorite(player, new OverwriteClientPayloads.Favorite(page.nonce(), rows.getFirst(), true));
        TwohOverwriteRuntime.forget(player, new OverwriteClientPayloads.MarkForget(page.nonce(), rows));
        helper.assertTrue(OverwriteMarks.hasMark(player, b) && !OverwriteMarks.hasMark(player, a),
                "Bulk forget deleted a favorite or left an ordinary mark");
        TwohOverwriteRuntime.forget(player, new OverwriteClientPayloads.MarkForget(page.nonce(),
                java.util.List.of(rows.getFirst())));
        helper.assertTrue(!OverwriteMarks.hasMark(player, b), "Single favorite could not be forgotten");
        OverwriteMarks.contact(player, b);
        helper.assertTrue(data.session.open(player, data).marks().getFirst().favorite(),
                "Favorite was lost when a mark ended and returned");
        var favorites = new java.util.HashSet<UUID>();
        favorites.add(b.getUUID());
        for (int i = 0; i < 999; i++) {
            var id = UUID.randomUUID();
            favorites.add(id);
            helper.assertTrue(TwohOvertimePreferences.setFavorite(player, id, true),
                    "Favorite was refused at " + favorites.size());
        }
        var saved = player.saveWithoutId(new net.minecraft.nbt.CompoundTag());
        var reloaded = new TwohMockPlayer(helper);
        reloaded.load(saved);
        helper.assertValueEqual(TwohOvertimePreferences.get(reloaded).favorites(), favorites,
                "The player save did not restore all 1,000 favorites");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_overwrite_runtime")
    public static void b44InfuseRequiresAMarkedTargetAndQuotesHalfErase(GameTestHelper helper) {
        var player = new TwohMockPlayer(helper);
        give(player);
        var target = helper.spawn(EntityType.COW, new BlockPos(2, 1, 2));
        target.getAttribute(Attributes.MAX_HEALTH).setBaseValue(20);
        target.setHealth(20);
        var stand = PowerClass.STAND.attachGet(player).getSummonedStandEntity();
        stand.moveTo(target.position().add(-0.5, 0, 0));
        var infuse = new TwohOverwriteOrder(TheWorldOverHeavenAddon.id("infuse"), TargetMode.CROSSHAIR,
                0, "", "", false, null);
        var erase = new TwohOverwriteOrder(TheWorldOverHeavenAddon.id("erase"), TargetMode.CROSSHAIR,
                0, "", "", false, null);
        var contact = new TwohOverwriteRuntime.Bound(TargetKind.CROSSHAIR, target.getUUID(), true);
        var mark = new TwohOverwriteRuntime.Bound(TargetKind.MARK, target.getUUID(), false);
        helper.assertTrue(TwohOverwriteRuntime.check(player, contact, infuse).code() == Code.WRONG_TARGET
                        && TwohOverwriteRuntime.check(player, mark, infuse).code() == Code.TARGET_LOST,
                "B44_RUNTIME_MARK: contact and an unmarked row both refuse infuse");
        helper.assertTrue(OverwriteMarks.contact(player, target), "B44 fixture mark failed");
        var quote = TwohOverwriteRuntime.check(player, mark, infuse);
        var eraseQuote = TwohOverwriteRuntime.check(player, mark, erase);
        helper.assertTrue(quote.code() == Code.OK && eraseQuote.code() == Code.OK && quote.cost() > 0
                        && Math.abs(quote.cost() * 2 - eraseQuote.cost()) <= 1,
                "B44_RUNTIME_QUOTE: the normal mark path quotes half the erase price");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_overwrite_runtime", timeoutTicks = OverwriteTraceGameTests.SOURCE_TIMEOUT_TICKS)
    public static void b42TracePageKeepsIdentityAndOnlyQuotesPull(GameTestHelper helper) {
        OverwriteTraceGameTests.withReadyNether(helper,
                (nether, source) -> checkTracePage(helper, nether, source));
    }

    private static void checkTracePage(GameTestHelper helper, net.minecraft.server.level.ServerLevel nether,
                                       net.minecraft.world.phys.Vec3 source) {
        var player = new TwohMockPlayer(helper);
        var level = helper.getLevel();
        level.addNewPlayer(player);
        give(player);
        if (rotp.addons.twoh.overwrite.limits.TwohCorpseLimits.restrictionsEnabled()) {
            OverwriteTraceGameTests.giveLegs(player);
        }
        int traceSeconds = Math.ceilDiv(TwohCorpsePower.of(player).traceTicks(), 20);
        for (int x = -3; x <= 3; x++) {
            for (int z = -3; z <= 3; z++) {
                level.setBlockAndUpdate(player.blockPosition().offset(x, -1, z),
                        net.minecraft.world.level.block.Blocks.STONE.defaultBlockState());
            }
        }
        var runtime = new TwohOverwriteRuntime();
        var data = TwohOverwriteRuntime.state(player);
        var target = helper.spawn(EntityType.COW, new BlockPos(2, 1, 2));
        target.getAttribute(Attributes.MAX_HEALTH).setBaseValue(20);
        target.setHealth(20);
        UUID identity = target.getUUID();
        helper.assertTrue(OverwriteMarks.contact(player, target) && runtime.openPage(player), "B42 runtime fixture setup");
        int row = data.session.open(player, data).marks().getFirst().row();
        var pulled = new TwohOverwriteOrder(TheWorldOverHeavenAddon.id("pos_pull"), TargetMode.CROSSHAIR,
                0, "", "", false, null);
        var binding = new TwohOverwriteRuntime.Bound(TargetKind.MARK, identity, false);
        var before = TwohOverwriteRuntime.check(player, binding, pulled);
        target.setNoGravity(true);
        var remote = target.changeDimension(new net.minecraft.world.level.portal.DimensionTransition(nether,
                source, net.minecraft.world.phys.Vec3.ZERO, 0, 0,
                net.minecraft.world.level.portal.DimensionTransition.PLACE_PORTAL_TICKET));
        helper.assertTrue(remote != null, "B42 test dimension transfer failed");
        try {
            var traces = data.session.open(player, data).marks();
            helper.assertTrue(traces.size() == 1, "B42_RUNTIME_ROW: expected one registered trace row");
            var trace = traces.getFirst();
            var quote = TwohOverwriteRuntime.check(player, binding, pulled);
            var swap = new TwohOverwriteOrder(TheWorldOverHeavenAddon.id("pos_swap"), TargetMode.CROSSHAIR,
                    0, "", "", false, null);
            helper.assertTrue(trace.row() == row && trace.kind().equals("TRACE") && trace.entityId() < 0
                            && trace.traceDimension().orElseThrow().equals(nether.dimension().location())
                            && trace.traceSeconds() == traceSeconds,
                    "B42_RUNTIME_ROW: an actual transfer replaces the local mark with a stable trace row for the applicable duration");
            helper.assertTrue(TwohOverwriteRuntime.check(player, binding, swap).code() == Code.WRONG_TARGET,
                    "B42_RUNTIME_ONLY_PULL: a trace row cannot swap");
            helper.assertTrue(before.code() == Code.OK && quote.code() == Code.OK
                            && quote.cost() == before.cost() * 2 && trace.summonPrice() == quote.cost(),
                    "B42_RUNTIME_PRICE: compare local " + before + " with trace " + quote);
        } finally {
            remote.discard();
            TwohOverwriteRuntime.clear(player);
        }
    }
    @GameTest(template = "empty", batch = "twoh_time_flow_ingress", timeoutTicks = 430)
    public static void timeFlowPreviewArmAndReleaseRevalidateAfterPreEvent(GameTestHelper helper) {
        List<TimeFlowPayloads.State> states = new ArrayList<>();
        var receiver = new TimeFlowPayloads.StateReceiver();
        var player = new TwohMockPlayer(helper, packet -> {
            if (packet instanceof ClientboundCustomPayloadPacket custom
                    && custom.payload() instanceof TimeFlowPayloads.StatePart part) {
                var state = receiver.accept(part);
                if (state != null) states.add(state);
            }
        });
        NetworkRegistry.configureMockConnection(player.connection.getConnection());
        give(player);
        TwohSoulEnergy.set(player, 100_000);
        var runtime = new TwohOverwriteRuntime();
        helper.assertTrue(runtime.openPage(player), "Could not open the production Truth Page");
        var data = TwohOverwriteRuntime.state(player);
        var nonce = data.session.nonce();
        var spec = new TimeFlowSpec(Scope.AREA, 1, 2.5F, Thought.DISABLED, Map.of(), Map.of());
        dispatch(player, new TimeFlowPayloads.Edit(SessionNonce.from(UUID.randomUUID()), 0, true, spec));
        helper.assertTrue(data.assignments.isEmpty() && TwohTimeFlow.rows(player).isEmpty(), "A62_WIRE_PAGE_NONCE");
        dispatch(player, new TimeFlowPayloads.Edit(nonce, 1, false, spec));
        helper.assertTrue(data.assignments.isEmpty() && TwohTimeFlow.rows(player).isEmpty()
                        && TwohSoulEnergy.get(player) == 100_000,
                "A62_PREVIEW_DOES_NOT_ARM_OR_WRITE");
        var quote = TwohTimeFlow.quote(player, TwohTimeFlow.select(player, spec));
        helper.assertTrue(states.stream().anyMatch(state -> state.reply() != null && state.reply().revision() == 1
                        && state.reply().request().equals(spec) && state.reply().souls() == quote.souls()
                        && state.reply().code() == Code.OK && !state.reply().armed()),
                "A62_WIRE_PREVIEW_FROM_PRODUCTION_INGRESS");
        dispatch(player, new TimeFlowPayloads.Edit(nonce, 2, true, spec));
        helper.assertTrue(data.acceptedRequests.size() == 3 && data.assignments.size() == 1
                        && TwohTimeFlow.rows(player).isEmpty() && runtime.startCharge(player),
                "A62_ARM_ACCEPTS_EXACT_EDIT_WITHOUT_INSTALLING");
        runtime.releaseCharge(player, true);
        helper.assertTrue(TwohTimeFlow.rows(player).isEmpty() && TwohSoulEnergy.get(player) == 100_000
                        && data.assignments.size() == 1 && runtime.startCharge(player),
                "A62_EARLY_RELEASE_NO_FIELD_OR_DEBIT");
        helper.runAfterDelay(TwohOverwriteRuntime.scaledChargeTicks(player, quote.ritualTicks()) + 1, () -> {
            var settings = TwohWorldRules.settings();
            var previous = TwohWorldRules.configureSettings(() -> settings);
            var calls = new AtomicInteger();
            Consumer<RealityOverwriteEvent.Pre> changeQuote = event -> {
                if (event.user() == player && event.operation().equals(TwohTimeFlow.ID)) {
                    calls.incrementAndGet();
                    TwohWorldRules.configureSettings(() -> priceSettings(settings, settings.realmCostFactor(), 2));
                }
            };
            NeoForge.EVENT_BUS.addListener(RealityOverwriteEvent.Pre.class, changeQuote);
            try {
                runtime.releaseCharge(player, true);
                helper.assertTrue(calls.get() == 1 && TwohTimeFlow.rows(player).isEmpty()
                                && TwohSoulEnergy.get(player) == 100_000 && data.assignments.size() == 1,
                        "A62_RELEASE_REQUOTES_AFTER_PRE_EVENT_AND_REFUNDS");
            } finally {
                TwohWorldRules.configureSettings(previous);
                NeoForge.EVENT_BUS.unregister(changeQuote);
                TwohTimeFlow.rows(player).forEach(row -> TwohTimeFlow.stop(player, row.id()));
            }
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "twoh_time_flow_charge_clock", timeoutTicks = 300)
    public static void timeFlowChargeReportsReadyOnTheQuotedWorldTick(GameTestHelper helper) {
        List<OverwriteChargeV2Payload> charges = new ArrayList<>();
        List<TimeFlowPayloads.Reply> replies = new ArrayList<>();
        var receiver = new TimeFlowPayloads.StateReceiver();
        var player = new TwohMockPlayer(helper, packet -> {
            if (packet instanceof ClientboundCustomPayloadPacket custom) {
                if (custom.payload() instanceof OverwriteChargeV2Payload charge) {
                    charges.add(charge);
                } else if (custom.payload() instanceof TimeFlowPayloads.StatePart part) {
                    var state = receiver.accept(part);
                    if (state != null && state.reply() != null) {
                        replies.add(state.reply());
                    }
                }
            }
        });
        NetworkRegistry.configureMockConnection(player.connection.getConnection());
        give(player);
        long souls = 100_000;
        TwohSoulEnergy.set(player, souls);
        var runtime = new TwohOverwriteRuntime();
        helper.assertTrue(runtime.openPage(player), "Could not open the Truth Page");
        var nonce = TwohOverwriteRuntime.state(player).session.nonce();
        var spec = new TimeFlowSpec(Scope.AREA, 1, 4F, Thought.DISABLED, Map.of(), Map.of());
        dispatch(player, new TimeFlowPayloads.Edit(nonce, 1, true, spec));
        var quote = replies.getLast();
        helper.assertTrue(quote.armed() && quote.code() == Code.OK, "Could not inscribe the time-flow area");
        player.setXRot(-90F);
        helper.assertTrue(runtime.startCharge(player), "The area charge should start while looking at the sky");
        var start = charges.getLast();
        helper.assertTrue(start.phase() == ChargePhase.START && start.requiredTicks() == quote.ritualTicks(),
                "The area charge must use the page's quoted ticks");
        long startedAt = player.level().getGameTime();
        helper.onEachTick(() -> {
            long now = player.level().getGameTime();
            long elapsed = now - startedAt;
            // At quarter speed, the Stand's action callback can miss every ten-tick boundary.
            if (elapsed % 4 == 1) {
                helper.assertTrue(runtime.tickCharge(player), "The area charge should stay active");
            }
            NeoForge.EVENT_BUS.post(new PlayerTickEvent.Post(player));
            if (elapsed == start.requiredTicks()) {
                var ready = charges.getLast();
                helper.assertTrue(ready.phase() == ChargePhase.UPDATE && ready.heldTicks() == elapsed,
                        "At the quoted world tick " + elapsed + ", expected confirmed readiness, got "
                                + ready.phase() + " at " + ready.heldTicks());
                helper.assertTrue(TwohSoulEnergy.get(player) == souls && runtime.releaseCharge(player, true)
                                && TwohSoulEnergy.get(player) == souls - start.cost(),
                        "The sky-facing area must write and spend souls on release");
                TwohTimeFlow.rows(player).forEach(row -> TwohTimeFlow.stop(player, row.id()));
                helper.succeed();
            }
        });
    }

    @GameTest(template = "empty", batch = "twoh_time_flow_realm", timeoutTicks = 120)
    public static void timeFlowRealmChargesOnceCoversOwnGeometryAndEndsWithSession(GameTestHelper helper) throws IOException {
        var source = helper.getLevel();
        TwohRealmGameTests.heavenLevel(source);
        var player = new TwohMockPlayer(helper);
        var neighbor = new TwohMockPlayer(helper);
        player.setPos(helper.absoluteVec(new Vec3(0.5, 6, 0.5)));
        neighbor.setPos(player.position().add(3, 0, 0));
        NetworkRegistry.configureMockConnection(player.connection.getConnection());
        NetworkRegistry.configureMockConnection(neighbor.connection.getConnection());
        player.setNoGravity(true);
        neighbor.setNoGravity(true);
        source.addNewPlayer(player);
        source.addNewPlayer(neighbor);
        helper.testInfo.addListener(new GameTestListener() {
            void close() {
                if (player.serverLevel() != source) RealmService.back(player);
                if (neighbor.serverLevel() != source) RealmService.back(neighbor);
                TwohTimeFlow.rows(player).forEach(row -> TwohTimeFlow.stop(player, row.id()));
            }

            @Override public void testStructureLoaded(GameTestInfo test) {}
            @Override public void testPassed(GameTestInfo test, GameTestRunner runner) { close(); }
            @Override public void testFailed(GameTestInfo test, GameTestRunner runner) { close(); }
            @Override public void testAddedForRerun(GameTestInfo old, GameTestInfo next, GameTestRunner runner) { close(); }
        });
        helper.assertTrue(RealmArrivalFixtures.sendPrepared(List.of(player), 45), "Could not open the owner's genuine realm session");
        helper.assertTrue(RealmArrivalFixtures.sendPrepared(List.of(neighbor), 45), "Could not open the neighboring realm session");
        give(player);
        give(neighbor);
        TwohSoulEnergy.set(player, 1000);

        var runtime = new TwohOverwriteRuntime();
        helper.assertTrue(runtime.openPage(player) && runtime.openPage(neighbor), "Could not open both realm pages");
        var nonce = TwohOverwriteRuntime.state(player).session.nonce();
        var otherNonce = TwohOverwriteRuntime.state(neighbor).session.nonce();
        var session = TwohRealm.ownSessionId(player).orElseThrow();
        var level = player.serverLevel();
        var geometry = TwohRealm.ruleGeometry(level, session).orElseThrow();
        var inner = EntityType.COW.create(level);
        var outer = EntityType.COW.create(level);
        var anotherRealm = EntityType.COW.create(level);
        inner.setPos(geometry.centre().x + geometry.radius() - 0.125, player.getY(), geometry.centre().z);
        outer.setPos(geometry.centre().x + geometry.radius() + 0.125, player.getY(), geometry.centre().z);
        anotherRealm.setPos(neighbor.position());
        helper.assertTrue(inner.chunkPosition().equals(outer.chunkPosition()) && TwohRealm.isInSession(inner, session)
                        && !TwohRealm.isInSession(outer, session),
                "The realm boundary fixture needs two entities on opposite sides of the same chunk");

        var spec = new TimeFlowSpec(Scope.REALM, 0, 3, Thought.DISABLED, Map.of(), Map.of());
        var selected = TwohTimeFlow.select(player, spec);
        var settings = TwohWorldRules.settings();
        var prior = TwohWorldRules.configureSettings(() -> priceSettings(settings, 0.105, 1));
        try {
            helper.assertTrue(TwohTimeFlow.quote(player, selected).souls() == 16, "A62_REALM_RATE_ROUNDS_UP_ONCE");
        } finally {
            TwohWorldRules.configureSettings(prior);
        }
        var quote = TwohTimeFlow.quote(player, selected);
        helper.assertTrue(quote.code() == Code.OK && quote.souls() == 15 && TwohTimeFlow.limits(player).realm(),
                "A62_REALM_INDEPENDENT_SCOPE_DEFAULT_PRICE");
        dispatch(player, new TimeFlowPayloads.Edit(nonce, 0, true, spec));
        helper.assertTrue(runtime.startCharge(player), "The realm edit could not begin its actual overwrite charge");
        helper.runAfterDelay(TwohOverwriteRuntime.scaledChargeTicks(player, quote.ritualTicks()) + 1, () -> {
            var matches = new AtomicInteger();
            Consumer<RealityOverwriteEvent.Post> monitor = event -> {
                if (event.user() == player && event.operation().equals(TwohTimeFlow.ID)) matches.incrementAndGet();
            };
            NeoForge.EVENT_BUS.addListener(RealityOverwriteEvent.Post.class, monitor);
            try {
                runtime.releaseCharge(player, true);
                runtime.releaseCharge(player, true);
            } finally {
                NeoForge.EVENT_BUS.unregister(monitor);
            }
            var active = TwohTimeFlow.rows(player);
            helper.assertTrue(active.size() == 1 && active.getFirst().realm().equals(session)
                            && TwohSoulEnergy.get(player) == 985 && matches.get() == 1,
                    "A62_REALM_RELEASE_DEBITS_EXACTLY_ONCE");
            helper.assertTrue(TimeFlowFields.entityRate(inner) == 3
                            && Float.isNaN(TimeFlowFields.entityRate(outer))
                            && Float.isNaN(TimeFlowFields.entityRate(anotherRealm)),
                    "A62_REALM_EXACT_ENTITY_GEOMETRY_AND_NO_NEIGHBOR_LEAK");
            var covered = inner.chunkPosition();
            var neighborChunk = anotherRealm.chunkPosition();
            helper.assertTrue(LevelTimeRates.rateAt(Channel.BLOCK_ENTITIES, level, covered.x, covered.z) == 3
                            && LevelTimeRates.rateAt(Channel.BLOCK_ENTITIES, level, neighborChunk.x, neighborChunk.z) == 1,
                    "A62_REALM_CHUNK_FOOTPRINT_STAYS_IN_SESSION");
            dispatch(neighbor, new TimeFlowPayloads.Stop(otherNonce, active.getFirst().id()));
            helper.assertTrue(TwohTimeFlow.rows(player).size() == 1, "A62_ACTIVE_STOP_CHECKS_OWNER");
            helper.assertTrue(RealmService.back(player) && player.serverLevel() == source
                            && TwohTimeFlow.rows(player).isEmpty() && Float.isNaN(TimeFlowFields.entityRate(inner))
                            && TwohSoulEnergy.get(player) == 985,
                    "A62_REALM_SESSION_CLOSE_REMOVES_THE_FIELD_WITHOUT_ANOTHER_PAYMENT");
            helper.succeed();
        });
    }

    private static void dispatch(net.minecraft.server.level.ServerPlayer player,
            net.minecraft.network.protocol.common.custom.CustomPacketPayload payload) {
        NetworkRegistry.handleModdedPayload(player.connection, new ServerboundCustomPayloadPacket(payload));
    }

    private static TwohWorldRules.Settings priceSettings(TwohWorldRules.Settings previous, double realmFactor,
            double multiplier) {
        return new TwohWorldRules.Settings(previous.masterEnabled(), previous.enabled(), previous.disabledKeepsEnforcing(),
                previous.dimensionRules(), previous.universeRules(), previous.inscribedRules(), previous.maxRadius(),
                previous.maxPerUser(), previous.maxPerDimension(), previous.maxUniverse(), previous.blockedDimensions(),
                previous.allowGamerules(), realmFactor, multiplier);
    }

    private static Operation op(String id, TargetMode mode, double amount) {
        return new Operation(OverwriteDefinitions.current().indexOf(TheWorldOverHeavenAddon.id(id)), mode,
                amount, -1, -1, false, null, -1);
    }

    private static void give(net.minecraft.server.level.ServerPlayer player) {
        var stand = TheWorldOverHeavenAddon.TWOH.get();
        var power = PowerClass.STAND.attachGet(player);
        if (!StandPowerTransitions.insert(power, new StandInstance(stand)).applied() || !stand.summon(player, power)) {
            throw new AssertionError("TWOH fixture failed");
        }
    }
}
