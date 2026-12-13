package rotp.core.client.interplay;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;

import rotp.core.api.client.interplay.InterplayCueLooks;
import rotp.core.api.interplay.Element;
import rotp.core.client.entityrender.stand.RapierFireChecks;
import rotp.core.core.JojoMod;

import net.minecraft.SharedConstants;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.Bootstrap;
import net.neoforged.fml.loading.LoadingModList;

/**
 * The visible side of interplay (cohesion review A.5): every element's cue has its own particles and sound, a cue whose
 * rule names an element plays that element and an add-on can name its own, the first time brings a plain short notice in
 * the three languages, and Silver Chariot's burning rapier (RapierFireChecks) catches fire, burns and goes out as one
 * event per change, with real flames where they can be drawn and the sprites under a shader pack.
 */
public final class InterplayFxSmokeTest {
	private static final List<String> LANGUAGES = List.of("en_us", "zh_cn", "zh_tw");
	private static final Pattern DIGITS = Pattern.compile("[0-9０-９]");
	private static int checks;

	private InterplayFxSmokeTest() {}

	public static void main(String[] args) throws IOException {
		LoadingModList.of(List.of(), List.of(), List.of(), List.of(), Map.of());
		SharedConstants.tryDetectVersion();
		Bootstrap.bootStrap();
		Path root = Path.of(System.getProperty("rotp.projectDir", "."));
		verifyLooks(root);
		verifyLookChoice();
		verifyNotice();
		verifyPlacement();
		verifyTexts(root);
		verifySounds(root);
		verifyShader(root);
		verifyWiring(root);
		int rapier = RapierFireChecks.runChecks(root);
		System.out.println("Interplay FX checks passed: " + checks + " cue checks, " + rapier + " rapier checks");
	}

	private static void verifyLooks(Path root) throws IOException {
		Set<CueLook> distinct = new HashSet<>();
		for (Element element : Element.values()) {
			CueLook look = CueLook.of(element);
			check(look != null, "every element has a look: " + element);
			distinct.add(look);
			checkLook(root, look);
		}
		check(distinct.size() == Element.values().length, "each element looks and sounds its own way");
		check(CueLook.of(null) == CueLook.CONTACT, "a cue with no element plays the plain contact look");
		check(!distinct.contains(CueLook.CONTACT) && !distinct.contains(CueLook.STEAM), "contact and steam are no element's look");
		checkLook(root, CueLook.CONTACT);
		checkLook(root, CueLook.STEAM);
		check(CueLook.of(Element.FIRE) == CueLook.FIRE && CueLook.of(Element.WATER) == CueLook.WATER
				&& CueLook.of(Element.HAMON) == CueLook.HAMON, "the elements map to their own looks");
	}

	private static void checkLook(Path root, CueLook look) throws IOException {
		check(!look.bursts().isEmpty(), look.name() + " shows particles");
		int total = 0;
		for (CueLook.Burst burst : look.bursts()) {
			total += burst.count();
			check(burst.count() > 0 && burst.count() <= 24, look.name() + " keeps each burst small: " + burst.count());
			check(burst.spread() > 0.0F && burst.speed() >= 0.0F, look.name() + " spreads its particles");
			if (burst.particle().getNamespace().equals("minecraft")) {
				check(BuiltInRegistries.PARTICLE_TYPE.get(burst.particle()) instanceof SimpleParticleType,
						look.name() + " plays a simple vanilla particle: " + burst.particle());
			}
			else {
				check(burst.particle().getNamespace().equals(JojoMod.MOD_ID) && Files.readString(
						root.resolve("src/main/java/rotp/core/init/ModParticles.java")).contains(
						"PARTICLES.register(\"" + burst.particle().getPath() + "\", () -> new SimpleParticleType("),
						look.name() + " plays a simple core particle: " + burst.particle());
			}
		}
		check(total <= 32, look.name() + " is a small burst, not a cloud: " + total);
		if (look.sound().getNamespace().equals("minecraft")) {
			check(BuiltInRegistries.SOUND_EVENT.containsKey(look.sound()), look.name() + " plays a vanilla sound: " + look.sound());
		}
		else {
			JsonObject sounds = json(root.resolve("src/main/resources/assets/jojo_ripples/sounds.json"));
			check(sounds.has(look.sound().getPath()), look.name() + " plays a core sound: " + look.sound());
		}
		check(look.volume() > 0.0F && look.volume() <= 1.0F && look.pitch() >= 0.5F && look.pitch() <= 2.0F,
				look.name() + " plays at a sane volume and pitch");
	}

