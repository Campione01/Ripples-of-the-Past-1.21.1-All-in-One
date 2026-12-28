package rotp.core.subsystems.history;

import java.util.List;

import javax.annotation.Nullable;

import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.config.ModConfigEvent;
import net.neoforged.neoforge.common.ModConfigSpec;
import rotp.core.core.JojoMod;

/**
 * The server's settings of the world-history service, in a file of their own (jojo_ripples-history.toml).
 */
@EventBusSubscriber(modid = JojoMod.MOD_ID, bus = EventBusSubscriber.Bus.MOD)
public final class HistorySettings {
	public static final String FILE_NAME = "jojo_ripples-history.toml";
	public static final ModConfigSpec SPEC;

	private static final String VERSION_KEY = "historyConfigVersion";
	private static final int MEMORY_LIMITS_VERSION = 1;
	private static final int OLD_MEMORY_MIB = 64;
	private static final int DEFAULT_MEMORY_MIB = 256;
	private static final int DEFAULT_CHAIN_MEMORY_MIB = 256;

	private static final ModConfigSpec.BooleanValue WHOLE_WORLD_ENABLED;
	private static final ModConfigSpec.IntValue MAX_MEMORY_MIB;
	private static final ModConfigSpec.IntValue MAX_ENTITIES_AT_MARK;
	private static final ModConfigSpec.IntValue MAX_SESSIONS;
	private static final ModConfigSpec.IntValue CHAIN_MAX_MEMORY_MIB;
	private static final ModConfigSpec.IntValue FATE_MAX_MEMORY_MIB;
	private static final ModConfigSpec.ConfigValue<List<? extends String>> FATE_MOD_DATA_DENY;
	private static final ModConfigSpec.IntValue PENDING_MAX_MIB;
	private static final ModConfigSpec.BooleanValue REWIND_SAVED_DATA;
	private static final ModConfigSpec.ConfigValue<List<? extends String>> SAVED_DATA_DENY;

	/** A memory cap in bytes in place of the setting, for a game test that has to reach it; null for the setting. */
	@Nullable private static volatile Long memoryCapForTest;
	/** The same for the pending store's cap. */
	@Nullable private static volatile Long pendingCapForTest;
	/** The same for the checkpoint chains' cap. */
	@Nullable private static volatile Long chainCapForTest;
	/** The same for the fate ledgers' cap. */
	@Nullable private static volatile Long fateCapForTest;

	/**
	 * Vanilla world data that cannot be put back by replacing its cached object: each is held by a live object of the
	 * server (the raids of a level, the scoreboard, the command storage, the random sequences, the forced chunks), or
	 * is the service's own. Maps and their counter are left out because a map made after the mark cannot be unmade.
	 */
	public static final List<String> BUILT_IN_SAVED_DATA_DENY = List.of(
			"raids", "raids_*", "scoreboard", "chunks", "random_sequences", "idcounts", "map_*",
			"command_storage_*", "neoforge_data_attachments", "rotp_history_pending", "rotp_history_noted_beings",
			"jojo_ripples-server_data");

	static {
		ModConfigSpec.Builder builder = new ModConfigSpec.Builder();
		builder.defineInRange(VERSION_KEY, 0, 0, Integer.MAX_VALUE);
		builder.push("Whole-world rewind");
		WHOLE_WORLD_ENABLED = builder
				.comment("Whether an ability may rewind the whole world (Bites the Dust).",
						"Off: such an ability falls back to its own smaller scope.")
				.translation("jojo.config.history.wholeWorldEnabled")
				.define("wholeWorldEnabled", true);
		MAX_MEMORY_MIB = builder
				.comment("Memory all whole-world sessions together may hold, in MiB of saved data.",
						"A session that would go over it ends and frees what it holds.")
				.translation("jojo.config.history.maxMemoryMiB")
				.defineInRange("maxMemoryMiB", DEFAULT_MEMORY_MIB, 1, 4096);
		MAX_ENTITIES_AT_MARK = builder
				.comment("A whole-world session is not opened while more entities than this are loaded.")
				.translation("jojo.config.history.maxEntitiesAtMark")
				.defineInRange("maxEntitiesAtMark", 20_000, 1, 1_000_000);
		MAX_SESSIONS = builder
				.comment("How many whole-world sessions may be open at once.")
				.translation("jojo.config.history.maxSessions")
				.defineInRange("maxSessions", 2, 1, 16);
		CHAIN_MAX_MEMORY_MIB = builder
				.comment("Memory the checkpoint chains together may hold, in MiB of saved data (Bites the Dust's",
						"rewind of a quarter day with no mark). A chain drops intermediate checkpoints first.",
						"Rewind needs room for at least two checkpoints.")
				.translation("jojo.config.history.chainMaxMemoryMiB")
				.defineInRange("chainMaxMemoryMiB", DEFAULT_CHAIN_MEMORY_MIB, 1, 4096);
		PENDING_MAX_MIB = builder
				.comment("Size the store of patches for unloaded chunks may reach, in MiB.",
						"Above it the oldest patches are applied by loading one chunk a second.")
				.translation("jojo.config.history.pendingMaxMiB")
				.defineInRange("pendingMaxMiB", 32, 1, 1024);
		REWIND_SAVED_DATA = builder
				.comment("Whether a whole-world rewind also puts back the world saved data of every mod (the files of the",
						"world's data folders) and the levels' data attachments.",
						"Off: only what is listed as a participant by its own mod is put back.")
				.translation("jojo.config.history.rewindSavedData")
				.define("rewindSavedData", true);
		SAVED_DATA_DENY = builder
				.comment("World saved data and level attachments a whole-world rewind leaves alone, for mods that break.",
						"A saved data name is its file name in the data folder without \".dat\"; a level attachment is its id.",
						"A trailing * matches any ending, e.g. \"somemod_*\" or \"somemod:*\".")
				.translation("jojo.config.history.savedDataDenyList")
				.defineListAllowEmpty("savedDataDenyList", List.<String>of(), () -> "somemod_*",
						entry -> entry instanceof String text && !text.isBlank());
		builder.pop();
		builder.push("Fate ledger");
		FATE_MAX_MEMORY_MIB = builder
				.comment("Memory the fate ledgers being recorded together may hold, in MiB.",
						"Over it a ledger first drops its phantom clips, then stops recording: the rewind still",
						"happens, and its fate ends at the last recorded node.")
				.translation("jojo.config.history.fateMaxMemoryMiB")
				.defineInRange("fateMaxMemoryMiB", 64, 1, 1024);
		FATE_MOD_DATA_DENY = builder
				.comment("Data attachments of players a fate ledger neither records nor sets, for mods whose data",
						"does not survive being set key by key. An entry is an attachment id;",
						"a trailing * matches any ending, e.g. \"somemod:*\".")
				.translation("jojo.config.history.fateModDataDenyList")
				.defineListAllowEmpty("fateModDataDenyList", List.<String>of(), () -> "somemod:*",
						entry -> entry instanceof String text && !text.isBlank());
		builder.pop();
		SPEC = builder.build();
	}

