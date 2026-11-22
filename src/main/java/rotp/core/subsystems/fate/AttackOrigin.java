package rotp.core.subsystems.fate;

import java.util.UUID;

import javax.annotation.Nullable;

import rotp.core.powersystem.standpower.entity.StandEntity;

import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.TraceableEntity;
import net.minecraft.world.entity.projectile.Projectile;

/** Whether an entity or a damage comes from an attacker: himself, his Stand, or what he shot, cast or owns. */
final class AttackOrigin {
	private static final int HOPS = 4;

	private AttackOrigin() {}

	static boolean from(@Nullable Entity entity, UUID attacker) {
		Entity at = entity;
		for (int hop = 0; at != null && hop <= HOPS; hop++) {
			if (attacker.equals(at.getUUID())) {
				return true;
			}
			at = owner(at);
		}
		return false;
	}

	static boolean from(DamageSource source, UUID attacker) {
		return from(source.getEntity(), attacker) || from(source.getDirectEntity(), attacker);
	}

	@Nullable
	private static Entity owner(Entity entity) {
		if (entity instanceof StandEntity stand) {
			return stand.getUser();
		}
		if (entity instanceof Projectile projectile) {
			return projectile.getOwner();
		}
		if (entity instanceof TraceableEntity traceable) {
			return traceable.getOwner();
		}
		if (entity instanceof OwnableEntity ownable) {
			return ownable.getOwner();
		}
		return null;
	}
}
