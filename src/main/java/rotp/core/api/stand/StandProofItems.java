package rotp.core.api.stand;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

public final class StandProofItems {
	public static final TagKey<Item> TAG = TagKey.create(Registries.ITEM,
			ResourceLocation.fromNamespaceAndPath("jojo_ripples", "stand_proof"));

	private StandProofItems() {}

	public static boolean isProtected(ItemStack stack) {
		return stack.is(TAG);
	}
}
