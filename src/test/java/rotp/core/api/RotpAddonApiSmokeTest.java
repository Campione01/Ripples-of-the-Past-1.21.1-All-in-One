package rotp.core.api;

import rotp.core.api.block.BlockSignalSuppressorsSmokeTest;
import rotp.core.api.block.BlockRandomTickSuppressionProvidersSmokeTest;
import rotp.core.api.block.EntitySoftLandingProvidersSmokeTest;
import rotp.core.api.client.time.ClientRegionalTimeDilationPoliciesSmokeTest;
import rotp.core.api.client.render.ObserverWorldRenderPoliciesSmokeTest;
import rotp.core.api.client.render.AbilitySelectionVisualPoliciesSmokeTest;
import rotp.core.api.client.render.ClientSkyPresentationProvidersSmokeTest;
import rotp.core.api.client.render.ClientSkyRenderersSmokeTest;
import rotp.core.api.client.render.TimeStopBackgroundOverridesSmokeTest;
import rotp.core.client.cosmos.CosmosSeamsSmokeTest;
import rotp.core.client.shader.PostProgramUniformsSmokeTest;
import rotp.core.client.phantom.PhantomCoexistenceSmokeTest;
import rotp.core.api.client.render.ClientSkyMotionsSmokeTest;
import rotp.core.api.client.render.ClientRenderCompatibilitySmokeTest;
import rotp.core.api.client.render.ClientStarFieldsSmokeTest;
import rotp.core.api.client.render.EntityMaskPostEffectSmokeTest;
import rotp.core.api.client.render.EntityPostRenderExtensionsSmokeTest;
import rotp.core.api.client.render.ItemMaterialTintPoliciesSmokeTest;
import rotp.core.api.client.render.OpaqueSceneSmokeTest;
import rotp.core.api.client.render.FirstPersonStandRenderPoliciesSmokeTest;
import rotp.core.api.client.render.LivingEntityBaseModelTintsSmokeTest;
import rotp.core.api.client.render.LivingEntityMaterialTintPoliciesSmokeTest;
import rotp.core.api.client.render.LivingEntityRenderLayerExtensionsSmokeTest;
import rotp.core.api.client.render.PlayerBaseModelVisibilityPoliciesSmokeTest;
import rotp.core.api.client.render.PlayerArmPoseProvidersSmokeTest;
import rotp.core.api.client.render.StandMaterialTintPoliciesSmokeTest;
import rotp.core.api.client.render.HumanoidModelPostSetupSmokeTest;
import rotp.core.api.client.render.ScopedHumanoidArmorVisibilitySmokeTest;
import rotp.core.api.control.CarriedPassengerActionHooksSmokeTest;
import rotp.core.api.control.CreeperFuseSuppressionProvidersSmokeTest;
import rotp.core.api.control.LiquidWalkingProvidersSmokeTest;
import rotp.core.api.control.LivingSwingDurationModifiersSmokeTest;
import rotp.core.api.control.ControlledEntityCombatLeasesSmokeTest;
import rotp.core.api.control.ControlledMobBehaviorLeasesSmokeTest;
import rotp.core.api.control.PlayerOperationPoliciesSmokeTest;
import rotp.core.api.control.PlayerSteeringSmokeTest;
import rotp.core.api.healing.CrazyDiamondRestoreExtensionsSmokeTest;
import rotp.core.api.healing.GoldExperienceExternalHealingTargetsSmokeTest;
import rotp.core.api.client.vampirism.HungryZombiePoseProvidersSmokeTest;
import rotp.core.api.item.ItemHandFreePredicatesSmokeTest;
import rotp.core.api.item.LivingHandUseBlockersSmokeTest;
import rotp.core.api.leap.LeapAccessPoliciesSmokeTest;
import rotp.core.api.playerpower.PlayerPowerTypePoliciesSmokeTest;
import rotp.core.api.playerpower.PlayerPowerDelegationsSmokeTest;
import rotp.core.api.playerpower.PlayerPowerTransitionsSmokeTest;
import rotp.core.api.power.PowerSkillUnlocksSmokeTest;
import rotp.core.api.rps.RpsCheatRegistrationsSmokeTest;
import rotp.core.api.soul.SoulAscensionSuppressionProvidersSmokeTest;
import rotp.core.api.soul.SoulResolveEligibilityProvidersSmokeTest;
import rotp.core.api.stand.MeleeReachProfile;
import rotp.core.api.stand.StandMeleeReachQuery;
import rotp.core.api.stand.StandArrowPoolOverridesSmokeTest;
import rotp.core.api.stand.StandDamageAuthorizersSmokeTest;
import rotp.core.api.stand.AutomatedStandGrantVetoesSmokeTest;
import rotp.core.api.stand.StandLeapUnlockProvidersSmokeTest;
import rotp.core.api.stand.StandPowerTransitionsSmokeTest;
import rotp.core.api.stand.StandMovesetExtensionsSmokeTest;
import rotp.core.api.stand.StandVirusMobGiversSmokeTest;
import rotp.core.api.stonemask.StoneMaskExtensionsSmokeTest;
import rotp.core.api.timestop.TimeStopAwarenessProvidersSmokeTest;
import rotp.core.api.timestop.TimeStopEntityMovementAuthorizersSmokeTest;
import rotp.core.api.trade.ContextualVillagerTradesSmokeTest;
import rotp.core.api.playerpower.PlayerPowerMovesetExtensionsSmokeTest;
import rotp.core.api.gravity.DirectionalGravityTransformsSmokeTest;
import rotp.core.api.gravity.DirectionalGravityDataSmokeTest;
import rotp.core.api.gravity.DirectionalGravityV2SmokeTest;
import rotp.core.api.client.render.AddonPostEffectRegistrationSmokeTest;
import rotp.core.api.client.render.FirstPersonPostArmLayersSmokeTest;
import rotp.core.api.client.render.ScopedPlayerModelVisibilitySmokeTest;
import rotp.core.api.client.render.ScopedPlayerModelPoseSmokeTest;
import rotp.core.api.client.animation.AddonPlayerAnimationsSmokeTest;
import rotp.core.api.client.animation.AddonStandAnimationsSmokeTest;
import rotp.core.api.client.render.StandSkinOverridesSmokeTest;
import rotp.core.client.standskin.OfficialStandModelsSmokeTest;
import rotp.core.client.standskin.HeadChestLimitSmokeTest;
import rotp.core.client.standskin.StandSkinIndexSmokeTest;
import rotp.core.client.sound.EmptySoundGuardSmokeTest;
import rotp.core.powersystem.standpower.datapack.TitleScreenStandsSmokeTest;
import rotp.core.client.sound.barrage.StandCryQueueSmokeTest;
import rotp.core.client.entityanim.AddonStandOverrideSmokeTest;
import rotp.core.client.entityanim.AnimPoseThreadIsolationSmokeTest;
import rotp.core.client.input.HamonConductorAimSmokeTest;
import rotp.core.client.input.KeyPairsToldApartSmokeTest;
import rotp.core.client.input.LeapChoiceSmokeTest;
import rotp.core.client.ui.WheelFramesSmokeTest;
import rotp.core.api.client.input.PowerKeyConflictContextsSmokeTest;
import rotp.core.api.client.render.HeldItemButtonClaimsSmokeTest;
import rotp.core.client.standskin.StandSkinNamesSmokeTest;
import rotp.core.client.ui.hud_power.RecalledSkillSignSmokeTest;
import rotp.core.client.ui.hud_power.WindupMinimumMarkSmokeTest;
import rotp.core.client.ui.utils.SkillListLayoutSmokeTest;
import rotp.core.client.ui.utils.TextBoxFitSmokeTest;
import rotp.core.client.entityanim.ArmsOnlyTrunkSmokeTest;
import rotp.core.client.entityanim.ChargeSectionSmokeTest;
import rotp.core.client.entityanim.HeadLookLimitSmokeTest;
import rotp.core.client.entityanim.HandedClipSmokeTest;
import rotp.core.client.entityanim.MolangQueryThreadIsolationSmokeTest;
import rotp.core.client.entityrender.parsemodel.generic.GenericModelFormatSmokeTest;
import rotp.core.client.input.controlscheme.AbilityHotbarVisibilitySmokeTest;
import rotp.core.client.input.controlscheme.HotbarSelectionRulesSmokeTest;
import rotp.core.client.input.controlscheme.HotbarShiftFallbackSmokeTest;
import rotp.core.client.input.VariationInputRoutingSmokeTest;
import rotp.core.client.input.controlscheme.VariationKeySmokeTest;
import rotp.core.client.sound.VoiceLineSlotsSmokeTest;
import rotp.core.client.ui.CanonStandPanelsSmokeTest;
import rotp.core.client.ui.CoreFrontendTextSmokeTest;
import rotp.core.client.ui.hud_power.TemporalSlotHintSmokeTest;
import rotp.core.client.ui.hud_power.StandHotbarShiftDisplaySmokeTest;
import rotp.core.entityattachment.FrozenAttachmentsRestSmokeTest;
import rotp.core.resource.StandDamageBlockSubtitleSmokeTest;
import rotp.core.client.shader.core.EntityOutlinePostChainCompatSmokeTest;
import rotp.core.client.shader.TimeStopShaderRouteSmokeTest;
import rotp.core.client.standskin.sprites.AbilityIconSpritesCompatibilitySmokeTest;
import rotp.core.client.standskin.StandSkinFormatSmokeTest;
import rotp.core.command.commands.JojoConfigCommandSmokeTest;
import rotp.core.command.commands.StandSkillsUnlockMessageSmokeTest;
import rotp.core.command.commands.StandRemoveResolveSmokeTest;
import rotp.core.command.commands.PillarmanModeCommandSmokeTest;
import rotp.core.client.polaroid.PolaroidPhotoSourceSmokeTest;
import rotp.core.item.CoreItemResourceSmokeTest;
import rotp.core.item.StandRemoverItemContractSmokeTest;
import rotp.core.mechanics.KnockbackImpactParitySmokeTest;
import rotp.core.mechanics.KnockbackImpactRestSmokeTest;
import rotp.core.mechanics.resolve.ResolveModeValueSmokeTest;
import rotp.core.mechanics.resolve.ResolveRestSmokeTest;
import rotp.core.mechanics.resolve.StandMaxOnLevelSetSmokeTest;
import rotp.core.mechanics.standdisc.StandWrittenOnDiscSmokeTest;
import rotp.core.mechanics.standarrow.StandVirusMobGiverLifecyclePolicySmokeTest;
import rotp.core.network.s2c.TrPowerDataPacketSmokeTest;
import rotp.core.powersystem.playerpower.HeldPlayerPowerSmokeTest;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.ability.AbilityId;
import rotp.core.powersystem.ability.AbilityResolveCooldownSmokeTest;
import rotp.core.powersystem.ability.HeldActionAttackedCancelSmokeTest;
import rotp.core.powersystem.ability.HeldConditionRecheckSmokeTest;
import rotp.core.powersystem.ability.ClickReleaseAndGuardSlotSmokeTest;
import rotp.core.powersystem.ability.AbilityType;
import rotp.core.powersystem.ability.condition.GrabContextVariationSmokeTest;
import rotp.core.powersystem.ability.input.HeldInputControlSmokeTest;
import rotp.core.powersystem.SharedGrabChargedHeavyInputSmokeTest;
import rotp.core.powersystem.standpower.StandPowerInstanceChangeSmokeTest;
import rotp.core.powersystem.standpower.StandRandomWeightSmokeTest;
import rotp.core.powersystem.standpower.entity.AutoGuardMarkerSmokeTest;
import rotp.core.powersystem.standpower.entity.AutoGuardOptOutSmokeTest;
import rotp.core.powersystem.standpower.entity.StandUserGuardSmokeTest;
import rotp.core.powersystem.standpower.entity.StandGuardHurtSoundSmokeTest;
import rotp.core.subsystems.rollback.RollbackTransactionFoundationSmokeTest;
import rotp.core.subsystems.directional_gravity.DirectionalGravityCollisionSmokeTest;
import rotp.core.subsystems.directional_gravity.DirectionalGravityFrameSmokeTest;
import rotp.core.subsystems.entity_puppetcontrol.client.ClientEntityControllerCameraSmokeTest;
import rotp.core.subsystems.entity_puppetcontrol.client.ClientEntityControllerHeldPlayerInputSmokeTest;
import rotp.core.subsystems.entity_puppetcontrol.client.ClientEntityControllerPickSourceSmokeTest;
import rotp.core.subsystems.entity_puppetcontrol.client.ControlHudKeysSmokeTest;
import rotp.core.subsystems.timestop.TimeStopBlinkInputSmokeTest;
import rotp.core.impl.stands.theworld.TimeStopPunchTuningSmokeTest;
import rotp.core.powersystem.ability.AbilityShoutSmokeTest;
import rotp.core.api.stand.StandLossResolveSmokeTest;
import rotp.core.subsystems.timestop.TimeStopFrozenKnockbackSmokeTest;
import rotp.core.subsystems.timestop.TimeStopManualResumeSmokeTest;
import rotp.core.subsystems.timestop.TimeStopLearningContractSmokeTest;
import rotp.core.subsystems.timestop.TimeStopPerAbilityLearningSmokeTest;
import rotp.core.subsystems.timestop.TimeStopRefundPolicySmokeTest;
import rotp.core.subsystems.timestop.TimeStopStartingAbilitySmokeTest;
import rotp.core.impl.stands.crazydiamond.CrazyDRestoreExtensionSmokeTest;
import rotp.core.impl.stands.starplatinum.StarFingerVisualOwnershipSmokeTest;
import rotp.core.impl.npc.rps.RpsCheatStateSmokeTest;
import rotp.core.impl.powers.hamon.abilities.HamonHoldToFireChargeSmokeTest;
import rotp.core.impl.powers.hamon.abilities.HamonHeldConditionSmokeTest;
import rotp.core.impl.powers.hamon.abilities.HamonHoldReleaseSmokeTest;
import rotp.core.impl.powers.hamon.abilities.HamonPressShoutSmokeTest;
import rotp.core.impl.powers.hamon.HamonTeacherPowerCheckSmokeTest;
import rotp.core.impl.powers.hamon.abilities.HamonHypnosisClientFeedbackSmokeTest;
import rotp.core.impl.powers.hamon.abilities.HamonHypnosisNoTargetSmokeTest;
import rotp.core.impl.powers.hamon.abilities.HamonFreeHandSmokeTest;
import rotp.core.impl.powers.pillarman.abilities.PillarmanAbilityDataOwnershipSmokeTest;
import rotp.core.impl.powers.pillarman.abilities.PillarmanActionFlagsSmokeTest;

