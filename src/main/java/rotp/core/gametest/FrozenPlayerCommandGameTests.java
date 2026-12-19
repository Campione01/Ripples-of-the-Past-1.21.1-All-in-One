package rotp.core.gametest;

import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.function.Consumer;

import com.mojang.authlib.GameProfile;

import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.PacketSendListener;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket.Action;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.core.api.time.EntityTimeRates;
import rotp.core.core.JojoMod;

/**
 * The client sends only a change of its sneak or sprint key. One that reaches the server while its player's time stands
 * still does not take effect then, but the server takes the last one once that time moves again.
 */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class FrozenPlayerCommandGameTests {
	private static final Map<Entity, Float> FROZEN = new WeakHashMap<>();

	static {
		EntityTimeRates.registerPersonalClock(JojoMod.resLoc("gametest_player_command_freeze"),
				entity -> FROZEN.getOrDefault(entity, EntityTimeRates.NO_RATE));
	}

	private FrozenPlayerCommandGameTests() {}

	@GameTest(template = "empty", timeoutTicks = 20)
	public static void aSneakOrSprintChangeAFreezeHeldBackTakesEffectAfterIt(GameTestHelper helper) {
		withPlayer(helper, "HeldPlayerCommand", player -> {
			command(player, Action.PRESS_SHIFT_KEY);
			helper.assertTrue(player.isShiftKeyDown() && !player.isSprinting(), "Fixture: the sneak key did not take");

			FROZEN.put(player, 0.0F);
			helper.assertTrue(EntityTimeRates.isPersonallyFrozen(player), "Fixture: the player's own clock did not stop");
			command(player, Action.RELEASE_SHIFT_KEY);
			command(player, Action.START_SPRINTING);
			player.connection.tick();
			helper.assertTrue(player.isShiftKeyDown() && !player.isSprinting(),
					"A player whose time stood still let go of sneaking or began to sprint");

			FROZEN.remove(player);
			player.connection.tick();
			helper.assertTrue(!player.isShiftKeyDown() && player.isSprinting(), "Once his time moved again the player was"
					+ " sneaking " + player.isShiftKeyDown() + " and sprinting " + player.isSprinting()
					+ ", not as his client had changed them while it stood still (false and true)");
		});
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 20)
	public static void aSneakChangeTakenAfterAFreezeOutranksTheOneItHeldBack(GameTestHelper helper) {
		withPlayer(helper, "LaterPlayerCommand", player -> {
			FROZEN.put(player, 0.0F);
			helper.assertTrue(EntityTimeRates.isPersonallyFrozen(player), "Fixture: the player's own clock did not stop");
			command(player, Action.PRESS_SHIFT_KEY);
			FROZEN.remove(player);
			command(player, Action.RELEASE_SHIFT_KEY);
			player.connection.tick();
			helper.assertTrue(!player.isShiftKeyDown(),
					"A sneak key held back by a freeze overrode the release the server took after the freeze");
		});
		helper.succeed();
	}

	private static void command(ServerPlayer player, Action action) {
		player.connection.handlePlayerCommand(new ServerboundPlayerCommandPacket(player, action));
	}

	// a server player with a real packet handler, taken out of the level again within the tick it was added in
	private static void withPlayer(GameTestHelper helper, String name, Consumer<ServerPlayer> test) {
		ServerLevel level = helper.getLevel();
		GameProfile profile = new GameProfile(UUID.randomUUID(), name);
		ServerPlayer player = new ServerPlayer(level.getServer(), level, profile, ClientInformation.createDefault());
		Connection transport = new Connection(PacketFlow.SERVERBOUND);
		EmbeddedChannel channel = new EmbeddedChannel(transport);
		player.connection = new ServerGamePacketListenerImpl(level.getServer(), transport, player,
				CommonListenerCookie.createInitial(profile, false)) {
			@Override
			public void send(Packet<?> packet, PacketSendListener listener) {}
		};
		Vec3 start = Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(1, 2, 1)));
		player.moveTo(start.x, start.y, start.z, 0.0F, 0.0F);
		try {
			helper.assertTrue(level.addFreshEntity(player), "Fixture: could not add the player");
			player.setGameMode(GameType.SURVIVAL);
			player.setInvulnerable(true);
			player.setNoGravity(true);
			player.connection.resetPosition();
			test.accept(player);
		}
		finally {
			FROZEN.remove(player);
			player.discard();
			channel.finishAndReleaseAll();
		}
	}
}
