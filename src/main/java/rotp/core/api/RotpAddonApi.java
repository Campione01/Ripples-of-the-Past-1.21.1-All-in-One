package rotp.core.api;

import java.util.Set;

/**
 * Stable feature negotiation surface for independently built ROTP addons.
 */
public final class RotpAddonApi {
	public static final int ABI_VERSION = 1;

	public static final String FEATURE_ABILITY_RESOURCE_NAMESPACE_V1 =
			"ability_resource_namespace_v1";
	public static final String FEATURE_STAND_VISUAL_CONTEXT_V1 =
			"stand_visual_context_v1";
	public static final String FEATURE_STAND_POWER_TRANSITIONS_V1 =
			"stand_power_transitions_v1";
	public static final String FEATURE_STAND_POWER_TRANSITIONS_V2 =
			"stand_power_transitions_v2";
	public static final String FEATURE_STAND_POWER_TRANSITIONS_V3 =
			"stand_power_transitions_v3";
	public static final String FEATURE_STAND_RANDOM_WEIGHTS_V1 =
			"stand_random_weights_v1";
	public static final String FEATURE_STAND_ARROW_POOL_OVERRIDES_V1 =
			"stand_arrow_pool_overrides_v1";
	public static final String FEATURE_TIME_STOP_LIFECYCLE_V1 =
			"time_stop_lifecycle_v1";
	public static final String FEATURE_TIME_STOP_OVERTIME_V1 =
			"time_stop_overtime_v1";
	public static final String FEATURE_TEMPORAL_SUSPENSION_V1 = "temporal_suspension_v1";
	public static final String FEATURE_TIME_STOP_AWARENESS_PROVIDERS_V1 =
			"time_stop_awareness_providers_v1";
	public static final String FEATURE_ADDON_POST_EFFECT_LIFECYCLE_V1 =
			"addon_post_effect_lifecycle_v1";
	public static final String FEATURE_SCOPED_PLAYER_MODEL_VISIBILITY_V1 =
			"scoped_player_model_visibility_v1";
	public static final String
			FEATURE_PLAYER_BASE_MODEL_VISIBILITY_POLICIES_V1 =
					"player_base_model_visibility_policies_v1";
	public static final String FEATURE_SCOPED_PLAYER_MODEL_POSE_V1 =
			"scoped_player_model_pose_v1";
	public static final String FEATURE_SCOPED_HUMANOID_ARMOR_VISIBILITY_V1 =
			"scoped_humanoid_armor_visibility_v1";
	public static final String FEATURE_HUMANOID_MODEL_POST_SETUP_V1 =
			"humanoid_model_post_setup_v1";
	public static final String FEATURE_FIRST_PERSON_POST_ARM_LAYERS_V1 =
			"first_person_post_arm_layers_v1";
	public static final String FEATURE_ADDON_PLAYER_ANIMATIONS_V1 =
			"addon_player_animations_v1";
	/** {@link rotp.core.api.client.animation.AddonStandAnimations}: an add-on's own clip on any Stand entity. */
	public static final String FEATURE_ADDON_STAND_ANIMATIONS_V1 =
			"addon_stand_animations_v1";
	/** {@link rotp.core.api.client.render.StandSkinOverrides}: an add-on picks the loaded skin a Stand entity shows. */
	public static final String FEATURE_STAND_SKIN_OVERRIDES_V1 =
			"stand_skin_overrides_v1";
	public static final String FEATURE_DIRECTIONAL_GRAVITY_V1 =
			"directional_gravity_v1";
	public static final String FEATURE_DIRECTIONAL_GRAVITY_V2 =
			"directional_gravity_v2";
	public static final String FEATURE_STAND_MOVESET_EXTENSIONS_V1 =
			"stand_moveset_extensions_v1";
	public static final String FEATURE_STAND_MOVESET_REPLACEMENTS_V1 =
			"stand_moveset_replacements_v1";
	public static final String FEATURE_PLAYER_POWER_MOVESET_EXTENSIONS_V1 =
			"player_power_moveset_extensions_v1";
	public static final String FEATURE_PLAYER_POWER_MOVESET_REPLACEMENTS_V1 =
			"player_power_moveset_replacements_v1";
	public static final String
			FEATURE_PLAYER_POWER_MOVESET_GROUP_BINDINGS_V1 =
					"player_power_moveset_group_bindings_v1";
	public static final String FEATURE_BLOCK_SIGNAL_SUPPRESSORS_V1 =
			"block_signal_suppressors_v1";
	public static final String FEATURE_ENTITY_SOFT_LANDING_PROVIDERS_V1 =
			"entity_soft_landing_providers_v1";
	public static final String FEATURE_TYPED_POWER_DATA_SYNC_V1 =
			"typed_power_data_sync_v1";
	public static final String FEATURE_STAND_DAMAGE_AUTHORIZERS_V1 =
			"stand_damage_authorizers_v1";
	public static final String FEATURE_STAND_LEAP_UNLOCK_PROVIDERS_V1 =
			"stand_leap_unlock_providers_v1";
	public static final String FEATURE_STAND_VIRUS_MOB_GIVERS_V1 =
			"stand_virus_mob_givers_v1";
	public static final String FEATURE_AUTOMATED_STAND_GRANT_VETOES_V1 =
			"automated_stand_grant_vetoes_v1";
	/**
	 * rotp.core.api.stand.StandUniquenessApi: the uniqueness rules' checks, pool filters and reservations, the Stand
	 * families of data/&lt;namespace&gt;/stand_families, and the mutation veto jojo_ripples:stand_uniqueness.
	 */
	public static final String FEATURE_STAND_UNIQUENESS_V1 =
			"stand_uniqueness_v1";
	public static final String FEATURE_STONE_MASK_EXTENSIONS_V1 =
			"stone_mask_extensions_v1";
	public static final String
			FEATURE_PLAYER_POWER_TEMPORARY_TRANSITIONS_V1 =
					"player_power_temporary_transitions_v1";
	public static final String
			FEATURE_PLAYER_POWER_TEMPORARY_TRANSITIONS_V2 =
					"player_power_temporary_transitions_v2";
	public static final String
			FEATURE_PLAYER_POWER_DELEGATION_PROVIDERS_V1 =
					"player_power_delegation_providers_v1";
	public static final String
			FEATURE_CONTEXTUAL_VILLAGER_TRADES_V1 =
					"contextual_villager_trades_v1";
	public static final String FEATURE_HUNGRY_ZOMBIE_POSE_PROVIDERS_V1 =
			"hungry_zombie_pose_providers_v1";
	public static final String FEATURE_ITEM_USE_PARTICLE_PROVIDER_V1 =
			"item_use_particle_provider_v1";
	public static final String FEATURE_ITEM_HAND_FREE_PREDICATES_V1 =
			"item_hand_free_predicates_v1";
	public static final String FEATURE_STAND_HELD_ITEM_LOCKS_V1 =
			"stand_held_item_locks_v1";
	public static final String FEATURE_STAND_SUMMON_COMMAND_BLOCKERS_V1 =
			"stand_summon_command_blockers_v1";
	public static final String FEATURE_SERVER_HELD_INPUT_CONTROL_V1 =
			"server_held_input_control_v1";
	public static final String FEATURE_PLAYER_POWER_TYPE_POLICIES_V1 =
			"player_power_type_policies_v1";
	public static final String FEATURE_EXPLICIT_POWER_SKILL_UNLOCKS_V1 =
			"explicit_power_skill_unlocks_v1";
	public static final String FEATURE_TIME_STOP_REFUND_POLICY_V1 =
			"time_stop_refund_policy_v1";
	public static final String
			FEATURE_TIME_STOP_ENTITY_MOVEMENT_AUTHORIZERS_V1 =
					"time_stop_entity_movement_authorizers_v1";
	public static final String FEATURE_OBSERVER_WORLD_RENDER_POLICIES_V1 =
			"observer_world_render_policies_v1";
	public static final String FEATURE_CONTROLLED_ENTITY_COMBAT_LEASES_V1 =
			"controlled_entity_combat_leases_v1";
	public static final String FEATURE_CONTROLLED_MOB_BEHAVIOR_LEASES_V1 =
			"controlled_mob_behavior_leases_v1";
	public static final String
			FEATURE_CLIENT_ENTITY_CONTROLLER_PICK_SOURCE_V1 =
					"client_entity_controller_pick_source_v1";
	public static final String
			FEATURE_CLIENT_ENTITY_CONTROLLER_LOCAL_CAMERA_V1 =
					"client_entity_controller_local_camera_v1";
	public static final String FEATURE_CARRIED_PASSENGER_ACTION_HOOKS_V1 =
			"carried_passenger_action_hooks_v1";
	public static final String FEATURE_SOUL_RESOLVE_ELIGIBILITY_PROVIDERS_V1 =
			"soul_resolve_eligibility_providers_v1";
	/** {@link rotp.core.api.soul.SoulAscensionSuppressionProviders}: deaths whose soul does not ascend. */
	public static final String FEATURE_SOUL_ASCENSION_SUPPRESSION_V1 =
			"soul_ascension_suppression_v1";
	/** {@link rotp.core.api.soul.SoulDescent}: a soul coming down onto its body, and its look by source on clients. */
	public static final String FEATURE_SOUL_DESCENT_V1 =
			"soul_descent_v1";
	public static final String FEATURE_ABILITY_SELECTION_VISUAL_POLICIES_V1 =
			"ability_selection_visual_policies_v1";
	/**
	 * The ability hotbar visibility of rotp.core.api.client.render: a client setting keeps one ability off the skill bar
	 * and the wheel; its key still works.
	 */
	public static final String FEATURE_ABILITY_HOTBAR_VISIBILITY_V1 =
			"ability_hotbar_visibility_v1";
	public static final String FEATURE_CREEPER_FUSE_SUPPRESSION_PROVIDERS_V1 =
			"creeper_fuse_suppression_providers_v1";
	public static final String FEATURE_LIVING_BASE_MODEL_TINT_PROVIDERS_V1 =
			"living_base_model_tint_providers_v1";
	public static final String FEATURE_ITEM_MATERIAL_TINT_POLICIES_V1 =
			"item_material_tint_policies_v1";
	public static final String FEATURE_LIVING_ENTITY_RENDER_LAYER_EXTENSIONS_V1 =
			"living_entity_render_layer_extensions_v1";
	public static final String FEATURE_ENTITY_POST_RENDER_EXTENSIONS_V1 =
			"entity_post_render_extensions_v1";
	public static final String
			FEATURE_CLIENT_REGIONAL_TIME_DILATION_POLICIES_V1 =
					"client_regional_time_dilation_policies_v1";
	public static final String FEATURE_ENTITY_MASK_POST_EFFECT_V1 =
			"entity_mask_post_effect_v1";
	public static final String
			FEATURE_BLOCK_RANDOM_TICK_SUPPRESSION_PROVIDERS_V1 =
					"block_random_tick_suppression_providers_v1";
	public static final String FEATURE_LIVING_SWING_DURATION_MODIFIERS_V1 =
			"living_swing_duration_modifiers_v1";
	public static final String FEATURE_PLAYER_ARM_POSE_PROVIDERS_V1 =
			"player_arm_pose_providers_v1";
	public static final String
			FEATURE_FIRST_PERSON_STAND_RENDER_POLICIES_V1 =
					"first_person_stand_render_policies_v1";
	public static final String FEATURE_STAND_MATERIAL_TINT_POLICIES_V1 =
			"stand_material_tint_policies_v1";
	public static final String FEATURE_LIVING_ENTITY_MATERIAL_TINT_POLICIES_V1 =
			"living_entity_material_tint_policies_v1";
	public static final String
			FEATURE_CLIENT_SKY_PRESENTATION_PROVIDERS_V1 =
					"client_sky_presentation_providers_v1";
	public static final String FEATURE_CLIENT_SKY_RENDERERS_V1 =
			"client_sky_renderers_v1";
	/** ClientStarFields: a provider replaces the night sky's star mesh (position, size, roll and ARGB colour per star). */
	public static final String FEATURE_CLIENT_STAR_FIELDS_V1 =
			"client_star_fields_v1";
	/** ClientSkyMotions: a provider adds a cloud-time offset (racing clouds) and a star trail to the vanilla sky. */
	public static final String FEATURE_CLIENT_SKY_MOTION_V1 =
			"client_sky_motion_v1";
	/** ClientSkyBodies: a painter in the place of vanilla's sun and moon, also inside a shader pack's own picture; shaderKeepsSun. */
	public static final String FEATURE_CLIENT_SKY_BODIES_V1 =
			"client_sky_bodies_v1";
	/**
	 * Time stops and blinks tuned to their own 1.16 values: TimeStopBlinkAbility base costs and
	 * blink sound, TimeStopAbility#shortensChargeAtResolveFour, TimeStopLearning#onBlinkPunchTimeSkip.
	 */
	public static final String FEATURE_TIME_STOP_ABILITY_TUNING_V1 =
			"time_stop_ability_tuning_v1";
	/** ResolveCounter#addAttackerResolveMultTier (1.16 StandType.Builder#addAttackerResolveMultTier). */
	public static final String FEATURE_STAND_ATTACKER_RESOLVE_TIERS_V1 =
			"stand_attacker_resolve_tiers_v1";
	/**
	 * EntityActionAbility held-action rechecks and hit hooks: checkHeldActionConditions (each held tick and, through
	 * canFireReleasedHold, before a released hold fires: power usable, no cooldown set during the hold (not the press's
	 * nor one the action set in its own tick; getHeldCooldownSets), performer alive and not stunned, a Stand action's
	 * checkStandEntityConditions (checkHeldPerformerConditions), the Stand parts the action needs, the ability's own
	 * checkHeldSpecificConditions, then Ability#isAbilityStillUnlocked ("not_unlocked"; the Resolve level is not asked
	 * again, see Ability#isResolveLevelHeld); not a busy performer),
	 * canFireReleasedHold (also false for a user frozen in someone else's stopped time, unless the ability works in
	 * stopped time), stopsOnHeavyAttack / onHitByHeavyAttack, setResetsAttackStrengthOnPerform, setsCooldownAfterHold
	 * (a held action takes its press's cooldown as it fires or, hold-only, as its hold ends, with the ticks held;
	 * EntityActionInstance#isCooldownTakenAfterHold), EntityActionInstance#refusesOwnAbilityPressedAgain (a Stand
	 * action that was not chainable in 1.16 refuses its own ability pressed again, silently and unbuffered, in every
	 * phase of the action, whatever canBeCancelledInto says; every heavy punch, StandEntityHeavyPunch, and barrage,
	 * StandEntityBarrage, returns true),
	 * EntityActionInstance#isHoldTypeStandAction (false by default; true for an action whose 1.16 counterpart was a
	 * holdType Stand action: the default canBeCancelledInto then lets every other ability replace it before its recovery
	 * if it has none, #givesWayToOtherAbilities, as it does for a Stand action with a charge once it fired (from its
	 * perform's second tick if it fired straight into it, with no windup it does not hold between); and a press of
	 * another ability of its power that goes off,
	 * Ability#endsOtherHoldOnPress, ends its hold), and, whatever canBeCancelledInto says, a player's press of a Stand
	 * ability whose action holds (EntityActionAbility#isHoldAction) waits in the input buffer while the Stand power holds
	 * an action (AbilityInput#getHeldAction); while that held action is no hold-type one (a charge), the power's other
	 * abilities its performer does not take (a plain Ability, or one another entity performs) are refused without a
	 * message, unless their endsOtherHoldOnPress is false.
	 */
	public static final String FEATURE_ENTITY_ACTION_HOOKS_V1 =
			"entity_action_hooks_v1";
	/**
	 * A guarding Stand also guards the hits aimed at its user (1.16 standBlockUserAttack): StandEntity#guardsHitsOnUser
	 * (a Stand that cuts its user's hits itself returns false) and #getDamageBlockMultiplier, and
	 * NoKnockbackOnBlocking#setOneTickKbRes / #hasOneTickKbRes / #cancelHurtSound, and StandUserGuard#blockedWhole
	 * (a hit the guard took whole; 1.16 cancelled it, so damage handlers such as counters skip it).
	 */
	public static final String FEATURE_STAND_USER_GUARD_V1 =
			"stand_user_guard_v1";
	/**
	 * TheWorldTSPunchAbility#setStaminaCost / #setTrainsTimeStop, and a TS punch prices its time skip from the
	 * moveset's time_stop_blink (1.16 TheWorldTSHeavyAttack was built with its blink), so an add-on blink's own
	 * base costs reach its TS punch.
	 */
	public static final String FEATURE_TIME_STOP_PUNCH_TUNING_V1 =
			"time_stop_punch_tuning_v1";
	/** TimeStopBlinkAbility#setEntityTargetTeleportPos (1.16 TimeStopInstant#getEntityTargetTeleportPos). */
	public static final String FEATURE_TIME_STOP_BLINK_TARGET_POS_V1 =
			"time_stop_blink_target_pos_v1";
	/** TimeStopTicksModifiers: add-ons shorten a blink's reach in ticks, 0 blocks it (1.16 Next Album aging mixin). */
	public static final String FEATURE_TIME_STOP_TICKS_MODIFIERS_V1 =
			"time_stop_ticks_modifiers_v1";
	/** TimeStopAbility#setHeldWalkSpeed / #getHeldWalkSpeed (1.16 TimeStop.Builder#heldWalkSpeed; the core's stays 1). */
	public static final String FEATURE_TIME_STOP_HELD_WALK_SPEED_V1 =
			"time_stop_held_walk_speed_v1";
	/** Ability#getRequiredResolveLevel(Power): the Resolve gate with per-Stand overrides, which add-ons could not read. */
	public static final String FEATURE_ABILITY_REQUIRED_RESOLVE_LEVEL_V1 =
			"ability_required_resolve_level_v1";
	/**
	 * 1.16 Action#playVoiceLine's sneak rule: Ability#sayShout / #sayShoutOf / #skipsShoutWhileSneaking, and
	 * #setPlaysVoiceLineOnSneak / #playsVoiceLineOnSneak for a former SHIFT variation or a heavy finisher.
	 */
	public static final String FEATURE_ABILITY_SHOUTS_V1 =
			"ability_shouts_v1";
	/**
	 * Per-add-on TS punch donor options: TheWorldTSPunchAbility#setEntityAnim (1.16 standPose) and
	 * #setSkipCappedByBlinkImpliedTicks (the skip starts from TimeStopBlinkAbility#getMaxImpliedTicks) and
	 * #setTimeSkipSoundHeardByAll (every player in range hears the blink, no unrevealed sound).
	 */
	public static final String FEATURE_TIME_STOP_PUNCH_DONOR_OPTIONS_V1 =
			"time_stop_punch_donor_options_v1";
	/** ModStatusEffects#INTEGRATED_STAND (1.16 INTEGRATED_STAND: the holder's own attacks can hurt Stands). */
	public static final String FEATURE_INTEGRATED_STAND_V1 =
			"integrated_stand_v1";
	/** Ability#checkPerformerStun(Power): 1.16 checkRequirements' stunned-performer gate for plain abilities. */
	public static final String FEATURE_ABILITY_PERFORMER_STUN_V1 =
			"ability_performer_stun_v1";
	/** StandStaminaModifiers: add-on factors on any Stand user's max stamina and tick gain (1.16 D4C corpse mixins). */
	public static final String FEATURE_STAND_STAMINA_MODIFIERS_V1 =
			"stand_stamina_modifiers_v1";
	/**
	 * rotp.core.api.stand.StandDefaultRotationRules#register: an add-on's default rotation of a mob user's Stand (1.16
	 * Mobs with Powers' StandEntityMixin.defaultRotation).
	 */
	public static final String FEATURE_STAND_DEFAULT_ROTATION_RULES_V1 =
			"stand_default_rotation_rules_v1";
	/**
	 * The HUD's 1.16 heldReadyToFire green (slot fill, green frame of a selected slot): Ability#isHeldReadyToFire, and
	 * EntityActionAbility#isActionHeldReadyToFire (a button charge, or a windup that holds to fire, held at its end while
	 * the action is held), which an ability whose hold goes on in another phase once it can fire overrides.
	 */
	public static final String FEATURE_ABILITY_HELD_READY_TO_FIRE_V1 =
			"ability_held_ready_to_fire_v1";
	/**
	 * Modifiers of the Stand's running action, 1.16's StandEntityActionModifier (StandEntityTask.addModifierAction): a
	 * StandEffectInstance with isFromStandAction set attaches, as it starts, to the Stand's current action
	 * (EntityActionInstance#getPunchModifiers): on the server when it is added to StandPower#userStandEffects, on every
	 * client that gets it with the effect's add packet. StandEffectInstance#onModifiedActionTick is called on every tick of
	 * that action, on both sides, right after the action's own tick (and its perform start on its PERFORM's first tick),
	 * while the effect is not stopped, also in the tick where the action ended itself, which then reads the phase it ended
	 * in (1.16 StandEntityTask.tick). StandEffectInstance#onModifiedActionPhaseTransition(action, prevPhase, nextPhase) is
	 * called right after the action's own onSetPhase as it enters a phase with a length, and with nextPhase null as it runs
	 * out its last phase, not when it is stopped or replaced (1.16 StandEntityTask.phaseTransition, moveToPhase). 1.16
	 * hasModifierAction is getPunchModifiers() holding an effect of its type, canSetFollowUp that and the modifier
	 * ability's own checks.
	 */
	public static final String FEATURE_STAND_ACTION_MODIFIERS_V1 =
			"stand_action_modifiers_v1";
	/**
	 * Ability#getStaminaCost(Power): the stamina an ability takes as it performs, 1.16's Action.getStaminaCost, which a
	 * 1.16 Stand-bearing mob compared with its stamina before it picked an action; the core's abilities report 1.16's
	 * costs and the port's own (the grab, the grab throw, the charged heavy punch, the Bearing Shot) what a use of them
	 * takes, an add-on ability overrides it with its donor's. Without an override an ability reports the amount it last
	 * asked StandAbilityStamina#consume to take (its one-off cost, else its cost per tick), 0 before its first use.
	 */
	public static final String FEATURE_ABILITY_STAMINA_COST_V1 =
			"ability_stamina_cost_v1";
	/**
	 * Ability#getCooldownTechnical(Power): the technical part of an ability's cooldown, 1.16's Action.getCooldownTechnical,
	 * after which (+ 10 ticks) a 1.16 Stand-bearing mob picked its next action; 0 for a plain cooldown(n), the stop's
	 * ticks for a time stop, and the core's abilities that had a technical part in 1.16 report it.
	 */
	public static final String FEATURE_ABILITY_COOLDOWN_TECHNICAL_V1 =
			"ability_cooldown_technical_v1";
	/**
	 * EntityActionInstance#isHeldBackBySummonLock: false lets an action its Stand performs tick through the Stand's summon
	 * lock, as 1.16's StandAction (performed by its user's power) was never held back by it, while the lock stays in
	 * StandEntity#summonLockTicks (the summon fade-in, counting through a stun) and still holds back the Stand's next
	 * action; true by default (1.16's StandEntityAction, the Stand's task). The core's time stop returns false.
	 * EntityActionInstance#getTicksHeldInSummonLock: the ticks an action held back by the lock was held from its press
	 * meanwhile, which 1.16's power counted toward its hold maximum (the core's barrage adds them to its own ticks).
	 */
	public static final String FEATURE_ACTION_SUMMON_LOCK_HOOK_V1 =
			"action_summon_lock_hook_v1";
	/**
	 * EntityActionInstance#isHeldBackByStandStun: false lets an action its Stand performs tick through the Stand's stun, as
	 * 1.16 StandEntity.tick held back only a stunned Stand's task (1.16's StandEntityAction) and never a StandAction, which
	 * its user's power performed; by default it answers as isHeldBackBySummonLock, so an action that returns false there
	 * needs nothing more. Such an action is still refused at its press while its Stand is stunned and a held one ends at the
	 * first stunned tick of its hold (the held recheck), the stun 1.16's power checked for it; an action whose ability
	 * ignores performer stun is never held back by the stun.
	 */
	public static final String FEATURE_ACTION_STAND_STUN_HOOK_V1 =
			"action_stand_stun_hook_v1";
	/**
	 * The held-action rules of FEATURE_ENTITY_ACTION_HOOKS_V1 hold for every power, each power by its own held action, as
	 * 1.16's PowerBaseImpl kept one per power: a player's press of an ability that holds (EntityActionAbility#isHoldAction)
	 * waits in the input buffer while that ability's power holds an action (AbilityInput#getHeldAction); while that held
	 * action does not let others through, the power's abilities its performer does not take (a plain Ability, such as
	 * Hamon Protection) are refused without a message, and the HUD draws the power's other slots unavailable
	 * (Ability#isHeldBackByHeldAction). EntityActionInstance#heldAllowsOtherAbilities (1.16 heldAllowsOtherAction): by
	 * default isHoldTypeStandAction; true for the core's Blood Drain, Freeze, Zombie Devour and Pillar Man Absorption; a
	 * non-Stand add-on hold whose 1.16 action allowed others returns true.
	 */
	public static final String FEATURE_HELD_ACTION_RULES_PER_POWER_V1 =
			"held_action_rules_per_power_v1";
	/**
	 * The user's Stand-power action slot, as 1.16 kept one held action per power: every Stand-power action a user performs
	 * itself (EntityActionAbility#setOrBufferAction with the user as performer) lives in LivingComponentAction.StandPowerSlot,
	 * apart from the user's own slot, which keeps its non-Stand power's actions, so an action of one power never waits behind
	 * or ends one of the other. LivingComponentAction#getComponent(LivingEntity) and #getCurEntityAction(LivingEntity) still
	 * return the entity's own slot; #getComponent / #getExistingComponent / #getCurEntityAction(LivingEntity, PowerClass)
	 * return the slot an action of that power performed by that entity takes (a Stand entity has only its own slot). The
	 * user's two slots tick non-Stand first; the action sync packets carry the slot (LivingComponentAction#slotId,
	 * EntityActionInstance#actionSlot); an action that clears itself clears its own slot
	 * (LivingComponentAction#getComponentForSlot(performer, actionSlot())). Each power keeps its own input buffer
	 * (EntityActionInputState#inputBuffer(PowerClass)).
	 */
	public static final String FEATURE_STAND_POWER_ACTION_SLOT_V1 =
			"stand_power_action_slot_v1";
	/**
	 * A port of a 1.16 StandAction, which its user's Stand power held and performed rather than its Stand's task, runs in
	 * the user's Stand-power slot with its Stand out or not (EntityActionAbility#performsInUsersStandPowerSlot: false by
	 * default, true for the time stops): it goes off at once while the Stand runs a task (a held hold-type task's hold
	 * still ends), and the Stand's own slot keeps only its tasks. EntityActionInstance#getPerformer gives the user's
	 * summoned Stand while it is out (1.16 StandAction.getPerformer), so the press check and the held recheck meet the
	 * Stand's stun; the action's performer field stays the slot's entity (its sync, its own-slot clear). A press the Stand
	 * performs waits in the input buffer behind such an action its user holds while it lets none through (owner decision
	 * N2). The Stand takes a pose from such an action only if EntityActionInstance#posesItsStand says so (the time stop's
	 * windup and perform, 1.16 StandEntity.getCurPose); LivingComponentAction#getPoseComponent picks the slot an entity's
	 * pose comes from. A port that still runs on its Stand keeps FEATURE_ACTION_SUMMON_LOCK_HOOK_V1 and
	 * FEATURE_ACTION_STAND_STUN_HOOK_V1. Builds on FEATURE_STAND_POWER_ACTION_SLOT_V1.
	 */
	public static final String FEATURE_STAND_ACTION_PORT_SLOT_V1 =
			"stand_action_port_slot_v1";
	/**
	 * 1.16's continuous player action gate: while a player's slot holds a port of one of 1.16's 13 IPlayerAction attacks
	 * (EntityActionInstance#isPlayerAction, true for the core's Hamon, Pillar Man, Vampirism and Zombie ports), each of its
	 * abilities that cannot be used during it (Ability#canBeUsedDuringPlayerAction(EntityActionInstance): true by default
	 * for a Stand ability, as 1.16's StandAction, false for any other, as 1.16's Action) is refused without a message and
	 * drawn unavailable, as 1.16 Action.checkConditions refused it; a press the player action's own slot holds back waits
	 * in the input buffer instead (owner decision N2). A hold of such an ability that runs as another action of its user
	 * starts one ends on its next held tick (EntityActionAbility#checkHeldActionConditions, NEGATIVE), as 1.16's power
	 * re-ran checkConditions on every held tick. Mobs are not gated (1.16 kept the action in PlayerUtilCap). An add-on
	 * Stand action that opted out in 1.16 returns false (Kraft Work's Lock Target and Place Projectile, Stone Free's
	 * strings); an add-on port of an IPlayerAction (Ultimate Lifeform's, King Crimson's time skip) returns true from
	 * isPlayerAction in the phases its 1.16 continuous action ran in (from the perform that set it, not in a held charge
	 * before it).
	 */
	public static final String FEATURE_PLAYER_ACTION_GATE_V1 =
			"player_action_gate_v1";
	/**
	 * EntityActionInstance#updateStandOffset(StandEntity): asked on both sides by the Stand's position update right before
	 * the Stand is put at its offset from its user, on every tick it follows its user and is not stunned, its summon lock
	 * included, as 1.16 StandEntity.updatePosition asked the task for its offset (getOffsetFromUser). An action that keeps
	 * its Stand at front3dOffset of a target or of its user's look refreshes it there
	 * (StandEntityBarrageAbility#refreshFrontOffset, which works on the server only and sends the offset), so the Stand
	 * follows them in the same tick; the core's light and heavy attacks, finishers, Silver Chariot's sweep and barrages
	 * do, and Crazy Diamond's heal and revert place their Stand by their target on each side. A refresh from actionTick
	 * lands a tick later.
	 */
	public static final String FEATURE_ACTION_STAND_OFFSET_HOOK_V1 =
			"action_stand_offset_hook_v1";
	/**
	 * rotp.core.api.power.AbilityRefusals#register / #unregister and AbilityRefusal: an add-on refuses an ability in the
	 * core's condition check, on both sides (the HUD, the press on the client and the server, the held recheck and the fire
	 * of a released hold), with its own message, after the silent refusal by the power's held action and before every
	 * check of the ability itself, as a 1.16 add-on refused an action at the head of its checkConditions (Gold Experience
	 * Requiem's Disabler). Only an ability that was a 1.16 action is asked (Ability#endsOtherHoldOnPress), never the manual
	 * control key or the grab release.
	 */
	public static final String FEATURE_ABILITY_CONDITION_REFUSALS_V1 =
			"ability_condition_refusals_v1";
	/**
	 * StandOffsetFromUser#noLerp: an add-on Stand's clients put it at a new offset from its user at once instead of gliding
	 * there over StandOffsetFromUser#LERP_TIME ticks, as 1.16 StandEntity.doOffsetLerp false (set in the Stand's
	 * constructor; the Scary Monsters donor's Stand). Chained on the StandOffsetFromUser the Stand's constructor builds,
	 * which both sides run; StandOffsetFromUser#lerps reads it. The server never lerps.
	 */
	public static final String FEATURE_STAND_OFFSET_NO_LERP_V1 =
			"stand_offset_no_lerp_v1";
	/**
	 * The fatigue of the no-cooldown mode (rotp.core.api.stand.StandAbilityFatigue): repeating an ability before the
	 * cooldown it skipped would have run out costs extra stamina, derived from its normal cooldown. Ability#practicalSkill
	 * flags a small practical skill (a gentler start), Ability#fatigueCooldown or an override of
	 * Ability#getFatigueCooldown sets the cooldown its fatigue is derived from; StandAbilityFatigue#chargeRepeat and
	 * #addFatigue serve an ability whose cooldown comes when its effect ends, #withoutFatigue a cooldown shared with
	 * another ability, #enterUse marks ability code the core does not run itself (an entity carrying a skill on) so that
	 * the cooldowns it sets on other abilities are locks, not uses. The server's config standAbilityFatigueOverrides
	 * hand-sets tiers and practical skills by Stand id and ability name.
	 */
	public static final String FEATURE_STAND_ABILITY_FATIGUE_V1 =
			"stand_ability_fatigue_v1";
	/**
	 * rotp.core.api.time.DailyClock: the day count of daily hooks, which an accelerated span (a level's TIME rate
	 * above 1, gaps under DailyClock#SPAN_GAP_TICKS included) holds on the day it began, so it counts as one day change.
	 */
	public static final String FEATURE_DAILY_CLOCK_V1 =
			"daily_clock_v1";
	/**
	 * rotp.core.api.stand.StandNullificationEvent: a press that returns other users' running Stand abilities to zero
	 * (Gold Experience Requiem's Disabler), with its phases Time and Others, its range and owner checks, the core's
	 * answers, StandEffectInstance#endsOnNullification and the entity type tag jojo_ripples:nullification_exempt.
	 */
	public static final String FEATURE_STAND_NULLIFICATION_V1 =
			"stand_nullification_v1";

