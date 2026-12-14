package rotp.core.gametest;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.LoggerContext;
import org.apache.logging.log4j.core.appender.AbstractAppender;
import org.apache.logging.log4j.core.config.Property;

import rotp.core.api.RotpAddonApi;
import rotp.core.api.creature.ControlSlot;
import rotp.core.api.creature.CreatureBonds;
import rotp.core.api.creature.CreatureOrders;
import rotp.core.api.creature.MobControl;
import rotp.core.api.creature.MobStandAI;
import rotp.core.api.creature.OrderParam;
import rotp.core.api.creature.Relation;
import rotp.core.api.creature.StandCombatControl;
import rotp.core.api.stand.StandSummonCommandBlocker;
import rotp.core.api.stand.StandSummonCommandBlockers;
import rotp.core.core.JojoMod;
import rotp.core.impl.powers.vampirism.entity.HungryZombieEntity;
import rotp.core.impl.stands.goldexperience.GoldExperienceOrders;
import rotp.core.impl.stands.magiciansred.MRFireballEntity;
import rotp.core.init.ModEntityTypes;
import rotp.core.init.power.ModPlayerPowers;
import rotp.core.init.ModStatusEffects;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.ability.input.AbilityInput;
import rotp.core.powersystem.entityaction.EntityActionInputState.HeldInputEntry;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.subsystems.creature.CreatureEvents;
import rotp.core.subsystems.creature.OrderEngine;
import rotp.core.subsystems.target.ActionTarget;

