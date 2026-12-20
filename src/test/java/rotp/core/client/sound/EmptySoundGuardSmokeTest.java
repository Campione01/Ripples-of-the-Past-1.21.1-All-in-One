package rotp.core.client.sound;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import net.minecraft.client.resources.sounds.Sound;
import net.minecraft.client.sounds.WeighedSoundEvents;
import net.minecraft.resources.ResourceLocation;

/**
 * A sound event whose "sounds" list is empty plays nothing, and handing it to the sound engine only logs a warning:
 * the grab throw's heavy cry asks first whether the event has a sample (ClientsideSoundsHelper.hasSample).
 */
public final class EmptySoundGuardSmokeTest {

	private EmptySoundGuardSmokeTest() {}

	public static void main(String[] args) {
		run();
	}

	public static void run() {
		ResourceLocation id = ResourceLocation.fromNamespaceAndPath("rotp_test", "cry");
		WeighedSoundEvents sounds = new WeighedSoundEvents(id, null);
		check(!ClientsideSoundsHelper.hasSample(sounds), "an event with an empty sounds list has no sample");
		check(!ClientsideSoundsHelper.hasSample((WeighedSoundEvents) null), "an unknown event has no sample");

		sounds.addSound(new Sound(id, random -> 1.0F, random -> 1.0F, 1, Sound.Type.FILE, false, false, 16));
		check(ClientsideSoundsHelper.hasSample(sounds), "an event with a sample has one");

		Path root = Path.of(System.getProperty("user.dir"));
		String grab = read(root.resolve("src/main/java/rotp/core/impl/stands/_entitybase/StandEntityGrabThrowAbility.java"))
				.replaceAll("\\s+", "");
		int guard = grab.indexOf("ClientsideSoundsHelper.hasSample(ModSoundEvents.STAND_PUNCH_HEAVY_CRY.get(),stand)");
		int play = grab.indexOf("ClientsideSoundsHelper.playNonVanillaClassSound(newEntityLingeringSoundInstance("
				+ "ClientsideSoundsHelper.withStandSkin(ModSoundEvents.STAND_PUNCH_HEAVY_CRY.get(),stand)");
		check(guard >= 0 && play > guard, "the grab throw plays its heavy cry only when the event has a sample");
		System.out.println("Empty sound guard smoke test passed");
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