	/**
	 * The world-history service (rotp.core.api.history.WorldHistory): sessions that remember the world from a mark on
	 * and put it back. A whole-world session rewinds blocks, block entities, entities, players, chunk and level
	 * attachments, day time, weather and world saved data, through WholeWorldSession#prepareRewind at
	 * WorldHistory#runAtSafePoint; RewindRequest#untouched names who is left as he is, and RewindTransaction#request
	 * whom a rule of TimeImmunities leaves out besides; a HistoryParticipant carries an
	 * add-on's own state over; WorldRewindEvent and HistorySessionClosedEvent tell the rest. A ranged mark session
	 * journals the blocks of a square of chunks, whatever changes them (RangedMarkSession#changedBlocks,
	 * #changedBlockEntities, #prepareRestore). SilentBlocks puts a block back without its reactions, so nothing drops,
	 * for an add-on that restores by its own rules. WorldHistory#barrier closes the whole-world sessions at a point no
	 * rewind may cross.
	 */
	public static final String FEATURE_WORLD_HISTORY_V1 =
			"world_history_v1";

	/**
	 * Single records of the world (rotp.core.api.history.WorldCopies): a block with everything in it (BlockCopy) or a being
	 * (EntityCopy) taken and put back, those of other mods included, also where their own saved data is not enough
	 * (CopyWay); blocks go back in one step with its inverse (WorldCopies#prepareBlocks, BlockRestore).
	 * RangedMarkSession#changedCopies gives a mark's changed blocks as such records. WorldCopies#nameShownItems names saved
	 * data that only shows items, so that nobody is given one. WorldHistory#watchItems tells an account which items go
	 * from whom to whom, for whoever puts only some of them back (ItemWatch, ItemForm), and #tellWritten which places
	 * an add-on has filled again by a write of its own.
	 */
	public static final String FEATURE_WORLD_COPIES_V1 =
			"world_copies_v1";

