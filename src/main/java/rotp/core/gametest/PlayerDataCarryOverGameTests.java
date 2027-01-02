package rotp.core.gametest;

import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

import rotp.core.ServerSavedData;
import rotp.core.api.entity.PlayerDataCarryOver;
import rotp.core.api.history.RewindRequest;
import rotp.core.api.history.WholeWorldSession;
import rotp.core.api.power.AbilityRefusals;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.core.JojoMod;
import rotp.core.impl.npc.rps.RockPaperScissorsGame.Pick;
import rotp.core.impl.stands.boyiiman.BoyIIManMatches;
import rotp.core.impl.stands.boyiiman.BoyIIManTheft;
import rotp.core.impl.stands.boyiiman.BoyIIManTheft.StolenRef;
import rotp.core.init.power.ModStands;
import rotp.core.network.c2s.ClRPSGameInputPacket;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.condition.ConditionCheck;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.type.StandType;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * What a player keeps when the game makes a new player of them without a death. Leaving the End for the first time is the
 * call these scenes make: PlayerList.respawn that keeps everything, with the clone event the game posts in it.
 */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class PlayerDataCarryOverGameTests {
	private static final String BATCH = "jojo_ripples_player_data_carry_over";
	private static final String NAMED = "jojo_ripples:gametest_named";
	private static final String NOT_NAMED = "jojo_ripples:gametest_not_named";
	// BoyIIManTheft looks every 100 ticks of a body whether the two sides still name each other
	private static final int PAST_THE_THEFTS_CHECK_TICKS = 110;

	private PlayerDataCarryOverGameTests() {}

	@GameTest(template = "empty", batch = BATCH)
	public static void aNamedKeyGoesOverAndNoOther(GameTestHelper helper) {
		PlayerDataCarryOver.register(NAMED);
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		ServerPlayer old = scene.player(2.5, 2.0, 2.5);
		CompoundTag value = mark(old);

		ServerPlayer now = leaveTheEnd(scene, old);
		CompoundTag data = now.getPersistentData();
		helper.assertTrue(value.equals(data.get(NAMED)), "The named key did not go over: " + data);
		helper.assertFalse(data.contains(NOT_NAMED), "A key nobody named went over");
		old.getPersistentData().getCompound(NAMED).putInt("Value", 8);
		helper.assertTrue(value.equals(data.get(NAMED)), "The new player shares the tag with the old one");
		helper.succeed();
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void aDeathCarriesNothing(GameTestHelper helper) {
		PlayerDataCarryOver.register(NAMED);
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		ServerPlayer old = scene.player(2.5, 2.0, 2.5);
		mark(old);
		old.die(old.damageSources().generic());

		ServerPlayer now = scene.server.getPlayerList().respawn(old, false, Entity.RemovalReason.KILLED);
		now.connection.player = now;
		helper.assertFalse(now.getPersistentData().contains(NAMED), "The named key went through a death");
		helper.succeed();
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void aModulesOwnListenerStillTakesItsKeyAway(GameTestHelper helper) {
		PlayerDataCarryOver.register(NAMED);
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		ServerPlayer old = scene.player(2.5, 2.0, 2.5);
		mark(old);
		boolean[] wasThere = {false};
		Consumer<PlayerEvent.Clone> module = event -> {
			if (event.getOriginal() == old) {
				wasThere[0] = event.getEntity().getPersistentData().contains(NAMED);
				event.getEntity().getPersistentData().remove(NAMED);
			}
		};
		NeoForge.EVENT_BUS.addListener(EventPriority.HIGH, false, PlayerEvent.Clone.class, module);
		ServerPlayer now;
		try {
			now = leaveTheEnd(scene, old);
		}
		finally {
			NeoForge.EVENT_BUS.unregister(module);
		}
		helper.assertTrue(wasThere[0], "The key came after the module's own listener");
		helper.assertFalse(now.getPersistentData().contains(NAMED), "The key was put back after the module took it away");
		helper.succeed();
	}

	@GameTest(template = "empty", batch = BATCH, timeoutTicks = PAST_THE_THEFTS_CHECK_TICKS + 20)
	public static void aThiefLeavesTheEndWithTheStolenAbility(GameTestHelper helper) {
		Theft theft = Theft.commit(new WorldHistoryScene(helper));
		ServerPlayer thief = leaveTheEnd(theft.scene, theft.thief);
		assertTheftStands(helper, theft.ref, thief, theft.victim);
		helper.runAfterDelay(PAST_THE_THEFTS_CHECK_TICKS, () -> {
			assertTheftStands(helper, theft.ref, thief, theft.victim);
			helper.succeed();
		});
	}

	@GameTest(template = "empty", batch = BATCH, timeoutTicks = PAST_THE_THEFTS_CHECK_TICKS + 20)
	public static void aRobbedPlayerLeavesTheEndWithoutTheStolenAbility(GameTestHelper helper) {
		Theft theft = Theft.commit(new WorldHistoryScene(helper));
		ServerPlayer victim = leaveTheEnd(theft.scene, theft.victim);
		assertTheftStands(helper, theft.ref, theft.thief, victim);
		helper.runAfterDelay(PAST_THE_THEFTS_CHECK_TICKS, () -> {
			assertTheftStands(helper, theft.ref, theft.thief, victim);
			helper.succeed();
		});
	}

	// A lost round weakens the loser's Stand until the match ends, and the match cannot reach a loser who is reading the
	// credits when it does.
	@GameTest(template = "empty", batch = BATCH, timeoutTicks = 40)
	public static void aLostRoundWeighsOnTheNewPlayerOnlyWhileTheMatchIsOn(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		ServerPlayer winner = user(scene, 1.5, ModStands.BOY_II_MAN.get());
		ServerPlayer loser = user(scene, 3.5, ModStands.STAR_PLATINUM.get());
		scene.afterTest(() -> {
			ServerSavedData data = ServerSavedData.get(scene.server);
			data.rpsPvpGames.remove(winner.getUUID());
			data.rpsPvpGames.remove(loser.getUUID());
		});
		BoyIIManMatches.challenge(winner, loser, false);
		BoyIIManMatches.accept(loser);
		ClRPSGameInputPacket.handleOnServer(winner, ClRPSGameInputPacket.pick(Pick.ROCK));
		ClRPSGameInputPacket.handleOnServer(loser, ClRPSGameInputPacket.pick(Pick.SCISSORS));
		helper.assertTrue(BoyIIManMatches.isPlaying(loser.getUUID()) && BoyIIManTheft.victimTempThirds(loser) == 1,
				"Fixture: the lost round took no third of the loser's Stand");

		ServerPlayer playing = leaveTheEnd(scene, loser);
		helper.assertTrue(BoyIIManMatches.isPlaying(playing.getUUID()) && BoyIIManTheft.victimTempThirds(playing) == 1,
				"The new player got the third back in the middle of the match");
		playing.showEndCredits();
		helper.runAfterDelay(2, () -> {
			helper.assertFalse(BoyIIManMatches.isPlaying(playing.getUUID()), "Fixture: the match went on without the loser");
			ServerPlayer now = leaveTheEnd(scene, playing);
			helper.assertTrue(BoyIIManTheft.victimTempThirds(now) == 0,
					"The new player's Stand is still weakened by a match that is over");
			helper.succeed();
		});
	}

	// a rewind makes the new player by the same call, and what came after the mark must not go over in it
	@GameTest(template = "empty", batch = BATCH + "_rewind")
	public static void aRewindTakesALaterTheftBack(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		scene.floor(2);
		ServerPlayer thief = user(scene, 1.5, ModStands.BOY_II_MAN.get());
		ServerPlayer victim = user(scene, 3.5, ModStands.STAR_PLATINUM.get());
		WholeWorldSession session = scene.open("player_data_carry_over");
		helper.runAfterDelay(1, () -> Theft.commit(scene, thief, victim));
		helper.runAfterDelay(2, () -> scene.rewind(session, RewindRequest.EVERYTHING));
		helper.runAfterDelay(3, () -> {
			scene.rewound();
			ServerPlayer thiefThen = scene.online(thief.getUUID());
			ServerPlayer victimThen = scene.online(victim.getUUID());
			helper.assertTrue(thiefThen != thief && victimThen != victim, "Fixture: the rewind made no new players");
			helper.assertTrue(BoyIIManTheft.heldRefs(thiefThen).isEmpty(), "The thief kept what was stolen after the mark");
			helper.assertTrue(BoyIIManTheft.lockedIds(victimThen).isEmpty(), "The robbed player is still without the ability");
			helper.succeed();
		});
	}

	private record Theft(WorldHistoryScene scene, ServerPlayer thief, ServerPlayer victim, StolenRef ref) {
		static Theft commit(WorldHistoryScene scene) {
			return commit(scene, user(scene, 1.5, ModStands.BOY_II_MAN.get()), user(scene, 3.5, ModStands.STAR_PLATINUM.get()));
		}

		static Theft commit(WorldHistoryScene scene, ServerPlayer thief, ServerPlayer victim) {
			StolenRef ref = BoyIIManTheft.pickStealable(victim);
			scene.helper.assertTrue(ref != null, "Fixture: nothing to steal");
			BoyIIManTheft.steal(thief, victim, ref);
			assertTheftStands(scene.helper, ref, thief, victim);
			return new Theft(scene, thief, victim, ref);
		}
	}

	private static void assertTheftStands(GameTestHelper helper, StolenRef ref, ServerPlayer thief, ServerPlayer victim) {
		helper.assertTrue(BoyIIManTheft.heldRefs(thief).equals(List.of(ref)),
				"The thief holds " + BoyIIManTheft.heldRefs(thief) + ", not " + ref);
		helper.assertTrue(StandPower.get(thief).getMoveset().getAbility(ref.name()) != null,
				"The thief's Stand cannot use " + ref);
		StandPower robbed = StandPower.get(victim);
		ConditionCheck refusal = AbilityRefusals.refusal(robbed.getAbility(ref.name()), robbed);
		helper.assertTrue(BoyIIManTheft.lockedIds(victim).equals(List.of(ref.toString()))
				&& refusal != null && !refusal.isPositive(), "The robbed player has " + ref + " again");
	}

	private static CompoundTag mark(ServerPlayer player) {
		CompoundTag value = new CompoundTag();
		value.putInt("Value", 7);
		player.getPersistentData().put(NAMED, value.copy());
		player.getPersistentData().put(NOT_NAMED, value.copy());
		return value;
	}

	private static ServerPlayer leaveTheEnd(WorldHistoryScene scene, ServerPlayer old) {
		UUID id = old.getUUID();
		ServerPlayer now = scene.server.getPlayerList().respawn(old, true, Entity.RemovalReason.CHANGED_DIMENSION);
		now.connection.player = now;
		scene.helper.assertTrue(now != old && scene.online(id) == now, "Fixture: the game made no new player");
		return now;
	}

	private static ServerPlayer user(WorldHistoryScene scene, double x, StandType type) {
		ServerPlayer player = scene.player(x, 2.0, 1.5);
		scene.helper.assertTrue(StandPowerTransitions.insert(PowerClass.STAND.attachGet(player), new StandInstance(type)).status()
				== StandPowerTransitions.Status.APPLIED, "Fixture: could not give " + type.getId());
		return player;
	}
}
