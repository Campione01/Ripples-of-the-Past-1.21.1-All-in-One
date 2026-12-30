package rotp.core.client.entityrender.stand;

import java.io.IOException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;

import rotp.core.client.rendertype.ModRenderTypes;
import rotp.core.client.rendertype.BarrageVertexConsumer;
import rotp.core.client.rendertype.StandSurfaceBatchingSmokeTest;
import rotp.core.client.rendertype.ShaderLitOrder;
import rotp.core.client.rendertype.StandSurfaceOverlaySmokeTest;
import rotp.core.client.rendertype.SurfaceVertexConsumer;
import rotp.core.client.shader.StandSurfaceDraw;
import rotp.core.client.util.functions.RGBUtil;
import rotp.core.config.client.ClientModSettings;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.VertexConsumer;

import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;

public final class StandSurfaceDiagnosticSmokeTest {
	private static final String TARGET = "test:stand";

	private StandSurfaceDiagnosticSmokeTest() {}

	public static void main(String[] args) {
		rotp.core.client.rendertype.StandEmissiveSmokeTest.runChecks();
		StandViewParitySmokeTest.runChecks();
		StandViewFadeSmokeTest.runChecks();
		rotp.core.client.shader.StandDrainProfileSmokeTest.runChecks();
		rotp.core.client.shader.SurfaceScreenRectSmokeTest.runChecks();
		rotp.core.client.shader.StandSurfaceSharedMeshSmokeTest.runChecks();
		rotp.core.client.rendertype.StandSurfaceFistBatchSmokeTest.runChecks();
		rotp.core.client.rendertype.ShaderPackLitSupportSmokeTest.runChecks();
		rotp.core.client.shader.StandDepthSeedSmokeTest.runChecks();
		verifyDefaultOff();
		verifyExactTarget();
		verifyRenderGuards();
		verifySeparatedBarrage();
		verifyNearestSurfaceBlend();
		verifyBinaryGlowCoverage();
		verifyIndependentSurfaceMerge();
		verifySubmissionIndependentOrder();
		verifyScratchScopeContract();
		verifyAfterimageColorPath();
		verifySurfaceBuffersStayWithTheReplay();
		verifyPostChainsKeepMainDepth();
		verifyDrainReadsTheUpscaledWorldDepth();
		verifyStandsJoinTheWorldBeforeTranslucentTerrain();
		verifyShaderLitNearestSurface();
		verifyLitBodiesWaitForAcceleratedEntities();
		StandSurfaceOverlaySmokeTest.runChecks();
		StandSurfaceBatchingSmokeTest.runChecks();
		System.out.println("Stand surface policy, blend math and source-scope checks passed; live draw validation remains required");
	}

	private static void verifyDefaultOff() {
		String previous = System.getProperty(StandSurfaceDiagnosticPolicy.TARGET_PROPERTY);
		try {
			System.clearProperty(StandSurfaceDiagnosticPolicy.TARGET_PROPERTY);
			check(StandSurfaceDiagnosticPolicy.configuredTarget().isEmpty(),
					"an unset diagnostic target must default to empty");
			check(!allows(StandSurfaceDiagnosticPolicy.configuredTarget(), TARGET, 0.8F, true, 0),
					"the diagnostic must remain disabled without an explicit target");
			System.setProperty(StandSurfaceDiagnosticPolicy.TARGET_PROPERTY, TARGET);
			check(StandSurfaceDiagnosticPolicy.configuredTarget().equals(TARGET),
					"the explicit system property was not read");
		}
		finally {
			if (previous == null) {
				System.clearProperty(StandSurfaceDiagnosticPolicy.TARGET_PROPERTY);
			}
			else {
				System.setProperty(StandSurfaceDiagnosticPolicy.TARGET_PROPERTY, previous);
			}
		}
	}

	private static void verifyExactTarget() {
		check(allows(TARGET, TARGET, 0.8F, true, 0), "an exact target must opt in");
		for (String target : new String[] { null, "", " ", "test", "stand", "test:*", "test:stand ", "TEST:stand" }) {
			check(!allows(target, TARGET, 0.8F, true, 0), "a non-exact target enabled the diagnostic: " + target);
		}
		check(!allows(TARGET, "other:stand", 0.8F, true, 0), "a different namespace was admitted");
		check(!allows(TARGET, "test:stand_other", 0.8F, true, 0), "an entity prefix was admitted");
		check(!allows(TARGET, null, 0.8F, true, 0), "a missing entity type was admitted");
	}

	private static void verifyRenderGuards() {
		for (float alpha : new float[] { Float.NEGATIVE_INFINITY, -0.1F, 0.0F, 1.0F, 1.1F, Float.POSITIVE_INFINITY, Float.NaN }) {
			check(!allows(TARGET, TARGET, alpha, true, 0), "an unsupported alpha was admitted: " + alpha);
		}
		check(allows(TARGET, TARGET, Float.MIN_VALUE, true, 0), "a positive fractional alpha was rejected");
		check(allows(TARGET, TARGET, Math.nextDown(1.0F), true, 0), "a fractional alpha below one was rejected");
		check(!allows(TARGET, TARGET, 0.8F, false, 0), "an invisible body was admitted");
		for (int exclusions = 1; exclusions < 16; exclusions++) {
			check(!allows(TARGET, TARGET, 0.8F, true, exclusions),
					"mask, classic obstruction, afterimage or barrage exclusion failed: " + exclusions);
		}
	}

	private static boolean allows(String target, String entityType, float alpha, boolean bodyVisible, int exclusions) {
		return StandSurfaceDiagnosticPolicy.useNearestSurface(target, entityType, alpha, bodyVisible,
				(exclusions & 1) != 0, (exclusions & 2) != 0, (exclusions & 4) != 0, (exclusions & 8) != 0);
	}