	/** Read-only time field queries, active boundaries and executed step counts in rotp.core.api.time.TimeFields. */
	public static final String FEATURE_TIME_FIELDS_V1 = "time_fields_v1";
	public static final String FEATURE_STILL_TIME_FLOW_V1 = "still_time_flow_v1";

	/**
	 * rotp.core.api.phantom: a recorded moment (PhantomMoment, its ticks written by PacketBytes) shown to one player as a
	 * phantom in a registered look shortly before it comes again (PhantomMoments#show), at most 8 at once on a client;
	 * PhantomMoments#GOLD is the gold of a fated moment. A moment shown under an id and a source is taken back from its
	 * viewer when it will not come after all (PhantomMoments#withdraw by id, #withdrawAll by source).
	 */
	public static final String FEATURE_PHANTOM_MOMENTS_V1 =
			"phantom_moments_v1";

	/**
	 * The world-history service's checkpoint chain (rotp.core.api.history.WorldHistory#openChain, ChainRequest,
	 * ChainSession): a whole-world mark every step, so that an ability can put the world back a fixed time with no mark
	 * set beforehand; the checkpoint a rewind lands on is handed over as a whole-world session. Also the range that is
	 * recorded as well as rewound: under WholeWorldRequest.Range.NEAR_PLAYERS a chunk first seen after the mark goes
	 * back to its state at first sight. And the range of one square of chunks with the players who were in it
	 * (WholeWorldRequest.Range.SQUARE, WholeWorldSession#playersReached), which leaves the rest of the world alone.
	 */
	public static final String FEATURE_HISTORY_CHAIN_V1 =
			"history_chain_v1";

