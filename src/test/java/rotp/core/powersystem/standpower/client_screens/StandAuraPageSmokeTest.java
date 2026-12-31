package rotp.core.powersystem.standpower.client_screens;

import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.IntFunction;
import java.util.function.Predicate;
import java.util.stream.Stream;

import javax.imageio.ImageIO;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.font.GlyphInfo;
import com.mojang.blaze3d.font.GlyphProvider;
import com.mojang.serialization.JsonOps;

import net.minecraft.client.InputType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.font.FontSet;
import net.minecraft.client.gui.font.providers.UnihexProvider;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.PackResources;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.StringDecomposer;
import rotp.core.config.client.ClientModSettings;
import rotp.core.config.client.StandAuraLook;
import rotp.core.config.client.StandAuraSettings;
import rotp.core.config.client.screen.ModConfigScreen;
import rotp.core.config.editor.ConfigEntry;
import rotp.core.config.editor.client.ClientConfigStore;
import rotp.core.config.editor.client.ConfigStore;
import rotp.core.config.editor.client.ConfigWidgetRules;

/**
 * The aura's paper pages, opened as a player opens them, in each language that has their words: every row is as wide as the
 * page and none lies on another, and no value of a button or of the speed is wider than its row, where it would run to and fro
 * or be cut. Measured with the game's glyphs, both with its usual font and with "Force Unicode Font".
 */
public final class StandAuraPageSmokeTest {
	private static final List<String> LOCALES = List.of("en_us", "zh_tw", "zh_cn", "de_de", "es_es", "fr_fr", "ja_jp", "ko_kr", "ru_ru", "uk_ua");
	private static final int[][] SCREENS = {{480, 300}, {640, 400}};
	private static final String DISPLAY = "jojo_ripples.stand_display.";
	/** What a paper button (ConfigControls.PaperAction) and a paper slider (PaperSlider) keep free beside their text. */
	private static final int BUTTON_MARGINS = 4;
	private static final int SLIDER_MARGINS = 6;

	private StandAuraPageSmokeTest() {}

	public static void run() {
		try {
			everyValueFitsItsRow();
		}
		catch (IOException | ReflectiveOperationException e) {
			throw new IllegalStateException(e);
		}
	}

	private static void everyValueFitsItsRow() throws IOException, ReflectiveOperationException {
		JsonObject assets = assetIndex();
		Map<Integer, Integer> bitmaps = bitmapAdvances();
		GlyphProvider unicode = unicodeGlyphs(assets);
		IntFunction<Float> unicodeAdvance = codePoint -> codePoint == ' ' ? 4.0F : unicode.getGlyph(codePoint).getAdvance();
		Map<String, Font> fonts = Map.of(
				"usual", font(codePoint -> bitmaps.containsKey(codePoint) ? (float) bitmaps.get(codePoint) : unicodeAdvance.apply(codePoint)),
				"Unicode", font(unicodeAdvance));
		Path directory = Files.createTempDirectory(Files.createDirectories(Path.of("build/tmp").toAbsolutePath()), "aura-page-");
		File settings = directory.resolve("client_settings.json").toFile();
		List<String> problems = new ArrayList<>();
		Map<String, String> longest = new HashMap<>();
		try {
			ClientModSettings.init(settings);
			ClientModSettings.edit(edited -> edited.standAura.flowSpeed = 2.5F, false);
			for (String locale : LOCALES) {
				Language.inject(new Words(locale, assets));
				for (int[] size : SCREENS) {
					checkPages(locale, size, fonts, problems, longest);
				}
			}
			theResetsSayWhatComes(problems);
		}
		finally {
			Files.deleteIfExists(settings.toPath());
			Files.deleteIfExists(directory);
		}
		LOCALES.forEach(locale -> System.out.println("aura page, longest text of a row, " + locale + ": " + longest.get(locale)));
		if (!problems.isEmpty()) {
			throw new AssertionError("the aura's page: " + problems.size() + " problems\n" + String.join("\n", problems));
		}
	}