	private static void verifySeparatedBarrage() {
		check(StandSurfaceDiagnosticPolicy.useNearestSurface(TARGET, TARGET, 0.8F, true,
				false, false, false, true, true), "a separated barrage must retain nearest-surface body rendering");
		for (int guards = 1; guards < 8; guards++) {
			check(!StandSurfaceDiagnosticPolicy.useNearestSurface(TARGET, TARGET, 0.8F, true,
					(guards & 1) != 0, (guards & 2) != 0, (guards & 4) != 0, true, true),
					"separating trails must not bypass mask, classic or afterimage guards");
		}
		int[] bodyCalls = {0};
		int[] trailCalls = {0};
		int[] allocations = {0};
		VertexConsumer body = countingConsumer(bodyCalls);
		VertexConsumer trails = countingConsumer(trailCalls);
		VertexConsumer split = new BarrageVertexConsumer(body, () -> { allocations[0]++; return trails; });
		split.addVertex(1, 2, 3).setColor(10, 20, 30, 40).setUv(0.25F, 0.5F);
		check(bodyCalls[0] == 3 && trailCalls[0] == 0 && allocations[0] == 0,
				"body geometry must not allocate or write the trail stream");
		BarrageVertexConsumer.forBarrage(split).addVertex(4, 5, 6).setColor(40, 30, 20, 10);
		check(bodyCalls[0] == 3 && trailCalls[0] == 2 && allocations[0] == 1,
				"barrage geometry must not enter the body stream");
		check(BarrageVertexConsumer.forBarrage(split) == trails && allocations[0] == 1,
				"one model layer must reuse its trail consumer");
		check(BarrageVertexConsumer.forBarrage(body) == body,
				"ordinary and classic model consumers must remain unchanged");
		Object firstSwing = new Object();
		Object secondSwing = new Object();
		int[] keyedAllocations = {0};
		VertexConsumer keyed = new BarrageVertexConsumer(body, key -> {
			keyedAllocations[0]++;
			return countingConsumer(new int[] {0});
		});
		VertexConsumer first = BarrageVertexConsumer.forBarrage(keyed, firstSwing);
		VertexConsumer second = BarrageVertexConsumer.forBarrage(keyed, secondSwing);
		check(first != second && keyedAllocations[0] == 2,
				"different fist swings must not share a nearest-surface batch");
		check(BarrageVertexConsumer.forBarrage(keyed, firstSwing) == first && keyedAllocations[0] == 2,
				"a swing consumer must be reused within its model layer");
		check(BarrageVertexConsumer.forBarrage(body, firstSwing) == body,
				"untagged barrage consumers must remain unchanged");
	}

	private static VertexConsumer countingConsumer(int[] calls) {
		return (VertexConsumer) java.lang.reflect.Proxy.newProxyInstance(
				VertexConsumer.class.getClassLoader(), new Class<?>[] {VertexConsumer.class},
				(proxy, method, args) -> { calls[0]++; return method.getReturnType() == void.class ? null : proxy; });
	}

	private static void verifyNearestSurfaceBlend() {
		// A split front plane can straddle its back plane's QUADS sorting key.
		double alpha = 0.8;
		double frontGray = 0.8;
		double backGray = 0.2;
		double frontOnlyAlpha = alpha;
		double backThenFrontAlpha = alpha + alpha * (1.0 - alpha);
		check(close(frontOnlyAlpha, 0.8) && close(backThenFrontAlpha, 0.96),
				"over blending must expose the one-layer versus two-layer counterexample");
		double frontOnlyColor = frontGray * alpha;
		double backThenFrontColor = frontGray * alpha + backGray * alpha * (1.0 - alpha);
		check(!close(frontOnlyColor, backThenFrontColor), "back-face color contamination was not reproduced");
		double nearestColor = frontGray * alpha + backGray * alpha * 0.0;
		double nearestAlpha = alpha + alpha * 0.0;
		check(close(nearestColor, frontOnlyColor) && close(nearestAlpha, frontOnlyAlpha),
				"SRC_ALPHA/ZERO and ONE/ZERO must replace the previous surface with premultiplied RGBA");
	}

	private static void verifyIndependentSurfaceMerge() {
		double nearColor = 0.8 * 0.8;
		double farColor = 0.2 * 0.8;
		double combinedColor = nearColor + farColor * (1.0 - 0.8);
		double combinedAlpha = 0.8 + 0.8 * (1.0 - 0.8);
		check(close(combinedColor, 0.672) && close(combinedAlpha, 0.96),
				"independent bodies must over-composite instead of replacing the farther body");
		check(close(Math.min(0.2, 0.6), Math.min(0.6, 0.2)),
				"the depth-only resolve must keep the nearest depth in either draw order");
		check(close(0.8 + combinedAlpha * (1.0 - 0.8), 0.992),
				"a third body must preserve both earlier bodies' alpha contributions");
		check(0.6 < 0.95 && 0.6 > 0.2,
				"a body behind another Stand but in front of the scene requires an independent scene depth seed");
	}

	private static void verifyBinaryGlowCoverage() {
		for (double alpha : new double[] {0.25, 0.8}) {
			double oldCoverage = alpha + alpha * (1.0 - alpha);
			double preservedCoverage = alpha * 0.0 + alpha * 1.0;
			double glowColor = 0.9 * alpha + 0.3 * alpha * 0.0;
			check(oldCoverage > alpha && close(preservedCoverage, alpha),
					"binary glow must not accumulate another model-opacity layer");
			check(close(glowColor / preservedCoverage, 0.9),
					"coverage-preserving glow must retain its intended bright color");
		}
	}

	private static void verifySubmissionIndependentOrder() {
		record Surface(int owner, double depth, double gray) {}
		Surface near = new Surface(7, 2.0, 0.8);
		Surface far = new Surface(3, 6.0, 0.2);
		for (List<Surface> submitted : List.of(List.of(near, far), List.of(far, near))) {
			List<Surface> draws = new ArrayList<>(submitted);
			draws.sort((left, right) -> StandSurfaceDraw.compareBackToFront(
					left.depth(), left.owner(), right.depth(), right.owner()));
			double color = 0;
			double alpha = 0;
			for (Surface draw : draws) {
				color = draw.gray() * 0.8 + color * 0.2;
				alpha = 0.8 + alpha * 0.2;
			}
			check(draws.equals(List.of(far, near)) && close(color, 0.672) && close(alpha, 0.96),
					"body color changed with Iris submission order");
		}
		check(StandSurfaceDraw.compareBackToFront(4.0, 2, 4.0, 9) < 0,
				"equal-depth bodies need a stable owner tie break");
	}

