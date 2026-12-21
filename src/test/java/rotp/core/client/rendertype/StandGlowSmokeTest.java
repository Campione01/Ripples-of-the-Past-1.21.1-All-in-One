package rotp.core.client.rendertype;

import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;

import net.minecraft.SharedConstants;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.server.Bootstrap;
import net.neoforged.fml.loading.LoadingModList;

/**
 * D-P13A-04: a glow drawn with vanilla's lightning type (an energy column, a light trail) is drawn by a shader pack's own
 * lightning program, which darkened it (ITRP t88). Under a pack it goes through the Stand queue, unlit and additive;
 * without one it stays the very type it was.
 */
public final class StandGlowSmokeTest {
	private static final String TYPES = "src/main/java/rotp/core/client/rendertype/ModRenderTypes.java";
	private static final String SHADERS = "src/main/resources/assets/jojo_ripples/shaders/core/";
	private static final List<String> FAULTS = new ArrayList<>();

	private StandGlowSmokeTest() {}

	public static void main(String[] args) {
		LoadingModList.of(List.of(), List.of(), List.of(), List.of(), Map.of());
		SharedConstants.tryDetectVersion();
		Bootstrap.bootStrap();
		Path root = Path.of(System.getProperty("rotp.projectDir", "."));
		verifyWithoutPack();
		verifyQueuedType();
		verifyProgram(root);
		verifyBlend(root);
		verifyDrawPath(root);
		if (!FAULTS.isEmpty()) {
			throw new AssertionError("Stand glow material: " + String.join("; ", FAULTS));
		}
		System.out.println("Stand glow material checks passed");
	}

	private static void verifyWithoutPack() {
		check(call("standGlow", new Class<?>[0]) == RenderType.lightning(), "without a pack the glow is vanilla's lightning type");
		RenderType own = RenderType.dragonRays();
		check(call("standGlow", OWN, own, false, false) == own, "without a pack the glow is the caller's own type");
	}

	private static final Class<?>[] OWN = {RenderType.class, boolean.class, boolean.class};

	// The queued type stands in for the type it is made for: same vertices, same culling and depth write, that type for
	// every draw the queue does not take (the shadow pass, a mask capture, a screen).
	private static void verifyQueuedType() {
		RenderType lightning = RenderType.lightning();
		RenderType queued = (RenderType) call("queuedGlow", OWN, lightning, true, true);
		if (queued == null) {
			return;
		}
		check(queued != lightning && queued != call("queuedGlow", OWN, lightning, true, true),
				"every use of a queued glow needs a type of its own");
		check(queued.format() == DefaultVertexFormat.POSITION_COLOR && queued.mode() == lightning.mode()
						&& queued.bufferSize() == lightning.bufferSize() && queued.sortOnUpload() == lightning.sortOnUpload(),
				"a queued glow takes the vertices its own type takes");
		check(field(queued, "fallbackMaterial") == lightning && field(queued, "shadowMaterial") == lightning,
				"a glow the queue does not take is drawn with its own type");
		for (String part : List.of("surfaceMaterial", "ordinaryMaterial")) {
			String material = String.valueOf(field(queued, part));
			for (String state : List.of("cull", "write_mask_state", "depth_test")) {
				check(state(material, state).equals(state(lightning.toString(), state)) && !state(material, state).isEmpty(),
						"the " + part + "'s " + state + " must be vanilla's lightning type's: " + state(material, state));
			}
			check(material.contains("jojo_ripples:stand_glow, ") && material.contains("main_target"),
					"the " + part + " must blend as the glow program needs, in the target the queue binds: " + material);
		}
		RenderType rays = RenderType.dragonRays();
		RenderType open = (RenderType) call("queuedGlow", OWN, rays, false, false);
		String material = String.valueOf(field(open, "surfaceMaterial"));
		check(open.mode() == rays.mode() && open.sortOnUpload() == rays.sortOnUpload()
						&& state(material, "cull").equals("cull[false]")
						&& state(material, "write_mask_state").equals("write_mask_state[writeColor=true, writeDepth=false]"),
				"a glow in triangles, seen from both sides and with no depth keeps all three: " + material);
	}

	private static void verifyProgram(Path root) {
		String program = read(root.resolve(SHADERS + "stand_glow.json"));
		String fragment = read(root.resolve(SHADERS + "stand_glow.fsh"));
		String vanilla = resource("assets/minecraft/shaders/core/rendertype_lightning.json");
		String vanillaFragment = resource("assets/minecraft/shaders/core/rendertype_lightning.fsh");
		if (program == null || fragment == null || vanilla == null || vanillaFragment == null) {
			return;
		}
		check(compact(program).equals(compact(vanilla).replace("\"fragment\":\"rendertype_lightning\"",
						"\"fragment\":\"jojo_ripples:stand_glow\"")),
				"the glow program must be vanilla's lightning program with its own fragment stage: the queue keeps its draws to"
						+ " their box only while vanilla's vertex stage places them");
		String light = "vertexColor * ColorModulator * linear_fog_fade(vertexDistance, FogStart, FogEnd)";
		require(vanillaFragment, "fragColor = " + light + ";", "vanilla's lightning colour");
		require(fragment, "vec4 color = " + light + ";", "the glow starts from vanilla's lightning colour");
		require(fragment, "fragColor = vec4(color.rgb * color.a, 1.0 / 255.0);",
				"the glow's light goes in the colour, over the least coverage the queue composites");
	}

