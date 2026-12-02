package rotp.core.api.time.event;

import java.util.Objects;
import java.util.UUID;

import javax.annotation.Nullable;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.Event;
import net.neoforged.neoforge.common.NeoForge;

/**
 * Synchronous server-side notice that a universe reset skipped a player because of rewind immunity.
 * Post it after the reset provider makes that decision, using the actual epoch and rewind point.
 * This notification never applies a rewind or changes its outcome.
 */
public final class UniverseResetExemptionEvent extends Event {
	private final ServerPlayer player;
	private final ResourceLocation source;
	private final int epoch;
	private final long rewindPoint;
	private final @Nullable UUID ownerId;
	private final @Nullable Component ownerName;

	private UniverseResetExemptionEvent(ServerPlayer player, ResourceLocation source, int epoch,
			long rewindPoint, @Nullable UUID ownerId, @Nullable Component ownerName) {
		this.player = Objects.requireNonNull(player, "player");
		this.source = Objects.requireNonNull(source, "source");
		this.epoch = epoch;
		this.rewindPoint = rewindPoint;
		this.ownerId = ownerId;
		this.ownerName = ownerName;
	}

	public static void post(ServerPlayer player, ResourceLocation source, int epoch,
			long rewindPoint, @Nullable UUID ownerId, @Nullable Component ownerName) {
		NeoForge.EVENT_BUS.post(new UniverseResetExemptionEvent(player, source, epoch, rewindPoint, ownerId, ownerName));
	}

	public ServerPlayer getPlayer() {
		return player;
	}

	public ResourceLocation getSource() {
		return source;
	}

	public int getEpoch() {
		return epoch;
	}

	public long getRewindPoint() {
		return rewindPoint;
	}

	public @Nullable UUID getOwnerId() {
		return ownerId;
	}

	public @Nullable Component getOwnerName() {
		return ownerName;
	}
}
