package rotp.core.gametest;

import net.minecraft.client.server.IntegratedServer;
import net.minecraft.gametest.framework.GameTestServer;
import net.minecraft.server.dedicated.DedicatedServer;

public final class GameTestChunkMarginSmokeTest {
	private GameTestChunkMarginSmokeTest() {}

	public static void main(String[] args) {
		if (GameTestChunkMargin.supports(DedicatedServer.class) || GameTestChunkMargin.supports(IntegratedServer.class)) {
			throw new AssertionError("Ordinary servers must not enable fixture tickets");
		}
		if (!GameTestChunkMargin.supports(GameTestServer.class)) {
			throw new AssertionError("The GameTest server must enable fixture tickets");
		}
		System.out.println("GameTest chunk margins are inert on dedicated and integrated servers.");
	}
}
