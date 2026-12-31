package rotp.core.gametest;

import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import rotp.core.core.JojoMod;
import rotp.core.init.ModStatusEffects;

/**
 * Owner, 2026-12-31: in stopped time fire and the frost of powder snow rest for whoever moves in it, and go on as time
 * resumes.
 */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class StoppedTimeSurroundingsGameTests {
	private StoppedTimeSurroundingsGameTests() {}

	@GameTest(template = "empty", batch = GameTestBatches.TIME_STOP)
	public static void fireOnWhoeverMovesRestsAndBurnsOnAfterTheStop(GameTestHelper helper) {
		try (StoppedTimeScene scene = new StoppedTimeScene(helper)) {
			ServerPlayer caster = scene.survivor(scene.high);
			Pig creature = scene.stillPig(scene.high.add(3, 0, 0));
			creature.addEffect(new MobEffectInstance(ModStatusEffects.TIME_STOP, 1000));
			scene.stopTimeOf(caster);
			helper.assertTrue(scene.moves(creature), "Fixture: the creature does not move in the stop");
			for (LivingEntity body : List.of(caster, creature)) {
				body.setRemainingFireTicks(100);
				scene.tick(body, 45);
				helper.assertTrue(body.getHealth() == body.getMaxHealth() && body.getRemainingFireTicks() == 100,
						"Fire went on in the stop: ticks " + body.getRemainingFireTicks() + ", health " + body.getHealth());
			}
			scene.state.removeInstance(caster.getId());
			for (LivingEntity body : List.of(caster, creature)) {
				scene.tick(body, 21);
				helper.assertTrue(body.getHealth() == body.getMaxHealth() - 2.0F && body.getRemainingFireTicks() == 79,
						"Fire did not burn on after the stop: ticks " + body.getRemainingFireTicks() + ", health " + body.getHealth());
			}
		}
		helper.succeed();
	}

	@GameTest(template = "empty", batch = GameTestBatches.TIME_STOP)
	public static void fireAndLavaNeitherHurtNorKindleWhoeverStepsInUntilTimeResumes(GameTestHelper helper) {
		for (Block burns : List.of(Blocks.FIRE, Blocks.SOUL_FIRE, Blocks.LAVA, Blocks.CAMPFIRE, Blocks.MAGMA_BLOCK)) {
			try (StoppedTimeScene scene = new StoppedTimeScene(helper)) {
				ServerPlayer mover = scene.survivor(scene.high);
				BlockPos feet = mover.blockPosition();
				// fire goes out without something under it
				scene.put(feet.below(), burns == Blocks.SOUL_FIRE ? Blocks.SOUL_SOIL : Blocks.STONE);
				scene.put(burns == Blocks.MAGMA_BLOCK ? feet.below() : feet, burns);
				helper.assertTrue(scene.level.getBlockState(burns == Blocks.MAGMA_BLOCK ? feet.below() : feet).is(burns),
						"Fixture: " + burns.getName().getString() + " did not stay");
				scene.stopTimeOf(mover);
				for (int tick = 0; tick < 30; tick++) {
					pressDown(scene, mover);
				}
				helper.assertTrue(mover.getHealth() == mover.getMaxHealth() && mover.getRemainingFireTicks() <= 0,
						burns.getName().getString() + " burned in the stop: ticks " + mover.getRemainingFireTicks() + ", health "
								+ mover.getHealth());
				scene.state.removeInstance(mover.getId());
				pressDown(scene, mover);
				helper.assertTrue(mover.getHealth() < mover.getMaxHealth()
								&& (burns != Blocks.LAVA || mover.getRemainingFireTicks() > 0),
						burns.getName().getString() + " did not burn whoever still stood in it as time resumed");
			}
		}
		helper.succeed();
	}

	@GameTest(template = "empty", batch = GameTestBatches.TIME_STOP)
	public static void powderSnowChillsNobodyWhoMovesUntilTimeResumes(GameTestHelper helper) {
		try (StoppedTimeScene scene = new StoppedTimeScene(helper)) {
			ServerPlayer mover = scene.survivor(scene.high);
			scene.put(mover.blockPosition(), Blocks.POWDER_SNOW);
			scene.stopTimeOf(mover);
			mover.setTicksFrozen(50);
			scene.tick(mover, 30);
			helper.assertTrue(mover.getTicksFrozen() == 50, "The frost moved in the stop: " + mover.getTicksFrozen());
			int full = mover.getTicksRequiredToFreeze();
			mover.setTicksFrozen(full);
			scene.tick(mover, 80);
			helper.assertTrue(mover.getHealth() == mover.getMaxHealth() && mover.getTicksFrozen() == full,
					"Frostbite hurt in the stop: health " + mover.getHealth() + ", frost " + mover.getTicksFrozen());
			scene.state.removeInstance(mover.getId());
			mover.setTicksFrozen(50);
			scene.tick(mover, 1);
			helper.assertTrue(mover.getTicksFrozen() == 51, "The snow did not chill as time resumed: " + mover.getTicksFrozen());
			mover.setTicksFrozen(full);
			scene.tick(mover, 80);
			helper.assertTrue(mover.getHealth() < mover.getMaxHealth(), "Frostbite did not hurt as time resumed");
		}
		helper.succeed();
	}

	// a step onto the block, which magma asks for
	private static void pressDown(StoppedTimeScene scene, ServerPlayer mover) {
		mover.setDeltaMovement(0, -0.1, 0);
		scene.tick(mover, 1);
	}
}
