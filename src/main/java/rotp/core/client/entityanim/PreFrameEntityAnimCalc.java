package rotp.core.client.entityanim;

import java.util.function.Predicate;
import java.util.function.Supplier;

import javax.annotation.Nullable;

import org.joml.Vector3f;

import rotp.core.api.client.animation.AddonPlayerAnimations;
import rotp.core.api.client.animation.AddonPlayerAnimations.PlayerAnimationState;
import rotp.core.api.client.animation.AddonStandAnimations;
import rotp.core.api.stand.StandWeaponProfiles;
import rotp.core.client.entityanim.RotpAnimDefinition.AnimWithId;
import rotp.core.client.entityanim.action.ActionAnimationTiming;
import rotp.core.client.entityanim.barrage.BarrageSwings;
import rotp.core.client.entityanim.molang.AnimMolangQuery.AnimMolangVariables;
import rotp.core.client.entityanim.playerbend.ArmsFollowPitch;
import rotp.core.client.entityanim.pose.AnimFramePose;
import rotp.core.client.entityanim.pose.AnimatedEntity;
import rotp.core.client.entityanim.pose.OfficialRigPose;
import rotp.core.mechanics.jojopose.JojoPoseAction;
import rotp.core.mechanics.jojopose.client.ClientJojoPoseLoader;
import rotp.core.client.hitfeel.HitStop;
import rotp.core.client.entityrender.stand.AfterimageWeapons;
import rotp.core.client.entityrender.stand.StandEntityModel;
import rotp.core.client.entityrender.stand.StandEntityRenderer;
import rotp.core.client.standskin.StandSkin;
import rotp.core.client.standskin.StandSkinsLoader;
import rotp.core.config.client.ClientModSettings;
import rotp.core.core.JojoMod;
import rotp.core.init.ModSpecialActions;
import rotp.core.init.power.ModPlayerPowers;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.entityaction.ActionAnimIdentifier;
import rotp.core.powersystem.entityaction.ActionAnimIdentifier.ActionAnimIdHandsided;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.entityaction.LivingComponentAction.RebuffVisualTail;
import rotp.core.client.ClientTimeStopHandler;
import rotp.core.powersystem.playerpower.PlayerPower;
import rotp.core.powersystem.standpower.entity.ClientStandEntityStuff;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.powersystem.standpower.entity.StandIdleSway;
import rotp.core.subsystems.entity_grab.LivingComponentGrab;
import rotp.core.subsystems.entity_useitem.VanillaItemUseAsAction;
import rotp.core.util.functions.JojoModUtil;
import rotp.core.impl.powers.hamon.HamonData;
import rotp.core.impl.powers.hamon.entity.HamonMasterEntity;
import rotp.core.impl.powers.pillarman.PillarmanData;
import rotp.core.impl.powers.pillarman.PillarmanPowerType;
import rotp.core.impl.stands._entitybase.StandEntityBarrageAbility.StandEntityBarrage;
import rotp.core.impl.stands._entitybase.StandEntityGrabAbility.StandEntityGrab;
import rotp.core.impl.stands._entitybase.StandEntityHeavyPunchAbility.StandEntityHeavyPunch;
import rotp.core.impl.stands._entitybase.StandEntityPunchAbility.StandEntityPunch;

import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.TickRateManager;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

public class PreFrameEntityAnimCalc {
	
	public static class LivingAnimState {
		@Nullable public ResourceLocation animSet;
		@Nullable public ActionAnimIdentifier animId;
		public float time;
		@Nullable public ActionPhase actionPhase;
		public float phaseTime;
		public float phaseLength = -1;
		public float phaseCompletion;
		public float recoveryIdleBlend;
		/** The previous punch's offset still carried through a cut windup (ActionAnimationTiming.cutWindupShare). */
		public float cutWindupShare;
		/** The clip time a cut windup starts to show at. */
		public float cutWindupStart;
		
		public void reset() {
			this.animSet = null;
			this.animId = null;
			this.time = -1;
			this.actionPhase = null;
			this.phaseTime = -1;
			this.phaseLength = -1;
			this.phaseCompletion = -1;
		}
		
		public static LivingAnimState reusedInstance = new LivingAnimState();
	}
	
	private static final ActionAnimIdentifier SUMMON_ANIM = ActionAnimIdentifier.getOrCreate("summon", false);
	private static final ActionAnimIdentifier SC_NO_RAPIER_IDLE_ANIM = ActionAnimIdentifier.getOrCreate("no_rapier_idle", true);
	private static final ActionAnimIdentifier SC_NO_ARMOR_IDLE_ANIM = ActionAnimIdentifier.getOrCreate("no_armor_idle", true);
	private static final ActionAnimIdentifier GRAB_ANIM = ActionAnimIdentifier.getOrCreate("grab", false);
	private static final ActionAnimIdentifier GRAB_MISS_ANIM = ActionAnimIdentifier.getOrCreate("grab_miss", false);
	private static final ActionAnimIdentifier GENERIC_BARRAGE_ANIM = ActionAnimIdentifier.getOrCreate("barrage", false);
	private static final AnimFramePose RECOVERY_IDLE_POSE = new AnimFramePose();
	private static final Vector3f RECOVERY_IDLE_TARGET = new Vector3f();
	private static final AnimFramePose BARRAGE_REST_POSE = new AnimFramePose();
	private static final AnimFramePose CUT_WINDUP_POSE = new AnimFramePose();
	private static final Vector3f CUT_WINDUP_TARGET = new Vector3f();

	public static void onBeforeEntitiesRender(ClientLevel level) {
		Minecraft mc = Minecraft.getInstance();
		DeltaTracker deltaTracker = mc.getTimer();
		TickRateManager tickRateManager = level.tickRateManager();
		UserBipedPoses.beforeEntities();
		AfterimageWeapons.beginFrame();
		for (Entity entity : level.entitiesForRendering()) {
			// a hit holds the picture of this entity: it keeps the pose it has (HitFeel)
			if (HitStop.holds(entity.getId())) {
				continue;
			}
			float partialTick = deltaTracker.getGameTimeDeltaPartialTick(!tickRateManager.isEntityFrozen(entity));
			@Nullable AnimFramePose pose = null;
			if (entity instanceof LivingEntity living) {
				pose = getLivingPose(living, partialTick, true);
			}
			AnimatedEntity animatedEntity = (AnimatedEntity) entity;
			if (pose == null) {
				animatedEntity.jojo_ripples$setModelPose(AnimatedEntity.PoseType.UNMODIFIED, null);
			}
			animatedEntity.jojo_ripples$setModelPose(AnimatedEntity.PoseType.FINAL, pose);
		}
	}
	
