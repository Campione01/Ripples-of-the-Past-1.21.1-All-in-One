package rotp.core.gametest;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import rotp.core.core.JojoMod;
import rotp.core.impl.powers.pillarman.PillarmanData;
import rotp.core.impl.powers.pillarman.PillarmanMode;
import rotp.core.impl.powers.pillarman.abilities.PillarmanUnnaturalAgilityAbility;
import rotp.core.impl.stands.goldexperience.GECreatedLifeformEffect;
import rotp.core.init.ModStatusEffects;
import rotp.core.init.power.ModPlayerPowers;
import rotp.core.init.power.ModStandAbilities;
import rotp.core.init.power.ModStands;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.ability.input.AbilityInput;
import rotp.core.powersystem.ability.input.ActionInputBuffer.BufferingState;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.playerpower.PlayerPower;
import rotp.core.powersystem.standpower.StandPower;

/**
 * Owner, 2026-12-31: whoever is frozen in stopped time neither evades nor strikes back, so the one who stopped it does
 * land the blow; both come back as time resumes.
 */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class StoppedTimeAnswersGameTests {
	private static final short KEY = 33;
	private static final int MIDNIGHT = 18000;

	private StoppedTimeAnswersGameTests() {}

	@GameTest(template = "empty", batch = GameTestBatches.TIME_STOP)
	public static void aFrozenLifeformTakesTheBlowItself(GameTestHelper helper) {
		try (StoppedTimeScene scene = new StoppedTimeScene(helper)) {
			ServerPlayer creator = scene.survivor(scene.high.add(0, 4, 0));
			ServerPlayer caster = scene.survivor(scene.high.add(3, 0, 0));
			Zombie striker = mover(scene, scene.high);
			Pig creature = scene.stillPig(scene.high.add(1.5, 0, 0));
			StandPower power = PowerClass.STAND.attachGet(creator);
			power.setStand(ModStands.GOLD_EXPERIENCE.get());
			GECreatedLifeformEffect lifeform = ModStandAbilities.EFFECT_GE_CREATED_LIFEFORM.get().create(scene.level);
			lifeform.setSourceItem(new ItemStack(Items.BRICK));
			lifeform.withTarget(creature);
			power.userStandEffects.addEffect(lifeform);

			scene.stopTimeOf(caster);
			helper.assertTrue(scene.moves(striker), "Fixture: the striker does not move in the stop");
			strike(striker, creature);
			helper.assertTrue(isUnhurt(striker) && !isUnhurt(creature),
					"The frozen creature turned the blow back: striker " + striker.getHealth() + ", creature " + creature.getHealth());

			scene.state.removeInstance(caster.getId());
			creature.setHealth(creature.getMaxHealth());
			strike(striker, creature);
			helper.assertTrue(!isUnhurt(striker) && isUnhurt(creature), "The creature did not turn the blow back as time resumed: striker "
					+ striker.getHealth() + ", creature " + creature.getHealth());
			power.userStandEffects.removeEffect(lifeform);
		}
		helper.succeed();
	}

	@GameTest(template = "empty", batch = GameTestBatches.TIME_STOP)
	public static void aFrozenPillarManDoesNotEvade(GameTestHelper helper) {
		try (StoppedTimeScene scene = new StoppedTimeScene(helper)) {
			scene.level.setDayTime(MIDNIGHT);
			scene.level.updateSkyBrightness();
			ServerPlayer caster = scene.survivor(scene.high.add(3, 0, 0));
			Zombie striker = mover(scene, scene.high);
			ServerPlayer pillarMan = scene.survivor(scene.high.add(1.5, 0, 0));
			PlayerPower power = PowerClass.PLAYER_POWER.attachGet(pillarMan);
			helper.assertTrue(power.trySetPowerType(ModPlayerPowers.PILLAR_MAN.get()), "Fixture: no pillar man");
			PillarmanData data = PlayerPower.getPowerData(pillarMan, ModPlayerPowers.PILLAR_MAN).orElseThrow();
			data.setEvolutionStage(2, pillarMan);
			data.setMode(PillarmanMode.NONE, pillarMan);
			data.setEnergy(pillarMan, 300F);
			pillarMan.setHealth(pillarMan.getMaxHealth());
			var agility = power.getAbility("pillarman_unnatural_agility");
			AbilityInput.keyPress(KEY, agility, pillarMan, null, InputMethod.HOLD, 0, BufferingState.clickOnly(), agility.getAbilityId());
			scene.tick(pillarMan, 3);
			EntityActionInstance action = LivingComponentAction.getCurEntityAction(pillarMan);
			helper.assertTrue(action != null && action.ability instanceof PillarmanUnnaturalAgilityAbility
					&& action.getPhase() == ActionPhase.PERFORM, "Fixture: the agility is not held");

			scene.stopTimeOf(caster);
			strike(striker, pillarMan);
			helper.assertTrue(isUnhurt(striker) && !isUnhurt(pillarMan), "The frozen pillar man evaded: striker "
					+ striker.getHealth() + ", pillar man " + pillarMan.getHealth());

			scene.state.removeInstance(caster.getId());
			pillarMan.setHealth(pillarMan.getMaxHealth());
			strike(striker, pillarMan);
			helper.assertTrue(isUnhurt(pillarMan), "The pillar man did not evade as time resumed: " + pillarMan.getHealth());
			AbilityInput.keyRelease(KEY, pillarMan);
		}
		helper.succeed();
	}

	// The test server lets no player hurt another, so a player's blow would land on nobody with or without an answer.
	private static Zombie mover(StoppedTimeScene scene, Vec3 at) {
		Zombie zombie = EntityType.ZOMBIE.create(scene.level);
		scene.enter(zombie, at);
		zombie.addEffect(new MobEffectInstance(ModStatusEffects.TIME_STOP, 1000));
		return zombie;
	}

	private static void strike(Zombie striker, LivingEntity target) {
		target.invulnerableTime = 0;
		striker.doHurtTarget(target);
	}

	private static boolean isUnhurt(LivingEntity body) {
		return body.getHealth() == body.getMaxHealth();
	}
}