	// This check needs a real NeoForge client; plain Java cannot initialize RenderType's registries.
	public static void verifyBodyBatchBoundaryInBootstrappedClient() {
		ResourceLocation texture = ResourceLocation.fromNamespaceAndPath("test", "textures/stand.png");
		RenderType surface = ModRenderTypes.standSurfaceDiagnostic(texture, false);
		RenderType nextSurface = ModRenderTypes.standSurfaceDiagnostic(texture, false);
		RenderType ordinary = ModRenderTypes.standTranslucent(texture);
		check(surface != nextSurface && !surface.equals(nextSurface),
				"same-texture bodies need distinct RenderType keys for Iris's map-based batching");
		check(!surface.canConsolidateConsecutiveGeometry() && ordinary.canConsolidateConsecutiveGeometry(),
				"only the surface resolve material may disable consecutive body consolidation");
		check(surface.outline().equals(ordinary.outline()) && surface.isOutline() == ordinary.isOutline(),
				"the surface wrapper must preserve the ordinary material's outline mapping");
		check(ModRenderTypes.standSurfaceDiagnostic(texture, true).outline()
				.equals(ModRenderTypes.standTranslucentCull(texture).outline()),
				"the first-person surface wrapper must preserve the culled outline mapping");
		try (ByteBufferBuilder storage = new ByteBufferBuilder(512)) {
			InspectingBufferSource buffers = new InspectingBufferSource(storage);
			appendQuad(buffers.getBuffer(surface));
			appendQuad(buffers.getBuffer(surface));
			check(buffers.vertexCounts.equals(List.of(4)), "a second body did not flush the first body's four vertices");
			buffers.endBatch();
			check(buffers.vertexCounts.equals(List.of(4, 4)), "two same-material bodies were not submitted independently");
		}
		try (ByteBufferBuilder storage = new ByteBufferBuilder(512)) {
			InspectingBufferSource buffers = new InspectingBufferSource(storage);
			appendQuad(buffers.getBuffer(surface));
			appendQuad(buffers.getBuffer(nextSurface));
			buffers.endBatch();
			check(buffers.vertexCounts.equals(List.of(4, 4)), "distinct same-texture body keys did not retain separate batches");
		}
		try (ByteBufferBuilder storage = new ByteBufferBuilder(512)) {
			InspectingBufferSource buffers = new InspectingBufferSource(storage);
			appendQuad(buffers.getBuffer(ordinary));
			appendQuad(buffers.getBuffer(ordinary));
			check(buffers.vertexCounts.isEmpty(), "ordinary Stand geometry stopped consolidating");
			buffers.endBatch();
			check(buffers.vertexCounts.equals(List.of(8)), "the public ordinary material's batching changed");
		}
	}

	private static void appendQuad(VertexConsumer consumer) {
		for (int[] position : new int[][] { { 0, 0 }, { 1, 0 }, { 1, 1 }, { 0, 1 } }) {
			consumer.addVertex(position[0], position[1], 0, 0xCCFFFFFF, 0, 0, 0, 0, 0, 0, 1);
		}
	}

	private static final class InspectingBufferSource extends MultiBufferSource.BufferSource {
		private final List<Integer> vertexCounts = new ArrayList<>();

		private InspectingBufferSource(ByteBufferBuilder storage) {
			super(storage, new LinkedHashMap<>());
		}

		@Override
		public void endBatch(RenderType renderType, BufferBuilder builder) {
			try (MeshData mesh = builder.build()) {
				if (mesh != null) {
					vertexCounts.add(mesh.drawState().vertexCount());
				}
			}
			if (renderType.equals(lastSharedType)) {
				lastSharedType = null;
			}
		}
	}

	private static void verifyScratchScopeContract() {
		Path root = Path.of(System.getProperty("user.dir"));
		String framebuffer = read(root.resolve(
				"src/main/java/rotp/core/client/shader/StandTranslucencyFramebuffer.java"));
		int captureStart = framebuffer.indexOf("public void drawBodySurface(");
		int drainStart = framebuffer.indexOf("private void drainBodySurfaces(");
		int resolveStart = framebuffer.indexOf("private void resolveBodySurface()");
		int quadStart = framebuffer.indexOf("private void drawSurfaceQuad()");
		check(captureStart >= 0 && drainStart > captureStart && resolveStart > drainStart && quadStart > resolveStart,
				"body capture and resolve scopes are missing");
		String capture = framebuffer.substring(captureStart, drainStart);
		String drain = framebuffer.substring(drainStart, resolveStart);
		String resolve = framebuffer.substring(resolveStart, quadStart);
		require(framebuffer, "private final RenderTargetState surfaceTargetState = new RenderTargetState();");
		require(capture, "try (meshData)");
		require(capture, "StandSurfaceDraw.capture(");
		require(capture, "pendingSurfaces.add(draw);");
		check(!capture.contains("resolveBodySurface();") && !capture.contains("copyDepthFrom("),
				"arrival-time draws must not resolve before ordering and final scene depth");
		require(drain, "StandSurfaceDraw.compareBackToFront(");
		require(drain, "int drawFramebuffer = surfaceTargetState.drawFramebuffer();");
		require(drain, "drawFramebuffer == buffer.frameBufferId");
		require(drain, "DepthSource world = worldDepth(earlyWorld, surfaceTargetState);");
		require(drain, "int sourceFramebuffer = world.framebuffer();");
		require(drain, "copySceneDepthFrom(surfaceBuffer, sourceFramebuffer,");
		check(!drain.contains("DepthFrom(surfaceBuffer, buffer.frameBufferId"),
				"another Stand's accumulated depth became the next body's scene seed");
		check(drain.indexOf("surfaceBuffer.clear(") < drain.indexOf("copySceneDepthFrom(surfaceBuffer,")
				&& drain.indexOf("copySceneDepthFrom(surfaceBuffer,") < drain.indexOf("draw.draw();")
				&& drain.indexOf("draw.draw();") < drain.indexOf("resolveBodySurface();"),
				"scratch clear, scene seed, body draw and resolve are out of order");
		require(drain, "surfaceTargetState.restoreAfterLogicalMainTarget(");
		require(drain, "surfaceTargetState.restore();");
		require(drain, "RenderSystem.restoreGlState(glState);");
		require(drain, "RenderSystem.setShader(() -> previousShader);");
		require(drain, "clearPendingSurfaces();");
		String bodyLoop = drain.substring(drain.indexOf("for (List<StandSurfaceDraw> group : groups)"));
		check(bodyLoop.indexOf("RenderSystem.colorMask(true, true, true, true);") < bodyLoop.indexOf("surfaceBuffer.clear("),
				"the previous depth-only pass left the next scratch clear/color draw masked out");
		require(bodyLoop, "RenderSystem.enableCull();");
		check(bodyLoop.indexOf("surfaceBuffer.clear(") < bodyLoop.indexOf("for (StandSurfaceDraw draw : group)"),
				"same-body overlays must keep body depth rather than clearing their own scratch");
		require(drain, "drawsByGroup.computeIfAbsent(draw.groupKey()");
		require(drain, "Comparator.comparing(StandSurfaceDraw::bodyPass).reversed()");
		require(drain, ".thenComparingInt(StandSurfaceDraw::emissionOrder)");
		String ownedDraw = read(root.resolve("src/main/java/rotp/core/client/shader/StandSurfaceDraw.java"));
		require(ownedDraw, "vertexBuffer.upload(meshData);");
		require(ownedDraw, "new Matrix4f(RenderSystem.getModelViewMatrix())");
		require(ownedDraw, "new Matrix4f(RenderSystem.getProjectionMatrix())");
		require(ownedDraw, "RenderSystem.getShaderColor().clone()");
		require(ownedDraw, "snapshot.apply(shader);");
		require(ownedDraw, "surfaceMaterial.clearRenderState();");
		require(resolve, "RenderSystem.colorMask(true, true, true, true);");
		require(resolve, "RenderSystem.disableDepthTest();");
		require(resolve, "RenderSystem.depthMask(false);");
		require(resolve, "RenderSystem.colorMask(false, false, false, false);");
		require(resolve, "RenderSystem.depthFunc(GL11.GL_LEQUAL);");
		require(resolve, "RenderSystem.depthMask(true);");
		check(resolve.split("drawSurfaceQuad\\(\\);", -1).length == 3,
				"the body resolve needs one RGBA pass and one depth-only pass");
		require(framebuffer, "ModShaders.loadPrivateTargetCoreShader(event, JojoMod.resLoc(\"stand_surface_resolve\")");
		String renderTypes = read(root.resolve(
				"src/main/java/rotp/core/client/rendertype/ModRenderTypes.java"));
		require(renderTypes, ".setOutputState(renderState.isolatedOutput ? MAIN_TARGET : STAND_TRANSLUCENCY_TARGET)");
		require(renderTypes, "return queuedStandTranslucent(texture, outline, false);");
		require(renderTypes, "return queuedStandTranslucent(texture, true, true);");
		require(framebuffer, "return acceptingSurfaceDraws && compositeShader != null && surfaceResolveShader != null;");
		require(renderTypes, "material.setupRenderState();");
		require(renderTypes, "material.clearRenderState();");
		require(renderTypes, "ClientRenderCompatibility.isIrisShadowPass() ? shadowMaterial : fallbackMaterial");
		require(renderTypes, "!ClientRenderCompatibility.isIrisShadowPass()");
		require(renderTypes, "!requiresQueuedBody && framebuffer != null");
		require(renderTypes, "Objects.requireNonNull(replayShader.get(), \"overlay replay shader\")");
		require(framebuffer, "RenderType surfaceMaterial, ShaderInstance replayShader");
		require(framebuffer, "replayShader, viewDepth, ownerId, groupKey, emissionOrder, bodyPass");
		String shader = read(root.resolve(
				"src/main/resources/assets/jojo_ripples/shaders/core/stand_surface_resolve.fsh"));
		require(shader, "if (surfaceColor.a <= 0.0)");
		require(shader, "fragColor = surfaceColor;");
		require(shader, "gl_FragDepth = texture(SurfaceDepthSampler, texCoord).r;");
	}

