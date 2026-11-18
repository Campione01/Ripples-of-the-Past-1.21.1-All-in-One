package rotp.core.mixin.client.render;

import java.util.List;
import java.util.Objects;

import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import rotp.core.api.client.render.ClientStarField;
import rotp.core.api.client.render.ClientStarFields;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexBuffer;

import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.ShaderInstance;

/**
 * ClientStarFields: with a provider's field the star buffer is built from it in position-and-colour format and drawn
 * with the position-and-colour shader. With none, no line here runs past its first test and vanilla's mesh, shader and
 * seed 10842 are as they were.
 */
@Mixin(LevelRenderer.class)
public abstract class LevelRendererStarFieldMixin {
	@Shadow private ClientLevel level;
	@Shadow private VertexBuffer starBuffer;

	@Shadow
	protected abstract void createStars();

	// The key last asked of the providers (also when the field was refused), and whether the buffer holds a field.
	@Unique private Long jojo_ripples$checkedStarKey;
	@Unique private boolean jojo_ripples$starsFromField;
	@Unique private List<ClientStarField.Star> jojo_ripples$pendingStars;

	@Inject(
			method = "renderSky(Lorg/joml/Matrix4f;"
					+ "Lorg/joml/Matrix4f;F"
					+ "Lnet/minecraft/client/Camera;Z"
					+ "Ljava/lang/Runnable;)V",
			at = @At("HEAD"))
	private void jojo_ripples$syncStarField(
			Matrix4f frustumMatrix,
			Matrix4f projectionMatrix,
			float partialTick,
			Camera camera,
			boolean foggy,
			Runnable skyFogSetup,
			CallbackInfo ci) {
		ClientLevel renderLevel = level;
		if (renderLevel == null) {
			return;
		}
		ClientStarFields.Active active = ClientStarFields.resolve(renderLevel);
		Long wanted = active != null ? active.key() : null;
		if (Objects.equals(wanted, jojo_ripples$checkedStarKey)) {
			return;
		}
		jojo_ripples$checkedStarKey = wanted;
		List<ClientStarField.Star> stars = active != null ? ClientStarFields.drawableStars(active) : List.of();
		boolean fromField = !stars.isEmpty();
		if (!ClientStarFields.rebuildNeeded(jojo_ripples$starsFromField, fromField)) {
			return;
		}
		jojo_ripples$pendingStars = fromField ? stars : null;
		try {
			createStars();
		}
		finally {
			jojo_ripples$pendingStars = null;
		}
		jojo_ripples$starsFromField = fromField;
	}

	@Inject(
			method = "drawStars(Lcom/mojang/blaze3d/vertex/Tesselator;)"
					+ "Lcom/mojang/blaze3d/vertex/MeshData;",
			at = @At("HEAD"),
			cancellable = true)
	private void jojo_ripples$drawFieldStars(
			Tesselator tesselator,
			CallbackInfoReturnable<MeshData> cir) {
		List<ClientStarField.Star> stars = jojo_ripples$pendingStars;
		if (stars != null) {
			cir.setReturnValue(ClientStarFields.buildMesh(tesselator, stars));
		}
	}

	@WrapOperation(
			method = "renderSky(Lorg/joml/Matrix4f;"
					+ "Lorg/joml/Matrix4f;F"
					+ "Lnet/minecraft/client/Camera;Z"
					+ "Ljava/lang/Runnable;)V",
			at = @At(
					value = "INVOKE",
					target = "Lcom/mojang/blaze3d/vertex/VertexBuffer;"
							+ "drawWithShader(Lorg/joml/Matrix4f;"
							+ "Lorg/joml/Matrix4f;"
							+ "Lnet/minecraft/client/renderer/ShaderInstance;)V"))
	private void jojo_ripples$drawFieldStarsWithColour(
			VertexBuffer buffer,
			Matrix4f modelView,
			Matrix4f projection,
			ShaderInstance shader,
			Operation<Void> original) {
		original.call(buffer, modelView, projection,
				jojo_ripples$starsFromField && buffer == starBuffer
						? GameRenderer.getPositionColorShader()
						: shader);
	}
}
