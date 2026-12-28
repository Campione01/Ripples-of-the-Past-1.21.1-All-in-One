package rotp.core.mixin.crafting;

import java.util.function.Consumer;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import com.llamalad7.mixinextras.sugar.Share;
import com.llamalad7.mixinextras.sugar.ref.LocalRef;

import rotp.core.mechanics.standdisc.StandDiscItem;

import net.minecraft.core.NonNullList;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ResultSlot;
import net.minecraft.world.item.ItemStack;

@Mixin(ResultSlot.class)
public abstract class StandDiscResultSlotMixin {
	@ModifyExpressionValue(method = "onTake", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/world/item/crafting/RecipeManager;getRemainingItemsFor("
					+ "Lnet/minecraft/world/item/crafting/RecipeType;Lnet/minecraft/world/item/crafting/RecipeInput;"
					+ "Lnet/minecraft/world/level/Level;)Lnet/minecraft/core/NonNullList;"))
	private NonNullList<ItemStack> rotp$keepReturnedDiscs(NonNullList<ItemStack> remainders,
			@Local(argsOnly = true) Player player, @Share("discUse") LocalRef<Consumer<ItemStack>> consumed) {
		consumed.set(StandDiscItem.craftingConsumption(player.getServer(), remainders));
		return remainders;
	}

	@ModifyExpressionValue(method = "onTake", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/world/inventory/CraftingContainer;removeItem(II)Lnet/minecraft/world/item/ItemStack;"))
	private ItemStack rotp$retireConsumedDisc(ItemStack removed, @Share("discUse") LocalRef<Consumer<ItemStack>> consumed) {
		consumed.get().accept(removed);
		return removed;
	}
}
