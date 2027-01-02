package rotp.addons.twoh;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.Set;
import java.util.function.Consumer;

import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestInfo;
import net.minecraft.gametest.framework.GameTestListener;
import net.minecraft.gametest.framework.GameTestRunner;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.ServerboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.network.protocol.game.ClientboundStopSoundPacket;
import net.minecraft.network.protocol.game.ClientboundSystemChatPacket;
import net.minecraft.network.protocol.game.ServerboundClientCommandPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.damagesource.DamageContainer;
import net.neoforged.neoforge.event.entity.EntityTravelToDimensionEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.GameTestHooks;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import rotp.addons.twoh.net.OverwriteArmedPayload;
import rotp.addons.twoh.net.OverwriteChargeV2Payload;
import rotp.addons.twoh.net.OverwriteClientPayloads.Arm;
import rotp.addons.twoh.net.OverwriteClientPayloads.PageClose;
import rotp.addons.twoh.net.OverwriteClientPayloads.PresetPick;
import rotp.addons.twoh.net.OverwriteClientPayloads.SlotPricesAsk;
import rotp.addons.twoh.net.OverwriteFxPayload;
import rotp.addons.twoh.net.OverwriteListPayload;
import rotp.addons.twoh.net.OverwritePagePayload;
import rotp.addons.twoh.net.OverwritePageUpdatePayload;
import rotp.addons.twoh.net.OverwriteQuotes;
import rotp.addons.twoh.net.OverwriteWire.ChargePhase;
import rotp.addons.twoh.net.OverwriteWire.ChargeResult;
import rotp.addons.twoh.net.OverwriteWire.FxKind;
import rotp.addons.twoh.net.OverwriteWire.Operation;
import rotp.addons.twoh.net.OverwriteWire.ResultCode;
import rotp.addons.twoh.net.OverwriteWire.RuleForm;
import rotp.addons.twoh.net.OverwriteWire.RuleScope;
import rotp.addons.twoh.net.OverwriteWire.SessionNonce;
import rotp.addons.twoh.net.OverwriteWire.TargetKind;
import rotp.addons.twoh.net.OverwriteWire.TargetMode;
import rotp.addons.twoh.net.OverwriteWire.TargetRef;
import rotp.addons.twoh.net.OverwriteWire.WorldOrder;
import rotp.addons.twoh.net.OverwriteWire.WorldRuleDefinition;
import rotp.addons.twoh.net.PressUnderWay;
import rotp.addons.twoh.net.SelfOverwritePayload;
import rotp.addons.twoh.net.SlotPricesPayload;
import rotp.addons.twoh.net.TouchMarksV2Payload;
import rotp.addons.twoh.net.TouchPress;
import rotp.addons.twoh.net.TwohClientHooks;
import rotp.addons.twoh.overwrite.ExternalLedger;
import rotp.addons.twoh.overwrite.IndividualTimeOverwrite;
import rotp.addons.twoh.overwrite.OverwriteAvailability.Code;
import rotp.addons.twoh.overwrite.OverwriteMarks;
import rotp.addons.twoh.overwrite.OverwriteStates;
import rotp.addons.twoh.overwrite.area.AreaPicturePayload;
import rotp.addons.twoh.overwrite.area.AreaPreviewPayload;
import rotp.addons.twoh.overwrite.limits.TwohCorpseLimits;
import rotp.addons.twoh.realm.RealmArrivalFixtures;
import rotp.addons.twoh.realm.RealmService;
import rotp.addons.twoh.selfoverwrite.SelfOverwriteAct;
import rotp.addons.twoh.time.TwohTimeImmunity;
import rotp.addons.twoh.timeflow.TimeFlowPayloads;
import rotp.addons.twoh.timeflow.TimeFlowSpec;
import rotp.addons.twoh.timeflow.TimeFlowSpec.Thought;
import rotp.addons.twoh.timeflow.TwohTimeFlow;
import rotp.addons.twoh.worldrules.TwohWorldRules;
import rotp.addons.twoh.worldrules.WorldRuleDefinition.Scope;
import rotp.addons.twoh.worldrules.WorldRuleGameRuleIndex;
import rotp.addons.twoh.worldrules.WorldRuleViews;
import rotp.addons.twoh.worldrules.WorldRuleZone;
import rotp.core.api.overwrite.ApplyContext;
import rotp.core.api.overwrite.OperationSchema;
import rotp.core.api.overwrite.OperationSchema.Intent;
import rotp.core.api.overwrite.OverwriteProvider;
import rotp.core.api.overwrite.OverwriteProviders;
import rotp.core.api.overwrite.PriceTerms;
import rotp.core.api.overwrite.Receipt;
import rotp.core.api.overwrite.Refusal;
import rotp.core.api.overwrite.RestoreContext;
import rotp.core.api.overwrite.RestoreOutcome;
import rotp.core.api.overwrite.SubjectRef;
import rotp.core.api.overwrite.WritePlan;
import rotp.core.api.overwrite.WriteRequest;
import rotp.core.api.time.EntityTimeRates;
import rotp.core.api.time.TimeFlowFields;
import rotp.core.impl.stands.theworld.TheWorldBarrageAbility.TheWorldBarrage;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.init.ModStatusEffects;
import rotp.core.network.c2s.ClAbilityInputPacket;
import rotp.core.network.s2c.PlayVoiceLinePacket;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.ability.input.AbilityInput;
import rotp.core.powersystem.ability.input.ActionInputBuffer.BufferingState;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.subsystems.target.ActionTarget;
import rotp.core.subsystems.timestop.TimeStopState;

/** One press of Write, on the page or with X: he speaks, and the world changes as his line ends. */
@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
@EventBusSubscriber(modid = TheWorldOverHeavenAddon.MOD_ID, bus = EventBusSubscriber.Bus.MOD)
public final class TwohOnePressGameTests {
    private static final String BATCH = "twoh_one_press";
    private static final String OWNER = "rotp_twoh_gametest";
    private static final ResourceLocation HANDLER = ResourceLocation.fromNamespaceAndPath(OWNER, "ground");
    private static final ResourceLocation GROUND = HANDLER.withSuffix("_sight");
    private static final TwohOverwriteOrder GROUND_ORDER = new TwohOverwriteOrder(GROUND, TargetMode.WORLD, 0, "", "", false, null);
    private static final TargetRef HERE = new TargetRef(TargetKind.WORLD, -1);
    private static final Operation WORLD = new Operation(-1, TargetMode.WORLD, 0, -1, -1, false, null, -1);
    static final TargetRef HIMSELF = new TargetRef(TargetKind.SELF, -1);
    static final TwohOverwriteOrder HEAL = new TwohOverwriteOrder(TheWorldOverHeavenAddon.id("heal"),
            TargetMode.SELF, 20, "", "normal", false, null);
    static final TwohOverwriteOrder HEAL_ANOTHER = new TwohOverwriteOrder(HEAL.id(), TargetMode.CROSSHAIR, 20, "", "normal",
            false, null);
    private static final String STUNNED = "jojo.message.action_condition.stun";
    static final long SOULS = 50_000_000;
    // The recorded lines: 06 lasts 2.02 s, 04 lasts 2.85 s.
    static final int AREA_TICKS = 41;
    private static final int WIDE_TICKS = 57;

    private TwohOnePressGameTests() {}