	/*
	 * 1.16 drew a player's pose from its powers' animation layers, and only non-Stand actions had one among the core's
	 * (ModPlayerAnimations): the user's own slot animates it first, else its Stand-power slot's action it performs itself
	 * where that has a player clip;
	 * a Stand takes the pose of its user's held time stop before its own action (LivingComponentAction#getPoseComponent).
	 */
	@Nullable
	private static LivingComponentAction poseActionComponent(LivingEntity living) {
		return LivingComponentAction.getPoseComponent(living, action -> getPlayerAnim(action.ability.getEntityAnimSet(living),
				action.getEntityAnim(), AnimationSet.handedClipArm(living)) != null);
	}

	// TODO get rid of instanceof
	// TODO get rid of newFrame argument
	public static AnimFramePose getLivingPose(LivingEntity living, float partialTick, boolean newFrame) {
		AnimFramePose pose = null;
		LivingComponentAction actionComponent = poseActionComponent(living);
		EntityActionInstance action = actionComponent != null ? actionComponent.getAction() : null;
		@Nullable StandEntity stand = living instanceof StandEntity __ ? __ : null;
		if (stand != null) {
			AnimFramePose addonPose = addonStandPose(stand, actionComponent, partialTick, newFrame);
			if (addonPose != null) {
				return addonPose;
			}
		}
		// 1.16 StandEntity.getCurPose drew the perform pose its user's time stop left on the Stand before anything else
		@Nullable EntityActionInstance performPose = stand != null ? stand.getPerformPose() : null;
		if (performPose != null) {
			action = performPose;
		}
		// the user's own client keeps the charge it let go of while the server decides the release, as the other clients
		// keep theirs in its slot
		@Nullable StandEntity.ReleasedCharge releasedCharge = stand != null && action == null ? stand.getReleasedChargePose() : null;
		if (releasedCharge != null) {
			action = releasedCharge.action();
		}
		@Nullable HamonData persistentHamonPose = stand == null && living instanceof Player
				? PlayerPower.getPowerData(living, ModPlayerPowers.HAMON)
						.filter(hamon -> hamon.isMeditating() || !living.isPassenger() && hamon.isWallClimbing())
						.orElse(null)
				: null;
		@Nullable PillarmanData persistentStoneForm = action == null && stand == null && persistentHamonPose == null
				&& living instanceof Player && !living.isPassenger()
				? PlayerPower.getPowerData(living, PillarmanPowerType.PILLAR_MAN)
						.filter(PillarmanData::isStoneFormEnabled).orElse(null)
				: null;
		@Nullable PlayerAnimationState addonPlayerAnimation =
				action == null
				&& stand == null
				&& persistentHamonPose == null
				&& persistentStoneForm == null
				&& living instanceof Player player
						? AddonPlayerAnimations.resolve(player, partialTick)
						: null;
		// 1.16 HamonMasterModel: the NPC always sits in the meditation pose
		@Nullable HamonMasterEntity sittingHamonMaster = action == null && stand == null
				&& living instanceof HamonMasterEntity master ? master : null;

		boolean hasPrimaryPose = action != null
				|| stand != null
				|| persistentHamonPose != null
				|| persistentStoneForm != null
				|| addonPlayerAnimation != null
				|| sittingHamonMaster != null;
		RebuffVisualTail rebuffTail = null;
		float rebuffPartialTick = partialTick;
		if (actionComponent != null) {
			if (hasPrimaryPose) actionComponent.clearClientRebuffTail();
			else {
				rebuffPartialTick = ClientTimeStopHandler.getConstantEntityPartialTick(living, partialTick);
				rebuffTail = actionComponent.getClientRebuffTail(rebuffPartialTick);
			}
		}

		LivingAnimState animVariables = LivingAnimState.reusedInstance;
		boolean swingsFramed = false;
		if (hasPrimaryPose || rebuffTail != null) {
			if (persistentHamonPose != null) {
				animVariables.reset();
				animVariables.animSet = ModPlayerPowers.HAMON.get().getId();
				if (persistentHamonPose.isWallClimbing()) {
					animVariables.animId = ActionAnimIdentifier.getOrCreate(
							persistentHamonPose.getWallClimbAnimationName(), false);
					animVariables.time = persistentHamonPose.getWallClimbAnimationTicks(partialTick);
				}
				else {
					animVariables.animId = ActionAnimIdentifier.getOrCreate("meditation", false);
					animVariables.time = persistentHamonPose.getMeditationPoseTicks() + partialTick;
				}
			}
			else if (performPose != null) {
				fillPerformPose(animVariables, stand, performPose, partialTick);
			}
			else if (releasedCharge != null) {
				fillReleasedChargePose(animVariables, stand, releasedCharge);
			}
			else if (action != null) {
				action.extractAnim(animVariables, living, partialTick);
			}
			else {
				animVariables.reset();
				if (persistentStoneForm != null) {
					animVariables.animSet = PillarmanPowerType.PILLAR_MAN.get().getId();
					animVariables.animId = ActionAnimIdentifier.getOrCreate("pillarman_stone_form",
							persistentStoneForm.getStoneFormPose(), false);
					animVariables.time = persistentStoneForm.getStoneFormAnimTicks() + partialTick;
				}
				else if (sittingHamonMaster != null) {
					fillHamonMasterPose(animVariables, sittingHamonMaster, partialTick);
				}
				else if (addonPlayerAnimation != null) {
					animVariables.animSet =
							addonPlayerAnimation.animationSet();
					animVariables.animId =
							ActionAnimIdentifier.getOrCreate(
									addonPlayerAnimation.animation(),
									false);
					animVariables.time =
							addonPlayerAnimation.timeInTicks();
				}
				else if (rebuffTail != null) {
					animVariables.animSet = rebuffTail.animSet();
					animVariables.animId = rebuffTail.animId();
					animVariables.time = rebuffTail.fullTick();
					animVariables.actionPhase = rebuffTail.phase();
					animVariables.phaseTime = rebuffTail.phaseTick();
					animVariables.phaseCompletion = rebuffTail.phaseCompletion();
				}
			}

			RotpAnimDefinition anim;
			StandSkin standSkin = stand != null ? StandSkinsLoader.getInstance().getSkin(stand) : null;
			ActionAnimIdentifier idleAnim = stand != null ? selectStandIdleAnim(stand, StandEntityRenderer.IDLE_ANIM) : null;
			@Nullable StandWeaponClips weaponClips = stand != null ? StandWeaponClips.of(stand, standSkin) : null;
			@Nullable float[] headLookLimit = null;
			@Nullable Float headChestLimit = null;
			if (stand != null) {
				headLookLimit = standSkin != null ? standSkin.getHeadLookLimit() : null;
				headChestLimit = standSkin != null ? standSkin.getHeadChestLimit() : null;
				boolean grabHold = false;
				if (VanillaItemUseAsAction.isItemClip(animVariables.animId)) {
					animVariables.animId = itemClip(stand, standSkin, animVariables.animId, true);
				}
				if (newFrame && animVariables.animId != null && stand.clientStuff != null) {
					// the swing that comes with a throw, or that another move followed, is not played after it
					stand.clientStuff.itemSwingTick = -1;
				}
				String idleRequest = action != null && animVariables.animId != null && animVariables.animId.isIdle()
						? AnimationSet.requestedIdleKey(animVariables.animId.name(), idleAnim.name()) : null;
				if (idleRequest != null) {
					// 1.16's idle loop ran on through an action with the IDLE pose (no idleLoopTickStamp reset)
					animVariables.reset();
					animVariables.animId = idleAnim;
					animVariables.time = stand.tickCount - stand.nonIdlePoseTimeStamp + partialTick;
				}

				if (action instanceof StandEntityGrab && action.getPhase() != null && action.getPhase() != ActionPhase.WINDUP) {
					fillGrabMissPose(animVariables, stand, standSkin, partialTick, newFrame);
				}
				else if (action != null && newFrame && stand.clientStuff != null) {
					// any other action, a new grab's reach included, ends the empty-handed return
					stand.clientStuff.grabMissTick = -1;
				}

				if (animVariables.animId == null) {
					float standTicks = stand.tickCount + partialTick;
					// OFFPOSES: a user's JoJo pose may name the summon clip its Stand appears with
					int summonVariant = ClientJojoPoseLoader.standSummonVariant(stand).orElse(stand.getSummonPoseRandomByte());
					ActionAnimIdentifier summonId = ActionAnimIdentifier.getOrCreate(SUMMON_ANIM.name(), summonVariant, false);
					// 1.16 StandEntity.getCurPose: a Stand that came as arms alone never takes its summon pose
					boolean posesAsSummoned = !stand.wasSummonedAsArms();
					RotpAnimDefinition summonAnim = posesAsSummoned && weaponClips != null
							? weaponClips.variant(summonId, null, hasClip -> null) : null;
					if (summonAnim == null && posesAsSummoned && standSkin != null) {
						summonAnim = standSkin.getStandAnimation(anims -> anims.getSummonAnim(SUMMON_ANIM.name(), summonVariant));
					}
					if (summonAnim != null && standTicks <= summonAnim.lengthInSeconds * 20) {
						animVariables.animId = summonId;
						animVariables.time = standTicks;
					}
					else {
						stand.endSummonPose();
						grabHold = LivingComponentGrab.getEntityGrabbedBy(stand) != null;
						if (newFrame && stand.clientStuff != null && stand.clientStuff.grabHoldPosed != grabHold) {
							if (!grabHold) {
								stand.nonIdlePoseTimeStamp = stand.tickCount;
							}
							stand.clientStuff.grabHoldPosed = grabHold;
						}
						float idleTime = stand.tickCount - stand.nonIdlePoseTimeStamp + partialTick;
						if (grabHold) {
							if (newFrame && stand.clientStuff != null) {
								stand.clientStuff.grabMissTick = -1;
							}
							fillGrabHoldPose(animVariables, idleTime);
						}
						else if (!fillGrabMissPose(animVariables, stand, standSkin, partialTick, newFrame)
								&& !fillItemSwingPose(animVariables, stand, standSkin, partialTick, newFrame)) {
							animVariables.animId = idleAnim;
							animVariables.time = idleTime;
						}
					}
				}
				// the hold goes on from the end of the last action, as the idle would
				if (newFrame && !animVariables.animId.isIdle() && !grabHold) {
					stand.nonIdlePoseTimeStamp = stand.tickCount;
				}

				AnimWithId animPossiblyReplaced = standClip(standSkin, stand, action, weaponClips, animVariables.animId, idleAnim);
				anim = animPossiblyReplaced.anim;
				animVariables.animId = animPossiblyReplaced.animId;
			}
			else if (action instanceof JojoPoseAction.PosingInstance posing) {
				// OFFPOSES: a pose's clip comes from the pose sets, not the action animation files
				anim = ClientJojoPoseLoader.clip(posing.poseSet, posing.poseName);
			}
			else {
				anim = getPlayerAnim(animVariables.animSet, animVariables.animId, AnimationSet.handedClipArm(living));
			}
			
			if (anim != null) {
				float timeSeconds = anim.getAnimTime(animVariables);
				if (performPose != null && (anim.instructionTimelines.phases == null || timeSeconds >= anim.lengthInSeconds)) {
					// 1.16 StandActionAnimation: the PERFORM section played to the clip's end (onSetPoseAnimEnded); a skin
					// without the clip shows its idle, from its start as after any action
					stand.endPerformPose();
					timeSeconds = anim.instructionTimelines.phases == null ? 0 : anim.lengthInSeconds;
				}
				@Nullable ArmsModePose armsModePose = stand != null && stand.isArmsOfMode() && stand.clientStuff != null
						? stand.clientStuff.armsModePose : null;
				boolean blowOfArms = armsModePose != null && (action instanceof StandEntityPunch || action instanceof StandEntityHeavyPunch);
				if (blowOfArms && !Float.isNaN(anim.blowSeconds()) && timeSeconds > anim.blowSeconds()) {
					timeSeconds = anim.blowSeconds();
					animVariables.recoveryIdleBlend = 0;
				}
				float clipSeconds = timeSeconds;
				boolean barrageOfArms = armsModePose != null && action instanceof StandEntityBarrage;
				if (barrageOfArms && action.getPhase() == ActionPhase.RECOVERY) {
					timeSeconds = anim.furthestOutSeconds();
					animVariables.recoveryIdleBlend = 0;
				}
				float tailElapsed = rebuffTail != null ? rebuffTail.elapsedTicks(living.tickCount, rebuffPartialTick) : 0;
				if (rebuffTail != null) {
					// 1.16 advances the old clip throughout its OUTCUBIC stop fade.
					timeSeconds += anim.clock.elapsed(tailElapsed);
				}
				AnimMolangVariables molangVariables = AnimMolangVariables.extract(living,
						rebuffTail != null ? rebuffPartialTick : partialTick);
				float lookXRot = molangVariables.xRot;
				AnimFramePose previousPunch = performPose == null && actionComponent != null ? actionComponent.clPrevPunchPose : null;
				boolean zeroWindup = previousPunch != null && action instanceof StandEntityPunch
						&& action.phasesLength.getFloat(ActionPhase.WINDUP) == 0;
				AnimFramePose windupPose = zeroWindup ? null : previousPunch;
				AnimFramePose cutWindupFirst = null;
				if (windupPose != null && animVariables.cutWindupShare > 0) {
					// before the frame's own pose: each pose leaves the clip's queries evaluated at its time
					cutWindupFirst = cutWindupFirst(anim, molangVariables, windupPose, animVariables.cutWindupStart, headLookLimit);
				}
				if (barrageOfArms && newFrame) {
					// it can end at any stroke, its arms drawn back too; before the frame's own pose, as above
					AnimFramePose rest = anim.calcAnimPose(molangVariables, null, anim.furthestOutSeconds(), 1, BARRAGE_REST_POSE, RECOVERY_IDLE_TARGET);
					keepOnlyTheTrunksTurn(rest);
					armsModePose.keep(rest, ArmsModePose.Move.BARRAGE, anim, true, null);
				}
				pose = anim.calcAnimPose(molangVariables, windupPose, timeSeconds, 1);
				pose.movesHeldItem = stand != null && VanillaItemUseAsAction.movesHeldItem(animVariables.animId);
				if (action instanceof JojoPoseAction.PosingInstance) {
					// pose clips are made on the official player rig; other clips may name a real part head_rot
					OfficialRigPose.remap(pose);
				}
				if (headLookLimit != null) {
					anim.limitHeadLook(pose, molangVariables, headLookLimit, windupPose, timeSeconds, 1);
				}
				if (zeroWindup) {
					float blend = ActionAnimationTiming.skippedWindupBlend(animVariables.actionPhase, animVariables.phaseTime);
					if (blend < 1F) pose.blendToward(previousPunch, 1F - blend);
				}
				if (cutWindupFirst != null) {
					// A windup cut to its tail would start away from where the previous punch left the bones (a jump of up to
					// 108 degrees at attack speed 20): the tail plays as made, offset by that difference until the impact.
					pose.addDifference(previousPunch, cutWindupFirst, animVariables.cutWindupShare);
				}
				if (animVariables.recoveryIdleBlend > 0) {
					RotpAnimDefinition idle = stand != null ? standClip(standSkin, stand, null, weaponClips, idleAnim, idleAnim).anim : null;
					if (idle != null) {
						idle.calcAnimPose(molangVariables, null, 0, 1, RECOVERY_IDLE_POSE, RECOVERY_IDLE_TARGET);
						if (headLookLimit != null) idle.limitHeadLook(RECOVERY_IDLE_POSE, molangVariables, headLookLimit, null, 0, 1);
						pose.blendToward(RECOVERY_IDLE_POSE, animVariables.recoveryIdleBlend);
					}
					else {
						pose.blendWeight = 1F - animVariables.recoveryIdleBlend;
					}
				}
				if (rebuffTail != null) pose.blendWeight = rebuffTail.blendWeight(tailElapsed);
				if (stand != null && animVariables.animId != null && animVariables.animId.isIdle()
						&& StandIdleSway.CLIP_VALUE.equals(anim.instructionTimelines.getStringTimelineVal(StandIdleSway.CLIP_FIELD, timeSeconds))
						&& !StandIdleSway.swaysAsIn116(stand, partialTick)) {
					AnimFramePose.ModelPartFrame swayed = pose.getIfPresent(StandIdleSway.SWAYED_BONE);
					if (swayed != null) {
						swayed.positionOffset.zero();
					}
				}
				if (stand == null) {
					// 1.16 KosmXArmsRotationModifier: barrage arms follow the look pitch
					AnimFramePose.ModelPartFrame leftArm = pose.getIfPresent("left_arm");
					AnimFramePose.ModelPartFrame rightArm = pose.getIfPresent("right_arm");
					ArmsFollowPitch.tiltArms(anim.instructionTimelines, lookXRot,
							leftArm != null ? leftArm.rotationOffset : null,
							rightArm != null ? rightArm.rotationOffset : null);
				}
				boolean userPoseCopied = stand != null && stand.isArmsOnlyMode() && animVariables.animId != null
						&& AnimationSet.copiesUserPoseInArmsOnly(animVariables.animId.name())
						&& copyUserBipedPose(stand, pose);
				if (stand != null && stand.isArmsOnlyMode()) {
					keepOnlyTheTrunksTurn(pose);
				}
				if (armsModePose != null && !userPoseCopied) {
					if (action == null || action.ability == ModSpecialActions.STAND_UNSUMMON.get()) {
						armsModePose.show(pose, action != null, stand.getArmsExtent(partialTick));
					}
					else if (newFrame && !barrageOfArms) {
						armsModePose.keep(pose, JojoModUtil.isStandGuardAbility(action.ability) ? ArmsModePose.Move.GUARD : ArmsModePose.Move.OTHER,
								anim, action.getPhase() == ActionPhase.PERFORM || action.getPhase() == ActionPhase.RECOVERY, blowOfArms ? anim.strikingArm() : null);
					}
				}
				((AnimatedEntity) living).jojo_ripples$setModelPose(AnimatedEntity.PoseType.UNMODIFIED, pose);
				
				if (newFrame) {
					BarrageSwings barrageSwings = getBarrageSwings(living);
					if (barrageSwings != null) {
						barrageSwings.frameStandBarrage(Minecraft.getInstance(), anim, barrageOfArms ? clipSeconds : timeSeconds, living, living.tickCount + partialTick,
								stand != null && action instanceof StandEntityBarrage);
					}
					swingsFramed = true;
				}
				
				if (ClientModSettings.getSettingsReadOnly().standMotionTilt && stand != null && !userPoseCopied) {
					EntityRenderer renderer = Minecraft.getInstance().getEntityRenderDispatcher().getRenderer(living);
					if (renderer instanceof StandEntityRenderer standEntityRenderer) {
						StandEntityModel model = standEntityRenderer.getEntityModel(stand);
						if (model != null) {
							Vec3 motionTiltVec = model.prepareMotionTilt(stand, partialTick);
							boolean idlePose = animVariables.animId != null && animVariables.animId.isIdle();
							model.doMotionTilt(motionTiltVec, pose, idlePose);
						}
					}
				}
				if (stand != null && headChestLimit != null) {
					StandHeadChestLimit.applyIfLimited(pose, headChestLimit);
				}
			}
			else if (rebuffTail != null) {
				actionComponent.clearClientRebuffTail();
			}
			else if (performPose != null) {
				stand.endPerformPose();
			}
		}
		// 1.16 aged the afterimages every frame (BarrageSwingsHolder): a frame drawn without a clip (a Stand without an idle
		// clip, a player whose action ended) lets the last barrage's swings run out instead of freezing them on the model
		if (newFrame && !swingsFramed) {
			BarrageSwings barrageSwings = getBarrageSwings(living);
			if (barrageSwings != null) {
				barrageSwings.frameWithoutClip(Minecraft.getInstance(), living.tickCount + partialTick);
			}
		}
		return pose;
	}

