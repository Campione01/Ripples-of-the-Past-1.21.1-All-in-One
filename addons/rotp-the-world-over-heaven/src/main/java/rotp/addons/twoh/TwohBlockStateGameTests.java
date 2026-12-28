package rotp.addons.twoh;

import java.util.Arrays;
import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FurnaceBlock;
import net.minecraft.world.level.block.LeverBlock;
import net.minecraft.world.level.block.PitcherCropBlock;
import net.minecraft.world.level.block.RedstoneLampBlock;
import net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.AttachFace;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.twoh.TwohErasedUndoGameTests.Scene;
import rotp.addons.twoh.net.OverwriteChargeV2Payload;
import rotp.addons.twoh.net.OverwriteClientPayloads;
import rotp.addons.twoh.net.OverwriteQuotes;
import rotp.addons.twoh.net.OverwriteQuotes.Selection;
import rotp.addons.twoh.net.OverwriteWire.Operation;
import rotp.addons.twoh.net.OverwriteWire.ResultCode;
import rotp.addons.twoh.net.OverwriteWire.SessionNonce;
import rotp.addons.twoh.net.OverwriteWire.TargetKind;
import rotp.addons.twoh.net.OverwriteWire.TargetMode;
import rotp.addons.twoh.net.OverwriteWire.TargetRef;
import rotp.addons.twoh.overwrite.blockstate.BlockFact;
import rotp.addons.twoh.overwrite.undo.UndoFixtures;
import rotp.core.block.WoodenCoffinBlock;
import rotp.core.init.ModBlocks;

