package rotp.core.gametest;

import net.minecraft.gametest.framework.GameTestServer;
import net.minecraft.server.MinecraftServer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.server.ServerStartingEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import rotp.core.core.JojoMod;
import rotp.core.subsystems.uniqueness.CreatureStandRegistry;
import rotp.core.subsystems.uniqueness.CreatureStands;
import rotp.core.subsystems.uniqueness.StandUniqueness;

/**
 * The cells of a game test server stand for worlds of their own, and many of them bring a player or creature with the same
 * Stand. So there no player's Stand is kept from other players, no creature's from anybody, and none from a creature that is
 * given it by name; only what creatures draw leaves out what a player has there too. The scenes of those rules ask for them
 * ({@link #playersCounted}, {@link #counted}). Add-on game test servers load this mod and are covered too.
 */
@EventBusSubscriber(modid = JojoMod.MOD_ID)
public final class GameTestStandUsers {
	private GameTestStandUsers() {}

	// a game test server posts no ServerAboutToStartEvent
	@SubscribeEvent
	public static void onServerStarting(ServerStartingEvent event) {
		if (event.getServer() instanceof GameTestServer) {
			CreatureStands.setCountForTests(false);
			StandUniqueness.setPlayersCountForTests(false);
		}
	}

	@SubscribeEvent
	public static void onServerStopped(ServerStoppedEvent event) {
		if (event.getServer() instanceof GameTestServer) {
			CreatureStands.setCountForTests(true);
			StandUniqueness.setPlayersCountForTests(true);
		}
	}

	/** No two players may share a Stand, as in the game, until this is closed. For a scene in a batch of its own. */
	public static AutoCloseableScope playersCounted() {
		StandUniqueness.setPlayersCountForTests(true);
		return () -> StandUniqueness.setPlayersCountForTests(false);
	}

	/** Creatures count as in the game, from an empty record, and get no player's Stand, until this is closed. For a scene in a batch of its own. */
	public static AutoCloseableScope counted(MinecraftServer server) {
		CreatureStandRegistry before = CreatureStandRegistry.get(server);
		server.overworld().getDataStorage().set(CreatureStandRegistry.FILE_NAME, new CreatureStandRegistry());
		CreatureStands.setCountForTests(true);
		return () -> {
			CreatureStands.setCountForTests(false);
			server.overworld().getDataStorage().set(CreatureStandRegistry.FILE_NAME, before);
		};
	}

	/** Closing it fails with nothing. */
	@FunctionalInterface
	public interface AutoCloseableScope extends AutoCloseable {
		@Override
		void close();
	}
}
