package rotp.core.client.entityrender.stand;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;

import javax.annotation.Nullable;

import rotp.core.api.client.render.EntityMaskPostEffect;
import rotp.core.api.client.render.ClientRenderCompatibility;
import rotp.core.api.client.render.StandMaterialTintPolicies;
import rotp.core.client.entityanim.AnimationSet;
import rotp.core.client.entityanim.barrage.BarrageSwings;
import rotp.core.client.entityanim.PreFrameEntityAnimCalc;
import rotp.core.client.entityanim.RotpAnimDefinition;
import rotp.core.client.entityanim.RotpAnimDefinition.AnimWithId;
import rotp.core.client.entityanim.molang.AnimMolangQuery.AnimMolangVariables;
import rotp.core.client.entityanim.pose.AnimFramePose;
import rotp.core.client.entityrender.EntityActionRenderState;
import rotp.core.client.entityrender.parsemodel.loader.RotpGeckoModelLoader;
import rotp.core.client.entityrender.stand.aura.StandAuraLayer;
import rotp.core.client.standskin.StandSkin;
import rotp.core.client.standskin.StandSkinsLoader;
import rotp.core.client.rendertype.ModRenderTypes;
import rotp.core.client.shader.StandSurfaceDraw;
import rotp.core.client.ui.hud_power.PowerHud;
import rotp.core.client.util.functions.ClientUtil;
import rotp.core.config.client.ClientModSettings;
import rotp.core.core.JojoMod;
import rotp.core.impl.stands._entitybase.StandEntityBarrageAbility.StandEntityBarrage;
import rotp.core.powersystem.entityaction.ActionAnimIdentifier;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.standpower.client_screens.StandInfoScreen;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.powersystem.standpower.slots.StandSlotScope;
import rotp.core.subsystems.soul.client.ControllerSoul;
import rotp.core.util.functions.MathUtil;
import rotp.core.util.objects_java.LazyNullable;
import rotp.core.client.entityrender.stand.StandEntityRenderState.ObstructionRenderMode;
import rotp.core.compat.v1_21_4.renderstate.ArmedEntityRenderState;
import rotp.core.compat.v1_21_4.renderstate.LivingEntityRenderState;
import rotp.core.compat.v1_21_4.renderstate.RenderStateCrutches;
import com.mojang.blaze3d.platform.Window;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;

import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRendererProvider.Context;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FastColor;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;

