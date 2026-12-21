package rotp.core.client.rendertype;

import java.io.IOException;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

import org.joml.Vector3f;

import com.mojang.blaze3d.platform.Lighting;

/**
 * Effects that give off their own light (fire, the aura mist, the soul clouds) go through the Stand queue unlit, in their
 * vertex colours. Vanilla's entity lighting gives the same to a face whose normal is within 51.8 degrees of up, as most of
 * them write; under a shader pack Iris writes each quad's face normal over the one written, so through the lit stage a
 * flame facing the camera darkened as the camera looked up (live RC-A-34).
 */
public final class StandEmissiveSmokeTest {
	private static final String SHADERS = "src/main/resources/assets/jojo_ripples/shaders/core/";
	private static final List<String> FAULTS = new ArrayList<>();

	private StandEmissiveSmokeTest() {}

	public static void main(String[] args) {
		runChecks();
		System.out.println("Stand emissive material checks passed");
	}

	public static void runChecks() {
		FAULTS.clear();
		Path root = Path.of(System.getProperty("user.dir"));
		verifyVanillaLighting();
		verifyProgram(root);
		verifyRegistration(root);
		verifyMaterials(root);
		verifyDrawPaths(root);
		verifyCallSites(root);
		if (!FAULTS.isEmpty()) {
			throw new AssertionError("Stand emissive material: " + String.join("; ", FAULTS));
		}
	}

	// light.glsl's minecraft_mix_light with the level's two lights (Lighting.setupLevel and setupNetherLevel).
	private static void verifyVanillaLighting() {
		Vector3f light0 = lightDirection("DIFFUSE_LIGHT_0");
		Vector3f light1 = lightDirection("DIFFUSE_LIGHT_1");
		Vector3f netherLight0 = lightDirection("NETHER_DIFFUSE_LIGHT_0");
		Vector3f netherLight1 = lightDirection("NETHER_DIFFUSE_LIGHT_1");
		if (light0 == null || light1 == null || netherLight0 == null || netherLight1 == null) {
			return;
		}
		float darkest = 1.0F;
		for (float tilt = 0.0F; tilt <= 51.5F; tilt += 0.5F) {
			for (int azimuth = 0; azimuth < 360; azimuth += 5) {
				darkest = Math.min(darkest, mixLight(light0, light1, normal(90.0F - tilt, azimuth)));
			}
		}
		check(darkest == 1.0F, "vanilla lights a face whose normal is within 51.5 degrees of up at " + darkest
				+ " of its colour, not all of it: the unlit stage would change how it looks without a pack");
		float past = 1.0F;
		for (int azimuth = 0; azimuth < 360; azimuth += 5) {
			past = Math.min(past, mixLight(light0, light1, normal(90.0F - 52.5F, azimuth)));
		}
		check(past < 1.0F, "52.5 degrees from up should be past the tilt that vanilla lights fully");
		float nether = mixLight(netherLight0, netherLight1, new Vector3f(0.0F, 1.0F, 0.0F));
		check(Math.abs(nether - 0.885F) < 0.002F, "vanilla lights an up face in the Nether at " + nether + ", not 0.885");
		float brightest = 0.0F;
		for (int azimuth = 0; azimuth < 360; azimuth += 5) {
			brightest = Math.max(brightest, mixLight(light0, light1, normal(-25.0F, azimuth)));
		}
		check(brightest < 0.6F, "a face turned to a camera 25 degrees below it is lit at up to " + brightest
				+ "; the dimming the pack's face normals caused should show below 0.6");
	}

