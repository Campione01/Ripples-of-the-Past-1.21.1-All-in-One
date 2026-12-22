package rotp.core.client.shader;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.lang.reflect.Field;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.SequencedMap;

import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexFormatElement;

import it.unimi.dsi.fastutil.objects.Object2ObjectSortedMaps;
import net.minecraft.SharedConstants;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.Bootstrap;
import net.neoforged.bus.api.BusBuilder;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.loading.LoadingModList;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import rotp.core.client.rendertype.ModRenderTypes;

/**
 * D-P14A-01: a virus cloud of a thousand particles took a thousand uploads and a thousand scratch passes of the Stand queue,
 * and the frame rate with them. The particles of a texture now share one mesh and a handful of passes, and keep their
 * vertices, their order and their place among the Stands.
 */
public final class StandCrowdSurfacesSmokeTest {
	private static final int PARTICLES = 1000;
	private static final ResourceLocation TEXTURE = ResourceLocation.fromNamespaceAndPath("jojo_ripples", "textures/test/virus.png");
	private static final ResourceLocation OTHER = ResourceLocation.fromNamespaceAndPath("jojo_ripples", "textures/test/other.png");
	private static final Quaternionf VIEW = new Quaternionf().rotationXYZ(0.35F, 1.2F, 0.0F);
	private static final Matrix4f MODEL_VIEW = new Matrix4f().rotation(VIEW);
	private static final List<String> FAULTS = new ArrayList<>();

	private StandCrowdSurfacesSmokeTest() {}

	public static void main(String[] args) throws ReflectiveOperationException {
		LoadingModList.of(List.of(), List.of(), List.of(), List.of(), Map.of());
		SharedConstants.tryDetectVersion();
		Bootstrap.bootStrap();
		verifyParticleCloud();
		verifyLevelBatch();
		verifyLevelFrames();
		verifyCrowd();
		verifyTypes();
		verifySources(Path.of(System.getProperty("rotp.projectDir", ".")));
		if (!FAULTS.isEmpty()) {
			throw new AssertionError(FAULTS.size() + " faults: " + String.join("; ", FAULTS));
		}
		System.out.println("Stand crowd surface checks passed");
	}

	// ---- a cloud of particles ----

	private static void verifyParticleCloud() {
		List<Vector3f> centres = cloud(new Random(14), PARTICLES);

		// As the particle drew itself: a type of its own, ended at once.
		CountingSource each = new CountingSource(Object2ObjectSortedMaps.emptyMap());
		for (Vector3f centre : centres) {
			RenderType type = ModRenderTypes.standEmissiveCull(TEXTURE);
			billboard(each.getBuffer(type), centre);
			each.endBatch(type);
		}
		check(each.meshes.size() == PARTICLES, "the earlier drawing flushed once per particle: " + each.meshes.size());

		CountingSource together = new CountingSource(Object2ObjectSortedMaps.emptyMap());
		for (Vector3f centre : centres) {
			billboard(together.getBuffer(ModRenderTypes.standEmissiveQuads(TEXTURE)), centre);
		}
		together.endBatch();
		check(together.meshes.size() == 1, PARTICLES + " particles must be flushed once, not " + together.meshes.size() + " times");
		check(Arrays.equals(together.vertices(), each.vertices()), "a particle's vertices must not change");

		// The order the queue drew the thousand surfaces in, which is the order it must keep.
		List<List<Fake>> before = new ArrayList<>();
		for (int i = 0; i < each.meshes.size(); i++) {
			before.add(List.of(new Fake("p" + i, new Object(), each.meshes.get(i).sorted().depths()[0])));
		}
		List<List<Fake>> earlierPasses = SurfacePasses.plan(sorted(before));
		check(earlierPasses.size() == PARTICLES, "the earlier drawing took a pass per particle: " + earlierPasses.size());

		List<List<Fake>> now = new ArrayList<>();
		for (Mesh mesh : together.meshes) {
			now.add(List.of(mesh.surface("p", together.quadsBefore(mesh))));
		}
		List<List<Fake>> passes = SurfacePasses.plan(sorted(now));
		check(passes.size() == 1, PARTICLES + " particles must take one pass, not " + passes.size());
		check(drawn(passes).equals(drawn(earlierPasses)), "the particles must be drawn in the order their own surfaces were");

		// A Stand among them keeps its own pass and its place: what is behind it is drawn before it, the rest over it.
		double[] depths = each.meshes.stream().mapToDouble(mesh -> mesh.sorted().depths()[0]).sorted().toArray();
		double middle = (depths[PARTICLES / 2] + depths[PARTICLES / 2 - 1]) / 2;
		Fake body = new Fake("body", new Object(), middle);
		Fake aura = new Fake("aura", body.groupKey(), middle - 5);
		before.add(List.of(body, aura));
		now.add(List.of(body, aura));
		List<List<Fake>> around = SurfacePasses.plan(sorted(now));
		check(around.size() == 3 && around.contains(List.of(body, aura)),
				"a Stand within the cloud takes its own pass between two of the particles': " + around.size());
		List<String> expected = drawn(SurfacePasses.plan(sorted(before)));
		check(expected.indexOf("body") == PARTICLES / 2 && drawn(around).equals(expected),
				"each particle must stay on its side of the Stand");
	}

