package rotp.core.gametest;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.locks.LockSupport;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.stream.Stream;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.animal.Wolf;
import net.minecraft.world.entity.monster.ZombifiedPiglin;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.core.ServerSavedData;
import rotp.core.api.entity.EntityStateRestore;
import rotp.core.api.history.ProofItems;
import rotp.core.api.simulation.EntitySimulations;
import rotp.core.api.stand.AppearedStands;
import rotp.core.api.stand.StandUniquenessApi;
import rotp.core.api.stand.StandUniquenessApi.MobStandSource;
import rotp.core.core.JojoMod;
import rotp.core.gametest.StandUniquenessGameTests.Fixture;
import rotp.core.gametest.StandUniquenessGameTests.TestPlayer;
import rotp.core.init.ModEntityTypes;
import rotp.core.init.power.ModStands;
import rotp.core.mechanics.standdisc.StandDiscItem;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.StandUtil;
import rotp.core.powersystem.standpower.type.StandType;
import rotp.core.subsystems.uniqueness.CreatureStandRegistry;
import rotp.core.subsystems.uniqueness.CreatureStands;

/**
 * The owner, room #860: never two true users of one Stand at the same time, players or creatures. A creature's Stand is kept
 * from everybody, in an unloaded chunk too, until it is dead or has lost it; only one nobody has met yet gives way.
 */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CreatureStandsGameTests {
	private static final String BATCH = "rotp_creature_stands";
	private static final int TICKS_FOR_A_CHUNK = 2000;
	private static final long NANOS_FOR_THE_CHUNK_WORKERS = 5_000_000L;
	// a source is told once and for good: this one says that nobody has the Stand but in its own scene
	private static boolean outsideTold;
	private static UUID goldOutside;

	private CreatureStandsGameTests() {}

	// Else hundreds of scenes, each with a creature of its own, would take each other's Stands away.
	@GameTest(template = "empty", timeoutTicks = 20, batch = BATCH)
	public static void creaturesCountOnlyWhereASceneAsksForIt(GameTestHelper helper) {
		helper.assertTrue(!StandUniquenessApi.creaturesCount(), "Creatures count before a scene asks for it");
		try (Scene scene = new Scene(helper)) {
			helper.assertTrue(StandUniquenessApi.creaturesCount(), "Creatures do not count in a scene that asks for it");
			scene.players.set(StandUniquenessGameTests.uniqueness("mobsAvoidPlayerStands"), false);
			helper.assertTrue(!StandUniquenessApi.creaturesCount(), "Creatures count although the server has turned it off");
		}
		helper.assertTrue(!StandUniquenessApi.creaturesCount(), "Creatures still count after the scene");
		helper.succeed();
	}

	// Else the players of all scenes, those who have left too, would keep their Stands from the creatures of every other one.
	@GameTest(template = "empty", timeoutTicks = 20, batch = BATCH)
	public static void aPlayersStandIsKeptFromCreaturesOnlyWhereTheyCount(GameTestHelper helper) {
		try (Scene scene = new Scene(helper)) {
			StandType diamond = scene.players.type("crazy_diamond");
			power(scene.players.join("CreatureStandI")).setStand(diamond);
			Mob husk = scene.creature(EntityType.HUSK);
			power(husk).setStand(diamond);
			helper.assertTrue(standOf(husk) == null, "The husk has the player's Stand");
			CreatureStands.setCountForTests(false);
			power(husk).setStand(diamond);
			helper.assertTrue(standOf(husk) == diamond, "A player's Stand is kept from a creature that does not count");
		}
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 20, batch = BATCH)
	public static void aCreaturesStandIsKeptFromPlayersAndCreatures(GameTestHelper helper) {
		try (Scene scene = new Scene(helper)) {
			StandType diamond = scene.players.type("crazy_diamond");
			TestPlayer player = scene.players.join("CreatureStandA");
			Mob user = scene.creature(EntityType.ZOMBIE);
			Mob other = scene.creature(EntityType.HUSK);
			helper.assertTrue(StandDiscItem.giveStandFromDisc(user, disc(diamond)) && standOf(user) == diamond,
					"Setup: the zombie did not take a free Stand from a disc");

			ItemStack disc = disc(diamond);
			player.setItemInHand(InteractionHand.MAIN_HAND, disc);
			helper.assertTrue(disc.use(scene.level, player, InteractionHand.MAIN_HAND).getResult() == InteractionResult.FAIL
							&& standOf(player) == null && disc.getCount() == 1 && player.heldMessages.equals(List.of("jojo.uniqueness.held")),
					"A disc gave a player the zombie's Stand, or was used up, or said nothing: " + player.heldMessages);
			scene.players.narrowPool(List.of(diamond));
			helper.assertTrue(StandUtil.randomStandOrError(player, player.getRandom()).right().isPresent(),
					"A player's Arrow draws the zombie's Stand");
			helper.assertTrue(scene.players.run(player, 2, "stand give @s " + diamond.getId() + " true") == 0 && standOf(player) == null
							&& scene.players.run(player, 2, "stand give " + other.getUUID() + " " + diamond.getId() + " true") == 0,
					"The command gives the zombie's Stand to a second one");
			power(other).setStand(diamond);
			helper.assertTrue(standOf(other) == null && !StandDiscItem.giveStandFromDisc(other, disc(diamond))
							&& !StandUniquenessApi.canMobGain(scene.players.server, diamond.getId(), MobStandSource.ARROW),
					"A husk has the zombie's Stand, or an Arrow may give it");

			user.kill();
			helper.assertTrue(disc.use(scene.level, player, InteractionHand.MAIN_HAND).getResult().consumesAction()
					&& standOf(player) == diamond, "The zombie is dead, and its Stand is still kept from a player");
			helper.assertTrue(!StandDiscItem.giveStandFromDisc(other, disc(diamond)) && standOf(other) == null,
					"A husk has the Stand of a player");
		}
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 20, batch = BATCH)
	public static void aCreatureThatComesWithATakenStandHasNone(GameTestHelper helper) {
		try (Scene scene = new Scene(helper)) {
			StandType diamond = scene.players.type("crazy_diamond");
			Mob user = scene.creature(EntityType.ZOMBIE);
			power(user).setStand(diamond);
			CompoundTag saved = new CompoundTag();
			helper.assertTrue(standOf(user) == diamond && user.saveAsPassenger(saved), "Setup: no zombie with a Stand");
			saved.putUUID("UUID", UUID.randomUUID());
			Mob second = scene.saved(saved);
			helper.assertTrue(second.isAddedToLevel() && standOf(second) == null && standOf(user) == diamond,
					"A creature that is summoned with its data brings the Stand a second time");

			Wolf wolf = (Wolf) scene.make(EntityType.WOLF);
			wolf.setTame(true, false);
			wolf.setOwnerUUID(scene.players.join("CreatureStandOwner").getUUID());
			power(wolf).setStand(scene.players.type("gold_experience"));
			CompoundTag tamed = new CompoundTag();
			wolf.saveWithoutId(tamed);
			tamed.putString("id", "minecraft:wolf");
			power(scene.creature(EntityType.HUSK)).setStand(scene.players.type("gold_experience"));
			Wolf ofOld = (Wolf) scene.unsaved(tamed);
			// as a chunk of a world from before the rule brings it
			scene.level.addLegacyChunkEntities(Stream.of(ofOld));
			helper.assertTrue(ofOld.isAddedToLevel() && standOf(ofOld) == scene.players.type("gold_experience"),
					"A tamed creature of an old world has lost its Stand to a wild one");
			tamed.putUUID("UUID", UUID.randomUUID());
			helper.assertTrue(standOf(scene.saved(tamed)) == null, "A tamed one out of an item brings the Stand once more");
		}
		helper.succeed();
	}

	// As the module does that gives creatures their Stands: its listener comes after the core's.
	@GameTest(template = "empty", timeoutTicks = 20, batch = BATCH)
	public static void aStandGivenWhileTheCreatureComesCounts(GameTestHelper helper) {
		try (Scene scene = new Scene(helper)) {
			StandType diamond = scene.players.type("crazy_diamond");
			Mob user = scene.make(EntityType.ZOMBIE);
			Consumer<EntityJoinLevelEvent> giver = event -> {
				if (event.getEntity() == user) {
					power(user).setStand(diamond);
				}
			};
			NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, EntityJoinLevelEvent.class, giver);
			try {
				helper.assertTrue(scene.level.addFreshEntity(user) && standOf(user) == diamond, "Setup: no zombie with a Stand");
			}
			finally {
				NeoForge.EVENT_BUS.unregister(giver);
			}
			helper.assertTrue(!StandUniquenessApi.canGain(scene.creature(EntityType.HUSK), diamond.getId()),
					"A Stand given as the zombie came into the world is free for others");
		}
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 20, batch = BATCH)
	public static void aCreatureNobodyHasMetGivesWay(GameTestHelper helper) {
		try (Scene scene = new Scene(helper)) {
			AppearedStands.looksAfterTheUnmet();
			StandType diamond = scene.players.type("crazy_diamond");
			TestPlayer player = scene.players.join("CreatureStandB");
			Mob unmet = scene.creature(EntityType.ZOMBIE);
			power(unmet).setStand(diamond);
			unmet.getPersistentData().putString(AppearedStands.UNMET_KEY, diamond.getId().toString());
			helper.assertTrue(AppearedStands.takePlace(unmet, diamond.getId(), () -> power(unmet).setStand(null))
							&& !AppearedStands.takePlace(scene.creature(EntityType.HUSK), diamond.getId(), () -> {}),
					"Setup: the place is not the zombie's alone");
			scene.players.narrowPool(List.of(diamond));
			helper.assertTrue(StandUtil.randomStandOrError(player, player.getRandom()).left().orElse(null) == diamond,
					"A creature nobody has met keeps its Stand from a player's Arrow");
			ItemStack disc = disc(diamond);
			player.setItemInHand(InteractionHand.MAIN_HAND, disc);
			disc.use(scene.level, player, InteractionHand.MAIN_HAND);
			helper.assertTrue(standOf(player) == diamond && standOf(unmet) == null && player.heldMessages.isEmpty()
							&& !AppearedStands.isPlaceTaken(scene.players.server, diamond.getId()),
					"The player has " + standOf(player) + " and the creature nobody has met " + standOf(unmet));
		}
		helper.succeed();
	}

	// As Requiem's Return to Zero and King Crimson's Epitaph put a player back, who hear of no other player's Stand.
	@GameTest(template = "empty", timeoutTicks = 20, batch = BATCH)
	public static void aPlayerPutBackGoesWithoutTheStandSomebodyElseHas(GameTestHelper helper) {
		try (Scene scene = new Scene(helper)) {
			StandType diamond = scene.players.type("crazy_diamond");
			TestPlayer player = scene.players.join("CreatureStandG");
			TestPlayer other = scene.players.join("CreatureStandH");
			Mob user = scene.creature(EntityType.ZOMBIE);
			var without = EntityStateRestore.capture(player);
			power(player).setStand(diamond);
			var with = EntityStateRestore.capture(player);
			// the other way leaves a player what came to them since
			EntityStateRestore.restore(player, without, ProofItems.GO_BACK);
			CreatureStands.settleThoseBack(scene.players.server);
			helper.assertTrue(standOf(player) == null && isFreeFor(other, diamond), "The player has the Stand no more, and it is still kept from others");

			EntityStateRestore.restore(player, with);
			CreatureStands.settleThoseBack(scene.players.server);
			helper.assertTrue(standOf(player) == diamond && !isFreeFor(other, diamond), "The player has the Stand again, and it is free for others");

			power(player).setStand(null);
			power(user).setStand(diamond);
			EntityStateRestore.restore(player, with);
			CreatureStands.settleThoseBack(scene.players.server);
			helper.assertTrue(standOf(player) == null && standOf(user) == diamond, "The player is back with the zombie's Stand");
		}
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 20, batch = BATCH)
	public static void aStandThatIsInNobodysPowerIsKeptByItsPlaceInTheWorld(GameTestHelper helper) {
		StandType gold = ModStands.GOLD_EXPERIENCE.get();
		if (!outsideTold) {
			StandUniquenessApi.registerOutsideHolder(gold.getId(), server -> goldOutside);
			outsideTold = true;
		}
		try (Scene scene = new Scene(helper)) {
			TestPlayer player = scene.players.join("CreatureStandF");
			Mob mob = scene.creature(EntityType.HUSK);
			goldOutside = mob.getUUID();
			scene.players.set(StandUniquenessGameTests.uniqueness("mobsAvoidPlayerStands"), false);
			helper.assertTrue(!isFreeFor(player, gold) && !StandUniquenessApi.canMobGain(scene.players.server, gold.getId(), MobStandSource.ARROW)
							&& StandUniquenessApi.canGain(mob, gold.getId()),
					"The Stand on somebody's back is free for others, or its bearer keeps it from themselves");
			goldOutside = null;
			helper.assertTrue(isFreeFor(player, gold) && StandUniquenessApi.canMobGain(scene.players.server, gold.getId(), MobStandSource.ARROW),
					"The Stand is not in the world, and nobody gets it");
		}
		finally {
			goldOutside = null;
		}
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 20, batch = BATCH)
	public static void whoTurnsTakesTheirStandAlongAndKeepsIt(GameTestHelper helper) {
		try (Scene scene = new Scene(helper)) {
			StandType diamond = scene.players.type("crazy_diamond");
			Mob pig = scene.creature(EntityType.PIG);
			power(pig).setStand(diamond);
			pig.thunderHit(scene.level, EntityType.LIGHTNING_BOLT.create(scene.level));
			ZombifiedPiglin piglin = scene.level.getEntitiesOfClass(ZombifiedPiglin.class, pig.getBoundingBox().inflate(1.0D)).getFirst();
			scene.entities.add(piglin);
			Mob other = scene.creature(EntityType.HUSK);
			helper.assertTrue(pig.isRemoved() && standOf(piglin) == diamond && !StandUniquenessApi.canGain(other, diamond.getId()),
					"The piglin has " + standOf(piglin) + ", and its Stand is free for others");
			piglin.discard();
			helper.assertTrue(StandUniquenessApi.canGain(other, diamond.getId()), "The piglin is gone, and its Stand is still kept");
		}
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 20, batch = BATCH)
	public static void aSecondKidWaitsForBoyIIMan(GameTestHelper helper) {
		try (Scene scene = new Scene(helper)) {
			Mob first = scene.kid();
			Mob second = scene.kid();
			helper.assertTrue(standOf(first) == ModStands.BOY_II_MAN.get() && standOf(second) == null, "Two kids with Boy II Man");
			TestPlayer player = scene.players.join("CreatureStandC");
			second.interact(player, InteractionHand.MAIN_HAND);
			helper.assertTrue(standOf(second) == null, "The second kid has Boy II Man while the first is there");
			first.discard();
			second.interact(player, InteractionHand.MAIN_HAND);
			helper.assertTrue(standOf(second) == ModStands.BOY_II_MAN.get(), "The first kid is gone, and the second has no Stand yet");
			ServerSavedData.get(scene.players.server).rpsPvpGames.remove(player.getUUID());
		}
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 20, batch = BATCH)
	public static void aCopyOutsideTheWorldIsNoSecondUser(GameTestHelper helper) {
		var rule = JojoMod.resLoc("gametest_sim_creature_stand");
		try (Scene scene = new Scene(helper)) {
			StandType diamond = scene.players.type("crazy_diamond");
			Mob user = scene.creature(EntityType.ZOMBIE);
			power(user).setStand(diamond);
			Mob copy = scene.make(EntityType.ZOMBIE);
			copy.setUUID(user.getUUID());
			EntitySimulations.register(rule, entity -> entity == copy);
			try {
				power(copy).setStand(diamond);
				helper.assertTrue(standOf(copy) == diamond, "The rule keeps a copy from its original's Stand");
				power(copy).setStand(null);
			}
			finally {
				EntitySimulations.unregister(rule);
			}
			helper.assertTrue(!StandUniquenessApi.canGain(scene.creature(EntityType.HUSK), diamond.getId()),
					"A copy that lost the Stand has freed the original's");
		}
		helper.succeed();
	}

	// Its region file deleted, or taken out by another mod: nobody is told of it.
	@GameTest(template = "empty", timeoutTicks = 20, batch = BATCH)
	public static void aCreatureThatIsGoneWithoutAWordKeepsNothing(GameTestHelper helper) {
		try (Scene scene = new Scene(helper)) {
			StandType diamond = scene.players.type("crazy_diamond");
			TestPlayer player = scene.players.join("CreatureStandE");
			Mob user = scene.creature(EntityType.ZOMBIE);
			power(user).setStand(diamond);
			user.setPos(user.position().add(16.0D, 0.0D, 0.0D));
			helper.assertTrue(new ChunkPos(CreatureStandRegistry.get(scene.players.server).row(user.getUUID()).lastSeen()).equals(user.chunkPosition()),
					"It has walked on, and is looked for where it was");
			StandType gold = scene.players.type("gold_experience");
			Mob ridden = scene.creature(EntityType.HORSE);
			power(ridden).setStand(gold);
			// as the game takes it out with the player who logs out on its back
			ridden.setRemoved(Entity.RemovalReason.UNLOADED_WITH_PLAYER);
			helper.assertTrue(!isFreeFor(player, gold), "The Stand of a horse that left with its rider is free");
			CreatureStands.release(scene.players.server, ridden.getUUID());
			helper.assertTrue(isFreeFor(player, gold), "An operator cannot free it");

			var registries = scene.level.registryAccess();
			CompoundTag record = CreatureStandRegistry.get(scene.players.server).save(new CompoundTag(), registries);
			user.discard();
			record.getList("Creatures", Tag.TAG_COMPOUND).getCompound(0).putUUID("Creature", UUID.randomUUID());
			scene.players.server.overworld().getDataStorage().set(CreatureStandRegistry.FILE_NAME, CreatureStandRegistry.load(record, registries));
			helper.assertTrue(CreatureStandRegistry.get(scene.players.server).rows().size() == 1 && isFreeFor(player, diamond)
							&& CreatureStandRegistry.get(scene.players.server).rows().isEmpty(),
					"A creature that is not where it was last keeps its Stand: " + CreatureStandRegistry.get(scene.players.server).rows());
		}
		helper.succeed();
	}

	// The far chunk goes and comes the way the game does it.
	@GameTest(template = "empty", timeoutTicks = 4 * TICKS_FOR_A_CHUNK, batch = "rotp_creature_stands_unloaded")
	public static void aCreatureInAnUnloadedChunkKeepsItsStand(GameTestHelper helper) {
		Scene scene = new Scene(helper);
		StandType diamond = scene.players.type("crazy_diamond");
		TestPlayer player = scene.players.join("CreatureStandD");
		BlockPos far = helper.absolutePos(BlockPos.ZERO).offset(1000, 2, 0);
		ChunkPos chunk = new ChunkPos(far);
		Runnable end = () -> {
			scene.level.setChunkForced(chunk.x, chunk.z, false);
			scene.close();
		};
		scene.level.setChunkForced(chunk.x, chunk.z, true);
		when(helper, end, "the far chunk ticks", () -> scene.level.isPositionEntityTicking(far)
				&& scene.level.areEntitiesLoaded(chunk.toLong()), () -> {
			Mob there = scene.make(EntityType.ZOMBIE);
			there.setPersistenceRequired();
			there.moveTo(Vec3.atBottomCenterOf(far));
			helper.assertTrue(scene.level.addFreshEntity(there), "Setup: no zombie in the far chunk");
			power(there).setStand(diamond);
			UUID id = there.getUUID();
			scene.level.setChunkForced(chunk.x, chunk.z, false);
			when(helper, end, "the far chunk is unloaded", () -> !scene.level.areEntitiesLoaded(chunk.toLong())
					&& scene.level.getChunkSource().getChunkNow(chunk.x, chunk.z) == null, () -> {
				helper.assertTrue(!isFreeFor(player, diamond) && scene.players.run(player, 2, "stand_registry list") >= 1,
						"Its chunk is unloaded, and its Stand is free");
				scene.level.setChunkForced(chunk.x, chunk.z, true);
				when(helper, end, "the zombie is back", () -> scene.level.getEntity(id) != null, () -> {
					Mob back = (Mob) scene.level.getEntity(id);
					helper.assertTrue(standOf(back) == diamond && !isFreeFor(player, diamond), "It is back without its Stand, or that is free");
					back.discard();
					helper.assertTrue(isFreeFor(player, diamond), "It is gone for good, and its Stand is still kept");
					end.run();
					helper.succeed();
				});
			});
		});
	}

	private static boolean isFreeFor(TestPlayer player, StandType stand) {
		return StandUniquenessApi.canPlayerGain(player, stand.getId());
	}

	private static void when(GameTestHelper helper, Runnable end, String what, BooleanSupplier happened, Runnable then) {
		when(helper, end, what, happened, then, TICKS_FOR_A_CHUNK);
	}

	private static void when(GameTestHelper helper, Runnable end, String what, BooleanSupplier happened, Runnable then, int ticks) {
		helper.runAfterDelay(1, () -> {
			if (!happened.getAsBoolean() && ticks > 0) {
				// this server's ticks take no time of their own, and a chunk is made and read beside them
				LockSupport.parkNanos(NANOS_FOR_THE_CHUNK_WORKERS);
				when(helper, end, what, happened, then, ticks - 1);
				return;
			}
			try {
				helper.assertTrue(happened.getAsBoolean(), "It did not come to this: " + what);
				then.run();
			}
			catch (RuntimeException | Error failure) {
				end.run();
				throw failure;
			}
		});
	}

	private static StandPower power(LivingEntity entity) {
		return PowerClass.STAND.attachGet(entity);
	}

	private static StandType standOf(LivingEntity entity) {
		return power(entity).getPowerType();
	}

	private static ItemStack disc(StandType stand) {
		return StandDiscItem.withStand(new StandInstance(stand));
	}

	/** Players and settings as {@link Fixture} has them, creatures that count, and all of it put back. */
	private static final class Scene implements AutoCloseable {
		final GameTestHelper helper;
		final ServerLevel level;
		final Fixture players;
		final List<Entity> entities = new ArrayList<>();
		private final GameTestStandUsers.AutoCloseableScope counted;

		Scene(GameTestHelper helper) {
			this.helper = helper;
			level = helper.getLevel();
			players = new Fixture(helper, StandUniquenessGameTests.ONE_PLAYER_EACH);
			counted = GameTestStandUsers.counted(players.server);
		}

		/** Not in the world yet. */
		<T extends Mob> T make(EntityType<T> type) {
			T mob = type.create(level);
			helper.assertTrue(mob != null, "Could not create " + type);
			mob.moveTo(helper.absoluteVec(new Vec3(1.5D, 2.0D, 1.5D)));
			mob.setNoAi(true);
			// as the module that gives creatures Stands does for each of them
			PowerClass.STAND.attachPower(mob);
			entities.add(mob);
			return mob;
		}

		<T extends Mob> T creature(EntityType<T> type) {
			T mob = make(type);
			helper.assertTrue(level.addFreshEntity(mob), "Could not add " + type);
			return mob;
		}

		Mob kid() {
			Mob kid = make(ModEntityTypes.RPS_KID.get());
			kid.finalizeSpawn(level, level.getCurrentDifficultyAt(kid.blockPosition()), MobSpawnType.COMMAND, null);
			helper.assertTrue(level.addFreshEntity(kid), "Could not add a kid");
			return kid;
		}

		/** Not in the world yet. */
		Mob unsaved(CompoundTag data) {
			Mob mob = (Mob) EntityType.create(data, level).orElseThrow();
			entities.add(mob);
			return mob;
		}

		Mob saved(CompoundTag data) {
			Mob mob = unsaved(data);
			helper.assertTrue(level.addFreshEntity(mob), "The saved creature is not let in");
			return mob;
		}

		@Override
		public void close() {
			entities.forEach(Entity::discard);
			counted.close();
			players.close();
		}
	}
}
