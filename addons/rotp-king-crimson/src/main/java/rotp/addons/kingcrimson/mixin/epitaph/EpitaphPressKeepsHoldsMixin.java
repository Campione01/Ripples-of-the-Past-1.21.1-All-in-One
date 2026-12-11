package rotp.addons.kingcrimson.mixin.epitaph;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.world.entity.LivingEntity;
import rotp.addons.kingcrimson.ability.KingCrimsonEpitaphAbility;
import rotp.addons.kingcrimson.epitaph.EpitaphSessions;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.ability.input.AbilityInput;
import rotp.core.powersystem.entityaction.EntityActionInputState;
import rotp.core.powersystem.entityaction.HeldInput;

/**
 * NH-08 (the owner's rule, 2026-11-22): the press of Epitaph ends nothing of his. The core lets a pressed Stand ability go
 * of what its user holds (a guard), as the key's release would; for Epitaph alone it does not. Its refusals are the
 * core's still: only this step is left out.
 */
@Mixin(value = AbilityInput.class, remap = false, priority = 900)
public abstract class EpitaphPressKeepsHoldsMixin {
    @Inject(method = "endOtherHoldTypeStandActions", at = @At("HEAD"), cancellable = true, remap = false)
    private static void kingCrimson$epitaphKeepsHolds(EntityActionInputState input, LivingEntity user, short keyId, Ability pressed,
            HeldInput started, CallbackInfo ci) {
        if (!EpitaphSessions.any) {
            return;
        }
        if (pressed instanceof KingCrimsonEpitaphAbility) {
            ci.cancel();
        }
    }
}