	private static void keepOnlyTheTrunksTurn(AnimFramePose pose) {
		for (String trunkBone : ArmsOnlyTrunk.BONES) {
			AnimFramePose.ModelPartFrame trunk = pose.getIfPresent(trunkBone);
			if (trunk != null) {
				ArmsOnlyTrunk.keepOnlyTheTurn(trunk.positionOffset, trunk.rotationOffset);
			}
		}
	}

	/**
	 * A cut windup's first frame, posed as the frame's own pose is, its head look limit included: the offset carried from the
	 * previous punch is then the bones' own jump, with nothing of the limit in it to snap the head.
	 */
	static AnimFramePose cutWindupFirst(RotpAnimDefinition anim, AnimMolangVariables molangVariables, AnimFramePose windupPose,
			float start, @Nullable float[] headLookLimit) {
		AnimFramePose first = anim.calcAnimPose(molangVariables, windupPose, start, 1, CUT_WINDUP_POSE, CUT_WINDUP_TARGET);
		if (headLookLimit != null) {
			anim.limitHeadLook(first, molangVariables, headLookLimit, windupPose, start, 1);
		}
		return first;
	}

	/**
	 * An add-on's clip for this Stand (AddonStandAnimations), from the add-on's own animation file, in place of every
	 * other Stand pose: the first request this client can play (AddonStandOverride); null when there is none. The Stand's
	 * own pose state goes on as the native path would keep it (its perform pose ends, no add-on frame becomes the punch
	 * combo's previous frame), an arms-only Stand keeps only its trunk's turn, and there is no motion tilt.
	 */
	@Nullable
	private static AnimFramePose addonStandPose(StandEntity stand, @Nullable LivingComponentAction actionComponent,
			float partialTick, boolean newFrame) {
		AnimationLoader loader = AnimationLoader.getInstance();
		boolean armsOnly = stand.isArmsOnlyMode();
		AddonStandOverride.Playable playable = AddonStandAnimations.resolve(stand, partialTick,
				state -> AddonStandOverride.playable(loader, state, armsOnly));
		if (playable == null) {
			return null;
		}
		AddonStandOverride.keepPerformPoseCurrent(new AddonStandOverride.PerformPoseState<EntityActionInstance>() {
			@Override
			public EntityActionInstance current() {
				return stand.getPerformPose();
			}

			@Override
			public void end() {
				stand.endPerformPose();
			}
		}, performPose -> nativePerformClip(stand, performPose, partialTick));
		if (actionComponent != null) {
			actionComponent.clearClientRebuffTail();
		}
		StandSkin addonSkin = StandSkinsLoader.getInstance().getSkin(stand);
		AnimFramePose pose = AddonStandOverride.pose(playable.anim(), AnimMolangVariables.extract(stand, partialTick),
				playable.state().timeInTicks(), armsOnly, addonSkin != null ? addonSkin.getHeadChestLimit() : null);
		AddonStandOverride.keepOutOfComboHistory((AnimatedEntity) stand);
		if (newFrame) {
			// the Stand's own poses start over once the add-on lets it go, as after any action
			stand.nonIdlePoseTimeStamp = stand.tickCount;
			stand.endSummonPose();
			if (stand.clientStuff != null) {
				stand.clientStuff.grabMissTick = -1;
			}
			BarrageSwings barrageSwings = getBarrageSwings(stand);
			if (barrageSwings != null) {
				barrageSwings.frameWithoutClip(Minecraft.getInstance(), stand.tickCount + partialTick);
			}
		}
		return pose;
	}

