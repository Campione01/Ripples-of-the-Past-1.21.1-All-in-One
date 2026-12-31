package rotp.core.client.entityrender.stand;

import java.util.ArrayList;
import java.util.List;

import javax.annotation.Nullable;

import rotp.core.api.stand.StandWeaponProfiles;
import rotp.core.client.entityrender.EntityActionRenderState;
import rotp.core.client.standskin.StandSkin;
import rotp.core.powersystem.standpower.StandInstance.StandPart;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.util.functions.JojoModUtil;
import rotp.core.compat.v1_21_4.renderstate.HumanoidRenderState;
import rotp.core.compat.v1_21_4.renderstate.RenderStateCrutches;

import net.minecraft.client.Minecraft;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

public class StandEntityRenderState extends HumanoidRenderState {
	public StandSkin skin;
	public final EntityActionRenderState action = new EntityActionRenderState();
	public int tint = -1;
	public int entityId;
	public Object surfaceDrawGroup;
	public int surfaceDrawSequence;
	public boolean surfaceBarrageSplit;
	public float alpha = 1;
	public StandVisualContext visualContext = StandVisualContext.preview();
	public HumanoidPart[] visibleParts = HumanoidPart.ALL;
	public ObstructionRenderMode obstructionRenderMode = ObstructionRenderMode.NONE;
	public HumanoidPart[] classicSolidParts = HumanoidPart.NONE;
	public HumanoidPart[] classicOutlineParts = HumanoidPart.NONE;
	public int classicOutlineColor = -1;
	/** What the fade in the view ({@link StandViewFade}) has left of the opacity in {@link #alpha} and {@link #visualContext}. */
	float viewShare = 1.0F;
	/** The same of the arms, where it is more than {@link #viewShare}: they are drawn apart then, also when nothing is left of the body. */
	float armsShare = 1.0F;
	private float bodyOutlineShare = 1.0F;
	/** {@link StandViewFade#armsThroughBody}. */
	float armsThroughBody = 1.0F;
	/** The arms of a Stand that fades in the view are being drawn; the rest of it follows by itself, if anything is left of it. */
	boolean drawsArmsAlone;
	boolean bodyFollows;
	/** That rest. */
	HumanoidPart[] veilParts = HumanoidPart.NONE;
	@Nullable private StandVisualContext beforeViewFade;
	@Nullable private StandVisualContext inViewFade;
	private float alphaBeforeViewFade = 1.0F;
	/** How far the arms of the arms' mode are out ({@link StandEntity#getArmsExtent}), 1 otherwise. */
	float armsExtent = 1.0F;
	/** Where the arms of the arms' mode have their joints, null for in the body. */
	@Nullable ArmsModePlace armsPlace;
	@Nullable ArmsGlide armsGlide;
	boolean armsRestFromBarrage;
	/** {@link rotp.core.client.entityanim.ArmsModePose#isBlow}. */
	boolean armsBlow;
	/** {@link rotp.core.client.entityanim.ArmsModePose#hasStruck}. */
	boolean armsHaveStruck;
	/** What of its user's view lies behind the skill bar's rows; empty for all but a blow the user sees. */
	List<GuardInView.Part> skillBar = List.of();
	/** {@link rotp.core.client.entityanim.ArmsModePose#needsLook}. */
	boolean leftArmNeedsLook;
	boolean rightArmNeedsLook;
	public boolean doScalingFromStandSkin;
	public boolean silverChariotArmorVisible = true;
	public boolean silverChariotRapierVisible = true;
	public boolean silverChariotRapierOnFire;
	/** Silver Chariot's rapier has made room for a second sword ({@link StandEntity#getSilverChariotRapierHand}). */
	public boolean silverChariotRapierInLeftHand;
	/** That arm's hand holds a weapon the Stand knows how to fight with ({@link StandWeaponProfiles}). */
	public boolean weaponInLeftHand;
	public boolean weaponInRightHand;
	// where each hand has its item, null for right at its item bone
	@Nullable private StandWeaponHold.InHand leftHold;
	@Nullable private StandWeaponHold.InHand rightHold;
	/** {@code held_size} of the resource files, null for what the model says ({@link StandEntityModel#heldSize}). */
	@Nullable Float heldSizeOfFiles;
	final AfterimageWeapons afterimageWeapons = new AfterimageWeapons();
	public boolean visibleForSpectator;

