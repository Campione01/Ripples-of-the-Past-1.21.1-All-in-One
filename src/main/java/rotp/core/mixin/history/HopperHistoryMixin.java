package rotp.core.mixin.history;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.core.Direction;
import net.minecraft.world.Container;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.HopperBlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import rotp.core.subsystems.history.HistoryRuntime;
import rotp.core.subsystems.history.items.ItemWatcher;

@Mixin(HopperBlockEntity.class)
abstract class HopperHistoryMixin {
	@WrapOperation(method = "addItem(Lnet/minecraft/world/Container;Lnet/minecraft/world/Container;"
			+ "Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/core/Direction;)Lnet/minecraft/world/item/ItemStack;",
			at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/block/entity/HopperBlockEntity;tryMoveInItem("
					+ "Lnet/minecraft/world/Container;Lnet/minecraft/world/Container;Lnet/minecraft/world/item/ItemStack;"
					+ "ILnet/minecraft/core/Direction;)Lnet/minecraft/world/item/ItemStack;"))
	private static ItemStack jojo_ripples$insert(Container from, Container to, ItemStack stack, int slot, Direction face,
			Operation<ItemStack> insert) {
		int count = HistoryRuntime.anySession && from != null ? stack.getCount() : 0;
		ItemStack rest = insert.call(from, to, stack, slot, face);
		if (count > 0 && count > rest.getCount()) ItemWatcher.hopper(from, 0, to, slot, to.getItem(slot), count - rest.getCount());
		return rest;
	}

	// A loose stack can fill several slots and still leave a remainder.
	@ModifyExpressionValue(method = "addItem(Lnet/minecraft/world/Container;Lnet/minecraft/world/entity/item/ItemEntity;)Z",
			at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/block/entity/HopperBlockEntity;addItem("
					+ "Lnet/minecraft/world/Container;Lnet/minecraft/world/Container;Lnet/minecraft/world/item/ItemStack;"
					+ "Lnet/minecraft/core/Direction;)Lnet/minecraft/world/item/ItemStack;"))
	private static ItemStack jojo_ripples$swept(ItemStack rest, Container to, ItemEntity item) {
		if (HistoryRuntime.anySession && item.getItem().getCount() > rest.getCount()) {
			ItemWatcher.hopper(item, 0, to, 0, item.getItem(), item.getItem().getCount() - rest.getCount());
		}
		return rest;
	}
}