	// The queue's scratch, resolve and composite against the blend vanilla's lightning type draws with, in the queue's 8 bits.
	private static void verifyBlend(Path root) {
		String types = read(root.resolve(TYPES));
		if (types == null) {
			return;
		}
		require(code(types), "JojoMod.MOD_ID+\":stand_glow\",()->{RenderSystem.enableBlend();RenderSystem.blendFuncSeparate("
				+ "GlStateManager.SourceFactor.ONE,GlStateManager.DestFactor.ONE,"
				+ "GlStateManager.SourceFactor.ONE,GlStateManager.DestFactor.ONE);", "the glow adds its light");
		float widest = 0.0F;
		for (int world = 0; world <= 255; world += 15) {
			for (int light = 0; light <= 255; light += 15) {
				for (int alpha = 0; alpha <= 255; alpha += 15) {
					float strength = light / 255.0F * alpha / 255.0F;
					float vanilla = bits(world / 255.0F);
					float scratch = 0.0F;
					float coverage = 0.0F;
					for (int layer = 0; layer < 3; layer++) {
						vanilla = bits(vanilla + strength);
						scratch = bits(scratch + strength);
						coverage = bits(coverage + 1.0F / 255.0F);
					}
					check(coverage > 0.0F, "the queue drops what has no coverage");
					widest = Math.max(widest, Math.abs(vanilla - bits(scratch + world / 255.0F * (1.0F - coverage))));
				}
			}
		}
		check(widest <= 5.0F / 255.0F, "three layers of a queued glow must add the light vanilla's type adds: off by "
				+ widest * 255.0F + " of 255");
	}

	private static float bits(float value) {
		return Math.round(Math.min(1.0F, Math.max(0.0F, value)) * 255.0F) / 255.0F;
	}

	private static void verifyDrawPath(Path root) {
		String types = read(root.resolve(TYPES));
		String shaders = read(root.resolve("src/main/java/rotp/core/client/shader/ModShaders.java"));
		if (types == null || shaders == null) {
			return;
		}
		String all = code(types);
		require(all, "publicstaticRenderTypestandGlow(RenderTypeglow,booleancull,booleandepthWrite){"
				+ "returnClientRenderCompatibility.snapshot().irisShaderPackInUse()&&ModShaders.getInstance().coreStandGlow!=null"
				+ "?queuedGlow(glow,cull,depthWrite):glow;}", "a glow is queued under a pack only, and only with its program loaded");
		require(all, "returnGLOW_MATERIALS.contains(material)?ModShaders.getInstance().coreStandGlow"
				+ ":standProgram(UNLIT_MATERIALS.contains(material));", "the queue draws a glow with the glow program");
		require(all, "GLOW_MATERIALS.add(type);returntype;", "a glow material is known to the queue's draw");
		// A surface, a barrage fist batch and a quad mesh (D-P14A-01).
		check(count(all, "queueProgram(queued)") == 1 && count(all, "queueProgram(surfaceMaterial)") == 2
						&& count(all, "standProgram(") == 3,
				"each of the queue's draws must take the program of its material");
		require(code(shaders), "loadPrivateTargetCoreShader(event,JojoMod.resLoc(\"stand_glow\"),"
				+ "DefaultVertexFormat.POSITION_COLOR,shader->instance.coreStandGlow=shader);",
				"the glow program loads as a private-target core shader in the position and colour format");
	}

	private static String state(String type, String name) {
		Matcher found = Pattern.compile("\\b" + name + "\\[[^]]*]").matcher(type);
		return found.find() ? found.group() : "";
	}

	private static Object call(String name, Class<?>[] parameters, Object... arguments) {
		try {
			Method method = ModRenderTypes.class.getDeclaredMethod(name, parameters);
			method.setAccessible(true);
			return method.invoke(null, arguments);
		}
		catch (InvocationTargetException failure) {
			FAULTS.add(name + " failed: " + failure.getCause());
		}
		catch (ReflectiveOperationException absent) {
			FAULTS.add("ModRenderTypes has no " + name);
		}
		return null;
	}

	private static Object field(RenderType type, String name) {
		try {
			Field field = type.getClass().getDeclaredField(name);
			field.setAccessible(true);
			return field.get(type);
		}
		catch (ReflectiveOperationException absent) {
			FAULTS.add("a queued glow is no Stand surface: no " + name);
			return null;
		}
	}

	private static int count(String text, String token) {
		return text.split(Pattern.quote(token), -1).length - 1;
	}

	private static String code(String java) {
		return compact(java.replaceAll("(?s)/\\*.*?\\*/", "").replaceAll("//[^\\n]*", ""));
	}

	private static String compact(String source) {
		return source.replaceAll("\\s+", "");
	}

	private static void require(String source, String token, String message) {
		check(source.contains(token), message + " (missing: " + token + ")");
	}

	private static String resource(String name) {
		try (InputStream stream = RenderType.class.getClassLoader().getResourceAsStream(name)) {
			if (stream != null) {
				return new String(stream.readAllBytes(), StandardCharsets.UTF_8);
			}
			FAULTS.add("vanilla's " + name + " is not on the class path");
		}
		catch (IOException error) {
			FAULTS.add("cannot read vanilla's " + name + ": " + error);
		}
		return null;
	}

	private static String read(Path path) {
		try {
			return Files.readString(path);
		}
		catch (IOException error) {
			FAULTS.add("cannot read " + path + ": " + error);
			return null;
		}
	}

	private static void check(boolean condition, String message) {
		if (!condition) {
			FAULTS.add(message);
		}
	}
}
