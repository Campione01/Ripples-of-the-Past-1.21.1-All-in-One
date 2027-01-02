package rotp.core.gametest;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Stream;

import javax.annotation.Nullable;

import rotp.core.JojoModConfig;
import rotp.core.api.soul.SoulDescent;
import rotp.core.api.time.event.RewindAppliedEvent;
import rotp.core.core.JojoMod;
import rotp.core.gametest.SoulRespawnGameTests.Dead;
import rotp.core.init.ModEntityTypes;
import rotp.core.init.power.ModStands;
import rotp.core.network.c2s.ClRemovePlayerSoulEntityPacket;
import rotp.core.network.c2s.ClSoulRotationPacket;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.subsystems.soul.SoulEntity;

import io.netty.buffer.Unpooled;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundEntityEventPacket;
import net.minecraft.network.protocol.game.ClientboundPlayerCombatKillPacket;
import net.minecraft.network.protocol.game.ClientboundSetCameraPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.scores.PlayerTeam;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * The skip of the ascension (the owner, 12-30), unless the server's owner has switched it off: the dead player goes on at
 * once, and their soul rises on where they died, to the end of its life, for everybody else. It is nobody's any more:
 * nothing it does or that is done to it reaches the player who lives again, who has the entity id of before. Asked for
 * and respawned as a client does, through the packets' handlers; which jump asks is SoulClientFlowSmokeTest's. Batches of
 * their own, as SoulRespawnGameTests.
 */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class SoulSkipGameTests {
	// a soul of Resolve level 1 without Resolve
	private static final int LIFE = 60;
	private static final int SKIPPED_AT = 4;
	// two ints of life, the origin's id, the place it left and its way: what the spawn data of a soul are without a skip
	private static final int SPAWN_DATA_BYTES = 3 * Integer.BYTES + 3 * Double.BYTES + 2 * Float.BYTES;
	private static final ResourceLocation SOURCE = JojoMod.resLoc("gametest_soul_skip");

	private SoulSkipGameTests() {}

	@GameTest(template = "empty", timeoutTicks = 20, batch = "soul_skip_off")
	public static void whereItIsSwitchedOffASkipChangesNothing(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		scene.floor(2);
		switchOff(scene);
		Dead dead = new Dead(scene, 1.5D, 1.5D);
		helper.runAfterDelay(1, dead::dies);
		helper.runAfterDelay(SKIPPED_AT, () -> {
			SoulEntity soul = dead.soul();
			helper.assertTrue(soul != null, "Fixture: no soul rose");
			int mark = scene.sentToPlayers.size();
			asks(dead.player, soul.getId());
			helper.assertTrue(scene.sentToPlayers.size() == mark && soul.getOriginEntity() == dead.player,
					"A skip the server does not allow was answered with "
							+ scene.sentToPlayers.subList(mark, scene.sentToPlayers.size()) + ", the soul is "
							+ soul.getOriginEntity() + "'s");
			helper.assertTrue(!dead.respawns() && soul.isAlive(), "A skip the server does not allow let the player respawn");
			helper.assertTrue(spawnData(soul, RegistryFriendlyByteBuf::readableBytes) == SPAWN_DATA_BYTES,
					"The spawn data of a soul nobody skipped are not those of before");
			helper.succeed();
		});
	}

	@GameTest(template = "empty", timeoutTicks = 20, batch = "soul_skip_sync")
	public static void theClientHearsWhetherASkipIsAllowed(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		scene.afterTest(JojoModConfig::resetSyncedConfig);
		JojoModConfig.resetSyncedConfig();
		helper.assertTrue(JojoModConfig.getCommonConfigInstance(false).soulAscensionSkip.get()
				&& JojoModConfig.getCommonConfigInstance(true).soulAscensionSkip.get(),
				"The skip is not on by default, on the server and for a client that has heard nothing");
		ModConfigSpec.ConfigValue<Boolean> setting = switchOff(scene);
		helper.assertTrue(!clientHears(helper), "The client did not hear that the skip is off");
		setting.set(true);
		helper.assertTrue(clientHears(helper), "The client did not hear that the skip is on");
		helper.succeed();
	}

	private static boolean clientHears(GameTestHelper helper) {
		RegistryFriendlyByteBuf buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), helper.getLevel().registryAccess());
		try {
			new JojoModConfig.Common.SyncedValues(JojoModConfig.getCommonConfigInstance(false)).writeToBuf(buf);
			JojoModConfig.applySyncedConfig(new JojoModConfig.Common.SyncedValues(buf));
			helper.assertTrue(buf.readableBytes() == 0, "The client left " + buf.readableBytes() + " bytes of the settings");
			return JojoModConfig.getCommonConfigInstance(true).soulAscensionSkip.get();
		}
		finally {
			buf.release();
		}
	}

	/** @param goesOn what the player does right after the skip; gives what went wrong, or null */
	private record Way(String name, Function<Dead, String> goesOn) {}

	@GameTest(template = "empty", timeoutTicks = LIFE + 40, batch = "soul_skip_ways")
	public static void whoSkipsGoesOnAtOnceAndTheSoulLivesItsWholeLife(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		scene.floor(2);
		ServerPlayer watcher = scene.player(2.5D, 2.0D, 4.5D);
		List<Way> ways = List.of(
				new Way("respawns and comes back to the place", dead -> {
					Vec3 place = dead.player.position();
					if (!dead.respawns()) {
						return "was refused the respawn";
					}
					dead.player.teleportTo(scene.level, place.x, place.y, place.z, 0.0F, 0.0F);
					return null;
				}),
				new Way("respawns in the Nether", dead -> {
					ServerLevel nether = scene.server.getLevel(Level.NETHER);
					BlockPos bed = new BlockPos(0, 100, 0);
					nether.setBlockAndUpdate(bed, Blocks.AIR.defaultBlockState());
					nether.setBlockAndUpdate(bed.above(), Blocks.AIR.defaultBlockState());
					dead.player.setRespawnPosition(Level.NETHER, bed, 0.0F, true, false);
					if (!dead.respawns()) {
						return "was refused the respawn";
					}
					return dead.player.level() == nether ? null : "respawned in " + dead.player.level().dimension().location();
				}),
				new Way("leaves the game", dead -> {
					scene.server.getPlayerList().remove(dead.player);
					return null;
				}),
				new Way("stays on the death screen", dead -> {
					dead.player.deathTime = 19;
					return null;
				}));
		Set<String> faults = new LinkedHashSet<>();
		List<Rising> rising = new ArrayList<>();
		List<Dead> all = new ArrayList<>();
		for (int i = 0; i < ways.size(); i++) {
			all.add(new Dead(scene, 0.5D + 4.0D * (i % 2), 0.5D + 2.0D * (i / 2)));
		}
		// from the next tick on the chunks here are the watcher's
		helper.runAfterDelay(1, () -> {
			GameTestChunkSending.markSentAround(watcher);
			all.forEach(Dead::dies);
		});
		helper.runAfterDelay(SKIPPED_AT, () -> {
			for (int i = 0; i < ways.size(); i++) {
				Dead dead = all.get(i);
				String who = "Who " + ways.get(i).name() + " ";
				SoulEntity soul = dead.soul();
				helper.assertTrue(soul != null, "Fixture: no soul rose");
				GameTestChunkSending.assertTracks(helper, watcher, soul, "the soul");
				Rising one = new Rising(helper, scene, who, soul);
				rising.add(one);
				int mark = scene.sentToPlayers.size();
				asks(dead.player, soul.getId());
				one.clientHears();
				if (cameraPutOn(scene, mark, dead.player) != 1 || dead.told(mark, SoulRespawnGameTests::noSoul) != 1) {
					faults.add(who + "got the camera back " + cameraPutOn(scene, mark, dead.player) + " times and heard "
							+ dead.told(mark, SoulRespawnGameTests::noSoul) + " times that no soul holds them; once each");
				}
				String fault = ways.get(i).goesOn().apply(dead);
				if (fault != null) {
					faults.add(who + fault);
				}
				one.clientHears();
			}
		});
		helper.onEachTick(() -> rising.forEach(one -> one.tick(watcher, faults)));
		// the player's own tick, which their connection gives: the body goes as any other
		helper.runAfterDelay(SKIPPED_AT + 3, () -> {
			all.getLast().player.doTick();
			if (!all.getLast().player.isRemoved()) {
				faults.add("Who stays on the death screen still lies there, held by a soul that let them go");
			}
		});
		helper.runAfterDelay(SKIPPED_AT + 10, () -> rising.forEach(one -> {
			one.late = seenFromNow(helper, one.soul);
			UUID figure = spawnData(one.soul, buf -> {
				buf.skipBytes(SPAWN_DATA_BYTES);
				return buf.readUUID();
			});
			if (!figure.equals(one.player)) {
				faults.add(one.who + "leaves a soul with the figure of " + figure + " to one who comes by later");
			}
		}));
		helper.runAfterDelay(LIFE + 10, () -> {
			for (Rising one : rising) {
				if (!one.soul.isRemoved() || one.soul.tickCount < LIFE) {
					faults.add(one.who + "leaves a soul that lived " + one.soul.tickCount + " ticks of " + LIFE);
				}
			}
			if (!all.getLast().respawns()) {
				faults.add("Who stayed on the death screen could not respawn from it");
			}
			helper.assertTrue(faults.isEmpty(), String.join("; ", faults));
			helper.succeed();
		});
	}

	/** A soul on the server, and what two clients make of it: one that saw the death, and one that comes by later. */
	private static final class Rising {
		final String who;
		final SoulEntity soul;
		final UUID player;
		private final WorldHistoryScene scene;
		private final SoulEntity seen;
		private int heard;
		@Nullable SoulEntity late;

		Rising(GameTestHelper helper, WorldHistoryScene scene, String who, SoulEntity soul) {
			this.scene = scene;
			this.who = who;
			this.soul = soul;
			player = soul.getOriginEntity().getUUID();
			seen = seenFromNow(helper, soul);
			heard = scene.sentToPlayers.size();
			helper.assertTrue(seen.getOriginEntity() == soul.getOriginEntity(), "Fixture: a client does not know whose soul it is");
		}

		void clientHears() {
			sentSince(scene, heard).forEach(packet -> {
				if (packet instanceof ClientboundEntityEventPacket event && event.getEntity(soul.level()) == soul) {
					seen.handleEntityEvent(event.getEventId());
				}
			});
			heard = scene.sentToPlayers.size();
		}

		void tick(ServerPlayer watcher, Set<String> faults) {
			if (soul.isRemoved()) {
				return;
			}
			clientHears();
			if (!GameTestChunkSending.tracks(watcher, soul)) {
				faults.add(who + "takes the soul from the sight of who stands there");
			}
			if (soul.position().distanceTo(soul.pathPosition(false)) > 1.0E-3D) {
				faults.add(who + "takes the soul off its path");
			}
			for (SoulEntity client : late != null ? List.of(seen, late) : List.of(seen)) {
				client.tickCount++;
				client.tickAs(true);
				if (client.isRemoved() || client.position().distanceTo(soul.position()) > 0.3D) {
					faults.add(who + "leaves " + (client == late ? "one who comes by later" : "one who saw the death")
							+ (client.isRemoved() ? " without the soul" : " with a soul that is somewhere else"));
				}
				if (client.getOriginEntity() != null) {
					faults.add(who + "is still, to " + (client == late ? "one who comes by later" : "one who saw the death")
							+ ", the soul's: " + client.getOriginEntity());
				}
			}
		}
	}

	@GameTest(template = "empty", timeoutTicks = LIFE + 40, batch = "soul_skip_refused")
	public static void aSkipIsForTheOwnSoulAndCountsOnce(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		scene.floor(2);
		Dead asking = new Dead(scene, 0.5D, 0.5D);
		Dead other = new Dead(scene, 4.5D, 0.5D);
		Dead spectator = new Dead(scene, 4.5D, 4.5D);
		helper.runAfterDelay(1, () -> List.of(asking, other, spectator).forEach(Dead::dies));
		helper.runAfterDelay(SKIPPED_AT, () -> {
			SoulEntity own = asking.soul();
			SoulEntity others = other.soul();
			SoulEntity spectators = spectator.soul();
			helper.assertTrue(own != null && others != null && spectators != null, "Fixture: a soul did not rise");
			asks(asking.player, others.getId());
			asks(asking.player, asking.player.getId());
			asks(asking.player, -1);
			helper.assertTrue(others.getOriginEntity() == other.player && !other.respawns() && !asking.respawns(),
					"A player skipped with another's soul, or with none");
			spectator.player.setGameMode(GameType.SPECTATOR);
			asks(spectator.player, spectators.getId());
			helper.assertTrue(spectators.getOriginEntity() == spectator.player, "A spectator skipped their ascension");

			asks(asking.player, own.getId());
			helper.assertTrue(own.isAlive() && own.getOriginEntity() == null, "The skip did not part the soul from its player");
			int mark = scene.sentToPlayers.size();
			asks(asking.player, own.getId());
			helper.assertTrue(scene.sentToPlayers.size() == mark, "The second ask for the same skip was answered with "
					+ scene.sentToPlayers.subList(mark, scene.sentToPlayers.size()));
			helper.assertTrue(asking.respawns(), "The player was refused the respawn after their skip");
			ServerPlayer living = asking.player;
			living.teleportTo(scene.level, own.getX(), own.getY(), own.getZ(), 0.0F, 0.0F);
			int alive = scene.sentToPlayers.size();
			asks(living, own.getId());
			asks(living, others.getId());
			helper.assertTrue(own.isAlive() && others.getOriginEntity() == other.player && !other.respawns(),
					"A living player skipped");
			scene.when(() -> own.isRemoved() && others.isRemoved(), LIFE + 5, "the souls' end", () -> {
				asks(living, own.getId());
				helper.assertTrue(cameraPutOn(scene, alive, living) == 0,
						"The end of a soul took the camera of its player, who lives again");
				helper.assertTrue(other.respawns(), "Who did not skip could not respawn after their soul's end");
				helper.succeed();
			});
		});
	}

	/** Resolve for friends and for whom the soul looks at, and none for its own player, a friend of themselves. */
	@GameTest(template = "empty", timeoutTicks = 40, batch = "soul_skip_gifts")
	public static void theSoulGivesToOthersAsBeforeAndNothingToItsPlayer(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		scene.floor(2);
		Dead dead = new Dead(scene, 1.5D, 1.5D);
		ServerPlayer friend = scene.player(1.5D, 2.0D, 4.5D);
		StandPower friends = stand(friend, true);
		inOneTeam(scene, friend);
		helper.runAfterDelay(1, dead::dies);
		helper.runAfterDelay(SKIPPED_AT, () -> {
			SoulEntity soul = dead.soul();
			helper.assertTrue(soul != null, "Fixture: no soul rose");
			// a yaw of -90 looks to +x
			new ClSoulRotationPacket.Handler(JojoMod.resLoc("clsoulrot")).handle(
					new ClSoulRotationPacket(soul.getId(), -90.0F, 0.0F), SoulRespawnGameTests.from(dead.player));
			StandPower own = livesAgainBeside(dead, soul, true);
			dead.player.teleportTo(scene.level, soul.getX() + 2.0D, soul.getY(), soul.getZ(), 0.0F, 0.0F);
			helper.assertTrue(dead.player.isAlliedTo(friend), "Fixture: the players are not in one team");
			float friendsBefore = friends.getResolveCounter().getResolveValue();
			float ownBefore = own.getResolveCounter().getResolveValue();
			helper.runAfterDelay(10, () -> {
				float friendsNow = friends.getResolveCounter().getResolveValue();
				float ownNow = own.getResolveCounter().getResolveValue();
				helper.assertTrue(friendsNow > friendsBefore, "The soul gives its friend no Resolve any more: " + friendsBefore
						+ ", ten ticks later " + friendsNow);
				helper.assertTrue(ownNow <= ownBefore && soul.lookTarget() != dead.player, "The soul gives its own player, who"
						+ " lives again, Resolve: " + ownBefore + ", ten ticks later " + ownNow + "; it looks at " + soul.lookTarget());
				dead.player.teleportTo(scene.level, soul.getX() - 3.0D, soul.getY(), soul.getZ(), 0.0F, 0.0F);
				friend.teleportTo(scene.level, soul.getX() + 2.0D, soul.getY(), soul.getZ(), 0.0F, 0.0F);
				helper.assertTrue(soul.lookTarget() == friend, "The soul no longer looks where its player last looked, at "
						+ soul.lookTarget());
				helper.succeed();
			});
		});
	}

	/** Whoever skipped comes back and stands beside their own soul as it ends: nothing of that end is theirs. */
	@GameTest(template = "empty", timeoutTicks = LIFE + 40, batch = "soul_skip_beside")
	public static void whoLivesBesideTheirSoulLivesOnAsItEnds(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		scene.floor(2);
		Dead dead = new Dead(scene, 1.5D, 1.5D);
		inOneTeam(scene, dead.player);
		helper.runAfterDelay(1, dead::dies);
		helper.runAfterDelay(SKIPPED_AT, () -> {
			SoulEntity soul = dead.soul();
			helper.assertTrue(soul != null, "Fixture: no soul rose");
			StandPower own = livesAgainBeside(dead, soul, true);
			ServerPlayer living = dead.player;
			float health = living.getHealth();
			float resolve = own.getResolveCounter().getResolveValue();
			int mark = scene.sentToPlayers.size();
			// from the next tick on the chunks here are the player's again
			helper.runAfterDelay(1, () -> {
				GameTestChunkSending.markSentAround(living);
				scene.level.getChunkSource().chunkMap.entityMap.get(soul.getId()).updatePlayer(living);
				GameTestChunkSending.assertTracks(helper, living, soul, "their own soul");
			});
			scene.when(soul::isRemoved, LIFE + 5, "the soul's end", () -> helper.runAfterDelay(2, () -> {
				helper.assertTrue(soul.tickCount >= LIFE, "Fixture: the soul lived " + soul.tickCount + " ticks");
				helper.assertTrue(dead.scene.online(living.getUUID()) == living && living.isAlive() && !living.isRemoved()
						&& living.getHealth() >= health, "The end of their soul hurt the player: " + living.getHealth() + " of " + health
								+ " health, removed " + living.isRemoved());
				helper.assertTrue(own.getResolveCounter().getResolveValue() <= resolve,
						"The player had Resolve of their own soul: " + own.getResolveCounter().getResolveValue());
				List<Packet<?>> ofADeath = sentSince(scene, mark).filter(packet -> packet instanceof ClientboundSetCameraPacket
						|| packet instanceof ClientboundPlayerCombatKillPacket).toList();
				helper.assertTrue(ofADeath.isEmpty() && dead.told(mark, SoulRespawnGameTests::noSoul) == 0
						&& living.getCamera() == living, "The client of a living player heard of their soul's end as of a death: "
								+ ofADeath);
				helper.succeed();
			}));
		});
	}

	@GameTest(template = "empty", timeoutTicks = 40, batch = "soul_skip_next_death")
	public static void theNextDeathBesideItHasASoulOfItsOwn(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		scene.floor(2);
		Dead dead = new Dead(scene, 1.5D, 1.5D);
		SoulEntity[] first = new SoulEntity[1];
		helper.runAfterDelay(1, dead::dies);
		helper.runAfterDelay(SKIPPED_AT, () -> {
			first[0] = dead.soul();
			helper.assertTrue(first[0] != null, "Fixture: no soul rose");
			livesAgainBeside(dead, first[0], false);
		});
		helper.runAfterDelay(SKIPPED_AT + 4, dead::dies);
		helper.runAfterDelay(SKIPPED_AT + 7, () -> {
			SoulEntity second = dead.soul();
			helper.assertTrue(second != null && second != first[0] && first[0].isAlive(), "The death beside the soul of the last"
					+ " one has the soul " + second + "; the last one's lives: " + first[0].isAlive());
			asks(dead.player, first[0].getId());
			helper.assertTrue(!dead.respawns(), "The soul of the last death let the player of the next one go");
			asks(dead.player, second.getId());
			helper.assertTrue(dead.respawns() && first[0].isAlive() && second.isAlive(),
					"The next death's ascension could not be skipped, or its skip ended a soul");
			helper.succeed();
		});
	}

	/** A rewind to before the death: what it takes back is the soul's too, where the rewind reaches. */
	@GameTest(template = "empty", timeoutTicks = 40, batch = "soul_skip_rewound")
	public static void aRewindOverTheDeathEndsTheSoul(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		scene.floor(2);
		Dead rewound = new Dead(scene, 0.5D, 0.5D);
		Dead elsewhere = new Dead(scene, 4.5D, 0.5D);
		Dead waiting = new Dead(scene, 4.5D, 4.5D);
		long[] before = new long[1];
		helper.runAfterDelay(1, () -> {
			before[0] = scene.level.getGameTime() - 1L;
			List.of(rewound, elsewhere, waiting).forEach(Dead::dies);
		});
		helper.runAfterDelay(SKIPPED_AT, () -> {
			SoulEntity ofRewound = rewound.soul();
			SoulEntity ofElsewhere = elsewhere.soul();
			SoulEntity ofWaiting = waiting.soul();
			helper.assertTrue(ofRewound != null && ofElsewhere != null && ofWaiting != null, "Fixture: a soul did not rise");
			asks(rewound.player, ofRewound.getId());
			asks(elsewhere.player, ofElsewhere.getId());
			long now = scene.level.getGameTime();
			RewindAppliedEvent.post(null, scene.level, now, around(ofRewound), SOURCE);
			RewindAppliedEvent.post(null, scene.level, before[0], around(ofRewound).move(0.0D, 60.0D, 0.0D), SOURCE);
			helper.assertTrue(ofRewound.isAlive(), "A rewind to after the death, or of another place, ended the soul");
			RewindAppliedEvent.post(null, scene.level, before[0], around(ofRewound), SOURCE, Set.of(rewound.player.getUUID()));
			helper.assertTrue(ofRewound.isAlive() && rewound.player.isDeadOrDying(),
					"A rewind that left the dead player out ended their soul");
			RewindAppliedEvent.post(null, scene.level, before[0], around(ofRewound), SOURCE);
			RewindAppliedEvent.post(null, scene.level, before[0], around(ofWaiting), SOURCE);
			helper.assertTrue(ofRewound.isRemoved(), "The soul of a death that was rewound rises on");
			helper.assertTrue(ofElsewhere.isAlive() && ofWaiting.isAlive() && !waiting.respawns(),
					"A rewind of another place, or of who has not skipped, ended a soul");
			helper.succeed();
		});
	}

	/** Brought back, as The World Over Heaven does: their soul comes down onto them, and no other of theirs rises. */
	@GameTest(template = "empty", timeoutTicks = 40, batch = "soul_skip_descent")
	public static void theSoulThatComesDownIsTheOnlyOne(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		scene.floor(2);
		Dead revived = new Dead(scene, 0.5D, 0.5D);
		Dead other = new Dead(scene, 4.5D, 0.5D);
		helper.runAfterDelay(1, () -> List.of(revived, other).forEach(Dead::dies));
		helper.runAfterDelay(SKIPPED_AT, () -> {
			SoulEntity soul = revived.soul();
			SoulEntity others = other.soul();
			helper.assertTrue(soul != null && others != null, "Fixture: a soul did not rise");
			asks(other.player, others.getId());
			livesAgainBeside(revived, soul, false);
			helper.assertTrue(soul.isAlive() && SoulDescent.begin(revived.player, SOURCE), "Fixture: no soul came down");
			helper.assertTrue(soul.isRemoved() && others.isAlive(), "A soul of the player rises while theirs comes down: "
					+ soul.isAlive() + "; the soul of another still rises: " + others.isAlive());
			SoulDescent.end(revived.player);
			helper.succeed();
		});
	}

	private static ModConfigSpec.ConfigValue<Boolean> switchOff(WorldHistoryScene scene) {
		ModConfigSpec.ConfigValue<Boolean> setting = JojoModConfig.COMMON_SPEC.getValues()
				.get(List.of("Stand settings", "soulAscensionSkip"));
		boolean before = setting.get();
		scene.afterTest(() -> setting.set(before));
		setting.set(false);
		return setting;
	}

	/** The player skips, respawns and comes back, with a Stand, to where their soul rises. */
	private static StandPower livesAgainBeside(Dead dead, SoulEntity soul, boolean highestResolveLevel) {
		asks(dead.player, soul.getId());
		dead.scene.helper.assertTrue(dead.respawns(), "The player was refused the respawn after their skip");
		dead.player.setGameMode(GameType.SURVIVAL);
		dead.player.setNoGravity(true);
		dead.player.teleportTo(dead.scene.level, soul.getX(), soul.getY(), soul.getZ(), 0.0F, 0.0F);
		return stand(dead.player, highestResolveLevel);
	}

	// the scene's players all have one name, by which a team knows its members
	private static void inOneTeam(WorldHistoryScene scene, ServerPlayer player) {
		PlayerTeam team = scene.level.getScoreboard().addPlayerTeam("soul_skip_" + UUID.randomUUID().toString().substring(0, 6));
		scene.afterTest(() -> scene.level.getScoreboard().removePlayerTeam(team));
		scene.level.getScoreboard().addPlayerToTeam(player.getScoreboardName(), team);
		scene.helper.assertTrue(player.isAlliedTo(player), "Fixture: the player is in no team");
	}

	/** The client's request, as its jump key sends it. */
	private static void asks(ServerPlayer player, int soulId) {
		new ClRemovePlayerSoulEntityPacket.Handler(JojoMod.resLoc("clsoulskip")).handle(
				new ClRemovePlayerSoulEntityPacket(soulId), SoulRespawnGameTests.from(player));
	}

	private static StandPower stand(ServerPlayer player, boolean highestResolveLevel) {
		StandPower power = PowerClass.STAND.attachGet(player);
		power.setStand(ModStands.STAR_PLATINUM.get());
		power.setResolveLevel(highestResolveLevel ? power.getMaxResolveLevel() : 1);
		return power;
	}

	private static AABB around(SoulEntity soul) {
		return AABB.ofSize(soul.getAnchor(), 2.0D, 2.0D, 2.0D);
	}

	private static Stream<Packet<?>> sentSince(WorldHistoryScene scene, int mark) {
		return List.copyOf(scene.sentToPlayers.subList(mark, scene.sentToPlayers.size())).stream().flatMap(Dead::unbundle);
	}

	private static long cameraPutOn(WorldHistoryScene scene, int mark, ServerPlayer player) {
		return sentSince(scene, mark).filter(packet -> packet instanceof ClientboundSetCameraPacket camera
				&& camera.getEntity(player.level()) == player).count();
	}

	private static <T> T spawnData(SoulEntity soul, Function<RegistryFriendlyByteBuf, T> read) {
		RegistryFriendlyByteBuf buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), soul.level().registryAccess());
		try {
			soul.writeSpawnData(buf);
			return read.apply(buf);
		}
		finally {
			buf.release();
		}
	}

	/** What a client makes of a soul it begins to track. */
	private static SoulEntity seenFromNow(GameTestHelper helper, SoulEntity soul) {
		return spawnData(soul, buf -> {
			SoulEntity seen = new SoulEntity(ModEntityTypes.SOUL.get(), helper.getLevel());
			seen.readSpawnData(buf);
			return seen;
		});
	}
}
