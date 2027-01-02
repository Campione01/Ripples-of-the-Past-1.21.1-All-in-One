package rotp.core.api;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;

/**
 * A feature an add-on requires must stand for API that exists: an add-on built against it checks the
 * flag in its constructor instead of failing later with NoSuchMethodError on an older core.
 */
public final class AddonFeatureApiSurfaceSmokeTest {
	private AddonFeatureApiSurfaceSmokeTest() {}

	public static void main(String[] args) {
		run();
	}

	public static void run() {
		check(RotpAddonApi.supportsFeature(RotpAddonApi.FEATURE_CLIENT_SKY_MOTION_V1),
				"the client sky motion hook is not advertised");
		String skyMotions = "rotp.core.api.client.render.ClientSkyMotions";
		String provider = "rotp.core.api.client.render.ClientSkyMotionProvider";
		String motionOwner = "net.minecraft.resources.ResourceLocation";
		requirePublic(skyMotions, "register", motionOwner, provider);
		requirePublic(skyMotions, "register", motionOwner, int.class, provider);
		requirePublicStaticField(skyMotions, "MAX_TRAIL_DEGREES");
		requireOverridable("rotp.core.api.client.render.ClientSkyMotion", "cloudTimeOffsetTicks", float.class);
		requireOverridable("rotp.core.api.client.render.ClientSkyMotion", "starTrailDegrees", float.class);
		requirePublic(provider, "motion", "rotp.core.api.client.render.ClientSkyMotionQuery");

		check(RotpAddonApi.supportsFeature(RotpAddonApi.FEATURE_CLIENT_SKY_BODIES_V1),
				"the painters of the sun and the moon are not advertised");
		requirePublic("rotp.core.api.client.render.ClientSkyBodies", "register", motionOwner,
				"rotp.core.api.client.render.ClientSkyBodies$Painter");
		requirePublic("rotp.core.api.client.render.ClientRenderCompatibility", "shaderKeepsSun");

		check(RotpAddonApi.supportsFeature(RotpAddonApi.FEATURE_TIME_STOP_ABILITY_TUNING_V1),
				"time-stop ability tuning is not advertised");
		requirePublic("rotp.core.impl.stands.theworld.TimeStopBlinkAbility", "setBaseTimeStopStaminaCosts",
				float.class, float.class);
		requirePublic("rotp.core.impl.stands.theworld.TimeStopBlinkAbility", "setBlinkSound",
				"net.minecraft.core.Holder");
		requireOverridable("rotp.core.impl.stands.theworld.TimeStopAbility", "shortensChargeAtResolveFour",
				"rotp.core.powersystem.standpower.StandPower");
		requirePublic("rotp.core.subsystems.timestop.TimeStopLearning", "onBlinkPunchTimeSkip",
				"rotp.core.powersystem.standpower.StandPower", int.class);

		check(RotpAddonApi.supportsFeature(RotpAddonApi.FEATURE_STAND_ATTACKER_RESOLVE_TIERS_V1),
				"attacker Resolve tiers are not advertised");
		requirePublic("rotp.core.mechanics.resolve.ResolveCounter", "addAttackerResolveMultTier",
				"net.minecraft.resources.ResourceLocation", int.class);

		check(RotpAddonApi.supportsFeature(RotpAddonApi.FEATURE_ENTITY_ACTION_HOOKS_V1),
				"entity action hooks are not advertised");
		String entityAction = "rotp.core.powersystem.ability.EntityActionAbility";
		String instance = "rotp.core.powersystem.entityaction.EntityActionInstance";
		requirePublic(entityAction, "checkHeldActionConditions", instance, "rotp.core.powersystem.Power");
		requirePublic(entityAction, "canFireReleasedHold", instance);
		requirePublic(entityAction, "stopsOnHeavyAttack", instance);
		requirePublic(entityAction, "onHitByHeavyAttack", "net.minecraft.world.entity.Entity");
		requirePublic(entityAction, "setResetsAttackStrengthOnPerform");
		requireOverridable(entityAction, "setsCooldownAfterHold", instance);
		requirePublic(instance, "isCooldownTakenAfterHold");
		requireOverridable(instance, "refusesOwnAbilityPressedAgain");
		requireOverridable(instance, "isHoldTypeStandAction");
		requireOverridable(instance, "givesWayToOtherAbilities");
		requireOverridable("rotp.core.powersystem.ability.Ability", "endsOtherHoldOnPress");
		requireOverridable(entityAction, "isHoldAction");

		check(RotpAddonApi.supportsFeature(RotpAddonApi.FEATURE_STAND_USER_GUARD_V1),
				"the Stand's guard of its user is not advertised");
		String standEntity = "rotp.core.powersystem.standpower.entity.StandEntity";
		String noKnockback = "rotp.core.powersystem.standpower.entity.NoKnockbackOnBlocking";
		String living = "net.minecraft.world.entity.LivingEntity";
		requireOverridable(standEntity, "guardsHitsOnUser");
		requireOverridable(standEntity, "getDamageBlockMultiplier", instance);
		requirePublic(standEntity, "playStandBlockSound", "net.minecraft.world.damagesource.DamageSource");
		requirePublic(noKnockback, "setOneTickKbRes", living);
		requirePublic(noKnockback, "hasOneTickKbRes", living);
		requirePublic(noKnockback, "cancelHurtSound", living);

		check(RotpAddonApi.supportsFeature(RotpAddonApi.FEATURE_TIME_STOP_PUNCH_TUNING_V1),
				"TS punch tuning is not advertised");
		String tsPunch = "rotp.core.impl.stands.theworld.TheWorldTSPunchAbility";
		requirePublic(tsPunch, "setStaminaCost", float.class);
		requirePublic(tsPunch, "setTrainsTimeStop", boolean.class);

		check(RotpAddonApi.supportsFeature(RotpAddonApi.FEATURE_TIME_STOP_BLINK_TARGET_POS_V1),
				"the blink's entity target position hook is not advertised");
		requirePublic("rotp.core.impl.stands.theworld.TimeStopBlinkAbility", "setEntityTargetTeleportPos",
				java.util.function.BiFunction.class);
		requirePublic(tsPunch, "getStaminaCost");
		requirePublic(tsPunch, "trainsTimeStop");

		// Diego's 1.16 TS punch: its own clip, skip started from the blink reach
		check(RotpAddonApi.supportsFeature(RotpAddonApi.FEATURE_TIME_STOP_PUNCH_DONOR_OPTIONS_V1),
				"the TS punch donor options are not advertised");
		String standPower = "rotp.core.powersystem.standpower.StandPower";
		requirePublic(tsPunch, "setEntityAnim", String.class);
		requirePublic(tsPunch, "setSkipCappedByBlinkImpliedTicks", boolean.class);
		requirePublic(tsPunch, "skipCappedByBlinkImpliedTicks");
		requirePublic(tsPunch, "setTimeSkipSoundHeardByAll", boolean.class);
		requirePublic(tsPunch, "timeSkipSoundHeardByAll");
		requirePublic(tsPunch, "getAffordableTimeSkipTicks", standPower);
		requirePublic("rotp.core.impl.stands.theworld.TimeStopBlinkAbility", "getMaxImpliedTicks", standPower);

		check(RotpAddonApi.supportsFeature(RotpAddonApi.FEATURE_TIME_STOP_HELD_WALK_SPEED_V1),
				"the time stop's held walk speed is not advertised");
		String timeStop = "rotp.core.impl.stands.theworld.TimeStopAbility";
		requirePublic(timeStop, "setHeldWalkSpeed", float.class);
		requirePublic(timeStop, "getHeldWalkSpeed");

		String ability = "rotp.core.powersystem.ability.Ability";
		String power = "rotp.core.powersystem.Power";
		check(RotpAddonApi.supportsFeature(RotpAddonApi.FEATURE_ABILITY_REQUIRED_RESOLVE_LEVEL_V1),
				"the ability's required Resolve level is not advertised");
		requirePublic(ability, "getRequiredResolveLevel", power);

		check(RotpAddonApi.supportsFeature(RotpAddonApi.FEATURE_ABILITY_SHOUTS_V1),
				"the ability shout sneak rule is not advertised");
		requirePublic(ability, "sayShout", living, "net.minecraft.core.Holder");
		requirePublic(ability, "sayShoutOf", "rotp.core.powersystem.entityaction.type.EntityActionType", living,
				"net.minecraft.core.Holder");
		requirePublic(ability, "setPlaysVoiceLineOnSneak");
		requireOverridable(ability, "playsVoiceLineOnSneak");
		requirePublic(ability, "skipsShoutWhileSneaking", living);

		// R148 add-on APIs: Stone Free / Ticket to Ride read the effect, The Lock / HD / KC the stun gate
		check(RotpAddonApi.supportsFeature(RotpAddonApi.FEATURE_INTEGRATED_STAND_V1),
				"the integrated Stand effect is not advertised");
		requirePublicStaticField("rotp.core.init.ModStatusEffects", "INTEGRATED_STAND");
		check(RotpAddonApi.supportsFeature(RotpAddonApi.FEATURE_ABILITY_PERFORMER_STUN_V1),
				"the performer stun gate is not advertised");
		Method stun = find(ability, "checkPerformerStun", power);
		check(Modifier.isPublic(stun.getModifiers()) && Modifier.isStatic(stun.getModifiers()),
				ability + "#checkPerformerStun must stay public static");

		check(RotpAddonApi.supportsFeature(RotpAddonApi.FEATURE_STAND_DEFAULT_ROTATION_RULES_V1),
				"the Stand default rotation rules are not advertised");
		String rules = "rotp.core.api.stand.StandDefaultRotationRules";
		Method register = find(rules, "register", "net.minecraft.resources.ResourceLocation",
				"rotp.core.api.stand.StandDefaultRotationRule");
		check(Modifier.isPublic(register.getModifiers()) && Modifier.isStatic(register.getModifiers()),
				rules + "#register must stay public static");

		check(RotpAddonApi.supportsFeature(RotpAddonApi.FEATURE_ABILITY_CONDITION_REFUSALS_V1),
				"the ability condition refusals are not advertised");
		String refusals = "rotp.core.api.power.AbilityRefusals";
		for (Method method : new Method[] {
				find(refusals, "register", "net.minecraft.resources.ResourceLocation", "rotp.core.api.power.AbilityRefusal"),
				find(refusals, "unregister", "net.minecraft.resources.ResourceLocation") }) {
			check(Modifier.isPublic(method.getModifiers()) && Modifier.isStatic(method.getModifiers()),
					refusals + "#" + method.getName() + " must stay public static");
		}
		requirePublic("rotp.core.api.power.AbilityRefusal", "refuse", ability, power, living);

		check(RotpAddonApi.supportsFeature(RotpAddonApi.FEATURE_STAND_OFFSET_NO_LERP_V1),
				"the Stand offset no-lerp switch is not advertised");
		String standOffset = "rotp.core.powersystem.standpower.entity.StandOffsetFromUser";
		check(find(standOffset, "noLerp").getReturnType().getName().equals(standOffset),
				standOffset + "#noLerp must stay chainable on the offset it switches");
		requirePublic(standOffset, "noLerp");
		requirePublic(standOffset, "lerps");

		check(RotpAddonApi.supportsFeature(RotpAddonApi.FEATURE_STAND_ABILITY_FATIGUE_V1),
				"the no-cooldown mode's fatigue is not advertised");
		String abilityClass = "rotp.core.powersystem.ability.Ability";
		String powerClass = "rotp.core.powersystem.Power";
		String standPowerClass = "rotp.core.powersystem.standpower.StandPower";
		String fatigue = "rotp.core.api.stand.StandAbilityFatigue";
		requirePublic(abilityClass, "practicalSkill");
		requirePublic(abilityClass, "fatigueCooldown", int.class);
		requirePublic(abilityClass, "getNormalCooldown", powerClass, int.class);
		requireOverridable(abilityClass, "isPracticalSkill", powerClass);
		requireOverridable(abilityClass, "getFatigueCooldown", powerClass, int.class);
		requirePublic(fatigue, "applies", standPowerClass);
		requirePublic(fatigue, "recordUse", standPowerClass, abilityClass, int.class);
		requirePublic(fatigue, "recordUse", standPowerClass, String.class, int.class);
		requirePublic(fatigue, "chargeRepeat", standPowerClass, abilityClass, boolean.class);
		requirePublic(fatigue, "chargeRepeat", standPowerClass, abilityClass);
		requirePublic(fatigue, "addFatigue", standPowerClass, abilityClass, int.class);
		requirePublic(fatigue, "withoutFatigue", Runnable.class);
		requirePublic(fatigue, "regenKeptDuringUse", standPowerClass);
		requirePublic(fatigue, "getFatigueTicks", standPowerClass, String.class);
		requirePublic(fatigue, "getRepeats", standPowerClass, String.class);
		requirePublicStaticField(fatigue, "SPECIAL_STATE_REGEN_FACTOR");
		requirePublic(fatigue, "enterUse", "net.minecraft.world.entity.LivingEntity", abilityClass);
		requirePublic(fatigue, "enterUse", "rotp.core.powersystem.entityaction.EntityActionInstance");
		requirePublic(fatigue + "$UseScope", "close");

		check(RotpAddonApi.supportsFeature(RotpAddonApi.FEATURE_STAND_UNIQUENESS_V1),
				"the Stand uniqueness rules are not advertised");
		String uniqueness = "rotp.core.api.stand.StandUniquenessApi";
		String serverPlayer = "net.minecraft.server.level.ServerPlayer";
		String server = "net.minecraft.server.MinecraftServer";
		String standId = "net.minecraft.resources.ResourceLocation";
		String source = uniqueness + "$MobStandSource";
		requirePublic(uniqueness, "identityOf", standId);
		requirePublic(uniqueness, "canPlayerGain", serverPlayer, standId);
		requirePublic(uniqueness, "refusal", serverPlayer, standId);
		requirePublic(uniqueness, "filterForPlayer", serverPlayer, java.util.List.class, java.util.function.Function.class);
		requirePublic(uniqueness, "canGain", "net.minecraft.world.entity.LivingEntity", standId);
		requirePublic(uniqueness, "registerOutsideHolder", standId, java.util.function.Function.class);
		requirePublic(uniqueness, "comesBack", "net.minecraft.world.entity.LivingEntity");
		requirePublic(uniqueness, "canMobGain", server, standId, source);
		requirePublic(uniqueness, "fixedStandMobPolicy");
		requirePublic(uniqueness, "filterForMob", server, java.util.List.class, java.util.function.Function.class, source);
		requirePublic(uniqueness, "reserve", serverPlayer, standId, String.class);
		requirePublic(uniqueness, "release", server, java.util.UUID.class, String.class);
		requirePublic(uniqueness, "isHeldByAPlayer", server, standId);
		requirePublic(uniqueness, "resyncFromPlayerData", server);
		String appeared = "rotp.core.api.stand.AppearedStands";
		requirePublic(appeared, "isListed", server, standId);
		requirePublic(appeared, "neverAgain", server, standId);
		requirePublic(appeared, "isNeverAgain", server, standId);
		requirePublic(appeared, "isKeptFromArrows", server, standId);
		requirePublic("rotp.core.api.stand.StandGrabFallbacks", "register", "java.util.function.BiFunction");
		check(RotpAddonApi.supportsFeature(RotpAddonApi.FEATURE_DAILY_CLOCK_V1),
				"the daily clock is not advertised");
		String clock = "rotp.core.api.time.DailyClock";
		for (Method method : new Method[] {
				find(clock, "day", "net.minecraft.world.level.Level"),
				find(clock, "isHeld", "net.minecraft.world.level.Level") }) {
			check(Modifier.isPublic(method.getModifiers()) && Modifier.isStatic(method.getModifiers()),
					clock + "#" + method.getName() + " must stay public static");
		}
		requirePublicStaticField(clock, "DAY_LENGTH");
		requirePublicStaticField(clock, "SPAN_GAP_TICKS");

		check(RotpAddonApi.supportsFeature(RotpAddonApi.FEATURE_STAND_NULLIFICATION_V1),
				"the Stand nullification is not advertised");
		String nullification = "rotp.core.api.stand.StandNullificationEvent";
		String anyEntity = "net.minecraft.world.entity.Entity";
		String vec3 = "net.minecraft.world.phys.Vec3";
		String resourceLocation = "net.minecraft.resources.ResourceLocation";
		for (Method method : new Method[] {
				find(nullification, "post", living, vec3, double.class, resourceLocation),
				find(nullification, "standUserOf", anyEntity) }) {
			check(Modifier.isPublic(method.getModifiers()) && Modifier.isStatic(method.getModifiers()),
					nullification + "#" + method.getName() + " must stay public static");
		}
		for (String getter : new String[] { "getCaster", "getLevel", "getCentre", "getRadius", "getRegion", "getSource" }) {
			requirePublic(nullification, getter);
		}
		requirePublic(nullification, "isInRange", anyEntity);
		requirePublic(nullification, "isInRange", vec3);
		requirePublic(nullification, "isInRange", "net.minecraft.core.BlockPos");
		requirePublic(nullification, "isCaster", anyEntity);
		requirePublic(nullification, "isCaster", java.util.UUID.class);
		requirePublic(nullification, "isCastersOwn", anyEntity);
		requirePublic(nullification, "protectLanding", living);
		for (String phase : new String[] { "Time", "Others" }) {
			requirePhase(nullification, phase, living, "net.minecraft.server.level.ServerLevel", vec3, double.class,
					resourceLocation);
		}
		requireOverridable("rotp.core.powersystem.standpower.effect.StandEffectInstance", "endsOnNullification");
		requirePublicStaticField("rotp.core.init.ModEntityTypeTags", "NULLIFICATION_EXEMPT");

		String zeroingStart = "rotp.core.api.stand.ZeroingStartEvent";
		requirePublicStatic(zeroingStart, "post", living, "net.minecraft.server.level.ServerLevel",
				"net.minecraft.world.phys.AABB", long.class);
		for (String getter : new String[] { "getUser", "getLevel", "getRegion", "getRewindPoint" }) {
			requirePublic(zeroingStart, getter);
		}

		check(RotpAddonApi.supportsFeature(RotpAddonApi.FEATURE_SAINT_CORPSE_HOLDERS_V1),
				"the holders of the Saint's Corpse are not advertised");
		String corpseHolders = "rotp.core.api.stand.SaintCorpseHolders";
		requirePublicStatic(corpseHolders, "register", resourceLocation, corpseHolders + "$Corpse");
		requirePublicStatic(corpseHolders, "isStandUserWithAll", anyEntity);
		requirePublicStatic(corpseHolders, "isStandUserWithAll", "net.minecraft.server.MinecraftServer",
				java.util.UUID.class);
		requirePublic(corpseHolders + "$Corpse", "isWholeWith", living);
		requirePublic(corpseHolders + "$Corpse", "dropOnePart", living);

		check(RotpAddonApi.supportsFeature(RotpAddonApi.FEATURE_OUTSIDE_FORCES_V1),
				"the shelter from outside forces is not advertised");
		String outsideForces = "rotp.core.api.power.OutsideForces";
		requirePublicStatic(outsideForces, "register", resourceLocation, outsideForces + "$Provider");
		requirePublic(outsideForces + "$Provider", "shelter", "net.minecraft.server.level.ServerPlayer");
		requirePublic(outsideForces + "$Provider", "show", "net.minecraft.server.level.ServerPlayer");

		check(RotpAddonApi.supportsFeature(RotpAddonApi.FEATURE_LIQUID_WALKING_PROVIDERS_V1),
				"the liquid walking of add-ons is not advertised");
		String liquidWalking = "rotp.core.api.control.LiquidWalkingProvider";
		String fluidState = "net.minecraft.world.level.material.FluidState";
		requirePublicStatic(liquidWalking + "s", "register", resourceLocation, liquidWalking);
		requirePublic(liquidWalking, "carries", living, fluidState);
		requirePublic(liquidWalking, "onCarried", living, fluidState);

		check(RotpAddonApi.supportsFeature(RotpAddonApi.FEATURE_PHANTOM_MOMENTS_V1),
				"the phantom moments are not advertised");
		String moments = "rotp.core.api.phantom.PhantomMoments";
		String bytes = "rotp.core.api.phantom.PacketBytes";
		for (Method method : new Method[] {
				find(moments, "show", "net.minecraft.server.level.ServerPlayer", "rotp.core.api.phantom.PhantomMoment",
						resourceLocation, int.class),
				find(moments, "show", "net.minecraft.server.level.ServerPlayer", "rotp.core.api.phantom.PhantomMoment",
						resourceLocation, int.class, java.util.UUID.class, java.util.UUID.class),
				find(moments, "withdraw", "net.minecraft.server.level.ServerPlayer", java.util.UUID.class),
				find(moments, "withdrawAll", "net.minecraft.server.level.ServerPlayer", java.util.UUID.class),
				find(moments, "registerLook", resourceLocation),
				find(bytes, "encode", "net.minecraft.network.protocol.Packet", "net.minecraft.core.RegistryAccess"),
				find(bytes, "decode", byte[].class, "net.minecraft.core.RegistryAccess") }) {
			check(Modifier.isPublic(method.getModifiers()) && Modifier.isStatic(method.getModifiers()),
					method.getDeclaringClass().getName() + "#" + method.getName() + " must stay public static");
		}
		requirePublicStaticField(moments, "GOLD");
		requirePublicStaticField(moments, "DEFAULT_LEAD_TICKS");
		requirePublicStaticField(moments, "NO_SOURCE");

		check(RotpAddonApi.supportsFeature(RotpAddonApi.FEATURE_HISTORY_CHAIN_V1),
				"the world history's checkpoint chain is not advertised");
		String chain = "rotp.core.api.history.ChainSession";
		Method openChain = find("rotp.core.api.history.WorldHistory", "openChain", server, "rotp.core.api.history.ChainRequest");
		check(Modifier.isPublic(openChain.getModifiers()) && Modifier.isStatic(openChain.getModifiers()),
				"WorldHistory#openChain must stay public static");
		for (String method : new String[] { "running", "checkpoints", "canRewind", "landingAge", "landingGameTime",
				"takeLanding" }) {
			requirePublic(chain, method);
		}
		requirePublic(chain, "prepareRewind", "rotp.core.api.history.RewindRequest");

		check(RotpAddonApi.supportsFeature(RotpAddonApi.FEATURE_WORLD_COPIES_V1), "the world copies are not advertised");
		String copies = "rotp.core.api.history.WorldCopies";
		String level = "net.minecraft.server.level.ServerLevel";
		String proofItems = "rotp.core.api.history.ProofItems";
		String being = "net.minecraft.world.entity.Entity";
		String copyOfBeing = "rotp.core.api.history.EntityCopy";
		for (Method method : new Method[] {
				find(copies, "takeBlock", level, "net.minecraft.core.BlockPos"),
				find(copies, "takeBlock", level, "net.minecraft.core.BlockPos", "rotp.core.api.history.BlockCopy"),
				find(copies, "returnable", level, java.util.Collection.class, proofItems),
				find(copies, "prepareBlocks", level, java.util.Collection.class, proofItems),
				find(copies, "isRecorded", being),
				find(copies, "isExempt", being),
				find(copies, "takeEntity", being),
				find(copies, "load", being, copyOfBeing, proofItems),
				find(copies, "putBack", being, copyOfBeing, proofItems),
				find(copies, "findEntity", server, copyOfBeing),
				find(copies, "makeEntity", level, copyOfBeing, proofItems),
				find(copies, "canMake", level, copyOfBeing),
				find(copies, "addEntity", being),
				find(copies, "closeMenuOfAnotherMod", "net.minecraft.server.level.ServerPlayer"),
				find(copies, "takeOut", being),
				find(copies, "nameShownItems", String[].class),
				find(copies, "nameShownItem", String.class, java.util.function.Predicate.class),
				find(copies, "lay", level, "net.minecraft.world.phys.Vec3", java.util.List.class) }) {
			check(Modifier.isPublic(method.getModifiers()) && Modifier.isStatic(method.getModifiers()),
					copies + "#" + method.getName() + " must stay public static");
		}
		requirePublic("rotp.core.api.history.RangedMarkSession", "changedCopies", level);
		requirePublic("rotp.core.api.history.RangedMarkSession", "leftWithOtherContents",
				"net.minecraft.core.BlockPos");
		requirePublic("rotp.core.api.history.BlockCopy", "knowsContents");
		String registries = "net.minecraft.core.HolderLookup$Provider";
		requirePublic("rotp.core.api.history.BlockCopy", "itemsBeyond", "rotp.core.api.history.BlockCopy", registries, proofItems);
		requirePublic(copyOfBeing, "dimension");
		String itemForm = "rotp.core.api.history.ItemForm";
		requirePublicStatic(itemForm, "forEach", "net.minecraft.world.item.ItemStack", registries,
				java.util.function.ObjLongConsumer.class);
		requirePublic(itemForm, "stack", int.class);
		requirePublic(itemForm, "standsFor", itemForm);
		requirePublic("rotp.core.api.history.RewindTransaction", "request");
		String itemWatch = "rotp.core.api.history.ItemWatch";
		String itemHolder = itemWatch + "$Holder";
		requirePublicStatic("rotp.core.api.history.WorldHistory", "watchItems", server, itemWatch + "$Account");
		requirePublicStatic("rotp.core.api.history.WorldHistory", "tellWritten", level, java.util.Collection.class,
				long.class);
		requirePublic(itemWatch, "follow", being);
		requirePublic(itemWatch, "look");
		requirePublic(itemWatch, "close");
		requirePublic(itemWatch + "$Account", "moved", itemHolder, itemHolder, itemForm, long.class);
		requirePublic(itemWatch + "$Account", "made", java.util.UUID.class, java.util.Map.class, java.util.Map.class);
		requirePublic(itemWatch + "$Account", "takenBack", itemHolder, itemHolder, itemForm, long.class);
		requirePublic(itemWatch + "$Account", "unmade", java.util.UUID.class, java.util.Map.class, java.util.Map.class);
		requirePublic(itemWatch + "$Account", "written", itemHolder, long.class);
		requirePublic(itemWatch + "$Account", "ended", java.util.UUID.class);
		for (String copy : new String[] { "rotp.core.api.history.BlockCopy", copyOfBeing }) {
			requirePublic(copy, "forEachForm", registries, java.util.function.ObjLongConsumer.class);
			requirePublic(copy, "without", java.util.Map.class, registries, java.util.List.class);
		}
		requirePublicStatic(copyOfBeing, "of", "net.minecraft.nbt.CompoundTag", "net.minecraft.resources.ResourceKey", being);
		String standHands = "rotp.core.api.history.StandHands";
		String stand = "rotp.core.powersystem.standpower.entity.StandEntity";
		requirePublicStatic(standHands, "of", stand);
		requirePublic(standHands, "giveTo", stand, registries, proofItems);
		requirePublicStatic("rotp.core.api.entity.EntityStateRestore", "restore", being,
				"rotp.core.api.entity.EntityStateRestore$Snapshot", proofItems);
		requirePublicStatic("rotp.core.api.entity.PlayerDataCarryOver", "register", String[].class);
		requirePublicStatic("rotp.core.api.history.HistoryPreservation", "isWorldDataKept", server,
				"net.minecraft.world.level.saveddata.SavedData");

		check(RotpAddonApi.supportsFeature(RotpAddonApi.FEATURE_AREA_HISTORY_V1), "noted places are not advertised");
		String area = "rotp.core.api.history.AreaHistory";
		String areaRules = "rotp.core.api.history.AreaRules";
		for (Method method : new Method[] {
				find(area, "note", "net.minecraft.server.level.ServerLevel", "rotp.core.api.history.AreaShape",
						"rotp.core.api.history.AreaLabel"),
				find(area, "notes", server),
				find(area, "forgetNote", server, java.util.UUID.class),
				find(area, "planNote", server, java.util.UUID.class, areaRules),
				find(area, "writes", server),
				find(area, "forgetWrite", server, java.util.UUID.class),
				find(area, "planUndo", server, java.util.UUID.class, areaRules),
				find(area, "takeBack", server, java.util.UUID.class),
				find(area, "fetch", server, java.util.UUID.class),
				find(area, "remember", resourceLocation, "rotp.core.api.history.AreaMemory$Need"),
				find(area, "hold", resourceLocation, "rotp.core.api.history.AreaHold"),
				find(area, "rememberedTicks", "net.minecraft.server.level.ServerLevel", "rotp.core.api.history.AreaShape"),
				find(area, "planMoment", "net.minecraft.server.level.ServerLevel", "rotp.core.api.history.AreaShape",
						int.class, areaRules),
				find("rotp.core.api.history.SilentBlocks", "listen", resourceLocation,
						"rotp.core.api.history.SilentBlocks$WriteListener") }) {
			check(Modifier.isPublic(method.getModifiers()) && Modifier.isStatic(method.getModifiers()),
					method.getDeclaringClass().getName() + "#" + method.getName() + " must stay public static");
		}
		requirePublic(areaRules, "rewinder");
		requirePublic(areaRules, "leavesOwnersBag");
		requirePublic(area, "turnedInto", "net.minecraft.world.entity.Entity", "net.minecraft.world.entity.Entity");
		requireOverridable("rotp.core.powersystem.standpower.effect.StandEffectInstance", "targetMadeOf");
		find("rotp.core.api.history.MadeOf", "contents");
		requirePublic("rotp.core.api.history.AreaPlan", "write", "rotp.core.api.history.AreaLabel");
		requirePublic("rotp.core.api.history.AreaPlan", "visitBlocks", "rotp.core.api.history.AreaPlan$BlockVisitor");

		check(RotpAddonApi.supportsFeature(RotpAddonApi.FEATURE_FATE_LEDGER_V1), "the fate ledger is not advertised");
		String ledger = "rotp.core.api.fate.FateLedger";
		String cause = "rotp.core.api.fate.FateCause";
		for (Method method : new Method[] {
				find(ledger, "record", server, "rotp.core.api.fate.LedgerRequest"),
				find(ledger, "apply", server, "rotp.core.api.fate.Ledger", "rotp.core.api.fate.ApplyRequest"),
				find(ledger, "settled", server, resourceLocation, java.util.List.class),
				find(ledger, "node", server, resourceLocation, java.util.UUID.class, "net.minecraft.nbt.CompoundTag", cause),
				find(ledger, "registerNodeKind", resourceLocation, "rotp.core.api.fate.NodeHandler"),
				find(ledger, "registerSceneKind", resourceLocation, "rotp.core.api.fate.SceneHandler"),
				find(ledger, "registerCauseVisual", resourceLocation, "rotp.core.api.fate.CauseVisual"),
				find(ledger, "isFate", "net.minecraft.world.damagesource.DamageSource") }) {
			check(Modifier.isPublic(method.getModifiers()) && Modifier.isStatic(method.getModifiers()),
					ledger + "#" + method.getName() + " must stay public static");
		}
		requirePublicStaticField(ledger, "FATE_DAMAGE");
		requirePublicStaticField(ledger, "EXEMPT");
		for (String method : new String[] { "cut", "resume", "restart", "close", "detail", "offset" }) {
			requirePublic("rotp.core.api.fate.LedgerRecording", method);
		}
		for (String method : new String[] { "running", "offset", "summary" }) {
			requirePublic("rotp.core.api.fate.LedgerSession", method);
		}
		requirePublic("rotp.core.api.fate.LedgerSession", "end", resourceLocation);
		requirePublic("rotp.core.api.fate.LedgerSession", "exempt", java.util.UUID.class, resourceLocation);
		verifyPanelsPagesIconsAndNames();
	}

