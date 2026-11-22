package rotp.core.subsystems.fate;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.UUID;

import javax.annotation.Nullable;

import rotp.core.api.fate.FateKinds;
import rotp.core.api.fate.FateNode;
import rotp.core.subsystems.timestop.TimeStopState;

import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;

/**
 * Deaths, injuries and effects carried by their attacker ({@link FateKinds#CARRIED_BY}). From its tick each waits for
 * the first real damage on its subject from its attacker: that blow deals the recorded result. If none lands in the
 * window, the result is dealt at its end while the attacker is there to deal it (alive, in the subject's level, within
 * its follow range of him), and is void otherwise: an absent or dead attacker never strikes.
 */
final class CarriedResults {
	private static final int DEFAULT_WINDOW = 30;
	/** How near an attacker with no follow range must be to deal it at the window's end: a bow's reach. */
	private static final double REACH_WITHOUT_FOLLOW_RANGE = 64.0;

	static final class Carry {
		final LedgerSessionImpl session;
		final FateNode node;
		final UUID subject;
		final UUID attacker;
		final long until;
		/** The tick a blow of the attacker landed, after which a death or an effect is dealt; -1 before. */
		long landedTick = -1L;

		Carry(LedgerSessionImpl session, FateNode node, UUID subject, long now) {
			this.session = session;
			this.node = node;
			this.subject = subject;
			this.attacker = node.payload().getUUID(FateKinds.CARRIED_BY);
			int window = node.payload().contains(FateKinds.WINDOW) ? node.payload().getInt(FateKinds.WINDOW) : DEFAULT_WINDOW;
			this.until = now + Math.max(0, window);
		}
	}

	private final FateRuntime runtime;
	private final List<Carry> carries = new ArrayList<>();

	CarriedResults(FateRuntime runtime) {
		this.runtime = runtime;
	}

	boolean any() {
		return !carries.isEmpty();
	}

	static boolean takes(FateNode node) {
		return node.payload().hasUUID(FateKinds.CARRIED_BY) && (node.kind().equals(FateKinds.DEATH)
				|| node.kind().equals(FateKinds.INJURY) || node.kind().equals(FateKinds.EFFECT_GAINED));
	}

	void arm(LedgerSessionImpl session, LivingEntity subject, FateNode node, long now) {
		carries.add(new Carry(session, node, subject.getUUID(), now));
	}

	/**
	 * A blow on the subject is about to take health: the attacker's first one in the window deals the result. For an
	 * injury the blow's damage is set so that his health ends at the recorded value.
	 *
	 * @return the damage the blow deals now
	 */
	float landing(LivingEntity victim, DamageSource source, float damage, long now) {
		for (Iterator<Carry> iterator = carries.iterator(); iterator.hasNext();) {
			Carry carry = iterator.next();
			if (!carry.subject.equals(victim.getUUID()) || carry.landedTick >= 0L || now > carry.until
					|| !AttackOrigin.from(source, carry.attacker)) {
				continue;
			}
			if (carry.node.kind().equals(FateKinds.INJURY)) {
				iterator.remove();
				carry.session.guardDone(true);
				float target = Math.max(1.0F, FateApplier.scaledHealth(victim, carry.node.payload()));
				return victim.getHealth() > target ? victim.getHealth() - target + victim.getAbsorptionAmount() : 0.0F;
			}
			carry.landedTick = now;
			return damage;
		}
		return damage;
	}

	/** Whether a blow on the subject is one a carried result waits for: an answer to it would void what fate holds. */
	boolean awaits(LivingEntity victim, DamageSource source, long now) {
		for (Carry carry : carries) {
			if (carry.subject.equals(victim.getUUID()) && carry.landedTick < 0L && now <= carry.until
					&& AttackOrigin.from(source, carry.attacker)) {
				return true;
			}
		}
		return false;
	}

	/** An effect given to the subject by the attacker's attack lets a carried effect come with it. */
	void afflicted(LivingEntity victim, @Nullable Entity source, long now) {
		if (source == null) {
			return;
		}
		for (Carry carry : carries) {
			if (carry.subject.equals(victim.getUUID()) && carry.landedTick < 0L && now <= carry.until
					&& carry.node.kind().equals(FateKinds.EFFECT_GAINED) && AttackOrigin.from(source, carry.attacker)) {
				carry.landedTick = now;
			}
		}
	}

	/** At the tick's end: what a blow carried is dealt; a window that ran out is dealt by a present attacker, or void. */
	void tick(long now) {
		for (Carry carry : List.copyOf(carries)) {
			if (!carries.contains(carry)) {
				// settled meanwhile by a death this loop dealt
				continue;
			}
			boolean landed = carry.landedTick >= 0L;
			if (!landed && now <= carry.until) {
				continue;
			}
			Entity found = runtime.find(carry.subject);
			if (!(found instanceof LivingEntity subject) || subject.isDeadOrDying()) {
				done(carry, false);
				continue;
			}
			if (TimeStopState.shouldFreezeOnServer(subject)) {
				// held by a time stop: dealt at his release
				continue;
			}
			if (!landed && !present(carry, subject)) {
				done(carry, false);
				continue;
			}
			carries.remove(carry);
			boolean dealt = carry.session.bringAboutCarried(carry.node, subject, landed ? null : runtime.find(carry.attacker));
			carry.session.guardDone(dealt);
		}
	}

	private void done(Carry carry, boolean applied) {
		carries.remove(carry);
		carry.session.guardDone(applied);
	}

	// the attacker can still deal it: alive, in his level, and as near as it can attack from
	private boolean present(Carry carry, LivingEntity subject) {
		Entity attacker = runtime.find(carry.attacker);
		if (!(attacker instanceof LivingEntity living) || !living.isAlive() || living.level() != subject.level()) {
			return false;
		}
		AttributeInstance follow = living.getAttribute(Attributes.FOLLOW_RANGE);
		double range = follow != null ? follow.getValue() : REACH_WITHOUT_FOLLOW_RANGE;
		return living.distanceToSqr(subject) <= range * range;
	}

	void drop(LedgerSessionImpl session, @Nullable UUID subject) {
		for (Iterator<Carry> iterator = carries.iterator(); iterator.hasNext();) {
			Carry carry = iterator.next();
			if (carry.session == session && (subject == null || subject.equals(carry.subject))) {
				iterator.remove();
				session.guardDone(false);
			}
		}
	}

	void clear() {
		carries.clear();
	}
}