	private static final LivingAnimState OVERRIDDEN_PERFORM_POSE = new LivingAnimState();

	/** The clip and time the native path would draw this perform pose with now (getLivingPose), for its end. */
	@Nullable
	private static AddonStandOverride.NativeClip nativePerformClip(StandEntity stand, EntityActionInstance performPose,
			float partialTick) {
		LivingAnimState animVariables = OVERRIDDEN_PERFORM_POSE;
		fillPerformPose(animVariables, stand, performPose, partialTick);
		ActionAnimIdentifier idleAnim = selectStandIdleAnim(stand, StandEntityRenderer.IDLE_ANIM);
		if (animVariables.animId == null || animVariables.animId.isIdle()
				&& AnimationSet.requestedIdleKey(animVariables.animId.name(), idleAnim.name()) != null) {
			// the native path draws the idle in its place, which has no PERFORM section to play
			return null;
		}
		StandSkin standSkin = StandSkinsLoader.getInstance().getSkin(stand);
		RotpAnimDefinition anim = standClip(standSkin, stand, performPose, StandWeaponClips.of(stand, standSkin),
				animVariables.animId, idleAnim).anim;
		return anim != null ? new AddonStandOverride.NativeClip(anim, anim.getAnimTime(animVariables)) : null;
	}

	/**
	 * The clip a Stand shows for this request: its weapon's, else its own, else what stands in for a clip it lacks.
	 *
	 * @param action the action that asks; null for a pose the Stand takes by itself
	 * @param weapon null when it holds no weapon with clips or hands of its own
	 */
	private static AnimWithId standClip(@Nullable StandSkin skin, StandEntity stand, @Nullable EntityActionInstance action,
			@Nullable StandWeaponClips weapon, ActionAnimIdentifier request, ActionAnimIdentifier idleAnim) {
		boolean armsOnly = stand.isArmsOnlyMode();
		boolean implicitPunchMirror = action instanceof StandEntityPunch punch && punch.usesHandedAnimation();
		ActionAnimIdentifier animId = request;
		HumanoidArm arm = null;
		if (weapon != null) {
			HumanoidArm strikingArm = action != null ? action.getStrikingArm() : null;
			RotpAnimDefinition variant = weapon.variant(request, strikingArm,
					hasClip -> action != null ? portedClipName(stand, action, request.name(), hasClip) : null);
			if (variant != null) {
				return AnimWithId.with(request, variant);
			}
			arm = weapon.armOfUsualClip(action, strikingArm);
			if (arm != null) {
				implicitPunchMirror = false;
				animId = StandWeaponClips.withoutSide(request);
				ActionAnimIdentifier sided = new ActionAnimIdHandsided(animId).get(arm);
				if (!weapon.twoBlades() && lookupStandAnim(skin, sided, armsOnly, false) != null) {
					animId = sided;
					arm = null;
				}
			}
		}
		if (action != null && skin != null) {
			animId = userSideOfMirroredClip(skin, stand, animId);
			animId = resolvePortedActionAnim(skin, stand, action, animId, armsOnly, implicitPunchMirror);
			animId = armorlessVariant(skin, idleAnim, animId, armsOnly, implicitPunchMirror);
		}
		AnimWithId clip = getStandAnim(skin, animId, idleAnim, armsOnly, implicitPunchMirror);
		if (weapon == null || clip.anim == null) {
			return clip;
		}
		Supplier<RotpAnimDefinition> stance = () -> standClip(skin, stand, null, weapon, idleAnim, idleAnim).anim;
		if (clip.animId.isIdle() && !request.isIdle()) {
			// the Stand has no clip for the request and idles through it, with the weapon as at rest
			RotpAnimDefinition idle = weapon.variant(idleAnim, null, hasClip -> null);
			return AnimWithId.with(clip.animId, idle != null ? idle : weapon.usual(clip.anim, null, stance));
		}
		ActionAnimIdentifier shown = clip.animId;
		RotpAnimDefinition usual = action instanceof StandEntityBarrage barrage
				? weapon.usualBarrage(clip.anim, arm, barrage.strikesInTurn(), stance) : weapon.usual(clip.anim, arm, stance);
		return AnimWithId.with(shown, usual);
	}