	private static void verifyPanelsPagesIconsAndNames() {
		String id = "net.minecraft.resources.ResourceLocation";
		String component = "net.minecraft.network.chat.Component";
		String itemStack = "net.minecraft.world.item.ItemStack";
		String mob = "net.minecraft.world.entity.Mob";
		String player = "net.minecraft.server.level.ServerPlayer";
		String side = "rotp.core.config.editor.ConfigEntry$Side";

		check(RotpAddonApi.supportsFeature(RotpAddonApi.FEATURE_ABILITY_ICON_CANVAS_V1), "the ability icon canvas is not advertised");
		String ability = "rotp.core.powersystem.ability.Ability";
		String power = "rotp.core.powersystem.Power";
		String canvas = "rotp.core.api.power.AbilityIconCanvas";
		requireOverridable(ability, "drawAbilityIcon", power, canvas);
		// add-ons built before it override and call these two
		requireOverridable(ability, "renderAbilityIcon", power, "net.minecraft.client.gui.GuiGraphics",
				"net.minecraft.client.renderer.texture.TextureAtlasSprite", float.class, float.class, int.class);
		requireOverridable("rotp.core.powersystem.standpower.type.StandType", "makeSkinUIElement", "rotp.core.client.standskin.StandSkin",
				"rotp.core.client.standskin.StandSkinsScreen", int.class, int.class, int.class, int.class, int.class, boolean.class);
		requirePublic(canvas, "color");
		requirePublic(canvas, "icon");
		requirePublic(canvas, "icon", int.class);
		requirePublic(canvas, "item", itemStack, "net.minecraft.world.entity.LivingEntity");
		requirePublic(canvas, "stand", "rotp.core.powersystem.standpower.StandInstance");
		requirePublic(canvas, "cooldown", float.class);
		requirePublic(canvas, "cooling", float.class, Runnable.class);
		for (String method : new String[] { "graphics", "sprite", "x", "y", "color" }) {
			requirePublic("rotp.core.api.client.ClientAbilityIconCanvas", method);
		}
		check(RotpAddonApi.supportsFeature(RotpAddonApi.FEATURE_STAND_SKIN_VIEWS_V1), "a Stand's own skin card is not advertised");
		requirePublicStatic("rotp.core.api.client.StandSkinViews", "register", id, "rotp.core.api.client.StandSkinViews$Factory");

		check(RotpAddonApi.supportsFeature(RotpAddonApi.FEATURE_DIMENSION_NAMES_V1), "the dimensions' names are not advertised");
		String dimensions = "rotp.core.api.world.DimensionNames";
		for (String method : new String[] { "of", "withMod", "key" }) {
			requirePublicStatic(dimensions, method, id);
		}
		requirePublicStatic(dimensions, "words", String.class);

		check(RotpAddonApi.supportsFeature(RotpAddonApi.FEATURE_CREATURE_WORN_SLOTS_V1), "a creature's worn slots are not advertised");
		String wornSlots = "rotp.core.api.creature.CreatureWornSlots";
		String wornSlot = wornSlots + "$WornSlot";
		requirePublicStatic(wornSlots, "register", id, wornSlot);
		requirePublic(wornSlot, "has", mob);
		requirePublic(wornSlot, "fits", itemStack);
		requirePublic(wornSlot, "icon");
		requirePublic(wornSlot, "name");
		requirePublic(wornSlot, "get", mob);
		requirePublic(wornSlot, "mayPut", player, mob);
		requirePublic(wornSlot, "mayTake", player, mob);
		requirePublic(wornSlot, "set", player, mob, itemStack);

		check(RotpAddonApi.supportsFeature(RotpAddonApi.FEATURE_ADDON_SETTINGS_PAGES_V1), "an add-on's own settings page is not advertised");
		requirePublicStatic("rotp.core.api.client.AddonSettingsPages", "register", id, side, component, component,
				java.util.function.Function.class);

		requirePublicStatic("rotp.core.api.skillbar.SelectionWheelRings", "pointedAt");
	}

