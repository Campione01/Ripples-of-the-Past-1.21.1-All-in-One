package rotp.core.subsystems.nullification;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;

import org.jetbrains.annotations.ApiStatus;

import rotp.core.api.stand.StandNullificationEvent;
import rotp.core.api.stand.StandSlots;
import rotp.core.api.timestop.TimeStopBehaviorPolicies;
import rotp.core.core.JojoMod;
import rotp.core.customobjects.entity_projectile.DamagingEntity;
import rotp.core.entityattachment.ComponentUtil;
import rotp.core.impl.stands.crazydiamond.AngeloRockEntity;
import rotp.core.impl.stands.crazydiamond.CrazyDEyeOfEnderInsideEntity;
import rotp.core.impl.stands.crazydiamond.CrazyDFireworkInsideEntity;
import rotp.core.impl.stands.crazydiamond.CrazyDLeaveObjectPunchEffect;
import rotp.core.impl.stands.crazydiamond.MisshapenEffect;
import rotp.core.impl.stands.goldexperience.GEHealingEffect;
import rotp.core.impl.stands.goldexperience.GELifeshotState;
import rotp.core.impl.stands.hierophant.HGGrappleEntity;
import rotp.core.impl.stands.hierophant.HGStringEntity;
import rotp.core.impl.stands.magiciansred.MRDetectorEntity;
import rotp.core.impl.stands.magiciansred.MRRedBindEntity;
import rotp.core.impl.stands.silverchariot.SCRapierEntity;
import rotp.core.impl.stands.silverchariot.SilverChariotState;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.init.ModEntityTypeTags;
import rotp.core.init.ModStatusEffects;
import rotp.core.mrpresident.MrPresidentPlayerRooms;
import rotp.core.mrpresident.MrPresidentRoomStateOwner;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.StandUtil;
import rotp.core.powersystem.standpower.effect.StandEffectInstance;
import rotp.core.powersystem.standpower.effect.StandEffectsTarget;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.subsystems.entity_grab.LivingComponentGrab;
import rotp.core.subsystems.entity_possessionv2.LivingComponentPossession;
import rotp.core.subsystems.entity_puppetcontrol.EntityComponentController;
import rotp.core.subsystems.timestop.TimeStopState;

import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;

/**
 * The core's answers to a Stand nullification (StandNullificationEvent), at the two points of its order: the time stops
 * before the time phase, the rest after the others phase.
 */
@ApiStatus.Internal
public final class StandNullificationAnswers {
	static final String ANGELO_ROCK_POSSESSION = "angelo_rock";
	static final ResourceLocation SILVER_CHARIOT = JojoMod.resLoc("silver_chariot");
	// Slow Falling for a creature let go of in the air: a firework's height takes about 5 seconds under it
	static final int LANDING_TICKS = 200;
	// a fall shorter than this does no harm
	private static final double SAFE_FALL = 3.0D;

	private StandNullificationAnswers() {}

	/** Interrupts eligible stops of other users whose chunks meet the range, without the early-end refund (owner Q5). */
	public static int endTimeStops(StandNullificationEvent event) {
		ServerLevel level = event.getLevel();
		var type = ModDataAttachmentTypes.TIME_STOP.get();
		if (!level.hasData(type)) {
			return 0;
		}
		int casterId = event.getCaster().getId();
		return level.getData(type).interruptWithoutRefund(event.getRegion(),
				instance -> instance.userId() == casterId || event.isCaster(level.getEntity(instance.userId()))
						|| resistsStandNullification(instance));
	}

	private static boolean resistsStandNullification(TimeStopState.Instance instance) {
		return TimeStopBehaviorPolicies.resistsStandNullification(instance.standTypeId().orElse(null));
	}

	/** The generic answers, in this order: each one may let go of what a later one would find. */
	public static void answerOthers(StandNullificationEvent event) {
		List<LivingEntity> living = livingEntities(event.getLevel());
		endStandEffects(event, living);
		releasePossessions(event, living);
		releaseControls(event, living);
		releaseGrabs(event, living);
		answerSilverChariot(event, living);
		discardProjectiles(event);
		answerCoreStands(event);
		clearStatusEffects(event);
		protectLandings(event.getLandingsToProtect());
	}

