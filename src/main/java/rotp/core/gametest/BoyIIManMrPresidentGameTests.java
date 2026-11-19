package rotp.core.gametest;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import rotp.core.ServerSavedData;
import rotp.core.api.power.AbilityRefusals;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.core.JojoMod;
import rotp.core.impl.npc.rps.RockPaperScissorsGame;
import rotp.core.impl.npc.rps.RockPaperScissorsGame.Pick;
import rotp.core.impl.npc.rps.RockPaperScissorsKidEntity;
import rotp.core.impl.stands.boyiiman.BoyIIManMatches;
import rotp.core.impl.stands.boyiiman.BoyIIManStolenAbility;
import rotp.core.impl.stands.boyiiman.BoyIIManTheft;
import rotp.core.impl.stands.boyiiman.BoyIIManTheft.StolenRef;
import rotp.core.init.ModEntityTypes;
import rotp.core.init.ModStatusEffects;
import rotp.core.init.power.ModStands;
import rotp.core.mrpresident.MrPresidentAbility;
import rotp.core.mrpresident.MrPresidentPlayerRooms;
import rotp.core.mrpresident.MrPresidentRoomStateOwner;
import rotp.core.network.c2s.ClRPSGameInputPacket;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.ability.AbilityId;
import rotp.core.powersystem.ability.condition.AvailableAbilities;
import rotp.core.powersystem.ability.condition.ConditionCheck;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandInstance.StandPart;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.type.StandType;
import rotp.core.world.dimension.ModDimensions;
import com.mojang.authlib.GameProfile;

