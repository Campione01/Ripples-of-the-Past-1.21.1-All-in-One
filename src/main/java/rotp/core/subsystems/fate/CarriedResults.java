package rotp.core.subsystems.fate;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import javax.annotation.Nullable;

import rotp.core.api.fate.FateKinds;
import rotp.core.api.fate.FateNode;

import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.neoforge.common.damagesource.DamageContainer;

/**
 * Results carried by their attacker ({@link FateKinds#CARRIED_BY}): a capped injury, or a death.
 *
 * <p>Both are armed at a tick's end and wait for the attacker's attack (himself, his Stand, what he shot or owns, by UUID)
 * from the next tick on, through their window's last tick. With no such attack they are void: nothing is dealt in their
 * place. A time stop that holds the subject pauses the window.</p>
 *
 * <p>A capped injury ({@link FateKinds#CARRIED_DAMAGE}, King Crimson's Epitaph) is never a debt: the first attack of the
 * attacker to reach the subject takes it at the hit's start, whatever then becomes of the blow, and that one attack
 * instance deals at most the recorded damage, at {@code LivingDamageEvent.Pre} priority LOW. It never deals more than it
 * would by itself and never heals; what lessens the blow after it lessens it further.</p>
 *
 * <p>A carried death (none of Epitaph's: a fate of another source) is proposed on a blow of the attacker that still takes a
 * positive amount at Pre LOW: the amount is made lethal, and the LOWEST listeners (Bites the Dust's hold) see it. It is
 * delivered at {@code Post} if he died or a later listener held his death; otherwise it waits. No totem answers it, and
 * the later parts of its attack take nothing more.</p>
 */
final class CarriedResults {
	private static final int DEFAULT_WINDOW = 30;

	static final class Carry {
		final LedgerSessionImpl session;
		final FateNode node;
		final UUID subject;
		final UUID attacker;
		final long armedAt;
		final boolean death;
		final float cap;
		long until;
		boolean done;
		boolean counted;

		Carry(LedgerSessionImpl session, FateNode node, UUID subject, long now) {
			this.session = session;
			this.node = node;
			this.subject = subject;
			this.attacker = node.payload().getUUID(FateKinds.CARRIED_BY);
			this.armedAt = now;
			this.death = node.kind().equals(FateKinds.DEATH);
			this.cap = Math.max(0.0F, node.payload().getFloat(FateKinds.CARRIED_DAMAGE));
			int window = node.payload().contains(FateKinds.WINDOW) ? node.payload().getInt(FateKinds.WINDOW) : DEFAULT_WINDOW;
			this.until = now + Math.max(0, window);
		}

		boolean awaiting(long now) {
			return !done && now > armedAt && now <= until;
		}
	}

	/** What of a taken cap the rest of its attack instance may still deal to that subject. */
	private static final class Taken {
		final UUID subject;
		float left;

		Taken(UUID subject, float left) {
			this.subject = subject;
			this.left = left;
		}
	}

	/** What fate proposed for a blow carrying a death: the carry, its attack, its subject and the amount it set. */
	private record Proposal(Carry carry, Object instance, LivingEntity victim, float amount) {}

	private final FateRuntime runtime;
	private final List<Carry> carries = new ArrayList<>();
	/** The attack instances that took a cap in this tick, by key. */
	private final Map<Object, Taken> taken = new HashMap<>();
	/** The blow each subject is taking now, with the death fate proposed for it (Post names no transaction, only its subject). */
	private final Map<LivingEntity, Proposal> proposed = new IdentityHashMap<>();
	/** Subjects whose blow being taken now carries their fated death. */
	private final Set<UUID> lethal = new HashSet<>();
	/** The attacks a death was finalised on this tick, by key, with their subject: their later parts take nothing more. */
	private final Map<Object, UUID> finalised = new HashMap<>();
	/** A blow a carry set: the hurt cooldown it leaves is the amount it set (read when the blow's hurt returns, R3-07). */
	private final Map<LivingEntity, Float> setHurt = new IdentityHashMap<>();

	CarriedResults(FateRuntime runtime) {
		this.runtime = runtime;
	}

	boolean any() {
		return !carries.isEmpty();
	}

	/** A carried node this takes: a death, or an injury with the damage its vision recorded (its cap). */
	static boolean takes(FateNode node) {
		return node.payload().hasUUID(FateKinds.CARRIED_BY) && (node.kind().equals(FateKinds.DEATH)
				|| node.kind().equals(FateKinds.INJURY) && node.payload().contains(FateKinds.CARRIED_DAMAGE));
	}

	/** A node marked carried that is neither (an effect, an injury with no cap): it changes nothing, and is void. */
	static boolean carriesNothing(FateNode node) {
		return node.payload().hasUUID(FateKinds.CARRIED_BY) && !takes(node);
	}

	void arm(LedgerSessionImpl session, LivingEntity subject, FateNode node, long now) {
		carries.add(new Carry(session, node, subject.getUUID(), now));
	}

	/** Whether an awaiting carry of this subject for this attacker was armed before that moment. */
	boolean awaitsBefore(UUID subject, UUID attacker, long armedAt, long now) {
		for (Carry carry : carries) {
			if (carry.subject.equals(subject) && carry.attacker.equals(attacker) && carry.awaiting(now) && carry.armedAt < armedAt) {
				return true;
			}
		}
		return false;
	}

