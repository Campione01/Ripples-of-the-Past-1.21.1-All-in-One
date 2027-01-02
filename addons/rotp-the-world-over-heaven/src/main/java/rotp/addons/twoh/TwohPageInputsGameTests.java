package rotp.addons.twoh;

import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Consumer;

import javax.annotation.Nullable;

import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestInfo;
import net.minecraft.gametest.framework.GameTestListener;
import net.minecraft.gametest.framework.GameTestRunner;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.ServerboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.attachment.AttachmentHolder;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import net.neoforged.neoforge.registries.NeoForgeRegistries;
import rotp.addons.twoh.net.OverwriteArmedPayload;
import rotp.addons.twoh.net.OverwriteChargeV2Payload;
import rotp.addons.twoh.net.OverwriteClientPayloads.Arm;
import rotp.addons.twoh.net.OverwriteClientPayloads.Prefs;
import rotp.addons.twoh.net.OverwriteClientPayloads.PresetPick;
import rotp.addons.twoh.net.OverwriteClientPayloads.SetHold;
import rotp.addons.twoh.net.OverwritePagePayload;
import rotp.addons.twoh.net.OverwritePrefsStatePayload;
import rotp.addons.twoh.net.OverwriteQuotes;
import rotp.addons.twoh.net.OverwriteWire.*;
import rotp.addons.twoh.net.TouchPress;
import rotp.addons.twoh.overwrite.OverwriteAvailability.Code;
import rotp.addons.twoh.overwrite.OverwriteDefinitions;
import rotp.addons.twoh.overwrite.OverwriteMarks;
import rotp.addons.twoh.overwrite.OverwritePosition;
import rotp.addons.twoh.overwrite.OverwritePosition.SavedPoint;
import rotp.addons.twoh.overwrite.limits.CorpseLimitsPayload;
import rotp.addons.twoh.overwrite.limits.TwohCorpseLimits;
import rotp.addons.twoh.overwrite.position.PositionInput;
import rotp.addons.twoh.realm.RealmArrivalFixtures;
import rotp.addons.twoh.realm.RealmService;
import rotp.addons.twoh.selfoverwrite.SelfOverwriteAct;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.event.ModEventHooks;
import rotp.core.impl.stands.theworld.TimeStopAbility;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.subsystems.timestop.TimeStopLearning;
import rotp.core.subsystems.timestop.TimeStopState;

/**
 * What the Truth Page now sends reaches the server and takes effect (audit C9 and C8). C9: a position operation's
 * destination (typed coordinates, a return slot saved or used, a throw along a direction, a swap with a second marked
 * target) goes through the real Arm and quote handlers, is priced as sent, survives the wire codec, and moves the target
 * where it says as soon as the write is sent, or himself as he has spoken. C8: overwrite_prefs from the page reaches the
 * server's own store, and the time stop and Heaven buy (or do not buy) their overtime as the page said.
 */