    public static void extractStandRenderState(StandEntity entity, StandEntityRenderState reusedState, float partialTick) {
		reusedState.entityId = entity.getId();
		reusedState.visibleParts = armsOnlyVisibleParts(entity);
		reusedState.resetObstruction();
		reusedState.tint = -1;
		reusedState.visibleForSpectator = visibleForSpectator(entity);
		reusedState.armsExtent = entity.getArmsExtent(partialTick);
		float lifecycleAlpha = entity.clientStuff.getAlpha(entity, partialTick) * reusedState.armsExtent;
		StandVisualContext context = StandVisualContext.world(entity, lifecycleAlpha);
		reusedState.visualContext = context;
		reusedState.alpha = context.effectiveAlpha();
		reusedState.silverChariotArmorVisible = entity.isSilverChariotArmorVisible();
		reusedState.silverChariotRapierVisible = entity.isSilverChariotRapierVisible();
		reusedState.silverChariotRapierOnFire = entity.isSilverChariotRapierOnFire();
		reusedState.extractWeapons(entity);
		reusedState.visibleParts = filterMissingParts(entity, reusedState.visibleParts);
    }

	private void extractWeapons(StandEntity entity) {
		silverChariotRapierInLeftHand = entity.getSilverChariotRapierHand() == InteractionHand.OFF_HAND;
		boolean rightHanded = entity.getMainArm() == HumanoidArm.RIGHT;
		boolean mainHand = StandWeaponProfiles.held(entity, InteractionHand.MAIN_HAND) != null;
		boolean offHand = StandWeaponProfiles.held(entity, InteractionHand.OFF_HAND) != null;
		weaponInRightHand = rightHanded ? mainHand : offHand;
		weaponInLeftHand = rightHanded ? offHand : mainHand;
	}

	/** After the items and the skin. */
	void extractHolds(StandEntity entity) {
		rightHold = extractHold(entity, rightHandItem, HumanoidArm.RIGHT);
		leftHold = extractHold(entity, leftHandItem, HumanoidArm.LEFT);
		heldSizeOfFiles = StandWeaponHolds.getInstance().stands().heldSize(
				skin != null ? skin.standTypeId : entity.getStandType(), skin != null ? skin.skinId : null);
	}

	@Nullable
	private StandWeaponHold.InHand extractHold(StandEntity entity, ItemStack stack, HumanoidArm arm) {
		return StandWeaponHolds.getInstance().inHand(stack, arm, holdsWeapon(arm), entity.getStandType(), skin != null ? skin.skinId : null,
				() -> StandItemInHandLayer.hasNoPlaceInHand(
						Minecraft.getInstance().getItemRenderer().getModel(stack, entity.level(), entity, 0), arm));
	}

	void resetWeapons() {
		silverChariotRapierInLeftHand = false;
		weaponInRightHand = false;
		weaponInLeftHand = false;
		rightHold = null;
		leftHold = null;
		heldSizeOfFiles = null;
	}

	boolean holdsWeapon(HumanoidArm arm) {
		return arm == HumanoidArm.RIGHT ? weaponInRightHand : weaponInLeftHand;
	}

	@Nullable
	StandWeaponHold.InHand hold(HumanoidArm arm) {
		return arm == HumanoidArm.RIGHT ? rightHold : leftHold;
	}

	static HumanoidPart[] filterMissingParts(StandEntity entity, HumanoidPart[] parts) {
		StandPower power = entity.getUserPower();
		if (power == null) {
			return parts;
		}
		return power.getStandInstance()
				.map(standInstance -> {
					List<HumanoidPart> visible = new ArrayList<>(parts.length);
					for (HumanoidPart part : parts) {
						if (partVisibleWithMissingStandParts(standInstance::hasPart, part)) {
							visible.add(part);
						}
					}
					return visible.toArray(HumanoidPart[]::new);
				})
				.orElse(parts);
	}

	/** Whether this draws only the arms of a Stand that fades in the view; what is no part of an arm waits for the rest of it. */
	public boolean drawsArmsAlone() {
		return drawsArmsAlone;
	}

	/**
	 * Whether the arms of this Stand are being drawn and its body follows, with all that is drawn once for the Stand. When
	 * nothing is left of the body the arms are all of it.
	 */
	public static boolean bodyFollows(Entity entity) {
		StandEntityRenderState drawn = RenderStateCrutches.currentStandEntityRenderState;
		return drawn != null && drawn.drawsArmsAlone && drawn.bodyFollows && drawn.entityId == entity.getId();
	}

	/** @param share what is left of the body's opacity, {@code armsShare} of the arms' */
	void fadeInView(float share, float armsShare, float armsThroughBody) {
		beforeViewFade = visualContext;
		alphaBeforeViewFade = alpha;
		inViewFade = visualContext.withShare(share);
		visualContext = inViewFade;
		alpha = StandViewFade.times(alpha, share);
		viewShare = share;
		this.armsShare = armsShare;
		this.armsThroughBody = armsThroughBody;
	}

