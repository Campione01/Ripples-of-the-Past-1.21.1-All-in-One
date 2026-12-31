package rotp.core.api.stand;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;
import java.util.function.Function;

import javax.annotation.Nullable;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import rotp.core.config.editor.AddonConfigKeys;
import rotp.core.config.editor.ConfigChoices;
import rotp.core.config.editor.ConfigEditResult;
import rotp.core.config.editor.ConfigEntry;
import rotp.core.subsystems.ServerDuplicateCounter.StandHolders;
import rotp.core.subsystems.uniqueness.AppearedStandsData;

/**
 * Views of world data in the server settings editor. Each insertion has its own stable stand#UUID, so that a page opened
 * before a row was made anew cannot take the new one away. Most lists can only be shortened there; one registered with
 * what it may hold offers those too, by their plain ids.
 */
public final class StandWorldRecords {
	public static final String DISCS = "Stand settings.Stand uniqueness.discRecords";
	/** The list of {@link AppearedStands}. */
	public static final String APPEARED = "Stand settings.Stand uniqueness.appearedStands";
	private static final String REMOVE = "-";
	private static final String ADD = "+";
	private record Source(String label, Function<MinecraftServer, List<String>> read, BiConsumer<MinecraftServer, String> remove,
			@Nullable ConfigChoices.Source offered, @Nullable BiConsumer<MinecraftServer, String> add) {}
	private static final Map<String, Source> SOURCES = new ConcurrentHashMap<>();

	static {
		register(DISCS, "jojo.config.discRecords", server -> StandHolders.get(server).discRecords(),
				(server, record) -> StandHolders.get(server).removeDiscRecord(record));
		register(APPEARED, "jojo.config.appearedStands", server -> AppearedStandsData.get(server).records(),
				(server, record) -> AppearedStandsData.get(server).removeRecord(record), ConfigChoices.allStands(),
				(server, stand) -> AppearedStands.add(server, ResourceLocation.parse(stand)));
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
		register(key, new Source(translationKey, read, remove, null, null));
	}

	/**
	 * Registers a world-owned list that an operator may add to as well, once during mod construction. {@code read} gives its
	 * rows as {@code stand#UUID}, at most one for a Stand; {@code offered} the Stands it may hold, by their ids; {@code add}
	 * is handed one of those ids and does nothing for a Stand that is listed already. None may be null; all of them run on
	 * the server thread.
	 */
	public static void register(String key, String translationKey, Function<MinecraftServer, List<String>> read,
			BiConsumer<MinecraftServer, String> remove, ConfigChoices.Source offered, BiConsumer<MinecraftServer, String> add) {
		register(key, new Source(translationKey, read, remove, Objects.requireNonNull(offered, "offered"),
				Objects.requireNonNull(add, "add")));
	}

	private static void register(String key, Source source) {
		if (SOURCES.putIfAbsent(key, source) != null) {
			throw new IllegalArgumentException("Duplicate record list " + key);
		}
	}

	public static boolean isRecordList(String key) {
		return SOURCES.containsKey(baseKey(key));
	}

	private static boolean takesAdditions(String key) {
		Source source = SOURCES.get(baseKey(key));
		return source != null && source.add != null;
	}

	/**
	 * What a list's item is called for the reader: the Stand's own id in a list that offers Stands to add, where a row stands
	 * beside Stands without one; anywhere else the item as it is. Either side.
	 */
	public static String shownId(String key, String item) {
		return takesAdditions(key) ? baseKey(item) : item;
	}

	private static String baseKey(String key) {
		int page = key.lastIndexOf('#');
		return page < 0 ? key : key.substring(0, page);
	}

