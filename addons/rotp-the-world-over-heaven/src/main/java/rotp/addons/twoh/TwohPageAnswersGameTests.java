package rotp.addons.twoh;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestInfo;
import net.minecraft.gametest.framework.GameTestListener;
import net.minecraft.gametest.framework.GameTestRunner;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.ServerboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForgeMod;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import rotp.addons.twoh.net.AttributeEditorPayloads;
import rotp.addons.twoh.net.OverwriteChargeV2Payload;
import rotp.addons.twoh.net.OverwriteClientPayloads.Arm;
import rotp.addons.twoh.net.OverwriteClientPayloads.PresetPick;
import rotp.addons.twoh.net.OverwritePagePayload;
import rotp.addons.twoh.net.OverwritePageUpdatePayload;
import rotp.addons.twoh.net.OverwriteQuotes;
import rotp.addons.twoh.net.OverwriteWire.ChargePhase;
import rotp.addons.twoh.net.OverwriteWire.ChargeResult;
import rotp.addons.twoh.net.OverwriteWire.CrosshairKind;
import rotp.addons.twoh.net.OverwriteWire.FormKind;
import rotp.addons.twoh.net.OverwriteWire.MarkRow;
import rotp.addons.twoh.net.OverwriteWire.Operation;
import rotp.addons.twoh.net.OverwriteWire.ResultCode;
import rotp.addons.twoh.net.OverwriteWire.ResultRef;
import rotp.addons.twoh.net.OverwriteWire.RuleForm;
import rotp.addons.twoh.net.OverwriteWire.RuleScope;
import rotp.addons.twoh.net.OverwriteWire.SessionNonce;
import rotp.addons.twoh.net.OverwriteWire.TargetKind;
import rotp.addons.twoh.net.OverwriteWire.TargetMode;
import rotp.addons.twoh.net.OverwriteWire.TargetRef;
import rotp.addons.twoh.net.OverwriteWire.WorldOrder;
import rotp.addons.twoh.net.OverwriteWire.WorldRuleDefinition;
import rotp.addons.twoh.net.PastPayloads;
import rotp.addons.twoh.net.RaceOverwritePayloads.Action;
import rotp.addons.twoh.net.RaceOverwritePayloads.Phase;
import rotp.addons.twoh.net.RaceOverwritePayloads.Request;
import rotp.addons.twoh.net.RaceOverwritePayloads.Status;
import rotp.addons.twoh.net.TouchPress;
import rotp.addons.twoh.overwrite.OverwriteAvailability.Code;
import rotp.addons.twoh.overwrite.OverwriteDefinitions;
import rotp.addons.twoh.overwrite.OverwriteMarks;
import rotp.addons.twoh.overwrite.OverwriteOperationDefinition;
import rotp.addons.twoh.overwrite.block.BlockOverwrites;
import rotp.addons.twoh.overwrite.position.PositionInput;
import rotp.addons.twoh.overwrite.race.RaceChange;
import rotp.addons.twoh.overwrite.race.RaceJobs;
import rotp.addons.twoh.overwrite.race.RaceOverwrites;
import rotp.addons.twoh.selfoverwrite.SelfOverwriteAct;
import rotp.addons.twoh.worldrules.WorldRuleViews;
import rotp.core.api.history.SilentBlocks;
import rotp.core.init.power.ModPlayerPowers;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.entity.StandEntity;

