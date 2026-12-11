package rotp.addons.scarymonsters.mixin;

import java.util.function.Consumer;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import rotp.addons.scarymonsters.tool.DinosaurTools;

@Mixin(ItemStack.class)
abstract class ToolBreakMixin {
    @WrapOperation(
            method = "hurtAndBreak(ILnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/entity/LivingEntity;Ljava/util/function/Consumer;)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/item/ItemStack;shrink(I)V"))
    private void scaryMonsters$forgetBrokenTool(ItemStack stack, int count, Operation<Void> original,
            int damage, ServerLevel level, LivingEntity entity, Consumer<Item> onBreak) {
        DinosaurTools.destroyed(level, stack);
        original.call(stack, count);
    }
}
