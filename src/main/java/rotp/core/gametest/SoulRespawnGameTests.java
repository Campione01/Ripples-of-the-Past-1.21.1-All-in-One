package rotp.core.gametest;

import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.stream.Stream;
import java.util.stream.StreamSupport;

import javax.annotation.Nullable;

import rotp.core.core.EventHandler;
import rotp.core.core.JojoMod;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.init.ModEntityTypes;
import rotp.core.init.power.ModStands;
import rotp.core.network.c2s.ClRemovePlayerSoulEntityPacket;
import rotp.core.network.s2c.SoulSpawnPacket;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.subsystems.soul.SoulEntity;
import rotp.core.subsystems.timestop.TimeStopState;

import com.mojang.authlib.GameProfile;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.game.ClientboundBundlePacket;
import net.minecraft.network.protocol.game.ServerboundClientCommandPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.storage.PrimaryLevelData;
import net.neoforged.bus.api.ICancellableEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityEvent;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * A dead Stand user respawns only once their soul's ascension is over (owner, 12-22): the server refuses the request,
 * whoever's button sent it, tells the client that the soul still rises, and takes the next one after the soul's end.
 * The skip is gone. Whatever ends or stops a soul also lets its player respawn. Requests go through the vanilla
 * handler. Each test has a batch of its own: the scene clears a place wider than its cell.
 */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class SoulRespawnGameTests {
	// a soul of Resolve level 1 without Resolve
	private static final int LIFE = 60;
	// what a soul whose life stands still may hold its player
	private static final int STALLED_AT_MOST = 600;

	private SoulRespawnGameTests() {}

	@GameTest(template = "empty", timeoutTicks = 120, batch = "soul_respawn_end")
	public static void respawnWaitsForTheSoulsEnd(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		scene.floor(2);
		Dead dead = new Dead(scene, 1.5D, 1.5D);
		helper.runAfterDelay(1, dead::dies);
		helper.runAfterDelay(4, () -> {
			SoulEntity soul = dead.soul();
			helper.assertTrue(soul != null, "Fixture: no soul rose");
			int mark = scene.sentToPlayers.size();
			helper.assertTrue(!dead.respawns(), "The player respawned while their soul ascended");
			helper.assertTrue(soul.isAlive() && dead.told(mark, SoulRespawnGameTests::stillRises) == 1,
					"A client whose respawn was refused must hear that its soul still rises, once; it heard "
							+ dead.told(mark, SoulRespawnGameTests::stillRises));
			int told = scene.sentToPlayers.size();
			scene.when(soul::isRemoved, LIFE + 5, "the soul's end", () -> {
				helper.assertTrue(soul.tickCount >= LIFE, "Fixture: the soul lived " + soul.tickCount + " ticks");
				helper.runAfterDelay(1, () -> {
					helper.assertTrue(dead.told(told, SoulRespawnGameTests::noSoul) == 1,
							"At the soul's end the client heard " + dead.told(told, SoulRespawnGameTests::noSoul)
									+ " times that no soul comes any more; once, which opens the death screen");
					helper.assertTrue(dead.respawns(), "The player could not respawn after their soul's end");
					helper.succeed();
				});
			});
		});
	}

	@GameTest(template = "empty", timeoutTicks = 40, batch = "soul_respawn_skip")
	public static void theSkipPacketNoLongerEndsASoul(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		scene.floor(2);
		Dead dead = new Dead(scene, 1.5D, 1.5D);
		helper.runAfterDelay(1, dead::dies);
		helper.runAfterDelay(4, () -> {
			SoulEntity soul = dead.soul();
			helper.assertTrue(soul != null, "Fixture: no soul rose");
			int left = soul.getLifeSpan();
			new ClRemovePlayerSoulEntityPacket.Handler(JojoMod.resLoc("clsoulskip")).handle(
					new ClRemovePlayerSoulEntityPacket(soul.getId()), from(dead.player));
			helper.runAfterDelay(4, () -> {
				helper.assertTrue(soul.isAlive() && soul.getLifeSpan() >= left - 5 && soul.getLifeSpan() > 0,
						"An old client's skip ended the soul: " + soul.getLifeSpan() + " of its " + left
						+ " ticks are left");
				helper.succeed();
			});
		});
	}

	private record Way(String name, boolean told, Consumer<Dead> out) {}

	/** One player after another dies, is refused a respawn, and then their soul's ascension ends in one of the ways. */
	@GameTest(template = "empty", timeoutTicks = 200, batch = "soul_respawn_ways_out")
	public static void everyEndOfASoulLetsItsPlayerRespawn(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		scene.floor(2);
		List<Way> ways = List.of(
				new Way("the soul was removed", true, dead -> dead.soul().discard()),
				new Way("the soul's chunk was unloaded", true,
						dead -> dead.soul().remove(Entity.RemovalReason.UNLOADED_TO_CHUNK)),
				new Way("the soul was taken out of the world below", true, dead -> {
					SoulEntity soul = dead.soul();
					soul.setPos(soul.getX(), scene.level.getMinBuildHeight() - 70.0D, soul.getZ());
				}),
				new Way("the player watches as a spectator", true, dead -> dead.player.setGameMode(GameType.SPECTATOR)),
				new Way("the player is in another dimension", true, dead -> dead.player.teleportTo(
						scene.server.getLevel(Level.NETHER), 0.5D, 100.0D, 0.5D, 0.0F, 0.0F)),
				new Way("the player logged out and in again", false, Dead::leavesAndComesBack));
		List<String> faults = new ArrayList<>();
		for (int i = 0; i < ways.size(); i++) {
			Way way = ways.get(i);
			int at = 1 + 12 * i;
			Dead dead = new Dead(scene, 1.5D + i % 2, 1.5D);
			int[] mark = new int[1];
			helper.runAfterDelay(at, dead::dies);
			helper.runAfterDelay(at + 3, () -> {
				helper.assertTrue(dead.soul() != null, "Fixture: no soul rose before " + way.name());
				if (dead.respawns()) {
					faults.add("the player respawned while their soul ascended, before " + way.name());
					return;
				}
				mark[0] = scene.sentToPlayers.size();
				way.out().accept(dead);
			});
			helper.runAfterDelay(at + 7, () -> {
				if (mark[0] == 0) {
					return;
				}
				long told = dead.told(mark[0], SoulRespawnGameTests::noSoul);
				if (told != (way.told() ? 1 : 0)) {
					faults.add("after " + way.name() + " the client heard " + told
							+ " times that no soul comes any more");
				}
				if (!dead.respawns()) {
					faults.add("the player could not respawn after " + way.name());
				}
			});
		}
		helper.runAfterDelay(12 * ways.size() + 4, () -> {
			helper.assertTrue(faults.isEmpty(), "The ways out of the wait for a soul: " + faults);
			helper.succeed();
		});
	}

	/** Revived where they lie, or respawned by another power, while their soul ascends; then they die again. */
	@GameTest(template = "empty", timeoutTicks = 60, batch = "soul_respawn_revival")
	public static void aRevivalEndsTheWaitAndTheNextDeathWaitsAgain(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		scene.floor(2);
		Dead revived = new Dead(scene, 1.5D, 1.5D);
		Dead renewed = new Dead(scene, 3.5D, 1.5D);
		SoulEntity[] souls = new SoulEntity[2];
		helper.runAfterDelay(1, () -> {
			revived.dies();
			renewed.dies();
		});
		helper.runAfterDelay(4, () -> {
			souls[0] = revived.soul();
			souls[1] = renewed.soul();
			helper.assertTrue(souls[0] != null && souls[1] != null, "Fixture: a soul did not rise");
			revived.player.setHealth(20.0F);
			ServerPlayer now = scene.server.getPlayerList().respawn(renewed.player, false, Entity.RemovalReason.KILLED);
			now.connection.player = now;
			helper.assertTrue(now != renewed.player && now.isAlive(),
					"Another power's respawn, which asks the player list itself, was refused while the soul ascended");
			renewed.player = now;
		});
		helper.runAfterDelay(8, () -> {
			helper.assertTrue(souls[0].isRemoved() && souls[1].isRemoved(),
					"The soul of a player who lives again went on");
			helper.assertTrue(revived.player.isAlive() && PowerClass.STAND.attachGet(revived.player).willSoulSpawn(),
					"After a revival the server's word that the next death's soul comes was not given again");
			revived.dies();
		});
		helper.runAfterDelay(11, () -> {
			helper.assertTrue(revived.soul() != null, "Fixture: no soul rose at the second death");
			helper.assertTrue(!revived.respawns(),
					"The player respawned while the soul of their second death ascended");
			helper.succeed();
		});
	}

	/** No soul rises: none can, its entity is refused, the world below takes it at once, no one heard of the death. */
	@GameTest(template = "empty", timeoutTicks = 40, batch = "soul_respawn_no_soul")
	public static void withoutASoulThePlayerRespawnsAtOnce(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		scene.floor(2);
		Dead unresolved = new Dead(scene, 1.5D, 1.5D);
		unresolved.power.setResolveLevel(0);
		Dead refused = new Dead(scene, 3.5D, 1.5D);
		Consumer<EntityJoinLevelEvent> refuse = cancelFor(EntityJoinLevelEvent.class,
				entity -> entity instanceof SoulEntity soul && soul.getOriginEntity() == refused.player);
		scene.afterTest(() -> NeoForge.EVENT_BUS.unregister(refuse));
		Dead fallen = new Dead(scene, 1.5D, 3.5D);
		fallen.player.teleportTo(fallen.player.getX(), scene.level.getMinBuildHeight() - 70.0D, fallen.player.getZ());
		Dead unheard = new Dead(scene, 3.5D, 3.5D);
		int[] mark = new int[1];
		helper.runAfterDelay(1, () -> {
			unresolved.dies();
			refused.dies();
			fallen.dies();
		});
		helper.runAfterDelay(5, () -> {
			mark[0] = scene.sentToPlayers.size();
			unheard.player.setHealth(0.0F);
		});
		helper.runAfterDelay(8, () -> {
			List<String> faults = new ArrayList<>();
			if (!unresolved.respawns()) {
				faults.add("a player without a Resolve level");
			}
			if (!refused.respawns()) {
				faults.add("a player whose soul could not spawn");
			}
			if (!fallen.respawns()) {
				faults.add("a player who died in the void");
			}
			helper.assertTrue(unheard.told(mark[0], SoulRespawnGameTests::noSoul) == 1,
					"The client of a player dead by their health alone waits for a soul that no one lets rise");
			if (!unheard.respawns()) {
				faults.add("a player dead by their health alone");
			}
			helper.assertTrue(faults.isEmpty(), "No soul rose, and yet the server refused the respawn of " + faults);
			helper.succeed();
		});
	}

	/** The last way out, by time: a soul whose life stands still (stopped time, a chunk that does not tick). */
	@GameTest(template = "empty", timeoutTicks = STALLED_AT_MOST + 60, batch = "soul_respawn_stalled")
	public static void aSoulThatStandsStillDoesNotHoldItsPlayerForEver(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		scene.floor(2);
		Dead dead = new Dead(scene, 1.5D, 1.5D);
		Consumer<EntityTickEvent.Pre> still = cancelFor(EntityTickEvent.Pre.class,
				entity -> entity instanceof SoulEntity soul && soul.getOriginEntity() == dead.player);
		scene.afterTest(() -> NeoForge.EVENT_BUS.unregister(still));
		SoulEntity[] soul = new SoulEntity[1];
		helper.runAfterDelay(1, () -> {
			dead.dies();
			soul[0] = dead.soul();
			helper.assertTrue(soul[0] != null, "Fixture: no soul rose");
			dead.player.deathTime = 19;
		});
		// the player's own tick, which their connection gives
		helper.runAfterDelay(5, () -> {
			dead.player.doTick();
			helper.assertTrue(!dead.player.isRemoved(), "The body went while its soul stood still");
		});
		helper.runAfterDelay(STALLED_AT_MOST - 20, () -> {
			helper.assertTrue(soul[0].isAlive() && soul[0].getLifeSpan() == LIFE, "Fixture: the soul's life ran on");
			helper.assertTrue(!dead.respawns(), "The player respawned while their soul was in the world");
		});
		helper.runAfterDelay(STALLED_AT_MOST + 10, () -> {
			helper.assertTrue(soul[0].isRemoved(),
					"A soul that stood still for " + STALLED_AT_MOST + " ticks was not ended");
			helper.assertTrue(dead.respawns(), "A soul that stood still for " + STALLED_AT_MOST
					+ " ticks still held its player");
			helper.succeed();
		});
	}

	@GameTest(template = "empty", timeoutTicks = 40, batch = "soul_respawn_rule")
	public static void theImmediateRespawnRuleStaysAnException(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		scene.floor(2);
		GameRules.BooleanValue rule = scene.level.getGameRules().getRule(GameRules.RULE_DO_IMMEDIATE_RESPAWN);
		scene.afterTest(() -> rule.set(false, scene.server));
		Dead during = new Dead(scene, 1.5D, 1.5D);
		Dead under = new Dead(scene, 3.5D, 1.5D);
		helper.runAfterDelay(1, during::dies);
		helper.runAfterDelay(4, () -> {
			helper.assertTrue(during.soul() != null, "Fixture: no soul rose");
			helper.assertTrue(!during.respawns(), "The player respawned while their soul ascended");
			rule.set(true, scene.server);
			helper.assertTrue(during.respawns(),
					"The rule for immediate respawn came on, and the soul still held its player");
			under.dies();
			helper.assertTrue(under.soul() == null && under.respawns(),
					"Under the rule for immediate respawn a player waits for a soul");
			helper.succeed();
		});
	}

	/** Who left during the ascension comes back dead: no soul goes on without them, also none saved with the world. */
	@GameTest(template = "empty", timeoutTicks = 40, batch = "soul_respawn_comes_back")
	public static void aPlayerWhoComesBackFindsNoSoulAndRespawnsAtOnce(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		scene.floor(2);
		Dead left = new Dead(scene, 1.5D, 1.5D);
		Dead restarted = new Dead(scene, 3.5D, 1.5D);
		SoulEntity[] souls = new SoulEntity[2];
		helper.runAfterDelay(1, () -> {
			left.dies();
			restarted.dies();
		});
		helper.runAfterDelay(4, () -> {
			souls[0] = left.soul();
			SoulEntity saved = restarted.soul();
			helper.assertTrue(souls[0] != null && saved != null, "Fixture: a soul did not rise");
			// a server that stops takes its players out first, then saves the soul, which has not ticked since
			CompoundTag tag = saved.saveWithoutId(new CompoundTag());
			int mark = scene.sentToPlayers.size();
			left.leavesAndComesBack();
			restarted.leavesAndComesBack();
			saved.discard();
			helper.assertTrue(left.told(mark, SoulRespawnGameTests::stillRises) == 0,
					"A player who came back dead was told that a soul will rise, and their death screen waits for it");
			souls[1] = new SoulEntity(ModEntityTypes.SOUL.get(), scene.level);
			souls[1].load(tag);
			helper.assertTrue(scene.level.addFreshEntity(souls[1]), "Fixture: the saved soul was not loaded");
			helper.assertTrue(left.respawns(), "A player who came back dead could not respawn at once");
		});
		helper.runAfterDelay(7, () -> {
			helper.assertTrue(souls[0].isRemoved(), "The soul of a player who left goes on");
			helper.assertTrue(souls[1].isRemoved(), "The soul saved with the world goes on as its player comes back");
			helper.assertTrue(restarted.respawns(), "A player could not respawn after the server's restart");
			helper.succeed();
		});
	}

	/** A hardcore world, whose souls ascend longer, and a mod that asks for the respawn in every tick. */
	@GameTest(template = "empty", timeoutTicks = 140, batch = "soul_respawn_hardcore")
	public static void aHardcoreDeathAskedToRespawnEveryTickWaitsForTheSoul(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		scene.floor(2);
		hardcore(scene);
		Dead dead = new Dead(scene, 1.5D, 1.5D);
		SoulEntity[] soul = new SoulEntity[1];
		int[] refused = new int[1];
		helper.runAfterDelay(1, () -> {
			dead.dies();
			soul[0] = dead.soul();
			helper.assertTrue(soul[0] != null && soul[0].getInitialLifeSpan() == LIFE * 3 / 2,
					"Fixture: no soul of a hardcore world rose");
		});
		helper.onEachTick(() -> {
			if (soul[0] == null) {
				return;
			}
			if (!dead.respawns()) {
				refused[0]++;
				helper.assertTrue(soul[0].isAlive(), "The soul is gone, and the server still refuses the respawn");
				return;
			}
			helper.assertTrue(soul[0].isRemoved() && refused[0] >= LIFE * 3 / 2,
					"A respawn asked for in every tick went through after " + refused[0] + " refusals, the soul with "
							+ soul[0].getLifeSpan() + " ticks left");
			helper.succeed();
		});
	}

	// the world alone: the game test server says of itself that it is none, so no one respawns here as a spectator
	private static void hardcore(WorldHistoryScene scene) {
		try {
			Field field = PrimaryLevelData.class.getDeclaredField("settings");
			field.setAccessible(true);
			LevelSettings settings = (LevelSettings) field.get(scene.server.getWorldData());
			scene.afterTest(() -> set(field, scene.server.getWorldData(), settings));
			LevelSettings hardcore = new LevelSettings(settings.levelName(), settings.gameType(), true,
					settings.difficulty(), settings.allowCommands(), settings.gameRules(),
					settings.getDataConfiguration());
			set(field, scene.server.getWorldData(), hardcore);
		}
		catch (ReflectiveOperationException exception) {
			throw new IllegalStateException(exception);
		}
		scene.helper.assertTrue(scene.level.getLevelData().isHardcore(), "Fixture: the world is not a hardcore one");
	}

	private static void set(Field field, Object target, Object value) {
		try {
			field.set(target, value);
		}
		catch (IllegalAccessException exception) {
			throw new IllegalStateException(exception);
		}
	}

	/** Stopped time holds the soul of a player who dies in it: they wait for it, and a revival takes it back. */
	@GameTest(template = "empty", timeoutTicks = 20, batch = GameTestBatches.TIME_STOP)
	public static void aSoulThatWaitsForTimeToResumeHoldsItsPlayerToo(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		scene.floor(2);
		TimeStopState timeStops = scene.level.getData(ModDataAttachmentTypes.TIME_STOP.get());
		Dead waiting = new Dead(scene, 1.5D, 1.5D);
		Dead revived = new Dead(scene, 3.5D, 1.5D);
		int stop = -7_773_000 - waiting.player.getId();
		try {
			TimeStopState.Instance instance = new TimeStopState.Instance(stop, 200, 200,
					new ChunkPos(waiting.player.blockPosition()), 2, -1, "soul_respawn_test");
			helper.assertTrue(timeStops.tryPutInstance(instance), "Fixture: could not stop time");
			timeStops.reconcileFrozenEntity(waiting.player);
			timeStops.reconcileFrozenEntity(revived.player);
			helper.assertTrue(timeStops.shouldFreeze(waiting.player) && timeStops.shouldFreeze(revived.player),
					"Fixture: the Stand users are not stopped in time");
			waiting.diesInStoppedTime();
			revived.diesInStoppedTime();
			helper.assertTrue(waiting.soul() == null && revived.soul() == null,
					"Fixture: the souls did not wait for time to resume");
			helper.assertTrue(!waiting.respawns(),
					"A player whose soul waits for time to resume respawned before it rose");
			revived.player.setHealth(20.0F);
			timeStops.unfreezeEntity(waiting.player);
			timeStops.unfreezeEntity(revived.player);
			SoulEntity soul = waiting.soul();
			helper.assertTrue(soul != null, "The soul did not rise as time resumed");
			helper.assertTrue(revived.soul() == null,
					"The soul of a player revived in stopped time rose as time resumed");
			helper.assertTrue(!waiting.respawns(),
					"The player respawned while the soul stopped time had held ascended");
			soul.discard();
			helper.assertTrue(waiting.respawns(), "The player could not respawn after that soul's end");
		}
		finally {
			timeStops.removeInstance(stop);
		}
		helper.succeed();
	}

	private static <E extends EntityEvent & ICancellableEvent> Consumer<E> cancelFor(Class<E> type,
			Predicate<Entity> whom) {
		Consumer<E> listener = event -> {
			if (whom.test(event.getEntity())) {
				event.setCanceled(true);
			}
		};
		NeoForge.EVENT_BUS.addListener(type, listener);
		return listener;
	}

	private static boolean noSoul(SoulSpawnPacket packet) {
		return packet.failedSpawnPacket() && !packet.soulWillSpawnFlag();
	}

	private static boolean stillRises(SoulSpawnPacket packet) {
		return !packet.failedSpawnPacket() && packet.soulWillSpawnFlag();
	}

	private static IPayloadContext from(Player player) {
		return (IPayloadContext) Proxy.newProxyInstance(IPayloadContext.class.getClassLoader(),
				new Class<?>[] { IPayloadContext.class }, (proxy, method, args) -> {
					if (method.getName().equals("player")) {
						return player;
					}
					throw new UnsupportedOperationException(method.getName());
				});
	}

	/** A player of the scene with a Stand whose Resolve level lets a soul rise at their death. */
	private static final class Dead {
		final WorldHistoryScene scene;
		final StandPower power;
		ServerPlayer player;

		Dead(WorldHistoryScene scene, double x, double z) {
			this.scene = scene;
			player = scene.player(x, 2.0D, z);
			player.setGameMode(GameType.SURVIVAL);
			power = PowerClass.STAND.attachGet(player);
			power.setStand(ModStands.STAR_PLATINUM.get());
			power.setResolveLevel(1);
			power.syncToPlayer(player);
			scene.helper.assertTrue(power.canSpawnSoulOnDeath() && power.willSoulSpawn(),
					"Fixture: the Stand user's soul cannot spawn");
		}

		void dies() {
			// a second death within ten ticks of the first is a blow no harder than the last
			player.invulnerableTime = 0;
			player.kill();
			scene.helper.assertTrue(player.isDeadOrDying(), "Fixture: the player did not die");
		}

		// a blow in stopped time lands as time resumes: the death itself, as the core hears of it
		void diesInStoppedTime() {
			player.setHealth(0.0F);
			EventHandler.onLivingDeath(new LivingDeathEvent(player, scene.level.damageSources().generic()));
		}

		void leavesAndComesBack() {
			GameProfile profile = player.getGameProfile();
			scene.server.getPlayerList().remove(player);
			player = scene.login(profile);
			scene.helper.assertTrue(player.isDeadOrDying(), "Fixture: the player logged in alive");
		}

		@Nullable
		SoulEntity soul() {
			for (Entity entity : scene.level.getAllEntities()) {
				if (entity instanceof SoulEntity soul && soul.isAlive() && soul.getOriginEntity() == player) {
					return soul;
				}
			}
			return null;
		}

		/** The client's request, as the death screen's button or another mod's quick respawn sends it. */
		boolean respawns() {
			UUID uuid = player.getUUID();
			ServerPlayer before = scene.online(uuid);
			before.connection.handleClientCommand(
					new ServerboundClientCommandPacket(ServerboundClientCommandPacket.Action.PERFORM_RESPAWN));
			ServerPlayer now = scene.online(uuid);
			player = now;
			return now != before && now.isAlive();
		}

		long told(int since, Predicate<SoulSpawnPacket> what) {
			return List.copyOf(scene.sentToPlayers.subList(since, scene.sentToPlayers.size())).stream()
					.flatMap(Dead::unbundle)
					.filter(packet -> packet instanceof ClientboundCustomPayloadPacket custom
							&& custom.payload() instanceof SoulSpawnPacket soul && what.test(soul))
					.count();
		}

		private static Stream<Packet<?>> unbundle(Packet<?> packet) {
			return packet instanceof ClientboundBundlePacket bundle
					? StreamSupport.stream(bundle.subPackets().spliterator(), false).flatMap(Dead::unbundle)
					: Stream.of(packet);
		}
	}
}
