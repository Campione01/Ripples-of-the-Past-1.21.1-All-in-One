package rotp.addons.twoh.client.overwrite;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
import java.util.UUID;
import java.util.stream.IntStream;

import com.google.gson.JsonObject;
import io.netty.buffer.Unpooled;
import io.netty.handler.codec.DecoderException;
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
import rotp.addons.twoh.client.overwrite.OwCodes.StateCode;
import rotp.addons.twoh.client.overwrite.OwCodes.TargetKind;
import rotp.addons.twoh.client.overwrite.race.RaceModel;
import rotp.addons.twoh.net.OverwriteClientPayloads.Arm;
import rotp.addons.twoh.net.OverwriteListPayload;
import rotp.addons.twoh.net.OverwriteQuotes;
import rotp.addons.twoh.net.OverwriteWire;
import rotp.addons.twoh.net.OverwriteWire.Operation;
import rotp.addons.twoh.net.OverwriteWire.SessionNonce;
import rotp.addons.twoh.net.OverwriteWire.TargetMode;
import rotp.addons.twoh.net.OverwriteWire.TargetRef;
import rotp.addons.twoh.overwrite.OverwriteAvailability;
import rotp.addons.twoh.overwrite.OverwriteAvailability.Code;
import rotp.addons.twoh.overwrite.OverwriteOperationDefinition;
import rotp.addons.twoh.overwrite.OverwriteOperationDefinition.Target;
import rotp.addons.twoh.overwrite.conversion.FormAnswers;
import rotp.addons.twoh.overwrite.position.PositionInput;
import rotp.core.api.overwrite.OperationSchema;
import rotp.core.api.overwrite.OverwriteProvider.Choice;
import rotp.core.api.overwrite.SubjectRef;
import rotp.core.api.overwrite.WriteRequest;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class OwExternalWireGameTests {
    private static final SessionNonce NONCE = new SessionNonce(1, 2);
    private static final UUID STAND = new UUID(3, 4);
    private static final UUID QUOTE = new UUID(5, 6);
    private static final UUID ENTITY = new UUID(7, 8);
    private static final ResourceLocation ID = ResourceLocation.parse("test:sbr/selector");
    private static final ResourceLocation WORLD = ResourceLocation.withDefaultNamespace("overworld");
    private static final TargetRef MARK = new TargetRef(OverwriteWire.TargetKind.MARK, 4);

    private OwExternalWireGameTests() {}

    @GameTest(template = "empty", batch = "twoh_external_wire")
    public static void externalWireKeepsTypedInputsAndPrices(GameTestHelper helper) {
        Map<String, WriteRequest.Input> fields = Map.of(
                "cell", new WriteRequest.Amount(300),
                "digits", new WriteRequest.Text("007"),
                "selected", new WriteRequest.Flag(true),
                "slot", new WriteRequest.Selection("head"),
                "registry", new WriteRequest.RegistryId(ID),
                "point", new WriteRequest.Related(new SubjectRef.Area(WORLD, new BlockPos(-200, 65, 800), Optional.of(ID))),
                "mob", new WriteRequest.Related(new SubjectRef.Entity(SubjectRef.Kind.MOB, WORLD, ENTITY)),
                "stand", new WriteRequest.Related(new SubjectRef.Stand(WORLD, ENTITY, ID, OptionalInt.of(2),
                        Optional.of(STAND), Optional.empty())),
                "held", new WriteRequest.Related(new SubjectRef.Item(SubjectRef.Kind.HELD_ITEM, WORLD, ENTITY,
                        "main", ID, Optional.of(QUOTE))));
        var edit = new Operation(8, TargetMode.WORLD, -168000, -1, 1, true, null, -1, null, -1, fields);
        var selection = new OverwriteQuotes.Selection(new TargetRef(OverwriteWire.TargetKind.WORLD, -1), edit);
        roundTrip(helper, OverwriteQuotes.Request.STREAM_CODEC, new OverwriteQuotes.Request(NONCE, 31, List.of(selection)));
        var normalized = new WriteRequest.Parameters(-120000, "set", "", true, fields);
        var label = new OperationSchema.Label("test.preview", List.of("007", "300"));
        var choices = Map.of("slot", List.of(new Choice("head", label)));
        var detail = new OverwriteQuotes.Detail(normalized, 3600, 3, Map.of(ID, 40.0), label, choices);
        helper.assertTrue(detail.encodable(), "Valid public preview cannot be sent");
        var ok = new OverwriteQuotes.Quote(selection, Code.OK, 15, detail, QUOTE);
        var refused = new OverwriteQuotes.Quote(selection, Code.WRONG_TARGET, -1, OverwriteQuotes.Detail.refused(label, choices));
        roundTrip(helper, OverwriteQuotes.Reply.STREAM_CODEC, new OverwriteQuotes.Reply(NONCE, 31, List.of(ok, refused)));
        roundTrip(helper, Arm.STREAM_CODEC, new Arm(NONCE, selection.target(), edit.withQuoteId(QUOTE), -1));
        roundTrip(helper, Arm.STREAM_CODEC, new Arm(NONCE, TargetRef.NONE, edit, 7));
        roundTrip(helper, Arm.STREAM_CODEC, new Arm(NONCE, TargetRef.NONE, edit, -1, List.of(8, 4), null, null,
                Map.of(8, ENTITY, 4, QUOTE)));
        rejected(helper, () -> new Arm(NONCE, TargetRef.NONE, edit, -1, List.of(8, 4), null, null, Map.of(8, QUOTE)));
        rejected(helper, () -> new Arm(NONCE, TargetRef.NONE, edit, -1, List.of(8, 4), null, null, Map.of(8, QUOTE, 4, QUOTE)));
        rejected(helper, () -> new OverwriteQuotes.Quote(selection, Code.IMMUNE, -1, detail, QUOTE));
        var big = IntStream.range(0, 1000).mapToObj(i -> new Choice("a".repeat(80) + i, label)).toList();
        var preview = OverwriteQuotes.Detail.refused(label, Map.of("grid", big));
        var large = new OverwriteQuotes.Reply(NONCE, 32, List.of(new OverwriteQuotes.Quote(selection, Code.WRONG_TARGET, -1, preview)));
        var frames = new ArrayList<OverwriteListPayload>();
        helper.assertTrue(OverwriteListPayload.sendPages(large, frames::add) && frames.size() > 1,
                "An oversized choice list must be paged");
        var receiver = new OverwriteListPayload.Receiver();
        for (var frame : frames) {
            var decoded = receiver.accept(frame);
            helper.assertTrue(frame.last() ? large.equals(decoded) : decoded == null, "Incomplete provider choice list");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_external_wire")
    public static void externalWireRejectsAmbiguousOrOversizedInputs(GameTestHelper helper) {
        var fields = new HashMap<String, WriteRequest.Input>();
        for (int i = 0; i < 33; i++) fields.put("i" + i, new WriteRequest.Flag(true));
        rejected(helper, () -> edit(fields));
        rejected(helper, () -> edit(Map.of("x", new WriteRequest.Text("x".repeat(513)))));
        fields.clear();
        for (int i = 0; i < 14; i++) fields.put("i" + i, new WriteRequest.Text("x".repeat(500)));
        var selected = new OverwriteQuotes.Selection(MARK, edit(fields));
        var large = java.util.Collections.nCopies(32, selected);
        var request = OverwriteQuotes.Request.fitting(NONCE, 1, large);
        helper.assertTrue(!request.selections().isEmpty() && request.selections().size() < 32,
                "An overlong serverbound quote batch needs a bounded prefix");
        roundTrip(helper, OverwriteQuotes.Request.STREAM_CODEC, request);
        var buf = new FriendlyByteBuf(Unpooled.buffer());
        try {
            Arm.STREAM_CODEC.encode(buf, new Arm(NONCE, MARK,
                    edit(Map.of("name_a", new WriteRequest.Flag(true), "name_b", new WriteRequest.Flag(false))), -1));
            // Mutate the second field name in a real packet without depending on field order.
            for (int i = 0; i + 6 <= buf.writerIndex(); i++) {
                if ("name_b".equals(buf.toString(i, 6, java.nio.charset.StandardCharsets.US_ASCII))) buf.setByte(i + 5, 'a');
            }
            rejected(helper, () -> Arm.STREAM_CODEC.decode(buf));
        } finally {
            buf.release();
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_external_wire")
    public static void externalWireSpendsOneDirectQuote(GameTestHelper helper) {
        var op = definition(List.of("set", "end"), Target.PLAYER);
        var query = query(op, "007", true, TargetKind.MARK, 4, false);
        var key = OwQuotes.Key.of(query);
        var selection = key.externalSelection();
        var wire = new TestWire();
        try {
            OwRows.put(TargetKind.MARK, 4, new OverwriteAvailability.Facts(Target.PLAYER));
            OwRequests.reset();
            OwRequests.installClock(() -> 0L);
            OwRequests.install(wire);
            OwQuotes.install(wire);
            OwQuotes.quotable(k -> OwRows.offersExternal(k.external(), k.target(), k.row()));
            OwQuotes.session(NONCE);
            helper.assertFalse(OwRequests.inscribeExternal(NONCE, query), "Unquoted write sent");
            OwQuotes.pump(0);
            var reply = new OverwriteQuotes.Reply(NONCE, wire.id, List.of(
                    new OverwriteQuotes.Quote(selection, Code.OK, 0, null, QUOTE)));
            helper.assertTrue(OwQuotes.accept(reply, List.of(StateCode.OK), 0) == 1 && wire.writes.isEmpty(),
                    "The player selection must receive a price without writing");
            var edited = query(op, "7", true, TargetKind.MARK, 4, false);
            helper.assertFalse(OwRequests.inscribeExternal(NONCE, edited), "A different typed edit reused a quote");
            helper.assertTrue(OwRequests.inscribeExternal(NONCE, query), "The first zero-soul quote must allow inscription");
            var expected = new Operation(8, TargetMode.CROSSHAIR, 0, -1, 0, true, null, -1, null, -1,
                    Map.of("digits", new WriteRequest.Text("007")), QUOTE);
            var arm = new Arm(NONCE, MARK, expected, -1);
            helper.assertTrue(QUOTE.equals(expected.quoteId()) && wire.writes.equals(List.of(arm)),
                    "A direct write must carry only the quoted edit and its quote ID");
            roundTrip(helper, Arm.STREAM_CODEC, arm);
            helper.assertTrue(OwQuotes.accept(reply, List.of(StateCode.OK), 0) == 0
                    && !OwRequests.inscribeExternal(NONCE, query) && wire.writes.size() == 1,
                    "A spent quote could be used twice");
            var unsigned = new OverwriteQuotes.Reply(NONCE, wire.id, List.of(
                    new OverwriteQuotes.Quote(OwQuotes.Key.of(edited).externalSelection(), Code.OK, 0)));
            helper.assertTrue(OwQuotes.accept(unsigned, List.of(StateCode.OK), 0) == 1
                    && !OwRequests.inscribeExternal(NONCE, edited) && wire.writes.size() == 1,
                    "A price without a quote ID authorized a write");
        } finally {
            OwRows.clear();
            OwRequests.reset();
            OwRequests.installClock(null);
            OwRequests.install(null);
            OwQuotes.install(null);
            OwQuotes.quotable(k -> k.target() == TargetKind.STAND);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_external_wire")
    public static void externalWireDropsStaleQuotesAndReindexesPresets(GameTestHelper helper) {
        var op = definition(List.of("set", "end"));
        var area = OwQuotes.Key.of(query(op, "007", true, TargetKind.WORLD, -1, false));
        var original = area.externalSelection();
        helper.assertTrue(area.sendable() && original.target().row() == -1 && original.operation().permanent()
                && original.operation().targetMode() == TargetMode.WORLD, "Area order or permanence lost");
        var domain = OwQuotes.Key.of(query(op, "007", true, TargetKind.MARK, 4, true)).externalSelection();
        helper.assertTrue(domain.target().equals(MARK) && domain.operation().targetMode() == TargetMode.WORLD,
                "The domain selector must keep its marked origin");
        var preset = OwModel.ExternalPreset.from(op, original.operation());
        var reordered = definition(List.of("end", "set"));
        var moved = OwQuotes.Key.of(OwPricing.Query.external(reordered, TargetKind.WORLD, -1, preset.parameters()));
        helper.assertTrue(preset.operationId().equals(ID) && moved.option() == 1 && moved.inputs().equals(area.inputs())
                && moved.permanent() && !moved.equals(area), "A preset silently selected a different mode");
        helper.assertTrue(op.fits(OwModel.T_AREA) && op.fits(OwModel.T_MOB) && !op.fits(OwModel.T_PLAYER)
                && op.fits(OwModel.T_PROJECTILE) && !op.fits(OwModel.T_OBJECT), "Provider target kinds were collapsed");
        try {
            OwRows.put(TargetKind.MARK, 4, new OverwriteAvailability.Facts(Target.PLAYER));
            helper.assertFalse(OwRows.offersExternal(op, TargetKind.MARK, 4), "A mob operation was offered on a player");
            OwRows.put(TargetKind.MARK, 4, new OverwriteAvailability.Facts(Target.MOB));
            helper.assertTrue(OwRows.offersExternal(op, TargetKind.MARK, 4), "A valid marked mob was hidden");
            var wire = new TestWire();
            OwRequests.reset();
            OwQuotes.install(wire);
            OwQuotes.quotable(key -> true);
            OwQuotes.session(NONCE);
            OwQuotes.answer(NONCE, area, 0);
            OwQuotes.pump(0);
            var changed = OwQuotes.Key.of(query(op, "007", false, TargetKind.WORLD, -1, false));
            var detail = OverwriteQuotes.Detail.refused(new OperationSchema.Label("test.detail", List.of()), Map.of());
            var reply = new OverwriteQuotes.Reply(NONCE, wire.id, List.of(
                    new OverwriteQuotes.Quote(original, Code.OK, 16, detail, QUOTE)));
            helper.assertTrue(OwQuotes.accept(reply, List.of(StateCode.OK), 1) == 1, "Valid quote discarded");
            var answer = OwQuotes.answer(NONCE, area, 1);
            helper.assertTrue(answer != null && QUOTE.equals(answer.quoteId()) && detail.equals(answer.detail())
                    && OwQuotes.answer(NONCE, changed, 1) == null, "A different permanence reused a quote");
            OwQuotes.pump(1);
            var stale = new OverwriteQuotes.Reply(NONCE, wire.id, reply.quotes());
            helper.assertTrue(OwQuotes.accept(stale, List.of(StateCode.OK), 2) == 0, "A mismatched echo approved a write");
            OwQuotes.answer(NONCE, changed, 2);
            OwQuotes.pump(2);
            var valid = new OverwriteQuotes.Reply(NONCE, wire.id, List.of(
                    new OverwriteQuotes.Quote(changed.externalSelection(), Code.OK, 16, detail, ENTITY)));
            OwQuotes.invalidate();
            helper.assertTrue(OwQuotes.accept(valid, List.of(StateCode.OK), 3) == 0
                    && OwQuotes.answer(NONCE, area, 3) == null, "Catalogue invalidation left a quote in flight");
        } finally {
            OwRows.clear();
            OwRequests.reset();
            OwQuotes.install(null);
            OwQuotes.quotable(key -> key.target() == TargetKind.STAND);
        }
        helper.succeed();
    }

    /** An add-on's price is asked for again every two seconds: until the new one is there the old one shows and pays. */
    @GameTest(template = "empty", batch = "twoh_page_answers")
    public static void anAddOnsPriceStandsUntilTheNextIsThere(GameTestHelper helper) {
        var query = query(definition(List.of("set", "end")), "007", true, TargetKind.WORLD, -1, false);
        var key = OwQuotes.Key.of(query);
        var wire = new TestWire();
        long later = OwQuotes.REFRESH_TICKS;
        try {
            OwRequests.reset();
            OwRequests.install(wire);
            OwQuotes.install(wire);
            OwQuotes.quotable(k -> true);
            OwQuotes.session(NONCE);
            OwQuotes.answer(NONCE, key, 0);
            OwQuotes.pump(0);
            int first = wire.id;
            helper.assertTrue(OwQuotes.accept(new OverwriteQuotes.Reply(NONCE, first, List.of(new OverwriteQuotes.Quote(
                    key.externalSelection(), Code.OK, 16, null, QUOTE))), List.of(StateCode.OK), 0) == 1, "No first price");
            var old = OwQuotes.answer(NONCE, key, later);
            OwQuotes.pump(later);
            helper.assertTrue(wire.id != first && OwQuotes.inFlight(), "The price was not asked for again");
            helper.assertTrue(old != null && old.souls() == 16 && old.equals(OwQuotes.answer(NONCE, key, later + 5)),
                    "The price left the page while the next one was on its way: " + old);
            OwRequests.installClock(() -> later + 5);
            helper.assertTrue(OwRequests.inscribeExternal(NONCE, query) && wire.writes.size() == 1
                    && QUOTE.equals(wire.writes.getFirst().operation().quoteId()), "A press in that moment did nothing");
        } finally {
            OwRequests.reset();
            OwRequests.installClock(null);
            OwRequests.install(null);
            OwQuotes.install(null);
            OwQuotes.quotable(k -> k.target() == TargetKind.STAND);
        }
        helper.succeed();
    }

    private static final class TestWire implements OwQuotes.Wire, OwRequests.Sender {
        int id;
        final List<Arm> writes = new ArrayList<>();
        @Override public boolean ready() { return true; }
        @Override public List<?> send(SessionNonce nonce, int requestId, List<OwQuotes.Key> keys) {
            id = requestId;
            return keys.stream().map(OwQuotes.Key::externalSelection).toList();
        }

        @Override public void external(Arm request) { writes.add(request); }
        @Override public void arm(SessionNonce nonce, TargetKind target, int row, int opIndex, double magnitude,
                int shape, int option, boolean permanent, int recordIndex, int presetSlot) {}
        @Override public void armRows(SessionNonce nonce, List<Integer> rows, int opIndex, double magnitude,
                int option, boolean permanent, int holdSeconds, Map<Integer, Long> shownSouls) {}
        @Override public void forget(SessionNonce nonce, TargetKind target, int row) {}
        @Override public void forgetRows(SessionNonce nonce, List<Integer> rows) {}
        @Override public void favourite(SessionNonce nonce, int row, boolean favourite) {}
        @Override public void presetPick(int slot) {}
        @Override public void endProcess(long id) {}
        @Override public void pageClose(SessionNonce nonce) {}
        @Override public void prefs(boolean autoOvertime, boolean autoRealmOvertime) {}
        @Override public void armPosition(SessionNonce nonce, TargetKind target, int row, int opIndex, double magnitude,
                int option, PositionInput position, int secondRow, int presetSlot, long shownSouls) {}
        @Override public void pin(SessionNonce nonce, TargetKind target, int row, int opIndex, double magnitude,
                int shape, int option, boolean permanent, int slot, int holdSeconds) {}
        @Override public void pinPosition(SessionNonce nonce, int opIndex, double magnitude, int option,
                PositionInput position, int slot, boolean onSelf) {}
        @Override public void armForm(SessionNonce nonce, TargetKind target, int row, int opIndex, int shape,
                OwCodes.FormKind kind, int registryIndex, int count, FormAnswers answers, boolean permanent, long shownSouls) {}
        @Override public void armItemEdit(SessionNonce nonce, TargetKind target, int row, int opIndex,
                OwRequests.ItemEdit edit, boolean permanent, long shownTotal) {}
        @Override public void armWorld(SessionNonce nonce, WorldModel.Order order, int presetSlot, long shownSouls) {}
        @Override public void endZone(SessionNonce nonce, long zoneId) {}
        @Override public void realmSize(int setting) {}
        @Override public void race(SessionNonce nonce, TargetKind target, int row, RaceModel.Action action,
                RaceModel.Edit edit, ResourceLocation archive, long shownSouls) {}
    }

    private static OwModel.OpDef definition(List<String> options) {
        return definition(options, Target.MOB);
    }

    private static OwModel.OpDef definition(List<String> options, Target living) {
        var mode = new OperationSchema.Mode(Set.of(SubjectRef.Kind.valueOf(living.name()), SubjectRef.Kind.PROJECTILE,
                SubjectRef.Kind.AREA),
                OperationSchema.Intent.NEUTRAL, OperationSchema.SelfAccess.DIRECT, Optional.empty(), Set.of(),
                Map.of("digits", new OperationSchema.Field(OperationSchema.InputKind.TEXT, true, Optional.empty(), Set.of())));
        var params = new JsonObject();
        params.addProperty("external_handler", "test:handler");
        var schema = new OperationSchema(ID, 1, OperationSchema.Kind.STATE, Map.of("set", mode, "end", mode));
        var source = new OverwriteOperationDefinition(ID, true, "vital", OverwriteOperationDefinition.Handler.EXTERNAL,
                OverwriteOperationDefinition.Kind.STATE, 2, List.of(Target.AREA, Target.PROJECTILE, living),
                OverwriteOperationDefinition.Beneficial.YES, 15, null, options, List.of(), params,
                OverwriteOperationDefinition.Voice.RELEASE, OverwriteOperationDefinition.Category.WORLD,
                OverwriteOperationDefinition.RealmPrice.NONE, 0, 0, false, schema);
        return new OwModel.OpDef(8, ID, OwCodes.Group.VITAL, OwCodes.Kind.STATE, OwRows.targetBits(source), null,
                options.stream().map(name -> new OwModel.Option(name, Component.literal(name))).toList(), List.of(), source);
    }

    private static Operation edit(Map<String, WriteRequest.Input> fields) {
        return new Operation(8, TargetMode.CROSSHAIR, 0, -1, 0, false, null, -1, null, -1, fields);
    }

    private static OwPricing.Query query(OwModel.OpDef op, String digits, boolean permanent, TargetKind target,
            int row, boolean domain) {
        var parameters = new WriteRequest.Parameters(0, "set", "", permanent, Map.of("digits", new WriteRequest.Text(digits)));
        return OwPricing.Query.external(op, target, row, parameters, domain);
    }

    private static <T> void roundTrip(GameTestHelper helper, StreamCodec<FriendlyByteBuf, T> codec, T value) {
        var buf = new FriendlyByteBuf(Unpooled.buffer());
        try {
            codec.encode(buf, value);
            helper.assertTrue(value.equals(codec.decode(buf)) && !buf.isReadable(), "Changed provider wire value");
        } finally {
            buf.release();
        }
    }

    private static void rejected(GameTestHelper helper, Runnable operation) {
        try {
            operation.run();
            helper.fail("Invalid overwrite packet accepted");
        } catch (IllegalArgumentException | DecoderException expected) {
            // Invalid data was rejected before any host callback.
        }
    }
}
