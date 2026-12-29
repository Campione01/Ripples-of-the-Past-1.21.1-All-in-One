package rotp.core.gametest;

import java.util.Arrays;
import java.util.function.Consumer;

import rotp.core.api.stand.ItemReversionEvent;
import rotp.core.core.JojoMod;
import rotp.core.impl.stands.crazydiamond.CrazyDPreviousStateItemConversion;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class ItemReversionEventGameTests {
	private ItemReversionEventGameTests() {}

	@GameTest(template = "empty")
	public static void aListenerKeepsOneItemWholeAndNoOther(GameTestHelper helper) {
		ItemStack kept = new ItemStack(Items.EMERALD_BLOCK);
		ItemStack plain = new ItemStack(Items.EMERALD_BLOCK);
		helper.assertTrue(turnsBack(helper, kept), "Setup: a block of emerald is made of nine emeralds");
		Consumer<ItemReversionEvent> keeper = event -> {
			if (event.getStack() == kept) event.setCanceled(true);
		};
		NeoForge.EVENT_BUS.addListener(ItemReversionEvent.class, keeper);
		try {
			helper.assertFalse(turnsBack(helper, kept), "The refused block was taken apart");
			helper.assertTrue(turnsBack(helper, plain), "Another block was refused with it");
		}
		finally {
			NeoForge.EVENT_BUS.unregister(keeper);
		}
		helper.succeed();
	}

	/** Every armour trim of the game names an iron chestplate as its result. */
	@GameTest(template = "empty")
	public static void anIronChestplateTurnsBackIntoItsIron(GameTestHelper helper) {
		var made = CrazyDPreviousStateItemConversion.convertTo(
				new ItemStack(Items.IRON_CHESTPLATE), helper.getLevel(), null, helper.getLevel().getRandom(), true);
		helper.assertTrue(made.isPresent(), "It cannot be turned back");
		long iron = Arrays.stream(made.get().getFirst()).filter(stack -> stack.is(Items.IRON_INGOT)).count();
		helper.assertTrue(iron == 8, "It gives " + iron + " ingots");
		helper.succeed();
	}

	private static boolean turnsBack(GameTestHelper helper, ItemStack stack) {
		return CrazyDPreviousStateItemConversion.convertTo(stack, helper.getLevel(), null, helper.getLevel().getRandom(), true).isPresent();
	}
}
