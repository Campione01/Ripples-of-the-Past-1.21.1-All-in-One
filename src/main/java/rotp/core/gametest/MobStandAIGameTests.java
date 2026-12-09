package rotp.core.gametest;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import rotp.core.api.RotpAddonApi;
import rotp.core.api.creature.ControlSlot;
import rotp.core.api.creature.CreatureOrders;
import rotp.core.api.creature.MobControl;
import rotp.core.api.creature.MobStandAI;
import rotp.core.api.creature.OrderParam;
import rotp.core.api.creature.StandCombatControl;
import rotp.core.api.stand.StandSummonCommandBlockers;
import rotp.core.core.JojoMod;
import rotp.core.impl.stands.goldexperience.GoldExperienceOrders;
import rotp.core.init.ModStatusEffects;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.ability.input.AbilityInput;
import rotp.core.powersystem.entityaction.EntityActionInputState.HeldInputEntry;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.subsystems.creature.OrderEngine;
import rotp.core.subsystems.target.ActionTarget;

import io.netty.buffer.Unpooled;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.Difficulty;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.monster.piglin.Piglin;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * What a mob Stand AI asks at its think (MobStandAI; Maid in Heaven's needs N1-N3, N6): the use policy (DENY over ALLOW
 * over PASS, the think stopped under DENY), a Stand-only mob never moved or turned, a target supplier asked before the
 * mob's own and never written into it; and a bonded brain-driven mob with a Stand left to its own AI.
 */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class MobStandAIGameTests {
	private static final String BATCH = "jojo_ripples_mob_stand_ai";
	private static final ResourceLocation STAND = JojoMod.resLoc("the_world");
	private static final ResourceLocation SETTER = JojoMod.resLoc("mob_stand_ai_test");
	private static final ResourceLocation OTHER_SETTER = JojoMod.resLoc("mob_stand_ai_test_other");
	private static final Set<UUID> REFUSED_SUMMONS = ConcurrentHashMap.newKeySet();

	static {
		// a summon key refused as D4C refuses an unconscious Love Train vessel's
		StandSummonCommandBlockers.register(JojoMod.resLoc("gametest_mob_stand_ai_summon_gate"),
				(user, power, summoning) -> summoning && REFUSED_SUMMONS.contains(user.getUUID()));
	}

	private MobStandAIGameTests() {}

	@GameTest(template = "empty", batch = BATCH)
	public static void aMobStandAIIsSteeredByPolicyAndTarget(GameTestHelper helper) {
		CreatureScene scene = CreatureScene.open(helper, 190);
		helper.assertTrue(RotpAddonApi.supportsFeature(RotpAddonApi.FEATURE_MOB_STAND_AI_V1),
				"CREATURE: the core does not tell add-ons it has the mob Stand AI's hooks");
		Pig pig = scene.mob(EntityType.PIG, scene.at(0, 0), false);
		Zombie zombie = scene.mob(EntityType.ZOMBIE, scene.at(3, 0), false);
		Cow cow = scene.mob(EntityType.COW, scene.at(-3, 0), false);
		scene.mobStand(pig, STAND);
		helper.assertTrue(MobStandAI.think(pig) == MobStandAI.Think.PRESS && MobStandAI.use(pig) == MobStandAI.Use.PASS,
				"CREATURE: a mob with no settings did not press");

		// whom its Stands fight: the supplier's, never written into the mob
		MobStandAI.setTargetSupplier(pig, SETTER, mob -> cow);
		helper.assertTrue(MobStandAI.target(pig) == cow && pig.getTarget() == null,
				"CREATURE: a target supplier was not asked first, or was written into the mob");

		// DENY over ALLOW over PASS; under DENY the think stops
		MobStandAI.setUse(pig, SETTER, MobStandAI.Use.ALLOW);
		helper.assertTrue(MobStandAI.use(pig) == MobStandAI.Use.ALLOW && MobStandAI.think(pig) == MobStandAI.Think.PRESS,
				"CREATURE: an ALLOW was not kept, or did not press");
		MobStandAI.setUse(pig, OTHER_SETTER, MobStandAI.Use.DENY);
		helper.assertTrue(MobStandAI.use(pig) == MobStandAI.Use.DENY && MobStandAI.think(pig) == MobStandAI.Think.DENIED,
				"CREATURE: under DENY the Stand AI went on");
		MobStandAI.setUse(pig, OTHER_SETTER, MobStandAI.Use.PASS);
		MobStandAI.clear(pig, SETTER);
		helper.assertTrue(MobStandAI.use(pig) == MobStandAI.Use.PASS && MobStandAI.target(pig) == null
				&& MobStandAI.think(pig) == MobStandAI.Think.PRESS,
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

	/**
	 * UF4-CG-D08: a mob whose summon a player's summon key would be refused (a summon blocker, a stun, its power) is held:
	 * its Stand AI is told so at its think and before it summons, and the core's own Stand Assault does not summon.
	 */
	@GameTest(template = "empty", batch = BATCH, timeoutTicks = 120)
	public static void aMobThatCannotSummonIsNotMadeToSummon(GameTestHelper helper) {
		CreatureScene scene = CreatureScene.open(helper, 192);
		helper.assertTrue(RotpAddonApi.supportsFeature(RotpAddonApi.FEATURE_MOB_STAND_AI_SUMMON_GATE_V1),
				"CREATURE: the core does not tell add-ons it gates a mob's summon");
		CreatureScene.TestPlayer owner = scene.player("GateOwner", scene.at(0, 0));
		StandPower ge = scene.goldExperience(owner, false);
		var wolf = scene.mob(EntityType.WOLF, scene.at(2, 0), false);
		StandPower stand = scene.mobStand(wolf, JojoMod.resLoc("crazy_diamond"));
		scene.lifeform(ge, wolf);
		Zombie zombie = scene.mob(EntityType.ZOMBIE, scene.at(6, 0), false);
		helper.assertTrue(MobStandAI.maySummon(wolf, stand) && MobStandAI.canUseStand(wolf)
				&& MobStandAI.think(wolf) == MobStandAI.Think.PRESS,
				"CREATURE premise: a free mob with a Stand may not summon it");
		REFUSED_SUMMONS.add(wolf.getUUID());
		try {
			helper.assertTrue(!MobStandAI.maySummon(wolf, stand) && !MobStandAI.canUseStand(wolf)
					&& MobStandAI.think(wolf) == MobStandAI.Think.HELD,
					"CREATURE: a mob whose summon is refused was not held");
			MobStandAI.setUse(wolf, SETTER, MobStandAI.Use.DENY);
			helper.assertTrue(MobStandAI.think(wolf) == MobStandAI.Think.DENIED, "CREATURE: DENY did not come first");
			MobStandAI.clear(wolf, SETTER);
			helper.assertTrue(CreatureOrders.issue(owner, wolf, GoldExperienceOrders.STAND_ASSAULT.get(),
					OrderParam.entity(zombie)).isOrdered(), "CREATURE premise: Stand Assault was not ordered");
			wolf.tickCount -= wolf.tickCount % 10;
			OrderEngine.tick(wolf);
			helper.assertTrue(!stand.isSummoned(), "CREATURE: Stand Assault summoned a Stand its user may not summon");
		}
		finally {
			REFUSED_SUMMONS.remove(wolf.getUUID());
		}
		// a stun (taken by a mob that has its AI: StunEffect refuses one that has none)
		wolf.setNoAi(false);
		helper.assertTrue(wolf.addEffect(new MobEffectInstance(ModStatusEffects.STUN, 100)),
				"CREATURE premise: the wolf could not be stunned");
		helper.assertTrue(!MobStandAI.maySummon(wolf, stand) && MobStandAI.think(wolf) == MobStandAI.Think.HELD,
				"CREATURE: a stunned mob was not held");
		wolf.removeEffect(ModStatusEffects.STUN);
		wolf.setNoAi(true);
		wolf.tickCount -= wolf.tickCount % 10;
		OrderEngine.tick(wolf);
		helper.assertTrue(MobStandAI.think(wolf) == MobStandAI.Think.PRESS && stand.isSummoned(),
				"CREATURE premise: Stand Assault did not summon once its user may");
		helper.succeed();
	}

	/**
	 * UF4-CG-D07: a Stand-only mob faces where its own AI says, as a maid at her work faces her owner. Its Stand aims on
	 * its own at the Stand AI's target and acts from the mob toward it: its punches and its barrage strike the target, and
	 * no player on the mob's look, its owner or one who never fought it, whatever the blow, until he fights its owner.
	 */
	@GameTest(template = "empty", batch = BATCH, timeoutTicks = 260)
	public static void aStandOnlyMobsStandFightsItsTargetNotWhatTheMobFaces(GameTestHelper helper) {
		CreatureScene scene = CreatureScene.open(helper, 201);
		helper.assertTrue(RotpAddonApi.supportsFeature(RotpAddonApi.FEATURE_MOB_STAND_AI_STAND_ONLY_AIM_V1),
				"CREATURE: the core does not tell add-ons a Stand-only mob's Stand aims on its own");
		helper.assertTrue(helper.getLevel().getDifficulty() != Difficulty.PEACEFUL,
				"CREATURE premise: a Peaceful world spares every player");
		CreatureScene.TestPlayer owner = scene.player("AimOwner", scene.at(2, 0));
		StandPower ge = scene.goldExperience(owner, false);
		CreatureScene.TestPlayer visitor = scene.player("AimVisitor", scene.at(4, 0));
		var wolf = scene.mob(EntityType.WOLF, scene.at(0, 0), false);
		StandPower power = scene.mobStand(wolf, JojoMod.resLoc("star_platinum"));
		scene.lifeform(ge, wolf);
		Zombie zombie = scene.mob(EntityType.ZOMBIE, scene.at(-2, 3), false);
		Vec3 zombieAt = zombie.position();
		// it faces its owner, the visitor past him on its look
		wolf.setYRot(-90.0F);
		wolf.setYHeadRot(-90.0F);
		wolf.yBodyRot = -90.0F;
		MobStandAI.setCombat(wolf, SETTER, MobStandAI.Combat.STAND_ONLY);
		MobStandAI.setTargetOverride(wolf, SETTER, mob -> zombie);
		scene.onClose(() -> MobStandAI.clear(wolf, SETTER));
		helper.assertTrue(power.getPowerType().summon(wolf, power) && power.getSummonedStandEntity() != null,
				"CREATURE premise: the wolf's Star Platinum did not come out");
		StandEntity stand = power.getSummonedStandEntity();
		stand.summonLockTicks = 0;
		stand.gradualSummonWeaknessTicks = 0;
		Ability punch = power.getAbility("punch");
		Ability barrage = power.getAbility("barrage");
		helper.assertTrue(punch != null && barrage != null, "CREATURE premise: Star Platinum has no punch or barrage");
		float ownerHealth = owner.getHealth();
		float visitorHealth = visitor.getHealth();
		double[] nearest = {Double.MAX_VALUE};
		int[] struck = new int[2];
		List<String> wrong = new ArrayList<>();
		scene.listen(LivingDamageEvent.Post.class, event -> {
			if (event.getNewDamage() <= 0) {
				return;
			}
			EntityActionInstance action = stand.getCurStandAction();
			if (event.getEntity() == zombie && action != null) {
				if (action.ability == punch) {
					struck[0]++;
				}
				else if (action.ability == barrage) {
					struck[1]++;
				}
			}
			else if (event.getEntity() == owner || event.getEntity() == visitor) {
				wrong.add(event.getEntity().getName().getString() + " " + event.getSource().getMsgId() + " "
						+ (action != null ? action.ability : null));
			}
		});
		HeldInputEntry[] held = {null};
		helper.onEachTick(() -> {
			if (stand.isRemoved()) {
				return;
			}
			// the zombie stays where it stands, whatever the blows
			zombie.setPos(zombieAt);
			zombie.setDeltaMovement(Vec3.ZERO);
			zombie.setHealth(zombie.getMaxHealth());
			// as the Stand AI aims its presses (Stand-Bearing Creatures' goal)
			LivingComponentAction.getComponent(wolf).entityAim.setTarget(new ActionTarget(zombie));
			LivingComponentAction.getComponent(stand).entityAim.setTarget(new ActionTarget(zombie));
			power.setStamina(power.getMaxStamina());
			EntityActionInstance action = stand.getCurStandAction();
			if (action != null) {
				nearest[0] = Math.min(nearest[0], stand.distanceTo(zombie));
			}
			else if (helper.getTick() < 100) {
				if (helper.getTick() % 10 == 0) {
					AbilityInput.keyPressMob(punch, wolf, new FriendlyByteBuf(Unpooled.EMPTY_BUFFER), InputMethod.CLICK);
				}
			}
			else if (held[0] == null) {
				held[0] = AbilityInput.keyPressMob(barrage, wolf, new FriendlyByteBuf(Unpooled.EMPTY_BUFFER), InputMethod.HOLD);
			}
		});
		helper.runAtTickTime(100, () -> {
			helper.assertTrue(nearest[0] < 2.6, "CREATURE: the Stand acted where the wolf faces, never nearer the zombie than "
					+ nearest[0] + " (punches on the zombie " + struck[0] + ", hurt players " + wrong + ")");
			helper.assertTrue(struck[0] > 0, "CREATURE: the Stand's punches never struck its AI's target");
			helper.assertTrue(stand.isAimedByMobAI() && stand.getMobAITarget() == zombie,
					"CREATURE: the Stand-only wolf's Stand was not aimed by its AI at the zombie");
		});
		helper.runAtTickTime(200, () -> {
			if (held[0] != null) {
				AbilityInput.keyRelease(held[0].keyId, wolf);
			}
			helper.assertTrue(struck[1] > 0, "CREATURE: the Stand's barrage never struck its AI's target");
			helper.assertTrue(wrong.isEmpty() && owner.getHealth() == ownerHealth && visitor.getHealth() == visitorHealth,
					"CREATURE: the Stand hurt its owner or a player who never fought the wolf: " + wrong);
			helper.assertTrue(!stand.canAttack(visitor), "CREATURE: the Stand may strike a player who never fought the wolf");
			helper.assertTrue(!visitor.hurt(helper.getLevel().damageSources().mobAttack(stand), 2.0F)
					&& visitor.getHealth() == visitorHealth, "CREATURE: a blow of the Stand hurt a player who never fought the wolf");
			// he hits its owner, PvP on
			helper.assertTrue(owner.hurt(helper.getLevel().damageSources().playerAttack(visitor), 1.0F),
					"CREATURE premise: the visitor's blow on the wolf's owner did not land");
			helper.assertTrue(stand.canAttack(visitor) && visitor.hurt(helper.getLevel().damageSources().mobAttack(stand), 2.0F),
					"CREATURE: the Stand still spared a player who fought the wolf");
			helper.succeed();
		});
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
			MobStandAI.think(piglin);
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