	@Nullable
	private Carry earliest(LivingEntity victim, DamageSource source, long now, boolean death) {
		Carry first = null;
		for (Carry carry : carries) {
			if (carry.death == death && carry.subject.equals(victim.getUUID()) && carry.awaiting(now)
					&& AttackOrigin.from(source, carry.attacker)
					&& (death ? AttackOrigin.permitted(runtime.server, carry.attacker, victim)
							: !runtime.evasions.awaitsBefore(carry.subject, carry.attacker, carry.armedAt, now))
					&& (first == null || carry.armedAt < first.armedAt)) {
				first = carry;
			}
		}
		return first;
	}

	// ---- a capped injury

	/** At the hit's start, after the dodges and before any listener: the attacker's first attack takes the earliest cap. */
	void take(LivingEntity victim, DamageSource source, Object transaction, long now) {
		Object key = AttackInstances.keyOf(source, transaction);
		if (taken.containsKey(key)) {
			return;
		}
		Carry first = earliest(victim, source, now, false);
		if (first != null) {
			carries.remove(first);
			first.done = true;
			taken.put(key, new Taken(victim.getUUID(), first.cap));
			count(first, true);
		}
	}

	// ---- the blow

	/** Pre, priority LOW: a capped attack deals at most what is left of its cap; a carried death makes the blow lethal. */
	void propose(LivingEntity victim, DamageContainer container, long now) {
		DamageSource source = container.getSource();
		Object key = AttackInstances.keyOf(source, container);
		Taken cap = taken.get(key);
		if (cap != null && cap.subject.equals(victim.getUUID())) {
			float dealt = Math.max(0.0F, Math.min(container.getNewDamage(), cap.left));
			container.setNewDamage(dealt);
			cap.left -= dealt;
			setHurt.put(victim, dealt);
			return;
		}
		if (victim.getUUID().equals(finalised.get(key))) {
			// a later part of the attack that carried his death: the fated result stands
			container.setNewDamage(0.0F);
			return;
		}
		if (container.getNewDamage() <= 0.0F) {
			return;
		}
		Carry carry = earliest(victim, source, now, true);
		if (carry == null) {
			return;
		}
		float amount = victim.getHealth() + victim.getAbsorptionAmount() + 1.0F;
		lethal.add(victim.getUUID());
		container.setNewDamage(amount);
		proposed.put(victim, new Proposal(carry, key, victim, amount));
	}

	/** Post: the carried death was delivered if he died, or a later listener held his death (R3-06); else it waits. */
	void confirm(LivingEntity victim, boolean held) {
		Proposal proposal = proposed.remove(victim);
		if (proposal == null || proposal.carry.done) {
			return;
		}
		LivingEntity victimNow = proposal.victim;
		boolean reached = held || victimNow.isDeadOrDying();
		if (!reached || held) {
			lethal.remove(victimNow.getUUID());
		}
		if (reached) {
			proposal.carry.done = true;
			carries.remove(proposal.carry);
			finalised.put(proposal.instance, victimNow.getUUID());
			count(proposal.carry, true);
			if (!held) {
				setHurt.put(victimNow, proposal.amount);
			}
		}
	}

	/** The amount a blow a carry set is to leave as the hurt cooldown's (R3-07); null for none. */
	@Nullable
	Float takeSetHurt(LivingEntity victim) {
		return setHurt.isEmpty() ? null : setHurt.remove(victim);
	}

	/** The totem check of a fated death: no totem answers it, once. */
	boolean takeDeath(LivingEntity victim) {
		return lethal.remove(victim.getUUID());
	}

	/** A listener after fate held the blow's death (Bites the Dust): the carried death happened as that held death. */
	void held(LivingEntity victim) {
		confirm(victim, true);
	}

	boolean carriesDeath(LivingEntity victim) {
		return lethal.contains(victim.getUUID());
	}

	// ---- the tick's end

	/** After every hit of the tick: a window whose last tick this was is void; nothing is dealt in its place. */
	void tick(long now) {
		lethal.clear();
		finalised.clear();
		proposed.clear();
		taken.clear();
		setHurt.clear();
		for (Iterator<Carry> iterator = carries.iterator(); iterator.hasNext();) {
			Carry carry = iterator.next();
			if (runtime.heldByTimeStop(carry.subject)) {
				carry.until++;
			}
			else if (now >= carry.until || !(runtime.find(carry.subject) instanceof LivingEntity living) || living.isDeadOrDying()) {
				iterator.remove();
				count(carry, false);
			}
		}
	}

	private void count(Carry carry, boolean applied) {
		if (!carry.counted) {
			carry.counted = true;
			carry.session.guardDone(applied);
		}
	}

	void drop(LedgerSessionImpl session, @Nullable UUID subject) {
		for (Iterator<Carry> iterator = carries.iterator(); iterator.hasNext();) {
			Carry carry = iterator.next();
			if (carry.session == session && (subject == null || subject.equals(carry.subject))) {
				iterator.remove();
				count(carry, false);
			}
		}
	}

	void clear() {
		carries.clear();
		taken.clear();
		proposed.clear();
		lethal.clear();
		finalised.clear();
		setHurt.clear();
	}
}
