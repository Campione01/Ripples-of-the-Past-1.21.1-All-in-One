package rotp.core.client.shader;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

/**
 * Every uniform a post program of the core names is read by its shaders. EffectInstance warns for each named uniform the
 * linked program lacks, every time a chain using it loads ("could not find uniform named InSize", R773 PF4): a uniform
 * that no shader reads is dropped by the linker. The vertex shader sobel reads ProjMat and OutSize, and InSize only for
 * its varying oneTexel, so InSize counts as read when the fragment shader reads InSize or oneTexel.
 */
public final class PostProgramUniformsSmokeTest {
	private static final Path PROGRAMS = Path.of("src/main/resources/assets/jojo_ripples/shaders/program");
	private static final Pattern DECLARATION = Pattern.compile("^\\s*(uniform|in|out)\\s.*$", Pattern.MULTILINE);

	private PostProgramUniformsSmokeTest() {}

	public static void run() {
		List<String> unread = new ArrayList<>();
		int programs = 0;
		try (Stream<Path> files = Files.list(PROGRAMS)) {
			for (Path program : files.filter(path -> path.toString().endsWith(".json")).sorted().toList()) {
				JsonObject spec = JsonParser.parseString(Files.readString(program)).getAsJsonObject();
				if (!"sobel".equals(spec.get("vertex").getAsString())) {
					continue;
				}
				programs++;
				String fragment = spec.get("fragment").getAsString();
				String body = DECLARATION.matcher(Files.readString(
						PROGRAMS.resolve(fragment.substring(fragment.indexOf(':') + 1) + ".fsh"))).replaceAll("");
				for (JsonElement element : spec.getAsJsonArray("uniforms")) {
					String name = element.getAsJsonObject().get("name").getAsString();
					boolean read = switch (name) {
						case "ProjMat", "OutSize" -> true;
						case "InSize" -> reads(body, "InSize") || reads(body, "oneTexel");
						default -> reads(body, name);
					};
					if (!read) {
						unread.add(program.getFileName() + ": " + name);
					}
				}
			}
		}
		catch (IOException failure) {
			throw new AssertionError("Could not read the core's post programs", failure);
		}
		check(programs >= 7, "the core's sobel post programs were not found: " + programs);
		check(unread.isEmpty(), "post programs name uniforms their shaders never read: " + unread);
	}

	private static boolean reads(String body, String name) {
		return Pattern.compile("\\b" + name + "\\b").matcher(body).find();
	}

	private static void check(boolean condition, String message) {
		if (!condition) {
			throw new AssertionError(message);
		}
	}
}
