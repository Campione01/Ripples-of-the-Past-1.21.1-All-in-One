package rotp.core.gametest;

import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import io.netty.buffer.Unpooled;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.animal.Rabbit;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import rotp.core.JojoModConfig;
import rotp.core.api.creature.LifeformKindRule;
import rotp.core.api.creature.LifeformKindRules;
import rotp.core.api.creature.LifeformBudgets;
import rotp.core.api.creature.LifeformCopies;
import rotp.core.api.creature.LifeformGenes;
import rotp.core.api.creature.LifeformPoints;
import rotp.core.api.entity.Humanoids;
import rotp.core.core.JojoMod;
import rotp.core.impl.stands.goldexperience.BornWithAbilityTestScope;
import rotp.core.impl.stands.goldexperience.GoldExperienceCreateLifeformAbility;
import rotp.core.impl.stands.goldexperience.GoldExperienceLifeformState;
import rotp.core.impl.stands.goldexperience.GoldExperienceLifeforms;
import rotp.core.impl.stands.goldexperience.GoldExperienceLifeforms.Admission;
import rotp.core.impl.stands.goldexperience.LifeformExceptionChoices;
import rotp.core.impl.stands.goldexperience.GECreatedLifeformEffect;
import rotp.core.impl.stands.goldexperience.GoldExperienceToothLifeformAbility;
import rotp.core.entityattachment.custom_effect.EntityCustomEffect;
import rotp.core.init.ModEntityTypes;
import rotp.core.init.power.ModStands;
import rotp.core.network.c2s.ClGELifeformUiPacket;
import rotp.core.network.s2c.TrFollowerRosterPacket;
import rotp.core.powersystem.PowerClass;
import rotp.core.subsystems.creature.FollowerRosters;
import rotp.core.util.mc.entitysubtype.EntitySubtype;

