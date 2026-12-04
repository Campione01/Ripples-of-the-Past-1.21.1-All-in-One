package rotp.core.client.rendertype;

import java.io.IOException;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;

import rotp.core.client.shader.StandDrainProfile;
import rotp.core.client.shader.StandSurfaceComparison;
import rotp.core.config.client.ClientModSettings;

/**
 * Translucent Stand surfaces: render types handed out again in later frames (Iris keeps a vertex buffer per render type
 * instance for ten seconds after its last use).
 */
public final class StandSurfaceBatchingSmokeTest {
	private StandSurfaceBatchingSmokeTest() {}

	public static void runChecks() {
		verifyFramePool();
		verifyPooledSurfaceTypes();
		verifyNothingTurnsTheOptimizationOff();
	}

	// The owner's rule: no player option for this; the cheaper drawing is the drawing. Only a client started with the Stand
	// drain profile may switch back, for a side-by-side measurement, and only through a client command.
	private static void verifyNothingTurnsTheOptimizationOff() {
		check(System.getProperty("rotp.standDrainProfile") != null || !StandDrainProfile.ENABLED,
				"this check runs without the Stand drain profile");
		if (!StandDrainProfile.ENABLED) {
			check(!StandSurfaceComparison.setEarlierDrawing(true) && !StandSurfaceComparison.earlierDrawing(),
					"without the Stand drain profile nothing may switch the earlier drawing on");
			try {
				Field earlier = StandSurfaceComparison.class.getDeclaredField("earlierDrawing");
				earlier.setAccessible(true);
				earlier.setBoolean(null, true);
				try {
					check(!StandSurfaceComparison.earlierDrawing(),
							"without the Stand drain profile the switch must not even be read");
				}
				finally {
					earlier.setBoolean(null, false);
				}
			}
			catch (ReflectiveOperationException error) {
				throw new AssertionError("the comparison switch cannot be read", error);
			}
		}
		try {
			ClientModSettings.Settings.class.getDeclaredField("standSurfaceFastPaths");
			throw new AssertionError("the Stand drawing must not be a client setting");
		}
		catch (NoSuchFieldException expected) {
			// no setting, no settings file key, no config screen row
		}

		Path root = Path.of(System.getProperty("user.dir"));
		String comparison = read(root.resolve("src/main/java/rotp/core/client/shader/StandSurfaceComparison.java"));
		require(comparison, "\tprivate static boolean earlierDrawing;\n");
		require(comparison, "return StandDrainProfile.ENABLED && earlierDrawing;");
		require(comparison, "if (!StandDrainProfile.ENABLED) {\n\t\t\treturn false;\n\t\t}\n\t\tearlierDrawing = earlier;");
		String command = read(root.resolve("src/main/java/rotp/core/client/StandSurfaceComparisonCommand.java"));
		int guard = command.indexOf("if (!StandDrainProfile.ENABLED) {\n\t\t\treturn;\n\t\t}");
		check(guard >= 0 && guard < command.indexOf("event.getDispatcher().register("),
				"the comparison command must exist only on a client started with the Stand drain profile");

		List<String> switches = new ArrayList<>();
		List<String> reads = new ArrayList<>();
		List<String> settingKeys = new ArrayList<>();
		try (var files = Files.walk(root.resolve("src/main"))) {
			for (Path file : files.filter(Files::isRegularFile).toList()) {
				String name = file.getFileName().toString();
				if (!name.endsWith(".java") && !name.endsWith(".json")) {
					continue;
				}
				String text = Files.readString(file);
				if (text.contains("standSurfaceFastPaths")) {
					settingKeys.add(root.relativize(file).toString());
				}
				if (text.contains("StandSurfaceComparison.setEarlierDrawing(")) {
					switches.add(file.getFileName().toString());
				}
				if (text.contains("StandSurfaceComparison.earlierDrawing()")) {
					reads.add(file.getFileName().toString());
				}
			}
		}
		catch (IOException error) {
			throw new AssertionError("failed to read the main sources", error);
		}
		check(settingKeys.isEmpty(), "the Stand drawing must not be a setting or have setting text: " + settingKeys);
		check(switches.equals(List.of("StandSurfaceComparisonCommand.java")),
				"only the measuring command may switch the drawing: " + switches);
		Collections.sort(reads);
		check(reads.equals(List.of("ModRenderTypes.java", "StandTranslucencyFramebuffer.java")),
				"the switch may be read only where the cheaper drawing is chosen: " + reads);
		String framebuffer = read(root.resolve("src/main/java/rotp/core/client/shader/StandTranslucencyFramebuffer.java"));
		require(framebuffer, "boolean scissorGroups = !StandSurfaceComparison.earlierDrawing();");
	}

