package rotp.core.client.sound;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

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

		String heavyCry = "ModSoundEvents.STAND_PUNCH_HEAVY_CRY.get()";
		List<String> unguarded = new ArrayList<>();
		for (String[] site : new String[][] {
				{ "StandEntityGrabThrowAbility", heavyCry }, { "StandBlockTossAbility", heavyCry },
				{ "StandEntityHeavyPunchChargedAbility", heavyCry }, { "StandEntityHeavyPunchAbility", "getHeavyPunchCrySound()" },
				{ "StandEntityBarrageAbility", "getBarrageCrySound()" } }) {
			if (!asksBeforePlaying(site[0], site[1])) {
				unguarded.add(site[0]);
			}
		}
		check(unguarded.isEmpty(), "these play a Stand cry without asking whether the event has a sample: " + unguarded);
		System.out.println("Empty sound guard smoke test passed");
	}

	/** The ability's cry is played only after hasSample(event, stand) was asked for that same event. */
	private static boolean asksBeforePlaying(String ability, String event) {
		Path root = Path.of(System.getProperty("user.dir"));
		String source = read(root.resolve("src/main/java/rotp/core/impl/stands/_entitybase/" + ability + ".java"))
				.replaceAll("\\s+", "");
		int guard = source.indexOf("ClientsideSoundsHelper.hasSample(" + event + ",stand)");
		int play = source.indexOf("ClientsideSoundsHelper.withStandSkin(" + event + ",stand)");
		return guard >= 0 && play > guard;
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
