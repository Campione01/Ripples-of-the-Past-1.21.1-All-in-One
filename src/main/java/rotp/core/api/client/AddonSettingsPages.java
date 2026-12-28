package rotp.core.api.client;

import java.util.List;
import java.util.Objects;
import java.util.concurrent.ConcurrentSkipListMap;
import java.util.function.Function;

import javax.annotation.Nullable;

import org.jetbrains.annotations.ApiStatus;

import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import rotp.core.config.editor.ConfigEntry.Side;
import rotp.core.core.JojoMod;
import rotp.core.util.functions.OptionalText;

/**
 * An add-on's own page on the JoJo menu's settings: a row with the page's name, its small text and a button that opens it,
 * for something a player looks for in the settings and that is no single value (an editor, a page of settings the core
 * cannot list). The row is where the add-on's settings of that side are: on the card of its Stand when it has one, else
 * under the add-on's name on the Client or the Gameplay page, also when it has no other setting there. The settings'
 * search finds it by its name and its id. In the official look the same page is a button on the add-on's tab.
 * <p>
 * Register on the client, for instance in FMLClientSetupEvent.
 */
public final class AddonSettingsPages {
	private static final ConcurrentSkipListMap<ResourceLocation, Page> PAGES = new ConcurrentSkipListMap<>();

	private AddonSettingsPages() {}

	/**
	 * @param id        the add-on's mod id and the page's own name
	 * @param side      CLIENT for what is this player's own, SERVER for a world's: shown only while a world's settings are
	 * @param name      the row's name
	 * @param smallText one short sentence under it, or empty
	 * @param screen    makes the page; it is given the settings screen, which the page opens again when it closes
	 */
	public record Page(ResourceLocation id, Side side, Component name, Component smallText, Function<Screen, Screen> screen) {
		public Page {
			Objects.requireNonNull(id, "id");
			Objects.requireNonNull(side, "side");
			Objects.requireNonNull(name, "name");
			Objects.requireNonNull(smallText, "smallText");
			Objects.requireNonNull(screen, "screen");
		}

		/** The sentence under the name; empty also when no language file has it. */
		@Override
		public Component smallText() {
			return OptionalText.says(smallText) ? smallText : Component.empty();
		}
	}

	/** An id is registered once: a second page under it is a mistake and throws. */
	public static void register(ResourceLocation id, Side side, Component name, Component smallText, Function<Screen, Screen> screen) {
		Page page = new Page(id, side, name, smallText, screen);
		if (PAGES.putIfAbsent(id, page) != null) {
			throw new IllegalArgumentException("A settings page " + id + " is already registered");
		}
	}

	/** The pages of one side, by id. */
	public static List<Page> pages(Side side) {
		return PAGES.values().stream().filter(page -> page.side() == side).toList();
	}

	/** The page's screen, or null when the add-on could not make it: the settings then stay open. */
	@ApiStatus.Internal
	@Nullable
	public static Screen open(Page page, Screen settings) {
		try {
			Screen screen = page.screen().apply(settings);
			if (screen == null) {
				JojoMod.LOGGER.warn("The settings page {} made no screen", page.id());
			}
			return screen;
		}
		catch (RuntimeException failure) {
			JojoMod.LOGGER.warn("The settings page {} failed to open", page.id(), failure);
			return null;
		}
	}
}
