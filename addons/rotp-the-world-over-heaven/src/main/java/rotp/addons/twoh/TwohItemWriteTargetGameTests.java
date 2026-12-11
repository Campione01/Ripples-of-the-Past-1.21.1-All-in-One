package rotp.addons.twoh;

import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.twoh.net.OverwriteWire.TargetKind;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TwohItemWriteTargetGameTests {
    private TwohItemWriteTargetGameTests() {}

    @GameTest(template = "empty", batch = "twohItems")
    public static void itemWriteRejectsEqualReplacementAndDifferentHotbarSlot(GameTestHelper helper) {
        var player = new TwohMockPlayer(helper);
        var original = new ItemStack(Items.IRON_PICKAXE);
        player.getInventory().selected = 0;
        player.setItemInHand(InteractionHand.MAIN_HAND, original);
        var target = TwohItemWriteTarget.capture(player, TargetKind.HELD_MAIN, null);
        helper.assertTrue(target != null && target.current(player, null) == original, "Item write did not capture its held stack");

        player.getInventory().selected = 1;
        player.setItemInHand(InteractionHand.MAIN_HAND, original);
        helper.assertTrue(target.current(player, null).isEmpty(), "Item write followed a stack to another hotbar slot");
        player.getInventory().selected = 0;
        player.getInventory().setItem(1, ItemStack.EMPTY);
        player.setItemInHand(InteractionHand.MAIN_HAND, original.copy());
        helper.assertTrue(target.current(player, null).isEmpty(), "Item write accepted a replaced but equivalent stack");
        player.setItemInHand(InteractionHand.MAIN_HAND, original);
        original.setDamageValue(8);
        helper.assertTrue(target.current(player, null).isEmpty(), "Item write accepted changed components after arming");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twohItems")
    public static void itemWriteUpdatesOnlyTheLockedDroppedStack(GameTestHelper helper) {
        var player = new TwohMockPlayer(helper);
        var level = helper.getLevel();
        var pos = Vec3.atCenterOf(helper.absolutePos(new BlockPos(2, 1, 2)));
        var drop = new ItemEntity(level, pos.x, pos.y, pos.z, new ItemStack(Items.IRON_PICKAXE));
        var second = new ItemEntity(level, pos.x, pos.y, pos.z, drop.getItem().copy());
        helper.assertTrue(level.addFreshEntity(drop) && level.addFreshEntity(second), "Could not load both item entities");
        try {
            var target = TwohItemWriteTarget.capture(player, TargetKind.CROSSHAIR, drop);
            helper.assertTrue(target != null && target.current(player, drop) == drop.getItem(),
                    "Item write did not bind the loaded dropped stack");
            var replacement = drop.getItem().copy();
            replacement.set(DataComponents.MAX_DAMAGE, 500);
            helper.assertTrue(!target.replace(player, second, replacement), "Item write accepted a different item entity");
            helper.assertTrue(target.replace(player, drop, replacement), "Item write could not replace the locked dropped stack");
            helper.assertValueEqual(drop.getItem().getMaxDamage(), 500, "New item component was not synchronized with the entity");
            helper.assertValueEqual(second.getItem().getMaxDamage(), 250, "Neighboring drop changed");
        } finally {
            drop.discard();
            second.discard();
        }
        helper.succeed();
    }
}