	// 1.16 StandEntity.getCurPose for TimeStop.ANIM: its PERFORM phase, timed from setStandPose at the Stand's own pace
	private static void fillPerformPose(LivingAnimState animVariables, StandEntity stand, EntityActionInstance performPose,
			float partialTick) {
		animVariables.reset();
		animVariables.animSet = performPose.ability.getEntityAnimSet(stand);
		animVariables.animId = performPose.getEntityAnim();
		animVariables.actionPhase = ActionPhase.PERFORM;
		animVariables.phaseTime = stand.getPerformPoseTicks(partialTick);
		animVariables.time = animVariables.phaseTime;
		animVariables.phaseCompletion = 1;
	}

	/*
	 * The grab action ends a tick into its perform, and the grab moves (punch, barrage, throw) are actions of their own, while
	 * the grab clip's perform loops (0.625 s, then 2.625 to 4.625 s in stand_default and Star Platinum's) as the hold it was
	 * made for: a Stand that holds an entity and runs no action plays that perform on from the end of its last action.
	 */
	private static void fillGrabHoldPose(LivingAnimState animVariables, float ticksSinceAction) {
		animVariables.animId = GRAB_ANIM;
		animVariables.actionPhase = ActionPhase.PERFORM;
		// the grab had performed for one tick when its action ended
		animVariables.phaseTime = ticksSinceAction + 1;
		animVariables.time = ticksSinceAction;
		animVariables.phaseCompletion = 1;
	}

