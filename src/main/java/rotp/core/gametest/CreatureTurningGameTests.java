package rotp.core.gametest;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;

import rotp.core.JojoModConfig;
import rotp.core.api.history.AreaHistory;
import rotp.core.api.history.AreaPlan;
import rotp.core.api.history.AreaRefusal;
import rotp.core.api.history.AreaRules;
import rotp.core.api.history.AreaWritten;
import rotp.core.api.history.RewindRequest;
import rotp.core.api.history.WholeWorldRequest;
import rotp.core.api.history.WholeWorldSession;
import rotp.core.api.time.TimeImmunities;
import rotp.core.core.JojoMod;
import rotp.core.impl.powers.vampirism.entity.HungryZombieEntity;
import rotp.core.impl.stands.boyiiman.BoyIIManStandPartTakenEffect;
import rotp.core.impl.stands.goldexperience.GECreatedLifeformEffect;
import rotp.core.impl.stands.goldexperience.GETransformationEntity;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.init.ModEntityTypes;
import rotp.core.init.ModItems;
import rotp.core.init.power.ModStandAbilities;
import rotp.core.init.power.ModStands;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandInstance.StandPart;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.EntityStandType;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.powersystem.standpower.type.StandType;
import rotp.core.subsystems.ServerDuplicateCounter.StandHolders;
import rotp.core.subsystems.entity_grab.LivingComponentGrab;
import rotp.core.subsystems.history.world.LoadedChunks;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Drowned;
import net.minecraft.world.entity.monster.Husk;
import net.minecraft.world.entity.monster.Skeleton;
import net.minecraft.world.entity.monster.Stray;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.monster.ZombieVillager;
import net.minecraft.world.entity.monster.ZombifiedPiglin;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.EventHooks;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * A creature that turns into another kind goes on with its Stand: in each scene there is exactly one such Stand after it,
 * with one user, and none on the ground, whatever turned the creature and whatever takes the turn back.
 */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CreatureTurningGameTests {
	private static final String BATCH = "jojo_ripples_creature_turning_";
	private static final ResourceLocation LOOK = JojoMod.resLoc("gametest_turning_look");
	private static final int LEVEL = 2;
	/** By then the new Stand's data has ticked once, and is as it stays. */
	private static final int GROWN_TICKS = 2;
	private static final double AROUND_BLOCKS = 12.0;
	private static final int SAVED_LANE = 54;
	private static final String PROOF = "rotp_gametest_turning_proof";

	private final WorldHistoryScene scene;
	private final GameTestHelper helper;

	static {
		TimeImmunities.register(JojoMod.resLoc("gametest_creature_turning"), (entity, question, point, rewinder) ->
				question == TimeImmunities.Question.EXEMPT_FROM_REWIND && entity.getTags().contains(PROOF));
	}

	/** No rewind that respects time immunities reaches it from here on. */
	static void makeProof(Entity being) {
		being.addTag(PROOF);
	}

	private CreatureTurningGameTests(GameTestHelper helper) {
		this.helper = helper;
		this.scene = new WorldHistoryScene(helper);
		scene.floor(2);
		Difficulty before = scene.level.getDifficulty();
		// on this one a bite always turns a villager
		scene.server.setDifficulty(Difficulty.HARD, true);
		scene.afterTest(() -> scene.server.setDifficulty(before, true));
		StandHolders record = StandHolders.get(scene.server);
		List<String> earlier = record.discRecords();
		scene.afterTest(() -> record.discRecords().stream().filter(disc -> !earlier.contains(disc)).toList()
				.forEach(record::removeDiscRecord));
	}

	// ---- the ways of turning

	@GameTest(template = "empty", timeoutTicks = 60, batch = BATCH + "bite_and_cure")
	public static void aBittenVillagerIsTheSameStandUserAsAZombieAndCuredAgain(GameTestHelper helper) {
		new CreatureTurningGameTests(helper).biteAndCure();
	}

	private void biteAndCure() {
		Villager villager = mob(EntityType.VILLAGER, 1);
		Zombie zombie = mob(EntityType.ZOMBIE, 3);
		StandType stand = ModStands.THE_WORLD.get();
		give(villager, stand);
		helper.runAfterDelay(GROWN_TICKS, () -> {
			CompoundTag growth = growth(villager);
			kill(villager, scene.level.damageSources().mobAttack(zombie));
			ZombieVillager bitten = only(ZombieVillager.class);
			// by then a disc of this death would lie there
			helper.runAfterDelay(2, () -> {
				requireOnly(bitten, stand, "the bitten villager");
				requireSameGrowth(bitten, growth, "bitten");
				CompoundTag almostCured = new CompoundTag();
				bitten.addAdditionalSaveData(almostCured);
				almostCured.putInt("ConversionTime", 1);
				bitten.readAdditionalSaveData(almostCured);
				scene.when(bitten::isRemoved, 20, "the zombie villager is cured", () -> {
					Villager cured = only(Villager.class);
					requireOnly(cured, stand, "the cured villager");
					requireSameGrowth(cured, growth, "cured");
					helper.succeed();
				});
			});
		});
	}

	/** The last of its health: a blow that takes much more than that would raise its Resolve. */
	private static void kill(LivingEntity victim, DamageSource source) {
		victim.setHealth(1.0F);
		victim.hurt(source, 3.0F);
	}

	@GameTest(template = "empty", timeoutTicks = 40, batch = BATCH + "hungry_bite")
	public static void aVillagerKilledByAHungryZombieLeavesNoDiscAndKeepsItsStand(GameTestHelper helper) {
		CreatureTurningGameTests test = new CreatureTurningGameTests(helper);
		test.deathsLeaveDiscs();
		HungryZombieEntity hungry = test.mob(ModEntityTypes.HUNGRY_ZOMBIE.get(), 3);
		test.becomesAHungryZombie(villager -> {
			kill(villager, test.scene.level.damageSources().mobAttack(hungry));
			hungry.discard();
		});
	}

	// The drain asks for the zombie only once the villager is dead: the disc of that death lies there by then.
	@GameTest(template = "empty", timeoutTicks = 40, batch = BATCH + "hungry_drain")
	public static void aDrainedVillagerTakesItsStandBackFromTheDiscOfItsDeath(GameTestHelper helper) {
		CreatureTurningGameTests test = new CreatureTurningGameTests(helper);
		test.deathsLeaveDiscs();
		test.becomesAHungryZombie(villager -> {
			kill(villager, test.scene.level.damageSources().generic());
			helper.assertTrue(villager.isDeadOrDying() && test.discs().size() == 1,
					"Fixture: the dead villager's disc lies there: " + test.discs());
			helper.assertTrue(HungryZombieEntity.createZombie(test.scene.level, null, villager, true),
					"Fixture: the dead villager becomes a hungry zombie");
		});
	}

	private void becomesAHungryZombie(Consumer<Villager> turn) {
		StandType stand = ModStands.STAR_PLATINUM.get();
		int onDiscs = StandHolders.get(scene.server).getOnDisc(stand.getId());
		Villager villager = mob(EntityType.VILLAGER, 1);
		give(villager, stand);
		helper.runAfterDelay(GROWN_TICKS, () -> {
			CompoundTag growth = growth(villager);
			turn.accept(villager);
			HungryZombieEntity zombie = only(HungryZombieEntity.class);
			helper.runAfterDelay(3, () -> {
				requireOnly(zombie, stand, "the hungry zombie");
				requireSameGrowth(zombie, growth, "killed");
				helper.assertValueEqual(StandHolders.get(scene.server).getOnDisc(stand.getId()), onDiscs,
						"the Stand's discs on record");
				helper.succeed();
			});
		});
	}

	@GameTest(template = "empty", timeoutTicks = 40, batch = BATCH + "disc_taken")
	public static void aStandWhoseDiscSomebodyHasByThenStaysOnTheDisc(GameTestHelper helper) {
		CreatureTurningGameTests test = new CreatureTurningGameTests(helper);
		test.deathsLeaveDiscs();
		WorldHistoryScene scene = test.scene;
		StandType stand = ModStands.STAR_PLATINUM.get();
		ServerPlayer finder = scene.player(2.5, 2.0, 3.5);
		Villager villager = test.mob(EntityType.VILLAGER, 1);
		test.give(villager, stand);
		kill(villager, scene.level.damageSources().generic());
		ItemEntity disc = test.discs().getFirst();
		disc.setNoPickUpDelay();
		disc.playerTouch(finder);
		helper.assertTrue(finder.getInventory().countItem(ModItems.STAND_DISC.get()) == 1, "Fixture: somebody has the disc");
		helper.assertTrue(HungryZombieEntity.createZombie(scene.level, null, villager, true),
				"Fixture: the dead villager becomes a hungry zombie");
		helper.assertTrue(test.bearers(stand).isEmpty() && test.discs().isEmpty()
				&& finder.getInventory().countItem(ModItems.STAND_DISC.get()) == 1,
				"the Stand is on the disc alone, and with " + test.bearers(stand));
		helper.succeed();
	}

	// Another mod turns its creature by the game's own method and posts no event.
	@GameTest(template = "empty", timeoutTicks = 40, batch = BATCH + "no_event")
	public static void aTurnWithoutTheEventKeepsTheStandToo(GameTestHelper helper) {
		CreatureTurningGameTests test = new CreatureTurningGameTests(helper);
		StandType stand = ModStands.SILVER_CHARIOT.get();
		Skeleton skeleton = test.mob(EntityType.SKELETON, 1);
		test.give(skeleton, stand);
		CompoundTag whole = test.power(skeleton);
		Stray stray = skeleton.convertTo(EntityType.STRAY, true);
		helper.assertTrue(whole.equals(test.power(stray)), "all of the power is the stray's:\n" + test.power(stray)
				+ "\nand it was:\n" + whole);
		test.requireOnly(stray, stand, "the stray");
		helper.assertTrue(!hasAnything(skeleton), "the skeleton is left with " + test.power(skeleton));
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 40, batch = BATCH + "lightning")
	public static void aPigStruckByLightningKeepsItsStand(GameTestHelper helper) {
		CreatureTurningGameTests test = new CreatureTurningGameTests(helper);
		StandType stand = ModStands.HIEROPHANT_GREEN.get();
		Pig pig = test.mob(EntityType.PIG, 1);
		test.give(pig, stand);
		CompoundTag whole = test.power(pig);
		LightningBolt bolt = EntityType.LIGHTNING_BOLT.create(test.scene.level);
		pig.thunderHit(test.scene.level, bolt);
		ZombifiedPiglin piglin = test.only(ZombifiedPiglin.class);
		helper.assertTrue(whole.equals(test.power(piglin)), "all of the power is the piglin's:\n" + test.power(piglin)
				+ "\nand it was:\n" + whole);
		test.requireOnly(piglin, stand, "the zombified piglin");
		helper.runAfterDelay(5, () -> {
			test.requireOnly(piglin, stand, "the zombified piglin a little later");
			helper.succeed();
		});
	}

	@GameTest(template = "empty", timeoutTicks = 40, batch = BATCH + "twice")
	public static void twoTurnsInOneTickLeaveOneStand(GameTestHelper helper) {
		CreatureTurningGameTests test = new CreatureTurningGameTests(helper);
		StandType stand = ModStands.MAGICIANS_RED.get();
		Husk husk = test.mob(EntityType.HUSK, 1);
		test.give(husk, stand);
		CompoundTag whole = test.power(husk);
		Zombie zombie = husk.convertTo(EntityType.ZOMBIE, true);
		EventHooks.onLivingConvert(husk, zombie);
		Drowned drowned = zombie.convertTo(EntityType.DROWNED, true);
		EventHooks.onLivingConvert(zombie, drowned);
		// the first turn told late: nothing comes of it
		EventHooks.onLivingConvert(husk, zombie);
		helper.assertTrue(whole.equals(test.power(drowned)), "all of the power is the drowned's: " + test.power(drowned));
		test.requireOnly(drowned, stand, "the drowned");
		helper.succeed();
	}

	// ---- who gets none

	@GameTest(template = "empty", timeoutTicks = 40, batch = BATCH + "own_stand")
	public static void aNewBodyWithAStandOfItsOwnKeepsThatOne(GameTestHelper helper) {
		CreatureTurningGameTests test = new CreatureTurningGameTests(helper);
		StandType own = ModStands.HIEROPHANT_GREEN.get();
		Consumer<EntityJoinLevelEvent> rolls = event -> {
			if (event.getEntity() instanceof Drowned drowned && drowned.level() == test.scene.level) {
				PowerClass.STAND.attachGet(drowned).setStand(own);
			}
		};
		NeoForge.EVENT_BUS.addListener(EntityJoinLevelEvent.class, rolls);
		test.scene.afterTest(() -> NeoForge.EVENT_BUS.unregister(rolls));
		Zombie zombie = test.mob(EntityType.ZOMBIE, 1);
		test.give(zombie, ModStands.THE_WORLD.get());
		Drowned drowned = zombie.convertTo(EntityType.DROWNED, true);
		EventHooks.onLivingConvert(zombie, drowned);
		test.requireOnly(drowned, own, "the drowned");
		helper.assertTrue(test.bearers(ModStands.THE_WORLD.get()).stream().allMatch(Entity::isRemoved),
				"nobody has the zombie's Stand: " + test.bearers(ModStands.THE_WORLD.get()));
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 40, batch = BATCH + "fixed_stand")
	public static void aKindWhoseStandIsFixedGetsNoOtherByTurning(GameTestHelper helper) {
		CreatureTurningGameTests test = new CreatureTurningGameTests(helper);
		StandType stand = ModStands.THE_WORLD.get();
		Villager villager = test.mob(EntityType.VILLAGER, 1);
		villager.setBaby(true);
		test.give(villager, stand);
		Mob kid = villager.convertTo(ModEntityTypes.RPS_KID.get(), true);
		helper.assertTrue(kid.isAddedToLevel() && StandPower.getOptional(kid).map(StandPower::getPowerType)
				.filter(has -> has == stand).isEmpty() && test.discs().isEmpty(), "the kid got the villager's Stand");
		helper.succeed();
	}

	// ---- the Stand is out

	@GameTest(template = "empty", timeoutTicks = 60, batch = BATCH + "summoned")
	public static void aStandThatIsOutAndHoldsSomebodyIsCalledBackFirst(GameTestHelper helper) {
		CreatureTurningGameTests test = new CreatureTurningGameTests(helper);
		StandType stand = ModStands.THE_WORLD.get();
		Skeleton skeleton = test.mob(EntityType.SKELETON, 1);
		Cow cow = test.mob(EntityType.COW, 3);
		StandPower power = test.give(skeleton, stand);
		helper.assertTrue(((EntityStandType) stand).summon(skeleton, power, entity -> {}, true), "Fixture: the Stand is out");
		StandEntity out = power.getSummonedStandEntity();
		out.getData(ModDataAttachmentTypes.LIVING_GRAB.get()).setGrabTarget(cow);
		helper.runAfterDelay(2, () -> {
			helper.assertTrue(LivingComponentGrab.getEntityGrabbing(cow) == out,
					"Fixture: the Stand holds the cow");
			Stray stray = skeleton.convertTo(EntityType.STRAY, true);
			EventHooks.onLivingConvert(skeleton, stray);
			helper.assertTrue(out.isRemoved() && StandPower.get(stray) != null && !StandPower.get(stray).isSummoned(),
					"the Stand is called back");
			helper.runAfterDelay(2, () -> {
				helper.assertTrue(LivingComponentGrab.getEntityGrabbing(cow) == null && cow.isAlive(), "the cow is free");
				test.requireOnly(stray, stand, "the stray");
				StandPower now = StandPower.get(stray);
				helper.assertTrue(((EntityStandType) stand).summon(stray, now, entity -> {}, true)
						&& now.getSummonedStandEntity().getUser() == stray, "and comes out again for the stray");
				helper.succeed();
			});
		});
	}

	// ---- what others have on the body (1.16.5 GameplayEventHandler.transferStandEffects)

	@GameTest(template = "empty", timeoutTicks = 60, batch = BATCH + "effects")
	public static void whatAnotherStandHasOnTheBodyGoesOnWithItAndBack(GameTestHelper helper) {
		CreatureTurningGameTests test = new CreatureTurningGameTests(helper);
		StandType stand = ModStands.STAR_PLATINUM.get();
		Cow taker = test.mob(EntityType.COW, 3);
		StandPower takers = PowerClass.STAND.attachGet(taker);
		takers.setStand(ModStands.BOY_II_MAN.get());
		Skeleton skeleton = test.mob(EntityType.SKELETON, 1);
		UUID skeletonId = skeleton.getUUID();
		test.give(skeleton, stand);
		BoyIIManStandPartTakenEffect taken = takeArms(takers, skeleton);
		WholeWorldSession mark = test.scene.open("turning_effects");
		UUID[] strayId = new UUID[1];
		helper.runAfterDelay(2, () -> {
			Stray stray = ((Skeleton) test.scene.level.getEntity(skeletonId)).convertTo(EntityType.STRAY, true);
			strayId[0] = stray.getUUID();
			EventHooks.onLivingConvert(skeleton, stray);
			helper.assertTrue(taken.getTarget() == stray && stray.getUUID().equals(taken.getTargetUUID()),
					"the stolen arms are the stray's: " + taken.getTarget());
		});
		helper.runAfterDelay(4, () -> test.scene.rewind(mark, RewindRequest.EVERYTHING.leaving(taker.getUUID())));
		helper.runAfterDelay(7, () -> {
			test.scene.rewound();
			LivingEntity back = (LivingEntity) test.scene.level.getEntity(skeletonId);
			helper.assertTrue(back != null && test.scene.level.getEntity(strayId[0]) == null, "Fixture: the turn is taken back");
			helper.assertTrue(taken.getTarget() == back, "the stolen arms are the skeleton's again: " + taken.getTarget());
			takers.userStandEffects.removeEffect(taken);
			helper.assertTrue(StandPower.get(back).getStandInstance().map(StandInstance::getAllParts)
					.filter(parts -> parts.contains(StandPart.ARMS)).isPresent(), "and it gets them back");
			test.requireOnly(back, stand, "the skeleton");
			helper.succeed();
		});
	}

	// A lifeform that turns is a lifeform still, and turns back into what it was made of.
	@GameTest(template = "empty", timeoutTicks = 60, batch = BATCH + "lifeform")
	public static void aLifeformStruckByLightningTurnsBackIntoItsSource(GameTestHelper helper) {
		CreatureTurningGameTests test = new CreatureTurningGameTests(helper);
		WorldHistoryScene scene = test.scene;
		ServerPlayer maker = scene.player(2.5, 2.0, 3.5);
		StandPower makers = PowerClass.STAND.attachGet(maker);
		makers.setStand(ModStands.GOLD_EXPERIENCE.get());
		Pig pig = test.mob(EntityType.PIG, 1);
		GECreatedLifeformEffect record = ModStandAbilities.EFFECT_GE_CREATED_LIFEFORM.get().create(scene.level);
		record.setSourceItem(new ItemStack(Items.APPLE));
		makers.userStandEffects.addEffect(record.withTarget(pig));
		pig.thunderHit(scene.level, EntityType.LIGHTNING_BOLT.create(scene.level));
		ZombifiedPiglin piglin = test.only(ZombifiedPiglin.class);
		helper.runAfterDelay(3, () -> {
			helper.assertTrue(record.getTarget() == piglin && !record.isStopped()
					&& GECreatedLifeformEffect.hasBirthStamp(piglin), "the piglin is the lifeform now: " + record.getTarget());
			makers.userStandEffects.removeEffect(record);
			List<GETransformationEntity> turning = scene.level.getEntitiesOfClass(GETransformationEntity.class, test.around(),
					transformation -> transformation.getTransformationTarget() == piglin);
			helper.assertTrue(turning.size() == 1 && turning.getFirst().isTurningBack()
					&& turning.getFirst().getSourceItemView().is(Items.APPLE), "it turns back into the apple: " + turning);
			helper.succeed();
		});
	}

	@GameTest(template = "empty", timeoutTicks = 60, batch = BATCH + "lifeform_back")
	public static void aLifeformWhoseTurnIsTakenBackIsOneStill(GameTestHelper helper) {
		CreatureTurningGameTests test = new CreatureTurningGameTests(helper);
		WorldHistoryScene scene = test.scene;
		ServerPlayer maker = scene.player(2.5, 2.0, 3.5);
		StandPower makers = PowerClass.STAND.attachGet(maker);
		makers.setStand(ModStands.GOLD_EXPERIENCE.get());
		Pig pig = test.mob(EntityType.PIG, 1);
		GECreatedLifeformEffect record = ModStandAbilities.EFFECT_GE_CREATED_LIFEFORM.get().create(scene.level);
		record.setSourceItem(new ItemStack(Items.APPLE));
		makers.userStandEffects.addEffect(record.withTarget(pig));
		WholeWorldSession mark = scene.open("turning_lifeform");
		helper.runAfterDelay(2, () -> {
			pig.thunderHit(scene.level, EntityType.LIGHTNING_BOLT.create(scene.level));
			helper.assertTrue(record.getTarget() == test.only(ZombifiedPiglin.class), "Fixture: the piglin is the lifeform now");
		});
		helper.runAfterDelay(4, () -> scene.rewind(mark, RewindRequest.EVERYTHING.leaving(maker.getUUID())));
		helper.runAfterDelay(8, () -> {
			scene.rewound();
			Entity back = scene.level.getEntity(pig.getUUID());
			helper.assertTrue(back != null && record.getTarget() == back && !record.isStopped(),
					"the pig is back and the lifeform again: " + back + ", " + record.getTarget() + ", ended " + record.isStopped());
			helper.succeed();
		});
	}

	private static BoyIIManStandPartTakenEffect takeArms(StandPower takers, LivingEntity loser) {
		StandInstance stand = StandPower.get(loser).getStandInstance().orElseThrow();
		StandInstance arms = stand.copy();
		arms.removePart(StandPart.LEGS);
		arms.removePart(StandPart.MAIN_BODY);
		stand.removePart(StandPart.ARMS);
		BoyIIManStandPartTakenEffect effect = new BoyIIManStandPartTakenEffect(arms);
		effect.withTarget(loser);
		takers.userStandEffects.addEffect(effect);
		return effect;
	}

	// ---- turned back

	@GameTest(template = "empty", timeoutTicks = 60, batch = BATCH + "world_back")
	public static void theWorldGoesBackBehindATurnAndTheStandWithIt(GameTestHelper helper) {
		CreatureTurningGameTests test = new CreatureTurningGameTests(helper);
		StandType stand = ModStands.THE_WORLD.get();
		Villager villager = test.mob(EntityType.VILLAGER, 1);
		UUID villagerId = villager.getUUID();
		test.give(villager, stand);
		CompoundTag[] growth = new CompoundTag[1];
		WholeWorldSession mark = test.scene.open("turning_world");
		helper.runAfterDelay(GROWN_TICKS, () -> {
			growth[0] = test.growth(villager);
			test.turn(villager, EntityType.ZOMBIE_VILLAGER);
		});
		helper.runAfterDelay(4, () -> {
			test.requireOnly(test.only(ZombieVillager.class), stand, "the zombie villager before the rewind");
			test.scene.rewind(mark, RewindRequest.EVERYTHING);
		});
		helper.runAfterDelay(6, () -> {
			test.scene.rewound();
			LivingEntity back = (LivingEntity) test.scene.level.getEntity(villagerId);
			helper.assertTrue(back != null, "the villager is back");
			test.requireOnly(back, stand, "the villager");
			test.requireSameGrowth(back, growth[0], "gone back");
			helper.succeed();
		});
	}

	// A zombie villager of the mark was cured since, and a zero leaves it so (GerRtzWhoStays). It got no Stand by that:
	// somebody else who had one of the same kind at the mark and goes back has theirs again.
	@GameTest(template = "empty", timeoutTicks = 60, batch = BATCH + "cured_stays")
	public static void whoStaysTurnedCostsNobodyTheirStand(GameTestHelper helper) {
		CreatureTurningGameTests test = new CreatureTurningGameTests(helper);
		StandType stand = ModStands.THE_WORLD.get();
		ZombieVillager zombie = test.mob(EntityType.ZOMBIE_VILLAGER, 1);
		Cow stranger = test.mob(EntityType.COW, 3);
		test.give(zombie, stand);
		test.give(stranger, stand);
		UUID strangerId = stranger.getUUID();
		WholeWorldSession mark = WorldHistorySquareGameTests.open(test.scene, "turning_cured");
		Mob[] cured = new Mob[1];
		helper.runAfterDelay(2, () -> {
			cured[0] = test.turn(zombie, EntityType.VILLAGER);
			stranger.setPos(stranger.position().add(0.0, 0.0, 1.0));
			// so that the stranger goes back
			stranger.setHealth(1.0F);
		});
		helper.runAfterDelay(4, () -> test.scene.rewind(mark, RewindRequest.EVERYTHING
				.leaving(zombie.getUUID(), cured[0].getUUID()).withoutWhatOthersGot()));
		helper.runAfterDelay(6, () -> {
			test.scene.rewound();
			LivingEntity back = (LivingEntity) test.scene.level.getEntity(strangerId);
			helper.assertTrue(back != null && back != stranger && test.scene.level.getEntity(zombie.getUUID()) == null
					&& cured[0].isAlive(), "Fixture: the stranger went back, the cured one stays, and there is no zombie");
			List<LivingEntity> bearers = test.bearers(stand);
			helper.assertTrue(bearers.size() == 2 && bearers.contains(back) && bearers.contains(cured[0]),
					"both have their Stand and nobody else: " + bearers);
			helper.succeed();
		});
	}

	// It walked out of the square and turned there. It goes back into the square like anybody of it, and nobody is left
	// out there with a second one of its Stand.
	@GameTest(template = "empty", timeoutTicks = 100, batch = BATCH + "square_outside")
	public static void whoTurnedOutsideTheSquareIsNotThereTwice(GameTestHelper helper) {
		CreatureTurningGameTests test = new CreatureTurningGameTests(helper);
		WorldHistoryScene scene = test.scene;
		StandType stand = ModStands.THE_WORLD.get();
		ChunkPos far = WorldHistorySquareGameTests.farChunk(scene);
		Skeleton skeleton = test.mob(EntityType.SKELETON, 1);
		UUID skeletonId = skeleton.getUUID();
		test.give(skeleton, stand);
		skeleton.setNoGravity(true);
		WholeWorldSession mark = WorldHistorySquareGameTests.open(scene, "turning_outside");
		Mob[] stray = new Mob[1];
		helper.runAfterDelay(2, () -> skeleton.moveTo(WorldHistorySquareGameTests.in(scene, far, 8, 8).getBottomCenter()));
		helper.runAfterDelay(4, () -> {
			stray[0] = skeleton.convertTo(EntityType.STRAY, true);
			helper.assertTrue(stray[0].isAddedToLevel() && StandPower.get(stray[0]).getPowerType() == stand,
					"the stray out there has the Stand");
		});
		helper.runAfterDelay(6, () -> scene.rewind(mark, RewindRequest.EVERYTHING));
		helper.runAfterDelay(8, () -> {
			scene.rewound();
			LivingEntity back = (LivingEntity) scene.level.getEntity(skeletonId);
			boolean gone = stray[0].isRemoved();
			stray[0].discard();
			helper.assertTrue(back != null && gone, "the skeleton is back: " + back + ", and no stray is out there: " + gone);
			test.requireOnly(back, stand, "the skeleton");
			helper.succeed();
		});
	}

	// A Stand can make its user proof against rewinds, and that one is with the new body now.
	@GameTest(template = "empty", timeoutTicks = 60, batch = BATCH + "proof")
	public static void whoIsProofAgainstTheRewindOnceTurnedIsNotThereTwice(GameTestHelper helper) {
		CreatureTurningGameTests test = new CreatureTurningGameTests(helper);
		WorldHistoryScene scene = test.scene;
		StandType stand = ModStands.THE_WORLD.get();
		Skeleton skeleton = test.mob(EntityType.SKELETON, 1);
		test.give(skeleton, stand);
		WholeWorldSession mark = scene.open("turning_proof");
		Mob[] stray = new Mob[1];
		helper.runAfterDelay(2, () -> {
			stray[0] = skeleton.convertTo(EntityType.STRAY, true);
			makeProof(stray[0]);
		});
		helper.runAfterDelay(4, () -> scene.rewind(mark, RewindRequest.EVERYTHING.respectingTimeImmunities()));
		helper.runAfterDelay(6, () -> {
			scene.rewound();
			helper.assertTrue(stray[0].isAlive() && scene.level.getEntity(skeleton.getUUID()) == null,
					"the stray stays, and no skeleton is there beside it: " + scene.level.getEntity(skeleton.getUUID()));
			test.requireOnly(stray[0], stand, "the stray");
			helper.succeed();
		});
	}

	// What a stop holds that began before the mark stays as it is (rule G1).
	@GameTest(template = "empty", timeoutTicks = 60, batch = GameTestBatches.HELD_TIME_STOP_TURNING)
	public static void whoTurnedInATimeStopThatGoesOnIsNotThereTwice(GameTestHelper helper) {
		CreatureTurningGameTests test = new CreatureTurningGameTests(helper);
		WorldHistoryScene scene = test.scene;
		StandType stand = ModStands.THE_WORLD.get();
		Skeleton skeleton = test.mob(EntityType.SKELETON, 1);
		skeleton.setNoAi(true);
		test.give(skeleton, stand);
		GameTestTimeStops.Held stop = GameTestTimeStops.hold(helper, new ChunkPos(scene.at(2, 2, 2)), 2, 200);
		WholeWorldSession[] mark = new WholeWorldSession[1];
		Mob[] stray = new Mob[1];
		// two ticks after the stop, so that it began before the mark by any count
		helper.runAfterDelay(2, () -> mark[0] = scene.open("turning_held"));
		helper.runAfterDelay(3, () -> stray[0] = skeleton.convertTo(EntityType.STRAY, true));
		helper.runAfterDelay(5, () -> scene.rewind(mark[0], RewindRequest.EVERYTHING));
		helper.runAfterDelay(7, () -> {
			scene.rewound();
			helper.assertTrue(stop.isActive() && stray[0].isAlive() && scene.level.getEntity(skeleton.getUUID()) == null,
					"the stop goes on: " + stop.isActive() + ", the stray stays, and no skeleton is there beside it: "
							+ scene.level.getEntity(skeleton.getUUID()));
			test.requireOnly(stray[0], stand, "the stray");
			helper.succeed();
		});
	}

	// The file has the old body in it, and is written again in the very tick of the turn.
	@NoGameTestChunkMargin
	@GameTest(template = "empty", timeoutTicks = 700, batch = BATCH + "saved")
	public static void whoTurnsAsItsChunkIsSavedIsThereOnceAfterTheLoad(GameTestHelper helper) {
		CreatureTurningGameTests test = new CreatureTurningGameTests(helper);
		WorldHistoryScene scene = test.scene;
		StandType stand = ModStands.THE_WORLD.get();
		GameTestChunkTickets tickets = new GameTestChunkTickets(helper);
		ChunkPos chunk = new ChunkPos(GameTestChunkTickets.offGridCell(helper, SAVED_LANE));
		tickets.holdChunk(chunk);
		scene.afterTest(() -> WorldHistoryDataGameTests.clearFarPlace(scene.level, chunk));
		Skeleton skeleton = EntityType.SKELETON.create(scene.level);
		skeleton.setPos(WorldHistorySquareGameTests.in(scene, chunk, 8, 8).getBottomCenter());
		skeleton.setNoGravity(true);
		skeleton.setNoAi(true);
		// the game would take it away at once, so far from the players
		skeleton.setPersistenceRequired();
		helper.assertTrue(scene.level.addFreshEntity(skeleton), "Fixture: the skeleton is in its chunk");
		test.give(skeleton, stand);
		helper.runAfterDelay(GROWN_TICKS, () -> {
			CompoundTag growth = test.growth(skeleton);
			scene.level.save(null, true, false);
			Stray stray = skeleton.convertTo(EntityType.STRAY, true);
			scene.level.save(null, true, false);
			tickets.release();
			scene.when(() -> LoadedChunks.find(scene.level, chunk.toLong()) == null
					&& stray.getRemovalReason() == Entity.RemovalReason.UNLOADED_TO_CHUNK, 300,
					"the chunk and the stray in it unload", () -> {
						tickets.holdChunk(chunk);
						helper.runAfterDelay(1, () -> {
							List<LivingEntity> there = scene.level.getEntitiesOfClass(LivingEntity.class,
									new AABB(skeleton.blockPosition()).inflate(AROUND_BLOCKS));
							helper.assertTrue(there.size() == 1 && there.getFirst() instanceof Stray back && back != stray
									&& back.getUUID().equals(stray.getUUID()), "the stray alone is loaded: " + there);
							test.requireSameGrowth(there.getFirst(), growth, "loaded");
							helper.succeed();
						});
					});
		});
	}

	// Turned without the event and gone from the place since: the place goes back, and the creature is not in it twice.
	@GameTest(template = "empty", timeoutTicks = 2 * AreaHistoryGameTests.WAIT_TICKS, batch = BATCH + "area_back")
	public static void aPlaceThatGoesBackHasNoSecondStandUser(GameTestHelper helper) {
		CreatureTurningGameTests test = new CreatureTurningGameTests(helper);
		WorldHistoryScene scene = test.scene;
		StandType stand = ModStands.THE_WORLD.get();
		scene.afterTest(() -> AreaHistoryGameTests.ours(AreaHistory.writes(scene.server))
				.forEach(id -> AreaHistory.forgetWrite(scene.server, id)));
		ServerPlayer watcher = scene.player(2.5, 2.0, 2.5);
		Skeleton skeleton = test.mob(EntityType.SKELETON, 1);
		test.give(skeleton, stand);
		AreaMomentGameTests.whenRemembered(scene, watcher, () -> {
			Stray stray = skeleton.convertTo(EntityType.STRAY, true);
			stray.setNoGravity(true);
			stray.moveTo(stray.position().add(0.0, AreaOwnersGameTests.FAR_BLOCKS, 0.0));
			helper.runAfterDelay(2, () -> AreaHistoryGameTests.atSafePoint(scene, () -> {
				AreaWritten written = AreaHistory.planMoment(scene.level, AreaMomentGameTests.shapeOf(scene),
						AreaHistory.rememberedTicks(scene.level, AreaMomentGameTests.shapeOf(scene)), AreaRules.NONE)
						.write(AreaHistoryGameTests.label());
				helper.assertTrue(written.written(), "Fixture: the place goes back: " + written);
			}, () -> {
				List<LivingEntity> bearers = new ArrayList<>(test.bearers(stand));
				helper.assertTrue(scene.level.getEntity(skeleton.getUUID()) == null && stray.isAlive()
						&& StandPower.get(stray) != null && StandPower.get(stray).getPowerType() == stand && bearers.isEmpty(),
						"the stray has the Stand, and no skeleton is there beside it: " + bearers);
				stray.discard();
				helper.succeed();
			}));
		});
	}

	// ---- turned back by one, and by another who marked the turned one

	@GameTest(template = "empty", timeoutTicks = 60, batch = BATCH + "back_twice")
	public static void whomTheWorldTurnedBackIsNotThereBesideTheTurnedOneOfASquare(GameTestHelper helper) {
		CreatureTurningGameTests test = new CreatureTurningGameTests(helper);
		WorldHistoryScene scene = test.scene;
		Skeleton skeleton = test.mob(EntityType.SKELETON, 1);
		test.give(skeleton, ModStands.THE_WORLD.get());
		WholeWorldSession world = scene.open("turning_back_first");
		Mob[] stray = new Mob[1];
		WholeWorldSession[] square = new WholeWorldSession[1];
		helper.runAfterDelay(2, () -> stray[0] = skeleton.convertTo(EntityType.STRAY, true));
		helper.runAfterDelay(3, () -> square[0] = test.markThatStands());
		helper.runAfterDelay(5, () -> scene.rewind(world, RewindRequest.EVERYTHING));
		helper.runAfterDelay(7, () -> {
			scene.rewound();
			test.goesBackToTheTurnedOne(square[0], skeleton.getUUID(), stray[0].getUUID());
		});
	}

	@GameTest(template = "empty", timeoutTicks = 2 * AreaHistoryGameTests.WAIT_TICKS, batch = BATCH + "area_back_twice")
	public static void whomAPlaceTurnedBackIsNotThereBesideTheTurnedOneOfASquare(GameTestHelper helper) {
		CreatureTurningGameTests test = new CreatureTurningGameTests(helper);
		WorldHistoryScene scene = test.scene;
		scene.afterTest(() -> AreaHistoryGameTests.ours(AreaHistory.writes(scene.server))
				.forEach(id -> AreaHistory.forgetWrite(scene.server, id)));
		ServerPlayer watcher = scene.player(2.5, 2.0, 2.5);
		Skeleton skeleton = test.mob(EntityType.SKELETON, 1);
		test.give(skeleton, ModStands.THE_WORLD.get());
		AreaMomentGameTests.whenRemembered(scene, watcher, () -> {
			Mob stray = skeleton.convertTo(EntityType.STRAY, true);
			WholeWorldSession square = test.markThatStands();
			helper.runAfterDelay(2, () -> AreaHistoryGameTests.atSafePoint(scene, () -> {
				AreaWritten written = AreaHistory.planMoment(scene.level, AreaMomentGameTests.shapeOf(scene),
						AreaHistory.rememberedTicks(scene.level, AreaMomentGameTests.shapeOf(scene)), AreaRules.NONE)
						.write(AreaHistoryGameTests.label());
				helper.assertTrue(written.written(), "Fixture: the place goes back: " + written);
			}, () -> test.goesBackToTheTurnedOne(square, skeleton.getUUID(), stray.getUUID())));
		});
	}

	// The place goes back behind the turn, and the creature leaves it as what it was. Nobody misses the turned one then.

	@GameTest(template = "empty", timeoutTicks = 2 * AreaHistoryGameTests.WAIT_TICKS, batch = BATCH + "area_between")
	public static void whoLeftThePlaceAfterItTookTheirTurnBackIsNotInItAsTheTurnedOne(GameTestHelper helper) {
		takenBackAndGone(helper, false);
	}

	@GameTest(template = "empty", timeoutTicks = 2 * AreaHistoryGameTests.WAIT_TICKS, batch = BATCH + "area_note")
	public static void whoLeftThePlaceAfterItTookTheirTurnBackDoesNotComeWithANoteOfTheTurnedOne(GameTestHelper helper) {
		takenBackAndGone(helper, true);
	}

	/** @param noted whether the place is then written as it was noted between the two; else it goes back to that moment */
	private static void takenBackAndGone(GameTestHelper helper, boolean noted) {
		CreatureTurningGameTests test = new CreatureTurningGameTests(helper);
		WorldHistoryScene scene = test.scene;
		scene.afterTest(() -> {
			AreaHistoryGameTests.ours(AreaHistory.writes(scene.server)).forEach(id -> AreaHistory.forgetWrite(scene.server, id));
			AreaHistoryGameTests.ours(AreaHistory.notes(scene.server)).forEach(id -> AreaHistory.forgetNote(scene.server, id));
		});
		ServerPlayer watcher = scene.player(2.5, 2.0, 2.5);
		Skeleton skeleton = test.mob(EntityType.SKELETON, 1);
		skeleton.setNoGravity(true);
		// a note keeps nobody whom the game takes away by itself
		skeleton.setPersistenceRequired();
		test.give(skeleton, ModStands.THE_WORLD.get());
		AreaMomentGameTests.whenRemembered(scene, watcher, () -> {
			long before = scene.level.getGameTime();
			Stray stray = skeleton.convertTo(EntityType.STRAY, true);
			stray.setNoGravity(true);
			helper.runAfterDelay(AreaMomentGameTests.LONGEST_BEAT_TICKS + 1, () -> {
				// the place is looked at right after a write too: that moment has the skeleton already
				long between = scene.level.getGameTime() - 1;
				UUID note = noted ? AreaHistoryGameTests.note(scene, AreaMomentGameTests.shapeOf(scene)) : null;
				test.goBackTo(before, () -> {
					helper.assertTrue(scene.level.getEntity(skeleton.getUUID()) instanceof Skeleton
							&& scene.level.getEntity(stray.getUUID()) == null, "Setup: the turn is not taken back");
					helper.assertTrue(test.planTo(between).counts().creaturesReturned().containsKey(EntityType.STRAY),
							"Setup: the moment between does not have the stray");
					Entity back = scene.level.getEntity(skeleton.getUUID());
					back.moveTo(back.position().add(0.0, AreaOwnersGameTests.FAR_BLOCKS, 0.0));
					Runnable last = () -> {
						Entity outThere = scene.level.getEntity(skeleton.getUUID());
						Entity inThePlace = scene.level.getEntity(stray.getUUID());
						List.of(Optional.ofNullable(outThere), Optional.ofNullable(inThePlace)).forEach(one -> one.ifPresent(Entity::discard));
						helper.assertTrue(outThere != null && inThePlace == null,
								"The creature is out there as " + outThere + " and in the place as " + inThePlace);
						helper.succeed();
					};
					helper.runAfterDelay(2, () -> {
						if (noted) {
							AreaHistoryGameTests.atSafePoint(scene, () -> {
								AreaWritten written = AreaHistory.planNote(scene.server, note, AreaRules.NONE).write(AreaHistoryGameTests.label());
								helper.assertTrue(written.written() || written.refusal() == AreaRefusal.NOTHING_TO_CHANGE,
										"Setup: the noted place is not written: " + written);
							}, last);
						}
						else {
							test.goBackTo(between, last);
						}
					});
				});
			});
		});
	}

	// ---- one creature in two notes of its place, as what it was and as what it has become

	@GameTest(template = "empty", timeoutTicks = 2 * AreaHistoryGameTests.WAIT_TICKS, batch = BATCH + "two_notes_again")
	public static void whoTurnedAgainAndDiedComesBackWithTheNoteOfTheFirstTurn(GameTestHelper helper) {
		notedTwice(helper, notes -> notes.test.goBackTo(notes.beforeTheTurn, () -> {
			helper.assertTrue(notes.test.scene.level.getEntity(notes.skeletonId) instanceof Skeleton, "Setup: the turn is not taken back");
			Stray again = ((Skeleton) notes.test.scene.level.getEntity(notes.skeletonId)).convertTo(EntityType.STRAY, true);
			notes.whenDead(again, () -> notes.write(notes.ofTheStray, () -> notes.requireOnly(notes.stray.getUUID())));
		}));
	}

	@GameTest(template = "empty", timeoutTicks = 2 * AreaHistoryGameTests.WAIT_TICKS, batch = BATCH + "two_notes_both")
	public static void whoCameBackWithOneNoteDoesNotComeAgainWithTheOther(GameTestHelper helper) {
		notedTwice(helper, notes -> notes.whenDead(notes.stray, () -> notes.write(notes.ofTheSkeleton, () -> {
			helper.assertTrue(notes.test.scene.level.getEntity(notes.skeletonId) instanceof Skeleton, "Setup: the skeleton is not back");
			notes.write(notes.ofTheStray, () -> notes.requireOnly(notes.skeletonId));
		})));
	}

	@GameTest(template = "empty", timeoutTicks = 2 * AreaHistoryGameTests.WAIT_TICKS, batch = BATCH + "two_notes_alive")
	public static void whoseDeathWasTakenBackDoesNotComeWithANoteAsWell(GameTestHelper helper) {
		notedTwice(helper, notes -> {
			long alive = notes.test.scene.level.getGameTime() - 1;
			notes.whenDead(notes.stray, () -> notes.test.goBackTo(alive, () -> {
				helper.assertTrue(notes.test.scene.level.getEntity(notes.stray.getUUID()) instanceof Stray, "Setup: the stray is not back");
				notes.write(notes.ofTheSkeleton, () -> notes.requireOnly(notes.stray.getUUID()));
			}));
		});
	}

	private record TwoNotes(CreatureTurningGameTests test, UUID skeletonId, UUID ofTheSkeleton, long beforeTheTurn, Stray stray,
			UUID ofTheStray) {
		// a body lies for 20 ticks before the game takes it away
		private static final int DEATH_TICKS = 25;

		void whenDead(Stray stray, Runnable then) {
			stray.kill();
			test.helper.runAfterDelay(DEATH_TICKS, () -> {
				test.helper.assertTrue(stray.getRemovalReason() == Entity.RemovalReason.KILLED, "Setup: the stray is " + stray);
				then.run();
			});
		}

		void write(UUID note, Runnable then) {
			AreaHistoryGameTests.atSafePoint(test.scene, () -> {
				AreaWritten written = AreaHistory.planNote(test.scene.server, note, AreaRules.NONE).write(AreaHistoryGameTests.label());
				test.helper.assertTrue(written.written() || written.refusal() == AreaRefusal.NOTHING_TO_CHANGE,
						"Setup: the noted place is not written: " + written);
			}, then);
		}

		/** The creature is there once, as the one with this id, and the scene is over. */
		void requireOnly(UUID body) {
			List<Skeleton> skeletons = test.scene.level.getEntitiesOfClass(Skeleton.class, test.around());
			List<Stray> strays = test.scene.level.getEntitiesOfClass(Stray.class, test.around());
			List<Entity> there = new ArrayList<>(skeletons);
			there.addAll(strays);
			there.forEach(Entity::discard);
			test.helper.assertTrue(there.size() == 1 && there.getFirst().getUUID().equals(body), "The creature is there as " + there);
			test.helper.succeed();
		}
	}

	private static void notedTwice(GameTestHelper helper, Consumer<TwoNotes> then) {
		CreatureTurningGameTests test = new CreatureTurningGameTests(helper);
		WorldHistoryScene scene = test.scene;
		scene.afterTest(() -> {
			AreaHistoryGameTests.ours(AreaHistory.writes(scene.server)).forEach(id -> AreaHistory.forgetWrite(scene.server, id));
			AreaHistoryGameTests.ours(AreaHistory.notes(scene.server)).forEach(id -> AreaHistory.forgetNote(scene.server, id));
		});
		ServerPlayer watcher = scene.player(2.5, 2.0, 2.5);
		Skeleton skeleton = test.mob(EntityType.SKELETON, 1);
		skeleton.setNoGravity(true);
		// a note keeps nobody whom the game takes away by itself
		skeleton.setPersistenceRequired();
		AreaMomentGameTests.whenRemembered(scene, watcher, () -> {
			UUID ofTheSkeleton = AreaHistoryGameTests.note(scene, AreaMomentGameTests.shapeOf(scene));
			long before = scene.level.getGameTime();
			Stray stray = skeleton.convertTo(EntityType.STRAY, true);
			stray.setNoGravity(true);
			helper.runAfterDelay(AreaMomentGameTests.LONGEST_BEAT_TICKS + 1, () -> then.accept(new TwoNotes(test, skeleton.getUUID(),
					ofTheSkeleton, before, stray, AreaHistoryGameTests.note(scene, AreaMomentGameTests.shapeOf(scene)))));
		});
	}

	private AreaPlan planTo(long gameTime) {
		return AreaHistory.planMoment(scene.level, AreaMomentGameTests.shapeOf(scene), (int) (scene.level.getGameTime() - gameTime),
				AreaRules.NONE);
	}

	private void goBackTo(long gameTime, Runnable then) {
		AreaHistoryGameTests.atSafePoint(scene, () -> {
			AreaWritten written = planTo(gameTime).write(AreaHistoryGameTests.label());
			helper.assertTrue(written.written(), "Setup: the place does not go back: " + written);
		}, then);
	}

	/** As Requiem's automatic mark, which others' rewinds leave standing. */
	private WholeWorldSession markThatStands() {
		return scene.open(WholeWorldRequest.of(JojoMod.resLoc("gametest_turning_stands"), null,
				new WholeWorldRequest.Square(scene.level.dimension(), new ChunkPos(scene.at(2, 2, 2)), 1)).surviveRewinds());
	}

	/** The skeleton is back and leaves the square, whose mark knows it as a stray only. */
	private void goesBackToTheTurnedOne(WholeWorldSession square, UUID skeletonId, UUID strayId) {
		helper.assertTrue(scene.level.getEntity(skeletonId) instanceof Skeleton && scene.level.getEntity(strayId) == null,
				"Fixture: the turn is taken back");
		Skeleton skeleton = (Skeleton) scene.level.getEntity(skeletonId);
		skeleton.setNoGravity(true);
		skeleton.moveTo(WorldHistorySquareGameTests.in(scene, WorldHistorySquareGameTests.farChunk(scene), 8, 8).getBottomCenter());
		helper.runAfterDelay(2, () -> scene.rewind(square, RewindRequest.EVERYTHING));
		helper.runAfterDelay(4, () -> {
			scene.rewound();
			Entity outThere = scene.level.getEntity(skeletonId);
			if (outThere != null) outThere.discard();
			helper.assertTrue(outThere == null && scene.level.getEntity(strayId) instanceof Stray,
					"the stray of the mark is back: " + scene.level.getEntity(strayId) + ", and no skeleton is out there: " + outThere);
			requireOnly((LivingEntity) scene.level.getEntity(strayId), ModStands.THE_WORLD.get(), "the stray");
			helper.succeed();
		});
	}

	// ---- the scene

	private <T extends Mob> T mob(EntityType<T> type, int x) {
		return helper.spawnWithNoFreeWill(type, x, 2, 2);
	}

	/** As a bite or a cure does it: the game's method, then the event. */
	private Mob turn(Mob from, EntityType<? extends Mob> into) {
		Mob turned = from.convertTo(into, false);
		EventHooks.onLivingConvert(from, turned);
		return turned;
	}

	/** A Stand with a look of its own and everything that grows with it. */
	private StandPower give(LivingEntity user, StandType stand) {
		StandPower power = PowerClass.STAND.attachGet(user);
		power.setStand(stand);
		power.setSelectedSkin(Optional.of(LOOK));
		power.setResolveLevel(LEVEL);
		power.getCurTypeData().getAllSkills().forEach((name, skill) ->
				power.getCurTypeData()._setSkillUnlocked(name, true, false));
		power.resolveCounter.setResolveValue(power, 300.0F);
		power.restoreAbilityCooldown("gametest_cooldown", 400);
		helper.assertTrue(power.getPowerType() == stand && power.getResolveLevel() == LEVEL
				&& power.resolveCounter.getResolveValue() > 0.0F, "Fixture: the user has a grown Stand");
		return power;
	}

	private CompoundTag power(LivingEntity user) {
		return PowerClass.STAND.attachGet(user).serializeNBT(scene.level.registryAccess());
	}

	/** What neither a blow nor a few ticks change. */
	private CompoundTag growth(LivingEntity user) {
		CompoundTag power = power(user);
		CompoundTag growth = new CompoundTag();
		for (String key : List.of("StandInstance", "powersData", "Awakening")) {
			growth.put(key, power.getCompound(key));
		}
		return growth;
	}

	private void requireSameGrowth(LivingEntity user, CompoundTag growth, String how) {
		StandPower power = StandPower.get(user);
		helper.assertTrue(growth.equals(growth(user)) && power.getResolveLevel() == LEVEL
				&& power.getSelectedSkin().equals(Optional.of(LOOK)) && power.resolveCounter.getResolveValue() > 0.0F
				&& power.getAbilityCooldown("gametest_cooldown") > 0,
				how + ", the Stand is as grown as before:\n" + growth(user) + "\nwas\n" + growth + "\nlevel " + power.getResolveLevel()
						+ ", Resolve " + power.resolveCounter.getResolveValue());
	}

	private static boolean hasAnything(LivingEntity user) {
		return StandPower.getOptional(user).filter(power -> power.getStandInstance().isPresent() || power.isSummoned()
				|| !power.userStandEffects.getEffects().isEmpty()).isPresent();
	}

	private AABB around() {
		return new AABB(scene.at(2, 2, 2)).inflate(AROUND_BLOCKS);
	}

	private <T extends LivingEntity> T only(Class<T> kind) {
		List<T> found = scene.level.getEntitiesOfClass(kind, around(), LivingEntity::isAlive);
		helper.assertTrue(found.size() == 1, "there is one " + kind.getSimpleName() + ": " + found);
		return found.getFirst();
	}

	private List<LivingEntity> bearers(StandType stand) {
		return scene.level.getEntitiesOfClass(LivingEntity.class, around(), user -> !(user instanceof StandEntity)
				&& StandPower.getOptional(user).filter(power -> power.getPowerType() == stand).isPresent());
	}

	private List<ItemEntity> discs() {
		return scene.level.getEntitiesOfClass(ItemEntity.class, around(), item -> item.isAlive()
				&& item.getItem().is(ModItems.STAND_DISC.get()));
	}

	private void requireOnly(LivingEntity user, StandType stand, String who) {
		helper.assertTrue(bearers(stand).equals(List.of(user)), "only " + who + " has the Stand: " + bearers(stand));
		helper.assertTrue(StandPower.get(user).getUser() == user, who + " is its user");
		helper.assertTrue(discs().isEmpty(), "no disc lies there: " + discs());
		List<StandEntity> out = scene.level.getEntitiesOfClass(StandEntity.class, around(), Entity::isAlive);
		helper.assertTrue(out.isEmpty(), "no Stand is out: " + out);
	}

	/** Spec setters are memory-only; the earlier values come back with the end of the test. */
	private void deathsLeaveDiscs() {
		ModConfigSpec.BooleanValue keep = JojoModConfig.COMMON_SPEC.getValues()
				.get(List.of("Keep Powers After Death", "keepStandOnDeath"));
		ModConfigSpec.BooleanValue drop = JojoModConfig.COMMON_SPEC.getValues()
				.get(List.of("Keep Powers After Death", "dropStandDisc"));
		boolean kept = keep.get();
		boolean dropped = drop.get();
		scene.afterTest(() -> {
			keep.set(kept);
			drop.set(dropped);
		});
		keep.set(false);
		drop.set(true);
	}
}
