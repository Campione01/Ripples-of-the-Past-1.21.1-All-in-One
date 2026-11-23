package rotp.core.subsystems.fate;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import javax.annotation.Nullable;

import rotp.core.api.fate.FateKinds;
import rotp.core.api.fate.FateNode;
import rotp.core.powersystem.standpower.entity.StandEntity;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.TraceableEntity;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * The lasting nodes of {@link FateKinds#ATTACK_EVADED}: from the tick after it is armed each awaits the first attack on
 * its subject from its attacker, and makes that one attack instance do nothing to him (owner's rule: one dodge). The
 * instance is the one damage transaction of a blow or a Stand's move; a blast by its identity, its damage and its push
 * together; a shot or a cast by its UUID, harmless to him for as long as it is there (a volley only when its parts left
 * together toward him); a thrown potion by its UUID, its splash and its cloud. A shot binds when it joins the level
 * aimed at him, and only if it is really added; primed TNT binds at its blast. A beneficial effect never spends a dodge.
 * The real subject is never moved; a blow that lands on nothing is heard.
 */
final class EvasionGuards {
	/** A new shot is aimed at him when its path passes this near his box within so many ticks. */
	private static final double AIMED_WITHIN = 3.0;
	private static final int AIM_TICKS = 40;
	/** A shot bound to a dodge is harmless to him while it is there, a minute at most. */
	private static final int SHOT_SHIELD_TICKS = 1200;
	private static final int DEFAULT_WINDOW = 20;

	enum State { AWAITING, PENDING_JOIN, BOUND }

	static final class Guard {
		final LedgerSessionImpl session;
		final FateNode node;
		final UUID subject;
		final UUID attacker;
		final long armedAt;
		long awaitUntil;
		State state = State.AWAITING;
		boolean counted;
		/** The attack it took, when that is no shot: a blast, a declared attack, one damage transaction. */
		@Nullable Object instance;
		long boundAt = -1L;
		final Set<UUID> shots = new HashSet<>(2);
		long shieldUntil = -1L;

		Guard(LedgerSessionImpl session, FateNode node, UUID subject, UUID attacker, long now) {
			this.session = session;
			this.node = node;
			this.subject = subject;
			this.attacker = attacker;
			this.armedAt = now;
			int window = node.payload().contains(FateKinds.WINDOW) ? node.payload().getInt(FateKinds.WINDOW) : DEFAULT_WINDOW;
			this.awaitUntil = now + Math.max(0, window);
		}

		boolean awaiting(long now) {
			return state == State.AWAITING && now > armedAt && now <= awaitUntil;
		}

		boolean holds(Object key) {
			return state != State.AWAITING && (key.equals(instance) || key instanceof UUID shot && shots.contains(shot));
		}
	}

	// whether a dodge holds this attack (a join still to be confirmed holds it too: the shot is confirmed when it leaves
	// destroyed or is found at the tick's end, R3-05)
	private static boolean takes(Guard guard, Object key) {
		return guard.holds(key);
	}

	private final FateRuntime runtime;
	private final List<Guard> guards = new ArrayList<>();

	EvasionGuards(FateRuntime runtime) {
		this.runtime = runtime;
	}

	boolean any() {
		return !guards.isEmpty();
	}

	static boolean takes(FateNode node) {
		return node.kind().equals(FateKinds.ATTACK_EVADED) && node.payload().hasUUID("Attacker");
	}

	void arm(LedgerSessionImpl session, LivingEntity subject, FateNode node, long now) {
		guards.add(new Guard(session, node, subject.getUUID(), node.payload().getUUID("Attacker"), now));
	}

	/** Whether an awaiting dodge of this subject for this attacker was armed before that moment. */
	boolean awaitsBefore(UUID subject, UUID attacker, long armedAt, long now) {
		for (Guard guard : guards) {
			if (guard.subject.equals(subject) && guard.attacker.equals(attacker) && guard.awaiting(now) && guard.armedAt < armedAt) {
				return true;
			}
		}
		return false;
	}

	// ---- the attack's forms

	/** Before any listener hears of a hit: whether it is an attack a dodge evades. */
	boolean evadesHit(LivingEntity victim, DamageSource source, Object transaction, long now) {
		Object key = AttackInstances.keyOf(source, transaction);
		for (Guard guard : guards) {
			if (guard.subject.equals(victim.getUUID()) && takes(guard, key)) {
				return true;
			}
		}
		for (Guard guard : guards) {
			if (guard.subject.equals(victim.getUUID()) && guard.awaiting(now) && AttackOrigin.from(source, guard.attacker)
					&& !runtime.carried.awaitsBefore(guard.subject, guard.attacker, guard.armedAt, now)) {
				bind(guard, key, now);
				Entity direct = source.getDirectEntity();
				if (direct != null && (direct.getUUID().equals(guard.attacker) || direct instanceof StandEntity)) {
					victim.level().playSound(null, victim.getX(), victim.getY(), victim.getZ(),
							SoundEvents.PLAYER_ATTACK_NODAMAGE, SoundSource.PLAYERS, 1.0F, 1.0F);
				}
				return true;
			}
		}
		return false;
	}

	/**
	 * A shot or a cast is added to the level. Everything an attacker adds in the tick a dodge took his attack is that one
	 * cast or volley (a row of fangs, a multishot), as the room has it (R3-03). Otherwise the attacker's first one aimed at
	 * the subject in a window is the attack, and it binds one dodge: the earliest armed of that attacker's (R3-02). A cloud
	 * is known by the potion that left it (R3-04).
	 */
	void joined(Entity entity, long now) {
		AttackInstances.joined(entity);
		if (!(entity instanceof Projectile) && !(entity instanceof TraceableEntity) || entity instanceof PrimedTnt
				|| entity instanceof LivingEntity) {
			return;
		}
		UUID key = AttackInstances.shotKey(entity, null);
		if (key == null) {
			return;
		}
		Set<Guard> took = new HashSet<>();
		for (Guard guard : guards) {
			if (guard.state != State.AWAITING && guard.instance == null && guard.boundAt == now
					&& AttackOrigin.from(entity, guard.attacker) && !entity.getUUID().equals(guard.attacker)) {
				guard.shots.add(key);
				took.add(guard);
			}
		}
		Map<UUID, Map<UUID, Guard>> earliest = new HashMap<>();
		for (Guard guard : guards) {
			if (guard.awaiting(now) && AttackOrigin.from(entity, guard.attacker) && !entity.getUUID().equals(guard.attacker)
					&& !tookFor(took, guard) && aimedAt(entity, guard)
					&& !runtime.carried.awaitsBefore(guard.subject, guard.attacker, guard.armedAt, now)) {
				earliest.computeIfAbsent(guard.subject, subject -> new HashMap<>()).merge(guard.attacker, guard,
						(had, next) -> next.armedAt < had.armedAt ? next : had);
			}
		}
		for (Map<UUID, Guard> byAttacker : earliest.values()) {
			for (Guard guard : byAttacker.values()) {
				guard.state = State.PENDING_JOIN;
				guard.shots.add(key);
				guard.boundAt = now;
				guard.shieldUntil = now + SHOT_SHIELD_TICKS;
			}
		}
	}

	// whether this shot already went to a dodge of the same subject and attacker
	private static boolean tookFor(Set<Guard> took, Guard guard) {
		for (Guard bound : took) {
			if (bound.subject.equals(guard.subject) && bound.attacker.equals(guard.attacker)) {
				return true;
			}
		}
		return false;
	}

	/**
	 * A shot or a cloud left the level. One that was there and is destroyed confirms its join (R3-05). A potion whose cloud
	 * lingers keeps its key held until the cloud is gone too (R3-04).
	 */
	void left(Entity entity) {
		UUID gone = entity.getUUID();
		UUID potion = AttackInstances.potionOf(gone);
		AttackInstances.left(entity);
		if (entity.getRemovalReason() == null || !entity.getRemovalReason().shouldDestroy()) {
			return;
		}
		for (Guard guard : guards) {
			if (guard.state == State.PENDING_JOIN && guard.shots.contains(gone)) {
				guard.state = State.BOUND;
				count(guard, true);
			}
			if (guard.state == State.BOUND && guard.instance == null) {
				if (!AttackInstances.hasCloudOf(gone)) {
					guard.shots.remove(gone);
				}
				if (potion != null && !AttackInstances.hasCloudOf(potion) && FateRuntime.findIn(runtime.server, potion) == null) {
					guard.shots.remove(potion);
				}
			}
		}
	}

	/** Whether a shot's impact on this entity is to pass through it. */
	boolean passesThrough(Projectile projectile, Entity hit, long now) {
		UUID shot = AttackInstances.shotKey(projectile, null);
		if (shot == null) {
			return false;
		}
		for (Guard guard : guards) {
			if (guard.subject.equals(hit.getUUID()) && takes(guard, shot)) {
				return true;
			}
		}
		for (Guard guard : guards) {
			if (guard.subject.equals(hit.getUUID()) && guard.awaiting(now) && AttackOrigin.from(projectile, guard.attacker)
					&& !runtime.carried.awaitsBefore(guard.subject, guard.attacker, guard.armedAt, now)) {
				// a shot in flight before the window, or not aimed at him at its start: the first to reach him is the attack
				bind(guard, shot, now);
				return true;
			}
		}
		return false;
	}

	/** Whether a blast's push on this entity is part of the evaded attack. */
	boolean evadesBlast(Entity victim, Explosion explosion, long now) {
		// a blast a shot set off is part of that shot: a dodge that holds the shot holds its push (R3-01)
		Object key = AttackInstances.blastKey(explosion);
		for (Guard guard : guards) {
			if (guard.subject.equals(victim.getUUID()) && takes(guard, key)) {
				return true;
			}
		}
		for (Guard guard : guards) {
			if (guard.subject.equals(victim.getUUID()) && guard.awaiting(now) && AttackOrigin.from(explosion, guard.attacker)
					&& !runtime.carried.awaitsBefore(guard.subject, guard.attacker, guard.armedAt, now)) {
				bind(guard, key, now);
				return true;
			}
		}
		return false;
	}

	/** Whether an effect given to this entity is part of the evaded attack. A beneficial effect is never an attack. */
	boolean evadesEffect(LivingEntity victim, MobEffectInstance effect, @Nullable Entity source, long now) {
		if (effect.getEffect().value().getCategory() != MobEffectCategory.HARMFUL) {
			return false;
		}
		Object key = AttackInstances.keyOfEffect(source, new Object());
		for (Guard guard : guards) {
			if (guard.subject.equals(victim.getUUID()) && takes(guard, key)) {
				return true;
			}
		}
		Entity origin = key instanceof UUID shot ? FateRuntime.findIn(victim.getServer(), shot) : source;
		if (origin == null) {
			origin = source;
		}
		for (Guard guard : guards) {
			if (guard.subject.equals(victim.getUUID()) && guard.awaiting(now) && origin != null
					&& AttackOrigin.from(origin, guard.attacker)
					&& !runtime.carried.awaitsBefore(guard.subject, guard.attacker, guard.armedAt, now)) {
				bind(guard, key, now);
				return true;
			}
		}
		return false;
	}

	private void bind(Guard guard, Object key, long now) {
		guard.state = State.BOUND;
		guard.boundAt = now;
		if (key instanceof UUID shot) {
			guard.shots.add(shot);
			guard.shieldUntil = now + SHOT_SHIELD_TICKS;
		}
		else {
			guard.instance = key;
		}
		count(guard, true);
	}

	private void count(Guard guard, boolean evaded) {
		if (!guard.counted) {
			guard.counted = true;
			guard.session.guardDone(evaded);
		}
	}

	// ---- the tick's end

	/**
	 * After every hit of the tick: a shot that was never added gives the dodge back; a blow's or a blast's dodge is over;
	 * a shot's protection ends with the shot; a window with no attack is void. A time stop that holds the subject pauses
	 * his window.
	 */
	void tick(long now) {
		for (Iterator<Guard> iterator = guards.iterator(); iterator.hasNext();) {
			Guard guard = iterator.next();
			switch (guard.state) {
				case PENDING_JOIN -> {
					boolean added = false;
					for (UUID shot : guard.shots) {
						added |= FateRuntime.findIn(runtime.server, shot) != null;
					}
					if (added) {
						guard.state = State.BOUND;
						count(guard, true);
					}
					else {
						guard.state = State.AWAITING;
						guard.shots.clear();
						guard.boundAt = -1L;
					}
				}
				case BOUND -> {
					if (guard.instance != null ? now > guard.boundAt
							: guard.shots.isEmpty() || now > guard.shieldUntil && !lingers(guard)) {
						iterator.remove();
					}
					continue;
				}
				default -> { }
			}
			if (guard.state == State.AWAITING) {
				if (runtime.heldByTimeStop(guard.subject)) {
					guard.awaitUntil++;
				}
				else if (now >= guard.awaitUntil) {
					iterator.remove();
					count(guard, false);
				}
			}
		}
	}

	/** The session ended by a cause, or its subject is out of it or dead: his dodges go with it. */
	void drop(LedgerSessionImpl session, @Nullable UUID subject) {
		for (Iterator<Guard> iterator = guards.iterator(); iterator.hasNext();) {
			Guard guard = iterator.next();
			if (guard.session == session && (subject == null || subject.equals(guard.subject))) {
				iterator.remove();
				count(guard, false);
			}
		}
	}

	void clear() {
		guards.clear();
	}

	List<Guard> guards() {
		return List.copyOf(guards);
	}

	// a potion it holds still has its cloud there: the cloud is protected for its whole life
	private static boolean lingers(Guard guard) {
		for (UUID shot : guard.shots) {
			if (AttackInstances.hasCloudOf(shot)) {
				return true;
			}
		}
		return false;
	}

	// a mob's shot at the one it targets, or one whose path passes near him
	private boolean aimedAt(Entity shot, Guard guard) {
		Entity owner = shot instanceof Projectile projectile ? projectile.getOwner()
				: shot instanceof TraceableEntity traceable ? traceable.getOwner() : null;
		if (owner instanceof Mob mob && mob.getTarget() != null && guard.subject.equals(mob.getTarget().getUUID())) {
			return true;
		}
		Entity subject = shot.level() instanceof ServerLevel level ? level.getEntity(guard.subject) : null;
		if (subject == null) {
			return false;
		}
		AABB near = subject.getBoundingBox().inflate(AIMED_WITHIN);
		Vec3 at = shot.position();
		Vec3 speed = shot.getDeltaMovement();
		double gravity = shot.getGravity();
		for (int tick = 0; tick <= AIM_TICKS; tick++) {
			if (near.contains(at)) {
				return true;
			}
			at = at.add(speed);
			speed = speed.scale(0.99).subtract(0.0, gravity, 0.0);
		}
		return false;
	}
}