	/**
	 * Places that are remembered and written back (rotp.core.api.history.AreaHistory): #note saves a cylinder of blocks
	 * with who lives there (AreaShape, AreaLabel), #planNote says what writing it back would change and leave now
	 * (AreaPlan, AreaCounts, AreaRules), AreaPlan#write does it in one tick at the safe point, wholly or not at all, and
	 * #planUndo undoes such a write later. A write interrupted by a crash is finished at the next start. #remember keeps the
	 * last seconds of the places near somebody, and #planMoment takes such a place back to one of them; #turnedInto tells it
	 * who became whom, and StandEffectInstance#targetMadeOf what a being was made of. #hold lets an ability say whether its
	 * writes stand when somebody else rewinds (AreaHold), and AreaRules#rewinder who a write is by.
	 * SilentBlocks#listen tells an add-on with a block journal of its own about writes the game does not announce.
	 */
	public static final String FEATURE_AREA_HISTORY_V1 =
			"area_history_v1";

	/**
	 * The fate ledger (rotp.core.api.fate.FateLedger): from a landing on, what befell creatures and players is recorded
	 * as change nodes with their causes (LedgerRecording), and after a rewind to that landing each node comes due at its
	 * offset (FateLedger#apply, LedgerSession) while everybody acts freely. Qualitative nodes force their result,
	 * quantitative ones move an amount in the recorded direction only. An add-on adds node kinds of its own
	 * (registerNodeKind, node), settles a set of nodes itself (Ledger#builder), gives a cause its picture
	 * (registerCauseVisual), and tells after a rewind of its own what has not happened (takeBack). A fated death is dealt
	 * by the damage type jojo_ripples:fate (FateLedger#isFate).
	 */
	public static final String FEATURE_FATE_LEDGER_V1 =
			"fate_ledger_v1";

