package rotp.core.gametest;

import java.util.List;
import java.util.Objects;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.WrappedGoal;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.GameType;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.core.api.entity.EntityWeaknesses;
import rotp.core.api.history.RewindRequest;
import rotp.core.api.simulation.EntitySimulations;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.core.JojoMod;
import rotp.core.core.JojoRegistries;
import rotp.core.init.ModStatusEffects;
import rotp.core.init.power.ModPlayerPowers;
import rotp.core.mechanics.CoreWeaknesses;
import rotp.core.mechanics.resolve.ResolveCounter;
import rotp.core.mixin.vampirism.NearestAttackableTargetGoalAccessor;
import rotp.core.mixin.vampirism.TargetingConditionsAccessor;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.subsystems.history.pending.PendingWork;

@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class EntityWeaknessGameTests {
	private EntityWeaknessGameTests() {}

	@GameTest(template = "empty")
	public static void registeredGradesPersistAndFollowTheSameEntity(GameTestHelper helper) {
		var testId = JojoMod.resLoc("gametest_registered_weakness");
		var first = JojoMod.resLoc("gametest_first_grade");
		var second = JojoMod.resLoc("gametest_second_grade");
		var grades = List.of(new EntityWeaknesses.Grade(first, Component.literal("First")),
				new EntityWeaknesses.Grade(second, Component.literal("Second")));
		if (EntityWeaknesses.definition(testId) == null) {
			EntityWeaknesses.register(new EntityWeaknesses.Definition(testId, Component.literal("Test weakness"),
					entity -> entity instanceof Cow && CoreWeaknesses.hasResolveVulnerability(entity), grades));
		}

		Cow subject = Objects.requireNonNull(EntityType.COW.create(helper.getLevel()));
		var power = PowerClass.PLAYER_POWER.attachGet(subject);
		helper.assertTrue(!EntityWeaknesses.setSuppression(subject, testId, first),
				"An inapplicable weakness accepted an overwrite");
		power.setPowerType(ModPlayerPowers.VAMPIRISM.get());
		helper.assertTrue(EntityWeaknesses.applicable(subject).stream().anyMatch(definition ->
				definition.id().equals(testId) && definition.grades().equals(grades)),
				"An installed definition with ordered grades should be exposed to callers");
		helper.assertTrue(EntityWeaknesses.setSuppression(subject, testId, second)
				&& !EntityWeaknesses.setSuppression(subject, testId, CoreWeaknesses.FULL),
				"Only a grade from the definition may be written");

		Cow loaded = Objects.requireNonNull(EntityType.COW.create(helper.getLevel()));
		loaded.load(subject.saveWithoutId(new CompoundTag()));
		helper.assertTrue(second.equals(EntityWeaknesses.activeGrade(loaded, testId)),
				"The registered grade must survive entity save and load");
		var loadedPower = PowerClass.PLAYER_POWER.attachGet(loaded);
		helper.assertTrue(loadedPower.replacePower(ModPlayerPowers.VAMPIRISM.get(), ModPlayerPowers.PILLAR_MAN.get()),
				"The vampire did not become a Pillar Man");
		helper.assertTrue(EntityWeaknesses.activeGrade(loaded, testId) == null
				&& second.equals(EntityWeaknesses.recorded(loaded).get(testId)),
				"A race without the weakness should leave the saved grade dormant");
		loadedPower.setPowerType(ModPlayerPowers.VAMPIRISM.get());
		helper.assertTrue(second.equals(EntityWeaknesses.activeGrade(loaded, testId)),
				"Returning to a compatible race should reactivate the grade");
		helper.assertTrue(EntityWeaknesses.clearSuppression(loaded, testId)
				&& !EntityWeaknesses.recorded(loaded).containsKey(testId),
				"Clearing a grade must remove its persistable record");
		helper.succeed();
	}

	@GameTest(template = "empty", batch = "race_core_history", timeoutTicks = 55)
	public static void wholeWorldRewindKeepsWeaknessGradesAndRestoresOtherData(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		Cow added = helper.spawn(EntityType.COW, 1, 2, 1);
		Cow cleared = helper.spawn(EntityType.COW, 2, 2, 1);
		Cow absent = helper.spawn(EntityType.COW, 3, 2, 1);
		var addedId = added.getUUID();
		var clearedId = cleared.getUUID();
		var absentId = absent.getUUID();
		ServerPlayer online = scene.player(1.5, 2, 3.5);
		var onlineId = online.getUUID();
		ServerPlayer offline = scene.player(3.5, 2, 3.5);
		var offlineProfile = offline.getGameProfile();
		for (var entity : List.of(added, cleared, absent, online, offline)) {
			PowerClass.PLAYER_POWER.attachGet(entity).setPowerType(ModPlayerPowers.VAMPIRISM.get());
			entity.setCustomName(Component.literal("at mark"));
		}
		setGrade(helper, cleared, CoreWeaknesses.HAMON, CoreWeaknesses.HALF);
		setGrade(helper, online, CoreWeaknesses.HAMON, CoreWeaknesses.HALF);
		var mark = scene.open("entity_weaknesses");
		helper.runAfterDelay(1, () -> {
			for (var entity : List.of(added, cleared, absent, online, offline)) {
				entity.setCustomName(Component.literal("changed"));
			}
			setGrade(helper, added, CoreWeaknesses.HAMON, CoreWeaknesses.FULL);
			setGrade(helper, absent, CoreWeaknesses.HAMON, CoreWeaknesses.HALF);
			setGrade(helper, offline, CoreWeaknesses.HAMON, CoreWeaknesses.FULL);
			EntityWeaknesses.clearSuppression(cleared, CoreWeaknesses.HAMON);
			EntityWeaknesses.clearSuppression(online, CoreWeaknesses.HAMON);
			absent.discard();
			scene.server.getPlayerList().remove(offline);
		});
		helper.runAfterDelay(2, () -> scene.rewind(mark, RewindRequest.EVERYTHING));
		helper.runAfterDelay(3, () -> {
			scene.rewound();
			PendingWork.worldSaved(scene.server);
			ServerPlayer backOnline = scene.online(onlineId);
			ServerPlayer backOffline = scene.login(offlineProfile);
			Cow backAdded = (Cow) scene.level.getEntity(addedId);
			Cow backCleared = (Cow) scene.level.getEntity(clearedId);
			Cow backAbsent = (Cow) scene.level.getEntity(absentId);
			helper.assertTrue(backAdded != null && backCleared != null && backAbsent != null && backOnline != null,
					"Expected the rewound entities and player");
			for (var cow : List.of(backAdded, backCleared, backAbsent)) {
				helper.assertTrue(Component.literal("at mark").equals(cow.getCustomName()),
						"Ordinary entity fields should still rewind");
			}
			helper.assertTrue(CoreWeaknesses.FULL.equals(EntityWeaknesses.activeGrade(backAdded, CoreWeaknesses.HAMON)),
					"The recreated mob lost a weakness grade written after the mark");
			helper.assertTrue(EntityWeaknesses.activeGrade(backCleared, CoreWeaknesses.HAMON) == null,
					"The rewind brought back a removed mob weakness grade");
			helper.assertTrue(CoreWeaknesses.HALF.equals(EntityWeaknesses.activeGrade(backAbsent, CoreWeaknesses.HAMON)),
					"The absent mob lost its last observed weakness grade");
			helper.assertTrue(EntityWeaknesses.activeGrade(backOnline, CoreWeaknesses.HAMON) == null
					&& CoreWeaknesses.FULL.equals(EntityWeaknesses.activeGrade(backOffline, CoreWeaknesses.HAMON)),
					"Online and offline player grades must reflect the state at rewind time");
			helper.succeed();
		});
	}

	@GameTest(template = "empty")
	public static void ironGolemRacialGoalObeysItsOwnSuppression(GameTestHelper helper) {
		Player player = helper.makeMockPlayer(GameType.SURVIVAL);
		try {
			PowerClass.PLAYER_POWER.attachGet(player).setPowerType(ModPlayerPowers.PILLAR_MAN.get());
			IronGolem golem = Objects.requireNonNull(EntityType.IRON_GOLEM.create(helper.getLevel()));
			List<Goal> before = golem.targetSelector.getAvailableGoals().stream().map(WrappedGoal::getGoal).toList();
			EntitySimulations.runJoinWork(golem, false);
			Goal racialGoal = golem.targetSelector.getAvailableGoals().stream().map(WrappedGoal::getGoal)
					.filter(goal -> !before.contains(goal)).findFirst().orElseThrow();
			var conditions = ((NearestAttackableTargetGoalAccessor) racialGoal).jojo_ripples$getTargetConditions();
			var selector = ((TargetingConditionsAccessor) conditions).jojo_ripples$getSelector();
			helper.assertTrue(selector.test(player), "A golem must ordinarily target this pillar man");
			setGrade(helper, player, CoreWeaknesses.IRON_GOLEM_AGGRO, CoreWeaknesses.FULL);
			helper.assertTrue(!selector.test(player), "The existing golem goal ignored its racial suppression");
			EntityWeaknesses.clearSuppression(player, CoreWeaknesses.IRON_GOLEM_AGGRO);
			helper.assertTrue(selector.test(player), "Removing the grade should let the golem target the pillar man again");
		}
		finally {
			player.discard();
		}
		helper.succeed();
	}

	@GameTest(template = "empty")
	public static void suppressingVampireVulnerabilityRestoresResolveMitigation(GameTestHelper helper) {
		Player player = helper.makeMockPlayer(GameType.SURVIVAL);
		try {
			PowerClass.PLAYER_POWER.attachGet(player).setPowerType(ModPlayerPowers.VAMPIRISM.get());
			var stand = PowerClass.STAND.attachGet(player);
			var standType = Objects.requireNonNull(JojoRegistries.DEFAULT_STANDS_REG.get(JojoMod.resLoc("magicians_red")));
			helper.assertTrue(StandPowerTransitions.insert(stand, new StandInstance(standType)).status()
					== StandPowerTransitions.Status.APPLIED, "Setup: could not grant the Stand");
			player.addEffect(new MobEffectInstance(ModStatusEffects.RESOLVE, 200, 0));
			var resolve = stand.getResolveCounter();
			helper.assertTrue(player.hasEffect(ModStatusEffects.RESOLVE)
					&& resolve.getResolveDmgReduction(stand, player) == 0.0F, "Vampires should ordinarily lack Resolve mitigation");
			setGrade(helper, player, CoreWeaknesses.RESOLVE_VULNERABILITY, CoreWeaknesses.FULL);
			helper.assertTrue(resolve.getResolveDmgReduction(stand, player) == ResolveCounter.RESOLVE_DMG_REDUCTION,
					"Suppressing the racial weakness did not restore native Resolve mitigation");
		}
		finally {
			player.discard();
		}
		helper.succeed();
	}

	private static void setGrade(GameTestHelper helper, LivingEntity entity, ResourceLocation id, ResourceLocation grade) {
		helper.assertTrue(EntityWeaknesses.setSuppression(entity, id, grade), "Setup: could not set " + id + " to " + grade);
	}
}
