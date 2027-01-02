package rotp.core.gametest;

import java.util.UUID;
import java.util.function.Consumer;

import javax.annotation.Nullable;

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
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import rotp.core.powersystem.standpower.StandPower;

/** For a game test, the core's and an add-on's alike: players that a level without a client can have. */
public final class GameTestPlayers {
	private GameTestPlayers() {}

	/**
	 * Vanilla GameTestHelper.makeMockPlayer answers isLocalPlayer() true in the server level, which sends
	 * PlayerClientBroadcastedSettings.getPlayerSettings to the client's settings. A real server player is never the
	 * local player, so tests that reach those settings use this mock: the same damageable player without that override.
	 */
	public static Player makeServerMockPlayer(GameTestHelper helper, GameType gameType) {
		return new Player(helper.getLevel(), BlockPos.ZERO, 0.0F, new GameProfile(UUID.randomUUID(), "test-mock-player")) {
			@Override
			public boolean isSpectator() {
				return gameType == GameType.SPECTATOR;
			}

			@Override
			public boolean isCreative() {
				return gameType.isCreative();
			}
		};
	}

	/**
	 * A real server player (its stats count), added to the level, whose packets go to {@code sent}. While
	 * {@link GameTestClientLevel#play} runs it is that client's own player.
	 */
	public static ServerPlayer addServerPlayer(GameTestHelper helper, String name, Vec3 at, Consumer<Packet<?>> sent) {
		ServerLevel level = helper.getLevel();
		GameProfile profile = new GameProfile(UUID.randomUUID(), name);
		ServerPlayer player = new ServerPlayer(level.getServer(), level, profile, ClientInformation.createDefault()) {
			@Override
			public boolean isControlledByLocalInstance() {
				return level().isClientSide() || super.isControlledByLocalInstance();
			}
		};
		Connection connection = new Connection(PacketFlow.SERVERBOUND);
		new EmbeddedChannel(connection);
		player.connection = new ServerGamePacketListenerImpl(level.getServer(), connection, player,
				CommonListenerCookie.createInitial(profile, false)) {
			@Override
			public void send(Packet<?> packet, @Nullable PacketSendListener listener) {
				sent.accept(packet);
			}
		};
		player.moveTo(at.x, at.y, at.z, 0.0F, 0.0F);
		helper.assertTrue(level.addFreshEntity(player), "Could not add " + name);
		return player;
	}

	/**
	 * Takes a player a fixture had added back out of the level, with the Stand it summoned, when the fixture's setup
	 * fails: a server player left in the level makes Mob.checkDespawn discard every non-persistent monster more than
	 * 128 blocks from it on its first tick, in every later test (of an add-on's own kinds; {@link GameTestCreatures} keeps
	 * the others).
	 */
	public static void discardAfterFailedSetup(Player user) {
		StandPower power = StandPower.get(user);
		if (power != null && power.hasPower() && power.isSummoned()) {
			power.getPowerType().forceUnsummon(user, power);
		}
		user.discard();
	}
}
