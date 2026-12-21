package rotp.core.client.rendertype;

import java.io.IOException;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.VertexFormat;

import net.minecraft.SharedConstants;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.Bootstrap;
import net.neoforged.fml.loading.LoadingModList;

/**
 * D-P14A-03: under a shader pack the GER field's beam, spiral and rings cast a dark green shadow on the ground (ITRP t88,
 * Complementary). Outside its own passes the Stand queue drew light with the material it stood in for, vanilla's lightning
 * type, and so into the pack's shadow map too. Light now casts no shadow: the shadow pass draws nothing of a glow or of an
 * emissive effect, while a Stand's body and its lit effects keep their shadows.
 */
public final class StandShadowSmokeTest {
	private static final String TYPES = "src/main/java/rotp/core/client/rendertype/ModRenderTypes.java";
	private static final String STAND_RENDERER = "src/main/java/rotp/core/client/entityrender/stand/StandEntityRenderer.java";
	private static final ResourceLocation TEXTURE = ResourceLocation.fromNamespaceAndPath("smoke", "textures/stand.png");
	private static final List<String> FAULTS = new ArrayList<>();

	private StandShadowSmokeTest() {}

	public static void main(String[] args) {
		LoadingModList.of(List.of(), List.of(), List.of(), List.of(), Map.of());
		SharedConstants.tryDetectVersion();
		Bootstrap.bootStrap();
		Path root = Path.of(System.getProperty("rotp.projectDir", "."));
		RenderType none = noShadow();
		lightCastsNone(none);
		bodiesKeepTheirs(none);
		nothingIsDrawn(none);
		drawPaths(root);
		if (!FAULTS.isEmpty()) {
			throw new AssertionError(FAULTS.size() + " faults:\n" + String.join("\n", FAULTS));
		}
		System.out.println("Stand shadow checks passed: light casts no shadow under a pack, Stand bodies and lit effects do");
	}

	private static void lightCastsNone(RenderType none) {
		Map<String, RenderType> light = new LinkedHashMap<>();
		light.put("standGlow (vanilla lightning)", ModRenderTypes.queuedGlow(RenderType.lightning(), true, true));
		light.put("standGlow (a caller's own type)", ModRenderTypes.queuedGlow(RenderType.dragonRays(), false, false));
		light.put("standEmissive", ModRenderTypes.standEmissive(TEXTURE));
		light.put("standEmissive without outline", ModRenderTypes.standEmissive(TEXTURE, false));
		light.put("standEmissiveCull", ModRenderTypes.standEmissiveCull(TEXTURE));
		light.put("standEmissiveNoDepthWrite", ModRenderTypes.standEmissiveNoDepthWrite(TEXTURE));
		light.put("standEmissiveQuads", ModRenderTypes.standEmissiveQuads(TEXTURE));
		for (Map.Entry<String, RenderType> type : light.entrySet()) {
			Object shadow = field(type.getValue(), "shadowMaterial");
			check(none != null && shadow == none, "[light] " + type.getKey() + " must cast no shadow under a pack, but its shadow"
					+ " pass draws " + shadow);
		}
	}

	private static void bodiesKeepTheirs(RenderType none) {
		RenderType entity = RenderType.entityTranslucent(TEXTURE);
		Map<String, RenderType> lit = new LinkedHashMap<>();
		lit.put("standTranslucent", ModRenderTypes.standTranslucent(TEXTURE));
		lit.put("standTranslucent without outline", ModRenderTypes.standTranslucent(TEXTURE, false));
		lit.put("standTranslucentCull", ModRenderTypes.standTranslucentCull(TEXTURE));
		lit.put("a Stand body", ModRenderTypes.asStandBody(ModRenderTypes.standTranslucent(TEXTURE)));
		lit.put("a nearest-surface Stand body", ModRenderTypes.standSurfaceDiagnostic(TEXTURE, true));
		lit.put("a body's glow mask", ModRenderTypes.standSurfaceGlow(TEXTURE, false));
		for (Map.Entry<String, RenderType> type : lit.entrySet()) {
			Object shadow = field(type.getValue(), "shadowMaterial");
			check(shadow == entity, "[body] " + type.getKey() + " must keep its shadow, vanilla's entityTranslucent: " + shadow);
		}
		Object dome = field(ModRenderTypes.standTranslucentNoDepthWrite(TEXTURE), "shadowMaterial");
		check(dome != null && dome != none && String.valueOf(dome).contains("jojo_ripples:entity_translucent_no_depth_write"),
				"[body] a lit dome keeps the shadow pass of vanilla's entityTranslucent without depth write: " + dome);
	}

