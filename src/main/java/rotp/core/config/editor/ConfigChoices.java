package rotp.core.config.editor;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import javax.annotation.Nullable;

import net.minecraft.Util;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.server.ServerLifecycleHooks;
import rotp.core.api.world.DimensionNames;
import rotp.core.core.JojoMod;
import rotp.core.core.JojoRegistries;
import rotp.core.powersystem.standpower.datapack.DataDrivenStandsLoader;

/**
 * The items a list setting may hold, offered by the server: the settings screen shows such a list as one tick box per
 * item, and a write that names an item the server does not offer is refused. An item already stored, or in the default,
 * stays allowed when the server stops offering it (a removed mod's dimension), so it can be shown as such and unticked.
 * <p>
 * An add-on registers once, for one of its own list-of-strings values, for example right after building its spec:
 * <pre>{@code ConfigChoices.register(D4CConfig.PARALLEL_DIMENSIONS, ConfigChoices.dimensions());}</pre>
 * A list without a source stays the plain list editor.
 * <p>
 * A list whose items carry a prefix, such as {@code +id} and {@code -id}, registers with {@link #registerMarked}: the screen
 * shows each offered item with one button for no prefix and one per prefix, and the stored format stays the prefixed strings.
 */
public final class ConfigChoices {
	/** As many items as a list value may hold; a source that offers more is cut here, with one log line. */
	public static final int LIMIT = 1024;
	// what the screen's wire takes for one id, name or key, and what a stored list item may be
	static final int TEXT_LIMIT = 160;
	private static final int ITEM_BYTES = 256;
	private static final int MARK_LIMIT = 8;

	private static final Map<ModConfigSpec.ConfigValue<?>, Source> SOURCES = new ConcurrentHashMap<>();
	private static final Map<ModConfigSpec.ConfigValue<?>, List<Mark>> MARKS = new ConcurrentHashMap<>();
	private static final Set<String> WARNED = ConcurrentHashMap.newKeySet();

	private ConfigChoices() {}

	/** What the screen draws beside an item: nothing, the creature, the Stand's head or the item. Drawn on the client. */
	public enum IconKind { NONE, ENTITY, STAND, ITEM }

	/** The tone of an item's verdict, each its own colour: taken, taken with a limit, can be let in, not taken. */
	public enum Tone { ACCEPTED, LIMITED, ALLOWABLE, REFUSED }

	/**
	 * A prefix a marked list's items may carry: the prefix itself ({@code "+"}), the translation key of its button
	 * ({@code "Allow"}) and of its count in the row's summary, with one {@code %s} ({@code "Allowed %s"}).
	 */
	public record Mark(String prefix, String buttonKey, String summaryKey) {
		public Mark {
			Objects.requireNonNull(prefix, "prefix");
			Objects.requireNonNull(buttonKey, "buttonKey");
			Objects.requireNonNull(summaryKey, "summaryKey");
			if (prefix.isEmpty()) {
				throw new IllegalArgumentException("A mark needs a prefix");
			}
		}
	}

	/**
	 * Whether one mark may be set on an item, and the translation key that says why not: null when it may, and when the
	 * verdict's own line says it already.
	 */
	public record MarkUse(String prefix, boolean usable, @Nullable String reasonKey) {
		public MarkUse {
			Objects.requireNonNull(prefix, "prefix");
		}

		public static MarkUse usable(String prefix) {
			return new MarkUse(prefix, true, null);
		}

		/** One the verdict's own line speaks for. */
		public static MarkUse blocked(String prefix) {
			return new MarkUse(prefix, false, null);
		}

		public static MarkUse blocked(String prefix, String reasonKey) {
			return new MarkUse(prefix, false, reasonKey);
		}
	}

	/**
	 * The verdict on one item as the source sees it: the translation key of its line, its tone, and the marks that can be set
	 * on it. A mark it does not name is usable.
	 */
	public record Detail(String translationKey, Tone tone, List<MarkUse> marks) {
		public Detail {
			Objects.requireNonNull(translationKey, "translationKey");
			Objects.requireNonNull(tone, "tone");
			marks = List.copyOf(marks);
		}

		public boolean usable(String prefix) {
			return marks.stream().noneMatch(use -> use.prefix().equals(prefix) && !use.usable());
		}

