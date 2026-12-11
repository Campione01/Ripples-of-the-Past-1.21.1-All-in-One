package rotp.addons.twoh.mixin;

import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUtils;
import net.minecraft.world.item.UseAnim;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import rotp.addons.twoh.ItemMealUse;

@Mixin(ItemStack.class)
abstract class ItemMealUseMixin {
    @Inject(method = "use", at = @At("HEAD"), cancellable = true)
    private void rotpTwoh$useArtificialFood(Level level, Player player, InteractionHand hand,
            CallbackInfoReturnable<InteractionResultHolder<ItemStack>> callback) {
        if (ItemMealUse.artificialFood((ItemStack) (Object) this) != null) {
            callback.setReturnValue(ItemUtils.startUsingInstantly(level, player, hand));
        }
    }

    @Inject(method = "getUseDuration", at = @At("HEAD"), cancellable = true)
    private void rotpTwoh$artificialFoodDuration(LivingEntity consumer, CallbackInfoReturnable<Integer> callback) {
        var food = ItemMealUse.artificialFood((ItemStack) (Object) this);
        if (food != null) {
            callback.setReturnValue(food.eatDurationTicks());
        }
    }

    @Inject(method = "getUseAnimation", at = @At("HEAD"), cancellable = true)
    private void rotpTwoh$artificialFoodAnimation(CallbackInfoReturnable<UseAnim> callback) {
        if (ItemMealUse.artificialFood((ItemStack) (Object) this) != null) {
            callback.setReturnValue(UseAnim.EAT);
        }
    }

    @Inject(method = "useOnRelease", at = @At("HEAD"), cancellable = true)
    private void rotpTwoh$artificialFoodFinishesAtTheEnd(CallbackInfoReturnable<Boolean> callback) {
        if (ItemMealUse.artificialFood((ItemStack) (Object) this) != null) {
            callback.setReturnValue(false);
        }
    }

    @Inject(method = "releaseUsing", at = @At("HEAD"), cancellable = true)
    private void rotpTwoh$stopArtificialFood(Level level, LivingEntity consumer, int remaining, CallbackInfo callback) {
        if (ItemMealUse.artificialFood((ItemStack) (Object) this) != null) {
            callback.cancel();
        }
    }

    @Inject(method = "onUseTick", at = @At("HEAD"), cancellable = true)
    private void rotpTwoh$skipOriginalUseTick(Level level, LivingEntity consumer, int remaining, CallbackInfo callback) {
        if (ItemMealUse.artificialFood((ItemStack) (Object) this) != null) {
            callback.cancel();
        }
    }

    @Inject(method = "finishUsingItem", at = @At("HEAD"), cancellable = true)
    private void rotpTwoh$finishMeal(Level level, LivingEntity consumer, CallbackInfoReturnable<ItemStack> callback) {
        var stack = (ItemStack) (Object) this;
        var food = ItemMealUse.artificialFood(stack);
        if (food != null) {
            callback.setReturnValue(consumer.eat(level, stack, food));
        } else if (ItemMealUse.hasDrinkableMeal(stack)) {
            callback.setReturnValue(ItemMealUse.finishDrinkableMeal(stack, level, consumer));
        }
    }
}