import net.minecraft.resources.ResourceLocation;

public final class RotpAddonApiSmokeTest {
	private RotpAddonApiSmokeTest() {}

	public static void main(String[] args) {
		check(RotpAddonApi.supportsAbi(1), "ABI 1 must be supported");
		check(!RotpAddonApi.supportsAbi(2), "unknown ABI must not be supported");
		check(RotpAddonApi.supportsFeature(
				RotpAddonApi.FEATURE_ABILITY_RESOURCE_NAMESPACE_V1),
				"ability namespace feature missing");
		check(RotpAddonApi.supportsFeature(
				RotpAddonApi.FEATURE_STAND_POWER_TRANSITIONS_V1),
				"Stand power transitions feature missing");
		check(RotpAddonApi.supportsFeature(
				RotpAddonApi.FEATURE_STAND_POWER_TRANSITIONS_V2),
				"Stand power transitions v2 feature missing");
		check(RotpAddonApi.supportsFeature(
				RotpAddonApi.FEATURE_STAND_POWER_TRANSITIONS_V3),
				"Stand power transitions v3 feature missing");
		check(RotpAddonApi.supportsFeature(
				RotpAddonApi.FEATURE_STAND_RANDOM_WEIGHTS_V1),
				"Stand random weights feature missing");
		check(RotpAddonApi.supportsFeature(
				RotpAddonApi.FEATURE_STAND_ARROW_POOL_OVERRIDES_V1),
				"Stand Arrow pool overrides feature missing");
		check(RotpAddonApi.supportsFeature(
				RotpAddonApi.FEATURE_TIME_STOP_LIFECYCLE_V1),
				"time-stop lifecycle feature missing");
		check(RotpAddonApi.supportsFeature(
				RotpAddonApi
						.FEATURE_TIME_STOP_AWARENESS_PROVIDERS_V1),
				"time-stop awareness providers feature missing");
		check(RotpAddonApi.supportsFeature(
				RotpAddonApi.FEATURE_ADDON_POST_EFFECT_LIFECYCLE_V1),
				"addon post-effect lifecycle feature missing");
		check(RotpAddonApi.supportsFeature(
				RotpAddonApi
						.FEATURE_SCOPED_PLAYER_MODEL_VISIBILITY_V1),
				"scoped player-model visibility feature missing");
		check(RotpAddonApi.supportsFeature(
				RotpAddonApi
						.FEATURE_PLAYER_BASE_MODEL_VISIBILITY_POLICIES_V1),
				"player base-model visibility policies feature missing");
		check(RotpAddonApi.supportsFeature(
				RotpAddonApi.FEATURE_SCOPED_PLAYER_MODEL_POSE_V1),
				"scoped player-model pose feature missing");
		check(RotpAddonApi.supportsFeature(
				RotpAddonApi
						.FEATURE_SCOPED_HUMANOID_ARMOR_VISIBILITY_V1),
				"scoped humanoid-armor visibility feature missing");
		check(RotpAddonApi.supportsFeature(
				RotpAddonApi.FEATURE_HUMANOID_MODEL_POST_SETUP_V1),
				"humanoid-model post-setup feature missing");
		check(RotpAddonApi.supportsFeature(
				RotpAddonApi.FEATURE_FIRST_PERSON_POST_ARM_LAYERS_V1),
				"first-person post-arm layers feature missing");
		check(RotpAddonApi.supportsFeature(
				RotpAddonApi
						.FEATURE_LIVING_ENTITY_RENDER_LAYER_EXTENSIONS_V1),
				"living entity render-layer extensions feature missing");
		check(RotpAddonApi.supportsFeature(
				RotpAddonApi.FEATURE_ADDON_PLAYER_ANIMATIONS_V1),
				"addon player animations feature missing");
		check(RotpAddonApi.supportsFeature(
				RotpAddonApi.FEATURE_ADDON_STAND_ANIMATIONS_V1),
				"addon Stand animations feature missing");
		check(RotpAddonApi.supportsFeature(
				RotpAddonApi.FEATURE_STAND_SKIN_OVERRIDES_V1),
				"Stand skin overrides feature missing");
		check(RotpAddonApi.supportsFeature(
				RotpAddonApi.FEATURE_DIRECTIONAL_GRAVITY_V1),
				"directional gravity feature missing");
		check(RotpAddonApi.supportsFeature(
				RotpAddonApi.FEATURE_DIRECTIONAL_GRAVITY_V2),
				"directional gravity v2 feature missing");
		check(RotpAddonApi.supportsFeature(
				RotpAddonApi.FEATURE_STAND_MOVESET_EXTENSIONS_V1),
				"Stand moveset extensions feature missing");
		check(RotpAddonApi.supportsFeature(
				RotpAddonApi.FEATURE_STAND_MOVESET_REPLACEMENTS_V1),
				"Stand moveset replacements feature missing");
		check(RotpAddonApi.supportsFeature(
				RotpAddonApi
						.FEATURE_PLAYER_POWER_MOVESET_EXTENSIONS_V1),
				"PlayerPower moveset extensions feature missing");
		check(RotpAddonApi.supportsFeature(
				RotpAddonApi
						.FEATURE_PLAYER_POWER_MOVESET_REPLACEMENTS_V1),
				"PlayerPower moveset replacements feature missing");
		check(RotpAddonApi.supportsFeature(
				RotpAddonApi
						.FEATURE_PLAYER_POWER_MOVESET_GROUP_BINDINGS_V1),
				"PlayerPower moveset group bindings feature missing");
		check(RotpAddonApi.supportsFeature(
				RotpAddonApi.FEATURE_BLOCK_SIGNAL_SUPPRESSORS_V1),
				"block signal suppressors feature missing");
		check(RotpAddonApi.supportsFeature(
				RotpAddonApi
						.FEATURE_ENTITY_SOFT_LANDING_PROVIDERS_V1),
				"entity soft-landing providers feature missing");
		check(RotpAddonApi.supportsFeature(
				RotpAddonApi.FEATURE_TYPED_POWER_DATA_SYNC_V1),
				"typed power-data sync feature missing");
		check(RotpAddonApi.supportsFeature(
				RotpAddonApi.FEATURE_STAND_DAMAGE_AUTHORIZERS_V1),
				"Stand damage authorizers feature missing");
		check(RotpAddonApi.supportsFeature(
				RotpAddonApi.FEATURE_STAND_LEAP_UNLOCK_PROVIDERS_V1),
				"Stand leap unlock providers feature missing");
		check(RotpAddonApi.supportsFeature(
				RotpAddonApi.FEATURE_STAND_VIRUS_MOB_GIVERS_V1),
				"Stand-virus mob givers feature missing");
		check(RotpAddonApi.supportsFeature(
				RotpAddonApi.FEATURE_AUTOMATED_STAND_GRANT_VETOES_V1),
				"Automated Stand grant vetoes feature missing");
		check(RotpAddonApi.supportsFeature(
				RotpAddonApi.FEATURE_STONE_MASK_EXTENSIONS_V1),
				"Stone Mask extensions feature missing");
		check(RotpAddonApi.supportsFeature(
				RotpAddonApi
						.FEATURE_PLAYER_POWER_TEMPORARY_TRANSITIONS_V1),
				"PlayerPower temporary transitions feature missing");
		check(RotpAddonApi.supportsFeature(
				RotpAddonApi
						.FEATURE_PLAYER_POWER_TEMPORARY_TRANSITIONS_V2),
				"PlayerPower temporary transitions v2 feature missing");
		check(RotpAddonApi.supportsFeature(
				RotpAddonApi
						.FEATURE_PLAYER_POWER_DELEGATION_PROVIDERS_V1),
				"PlayerPower delegation providers feature missing");
		check(RotpAddonApi.supportsFeature(
				RotpAddonApi
						.FEATURE_CONTEXTUAL_VILLAGER_TRADES_V1),
				"contextual villager trades feature missing");
		check(RotpAddonApi.supportsFeature(
				RotpAddonApi
						.FEATURE_HUNGRY_ZOMBIE_POSE_PROVIDERS_V1),
				"Hungry Zombie pose providers feature missing");
		check(RotpAddonApi.supportsFeature(
				RotpAddonApi.FEATURE_ITEM_USE_PARTICLE_PROVIDER_V1),
				"item-use particle provider feature missing");
		check(RotpAddonApi.supportsFeature(
				RotpAddonApi.FEATURE_ITEM_HAND_FREE_PREDICATES_V1),
				"item hand-free predicates feature missing");
		check(RotpAddonApi.FEATURE_STAND_HELD_ITEM_LOCKS_V1.equals("stand_held_item_locks_v1")
				&& RotpAddonApi.supportsFeature(RotpAddonApi.FEATURE_STAND_HELD_ITEM_LOCKS_V1),
				"Stand held item locks feature missing");
		check(RotpAddonApi.FEATURE_STAND_SUMMON_COMMAND_BLOCKERS_V1.equals("stand_summon_command_blockers_v1")
				&& RotpAddonApi.supportsFeature(RotpAddonApi.FEATURE_STAND_SUMMON_COMMAND_BLOCKERS_V1),
				"Stand summon command blockers feature missing");
		check(RotpAddonApi.supportsFeature(
				RotpAddonApi.FEATURE_SERVER_HELD_INPUT_CONTROL_V1),
				"server held-input control feature missing");
		check(RotpAddonApi.supportsFeature(
				RotpAddonApi.FEATURE_PLAYER_POWER_TYPE_POLICIES_V1),
				"PlayerPower type policies feature missing");
		check(RotpAddonApi.supportsFeature(
				RotpAddonApi.FEATURE_EXPLICIT_POWER_SKILL_UNLOCKS_V1),
				"explicit power-skill unlocks feature missing");
		check(RotpAddonApi.supportsFeature(
				RotpAddonApi.FEATURE_TIME_STOP_REFUND_POLICY_V1),
				"time-stop refund policy feature missing");
		check(RotpAddonApi.supportsFeature(
				RotpAddonApi
						.FEATURE_TIME_STOP_ENTITY_MOVEMENT_AUTHORIZERS_V1),
				"time-stop entity movement authorizers feature missing");
		check(RotpAddonApi.supportsFeature(
				RotpAddonApi.FEATURE_OBSERVER_WORLD_RENDER_POLICIES_V1),
				"observer world render policies feature missing");
		check(RotpAddonApi.supportsFeature(
				RotpAddonApi.FEATURE_CONTROLLED_ENTITY_COMBAT_LEASES_V1),
				"controlled-entity combat leases feature missing");
		check(RotpAddonApi.supportsFeature(
				RotpAddonApi.FEATURE_CONTROLLED_MOB_BEHAVIOR_LEASES_V1),
				"controlled-mob behavior leases feature missing");
		check(RotpAddonApi.supportsFeature(
				RotpAddonApi
						.FEATURE_CLIENT_ENTITY_CONTROLLER_PICK_SOURCE_V1),
				"controller pick-source feature missing");
		check(RotpAddonApi.supportsFeature(
				RotpAddonApi
						.FEATURE_CLIENT_ENTITY_CONTROLLER_LOCAL_CAMERA_V1),
				"controller local-camera feature missing");
		check(RotpAddonApi.supportsFeature(
				RotpAddonApi
						.FEATURE_CARRIED_PASSENGER_ACTION_HOOKS_V1),
				"carried-passenger action hooks feature missing");
		check(RotpAddonApi.supportsFeature(
				RotpAddonApi
						.FEATURE_SOUL_RESOLVE_ELIGIBILITY_PROVIDERS_V1),
				"soul Resolve eligibility providers feature missing");
		check(RotpAddonApi.supportsFeature(
				RotpAddonApi.FEATURE_SOUL_ASCENSION_SUPPRESSION_V1),
				"soul ascension suppression feature missing");
		check(RotpAddonApi.supportsFeature(
				RotpAddonApi.FEATURE_SOUL_DESCENT_V1),
				"soul descent feature missing");
		check(RotpAddonApi.supportsFeature(
				RotpAddonApi
						.FEATURE_ABILITY_SELECTION_VISUAL_POLICIES_V1),
				"ability selection visual policies feature missing");
		check(RotpAddonApi.supportsFeature(
				RotpAddonApi
						.FEATURE_ABILITY_HOTBAR_VISIBILITY_V1),
				"ability hotbar visibility feature missing");
		check(RotpAddonApi.supportsFeature(
				RotpAddonApi
						.FEATURE_CREEPER_FUSE_SUPPRESSION_PROVIDERS_V1),
				"Creeper fuse suppression providers feature missing");
		check(RotpAddonApi.supportsFeature(
				RotpAddonApi
						.FEATURE_LIVING_BASE_MODEL_TINT_PROVIDERS_V1),
				"living base-model tint providers feature missing");
		check(RotpAddonApi.supportsFeature(
				RotpAddonApi
						.FEATURE_ITEM_MATERIAL_TINT_POLICIES_V1),
				"item material tint policies feature missing");
		check(RotpAddonApi.supportsFeature(
				RotpAddonApi
						.FEATURE_ENTITY_POST_RENDER_EXTENSIONS_V1),
				"entity post-render extensions feature missing");
		check(RotpAddonApi.supportsFeature(
				RotpAddonApi
						.FEATURE_CLIENT_REGIONAL_TIME_DILATION_POLICIES_V1),
				"client regional time-dilation policies feature missing");
		check(RotpAddonApi.supportsFeature(
				RotpAddonApi.FEATURE_ENTITY_MASK_POST_EFFECT_V1),
				"entity mask post-effect feature missing");
		check(RotpAddonApi.supportsFeature(
				RotpAddonApi
						.FEATURE_BLOCK_RANDOM_TICK_SUPPRESSION_PROVIDERS_V1),
				"block random-tick suppression providers feature missing");
		check(RotpAddonApi.supportsFeature(
				RotpAddonApi
						.FEATURE_LIVING_SWING_DURATION_MODIFIERS_V1),
				"living swing-duration modifiers feature missing");
		check(RotpAddonApi.supportsFeature(
				RotpAddonApi.FEATURE_PLAYER_ARM_POSE_PROVIDERS_V1),
				"player arm-pose providers feature missing");
		check(RotpAddonApi.supportsFeature(
				RotpAddonApi
						.FEATURE_FIRST_PERSON_STAND_RENDER_POLICIES_V1),
				"first-person Stand render policies feature missing");
		check(RotpAddonApi.supportsFeature(
				RotpAddonApi.FEATURE_STAND_MATERIAL_TINT_POLICIES_V1),
				"Stand material tint policies feature missing");
		check(RotpAddonApi.supportsFeature(
				RotpAddonApi
						.FEATURE_LIVING_ENTITY_MATERIAL_TINT_POLICIES_V1),
				"living entity material tint policies feature missing");
		check(RotpAddonApi.supportsFeature(
				RotpAddonApi
						.FEATURE_CLIENT_SKY_PRESENTATION_PROVIDERS_V1),
				"client sky presentation providers feature missing");
		check(RotpAddonApi.supportsFeature(
				RotpAddonApi.FEATURE_CLIENT_SKY_RENDERERS_V1),
				"client sky renderers feature missing");
		check(RotpAddonApi.supportsFeature(
				RotpAddonApi.FEATURE_CLIENT_STAR_FIELDS_V1),
				"client star fields feature missing");
		check(RotpAddonApi.supportsFeature(
				RotpAddonApi.FEATURE_CLIENT_SKY_MOTION_V1),
				"client sky motion feature missing");
		check(RotpAddonApi.supportsFeature(
				RotpAddonApi.FEATURE_TIME_STOP_ABILITY_TUNING_V1),
				"time-stop ability tuning feature missing");
		check(RotpAddonApi.supportsFeature(
				RotpAddonApi.FEATURE_STAND_ATTACKER_RESOLVE_TIERS_V1),
				"Stand attacker Resolve tiers feature missing");
		check(RotpAddonApi.supportsFeature(
				RotpAddonApi.FEATURE_ENTITY_ACTION_HOOKS_V1),
				"entity action hooks feature missing");
		check(RotpAddonApi.supportsFeature(
				RotpAddonApi.FEATURE_STAND_ACTION_MODIFIERS_V1),
				"Stand action modifiers feature missing");
		check(RotpAddonApi.supportsFeature(
				RotpAddonApi.FEATURE_ABILITY_STAMINA_COST_V1),
				"ability stamina cost feature missing");
		check(RotpAddonApi.supportsFeature(
				RotpAddonApi.FEATURE_ABILITY_COOLDOWN_TECHNICAL_V1),
				"ability cooldown technical feature missing");
		check(RotpAddonApi.supportsFeature(
				RotpAddonApi.FEATURE_ACTION_SUMMON_LOCK_HOOK_V1),
				"action summon lock hook feature missing");
		check(RotpAddonApi.supportsFeature(
				RotpAddonApi.FEATURE_ACTION_STAND_STUN_HOOK_V1),
				"action Stand stun hook feature missing");
		check(RotpAddonApi.supportsFeature(
				RotpAddonApi.FEATURE_HELD_ACTION_RULES_PER_POWER_V1),
				"held action rules per power feature missing");
		check(RotpAddonApi.supportsFeature(
				RotpAddonApi.FEATURE_STAND_POWER_ACTION_SLOT_V1),
				"Stand-power action slot feature missing");
		check(RotpAddonApi.supportsFeature(
				RotpAddonApi.FEATURE_STAND_ACTION_PORT_SLOT_V1),
				"Stand action port slot feature missing");
		check(RotpAddonApi.supportsFeature(
				RotpAddonApi.FEATURE_PLAYER_ACTION_GATE_V1),
				"player action gate feature missing");
		check(RotpAddonApi.supportsFeature(
				RotpAddonApi.FEATURE_ACTION_STAND_OFFSET_HOOK_V1),
				"action Stand offset hook feature missing");
		check(RotpAddonApi.supportsFeature(
				RotpAddonApi.FEATURE_ABILITY_CONDITION_REFUSALS_V1)
						&& "ability_condition_refusals_v1".equals(RotpAddonApi.FEATURE_ABILITY_CONDITION_REFUSALS_V1),
				"ability condition refusals feature missing");
		check(RotpAddonApi.supportsFeature(
				RotpAddonApi.FEATURE_STAND_OFFSET_NO_LERP_V1)
						&& "stand_offset_no_lerp_v1".equals(RotpAddonApi.FEATURE_STAND_OFFSET_NO_LERP_V1),
				"Stand offset no-lerp feature missing");
		check(RotpAddonApi.supportsFeature(RotpAddonApi.FEATURE_CREATURE_BONDS_V1)
				&& "creature_bonds_v1".equals(RotpAddonApi.FEATURE_CREATURE_BONDS_V1), "creature bonds feature missing");
		check(RotpAddonApi.supportsFeature(RotpAddonApi.FEATURE_CREATURE_ORDERS_V1)
				&& "creature_orders_v1".equals(RotpAddonApi.FEATURE_CREATURE_ORDERS_V1), "creature orders feature missing");
		check(RotpAddonApi.supportsFeature(RotpAddonApi.FEATURE_MOB_CONTROL_V1)
				&& "mob_control_v1".equals(RotpAddonApi.FEATURE_MOB_CONTROL_V1), "mob control feature missing");
		check(RotpAddonApi.supportsFeature(RotpAddonApi.FEATURE_CREATURE_DISGUISE_V1)
				&& "creature_disguise_v1".equals(RotpAddonApi.FEATURE_CREATURE_DISGUISE_V1), "creature disguise feature missing");
		check(RotpAddonApi.supportsFeature(RotpAddonApi.FEATURE_CREATURE_OUTLINES_V1)
				&& "creature_outlines_v1".equals(RotpAddonApi.FEATURE_CREATURE_OUTLINES_V1), "creature outlines feature missing");
		check(RotpAddonApi.supportsFeature(RotpAddonApi.FEATURE_STAND_SPECIALS_ADDON_V1)
				&& "stand_specials_addon_v1".equals(RotpAddonApi.FEATURE_STAND_SPECIALS_ADDON_V1),
				"add-on Stand specials feature missing");
		check(RotpAddonApi.supportsFeature(RotpAddonApi.FEATURE_BOSS_LIKE_ENTITIES_V1)
				&& "boss_like_entities_v1".equals(RotpAddonApi.FEATURE_BOSS_LIKE_ENTITIES_V1), "boss-like entities feature missing");
		check(RotpAddonApi.supportsFeature(RotpAddonApi.FEATURE_STAND_PROGRESSION_V1)
				&& "stand_progression_v1".equals(RotpAddonApi.FEATURE_STAND_PROGRESSION_V1), "Stand progression feature missing");
		check(RotpAddonApi.supportsFeature(RotpAddonApi.FEATURE_STAND_SLOTS_V1)
				&& "stand_slots_v1".equals(RotpAddonApi.FEATURE_STAND_SLOTS_V1), "Stand slots feature missing");
		check(RotpAddonApi.supportsFeature(RotpAddonApi.FEATURE_WINDUP_BREAK_V1)
				&& "windup_break_v1".equals(RotpAddonApi.FEATURE_WINDUP_BREAK_V1), "Windup break feature missing");
		check(RotpAddonApi.supportsFeature(RotpAddonApi.FEATURE_MELEE_REACH_PROFILES_V1)
				&& "melee_reach_profiles_v1".equals(RotpAddonApi.FEATURE_MELEE_REACH_PROFILES_V1),
				"melee reach profiles feature missing");
		check(RotpAddonApi.supportsFeature(RotpAddonApi.FEATURE_STRUCTURE_SPREAD_SETTINGS_V1)
				&& "structure_spread_settings_v1".equals(RotpAddonApi.FEATURE_STRUCTURE_SPREAD_SETTINGS_V1),
				"structure spread settings feature missing");
		check(RotpAddonApi.supportsFeature("loot_chance_settings_v1"), "loot chance settings feature missing");
		check(RotpAddonApi.supportsFeature(RotpAddonApi.FEATURE_STAND_WEAPON_PROFILES_V1)
				&& "stand_weapon_profiles_v1".equals(RotpAddonApi.FEATURE_STAND_WEAPON_PROFILES_V1),
				"Stand weapon profiles feature missing");
		checkMeleeReachProfiles();
		rotp.core.api.world.DimensionNamesSmokeTest.run();
		AbilityType<Ability> addonType = new AbilityType<>(
				id("rotp_test", "freeze"), Ability::new);
		Ability addonAbility = addonType.createInstance(new AbilityId(
				null, id("rotp_echoes", "echoes_act3"), "freeze"));

		check("rotp_echoes".equals(addonAbility.getResourceNamespace()),
				"ability namespace must follow its power type");
		check("rotp_echoes.ability.freeze".equals(addonAbility.getTranslationKey()),
				"ability translation key must follow its power type namespace");
		check(id("rotp_echoes", "freeze").equals(addonAbility.getSpriteId(null)),
				"ability sprite ID must follow its power type namespace");

		Ability registryNamespaceFallback = addonType.createInstance(
				new AbilityId(null, null, "freeze"));
		check("rotp_test".equals(registryNamespaceFallback.getResourceNamespace()),
				"ability type namespace must be the fallback without a power type");
		check("rotp_test.ability.freeze".equals(
				registryNamespaceFallback.getTranslationKey()),
				"fallback translation key must use the ability type namespace");

		AbilityType<Ability> coreType = new AbilityType<>(
				id("jojo_ripples", "light_attack"), Ability::new);
		Ability coreAbility = coreType.createInstance(new AbilityId(
				null, id("jojo_ripples", "star_platinum"), "light_attack"));
		check("jojo_ripples.ability.light_attack".equals(
				coreAbility.getTranslationKey()),
				"built-in translation key must remain unchanged");
		check(id("jojo_ripples", "light_attack").equals(
				coreAbility.getSpriteId(null)),
				"built-in sprite ID must remain unchanged");

		StandPowerTransitionsSmokeTest.run();
		SoulResolveEligibilityProvidersSmokeTest.run();
		SoulAscensionSuppressionProvidersSmokeTest.run();
		AbilitySelectionVisualPoliciesSmokeTest.run();
		LivingEntityBaseModelTintsSmokeTest.run();
		ItemMaterialTintPoliciesSmokeTest.run();
		BlockRandomTickSuppressionProvidersSmokeTest.run();
		LivingSwingDurationModifiersSmokeTest.run();
		LiquidWalkingProvidersSmokeTest.run();
		PlayerArmPoseProvidersSmokeTest.run();
		FirstPersonStandRenderPoliciesSmokeTest.run();
		StandMaterialTintPoliciesSmokeTest.run();
		LivingEntityMaterialTintPoliciesSmokeTest.run();
		PostProgramUniformsSmokeTest.run();
		PhantomCoexistenceSmokeTest.run();
		ClientSkyPresentationProvidersSmokeTest.run();
		ClientSkyRenderersSmokeTest.run();
		TimeStopBackgroundOverridesSmokeTest.run();
		CosmosSeamsSmokeTest.run();
		ClientStarFieldsSmokeTest.run();
		ClientSkyMotionsSmokeTest.run();
		ClientRenderCompatibilitySmokeTest.run();
		OpaqueSceneSmokeTest.run();
		EntityPostRenderExtensionsSmokeTest.run();
		EntityMaskPostEffectSmokeTest.run();
		LivingEntityRenderLayerExtensionsSmokeTest.run();
		StandMovesetExtensionsSmokeTest.run();
		PlayerPowerMovesetExtensionsSmokeTest.run();
		AddonPostEffectRegistrationSmokeTest.run();
		FirstPersonPostArmLayersSmokeTest.run();
		AddonPlayerAnimationsSmokeTest.run();
		AddonStandAnimationsSmokeTest.run();
		AddonStandOverrideSmokeTest.run();
		StandSkinOverridesSmokeTest.run();
		StandSkinIndexSmokeTest.run();
		OfficialStandModelsSmokeTest.run();
		StandCryQueueSmokeTest.run();
		EmptySoundGuardSmokeTest.run();
		TitleScreenStandsSmokeTest.run();
		ScopedPlayerModelVisibilitySmokeTest.run();
		PlayerBaseModelVisibilityPoliciesSmokeTest.run();
		ScopedPlayerModelPoseSmokeTest.run();
		ScopedHumanoidArmorVisibilitySmokeTest.run();
		HumanoidModelPostSetupSmokeTest.run();
		StandWrittenOnDiscSmokeTest.run();
		CoreItemResourceSmokeTest.run();
		StandRemoverItemContractSmokeTest.run();
		StandPowerInstanceChangeSmokeTest.run();
		StandRandomWeightSmokeTest.run();
		JojoConfigCommandSmokeTest.run();
		StandArrowPoolOverridesSmokeTest.run();
		GrabContextVariationSmokeTest.run();
		AbilityResolveCooldownSmokeTest.run();
		HeldActionAttackedCancelSmokeTest.run();
		ClickReleaseAndGuardSlotSmokeTest.run();
		AutoGuardMarkerSmokeTest.run();
		AutoGuardOptOutSmokeTest.run();
		StandUserGuardSmokeTest.run();
		StandGuardHurtSoundSmokeTest.run();
		HamonHoldToFireChargeSmokeTest.run();
		HeldConditionRecheckSmokeTest.run();
		HamonHeldConditionSmokeTest.run();
		HamonHoldReleaseSmokeTest.run();
		HamonPressShoutSmokeTest.run();
		HamonTeacherPowerCheckSmokeTest.run();
		HamonHypnosisClientFeedbackSmokeTest.run();
		HamonHypnosisNoTargetSmokeTest.run();
		HamonFreeHandSmokeTest.run();
		PillarmanActionFlagsSmokeTest.run();
		StandSkillsUnlockMessageSmokeTest.run();
		HotbarShiftFallbackSmokeTest.run();
		HotbarSelectionRulesSmokeTest.run();
		AbilityHotbarVisibilitySmokeTest.run();
		VariationKeySmokeTest.run();
		VoiceLineSlotsSmokeTest.run();
		TemporalSlotHintSmokeTest.run();
		CoreFrontendTextSmokeTest.run();
		VariationInputRoutingSmokeTest.run();
		CanonStandPanelsSmokeTest.run();
		StandHotbarShiftDisplaySmokeTest.run();
		FrozenAttachmentsRestSmokeTest.run();
		StandDamageBlockSubtitleSmokeTest.run();
		SharedGrabChargedHeavyInputSmokeTest.run();
		CrazyDRestoreExtensionSmokeTest.run();
		GenericModelFormatSmokeTest.run();
		AnimPoseThreadIsolationSmokeTest.run();
		MolangQueryThreadIsolationSmokeTest.run();
		AbilityIconSpritesCompatibilitySmokeTest.run();
		StandSkinFormatSmokeTest.run();
		RollbackTransactionFoundationSmokeTest.run();
		DirectionalGravityTransformsSmokeTest.run();
		DirectionalGravityDataSmokeTest.run();
		DirectionalGravityV2SmokeTest.run();
		DirectionalGravityCollisionSmokeTest.run();
		DirectionalGravityFrameSmokeTest.run();
		EntityOutlinePostChainCompatSmokeTest.run();
		TimeStopShaderRouteSmokeTest.run();
		TimeStopAwarenessProvidersSmokeTest.run();
		BlockSignalSuppressorsSmokeTest.run();
		EntitySoftLandingProvidersSmokeTest.run();
		TrPowerDataPacketSmokeTest.run();
		StandDamageAuthorizersSmokeTest.run();
		StandLeapUnlockProvidersSmokeTest.run();
		StandVirusMobGiversSmokeTest.run();
		StandVirusMobGiverLifecyclePolicySmokeTest.run();
		AutomatedStandGrantVetoesSmokeTest.run();
		StoneMaskExtensionsSmokeTest.run();
		PlayerPowerTransitionsSmokeTest.run();
		PlayerPowerDelegationsSmokeTest.run();
		ContextualVillagerTradesSmokeTest.run();
		HungryZombiePoseProvidersSmokeTest.run();
		CoreExtensionRegressionSmokeTest.run();
		ItemHandFreePredicatesSmokeTest.run();
		HeldInputControlSmokeTest.run();
		PlayerPowerTypePoliciesSmokeTest.run();
		HeldPlayerPowerSmokeTest.run();
		PowerSkillUnlocksSmokeTest.run();
		TimeStopRefundPolicySmokeTest.run();
		TimeStopLearningContractSmokeTest.run();
		TimeStopStartingAbilitySmokeTest.run();
		TimeStopPerAbilityLearningSmokeTest.run();
		TimeStopBlinkInputSmokeTest.run();
		TimeStopPunchTuningSmokeTest.run();
		AbilityShoutSmokeTest.run();
		rotp.core.mechanics.voiceline.VoiceLineTriggerWiringSmokeTest.run();
		StandLossResolveSmokeTest.run();
		AddonFeatureApiSurfaceSmokeTest.run();
		ResolveModeValueSmokeTest.run();
		ResolveRestSmokeTest.run();
		StandMaxOnLevelSetSmokeTest.run();
		StandRemoveResolveSmokeTest.run();
		TimeStopEntityMovementAuthorizersSmokeTest.run();
		TimeStopFrozenKnockbackSmokeTest.run();
		KnockbackImpactRestSmokeTest.run();
		TimeStopManualResumeSmokeTest.run();
		KnockbackImpactParitySmokeTest.run();
		PillarmanModeCommandSmokeTest.run();
		PolaroidPhotoSourceSmokeTest.run();
		ClientRegionalTimeDilationPoliciesSmokeTest.run();
		ObserverWorldRenderPoliciesSmokeTest.run();
		ControlledEntityCombatLeasesSmokeTest.run();
		ControlledMobBehaviorLeasesSmokeTest.run();
		ClientEntityControllerPickSourceSmokeTest.run();
		ClientEntityControllerCameraSmokeTest.run();
		ClientEntityControllerHeldPlayerInputSmokeTest.run();
		ControlHudKeysSmokeTest.run();
		CarriedPassengerActionHooksSmokeTest.run();
		CreeperFuseSuppressionProvidersSmokeTest.run();
		PlayerOperationPoliciesSmokeTest.run();
		PlayerSteeringSmokeTest.run();
		LeapAccessPoliciesSmokeTest.run();
		RpsCheatRegistrationsSmokeTest.run();
		RpsCheatStateSmokeTest.run();
		HeavensDoorCoreBoundarySmokeTest.run();
		PillarmanAbilityDataOwnershipSmokeTest.run();
		CrazyDiamondRestoreExtensionsSmokeTest.run();
		GoldExperienceExternalHealingTargetsSmokeTest.run();
		StarFingerVisualOwnershipSmokeTest.run();
		ArmsOnlyTrunkSmokeTest.run();
		ChargeSectionSmokeTest.run();
		HeadLookLimitSmokeTest.run();
		HeadChestLimitSmokeTest.run();
		HandedClipSmokeTest.run();
		LivingHandUseBlockersSmokeTest.run();
		StandActionModifiersSmokeTest.run();
		AbilityStaminaCostSmokeTest.run();
		AbilityCooldownTechnicalSmokeTest.run();
		ActionSummonLockHookSmokeTest.run();
		ActionStandStunHookSmokeTest.run();
		HeldActionRulesPerPowerSmokeTest.run();
		StandPowerActionSlotSmokeTest.run();
		StandActionPortSlotSmokeTest.run();
		PlayerActionGateSmokeTest.run();
		ActionStandOffsetHookSmokeTest.run();
		TextBoxFitSmokeTest.run();
		SkillListLayoutSmokeTest.run();
		WindupMinimumMarkSmokeTest.run();
		StandSkinNamesSmokeTest.run();
		RecalledSkillSignSmokeTest.run();
		HeldItemButtonClaimsSmokeTest.run();
		PowerKeyConflictContextsSmokeTest.run();
		KeyPairsToldApartSmokeTest.run();
		LeapChoiceSmokeTest.run();
		HamonConductorAimSmokeTest.run();
		WheelFramesSmokeTest.run();
	}