	/** A number of the player's own, made from another look than the classic one: the settings screen's dialogs name the number that comes. */
	private static void theResetsSayWhatComes(List<String> problems) throws ReflectiveOperationException {
		String noise = "standAura.noiseScale";
		StandAuraSettings.Parameter parameter = StandAuraSettings.PARAMETERS.stream().filter(one -> noise.endsWith("." + one.name()))
				.findFirst().orElseThrow();
		Method listed = ModConfigScreen.class.getDeclaredMethod("toDefaults", ConfigStore.class, List.class, boolean.class);
		listed.setAccessible(true);
		for (String reset : List.of("the whole page", "the section", "back to the look")) {
			ClientModSettings.edit(settings -> {
				settings.standAura = new StandAuraSettings();
				settings.standAura.choose(StandAuraLook.ANIME_FLAME);
				parameter.set(settings.standAura, 7.0F);
			}, false);
			ClientConfigStore store = new ClientConfigStore();
			List<String> keys = store.entries().stream().filter(entry -> entry.key().startsWith("standAura.") && ConfigWidgetRules.isModified(entry))
					.map(ConfigEntry::key).filter(key -> !reset.equals("back to the look") || key.equals(noise)).toList();
			boolean wholePage = reset.equals("the whole page");
			Object row = ((List<?>) listed.invoke(null, store, keys, wholePage)).getLast();
			Method after = row.getClass().getDeclaredMethod("after");
			after.setAccessible(true);
			String said = ((Component) after.invoke(row)).getString();
			boolean done = wholePage ? store.resetAll(entry -> true, null) : store.resetKeys(keys, null);
			String came = ConfigWidgetRules.valueNumber(store.entry(noise), store.entry(noise).value());
			if (!done || !said.equals(came)) {
				problems.add("reset of " + reset + ": the dialog says " + said + ", " + came + " comes");
			}
		}
	}

	private static void checkPages(String locale, int[] size, Map<String, Font> fonts, List<String> problems, Map<String, String> longest)
			throws ReflectiveOperationException {
		StandDisplaySettingsScreen screen = open(fonts.get("usual"), size);
		widget(screen, shows("aura_settings")).onPress();
		int sliders = StandAuraSettings.PARAMETERS.size();
		int page = 1;
		// the switch and the mode on every page; on the first the look, whom it shows on, the colour, the speed and the movement
		checkPage(screen, locale, size, page, 2 + 5, fonts, problems, longest);
		for (; sliders > 0; sliders -= 5) {
			widget(screen, button -> button.getMessage().getString().equals(">")).onPress();
			checkPage(screen, locale, size, ++page, 2 + Math.min(sliders, 5), fonts, problems, longest);
		}
	}

	private static void checkPage(StandDisplaySettingsScreen screen, String locale, int[] size, int page, int rowsWanted,
			Map<String, Font> fonts, List<String> problems, Map<String, String> longest) {
		String where = locale + " " + size[0] + "x" + size[1] + " page " + page + ": ";
		boolean firstPage = page == 1;
		int rowWidth = screen.getWindowWidth() - 40;
		int navigationY = widget(screen, shows("display")).getY();
		List<AbstractWidget> rows = screen.children().stream().map(AbstractWidget.class::cast).filter(widget -> widget.getY() < navigationY)
				.sorted(Comparator.comparingInt(AbstractWidget::getY)).toList();
		if (rows.size() != rowsWanted) {
			problems.add(where + rows.size() + " rows, not " + rowsWanted);
		}
		int free = screen.getWindowY(screen);
		for (AbstractWidget row : rows) {
			String name = row.getMessage().getString();
			if (row.getX() != screen.getWindowX(screen) + 20 || row.getWidth() != rowWidth) {
				problems.add(where + "not a row of its own: " + name);
			}
			if (row.getY() < free || row.getBottom() > navigationY) {
				problems.add(where + "lies on another: " + name);
			}
			free = row.getBottom();
			// a fine slider cuts a long name short, and it stands still
			if (row instanceof AbstractSliderButton && !firstPage) {
				continue;
			}
			int room = row.getWidth() - (row instanceof AbstractSliderButton ? SLIDER_MARGINS : BUTTON_MARGINS);
			Set<String> values = new LinkedHashSet<>();
			while (values.add(row.getMessage().getString())) {
				fonts.forEach((fontName, font) -> {
					String text = row.getMessage().getString();
					int width = font.width(row.getMessage());
					if (width > room) {
						problems.add(where + width + " wide in a room of " + room + " (" + fontName + " font): " + text);
					}
					String kept = longest.get(locale);
					if (kept == null || Integer.parseInt(kept.substring(0, kept.indexOf(' '))) < width) {
						longest.put(locale, width + " of " + room + ", " + text + " (" + fontName + " font)");
					}
				});
				if (row instanceof AbstractButton button) {
					button.onPress();
				}
			}
		}
	}

