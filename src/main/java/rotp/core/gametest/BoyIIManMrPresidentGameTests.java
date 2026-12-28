package rotp.core.gametest;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import rotp.core.ServerSavedData;
import rotp.core.api.power.AbilityRefusals;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.subsystems.uniqueness.StandUniqueness;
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
import rotp.core.powersystem.standpower.type.NoSummonStandType;
import rotp.core.subsystems.ServerDuplicateCounter.StandHolders;
import rotp.core.subsystems.uniqueness.PlayerStandRegistry;
import rotp.core.powersystem.standpower.type.StandType;
import com.mojang.authlib.GameProfile;
import com.mojang.brigadier.exceptions.CommandSyntaxException;

import io.netty.buffer.Unpooled;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.PlayerList;
import net.minecraft.world.Container;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.player.Player;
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
	public static void missingRoomDimensionRefusesEntryWithoutAllocatingASection(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		Players players = new Players(helper);
		List<String> feedback = new ArrayList<>();
		FakePlayer owner = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "MissingRoom")) {
			@Override
			public void displayClientMessage(Component message, boolean actionBar) {
				if (message.getContents() instanceof TranslatableContents text) feedback.add(text.getKey());
			}
		};
		try {
			players.add(owner, ModStands.MR_PRESIDENT.get());
			Pig pig = helper.spawn(EntityType.PIG, new BlockPos(2, 2, 2));
			Vec3 start = owner.position();
			Vec3 pigStart = pig.position();
			try (var fixture = MrPresidentRoomFixture.missing(helper, owner.getUUID(), pig.getUUID())) {
				var rooms = fixture.rooms;
				feedback.clear();
				helper.assertTrue(!MrPresidentPlayerRooms.kidnap(owner, pig), "Kidnap built a room without its dimension");
				helper.assertTrue(rooms.kidnapTicksLeft(owner.getUUID(), pig.getUUID()) == 0
						&& level.getEntity(pig.getUUID()) == pig && pig.position().equals(pigStart),
						"Refused kidnap moved or timed the pig");
				helper.assertTrue(!rooms.enterRoom(owner, owner.getUUID()) && owner.level() == level && owner.position().equals(start),
						"Room entry moved the owner without its dimension");
				var record = rooms.getForTurtle(owner.getUUID());
				helper.assertTrue(!record.generated() && record.roomSectionX() == null && record.roomSectionY() == null
						&& record.roomSectionZ() == null && record.roomLevel() == null && record.enteredEntities().isEmpty(),
						"Refused entry allocated or generated a room");
				fixture.assertEmpty();
				String key = "jojo.message.action_condition.mr_president_room_unavailable";
				helper.assertTrue(feedback.equals(List.of(key, key)), "Expected a room refusal for both attempts, got " + feedback);
			}
		}
		finally {
			players.close(ServerSavedData.get(level.getServer()));
		}
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 60)
	public static void mrPresidentKidnapsIntoHisRoomAndLetsGo(GameTestHelper helper) {
		MinecraftServer server = helper.getLevel().getServer();
		ServerSavedData data = ServerSavedData.get(server);
		Players players = new Players(helper);
		try {
			FakePlayer owner = players.add("MrPresidentOwner", ModStands.MR_PRESIDENT.get());
			Pig pig = helper.spawn(EntityType.PIG, new BlockPos(2, 2, 2));
			UUID pigId = pig.getUUID();
			try (var fixture = MrPresidentRoomFixture.reserved(helper, owner.getUUID(), pigId, 0)) {
				helper.assertTrue(MrPresidentPlayerRooms.kidnap(owner, pig), "The kidnap was refused");
				Entity victim = findLive(server, pigId);
				MrPresidentRoomStateOwner rooms = MrPresidentRoomStateOwner.get(server);
				helper.assertTrue(victim != null && rooms.isInRoom(server, owner.getUUID(), victim), "The pig is not in the owner's room");
				ServerLevel roomLevel = fixture.level;
				helper.assertTrue(victim.level() == roomLevel && roomLevel != owner.level(), "The pig did not cross dimensions");
				helper.assertTrue(rooms.kidnapTicksLeft(owner.getUUID(), pigId) == MrPresidentPlayerRooms.KIDNAP_TICKS,
						"The kidnap is not timed " + MrPresidentPlayerRooms.KIDNAP_TICKS + " ticks");

				BlockPos corner = fixture.corner;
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
		}
		finally {
			players.close(data);
		}
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 60)
	public static void mrPresidentShakeHurtsAndStunsTheRoom(GameTestHelper helper) {
		MinecraftServer server = helper.getLevel().getServer();
		ServerSavedData data = ServerSavedData.get(server);
		Players players = new Players(helper);
		try {
			FakePlayer owner = players.add("MrPresidentShaker", ModStands.MR_PRESIDENT.get());
			Pig pig = helper.spawn(EntityType.PIG, new BlockPos(2, 2, 2));
			UUID pigId = pig.getUUID();
			try (var fixture = MrPresidentRoomFixture.reserved(helper, owner.getUUID(), pigId, 1)) {
				helper.assertTrue(MrPresidentPlayerRooms.kidnap(owner, pig), "The kidnap was refused");
				Entity victim = findLive(server, pigId);
				helper.assertTrue(victim instanceof LivingEntity && victim.level() == fixture.level
						&& fixture.rooms.isInRoom(server, owner.getUUID(), victim), "The kidnapped pig did not reach the room");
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
		}
		finally {
			players.close(data);
		}
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 60)
	public static void mrPresidentShakeHurtsByTheOwnersSize(GameTestHelper helper) {
		MinecraftServer server = helper.getLevel().getServer();
		boolean pvp = server.isPvpAllowed();
		List<String> wrong = new ArrayList<>();
		// body size, the strength of a Stand's blows at it, the owner's health before and after: a body of half the size takes
		// twice as much from a hit, and no owner dies of their own shake
		for (double[] size : new double[][] { { 1, 1, 8, 2 }, { 0.5, 0.5, 8, 2 }, { 0.5, 0.5, 4, 1 }, { 2, 1.8528482, 8, 1 } }) {
			UUID ownerId = UUID.randomUUID();
			Pig pig = helper.spawn(EntityType.PIG, new BlockPos(2, 2, 2));
			UUID guestId = pig.getUUID();
			try (var fixture = MrPresidentRoomFixture.reserved(helper, ownerId, guestId, 4)) {
				// a fake player takes no hit of its own accord
				FakePlayer owner = new FakePlayer(fixture.level, new GameProfile(ownerId, "MrPresidentShaker")) {
					@Override
					public boolean isInvulnerableTo(DamageSource source) {
						return false;
					}

					@Override
					public boolean canHarmPlayer(Player other) {
						return true;
					}
				};
				try {
					pig.setNoAi(true);
					pig.setNoGravity(true);
					pig.getAttribute(Attributes.MAX_HEALTH).setBaseValue(100);
					pig.setHealth(100);
					Field protection = ServerPlayer.class.getDeclaredField("spawnInvulnerableTime");
					protection.setAccessible(true);
					protection.setInt(owner, 0);
					owner.setNoGravity(true);
					owner.setPos(Vec3.atBottomCenterOf(fixture.corner.offset(8, 6, 8)));
					helper.assertTrue(fixture.level.addFreshEntity(owner), "Could not add the owner");
					helper.assertTrue(StandPowerTransitions.insert(PowerClass.STAND.attachGet(owner), new StandInstance(ModStands.MR_PRESIDENT.get()))
							.status() == StandPowerTransitions.Status.APPLIED, "Could not give Mr. President");
					owner.getAttribute(Attributes.SCALE).setBaseValue(size[0]);
					owner.setHealth((float) size[2]);
					helper.assertTrue(MrPresidentPlayerRooms.kidnap(owner, pig), "The kidnap was refused");
					LivingEntity guest = (LivingEntity) findLive(server, guestId);
					helper.assertTrue(guest != null && MrPresidentPlayerRooms.occupants(server, ownerId).containsAll(List.of(guest, owner)),
							"setup: the two are not in the room");
					server.setPvpAllowed(true);
					MrPresidentAbility.ShakeKey.shake(owner);
					float expected = (float) (6 * size[1]);
					if (Math.abs(100 - guest.getHealth() - expected) > 1.0E-3F) {
						wrong.add("size " + size[0] + ": the shake took " + (100 - guest.getHealth()) + " from the guest, not " + expected);
					}
					if (Math.abs(owner.getHealth() - size[3]) > 1.0E-3) {
						wrong.add("size " + size[0] + ": the shake left its owner " + owner.getHealth() + " of " + size[2]
								+ " health, not " + size[3]);
					}
				}
				catch (ReflectiveOperationException error) {
					throw new AssertionError("Could not reach ServerPlayer.spawnInvulnerableTime", error);
				}
				finally {
					server.setPvpAllowed(pvp);
					owner.discard();
				}
			}
		}
		helper.assertTrue(wrong.isEmpty(), wrong.size() + " wrong: " + String.join("; ", wrong));
		helper.succeed();
	}

	// R773 evidence: a Boy II Man user died holding a stolen ability, respawned and was given Mr. President: no skill bar,
	// no action. Real server players, as the game's own death and respawn need them.
	// a batch of its own: its real players' Stands count for the uniqueness rules (a turtle cannot get a held Mr. President)
	@GameTest(template = "empty", timeoutTicks = 60, batch = "rotp_boy_ii_man_respawn")
	public static void aNewStandWorksAfterTheThiefDiesAndRespawns(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		MinecraftServer server = scene.server;
		ServerPlayer thief = scene.player(1.5, 2.0, 1.5);
		ServerPlayer victim = scene.player(3.5, 2.0, 1.5);
		UUID thiefId = thief.getUUID();
		PlayerStandRegistry registry = PlayerStandRegistry.get(server);
		CompoundTag registryBefore = registry.save(new CompoundTag(), helper.getLevel().registryAccess());
		try {
			theftDeathAndANewStand(helper, server, thief, victim);
		}
		finally {
			// an offline holder still holds his Stand, as the uniqueness tests' fixture: forget both players
			command(server, "stand remove " + thiefId);
			command(server, "stand remove " + victim.getUUID());
			StandHolders holders = StandHolders.get(server);
			holders.setHeld(thiefId, null);
			holders.setHeld(victim.getUUID(), null);
			registry.readFrom(registryBefore);
		}
		helper.assertTrue(!thiefId.equals(StandUniqueness.otherHolder(server, ModStands.MR_PRESIDENT.getId(), null))
				&& !victim.getUUID().equals(StandUniqueness.otherHolder(server, ModStands.STAR_PLATINUM.getId(), null)),
				"The test left its players holding their Stands (the world keeps them for later tests and runs)");
		helper.succeed();
	}

	private static void command(MinecraftServer server, String command) {
		CommandSourceStack source = server.createCommandSourceStack().withPermission(4).withSuppressedOutput();
		try {
			server.getCommands().getDispatcher().execute(JojoMod.MOD_ID + " " + command, source);
		}
		catch (CommandSyntaxException error) {
			throw new AssertionError("/" + JojoMod.MOD_ID + " " + command + " failed: " + error.getMessage(), error);
		}
	}

	private static void theftDeathAndANewStand(GameTestHelper helper, MinecraftServer server, ServerPlayer thief, ServerPlayer victim) {
		grant(helper, thief, ModStands.BOY_II_MAN.get());
		grant(helper, victim, ModStands.STAR_PLATINUM.get());
		StandPower thiefPower = PowerClass.STAND.attachGet(thief);
		thiefPower.getPowerType().onUserSummonCommand(thief, thiefPower);
		helper.assertTrue(thiefPower.isSummoned(), "setup: Boy II Man is not out");
		StolenRef ref = BoyIIManTheft.pickStealable(victim);
		helper.assertTrue(ref != null, "setup: nothing to steal");
		BoyIIManTheft.steal(thief, victim, ref);
		helper.assertTrue(thiefPower.getMoveset().getAbility(ref.name()) != null, "setup: the theft gave nothing");

		thief.die(thief.damageSources().generic());
		ServerPlayer respawned = server.getPlayerList().respawn(thief, false, Entity.RemovalReason.KILLED);
		respawned.connection.player = respawned;
		helper.assertTrue(BoyIIManTheft.lockedIds(victim).isEmpty(), "The thief's death did not give the ability back");

		command(server, "stand give " + respawned.getUUID() + " jojo_ripples:mr_president true");
		StandPower power = PowerClass.STAND.attachGet(respawned);
		helper.assertTrue(power.getPowerType() == ModStands.MR_PRESIDENT.get() && power.getUser() == respawned,
				"The respawned user does not hold Mr. President: " + power.getPowerType() + ", user " + power.getUser());
		for (String name : List.of("mr_president_enter_room", "mr_president_kidnap", "mr_president_empty_room",
				"mr_president_shake_key", "mr_president_restock", "mr_president_turtle_form", "mr_president_key")) {
			helper.assertTrue(power.getMoveset().getAbility(name) != null, "Mr. President's moveset has no " + name
					+ ": " + power.getMoveset().abilities.keySet());
		}
		helper.assertTrue(power.canUsePower(), "The respawned user cannot use his new Stand");
		Ability turtleForm = power.getAbility("mr_president_turtle_form");
		ConditionCheck conditions = turtleForm.checkConditions(power);
		helper.assertTrue(conditions.isPositive(), "Turtle Form is refused: " + conditions);
		turtleForm.onClick(respawned.level(), respawned, new FriendlyByteBuf(Unpooled.buffer()));
		helper.assertTrue(respawned.hasEffect(ModStatusEffects.MR_PRESIDENT_TURTLE_FORM), "Turtle Form did nothing");
		respawned.removeEffect(ModStatusEffects.MR_PRESIDENT_TURTLE_FORM);

		// the Stand never comes out, so its skill bar is only there in the Stand HUD mode, which the summon key must open
		// (it closed it: no skill bar, X did nothing); a Stand that comes out still closes a toggled HUD on its summon
		helper.assertTrue(NoSummonStandType.hudToggleAfterSummonKey(power, null) == PowerClass.STAND,
				"The summon key does not open Mr. President's skill bar");
		helper.assertTrue(NoSummonStandType.hudToggleAfterSummonKey(power, PowerClass.STAND) == null,
				"The summon key does not close Mr. President's skill bar again");
		helper.assertTrue(NoSummonStandType.hudToggleAfterSummonKey(PowerClass.STAND.attachGet(victim), PowerClass.STAND) == null,
				"The summon key of a Stand that comes out kept the toggled HUD");
	}

	private static void grant(GameTestHelper helper, ServerPlayer player, StandType stand) {
		helper.assertTrue(StandPowerTransitions.insert(PowerClass.STAND.attachGet(player), new StandInstance(stand)).status()
				== StandPowerTransitions.Status.APPLIED, "Could not give " + stand.getId());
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
			return add(new FakePlayer(helper.getLevel(), new GameProfile(UUID.randomUUID(), name)), stand);
		}

		FakePlayer add(FakePlayer player, StandType stand) {
			String name = player.getGameProfile().getName();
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
