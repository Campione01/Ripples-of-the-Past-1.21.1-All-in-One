package rotp.core.subsystems.entity_puppetcontrol.client;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * A stop that holds the local player stops his client tick (ClientLevelTimeStopTickMixin), so his keys are no longer read
 * (LocalPlayer.aiStep) and the entity he controls, which the stop leaves moving, would get no input. The controller reads
 * them in his place, as the tick would: only while the stop holds him and not what he controls.
 */
public final class ClientEntityControllerHeldPlayerInputSmokeTest {
	private ClientEntityControllerHeldPlayerInputSmokeTest() {}

	public static void run() {
		String controller = read(Path.of(System.getProperty("user.dir")).resolve(
				"src/main/java/rotp/core/subsystems/entity_puppetcontrol/client/ClientEntityController.java"));
		String tick = body(controller, "void clientTickPre(");
		int read = tick.indexOf("tickInputOfPlayerHeldInTime(");
		check(read >= 0 && read > tick.indexOf("instance.tickPre()") && tick.indexOf("instance.tickPre()") >= 0,
				"the controller does not read a held player's keys right after its own tick");
		String reading = body(controller, "void tickInputOfPlayerHeldInTime(");
		for (String token : new String[] {
			"!TimeStopState.shouldFreezeClientEntity(player)",
			"TimeStopState.shouldFreezeClientEntity(controller.entity)",
			"player.input.tick(player.isMovingSlowly(), (float) player.getAttributeValue(Attributes.SNEAKING_SPEED))",
			"ClientHooks.onMovementInputUpdate(player, player.input)"
		}) {
			check(reading.contains(token), "the held player's key read is missing: " + token);
		}
		check(reading.indexOf("player.input.tick(") < reading.indexOf("ClientHooks.onMovementInputUpdate("),
				"the held player's keys are handed to the event before they are read");
		check(reading.indexOf("return;") >= 0 && reading.indexOf("return;") < reading.indexOf("player.input.tick("),
				"the key read is not guarded by the stop that holds the player");

		RestSign rest = new RestSign();
		rest.show(2);
		rest.tick(true);
		rest.show(4);
		rest.tick(true);
		check(rest.readyShare() == 0.0F, "the steered body's attack recovered while paused");
		rest.tick(false);
		check(rest.readyShare() == 0.25F, "the rest received during the pause did not resume one tick at a time");
	}

	private static String body(String source, String signature) {
		int at = source.indexOf(signature);
		check(at >= 0, "missing " + signature);
		int open = source.indexOf('{', at);
		int depth = 0;
		for (int index = open; index < source.length(); index++) {
			char c = source.charAt(index);
			if (c == '{') {
				depth++;
			}
			else if (c == '}' && --depth == 0) {
				return source.substring(open, index + 1);
			}
		}
		throw new AssertionError("unterminated " + signature);
	}

	private static String read(Path path) {
		try {
			return Files.readString(path);
		}
		catch (IOException error) {
			throw new AssertionError("failed to read " + path, error);
		}
	}

	private static void check(boolean condition, String message) {
		if (!condition) {
			throw new AssertionError(message);
		}
	}
}
