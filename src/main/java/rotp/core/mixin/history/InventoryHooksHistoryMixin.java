package rotp.core.mixin.history;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.Hopper;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.VanillaInventoryCodeHooks;
import net.neoforged.neoforge.items.wrapper.InvWrapper;
import org.apache.commons.lang3.tuple.Pair;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Slice;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import rotp.core.subsystems.history.HistoryRuntime;
import rotp.core.subsystems.history.items.ItemWatcher;

/** The capability path performs the transfer itself. Use the chosen inventory and never repeat the simulation. */
@Mixin(value = VanillaInventoryCodeHooks.class, remap = false)
abstract class InventoryHooksHistoryMixin {
	@Inject(method = "lambda$extractHook$0", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/world/level/block/entity/Hopper;setChanged()V"))
	private static void jojo_ripples$pull(Hopper hopper, Pair<IItemHandler, Object> selected,
			CallbackInfoReturnable<Boolean> result, @Local(ordinal = 0) int slot, @Local(ordinal = 0) ItemStack taken) {
		if (HistoryRuntime.anySession && !taken.isEmpty()) {
			Object source = selected.getKey() instanceof InvWrapper wrapper ? wrapper.getInv() : selected.getValue();
			ItemWatcher.hopper(source, slot, hopper, 0, taken, taken.getCount());
		}
	}

	@WrapOperation(method = "insertStack", slice = @Slice(from = @At(value = "INVOKE",
			target = "Lnet/neoforged/neoforge/items/VanillaInventoryCodeHooks;isEmpty(Lnet/neoforged/neoforge/items/IItemHandler;)Z")),
			at = @At(value = "INVOKE", target = "Lnet/neoforged/neoforge/items/IItemHandler;insertItem("
					+ "ILnet/minecraft/world/item/ItemStack;Z)Lnet/minecraft/world/item/ItemStack;"))
	private static ItemStack jojo_ripples$push(IItemHandler handler, int slot, ItemStack stack, boolean simulate,
			Operation<ItemStack> insert, BlockEntity source, Object destination) {
		if (!HistoryRuntime.anySession || simulate) return insert.call(handler, slot, stack, simulate);
		int before = stack.getCount();
		ItemStack left = insert.call(handler, slot, stack, simulate);
		if (before > left.getCount()) {
			Object to = handler instanceof InvWrapper wrapper ? wrapper.getInv() : destination;
			ItemWatcher.hopper(source, 0, to, slot, stack, before - left.getCount());
		}
		return left;
	}
}