@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TwohPageInputsGameTests {
    private static final long SOULS = 5_000;
    private static final ResourceLocation PREFS_STATE = TheWorldOverHeavenAddon.id("overwrite_prefs_state");
    /** TwohRealmGameTests.END_TICKS: a realm returns its caster this long after its close cue. */
    private static final int REALM_END_TICKS = 42;
    private static final Set<ResourceLocation> ALL_PARTS = TwohCorpsePartIdsGameTests.FULL_CORPSE;

    private TwohPageInputsGameTests() {}

    @GameTest(template = "empty", batch = "twoh_hold_loadout")
    public static void holdLoadoutRoundTrip(GameTestHelper helper) {
        var scene = new Scene(helper);
        var player = scene.player;
        var nonce = scene.open().nonce();
        var fist = scene.operation("fist_erase", TargetMode.SELF, null, -1);
        var pin = new Arm(nonce, TargetRef.NONE, fist, 2);
        scene.dispatch(pin.withHoldSeconds(5));
        helper.assertValueEqual(TwohOvertimePreferences.get(player).loadout().getCompound("slot2").getInt("hold_seconds"),
                5, "The pinned fist lost its time");
        var key = new HoldKey(HoldDomain.OPERATION, TheWorldOverHeavenAddon.id("fist_erase"));
        var rule = new HoldKey(HoldDomain.RULE, TheWorldOverHeavenAddon.id("no_teleport"));
        scene.dispatch(new Arm(nonce, TargetRef.NONE, fist, 3).withHoldSeconds(9));
        scene.dispatch(new PresetPick(2));
        helper.assertValueEqual(scene.last(OverwriteArmedPayload.class).armedHoldSeconds(), 5, "Armed snapshot");
        scene.dispatch(new SetHold(nonce, key, 3));
        scene.dispatch(new SetHold(nonce, rule, 7));
        helper.assertValueEqual(scene.last(OverwritePrefsStatePayload.class).holds(), Map.of(key, 3, rule, 7),
                "The two preferences must be independent");
        helper.assertTrue(TwohOverwriteOrder.preset(player, 7).holdSeconds() == 3
                        && TwohOverwriteOrder.armed(player).holdSeconds() == 5
                        && TwohOverwriteOrder.preset(player, 3).holdSeconds() == 9,
                "Changing a default rewrote a saved choice");
        var reopened = scene.open();
        helper.assertTrue(reopened.armedHoldSeconds() == 5 && reopened.presets().stream()
                        .anyMatch(p -> p.slot() == 3 && p.holdSeconds() == 9), "Reopening lost the wheel timers");
        scene.dispatch(new SetHold(reopened.nonce(), key, 0));
        helper.assertTrue(scene.last(OverwritePrefsStatePayload.class).holds().equals(Map.of(rule, 7))
                        && TwohOverwriteOrder.preset(player, 7).holdSeconds() == 0,
                "Reset must remove just one default");
        var loaded = new TwohMockPlayer(helper);
        loaded.load(player.saveWithoutId(new CompoundTag()));
        var copy = new TwohMockPlayer(helper);
        copy.restoreFrom(loaded, false);
        for (var owner : List.of(loaded, copy)) {
            helper.assertTrue(TwohOvertimePreferences.get(owner).holdSeconds(rule) == 7
                            && TwohOverwriteOrder.armed(owner).holdSeconds() == 5
                            && TwohOverwriteOrder.preset(owner, 3).holdSeconds() == 9
                            && TwohFistErasure.processId(owner) == -1, "Reload or death lost the preset or restarted a cast");
        }
        scene.castWheel("The timed wheel fist", () -> {
            var process = TwohFistErasure.pageProcess(player);
            // begun at the end of the tick before
            helper.assertTrue(process != null && process.remainingTicks() == 99
                            && TwohSoulEnergy.get(player) == SOULS - 17, "Wheel ignored the selected time or prepaid upkeep");
            TwohFistErasure.end(player, process.id());
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "twoh_hold_invalid")
    public static void rejectInvalidHold(GameTestHelper helper) {
        var scene = new Scene(helper);
        var player = scene.player;
        var nonce = scene.open().nonce();
        var fist = scene.operation("fist_erase", TargetMode.SELF, null, -1);
        var before = TwohOvertimePreferences.get(player);
        scene.dispatch(new Arm(nonce, TargetRef.NONE, fist, 3).withHoldSeconds(-1));
        helper.assertValueEqual(TwohOvertimePreferences.get(player), before, "Negative duration overwrote a slot");
        var key = new HoldKey(HoldDomain.OPERATION, TheWorldOverHeavenAddon.id("fist_erase"));
        scene.dispatch(new SetHold(nonce, key, -1));
        scene.dispatch(new SetHold(nonce, new HoldKey(HoldDomain.OPERATION, TheWorldOverHeavenAddon.id("heal")), 5));
        scene.dispatch(new SetHold(nonce, new HoldKey(HoldDomain.RULE, key.id()), 5));
        scene.dispatch(new SetHold(new SessionNonce(0, 1), key, 5));
        helper.assertValueEqual(TwohOvertimePreferences.get(player), before, "Invalid duration, key or page saved a preference");
        scene.dispatch(new Arm(nonce, TargetRef.NONE, fist, 3));
        helper.assertValueEqual(TwohOverwriteOrder.preset(player, 3).holdSeconds(), 0, "Untimed legacy preset");
        var edit = TwohOvertimePreferences.get(player).loadout();
        edit.getCompound("slot3").putInt("hold_seconds", -1);
        TwohOvertimePreferences.setLoadout(player, edit);
        helper.assertTrue(TwohOverwriteOrder.preset(player, 3) == null, "Negative saved duration accepted");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_hold_instant")
    public static void rejectTimedInstant(GameTestHelper helper) {
        var scene = new Scene(helper);
        var page = scene.open();
        var before = TwohOvertimePreferences.get(scene.player);
        var heal = scene.operation("heal", TargetMode.SELF, null, -1);
        scene.dispatch(new Arm(page.nonce(), TargetRef.NONE, heal, 4).withHoldSeconds(5));
        helper.assertValueEqual(TwohOvertimePreferences.get(scene.player), before, "An instant overwrite accepted a timer");
        var clear = new Operation(-1, TargetMode.SELF, 0, -1, -1, false, null, -1);
        scene.dispatch(new Arm(page.nonce(), TargetRef.NONE, clear, 3).withHoldSeconds(1));
        helper.assertTrue(TwohOvertimePreferences.get(scene.player).equals(before)
                        && TwohSoulEnergy.get(scene.player) == SOULS, "A timed clear changed the wheel or spent souls");
        helper.succeed();
    }

    // ------------------------------------------------------------------------------------------------- C9
    @GameTest(template = "empty", batch = "twoh_page_inputs_banish", timeoutTicks = 400)
    public static void c9BanishGoesToTheTypedCoordinates(GameTestHelper helper) {
        var scene = new Scene(helper);
        Cow cow = scene.markedCow(3);
        // "20 8 0" typed on the page: a whole x or z stands for its block's centre
        Vec3 far = scene.point(20.5, 8, 0.5);
        Vec3 lava = scene.point(9.5, 8, 0.5);
        scene.set(BlockPos.containing(lava), Blocks.LAVA.defaultBlockState());
        var page = scene.open();
        var row = scene.row(page, cow);
        var dimension = scene.level.dimension().location();
        var there = scene.operation("pos_banish", TargetMode.CROSSHAIR, new PositionInput.Coordinates(dimension, far), -1);
        var arm = new Arm(page.nonce(), row, there, -1);
        helper.assertValueEqual(roundTrip(Arm.STREAM_CODEC, arm), arm, "C9 typed coordinates must survive the wire");

        var priced = scene.quote(page, row, there, 1);
        helper.assertTrue(priced.status() == Code.OK && priced.souls() > 0,
                "C9 the page's coordinates must be priced: " + priced);
        var unsafe = scene.quote(page, row, scene.operation("pos_banish", TargetMode.CROSSHAIR,
                new PositionInput.Coordinates(dimension, lava), -1), 2);
        helper.assertValueEqual(unsafe.status(), Code.POSITION_UNSAFE,
                "C9 the quote must judge the coordinates sent, not the crosshair");

        scene.write(arm, priced.souls());
        helper.assertTrue(cow.position().distanceToSqr(far) < 1.0E-8,
                "C9 the cow must land on the typed coordinates: " + cow.position());
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_page_inputs_recall", timeoutTicks = 400)
    public static void c9RecallSavesAndGoesBackToTheChosenSlot(GameTestHelper helper) {
        var scene = new Scene(helper);
        var player = scene.player;
        Vec3 saved = player.position();
        var self = new TargetRef(TargetKind.SELF, -1);
        var page = scene.open();
        var save = scene.operation("pos_recall", TargetMode.SELF, new PositionInput.ReturnPoint(2, true), -1);
        var arm = new Arm(page.nonce(), self, save, -1);
        helper.assertValueEqual(roundTrip(Arm.STREAM_CODEC, arm), arm, "C9 a return slot must survive the wire");
        helper.runAfterDelay(SelfOverwriteAct.LONG.chargeTicks(), () -> helper.assertTrue(
                OverwritePosition.returnPoints(player).isEmpty(), "C9 the point must not be saved before he has spoken"));
        scene.saves(arm, () -> {
            // The page keeps receiving his points while open. Reopening shows the third slot filled here.
            var reopened = scene.open();
            var limits = scene.last(CorpseLimitsPayload.class);
            helper.assertTrue(limits != null && limits.returnPoints().contains(
                            new SavedPoint(2, scene.level.dimension().location(), saved)),
                    "C9 the client must be told what slot 3 now holds: " + (limits == null ? null : limits.returnPoints()));

            Vec3 away = scene.point(12.5, 8, 0.5);
            player.teleportTo(away.x, away.y, away.z);
            var empty = scene.quote(reopened, self, scene.operation("pos_recall", TargetMode.SELF,
                    new PositionInput.ReturnPoint(1, false), -1), 3);
            helper.assertValueEqual(empty.status(), Code.POSITION_RETURN_POINT_UNAVAILABLE,
                    "C9 going back to an empty slot must be refused by its slot number");
            var back = new Arm(reopened.nonce(), self, scene.operation("pos_recall", TargetMode.SELF,
                    new PositionInput.ReturnPoint(2, false), -1), -1);
            int sent = scene.payloads.size();
            scene.dispatch(back);
            scene.afterHeSpoke(SelfOverwriteAct.LONG, () -> {
                scene.assertWritten(sent, SelfOverwriteAct.LONG.chargeTicks(), "C9 going back");
                helper.assertTrue(player.position().distanceToSqr(saved) < 1.0E-8,
                        "C9 going back to slot 3 must return him where he saved it: " + player.position());
                helper.succeed();
            });
        });
    }

    @GameTest(template = "empty", batch = "twoh_page_inputs_recall_unsafe", timeoutTicks = 400)
    public static void aRecallToAPointDugInMeanwhileSaysSoAndCostsNothing(GameTestHelper helper) {
        var scene = new Scene(helper);
        var player = scene.player;
        var self = new TargetRef(TargetKind.SELF, -1);
        var page = scene.open();
        scene.saves(new Arm(page.nonce(), self, scene.operation("pos_recall", TargetMode.SELF,
                new PositionInput.ReturnPoint(2, true), -1), -1), () -> {
            // Inside the ground, where no chunk is loaded: only the arrival can see it.
            Vec3 buried = java.util.stream.Stream.of(new Vec3(0, 0, -240), new Vec3(-240, 0, 0), new Vec3(0, 0, 240), new Vec3(240, 0, 0))
                    .map(way -> new Vec3(player.getX() + way.x, scene.level.getMinBuildHeight() + 1, player.getZ() + way.z))
                    .filter(point -> !scene.level.hasChunkAt(BlockPos.containing(point))).findFirst().orElseThrow();
            scene.moveSavedPoint(2, buried);
            Vec3 at = player.position();
            var reopened = scene.open();
            var recall = scene.operation("pos_recall", TargetMode.SELF, new PositionInput.ReturnPoint(2, false), -1);
            var quote = scene.quote(reopened, self, recall, 1);
            helper.assertTrue(quote.status() == Code.OK && quote.souls() > 0, "The unseen point is quoted as " + quote);
            long balance = TwohSoulEnergy.get(player);
            scene.dispatch(new Arm(reopened.nonce(), self, recall, -1));
            var pacer = new RealmArrivalFixtures.Pacer(scene.level);
            scene.afterHeSpoke(SelfOverwriteAct.LONG, () -> helper.startSequence().thenWaitUntil(() -> {
                var answer = scene.last(OverwriteChargeV2Payload.class);
                if (answer.results().isEmpty()) pacer.waitATick();
                helper.assertTrue(!answer.results().isEmpty(), "Waiting for the buried return point");
            }).thenExecute(() -> {
                helper.assertValueEqual(scene.last(OverwriteChargeV2Payload.class).results().getFirst().code(),
                        ResultCode.POSITION_UNSAFE, "The answer on arrival");
                helper.assertTrue(TwohSoulEnergy.get(player) == balance && player.position().equals(at),
                        "The refused recall cost souls or moved him: " + player.position());
            }).thenSucceed());
        });
    }

    @GameTest(template = "empty", batch = "twoh_page_inputs_momentum", timeoutTicks = 400)
    public static void c9MomentumThrowsImmediatelyAlongThePageDirection(GameTestHelper helper) {
        var scene = new Scene(helper);
        var player = scene.player;
        Cow cow = scene.markedCow(3);
        player.setYRot(0);
        player.setXRot(22);
        var page = scene.open();
        var row = scene.row(page, cow);
        Vec3 pageLook = player.getLookAngle();
        var thrown = scene.operation("pos_momentum", TargetMode.CROSSHAIR, new PositionInput.Throw(pageLook), -1);
        // The page sends a stop as no input at all: the wire reads Default back as null, and the echo must match.
        var stop = scene.operation("pos_momentum", TargetMode.CROSSHAIR, null, -1);
        var request = new OverwriteQuotes.Request(page.nonce(), 7, List.of(new OverwriteQuotes.Selection(row, thrown),
                new OverwriteQuotes.Selection(row, stop)));
        helper.assertValueEqual(roundTrip(OverwriteQuotes.Request.STREAM_CODEC, request), request,
                "C9 the throw and the stop must come back from the wire exactly as the page sent them");
        var stopQuote = scene.quote(page, row, stop, 1);
        var throwQuote = scene.quote(page, row, thrown, 2);
        helper.assertTrue(stopQuote.status() == Code.OK && throwQuote.status() == Code.OK,
                "US2-D01 both momentum actions must quote successfully: " + stopQuote + " " + throwQuote);
        helper.assertTrue(stopQuote.souls() > 0 && throwQuote.souls() > stopQuote.souls(),
                "US2-D01 throwing a cow must cost more than stopping it");
        double speed = TwohCorpseLimits.limitsFor(player, TheWorldOverHeavenAddon.id("pos_momentum"))
                .number("throw_speed", 0);
        helper.assertTrue(speed > 0, "C9 the fixture's corpse must allow a throw");

        player.setYRot(90);
        player.setXRot(-12);
        var result = scene.write(roundTrip(Arm.STREAM_CODEC, new Arm(page.nonce(), row, thrown, -1)), throwQuote.souls());
        helper.assertValueEqual(result.target().entityId(), cow.getId(), "US2-D01 the page must keep the selected cow");
        helper.assertTrue(TwohOverwriteRuntime.state(player).session.matches(player, page.nonce()),
                "US2-D01 the throw must leave the page open");
        Vec3 expected = pageLook.normalize().scale(speed);
        Vec3 actual = cow.getDeltaMovement();
        helper.assertTrue(actual.distanceToSqr(expected) < 1.0E-10,
                "US2-D01 the cow must fly along the submitted direction: expected " + expected + ", got " + actual);
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_page_inputs_swap", timeoutTicks = 400)
    public static void c9SwapWithTheSecondMarkedTarget(GameTestHelper helper) {
        var scene = new Scene(helper);
        Cow first = scene.markedCow(3);
        Cow second = scene.markedCow(6);
        Vec3 firstAt = first.position();
        Vec3 secondAt = second.position();
        Vec3 playerAt = scene.player.position();
        var page = scene.open();
        var firstRow = scene.row(page, first);
        var secondRow = scene.row(page, second);

        scene.dispatch(new Arm(page.nonce(), firstRow, scene.operation("pos_swap", TargetMode.CROSSHAIR, null, 31), -1));
        helper.assertTrue(first.position().equals(firstAt) && second.position().equals(secondAt)
                        && TwohSoulEnergy.get(scene.player) == SOULS,
                "C9 an unissued second row must leave both bodies and souls untouched");

        var pair = scene.operation("pos_swap", TargetMode.CROSSHAIR, null, secondRow.row());
        var arm = new Arm(page.nonce(), firstRow, pair, -1);
        helper.assertValueEqual(roundTrip(Arm.STREAM_CODEC, arm), arm, "C9 the second mark must survive the wire");
        var priced = scene.quote(page, firstRow, pair, 1);
        helper.assertTrue(priced.status() == Code.OK, "C9 a marked pair must be priced: " + priced);
        scene.write(arm, priced.souls());
        helper.assertTrue(first.position().distanceToSqr(secondAt) < 1.0E-8
                        && second.position().distanceToSqr(firstAt) < 1.0E-8
                        && scene.player.position().distanceToSqr(playerAt) < 1.0E-8,
                "C9 the two marks must trade places while he stays: " + first.position() + " "
                        + second.position() + " " + scene.player.position());
        helper.succeed();
    }

    // ------------------------------------------------------------------------------------------------- C8
    @GameTest(template = "empty", batch = "twoh_page_inputs_prefs")
    public static void c8PrefsFromThePageReachTheServer(GameTestHelper helper) {
        var scene = new Scene(helper);
        var player = scene.player;
        helper.assertValueEqual(TwohOvertimePreferences.get(player), new TwohOvertimePreferences(true, true),
                "C8 the server's defaults before the page says anything");
        scene.dispatch(new Prefs(false, false, true));
        var off = TwohOvertimePreferences.get(player);
        helper.assertTrue(!off.autoOvertime() && !off.autoRealmOvertime() && off.marksEnabled(),
                "C8 the page's choices must all be kept by the server: " + off);
        scene.dispatch(new Prefs(true, false, true));
        var mixed = TwohOvertimePreferences.get(player);
        helper.assertTrue(mixed.autoOvertime() && !mixed.autoRealmOvertime(),
                "C8 a later toggle must replace all as sent: " + mixed);
        helper.succeed();
    }

    /** Player data saved while writes in his own Heaven still had a setting of their own. */
    @GameTest(template = "empty", batch = "twoh_page_inputs_prefs")
    public static void olderPreferencesWithAFurtherValueStillLoad(GameTestHelper helper) {
        var scene = new Scene(helper);
        scene.dispatch(new Prefs(false, false, true));
        var saved = scene.player.saveWithoutId(new CompoundTag());
        saved.getCompound(AttachmentHolder.ATTACHMENTS_NBT_KEY).getCompound("rotp_twoh:overwrite_prefs")
                .putBoolean("realmPermanent", true);
        var loaded = new TwohMockPlayer(helper, packet -> {});
        loaded.load(saved);
        helper.assertValueEqual(TwohOvertimePreferences.get(loaded), new TwohOvertimePreferences(false, false),
                "What he had chosen before");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_page_prefs_overtime", timeoutTicks = 100)
    public static void c8AutoOvertimeFromThePageDecidesTheBuy(GameTestHelper helper) {
        var level = helper.getLevel();
        var state = level.getData(ModDataAttachmentTypes.TIME_STOP.get());
        var holder = new TwohMockPlayer[1];
        helper.testInfo.addListener(listener(() -> {
            if (holder[0] != null) {
                state.endSuspension(holder[0]);
                state.removeInstance(holder[0].getId());
            }
        }));
        var player = new TwohMockPlayer(helper, packet -> {});
        holder[0] = player;
        channels(player);
        player.setPos(helper.absolutePos(new BlockPos(2, 3, 2)).getCenter());
        player.setNoGravity(true);
        player.noPhysics = true;
        level.addNewPlayer(player);
        var power = PowerClass.STAND.attachGet(player);
        power.setStandInstance(Optional.of(new StandInstance(TheWorldOverHeavenAddon.TWOH.get())));
        power.setStamina(power.getMaxStamina());

        dispatch(player, new Prefs(false, true, true));
        helper.assertTrue(!TwohOvertimePreferences.get(player).autoOvertime(), "C8 the page could not turn auto overtime off");
        int duration = startTimeStop(helper, state, player);
        TwohSoulEnergy.set(player, 100);
        advance(state, duration);
        helper.assertTrue(state.getInstance(player.getId()).isEmpty() && TwohSoulEnergy.get(player) == 100,
                "C8 auto overtime turned off on the page still bought an extension");

        dispatch(player, new Prefs(true, true, true));
        duration = startTimeStop(helper, state, player);
        advance(state, duration);
        helper.assertTrue(state.getInstance(player.getId()).isPresent() && TwohSoulEnergy.get(player) < 100,
                "C8 auto overtime turned back on on the page did not buy the extension");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_page_prefs_realm", timeoutTicks = 125)
    public static void c8RealmOvertimeOffFromThePageEndsHeavenOnTime(GameTestHelper helper) throws IOException {
        var source = helper.getLevel();
        TwohRealmGameTests.heavenLevel(source);
        var holder = new TwohMockPlayer[1];
        // added before the player's own listener, so the realm is left before the player is discarded
        helper.testInfo.addListener(listener(() -> {
            if (holder[0] != null && TwohRealm.isInOwnRealm(holder[0])) {
                RealmService.back(holder[0]);
            }
        }));
        var caster = new TwohMockPlayer(helper, packet -> {});
        holder[0] = caster;
        channels(caster);
        caster.setPos(helper.absoluteVec(new Vec3(0.5, 6, 0.5)));
        caster.setNoGravity(true);
        source.addNewPlayer(caster);
        var type = TheWorldOverHeavenAddon.TWOH.get();
        var power = PowerClass.STAND.attachGet(caster);
        helper.assertTrue(StandPowerTransitions.insert(power, new StandInstance(type)).applied()
                && type.summon(caster, power), "C8 realm fixture could not summon TWOH");
        power.setStamina(power.getMaxStamina());
        TwohSoulEnergy.set(caster, 2);

        dispatch(caster, new Prefs(true, false, true));
        helper.assertTrue(!TwohOvertimePreferences.get(caster).autoRealmOvertime(),
                "C8 the page could not turn Heaven's auto overtime off");
        helper.assertTrue(RealmArrivalFixtures.sendPrepared(List.of(caster), 1), "C8 realm fixture could not open the arena");
        helper.runAfterDelay(21, () -> helper.assertValueEqual(TwohSoulEnergy.get(caster), 2L,
                "C8 Heaven bought overtime although the page turned it off"));
        // with overtime on, these two souls keep it open until tick 61 and it returns him at 61 + the close cue
        helper.runAfterDelay(21 + REALM_END_TICKS + 4, () -> {
            helper.assertTrue(caster.level() == source && !TwohRealm.isInOwnRealm(caster),
                    "C8 Heaven did not close when its free time ran out");
            helper.assertValueEqual(TwohSoulEnergy.get(caster), 2L, "C8 Heaven spent souls after the page refused");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "twoh_page_prefs_state")
    public static void c8ServerSendsCurrentPreferences(GameTestHelper helper) {
        var scene = new Scene(helper);
        scene.dispatch(new Prefs(false, false, true));
        assertPrefsState(helper, scene, false, false);
        scene.payloads.clear();
        scene.open();
        assertPrefsState(helper, scene, false, false);
        scene.payloads.clear();
        TwohOvertimePreferences.update(scene.player, true, false);
        assertPrefsState(helper, scene, true, false);
        scene.payloads.clear();
        NeoForge.EVENT_BUS.post(new PlayerEvent.PlayerLoggedInEvent(scene.player));
        assertPrefsState(helper, scene, true, false);
        scene.payloads.clear();
        NeoForge.EVENT_BUS.post(new PlayerEvent.PlayerRespawnEvent(scene.player, false));
        assertPrefsState(helper, scene, true, false);
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_quick_login")
    public static void quickWheelArrivesBeforeOpeningThePage(GameTestHelper helper) {
        var packets = new ArrayList<CustomPacketPayload>();
        var player = new TwohMockPlayer(helper, packet -> {
            if (packet instanceof ClientboundCustomPayloadPacket custom) packets.add(custom.payload());
        });
        channels(player);
        var power = PowerClass.STAND.attachGet(player);
        power.setStand(TheWorldOverHeavenAddon.TWOH.get());
        var defaults = TwohOverwriteOrder.presets(player);
        helper.assertValueEqual(defaults.size(), 8, "The default wheel is incomplete");
        packets.clear();
        NeoForge.EVENT_BUS.post(new PlayerEvent.PlayerLoggedInEvent(player));
        assertWheel(helper, packets, defaults, "login");

        var fist = TwohOverwriteOrder.preset(player, 7).withProcessSeconds(12);
        TwohOverwriteOrder.store(player, fist, 2);
        TwohOverwriteOrder.clearPreset(player, 5);
        TwohOverwriteOrder.select(player, fist, 2);
        var changed = TwohOverwriteOrder.presets(player);
        helper.assertTrue(changed.stream().noneMatch(p -> p.slot() == 5)
                        && changed.stream().anyMatch(p -> p.slot() == 2 && p.holdSeconds() == 12),
                "Missing custom or cleared wheel slot");
        packets.clear();
        NeoForge.EVENT_BUS.post(new PlayerEvent.PlayerChangedDimensionEvent(player, Level.NETHER, Level.OVERWORLD));
        assertWheel(helper, packets, changed, "dimension change");
        helper.assertTrue(TwohOverwriteRuntime.state(player).session == null, "Wheel sync created a page session");
        helper.succeed();
    }

    private static void assertWheel(GameTestHelper helper, List<CustomPacketPayload> packets,
            List<Preset> expected, String phase) {
        var updates = packets.stream().filter(OverwriteArmedPayload.class::isInstance)
                .map(OverwriteArmedPayload.class::cast).toList();
        helper.assertTrue(updates.size() == 1 && packets.stream().noneMatch(OverwritePagePayload.class::isInstance),
                "Expected only one armed update and no page at " + phase);
        var received = roundTrip(OverwriteArmedPayload.STREAM_CODEC, updates.getFirst());
        helper.assertTrue(expected.equals(received.presets()), "Missing or stale wheel presets at " + phase);
    }

    private static void assertPrefsState(GameTestHelper helper, Scene scene, boolean overtime, boolean realm) {
        var payloads = scene.payloads.stream().filter(p -> p.type().id().equals(PREFS_STATE)).toList();
        helper.assertTrue(payloads.size() == 1, "C8_PREFS_STATE: expected one authoritative reply, got " + payloads.size());
        var payload = payloads.getFirst();
        try {
            helper.assertTrue(payload.getClass().getMethod("autoOvertime").invoke(payload).equals(overtime)
                            && payload.getClass().getMethod("autoRealmOvertime").invoke(payload).equals(realm),
                    "C8_PREFS_STATE: the server sent stale preferences");
        } catch (ReflectiveOperationException invalidPacket) {
            throw new IllegalStateException("C8_PREFS_STATE: unexpected payload fields", invalidPacket);
        }
    }

    @GameTest(template = "empty", batch = "twoh_page_wheel_recall", timeoutTicks = 420)
    public static void c9WheelRecallKeepsTheSavedSlot(GameTestHelper helper) {
        var scene = new Scene(helper);
        var home = scene.player.position();
        var page = scene.open();
        var save = scene.operation("pos_recall", TargetMode.SELF, new PositionInput.ReturnPoint(2, true), -1);
        scene.saves(new Arm(page.nonce(), new TargetRef(TargetKind.SELF, -1), save, -1), () -> {
            scene.player.setPos(scene.point(8.5, 8, 0.5));
            scene.pinAndPick(scene.operation("pos_recall", TargetMode.SELF, new PositionInput.ReturnPoint(2, false), -1));
            scene.castWheel("C9_WHEEL_RECALL", () -> {
                helper.assertTrue(scene.player.position().distanceToSqr(home) < 1.0E-8,
                        "C9_WHEEL_RECALL: the saved wheel did not return to the third slot");
                helper.succeed();
            });
        });
    }

    @GameTest(template = "empty", batch = "twoh_page_wheel_throw")
    public static void c9WheelThrowUsesThePinnedDirection(GameTestHelper helper) {
        var scene = new Scene(helper);
        var pinned = scene.player.getLookAngle();
        scene.pinAndPick(scene.operation("pos_momentum", TargetMode.SELF, new PositionInput.Throw(pinned), -1));
        scene.player.setXRot(0);
        scene.player.setYRot(scene.player.getYRot() + 180);
        scene.castWheel("C9_WHEEL_THROW", () -> {
            helper.assertTrue(scene.player.getDeltaMovement().lengthSqr() > 0.1
                            && scene.player.getDeltaMovement().normalize().dot(pinned.normalize()) > 0.999,
                    "C9_WHEEL_THROW: the write must keep the pinned throw direction");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "twoh_page_wheel_realm_price")
    public static void aSlotKeepsWhetherItsWriteEndsWithHisHeaven(GameTestHelper helper) throws IOException {
        TwohRealmGameTests.heavenLevel(helper.getLevel());
        var holder = new ArrayList<TwohMockPlayer>();
        // added before the player's own listener, so the realm is left before the player is discarded
        helper.testInfo.addListener(listener(() -> holder.stream().filter(TwohRealm::isInOwnRealm).forEach(RealmService::back)));
        var scene = new Scene(helper);
        var player = scene.player;
        holder.add(player);
        rotp.addons.twoh.realm.RealmRadius.setPreference(player, TwohConfig.value(TwohConfig.REALM_RADIUS_MIN));
        scene.pinAndPick(scene.operation("effect_beneficial", TargetMode.SELF, null, -1));
        helper.assertTrue(RealmArrivalFixtures.sendPrepared(List.of(player), 45) && TwohRealm.isInOwnRealm(player),
                "C8 wheel pricing fixture could not open its Heaven");
        var binding = new TwohOverwriteRuntime.Bound(TargetKind.SELF, null, false);
        var temporary = TwohOverwriteOrder.armed(player);
        var full = new TwohOverwriteOrder(temporary.id(), temporary.mode(), temporary.magnitude(),
                temporary.shape(), temporary.option(), true, temporary.record());
        var discount = TwohOverwriteChecks.check(player, binding, temporary);
        var permanent = TwohOverwriteChecks.check(player, binding, full);
        helper.assertTrue(discount.code() == Code.OK && permanent.code() == Code.OK
                && Math.abs(discount.cost() * 10 - permanent.cost()) < 10,
                "C8 wheel pricing fixture lacks the expected rounded discount: " + discount);
        long balance = TwohSoulEnergy.get(player);
        scene.castWheel("C8_WHEEL_REALM_TEMPORARY", () -> {
            helper.assertValueEqual(TwohSoulEnergy.get(player), balance - discount.cost(),
                    "C8_WHEEL_REALM: temporary must pay one tenth");
            helper.assertValueEqual(TwohOverwriteChecks.check(player, binding, temporary).code(), Code.ALREADY_EXISTS,
                    "C8_WHEEL_REALM: the same temporary write again");
            scene.pinAndPick(lasting(scene.operation("effect_beneficial", TargetMode.SELF, null, -1)));
            scene.castWheel("C8_WHEEL_REALM_PERMANENT", () -> {
                helper.assertValueEqual(TwohSoulEnergy.get(player), balance - discount.cost() - permanent.cost(),
                        "C8_WHEEL_REALM: permanent must pay full price");
                helper.assertTrue(TwohOverwriteOrder.armed(player).permanent(), "The slot lost the answer it was stored with");
                // what the realm would end comes back as the endless one under it
                helper.assertValueEqual(TwohOverwriteChecks.check(player, binding, temporary).code(), Code.ALREADY_EXISTS,
                        "C8_WHEEL_REALM: a temporary write over the same endless one");
                helper.succeed();
            });
        });
    }

    // ------------------------------------------------------------------------------------------------- helpers
    private static Operation lasting(Operation order) {
        return new Operation(order.operationIndex(), order.targetMode(), order.magnitude(), order.shapeIndex(),
                order.optionIndex(), true, order.result(), order.recordIndex(), order.positionInput(), order.secondMarkRow());
    }

    private static int startTimeStop(GameTestHelper helper, TimeStopState state, TwohMockPlayer player) {
        var power = PowerClass.STAND.get(player);
        var ability = (TimeStopAbility) power.getAbility(TimeStopLearning.TIME_STOP);
        int duration = TimeStopLearning.getTimeStopTicks(power);
        var instance = TimeStopState.Instance.of(player.getId(), duration, duration, player.chunkPosition(), 1, player,
                "the_world_time_stop").withStaminaCostTick(0);
        helper.assertTrue(ability != null && ability.isAbilityUnlocked(power)
                && state.commitPreStart(ModEventHooks.onTimeStopPreStart(player.serverLevel(), instance),
                        power.getAbility(TimeStopLearning.TIME_STOP), 0, 0, null), "C8 the ordinary time stop was refused");
        return duration;
    }

    private static void advance(TimeStopState state, int ticks) {
        for (int i = 0; i < ticks; i++) {
            state.tickLifecycle();
        }
    }

    private static void channels(TwohMockPlayer player) {
        var connection = player.connection.getConnection();
        NetworkRegistry.configureMockConnection(connection);
        NetworkRegistry.onMinecraftRegister(connection,
                Set.of(OverwriteQuotes.Request.TYPE.id(), OverwriteQuotes.Reply.TYPE.id(), PREFS_STATE, SetHold.TYPE.id()));
    }

    private static void dispatch(TwohMockPlayer player, CustomPacketPayload payload) {
        NetworkRegistry.handleModdedPayload(player.connection, new ServerboundCustomPayloadPacket(payload));
    }

    private static <T> T roundTrip(StreamCodec<FriendlyByteBuf, T> codec, T value) {
        var buf = new FriendlyByteBuf(Unpooled.buffer());
        try {
            codec.encode(buf, value);
            return codec.decode(buf);
        } finally {
            buf.release();
        }
    }

    private static GameTestListener listener(Runnable cleanup) {
        return new GameTestListener() {
            @Override public void testStructureLoaded(GameTestInfo test) {}
            @Override public void testPassed(GameTestInfo test, GameTestRunner runner) { cleanup.run(); }
            @Override public void testFailed(GameTestInfo test, GameTestRunner runner) { cleanup.run(); }
            @Override public void testAddedForRerun(GameTestInfo test, GameTestInfo rerun, GameTestRunner runner) {}
        };
    }

    /**
     * TWOH summoned on a stone line at y 8, every corpse part where the corpse limits apply, souls to spare. A scene
     * spans 30 blocks, wider than the 6 between neighbouring tests of one batch, so each test has a batch of its own.
     */
    static final class Scene implements GameTestListener {
        final GameTestHelper helper;
        final ServerLevel level;
        final List<CustomPacketPayload> payloads = new ArrayList<>();
        final TwohMockPlayer player;
        final TwohOverwriteRuntime runtime = new TwohOverwriteRuntime();
        final List<Entity> entities = new ArrayList<>();
        final Map<BlockPos, BlockState> previous = new LinkedHashMap<>();

        Scene(GameTestHelper helper) {
            this.helper = helper;
            level = helper.getLevel();
            helper.testInfo.addListener(this);
            player = new TwohMockPlayer(helper, packet -> {
                if (packet instanceof ClientboundCustomPayloadPacket custom) {
                    payloads.add(custom.payload());
                }
            });
            channels(player);
            helper.assertTrue(player.connection.hasChannel(OverwriteQuotes.Reply.TYPE),
                    "Page inputs fixture has no quote reply channel");
            for (int x = -8; x <= 22; x++) {
                set(BlockPos.containing(point(x + 0.5, 8, 0.5)).below(), Blocks.STONE.defaultBlockState());
            }
            Vec3 at = point(-3.5, 8, 0.5);
            player.setPos(at);
            level.addNewPlayer(player);
            var stand = TheWorldOverHeavenAddon.TWOH.get();
            var power = PowerClass.STAND.attachGet(player);
            helper.assertTrue(StandPowerTransitions.insert(power, new StandInstance(stand)).applied()
                    && stand.summon(player, power), "Page inputs fixture could not summon TWOH");
            if (TwohCorpseLimits.restrictionsEnabled()) {
                publishAllParts();
            }
            TwohSoulEnergy.set(player, SOULS);
        }

        @SuppressWarnings("unchecked")
        private void publishAllParts() {
            var key = ResourceLocation.fromNamespaceAndPath("rotp_d4c", "absorbed_saint_corpse");
            var attachment = (AttachmentType<Set<ResourceLocation>>) NeoForgeRegistries.ATTACHMENT_TYPES.get(key);
            helper.assertTrue(attachment != null, "Page inputs fixture: the D4C corpse attachment is unavailable");
            player.setData(attachment, ALL_PARTS);
            player.tickCount = 20;
            NeoForge.EVENT_BUS.post(new PlayerTickEvent.Post(player));
            helper.assertValueEqual(CorpsePower.partIds(player), ALL_PARTS, "Page inputs fixture: published parts");
        }

        Vec3 point(double x, double y, double z) {
            return helper.absoluteVec(new Vec3(x, y, z));
        }

        void set(BlockPos pos, BlockState state) {
            previous.putIfAbsent(pos.immutable(), level.getBlockState(pos));
            level.setBlockAndUpdate(pos, state);
        }

        void moveSavedPoint(int slot, Vec3 feet) {
            var point = player.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG)
                    .getCompound("rotp_twoh:return_points").getCompound(Integer.toString(slot));
            point.putDouble("x", feet.x);
            point.putDouble("y", feet.y);
            point.putDouble("z", feet.z);
        }

        Cow markedCow(int x) {
            var cow = helper.spawnWithNoFreeWill(EntityType.COW, new BlockPos(x, 8, 0));
            cow.setNoGravity(true);
            entities.add(cow);
            helper.assertTrue(OverwriteMarks.contact(player, cow), "Page inputs fixture could not mark a cow");
            return cow;
        }

        OverwritePagePayload open() {
            helper.assertTrue(runtime.openPage(player), "Page inputs fixture could not open the Truth Page");
            var page = last(OverwritePagePayload.class);
            helper.assertTrue(page != null, "Page inputs fixture: no page was sent");
            return page;
        }

        TargetRef row(OverwritePagePayload page, Entity entity) {
            for (var mark : page.marks()) {
                if (mark.entityId() == entity.getId()) {
                    return new TargetRef(TargetKind.MARK, mark.row());
                }
            }
            throw new AssertionError("The page did not list the marked " + entity);
        }

        Operation operation(String id, TargetMode mode, @Nullable PositionInput input, int secondRow) {
            int index = OverwriteDefinitions.current().indexOf(TheWorldOverHeavenAddon.id(id));
            helper.assertTrue(index >= 0, id + " is missing from the live catalogue");
            var definition = OverwriteDefinitions.current().operation(index);
            return new Operation(index, mode, definition.defaultMagnitude(), -1, -1, false, null, -1, input, secondRow);
        }

        void dispatch(CustomPacketPayload payload) {
            TwohPageInputsGameTests.dispatch(player, payload);
        }

        void pinAndPick(Operation operation) {
            var page = open();
            dispatch(new Arm(page.nonce(), new TargetRef(TargetKind.NONE, -1), operation, 3));
            TwohOvertimePreferences.setLoadout(player, TwohOvertimePreferences.get(player).loadout());
            dispatch(new PresetPick(3));
        }

        /** A tap of X with a slot that is about himself, and what comes of it as he has spoken. */
        void castWheel(String label, Runnable then) {
            int sent = payloads.size();
            helper.assertTrue(runtime.pressSpoken(player, TouchPress.PLAIN), label + " waits for a touch");
            afterHeSpoke(SelfOverwriteAct.MIDDLE, () -> {
                assertWritten(sent, SelfOverwriteAct.MIDDLE.chargeTicks(), label);
                then.run();
            });
        }

        /** The place where he stands, once he has spoken. */
        void saves(Arm arm, Runnable then) {
            int sent = payloads.size();
            dispatch(arm);
            afterHeSpoke(SelfOverwriteAct.LONG, () -> {
                assertWritten(sent, SelfOverwriteAct.LONG.chargeTicks(), "The return point");
                then.run();
            });
        }

        void afterHeSpoke(SelfOverwriteAct act, Runnable then) {
            helper.runAfterDelay(act.chargeTicks() + 1, then);
        }

        OverwriteQuotes.Quote quote(OverwritePagePayload page, TargetRef target, Operation operation, int id) {
            var selection = new OverwriteQuotes.Selection(target, operation);
            dispatch(new OverwriteQuotes.Request(page.nonce(), id, List.of(selection)));
            var reply = last(OverwriteQuotes.Reply.class);
            helper.assertTrue(reply != null && reply.requestId() == id && reply.quotes().size() == 1
                            && reply.quotes().getFirst().selection().equals(selection),
                    "The server did not answer the page's quote " + id + ": " + reply);
            return reply.quotes().getFirst();
        }

        ChargeResult write(Arm arm, long price) {
            int sent = payloads.size();
            long balance = TwohSoulEnergy.get(player);
            dispatch(arm);
            var result = assertWritten(sent, 0, "The Truth Page write");
            helper.assertValueEqual(result.target().target(), arm.target(), "The server must write the requested row");
            if (price >= 0) {
                helper.assertValueEqual(TwohSoulEnergy.get(player), balance - price, "The write must pay its quote");
            }
            return result;
        }

        /** One result since {@code sent}, at the end of a charge of this length; at once and without one when it is 0. */
        ChargeResult assertWritten(int sent, int chargeTicks, String label) {
            var feedback = payloads.subList(sent, payloads.size()).stream()
                    .filter(OverwriteChargeV2Payload.class::isInstance).map(OverwriteChargeV2Payload.class::cast).toList();
            long starts = feedback.stream().filter(charge -> charge.phase() == ChargePhase.START).count();
            var ends = feedback.stream().filter(charge -> charge.phase() == ChargePhase.END).toList();
            helper.assertTrue(ends.size() == 1 && starts == (chargeTicks > 0 ? 1 : 0), label + " must send one result: " + feedback);
            var end = ends.getFirst();
            helper.assertTrue(end.requiredTicks() == chargeTicks && end.results().size() == 1
                            && end.results().getFirst().code() == ResultCode.SUCCESS,
                    label + " failed: " + end + " near: " + near());
            return end.results().getFirst();
        }

        /** The living things around the scene, for a refused move. */
        String near() {
            var box = new net.minecraft.world.phys.AABB(point(-12, 4, -4), point(24, 12, 5));
            return level.getEntitiesOfClass(net.minecraft.world.entity.LivingEntity.class, box, e -> true).stream()
                    .map(e -> e.getType().toShortString() + "@" + helper.relativeVec(e.position())).toList().toString();
        }

        <T extends CustomPacketPayload> T last(Class<T> type) {
            return payloads.reversed().stream().filter(type::isInstance).map(type::cast).findFirst().orElse(null);
        }

        private void close() {
            entities.forEach(Entity::discard);
            previous.forEach((pos, state) -> level.setBlockAndUpdate(pos, state));
        }

        @Override public void testStructureLoaded(GameTestInfo test) {}
        @Override public void testPassed(GameTestInfo test, GameTestRunner runner) { close(); }
        @Override public void testFailed(GameTestInfo test, GameTestRunner runner) { close(); }
        @Override public void testAddedForRerun(GameTestInfo test, GameTestInfo rerun, GameTestRunner runner) {}
    }
}