	private static Predicate<AbstractWidget> shows(String key) {
		String text = Component.translatable(DISPLAY + key).getString();
		return widget -> widget.getMessage().getString().equals(text);
	}

	private static AbstractButton widget(StandDisplaySettingsScreen screen, Predicate<AbstractWidget> wanted) {
		return screen.children().stream().filter(AbstractButton.class::isInstance).map(AbstractButton.class::cast).filter(wanted)
				.findFirst().orElseThrow();
	}

	private static StandDisplaySettingsScreen open(Font font, int[] size) throws ReflectiveOperationException {
		Minecraft minecraft = allocate(Minecraft.class);
		set(Minecraft.class, minecraft, "font", font);
		set(Minecraft.class, minecraft, "lastInputType", InputType.MOUSE);
		StandDisplaySettingsScreen screen = new StandDisplaySettingsScreen(null, null);
		set(Screen.class, screen, "minecraft", minecraft);
		set(Screen.class, screen, "font", font);
		screen.width = size[0];
		screen.height = size[1];
		screen.init();
		return screen;
	}

	private static Font font(IntFunction<Float> advances) {
		FontSet glyphs = new FontSet(null, ResourceLocation.withDefaultNamespace("default")) {
			@Override
			public GlyphInfo getGlyphInfo(int codePoint, boolean filterFishyGlyphs) {
				float advance = advances.apply(codePoint);
				GlyphInfo.SpaceGlyphInfo glyph = () -> advance;
				return glyph;
			}
		};
		return new Font(id -> glyphs, false);
	}

	/** As BitmapProvider reckons them; it reads its pictures through OpenGL's libraries, which are not here. */
	private static Map<Integer, Integer> bitmapAdvances() throws IOException {
		Map<Integer, Integer> advances = new HashMap<>();
		for (JsonElement element : json(resource("/assets/minecraft/font/include/default.json")).getAsJsonArray("providers")) {
			JsonObject provider = element.getAsJsonObject();
			JsonArray lines = provider.getAsJsonArray("chars");
			BufferedImage image;
			try (InputStream file = resource("/assets/minecraft/textures/" + ResourceLocation.parse(provider.get("file").getAsString()).getPath())) {
				image = ImageIO.read(file);
			}
			int cellWidth = image.getWidth() / lines.get(0).getAsString().codePointCount(0, lines.get(0).getAsString().length());
			int cellHeight = image.getHeight() / lines.size();
			float scale = (provider.has("height") ? provider.get("height").getAsInt() : 8) / (float) cellHeight;
			for (int line = 0; line < lines.size(); line++) {
				int[] codePoints = lines.get(line).getAsString().codePoints().toArray();
				for (int column = 0; column < codePoints.length; column++) {
					if (codePoints[column] != 0 && codePoints[column] != ' ') {
						int width = inkWidth(image, column * cellWidth, line * cellHeight, cellWidth, cellHeight);
						advances.putIfAbsent(codePoints[column], (int) (0.5 + width * scale) + 1);
					}
				}
			}
		}
		return advances;
	}

	private static int inkWidth(BufferedImage image, int left, int top, int cellWidth, int cellHeight) {
		for (int x = cellWidth - 1; x >= 0; x--) {
			for (int y = 0; y < cellHeight; y++) {
				if (image.getRGB(left + x, top + y) >>> 24 != 0) {
					return x + 1;
				}
			}
		}
		return 0;
	}

	private static GlyphProvider unicodeGlyphs(JsonObject assets) throws IOException {
		for (JsonElement provider : json(asset(assets, "minecraft/font/include/unifont.json")).getAsJsonArray("providers")) {
			if (provider.getAsJsonObject().get("hex_file").getAsString().endsWith("unifont.zip")) {
				return UnihexProvider.Definition.CODEC.codec().parse(JsonOps.INSTANCE, provider).getOrThrow().unpack().left().orElseThrow()
						.load(new Assets(assets));
			}
		}
		throw new AssertionError("the game's assets have no Unicode font");
	}

	private static InputStream resource(String path) {
		InputStream file = StandAuraPageSmokeTest.class.getResourceAsStream(path);
		if (file == null) {
			throw new AssertionError("no " + path + " on the class path");
		}
		return file;
	}

