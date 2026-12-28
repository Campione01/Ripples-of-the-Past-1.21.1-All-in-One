package rotp.addons.twoh;

import static rotp.addons.twoh.TwohPageAnswersGameTests.CROSSHAIR;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.decoration.Painting;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.twoh.net.OverwriteChargeV2Payload;
import rotp.addons.twoh.net.OverwriteClientPayloads.Arm;
import rotp.addons.twoh.net.OverwriteClientPayloads.EndProcess;
import rotp.addons.twoh.net.OverwritePagePayload;
import rotp.addons.twoh.net.OverwriteWire.FormKind;
import rotp.addons.twoh.net.OverwriteWire.Operation;
import rotp.addons.twoh.net.OverwriteWire.ResultCode;
import rotp.addons.twoh.net.OverwriteWire.TargetKind;
import rotp.addons.twoh.net.OverwriteWire.TargetMode;
import rotp.addons.twoh.net.OverwriteWire.TargetRef;
import rotp.addons.twoh.overwrite.FormTrials;
import rotp.addons.twoh.overwrite.OverwriteAvailability.Code;
import rotp.addons.twoh.overwrite.OverwriteDefinitions;
import rotp.addons.twoh.overwrite.OverwriteMarks;
import rotp.addons.twoh.overwrite.OverwriteOperationDefinition.Shape;
import rotp.addons.twoh.overwrite.conversion.ConversionResult;
import rotp.addons.twoh.overwrite.conversion.ConversionResult.Kind;
import rotp.addons.twoh.overwrite.conversion.ConversionService;
import rotp.addons.twoh.selfoverwrite.SelfOverwriteAct;
import rotp.core.api.entity.PlayerForms;
import rotp.core.api.entity.PlayerVessels;
import rotp.core.api.history.SilentBlocks;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;

