package rotp.core.gametest;

import java.util.List;

import rotp.core.api.power.NativeGifts;
import rotp.core.api.power.NightVisionAbility;
import rotp.core.core.JojoMod;
import rotp.core.impl.powers.pillarman.PillarmanData;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.init.power.ModPlayerPowers;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.ability.input.AbilityInput;
import rotp.core.powersystem.ability.input.ActionInputBuffer.BufferingState;
import rotp.core.powersystem.playerpower.PlayerPower;
import rotp.core.powersystem.playerpower.PlayerPowerType;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** R778, the owner on 2026-12-31: night vision of one's own nature is no potion effect, and a skill in the bar turns it off. */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class NightVisionGameTests {
	private static final short KEY = 9;

	private NightVisionGameTests() {}

	@GameTest(template = "empty")
	public static void theSwitchIsTheLastSlotOfEachBar(GameTestHelper helper) {
		List<String> vampire = bar(ModPlayerPowers.VAMPIRISM.get());
		List<String> zombie = bar(ModPlayerPowers.ZOMBIE.get());
		List<String> pillarMan = bar(ModPlayerPowers.PILLAR_MAN.get());
		helper.assertTrue(vampire.size() == 9 && vampire.getLast().equals(NightVisionAbility.NAME), "the vampire's bar: " + vampire);
		helper.assertTrue(zombie.size() == 4 && zombie.getLast().equals(NightVisionAbility.NAME), "the zombie's bar: " + zombie);
		helper.assertTrue(pillarMan.equals(List.of(NightVisionAbility.NAME)), "the Pillar Man's bar: " + pillarMan);
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 40)
	public static void oneSwitchForEveryPowerThatSeesInTheDark(GameTestHelper helper) {
		Player user = player(helper);
		try {
			PlayerPower power = PowerClass.PLAYER_POWER.attachGet(user);
			helper.assertTrue(!NativeGifts.seesInTheDark(user), "a human sees in the dark");
			power.givePower(ModPlayerPowers.VAMPIRISM.get());
			power.givePower(ModPlayerPowers.ZOMBIE.get());
			check(helper, user, true, "a new vampire and zombie");

			press(helper, power, ModPlayerPowers.VAMPIRISM.get());
			check(helper, user, false, "after the vampire's switch");
			power.tick();
			user.baseTick();
			check(helper, user, false, "a tick after the vampire's switch");
			user.addEffect(new MobEffectInstance(MobEffects.NIGHT_VISION, 600));
			helper.assertTrue(user.hasEffect(MobEffects.NIGHT_VISION), "with its own switched off a potion of night vision does nothing");
			user.removeEffect(MobEffects.NIGHT_VISION);

			press(helper, power, ModPlayerPowers.ZOMBIE.get());
			check(helper, user, true, "after the zombie's switch");
			power.setPowerType(null);
			check(helper, user, false, "without any power");
			helper.succeed();
		}
		finally {
			user.discard();
		}
	}

	@GameTest(template = "empty", timeoutTicks = 40)
	public static void aPillarManSeesInTheDarkFromHisSecondStage(GameTestHelper helper) {
		Player user = player(helper);
		try {
			PlayerPower power = PowerClass.PLAYER_POWER.attachGet(user);
			power.setPowerType(ModPlayerPowers.PILLAR_MAN.get());
			PlayerPower pillarMan = power.heldPower(ModPlayerPowers.PILLAR_MAN.get());
			Ability nightVision = pillarMan.getAbility(NightVisionAbility.NAME);
			check(helper, user, false, "in the first stage");
			helper.assertTrue(!nightVision.isAbilityUnlocked(pillarMan), "the switch is there in the first stage");
			PlayerPower.getPowerData(user, ModPlayerPowers.PILLAR_MAN).orElseThrow()
					.setEvolutionStage(PillarmanData.NIGHT_VISION_STAGE, user);
			power.tick();
			check(helper, user, true, "in the second stage");
			helper.assertTrue(nightVision.isAbilityUnlocked(pillarMan), "the switch is not there in the second stage");
			helper.succeed();
		}
		finally {
			user.discard();
		}
	}

	// a batch of its own: real players, whom the other scenes' creatures would see
	@GameTest(template = "empty", timeoutTicks = 60, batch = "rotp_night_vision_kept")
	public static void theChoiceOutlastsLoginTheEndAndDeath(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		ServerPlayer user = scene.player(1.5D, 2.0D, 1.5D);
		PlayerPower power = PowerClass.PLAYER_POWER.attachGet(user);
		power.setPowerType(ModPlayerPowers.PILLAR_MAN.get());
		PlayerPower.getPowerData(user, ModPlayerPowers.PILLAR_MAN).orElseThrow()
				.setEvolutionStage(PillarmanData.NIGHT_VISION_STAGE, user);
		power.tick();
		check(helper, user, true, "before the switch");
		press(helper, power, ModPlayerPowers.PILLAR_MAN.get());

		CompoundTag saved = user.saveWithoutId(new CompoundTag());
		Player loggedIn = GameTestPlayers.makeServerMockPlayer(helper, GameType.SURVIVAL);
		loggedIn.load(saved);
		PlayerPower.get(loggedIn).tick();
		helper.assertTrue(PlayerPower.get(loggedIn).holds(ModPlayerPowers.PILLAR_MAN) && !NativeGifts.seesInTheDark(loggedIn),
				"the login turned it on again");

		ServerPlayer fromTheEnd = scene.server.getPlayerList().respawn(user, true, Entity.RemovalReason.CHANGED_DIMENSION);
		fromTheEnd.connection.player = fromTheEnd;
		check(helper, fromTheEnd, false, "back from the End");
		ServerPlayer afterDeath = scene.server.getPlayerList().respawn(fromTheEnd, false, Entity.RemovalReason.KILLED);
		afterDeath.connection.player = afterDeath;
		helper.assertTrue(PlayerPower.get(afterDeath).holds(ModPlayerPowers.PILLAR_MAN), "fixture: the death took the Pillar Man's power");
		check(helper, afterDeath, false, "after a death");
		press(helper, PlayerPower.get(afterDeath), ModPlayerPowers.PILLAR_MAN.get());
		check(helper, afterDeath, true, "switched on again after the death");
		helper.succeed();
	}


	private static void press(GameTestHelper helper, PlayerPower power, PlayerPowerType<?> type) {
		PlayerPower held = power.heldPower(type);
		Ability nightVision = held.getAbility(NightVisionAbility.NAME);
		boolean before = NightVisionAbility.isOn(held);
		AbilityInput.keyPress(KEY, nightVision, held.getUser(), null, InputMethod.CLICK, 0.0F,
				BufferingState.clickOnly(), nightVision.getAbilityId());
		AbilityInput.keyReleaseAndGetGeneration(KEY, held.getUser());
		helper.assertTrue(NightVisionAbility.isOn(held) != before, "a press of " + type.getId() + "'s switch did nothing");
		helper.assertTrue(nightVision.getSpriteName(held).endsWith("_on") != before, "the picture did not follow the switch");
	}

	private static void check(GameTestHelper helper, Player user, boolean seesInTheDark, String when) {
		helper.assertTrue(NativeGifts.seesInTheDark(user) == seesInTheDark && !user.hasEffect(MobEffects.NIGHT_VISION),
				when + ": sees in the dark " + NativeGifts.seesInTheDark(user) + ", effects " + user.getActiveEffects());
		boolean told = user.getExistingData(ModDataAttachmentTypes.NATIVE_GIFTS_SEEN.get()).orElse((byte) 0) != 0;
		helper.assertTrue(told == seesInTheDark, when + ": the clients are told " + told);
	}

	private static List<String> bar(PlayerPowerType<?> type) {
		return type.makeDefaultControlSchemeTemplate().groups.values().stream()
				.flatMap(group -> group.hotbars.stream()).flatMap(hotbar -> hotbar.slots.stream())
				.map(slot -> slot.get(null).values().iterator().next()).toList();
	}

	private static Player player(GameTestHelper helper) {
		Player player = GameTestPlayers.makeServerMockPlayer(helper, GameType.SURVIVAL);
		Vec3 pos = Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(1, 2, 1)));
		player.moveTo(pos.x, pos.y, pos.z, 0.0F, 0.0F);
		player.setNoGravity(true);
		helper.assertTrue(helper.getLevel().addFreshEntity(player), "Could not add the test player");
		return player;
	}
}
