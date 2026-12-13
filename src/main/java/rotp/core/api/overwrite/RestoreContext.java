package rotp.core.api.overwrite;

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.UUID;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

/**
 * Host record metadata for undo, reconciliation and sync. Resolve the saved subjects against
 * the current server. The original author may be offline and need not be the actor.
 */
public record RestoreContext(MinecraftServer server, UUID recordId, UUID authorId,
		ResourceLocation operationId, ResourceLocation handlerId, WriteRequest.Parameters effective,
		List<WritePlan.Participant> participants, Optional<UUID> dependency, long createdAt, OptionalLong expiresAt,
		Optional<UUID> realmSession, long gameTime, Optional<ServerPlayer> actor, Reason reason) {
	public enum Reason {
		MANUAL, EXPIRED, REALM_EXIT, REPLACED, CLEANUP, DEATH, LOAD, JOIN, TRACKING, APPLIED
	}

	public RestoreContext {
		Objects.requireNonNull(server);
		Objects.requireNonNull(recordId);
		Objects.requireNonNull(authorId);
		Objects.requireNonNull(operationId);
		Objects.requireNonNull(handlerId);
		Objects.requireNonNull(effective);
		participants = List.copyOf(participants);
		Objects.requireNonNull(dependency);
		Objects.requireNonNull(expiresAt);
		Objects.requireNonNull(realmSession);
		Objects.requireNonNull(actor);
		Objects.requireNonNull(reason);
	}
}