	/** Anchored player flight, its client hand-off and declared landing chunk demand. */
	public static final String FEATURE_PLAYER_FLIGHT_TRANSIT_V1 = "player_flight_transit_v1";

	/**
	 * Shared sinner quotas, item progress and kill dispatch in {@link rotp.core.api.sinner.SinnerQuotas},
	 * {@link rotp.core.api.sinner.SinnerSoulLedger} and {@link rotp.core.api.sinner.SinnerVessels}.
	 */
	public static final String FEATURE_SINNER_SOULS_V1 = "sinner_souls_v1";

	/**
	 * Friend and foe of creatures that belong to someone (rotp.core.api.creature.CreatureBonds, Bond, BondProvider,
	 * Relation, Stance, OwnerCombatMemory): an add-on registers a bond provider for its creatures, which then never pick
	 * or hurt their owner, his Stand, his other creatures or the players he may not harm, and are allied to them.
	 */
	public static final String FEATURE_CREATURE_BONDS_V1 =
			"creature_bonds_v1";

	/**
	 * Creature orders (rotp.core.api.creature.CreatureOrders, CommanderProfile, CreatureOrderType, CoreOrders,
	 * OrderBehaviour): a profile says who may order which creatures with which orders and numbers; the core's orders
	 * (follow, stay, go_to, attack, guard, stance, recall, clear, disguise) and an add-on's own run on any creature.
	 */
	public static final String FEATURE_CREATURE_ORDERS_V1 =
			"creature_orders_v1";

