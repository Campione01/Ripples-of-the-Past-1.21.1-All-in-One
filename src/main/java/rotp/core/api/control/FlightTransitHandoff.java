package rotp.core.api.control;

import java.util.List;
import java.util.Set;
import java.util.function.Predicate;

import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.world.entity.RelativeMovement;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;

/** The native teleport and live terrain must both belong to the committed landing. */
public final class FlightTransitHandoff {
	private final int teleportId;
	private final ChunkPos center;
	private final List<ChunkPos> requiredChunks;
	private boolean receivedTeleport;
	private boolean serverFinished;

	public FlightTransitHandoff(int teleportId, ChunkPos center, List<ChunkPos> requiredChunks) {
		this.teleportId = teleportId;
		this.center = center;
		this.requiredChunks = List.copyOf(requiredChunks);
	}

	public boolean matchesTeleport(int id) {
		return teleportId == id;
	}

	public void receiveTeleport(int id) {
		if (matchesTeleport(id)) receivedTeleport = true;
	}

	public boolean clientReady(ChunkPos liveCenter, Predicate<ChunkPos> isReceived) {
		return receivedTeleport && center.equals(liveCenter) && requiredChunks.stream().allMatch(isReceived);
	}

	public void confirmServerFinish() {
		serverFinished = true;
	}

	public boolean canReleaseView(ChunkPos liveCenter, Predicate<ChunkPos> isReceived) {
		return serverFinished && clientReady(liveCenter, isReceived);
	}

	public record Body(Vec3 position, float yaw, float pitch) {
		/** Resolve a native correction in the server body's frame, discarding projected motion. */
		public ClientboundPlayerPositionPacket resolve(ClientboundPlayerPositionPacket packet) {
			Set<RelativeMovement> relative = packet.getRelativeArguments();
			if (relative.isEmpty()) return packet;
			return new ClientboundPlayerPositionPacket(
					packet.getX() + (relative.contains(RelativeMovement.X) ? position.x : 0.0),
					packet.getY() + (relative.contains(RelativeMovement.Y) ? position.y : 0.0),
					packet.getZ() + (relative.contains(RelativeMovement.Z) ? position.z : 0.0),
					packet.getYRot() + (relative.contains(RelativeMovement.Y_ROT) ? yaw : 0.0F),
					packet.getXRot() + (relative.contains(RelativeMovement.X_ROT) ? pitch : 0.0F),
					Set.of(), packet.getId());
		}
	}
}
