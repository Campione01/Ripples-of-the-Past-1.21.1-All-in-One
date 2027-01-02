package rotp.addons.justice;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Predicate;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.Vec3;
import rotp.core.api.stand.StandUserSize;
import rotp.core.subsystems.target.ActionTargetRange;

/** Justice fog and puppets, owned by one server and used only on its main thread. */
public final class JusticeFogPuppet {
	public static final double RADIUS = 150.0;
	private static final int TICK_INTERVAL = 5;
	private static final int CLOUDS_PER_BURST = 500;
	private static final double LAUNCH_SPEED = 2.5;
	private static final float ALLY_HEALTH_THRESHOLD = 0.05F;
	private static final int RETALIATION_TICKS = 100;

	private final Set<UUID> enabled = new HashSet<>();
	// The reach the clients know of each fog, whose user can grow or shrink under it.
	private final Map<UUID, Float> sentReach = new HashMap<>();
	private final Map<UUID, Set<Mob>> allies = new HashMap<>();
	private final Map<UUID, Set<UUID>> releasedPuppets = new HashMap<>();
	private final Map<LivingEntity, Set<UUID>> injured = new IdentityHashMap<>();
	// What a puppet targeted before the fog first gave it a target; a null value is a puppet that had none.
	private final Map<Mob, LivingEntity> priorTargets = new IdentityHashMap<>();

	/** The fog around this caster, for the caster's size. */
	static double radius(ServerPlayer caster) {
		return RADIUS * StandUserSize.stand(caster).rangeScale();
	}

	public boolean enable(ServerPlayer caster) {
		return enabled.add(caster.getUUID());
	}

	/** Returns the new enabled state. Callers own the other Fog-dependent effects and sync. */
	public boolean toggle(ServerPlayer caster) {
		if (enable(caster)) return true;
		stop(caster.getUUID());
		return false;
	}

	public boolean isEnabled(UUID casterId) {
		return enabled.contains(casterId);
	}

	/** How many blocks this caster's fog reaches now, 0 without one. */
	float reach(ServerPlayer caster) {
		return isEnabled(caster.getUUID()) ? (float) radius(caster) : 0.0F;
	}

	/** Everybody who sees the caster was told the reach. */
	void reachSent(ServerPlayer caster) {
		sentReach.put(caster.getUUID(), reach(caster));
	}

	boolean hasUnsentReach(ServerPlayer caster) {
		return isEnabled(caster.getUUID()) && caster.serverLevel().getGameTime() % TICK_INTERVAL == 0
				&& !Float.valueOf(reach(caster)).equals(sentReach.get(caster.getUUID()));
	}

	/** Dismisses this caster's exact retained puppets on Fog off, death or logout. Not on recall. */
	public boolean stop(UUID casterId) {
		boolean wasEnabled = enabled.remove(casterId);
		releasedPuppets.remove(casterId);
		Set<Mob> retained = allies.remove(casterId);
		if (retained != null) {
			for (Mob ally : retained) {
				priorTargets.remove(ally);
				if (ally.isAlive()) ally.kill();
			}
		}
		return wasEnabled;
	}

	/**
	 * Ends this caster's fog without the kill, for a Stand nullification: the retained puppets live, and each one the fog
	 * had sent after something goes back to the target it had.
	 */
	public boolean release(UUID casterId) {
		boolean wasEnabled = enabled.remove(casterId);
		releasedPuppets.remove(casterId);
		Set<Mob> retained = allies.remove(casterId);
		if (retained != null) {
			retained.forEach(this::restoreTargetIfFree);
		}
		return wasEnabled;
	}