		/** Why the mark is blocked, a translation key; null when it is not, or when this verdict's own line says it. */
		@Nullable
		public String reasonKey(String prefix) {
			return marks.stream().filter(use -> use.prefix().equals(prefix) && !use.usable()).map(MarkUse::reasonKey)
					.filter(Objects::nonNull).findFirst().orElse(null);
		}
	}

	/**
	 * One item: the id the list stores, the name shown, and a translation key the client may know for that name (else the
	 * name is shown as it is); what the screen draws beside it, and the source's verdict on it (null for none).
	 */
	public record Choice(String id, String name, @Nullable String translationKey, IconKind icon, @Nullable Detail detail) {
		public Choice {
			Objects.requireNonNull(id, "id");
			Objects.requireNonNull(name, "name");
			icon = icon != null ? icon : IconKind.NONE;
		}

		public Choice(String id, String name, @Nullable String translationKey) {
			this(id, name, translationKey, IconKind.NONE, null);
		}

		public static Choice of(String id, String name) {
			return new Choice(id, name, null);
		}
	}

	@FunctionalInterface
	public interface Source {
		/** The items offered now. Called on the server thread each time the screen reads the settings and each time one is written. */
		List<Choice> choices(MinecraftServer server);
	}

	/**
	 * Offers this list's items from {@code source}. The value must be a list of strings (an empty default counts as one);
	 * a second call for the same value replaces the first.
	 */
	public static void register(ModConfigSpec.ConfigValue<? extends List<? extends String>> value, Source source) {
		Objects.requireNonNull(value, "value");
		Objects.requireNonNull(source, "source");
		Object defaultValue = value.getDefault();
		if (!(defaultValue instanceof List<?> list) || !list.stream().allMatch(String.class::isInstance)) {
			throw new IllegalArgumentException("A choice source needs a list of strings: " + String.join(".", value.getPath()));
		}
		SOURCES.put(value, source);
	}

	/**
	 * Offers this list's items from {@code source}, each stored with one of {@code marks}' prefixes or not at all: the
	 * stored strings are {@code prefix + id} as before, and a write must give every item a known prefix and every id once.
	 * The prefixes must not start one another.
	 */
	public static void registerMarked(ModConfigSpec.ConfigValue<? extends List<? extends String>> value, Source source, List<Mark> marks) {
		Objects.requireNonNull(marks, "marks");
		if (marks.isEmpty() || marks.size() > MARK_LIMIT) {
			throw new IllegalArgumentException("A marked list needs 1 to " + MARK_LIMIT + " marks");
		}
		for (Mark mark : marks) {
			for (Mark other : marks) {
				if (mark != other && other.prefix().startsWith(mark.prefix())) {
					throw new IllegalArgumentException("Prefix " + other.prefix() + " starts with " + mark.prefix());
				}
			}
		}
		register(value, source);
		MARKS.put(value, List.copyOf(marks));
	}

	/** Whether the value's items are offered by a source. */
	public static boolean hasSource(ModConfigSpec.ConfigValue<?> value) {
		return SOURCES.containsKey(value);
	}

	/** The marks of a marked list, null for any other value. */
	@Nullable
	public static List<Mark> marks(ModConfigSpec.ConfigValue<?> value) {
		return MARKS.get(value);
	}

	/** The mark of a stored item, null when it starts with none of them. */
	@Nullable
	public static Mark markOf(String item, List<Mark> marks) {
		for (Mark mark : marks) {
			if (item.startsWith(mark.prefix())) {
				return mark;
			}
		}
		return null;
	}

	/**
	 * The dimensions of the running server, the Overworld first, then by id, each with the name DimensionNames gives it.
	 */
	public static Source dimensions() {
		return server -> {
			List<ResourceLocation> ids = new ArrayList<>();
			server.levelKeys().forEach(key -> ids.add(key.location()));
			ids.sort(Comparator.comparing((ResourceLocation id) -> !id.equals(Level.OVERWORLD.location()))
					.thenComparing(id -> !"minecraft".equals(id.getNamespace()))
					.thenComparing(ResourceLocation::toString));
			List<Choice> choices = new ArrayList<>(ids.size());
			for (ResourceLocation id : ids) {
				choices.add(new Choice(id.toString(), DimensionNames.words(id.getPath()), DimensionNames.key(id)));
			}
			return choices;
		};
	}