/** How a block is right now, written from the book: it stays the block it is, and his list or its own page takes the word back. */
@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TwohBlockStateGameTests {
    /** Each test alone, as those of {@link TwohErasedUndoGameTests}. */
    private static final String BATCH = "twoh_block_state";
    private static final int SILENT = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;
    private static final TargetRef AIMED = new TargetRef(TargetKind.CROSSHAIR, -1);

    private TwohBlockStateGameTests() {}

    @GameTest(template = "empty", batch = BATCH + "_door")
    public static void bothHalvesOfADoorOpenAndShutTogether(GameTestHelper helper) {
        var scene = new Scene(helper);
        door(scene);
        costs(scene, 4, order("block_open", "", "open"));
        assertOpen(scene, true);
        scene.undo(scene.row("block_open"));
        assertOpen(scene, false);
        scene.assertUndone();
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH + "_field")
    public static void aFieldRipensAtOnceAndGoesBackAfterARestart(GameTestHelper helper) {
        var scene = new Scene(helper);
        var sown = Blocks.WHEAT.defaultBlockState().setValue(CropBlock.AGE, 4);
        var ripe = sown.setValue(CropBlock.AGE, CropBlock.MAX_AGE);
        var field = BlockPos.betweenClosedStream(scene.pos.offset(-1, 0, -1), scene.pos.offset(1, 0, 1)).map(BlockPos::immutable).toList();
        for (var cell : field) {
            scene.level.setBlock(cell.below(), Blocks.FARMLAND.defaultBlockState(), SILENT);
            scene.level.setBlock(cell, sown, SILENT);
        }
        // The middle one of a field is seen only from above.
        var eye = scene.pos.getCenter().add(0, 2, 0);
        scene.stand().setPos(eye.subtract(0, scene.stand().getEyeHeight(), 0));
        scene.stand().setXRot(90);

        var page = scene.author.openBook(helper);
        scene.author.send(new OverwriteQuotes.Request(page.nonce(), 1, List.of(new Selection(AIMED, order("block_ripe", "", "ripe")),
                new Selection(AIMED, order("block_ripe", "cube1", "ripe")))));
        helper.assertValueEqual(scene.author.last(OverwriteQuotes.Reply.class).quotes().stream().map(OverwriteQuotes.Quote::souls).toList(),
                List.of(1L, 12L), "The price of one plant and of the whole field");
        costs(scene, 12, order("block_ripe", "cube1", "ripe"));
        helper.assertTrue(field.stream().allMatch(cell -> scene.level.getBlockState(cell) == ripe), "The field is not ripe");
        UndoFixtures.restart(scene.level);
        scene.undo(scene.row("block_ripe"));
        helper.assertTrue(field.stream().allMatch(cell -> scene.level.getBlockState(cell) == sown), "The field is not as it was");
        scene.assertUndone();
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH + "_lamp", timeoutTicks = 100)
    public static void aLampStaysLitUntilSomethingWakesIt(GameTestHelper helper) {
        var scene = new Scene(helper);
        var lamps = List.of(scene.pos, scene.pos.south());
        lamps.forEach(lamp -> scene.level.setBlock(lamp, Blocks.REDSTONE_LAMP.defaultBlockState(), SILENT));
        for (var lamp : lamps) {
            TwohBlockUndoGameTests.faceBlock(helper, scene.author.player, lamp);
            costs(scene, 2, order("block_lit", "", "lit"));
        }
        helper.startSequence()
                .thenExecuteAfter(10, () -> {
                    assertLit(scene, lamps.getFirst(), true);
                    assertLit(scene, lamps.getLast(), true);
                    scene.level.setBlockAndUpdate(lamps.getFirst().above(), Blocks.STONE.defaultBlockState());
                })
                .thenExecuteAfter(10, () -> {
                    assertLit(scene, lamps.getFirst(), false);
                    assertLit(scene, lamps.getLast(), true);
                })
                .thenSucceed();
    }

    @GameTest(template = "empty", batch = BATCH + "_furnace", timeoutTicks = 100)
    public static void aFurnaceBurnsWithoutFuelUntilItIsTakenBack(GameTestHelper helper) {
        var scene = new Scene(helper);
        scene.place(Blocks.FURNACE.defaultBlockState());
        ((AbstractFurnaceBlockEntity) scene.level.getBlockEntity(scene.pos)).setItem(0, new ItemStack(Items.RAW_IRON));
        costs(scene, 3, order("block_lit", "", "lit"));
        helper.startSequence()
                .thenExecuteAfter(20, () -> {
                    helper.assertTrue(scene.level.getBlockState(scene.pos).getValue(FurnaceBlock.LIT) && furnaceTicks(scene, "BurnTime") > 1000
                            && furnaceTicks(scene, "CookTime") >= 15, "The furnace does not smelt");
                    scene.undo(scene.row("block_lit"));
                    helper.assertTrue(!scene.level.getBlockState(scene.pos).getValue(FurnaceBlock.LIT) && furnaceTicks(scene, "BurnTime") == 0,
                            "The furnace still burns");
                    helper.assertTrue(((AbstractFurnaceBlockEntity) scene.level.getBlockEntity(scene.pos)).getItem(0).is(Items.RAW_IRON),
                            "The iron is gone");
                    scene.assertUndone();
                })
                .thenSucceed();
    }

    @GameTest(template = "empty", batch = BATCH + "_changed")
    public static void aDoorThatSomebodyOpenedMeanwhileCostsNothing(GameTestHelper helper) {
        var scene = new Scene(helper);
        door(scene);
        var page = scene.author.openBook(helper);
        var open = order("block_open", "", "open");
        scene.author.send(new OverwriteQuotes.Request(page.nonce(), 1, List.of(new Selection(AIMED, open))));
        helper.assertValueEqual(scene.author.last(OverwriteQuotes.Reply.class).quotes().getFirst().souls(), 4L, "The price of the shut door");
        var state = scene.level.getBlockState(scene.pos);
        ((DoorBlock) state.getBlock()).setOpen(null, scene.level, state, scene.pos, true);
        assertAnswer(scene, page.nonce(), open, ResultCode.ALREADY_EXISTS);
        assertOpen(scene, true);
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH + "_page")
    public static void whatHeWroteOnABlockIsTakenBackOnItsOwnPage(GameTestHelper helper) {
        var scene = new Scene(helper);
        scene.place(Blocks.REDSTONE_LAMP.defaultBlockState());
        scene.write(order("block_lit", "", "lit"));
        var page = scene.author.openBook(helper);
        var rows = page.crosshair().snapshot().states();
        helper.assertTrue(rows.size() == 1 && rows.getFirst().operation().equals(TheWorldOverHeavenAddon.id("block_lit")),
                "What the lamp's page shows: " + rows);
        // The words of an operation are its options, and the amount is the place of the word that was true before.
        helper.assertValueEqual(List.of(rows.getFirst().parameters().optionIndex(), (int) rows.getFirst().parameters().magnitude()),
                List.of(BlockFact.LIT.words().indexOf("lit"), BlockFact.LIT.words().indexOf("dark")), "The word written and the one before");
        assertAnswer(scene, page.nonce(), TwohBlockUndoGameTests.operation("restore_truth", rows.getFirst().index()), ResultCode.SUCCESS);
        assertLit(scene, scene.pos, false);
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH + "_erased")
    public static void aWordTakenBackBeneathAnErasureIsNotThereWhenTheBlockReturns(GameTestHelper helper) {
        var scene = new Scene(helper);
        scene.place(Blocks.REDSTONE_LAMP.defaultBlockState());
        scene.write(order("block_lit", "", "lit"));
        scene.write(TwohBlockUndoGameTests.operation("erase", -1));
        scene.undo(scene.row("block_lit"));
        helper.assertTrue(scene.author.told("gui.rotp_twoh.external.superseded") && scene.level.isEmptyBlock(scene.pos),
                "He was not told that the lamp was erased since");
        scene.undo(scene.row("erase"));
        assertLit(scene, scene.pos, false);
        scene.assertUndone();
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH + "_coffin")
    public static void anotherModsBlockSaysOnlyWhatThereIsAWordFor(GameTestHelper helper) {
        var scene = new Scene(helper);
        var head = scene.pos.east();
        var foot = ModBlocks.WOODEN_COFFIN_OAK.get(DyeColor.RED).get().defaultBlockState().setValue(WoodenCoffinBlock.FACING, Direction.EAST)
                .setValue(BedBlock.PART, BedPart.FOOT).setValue(WoodenCoffinBlock.CLOSED, true);
        scene.place(foot);
        scene.level.setBlock(head, foot.setValue(BedBlock.PART, BedPart.HEAD), SILENT);
        helper.assertValueEqual(Arrays.stream(BlockFact.values()).filter(fact -> fact.now(foot) != null).toList(),
                List.of(BlockFact.FACING), "What a coffin says of itself");
        assertAnswer(scene, scene.author.openBook(helper).nonce(), order("block_open", "", "open"), ResultCode.WRONG_TARGET);

        scene.write(order("block_facing", "", "west"));
        var turned = foot.setValue(WoodenCoffinBlock.FACING, Direction.WEST);
        helper.assertValueEqual(List.of(scene.level.getBlockState(scene.pos), scene.level.getBlockState(head)),
                List.of(turned.setValue(BedBlock.PART, BedPart.HEAD), turned), "The coffin turned round in its two places");
        scene.undo(scene.row("block_facing"));
        helper.assertValueEqual(List.of(scene.level.getBlockState(scene.pos), scene.level.getBlockState(head)),
                List.of(foot, foot.setValue(BedBlock.PART, BedPart.HEAD)), "The coffin as it lay before");
        scene.assertUndone();
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH + "_chest")
    public static void twoChestsInOneTurnRoundWithAllTheyHold(GameTestHelper helper) {
        var scene = new Scene(helper);
        var beside = scene.pos.north();
        var left = Blocks.CHEST.defaultBlockState().setValue(ChestBlock.FACING, Direction.WEST).setValue(ChestBlock.TYPE, ChestType.LEFT);
        var right = left.setValue(ChestBlock.TYPE, ChestType.RIGHT);
        scene.place(left);
        scene.level.setBlock(beside, right, SILENT);
        scene.fill(scene.pos);
        scene.fill(beside);
        scene.write(order("block_facing", "", "east"));
        helper.assertValueEqual(List.of(scene.level.getBlockState(scene.pos), scene.level.getBlockState(beside)),
                List.of(right.setValue(ChestBlock.FACING, Direction.EAST), left.setValue(ChestBlock.FACING, Direction.EAST)),
                "Both chests, turned round");
        scene.assertFull(scene.pos);
        scene.assertFull(beside);
        scene.undo(scene.row("block_facing"));
        helper.assertValueEqual(List.of(scene.level.getBlockState(scene.pos), scene.level.getBlockState(beside)), List.of(left, right),
                "Both chests as they stood before");
        scene.assertFull(scene.pos);
        scene.assertFull(beside);
        scene.assertUndone();
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH + "_pitcher")
    public static void aPitcherPlantGrowsItsUpperHalfAndLosesItAgain(GameTestHelper helper) {
        var scene = new Scene(helper);
        var young = Blocks.PITCHER_CROP.defaultBlockState().setValue(PitcherCropBlock.AGE, 1);
        var grown = young.setValue(PitcherCropBlock.AGE, PitcherCropBlock.MAX_AGE);
        scene.level.setBlock(scene.pos.below(), Blocks.FARMLAND.defaultBlockState(), SILENT);
        scene.place(young);
        scene.write(order("block_ripe", "", "ripe"));
        helper.assertValueEqual(List.of(scene.level.getBlockState(scene.pos), scene.level.getBlockState(scene.pos.above())),
                List.of(grown, grown.setValue(PitcherCropBlock.HALF, DoubleBlockHalf.UPPER)), "The grown plant");
        scene.undo(scene.row("block_ripe"));
        helper.assertTrue(scene.level.getBlockState(scene.pos) == young && scene.level.isEmptyBlock(scene.pos.above()),
                "The plant is not young again");
        scene.assertUndone();
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH + "_lever", timeoutTicks = 100)
    public static void whatStandsBesideALeverHearsOfIt(GameTestHelper helper) {
        var scene = new Scene(helper);
        var lamp = scene.pos.below();
        scene.level.setBlock(lamp, Blocks.REDSTONE_LAMP.defaultBlockState(), SILENT);
        scene.place(Blocks.LEVER.defaultBlockState().setValue(LeverBlock.FACE, AttachFace.FLOOR));
        scene.write(order("block_power", "", "on"));
        assertLit(scene, lamp, true);
        scene.undo(scene.row("block_power"));
        helper.startSequence()
                .thenWaitUntil(() -> assertLit(scene, lamp, false))
                .thenExecute(scene::assertUndone)
                .thenSucceed();
    }

    static Operation order(String operation, String shape, String word) {
        return new TwohOverwriteOrder(TheWorldOverHeavenAddon.id(operation), TargetMode.CROSSHAIR, 0, shape, word, false, null).wire(-1);
    }

    /** An iron door on stone, shut, its lower half before the Stand. */
    private static void door(Scene scene) {
        var lower = Blocks.IRON_DOOR.defaultBlockState().setValue(DoorBlock.FACING, Direction.EAST);
        scene.level.setBlock(scene.pos.below(), Blocks.STONE.defaultBlockState(), SILENT);
        scene.place(lower);
        scene.level.setBlock(scene.pos.above(), lower.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER), SILENT);
    }

    private static void costs(Scene scene, long price, Operation operation) {
        long souls = TwohSoulEnergy.get(scene.author.player);
        scene.write(operation);
        scene.helper.assertValueEqual(souls - TwohSoulEnergy.get(scene.author.player), price, "The souls it took");
    }

    /** A refusal or an undo: it takes no souls, and nothing of his is left on the list. */
    private static void assertAnswer(Scene scene, SessionNonce page, Operation operation, ResultCode code) {
        long souls = TwohSoulEnergy.get(scene.author.player);
        scene.author.send(new OverwriteClientPayloads.Arm(page, AIMED, operation, -1));
        var answer = scene.author.last(OverwriteChargeV2Payload.class);
        scene.helper.assertTrue(answer != null && answer.results().size() == 1 && answer.results().getFirst().code() == code,
                "The answer has to be " + code + ": " + answer);
        scene.helper.assertValueEqual(TwohSoulEnergy.get(scene.author.player), souls, "Souls after " + code);
        scene.assertUndone();
    }

    private static void assertOpen(Scene scene, boolean open) {
        var halves = List.of(scene.level.getBlockState(scene.pos), scene.level.getBlockState(scene.pos.above()));
        scene.helper.assertTrue(halves.stream().allMatch(half -> half.is(Blocks.IRON_DOOR) && half.getValue(DoorBlock.OPEN) == open),
                "The door has to be " + (open ? "open: " : "shut: ") + halves);
    }

    private static void assertLit(Scene scene, BlockPos lamp, boolean lit) {
        BlockState state = scene.level.getBlockState(lamp);
        scene.helper.assertTrue(state.is(Blocks.REDSTONE_LAMP) && state.getValue(RedstoneLampBlock.LIT) == lit,
                "The lamp at " + lamp + " has to be " + (lit ? "lit: " : "dark: ") + state);
    }

    private static int furnaceTicks(Scene scene, String name) {
        return scene.level.getBlockEntity(scene.pos).saveWithoutMetadata(scene.level.registryAccess()).getInt(name);
    }
}