	private static void verifyProgram(Path root) {
		String vertex = read(root.resolve(SHADERS + "stand_translucent_unlit.vsh"));
		String program = read(root.resolve(SHADERS + "stand_translucent_unlit.json"));
		String lit = read(root.resolve(SHADERS + "stand_translucent.json"));
		if (vertex == null || program == null || lit == null) {
			return;
		}
		require(vertex, "vertexColor = Color;", "the unlit vertex stage passes the vertex colour on");
		for (String light : List.of("minecraft_mix_light", "light.glsl", "Light0_Direction", "Light1_Direction")) {
			check(!vertex.contains(light), "the unlit vertex stage still lights by the normal: " + light);
		}
		require(vertex, "lightMapColor = texelFetch(Sampler2, UV2 / 16, 0);", "the unlit stage keeps the light map");
		require(vertex, "overlayColor = texelFetch(Sampler1, UV1, 0);", "the unlit stage keeps the overlay");
		require(vertex, "vertexDistance = fog_distance(Position, FogShape);", "the unlit stage keeps the fog");
		require(program, "\"vertex\": \"jojo_ripples:stand_translucent_unlit\"", "the unlit program names its vertex stage");
		require(program, "\"fragment\": \"jojo_ripples:stand_translucent\"",
				"the unlit program shares the queue's fragment stage");
		String expected = lit.replace("\r\n", "\n").lines()
				.filter(line -> !line.contains("\"Light0_Direction\"") && !line.contains("\"Light1_Direction\""))
				.map(line -> line.replace("\"vertex\": \"rendertype_entity_translucent\"",
						"\"vertex\": \"jojo_ripples:stand_translucent_unlit\""))
				.collect(Collectors.joining("\n"));
		check(program.replace("\r\n", "\n").strip().equals(expected.strip()),
				"the unlit program must be the queue's program with its own vertex stage and no light directions");
	}

	private static void verifyRegistration(Path root) {
		String shaders = read(root.resolve("src/main/java/rotp/core/client/shader/ModShaders.java"));
		if (shaders == null) {
			return;
		}
		require(shaders, "public ShaderInstance coreStandTranslucentUnlit;", "ModShaders keeps the unlit program");
		require(compact(shaders), "loadPrivateTargetCoreShader(event,JojoMod.resLoc(\"stand_translucent_unlit\"),"
				+ "DefaultVertexFormat.NEW_ENTITY,shader->instance.coreStandTranslucentUnlit=shader);",
				"the unlit program loads as a private-target core shader in the entity format");
	}

	private static void verifyMaterials(Path root) {
		String types = read(root.resolve("src/main/java/rotp/core/client/rendertype/ModRenderTypes.java"));
		if (types == null) {
			return;
		}
		String all = compact(types);
		require(all, "RENDERTYPE_STAND_TRANSLUCENT_UNLIT_SHADER=newRenderStateShard.ShaderStateShard(()->standProgram(true));",
				"the unlit material's shard asks for the unlit program");
		require(all, "ShaderInstanceprogram=unlit?shaders.coreStandTranslucentUnlit:null;"
				+ "returnprogram!=null?program:shaders.coreStandTranslucent;",
				"the Stand queue's program is the unlit one for an unlit material, the lit one while it is missing");
		String memo = compact(between(types, "STAND_TRANSLUCENT = Util.memoize(", "STAND_OUTLINE = Util.memoize("));
		require(memo, ".setShaderState(renderState.unlit?RENDERTYPE_STAND_TRANSLUCENT_UNLIT_SHADER"
				+ ":RENDERTYPE_STAND_TRANSLUCENT_SHADER)", "an unlit state draws with the unlit shard");
		require(memo, "+(renderState.unlit?\"_unlit\":\"\")", "an unlit material is named apart from the lit one");
		require(memo, "if(renderState.unlit){UNLIT_MATERIALS.add(type);}returntype;",
				"an unlit material is known to the queue's draw");
		require(all, "this(outline,cull,nearestSurface,isolatedOutput,coverageGlow,depthWrite,false,false);",
				"every state made before the unlit field stays lit");
		require(all, "privateStandTranslucentStatewithUnlit(booleanunlit){returnnewStandTranslucentState(outline,cull,"
				+ "nearestSurface,isolatedOutput,coverageGlow,depthWrite,unlit,skinOverlay);}", "withUnlit changes nothing else");
		require(all, "publicstaticRenderTypestandEmissive(ResourceLocationtexture,booleanoutline){"
				+ "returnqueuedStandTranslucent(texture,outline,false,true);}", "standEmissive(texture, outline)");
		require(all, "publicstaticRenderTypestandEmissive(ResourceLocationtexture){returnstandEmissive(texture,true);}",
				"standEmissive(texture) keeps its outline, as standTranslucent(texture) does");
		require(all, "publicstaticRenderTypestandEmissiveCull(ResourceLocationtexture){"
				+ "returnqueuedStandTranslucent(texture,true,true,true);}", "standEmissiveCull(texture)");
		require(all, "publicstaticRenderTypestandEmissiveNoDepthWrite(ResourceLocationtexture){"
				+ "returnqueuedNoDepthWrite(texture,true);}", "standEmissiveNoDepthWrite(texture)");
		require(all, "publicstaticRenderTypestandTranslucentNoDepthWrite(ResourceLocationtexture){"
				+ "returnqueuedNoDepthWrite(texture,false);}", "standTranslucentNoDepthWrite stays lit");
		require(all, "privatestaticRenderTypequeuedStandTranslucent(ResourceLocationtexture,booleanoutline,booleancull){"
				+ "returnqueuedStandTranslucent(texture,outline,cull,false);}", "standTranslucent stays lit");
		for (String[] scope : new String[][] {
				{"private static RenderType queuedStandTranslucent(ResourceLocation texture, boolean outline, boolean cull,"
						+ " boolean unlit) {", "private static Object surfaceGroupKey() {"},
				{"private static RenderType queuedNoDepthWrite(", "private static RenderType queuedStandTranslucent("}}) {
			String queued = compact(between(types, scope[0], scope[1]));
			int states = queued.split("newStandTranslucentState\\(", -1).length - 1;
			int unlit = queued.split("\\.withUnlit\\(unlit\\)", -1).length - 1;
			check(states > 0 && states == unlit, scope[0] + " makes " + states + " states, " + unlit
					+ " of them unlit as asked: the queued, ordinary and fallback materials must all follow it");
		}
	}

