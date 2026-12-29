package rotp.addons.lonesomeme.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import rotp.addons.lonesomeme.arm.RopeArmEntity;

@Mixin(GameRenderer.class)
abstract class RopeArmPickMixin {
    @ModifyExpressionValue(method = "pick(Lnet/minecraft/world/entity/Entity;DDF)Lnet/minecraft/world/phys/HitResult;",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/Entity;getEyePosition(F)Lnet/minecraft/world/phys/Vec3;"))
    private Vec3 rotp_lonesomeme$aimFromTheEyeOfTheArm(Vec3 eye, @Local(argsOnly = true) Entity entity,
            @Local(argsOnly = true) float partialTick) {
        return entity instanceof RopeArmEntity arm ? arm.getEye(partialTick) : eye;
    }
}
