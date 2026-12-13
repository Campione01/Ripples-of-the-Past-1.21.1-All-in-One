package rotp.core.mixin.client.hitfeel;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.vertex.PoseStack;

import rotp.core.client.hitfeel.HitStop;

import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.world.entity.Entity;

@Mixin(LevelRenderer.class)
public abstract class LevelRendererHitStopMixin {
	/**
	 * A held entity's model is drawn at the moment its hold began (HitStop), and only its model: where it stands was taken
	 * with the frame's own partial tick before, so it keeps moving and nothing jumps when the hold ends.
	 */
	@WrapOperation(method = "renderEntity", require = 1, at = @At(value = "INVOKE",
			target = "Lnet/minecraft/client/renderer/entity/EntityRenderDispatcher;render(Lnet/minecraft/world/entity/Entity;"
					+ "DDDFFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V"))
	private void jojo_ripples$holdHitModel(EntityRenderDispatcher dispatcher, Entity entity, double x, double y, double z,
			float yaw, float partialTick, PoseStack poseStack, MultiBufferSource buffers, int light, Operation<Void> original) {
		float held = HitStop.isEmpty() ? partialTick : HitStop.partialTick(entity.getId(), entity.tickCount, partialTick);
		original.call(dispatcher, entity, x, y, z, yaw, held, poseStack, buffers, light);
	}
}
