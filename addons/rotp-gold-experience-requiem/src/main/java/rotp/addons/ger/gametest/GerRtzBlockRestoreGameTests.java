package rotp.addons.ger.gametest;

import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.ger.GoldExperienceRequiemAddon;
import rotp.addons.ger.gametest.GerMeleeGameTestScene.Actor;
import rotp.addons.ger.gametest.GerMeleeGameTestScene.Sequence;
import rotp.addons.ger.state.GerRtzRewindService;
import rotp.core.api.time.TimeImmunities;

/**
 * What Return to Zero does to blocks. A container placed and filled after the mark is taken away again: if what it
 * holds dropped, it would exist twice, on the ground and in the inventory Return to Zero gives back. And a block that
 * changed after the mark goes back whatever changed it, not only where one of the game's block events was posted.
 */
@GameTestHolder(GoldExperienceRequiemAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class GerRtzBlockRestoreGameTests {
    private static final int MARK_CHUNK_RADIUS = GerMeleeGameTestScene.MARK_CHUNK_RADIUS;
    private static BlockImmunity protectedBlock;
    private static boolean blockRuleRegistered;

    private record BlockImmunity(ServerLevel level, BlockPos position, long markTick) {
        boolean protects(ServerLevel level, BlockPos position, long markTick) {
            return this.level == level && this.position.equals(position) && this.markTick == markTick;
        }
    }

    private GerRtzBlockRestoreGameTests() {}

    @GameTest(template = "empty", timeoutTicks = GerMeleeGameTestScene.WAIT_TEST_TICKS + 100,
            batch = "ger_rtz_block_restore_container")
    public static void aContainerPlacedAfterTheMarkIsTakenAwayWithoutDroppingWhatItHolds(GameTestHelper helper) {
        new Sequence(helper, "rtz/container-no-drop", 60) {
            private Actor owner;
            private BlockPos chest;
            private BlockPos support;
            private BlockPos torch;
            private AABB around;
            private int stage;

            @Override
            boolean step() {
                ServerLevel level = scene.level;
                if (stage == 0) {
                    // The batch runs alone: earlier batches' marks would otherwise cover this place.
                    GerRtzRewindService.clear(level.getServer());
                    owner = scene.actor();
                    chest = BlockPos.containing(scene.origin.add(3, 1, 0));
                    support = BlockPos.containing(scene.origin.add(3, 1, 2));
                    torch = support.above();
                    around = new AABB(chest).inflate(8.0D);
                    scene.premise(GerRtzRewindService.setMark(level, owner.user(), MARK_CHUNK_RADIUS)
                                    == GerRtzRewindService.Result.SUCCESS,
                            "the mark is set");
                    // As a player's placing does: the place is recorded before the block is there.
                    place(level, chest, Blocks.CHEST);
                    ((ChestBlockEntity) level.getBlockEntity(chest)).setItem(0, new ItemStack(Items.DIAMOND, 5));
                    place(level, support, Blocks.STONE);
                    place(level, torch, Blocks.TORCH);
                    stage = 1;
                    return false;
                }
                int itemsBefore = level.getEntitiesOfClass(ItemEntity.class, around).size();
                helper.assertTrue(GerRtzRewindService.rewind(level, owner.user(), owner.stand(), owner.power(), 0)
                                == GerRtzRewindService.Result.SUCCESS,
                        scene.id + ": Return to Zero did not run: " + GerRtzRewindService.lastRefusalForTests());
                helper.assertTrue(level.getBlockState(chest).isAir() && level.getBlockState(support).isAir()
                                && level.getBlockState(torch).isAir(),
                        scene.id + ": Return to Zero did not take back the blocks placed after the mark");
                List<ItemEntity> items = level.getEntitiesOfClass(ItemEntity.class, around);
                List<String> dropped = items.stream().map(item -> item.getItem().toString()).toList();
                items.forEach(Entity::discard);
                helper.assertTrue(items.size() == itemsBefore,
                        scene.id + ": taking the blocks back dropped items, which now exist twice: " + dropped);
                return true;
            }
        }.start();
    }

    @GameTest(template = "empty", timeoutTicks = GerMeleeGameTestScene.WAIT_TEST_TICKS + 100,
            batch = "ger_rtz_block_restore_any_change")
    public static void aBlockChangedAfterTheMarkGoesBackWhateverChangedIt(GameTestHelper helper) {
        new Sequence(helper, "rtz/any-block-change", 60) {
            private Actor owner;
            private BlockPos removed;
            private BlockPos added;
            private BlockPos protectedPos;
            private int stage;

            @Override
            boolean step() {
                ServerLevel level = scene.level;
                if (stage == 0) {
                    GerRtzRewindService.clear(level.getServer());
                    owner = scene.actor();
                    removed = BlockPos.containing(scene.origin.add(3, 1, 0));
                    added = BlockPos.containing(scene.origin.add(3, 1, 2));
                    protectedPos = BlockPos.containing(scene.origin.add(3, 1, 4));
                    if (!blockRuleRegistered) {
                        TimeImmunities.registerRewindBlocks(GoldExperienceRequiemAddon.id("gametest_block_restore"),
                                (world, pos, point) -> protectedBlock != null
                                        && protectedBlock.protects(world, pos, point));
                        blockRuleRegistered = true;
                    }
                    protectedBlock = new BlockImmunity(level, protectedPos, level.getGameTime());
                    scene.onClose(() -> {
                        protectedBlock = null;
                        level.setBlock(protectedPos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
                    });
                    level.setBlock(removed, Blocks.STONE.defaultBlockState(), Block.UPDATE_ALL);
                    scene.premise(GerRtzRewindService.setMark(level, owner.user(), MARK_CHUNK_RADIUS)
                                    == GerRtzRewindService.Result.SUCCESS,
                            "the mark is set");
                    // As a mod, a command or the world itself changes a block: no break, place or other block event.
                    level.setBlock(removed, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
                    level.setBlock(added, Blocks.GOLD_BLOCK.defaultBlockState(), Block.UPDATE_ALL);
                    level.setBlock(protectedPos, Blocks.DIAMOND_BLOCK.defaultBlockState(), Block.UPDATE_ALL);
                    stage = 1;
                    return false;
                }
                helper.assertTrue(GerRtzRewindService.rewind(level, owner.user(), owner.stand(), owner.power(), 0)
                                == GerRtzRewindService.Result.SUCCESS,
                        scene.id + ": Return to Zero did not run: " + GerRtzRewindService.lastRefusalForTests());
                boolean back = level.getBlockState(removed).is(Blocks.STONE) && level.getBlockState(added).isAir();
                String found = level.getBlockState(removed) + ", " + level.getBlockState(added);
                level.setBlock(removed, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
                level.setBlock(added, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
                helper.assertTrue(back, scene.id
                        + ": blocks changed after the mark without a block event were not put back: " + found);
                helper.assertTrue(level.getBlockState(protectedPos).is(Blocks.DIAMOND_BLOCK),
                        "C5 GerBlock: Return to Zero wrote a block protected at the mark's game time");
                return true;
            }
        }.start();
    }

    private static void place(ServerLevel level, BlockPos pos, Block block) {
        GerRtzRewindService.recordBlockInteraction(level, pos);
        level.setBlock(pos, block.defaultBlockState(), Block.UPDATE_ALL);
    }
}
