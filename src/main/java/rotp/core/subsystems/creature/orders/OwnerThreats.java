package rotp.core.subsystems.creature.orders;

import java.util.List;
import java.util.UUID;

import javax.annotation.Nullable;

import org.jetbrains.annotations.ApiStatus;

import rotp.core.api.creature.CreatureBonds;
import rotp.core.api.creature.OwnerCombatMemory;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntitySelector;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.AABB;

/**
 * Who threatens a ward, for a creature that keeps it (Guard, a follower in FIGHT mode): whoever hurt it lately, a mob
 * that has it as its target within the radius, the owner's recent attackers near him. One box query.
 */
@ApiStatus.Internal
public final class OwnerThreats {
	private static final int HURT_MEMORY_TICKS = 100;

	private OwnerThreats() {}

	/** @param owner the ward's own id when the ward is the owner, whose recent attackers count too */
	@Nullable
	public static LivingEntity nearest(Mob creature, LivingEntity ward, @Nullable UUID owner, double radius) {
		LivingEntity hurtBy = ward.getLastHurtByMob();
		if (hurtBy != null && ward.tickCount - ward.getLastHurtByMobTimestamp() <= HURT_MEMORY_TICKS
				&& isFoe(creature, hurtBy, ward)) {
			return hurtBy;
		}
		AABB area = ward.getBoundingBox().inflate(radius);
		List<Mob> near = creature.level().getEntitiesOfClass(Mob.class, area,
				mob -> mob != creature && mob.getTarget() == ward && isFoe(creature, mob, ward));
		LivingEntity best = null;
		double bestDistance = Double.MAX_VALUE;
		for (Mob mob : near) {
			double distance = mob.distanceToSqr(ward);
			if (distance < bestDistance) {
				best = mob;
				bestDistance = distance;
			}
		}
		if (best != null) {
			return best;
		}
		if (owner != null && ward.getUUID().equals(owner) && creature.level() instanceof ServerLevel level) {
			for (UUID attacker : OwnerCombatMemory.recentAttackers(owner, level.getGameTime())) {
				if (level.getEntity(attacker) instanceof LivingEntity living && isFoe(creature, living, ward)
						&& living.distanceToSqr(ward) <= radius * radius) {
					return living;
				}
			}
		}
		return null;
	}

	public static boolean isFoe(Mob creature, LivingEntity other, LivingEntity ward) {
		return other != creature && other != ward && other.isAlive() && EntitySelector.NO_CREATIVE_OR_SPECTATOR.test(other)
				&& !CreatureBonds.relation(creature, other).isFriendly();
	}
}
