package com.cheaptrick.addon.mixin;

import com.cheaptrick.addon.logic.CheapTrickManager;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import rotp.core.mechanics.standdisc.StandDiscItem;

@Mixin(value = StandDiscItem.class, remap = false)
abstract class StandDiscMixin {
    // All successful survival insertions (including Whitesnake and dispensers) account for the disc here.
    @Inject(method = "takePutOut", at = @At("HEAD"))
    private static void cheaptrick$inserted(LivingEntity user, ItemStack stack, CallbackInfo ci) {
        CheapTrickManager.discInserted(user, stack);
    }

    @Inject(method = "use", at = @At("RETURN"))
    private void cheaptrick$creative(Level level, Player user, InteractionHand hand,
            CallbackInfoReturnable<InteractionResultHolder<ItemStack>> cir) {
        if (!level.isClientSide && user.getAbilities().instabuild && cir.getReturnValue().getResult() == InteractionResult.SUCCESS) {
            CheapTrickManager.discInserted(user, user.getItemInHand(hand));
        }
    }
}
