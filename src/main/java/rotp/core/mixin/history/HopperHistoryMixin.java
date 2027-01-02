package rotp.core.mixin.history;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.core.Direction;
import net.minecraft.world.Container;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.Hopper;
import net.minecraft.world.level.block.entity.HopperBlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import rotp.core.subsystems.history.items.ItemWatcher;
import rotp.core.subsystems.history.items.LithiumHopperMove;

@Mixin(HopperBlockEntity.class)
abstract class HopperHistoryMixin {
	@WrapMethod(method = "suckInItems")
	private static boolean jojo_ripples$pull(Level level, Hopper hopper, Operation<Boolean> pull) {
		try (var frame = LithiumHopperMove.open(level, hopper)) {
			return pull.call(level, hopper);
		}
	}

	// Both extraction loops still know the source slot here. Only a successful insertion books the move.
	@ModifyReturnValue(method = "canTakeItemFromContainer", at = @At("RETURN"))
	private static boolean jojo_ripples$source(boolean allowed, Container to, Container from, ItemStack stack,
			int slot, Direction face) {
		if (allowed && to instanceof Hopper hopper) {
			if (ItemWatcher.surviving && from instanceof CompoundContainerHistoryAccessor pair) {
				Container first = pair.jojo_ripples$first();
				from = slot < first.getContainerSize() ? first : pair.jojo_ripples$second();
			}
			LithiumHopperMove.between(hopper, from, hopper);
		}
		return allowed;
	}

	@WrapOperation(method = "addItem(Lnet/minecraft/world/Container;Lnet/minecraft/world/Container;"
			+ "Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/core/Direction;)Lnet/minecraft/world/item/ItemStack;",
			at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/block/entity/HopperBlockEntity;tryMoveInItem("
					+ "Lnet/minecraft/world/Container;Lnet/minecraft/world/Container;Lnet/minecraft/world/item/ItemStack;"
					+ "ILnet/minecraft/core/Direction;)Lnet/minecraft/world/item/ItemStack;"))
	private static ItemStack jojo_ripples$insert(Container from, Container to, ItemStack stack, int slot, Direction face,
			Operation<ItemStack> insert) {
		int count = ItemWatcher.surviving && from != null ? stack.getCount() : 0;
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
		if (ItemWatcher.surviving && item.getItem().getCount() > rest.getCount()) {
			ItemWatcher.hopper(item, 0, to, 0, item.getItem(), item.getItem().getCount() - rest.getCount());
		}
		return rest;
	}
}
