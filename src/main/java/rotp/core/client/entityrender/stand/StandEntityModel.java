package rotp.core.client.entityrender.stand;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import javax.annotation.Nullable;

import org.joml.Vector3f;

import rotp.core.client.entityanim.RotpAnimDefinition;
import rotp.core.client.entityanim.StandHeadChestLimit;
import rotp.core.client.entityanim.barrage.AfterimageArm;
import rotp.core.client.entityanim.barrage.BarrageSwings;
import rotp.core.client.entityanim.pose.AnimFramePose;
import rotp.core.client.entityanim.pose.AnimFramePose.ModelPartFrame;
import rotp.core.client.entityrender.HiddenModelPartsUtil;
import rotp.core.client.entityrender.ModelPartWithName;
import rotp.core.client.entityrender.ModelWithExtraFeatures;
import rotp.core.client.entityrender.stand.StandEntityRenderState.ObstructionRenderMode;
import rotp.core.core.JojoMod;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.util.functions.MathUtil;
import rotp.core.compat.v1_21_4.Reminder;
import rotp.core.compat.v1_21_4.missingmethods.Model_1_21_2plus;
import rotp.core.compat.v1_21_4.renderstate.EntityRenderState;
import rotp.core.compat.v1_21_4.renderstate.RenderStateCrutches;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;

import net.minecraft.client.model.ArmedModel;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.util.FastColor;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.phys.Vec3;

public class StandEntityModel<T extends StandEntity, S extends StandEntityRenderState> extends EntityModel<T> implements ArmedModel {
	public ModelPart body_rot;
	public ModelPart left_arm_xrot;
	public ModelPart left_arm;
	public ModelPart left_arm_bend;
	public ModelPart right_arm_xrot;
	public ModelPart right_arm;
	public ModelPart right_arm_bend;
	public ModelPart head;
	public ModelPart head_rot;
	public ModelPart torso_no_arms;
	public ModelPart torso_lower;
	public ModelPart torso_bend;
	public ModelPart left_leg_xrot;
	public ModelPart left_leg;
	public ModelPart left_leg_bend;
	public ModelPart right_leg_xrot;
	public ModelPart right_leg;
	public ModelPart right_leg_bend;
	private float alpha = 1.0F;
	/** Made at first use: a subclass may map its arms after this constructor. */
	@Nullable private List<ModelPart> partsBesideArms;
	@Nullable private AfterimageArm leftAfterimageArm;
	@Nullable private AfterimageArm rightAfterimageArm;
	// Star Platinum hair bones present in this model (empty for other Stands)
	private final List<ModelPart> swayingHair;
	private final Map<String, ModelPart> addedItemPoints = new HashMap<>();
	private final Set<String> unknownHoldBones = new HashSet<>();
	private static final ArmorPartVisibility[] SILVER_CHARIOT_ARMOR_PARTS = {
			new ArmorPartVisibility("head_armor", HumanoidPart.HEAD),
			new ArmorPartVisibility("torso_armornt", HumanoidPart.BODY),
			new ArmorPartVisibility("torso_armor", HumanoidPart.BODY),
			new ArmorPartVisibility("left_arm_armor", HumanoidPart.LEFT_ARM),
			new ArmorPartVisibility("left_arm_bend_armor", HumanoidPart.LEFT_ARM),
			new ArmorPartVisibility("right_arm_armor", HumanoidPart.RIGHT_ARM),
			new ArmorPartVisibility("right_arm_bend_armor", HumanoidPart.RIGHT_ARM),
			new ArmorPartVisibility("torso_lower_armor", HumanoidPart.BODY),
			new ArmorPartVisibility("left_leg_armor", HumanoidPart.LEGS),
			new ArmorPartVisibility("left_leg_bend_armor", HumanoidPart.LEGS),
			new ArmorPartVisibility("right_leg_armor", HumanoidPart.LEGS),
			new ArmorPartVisibility("right_leg_bend_armor", HumanoidPart.LEGS)
	};