	/** The core's own batch: what the particles of a frame write is ended once, whatever they are mixed with. */
	private static void verifyLevelBatch() {
		List<CountingSource> made = new ArrayList<>();
		StandParticleBatch batch = new StandParticleBatch(builders -> {
			made.add(new CountingSource(builders));
			return made.getFirst();
		});
		CountingSource source = made.getFirst();
		List<Vector3f> centres = cloud(new Random(3), 200);
		for (int frame = 1; frame <= 2; frame++) {
			for (int i = 0; i < centres.size(); i++) {
				billboard(batch.buffer(ModRenderTypes.standEmissiveQuads(i % 2 == 0 ? TEXTURE : OTHER)), centres.get(i));
			}
			check(source.meshes.size() == 2 * (frame - 1), "nothing is flushed while particles are written: " + source.meshes.size());
			batch.end();
			check(source.meshes.size() == 2 * frame, "a frame of two mixed textures is two flushes: " + source.meshes.size());
		}
		batch.end();
		check(source.meshes.size() == 4, "a frame without particles flushes nothing: " + source.meshes.size());
		check(source.meshes.stream().mapToInt(mesh -> mesh.vertices.length).sum() == source.vertices().length
						&& source.vertices().length == 2 * centres.size() * 4 * DefaultVertexFormat.NEW_ENTITY.getVertexSize(),
				"every particle of both frames must reach the queue");
	}