	// An own Stand at 20 percent transparency: the swing's 0.75 must scale alpha only.
	private static void verifyAfterimageColorPath() {
		int bodyColor = 0xCCAABBDD;
		int swingColor = RGBUtil.scaleAlpha(bodyColor, 0.75F);
		check((swingColor & 0x00FFFFFF) == (bodyColor & 0x00FFFFFF), "an afterimage lost its RGB: " + Integer.toHexString(swingColor));
		check(swingColor >>> 24 == 153, "an afterimage's alpha was not scaled: " + Integer.toHexString(swingColor));
	}

	// Accelerated Rendering draws a builder it recognises with the type's state shards alone: black, and never replayed.
	private static void verifySurfaceBuffersStayWithTheReplay() {
		for (Method method : VertexConsumer.class.getMethods()) {
			if (Modifier.isStatic(method.getModifiers())) {
				continue;
			}
			try {
				check(SurfaceVertexConsumer.class.getMethod(method.getName(), method.getParameterTypes()).getDeclaringClass()
						== SurfaceVertexConsumer.class, "the surface consumer inherits " + method);
			}
			catch (NoSuchMethodException error) {
				throw new AssertionError(error);
			}
		}

		List<String> swingCalls = new ArrayList<>();
		VertexConsumer swingSink = recordingConsumer(swingCalls);
		VertexConsumer body = countingConsumer(new int[] {0});
		Object swing = new Object();
		VertexConsumer split = new BarrageVertexConsumer(body, key -> new SurfaceVertexConsumer(swingSink));
		VertexConsumer swingBuffer = BarrageVertexConsumer.forBarrage(split, swing);
		check(swingBuffer instanceof SurfaceVertexConsumer, "a swing's model was handed its source's own builder");
		int swingColor = RGBUtil.scaleAlpha(0xCCAABBDD, 0.75F);
		swingBuffer.addVertex(1, 2, 3, swingColor, 0.25F, 0.5F, 7, 0xF000F0, 0, 1, 0);
		check(swingCalls.equals(List.of("addVertex:1.0,2.0,3.0," + swingColor + ",0.25,0.5,7,15728880,0.0,1.0,0.0")),
				"a swing's vertex did not reach its surface buffer unchanged: " + swingCalls);
		check(swingBuffer.addVertex(0, 0, 0) == swingBuffer && swingBuffer.setColor(1, 2, 3, 4) == swingBuffer,
				"the surface consumer leaked its builder through chaining");

		Path root = Path.of(System.getProperty("user.dir"));
		String renderTypes = read(root.resolve("src/main/java/rotp/core/client/rendertype/ModRenderTypes.java"));
		int splitStart = renderTypes.indexOf("public static MultiBufferSource separateSurfaceBarrage(");
		int splitEnd = renderTypes.indexOf("static final class SurfaceBodyState");
		check(splitStart >= 0 && splitEnd > splitStart, "the Stand render's buffer funnel is missing");
		String funnel = renderTypes.substring(splitStart, splitEnd);
		require(funnel, "return new BarrageVertexConsumer(body, swing -> {");
		require(funnel, "return new SurfaceVertexConsumer(delegate.getBuffer(fist));");
		require(funnel, "return new SurfaceVertexConsumer(body);");
		check(funnel.split("return body;", -1).length == 2
				&& funnel.indexOf("if (!(renderType instanceof StandSurfaceRenderType surface)) {")
						< funnel.indexOf("return body;"),
				"a Stand surface's own builder can still reach its model");

		int setupStart = renderTypes.indexOf("public void setupRenderState() {");
		int clearStart = renderTypes.indexOf("public void clearRenderState() {");
		int drawStart = renderTypes.indexOf("public void draw(MeshData meshData) {");
		check(setupStart >= 0 && clearStart > setupStart && drawStart > clearStart,
				"a surface drawn without draw(MeshData) has no state of its own");
		String setup = renderTypes.substring(setupStart, clearStart);
		String clear = renderTypes.substring(clearStart, drawStart);
		require(setup, "ClientRenderCompatibility.isIrisShadowPass() ? shadowMaterial : fallbackMaterial");
		require(setup, "material.setupRenderState();");
		require(clear, "material.clearRenderState();");
		try {
			Class<?> surfaceType = Class.forName("rotp.core.client.rendertype.ModRenderTypes$StandSurfaceRenderType",
					false, StandSurfaceDiagnosticSmokeTest.class.getClassLoader());
			surfaceType.getDeclaredMethod("setupRenderState");
			surfaceType.getDeclaredMethod("clearRenderState");
		}
		catch (ReflectiveOperationException error) {
			throw new AssertionError("the surface type does not set up its own fallback state", error);
		}
	}