	public StandEntityModel(ModelPart root) {
//		super(root, RenderType::entityTranslucent);
		super(RenderType::entityTranslucent);
		Model_1_21_2plus _this = (Model_1_21_2plus) this;
		LeftRapier.addTo(root);
		_this.jojo_ripples$initRoot(root);
		body_rot = _this.jojo_ripples$getAnyDescendantWithName("body_rot").orElse(null);
		left_arm_xrot = _this.jojo_ripples$getAnyDescendantWithName("left_arm_xrot").orElse(null);
		left_arm = _this.jojo_ripples$getAnyDescendantWithName("left_arm").orElse(null);
		left_arm_bend = _this.jojo_ripples$getAnyDescendantWithName("left_arm_bend").orElse(null);
		right_arm_xrot = _this.jojo_ripples$getAnyDescendantWithName("right_arm_xrot").orElse(null);
		right_arm = _this.jojo_ripples$getAnyDescendantWithName("right_arm").orElse(null);
		right_arm_bend = _this.jojo_ripples$getAnyDescendantWithName("right_arm_bend").orElse(null);
		head = _this.jojo_ripples$getAnyDescendantWithName("head").orElse(null);
		head_rot = _this.jojo_ripples$getAnyDescendantWithName("head_rot").orElse(null);
		torso_no_arms = _this.jojo_ripples$getAnyDescendantWithName("torso_no_arms").orElse(null);
		torso_lower = _this.jojo_ripples$getAnyDescendantWithName("torso_lower").orElse(null);
		torso_bend = _this.jojo_ripples$getAnyDescendantWithName("torso_bend").orElse(null);
		left_leg_xrot = _this.jojo_ripples$getAnyDescendantWithName("left_leg_xrot").orElse(null);
		left_leg = _this.jojo_ripples$getAnyDescendantWithName("left_leg").orElse(null);
		left_leg_bend = _this.jojo_ripples$getAnyDescendantWithName("left_leg_bend").orElse(null);
		right_leg_xrot = _this.jojo_ripples$getAnyDescendantWithName("right_leg_xrot").orElse(null);
		right_leg = _this.jojo_ripples$getAnyDescendantWithName("right_leg").orElse(null);
		right_leg_bend = _this.jojo_ripples$getAnyDescendantWithName("right_leg_bend").orElse(null);
		swayingHair = StandHairSway.collect(_this::jojo_ripples$getAnyDescendantWithName);
		
		addMissingItemHoldPoints();
		HiddenModelPartsUtil.initHiddenParts(this);
	}
	
	protected void addMissingItemHoldPoints() {
		addMissingItemHoldPoint(left_arm_bend, "left_item");
		addMissingItemHoldPoint(right_arm_bend, "right_item");
	}

	/** Whether this body has two hands to do something with an item: the points where the core draws a held one. */
	public boolean hasHands() {
		ModelWithExtraFeatures parts = (ModelWithExtraFeatures) this;
		return parts.jojo_ripples$getPathToModelPart("left_item") != null && parts.jojo_ripples$getPathToModelPart("right_item") != null;
	}

	private void addMissingItemHoldPoint(@Nullable ModelPart armBend, String pointName) {
		if (armBend != null && !armBend.hasChild(pointName)) {
			ModelPart itemPoint = new ModelPart(new ArrayList<>(), new HashMap<>());
			itemPoint.setInitialPose(PartPose.offset(0, 3.75f, -2.0f));
			itemPoint.resetPose();
			armBend.children.put(pointName, itemPoint);
			addedItemPoints.put(pointName, itemPoint);
		}
	}

