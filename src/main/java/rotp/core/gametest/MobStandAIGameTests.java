package rotp.core.gametest;

import java.util.ArrayList;
import java.util.List;

import rotp.core.api.RotpAddonApi;
import rotp.core.api.creature.ControlSlot;
import rotp.core.api.creature.MobControl;
import rotp.core.api.creature.MobStandAI;
import rotp.core.api.creature.StandCombatControl;
import rotp.core.core.JojoMod;
import rotp.core.powersystem.standpower.StandPower;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.monster.piglin.Piglin;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * What a mob Stand AI asks at its think (MobStandAI; Maid in Heaven's needs N1-N3, N6, N7): the use policy (DENY over
 * ALLOW over PASS, nothing else asked under DENY), a Stand-only mob never moved or turned, a target supplier asked before
 * the mob's own and never written into it, a mob's own move taking the turn and holding it while busy; and a bonded
 * brain-driven mob with a Stand left to its own AI.
 */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class MobStandAIGameTests {
	private static final String BATCH = "jojo_ripples_mob_stand_ai";
	private static final ResourceLocation STAND = JojoMod.resLoc("the_world");
	private static final ResourceLocation SETTER = JojoMod.resLoc("mob_stand_ai_test");
	private static final ResourceLocation OTHER_SETTER = JojoMod.resLoc("mob_stand_ai_test_other");

	private MobStandAIGameTests() {}

	@GameTest(template = "empty", batch = BATCH)
	public static void aMobStandAIIsSteeredByPolicyTargetAndMoves(GameTestHelper helper) {
		CreatureScene scene = CreatureScene.open(helper, 190);
		helper.assertTrue(RotpAddonApi.supportsFeature(RotpAddonApi.FEATURE_MOB_STAND_AI_V1),
				"CREATURE: the core does not tell add-ons it has the mob Stand AI's hooks");
		Pig pig = scene.mob(EntityType.PIG, scene.at(0, 0), false);
		Zombie zombie = scene.mob(EntityType.ZOMBIE, scene.at(3, 0), false);
		Cow cow = scene.mob(EntityType.COW, scene.at(-3, 0), false);
		scene.mobStand(pig, STAND);
		helper.assertTrue(MobStandAI.think(pig, zombie) == MobStandAI.Think.PRESS && MobStandAI.use(pig) == MobStandAI.Use.PASS,
				"CREATURE: a mob with no settings did not press");

		// whom its Stands fight: the supplier's, never written into the mob
		MobStandAI.setTargetSupplier(pig, SETTER, mob -> cow);
		helper.assertTrue(MobStandAI.target(pig) == cow && pig.getTarget() == null,
				"CREATURE: a target supplier was not asked first, or was written into the mob");

		// a mob's own move, offered the target, takes the turn and holds it while busy
		List<String> asked = new ArrayList<>();
		int[] busy = {0};
		MobStandAI.setCombatMove(pig, SETTER, new MobStandAI.CombatMove() {
			private boolean taken;

			@Override
			public boolean claim(Mob mob, LivingEntity target) {
				asked.add(target.getType().getDescriptionId());
				if (!taken && target == cow) {
					taken = true;
					busy[0] = 2;
					return true;
				}
				return false;
			}

			@Override
			public boolean busy(Mob mob) {
				return busy[0]-- > 0;
			}
		});
		LivingEntity target = MobStandAI.target(pig);
		helper.assertTrue(MobStandAI.think(pig, target) == MobStandAI.Think.BUSY && MobStandAI.busy(pig)
				&& asked.equals(List.of("entity.minecraft.cow")), "CREATURE: a mob's move did not take the turn: " + asked);
		helper.assertTrue(MobStandAI.think(pig, target) == MobStandAI.Think.BUSY && asked.size() == 1,
				"CREATURE: a busy move's turn was given again: " + asked);
		helper.assertTrue(MobStandAI.think(pig, target) == MobStandAI.Think.PRESS && asked.size() == 2,
				"CREATURE: the presses did not come back once the move was done: " + asked);

		// DENY over ALLOW over PASS; under DENY nothing is asked
		MobStandAI.setUse(pig, SETTER, MobStandAI.Use.ALLOW);
		helper.assertTrue(MobStandAI.use(pig) == MobStandAI.Use.ALLOW, "CREATURE: an ALLOW was not kept");
		MobStandAI.setUse(pig, OTHER_SETTER, MobStandAI.Use.DENY);
		asked.clear();
		helper.assertTrue(MobStandAI.use(pig) == MobStandAI.Use.DENY && MobStandAI.think(pig, target) == MobStandAI.Think.DENIED
				&& asked.isEmpty() && !MobStandAI.busy(pig),
				"CREATURE: under DENY the Stand AI went on, or a move was asked: " + asked);
		MobStandAI.setUse(pig, OTHER_SETTER, MobStandAI.Use.PASS);
		MobStandAI.clear(pig, SETTER);
		helper.assertTrue(MobStandAI.use(pig) == MobStandAI.Use.PASS && MobStandAI.target(pig) == null,
				"CREATURE: a setter's settings were not taken back");

		// a Stand-only mob is never moved or turned; without it, a mob with no attack of its own is brought to its target
		MobStandAI.setCombat(pig, SETTER, MobStandAI.Combat.STAND_ONLY);
		helper.assertTrue(StandCombatControl.engage(pig, zombie, false, true) == StandCombatControl.Decision.NATIVE
				&& MobControl.current(pig, ControlSlot.MOVE) == null && MobControl.current(pig, ControlSlot.LOOK) == null,
				"CREATURE: a Stand-only mob was moved or turned for its Stand's fight");
		MobStandAI.setCombat(pig, SETTER, MobStandAI.Combat.PASS);
		helper.assertTrue(StandCombatControl.engage(pig, zombie, false, true) == StandCombatControl.Decision.APPROACH
				&& MobControl.current(pig, ControlSlot.MOVE) != null,
				"CREATURE premise: a pig with a Stand was not brought to its target");
		StandCombatControl.disengage(pig);
		helper.succeed();
	}

	/** Maid in Heaven's N6: a bonded brain-driven Stand user (a lifeform piglin standing in for a maid). */
	@GameTest(template = "empty", batch = BATCH, timeoutTicks = 120)
	public static void aBondedBrainMobWithAStandIsLeftToItsOwnAIWithoutAnOrder(GameTestHelper helper) {
		CreatureScene scene = CreatureScene.open(helper, 191);
		CreatureScene.TestPlayer owner = scene.player("BrainOwner", scene.at(-4, 0));
		StandPower ge = scene.goldExperience(owner, false);
		// brain-driven, with an attack target memory of its own, as a maid has
		Piglin piglin = scene.mob(EntityType.PIGLIN, scene.at(0, 0), true);
		piglin.setImmuneToZombification(true);
		scene.lifeform(ge, piglin);
		Zombie zombie = scene.mob(EntityType.ZOMBIE, scene.at(4, 3), false);
		scene.mobStand(piglin, STAND);
		MobStandAI.setCombat(piglin, SETTER, MobStandAI.Combat.STAND_ONLY);
		MobStandAI.setTargetSupplier(piglin, SETTER, mob -> zombie);
		helper.onEachTick(() -> {
			// what a Stand AI does every tick of a fight
			LivingEntity target = MobStandAI.target(piglin);
			MobStandAI.think(piglin, target);
			if (target != null) {
				StandCombatControl.engage(piglin, target, false, true);
			}
		});
		helper.runAfterDelay(60, () -> {
			for (ControlSlot slot : ControlSlot.values()) {
				helper.assertTrue(MobControl.current(piglin, slot) == null,
						"CREATURE: a Stand-only brain mob with no order got a " + slot + " directive: "
								+ MobControl.current(piglin, slot));
			}
			helper.assertTrue(!piglin.getBrain().hasMemoryValue(MemoryModuleType.ATTACK_TARGET)
					&& piglin.getTarget() == null,
					"CREATURE: a Stand-only brain mob's target or brain was written for its Stand's fight");
			helper.succeed();
		});
	}
}
