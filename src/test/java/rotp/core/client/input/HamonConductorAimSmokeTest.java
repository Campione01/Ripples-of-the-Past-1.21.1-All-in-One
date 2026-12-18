package rotp.core.client.input;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * The client's Hamon aim with no game to run it in: a block aim goes to the conductor redirects too, as a conductor
 * lying over the ground is aimed at with the ground right behind it. HamonConductorBlockAimGameTests runs the redirect.
 */
public final class HamonConductorAimSmokeTest {
	private HamonConductorAimSmokeTest() {}

	public static void run() {
		String aim = read("client/input/ClientsideAim.java").replaceAll("\\s+", "");
		check(aim.contains("elseif(cameraEntityAimTarget.getType()!=ActionTarget.TargetType.ENTITY"
				+ "&&PlayerPower.getPowerData(mc.player,ModPlayerPowers.HAMON).isPresent()){"
				+ "playerAim.setTarget(HamonTargetRedirects.aim(mc.player,cameraEntityAimTarget));}"),
				"the client's Hamon aim at a block never reaches a conductor in front of it");
	}

	private static String read(String path) {
		Path file = Path.of(System.getProperty("user.dir")).resolve("src/main/java/rotp/core").resolve(path);
		try {
			return Files.readString(file);
		}
		catch (IOException error) {
			throw new AssertionError("failed to read " + file, error);
		}
	}

	private static void check(boolean condition, String message) {
		if (!condition) {
			throw new AssertionError(message);
		}
	}
}
