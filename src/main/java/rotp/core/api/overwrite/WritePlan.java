package rotp.core.api.overwrite;

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.UUID;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;

/** A preview either refuses the request or describes one complete, reversible operation. */
public sealed interface WritePlan permits WritePlan.Ready, Refusal {
	/**
	 * Each native field has an identity and generation to compare before mutation or undo.
	 * An individual duration overrides the group's duration for that subject.
	 */
	record Participant(SubjectRef subject, ResourceLocation conflictKey, String generation,
			OptionalLong durationTicks) {
		public Participant {
			Objects.requireNonNull(subject);
			Objects.requireNonNull(conflictKey);
			Objects.requireNonNull(generation);
			Objects.requireNonNull(durationTicks);
			if (durationTicks.orElse(0) < 0) throw new IllegalArgumentException("Negative subject duration");
		}
	}

	/**
	 * Zero duration means no timed expiry. The native plan is local to this call and must never
	 * be synced or persisted. A dependency identifies an existing record affected by the write.
	 */
	record Ready(WriteRequest.Parameters effective, long durationTicks, PriceTerms price,
			List<Participant> participants, Optional<UUID> dependency,
			Optional<OperationSchema.Label> preview, CompoundTag nativePlan) implements WritePlan {
		public Ready {
			Objects.requireNonNull(effective);
			Objects.requireNonNull(price);
			participants = List.copyOf(participants);
			if (participants.isEmpty()) throw new IllegalArgumentException("Missing subjects");
			if (durationTicks < 0) throw new IllegalArgumentException("Negative duration");
			Objects.requireNonNull(dependency);
			Objects.requireNonNull(preview);
			nativePlan = nativePlan.copy();
		}

		@Override public CompoundTag nativePlan() { return nativePlan.copy(); }
	}
}