	private static void verifyLookChoice() {
		check(InterplayCueLooks.elementOf(JojoMod.resLoc("rapier_hit")) == Element.FIRE,
				"a cue for a registered rule plays the rule's element");
		check(InterplayCueLooks.elementOf(JojoMod.resLoc("barrage_creeper_daze")) == null,
				"a rule with no element plays the contact look");
		ResourceLocation unknown = ResourceLocation.fromNamespaceAndPath("rotp_test", "unknown_cue");
		check(InterplayCueLooks.elementOf(unknown) == null, "an unknown cue plays the contact look");
		ResourceLocation spin = ResourceLocation.fromNamespaceAndPath("rotp_test", "spin_cue");
		InterplayCueLooks.register(spin, Element.SPIN);
		check(InterplayCueLooks.elementOf(spin) == Element.SPIN, "an add-on names its own cue's element");
		InterplayCueLooks.register(spin, null);
		check(InterplayCueLooks.elementOf(spin) == null, "and may name none, for the contact look");
		ResourceLocation rule = JojoMod.resLoc("fire_stand_furnace");
		InterplayCueLooks.register(rule, Element.EXPLOSION);
		check(InterplayCueLooks.elementOf(rule) == Element.EXPLOSION, "a named look wins over the rule's element");
	}

	private static void verifyNotice() {
		ResourceLocation rule = JojoMod.resLoc("flame_rapier");
		Component own = InterplayCueRenderer.notice(rule, key -> true);
		check(key(own).equals(InterplayCueRenderer.NOTICE) && key(argument(own)).equals("interplay.jojo_ripples.flame_rapier.notice"),
				"a rule with its own notice shows it after \"Interplay:\"");
		Component named = InterplayCueRenderer.notice(rule, key -> key.endsWith(".name"));
		check(key(named).equals(InterplayCueRenderer.NOTICE) && key(argument(named)).equals("interplay.jojo_ripples.flame_rapier.name"),
				"a rule with only a name shows its name");
		Component found = InterplayCueRenderer.notice(rule, key -> false);
		check(key(found).equals(InterplayCueRenderer.FOUND), "a rule with neither still tells that an interplay was found");
	}

	private static String key(Object component) {
		return component instanceof Component text && text.getContents() instanceof TranslatableContents contents
				? contents.getKey() : "";
	}

	private static Object argument(Component component) {
		Object[] args = ((TranslatableContents) component.getContents()).getArgs();
		return args.length == 1 ? args[0] : null;
	}

	private static void verifyPlacement() {
		double[] out = new double[6];
		CueLook.Burst out1 = new CueLook.Burst(ResourceLocation.withDefaultNamespace("crit"), 1, 0.5F, 0.2F, CueLook.Motion.OUT);
		for (int i = 0; i < 50; i++) {
			float a = i / 50.0F;
			float b = (i * 7 % 50) / 50.0F;
			InterplayCueRenderer.place(out1, 0.6F, 1.8F, a, b, 0.5F, out);
			double dx = out[0];
			double dy = out[1] - 0.9;
			double dz = out[2];
			check(dx * out[3] + dy * out[4] + dz * out[5] >= -1.0E-9, "an outward burst moves away from the subject's middle");
			check(Math.sqrt(dx * dx + dy * dy + dz * dz) <= 0.5 + 1.0E-9, "and starts within its spread");
		}
		CueLook.Burst ring = new CueLook.Burst(ResourceLocation.withDefaultNamespace("crit"), 1, 0.6F, 0.12F, CueLook.Motion.RING);
		for (int i = 0; i < 20; i++) {
			InterplayCueRenderer.place(ring, 0.6F, 1.8F, i / 20.0F, 0.5F, 0.5F, out);
			check(Math.abs(out[0] * out[3] + out[2] * out[5]) < 1.0E-9 && out[4] == 0.0,
					"a ring slides round the subject, level");
			check(Math.abs(Math.hypot(out[0], out[2]) - 0.6) < 1.0E-6, "on a circle of its spread");
		}
		CueLook.Burst up = new CueLook.Burst(ResourceLocation.withDefaultNamespace("smoke"), 1, 0.4F, 0.05F, CueLook.Motion.UP);
		InterplayCueRenderer.place(up, 0.6F, 1.8F, 0.3F, 0.7F, 0.9F, out);
		check(out[4] > 0.0 && out[1] >= 0.0 && out[1] <= 1.8, "a rising burst starts on the subject and moves up");
		CueLook.Burst fall = new CueLook.Burst(ResourceLocation.withDefaultNamespace("falling_water"), 1, 0.5F, 0.0F,
				CueLook.Motion.FALL);
		InterplayCueRenderer.place(fall, 0.6F, 1.8F, 0.3F, 0.7F, 0.9F, out);
		check(out[1] > 1.8 && out[4] <= 0.0, "a falling burst starts above the subject");
		InterplayCueRenderer.place(out1, 3.0F, 3.0F, 0.0F, 1.0F, 1.0F, out);
		check(Math.abs(out[1] - 1.5 - 1.5) < 1.0E-9, "a wide subject spreads its burst wider: " + out[1]);
	}