	/** Detaches one body from the foreign fogs holding it. A later activation starts with a clean field. */
	void releaseTarget(LivingEntity target, Predicate<UUID> protectedOwner) {
		if (target instanceof Mob mob) {
			boolean released = false;
			var holders = allies.entrySet().iterator();
			while (holders.hasNext()) {
				var holder = holders.next();
				UUID owner = holder.getKey();
				Set<Mob> retained = holder.getValue();
				if (protectedOwner.test(owner) || !retained.remove(mob)) continue;
				releasedPuppets.computeIfAbsent(owner, ignored -> new HashSet<>()).add(target.getUUID());
				if (retained.isEmpty()) holders.remove();
				released = true;
			}
			if (released) restoreTargetIfFree(mob);
		}
		Set<UUID> smokeOwners = injured.get(target);
		if (smokeOwners != null) {
			smokeOwners.removeIf(owner -> !protectedOwner.test(owner));
			if (smokeOwners.isEmpty()) forgetInjured(target);
		}
	}

	private void restoreTargetIfFree(Mob ally) {
		if (isRetained(ally) || !priorTargets.containsKey(ally)) return;
		LivingEntity prior = priorTargets.remove(ally);
		if (ally.isAlive()) {
			ally.setTarget(prior != null && prior.isAlive() && prior != ally ? prior : null);
		}
	}

	/** The casters whose fog holds a living puppet the test accepts, for a nullification that acts on where they stand. */
	public List<UUID> castersWithPuppetsIn(Predicate<Mob> accepts) {
		List<UUID> casters = new ArrayList<>();
		allies.forEach((casterId, retained) -> {
			if (retained.stream().anyMatch(ally -> ally.isAlive() && accepts.test(ally))) casters.add(casterId);
		});
		return casters;
	}

	public boolean isRetained(Mob mob) {
		return allies.values().stream().anyMatch(retained -> retained.contains(mob));
	}

	boolean hasInjurySmoke(LivingEntity victim) {
		return injured.containsKey(victim);
	}

	/** Drops server-local references after lifecycle stop callbacks have been handled. */
	public void clear() {
		enabled.clear();
		sentReach.clear();
		allies.clear();
		releasedPuppets.clear();
		injured.clear();
		priorTargets.clear();
	}

	/** Puppet's click; a wound need not have been marked by a Fog hurt event. */
	public int trigger(ServerPlayer caster) {
		UUID owner = caster.getUUID();
		if (!isEnabled(owner)) return 0;
		ServerLevel level = caster.serverLevel();
		Vec3 launch = ActionTargetRange.standLooker(caster).getLookAngle().scale(LAUNCH_SPEED);
		int launched = 0;
		for (LivingEntity target : level.getEntitiesOfClass(LivingEntity.class,
				caster.getBoundingBox().inflate(radius(caster)), candidate -> candidate != caster && candidate.isAlive()
						&& candidate.getHealth() < candidate.getMaxHealth() && withinFog(caster, candidate)
						&& !releasedPuppets.getOrDefault(owner, Set.of()).contains(candidate.getUUID()))) {
			target.setDeltaMovement(launch);
			target.hasImpulse = true;
			target.hurtMarked = true;
			if (target instanceof Mob mob && isLowHealth(mob)) retain(owner, mob);
			launched++;
		}
		return launched;
	}

	public void tick(ServerPlayer caster) {
		ServerLevel level = caster.serverLevel();
		if (!isEnabled(caster.getUUID()) || level.getGameTime() % TICK_INTERVAL != 0) return;
		tickPuppets(caster, level);
		emitFog(caster, level);
	}

	/** Registers the donor's visual wound only; no Puppet motion or enlistment happens here. */
	public void onHurt(LivingEntity victim, float amount) {
		if (!(amount > 0.0F) || !(victim.level() instanceof ServerLevel level) || enabled.isEmpty()) return;
		for (ServerPlayer caster : level.players()) {
			UUID owner = caster.getUUID();
			if (isEnabled(owner) && withinFog(caster, victim)) {
				injured.computeIfAbsent(victim, ignored -> new HashSet<>()).add(owner);
			}
		}
	}