	/*
	 * The official port ships grab_miss (stand_default, Star Platinum, Crazy Diamond) and never plays it: a grab whose
	 * perform closed on no entity swings on empty-handed and draws back to its stance over the rest of that clip (the
	 * skin's own, else stand_default's), from its swing (its PERFORM marker, else its middle) on, in place of the grab's
	 * perform and of the idle after it, until the clip ends or another action starts.
	 */
	private static boolean fillGrabMissPose(LivingAnimState animVariables, StandEntity stand, @Nullable StandSkin skin,
			float partialTick, boolean newFrame) {
		ClientStandEntityStuff stuff = stand.clientStuff;
		if (stuff == null || stuff.grabMissTick < 0) {
			return false;
		}
		RotpAnimDefinition miss = skin != null ? lookupStandAnim(skin, GRAB_MISS_ANIM, stand.isArmsOnlyMode(), false) : null;
		float ticks = stand.tickCount - stuff.grabMissTick + partialTick;
		float swing = miss != null ? grabMissSwingTime(miss) : 0;
		if (miss == null || swing + miss.clock.elapsed(ticks) >= miss.lengthInSeconds) {
			if (newFrame) {
				stuff.grabMissTick = -1;
			}
			return false;
		}
		animVariables.reset();
		animVariables.animId = GRAB_MISS_ANIM;
		animVariables.time = swing * 20 / miss.clock.speed + ticks;
		return true;
	}

	private static float grabMissSwingTime(RotpAnimDefinition anim) {
		if (anim.instructionTimelines.phases != null) {
			for (var entry : anim.instructionTimelines.phases.getEntries()) {
				if (entry.getValue().phase == ActionPhase.PERFORM) {
					return entry.getFloatKey();
				}
			}
		}
		return anim.lengthInSeconds / 2;
	}

	// EntityActionInstance.extractAnim of the charge as it was let go of
	private static void fillReleasedChargePose(LivingAnimState animVariables, StandEntity stand,
			StandEntity.ReleasedCharge charge) {
		animVariables.reset();
		animVariables.animSet = charge.action().ability.getEntityAnimSet(stand);
		animVariables.animId = charge.action().getEntityAnim();
		animVariables.time = charge.fullTicks();
		animVariables.actionPhase = charge.phase();
		animVariables.phaseTime = charge.phaseTicks();
		animVariables.phaseCompletion = charge.phaseCompletion();
	}

	/**
	 * 1.16 played the Hamon meditation clip on the Hamon Master at half speed, on one timeline shared by
	 * the model, so an NPC was met already seated: start at the clip's loop point (1.75 s = 35 ticks).
	 */
	static void fillHamonMasterPose(LivingAnimState animVariables, HamonMasterEntity master, float partialTick) {
		animVariables.animSet = ModPlayerPowers.HAMON.get().getId();
		animVariables.animId = ActionAnimIdentifier.getOrCreate("meditation", false);
		animVariables.time = 35.0F + (master.tickCount + partialTick) * 0.5F;
	}

	/**
	 * What a Stand plays for an item clip (AnimationSet.itemClipName). Null, which lets its idle run on, for a body that cannot
	 * show it, and for a clip that does not mark its parts: it would shoot while it loads.
	 */
	@Nullable
	private static ActionAnimIdentifier itemClip(StandEntity stand, @Nullable StandSkin skin, ActionAnimIdentifier request, boolean needsMarks) {
		AnimationSet generic = defaultStandAnims();
		if (skin == null || generic == null) {
			return null;
		}
		boolean armsOnly = stand.isArmsOnlyMode();
		String name = AnimationSet.itemClipName(request.name(),
				own -> skin.getStandAnimation(anims -> anims.getNamedAnim(ActionAnimIdentifier.getOrCreate(own, false), armsOnly)) != null,
				shared -> generic.getNamedAnim(ActionAnimIdentifier.getOrCreate(shared, false), armsOnly) != null, hasHands(stand));
		if (name == null) {
			return null;
		}
		ActionAnimIdentifier animId = ActionAnimIdentifier.getOrCreate(name, false);
		return !needsMarks || lookupStandAnim(skin, animId, armsOnly, false).instructionTimelines.phases != null ? animId : null;
	}

