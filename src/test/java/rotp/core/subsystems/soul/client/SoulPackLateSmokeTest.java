package rotp.core.subsystems.soul.client;

import java.io.IOException;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import org.joml.Matrix4f;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.vertex.MeshData;

import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.client.event.RegisterShadersEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

/**
 * The pixel soul light under a shader pack (R775 live re-check RC-A-21, SOUL-1): a pack swaps the eyes shader for its own
 * entity program and blend, so with a pack in use the light's batches are kept and drawn after the pack's final image
 * (SoulPackLate), still screened, without the GL depth test, by a program of ours that tests them against the scene's
 * depth copies. Without a pack the light is drawn exactly as before. Checked here: the materials, the route over all
 * sixteen states, the listeners, and the late program's sources.
 */
public final class SoulPackLateSmokeTest {
	private static final Path SHADERS = Path.of("src/main/resources/assets/jojo_ripples/shaders/core");
	private static final Path CLIENT = Path.of("src/main/java/rotp/core/subsystems/soul/client");
	private static final String PACK_LATE = "rotp.core.subsystems.soul.client.SoulPackLate";
	// the eyes shader's batches, and the atlas sampled as the light always sampled it (source without whitespace)
	private static final String BUFFER = "DefaultVertexFormat.NEW_ENTITY,VertexFormat.Mode.QUADS,1536,false,false,";
	private static final String TEXTURE = ".setTextureState(newRenderStateShard.TextureStateShard(texture,false,false))";
	private static final List<String> FAULTS = new ArrayList<>();

	private SoulPackLateSmokeTest() {}

	public static void run() throws IOException {
		FAULTS.clear();
		materials();
		route();
		listeners();
		shaders();
		depthToDistance();
		if (!FAULTS.isEmpty()) {
			throw new AssertionError("The soul light under a shader pack: " + String.join("; ", FAULTS));
		}
	}

	public static void main(String[] args) throws IOException {
		run();
		System.out.println("Soul light under a shader pack: materials, route, listeners, late program and depth checked");
	}

	// Read from the source: building a RenderType here would need the game's registries, which a smoke run lacks.
	private static void materials() throws IOException {
		String light = source(CLIENT.resolve("SoulLightRenderType.java"));
		String code = light.replaceAll("\\s+", "");
		check(declaresDraw(), "the light is drawn as a plain composite type; with a pack nothing takes its batches past the"
				+ " pack's eyes shader");
		check(light.contains("if (SoulPackLate.takes()) {\n\t\t\tSoulPackLate.keep(meshData, late);\n\t\t}\n\t\telse {\n"
				+ "\t\t\tdirect.draw(meshData);"),
				"the light's draw does not keep its batch when the late route takes it and draw it directly otherwise");
		check(code.contains("Util.memoize(texture->newSoulLightRenderType(")
				&& code.contains("super(JojoMod.MOD_ID+\":soul_light\",direct.format(),direct.mode(),direct.bufferSize(),"
						+ "direct.affectsCrumbling(),direct.sortOnUpload(),direct::setupRenderState,direct::clearRenderState);"),
				"the light is not one type per atlas that batches, sets up and clears as its direct material");
		// without a pack: the material it always had, shard for shard, and the same screen
		check(code.contains("RenderSystem.blendFuncSeparate(GlStateManager.SourceFactor.ONE,"
				+ "GlStateManager.DestFactor.ONE_MINUS_SRC_COLOR,GlStateManager.SourceFactor.ZERO,GlStateManager.DestFactor.ONE);"),
				"SCREENED_LIGHT no longer screens the light onto the frame");
		String direct = composite(code, "\":soul_light\"");
		check(direct.equals("create(JojoMod.MOD_ID+\":soul_light\"," + BUFFER + "RenderType.CompositeState.builder()"
				+ ".setShaderState(RENDERTYPE_EYES_SHADER)" + TEXTURE + ".setTransparencyState(SCREENED_LIGHT)"
				+ ".setCullState(NO_CULL).setWriteMaskState(COLOR_WRITE).createCompositeState(false))"),
				"without a pack the light is not drawn as it always was: " + direct);

		String late = composite(code, "\":soul_light_late\"");
		check(late.startsWith("create(JojoMod.MOD_ID+\":soul_light_late\"," + BUFFER) && late.contains(TEXTURE),
				"the late light batches or samples otherwise than the light: " + late);
		check(late.contains(".setTransparencyState(SCREENED_LIGHT)") && !late.contains("TRANSLUCENT_TRANSPARENCY"),
				"the late light is not screened onto the frame: " + late);
		check(late.contains(".setDepthTestState(NO_DEPTH_TEST)") && !late.contains("LEQUAL_DEPTH_TEST"),
				"the late light keeps the GL depth test; the frame drawn after a pack's final image has no depth to test"
						+ " against: " + late);
		check(late.contains(".setCullState(NO_CULL)") && late.contains(".setWriteMaskState(COLOR_WRITE)"),
				"the late light is culled or writes depth: " + late);
		check(late.contains(".setShaderState(LATE_PROGRAM)") && !late.contains("RENDERTYPE_EYES_SHADER")
				&& code.contains("LATE_PROGRAM=newRenderStateShard.ShaderStateShard(SoulPackLate::program);"),
				"the late light is not drawn by the late program, or names the eyes shader, which a pack swaps: " + late);
	}