	private static void verifyTexts(Path root) throws IOException {
		List<String> keys = List.of(InterplayCueRenderer.NOTICE, InterplayCueRenderer.FOUND,
				JojoMod.resLoc("flame_rapier").toLanguageKey("interplay", "notice"),
				JojoMod.resLoc("rapier_extinguish").toLanguageKey("interplay", "notice"),
				"jojo_ripples.subtitle.silver_chariot_rapier_ignite", "jojo_ripples.subtitle.silver_chariot_rapier_hiss");
		for (String language : LANGUAGES) {
			JsonObject lang = json(root.resolve("src/main/resources/assets/jojo_ripples/lang/" + language + ".json"));
			for (String key : keys) {
				check(lang.has(key), language + " has " + key);
				String text = lang.get(key).getAsString();
				check(!text.isBlank() && text.length() <= (language.equals("en_us") ? 48 : 20),
						language + " keeps " + key + " short: " + text);
				check(text.indexOf(';') < 0 && text.indexOf('；') < 0 && !DIGITS.matcher(text).find(),
						language + " keeps " + key + " plain, no semicolon or digit: " + text);
			}
			String notice = lang.get(InterplayCueRenderer.NOTICE).getAsString();
			check(notice.indexOf("%s") == notice.lastIndexOf("%s") && notice.contains("%s"),
					language + " puts the rule's notice into the interplay line once");
		}
	}

	private static void verifySounds(Path root) throws IOException {
		JsonObject sounds = json(root.resolve("src/main/resources/assets/jojo_ripples/sounds.json"));
		for (String event : List.of("silver_chariot_rapier_ignite", "silver_chariot_rapier_hiss")) {
			check(sounds.has(event), "sounds.json plays " + event);
			JsonObject entry = sounds.getAsJsonObject(event);
			String subtitle = entry.get("subtitle").getAsString();
			for (String language : LANGUAGES) {
				check(json(root.resolve("src/main/resources/assets/jojo_ripples/lang/" + language + ".json")).has(subtitle),
						event + " has its subtitle in " + language);
			}
			JsonArray files = entry.getAsJsonArray("sounds");
			check(files.size() > 0, event + " names a sound");
			for (JsonElement file : files) {
				String name = file.isJsonObject() ? file.getAsJsonObject().get("name").getAsString() : file.getAsString();
				check(name.startsWith("minecraft:") && name.indexOf('/') > 0, event + " plays a Minecraft sound file: " + name);
			}
		}
		String fire = Files.readString(root.resolve("src/main/java/rotp/core/client/entityrender/stand/RapierFire.java"));
		check(fire.contains("JojoMod.resLoc(\"silver_chariot_rapier_ignite\")") && fire.contains("JojoMod.resLoc(\"silver_chariot_rapier_hiss\")"),
				"the blade plays the sounds sounds.json defines");
	}

	private static void verifyShader(Path root) throws IOException {
		Path core = root.resolve("src/main/resources/assets/jojo_ripples/shaders/core");
		JsonObject program = json(core.resolve("rapier_flame.json"));
		check(program.get("vertex").getAsString().equals("jojo_ripples:rapier_flame")
				&& program.get("fragment").getAsString().equals("jojo_ripples:rapier_flame"), "the flame program names its stages");
		check(program.getAsJsonArray("samplers").isEmpty(), "the flames need no texture");
		Set<String> declared = new HashSet<>();
		for (JsonElement uniform : program.getAsJsonArray("uniforms")) {
			declared.add(uniform.getAsJsonObject().get("name").getAsString());
		}
		String vertex = Files.readString(core.resolve("rapier_flame.vsh"));
		String fragment = Files.readString(core.resolve("rapier_flame.fsh"));
		Matcher uniforms = Pattern.compile("uniform\\s+\\w+\\s+(\\w+)\\s*;").matcher(vertex + fragment);
		int used = 0;
		while (uniforms.find()) {
			used++;
			check(declared.contains(uniforms.group(1)), "the program declares the uniform " + uniforms.group(1));
		}
		check(used >= 7 && declared.contains("GameTime"), "the flames move with the game's time");
		Matcher inputs = Pattern.compile("(?m)^in\\s+\\w+\\s+(\\w+)\\s*;").matcher(vertex);
		List<String> format = DefaultVertexFormat.POSITION_TEX_COLOR.getElementAttributeNames();
		int read = 0;
		while (inputs.find()) {
			read++;
			check(format.contains(inputs.group(1)), "the vertex stage reads the flame mesh's own attribute " + inputs.group(1));
		}
		check(read == format.size(), "the vertex stage reads all of the flame mesh");
		String flames = Files.readString(root.resolve("src/main/java/rotp/core/client/entityrender/stand/RapierFlames.java"));
		check(count(flames, "DefaultVertexFormat.POSITION_TEX_COLOR") == 4 && !flames.contains("DefaultVertexFormat.NEW_ENTITY"),
				"the shader, the meshes and the render types share one format");
	}

