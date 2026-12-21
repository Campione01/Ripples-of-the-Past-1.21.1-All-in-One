package rotp.core.mechanics.clothes.client.layer;

import rotp.core.api.client.render.BodyPartLayers;
import rotp.core.compat.v1_21_4.renderstate.EntityRenderState;
import rotp.core.init.ModItemDataComponents;
import rotp.core.mechanics.clothes.ClothesArmorPriority;
import rotp.core.mechanics.clothes.itemdata.ClothesSlotType;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;

import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;

/** The clothes on one part of the wearer's body where another renderer draws that part away from the body. */
public final class BodyPartClothes {
	private BodyPartClothes() {}

	/** Whether the wearer has a piece in the slot, which takes the place of the skin's outer layer there. */
	public static boolean covers(LivingEntity wearer, ClothesSlotType slot) {
		HumanoidClothesRSExtension clothes = new HumanoidClothesRSExtension();
		return clothes.extract(wearer) && !clothes.items.get(slot).isEmpty();
	}

	/** @param poseStack the part's space; the wearer's own pose and movement have no say there */
	public static void render(LivingEntity wearer, BodyPartLayers.Part part, PoseStack poseStack, MultiBufferSource buffers,
			int light, int overlay, int color) {
		if (wearer.isInvisible()) return;
		ClothesModelLoader clothesModels = ClothesModelLoader.getInstance();
		HumanoidClothesRSExtension clothes = new HumanoidClothesRSExtension();
		if (clothesModels == null || !clothes.extract(wearer)) return;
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
			VertexConsumer vertices = buffers.getBuffer(ClothesRenderType.get(clothesPiece.textureActualPath));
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

	static void draw(ModelPart clothes, PoseStack poseStack, VertexConsumer vertices, int light, int overlay, int color) {
		clothes.loadPose(PartPose.ZERO);
		clothes.render(poseStack, vertices, light, overlay, color);
	}

	/**
	 * A part that is away takes its clothes along, so where the wearer's own model leaves the part out, its body wears
	 * nothing there. A model hidden as a whole, for a disguise, still wears all of them.
	 */
	static void leaveOutPartsAway(HumanoidModel<?> wearer, HumanoidModel<?> clothes, ModelPart rightArmSlim, ModelPart leftArmSlim) {
		if (!wearer.head.visible && !wearer.body.visible && !wearer.rightArm.visible && !wearer.leftArm.visible
				&& !wearer.rightLeg.visible && !wearer.leftLeg.visible) return;
		clothes.head.visible &= wearer.head.visible;
		clothes.body.visible &= wearer.body.visible;
		clothes.rightArm.visible &= wearer.rightArm.visible;
		rightArmSlim.visible &= wearer.rightArm.visible;
		clothes.leftArm.visible &= wearer.leftArm.visible;
		leftArmSlim.visible &= wearer.leftArm.visible;
		clothes.rightLeg.visible &= wearer.rightLeg.visible;
		clothes.leftLeg.visible &= wearer.leftLeg.visible;
	}
}
