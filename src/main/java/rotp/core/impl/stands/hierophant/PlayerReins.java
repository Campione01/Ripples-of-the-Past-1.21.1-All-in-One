package rotp.core.impl.stands.hierophant;

import javax.annotation.Nullable;

import rotp.core.api.control.PlayerSteering;
import rotp.core.api.control.PlayerSteering.Claim;
import rotp.core.api.control.PlayerSteering.EndReason;
import rotp.core.api.control.PlayerSteering.Lease;
import rotp.core.api.stand.StandSlots;
import rotp.core.impl.stands._entitybase.StandAbilityStamina;
import rotp.core.init.power.ModStandAbilities;
import rotp.core.mechanics.resolve.ResolveModeEffect;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.StandUtil;
import rotp.core.subsystems.entity_puppetcontrol.EntityComponentController;
import rotp.core.subsystems.entity_puppetcontrol.player.SteeredPlayer;

import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;

/**
 * Another player's body. Hierophant Green holds on to it for one bounded time, whether its user looks out of it or not, and
 * whoever's body it is can throw it out: by walking against it, by their own Stand, by an active Resolve. Server thread.
 */
final class PlayerReins implements PuppetReins {
	static final int STAY_TICKS = 200;
	private static final int STRUGGLE_TICKS = 60;
	/** So long after any mind was in there they let nobody in. */
	static final int ON_GUARD_TICKS = 600;
	private static final float STAMINA_PER_TICK = 1.0F;

	private final StandPower power;
	private final LivingEntity user;
	private final ServerPlayer body;
	@Nullable private Lease lease;

	PlayerReins(StandPower power, ServerPlayer body) {
		this.power = power;
		this.user = power.getUser();
		this.body = body;
	}

	static Claim claim(LivingEntity user) {
		return Claim.full(ModStandAbilities.EFFECT_HG_PUPPET.getId(), user, STAY_TICKS, STRUGGLE_TICKS, true, false);
	}

	/** Nothing gets into a body like this, and nothing stays in it. */
	static boolean isGuardedByTheirStand(LivingEntity body) {
		return StandSlots.powers(body).stream().anyMatch(power -> StandUtil.getSummonedStand(power) != null);
	}

	static boolean isResolved(LivingEntity body) {
		return ResolveModeEffect.getResolveEffectLvl(body) >= 0;
	}

	@Override
	public boolean take() {
		boolean goesIn = lease == null;
		if (goesIn ? PlayerSteering.ask(body, claim(user)) != null : lease.isOver()) {
			return false;
		}
		if (!EntityComponentController.tryControl(user, body, EntityComponentController.TYPE_PLAYER)) {
			return false;
		}
		if (goesIn) {
			lease = PlayerSteering.take(body, claim(user)).lease();
			if (lease == null) {
				letGo();
				return false;
			}
			body.displayClientMessage(Component.translatable("jojo.message.hierophant_puppet.inside_you"), true);
		}
		SteeredPlayer steered = SteeredPlayer.of(body);
		if (steered != null) {
			steered.walkBy(lease, () -> PuppetMouth.gleam(body, user));
		}
		return true;
	}

	@Override
	public void letGo() {
		if (isHeld()) {
			EntityComponentController.setControlTarget(user, null, null);
		}
	}

	@Override
	public boolean isHeld() {
		return EntityComponentController.getControlTarget(user) == body;
	}

	@Override
	public void end() {
		letGo();
		if (lease != null) {
			lease.end();
		}
	}

	@Nullable
	@Override
	public PuppetEnd findReasonToEnd() {
		if (lease == null) {
			return null;
		}
		if (isGuardedByTheirStand(body) || isResolved(body)) {
			return PuppetEnd.THROWN_OUT;
		}
		EndReason over = lease.endReason();
		if (over != null) {
			return switch (over) {
				case TIME -> PuppetEnd.TIME_UP;
				case STRUGGLE -> PuppetEnd.THROWN_OUT;
				case GONE -> PuppetEnd.BODY_GONE;
				case NOT_ALLOWED, DISPLACED, LET_GO -> PuppetEnd.DRIVEN_OUT;
			};
		}
		return StandAbilityStamina.consumeOrMessage((Ability) null, power, user, STAMINA_PER_TICK, true)
				? null : PuppetEnd.EXHAUSTED;
	}

	@Nullable
	@Override
	public Lease lease() {
		return lease;
	}
}
