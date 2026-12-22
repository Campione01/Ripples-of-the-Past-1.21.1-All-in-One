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

import net.minecraft.client.Minecraft;
import net.minecraft.world.InteractionHand;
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
	final AfterimageWeapons afterimageWeapons = new AfterimageWeapons();
	public boolean visibleForSpectator;

    public static void extractStandRenderState(StandEntity entity, StandEntityRenderState reusedState, float partialTick) {
		reusedState.entityId = entity.getId();
		reusedState.visibleParts = armsOnlyVisibleParts(entity);
		reusedState.resetObstruction();
		reusedState.tint = -1;
		reusedState.visibleForSpectator = visibleForSpectator(entity);
		float lifecycleAlpha = entity.clientStuff.getAlpha(entity, partialTick);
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

	public void resetObstruction() {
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
		return arm == HumanoidArm.RIGHT ? HumanoidPart.RIGHT_ARM_ONLY : HumanoidPart.LEFT_ARM_ONLY;
	}

	private static boolean visibleForSpectator(StandEntity entity) {
		Player player = Minecraft.getInstance().player;
		return player != null && entity.underInvisibilityEffect() && JojoModUtil.seesInvisibleAsSpectator(player);
	}
}
