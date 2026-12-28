package com.cheaptrick.addon.mixin;

import com.cheaptrick.addon.CheapTrickAddon;
import com.cheaptrick.addon.logic.CheapTrickManager;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import java.util.Optional;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.api.stand.StandPowerTransitions.Result;
import rotp.core.api.stand.StandPowerTransitions.Status;
import rotp.core.api.stand.StandPowerTransitions.TransitionContext;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;

@Mixin(value = StandPowerTransitions.class, remap = false)
abstract class StandTransitionsMixin {
    // Only destructive operations see the rider as an extractable Stand. The normal source,
    // immunity, loan and veto checks still run. Insert and awakening see the real empty slot.
    @WrapOperation(method = {"destructiveTransition",
            "extract(Lrotp/core/api/stand/StandPowerTransitions$PowerAccess;Lnet/minecraft/resources/ResourceLocation;)Lrotp/core/api/stand/StandPowerTransitions$Result;"},
            at = @At(value = "INVOKE",
                    target = "Lrotp/core/api/stand/StandPowerTransitions$PowerAccess;getStandInstance()Ljava/util/Optional;"))
    private static Optional<StandInstance> cheaptrick$removable(@Coerce Object access,
            Operation<Optional<StandInstance>> original) {
        Optional<StandInstance> current = original.call(access);
        if (current.isEmpty() && access instanceof StandAccess view
                && CheapTrickManager.isCarrier(view.cheaptrick$power().getUser())) {
            return Optional.of(new StandInstance(CheapTrickAddon.CHEAP_TRICK.get()));
        }
        return current;
    }

    // A Cheap Trick disc must not eject or reset the host's own Stand. This is after all vetoes.
    @Inject(method = "replace(Lrotp/core/api/stand/StandPowerTransitions$PowerAccess;Lnet/minecraft/resources/ResourceLocation;Lrotp/core/powersystem/standpower/StandInstance;Lrotp/core/api/stand/StandPowerTransitions$TransitionContext;)Lrotp/core/api/stand/StandPowerTransitions$Result;",
            at = @At(value = "INVOKE",
                    target = "Lrotp/core/api/stand/StandPowerTransitions$PowerAccess;setStandInstance(Ljava/util/Optional;)V"),
            cancellable = true)
    private static void cheaptrick$attach(@Coerce Object access, ResourceLocation expected, StandInstance next,
            TransitionContext context, CallbackInfoReturnable<Result> cir) {
        if (access instanceof StandAccess view && next.getStandType() == CheapTrickAddon.CHEAP_TRICK.get()) {
            StandPower power = view.cheaptrick$power();
            boolean acquired = CheapTrickManager.acquire(power.getUser());
            cir.setReturnValue(new Result(acquired ? Status.APPLIED : Status.VETOED,
                    Optional.empty(), power.getStandInstance()));
        }
    }

    @Inject(method = "beginTemporaryLoan", at = @At("RETURN"))
    private static void cheaptrick$borrow(StandPower power, StandInstance borrowed, TransitionContext context,
            CallbackInfoReturnable<StandPowerTransitions.TemporaryLoanResult> cir) {
        if (cir.getReturnValue().applied() && context.source().equals(
                ResourceLocation.fromNamespaceAndPath("rotp_tempdisc", "temporary_disc"))) {
            CheapTrickManager.clear(power.getUser());
        }
    }
}
