package rotp.core.gametest;

import rotp.core.core.JojoMod;
import rotp.core.impl.npc.rps.RockPaperScissorsKidEntity;
import rotp.core.impl.powers.vampirism.VampirismData;
import rotp.core.init.ModCustomStats;
import rotp.core.init.ModEntityTypes;
import rotp.core.init.ModStatusEffects;
import rotp.core.init.power.ModPlayerPowers;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.ability.input.AbilityInput;
import rotp.core.powersystem.ability.input.ActionInputBuffer.BufferingState;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.entityaction.netcode.SyncType;
import rotp.core.powersystem.playerpower.PlayerPower;
import rotp.core.subsystems.target.ActionTarget;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stats;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Who bleeds, and whom a vampire has drained as a person. The kid was a villager in 1.16.5. */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class VampireHumanVictimGameTests {
	private static final String BATCH = "rotp_vampire_human_victim";
	private static final short KEY = 74;

	private VampireHumanVictimGameTests() {}

	@GameTest(template = "empty", batch = BATCH)
	public static void theRockPaperScissorsKidHasAPersonsBlood(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		RockPaperScissorsKidEntity kid = helper.spawnWithNoFreeWill(ModEntityTypes.RPS_KID.get(), new BlockPos(1, 2, 2));
		helper.assertTrue(kid.addEffect(new MobEffectInstance(ModStatusEffects.BLEEDING, 100)) && kid.hasEffect(ModStatusEffects.BLEEDING),
				"The kid does not bleed");
		kid.removeEffect(ModStatusEffects.BLEEDING);
		kid.setHealth(1.0F);
		ServerPlayer vampire = scene.player(1.5, 2.0, 1.0);
		drainOnce(helper, vampire, kid);
		helper.assertTrue(kid.isDeadOrDying(), "The vampire's drain took no blood from the kid, health " + kid.getHealth());
		helper.assertTrue(people(vampire) == 1, "The drained kid counted as " + people(vampire) + " people");
		helper.succeed();
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void aDrainedCharacterIsADrainedPerson(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		LivingEntity character = helper.spawnWithNoFreeWill(ModEntityTypes.CHARACTER.get(), new BlockPos(1, 2, 2));
		character.setHealth(1.0F);
		ServerPlayer vampire = scene.player(1.5, 2.0, 1.0);
		drainOnce(helper, vampire, character);
		helper.assertTrue(character.isDeadOrDying() && people(vampire) == 1,
				"The drained character, health " + character.getHealth() + ", counted as " + people(vampire) + " people");
		helper.succeed();
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void aMannequinHasNoBlood(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		LivingEntity mannequin = helper.spawn(ModEntityTypes.MANNEQUIN.get(), new BlockPos(1, 2, 2));
		float health = mannequin.getHealth();
		ServerPlayer vampire = scene.player(1.5, 2.0, 1.0);
		drainOnce(helper, vampire, mannequin);
		helper.assertTrue(mannequin.isAlive() && mannequin.getHealth() == health && people(vampire) == 0,
				"A vampire drained a mannequin");
		mannequin.addEffect(new MobEffectInstance(ModStatusEffects.BLEEDING, 100));
		helper.assertTrue(!mannequin.hasEffect(ModStatusEffects.BLEEDING), "A mannequin bleeds");
		helper.succeed();
	}

	private static int people(ServerPlayer player) {
		return player.getStats().getValue(Stats.CUSTOM.get(ModCustomStats.VAMPIRE_PEOPLE_DRAINED));
	}

	/** The vampire presses and holds its own move at the target for one tick. */
	private static void drainOnce(GameTestHelper helper, ServerPlayer vampire, LivingEntity target) {
		PlayerPower power = PowerClass.PLAYER_POWER.attachGet(vampire);
		power.setPowerType(ModPlayerPowers.VAMPIRISM.get());
		VampirismData data = PlayerPower.getPowerData(vampire, ModPlayerPowers.VAMPIRISM).orElseThrow();
		data.setVampireFullPower(true, vampire);
		LivingComponentAction actions = LivingComponentAction.getComponent(vampire);
		Ability drain = power.getAbility("vampirism_blood_drain");
		helper.assertTrue(drain != null, "fixture: the vampire has no blood drain");
		try {
			actions.entityAim.setTarget(new ActionTarget(target));
			AbilityInput.keyPress(KEY, drain, vampire, null, InputMethod.HOLD, 0.0F, BufferingState.clickOnly(), drain.getAbilityId());
			actions.tick();
		}
		finally {
			AbilityInput.keyRelease(KEY, vampire);
			actions.entityAim.setTarget(ActionTarget.EMPTY);
			actions.setAction(null, vampire, SyncType.NO_SYNC);
		}
	}
}
