package rotp.core.config.editor.client;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Stream;

import javax.annotation.Nullable;

import net.minecraft.resources.ResourceLocation;
import rotp.core.config.editor.AddonConfigKeys;
import rotp.core.config.editor.ConfigEntry;
import rotp.core.config.editor.ConfigEntry.Side;
import rotp.core.config.editor.StandConfigKeys;
import rotp.core.powersystem.standpower.StandStats.StatWithValue;

/**
 * What the classic look of the settings (ClientModSettings.uiStyle CLASSIC) lists. That look is the official ROTP 1.21.1
 * settings screen: a column of mods, the Client, Gameplay and Stands tabs, and each mod's own rows on them, switches and
 * choices two to a line and a number on a line of its own. Every row of both stores is on exactly one mod's tab.
 */
public final class ClassicConfigLayout {
	public static final String CORE = "jojo_ripples";

	/** What a mod's button in the column shows: the core's logo, a Stand's icon, the add-on's own item, or its name's letter. */
	public enum ModMark { LOGO, STAND, ITEM, NAME }

	/**
	 * The official column shows the icon a mod registers for it, else a blank button; an add-on here registers none, so
	 * its first Stand's icon stands in, else its first item (Blood Bottle's bottle), else the first letter of its name
	 * (Ripples Reworked has neither).
	 */
	public static ModMark modMark(String mod, boolean hasStandIcon, boolean hasItem) {
		if (CORE.equals(mod)) {
			return ModMark.LOGO;
		}
		if (hasStandIcon) {
			return ModMark.STAND;
		}
		return hasItem ? ModMark.ITEM : ModMark.NAME;
	}

	/** The first letter or digit of the mod's name in capitals, of its id where the name has none. */
	public static String nameMark(String name, String mod) {
		for (String text : List.of(name, mod)) {
			for (int at = 0; at < text.length(); at += Character.charCount(text.codePointAt(at))) {
				int point = text.codePointAt(at);
				if (Character.isLetterOrDigit(point)) {
					return Character.toString(Character.toUpperCase(point));
				}
			}
		}
		return "";
	}

	/** The official screen's three tabs, each with the page of the new look it stands for. */
	public enum Tab {
		CLIENT("CLIENT"), COMMON("GAMEPLAY"), STANDS("STANDS");

		private final String page;

		Tab(String page) {
			this.page = page;
		}

		public String page() {
			return page;
		}

		public static Tab ofPage(String page) {
			for (Tab tab : values()) {
				if (tab.page.equals(page)) {
					return tab;
				}
			}
			return CLIENT;
		}
	}

	/** Buttons side by side, one field, or the buttons under the Resolve music row, the HUD section or the Stand's. */
	public enum LineKind { BUTTONS, FIELD, RESOLVE_BGM, HUD_LAYOUT, STAND_SKIN_PRESETS }

	public record Line(LineKind kind, List<ConfigEntry> cells) {
		public Line {
			cells = List.copyOf(cells);
		}
	}

	/** A heading and its rows: a core section's id, or a group's path (an add-on's, or a Stand's group); the top of a file has none. */
	public record Category(@Nullable String section, @Nullable String group, List<ConfigEntry> rows) {
		public Category {
			rows = List.copyOf(rows);
		}
	}

	/** A Stand's tab: its stat fields in the official's order beside the hexagon, then its other groups. */
	public record StandRows(List<ConfigEntry> stats, List<Category> groups) {
		public StandRows {
			stats = List.copyOf(stats);
			groups = List.copyOf(groups);
		}
	}

	private ClassicConfigLayout() {}

	/** The mod a row is of: the core's own (with its catalog files), an add-on's by its id, a Stand's by its namespace. */
	public static String modOf(ConfigEntry entry) {
		if (ConfigWidgetRules.isStand(entry)) {
			ResourceLocation stand = StandConfigKeys.standId(entry.key());
			return stand != null ? stand.getNamespace() : CORE;
		}
		return ConfigWidgetRules.isAddon(entry) ? AddonConfigKeys.modId(entry.key()) : CORE;
	}

	public static Tab tabOf(ConfigEntry entry) {
		if (entry.side() == Side.CLIENT) {
			return Tab.CLIENT;
		}
		return ConfigWidgetRules.isStand(entry) ? Tab.STANDS : Tab.COMMON;
	}

	/** Every mod with a row to show, by id, as the official orders its mods. */
	public static List<String> mods(List<ConfigEntry> client, List<ConfigEntry> server) {
		Set<String> mods = new TreeSet<>();
		Stream.concat(client.stream(), server.stream()).filter(ConfigWidgetRules::isShown).forEach(entry -> mods.add(modOf(entry)));
		return List.copyOf(mods);
	}

	/** The same with the add-ons that have a page of their own ({@code AddonSettingsPages}), also those with no row. */
	public static List<String> mods(List<ConfigEntry> client, List<ConfigEntry> server, Collection<String> pageMods) {
		Set<String> mods = new TreeSet<>(mods(client, server));
		mods.addAll(pageMods);
		return List.copyOf(mods);
	}

	/** The tab with an add-on's own pages of that side: a page is the mod's, never one Stand's. */
	public static Tab pageTab(Side side) {
		return side == Side.CLIENT ? Tab.CLIENT : Tab.COMMON;
	}

