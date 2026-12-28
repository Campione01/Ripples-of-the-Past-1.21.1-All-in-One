package rotp.addons.twoh;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BiPredicate;
import java.util.function.Predicate;

import io.netty.buffer.Unpooled;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import rotp.addons.twoh.net.OverwriteArmedPayload;
import rotp.addons.twoh.net.OverwriteChargeV2Payload;
import rotp.addons.twoh.net.OverwriteClientPayloads;
import rotp.addons.twoh.net.OverwritePagePayload;
import rotp.addons.twoh.net.OverwritePageUpdatePayload;
import rotp.addons.twoh.net.OverwriteQuotes;
import rotp.addons.twoh.net.OverwriteWire.ArmSkip;
import rotp.addons.twoh.net.OverwriteWire.ChargePhase;
import rotp.addons.twoh.net.OverwriteWire.Operation;
import rotp.addons.twoh.net.OverwriteWire.ResultCode;
import rotp.addons.twoh.net.OverwriteWire.TargetKind;
import rotp.addons.twoh.net.OverwriteWire.TargetMode;
import rotp.addons.twoh.net.OverwriteWire.TargetRef;
import rotp.addons.twoh.net.OverwriteWire.WorldView;
import rotp.addons.twoh.overwrite.OverwriteAvailability.Code;
import rotp.addons.twoh.overwrite.OverwriteDefinitions;
import rotp.addons.twoh.overwrite.limits.TwohCorpseLimits;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.api.stand.WorldEffects;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandInstance;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TwohWorldEffectRuntimeGameTests {
    private static final String BATCH = "twoh_world_effect_runtime";
    private static final String PROVIDER = "rotp_twoh_runtime_test";
    private static final long SOULS = 5_000;

    private TwohWorldEffectRuntimeGameTests() {}

    @GameTest(template = "empty", batch = BATCH)
    public static void worldEffectNamesRoundTripForListAndDetail(GameTestHelper helper) {
        try (var scene = new Scene(helper)) {
            var translated = Component.translatable("effect.jojo_ripples.time_stop");
            var custom = Component.translatableWithFallback("effect.rotp_twoh_runtime_test.unknown", "%s field",
                    Component.translatableWithFallback("effect.rotp_twoh_runtime_test.argument", "Fixture"));
            var literal = Component.literal("Fixture gravity");
            String longText = "\"".repeat(513);
            String longKey = "effect.rotp_twoh_runtime_test.long";
            String longFallback = "Fixture long";
            var stripped = Component.translatableWithFallback(longKey, longFallback);
            var longTranslation = Component.translatableWithFallback(longKey, longFallback, longText);
            scene.effects = List.of(
                    namedEffect("time_stop", scene.other, WorldEffects.Type.TIME_STOP, translated),
                    namedEffect("custom", scene.other, WorldEffects.Type.OTHER, custom),
                    namedEffect("literal", scene.other, WorldEffects.Type.GRAVITY, literal),
                    namedEffect("long", scene.other, WorldEffects.Type.WEATHER, Component.literal(longText)),
                    namedEffect("long_translation", scene.other, WorldEffects.Type.OTHER, longTranslation),
                    namedEffect("unnamed", scene.other, WorldEffects.Type.WEATHER, Component.empty()));

            var open = roundTrip(OverwritePagePayload.STREAM_CODEC, scene.open());
            var state = TwohOverwriteRuntime.state(scene.author);
            var update = roundTrip(OverwritePageUpdatePayload.STREAM_CODEC, state.session.update(scene.author, state));
            for (var view : List.of(open.world(), update.world())) {
                assertEffectName(helper, view, "time_stop", translated);
                assertEffectName(helper, view, "custom", custom);
                assertEffectName(helper, view, "literal", literal);
                assertEffectName(helper, view, "long", Component.literal(longText.substring(0, 512)));
                assertEffectName(helper, view, "long_translation", stripped);
                assertEffectName(helper, view, "unnamed", Component.empty());
            }
        }
        helper.succeed();
    }

    private static WorldEffects.Effect namedEffect(String id, LivingEntity owner, WorldEffects.Type type,
            Component name) {
        return new WorldEffects.Effect(id, owner, type, name, null, null, by -> true, null);
    }

    /**
     * The list row and the detail header both render this name, so it must reach the page unchanged. The label the
     * client falls back on for an empty name (WorldModel.Effect.label) is the client-side contract's.
     */
    private static void assertEffectName(GameTestHelper helper, WorldView view, String id, Component expectedName) {
        var name = view.effectNames().get(place(view, id));
        helper.assertTrue(name.equals(expectedName), "World effect name changed during the page round trip: " + id);
    }

    private static <T> T roundTrip(StreamCodec<FriendlyByteBuf, T> codec, T value) {
        var buffer = new FriendlyByteBuf(Unpooled.buffer());
        try {
            codec.encode(buffer, value);
            T decoded = codec.decode(buffer);
            if (buffer.isReadable()) throw new AssertionError("Trailing bytes in world effect page round trip");
            return decoded;
        } finally {
            buffer.release();
        }
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void worldEffectCancellationUsesPageRowAndFixedCost(GameTestHelper helper) {
        try (var scene = new Scene(helper)) {
            var calls = new AtomicInteger();
            scene.effects = List.of(
                    effect("foreign", scene.other, WorldEffects.Type.GRAVITY,
                            by -> { calls.incrementAndGet(); scene.effects = List.of(); return true; }, null),
                    effect("self", scene.author, WorldEffects.Type.GRAVITY, by -> false, null));
            var page = scene.open();
            var ref = ref(page.world(), "foreign");
            helper.assertTrue(page.world().effects().stream().noneMatch(e -> e.key().equals(key("self")))
                            && page.world().effectNames().size() == page.world().effects().size()
                            && page.world().effectNames().get(place(page.world(), "foreign"))
                                    .equals(Component.literal("Fixture foreign")),
                    "R8_WORLD_PAGE_NAME_AND_OWNER");
            var cancel = operation("world_effect_cancel", 0);
            scene.assertQuote(page, ref, cancel, Code.OK, 100, "R8_WORLD_CANCEL_FLAT_OTHER_PRICE");
            scene.assertQuote(page, new TargetRef(TargetKind.WORLD, page.world().effects().size()),
                    cancel, Code.TARGET_LOST, -1, "R8_WORLD_UNISSUED_ROW");
            scene.arm(page, ref, cancel);
            scene.assertEnd(ref, ResultCode.SUCCESS);
            helper.assertTrue(calls.get() == 1 && scene.effects.isEmpty() && TwohSoulEnergy.get(scene.author) == SOULS - 100,
                    "R8_WORLD_IMMEDIATE_CANCELLATION_AND_ONE_PAYMENT");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void worldEffectAlterationUsesNativeBoundsAndRefundsRefusal(GameTestHelper helper) {
        try (var scene = new Scene(helper)) {
            var actual = new AtomicReference<Double>();
            var allows = new AtomicBoolean(false);
            scene.effects = List.of(effect("time", scene.other, WorldEffects.Type.TIME_ACCELERATION, by -> true,
                    (by, value) -> { actual.set(value); return allows.get(); }));
            var page = scene.open();
            var ref = ref(page.world(), "time");
            scene.assertQuote(page, ref, operation("world_effect_cancel", 0), Code.OK, 200,
                    "R8_WORLD_CANCEL_FLAT_TIME_PRICE");
            scene.assertQuote(page, ref, operation("world_effect_alter", 6), Code.NO_PERMISSION, -1,
                    "R8_WORLD_ALTER_NATIVE_BOUNDS");
            var alteration = operation("world_effect_alter", 2.5);
            scene.assertQuote(page, ref, alteration, Code.OK, 100, "R8_WORLD_ALTER_FLAT_TIME_PRICE");
            scene.arm(page, ref, alteration);
            scene.assertEnd(ref, ResultCode.REFUSED);
            helper.assertTrue(actual.get() == 2.5 && TwohSoulEnergy.get(scene.author) == SOULS,
                    "R8_WORLD_PROVIDER_REFUSAL_REFUNDED");
            allows.set(true);
            scene.arm(page, ref, alteration);
            scene.assertEnd(ref, ResultCode.SUCCESS);
            helper.assertTrue(actual.get() == 2.5 && TwohSoulEnergy.get(scene.author) == SOULS - 100,
                    "R8_WORLD_ALTER_APPLIED_REQUESTED_VALUE");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void worldEffectWriteRejectsAReusedRowForAnotherOccurrence(GameTestHelper helper) {
        try (var scene = new Scene(helper)) {
            var replacementCalls = new AtomicInteger();
            scene.effects = List.of(effect("first", scene.other, WorldEffects.Type.WEATHER, by -> true, null));
            var page = scene.open();
            var ref = ref(page.world(), "first");
            var cancel = operation("world_effect_cancel", 0);

            scene.effects = List.of(effect("second", scene.other, WorldEffects.Type.WEATHER,
                    by -> { replacementCalls.incrementAndGet(); return true; }, null));
            var update = TwohOverwriteRuntime.state(scene.author).session.update(scene.author,
                    TwohOverwriteRuntime.state(scene.author));
            helper.assertTrue(place(update.world(), "second") == ref.row() && !ref(update.world(), "second").equals(ref),
                    "R8_WORLD_NEW_OCCURRENCE_TAKES_THE_PLACE_BUT_NOT_THE_ROW");
            scene.assertQuote(page, ref, cancel, Code.TARGET_LOST, -1, "R8_WORLD_STALE_ROW_CANNOT_RETARGET");
            scene.arm(page, ref, cancel);
            helper.assertTrue(scene.last(OverwriteArmedPayload.class).skipped().contains(new ArmSkip(ref, Code.TARGET_LOST))
                            && replacementCalls.get() == 0 && TwohSoulEnergy.get(scene.author) == SOULS,
                    "R8_WORLD_LOST_LOCK_NO_RETARGET_OR_DEBIT");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void worldEffectRowStaysUsableWhenAnEarlierEffectEnds(GameTestHelper helper) {
        try (var scene = new Scene(helper)) {
            var calls = new AtomicInteger();
            var later = effect("later", scene.other, WorldEffects.Type.GRAVITY,
                    by -> { calls.incrementAndGet(); scene.effects = List.of(); return true; }, null);
            scene.effects = List.of(effect("earlier", scene.other, WorldEffects.Type.WEATHER, by -> true, null), later);
            var page = scene.open();
            var gone = ref(page.world(), "earlier");
            var kept = ref(page.world(), "later");
            scene.effects = List.of(later);
            var data = TwohOverwriteRuntime.state(scene.author);
            var update = data.session.update(scene.author, data);
            helper.assertTrue(ref(update.world(), "later").equals(kept),
                    "A refreshed page moved the remaining effect to another row: " + update.world().effectRows());
            var wire = roundTrip(OverwritePageUpdatePayload.STREAM_CODEC, update).world();
            helper.assertTrue(wire.effectRows().equals(update.world().effectRows())
                            && wire.zoneRows().equals(update.world().zoneRows()),
                    "The page's world rows did not survive the wire");
            var cancel = operation("world_effect_cancel", 0);
            scene.assertQuote(page, gone, cancel, Code.TARGET_LOST, -1, "The ended effect's row reached another effect");
            scene.assertQuote(page, kept, cancel, Code.OK, 100, "The remaining effect could not be chosen after a refresh");
            scene.arm(page, kept, cancel);
            scene.assertEnd(kept, ResultCode.SUCCESS);
            helper.assertTrue(calls.get() == 1 && TwohSoulEnergy.get(scene.author) == SOULS - 100,
                    "The remaining effect was not cancelled once after the list shrank");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void worldEffectConfigStopsQuotesAndHidesRows(GameTestHelper helper) {
        boolean previous = TwohConfig.allowWorldEffectOverwrite();
        try (var scene = new Scene(helper)) {
            scene.effects = List.of(effect("weather", scene.other, WorldEffects.Type.WEATHER, by -> true, null));
            var page = scene.open();
            var ref = ref(page.world(), "weather");
            TwohConfig.ALLOW_WORLD_EFFECT_OVERWRITE.set(false);
            scene.assertQuote(page, ref, operation("world_effect_cancel", 0), Code.DISABLED, -1,
                    "R8_WORLD_CONFIG_STOPS_QUOTE");
            var data = TwohOverwriteRuntime.state(scene.author);
            var update = data.session.update(scene.author, data);
            helper.assertTrue(update.world().effects().isEmpty() && update.world().effectNames().isEmpty(),
                    "R8_WORLD_CONFIG_HIDES_ROWS");
        } finally {
            TwohConfig.ALLOW_WORLD_EFFECT_OVERWRITE.set(previous);
        }
        helper.succeed();
    }

    private static WorldEffects.Effect effect(String id, LivingEntity owner, WorldEffects.Type type,
            Predicate<LivingEntity> cancel, BiPredicate<LivingEntity, Double> alter) {
        return new WorldEffects.Effect(id, owner, type, Component.literal("Fixture " + id),
                alter == null ? null : new WorldEffects.Magnitude(3, "multiplier"),
                alter == null ? null : new WorldEffects.Bounds(1, 5), cancel, alter);
    }

    private static WorldEffects.Key key(String id) {
        return new WorldEffects.Key(PROVIDER, id);
    }

    private static TargetRef ref(WorldView world, String id) {
        return new TargetRef(TargetKind.WORLD, world.effectRow(place(world, id)));
    }

    private static int place(WorldView world, String id) {
        for (int index = 0; index < world.effects().size(); index++) {
            if (world.effects().get(index).key().equals(key(id))) return index;
        }
        throw new AssertionError("R8_WORLD_EFFECT_ROW_MISSING: " + id);
    }

    private static Operation operation(String name, double value) {
        int index = OverwriteDefinitions.current().indexOf(TheWorldOverHeavenAddon.id(name));
        if (index < 0) throw new AssertionError("R8_WORLD_OPERATION_MISSING: " + name);
        return new Operation(index, TargetMode.WORLD, value, -1, -1, false, null, -1);
    }

    private static final class Scene implements AutoCloseable {
        private final List<CustomPacketPayload> packets = new ArrayList<>();
        private final GameTestHelper helper;
        private final ServerLevel level;
        private final TwohMockPlayer author;
        private final TwohMockPlayer other;
        private final TwohOverwriteRuntime runtime = new TwohOverwriteRuntime();
        private final WorldEffects.Registration provider;
        private List<WorldEffects.Effect> effects = List.of();

        Scene(GameTestHelper helper) {
            this.helper = helper;
            level = helper.getLevel();
            author = new TwohMockPlayer(helper, packet -> {
                if (packet instanceof ClientboundCustomPayloadPacket custom) packets.add(custom.payload());
            });
            other = new TwohMockPlayer(helper);
            provider = WorldEffects.register(PROVIDER, queried -> queried == level ? effects : List.of());
        }

        OverwritePagePayload open() {
            NetworkRegistry.configureMockConnection(author.connection.getConnection());
            var stand = TheWorldOverHeavenAddon.TWOH.get();
            var power = PowerClass.STAND.attachGet(author);
            helper.assertTrue(StandPowerTransitions.insert(power, new StandInstance(stand)).applied()
                            && stand.summon(author, power),
                    "R8_WORLD_FIXTURE_SUMMONS_TWOH");
            if (TwohCorpseLimits.restrictionsEnabled()) {
                var complete = BuiltInRegistries.ITEM.get(
                        ResourceLocation.fromNamespaceAndPath("rotp_d4c", "complete_saint_corpse"));
                author.getInventory().setItem(0, new ItemStack(complete));
                author.tickCount = 20;
                NeoForge.EVENT_BUS.post(new PlayerTickEvent.Post(author));
                helper.assertTrue(CorpsePower.hasAll(author), "R8_WORLD_FIXTURE_HAS_ALL_PARTS");
            }
            TwohSoulEnergy.set(author, SOULS);
            helper.assertTrue(runtime.openPage(author), "R8_WORLD_PAGE_OPENS");
            return last(OverwritePagePayload.class);
        }

        void assertQuote(OverwritePagePayload page, TargetRef ref, Operation operation, Code code, long price, String reason) {
            var selection = new OverwriteQuotes.Selection(ref, operation);
            TwohOverwriteChecks.quoteOperations(author, new OverwriteQuotes.Request(page.nonce(), 21, List.of(selection)));
            var reply = last(OverwriteQuotes.Reply.class);
            helper.assertTrue(reply.quotes().equals(List.of(new OverwriteQuotes.Quote(selection, code, price))),
                    reason + ": " + reply.quotes());
        }

        void arm(OverwritePagePayload page, TargetRef ref, Operation operation) {
            TwohOverwriteWrites.arm(author, new OverwriteClientPayloads.Arm(page.nonce(), ref, operation, -1));
        }

        void assertEnd(TargetRef ref, ResultCode code) {
            var end = last(OverwriteChargeV2Payload.class);
            helper.assertTrue(end.phase() == ChargePhase.END && end.requiredTicks() == 0 && end.results().size() == 1
                            && end.results().getFirst().target().target().equals(ref)
                            && end.results().getFirst().code() == code,
                    "R8_WORLD_SHARED_END_RESULT: " + end);
        }

        private <T extends CustomPacketPayload> T last(Class<T> type) {
            return packets.reversed().stream().filter(type::isInstance).map(type::cast).findFirst().orElseThrow();
        }

        @Override
        public void close() {
            provider.close();
            TwohOverwriteRuntime.clear(author);
        }
    }
}
