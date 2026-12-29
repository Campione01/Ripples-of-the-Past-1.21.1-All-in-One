package rotp.addons.milagroman.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.sugar.Local;

import net.minecraft.world.entity.monster.piglin.Piglin;
import net.minecraft.world.entity.monster.piglin.PiglinAi;
import net.minecraft.world.item.ItemStack;
import rotp.addons.milagroman.Money;
import rotp.addons.milagroman.Spending;

/** Piglins take cursed gold as every trader does: once a day, and they throw it back. */
@Mixin(PiglinAi.class)
abstract class PiglinAiMixin {
    @ModifyReturnValue(method = {"canAdmire", "wantsToPickup"}, at = @At("RETURN"))
    private static boolean milagroman$takes(boolean original, @Local(argsOnly = true) Piglin piglin, @Local(argsOnly = true) ItemStack stack) {
        return original && (!Money.isCursed(stack) || Spending.piglinTakes(piglin, stack));
    }

    // Out of a hand or from the ground, both end here.
    @Inject(method = "holdInOffhand", at = @At("HEAD"))
    private static void milagroman$took(Piglin piglin, ItemStack gold, CallbackInfo ci) {
        if (Money.isCursed(gold)) Spending.piglinTook(piglin);
    }

    @Inject(method = "stopHoldingOffHandItem", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/monster/piglin/PiglinAi;getBarterResponseItems(Lnet/minecraft/world/entity/monster/piglin/Piglin;)Ljava/util/List;"))
    private static void milagroman$paid(Piglin piglin, boolean shouldBarter, CallbackInfo ci, @Local ItemStack gold) {
        if (Money.isCursed(gold)) Spending.piglinPaid(piglin, gold);
    }
}
