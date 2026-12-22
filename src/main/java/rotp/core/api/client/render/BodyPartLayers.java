package rotp.core.api.client.render;

import rotp.core.client.firstperson.FirstPersonRender;
import rotp.core.client.rendertype.AlphaMultiBufferSource;
import rotp.core.client.rendertype.ModRenderTypes;
import rotp.core.mechanics.clothes.client.layer.BodyPartClothes;
import rotp.core.mechanics.clothes.itemdata.ClothesSlotType;
import com.mojang.blaze3d.vertex.PoseStack;

import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.player.PlayerModelPart;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

/**
 * What a wearer has on a part of its body that another renderer draws at a place of its own, away from the body: a limb
 * that flies or lies apart, an upper body that comes out somewhere else.
 *
 * <p>Every part takes the clothes worn on it. An arm also takes the other arm layers of the first-person hand,
 * {@link FirstPersonPostArmLayers} included.</p>
 */
@OnlyIn(Dist.CLIENT)
public final class BodyPartLayers {
	private BodyPartLayers() {}

	/** Whether the part shows the skin's outer layer: worn clothes take its place, as they do on the body. */
	public static boolean showsOuterLayer(LivingEntity wearer, Part part) {
		return showsOuterLayer(wearer, part, false);
	}

	/**
	 * {@link #showsOuterLayer(LivingEntity, Part)} for the clothes the wearer is drawn in where he sees the part himself or
	 * where others see it: a disguise may show him his own.
	 *
	 * @param firstPerson whether the part is the wearer's own view of his arm
	 */
	public static boolean showsOuterLayer(LivingEntity wearer, Part part, boolean firstPerson) {
		return !BodyPartClothes.covers(wearer, part.clothes, firstPerson)
				&& (!(wearer instanceof Player player) || player.isModelPartShown(part.outerLayer));
	}

	/**
	 * Draws what the wearer has on the part. The caller has drawn the part itself, as the last thing through {@code buffers}.
	 *
	 * @param poseStack the part's space: its pivot is the origin and its box is the player model's
	 * @param overlay the overlay the part was drawn with, which its clothes take too
	 * @param color the colour the part was drawn with, which its clothes take too
	 */
	public static void render(LivingEntity wearer, Part part, PoseStack poseStack, MultiBufferSource buffers, int light,
			int overlay, int color, float partialTick) {
		render(wearer, part, poseStack, buffers, light, overlay, color, partialTick, false);
	}

	/**
	 * {@link #render(LivingEntity, Part, PoseStack, MultiBufferSource, int, int, int, float)} for a part the wearer may be
	 * seeing himself, as his own first-person arms: a disguise may show him his own clothes there.
	 *
	 * @param firstPerson whether the part is the wearer's own first-person view of it
	 */
	public static void render(LivingEntity wearer, Part part, PoseStack poseStack, MultiBufferSource buffers, int light,
			int overlay, int color, float partialTick, boolean firstPerson) {
		ModRenderTypes.drawLayersOver(AlphaMultiBufferSource.lastTypeOf(buffers), () -> {
			switch (part) {
				case RIGHT_ARM, LEFT_ARM -> FirstPersonRender.renderLayersOnArm(wearer, poseStack, buffers, light,
						part == Part.LEFT_ARM ? HumanoidArm.LEFT : HumanoidArm.RIGHT, partialTick, overlay, color, firstPerson);
				default -> {
					poseStack.pushPose();
					part.growLayers(poseStack);
					BodyPartClothes.render(wearer, part, poseStack, buffers, light, overlay, color, firstPerson);
					poseStack.popPose();
				}
			}
		});
	}

	public enum Part {
		HEAD(ClothesSlotType.HEAD, PlayerModelPart.HAT, 0.0F, -4.0F),
		BODY(ClothesSlotType.CHEST, PlayerModelPart.JACKET, 0.0F, 6.0F),
		RIGHT_ARM(ClothesSlotType.CHEST, PlayerModelPart.RIGHT_SLEEVE, -1.0F, 4.0F),
		LEFT_ARM(ClothesSlotType.CHEST, PlayerModelPart.LEFT_SLEEVE, 1.0F, 4.0F),
		RIGHT_LEG(ClothesSlotType.LEGS, PlayerModelPart.RIGHT_PANTS_LEG, 0.0F, 6.0F),
		LEFT_LEG(ClothesSlotType.LEGS, PlayerModelPart.LEFT_PANTS_LEG, 0.0F, 6.0F);

		/** Clothes lie on the part's own faces, and through two poses their corners round apart from the part's. */
		private static final float LAYER_GROWTH = 1.0005F;

		private final ClothesSlotType clothes;
		private final PlayerModelPart outerLayer;
		private final float middleX;
		private final float middleY;

		/** @param middleX the middle of the player model's box, in pixels from the part's pivot */
		Part(ClothesSlotType clothes, PlayerModelPart outerLayer, float middleX, float middleY) {
			this.clothes = clothes;
			this.outerLayer = outerLayer;
			this.middleX = middleX;
			this.middleY = middleY;
		}

		public static Part arm(HumanoidArm side) {
			return side == HumanoidArm.LEFT ? LEFT_ARM : RIGHT_ARM;
		}

		/** Grows what is drawn next in the part's space around the middle of the part's box. */
		public void growLayers(PoseStack poseStack) {
			poseStack.translate(middleX / 16.0F, middleY / 16.0F, 0.0F);
			poseStack.scale(LAYER_GROWTH, LAYER_GROWTH, LAYER_GROWTH);
			poseStack.translate(-middleX / 16.0F, -middleY / 16.0F, 0.0F);
		}
	}
}