	/** Contact only ends effects on the specified bodies. The reverse attachments avoid a normal level scan. */
	public static void answerContact(StandNullificationEvent event) {
		List<LivingEntity> bodies = event.getContactBodies();
		if (bodies.stream().anyMatch(body -> {
			var possessors = LivingComponentPossession.getEntitiesPossessing(body);
			return possessors != null && !possessors.isEmpty();
		})) {
			releasePossessions(event, livingEntities(event.getLevel()), bodies::contains);
		}
		for (LivingEntity body : bodies) {
			for (StandEffectInstance effect : StandEffectsTarget.getEffectsReadOnly(body).toList()) {
				StandPower power = effect.getUserPower();
				if (power != null && !event.isCastersOwn(power.getUser()) && !effect.isStopped() && effect.endsOnNullification()) {
					power.userStandEffects.removeEffect(effect);
				}
			}
			EntityComponentController controller = EntityComponentController.getCurrentController(body);
			if (controller != null && !event.isCastersOwn(controller.getControllingEntity())) {
				EntityComponentController.setControlTarget(controller.getControllingEntity(), null, null);
			}
			LivingEntity grabber = LivingComponentGrab.getEntityGrabbing(body);
			if (grabber != null && !event.isCastersOwn(grabber)) {
				grabber.getData(ModDataAttachmentTypes.LIVING_GRAB.get()).setGrabTarget(null);
				event.protectLanding(body);
			}
			removeEffects(body, effect -> effect.is(StandNullificationEvent.CONTACT_STAND_CONTROL)
					&& (!effect.is(ModStatusEffects.SENSORY_OVERLOAD) || !isCastersLifeShot(event, body)));
		}
		protectLandings(event.getLandingsToProtect());
	}

	/** Exact-body answers. Only effects of another user's Stand are eligible. */
	public static void answerTarget(StandNullificationEvent event) {
		LivingEntity target = event.getTarget();
		if (target == null || !target.isAlive() || target.level() != event.getLevel()) {
			return;
		}
		for (StandEffectInstance effect : StandEffectsTarget.getEffectsReadOnly(target).toList()) {
			StandPower power = effect.getUserPower();
			if (power != null && !event.isCastersOwn(power.getUser()) && !effect.isStopped() && effect.endsOnNullification()
					&& !(event.sparesHelp() && effect.helpsTarget())) {
				if (effect instanceof GEHealingEffect healing) {
					healing.keepUntrackedRegenerationOnStop();
				}
				power.userStandEffects.removeEffect(effect);
			}
		}
		var possessors = LivingComponentPossession.getEntitiesPossessing(target);
		if (possessors != null) {
			for (LivingComponentPossession possession : List.copyOf(possessors)) {
				if (possession.isStandPossession() && !event.isCastersOwn(possession.getPossessor())
						&& !ANGELO_ROCK_POSSESSION.equals(possession.possessionType)) {
					possession.stopPossession();
				}
			}
		}
		EntityComponentController controller = EntityComponentController.getCurrentController(target);
		if (controller != null && controller.isStandControl() && !event.isCastersOwn(controller.getControllingEntity())) {
			EntityComponentController.setControlTarget(controller.getControllingEntity(), null, null);
		}
		LivingEntity grabber = LivingComponentGrab.getEntityGrabbing(target);
		if (grabber != null && !event.isCastersOwn(grabber)) {
			LivingComponentGrab grab = ComponentUtil.getExistingDataOrNull(grabber, ModDataAttachmentTypes.LIVING_GRAB);
			if (grab != null && grab.isStandGrab()) {
				grab.setGrabTarget(null);
				event.protectLanding(target);
			}
		}
		releaseTargetCarriers(event, target);
		removeEffects(target, effect -> isLegacyStandOnlyEffect(event, target, effect)
				&& !StandStatusOrigins.hasTrackedEffect(target, effect));
		StandStatusOrigins.clear(target, event::isProtectedOwner, event.sparesHelp());
		TimeStopState timeStop = ComponentUtil.getExistingDataOrNull(event.getLevel(), ModDataAttachmentTypes.TIME_STOP);
		if (timeStop != null && !event.sparesHelp()) {
			timeStop.releaseTargetFromOtherStandStops(target, event::isProtectedOwner);
		}
		if (event.getLandingsToProtect().contains(target) && target.hasEffect(MobEffects.SLOW_FALLING)) {
			target.resetFallDistance();
		}
		else {
			protectLandings(event.getLandingsToProtect());
		}
		releaseTargetKidnapping(event, target);
	}