	/** Frames as the game sends them: the particles are ended by the stage event alone, and none outlive their frame. */
	private static void verifyLevelFrames() throws ReflectiveOperationException {
		sun.misc.Unsafe unsafe = unsafe();
		Minecraft minecraft = (Minecraft) unsafe.allocateInstance(Minecraft.class);
		set(Minecraft.class, minecraft, "timer", new DeltaTracker.Timer(20, 0, target -> target));
		set(Minecraft.class, null, "instance", minecraft);
		StandTranslucencyFramebuffer framebuffer =
				(StandTranslucencyFramebuffer) unsafe.allocateInstance(StandTranslucencyFramebuffer.class);
		set(StandTranslucencyFramebuffer.class, framebuffer, "pendingSurfaces", new ArrayList<>());
		ModShaders shaders = (ModShaders) unsafe.allocateInstance(ModShaders.class);
		shaders._allShaders = List.of(framebuffer);
		set(ModShaders.class, null, "instance", shaders);
		IEventBus game = BusBuilder.builder().build();
		ModShaders.listen(game);
		List<CountingSource> made = new ArrayList<>();
		StandParticleBatch.level = new StandParticleBatch(builders -> {
			made.add(new CountingSource(builders));
			return made.getFirst();
		});
		CountingSource source = made.getFirst();
		List<Vector3f> centres = cloud(new Random(5), 50);
		int cloudBytes = centres.size() * 4 * DefaultVertexFormat.NEW_ENTITY.getVertexSize();

		for (int frame = 1; frame <= 3; frame++) {
			framebuffer.beginFrame();
			set(StandTranslucencyFramebuffer.class, framebuffer, "usedThisFrame", true);
			stage(game, RenderLevelStageEvent.Stage.AFTER_ENTITIES);
			stage(game, RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS);
			writeParticles(centres);
			check(source.meshes.size() == frame - 1, "no other stage may end the particles: " + source.meshes.size());
			stage(game, RenderLevelStageEvent.Stage.AFTER_PARTICLES);
			check(source.meshes.size() == frame && source.meshes.getLast().vertices.length == cloudBytes,
					"the stage after the particles must end what this frame wrote, once: " + source.meshes.size());
			stage(game, RenderLevelStageEvent.Stage.AFTER_WEATHER);
			stage(game, RenderLevelStageEvent.Stage.AFTER_LEVEL);
			check(source.meshes.size() == frame, "the later stages have nothing left to end: " + source.meshes.size());
			check((boolean) field(framebuffer, "usedThisFrame"),
					"the queue is composited before the hand, not at a stage of the level");
		}

		framebuffer.beginFrame();
		writeParticles(centres);
		framebuffer.beginFrame();
		stage(game, RenderLevelStageEvent.Stage.AFTER_PARTICLES);
		check(source.meshes.size() == 3, "a frame that ended early must not leave its particles to the next one");
		writeParticles(centres);
		game.post(new ClientPlayerNetworkEvent.LoggingOut(null, null, null));
		stage(game, RenderLevelStageEvent.Stage.AFTER_PARTICLES);
		check(source.meshes.size() == 3, "the particles of a world that was left must be gone");
		writeParticles(centres);
		stage(game, RenderLevelStageEvent.Stage.AFTER_PARTICLES);
		check(source.meshes.size() == 4 && source.meshes.getLast().vertices.length == cloudBytes,
				"particles must be drawn again after some were dropped, and only the new ones");
	}

	private static void writeParticles(List<Vector3f> centres) {
		for (Vector3f centre : centres) {
			billboard(StandParticleBatch.buffers().getBuffer(ModRenderTypes.standEmissiveQuads(TEXTURE)), centre);
		}
	}

	private static void stage(IEventBus game, RenderLevelStageEvent.Stage stage) {
		game.post(new RenderLevelStageEvent(stage, null, null, new Matrix4f(), new Matrix4f(), 0, null, null, null));
	}

	// ---- many small things, each a model of its own ----

	private static void verifyCrowd() {
		// A Hierophant Green net at Resolve 4: a hundred strings, each its base and its glow.
		List<List<Fake>> plain = new ArrayList<>();
		List<List<Fake>> net = new ArrayList<>();
		for (int i = 0; i < 100; i++) {
			double depth = 3 + i * 0.25;
			for (String layer : List.of("base", "glow")) {
				plain.add(List.of(new Fake(layer + i, new Object(), depth)));
				net.add(List.of(new Fake(layer + i, new SurfaceCrowd(), depth)));
			}
		}
		List<List<Fake>> separate = sorted(plain);
		check(SurfacePasses.plan(separate) == separate, "surfaces of no crowd must keep their groups");
		List<List<Fake>> passes = SurfacePasses.plan(sorted(net));
		check(passes.size() == 1, "a net of 200 surfaces must take one pass, not " + passes.size());
		check(drawn(passes).equals(drawn(separate)), "a crowd must be drawn in the queue's order");

		Fake user = new Fake("user", new Object(), 10.1);
		net.add(List.of(user));
		plain.add(List.of(user));
		passes = SurfacePasses.plan(sorted(net));
		check(passes.size() == 3 && passes.get(1).equals(List.of(user)),
				"a Stand within the net keeps a pass of its own: " + passes.size());
		check(drawn(passes).equals(drawn(sorted(plain))), "each string must stay on its side of the Stand");

		// Two clouds and a crowd together: one pass, the farthest first.
		SurfaceCrowd first = new SurfaceCrowd();
		SurfaceCrowd second = new SurfaceCrowd();
		List<List<Fake>> mixed = sorted(List.of(
				List.of(new Fake("a", first, new String[] {"a0", "a1", "a2"}, new double[] {9, 5, 1})),
				List.of(new Fake("b", second, new String[] {"b0", "b1"}, new double[] {6, 4})),
				List.of(new Fake("toy", new SurfaceCrowd(), 4.5))));
		passes = SurfacePasses.plan(mixed);
		check(passes.size() == 1 && drawn(passes).equals(List.of("a0", "b0", "a1", "toy", "b1", "a2")),
				"particles of two textures and a toy must interleave by depth: " + drawn(passes));
	}