	private static void requirePublicStatic(String owner, String name, Object... parameters) {
		requirePublic(owner, name, parameters);
		check(Modifier.isStatic(find(owner, name, parameters).getModifiers()), owner + "#" + name + " must stay static");
	}

	// a public subclass an add-on subscribes to, with the public constructor its own tests post one phase by
	private static void requirePhase(String base, String phase, Object... constructorParameters) {
		String name = base + "$" + phase;
		try {
			ClassLoader loader = AddonFeatureApiSurfaceSmokeTest.class.getClassLoader();
			Class<?> type = Class.forName(name, false, loader);
			check(Modifier.isPublic(type.getModifiers()) && Class.forName(base, false, loader).isAssignableFrom(type),
					name + " must stay a public phase of " + base);
			Class<?>[] types = new Class<?>[constructorParameters.length];
			for (int i = 0; i < constructorParameters.length; i++) {
				types[i] = constructorParameters[i] instanceof Class<?> parameterType ? parameterType
						: Class.forName((String) constructorParameters[i], false, loader);
			}
			check(Modifier.isPublic(type.getConstructor(types).getModifiers()), name + " must keep its public constructor");
		}
		catch (ReflectiveOperationException e) {
			throw new AssertionError("advertised add-on API is missing: " + name, e);
		}
	}

