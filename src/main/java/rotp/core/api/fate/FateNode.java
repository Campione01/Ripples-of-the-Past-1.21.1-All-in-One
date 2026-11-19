package rotp.core.api.fate;

import java.util.Objects;
import java.util.UUID;

import javax.annotation.Nullable;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;

/**
 * One change node of a ledger: what befell a creature or a player, when, and by what.
 *
 * @param kind    one of {@link FateKinds}, or a kind an add-on registered ({@link FateLedger#registerNodeKind},
 *                {@link FateLedger#registerSceneKind})
 * @param subject the creature or player it befell; null for a scene node, which only a settled set holds
 * @param offset  ticks after the landing
 * @param payload the recorded result, in the kind's own form; not to be changed
 * @param cause   what brought it about
 * @param clip    the subject's last moments before the node, for the phantom of the one who remembers; only deaths
 *                and large injuries carry one
 */
public record FateNode(
		ResourceLocation kind,
		@Nullable UUID subject,
		int offset,
		CompoundTag payload,
		FateCause cause,
		@Nullable FateClip clip) {

	public FateNode {
		Objects.requireNonNull(kind, "kind");
		Objects.requireNonNull(payload, "payload");
		cause = cause != null ? cause : FateCause.NONE;
		if (offset < 0) {
			throw new IllegalArgumentException("a node lies at or after its landing: " + offset);
		}
	}

	/** Whether the node has no subject: it happens at a place, to nobody. */
	public boolean scene() {
		return subject == null;
	}

	public FateNode at(int newOffset) {
		return new FateNode(kind, subject, newOffset, payload, cause, clip);
	}

	public FateNode withClip(@Nullable FateClip taken) {
		return new FateNode(kind, subject, offset, payload, cause, taken);
	}

	/** An estimate of what the node holds in memory, for the ledger's cap. */
	public int bytes() {
		return 96 + payload.sizeInBytes() + (clip != null ? clip.bytes() : 0);
	}
}