	private static void verifyFramePool() {
		int[] created = {0};
		long[] now = {0L};
		FrameScopedPool<String, Object> pool = new FrameScopedPool<>(key -> {
			created[0]++;
			return new Object();
		}, () -> now[0]);

		List<Object> beforeAnyFrame = acquire(pool, "fist", 2);
		check(distinct(beforeAnyFrame) && pool.pooledInstances() == 0,
				"uses before the first frame must get fresh instances and leave nothing pooled");
		created[0] = 0;
		pool.beginFrame();
		List<Object> first = acquire(pool, "fist", 3);
		Object body = pool.acquire("body");
		check(distinct(first) && !first.contains(body), "uses within a frame must get distinct instances");
		pool.beginFrame();
		List<Object> second = acquire(pool, "fist", 3);
		check(second.equals(first) && pool.acquire("body") == body,
				"the next frame must get the same instances back, in the same order");
		check(created[0] == 4, "a frame that needs no more than the last one must create nothing: " + created[0]);

		// Iris's SegmentedBufferBuilder keeps one ByteBufferBuilder per distinct render type it is handed.
		Set<Object> irisBuffers = Collections.newSetFromMap(new IdentityHashMap<>());
		for (int frame = 0; frame < 10; frame++) {
			pool.beginFrame();
			List<Object> fists = acquire(pool, "fist", 26);
			check(distinct(fists), "26 fists of one frame need 26 distinct render types");
			irisBuffers.addAll(fists);
		}
		check(irisBuffers.size() == 26,
				"ten frames of 26 fists must reach Iris as 26 render types, not one set per frame: " + irisBuffers.size());

		pool.beginFrame();
		List<Object> crowd = acquire(pool, "crowd", FrameScopedPool.MAX_PER_KEY + 5);
		check(distinct(crowd), "uses past the cap still need distinct instances");
		pool.beginFrame();
		List<Object> again = acquire(pool, "crowd", FrameScopedPool.MAX_PER_KEY + 5);
		check(again.subList(0, FrameScopedPool.MAX_PER_KEY).equals(crowd.subList(0, FrameScopedPool.MAX_PER_KEY))
						&& Collections.disjoint(again.subList(FrameScopedPool.MAX_PER_KEY, again.size()), crowd),
				"only the first MAX_PER_KEY uses of a key may be pooled");

		int before = pool.pooledInstances();
		for (int frame = 0; frame <= FrameScopedPool.IDLE_FRAMES + 1; frame++) {
			pool.beginFrame();
			pool.acquire("body");
		}
		check(pool.pooledInstances() == 1 && before > 1,
				"keys unused for IDLE_FRAMES must be dropped, a key in use kept: " + pool.pooledInstances());

		// A screen drawing a Stand with no level behind it never begins a frame (ac81's review of d3).
		pool.beginFrame();
		Object kept = pool.acquire("body");
		now[0] += FrameScopedPool.STALE_NANOS;
		check(pool.acquire("preview") != null && pool.pooledInstances() == 2,
				"a frame still within STALE_NANOS of its start must keep pooling");
		now[0] += 1;
		List<Object> preview = acquire(pool, "preview", 3);
		check(distinct(preview) && !preview.contains(kept) && pool.pooledInstances() == 0,
				"with no frame begun for STALE_NANOS, the pool must be dropped and every use get a fresh instance");
		List<Object> morePreview = acquire(pool, "preview", 3);
		check(Collections.disjoint(morePreview, preview) && pool.pooledInstances() == 0,
				"uses without a frame must not refill the pool");
		pool.beginFrame();
		Object fresh = pool.acquire("body");
		check(fresh != kept && pool.pooledInstances() == 1, "the next frame must start a new pool");
	}

	private static List<Object> acquire(FrameScopedPool<String, Object> pool, String key, int count) {
		List<Object> items = new ArrayList<>();
		for (int i = 0; i < count; i++) {
			items.add(pool.acquire(key));
		}
		return items;
	}