	// they are not among the parts the clips move, and an ordinary item stays where it is; a weapon's clips may turn it,
	// and the clips made for using an item aim it by these points
	private void poseAddedItemPoints(S renderState) {
		AnimFramePose drawn = renderState.action.pose;
		AnimFramePose pose = drawn != null && (drawn.movesHeldItem || renderState.weaponInLeftHand || renderState.weaponInRightHand) ? drawn : null;
		addedItemPoints.forEach((name, itemPoint) -> {
			itemPoint.resetPose();
			ModelPartFrame keyed = pose != null ? pose.getIfPresent(name) : null;
			if (keyed != null) {
				keyed.apply(itemPoint, pose.blendWeight, false);
			}
		});
	}

//	@Override // 1.21.2+
	public void setupAnim(S renderState) {
//		super.setupAnim(renderState); // 1.21.2+
		EntityRenderState.resetPose(this);

		HumanoidPart.setPartsVisible(this, renderState.visibleParts);
		
		if (renderState.action.pose != null) {
			RotpAnimDefinition.animate(this, renderState.action.pose);
			if (renderState.action.barrageSwings != null && renderState.action.barrageSwings.isBarragingAnim) {
				AfterimageArm left = afterimageArm(HumanoidArm.LEFT);
				AfterimageArm right = afterimageArm(HumanoidArm.RIGHT);
				if (left != null) left.alignBarragePitch(renderState.xRot);
				if (right != null) right.alignBarragePitch(renderState.xRot);
			}
		}
		else if (head != null) {
			float[] headLookLimit = renderState.skin != null ? renderState.skin.getHeadLookLimit() : null;
			head.xRot = RotpAnimDefinition.limitedLook(renderState.xRot, headLookLimit, 0) * MathUtil.DEG_TO_RAD;
			head.yRot = RotpAnimDefinition.limitedLook(renderState.yRot, headLookLimit, 1) * MathUtil.DEG_TO_RAD;
			Float headChestLimit = renderState.skin != null ? renderState.skin.getHeadChestLimit() : null;
			if (headChestLimit != null) {
				StandHeadChestLimit.applyToParts(head, body_rot, headChestLimit);
			}
		}
		swayHair(renderState.ageInTicks);
		poseAddedItemPoints(renderState);
		applySilverChariotVisualState(renderState);
	}

	// 1.16 SP hair sway, added after the clip pose (resetPose above keeps it from building up)
	private void swayHair(float ticks) {
		for (int i = 0; i < swayingHair.size(); i++) {
			ModelPart hair = swayingHair.get(i);
			PartPose initialPose = hair.getInitialPose();
			hair.xRot += StandHairSway.xRot(ticks, initialPose.x);
			hair.yRot += StandHairSway.yRot(ticks, initialPose.y);
		}
	}

	private void applySilverChariotVisualState(S renderState) {
		for (ArmorPartVisibility part : SILVER_CHARIOT_ARMOR_PARTS) {
			setNamedPartVisible(part.name(), renderState.silverChariotArmorVisible && part.isVisibleIn(renderState.visibleParts));
		}
		boolean rightArm = HumanoidPart.contains(renderState.visibleParts, HumanoidPart.RIGHT_ARM);
		boolean leftArm = HumanoidPart.contains(renderState.visibleParts, HumanoidPart.LEFT_ARM);
		setNamedPartVisible(LeftRapier.BLADE, renderState.silverChariotRapierVisible && rightArm);
		setNamedPartVisible(LeftRapier.LEFT + LeftRapier.BLADE, renderState.silverChariotRapierVisible && leftArm);
		setNamedPartVisible(LeftRapier.LEFT + LeftRapier.RAPIER, renderState.silverChariotRapierInLeftHand && leftArm);
		if (renderState.silverChariotRapierInLeftHand) {
			setNamedPartVisible(LeftRapier.RAPIER, false);
		}
	}

	private void setNamedPartVisible(String partName, boolean visible) {
		((Model_1_21_2plus) this).jojo_ripples$getAnyDescendantWithName(partName)
				.ifPresent(part -> part.visible = visible);
	}

	private record ArmorPartVisibility(String name, HumanoidPart ownerPart) {
		private boolean isVisibleIn(HumanoidPart[] visibleParts) {
			return HumanoidPart.contains(visibleParts, ownerPart);
		}
	}
	
	@SuppressWarnings("unchecked")
	@Deprecated
	@Override
    public void setupAnim(StandEntity entity, float limbSwing, float limbSwingAmount, 
    		float ageInTicks, float netHeadYaw, float headPitch) {
    	if (RenderStateCrutches.currentEntityRenderState != null) {
    		setupAnim((S) RenderStateCrutches.currentEntityRenderState);
    	}
    }
	