	private static boolean isLegacyStandOnlyEffect(StandNullificationEvent event, LivingEntity target, Holder<MobEffect> effect) {
		return effect.is(ModStatusEffects.MISSHAPEN_ARMS) || effect.is(ModStatusEffects.MISSHAPEN_FACE)
				|| effect.is(ModStatusEffects.MISSHAPEN_LEGS)
				|| (effect.is(ModStatusEffects.SENSORY_OVERLOAD) && !isCastersLifeShot(event, target));
	}

	private static void releaseTargetCarriers(StandNullificationEvent event, LivingEntity target) {
		Entity vehicle = target.getVehicle();
		if (vehicle instanceof CrazyDEyeOfEnderInsideEntity || vehicle instanceof CrazyDFireworkInsideEntity) {
			var owner = CrazyDLeaveObjectPunchEffect.getCarrierOwner(vehicle);
			if (owner != null && !event.isProtectedOwner(owner)) {
				target.stopRiding();
				if (vehicle.getPassengers().isEmpty()) {
					vehicle.discard();
				}
				event.protectLanding(target);
			}
		}
		// An attachment may be restored independently of its position, so resolve the actual victim before removing it.
		List<DamagingEntity> attached = new ArrayList<>();
		for (Entity entity : event.getLevel().getAllEntities()) {
			if (entity instanceof MRRedBindEntity bind && bind.isAttachedTo(target)) {
				attached.add(bind);
			}
			else if (entity instanceof HGStringEntity string && string.isAttachedTo(target)) {
				attached.add(string);
			}
			else if (entity instanceof HGGrappleEntity grapple && grapple.isAttachedTo(target)) {
				attached.add(grapple);
			}
		}
		for (DamagingEntity projectile : attached) {
			if (projectile.getOwner() == null || event.isCastersOwn(projectile)) {
				continue;
			}
			if (projectile instanceof HGGrappleEntity grapple) {
				grapple.releaseAttachedTarget(target);
			}
			else {
				projectile.discard();
			}
			event.protectLanding(target);
		}
	}

	private static void releaseTargetKidnapping(StandNullificationEvent event, LivingEntity target) {
		if (MrPresidentPlayerRooms.isRoomDimension(target)) {
			var server = event.getLevel().getServer();
			var rooms = MrPresidentRoomStateOwner.get(server);
			var room = rooms.findRoomByEntity(target.getUUID());
			if (room != null && !event.isProtectedOwner(room.turtleUuid())
					&& rooms.kidnapTicksLeft(room.turtleUuid(), target.getUUID()) > 0) {
				rooms.endKidnapping(server, room.turtleUuid(), target.getUUID());
			}
		}
	}

	// every user in the level: a Stand effect counts where its target is, wherever its user stands (owner Q1)
	private static List<LivingEntity> livingEntities(ServerLevel level) {
		List<LivingEntity> living = new ArrayList<>();
		for (Entity entity : level.getAllEntities()) {
			if (entity instanceof LivingEntity livingEntity) {
				living.add(livingEntity);
			}
		}
		return living;
	}

	static void endStandEffects(StandNullificationEvent event, List<LivingEntity> living) {
		for (LivingEntity user : living) {
			if (user.isRemoved() || event.isCaster(user)) {
				continue;
			}
			// every Stand slot of the user (StandSlots), slot 0 first
			for (StandPower power : StandSlots.powers(user)) {
				List<StandEffectInstance> ending = new ArrayList<>();
				for (StandEffectInstance effect : power.userStandEffects.getEffects()) {
					if (!effect.isStopped() && effect.endsOnNullification() && affectsRange(event, effect, user)) {
						ending.add(effect);
					}
				}
				// at once, by its stop(), so that what it held is let go before the answers below look
				for (StandEffectInstance effect : ending) {
					power.userStandEffects.removeEffect(effect);
				}
			}
		}
	}

	// owner Q1: the effect's target, its user only for an effect without one
	static boolean affectsRange(StandNullificationEvent event, StandEffectInstance effect, LivingEntity user) {
		if (effect.getTargetUUID() == null) {
			return event.isInRange(user);
		}
		Entity target = effect.getTarget();
		if (target == null) {
			target = event.getLevel().getEntity(effect.getTargetUUID());
		}
		return target != null && event.isInRange(target);
	}

	static void releasePossessions(StandNullificationEvent event, List<LivingEntity> living) {
		releasePossessions(event, living, event::isInRange);
	}