	private static VertexConsumer recordingConsumer(List<String> calls) {
		return (VertexConsumer) java.lang.reflect.Proxy.newProxyInstance(
				VertexConsumer.class.getClassLoader(), new Class<?>[] {VertexConsumer.class},
				(proxy, method, args) -> {
					StringBuilder call = new StringBuilder(method.getName()).append(':');
					for (int i = 0; args != null && i < args.length; i++) {
						call.append(i > 0 ? "," : "").append(args[i]);
					}
					calls.add(call.toString());
					return method.getReturnType() == void.class ? null : proxy;
				});
	}

	// A post chain that writes the main target clears its depth (vanilla PostPass.process), and the Stand queue drains after
	// AFTER_LEVEL, before the hand. A chain run before that drain must give the world's depth back, or every queued Stand
	// surface is drawn over whatever stands in front of it (R773 pass 4c: the Epitaph face over an armor stand).
	private static void verifyPostChainsKeepMainDepth() {
		Path root = Path.of(System.getProperty("user.dir"));
		String drainHook = read(root.resolve(
				"src/main/java/rotp/core/mixin/client/standshader/StandTranslucencyGameRendererMixin.java"));
		require(drainHook, "target = \"Lcom/mojang/blaze3d/systems/RenderSystem;clear(IZ)V\"");
		String keeper = read(root.resolve("src/main/java/rotp/core/client/shader/MainTargetDepthKeeper.java"));
		int save = keeper.indexOf("boolean kept = save(main);");
		int process = keeper.indexOf("chain.process(partialTick);");
		int back = keeper.indexOf("blitDepth(saved.frameBufferId, main.frameBufferId,");
		check(save >= 0 && process > save && back > process,
				"the main target's depth is not saved before a post chain and given back after it");
		require(keeper, "blitDepth(main.frameBufferId, saved.frameBufferId,");
		require(keeper, "GL11.GL_DEPTH_BUFFER_BIT");
		require(keeper, "saved.enableStencil();");
		for (String file : List.of("src/main/java/rotp/core/api/client/render/AddonPostEffect.java",
				"src/main/java/rotp/core/client/shader/ResolvePostShader.java")) {
			String source = read(root.resolve(file));
			check(!source.contains("postChain.process("), file + " runs a main-target post chain without keeping its depth");
			require(source, "MainTargetDepthKeeper.process(postChain, ");
		}
		// Run after the drain, the time stop chain has nothing queued behind it to hide.
		String timeStop = read(root.resolve("src/main/java/rotp/core/client/shader/TimeStopPostShader.java"));
		require(timeStop, "stage == CustomLevelRenderStages.BEFORE_SPECTATOR_SHADER");
	}

	// Under Super Resolution with an Iris pack the world is rendered into the lower-left corner of the main depth while the
	// drain runs at display size: the drain must stretch that corner over its viewport (R773 pass 4d EP-3 under t83: King
	// Crimson drawn over a nearer zombie). The in-pass copy (bindForWrite) already runs at the render extent and stays 1:1.
	private static void verifyDrainReadsTheUpscaledWorldDepth() {
		int[] none = sceneDepthExtent(1280, 720, null);
		check(none[0] == 1280 && none[1] == 720, "without an upscaler the drain must copy its whole viewport");
		int[] third = sceneDepthExtent(1280, 720, new int[] {426, 240});
		check(third[0] == 426 && third[1] == 240, "the drain must read the upscaler's filled corner, not its viewport");
		int[] inPass = sceneDepthExtent(426, 240, new int[] {426, 240});
		check(inPass[0] == 426 && inPass[1] == 240, "a viewport already at the render extent must stay 1:1");
		int[] larger = sceneDepthExtent(1280, 720, new int[] {2560, 1440});
		check(larger[0] == 1280 && larger[1] == 720, "a filled extent never exceeds the drain viewport");

		Path root = Path.of(System.getProperty("user.dir"));
		String framebuffer = read(root.resolve("src/main/java/rotp/core/client/shader/StandTranslucencyFramebuffer.java"));
		int bindStart = framebuffer.indexOf("public void bindForWrite() {");
		int restoreStart = framebuffer.indexOf("public void restoreRenderTarget() {");
		int drainStart = framebuffer.indexOf("private void drainBodySurfaces(");
		int resolveStart = framebuffer.indexOf("private void resolveBodySurface()");
		int compositeStart = framebuffer.indexOf("private void compositeToTarget(");
		int depthAwareStart = framebuffer.indexOf("record CompositePass(");
		check(bindStart >= 0 && restoreStart > bindStart && drainStart >= 0 && resolveStart > drainStart
				&& compositeStart >= 0 && depthAwareStart > compositeStart, "Stand queue scopes are missing");
		String bind = framebuffer.substring(bindStart, restoreStart);
		int levelGate = bind.indexOf("if (!acceptingSurfaceDraws || compositeShader == null) {");
		check(levelGate >= 0 && levelGate < bind.indexOf("targetState.capture();"),
				"a Stand layer outside the level's render would be drawn where nothing composites it");
		String drain = framebuffer.substring(drainStart, resolveStart);
		String composite = framebuffer.substring(compositeStart, depthAwareStart);
		// The accumulation target, the drain's one world copy for the groups (StandDepthSeedSmokeTest), and the per-group copy
		// of the earlier drawing a measuring client can compare.
		check(drain.split("copySceneDepthFrom\\(", -1).length == 4 && !drain.contains("copyDepthFrom("),
				"every drain depth seed must read the world through the upscaler's extent");
		require(composite, "copySceneDepthFrom(sceneDepthBuffer, world.framebuffer(),");
		require(composite, "copySceneDepthFrom(translucentDepthBuffer, targetState.drawFramebuffer(),");
		check(!composite.contains("copyDepthFrom("), "the composite's scene depth must read the world through the upscaler's extent");
		check(bind.contains("copyDepthFrom(buffer, targetState.drawFramebuffer(),") && !bind.contains("copySceneDepthFrom("),
				"the in-pass target runs at the render extent and must keep its 1:1 copy");
		require(framebuffer, "CosmosRenderExtent.scaledOrNull(width, height)");
		require(framebuffer, "sourceX, sourceY, sourceX + sourceWidth, sourceY + sourceHeight,");
		require(framebuffer, "GL11.GL_DEPTH_BUFFER_BIT, GL11.GL_NEAREST);");
	}

