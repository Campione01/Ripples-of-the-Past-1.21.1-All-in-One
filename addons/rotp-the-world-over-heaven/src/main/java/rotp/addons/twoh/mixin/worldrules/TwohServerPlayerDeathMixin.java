package rotp.addons.twoh.mixin.worldrules;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import rotp.addons.twoh.worldrules.TwohWorldRuleHooks;

@Mixin(ServerPlayer.class)
public abstract class TwohServerPlayerDeathMixin {
    // The cancellable death hook and the spectator check both precede this call.
    @Inject(method = "die", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/server/level/ServerPlayer;dropAllDeathLoot(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/damagesource/DamageSource;)V"))
    private void twoh$rememberDeathInventory(DamageSource source, CallbackInfo ci) {
        TwohWorldRuleHooks.recordDeathInventory((ServerPlayer) (Object) this);
    }

    @ModifyExpressionValue(method = "restoreFrom", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/GameRules;getBoolean(Lnet/minecraft/world/level/GameRules$Key;)Z"))
    private boolean twoh$restoreDeathInventory(boolean keepInventory, @Local(argsOnly = true) ServerPlayer oldPlayer) {
        return keepInventory || TwohWorldRuleHooks.retainsDeathInventory(oldPlayer);
    }
}
