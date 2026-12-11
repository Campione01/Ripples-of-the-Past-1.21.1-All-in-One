package rotp.addons.d4c.mixin.client;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.vertex.PoseStack;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import rotp.addons.d4c.client.mummy.D4CMummyClient;

import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.world.entity.Entity;

/**
 * A Love Train vessel's renderer draws into the mummified buffers. Every entity renderer is called here, so players,
 * mobs, villagers with their layers and all three maid paths (Bedrock, GeckoLib, YSM) are covered; its shadow, fire
 * and hitbox, drawn after the call, are not. A wrap, so it chains with other wraps of the same call.
 */
@Mixin(EntityRenderDispatcher.class)
abstract class EntityRenderDispatcherMummyMixin {
    @WrapOperation(
            method = "render(Lnet/minecraft/world/entity/Entity;DDDFFLcom/mojang/blaze3d/vertex/PoseStack;"
                    + "Lnet/minecraft/client/renderer/MultiBufferSource;I)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/entity/EntityRenderer;render("
                    + "Lnet/minecraft/world/entity/Entity;FFLcom/mojang/blaze3d/vertex/PoseStack;"
                    + "Lnet/minecraft/client/renderer/MultiBufferSource;I)V"))
    private void rotpD4c$mummified(EntityRenderer<?> renderer, Entity entity, float yaw, float partialTick,
            PoseStack pose, MultiBufferSource buffer, int light, Operation<Void> original) {
        original.call(renderer, entity, yaw, partialTick, pose, D4CMummyClient.bufferFor(entity, buffer), light);
    }
}
