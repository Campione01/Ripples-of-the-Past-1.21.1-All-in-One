package rotp.addons.kingcrimson.mixin;

import java.util.Map;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;

import rotp.addons.kingcrimson.ability.KingCrimsonEndTimeEraseAbility;
import rotp.core.client.ui.hud_power.PowerHudControlsElement;
import rotp.core.client.ui.hud_power.PowerHudControlsElement.AbilityBindUI;
import rotp.core.powersystem.ability.controls.InputMethod;

@Mixin(value = PowerHudControlsElement.class, remap = false)
public abstract class TimeEraseEndHintMixin {
    @WrapOperation(method = "prepare", at = @At(value = "INVOKE", target = "Ljava/util/Map;put(Ljava/lang/Object;Ljava/lang/Object;)Ljava/lang/Object;"))
    private Object kingCrimson$showEndAsAPress(Map<?, ?> binds, Object input, Object value, Operation<Object> original) {
        // The replacement inherits the charge's slot binding, but it acts on the press.
        if (input == InputMethod.HOLD && value instanceof AbilityBindUI bind
                && bind.ability.ability instanceof KingCrimsonEndTimeEraseAbility) {
            bind.inputMethod = InputMethod.CLICK;
            input = InputMethod.CLICK;
        }
        return original.call(binds, input, value);
    }
}
