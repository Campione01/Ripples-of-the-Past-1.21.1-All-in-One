package rotp.core.gametest;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

import com.mojang.authlib.GameProfile;

import rotp.core.JojoModConfig;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.api.stand.StandProgression;
import rotp.core.core.EventHandler;
import rotp.core.core.JojoMod;
import rotp.core.init.power.ModStands;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.StandUnlockableSkill;
import rotp.core.powersystem.standpower.type.StandType;
import rotp.core.powersystem.standpower.type.StandTypePersistentData;

import net.minecraft.core.HolderLookup;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.monster.Zombie;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Per-Stand progression kept on the user's own Stand power: across Stand-less clones, its peek and its raise. */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class StandProgressionGameTests {
	private static final float GROWN_EXP = 37;
	private static final int GROWN_RESOLVE_LEVEL = 2;

	private StandProgressionGameTests() {}

	/**
	 * A player whose Stand is out of him (a disc, a backpack) when he respawns or comes back from the End finds its growth
	 * again when it goes back in; only a death that takes Stands (keepStandOnDeath off) wipes it, as it wipes a held one.
	 */
	@GameTest(template = "empty", timeoutTicks = 20)
	public static void cloneKeepsProgressionWithoutStand(GameTestHelper helper) {
		ModConfigSpec.BooleanValue keep = keepStandOnDeath();
		boolean previousKeep = keep.get();
		List<FakePlayer> players = new ArrayList<>();
		try {
			verifyClone(helper, players, keep, false, true, true);
			verifyClone(helper, players, keep, false, false, true);
			verifyClone(helper, players, keep, true, true, true);
			verifyClone(helper, players, keep, true, false, false);
			helper.succeed();
		}
		finally {
			keep.set(previousKeep);
			players.forEach(FakePlayer::discard);
		}
	}

	private static void verifyClone(GameTestHelper helper, List<FakePlayer> players, ModConfigSpec.BooleanValue keep,
			boolean wasDeath, boolean keepStand, boolean expectKept) {
		keep.set(keepStand);
		String route = "clone (wasDeath=" + wasDeath + ", keepStandOnDeath=" + keepStand + ")";
		GameProfile profile = new GameProfile(UUID.randomUUID(), "ProgressionClone");
		FakePlayer original = new FakePlayer(helper.getLevel(), profile);
		players.add(original);
		StandType type = ModStands.STAR_PLATINUM.get();
		StandPower power = PowerClass.STAND.attachGet(original);
		grow(helper, power, type);
		helper.assertTrue(StandPowerTransitions.extract(power, type.getId()).applied(), "Could not take the test Stand out");
		helper.assertTrue(!power.hasPower(), "The test Stand is still on its user");

		FakePlayer replacement = new FakePlayer(helper.getLevel(), profile);
		players.add(replacement);
		replacement.getAttributes().assignBaseValues(original.getAttributes());
		EventHandler.onPlayerClone(new PlayerEvent.Clone(replacement, original, wasDeath));

		StandPower cloned = StandPower.get(replacement);
		helper.assertTrue(cloned != null && !cloned.hasPower(), route + " gave a Stand to a Stand-less player");
		helper.assertTrue(StandPowerTransitions.insert(cloned, new StandInstance(type)).applied(),
				route + ": could not put the Stand back");
		StandTypePersistentData data = cloned.getCurTypeData();
		helper.assertTrue(data != null, route + ": no data for the Stand put back");
		if (expectKept) {
			helper.assertTrue(data.getExp() == (int) GROWN_EXP && data.getResolveLevel() == GROWN_RESOLVE_LEVEL,
					route + " lost the Stand's growth: exp " + data.getExp() + ", Resolve level " + data.getResolveLevel());
		}
		else {
			helper.assertTrue(data.getExp() == 0 && data.getResolveLevel() == 0,
					route + " kept growth a Stand-taking death wipes: exp " + data.getExp());
		}
	}

	/** The read-only peek: nothing for a Stand never held, and what it returns is a copy, decoded entry or one as loaded. */
	@GameTest(template = "empty", timeoutTicks = 20)
	public static void peekCreatesNothing(GameTestHelper helper) {
		HolderLookup.Provider registries = helper.getLevel().registryAccess();
		FakePlayer player = new FakePlayer(helper.getLevel(), new GameProfile(UUID.randomUUID(), "ProgressionPeek"));
		FakePlayer reloaded = new FakePlayer(helper.getLevel(), new GameProfile(UUID.randomUUID(), "ProgressionPeekLoad"));
		try {
			StandType type = ModStands.STAR_PLATINUM.get();
			ResourceLocation id = type.getId();
			StandPower power = PowerClass.STAND.attachGet(player);
			helper.assertTrue(StandProgression.peek(power, id).isEmpty() && StandProgression.peek(power, id).isEmpty(),
					"A peek found data for a Stand never held");
			helper.assertTrue(!power.serializeNBT(registries).getCompound("powersData").contains(id.toString()),
					"A peek left an entry behind");
			helper.assertTrue(StandProgression.peek(power, null).isEmpty(), "A peek of no Stand found data");

			grow(helper, power, type);
			helper.assertTrue(StandPowerTransitions.extract(power, id).applied(), "Could not take the test Stand out");
			CompoundTag peeked = StandProgression.peek(power, id).orElse(null);
			helper.assertTrue(peeked != null && peeked.getFloat("exp") == GROWN_EXP,
					"The peek did not find the grown Stand's exp: " + peeked);
			peeked.putFloat("exp", 999);
			helper.assertTrue(StandProgression.peek(power, id).orElseThrow().getFloat("exp") == GROWN_EXP,
					"Changing a peeked copy changed the stored data");

			StandPower loaded = PowerClass.STAND.attachGet(reloaded);
			loaded.deserializeNBT(registries, power.serializeNBT(registries));
			CompoundTag fromSave = StandProgression.peek(loaded, id).orElse(null);
			helper.assertTrue(fromSave != null && fromSave.getFloat("exp") == GROWN_EXP,
					"The peek did not find a loaded Stand's exp: " + fromSave);
			fromSave.putFloat("exp", 999);
			helper.assertTrue(StandProgression.peek(loaded, id).orElseThrow().getFloat("exp") == GROWN_EXP,
					"Changing a peeked copy changed the data as loaded");
			helper.succeed();
		}
		finally {
			player.discard();
			reloaded.discard();
		}
	}

	/**
	 * The raise of a lent Stand's growth: every field of the source that is higher lifts the target's, none lowers it, the
	 * target's own extras and time stop day flag stay, the source never changes, and a target with nothing starts from it.
	 */
	@GameTest(template = "empty", timeoutTicks = 20)
	public static void raiseUpNeverDown(GameTestHelper helper) {
		FakePlayer owner = new FakePlayer(helper.getLevel(), new GameProfile(UUID.randomUUID(), "ProgressionOwner"));
		Zombie maid = helper.spawnWithNoFreeWill(EntityType.ZOMBIE, 1, 2, 1);
		Zombie newcomer = helper.spawnWithNoFreeWill(EntityType.ZOMBIE, 3, 2, 1);
		try {
			StandType type = ModStands.STAR_PLATINUM.get();
			ResourceLocation id = type.getId();
			StandPower ownerPower = PowerClass.STAND.attachGet(owner);
			StandPower maidPower = PowerClass.STAND.attachGet(maid);
			helper.assertTrue(StandPowerTransitions.insert(ownerPower, new StandInstance(type)).applied()
					&& StandPowerTransitions.insert(maidPower, new StandInstance(type)).applied(), "Could not grant the test Stands");
			StandTypePersistentData his = ownerPower.getCurTypeData();
			StandTypePersistentData hers = maidPower.getCurTypeData();
			List<StandUnlockableSkill> skills = type.getUnlockableSkills().values().stream()
					.filter(skill -> !skill.isStarting && !skill.unlocksAbilities.isEmpty()
							&& !his.isSkillUnlocked(skill.skillName) && !hers.isSkillUnlocked(skill.skillName))
					.sorted(Comparator.comparing(skill -> skill.skillName)).toList();
			helper.assertTrue(skills.size() >= 3, "Star Platinum has too few locked skills for the test: " + skills.size());
			StandUnlockableSkill onlyHis = skills.get(0);
			StandUnlockableSkill onlyHers = skills.get(1);
			StandUnlockableSkill shared = skills.get(2);
			String hisTraining = onlyHis.unlocksAbilities.get(0);
			String herTraining = onlyHers.unlocksAbilities.get(0);
			String sharedTraining = shared.unlocksAbilities.get(0);
			UUID defeatedByHim = UUID.randomUUID();

			his.setExp(50, ownerPower);
			his.setResolveLevel(ownerPower, 3);
			his.setResolveLevel(ownerPower, 2);
			his._setSkillUnlocked(onlyHis, true, false);
			his._setSkillUnlocked(shared, true, false);
			his.setAbilityLearningProgressPoints(hisTraining, 7, 100, ownerPower);
			his.setAbilityLearningProgressPoints(sharedTraining, 10, 100, ownerPower);
			his.defeatedStands.add(ModStands.THE_WORLD.getId());
			his.defeatedCharacters.add(defeatedByHim);
			his.markUsedTimeStopToday(ownerPower);

			hers.setExp(20, maidPower);
			hers.setResolveLevel(maidPower, 1);
			hers._setSkillUnlocked(onlyHers, true, false);
			hers._setSkillUnlocked(shared, true, false);
			hers.setAbilityLearningProgressPoints(herTraining, 20, 100, maidPower);
			hers.setAbilityLearningProgressPoints(sharedTraining, 5, 100, maidPower);
			hers.defeatedStands.add(ModStands.MAGICIANS_RED.getId());

			CompoundTag hisBefore = StandProgression.peek(ownerPower, id).orElseThrow();
			helper.assertTrue(StandProgression.raiseTo(maidPower, id, hisBefore), "The raise found nothing to lift");
			helper.assertTrue(hers.getExp() == 50 && hers.getResolveLevel() == 2 && hers.getHighestResolveLevel() == 3,
					"The raise did not lift exp and Resolve: exp " + hers.getExp() + ", level " + hers.getResolveLevel()
							+ ", highest " + hers.getHighestResolveLevel());
			helper.assertTrue(hers.isSkillUnlocked(onlyHis.skillName) && hers.isSkillUnlocked(onlyHers.skillName)
					&& hers.isSkillUnlocked(shared.skillName), "The raise did not join the unlocked skills");
			helper.assertTrue(hers.getAbilityLearningProgressPoints(hisTraining) == 7
					&& hers.getAbilityLearningProgressPoints(sharedTraining) == 10
					&& hers.getAbilityLearningProgressPoints(herTraining) == 20, "The raise did not take the higher training: "
							+ hers.getAbilityLearningProgressPoints(hisTraining) + ", "
							+ hers.getAbilityLearningProgressPoints(sharedTraining) + ", "
							+ hers.getAbilityLearningProgressPoints(herTraining));
			helper.assertTrue(hers.defeatedStands.contains(ModStands.THE_WORLD.getId())
					&& hers.defeatedStands.contains(ModStands.MAGICIANS_RED.getId())
					&& hers.defeatedCharacters.contains(defeatedByHim), "The raise did not join the defeated sets");
			helper.assertTrue(!hers.hasUsedTimeStopToday(), "The raise took the source's time stop day flag");
			helper.assertTrue(StandProgression.peek(ownerPower, id).orElseThrow().equals(hisBefore),
					"The raise changed the source's data");

			his.setExp(10, ownerPower);
			his.setResolveLevel(ownerPower, 0);
			his.resetHighestResolveLevel(ownerPower);
			his.setAbilityLearningProgressPoints(hisTraining, 0, 100, ownerPower);
			his.setAbilityLearningProgressPoints(sharedTraining, 1, 100, ownerPower);
			helper.assertTrue(!StandProgression.raiseTo(maidPower, id, StandProgression.peek(ownerPower, id).orElseThrow()),
					"A lower source still changed something");
			helper.assertTrue(hers.getExp() == 50 && hers.getResolveLevel() == 2 && hers.getHighestResolveLevel() == 3
					&& hers.getAbilityLearningProgressPoints(hisTraining) == 7
					&& hers.getAbilityLearningProgressPoints(sharedTraining) == 10,
					"A lower source lowered the target: exp " + hers.getExp() + ", level " + hers.getResolveLevel()
							+ ", highest " + hers.getHighestResolveLevel() + ", training "
							+ hers.getAbilityLearningProgressPoints(hisTraining) + "/"
							+ hers.getAbilityLearningProgressPoints(sharedTraining));

			StandPower newcomerPower = PowerClass.STAND.attachGet(newcomer);
			helper.assertTrue(StandProgression.peek(newcomerPower, id).isEmpty(), "A Stand-less mob had data for the Stand");
			helper.assertTrue(StandProgression.raiseTo(newcomerPower, id, hisBefore), "A first raise found nothing to lift");
			StandTypePersistentData seeded = type.newDataInstance();
			seeded.deserializeNBT(helper.getLevel().registryAccess(), StandProgression.peek(newcomerPower, id).orElseThrow());
			helper.assertTrue(seeded.getExp() == 50 && seeded.getResolveLevel() == 2 && seeded.isSkillUnlocked(onlyHis.skillName)
					&& !newcomerPower.hasPower(), "A first raise did not start from the source, or gave a Stand");
			helper.succeed();
		}
		finally {
			owner.discard();
			maid.discard();
			newcomer.discard();
		}
	}

	private static void grow(GameTestHelper helper, StandPower power, StandType type) {
		helper.assertTrue(StandPowerTransitions.insert(power, new StandInstance(type)).applied(), "Could not grant the test Stand");
		StandTypePersistentData data = power.getCurTypeData();
		helper.assertTrue(data != null, "No data for the test Stand");
		data.setExp(GROWN_EXP, power);
		data.setResolveLevel(power, GROWN_RESOLVE_LEVEL);
		helper.assertTrue(data.getExp() == (int) GROWN_EXP && data.getResolveLevel() == GROWN_RESOLVE_LEVEL,
				"Could not grow the test Stand");
	}

	private static ModConfigSpec.BooleanValue keepStandOnDeath() {
		// spec setters are memory-only; restored in finally and never saved to the user's config
		return JojoModConfig.COMMON_SPEC.getValues().get(List.of("Keep Powers After Death", "keepStandOnDeath"));
	}
}