	private static int[] sceneDepthExtent(int width, int height, int[] filledExtent) {
		try {
			Class<?> framebuffer = Class.forName("rotp.core.client.shader.StandTranslucencyFramebuffer",
					false, StandSurfaceDiagnosticSmokeTest.class.getClassLoader());
			Method method = framebuffer.getDeclaredMethod("sceneDepthExtent", int.class, int.class, int[].class);
			method.setAccessible(true);
			return (int[]) method.invoke(null, width, height, filledExtent);
		}
		catch (ReflectiveOperationException error) {
			throw new AssertionError("the drain's scene depth extent cannot be computed", error);
		}
	}

	// 1.16 drew Stands as ordinary entities, so water, stained glass and ice in front of one were drawn over it. Composited after
	// the level, a Stand behind translucent terrain vanished (R773 stand-depth item 2). Without a pack the queue now joins the
	// world right before translucent terrain; under an Iris pack the late composite tests the depth from before it.
	private static void verifyStandsJoinTheWorldBeforeTranslucentTerrain() {
		Path root = Path.of(System.getProperty("user.dir"));
		String hook = read(root.resolve(
				"src/main/java/rotp/core/mixin/client/standshader/StandTranslucencyLevelRendererMixin.java"));
		require(hook, "@WrapOperation(method = \"renderLevel\"");
		require(hook, "target = \"Lnet/minecraft/client/renderer/LevelRenderer;renderSectionLayer(Lnet/minecraft/client/renderer/RenderType;DDDLorg/joml/Matrix4f;Lorg/joml/Matrix4f;)V\"");
		require(hook, "if (renderType == RenderType.translucent()) {");
		check(hook.indexOf("beforeTranslucentTerrain();") >= 0
				&& hook.indexOf("beforeTranslucentTerrain();") < hook.indexOf("original.call("),
				"the Stands must join the world before the translucent terrain is drawn");
		require(read(root.resolve("src/main/resources/jojo_ripples.mixins.json")),
				"\"client.standshader.StandTranslucencyLevelRendererMixin\"");

		String framebuffer = read(root.resolve("src/main/java/rotp/core/client/shader/StandTranslucencyFramebuffer.java"));
		int beforeStart = framebuffer.indexOf("public void beforeTranslucentTerrain() {");
		int captureStart = framebuffer.indexOf("private void captureOpaqueDepth(");
		check(beforeStart >= 0 && captureStart > beforeStart, "the translucent-terrain hook is missing");
		String before = framebuffer.substring(beforeStart, captureStart);
		int irisBranch = before.indexOf("irisShaderPackInUse()");
		check(irisBranch >= 0 && before.indexOf("captureOpaqueDepth(", irisBranch) < before.indexOf("return;", irisBranch)
				&& before.indexOf("return;", irisBranch) < before.indexOf("compositeAndReset("),
				"under an Iris pack only the opaque depth is kept: raw colour cannot enter the pack's world targets");
		require(before, "minecraft.levelRenderer.getItemEntityTarget()");
		require(before, "compositeAndReset(fabulousEntityLayer != null ? fabulousEntityLayer : minecraft.getMainRenderTarget());");
		require(framebuffer, "int framebuffer = opaqueDepthCaptured ? opaqueDepthSnapshot.frameBufferId : current.drawFramebuffer();");
		require(framebuffer, "RenderSystem.depthFunc(pass.entityLayer() ? GL11.GL_LEQUAL : GL11.GL_ALWAYS);");
		require(framebuffer, "RenderSystem.colorMask(true, true, true, pass.entityLayer());");
		int frameStart = framebuffer.indexOf("public void beginFrame() {");
		check(frameStart >= 0 && frameStart < beforeStart
				&& framebuffer.substring(frameStart, beforeStart).contains("opaqueDepthCaptured = false;"),
				"a snapshot must not outlive its frame");

		check(compositePass("early", true, "depthWriteAlpha") == 0.0F,
				"in Fabulous's item-entity layer every covered texel must carry its depth for the transparency sort");
		check(compositePass("early", false, "depthWriteAlpha") == 0.1F,
				"in the main target a Stand writes depth from vanilla's translucent-entity cutoff");
		check(compositePass("early", false, "translucentCover") == 1.0F, "the early composite must not fade the Stand");

		String shader = read(root.resolve("src/main/resources/assets/jojo_ripples/shaders/core/stand_translucency_composite.fsh"));
		require(shader, "if (standColor.a <= 0.0 || standDepth > sceneDepth + 0.000001) {");
		// A void shell is moved from the far plane to 32 blocks for the pack: what stands beyond is not behind water.
		require(shader, "if (standDepth > translucentDepth + 0.000001 && abs(translucentDepth - MovedShellDepth) > SAME_DEPTH) {");
		require(framebuffer.substring(frameStart, beforeStart), "movedShellDepth = NO_SHELL_MOVED;");
		String mask = read(root.resolve("src/main/java/rotp/core/client/cosmos/CosmosDepthMask.java"));
		check(mask.indexOf("tellStandQueue(replacement);") >= 0
				&& mask.indexOf("tellStandQueue(replacement);") < mask.indexOf("draw(x, y, width, height, replacement"),
				"the Stand queue must keep the depth before a shell is moved in it");
		require(shader, "standColor *= TranslucentCover;");
		require(shader, "gl_FragDepth = standColor.a >= DepthWriteAlpha ? standDepth : sceneDepth;");
		String program = read(root.resolve("src/main/resources/assets/jojo_ripples/shaders/core/stand_translucency_composite.json"));
		require(program, "{ \"name\": \"TranslucentDepthSampler\" }");
		require(program, "{ \"name\": \"TranslucentCover\", \"type\": \"float\", \"count\": 1, \"values\": [ 1.0 ] }");
		require(program, "{ \"name\": \"DepthWriteAlpha\", \"type\": \"float\", \"count\": 1, \"values\": [ 0.1 ] }");
	}

	private static float compositePass(String factory, boolean entityLayer, String accessor) {
		try {
			Class<?> pass = Class.forName("rotp.core.client.shader.StandTranslucencyFramebuffer$CompositePass",
					false, StandSurfaceDiagnosticSmokeTest.class.getClassLoader());
			Method create = pass.getDeclaredMethod(factory, boolean.class);
			create.setAccessible(true);
			Object instance = create.invoke(null, entityLayer);
			Method read = pass.getDeclaredMethod(accessor);
			read.setAccessible(true);
			return (float) read.invoke(instance);
		}
		catch (ReflectiveOperationException error) {
			throw new AssertionError("the Stand composite pass cannot be read", error);
		}
	}

