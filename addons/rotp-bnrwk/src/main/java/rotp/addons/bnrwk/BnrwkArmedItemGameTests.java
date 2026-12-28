package rotp.addons.bnrwk;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.bnrwk.entity.ClockBombEntity;

/** An armed item is heard ticking (ArmedItemTick) while one of its pins runs, and is still once all are paused. */
@GameTestHolder(BnrwkAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class BnrwkArmedItemGameTests {
    private BnrwkArmedItemGameTests() {}

    @GameTest(template = "empty", templateNamespace = BnrwkAddon.MOD_ID, timeoutTicks = 20)
    public static void anArmedItemTicksUntilEveryPinOnItIsPaused(GameTestHelper helper) {
        CompoundTag running = new ClockBombEntity(helper.getLevel()).writeStored();
        CompoundTag paused = running.copy();
        paused.remove("Detonate");
        paused.putInt("Frozen", 20);
        helper.assertTrue(!ArmedItems.isTicking(new ItemStack(Items.DIRT)) && !ArmedItems.isTicking(ItemStack.EMPTY),
                "An item without a pin ticks");
        helper.assertTrue(ArmedItems.isTicking(armed(running)), "An armed item does not tick");
        helper.assertTrue(!ArmedItems.isTicking(armed(paused)), "An item whose only pin is paused still ticks");
        helper.assertTrue(ArmedItems.isTicking(armed(paused, running)), "A paused pin silenced one that still runs");
        helper.succeed();
    }

    private static ItemStack armed(CompoundTag... records) {
        ItemStack stack = new ItemStack(Items.STICK);
        ListTag pins = new ListTag();
        for (CompoundTag record : records) {
            pins.add(record.copy());
        }
        ArmedItems.setPins(stack, pins);
        return stack;
    }
}
