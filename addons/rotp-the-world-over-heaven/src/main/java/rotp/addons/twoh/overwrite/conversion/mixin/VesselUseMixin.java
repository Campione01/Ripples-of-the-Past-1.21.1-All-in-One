package rotp.addons.twoh.overwrite.conversion.mixin;

import java.util.function.Consumer;

import javax.annotation.Nullable;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import rotp.addons.twoh.overwrite.conversion.ConversionEvents;

@Mixin(ItemStack.class)
abstract class VesselUseMixin {
    @WrapMethod(method = "consume")
    private void twoh$whileUsedUp(int amount, @Nullable LivingEntity user, Operation<Void> original) {
        ConversionEvents.whileUsed((ItemStack) (Object) this, user, () -> original.call(amount, user));
    }

    @WrapMethod(method = "consumeAndReturn")
    private ItemStack twoh$handOn(int amount, @Nullable LivingEntity user, Operation<ItemStack> original) {
        ItemStack taken = original.call(amount, user);
        ConversionEvents.handedOn(taken, user);
        return taken;
    }

    @WrapMethod(method = "hurtAndBreak(ILnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/entity/LivingEntity;Ljava/util/function/Consumer;)V")
    private void twoh$whileWornOut(int damage, ServerLevel level, @Nullable LivingEntity user, Consumer<Item> broken,
            Operation<Void> original) {
        ConversionEvents.whileUsed((ItemStack) (Object) this, user, () -> original.call(damage, level, user, broken));
    }
}
