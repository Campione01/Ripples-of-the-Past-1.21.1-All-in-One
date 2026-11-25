package rotp.core.gametest;

import rotp.core.api.creature.ControlBand;
import rotp.core.api.creature.ControlHandle;
import rotp.core.api.creature.ControlSlot;
import rotp.core.api.creature.MobControl;
import rotp.core.api.creature.MoveDirective;
import rotp.core.api.creature.TargetDirective;
import rotp.core.core.JojoMod;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.WalkTarget;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.animal.axolotl.Axolotl;
import net.minecraft.world.entity.animal.goat.Goat;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Directives for mobs a brain drives, whose brain ignores goals: the directive is written into the memories the brain
 * acts on after the mob's tick, so a goat walks where it is sent and stays, an axolotl takes its target from it, and on
 * release a memory is cleared only if it still holds what the directive wrote.
 */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class MobControlBrainGameTests {
	private static final ResourceLocation KEY = JojoMod.resLoc("mob_control_brain_test");

	private MobControlBrainGameTests() {}

	@GameTest(template = "empty", batch = "jojo_ripples_mob_control_goat", timeoutTicks = 260)
	public static void aGoatWalksWhereItsDirectiveSendsItAndStays(GameTestHelper helper) {
		CreatureScene scene = CreatureScene.open(helper, 120);
		Goat goat = scene.mob(EntityType.GOAT, scene.at(0, 0), true);
		Vec3 point = scene.at(5, 0);
		ControlHandle move = MobControl.request(goat, ControlSlot.MOVE, ControlBand.ORDER,
				MoveDirective.to(point, 1.0D, 1.5D), KEY);
		double[] farthestAfterArrival = new double[1];
		helper.onEachTick(() -> {
			if (helper.getTick() > 160) {
				farthestAfterArrival[0] = Math.max(farthestAfterArrival[0],
						MobControlArbiterGameTests.horizontal(goat.position(), point));
			}
		});
		helper.runAtTickTime(160, () -> helper.assertTrue(MobControlArbiterGameTests.horizontal(goat.position(), point) <= 2.5D,
				"CREATURE: a goat sent by a directive is not at its point after 8 seconds: " + goat.position()));
		helper.runAtTickTime(200, () -> {
			helper.assertTrue(farthestAfterArrival[0] <= 3.0D,
					"CREATURE: a goat held at its point wandered " + farthestAfterArrival[0] + " blocks from it");
			move.release();
			helper.succeed();
		});
	}
	// a goat whose brain does not run: what changes its memories is the adapter alone
	@GameTest(template = "empty", batch = CreatureBondRelationGameTests.BATCH, timeoutTicks = 40)
	public static void aReleasedDirectiveClearsOnlyTheMemoryItWrote(GameTestHelper helper) {
		CreatureScene scene = CreatureScene.open(helper, 141);
		Goat ours = scene.mob(EntityType.GOAT, scene.at(0, 0), false);
		Goat foreign = scene.mob(EntityType.GOAT, scene.at(0, 4), false);
		ControlHandle oursMove = MobControl.request(ours, ControlSlot.MOVE, ControlBand.ORDER,
				MoveDirective.to(scene.at(6, 0), 1.0D, 1.0D), KEY);
		ControlHandle foreignMove = MobControl.request(foreign, ControlSlot.MOVE, ControlBand.ORDER,
				MoveDirective.to(scene.at(6, 4), 1.0D, 1.0D), KEY);
		WalkTarget other = new WalkTarget(scene.at(-6, 4), 1.0F, 0);
		helper.runAfterDelay(3, () -> {
			helper.assertTrue(ours.getBrain().getMemory(MemoryModuleType.WALK_TARGET).isPresent()
					&& foreign.getBrain().getMemory(MemoryModuleType.WALK_TARGET).isPresent(),
					"CREATURE: a directive was not written into a goat's walk target");
			foreign.getBrain().setMemory(MemoryModuleType.WALK_TARGET, other);
			oursMove.release();
			foreignMove.release();
		});
		helper.runAfterDelay(6, () -> {
			helper.assertTrue(ours.getBrain().getMemory(MemoryModuleType.WALK_TARGET).isEmpty(),
					"CREATURE: a released directive left the walk target it wrote");
			helper.assertTrue(foreign.getBrain().getMemory(MemoryModuleType.WALK_TARGET).orElse(null) == other,
					"CREATURE: a released directive cleared a walk target it had not written");
			helper.succeed();
		});
	}
	@GameTest(template = "empty", batch = "jojo_ripples_mob_control_axolotl", timeoutTicks = 80)
	public static void anAxolotlTakesItsAttackTargetFromTheDirective(GameTestHelper helper) {
		CreatureScene scene = CreatureScene.open(helper, 121);
		Axolotl axolotl = scene.mob(EntityType.AXOLOTL, scene.at(0, 0), true);
		Pig pig = scene.mob(EntityType.PIG, scene.at(2, 0), false);
		pig.setInvulnerable(true);
		ControlHandle target = MobControl.request(axolotl, ControlSlot.TARGET, ControlBand.ORDER, TargetDirective.of(pig), KEY);
		helper.runAfterDelay(6, () -> {
			LivingEntity held = axolotl.getBrain().getMemory(MemoryModuleType.ATTACK_TARGET).orElse(null);
			helper.assertTrue(held == pig, "CREATURE: an axolotl's attack target is not its directive's: " + held);
			target.release();
		});
		helper.runAfterDelay(10, () -> {
			helper.assertTrue(axolotl.getBrain().getMemory(MemoryModuleType.ATTACK_TARGET).isEmpty(),
					"CREATURE: the directive's attack target outlived its release");
			helper.succeed();
		});
	}
}
