package rotp.addons.twoh.net;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;

import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.net.OverwriteWire.*;
import rotp.addons.twoh.net.OverwriteWire.Process;
import rotp.addons.twoh.overwrite.OverwriteAvailability.Facts;
import rotp.addons.twoh.overwrite.OverwriteOperationDefinition.Target;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TwohHoldWireGameTests {
    private static final SessionNonce NONCE = new SessionNonce(10, 23);
    private static final ResourceLocation FIST = TheWorldOverHeavenAddon.id("fist_erase");
    private static final long TICKS = 3_000_000_007L;

    private TwohHoldWireGameTests() {}

    @GameTest(template = "empty", batch = "twoh_hold_wire")
    public static void holdWireAndHud(GameTestHelper helper) {
        // Pin the trailing VarLong independently of the encoder.
        var buf = new FriendlyByteBuf(Unpooled.buffer());
        try {
            buf.writeVarLong(41);
            buf.writeResourceLocation(FIST);
            buf.writeVarLong(3);
            buf.writeVarInt(7);
            buf.writeVarLong(TICKS);
            var row = OverwriteWireCodecs.PROCESS.decode(buf);
            helper.assertTrue(!buf.isReadable() && row.id() == 41 && row.elapsedSeconds() == 7 && row.costPerSecond() == 3
                            && row.remainingTicks() == TICKS,
                    "The process ledger did not read remaining ticks apart from time and cost");
        } finally {
            buf.release();
        }
        requestRoundTrips(helper);
        preferencePages(helper);
        selectionAndProcesses(helper);
        helper.succeed();
    }

    private static void requestRoundTrips(GameTestHelper helper) {
        var op = new Operation(4, TargetMode.WORLD, 0, -1, -1, false, null, -1);
        var rule = new WorldOrder(9, -1, RuleScope.RADIUS, RuleForm.MAINTAINED, 12, -5);
        var arm = new OverwriteClientPayloads.Arm(NONCE, TargetRef.NONE, op, 2, List.of(), null, rule);
        var key = new HoldKey(HoldDomain.RULE, TheWorldOverHeavenAddon.id("no_teleport"));
        helper.assertTrue(arm.holdSeconds() == 0, "Legacy arm requests need a neutral hold");
        for (int seconds : new int[] {0, 17, Integer.MAX_VALUE, -1}) {
            var timed = arm.withHoldSeconds(seconds);
            helper.assertTrue(timed.holdSeconds() == seconds && timed.withHoldSeconds(0).equals(arm),
                    "Editing a hold changed the world order or dropped the signed request");
            roundTrip(helper, OverwriteClientPayloads.Arm.STREAM_CODEC, timed);
            roundTrip(helper, OverwriteClientPayloads.SetHold.STREAM_CODEC,
                    new OverwriteClientPayloads.SetHold(NONCE, key, seconds));
        }
    }

    private static void preferencePages(GameTestHelper helper) {
        var holds = new HashMap<HoldKey, Integer>();
        holds.put(new HoldKey(HoldDomain.OPERATION, FIST), 13);
        holds.put(new HoldKey(HoldDomain.RULE, FIST), 23);
        var small = new OverwritePrefsStatePayload(true, false, holds);
        roundTrip(helper, OverwritePrefsStatePayload.STREAM_CODEC, small);
        roundTrip(helper, OverwritePrefsStatePayload.STREAM_CODEC, new OverwritePrefsStatePayload(false, true));
        for (int i = 1; i <= 300; i++) {
            holds.put(new HoldKey(HoldDomain.OPERATION, TheWorldOverHeavenAddon.id("a".repeat(256) + i)), i);
        }
        var snapshot = new OverwritePrefsStatePayload(true, false, holds);
        var pages = new ArrayList<OverwriteListPayload>();
        helper.assertTrue(small.holds().size() == 2 && !OverwriteListPayload.sendPages(small, pages::add)
                        && pages.isEmpty() && OverwriteListPayload.sendPages(snapshot, pages::add) && pages.size() > 1,
                "Hold preferences must be immutable and only large snapshots should page");
        var receiver = new OverwriteListPayload.Receiver();
        for (var page : pages) {
            var payload = receiver.accept(page);
            helper.assertTrue(page.last() ? snapshot.equals(payload) : payload == null,
                    "Paged preferences were incomplete or published early");
        }
    }

    private static void selectionAndProcesses(GameTestHelper helper) {
        var op = new Operation(3, TargetMode.SELF, 0, -1, -1, false, null, -1);
        var presets = List.of(new Preset(0, op, null, null, 31), new Preset(1, op, null, null, 43));
        roundTrip(helper, OverwriteArmedPayload.STREAM_CODEC, new OverwriteArmedPayload(op, 1, 6, List.of(), 43, presets));
        var processes = List.of(new Process(41, FIST, 3, 7, TICKS), new Process(42, FIST, 2, 5, 0),
                new Process(43, FIST, 1, 4));
        var zones = List.of(new WorldZone(51, 9, -1, RuleScope.RADIUS, BlockPos.ZERO, 12, "A",
                RuleForm.MAINTAINED, -5, TICKS + 100, true),
                new WorldZone(52, 9, 1, RuleScope.DIMENSION, null, 0, "A", RuleForm.INSCRIBED));
        helper.assertTrue(processes.getLast().remainingTicks() == -1 && zones.getLast().holdEndsAt() == 0
                        && !zones.getLast().owned(), "Legacy records acquired a deadline or ownership");
        roundTrip(helper, OverwritesPayload.STREAM_CODEC, new OverwritesPayload(List.of(new StateOnSelf(FIST, "", "A"))));
        roundTrip(helper, WorldZonesPayload.STREAM_CODEC, new WorldZonesPayload(zones));
        var world = new WorldView(zones, List.of(), 3);
        var living = new LivingSnapshot(Component.literal("Self"), ResourceLocation.withDefaultNamespace("player"),
                10, 20, 2, 3, 0.2, List.of(), null, null, List.of(), 11);
        var self = new SelfRow(new TargetFacts(new Facts(Target.LIVING)), living, null);
        roundTrip(helper, OverwritePagePayload.STREAM_CODEC, new OverwritePagePayload(NONCE, 101,
                ResourceLocation.withDefaultNamespace("overworld"), TargetRef.NONE, List.of(), List.of(), null,
                false, self, null, null, world, List.of(), processes, presets, op, 67, List.of(), true,
                List.of(), List.of(), 43, 57));
        roundTrip(helper, OverwritePageUpdatePayload.STREAM_CODEC, new OverwritePageUpdatePayload(NONCE, List.of(),
                List.of(), List.of(), List.of(), null, false, self, null, null, world, List.of(), processes,
                presets, op, 68, List.of(), List.of(), 109, false, List.of(), List.of(), List.of(), List.of(), 31));
    }

    private static <T> void roundTrip(GameTestHelper helper, StreamCodec<FriendlyByteBuf, T> codec, T value) {
        var buf = new FriendlyByteBuf(Unpooled.buffer());
        try {
            codec.encode(buf, value);
            helper.assertTrue(value.equals(codec.decode(buf)) && !buf.isReadable(),
                    "Hold fields changed in " + value.getClass().getSimpleName());
        } finally {
            buf.release();
        }
    }
}
