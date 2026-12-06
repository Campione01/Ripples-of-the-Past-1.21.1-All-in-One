package rotp.core.gametest;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;

import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.LoggerContext;
import org.apache.logging.log4j.core.appender.AbstractAppender;
import org.apache.logging.log4j.core.config.Property;

import rotp.core.api.entity.EntityStateRestore;
import rotp.core.api.history.RewindRequest;
import rotp.core.api.history.WholeWorldSession;
import rotp.core.core.JojoMod;
import rotp.core.impl.stands.crazydiamond.AngeloRockEntity;
import rotp.core.init.ModDamageTypes;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.init.ModEntityTypes;
import rotp.core.network.c2s.ClAngeloRockButtonPacket;
import rotp.core.subsystems.entity_possessionv2.LivingComponentPossession;
import rotp.core.subsystems.entity_puppetcontrol.StandManualInput;
import rotp.core.subsystems.history.pending.PendingWork;
import com.mojang.authlib.GameProfile;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.DoubleTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.portal.DimensionTransition;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.entity.player.PlayerRespawnPositionEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

/**
 * 1.16 Angelo rock and possession exits: the rock is pickable and only player melee mines it, leaving a rock kills
 * the sealed player (rockBroken / rockRespawn) unless the rock was only unloaded, and Pillar Man hiding ends on a fresh
 * Variation press.
 */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class AngeloRockPossessionGameTests {
	// a whole-world rewind acts on every level, so a test that runs one has a batch of its own
	private static final String HISTORY_BATCH = "jojo_ripples_world_history_possession_";

	private AngeloRockPossessionGameTests() {}

	@GameTest(template = "empty", timeoutTicks = 40)
	public static void angeloRockIsPickableAndOnlyPlayerMeleeMinesIt(GameTestHelper helper) {
		RecordingPlayer miner = createPlayer(helper, "RockMiner", GameType.SURVIVAL);
		RecordingPlayer creative = createPlayer(helper, "RockCreative", GameType.CREATIVE);
		AngeloRockEntity mined = createRock(helper, new Vec3(1.5D, 2.0D, 1.5D));
		AngeloRockEntity creativeRock = createRock(helper, new Vec3(3.5D, 2.0D, 1.5D));
		try {
			helper.assertTrue(mined.isPickable(), "Angelo rock is not pickable, so the crosshair cannot target it");
			mined.setBlockDrops(List.of(new ItemStack(Items.COBBLESTONE)));
			creativeRock.setBlockDrops(List.of(new ItemStack(Items.COBBLESTONE)));

			helper.assertFalse(mined.hurt(miner.damageSources().playerAttack(miner), 1.0F),
					"Bare hand mined the Angelo rock");
			miner.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_PICKAXE));
			helper.assertFalse(mined.hurt(miner.damageSources().arrow(null, miner), 1.0F),
					"A projectile from a pickaxe holder mined the Angelo rock (1.16 needed player melee)");
			// iron pickaxe on stone: 6 per hit, the rock breaks at 40
			for (int hit = 0; hit < 7; hit++) {
				helper.assertTrue(mined.hurt(miner.damageSources().playerAttack(miner), 1.0F),
						"Pickaxe melee did not mine the Angelo rock");
			}
			Vec3 minedPos = mined.position();
			mined.tick();
			helper.assertTrue(mined.isRemoved(), "Mined Angelo rock did not break");
			List<ItemEntity> drops = helper.getLevel().getEntitiesOfClass(ItemEntity.class,
					mined.getBoundingBox().inflate(0.5D), item -> item.getItem().is(Items.COBBLESTONE));
			helper.assertTrue(drops.size() == 1, "Mined Angelo rock dropped " + drops.size() + " block stacks, expected 1");
			helper.assertTrue(Math.abs(drops.get(0).getY() - minedPos.y) < 0.25D,
					"Angelo rock drop spawned at y=" + drops.get(0).getY() + ", rock y=" + minedPos.y);

			helper.assertTrue(creativeRock.hurt(creative.damageSources().playerAttack(creative), 1.0F),
					"Creative melee did not break the Angelo rock");
			creativeRock.tick();
			helper.assertTrue(creativeRock.isRemoved(), "Creative hit did not break the Angelo rock");
			helper.assertTrue(helper.getLevel().getEntitiesOfClass(ItemEntity.class,
					creativeRock.getBoundingBox().inflate(4.0D, 256.0D, 4.0D),
					item -> item.getItem().is(Items.COBBLESTONE) && item.getX() > minedPos.x + 1.0D).isEmpty(),
					"Creative break dropped the rock blocks (1.16 DropMode.NONE)");
			helper.succeed();
		}
		finally {
			helper.getLevel().getEntitiesOfClass(ItemEntity.class, mined.getBoundingBox().inflate(8.0D, 256.0D, 8.0D))
					.forEach(ItemEntity::discard);
			mined.discard();
			creativeRock.discard();
			miner.discard();
			creative.discard();
		}
	}

	@GameTest(template = "empty", timeoutTicks = 40)
	public static void brokenAngeloRockKillsSealedPlayerAsRockBroken(GameTestHelper helper) {
		RecordingPlayer sealed = createPlayer(helper, "RockSealed", GameType.SURVIVAL);
		AngeloRockEntity rock = createRock(helper, new Vec3(1.5D, 2.0D, 1.5D));
		try {
			LivingComponentPossession.setPossessionTarget(sealed, rock, "angelo_rock");
			helper.assertTrue(sealed.gameMode.getGameModeForPlayer() == GameType.SPECTATOR, "Sealed player is not a spectator");
			sealed.invulnerableTime = 20;

			rock.breakRock();
			rock.tick();
			helper.assertTrue(rock.isRemoved(), "Broken Angelo rock was not removed");
			possession(sealed).tick();

			helper.assertTrue(!LivingComponentPossession.isPossessingSomeone(sealed), "Possession outlived the broken rock");
			assertSingleRockKill(helper, sealed, ModDamageTypes.ROCK_BROKEN, "rockBroken");
			helper.succeed();
		}
		finally {
			rock.discard();
			sealed.discard();
		}
	}

	@GameTest(template = "empty", timeoutTicks = 40)
	public static void angeloRockRespawnButtonKillsAsRockRespawnOnly(GameTestHelper helper) {
		RecordingPlayer sealed = createPlayer(helper, "RockRespawn", GameType.SURVIVAL);
		AngeloRockEntity rock = createRock(helper, new Vec3(1.5D, 2.0D, 1.5D));
		try {
			LivingComponentPossession.setPossessionTarget(sealed, rock, "angelo_rock");
			sealed.addEffect(new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE, 200, 4));
			sealed.invulnerableTime = 20;

			ClAngeloRockButtonPacket.handleOnServer(sealed, ClAngeloRockButtonPacket.respawn());

			helper.assertTrue(!LivingComponentPossession.isPossessingSomeone(sealed), "Respawn button kept the possession");
			helper.assertTrue(!sealed.resistanceAtHurt.isEmpty() && !sealed.resistanceAtHurt.get(0),
					"Resistance was still active at the Respawn kill");
			assertSingleRockKill(helper, sealed, ModDamageTypes.ROCK_RESPAWN, "rockRespawn");
			helper.succeed();
		}
		finally {
			rock.discard();
			sealed.discard();
		}
	}

	/**
	 * UC-D26: how a player came to leave an Angelo rock is in the server log. A rock removed under its player says why and
	 * whether the level holds another instance under its UUID, and every release says what asked for it, so a death as
	 * rockBroken that no test reproduces can be read from a live session. A rock saved and loaded back is another instance
	 * under the same UUID: it keeps its sealed player, and the log says the seal was rebound instead of released.
	 */
	@GameTest(template = "empty", timeoutTicks = 40)
	public static void angeloRockExitWritesItsFactsToTheServerLog(GameTestHelper helper) {
		RecordingPlayer broken = createPlayer(helper, "RockLogBroken", GameType.SURVIVAL);
		RecordingPlayer reloaded = createPlayer(helper, "RockLogReloaded", GameType.SURVIVAL);
		RecordingPlayer respawned = createPlayer(helper, "RockLogRespawn", GameType.SURVIVAL);
		AngeloRockEntity brokenRock = createFormedRock(helper, new Vec3(1.5D, 2.0D, 1.5D));
		AngeloRockEntity savedRock = createFormedRock(helper, new Vec3(3.5D, 2.0D, 1.5D));
		AngeloRockEntity liveRock = createRock(helper, new Vec3(5.5D, 2.0D, 1.5D));
		AngeloRockEntity loadedBack = null;
		try (LogCapture log = LogCapture.open()) {
			helper.assertTrue(log.sees("Server log capture probe"),
					"The test cannot see the server log, so it could not tell a missing line from a silent log");
			long tick = helper.getLevel().getGameTime();

			// broken under the player: the instance is gone and the level holds none under its UUID
			LivingComponentPossession.setPossessionTarget(broken, brokenRock, "angelo_rock");
			brokenRock.breakRock();
			brokenRock.tick();
			helper.assertTrue(brokenRock.isRemoved(), "Broken Angelo rock was not removed");
			log.clear();
			possession(broken).tick();
			String gone = onlyLine(helper, log, "Angelo rock instance gone", broken.getUUID());
			assertFacts(helper, gone, "possessor=" + broken.getUUID(), "rock=" + brokenRock.getId(),
					"rockUuid=" + brokenRock.getUUID(), "removal=DISCARDED", "formed=true", "inLevel=none",
					"sameInstance=false", "tick=" + tick);
			String released = onlyLine(helper, log, "Angelo rock release", broken.getUUID());
			assertFacts(helper, released, "player=" + broken.getUUID(), "rock=" + brokenRock.getId(),
					"rockRemoval=DISCARDED", "formed=true", "playerAlive=true",
					"death=" + ModDamageTypes.ROCK_BROKEN.location(), "tick=" + tick);
			helper.assertTrue(released.contains("source=LivingComponentPossession.tick:"),
					"The release does not name the possession tick as what asked for it: " + released);

			// saved and loaded back, as a chunk unload and reload does: the player's rock is another instance now
			CompoundTag saved = savedRock.saveWithoutId(new CompoundTag());
			LivingComponentPossession.setPossessionTarget(reloaded, savedRock, "angelo_rock");
			savedRock.setRemoved(Entity.RemovalReason.UNLOADED_TO_CHUNK);
			loadedBack = loadBack(helper, saved);
			log.clear();
			possession(reloaded).tick();
			helper.assertTrue(LivingComponentPossession.getEntityPossessedBy(reloaded) == loadedBack,
					"A rock loaded back under its UUID as another instance did not keep its sealed player");
			helper.assertTrue(reloaded.isAlive() && reloaded.hurtSources.isEmpty(),
					"The sealed player was hurt when his rock was loaded back as another instance");
			helper.assertTrue(reloaded.gameMode.getGameModeForPlayer() == GameType.SPECTATOR,
					"The sealed player left spectator mode when his rock was loaded back as another instance");
			helper.assertTrue(LivingComponentPossession.getEntitiesPossessing(loadedBack).contains(possession(reloaded))
					&& !LivingComponentPossession.getEntitiesPossessing(savedRock).contains(possession(reloaded)),
					"The rock that was loaded back does not list its sealed player, or the removed one still does");
			gone = onlyLine(helper, log, "Angelo rock instance gone", reloaded.getUUID());
			assertFacts(helper, gone, "possessor=" + reloaded.getUUID(), "rock=" + savedRock.getId(),
					"rockUuid=" + savedRock.getUUID(), "removal=UNLOADED_TO_CHUNK", "formed=true",
					"inLevel=" + loadedBack.getId(), "sameInstance=false", "tick=" + tick);
			String rebound = onlyLine(helper, log, "Angelo rock rebound", reloaded.getUUID());
			assertFacts(helper, rebound, "possessor=" + reloaded.getUUID(), "rock=" + savedRock.getId(),
					"newRock=" + loadedBack.getId(), "rockUuid=" + loadedBack.getUUID(), "removal=UNLOADED_TO_CHUNK",
					"formed=true", "waited=0", "tick=" + tick);
			helper.assertTrue(log.linesStarting("Angelo rock release", reloaded.getUUID()).isEmpty(),
					"A rock loaded back as another instance wrote a release line");

			// the rebound seal is a real one: the new instance breaking kills the player as before
			possession(reloaded).tick();
			helper.assertTrue(LivingComponentPossession.getEntityPossessedBy(reloaded) == loadedBack && reloaded.hurtSources.isEmpty(),
					"The rebound seal did not hold on the tick after");
			loadedBack.breakRock();
			loadedBack.tick();
			log.clear();
			possession(reloaded).tick();
			assertSingleRockKill(helper, reloaded, ModDamageTypes.ROCK_BROKEN, "rockBroken");
			gone = onlyLine(helper, log, "Angelo rock instance gone", reloaded.getUUID());
			assertFacts(helper, gone, "rock=" + loadedBack.getId(), "removal=DISCARDED", "inLevel=none");
			released = onlyLine(helper, log, "Angelo rock release", reloaded.getUUID());
			assertFacts(helper, released, "rock=" + loadedBack.getId(), "rockRemoval=DISCARDED", "waited=0",
					"death=" + ModDamageTypes.ROCK_BROKEN.location());

			// the Respawn button on a rock that is still there: no rock-gone line, and the release says who asked
			LivingComponentPossession.setPossessionTarget(respawned, liveRock, "angelo_rock");
			log.clear();
			ClAngeloRockButtonPacket.handleOnServer(respawned, ClAngeloRockButtonPacket.respawn());
			helper.assertTrue(log.linesStarting("Angelo rock instance gone", respawned.getUUID()).isEmpty(),
					"A rock that was still there wrote a rock-gone line");
			released = onlyLine(helper, log, "Angelo rock release", respawned.getUUID());
			assertFacts(helper, released, "player=" + respawned.getUUID(), "rock=" + liveRock.getId(), "rockRemoval=none",
					"formed=false", "playerAlive=true", "death=" + ModDamageTypes.ROCK_RESPAWN.location(), "tick=" + tick);
			helper.assertTrue(released.contains("respawnFromAngeloRock"),
					"The release does not name the Respawn button's path as what asked for it: " + released);
			helper.succeed();
		}
		finally {
			liveRock.discard();
			savedRock.discard();
			brokenRock.discard();
			if (loadedBack != null) {
				loadedBack.discard();
			}
			respawned.discard();
			reloaded.discard();
			broken.discard();
		}
	}

	/**
	 * UC-D26: a rock that is not in the level is not a broken rock. Only one that was killed or discarded kills its sealed
	 * player. One that was merely unloaded is waited for (a chunk's entities load after the chunk, so a player loaded first
	 * finds it missing for a few ticks) and taken back when it appears. Where the level has read the chunk's entities and
	 * found nothing it counts as broken, as 1.16 counted a rock its UUID did not find. One that never comes back, or went
	 * to another level, lets its player out alive.
	 */
	@GameTest(template = "empty", timeoutTicks = 40)
	public static void sealedPlayerWaitsForAnAngeloRockThatIsNotInTheLevel(GameTestHelper helper) {
		RecordingPlayer relogged = createPlayer(helper, "RockRelogged", GameType.SURVIVAL);
		RecordingPlayer lost = createPlayer(helper, "RockLost", GameType.SURVIVAL);
		RecordingPlayer left = createPlayer(helper, "RockLeftLevel", GameType.SURVIVAL);
		RecordingPlayer stranded = createPlayer(helper, "RockStranded", GameType.SURVIVAL);
		AngeloRockEntity lateRock = createFormedRock(helper, new Vec3(1.5D, 2.0D, 1.5D));
		AngeloRockEntity lostRock = createFormedRock(helper, new Vec3(3.5D, 2.0D, 1.5D));
		AngeloRockEntity leftRock = createFormedRock(helper, new Vec3(5.5D, 2.0D, 1.5D));
		// never added to the level, and standing in a chunk it does not have
		AngeloRockEntity farRock = new AngeloRockEntity(ModEntityTypes.ANGELO_ROCK.get(), helper.getLevel());
		AngeloRockEntity lateBack = null;
		try (LogCapture log = LogCapture.open()) {
			helper.assertTrue(log.sees("Server log capture probe"),
					"The test cannot see the server log, so it could not tell a missing line from a silent log");
			long tick = helper.getLevel().getGameTime();

			// the player is there before his rock: the level has the rock three ticks later
			CompoundTag lateSaved = lateRock.saveWithoutId(new CompoundTag());
			LivingComponentPossession.setPossessionTarget(relogged, lateRock, "angelo_rock");
			lateRock.setRemoved(Entity.RemovalReason.UNLOADED_TO_CHUNK);
			log.clear();
			for (int miss = 1; miss <= 3; miss++) {
				possession(relogged).tick();
				helper.assertTrue(LivingComponentPossession.isPossessingSomeone(relogged) && relogged.isAlive()
						&& relogged.hurtSources.isEmpty(),
						"A sealed player was released or hurt while his Angelo rock was not in the level yet (miss " + miss + ")");
			}
			helper.assertTrue(relogged.gameMode.getGameModeForPlayer() == GameType.SPECTATOR,
					"The sealed player left spectator mode while his rock was not in the level yet");
			String missing = onlyLine(helper, log, "Angelo rock instance gone", relogged.getUUID());
			assertFacts(helper, missing, "rock=" + lateRock.getId(), "removal=UNLOADED_TO_CHUNK", "inLevel=none");
			helper.assertTrue(log.linesStarting("Angelo rock release", relogged.getUUID()).isEmpty(),
					"A rock that was only not in the level yet wrote a release line");
			lateBack = loadBack(helper, lateSaved);
			possession(relogged).tick();
			helper.assertTrue(LivingComponentPossession.getEntityPossessedBy(relogged) == lateBack && relogged.hurtSources.isEmpty(),
					"A rock that appeared three ticks late was not taken back by its sealed player");
			String rebound = onlyLine(helper, log, "Angelo rock rebound", relogged.getUUID());
			assertFacts(helper, rebound, "rock=" + lateRock.getId(), "newRock=" + lateBack.getId(), "waited=3",
					"tick=" + tick);

			// the level has the chunk and has read its entities, and the rock is nowhere in them
			LivingComponentPossession.setPossessionTarget(lost, lostRock, "angelo_rock");
			lostRock.setRemoved(Entity.RemovalReason.UNLOADED_TO_CHUNK);
			log.clear();
			int heldLost = 0;
			while (heldLost < 60) {
				possession(lost).tick();
				if (!LivingComponentPossession.isPossessingSomeone(lost)) {
					break;
				}
				heldLost++;
			}
			helper.assertTrue(!LivingComponentPossession.isPossessingSomeone(lost),
					"A rock that is nowhere in a chunk the level has read kept its sealed player for " + heldLost + " ticks");
			helper.assertTrue(heldLost >= 5,
					"A sealed player was broken after " + heldLost + " ticks without his rock, before the level could show it");
			assertSingleRockKill(helper, lost, ModDamageTypes.ROCK_BROKEN, "rockBroken");
			String lostRelease = onlyLine(helper, log, "Angelo rock release", lost.getUUID());
			assertFacts(helper, lostRelease, "rockRemoval=UNLOADED_TO_CHUNK",
					"death=" + ModDamageTypes.ROCK_BROKEN.location(), "waited=" + heldLost);

			// a rock that went to another level cannot be followed, and nothing broke it
			LivingComponentPossession.setPossessionTarget(left, leftRock, "angelo_rock");
			leftRock.setRemoved(Entity.RemovalReason.CHANGED_DIMENSION);
			log.clear();
			possession(left).tick();
			helper.assertTrue(!LivingComponentPossession.isPossessingSomeone(left),
					"A sealed player stayed in a rock that went to another level");
			helper.assertTrue(left.isAlive() && left.hurtSources.isEmpty(),
					"A rock that went to another level killed its sealed player");
			helper.assertTrue(left.gameMode.getGameModeForPlayer() == GameType.SURVIVAL,
					"The player let out of a rock that went to another level did not get his game mode back");
			String leftRelease = onlyLine(helper, log, "Angelo rock release", left.getUUID());
			assertFacts(helper, leftRelease, "rockRemoval=CHANGED_DIMENSION", "playerAlive=true", "death=none", "waited=0");

			// the rock's chunk is not in the level: waited for a good while, then the player is let out alive
			farRock.setPos(2_000_000.5D, 80.0D, 2_000_000.5D);
			LivingComponentPossession.setPossessionTarget(stranded, farRock, "angelo_rock");
			farRock.setRemoved(Entity.RemovalReason.UNLOADED_TO_CHUNK);
			log.clear();
			int heldStranded = 0;
			while (heldStranded < 1000) {
				possession(stranded).tick();
				if (!LivingComponentPossession.isPossessingSomeone(stranded)) {
					break;
				}
				heldStranded++;
			}
			helper.assertTrue(heldStranded >= 100,
					"A sealed player was let out after " + heldStranded + " ticks, though his rock's chunk is not in the level");
			helper.assertTrue(!LivingComponentPossession.isPossessingSomeone(stranded),
					"A sealed player was kept for " + heldStranded + " ticks for a rock that never comes back");
			helper.assertTrue(stranded.isAlive() && stranded.hurtSources.isEmpty(),
					"A rock that never came back killed its sealed player");
			helper.assertTrue(stranded.gameMode.getGameModeForPlayer() == GameType.SURVIVAL,
					"The player let out of a rock that never came back did not get his game mode back");
			onlyLine(helper, log, "Angelo rock instance gone", stranded.getUUID());
			String strandedRelease = onlyLine(helper, log, "Angelo rock release", stranded.getUUID());
			assertFacts(helper, strandedRelease, "rockRemoval=UNLOADED_TO_CHUNK", "playerAlive=true", "death=none",
					"waited=" + heldStranded);
			helper.succeed();
		}
		finally {
			farRock.discard();
			leftRock.discard();
			lostRock.discard();
			lateRock.discard();
			if (lateBack != null) {
				lateBack.discard();
			}
			stranded.discard();
			left.discard();
			lost.discard();
			relogged.discard();
		}
	}

	/**
	 * Q5: a player saved sealed in an Angelo rock is sealed in it again when he is loaded. 1.16 saved the possessed UUID and
	 * the game mode before it with the player; the port kept neither, so a relogged player came back a free spectator, out of
	 * his rock and stuck in spectator mode. The rock is looked up by its UUID after the load, a player loaded before his rock
	 * is held where he was saved until the level has it, and on leaving he gets the game mode saved with the seal.
	 */
	@GameTest(template = "empty", timeoutTicks = 40)
	public static void sealedPlayerIsStillInHisAngeloRockAfterRelog(GameTestHelper helper) {
		RecordingPlayer sealed = createPlayer(helper, "RockRelogNow", GameType.ADVENTURE);
		RecordingPlayer waiting = createPlayer(helper, "RockRelogLate", GameType.CREATIVE);
		AngeloRockEntity rock = createFormedRock(helper, new Vec3(1.5D, 2.0D, 1.5D));
		AngeloRockEntity lateRock = createFormedRock(helper, new Vec3(3.5D, 2.0D, 1.5D));
		RecordingPlayer back = null;
		RecordingPlayer waitingBack = null;
		AngeloRockEntity rockBack = null;
		AngeloRockEntity lateRockBack = null;
		try (LogCapture log = LogCapture.open()) {
			helper.assertTrue(log.sees("Server log capture probe"),
					"The test cannot see the server log, so it could not tell a missing line from a silent log");
			long tick = helper.getLevel().getGameTime();

			// his rock is in the level when he is
			LivingComponentPossession.setPossessionTarget(sealed, rock, "angelo_rock");
			possession(sealed).tick();
			CompoundTag savedPlayer = sealed.saveWithoutId(new CompoundTag());
			CompoundTag savedRock = rock.saveWithoutId(new CompoundTag());
			sealed.discard();
			rock.setRemoved(Entity.RemovalReason.UNLOADED_TO_CHUNK);
			back = loadPlayer(helper, sealed.getGameProfile(), savedPlayer);
			enterLevel(helper, back);
			rockBack = loadBack(helper, savedRock);
			log.clear();
			possession(back).tick();
			helper.assertTrue(LivingComponentPossession.getEntityPossessedBy(back) == rockBack,
					"A sealed player who logged out and in again is no longer in his Angelo rock");
			helper.assertTrue(back.isAlive() && back.hurtSources.isEmpty(),
					"A sealed player was hurt when he came back to his Angelo rock");
			helper.assertTrue(back.gameMode.getGameModeForPlayer() == GameType.SPECTATOR,
					"A sealed player who came back to his Angelo rock is not a spectator");
			helper.assertTrue(LivingComponentPossession.getEntitiesPossessing(rockBack).contains(possession(back)),
					"The rock does not list the player who came back to it");
			helper.assertTrue(back.position().distanceToSqr(rockBack.position()) < 1.0E-6D,
					"A sealed player who came back is not at his rock");
			String rebound = onlyLine(helper, log, "Angelo rock rebound", back.getUUID());
			assertFacts(helper, rebound, "possessor=" + back.getUUID(), "rock=none", "newRock=" + rockBack.getId(),
					"rockUuid=" + rockBack.getUUID(), "waited=0", "tick=" + tick);

			// what he gets back is the game mode saved with the seal, not the spectator mode of the player save
			ClAngeloRockButtonPacket.handleOnServer(back, ClAngeloRockButtonPacket.respawn());
			helper.assertTrue(!LivingComponentPossession.isPossessingSomeone(back),
					"The Respawn button kept the player who came back in his rock");
			assertSingleRockKill(helper, back, ModDamageTypes.ROCK_RESPAWN, "rockRespawn", GameType.ADVENTURE);

			// he is there before his rock: held where he was saved, and the level has the rock three ticks later
			LivingComponentPossession.setPossessionTarget(waiting, lateRock, "angelo_rock");
			possession(waiting).tick();
			CompoundTag savedWaiting = waiting.saveWithoutId(new CompoundTag());
			CompoundTag savedLateRock = lateRock.saveWithoutId(new CompoundTag());
			waiting.discard();
			lateRock.setRemoved(Entity.RemovalReason.UNLOADED_TO_CHUNK);
			waitingBack = loadPlayer(helper, waiting.getGameProfile(), savedWaiting);
			// a server that forces its own game mode on login
			waitingBack.setGameMode(GameType.SURVIVAL);
			enterLevel(helper, waitingBack);
			Vec3 savedAt = waitingBack.position();
			log.clear();
			for (int miss = 1; miss <= 3; miss++) {
				if (miss == 2) {
					waitingBack.setPos(savedAt.add(6.0D, 0.0D, 0.0D));
					int stopRidingBefore = waitingBack.stopRidingCalls;
					waitingBack.teleportTo(helper.getLevel(), savedAt.x + 9.0D, savedAt.y, savedAt.z, 0.0F, 0.0F);
					helper.assertTrue(waitingBack.stopRidingCalls == stopRidingBefore,
							"Spectator teleport ran for a player loaded as sealed while his rock was not in the level yet");
				}
				possession(waitingBack).tick();
				helper.assertTrue(waitingBack.isAlive() && waitingBack.hurtSources.isEmpty(),
						"A player loaded as sealed was hurt while his rock was not in the level yet (miss " + miss + ")");
			}
			helper.assertTrue(waitingBack.gameMode.getGameModeForPlayer() == GameType.SPECTATOR,
					"A player loaded as sealed was left in " + waitingBack.gameMode.getGameModeForPlayer()
					+ " while his rock was not in the level yet");
			helper.assertTrue(waitingBack.position().distanceToSqr(savedAt) < 1.0E-6D,
					"A player loaded as sealed moved away from where he was saved while his rock was not in the level yet");
			String awaited = onlyLine(helper, log, "Possession target awaited after load", waitingBack.getUUID());
			assertFacts(helper, awaited, "player=" + waitingBack.getUUID(), "target=" + lateRock.getUUID(), "type=angelo_rock",
					"preGameMode=creative", "tick=" + tick);
			helper.assertTrue(log.linesStarting("Angelo rock release", waitingBack.getUUID()).isEmpty(),
					"A rock that was only not in the level yet wrote a release line");
			lateRockBack = loadBack(helper, savedLateRock);
			possession(waitingBack).tick();
			helper.assertTrue(LivingComponentPossession.getEntityPossessedBy(waitingBack) == lateRockBack
					&& waitingBack.hurtSources.isEmpty(),
					"A rock that appeared three ticks after its player was loaded was not taken back");
			String lateRebound = onlyLine(helper, log, "Angelo rock rebound", waitingBack.getUUID());
			assertFacts(helper, lateRebound, "rock=none", "newRock=" + lateRockBack.getId(), "waited=3", "tick=" + tick);
			ClAngeloRockButtonPacket.handleOnServer(waitingBack, ClAngeloRockButtonPacket.respawn());
			assertSingleRockKill(helper, waitingBack, ModDamageTypes.ROCK_RESPAWN, "rockRespawn", GameType.CREATIVE);
			helper.succeed();
		}
		finally {
			if (lateRockBack != null) {
				lateRockBack.discard();
			}
			if (rockBack != null) {
				rockBack.discard();
			}
			if (waitingBack != null) {
				waitingBack.discard();
			}
			if (back != null) {
				back.discard();
			}
			lateRock.discard();
			rock.discard();
			waiting.discard();
			sealed.discard();
		}
	}

	/**
	 * Q5: a player loaded as sealed whose rock does not come is dealt with as one whose rock vanished in the session. Where the
	 * level has read the entities of his chunk and his rock is in none of them, he is broken as rockBroken after the grace;
	 * where his rock's chunk never comes, he is let out alive after the wait. Either way he gets the game mode saved with the
	 * seal and not the spectator mode of the player save.
	 */
	@GameTest(template = "empty", timeoutTicks = 40)
	public static void reloggedPlayerWhoseAngeloRockIsGoneIsBrokenOrLetOut(GameTestHelper helper) {
		RecordingPlayer gone = createPlayer(helper, "RockRelogGone", GameType.ADVENTURE);
		RecordingPlayer stranded = createPlayer(helper, "RockRelogStranded", GameType.CREATIVE);
		AngeloRockEntity goneRock = createFormedRock(helper, new Vec3(1.5D, 2.0D, 1.5D));
		AngeloRockEntity strandedRock = createFormedRock(helper, new Vec3(3.5D, 2.0D, 1.5D));
		RecordingPlayer goneBack = null;
		RecordingPlayer strandedBack = null;
		try (LogCapture log = LogCapture.open()) {
			helper.assertTrue(log.sees("Server log capture probe"),
					"The test cannot see the server log, so it could not tell a missing line from a silent log");

			// the rock was broken while the player was offline: the level has his chunk and no rock in it
			LivingComponentPossession.setPossessionTarget(gone, goneRock, "angelo_rock");
			possession(gone).tick();
			CompoundTag savedGone = gone.saveWithoutId(new CompoundTag());
			gone.discard();
			goneRock.discard();
			goneBack = loadPlayer(helper, gone.getGameProfile(), savedGone);
			enterLevel(helper, goneBack);
			log.clear();
			int held = 0;
			while (held < 60) {
				possession(goneBack).tick();
				if (!goneBack.hurtSources.isEmpty()) {
					break;
				}
				held++;
			}
			helper.assertTrue(!goneBack.hurtSources.isEmpty(),
					"A player loaded as sealed whose rock is in no entity the level has read was not broken in " + held + " ticks");
			helper.assertTrue(held >= 5,
					"A player loaded as sealed was broken after " + held + " ticks without his rock, before the level could show it");
			assertSingleRockKill(helper, goneBack, ModDamageTypes.ROCK_BROKEN, "rockBroken", GameType.ADVENTURE);
			helper.assertTrue(goneBack.gameMode.getGameModeForPlayer() == GameType.ADVENTURE,
					"The player broken as his rock was gone was left in " + goneBack.gameMode.getGameModeForPlayer());
			String goneRelease = onlyLine(helper, log, "Angelo rock release", goneBack.getUUID());
			assertFacts(helper, goneRelease, "player=" + goneBack.getUUID(), "rock=none", "rockUuid=" + goneRock.getUUID(),
					"death=" + ModDamageTypes.ROCK_BROKEN.location(), "waited=" + held);

			// the rock's chunk is not in the level, and the player is not in it either: waited for, then let out alive
			LivingComponentPossession.setPossessionTarget(stranded, strandedRock, "angelo_rock");
			possession(stranded).tick();
			CompoundTag savedStranded = stranded.saveWithoutId(new CompoundTag());
			stranded.discard();
			strandedRock.discard();
			moveSavedPlayer(savedStranded, 2_000_000.5D, 80.0D, 2_000_000.5D);
			strandedBack = loadPlayer(helper, stranded.getGameProfile(), savedStranded);
			log.clear();
			int waited = 0;
			while (waited < 1000) {
				possession(strandedBack).tick();
				if (strandedBack.gameMode.getGameModeForPlayer() != GameType.SPECTATOR) {
					break;
				}
				waited++;
			}
			helper.assertTrue(waited >= 100,
					"A player loaded as sealed was let out after " + waited + " ticks, though his rock's chunk is not in the level");
			helper.assertTrue(strandedBack.gameMode.getGameModeForPlayer() == GameType.CREATIVE,
					"A player loaded as sealed was left in " + strandedBack.gameMode.getGameModeForPlayer() + " after "
					+ waited + " ticks for a rock that never came");
			helper.assertTrue(strandedBack.isAlive() && strandedBack.hurtSources.isEmpty(),
					"A rock that never came back killed the player who was loaded as sealed in it");
			String strandedRelease = onlyLine(helper, log, "Angelo rock release", strandedBack.getUUID());
			assertFacts(helper, strandedRelease, "rock=none", "rockUuid=" + strandedRock.getUUID(), "playerAlive=true",
					"death=none", "waited=" + waited);
			helper.succeed();
		}
		finally {
			if (strandedBack != null) {
				strandedBack.discard();
			}
			if (goneBack != null) {
				goneBack.discard();
			}
			strandedRock.discard();
			goneRock.discard();
			stranded.discard();
			gone.discard();
		}
	}

	/**
	 * Q5: a Pillar Man hiding in a mob was as free after a relog as a sealed player. His host is looked up by its UUID, the
	 * hide goes on until a new Shift press, and a host that is gone lets him out alive, in the game mode he had before he hid.
	 */
	@GameTest(template = "empty", timeoutTicks = 40)
	public static void reloggedPillarmanHiderIsStillInHisHost(GameTestHelper helper) {
		RecordingPlayer hider = createPlayer(helper, "HideRelog", GameType.CREATIVE);
		RecordingPlayer orphan = createPlayer(helper, "HideRelogOrphan", GameType.ADVENTURE);
		Pig host = helper.spawn(EntityType.PIG, new Vec3(1.5D, 2.0D, 1.5D));
		Pig lostHost = helper.spawn(EntityType.PIG, new Vec3(3.5D, 2.0D, 1.5D));
		host.setNoAi(true);
		lostHost.setNoAi(true);
		RecordingPlayer hiderBack = null;
		RecordingPlayer orphanBack = null;
		Pig hostBack = null;
		try {
			LivingComponentPossession.setPossessionTarget(hider, host, LivingComponentPossession.PILLARMAN_HIDE_IN_ENTITY);
			possession(hider).tick();
			CompoundTag savedHider = hider.saveWithoutId(new CompoundTag());
			CompoundTag savedHost = host.saveWithoutId(new CompoundTag());
			hider.discard();
			host.setRemoved(Entity.RemovalReason.UNLOADED_TO_CHUNK);
			hiderBack = loadPlayer(helper, hider.getGameProfile(), savedHider);
			enterLevel(helper, hiderBack);
			hostBack = loadPigBack(helper, savedHost);
			possession(hiderBack).tick();
			helper.assertTrue(LivingComponentPossession.getEntityPossessedBy(hiderBack) == hostBack,
					"A Pillar Man hider who logged out and in again is no longer in his host");
			helper.assertTrue(LivingComponentPossession.PILLARMAN_HIDE_IN_ENTITY.equals(possession(hiderBack).possessionType),
					"The hide that was loaded back is not a Pillar Man hide any more");
			possession(hiderBack).tick();
			helper.assertTrue(LivingComponentPossession.getEntityPossessedBy(hiderBack) == hostBack,
					"A Pillar Man who came back left his host without pressing Shift");
			hiderBack.setShiftKeyDown(true);
			possession(hiderBack).tick();
			helper.assertTrue(!LivingComponentPossession.isPossessingSomeone(hiderBack),
					"A new Shift press did not take a Pillar Man who came back out of his host");
			helper.assertTrue(hiderBack.gameMode.getGameModeForPlayer() == GameType.CREATIVE && hiderBack.hurtSources.isEmpty(),
					"A Pillar Man who came back and left his host did not get his game mode back unhurt");

			// the host is gone: he is let out alive once the level has shown it is not there
			LivingComponentPossession.setPossessionTarget(orphan, lostHost, LivingComponentPossession.PILLARMAN_HIDE_IN_ENTITY);
			possession(orphan).tick();
			CompoundTag savedOrphan = orphan.saveWithoutId(new CompoundTag());
			orphan.discard();
			lostHost.discard();
			orphanBack = loadPlayer(helper, orphan.getGameProfile(), savedOrphan);
			enterLevel(helper, orphanBack);
			int held = 0;
			while (held < 60) {
				possession(orphanBack).tick();
				if (orphanBack.gameMode.getGameModeForPlayer() != GameType.SPECTATOR) {
					break;
				}
				held++;
			}
			helper.assertTrue(orphanBack.gameMode.getGameModeForPlayer() == GameType.ADVENTURE,
					"A Pillar Man whose host is gone was left in " + orphanBack.gameMode.getGameModeForPlayer() + " after "
					+ held + " ticks");
			helper.assertTrue(held >= 5,
					"A Pillar Man was let out after " + held + " ticks without his host, before the level could show it");
			helper.assertTrue(orphanBack.isAlive() && orphanBack.hurtSources.isEmpty(),
					"A Pillar Man whose host is gone was hurt when he was let out");
			helper.succeed();
		}
		finally {
			if (orphanBack != null) {
				orphanBack.discard();
			}
			if (hostBack != null) {
				hostBack.discard();
			}
			if (hiderBack != null) {
				hiderBack.discard();
			}
			lostHost.discard();
			host.discard();
			orphan.discard();
			hider.discard();
		}
	}

	/**
	 * Q5: a save with no possession in it, or with a damaged one, loads a free player and writes no error, as every save did
	 * before possessions were saved.
	 */
	@GameTest(template = "empty", timeoutTicks = 40)
	public static void playerSavedWithoutAValidPossessionLoadsAsBefore(GameTestHelper helper) {
		RecordingPlayer sealed = createPlayer(helper, "RockOldSave", GameType.SURVIVAL);
		AngeloRockEntity rock = createFormedRock(helper, new Vec3(1.5D, 2.0D, 1.5D));
		RecordingPlayer loaded = null;
		try (LogCapture log = LogCapture.open()) {
			helper.assertTrue(log.sees("Server log capture probe"),
					"The test cannot see the server log, so it could not tell a missing line from a silent log");
			LivingComponentPossession.setPossessionTarget(sealed, rock, "angelo_rock");
			possession(sealed).tick();
			CompoundTag saved = sealed.saveWithoutId(new CompoundTag());
			sealed.discard();
			String key = NeoForgeRegistries.ATTACHMENT_TYPES.getKey(ModDataAttachmentTypes.ENTITY_POSSESSION.get()).toString();

			CompoundTag oldSave = saved.copy();
			attachmentsOf(oldSave).remove(key);
			CompoundTag emptyEntry = saved.copy();
			attachmentsOf(emptyEntry).put(key, new CompoundTag());
			CompoundTag targetOnly = saved.copy();
			CompoundTag entry = new CompoundTag();
			entry.putUUID("Possessed", rock.getUUID());
			attachmentsOf(targetOnly).put(key, entry);
			CompoundTag unknownMode = saved.copy();
			CompoundTag entryWithMode = entry.copy();
			entryWithMode.putString("PossessPrevMode", "no_such_mode");
			attachmentsOf(unknownMode).put(key, entryWithMode);

			List<String> names = List.of("A save from before possessions were saved", "An empty possession entry",
					"A possession entry with a target and no game mode", "A possession entry with an unknown game mode");
			List<CompoundTag> saves = List.of(oldSave, emptyEntry, targetOnly, unknownMode);
			for (int i = 0; i < saves.size(); i++) {
				loaded = loadPlayer(helper, sealed.getGameProfile(), saves.get(i));
				enterLevel(helper, loaded);
				for (int t = 0; t < 30; t++) {
					possession(loaded).tick();
				}
				helper.assertTrue(LivingComponentPossession.getEntityPossessedBy(loaded) == null,
						names.get(i) + " put the player it loaded into a possession");
				helper.assertTrue(loaded.isAlive() && loaded.hurtSources.isEmpty()
						&& loaded.gameMode.getGameModeForPlayer() == GameType.SPECTATOR,
						names.get(i) + " changed the player it loaded");
				loaded.discard();
				loaded = null;
			}
			helper.assertTrue(!log.anyLineStarting("Failed to deserialize data attachment"),
					"Loading a save without a valid possession wrote a deserialization error to the server log");
			helper.succeed();
		}
		finally {
			if (loaded != null) {
				loaded.discard();
			}
			rock.discard();
			sealed.discard();
		}
	}

	/**
	 * Q5: a possession is saved with its player, but a load onto a player who is in the level already (his snapshot put
	 * back, as Return to Zero does) neither puts a free player into the possession the snapshot was taken in nor changes
	 * the one a hidden player is in: it is a live link to its target, not state to put back.
	 */
	@GameTest(template = "empty", timeoutTicks = 40)
	public static void restoringASnapshotLeavesTheLivePossessionAlone(GameTestHelper helper) {
		RecordingPlayer hider = createPlayer(helper, "RestoreHider", GameType.CREATIVE);
		Pig host = helper.spawn(EntityType.PIG, new Vec3(1.5D, 2.0D, 1.5D));
		Pig otherHost = helper.spawn(EntityType.PIG, new Vec3(3.5D, 2.0D, 1.5D));
		host.setNoAi(true);
		otherHost.setNoAi(true);
		try {
			LivingComponentPossession.setPossessionTarget(hider, host, LivingComponentPossession.PILLARMAN_HIDE_IN_ENTITY);
			possession(hider).tick();
			EntityStateRestore.Snapshot whileHidden = EntityStateRestore.capture(hider);

			// he is free when the snapshot taken while he hid is put back
			LivingComponentPossession.setPossessionTarget(hider, null, null);
			EntityStateRestore.restore(hider, whileHidden);
			for (int t = 0; t < 30; t++) {
				possession(hider).tick();
			}
			Set<LivingComponentPossession> inHost = LivingComponentPossession.getEntitiesPossessing(host);
			helper.assertTrue(!LivingComponentPossession.isHeldByPossession(hider) && (inHost == null || inHost.isEmpty()),
					"Putting back a snapshot taken while a player hid put the free player into the hide again");
			helper.assertTrue(hider.gameMode.getGameModeForPlayer() == GameType.CREATIVE && hider.isAlive()
					&& hider.hurtSources.isEmpty(), "Putting back a snapshot changed the game mode or the health of a free player");

			// he hides in another host when it is put back
			LivingComponentPossession.setPossessionTarget(hider, otherHost, LivingComponentPossession.PILLARMAN_HIDE_IN_ENTITY);
			possession(hider).tick();
			LivingComponentPossession before = possession(hider);
			EntityStateRestore.restore(hider, whileHidden);
			possession(hider).tick();
			helper.assertTrue(possession(hider) == before && LivingComponentPossession.getEntityPossessedBy(hider) == otherHost,
					"Putting back a snapshot took a hidden player out of his host or into another one");
			Set<LivingComponentPossession> inOtherHost = LivingComponentPossession.getEntitiesPossessing(otherHost);
			helper.assertTrue(inOtherHost != null && inOtherHost.size() == 1 && inOtherHost.contains(before),
					"The host does not list the hidden player exactly once after a snapshot was put back");
			helper.succeed();
		}
		finally {
			otherHost.discard();
			host.discard();
			hider.discard();
		}
	}

	/**
	 * Q5 follow-up: history puts a player back by replacing his object with a new one made from the mark's data. His seal is
	 * a live link to the rock, not data a rewind puts back: the mark has none here, and the new object is held by the same
	 * rock all the same. The new object used to be left outside the rock in spectator mode, with no seal.
	 */
	@GameTest(template = "empty", timeoutTicks = 60, batch = HISTORY_BATCH + "swap")
	public static void sealedPlayerIsStillInHisAngeloRockWhenHistoryReplacesHisObject(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		scene.floor(2);
		ServerPlayer player = scene.player(2.5D, 2.0D, 2.5D);
		player.setGameMode(GameType.ADVENTURE);
		AngeloRockEntity rock = createFormedRock(helper, new Vec3(1.5D, 2.0D, 1.5D));
		UUID playerId = player.getUUID();
		UUID rockId = rock.getUUID();
		WholeWorldSession session = scene.open("possession_swap");

		// sealed after the mark, and different from it, so that history replaces his object
		helper.runAfterDelay(1, () -> {
			LivingComponentPossession.setPossessionTarget(player, rock, LivingComponentPossession.ANGELO_ROCK);
			player.giveExperienceLevels(5);
		});
		helper.runAfterDelay(2, () -> scene.rewind(session, RewindRequest.EVERYTHING));
		helper.runAfterDelay(3, () -> {
			scene.rewound();
			ServerPlayer now = scene.online(playerId);
			helper.assertTrue(now != null && now != player && player.isRemoved() && now.experienceLevel == 0,
					"Fixture: history did not replace the sealed player's object with one holding the mark's data");
			helper.assertTrue(LivingComponentPossession.isHeldByPossession(now),
					"A sealed player is not sealed any more after history replaced his object");
			scene.when(() -> LivingComponentPossession.getEntityPossessedBy(now) != null, 20,
					"the new object of a sealed player is in his Angelo rock", () -> {
				Entity inLevel = scene.level.getEntity(rockId);
				LivingComponentPossession seal = possession(now);
				helper.assertTrue(inLevel instanceof AngeloRockEntity && inLevel.isAlive()
						&& LivingComponentPossession.getEntityPossessedBy(now) == inLevel,
						"The new object of a sealed player is not in the Angelo rock the level has");
				helper.assertTrue(now.isAlive() && now.gameMode.getGameModeForPlayer() == GameType.SPECTATOR,
						"The new object of a sealed player is not a live spectator");
				helper.assertTrue(LivingComponentPossession.getActualGameModeWhilePossessing(now).orElse(null) == GameType.ADVENTURE
						&& LivingComponentPossession.ANGELO_ROCK.equals(seal.possessionType),
						"The seal of the new object lost the game mode he had before it, or its type");
				Set<LivingComponentPossession> inRock = LivingComponentPossession.getEntitiesPossessing(inLevel);
				helper.assertTrue(inRock != null && inRock.size() == 1 && inRock.contains(seal),
						"The rock does not list the new object and only it");
				helper.assertTrue(now.position().distanceToSqr(inLevel.position()) < 1.0E-6D,
						"The new object of a sealed player is not at his rock");
				helper.succeed();
			});
		});
	}

	/**
	 * Q5 follow-up: a new object that cannot hold the seal (the game gives a player made after a death none) is not left in
	 * the spectator mode of the seal; it gets the game mode he had before the seal, and the rock stops listing his old object.
	 */
	@GameTest(template = "empty", timeoutTicks = 40, batch = HISTORY_BATCH + "letout")
	public static void sealedPlayerWhoseNewObjectCannotBeHeldGetsHisGameModeBack(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		ServerPlayer player = scene.player(2.5D, 2.0D, 2.5D);
		player.setGameMode(GameType.ADVENTURE);
		AngeloRockEntity rock = createFormedRock(helper, new Vec3(1.5D, 2.0D, 1.5D));
		LivingComponentPossession.setPossessionTarget(player, rock, LivingComponentPossession.ANGELO_ROCK);
		helper.assertTrue(LivingComponentPossession.getEntitiesPossessing(rock).contains(possession(player))
				&& player.gameMode.getGameModeForPlayer() == GameType.SPECTATOR,
				"Fixture: the player is not sealed in the rock");

		// the respawn of a death, without the death: the old object still holds the seal when the new one is made
		ServerPlayer fresh = scene.server.getPlayerList().respawn(player, false, Entity.RemovalReason.KILLED);
		fresh.connection.player = fresh;
		assertLetOut(helper, rock, player, fresh);
		helper.succeed();
	}

	/**
	 * Q5 follow-up: a new object in another level cannot be held by a rock that is not there, and is not broken for it: the
	 * player is let out alive with the game mode he had before the seal.
	 */
	@GameTest(template = "empty", timeoutTicks = 40, batch = HISTORY_BATCH + "level")
	public static void sealedPlayerWhoseNewObjectIsInAnotherLevelIsLetOutAlive(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		ServerPlayer player = scene.player(2.5D, 2.0D, 2.5D);
		player.setGameMode(GameType.ADVENTURE);
		AngeloRockEntity rock = createFormedRock(helper, new Vec3(1.5D, 2.0D, 1.5D));
		LivingComponentPossession.setPossessionTarget(player, rock, LivingComponentPossession.ANGELO_ROCK);
		ServerLevel nether = scene.server.getLevel(net.minecraft.world.level.Level.NETHER);
		helper.assertTrue(nether != null, "Fixture: the test server has no Nether");

		Consumer<PlayerRespawnPositionEvent> toNether = event -> {
			if (event.getEntity() == player) {
				event.setDimensionTransition(new DimensionTransition(nether, new Vec3(0.5D, 100.0D, 0.5D), Vec3.ZERO, 0.0F,
						0.0F, DimensionTransition.DO_NOTHING));
			}
		};
		NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, true, PlayerRespawnPositionEvent.class, toNether);
		ServerPlayer fresh;
		try {
			fresh = scene.server.getPlayerList().respawn(player, true, Entity.RemovalReason.CHANGED_DIMENSION);
		}
		finally {
			NeoForge.EVENT_BUS.unregister(toNether);
		}
		fresh.connection.player = fresh;
		helper.assertTrue(fresh.level() == nether, "Fixture: the new object is not in the Nether");
		assertLetOut(helper, rock, player, fresh);
		helper.succeed();
	}

	/**
	 * Q5 follow-up: a player who is sealed and offline when the world is rewound keeps his seal. His file is written with the
	 * mark's data, in which he was not sealed, but the seal is not the mark's to give or take, as the game mode already was
	 * not; a player in spectator mode with no seal was left behind otherwise.
	 */
	@GameTest(template = "empty", timeoutTicks = 60, batch = HISTORY_BATCH + "offline")
	public static void sealedPlayerWhoWasOfflineForARewindIsStillSealedAtHisLogin(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		scene.floor(2);
		ServerPlayer player = scene.player(2.5D, 2.0D, 2.5D);
		player.setGameMode(GameType.ADVENTURE);
		AngeloRockEntity rock = createFormedRock(helper, new Vec3(1.5D, 2.0D, 1.5D));
		GameProfile profile = player.getGameProfile();
		UUID rockId = rock.getUUID();
		WholeWorldSession session = scene.open("possession_offline");

		// sealed after the mark, and gone from the server with the seal in his file
		helper.runAfterDelay(1, () -> {
			LivingComponentPossession.setPossessionTarget(player, rock, LivingComponentPossession.ANGELO_ROCK);
			scene.server.getPlayerList().remove(player);
		});
		helper.runAfterDelay(2, () -> scene.rewind(session, RewindRequest.EVERYTHING));
		helper.runAfterDelay(3, () -> {
			helper.assertTrue(scene.rewound().playersLater() == 1, "Fixture: the offline player's data does not wait for him");
			PendingWork.worldSaved(scene.server);
			ServerPlayer back = scene.login(profile);
			helper.assertTrue(LivingComponentPossession.isHeldByPossession(back),
					"A sealed player who was offline for a rewind is not sealed when he logs in");
			scene.when(() -> LivingComponentPossession.getEntityPossessedBy(back) != null, 20,
					"the player who logged in is in his Angelo rock", () -> {
				helper.assertTrue(LivingComponentPossession.getEntityPossessedBy(back) == scene.level.getEntity(rockId)
						&& back.gameMode.getGameModeForPlayer() == GameType.SPECTATOR,
						"The player who logged in sealed is not a spectator in his Angelo rock");
				helper.succeed();
			});
		});
	}

	/**
	 * Q5 follow-up: a rewind that erases the rock a player is sealed in (it did not exist at the mark) leaves him as any
	 * vanished rock does: broken once the level has shown it is not there, with the game mode he had before the seal. A
	 * spectator sealed nowhere is what he used to be.
	 */
	@GameTest(template = "empty", timeoutTicks = 80, batch = HISTORY_BATCH + "erased")
	public static void sealedPlayerWhoseRockTheRewindErasesIsBrokenNotLeftASpectator(GameTestHelper helper) {
		WorldHistoryScene scene = new WorldHistoryScene(helper);
		scene.floor(2);
		ServerPlayer player = scene.player(2.5D, 2.0D, 2.5D);
		player.setGameMode(GameType.ADVENTURE);
		UUID playerId = player.getUUID();
		UUID[] rockId = new UUID[1];
		WholeWorldSession session = scene.open("possession_erased");

		helper.runAfterDelay(1, () -> {
			AngeloRockEntity rock = createFormedRock(helper, new Vec3(1.5D, 2.0D, 1.5D));
			rockId[0] = rock.getUUID();
			LivingComponentPossession.setPossessionTarget(player, rock, LivingComponentPossession.ANGELO_ROCK);
		});
		helper.runAfterDelay(2, () -> scene.rewind(session, RewindRequest.EVERYTHING));
		helper.runAfterDelay(3, () -> {
			scene.rewound();
			ServerPlayer now = scene.online(playerId);
			helper.assertTrue(now != null && now != player && player.isRemoved() && scene.level.getEntity(rockId[0]) == null,
					"Fixture: the rewind did not replace the sealed player's object and erase his rock");
			scene.when(() -> !now.isAlive(), 40, "the player whose rock the rewind erased is broken", () -> {
				helper.assertTrue(now.gameMode.getGameModeForPlayer() == GameType.ADVENTURE
						&& !LivingComponentPossession.isHeldByPossession(now),
						"The player whose rock the rewind erased was broken in " + now.gameMode.getGameModeForPlayer()
						+ ", not in the game mode he had before the seal");
				helper.succeed();
			});
		});
	}

	private static void assertLetOut(GameTestHelper helper, AngeloRockEntity rock, ServerPlayer old, ServerPlayer fresh) {
		helper.assertTrue(fresh != old && old.isRemoved() && fresh.isAlive(),
				"Fixture: the player's object was not replaced by a live one");
		helper.assertTrue(fresh.gameMode.getGameModeForPlayer() == GameType.ADVENTURE,
				"A sealed player whose new object cannot be held was left in " + fresh.gameMode.getGameModeForPlayer()
				+ ", not in the game mode he had before the seal");
		helper.assertTrue(!LivingComponentPossession.isHeldByPossession(fresh),
				"A new object that cannot be held by the rock was sealed in it");
		Set<LivingComponentPossession> inRock = LivingComponentPossession.getEntitiesPossessing(rock);
		helper.assertTrue(inRock != null && inRock.isEmpty(),
				"The rock still lists the old object of a player who was let out: " + (inRock != null ? inRock.size() : -1));
		helper.assertTrue(rock.isAlive() && fresh.getHealth() > 0.0F, "Letting the player out broke the rock or hurt him");
	}

	@GameTest(template = "empty", timeoutTicks = 40)
	public static void pillarmanHideLeavesOnNewSneakAndBlocksTeleport(GameTestHelper helper) {
		RecordingPlayer hider = createPlayer(helper, "PillarmanHider", GameType.SURVIVAL);
		Pig host = helper.spawn(EntityType.PIG, new Vec3(1.5D, 2.0D, 1.5D));
		Pig other = helper.spawn(EntityType.PIG, new Vec3(4.5D, 2.0D, 1.5D));
		AngeloRockEntity rock = createRock(helper, new Vec3(3.5D, 2.0D, 3.5D));
		host.setNoAi(true);
		other.setNoAi(true);
		try {
			hider.setShiftKeyDown(true);
			LivingComponentPossession.setPossessionTarget(hider, host, LivingComponentPossession.PILLARMAN_HIDE_IN_ENTITY);
			LivingComponentPossession data = possession(hider);
			data.tick();
			helper.assertTrue(LivingComponentPossession.getEntityPossessedBy(hider) == host,
					"Shift already held when hiding ended the possession");

			int stopRidingBefore = hider.stopRidingCalls;
			hider.teleportTo(helper.getLevel(), other.getX(), other.getY(), other.getZ(), 0.0F, 0.0F);
			helper.assertTrue(hider.stopRidingCalls == stopRidingBefore, "Spectator teleport ran while possessing");
			hider.setCamera(other);
			helper.assertTrue(hider.getCamera() == hider, "Server camera switched to another entity while possessing");

			hider.setShiftKeyDown(false);
			data.tick();
			helper.assertTrue(LivingComponentPossession.isPossessingSomeone(hider), "Releasing Shift ended the possession");
			hider.setShiftKeyDown(true);
			data.tick();
			helper.assertTrue(!LivingComponentPossession.isPossessingSomeone(hider), "A new Shift press did not leave the host");
			helper.assertTrue(hider.gameMode.getGameModeForPlayer() == GameType.SURVIVAL, "Leaving the host did not restore the game mode");
			helper.assertTrue(hider.hurtSources.isEmpty(), "Leaving a Pillar Man host hurt the player");

			stopRidingBefore = hider.stopRidingCalls;
			hider.teleportTo(helper.getLevel(), other.getX(), other.getY(), other.getZ(), 0.0F, 0.0F);
			helper.assertTrue(hider.stopRidingCalls == stopRidingBefore + 1, "Teleport probe did not run without possession");

			// Shift does not leave an Angelo rock (1.16 cancelled that camera reset)
			hider.setShiftKeyDown(false);
			LivingComponentPossession.setPossessionTarget(hider, rock, "angelo_rock");
			data.tick();
			hider.setShiftKeyDown(true);
			data.tick();
			helper.assertTrue(LivingComponentPossession.getEntityPossessedBy(hider) == rock, "Shift released a player from an Angelo rock");
			helper.assertTrue(hider.hurtSources.isEmpty(), "Shift in an Angelo rock hurt the player");
			helper.succeed();
		}
		finally {
			rock.discard();
			host.discard();
			other.discard();
			hider.discard();
		}
	}

	@GameTest(template = "empty", timeoutTicks = 40)
	public static void possessionExitUsesFreshVariationReport(GameTestHelper helper) {
		RecordingPlayer hider = createPlayer(helper, "PossessionReport", GameType.SURVIVAL);
		Pig host = helper.spawn(EntityType.PIG, new Vec3(1.5D, 2.0D, 1.5D));
		AngeloRockEntity rock = createRock(helper, new Vec3(3.5D, 2.0D, 3.5D));
		host.setNoAi(true);
		try {
			StandManualInput.setServerVariationKey(hider, true);
			LivingComponentPossession.setPossessionTarget(hider, host, LivingComponentPossession.PILLARMAN_HIDE_IN_ENTITY);
			LivingComponentPossession data = possession(hider);
			data.tick();
			helper.assertTrue(LivingComponentPossession.getEntityPossessedBy(hider) == host,
					"Variation already held on entry ended Pillar Man hiding");

			StandManualInput.setServerVariationKey(hider, false);
			data.tick();
			helper.assertTrue(LivingComponentPossession.getEntityPossessedBy(hider) == host,
					"Releasing Variation ended Pillar Man hiding");
			hider.setShiftKeyDown(true);
			data.tick();
			helper.assertTrue(LivingComponentPossession.getEntityPossessedBy(hider) == host,
					"A fresh Sneak press ended hiding with an explicit Variation release report");
			hider.setShiftKeyDown(false);
			StandManualInput.setServerVariationKey(hider, true);
			data.tick();
			helper.assertFalse(LivingComponentPossession.isPossessingSomeone(hider),
					"A fresh Variation report without Sneak did not end hiding");
			helper.assertTrue(hider.gameMode.getGameModeForPlayer() == GameType.SURVIVAL && hider.hurtSources.isEmpty(),
					"Leaving a Pillar Man host did not restore survival without damage");

			StandManualInput.setServerVariationKey(hider, false);
			LivingComponentPossession.setPossessionTarget(hider, rock, "angelo_rock");
			hider.setShiftKeyDown(true);
			data.tick();
			helper.assertTrue(LivingComponentPossession.getEntityPossessedBy(hider) == rock,
					"Sneak released a player from an Angelo rock with an explicit Variation release report");
			hider.setShiftKeyDown(false);
			StandManualInput.setServerVariationKey(hider, true);
			data.tick();
			helper.assertTrue(LivingComponentPossession.getEntityPossessedBy(hider) == rock && hider.hurtSources.isEmpty(),
					"A fresh Variation press released or hurt a player sealed in an Angelo rock");
			helper.succeed();
		}
		finally {
			StandManualInput.clear(hider);
			rock.discard();
			host.discard();
			hider.discard();
		}
	}

	private static void assertSingleRockKill(GameTestHelper helper, RecordingPlayer player,
			ResourceKey<DamageType> expected, String msgId) {
		assertSingleRockKill(helper, player, expected, msgId, GameType.SURVIVAL);
	}

	private static void assertSingleRockKill(GameTestHelper helper, RecordingPlayer player,
			ResourceKey<DamageType> expected, String msgId, GameType restoredGameMode) {
		helper.assertTrue(player.hurtSources.size() == 1, "Expected one rock kill, got " + player.hurtSources.size());
		DamageSource source = player.hurtSources.get(0);
		helper.assertTrue(source.typeHolder().is(expected), "Rock kill used " + source.typeHolder().getRegisteredName());
		helper.assertTrue(msgId.equals(source.type().msgId()), "Rock kill death message id is " + source.type().msgId());
		helper.assertTrue(source.is(DamageTypeTags.BYPASSES_ARMOR) && source.is(DamageTypeTags.BYPASSES_INVULNERABILITY),
				"Rock kill does not bypass armor and invulnerability");
		helper.assertTrue(player.hurtAmounts.get(0) == Float.MAX_VALUE, "Rock kill was not lethal");
		helper.assertTrue(player.invulnerableAtHurt.get(0) == 0, "Invulnerability ticks were not cleared before the rock kill");
		helper.assertTrue(player.gameModeAtHurt.get(0) == restoredGameMode,
				"Rock kill hit the player in " + player.gameModeAtHurt.get(0) + ", not the restored " + restoredGameMode);
	}

	private static LivingComponentPossession possession(ServerPlayer player) {
		return player.getData(ModDataAttachmentTypes.ENTITY_POSSESSION.get());
	}

	private static AngeloRockEntity createRock(GameTestHelper helper, Vec3 relativePos) {
		AngeloRockEntity rock = new AngeloRockEntity(ModEntityTypes.ANGELO_ROCK.get(), helper.getLevel());
		Vec3 pos = helper.absoluteVec(relativePos);
		rock.setPos(pos.x, pos.y, pos.z);
		helper.assertTrue(helper.getLevel().addFreshEntity(rock), "Could not add Angelo rock");
		return rock;
	}

	// a rock as a world loads it from a save: its creation is complete
	private static AngeloRockEntity createFormedRock(GameTestHelper helper, Vec3 relativePos) {
		AngeloRockEntity rock = new AngeloRockEntity(ModEntityTypes.ANGELO_ROCK.get(), helper.getLevel());
		CompoundTag data = rock.saveWithoutId(new CompoundTag());
		data.putBoolean("Created", true);
		rock.load(data);
		Vec3 pos = helper.absoluteVec(relativePos);
		rock.setPos(pos.x, pos.y, pos.z);
		helper.assertTrue(helper.getLevel().addFreshEntity(rock), "Could not add Angelo rock");
		helper.assertTrue(rock.isFullyFormed(), "Fixture: the rock loaded as created is not formed");
		return rock;
	}

	// the rock as a chunk load reads it from its saved data: the same UUID, another instance
	private static AngeloRockEntity loadBack(GameTestHelper helper, CompoundTag saved) {
		AngeloRockEntity rock = new AngeloRockEntity(ModEntityTypes.ANGELO_ROCK.get(), helper.getLevel());
		rock.load(saved);
		helper.assertTrue(helper.getLevel().addFreshEntity(rock), "Could not load the Angelo rock back");
		return rock;
	}

	private static Pig loadPigBack(GameTestHelper helper, CompoundTag saved) {
		Pig pig = EntityType.PIG.create(helper.getLevel());
		helper.assertTrue(pig != null, "Could not create the host to load back");
		pig.load(saved);
		helper.assertTrue(helper.getLevel().addFreshEntity(pig), "Could not load the host back");
		return pig;
	}

	// the player as a login reads him from his save: the same profile, his saved data and his saved game mode
	private static RecordingPlayer loadPlayer(GameTestHelper helper, GameProfile profile, CompoundTag saved) {
		RecordingPlayer player = new RecordingPlayer(helper.getLevel(), profile);
		player.load(saved);
		player.loadGameTypes(saved);
		return player;
	}

	private static void enterLevel(GameTestHelper helper, RecordingPlayer player) {
		helper.assertTrue(helper.getLevel().addFreshEntity(player), "Could not add the player who was loaded");
	}

	private static void moveSavedPlayer(CompoundTag saved, double x, double y, double z) {
		ListTag pos = new ListTag();
		pos.add(DoubleTag.valueOf(x));
		pos.add(DoubleTag.valueOf(y));
		pos.add(DoubleTag.valueOf(z));
		saved.put("Pos", pos);
	}

	private static CompoundTag attachmentsOf(CompoundTag savedEntity) {
		if (!savedEntity.contains("neoforge:attachments", Tag.TAG_COMPOUND)) {
			savedEntity.put("neoforge:attachments", new CompoundTag());
		}
		return savedEntity.getCompound("neoforge:attachments");
	}

	private static String onlyLine(GameTestHelper helper, LogCapture log, String start, UUID entity) {
		List<String> found = log.linesStarting(start, entity);
		helper.assertTrue(found.size() == 1,
				"The server log got " + found.size() + " '" + start + "' lines for " + entity + ", expected 1");
		return found.get(0);
	}

	// a fact is a whole space-separated word of the line, so rock=1 is not found in rock=12
	private static void assertFacts(GameTestHelper helper, String line, String... facts) {
		List<String> words = Arrays.asList(line.split(" "));
		for (String fact : facts) {
			helper.assertTrue(words.contains(fact), "The line lacks " + fact + ": " + line);
		}
	}

	/** The messages the server log gets while it is open; the capture is taken off again on close. */
	private static final class LogCapture implements AutoCloseable {
		private final List<String> lines = Collections.synchronizedList(new ArrayList<>());
		private final LoggerContext context = (LoggerContext) LogManager.getContext(JojoMod.class.getClassLoader(), false);
		private final AbstractAppender appender = new AbstractAppender("angelo-rock-exit-capture", null, null, true,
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

		void clear() {
			lines.clear();
		}

		List<String> linesStarting(String start, UUID entity) {
			synchronized (lines) {
				return lines.stream().filter(line -> line.startsWith(start) && line.contains(entity.toString())).toList();
			}
		}

		boolean anyLineStarting(String start) {
			synchronized (lines) {
				return lines.stream().anyMatch(line -> line.startsWith(start));
			}
		}

		@Override
		public void close() {
			context.getConfiguration().getRootLogger().removeAppender(appender.getName());
			appender.stop();
			context.updateLoggers();
		}
	}

	private static RecordingPlayer createPlayer(GameTestHelper helper, String name, GameType gameType) {
		RecordingPlayer player = new RecordingPlayer(helper.getLevel(), name);
		player.setGameMode(gameType);
		player.setNoGravity(true);
		player.setPos(helper.absoluteVec(new Vec3(2.5D, 2.0D, 2.5D)));
		helper.assertTrue(helper.getLevel().addFreshEntity(player), "Could not add test player");
		return player;
	}

	/** FakePlayer ignores damage; this records each hit and treats a lethal one as death. */
	private static final class RecordingPlayer extends FakePlayer {
		final List<DamageSource> hurtSources = new ArrayList<>();
		final List<Float> hurtAmounts = new ArrayList<>();
		final List<Integer> invulnerableAtHurt = new ArrayList<>();
		final List<GameType> gameModeAtHurt = new ArrayList<>();
		final List<Boolean> resistanceAtHurt = new ArrayList<>();
		int stopRidingCalls;

		RecordingPlayer(ServerLevel level, String name) {
			this(level, new GameProfile(UUID.randomUUID(), name));
		}

		RecordingPlayer(ServerLevel level, GameProfile profile) {
			super(level, profile);
		}

		@Override
		public boolean hurt(DamageSource source, float amount) {
			hurtSources.add(source);
			hurtAmounts.add(amount);
			invulnerableAtHurt.add(invulnerableTime);
			gameModeAtHurt.add(gameMode.getGameModeForPlayer());
			resistanceAtHurt.add(hasEffect(MobEffects.DAMAGE_RESISTANCE));
			if (amount >= Float.MAX_VALUE) {
				setHealth(0.0F);
			}
			return true;
		}

		@Override
		public void stopRiding() {
			stopRidingCalls++;
			super.stopRiding();
		}
	}
}