	/**
	 * The Stands of the game, the core's first, then by id: the name is the Stand's own ({@code stand.<namespace>.<path>}),
	 * else the path in words, and the screen draws the Stand's head. For a list of Stand ids, such as the Stands kept out of
	 * the Arrows' pool.
	 */
	public static Source stands() {
		return server -> standChoices(JojoRegistries.DEFAULT_STANDS_REG.keySet());
	}

	/** {@link #stands} and, after them, those the server's data packs add, by their ids where no language names them. */
	public static Source allStands() {
		return server -> {
			List<Choice> choices = new ArrayList<>(stands().choices(server));
			DataDrivenStandsLoader.serverDatapackStandIds().filter(id -> !JojoRegistries.DEFAULT_STANDS_REG.containsKey(id)).sorted()
					.forEach(id -> choices.add(new Choice(id.toString(), id.toString(), Util.makeDescriptionId("stand", id),
							IconKind.STAND, null)));
			return choices;
		};
	}

	static List<Choice> standChoices(Iterable<ResourceLocation> stands) {
		List<ResourceLocation> ids = new ArrayList<>();
		stands.forEach(ids::add);
		ids.sort(Comparator.comparing((ResourceLocation id) -> !JojoMod.MOD_ID.equals(id.getNamespace()))
				.thenComparing(ResourceLocation::toString));
		List<Choice> choices = new ArrayList<>(ids.size());
		for (ResourceLocation id : ids) {
			choices.add(new Choice(id.toString(), words(id.getPath()), Util.makeDescriptionId("stand", id), IconKind.STAND, null));
		}
		return choices;
	}

	/** The items offered now, cut to what one entry carries; null when no source offers this value's items. */
	@Nullable
	static List<Choice> offered(ModConfigSpec.ConfigValue<?> value) {
		Source source = SOURCES.get(value);
		if (source == null) {
			return null;
		}
		MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
		if (server == null) {
			return List.of();
		}
		String name = String.join(".", value.getPath());
		List<Choice> raw;
		try {
			raw = source.choices(server);
		}
		// an add-on's source that fails costs its items, never the page: what is stored stays shown and can be unticked
		catch (RuntimeException broken) {
			if (WARNED.add(name + " failed")) {
				JojoMod.getLogger().warn("Core config editor: the choices of {} could not be read", name, broken);
			}
			return List.of();
		}
		if (raw == null) {
			return List.of();
		}
		List<Choice> kept = new ArrayList<>(Math.min(raw.size(), LIMIT));
		Set<String> ids = new HashSet<>();
		int left = 0;
		for (Choice choice : raw) {
			if (choice == null || !fitsItem(choice.id()) || !ids.add(choice.id()) || kept.size() == LIMIT) {
				left++;
				continue;
			}
			String shown = choice.name().isBlank() ? choice.id() : clip(choice.name());
			String key = fits(choice.translationKey()) ? choice.translationKey() : null;
			kept.add(new Choice(choice.id(), shown, key, choice.icon(), fittingDetail(choice.detail())));
		}
		if (left > 0 && WARNED.add(name + " left")) {
			JojoMod.getLogger().warn("Core config editor leaves {} of the choices of {} out: a blank, repeated or too long id, or more than {}",
					left, name, LIMIT);
		}
		return List.copyOf(kept);
	}

	// a verdict whose keys the wire cannot carry is dropped, not cut: half a key names nothing
	@Nullable
	private static Detail fittingDetail(@Nullable Detail detail) {
		if (detail == null || !fits(detail.translationKey()) || detail.marks().size() > MARK_LIMIT) {
			return null;
		}
		for (MarkUse use : detail.marks()) {
			if (!fits(use.prefix()) || use.reasonKey() != null && !fits(use.reasonKey())) {
				return null;
			}
		}
		return detail;
	}

	private static boolean fits(@Nullable String text) {
		return text != null && text.length() <= TEXT_LIMIT;
	}

	/**
	 * Whether a write of these items keeps to the value's source: each item offered now, stored now or in the default, and
	 * none twice. A marked list's items must each start with one of its prefixes, and the ids under them count once. A value
	 * without a source takes any items its spec takes.
	 */
	static boolean allows(ModConfigSpec.ConfigValue<?> value, List<?> items) {
		List<Choice> offered = offered(value);
		if (offered == null) {
			return true;
		}
		List<Mark> marks = marks(value);
		Set<String> allowed = new HashSet<>();
		offered.forEach(choice -> allowed.add(choice.id()));
		addIds(allowed, value.getDefault(), marks);
		try {
			addIds(allowed, value.getRaw(), marks);
		}
		catch (IllegalStateException notLoaded) {
			// nothing is stored yet: only what is offered and the default
		}
		Set<Object> seen = new HashSet<>();
		for (Object item : items) {
			if (!(item instanceof String text)) {
				return false;
			}
			String id = text;
			if (marks != null) {
				Mark mark = markOf(text, marks);
				if (mark == null) {
					return false;
				}
				id = text.substring(mark.prefix().length());
			}
			if (!allowed.contains(id) || !seen.add(id)) {
				return false;
			}
		}
		return true;
	}

