package rotp.core.gametest;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Stream;

import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;

import rotp.core.JojoModConfig;
import rotp.core.JojoModLivingVariables;
import rotp.core.ServerSavedData;
import rotp.core.adventure.SpawnArrowsInSusBlocks;
import rotp.core.config.editor.CommonConfigEditor;
import rotp.core.config.editor.ConfigEntry;
import rotp.core.config.editor.client.ConfigWidgetRules;
import rotp.core.core.JojoMod;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.storage.loot.BuiltInLootTables;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Owner: how often something of this mod is found can be set. The finds come out of the real loot tables, with every chance
 * roll held at one number: just under the chance it is there, just over it is not.
 */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class LootChanceGameTests {
	private static final String SECTION = "Loot";
	// the highest number nextFloat can give
	private static final float HIGHEST_ROLL = 1 - 0x1p-24F;
	private static final int BRUSHES = 2000;

	private LootChanceGameTests() {}

	@GameTest(template = "empty", timeoutTicks = 40)
	public static void findsInChestsAndWatersFollowTheirSettings(GameTestHelper helper) {
		check(helper, "jungleTempleStoneMaskChance", 8, "stone_mask", 1, chest(helper, BuiltInLootTables.JUNGLE_TEMPLE));
		check(helper, "desertPyramidBeetleArrowChance", 2, "stand_arrow_beetle", 1, chest(helper, BuiltInLootTables.DESERT_PYRAMID));
		check(helper, "weaponsmithTommyGunChance", 5, "tommy_gun", 1, chest(helper, BuiltInLootTables.VILLAGE_WEAPONSMITH));
		check(helper, "fishingRedCoffinChance", 5, "wooden_coffin_oak_red", 1, roll -> roll(helper, BuiltInLootTables.FISHING_JUNK,
				new LootParams.Builder(helper.getLevel()).withParameter(LootContextParams.ORIGIN, origin(helper))
						.withParameter(LootContextParams.TOOL, new ItemStack(Items.FISHING_ROD)).create(LootContextParamSets.FISHING), roll));
		helper.succeed();
	}

	// Fortune III drops two and a half times as many: 2 % and 5 % today
	@GameTest(template = "empty", timeoutTicks = 40)
	public static void ajaStonesFollowTheirSettingsAndFortuneKeepsItsShare(GameTestHelper helper) {
		ItemStack plain = new ItemStack(Items.IRON_PICKAXE);
		ItemStack fortune = RedstoneOreAjaDropGameTests.enchantedPick(helper.getLevel(), Enchantments.FORTUNE, 3);
		for (var ore : List.of(Blocks.REDSTONE_ORE, Blocks.DEEPSLATE_REDSTONE_ORE)) {
			check(helper, "redstoneOreAjaStoneChance", 2, "aja_stone", 1,
					roll -> RedstoneOreAjaDropGameTests.roll(helper, ore, plain, roll));
			check(helper, "redstoneOreAjaStoneChance", 2, "aja_stone", 2.5,
					roll -> RedstoneOreAjaDropGameTests.roll(helper, ore, fortune, roll));
			check(helper, "redstoneOreSuperAjaChance", 0.02, "super_aja_stone", 1,
					roll -> RedstoneOreAjaDropGameTests.roll(helper, ore, plain, roll));
			check(helper, "redstoneOreSuperAjaChance", 0.02, "super_aja_stone", 2.5,
					roll -> RedstoneOreAjaDropGameTests.roll(helper, ore, fortune, roll));
		}
		helper.succeed();
	}

	// what a data pack writes: its own chance counts until the player changes the setting
	@GameTest(template = "empty", timeoutTicks = 40)
	public static void aPacksOwnChanceCountsUntilTheSettingIsChanged(GameTestHelper helper) {
		ModConfigSpec.ConfigValue<Double> setting = setting(helper, "jungleTempleStoneMaskChance", 8);
		LootItemCondition pack = condition(helper, configured("jungle_temple_stone_mask", "0.5"));
		LootItemCondition none = condition(helper, configured("jungle_temple_stone_mask", "0"));
		LootItemCondition unknown = condition(helper, configured("no_such_setting", "0.5"));
		try {
			expectChance(helper, "the pack's own", pack, 0.5F);
			expectChance(helper, "the pack's own none", none, 0);
			expectChance(helper, "with an unknown setting", unknown, 0.5F);
			setting.set(20.0);
			expectChance(helper, "with the setting changed", pack, 0.2F);
			expectChance(helper, "the pack's none with the setting changed", none, 0.2F);
			expectChance(helper, "an unknown setting with another changed", unknown, 0.5F);
		}
		finally {
			setting.set(8.0);
		}
		helper.succeed();
	}

	// the same finds in the same chests as before: at the defaults a roll takes one number and answers as vanilla's condition
	@GameTest(template = "empty", timeoutTicks = 40)
	public static void theDefaultsRollAsVanillasConditionsDo(GameTestHelper helper) {
		String fortune = "\"enchantment\": \"minecraft:fortune\", ";
		String chances = "[0.02, 0.03, 0.04, 0.05]";
		LootItemCondition mask = condition(helper, configured("jungle_temple_stone_mask", "0.08"));
		LootItemCondition vanillaMask = condition(helper, "{\"condition\": \"minecraft:random_chance\", \"chance\": 0.08}");
		LootItemCondition aja = condition(helper, "{" + fortune + configured("redstone_ore_aja_stone", chances).substring(1));
		LootItemCondition vanillaAja = condition(helper,
				"{" + fortune + "\"condition\": \"minecraft:table_bonus\", \"chances\": " + chances + "}");
		List<ItemStack> tools = Stream.concat(Stream.of(new ItemStack(Items.IRON_PICKAXE)), Stream.of(1, 2, 3, 5)
				.map(level -> RedstoneOreAjaDropGameTests.enchantedPick(helper.getLevel(), Enchantments.FORTUNE, level))).toList();
		expectSameRolls(helper, mask, vanillaMask, ItemStack.EMPTY);
		for (ItemStack tool : tools) {
			expectSameRolls(helper, aja, vanillaAja, tool);
		}
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 100)
	public static void arrowsInSuspiciousBlocksFollowTheirSettings(GameTestHelper helper) {
		ModConfigSpec.ConfigValue<Double> first = setting(helper, "suspiciousBlockFirstArrowChance", 25);
		ModConfigSpec.ConfigValue<Double> later = setting(helper, "suspiciousBlockArrowChance", 0.5);
		ModConfigSpec.ConfigValue<Double> beetle = setting(helper, "suspiciousBlockBeetleArrowChance", 1);
		ServerSavedData saved = ServerSavedData.get(helper.getLevel().getServer());
		boolean foundFirst = saved.foundFirstArrows;
		boolean foundBeetle = saved.foundBeetleArrow;
		try {
			first.set(0.0);
			helper.assertTrue(brush(helper, false, BRUSHES).isEmpty(), "At 0 % the world's first arrow was found");
			first.set(100.0);
			helper.assertTrue(brush(helper, false, 20).size() == SpawnArrowsInSusBlocks.MAX_ARROWS_IN_STREAK,
					"At 100 % the first five blocks of the world's first find hold an arrow each");
			later.set(0.0);
			helper.assertTrue(brush(helper, true, BRUSHES).isEmpty(), "At 0 % a later arrow was found");
			later.set(100.0);
			beetle.set(0.0);
			saved.foundBeetleArrow = false;
			expectArrow(helper, "stand_arrow", "with Beetle Arrows at 0 %");
			beetle.set(100.0);
			expectArrow(helper, "stand_arrow_beetle", "with Beetle Arrows at 100 %");
			expectArrow(helper, "stand_arrow", "after the world's one Beetle Arrow");
			// percent, not a fraction: half of the first blocks brushed by players who come later
			later.set(50.0);
			int found = 0;
			for (int i = 0; i < 400; i++) {
				found += brush(helper, true, 1).size();
			}
			helper.assertTrue(found > 140 && found < 260, "At 50 % 400 first brushes found " + found + " arrows");
		}
		finally {
			first.set(25.0);
			later.set(0.5);
			beetle.set(1.0);
			saved.foundFirstArrows = foundFirst;
			saved.foundBeetleArrow = foundBeetle;
		}
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 20)
	public static void everyFindIsOnTheLootPage(GameTestHelper helper) {
		List<String> rows = List.of("suspiciousBlockFirstArrowChance", "suspiciousBlockArrowChance", "suspiciousBlockBeetleArrowChance",
				"desertPyramidBeetleArrowChance", "jungleTempleStoneMaskChance", "redstoneOreAjaStoneChance", "redstoneOreSuperAjaChance",
				"weaponsmithTommyGunChance", "fishingRedCoffinChance");
		List<ConfigEntry> core = CommonConfigEditor.entries().stream().filter(ConfigWidgetRules::isCore).toList();
		List<ConfigEntry> loot = ConfigWidgetRules.sections(ConfigEntry.Side.SERVER, core).stream()
				.filter(section -> section.id().equals("loot")).flatMap(section -> section.entries().stream()).toList();
		List<String> shown = loot.stream().map(entry -> ConfigWidgetRules.leaf(entry.key())).toList();
		helper.assertTrue(shown.equals(rows), "The loot section holds " + shown);
		List<ConfigEntry> chances = new ArrayList<>(loot);
		core.stream().filter(entry -> entry.key().equals("cocoJumboTurtleChance")).forEach(chances::add);
		helper.assertTrue(chances.size() == rows.size() + 1, "Coco Jumbo's chance is not in the catalog");
		for (ConfigEntry entry : chances) {
			helper.assertTrue(entry.kind() == ConfigEntry.Kind.DECIMAL && entry.bounds().minimum() == 0 && entry.bounds().maximum() == 100
					&& entry.restart() == ConfigEntry.Restart.NONE, entry.key() + " must be a percentage that counts at once");
		}
		helper.assertTrue("spawnCocoJumboTurtle".equals(ConfigWidgetRules.enabledBy("cocoJumboTurtleChance")),
				"Coco Jumbo's chance does nothing with his spawning off, and its row must say so");
		helper.succeed();
	}

	/** The find at the default, at a quarter of it, at 30 %, never and always; {@code share} is the tool's times over the setting. */
	private static void check(GameTestHelper helper, String key, double today, String item, double share,
			Function<Float, List<ItemStack>> roll) {
		ModConfigSpec.ConfigValue<Double> setting = setting(helper, key, today);
		Item find = item(item);
		try {
			for (double percent : new double[] {today, today / 4, 30, 0, 100}) {
				setting.set(percent);
				float chance = (float) (percent / 100 * share);
				String when = key + " " + percent + " %, " + share + " times";
				if (chance > 0) {
					List<ItemStack> under = roll.apply(Math.min(chance * 0.999F, HIGHEST_ROLL));
					helper.assertTrue(has(under, find), when + ": not found just under the chance: " + under);
				}
				if (chance < 1) {
					List<ItemStack> over = roll.apply(chance * 1.001F);
					helper.assertTrue(!has(over, find), when + ": found just over the chance: " + over);
				}
			}
		}
		finally {
			// setters are memory-only: the config file is never saved here
			setting.set(today);
		}
	}

	private static ModConfigSpec.ConfigValue<Double> setting(GameTestHelper helper, String key, double today) {
		ModConfigSpec.ConfigValue<Double> setting = JojoModConfig.COMMON_SPEC.getValues().get(List.of(SECTION, key));
		helper.assertTrue(setting != null, "Missing common config entry " + SECTION + "." + key);
		helper.assertTrue(setting.getDefault() == today && setting.get() == today,
				key + " must start at today's " + today + ", is " + setting.get());
		return setting;
	}

	private static Function<Float, List<ItemStack>> chest(GameTestHelper helper, ResourceKey<LootTable> table) {
		LootParams params = new LootParams.Builder(helper.getLevel()).withParameter(LootContextParams.ORIGIN, origin(helper))
				.create(LootContextParamSets.CHEST);
		return roll -> roll(helper, table, params, roll);
	}

	// the whole way of a chest or a catch, so the global loot modifiers run
	private static List<ItemStack> roll(GameTestHelper helper, ResourceKey<LootTable> table, LootParams params, float roll) {
		return helper.getLevel().getServer().reloadableRegistries().getLootTable(table)
				.getRandomItems(params, new RedstoneOreAjaDropGameTests.FixedFloatRandom(roll));
	}

	private static String configured(String setting, String chance) {
		return "{\"condition\": \"jojo_ripples:configured_chance\", \"setting\": \"jojo_ripples:" + setting + "\", \"chance\": " + chance + "}";
	}

	private static LootItemCondition condition(GameTestHelper helper, String json) {
		return LootItemCondition.DIRECT_CODEC.parse(RegistryOps.create(JsonOps.INSTANCE, helper.getLevel().registryAccess()),
				JsonParser.parseString(json)).getOrThrow();
	}

	private static void expectChance(GameTestHelper helper, String which, LootItemCondition condition, float chance) {
		helper.assertTrue(chance <= 0 || condition.test(context(helper, new RedstoneOreAjaDropGameTests.FixedFloatRandom(chance * 0.999F),
				ItemStack.EMPTY)), "Not found just under " + chance + ": " + which);
		helper.assertTrue(!condition.test(context(helper, new RedstoneOreAjaDropGameTests.FixedFloatRandom(chance * 1.001F),
				ItemStack.EMPTY)), "Found just over " + chance + ": " + which);
	}

	private static void expectSameRolls(GameTestHelper helper, LootItemCondition ours, LootItemCondition vanillas, ItemStack tool) {
		RandomSource random = RandomSource.create(775);
		RandomSource vanillaRandom = RandomSource.create(775);
		int found = 0;
		for (int roll = 0; roll < 3000; roll++) {
			boolean find = ours.test(context(helper, random, tool));
			helper.assertTrue(find == vanillas.test(context(helper, vanillaRandom, tool)), "Another answer in roll " + roll + " with " + tool);
			found += find ? 1 : 0;
		}
		helper.assertTrue(random.nextLong() == vanillaRandom.nextLong(), "Another count of numbers taken with " + tool);
		helper.assertTrue(found > 0, "Fixture: 3000 rolls found nothing with " + tool);
	}

	private static LootContext context(GameTestHelper helper, RandomSource random, ItemStack tool) {
		LootParams params = new LootParams.Builder(helper.getLevel()).withParameter(LootContextParams.ORIGIN, origin(helper))
				.withParameter(LootContextParams.TOOL, tool).create(LootContextParamSets.FISHING);
		return new LootContext.Builder(params).withOptionalRandomSource(random).create(Optional.empty());
	}

	/** What someone who has never found an arrow and has no Stand finds in this many suspicious blocks. */
	private static List<ItemStack> brush(GameTestHelper helper, boolean worldFoundItsFirst, int blocks) {
		ServerLevel level = helper.getLevel();
		ServerSavedData.get(level.getServer()).foundFirstArrows = worldFoundItsFirst;
		LivingEntity finder = EntityType.VILLAGER.create(level);
		helper.assertTrue(finder != null && !JojoModLivingVariables.get(finder).foundAnArrow, "Fixture: the finder has found an arrow before");
		List<ItemStack> found = new ArrayList<>();
		for (int i = 0; i < blocks; i++) {
			ItemStack arrow = SpawnArrowsInSusBlocks.standArrowToPut(finder, level, helper.absolutePos(new BlockPos(1, 1, 1)));
			if (!arrow.isEmpty()) {
				found.add(arrow);
			}
		}
		finder.discard();
		return found;
	}

	private static void expectArrow(GameTestHelper helper, String item, String when) {
		List<ItemStack> found = brush(helper, true, 1);
		helper.assertTrue(found.size() == 1 && found.getFirst().is(item(item)), "A later arrow " + when + " is " + found + ", not " + item);
	}

	private static Item item(String name) {
		return BuiltInRegistries.ITEM.getOptional(JojoMod.resLoc(name)).orElseThrow();
	}

	private static boolean has(List<ItemStack> stacks, Item item) {
		return stacks.stream().anyMatch(stack -> stack.is(item));
	}

	private static Vec3 origin(GameTestHelper helper) {
		return Vec3.atCenterOf(helper.absolutePos(BlockPos.ZERO));
	}
}
