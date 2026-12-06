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
 * the sealed player (rockBroken / rockRespawn), and Pillar Man hiding ends on a fresh Variation press.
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
	 * whether the level holds another instance under its UUID (a rock saved and loaded back is one), and every release
	 * says what asked for it, so a death as rockBroken that no test reproduces can be read from a live session.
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
			loadedBack = new AngeloRockEntity(ModEntityTypes.ANGELO_ROCK.get(), helper.getLevel());
			loadedBack.load(saved);
			helper.assertTrue(helper.getLevel().addFreshEntity(loadedBack), "Could not load the Angelo rock back");
			log.clear();
			possession(reloaded).tick();
			gone = onlyLine(helper, log, "Angelo rock instance gone", reloaded.getUUID());
			assertFacts(helper, gone, "possessor=" + reloaded.getUUID(), "rock=" + savedRock.getId(),
					"rockUuid=" + savedRock.getUUID(), "removal=UNLOADED_TO_CHUNK", "formed=true",
					"inLevel=" + loadedBack.getId(), "sameInstance=false", "tick=" + tick);
			released = onlyLine(helper, log, "Angelo rock release", reloaded.getUUID());
			assertFacts(helper, released, "rockRemoval=UNLOADED_TO_CHUNK", "formed=true", "playerAlive=true");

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
