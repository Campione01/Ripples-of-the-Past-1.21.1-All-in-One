package rotp.core.impl.stands.hierophant;

import java.util.Set;

import javax.annotation.Nullable;

import rotp.core.JojoModConfig;
import rotp.core.api.control.PlayerSteering;
import rotp.core.api.entity.BossLikeEntities;
import rotp.core.api.power.PowerEffectImmunity;
import rotp.core.api.power.PowerEffectImmunity.Intent;
import rotp.core.api.power.PowerEffectImmunity.Kind;
import rotp.core.api.power.PowerEffectImmunity.Query;
import rotp.core.api.power.PowerEffectImmunity.Verdict;
import rotp.core.init.power.ModStandAbilities;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.condition.ConditionCheck;
import rotp.core.powersystem.standpower.StandUtil;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.subsystems.entity_possessionv2.LivingComponentPossession;
import rotp.core.subsystems.entity_puppetcontrol.EntityComponentController;
import rotp.core.subsystems.entity_puppetcontrol.SteeredHarm;
import rotp.core.subsystems.target.ActionTargetRange;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;

/**
 * Whether Hierophant Green can go into somebody, answered in one place for the slot's look, the press, every tick of the
 * unravelling and the moment it goes in. A client leaves out what only the server knows (immunity, whose creature it is,
 * whether players may fight).
 */
final class HierophantPuppetAdmission {

	enum Refusal {
		NOBODY("puppet_nobody"),
		NO_BODY("puppet_no_body"),
		TOO_FAR("target_too_far"),
		STRONG_WILL("puppet_strong_will"),
		RIDDEN("puppet_ridden"),
		STAND_OUT("puppet_stand_out"),
		TAKEN("puppet_taken"),
		IMMUNE("puppet_immune"),
		NOT_YOURS("puppet_not_yours"),
		/** The server keeps players out of this. */
		NO_PLAYERS("puppet_no_players"),
		/** PvP is off, or they are a team mate or a friend. */
		NO_FOE("puppet_no_foe"),
		/** Somebody was in there not long ago. */
		ON_GUARD("puppet_on_guard"),
		/** Asleep, riding, or with their eyes in another body. */
		AWAY("puppet_away");

		private final ConditionCheck check;

		Refusal(String textKey) {
			this.check = ConditionCheck.createNegative(textKey);
		}

		ConditionCheck check() {
			return check;
		}
	}

	private HierophantPuppetAdmission() {}

	/** Null when Hierophant Green can go into the body; it asks and changes nothing. */
	@Nullable
	static Refusal refusal(LivingEntity user, @Nullable LivingEntity body) {
		if (body == null || !body.isAlive() || body == user) {
			return Refusal.NOBODY;
		}
		if (!hasSomethingToMove(body)) {
			return Refusal.NO_BODY;
		}
		if (!isWithinReach(user, body)) {
			return Refusal.TOO_FAR;
		}
		if (BossLikeEntities.is(body) || PlayerReins.isResolved(body)) {
			return Refusal.STRONG_WILL;
		}
		if (body.hasPassenger(Player.class::isInstance)) {
			return Refusal.RIDDEN;
		}
		if (PlayerReins.isGuardedByTheirStand(body)) {
			return Refusal.STAND_OUT;
		}
		if (isTaken(user, body)) {
			return Refusal.TAKEN;
		}
		if (isImmune(user, body)) {
			return Refusal.IMMUNE;
		}
		if (body instanceof Player player) {
			return refusalOfPlayer(user, player);
		}
		return user instanceof ServerPlayer player && body instanceof Mob mob
				&& SteeredHarm.isOfSomebodyTheyMayNotFight(player, mob) ? Refusal.NOT_YOURS : null;
	}

	// a Stand, an armour stand or a creature that is only for show has nothing inside that moves it, and nobody can take
	// hold of a creative player or a spectator
	private static boolean hasSomethingToMove(LivingEntity body) {
		return switch (body) {
			case Player player -> !player.isCreative() && !player.isSpectator();
			case Mob mob -> !mob.isNoAi();
			default -> false;
		};
	}

	@Nullable
	private static Refusal refusalOfPlayer(LivingEntity user, Player body) {
		if (user instanceof Player player && (player.isAlliedTo(body) || !player.canHarmPlayer(body))) {
			return Refusal.NO_FOE;
		}
		if (!(body instanceof ServerPlayer player)) {
			return null;
		}
		if (!JojoModConfig.getCommonConfigInstance(false).puppetOnPlayers.get()) {
			return Refusal.NO_PLAYERS;
		}
		PlayerSteering.Refusal refusal = PlayerSteering.ask(player, PlayerReins.claim(user));
		if (refusal != null) {
			return switch (refusal) {
				case OUT_OF_REACH -> Refusal.NO_BODY;
				case ITSELF -> Refusal.NOBODY;
				case PROTECTED -> Refusal.NO_FOE;
				case IMMUNE -> Refusal.IMMUNE;
				case STEERED, HELD -> Refusal.TAKEN;
				case AWAY -> Refusal.AWAY;
			};
		}
		return PlayerSteering.ticksSinceHeld(player) < PlayerReins.ON_GUARD_TICKS ? Refusal.ON_GUARD : null;
	}

	private static boolean isWithinReach(LivingEntity user, LivingEntity body) {
		return ActionTargetRange.isEntityWithinRange(ActionTargetRange.standPerformer(user), body,
				ActionTargetRange.scaledRangeSq(user, ActionTargetRange.DEFAULT_ENTITY_RANGE_SQ));
	}

	private static boolean isTaken(LivingEntity user, LivingEntity body) {
		StandEntity own = StandUtil.getSummonedStand(user);
		Set<LivingComponentPossession> inside = LivingComponentPossession.getEntitiesPossessing(body);
		if (inside != null && inside.stream().map(LivingComponentPossession::getPossessor)
				.anyMatch(somebody -> somebody != own && somebody.isAlive())) {
			return true;
		}
		EntityComponentController reins = EntityComponentController.getCurrentController(body);
		LivingEntity holder = reins != null ? reins.getControllingEntity() : null;
		return holder != null && holder != user && holder.isAlive();
	}

	static boolean isImmune(LivingEntity user, LivingEntity body) {
		return PowerEffectImmunity.isProtected(body)
				&& (isImmuneTo(user, body, Kind.CONTROL) || isImmuneTo(user, body, Kind.STATE));
	}

	private static boolean isImmuneTo(LivingEntity user, LivingEntity body, Kind kind) {
		return PowerEffectImmunity.test(new Query(body, user, PowerClass.STAND, ModStandAbilities.EFFECT_HG_PUPPET.getId(),
				kind, Intent.HARMFUL, false, null)) != Verdict.PASS;
	}
}
