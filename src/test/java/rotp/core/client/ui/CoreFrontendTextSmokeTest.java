package rotp.core.client.ui;

import java.io.IOException;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import rotp.core.client.ui.text.StandSkillText;
import rotp.core.config.client.screen.HudLayoutScreen;
import rotp.core.impl.powers.vampirism.client.VampirismStatsScreen;
import rotp.core.resource.SmallLocales;

import net.minecraft.network.chat.Component;

/**
 * R773 FE redo of the core's earlier draft text: the Chinese key-and-skill separator, the Time Stop names agreed with the
 * King Crimson lane, the hotbar lines of a fully charged session, the time-stop settings in player words, and the time stop's
 * own description of its charge, its interruptions and Temporary Cancel.
 */
public final class CoreFrontendTextSmokeTest {
	private static final List<String> LOCALES = List.of("en_pt", "en_us", "es_es", "es_ve", "it_it", "ja_jp", "lzh", "pt_br",
			"ru_ru", "uk_ua", "zh_cn", "zh_tw", "de_de", "fr_fr", "ko_kr");
	private static final String B8 = "jojo_ripples.config.client.Stand settings.Time Stop.";

	private CoreFrontendTextSmokeTest() {}

	public static void main(String[] args) {
		run();
	}

	public static void run() {
		for (String locale : List.of("zh_tw", "zh_cn")) {
			JsonObject technical = read("assets/technical/lang/" + locale + ".json");
			require("%s：%s".equals(text(technical, "ripples_hud.key_ability")),
					locale + ": a key and its skill are joined by a full-width colon");
			require(text(technical, "key.keyboard.left.control.shortened").startsWith("左"), locale + ": short key names are Chinese");
		}

		JsonObject en = lang("en_us");
		JsonObject tw = lang("zh_tw");
		JsonObject cn = lang("zh_cn");
		require("臨時取消時停".equals(text(tw, "jojo_ripples.ability.time_stop_temporary_cancel"))
				&& "迅捷時停".equals(text(tw, "jojo_ripples.ability.time_stop_swift")), "zh_tw Time Stop names, as King Crimson's 臨時取消時刪/迅捷時刪");
		require("临时取消时停".equals(text(cn, "jojo_ripples.ability.time_stop_temporary_cancel"))
				&& "迅捷时停".equals(text(cn, "jojo_ripples.ability.time_stop_swift")), "zh_cn Time Stop names");
		require(!text(tw, "jojo_ripples.ability.time_resume").matches(".*[A-Za-z].*"), "zh_tw names its Cancel in Chinese");

		for (JsonObject lang : List.of(en, tw, cn)) {
			for (String setting : List.of("ownerMovementMode", "ownerVehicleMode", "frozenEntityContact")) {
				require(!text(lang, B8 + setting + ".tooltip").isBlank(), setting + " has a tooltip");
			}
			for (String stand : List.of("star_platinum", "the_world")) {
				String description = text(lang, "jojo_ripples.skill." + stand + ".time_stop.desc");
				require(description.split("\n").length == 3 && description.contains("%s"),
						stand + ": charge, interruptions and Temporary Cancel, naming the variation key: " + description);
			}
			// WP-T1: the number sits in the stats line the skills screen shows on Shift
			require(text(lang, "jojo_ripples.skill.the_world.time_stop.stats").contains("10%"),
					"The World's stats name the 10% hit that breaks its charge");
			// the owner, 2026-11-26: a stun breaks every time stop charge
			String stun = lang == en ? "stun" : lang == tw ? "暈眩" : "晕眩";
			for (String key : List.of("time_stop", "star_platinum.time_stop", "the_world.time_stop")) {
				require(text(lang, "jojo_ripples.skill." + key + ".desc").contains(stun), key + "'s description names the stun");
			}
		}
		require("Road Roller only".equals(text(en, "jojo_ripples.config.option.ownerVehicleMode.donor_specials"))
				&& "僅限壓路機".equals(text(tw, "jojo_ripples.config.option.ownerVehicleMode.donor_specials"))
				&& "仅限压路机".equals(text(cn, "jojo_ripples.config.option.ownerVehicleMode.donor_specials")),
				"the default vehicle mode says what it is");
		for (String locale : LOCALES) {
			JsonObject lang = lang(locale);
			if (absent(locale, lang, "jojo_ripples.config.option.ownerVehicleMode.donor_specials")) {
				continue;
			}
			String value = text(lang, "jojo_ripples.config.option.ownerVehicleMode.donor_specials");
			require(!value.toLowerCase().contains("donor") && !value.contains("原版模組") && !value.contains("original")
					&& !value.contains("исходного") && !value.contains("оригінального"), locale + " still names the donor mod: " + value);
		}
		require(text(tw, "jojo_ripples.skill.time_stop.desc").contains("「臨時取消時停」"), "the description uses the agreed name");
		require("Your Stand won't let go of what it's holding".equals(text(en, "jojo.message.action_condition.stand_hand_locked")),
				"the locked hand message says what is held");
		require(!text(cn, "coco_jumbo.arrow.inhibited").contains("『"), "an enchantment is no named move: no 『』");
		require(text(tw, "hamonSkill.liquid_walking.desc").contains("%s 可停用"), "a key name keeps its spaces in Chinese");
		// player feedback, R775 PFB-2: the published Part 7 titles, not the near-homophone 彪马
		require("飙马野郎".equals(text(cn, "jojo_ripples.story_part.p7")) && "飆馬野郎".equals(text(tw, "jojo_ripples.story_part.p7")),
				"Part 7 reads 飙马野郎 (zh_cn) and 飆馬野郎 (zh_tw)");
		for (JsonObject lang : List.of(en, tw, cn)) {
			require(!text(lang, StandSkillText.STATS_HINT).isBlank(), "the skills screen's Shift hint has its text");
		}
		// a locale that did not take the shorter description keeps its numbers there and holds an empty stats line; the
		// languages translated in R775 took it, so their stats line may be filled, but only where en_us's is
		for (String locale : LOCALES) {
			if (List.of("en_us", "zh_cn", "zh_tw").contains(locale)) {
				continue;
			}
			JsonObject lang = lang(locale);
			boolean translated = List.of("es_es", "es_ve", "ja_jp", "ru_ru", "uk_ua", "de_de", "fr_fr", "ko_kr").contains(locale);
			for (String key : en.keySet()) {
				if (!key.endsWith(StandSkillText.STATS)) {
					continue;
				}
				String desc = key.substring(0, key.length() - StandSkillText.STATS.length()) + ".desc";
				if (translated) {
					require(!lang.has(key) || lang.get(key).getAsString().isEmpty() || !en.get(key).getAsString().isEmpty(),
							locale + " " + key + " has a stats line where en_us has none");
				}
				else if (lang.has(desc)) {
					require(absent(locale, lang, key) || lang.has(key) && lang.get(key).getAsString().isEmpty(), locale + " " + key + " is not empty");
				}
			}
		}
		skillStats();
		vampireBackbone();
		vampireHamonUser();
		ownerRequests();
	}

