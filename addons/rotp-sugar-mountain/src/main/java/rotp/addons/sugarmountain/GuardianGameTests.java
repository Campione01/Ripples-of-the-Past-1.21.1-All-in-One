package rotp.addons.sugarmountain;

import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(SugarMountainAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class GuardianGameTests {
    private GuardianGameTests() {}

    @GameTest(template = "empty", templateNamespace = SugarMountainAddon.MOD_ID,
            batch = "sugar_mountain_guardian", timeoutTicks = 50)
    public static void repeatedSpringChecksKeepOneGuardianWithBothOfferings(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos source = helper.absolutePos(new BlockPos(3, 1, 3));
        BlockPos bank = source.north(3);
        level.setBlockAndUpdate(source, GreatTree.SPRING.get().defaultBlockState());
        level.setBlockAndUpdate(bank, Blocks.STONE.defaultBlockState());
        helper.runAfterDelay(3, () -> {
            Guardian.spawn(level, source);
            Guardian.present(level, source, new ItemStack(Items.PAPER), new ItemStack(Items.EMERALD, 4));
            Guardian.spawn(level, source);
            helper.runAfterDelay(2, () -> {
                List<Guardian> attendants = level.getEntitiesOfClass(Guardian.class, new AABB(bank.above()));
                helper.assertTrue(attendants.size() == 1, "The north bank must have exactly one attendant");
                Guardian guardian = attendants.getFirst();
                helper.assertTrue(guardian.original().is(Items.PAPER) && guardian.treasure().is(Items.EMERALD),
                        "Both hands must display the visitor's choice");
                level.setBlockAndUpdate(source, Blocks.AIR.defaultBlockState());
                helper.runAfterDelay(22, () -> {
                    helper.assertTrue(guardian.isRemoved(), "The attendant outlived her source");
                    helper.succeed();
                });
            });
        });
    }
}