	public void tickInjured(LivingEntity victim) {
		if (!(victim.level() instanceof ServerLevel level) || !hasInjurySmoke(victim)) return;
		if (!victim.isAlive() || victim.getHealth() >= victim.getMaxHealth()) {
			forgetInjured(victim);
			return;
		}
		if (level.getGameTime() % TICK_INTERVAL == 0) {
			level.sendParticles(ParticleTypes.SMOKE, victim.getX(), victim.getY() + victim.getBbHeight() / 2.0,
					victim.getZ(), 8, 0.25, 0.35, 0.25, 0.01);
		}
	}

	public void forgetInjured(LivingEntity victim) {
		injured.remove(victim);
	}

	private void tickPuppets(ServerPlayer caster, ServerLevel level) {
		UUID owner = caster.getUUID();
		var area = caster.getBoundingBox().inflate(radius(caster));
		for (Mob mob : level.getEntitiesOfClass(Mob.class, area,
				candidate -> candidate.isAlive() && isLowHealth(candidate) && withinFog(caster, candidate))) {
			retain(owner, mob);
		}
		Set<Mob> retained = allies.get(owner);
		if (retained == null) return;

		Set<LivingEntity> attackers = new HashSet<>(level.getEntitiesOfClass(Mob.class, area,
				candidate -> candidate.isAlive() && candidate.getTarget() == caster));
		LivingEntity lastAttacker = caster.getLastHurtByMob();
		if (lastAttacker != null && lastAttacker.isAlive()
				&& caster.tickCount - caster.getLastHurtByMobTimestamp() <= RETALIATION_TICKS
				&& withinFog(caster, lastAttacker)) {
			attackers.add(lastAttacker);
		}

		// Once enlisted, donor puppets are retained even if they heal or leave the radius.
		var it = retained.iterator();
		while (it.hasNext()) {
			Mob ally = it.next();
			if (!ally.isAlive()) {
				it.remove();
				priorTargets.remove(ally);
				continue;
			}
			for (LivingEntity attacker : attackers) {
				if (attacker == ally || retained.contains(attacker)) continue;
				if (!priorTargets.containsKey(ally)) priorTargets.put(ally, ally.getTarget());
				ally.setTarget(attacker);
				break;
			}
		}
		if (retained.isEmpty()) allies.remove(owner);
	}

	private static void emitFog(ServerPlayer caster, ServerLevel level) {
		double y = caster.getY() + caster.getBbHeight() / 2.0;
		double radius = radius(caster);
		ThreadLocalRandom random = ThreadLocalRandom.current();
		for (int i = 0; i < CLOUDS_PER_BURST; i++) {
			double vertical = random.nextDouble(-1.0, 1.0);
			double angle = random.nextDouble(0.0, Math.PI * 2.0);
			double distance = radius * Math.cbrt(random.nextDouble());
			double horizontal = distance * Math.sqrt(1.0 - vertical * vertical);
			level.sendParticles(ParticleTypes.CLOUD, caster.getX() + horizontal * Math.cos(angle),
					y + distance * vertical, caster.getZ() + horizontal * Math.sin(angle), 1, 0, 0, 0, 0);
		}
	}

	private void retain(UUID caster, Mob mob) {
		if (!releasedPuppets.getOrDefault(caster, Set.of()).contains(mob.getUUID())) {
			allies.computeIfAbsent(caster, ignored -> identitySet()).add(mob);
		}
	}

	private static boolean withinFog(ServerPlayer caster, LivingEntity target) {
		double radius = radius(caster);
		return caster.distanceToSqr(target) <= radius * radius;
	}

	private static boolean isLowHealth(Mob mob) {
		return mob.getMaxHealth() > 0.0F && mob.getHealth() / mob.getMaxHealth() < ALLY_HEALTH_THRESHOLD;
	}

	private static <T> Set<T> identitySet() {
		return Collections.newSetFromMap(new IdentityHashMap<>());
	}
}
