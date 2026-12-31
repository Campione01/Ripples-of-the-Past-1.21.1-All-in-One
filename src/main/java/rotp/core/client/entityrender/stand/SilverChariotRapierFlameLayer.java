package rotp.core.client.entityrender.stand;

import rotp.core.api.client.render.ClientRenderCompatibility;
import rotp.core.api.client.render.EntityMaskPostEffect;
import rotp.core.client.entityrender.ModelPartWithName;
import rotp.core.client.entityrender.ModelWithExtraFeatures;
import rotp.core.client.rendertype.ModRenderTypes;
import rotp.core.client.util.functions.ClientUtil;
import rotp.core.core.JojoMod;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.compat.v1_21_4.renderstate.RenderStateCrutches;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FastColor;
import net.minecraft.util.Mth;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.phys.Vec3;

/**
 * Silver Chariot's rapier set on fire by Magician's Red burns with Magician's Red's own fire: its animated
 * {@code mr_fire} sprites, at full brightness, in the quads its body flames and Red Bind are drawn with, sized and
 * spaced along the blade as Red Bind's rope flames are along the rope.
 */
public class SilverChariotRapierFlameLayer<
				T extends StandEntity,
				S extends StandEntityRenderState,
				M extends StandEntityModel<T, S>>
		extends RenderLayer<T, M> {
	static final ResourceLocation MR_FIRE_0 = JojoMod.resLoc("block/mr_fire_0");
	static final ResourceLocation MR_FIRE_1 = JojoMod.resLoc("block/mr_fire_1");
	/** MRRedBindRenderer's rope flame, in pixels: two wide, three long, one every three pixels. */
	static final float FLAME_WIDTH = 2.0F;
	static final float FLAME_HEIGHT = 3.0F;
	/** Where the flames start along the blade, guard to tip, in the rapier's pixels; the last one licks the tip. */
	static final float[] FLAME_STARTS = {-2.0F, -4.75F, -7.5F, -10.25F, -13.0F};

	private static final float[] SPRITE_UV = new float[8];
	private static final float[] WORLD_POINTS = new float[RapierFire.POINTS * 3];
	private final StandEntityRenderer<?, ?, ?> standRenderer;

	public SilverChariotRapierFlameLayer(RenderLayerParent<T, M> renderer) {
		super(renderer);
		this.standRenderer = renderer instanceof StandEntityRenderer<?, ?, ?> stand ? stand : null;
	}

	/**
	 * The flames while the blade burns or dies down; the smoke, flashes and steam of RapierFire once a tick from the
	 * Stand itself, never from its afterimages or a mask or shadow pass.
	 */
	@Override
	public void render(PoseStack poseStack, MultiBufferSource buffer, int packedLight, T entity,
			float walkAnimPos, float walkAnimSpeed, float partialTick,
			float ticks, float headYRotation, float headXRotation) {
		StandEntityRenderState renderState = RenderStateCrutches.currentStandEntityRenderState;
		if (renderState == null || renderState.alpha <= 0.0F || !renderState.silverChariotRapierVisible) {
			return;
		}
		if (renderState.isInvisibleToPlayer && !renderState.visibleForSpectator) {
			return;
		}
		boolean capture = EntityMaskPostEffect.isCapturePass() || ClientRenderCompatibility.isIrisShadowPass();
		boolean itself = !capture && (standRenderer == null || !standRenderer.rendersAfterimage());
		float strength = RapierFire.strength(entity, renderState.silverChariotRapierOnFire, partialTick);
		if (strength <= 0.0F && !(itself && RapierFire.pending(entity))) {
			return;
		}
		ModelPartWithName[] rapierPath = rapierPath(renderState);
		if (rapierPath == null || !isModelPathVisible(rapierPath)) {
			return;
		}
		poseStack.pushPose();
		for (ModelPartWithName modelPart : rapierPath) {
			modelPart.part().translateAndRotate(poseStack);
		}
		if (strength > 0.0F) {
			renderRapierFlames(poseStack, buffer.getBuffer(ModRenderTypes.standEmissive(InventoryMenu.BLOCK_ATLAS)),
					fireSprites(), flameColor(renderState.alpha * strength));
		}
		if (itself) {
			emit(entity, poseStack);
		}
		poseStack.popPose();
	}

	private static void emit(StandEntity entity, PoseStack poseStack) {
		if (RapierFire.inWorldPass()) {
			float scale = RapierFire.bladePoints(poseStack.last().pose(), WORLD_POINTS, 0);
			Vec3 camera = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
			for (int i = 0; i < RapierFire.POINTS; i++) {
				WORLD_POINTS[i * 3] += (float) camera.x;
				WORLD_POINTS[i * 3 + 1] += (float) camera.y;
				WORLD_POINTS[i * 3 + 2] += (float) camera.z;
			}
			RapierFire.emit(entity, WORLD_POINTS, RapierFire.POINTS, scale);
			return;
		}
		// drawn outside the world (its arms in its own view): from in front of it at shoulder height
		Vec3 look = entity.getLookAngle();
		WORLD_POINTS[0] = (float) (entity.getX() + look.x * 0.8);
		WORLD_POINTS[1] = (float) (entity.getY() + entity.getBbHeight() * 0.7 + look.y * 0.8);
		WORLD_POINTS[2] = (float) (entity.getZ() + look.z * 0.8);
		RapierFire.emit(entity, WORLD_POINTS, 1, 1.0F);
	}

	void renderClassicOutline(PoseStack poseStack, MultiBufferSource buffer, StandEntityRenderState renderState) {
		if (renderState == null || !renderState.silverChariotRapierVisible || !renderState.silverChariotRapierOnFire
				|| renderState.isInvisibleToPlayer && !renderState.visibleForSpectator) {
			return;
		}
		ModelPartWithName[] rapierPath = rapierPath(renderState);
		if (rapierPath == null || !isModelPathVisible(rapierPath)) {
			return;
		}
		poseStack.pushPose();
		for (ModelPartWithName modelPart : rapierPath) {
			modelPart.part().translateAndRotate(poseStack);
		}
		renderRapierFlames(poseStack, buffer.getBuffer(ModRenderTypes.standOutline(RenderType.outline(InventoryMenu.BLOCK_ATLAS),
				InventoryMenu.BLOCK_ATLAS, renderState.bodyOutlineShare())), fireSprites(), -1);
		poseStack.popPose();
	}

	private ModelPartWithName[] rapierPath(StandEntityRenderState renderState) {
		return ((ModelWithExtraFeatures) getParentModel()).jojo_ripples$getPathToModelPart(
				renderState.silverChariotRapierInLeftHand ? LeftRapier.LEFT + LeftRapier.RAPIER : LeftRapier.RAPIER);
	}

	private static boolean isModelPathVisible(ModelPartWithName[] modelPath) {
		for (ModelPartWithName modelPart : modelPath) {
			if (!modelPart.part().visible) {
				return false;
			}
		}
		return true;
	}

	@Override
	public ResourceLocation getTextureLocation(T entity) {
		return InventoryMenu.BLOCK_ATLAS;
	}

	/** The two MR fire sprites' corners in the block atlas: u0, v0, u1, v1 of each. */
	private static float[] fireSprites() {
		TextureAtlasSprite fire0 = Minecraft.getInstance().getTextureAtlas(InventoryMenu.BLOCK_ATLAS).apply(MR_FIRE_0);
		TextureAtlasSprite fire1 = Minecraft.getInstance().getTextureAtlas(InventoryMenu.BLOCK_ATLAS).apply(MR_FIRE_1);
		SPRITE_UV[0] = fire0.getU0();
		SPRITE_UV[1] = fire0.getV0();
		SPRITE_UV[2] = fire0.getU1();
		SPRITE_UV[3] = fire0.getV1();
		SPRITE_UV[4] = fire1.getU0();
		SPRITE_UV[5] = fire1.getV0();
		SPRITE_UV[6] = fire1.getU1();
		SPRITE_UV[7] = fire1.getV1();
		return SPRITE_UV;
	}

	/** The rapier's flames in its own model space, the blade along -Z from the guard. */
	static void renderRapierFlames(PoseStack poseStack, VertexConsumer vertexBuilder, float[] spriteUv, int color) {
		for (float start : FLAME_STARTS) {
			poseStack.pushPose();
			poseStack.translate(0.0F, 0.0F, start / 16.0F);
			poseStack.mulPose(Axis.XN.rotationDegrees(90));
			renderFlame(poseStack, vertexBuilder, FLAME_WIDTH / 16.0F, FLAME_HEIGHT / 16.0F, spriteUv, color);
			poseStack.popPose();
		}
	}

	/** Magician's Red's flame quads (MRRedBindRenderer.renderFlame, MagiciansRedFlameLayer.renderFlame), rising along +Y. */
	private static void renderFlame(PoseStack poseStack, VertexConsumer vertexBuilder, float width, float height,
			float[] spriteUv, int color) {
		for (int yRot = 0; yRot < 4; yRot++) {
			poseStack.pushPose();
			float flameScale = width * 1.4F;
			poseStack.scale(flameScale, flameScale, flameScale);
			float xHalfWidth = 0.5F;
			float xOffset = 0.0F;
			float heightLeft = height / flameScale;
			float yOffset = 0.0F;
			poseStack.mulPose(Axis.YP.rotation(yRot * Mth.HALF_PI));
			poseStack.translate(0.0D, 0.0D, -0.4F + (int) heightLeft * 0.02F);
			float zOffset = 0.0F;
			for (int i = 0; heightLeft > 0.0F; i++) {
				int sprite = i % 2 == 0 ? 0 : 4;
				float texU0 = spriteUv[sprite];
				float texV0 = spriteUv[sprite + 1];
				float texU1 = spriteUv[sprite + 2];
				float texV1 = spriteUv[sprite + 3];
				if (i / 2 % 2 == 0) {
					float tmp = texU1;
					texU1 = texU0;
					texU0 = tmp;
				}
				vertex(poseStack, vertexBuilder, xHalfWidth - xOffset, xOffset - yOffset, zOffset, texU1, texV1, color);
				vertex(poseStack, vertexBuilder, -xHalfWidth - xOffset, xOffset - yOffset, zOffset, texU0, texV1, color);
				vertex(poseStack, vertexBuilder, -xHalfWidth - xOffset, 1.4F - yOffset, zOffset, texU0, texV0, color);
				vertex(poseStack, vertexBuilder, xHalfWidth - xOffset, 1.4F - yOffset, zOffset, texU1, texV0, color);
				heightLeft -= 0.45F;
				yOffset -= 0.45F;
				xHalfWidth *= 0.9F;
				zOffset += 0.03F;
			}
			poseStack.popPose();
		}
	}

	private static int flameColor(float alpha) {
		return FastColor.ARGB32.color(FastColor.as8BitChannel(alpha), 0xFFFFFFFF);
	}

	/**
	 * As MagiciansRedFlameLayer.vertex, but the normal is the world's up, not the flame's: Magician's Red's body flames
	 * rise upward and so take the full light of the entity shader, while flames trailing along a blade held level would
	 * take half of it and look brown beside them.
	 */
	private static void vertex(PoseStack poseStack, VertexConsumer vertexBuilder, float x, float y, float z, float u, float v,
			int color) {
		vertexBuilder.addVertex(poseStack.last().pose(), x, y, z)
				.setColor(color)
				.setUv(u, v)
				.setOverlay(OverlayTexture.NO_OVERLAY)
				.setLight(ClientUtil.MAX_LIGHT)
				.setNormal(0.0F, 1.0F, 0.0F);
	}
}