import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.PlayerList;
import net.minecraft.world.Container;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * The R773 player Boy II Man (rotp_boyiiman: a Rock-Paper-Scissors match that takes an ability) next to the kid's, which
 * still takes Stand parts, and the player Mr. President's room (rotp_mrpresident: kidnap, release, shake) in the core's room
 * dimension, keyed by the player's UUID.
 */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class BoyIIManMrPresidentGameTests {
	private BoyIIManMrPresidentGameTests() {}

	@GameTest(template = "empty", timeoutTicks = 60)
	public static void playerChallengeWonTakesAnAbility(GameTestHelper helper) {
		ServerSavedData data = ServerSavedData.get(helper.getLevel().getServer());
		Players players = new Players(helper);
		FakePlayer thief = null;
		try {
			thief = players.add("B2mThief", ModStands.BOY_II_MAN.get());
			FakePlayer victim = players.add("B2mVictim", ModStands.STAR_PLATINUM.get());
			BoyIIManMatches.challenge(thief, victim, false);
			helper.assertTrue(BoyIIManMatches.isInMatch(victim.getUUID()) && !BoyIIManMatches.isPlaying(thief.getUUID()),
					"An unforced challenge of a player must wait for his answer");
			BoyIIManMatches.accept(victim);
			helper.assertTrue(BoyIIManMatches.isPlaying(thief.getUUID())
					&& data.rpsPvpGames.isMutualPvp(thief.getUUID(), victim.getUUID()), "The accepted challenge did not start a match");
			StandInstance victimStand = PowerClass.STAND.attachGet(victim).getStandInstance().orElseThrow();
			for (int round = 1; round <= RockPaperScissorsGame.WINS_NEEDED; round++) {
				pick(thief, Pick.ROCK);
				pick(victim, Pick.SCISSORS);
				if (round < RockPaperScissorsGame.WINS_NEEDED) {
					helper.assertTrue(BoyIIManTheft.victimTempThirds(victim) == round,
							"Round " + round + " left the victim " + BoyIIManTheft.victimTempThirds(victim) + " thirds, expected " + round);
					helper.assertTrue(victimStand.hasPart(StandPart.ARMS) && victimStand.hasPart(StandPart.LEGS),
							"A player's Boy II Man took Stand parts as the kid's does, round " + round);
				}
			}
			helper.assertFalse(BoyIIManMatches.isInMatch(thief.getUUID()) || BoyIIManMatches.isInMatch(victim.getUUID()),
					"The won match was kept");
			helper.assertTrue(BoyIIManTheft.victimTempThirds(victim) == 0, "The match's thirds outlived it");
			helper.assertTrue(PowerClass.STAND.attachGet(victim).hasPower(), "The victim lost his Stand to a player's Boy II Man");
			List<StolenRef> held = BoyIIManTheft.heldRefs(thief);
			helper.assertTrue(held.size() == 1 && held.get(0).standId().equals(ModStands.STAR_PLATINUM.getId()),
					"The winner holds " + held + ", expected one Star Platinum ability");
			StolenRef ref = held.get(0);

			StandPower thiefPower = PowerClass.STAND.attachGet(thief);
			Ability borrowed = thiefPower.getMoveset().getAbility(ref.name());
			helper.assertTrue(borrowed != null && ModStands.STAR_PLATINUM.getId().equals(borrowed.getBorrowedFromStand()),
					"The thief's moveset has no borrowed " + ref.name());
			Ability slot = thiefPower.getAbility(BoyIIManStolenAbility.FIRST);
			helper.assertTrue(slot != null && slot.replaceWithSubAbility(thiefPower, new AvailableAbilities()) == borrowed,
					"The first stolen slot does not press the stolen ability");

			StandPower victimPower = PowerClass.STAND.attachGet(victim);
			ConditionCheck refused = AbilityRefusals.refusal(victimPower.getMoveset().getAbility(ref.name()), victimPower);
			helper.assertTrue(refused != null && !refused.isPositive(), "The victim can still use his stolen " + ref.name());

			FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
			try {
				AbilityId.AbilityInputNetwork.encodeInput(buf, thief, borrowed);
				Ability decoded = AbilityId.AbilityInputNetwork.decodeInput(buf).getAbility(null, helper.getLevel());
				helper.assertTrue(decoded == borrowed, "The borrowed ability did not come back from the network as itself");
			}
			finally {
				buf.release();
			}
		}
		finally {
			if (thief != null) {
				BoyIIManTheft.onDeath(thief);
			}
			players.close(data);
		}
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 60)
	public static void kidStillTakesPartsAPlayerDoesNot(GameTestHelper helper) {
		RockPaperScissorsKidEntity kid = helper.spawn(ModEntityTypes.RPS_KID.get(), new BlockPos(1, 2, 3));
		ServerSavedData data = ServerSavedData.get(helper.getLevel().getServer());
		Players players = new Players(helper);
		try {
			PowerClass.STAND.attachGet(kid).setStand(ModStands.BOY_II_MAN.get());
			FakePlayer kidsLoser = players.add("B2mKidLoser", ModStands.STAR_PLATINUM.get());
			RockPaperScissorsGame kidGame = new RockPaperScissorsGame(kidsLoser.getUUID(), kid.getUUID(), true,
					Pick.SCISSORS, Pick.ROCK, null, 2, 0, 1);
			kidGame.applyBoyIIManRoundResult(helper.getLevel(), kid, kidsLoser, RockPaperScissorsGame.Result.LOSE);
			StandInstance kidsLoserStand = PowerClass.STAND.attachGet(kidsLoser).getStandInstance().orElseThrow();
			helper.assertTrue(!kidsLoserStand.hasPart(StandPart.ARMS), "The kid's first won round no longer takes the arms");

			FakePlayer boy = players.add("B2mPlayerWinner", ModStands.BOY_II_MAN.get());
			FakePlayer playersLoser = players.add("B2mPlayerLoser", ModStands.MAGICIANS_RED.get());
			RockPaperScissorsGame playerGame = new RockPaperScissorsGame(boy.getUUID(), playersLoser.getUUID(), false,
					Pick.ROCK, Pick.SCISSORS, null, 2, 1, 0);
			playerGame.applyBoyIIManRoundResult(helper.getLevel(), boy, playersLoser, RockPaperScissorsGame.Result.WIN);
			StandInstance playersLoserStand = PowerClass.STAND.attachGet(playersLoser).getStandInstance().orElseThrow();
			helper.assertTrue(playersLoserStand.hasPart(StandPart.ARMS), "A player's Boy II Man took the arms as the kid does");
		}
		finally {
			kid.discard();
			players.close(data);
		}
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 60)
	public static void mrPresidentKidnapsIntoHisRoomAndLetsGo(GameTestHelper helper) {
		MinecraftServer server = helper.getLevel().getServer();
		ServerSavedData data = ServerSavedData.get(server);
		Players players = new Players(helper);
		Entity victim = null;
		try {
			FakePlayer owner = players.add("MrPresidentOwner", ModStands.MR_PRESIDENT.get());
			Pig pig = helper.spawn(EntityType.PIG, new BlockPos(2, 2, 2));
			UUID pigId = pig.getUUID();
			helper.assertTrue(MrPresidentPlayerRooms.kidnap(owner, pig), "The kidnap was refused");
			victim = findLive(server, pigId);
			MrPresidentRoomStateOwner rooms = MrPresidentRoomStateOwner.get(server);
			helper.assertTrue(victim != null && rooms.isInRoom(server, owner.getUUID(), victim), "The pig is not in the owner's room");
			// the test server has no room dimension; a room is then made in the level it was entered from, as a turtle's is
			ServerLevel roomLevel = (ServerLevel) victim.level();
			helper.assertTrue(roomLevel == server.getLevel(ModDimensions.MR_PRESIDENT) || server.getLevel(ModDimensions.MR_PRESIDENT) == null,
					"The room is not in the room dimension");
			helper.assertTrue(rooms.kidnapTicksLeft(owner.getUUID(), pigId) == MrPresidentPlayerRooms.KIDNAP_TICKS,
					"The kidnap is not timed " + MrPresidentPlayerRooms.KIDNAP_TICKS + " ticks");

			MrPresidentRoomStateOwner.RoomRecord room = rooms.getForTurtle(owner.getUUID());
			BlockPos corner = new BlockPos(room.roomSectionX() << 4, room.roomSectionY() << 4, room.roomSectionZ() << 4);
			helper.assertTrue(roomLevel.getBlockState(corner.offset(12, 6, 11)).is(Blocks.BARREL)
					&& roomLevel.getBlockEntity(corner.offset(12, 6, 11)) instanceof Container fridge
					&& fridge.getItem(0).is(Items.HONEY_BOTTLE), "A player's room has no stocked fridge");

			rooms.addKidnapped(owner.getUUID(), pigId, 1);
			rooms.tickKidnapped(server);
			victim = findLive(server, pigId);
			helper.assertTrue(victim != null && victim.level() == helper.getLevel() && victim.distanceTo(owner) < 2.0F
					&& !rooms.isInRoom(server, owner.getUUID(), victim), "The pig did not come back to the owner when its time was up");
			helper.assertTrue(rooms.kidnapTicksLeft(owner.getUUID(), pigId) == 0, "The ended kidnap is still timed");
		}
		finally {
			if (victim != null) {
				victim.discard();
			}
			players.close(data);
		}
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 60)
	public static void mrPresidentShakeHurtsAndStunsTheRoom(GameTestHelper helper) {
		MinecraftServer server = helper.getLevel().getServer();
		ServerSavedData data = ServerSavedData.get(server);
		Players players = new Players(helper);
		Entity victim = null;
		try {
			FakePlayer owner = players.add("MrPresidentShaker", ModStands.MR_PRESIDENT.get());
			Pig pig = helper.spawn(EntityType.PIG, new BlockPos(2, 2, 2));
			UUID pigId = pig.getUUID();
			helper.assertTrue(MrPresidentPlayerRooms.kidnap(owner, pig), "The kidnap was refused");
			victim = findLive(server, pigId);
			helper.assertTrue(victim instanceof LivingEntity, "The kidnapped pig is gone");
			LivingEntity inside = (LivingEntity) victim;
			float before = inside.getHealth();
			float ownerBefore = owner.getHealth();
			MrPresidentAbility.ShakeKey.shake(owner);
			helper.assertTrue(Math.abs(before - inside.getHealth() - MrPresidentAbility.ShakeKey.DAMAGE) < 1.0E-3F,
					"The shake took " + (before - inside.getHealth()) + " health, expected " + MrPresidentAbility.ShakeKey.DAMAGE);
			helper.assertTrue(inside.hasEffect(ModStatusEffects.STUN), "The shake did not stun the room");
			helper.assertTrue(owner.getHealth() == ownerBefore && !owner.hasEffect(ModStatusEffects.STUN),
					"The shake reached the owner outside his room");
		}
		finally {
			if (victim != null) {
				victim.discard();
			}
			players.close(data);
		}
		helper.succeed();
	}

	private static Entity findLive(MinecraftServer server, UUID id) {
		for (ServerLevel level : server.getAllLevels()) {
			Entity entity = level.getEntity(id);
			if (entity != null && entity.isAlive()) {
				return entity;
			}
		}
		return null;
	}

	private static void pick(ServerPlayer player, Pick pick) {
		ClRPSGameInputPacket.handleOnServer(player, ClRPSGameInputPacket.pick(pick));
	}

	/** Fake players in the level and on the PlayerList by UUID, so lookups by UUID find them. */
	private static final class Players {
		private final GameTestHelper helper;
		private final Map<UUID, ServerPlayer> byUuid;
		private final List<FakePlayer> added = new ArrayList<>();

		@SuppressWarnings("unchecked")
		Players(GameTestHelper helper) {
			this.helper = helper;
			try {
				Field field = PlayerList.class.getDeclaredField("playersByUUID");
				field.setAccessible(true);
				byUuid = (Map<UUID, ServerPlayer>) field.get(helper.getLevel().getServer().getPlayerList());
			}
			catch (ReflectiveOperationException error) {
				throw new AssertionError("Could not reach PlayerList.playersByUUID", error);
			}
		}

		FakePlayer add(String name, StandType stand) {
			FakePlayer player = new FakePlayer(helper.getLevel(), new GameProfile(UUID.randomUUID(), name));
			Vec3 position = Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(1 + added.size(), 2, 1)));
			player.moveTo(position.x, position.y, position.z, 0, 0);
			added.add(player);
			helper.assertTrue(helper.getLevel().addFreshEntity(player), "Could not add " + name);
			byUuid.put(player.getUUID(), player);
			helper.assertTrue(StandPowerTransitions.insert(PowerClass.STAND.attachGet(player), new StandInstance(stand)).status()
					== StandPowerTransitions.Status.APPLIED, "Could not give " + name + " " + stand.getId());
			return player;
		}

		void close(ServerSavedData data) {
			for (FakePlayer player : added) {
				byUuid.remove(player.getUUID());
				data.rpsPvpGames.remove(player.getUUID());
				player.discard();
			}
		}
	}
}