	/*
	 * Vanilla's swing for an item used at once (a placed block, a bucket, a tool) or dropped is all the clients hear of it, and no
	 * action runs: the clip plays once from the swing's tick in place of the idle, and starts over with the next one.
	 */
	private static boolean fillItemSwingPose(LivingAnimState animVariables, StandEntity stand, @Nullable StandSkin skin,
			float partialTick, boolean newFrame) {
		ClientStandEntityStuff stuff = stand.clientStuff;
		if (stuff == null || stuff.itemSwingTick < 0) {
			return false;
		}
		ActionAnimIdentifier animId = itemClip(stand, skin, VanillaItemUseAsAction.reachClip(stand, stuff.itemSwingHand), false);
		RotpAnimDefinition clip = animId != null ? lookupStandAnim(skin, animId, stand.isArmsOnlyMode(), false) : null;
		float ticks = stand.tickCount - stuff.itemSwingTick + partialTick;
		if (clip == null || clip.clock.elapsed(ticks) >= clip.lengthInSeconds) {
			if (newFrame) {
				stuff.itemSwingTick = -1;
			}
			return false;
		}
		animVariables.reset();
		animVariables.animId = animId;
		animVariables.time = ticks;
		return true;
	}

	private static boolean hasHands(StandEntity stand) {
		return Minecraft.getInstance().getEntityRenderDispatcher().getRenderer(stand) instanceof StandEntityRenderer renderer
				&& renderer.getEntityModel(stand) instanceof StandEntityModel<?, ?> model && model.hasHands();
	}

	private static ActionAnimIdentifier selectStandIdleAnim(StandEntity stand, ActionAnimIdentifier baseIdleAnim) {
		if (!StandEntityRenderer.IDLE_ANIM.equals(baseIdleAnim)) {
			return baseIdleAnim;
		}
		// that idle's empty hands are for a Silver Chariot without any blade
		if (!stand.isSilverChariotRapierVisible() && StandWeaponProfiles.held(stand) == null) {
			return SC_NO_RAPIER_IDLE_ANIM;
		}
		if (!stand.isSilverChariotArmorVisible()) {
			return SC_NO_ARMOR_IDLE_ANIM;
		}
		return baseIdleAnim;
	}

	/**
	 * Over Silver Chariot's armourless idle a rapier move plays its armourless clip (AnimationSet.armorlessClipKey), taken
	 * from the set that resolves the move's own clip, so a skin's own move still wins over the default skin's variant.
	 */
	private static ActionAnimIdentifier armorlessVariant(StandSkin skin, ActionAnimIdentifier idleAnim, ActionAnimIdentifier animId,
			boolean armsOnly, boolean implicitHandMirror) {
		if (animId == null || animId.isIdle()) {
			return animId;
		}
		ActionAnimIdentifier[] variant = { animId };
		skin.getStandAnimation(anims -> {
			RotpAnimDefinition own = anims.getNamedAnim(animId, armsOnly, implicitHandMirror);
			if (own != null) {
				String key = AnimationSet.armorlessClipKey(idleAnim.name(), animId.name(), name -> anims.getNamedAnim(
						ActionAnimIdentifier.getOrCreate(name, animId.index(), false), armsOnly, implicitHandMirror) != null);
				if (key != null) {
					variant[0] = ActionAnimIdentifier.getOrCreate(key, animId.index(), false);
				}
			}
			return own;
		});
		return variant[0];
	}

	/**
	 * A mirrored clip requested by its base name (Crazy Diamond's repair/revert/uncraft reach) plays the side of
	 * the user's main arm, as 1.16 mirrored those poses for left-handed users. A skin shipping the base clip keeps it.
	 */
	private static ActionAnimIdentifier userSideOfMirroredClip(StandSkin skin, StandEntity stand, ActionAnimIdentifier animId) {
		LivingEntity user = stand.getUser();
		if (animId == null || animId.isIdle() || user == null || stand.isArmsOnlyMode()) {
			return animId;
		}
		HumanoidArm mainArm = user.getMainArm();
		ActionAnimIdentifier sided = new ActionAnimIdHandsided(animId).get(mainArm);
		boolean[] useSided = { false };
		// the first set that resolves the name decides, so a skin's own base or aliased clip still wins
		skin.getStandAnimation(anims -> {
			if (AnimationSet.userSideKey(animId.name(), mainArm, anims.namedAnimations::containsKey) != null) {
				useSided[0] = true;
				return anims.getNamedAnim(sided);
			}
			return anims.getNamedAnim(animId);
		});
		return useSided[0] ? sided : animId;
	}

	/**
	 * 1.16 CopyBipedUserPose: with only its arm out, the reach clips gave way to the user's own head, arm and leg
	 * rotations, so the lone arm overlays the user's arm instead of reaching out from an invisible turned body.
	 */
	private static boolean copyUserBipedPose(StandEntity stand, AnimFramePose pose) {
		LivingEntity user = stand.getUser();
		if (user == null
				|| !(Minecraft.getInstance().getEntityRenderDispatcher().getRenderer(user) instanceof LivingEntityRenderer<?, ?> userRenderer)
				|| !(userRenderer.getModel() instanceof HumanoidModel<?> userModel)) {
			return false;
		}
		// 1.16 reset the whole Stand pose first, so body, torso and bend bones stay neutral
		pose.clear();
		// the renderer's model is shared by the players of its type: it holds the user's turns only if it was drawn last
		if (UserBipedPoses.copy(user.getId(), pose)) {
			return true;
		}
		copyRotation(pose, "head", userModel.head);
		copyRotation(pose, "left_arm", userModel.leftArm);
		copyRotation(pose, "right_arm", userModel.rightArm);
		copyRotation(pose, "left_leg", userModel.leftLeg);
		copyRotation(pose, "right_leg", userModel.rightLeg);
		return true;
	}

	private static void copyRotation(AnimFramePose pose, String bone, ModelPart from) {
		pose.getForModelPart(bone).rotationOffset.set(from.xRot, from.yRot, from.zRot);
	}
	
	public static RotpAnimDefinition getPlayerAnim(ResourceLocation animSetPath, ActionAnimIdentifier animId) {
		return getPlayerAnim(animSetPath, animId, HumanoidArm.RIGHT);
	}