	// WP-T1: a skill's numbers live in ".stats"; the description shows them only while Shift is held, else a hint
	private static void skillStats() {
		Map<String, String> words = Map.of(
				"jojo_ripples.skill.knife.desc", "Throws a knife.",
				"jojo_ripples.skill.knife.stats", "Range 12 blocks.",
				"jojo_ripples.skill.wave.desc", "Waves.",
				"jojo_ripples.skill.time_stop.desc", "Stops time.",
				"jojo_ripples.skill.time_stop.stats", "Up to 9 s.",
				"jojo_ripples.skill.the_world.time_stop.desc", "The World stops time.");
		Predicate<String> language = words::containsKey;
		Predicate<String> noSkin = key -> false;

		StandSkillText.StatsKey knife = StandSkillText.statsKey(noSkin, language, null, "jojo_ripples.skill.knife.desc");
		require(knife != null && "jojo_ripples.skill.knife.stats".equals(knife.key()) && !knife.inSkin(),
				"a skill's stats are its .stats key: " + knife);
		Component stats = Component.literal(words.get(knife.key()));
		require(StandSkillText.statsKey(noSkin, language, null, "jojo_ripples.skill.wave.desc") == null,
				"a skill without a .stats key has no stats");
		require(StandSkillText.statsKey(noSkin, language, "jojo_ripples.skill.the_world.time_stop.desc",
				"jojo_ripples.skill.time_stop.desc") == null, "a Stand's own description does not borrow the shared stats");
		require(StandSkillText.statsKey(Set.of("jojo_ripples.skill.time_stop.desc")::contains, language, null,
				"jojo_ripples.skill.time_stop.desc") == null, "a skin's own description does not borrow the language's stats");
		StandSkillText.StatsKey skin = StandSkillText.statsKey(
				Set.of("jojo_ripples.skill.time_stop.desc", "jojo_ripples.skill.time_stop.stats")::contains, language, null,
				"jojo_ripples.skill.time_stop.desc");
		require(skin != null && skin.inSkin(), "a skin's stats come from the skin: " + skin);

		Component desc = Component.literal("Throws a knife.");
		Component hint = Component.literal("Hold Shift for details.");
		String shiftUp = StandSkillText.withStats(desc, stats, false, hint).getString();
		require(shiftUp.startsWith("Throws a knife.") && !shiftUp.contains("Range 12") && shiftUp.endsWith("Hold Shift for details."),
				"with Shift up the stats stay hidden behind the hint: " + shiftUp);
		String shiftDown = StandSkillText.withStats(desc, stats, true, hint).getString();
		require(shiftDown.startsWith("Throws a knife.") && shiftDown.endsWith("Range 12 blocks.") && !shiftDown.contains("Hold Shift"),
				"with Shift down the stats follow the description: " + shiftDown);
		require("Throws a knife.".equals(StandSkillText.withStats(desc, Component.empty(), false, hint).getString()),
				"a skill without stats shows no hint");
		// a locale whose description keeps its numbers has an empty .stats: no English line under it, no hint either
		for (boolean shift : new boolean[] {false, true}) {
			for (Component empty : List.of(Component.literal(""), Component.literal(" "))) {
				require("Throws a knife.".equals(StandSkillText.withStats(desc, empty, shift, hint).getString()),
						"empty stats add no line and no hint, Shift " + (shift ? "down" : "up"));
			}
		}
	}