    @SubscribeEvent
    public static void registerFixture(FMLCommonSetupEvent event) {
        // Only the TWOH GameTest run installs the matching datapack.
        if (GameTestHooks.isGametestServer() && Arrays.asList(System.getProperty(
                "neoforge.enabledGameTestNamespaces", "").split(",")).contains(TheWorldOverHeavenAddon.MOD_ID)) {
            event.enqueueWork(() -> OverwriteProviders.register(OWNER, HANDLER, new Ground()));
        }
    }

    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 200)
    public static void oneWriteOnThePageWritesARuleWhenHisLineEnds(GameTestHelper helper) {
        var scene = new Scene(helper);
        var order = scene.area(16);
        long price = scene.price(order);
        scene.write(order);
        var start = scene.started(AREA_TICKS);
        var name = WorldRuleViews.definitions().get(order.ruleIndex()).nameKey();
        helper.assertTrue(start.cost() == price && start.entries().getFirst().target().name()
                .equals(Component.translatable(name)), "The charge must name the rule and its price: " + start);
        scene.spoke("overwrite_release");
        var pictures = scene.pictures(FxKind.CHARGE_START);
        helper.assertTrue(pictures.size() == 1 && pictures.getFirst().totalTicks() == AREA_TICKS
                        && pictures.getFirst().startGameTime() == helper.getLevel().getGameTime()
                        && pictures.getFirst().pose() == OverwriteFxPayload.Pose.WORLD,
                "Those who watch must see one charge of the same length, and his pose: " + pictures);
        scene.unwritten("The press must only start the charge");
        helper.runAfterDelay(AREA_TICKS, () -> scene.unwritten("The world changed before his line ended"));
        helper.runAfterDelay(AREA_TICKS + 1, () -> {
            helper.assertTrue(scene.rules().size() == 1 && scene.souls() == SOULS - price,
                    "The rule was not written and paid as his line ended: " + scene.charges);
            scene.ended(ResultCode.SUCCESS);
            scene.spoke("overwrite_release");
            var written = scene.pictures(FxKind.SUCCESS);
            helper.assertTrue(written.size() == 1 && written.getFirst().pose() == OverwriteFxPayload.Pose.WORLD,
                    "His pose must end with the write: " + written);
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "twoh_one_press_universe", timeoutTicks = 200)
    public static void aWiderScopeTakesTheLongerLine(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        var mobLoot = server.getGameRules().getRule(GameRules.RULE_DOMOBLOOT);
        boolean original = mobLoot.get();
        mobLoot.set(true, server);
        var scene = new Scene(helper);
        helper.testInfo.addListener(after(() -> mobLoot.set(original, server)));
        var order = scene.rule(WorldRuleGameRuleIndex.id("doMobLoot"), 0, RuleScope.UNIVERSE, RuleForm.INSCRIBED, 0);
        long price = scene.price(order);
        scene.write(order);
        scene.started(WIDE_TICKS);
        scene.spoke("overwrite_charge");
        helper.runAfterDelay(WIDE_TICKS, () -> helper.assertTrue(mobLoot.get() && scene.souls() == SOULS,
                "The universe changed before his line ended"));
        helper.runAfterDelay(WIDE_TICKS + 1, () -> {
            helper.assertTrue(!mobLoot.get() && scene.rules().size() == 1 && scene.souls() == SOULS - price,
                    "The universe rule was not written and paid as his line ended: " + scene.charges);
            scene.spoke("overwrite_charge");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 200)
    public static void d5OneWriteOnThePageWritesATimeFlow(GameTestHelper helper) {
        var scene = new Scene(helper);
        var cow = helper.spawn(EntityType.COW, new BlockPos(2, 1, 2));
        var spec = flow();
        var quote = TwohTimeFlow.quote(scene.player, TwohTimeFlow.select(scene.player, spec));
        helper.assertTrue(quote.code() == Code.OK && quote.souls() > 0, "The fixture time flow is not writable");
        // The world is no target: he may look at the sky.
        scene.player.setXRot(-90);
        scene.write(spec);
        helper.assertTrue(scene.started(AREA_TICKS).cost() == quote.souls(), "The charge must name the price");
        scene.spoke("overwrite_release");
        scene.unwritten("The press must only start the charge");
        helper.runAfterDelay(AREA_TICKS + 1, () -> {
            var rows = TwohTimeFlow.rows(scene.player);
            helper.assertTrue(rows.size() == 1 && rows.getFirst().spec().equals(spec)
                            && TimeFlowFields.entityRate(cow) == spec.multiplier() && scene.souls() == SOULS - quote.souls(),
                    "The time flow was not written and paid as his line ended: " + rows + " " + scene.charges);
            cow.discard();
            scene.ended(ResultCode.SUCCESS);
            scene.spoke("overwrite_release");
            scene.pressX();
            scene.started(AREA_TICKS);
            helper.succeed();
        });
    }

    /** Stopped before their end: the tests beside this one keep their time. */
    @GameTest(template = "empty", batch = BATCH)
    public static void aWiderTimeFlowTakesTheLongerLine(GameTestHelper helper) {
        for (var scope : List.of(Scope.DIMENSION, Scope.UNIVERSE)) {
            var scene = new Scene(helper);
            scene.write(new TimeFlowSpec(scope, 0, 2.5F, Thought.DISABLED, Map.of(), Map.of()));
            scene.started(WIDE_TICKS);
            scene.spoke("overwrite_charge");
            scene.pressX();
            scene.ended(ResultCode.CANCELLED);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 200)
    public static void oneWriteOnThePageWritesAnAddOnsAreaWhereHePressed(GameTestHelper helper) {
        var scene = new Scene(helper);
        var pressed = scene.player.blockPosition();
        long price = scene.writeGround();
        helper.assertTrue(scene.started(AREA_TICKS).cost() == price && price > 0, "The charge must name the price");
        scene.spoke("overwrite_release");
        scene.unwritten("The press must only start the charge");
        helper.runAfterDelay(20, () -> scene.player.setPos(scene.player.position().add(6, 0, 0)));
        helper.runAfterDelay(AREA_TICKS + 1, () -> {
            helper.assertTrue(scene.ground() != null && pressed.equals(scene.ground()) && scene.souls() == SOULS - price,
                    "Walking lost the area write or moved it: " + scene.ground() + " " + scene.charges);
            scene.ended(ResultCode.SUCCESS);
            scene.spoke("overwrite_release");
            helper.succeed();
        });
    }

    /** What an area write reaches can change while he speaks; the write is still the one he chose. */
    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 200)
    public static void anAreaIsWrittenWithThoseWhoAreInItAtTheEnd(GameTestHelper helper) {
        var scene = new Scene(helper);
        long price = scene.writeGround();
        scene.started(AREA_TICKS);
        helper.runAfterDelay(20, () -> ground(scene.player).putInt("others", 2));
        helper.runAfterDelay(AREA_TICKS + 1, () -> {
            helper.assertTrue(scene.ground() != null && scene.souls() == SOULS - price,
                    "Somebody who came into the area stopped the write: " + scene.charges);
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 300)
    public static void oneTapOfXWritesTheChosenSlot(GameTestHelper helper) {
        var scene = new Scene(helper);
        var order = scene.area(16);
        long price = scene.price(order);
        scene.keep(order, 2);
        scene.send(new PresetPick(2));
        scene.send(new PageClose(scene.nonce));
        scene.unwritten("Choosing a slot must not write");
        scene.pressX();
        scene.started(AREA_TICKS);
        scene.spoke("overwrite_release");
        helper.runAfterDelay(AREA_TICKS + 1, () -> {
            helper.assertTrue(scene.rules().size() == 1 && scene.souls() == SOULS - price
                            && TwohOverwriteOrder.selectedSlot(scene.player) == 2,
                    "One tap must write the chosen slot and leave it chosen: " + scene.charges);
            scene.ended(ResultCode.SUCCESS);
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 200)
    public static void oneTapOfXWritesAnAddOnsAreaFromItsSlot(GameTestHelper helper) {
        var scene = new Scene(helper);
        scene.keepGround(2);
        scene.send(new PresetPick(2));
        scene.send(new PageClose(scene.nonce));
        scene.unwritten("Choosing a slot must not write");
        var pressed = scene.player.blockPosition();
        scene.pressX();
        long price = scene.started(AREA_TICKS).cost();
        scene.spoke("overwrite_release");
        helper.runAfterDelay(20, () -> scene.player.setPos(scene.player.position().add(6, 0, 0)));
        helper.runAfterDelay(AREA_TICKS + 1, () -> {
            helper.assertTrue(price > 0 && pressed.equals(scene.ground()) && scene.souls() == SOULS - price
                            && TwohOverwriteOrder.selectedSlot(scene.player) == 2,
                    "One tap must write the area where he pressed and leave the slot chosen: " + scene.ground() + " " + scene.charges);
            scene.ended(ResultCode.SUCCESS);
            helper.succeed();
        });
    }

    /** What an add-on's area costs goes by the place and by who is there. */
    @GameTest(template = "empty", batch = BATCH)
    public static void theStripTellsWhatAnAddOnsAreaCosts(GameTestHelper helper) {
        var scene = new Scene(helper);
        scene.keepGround(3);
        long told = scene.slotPrice(3);
        ground(scene.player).putBoolean("refuse", true);
        helper.assertValueEqual(scene.slotPrice(3), SlotPricesPayload.NOT_NOW, "The price of an area that cannot be written here");
        ground(scene.player).remove("refuse");
        scene.send(new PresetPick(3));
        scene.pressX();
        helper.assertTrue(told > 0 && scene.started(AREA_TICKS).cost() == told, "He was told " + told + ": " + scene.charges);
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void openingTheStripCallsHisStand(GameTestHelper helper) {
        var scene = new Scene(helper);
        scene.send(new PageClose(scene.nonce));
        scene.power.getPowerType().forceUnsummon(scene.player, scene.power);
        scene.openStrip();
        helper.assertTrue(scene.power.isSummoned() && scene.actionBar.isEmpty(),
                "His Stand did not come, or he was told something: " + scene.actionBar);
        helper.succeed();
    }

    /** The price beside his souls is the one the next tap of X takes. */
    @GameTest(template = "empty", batch = BATCH)
    public static void theChosenAreasPriceFollowsHim(GameTestHelper helper) {
        var scene = new Scene(helper);
        ground(scene.player).putBoolean("refuse", true);
        scene.keepGround(2);
        scene.send(new PresetPick(2));
        helper.assertTrue(scene.armed.getLast().total() <= 0, "The fixture area costs something where it cannot be: " + scene.armed);
        scene.armed.clear();
        ground(scene.player).remove("refuse");
        scene.tick();
        helper.assertTrue(scene.armed.size() == 1, "The area can be written here and its price was not told: " + scene.armed);
        long told = scene.armed.getFirst().total();
        scene.tick();
        helper.assertTrue(scene.armed.size() == 1, "The same price was told again: " + scene.armed);
        scene.pressX();
        helper.assertTrue(told > 0 && scene.started(AREA_TICKS).cost() == told, "He was told " + told + ": " + scene.charges);
        helper.succeed();
    }

    /** An area ends when it is told to, so his own Heaven asks nothing about it. A slot that says otherwise writes it all the same. */
    @GameTest(template = "empty", batch = "twoh_one_press_heaven", timeoutTicks = 200)
    public static void inHisHeavenXWritesAnAreaThatCannotBePermanent(GameTestHelper helper) throws IOException {
        TwohRealmGameTests.heavenLevel(helper.getLevel());
        var scene = new Scene(helper);
        helper.testInfo.addListener(after(() -> RealmService.back(scene.player)));
        helper.assertTrue(RealmArrivalFixtures.sendPrepared(List.of(scene.player), 45) && TwohRealm.isInOwnRealm(scene.player),
                "The fixture could not open his Heaven");
        scene.openPage();
        scene.keep(GROUND_ORDER.withPermanent(true), 2);
        scene.send(new PresetPick(2));
        scene.pressX();
        long price = scene.started(AREA_TICKS).cost();
        helper.runAfterDelay(AREA_TICKS + 1, () -> {
            helper.assertTrue(scene.player.blockPosition().equals(scene.ground()) && scene.souls() == SOULS - price,
                    "The area was not written and paid in his Heaven: " + scene.ground() + " " + scene.charges);
            scene.ended(ResultCode.SUCCESS);
            helper.assertTrue(RealmService.back(scene.player), "The fixture could not leave his Heaven");
            helper.succeed();
        });
    }

    // Alone in its batch: everybody within 32 blocks hears that a line stops.
    @GameTest(template = "empty", batch = "twoh_one_press_cancel", timeoutTicks = 200)
    public static void anotherTapOfXStopsTheChargeFree(GameTestHelper helper) {
        var scene = new Scene(helper);
        scene.keep(scene.area(16), 2);
        scene.send(new PresetPick(2));
        scene.pressX();
        scene.started(AREA_TICKS);
        helper.runAfterDelay(10, () -> {
            scene.replayX();
            helper.assertTrue(scene.charges(ChargePhase.END).isEmpty(), "An older press stopped him: " + scene.charges);
            scene.pressX();
            var end = scene.ended(ResultCode.CANCELLED);
            helper.assertTrue(scene.stopped.contains(TheWorldOverHeavenAddon.id("twoh.voice.overwrite_release")),
                    "Stopping must also stop his line: " + scene.stopped);
            helper.assertTrue(scene.pictures(FxKind.CHARGE_END).size() == 1, "The picture of the charge went on: " + end);
            // he is only told that it stopped after he has pressed again
            scene.pressX(true);
            helper.assertTrue(scene.charges(ChargePhase.START).size() == 1, "A second stop began a write: " + scene.charges);
            scene.charges.clear();
            scene.lines.clear();
            scene.write(scene.area(16));
            scene.started(AREA_TICKS);
            scene.spoke("overwrite_release");
            scene.pressX();
            scene.ended(ResultCode.CANCELLED);
        });
        helper.runAfterDelay(WIDE_TICKS + 10, () -> {
            scene.unwritten("A stopped charge still wrote or cost something");
            helper.succeed();
        });
    }

    /** A stop that was pressed before the end and arrives after it: it neither writes again nor strikes. */
    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 200)
    public static void aStopThatComesTooLateBeginsNothing(GameTestHelper helper) {
        var late = new Scene(helper);
        var silent = new Scene(helper);
        var healing = new Scene(helper);
        var scenes = List.of(late, silent, healing);
        long price = late.price(late.area(16));
        for (var scene : scenes) {
            scene.keep(scene.area(16), 2);
            scene.send(new PresetPick(2));
            scene.pressX();
            scene.started(AREA_TICKS);
        }
        healing.keep(HEAL, 3);
        healing.send(new PresetPick(3));
        helper.runAfterDelay(AREA_TICKS + 1, () -> {
            for (var scene : scenes) {
                scene.ended(ResultCode.SUCCESS);
                scene.charges.clear();
            }
            healing.player.setHealth(1);
            late.pressX(true);
            silent.pressXWithoutWord();
            healing.pressX(true);
        });
        helper.runAfterDelay(AREA_TICKS + 5, () -> {
            for (var scene : scenes) {
                helper.assertTrue(scene.charges.isEmpty() && scene.souls() == SOULS - price && scene.rules().size() == 1,
                        "The late stop began something: " + scene.charges + " " + scene.souls());
            }
            helper.assertTrue(healing.player.getHealth() == 1, "The late stop struck with another slot");
        });
        helper.runAfterDelay(AREA_TICKS + 15, () -> {
            for (var scene : scenes) scene.charges.clear();
            // nothing is on his screen any more: now he means to begin
            late.pressX(false);
            late.started(AREA_TICKS);
            silent.pressXWithoutWord();
            silent.started(AREA_TICKS);
            helper.succeed();
        });
    }

    /** Whatever his screen shows, at any distance from the server. */
    @GameTest(template = "empty", batch = BATCH)
    public static void everyPressWhileHeSpeaksStopsHim(GameTestHelper helper) {
        for (var press : List.<Consumer<Scene>>of(scene -> scene.pressX(true), scene -> scene.pressX(false),
                Scene::pressXWithoutWord)) {
            var scene = new Scene(helper);
            scene.write(scene.area(16));
            scene.started(AREA_TICKS);
            press.accept(scene);
            scene.ended(ResultCode.CANCELLED);
            scene.unwritten("A stopped charge wrote or cost something");
        }
        helper.succeed();
    }

    /** The core takes no press of a move whose Stand is stunned; the stop must come through, and without one it ends too. */
    @GameTest(template = "empty", batch = "twoh_one_press_stun", timeoutTicks = 200)
    public static void aStunnedStandCannotWriteButAlwaysStop(GameTestHelper helper) {
        var stops = new Scene(helper);
        var waits = new Scene(helper);
        for (var scene : List.of(stops, waits)) {
            scene.write(scene.area(16));
            scene.started(AREA_TICKS);
        }
        helper.runAfterDelay(10, () -> {
            stops.stun();
            waits.stun();
            var older = waits.replayX();
            helper.assertTrue(older.shouldBuffer && !older.isActionSuccess, "An older strike got past the stun");
            stops.pressX();
            stops.ended(ResultCode.CANCELLED);
        });
        helper.runAfterDelay(12, () -> {
            waits.ended(ResultCode.CANCELLED);
            waits.charges.clear();
            waits.lines.clear();
            waits.write(waits.area(16));
            waits.ended(ResultCode.INTERRUPTED);
            waits.keep(waits.area(16), 2);
            waits.send(new PresetPick(2));
            waits.pressX(false);
            helper.assertTrue(waits.charges.size() == 1 && waits.lines.isEmpty() && waits.said(STUNNED).size() == 1,
                    "With his Stand stunned he spoke, or was not told why he cannot: " + waits.charges + " " + waits.actionBar);
        });
        helper.runAfterDelay(WIDE_TICKS + 10, () -> {
            for (var scene : List.of(stops, waits)) scene.unwritten("A write went on without his Stand");
            helper.succeed();
        });
    }

    /** His own time stands still by another's hand: his key says nothing any more, so nothing may go on in his name. */
    @GameTest(template = "empty", batch = "twoh_one_press_still", timeoutTicks = 200)
    public static void aManWhoseTimeStandsStillStopsSpeaking(GameTestHelper helper) {
        var held = new Scene(helper);
        var other = new Scene(helper);
        held.write(held.area(16));
        held.started(AREA_TICKS);
        helper.runAfterDelay(10, () -> {
            var server = held.player.server;
            boolean pvp = server.isPvpAllowed();
            server.setPvpAllowed(true);
            helper.assertValueEqual(IndividualTimeOverwrite.check(other.player, held.player, 0), Code.PROTECTED,
                    "Stopping the time of whoever has the whole Corpse");
            TwohMaterialAreaRuntimeGameTests.giveParts(held.player,
                    Set.copyOf(CorpsePower.PART_IDS.subList(0, CorpsePower.PART_COUNT - 1)), 20);
            helper.assertTrue(IndividualTimeOverwrite.write(other.player, held.player, 0, 0, null)
                    && EntityTimeRates.isPersonallyFrozen(held.player), "The fixture did not stop his time");
            server.setPvpAllowed(pvp);
        });
        helper.runAfterDelay(12, () -> {
            held.ended(ResultCode.CANCELLED);
            held.charges.clear();
            held.write(held.area(16));
            held.ended(ResultCode.INTERRUPTED);
            helper.assertTrue(held.charges.size() == 1, "He began to speak while his time stood still: " + held.charges);
        });
        helper.runAfterDelay(WIDE_TICKS + 10, () -> {
            held.unwritten("He went on speaking while his time stood still");
            helper.succeed();
        });
    }

    /** The stop is no move of the Stand: what it does at another key goes on. */
    @GameTest(template = "empty", batch = "twoh_one_press_barrage")
    public static void stoppingHimLeavesHisBarrageAlone(GameTestHelper helper) {
        var scene = new Scene(helper);
        // The Stand's arrival is over by then.
        helper.runAfterDelay(35, () -> {
            scene.write(scene.area(16));
            scene.started(AREA_TICKS);
            scene.press((short) 1, "barrage", AbilityInput.InputEventType.PRESS_HOLD, true);
            var barrage = AbilityInput.getHeldAction(scene.player, PowerClass.STAND);
            helper.assertTrue(barrage instanceof TheWorldBarrage, "The fixture Stand does not barrage: " + barrage);
            scene.pressX();
            scene.ended(ResultCode.CANCELLED);
            helper.assertTrue(AbilityInput.getHeldAction(scene.player, PowerClass.STAND) == barrage && !barrage.isOver(),
                    "Stopping what he spoke stopped his barrage too");
            helper.succeed();
        });
    }

    /** Between two ticks he dies and is back, or a rewind gives him another body: nothing of the old one holds him up. */
    @GameTest(template = "empty", batch = "twoh_one_press_respawn", timeoutTicks = 200)
    public static void inANewBodyHeCanSpeakAtOnce(GameTestHelper helper) {
        var scenes = List.of(new Scene(helper), new Scene(helper));
        for (var scene : scenes) {
            scene.respawn(scene == scenes.getFirst());
            scene.openPage();
            scene.write(scene.area(16));
            scene.started(AREA_TICKS);
        }
        helper.runAfterDelay(AREA_TICKS + 1, () -> {
            for (var scene : scenes) {
                helper.assertTrue(scene.rules().size() == 1, "In his new body he was stopped: " + scene.charges);
                scene.ended(ResultCode.SUCCESS);
            }
            helper.succeed();
        });
    }

    /** A rewind while he speaks: the man it brings back has said nothing, and hears nothing of it either. */
    @GameTest(template = "empty", batch = "twoh_one_press_rewind", timeoutTicks = 200)
    public static void aRewindTakesTheRunningWriteWithIt(GameTestHelper helper) {
        var scene = new Scene(helper);
        scene.write(scene.area(16));
        scene.started(AREA_TICKS);
        helper.runAfterDelay(10, () -> {
            scene.respawn(false);
            scene.ended(ResultCode.CANCELLED);
            helper.assertTrue(scene.stopped.contains(TheWorldOverHeavenAddon.id("twoh.voice.overwrite_release"))
                            && scene.pictures(FxKind.CHARGE_END).size() == 1,
                    "The line or the picture of his old body went on: " + scene.stopped + " " + scene.pictures);
            scene.unwritten("The write of his old body went on");
            scene.charges.clear();
            scene.openPage();
            scene.write(scene.area(16));
            scene.started(AREA_TICKS);
        });
        helper.runAfterDelay(10 + AREA_TICKS + 1, () -> {
            helper.assertTrue(scene.rules().size() == 1, "His next write was lost: " + scene.charges);
            helper.succeed();
        });
    }

    /** Another body, the same client: it must not keep a mark that ends later, nor lose what a tap of X writes. */
    @GameTest(template = "empty", batch = "twoh_one_press_retold")
    public static void afterARewindHisClientIsToldAgain(GameTestHelper helper) {
        var scene = new Scene(helper);
        var cow = helper.spawn(EntityType.COW, new BlockPos(2, 1, 2));
        helper.assertTrue(OverwriteMarks.contact(scene.player, cow), "The fixture could not mark the cow");
        scene.keep(scene.area(16), 2);
        scene.send(new PresetPick(2));
        scene.marks.clear();
        scene.armed.clear();
        scene.respawn(false);
        helper.assertTrue(scene.marks.size() == 2 && scene.marks.getFirst().reset() && scene.marks.getFirst().marks().isEmpty()
                        && scene.marks.getLast().marks().stream().anyMatch(mark -> mark.entityId() == cow.getId()),
                "His marks were not told again: " + scene.marks);
        helper.assertTrue(scene.armed.size() == 1 && scene.armed.getFirst().presetSlot() == 2
                && scene.armed.getFirst().presets() != null, "His chosen slot was not told again: " + scene.armed);
        scene.marks.clear();
        cow.discard();
        helper.assertTrue(scene.marks.size() == 1 && scene.marks.getFirst().removedIds().equals(List.of(cow.getId())),
                "The mark stayed on his screen: " + scene.marks);
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 200)
    public static void neitherAHitNorWalkingStopsTheCharge(GameTestHelper helper) {
        var scene = new Scene(helper);
        var pressed = scene.player.blockPosition();
        scene.write(scene.area(16));
        scene.started(AREA_TICKS);
        helper.runAfterDelay(15, () -> {
            float health = scene.player.getHealth();
            scene.player.hurt(scene.player.damageSources().genericKill(), 6);
            helper.assertTrue(scene.player.isAlive() && scene.player.getHealth() < health, "The fixture took no damage");
            scene.player.setPos(scene.player.position().add(0, 0, 5));
        });
        helper.runAfterDelay(AREA_TICKS + 1, () -> {
            var rules = scene.rules();
            helper.assertTrue(rules.size() == 1 && rules.getFirst().center().equals(pressed),
                    "A hit or walking stopped the charge or moved its area: " + rules + " " + scene.charges);
            helper.succeed();
        });
    }

    /** As while he charges Over Heaven or a black hole. What he makes of himself asks nothing of his Stand. */
    @GameTest(template = "empty", batch = BATCH)
    public static void hisAuraArmorIsDownWhileHeSpeaks(GameTestHelper helper) {
        var scene = new Scene(helper);
        helper.assertTrue(scene.armored(), "The fixture armour holds no small hit");
        scene.write(scene.area(16));
        scene.started(AREA_TICKS);
        helper.assertFalse(scene.armored(), "His armour held a hit while he spoke");
        scene.pressX();
        helper.assertTrue(scene.armored(), "His armour stayed down after he stopped");
        scene.charges.clear();
        scene.player.setHealth(1);
        scene.write(HIMSELF, HEAL);
        scene.started(SelfOverwriteAct.LONG.chargeTicks());
        helper.assertTrue(scene.armored(), "His armour went down for a write on himself");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 200)
    public static void losingWhatTheChargeNeedsEndsItFree(GameTestHelper helper) {
        var withdrawn = new Scene(helper);
        var dead = new Scene(helper);
        var gone = new Scene(helper);
        var left = new Scene(helper);
        var leaving = new Scene(helper);
        var scenes = List.of(withdrawn, dead, gone, left, leaving);
        for (var scene : scenes) {
            scene.write(scene.area(16));
            scene.started(AREA_TICKS);
        }
        helper.runAfterDelay(10, () -> {
            withdrawn.power.getPowerType().forceUnsummon(withdrawn.player, withdrawn.power);
            dead.player.setHealth(0);
            NeoForge.EVENT_BUS.post(new PlayerEvent.PlayerChangedDimensionEvent(gone.player, Level.OVERWORLD, Level.NETHER));
            NeoForge.EVENT_BUS.post(new PlayerEvent.PlayerLoggedOutEvent(left.player));
            // those he leaves behind are told while they still see him
            NeoForge.EVENT_BUS.post(new EntityTravelToDimensionEvent(leaving.player, Level.NETHER));
            helper.assertTrue(leaving.pictures(FxKind.CHARGE_END).size() == 1, "The charge went on where he left");
        });
        helper.runAfterDelay(WIDE_TICKS + 10, () -> {
            for (int i = 0; i < scenes.size(); i++) {
                scenes.get(i).unwritten("Charge " + i + " went on after what ends it");
                scenes.get(i).ended(ResultCode.CANCELLED);
            }
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "twoh_one_press_stop", timeoutTicks = 200)
    public static void anAbsoluteStopEndsTheChargeFree(GameTestHelper helper) {
        var scene = new Scene(helper);
        var stopper = new Scene(helper).player;
        var time = helper.getLevel().getData(ModDataAttachmentTypes.TIME_STOP.get());
        scene.write(scene.area(16));
        scene.started(AREA_TICKS);
        try {
            var stop = TimeStopState.Instance.of(stopper.getId(), 40, 40, stopper.chunkPosition(), 1,
                    stopper, "the_world_time_stop").withAbsolute(true);
            helper.assertTrue(time.tryPutInstance(stop), "Could not start the other writer's absolute stop");
        } finally {
            time.endAbsoluteStopForDepartingOwner(stopper);
        }
        scene.ended(ResultCode.CANCELLED);
        helper.runAfterDelay(WIDE_TICKS + 10, () -> {
            scene.unwritten("A charge survived the stop");
            helper.succeed();
        });
    }

    // Alone in its batch: the stop holds everybody in the chunk.
    @GameTest(template = "empty", batch = "twoh_one_press_frozen", timeoutTicks = 200)
    public static void anotherStopEndsTheChargeOnlyWhereItHoldsHim(GameTestHelper helper) {
        var held = new Scene(helper);
        var free = new Scene(helper);
        var stopper = new TwohMockPlayer(helper);
        helper.getLevel().addNewPlayer(stopper);
        var time = helper.getLevel().getData(ModDataAttachmentTypes.TIME_STOP.get());
        held.write(held.area(16));
        held.started(AREA_TICKS);
        // He moves in the stops of others unless the server switches that off.
        var immunity = TwohTimeImmunity.setEnabled(() -> false);
        helper.testInfo.addListener(after(() -> {
            TwohTimeImmunity.setEnabled(immunity);
            time.removeInstance(stopper.getId());
        }));
        TwohTimeInteractionGameTests.installOrdinary(helper, time, stopper);
        helper.assertTrue(TimeStopState.shouldFreezeOnServer(held.player), "The fixture stop does not hold him");
        helper.runAfterDelay(2, () -> {
            held.ended(ResultCode.CANCELLED);
            TwohTimeImmunity.setEnabled(immunity);
            free.write(free.area(16));
            free.started(AREA_TICKS);
        });
        helper.runAfterDelay(AREA_TICKS + 4, () -> {
            helper.assertTrue(time.isTimeStopped(free.player) && free.rules().size() == 1,
                    "Free in another's stop, he could not finish: " + free.charges);
            held.unwritten("He went on speaking in stopped time");
            helper.succeed();
        });
    }

    /** The page's price does not ask whether he may build there, so the press does, before he says a word. */
    @GameTest(template = "empty", batch = BATCH)
    public static void groundHeMayNotBuildOnIsRefusedAtThePress(GameTestHelper helper) {
        var scene = new Scene(helper);
        var order = scene.rule(TheWorldOverHeavenAddon.id("no_block_break"), -1, RuleScope.RADIUS, RuleForm.MAINTAINED, 16);
        scene.price(order);
        Consumer<BlockEvent.BreakEvent> claim = event -> {
            if (event.getPlayer() == scene.player) event.setCanceled(true);
        };
        boolean respected = TwohConfig.value(TwohConfig.RESPECT_LAND_PROTECTION);
        NeoForge.EVENT_BUS.addListener(BlockEvent.BreakEvent.class, claim);
        try {
            TwohConfig.RESPECT_LAND_PROTECTION.set(true);
            scene.write(order);
        } finally {
            TwohConfig.RESPECT_LAND_PROTECTION.set(respected);
            NeoForge.EVENT_BUS.unregister(claim);
        }
        helper.assertTrue(scene.charges(ChargePhase.START).isEmpty() && scene.lines.isEmpty(),
                "He spoke for a rule he may not write here: " + scene.charges);
        var end = scene.charges(ChargePhase.END).getLast();
        helper.assertTrue(end.skipped().size() == 1 && end.skipped().getFirst().code() == Code.PROTECTED,
                "The refusal must say that the ground is protected: " + end);
        scene.unwritten("A refused rule changed the world or cost something");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 200)
    public static void d17TooFewSoulsStartNothingAndSayWhatIsMissing(GameTestHelper helper) {
        var page = new Scene(helper);
        var key = new Scene(helper);
        var flow = new Scene(helper);
        var order = page.area(16);
        long price = page.price(order);
        key.keep(order, 2);
        key.send(new PresetPick(2));
        for (var scene : List.of(page, key, flow)) TwohSoulEnergy.set(scene.player, 1);
        page.write(order);
        key.pressX();
        flow.write(flow());
        for (var scene : List.of(page, key, flow)) {
            helper.assertTrue(scene.charges(ChargePhase.START).isEmpty() && scene.lines.isEmpty(),
                    "A write he cannot pay for must not start: " + scene.charges);
            var refused = scene.ended(ResultCode.NO_SOULS);
            helper.assertTrue(refused.number() != null && refused.number() > 1
                            && (scene == flow || refused.number() == price),
                    "The refusal must name the price: " + refused);
        }
        helper.runAfterDelay(WIDE_TICKS + 10, () -> {
            for (var scene : List.of(page, key, flow)) {
                helper.assertTrue(scene.rules().isEmpty() && TwohTimeFlow.rows(scene.player).isEmpty()
                        && scene.souls() == 1, "An unpaid write changed the world");
            }
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 200)
    public static void soulsSpentWhileHeSpeaksAreNamedAtTheEnd(GameTestHelper helper) {
        var scene = new Scene(helper);
        var order = scene.area(16);
        long price = scene.price(order);
        scene.write(order);
        scene.started(AREA_TICKS);
        helper.runAfterDelay(12, () -> TwohSoulEnergy.set(scene.player, 1));
        helper.runAfterDelay(AREA_TICKS + 1, () -> {
            helper.assertTrue(scene.charges(ChargePhase.UPDATE).stream().anyMatch(update -> !update.affordable()),
                    "The running charge did not say that the souls are gone: " + scene.charges);
            var refused = scene.ended(ResultCode.NO_SOULS);
            helper.assertTrue(refused.number() != null && refused.number() == price && scene.rules().isEmpty()
                    && scene.souls() == 1, "The end must name the price and write nothing: " + refused);
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 200)
    public static void aSecondWriteDoesNotReplaceTheRunningOne(GameTestHelper helper) {
        var scene = new Scene(helper);
        var first = scene.area(16);
        long price = scene.price(first);
        scene.write(first);
        scene.started(AREA_TICKS);
        helper.runAfterDelay(5, () -> {
            scene.write(first);
            scene.write(flow());
            scene.started(AREA_TICKS);
            helper.assertTrue(scene.actionBar.isEmpty(), "He is heard speaking, so nothing need be said: " + scene.actionBar);
        });
        helper.runAfterDelay(WIDE_TICKS + 10, () -> {
            helper.assertTrue(scene.rules().size() == 1 && TwohTimeFlow.rows(scene.player).isEmpty()
                    && scene.souls() == SOULS - price, "The first write must finish alone: " + scene.charges);
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 200)
    public static void anotherSlotLeavesTheRunningChargeAlone(GameTestHelper helper) {
        var scene = new Scene(helper);
        scene.keep(scene.area(16), 2);
        scene.keep(scene.area(32), 3);
        scene.send(new PresetPick(2));
        scene.pressX();
        scene.started(AREA_TICKS);
        helper.runAfterDelay(10, () -> scene.send(new PresetPick(3)));
        helper.runAfterDelay(AREA_TICKS + 1, () -> {
            var rules = scene.rules();
            helper.assertTrue(rules.size() == 1 && rules.getFirst().radius() == 16
                            && TwohOverwriteOrder.selectedSlot(scene.player) == 3,
                    "Choosing another slot changed the running charge: " + rules);
            helper.succeed();
        });
    }

    /** His client takes a choice as made at once, so that one which cannot be made is answered with what he still has. */
    @GameTest(template = "empty", batch = BATCH)
    public static void anEmptySlotLeavesHimTheOneHeHadAndTellsHim(GameTestHelper helper) {
        var scene = new Scene(helper);
        scene.keep(scene.area(16), 2);
        scene.send(new PresetPick(2));
        TwohOverwriteOrder.clearPreset(scene.player, 4);
        scene.armed.clear();
        scene.send(new PresetPick(4));
        helper.assertTrue(scene.said("message.rotp_twoh.quick.empty").size() == 1, "He was not told why: " + scene.actionBar);
        helper.assertTrue(TwohOverwriteOrder.selectedSlot(scene.player) == 2 && scene.armed.size() == 1
                && scene.armed.getFirst().presetSlot() == 2, "What his client is told he has chosen: " + scene.armed);
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 200)
    public static void aPlainWriteLeavesTheRunningChargeAlone(GameTestHelper helper) {
        var scene = new Scene(helper);
        var cow = helper.spawn(EntityType.COW, new BlockPos(2, 1, 2));
        cow.removeFreeWill();
        var row = scene.touched(cow);
        scene.write(scene.area(16));
        scene.started(AREA_TICKS);
        helper.runAfterDelay(10, () -> {
            cow.setHealth(1);
            scene.write(row, HEAL_ANOTHER);
            helper.assertTrue(cow.getHealth() == cow.getMaxHealth(), "A plain write must stay immediate");
            var end = scene.charges(ChargePhase.END).getLast();
            helper.assertTrue(end.requiredTicks() == 0 && end.results().getFirst().code() == ResultCode.SUCCESS,
                    "The plain write's own answer must not pass for the end of the charge: " + end);
            var shown = scene.pictures.stream().filter(picture -> picture.casterEntityId() == scene.player.getId()).toList();
            var starts = scene.pictures(FxKind.CHARGE_START);
            helper.assertTrue(starts.size() == 2 && starts.getLast().equals(starts.getFirst())
                            && shown.getLast() == starts.getLast(),
                    "The plain write's picture must not end the charge's: " + shown);
        });
        helper.runAfterDelay(AREA_TICKS + 1, () -> {
            helper.assertTrue(scene.rules().size() == 1 && scene.charges(ChargePhase.END).size() == 2
                            && scene.charges(ChargePhase.END).getLast().requiredTicks() == AREA_TICKS,
                    "The plain write ended the running charge: " + scene.charges);
            cow.discard();
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 200)
    public static void aRefusalAtTheEndSaysWhyAndCostsNothing(GameTestHelper helper) {
        var refused = new Scene(helper);
        var dearer = new Scene(helper);
        for (var scene : List.of(refused, dearer)) {
            scene.writeGround();
            scene.started(AREA_TICKS);
        }
        helper.runAfterDelay(20, () -> {
            ground(refused.player).putBoolean("refuse", true);
            ground(dearer.player).putBoolean("dear", true);
        });
        helper.runAfterDelay(AREA_TICKS + 1, () -> {
            var end = refused.charges(ChargePhase.END).getLast();
            helper.assertTrue(end.skipped().size() == 1 && end.skipped().getFirst().code() == Code.PROTECTED
                            && !end.skipped().getFirst().target().name().getString().isEmpty(),
                    "The end must name the write and the reason: " + end);
            var moved = dearer.ended(ResultCode.PRICE_CHANGED);
            helper.assertTrue(moved.number() > dearer.charges(ChargePhase.START).getFirst().cost()
                            && !moved.target().name().getString().isEmpty(),
                    "The end must name the write and what it costs now: " + moved);
            for (var scene : List.of(refused, dearer)) {
                scene.unwritten("A refused write changed the world or cost something");
                helper.assertTrue(scene.pictures(FxKind.CHARGE_END).size() == 1 && scene.pictures(FxKind.SUCCESS).isEmpty(),
                        "The picture of a refused charge must end: " + scene.pictures);
            }
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void heDoesNotSpeakForAPriceHeWasNotShown(GameTestHelper helper) {
        var scene = new Scene(helper);
        var shown = scene.quoteGround();
        ground(scene.player).putBoolean("dear", true);
        scene.pressGround(shown);
        helper.assertTrue(scene.charges(ChargePhase.START).isEmpty() && scene.lines.isEmpty(),
                "He spoke for a write that costs more than the page showed: " + scene.charges);
        helper.assertTrue(scene.ended(ResultCode.PRICE_CHANGED).number() > shown.souls(),
                "The answer must name what the write costs now: " + scene.charges);
        scene.unwritten("A press for another price wrote");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 200)
    public static void whoComesLaterSeesTheRunningCharge(GameTestHelper helper) {
        var scene = new Scene(helper);
        long pressed = helper.getLevel().getGameTime();
        scene.write(scene.area(16));
        scene.started(AREA_TICKS);
        helper.runAfterDelay(15, () -> {
            var watcher = new Scene(helper);
            NeoForge.EVENT_BUS.post(new PlayerEvent.StartTracking(watcher.player, scene.player));
            var shown = watcher.pictures(FxKind.CHARGE_START, scene.player);
            helper.assertTrue(shown.size() == 1 && shown.getFirst().startGameTime() == pressed
                            && shown.getFirst().totalTicks() == AREA_TICKS,
                    "A late watcher must see the charge at its real progress: " + shown);
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 200)
    public static void overHeavenAndABlackHoleWaitForTheCharge(GameTestHelper helper) {
        var scene = new Scene(helper);
        var wolf = helper.spawn(EntityType.WOLF, new BlockPos(2, 1, 2));
        // The Stand's arrival is over by then.
        helper.runAfterDelay(35, () -> {
            scene.write(scene.area(16));
            scene.started(AREA_TICKS);
            helper.assertFalse(new TwohOverwriteRuntime().startOverHeaven(scene.player), "Over Heaven started beside the charge");
            scene.hold("black_hole");
            helper.assertFalse(BlackHoleAbility.charging(scene.player), "A black hole charged beside the charge");
            helper.assertTrue(scene.actionBar.isEmpty(), "He is heard speaking, so nothing need be said: " + scene.actionBar);
            scene.pressX();
            scene.ended(ResultCode.CANCELLED);
        });
        // The refused black hole leaves the Stand in the next tick.
        helper.runAfterDelay(40, () -> {
            scene.hold("black_hole");
            helper.assertTrue(BlackHoleAbility.charging(scene.player), "The fixture black hole does not charge");
            scene.write(scene.area(16));
            // still the one of before: no write starts beside the black hole's charge
            scene.started(AREA_TICKS);
            wolf.discard();
            helper.succeed();
        });
    }

    private static TimeFlowSpec flow() {
        return new TimeFlowSpec(Scope.AREA, 1, 2.5F, Thought.DISABLED, Map.of(), Map.of());
    }

    private static CompoundTag ground(Entity writer) {
        var data = writer.getPersistentData();
        if (!data.contains(HANDLER.toString())) data.put(HANDLER.toString(), new CompoundTag());
        return data.getCompound(HANDLER.toString());
    }

    static GameTestListener after(Runnable cleanup) {
        return new GameTestListener() {
            @Override public void testStructureLoaded(GameTestInfo info) {}
            @Override public void testPassed(GameTestInfo info, GameTestRunner runner) { cleanup.run(); }
            @Override public void testFailed(GameTestInfo info, GameTestRunner runner) { cleanup.run(); }
            @Override public void testAddedForRerun(GameTestInfo info, GameTestInfo rerun, GameTestRunner runner) {}
        };
    }

    /** A writer with an open page and everything the server sends him. */
    static final class Scene {
        private static final short X = 88;
        final GameTestHelper helper;
        ServerPlayer player;
        StandPower power;
        SessionNonce nonce;
        /** Whether his screen shows the write he speaks. */
        private boolean shown;
        /** Whether his client is in the arms' mode, and says so with every press of a key. */
        boolean byArms;
        final List<OverwriteChargeV2Payload> charges = new ArrayList<>();
        final List<OverwriteFxPayload> pictures = new ArrayList<>();
        /** What he sees of a write that somebody near does on himself. */
        final List<SelfOverwritePayload> acts = new ArrayList<>();
        /** What he sees of places that go back. */
        final List<AreaPicturePayload> places = new ArrayList<>();
        /** What he alone sees of the noted place he has chosen. */
        final List<AreaPreviewPayload> previews = new ArrayList<>();
        final List<PlayVoiceLinePacket> lines = new ArrayList<>();
        final List<ResourceLocation> stopped = new ArrayList<>();
        final List<Component> actionBar = new ArrayList<>();
        /** The lines in his chat. */
        final List<Component> told = new ArrayList<>();
        final List<OverwriteArmedPayload> armed = new ArrayList<>();
        final List<TouchMarksV2Payload> marks = new ArrayList<>();
        final List<OverwritePagePayload> pages = new ArrayList<>();
        /** What came after {@code pages} for the page that is open. */
        final List<OverwritePageUpdatePayload> updates = new ArrayList<>();
        final List<SlotPricesPayload> prices = new ArrayList<>();
        private final OverwriteListPayload.Receiver parts = new OverwriteListPayload.Receiver();
        private final List<OverwriteQuotes.Reply> quotes = new ArrayList<>();
        private int requests;

        Scene(GameTestHelper helper) {
            this.helper = helper;
            player = new TwohMockPlayer(helper, this::receive);
            helper.testInfo.addListener(after(() -> {
                rules().forEach(rule -> TwohWorldRules.remove(player.server, rule.id()));
                TwohTimeFlow.rows(player).forEach(row -> TwohTimeFlow.stop(player, row.id()));
                OverwriteStates.authored(player).forEach(row -> ExternalLedger.restoreOwn(player, row.id()));
                var online = player.server.getPlayerList();
                if (online.getPlayer(player.getUUID()) == player) {
                    power.setStand(null);
                    online.remove(player);
                }
            }));
            var connection = player.connection.getConnection();
            NetworkRegistry.configureMockConnection(connection);
            NetworkRegistry.onMinecraftRegister(connection, Set.of(TimeFlowPayloads.Edit.TYPE.id(), TimeFlowPayloads.StatePart.TYPE.id()));
            helper.getLevel().addNewPlayer(player);
            openPage();
        }

        void openPage() {
            var type = TheWorldOverHeavenAddon.TWOH.get();
            power = PowerClass.STAND.attachGet(player);
            power.setStand(type);
            helper.assertTrue(type.summon(player, power), "The fixture could not summon TWOH");
            if (TwohCorpseLimits.restrictionsEnabled()) TwohMaterialAreaRuntimeGameTests.giveFullCorpse(player);
            TwohSoulEnergy.set(player, SOULS);
            helper.assertTrue(new TwohOverwriteRuntime().openPage(player), "The fixture could not open the page");
            nonce = TwohOverwriteRuntime.state(player).session.nonce();
            lines.clear();
        }

        /** The row of somebody he has touched, on a page opened again. */
        TargetRef touched(LivingEntity target) {
            helper.assertTrue(OverwriteMarks.contact(player, target) && new TwohOverwriteRuntime().openPage(player),
                    "The fixture could not mark its target and open the page");
            var data = TwohOverwriteRuntime.state(player);
            var page = data.session.open(player, data);
            nonce = page.nonce();
            return page.marks().stream().filter(mark -> mark.entityId() == target.getId()).findFirst()
                    .map(mark -> new TargetRef(TargetKind.MARK, mark.row())).orElseThrow();
        }

        /** Another body before the next tick: he died and answered at once, or a rewind brought him back. */
        void respawn(boolean died) {
            var old = player;
            if (died) {
                old.setHealth(0);
                old.connection.handleClientCommand(new ServerboundClientCommandPacket(
                        ServerboundClientCommandPacket.Action.PERFORM_RESPAWN));
            } else {
                old.connection.player = old.server.getPlayerList().respawn(old, true, Entity.RemovalReason.CHANGED_DIMENSION);
            }
            player = old.connection.player;
            helper.assertTrue(player != old && player.isAlive() && player.getId() == old.getId(), "The fixture kept his old body");
            TwohTestIsolation.of(helper).guard(player);
            player.setPos(helper.absoluteVec(new Vec3(0.5, 1, 0.5)));
        }

        private void receive(Packet<?> packet) {
            switch (packet) {
                case ClientboundCustomPayloadPacket custom -> {
                    switch (custom.payload() instanceof OverwriteListPayload part ? parts.accept(part) : custom.payload()) {
                        case OverwriteChargeV2Payload charge -> {
                            charges.add(charge);
                            if (charge.phase() != ChargePhase.END) shown = !charge.batch();
                            else if (charge.requiredTicks() > 0) shown = false;
                        }
                        case OverwriteFxPayload picture -> pictures.add(picture);
                        case SelfOverwritePayload act -> acts.add(act);
                        case AreaPicturePayload place -> places.add(place);
                        case AreaPreviewPayload preview -> previews.add(preview);
                        case OverwriteQuotes.Reply reply -> quotes.add(reply);
                        case OverwriteArmedPayload slot -> armed.add(slot);
                        case OverwritePagePayload page -> pages.add(page);
                        case OverwritePageUpdatePayload update -> updates.add(update);
                        case SlotPricesPayload told -> prices.add(told);
                        case TouchMarksV2Payload change -> marks.add(change);
                        case PlayVoiceLinePacket line when line.entityId() == player.getId() -> lines.add(line);
                        case null, default -> {}
                    }
                }
                case ClientboundStopSoundPacket stop -> stopped.add(stop.getName());
                case ClientboundSystemChatPacket chat when chat.overlay() -> actionBar.add(chat.content());
                case ClientboundSystemChatPacket chat -> told.add(chat.content());
                default -> {}
            }
        }

        void send(CustomPacketPayload payload) {
            NetworkRegistry.handleModdedPayload(player.connection, new ServerboundCustomPayloadPacket(payload));
        }

        WorldOrder rule(ResourceLocation id, int option, RuleScope scope, RuleForm form, int radius) {
            int index = WorldRuleViews.definitions().stream().map(WorldRuleDefinition::id).toList().indexOf(id);
            helper.assertTrue(index >= 0, "The fixture rule is missing from the page: " + id);
            return new WorldOrder(index, option, scope, form, radius);
        }

        WorldOrder area(int radius) {
            return rule(TheWorldOverHeavenAddon.id("no_teleport"), -1, RuleScope.RADIUS, RuleForm.MAINTAINED, radius);
        }

        long price(WorldOrder order) {
            var quote = TwohWorldRuleOrder.fromWire(WorldRuleViews.definitions(), order).preview(player);
            helper.assertTrue(quote.status() == Code.OK && quote.openingSouls() > 0, "The fixture rule is not writable: " + quote);
            return quote.openingSouls();
        }

        void write(WorldOrder order) {
            keep(order, -1);
        }

        void keep(WorldOrder order, int slot) {
            send(new Arm(nonce, HERE, WORLD, slot, List.of(), null, order));
        }

        void write(TimeFlowSpec spec) {
            send(new TimeFlowPayloads.Edit(nonce, ++requests, TimeFlowPayloads.Purpose.WRITE, spec));
        }

        /** The button of this row of the page. */
        void write(TargetRef row, TwohOverwriteOrder order) {
            send(new Arm(nonce, row, order.wire(-1), -1));
        }

        void keep(TwohOverwriteOrder order, int slot) {
            send(new Arm(nonce, TargetRef.NONE, order.wire(-1), slot));
        }

        void keepGround(int slot) {
            keep(GROUND_ORDER, slot);
        }

        /** The add-on's area write, quoted and sent as the page does it; the quoted price. */
        long writeGround() {
            var quote = quoteGround();
            pressGround(quote);
            return quote.souls();
        }

        OverwriteQuotes.Quote quoteGround() {
            var quote = quote(GROUND_ORDER);
            helper.assertTrue(quote.status() == Code.OK && quote.quoteId() != null, "The fixture area write is not writable: " + quote);
            return quote;
        }

        /** What the page shows of a write on the place around him that has a provider. */
        OverwriteQuotes.Quote quote(TwohOverwriteOrder order) {
            TwohOverwriteChecks.quoteOperations(player, new OverwriteQuotes.Request(nonce, ++requests,
                    List.of(new OverwriteQuotes.Selection(HERE, order.wire(-1)))));
            return quotes.getLast().quotes().getFirst();
        }

        /** The answer to his page's own question for the price of a write on this row, which keeps the page open too. */
        OverwriteQuotes.Quote ask(TargetRef row, TwohOverwriteOrder order) {
            send(new OverwriteQuotes.Request(nonce, ++requests, List.of(new OverwriteQuotes.Selection(row, order.wire(-1)))));
            helper.assertTrue(!quotes.isEmpty() && quotes.getLast().requestId() == requests, "His page got no price: " + actionBar);
            return quotes.getLast().quotes().getFirst();
        }

        void pressGround(OverwriteQuotes.Quote shown) {
            press(GROUND_ORDER, shown);
        }

        /** The button under it on the page. */
        void press(TwohOverwriteOrder order, OverwriteQuotes.Quote shown) {
            send(new Arm(nonce, HERE, order.wire(-1).withQuoteId(shown.quoteId()), -1));
        }

        /** A tap of X, with what his screen shows by then. */
        void pressX() {
            pressX(shown);
        }

        void pressX(boolean shown) {
            press(X, "overwrite_touch", AbilityInput.InputEventType.PRESS_CLICK, shown);
        }

        /** A tap of X with all that his client adds to it, handed to the packet as his client does. */
        void tap(TouchPress touch) {
            var underWay = new PressUnderWay();
            underWay.made(touch, gone -> {});
            press(X, "overwrite_touch", AbilityInput.InputEventType.PRESS_CLICK, new TwohClientHooks() {
                @Override public TouchPress touchPress(LivingEntity user) { return underWay.read(); }
            });
        }

        void press(short key, String ability, AbilityInput.InputEventType type, boolean shown) {
            press(key, ability, type, new TwohClientHooks() {
                @Override public boolean speaking(LivingEntity user) { return shown; }
            });
        }

        /** The packet of his client, over the wire and through all the core asks of a press. */
        private void press(short key, String ability, AbilityInput.InputEventType type, TwohClientHooks client) {
            long press = player.getData(ModDataAttachmentTypes.ENTITY_ABILITY_INPUT.get()).latestInputGeneration(key) + 1;
            var hooks = TwohClientHooks.get();
            var measured = new RegistryFriendlyByteBuf(Unpooled.buffer(), helper.getLevel().registryAccess());
            var buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), helper.getLevel().registryAccess());
            try {
                TwohClientHooks.set(client);
                var move = power.getAbility(ability);
                var sent = new ServerboundCustomPayloadPacket(ClAbilityInputPacket.keyPress(key, press, player,
                        move, move, type, 0, ActionTarget.EMPTY, ActionTarget.EMPTY, byArms));
                // the connection encodes a packet once to measure it, and then once more: that one goes out
                ServerboundCustomPayloadPacket.STREAM_CODEC.encode(measured, sent);
                ServerboundCustomPayloadPacket.STREAM_CODEC.encode(buffer, sent);
                helper.assertTrue(buffer.equals(measured), "The press that goes out is not the one that was measured: " + ability);
                // what the core worked out earlier in this tick is older than what the test has just done
                power.recomputeAvailableMoves();
                NetworkRegistry.handleModdedPayload(player.connection, ServerboundCustomPayloadPacket.STREAM_CODEC.decode(buffer));
            } finally {
                TwohClientHooks.set(hooks);
                measured.release();
                buffer.release();
            }
        }

        void openStrip() {
            press((short) 1, "overwrite_quick", AbilityInput.InputEventType.PRESS_HOLD, false);
        }

        /** What the open strip is told that this slot takes, in souls. */
        long slotPrice(int slot) {
            send(new SlotPricesAsk(prices.size(), null));
            return prices.getLast().prices().stream().filter(price -> price.slot() == slot).findFirst().orElseThrow().souls();
        }

        /** A tap that does not say what his screen shows. */
        void pressXWithoutWord() {
            var touch = power.recomputeAvailableMoves().getContextVariationContainer(power.getAbility("overwrite_touch"));
            if (AbilityInput.withConditionCheck(touch, player, InputMethod.CLICK)) {
                AbilityInput.keyPress(X, touch.ability, player, null, InputMethod.CLICK, 0, BufferingState.clickCanBuffer(),
                        touch.ability.getAbilityId());
            }
        }

        /** An older tap that had to wait for his Stand and is played only now. */
        BufferingState replayX() {
            var replay = BufferingState.buffered();
            power.getAbility("overwrite_touch").onKeyPress(player.level(), player, null, InputMethod.CLICK, 0, replay);
            return replay;
        }

        /** Half a second of what the server does for each player; it does not tick one without a real connection. */
        void tick() {
            for (int i = 0; i < 10; i++) {
                player.tickCount++;
                NeoForge.EVENT_BUS.post(new PlayerTickEvent.Post(player));
            }
        }

        /** Only where the server took his Stand its immunity can anything stun it. */
        void stun() {
            boolean immune = TwohConfig.value(TwohConfig.STAND_EFFECT_IMMUNITY);
            TwohConfig.STAND_EFFECT_IMMUNITY.set(false);
            try {
                helper.assertTrue(power.getSummonedStandEntity().addEffect(new MobEffectInstance(ModStatusEffects.STUN, 20)),
                        "The fixture could not stun his Stand");
            } finally {
                TwohConfig.STAND_EFFECT_IMMUNITY.set(immune);
            }
        }

        boolean armored() {
            var hit = new LivingIncomingDamageEvent(player, new DamageContainer(player.damageSources().generic(), 6));
            TwohAuraArmor.protect(hit);
            return hit.isCanceled();
        }

        void hold(String ability) {
            power.getAbility(ability).onKeyPress(player.level(), player, null, InputMethod.HOLD, 0, BufferingState.clickOnly());
        }

        List<WorldRuleZone> rules() {
            return TwohWorldRules.allZones(player.server).stream().filter(zone -> zone.owner().equals(player.getUUID())).toList();
        }

        BlockPos ground() {
            var data = TwohOnePressGameTests.ground(player);
            return data.contains("origin") ? BlockPos.of(data.getLong("origin")) : null;
        }

        long souls() {
            return TwohSoulEnergy.get(player);
        }

        List<OverwriteChargeV2Payload> charges(ChargePhase phase) {
            return charges.stream().filter(charge -> charge.phase() == phase).toList();
        }

        List<OverwriteFxPayload> pictures(FxKind kind) {
            return pictures(kind, player);
        }

        // The writers of the tests beside this one are in sight.
        List<OverwriteFxPayload> pictures(FxKind kind, Entity caster) {
            return pictures.stream().filter(picture -> picture.kind() == kind
                    && picture.casterEntityId() == caster.getId()).toList();
        }

        List<Component> said(String key) {
            return actionBar.stream().filter(line -> line.getContents() instanceof TranslatableContents text
                    && text.getKey().equals(key)).toList();
        }

        /** The one charge a press started. */
        OverwriteChargeV2Payload started(int ticks) {
            var starts = charges(ChargePhase.START);
            helper.assertTrue(starts.size() == 1, "One press must start one charge: " + charges + " " + actionBar);
            var start = starts.getFirst();
            helper.assertTrue(!start.batch() && start.requiredTicks() == ticks && start.entries().size() == 1
                    && start.affordable(), "The charge must last as long as his line, " + ticks + " ticks: " + start);
            return start;
        }

        /** The last answer, which holds one result. */
        ChargeResult ended(ResultCode code) {
            var ends = charges(ChargePhase.END);
            helper.assertTrue(!ends.isEmpty() && ends.getLast().results().size() == 1
                    && ends.getLast().results().getFirst().code() == code, "Expected " + code + " at the end: " + charges);
            return ends.getLast().results().getFirst();
        }

        /** Since the page opened he has said exactly this line, over whatever else he was saying. */
        void spoke(String name) {
            var line = TheWorldOverHeavenAddon.id("twoh.voice." + name);
            helper.assertTrue(lines.size() == 1 && lines.getFirst().sound() != null && lines.getFirst().interrupt()
                            && lines.getFirst().sound().value().getLocation().equals(line),
                    "He must say " + name + " once: " + lines);
        }

        void unwritten(String message) {
            helper.assertTrue(rules().isEmpty() && TwohTimeFlow.rows(player).isEmpty() && ground() == null
                    && souls() == SOULS, message + ": " + rules() + " " + souls() + " " + charges);
        }
    }

    /**
     * An add-on's area write: it remembers where it was written. Its own line is another than the charge's, and like
     * Chocolate Disco's grid it has no permanent form.
     */
    private static final class Ground implements OverwriteProvider {
        @Override
        public List<OperationSchema> schema() {
            return List.of(OperationSchema.simple(GROUND, OperationSchema.Kind.STATE, SubjectRef.Kind.AREA, Intent.BENEFICIAL));
        }

        @Override
        public WritePlan plan(WriteRequest request) {
            if (!(request.target() instanceof SubjectRef.Area area) || request.parameters().permanent()) {
                return new Refusal(Refusal.Code.WRONG_TARGET);
            }
            var data = ground(request.writer());
            if (data.getBoolean("refuse")) return new Refusal(Refusal.Code.PROTECTED);
            var members = new ArrayList<WritePlan.Participant>();
            for (int i = 0; i <= data.getInt("others"); i++) {
                members.add(new WritePlan.Participant(new SubjectRef.Area(area.dimension(), area.origin().above(i),
                        Optional.empty()), HANDLER, "0", OptionalLong.empty()));
            }
            return new WritePlan.Ready(request.parameters(), (long) request.tier().number("duration_ticks", 0),
                    new PriceTerms("", 1, data.getBoolean("dear") ? 2 : 1, Map.of(), Intent.BENEFICIAL), members,
                    Optional.empty(), Optional.empty(),
                    new CompoundTag());
        }

        @Override
        public ApplyResult apply(ApplyContext context, WritePlan.Ready plan) {
            var area = (SubjectRef.Area) context.request().target();
            ground(context.request().writer()).putLong("origin", area.origin().asLong());
            return new Receipt(1, new CompoundTag());
        }

        @Override
        public RestoreOutcome restore(RestoreContext context, Receipt receipt) {
            return RestoreOutcome.RESTORED;
        }
    }
}