	@Override
	public void renderToBuffer(PoseStack poseStack, VertexConsumer buffer, int packedLight, int packedOverlay, int color) {
		StandEntityRenderState renderState = RenderStateCrutches.currentStandEntityRenderState;
		if (renderState != null) {
			if (renderState.obstructionRenderMode == ObstructionRenderMode.CLASSIC_OUTLINE) {
				setVisibleParts(renderState, renderState.classicOutlineParts);
				renderClassicLayerToBuffer(poseStack, buffer, packedLight, packedOverlay, color);
				return;
			}
			if (renderState.obstructionRenderMode == ObstructionRenderMode.CLASSIC_ARMS_ONLY) {
				setVisibleParts(renderState, renderState.classicSolidParts);
				renderClassicSolidToBuffer(poseStack, buffer, packedLight, packedOverlay, color);
				return;
			}
		}

		renderGeometryToBuffer(poseStack, buffer, packedLight, packedOverlay, color);
		renderBarrageToBuffer(poseStack, buffer, packedLight, packedOverlay, color, renderState);
	}

	public void renderClassicSolidToBuffer(PoseStack poseStack, VertexConsumer buffer,
			int packedLight, int packedOverlay, int color) {
		StandEntityRenderState renderState = RenderStateCrutches.currentStandEntityRenderState;
		renderGeometryToBuffer(poseStack, buffer, packedLight, packedOverlay, color);
		renderBarrageToBuffer(poseStack, buffer, packedLight, packedOverlay, color, renderState);
	}

	public void renderClassicLayerToBuffer(PoseStack poseStack, VertexConsumer buffer,
			int packedLight, int packedOverlay, int color) {
		StandEntityRenderState renderState = RenderStateCrutches.currentStandEntityRenderState;
		renderGeometryToBuffer(poseStack, buffer, packedLight, packedOverlay, color, false);
		renderBarrageToBuffer(poseStack, buffer, packedLight, packedOverlay, color, renderState, false);
	}

	@SuppressWarnings("unchecked")
	void setVisibleParts(StandEntityRenderState renderState, HumanoidPart[] parts) {
		renderState.visibleParts = parts;
		HumanoidPart.setPartsVisible(this, parts);
		applySilverChariotVisualState((S) renderState);
	}

	private void renderBarrageToBuffer(PoseStack poseStack, VertexConsumer buffer,
			int packedLight, int packedOverlay, int color, @Nullable StandEntityRenderState renderState) {
		renderBarrageToBuffer(poseStack, buffer, packedLight, packedOverlay, color, renderState, true);
	}

	private void renderBarrageToBuffer(PoseStack poseStack, VertexConsumer buffer,
			int packedLight, int packedOverlay, int color, @Nullable StandEntityRenderState renderState,
			boolean applyAlpha) {
		int renderColor = resolveRenderColor(renderState, color, applyAlpha);
		Reminder.thatThisShouldBeInAnEntityModelMixinInstead();
		if (shouldRenderBarrageLayer(renderState)) {
			if (renderState != null) {
				renderState.afterimageWeapons.restart();
			}
			BarrageSwings.currentlyRendering.renderLayerBarrage((EntityModel<?>) (Object) this, 
					poseStack, buffer, packedLight, packedOverlay, renderColor,
					renderState != null ? renderState.xRot : 0);
		}
	}

	public void renderGeometryToBuffer(PoseStack poseStack, VertexConsumer buffer, int packedLight, int packedOverlay, int color) {
		renderGeometryToBuffer(poseStack, buffer, packedLight, packedOverlay, color, true);
	}

	private void renderGeometryToBuffer(PoseStack poseStack, VertexConsumer buffer, int packedLight, int packedOverlay,
			int color, boolean applyAlpha) {
		StandEntityRenderState renderState = RenderStateCrutches.currentStandEntityRenderState;
		color = resolveRenderColor(renderState, color, applyAlpha);
		ModelPart root = ((Model_1_21_2plus) this).jojo_ripples$root();
		if (renderState == null || !renderState.drawsArmsAlone) {
			root.render(poseStack, buffer, packedLight, packedOverlay, color);
			return;
		}
		// The bones the arms hang from, and what an add-on's model shows with every part, belong to the body drawn after them.
		List<ModelPart> left = new ArrayList<>();
		for (ModelPart part : partsBesideArms()) {
			if (!part.skipDraw) {
				part.skipDraw = true;
				left.add(part);
			}
		}
		try {
			root.render(poseStack, buffer, packedLight, packedOverlay, color);
		}
		finally {
			left.forEach(part -> part.skipDraw = false);
		}
	}

