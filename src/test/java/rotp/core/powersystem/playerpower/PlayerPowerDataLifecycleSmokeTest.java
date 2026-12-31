package rotp.core.powersystem.playerpower;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;

import rotp.core.powersystem.PowerData;
import com.mojang.datafixers.util.Either;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;

/**
 * What of a PlayerPower's data no server scene can show. Giving, taking, replacing, temporary powers, saves and deaths are
 * played through in SeveralPlayerPowersGameTests, HeldPlayerPowerGameTests and ReversiblePlayerPowerGameTests.
 */
public final class PlayerPowerDataLifecycleSmokeTest {
	private PlayerPowerDataLifecycleSmokeTest() {}

	public static void run() {
		verifyDetachedCloneData();
		verifySuppressionIdentityGuard();
		verifyClientKeepsWhatIsStillHeld();
	}

	private static void verifyDetachedCloneData() {
		ResourceLocation retainedType = id("retained");
		CompoundTag retainedNbt = new CompoundTag();
		retainedNbt.putInt("Value", 37);
		ResourceLocation pendingType = id("pending");
		CompoundTag pendingNbt = new CompoundTag();
		pendingNbt.putInt("Value", 21);

		Map<ResourceLocation, Either<PowerData, CompoundTag>> source =
				new HashMap<>();
		source.put(retainedType, Either.right(retainedNbt));
		source.put(pendingType, Either.right(pendingNbt));

		Map<ResourceLocation, Either<PowerData, CompoundTag>> copy =
				PlayerPower.detachedPowerDataCopy(source, null);
		check(copy != source,
				"PlayerPower clone retained the source data map");
		check(copy.get(retainedType).right()
						.orElseThrow().getInt("Value") == 37,
				"retained NBT was not copied into clone-owned data");
		check(copy.get(pendingType).right()
						.orElseThrow().getInt("Value") == 21,
				"pending retained NBT changed during clone");

		retainedNbt.putInt("Value", 99);
		pendingNbt.putInt("Value", 99);
		check(copy.get(retainedType).right()
						.orElseThrow().getInt("Value") == 37,
				"death or dimension clone shares retained NBT");
		check(copy.get(pendingType).right()
						.orElseThrow().getInt("Value") == 21,
				"death or dimension clone shares pending retained NBT");

		copy.get(pendingType).right()
				.orElseThrow().putInt("Value", 7);
		check(pendingNbt.getInt("Value") == 99,
				"clone-owned retained NBT mutated the source entity");

		String clone = section(playerPower(), "copyPowerDataForClone(", "static Map<ResourceLocation");
		check(clone.contains("return detachedPowerDataCopy("), "PlayerPower clone does not detach its data map");
	}

	private static void verifySuppressionIdentityGuard() {
		RuntimeException failure =
				new IllegalStateException("primary failure");
		PlayerPower.addSuppressedIfDistinct(failure, failure);
		check(failure.getSuppressed().length == 0,
				"same Throwable was self-suppressed");

		RuntimeException secondary =
				new IllegalStateException("secondary failure");
		PlayerPower.addSuppressedIfDistinct(failure, secondary);
		check(failure.getSuppressed().length == 1
						&& failure.getSuppressed()[0] == secondary,
				"distinct rollback failure was not retained");
	}

	private static void verifyClientKeepsWhatIsStillHeld() {
		String tracked = section(playerPower(), "public void applyTrackedHeld(", "public void tick()");
		int gone = tracked.indexOf("if (!next.has(type)) {");
		int removed = tracked.indexOf("powerData.remove(type.getId());", gone);
		int set = tracked.indexOf("setHeld(next);", removed);
		check(gone >= 0 && removed > gone && set > removed && tracked.indexOf("powerData.remove(") == removed,
				"a client drops data of a power that is still held, or keeps that of one that is gone");
	}

	private static String playerPower() {
		return source("src/main/java/rotp/core/powersystem/playerpower/PlayerPower.java");
	}

	private static String section(
			String source, String start, String end) {
		int startIndex = source.indexOf(start);
		int endIndex = source.indexOf(end, startIndex + start.length());
		check(startIndex >= 0 && endIndex > startIndex,
				"PlayerPower source boundary is missing: " + start);
		return source.substring(startIndex, endIndex);
	}

	private static String source(String relative) {
		Path path = Path.of(relative);
		if (!Files.isRegularFile(path)) {
			path = Path.of(System.getProperty("user.dir"))
					.resolve(relative);
		}
		try {
			return Files.readString(path);
		}
		catch (IOException error) {
			throw new AssertionError(
					"failed to read " + path, error);
		}
	}

	private static ResourceLocation id(String path) {
		return ResourceLocation.fromNamespaceAndPath(
				"rotp_test", path);
	}

	private static void check(
			boolean condition, String message) {
		if (!condition) {
			throw new AssertionError(message);
		}
	}

}
