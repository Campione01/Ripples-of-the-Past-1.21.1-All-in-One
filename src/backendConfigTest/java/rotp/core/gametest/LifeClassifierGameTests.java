package rotp.core.gametest;

import static rotp.core.api.entity.LifeClassifier.Verdict.CONSTRUCT;
import static rotp.core.api.entity.LifeClassifier.Verdict.LIFE;
import static rotp.core.api.entity.LifeClassifier.Verdict.NOT_LIVING;
import static rotp.core.api.entity.LifeClassifier.Verdict.PLAYER;
import static rotp.core.api.entity.LifeClassifier.Verdict.STAND;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.UUID;

import com.google.gson.JsonArray;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.DefaultAttributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.SpawnEggItem;
import net.minecraft.world.level.GameType;
import net.neoforged.neoforge.entity.PartEntity;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.core.JojoModConfig;
import rotp.core.api.creature.LifeformKindRule;
import rotp.core.api.creature.LifeformKindRules;
import rotp.core.api.entity.LifeClassifier;
import rotp.core.api.entity.LifeClassifier.Verdict;
import rotp.core.config.editor.CommonConfigEditor;
import rotp.core.config.editor.ConfigEditResult;
import rotp.core.core.JojoMod;
import rotp.core.customobjects.EntityStandVisibility;
import rotp.core.init.ModEntityTypes;
import rotp.core.powersystem.standpower.StandPower;

