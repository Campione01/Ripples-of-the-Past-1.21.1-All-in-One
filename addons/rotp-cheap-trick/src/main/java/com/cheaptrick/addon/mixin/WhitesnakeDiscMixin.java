package com.cheaptrick.addon.mixin;

import com.cheaptrick.addon.CheapTrickAddon;
import com.cheaptrick.addon.CheapTrickMixinPlugin;
import com.cheaptrick.addon.logic.CheapTrickManager;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.impl.stands._entitybase.StandAbilityStamina;
import rotp.core.mechanics.standdisc.StandDiscItem;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.util.functions.ItemUtil;

@Pseudo
@Mixin(targets = "rotp.addons.whitesnake.ability.WhitesnakeRemoveStandDiscAbility$RemoveStandDiscAction", remap = false)
abstract class WhitesnakeDiscMixin {
    // Keep insertion when the user presents a disc. Empty-handed extraction still runs mayExtract.
    @WrapOperation(method = CheapTrickMixinPlugin.PERFORM,
            at = @At(value = "INVOKE", target = CheapTrickMixinPlugin.HAS_POWER))
    private boolean cheaptrick$canExtract(StandPower target, Operation<Boolean> original) {
        if (original.call(target)) return true;
        if (!CheapTrickManager.isCarrier(target.getUser())) return false;
        LivingEntity user = ((EntityActionInstance) (Object) this).getPowerUser();
        return StandDiscItem.getStandInstance(user.getMainHandItem()) == null
                && StandDiscItem.getStandInstance(user.getOffhandItem()) == null;
    }

    // The rider is not in the Stand slot, where Whitesnake looks. An ordinary Stand goes Whitesnake's own way.
    @Inject(method = CheapTrickMixinPlugin.EXTRACT, at = @At("HEAD"), cancellable = true)
    private void cheaptrick$extract(LivingEntity user, StandPower power, StandPower target,
            CallbackInfoReturnable<Boolean> cir) {
        if (target.hasPower() || !CheapTrickManager.isCarrier(target.getUser())) return;
        var result = StandPowerTransitions.extract(target, CheapTrickAddon.CHEAP_TRICK.getId());
        if (result.applied()) {
            ItemStack disc = StandDiscItem.withStand(result.previous().orElseThrow());
            StandDiscItem.markPutOut(target.getUser(), disc);
            ItemUtil.giveItemTo(user, disc, true);
            StandAbilityStamina.consume(((EntityActionInstance) (Object) this).ability, power, 300.0F, false);
        }
        cir.setReturnValue(result.applied());
    }
}
