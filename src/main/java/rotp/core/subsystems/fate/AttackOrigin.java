package rotp.core.subsystems.fate;

import java.util.UUID;

import javax.annotation.Nullable;

import rotp.core.mixin.fate.AreaEffectCloudOwnerFateAccessor;
import rotp.core.mixin.fate.EvokerFangsOwnerFateAccessor;
import rotp.core.mixin.fate.ProjectileOwnerFateAccessor;
import rotp.core.powersystem.standpower.entity.StandEntity;

import net.minecraft.server.MinecraftServer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.AreaEffectCloud;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.TraceableEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.EvokerFangs;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.Explosion;

/**
 * Whether an entity or a damage comes from an attacker: himself, his Stand, or what he shot, cast or owns. Ownership is
 * read by UUID as the owned thing keeps it, so a shot whose shooter logged out, died or went to another level is still
 * his; the live owner is followed only to go on up a chain (a Stand's shot).
 */
final class AttackOrigin {
	private static final int HOPS = 4;

	private AttackOrigin() {}

	static boolean from(@Nullable Entity entity, UUID attacker) {
		Entity at = entity;
		for (int hop = 0; at != null && hop <= HOPS; hop++) {
			if (attacker.equals(at.getUUID()) || attacker.equals(ownerUuid(at))) {
				return true;
			}
			at = liveOwner(at);
		}
		return false;
	}

	static boolean from(DamageSource source, UUID attacker) {
		return from(source.getEntity(), attacker) || from(source.getDirectEntity(), attacker);
	}

	static boolean from(Explosion explosion, UUID attacker) {
		return from(explosion.getDirectSourceEntity(), attacker) || from(explosion.getIndirectSourceEntity(), attacker);
	}

	/** The UUID of who made or owns this entity, as the entity keeps it; null for one of nobody's. */
	@Nullable
	static UUID ownerUuid(Entity entity) {
		if (entity instanceof StandEntity stand) {
			return stand.getUser() != null ? stand.getUser().getUUID() : null;
		}
		if (entity instanceof Projectile) {
			return ((ProjectileOwnerFateAccessor) entity).jojo_ripples$fateOwnerUuid();
		}
		if (entity instanceof EvokerFangs) {
			return ((EvokerFangsOwnerFateAccessor) entity).jojo_ripples$fateOwnerUuid();
		}
		if (entity instanceof AreaEffectCloud) {
			return ((AreaEffectCloudOwnerFateAccessor) entity).jojo_ripples$fateOwnerUuid();
		}
		if (entity instanceof OwnableEntity ownable) {
			return ownable.getOwnerUUID();
		}
		if (entity instanceof TraceableEntity traceable && traceable.getOwner() != null) {
			return traceable.getOwner().getUUID();
		}
		return null;
	}

	@Nullable
	private static Entity liveOwner(Entity entity) {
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

	/** The player behind an attacker (himself, or the user or owner of what attacks), if he is online. */
	@Nullable
	static Player owningPlayer(MinecraftServer server, UUID attacker) {
		Player online = server.getPlayerList().getPlayer(attacker);
		if (online != null) {
			return online;
		}
		Entity at = FateRuntime.findIn(server, attacker);
		for (int hop = 0; at != null && hop <= HOPS; hop++) {
			if (at instanceof Player player) {
				return player;
			}
			UUID owner = ownerUuid(at);
			Entity next = liveOwner(at);
			if (next == null && owner != null) {
				next = server.getPlayerList().getPlayer(owner);
			}
			at = next;
		}
		return null;
	}

	/**
	 * Whether the server lets this attacker harm the subject now: a player is not harmed by a player he may not be hurt by
	 * (PvP off, the same team without friendly fire), whatever the attack's form.
	 */
	static boolean permitted(MinecraftServer server, UUID attacker, Entity subject) {
		if (!(subject instanceof Player victim)) {
			return true;
		}
		Player by = owningPlayer(server, attacker);
		return by == null || by == victim || victim.canHarmPlayer(by);
	}
}