@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class LifeClassifierGameTests {

	private static final String BATCH = "c11_life_classifier";
	private static final String CONFIG = "lifeClassifierExceptions";
	private static final String RELOAD_PACK = "mod/jojo_ripples:c11-reload-fixtures";

	private LifeClassifierGameTests() {}

	@GameTest(template = "empty", batch = BATCH)
	public static void ownedTameStandHelperStaysConstruct(GameTestHelper helper) {
		var mob = LifeClassifierFixtures.OWNED_HELPER.create(helper.getLevel());
		mob.setTame(true, false);
		mob.setOwnerUUID(new UUID(23, 17));
		expectType(helper, mob.getType(), CONSTRUCT, "10");
		expectEntity(helper, mob, CONSTRUCT);
		helper.succeed();
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void standNamespacesBeatMonsterAndCreatureCategories(GameTestHelper helper) {
		expectType(helper, LifeClassifierFixtures.MONSTER_HELPER, CONSTRUCT, "10");
		expectType(helper, LifeClassifierFixtures.CREATURE_HELPER, CONSTRUCT, "10");
		expectType(helper, LifeClassifierFixtures.DATA_STAND_HELPER, CONSTRUCT, "10");
		expectType(helper, ModEntityTypes.MANNEQUIN.get(), CONSTRUCT, "10");
		expectEntity(helper, LifeClassifierFixtures.MONSTER_HELPER.create(helper.getLevel()), CONSTRUCT);
		helper.succeed();
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void deferredSpawnEggBeatsTheStandNamespace(GameTestHelper helper) {
		helper.assertTrue(SpawnEggItem.byId(LifeClassifierFixtures.EGG) != null, "Deferred spawn egg must be indexed at startup");
		expectType(helper, LifeClassifierFixtures.EGG, LIFE, "8");
		helper.assertTrue(SpawnEggItem.byId(ModEntityTypes.HAMON_MASTER.get()) != null, "Hamon master must keep its egg");
		expectType(helper, ModEntityTypes.HAMON_MASTER.get(), LIFE, "7");
		expectType(helper, ModEntityTypes.COCO_JUMBO_TURTLE.get(), LIFE, "8");
		expectType(helper, ModEntityTypes.HUNGRY_ZOMBIE.get(), LIFE, "8");
		expectType(helper, EntityType.VILLAGER, LIFE, "8");
		expectType(helper, EntityType.IRON_GOLEM, LIFE, "8");
		expectType(helper, EntityType.SNOW_GOLEM, LIFE, "8");
		helper.succeed();
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void biomeModifierAndOrdinarySpawnTagBeatTheStandNamespace(GameTestHelper helper) {
		expectType(helper, LifeClassifierFixtures.BIOME, LIFE, "9");
		expectType(helper, LifeClassifierFixtures.ORDINARY_TAG, LIFE, "9");
		helper.succeed();
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void structureModifierBeatsTheStandNamespace(GameTestHelper helper) {
		expectType(helper, LifeClassifierFixtures.STRUCTURE, LIFE, "9");
		helper.succeed();
	}

	@GameTest(template = "empty", batch = "c11_life_classifier_declarations")
	public static void kindDeclarationAnswersForEachEntity(GameTestHelper helper) {
		var type = LifeClassifierFixtures.DECLARED;
		expectType(helper, type, CONSTRUCT, "7b");
		LifeformKindRules.register(type, new LifeformKindRule() {
			@Override
			public boolean isCreature(Entity entity) {
				return entity.getTags().contains("c11_creature");
			}

			@Override
			public boolean recordable(Entity entity) {
				return false;
			}
		});
		var creature = type.create(helper.getLevel());
		creature.addTag("c11_creature");
		expectType(helper, type, LIFE, "7");
		expectEntity(helper, creature, LIFE);
		expectEntity(helper, type.create(helper.getLevel()), CONSTRUCT);
		helper.succeed();
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void summonTagsApplyAcrossNamespacesBeforeEggs(GameTestHelper helper) {
		helper.assertTrue(SpawnEggItem.byId(LifeClassifierFixtures.COMMON_SUMMON) != null, "Common-tag fixture needs an egg");
		expectType(helper, LifeClassifierFixtures.UNDEAD_SUMMON, CONSTRUCT, "7b");
		helper.assertTrue(LifeClassifier.signs(LifeClassifierFixtures.UNDEAD_SUMMON, helper.getLevel())
					.matchingRows().contains("11"), "Tagged undead fixture needs row 11 without the tag");
		expectType(helper, LifeClassifierFixtures.COMMON_SUMMON, CONSTRUCT, "7b");
		expectType(helper, LifeClassifierFixtures.MOD_SUMMON, CONSTRUCT, "7b");
		helper.assertTrue(LifeClassifier.signs(LifeClassifierFixtures.MOD_SUMMON, helper.getLevel())
					.matchingRows().contains("9"), "Tagged spawning fixture needs row 9 without the tag");
		var summon = LifeClassifierFixtures.COMMON_SUMMON.create(helper.getLevel());
		expectEntity(helper, summon, CONSTRUCT);
		summon.setCustomName(Component.literal("C11 named summon"));
		expectEntity(helper, summon, LIFE);
		expectType(helper, summon.getType(), CONSTRUCT, "7b");
		helper.succeed();
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void regularMobFallbackAndGolemClassStayLife(GameTestHelper helper) {
		expectType(helper, LifeClassifierFixtures.OTHER_MONSTER, LIFE, "11");
		expectType(helper, LifeClassifierFixtures.GOLEM, LIFE, "11");
		expectType(helper, LifeClassifierFixtures.MISC, CONSTRUCT, "12");
		expectType(helper, EntityType.ARMOR_STAND, CONSTRUCT, "12");
		helper.succeed();
	}

	@GameTest(template = "empty", batch = "c11_life_classifier_config")
	public static void namedAndLeashedOverrideNegativeWithoutChangingTheirType(GameTestHelper helper) {
		var type = LifeClassifierFixtures.MONSTER_HELPER;
		withExceptions(helper, () -> {
			var named = type.create(helper.getLevel());
			named.setCustomName(Component.literal("C11 named fixture"));
			var leashed = type.create(helper.getLevel());
			leashed.setLeashedTo(helper.makeMockPlayer(GameType.SURVIVAL), false);
			expectEntity(helper, named, LIFE);
			expectEntity(helper, leashed, LIFE);
			expectEntity(helper, type.create(helper.getLevel()), CONSTRUCT);
			expectType(helper, type, CONSTRUCT, "6");
		}, "-c11_stand_fixture:monster_helper");
		helper.succeed();
	}

	@GameTest(template = "empty", batch = "c11_life_classifier_config")
	public static void configIdsTagsAndPositivePriority(GameTestHelper helper) {
		expectType(helper, LifeClassifierFixtures.MISC, CONSTRUCT, "12");
		withExceptions(helper, () -> {
			expectType(helper, LifeClassifierFixtures.MISC, LIFE, "5");
			expectType(helper, EntityType.COW, CONSTRUCT, "6");
			expectType(helper, LifeClassifierFixtures.EGG, CONSTRUCT, "6");
			expectType(helper, LifeClassifierFixtures.CREATURE_HELPER, LIFE, "5");
			expectType(helper, LifeClassifierFixtures.OTHER_MONSTER, LIFE, "5");
			expectType(helper, LifeClassifierFixtures.MOD_SUMMON, LIFE, "5");
			expectType(helper, EntityType.PIG, LIFE, "8");
			helper.assertTrue(LifeClassifier.signs(LifeClassifierFixtures.OTHER_MONSTER, helper.getLevel())
					.matchingRows().containsAll(List.of("5", "6")), "Report should keep both matching exception signs");
		}, "+c11_fixture:misc", "-minecraft:cow", "+#c11_fixture:protect_group", "-#c11_fixture:exception_group", "+c11_fixture:mod_summon",
				"-c11_fixture:missing_type", "+c11_fixture:missing_type", "-#c11_fixture:missing_tag", "+#c11_fixture:missing_tag");
		expectType(helper, LifeClassifierFixtures.MISC, CONSTRUCT, "12");
		helper.succeed();
	}

	@GameTest(template = "empty", batch = "c11_life_classifier_config")
	public static void playersAndStandBodiesIgnoreNegativeExceptions(GameTestHelper helper) {
		withExceptions(helper, () -> {
			Player player = helper.makeMockPlayer(GameType.SURVIVAL);
			var standType = ModEntityTypes.STAR_PLATINUM_STAND.get();
			var stand = standType.create(helper.getLevel());
			expectType(helper, EntityType.PLAYER, PLAYER, "2");
			expectType(helper, standType, STAND, "3");
			expectEntity(helper, player, PLAYER);
			expectEntity(helper, stand, STAND);
		}, "-minecraft:player", "-jojo_ripples:star_platinum_stand");
		helper.succeed();
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void partsFollowTheirParentAndStandProjectilesAreNonLiving(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		var dragon = EntityType.ENDER_DRAGON.create(level);
		var stand = ModEntityTypes.STAR_PLATINUM_STAND.get().create(level);
		var projectile = ModEntityTypes.HG_EMERALD.get().create(level);
		helper.assertTrue(projectile instanceof EntityStandVisibility, "Fixture must be a Stand-visible projectile");
		expectEntity(helper, dragon.getParts()[0], LIFE);
		expectEntity(helper, new TestPart(stand), STAND);
		expectEntity(helper, projectile, NOT_LIVING);
		expectType(helper, projectile.getType(), NOT_LIVING, "1");
		helper.succeed();
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void everyVanillaLivingTypeExceptArmorStandIsLifeOrPlayer(GameTestHelper helper) {
		expectType(helper, EntityType.ARMOR_STAND, CONSTRUCT, "12");
		for (var entry : BuiltInRegistries.ENTITY_TYPE.entrySet()) {
			EntityType<?> type = entry.getValue();
			if (entry.getKey().location().getNamespace().equals("minecraft")
					&& type != EntityType.ARMOR_STAND && DefaultAttributes.hasSupplier(type)) {
				Verdict result = LifeClassifier.of(type, helper.getLevel());
				helper.assertTrue(result == LIFE || result == PLAYER, entry.getKey().location() + " should be life: " + result);
			}
		}
		helper.succeed();
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void coreDeclaresPowerlessCharactersAndRockPaperScissorsKid(GameTestHelper helper) {
		var character = ModEntityTypes.CHARACTER.get().create(helper.getLevel());
		StandPower power = StandPower.get(character);
		helper.assertTrue(power == null || !power.hasPower(), "Character fixture must have no Stand");
		expectType(helper, ModEntityTypes.CHARACTER.get(), LIFE, "7");
		expectType(helper, ModEntityTypes.RPS_KID.get(), LIFE, "7");
		expectEntity(helper, character, LIFE);
		helper.succeed();
	}

	@GameTest(template = "empty", batch = "c11_life_classifier_declarations")
	public static void scaryGateProtectsAllThreeDinosaurTypesUntilAllAreDeclared(GameTestHelper helper) {
		var ids = List.of("dinosaur", "flying_dinosaur", "aquatic_dinosaur");
		var types = ids.stream().map(LifeClassifierFixtures::scary)
				.map(id -> BuiltInRegistries.ENTITY_TYPE.getOptional(id).orElseThrow()).toList();
		var constructs = new LifeformKindRule() {
			@Override
			public boolean isCreature(Entity entity) {
				return entity.getTags().contains("c11_creature");
			}
		};
		withExceptions(helper, () -> {
			for (var type : types) {
				expectType(helper, type, LIFE, "SCARY_PENDING");
				expectEntity(helper, type.create(helper.getLevel()), LIFE);
			}
			LifeformKindRules.register(types.get(0), constructs);
			LifeformKindRules.register(types.get(1), constructs);
			for (var type : types) {
				expectType(helper, type, LIFE, "SCARY_PENDING");
				expectEntity(helper, type.create(helper.getLevel()), LIFE);
			}
		}, "-scary_monsters:dinosaur");
		LifeformKindRules.register(types.get(2), constructs);
		for (var type : types) {
			expectType(helper, type, LIFE, "7");
			var dino = type.create(helper.getLevel());
			expectEntity(helper, dino, CONSTRUCT);
			dino.addTag("c11_creature");
			expectEntity(helper, dino, LIFE);
		}
		helper.succeed();
	}

	@GameTest(template = "empty", batch = "c11_life_classifier_datapack", timeoutTicks = 400)
	public static void datapackReloadRecomputesTheCachedTypeVerdict(GameTestHelper helper) {
		var server = helper.getLevel().getServer();
		var original = List.copyOf(server.getPackRepository().getSelectedIds());
		var without = new LinkedHashSet<>(original);
		without.remove(RELOAD_PACK);
		try {
			server.reloadResources(without).join();
			expectType(helper, LifeClassifierFixtures.RELOAD, LIFE, "11");
			var with = new LinkedHashSet<>(without);
			with.add(RELOAD_PACK);
			server.reloadResources(with).join();
			expectType(helper, LifeClassifierFixtures.RELOAD, CONSTRUCT, "7b");
			server.reloadResources(without).join();
			expectType(helper, LifeClassifierFixtures.RELOAD, LIFE, "11");
		}
		finally {
			if (!original.equals(List.copyOf(server.getPackRepository().getSelectedIds()))) {
				server.reloadResources(original).join();
			}
		}
		helper.succeed();
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void auditCommandListsDecidingRowsAllSignsAndReviewFlags(GameTestHelper helper) throws CommandSyntaxException, IOException {
		var server = helper.getLevel().getServer();
		int result = server.getCommands().getDispatcher().execute("jojo lifeforms report", server.createCommandSourceStack());
		helper.assertTrue(result > 0, "Audit command should report success");
		String report = Files.readString(Path.of("logs", "jojo-lifeforms.txt"));
		helper.assertTrue(report.contains("STAND bodies:") && !report.contains("jojo_ripples:star_platinum_stand\t"),
				"Stand bodies should appear as one count");
		helper.assertTrue(report.contains("c11_stand_fixture:egg\tLIFE\t8\t8,10,11"), "Missing egg's complete signs");
		helper.assertTrue(report.contains("c11_stand_fixture:monster_helper\tCONSTRUCT\t10\t10,11\tROW_10_NON_MISC"),
				"Missing non-MISC row 10 flag");
		helper.assertTrue(report.contains("c11_stand_fixture:common_summon\tCONSTRUCT\t7b\t7b,8,10,11\tROW_7B_WITH_SPAWN"),
				"Missing summon-with-spawn flag");
		helper.assertTrue(report.contains("SUMMONS tag c:summons\t1") && report.contains("SUMMONS tag c11_marks:summons\t5"),
				"Missing summons tag membership counts");
		helper.assertTrue(report.contains("c11_fixture:misc\tCONSTRUCT\t12\t-\tMISC_SUMMONABLE_NO_EGG"), "Missing spawn egg flag");
		helper.assertTrue(report.contains("c11_fixture:monster\tLIFE\t11\t11\tLIFE_ONE_SIGN"), "Missing one-sign flag");
		helper.succeed();
	}

	private static void withExceptions(GameTestHelper helper, Runnable test, String... entries) {
		var config = JojoModConfig.getCommonConfigInstance(false).lifeClassifierExceptions;
		var previous = List.copyOf(config.get());
		try {
			setExceptions(helper, List.of(entries));
			test.run();
		}
		finally {
			setExceptions(helper, previous);
		}
	}

	private static void setExceptions(GameTestHelper helper, List<? extends String> values) {
		var json = new JsonArray();
		values.forEach(json::add);
		var result = CommonConfigEditor.set(CONFIG, json);
		helper.assertTrue(result.status() == ConfigEditResult.Status.OK, "Could not set the classifier config: " + result.status());
	}

	private static void expectType(GameTestHelper helper, EntityType<?> type, Verdict verdict, String row) {
		var result = LifeClassifier.signs(type, helper.getLevel());
		helper.assertTrue(result.verdict() == verdict && result.decisiveRow().equals(row)
				&& LifeClassifier.of(type, helper.getLevel()) == verdict, EntityType.getKey(type) + " expected " + verdict + "/" + row + ", got " + result);
	}

	private static void expectEntity(GameTestHelper helper, Entity entity, Verdict expected) {
		Verdict result = LifeClassifier.of(entity);
		helper.assertTrue(result == expected, EntityType.getKey(entity.getType()) + " expected " + expected + ", got " + result);
	}

	private static final class TestPart extends PartEntity<Entity> {
		TestPart(Entity parent) {
			super(parent);
		}

		@Override protected void defineSynchedData(net.minecraft.network.syncher.SynchedEntityData.Builder builder) {}
		@Override protected void readAdditionalSaveData(CompoundTag tag) {}
		@Override protected void addAdditionalSaveData(CompoundTag tag) {}
	}
}