public class StandEntityRenderer<
				T extends StandEntity, 
				S extends StandEntityRenderState, 
				M extends StandEntityModel<T, S>> 
		extends LivingEntityRenderer<T, M> {
	private static final String STAND_SURFACE_DIAGNOSTIC_TARGET = StandSurfaceDiagnosticPolicy.configuredTarget();
	private int surfaceDiagnosticAfterimageDepth;
	@Deprecated(forRemoval = true)
	public final S reusedState = this.createRenderState();
	public final S outOfLevelRenderState = createRenderState();
	protected LazyNullable<M> missingSkinModel;
	protected final Set<String> missingSkinUiModelWarnings = new HashSet<>();
	protected final Set<String> missingEntityModelWarnings = new HashSet<>();
	protected final Set<String> transparentEntityWarnings = new HashSet<>();
	protected final Set<String> firstEntityRenderLogs = new HashSet<>();
	private final StandGlowLayer<T, S, M> standGlowLayer;
	private final MagiciansRedFlameLayer<T, S, M> magiciansRedFlameLayer;
	private final SilverChariotRapierFlameLayer<T, S, M> silverChariotRapierFlameLayer;
	private final StandFireLayer standFireLayer = new StandFireLayer();

	public StandEntityRenderer(Context context) {
		this(context, 0);
	}

	public StandEntityRenderer(Context context, float shadowRadius) {
		super(context, null, shadowRadius);
		this.missingSkinModel = LazyNullable.of(() -> {
			LayerDefinition defaultModel = RotpGeckoModelLoader.getInstance().getModelDefinition(JojoMod.resLoc("stand_default"));
			return defaultModel != null ? createStandModel(defaultModel) : null;
		});
		this.addLayer(new StandClassicObstructionLayer<>(this));
		this.addLayer(new StandItemInHandLayer<>(this, context.getItemInHandRenderer()));
		this.standGlowLayer = new StandGlowLayer<>(this);
		this.magiciansRedFlameLayer = new MagiciansRedFlameLayer<>(this);
		this.silverChariotRapierFlameLayer = new SilverChariotRapierFlameLayer<>(this);
		this.addLayer(standGlowLayer);
		this.addLayer(magiciansRedFlameLayer);
		this.addLayer(silverChariotRapierFlameLayer);
		this.addLayer(new StandAuraLayer<>(this));
		this.addLayer(new StandViewVeilLayer<>(this));
	}
	
	public final S createRenderState(T entity, float partialTick) {
		S s = this.reusedState;
		this.extractRenderState(entity, s, partialTick);
		return s;
	}

	/**
	 * If you extend StandEntityRenderer and put a sub-class of StandEntityRenderState as S, 
	 * don't forget to override this method too to actually create the new render state object.
	 */
	@SuppressWarnings("unchecked")
//	@Override // 1.21.2+
	public S createRenderState() {
		return (S) new StandEntityRenderState();
	}
	
	@SuppressWarnings("unchecked")
	public M createStandModel(LayerDefinition definition) {
		return (M) new StandEntityModel<>(definition.bakeRoot());
	}
	
	public static final ActionAnimIdentifier IDLE_ANIM = ActionAnimIdentifier.getOrCreate("idle", true);
//	@Override // 1.21.2+
	public void extractRenderState(T entity, S renderState, float partialTick) {
//		super.extractRenderState(entity, renderState, partialTick); // 1.21.2+
		LivingEntityRenderState.extract(entity, renderState, this, entityRenderDispatcher, partialTick);
		ArmedEntityRenderState.extractArmedEntityRenderState(entity, renderState/*, this.itemModelResolver*/);
		EntityActionRenderState.extract(renderState.action, entity, partialTick);
		StandEntityRenderState.extractStandRenderState(entity, renderState, partialTick);
		renderState.leftArmPose = HumanoidModel.ArmPose.EMPTY;
		renderState.rightArmPose = HumanoidModel.ArmPose.EMPTY;
		
		renderState.skin = getStandSkin(entity);
		renderState.extractHolds(entity);
		renderState.doScalingFromStandSkin = true;
		renderState.armsPlace = armsPlace(entity, renderState, partialTick);
		renderState.armsGlide = renderState.armsPlace != null ? entity.clientStuff.armsGlide : null;
		renderState.armsBlow = renderState.armsPlace != null && entity.clientStuff.armsModePose.isBlow();
		renderState.armsHaveStruck = renderState.armsPlace != null && entity.clientStuff.armsModePose.hasStruck();
		renderState.skillBar = renderState.armsBlow && renderState.armsPlace.ownView() ? skillBar() : List.of();
		renderState.leftArmNeedsLook = renderState.armsPlace != null && entity.clientStuff.armsModePose.needsLook(HumanoidArm.LEFT);
		renderState.rightArmNeedsLook = renderState.armsPlace != null && entity.clientStuff.armsModePose.needsLook(HumanoidArm.RIGHT);
		renderState.armsRestFromBarrage = renderState.armsPlace != null && entity.clientStuff.armsModePose.isBarrage()
				&& !(entity.getCurStandAction() instanceof StandEntityBarrage barrage && barrage.getPhase() != ActionPhase.RECOVERY);

		StandVisualContext context = renderState.visualContext;
		applyUsersView(entity, renderState, partialTick);
		if (context != null && entity.getUser() == Minecraft.getInstance().player && ControllerSoul.isCameraEntityPlayerSoul()) {
			fadeAtSoulsEyes(entity, renderState, partialTick);
		}
	}

	/** Null for a whole Stand, for arms a skill brought out, and for a clip that lays the arm on its user's own. */
	@Nullable
	private ArmsModePlace armsPlace(T entity, S renderState, float partialTick) {
		LivingEntity user = entity.isArmsOfMode() ? entity.getUser() : null;
		ActionAnimIdentifier clip = renderState.action.animId;
		if (user == null || clip != null && AnimationSet.copiesUserPoseInArmsOnly(clip.name())) {
			return null;
		}
		boolean scaled = renderState.skin != null && renderState.skin.hasModelScale();
		float[] scale = scaled ? renderState.skin.getModelScale() : new float[] { 1, 1 };
		double eyeHeight = user.getEyePosition(partialTick).y - entity.getPosition(partialTick).y;
		float own = ownModelScale();
		return new ArmsModePlace(scale[0] * own, scale[1] * own, entity.offsetFromUser.armsOnlyIdleOffset,
				(float) eyeHeight / entity.getScale(), user.getViewXRot(partialTick), entity.clientStuff.armsModePose.isGuard(),
				ClassicStandObstruction.seenThroughItsUsersEyes(entity), guardStaysLow(), entity.clientStuff.armsModePose.isGuardWithoutLook());
	}

	/** By the HUD's last frame, so with the place and the size its user has given the bar. */
	private static List<GuardInView.Part> skillBar() {
		PowerHud.AbilityHud hud = PowerHud.abilityHUDInstance;
		if (hud == null) {
			return List.of();
		}
		Window window = Minecraft.getInstance().getWindow();
		return hud.controls.rowsOnScreen().stream().map(row -> GuardInView.Part.behind(row.x(), row.y(), row.right(), row.bottom(),
				window.getGuiScaledWidth(), window.getGuiScaledHeight())).toList();
	}

	/** What its user's settings leave of the Stand in the user's own first-person view. */
	void applyUsersView(T entity, S renderState, float partialTick) {
		StandVisualContext context = renderState.visualContext;
		if (context != null && context.classicObstruction()) {
			applyClassicObstruction(entity, renderState, partialTick, context.classicOutline());
		}
		applyViewFade(entity, renderState, partialTick);
	}

	/** Whatever the player has set: a Stand on its way back to its dying user can pass through the soul that leaves them. */
	private void fadeAtSoulsEyes(T entity, S renderState, float partialTick) {
		if (EntityMaskPostEffect.isCapturePass() || ClientRenderCompatibility.isIrisShadowPass()) {
			return;
		}
		float near = StandViewFade.nearShare(cameraDistanceBlocks(entity, partialTick));
		if (near < 1.0F) {
			renderState.fadeInView(near, near, 0.0F);
		}
	}

	private double cameraDistanceBlocks(T entity, float partialTick) {
		return StandViewFade.distanceBlocks(entityRenderDispatcher.camera.getPosition(),
				entity.getPosition(partialTick), entity.getBbHeight());
	}

	/** Whether this Stand's body fades right at its user's camera, where the player wants that. Client, render thread. */
	protected boolean fadesAtTheCamera(T entity) {
		return !StandViewFade.restsAtItsUser(entity.offsetFromUser.idleOffset);
	}

	/** After {@link #applyClassicObstruction}: a body it leaves out has nothing to fade. */
	private void applyViewFade(T entity, S renderState, float partialTick) {
		ClientModSettings.Settings settings = ClientModSettings.getSettingsReadOnly();
		boolean atTheCamera = StandViewFade.wantedAtTheCamera(settings) && fadesAtTheCamera(entity);
		boolean inTheWay = StandViewFade.wantedInTheWay(settings);
		if (!atTheCamera && !inTheWay || ClientRenderCompatibility.isIrisShadowPass()) {
			return;
		}
		StandViewFade fade = entity.clientStuff.viewFade;
		if (EntityMaskPostEffect.isCapturePass()) {
			leaveFadedPartsOutOfTheMask(renderState, fade);
			return;
		}
		boolean visible = isVisibleToLocalPlayer(entity);
		if (!visible || entity.isArmsOnlyMode() || !ClassicStandObstruction.seenThroughItsUsersEyes(entity)) {
			fade.reset();
			return;
		}
		boolean standsInTheWay = inTheWay
				&& ClassicStandObstruction.resolve(entity, partialTick, visible, false) != ClassicStandObstruction.Result.NONE;
		// a user of another size has the Stand at other distances by the same scale
		double nearBlocks = atTheCamera ? cameraDistanceBlocks(entity, partialTick)
				/ entity.offsetFromUser.horizontalScale(entity.getUser()) : StandViewFade.FAR_AWAY;
		fade.advance(entity.tickCount + partialTick, standsInTheWay, renderState.action.armsObstructView, nearBlocks);
		renderState.fade(fade.bodyShare(), fade.armsShare(), fade.armsThroughBody());
	}

	/** The mask holds whole parts only: one that the view has nothing left of is not in it. By the Stand's own drawing of this frame. */
	private void leaveFadedPartsOutOfTheMask(S renderState, StandViewFade fade) {
		if (fade.bodyShare() <= 0.0F) {
			renderState.fade(0.0F, fade.armsShare() > 0.0F ? 1.0F : 0.0F, 1.0F);
		}
	}

	private void applyClassicObstruction(T entity, S renderState, float partialTick, boolean outlineEnabled) {
		ClassicStandObstruction.Result obstruction = ClassicStandObstruction.resolve(
				entity, partialTick, isVisibleToLocalPlayer(entity), outlineEnabled);
		if (obstruction == ClassicStandObstruction.Result.NONE) {
			return;
		}

		HumanoidPart[] poseVisibleParts = renderState.visibleParts;
		renderState.classicSolidParts = renderState.action.armsObstructView
				? HumanoidPart.NONE
				: HumanoidPart.reduce(poseVisibleParts, HumanoidPart.ARMS_ONLY);
		if (obstruction == ClassicStandObstruction.Result.ARMS_ONLY_OUTLINE) {
			HumanoidPart[] availableParts = StandEntityRenderState.filterMissingParts(entity, HumanoidPart.ALL);
			renderState.classicOutlineParts = renderState.action.armsObstructView
					? availableParts
					: HumanoidPart.reduce(availableParts, HumanoidPart.NON_ARMS);
			renderState.obstructionRenderMode = ObstructionRenderMode.CLASSIC_OUTLINE;
			renderState.classicOutlineColor = renderState.skin != null ? renderState.skin.getColor() : 0xFFFFFF;
		}
		else {
			renderState.obstructionRenderMode = ObstructionRenderMode.CLASSIC_ARMS_ONLY;
		}
	}

	public StandSkin getStandSkin(T entity) {
		return StandSkinsLoader.getInstance().getSkin(entity);
	}
	
	public void extractSkinMenuRenderState(S renderState, StandSkin skin, ResourceLocation standId, float ticks, int tint, MenuType menuType) {
		renderState.skin = skin;
		renderState.visibleParts = HumanoidPart.ALL;
		renderState.tint = tint;
		// the clock of what sways with the age, the hair (StandHairSway), as in the world
		renderState.ageInTicks = ticks;
		renderState.visualContext = StandVisualContext.preview();
		renderState.alpha = 1;
		renderState.doScalingFromStandSkin = true;
		renderState.silverChariotArmorVisible = true;
		renderState.silverChariotRapierVisible = true;
		renderState.silverChariotRapierOnFire = false;
		renderState.resetWeapons();
		renderState.visibleForSpectator = false;
		renderState.action.barrageSwings = null;
		renderState.action.animId = null;
		renderState.action.armsObstructView = false;
		renderState.resetObstruction();
		
		AnimFramePose pose = null;
		switch (menuType) {
			case STAND_SKINS -> {
				ActionAnimIdentifier animId = StandEntityRenderer.IDLE_ANIM;
				AnimWithId animWithId = PreFrameEntityAnimCalc.getStandAnim(skin, animId, StandEntityRenderer.IDLE_ANIM);
				RotpAnimDefinition anim = animWithId.anim;
				if (anim != null) {
					float seconds = anim.getAnimTime(ticks);
					AnimMolangVariables molangVars = AnimMolangVariables.set(0, 0, 0);
					pose = anim.calcAnimPose(molangVars, null, seconds, 1);
				}
			}
			case STAND_INFO -> {
				if (skin != null) {
					AnimationSet anims = skin.getAnimations();
					if (anims != null) {
						List<AnimFramePose> poses = anims.coolPoses;
						if (poses != null && !poses.isEmpty()) {
							pose = poses.get(StandInfoScreen.rand % poses.size());
						}
					}
				}
			}
		}
		renderState.action.pose = pose;
	}
	
	public enum MenuType {
		STAND_SKINS,
		STAND_INFO
	}
	
	
	protected static final ResourceLocation MISSING_TEXTURE = JojoMod.resLoc("textures/entity/stand_default.png");
//	@Override // 1.21.1+
	public ResourceLocation getTextureLocation(S renderState) {
		StandSkin standSkin = renderState.skin;
		ResourceLocation texture = standSkin != null ? standSkin.getStandTexture(MISSING_TEXTURE) : null;
		return texture != null ? texture : MISSING_TEXTURE;
	}
	
	@SuppressWarnings("unchecked")
	@Override
	public ResourceLocation getTextureLocation(T entity) {
		if (RenderStateCrutches.currentEntityRenderState != null) {
			return getTextureLocation((S) RenderStateCrutches.currentEntityRenderState);
		}
		StandSkin standSkin = getStandSkin(entity);
		ResourceLocation texture = standSkin != null ? standSkin.getStandTexture(MISSING_TEXTURE) : null;
		return texture != null ? texture : MISSING_TEXTURE;
	}

//	@Override
//	protected int getModelTint(S renderState) {
//		return renderState.tint;
//	}

	protected M modelFrom(S renderState) {
		M model = getEntityModel(renderState);
		if (model == missingSkinModel.get() && renderState.skin != null) {
			renderState.tint = renderState.skin.getColor();
		}
		return model;
	}
	
	public M getEntityModel(T entity) {
		return getEntityModel(getStandSkin(entity));
	}
	
	public M getEntityModel(S renderState) {
		StandSkin standSkin = renderState.skin;
		return getEntityModel(standSkin);
	}
	
	public M getEntityModel(StandSkin standSkin) {
		M model = standSkin != null ? (M) standSkin.getStandModel(this) : null;
		if (model == null) {
			model = missingSkinModel.get();
		}
		return model;
	}
	
	
	public void renderForStandSkinUI(PoseStack poseStack, MultiBufferSource bufferSource, Consumer<S> extractRenderState) {
		S renderState = outOfLevelRenderState;
		extractRenderState.accept(renderState);
		RenderStateCrutches.Snapshot crutchSnapshot = preRender(renderState);
		M previousModel = this.model;
		try {
			this.model = modelFrom(renderState);
			M model = this.model;
			if (model == null) {
				String standId = renderState.skin != null ? renderState.skin.standTypeId.toString() : "<no skin>";
				String skinId = renderState.skin != null ? renderState.skin.skinId.toString() : "<no skin>";
				if (missingSkinUiModelWarnings.add(standId + "|" + skinId)) {
					JojoMod.getLogger().error(
							"Cannot render Stand skin UI model for stand {}, skin {}: no stand model or stand_default fallback model is loaded.",
							standId, skinId);
				}
				return;
			}

			poseStack.pushPose();
			try {
				poseStack.translate(0, 1.5f, 0);
				poseStack.scale(1, -1, 1);
				poseStack.mulPose(Axis.YP.rotationDegrees(180));
				poseStack.scale(-1, 1, 1);
				
//				Optional<ResourceLocation> nonDefaultSkin = standSkin.getNonDefaultLocation();
				model.attackTime = 0;
				model.riding = false;
				model.young = false;

				model.setupAnim(renderState);

				ResourceLocation texture = getTextureLocation(renderState);
				RenderType renderType = model.renderType(texture);
				int packedLight = ClientUtil.MAX_LIGHT;
				if (renderType != null) {
					VertexConsumer vertexBuilder = bufferSource.getBuffer(renderType);
					int packedOverlay = OverlayTexture.NO_OVERLAY;
					model.renderToBuffer(poseStack, vertexBuilder, packedLight, packedOverlay, renderState.tint);

					for (RenderLayer<T, M> layerRenderer : this.layers) {
						if (layerRenderer instanceof StandSkinUiLayer uiLayer) {
							uiLayer.renderForStandSkinUI(poseStack, bufferSource, renderState);
						}
					}
				}
			}
			finally {
				poseStack.popPose();
			}
		}
		finally {
			this.model = previousModel;
			postRender(crutchSnapshot);
		}
	}
	
	/**
	 * Draws a Stand that is no entity in the world, from a render state the caller fills in (an add-on's own drawing, such
	 * as Killer Queen's guard): at the pose's origin, turned to bodyYaw, with the world's light, as the skin UI draws it but
	 * without its transform and its full-bright light.
	 */
	public void renderWithRenderState(Consumer<S> extractRenderState, float bodyYaw, PoseStack poseStack,
			MultiBufferSource bufferSource, int light) {
		S renderState = outOfLevelRenderState;
		extractRenderState.accept(renderState);
		RenderStateCrutches.Snapshot crutchSnapshot = preRender(renderState);
		M previousModel = this.model;
		try {
			this.model = modelFrom(renderState);
			M model = this.model;
			if (model == null) {
				return;
			}
			poseStack.pushPose();
			try {
				poseStack.mulPose(Axis.YP.rotationDegrees(180.0F - bodyYaw));
				poseStack.scale(-1, -1, 1);
				poseStack.translate(0, -1.501F, 0);
				model.attackTime = 0;
				model.riding = false;
				model.young = false;
				model.setupAnim(renderState);
				ResourceLocation texture = getTextureLocation(renderState);
				RenderType renderType = model.renderType(texture);
				if (renderType != null) {
					model.renderToBuffer(poseStack, bufferSource.getBuffer(renderType), light, OverlayTexture.NO_OVERLAY,
							renderState.tint);
				}
			}
			finally {
				poseStack.popPose();
			}
		}
		finally {
			this.model = previousModel;
			postRender(crutchSnapshot);
		}
	}

	
//	@Override // 1.21.2+
//	public void render(S renderState, PoseStack poseStack, MultiBufferSource bufferSource, int light) {
//		setModelFrom(renderState);
//		if (this.model != null) {
//			super.render(renderState, poseStack, bufferSource, light);
//		}
//	}
	
	public RenderStateCrutches.Snapshot preRender(S renderState) {
		return RenderStateCrutches.pushStand(renderState);
	}
	
	public void postRender(RenderStateCrutches.Snapshot snapshot) {
		RenderStateCrutches.restore(snapshot);
	}

	public void setupFirstPersonRotations(T entity, S renderState, PoseStack poseStack) {
		if (isMagiciansRedFlameBurstFirstPerson(entity, renderState)) {
			M model = modelFrom(renderState);
			if (model != null) {
				model.setupAnim(renderState);
				float xRotRad = renderState.xRot * MathUtil.DEG_TO_RAD;
				float pivotZ = 0.25F * entity.getScale();
				poseStack.mulPose(Axis.XP.rotation(xRotRad));
				poseStack.translate(0, -entity.getBbHeight() * 0.25F, pivotZ);
				// 1.16 tilted by head.xRot - xRot; here the head stays on the look, so its part of that comes from the action
				ModelPart lookPart = model.head_rot != null ? model.head_rot : model.head;
				float headXRot = lookPart != null ? lookPart.xRot : xRotRad;
				poseStack.mulPose(Axis.XP.rotation(headXRot - xRotRad + renderState.action.flameBurstViewTilt * MathUtil.DEG_TO_RAD));
				poseStack.translate(0, entity.getBbHeight() * 0.25F, -pivotZ);
				poseStack.mulPose(Axis.YP.rotationDegrees(180 + renderState.bodyRot));
				poseStack.translate(0, -entity.getEyeHeight(), 0);
				return;
			}
		}
		poseStack.mulPose(Axis.XP.rotationDegrees(renderState.xRot));
		poseStack.mulPose(Axis.YP.rotationDegrees(180 + renderState.bodyRot));
		poseStack.translate(0, -entity.getEyeHeight(), 0);
	}

	private boolean isMagiciansRedFlameBurstFirstPerson(T entity, S renderState) {
		ActionAnimIdentifier animId = renderState.action.animId;
		return JojoMod.resLoc("magicians_red").equals(entity.getStandType())
				&& animId != null
				&& AnimationSet.isFlameBurstPoseClip(animId.name());
	}

	private boolean isVisibleToLocalPlayer(T entity) {
		return !entity.isInvisible() || !entity.isInvisibleTo(Minecraft.getInstance().player);
	}

	private boolean isPartiallyVisibleToLocalPlayer(T entity) {
		return entity.isInvisible() && !entity.isInvisibleTo(Minecraft.getInstance().player);
	}

	@Override
	public void render(T entity, float entityYaw, float partialTicks, PoseStack poseStack, MultiBufferSource bufferSource, int light) {
		// a Stand of an extra slot renders as that slot's: its user's Stand power is the slot's meanwhile
		if (entity.getStandSlot() > 0) {
			StandSlotScope.runForEntity(entity, () -> renderStand(entity, entityYaw, partialTicks, poseStack, bufferSource, light));
		}
		else {
			renderStand(entity, entityYaw, partialTicks, poseStack, bufferSource, light);
		}
	}

	private void renderStand(T entity, float entityYaw, float partialTicks, PoseStack poseStack, MultiBufferSource bufferSource, int light) {
		S renderState = this.createRenderState(entity, partialTicks);
		boolean displayFire = renderState.displayFireAnimation;
		if (!EntityMaskPostEffect.isCapturePass()) {
			entity.setNoFireAnimFrame();
		}
		render(entity, renderState, entityYaw, partialTicks, poseStack, bufferSource, light, displayFire);
	}

	public void renderAfterimage(T entity, float entityYaw, float partialTicks, PoseStack poseStack,
			MultiBufferSource bufferSource, int light) {
		if (entity.getStandSlot() > 0) {
			StandSlotScope.runForEntity(entity, () -> renderAfterimageInScope(entity, entityYaw, partialTicks, poseStack,
					bufferSource, light));
		}
		else {
			renderAfterimageInScope(entity, entityYaw, partialTicks, poseStack, bufferSource, light);
		}
	}

	private void renderAfterimageInScope(T entity, float entityYaw, float partialTicks, PoseStack poseStack,
			MultiBufferSource bufferSource, int light) {
		surfaceDiagnosticAfterimageDepth++;
		try {
			S renderState = this.createRenderState(entity, partialTicks);
			render(entity, renderState, entityYaw, partialTicks, poseStack, bufferSource, light);
		}
		finally {
			surfaceDiagnosticAfterimageDepth--;
		}
	}

	/** True while an afterimage of the Stand is drawn rather than the Stand itself. */
	boolean rendersAfterimage() {
		return surfaceDiagnosticAfterimageDepth > 0;
	}

	public void render(T entity, S renderState, float entityYaw, float partialTicks, PoseStack poseStack, MultiBufferSource bufferSource, int light) {
		render(entity, renderState, entityYaw, partialTicks, poseStack, bufferSource, light, false);
	}

	private void render(T entity, S renderState, float entityYaw, float partialTicks, PoseStack poseStack,
			MultiBufferSource bufferSource, int light, boolean displayFire) {
		boolean bodyLeft = renderState.viewShare > 0.0F;
		if (!bodyLeft && renderState.armsShare <= 0.0F) {
			return;
		}
		Object surfaceGroup = new Object();
		HumanoidPart[] arms = renderState.armsShare > renderState.viewShare && !rendersAfterimage() && hasArms(renderState)
				? HumanoidPart.reduce(renderState.visibleParts, HumanoidPart.ARMS_ONLY) : HumanoidPart.NONE;
		if (arms.length == 0) {
			if (!bodyLeft) {
				return;
			}
			render(entity, renderState, surfaceGroup, 0, entityYaw, partialTicks, poseStack, bufferSource, light, displayFire);
			return;
		}
		// The body fades and the arms do not. The arms come first: the Stand queue keeps their depth for the body of the same
		// group, so an arm in front of it is not covered and one behind it shows through.
		HumanoidPart[] parts = renderState.visibleParts;
		StandVisualContext bodyContext = renderState.visualContext;
		float bodyAlpha = renderState.alpha;
		float bodyShare = renderState.viewShare;
		renderState.veilParts = HumanoidPart.reduce(parts, HumanoidPart.NON_ARMS);
		renderState.drawsArmsAlone = true;
		renderState.bodyFollows = bodyLeft;
		renderState.visibleParts = arms;
		renderState.fadeAsTheArms();
		try {
			render(entity, renderState, surfaceGroup, 0, entityYaw, partialTicks, poseStack, bufferSource, light, false);
			if (!bodyLeft) {
				return;
			}
			renderState.drawsArmsAlone = false;
			renderState.visibleParts = renderState.veilParts;
			renderState.visualContext = bodyContext;
			renderState.alpha = bodyAlpha;
			renderState.viewShare = bodyShare;
			render(entity, renderState, surfaceGroup, StandSurfaceDraw.SECOND_HALF_ORDER, entityYaw, partialTicks, poseStack,
					bufferSource, light, displayFire);
		}
		finally {
			renderState.drawsArmsAlone = false;
			renderState.visibleParts = parts;
			renderState.visualContext = bodyContext;
			renderState.alpha = bodyAlpha;
			renderState.viewShare = bodyShare;
		}
	}

	private boolean hasArms(S renderState) {
		M model = getEntityModel(renderState);
		return model != null && (model.left_arm != null || model.right_arm != null);
	}

	private void render(T entity, S renderState, Object surfaceGroup, int firstSurfaceOrder, float entityYaw,
			float partialTicks, PoseStack poseStack, MultiBufferSource bufferSource, int light, boolean displayFire) {
		RenderStateCrutches.Snapshot crutchSnapshot = preRender(renderState);
		Object previousSurfaceGroup = renderState.surfaceDrawGroup;
		int previousSurfaceSequence = renderState.surfaceDrawSequence;
		boolean previousBarrageSplit = renderState.surfaceBarrageSplit;
		renderState.surfaceDrawGroup = surfaceGroup;
		renderState.surfaceDrawSequence = firstSurfaceOrder;
		renderState.surfaceBarrageSplit = true;
		try {
			if (renderState.obstructionRenderMode == ObstructionRenderMode.CLASSIC_OUTLINE && !EntityMaskPostEffect.isCapturePass()) {
				if (StandOutlineBuffers.available()) {
					bufferSource = StandOutlineBuffers.open(bufferSource, renderState.classicOutlineColor, entity.getTeamColor());
				}
				else {
					renderState.obstructionRenderMode = ObstructionRenderMode.CLASSIC_ARMS_ONLY;
				}
			}
			bufferSource = StandMaterialTintPolicies.wrap(
					bufferSource, entity, partialTicks);
			bufferSource = ModRenderTypes.separateSurfaceBarrage(bufferSource, renderState.surfaceDrawGroup);
			this.model = modelFrom(renderState);
			logRuntimeModelState(entity, renderState);

			if (this.model != null) {
				this.model.setAlpha(renderState.alpha);
				BarrageSwings previousBarrage = setupStandBarrageRendering(renderState);
				try {
					this.doRender(entity, entityYaw, partialTicks, poseStack, bufferSource, light);
				}
				finally {
					BarrageSwings.setupToRender(previousBarrage);
				}
			}
			standFireLayer.render(poseStack, bufferSource, entity, renderState, displayFire,
					Mth.rotationAroundAxis(Mth.Y_AXIS, this.entityRenderDispatcher.cameraOrientation(), new org.joml.Quaternionf()));
		}
		finally {
			renderState.surfaceDrawGroup = previousSurfaceGroup;
			renderState.surfaceDrawSequence = previousSurfaceSequence;
			renderState.surfaceBarrageSplit = previousBarrageSplit;
			postRender(crutchSnapshot);
		}
	}

	private void logRuntimeModelState(T entity, S renderState) {
		String standId = renderState.skin != null ? renderState.skin.standTypeId.toString() : String.valueOf(entity.getStandType());
		String skinId = renderState.skin != null ? renderState.skin.skinId.toString() : "<no skin>";
		String key = standId + "|" + skinId;
		String cameraType = Minecraft.getInstance().options.getCameraType().name();
		if (firstEntityRenderLogs.add(entity.getId() + "|" + cameraType)) {
			JojoMod.getLogger().info(
					"Stand entity renderer reached: entityId={}, type={}, stand={}, skin={}, model={}, alpha={}, rangeEfficiency={}, modelAlpha={}, visibleParts={}, invisible={}, invisibleToPlayer={}, pos={}.",
					entity.getId(), entity.getType().builtInRegistryHolder().key().location(), standId, skinId,
					this.model != null ? this.model.getClass().getName() : "<null>",
					renderState.alpha, entity.rangeEfficiency, entity.modelAlpha.get(), renderState.visibleParts,
					entity.isInvisible(), renderState.isInvisibleToPlayer, entity.position());
		}
		if (this.model == null && missingEntityModelWarnings.add(key)) {
			JojoMod.getLogger().error(
					"Cannot render Stand entity model for stand {}, skin {}: no stand model or stand_default fallback model is loaded.",
					standId, skinId);
		}
		if (entity.tickCount > 20 && renderState.alpha <= 0.01F && renderState.viewShare == 1.0F && !entity.isInvisible() && transparentEntityWarnings.add(key)) {
			JojoMod.getLogger().warn(
					"Stand entity render alpha is nearly zero for stand {}, skin {}: alpha={}, rangeEfficiency={}, visibleParts={}.",
					standId, skinId, renderState.alpha, entity.rangeEfficiency, renderState.visibleParts);
		}
	}

    public void doRender(T entity, float entityYaw, float partialTicks, PoseStack poseStack, MultiBufferSource bufferSource, int light) {
		super.render(entity, entityYaw, partialTicks, poseStack, bufferSource, light);
    }

	private BarrageSwings setupStandBarrageRendering(S renderState) {
		BarrageSwings previousBarrage = BarrageSwings.currentlyRendering;
		BarrageSwings.setupToRender(renderState.action.barrageSwings);
		renderState.afterimageWeapons.begin();
		return previousBarrage;
	}

	@Override
	protected RenderType getRenderType(T entity, boolean bodyVisible, boolean translucent, boolean glowing) {
		ResourceLocation texture = this.getTextureLocation(entity);
		boolean useStandAlphaMaterial = false;
		if (RenderStateCrutches.currentStandEntityRenderState instanceof StandEntityRenderState renderState) {
			if (renderState.obstructionRenderMode == ObstructionRenderMode.CLASSIC_OUTLINE) {
				return null;
			}
			if (renderState.alpha <= 0.0F) {
				return glowing ? RenderType.outline(texture) : null;
			}
			useStandAlphaMaterial = renderState.alpha < 1.0F;
			// ClientStuff also retains an empty BarrageSwings instance while idle.
			boolean surfaceHasBarrage = renderState.action.barrageSwings != null
					&& (renderState.action.barrageSwings.isBarragingAnim
							|| renderState.action.barrageSwings.hasSmthToRender());
			String entityTypeId = entity.getType().builtInRegistryHolder().key().location().toString();
			String surfaceTarget = renderState.skin != null && renderState.skin.usesSurfaceTranslucency()
					? entityTypeId : STAND_SURFACE_DIAGNOSTIC_TARGET;
			if (StandSurfaceDiagnosticPolicy.useNearestSurface(
					surfaceTarget, entityTypeId,
					renderState.alpha, bodyVisible, EntityMaskPostEffect.isCapturePass(),
					renderState.obstructionRenderMode != ObstructionRenderMode.NONE,
					surfaceDiagnosticAfterimageDepth > 0, surfaceHasBarrage, renderState.surfaceBarrageSplit)) {
				if (ClientRenderCompatibility.isIrisShadowPass()) {
					return this.model.renderType(texture);
				}
				var camera = entityRenderDispatcher.camera;
				var cameraPosition = camera.getPosition();
				var forward = camera.getLookVector();
				double viewDepth = (renderState.x - cameraPosition.x) * forward.x()
						+ (renderState.y + renderState.boundingBoxHeight * 0.5 - cameraPosition.y) * forward.y()
						+ (renderState.z - cameraPosition.z) * forward.z();
				return ModRenderTypes.standSurfaceDiagnostic(texture, false, viewDepth, entity.getId(),
						StandSurfaceDiagnosticPolicy.shaderLightingAllowed(renderState.visualContext.lifecycleAlpha()));
			}
		}
		if (translucent) {
			return ModRenderTypes.asStandBody(standTranslucentRenderType(texture));
		}
		else if (bodyVisible) {
			return useStandAlphaMaterial ? ModRenderTypes.asStandBody(standTranslucentRenderType(texture)) : this.model.renderType(texture);
		}
		else {
			return glowing ? RenderType.outline(texture) : null;
		}
    }

	RenderType classicSolidRenderType(T entity) {
		ResourceLocation texture = this.getTextureLocation(entity);
		boolean useStandAlphaMaterial = isPartiallyVisibleToLocalPlayer(entity);
		if (RenderStateCrutches.currentStandEntityRenderState instanceof StandEntityRenderState renderState) {
			useStandAlphaMaterial |= renderState.alpha < 1.0F;
		}
		return useStandAlphaMaterial ? standTranslucentRenderType(texture) : this.model.renderType(texture);
	}

	protected RenderType standTranslucentRenderType(ResourceLocation texture) {
		return ModRenderTypes.standTranslucent(texture);
	}

	int classicSolidColor(T entity) {
		return isPartiallyVisibleToLocalPlayer(entity)
				? FastColor.ARGB32.color(FastColor.as8BitChannel(0.15F), 0xFFFFFF)
				: -1;
	}

	RenderType classicOutlineRenderType(T entity, S renderState) {
		ResourceLocation texture = this.getTextureLocation(entity);
		return ModRenderTypes.standOutline(ModRenderTypes.standOutline(texture), texture, renderState.bodyOutlineShare());
	}

	void renderClassicOutlineLayers(PoseStack poseStack, MultiBufferSource bufferSource, int packedLight,
			T entity, S renderState) {
		standGlowLayer.renderClassicOutline(poseStack, bufferSource, renderState);
		magiciansRedFlameLayer.renderClassicOutline(poseStack, bufferSource, entity, renderState);
		silverChariotRapierFlameLayer.renderClassicOutline(poseStack, bufferSource, renderState);
	}
	
	/** What an override of {@link #scale} adds to the skin's size, always: the arms of the arms' mode are placed by it. */
	protected float ownModelScale() {
		return 1;
	}

	/** Whether the arms of the arms' mode guard under the crosshair's height in the user's own view: for hands that hide the sky. */
	protected boolean guardStaysLow() {
		return false;
	}

	@Override
	protected void scale(T entity, PoseStack poseStack, float partialTick) {
		if (RenderStateCrutches.currentEntityRenderState instanceof StandEntityRenderState renderState
				&& renderState.doScalingFromStandSkin) {
			StandSkin standSkin = renderState.skin;
			if (standSkin != null && standSkin.hasModelScale()) {
				float[] scale = standSkin.getModelScale();
				poseStack.scale(scale[0], scale[1], scale[0]);
				return;
			}
		}
	}

	private static final float OVERLAY_TICKS = 10.0F;

	int getPackedOverlay(T entity, float partialTick) {
		return LivingEntityRenderer.getOverlayCoords(entity, getWhiteOverlayProgress(entity, partialTick));
	}

	@Override
	protected float getWhiteOverlayProgress(T entity, float partialTick) {
		if (entity.isArmsOnlyMode() || entity.overlayTickCount > OVERLAY_TICKS) {
			return 0.0F;
		}
		return (OVERLAY_TICKS - Mth.clamp(entity.overlayTickCount + partialTick, 0.0F, OVERLAY_TICKS)) / OVERLAY_TICKS;
	}

	@Override
	protected boolean shouldShowName(T entity/*, double distSqr*/) {
		return false;
	}

}
