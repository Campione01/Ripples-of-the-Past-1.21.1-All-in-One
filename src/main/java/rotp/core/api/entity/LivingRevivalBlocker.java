package rotp.core.api.entity;

import java.util.UUID;

import net.minecraft.server.MinecraftServer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;

/** Side-effect-free server-thread queries. A true answer vetoes the operation. */
@FunctionalInterface
public interface LivingRevivalBlocker {
	/** A lethal-hit rescue can run while the victim still has positive health. */
	boolean isBlocked(LivingEntity entity, LivingRevivalKind kind);

	/** For a death record or snapshot when the original entity is no longer present. */
	default boolean isBlocked(MinecraftServer server, UUID identity, EntityType<?> type, LivingRevivalKind kind) {
		return false;
	}
}
