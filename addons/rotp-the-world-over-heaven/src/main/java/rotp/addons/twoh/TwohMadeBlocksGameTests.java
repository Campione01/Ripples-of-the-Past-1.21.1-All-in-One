package rotp.addons.twoh;

import static rotp.addons.twoh.TwohPageAnswersGameTests.CROSSHAIR;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CrossCollisionBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.twoh.TwohErasedUndoGameTests.Scene;
import rotp.addons.twoh.net.OverwriteChargeV2Payload;
import rotp.addons.twoh.net.OverwriteClientPayloads.Arm;
import rotp.addons.twoh.net.OverwriteWire.FormKind;
import rotp.addons.twoh.net.OverwriteWire.Operation;
import rotp.addons.twoh.net.OverwriteWire.ResultCode;

/** A block he makes is like one that somebody has put there: it stands whole, and does what its kind does. */
@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TwohMadeBlocksGameTests {
    /** The end of one scene clears what stands around it, so no two of them share a batch. */
    private static final String BATCH = "twoh_made_blocks";
    /** The server takes ten requests of him in twenty ticks. */
    private static final int NEXT_REQUESTS = 21;

    private TwohMadeBlocksGameTests() {}

    @GameTest(template = "empty", batch = BATCH + "_alive", timeoutTicks = 300)
    public static void whatHeMakesDoesWhatItsKindDoes(GameTestHelper helper) {
        var scene = scene(helper, Items.OAK_FENCE, Items.SAND);
        var level = scene.level;
        var beside = scene.pos.east();
        for (var cell : new BlockPos[] {scene.pos, beside}) {
            for (var wall : new BlockPos[] {cell.below(), cell.north(), cell.south()}) set(scene, wall, Blocks.STONE);
        }
        set(scene, beside.east(), Blocks.STONE);
        helper.startSequence()
                .thenExecute(() -> {
                    set(scene, beside, Blocks.OAK_FENCE);
                    make(scene, Blocks.OAK_FENCE);
                    helper.assertTrue(level.getBlockState(scene.pos).getValue(CrossCollisionBlock.EAST)
                            && level.getBlockState(beside).getValue(CrossCollisionBlock.WEST), "The two fences do not reach for each other");
                    undo(scene);

                    set(scene, beside, Blocks.WATER);
                    make(scene, Blocks.LAVA, Blocks.OBSIDIAN);
                    undo(scene);

                    set(scene, beside, Blocks.AIR);
                    make(scene, Blocks.WATER);
                    set(scene, scene.pos.west(), Blocks.STONE);
                })
                .thenWaitUntil(() -> helper.assertTrue(level.getBlockState(beside).is(Blocks.WATER), "The water does not flow"))
                .thenExecute(() -> undo(scene))
                .thenWaitUntil(() -> helper.assertTrue(level.isEmptyBlock(beside), "The water he took back still flows"))
                .thenExecuteAfter(NEXT_REQUESTS, () -> {
                    set(scene, scene.pos.west(), Blocks.AIR);
                    set(scene, scene.pos.below(), Blocks.AIR);
                    set(scene, scene.pos.below(2), Blocks.STONE);
                    make(scene, Blocks.SAND);
                })
                .thenWaitUntil(() -> helper.assertTrue(level.isEmptyBlock(scene.pos) && level.getBlockState(scene.pos.below()).is(Blocks.SAND),
                        "The sand does not fall"))
                .thenExecute(() -> undo(scene))
                .thenSucceed();
    }

    @GameTest(template = "empty", batch = BATCH + "_whole")
    public static void aDoorAndABedHeMakesStandWhole(GameTestHelper helper) {
        var scene = scene(helper, Items.OAK_DOOR, Items.IRON_DOOR, Items.RED_BED);
        var above = scene.pos.above();
        // A door across his Stand's line of sight.
        scene.author.player.setYRot(Direction.EAST.toYRot());
        set(scene, scene.pos.below(), Blocks.STONE);
        set(scene, above, Blocks.STONE);
        var page = scene.author.openBook(helper);
        scene.author.send(new Arm(page.nonce(), CROSSHAIR, form(Blocks.OAK_DOOR), -1));
        helper.assertValueEqual(scene.author.last(OverwriteChargeV2Payload.class).results().getFirst().code(), ResultCode.POSITION_UNSAFE,
                "A door without room for its upper half");
        scene.assertHolds(Blocks.DIRT, "after a door that did not fit");
        set(scene, above, Blocks.AIR);
        make(scene, Blocks.OAK_DOOR);
        assertDoor(scene, Blocks.OAK_DOOR);
        // The newest row is the first of his list from the next tick on.
        helper.startSequence()
                .thenExecuteAfter(1, () -> {
                    TwohBlockUndoGameTests.faceBlock(helper, scene.author.player, above);
                    scene.write(form(Blocks.IRON_DOOR));
                    assertDoor(scene, Blocks.IRON_DOOR);
                    scene.undo(TwohOverwriteView.authored(scene.author.player).getFirst());
                    assertDoor(scene, Blocks.OAK_DOOR);
                    undo(scene);
                    helper.assertTrue(scene.level.isEmptyBlock(above), "The upper half of the door he took back is still there");

                    TwohBlockUndoGameTests.faceBlock(helper, scene.author.player, scene.pos);
                    set(scene, scene.pos.east(), Blocks.STONE);
                    make(scene, Blocks.RED_BED);
                    var foot = scene.level.getBlockState(scene.pos);
                    var head = scene.level.getBlockState(scene.pos.relative(foot.getValue(BedBlock.FACING)));
                    helper.assertTrue(foot.getValue(BedBlock.PART) == BedPart.FOOT && head.is(Blocks.RED_BED)
                            && head.getValue(BedBlock.PART) == BedPart.HEAD && head.getValue(BedBlock.FACING) == foot.getValue(BedBlock.FACING),
                            "The bed must stand whole where it has room: " + foot + ", " + head);
                    undo(scene);
                    helper.assertValueEqual(scene.count(Blocks.RED_BED), 0, "Halves of the bed he took back");
                })
                .thenSucceed();
    }

    private static Scene scene(GameTestHelper helper, Item... owned) {
        var scene = new Scene(helper);
        for (var item : owned) TwohOwnedItems.add(scene.author.player, item);
        scene.place(Blocks.DIRT.defaultBlockState());
        return scene;
    }

    private static void set(Scene scene, BlockPos cell, Block block) {
        scene.level.setBlock(cell, block.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
    }

    private static void make(Scene scene, Block block) {
        make(scene, block, block);
    }

    private static void make(Scene scene, Block block, Block becomes) {
        scene.write(form(block));
        scene.assertHolds(becomes, "that he made out of dirt");
    }

    private static Operation form(Block block) {
        return TwohAuthorScene.form(FormKind.BLOCK, BuiltInRegistries.BLOCK.getKey(block)).wire(-1);
    }

    private static void undo(Scene scene) {
        scene.undo(scene.row("form"));
        scene.assertHolds(Blocks.DIRT, "after the undo");
        scene.assertUndone();
    }

    private static void assertDoor(Scene scene, Block door) {
        var lower = scene.level.getBlockState(scene.pos);
        var upper = scene.level.getBlockState(scene.pos.above());
        scene.helper.assertTrue(lower.is(door) && upper.is(door) && lower.getValue(DoorBlock.HALF) == DoubleBlockHalf.LOWER
                && upper.equals(lower.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER)) && lower.getValue(DoorBlock.FACING) == Direction.EAST,
                "It must be a whole " + door + ": " + lower + ", " + upper);
    }
}