	private static void verifyDrawPaths(Path root) {
		String types = read(root.resolve("src/main/java/rotp/core/client/rendertype/ModRenderTypes.java"));
		String framebuffer = read(root.resolve("src/main/java/rotp/core/client/shader/StandTranslucencyFramebuffer.java"));
		if (types == null || framebuffer == null) {
			return;
		}
		String draw = compact(between(types, "public void draw(MeshData meshData) {", "private void drawFistBatch("));
		require(draw, "RenderTypequeued=requiresSurfaceBody?ordinaryMaterial:surfaceMaterial;"
				+ "framebuffer.drawStandSurface(meshData,queued,queueProgram(queued),",
				"a queued surface is drawn with its material's program");
		String fists = compact(between(types, "private void drawFistBatch(", "private static boolean fistBatchMismatchReported;"));
		require(fists, "ShaderInstanceprogram=queueProgram(surfaceMaterial);"
				+ "framebuffer.drawBodySurfaceRanges(meshData,surfaceMaterial,program,",
				"a barrage fist batch is drawn with its material's program");
		require(compact(types), "standProgram(UNLIT_MATERIALS.contains(material));}",
				"an unlit material's program is the unlit one");
		String queue = compact(between(framebuffer, "public void drawBodySurface(", "private void queueBodySurface("));
		require(queue, "drawStandSurface(meshData,surfaceMaterial,ModShaders.getInstance().coreStandTranslucent,",
				"drawBodySurface keeps the lit program for its callers");
		require(queue, "publicvoiddrawStandSurface(MeshDatameshData,RenderTypesurfaceMaterial,ShaderInstanceprogram,"
				+ "doubleviewDepth,intownerId,ObjectgroupKey,intemissionOrder,booleanbodyPass){"
				+ "queueBodySurface(meshData,surfaceMaterial,program,true,", "drawStandSurface queues with its program");
		require(queue, "drawBodySurfaceRanges(meshData,surfaceMaterial,ModShaders.getInstance().coreStandTranslucent,",
				"drawBodySurfaceRanges keeps the lit program for its callers");
		require(queue, "StandSurfaceDraw.captureRanges(meshData,surfaceMaterial,program,",
				"the ranges overload captures with its program");
	}

