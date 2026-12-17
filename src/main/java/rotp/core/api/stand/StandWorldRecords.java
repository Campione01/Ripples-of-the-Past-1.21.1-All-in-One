package rotp.core.api.stand;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;
import java.util.function.Function;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import rotp.core.config.editor.AddonConfigKeys;
import rotp.core.config.editor.ConfigChoices;
import rotp.core.config.editor.ConfigEditResult;
import rotp.core.config.editor.ConfigEntry;
import rotp.core.subsystems.ServerDuplicateCounter.StandHolders;

/** Delete-only views of world data in the server settings editor. Each insertion has its own stable stand#UUID. */
public final class StandWorldRecords {
	public static final String DISCS = "Stand settings.Stand uniqueness.discRecords";
	private record Source(String label, Function<MinecraftServer, List<String>> read, BiConsumer<MinecraftServer, String> remove) {}
	private static final Map<String, Source> SOURCES = new ConcurrentHashMap<>();

	static {
		register(DISCS, "jojo.config.discRecords", server -> StandHolders.get(server).discRecords(),
				(server, record) -> StandHolders.get(server).removeDiscRecord(record));
	}

	private StandWorldRecords() {}

	// The probability table uses the same snapshot as the settings it displays, including on a remote client.
	private static final Map<String, Set<String>> clientLists = new HashMap<>();
	private static final Map<String, JsonElement> clientSettings = new HashMap<>();

	public static void clearClient() {
		clientLists.clear();
		clientSettings.clear();
	}

	public static void clientValue(String key, JsonElement value) {
		if (isRecordList(key)) {
			var ids = new LinkedHashSet<String>();
			for (var row : value.getAsJsonArray()) ids.add(baseKey(row.getAsString()));
			clientLists.put(key, ids);
		}
		else if (key.equals("Stand settings.Stand uniqueness.excludeDiscStands") || key.endsWith(".killedStandWeightMultiplier")) {
			clientSettings.put(key, value);
		}
	}

	private static boolean listed(String key, String stand) {
		for (var page : clientLists.entrySet()) {
			if (baseKey(page.getKey()).equals(key) && page.getValue().contains(stand)) return true;
		}
		return false;
	}

	public static double clientMultiplier(ResourceLocation id, String killedKey, String multiplierKey) {
		var exclude = clientSettings.get("Stand settings.Stand uniqueness.excludeDiscStands");
		if ((exclude == null || exclude.getAsBoolean()) && listed(DISCS, id.toString())) return 0;
		var multiplier = clientSettings.get(multiplierKey);
		return multiplier != null && listed(killedKey, id.toString()) ? multiplier.getAsDouble() : 1;
	}

	/** Register a world-owned list once during mod construction. Both callbacks run on the server thread. */
	public static void register(String key, String translationKey, Function<MinecraftServer, List<String>> read,
			BiConsumer<MinecraftServer, String> remove) {
		if (SOURCES.putIfAbsent(key, new Source(translationKey, read, remove)) != null) {
			throw new IllegalArgumentException("Duplicate record list " + key);
		}
	}

	public static boolean isRecordList(String key) {
		return SOURCES.containsKey(baseKey(key));
	}

	private static String baseKey(String key) {
		int page = key.lastIndexOf('#');
		return page < 0 ? key : key.substring(0, page);
	}

	public static List<ConfigEntry> entries(MinecraftServer server) {
		var entries = new ArrayList<ConfigEntry>();
		SOURCES.forEach((key, source) -> {
			var records = source.read.apply(server);
			// Split long histories at the editor's existing list size without truncating the saved data.
			int offset = 0;
			do {
				String page = offset == 0 ? key : key + "#" + (1 + offset / ConfigChoices.LIMIT);
				entries.add(entry(page, pageOf(records, offset)));
				offset += ConfigChoices.LIMIT;
			} while (offset < records.size());
		});
		return entries;
	}

	private static JsonArray pageOf(List<String> records, int offset) {
		JsonArray rows = new JsonArray();
		for (int i = offset; i < records.size() && rows.size() < ConfigChoices.LIMIT; i++) rows.add(records.get(i));
		return rows;
	}

	public static ConfigEntry entry(String key, JsonArray rows) {
		var choices = new ArrayList<ConfigChoices.Choice>();
		for (var row : rows) {
			String id = row.getAsString();
			int split = id.lastIndexOf('#');
			String name = split < 0 ? id : id.substring(0, DISCS.equals(baseKey(key)) ? Math.min(split + 9, id.length()) : split);
			choices.add(ConfigChoices.Choice.of(id, name));
		}
		// The current snapshot is also the reset target. Resetting preferences must not erase world history.
		return new ConfigEntry(key, AddonConfigKeys.group(key), ConfigEntry.Side.SERVER, ConfigEntry.Kind.LIST,
				ConfigEntry.Kind.STRING, rows, rows, null, null, List.of(), ConfigEntry.Restart.NONE, false,
				SOURCES.get(baseKey(key)).label, choices);
	}

	/** Only send the unchecked IDs from the snapshot the operator actually saw. */
	public static JsonArray removals(ConfigEntry opened, JsonArray kept) {
		var remaining = new LinkedHashSet<>(kept.asList());
		JsonArray removed = new JsonArray();
		for (var row : opened.value().getAsJsonArray()) {
			if (!remaining.contains(row)) removed.add("-" + row.getAsString());
		}
		return removed;
	}

	public static ConfigEditResult remove(MinecraftServer server, String key, JsonElement request) {
		Source source = SOURCES.get(baseKey(key));
		if (source == null || !(request instanceof JsonArray rows)) {
			return ConfigEditResult.error(ConfigEditResult.Status.INVALID_VALUE, key);
		}
		var removed = new LinkedHashSet<String>();
		for (var row : rows) {
			if (!row.isJsonPrimitive() || !row.getAsString().startsWith("-")) {
				return ConfigEditResult.error(ConfigEditResult.Status.INVALID_VALUE, key);
			}
			removed.add(row.getAsString().substring(1));
		}
		int offset = 0;
		if (!key.equals(baseKey(key))) {
			try {
				int page = Integer.parseInt(key.substring(baseKey(key).length() + 1));
				if (page < 2 || page > Integer.MAX_VALUE / ConfigChoices.LIMIT) throw new NumberFormatException();
				offset = (page - 1) * ConfigChoices.LIMIT;
			}
			catch (NumberFormatException malformed) {
				return ConfigEditResult.error(ConfigEditResult.Status.INVALID_VALUE, key);
			}
		}
		JsonArray before = pageOf(source.read.apply(server), offset);
		removed.forEach(id -> source.remove.accept(server, id));
		JsonArray after = pageOf(source.read.apply(server), offset);
		return ConfigEditResult.ok(List.of(new ConfigEditResult.Change(key, before, after, ConfigEntry.Restart.NONE)));
	}
}
