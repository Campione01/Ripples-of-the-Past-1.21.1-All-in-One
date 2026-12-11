package rotp.addons.twoh.mixin.worldrules;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.food.FoodData;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import rotp.addons.twoh.worldrules.TwohWorldRuleHooks;
import rotp.addons.twoh.worldrules.WorldRuleDefinition.Denial;

@Mixin(FoodData.class)
public abstract class TwohFoodDataMixin {
    @ModifyExpressionValue(method = "tick", at = @At(value = "FIELD", ordinal = 0, opcode = Opcodes.GETFIELD,
            target = "Lnet/minecraft/world/food/FoodData;exhaustionLevel:F"))
    private float twoh$pauseExhaustion(float exhaustion, @Local(argsOnly = true) Player player) {
        return exhaustion > 4.0F && TwohWorldRuleHooks.deniesPlayerProcess(player, Denial.HUNGER) ? 0.0F : exhaustion;
    }

    @ModifyExpressionValue(method = "tick", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/GameRules;getBoolean(Lnet/minecraft/world/level/GameRules$Key;)Z"))
    private boolean twoh$denyFoodRegeneration(boolean naturalRegeneration, @Local(argsOnly = true) Player player) {
        return naturalRegeneration && !TwohWorldRuleHooks.deniesPlayerProcess(player, Denial.NATURAL_REGEN);
    }

    @WrapWithCondition(method = "tick", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/food/FoodData;addExhaustion(F)V"), require = 2)
    private boolean twoh$denyRegenerationExhaustion(FoodData food, float exhaustion,
                                                    @Local(argsOnly = true) Player player) {
        return !TwohWorldRuleHooks.deniesPlayerProcess(player, Denial.HUNGER);
    }

    @WrapOperation(method = "tick", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/player/Player;hurt(Lnet/minecraft/world/damagesource/DamageSource;F)Z"))
    private boolean twoh$denyStarvation(Player player, DamageSource source, float amount, Operation<Boolean> original) {
        return !TwohWorldRuleHooks.deniesPlayerProcess(player, Denial.HUNGER) && original.call(player, source, amount);
    }
}
