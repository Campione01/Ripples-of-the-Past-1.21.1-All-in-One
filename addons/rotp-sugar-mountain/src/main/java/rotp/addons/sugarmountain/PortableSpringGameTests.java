package rotp.addons.sugarmountain;

import java.util.List;
import java.util.Objects;

import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(SugarMountainAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class PortableSpringGameTests {
    private PortableSpringGameTests() {}

    @GameTest(template = "empty", templateNamespace = SugarMountainAddon.MOD_ID,
            batch = "sugar_mountain_portable", timeoutTicks = 40)
    public static void portableSpringReplacesOnlyItsOwnerAndExpires(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos first = new BlockPos(1, 1, 1);
        BlockPos second = new BlockPos(2, 1, 1);
        BlockPos third = new BlockPos(1, 1, 2);
        for (BlockPos pos : List.of(first, second, third)) {
            helper.setBlock(pos, Blocks.STONE);
            helper.setBlock(pos.above(), Blocks.AIR);
        }
        ArmorStand owner = Objects.requireNonNull(EntityType.ARMOR_STAND.create(level));
        ArmorStand other = Objects.requireNonNull(EntityType.ARMOR_STAND.create(level));
        BlockPos original = helper.absolutePos(first);
        BlockPos replacement = helper.absolutePos(second);
        BlockPos neighbor = helper.absolutePos(third);
        long start = level.getGameTime();

        helper.assertTrue(PortableSpring.plant(owner, original), "Could not plant on solid ground");
        PortableSpring old = only(helper, original);
        helper.assertTrue(PortableSpring.plant(other, neighbor), "Second owner could not plant");
        PortableSpring separate = only(helper, neighbor);
        helper.assertTrue(PortableSpring.plant(owner, replacement), "Could not replace own spring");
        PortableSpring current = only(helper, replacement);
        helper.assertTrue(!PortableSpring.plant(owner, neighbor), "Overwrote another owner's spring");

        helper.runAfterDelay(4, () -> {
            helper.assertTrue(old.isRemoved() && only(helper, replacement) == current
                    && only(helper, neighbor) == separate, "Replant must retire exactly the previous pool");
            CompoundTag saved = PortableSpringIndex.get(level).save(new CompoundTag(), level.registryAccess());
            PortableSpringIndex restored = PortableSpringIndex.load(saved, level.registryAccess());
            GlobalPos location = GlobalPos.of(level.dimension(), replacement.above());
            helper.assertTrue(restored.active(owner.getUUID(), location, current.getUUID(), start + 1199)
                    && !restored.active(owner.getUUID(), location, current.getUUID(), start + 1200),
                    "Saved spring must expire exactly 1200 game ticks after planting");
            helper.assertTrue(!restored.active(owner.getUUID(), location, old.getUUID(), start + 4)
                    && !restored.active(owner.getUUID(), GlobalPos.of(level.dimension(), original.above()),
                            current.getUUID(), start + 4), "A stale identity or a relocated pool remained valid");
            level.setBlockAndUpdate(replacement, Blocks.AIR.defaultBlockState());
            helper.runAfterDelay(3, () -> {
                helper.assertTrue(current.isRemoved() && separate.isAlive(), "Unsupported spring survived");
                separate.discard();
                helper.succeed();
            });
        });
    }

    private static PortableSpring only(GameTestHelper helper, BlockPos ground) {
        List<PortableSpring> pools = helper.getLevel().getEntitiesOfClass(PortableSpring.class, new AABB(ground.above()));
        helper.assertTrue(pools.size() == 1, "Expected exactly one spring at the selected position");
        return pools.getFirst();
    }
}