	private static JsonObject json(InputStream file) throws IOException {
		try (InputStreamReader reader = new InputStreamReader(file, StandardCharsets.UTF_8)) {
			return JsonParser.parseReader(reader).getAsJsonObject();
		}
	}

	private static Path assetsRoot() {
		return Path.of(System.getProperty("rotp.assetsRoot",
				Path.of(System.getProperty("user.home"), ".gradle", "caches", "neoformruntime", "assets").toString()));
	}

	/** The game's own asset cache, never written. */
	private static JsonObject assetIndex() throws IOException {
		try (Stream<Path> indexes = Files.list(assetsRoot().resolve("indexes"))) {
			for (Path index : indexes.filter(path -> path.toString().endsWith(".json")).sorted().toList()) {
				JsonObject objects = json(Files.newInputStream(index)).getAsJsonObject("objects");
				if (objects != null && objects.has("minecraft/font/unifont.zip")) {
					return objects;
				}
			}
		}
		throw new AssertionError("the local asset index has no Unicode font under " + assetsRoot());
	}

	private static InputStream asset(JsonObject assets, String name) throws IOException {
		String hash = assets.getAsJsonObject(name).get("hash").getAsString();
		return Files.newInputStream(assetsRoot().resolve("objects").resolve(hash.substring(0, 2)).resolve(hash));
	}

	private static <T> T allocate(Class<T> type) throws ReflectiveOperationException {
		Class<?> unsafe = Class.forName("sun.misc.Unsafe");
		Field instance = unsafe.getDeclaredField("theUnsafe");
		instance.setAccessible(true);
		return type.cast(unsafe.getMethod("allocateInstance", Class.class).invoke(instance.get(null), type));
	}

	private static void set(Class<?> type, Object target, String name, Object value) throws ReflectiveOperationException {
		Field field = type.getDeclaredField(name);
		field.setAccessible(true);
		field.set(target, value);
	}

	/** The mod's words and the game's in one language, English where it has none, as the game falls back. */
	private static final class Words extends Language {
		private final Map<String, String> words = new HashMap<>();

		private Words(String locale, JsonObject assets) throws IOException {
			read(resource("/assets/minecraft/lang/en_us.json"));
			read(resource("/assets/jojo_ripples/lang/en_us.json"));
			if (!locale.equals("en_us")) {
				read(asset(assets, "minecraft/lang/" + locale + ".json"));
				read(resource("/assets/jojo_ripples/lang/" + locale + ".json"));
			}
		}

		private void read(InputStream file) throws IOException {
			try (file) {
				Language.loadFromJson(file, words::put);
			}
		}

		@Override
		public String getOrDefault(String key, String defaultValue) {
			return words.getOrDefault(key, defaultValue);
		}

		@Override
		public boolean has(String key) {
			return words.containsKey(key);
		}

		@Override
		public Map<String, String> getLanguageData() {
			return words;
		}

		@Override
		public boolean isDefaultRightToLeft() {
			return false;
		}

		@Override
		public FormattedCharSequence getVisualOrder(FormattedText text) {
			return sink -> text.visit((style, part) -> StringDecomposer.iterateFormatted(part, style, sink) ? Optional.empty()
					: FormattedText.STOP_ITERATION, Style.EMPTY).isEmpty();
		}
	}

	/** What the Unicode font asks of the game's packs: its glyph file. */
	private record Assets(JsonObject index) implements ResourceManager {
		@Override
		public InputStream open(ResourceLocation location) throws IOException {
			return asset(index, location.getNamespace() + "/" + location.getPath());
		}

		@Override
		public Optional<Resource> getResource(ResourceLocation location) {
			return Optional.empty();
		}

		@Override
		public Set<String> getNamespaces() {
			return Set.of();
		}

		@Override
		public List<Resource> getResourceStack(ResourceLocation location) {
			return List.of();
		}

		@Override
		public Map<ResourceLocation, Resource> listResources(String path, Predicate<ResourceLocation> filter) {
			return Map.of();
		}

		@Override
		public Map<ResourceLocation, List<Resource>> listResourceStacks(String path, Predicate<ResourceLocation> filter) {
			return Map.of();
		}

		@Override
		public Stream<PackResources> listPacks() {
			return Stream.empty();
		}
	}
}