	private static void verifyCallSites(Path root) {
		String main = "src/main/java/rotp/core/";
		String stand = main + "client/entityrender/stand/";
		String soul = main + "subsystems/soul/client/";
		site(root, stand + "MagiciansRedFlameLayer.java",
				"buffer.getBuffer(ModRenderTypes.standEmissive(InventoryMenu.BLOCK_ATLAS))");
		site(root, main + "impl/stands/magiciansred/client/MRRedBindRenderer.java",
				"? ModRenderTypes.standEmissive(InventoryMenu.BLOCK_ATLAS)");
		site(root, stand + "SilverChariotRapierFlameLayer.java",
				"buffer.getBuffer(ModRenderTypes.standEmissive(InventoryMenu.BLOCK_ATLAS))");
		site(root, main + "impl/stands/silverchariot/client/SCRapierRenderer.java",
				"buffer.getBuffer(ModRenderTypes.standEmissive(InventoryMenu.BLOCK_ATLAS)), alpha);");
		site(root, stand + "StandFireLayer.java",
				"alphaBuffer.getBuffer(ModRenderTypes.standEmissive(TextureAtlas.LOCATION_BLOCKS))");
		site(root, stand + "aura/StandAuraMist.java", "ModRenderTypes.standEmissiveNoDepthWrite(StandAuraMistTexture.id())");
		site(root, soul + "SoulAscensionFx.java", "RenderType clouds = ModRenderTypes.standEmissiveNoDepthWrite(ATLAS);");
		site(root, soul + "SoulDescentFx.java",
				"RenderType clouds = ModRenderTypes.standEmissiveNoDepthWrite(SoulAscensionFx.ATLAS);");
		// The rapier itself is a lit model, not a light.
		String rapier = read(root.resolve(main + "impl/stands/silverchariot/client/SCRapierRenderer.java"));
		if (rapier != null) {
			require(rapier, "? ModRenderTypes.standTranslucentCull(getTextureLocation(entity))", "the rapier's model stays lit");
		}
	}

	private static void site(Path root, String file, String emissive) {
		String source = read(root.resolve(file));
		if (source == null) {
			return;
		}
		String name = file.substring(file.lastIndexOf('/') + 1);
		require(source, emissive, name + " draws its light with the unlit material");
		String plain = source.replace("ModRenderTypes.standTranslucentCull(getTextureLocation(entity))", "");
		check(!plain.contains("ModRenderTypes.standTranslucent"), name + " still draws a light through the lit material");
	}

	private static float mixLight(Vector3f light0, Vector3f light1, Vector3f normal) {
		return Math.min(1.0F, (Math.max(0.0F, light0.dot(normal)) + Math.max(0.0F, light1.dot(normal))) * 0.6F + 0.4F);
	}

	private static Vector3f normal(float elevation, int azimuth) {
		double up = Math.toRadians(elevation);
		double around = Math.toRadians(azimuth);
		return new Vector3f((float) (Math.cos(up) * Math.cos(around)), (float) Math.sin(up),
				(float) (Math.cos(up) * Math.sin(around)));
	}

	private static Vector3f lightDirection(String name) {
		try {
			Field field = Lighting.class.getDeclaredField(name);
			field.setAccessible(true);
			return new Vector3f((Vector3f) field.get(null));
		}
		catch (ReflectiveOperationException | RuntimeException failure) {
			FAULTS.add("cannot read vanilla's light direction " + name + ": " + failure);
			return null;
		}
	}

	private static String compact(String source) {
		return source.replaceAll("\\s+", "");
	}

	private static String between(String source, String start, String end) {
		int from = source.indexOf(start);
		int to = source.indexOf(end, Math.max(0, from));
		if (from < 0 || to <= from) {
			FAULTS.add("missing source scope: " + start);
			return "";
		}
		return source.substring(from, to);
	}

	private static void require(String source, String token, String message) {
		check(source.contains(token), message + " (missing: " + token + ")");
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
