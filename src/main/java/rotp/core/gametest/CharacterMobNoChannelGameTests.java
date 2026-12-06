package rotp.core.gametest;

import java.lang.reflect.Field;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Queue;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

import rotp.core.adventure.npc.PowerUserMobEntity;
import rotp.core.core.JojoMod;
import rotp.core.init.ModEntityTypes;
import rotp.core.subsystems.entity_playerwrapper.ServerPlayerLivingWrapper;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.DisconnectionDetails;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.network.protocol.game.ClientboundSetHealthPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.fml.util.ObfuscationReflectionHelper;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * The player a character mob poses as ticks every tick of the mob and fires the player tick events, so every mod's player
 * tick handler runs on it. It has no connection channel: asked whether a payload may be sent, it says no and does not throw,
 * and what is sent or disconnected over its connection is dropped, not queued for a channel that never comes.
 */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CharacterMobNoChannelGameTests {
	private static final int TICKS = 21;
	private static final CustomPacketPayload.Type<Probe> PROBE_TYPE = new CustomPacketPayload.Type<>(JojoMod.resLoc("no_channel_probe"));

	private CharacterMobNoChannelGameTests() {}

	@GameTest(template = "empty", timeoutTicks = TICKS + 40)
	public static void aPlayerTickHandlerIsToldNoChannelOfACharacterMobsPlayerForTwentyOneTicks(GameTestHelper helper) {
		PowerUserMobEntity mob = character(helper);
		Asked asked = new Asked(wrapper(helper, mob));
		NeoForge.EVENT_BUS.addListener(EventPriority.NORMAL, PlayerTickEvent.Post.class, asked);
		helper.runAfterDelay(TICKS + 2, () -> {
			try {
				helper.assertTrue(asked.ticks >= TICKS, "The player tick events of the character mob's player reached the handler "
						+ asked.ticks + " times in " + (TICKS + 2) + " ticks, " + TICKS + " expected");
				helper.assertTrue(asked.answers.isEmpty(), "A player tick handler asking the character mob's player whether a channel is open got: "
						+ asked.answers);
			}
			finally {
				NeoForge.EVENT_BUS.unregister(asked);
				mob.discard();
			}
			helper.succeed();
		});
	}

	@GameTest(template = "empty", timeoutTicks = TICKS + 40)
	public static void aCharacterMobsPlayerQueuesNothingSentOrDisconnectedOverItsConnection(GameTestHelper helper) {
		PowerUserMobEntity mob = character(helper);
		try {
			ServerPlayer player = wrapper(helper, mob);
			Queue<?> queue = pendingActions(helper, player.connection.getConnection());
			int before = queue.size();
			ClientboundSetHealthPacket packet = new ClientboundSetHealthPacket(20.0F, 20, 5.0F);
			player.connection.send(packet);
			player.connection.send(packet, null);
			player.connection.disconnect(Component.literal("a character mob's player is not disconnected"));
			player.connection.disconnect(new DisconnectionDetails(Component.literal("a character mob's player is not disconnected")));
			helper.assertTrue(queue.size() == before, "What a character mob's player sent or disconnected was queued on its connection: "
					+ before + " -> " + queue.size() + " pending actions");
			helper.runAfterDelay(TICKS + 2, () -> {
				try {
					helper.assertTrue(queue.size() == before, "The ticks of a character mob's player queued actions on its connection: "
							+ before + " -> " + queue.size() + " pending actions");
				}
				finally {
					mob.discard();
				}
				helper.succeed();
			});
		}
		catch (RuntimeException | Error error) {
			mob.discard();
			throw error;
		}
	}

	private static PowerUserMobEntity character(GameTestHelper helper) {
		PowerUserMobEntity mob = helper.spawn(ModEntityTypes.CHARACTER.get(), new Vec3(2.5D, 2.0D, 2.5D));
		mob.setNoAi(true);
		return mob;
	}

	private static ServerPlayer wrapper(GameTestHelper helper, PowerUserMobEntity mob) {
		if (!(mob.asPlayer() instanceof ServerPlayerLivingWrapper player)) {
			mob.discard();
			helper.fail("Setup: the character mob does not pose as a server player: " + mob.asPlayer());
			throw new IllegalStateException();
		}
		return player;
	}

	private static Queue<?> pendingActions(GameTestHelper helper, Connection connection) {
		try {
			Field field = ObfuscationReflectionHelper.findField(Connection.class, "pendingActions");
			return (Queue<?>) field.get(connection);
		}
		catch (ReflectiveOperationException | RuntimeException error) {
			helper.fail("Setup: the pending actions of a connection cannot be read: " + error);
			throw new IllegalStateException(error);
		}
	}

	private record Probe() implements CustomPacketPayload {
		@Override
		public CustomPacketPayload.Type<Probe> type() {
			return PROBE_TYPE;
		}
	}

	private static final class Asked implements Consumer<PlayerTickEvent.Post> {
		private final ServerPlayer player;
		private final Map<String, String> answers = new LinkedHashMap<>();
		private int ticks;

		private Asked(ServerPlayer player) {
			this.player = player;
		}

		@Override
		public void accept(PlayerTickEvent.Post event) {
			if (event.getEntity() != player) {
				return;
			}
			ticks++;
			ask("type", () -> player.connection.hasChannel(PROBE_TYPE));
			ask("id", () -> player.connection.hasChannel(PROBE_TYPE.id()));
			ask("payload", () -> player.connection.hasChannel(new Probe()));
		}

		private void ask(String overload, BooleanSupplier question) {
			try {
				if (question.getAsBoolean()) {
					answers.putIfAbsent(overload, "yes at tick " + ticks);
				}
			}
			catch (Throwable thrown) {
				answers.putIfAbsent(overload, "threw " + thrown + " at tick " + ticks);
			}
		}
	}
}
