package rotp.core.client.entityrender.stand;

import java.util.List;

import org.joml.Matrix4f;

import rotp.core.client.rendertype.AlphaMultiBufferSource;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.compat.v1_21_4.renderstate.RenderStateCrutches;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;

import net.minecraft.client.renderer.ItemInHandRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;

public class StandItemInHandLayer<
			T extends StandEntity,
			S extends StandEntityRenderState,
			M extends StandEntityModel<T, S>>
		extends RenderLayer<T, M> {
	private final ItemInHandRenderer itemInHandRenderer;

	public StandItemInHandLayer(RenderLayerParent<T, M> renderer, ItemInHandRenderer itemInHandRenderer) {
		super(renderer);
		this.itemInHandRenderer = itemInHandRenderer;
	}

	@Override
	public void render(PoseStack poseStack, MultiBufferSource buffer, int packedLight, T entity,
			float limbSwing, float limbSwingAmount, float partialTicks, float ageInTicks,
			float netHeadYaw, float headPitch) {
		StandEntityRenderState renderState = RenderStateCrutches.currentStandEntityRenderState;
		if (renderState == null || renderState.alpha <= 0.0F
				|| renderState.isInvisibleToPlayer && !renderState.visibleForSpectator) {
			return;
		}

		boolean rightHanded = entity.getMainArm() == HumanoidArm.RIGHT;
		ItemStack leftItem = rightHanded ? entity.getOffhandItem() : entity.getMainHandItem();
		ItemStack rightItem = rightHanded ? entity.getMainHandItem() : entity.getOffhandItem();
		boolean renderRight = HumanoidPart.contains(renderState.visibleParts, HumanoidPart.RIGHT_ARM) && !rightItem.isEmpty();
		boolean renderLeft = HumanoidPart.contains(renderState.visibleParts, HumanoidPart.LEFT_ARM) && !leftItem.isEmpty();
		if (!renderRight && !renderLeft) {
			return;
		}

		AlphaMultiBufferSource alphaBuffer = AlphaMultiBufferSource.wrapItems(buffer, renderState.alpha);
		poseStack.pushPose();
		// The parent already scales the whole Stand, including juvenile hands and their item anchors.
		if (renderRight) {
			renderArmWithItem(entity, renderState, rightItem, HumanoidArm.RIGHT, poseStack, alphaBuffer, packedLight);
		}
		if (renderLeft) {
			renderArmWithItem(entity, renderState, leftItem, HumanoidArm.LEFT, poseStack, alphaBuffer, packedLight);
		}
		renderAfterimages(entity, renderState, rightItem, leftItem, poseStack, buffer, packedLight);
		poseStack.popPose();
	}

	private void renderArmWithItem(T entity, StandEntityRenderState renderState, ItemStack itemStack, HumanoidArm arm,
			PoseStack poseStack, AlphaMultiBufferSource buffer, int packedLight) {
		poseStack.pushPose();
		getParentModel().translateToHand(arm, renderState.hold(arm), renderState.heldSizeOfFiles, poseStack);
		renderInHand(entity, renderState, itemStack, arm, false, poseStack, buffer, packedLight);
		buffer.endItem();
		poseStack.popPose();
	}

	private void renderInHand(T entity, StandEntityRenderState renderState, ItemStack itemStack, HumanoidArm arm, boolean afterimage,
			PoseStack poseStack, MultiBufferSource buffer, int packedLight) {
		if (renderState.holdsWeapon(arm) && SlashBladeInHand.draw(itemStack, arm, !afterimage, poseStack, buffer, packedLight)) {
			return;
		}
		boolean leftArm = arm == HumanoidArm.LEFT;
		ItemDisplayContext displayContext = displayContext(arm);
		poseStack.mulPose(Axis.XP.rotationDegrees(-90.0F));
		poseStack.mulPose(Axis.YP.rotationDegrees(180.0F));
		poseStack.translate((leftArm ? -1.0F : 1.0F) / 16.0F, 0.125F, -0.625F);
		itemInHandRenderer.renderItem(entity, itemStack, displayContext, leftArm, poseStack, buffer, packedLight);
	}

	private static ItemDisplayContext displayContext(HumanoidArm arm) {
		return arm == HumanoidArm.LEFT ? ItemDisplayContext.THIRD_PERSON_LEFT_HAND : ItemDisplayContext.THIRD_PERSON_RIGHT_HAND;
	}

	/** Whether an item model says nothing about this hand of a third person: it would lie across the hand at full size. */
	static boolean hasNoPlaceInHand(BakedModel model, HumanoidArm arm) {
		if (model.isCustomRenderer()) {
			return false;
		}
		// asked by drawing: a model made of several answers getTransforms() with none
		PoseStack place = new PoseStack();
		model.applyTransform(displayContext(arm), place, arm == HumanoidArm.LEFT);
		return place.last().pose().equals(new Matrix4f());
	}

	private void renderAfterimages(T entity, StandEntityRenderState renderState, ItemStack rightItem, ItemStack leftItem,
			PoseStack poseStack, MultiBufferSource buffer, int packedLight) {
		List<AfterimageWeapons.Copy> copies = renderState.afterimageWeapons.take();
		if (copies.isEmpty()) {
			return;
		}
		ItemStack rightCopy = withoutGlint(rightItem);
		ItemStack leftCopy = withoutGlint(leftItem);
		AlphaMultiBufferSource.FadingCopies fading = new AlphaMultiBufferSource.FadingCopies(buffer);
		for (AfterimageWeapons.Copy copy : copies) {
			fading.next(renderState.alpha * copy.alpha);
			poseStack.pushPose();
			poseStack.last().pose().set(copy.pose);
			poseStack.last().normal().set(copy.normal);
			StandOutlineBuffers.beginSwing(copy.alpha);
			try {
				renderInHand(entity, renderState, copy.arm == HumanoidArm.RIGHT ? rightCopy : leftCopy, copy.arm, true, poseStack, fading,
						packedLight);
			}
			finally {
				StandOutlineBuffers.endSwing();
			}
			poseStack.popPose();
		}
	}

	// the glint does not fade with a copy, and would draw each one a second time
	private static ItemStack withoutGlint(ItemStack stack) {
		if (stack.isEmpty() || !stack.hasFoil()) {
			return stack;
		}
		ItemStack plain = stack.copy();
		plain.set(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, false);
		return plain;
	}
}