	private List<ModelPart> partsBesideArms() {
		if (partsBesideArms == null) {
			Set<ModelPart> arms = Collections.newSetFromMap(new IdentityHashMap<>());
			for (ModelPart arm : new ModelPart[] {left_arm_xrot, left_arm, right_arm_xrot, right_arm}) {
				if (arm != null) {
					arm.getAllParts().forEach(arms::add);
				}
			}
			partsBesideArms = ((Model_1_21_2plus) this).jojo_ripples$root().getAllParts().filter(part -> !arms.contains(part)).toList();
		}
		return partsBesideArms;
	}

	private int resolveRenderColor(@Nullable StandEntityRenderState renderState, int color) {
		return resolveRenderColor(renderState, color, true);
	}

	private int resolveRenderColor(@Nullable StandEntityRenderState renderState, int color, boolean applyAlpha) {
		float renderAlpha = this.alpha;
		if (renderState != null) {
			renderAlpha = renderState.alpha;
			if (renderState.tint != -1) {
				color = FastColor.ARGB32.multiply(color, renderState.tint);
			}
		}
		if (applyAlpha && renderAlpha < 1) {
			int alphaChannel = Mth.clamp(Math.round(FastColor.ARGB32.alpha(color) * renderAlpha), 0, 255);
			color = (alphaChannel << 24) | (color & 0x00FFFFFF);
		}
		return color;
	}

	private boolean shouldRenderBarrageLayer(@Nullable StandEntityRenderState renderState) {
		if (BarrageSwings.currentlyRendering == null) {
			return false;
		}
		if (renderState == null) {
			return true;
		}
		return HumanoidPart.contains(renderState.visibleParts, HumanoidPart.LEFT_ARM)
				&& HumanoidPart.contains(renderState.visibleParts, HumanoidPart.RIGHT_ARM);
	}

	public void setAlpha(float alpha) {
		this.alpha = Mth.clamp(alpha, 0.0F, 1.0F);
	}

	/** Null for a rig without that arm. A subclass may map its arms after this constructor, so it is built at first use. */
	@Nullable
	public AfterimageArm afterimageArm(HumanoidArm side) {
		ModelPart arm = side == HumanoidArm.LEFT ? left_arm : right_arm;
		if (arm == null) {
			return null;
		}
		AfterimageArm built = side == HumanoidArm.LEFT ? leftAfterimageArm : rightAfterimageArm;
		if (built == null || built.arm() != arm) {
			built = AfterimageArm.of(((Model_1_21_2plus) this).jojo_ripples$root(), arm,
					((ModelWithExtraFeatures) this).jojo_ripples$getInitiallyHidden());
			if (side == HumanoidArm.LEFT) {
				leftAfterimageArm = built;
			}
			else {
				rightAfterimageArm = built;
			}
		}
		return built;
	}

	
	public void setAllVisible(boolean visible) {
//		for (ModelPart modelPart : allParts()) {
		for (ModelPart modelPart : ((Model_1_21_2plus) this).jojo_ripples$allParts()) {
			modelPart.visible = visible;
		}
		setNamedPartVisible(LeftRapier.LEFT + LeftRapier.RAPIER, false);
	}
	
	public static void setVisible(@Nullable ModelPart modelPart, boolean visible) {
		if (modelPart != null) modelPart.visible = visible;
	}

	@Override
	public void translateToHand(HumanoidArm side, PoseStack poseStack) {
		var modelParts = switch (side) {
			case LEFT -> ((ModelWithExtraFeatures) this).jojo_ripples$getPathToModelPart("left_item");
			case RIGHT -> ((ModelWithExtraFeatures) this).jojo_ripples$getPathToModelPart("right_item");
		};
		if (modelParts != null) {
			for (ModelPartWithName part : modelParts) {
				part.part().translateAndRotate(poseStack);
			}
			// counteract the vanilla transforms hardcoded in ItemInHandLayer
			poseStack.translate((float)(side == HumanoidArm.LEFT ? -1 : 1) / 16.0F, -0.5F, 0.125F);
		}
	}

