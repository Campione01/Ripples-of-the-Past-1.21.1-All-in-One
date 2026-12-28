package rotp.addons.twoh.gametest;

import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.stream.IntStream;

import io.netty.buffer.Unpooled;
import io.netty.handler.codec.DecoderException;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.net.AuraArmorPayload;
import rotp.addons.twoh.net.FormKindsPayload;
import rotp.addons.twoh.net.ItemPicture;
import rotp.addons.twoh.net.OverwriteArmedPayload;
import rotp.addons.twoh.net.OverwriteChargePayload;
import rotp.addons.twoh.net.OverwriteChargeV2Payload;
import rotp.addons.twoh.net.OverwriteClientPayloads;
import rotp.addons.twoh.net.OverwriteDefsPayload;
import rotp.addons.twoh.net.OverwriteFxPayload;
import rotp.addons.twoh.net.OverwriteFxPayload.AttributeDelta;
import rotp.addons.twoh.net.OverwriteFxPayload.OperationFx;
import rotp.addons.twoh.net.OverwritePagePayload;
import rotp.addons.twoh.net.OverwritePageUpdatePayload;
import rotp.addons.twoh.net.OverwriteZoneStopPayload;
import rotp.addons.twoh.net.OverwriteWire;
import rotp.addons.twoh.net.OverwriteWire.*;
import rotp.addons.twoh.net.OverwriteWire.Process;
import rotp.addons.twoh.net.OverwritesPayload;
import rotp.addons.twoh.net.PositionEchoPayloads;
import rotp.addons.twoh.net.ScarcityPayload;
import rotp.addons.twoh.net.SlotPricesPayload;
import rotp.addons.twoh.net.SlotPricesPayload.On;
import rotp.addons.twoh.net.SlotPricesPayload.Price;
import rotp.addons.twoh.net.TouchMarksPayload;
import rotp.addons.twoh.net.TouchMarksV2Payload;
import rotp.addons.twoh.net.TouchPress;
import rotp.addons.twoh.net.TwohClientHooks;
import rotp.addons.twoh.net.WorldZonesPayload;
import rotp.addons.twoh.overwrite.OverwriteAvailability.Code;
import rotp.addons.twoh.overwrite.OverwriteAvailability.Facts;
import rotp.addons.twoh.overwrite.OverwriteAvailability.Rules;
import rotp.addons.twoh.overwrite.OverwriteDefinitions;
import rotp.addons.twoh.overwrite.OverwriteOperationDefinition.Handler;
import rotp.addons.twoh.overwrite.OverwriteOperationDefinition.Target;
import rotp.addons.twoh.worldrules.WorldRuleViews.PriceDefinition;
import rotp.addons.twoh.worldrules.WorldRuleViews.PricingSettings;
import rotp.addons.twoh.worldrules.WorldRuleViews.WorldEffect;
import rotp.addons.twoh.worldrules.WorldRuleViews.ZoneRestore;
import rotp.core.api.stand.WorldEffects;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TwohOverwriteWireGameTests {
    private static final SessionNonce NONCE = SessionNonce.from(new UUID(12, 31));
    private static final long CATALOG_REVISION = 3_000_000_019L;
    private static final ResourceLocation HARM = TheWorldOverHeavenAddon.id("harm");
    private static final ResourceLocation ZOMBIE = ResourceLocation.withDefaultNamespace("zombie");
    private static final ResourceLocation OVERWORLD = ResourceLocation.withDefaultNamespace("overworld");
    private static final TargetRef MARK = new TargetRef(TargetKind.MARK, 7);
    private static final TargetRef DEAD = new TargetRef(TargetKind.DEAD, 13);
    private static final TargetRef STAND = new TargetRef(TargetKind.STAND, 19);
    private static final Operation OPERATION = new Operation(1, TargetMode.CROSSHAIR, 20, -1, -1, false, null, -1);
    private static final TargetDescriptor TARGET = new TargetDescriptor(MARK, 35, Component.translatable("entity.minecraft.zombie"), null);

    private TwohOverwriteWireGameTests() {}

    @GameTest(template = "empty")
    public static void overwriteClientWireAcceptsOnlyBoundedChoices(GameTestHelper helper) {
        roundTrip(helper, OverwriteClientPayloads.Arm.STREAM_CODEC,
                new OverwriteClientPayloads.Arm(NONCE, MARK, OPERATION, -1));
        roundTrip(helper, OverwriteClientPayloads.Arm.STREAM_CODEC,
                new OverwriteClientPayloads.Arm(NONCE, STAND, OPERATION, -1));
        var world = new WorldOrder(3, 1, RuleScope.RADIUS, RuleForm.MAINTAINED, 32);
        var worldTarget = new TargetRef(TargetKind.WORLD, -1);
        roundTrip(helper, OverwriteClientPayloads.Arm.STREAM_CODEC,
                new OverwriteClientPayloads.Arm(NONCE, worldTarget, OPERATION, -1, List.of(), null, world));
        roundTrip(helper, OverwriteClientPayloads.Arm.STREAM_CODEC,
                new OverwriteClientPayloads.Arm(NONCE, TargetRef.NONE, OPERATION, 7, List.of(), null, world));
        var typedWorldOrders = List.of(
                new WorldOrder(1, -1, RuleScope.UNIVERSE, RuleForm.INSCRIBED, 0, Integer.MIN_VALUE),
                new WorldOrder(1, -1, RuleScope.UNIVERSE, RuleForm.INSCRIBED, 0, Integer.MAX_VALUE),
                new WorldOrder(2, 0, RuleScope.UNIVERSE, RuleForm.INSCRIBED, 0),
                new WorldOrder(3, -1, RuleScope.UNIVERSE, RuleForm.INSCRIBED, 0));
        for (var order : typedWorldOrders) {
            roundTrip(helper, OverwriteClientPayloads.Arm.STREAM_CODEC,
                    new OverwriteClientPayloads.Arm(NONCE, worldTarget, OPERATION, -1, List.of(), null, order));
        }
        roundTrip(helper, OverwriteZoneStopPayload.STREAM_CODEC, new OverwriteZoneStopPayload(NONCE, 3_000_000_000L));
        rejects(helper, OverwriteZoneStopPayload.STREAM_CODEC, buf -> {
            writeNonce(buf);
            buf.writeVarLong(0);
        });
        var edit = new ItemEdit("aura", List.of(new EffectChoice(HARM, 1)), 90, false, false, 0, false, false);
        roundTrip(helper, OverwriteClientPayloads.Arm.STREAM_CODEC, new OverwriteClientPayloads.Arm(
                NONCE, new TargetRef(TargetKind.HELD_MAIN, -1), OPERATION, -1, List.of(), edit));
        var result = new ResultRef(FormKind.ITEM, 500);
        var form = new Operation(3, TargetMode.CROSSHAIR_FRONT, 0, 0, 1, true, result, 2);
        roundTrip(helper, OverwriteClientPayloads.Arm.STREAM_CODEC,
                new OverwriteClientPayloads.Arm(NONCE, TargetRef.NONE, form, 7));
        var rows = IntStream.range(1200, 1200 + OverwriteWire.MAX_BATCH_MARKS).boxed().toList();
        roundTrip(helper, OverwriteClientPayloads.Arm.STREAM_CODEC,
                new OverwriteClientPayloads.Arm(NONCE, rows.reversed(), OPERATION, -1));
        roundTrip(helper, OverwriteClientPayloads.MarkForget.STREAM_CODEC,
                new OverwriteClientPayloads.MarkForget(NONCE, DEAD));
        roundTrip(helper, OverwriteClientPayloads.MarkForget.STREAM_CODEC,
                new OverwriteClientPayloads.MarkForget(NONCE, List.of(7)));
        roundTrip(helper, OverwriteClientPayloads.MarkForget.STREAM_CODEC,
                new OverwriteClientPayloads.MarkForget(NONCE, rows));
        roundTrip(helper, OverwriteClientPayloads.Favorite.STREAM_CODEC,
                new OverwriteClientPayloads.Favorite(NONCE, 1250, true));
        roundTrip(helper, OverwriteClientPayloads.Favorite.STREAM_CODEC,
                new OverwriteClientPayloads.Favorite(NONCE, 7, false));
        roundTrip(helper, OverwriteClientPayloads.PresetPick.STREAM_CODEC, new OverwriteClientPayloads.PresetPick(7));
        roundTrip(helper, OverwriteClientPayloads.EndProcess.STREAM_CODEC,
                new OverwriteClientPayloads.EndProcess(3_000_000_000L));
        roundTrip(helper, OverwriteClientPayloads.PageClose.STREAM_CODEC, new OverwriteClientPayloads.PageClose(NONCE));
        roundTrip(helper, OverwriteClientPayloads.Prefs.STREAM_CODEC,
                new OverwriteClientPayloads.Prefs(true, false, false));
        helper.assertTrue(new OverwriteClientPayloads.Prefs(true, false, true).marksEnabled(),
                "Legacy preferences must keep marking enabled by default");

        rejects(helper, OverwriteClientPayloads.PresetPick.STREAM_CODEC, buf -> buf.writeVarInt(8));
        rejects(helper, OverwriteClientPayloads.EndProcess.STREAM_CODEC, buf -> buf.writeVarLong(-1));
        rejects(helper, OverwriteClientPayloads.Favorite.STREAM_CODEC, buf -> {
            writeNonce(buf);
            buf.writeVarInt(-1);
            buf.writeBoolean(true);
        });
        rejects(helper, OverwriteClientPayloads.MarkForget.STREAM_CODEC,
                buf -> writeSingleTarget(buf, new TargetRef(TargetKind.CROSSHAIR, -1)));
        rejects(helper, OverwriteClientPayloads.Arm.STREAM_CODEC, buf -> {
            writeSingleTarget(buf, MARK);
            buf.writeVarInt(1);
            buf.writeVarInt(TargetMode.CROSSHAIR.ordinal());
            buf.writeDouble(Double.NaN);
        });
        for (var codec : List.<StreamCodec<FriendlyByteBuf, ?>>of(
                OverwriteClientPayloads.Arm.STREAM_CODEC, OverwriteClientPayloads.MarkForget.STREAM_CODEC)) {
            rejects(helper, codec, buf -> writeBatchHeader(buf, -1));
            rejects(helper, codec, buf -> writeBatchHeader(buf, 0));
            rejects(helper, codec, buf -> writeBatchHeader(buf, OverwriteWire.MAX_BATCH_MARKS + 1));
        }
        rejects(helper, OverwriteClientPayloads.MarkForget.STREAM_CODEC, buf -> {
            writeBatchHeader(buf, 1);
            buf.writeVarInt(-1);
        });
        rejects(helper, OverwriteClientPayloads.MarkForget.STREAM_CODEC, buf -> {
            writeBatchHeader(buf, 2);
            buf.writeVarInt(7);
            buf.writeVarInt(7);
        });
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void aPressAndItsAnswersKeepWhatTheySay(GameTestHelper helper) {
        var being = new TouchPress.Met(CrosshairKind.ENTITY, new UUID(5, 7), null, null, new Vec3(1.5, 70.25, -3));
        var water = new TouchPress.Met(CrosshairKind.FLUID, null, new BlockPos(4, -60, 9), Direction.UP, new Vec3(4.5, -59.1, 9.5));
        for (var met : Arrays.asList(null, being, water)) {
            roundTrip(helper, OverwriteClientPayloads.Press.STREAM_CODEC, new OverwriteClientPayloads.Press(7, 0, met));
            roundTrip(helper, OverwriteClientPayloads.Press.STREAM_CODEC,
                    new OverwriteClientPayloads.Press(TouchPress.NO_SLOT, 829, met));
            roundTrip(helper, OverwriteClientPayloads.SlotPricesAsk.STREAM_CODEC, new OverwriteClientPayloads.SlotPricesAsk(31, met));
            for (var press : List.of(new TouchPress(true, false, TouchPress.NO_FACTS, null, met), new TouchPress(false, true, 829, null, met),
                    new TouchPress(false, false, 829, 7, met), new TouchPress(false, false, 1, TouchPress.NO_SLOT, met))) {
                var buffer = new FriendlyByteBuf(Unpooled.buffer());
                try {
                    press.write(buffer);
                    // the press reads it, and then the strike
                    helper.assertValueEqual(List.of(TouchPress.read(buffer), TouchPress.read(buffer)), List.of(press, press), "The press");
                } finally {
                    buffer.release();
                }
            }
        }
        helper.assertValueEqual(TouchPress.read(null), TouchPress.PLAIN, "A press that says nothing");
        roundTrip(helper, SlotPricesPayload.STREAM_CODEC, new SlotPricesPayload(829, List.of(new Price(0, On.TARGET, 0),
                new Price(3, On.HIMSELF, SlotPricesPayload.NOT_NOW), new Price(7, On.ELSE, 3_000_000_829L))));
        for (int[] slotAndNumber : new int[][] {{OverwriteWire.PRESET_SLOTS, 0}, {-2, 0}, {0, -1}}) {
            rejects(helper, OverwriteClientPayloads.Press.STREAM_CODEC, buf -> {
                buf.writeVarInt(slotAndNumber[0]);
                buf.writeVarInt(slotAndNumber[1]);
                buf.writeBoolean(false);
            });
        }
        rejects(helper, OverwriteClientPayloads.SlotPricesAsk.STREAM_CODEC, buf -> {
            buf.writeVarInt(-1);
            buf.writeBoolean(false);
        });
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void overwriteServerWireRoundTripsTypedPageAndResults(GameTestHelper helper) {
        var facts = new TargetFacts(new Facts(Target.MOB, true, false, true, Code.OK,
                false, false, Set.of(HARM), Set.of(HARM)), false, true, true, 2.1, true);
        var effects = List.of(new Effect(ResourceLocation.withDefaultNamespace("speed"), 1));
        var indefinite = new StateRow(6, HARM, OPERATION, "Author", 25, false);
        helper.assertTrue(indefinite.expiresGameTime() == 0, "A state without a deadline must default to zero");
        var states = List.of(new StateRow(4, HARM, OPERATION, "Author", 65, true, 7_000_000_321L, null,
                Component.translatable("entity.minecraft.cow")), indefinite);
        var living = new LivingSnapshot(Component.translatable("entity.minecraft.zombie"), ZOMBIE, 10, 20, 2, 3, 0.2, effects,
                "Stand display name", "Owner", states, 11, TheWorldOverHeavenAddon.STAND_ID, List.of(),
                new Relations(new Somebody(new UUID(7, 9), Component.literal("Owner")), null, true), 4.5);
        var legacyLiving = new LivingSnapshot(Component.literal("Self"), ResourceLocation.withDefaultNamespace("player"), 20, 20,
                0, 1, 0.1, List.of(), "Legacy stand name", null, List.of(), 31);
        helper.assertTrue(legacyLiving.standTypeId() == null && "Legacy stand name".equals(legacyLiving.standName()),
                "Legacy living snapshots must preserve the stand name and default the stand type ID to null");
        var mark = new MarkRow(7, 35, 200.25, new Vec3(1, 0, 0), facts, living, OPERATION, true);
        var trace = new MarkRow(8, -1, 0, Vec3.ZERO, facts, living, null, false,
                java.util.Optional.of(OVERWORLD), 60, 420);
        var seal = TheWorldOverHeavenAddon.id("seal_all");
        var standStates = List.of(new StateRow(5, seal, OPERATION, "Author", 75, false, 7_000_001_200L));
        var stand = new StandRow(STAND.row(), 58, TheWorldOverHeavenAddon.STAND_ID,
                Component.translatable("fixture.stand"), Component.literal("Owner"), 2, 4, true, OPERATION, standStates, 7_000_000_600L);
        var retracted = new StandRow(STAND.row(), -1, stand.standId(), stand.standName(), stand.userName(),
                3, stand.maxResolveLevel(), false, null, standStates);
        var dead = new DeadRow(13, Component.literal("Companion"), ZOMBIE, DeadCategory.FOLLOWER, 120, 600, OVERWORLD,
                new BlockPos(5, 13, 29), new DeadSnapshot(15, 20, effects, "Owner", null), 425, Code.OFFLINE, null);
        var erased = new MarkRow(14, -1, 0, Vec3.ZERO, facts, living, null, true,
                java.util.Optional.empty(), 0, -1, true, Code.NO_PERMISSION);
        helper.assertTrue(!mark.erased() && !trace.erased() && "LIVING".equals(mark.kind())
                        && "TRACE".equals(trace.kind()) && "ERASED".equals(erased.kind()),
                "Missing bodies must distinguish an erasure from a trace");
        var registered = List.of(
                new RegisteredRow(24, living.name(), ZOMBIE, RegistrationState.ALIVE, false),
                new RegisteredRow(25, dead.name(), dead.type(), RegistrationState.FALLEN, false, dead.row()),
                new RegisteredRow(26, erased.snapshot().name(), ZOMBIE, RegistrationState.ERASED, false));
        var vessel = new RestorableRow(16, Component.translatable("block.minecraft.stone"),
                ResourceLocation.withDefaultNamespace("falling_block"), OVERWORLD, new BlockPos(6, 13, 29),
                3_000_000_001L, Code.OK);
        helper.assertValueEqual(vessel.target(), new TargetRef(TargetKind.DEAD, 16), "Vessel session target");
        roundTrip(helper, PositionEchoPayloads.Request.STREAM_CODEC,
                PositionEchoPayloads.Request.restore(NONCE, 1, new TargetRef(TargetKind.MARK, erased.row()), -1));
        roundTrip(helper, PositionEchoPayloads.Request.STREAM_CODEC,
                PositionEchoPayloads.Request.restore(NONCE, 2, vessel.target(), -1));
        var aura = new Grant(List.of(new EffectChoice(HARM, 2)), 600, 321);
        var props = new ItemProps(aura, null, 23, 125, 125, true, 600, true, List.of("fuel"), 608);
        var item = new ItemSnapshot(Component.translatable("item.minecraft.iron_sword"), ResourceLocation.withDefaultNamespace("iron_sword"), 1, 2, 250,
                "common", List.of(new Enchantment(ResourceLocation.withDefaultNamespace("sharpness"), 20)), 200,
                null, props, new ItemPicture(new byte[] {1, 0, 7}));
        var block = ResourceLocation.withDefaultNamespace("stone");
        var crosshair = new CrosshairRow(CrosshairKind.BLOCK, Component.translatable("block.minecraft.stone"), new BlockPos(8, 9, 10), -1, 1.5, 2, true,
                new TargetFacts(new Facts(Target.BLOCK)), new ObjectSnapshot(block, 1.5, 6, 42, false, states, null),
                OPERATION);
        var authored = List.of(new AuthoredState(1, HARM, Component.translatable("entity.minecraft.zombie"),
                GlobalPos.of(Level.NETHER, new BlockPos(-70, 11, 129)), true),
                new AuthoredState(2, HARM, Component.literal("Carried"), null, false));
        var processes = List.of(new Process(2, HARM, 30, 41));
        var presets = List.of(
                new Preset(7, OPERATION, new WorldOrder(3, -1, RuleScope.REALM, RuleForm.INSCRIBED, 0), null),
                new Preset(5, OPERATION, new WorldOrder(1, -1, RuleScope.UNIVERSE, RuleForm.INSCRIBED, 0,
                        Integer.MIN_VALUE), null),
                new Preset(6, OPERATION, new WorldOrder(2, 0, RuleScope.UNIVERSE, RuleForm.INSCRIBED, 0), null));
        var self = new SelfRow(new TargetFacts(new Facts(Target.SELF)), legacyLiving, null);
        var zones = List.of(
                new WorldZone(9, 0, 1, RuleScope.RADIUS, BlockPos.ZERO, 16, "Author", RuleForm.MAINTAINED),
                new WorldZone(10, 1, -1, RuleScope.UNIVERSE, null, 0, "Author", RuleForm.INSCRIBED, Integer.MAX_VALUE),
                new WorldZone(11, 2, 0, RuleScope.UNIVERSE, null, 0, "Author", RuleForm.INSCRIBED));
        var availability = List.of(
                new WorldRuleAvailability(0, RuleScope.REALM, RuleForm.MAINTAINED, Code.OK),
                new WorldRuleAvailability(1, RuleScope.UNIVERSE, RuleForm.INSCRIBED, Code.OK, Integer.MIN_VALUE),
                new WorldRuleAvailability(2, RuleScope.UNIVERSE, RuleForm.INSCRIBED, Code.NO_PERMISSION, 0));
        var world = new WorldView(zones, availability, 4, List.of(new ZoneRestore(5, 15, Code.OK, true, null),
                        new ZoneRestore(6, 0, Code.OK, false, OVERWORLD)),
                List.of(new WorldEffect(new WorldEffects.Key("jojo_ripples", "time_stop"), "time_stop", "Fixture",
                        new WorldEffects.Magnitude(1.25, "multiplier"), true, true, new WorldEffects.Bounds(0.25, 2))),
                2, new PricingSettings(0.25, 1.4), List.of(Component.literal("Fixture Stopped Time")), CATALOG_REVISION);

        roundTrip(helper, OverwritePagePayload.STREAM_CODEC,
                new OverwritePagePayload(NONCE, 829, OVERWORLD, STAND, List.of(mark.stillHeld(Code.OK), mark, trace, erased),
                        List.of(dead), crosshair, true, self, item, null, world, authored, processes, presets, OPERATION,
                        Long.MAX_VALUE, List.of(stand.stillHeld(), stand), true, registered, List.of(vessel)));
        roundTrip(helper, OverwritePageUpdatePayload.STREAM_CODEC,
                new OverwritePageUpdatePayload(NONCE, List.of(mark.stillHeld(Code.OUT_OF_REACH), mark, trace, erased), List.of(12),
                        List.of(dead), List.of(15), new CrosshairStatus(3.5, false, OPERATION, states), true, self, null, item,
                        world, authored, processes, presets, null, 500, List.of(retracted.stillHeld(), retracted), List.of(18),
                        3_000_000_829L, false, registered, List.of(27), List.of(vessel), List.of(17)));
        roundTrip(helper, OverwriteArmedPayload.STREAM_CODEC,
                new OverwriteArmedPayload(OPERATION, -1, 125,
                        List.of(new ArmSkip(new TargetRef(TargetKind.MARK, 1400), Code.WRONG_TARGET)), 7, presets));
        roundTrip(helper, OverwriteChargeV2Payload.STREAM_CODEC,
                new OverwriteChargeV2Payload(ChargePhase.START, true, List.of(new ChargeEntry(1, 125, TARGET)),
                        125, 55, 0, true, List.of(new ChargeSkip(TARGET, Code.OUT_OF_REACH, 3.5)), List.of()));
        roundTrip(helper, OverwriteChargeV2Payload.STREAM_CODEC,
                new OverwriteChargeV2Payload(ChargePhase.END, true, List.of(new ChargeEntry(1, 125, TARGET)),
                        125, 55, 120, true, List.of(), List.of(new ChargeResult(TARGET, ResultCode.OUT_OF_REACH, 3.5),
                                new ChargeResult(TARGET, ResultCode.CLAMPED, (double) Integer.MIN_VALUE))));
        roundTrip(helper, OverwritesPayload.STREAM_CODEC,
                new OverwritesPayload(List.of(new StateOnSelf(HARM, "move", "Author"))));
        roundTrip(helper, WorldZonesPayload.STREAM_CODEC, new WorldZonesPayload(zones));
        var markReset = new TouchMarksV2Payload(IntStream.range(0, OverwriteWire.MAX_MARKS)
                .mapToObj(id -> new TouchMarksV2Payload.Mark(id, id % 2 == 0, id % 3 == 0)).toList());
        helper.assertTrue(markReset.reset() && markReset.marksEnabled(),
                "The existing touch-mark constructor must default to a reset with marks enabled");
        roundTrip(helper, TouchMarksV2Payload.STREAM_CODEC, markReset);
        roundTrip(helper, TouchMarksV2Payload.STREAM_CODEC,
                new TouchMarksV2Payload(List.of(new TouchMarksV2Payload.Mark(35, true, false)),
                        List.of(19, 22), false, false));
        roundTrip(helper, FormKindsPayload.STREAM_CODEC, new FormKindsPayload(Set.of(HARM), Set.of(), Set.of(ZOMBIE),
                Set.of(ResourceLocation.withDefaultNamespace("giant"), ResourceLocation.withDefaultNamespace("cow")), Set.of(HARM)));
        roundTrip(helper, ScarcityPayload.STREAM_CODEC,
                new ScarcityPayload(List.of(1.3), List.of(1.0, 30.0), List.of(), List.of(20.0)));
        roundTrip(helper, OverwriteDefsPayload.STREAM_CODEC, definitions(helper, block));

        rejects(helper, TouchMarksV2Payload.STREAM_CODEC, buf -> buf.writeVarInt(OverwriteWire.MAX_MARKS + 1));
        rejects(helper, TouchMarksV2Payload.STREAM_CODEC, buf -> {
            buf.writeVarInt(0);
            buf.writeVarInt(OverwriteWire.MAX_MARKS + 1);
        });
        rejects(helper, OverwriteArmedPayload.STREAM_CODEC, buf -> {
            buf.writeBoolean(false);
            buf.writeVarInt(-1);
            buf.writeVarLong(0);
            buf.writeVarInt(OverwriteWire.MAX_BATCH_MARKS + 1);
        });
        rejects(helper, ScarcityPayload.STREAM_CODEC, buf -> buf.writeVarInt(-1));
        rejects(helper, OverwriteDefsPayload.STREAM_CODEC, buf -> {
            buf.writeVarInt(0);
            buf.writeVarInt(OverwriteWire.MAX_WORLD_RULES + 1);
        });
        rejects(helper, OverwriteChargeV2Payload.STREAM_CODEC, buf -> buf.writeVarInt(3));
        rejects(helper, OverwriteChargeV2Payload.STREAM_CODEC, buf -> {
            buf.writeVarInt(ChargePhase.START.ordinal());
            buf.writeBoolean(true);
            buf.writeVarInt(OverwriteWire.MAX_ASSIGNMENTS + 1);
        });
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void overwriteEffectsWireBoundsPerTargetMetadataAndDirection(GameTestHelper helper) {
        var revive = TheWorldOverHeavenAddon.id("revive");
        var attribute = TheWorldOverHeavenAddon.id("attr_set");
        var reviveTarget = new TargetDescriptor(DEAD, 49, Component.literal("Companion"), null);
        var otherMark = new TargetDescriptor(new TargetRef(TargetKind.MARK, 8), 52,
                Component.translatable("entity.minecraft.husk"), null);
        roundTrip(helper, OverwriteFxPayload.STREAM_CODEC,
                new OverwriteFxPayload(FxKind.SUCCESS, "living", 47, List.of(TARGET, reviveTarget, otherMark), 0.5,
                        new ResultRef(FormKind.ENTITY, 120), true, new Vec3(0, 1, 0),
                        List.of(new OperationFx(0, attribute, AttributeDelta.DECREASE, List.of()),
                                new OperationFx(1, revive, AttributeDelta.NONE, List.of(87, 89)),
                                new OperationFx(2, attribute, AttributeDelta.INCREASE, List.of()))));
        roundTrip(helper, OverwriteFxPayload.STREAM_CODEC,
                new OverwriteFxPayload(FxKind.CHARGE_START, "living", 47, List.of(TARGET), 1.0, null, false,
                        Vec3.ZERO, List.of(), 73, 4_294_967_318L, OverwriteFxPayload.Pose.WORLD));
        roundTrip(helper, AuraArmorPayload.STREAM_CODEC, new AuraArmorPayload(47, false, 2.5F));
        roundTrip(helper, AuraArmorPayload.STREAM_CODEC, new AuraArmorPayload(47, true, 3.5F, new Vec3(0, 0, -1)));

        rejects(helper, OverwriteFxPayload.STREAM_CODEC, buf -> {
            writeEmptyFxHeader(buf);
            buf.writeVarInt(OverwriteWire.MAX_ASSIGNMENTS + 1);
        });
        rejects(helper, OverwriteFxPayload.STREAM_CODEC, buf -> {
            writeEmptyFxHeader(buf);
            buf.writeVarInt(1);
            buf.writeVarInt(0);
            buf.writeUtf(revive.toString());
            buf.writeVarInt(AttributeDelta.NONE.ordinal());
            buf.writeVarInt(OverwriteFxPayload.MAX_RETURNING_DROPS + 1);
        });
        rejects(helper, OverwriteFxPayload.STREAM_CODEC, buf -> {
            writeEmptyFxHeader(buf);
            buf.writeVarInt(1);
            buf.writeVarInt(0);
            buf.writeUtf(attribute.toString());
            buf.writeVarInt(AttributeDelta.values().length);
        });
        rejects(helper, OverwriteFxPayload.STREAM_CODEC, buf -> {
            writeEmptyFxHeader(buf);
            buf.writeVarInt(1);
            buf.writeVarInt(0);
            buf.writeUtf(attribute.toString());
            buf.writeVarInt(AttributeDelta.INCREASE.ordinal());
            buf.writeVarInt(0);
            buf.writeVarInt(0);
            buf.writeVarLong(0);
            buf.writeVarInt(OverwriteFxPayload.Pose.NONE.ordinal());
        });
        rejects(helper, AuraArmorPayload.STREAM_CODEC, buf -> {
            buf.writeVarInt(47);
            buf.writeBoolean(true);
            buf.writeFloat(3.5F);
            buf.writeBoolean(true);
            buf.writeDouble(Double.NaN);
        });
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void overwriteLegacyHooksKeepReceivingMarksAndCharges(GameTestHelper helper) {
        class LegacyHooks implements TwohClientHooks {
            TouchMarksPayload marks;
            OverwriteChargePayload charge;

            @Override
            public void touchMarks(TouchMarksPayload payload) {
                marks = payload;
            }

            @Override
            public void overwriteCharge(OverwriteChargePayload payload) {
                charge = payload;
            }
        }
        var hooks = new LegacyHooks();
        hooks.touchMarks(new TouchMarksV2Payload(IntStream.range(0, OverwriteWire.MAX_MARKS)
                .mapToObj(id -> new TouchMarksV2Payload.Mark(id, false, false)).toList()));
        helper.assertTrue(hooks.marks != null && hooks.marks.entityIds().length == OverwriteWire.MAX_MARKS
                && hooks.marks.expiryGameTimes()[0] == Long.MAX_VALUE, "Legacy marks lost rows or became timed");

        hooks.touchMarks(new TouchMarksV2Payload(List.of(new TouchMarksV2Payload.Mark(1000, false, false)),
                List.of(0), false, false));
        var merged = hooks.marks.entityIds();
        helper.assertTrue(merged.length == OverwriteWire.MAX_MARKS && IntStream.of(merged).noneMatch(id -> id == 0)
                && IntStream.of(merged).anyMatch(id -> id == 1) && IntStream.of(merged).anyMatch(id -> id == 1000),
                "Legacy marks did not merge a delta while marks were disabled");
        hooks.touchMarks(new TouchMarksV2Payload(List.of(), List.of(), true, false));
        helper.assertTrue(hooks.marks.entityIds().length == 0, "Legacy marks survived a reset");

        hooks.overwriteCharge(new OverwriteChargeV2Payload(ChargePhase.END, false,
                List.of(new ChargeEntry(1, 125, TARGET)), 125, 55, 120, true, List.of(), List.of()));
        helper.assertTrue(hooks.charge != null && hooks.charge.end() && hooks.charge.cost() == 125
                && hooks.charge.targetIds().length == 1 && hooks.charge.targetIds()[0] == 35,
                "Legacy charge lost the phase, cost, or target");
        helper.succeed();
    }

    private static void writeNonce(FriendlyByteBuf buf) {
        buf.writeLong(NONCE.high());
        buf.writeLong(NONCE.low());
    }

    private static void writeSingleTarget(FriendlyByteBuf buf, TargetRef target) {
        writeNonce(buf);
        buf.writeBoolean(false);
        buf.writeVarInt(target.kind().ordinal());
        buf.writeVarInt(target.row());
    }

    private static void writeBatchHeader(FriendlyByteBuf buf, int count) {
        writeNonce(buf);
        buf.writeBoolean(true);
        buf.writeVarInt(count);
    }

    private static void writeEmptyFxHeader(FriendlyByteBuf buf) {
        buf.writeVarInt(FxKind.SUCCESS.ordinal());
        buf.writeUtf("living");
        buf.writeVarInt(47);
        buf.writeVarInt(0);
        buf.writeDouble(0.5);
        buf.writeBoolean(false);
        buf.writeBoolean(false);
        buf.writeDouble(0);
        buf.writeDouble(1);
        buf.writeDouble(0);
    }

    private static OverwriteDefsPayload definitions(GameTestHelper helper, ResourceLocation block) {
        var catalogue = OverwriteDefinitions.current();
        var harm = catalogue.operation(HARM);
        var revive = catalogue.operation(TheWorldOverHeavenAddon.id("revive"));
        helper.assertTrue(harm != null && harm.batch(), "The active harm definition must permit batch overwrite");
        helper.assertTrue(revive != null && !revive.batch(), "The active revive definition must default to single target");
        var rule = new WorldRuleDefinition(HARM, "world", List.of("deny"), List.of(RuleScope.REALM),
                List.of(RuleForm.INSCRIBED), 8);
        var universe = List.of(RuleScope.UNIVERSE);
        var inscribed = List.of(RuleForm.INSCRIBED);
        var integerRule = new WorldRuleDefinition(TheWorldOverHeavenAddon.id("example_limit"), "misc", List.of(),
                universe, inscribed, 15, "gamerule.exampleLimit", "gamerule.exampleLimit.description",
                "gamerule.category.misc", "example_mod", "Example Mod", "exampleLimit", InputKind.INTEGER,
                new IntegerBounds(Integer.MIN_VALUE + 1, Integer.MAX_VALUE), Integer.MIN_VALUE);
        var booleanRule = new WorldRuleDefinition(TheWorldOverHeavenAddon.id("example_switch"), "misc",
                List.of("false", "true"), universe, inscribed, 15, "gamerule.exampleSwitch",
                "gamerule.exampleSwitch.description", "gamerule.category.misc", null, null, "exampleSwitch",
                InputKind.BOOLEAN, null, 0);
        var longId = TheWorldOverHeavenAddon.id("f".repeat(512 - TheWorldOverHeavenAddon.MOD_ID.length() - 1));
        var fixedRule = new WorldRuleDefinition(longId, "f".repeat(512), List.of(), universe, inscribed, 15);
        var itemEffect = new EffectRule(HARM, 3, 9);
        var prices = List.of(new PriceDefinition(HARM, rotp.addons.twoh.worldrules.WorldRuleDefinition.Handler.DENY, 80));
        return new OverwriteDefsPayload(List.of(harm, revive), List.of(rule, integerRule, booleanRule, fixedRule),
                Rules.DEFAULT, prices,
                new ItemRules(List.of(itemEffect), List.of(itemEffect), 600, 3, 4.0, 10), CATALOG_REVISION);
    }

    private static <T> void roundTrip(GameTestHelper helper, StreamCodec<FriendlyByteBuf, T> codec, T model) {
        var buffer = new FriendlyByteBuf(Unpooled.buffer());
        try {
            codec.encode(buffer, model);
            T decoded = codec.decode(buffer);
            helper.assertTrue(model.equals(decoded), "Different wire model after round trip: " + model);
            helper.assertTrue(!buffer.isReadable(), "Unread bytes after round trip: " + model);
        }
        finally {
            buffer.release();
        }
    }

    private static void rejects(GameTestHelper helper, StreamCodec<FriendlyByteBuf, ?> codec,
            Consumer<FriendlyByteBuf> writeInvalid) {
        var buffer = new FriendlyByteBuf(Unpooled.buffer());
        try {
            writeInvalid.accept(buffer);
            codec.decode(buffer);
            helper.fail("Invalid overwrite packet was decoded");
        }
        catch (IllegalArgumentException | DecoderException expected) {
            // Bounds and shape errors are rejected before request dispatch.
        }
        finally {
            buffer.release();
        }
    }
}
