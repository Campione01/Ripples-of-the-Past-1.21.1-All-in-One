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

import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.neoforged.neoforge.common.damagesource.DamageContainer;

/**
 * Deaths, injuries and effects carried by their attacker ({@link FateKinds#CARRIED_BY}), as one damage transaction.
 *
 * <p>Armed at a tick's end, a carry waits for the attacker's blows from the next tick on, through its window's last tick.
 * A blow of the attacker (himself, his Stand, what he shot or owns, by UUID) on the subject that still takes a positive
 * amount after the defences and the earlier listeners is proposed at {@code LivingDamageEvent.Pre}, priority LOW: its
 * amount becomes the fated result's (an injury's blow leaves the recorded health, a death's is lethal). The LOWEST
 * listeners (Bites the Dust's hold) see that effective amount. The proposal is confirmed at {@code Post} when the blow
 * took a positive amount, and the carry is finalised once; a blow another listener zeroed or cancelled leaves it waiting.
 * A fated death keeps fate's policy: no totem undoes it, and it is the blow's own one death. The later parts of a blow the
 * carry was finalised on (a declared attack) take nothing more.</p>
 *
 * <p>With no such blow, at the end of the window's last tick: while the attacker is there (alive, in the subject's level,
 * within its follow range of him, and allowed to harm him) the result is dealt as his blow, through the whole damage
 * transaction (a shield of another mod, a cinematic, a team's peace stops it); otherwise it is void. A time stop that
 * holds the subject pauses the window.</p>
 */
final class CarriedResults {
	private static final int DEFAULT_WINDOW = 30;
	/** How near an attacker with no follow range must be to deal it at the window's end: a bow's reach. */
	private static final double REACH_WITHOUT_FOLLOW_RANGE = 64.0;

	enum State { AWAITING, EFFECT_LANDED, DONE }

	static final class Carry {
		final LedgerSessionImpl session;
		final FateNode node;
		final UUID subject;
		final UUID attacker;
		final long armedAt;
		long until;
		State state = State.AWAITING;
		boolean counted;

		Carry(LedgerSessionImpl session, FateNode node, UUID subject, long now) {
			this.session = session;
			this.node = node;
			this.subject = subject;
			this.attacker = node.payload().getUUID(FateKinds.CARRIED_BY);
			this.armedAt = now;
			int window = node.payload().contains(FateKinds.WINDOW) ? node.payload().getInt(FateKinds.WINDOW) : DEFAULT_WINDOW;
			this.until = now + Math.max(0, window);
		}

		boolean awaiting(long now) {
			return state == State.AWAITING && now > armedAt && now <= until;
		}

		boolean damaging() {
			return node.kind().equals(FateKinds.INJURY) || node.kind().equals(FateKinds.DEATH);
		}
	}

	/** What fate proposed for a blow: the carry, its attack, its subject, the health it is to leave and the amount it set. */
	private record Proposal(Carry carry, Object instance, LivingEntity victim, float target, float amount) {}

	private final FateRuntime runtime;
	private final List<Carry> carries = new ArrayList<>();
	/** The blow each subject is taking now, with what fate proposed for it (Post names no transaction, only its subject). */
	private final Map<LivingEntity, Proposal> proposed = new IdentityHashMap<>();
	/** Subjects whose blow being taken now carries their fated death. */
	private final Set<UUID> lethal = new HashSet<>();
	/** The attacks a carry was finalised on this tick, by key, with their subject: their later parts take nothing more. */
	private final Map<Object, UUID> finalised = new HashMap<>();
	/** The carry whose fallback blow is being dealt now. */
	@Nullable private Carry delivering;
	/** A blow that delivered its carry: the hurt cooldown is the fated amount (read when the blow's hurt returns). */
	private final Map<LivingEntity, Float> fatedHurt = new IdentityHashMap<>();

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