	/** 1.16 mirrored the handed Hamon, Pillar Man and vampire clips for left-handed players. */
	public static RotpAnimDefinition getPlayerAnim(ResourceLocation animSetPath, ActionAnimIdentifier animId, HumanoidArm mainArm) {
		if (animSetPath != null && animId != null) {
			AnimationSet animSet = AnimationLoader.getInstance().getAnimSet(animSetPath);
			if (animSet != null) {
				return animSet.getPlayerAnim(animId, mainArm);
			}
		}
		return null;
	}
	
	/**
	 * Ported add-ons often register the core punch/barrage/heavy types under a Stand-prefixed moveset name
	 * ({@code the_grateful_dead_barrage}) while their animation files keep the generic clip names, so the
	 * moveset-name lookup finds nothing and the Stand idles through the attack. When the moveset name has no
	 * clip, try the name without the Stand's own prefix and then the ability type's registry path before the
	 * idle fallback in {@link #getStandAnim}.
	 */
	private static ActionAnimIdentifier resolvePortedActionAnim(
			StandSkin skin,
			StandEntity stand,
			EntityActionInstance action,
			ActionAnimIdentifier animId,
			boolean armsOnly,
			boolean implicitHandMirror) {
		if (animId == null || animId.isIdle()
				|| lookupStandAnim(skin, animId, armsOnly, implicitHandMirror) != null) {
			return animId;
		}
		String clip = portedClipName(stand, action, animId.name(), candidate -> lookupStandAnim(skin,
				ActionAnimIdentifier.getOrCreate(candidate, animId.index(), animId.isIdle()),
				armsOnly, implicitHandMirror) != null);
		return clip != null ? ActionAnimIdentifier.getOrCreate(clip, animId.index(), animId.isIdle()) : animId;
	}

	/** The first of the action's other names (AnimationSet.portedActionClipName) that passes the test, null for none. */
	@Nullable
	private static String portedClipName(StandEntity stand, EntityActionInstance action, String name, Predicate<String> hasClip) {
		if (!(action.ability instanceof Ability ability)) {
			return null;
		}
		ResourceLocation standType = stand.getStandType();
		return AnimationSet.portedActionClipName(
				name,
				standType != null ? standType.getPath() : null,
				ability.abilityType != null && ability.abilityType.registryKey != null
						? ability.abilityType.registryKey.getPath() : null,
				ability.isStandFinisherOf != null,
				hasClip);
	}

	/** Generic humanoid clips for the core Stand actions (punch, barrage, heavy punches, block, grab...). */
	private static final ResourceLocation DEFAULT_STAND_ANIMS = JojoMod.resLoc("stand_default");

	/**
	 * The 1.16 humanoid Stand model carried built-in poses for the generic Stand actions, so ported add-on
	 * skins may never have shipped those clips. A skin (or its default skin) that has no clip for a non-idle
	 * action falls back to the generic humanoid set, which only moves the canonical humanoid bones. A grab move
	 * takes the generic set's clip before the skin's legacy aliases (AnimationSet#prefersGenericClipToAliases).
	 */
	@Nullable
	private static RotpAnimDefinition lookupStandAnim(
			StandSkin skin, ActionAnimIdentifier animId, boolean armsOnly, boolean implicitHandMirror) {
		if (!animId.isIdle() && AnimationSet.prefersGenericClipToAliases(animId.name())) {
			RotpAnimDefinition own = skin.getStandAnimation(anims -> anims.getOwnNamedAnim(animId, armsOnly));
			if (own != null) {
				return own;
			}
			AnimationSet defaults = defaultStandAnims();
			RotpAnimDefinition generic = defaults != null ? defaults.getOwnNamedAnim(animId, armsOnly) : null;
			if (generic != null) {
				return generic;
			}
		}
		RotpAnimDefinition anim = skin.getStandAnimation(anims -> anims.getNamedAnim(animId, armsOnly, implicitHandMirror));
		if (anim == null && !animId.isIdle()) {
			AnimationSet defaults = defaultStandAnims();
			if (defaults != null) {
				anim = defaults.getNamedAnim(animId, armsOnly, implicitHandMirror);
			}
		}
		return anim;
	}

	@Nullable
	private static AnimationSet defaultStandAnims() {
		AnimationLoader loader = AnimationLoader.getInstance();
		return loader != null ? loader.getAnimSet(DEFAULT_STAND_ANIMS) : null;
	}

	/** stand_default's barrage: the arms of a Stand whose own barrage clip does not move them. */
	@Nullable
	public static RotpAnimDefinition genericBarrageClip() {
		AnimationSet defaults = defaultStandAnims();
		return defaults != null ? defaults.getOwnNamedAnim(GENERIC_BARRAGE_ANIM, false) : null;
	}

	public static AnimWithId getStandAnim(StandSkin skin, ActionAnimIdentifier animId, ActionAnimIdentifier curIdleAnim) {
		return getStandAnim(skin, animId, curIdleAnim, false);
	}
	
	public static AnimWithId getStandAnim(StandSkin skin, ActionAnimIdentifier animId, ActionAnimIdentifier curIdleAnim, boolean armsOnly) {
		return getStandAnim(skin, animId, curIdleAnim, armsOnly, false);
	}

	public static AnimWithId getStandAnim(
			StandSkin skin,
			ActionAnimIdentifier animId,
			ActionAnimIdentifier curIdleAnim,
			boolean armsOnly,
			boolean implicitHandMirror) {
		if (skin != null) {
			if (animId != null) {
				RotpAnimDefinition anim = lookupStandAnim(skin, animId, armsOnly, implicitHandMirror);
				if (anim == null) {
					anim = skin.getStandAnimation(anims -> anims.getNamedAnim(curIdleAnim));
					if (anim != null) {
						return AnimWithId.with(curIdleAnim, anim);
					}
					if (curIdleAnim != null && curIdleAnim.isIdle() && !StandEntityRenderer.IDLE_ANIM.equals(curIdleAnim)) {
						anim = skin.getStandAnimation(anims -> anims.getNamedAnim(StandEntityRenderer.IDLE_ANIM));
						if (anim != null) {
							return AnimWithId.with(StandEntityRenderer.IDLE_ANIM, anim);
						}
					}
				}
				return AnimWithId.with(animId, anim);
			}
		}
		return AnimWithId.with(null, null);
	}
	
	@Nullable
	public static BarrageSwings getBarrageSwings(LivingEntity entity) {
		if (entity instanceof StandEntity stand) {
			return stand.clientStuff.barrageSwings;
		}
		return ((AnimatedEntity) entity).jojo_ripples$getBarrageSwings();
	}

}
