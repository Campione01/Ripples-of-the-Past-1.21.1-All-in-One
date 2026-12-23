package rotp.core.subsystems.entity_puppetcontrol.mob;

import java.util.List;
import java.util.stream.Stream;

import net.minecraft.core.Holder;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.Potion;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;

/** The potions a steered witch has at hand in place of a hotbar: those she drinks and those she throws. */
public final class WitchPotions {

	public enum WitchPotionMode { DRINK, SPLASH }

	/** The slot number that empties her hand. */
	public static final int NO_POTION = 127;
	private static final int DRINK_SLOTS_FROM = 9;

	private static final List<ItemStack> DRINK = filled(Items.POTION,
			Potions.HEALING, Potions.FIRE_RESISTANCE, Potions.SWIFTNESS, Potions.WATER_BREATHING);
	private static final List<ItemStack> SPLASH = filled(Items.SPLASH_POTION,
			Potions.HARMING, Potions.HEALING, Potions.REGENERATION, Potions.SLOWNESS, Potions.POISON, Potions.WEAKNESS);

	private WitchPotions() {}

	@SafeVarargs
	private static List<ItemStack> filled(Item bottle, Holder<Potion>... potions) {
		return Stream.of(potions).map(potion -> PotionContents.createItemStack(bottle, potion)).toList();
	}

	/** To look at only; what goes into a hand is a copy. */
	public static List<ItemStack> of(WitchPotionMode mode) {
		return switch (mode) {
			case DRINK -> DRINK;
			case SPLASH -> SPLASH;
		};
	}

	public static int slotNumber(WitchPotionMode mode, int hotbarSlot) {
		return mode == WitchPotionMode.SPLASH ? hotbarSlot : hotbarSlot + DRINK_SLOTS_FROM;
	}

	/** A new potion of this slot number, or an empty stack where there is none. */
	static ItemStack inSlot(int slotNumber) {
		List<ItemStack> potions = slotNumber < DRINK_SLOTS_FROM ? SPLASH : DRINK;
		int index = slotNumber < DRINK_SLOTS_FROM ? slotNumber : slotNumber - DRINK_SLOTS_FROM;
		return index >= 0 && index < potions.size() ? potions.get(index).copy() : ItemStack.EMPTY;
	}
}
