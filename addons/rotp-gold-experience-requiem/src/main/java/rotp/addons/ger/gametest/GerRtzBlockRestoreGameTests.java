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
import rotp.addons.ger.gametest.GerMeleeGameTestScene.Sequence;
import rotp.addons.ger.state.GerRtzRewindService;
import rotp.core.api.time.TimeImmunities;

/**
 * What Return to Zero does to blocks. A container that came to be since the first use goes, and what it holds with it: if
 * that dropped, it would be there although it never came to be. And a block that changed since goes back whatever changed
 * it, not only where one of the game's block events was posted.
 */
@GameTestHolder(GoldExperienceRequiemAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class GerRtzBlockRestoreGameTests {
    private static BlockImmunity protectedBlock;
    private static boolean blockRuleRegistered;

    private record BlockImmunity(ServerLevel level, BlockPos position, long point) {
        boolean protects(ServerLevel level, BlockPos position, long point) {
            return this.level == level && this.position.equals(position) && this.point == point;
        }
    }

    private GerRtzBlockRestoreGameTests() {}

    @GameTest(template = "empty", timeoutTicks = GerMeleeGameTestScene.WAIT_TEST_TICKS + 100,
            batch = "ger_rtz_block_restore_container")
    public static void aContainerPlacedAfterTheMarkIsTakenAwayWithoutDroppingWhatItHolds(GameTestHelper helper) {
        new Sequence(helper, "rtz/container-no-drop", 80) {
            private GerRtzUses uses;
            private BlockPos chest;
            private BlockPos support;
            private BlockPos torch;
            private AABB around;
            private boolean placed;
            private int itemsBefore;

            @Override
            boolean step() {
                ServerLevel level = scene.level;
                if (uses == null) {
                    uses = new GerRtzUses(scene, scene.actor());
                    chest = BlockPos.containing(scene.origin.add(3, 1, 0));
                    support = BlockPos.containing(scene.origin.add(3, 1, 2));
                    torch = support.above();
                    around = new AABB(chest).inflate(8.0D);
                    return false;
                }
                if (!placed) {
                    if (uses.begun()) {
                        placed = true;
                        place(level, chest, Blocks.CHEST);
                        ((ChestBlockEntity) level.getBlockEntity(chest)).setItem(0, new ItemStack(Items.DIAMOND, 5));
                        place(level, support, Blocks.STONE);
                        place(level, torch, Blocks.TORCH);
                        itemsBefore = level.getEntitiesOfClass(ItemEntity.class, around).size();
                    }
                    return false;
                }
                if (!uses.zeroed()) {
                    return false;
                }
                helper.assertTrue(level.getBlockState(chest).isAir() && level.getBlockState(support).isAir()
                                && level.getBlockState(torch).isAir(),
                        scene.id + ": Return to Zero did not take back the blocks placed after the first use");
                List<ItemEntity> items = level.getEntitiesOfClass(ItemEntity.class, around);
                List<String> dropped = items.stream().map(item -> item.getItem().toString()).toList();
                items.forEach(Entity::discard);
                helper.assertTrue(items.size() == itemsBefore,
                        scene.id + ": taking the blocks back dropped items: " + dropped);
                return true;
            }
        }.start();
    }

    @GameTest(template = "empty", timeoutTicks = GerMeleeGameTestScene.WAIT_TEST_TICKS + 100,
            batch = "ger_rtz_block_restore_any_change")
    public static void aBlockChangedAfterTheMarkGoesBackWhateverChangedIt(GameTestHelper helper) {
        new Sequence(helper, "rtz/any-block-change", 80) {
            private GerRtzUses uses;
            private BlockPos removed;
            private BlockPos added;
            private BlockPos protectedPos;
            private boolean changed;

            @Override
            boolean step() {
                ServerLevel level = scene.level;
                if (uses == null) {
                    uses = new GerRtzUses(scene, scene.actor());
                    removed = BlockPos.containing(scene.origin.add(3, 1, 0));
                    added = BlockPos.containing(scene.origin.add(3, 1, 2));
                    protectedPos = BlockPos.containing(scene.origin.add(3, 1, 4));
                    if (!blockRuleRegistered) {
                        TimeImmunities.registerRewindBlocks(GoldExperienceRequiemAddon.id("gametest_block_restore"),
                                (world, pos, point, rewinder) -> protectedBlock != null
                                        && rewinder.source().equals(GerRtzRewindService.RETURN_TO_ZERO_SOURCE)
                                        && protectedBlock.protects(world, pos, point));
                        blockRuleRegistered = true;
                    }
                    scene.onClose(() -> {
                        protectedBlock = null;
                        level.setBlock(protectedPos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
                    });
                    level.setBlock(removed, Blocks.STONE.defaultBlockState(), Block.UPDATE_ALL);
                    return false;
                }
                if (!changed) {
                    if (uses.begun()) {
                        changed = true;
                        // the chunks were noted at the end of the last tick
                        protectedBlock = new BlockImmunity(level, protectedPos, level.getGameTime() - 1L);
                        // As a mod, a command or the world itself changes a block: no break, place or other block event.
                        level.setBlock(removed, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
                        level.setBlock(added, Blocks.GOLD_BLOCK.defaultBlockState(), Block.UPDATE_ALL);
                        level.setBlock(protectedPos, Blocks.DIAMOND_BLOCK.defaultBlockState(), Block.UPDATE_ALL);
                    }
                    return false;
                }
                if (!uses.zeroed()) {
                    return false;
                }
                boolean back = level.getBlockState(removed).is(Blocks.STONE) && level.getBlockState(added).isAir();
                String found = level.getBlockState(removed) + ", " + level.getBlockState(added);
                level.setBlock(removed, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
                level.setBlock(added, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
                helper.assertTrue(back, scene.id
                        + ": blocks changed after the first use without a block event were not put back: " + found);
                helper.assertTrue(level.getBlockState(protectedPos).is(Blocks.DIAMOND_BLOCK),
                        "C5 GerBlock: Return to Zero wrote a block protected at the game time it goes back to");
                return true;
            }
        }.start();
    }

    private static void place(ServerLevel level, BlockPos pos, Block block) {
        level.setBlock(pos, block.defaultBlockState(), Block.UPDATE_ALL);
    }
}
