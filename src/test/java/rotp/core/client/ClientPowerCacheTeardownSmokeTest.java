package rotp.core.client;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/** Checks the render-time disconnect guard without initializing a Minecraft client. */
public final class ClientPowerCacheTeardownSmokeTest {
	private ClientPowerCacheTeardownSmokeTest() {}

	public static void main(String[] args) throws IOException {
		Path path = args.length == 0 ? Path.of("src/main/java/rotp/core/client/ClientPowerCache.java") : Path.of(args[0]);
		String source = Files.readString(path);
		String guard = between(source, "private static boolean clearIfDisconnected", "private static void clear()");
		String clear = between(source, "private static void clear()", "@SuppressWarnings");
		check(guard.contains("mc.gameMode != null && mc.level != null && mc.player != null")
						&& guard.indexOf("return false;") < guard.indexOf("clear();")
						&& guard.indexOf("clear();") < guard.indexOf("return true;"),
				"Teardown must clear the cache even if the player and level still exist");
		check(clear.contains("Arrays.fill(powersCache, null)") && clear.contains("Arrays.fill(availableAbilitiesCache, null)"),
				"Both caches must be invalidated");
		checkGuard(between(source, "private static void cache(", "private static boolean clearIfDisconnected"),
				"power.updateAvailableMoves()", "return;");
		checkGuard(between(source, "public static AvailableAbilities getAvailableAbilities(PowerClass<?> powerClass,",
				"public static AvailableAbilities getAvailableAbilities(PowerClass<?> powerClass)"),
				"power.updateAvailableMoves()", "return null;");
		checkGuard(between(source, "public static void recomputeAvailableAbilities()", "public static void refreshPower"),
				"power.recomputeAvailableMoves()", "return;");
		checkGuard(between(source, "public static void refreshPower", "private static Power<?>[] powersCache"),
				"power.updateAvailableMoves()", "return;");
		System.out.println("ClientPowerCache teardown rejects updates with a cleared gameMode");
	}

	private static void checkGuard(String method, String update, String earlyReturn) {
		int guard = method.indexOf("if (clearIfDisconnected(");
		int stop = method.indexOf(earlyReturn, guard);
		check(guard >= 0 && stop > guard && stop < method.indexOf(update), "Missing teardown guard before " + update);
	}

	private static String between(String source, String first, String next) {
		int start = source.indexOf(first);
		int end = source.indexOf(next, start + first.length());
		check(start >= 0 && end > start, "Missing cache entry point: " + first);
		return source.substring(start, end);
	}

	private static void check(boolean condition, String message) {
		if (!condition) {
			throw new AssertionError(message);
		}
	}
}
