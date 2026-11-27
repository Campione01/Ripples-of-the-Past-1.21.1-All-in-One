package rotp.core.api.history;

import java.util.List;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArraySet;

import org.jetbrains.annotations.ApiStatus;

import rotp.core.subsystems.history.HistorySettings;

/** Process-wide rewind exclusions. Register during mod initialization. */
public final class HistoryPreservation {
	private static final Set<String> WORLD_DATA = new CopyOnWriteArraySet<>();
	private static final Set<String> PLAYER_ATTACHMENTS = new CopyOnWriteArraySet<>();
	private static final Set<String> ENTITY_ATTACHMENTS = new CopyOnWriteArraySet<>();

	private HistoryPreservation() {}

	/**
	 * Leaves these SavedData file names (without .dat) and level attachment IDs out of world marks and checkpoints.
	 * Entries are exact matches unless they end in *, which matches any suffix.
	 */
	public static void keepWorldData(String... patterns) {
		register(WORLD_DATA, patterns);
	}

	/**
	 * Keeps these player attachment IDs at their present state across player rewinds and out of the fate ledger.
	 * A live transient value moves to the replacement holder as-is. Offline rewinds use the saved values.
	 * Entries are exact matches unless they end in *, which matches any suffix.
	 */
	public static void keepPlayerAttachments(String... patterns) {
		register(PLAYER_ATTACHMENTS, patterns);
	}

	/**
	 * Keeps these serializable attachment IDs at their present state when a non-player entity is rewound.
	 * An unloaded or destroyed entity supplies its last observed values, including absent keys.
	 * Uses the same exact or trailing-wildcard syntax as {@link #keepPlayerAttachments}.
	 */
	public static void keepEntityAttachments(String... patterns) {
		register(ENTITY_ATTACHMENTS, patterns);
	}

	private static void register(Set<String> into, String[] patterns) {
		List<String> entries = List.of(patterns);
		if (entries.stream().anyMatch(String::isBlank)) {
			throw new IllegalArgumentException("History preservation patterns must not be blank");
		}
		into.addAll(entries);
	}

	@ApiStatus.Internal
	public static boolean isWorldDataKept(String name) {
		return HistorySettings.matches(WORLD_DATA, name);
	}

	@ApiStatus.Internal
	public static boolean isPlayerAttachmentKept(String id) {
		return HistorySettings.matches(PLAYER_ATTACHMENTS, id);
	}

	@ApiStatus.Internal
	public static boolean isEntityAttachmentKept(String id) {
		return HistorySettings.matches(ENTITY_ATTACHMENTS, id);
	}
}