	private static void requirePublicStaticField(String owner, String name) {
		try {
			Class<?> type = Class.forName(owner, false, AddonFeatureApiSurfaceSmokeTest.class.getClassLoader());
			int modifiers = type.getDeclaredField(name).getModifiers();
			check(Modifier.isPublic(modifiers) && Modifier.isStatic(modifiers),
					owner + "#" + name + " must stay public static");
		}
		catch (ReflectiveOperationException e) {
			throw new AssertionError("advertised add-on API is missing: " + owner + "#" + name, e);
		}
	}

	private static void requirePublic(String owner, String name, Object... parameters) {
		Method method = find(owner, name, parameters);
		check(Modifier.isPublic(method.getModifiers()), owner + "#" + name + " must stay public");
	}

	private static void requireOverridable(String owner, String name, Object... parameters) {
		Method method = find(owner, name, parameters);
		int modifiers = method.getModifiers();
		check((Modifier.isPublic(modifiers) || Modifier.isProtected(modifiers))
						&& !Modifier.isFinal(modifiers) && !Modifier.isStatic(modifiers),
				owner + "#" + name + " must stay overridable by add-ons");
	}

	private static Method find(String owner, String name, Object... parameters) {
		try {
			ClassLoader loader = AddonFeatureApiSurfaceSmokeTest.class.getClassLoader();
			Class<?>[] types = new Class<?>[parameters.length];
			for (int i = 0; i < parameters.length; i++) {
				types[i] = parameters[i] instanceof Class<?> type ? type
						: Class.forName((String) parameters[i], false, loader);
			}
			return Class.forName(owner, false, loader).getDeclaredMethod(name, types);
		}
		catch (ReflectiveOperationException e) {
			throw new AssertionError("advertised add-on API is missing: " + owner + "#" + name, e);
		}
	}

	private static void check(boolean condition, String message) {
		if (!condition) {
			throw new AssertionError(message);
		}
	}
}