@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class LifeformBudgetRulesGameTests {
	private static final String BATCH = "ge_budget_rules";
	private LifeformBudgetRulesGameTests() {}

	@GameTest(template = "empty", batch = BATCH)
	public static void rosterAdmissionUsesTypeRules(GameTestHelper helper) {
		for (var type : List.of(EntityType.IRON_GOLEM, EntityType.SNOW_GOLEM, EntityType.SLIME, EntityType.CREEPER,
				EntityType.ENDERMAN, EntityType.RAVAGER, EntityType.GHAST, EntityType.GUARDIAN, ModEntityTypes.COCO_JUMBO_TURTLE.get())) {
			expect(helper, type, Admission.LIFE);
		}
		for (var type : List.of(EntityType.VILLAGER, EntityType.WANDERING_TRADER, EntityType.PILLAGER, EntityType.WITCH, EntityType.PIGLIN)) {
			expect(helper, type, Admission.HUMANOID);
		}
		for (var type : List.of(EntityType.ZOMBIE, EntityType.SKELETON, EntityType.PHANTOM, EntityType.DROWNED)) {
			expect(helper, type, Admission.UNDEAD);
		}
		for (var type : List.of(EntityType.ENDER_DRAGON, EntityType.WITHER, EntityType.WARDEN, EntityType.ELDER_GUARDIAN)) {
			expect(helper, type, type == EntityType.WITHER ? Admission.UNDEAD : Admission.BOSS);
		}
		expect(helper, EntityType.PLAYER, Admission.PLAYER);
		expect(helper, ModEntityTypes.STAR_PLATINUM_STAND.get(), Admission.STAND);
		expect(helper, EntityType.ARMOR_STAND, Admission.CANNOT_SPAWN);
		expect(helper, LifeformBudgetFixtures.type("construct"), Admission.CONSTRUCT);
		expect(helper, ModEntityTypes.CHARACTER.get(), Admission.BORN_WITH_ABILITY);
		expect(helper, ModEntityTypes.RPS_KID.get(), Admission.BORN_WITH_ABILITY);
		var president = GoldExperienceLifeforms.subtypeFromId("jojo_ripples:coco_jumbo_turtle#stand").orElseThrow();
		helper.assertTrue(GoldExperienceLifeforms.innateAbility(president, helper.getLevel()) == GoldExperienceLifeforms.InnateAbility.B1,
				"Stand held by the kind's sample was not found");
		helper.succeed();
	}

	@GameTest(template = "empty", batch = BATCH)
	@SuppressWarnings("unchecked")
	public static void kindDeclarationsConstrainObservationAndListing(GameTestHelper helper) {
		CreatureScene scene = CreatureScene.open(helper, 250);
		var owner = scene.player("KindOwner", scene.at(0, 0));
		var state = GoldExperienceLifeformState.get(owner);
		EntityType<Rabbit> type = (EntityType<Rabbit>) LifeformBudgetFixtures.type("rule_kind");
		var kind = EntitySubtype.registerSubtype(type, "creature", mob -> mob.addTag("budget_fixture:creature"),
				mob -> mob.getTags().contains("budget_fixture:creature"));
		LifeformKindRules.register(type, new LifeformKindRule() {
			@Override public boolean recordable(Entity entity) { return entity.getTags().contains("budget_fixture:creature"); }
			@Override public boolean listable(EntitySubtype<?> subtype) { return kind.getId().equals(subtype.getId()); }
		});
		var unobserved = type.create(scene.level);
		var creature = kind.create(scene.level);
		helper.assertFalse(state.learnLifeformsForEntity(unobserved, scene.level), "Individual rule did not block observation");
		helper.assertTrue(state.learnLifeformsForEntity(creature, scene.level) && state.hasMetLifeform(kind.getId().toString()),
				"Biological subtype did not enter the roster");
		expect(helper, type, Admission.KIND_RULE);
		helper.assertFalse(state.hasMetLifeform(EntityType.getKey(type).toString()), "Base kind was also recorded");
		unobserved.discard();
		creature.discard();
		helper.succeed();
	}

	@GameTest(template = "empty", batch = "ge_budget_exception_rules")
	@SuppressWarnings("unchecked")
	public static void exceptionMarksRespectHardExclusionsAndIgnoreSavedOverrides(GameTestHelper helper) {
		var spec = (ModConfigSpec.ConfigValue<List<? extends String>>) JojoModConfig.COMMON_SPEC.getValues().get("goldExperienceLifeformExceptions");
		var previous = spec.get();
		var construct = LifeformBudgetFixtures.type("construct");
		try {
			spec.set(List.of("-minecraft:wolf", "+budget_fixture:construct", "+minecraft:zombie", "+minecraft:ender_dragon",
					"+jojo_ripples:hamon_master", "+budget_fixture:no_summon", "+minecraft:player", "+jojo_ripples:star_platinum_stand"));
			expect(helper, EntityType.WOLF, Admission.EXCLUDED);
			expect(helper, construct, Admission.LIFE);
			expect(helper, EntityType.ZOMBIE, Admission.UNDEAD);
			expect(helper, EntityType.ENDER_DRAGON, Admission.BOSS);
			expect(helper, ModEntityTypes.HAMON_MASTER.get(), Admission.BORN_WITH_ABILITY);
			expect(helper, LifeformBudgetFixtures.type("no_summon"), Admission.CANNOT_SPAWN);
			expect(helper, EntityType.PLAYER, Admission.PLAYER);
			expect(helper, ModEntityTypes.STAR_PLATINUM_STAND.get(), Admission.STAND);

			var choices = LifeformExceptionChoices.choices(helper.getLevel().getServer());
			var wolf = choices.stream().filter(row -> row.id().equals("minecraft:wolf")).findFirst().orElseThrow();
			var zombie = choices.stream().filter(row -> row.id().equals("minecraft:zombie")).findFirst().orElseThrow();
			var forged = choices.stream().filter(row -> row.id().equals("budget_fixture:construct")).findFirst().orElseThrow();
			helper.assertTrue(wolf.detail().usable("-") && !wolf.detail().usable("+") && !zombie.detail().usable("+")
					&& forged.detail().usable("+") && !forged.detail().usable("-"), "Stored values affected choice marks or let an undead through");
			helper.assertTrue(choices.stream().allMatch(row -> row.detail().marks().stream().allMatch(mark -> mark.reasonKey() == null)),
					"A mark says a second time what its row says already");
		}
		finally { spec.set(previous); }
		helper.succeed();
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void humanoidSignalsUseOnlyKindAndOverrides(GameTestHelper helper) {
		var level = helper.getLevel();
		for (var type : List.of(EntityType.VILLAGER, EntityType.WANDERING_TRADER, EntityType.PILLAGER, EntityType.WITCH, EntityType.PIGLIN_BRUTE)) {
			helper.assertTrue(Humanoids.is(type, level), "Humanoid family missed: " + type);
		}
		for (var type : List.of(EntityType.CREEPER, EntityType.BLAZE, EntityType.BREEZE, EntityType.SNOW_GOLEM, EntityType.IRON_GOLEM,
				EntityType.ENDERMAN, EntityType.ALLAY, EntityType.LLAMA)) {
			helper.assertFalse(Humanoids.is(type, level), "Nonhumanoid family counted: " + type);
		}
		var tests = Map.of("narrow_wolf", Humanoids.Signal.H3, "wide_wolf", Humanoids.Signal.NONE, "npc", Humanoids.Signal.H2,
				"plain_humanoid", Humanoids.Signal.NOT_HUMANOID_TAG, "plain_humanoid_open", Humanoids.Signal.H4,
				"hostile_humanoid", Humanoids.Signal.HUMANOID_TAG, "hostile_ordinary", Humanoids.Signal.NONE,
				"golem_shape", Humanoids.Signal.NONE, "animal_shape", Humanoids.Signal.NONE);
		for (var row : tests.entrySet()) {
			var signal = Humanoids.signal(LifeformBudgetFixtures.type(row.getKey()), level);
			helper.assertTrue(signal == row.getValue(), row.getKey() + " got " + signal + ", expected " + row.getValue());
		}
		helper.succeed();
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void newbornPowersAreRejectedWithoutUsingMaterial(GameTestHelper helper) throws ReflectiveOperationException {
		CreatureScene scene = CreatureScene.open(helper, 251);
		var kind = EntitySubtype.base(LifeformBudgetFixtures.type("powered_at_birth"));
		var originalAbility = GoldExperienceLifeforms.innateAbility(kind, scene.level);
		try (var memory = new BornWithAbilityTestScope(kind, scene.level)) {
			memory.forget();
			assertNewbornPowerRejected(scene, kind, "BirthOwner");
			JojoMod.getLogger().info("Newborn power rejection passed with empty birth memory for {} (world initially had {})",
					kind.getId(), originalAbility);

			// The first attempt left a real B4 entry in this same world's memory.
			memory.forget();
			assertNewbornPowerRejected(scene, kind, "BirthOwnerAgain");
			JojoMod.getLogger().info("Newborn power rejection passed after an earlier birth was remembered for {}", kind.getId());
		}
		helper.assertTrue(GoldExperienceLifeforms.innateAbility(kind, scene.level) == originalAbility,
				"Birth memory did not return to its original state");
		helper.succeed();
	}

	private static void assertNewbornPowerRejected(CreatureScene scene, EntitySubtype<?> kind, String ownerName) {
		var helper = scene.helper;
		var owner = scene.player(ownerName, scene.at(0, 0));
		var power = scene.goldExperience(owner, false);
		expect(helper, kind.vanillaType, Admission.LIFE);
		var state = GoldExperienceLifeformState.get(owner);
		state.learnLifeformId(kind.getId().toString());
		state.setSelected(kind.getId().toString());
		owner.getAbilities().instabuild = false;
		owner.setItemSlot(EquipmentSlot.OFFHAND, new ItemStack(Items.DIRT, 4));
		((GoldExperienceCreateLifeformAbility) power.getAbility("create_lifeform")).onClick(scene.level, owner, null);
		helper.assertTrue(owner.getOffhandItem().getCount() == 4 && owner.lastToldKey("jojo.message.action_condition.ge_lifeform_born_with_ability"),
				"Birth-time refusal consumed an item or lost the reason");
		expect(helper, kind.vanillaType, Admission.BORN_WITH_ABILITY);
		helper.assertTrue(GoldExperienceLifeforms.innateAbility(kind, scene.level) == GoldExperienceLifeforms.InnateAbility.B4,
				"Birth-time ability was not remembered");
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void pointFormulaAndDataOverridesPreserveTheSpecifiedCosts(GameTestHelper helper) {
		var level = helper.getLevel();
		var expected = Map.of(EntityType.CHICKEN, 1, EntityType.CAT, 2, EntityType.COW, 3, EntityType.CREEPER, 5, EntityType.HORSE, 12,
				EntityType.POLAR_BEAR, 12, EntityType.CAMEL, 13, EntityType.IRON_GOLEM, 24, EntityType.RAVAGER, 27);
		for (var row : expected.entrySet()) {
			var measured = LifeformPoints.breakdown(EntitySubtype.base(row.getKey()), level);
			helper.assertTrue(measured.points() == row.getValue(), row.getKey() + " expected " + row.getValue() + ", got " + measured);
		}
		helper.assertTrue(LifeformPoints.breakdown(EntitySubtype.base(EntityType.HORSE), level).health() == 30
				&& LifeformPoints.breakdown(EntitySubtype.base(EntityType.CAMEL), level).health() == 32, "Horse placeholder and camel health were conflated");
		var fixed = LifeformPoints.breakdown(EntitySubtype.base(LifeformBudgetFixtures.type("fixed")), level);
		helper.assertTrue(fixed.overridden() && fixed.points() == 7, "Entity data map did not override the formula");
		var traits = LifeformPoints.breakdown(EntitySubtype.base(LifeformBudgetFixtures.type("animal_shape")), level);
		helper.assertTrue((traits.traits() & LifeformPoints.EXPLOSIVE) != 0, "Trait tag did not affect points");
		helper.assertTrue(LifeformPoints.of(EntitySubtype.base(LifeformBudgetFixtures.type("huge")), level) == 36, "Kind point ceiling leaked");
		helper.succeed();
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void goldExperienceRefusesHumanoidsThroughAllCreationPaths(GameTestHelper helper) {
		CreatureScene scene = CreatureScene.open(helper, 254);
		var owner = scene.player("HumanoidOwner", scene.at(0, 0));
		var power = scene.goldExperience(owner, false);
		var villager = scene.mob(EntityType.VILLAGER, scene.at(2, 1), false);
		var state = GoldExperienceLifeformState.get(owner);
		helper.assertTrue(state.learnLifeformsForEntity(villager, scene.level), "The humanoid kind could not be recorded");
		state.setSelected("minecraft:villager");
		owner.setItemSlot(EquipmentSlot.OFFHAND, new ItemStack(Items.DIRT, 3));
		((GoldExperienceCreateLifeformAbility) power.getAbility("create_lifeform")).onClick(scene.level, owner, null);
		helper.assertTrue(owner.getOffhandItem().getCount() == 3 && owner.lastToldKey("jojo.message.action_condition.ge_lifeform_humanoid"),
				"Ordinary creation used a source or lost the humanoid reason");
		helper.assertFalse(GoldExperienceToothLifeformAbility.canUseToothLifeform(power, owner), "Tooth made a humanoid");
		var gene = LifeformGenes.extract(owner, villager).orElseThrow();
		var plan = LifeformCopies.plan(power, gene).orElseThrow();
		helper.assertTrue(plan.humanoid() && !LifeformCopies.creationCondition(power, plan).isPositive(), "A gene bypassed the humanoid gate");
		villager.setCustomName(net.minecraft.network.chat.Component.literal("A named villager"));
		villager.setLeashedTo(owner, false);
		expect(helper, EntityType.VILLAGER, Admission.HUMANOID);
		var sample = (net.minecraft.world.entity.Mob) rotp.core.util.mc.entitysubtype.EntityTypeToInstance
				.getEntityInstance(EntitySubtype.base(EntityType.VILLAGER), scene.level);
		try {
			sample.setCustomName(villager.getCustomName());
			sample.setLeashedTo(owner, false);
			expect(helper, EntityType.VILLAGER, Admission.HUMANOID);
		}
		finally {
			sample.setCustomName(null);
			sample.dropLeash(false, false);
		}
		helper.succeed();
	}

	@GameTest(template = "empty", batch = "ge_budget_saved")
	public static void reservedPointsSurviveSaveLoadAndAChangedFormula(GameTestHelper helper) {
		CreatureScene scene = CreatureScene.open(helper, 255);
		var owner = scene.player("SavedBudget", scene.at(0, 0));
		var power = scene.goldExperience(owner, false);
		var pig = scene.mob(EntityType.PIG, scene.at(2, 1), false);
		var record = scene.lifeform(power, pig);
		record.setLifeformPoints("minecraft:pig", 3);
		var saved = record.toNBT();
		var restored = (GECreatedLifeformEffect) EntityCustomEffect.fromNBT(saved, scene.level);
		helper.assertTrue(restored.lifeformPoints() == 3, "Reserved points were lost on reload");
		var score = rotp.core.impl.stands.goldexperience.LifeformBudgetConfig.get().scoreFactor;
		double previous = score.get();
		try {
			score.set(2.0);
			rotp.core.subsystems.creature.LifeClassification.invalidate();
			helper.assertTrue(LifeformPoints.of(EntitySubtype.base(EntityType.PIG), scene.level) != 3
					&& record.lifeformPoints() == 3 && restored.lifeformPoints() == 3, "Changed formula repriced a reserved record");
		}
		finally {
			score.set(previous);
			rotp.core.subsystems.creature.LifeClassification.invalidate();
		}
		power.setResolveLevel(0);
		var extra = scene.lifeform(power, scene.mob(EntityType.CHICKEN, scene.at(3, 1), false));
		extra.setLifeformPoints("minecraft:chicken", 2);
		var refused = LifeformBudgets.refusal(power, 1);
		helper.assertTrue(refused != null && refused.reason() == LifeformBudgets.Reason.OVER_LIMIT && pig.isAlive(),
				"Over-budget state did not keep old lifeforms while refusing new ones");
		extra.remove();
		helper.assertTrue(LifeformBudgets.refusal(power, 1) == null, "The exact remaining point was not available after release");
		helper.succeed();
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void reportIncludesAdmissionHumanoidAndPoints(GameTestHelper helper) throws Exception {
		var server = helper.getLevel().getServer();
		int result = server.getCommands().getDispatcher().execute("jojo lifeforms report", server.createCommandSourceStack());
		String report = Files.readString(Path.of("logs", "jojo-lifeforms.txt"));
		helper.assertTrue(result > 0 && report.lines().anyMatch(line -> line.startsWith("minecraft:villager\t")
				&& line.endsWith("\tHUMANOID\tH1\tNONE\t3")), "Report did not include the villager's reason, humanoid signal and points");
		helper.assertTrue(report.lines().anyMatch(line -> line.startsWith("jojo_ripples:coco_jumbo_turtle#stand\t")
				&& line.contains("\tBORN_WITH_ABILITY\tNONE\tB1\t")), "Report did not include the innate Stand subtype");
		helper.succeed();
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void creativeRosterAndSurvivalHistoryStaySeparate(GameTestHelper helper) {
		CreatureScene scene = CreatureScene.open(helper, 252);
		var owner = scene.player("SeparateLists", scene.at(0, 0));
		scene.goldExperience(owner, false);
		var state = GoldExperienceLifeformState.get(owner);
		state.learnLifeformId("minecraft:wolf");
		state.setSelected("minecraft:wolf");
		state.addFavoriteLifeform("minecraft:wolf");
		owner.setGameMode(GameType.CREATIVE);
		var cow = EntityType.COW.create(scene.level);
		helper.assertFalse(state.learnLifeformsForEntity(cow, scene.level), "Creative discovery wrote the survival roster");
		state.setSelected("minecraft:cow");
		state.addFavoriteLifeform("minecraft:cow");
		helper.assertTrue(state.visibleLifeforms(scene.level).size() > 1 && state.isFavorite("minecraft:cow") && !state.isFavorite("minecraft:wolf"),
				"Creative list or favorites were not isolated");
		var context = (IPayloadContext) Proxy.newProxyInstance(IPayloadContext.class.getClassLoader(), new Class<?>[]{IPayloadContext.class},
				(proxy, method, args) -> method.getName().equals("player") ? owner : null);
		new ClGELifeformUiPacket.Handler(JojoMod.resLoc("cl_ge_lifeform_ui")).handle(ClGELifeformUiPacket.unlockAll(), context);
		owner.setGameMode(GameType.SURVIVAL);
		helper.assertTrue(state.metLifeformIdsForSync().equals(List.of("minecraft:wolf")) && state.isFavorite("minecraft:wolf")
				&& !state.isFavorite("minecraft:cow") && "minecraft:wolf".equals(state.selectedLifeformId()), "Creative changes leaked into survival");
		rotp.core.powersystem.standpower.StandPower.get(owner).skipProgression();
		helper.assertTrue(state.hasMetLifeform("minecraft:cow"), "Explicit progression skip stopped filling the survival list");
		cow.discard();
		helper.succeed();
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void followerRowsCarryStandResolveAndCopyData(GameTestHelper helper) {
		CreatureScene scene = CreatureScene.open(helper, 253);
		var owner = scene.player("FollowerOwner", scene.at(0, 0));
		var power = scene.goldExperience(owner, false);
		var pig = scene.mob(EntityType.PIG, scene.at(2, 1), false);
		var stand = PowerClass.STAND.attachGet(pig);
		stand.setStand(ModStands.STAR_PLATINUM.get());
		stand.setResolveLevel(2);
		var active = scene.lifeform(power, pig);
		active.setLifeformPoints("minecraft:pig", 3);
		active.setGeneCopy(new UUID(7, 9), scene.level.getGameTime() + 420, false, stand.getPowerType().getId(), 2);
		var row = FollowerRosters.row(owner, pig);
		helper.assertTrue(stand.getPowerType().getId().equals(row.standId()) && row.standResolveLevel() == 2
				&& row.geneCopyTicksLeft() == 420 && row.lifeformPoints() == 3, "The follower did not expose all four fields");
		var packet = new TrFollowerRosterPacket(true, List.of(row), null);
		var buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), scene.level.registryAccess());
		try {
			packet.write(buffer);
			helper.assertTrue(new TrFollowerRosterPacket(buffer).equals(packet) && buffer.readableBytes() == 0, "Follower metadata lost in transit");
		}
		finally { buffer.release(); }
		helper.succeed();
	}

	private static void expect(GameTestHelper helper, EntityType<?> type, Admission expected) {
		var result = GoldExperienceLifeforms.admission(EntitySubtype.base(type), helper.getLevel());
		helper.assertTrue(result == expected, EntityType.getKey(type) + " expected " + expected + ", got " + result);
	}
}
