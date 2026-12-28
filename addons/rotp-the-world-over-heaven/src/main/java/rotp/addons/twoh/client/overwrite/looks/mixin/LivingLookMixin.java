package rotp.addons.twoh.client.overwrite.looks.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.vertex.PoseStack;

import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import rotp.addons.twoh.client.overwrite.looks.LookRenderer;

@Mixin(LivingEntityRenderer.class)
abstract class LivingLookMixin {
    /** After-images, outlines, phantoms and echoes pass by the game's dispatcher and ask the renderer of the being itself. */
    @Inject(method = "render(Lnet/minecraft/world/entity/LivingEntity;FFLcom/mojang/blaze3d/vertex/PoseStack;"
            + "Lnet/minecraft/client/renderer/MultiBufferSource;I)V", at = @At("HEAD"), cancellable = true)
    private void twoh$drawInstead(LivingEntity being, float yaw, float partialTick, PoseStack pose, MultiBufferSource buffers, int light,
            CallbackInfo callback) {
        if (LookRenderer.drawInstead(being, yaw, partialTick, pose, buffers, light)) callback.cancel();
    }

    /** His friends see him through his invisibility, whatever he looks like. */
    @WrapOperation(method = "render(Lnet/minecraft/world/entity/LivingEntity;FFLcom/mojang/blaze3d/vertex/PoseStack;"
            + "Lnet/minecraft/client/renderer/MultiBufferSource;I)V", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/LivingEntity;isInvisibleTo(Lnet/minecraft/world/entity/player/Player;)Z"))
    private boolean twoh$askWhomItShows(LivingEntity body, Player viewer, Operation<Boolean> isInvisible) {
        return isInvisible.call(LookRenderer.original(body), viewer);
    }
}