/** Every press on the Truth Page is answered on the row it was made on, with the reason that holds. */
@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TwohPageAnswersGameTests {
    static final TargetRef CROSSHAIR = new TargetRef(TargetKind.CROSSHAIR, -1);
    static final TargetRef SELF = new TargetRef(TargetKind.SELF, -1);

    private TwohPageAnswersGameTests() {}

    @GameTest(template = "empty", batch = "twoh_page_answers")
    public static void aBlockThatCannotStandThereSaysSo(GameTestHelper helper) {
        var scene = new Scene(helper);
        scene.place(Blocks.STONE);
        TwohOwnedItems.add(scene.player, Items.TORCH);
        var page = scene.open();
        var torch = scene.form(TargetMode.CROSSHAIR, FormKind.BLOCK, BuiltInRegistries.BLOCK.getId(Blocks.TORCH), 1);
        helper.assertValueEqual(scene.quote(page, CROSSHAIR, torch).status(), Code.POSITION_UNSAFE,
                "The page's reason for a torch with nothing under it");
        helper.assertValueEqual(scene.refused(page, CROSSHAIR, torch).code(), ResultCode.POSITION_UNSAFE,
                "The answer to the press");
        helper.assertTrue(scene.level.getBlockState(scene.cell).is(Blocks.STONE), "The refused form changed the block");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_page_answers")
    public static void flightIsSwitchedFromItsOwnRow(GameTestHelper helper) {
        var scene = new Scene(helper);
        scene.place(Blocks.STONE);
        var page = scene.open();
        var flight = scene.operation("flight", TargetMode.SELF, 1);
        scene.dispatch(new Arm(page.nonce(), SELF, flight, -1));
        helper.runAfterDelay(SelfOverwriteAct.LONG.chargeTicks() + 1, () -> {
            var end = scene.last(OverwriteChargeV2Payload.class);
            helper.assertTrue(end.results().size() == 1 && end.results().getFirst().code() == ResultCode.SUCCESS
                    && scene.player.getAttributeValue(NeoForgeMod.CREATIVE_FLIGHT) == 1, "Flight was not switched on: " + end);
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "twoh_page_answers")
    public static void aPressOnWhatIsGoneSaysSo(GameTestHelper helper) {
        var scene = new Scene(helper);
        scene.place(Blocks.STONE);
        var page = scene.open();
        helper.assertValueEqual(scene.refused(page, new TargetRef(TargetKind.MARK, 4),
                scene.operation("harm", TargetMode.CROSSHAIR, 1)).code(), ResultCode.TARGET_LOST, "A mark that is gone");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_page_answers")
    public static void aProtectedThingInTheHandSaysSo(GameTestHelper helper) {
        var scene = new Scene(helper);
        scene.place(Blocks.STONE);
        StandProofGameTests.withProtectedItem(item -> {
            scene.player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(item));
            var page = scene.open();
            helper.assertValueEqual(scene.refused(page, new TargetRef(TargetKind.HELD_MAIN, -1),
                    scene.operation("item_repair", TargetMode.HELD_MAIN, 0)).code(), ResultCode.SPECIAL,
                    "A write on a thing no Stand may touch");
        });
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_page_answers")
    public static void aSwitchedOffOperationSaysSo(GameTestHelper helper) {
        var scene = new Scene(helper);
        scene.place(Blocks.STONE);
        var page = scene.open();
        var heal = scene.operation("heal", TargetMode.SELF, 5);
        var held = TwohOverwriteOrder.preset(scene.player, 2);
        scene.switchedOff("heal", () -> {
            helper.assertValueEqual(scene.refused(page, SELF, heal).code(), ResultCode.DISABLED,
                    "A write the server has switched off");
            var pin = scene.refusal(scene.ends(() -> scene.dispatch(new Arm(page.nonce(), TargetRef.NONE, heal, 2))),
                    TargetRef.NONE, heal);
            helper.assertValueEqual(pin.code(), ResultCode.DISABLED, "A pin of a write the server has switched off");
            helper.assertTrue(Objects.equals(TwohOverwriteOrder.preset(scene.player, 2), held),
                    "A refused pin changed its slot");
        });
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_page_answers")
    public static void theWheelSaysWhyItCannotTakeASlot(GameTestHelper helper) {
        var scene = new Scene(helper);
        scene.place(Blocks.STONE);
        var page = scene.open();
        var heal = scene.operation("heal", TargetMode.SELF, 5);
        scene.dispatch(new Arm(page.nonce(), TargetRef.NONE, heal, 2));
        helper.assertValueEqual(TwohOverwriteOrder.preset(scene.player, 2).id(), TheWorldOverHeavenAddon.id("heal"),
                "The pinned slot");
        scene.switchedOff("heal", () -> helper.assertValueEqual(scene.refusal(
                scene.ends(() -> scene.dispatch(new PresetPick(2))), TargetRef.NONE, heal).code(), ResultCode.DISABLED,
                "The pick of a slot the server has switched off"));
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_page_answers")
    public static void aPinnedAreaIsWrittenAsAnArea(GameTestHelper helper) {
        var scene = new Scene(helper);
        var wall = BlockPos.betweenClosedStream(scene.cell.offset(0, -1, -1), scene.cell.offset(0, 1, 1))
                .map(BlockPos::immutable).toList();
        wall.forEach(pos -> {
            var before = scene.level.getBlockState(pos);
            scene.onEnd(() -> {
                BlockOverwrites.restorable(scene.player, pos).forEach(written ->
                        BlockOverwrites.restore(scene.player, pos, written.id()));
                SilentBlocks.set(scene.level, pos, before);
            });
            SilentBlocks.set(scene.level, pos, Blocks.STONE.defaultBlockState());
        });
        var harden = scene.operation("block_harden", TargetMode.CROSSHAIR, 0);
        int cube = OverwriteDefinitions.current().operation(harden.operationIndex()).shapes()
                .indexOf(OverwriteOperationDefinition.Shape.CUBE1);
        var area = new Operation(harden.operationIndex(), harden.targetMode(), 0, cube, -1, false, null, -1);
        scene.dispatch(new Arm(scene.open().nonce(), TargetRef.NONE, area, 3));
        var slot = scene.last(OverwritePageUpdatePayload.class).presets().stream().filter(preset -> preset.slot() == 3)
                .findFirst().orElseThrow();
        helper.assertValueEqual(slot.operation().shapeIndex(), cube, "The shape the page is told its slot holds");
        scene.dispatch(new PresetPick(3));
        var ends = scene.ends(() -> new TwohOverwriteRuntime().strike(scene.player, TouchPress.PLAIN));
        helper.assertTrue(ends.size() == 1 && ends.getFirst().results().getFirst().code() == ResultCode.SUCCESS,
                "The quick write was not done: " + ends);
        helper.assertTrue(wall.stream().allMatch(pos -> BlockOverwrites.unbreakable(scene.level, pos)),
                "The slot took one block instead of its area");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_page_answers")
    public static void aPinnedHandIsWrittenAndNotWhatLiesAtTheCrosshair(GameTestHelper helper) {
        var scene = new Scene(helper);
        var worn = new ItemStack(Items.IRON_PICKAXE);
        worn.setDamageValue(100);
        var lying = new ItemEntity(scene.level, 0, 0, 0, worn.copy());
        lying.setNoGravity(true);
        lying.setPos(Vec3.atBottomCenterOf(scene.cell));
        scene.clearAfterwards(Vec3.atCenterOf(scene.cell));
        helper.assertTrue(scene.level.addFreshEntity(lying), "Could not drop the pickaxe");
        scene.player.setItemInHand(InteractionHand.MAIN_HAND, worn.copy());
        scene.player.setItemInHand(InteractionHand.OFF_HAND, worn.copy());
        var page = scene.open();
        helper.assertTrue(page.crosshair() != null && page.crosshair().kind() == CrosshairKind.ENTITY,
                "The pickaxe is not at the crosshair: " + page.crosshair());
        scene.dispatch(new Arm(page.nonce(), TargetRef.NONE, scene.operation("item_repair", TargetMode.HELD_OFF, 0), 3));
        scene.dispatch(new PresetPick(3));
        var ends = scene.ends(() -> helper.assertTrue(new TwohOverwriteRuntime().writeWithoutContact(scene.player, TouchPress.PLAIN),
                "The slot of a hand waited for a contact"));
        helper.assertTrue(ends.size() == 1 && ends.getFirst().results().getFirst().code() == ResultCode.SUCCESS,
                "The quick write was not done: " + ends);
        helper.assertTrue(scene.player.getOffhandItem().getDamageValue() == 0
                        && scene.player.getMainHandItem().getDamageValue() == 100 && lying.getItem().getDamageValue() == 100,
                "The pin of the other hand left " + scene.player.getOffhandItem().getDamageValue() + " there, "
                        + scene.player.getMainHandItem().getDamageValue() + " in the main hand and "
                        + lying.getItem().getDamageValue() + " on the ground");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_page_answers")
    public static void thePageFollowsWhatItsTargetBecame(GameTestHelper helper) {
        var scene = new Scene(helper);
        scene.clearAfterwards(Vec3.atCenterOf(scene.cell));
        TwohOwnedItems.add(scene.player, Items.COBBLESTONE);
        TwohOwnedItems.add(scene.player, Items.STICK);
        scene.place(Blocks.STONE);
        var block = scene.followed(scene.open(), CROSSHAIR, scene.form(TargetMode.CROSSHAIR, FormKind.BLOCK,
                BuiltInRegistries.BLOCK.getId(Blocks.COBBLESTONE), 1));
        helper.assertTrue(block.initialRow().equals(CROSSHAIR) && block.crosshair() != null && block.crosshair().present()
                        && block.crosshair().snapshot().type().equals(BuiltInRegistries.BLOCK.getKey(Blocks.COBBLESTONE)),
                "After the stone became cobblestone the page shows " + block.initialRow() + ", " + block.crosshair());
        scene.place(Blocks.STONE);
        var item = scene.followed(scene.open(), CROSSHAIR, scene.form(TargetMode.CROSSHAIR, FormKind.ITEM,
                BuiltInRegistries.ITEM.getId(Items.STICK), 1));
        helper.assertTrue(item.initialRow().equals(CROSSHAIR) && item.crosshair() != null && item.crosshair().present()
                        && item.crosshair().kind() == CrosshairKind.ENTITY && item.crosshair().snapshot().item() != null
                        && item.crosshair().snapshot().item().type().equals(BuiltInRegistries.ITEM.getKey(Items.STICK)),
                "After the stone became a stick the page shows " + item.initialRow() + ", " + item.crosshair());
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_page_answers")
    public static void thePageFollowsTheNewBody(GameTestHelper helper) {
        var scene = new Scene(helper);
        var page = scene.openOnMark(EntityType.COW);
        var cow = new TargetRef(TargetKind.MARK, page.marks().getFirst().row());
        var pig = scene.followed(page, cow, scene.being(EntityType.PIG));
        helper.assertTrue(pig.initialRow().equals(cow) && pig.marks().size() == 1 && pig.marks().getFirst().row() == cow.row()
                        && pig.marks().getFirst().snapshot().type().equals(EntityType.getKey(EntityType.PIG)),
                "After the cow became a pig the page shows " + pig.initialRow() + ", " + pig.marks());
        helper.succeed();
    }

    /** The page was renewed for what the target became while he pressed on the one before: he is answered, not ignored. */
    @GameTest(template = "empty", batch = "twoh_page_answers")
    public static void aPressThatCrossedTheRenewalIsAnswered(GameTestHelper helper) {
        var scene = new Scene(helper);
        var page = scene.openOnMark(EntityType.COW);
        var row = new TargetRef(TargetKind.MARK, page.marks().getFirst().row());
        var next = scene.followed(page, row, scene.being(EntityType.PIG));
        var harm = scene.operation("harm", TargetMode.CROSSHAIR, 4);
        var heal = scene.operation("heal", TargetMode.CROSSHAIR, 1);
        var against = scene.quote(next, row, heal).status();
        helper.assertTrue(scene.quote(next, row, harm).status() == Code.OK && against != Code.OK,
                "The unhurt pig can be healed, or not hurt");
        helper.assertValueEqual(scene.refused(page, row, harm).code(), ResultCode.TRY_AGAIN, "What nothing is against");
        helper.assertValueEqual(scene.refused(page, row, heal).code(), ResultCode.refused(against), "What has a reason");
        helper.assertValueEqual(scene.refused(new Arm(page.nonce(), TargetRef.NONE, harm, -1, List.of(row.row())), row).code(),
                ResultCode.TRY_AGAIN, "A list of marks");
        var race = new Request(page.nonce(), row, Action.ARM, new RaceJobs.Swap(new RaceChange.Order(RaceChange.HUMAN,
                ModPlayerPowers.VAMPIRISM.get().getId())), null, -1);
        var ends = scene.ends(() -> scene.dispatch(race));
        helper.assertTrue(ends.size() == 1 && ends.getFirst().results().getFirst().code() == ResultCode.TRY_AGAIN,
                "A change of race: " + ends);
        helper.assertValueEqual(scene.last(OverwritePageUpdatePayload.class).nonce(), next.nonce(),
                "The page he is told of after it");
        helper.succeed();
    }

    /** One of his loaves became a pig, and the book asked for its prices before it knew of the renewed page. */
    @GameTest(template = "empty", batch = "twoh_page_answers")
    public static void aQuestionThatCrossedTheRenewalIsNoBadInput(GameTestHelper helper) {
        var scene = new Scene(helper);
        scene.clearAfterwards(scene.player.position().add(0, 0, 1.5));
        TwohMaterialAreaRuntimeGameTests.giveFullCorpse(scene.player);
        scene.player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.BREAD, 5));
        var page = scene.open();
        var hand = new TargetRef(TargetKind.HELD_MAIN, -1);
        var pig = scene.form(TargetMode.HELD_MAIN, FormKind.ENTITY, BuiltInRegistries.ENTITY_TYPE.getId(EntityType.PIG), 1);
        long price = scene.quote(page, hand, pig).souls();
        long souls = TwohSoulEnergy.get(scene.player);
        var next = scene.followed(page, hand, pig);
        var data = TwohOverwriteRuntime.state(scene.player);
        long badInputAt = data.lastBadPacket;
        scene.dispatch(new OverwriteQuotes.Request(page.nonce(), 90, List.of(new OverwriteQuotes.Selection(hand, pig))));
        helper.assertValueEqual(data.lastBadPacket, badInputAt, "The last bad input after a late question");

        scene.refused(new Arm(page.nonce(), hand, pig, -1), next.initialRow());
        helper.assertTrue(price > 0 && TwohSoulEnergy.get(scene.player) == souls - price
                        && scene.player.getMainHandItem().getCount() == 4,
                "The same press twice for " + price + " souls took " + (souls - TwohSoulEnergy.get(scene.player)) + " and left "
                        + scene.player.getMainHandItem());

        scene.dispatch(new OverwriteQuotes.Request(new SessionNonce(0, 1), 91, List.of()));
        helper.assertTrue(data.lastBadPacket != badInputAt, "The number of no page of his passed for a late question");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_page_answers")
    public static void aPressOnTheBlockIsAnsweredOnTheBeing(GameTestHelper helper) {
        var scene = new Scene(helper);
        scene.clearAfterwards(Vec3.atCenterOf(scene.cell));
        TwohMaterialAreaRuntimeGameTests.giveFullCorpse(scene.player);
        scene.place(Blocks.STONE);
        var page = scene.open();
        var pig = scene.followed(page, CROSSHAIR, scene.being(EntityType.PIG));
        var harden = new Arm(page.nonce(), CROSSHAIR, scene.operation("block_harden", TargetMode.CROSSHAIR, 0), -1);
        helper.assertValueEqual(scene.refused(harden, pig.initialRow()).code(), ResultCode.WRONG_TARGET,
                "The answer on what the block became");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_page_answers")
    public static void thePageGoesOnWithWhatKeepsTheBody(GameTestHelper helper) {
        var scene = new Scene(helper);
        TwohMaterialAreaRuntimeGameTests.giveFullCorpse(scene.player);
        TwohOwnedItems.add(scene.player, Items.STICK);
        var page = scene.openOnMark(EntityType.COW);
        var stick = scene.followed(page, new TargetRef(TargetKind.MARK, page.marks().getFirst().row()),
                scene.form(TargetMode.CROSSHAIR, FormKind.ITEM, BuiltInRegistries.ITEM.getId(Items.STICK), 1));
        helper.assertTrue(stick.restorable().size() == 1
                        && stick.initialRow().equals(stick.restorable().getFirst().target()),
                "After the cow became a stick the page shows " + stick.initialRow() + ", " + stick.restorable());
        var cow = scene.followed(stick, stick.initialRow(), scene.operation("restore_truth", TargetMode.LATEST_DEAD, 0));
        helper.assertTrue(cow.restorable().isEmpty() && cow.marks().size() == 1
                        && cow.initialRow().equals(new TargetRef(TargetKind.MARK, cow.marks().getFirst().row()))
                        && cow.marks().getFirst().snapshot().type().equals(EntityType.getKey(EntityType.COW)),
                "After the stick was the cow again the page shows " + cow.initialRow() + ", " + cow.marks());
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_page_answers")
    public static void aBeingMadeFromABlockIsOnThePage(GameTestHelper helper) {
        var scene = new Scene(helper);
        scene.clearAfterwards(Vec3.atCenterOf(scene.cell));
        TwohMaterialAreaRuntimeGameTests.giveFullCorpse(scene.player);
        scene.place(Blocks.STONE);
        var pig = scene.followed(scene.open(), CROSSHAIR, scene.being(EntityType.PIG));
        helper.assertTrue(pig.marks().size() == 1
                        && pig.initialRow().equals(new TargetRef(TargetKind.MARK, pig.marks().getFirst().row()))
                        && pig.marks().getFirst().snapshot().type().equals(EntityType.getKey(EntityType.PIG)),
                "After the stone became a pig the page shows " + pig.initialRow() + ", " + pig.marks());
        helper.succeed();
    }

    /** Since he saw the price the cow was hurt: healing it costs more, which he is told and does not pay. */
    @GameTest(template = "empty", batch = "twoh_page_answers")
    public static void aPriceThatRoseIsToldAndNotPaid(GameTestHelper helper) {
        var scene = new Scene(helper);
        var page = scene.openOnMark(EntityType.COW);
        var mark = page.marks().getFirst();
        var cow = (LivingEntity) scene.level.getEntity(mark.entityId());
        var target = new TargetRef(TargetKind.MARK, mark.row());
        var heal = scene.operation("heal", TargetMode.CROSSHAIR, 10);
        cow.setHealth(8);
        long shown = scene.quote(page, target, heal).souls();
        cow.setHealth(2);
        long now = scene.quote(page, target, heal).souls();
        helper.assertTrue(shown > 0 && now > shown, "Healing more does not cost more: " + shown + ", " + now);
        var single = new Arm(page.nonce(), target, heal, -1);
        var batch = new Arm(page.nonce(), TargetRef.NONE, heal, -1, List.of(mark.row()));
        for (var press : List.of(single.withShownTotal(shown), batch.withShownRows(Map.of(mark.row(), shown)))) {
            var told = scene.refused(press, target);
            helper.assertTrue(told.code() == ResultCode.PRICE_CHANGED && told.number() != null && told.number() == now
                    && cow.getHealth() == 2, "A press for " + shown + " souls, now " + now + ": " + told + ", " + cow.getHealth());
        }
        long souls = TwohSoulEnergy.get(scene.player);
        var done = scene.ends(() -> scene.dispatch(batch.withShownRows(Map.of(mark.row(), now))));
        helper.assertTrue(done.size() == 1 && done.getFirst().batch() && done.getFirst().results().size() == 1
                        && done.getFirst().results().getFirst().code() == ResultCode.SUCCESS,
                "The answer to a list of one mark does not say that it was one: " + done);
        helper.assertTrue(cow.getHealth() == cow.getMaxHealth() && TwohSoulEnergy.get(scene.player) == souls - now,
                "At the price shown: " + cow.getHealth() + " health, " + (souls - TwohSoulEnergy.get(scene.player)) + " souls");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_page_answers")
    public static void whoRunsFromThePlaceIsSentThereAtThePriceShown(GameTestHelper helper) {
        var scene = new Scene(helper);
        scene.place(Blocks.STONE);
        Vec3 there = Vec3.atBottomCenterOf(scene.cell.above());
        scene.clearAfterwards(there);
        var page = scene.openOnMark(EntityType.IRON_GOLEM);
        var mark = page.marks().getFirst();
        var golem = scene.level.getEntity(mark.entityId());
        var target = new TargetRef(TargetKind.MARK, mark.row());
        var banish = new Operation(scene.index("pos_banish"), TargetMode.CROSSHAIR, 0, -1, -1, false, null, -1,
                new PositionInput.Coordinates(scene.level.dimension().location(), there), -1);
        long shown = scene.quote(page, target, banish).souls();
        golem.setPos(golem.position().add(0, 30, 0));
        long souls = TwohSoulEnergy.get(scene.player);
        var done = scene.ends(() -> scene.dispatch(new Arm(page.nonce(), target, banish, -1).withShownTotal(shown)));
        helper.assertTrue(done.size() == 1 && done.getFirst().results().getFirst().code() == ResultCode.SUCCESS
                        && golem.position().closerThan(there, 0.01), "He is not sent away at the price shown: " + done);
        helper.assertValueEqual(souls - TwohSoulEnergy.get(scene.player), shown, "The souls paid");
        helper.succeed();
    }

    /** More marks than one request holds, all ticked at once: each request is answered with its own rows. */
    @GameTest(template = "empty", batch = "twoh_page_answers")
    public static void everyRequestOfALongBatchIsAnswered(GameTestHelper helper) {
        var scene = new Scene(helper);
        scene.openOnMark(EntityType.COW);
        for (int i = 1; i < 33; i++) {
            scene.mark(EntityType.COW);
        }
        var page = scene.open();
        var rows = page.marks().stream().map(MarkRow::row).sorted().toList();
        helper.assertTrue(rows.size() == 33, "Marked " + rows.size() + " cows");
        page.marks().forEach(mark -> ((LivingEntity) scene.level.getEntity(mark.entityId())).setHealth(5));
        var heal = scene.operation("heal", TargetMode.CROSSHAIR, 1);
        var ends = scene.ends(() -> {
            scene.dispatch(new Arm(page.nonce(), TargetRef.NONE, heal, -1, rows.subList(0, 32)));
            scene.dispatch(new Arm(page.nonce(), TargetRef.NONE, heal, -1, rows.subList(32, 33)));
        });
        helper.assertTrue(ends.size() == 2 && ends.stream().allMatch(OverwriteChargeV2Payload::batch),
                "Two requests got " + ends.size() + " answers to a batch");
        helper.assertValueEqual(ends.stream().flatMap(end -> end.results().stream())
                .filter(result -> result.code() == ResultCode.SUCCESS).map(result -> result.target().target().row()).sorted()
                .toList(), rows, "The rows the answers say are written");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_page_answers")
    public static void aRaceAndAWorldRuleAreBoundToThePriceShown(GameTestHelper helper) {
        var scene = new Scene(helper);
        TwohMaterialAreaRuntimeGameTests.giveFullCorpse(scene.player);
        var page = scene.open();
        long souls = TwohSoulEnergy.get(scene.player);
        var vampire = ModPlayerPowers.VAMPIRISM.get();
        var swap = new RaceJobs.Swap(new RaceChange.Order(RaceChange.HUMAN, vampire.getId()));
        scene.dispatch(new Request(page.nonce(), SELF, Action.PREVIEW, swap, null));
        long price = scene.last(Status.class).souls();
        scene.dispatch(new Request(page.nonce(), SELF, Action.ARM, swap, null, price - 1));
        var told = scene.last(Status.class);
        var body = PowerClass.PLAYER_POWER.attachGet(scene.player);
        helper.assertTrue(told.phase() == Phase.END && told.code() == RaceOverwrites.Code.QUOTE_CHANGED
                        && told.souls() == price && body.getPowerType() == null && TwohSoulEnergy.get(scene.player) == souls,
                "A change of race that costs " + price + ", pressed for one soul less: " + told);

        int rule = WorldRuleViews.definitions().stream().map(WorldRuleDefinition::id).toList()
                .indexOf(TheWorldOverHeavenAddon.id("no_teleport"));
        var order = new WorldOrder(rule, -1, RuleScope.RADIUS, RuleForm.MAINTAINED, 16);
        long opening = TwohWorldRuleOrder.fromWire(WorldRuleViews.definitions(), order).preview(scene.player).openingSouls();
        var world = new Operation(-1, TargetMode.WORLD, 0, -1, -1, false, null, -1);
        var press = new Arm(page.nonce(), new TargetRef(TargetKind.WORLD, -1), world, -1, List.of(), null, order);
        var dearer = scene.ends(() -> scene.dispatch(press.withShownTotal(opening - 1)));
        helper.assertTrue(dearer.size() == 1 && dearer.getFirst().results().getFirst().code() == ResultCode.PRICE_CHANGED
                        && dearer.getFirst().results().getFirst().number() == opening
                        && TwohOverwriteRuntime.state(scene.player).charge == null,
                "A world rule that costs " + opening + ", pressed for one soul less: " + dearer);

        scene.dispatch(new Request(page.nonce(), SELF, Action.ARM, swap, null, price));
        helper.runAfterDelay(SelfOverwriteAct.LONG.chargeTicks() + 1, () -> {
            helper.assertTrue(scene.last(Status.class).code() == RaceOverwrites.Code.OK && body.getPowerType() == vampire
                            && TwohSoulEnergy.get(scene.player) == souls - price,
                    "The change of race at the price shown: " + scene.last(Status.class));
            helper.succeed();
        });
    }

    /** A page opened by a mock player whose Stand looks east at one cell in the air, and what the server sent him. */
    static final class Scene {
        private static final long SOULS = 100_000;
        final GameTestHelper helper;
        final ServerLevel level;
        final TwohMockPlayer player;
        final StandEntity stand;
        final BlockPos cell;
        private final List<CustomPacketPayload> payloads = new ArrayList<>();
        private int request;

        Scene(GameTestHelper helper) {
            this.helper = helper;
            level = helper.getLevel();
            cell = helper.absolutePos(BlockPos.ZERO).offset(7, 12, 0);
            player = new TwohMockPlayer(helper, packet -> {
                if (packet instanceof ClientboundCustomPayloadPacket custom) {
                    payloads.add(custom.payload());
                }
            });
            NetworkRegistry.configureMockConnection(player.connection.getConnection());
            NetworkRegistry.onMinecraftRegister(player.connection.getConnection(), Set.of(OverwriteQuotes.Request.TYPE.id(),
                    OverwriteQuotes.Reply.TYPE.id(), AttributeEditorPayloads.Query.TYPE.id(),
                    AttributeEditorPayloads.Catalogue.TYPE.id(), PastPayloads.Query.TYPE.id(), PastPayloads.Past.TYPE.id()));
            player.setPos(helper.absoluteVec(new Vec3(2.5, 11, 2.5)));
            var power = PowerClass.STAND.attachGet(player);
            var type = TheWorldOverHeavenAddon.TWOH.get();
            power.setStand(type);
            helper.assertTrue(type.summon(player, power), "Could not summon The World Over Heaven");
            stand = power.getSummonedStandEntity();
            TwohSoulEnergy.set(player, SOULS);
            var original = level.getBlockState(cell);
            onEnd(() -> SilentBlocks.set(level, cell, original));
            SilentBlocks.set(level, cell, Blocks.AIR.defaultBlockState());
            look(stand, cell);
        }

        /** Has the Stand look at this cell from the west, 1.2 blocks from it. */
        static void look(StandEntity stand, BlockPos cell) {
            stand.setManuallyControlled(true);
            Vec3 eye = Vec3.atCenterOf(cell).add(-0.5 - 1.2 - stand.getBbWidth() / 2, -0.3, 0);
            stand.setPos(eye.subtract(0, stand.getEyeHeight(), 0));
            stand.setXRot(0);
            stand.setYRot(-90);
            stand.setYHeadRot(-90);
        }

        void onEnd(Runnable cleanup) {
            helper.testInfo.addListener(new GameTestListener() {
                @Override
                public void testStructureLoaded(GameTestInfo test) {}

                @Override
                public void testPassed(GameTestInfo test, GameTestRunner runner) {
                    cleanup.run();
                }

                @Override
                public void testFailed(GameTestInfo test, GameTestRunner runner) {
                    cleanup.run();
                }

                @Override
                public void testAddedForRerun(GameTestInfo test, GameTestInfo rerun, GameTestRunner runner) {}
            });
        }

        void place(Block block) {
            SilentBlocks.set(level, cell, block.defaultBlockState());
        }

        /** What is made at this place goes with the test. */
        void clearAfterwards(Vec3 place) {
            onEnd(() -> level.getEntities((Entity) null, AABB.ofSize(place, 2, 4, 2),
                    entity -> !(entity instanceof Player || entity instanceof StandEntity)).forEach(Entity::discard));
        }

        /** One more being he has marked, in his reach. */
        void mark(EntityType<? extends Mob> type) {
            var being = TwohCreatureTestFixtures.withoutChanceStand(type.create(level));
            being.removeFreeWill();
            being.setNoGravity(true);
            being.setPos(player.position().add(0, 0, 3));
            helper.assertTrue(level.addFreshEntity(being) && OverwriteMarks.contact(player, being), "Could not mark " + being);
        }

        /** The page with one being he has marked. */
        OverwritePagePayload openOnMark(EntityType<? extends Mob> type) {
            clearAfterwards(player.position().add(0, 0, 3));
            mark(type);
            var page = open();
            helper.assertTrue(page.marks().size() == 1, "The page shows other marks: " + page.marks());
            return page;
        }

        /** Runs something while the server has this operation switched off. */
        void switchedOff(String path, Runnable action) {
            var disabled = TwohConfig.value(TwohConfig.DISABLED_OPERATIONS);
            TwohConfig.DISABLED_OPERATIONS.set(List.of(TheWorldOverHeavenAddon.id(path).toString()));
            try {
                action.run();
            } finally {
                TwohConfig.DISABLED_OPERATIONS.set(disabled);
            }
        }

        OverwritePagePayload open() {
            helper.assertTrue(new TwohOverwriteRuntime().openPage(player), "The Truth Page did not open");
            return last(OverwritePagePayload.class);
        }

        Operation operation(String path, TargetMode mode, double magnitude) {
            return new Operation(index(path), mode, magnitude, -1, -1, false, null, -1);
        }

        Operation form(TargetMode mode, FormKind kind, int raw, int count) {
            return new Operation(index("form"), mode, 0, 0, -1, false, new ResultRef(kind, raw, count), -1);
        }

        Operation being(EntityType<?> type) {
            return form(TargetMode.CROSSHAIR, FormKind.ENTITY, BuiltInRegistries.ENTITY_TYPE.getId(type), 1);
        }

        private int index(String path) {
            int index = OverwriteDefinitions.current().indexOf(TheWorldOverHeavenAddon.id(path));
            helper.assertTrue(index >= 0, "The catalogue has no operation " + path);
            return index;
        }

        void dispatch(CustomPacketPayload payload) {
            NetworkRegistry.handleModdedPayload(player.connection, new ServerboundCustomPayloadPacket(payload));
        }

        OverwriteQuotes.Quote quote(OverwritePagePayload page, TargetRef target, Operation operation) {
            int id = ++request;
            dispatch(new OverwriteQuotes.Request(page.nonce(), id, List.of(new OverwriteQuotes.Selection(target, operation))));
            var reply = last(OverwriteQuotes.Reply.class);
            helper.assertTrue(reply != null && reply.requestId() == id && reply.quotes().size() == 1, "No quote: " + reply);
            return reply.quotes().getFirst();
        }

        /** What the server answers to these selections, in their order, asked at once whatever its request limit. */
        List<OverwriteQuotes.Quote> quotes(OverwritePagePayload page, List<OverwriteQuotes.Selection> selections) {
            var out = new ArrayList<OverwriteQuotes.Quote>();
            for (int from = 0; from < selections.size(); from += 32) {
                var asked = selections.subList(from, Math.min(from + 32, selections.size()));
                TwohOverwriteRuntime.state(player).acceptedQuestions.clear();
                TwohOverwriteRuntime.state(player).pricedAreas.clear();
                int id = ++request;
                dispatch(new OverwriteQuotes.Request(page.nonce(), id, asked));
                var reply = last(OverwriteQuotes.Reply.class);
                helper.assertTrue(reply != null && reply.requestId() == id && reply.quotes().size() == asked.size(),
                        "No quotes for " + asked);
                out.addAll(reply.quotes());
            }
            return out;
        }

        /** The answers to what he asks for here: each END the server sends. */
        List<OverwriteChargeV2Payload> ends(Runnable asks) {
            int before = payloads.size();
            asks.run();
            return payloads.subList(before, payloads.size()).stream()
                    .filter(OverwriteChargeV2Payload.class::isInstance).map(OverwriteChargeV2Payload.class::cast)
                    .filter(end -> end.phase() == ChargePhase.END).toList();
        }

        /** Presses the row's button, which is answered once. */
        OverwriteChargeV2Payload press(OverwritePagePayload page, TargetRef target, Operation operation) {
            var answers = ends(() -> dispatch(new Arm(page.nonce(), target, operation, -1)));
            helper.assertTrue(answers.size() == 1, "The press got " + answers.size() + " answers: " + answers);
            return answers.getFirst();
        }

        /** The one answer of a refusal: it names the row and the operation and costs nothing. */
        ChargeResult refusal(List<OverwriteChargeV2Payload> answers, TargetRef target, Operation operation) {
            helper.assertTrue(answers.size() == 1, "A refusal must be told once: " + answers);
            var end = answers.getFirst();
            helper.assertTrue(end.results().size() == 1 && end.results().getFirst().target().target().equals(target)
                            && end.entries().size() == 1 && end.entries().getFirst().cost() == 0
                            && end.entries().getFirst().operationIndex() == operation.operationIndex(),
                    "A refusal must name its row and its operation and cost nothing: " + end);
            return end.results().getFirst();
        }

        /** Presses a row whose write must be refused. */
        ChargeResult refused(OverwritePagePayload page, TargetRef target, Operation operation) {
            return refused(new Arm(page.nonce(), target, operation, -1), target);
        }

        /** A press on this row, alone or in a list of marks, whose write must be refused. */
        ChargeResult refused(Arm press, TargetRef row) {
            long before = TwohSoulEnergy.get(player);
            var refusal = refusal(ends(() -> dispatch(press)), row, press.operation());
            helper.assertValueEqual(TwohSoulEnergy.get(player), before, "The souls after a refused write");
            return refusal;
        }

        /** Writes a change of form and gives the page that goes on with what the target became. */
        OverwritePagePayload followed(OverwritePagePayload page, TargetRef target, Operation form) {
            var end = press(page, target, form);
            helper.assertTrue(end.results().size() == 1 && end.results().getFirst().code() == ResultCode.SUCCESS,
                    "The change of form was not written: " + end);
            var next = last(OverwritePagePayload.class);
            helper.assertTrue(next.renewal() && !next.nonce().equals(page.nonce()), "The page stayed with what is gone");
            return next;
        }

        <T extends CustomPacketPayload> T last(Class<T> type) {
            return payloads.reversed().stream().filter(type::isInstance).map(type::cast).findFirst().orElse(null);
        }
    }
}
