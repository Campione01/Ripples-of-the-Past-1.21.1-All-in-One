package rotp.core.mixin.crafting;

import java.util.function.Consumer;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import com.llamalad7.mixinextras.sugar.Share;
import com.llamalad7.mixinextras.sugar.ref.LocalRef;

import rotp.core.mechanics.standdisc.StandDiscItem;

import net.minecraft.core.NonNullList;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.CrafterBlock;

@Mixin(CrafterBlock.class)
public abstract class StandDiscCrafterMixin {
	@ModifyExpressionValue(method = "dispenseFrom", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/world/item/crafting/CraftingRecipe;getRemainingItems("
					+ "Lnet/minecraft/world/item/crafting/RecipeInput;)Lnet/minecraft/core/NonNullList;"))
	private NonNullList<ItemStack> rotp$keepReturnedDiscs(NonNullList<ItemStack> remainders,
			@Local(argsOnly = true) ServerLevel level, @Share("discUse") LocalRef<Consumer<ItemStack>> use) {
		use.set(StandDiscItem.craftingConsumption(level.getServer(), remainders));
		return remainders;
	}

	@ModifyArg(method = "dispenseFrom", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/core/NonNullList;forEach(Ljava/util/function/Consumer;)V"), index = 0)
	private Consumer<ItemStack> rotp$retireConsumedDiscs(Consumer<ItemStack> shrink,
			@Share("discUse") LocalRef<Consumer<ItemStack>> use) {
		Consumer<ItemStack> consumed = use.get();
		return stack -> {
			ItemStack disc = stack.getItem() instanceof StandDiscItem ? stack.copy() : ItemStack.EMPTY;
			shrink.accept(stack);
			if (!disc.isEmpty() && stack.isEmpty()) consumed.accept(disc);
		};
	}
}