	boolean delivering() {
		return delivering != null;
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

	// ---- the blow

	@Nullable
	private Carry carrying(LivingEntity victim, DamageSource source, long now) {
		if (delivering != null && delivering.subject.equals(victim.getUUID())) {
			return delivering;
		}
		Carry first = null;
		for (Carry carry : carries) {
			if (carry.subject.equals(victim.getUUID()) && carry.damaging() && carry.awaiting(now)
					&& AttackOrigin.from(source, carry.attacker) && AttackOrigin.permitted(runtime.server, carry.attacker, victim)
					&& !runtime.evasions.awaitsBefore(carry.subject, carry.attacker, carry.armedAt, now)
					&& (first == null || carry.armedAt < first.armedAt)) {
				first = carry;
			}
		}
		return first;
	}

	/** Whether a hit on the subject is one a carry waits for: its outcome is fate's. A pure question. */
	boolean awaits(LivingEntity victim, DamageSource source, long now) {
		return carrying(victim, source, now) != null || isFinalisedPart(victim, source);
	}

	private boolean isFinalisedPart(LivingEntity victim, DamageSource source) {
		Object open = AttackInstances.current();
		return open != null && victim.getUUID().equals(finalised.get(open));
	}

	/** Pre, priority LOW: the blow's amount becomes the fated result's. */
	void propose(LivingEntity victim, DamageContainer container, long now) {
		DamageSource source = container.getSource();
		Object key = AttackInstances.keyOf(source, container);
		if (victim.getUUID().equals(finalised.get(key))) {
			// a later part of the attack that carried his fate: the fated result stands
			container.setNewDamage(0.0F);
			return;
		}
		if (container.getNewDamage() <= 0.0F) {
			return;
		}
		Carry carry = carrying(victim, source, now);
		if (carry == null) {
			return;
		}
		float amount;
		float target;
		if (carry.node.kind().equals(FateKinds.DEATH)) {
			target = 0.0F;
			amount = victim.getHealth() + victim.getAbsorptionAmount() + 1.0F;
			lethal.add(victim.getUUID());
		}
		else {
			target = Math.max(1.0F, FateApplier.scaledHealth(victim, carry.node.payload()));
			amount = victim.getHealth() > target ? victim.getHealth() - target + victim.getAbsorptionAmount() : 0.0F;
		}
		container.setNewDamage(amount);
		if (amount <= 0.0F) {
			// he stands at or below the fated health already: the blow lands as fate has it, taking nothing
			finalise(carry, key, victim);
			return;
		}
		proposed.put(victim, new Proposal(carry, key, victim, target, amount));
	}

	/** Post: a blow that took a positive amount delivered its carry; one that took nothing leaves it waiting. */
	void confirm(LivingEntity victim, float taken, boolean held) {
		Proposal proposal = proposed.remove(victim);
		if (proposal == null || proposal.carry.state == State.DONE) {
			return;
		}
		// delivered only if what came of the blow, after every listener, is the fated result (R3-06): he died (or a later
		// listener held his death), or he stands at the recorded health; else the carry waits for the next blow or the
		// window's end, which bring him to it
		LivingEntity victimNow = proposal.victim;
		boolean death = proposal.carry.node.kind().equals(FateKinds.DEATH);
		boolean reached = held || (death ? victimNow.isDeadOrDying() : Math.abs(victimNow.getHealth() - proposal.target) <= 0.01F);
		if (!reached || held || !death) {
			lethal.remove(victimNow.getUUID());
		}
		if (reached) {
			finalise(proposal.carry, proposal.instance, victimNow);
			if (!held) {
				fatedHurt.put(victimNow, proposal.amount);
			}
		}
	}

	/** The amount a blow that just delivered a carry is to leave as the hurt cooldown's (R3-07); null for none. */
	@Nullable
	Float takeFatedHurt(LivingEntity victim) {
		return fatedHurt.isEmpty() ? null : fatedHurt.remove(victim);
	}

	/** The totem check of a fated death: no totem answers it, once (R3-06). */
	boolean takeDeath(LivingEntity victim) {
		return lethal.remove(victim.getUUID());
	}

	/** A listener after fate held the blow's death (Bites the Dust): the carried result happened as that held death. */
	void held(LivingEntity victim) {
		confirm(victim, 0.0F, true);
	}

	private void finalise(Carry carry, Object key, LivingEntity victim) {
		carry.state = State.DONE;
		carries.remove(carry);
		finalised.put(key, victim.getUUID());
		// the real blow is what the recorders hear (FateRecorder): it is recorded as what it did, once
		count(carry, true);
	}

	boolean carriesDeath(LivingEntity victim) {
		return lethal.contains(victim.getUUID());
	}

	// ---- an effect

	/** An effect the attacker's attack really gives the subject (new, or stronger than his) lands a carried effect. */
	void afflicted(LivingEntity victim, MobEffectInstance given, @Nullable MobEffectInstance had, @Nullable Entity source, long now) {
		if (source == null || given.getEffect().value().getCategory() != MobEffectCategory.HARMFUL
				|| had != null && !(given.getAmplifier() > had.getAmplifier()
						|| given.getAmplifier() == had.getAmplifier() && given.getDuration() > had.getDuration())) {
			return;
		}
		Object key = AttackInstances.keyOfEffect(source, new Object());
		Entity origin = key instanceof UUID shot ? FateRuntime.findIn(runtime.server, shot) : source;
		for (Carry carry : carries) {
			if (carry.subject.equals(victim.getUUID()) && carry.node.kind().equals(FateKinds.EFFECT_GAINED) && carry.awaiting(now)
					&& AttackOrigin.from(origin != null ? origin : source, carry.attacker)
					&& AttackOrigin.permitted(runtime.server, carry.attacker, victim)) {
				carry.state = State.EFFECT_LANDED;
				return;
			}
		}
	}

	// ---- the tick's end

	/** After every hit of the tick: landed effects are given; windows whose last tick this was are dealt or void. */
	void tick(long now) {
		lethal.clear();
		finalised.clear();
		proposed.clear();
		fatedHurt.clear();
		// settled one by one outside the walk: a blow dealt here can end other carries (a death drops them)
		List<Carry> due = new ArrayList<>();
		for (Carry carry : carries) {
			if (carry.state == State.EFFECT_LANDED) {
				due.add(carry);
			}
			else if (runtime.heldByTimeStop(carry.subject) || runtime.heldByTimeStop(carry.attacker)) {
				// a subject or an attacker held in a time stop: the window waits for them (R3-08)
				carry.until++;
			}
			else if (now >= carry.until || !(runtime.find(carry.subject) instanceof LivingEntity living) || living.isDeadOrDying()) {
				due.add(carry);
			}
		}
		for (Carry carry : due) {
			if (!carries.remove(carry)) {
				continue;
			}
			LivingEntity subject = runtime.find(carry.subject) instanceof LivingEntity living ? living : null;
			if (subject == null || subject.isDeadOrDying()) {
				count(carry, false);
			}
			else if (carry.state == State.EFFECT_LANDED) {
				if (giveEffect(carry, subject)) {
					count(carry, true);
				}
				else if (now < carry.until) {
					// another policy refused the fated effect: it waits on for the attacker's next attack or the window's end
					carry.state = State.AWAITING;
					carries.add(carry);
				}
				else {
					count(carry, false);
				}
			}
			else {
				count(carry, present(carry, subject) && fallback(carry, subject));
			}
		}
	}

	// the result as the attacker's blow: through the whole damage transaction, so whatever stops a real blow stops it
	private boolean fallback(Carry carry, LivingEntity subject) {
		Entity attacker = runtime.find(carry.attacker);
		if (!carry.damaging()) {
			return giveEffect(carry, subject);
		}
		DamageSource source = attacker instanceof Player player ? subject.damageSources().playerAttack(player)
				: subject.damageSources().mobAttack((LivingEntity) attacker);
		subject.invulnerableTime = 0;
		delivering = carry;
		try {
			subject.hurt(source, 1.0F);
		}
		finally {
			delivering = null;
			proposed.clear();
		}
		return carry.state == State.DONE;
	}

	private boolean giveEffect(Carry carry, LivingEntity subject) {
		CompoundTag payload = carry.node.payload();
		ResourceLocation id = ResourceLocation.tryParse(payload.getString("Effect"));
		Holder<MobEffect> effect = id != null ? BuiltInRegistries.MOB_EFFECT.getHolder(id).orElse(null) : null;
		if (effect == null) {
			return false;
		}
		Entity attacker = runtime.find(carry.attacker);
		delivering = carry;
		try {
			boolean given = subject.addEffect(new MobEffectInstance(effect, payload.getInt("Duration"), payload.getInt("Amplifier"),
					payload.getBoolean("Ambient"), payload.getBoolean("Visible"), payload.getBoolean("ShowIcon")), attacker);
			return given;
		}
		finally {
			delivering = null;
		}
	}

	// the attacker can still deal it: alive, in his level, as near as it can attack from, and allowed to harm him
	private boolean present(Carry carry, LivingEntity subject) {
		Entity attacker = runtime.find(carry.attacker);
		// a spectator strikes nobody: he is not there (R3-08)
		if (!(attacker instanceof LivingEntity living) || !living.isAlive() || living.level() != subject.level()
				|| living.isSpectator() || !AttackOrigin.permitted(runtime.server, carry.attacker, subject)) {
			return false;
		}
		AttributeInstance follow = living.getAttribute(Attributes.FOLLOW_RANGE);
		double range = follow != null ? follow.getValue() : REACH_WITHOUT_FOLLOW_RANGE;
		return living.distanceToSqr(subject) <= range * range;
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
		proposed.clear();
		lethal.clear();
		finalised.clear();
	}
}