	/**
	 * One controller per slot of a mob (rotp.core.api.creature.MobControl, ControlHandle, Move/Look/TargetDirective,
	 * StandCombatControl): requests by band, the strongest winning, run through core goals at priority -1 and the
	 * brain's memories, so that no two pieces of code drive the same mob.
	 */
	public static final String FEATURE_MOB_CONTROL_V1 =
			"mob_control_v1";

	/**
	 * The shared Disguise order (rotp.core.api.creature.CreatureDisguise, CoreOrders#DISGUISE): a creature smaller than
	 * medium hides in a block or a non-living entity until a foe comes within a block, its owner reveals it, or its time
	 * runs out.
	 */
	public static final String FEATURE_CREATURE_DISGUISE_V1 =
			"creature_disguise_v1";

	/**
	 * The owner's view of his creatures (rotp.core.api.creature.CreatureOutlines): a theme colour per bond source; the
	 * core draws such a creature's outline through walls for its owner, and its icon over its hiding place.
	 */
	public static final String FEATURE_CREATURE_OUTLINES_V1 =
			"creature_outlines_v1";

	/**
	 * The follower panels and squads (rotp.core.api.creature.CreaturePanels, FollowerSettings, FollowerRow,
	 * CreatureBackpacks, CreatureSquads, CreatureOutlines#markFor): a Stand whose users command creatures gets the Followers
	 * page (CreaturePanels#registerCommandingStand); a profile may give its creatures a page of their own
	 * (CommanderProfile.Builder#creaturePage), an opener and a backpack; an add-on lists its stored followers.
	 */
	public static final String FEATURE_CREATURE_PANELS_V1 =
			"creature_panels_v1";

	/**
	 * A life-giving Stand's tier (rotp.core.api.creature.LifeformTier, LifeformReflection#registerReflector,
	 * Bond#defenceRadius, CommanderProfile.Builder#recallTeleport): how many of its lifeforms count, their leash, cost,
	 * life, defence and orders, and how hits on them go back, registered per Stand (Requiem's).
	 */
	public static final String FEATURE_LIFEFORM_TIERS_V1 =
			"lifeform_tiers_v1";

	/**
	 * MobStandAI exposes a use policy (setUse), a Stand-only combat policy (setCombat), and a target supplier (setTargetSupplier).
	 * Its think returns {@code DENIED} when use is denied and {@code PRESS} when it may proceed.
	 */
	public static final String FEATURE_MOB_STAND_AI_V1 =
			"mob_stand_ai_v1";

	/** MobStandAI#setTargetOverride can suppress fallback to the mob's native target. */
	public static final String FEATURE_MOB_STAND_AI_TARGET_OVERRIDE_V1 =
			"mob_stand_ai_target_override_v1";

	/**
	 * MobStandAI#maySummon and #canUseStand judge a mob's summon as a player's summon key is judged (its power, the
	 * StandSummonCommandBlockers, a stun), and its think answers {@code HELD} while the mob cannot use its Stand.
	 */
	public static final String FEATURE_MOB_STAND_AI_SUMMON_GATE_V1 =
			"mob_stand_ai_summon_gate_v1";

	/**
	 * The Stands of a Stand-only mob (MobStandAI STAND_ONLY) aim on their own at its Stand AI's target, face it and act
	 * toward it from the mob (StandEntity#isAimedByMobAI), and strike only what MobStandAI#mayStandStrike allows.
	 */
	public static final String FEATURE_MOB_STAND_AI_STAND_ONLY_AIM_V1 =
			"mob_stand_ai_stand_only_aim_v1";

	/** An add-on's own server-tunable Stand numbers on the settings screen (StandSpecials#register). */
	public static final String FEATURE_STAND_SPECIALS_ADDON_V1 =
			"stand_specials_addon_v1";

	/** One set of boss-like entities (rotp.core.api.entity.BossLikeEntities) for every exclusion that needs it. */
	public static final String FEATURE_BOSS_LIKE_ENTITIES_V1 =
			"boss_like_entities_v1";

	/**
	 * Per-Stand growth kept on the user (rotp.core.api.stand.StandProgression): a read-only peek, the "up, never down"
	 * raise, and a clone of a player with no Stand on hand keeps it unless a death takes Stands (keepStandOnDeath off).
	 */
	public static final String FEATURE_STAND_PROGRESSION_V1 =
			"stand_progression_v1";

	/**
	 * Extra Stand slots on a mob, opt-in per entity by an add-on (rotp.core.api.stand.StandSlots): Stand powers whose user is
	 * the host, one progression and one Stand identity per host, a Stand entity per slot in alternating lanes, a mob's press
	 * per slot. Players never have them (v1).
	 */
	public static final String FEATURE_STAND_SLOTS_V1 =
			"stand_slots_v1";

