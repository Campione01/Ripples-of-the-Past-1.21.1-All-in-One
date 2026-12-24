package rotp.core.mechanics.clothes.client.layer;

import javax.annotation.Nullable;

import rotp.core.api.client.render.BodyPartLayers;
import rotp.core.api.client.render.ScopedHumanoidArmorVisibility;
import rotp.core.client.rendertype.AlphaMultiBufferSource;
import rotp.core.client.rendertype.ModRenderTypes;
import rotp.core.compat.v1_21_4.renderstate.EntityRenderState;
import rotp.core.compat.v1_21_4.renderstate.ExtractRSExtensionManually;
import rotp.core.init.ModItemDataComponents;
import rotp.core.mechanics.clothes.ClothesArmorPriority;
import rotp.core.mechanics.clothes.itemdata.ClothesSlotType;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;

import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;

/** The clothes on one part of the wearer's body where another renderer draws that part away from the body. */
public final class BodyPartClothes {
	private BodyPartClothes() {}

	/**
	 * Whether the wearer is drawn with a piece in the slot, which takes the place of the skin's outer layer there.
	 *
	 * @param firstPerson whether the part is the wearer's own view of his arm
	 */
	public static boolean covers(LivingEntity wearer, ClothesSlotType slot, boolean firstPerson) {
		HumanoidClothesRSExtension clothes = worn(wearer, firstPerson);
		return clothes != null && !clothes.items.get(slot).isEmpty();
	}

	/**
	 * @param poseStack the part's space; the wearer's own pose and movement have no say there
	 * @param firstPerson whether the part is the wearer's own view of his arm
	 */
	public static void render(LivingEntity wearer, BodyPartLayers.Part part, PoseStack poseStack, MultiBufferSource buffers,
			int light, int overlay, int color, boolean firstPerson) {
		if (wearer.isInvisible()) return;
		ClothesModelLoader clothesModels = ClothesModelLoader.getInstance();
		HumanoidClothesRSExtension clothes = clothesModels != null ? worn(wearer, firstPerson) : null;
		if (clothes == null) return;
		ClothesArmorPriority priority = ClothesArmorPriority.current();
		for (ClothesSlotType piece : HumanoidClothesLayer.RENDER_ORDER) {
			if (!priority.showsClothes(wearer, piece)) continue;
			ItemStack clothesItem = clothes.items.get(piece); if (clothesItem.isEmpty()) continue;
			var clothesComponent = clothesItem.get(ModItemDataComponents.CLOTHES_PIECE.get()); if (clothesComponent == null) continue;
			var clothesPiece = clothesComponent.getPiece(); if (clothesPiece == null) continue;
			ClothesModelEntry modelEntry = clothesModels.getClothesModelEntry(clothesPiece.modelId.location()); if (modelEntry == null) continue;

			HumanoidClothesModel clothesModel = modelEntry.getModel();
			EntityRenderState.resetPose(clothesModel);
			clothesModel.setClothesPartsVisibility(clothes.slimModel, piece);
			VertexConsumer vertices = buffers.getBuffer(renderType(clothesPiece.textureActualPath, buffers));
			switch (part) {
				case HEAD -> draw(clothesModel.head, poseStack, vertices, light, overlay, color);
				case BODY -> draw(clothesModel.body, poseStack, vertices, light, overlay, color);
				case RIGHT_ARM -> {
					draw(clothesModel.rightArm, poseStack, vertices, light, overlay, color);
					draw(clothesModel.rightArmSlim, poseStack, vertices, light, overlay, color);
				}
				case LEFT_ARM -> {
					draw(clothesModel.leftArm, poseStack, vertices, light, overlay, color);
					draw(clothesModel.leftArmSlim, poseStack, vertices, light, overlay, color);
				}
				case RIGHT_LEG -> draw(clothesModel.rightLeg, poseStack, vertices, light, overlay, color);
				case LEFT_LEG -> draw(clothesModel.leftLeg, poseStack, vertices, light, overlay, color);
			}
		}
	}

	/**
	 * The body's clothes type draws without blending, so on a part that fades, as a Stand's does, the clothes take the
	 * Stand's blended type, over the part as a skin overlay lies.
	 */
	static RenderType renderType(ResourceLocation texture, MultiBufferSource buffers) {
		return AlphaMultiBufferSource.alphaOf(buffers) < 1.0F ? ModRenderTypes.standSkinOverlay(texture, true, false)
				: ClothesRenderType.get(texture);
	}

	/** What the wearer is drawn in, as the body is (a disguise's clothes included), apart from the state being drawn around it. */
	@Nullable
	static HumanoidClothesRSExtension worn(LivingEntity wearer, boolean firstPerson) {
		HumanoidClothesRSExtension clothes = new HumanoidClothesRSExtension();
		ExtractRSExtensionManually.extractClothes(clothes, wearer, firstPerson);
		return clothes.hasClothesComponent ? clothes : null;
	}

	static void draw(ModelPart clothes, PoseStack poseStack, VertexConsumer vertices, int light, int overlay, int color) {
		clothes.loadPose(PartPose.ZERO);
		clothes.render(poseStack, vertices, light, overlay, color);
	}

	/**
	 * A part that is away takes its clothes along, so where the wearer's own model leaves the part out, its body wears
	 * nothing there. A model hidden as a whole, for a disguise, still wears all of them but those of the parts named as
	 * away for this render.
	 */
	static void leaveOutPartsAway(HumanoidModel<?> wearer, HumanoidModel<?> clothes, ModelPart rightArmSlim, ModelPart leftArmSlim) {
		boolean replaced = !wearer.head.visible && !wearer.body.visible && !wearer.rightArm.visible && !wearer.leftArm.visible
				&& !wearer.rightLeg.visible && !wearer.leftLeg.visible;
		boolean rightArm = wears(wearer.rightArm, replaced, ScopedHumanoidArmorVisibility.Part.RIGHT_ARM);
		boolean leftArm = wears(wearer.leftArm, replaced, ScopedHumanoidArmorVisibility.Part.LEFT_ARM);
		clothes.head.visible &= wears(wearer.head, replaced, ScopedHumanoidArmorVisibility.Part.HEAD);
		clothes.body.visible &= wears(wearer.body, replaced, ScopedHumanoidArmorVisibility.Part.BODY);
		clothes.rightArm.visible &= rightArm;
		rightArmSlim.visible &= rightArm;
		clothes.leftArm.visible &= leftArm;
		leftArmSlim.visible &= leftArm;
		clothes.rightLeg.visible &= wears(wearer.rightLeg, replaced, ScopedHumanoidArmorVisibility.Part.RIGHT_LEG);
		clothes.leftLeg.visible &= wears(wearer.leftLeg, replaced, ScopedHumanoidArmorVisibility.Part.LEFT_LEG);
	}

	private static boolean wears(ModelPart own, boolean replaced, ScopedHumanoidArmorVisibility.Part part) {
		return replaced ? !ScopedHumanoidArmorVisibility.isPartAway(part) : own.visible;
	}
}
