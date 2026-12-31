package rotp.core.gametest;

import java.util.UUID;

import javax.annotation.Nullable;

import rotp.core.api.history.AreaHistory;
import rotp.core.api.history.AreaRules;
import rotp.core.api.history.AreaShape;
import rotp.core.api.history.AreaWritten;
import rotp.core.api.history.RewindRequest;
import rotp.core.api.history.WholeWorldRequest;
import rotp.core.api.history.WholeWorldSession;
import rotp.core.api.stand.StandUniquenessApi;
import rotp.core.core.JojoMod;
import rotp.core.init.power.ModStands;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.type.StandType;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** A Stand has one user after a rewind too, players and creatures alike: whoever the rewind leaves as they are keeps it. */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CreatureStandsRewindGameTests {
	private static final String BATCH = "jojo_ripples_creature_stands_";
	private static final StandType DIAMOND = ModStands.CRAZY_DIAMOND.get();
	private static final StandType GOLD = ModStands.GOLD_EXPERIENCE.get();

	private final GameTestHelper helper;
	private final WorldHistoryScene scene;
	/** Of the mark, in the middle of the scene. */
	private final Mob user;
	private final Mob another;
	/** Far from it, in no square and no place of these scenes. */
	private final Mob outside;

	private CreatureStandsRewindGameTests(GameTestHelper helper, WorldHistoryScene scene) {
		this.helper = helper;
		this.scene = scene;
		scene.floor(2);
		scene.afterTest(GameTestStandUsers.counted(scene.server)::close);
		ChunkPos far = WorldHistorySquareGameTests.farChunk(scene);
		scene.afterTest(() -> WorldHistoryDataGameTests.clearFarPlace(scene.level, far));
		user = creature(EntityType.PIG, scene.at(2, 2, 2).getBottomCenter());
		another = creature(EntityType.ZOMBIE, scene.at(3, 2, 2).getBottomCenter());
		outside = creature(EntityType.HUSK, WorldHistorySquareGameTests.in(scene, far, 8, 8).getBottomCenter());
		give(user, DIAMOND);
	}

	@GameTest(template = "empty", timeoutTicks = 60, batch = BATCH + "square_outside")
	public static void aStandThatIsOutsideTheSquareByNowDoesNotComeBack(GameTestHelper helper) {
		CreatureStandsRewindGameTests test = new CreatureStandsRewindGameTests(helper, new WorldHistoryScene(helper));
		ServerPlayer player = test.scene.player(1.5, 2.0, 1.5);
		Mob second = test.creature(EntityType.HUSK, test.outside.position().add(2.0, 0.0, 0.0));
		give(player, GOLD);
		WholeWorldSession mark = test.square();
		helper.runAfterDelay(2, () -> {
			test.goesOver(DIAMOND, test.user, test.outside);
			test.goesOver(GOLD, player, second);
			test.scene.rewind(mark, RewindRequest.EVERYTHING);
		});
		helper.runAfterDelay(4, () -> {
			test.scene.rewound();
			test.has(DIAMOND, test.outside);
			test.has(GOLD, second);
			helper.assertTrue(standOf(test.there(test.user)) == null, "The pig is back with the Stand of a husk outside");
			helper.assertTrue(standOf(test.scene.online(player.getUUID())) == null, "The player is back with the Stand of a husk outside");
			helper.succeed();
		});
	}

	@GameTest(template = "empty", timeoutTicks = 60, batch = BATCH + "square_inside")
	public static void aStandGoesBackToWhoeverHadItInTheSquare(GameTestHelper helper) {
		CreatureStandsRewindGameTests test = new CreatureStandsRewindGameTests(helper, new WorldHistoryScene(helper));
		WholeWorldSession mark = test.square();
		helper.runAfterDelay(2, () -> {
			test.user.discard();
			give(test.another, DIAMOND);
			test.has(DIAMOND, test.another);
			test.scene.rewind(mark, RewindRequest.EVERYTHING);
		});
		helper.runAfterDelay(4, () -> {
			test.scene.rewound();
			test.has(DIAMOND, test.user);
			helper.assertTrue(standOf(test.there(test.another)) == null, "The zombie still has the pig's Stand");
			helper.succeed();
		});
	}

	@GameTest(template = "empty", timeoutTicks = 60, batch = BATCH + "world")
	public static void whoIsBackWithTheWorldKeepsTheirStandFromOthers(GameTestHelper helper) {
		CreatureStandsRewindGameTests test = new CreatureStandsRewindGameTests(helper, new WorldHistoryScene(helper));
		WholeWorldSession mark = test.scene.open("creature_stands");
		helper.runAfterDelay(2, () -> {
			test.user.discard();
			give(test.outside, GOLD);
			helper.assertTrue(test.isFree(DIAMOND) && !test.isFree(GOLD), "Setup: the pig still keeps its Stand, or the husk does not");
			test.scene.rewind(mark, RewindRequest.EVERYTHING);
		});
		helper.runAfterDelay(4, () -> {
			test.scene.rewound();
			test.has(DIAMOND, test.user);
			helper.assertTrue(standOf(test.there(test.outside)) == null && test.isFree(GOLD),
					"A Stand that nobody has got yet is kept from others");
			helper.succeed();
		});
	}

	@GameTest(template = "empty", timeoutTicks = 60, batch = BATCH + "world_left_alone")
	public static void whoeverTheWorldLeavesAloneKeepsWhatTheyHaveGot(GameTestHelper helper) {
		CreatureStandsRewindGameTests test = new CreatureStandsRewindGameTests(helper, new WorldHistoryScene(helper));
		WholeWorldSession mark = test.scene.open("creature_stands");
		helper.runAfterDelay(2, () -> {
			test.goesOver(DIAMOND, test.user, test.outside);
			test.scene.rewind(mark, RewindRequest.EVERYTHING.leaving(test.outside.getUUID()));
		});
		helper.runAfterDelay(4, () -> {
			test.scene.rewound();
			test.has(DIAMOND, test.outside);
			helper.assertTrue(standOf(test.there(test.user)) == null, "The pig is back with the Stand of the husk the world leaves alone");
			helper.succeed();
		});
	}

	@GameTest(template = "empty", timeoutTicks = 400, batch = BATCH + "area")
	public static void aPlaceDoesNotBringAStandASecondTime(GameTestHelper helper) {
		WorldHistoryScene scene = AreaHistoryGameTests.scene(helper);
		AreaShape shape = new AreaShape(scene.at(2, 2, 2), 2, 2, 1);
		AreaHistoryGameTests.whenLoaded(scene, shape, () -> {
			CreatureStandsRewindGameTests test = new CreatureStandsRewindGameTests(helper, scene);
			UUID note = AreaHistoryGameTests.note(scene, shape);
			test.user.remove(Entity.RemovalReason.KILLED);
			give(test.outside, DIAMOND);
			test.writeBack(note, () -> {
				test.has(DIAMOND, test.outside);
				helper.assertTrue(standOf(test.there(test.user)) == null, "The pig is back with the Stand of a husk far away");

				test.there(test.user).remove(Entity.RemovalReason.KILLED);
				PowerClass.STAND.attachGet(test.outside).setStand(null);
				test.writeBack(note, () -> {
					test.has(DIAMOND, test.user);
					helper.succeed();
				});
			});
		});
	}

	// ---- helpers

	private WholeWorldSession square() {
		return scene.open(WholeWorldRequest.of(JojoMod.resLoc("gametest_creature_stands"), null,
				new WholeWorldRequest.Square(scene.level.dimension(), new ChunkPos(scene.at(2, 2, 2)), 1)));
	}

	private void writeBack(UUID note, Runnable then) {
		AreaHistoryGameTests.atSafePoint(scene, () -> {
			AreaWritten written = AreaHistory.planNote(scene.server, note, AreaRules.NONE).write(AreaHistoryGameTests.label());
			helper.assertTrue(written.written(), "the place is written back: " + written);
		}, then);
	}

	private Mob creature(EntityType<? extends Mob> type, Vec3 at) {
		Mob mob = type.create(scene.level);
		helper.assertTrue(mob != null, "Could not create " + type);
		mob.moveTo(at);
		mob.setNoAi(true);
		mob.setPersistenceRequired();
		PowerClass.STAND.attachPower(mob);
		helper.assertTrue(scene.level.addFreshEntity(mob), "Could not add " + type);
		return mob;
	}

	private static void give(LivingEntity being, StandType stand) {
		PowerClass.STAND.attachGet(being).setStand(stand);
	}

	private void goesOver(StandType stand, LivingEntity from, LivingEntity to) {
		PowerClass.STAND.attachGet(from).setStand(null);
		give(to, stand);
		helper.assertTrue(standOf(from) == null && standOf(to) == stand, "Setup: the Stand did not go over");
	}

	private Mob there(Mob creature) {
		Entity now = scene.level.getEntity(creature.getUUID());
		helper.assertTrue(now instanceof Mob, creature + " is not there");
		return (Mob) now;
	}

	@Nullable
	private static StandType standOf(LivingEntity being) {
		return PowerClass.STAND.attachGet(being).getPowerType();
	}

	private boolean isFree(StandType stand) {
		return StandUniquenessApi.canMobGain(scene.server, stand.getId(), StandUniquenessApi.MobStandSource.ARROW);
	}

	/** They have it, and it is kept from others. */
	private void has(StandType stand, Mob creature) {
		Mob now = there(creature);
		helper.assertTrue(standOf(now) == stand && StandUniquenessApi.canGain(now, stand.getId()) && !isFree(stand),
				creature + " has " + standOf(now) + ", and " + stand.getId() + " is free: " + isFree(stand));
	}
}
