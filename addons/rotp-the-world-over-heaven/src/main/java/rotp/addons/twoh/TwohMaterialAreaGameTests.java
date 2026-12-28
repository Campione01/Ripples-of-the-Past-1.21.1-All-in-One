package rotp.addons.twoh;

import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.twoh.overwrite.OverwriteAvailability.Code;
import rotp.addons.twoh.overwrite.OverwriteTargetLock.Resolution;
import rotp.addons.twoh.overwrite.undo.WriteRun;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TwohMaterialAreaGameTests {
    private TwohMaterialAreaGameTests() {}

    @GameTest(template = "empty", batch = "twohMaterialCreation")
    public static void materialItemCreationRequiresTheEmptyFrontCell(GameTestHelper helper) {
        var level = helper.getLevel();
        var actor = new TwohMockPlayer(helper);
        var front = chunkInterior(helper);
        var anchor = front.east();
        var beforeFront = level.getBlockState(front);
        var beforeAnchor = level.getBlockState(anchor);
        ItemEntity created = null;
        try {
            level.setBlockAndUpdate(anchor, Blocks.DIRT.defaultBlockState());
            level.setBlockAndUpdate(front, Blocks.STONE.defaultBlockState());
            TwohOwnedItems.add(actor, Items.STICK);
            var occupied = new Resolution(Code.OK, 1, front, level.getBlockState(front), null);
            helper.assertTrue(TwohItemForms.prepareCreation(actor, occupied, Items.STICK, 1).code() == Code.TARGET_LOST,
                    "MATERIAL_CREATION_USED_OCCUPIED_FRONT");
            level.setBlockAndUpdate(front, Blocks.AIR.defaultBlockState());
            var air = new Resolution(Code.OK, 1, front, level.getBlockState(front), null);
            var plan = TwohItemForms.prepareCreation(actor, air, Items.STICK, 1);
            helper.assertTrue(plan.code() == Code.OK && plan.plan() != null, "Empty front creation refused: " + plan.code());
            var result = plan.plan().commit(actor, air, new WriteRun(actor, TheWorldOverHeavenAddon.id("form"), null));
            created = result.output();
            helper.assertTrue(result.code() == Code.OK && created != null && created.getItem().is(Items.STICK)
                            && created.getItem().getCount() == 1 && created.blockPosition().equals(front)
                            && level.isEmptyBlock(front) && level.getBlockState(anchor).is(Blocks.DIRT),
                    "Empty-cell creation must drop a new ordinary item at that cell and leave the anchor intact");
        } finally {
            if (created != null) created.discard();
            level.setBlockAndUpdate(front, beforeFront);
            level.setBlockAndUpdate(anchor, beforeAnchor);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohMaterialArea")
    public static void materialCubeClampsRadiusAndSkipsUnloadedChunks(GameTestHelper helper) {
        var level = helper.getLevel();
        var center = chunkInterior(helper);
        var cube = TwohMaterialArea.select(level, center, Blocks.STONE, "cube3", 1);
        helper.assertTrue(cube.size() == 27 && cube.contains(center.offset(1, 1, 1)) && !cube.contains(center.east(2)),
                "cube3 under radius 1 must be a 3×3×3 cube, including its corners");
        helper.assertValueEqual(cube.subList(0, 7), List.of(center, center.north(), center.below(),
                center.west(), center.east(), center.above(), center.south()), "Nearest-first cube order and ties");
        helper.assertValueEqual(TwohMaterialArea.select(level, center, Blocks.STONE, "cube1", 8), cube,
                "An allowed radius above the requested shape must not enlarge it");
        helper.assertTrue(TwohMaterialArea.select(level, center, Blocks.STONE, "unknown", 1).isEmpty(),
                "An unknown material shape must not select a coordinate");

        var edge = center.east(7);
        for (int step = 0; step < 64 && loaded(level, edge.east()); step++) {
            edge = edge.east(16);
        }
        var beyond = edge.east();
        helper.assertTrue(loaded(level, edge) && !loaded(level, beyond), "Could not locate a loaded chunk edge");
        var clipped = TwohMaterialArea.select(level, edge, Blocks.STONE, "cube1", 1);
        helper.assertTrue(clipped.size() == 18 && !clipped.contains(beyond) && !loaded(level, beyond),
                "The cube must omit the unloaded face without loading it");
        helper.assertValueEqual(TwohMaterialArea.select(level, edge, Blocks.STONE, "single", 0), List.of(edge),
                "A loaded single selects exactly the anchor");
        helper.assertTrue(TwohMaterialArea.select(level, beyond, Blocks.STONE, "single", 0).isEmpty()
                        && !loaded(level, beyond),
                "An unloaded single must neither select nor load the anchor");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohMaterialArea")
    public static void materialVeinFollowsFaceConnectedSameBlocksAndCapsAt64(GameTestHelper helper) {
        var level = helper.getLevel();
        var anchor = chunkInterior(helper);
        var log = Blocks.OAK_LOG.defaultBlockState();
        var before = new LinkedHashMap<BlockPos, BlockState>();
        try {
            put(level, before, anchor, log);
            put(level, before, anchor.east(), log.setValue(RotatedPillarBlock.AXIS, Direction.Axis.X));
            put(level, before, anchor.east(2), log);
            put(level, before, anchor.west(), Blocks.STONE.defaultBlockState());
            put(level, before, anchor.west(2), log);
            put(level, before, anchor.north().west(), log);
            helper.assertValueEqual(TwohMaterialArea.select(level, anchor, Blocks.OAK_LOG, "vein", 1),
                    List.of(anchor, anchor.east()), "Vein must stop at the allowed radius and compare block type");
            helper.assertValueEqual(TwohMaterialArea.select(level, anchor, Blocks.OAK_LOG, "vein", 2),
                    List.of(anchor, anchor.east(), anchor.east(2)),
                    "Vein must not cross a diagonal or bridge through another block");
            helper.assertTrue(TwohMaterialArea.select(level, anchor, Blocks.STONE, "vein", 2).isEmpty(),
                    "A vein must start at the locked block type");

            for (BlockPos pos : BlockPos.betweenClosed(anchor.offset(-2, -1, -2), anchor.offset(2, 1, 2))) {
                put(level, before, pos.immutable(), log);
            }
            var capped = TwohMaterialArea.select(level, anchor, Blocks.OAK_LOG, "vein", 2);
            helper.assertTrue(capped.size() == 64 && new HashSet<>(capped).size() == 64,
                    "The vein's 75 matching cells must yield exactly 64 unique positions");
            helper.assertValueEqual(capped.subList(0, 7), List.of(anchor, anchor.north(), anchor.below(),
                    anchor.west(), anchor.east(), anchor.above(), anchor.south()), "Nearest-first vein order and ties");
            helper.assertValueEqual(TwohMaterialArea.select(level, anchor, Blocks.OAK_LOG, "vein", 2), capped,
                    "The capped vein selection must be stable");
        } finally {
            before.forEach((pos, state) -> level.setBlock(pos, state, Block.UPDATE_CLIENTS));
        }
        helper.succeed();
    }

    private static BlockPos chunkInterior(GameTestHelper helper) {
        var origin = helper.absolutePos(BlockPos.ZERO);
        return new BlockPos((origin.getX() & ~15) + 8, origin.getY() + 8, (origin.getZ() & ~15) + 8);
    }

    private static boolean loaded(ServerLevel level, BlockPos pos) {
        return level.getChunkSource().getChunkNow(SectionPos.blockToSectionCoord(pos.getX()),
                SectionPos.blockToSectionCoord(pos.getZ())) != null;
    }

    private static void put(ServerLevel level, Map<BlockPos, BlockState> before, BlockPos pos, BlockState state) {
        before.putIfAbsent(pos, level.getBlockState(pos));
        level.setBlock(pos, state, Block.UPDATE_CLIENTS);
    }
}