	/**
	 * What breaks a held charge, and the first press of a double press, by a heavy hit or a push
	 * ({@link rotp.core.powersystem.ability.EntityActionAbility#setWindupBreak},
	 * {@link rotp.core.powersystem.ability.EntityActionAbility#addPendingPressBreak},
	 * {@link rotp.core.impl.stands.theworld.TimeStopAbility#STRONG_PUSH_WINDUP_BREAK}).
	 */
	public static final String FEATURE_WINDUP_BREAK_V1 =
			"windup_break_v1";

	/** {@link rotp.core.api.healing.GoldExperienceLivingHealExtensions} */
	public static final String FEATURE_GOLD_EXPERIENCE_LIVING_HEAL_V1 =
			"gold_experience_living_heal_v1";

	/** {@link rotp.core.api.entity.LivingRevivalBlockers} */
	public static final String FEATURE_LIVING_REVIVAL_BLOCKERS_V1 =
			"living_revival_blockers_v1";

	/** {@link rotp.core.api.overwrite.OverwriteProviders} */
	public static final String FEATURE_OVERWRITE_PROVIDERS_V1 =
			"overwrite_providers_v1";

	/** {@link rotp.core.api.stand.MeleeReachProfile}, {@link rotp.core.api.stand.StandMeleeReachQuery} */
	public static final String FEATURE_MELEE_REACH_PROFILES_V1 =
			"melee_reach_profiles_v1";

	/** {@link rotp.core.api.power.AbilityIconCanvas}, {@code Ability#drawAbilityIcon} */
	public static final String FEATURE_ABILITY_ICON_CANVAS_V1 =
			"ability_icon_canvas_v1";

	/** {@code rotp.core.api.client.StandSkinViews} */
	public static final String FEATURE_STAND_SKIN_VIEWS_V1 =
			"stand_skin_views_v1";

	/** {@link rotp.core.api.world.DimensionNames} */
	public static final String FEATURE_DIMENSION_NAMES_V1 =
			"dimension_names_v1";

	/** {@link rotp.core.api.creature.CreatureWornSlots} */
	public static final String FEATURE_CREATURE_WORN_SLOTS_V1 =
			"creature_worn_slots_v1";

	/** {@code rotp.core.api.client.AddonSettingsPages} */
	public static final String FEATURE_ADDON_SETTINGS_PAGES_V1 =
			"addon_settings_pages_v1";

	/** {@link rotp.core.api.world.StructureSpreadSettings} */
	public static final String FEATURE_STRUCTURE_SPREAD_SETTINGS_V1 =
			"structure_spread_settings_v1";

	/** {@link rotp.core.api.loot.LootChanceSettings} */
	public static final String FEATURE_LOOT_CHANCE_SETTINGS_V1 =
			"loot_chance_settings_v1";

	/** {@link rotp.core.api.stand.StandWeaponProfiles} */
	public static final String FEATURE_STAND_WEAPON_PROFILES_V1 =
			"stand_weapon_profiles_v1";

	/** {@link rotp.core.api.stand.SaintCorpseHolders} */
	public static final String FEATURE_SAINT_CORPSE_HOLDERS_V1 =
			"saint_corpse_holders_v1";

	/** {@link rotp.core.api.power.OutsideForces} */
	public static final String FEATURE_OUTSIDE_FORCES_V1 =
			"outside_forces_v1";

	/** {@link rotp.core.api.control.LiquidWalkingProviders} */
	public static final String FEATURE_LIQUID_WALKING_PROVIDERS_V1 =
			"liquid_walking_providers_v1";

