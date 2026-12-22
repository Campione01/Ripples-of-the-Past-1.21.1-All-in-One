package rotp.core.impl.stands.hierophant;

import java.util.List;
import java.util.Set;

import javax.annotation.Nullable;

import rotp.core.api.power.AbilityRefusals;
import rotp.core.core.JojoMod;
import rotp.core.entityattachment.ComponentUtil;
import rotp.core.entityattachment.custom_effect.EntityCustomEffectType;
import rotp.core.event.RipplesAbilityKeyPressEvent;
import rotp.core.impl.stands._entitybase.StandEntityManualControlToggle;
import rotp.core.impl.stands.hierophant.HierophantPuppetAdmission.Refusal;
import rotp.core.init.ModDamageTypes;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.init.ModSoundEvents;
import rotp.core.init.ModSpecialActions;
import rotp.core.init.power.ModStandAbilities;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.ability.condition.ConditionCheck;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.StandUtil;
import rotp.core.powersystem.standpower.effect.StandEffectInstance;
import rotp.core.powersystem.standpower.effect.UserStandEffects;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.powersystem.standpower.entity.StandEntity.StandFlag;
import rotp.core.subsystems.entity_possessionv2.LivingComponentPossession;
import rotp.core.subsystems.entity_puppetcontrol.mob.SteeredMob;
import rotp.core.util.functions.DamageUtil;

import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import net.neoforged.neoforge.event.entity.EntityMountEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;

/**
 * Hierophant Green inside a body, from the moment it goes in until it is out again. The server keeps it and gives back all
 * of it at every end; a client only knows whose body it is.
 */
@EventBusSubscriber(modid = JojoMod.MOD_ID)
public class HierophantPuppetEffect extends StandEffectInstance {
	private static final String POSSESSION_TYPE = "hierophant";
	private static final float TEAR_DAMAGE = 6.0F;
	/** The body stops at the edge of Hierophant Green's range by itself; its user has to walk on this far to lose it. */
	private static final double RANGE_SLACK_BLOCKS = 1.0D;

	/** Why it ended, and what the user is told where they could not know it. */
	private enum End {
		/** Its user's own doing, the body's death, or the end of the Stand itself. */
		PLAIN(null),
		OUT_OF_REACH("too_far"),
		BODY_GONE("body_gone"),
		DRIVEN_OUT("driven_out"),
		/** Another Stand holds it now. */
		PULLED_OUT("driven_out");

		@Nullable private final Component message;

		End(@Nullable String textKey) {
			this.message = textKey != null ? Component.translatable("jojo.message.hierophant_puppet." + textKey) : null;
		}
	}

	private End end = End.PLAIN;
	private boolean tears;
	/** Hierophant Green while it is in the body; null before it went in and after it is out. */
	@Nullable private StandEntity inside;
	@Nullable private PuppetReins reins;
	@Nullable private HelplessBody ownBody;

	public HierophantPuppetEffect(EntityCustomEffectType<?> effectType) {
		super(effectType);
		needsTarget = true;
	}

	/** Nobody is inside after a load, so a puppet from an old save ends here. */
	@Override
	protected void start() {
		if (!level.isClientSide() && !goIn()) {
			remove();
		}
	}

	private boolean goIn() {
		LivingEntity user = getStandUser();
		LivingEntity body = getTargetLiving();
		StandEntity hierophant = getUserPower().getSummonedStandEntity();
		if (body == null || hierophant == null
				|| !LivingComponentPossession.tryPossess(hierophant, body, POSSESSION_TYPE)) {
			return false;
		}
		PuppetReins reins = PuppetReins.of(user, body);
		if (!reins.take()) {
			LivingComponentPossession.setPossessionTarget(hierophant, null, null);
			return false;
		}
		this.inside = hierophant;
		this.reins = reins;
		this.ownBody = new HelplessBody(user);
		hierophant.setCanFollowUser(false);
		hierophant.setManuallyControlled(true);
		return true;
	}

