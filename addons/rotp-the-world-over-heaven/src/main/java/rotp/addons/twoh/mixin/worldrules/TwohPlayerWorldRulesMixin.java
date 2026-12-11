package rotp.addons.twoh.mixin.worldrules;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.food.FoodData;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import rotp.addons.twoh.worldrules.TwohWorldRuleHooks;
import rotp.addons.twoh.worldrules.WorldRuleDefinition.Denial;

@Mixin(Player.class)
public abstract class TwohPlayerWorldRulesMixin {
    @WrapWithCondition(method = "causeFoodExhaustion", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/food/FoodData;addExhaustion(F)V"))
    private boolean twoh$denyPlayerExhaustion(FoodData food, float exhaustion) {
        return exhaustion <= 0.0F || !TwohWorldRuleHooks.deniesPlayerProcess((Player) (Object) this, Denial.HUNGER);
    }

    @WrapWithCondition(method = "aiStep", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/player/Player;heal(F)V"))
    private boolean twoh$denyPeacefulRegeneration(Player player, float amount) {
        return !TwohWorldRuleHooks.deniesPlayerProcess(player, Denial.NATURAL_REGEN);
    }

    @ModifyExpressionValue(method = "dropEquipment", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/GameRules;getBoolean(Lnet/minecraft/world/level/GameRules$Key;)Z"))
    private boolean twoh$keepDeathEquipment(boolean keepInventory) {
        return keepInventory || (Object) this instanceof ServerPlayer player
                && TwohWorldRuleHooks.retainsDeathInventory(player);
    }
}