	/** The shadow pass hands light's mesh to its material; that must free it and draw nothing. Without a GL context any draw throws. */
	private static void nothingIsDrawn(RenderType none) {
		if (none == null) {
			return;
		}
		Object mask = staticField("NO_WRITE");
		check(String.valueOf(mask).equals("write_mask_state[writeColor=false, writeDepth=false]"),
				"[nothing] a renderer that only sets light's shadow state up must write neither colour nor depth: " + mask);
		try (ByteBufferBuilder bytes = new ByteBufferBuilder(256)) {
			BufferBuilder builder = new BufferBuilder(bytes, VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
			for (int corner = 0; corner < 4; corner++) {
				builder.addVertex(corner & 1, corner >> 1, 0.0F).setColor(255, 255, 255, 255);
			}
			MeshData mesh = builder.buildOrThrow();
			try {
				none.draw(mesh);
			}
			catch (RuntimeException drawn) {
				FAULTS.add("[nothing] the shadow pass drew light: " + drawn);
				mesh.close();
				return;
			}
			boolean freed;
			try {
				mesh.vertexBuffer();
				freed = false;
			}
			catch (IllegalStateException expected) {
				freed = true;
			}
			check(freed, "[nothing] light's mesh must be freed in the shadow pass, not kept for a later draw");
		}
	}

	private static void drawPaths(Path root) {
		String types = read(root.resolve(TYPES));
		String renderer = read(root.resolve(STAND_RENDERER));
		if (types == null || renderer == null) {
			return;
		}
		String surface = code(between(types, "private static final class StandSurfaceRenderType", "private void drawFistBatch("));
		String quads = code(between(types, "private static final class StandQuadsRenderType", "private static boolean fistBatchMismatchReported;"));
		String skip = "publicvoiddraw(MeshDatameshData){if(shadowMaterial==NO_SHADOW&&ClientRenderCompatibility.isIrisShadowPass())"
				+ "{meshData.close();return;}";
		check(surface.contains(skip), "[draw] a queued surface of light must draw nothing in the shadow pass (missing: " + skip + ")");
		check(quads.contains(skip), "[draw] a quad mesh of light must draw nothing in the shadow pass (missing: " + skip + ")");
		check(surface.contains(":ClientRenderCompatibility.isIrisShadowPass()?shadowMaterial:fallbackMaterial;material.setupRenderState();")
						&& quads.contains("returnClientRenderCompatibility.isIrisShadowPass()?shadowMaterial:fallbackMaterial;"),
				"[draw] a renderer that sets the state up itself must get the shadow material in the shadow pass");
		String all = code(types);
		check(all.contains("privatestaticfinalRenderTypeNO_SHADOW=newNoShadowRenderType();") && all.contains(
						"NO_WRITE::setupRenderState,NO_WRITE::clearRenderState);}@Overridepublicvoiddraw(MeshDatameshData){meshData.close();}"),
				"[draw] light's shadow material frees its mesh and masks every write");
		check(code(renderer).contains("if(ClientRenderCompatibility.isIrisShadowPass()){returnthis.model.renderType(texture);}"),
				"[body] a nearest-surface Stand body must cast its shadow with its model's own type");
	}

	private static RenderType noShadow() {
		Object none = staticField("NO_SHADOW");
		check(none instanceof RenderType, "[light] the Stand queue has no shadow material for light: " + none);
		return none instanceof RenderType type ? type : null;
	}

	private static Object staticField(String name) {
		try {
			Field field = ModRenderTypes.class.getDeclaredField(name);
			field.setAccessible(true);
			return field.get(null);
		}
		catch (ReflectiveOperationException absent) {
			return null;
		}
	}

	private static Object field(RenderType type, String name) {
		try {
			Field field = type.getClass().getDeclaredField(name);
			field.setAccessible(true);
			return field.get(type);
		}
		catch (ReflectiveOperationException absent) {
			FAULTS.add(type + " is no queued type: no " + name);
			return null;
		}
	}

	private static String between(String text, String from, String to) {
		int start = text.indexOf(from);
		int end = start < 0 ? -1 : text.indexOf(to, start);
		if (end < 0) {
			FAULTS.add("cannot find " + from + " ... " + to);
			return "";
		}
		return text.substring(start, end);
	}

	private static String code(String java) {
		return java.replaceAll("(?s)/\\*.*?\\*/", "").replaceAll("//[^\\n]*", "").replaceAll("\\s+", "");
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