	private static void releasePossessions(StandNullificationEvent event, List<LivingEntity> living, Predicate<Entity> affects) {
		for (LivingEntity possessor : living) {
			Entity target = LivingComponentPossession.getEntityPossessedBy(possessor);
			if (target == null || possessor.isRemoved() || event.isCastersOwn(possessor) || !affects.test(target)) {
				continue;
			}
			LivingComponentPossession possession = possessor.getData(ModDataAttachmentTypes.ENTITY_POSSESSION.get());
			boolean pillarmanHide = LivingComponentPossession.PILLARMAN_HIDE_IN_ENTITY.equals(possession.possessionType);
			// An Angelo Rock is reality. Ordinary nullification answers Stand possessions.
			if (target instanceof AngeloRockEntity || ANGELO_ROCK_POSSESSION.equals(possession.possessionType)
					|| (pillarmanHide ? !event.isContact() : !isStandOrStandUser(possessor))) {
				continue;
			}
			possession.stopPossession();
			event.protectLanding(possessor);
		}
	}

	static void releaseControls(StandNullificationEvent event, List<LivingEntity> living) {
		for (LivingEntity controller : living) {
			Entity target = EntityComponentController.getControlTarget(controller);
			if (target == null || controller.isRemoved() || !isStandOrStandUser(controller)
					|| event.isCastersOwn(controller) || !event.isInRange(target)) {
				continue;
			}
			// a user who steers his own Stand drives his Stand and holds no one
			if (target instanceof StandEntity stand && StandUtil.getStandUser(stand) == StandUtil.getStandUser(controller)) {
				continue;
			}
			EntityComponentController component = ComponentUtil.getExistingDataOrNull(controller,
					ModDataAttachmentTypes.CONTROLLER);
			if (component != null) {
				component.stopControlling();
			}
		}
	}

	static void releaseGrabs(StandNullificationEvent event, List<LivingEntity> living) {
		for (LivingEntity grabber : living) {
			LivingEntity grabbed = LivingComponentGrab.getEntityGrabbedBy(grabber);
			if (grabbed == null || grabber.isRemoved() || event.isCastersOwn(grabber) || !event.isInRange(grabbed)) {
				continue;
			}
			grabber.getData(ModDataAttachmentTypes.LIVING_GRAB.get()).setGrabTarget(null);
			event.protectLanding(grabbed);
		}
	}

	/*
	 * Before the projectiles go (a discarded rapier never comes back): another user's Silver Chariot in range puts its armor
	 * back on, and a rapier it launched comes back to it, as a fresh summon has both (R773, by the G1 rules). Neither
	 * gives a cooldown back.
	 */
	static void answerSilverChariot(StandNullificationEvent event, List<LivingEntity> living) {
		for (SCRapierEntity rapier : event.getLevel().getEntitiesOfClass(SCRapierEntity.class, event.getRegion(),
				rapier -> rapier.isAlive() && !event.isCastersOwn(rapier))) {
			if (rapier.getOwner() instanceof StandEntity stand && stand.isAlive() && stand.getUser() != null) {
				LivingEntity user = stand.getUser();
				SilverChariotState.get(user).setHasRapier(true);
				stand.refreshSilverChariotStateAfterMutation(user);
				rapier.discard();
			}
		}
		for (LivingEntity user : living) {
			if (user.isRemoved() || event.isCaster(user)) {
				continue;
			}
			for (StandPower power : StandSlots.powers(user)) {
				StandEntity stand = power.getSummonedStandEntity();
				if (stand == null || !SILVER_CHARIOT.equals(stand.getStandType()) || !event.isInRange(stand)) {
					continue;
				}
				SilverChariotState state = SilverChariotState.get(user);
				if (!state.hasArmor()) {
					state.setHasArmor(true);
					state.setArmoredStats(null);
					stand.refreshSilverChariotStateAfterMutation(user);
				}
			}
		}
	}

	static void discardProjectiles(StandNullificationEvent event) {
		ServerLevel level = event.getLevel();
		List<DamagingEntity> projectiles = level.getEntitiesOfClass(DamagingEntity.class, event.getRegion(),
				projectile -> projectile.isAlive() && isAnotherUsersStandProjectile(event, projectile));
		for (DamagingEntity projectile : projectiles) {
			projectile.discard();
		}
	}

