package rotp.addons.twoh.mixin.worldrules;

import javax.annotation.Nullable;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import rotp.addons.twoh.worldrules.TwohWorldRuleHooks;

@Mixin(LivingEntity.class)
public abstract class TwohLivingExperienceMixin {
    @Inject(method = "dropExperience", at = @At("HEAD"), cancellable = true)
    private void twoh$keepDeathExperience(@Nullable Entity killer, CallbackInfo ci) {
        if ((Object) this instanceof ServerPlayer player && TwohWorldRuleHooks.retainsDeathInventory(player)) {
            ci.cancel();
        }
    }
}
