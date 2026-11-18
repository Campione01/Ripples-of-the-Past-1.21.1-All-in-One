package rotp.core.api.history;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import net.minecraft.resources.ResourceLocation;

/**
 * The registry of {@link HistoryParticipant}s. Register during mod construction or setup; asked in registration order.
 */
public final class HistoryParticipants {
	private static final Map<ResourceLocation, HistoryParticipant> REGISTERED = new LinkedHashMap<>();
	private static volatile List<HistoryParticipant> ordered = List.of();

	private HistoryParticipants() {}

	public static synchronized void register(HistoryParticipant participant) {
		Objects.requireNonNull(participant, "participant");
		ResourceLocation id = Objects.requireNonNull(participant.id(), "participant id");
		if (REGISTERED.putIfAbsent(id, participant) != null) {
			throw new IllegalStateException("Duplicate history participant: " + id);
		}
		ordered = List.copyOf(REGISTERED.values());
	}

	/** @return whether a participant was registered under the id */
	public static synchronized boolean unregister(ResourceLocation id) {
		boolean removed = REGISTERED.remove(Objects.requireNonNull(id, "id")) != null;
		if (removed) {
			ordered = List.copyOf(REGISTERED.values());
		}
		return removed;
	}

	public static List<HistoryParticipant> all() {
		return ordered;
	}
}
