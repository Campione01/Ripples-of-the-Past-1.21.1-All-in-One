package rotp.core.config.editor.client;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

import javax.annotation.Nullable;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;

import rotp.core.api.stand.StandWorldRecords;
import rotp.core.client.ui.utils.SearchQuery;
import rotp.core.config.editor.ConfigChoices;
import rotp.core.config.editor.ConfigChoices.Choice;
import rotp.core.config.editor.ConfigChoices.Detail;
import rotp.core.config.editor.ConfigChoices.IconKind;
import rotp.core.config.editor.ConfigChoices.Mark;
import rotp.core.config.editor.ConfigEntry;

/**
 * The tick boxes of a list whose items the server offers: which are ticked, which ticked one the server no longer offers,
 * the order the card shows and the value it writes. The order is fixed when the card opens, so a row never moves under
 * the hand: items the server no longer offers first (they want a look), then the ticked ones, then the rest, each in the
 * server's order. The value written keeps the server's order, then what it no longer offers in the stored order.
 * <p>
 * A marked list ({@link ConfigChoices#registerMarked}) holds one prefix or none per item instead of a tick: an item "ticked"
 * is one with a prefix, and the value written is {@code prefix + id}.
 */
public final class ConfigChecklist {
	public record Item(String id, String name, @Nullable String translationKey, boolean offered, IconKind icon, @Nullable Detail detail) {
		public Item(String id, String name, @Nullable String translationKey, boolean offered) {
			this(id, name, translationKey, offered, IconKind.NONE, null);
		}
	}

	private final List<String> offeredOrder = new ArrayList<>();
	private final List<Item> items = new ArrayList<>();
	// id to its prefix, "" for a plain list's tick
	private final Map<String, String> ticked = new LinkedHashMap<>();
	@Nullable
	private final List<Mark> marks;
	private final String key;

	public ConfigChecklist(ConfigEntry entry) {
		key = entry.key();
		marks = entry.listMarks();
		List<Choice> offered = entry.listChoices() != null ? entry.listChoices() : List.of();
		offered.forEach(choice -> offeredOrder.add(choice.id()));
		Map<String, String> stored = read(entry.value(), marks);
		for (String id : stored.keySet()) {
			if (!offeredOrder.contains(id)) {
				items.add(gone(id));
			}
		}
		offered.stream().filter(choice -> stored.containsKey(choice.id())).forEach(choice -> items.add(item(choice)));
		offered.stream().filter(choice -> !stored.containsKey(choice.id())).forEach(choice -> items.add(item(choice)));
		ticked.putAll(stored);
	}

	private static Item item(Choice choice) {
		return new Item(choice.id(), choice.name(), choice.translationKey(), true, choice.icon(), choice.detail());
	}

	private static Item gone(String id) {
		return new Item(id, id, null, false);
	}

	public List<Item> items() {
		return List.copyOf(items);
	}

	/** Whether the items carry prefixes rather than ticks. */
	public boolean isMarked() {
		return marks != null;
	}

	/** The marked list's prefixes, in their order; empty for a plain list. */
	public List<Mark> marks() {
		return marks != null ? marks : List.of();
	}

	/**
	 * The items the search leaves ({@link SearchQuery}: name or id words, {@code mod:} for the id's namespace and the mod's
	 * name); all for an empty search.
	 */
	public List<Item> shown(String query, Function<Item, String> shownName) {
		SearchQuery search = SearchQuery.parse(query);
		if (search.isEmpty()) {
			return items();
		}
		return items.stream().filter(item -> search.matchesId(shownName.apply(item), shownId(item),
				SearchQuery.modName(SearchQuery.namespace(item.id())))).toList();
	}

	/** The id the card shows, searches and draws the item by; a row of a world's list has a mark of its own behind it. */
	public String shownId(Item item) {
		return StandWorldRecords.shownId(key, item.id());
	}

	public boolean isTicked(String id) {
		return ticked.containsKey(id);
	}

	public void toggle(String id) {
		if (ticked.remove(id) == null && items.stream().anyMatch(item -> item.id().equals(id))) {
			ticked.put(id, "");
		}
	}

	/** The prefix the item carries, null for none. */
	@Nullable
	public String markOf(String id) {
		String prefix = ticked.get(id);
		return prefix == null || prefix.isEmpty() && marks != null ? null : prefix;
	}

	/** Gives the item this prefix, or takes its prefix away (null). */
	public void setMark(String id, @Nullable String prefix) {
		if (prefix == null) {
			ticked.remove(id);
		}
		else if (items.stream().anyMatch(item -> item.id().equals(id))) {
			ticked.put(id, prefix);
		}
	}

	/** How many items carry this prefix. */
	public int count(String prefix) {
		return (int) ticked.values().stream().filter(prefix::equals).count();
	}

	/** Ticks what the value names and nothing else (Reset to default); an item it names that the server does not offer joins the top. */
	public void setTo(JsonElement value) {
		ticked.clear();
		Map<String, String> wanted = read(value, marks);
		int at = 0;
		for (String id : wanted.keySet()) {
			if (items.stream().noneMatch(item -> item.id().equals(id))) {
				items.add(at++, gone(id));
			}
		}
		ticked.putAll(wanted);
	}

	public int tickedCount() {
		return ticked.size();
	}

	public int offeredCount() {
		return offeredOrder.size();
	}

	public JsonArray value() {
		JsonArray array = new JsonArray(ticked.size());
		offeredOrder.stream().filter(ticked::containsKey).forEach(id -> array.add(ticked.get(id) + id));
		ticked.keySet().stream().filter(id -> !offeredOrder.contains(id)).forEach(id -> array.add(ticked.get(id) + id));
		return array;
	}

	/** The same items ticked (with the same prefixes) as the value names, in any order: a hand-ordered file is not a change. */
	public boolean sameAs(JsonElement value) {
		return ticked.equals(read(value, marks));
	}

	/** How many items a checklist entry has ticked, and how many the server offers: the row's summary. */
	public static int tickedCount(ConfigEntry entry) {
		return read(entry.value(), entry.listMarks()).size();
	}

	public static int offeredCount(ConfigEntry entry) {
		return entry.listChoices() != null ? entry.listChoices().size() : 0;
	}

	/** How many of a marked list's items carry each prefix, in the marks' order: the row's summary. */
	public static Map<Mark, Integer> markCounts(ConfigEntry entry) {
		Map<Mark, Integer> counts = new LinkedHashMap<>();
		if (entry.listMarks() == null) {
			return counts;
		}
		Map<String, String> stored = read(entry.value(), entry.listMarks());
		for (Mark mark : entry.listMarks()) {
			counts.put(mark, (int) stored.values().stream().filter(mark.prefix()::equals).count());
		}
		return counts;
	}

	// id to prefix; an item of a marked list with none of its prefixes keeps its whole text as the id
	private static Map<String, String> read(JsonElement value, @Nullable List<Mark> marks) {
		Map<String, String> read = new LinkedHashMap<>();
		if (value != null && value.isJsonArray()) {
			for (JsonElement item : value.getAsJsonArray()) {
				if (item.isJsonPrimitive()) {
					String text = item.getAsString();
					Mark mark = marks != null ? ConfigChoices.markOf(text, marks) : null;
					if (mark != null) {
						read.putIfAbsent(text.substring(mark.prefix().length()), mark.prefix());
					}
					else {
						read.putIfAbsent(text, "");
					}
				}
			}
		}
		return read;
	}
}