	private HistorySettings() {}

	@SubscribeEvent
	public static void onConfigLoading(ModConfigEvent.Loading event) {
		migrateMemoryLimits(event);
	}

	@SubscribeEvent
	public static void onConfigReloading(ModConfigEvent.Reloading event) {
		migrateMemoryLimits(event);
	}

	private static void migrateMemoryLimits(ModConfigEvent event) {
		if (event.getConfig().getSpec() != SPEC) {
			return;
		}
		ModConfigSpec.IntValue version = SPEC.getValues().get(VERSION_KEY);
		if (version.get() >= MEMORY_LIMITS_VERSION) {
			return;
		}
		if (MAX_MEMORY_MIB.get() == OLD_MEMORY_MIB) {
			MAX_MEMORY_MIB.set(DEFAULT_MEMORY_MIB);
		}
		if (CHAIN_MAX_MEMORY_MIB.get() == OLD_MEMORY_MIB) {
			CHAIN_MAX_MEMORY_MIB.set(DEFAULT_CHAIN_MEMORY_MIB);
		}
		// Saving posts a reload immediately, even when neither limit needed changing.
		version.set(MEMORY_LIMITS_VERSION);
		SPEC.save();
	}

	public static boolean wholeWorldEnabled() {
		return !SPEC.isLoaded() || WHOLE_WORLD_ENABLED.get();
	}

	public static long maxMemoryBytes() {
		Long forTest = memoryCapForTest;
		if (forTest != null) {
			return forTest;
		}
		return (SPEC.isLoaded() ? MAX_MEMORY_MIB.get() : DEFAULT_MEMORY_MIB) * 1_048_576L;
	}

	public static void setMemoryCapForTest(@Nullable Long bytes) {
		memoryCapForTest = bytes;
	}

	public static int maxEntitiesAtMark() {
		return SPEC.isLoaded() ? MAX_ENTITIES_AT_MARK.get() : 20_000;
	}

	public static int maxSessions() {
		return SPEC.isLoaded() ? MAX_SESSIONS.get() : 2;
	}

	public static long pendingMaxBytes() {
		Long forTest = pendingCapForTest;
		if (forTest != null) {
			return forTest;
		}
		return (SPEC.isLoaded() ? PENDING_MAX_MIB.get() : 32) * 1_048_576L;
	}

	public static void setPendingCapForTest(@Nullable Long bytes) {
		pendingCapForTest = bytes;
	}

	public static long chainMaxBytes() {
		Long forTest = chainCapForTest;
		if (forTest != null) {
			return forTest;
		}
		return (SPEC.isLoaded() ? CHAIN_MAX_MEMORY_MIB.get() : DEFAULT_CHAIN_MEMORY_MIB) * 1_048_576L;
	}

	public static void setChainCapForTest(@Nullable Long bytes) {
		chainCapForTest = bytes;
	}

	public static long fateMaxBytes() {
		Long forTest = fateCapForTest;
		if (forTest != null) {
			return forTest;
		}
		return (SPEC.isLoaded() ? FATE_MAX_MEMORY_MIB.get() : 64) * 1_048_576L;
	}

	public static void setFateCapForTest(@Nullable Long bytes) {
		fateCapForTest = bytes;
	}

	public static List<? extends String> fateModDataDenyList() {
		return SPEC.isLoaded() ? FATE_MOD_DATA_DENY.get() : List.of();
	}

	public static boolean rewindSavedData() {
		return !SPEC.isLoaded() || REWIND_SAVED_DATA.get();
	}

	public static List<? extends String> savedDataDenyList() {
		return SPEC.isLoaded() ? SAVED_DATA_DENY.get() : List.of();
	}

	/** Whether a name is on a deny list: equal to an entry, or beginning with an entry that ends in "*". */
	public static boolean matches(Iterable<? extends String> patterns, String name) {
		for (String pattern : patterns) {
			if (pattern.endsWith("*")
					? name.startsWith(pattern.substring(0, pattern.length() - 1))
					: pattern.equals(name)) {
				return true;
			}
		}
		return false;
	}
}