	@Override
	protected void tick() {
		if (level.isClientSide() || inside == null || reins == null) {
			return;
		}
		End reason = findReasonToEnd(inside);
		if (reason != null) {
			end = reason;
			remove();
			return;
		}
		boolean held = reins.isHeld();
		if (inside.getStandFlag(StandFlag.MANUAL_CONTROL) != held) {
			inside.setManuallyControlled(held);
		}
		if (held && ownBody != null && ownBody.hasGotIntoTrouble(getStandUser())) {
			steer(false);
		}
	}

	@Nullable
	private End findReasonToEnd(StandEntity hierophant) {
		LivingEntity user = getStandUser();
		LivingEntity body = getTargetLiving();
		if (hierophant.isRemoved() || getUserPower().getSummonedStandEntity() != hierophant
				|| isRetractingToUnsummon(hierophant)) {
			return End.PLAIN;
		}
		if (body == null || body.isRemoved() || body.level() != user.level()) {
			return End.BODY_GONE;
		}
		if (LivingComponentPossession.getEntityPossessedBy(hierophant) != body
				|| HierophantPuppetAdmission.isImmune(user, body)) {
			return End.DRIVEN_OUT;
		}
		double range = hierophant.getMaxRangeForMovement(user) + RANGE_SLACK_BLOCKS;
		return user.distanceToSqr(body) > range * range ? End.OUT_OF_REACH : null;
	}

	/** Its user calls it out of the body, unharmed or tearing its way out. */
	void comeOut(boolean tearing) {
		if (!isStopped()) {
			tears = tearing;
			remove();
		}
	}

	/**
	 * Another Stand's hand closes on this body: whoever hides in there is pulled out by the mouth and is what it holds.
	 * Server thread.
	 *
	 * @return Hierophant Green if it was inside and is not that Stand's own user's, or else the body
	 */
	public static LivingEntity pulledOut(LivingEntity body, StandEntity grabbing) {
		Set<LivingComponentPossession> hidden = LivingComponentPossession.getEntitiesPossessing(body);
		for (LivingComponentPossession somebody : hidden != null ? List.copyOf(hidden) : List.<LivingComponentPossession>of()) {
			LivingEntity user = somebody.getPossessor() instanceof HierophantGreenEntity hierophant ? hierophant.getUser() : null;
			HierophantPuppetEffect puppet = user != null && user != grabbing.getUser() ? of(user) : null;
			if (puppet != null && !puppet.isStopped() && puppet.inside == somebody.getPossessor()) {
				StandEntity hierophant = puppet.inside;
				puppet.end = End.PULLED_OUT;
				puppet.tears = true;
				puppet.getUserPower().userStandEffects.removeEffect(puppet);
				return hierophant;
			}
		}
		return body;
	}

	@Override
	protected void stop() {
		StandEntity hierophant = inside;
		if (hierophant == null || reins == null) {
			return;
		}
		LivingEntity user = getStandUser();
		LivingEntity body = getTargetLiving();
		boolean steered = hierophant.getStandFlag(StandFlag.MANUAL_CONTROL);
		boolean leavesByItself = hierophant.isBeingRetracted() || hasUnsummonAction(hierophant);
		inside = null;
		reins.letGo();
		hierophant.setManuallyControlled(false);
		LivingComponentPossession possession = ComponentUtil.getExistingDataOrNull(
				hierophant, ModDataAttachmentTypes.ENTITY_POSSESSION);
		if (possession != null) {
			possession.updatePosition();
			possession.stopPossession();
		}
		hierophant.setCanFollowUser(true);
		if (!leavesByItself && !hierophant.isRemoved() && getUserPower().getSummonedStandEntity() == hierophant) {
			// called out by its user it stays under their hand; whatever else ended it, they are back in their own body
			if (steered && end == End.PLAIN && user.isAlive() && hierophant.level() == user.level()) {
				StandEntityManualControlToggle.on(hierophant.level(), hierophant);
			}
			else if (end != End.PULLED_OUT) {
				hierophant.retract();
			}
			StandUtil.playStandEntitySound(hierophant, ModSoundEvents.HIEROPHANT_GREEN_TENTACLES, 1.0F, 1.0F);
		}
		if (tears && body != null) {
			tear(user, hierophant, body);
		}
		if (end.message != null && user instanceof ServerPlayer player) {
			player.displayClientMessage(end.message, true);
		}
	}