	/** From the body's opacity to that of the arms; from here on {@link #viewShare} is theirs. */
	void fadeAsTheArms() {
		if (viewShare > 0.0F) {
			// by the ratio: a renderer may have changed the opacity since the fade
			float overBody = armsShare / viewShare;
			visualContext = visualContext.withShare(overBody);
			alpha = StandViewFade.times(alpha, overBody);
		}
		else {
			visualContext = beforeViewFade.withShare(armsShare);
			alpha = StandViewFade.times(alphaBeforeViewFade, armsShare);
		}
		viewShare = armsShare;
	}

	/** As {@link #fadeInView}, in whatever look the Stand stands in the view: beside an outline the arms alone are solid. */
	void fade(float share, float armsShare, float armsThroughBody) {
		if (obstructionRenderMode == ObstructionRenderMode.NONE) {
			fadeInView(share, armsShare, armsThroughBody);
			return;
		}
		fadeInView(armsShare, armsShare, 1.0F);
		bodyOutlineShare = share;
		if (share <= 0.0F) {
			classicOutlineParts = HumanoidPart.NONE;
		}
		// the arms' line has no opacity: it goes where a faint afterimage's does
		if (obstructionRenderMode == ObstructionRenderMode.CLASSIC_OUTLINE && armsShare < StandOutlineBuffers.FAINTEST_LINED_SWING) {
			obstructionRenderMode = ObstructionRenderMode.CLASSIC_ARMS_ONLY;
		}
	}

	/**
	 * What the fade at the camera has left of a body that stands in the view as an outline or is left out beside its arms,
	 * 0 to 1; 1 in the translucent look, where {@link #visualContext} already holds the body's share (here that of the
	 * arms). Client, render thread.
	 */
	public float bodyOutlineShare() {
		return bodyOutlineShare;
	}

	/** Drawn as if it were in nobody's way: no outline, no arms alone, no fade. */
	public void resetObstruction() {
		if (inViewFade != null && visualContext == inViewFade) {
			visualContext = beforeViewFade;
			alpha = visualContext.effectiveAlpha();
		}
		beforeViewFade = null;
		inViewFade = null;
		viewShare = 1.0F;
		armsShare = 1.0F;
		bodyOutlineShare = 1.0F;
		armsThroughBody = 1.0F;
		drawsArmsAlone = false;
		obstructionRenderMode = ObstructionRenderMode.NONE;
		classicSolidParts = HumanoidPart.NONE;
		classicOutlineParts = HumanoidPart.NONE;
		classicOutlineColor = -1;
	}

	public enum ObstructionRenderMode {
		NONE,
		CLASSIC_ARMS_ONLY,
		CLASSIC_OUTLINE
	}

	private static boolean partVisibleWithMissingStandParts(java.util.function.Predicate<StandPart> hasPart, HumanoidPart part) {
		return switch (part) {
			case HEAD, BODY -> hasPart.test(StandPart.MAIN_BODY);
			case LEFT_ARM, RIGHT_ARM -> hasPart.test(StandPart.ARMS);
			case LEGS -> hasPart.test(StandPart.LEGS);
		};
	}

	private static HumanoidPart[] armsOnlyVisibleParts(StandEntity entity) {
		if (!entity.isArmsOnlyMode()) {
			return HumanoidPart.ALL;
		}
		boolean mainArm = entity.showArm(InteractionHand.MAIN_HAND);
		boolean offArm = entity.showArm(InteractionHand.OFF_HAND);
		if (mainArm && offArm) {
			return HumanoidPart.ARMS_ONLY;
		}
		HumanoidArm arm = offArm ? entity.getMainArm().getOpposite() : entity.getMainArm();
		if (entity.isArmsOfMode() && entity.clientStuff.armsModePose.strikingArm() != null) {
			// some Stands' first blow is a left one: the one arm that is out is the one that strikes
			arm = entity.clientStuff.armsModePose.strikingArm();
		}
		return arm == HumanoidArm.RIGHT ? HumanoidPart.RIGHT_ARM_ONLY : HumanoidPart.LEFT_ARM_ONLY;
	}

	private static boolean visibleForSpectator(StandEntity entity) {
		Player player = Minecraft.getInstance().player;
		return player != null && entity.underInvisibilityEffect() && JojoModUtil.seesInvisibleAsSpectator(player);
	}
}
