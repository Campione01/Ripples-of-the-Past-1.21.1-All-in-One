package rotp.core.gametest;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import rotp.core.core.JojoMod;
import rotp.core.util.sound.SoundDefinitionCoverage;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Every jojo_ripples sound event in the game's registry has a sounds.json entry (the client logs "Missing sound for
 * event" at load for one without; 65 did before R773), every jojo_ripples file an entry names is in the mod, and every
 * event an entry plays is registered. SoundDefinitionCoverageSmokeTest checks the same without the game.
 */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class SoundDefinitionGameTests {
	private SoundDefinitionGameTests() {}

	@GameTest(template = "empty", timeoutTicks = 20)
	public static void everyRegisteredSoundHasADefinition(GameTestHelper helper) {
		List<ResourceLocation> registered = BuiltInRegistries.SOUND_EVENT.keySet().stream()
				.filter(id -> JojoMod.MOD_ID.equals(id.getNamespace())).toList();
		helper.assertTrue(registered.size() > 300, "the core's sound events are registered: " + registered.size());
		ClassLoader loader = JojoMod.class.getClassLoader();
		List<String> problems = SoundDefinitionCoverage.problems(JojoMod.MOD_ID, registered,
				readJson(loader, "assets/" + JojoMod.MOD_ID + "/sounds.json"),
				sound -> loader.getResource("assets/" + sound.getNamespace() + "/sounds/" + sound.getPath() + ".ogg") != null,
				BuiltInRegistries.SOUND_EVENT::containsKey);
		helper.assertTrue(problems.isEmpty(), problems.size() + " sound definition problems: " + problems);
		helper.succeed();
	}

	private static JsonObject readJson(ClassLoader loader, String path) {
		try (InputStream in = loader.getResourceAsStream(path)) {
			if (in == null) {
				throw new GameTestAssertException(path + " is missing");
			}
			return JsonParser.parseString(new String(in.readAllBytes(), StandardCharsets.UTF_8)).getAsJsonObject();
		}
		catch (IOException e) {
			throw new GameTestAssertException("Could not read " + path + ": " + e);
		}
	}
}
