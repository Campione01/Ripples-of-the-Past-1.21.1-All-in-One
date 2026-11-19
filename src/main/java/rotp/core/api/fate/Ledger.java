package rotp.core.api.fate;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

import javax.annotation.Nullable;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;

/**
 * The change nodes of one span, from a landing on: what a recording cut, or what an add-on settled itself. Held in
 * memory by whoever asked for it and handed to {@link FateLedger#apply} after the rewind to that landing.
 */
public final class Ledger {
	private final ResourceLocation source;
	private final List<FateNode> nodes;
	private final int length;
	private final boolean truncated;

	private Ledger(ResourceLocation source, List<FateNode> nodes, int length, boolean truncated) {
		this.source = source;
		this.nodes = List.copyOf(nodes);
		this.length = length;
		this.truncated = truncated;
	}

	/** For the recorder: nodes in the order they were recorded. */
	public static Ledger of(ResourceLocation source, List<FateNode> nodes, int length, boolean truncated) {
		List<FateNode> sorted = new ArrayList<>(nodes);
		sorted.sort(Comparator.comparingInt(FateNode::offset));
		return new Ledger(Objects.requireNonNull(source, "source"), sorted, length, truncated);
	}

	public ResourceLocation source() {
		return source;
	}

	/** In the order they come due. */
	public List<FateNode> nodes() {
		return nodes;
	}

	/** The span in ticks: the offset of the cut, or of the last node of a settled set. */
	public int length() {
		return length;
	}

	/** Whether the recording stopped at its cap before the cut: the fate of this span ends at its last node. */
	public boolean truncated() {
		return truncated;
	}

	public boolean isEmpty() {
		return nodes.isEmpty();
	}

	public int bytes() {
		int bytes = 0;
		for (FateNode node : nodes) {
			bytes += node.bytes();
		}
		return bytes;
	}

	/**
	 * A set of nodes an add-on settles itself instead of having them recorded: results that were decided and never
	 * happened, to happen at their moment after a rewind (Bites the Dust's blast settled at the press of its second
	 * way, whose moment comes round again {@code ChainSession.landingAge()} ticks after the rewind).
	 */
	public static Builder builder(ResourceLocation source) {
		return new Builder(source);
	}

	public static final class Builder {
		private final ResourceLocation source;
		private final List<FateNode> nodes = new ArrayList<>();
		private int length;

		private Builder(ResourceLocation source) {
			this.source = Objects.requireNonNull(source, "source");
		}

		public Builder node(ResourceLocation kind, UUID subject, int offset, CompoundTag payload, @Nullable FateCause cause) {
			nodes.add(new FateNode(kind, subject, offset, payload, cause, null));
			length = Math.max(length, offset);
			return this;
		}

		/** A death that will come due at the offset. */
		public Builder death(UUID subject, int offset, @Nullable FateCause cause) {
			return node(FateKinds.DEATH, subject, offset, new CompoundTag(), cause);
		}

		/** An injury that leaves the subject at this health, if he has more by then. */
		public Builder injury(UUID subject, int offset, float healthAfter, float maxHealth, @Nullable FateCause cause) {
			CompoundTag payload = new CompoundTag();
			payload.putFloat("HealthAfter", healthAfter);
			payload.putFloat("MaxHealth", maxHealth);
			return node(FateKinds.INJURY, subject, offset, payload, cause);
		}

		public Builder length(int ticks) {
			length = Math.max(length, ticks);
			return this;
		}

		public Ledger build() {
			return Ledger.of(source, nodes, length, false);
		}
	}
}
