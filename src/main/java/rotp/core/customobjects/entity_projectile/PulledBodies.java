package rotp.core.customobjects.entity_projectile;

import java.util.HashSet;
import java.util.Set;

import javax.annotation.Nullable;

import rotp.core.api.entity.SteeredMotion;
import rotp.core.api.time.EntityTimeRates;
import rotp.core.api.time.TimeFlowMotion;
import rotp.core.mechanics.ImmobilizeEffect;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.subsystems.time.TimeFlowPlayerActions;

import net.minecraft.core.Holder;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.phys.Vec3;

/**
 * Whom one string or bind draws to its owner, as 1.16's OwnerBoundProjectileEntity did (dragTarget): each tick a motion that is
 * taken back in the next. Used on both sides alike, since a player is moved by their own client alone.
 */
public final class PulledBodies {
	private final Set<Entity> pulled = new HashSet<>();
	@Nullable private LivingEntity puller;

	/**
	 * Draws the target, or what it rides, by {@code motion} in this tick, in blocks; not whoever is proof against it.
	 *
	 * @param puller whose string it is, or their Stand
	 */
	public void pull(@Nullable LivingEntity puller, Entity target, Vec3 motion) {
		Entity body = target.getRootVehicle();
		this.puller = puller;
		if (SteeredMotion.isProof(body, puller)) {
			return;
		}
		pullBody(body, motion);
		if (body instanceof StandEntity stand && stand.getUser() != null) {
			// 1.16 did so twice: a Stand that is held in place comes at twice the speed
			pullBody(body, motion);
		}
	}

	private void pullBody(Entity body, Vec3 motion) {
		if (body instanceof LivingEntity living && isHeldInPlace(living)) {
			// the effect sets the body's motion to 0 before the body moves by it
			body.move(MoverType.PLAYER, atRateOf(living, motion, true));
			return;
		}
		if (body instanceof LivingEntity living && TimeFlowPlayerActions.motionRate(living) != 1.0F) {
			TimeFlowMotion.setImpulse(living, motion);
		}
		else {
			body.setDeltaMovement(atRateOf(body, motion, false));
		}
		pulled.add(body);
		SteeredMotion.tellClients(body);
		SteeredMotion.tellWhoeverBelievesToBeProof(body, puller);
	}

	private static boolean isHeldInPlace(LivingEntity body) {
		for (Holder<MobEffect> effect : body.getActiveEffectsMap().keySet()) {
			if (effect.value() instanceof ImmobilizeEffect immobilize && immobilize.resetsDeltaMovement()) {
				return true;
			}
		}
		return false;
	}

	/**
	 * The motion at the body's own rate of time, where that is slower.
	 *
	 * @param bypassesEntityTick for a direct move, which the body's skipped ticks do not hold back
	 */
	public static Vec3 atRateOf(Entity body, Vec3 motion, boolean bypassesEntityTick) {
		if (!(body instanceof LivingEntity)) {
			return motion;
		}
		float rate = EntityTimeRates.rate(EntityTimeRates.Channel.MOTION, body);
		if (bypassesEntityTick) {
			rate = Math.min(rate, EntityTimeRates.rate(EntityTimeRates.Channel.BEING, body));
		}
		return rate < 1.0F ? motion.scale(rate) : motion;
	}

	/**
	 * Takes the last tick's motion back. At the start of each tick, and in onRemovedFromLevel: a client takes an entity out of
	 * its level without a call of remove. Whoever has become proof since keeps what motion they have.
	 */
	public void letGo() {
		pulled.forEach(body -> {
			if (!SteeredMotion.isProof(body, puller)) {
				body.setDeltaMovement(Vec3.ZERO);
			}
		});
		pulled.clear();
	}

	/** Leaves the last tick's motion to everybody else, such as the target's mount. */
	public void forgetAllBut(Entity target) {
		pulled.removeIf(body -> body != target);
	}
}
