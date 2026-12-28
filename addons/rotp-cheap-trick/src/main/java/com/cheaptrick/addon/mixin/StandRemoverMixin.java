package com.cheaptrick.addon.mixin;

import com.cheaptrick.addon.CheapTrickAddon;
import com.cheaptrick.addon.logic.CheapTrickManager;
import com.cheaptrick.addon.net.ClientState;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.api.stand.StandPowerTransitions.TransitionContext;
import rotp.core.item.StandRemoverItem;
import rotp.core.mechanics.standdisc.StandDiscItem;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.util.functions.ItemUtil;

@Mixin(value = StandRemoverItem.class, remap = false)
abstract class StandRemoverMixin {
    @Shadow @Final private StandRemoverItem.Mode mode;

    @Inject(method = "use", at = @At("HEAD"), cancellable = true)
    private void cheaptrick$canUse(Level level, Player player, InteractionHand hand,
            CallbackInfoReturnable<InteractionResultHolder<ItemStack>> cir) {
        if (level.isClientSide() && ClientState.isCarrier(player.getUUID())) {
            cir.setReturnValue(InteractionResultHolder.success(player.getItemInHand(hand)));
        }
    }

    // Hand and dispenser share useOn, including the item's original consumption rules.
    @Inject(method = "useOn", at = @At("HEAD"), cancellable = true)
    private void cheaptrick$removeRider(LivingEntity target, Entity actor, CallbackInfoReturnable<Boolean> cir) {
        if (!CheapTrickManager.isCarrier(target)) return;
        StandPower power = StandPower.get(target);
        if (power.hasPower()) return;
        TransitionContext context = new TransitionContext(mode.sourceId(), actor);
        var result = switch (mode) {
            case REMOVE -> StandPowerTransitions.clear(power, context);
            case FULL_CLEAR -> StandPowerTransitions.fullReset(power, context);
            case EJECT -> StandPowerTransitions.extract(power, CheapTrickAddon.CHEAP_TRICK.getId(), context);
        };
        if (result.applied() && mode == StandRemoverItem.Mode.EJECT) {
            ItemStack disc = StandDiscItem.withStand(result.previous().orElseThrow());
            StandDiscItem.markPutOut(target, disc);
            ItemUtil.giveItemTo(target, disc, true);
        }
        cir.setReturnValue(result.applied());
    }
}