	public static final Set<String> FEATURES = Set.of(
			FEATURE_ABILITY_RESOURCE_NAMESPACE_V1,
			FEATURE_STAND_VISUAL_CONTEXT_V1,
			FEATURE_STAND_POWER_TRANSITIONS_V1,
			FEATURE_STAND_POWER_TRANSITIONS_V2,
			FEATURE_STAND_POWER_TRANSITIONS_V3,
			FEATURE_STAND_RANDOM_WEIGHTS_V1,
			FEATURE_STAND_ARROW_POOL_OVERRIDES_V1,
			FEATURE_TIME_STOP_LIFECYCLE_V1,
			FEATURE_TIME_STOP_OVERTIME_V1,
			FEATURE_TEMPORAL_SUSPENSION_V1,
			FEATURE_TIME_STOP_AWARENESS_PROVIDERS_V1,
			FEATURE_ADDON_POST_EFFECT_LIFECYCLE_V1,
			FEATURE_SCOPED_PLAYER_MODEL_VISIBILITY_V1,
			FEATURE_PLAYER_BASE_MODEL_VISIBILITY_POLICIES_V1,
			FEATURE_SCOPED_PLAYER_MODEL_POSE_V1,
			FEATURE_SCOPED_HUMANOID_ARMOR_VISIBILITY_V1,
			FEATURE_HUMANOID_MODEL_POST_SETUP_V1,
			FEATURE_FIRST_PERSON_POST_ARM_LAYERS_V1,
			FEATURE_ADDON_PLAYER_ANIMATIONS_V1,
			FEATURE_ADDON_STAND_ANIMATIONS_V1,
			FEATURE_STAND_SKIN_OVERRIDES_V1,
			FEATURE_DIRECTIONAL_GRAVITY_V1,
			FEATURE_DIRECTIONAL_GRAVITY_V2,
			FEATURE_STAND_MOVESET_EXTENSIONS_V1,
			FEATURE_STAND_MOVESET_REPLACEMENTS_V1,
			FEATURE_PLAYER_POWER_MOVESET_EXTENSIONS_V1,
			FEATURE_PLAYER_POWER_MOVESET_REPLACEMENTS_V1,
			FEATURE_PLAYER_POWER_MOVESET_GROUP_BINDINGS_V1,
			FEATURE_BLOCK_SIGNAL_SUPPRESSORS_V1,
			FEATURE_ENTITY_SOFT_LANDING_PROVIDERS_V1,
			FEATURE_TYPED_POWER_DATA_SYNC_V1,
			FEATURE_STAND_DAMAGE_AUTHORIZERS_V1,
			FEATURE_STAND_LEAP_UNLOCK_PROVIDERS_V1,
			FEATURE_STAND_VIRUS_MOB_GIVERS_V1,
			FEATURE_AUTOMATED_STAND_GRANT_VETOES_V1,
			FEATURE_STAND_UNIQUENESS_V1,
			FEATURE_STONE_MASK_EXTENSIONS_V1,
			FEATURE_PLAYER_POWER_TEMPORARY_TRANSITIONS_V1,
			FEATURE_PLAYER_POWER_TEMPORARY_TRANSITIONS_V2,
			FEATURE_PLAYER_POWER_DELEGATION_PROVIDERS_V1,
			FEATURE_CONTEXTUAL_VILLAGER_TRADES_V1,
			FEATURE_HUNGRY_ZOMBIE_POSE_PROVIDERS_V1,
			FEATURE_ITEM_USE_PARTICLE_PROVIDER_V1,
			FEATURE_ITEM_HAND_FREE_PREDICATES_V1,
			FEATURE_STAND_HELD_ITEM_LOCKS_V1,
			FEATURE_STAND_SUMMON_COMMAND_BLOCKERS_V1,
			FEATURE_SERVER_HELD_INPUT_CONTROL_V1,
			FEATURE_PLAYER_POWER_TYPE_POLICIES_V1,
			FEATURE_EXPLICIT_POWER_SKILL_UNLOCKS_V1,
			FEATURE_TIME_STOP_REFUND_POLICY_V1,
			FEATURE_TIME_STOP_ENTITY_MOVEMENT_AUTHORIZERS_V1,
			FEATURE_OBSERVER_WORLD_RENDER_POLICIES_V1,
			FEATURE_CONTROLLED_ENTITY_COMBAT_LEASES_V1,
			FEATURE_CONTROLLED_MOB_BEHAVIOR_LEASES_V1,
			FEATURE_CLIENT_ENTITY_CONTROLLER_PICK_SOURCE_V1,
			FEATURE_CLIENT_ENTITY_CONTROLLER_LOCAL_CAMERA_V1,
			FEATURE_CARRIED_PASSENGER_ACTION_HOOKS_V1,
			FEATURE_SOUL_RESOLVE_ELIGIBILITY_PROVIDERS_V1,
			FEATURE_SOUL_ASCENSION_SUPPRESSION_V1,
			FEATURE_SOUL_DESCENT_V1,
			FEATURE_ABILITY_SELECTION_VISUAL_POLICIES_V1,
			FEATURE_ABILITY_HOTBAR_VISIBILITY_V1,
			FEATURE_CREEPER_FUSE_SUPPRESSION_PROVIDERS_V1,
			FEATURE_LIVING_BASE_MODEL_TINT_PROVIDERS_V1,
			FEATURE_ITEM_MATERIAL_TINT_POLICIES_V1,
			FEATURE_LIVING_ENTITY_RENDER_LAYER_EXTENSIONS_V1,
			FEATURE_ENTITY_POST_RENDER_EXTENSIONS_V1,
			FEATURE_CLIENT_REGIONAL_TIME_DILATION_POLICIES_V1,
			FEATURE_ENTITY_MASK_POST_EFFECT_V1,
			FEATURE_BLOCK_RANDOM_TICK_SUPPRESSION_PROVIDERS_V1,
			FEATURE_LIVING_SWING_DURATION_MODIFIERS_V1,
			FEATURE_PLAYER_ARM_POSE_PROVIDERS_V1,
			FEATURE_FIRST_PERSON_STAND_RENDER_POLICIES_V1,
			FEATURE_STAND_MATERIAL_TINT_POLICIES_V1,
			FEATURE_LIVING_ENTITY_MATERIAL_TINT_POLICIES_V1,
			FEATURE_CLIENT_SKY_PRESENTATION_PROVIDERS_V1,
			FEATURE_CLIENT_SKY_RENDERERS_V1,
			FEATURE_CLIENT_STAR_FIELDS_V1,
			FEATURE_CLIENT_SKY_MOTION_V1,
			FEATURE_CLIENT_SKY_BODIES_V1,
			FEATURE_TIME_STOP_ABILITY_TUNING_V1,
			FEATURE_STAND_ATTACKER_RESOLVE_TIERS_V1,
			FEATURE_ENTITY_ACTION_HOOKS_V1,
			FEATURE_STAND_USER_GUARD_V1,
			FEATURE_TIME_STOP_PUNCH_TUNING_V1,
			FEATURE_TIME_STOP_BLINK_TARGET_POS_V1,
			FEATURE_TIME_STOP_TICKS_MODIFIERS_V1,
			FEATURE_TIME_STOP_HELD_WALK_SPEED_V1,
			FEATURE_ABILITY_REQUIRED_RESOLVE_LEVEL_V1,
			FEATURE_ABILITY_SHOUTS_V1,
			FEATURE_TIME_STOP_PUNCH_DONOR_OPTIONS_V1,
			FEATURE_INTEGRATED_STAND_V1,
			FEATURE_ABILITY_PERFORMER_STUN_V1,
			FEATURE_STAND_STAMINA_MODIFIERS_V1,
			FEATURE_STAND_DEFAULT_ROTATION_RULES_V1,
			FEATURE_ABILITY_HELD_READY_TO_FIRE_V1,
			FEATURE_STAND_ACTION_MODIFIERS_V1,
			FEATURE_ABILITY_STAMINA_COST_V1,
			FEATURE_ABILITY_COOLDOWN_TECHNICAL_V1,
			FEATURE_ACTION_SUMMON_LOCK_HOOK_V1,
			FEATURE_ACTION_STAND_STUN_HOOK_V1,
			FEATURE_HELD_ACTION_RULES_PER_POWER_V1,
			FEATURE_STAND_POWER_ACTION_SLOT_V1,
			FEATURE_STAND_ACTION_PORT_SLOT_V1,
			FEATURE_PLAYER_ACTION_GATE_V1,
			FEATURE_ACTION_STAND_OFFSET_HOOK_V1,
			FEATURE_ABILITY_CONDITION_REFUSALS_V1,
			FEATURE_STAND_OFFSET_NO_LERP_V1,
			FEATURE_STAND_ABILITY_FATIGUE_V1,
			FEATURE_DAILY_CLOCK_V1,
			FEATURE_STAND_NULLIFICATION_V1,
			FEATURE_WORLD_HISTORY_V1,
			FEATURE_WORLD_COPIES_V1,
			FEATURE_TIME_FIELDS_V1,
			FEATURE_STILL_TIME_FLOW_V1,
			FEATURE_PHANTOM_MOMENTS_V1,
			FEATURE_HISTORY_CHAIN_V1,
			FEATURE_AREA_HISTORY_V1,
			FEATURE_FATE_LEDGER_V1,
			FEATURE_PLAYER_FLIGHT_TRANSIT_V1,
			FEATURE_CREATURE_BONDS_V1,
			FEATURE_SINNER_SOULS_V1,
			FEATURE_CREATURE_ORDERS_V1,
			FEATURE_MOB_CONTROL_V1,
			FEATURE_CREATURE_DISGUISE_V1,
			FEATURE_CREATURE_OUTLINES_V1,
			FEATURE_CREATURE_PANELS_V1,
			FEATURE_LIFEFORM_TIERS_V1,
			FEATURE_MOB_STAND_AI_V1,
			FEATURE_MOB_STAND_AI_TARGET_OVERRIDE_V1,
			FEATURE_MOB_STAND_AI_SUMMON_GATE_V1,
			FEATURE_MOB_STAND_AI_STAND_ONLY_AIM_V1,
			FEATURE_STAND_SPECIALS_ADDON_V1,
			FEATURE_BOSS_LIKE_ENTITIES_V1,
			FEATURE_STAND_PROGRESSION_V1,
			FEATURE_STAND_SLOTS_V1,
			FEATURE_WINDUP_BREAK_V1,
			FEATURE_GOLD_EXPERIENCE_LIVING_HEAL_V1,
			FEATURE_OVERWRITE_PROVIDERS_V1,
			FEATURE_LIVING_REVIVAL_BLOCKERS_V1,
			FEATURE_MELEE_REACH_PROFILES_V1,
			FEATURE_ABILITY_ICON_CANVAS_V1,
			FEATURE_STAND_SKIN_VIEWS_V1,
			FEATURE_DIMENSION_NAMES_V1,
			FEATURE_CREATURE_WORN_SLOTS_V1,
			FEATURE_ADDON_SETTINGS_PAGES_V1,
			FEATURE_STRUCTURE_SPREAD_SETTINGS_V1,
			FEATURE_LOOT_CHANCE_SETTINGS_V1,
			FEATURE_STAND_WEAPON_PROFILES_V1,
			FEATURE_SAINT_CORPSE_HOLDERS_V1,
			FEATURE_OUTSIDE_FORCES_V1,
			FEATURE_LIQUID_WALKING_PROVIDERS_V1);

	private RotpAddonApi() {}

	public static boolean supportsAbi(int abiVersion) {
		return abiVersion == ABI_VERSION;
	}

	public static boolean supportsFeature(String feature) {
		return FEATURES.contains(feature);
	}
}