	// owner 2026-12-17: the rows the add-on contract checks against the add-ons' registered Stands
	private static void checkMeleeReachProfiles() {
		var rows = StandMeleeReachQuery.coreRows();
		check(rows.get(id("geraddon", "ger_stand")).equals(MeleeReachProfile.attackDistance(10, 15)),
				"Gold Experience Requiem must strike at full strength to 10 and reach 15");
		check(rows.get(id("rotp_twoh", "the_world_over_heaven")).equals(MeleeReachProfile.attackDistance(12, 20)),
				"The World Over Heaven must strike at full strength to 12 and reach 20");
		check(rows.get(id("rotp_the_fool", "the_fool")).equals(MeleeReachProfile.attackDistance(20))
						&& rows.get(id("rotp_pw", "pw")).equals(MeleeReachProfile.attackDistance(18)),
				"The Fool and Planet Waves keep their full-strength ranges 20 and 18 with the default margin");
		check(rows.get(id("rotp_justice", "justice")) == MeleeReachProfile.NOT_MELEE
						&& rows.get(id("rotp_tog", "tower_of_gray")) == MeleeReachProfile.NOT_MELEE,
				"Justice and Tower of Gray must stay out of melee");
		check(!rows.containsKey(id("rotp_t", "tusk_act_4")) && !rows.containsKey(id("rotp_t", "tusk")),
				"Tusk names its melee rule from its own entity, not a row");
		boolean rejected;
		try {
			MeleeReachProfile.attackDistance(12, 10);
			rejected = false;
		}
		catch (IllegalArgumentException expected) {
			rejected = true;
		}
		check(rejected, "a farthest reach short of the full-strength range must be refused");
		try {
			new MeleeReachProfile(MeleeReachProfile.Group.HOLDER_REACH_ONLY, 5, Double.NaN);
			rejected = false;
		}
		catch (IllegalArgumentException expected) {
			rejected = true;
		}
		check(rejected, "the holder's-reach group takes no distance of its own");
	}

	private static ResourceLocation id(String namespace, String path) {
		return ResourceLocation.fromNamespaceAndPath(namespace, path);
	}

	private static void check(boolean condition, String message) {
		if (!condition) {
			throw new AssertionError(message);
		}
	}
}