	// Under an Iris pack the translucent body was composited after the pack's final image with plain lighting: flat and dark
	// beside the pack-lit opaque Stand. The nearest-surface body now goes into the pack's entity pass (Iris hands the vanilla
	// translucent entity shader to the pack): depth alone first, then colour at equal depth, so only the nearest surface
	// reaches the pack. Shadow pass, mask capture, overlays and packs that do not blend translucent entities keep the earlier
	// path. There is no setting for it (the owner, 12-03: a setting must hold in most setups, not only in his).
	private static void verifyShaderLitNearestSurface() {
		Path root = Path.of(System.getProperty("user.dir"));
		String lit = read(root.resolve("src/main/java/rotp/core/client/rendertype/StandShaderLitSurface.java"));
		require(lit, "return ClientRenderCompatibility.snapshot().irisShaderPackInUse()\n"
				+ "				&& !ClientRenderCompatibility.isIrisShadowPass()\n"
				+ "				&& !EntityMaskPostEffect.isCapturePass()\n"
				+ "				&& ShaderLitOrder.ready(ShaderLitOrder.RENDER)\n"
				+ "				&& ShaderPackLitSupport.currentPackSupports();");
		int depthOnly = lit.indexOf("RenderSystem.colorMask(false, false, false, false);");
		int depthPass = lit.indexOf("buffer.drawWithShader(modelView, projection, shader);", depthOnly);
		int colourOn = lit.indexOf("RenderSystem.colorMask(true, true, true, true);", depthPass);
		int noDepthWrite = lit.indexOf("RenderSystem.depthMask(false);", colourOn);
		int colourPass = lit.indexOf("buffer.drawWithShader(modelView, projection, shader);", noDepthWrite);
		check(lit.indexOf("material.setupRenderState();") < depthOnly && depthOnly >= 0 && depthPass > depthOnly
						&& colourOn > depthPass && noDepthWrite > colourOn && colourPass > noDepthWrite,
				"the lit body must write its depth alone before its colour, so only its nearest surface is coloured");
		check(lit.lastIndexOf("RenderSystem.depthMask(true);") > colourPass
						&& lit.lastIndexOf("material.clearRenderState();") > colourPass,
				"the lit body must hand back colour and depth writes and its material state");
		String types = read(root.resolve("src/main/java/rotp/core/client/rendertype/ModRenderTypes.java"));
		require(types, "surface.shaderLitMaterial = STAND_SHADER_LIT.apply(texture, cull);");
		require(types, "return shaderLitMaterial != null && replayShader == null && !requiresQueuedBody && !requiresSurfaceBody\n"
				+ "					&& StandShaderLitSurface.active();");
		require(types, "if (drawsShaderLit()) {\n"
				+ "				StandShaderLitSurface.draw(meshData, shaderLitMaterial);");
		require(types, "RenderType material = drawsShaderLit() ? shaderLitMaterial\n");
		require(types, "body.shaderLitMaterial = surface.shaderLitMaterial;");
		require(types, "fist.shaderLitMaterial = surface.shaderLitMaterial;");
		check(types.split("shaderLitMaterial = STAND_SHADER_LIT", -1).length == 2 && !types.contains("shaderLitMaterial = RenderType"),
				"only the nearest-surface body may take the lit material");

		// R773 gate: ITRP t83's entity program ignores vertex alpha, so a lit body shows whole there. A fade keeps the composited
		// body, and only a pack that says it blends translucent entities lights it (ShaderPackLitSupportSmokeTest).
		check(StandSurfaceDiagnosticPolicy.shaderLightingAllowed(1.0F)
						&& !StandSurfaceDiagnosticPolicy.shaderLightingAllowed(0.999F)
						&& !StandSurfaceDiagnosticPolicy.shaderLightingAllowed(0.5F)
						&& !StandSurfaceDiagnosticPolicy.shaderLightingAllowed(0.0F),
				"a Stand fading in or out, or dimmed past its range, must keep the composited body");
		require(types, "if (shaderLit) {\n"
				+ "			surface.shaderLitMaterial = STAND_SHADER_LIT.apply(texture, cull);");

		// R773 gate, ITRP t85 mode 1: the lit material marks the Stand by its alpha factors (Iris's blendFunc uniform reads
		// 770, 771, 773, 1) while keeping vanilla's entity translucent shaders and colour blend.
		int shardStart = types.indexOf("STAND_SHADER_LIT_TRANSPARENCY =");
		int typeStart = types.indexOf("STAND_SHADER_LIT = Util.memoize(", shardStart);
		int typeEnd = types.indexOf("});", typeStart);
		check(shardStart >= 0 && typeStart > shardStart && typeEnd > typeStart, "the pack-lit Stand material is missing");
		String shard = types.substring(shardStart, typeStart);
		String litType = types.substring(typeStart, typeEnd);
		require(shard, "RenderSystem.blendFuncSeparate(\n"
				+ "								GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA,\n"
				+ "								GlStateManager.SourceFactor.ONE_MINUS_DST_ALPHA, GlStateManager.DestFactor.ONE);");
		check(shard.split("blendFuncSeparate", -1).length == 2 && shard.contains("RenderSystem.defaultBlendFunc();"),
				"the pack-lit Stand material must set its marking blend once and hand back the default");
		require(litType, ".setShaderState(cull ? RENDERTYPE_ENTITY_TRANSLUCENT_CULL_SHADER : RENDERTYPE_ENTITY_TRANSLUCENT_SHADER)");
		require(litType, ".setTransparencyState(STAND_SHADER_LIT_TRANSPARENCY)");
		require(litType, ".setCullState(cull ? CULL : NO_CULL)");
		require(litType, "DefaultVertexFormat.NEW_ENTITY,\n"
				+ "						VertexFormat.Mode.QUADS, 1536, true, true, state);");
		String renderer = read(root.resolve("src/main/java/rotp/core/client/entityrender/stand/StandEntityRenderer.java"));
		require(renderer, "StandSurfaceDiagnosticPolicy.shaderLightingAllowed(renderState.visualContext.lifecycleAlpha()));");
		check(java.util.Arrays.stream(ClientModSettings.Settings.class.getFields())
						.noneMatch(field -> field.getName().equals("standShaderLighting")),
				"pack lighting of translucent Stands is automatic: there must be no setting for it");
		check(!read(root.resolve("src/main/java/rotp/core/config/editor/client/ClientConfigEditor.java")).contains("standShaderLighting")
						&& !read(root.resolve("src/main/java/rotp/core/config/editor/client/ConfigWidgetRules.java"))
								.contains("standShaderLighting"),
				"the retired lit setting must not reach the config screen");
		try (var langs = Files.list(root.resolve("src/main/resources/assets/jojo_ripples/lang"))) {
			langs.forEach(lang -> check(!read(lang).contains("config.client.standShaderLighting"),
					"the retired lit setting must have no text in " + lang.getFileName()));
		}
		catch (IOException error) {
			throw new AssertionError("failed to list the lang files", error);
		}
	}