	// every miss is listed at once
	private static void ownerRequests() {
		List<String> missed = new ArrayList<>();
		achievementText(missed);
		meleeSettingName(missed);
		spanishTexts(missed);
		hudLayoutPage(missed);
		ascensionSpelling(missed);
		unfinishedMarks(missed);
		reworkLine(missed);
		keptLanguages(missed);
		require(missed.isEmpty(), String.join("\n", missed));
	}

	// the owner's own sentence: no text pass rewrites it
	private static void achievementText(List<String> missed) {
		JsonObject tw = lang("zh_tw");
		JsonObject cn = lang("zh_cn");
		check(missed, "命運是沉睡的奴隸".equals(text(tw, "advancements.jojo.sleeping_slave.title"))
				&& "命运是沉睡的奴隶".equals(text(cn, "advancements.jojo.sleeping_slave.title")), "the owner's achievement title");
		check(missed, "所謂命運，不過是沉睡的奴隸……而我們解放了它……這就是勝利……".equals(text(tw, "advancements.jojo.sleeping_slave.description"))
				&& "所谓命运，不过是沉睡的奴隶……而我们解放了它……这就是胜利……".equals(text(cn, "advancements.jojo.sleeping_slave.description")),
				"the achievement says the owner's sentence");
	}

	// the owner's name for the setting; the other languages say the distance of the original work too
	private static void meleeSettingName(List<String> missed) {
		String key = "jojo.config.strictMeleeStandDistance";
		check(missed, "近戰型替身嚴格原作距離".equals(text(lang("zh_tw"), key)) && "近战型替身严格原作距离".equals(text(lang("zh_cn"), key))
				&& "Strict canon melee Stand range".equals(text(lang("en_us"), key)), "the owner's setting name");
		Map<String, String> canon = Map.of("de_de", "original", "fr_fr", "canon", "es_es", "canónica", "ru_ru", "канонич",
				"uk_ua", "канонічн", "ja_jp", "原作", "ko_kr", "원작");
		canon.forEach((locale, word) -> check(missed, text(lang(locale), key).toLowerCase().contains(word),
				locale + ": the setting name leaves out the original work: " + text(lang(locale), key)));
	}