	// the create(...) call naming the type, without whitespace; empty if there is none
	private static String composite(String code, String name) {
		int at = code.indexOf("create(JojoMod.MOD_ID+" + name);
		if (at < 0) {
			return "";
		}
		int depth = 0;
		for (int i = at + "create".length(); i < code.length(); i++) {
			char c = code.charAt(i);
			depth += c == '(' ? 1 : c == ')' ? -1 : 0;
			if (depth == 0) {
				return code.substring(at, i + 1);
			}
		}
		return "";
	}

	private static boolean declaresDraw() {
		try {
			Class<?> light = Class.forName("rotp.core.subsystems.soul.client.SoulLightRenderType", false,
					SoulPackLateSmokeTest.class.getClassLoader());
			light.getDeclaredMethod("draw", MeshData.class);
			return true;
		}
		catch (ReflectiveOperationException none) {
			return false;
		}
	}

	private static void route() {
		Method route = method("route", boolean.class, boolean.class, boolean.class, boolean.class);
		if (route == null) {
			check(false, "SoulPackLate has no route(packInUse, shadowPass, capturePass, programLoaded)");
			return;
		}
		List<String> wrong = new ArrayList<>();
		int late = 0;
		for (int state = 0; state < 16; state++) {
			boolean pack = (state & 8) != 0;
			boolean shadow = (state & 4) != 0;
			boolean capture = (state & 2) != 0;
			boolean loaded = (state & 1) != 0;
			String expected = pack && !shadow && !capture && loaded ? "LATE" : "DIRECT";
			String actual;
			try {
				actual = String.valueOf(route.invoke(null, pack, shadow, capture, loaded));
			}
			catch (ReflectiveOperationException failure) {
				actual = failure.toString();
			}
			late += actual.equals("LATE") ? 1 : 0;
			if (!actual.equals(expected)) {
				wrong.add("pack " + pack + ", shadow pass " + shadow + ", capture pass " + capture + ", program " + loaded
						+ ": " + actual + " (expected " + expected + ")");
			}
		}
		check(wrong.isEmpty() && late == 1, "the light's route is wrong in " + wrong.size() + " of 16 states: " + wrong
				+ "; only a pack in use, outside its shadow pass and the masks' capture pass, with the program built, takes"
				+ " the late route");
	}

	private static void listeners() throws IOException {
		Class<?> packLate = type();
		if (packLate == null) {
			check(false, "no SoulPackLate");
			return;
		}
		EventPriority level = null;
		EventPriority frame = null;
		boolean shaders = false;
		for (Method method : packLate.getDeclaredMethods()) {
			SubscribeEvent subscribe = method.getAnnotation(SubscribeEvent.class);
			if (subscribe == null || method.getParameterCount() != 1) {
				continue;
			}
			Class<?> event = method.getParameterTypes()[0];
			if (event == RenderLevelStageEvent.class) {
				level = subscribe.priority();
			}
			else if (event == RenderFrameEvent.Pre.class) {
				frame = subscribe.priority();
			}
			else if (event == RegisterShadersEvent.class) {
				shaders = true;
			}
		}
		// after SceneDepth's last copy (HIGHEST), before the Stand queue's composite (NORMAL), which lays the clouds over it
		check(level == EventPriority.HIGH, "the late light is drawn at level end at priority " + level + "; HIGH");
		// SceneDepth takes the frame's requests at LOWEST
		check(frame != null && frame != EventPriority.LOWEST, "the late light asks for the scene's depth at frame start at"
				+ " priority " + frame + "; above LOWEST");
		check(shaders, "SoulPackLate does not build its program on RegisterShadersEvent");
		check(!source(Path.of("src/main/java/rotp/core/client/shader/ModShaders.java")).contains("soul_light_late"),
				"ModShaders builds the late light's program; SoulPackLate's own listener does");
	}

