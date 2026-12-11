package rotp.addons.twoh.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.server.commands.DamageCommand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import rotp.addons.twoh.TwohCommandDamage;

/** H1-D33: the /damage command's hurt runs marked as command damage, which the aura armor lets through (design 9.6). */
@Mixin(DamageCommand.class)
abstract class CommandDamageMixin {
    @WrapOperation(method = "damage", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/Entity;hurt(Lnet/minecraft/world/damagesource/DamageSource;F)Z"))
    private static boolean twoh$markCommandDamage(Entity target, DamageSource source, float amount,
                                                  Operation<Boolean> original) {
        return TwohCommandDamage.run(() -> original.call(target, source, amount));
    }
}
