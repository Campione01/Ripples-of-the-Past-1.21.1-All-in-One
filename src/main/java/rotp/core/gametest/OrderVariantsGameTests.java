package rotp.core.gametest;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import rotp.core.api.creature.CommanderProfile;
import rotp.core.api.creature.CoreOrders;
import rotp.core.api.creature.CreatureOrderType;
import rotp.core.api.creature.CreatureOrders;
import rotp.core.api.creature.CreaturePanels;
import rotp.core.api.creature.FollowerRow;
import rotp.core.api.creature.OrderVariants;
import rotp.core.core.JojoMod;
import rotp.core.impl.stands.goldexperience.GoldExperienceOrders;
import rotp.core.powersystem.standpower.StandPower;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Pig;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * The order pickers' variants (OrderVariants; owner: 「三總都做，作為選擇指令時的變體」): Timed return and its three touch
 * returns are one entry under 定時還原 everywhere orders are picked, each member with its own parameter; the birth slot
 * offers only the members a lifeform may be born with; the Followers panel only those it can fill now; a picked time
 * goes in 5-second steps up to the order's longest; and the names are written in Chinese and every core locale.
 */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class OrderVariantsGameTests {
	private static final String BATCH = "jojo_ripples_order_variants";
	private static final List<String> OTHER_LOCALES = List.of("es_ve", "it_it", "lzh", "pt_br");
	// translated in R775
	private static final List<String> TRANSLATED_LOCALES = List.of("de_de", "es_es", "fr_fr", "ja_jp", "ko_kr", "ru_ru", "uk_ua");
	private static final List<String> CATEGORIES = List.of("fluids", "explosives", "igniters", "potions", "fireworks", "spawn_eggs",
			"projectiles", "spells");

	private OrderVariantsGameTests() {}

	private static ResourceLocation timed() {
		return GoldExperienceOrders.TIMED_RETURN.getId();
	}

	private static ResourceLocation target() {
		return GoldExperienceOrders.TOUCH_RETURN_TARGET.getId();
	}

	private static ResourceLocation entity() {
		return GoldExperienceOrders.TOUCH_RETURN_ENTITY.getId();
	}

	private static ResourceLocation trap() {
		return GoldExperienceOrders.TOUCH_RETURN_TRAP.getId();
	}

	private static CommanderProfile goldExperience(GameTestHelper helper) {
		CommanderProfile profile = CreatureOrders.profile(GoldExperienceOrders.PROFILE);
		helper.assertTrue(profile != null, "Setup: Gold Experience's commander profile is not registered");
		return profile;
	}

	@GameTest(template = "empty", batch = BATCH, timeoutTicks = 20)
	public static void timedReturnAndItsTouchReturnsAreOneEntryUnderTimedReturn(GameTestHelper helper) {
		helper.assertTrue(CreatureOrders.type(timed()).variantOf() == null, "Timed return is itself a variant");
		for (ResourceLocation variant : List.of(target(), entity(), trap())) {
			helper.assertTrue(timed().equals(CreatureOrders.type(variant).variantOf()), variant + " is not a variant of Timed return");
		}
		CommanderProfile profile = goldExperience(helper);
		List<OrderVariants.Entry> entries = OrderVariants.group(profile.orderIds());
		List<OrderVariants.Entry> holding = entries.stream()
				.filter(entry -> entry.members().stream().anyMatch(id -> List.of(timed(), target(), entity(), trap()).contains(id))).toList();
		helper.assertTrue(holding.size() == 1 && holding.get(0).id().equals(timed()) && holding.get(0).grouped()
				&& holding.get(0).members().equals(List.of(timed(), target(), entity(), trap())),
				"Gold Experience's picker does not show Timed return with its variants as one entry: " + holding);
		// every other order is an entry of its own, in the profile's order
		List<ResourceLocation> others = new ArrayList<>(profile.orderIds());
		others.removeAll(List.of(target(), entity(), trap()));
		helper.assertTrue(entries.stream().map(OrderVariants.Entry::id).toList().equals(others),
				"The picker's entries are not the profile's orders in its order: " + entries);
		helper.assertTrue(entries.stream().filter(entry -> !entry.id().equals(timed())).noneMatch(OrderVariants.Entry::grouped),
				"An order without variants shows a variant selector: " + entries);
		// the parent leads its entry wherever it comes in; variants without it still go under its name
		OrderVariants.Entry late = OrderVariants.group(List.of(trap(), timed(), target())).get(0);
		helper.assertTrue(late.id().equals(timed()) && late.members().equals(List.of(timed(), trap(), target())),
				"Timed return does not lead its entry when listed after a variant: " + late);
		List<OrderVariants.Entry> orphans = OrderVariants.group(List.of(target(), trap(), CoreOrders.FOLLOW.getId()));
		helper.assertTrue(orphans.size() == 2 && orphans.get(0).id().equals(timed()) && orphans.get(0).grouped()
				&& orphans.get(0).members().equals(List.of(target(), trap())) && !orphans.get(1).grouped(),
				"Variants offered without Timed return are not one entry under it: " + orphans);
		helper.succeed();
	}

	@GameTest(template = "empty", batch = BATCH, timeoutTicks = 20)
	public static void theBirthSlotOffersOnlyTheVariantsALifeformMayBeBornWith(GameTestHelper helper) {
		List<OrderVariants.Entry> birth = OrderVariants.atBirth(goldExperience(helper).orderIds());
		OrderVariants.Entry returns = OrderVariants.entryHolding(birth, timed());
		helper.assertTrue(returns != null && returns.id().equals(timed()) && returns.members().equals(List.of(timed(), target(), trap())),
				"The birth slot's Timed return does not offer timed, attack-target touch and trap alone: " + returns);
		helper.assertTrue(OrderVariants.entryHolding(birth, entity()) == null,
				"The birth slot offers the chosen-entity touch, which only an aim gives later");
		for (OrderVariants.Entry entry : birth) {
			for (ResourceLocation id : entry.members()) {
				helper.assertTrue(CreatureOrders.type(id).timing().atBirth(), "The birth slot offers " + id + ", which is never given at birth");
			}
		}
		helper.assertTrue(OrderVariants.entryHolding(birth, CoreOrders.ATTACK.getId()) == null,
				"The birth slot offers Attack, which needs a target picked later");
		helper.succeed();
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void thePanelOffersTheTouchReturnsItCanFillUnderTimedReturn(GameTestHelper helper) {
		CreatureScene scene = CreatureScene.open(helper, 200);
		CreatureScene.TestPlayer owner = scene.player("VariantOwner", scene.at(-3, 0));
		StandPower ge = scene.goldExperience(owner, false);
		Pig pig = scene.mob(EntityType.PIG, scene.at(0, 0), false);
		scene.lifeform(ge, pig);
		FollowerRow row = CreaturePanels.rowOf(owner, pig);
		helper.assertTrue(row != null && row.offered().containsAll(List.of(target(), entity(), trap())) && !row.offered().contains(timed()),
				"Setup: a lifeform's row does not offer the three touch returns, or offers Timed return after birth: "
						+ (row != null ? row.offered() : null));
		List<OrderVariants.Entry> panel = OrderVariants.fillable(row.offered(),
				type -> OrderVariants.panelCanFill(type, GoldExperienceOrders.maxTicks(type.id(), ge)));
		OrderVariants.Entry returns = OrderVariants.entryHolding(panel, target());
		helper.assertTrue(returns != null && returns.id().equals(timed()) && returns.grouped()
				&& returns.members().equals(List.of(target(), entity(), trap())),
				"The panel does not show the touch returns as one Timed return entry: " + returns);
		// a panel that knows no time offers the chosen-entity touch alone, still under Timed return
		List<OrderVariants.Entry> untimed = OrderVariants.fillable(row.offered(), type -> OrderVariants.panelCanFill(type, 0));
		OrderVariants.Entry chosenOnly = OrderVariants.entryHolding(untimed, entity());
		helper.assertTrue(chosenOnly != null && chosenOnly.id().equals(timed()) && chosenOnly.grouped()
				&& chosenOnly.members().equals(List.of(entity())) && OrderVariants.entryHolding(untimed, trap()) == null,
				"Without a time the panel still offers a timed touch return: " + chosenOnly);
		helper.assertTrue(OrderVariants.fillable(row.offered(), type -> false).isEmpty(), "An entry the panel cannot fill is shown");
		helper.succeed();
	}

	@GameTest(template = "empty", batch = BATCH, timeoutTicks = 20)
	public static void aPickedTimeStepsInFiveSecondsUpToTheOrdersLongest(GameTestHelper helper) {
		helper.assertTrue(OrderVariants.defaultTicks(3600) == 1200 && OrderVariants.defaultTicks(250) == 100
				&& OrderVariants.defaultTicks(50) == 50, "A picker does not start on a third of the longest time in 5-second steps");
		helper.assertTrue(OrderVariants.ticksAt(0.0D, 3600) == 100 && OrderVariants.ticksAt(0.5D, 3600) == 1800
				&& OrderVariants.ticksAt(0.51D, 3650) == 1900 && OrderVariants.ticksAt(1.0D, 3650) == 3650
				&& OrderVariants.ticksAt(0.99D, 3650) <= 3650, "The time slider does not go in 5-second steps to the longest");
		helper.assertTrue(Math.abs(OrderVariants.shareOf(1800, 3600) - 0.5D) < 1.0E-9 && OrderVariants.shareOf(100, 0) == 0.0D,
				"A time is not where the slider shows it");
		CreatureOrderType trapType = CreatureOrders.type(trap());
		helper.assertTrue(OrderVariants.panelCanFill(trapType, 2400) && !OrderVariants.panelCanFill(trapType, 0)
				&& OrderVariants.panelCanFill(CreatureOrders.type(entity()), 0)
				&& !OrderVariants.panelCanFill(CoreOrders.DISGUISE.get(), 2400),
				"The panel fills a time without a longest, or not an entity, or a hiding place");
		helper.succeed();
	}

	@GameTest(template = "empty", batch = BATCH, timeoutTicks = 20)
	public static void theReturnVariantsAndSettingsHaveTheirTextInChineseAndEveryCoreLocale(GameTestHelper helper) {
		JsonObject english = readLang("en_us");
		List<String> keys = new ArrayList<>();
		for (ResourceLocation id : List.of(timed(), target(), entity(), trap())) {
			String key = CreatureOrders.type(id).translationKey();
			keys.add(key);
			keys.add(key + ".desc");
			keys.add(OrderVariants.variantKey(CreatureOrders.type(id)));
		}
		keys.add("jojo.config.lifeformReturn");
		keys.add("jojo_ripples.config.stand.group.lifeform_return");
		for (String category : CATEGORIES) {
			keys.add("jojo.config.lifeformReturn." + category);
			keys.add("jojo.config.lifeformReturn." + category + ".tooltip");
		}
		for (String key : List.of("variants", "time", "give")) {
			keys.add("jojo_ripples.followers." + key);
		}
		for (String key : List.of("slot_title", "variant_now", "variant_hint")) {
			keys.add("jojo_ripples.birth_orders." + key);
		}
		List<String> problems = new ArrayList<>();
		for (String locale : List.of("zh_cn", "zh_tw")) {
			JsonObject lang = readLang(locale);
			for (String key : keys) {
				String base = string(english, key);
				String text = string(lang, key);
				if (base == null) {
					problems.add("en_us " + key);
				}
				else if (text == null || text.isBlank()) {
					problems.add(locale + " " + key);
				}
				else if (text.equals(base)) {
					problems.add(locale + " " + key + " is the English text");
				}
				else if (base.split("%s", -1).length != text.split("%s", -1).length) {
					problems.add(locale + " " + key + " differs from English in its %s");
				}
			}
		}
		// these are not kept complete: a setting's name may be missing there and shows in English, but never empty
		for (String locale : OTHER_LOCALES) {
			JsonObject lang = readLang(locale);
			for (String category : CATEGORIES) {
				String key = "jojo.config.lifeformReturn." + category;
				if (lang.has(key) && (string(lang, key) == null || string(lang, key).isBlank())) {
					problems.add(locale + " " + key);
				}
			}
		}
		for (String locale : TRANSLATED_LOCALES) {
			JsonObject lang = readLang(locale);
			for (String category : CATEGORIES) {
				String key = "jojo.config.lifeformReturn." + category;
				if (string(lang, key) == null || string(lang, key).isBlank()) {
					problems.add(locale + " " + key);
				}
			}
		}
		helper.assertTrue(problems.isEmpty(), "Return variant and setting text missing: " + problems);
		// the selector's short names are the owner's words in Taiwan's usage
		JsonObject taiwan = readLang("zh_tw");
		List<String> shown = List.of(timed(), target(), entity(), trap()).stream()
				.map(id -> string(taiwan, OrderVariants.variantKey(CreatureOrders.type(id)))).toList();
		helper.assertTrue(shown.equals(List.of("定時", "觸碰攻擊目標", "觸碰指定對象", "陷阱"))
				&& "定時還原".equals(string(taiwan, CreatureOrders.type(timed()).translationKey())),
				"The zh_tw variant selector does not read 定時 / 觸碰攻擊目標 / 觸碰指定對象 / 陷阱 under 定時還原: " + shown);
		helper.succeed();
	}

	// the frontend redo's terms: each Chinese locale's own word for a lifeform, one name per order
	@GameTest(template = "empty", batch = BATCH, timeoutTicks = 20)
	public static void theCreatureSettingsAndSlotsKeepTheTermsOfTheirScreens(GameTestHelper helper) {
		JsonObject english = readLang("en_us");
		JsonObject taiwan = readLang("zh_tw");
		JsonObject mainland = readLang("zh_cn");
		String exceptions = "jojo.config.goldExperienceLifeformExceptions";
		String taiwanName = string(taiwan, exceptions);
		String mainlandName = string(mainland, exceptions);
		helper.assertTrue(taiwanName != null && taiwanName.contains("生命體") && !taiwanName.contains("生命形式"),
				"zh_tw does not name the lifeform exceptions with its own 生命體: " + taiwanName);
		helper.assertTrue(mainlandName != null && mainlandName.contains("生命体"),
				"zh_cn does not name the lifeform exceptions with 生命体: " + mainlandName);
		// zh_cn's one word for a lifeform is 生命体, as zh_tw's is 生命體 (the coordinator's wording decision)
		List<String> otherWord = mainland.keySet().stream().filter(key -> {
			String text = string(mainland, key);
			return text != null && (text.contains("生命形式") || text.contains("生物形式"));
		}).toList();
		helper.assertTrue(otherWord.isEmpty(), "zh_cn still calls a lifeform 生命形式 or 生物形式: " + otherWord);
		// the birth slot shows a variant by its own name; the old "parent · variant" label is gone from every language
		for (JsonObject lang : List.of(english, taiwan, mainland)) {
			helper.assertTrue(string(lang, "jojo_ripples.birth_orders.variant") == null,
					"A language still carries the birth slot's parent-and-variant label");
		}
		helper.succeed();
	}

	private static String string(JsonObject lang, String key) {
		JsonElement value = lang.get(key);
		return value != null && value.isJsonPrimitive() ? value.getAsString() : null;
	}

	private static JsonObject readLang(String locale) {
		String path = "assets/" + JojoMod.MOD_ID + "/lang/" + locale + ".json";
		try (InputStream in = OrderVariantsGameTests.class.getClassLoader().getResourceAsStream(path)) {
			if (in == null) {
				throw new GameTestAssertException(path + " is missing");
			}
			return JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
		}
		catch (IOException e) {
			throw new GameTestAssertException("Could not read " + path + ": " + e);
		}
	}
}
