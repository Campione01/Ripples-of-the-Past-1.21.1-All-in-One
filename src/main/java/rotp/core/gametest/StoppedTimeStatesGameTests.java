package rotp.core.gametest;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.mojang.authlib.GameProfile;

import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.PacketSendListener;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import rotp.core.api.time.EntityTimeRates;
import rotp.core.core.JojoMod;
import rotp.core.impl.powers.vampirism.SunWeakness;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.init.ModStatusEffects;
import rotp.core.init.power.ModPlayerPowers;
import rotp.core.powersystem.PowerClass;
import rotp.core.subsystems.timestop.TimeStopState;
import rotp.core.util.functions.DamageUtil;

/**
 * Owner, 2026-12-31: what goes on in stopped time for whoever moves in it (the lungs, the sunlight that stands there, all
 * that is in the body already), what stays as it stood in whoever is frozen, and that bodies outside the stop and bodies
 * in slowed or quickened time burn and freeze as ever. Players are ticked as the level and their connection tick them.
 */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class StoppedTimeStatesGameTests {
	private static final Map<Entity, Float> RATES = new IdentityHashMap<>();
	private static final int RATE_TICKS = 20;

	static {
		EntityTimeRates.registerPersonalClock(JojoMod.resLoc("gametest_stopped_time_states"),
				entity -> RATES.getOrDefault(entity, EntityTimeRates.NO_RATE));
	}

	private StoppedTimeStatesGameTests() {}

	@GameTest(template = "empty", batch = GameTestBatches.TIME_STOP)
	public static void whatIsInTheBodyGoesOnForWhoeverMoves(GameTestHelper helper) {
		try (Scene scene = new Scene(helper)) {
			ServerPlayer mover = scene.survivor(scene.high);
			scene.stopTimeOf(mover);
			for (Holder<MobEffect> harm : List.of(MobEffects.WITHER, MobEffects.POISON)) {
				mover.setHealth(mover.getMaxHealth());
				mover.invulnerableTime = 0;
				mover.addEffect(new MobEffectInstance(harm, 200, 1));
				scene.tick(mover, 50);
				helper.assertTrue(mover.getHealth() < mover.getMaxHealth() && mover.getEffect(harm).getDuration() == 150,
						harm.getRegisteredName() + " did not go on: health " + mover.getHealth());
				mover.removeEffect(harm);
			}
			mover.setHealth(10.0F);
			mover.addEffect(new MobEffectInstance(MobEffects.REGENERATION, 200, 1));
			scene.tick(mover, 50);
			helper.assertTrue(mover.getHealth() > 10.0F, "Regeneration did not go on");
			mover.removeEffect(MobEffects.REGENERATION);

			int food = mover.getFoodData().getFoodLevel();
			mover.addEffect(new MobEffectInstance(MobEffects.HUNGER, 200, 99));
			scene.tick(mover, 20);
			helper.assertTrue(mover.getFoodData().getFoodLevel() < food, "Hunger did not go on");
		}
		helper.succeed();
	}

	@GameTest(template = "empty", batch = GameTestBatches.TIME_STOP)
	public static void whoeverMovesUsesUpTheirAirAndDrowns(GameTestHelper helper) {
		try (Scene scene = new Scene(helper)) {
			ServerPlayer mover = scene.survivor(scene.high);
			scene.pool(mover.blockPosition(), Blocks.WATER);
			scene.stopTimeOf(mover);
			mover.setAirSupply(100);
			scene.tick(mover, 1);
			helper.assertTrue(mover.getAirSupply() == 99, "A diver's air did not fall: " + mover.getAirSupply());
			mover.setAirSupply(-15);
			scene.tick(mover, 5);
			helper.assertTrue(mover.getHealth() == mover.getMaxHealth() - 2.0F && mover.getAirSupply() == 0,
					"A diver without air did not drown: health " + mover.getHealth() + ", air " + mover.getAirSupply());
			scene.pool(mover.blockPosition(), Blocks.AIR);
			scene.tick(mover, 1);
			helper.assertTrue(mover.getAirSupply() == 4, "No breath was taken out of the water: " + mover.getAirSupply());

			mover.setHealth(mover.getMaxHealth());
			mover.invulnerableTime = 0;
			scene.put(BlockPos.containing(mover.getEyePosition()), Blocks.STONE);
			scene.tick(mover, 1);
			helper.assertTrue(mover.getHealth() < mover.getMaxHealth(), "Whoever moves did not choke inside a block");
		}
		helper.succeed();
	}

	@GameTest(template = "empty", batch = GameTestBatches.TIME_STOP)
	public static void theSunlightThatStandsThereBurnsAVampireWhoMoves(GameTestHelper helper) {
		try (Scene scene = new Scene(helper)) {
			ServerPlayer vampire = scene.survivor(scene.high);
			PowerClass.PLAYER_POWER.attachGet(vampire).setPowerType(ModPlayerPowers.VAMPIRISM.get());
			scene.clearNoon();
			helper.assertTrue(SunWeakness.isSunny(scene.level, vampire), "Fixture: the vampire does not stand in the sun");
			scene.stopTimeOf(vampire);
			float health = vampire.getHealth();
			scene.tick(vampire, 1);
			helper.assertTrue(vampire.getHealth() <= health - SunWeakness.SUN_DAMAGE + 0.5F
							&& vampire.hasEffect(ModStatusEffects.VAMPIRE_SUN_BURN),
					"The sun did not burn a vampire who moves: health " + health + " to " + vampire.getHealth());
		}
		helper.succeed();
	}

	@GameTest(template = "empty", batch = GameTestBatches.TIME_STOP)
	public static void whoeverMovesThawsIsQuenchedAndTakesABlowOfFire(GameTestHelper helper) {
		try (Scene scene = new Scene(helper)) {
			ServerPlayer mover = scene.survivor(scene.high);
			scene.stopTimeOf(mover);
			mover.setTicksFrozen(100);
			scene.tick(mover, 1);
			helper.assertTrue(mover.getTicksFrozen() == 98, "No thaw outside the snow: " + mover.getTicksFrozen());

			Pig attacker = EntityType.PIG.create(scene.level);
			attacker.setPos(scene.high);
			mover.invulnerableTime = 0;
			helper.assertTrue(mover.hurt(DamageUtil.make(scene.level, DamageTypes.IN_FIRE, attacker), 3.0F)
					&& mover.getHealth() < mover.getMaxHealth(), "Fire from somebody's hand did not hurt");
			mover.igniteForSeconds(5.0F);
			helper.assertTrue(mover.getRemainingFireTicks() == 100, "A blow could not set alight whoever moves");

			scene.pool(mover.blockPosition(), Blocks.WATER);
			scene.tick(mover, 1);
			helper.assertTrue(mover.getRemainingFireTicks() <= 0, "Water did not put the fire out");
		}
		helper.succeed();
	}

	@GameTest(template = "empty", batch = GameTestBatches.TIME_STOP)
	public static void whoeverIsFrozenKeepsEveryStateAsItStood(GameTestHelper helper) {
		try (Scene scene = new Scene(helper)) {
			ServerPlayer caster = scene.survivor(scene.high);
			ServerPlayer burning = scene.survivor(scene.high.add(3, 0, 0));
			ServerPlayer diver = scene.survivor(scene.high.add(0, 10, 0));
			scene.pool(diver.blockPosition(), Blocks.WATER);
			burning.setRemainingFireTicks(90);
			burning.setTicksFrozen(60);
			burning.addEffect(new MobEffectInstance(MobEffects.WITHER, 100, 1));
			diver.setAirSupply(100);
			scene.stopTimeOf(caster);
			helper.assertTrue(scene.state.shouldFreeze(burning) && scene.state.shouldFreeze(diver)
					&& !scene.state.shouldFreeze(caster), "Fixture: the stop holds the wrong ones");
			scene.tick(burning, 60);
			scene.tick(diver, 60);
			helper.assertTrue(burning.getRemainingFireTicks() == 90 && burning.getTicksFrozen() == 60
							&& burning.getEffect(MobEffects.WITHER).getDuration() == 100
							&& burning.getHealth() == burning.getMaxHealth(),
					"A frozen body's fire, frost or wither went on: fire " + burning.getRemainingFireTicks() + ", frost "
							+ burning.getTicksFrozen() + ", health " + burning.getHealth());
			helper.assertTrue(diver.getAirSupply() == 100, "A frozen diver used up air: " + diver.getAirSupply());

			scene.state.removeInstance(caster.getId());
			scene.tick(burning, 1);
			scene.tick(diver, 1);
			helper.assertTrue(burning.getRemainingFireTicks() == 89
							&& burning.getEffect(MobEffects.WITHER).getDuration() == 99 && diver.getAirSupply() == 99,
					"What had stood still did not go on as time resumed: fire " + burning.getRemainingFireTicks()
							+ ", air " + diver.getAirSupply());
		}
		helper.succeed();
	}

	@GameTest(template = "empty", batch = GameTestBatches.TIME_STOP)
	public static void aBodyOutsideTheStopBurnsAsEver(GameTestHelper helper) {
		try (Scene scene = new Scene(helper)) {
			ServerPlayer burning = scene.survivor(scene.high);
			ChunkPos here = burning.chunkPosition();
			scene.stopTimeOf(burning, new ChunkPos(here.x + 3, here.z));
			helper.assertTrue(!scene.state.isTimeStopped(burning), "Fixture: the stop reaches the burning body");
			burning.setRemainingFireTicks(100);
			scene.tick(burning, 21);
			helper.assertTrue(burning.getRemainingFireTicks() == 79 && burning.getHealth() == burning.getMaxHealth() - 2.0F,
					"Fire outside the stop changed: ticks " + burning.getRemainingFireTicks() + ", health " + burning.getHealth());
		}
		helper.succeed();
	}

	@GameTest(template = "empty", batch = "stopped_time_states_rates")
	public static void slowedAndQuickenedBodiesBurnAndFreezeAtTheirOwnPace(GameTestHelper helper) {
		float[] rates = {0.25F, 1.0F, 4.0F};
		List<Paced> bodies = new ArrayList<>();
		for (int i = 0; i < rates.length; i++) {
			BlockPos burnsAt = new BlockPos(i * 3, 2, 0);
			BlockPos freezesAt = new BlockPos(i * 3, 2, 3);
			helper.setBlock(burnsAt.below(), Blocks.STONE);
			helper.setBlock(freezesAt.below(), Blocks.STONE);
			helper.setBlock(freezesAt, Blocks.POWDER_SNOW);
			Pig burning = stillPig(helper, burnsAt, rates[i]);
			burning.setRemainingFireTicks(100);
			bodies.add(new Paced(rates[i], burning, stillPig(helper, freezesAt, rates[i])));
		}
		helper.runAfterDelay(RATE_TICKS, () -> {
			try {
				for (Paced body : bodies) {
					int burnt = body.burning.tickCount;
					int frozen = body.freezing.tickCount;
					String at = " at rate " + body.rate + " after " + burnt + " and " + frozen + " ticks of their own";
					helper.assertTrue(Math.abs(burnt - RATE_TICKS * body.rate) <= 1.0F, "The pace is not the rate" + at);
					helper.assertTrue(body.burning.getRemainingFireTicks() == 100 - burnt,
							"Fire ticks left " + body.burning.getRemainingFireTicks() + at);
					helper.assertTrue(body.burning.getMaxHealth() - body.burning.getHealth() == (burnt + 19) / 20,
							"Health " + body.burning.getHealth() + at);
					helper.assertTrue(body.freezing.getTicksFrozen() == frozen, "Frost " + body.freezing.getTicksFrozen() + at);
				}
			}
			finally {
				for (Paced body : bodies) {
					RATES.remove(body.burning);
					RATES.remove(body.freezing);
					helper.setBlock(helper.relativePos(body.freezing.blockPosition()), Blocks.AIR);
					body.burning.discard();
					body.freezing.discard();
				}
			}
			helper.succeed();
		});
	}

	private static Pig stillPig(GameTestHelper helper, BlockPos at, float rate) {
		Pig pig = EntityType.PIG.create(helper.getLevel());
		pig.setPos(Vec3.atBottomCenterOf(helper.absolutePos(at)));
		pig.removeAllGoals(goal -> true);
		pig.setPersistenceRequired();
		RATES.put(pig, rate);
		helper.assertTrue(helper.getLevel().addFreshEntity(pig), "Fixture: a pig could not enter the level");
		return pig;
	}

	private record Paced(float rate, Pig burning, Pig freezing) {}

	/** Bodies high above every test cell, ticked and put away within the test's own tick, so the stop reaches no neighbour. */
	private static final class Scene implements AutoCloseable {
		final GameTestHelper helper;
		final ServerLevel level;
		final TimeStopState state;
		final Vec3 high;
		private final List<ServerPlayer> players = new ArrayList<>();
		private final List<EmbeddedChannel> channels = new ArrayList<>();
		private final Map<BlockPos, BlockState> before = new LinkedHashMap<>();
		private final long dayTime;
		private final float rainLevel;

		Scene(GameTestHelper helper) {
			this.helper = helper;
			level = helper.getLevel();
			state = level.getData(ModDataAttachmentTypes.TIME_STOP.get());
			high = Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(0, 60, 0)));
			dayTime = level.getDayTime();
			rainLevel = level.getRainLevel(1.0F);
		}

		/** A real server player in survival, with too little food for the game's own healing. */
		ServerPlayer survivor(Vec3 at) {
			GameProfile profile = new GameProfile(UUID.randomUUID(), "stop-state-mock");
			ServerPlayer player = new ServerPlayer(level.getServer(), level, profile, ClientInformation.createDefault());
			Connection connection = new Connection(PacketFlow.SERVERBOUND);
			channels.add(new EmbeddedChannel(connection));
			player.connection = new ServerGamePacketListenerImpl(level.getServer(), connection, player,
					CommonListenerCookie.createInitial(profile, false)) {
				@Override public void send(Packet<?> packet, PacketSendListener listener) {}
			};
			player.setPos(at);
			players.add(player);
			helper.assertTrue(level.addFreshEntity(player), "Fixture: could not add the player");
			player.setGameMode(GameType.SURVIVAL);
			player.setNoGravity(true);
			player.getFoodData().setFoodLevel(10);
			player.getFoodData().setSaturation(0.0F);
			player.setHealth(player.getMaxHealth());
			liftJoinProtection(player);
			return player;
		}

		// a real player loses this join protection in its connection's first ticks
		private static void liftJoinProtection(ServerPlayer player) {
			try {
				Field spawnProtection = ServerPlayer.class.getDeclaredField("spawnInvulnerableTime");
				spawnProtection.setAccessible(true);
				spawnProtection.setInt(player, 0);
			}
			catch (ReflectiveOperationException error) {
				throw new AssertionError("Could not reach ServerPlayer.spawnInvulnerableTime", error);
			}
		}

		void stopTimeOf(ServerPlayer caster) {
			stopTimeOf(caster, caster.chunkPosition());
			helper.assertTrue(state.isTimeStopped(caster) && !state.shouldFreeze(caster), "Fixture: the caster does not move in the stop");
		}

		void stopTimeOf(ServerPlayer caster, ChunkPos center) {
			caster.addEffect(new MobEffectInstance(ModStatusEffects.TIME_STOP, 1000, 0, false, false));
			helper.assertTrue(state.tryPutInstance(new TimeStopState.Instance(caster.getId(), 1000, 1000, center, 2,
					caster.getId(), "stopped_time_states_gametest")), "Fixture: could not stop time");
		}

		/** The two halves of a connected player's tick: the level's and the connection's. */
		void tick(ServerPlayer player, int times) {
			for (int i = 0; i < times; i++) {
				level.tickNonPassenger(player);
				player.connection.tick();
			}
		}

		void clearNoon() {
			level.setDayTime(6000);
			level.setRainLevel(0.0F);
			level.updateSkyBrightness();
		}

		void put(BlockPos at, Block block) {
			before.putIfAbsent(at.immutable(), level.getBlockState(at));
			level.setBlock(at, block.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
		}

		void pool(BlockPos feet, Block block) {
			BlockPos.betweenClosed(feet.offset(-1, 0, -1), feet.offset(1, 2, 1)).forEach(at -> put(at, block));
		}

		@Override public void close() {
			for (ServerPlayer player : players) {
				state.removeInstance(player.getId());
				player.discard();
			}
			channels.forEach(EmbeddedChannel::finishAndReleaseAll);
			before.forEach((at, block) -> level.setBlock(at, block, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE));
			level.setDayTime(dayTime);
			level.setRainLevel(rainLevel);
			level.updateSkyBrightness();
		}
	}
}