	// ---- the types ----

	private static void verifyTypes() {
		RenderType quads = ModRenderTypes.standEmissiveQuads(TEXTURE);
		check(quads == ModRenderTypes.standEmissiveQuads(TEXTURE) && quads != ModRenderTypes.standEmissiveQuads(OTHER),
				"the quads of a texture must have one type");
		check(quads.canConsolidateConsecutiveGeometry() && !quads.sortOnUpload() && ModRenderTypes.isStandQuads(quads),
				"the quads share a mesh that the queue sorts");
		RenderType each = ModRenderTypes.standEmissiveCull(TEXTURE);
		check(!ModRenderTypes.isStandQuads(each), "a surface type is no quad type");
		check(quads.format() == each.format() && quads.mode() == each.mode(), "the quads take the vertices the surface took");
		for (String material : List.of("surfaceMaterial", "fallbackMaterial", "shadowMaterial")) {
			check(field(quads, material) != null && field(quads, material) == field(each, material),
					"the quads' " + material + " must be the one a surface per quad had");
		}

		RenderType string = ModRenderTypes.standTranslucent(TEXTURE);
		check(!(field(string, "groupKey") instanceof SurfaceCrowd), "a surface is in no crowd unless its renderer says so");
		check(ModRenderTypes.asStandCrowd(string) == string && field(string, "groupKey") instanceof SurfaceCrowd,
				"a crowd's surface must carry a crowd's group key");
		RenderType body = ModRenderTypes.standSurfaceDiagnostic(TEXTURE, true);
		ModRenderTypes.asStandCrowd(body);
		check(!(field(body, "groupKey") instanceof SurfaceCrowd), "a nearest-surface body overwrites its scratch, so it must not share one");
		check(ModRenderTypes.asStandCrowd(RenderType.lines()) == RenderType.lines(), "another type is left as it is");
	}

	// ---- what no check without a window can run ----

	private static void verifySources(Path root) {
		String framebuffer = read(root, "src/main/java/rotp/core/client/shader/StandTranslucencyFramebuffer.java");
		ordered(framebuffer, "groups.sort(", "groups = SurfacePasses.plan(groups);", "for (List<StandSurfaceDraw> group : groups) {",
				"draw.draw();", "if (draw.quads() > 0) {", "draw.drawQuadDepth();", "resolveBodySurface();");
		String draw = read(root, "src/main/java/rotp/core/client/shader/StandSurfaceDraw.java");
		ordered(draw, "public void draw() {", "draw(quads == null);", "void drawQuadDepth() {",
				"RenderSystem.colorMask(false, false, false, false);", "RenderSystem.depthMask(true);", "draw(true);",
				"private void draw(boolean writeDepth) {", "surfaceMaterial.setupRenderState();", "if (!writeDepth) {",
				"RenderSystem.depthMask(false);", "vertexBuffer.draw();");
		ordered(read(root, "src/main/java/rotp/core/impl/stands/hierophant/client/HGStringAbstractRenderer.java"),
				"ModRenderTypes.asStandCrowd(ModRenderTypes.standTranslucent(texture))");
	}

	// ---- helpers ----