	private static void spanishTexts(List<String> missed) {
		JsonObject es = lang("es_es");
		for (String key : List.of("death.attack.rotp_entityFlewInto", "death.attack.rotp_entityFlewInto.item",
				"jojo_ripples.config.client.abilitySelectionScroll", "commands.standlevel.query.success",
				"stand_hand_slot.main", "stand_hand_slot.off")) {
			check(missed, !text(es, key).matches(".*(experienced|selection|level is|hand slot).*"), "es_es " + key + " is in English");
		}
	}

	// the HUD layout page has no instructing lines, and its header keeps no room for one
	private static void hudLayoutPage(List<String> missed) {
		for (String locale : LOCALES) {
			JsonObject lang = lang(locale);
			check(missed, !lang.has("jojo_ripples.hud_layout.desc") && !lang.has("jojo_ripples.hud_layout.edit_all.hint"),
					locale + " keeps an instructing line of the HUD layout page");
		}
		JsonObject en = lang("en_us");
		Path source = Path.of(System.getProperty("user.dir"))
				.resolve("src/main/java/rotp/core/config/client/screen/HudLayoutScreen.java");
		try {
			Matcher asked = Pattern.compile("TEXT \\+ \"([a-z_.]+)\"").matcher(Files.readString(source));
			while (asked.find()) {
				check(missed, en.has("jojo_ripples.hud_layout." + asked.group(1)), "the page asks for a text no language has: " + asked.group(1));
			}
			HudLayoutScreen screen = new HudLayoutScreen(null);
			Field height = HudLayoutScreen.class.getDeclaredField("windowHeight");
			height.setAccessible(true);
			Method header = HudLayoutScreen.class.getDeclaredMethod("headerHeight");
			header.setAccessible(true);
			for (int tall : new int[] {180, 232, 380}) {
				height.setInt(screen, tall);
				check(missed, (int) header.invoke(screen) == 21, "the search row starts right under the title at a " + tall + " high window");
			}
		}
		catch (IOException | ReflectiveOperationException e) {
			throw new IllegalStateException("CoreFrontendTextSmokeTest: cannot read the HUD layout page", e);
		}
	}

	// the owner writes 昇天 for a soul's ascension
	private static void ascensionSpelling(List<String> missed) {
		JsonObject tw = lang("zh_tw");
		for (String key : List.of("jojo.config.soulAscension", "jojo.config.soulAscension.tooltip",
				"jojo_ripples.config.client.soulAscensionStyle", "jojo_ripples.config.client.soulAscensionStyle.tooltip")) {
			check(missed, text(tw, key).contains("昇天"), "zh_tw " + key + " lacks the owner's 昇天: " + text(tw, key));
		}
	}

	// finished features carry no unfinished-work mark
	private static void unfinishedMarks(List<String> missed) {
		Pattern mark = Pattern.compile("WIP|開發中|开发中|開発中|개발 중|en desarrollo");
		List<String> finished = new ArrayList<>(List.of("jojo_ripples.menu.player.clothes", "block.jojo_ripples.sewing_machine",
				"jojo_ripples.config.client.standMotionTilt", "hamon.techniques.tab"));
		for (String skill : List.of("afterimages", "clacker_volley", "rope_trap", "satiporoja_scarf", "snake_muffler", "syo_barrage",
				"scarlet_overdrive")) {
			finished.add("hamonSkill." + skill + ".name");
		}
		for (String locale : LOCALES) {
			if (SmallLocales.NAMES.contains(locale)) {
				continue;
			}
			JsonObject lang = lang(locale);
			for (String key : finished) {
				check(missed, !lang.has(key) || !mark.matcher(lang.get(key).getAsString()).find(), locale + " " + key + " is marked unfinished");
			}
		}
	}

	// every Hamon skill is implemented: the pick button no longer says that some are being reworked
	private static void reworkLine(List<String> missed) {
		for (String locale : LOCALES) {
			check(missed, !lang(locale).has("hamon.technique.no_reset_warning.2_tmp"), locale + " still has the rework line");
		}
		Path source = Path.of(System.getProperty("user.dir"))
				.resolve("src/main/java/rotp/core/impl/powers/hamon/client/HamonSkillsScreen.java");
		try {
			String screen = Files.readString(source);
			check(missed, !screen.contains("no_reset_warning.2_tmp") && screen.contains("\"hamon.technique.no_reset_warning\""),
					"the pick button's tooltip keeps the red warning and drops the rework line");
		}
		catch (IOException e) {
			throw new IllegalStateException("CoreFrontendTextSmokeTest: cannot read the Hamon skills screen", e);
		}
	}