	/** Whether the row is on this mod's tab, on the Stands tab this Stand's. */
	public static boolean inView(ConfigEntry entry, String mod, Tab tab, @Nullable ResourceLocation stand) {
		if (!ConfigWidgetRules.isShown(entry) || tabOf(entry) != tab || !modOf(entry).equals(mod)) {
			return false;
		}
		return tab != Tab.STANDS || Objects.equals(stand, StandConfigKeys.standId(entry.key()));
	}

	/** A mod's rows of a tab, from the store that holds that tab's rows. */
	public static List<ConfigEntry> rows(String mod, Tab tab, List<ConfigEntry> entries) {
		return entries.stream().filter(entry -> ConfigWidgetRules.isShown(entry) && tabOf(entry) == tab && modOf(entry).equals(mod)).toList();
	}

	public static boolean hasTab(String mod, Tab tab, List<ConfigEntry> entries) {
		return entries.stream().anyMatch(entry -> ConfigWidgetRules.isShown(entry) && tabOf(entry) == tab && modOf(entry).equals(mod));
	}

	/** A Client or Gameplay tab: the core's rows in its sections, then the groups of its catalog files; an add-on's in its groups. */
	public static List<Category> categories(String mod, Tab tab, List<ConfigEntry> entries) {
		List<ConfigEntry> rows = rows(mod, tab, entries);
		List<Category> categories = new ArrayList<>();
		List<ConfigEntry> rest = rows;
		if (mod.equals(CORE)) {
			Set<String> placed = new HashSet<>();
			for (ConfigWidgetRules.Section section : ConfigWidgetRules.sections(tab == Tab.CLIENT ? Side.CLIENT : Side.SERVER, rows)) {
				categories.add(new Category(section.id(), null, section.entries()));
				section.entries().forEach(entry -> placed.add(entry.key()));
			}
			rest = rows.stream().filter(entry -> !placed.contains(entry.key())).toList();
		}
		for (ConfigWidgetRules.Block block : ConfigWidgetRules.blocks(rest, modId -> modId)) {
			for (ConfigWidgetRules.Group group : block.groups()) {
				categories.add(new Category(null, group.path(), group.entries()));
			}
		}
		return categories;
	}

	/** A number or a text has a line of its own; everything else is a button. */
	public static boolean isField(ConfigEntry entry) {
		return switch (ConfigWidgetRules.widgetKind(entry)) {
			case SLIDER, NUMBER, TEXT -> true;
			default -> false;
		};
	}

	/**
	 * The official's grid: buttons two to a line, a field on a line of its own and the next button on a new line. The Resolve
	 * music's folder and preview come on the line under its button, the core's HUD section ends with the HUD layout and its
	 * section of the player's Stand with the Stand skin presets.
	 */
	public static List<Line> lines(Category category, String mod, Tab tab) {
		List<Line> lines = new ArrayList<>();
		List<ConfigEntry> pair = null;
		for (ConfigEntry row : category.rows()) {
			if (isField(row)) {
				close(lines, pair);
				pair = null;
				lines.add(new Line(LineKind.FIELD, List.of(row)));
				continue;
			}
			if (pair == null) {
				pair = new ArrayList<>();
			}
			pair.add(row);
			if (ConfigWidgetRules.isResolveBgm(row)) {
				close(lines, pair);
				pair = null;
				lines.add(new Line(LineKind.RESOLVE_BGM, List.of(row)));
			}
			else if (pair.size() == 2) {
				close(lines, pair);
				pair = null;
			}
		}
		close(lines, pair);
		if (mod.equals(CORE) && tab == Tab.CLIENT && "hud".equals(category.section())) {
			lines.add(new Line(LineKind.HUD_LAYOUT, List.of()));
		}
		if (mod.equals(CORE) && tab == Tab.CLIENT && "your_stand".equals(category.section())) {
			lines.add(new Line(LineKind.STAND_SKIN_PRESETS, List.of()));
		}
		return lines;
	}

	private static void close(List<Line> lines, @Nullable List<ConfigEntry> pair) {
		if (pair != null && !pair.isEmpty()) {
			lines.add(new Line(LineKind.BUTTONS, pair));
		}
	}

	/** The Stands of a mod's Stands tab, those the server listed. */
	public static List<ResourceLocation> stands(String mod, List<ConfigEntry> server) {
		return List.copyOf(ConfigWidgetRules.standIds(rows(mod, Tab.STANDS, server)));
	}

	public static StandRows standRows(ResourceLocation stand, List<ConfigEntry> server) {
		List<ConfigEntry> own = server.stream()
				.filter(entry -> ConfigWidgetRules.isShown(entry) && stand.equals(StandConfigKeys.standId(entry.key()))).toList();
		List<ConfigEntry> stats = new ArrayList<>();
		// the random weight is no stat of the hexagon's: it stays with Obtainable, as the new look shows it
		for (StatWithValue stat : StatWithValue.values()) {
			own.stream().filter(entry -> StandConfigKeys.field(entry.key()).equals(stat.nameInJson()) && ConfigWidgetRules.standGroup(entry).equals("stats"))
					.findFirst().ifPresent(stats::add);
		}
		List<Category> groups = new ArrayList<>();
		for (String group : ConfigWidgetRules.STAND_GROUPS) {
			List<ConfigEntry> rows = own.stream().filter(entry -> !stats.contains(entry) && ConfigWidgetRules.standGroup(entry).equals(group)).toList();
			if (!rows.isEmpty()) {
				groups.add(new Category(null, group, rows));
			}
		}
		return new StandRows(stats, groups);
	}
}
