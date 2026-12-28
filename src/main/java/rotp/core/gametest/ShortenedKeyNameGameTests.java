package rotp.core.gametest;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import java.util.regex.Pattern;

import com.google.gson.JsonParser;

import rotp.core.client.input.controlscheme.VariationKeyName;
import rotp.core.client.ui.text.StandSkillText;
import rotp.core.client.util.functions.ShortenText;
import rotp.core.core.JojoMod;
import rotp.core.impl.powers.hamon.ModHamonSkills;
import rotp.core.impl.powers.hamon.client.HamonSkillsText;
import rotp.core.impl.stands.StandInitCrazyDiamond;
import rotp.core.init.ModItems;
import rotp.core.init.power.ModStands;
import rotp.core.powersystem.MovesetBuilder;
import rotp.core.powersystem.standpower.StandUnlockableSkill;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.contents.KeybindContents;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * 1.16 ClientUtil.getShortenedTranslationKey: HUD key labels use "<key>.shortened" only when that
 * entry exists, otherwise the full translated key name (never the raw "key.keyboard.*" string).
 */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class ShortenedKeyNameGameTests {
	private static final Pattern SNEAK_WORDING = Pattern.compile("sneak|furtiv|スニーク|подкрад|підкрад",
			Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

	private ShortenedKeyNameGameTests() {}

	@GameTest(template = "empty", timeoutTicks = 20)
	public static void keyWithoutShortNameShowsFullName(GameTestHelper helper) {
		Language lang = new MapLanguage(Map.of(
				"key.keyboard.tab", "Tab",
				"key.keyboard.escape", "Escape",
				"key.keyboard.escape.shortened", "Esc",
				"key.mouse", "Button %1$s",
				"key.mouse.shortened", "MB%1$s"));

		// no ".shortened" entry: full name, as 1.16
		Component tab = ShortenText.shortenIfAble(lang, Component.translatable("key.keyboard.tab"));
		expect(helper, lang, tab, "key.keyboard.tab", "Tab");
		expect(helper, lang, ShortenText.shortenedTranslatable(lang, "key.keyboard.tab"), "key.keyboard.tab", "Tab");

		// ".shortened" entry present: short name
		Component esc = ShortenText.shortenIfAble(lang, Component.translatable("key.keyboard.escape"));
		expect(helper, lang, esc, "key.keyboard.escape.shortened", "Esc");

		// args survive: extra mouse button 4 -> MB4
		Component mb4 = ShortenText.shortenIfAble(lang, Component.translatable("key.mouse", 4));
		expect(helper, lang, mb4, "key.mouse.shortened", "MB%1$s");
		Object[] args = ((TranslatableContents) mb4.getContents()).getArgs();
		helper.assertTrue(Arrays.equals(args, new Object[] { 4 }), "mouse button args lost: " + Arrays.toString(args));

		// non-translatable names pass through
		Component literal = Component.literal("X");
		helper.assertTrue(ShortenText.shortenIfAble(lang, literal) == literal, "a literal key name was rewritten");

		// global-language overloads use the same rule (this key has no ".shortened" entry anywhere)
		String none = "rotp.gametest.no_short_name";
		expect(helper, null, ShortenText.shortenIfAble(Component.translatable(none)), none, null);
		expect(helper, null, ShortenText.shortenedTranslatable(none), none, null);
		expect(helper, null, ShortenText.shortenedTranslatable(none, 7), none, null);
		helper.succeed();
	}

	// a server knows no keys and writes the mapping's name in their place
	@GameTest(template = "empty", timeoutTicks = 20)
	public static void aCardLetsTheClientNameItsKey(GameTestHelper helper) {
		Component controls = assertAsksForKey(helper, MovesetBuilder.MANUAL_CONTROL, MovesetBuilder.MANUAL_CONTROL_KEY_NAME);
		helper.assertValueEqual(controls.getString(), MovesetBuilder.MANUAL_CONTROL_KEY_NAME, "The card's line");
		assertAsksForKey(helper, StandInitCrazyDiamond.UNCRAFT, StandInitCrazyDiamond.UNCRAFT_KEY_NAME);
		assertAsksForKey(helper, "choose_lifeform", ModStands.SWITCH_SPECIAL.keyMappingName);
		helper.succeed();
	}

	private static Component assertAsksForKey(GameTestHelper helper, String skill, String keyName) {
		Component controls = StandSkillText.controls(null, null, StandUnlockableSkill.startingAbility(skill));
		helper.assertTrue(controls.getContents() instanceof TranslatableContents text && text.getArgs().length == 1
				&& text.getArgs()[0] instanceof Component key && key.getContents() instanceof KeybindContents keybind
				&& keybind.getName().equals(keyName), "The card of " + skill + " does not ask for " + keyName + ": " + controls);
		helper.assertTrue(controls.getString().contains(keyName), "The card of " + skill + " does not write its key: " + controls.getString());
		return controls;
	}

	@GameTest(template = "empty", timeoutTicks = 20)
	public static void standSkillControlsFollowTheVariationKeyName(GameTestHelper helper) {
		Language previousLanguage = Language.getInstance();
		AtomicReference<Component> boundKey = new AtomicReference<>(Component.literal("Ctrl"));
		StandUnlockableSkill room = StandUnlockableSkill.startingAbility("test_room");
		StandUnlockableSkill literal = StandUnlockableSkill.startingAbility("test_literal_controls");
		StandUnlockableSkill missing = StandUnlockableSkill.startingAbility("test_missing_controls");
		try {
			Field keyName = VariationKeyName.class.getDeclaredField("name");
			keyName.setAccessible(true);
			Object previousSupplier = keyName.get(null);
			try {
				Language.inject(new MapLanguage(Map.of(
						"jojo_ripples.skill.test_room.controls", "Hold %s and click the room skill.",
						"jojo_ripples.skill.test_literal_controls.controls", "Tap twice.")));
				VariationKeyName.use(boundKey::get);
				helper.assertTrue(StandSkillText.controls(null, null, room).getString().equals("Hold Ctrl and click the room skill."),
						"Add-on controls must substitute the current variation key name");
				boundKey.set(Component.literal("Mouse 4"));
				helper.assertTrue(StandSkillText.controls(null, null, room).getString().equals("Hold Mouse 4 and click the room skill."),
						"Add-on controls must use the new name when rebuilt after a rebind");
				helper.assertTrue(StandSkillText.controls(null, null, literal).getString().equals("Tap twice."),
						"Controls without a placeholder must stay unchanged");
				helper.assertTrue(StandSkillText.controls(null, null, missing).getString().isEmpty(),
						"Missing controls must not show a raw translation key");
			}
			finally {
				Language.inject(previousLanguage);
				keyName.set(null, previousSupplier);
			}
		}
		catch (ReflectiveOperationException exception) {
			throw new AssertionError("Could not isolate the variation key name fixture", exception);
		}
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 20)
	public static void itemAndHamonHintsFollowTheReboundVariationKey(GameTestHelper helper) throws IOException, ReflectiveOperationException {
		Map<String, String> lang = readTranslations(helper, "en_us");
		checkHamonDescriptionTranslations(helper, lang);

		Field keyName = VariationKeyName.class.getDeclaredField("name");
		keyName.setAccessible(true);
		Object previousSupplier = keyName.get(null);
		Language previousLanguage = Language.getInstance();
		AtomicReference<Component> boundKey = new AtomicReference<>();
		try {
			Language.inject(new MapLanguage(lang));
			VariationKeyName.use(boundKey::get);
			for (String key : List.of("Left Control", "Mouse Button 5")) {
				boundKey.set(Component.literal(key));
				List<Component> hints = List.of(
						itemHint(helper, ModItems.KNIFE.get().getDefaultInstance(), "item.jojo_ripples.knife.hint"),
						itemHint(helper, ModItems.TOMMY_GUN.get().getDefaultInstance(), "item.jojo_ripples.tommy_gun.reload_prompt"),
						itemHint(helper, ModItems.WOODEN_COFFIN_OAK.get(DyeColor.RED).get().getDefaultInstance(),
								"block.jojo_ripples.wooden_coffin.hint2"),
						HamonSkillsText.descLines(ModHamonSkills.LIQUID_WALKING_DEF).getFirst(),
						HamonSkillsText.descLines(ModHamonSkills.ROPE_TRAP_DEF).getFirst(),
						HamonSkillsText.descLines(ModHamonSkills.SNAKE_MUFFLER_DEF).getFirst());
				for (Component hint : hints) {
					helper.assertTrue(hint.getString().contains(key), "Expected " + key + " in " + hint.getString());
				}
			}
		}
		finally {
			Language.inject(previousLanguage);
			keyName.set(null, previousSupplier);
		}
		helper.succeed();
	}

	private static void checkHamonDescriptionTranslations(GameTestHelper helper, Map<String, String> english) throws IOException {
		String launcher = "hamonSkill.bubble_launcher.desc";
		String cutter = "hamonSkill.bubble_cutter.desc";
		Map<String, List<String>> boundBubbleDescriptions = Map.of("ja_jp", List.of(cutter));
		List<String> launcherLocales = List.of("ja_jp", "uk_ua");
		for (String locale : List.of("en_pt", "en_us", "es_es", "es_ve", "it_it", "ja_jp", "lzh", "pt_br", "ru_ru", "uk_ua", "zh_cn", "zh_tw", "de_de", "fr_fr", "ko_kr")) {
			Map<String, String> translations = locale.equals("en_us") ? english : readTranslations(helper, locale);
			for (Map.Entry<String, String> entry : translations.entrySet()) {
				String key = entry.getKey();
				if (key.startsWith("hamonSkill.") && key.endsWith(".desc") && !key.equals("hamonSkill.jump.desc")) {
					helper.assertTrue(!SNEAK_WORDING.matcher(entry.getValue()).find(), locale + "/" + key + " still says to sneak");
				}
			}
			if (launcherLocales.contains(locale)) {
				String description = translations.getOrDefault(launcher, "");
				helper.assertTrue(!description.isBlank() && !description.contains("%"),
						locale + "/" + launcher + " must describe the barrage without a modifier key");
			}
			for (String key : boundBubbleDescriptions.getOrDefault(locale, List.of())) {
				String description = translations.getOrDefault(key, "");
				helper.assertTrue(description.contains("%s") || description.contains("%1$s"),
						locale + "/" + key + " must include the bound Variation key");
			}
		}
	}

	private static Map<String, String> readTranslations(GameTestHelper helper, String locale) throws IOException {
		Map<String, String> translations = new HashMap<>();
		try (InputStream json = ShortenedKeyNameGameTests.class.getResourceAsStream("/assets/jojo_ripples/lang/" + locale + ".json")) {
			helper.assertTrue(json != null, "Missing core translations for " + locale);
			JsonParser.parseReader(new InputStreamReader(json, StandardCharsets.UTF_8)).getAsJsonObject()
					.entrySet().forEach(entry -> translations.put(entry.getKey(), entry.getValue().getAsString()));
		}
		return translations;
	}

	private static Component itemHint(GameTestHelper helper, ItemStack stack, String key) {
		List<Component> tooltip = new ArrayList<>();
		stack.getItem().appendHoverText(stack, Item.TooltipContext.of(helper.getLevel()), tooltip, TooltipFlag.NORMAL);
		return tooltip.stream()
				.filter(line -> line.getContents() instanceof TranslatableContents contents && key.equals(contents.getKey()))
				.findFirst().orElseThrow(() -> new AssertionError("Missing tooltip " + key));
	}

	// resolves like vanilla TranslatableContents.decompose
	private static void expect(GameTestHelper helper, Language lang, Component name, String key, String text) {
		helper.assertTrue(name.getContents() instanceof TranslatableContents, "not translatable: " + name);
		TranslatableContents contents = (TranslatableContents) name.getContents();
		helper.assertTrue(key.equals(contents.getKey()), "expected key " + key + ", got " + contents.getKey());
		helper.assertTrue(contents.getFallback() == null, "literal fallback '" + contents.getFallback() + "' on " + key);
		if (lang != null) {
			String shown = lang.getOrDefault(contents.getKey());
			helper.assertTrue(text.equals(shown), "label for " + key + " shows '" + shown + "', expected '" + text + "'");
		}
	}

	private static final class MapLanguage extends Language {
		private final Map<String, String> entries;

		MapLanguage(Map<String, String> entries) {
			this.entries = entries;
		}

		@Override
		public String getOrDefault(String key, String defaultValue) {
			return entries.getOrDefault(key, defaultValue);
		}

		@Override
		public boolean has(String key) {
			return entries.containsKey(key);
		}

		@Override
		public boolean isDefaultRightToLeft() {
			return false;
		}

		@Override
		public FormattedCharSequence getVisualOrder(FormattedText text) {
			return FormattedCharSequence.EMPTY;
		}
	}
}