	/** Particles around the camera's line of sight, in the camera-relative space particles are drawn in. */
	private static List<Vector3f> cloud(Random random, int count) {
		List<Vector3f> centres = new ArrayList<>();
		Matrix4f toWorld = new Matrix4f(MODEL_VIEW).invert();
		for (int i = 0; i < count; i++) {
			centres.add(toWorld.transformPosition(new Vector3f(random.nextFloat() * 6 - 3, random.nextFloat() * 4 - 2,
					-2 - random.nextFloat() * 8)));
		}
		return centres;
	}

	private static void billboard(VertexConsumer vertices, Vector3f centre) {
		Quaternionf facing = new Quaternionf(VIEW).conjugate();
		Vector3f normal = new Vector3f(0, 0, 1).rotate(facing);
		float[][] corners = {{0.05F, -0.05F, 1, 1}, {0.05F, 0.05F, 1, 0}, {-0.05F, 0.05F, 0, 0}, {-0.05F, -0.05F, 0, 1}};
		for (float[] corner : corners) {
			Vector3f at = new Vector3f(corner[0], corner[1], 0).rotate(facing).add(centre);
			vertices.addVertex(at.x, at.y, at.z).setColor(0xFFFFFFFF).setUv(corner[2], corner[3]).setOverlay(0xA0000)
					.setLight(0xF000F0).setNormal(normal.x, normal.y, normal.z);
		}
	}

	/** The queue's own order: groups back to front by their first surface. */
	private static List<List<Fake>> sorted(List<List<Fake>> groups) {
		List<List<Fake>> sorted = new ArrayList<>(groups);
		sorted.sort((left, right) -> StandSurfaceDraw.compareBackToFront(left.getFirst().viewDepth(), left.getFirst().ownerId(),
				right.getFirst().viewDepth(), right.getFirst().ownerId()));
		return sorted;
	}

	private static List<String> drawn(List<List<Fake>> passes) {
		List<String> names = new ArrayList<>();
		for (List<Fake> pass : passes) {
			for (Fake surface : pass) {
				if (surface.names == null) {
					names.add(surface.name);
				}
				else {
					int first = surface.run.firstIndex() / 6;
					names.addAll(Arrays.asList(surface.names).subList(first, first + surface.run.indexCount() / 6));
				}
			}
		}
		return names;
	}

	/** A queued surface without its upload; names and depths are those of a quad mesh's quads, run the ones it draws. */
	private record Fake(String name, Object groupKey, String[] names, double[] depths, SurfaceRange run)
			implements SurfacePasses.Surface<Fake> {
		private Fake(String name, Object groupKey, double depth) {
			this(name, groupKey, null, new double[] {depth}, null);
		}

		private Fake(String name, Object groupKey, String[] names, double[] depths) {
			this(name, groupKey, names, depths, SurfaceRange.ofQuads(groupKey, 0, names.length));
		}

		@Override
		public double viewDepth() {
			return depths[0];
		}

		@Override
		public int ownerId() {
			return 0;
		}

		@Override
		public int quads() {
			return names != null ? names.length : 0;
		}

		@Override
		public double quadDepth(int quad) {
			return depths[quad];
		}

		@Override
		public Fake quadRun(int first, int count) {
			return new Fake(name, groupKey, names, depths, SurfaceRange.ofQuads(groupKey, first, count));
		}
	}

	/** A buffer source that keeps what it would have drawn. */
	private static final class CountingSource extends StandParticleBatch.Source {
		private final List<Mesh> meshes = new ArrayList<>();

		private CountingSource(SequencedMap<RenderType, ByteBufferBuilder> builders) {
			super(builders);
		}

		@Override
		public void endBatch(RenderType renderType, BufferBuilder builder) {
			try (MeshData mesh = builder.build()) {
				if (mesh != null) {
					ByteBuffer buffer = mesh.vertexBuffer();
					byte[] vertices = new byte[buffer.remaining()];
					buffer.duplicate().get(vertices);
					// The byte after a vertex's three normal bytes is padding that nobody writes.
					int stride = mesh.drawState().format().getVertexSize();
					for (int at = mesh.drawState().format().getOffset(VertexFormatElement.NORMAL) + 3; at < vertices.length; at += stride) {
						vertices[at] = 0;
					}
					meshes.add(Mesh.of(mesh, vertices));
				}
			}
			if (renderType.equals(lastSharedType)) {
				lastSharedType = null;
			}
		}

