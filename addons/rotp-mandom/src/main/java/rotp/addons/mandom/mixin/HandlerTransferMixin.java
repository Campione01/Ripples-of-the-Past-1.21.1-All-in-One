package rotp.addons.mandom.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.HopperBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.Hopper;
import net.minecraft.world.level.block.entity.HopperBlockEntity;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.VanillaInventoryCodeHooks;
import org.apache.commons.lang3.tuple.Pair;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Slice;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import rotp.addons.mandom.MandomTransfers;

@Mixin(value = VanillaInventoryCodeHooks.class, remap = false)
abstract class HandlerTransferMixin {
    // NeoForge selects the actual entity or block once. Repeating the query can
    // select another entity in the same space and would also rerun simulations.
    @Inject(method = "lambda$extractHook$0", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/block/entity/Hopper;setChanged()V"))
    private static void rotpMandom$extract(Hopper hopper, Pair<IItemHandler, Object> selected,
            CallbackInfoReturnable<Boolean> result, @Local(ordinal = 0) int slot,
            @Local(ordinal = 0) ItemStack extracted) {
        if (!extracted.isEmpty()) {
            Object source = MandomTransfers.owner(selected.getKey(), slot, selected.getValue());
            // Block capabilities without a block entity (e.g. composters) return a null owner.
            if (source == null) {
                source = BlockPos.containing(hopper.getLevelX(), hopper.getLevelY() + 1.0, hopper.getLevelZ());
            }
            MandomTransfers.move(source, hopper);
        }
    }

    // The first insert is a simulation. Both real insertions follow the emptiness check.
    @WrapOperation(method = "insertStack", slice = @Slice(from = @At(value = "INVOKE",
            target = "Lnet/neoforged/neoforge/items/VanillaInventoryCodeHooks;isEmpty("
                    + "Lnet/neoforged/neoforge/items/IItemHandler;)Z")),
            at = @At(value = "INVOKE", target = "Lnet/neoforged/neoforge/items/IItemHandler;insertItem("
                    + "ILnet/minecraft/world/item/ItemStack;Z)Lnet/minecraft/world/item/ItemStack;"))
    private static ItemStack rotpMandom$insert(IItemHandler handler, int slot, ItemStack offered,
            boolean simulate, Operation<ItemStack> original, BlockEntity source, Object destination) {
        int count = offered.getCount();
        ItemStack remainder = original.call(handler, slot, offered, simulate);
        if (!simulate && remainder.getCount() < count) {
            Object owner = MandomTransfers.owner(handler, slot, destination);
            if (owner == null && source instanceof HopperBlockEntity hopper) {
                owner = hopper.getBlockPos().relative(hopper.getBlockState().getValue(HopperBlock.FACING));
            }
            MandomTransfers.move(source, owner);
        }
        return remainder;
    }
}