	private static boolean distinct(List<Object> items) {
		Set<Object> seen = Collections.newSetFromMap(new IdentityHashMap<>());
		seen.addAll(items);
		return seen.size() == items.size();
	}

	private static void verifyPooledSurfaceTypes() {
		Path root = Path.of(System.getProperty("user.dir"));
		String types = read(root.resolve("src/main/java/rotp/core/client/rendertype/ModRenderTypes.java"));
		require(types, "new FrameScopedPool<>(StandSurfaceRenderType::new)");
		check(types.split("new StandSurfaceRenderType\\(", -1).length == 2,
				"every surface type except the unpooled fallback must come from the frame pool");
		int factoryStart = types.indexOf("private static StandSurfaceRenderType surfaceType(");
		int frameStart = types.indexOf("public static void beginSurfaceFrame() {");
		check(factoryStart >= 0 && frameStart > factoryStart, "the pooled surface factory is missing");
		String factory = types.substring(factoryStart, frameStart);
		require(factory, "StandSurfaceRenderType type = surfaceFastPaths && replayShader == null && RenderSystem.isOnRenderThread()\n"
				+ "				? SURFACE_TYPES.acquire(shape)\n"
				+ "				: new StandSurfaceRenderType(shape);");
		require(factory, "return type.use(viewDepth, ownerId, groupKey, emissionOrder);");
		String frame = types.substring(frameStart, types.indexOf("}", frameStart));
		require(frame, "surfaceFastPaths = !StandSurfaceComparison.earlierDrawing();");
		require(frame, "SURFACE_TYPES.beginFrame();");
		for (String use : List.of("StandSurfaceRenderType fist = surfaceType(", "StandSurfaceRenderType body = surfaceType(",
				"StandSurfaceRenderType surface = surfaceType(")) {
			require(types, use);
		}
		int useStart = types.indexOf("private StandSurfaceRenderType use(");
		check(useStart >= 0, "a pooled surface type has no per-use reset");
		String use = types.substring(useStart, types.indexOf("return this;", useStart));
		for (String reset : List.of("this.viewDepth = viewDepth;", "this.ownerId = ownerId;", "this.groupKey = groupKey;",
				"this.emissionOrder = emissionOrder;", "this.shaderLitMaterial = null;", "this.stateSetUp = null;")) {
			require(use, reset);
		}

		String hook = read(root.resolve("src/main/java/rotp/core/mixin/client/standshader/AddRenderStageLevelRendererMixin.java"));
		int headStart = hook.indexOf("@Inject(method = \"renderLevel\", at = @At(\"HEAD\"))");
		int headEnd = hook.indexOf("@Inject(method = \"doEntityOutline\"");
		check(headStart >= 0 && headEnd > headStart
						&& hook.substring(headStart, headEnd).contains("ModRenderTypes.beginSurfaceFrame();"),
				"the surface pool must start a new frame at the head of every level render");

		try {
			Class<?> surfaceType = Class.forName("rotp.core.client.rendertype.ModRenderTypes$StandSurfaceRenderType",
					false, StandSurfaceBatchingSmokeTest.class.getClassLoader());
			for (String perUse : List.of("viewDepth", "ownerId", "groupKey", "emissionOrder")) {
				Field field = surfaceType.getDeclaredField(perUse);
				check(!Modifier.isFinal(field.getModifiers()), perUse + " must be set per use");
			}
			for (String shape : List.of("surfaceMaterial", "ordinaryMaterial", "fallbackMaterial", "shadowMaterial",
					"bodyPass", "nearestSurface", "replayShader", "requiresQueuedBody", "requiresSurfaceBody")) {
				Field field = surfaceType.getDeclaredField(shape);
				check(Modifier.isFinal(field.getModifiers()), shape + " belongs to the pooled shape and must not change");
			}
		}
		catch (ReflectiveOperationException error) {
			throw new AssertionError("the surface type's fields cannot be read", error);
		}
	}

	private static String read(Path path) {
		try {
			return Files.readString(path);
		}
		catch (IOException error) {
			throw new AssertionError("failed to read " + path, error);
		}
	}

	private static void require(String source, String expected) {
		check(source.contains(expected), "missing Stand surface batching contract: " + expected);
	}

	private static void check(boolean condition, String message) {
		if (!condition) {
			throw new AssertionError(message);
		}
	}
}