	public static List<ConfigEntry> entries(MinecraftServer server) {
		var entries = new ArrayList<ConfigEntry>();
		SOURCES.forEach((key, source) -> {
			var records = source.read.apply(server);
			var offered = source.offered != null ? source.offered.choices(server) : List.<ConfigChoices.Choice>of();
			// Split long histories at the editor's existing list size without truncating the saved data.
			int offset = 0;
			do {
				String page = offset == 0 ? key : key + "#" + (1 + offset / ConfigChoices.LIMIT);
				entries.add(entry(page, pageOf(records, offset), offered));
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

	/** The list as it is after an edit, with these rows; what it offers besides is what {@code before} offered. Either side. */
	public static ConfigEntry withRows(ConfigEntry before, JsonArray rows) {
		return entry(before.key(), rows, before.listChoices() != null ? before.listChoices() : List.of());
	}

	private static ConfigEntry entry(String key, JsonArray rows, List<ConfigChoices.Choice> offered) {
		var choices = takesAdditions(key) ? withOffered(rows, offered) : rowsOnly(key, rows);
		// The current snapshot is also the reset target. Resetting preferences must not erase world history.
		return new ConfigEntry(key, AddonConfigKeys.group(key), ConfigEntry.Side.SERVER, ConfigEntry.Kind.LIST,
				ConfigEntry.Kind.STRING, rows, rows, null, null, List.of(), ConfigEntry.Restart.NONE, false,
				SOURCES.get(baseKey(key)).label, choices);
	}

	private static List<ConfigChoices.Choice> rowsOnly(String key, JsonArray rows) {
		var choices = new ArrayList<ConfigChoices.Choice>();
		for (var row : rows) {
			String id = row.getAsString();
			int split = id.lastIndexOf('#');
			String name = split < 0 ? id : id.substring(0, DISCS.equals(baseKey(key)) ? Math.min(split + 9, id.length()) : split);
			choices.add(ConfigChoices.Choice.of(id, name));
		}
		return choices;
	}

	// each row by its Stand's name, then the Stands that have none; "offered" may hold rows of an earlier state too
	private static List<ConfigChoices.Choice> withOffered(JsonArray rows, List<ConfigChoices.Choice> offered) {
		var stands = new LinkedHashMap<String, ConfigChoices.Choice>();
		for (var choice : offered) stands.putIfAbsent(baseKey(choice.id()), choice);
		var choices = new ArrayList<ConfigChoices.Choice>();
		for (var row : rows) {
			String id = row.getAsString();
			var stand = stands.remove(baseKey(id));
			choices.add(stand != null ? withId(stand, id) : ConfigChoices.Choice.of(id, baseKey(id)));
		}
		for (var stand : stands.entrySet()) {
			if (choices.size() == ConfigChoices.LIMIT) break;
			choices.add(withId(stand.getValue(), stand.getKey()));
		}
		return choices;
	}

	private static ConfigChoices.Choice withId(ConfigChoices.Choice stand, String id) {
		return new ConfigChoices.Choice(id, stand.name(), stand.translationKey(), stand.icon(), stand.detail());
	}

	/**
	 * What the operator changed in the snapshot they saw, for {@link #edit}: only the rows unticked and the Stands newly
	 * ticked, never the list as a whole. Client side.
	 */
	public static JsonArray edits(ConfigEntry opened, JsonArray ticked) {
		var before = new LinkedHashSet<>(opened.value().getAsJsonArray().asList());
		var after = new LinkedHashSet<>(ticked.asList());
		JsonArray edits = new JsonArray();
		for (var row : before) {
			if (!after.contains(row)) edits.add(REMOVE + row.getAsString());
		}
		for (var stand : after) {
			if (!before.contains(stand)) edits.add(ADD + stand.getAsString());
		}
		return edits;
	}

	/**
	 * Takes the changes of {@link #edits} over into the list as it is now: a row that is gone or was made anew since is left
	 * alone, a Stand that is listed already is not listed twice. All of it or, if any part of the request is not one this
	 * list takes, nothing. Server thread; the caller has asked whether the sender may.
	 */
	public static ConfigEditResult edit(MinecraftServer server, String key, @Nullable JsonElement request) {
		Source source = SOURCES.get(baseKey(key));
		if (source == null || !(request instanceof JsonArray rows)) {
			return ConfigEditResult.error(ConfigEditResult.Status.INVALID_VALUE, key);
		}
		var removed = new LinkedHashSet<String>();
		var added = new LinkedHashSet<String>();
		for (var row : rows) {
			String change = row.isJsonPrimitive() ? row.getAsString() : "";
			if (change.startsWith(REMOVE)) {
				removed.add(change.substring(REMOVE.length()));
			}
			else if (change.startsWith(ADD) && source.add != null) {
				added.add(change.substring(ADD.length()));
			}
			else {
				return ConfigEditResult.error(ConfigEditResult.Status.INVALID_VALUE, key);
			}
		}
		if (!added.isEmpty() && !source.offered.choices(server).stream().map(ConfigChoices.Choice::id).toList().containsAll(added)) {
			return ConfigEditResult.error(ConfigEditResult.Status.INVALID_VALUE, key);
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
		added.forEach(id -> source.add.accept(server, id));
		JsonArray after = pageOf(source.read.apply(server), offset);
		return ConfigEditResult.ok(List.of(new ConfigEditResult.Change(key, before, after, ConfigEntry.Restart.NONE)));
	}
}