	/** The reason a refused prefix gives when its source names none. */
	public static final String BLOCKED_REASON = JojoMod.MOD_ID + ".config.screen.marked.blocked";

	/**
	 * Why a write of a marked list's items sets a prefix its source's verdict blocks on that item ({@link Detail#usable}),
	 * a translation key; null when it sets none. An item stored so already may stay, as the screen keeps it pressed: what
	 * is refused is a prefix newly set. A client changed to send one anyway is refused here, not only on its screen.
	 */
	@Nullable
	static String blockedReason(ModConfigSpec.ConfigValue<?> value, List<?> items) {
		List<Mark> marks = marks(value);
		List<Choice> offered = marks != null ? offered(value) : null;
		if (offered == null) {
			return null;
		}
		Map<String, Detail> details = new HashMap<>();
		offered.forEach(choice -> {
			if (choice.detail() != null) {
				details.put(choice.id(), choice.detail());
			}
		});
		Set<Object> stored = new HashSet<>();
		try {
			if (value.getRaw() instanceof List<?> now) {
				stored.addAll(now);
			}
		}
		catch (IllegalStateException notLoaded) {
			// nothing is stored yet
		}
		for (Object item : items) {
			if (!(item instanceof String text) || stored.contains(text)) {
				continue;
			}
			Mark mark = markOf(text, marks);
			Detail detail = mark != null ? details.get(text.substring(mark.prefix().length())) : null;
			if (detail != null && !detail.usable(mark.prefix())) {
				String reason = detail.reasonKey(mark.prefix());
				return reason != null ? reason : BLOCKED_REASON;
			}
		}
		return null;
	}

	/** A write refused for a prefix its source blocks, with the source's reason. */
	static final class BlockedMark extends IllegalArgumentException {
		private final String reasonKey;

		BlockedMark(String reasonKey) {
			super("A prefix the source blocks: " + reasonKey);
			this.reasonKey = reasonKey;
		}

		String reasonKey() {
			return reasonKey;
		}
	}

	private static void addIds(Set<String> into, @Nullable Object list, @Nullable List<Mark> marks) {
		if (list instanceof List<?> items) {
			items.forEach(item -> {
				if (item instanceof String text) {
					Mark mark = marks != null ? markOf(text, marks) : null;
					into.add(mark != null ? text.substring(mark.prefix().length()) : text);
				}
			});
		}
	}

	private static boolean fitsItem(@Nullable String id) {
		return id != null && !id.isBlank() && id.length() <= TEXT_LIMIT && id.getBytes(StandardCharsets.UTF_8).length <= ITEM_BYTES;
	}

	private static String clip(String name) {
		return name.length() <= TEXT_LIMIT ? name : name.substring(0, TEXT_LIMIT - 3) + "...";
	}

	// "twilight_forest" reads "Twilight Forest"
	private static String words(String path) {
		String last = path.substring(path.lastIndexOf('/') + 1);
		StringBuilder words = new StringBuilder(last.length());
		for (String word : last.split("[_\\-]+")) {
			if (!word.isEmpty()) {
				if (!words.isEmpty()) {
					words.append(' ');
				}
				words.append(word.substring(0, 1).toUpperCase(Locale.ROOT)).append(word.substring(1));
			}
		}
		return words.isEmpty() ? path : words.toString();
	}

	/** The marks of a value's entry for the screen, cut to what the wire carries; null for a list without marks. */
	@Nullable
	static List<Mark> entryMarks(ModConfigSpec.ConfigValue<?> value) {
		List<Mark> marks = MARKS.get(value);
		if (marks == null) {
			return null;
		}
		for (Mark mark : marks) {
			if (!fits(mark.prefix()) || !fits(mark.buttonKey()) || !fits(mark.summaryKey())) {
				return null;
			}
		}
		return marks;
	}
}