/** What a being has become is overwritten like any other thing. The being lives on in it and comes back one step at a time. */
@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TwohVesselReshapeGameTests {
    private static final String BATCH = "twoh_vessel_reshape";
    private static final ConversionResult STONE = block(Blocks.STONE);
    private static final ConversionResult GLASS = block(Blocks.GLASS);
    private static final ConversionResult PLANKS = block(Blocks.OAK_PLANKS);
    private static final ConversionResult STICK = new ConversionResult(Kind.ITEM, BuiltInRegistries.ITEM.getKey(Items.STICK));
    private static final ConversionResult BOAT = new ConversionResult(Kind.OBJECT, EntityType.getKey(EntityType.BOAT));
    private static final ConversionResult PAINTING = new ConversionResult(Kind.OBJECT, EntityType.getKey(EntityType.PAINTING));
    private static final ConversionResult PIG = new ConversionResult(Kind.CREATURE, EntityType.getKey(EntityType.PIG));
    private static final ConversionResult ZOMBIE = new ConversionResult(Kind.CREATURE, EntityType.getKey(EntityType.ZOMBIE));
    private static final ConversionResult DROWNED = new ConversionResult(Kind.CREATURE, EntityType.getKey(EntityType.DROWNED));

    private TwohVesselReshapeGameTests() {}

    @GameTest(template = "empty", batch = BATCH)
    public static void eachUndoGivesTheThingBeforeBack(GameTestHelper helper) {
        var scene = new Scene(helper);
        scene.turnTheCowInto(STONE);
        for (var next : List.of(GLASS, STICK, BOAT, PLANKS)) scene.reshapeInto(next);
        for (var before : List.of(BOAT, STICK, GLASS, STONE)) {
            scene.undo();
            scene.assertIs(before);
            helper.assertValueEqual(scene.page.initialRow(), scene.row(), "The row the page goes on with after the undo");
        }
        scene.undo();
        scene.assertIsTheCow();
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH + "_painting")
    public static void aBeingIsAPaintingOnlyWhereAWallHoldsIt(GameTestHelper helper) {
        var scene = new Scene(helper);
        var writer = scene.writer;
        var wall = writer.cell.east();
        writer.onEnd(() -> SilentBlocks.set(writer.level, wall, Blocks.AIR.defaultBlockState()));
        scene.markTheCow();
        scene.assertNoPainting(new TargetRef(TargetKind.MARK, scene.page.marks().getFirst().row()));
        scene.assertIsTheCow();
        scene.turnTheCowInto(STONE);
        scene.assertNoPainting(CROSSHAIR);
        scene.assertIs(STONE);

        SilentBlocks.set(writer.level, wall, Blocks.STONE.defaultBlockState());
        scene.reshapeInto(PAINTING);
        helper.assertTrue(((Painting) scene.bodies().getFirst()).survives(), "The stone became a painting that falls down");
        scene.undo();
        scene.assertIs(STONE);
        scene.undo();
        scene.assertIsTheCow();
        scene.turnTheCowInto(PAINTING);
        helper.assertTrue(((Painting) scene.bodies().getFirst()).survives(), "The cow became a painting that falls down");
        scene.undo();
        scene.assertIsTheCow();
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 300)
    public static void aTimeThatIsUpTakesItsOwnOverwriteBack(GameTestHelper helper) {
        var scene = new Scene(helper);
        var writer = scene.writer;
        // The thing lies on it, and so does not fall out of sight.
        SilentBlocks.set(writer.level, writer.cell.below(), Blocks.STONE.defaultBlockState());
        writer.onEnd(() -> SilentBlocks.set(writer.level, writer.cell.below(), Blocks.AIR.defaultBlockState()));
        var steps = helper.startSequence();
        for (var thing : List.of(STONE, STICK, BOAT, PIG)) {
            steps.thenExecute(() -> {
                scene.turnTheCowInto(thing, 1);
                if (thing == PIG) ((Mob) scene.bodies().getFirst()).removeFreeWill();
            }).thenExecuteAfter(TwohTimedFormsGameTests.A_SECOND, scene::assertIsTheCow);
        }
        steps.thenExecute(() -> {
            scene.turnTheCowInto(STONE);
            scene.reshapeInto(GLASS, 1);
        }).thenExecuteAfter(TwohTimedFormsGameTests.A_SECOND, () -> {
            scene.assertIs(STONE);
            // What lies on it hides that it is over, and an undo then goes past it.
            scene.page = writer.open();
            scene.reshapeInto(GLASS, 1);
            scene.reshapeInto(PLANKS);
        }).thenExecuteAfter(TwohTimedFormsGameTests.A_SECOND, () -> {
            scene.assertIs(PLANKS);
            scene.undo();
            scene.assertIs(STONE);
            scene.undo();
            scene.assertIsTheCow();
        }).thenSucceed();
    }

    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 100)
    public static void whatTheGameMakesOfAFormEndsWithTheUndo(GameTestHelper helper) {
        var scene = new Scene(helper);
        var writer = scene.writer;
        SilentBlocks.set(writer.level, writer.cell.below(), Blocks.STONE.defaultBlockState());
        writer.onEnd(() -> SilentBlocks.set(writer.level, writer.cell.below(), Blocks.AIR.defaultBlockState()));
        scene.turnTheCowInto(ZOMBIE);
        var zombie = scene.bodies().getFirst();
        var data = zombie.saveWithoutId(new CompoundTag());
        data.putInt("DrownedConversionTime", 1);
        zombie.load(data);
        helper.startSequence()
                .thenWaitUntil(() -> scene.assertIs(DROWNED))
                .thenExecute(() -> helper.assertTrue(FormTrials.makes(writer.level.getServer(), EntityType.ZOMBIE),
                        "Nobody is offered a zombie any more"))
                .thenExecute(() -> {
                    writer.dispatch(new EndProcess(TwohOverwriteView.authored(writer.player).getFirst().id()));
                    scene.assertIsTheCow();
                })
                .thenSucceed();
    }

    @GameTest(template = "empty", batch = BATCH, timeoutTicks = 100)
    public static void aCreatureIsChangedAgainAtItsName(GameTestHelper helper) {
        var scene = new Scene(helper);
        var writer = scene.writer;
        SilentBlocks.set(writer.level, writer.cell.below(), Blocks.STONE.defaultBlockState());
        writer.onEnd(() -> SilentBlocks.set(writer.level, writer.cell.below(), Blocks.AIR.defaultBlockState()));
        scene.turnTheCowInto(PIG);
        scene.changeInto(ZOMBIE, 0);
        scene.undoAtItsName();
        scene.assertIsTheCow();

        scene.turnTheCowInto(PIG);
        var pig = (Mob) scene.bodies().getFirst();
        pig.setHealth(3);
        scene.changeInto(ZOMBIE, 1);
        ((Mob) scene.bodies().getFirst()).removeFreeWill();
        helper.startSequence().thenExecuteAfter(TwohTimedFormsGameTests.A_SECOND, () -> {
            scene.assertIs(PIG);
            var back = (Mob) scene.bodies().getFirst();
            helper.assertTrue(back.getUUID().equals(pig.getUUID()) && back.getHealth() == 3, "The pig is not the one it was: " + back);
            scene.page = writer.open();
            scene.changeInto(STONE, 0);
            scene.page = writer.open();
            scene.undo();
            scene.assertIsTheCow();
        }).thenSucceed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void aBeingIsNotErasedAsTheThingItIs(GameTestHelper helper) {
        var scene = new Scene(helper);
        var player = scene.writer.player;
        helper.assertValueEqual(TwohFistErasure.start(player), TwohFistErasure.Start.STARTED, "Starting the fists");
        scene.turnTheCowInto(STONE);
        scene.assertNotErasable();
        helper.assertTrue(TwohFistErasure.blockHit(scene.writer.stand, scene.writer.cell), "The erasing fist must stop at the stone");
        scene.assertIs(STONE);
        scene.reshapeInto(STICK);
        scene.assertNotErasable();
        helper.assertTrue(TwohFistErasure.entityHit(scene.writer.stand, scene.bodies().getFirst()), "The erasing fist must stop at the stick");
        scene.assertIs(STICK);
        TwohFistErasure.end(player, TwohFistErasure.processId(player));
        scene.undo();
        scene.undo();
        scene.assertIsTheCow();
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void anAreaTakesTheBeingInItAlong(GameTestHelper helper) {
        var scene = new Scene(helper);
        var writer = scene.writer;
        var others = List.of(writer.cell.above(), writer.cell.below());
        scene.turnTheCowInto(STONE);
        for (var other : others) {
            writer.onEnd(() -> SilentBlocks.set(writer.level, other, Blocks.AIR.defaultBlockState()));
            SilentBlocks.set(writer.level, other, Blocks.STONE.defaultBlockState());
        }
        var glass = scene.operation(GLASS);
        int cube = OverwriteDefinitions.current().operation(glass.operationIndex()).shapes().indexOf(Shape.CUBE1);
        scene.follow(CROSSHAIR, new Operation(glass.operationIndex(), glass.targetMode(), 0, cube, -1, false, glass.result(), -1));
        scene.assertIs(GLASS);
        helper.assertTrue(others.stream().allMatch(other -> writer.level.getBlockState(other).is(Blocks.GLASS)), "The area was not written");

        var area = OwnWrites.rows(writer.player).stream().filter(row -> row.kind() == OwnWrites.Kind.COVERED).findFirst().orElseThrow();
        writer.dispatch(new EndProcess(TwohOverwriteView.authoredStateId(area.id())));
        helper.assertTrue(others.stream().allMatch(other -> writer.level.getBlockState(other).is(Blocks.STONE)), "The area was not undone");
        scene.assertIs(GLASS);
        scene.undo();
        scene.assertIs(STONE);
        scene.undo();
        scene.assertIsTheCow();
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH + "_player", timeoutTicks = 200)
    public static void aPlayerWhoIsABlockBecomesACreatureAndGoesBack(GameTestHelper helper) {
        var scene = new TwohAuthorScene(helper);
        TwohOwnedItems.add(scene.author(), Items.STONE);
        var victim = scene.victim(TwohAuthorScene.TARGET);
        scene.write(victim.player(), TwohAuthorScene.form(FormKind.BLOCK, STONE.id()));
        var stone = BlockPos.containing(scene.form(victim.id()).site().position());
        TwohBlockUndoGameTests.faceBlock(helper, scene.author(), stone);
        scene.press(scene.page(), CROSSHAIR, TwohAuthorScene.form(FormKind.ENTITY, PIG.id()));
        helper.startSequence()
                .thenExecuteFor(5, victim::tick)
                .thenExecute(() -> {
                    var player = victim.player();
                    var form = scene.form(victim.id());
                    helper.assertTrue(form.result().equals(PIG) && scene.level.isEmptyBlock(stone)
                                    && player.isAlive() && !player.isSpectator() && !PlayerVessels.isBound(player)
                                    && PlayerForms.form(player).filter(shown -> shown.entityType() == EntityType.PIG).isPresent(),
                            "The player must have left the stone as a pig: " + form + ", spectator=" + player.isSpectator());
                    scene.write(player, new TwohOverwriteOrder(TheWorldOverHeavenAddon.id("restore_truth"), TargetMode.CROSSHAIR,
                            0, "", "", false, form.id()));
                })
                .thenExecuteFor(5, victim::tick)
                .thenExecute(() -> {
                    var player = victim.player();
                    var form = scene.form(victim.id());
                    helper.assertTrue(form.result().equals(STONE)
                                    && scene.level.getBlockState(BlockPos.containing(form.site().position())).is(Blocks.STONE)
                                    && player.isSpectator() && PlayerVessels.isBound(player) && PlayerForms.form(player).isEmpty(),
                            "The player must be the stone again: " + form + ", spectator=" + player.isSpectator());
                    var page = scene.page();
                    scene.press(page, page.restorable().getFirst().target(), new TwohOverwriteOrder(
                            TheWorldOverHeavenAddon.id("restore_truth"), TargetMode.LATEST_DEAD, 0, "", "", false, null));
                    scene.assertFree(victim);
                })
                .thenSucceed();
    }

    @GameTest(template = "empty", batch = BATCH + "_creature", timeoutTicks = 200)
    public static void aPlayerWhoIsACreatureIsChangedAgain(GameTestHelper helper) {
        var scene = new TwohAuthorScene(helper);
        TwohOwnedItems.add(scene.author(), Items.STONE);
        var victim = scene.victim(TwohAuthorScene.TARGET);
        var player = victim.player();
        helper.assertTrue(ConversionService.convert(player, player, PIG, 0, null, () -> true).success(), "He did not make himself a pig");
        scene.write(player, TwohAuthorScene.form(FormKind.ENTITY, ZOMBIE.id()));
        helper.assertTrue(scene.form(victim.id()).result().equals(ZOMBIE)
                && PlayerForms.form(player).filter(shown -> shown.entityType() == EntityType.ZOMBIE).isPresent(), "The pig did not become a zombie");
        scene.write(player, TwohAuthorScene.form(FormKind.BLOCK, STONE.id()));
        helper.startSequence()
                .thenExecuteFor(5, victim::tick)
                .thenExecute(() -> {
                    var binding = PlayerVessels.binding(scene.server, victim.id()).orElseThrow();
                    helper.assertTrue(player.isSpectator() && PlayerForms.form(player).isEmpty()
                                    && binding.owner().equals(scene.owner.id()) && !binding.options().keepPowers(),
                            "The stone he was made must hold him for the one who made it: " + binding);
                    helper.assertTrue(ConversionService.restore(scene.author(), scene.form(victim.id()).id(), () -> true).success(),
                            "The stone is not undone");
                })
                .thenExecuteFor(5, victim::tick)
                .thenExecute(() -> {
                    var own = ConversionService.recordsFor(player);
                    helper.assertTrue(own.size() == 1 && own.getFirst().result().equals(PIG) && !player.isSpectator() && !PlayerVessels.isBound(player)
                                    && PlayerForms.form(player).filter(shown -> shown.entityType() == EntityType.PIG).isPresent(),
                            "He must be the pig he had made himself: " + own + ", " + PlayerForms.form(player));
                    helper.assertTrue(ConversionService.restore(player, own.getFirst().id(), () -> true).success(), "The pig is not undone");
                    scene.assertFree(victim);
                })
                .thenSucceed();
    }

    @GameTest(template = "empty", batch = BATCH + "_self", timeoutTicks = 200)
    public static void asAnItemHeCallsHisStandAndUndoesIt(GameTestHelper helper) {
        var scene = new TwohAuthorScene(helper);
        var himself = new TargetRef(TargetKind.SELF, -1);
        scene.press(scene.page(), himself, new TwohOverwriteOrder(TheWorldOverHeavenAddon.id("form"), TargetMode.SELF, 0, "", "", false,
                null, new TwohOverwriteOrder.ResultSelection(FormKind.ITEM, STICK.id(), 1)));
        var power = StandPower.get(scene.author());
        var made = new ArrayList<Entity>();
        helper.startSequence()
                .thenExecuteFor(SelfOverwriteAct.LONG.chargeTicks() + 1, scene.owner::tick)
                .thenExecute(() -> {
                    var form = scene.form(scene.owner.id());
                    helper.assertTrue(form != null && form.result().equals(STICK) && PlayerVessels.isBound(scene.author()),
                            "He did not become the stick: " + form);
                    made.add(scene.loaded(form.site().entity()));
                    power.getPowerType().forceUnsummon(scene.author(), power);
                    // The stick does not stay where he was.
                    made.getFirst().setPos(made.getFirst().position().add(2, 0, 2));
                })
                .thenExecuteFor(5, scene.owner::tick)
                .thenExecute(() -> helper.assertTrue(!power.isSummoned() && power.canUsePower()
                        && power.getPowerType().summon(scene.author(), power), "His Stand does not come to the stick"))
                .thenExecuteFor(5, scene.owner::tick)
                .thenExecute(() -> {
                    var stick = made.getFirst();
                    var stand = power.getSummonedStandEntity();
                    helper.assertTrue(stand != null && stand.distanceTo(stick) < 3, "His Stand must stand by the stick " + stick + ": " + stand);
                    var page = scene.page();
                    var row = page.self().snapshot().states().stream()
                            .filter(state -> state.operation().equals(TheWorldOverHeavenAddon.id("form"))).findFirst().orElseThrow();
                    TwohOverwriteWrites.arm(scene.author(), new Arm(page.nonce(), himself, new Operation(OverwriteDefinitions.current()
                            .indexOf(TheWorldOverHeavenAddon.id("restore_truth")), TargetMode.SELF, 0, -1, -1, false, null, row.index()), -1));
                    helper.assertTrue(TwohOverwriteCharges.speaking(scene.author()) && stand.getCurStandAction() instanceof TwohSelfStrike,
                            "He is a stick, and his Stand does not strike it: " + stand.getCurStandAction());
                })
                .thenExecuteFor(SelfOverwriteAct.LONG.chargeTicks() + 1, scene.owner::tick)
                .thenExecute(() -> {
                    var stick = made.getFirst();
                    scene.assertFree(scene.owner);
                    helper.assertTrue(stick.isRemoved() && scene.author().distanceTo(stick) < 2,
                            "He must stand where the stick was, and it must be gone: " + scene.author() + ", " + stick);
                })
                .thenSucceed();
    }

    @GameTest(template = "empty", batch = BATCH + "_own_form", timeoutTicks = 200)
    public static void whatHeWritesOnTheThingHeIsHeWritesOnHimself(GameTestHelper helper) {
        var scene = new TwohAuthorScene(helper);
        var author = scene.author();
        var glass = new ConversionResult(Kind.ITEM, BuiltInRegistries.ITEM.getKey(Items.GLASS));
        TwohOwnedItems.add(author, Items.GLASS);
        // Away from the wall, with room for his Stand before him.
        author.setPos(helper.absoluteVec(Vec3.atBottomCenterOf(TwohAuthorScene.TARGET)));
        scene.press(scene.page(), new TargetRef(TargetKind.SELF, -1), new TwohOverwriteOrder(TheWorldOverHeavenAddon.id("form"),
                TargetMode.SELF, 0, "", "", false, null, new TwohOverwriteOrder.ResultSelection(FormKind.ITEM, STICK.id(), 1)));
        helper.startSequence()
                .thenExecuteFor(SelfOverwriteAct.LONG.chargeTicks() + 5, scene.owner::tick)
                .thenExecute(() -> {
                    var form = scene.form(scene.owner.id());
                    helper.assertTrue(form != null && form.result().equals(STICK), "He did not become the stick: " + form);
                    // He floats above what he is and looks down at it.
                    author.setXRot(90);
                    var stand = StandPower.get(author).getSummonedStandEntity();
                    var page = scene.page();
                    scene.owner.drain(OverwriteChargeV2Payload.class);
                    scene.press(page, CROSSHAIR, TwohAuthorScene.form(FormKind.ITEM, glass.id()));
                    helper.assertTrue(TwohOverwriteCharges.speaking(author) && stand.getCurStandAction() instanceof TwohSelfStrike,
                            "He writes on the stick he is, and his Stand does not strike it: " + page.crosshair() + ", "
                                    + scene.owner.drain(OverwriteChargeV2Payload.class));
                })
                .thenExecuteFor(SelfOverwriteAct.LONG.chargeTicks() - 1, scene.owner::tick)
                .thenExecute(() -> helper.assertTrue(TwohOverwriteCharges.speaking(author)
                        && scene.form(scene.owner.id()).result().equals(STICK), "He was written on before he had spoken"))
                .thenExecuteFor(3, scene.owner::tick)
                .thenExecute(() -> helper.assertTrue(!TwohOverwriteCharges.speaking(author)
                        && scene.form(scene.owner.id()).result().equals(glass), "He is no glass: " + scene.form(scene.owner.id())))
                .thenSucceed();
    }

    private static ConversionResult block(Block block) {
        return ConversionResult.block(block.defaultBlockState());
    }

    /** A writer whose page stays open on what a cow has become before his Stand. */
    private static final class Scene {
        private final GameTestHelper helper;
        private final TwohPageAnswersGameTests.Scene writer;
        private final UUID cow;
        private OverwritePagePayload page;

        Scene(GameTestHelper helper) {
            this.helper = helper;
            writer = new TwohPageAnswersGameTests.Scene(helper);
            TwohMaterialAreaRuntimeGameTests.giveFullCorpse(writer.player);
            TwohSoulEnergy.set(writer.player, 10_000_000);
            for (var item : List.of(Items.STONE, Items.GLASS, Items.OAK_PLANKS, Items.STICK)) TwohOwnedItems.add(writer.player, item);
            writer.clearAfterwards(Vec3.atCenterOf(writer.cell));
            var being = EntityType.COW.create(writer.level);
            being.removeFreeWill();
            being.setNoGravity(true);
            being.setPos(Vec3.atBottomCenterOf(writer.cell));
            TwohTestIsolation.of(helper).guard(being);
            helper.assertTrue(writer.level.addFreshEntity(being), "There is no cow");
            cow = being.getUUID();
        }

        void turnTheCowInto(ConversionResult thing) {
            turnTheCowInto(thing, 0);
        }

        void markTheCow() {
            helper.assertTrue(OverwriteMarks.contact(writer.player, (Cow) writer.level.getEntity(cow)), "Could not mark the cow");
            page = writer.open();
        }

        void assertNoPainting(TargetRef row) {
            var painting = operation(PAINTING);
            helper.assertValueEqual(writer.quote(page, row, painting).status(), Code.POSITION_UNSAFE, "What the page says of a painting in the open air");
            helper.assertValueEqual(writer.refused(page, row, painting).code(), ResultCode.POSITION_UNSAFE, "The answer to the press");
        }

        void turnTheCowInto(ConversionResult thing, int seconds) {
            markTheCow();
            follow(new TargetRef(TargetKind.MARK, page.marks().getFirst().row()),
                    TwohTimedFormsGameTests.seconds(operation(thing), seconds));
            assertIs(thing);
            page = writer.open();
        }

        void reshapeInto(ConversionResult thing) {
            reshapeInto(thing, 0);
        }

        void reshapeInto(ConversionResult thing, int seconds) {
            write(CROSSHAIR, thing, seconds);
        }

        /** What he does with the creature the cow is by now. */
        void changeInto(ConversionResult thing, int seconds) {
            write(new TargetRef(TargetKind.MARK, page.marks().getFirst().row()), thing, seconds);
        }

        void undoAtItsName() {
            var mark = page.marks().getFirst();
            var state = mark.snapshot().states().stream()
                    .filter(row -> row.operation().equals(TheWorldOverHeavenAddon.id("form"))).findFirst().orElseThrow();
            follow(new TargetRef(TargetKind.MARK, mark.row()), new Operation(OverwriteDefinitions.current()
                    .indexOf(TheWorldOverHeavenAddon.id("restore_truth")), TargetMode.CROSSHAIR, 0, -1, -1, false, null, state.index()));
        }

        private void write(TargetRef row, ConversionResult thing, int seconds) {
            var form = TwohTimedFormsGameTests.seconds(operation(thing), seconds);
            var quote = writer.quote(page, row, form);
            long before = TwohSoulEnergy.get(writer.player);
            follow(row, form);
            helper.assertTrue(quote.status() == Code.OK && quote.souls() > 0
                    && before - TwohSoulEnergy.get(writer.player) == quote.souls(), "He must pay what the page said: " + quote);
            assertIs(thing);
        }

        void undo() {
            long before = TwohSoulEnergy.get(writer.player);
            follow(row(), writer.operation("restore_truth", TargetMode.LATEST_DEAD, 0));
            helper.assertValueEqual(TwohSoulEnergy.get(writer.player), before, "The souls after an undo");
        }

        TargetRef row() {
            return page.restorable().getFirst().target();
        }

        void follow(TargetRef target, Operation operation) {
            // All of this happens in one tick, faster than the server lets a hand press.
            TwohOverwriteRuntime.state(writer.player).acceptedRequests.clear();
            page = writer.followed(page, target, operation);
        }

        Operation operation(ConversionResult thing) {
            return switch (thing.kind()) {
                case BLOCK -> writer.form(TargetMode.CROSSHAIR, FormKind.BLOCK,
                        BuiltInRegistries.BLOCK.getId(BuiltInRegistries.BLOCK.get(thing.id())), 1);
                case ITEM -> writer.form(TargetMode.CROSSHAIR, FormKind.ITEM,
                        BuiltInRegistries.ITEM.getId(BuiltInRegistries.ITEM.get(thing.id())), 1);
                case CREATURE, OBJECT -> writer.being(BuiltInRegistries.ENTITY_TYPE.get(thing.id()));
            };
        }

        void assertNotErasable() {
            var erase = writer.operation("erase", TargetMode.CROSSHAIR, 0);
            helper.assertValueEqual(writer.quote(page, CROSSHAIR, erase).status(), Code.BEING_INSIDE, "What the page says of erasing it");
            helper.assertValueEqual(writer.refused(page, CROSSHAIR, erase).code(), ResultCode.BEING_INSIDE, "The answer to the press");
        }

        /** This one thing, no second body beside it, and one row on his list. */
        void assertIs(ConversionResult thing) {
            var state = writer.level.getBlockState(writer.cell);
            var bodies = bodies();
            var forms = ConversionService.recordsFor(writer.player);
            boolean there = switch (thing.kind()) {
                case BLOCK -> block(state.getBlock()).equals(thing) && bodies.isEmpty();
                case ITEM -> state.isAir() && bodies.size() == 1 && bodies.getFirst() instanceof ItemEntity drop
                        && drop.getItem().is(BuiltInRegistries.ITEM.get(thing.id()));
                case CREATURE, OBJECT -> state.isAir() && bodies.size() == 1
                        && EntityType.getKey(bodies.getFirst().getType()).equals(thing.id());
            };
            helper.assertTrue(there && forms.size() == 1 && forms.getFirst().subject().equals(cow) && forms.getFirst().result().equals(thing),
                    "The cow must be " + thing + " and nothing else, but there are " + state + " and " + bodies + ", on his list " + forms);
        }

        void assertIsTheCow() {
            helper.assertTrue(writer.level.getEntity(cow) instanceof Cow back && back.isAlive() && bodies().equals(List.of(back))
                            && writer.level.isEmptyBlock(writer.cell) && ConversionService.recordsFor(writer.player).isEmpty(),
                    "The cow must be itself again and nothing else: " + bodies() + ", " + writer.level.getBlockState(writer.cell));
        }

        private List<Entity> bodies() {
            return writer.level.getEntities((Entity) null, AABB.ofSize(Vec3.atCenterOf(writer.cell), 2, 4, 2),
                    entity -> !(entity instanceof Player || entity instanceof StandEntity));
        }
    }
}
