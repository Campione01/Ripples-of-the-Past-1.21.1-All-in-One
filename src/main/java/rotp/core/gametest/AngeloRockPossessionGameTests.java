package rotp.core.gametest;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.LoggerContext;
import org.apache.logging.log4j.core.appender.AbstractAppender;
import org.apache.logging.log4j.core.config.Property;

import rotp.core.core.JojoMod;
import rotp.core.impl.stands.crazydiamond.AngeloRockEntity;
import rotp.core.init.ModDamageTypes;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.init.ModEntityTypes;
import rotp.core.network.c2s.ClAngeloRockButtonPacket;
import rotp.core.subsystems.entity_possessionv2.LivingComponentPossession;
import rotp.core.subsystems.entity_puppetcontrol.StandManualInput;
import com.mojang.authlib.GameProfile;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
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
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * 1.16 Angelo rock and possession exits: the rock is pickable and only player melee mines it, leaving a rock kills
 * the sealed player (rockBroken / rockRespawn) unless the rock was only unloaded, and Pillar Man hiding ends on a fresh
 * Variation press.
 */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class AngeloRockPossessionGameTests {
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
		helper.assertTrue(player.hurtSources.size() == 1, "Expected one rock kill, got " + player.hurtSources.size());
		DamageSource source = player.hurtSources.get(0);
		helper.assertTrue(source.typeHolder().is(expected), "Rock kill used " + source.typeHolder().getRegisteredName());
		helper.assertTrue(msgId.equals(source.type().msgId()), "Rock kill death message id is " + source.type().msgId());
		helper.assertTrue(source.is(DamageTypeTags.BYPASSES_ARMOR) && source.is(DamageTypeTags.BYPASSES_INVULNERABILITY),
				"Rock kill does not bypass armor and invulnerability");
		helper.assertTrue(player.hurtAmounts.get(0) == Float.MAX_VALUE, "Rock kill was not lethal");
		helper.assertTrue(player.invulnerableAtHurt.get(0) == 0, "Invulnerability ticks were not cleared before the rock kill");
		helper.assertTrue(player.gameModeAtHurt.get(0) == GameType.SURVIVAL,
				"Rock kill hit the player in " + player.gameModeAtHurt.get(0) + ", not the restored game mode");
	}

	private static LivingComponentPossession possession(RecordingPlayer player) {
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
			super(level, new GameProfile(UUID.randomUUID(), name));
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