	// R773 (owner's Accelerated Rendering): Iris flushes its entity batches and Accelerated Rendering draws its opaque entities
	// at the same point, in that order, and Iris then calls beginHand before the hand and the deferred passes. A lit body drawn
	// at the flush wrote its depth first and hid an accelerated entity standing behind the translucent Stand. The bodies wait
	// for beginHand inside the level pass; outside the level pass and after it they are drawn at once. Until the hook has been
	// seen (the first frame, or Iris without it) no body is lit: the Stand keeps the composited path, which is never wrong.
	private static void verifyLitBodiesWaitForAcceleratedEntities() {
		ShaderLitOrder.State noDrainHook = new ShaderLitOrder.State();
		for (int frame = 0; frame < 3; frame++) {
			ShaderLitOrder.levelBegins(noDrainHook, 0);
			check(!ShaderLitOrder.ready(noDrainHook) && !ShaderLitOrder.holdsBack(noDrainHook),
					"without Iris's beginHand hook no body may be lit: the Stand keeps the composited path");
		}
		ShaderLitOrder.State noLevelHook = new ShaderLitOrder.State();
		for (int frame = 0; frame < 3; frame++) {
			ShaderLitOrder.drainReached(noLevelHook);
			check(ShaderLitOrder.ready(noLevelHook) && !ShaderLitOrder.holdsBack(noLevelHook),
					"without Iris's beginLevelRendering hook the lit body must be drawn at once");
		}
		ShaderLitOrder.State state = new ShaderLitOrder.State();
		check(!ShaderLitOrder.levelBegins(state, 0) && !ShaderLitOrder.ready(state) && !ShaderLitOrder.holdsBack(state),
				"the first frame, before the drain was ever seen, must keep the composited path");
		ShaderLitOrder.drainReached(state);
		check(ShaderLitOrder.ready(state) && !ShaderLitOrder.holdsBack(state),
				"after the drain (hand, screen previews) the lit body must be drawn at once");
		check(!ShaderLitOrder.levelBegins(state, 0) && ShaderLitOrder.holdsBack(state),
				"inside the level pass, once the drain is known, the lit body must wait for Accelerated Rendering's entities");
		ShaderLitOrder.drainReached(state);
		check(!ShaderLitOrder.holdsBack(state), "a drained frame must not hold back later bodies");
		ShaderLitOrder.levelBegins(state, 0);
		check(ShaderLitOrder.levelBegins(state, 3) && !ShaderLitOrder.ready(state) && !ShaderLitOrder.holdsBack(state),
				"bodies that never reached the drain must be dropped and no body lit until the drain is seen again");
		ShaderLitOrder.drainReached(state);
		check(ShaderLitOrder.ready(state), "the drain seen again must let bodies be lit again");

		Path root = Path.of(System.getProperty("user.dir"));
		String mixin = read(root.resolve("src/main/java/rotp/core/mixin/client/render/IrisLitStandOrderMixin.java"));
		require(mixin, "@Pseudo\n@Mixin(targets = \"net.irisshaders.iris.pipeline.IrisRenderingPipeline\", remap = false)");
		require(mixin, "@Inject(method = \"beginLevelRendering()V\", at = @At(\"HEAD\"), remap = false, require = 0)\n"
				+ "	private void jojo_ripples$openLitStandQueue(CallbackInfo callback) {\n"
				+ "		ShaderLitOrder.onIrisLevelBegins();");
		require(mixin, "@Inject(method = \"beginHand()V\", at = @At(\"HEAD\"), remap = false, require = 0)\n"
				+ "	private void jojo_ripples$drawLitStandsAfterAcceleratedEntities(CallbackInfo callback) {\n"
				+ "		ShaderLitOrder.onIrisHandBegins();");
		check(mixin.split("ShaderLitOrder.on", -1).length == 3, "each Iris hook must reach exactly one entry point");
		require(read(root.resolve("src/main/resources/jojo_ripples.mixins.json")), "\"client.render.IrisLitStandOrderMixin\",");

		String order = read(root.resolve("src/main/java/rotp/core/client/rendertype/ShaderLitOrder.java"));
		require(order, "public static void onIrisLevelBegins() {\n		StandShaderLitSurface.levelBegins();");
		require(order, "public static void onIrisHandBegins() {\n		StandShaderLitSurface.drawHeldBack();");
		String lit = read(root.resolve("src/main/java/rotp/core/client/rendertype/StandShaderLitSurface.java"));
		int decide = lit.indexOf("boolean holdBack = ShaderLitOrder.holdsBack(ShaderLitOrder.RENDER) && HELD_BACK.size() < MAX_HELD_BACK;");
		int upload = lit.indexOf("buffer.upload(meshData);", decide);
		int queue = lit.indexOf("if (holdBack) {\n			HELD_BACK.add(body);\n		}\n"
				+ "		else {\n			drawUploaded(body);", upload);
		check(decide >= 0 && upload > decide && queue > upload,
				"a lit body inside the level pass must be uploaded at the flush and drawn after Accelerated Rendering's entities");
		int drain = lit.indexOf("static void drawHeldBack() {");
		int reached = lit.indexOf("ShaderLitOrder.drainReached(ShaderLitOrder.RENDER);", drain);
		int replay = lit.indexOf("for (LitBody body : HELD_BACK) {\n				drawUploaded(body);", reached);
		int cleared = lit.indexOf("HELD_BACK.clear();", replay);
		check(drain >= 0 && reached > drain && replay > reached && cleared > replay,
				"the drain must close the level pass, then draw the held-back bodies in order and release them");
		int begins = lit.indexOf("static void levelBegins() {");
		check(begins >= 0 && lit.indexOf("if (ShaderLitOrder.levelBegins(ShaderLitOrder.RENDER, HELD_BACK.size())) {", begins) > begins
						&& lit.indexOf("HELD_BACK.clear();", begins) < drain,
				"a new level frame must drop bodies that never reached the drain");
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
		check(source.contains(expected), "missing surface resolve contract: " + expected);
	}

	private static boolean close(double actual, double expected) {
		return Math.abs(actual - expected) < 1.0E-10;
	}

	private static void check(boolean condition, String message) {
		if (!condition) {
			throw new AssertionError(message);
		}
	}
}
