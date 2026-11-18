package rotp.core.subsystems.history.journal;

import java.util.Map;

import javax.annotation.Nullable;

import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.storage.DimensionDataStorage;

/**
 * What the world-history service keeps about world saved data: for each name of a data storage, the factory it was
 * last fetched with and, while a whole-world session is open, how often it was fetched. A mod that fetches its data
 * again each time it uses it gets a replaced object at its next fetch; a mod that fetched it once and holds it never
 * sees a replacement, which is why the count is kept.
 */
public final class SavedDataJournal {
	/** Whether a whole-world session is open. Read by the storage hooks before they do more than remember a factory. */
	public static volatile boolean active;

	@Nullable private static volatile Listener listener;

	private SavedDataJournal() {}

	public static final class Entry {
		@Nullable public volatile SavedData.Factory<?> factory;
		public volatile int fetches;
	}

	/** Added to every DimensionDataStorage by DimensionDataStorageHistoryMixin. */
	public interface Storage {
		Map<String, Entry> jojo_ripples$historyEntries();

		Map<String, SavedData> jojo_ripples$historyCache();
	}

	/** Where a saved data object was the storage's own before a rewind replaced it. */
	public record Retired(DimensionDataStorage storage, String name) {}

	/** Added to every SavedData by SavedDataHistoryMixin. */
	public interface Retirable {
		/** Null while the object is its storage's own. */
		@Nullable
		Retired jojo_ripples$retired();

		void jojo_ripples$retire(@Nullable Retired retired);
	}

	public interface Listener {
		/** A name entered a storage's cache from its file (or as absent) while a session is open. */
		void firstFetch(DimensionDataStorage storage, String name, @Nullable SavedData loaded);

		/** A name that had no object got one while a session is open. */
		void created(DimensionDataStorage storage, String name);

		/** An object a rewind replaced was changed afterwards: its mod holds it instead of fetching it. */
		void retiredChanged(SavedData object, Retired retired);
	}

	public static void setListener(@Nullable Listener to) {
		listener = to;
	}

	public static void firstFetch(DimensionDataStorage storage, String name, @Nullable SavedData loaded) {
		Listener current = listener;
		if (current != null) {
			current.firstFetch(storage, name, loaded);
		}
	}

	public static void created(DimensionDataStorage storage, String name) {
		Listener current = listener;
		if (current != null) {
			current.created(storage, name);
		}
	}

	public static void retiredChanged(SavedData object, Retired retired) {
		Listener current = listener;
		if (current != null) {
			current.retiredChanged(object, retired);
		}
	}
}
