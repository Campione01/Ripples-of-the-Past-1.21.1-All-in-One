package rotp.core.subsystems.fate;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import javax.annotation.Nullable;

import rotp.core.api.fate.FateKinds;
import rotp.core.api.fate.FateNode;
import rotp.core.powersystem.standpower.entity.StandEntity;

import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.TraceableEntity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * The lasting nodes of {@link FateKinds#ATTACK_EVADED}: from its tick each awaits the first attack on its subject from
 * its attacker, and makes that one attack do nothing to him. A shot passes through him for its flight, a blow lands on
 * nothing (no damage, knockback, hurt flash or wear; vanilla's swing at nothing is heard), a blast does not touch him.
 * The real subject is never moved. One attack only: whatever comes after it, and from anybody else, lands as it would.
 */
final class EvasionGuards {
	/** How far from the subject's box a new shot's path must pass, over how many ticks, to be one aimed at him. */
	private static final double AIMED_WITHIN = 3.0;
	private static final int AIM_TICKS = 40;
	private static final int DEFAULT_WINDOW = 20;

	static final class Guard {
		final LedgerSessionImpl session;
		final FateNode node;
		final UUID subject;
		final UUID attacker;
		final long awaitUntil;
		final int flight;
		final Set<UUID> shots = new HashSet<>(2);
		long shotTick = -1L;
		long harmlessUntil = -1L;
		long evadingTick = -1L;

		Guard(LedgerSessionImpl session, FateNode node, UUID subject, UUID attacker, long now) {
			this.session = session;
			this.node = node;
			this.subject = subject;
			this.attacker = attacker;
			int window = node.payload().contains(FateKinds.WINDOW) ? node.payload().getInt(FateKinds.WINDOW) : DEFAULT_WINDOW;
			this.awaitUntil = now + Math.max(0, window);
			this.flight = Math.max(1, node.payload().getInt("Flight"));
		}

		boolean awaiting(long now) {
			return shots.isEmpty() && evadingTick < 0L && now <= awaitUntil;
		}

		// the attack it took is still under way in this tick
		boolean evading(long now) {
			return evadingTick == now;
		}
	}

	private final List<Guard> guards = new ArrayList<>();

	boolean any() {
		return !guards.isEmpty();
	}

	static boolean takes(FateNode node) {
		return node.kind().equals(FateKinds.ATTACK_EVADED) && node.payload().hasUUID("Attacker");
	}

	void arm(LedgerSessionImpl session, LivingEntity subject, FateNode node, long now) {
		guards.add(new Guard(session, node, subject.getUUID(), node.payload().getUUID("Attacker"), now));
	}

	List<Guard> guards() {
		return List.copyOf(guards);
	}

	/** A shot or a cast entering the level: the attacker's first one at the subject in the window is the attack. */
	void joined(Entity entity, long now) {
		if (!(entity instanceof Projectile) && !(entity instanceof TraceableEntity)) {
			return;
		}
		for (Guard guard : guards) {
			if (!AttackOrigin.from(entity, guard.attacker) || entity.getUUID().equals(guard.attacker)) {
				continue;
			}
			if (guard.shotTick == now) {
				// a volley or a row of fangs made in the same tick is one attack
				guard.shots.add(entity.getUUID());
			}
			else if (guard.awaiting(now) && aimedAt(entity, guard)) {
				guard.shots.add(entity.getUUID());
				guard.shotTick = now;
				guard.harmlessUntil = now + guard.flight;
			}
		}
	}

	/** Whether a shot's impact on this entity is to pass through it. */
	boolean passesThrough(Projectile projectile, Entity hit, long now) {
		for (Guard guard : guards) {
			if (!guard.subject.equals(hit.getUUID())) {
				continue;
			}
			if (guard.shots.contains(projectile.getUUID()) && now <= guard.harmlessUntil) {
				return true;
			}
			if (guard.awaiting(now) && AttackOrigin.from(projectile, guard.attacker)) {
				// a shot that was in flight before the window, or not aimed at him at its start, is his attack all the same
				guard.shots.add(projectile.getUUID());
				guard.shotTick = now;
				guard.harmlessUntil = now + guard.flight;
				return true;
			}
		}
		return false;
	}

	/** Whether a damage on this entity is the evaded attack. A blow that finds nothing is heard. */
	boolean evades(LivingEntity victim, DamageSource source, long now) {
		for (Guard guard : guards) {
			if (!guard.subject.equals(victim.getUUID())) {
				continue;
			}
			Entity direct = source.getDirectEntity();
			if (direct != null && guard.shots.contains(direct.getUUID()) && now <= guard.harmlessUntil) {
				return true;
			}
			if ((guard.awaiting(now) || guard.evading(now)) && AttackOrigin.from(source, guard.attacker)) {
				if (!guard.evading(now)) {
					guard.evadingTick = now;
					if (direct != null && (direct.getUUID().equals(guard.attacker) || direct instanceof StandEntity)) {
						victim.level().playSound(null, victim.getX(), victim.getY(), victim.getZ(),
								SoundEvents.PLAYER_ATTACK_NODAMAGE, SoundSource.PLAYERS, 1.0F, 1.0F);
					}
				}
				return true;
			}
		}
		return false;
	}

	/** Whether a blast's push on this entity is part of the evaded attack. */
	boolean evadesBlast(Entity victim, Explosion explosion, long now) {
		Entity direct = explosion.getDirectSourceEntity();
		Entity indirect = explosion.getIndirectSourceEntity();
		for (Guard guard : guards) {
			if (!guard.subject.equals(victim.getUUID())) {
				continue;
			}
			if (direct != null && guard.shots.contains(direct.getUUID()) && now <= guard.harmlessUntil) {
				return true;
			}
			if ((guard.awaiting(now) || guard.evading(now))
					&& (AttackOrigin.from(direct, guard.attacker) || AttackOrigin.from(indirect, guard.attacker))) {
				guard.evadingTick = now;
				return true;
			}
		}
		return false;
	}

	/** Whether an effect a source gives this entity is part of the evaded attack (a witch's potion, a cloud). */
	boolean evadesEffect(LivingEntity victim, @Nullable Entity source, long now) {
		if (source == null) {
			return false;
		}
		for (Guard guard : guards) {
			if (!guard.subject.equals(victim.getUUID())) {
				continue;
			}
			if (guard.shots.contains(source.getUUID()) && now <= guard.harmlessUntil) {
				return true;
			}
			if ((guard.awaiting(now) || guard.evading(now)) && AttackOrigin.from(source, guard.attacker)) {
				guard.evadingTick = now;
				return true;
			}
		}
		return false;
	}

	/** At the tick's end: an attack that was evaded is done with, a window with none is void. */
	void tick(long now) {
		for (Iterator<Guard> iterator = guards.iterator(); iterator.hasNext();) {
			Guard guard = iterator.next();
			boolean evaded = guard.evadingTick >= 0L && now > guard.evadingTick
					|| !guard.shots.isEmpty() && now > guard.harmlessUntil;
			boolean missed = guard.shots.isEmpty() && guard.evadingTick < 0L && now > guard.awaitUntil;
			if (evaded || missed) {
				iterator.remove();
				guard.session.guardDone(evaded);
			}
		}
	}

	/** The session ended, or its subject is out of it: his evasions go with it. */
	void drop(LedgerSessionImpl session, @Nullable UUID subject) {
		for (Iterator<Guard> iterator = guards.iterator(); iterator.hasNext();) {
			Guard guard = iterator.next();
			if (guard.session == session && (subject == null || subject.equals(guard.subject))) {
				iterator.remove();
				session.guardDone(false);
			}
		}
	}

	void clear() {
		guards.clear();
	}

	// a mob's shot at the one it targets, or one whose path passes near him
	private static boolean aimedAt(Entity shot, Guard guard) {
		Entity owner = shot instanceof Projectile projectile ? projectile.getOwner()
				: shot instanceof TraceableEntity traceable ? traceable.getOwner() : null;
		if (owner instanceof Mob mob && mob.getTarget() != null && guard.subject.equals(mob.getTarget().getUUID())) {
			return true;
		}
		Entity subject = shot.level() instanceof net.minecraft.server.level.ServerLevel level ? level.getEntity(guard.subject) : null;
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
