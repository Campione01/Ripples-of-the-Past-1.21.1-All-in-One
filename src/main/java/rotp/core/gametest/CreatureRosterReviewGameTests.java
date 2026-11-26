package rotp.core.gametest;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import rotp.core.api.creature.CoreOrders;
import rotp.core.api.creature.CreaturePanels;
import rotp.core.api.creature.CreatureSquads;
import rotp.core.api.creature.FollowerRow;
import rotp.core.api.creature.OrderParam;
import rotp.core.core.JojoMod;
import rotp.core.impl.stands.goldexperience.GECreatedLifeformEffect;
import rotp.core.network.c2s.ClFollowerPanelPacket;
import rotp.core.network.s2c.TrCreatureSquadPacket;
import rotp.core.network.s2c.TrFollowerRosterPacket;
import rotp.core.subsystems.creature.CommanderState;
import rotp.core.subsystems.creature.FollowerRosters;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Wolf;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CreatureRosterReviewGameTests {
	private static final String BATCH = "jojo_ripples_creature_review_roster";
	private static final String AGED = "jojo_ripples_creature_review_roster_aged";
	private static final int AGE = GECreatedLifeformEffect.COUNTED_TICKS + 20;
	private static final int TIMEOUT = AGE + GameTestWorldAge.SPARE_TICKS;

	private CreatureRosterReviewGameTests() {}

	@GameTest(template = "empty", batch = BATCH)
	public static void aLoadedDistantCountingLifeformCanTakePanelOrders(GameTestHelper helper) {
		CreatureScene scene = CreatureScene.open(helper, 196);
		var owner = scene.player("FarFormOwner", scene.at(0, 0));
		var power = scene.goldExperience(owner, false);
		var location = scene.at(150, 0);
		new GameTestChunkTickets(helper).holdChunk(new ChunkPos(BlockPos.containing(location)));
		var cow = scene.mob(EntityType.COW, location, false);
		var record = scene.lifeform(power, cow);
		record.updateTarget(scene.level);
		helper.assertTrue(scene.level.getEntity(cow.getUUID()) == cow && record.countsTowardLimit(scene.level.getGameTime()),
				"The distant lifeform must be loaded and counting");
		owner.recordPackets();
		ClFollowerPanelPacket.list().handle(owner);
		FollowerRow row = owner.sent(TrFollowerRosterPacket.class).getLast().rows().stream()
				.filter(candidate -> candidate.id().equals(cow.getUUID())).findFirst().orElse(null);
		helper.assertTrue(row != null && row.orderable() && row.entityId() == cow.getId()
				&& row.offered().contains(CoreOrders.STAY.getId()), "A loaded distant lifeform got an unavailable roster row");
		ClFollowerPanelPacket.order(List.of(cow.getUUID()), CoreOrders.STAY.getId(), OrderParam.NONE).handle(owner);
		helper.assertTrue(!owner.sent(TrFollowerRosterPacket.class).getLast().refused(),
				"The owner could not order the loaded distant lifeform");
		helper.succeed();
	}

	@GameTest(template = "empty", batch = AGED, timeoutTicks = TIMEOUT)
	public static void commandableRowsSurviveThePermanentRosterCap(GameTestHelper helper) {
		GameTestWorldAge.whenOlderThan(helper, AGE, () -> {
			CreatureScene scene = CreatureScene.open(helper, 196);
			var owner = scene.player("RosterCapOwner", scene.at(0, 0));
			var power = scene.goldExperience(owner, false);
			for (int i = 0; i < 65; i++) {
				var cow = scene.mob(EntityType.COW, scene.at(i % 9 - 4, i / 9 - 4), false);
				scene.lifeformCreatedAt(power, cow, scene.level.getGameTime() - GECreatedLifeformEffect.COUNTED_TICKS);
			}
			var active = scene.mob(EntityType.COW, scene.at(12, 0), false);
			scene.lifeform(power, active);
			power.userStandEffects.tick();
			helper.assertTrue(FollowerRosters.MAX_ROWS == 64, "The fixture uses the 64-row wire limit");
			List<FollowerRow> rows = CreaturePanels.rowsOf(owner);
			helper.assertTrue(rows.size() == 64 && rows.getFirst().id().equals(active.getUUID())
					&& rows.getFirst().orderable() && rows.stream().filter(FollowerRow::permanent).count() == 63,
					"Nearby permanent records displaced a commandable follower");
			helper.succeed();
		});
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void aSquadMemberDropsOnUnloadAndDoesNotReturnWithTheSameUuid(GameTestHelper helper) {
		CreatureScene scene = CreatureScene.open(helper, 197);
		var owner = scene.player("SquadLeave", scene.at(0, 0));
		var wolf = scene.tamed(EntityType.WOLF, owner, scene.at(3, 0), false);
		owner.recordPackets();
		helper.assertTrue(CreatureSquads.toggle(owner, wolf), "The wolf could not join the squad");
		CompoundTag saved = wolf.saveWithoutId(new CompoundTag());
		wolf.setRemoved(net.minecraft.world.entity.Entity.RemovalReason.UNLOADED_TO_CHUNK);
		helper.assertTrue(!CommanderState.get(owner).squad().contains(wolf.getUUID())
				&& owner.sent(TrCreatureSquadPacket.class).getLast().entityIds().length == 0,
				"An unloaded member stayed in the squad until a later query");
		Wolf reloaded = EntityType.WOLF.create(scene.level);
		reloaded.load(saved);
		scene.onClose(reloaded::discard);
		helper.assertTrue(scene.level.addFreshEntity(reloaded) && reloaded.getUUID().equals(wolf.getUUID())
				&& CreatureSquads.members(owner).isEmpty(), "Reload implicitly rejoined a former squad member");
		helper.succeed();
	}

	@GameTest(template = "empty", batch = AGED, timeoutTicks = TIMEOUT)
	public static void aSquadMemberDropsAtPermanenceAndTheClientGetsTheRemoval(GameTestHelper helper) {
		CreatureScene scene = CreatureScene.open(helper, 197);
		var owner = scene.player("SquadAge", scene.at(0, 0));
		var power = scene.goldExperience(owner, false);
		var cow = scene.mob(EntityType.COW, scene.at(3, 0), false);
		owner.recordPackets();
		long wait = Math.max(1L, AGE - scene.level.getGameTime());
		helper.runAfterDelay(wait, () -> {
			scene.lifeformCreatedAt(power, cow, scene.level.getGameTime() - GECreatedLifeformEffect.COUNTED_TICKS + 1);
			power.userStandEffects.tick();
			helper.assertTrue(CreatureSquads.toggle(owner, cow), "The counting lifeform could not join the squad");
		});
		helper.runAfterDelay(wait + 2, () -> {
			helper.assertTrue(cow.isAlive() && CommanderState.get(owner).squad().isEmpty()
					&& owner.sent(TrCreatureSquadPacket.class).getLast().entityIds().length == 0,
					"The squad kept a lifeform after the end of its bond");
			helper.succeed();
		});
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void dimensionChangeAndLogoutResetTheSquad(GameTestHelper helper) {
		CreatureScene scene = CreatureScene.open(helper, 198);
		var owner = scene.player("SquadSession", scene.at(0, 0));
		var wolf = scene.tamed(EntityType.WOLF, owner, scene.at(3, 0), false);
		owner.recordPackets();
		helper.assertTrue(CreatureSquads.toggle(owner, wolf), "The wolf could not join before the dimension change");
		NeoForge.EVENT_BUS.post(new PlayerEvent.PlayerChangedDimensionEvent(owner, Level.OVERWORLD, Level.NETHER));
		helper.assertTrue(CommanderState.get(owner).squad().isEmpty()
				&& owner.sent(TrCreatureSquadPacket.class).getLast().entityIds().length == 0,
				"A dimension change retained the old squad");
		helper.assertTrue(CreatureSquads.toggle(owner, wolf), "The wolf could not join again before logout");
		NeoForge.EVENT_BUS.post(new PlayerEvent.PlayerLoggedOutEvent(owner));
		helper.assertTrue(CommanderState.get(owner).squad().isEmpty(), "Logout retained the old squad");
		helper.succeed();
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void theFirstSquadMembersProfileSetsAndRechecksCapacity(GameTestHelper helper) {
		CreatureScene scene = CreatureScene.open(helper, 199);
		var owner = scene.player("SquadCapacity", scene.at(0, 0));
		Wolf leader = squadWolf(scene, owner, 1, CreatureScene.LIMITED_TAG);
		List<Wolf> others = new ArrayList<>();
		for (int i = 0; i < 5; i++) {
			others.add(squadWolf(scene, owner, 2 + i, CreatureScene.UNLIMITED_TAG));
		}
		helper.assertTrue(CreatureSquads.toggle(owner, leader), "The limited leader did not join");
		for (int i = 0; i < 3; i++) {
			helper.assertTrue(CreatureSquads.toggle(owner, others.get(i)), "A legal member was refused");
		}
		helper.assertTrue(!CreatureSquads.toggle(owner, others.get(3)),
				"A candidate's larger profile overrode the first member's limit");

		CreatureSquads.clear(owner);
		leader.removeTag(CreatureScene.LIMITED_TAG);
		leader.addTag(CreatureScene.UNLIMITED_TAG);
		helper.assertTrue(CreatureSquads.toggle(owner, leader), "The unlimited leader did not join");
		for (Wolf wolf : others) {
			helper.assertTrue(CreatureSquads.toggle(owner, wolf), "A member within the unlimited leader's limit was refused");
		}
		leader.removeTag(CreatureScene.UNLIMITED_TAG);
		leader.addTag(CreatureScene.LIMITED_TAG);
		helper.assertTrue(CreatureSquads.members(owner).equals(List.of(leader, others.get(0), others.get(1), others.get(2))),
				"A leader's profile change did not trim the squad to its current limit");
		helper.succeed();
	}

	private static Wolf squadWolf(CreatureScene scene, CreatureScene.TestPlayer owner, int x, String profile) {
		Wolf wolf = scene.tamed(EntityType.WOLF, owner, scene.at(x, 1), false);
		wolf.removeTag(CreatureScene.TEST_TAG);
		wolf.addTag(profile);
		return wolf;
	}
}