	// owner-less ones stay (Q9), so do the non-Stand powers' (Q8, by the exempt tag)
	static boolean isAnotherUsersStandProjectile(StandNullificationEvent event, DamagingEntity projectile) {
		LivingEntity owner = projectile.getOwner();
		return owner != null && !event.isCastersOwn(owner)
				&& !projectile.getType().is(ModEntityTypeTags.NULLIFICATION_EXEMPT)
				&& isStandOrStandUser(owner);
	}

	// the core's own Stands' rows that no generic answer reaches
	static void answerCoreStands(StandNullificationEvent event) {
		ServerLevel level = event.getLevel();
		AABB region = event.getRegion();
		for (MRDetectorEntity detector : level.getEntitiesOfClass(MRDetectorEntity.class, region,
				detector -> detector.isAlive() && !event.isCastersOwn(detector.getOwnerEntity()))) {
			detector.discard();
		}
		// Crazy Diamond's eye of ender and firework with a creature inside: they keep no owner, and only that punch makes them
		List<Entity> carriers = new ArrayList<>();
		carriers.addAll(level.getEntitiesOfClass(CrazyDEyeOfEnderInsideEntity.class, region, Entity::isAlive));
		carriers.addAll(level.getEntitiesOfClass(CrazyDFireworkInsideEntity.class, region, Entity::isAlive));
		for (Entity carrier : carriers) {
			for (Entity passenger : List.copyOf(carrier.getPassengers())) {
				passenger.stopRiding();
				if (passenger instanceof LivingEntity livingPassenger) {
					event.protectLanding(livingPassenger);
				}
			}
			carrier.discard();
		}
		for (LivingEntity living : level.getEntitiesOfClass(LivingEntity.class, region,
				entity -> entity.isAlive() && !event.isCaster(entity))) {
			MisshapenEffect.cure(living);
			if (living.hasEffect(ModStatusEffects.SENSORY_OVERLOAD) && !isCastersLifeShot(event, living)) {
				living.removeEffect(ModStatusEffects.SENSORY_OVERLOAD);
			}
		}
	}

	private static boolean isCastersLifeShot(StandNullificationEvent event, LivingEntity target) {
		GELifeshotState state = ComponentUtil.getExistingDataOrNull(target, ModDataAttachmentTypes.GE_LIFESHOT_STATE);
		return state != null && event.isCaster(state.getShooter());
	}

	// owner decision 3: the players' every effect but the caster's; decision 1: the hostile creatures' buffs
	static void clearStatusEffects(StandNullificationEvent event) {
		TimeStopState timeStops = ComponentUtil.getExistingDataOrNull(event.getLevel(), ModDataAttachmentTypes.TIME_STOP);
		for (LivingEntity living : event.getLevel().getEntitiesOfClass(LivingEntity.class, event.getRegion(),
				entity -> entity.isAlive() && !event.isCaster(entity))) {
			boolean clearAll = living instanceof Player;
			if (clearAll || (living instanceof Enemy && !event.isCastersOwn(living))) {
				removeEffects(living, effect -> {
					if (!clearAll && effect.value().getCategory() != MobEffectCategory.BENEFICIAL) {
						return false;
					}
					if (StandStatusOrigins.keepProtected(living, effect, event::isProtectedOwner) != null) return false;
					// The movement effect belongs to the owner of the protected stop.
					return !effect.is(ModStatusEffects.TIME_STOP) || timeStops == null
							|| timeStops.getInstances().stream().noneMatch(instance -> instance.userId() == living.getId()
									&& (instance.absolute() || resistsStandNullification(instance)));
				});
			}
		}
	}

	// each as LivingEntity#removeAllEffects ends it (its remove event, then its end), from a copy: one end may change another
	private static void removeEffects(LivingEntity living, Predicate<Holder<MobEffect>> which) {
		for (Holder<MobEffect> effect : List.copyOf(living.getActiveEffectsMap().keySet())) {
			if (which.test(effect)) {
				living.removeEffect(effect);
			}
		}
	}

	// after the status clear, which would take the Slow Falling away again
	static void protectLandings(Set<LivingEntity> landings) {
		for (LivingEntity living : landings) {
			if (!living.isAlive()) {
				continue;
			}
			living.resetFallDistance();
			if (!living.onGround() && living.level().noCollision(living,
					living.getBoundingBox().expandTowards(0.0D, -SAFE_FALL, 0.0D))) {
				living.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, LANDING_TICKS, 0, false, false, true));
			}
		}
	}

	private static boolean isStandOrStandUser(LivingEntity entity) {
		return entity instanceof StandEntity || StandSlots.holdsAnyStand(entity);
	}
}