		private byte[] vertices() {
			ByteArrayOutputStream all = new ByteArrayOutputStream();
			meshes.forEach(mesh -> all.writeBytes(mesh.vertices));
			return all.toByteArray();
		}

		private int quadsBefore(Mesh mesh) {
			return meshes.subList(0, meshes.indexOf(mesh)).stream().mapToInt(earlier -> earlier.order.length).sum();
		}
	}

	private record Mesh(byte[] vertices, StandSurfaceDraw.QuadSurfaces sorted, int[] order) {
		private static Mesh of(MeshData mesh, byte[] vertices) {
			try (ByteBufferBuilder storage = new ByteBufferBuilder(1536)) {
				StandSurfaceDraw.QuadSurfaces sorted = StandSurfaceDraw.QuadSurfaces.sort(mesh, MODEL_VIEW, storage);
				ByteBuffer indices = mesh.indexBuffer().duplicate().order(ByteOrder.nativeOrder());
				boolean shorts = sorted.indexType() == VertexFormat.IndexType.SHORT;
				int[] order = new int[sorted.depths().length];
				int[] corners = {0, 1, 2, 2, 3, 0};
				for (int quad = 0; quad < order.length; quad++) {
					for (int i = 0; i < 6; i++) {
						int at = quad * 6 + i;
						int index = shorts ? indices.getShort(at * 2) & 0xFFFF : indices.getInt(at * 4);
						if (i == 0) {
							order[quad] = index / 4;
						}
						check(index == order[quad] * 4 + corners[i], "a sorted quad lost its corners");
					}
				}
				return new Mesh(vertices, sorted, order);
			}
		}

		private Fake surface(String name, int firstQuad) {
			String[] names = new String[order.length];
			for (int i = 0; i < names.length; i++) {
				names[i] = name + (firstQuad + order[i]);
			}
			return new Fake(name, new SurfaceCrowd(), names, sorted.depths());
		}
	}

	private static Object field(Object owner, String name) {
		try {
			Field field = owner.getClass().getDeclaredField(name);
			field.setAccessible(true);
			return field.get(owner);
		}
		catch (ReflectiveOperationException error) {
			return null;
		}
	}

	private static void set(Class<?> declaring, Object owner, String name, Object value) throws ReflectiveOperationException {
		Field field = declaring.getDeclaredField(name);
		sun.misc.Unsafe unsafe = unsafe();
		if (field.getType() == boolean.class) {
			unsafe.putBoolean(owner, unsafe.objectFieldOffset(field), (boolean) value);
		}
		else if (owner == null) {
			unsafe.putObject(unsafe.staticFieldBase(field), unsafe.staticFieldOffset(field), value);
		}
		else {
			unsafe.putObject(owner, unsafe.objectFieldOffset(field), value);
		}
	}

	private static sun.misc.Unsafe unsafe() throws ReflectiveOperationException {
		Field field = sun.misc.Unsafe.class.getDeclaredField("theUnsafe");
		field.setAccessible(true);
		return (sun.misc.Unsafe) field.get(null);
	}

	private static String read(Path root, String file) {
		try {
			return Files.readString(root.resolve(file));
		}
		catch (IOException error) {
			throw new AssertionError("failed to read " + file, error);
		}
	}

	private static void ordered(String source, String... tokens) {
		int at = 0;
		for (String token : tokens) {
			int found = source.indexOf(token, at);
			check(found >= 0, "missing or out of order: " + token);
			if (found < 0) {
				return;
			}
			at = found + token.length();
		}
	}

	private static void check(boolean condition, String message) {
		if (!condition) {
			FAULTS.add(message);
		}
	}
}