	// a language kept complete holds every key of en_us and no other
	private static void keptLanguages(List<String> missed) {
		Set<String> english = lang("en_us").keySet();
		for (String locale : LOCALES) {
			if (locale.equals("en_us") || SmallLocales.NAMES.contains(locale)) {
				continue;
			}
			Set<String> own = lang(locale).keySet();
			List<String> lacking = english.stream().filter(key -> !own.contains(key)).toList();
			List<String> extra = own.stream().filter(key -> !english.contains(key)).toList();
			check(missed, lacking.isEmpty() && extra.isEmpty(),
					locale + " differs from en_us: it lacks " + lacking + " and has of its own " + extra);
		}
	}

	private static void check(List<String> missed, boolean condition, String message) {
		if (!condition) {
			missed.add(message);
		}
	}

	private static boolean absent(String locale, JsonObject lang, String key) {
		return SmallLocales.NAMES.contains(locale) && !lang.has(key);
	}

	private static JsonObject lang(String locale) {
		return read("assets/jojo_ripples/lang/" + locale + ".json");
	}

	private static JsonObject read(String file) {
		Path path = Path.of(System.getProperty("user.dir")).resolve("src/main/resources").resolve(file);
		try {
			return JsonParser.parseString(Files.readString(path)).getAsJsonObject();
		}
		catch (IOException e) {
			throw new IllegalStateException("CoreFrontendTextSmokeTest: cannot read " + path, e);
		}
	}

	// the vampire stats page counts the backbone in game ticks, shows seconds, and says so in every language
	private static void vampireBackbone() {
		require("0.0".equals(VampirismStatsScreen.backboneSeconds(0)) && "1.0".equals(VampirismStatsScreen.backboneSeconds(20))
				&& "120.0".equals(VampirismStatsScreen.backboneSeconds(2400)) && "0.5".equals(VampirismStatsScreen.backboneSeconds(10)),
				"the backbone counter is shown in seconds");
		for (String locale : LOCALES) {
			JsonObject lang = lang(locale);
			require(!lang.has("jojo_ripples.hamon.stats.training"), locale + ": the unused training-ticks line is gone");
			if (absent(locale, lang, "jojo_ripples.vampirism.stats.backbone")) {
				continue;
			}
			String line = text(lang, "jojo_ripples.vampirism.stats.backbone");
			require(!line.toLowerCase().contains("tick") && !line.contains("刻") && line.contains("%s")
					&& (locale.startsWith("zh") || locale.equals("ja_jp") ? line.contains("秒") : locale.equals("ko_kr") ? line.endsWith("초")
					: locale.equals("ru_ru") || locale.equals("uk_ua") ? line.endsWith(" с") : line.endsWith(" s")), locale + ": the backbone line counts seconds");
		}
	}

	// one who had no character's technique has no brackets behind the line, not an empty pair
	private static void vampireHamonUser() {
		String line = "jojo_ripples.vampirism.stats.hamon_user";
		Component on = Component.literal("on");
		require(VampirismStatsScreen.hamonUserLine(on, "joseph").equals(Component.translatable(line, on, "joseph"))
				&& VampirismStatsScreen.hamonUserLine(on, "").equals(Component.translatable(line + ".unnamed", on)),
				"the vampire's Hamon line takes the one without brackets when there is no character");
		for (String locale : LOCALES) {
			String unnamed = text(lang(locale), line + ".unnamed");
			require(text(lang(locale), line).startsWith(unnamed) && unnamed.endsWith("%s") && !unnamed.matches(".*[(（].*"),
					locale + ": the same words without the brackets: " + unnamed);
		}
	}

	private static String text(JsonObject lang, String key) {
		require(lang.has(key), "missing " + key);
		return lang.get(key).getAsString();
	}

	private static void require(boolean condition, String message) {
		if (!condition) {
			throw new IllegalStateException("CoreFrontendTextSmokeTest: " + message);
		}
	}
}
