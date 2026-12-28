package rotp.addons.mandom.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.world.Container;
import net.minecraft.world.Containers;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import rotp.addons.mandom.MandomTransfers;
import rotp.addons.mandom.state.MandomRewindService;

@Mixin(Containers.class)
abstract class ContainerDropMixin {
    @WrapOperation(method = "dropContents(Lnet/minecraft/world/level/Level;DDDLnet/minecraft/world/Container;)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/Containers;dropItemStack("
                    + "Lnet/minecraft/world/level/Level;DDDLnet/minecraft/world/item/ItemStack;)V"))
    private static void rotpMandom$spill(Level level, double x, double y, double z, ItemStack stack,
            Operation<Void> drop, @Local(argsOnly = true) Container inventory, @Local int slot) {
        if (!stack.isEmpty() && MandomRewindService.recording(level)) {
            MandomTransfers.withOrigin(MandomTransfers.owner(inventory, slot), stack,
                    () -> drop.call(level, x, y, z, stack));
        } else {
            drop.call(level, x, y, z, stack);
        }
    }

    @WrapOperation(method = "dropItemStack", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/Level;addFreshEntity(Lnet/minecraft/world/entity/Entity;)Z"))
    private static boolean rotpMandom$added(Level level, Entity entity, Operation<Boolean> add,
            @Local(argsOnly = true) ItemStack stack) {
        boolean added = add.call(level, entity);
        if (added) {
            MandomTransfers.received(stack, entity);
        }
        return added;
    }
}