	private static void tear(LivingEntity user, StandEntity hierophant, LivingEntity body) {
		if (body.isAlive()) {
			DamageUtil.hurtThroughInvulTicks(body,
					DamageUtil.make(body.level(), ModDamageTypes.STAND_ATTACK, hierophant, user), TEAR_DAMAGE);
		}
	}

	@Override
	protected boolean shouldClearTarget(Entity target, @Nullable LivingEntity targetLiving) {
		if (super.shouldClearTarget(target, targetLiving)) {
			return true;
		}
		Entity.RemovalReason removalReason = target.getRemovalReason();
		return removalReason != null && removalReason.shouldDestroy();
	}

	private static boolean isRetractingToUnsummon(StandEntity hierophant) {
		return hierophant.isBeingRetracted() && hasUnsummonAction(hierophant);
	}

	private static boolean hasUnsummonAction(StandEntity hierophant) {
		EntityActionInstance action = hierophant.getCurStandAction();
		return action != null && action.ability == ModSpecialActions.STAND_UNSUMMON.get();
	}

	/** The user's eyes and keys go into the body, or back to their own; Hierophant Green stays inside either way. */
	private void steer(boolean steer) {
		if (inside == null || reins == null || reins.isHeld() == steer) {
			return;
		}
		LivingEntity user = getStandUser();
		if (steer) {
			LivingEntity body = getTargetLiving();
			boolean ridden = body != null && body.hasPassenger(Player.class::isInstance);
			if (body == null || ridden || !reins.take()) {
				ConditionCheck.sendActionFailedMessage(null, (ridden ? Refusal.RIDDEN : Refusal.IMMUNE).check(), user);
				return;
			}
			ownBody = new HelplessBody(user);
		}
		else {
			reins.letGo();
		}
		inside.setManuallyControlled(steer);
	}

	@Nullable
	private static HierophantPuppetEffect of(LivingEntity user) {
		return UserStandEffects.getEffectOfType(user, ModStandAbilities.EFFECT_HG_PUPPET.get()).orElse(null);
	}

	@SubscribeEvent
	public static void refuseOtherAbilitiesInsideAPuppet(FMLCommonSetupEvent event) {
		AbilityRefusals.register(JojoMod.resLoc("hierophant_puppet"), HierophantPuppetAbility::refuseInsideAPuppet);
	}

	@SubscribeEvent
	public static void onManualControlToggle(RipplesAbilityKeyPressEvent event) {
		Ability ability = event.getAbility();
		if (ability.abilityId.powerClass() == PowerClass.STAND && ability.name().equals("manual_control")) {
			LivingEntity user = event.getEntity();
			HierophantPuppetEffect puppet = of(user);
			if (puppet != null) {
				event.setCanceled(true);
				if (!user.level().isClientSide() && puppet.reins != null) {
					puppet.steer(!puppet.reins.isHeld());
				}
			}
		}
	}

	/** Whoever strikes the user's helpless body calls them back to it. */
	@SubscribeEvent
	public static void onUserStruck(LivingDamageEvent.Post event) {
		LivingEntity user = event.getEntity();
		Entity attacker = event.getSource().getEntity();
		if (!user.level().isClientSide() && attacker != null && attacker != user && StandPower.get(user) != null) {
			HierophantPuppetEffect puppet = of(user);
			if (puppet != null && !puppet.isStopped()) {
				puppet.steer(false);
			}
		}
	}

	/** A player on its back would take the reins from the one inside. */
	@SubscribeEvent
	public static void onPlayerMountsPuppet(EntityMountEvent event) {
		if (event.isMounting() && event.getEntityMounting() instanceof Player player
				&& SteeredMob.of(event.getEntityBeingMounted()) != null) {
			event.setCanceled(true);
			if (player instanceof ServerPlayer) {
				player.displayClientMessage(Component.translatable("jojo.message.hierophant_puppet.no_rider"), true);
			}
		}
	}
}