import io.netty.buffer.Unpooled;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.Difficulty;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.animal.Cat;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.monster.Husk;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.monster.piglin.Piglin;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.entity.projectile.Snowball;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.scores.PlayerTeam;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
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
	private static final AtomicInteger REFUSAL_MESSAGES = new AtomicInteger();
	private static final ResourceLocation FAILING_GATE = JojoMod.resLoc("gametest_mob_stand_ai_failing_gate");
	private static final Set<UUID> FAILING_SUMMONS = ConcurrentHashMap.newKeySet();
	/** How many ticks of its own a mob's Stand AI asks under a failing summon blocker. */
	private static final int FAILING_ASKS = 20;

	static {
		// an add-on's summon blocker that throws, for the mobs of one test only
		StandSummonCommandBlockers.register(FAILING_GATE, (user, power, summoning) -> {
			if (FAILING_SUMMONS.contains(user.getUUID())) {
				throw new IllegalStateException("gametest: a summon blocker that fails");
			}
			return false;
		});
		// a summon key refused as D4C refuses an unconscious Love Train vessel's; it counts the asks for its message
		StandSummonCommandBlockers.register(JojoMod.resLoc("gametest_mob_stand_ai_summon_gate"), new StandSummonCommandBlocker() {
			@Override
			public boolean isBlocked(LivingEntity user, StandPower power, boolean summoning) {
				return summoning && REFUSED_SUMMONS.contains(user.getUUID());
			}

			@Override
			public Component refusalMessage(LivingEntity user, StandPower power, boolean summoning) {
				REFUSAL_MESSAGES.incrementAndGet();
				return null;
			}
		});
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
			int asked = REFUSAL_MESSAGES.get();
			helper.assertTrue(!MobStandAI.maySummon(wolf, stand) && !MobStandAI.canUseStand(wolf)
					&& MobStandAI.think(wolf) == MobStandAI.Think.HELD,
					"CREATURE: a mob whose summon is refused was not held");
			// asked every tick, the gate asks no blocker for the message only a player's refused key shows
			helper.assertTrue(REFUSAL_MESSAGES.get() == asked,
					"CREATURE: the mob's summon gate asked a blocker for its message " + (REFUSAL_MESSAGES.get() - asked)
							+ " times");
			helper.assertTrue(StandSummonCommandBlockers.refusal(wolf, stand, true) != null && REFUSAL_MESSAGES.get() > asked,
					"CREATURE premise: the key's refusal did not ask the blocker for its message");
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
	 * its own at the Stand AI's target, whatever the mob's own aim, faces it and acts from the mob toward it: its punches
	 * and its barrage strike the target. Whatever the blow, it spares the players on the mob's look, its owner and one who
	 * never fought it until he fights its owner, the owner's pet and a neutral cow, not another monster. A punch thrown
	 * as the AI lets its target go ends toward that target.
	 */
	@GameTest(template = "empty", batch = BATCH, timeoutTicks = 320)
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
		// a husk, which daylight does not set on fire: only blows hurt it
		Husk husk = scene.mob(EntityType.HUSK, scene.at(-2, 3), false);
		Vec3 huskAt = husk.position();
		// another monster, out of the Stand's reach; the owner's cat; a cow
		Husk other = scene.mob(EntityType.HUSK, scene.at(3, -3), false);
		Cat cat = scene.tamed(EntityType.CAT, owner, scene.at(-1, -2), false);
		Cow cow = scene.mob(EntityType.COW, scene.at(1, -2), false);
		// it faces its owner, the visitor past him on its look
		wolf.setYRot(-90.0F);
		wolf.setYHeadRot(-90.0F);
		wolf.yBodyRot = -90.0F;
		MobStandAI.setCombat(wolf, SETTER, MobStandAI.Combat.STAND_ONLY);
		LivingEntity[] aiTarget = {husk};
		MobStandAI.setTargetOverride(wolf, SETTER, mob -> aiTarget[0]);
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
		double[] nearest = {Double.MAX_VALUE, Double.MAX_VALUE};
		float[] barrageTurn = {0};
		// once the AI let its target go: the ticks the Stand still acted, the least it stood toward the husk
		double[] afterLoss = {0, Double.MAX_VALUE};
		int[] struck = new int[2];
		List<String> wrong = new ArrayList<>();
		scene.listen(LivingDamageEvent.Post.class, event -> {
			if (event.getNewDamage() <= 0) {
				return;
			}
			EntityActionInstance action = stand.getCurStandAction();
			if (event.getEntity() == husk && action != null && event.getSource().getDirectEntity() == stand) {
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
			// the husk stays where it stands, whatever the blows
			husk.setPos(huskAt);
			husk.setDeltaMovement(Vec3.ZERO);
			husk.setHealth(husk.getMaxHealth());
			power.setStamina(power.getMaxStamina());
			EntityActionInstance action = stand.getCurStandAction();
			if (aiTarget[0] == null) {
				if (action != null) {
					afterLoss[0]++;
					afterLoss[1] = Math.min(afterLoss[1], toward(wolf, husk, stand));
				}
				return;
			}
			// the Stand AI aims the Stand (Stand-Bearing Creatures' goal); the wolf's own aim is on the other monster
			LivingComponentAction.getComponent(wolf).entityAim.setTarget(
					new ActionTarget(helper.getTick() < 200 ? other : husk));
			LivingComponentAction.getComponent(stand).entityAim.setTarget(new ActionTarget(husk));
			if (action != null) {
				int at = action.ability == barrage ? 1 : 0;
				nearest[at] = Math.min(nearest[at], stand.distanceTo(husk));
				if (action.ability == barrage) {
					barrageTurn[0] = Math.max(barrageTurn[0], Math.abs(Mth.wrapDegrees(stand.getYRot() - yawTo(stand, husk))));
				}
				else if (helper.getTick() > 200 && action.ability == punch) {
					// the AI lets its target go while the Stand punches it
					aiTarget[0] = null;
				}
			}
			else if (helper.getTick() < 100 || helper.getTick() > 200) {
				if (helper.getTick() % 10 == 0) {
					AbilityInput.keyPressMob(punch, wolf, new FriendlyByteBuf(Unpooled.EMPTY_BUFFER), InputMethod.CLICK);
				}
			}
			else if (held[0] == null) {
				held[0] = AbilityInput.keyPressMob(barrage, wolf, new FriendlyByteBuf(Unpooled.EMPTY_BUFFER), InputMethod.HOLD);
			}
		});
		helper.runAtTickTime(100, () -> {
			helper.assertTrue(nearest[0] < 2.6, "CREATURE: the Stand acted where the wolf faces, never nearer the husk than "
					+ nearest[0] + " (punches on the husk " + struck[0] + ", hurt players " + wrong + ")");
			helper.assertTrue(struck[0] > 0, "CREATURE: the Stand's punches never struck its AI's target");
			helper.assertTrue(stand.isAimedByMobAI() && stand.getMobAITarget() == husk,
					"CREATURE: the Stand-only wolf's Stand was not aimed by its AI at the husk");
		});
		helper.runAtTickTime(200, () -> {
			if (held[0] != null) {
				AbilityInput.keyRelease(held[0].keyId, wolf);
			}
			helper.assertTrue(struck[1] > 0,
					"CREATURE: the Stand's barrage never struck its AI's target, never nearer it than " + nearest[1]);
			helper.assertTrue(barrageTurn[0] <= 30.0F,
					"CREATURE: the Stand's barrage faced up to " + barrageTurn[0] + " degrees away from its AI's target");
			helper.assertTrue(wrong.isEmpty() && owner.getHealth() == ownerHealth && visitor.getHealth() == visitorHealth,
					"CREATURE: the Stand hurt its owner or a player who never fought the wolf: " + wrong);
			helper.assertTrue(!stand.canAttack(visitor), "CREATURE: the Stand may strike a player who never fought the wolf");
			helper.assertTrue(!visitor.hurt(helper.getLevel().damageSources().mobAttack(stand), 2.0F)
					&& visitor.getHealth() == visitorHealth, "CREATURE: a blow of the Stand hurt a player who never fought the wolf");
			for (LivingEntity spared : List.of(cat, cow)) {
				helper.assertTrue(!stand.canAttack(spared)
						&& !spared.hurt(helper.getLevel().damageSources().mobAttack(stand), 2.0F),
						"CREATURE: the Stand may strike " + spared.getName().getString() + ", the owner's pet or neutral to the wolf");
			}
			helper.assertTrue(stand.canAttack(other), "CREATURE: the Stand spares a monster that is not its AI's target");
			// he hits its owner, PvP on
			helper.assertTrue(owner.hurt(helper.getLevel().damageSources().playerAttack(visitor), 1.0F),
					"CREATURE premise: the visitor's blow on the wolf's owner did not land");
			helper.assertTrue(stand.canAttack(visitor) && visitor.hurt(helper.getLevel().damageSources().mobAttack(stand), 2.0F),
					"CREATURE: the Stand still spared a player who fought the wolf");
		});
		helper.runAtTickTime(300, () -> {
			helper.assertTrue(afterLoss[0] > 0, "CREATURE premise: the Stand threw no punch as its AI let its target go");
			helper.assertTrue(afterLoss[1] > 0.0D, "CREATURE: the punch the Stand threw as its AI let its target go turned to "
					+ "where the wolf faces, " + afterLoss[1] + " toward the husk");
			helper.succeed();
		});
	}

	/**
	 * A Stand-only mob's Stand spares a creature of a player its owner may not harm (PvP off, a team without friendly
	 * fire), as it spares that player, even the Stand AI's own target and the owner's own fight; but with PvP off it
	 * fights back a creature that hurt its side lately (OwnerCombatMemory#landedAttackRecently): the mob, its owner or
	 * another creature of his. One that hurt someone else only stays spared, and so does one whose blow on its side hurt
	 * no one: turned away by a hurt cooldown, or taken whole by Resistance. With PvP on a team mate's creature stays
	 * spared whatever it did, and any other player's is a monster like any other.
	 */
	@GameTest(template = "empty", batch = BATCH, timeoutTicks = 60)
	public static void aStandOnlyMobsStandSparesTheCreaturesOfAPlayerItsOwnerMayNotHarm(GameTestHelper helper) {
		CreatureScene scene = CreatureScene.open(helper, 202);
		var server = helper.getLevel().getServer();
		boolean pvp = server.isPvpAllowed();
		scene.onClose(() -> server.setPvpAllowed(pvp));
		server.setPvpAllowed(true);
		CreatureScene.TestPlayer owner = scene.player("SpareOwner", scene.at(2, 0));
		CreatureScene.TestPlayer stranger = scene.player("SpareStranger", scene.at(-4, 0));
		CreatureScene.TestPlayer bystander = scene.player("SpareBystander", scene.at(-4, 4));
		// tamed, not Gold Experience lifeforms: a blow on a lifeform is reflected and never lands
		var wolf = scene.mob(EntityType.WOLF, scene.at(0, 0), false);
		StandPower power = scene.mobStand(wolf, JojoMod.resLoc("star_platinum"));
		var cow = scene.mob(EntityType.WOLF, scene.at(1, 3), false);
		for (var pet : List.of(wolf, cow)) {
			pet.setTame(true, false);
			pet.setOwnerUUID(owner.getUUID());
		}
		// HungryZombieEntity.getOwner drops an owner who is not a vampire
		PowerClass.PLAYER_POWER.attachGet(stranger).setPowerType(ModPlayerPowers.VAMPIRISM.get());
		List<HungryZombieEntity> zombies = new ArrayList<>();
		for (int i = 0; i < 7; i++) {
			HungryZombieEntity zombie = scene.mob(ModEntityTypes.HUNGRY_ZOMBIE.get(), scene.at(-2, 2 * i - 4), false);
			zombie.setOwner(stranger);
			zombies.add(zombie);
		}
		HungryZombieEntity bitWolf = zombies.get(0), bitOwner = zombies.get(1), bitCow = zombies.get(2);
		HungryZombieEntity bitBystander = zombies.get(3), fought = zombies.get(4);
		HungryZombieEntity turnedAway = zombies.get(5), resisted = zombies.get(6);
		// an add-on answering the bite once it landed (MiH's retaliation at LivingDamageEvent.Post) already sees it
		List<Boolean> seenProtected = new ArrayList<>();
		Consumer<LivingDamageEvent.Post> answer = event -> {
			if (event.getEntity() == wolf && event.getSource().getEntity() == bitWolf) {
				seenProtected.add(CreatureBonds.isProtectedCreature(wolf, bitWolf));
			}
		};
		NeoForge.EVENT_BUS.addListener(EventPriority.HIGH, false, LivingDamageEvent.Post.class, answer);
		scene.onClose(() -> NeoForge.EVENT_BUS.unregister(answer));
		MobStandAI.setCombat(wolf, SETTER, MobStandAI.Combat.STAND_ONLY);
		MobStandAI.setTargetOverride(wolf, SETTER, mob -> fought);
		scene.onClose(() -> MobStandAI.clear(wolf, SETTER));
		helper.assertTrue(power.getPowerType().summon(wolf, power) && power.getSummonedStandEntity() != null,
				"CREATURE premise: the wolf's Star Platinum did not come out");
		StandEntity stand = power.getSummonedStandEntity();
		helper.runAtTickTime(2, () -> {
			helper.assertTrue(zombies.stream().allMatch(zombie -> CreatureBonds.isBondedTo(zombie, stranger.getUUID())),
					"CREATURE premise: a Hungry Zombie is not the stranger's");
			helper.assertTrue(stand.isAimedByMobAI() && stand.getMobAITarget() == fought,
					"CREATURE premise: the Stand is not aimed at the Hungry Zombie of the owner's fight");
			helper.assertTrue(stand.canAttack(bitWolf), "CREATURE: with PvP on the Stand spared another player's Hungry Zombie");
			server.setPvpAllowed(false);
			owner.pvp = false;
			// the Stand, aimed at it since tick 0 with PvP on, may have struck it already: its hurt cooldown would refuse
			// the owner's blow
			fought.invulnerableTime = 0;
			List<Boolean> landed = List.of(wolf.hurt(scene.mobAttack(bitWolf), 1.0F),
					owner.hurt(scene.mobAttack(bitOwner), 1.0F), cow.hurt(scene.mobAttack(bitCow), 1.0F),
					bystander.hurt(scene.mobAttack(bitBystander), 1.0F),
					fought.hurt(helper.getLevel().damageSources().playerAttack(owner), 1.0F));
			helper.assertTrue(!landed.contains(false), "CREATURE premise: a blow did not land (on the wolf, the owner, the "
					+ "other wolf, the bystander, the owner's on the zombie): " + landed);
			helper.assertTrue(seenProtected.equals(List.of(false)), "CREATURE: a handler of the landed bite on the wolf "
					+ "(LivingDamageEvent.Post, HIGH) found the Hungry Zombie that bit it protected still: " + seenProtected);
			// the wolf was bitten this tick: its hurt cooldown turns a bite no harder away
			boolean cooldownLet = wolf.hurt(scene.mobAttack(turnedAway), 1.0F);
			cow.invulnerableTime = 0;
			cow.addEffect(new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE, 100, 4));
			float cowHealth = cow.getHealth();
			cow.hurt(scene.mobAttack(resisted), 1.0F);
			helper.assertTrue(!cooldownLet && cow.getHealth() == cowHealth, "CREATURE premise: a bite in the wolf's hurt "
					+ "cooldown was let through (" + cooldownLet + "), or one on the other wolf with Resistance V took health");
			helper.assertTrue(CreatureBonds.relation(wolf, bitOwner) == Relation.HOSTILE
							&& CreatureBonds.relation(wolf, fought) == Relation.HOSTILE,
					"CREATURE premise: the Hungry Zombie that bit the owner or the owner's fight is not HOSTILE to the wolf");
			List<String> faults = new ArrayList<>();
			for (var bit : List.of(Map.entry("bit the wolf", bitWolf), Map.entry("bit its owner", bitOwner),
					Map.entry("bit the owner's other wolf", bitCow))) {
				List<String> wrong = answerFaults(helper, wolf, stand, bit.getValue(), true);
				if (!wrong.isEmpty()) {
					faults.add(bit.getKey() + " " + wrong);
				}
			}
			helper.assertTrue(faults.isEmpty(), "CREATURE: with PvP off the Stand does not fight back the Hungry Zombie of "
					+ "a player its owner may not harm that hurt its side: " + faults);
			List<String> spared = answerFaults(helper, wolf, stand, bitBystander, false);
			List<String> fight = answerFaults(helper, wolf, stand, fought, false);
			List<String> cooldown = answerFaults(helper, wolf, stand, turnedAway, false);
			List<String> resistance = answerFaults(helper, wolf, stand, resisted, false);
			helper.assertTrue(spared.isEmpty() && fight.isEmpty() && cooldown.isEmpty() && resistance.isEmpty(),
					"CREATURE: with PvP off the Stand may strike the Hungry Zombie of a player its owner may not harm that "
							+ "never hurt its side: bit a bystander " + spared + ", its AI's target and the owner's fight "
							+ fight + ", bit the wolf in its hurt cooldown " + cooldown
							+ ", bit the other wolf whose Resistance took it whole " + resistance);
			server.setPvpAllowed(true);
			owner.pvp = true;
			scene.team("stand_spares", false, owner, stranger);
			List<String> mate = answerFaults(helper, wolf, stand, bitOwner, false);
			helper.assertTrue(!owner.canHarmPlayer(stranger) && mate.isEmpty(),
					"CREATURE: with PvP on the Stand may strike the Hungry Zombie of its owner's team mate that bit its owner: "
							+ mate);
			helper.succeed();
		});
	}

	// what fails in the Stand's answer to a creature: struck (not protected, may be struck and attacked, hurt by a
	// blow), or spared (the other way round)
	private static List<String> answerFaults(GameTestHelper helper, Mob mob, StandEntity stand, LivingEntity creature,
			boolean struck) {
		List<String> faults = new ArrayList<>();
		if (CreatureBonds.isProtectedCreature(mob, creature) == struck) {
			faults.add(struck ? "protected" : "not protected");
		}
		if (MobStandAI.mayStandStrike(mob, creature) != struck) {
			faults.add(struck ? "may not be struck" : "may be struck");
		}
		if (stand.canAttack(creature) != struck) {
			faults.add(struck ? "not attackable" : "attackable");
		}
		float health = creature.getHealth();
		creature.invulnerableTime = 0;
		boolean hurt = creature.hurt(helper.getLevel().damageSources().mobAttack(stand), 2.0F)
				&& creature.getHealth() < health;
		if (hurt != struck) {
			faults.add(struck ? "unhurt by a blow" : "hurt by a blow");
		}
		creature.setHealth(health);
		creature.invulnerableTime = 0;
		return faults;
	}

	/**
	 * A Stand-only mob's Stand spares the creature of its owner's team mate (a team without friendly fire, PvP on) while
	 * that player is away, dead on his death screen or logged out, as it does while he is there: the scoreboard knows his
	 * team by his name. The creature is its FRIEND then too. A team with friendly fire protects no away mate's creature.
	 */
	@GameTest(template = "empty", batch = BATCH, timeoutTicks = 60)
	public static void aStandOnlyMobsStandSparesTheCreaturesOfItsOwnersTeamMateWhileHeIsAway(GameTestHelper helper) {
		CreatureScene scene = CreatureScene.open(helper, 205);
		CreatureScene.TestPlayer owner = scene.player("AwayOwner", scene.at(2, 0));
		StandPower ge = scene.goldExperience(owner, false);
		CreatureScene.TestPlayer mate = scene.player("AwayMate", scene.at(-4, 0));
		var wolf = scene.mob(EntityType.WOLF, scene.at(0, 0), false);
		StandPower power = scene.mobStand(wolf, JojoMod.resLoc("star_platinum"));
		scene.lifeform(ge, wolf);
		// HungryZombieEntity.getOwner drops an owner who is not a vampire
		PowerClass.PLAYER_POWER.attachGet(mate).setPowerType(ModPlayerPowers.VAMPIRISM.get());
		HungryZombieEntity zombie = scene.mob(ModEntityTypes.HUNGRY_ZOMBIE.get(), scene.at(-2, 0), false);
		zombie.setOwner(mate);
		PlayerTeam team = scene.team("away_mate", false, owner, mate);
		// the server keeps the name of a player who was on (CreatureOwnerNames)
		CreatureEvents.onLoggedIn(new PlayerEvent.PlayerLoggedInEvent(mate));
		MobStandAI.setCombat(wolf, SETTER, MobStandAI.Combat.STAND_ONLY);
		MobStandAI.setTargetOverride(wolf, SETTER, mob -> zombie);
		scene.onClose(() -> MobStandAI.clear(wolf, SETTER));
		var server = helper.getLevel().getServer();
		boolean pvp = server.isPvpAllowed();
		server.setPvpAllowed(true);
		scene.onClose(() -> server.setPvpAllowed(pvp));
		helper.assertTrue(power.getPowerType().summon(wolf, power) && power.getSummonedStandEntity() != null,
				"CREATURE premise: the wolf's Star Platinum did not come out");
		StandEntity stand = power.getSummonedStandEntity();
		helper.runAtTickTime(2, () -> {
			helper.assertTrue(CreatureBonds.isBondedTo(zombie, mate.getUUID()),
					"CREATURE premise: the Hungry Zombie is not the mate's");
			helper.assertTrue(stand.isAimedByMobAI() && stand.getMobAITarget() == zombie,
					"CREATURE premise: the Stand is not aimed at the Hungry Zombie");
			List<String> there = spareFaults(helper, wolf, stand, zombie);
			helper.assertTrue(there.isEmpty(),
					"CREATURE premise: the Stand may strike the Hungry Zombie of its owner's team mate who is there: " + there);
			mate.setHealth(0.0F);
			boolean deadAway = CreatureBonds.ownerEntity(helper.getLevel(), mate.getUUID()) == null;
			List<String> dead = spareFaults(helper, wolf, stand, zombie);
			mate.setHealth(mate.getMaxHealth());
			helper.assertTrue(deadAway, "CREATURE premise: a mate dead on his death screen is still found");
			mate.discard();
			helper.assertTrue(CreatureBonds.ownerEntity(helper.getLevel(), mate.getUUID()) == null,
					"CREATURE premise: a mate who logged out is still found");
			List<String> loggedOut = spareFaults(helper, wolf, stand, zombie);
			helper.assertTrue(dead.isEmpty() && loggedOut.isEmpty(),
					"CREATURE: the Stand may strike the Hungry Zombie of its owner's team mate while he is away (PvP on, no "
							+ "friendly fire): dead on his death screen " + dead + ", logged out " + loggedOut);
			team.setAllowFriendlyFire(true);
			helper.assertTrue(!CreatureBonds.isProtectedCreature(wolf, zombie),
					"CREATURE: a team with friendly fire protected the Hungry Zombie of an away team mate");
			helper.succeed();
		});
	}

	// what fails in the Stand's sparing of a creature: it must be protected, a friend, no target and unhurt by a blow
	private static List<String> spareFaults(GameTestHelper helper, Mob mob, StandEntity stand, LivingEntity creature) {
		List<String> faults = new ArrayList<>();
		if (!CreatureBonds.isProtectedCreature(mob, creature)) {
			faults.add("not protected");
		}
		Relation relation = CreatureBonds.relation(mob, creature);
		if (!relation.isFriendly()) {
			faults.add("relation " + relation);
		}
		if (MobStandAI.mayStandStrike(mob, creature)) {
			faults.add("may be struck");
		}
		float health = creature.getHealth();
		creature.invulnerableTime = 0;
		if (creature.hurt(helper.getLevel().damageSources().mobAttack(stand), 2.0F) || creature.getHealth() < health) {
			faults.add("hurt by a blow");
		}
		creature.setHealth(health);
		creature.invulnerableTime = 0;
		return faults;
	}

	/**
	 * A summon blocker that throws refuses nothing and holds no mob (StandSummonCommandBlockers#isRefused): the mob's
	 * Stand AI, asking on every tick of its own, goes on, Stand Assault still summons, and the server log gets the
	 * blocker's failure once, not once an ask.
	 */
	@GameTest(template = "empty", batch = BATCH, timeoutTicks = 120)
	public static void aSummonBlockerThatFailsHoldsNoMobAndIsLoggedOnce(GameTestHelper helper) {
		CreatureScene scene = CreatureScene.open(helper, 206);
		CreatureScene.TestPlayer owner = scene.player("FailingGateOwner", scene.at(0, 0));
		StandPower ge = scene.goldExperience(owner, false);
		var wolf = scene.mob(EntityType.WOLF, scene.at(2, 0), true);
		StandPower stand = scene.mobStand(wolf, JojoMod.resLoc("crazy_diamond"));
		scene.lifeform(ge, wolf);
		Zombie zombie = scene.mob(EntityType.ZOMBIE, scene.at(6, 0), false);
		LogCapture log = LogCapture.open();
		scene.onClose(log::close);
		String failure = "Stand summon command blocker " + FAILING_GATE + " failed";
		helper.assertTrue(log.sees("gametest: the mob Stand AI log probe " + wolf.getUUID()),
				"CREATURE premise: the test does not see the server log");
		// what a Stand AI asks on every tick of its mob's, from within the mob's own AI
		List<MobStandAI.Think> thoughts = Collections.synchronizedList(new ArrayList<>());
		wolf.goalSelector.addGoal(0, new Goal() {
			{
				setFlags(EnumSet.noneOf(Goal.Flag.class));
			}

			@Override
			public boolean canUse() {
				return FAILING_SUMMONS.contains(wolf.getUUID());
			}

			@Override
			public boolean requiresUpdateEveryTick() {
				return true;
			}

			@Override
			public void tick() {
				if (thoughts.size() < FAILING_ASKS) {
					thoughts.add(MobStandAI.maySummon(wolf, stand) ? MobStandAI.think(wolf) : MobStandAI.Think.HELD);
				}
			}
		});
		FAILING_SUMMONS.add(wolf.getUUID());
		scene.onClose(() -> FAILING_SUMMONS.remove(wolf.getUUID()));
		helper.runAfterDelay(FAILING_ASKS + 20, () -> {
			helper.assertTrue(thoughts.size() == FAILING_ASKS && thoughts.stream().allMatch(MobStandAI.Think.PRESS::equals)
					&& wolf.isAlive() && !wolf.isRemoved(),
					"CREATURE: under a summon blocker that fails the wolf's Stand AI did not go on asking: " + thoughts.size()
							+ " of " + FAILING_ASKS + " ticks, " + thoughts);
			helper.assertTrue(CreatureOrders.issue(owner, wolf, GoldExperienceOrders.STAND_ASSAULT.get(),
					OrderParam.entity(zombie)).isOrdered(), "CREATURE premise: Stand Assault was not ordered");
			wolf.tickCount -= wolf.tickCount % 10;
			OrderEngine.tick(wolf);
			helper.assertTrue(stand.isSummoned(), "CREATURE: a summon blocker that fails held Stand Assault's summon");
			long logged = log.count(failure);
			helper.assertTrue(logged == 1, "CREATURE: a summon blocker that fails was logged " + logged + " times for "
					+ thoughts.size() + " ticks of a mob's Stand AI, not once");
			helper.succeed();
		});
	}

	/**
	 * UF4-CG-D07: what a Stand-only mob's Stand shoots passes the players it spares on the way to the Stand AI's target:
	 * its owner and a player who never fought it are neither hurt nor set on fire by Magician's Red's fireball, which
	 * burns the husk behind them, nor by a burning arrow shot by a projectile of the Stand's, a hit the core traces back
	 * to the Stand; such an arrow still strikes the husk.
	 */
	@GameTest(template = "empty", batch = BATCH, timeoutTicks = 120)
	public static void aStandOnlyMobsStandShootsPastThePlayersItSpares(GameTestHelper helper) {
		CreatureScene scene = CreatureScene.open(helper, 203);
		helper.assertTrue(helper.getLevel().getDifficulty() != Difficulty.PEACEFUL,
				"CREATURE premise: a Peaceful world spares every player");
		CreatureScene.TestPlayer owner = scene.player("ShotOwner", scene.at(-1, 0));
		StandPower ge = scene.goldExperience(owner, false);
		CreatureScene.TestPlayer visitor = scene.player("ShotVisitor", scene.at(1, 0));
		var wolf = scene.mob(EntityType.WOLF, scene.at(-4, 0), false);
		StandPower power = scene.mobStand(wolf, JojoMod.resLoc("magicians_red"));
		scene.lifeform(ge, wolf);
		Husk husk = scene.mob(EntityType.HUSK, scene.at(4, 0), false);
		MobStandAI.setCombat(wolf, SETTER, MobStandAI.Combat.STAND_ONLY);
		MobStandAI.setTargetOverride(wolf, SETTER, mob -> husk);
		scene.onClose(() -> MobStandAI.clear(wolf, SETTER));
		helper.assertTrue(power.getPowerType().summon(wolf, power) && power.getSummonedStandEntity() != null,
				"CREATURE premise: the wolf's Magician's Red did not come out");
		StandEntity stand = power.getSummonedStandEntity();
		List<String> wrong = new ArrayList<>();
		int[] arrowsOnHusk = {0};
		scene.listen(LivingDamageEvent.Post.class, event -> {
			if (event.getNewDamage() <= 0) {
				return;
			}
			if (event.getEntity() == owner || event.getEntity() == visitor) {
				Entity direct = event.getSource().getDirectEntity();
				wrong.add(event.getEntity().getName().getString() + " " + event.getSource().getMsgId() + " "
						+ (direct != null ? EntityType.getKey(direct.getType()) : null));
			}
			else if (event.getEntity() == husk && event.getSource().getDirectEntity() instanceof AbstractArrow) {
				arrowsOnHusk[0]++;
			}
		});
		helper.runAtTickTime(3, () -> {
			helper.assertTrue(stand.isAimedByMobAI() && stand.getMobAITarget() == husk,
					"CREATURE premise: the Stand is not aimed by its mob's AI at the husk");
			MRFireballEntity fireball = new MRFireballEntity(stand, helper.getLevel());
			fireball.setPos(scene.at(-3, 0).add(0.0D, 1.0D, 0.0D));
			fireball.shoot(1.0D, 0.0D, 0.0D, 0.8F, 0.0F);
			helper.assertTrue(helper.getLevel().addFreshEntity(fireball), "CREATURE premise: the fireball was not shot");
		});
		helper.runAtTickTime(30, () -> {
			helper.assertTrue(husk.getHealth() < husk.getMaxHealth() || husk.isOnFire(),
					"CREATURE: Magician's Red's fireball did not pass the players on its way to the husk");
			helper.assertTrue(wrong.isEmpty() && !owner.isOnFire() && !visitor.isOnFire(),
					"CREATURE: Magician's Red's fireball hurt or burnt a player its Stand spares: " + wrong + ", burning "
							+ owner.isOnFire() + "/" + visitor.isOnFire());
			husk.clearFire();
			husk.setHealth(husk.getMaxHealth());
			// a projectile of the Stand's that shoots an arrow of its own
			Snowball relay = new Snowball(helper.getLevel(), stand);
			relay.setPos(scene.at(-4, -3).add(0.0D, 3.0D, 0.0D));
			relay.setNoGravity(true);
			relay.setDeltaMovement(Vec3.ZERO);
			helper.assertTrue(helper.getLevel().addFreshEntity(relay), "CREATURE premise: the relay was not added");
			for (LivingEntity aim : List.of(owner, visitor, husk)) {
				Arrow arrow = EntityType.ARROW.create(helper.getLevel());
				helper.assertTrue(arrow != null, "CREATURE premise: no arrow");
				arrow.setOwner(relay);
				arrow.setPos(aim.getX(), aim.getY() + 1.0D, aim.getZ() - 2.0D);
				arrow.igniteForSeconds(100.0F);
				arrow.shoot(0.0D, 0.0D, 1.0D, 1.5F, 0.0F);
				helper.assertTrue(helper.getLevel().addFreshEntity(arrow), "CREATURE premise: an arrow was not shot");
			}
		});
		helper.runAtTickTime(60, () -> {
			helper.assertTrue(arrowsOnHusk[0] > 0, "CREATURE premise: an arrow shot by what the Stand shot missed the husk");
			helper.assertTrue(wrong.isEmpty() && !owner.isOnFire() && !visitor.isOnFire(),
					"CREATURE: an arrow shot by what the Stand shot hurt or burnt a player its Stand spares: " + wrong
							+ ", burning " + owner.isOnFire() + "/" + visitor.isOnFire());
			helper.succeed();
		});
	}

	/** The messages the server log gets while it is open; taken off again on close. */
	private static final class LogCapture implements AutoCloseable {
		private final List<String> lines = Collections.synchronizedList(new ArrayList<>());
		private final LoggerContext context = (LoggerContext) LogManager.getContext(JojoMod.class.getClassLoader(), false);
		private final AbstractAppender appender = new AbstractAppender("mob-stand-ai-blocker-capture", null, null, true,
				Property.EMPTY_ARRAY) {
			@Override
			public void append(LogEvent event) {
				lines.add(event.getMessage().getFormattedMessage());
			}
		};

		static LogCapture open() {
			LogCapture capture = new LogCapture();
			capture.appender.start();
			capture.context.getConfiguration().getRootLogger().addAppender(capture.appender, Level.INFO, null);
			capture.context.updateLoggers();
			return capture;
		}

		boolean sees(String probe) {
			JojoMod.getLogger().info(probe);
			return lines.contains(probe);
		}

		long count(String start) {
			synchronized (lines) {
				return lines.stream().filter(line -> line.startsWith(start)).count();
			}
		}

		@Override
		public void close() {
			context.getConfiguration().getRootLogger().removeAppender(appender.getName());
			appender.stop();
			context.updateLoggers();
		}
	}

	// the yaw that faces the entity from the Stand, as a mob turns to look at it
	private static float yawTo(Entity from, Entity to) {
		return (float) (Mth.atan2(to.getZ() - from.getZ(), to.getX() - from.getX()) * Mth.RAD_TO_DEG) - 90.0F;
	}

	// how far the Stand stands out from its user toward the entity, across the ground
	private static double toward(Entity user, Entity entity, Entity stand) {
		Vec3 way = entity.position().subtract(user.position()).multiply(1, 0, 1).normalize();
		return stand.position().subtract(user.position()).multiply(1, 0, 1).dot(way);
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