	private static void shaders() throws IOException {
		Path json = SHADERS.resolve("soul_light_late.json");
		Path vertex = SHADERS.resolve("soul_light_late.vsh");
		Path fragment = SHADERS.resolve("soul_light_late.fsh");
		if (!Files.exists(json) || !Files.exists(vertex) || !Files.exists(fragment)) {
			check(false, "the late light's program soul_light_late.{json,vsh,fsh} is missing");
			return;
		}
		JsonObject spec = JsonParser.parseString(source(json)).getAsJsonObject();
		check("jojo_ripples:soul_light_late".equals(spec.get("vertex").getAsString())
				&& "jojo_ripples:soul_light_late".equals(spec.get("fragment").getAsString()),
				"soul_light_late.json does not name its own stages: " + spec.get("vertex") + ", " + spec.get("fragment"));
		List<String> samplers = new ArrayList<>();
		for (JsonElement sampler : spec.getAsJsonArray("samplers")) {
			samplers.add(sampler.getAsJsonObject().get("name").getAsString());
		}
		check(samplers.equals(List.of("Sampler0", "SceneDepthSampler", "NearDepthSampler")),
				"soul_light_late.json samples " + samplers + "; the atlas and the two depth copies");
		String vsh = source(vertex);
		String fsh = source(fragment);
		List<String> unread = new ArrayList<>();
		List<String> uniforms = new ArrayList<>();
		for (JsonElement uniform : spec.getAsJsonArray("uniforms")) {
			String name = uniform.getAsJsonObject().get("name").getAsString();
			uniforms.add(name);
			if (!reads(vsh, name) && !reads(fsh, name)) {
				unread.add(name);
			}
		}
		for (String name : samplers) {
			if (!reads(fsh, name)) {
				unread.add(name);
			}
		}
		// a named uniform or sampler the linked program lacks is warned of at every load
		check(unread.isEmpty(), "soul_light_late names uniforms or samplers its stages never read: " + unread);
		check(uniforms.containsAll(List.of("ModelViewMat", "ProjMat", "ColorModulator", "FogStart", "FogEnd", "FogShape",
				"DepthScale")), "soul_light_late.json has the uniforms " + uniforms);
		check(vsh.contains("vertexColor = Color;") && !vsh.contains("minecraft_mix_light") && !vsh.contains("Light0_Direction")
				&& !vsh.contains("light.glsl"), "the late light's vertex stage lights its quads; the eyes stage passes the"
						+ " colour through");
		check(fsh.contains("ivec2 at = ivec2(gl_FragCoord.xy * DepthScale);")
				&& fsh.contains("if (gl_FragCoord.z > texelFetch(SceneDepthSampler, at, 0).r) {\n        return 0.0;")
				&& fsh.contains("if (gl_FragCoord.z <= front) {\n        return 1.0;")
				&& fsh.contains("return ProjMat[3][2] / (front * 2.0 - 1.0 + ProjMat[2][2]) < HAND ? 0.0 : 0.5;")
				&& fsh.contains("const float HAND = 0.8;"),
				"the late light is not hidden behind the opaque scene and the hand and halved behind water or glass");
		check(fsh.contains("if (cover <= 0.0) {\n        discard;")
				&& fsh.contains("fragColor = color * ColorModulator * linear_fog_fade(vertexDistance, FogStart, FogEnd)"
						+ " * cover;"),
				"the late light's output is not the eyes shader's premultiplied light times its cover");
	}

	// the late program's view distance of a window depth, as the fragment stage reads ProjMat (column, row)
	private static void depthToDistance() {
		Matrix4f projection = new Matrix4f().perspective((float) Math.toRadians(70.0), 16.0F / 9.0F, 0.05F, 1024.0F);
		for (float distance : new float[] {0.3F, 0.8F, 5.0F, 120.0F}) {
			float ndc = (projection.m22() * -distance + projection.m32()) / distance;
			float window = ndc * 0.5F + 0.5F;
			float back = projection.m32() / (window * 2.0F - 1.0F + projection.m22());
			check(Math.abs(back - distance) <= distance * 1.0E-3F, "a window depth " + distance + " blocks away reads as "
					+ back + " blocks");
		}
	}

	private static boolean reads(String body, String name) {
		return java.util.regex.Pattern.compile("\\b" + name + "\\b").matcher(body.replaceAll("(?m)^\\s*uniform\\s.*$", ""))
				.find();
	}

	private static Class<?> type() {
		try {
			return Class.forName(PACK_LATE);
		}
		catch (ClassNotFoundException missing) {
			return null;
		}
	}

	private static Method method(String name, Class<?>... parameters) {
		Class<?> packLate = type();
		if (packLate == null) {
			return null;
		}
		try {
			Method method = packLate.getDeclaredMethod(name, parameters);
			method.setAccessible(true);
			return method;
		}
		catch (NoSuchMethodException missing) {
			return null;
		}
	}

	private static String source(Path file) throws IOException {
		return Files.readString(file, StandardCharsets.UTF_8).replace("\r\n", "\n");
	}

	private static void check(boolean condition, String fault) {
		if (!condition) {
			FAULTS.add(fault);
		}
	}
}