	/** As above for an item the Stand holds in a way of its own, null for no such way. */
	void translateToHand(HumanoidArm side, @Nullable StandWeaponHold.InHand way, PoseStack poseStack) {
		if (way == null) {
			translateToHand(side, poseStack);
			return;
		}
		ModelPartWithName[] bone = way.hold().bone().map(this::holdBone).orElse(null);
		float counterX = (side == HumanoidArm.LEFT ? -1 : 1) / 16.0F;
		if (bone != null) {
			for (ModelPartWithName part : bone) {
				part.part().translateAndRotate(poseStack);
			}
		}
		else {
			translateToHand(side, poseStack);
			poseStack.translate(-counterX, 0.5F, -0.125F);
		}
		way.apply(poseStack);
		poseStack.translate(counterX, -0.5F, 0.125F);
	}

	@Nullable
	private ModelPartWithName[] holdBone(String name) {
		ModelPartWithName[] bone = ((ModelWithExtraFeatures) this).jojo_ripples$getPathToModelPart(name);
		if (bone == null && unknownHoldBones.add(name)) {
			StandEntityRenderState renderState = RenderStateCrutches.currentStandEntityRenderState;
			JojoMod.getLogger().warn("The Stand skin {} has no bone {}, which a Stand weapon hold names: the item stays at the hand's item bone",
					renderState != null && renderState.skin != null ? renderState.skin.skinId : "?", name);
		}
		return bone;
	}



	private static final int TICKS_MOTION_TILT_LERP = 5;
	public Vec3 prepareMotionTilt(T entity, float partialTick) {
		int tick = entity.tickCount;
		float ticks = tick + partialTick;
		
		Vec3 tiltVec;
		List<Vec3> vecQueue = entity.clientStuff.tiltVecQueue;
		while (vecQueue.size() > TICKS_MOTION_TILT_LERP) vecQueue.remove(vecQueue.size() - 1);
		boolean fillQueue = vecQueue.size() < TICKS_MOTION_TILT_LERP;
		if (fillQueue || Mth.floor(entity.clientStuff.lastMotionTiltTick) != tick) {
			Vec3 motion = entity.position().subtract(entity.xOld, entity.yOld, entity.zOld);

			tiltVec = motion.yRot(entity.yBodyRot * MathUtil.DEG_TO_RAD).scale(2);
			tiltVec = new Vec3(tiltVec.z, 0, tiltVec.x);
			double motionSqr = tiltVec.lengthSqr();
			if (motionSqr > Math.pow(Math.PI / 4, 2)) {
				tiltVec = tiltVec.normalize().scale(Math.PI / 4);
			}

			if (fillQueue) {
				for (int i = vecQueue.size(); i < TICKS_MOTION_TILT_LERP; i++) {
					vecQueue.add(tiltVec);
				}
			}
			else {
				vecQueue.remove(0);
				vecQueue.add(tiltVec);
			}

			entity.clientStuff.lastMotionTiltTick = ticks;
		}
		tiltVec = lerpVecs(vecQueue, partialTick);
		
		return tiltVec;
	}

