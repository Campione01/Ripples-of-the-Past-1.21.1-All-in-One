package rotp.core.mixin.client.render;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import rotp.core.api.client.render.ObserverWorldRenderPolicies;
import rotp.core.api.client.render.ObserverWorldRenderPolicyProvider.Pass;
import rotp.core.impl.powers.hamon.sunburst.client.SunburstClientEvents;
import com.mojang.blaze3d.vertex.PoseStack;

import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.LevelReader;

@Mixin(EntityRenderDispatcher.class)
public abstract class ObserverWorldRenderShadowMixin {
	// The round shadow lies on the blocks under the entity: where they are not drawn it would hang in the void.
	@Inject(
			method = "renderShadow",
			at = @At("HEAD"),
			cancellable = true)
	private static void jojo_ripples$suppressShadowOnHiddenTerrain(
			PoseStack poseStack,
			MultiBufferSource buffer,
			Entity entity,
			float weight,
			float partialTick,
			LevelReader level,
			float size,
			CallbackInfo ci) {
		// not suppresses(): that one keeps the terrain pass running for Voxy while the blocks are hidden
		if (ObserverWorldRenderPolicies.hiddenInFrame(Pass.TERRAIN)) {
			ci.cancel();
		}
	}

	// A body in pieces casts none.
	@Inject(
			method = "renderShadow",
			at = @At("HEAD"),
			cancellable = true)
	private static void jojo_ripples$suppressShadowOfBrokenBody(
			PoseStack poseStack,
			MultiBufferSource buffer,
			Entity entity,
			float weight,
			float partialTick,
			LevelReader level,
			float size,
			CallbackInfo ci) {
		if (SunburstClientEvents.hidesShadow(entity, partialTick)) {
			ci.cancel();
		}
	}
}
