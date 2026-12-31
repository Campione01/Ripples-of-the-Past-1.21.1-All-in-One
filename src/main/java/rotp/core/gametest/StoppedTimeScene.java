package rotp.core.gametest;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.mojang.authlib.GameProfile;

import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.core.BlockPos;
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
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.init.ModStatusEffects;
import rotp.core.subsystems.timestop.TimeStopState;

/**
 * Bodies high above every test cell, ticked and put away within the test's own tick, so the stop reaches no neighbour.
 * Players are ticked as the level and their connection tick them.
 */
final class StoppedTimeScene implements AutoCloseable {
	private static final int STOP_TICKS = 1000;

	final GameTestHelper helper;
	final ServerLevel level;
	final TimeStopState state;
	final Vec3 high;
	private final List<Entity> bodies = new ArrayList<>();
	private final List<EmbeddedChannel> channels = new ArrayList<>();
	private final Map<BlockPos, BlockState> before = new LinkedHashMap<>();
	private final long dayTime;
	private final float rainLevel;

	StoppedTimeScene(GameTestHelper helper) {
		this.helper = helper;
		level = helper.getLevel();
		state = level.getData(ModDataAttachmentTypes.TIME_STOP.get());
		high = Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(0, 60, 0)));
		dayTime = level.getDayTime();
		rainLevel = level.getRainLevel(1.0F);
	}

	/** A real server player in survival, with too little food for the game's own healing. */
	ServerPlayer survivor(Vec3 at) {
		GameProfile profile = new GameProfile(UUID.randomUUID(), "stopped-time-mock");
		ServerPlayer player = new ServerPlayer(level.getServer(), level, profile, ClientInformation.createDefault());
		Connection connection = new Connection(PacketFlow.SERVERBOUND);
		channels.add(new EmbeddedChannel(connection));
		player.connection = new ServerGamePacketListenerImpl(level.getServer(), connection, player,
				CommonListenerCookie.createInitial(profile, false)) {
			@Override public void send(Packet<?> packet, PacketSendListener listener) {}
		};
		enter(player, at);
		player.setGameMode(GameType.SURVIVAL);
		player.getFoodData().setFoodLevel(10);
		player.getFoodData().setSaturation(0.0F);
		player.setHealth(player.getMaxHealth());
		liftJoinProtection(player);
		return player;
	}

	Pig stillPig(Vec3 at) {
		Pig pig = EntityType.PIG.create(level);
		pig.removeAllGoals(goal -> true);
		enter(pig, at);
		return pig;
	}

	private void enter(Entity body, Vec3 at) {
		body.setPos(at);
		body.setNoGravity(true);
		bodies.add(body);
		helper.assertTrue(level.addFreshEntity(body), "Fixture: a body could not enter the level");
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
		helper.assertTrue(moves(caster), "Fixture: the caster does not move in the stop");
	}

	void stopTimeOf(ServerPlayer caster, ChunkPos center) {
		caster.addEffect(new MobEffectInstance(ModStatusEffects.TIME_STOP, STOP_TICKS, 0, false, false));
		helper.assertTrue(state.tryPutInstance(new TimeStopState.Instance(caster.getId(), STOP_TICKS, STOP_TICKS, center, 2,
				caster.getId(), "stopped_time_gametest")), "Fixture: could not stop time");
	}

	boolean moves(Entity body) {
		return state.isTimeStopped(body) && !state.shouldFreeze(body);
	}

	/** The two halves of a connected player's tick: the level's and the connection's. */
	void tick(Entity body, int times) {
		for (int i = 0; i < times; i++) {
			level.tickNonPassenger(body);
			if (body instanceof ServerPlayer player) {
				player.connection.tick();
			}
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
		for (Entity body : bodies) {
			state.removeInstance(body.getId());
			body.discard();
		}
		channels.forEach(EmbeddedChannel::finishAndReleaseAll);
		before.forEach((at, block) -> level.setBlock(at, block, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE));
		level.setDayTime(dayTime);
		level.setRainLevel(rainLevel);
		level.updateSkyBrightness();
	}
}