	public void doMotionTilt(Vec3 tiltVec, AnimFramePose targetPose, boolean idlePose) {
		boolean isSummonPose = false;
		if (!isSummonPose) {
			double tiltSqr = tiltVec.lengthSqr();
			if (tiltSqr > 1.0E-4) {
				double tilt = Math.sqrt(tiltSqr);
				float d1 = (float) Mth.clamp(1 - tilt / Math.PI * 4, 0, 1);

				float tiltX = (float) tiltVec.x;
				float bodyTiltX = tiltX * 0.75f;
				float legsTiltX = tiltX - bodyTiltX;
				
				Vector3f body_rot = getPoseRotationVec(targetPose, "body_rot");
				Vector3f head_rot = getPoseRotationVec(targetPose, "head_rot");
				Vector3f torso_bend = getPoseRotationVec(targetPose, "torso_bend");
				Vector3f left_arm_xrot = getPoseRotationVec(targetPose, "left_arm_xrot");
				Vector3f left_arm = getPoseRotationVec(targetPose, "left_arm");
				Vector3f left_arm_bend = getPoseRotationVec(targetPose, "left_arm_bend");
				Vector3f right_arm_xrot = getPoseRotationVec(targetPose, "right_arm_xrot");
				Vector3f right_arm = getPoseRotationVec(targetPose, "right_arm");
				Vector3f right_arm_bend = getPoseRotationVec(targetPose, "right_arm_bend");
				Vector3f left_leg_xrot = getPoseRotationVec(targetPose, "left_leg_xrot");
				Vector3f left_leg = getPoseRotationVec(targetPose, "left_leg");
				Vector3f left_leg_bend = getPoseRotationVec(targetPose, "left_leg_bend");
				Vector3f right_leg_xrot = getPoseRotationVec(targetPose, "right_leg_xrot");
				Vector3f right_leg = getPoseRotationVec(targetPose, "right_leg");
				Vector3f right_leg_bend = getPoseRotationVec(targetPose, "right_leg_bend");

				if (body_rot != null) {
					body_rot.x += bodyTiltX;
					if (head_rot != null) {
						head_rot.x -= bodyTiltX;
					}
					if (idlePose) {
						body_rot.z += tiltVec.z;
						float diff = body_rot.y - (body_rot.y * d1);
						body_rot.y -= diff;
						if (head_rot != null) {
							head_rot.z -= tiltVec.z;
							head_rot.y += diff;
						}
					}
				}

				double d = Mth.clamp(1 - 1.5 * tilt / Math.PI, 0, 1);
				if (left_leg_bend != null) {
					left_leg_bend.x *= d;
					left_leg_bend.y *= d;
					left_leg_bend.z *= d;
				}
				if (right_leg_bend != null) {
					right_leg_bend.x *= d;
					right_leg_bend.y *= d;
					right_leg_bend.z *= d;
				}
				if (torso_bend != null) {
					double movementFront = Mth.clamp(tiltVec.x, -1, 1);
					if (movementFront > 0 && torso_bend.x > 0) {
						torso_bend.x *= 1 - movementFront;
					}
					else if (movementFront < 0 && torso_bend.x < 0) {
						torso_bend.x *= 1 + movementFront;
					}
				}
				if (idlePose) {
					if (left_arm_bend != null) {
						left_arm_bend.x *= d;
						left_arm_bend.y *= d;
						left_arm_bend.z *= d;
					}
					if (right_arm_bend != null) {
						right_arm_bend.x *= d;
						right_arm_bend.y *= d;
						right_arm_bend.z *= d;
					}
				}

				double d2 = Mth.clamp(1 - tilt / (2 * Math.PI), 0, 1);
				if (idlePose) {
					if (left_arm != null) {
						left_arm.x *= d2;
						left_arm.y *= d2;
						left_arm.z *= d2;
					}
					if (right_arm != null) {
						right_arm.x *= d2;
						right_arm.y *= d2;
						right_arm.z *= d2;
					}
				}
				else {
					if (left_arm_xrot != null) {
						left_arm_xrot.x -= bodyTiltX;
					}
					if (right_arm_xrot != null) {
						right_arm_xrot.x -= bodyTiltX;
					}
				}

				if (right_leg != null) {
					right_leg.x *= d2;
					right_leg.y *= d2;
					right_leg.z *= d2;
				}
				if (right_leg_xrot != null) {
					right_leg_xrot.x += legsTiltX;
				}
				if (left_leg != null) {
					left_leg.x *= d2;
					left_leg.y *= d2;
					left_leg.z *= d2;
				}
				if (left_leg_xrot != null) {
					left_leg_xrot.x += legsTiltX;
				}
			}
		}
	}
	
	@Nullable
	protected static Vector3f getPoseRotationVec(AnimFramePose pose, String modelPartName) {
		ModelPartFrame modelPart = pose.getIfPresent(modelPartName);
		return modelPart != null ? modelPart.rotationOffset : null;
	}

	private static Vec3 lerpVecs(List<Vec3> vecs, float partialTick) {
		double x = 0;
		double y = 0;
		double z = 0;
		Vec3 prevVec = vecs.get(0);
		Vec3 vec;
		float n = vecs.size();
		for (int i = 1; i < n; i++) {
			vec = vecs.get(i);
			x += Mth.lerp(partialTick, prevVec.x, vec.x);
			y += Mth.lerp(partialTick, prevVec.y, vec.y);
			z += Mth.lerp(partialTick, prevVec.z, vec.z);
			prevVec = vec;
		}
		return new Vec3(x / n, y / n, z / n);
	}
}
