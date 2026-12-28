package rotp.addons.sugarmountain.mixin;

import java.util.function.Consumer;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import rotp.addons.sugarmountain.SunsetLedger;

@Mixin(ItemStack.class)
abstract class SpringToolMixin {
    // Covers mining, attacks and equipment wear, independent of whether the caller posts a destroy-item event.
    @Inject(method = "hurtAndBreak(ILnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/entity/LivingEntity;Ljava/util/function/Consumer;)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/item/ItemStack;shrink(I)V"))
    private void sugarMountain$wear(int amount, ServerLevel level, LivingEntity holder,
            Consumer<Item> broken, CallbackInfo ci) {
        if (holder instanceof ServerPlayer player) SunsetLedger.wornOut(player, (ItemStack) (Object) this);
    }
}
