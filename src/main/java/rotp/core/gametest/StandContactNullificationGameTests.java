package rotp.core.gametest;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import rotp.core.api.power.PowerAbilityScope;
import rotp.core.api.stand.StandNullificationEvent;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.core.JojoMod;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.init.ModStatusEffects;
import rotp.core.init.power.ModPlayerPowers;
import rotp.core.init.power.ModStandAbilities;
import rotp.core.init.power.ModStands;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.effect.StandEffectInstance;
import rotp.core.powersystem.standpower.effect.StandEffectsTarget;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.powersystem.standpower.type.StandType;
import rotp.core.subsystems.entity_grab.LivingComponentGrab;
import rotp.core.subsystems.entity_possessionv2.LivingComponentPossession;
import rotp.core.subsystems.entity_puppetcontrol.EntityComponentController;
import rotp.core.subsystems.nullification.StandStatusOrigins;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class StandContactNullificationGameTests {
	private static final ResourceLocation SOURCE = JojoMod.resLoc("gametest_contact_nullification");

	private StandContactNullificationGameTests() {}

	@GameTest(template = "empty", batch = "rotp_contact_nullification")
	public static void contactUsesOnlyTheBodyBoxesAndPostsPlayerPowersAfterOthers(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		ServerPlayer holder = scene.player(0.5, 2.0, 1.5);
		ServerPlayer bystander = scene.player(2.5, 2.0, 1.5);
		StandPower power = PowerClass.STAND.attachGet(holder);
		var standType = ModStands.STAR_PLATINUM.get();
		helper.assertTrue(StandPowerTransitions.insert(power, new StandInstance(standType)).status()
				== StandPowerTransitions.Status.APPLIED && standType.summon(holder, power), "fixture: summon failed");
		StandEntity stand = power.getSummonedStandEntity();
		helper.assertTrue(stand != null, "fixture: no Stand body");
		Vec3 remoteBody = helper.absoluteVec(new Vec3(4.5, 2.0, 1.5));
		stand.setPos(remoteBody.x, remoteBody.y, remoteBody.z);
		scene.afterTest(() -> {
			rotp.core.subsystems.uniqueness.StandUniqueness.releaseAll(scene.server, holder.getUUID());
			rotp.core.subsystems.ServerDuplicateCounter.StandHolders.get(scene.server).setHeld(holder.getUUID(), null);
		});
		List<StandNullificationEvent> seen = new ArrayList<>();
		Consumer<StandNullificationEvent.Time> time = event -> remember(event, holder, seen);
		Consumer<StandNullificationEvent.Others> others = event -> remember(event, holder, seen);
		Consumer<StandNullificationEvent.PlayerPowers> playerPowers = event -> remember(event, holder, seen);
		listen(StandNullificationEvent.PlayerPowers.class, playerPowers);
		listen(StandNullificationEvent.Time.class, time);
		listen(StandNullificationEvent.Others.class, others);
		try {
			holder.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, 200));
			holder.addEffect(new MobEffectInstance(ModStatusEffects.SENSORY_OVERLOAD, 200));
			stand.addEffect(new MobEffectInstance(ModStatusEffects.SENSORY_OVERLOAD, 200));
			bystander.addEffect(new MobEffectInstance(ModStatusEffects.SENSORY_OVERLOAD, 200));
			StandNullificationEvent.postContact(holder, List.of(holder, stand), SOURCE);
			helper.assertTrue(seen.size() == 2 && seen.get(0) instanceof StandNullificationEvent.Others
							&& seen.get(1) instanceof StandNullificationEvent.PlayerPowers, "Contact did not post exactly Others then PlayerPowers: " + seen);
			for (var event : seen) {
				helper.assertTrue(event.isContact() && event.getContactBodies().equals(List.of(holder, stand))
								&& !event.isTargetMode() && event.getTarget() == null
								&& event.getRegions().equals(List.of(holder.getBoundingBox(), stand.getBoundingBox())),
						"Contact did not report the holder and Stand's exact body boxes");
				helper.assertTrue(event.isInRange(holder) && event.isInRange(stand) && !event.isInRange(bystander)
								&& !event.isInRange(bystander.position()),
						"Contact included the gap in between the holder and his Stand");
			}
			helper.assertTrue(holder.hasEffect(MobEffects.MOVEMENT_SPEED)
							&& !holder.hasEffect(ModStatusEffects.SENSORY_OVERLOAD)
							&& !stand.hasEffect(ModStatusEffects.SENSORY_OVERLOAD)
							&& bystander.hasEffect(ModStatusEffects.SENSORY_OVERLOAD),
					"Contact did not clear only the Stand-inflicted effect from the two bodies");

			seen.clear();
			StandNullificationEvent.post(holder, holder.position(), 6.0, SOURCE);
			helper.assertTrue(seen.size() == 2 && seen.get(0) instanceof StandNullificationEvent.Time
							&& seen.get(1) instanceof StandNullificationEvent.Others
							&& !seen.get(1).isContact() && !seen.get(1).isTargetMode() && seen.get(1).getTarget() == null
							&& seen.get(1).getContactBodies().isEmpty(),
					"Ordinary nullification must still post Time then Others without PlayerPowers: " + seen);
		}
		finally {
			NeoForge.EVENT_BUS.unregister(time);
			NeoForge.EVENT_BUS.unregister(others);
			NeoForge.EVENT_BUS.unregister(playerPowers);
		}
		helper.succeed();
	}

	@GameTest(template = "empty", batch = "rotp_contact_nullification")
	public static void targetUsesIdentityAndPostsOnlyOthers(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		ServerPlayer caster = scene.player(0.5, 2.0, 1.5);
		ServerPlayer between = scene.player(2.5, 2.0, 1.5);
		ServerPlayer target = scene.player(4.5, 2.0, 1.5);
		ServerPlayer overlapping = scene.player(4.7, 2.0, 1.5);
		ServerPlayer foreign = scene.player(0.5, 2.0, 3.5);
		BlockPos targetBlock = BlockPos.containing(target.getBoundingBox().getCenter());
		helper.assertTrue(target.getBoundingBox().intersects(overlapping.getBoundingBox())
						&& !target.getBoundingBox().intersects(between.getBoundingBox())
						&& caster.getBoundingBox().minmax(target.getBoundingBox()).intersects(between.getBoundingBox())
						&& target.getBoundingBox().contains(targetBlock.getCenter()),
				"fixture: the bystanders must overlap the target and occupy the caster–target gap respectively");
		for (LivingEntity entity : List.of(caster, between, target, overlapping)) {
			helper.assertTrue(StandStatusOrigins.apply(entity, new MobEffectInstance(ModStatusEffects.IMMOBILIZE, 200), foreign)
							&& entity.hasEffect(ModStatusEffects.IMMOBILIZE), "fixture: missing foreign immobilization on " + entity);
			entity.fallDistance = 12.0F;
		}

		List<StandNullificationEvent> seen = new ArrayList<>();
		var time = listen(StandNullificationEvent.Time.class, event -> remember(event, caster, seen));
		var powers = listen(StandNullificationEvent.PlayerPowers.class, event -> remember(event, caster, seen));
		var others = listen(StandNullificationEvent.Others.class, event -> {
			if (event.getCaster() == caster && event.getSource().equals(SOURCE)) {
				seen.add(event);
				event.protectLanding(target);
				event.protectLanding(overlapping);
				event.protectLanding(caster);
			}
		});
		try {
			StandNullificationEvent.postStandTarget(caster, target, SOURCE);
		}
		finally {
			NeoForge.EVENT_BUS.unregister(time);
			NeoForge.EVENT_BUS.unregister(powers);
			NeoForge.EVENT_BUS.unregister(others);
		}

		helper.assertTrue(seen.size() == 1 && seen.getFirst() instanceof StandNullificationEvent.Others,
				"Target nullification must post exactly one Others phase: " + seen);
		StandNullificationEvent event = seen.getFirst();
		helper.assertTrue(event.isContact() && event.isTargetMode() && event.getCaster() == caster
						&& event.getTarget() == target && event.getContactBodies().equals(List.of(target))
						&& event.getRegion().equals(target.getBoundingBox())
						&& event.getRegions().equals(List.of(target.getBoundingBox())),
				"Target nullification did not expose the selected body and its exact box");
		helper.assertTrue(event.isInRange(target) && !event.isInRange(overlapping) && !event.isInRange(between)
						&& !event.isInRange(caster) && !event.isInRange(target.getBoundingBox().getCenter())
						&& !event.isInRange(targetBlock), "Target nullification selected by box instead of body identity");
		helper.assertTrue(event.isCaster(caster) && event.isCaster(target) && !event.isCaster(overlapping)
						&& event.isCaster(target.getUUID()) && event.isCastersOwn(target)
						&& event.isProtectedOwner(caster.getUUID()) && event.isProtectedOwner(target.getUUID())
						&& !event.isProtectedOwner(foreign.getUUID()) && !event.isProtectedOwner(null),
				"Target nullification did not protect the caster and the target as owners");
		helper.assertTrue(!target.hasEffect(ModStatusEffects.IMMOBILIZE), "Selected target kept the foreign Stand immobilization");
		helper.assertTrue(caster.hasEffect(ModStatusEffects.IMMOBILIZE) && between.hasEffect(ModStatusEffects.IMMOBILIZE)
						&& overlapping.hasEffect(ModStatusEffects.IMMOBILIZE), "Target nullification cleared a different body");
		helper.assertTrue(target.fallDistance == 0.0F && caster.fallDistance == 12.0F && overlapping.fallDistance == 12.0F,
				"Landing protection must reset only the selected target's fall distance");
		helper.succeed();
	}

	@GameTest(template = "empty", batch = "rotp_contact_nullification")
	public static void targetPreservesHamonAndPotionLayersAndUpdatesTheStandMirror(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		ServerPlayer caster = scene.player(0.5, 2.0, 0.5);
		ServerPlayer target = scene.player(2.5, 2.0, 1.5);
		ServerPlayer foreign = scene.player(4.5, 2.0, 2.5);
		ServerPlayer hamon = scene.player(0.5, 2.0, 3.5);
		var type = ModStands.SILVER_CHARIOT.get();
		StandPower power = giveStand(scene, target, type);
		helper.assertTrue(type.summon(target, power), "fixture: could not manifest the target's Stand");
		StandEntity stand = power.getSummonedStandEntity();
		helper.assertTrue(stand != null, "fixture: missing target Stand body");

		PowerClass.PLAYER_POWER.attachGet(hamon).setPowerType(ModPlayerPowers.HAMON.get());
		PowerAbilityScope.run(hamon, PowerClass.PLAYER_POWER, JojoMod.resLoc("sunlight_yellow_overdrive_barrage"),
				() -> target.addEffect(new MobEffectInstance(ModStatusEffects.IMMOBILIZE, 180, 0, false, false, false)));
		target.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 160));
		target.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, 140));
		target.addEffect(new MobEffectInstance(ModStatusEffects.MISSHAPEN_ARMS, 120));
		StandStatusOrigins.apply(target, new MobEffectInstance(ModStatusEffects.IMMOBILIZE, 40, 1), foreign);
		StandStatusOrigins.apply(target, new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 30, 2), foreign);
		StandStatusOrigins.apply(target, new MobEffectInstance(ModStatusEffects.STUN, 100), stand);
		helper.assertTrue(hasLayer(target, ModStatusEffects.IMMOBILIZE, 40, 1)
						&& hasLayer(stand, ModStatusEffects.IMMOBILIZE, 40, 1)
						&& hasLayer(target, MobEffects.MOVEMENT_SLOWDOWN, 30, 2)
						&& target.hasEffect(ModStatusEffects.STUN) && stand.hasEffect(ModStatusEffects.STUN)
						&& target.hasEffect(ModStatusEffects.MISSHAPEN_ARMS), "fixture: the mixed effect layers were not applied");

		StandNullificationEvent.postStandTarget(caster, target, SOURCE);

		helper.assertTrue(hasLayer(target, ModStatusEffects.IMMOBILIZE, 180, 0) && !target.getEffect(ModStatusEffects.IMMOBILIZE).isVisible(),
				"The Hamon immobilization beneath the foreign Stand layer was not restored");
		helper.assertTrue(hasLayer(stand, ModStatusEffects.IMMOBILIZE, 180, 0),
				"The manifested Stand did not mirror the restored Hamon immobilization");
		helper.assertTrue(hasLayer(target, MobEffects.MOVEMENT_SLOWDOWN, 160, 0)
						&& hasLayer(target, MobEffects.MOVEMENT_SPEED, 140, 0), "The ordinary potion layers changed");
		helper.assertTrue(target.hasEffect(ModStatusEffects.STUN) && stand.hasEffect(ModStatusEffects.STUN),
				"The target's own recorded Stand stun or its mirror was cleared");
		helper.assertTrue(!target.hasEffect(ModStatusEffects.MISSHAPEN_ARMS), "A Stand-only legacy effect was left on the target");
		helper.succeed();
	}

	@GameTest(template = "empty", batch = "rotp_contact_nullification")
	public static void targetStopsForeignLinkedStandEffectAndKeepsPillarManHiding(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		ServerPlayer caster = scene.player(0.5, 2.0, 0.5);
		ServerPlayer target = scene.player(2.5, 2.0, 1.5);
		ServerPlayer bystander = scene.player(2.6, 2.0, 1.5);
		ServerPlayer foreign = scene.player(4.5, 2.0, 2.5);
		ServerPlayer hider = scene.player(0.5, 2.0, 3.5);
		StandPower foreignPower = giveStand(scene, foreign, ModStands.CRAZY_DIAMOND.get());
		StandPower targetPower = giveStand(scene, target, ModStands.HIEROPHANT_GREEN.get());
		StandEffectInstance foreignOnTarget = applyBloodDrops(foreignPower, target);
		StandEffectInstance foreignOnBystander = applyBloodDrops(foreignPower, bystander);
		StandEffectInstance targetOwned = applyBloodDrops(targetPower, target);
		PowerClass.PLAYER_POWER.attachGet(hider).setPowerType(ModPlayerPowers.PILLAR_MAN.get());
		try {
			LivingComponentPossession.setPossessionTarget(hider, target, LivingComponentPossession.PILLARMAN_HIDE_IN_ENTITY);
			helper.assertTrue(LivingComponentPossession.getEntityPossessedBy(hider) == target
							&& StandEffectsTarget.getEffectsReadOnly(target).toList().containsAll(List.of(foreignOnTarget, targetOwned))
							&& StandEffectsTarget.getEffectsReadOnly(bystander).anyMatch(effect -> effect == foreignOnBystander),
					"fixture: the possession or linked effects were not set");

			StandNullificationEvent.postStandTarget(caster, target, SOURCE);

			helper.assertTrue(foreignOnTarget.isStopped() && !foreignPower.userStandEffects.getEffects().contains(foreignOnTarget)
							&& StandEffectsTarget.getEffectsReadOnly(target).noneMatch(effect -> effect == foreignOnTarget),
					"The foreign linked effect was not stopped and unlinked from the target");
			helper.assertTrue(!foreignOnBystander.isStopped() && !targetOwned.isStopped(),
					"Target nullification stopped an overlapping bystander's effect or the target's own linked state");
			helper.assertTrue(LivingComponentPossession.getEntityPossessedBy(hider) == target,
					"Target nullification ended a Pillar Man's hiding in the target");
		}
		finally {
			LivingComponentPossession.setPossessionTarget(hider, null, null);
		}
		helper.succeed();
	}

	private static StandPower giveStand(WorldHistoryScene scene, ServerPlayer user, StandType type) {
		StandPower power = PowerClass.STAND.attachGet(user);
		scene.afterTest(() -> {
			rotp.core.subsystems.uniqueness.StandUniqueness.releaseAll(scene.server, user.getUUID());
			rotp.core.subsystems.ServerDuplicateCounter.StandHolders.get(scene.server).setHeld(user.getUUID(), null);
		});
		scene.helper.assertTrue(StandPowerTransitions.insert(power, new StandInstance(type)).status()
				== StandPowerTransitions.Status.APPLIED, "fixture: could not grant " + type.getId());
		return power;
	}

	@GameTest(template = "empty", batch = "rotp_contact_nullification")
	public static void targetReleasesExternalStandLinksAndKeepsOverlappingBystanderLinks(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		ServerPlayer caster = scene.player(0.5, 2.0, 0.5);
		ServerPlayer target = scene.player(2.5, 2.0, 1.5);
		ServerPlayer bystander = scene.player(2.6, 2.0, 1.5);
		ServerPlayer targetOwner = scene.player(4.5, 2.0, 2.5);
		ServerPlayer bystanderOwner = scene.player(0.5, 2.0, 3.5);
		helper.assertTrue(target.getBoundingBox().intersects(bystander.getBoundingBox()), "fixture: the bystander must overlap");
		try {
			linkStandControls(targetOwner, target);
			linkStandControls(bystanderOwner, bystander);
			helper.assertTrue(hasStandControls(targetOwner, target) && hasStandControls(bystanderOwner, bystander),
					"fixture: the Stand possession, control and grab links were not set");

			StandNullificationEvent.postStandTarget(caster, target, SOURCE);

			helper.assertTrue(LivingComponentPossession.getEntityPossessedBy(targetOwner) == null
							&& LivingComponentPossession.getEntitiesPossessing(target).isEmpty(),
					"The target's foreign Stand possession did not release in both directions");
			helper.assertTrue(EntityComponentController.getControlTarget(targetOwner) == null
							&& EntityComponentController.getCurrentController(target) == null,
					"The target's foreign Stand control did not release in both directions");
			helper.assertTrue(LivingComponentGrab.getEntityGrabbedBy(targetOwner) == null
							&& LivingComponentGrab.getEntityGrabbing(target) == null,
					"The target's foreign Stand grab did not release in both directions");
			helper.assertTrue(hasStandControls(bystanderOwner, bystander), "An overlapping bystander lost an independent Stand link");
		}
		finally {
			for (LivingEntity owner : List.of(targetOwner, bystanderOwner)) {
				LivingComponentPossession.setPossessionTarget(owner, null, null);
				EntityComponentController.setControlTarget(owner, null, null);
				owner.getData(ModDataAttachmentTypes.LIVING_GRAB.get()).setGrabTarget(null);
			}
		}
		helper.succeed();
	}

	private static void linkStandControls(LivingEntity owner, LivingEntity target) {
		PowerAbilityScope.run(owner, PowerClass.STAND, SOURCE, () -> {
			EntityComponentController.setControlTarget(owner, target, "mob");
			owner.getData(ModDataAttachmentTypes.LIVING_GRAB.get()).setGrabTarget(target);
			LivingComponentPossession.setPossessionTarget(owner, target, "gametest_stand_possession");
		});
	}

	private static boolean hasStandControls(LivingEntity owner, LivingEntity target) {
		var controller = EntityComponentController.getCurrentController(target);
		return LivingComponentPossession.getEntityPossessedBy(owner) == target
				&& owner.getData(ModDataAttachmentTypes.ENTITY_POSSESSION.get()).isStandPossession()
				&& EntityComponentController.getControlTarget(owner) == target && controller != null && controller.isStandControl()
				&& LivingComponentGrab.getEntityGrabbedBy(owner) == target && LivingComponentGrab.getEntityGrabbing(target) == owner
				&& owner.getData(ModDataAttachmentTypes.LIVING_GRAB.get()).isStandGrab();
	}

	private static boolean hasLayer(LivingEntity entity, Holder<MobEffect> type, int duration, int amplifier) {
		MobEffectInstance layer = entity.getEffect(type);
		return layer != null && layer.getDuration() == duration && layer.getAmplifier() == amplifier;
	}

	private static StandEffectInstance applyBloodDrops(StandPower power, LivingEntity target) {
		StandEffectInstance effect = ModStandAbilities.EFFECT_CD_BLOOD_DROPS.get().create(target.level()).withTarget(target);
		power.userStandEffects.addEffect(effect);
		return effect;
	}

	private static void remember(StandNullificationEvent event, LivingEntity holder, List<StandNullificationEvent> seen) {
		if (event.getCaster() == holder && event.getSource().equals(SOURCE)) {
			seen.add(event);
		}
	}

	private static <T extends StandNullificationEvent> Consumer<T> listen(Class<T> phase, Consumer<T> listener) {
		NeoForge.EVENT_BUS.addListener(EventPriority.NORMAL, false, phase, listener);
		return listener;
	}
}
