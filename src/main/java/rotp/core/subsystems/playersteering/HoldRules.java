package rotp.core.subsystems.playersteering;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

import javax.annotation.Nullable;

import rotp.core.api.control.PlayerSteering.Claim;
import rotp.core.api.control.PlayerSteering.Refusal;
import rotp.core.api.entity.PlayerVessels;
import rotp.core.api.power.PowerEffectImmunity;
import rotp.core.api.power.PowerEffectImmunity.Intent;
import rotp.core.api.power.PowerEffectImmunity.Kind;
import rotp.core.api.power.PowerEffectImmunity.Query;
import rotp.core.api.power.PowerEffectImmunity.Verdict;
import rotp.core.powersystem.standpower.StandUtil;
import rotp.core.subsystems.entity_possessionv2.LivingComponentPossession;
import rotp.core.subsystems.entity_puppetcontrol.EntityComponentController;
import rotp.core.util.functions.DamageUtil;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;

/** Whether a mind may have a player's body: the same answer at the taking and in every tick of the hold. Server thread. */
final class HoldRules {
	private static volatile Map<ResourceLocation, Predicate<ServerPlayer>> holders = Map.of();

	private HoldRules() {}

	static synchronized void registerHolder(ResourceLocation owner, Predicate<ServerPlayer> holds) {
		Map<ResourceLocation, Predicate<ServerPlayer>> all = new LinkedHashMap<>(holders);
		if (all.putIfAbsent(owner, holds) != null) {
			throw new IllegalStateException("Duplicate holder of players: " + owner);
		}
		holders = Collections.unmodifiableMap(all);
	}

	/**
	 * @param own the running hold of this very claim, which is not in its own way; null when it is asked for the first time
	 * @return null if nothing stands against it
	 */
	@Nullable
	static Refusal refusal(ServerPlayer body, Claim claim, @Nullable PlayerHold own) {
		if (isGone(body) || body.isCreative() || body.isSpectator() || claim.mind() != null && claim.mind().isRemoved()) {
			return Refusal.OUT_OF_REACH;
		}
		LivingEntity mind = claim.mind() != null ? StandUtil.getStandUser(claim.mind()) : null;
		if (mind == body) {
			return Refusal.ITSELF;
		}
		// team mates are left alone also where their team lets them hurt each other
		if (mind instanceof Player player && (player.isAlliedTo(body) || !player.canHarmPlayer(body)
				|| !DamageUtil.isNotFriendlyFire(player, body))) {
			return Refusal.PROTECTED;
		}
		if (PowerEffectImmunity.isProtected(body) && PowerEffectImmunity.test(new Query(body, mind, null, claim.source(),
				Kind.CONTROL, Intent.HARMFUL, false, null)) != Verdict.PASS) {
			return Refusal.IMMUNE;
		}
		PlayerHold current = HeldPlayer.holdOf(body);
		if (current != null && current != own && !(claim.isFull() && !current.claim().isFull())) {
			return Refusal.STEERED;
		}
		if (isHeldByAnotherPower(body, mind)) {
			return Refusal.HELD;
		}
		return claim.isFull() && isAway(body) ? Refusal.AWAY : null;
	}

	/** Dead, or without a client that hears of it. */
	static boolean isGone(ServerPlayer body) {
		return body.isRemoved() || !body.isAlive() || body.hasDisconnected()
				|| body.connection == null || !body.connection.isAcceptingMessages();
	}

	/** Asleep, carried by something, or with their hands and eyes in another body. */
	static boolean isAway(ServerPlayer body) {
		return body.isSleeping() || body.isPassenger() || EntityComponentController.getControlTarget(body) != null;
	}

	private static boolean isHeldByAnotherPower(ServerPlayer body, @Nullable LivingEntity mind) {
		if (PlayerVessels.isBound(body) || LivingComponentPossession.isPossessingSomeone(body)
				|| holders.values().stream().anyMatch(holds -> holds.test(body))) {
			return true;
		}
		Set<LivingComponentPossession> inside = LivingComponentPossession.getEntitiesPossessing(body);
		if (inside != null && inside.stream().map(LivingComponentPossession::getPossessor).anyMatch(somebody ->
				somebody.isAlive() && (mind == null || !(somebody instanceof LivingEntity being) || StandUtil.getStandUser(being) != mind))) {
			return true;
		}
		EntityComponentController reins = EntityComponentController.getCurrentController(body);
		LivingEntity holder = reins != null ? reins.getControllingEntity() : null;
		return holder != null && holder.isAlive() && StandUtil.getStandUser(holder) != mind;
	}
}