	private static void verifyWiring(Path root) throws IOException {
		String renderer = Files.readString(root.resolve("src/main/java/rotp/core/client/interplay/InterplayCueRenderer.java"));
		check(renderer.contains("@SubscribeEvent\n\tpublic static void onCue(InterplayCue event) {"),
				"the client plays every cue it is sent");
		check(renderer.contains("if (cue.firstTime()) {\n\t\t\tBottomLeftNotifications.add("),
				"the notice shows only the first time, in the bottom-left notices");
		check(renderer.indexOf("RapierFire.onCue(") < renderer.indexOf("show(level, CueLook.of("),
				"the rapier's cues play as the blade, the rest as their element");

		String flames = Files.readString(root.resolve("src/main/java/rotp/core/client/entityrender/stand/RapierFlames.java"));
		String sky = section(flames, "if (stage == RenderLevelStageEvent.Stage.AFTER_SKY) {", "}");
		check(sky.contains("blades = 0;") && sky.contains("levelPass = true;"),
				"each frame starts with no blades, in the world pass");
		String particles = section(flames, "else if (stage == RenderLevelStageEvent.Stage.AFTER_PARTICLES) {", "\n\t\t}\n\t}");
		check(particles.contains("levelPass = false;") && particles.contains("draw(event.getCamera());")
				&& particles.contains("finally {\n\t\t\t\tblades = 0;"),
				"the blades are drawn with the particles and then let go, even if drawing fails");
		check(flames.contains("public static void onRegisterShaders(RegisterShadersEvent event) {\n\t\t\tshader = null;"),
				"a reload drops the old shader before the new one loads");

		String layer = Files.readString(root.resolve("src/main/java/rotp/core/client/entityrender/stand/SilverChariotRapierFlameLayer.java"));
		check(layer.contains("boolean realistic = !RapierFire.shaderPack() && RapierFlames.loaded();"),
				"under a shader pack, or without the shader, the blade keeps the fire sprites");
		check(layer.contains("else if (!capture) {"), "mask captures and shadow passes draw no real flames");
		check(layer.contains("sprites = !inWorld || !RapierFlames.add("),
				"a blade drawn outside the world pass, or past a full frame, keeps the sprites");
		check(layer.contains("if (itself) {\n\t\t\temit(entity, poseStack, inWorld, sprites);"),
				"smoke and bursts come from the Stand itself, not its afterimages");
		check(layer.contains("boolean itself = !capture && (standRenderer == null || !standRenderer.rendersAfterimage());"),
				"an afterimage, a mask capture or a shadow pass is not the Stand itself");
		String stand = Files.readString(root.resolve("src/main/java/rotp/core/client/entityrender/stand/StandEntityRenderer.java"));
		check(stand.contains("boolean rendersAfterimage() {\n\t\treturn surfaceDiagnosticAfterimageDepth > 0;"),
				"the renderer tells an afterimage from the Stand");
		check(layer.contains("RapierFire.strength(entity, renderState.silverChariotRapierOnFire, partialTick)"),
				"the flames grow, die down and go out with the blade's fire");
	}

	private static String section(String text, String start, String end) {
		int from = text.indexOf(start);
		check(from >= 0, "found: " + start);
		int to = text.indexOf(end, from + start.length());
		return text.substring(from, to < 0 ? text.length() : to);
	}

	private static int count(String text, String part) {
		int count = 0;
		for (int at = text.indexOf(part); at >= 0; at = text.indexOf(part, at + 1)) {
			count++;
		}
		return count;
	}

	private static JsonObject json(Path file) throws IOException {
		return JsonParser.parseString(Files.readString(file)).getAsJsonObject();
	}

	private static void check(boolean condition, String message) {
		checks++;
		if (!condition) {
			throw new AssertionError(message);
		}
	}
}
