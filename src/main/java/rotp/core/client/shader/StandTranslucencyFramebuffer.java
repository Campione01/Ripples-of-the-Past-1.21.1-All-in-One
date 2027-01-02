package rotp.core.client.shader;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import javax.annotation.Nullable;

import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;

import rotp.core.api.client.render.ClientRenderCompatibility;
import rotp.core.api.client.render.EntityMaskPostEffect;
import rotp.core.client.cosmos.CosmosRenderExtent;
import rotp.core.client.shader.core.RenderTargetState;
import rotp.core.client.shader.core.RotpShader;
import rotp.core.core.JojoMod;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.VertexFormat;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.server.packs.resources.ResourceManager;
import net.neoforged.neoforge.client.GlStateBackup;
import net.neoforged.neoforge.client.event.RegisterShadersEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

public final class StandTranslucencyFramebuffer extends RotpShader {
	/** Share of a Stand left visible behind translucent terrain under an Iris pack, where the pack's water cannot be redrawn over it. */
	static final float IRIS_TRANSLUCENT_COVER = 0.5F;
	/** Coverage from which a Stand writes its depth into the main target, as vanilla's translucent entities discard below 0.1. */
	static final float MAIN_DEPTH_WRITE_ALPHA = 0.1F;
	private static final float NO_SHELL_MOVED = -1.0F;
	private static final GpuSectionTimer COMPOSITE_TIMER = new GpuSectionTimer("stand_translucency_composite");

	private final RenderTarget buffer;
	private final RenderTarget sceneDepthBuffer;
	private final RenderTargetState targetState = new RenderTargetState();
	private final RenderTargetState surfaceTargetState = new RenderTargetState();
	private RenderTarget surfaceBuffer;
	private RenderTarget translucentDepthBuffer;
	private RenderTarget opaqueDepthSnapshot;
	/** The world's depth, copied once per drain: each group's scratch takes its depth from here, within its screen box. */
	private RenderTarget seedDepth;
	private ShaderInstance compositeShader;
	private ShaderInstance surfaceResolveShader;
	private ShaderInstance depthSeedShader;
	private final List<StandSurfaceDraw> pendingSurfaces = new ArrayList<>();
	private boolean preparedThisFrame;
	private boolean usedThisFrame;
	private boolean restoreIrisWorldTarget;
	private boolean acceptingSurfaceDraws;
	private boolean opaqueDepthCaptured;
	/** Where a void shell stands in the world's depth since it was moved in this frame; {@link #NO_SHELL_MOVED} if none was. */
	private float movedShellDepth = NO_SHELL_MOVED;

	public StandTranslucencyFramebuffer(Minecraft minecraft) {
		buffer = createMainTargetBuffer(minecraft);
		sceneDepthBuffer = createMainTargetBuffer(minecraft);
	}

	@Override
	public void loadPostShader(ResourceManager resourceManager) {}

	@Override
	public void loadCoreShaders(RegisterShadersEvent event) {
		ModShaders.loadPrivateTargetCoreShader(event, JojoMod.resLoc("stand_translucency_composite"),
				DefaultVertexFormat.BLIT_SCREEN, shader -> compositeShader = shader);
		ModShaders.loadPrivateTargetCoreShader(event, JojoMod.resLoc("stand_surface_resolve"),
				DefaultVertexFormat.BLIT_SCREEN, shader -> surfaceResolveShader = shader);
		ModShaders.loadPrivateTargetCoreShader(event, JojoMod.resLoc("stand_depth_seed"),
				DefaultVertexFormat.BLIT_SCREEN, shader -> depthSeedShader = shader);
	}

	@Override
	public void resize(int width, int height) {
		acceptingSurfaceDraws = false;
		preparedThisFrame = false;
	}

	@Override
	public void close() {
		acceptingSurfaceDraws = false;
		clearPendingSurfaces();
		buffer.destroyBuffers();
		sceneDepthBuffer.destroyBuffers();
		if (surfaceBuffer != null) {
			surfaceBuffer.destroyBuffers();
			surfaceBuffer = null;
		}
		if (translucentDepthBuffer != null) {
			translucentDepthBuffer.destroyBuffers();
			translucentDepthBuffer = null;
		}
		if (opaqueDepthSnapshot != null) {
			opaqueDepthSnapshot.destroyBuffers();
			opaqueDepthSnapshot = null;
		}
		if (seedDepth != null) {
			seedDepth.destroyBuffers();
			seedDepth = null;
		}
		opaqueDepthCaptured = false;
	}

	public void beginFrame() {
		clearPendingSurfaces();
		StandParticleBatch.dropLevelParticles();
		acceptingSurfaceDraws = true;
		preparedThisFrame = false;
		usedThisFrame = false;
		restoreIrisWorldTarget = false;
		opaqueDepthCaptured = false;
		movedShellDepth = NO_SHELL_MOVED;
	}

	/**
	 * Called just before the level's translucent terrain. Without a shader pack the queued Stands join the world here, as
	 * vanilla's entities do: water, stained glass and ice are then drawn over them and blended, while opaque blocks and nearer
	 * entities already in the depth hide them. Fabulous keeps translucent entities in its item-entity layer and sorts that layer
	 * against translucent terrain, so the Stands go there. An Iris pack owns its world targets: the Stands stay composited after
	 * its final image, and only the depth from before translucent terrain is kept to tell what lies behind it.
	 */
	public void beforeTranslucentTerrain() {
		if (!usedThisFrame || compositeShader == null || EntityMaskPostEffect.isCapturePass()) {
			return;
		}
		Minecraft minecraft = Minecraft.getInstance();
		if (ClientRenderCompatibility.snapshot().irisShaderPackInUse()) {
			captureOpaqueDepth(minecraft.getMainRenderTarget());
			return;
		}
		RenderTarget fabulousEntityLayer = minecraft.levelRenderer.getItemEntityTarget();
		compositeAndReset(fabulousEntityLayer != null ? fabulousEntityLayer : minecraft.getMainRenderTarget());
	}

	/**
	 * Called just before an effect moves its void shell in the world's depth from the far plane to a plain distance, for the
	 * shader pack's sake. To the late composite the shell stays where it was, or whatever stands beyond that distance would be
	 * hidden by it, or half hidden as by water.
	 */
	public void beforeShellDepthMoves(float movedTo) {
		if (!acceptingSurfaceDraws || EntityMaskPostEffect.isCapturePass()) {
			return;
		}
		movedShellDepth = movedTo;
		if (!usedThisFrame || opaqueDepthCaptured) {
			return;
		}
		// No Stand was queued before the translucent terrain, so nobody has kept the depth yet.
		RenderTargetState bound = new RenderTargetState();
		bound.capture();
		try {
			captureOpaqueDepth(Minecraft.getInstance().getMainRenderTarget());
		}
		finally {
			bound.restore();
		}
	}

	private void captureOpaqueDepth(RenderTarget main) {
		if (!main.useDepth || main.width <= 0 || main.height <= 0) {
			return;
		}
		if (opaqueDepthSnapshot == null) {
			opaqueDepthSnapshot = createMainTargetBuffer(Minecraft.getInstance());
		}
		ensureSize(opaqueDepthSnapshot, main.width, main.height);
		// A depth blit needs the same format on both sides: with a stencil the main target's depth is combined with it.
		if (main.isStencilEnabled() && !opaqueDepthSnapshot.isStencilEnabled()) {
			opaqueDepthSnapshot.enableStencil();
		}
		copyDepthFrom(opaqueDepthSnapshot, main.frameBufferId, 0, 0, main.width, main.height);
		opaqueDepthCaptured = true;
	}

	/**
	 * Binds the Stand target for a draw the queue does not take. Outside the level's render, as for a player's figure in a
	 * screen, nothing would composite it: the draw then stays on the target that is bound. {@link #restoreRenderTarget} takes
	 * back exactly what was bound here, whatever has changed since.
	 */
	public void bindForWrite() {
		if (!acceptingSurfaceDraws || compositeShader == null) {
			return;
		}
		targetState.capture();
		restoreIrisWorldTarget = ClientRenderCompatibility.snapshot().irisShaderPackInUse()
				&& !EntityMaskPostEffect.isCapturePass();
		int width = Math.max(1, targetState.viewportWidth());
		int height = Math.max(1, targetState.viewportHeight());
		if (ensureSize(buffer, width, height)) {
			preparedThisFrame = false;
		}
		if (!preparedThisFrame) {
			buffer.clear(Minecraft.ON_OSX);
			copyDepthFrom(buffer, targetState.drawFramebuffer(), targetState.viewportX(), targetState.viewportY(), width, height);
			preparedThisFrame = true;
		}
		buffer.bindWrite(true);
		usedThisFrame = true;
	}

	public void restoreRenderTarget() {
		if (restoreIrisWorldTarget) {
			targetState.restoreAfterLogicalMainTarget(Minecraft.getInstance().getMainRenderTarget());
		}
		else {
			targetState.restore();
		}
		restoreIrisWorldTarget = false;
	}

	/** Whether the level is being drawn, a shader pack's shadow map within it too, and not a figure on a screen. */
	public boolean drawsLevel() {
		return acceptingSurfaceDraws;
	}

	public boolean canResolveBodySurface() {
		return acceptingSurfaceDraws && compositeShader != null && surfaceResolveShader != null;
	}

	public void drawBodySurface(MeshData meshData, RenderType surfaceMaterial,
			double viewDepth, int ownerId, Object groupKey, int emissionOrder, boolean bodyPass) {
		drawStandSurface(meshData, surfaceMaterial, ModShaders.getInstance().coreStandTranslucent,
				viewDepth, ownerId, groupKey, emissionOrder, bodyPass);
	}

	/** A surface drawn with a queue program whose vertex stage places it as vanilla's entity vertex stage does. */
	public void drawStandSurface(MeshData meshData, RenderType surfaceMaterial, ShaderInstance program,
			double viewDepth, int ownerId, Object groupKey, int emissionOrder, boolean bodyPass) {
		queueBodySurface(meshData, surfaceMaterial, program, true,
				viewDepth, ownerId, groupKey, emissionOrder, bodyPass);
	}

	/** An overlay replayed with its own shader, whose vertex stage may place it anywhere: its group keeps the whole target. */
	public void drawBodySurface(MeshData meshData, RenderType surfaceMaterial, ShaderInstance replayShader,
			double viewDepth, int ownerId, Object groupKey, int emissionOrder, boolean bodyPass) {
		queueBodySurface(meshData, surfaceMaterial, replayShader, false,
				viewDepth, ownerId, groupKey, emissionOrder, bodyPass);
	}

	/**
	 * Consumes the mesh: a Stand's barrage fists of one material, each run queued as its own surface in its own group, as
	 * separate fist meshes were, but uploaded once.
	 */
	public void drawBodySurfaceRanges(MeshData meshData, RenderType surfaceMaterial, double viewDepth, int ownerId,
			int emissionOrder, boolean bodyPass, List<SurfaceRange> ranges) {
		drawBodySurfaceRanges(meshData, surfaceMaterial, ModShaders.getInstance().coreStandTranslucent, viewDepth, ownerId,
				emissionOrder, bodyPass, ranges);
	}

	/** The same, drawn with a queue program whose vertex stage places it as vanilla's entity vertex stage does. */
	public void drawBodySurfaceRanges(MeshData meshData, RenderType surfaceMaterial, ShaderInstance program, double viewDepth,
			int ownerId, int emissionOrder, boolean bodyPass, List<SurfaceRange> ranges) {
		RenderSystem.assertOnRenderThread();
		List<StandSurfaceDraw> draws = StandSurfaceDraw.captureRanges(meshData, surfaceMaterial,
				program, viewDepth, ownerId, emissionOrder, bodyPass, ranges);
		int queued = 0;
		try {
			for (StandSurfaceDraw draw : draws) {
				pendingSurfaces.add(draw);
				queued++;
			}
			usedThisFrame = true;
		}
		catch (Throwable error) {
			// Queued ones close with the queue; the rest still hold the shared upload.
			for (int i = queued; i < draws.size(); i++) {
				try {
					draws.get(i).close();
				}
				catch (Throwable closeFailure) {
					error.addSuppressed(closeFailure);
				}
			}
			throw error;
		}
	}

	/**
	 * Consumes the mesh: quads that are each a surface of their own (particles), ordered among the other surfaces by their own
	 * depth, as a surface per quad was, but uploaded once and sharing scratch passes.
	 */
	public void drawQuadSurfaces(MeshData meshData, RenderType surfaceMaterial, ShaderInstance program,
			ByteBufferBuilder indexStorage) {
		StandSurfaceDraw draw = StandSurfaceDraw.captureQuads(meshData, surfaceMaterial, program, indexStorage);
		try {
			pendingSurfaces.add(draw);
			usedThisFrame = true;
		}
		catch (Throwable error) {
			draw.close();
			throw error;
		}
	}

	private void queueBodySurface(MeshData meshData, RenderType surfaceMaterial, ShaderInstance replayShader,
			boolean knownTransform, double viewDepth, int ownerId, Object groupKey, int emissionOrder, boolean bodyPass) {
		try (meshData) {
			RenderSystem.assertOnRenderThread();
			StandSurfaceDraw draw = StandSurfaceDraw.capture(meshData, surfaceMaterial,
					replayShader, viewDepth, ownerId, groupKey, emissionOrder, bodyPass, knownTransform);
			try {
				pendingSurfaces.add(draw);
				usedThisFrame = true;
			}
			catch (Throwable error) {
				draw.close();
				throw error;
			}
		}
	}

	/**
	 * @param earlyWorld the main target when the Stands join the world before translucent terrain, where the bound target is
	 *        not the world's (Fabulous has just bound the default framebuffer); null for the late drain
	 */
	private void drainBodySurfaces(@Nullable RenderTarget earlyWorld) {
		if (pendingSurfaces.isEmpty()) {
			return;
		}
		Map<Object, List<StandSurfaceDraw>> drawsByGroup = new LinkedHashMap<>();
		for (StandSurfaceDraw draw : pendingSurfaces) {
			drawsByGroup.computeIfAbsent(draw.groupKey(), key -> new ArrayList<>()).add(draw);
		}
		List<List<StandSurfaceDraw>> groups = new ArrayList<>(drawsByGroup.values());
		Comparator<StandSurfaceDraw> withinHalf = Comparator.comparing(StandSurfaceDraw::bodyPass).reversed()
				.thenComparingInt(StandSurfaceDraw::emissionOrder);
		groups.forEach(group -> group.sort(Comparator.comparing(StandSurfaceDraw::inSecondHalf).thenComparing(withinHalf)));
		groups.sort((left, right) -> StandSurfaceDraw.compareBackToFront(
				left.getFirst().viewDepth(), left.getFirst().ownerId(),
				right.getFirst().viewDepth(), right.getFirst().ownerId()));
		groups = SurfacePasses.plan(groups);
		try {
			boolean restoreIrisTarget = ClientRenderCompatibility.snapshot().irisShaderPackInUse()
					&& !EntityMaskPostEffect.isCapturePass();
			boolean scissorGroups = !StandSurfaceComparison.earlierDrawing();
			int[] scissorBefore = null;
			ShaderInstance previousShader = RenderSystem.getShader();
			GlStateBackup glState = new GlStateBackup();
			RenderSystem.backupGlState(glState);
			surfaceTargetState.capture();
			try {
				int drawFramebuffer = surfaceTargetState.drawFramebuffer();
				if (drawFramebuffer == buffer.frameBufferId
						|| (surfaceBuffer != null && drawFramebuffer == surfaceBuffer.frameBufferId)) {
					throw new IllegalStateException("Stand surface capture requires a world draw target");
				}
				DepthSource world = worldDepth(earlyWorld, surfaceTargetState);
				int sourceFramebuffer = world.framebuffer();
				int width = world.width();
				int height = world.height();
				if (scissorGroups) {
					// The state backup restores whether scissoring was on, not its box.
					scissorBefore = new int[4];
					GL11.glGetIntegerv(GL11.GL_SCISSOR_BOX, scissorBefore);
				}
				RenderSystem.disableScissor();
				RenderSystem.colorMask(true, true, true, true);
				RenderSystem.depthMask(true);
				if (surfaceBuffer == null) {
					surfaceBuffer = createMainTargetBuffer(Minecraft.getInstance());
				}
				ensureSize(surfaceBuffer, width, height);
				if (ensureSize(buffer, width, height)) {
					preparedThisFrame = false;
				}
				if (!preparedThisFrame) {
					buffer.clear(Minecraft.ON_OSX);
					copySceneDepthFrom(buffer, sourceFramebuffer, world.x(), world.y(), width, height);
					preparedThisFrame = true;
				}
				// A depth blit copies the whole target whatever the scissor, so a barrage of thirty fists paid thirty whole copies.
				boolean seedFromCopy = scissorGroups && depthSeedShader != null;
				if (seedFromCopy) {
					if (seedDepth == null) {
						seedDepth = createMainTargetBuffer(Minecraft.getInstance());
					}
					ensureSize(seedDepth, width, height);
					copySceneDepthFrom(seedDepth, sourceFramebuffer, world.x(), world.y(), width, height);
				}
				StandDrainProfile.mark(StandDrainProfile.Step.PREPARE);
				for (List<StandSurfaceDraw> group : groups) {
					int[] box = scissorGroups ? groupBox(group, width, height) : null;
					StandDrainProfile.group(group.size(), group.getFirst().ownerId(),
							box == null ? 1.0 : (double) box[2] * box[3] / ((double) width * height));
					// None of it is on screen: its resolve would discard every texel.
					if (box != null && SurfaceScreenRect.isEmpty(box)) {
						continue;
					}
					try {
						if (box != null) {
							// The clear, the depth blit and both resolve passes keep to the box; the group draws nothing outside it.
							RenderSystem.enableScissor(box[0], box[1], box[2], box[3]);
						}
						// The previous depth-only resolve disabled color writes and culling.
						RenderSystem.colorMask(true, true, true, true);
						RenderSystem.depthMask(true);
						RenderSystem.enableDepthTest();
						RenderSystem.depthFunc(GL11.GL_LEQUAL);
						RenderSystem.enableCull();
						surfaceBuffer.clear(Minecraft.ON_OSX);
						// Use the completed world depth, never another body's accumulated depth.
						if (seedFromCopy) {
							seedGroupDepth();
						}
						else {
							copySceneDepthFrom(surfaceBuffer, sourceFramebuffer, world.x(), world.y(), width, height);
						}
						StandDrainProfile.mark(StandDrainProfile.Step.SEED);
						surfaceBuffer.bindWrite(true);
						// Keep the body's depth for its overlays; a different render invocation gets a fresh scratch.
						long firstHalf = group.stream().filter(draw -> !draw.inSecondHalf()).count();
						int drawn = 0;
						for (StandSurfaceDraw draw : group) {
							RenderSystem.colorMask(true, true, true, true);
							RenderSystem.depthMask(true);
							RenderSystem.enableDepthTest();
							RenderSystem.depthFunc(GL11.GL_LEQUAL);
							RenderSystem.enableCull();
							draw.draw();
							if (++drawn == firstHalf && drawn < group.size()) {
								resolveBodySurface();
								clearSurfaceColor();
							}
						}
						for (StandSurfaceDraw draw : group) {
							if (draw.quads() > 0) {
								draw.drawQuadDepth();
							}
						}
						StandDrainProfile.mark(StandDrainProfile.Step.DRAW);
						resolveBodySurface();
						StandDrainProfile.mark(StandDrainProfile.Step.RESOLVE);
					}
					finally {
						if (box != null) {
							RenderSystem.disableScissor();
						}
					}
				}
				usedThisFrame = true;
			}
			finally {
				if (scissorBefore != null) {
					GlStateManager._scissorBox(scissorBefore[0], scissorBefore[1], scissorBefore[2], scissorBefore[3]);
				}
				try {
					if (restoreIrisTarget) {
						surfaceTargetState.restoreAfterLogicalMainTarget(Minecraft.getInstance().getMainRenderTarget());
					}
					else {
						surfaceTargetState.restore();
					}
				}
				finally {
					RenderSystem.restoreGlState(glState);
					RenderSystem.setShader(() -> previousShader);
				}
			}
		}
		finally {
			clearPendingSurfaces();
		}
	}

	/** The pixels of the drain's targets the group's surfaces can touch: the union of their boxes. */
	private static int[] groupBox(List<StandSurfaceDraw> group, int width, int height) {
		int[] box = {0, 0, 0, 0};
		for (StandSurfaceDraw draw : group) {
			box = SurfaceScreenRect.union(box,
					SurfaceScreenRect.pixels(draw.ndcBounds(), width, height, SurfaceScreenRect.MARGIN));
		}
		return box;
	}

	private void clearPendingSurfaces() {
		RuntimeException failure = null;
		try {
			for (StandSurfaceDraw draw : pendingSurfaces) {
				try {
					draw.close();
				}
				catch (RuntimeException error) {
					if (failure == null) {
						failure = error;
					}
					else {
						failure.addSuppressed(error);
					}
				}
			}
		}
		finally {
			pendingSurfaces.clear();
		}
		if (failure != null) {
			throw failure;
		}
	}

	private void resolveBodySurface() {
		buffer.bindWrite(true);
		RenderSystem.disableCull();
		surfaceResolveShader.setSampler("SurfaceColorSampler", surfaceBuffer.getColorTextureId());
		surfaceResolveShader.setSampler("SurfaceDepthSampler", surfaceBuffer.getDepthTextureId());
		try {
			surfaceResolveShader.apply();
			RenderSystem.enableBlend();
			RenderSystem.blendFuncSeparate(
					GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA,
					GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA);
			RenderSystem.colorMask(true, true, true, true);
			RenderSystem.disableDepthTest();
			RenderSystem.depthMask(false);
			drawSurfaceQuad();

			// Preserve every body's color contribution, then merge only the nearest depth.
			RenderSystem.disableBlend();
			RenderSystem.colorMask(false, false, false, false);
			RenderSystem.enableDepthTest();
			RenderSystem.depthFunc(GL11.GL_LEQUAL);
			RenderSystem.depthMask(true);
			drawSurfaceQuad();
		}
		finally {
			surfaceResolveShader.clear();
		}
	}

	/** The scratch for the second half of a group: empty, but with the first half's depth. */
	private void clearSurfaceColor() {
		surfaceBuffer.bindWrite(true);
		RenderSystem.colorMask(true, true, true, true);
		RenderSystem.clearColor(0.0F, 0.0F, 0.0F, 0.0F);
		RenderSystem.clear(GL11.GL_COLOR_BUFFER_BIT, Minecraft.ON_OSX);
	}

	private void drawSurfaceQuad() {
		BufferBuilder builder = RenderSystem.renderThreadTesselator().begin(
				VertexFormat.Mode.QUADS, DefaultVertexFormat.BLIT_SCREEN);
		builder.addVertex(0.0F, 0.0F, 0.0F);
		builder.addVertex(1.0F, 0.0F, 0.0F);
		builder.addVertex(1.0F, 1.0F, 0.0F);
		builder.addVertex(0.0F, 1.0F, 0.0F);
		BufferUploader.draw(builder.buildOrThrow());
	}

	/**
	 * The world's depth into the group's scratch from the drain's copy (seedDepth): a pass that writes depth only, texel for
	 * texel, kept by the scissor to the group's screen box.
	 */
	private void seedGroupDepth() {
		surfaceBuffer.bindWrite(true);
		depthSeedShader.setSampler("SceneDepthSampler", seedDepth.getDepthTextureId());
		try {
			depthSeedShader.apply();
			RenderSystem.disableBlend();
			RenderSystem.disableCull();
			RenderSystem.colorMask(false, false, false, false);
			RenderSystem.enableDepthTest();
			RenderSystem.depthFunc(GL11.GL_ALWAYS);
			RenderSystem.depthMask(true);
			drawSurfaceQuad();
		}
		finally {
			depthSeedShader.clear();
		}
	}

	private boolean ensureSize(RenderTarget target, int width, int height) {
		if (target.viewWidth == width && target.viewHeight == height) {
			return false;
		}
		target.resize(width, height, Minecraft.ON_OSX);
		return true;
	}

	private void copyDepthFrom(RenderTarget target, int sourceFramebuffer,
			int sourceX, int sourceY, int width, int height) {
		copyDepthFrom(target, sourceFramebuffer, sourceX, sourceY, width, height, width, height);
	}

	/**
	 * The world's depth for the drain, which runs after the level render on the display-size main target. An upscaler
	 * (Super Resolution under an Iris pack) renders the world into the lower-left corner of that target's depth, the rest
	 * left at the clear depth: a 1:1 copy let every queued Stand surface pass in front of what stands before it.
	 */
	private void copySceneDepthFrom(RenderTarget target, int sourceFramebuffer,
			int sourceX, int sourceY, int width, int height) {
		int[] source = sceneDepthExtent(width, height, CosmosRenderExtent.scaledOrNull(width, height));
		copyDepthFrom(target, sourceFramebuffer, sourceX, sourceY, source[0], source[1], width, height);
	}

	/** The width and height of the drain viewport that hold the world, given the upscaler's filled extent if any. */
	static int[] sceneDepthExtent(int width, int height, @Nullable int[] filledExtent) {
		if (filledExtent == null) {
			return new int[] {width, height};
		}
		return new int[] {Math.clamp(filledExtent[0], 1, width), Math.clamp(filledExtent[1], 1, height)};
	}

	private void copyDepthFrom(RenderTarget target, int sourceFramebuffer,
			int sourceX, int sourceY, int sourceWidth, int sourceHeight, int width, int height) {
		int previousDrawFramebuffer = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
		int previousReadFramebuffer = GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
		try {
			GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, sourceFramebuffer);
			GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, target.frameBufferId);
			// Depth only scales with NEAREST; a smaller source is stretched over the viewport.
			GL30.glBlitFramebuffer(
					sourceX, sourceY, sourceX + sourceWidth, sourceY + sourceHeight,
					0, 0, width, height,
					GL11.GL_DEPTH_BUFFER_BIT, GL11.GL_NEAREST);
		}
		finally {
			GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, previousDrawFramebuffer);
			GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, previousReadFramebuffer);
		}
	}

	@Override
	public void frameRenderCallback(RenderLevelStageEvent event) {
		if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_PARTICLES) {
			StandParticleBatch.endLevelParticles();
		}
	}

	public void compositeIfPending() {
		if (usedThisFrame) {
			compositeAndReset(null);
		}
		EntityMaskPostEffect.afterStands();
	}

	public void finishFrame() {
		try {
			compositeIfPending();
		}
		finally {
			acceptingSurfaceDraws = false;
		}
	}

	/** @param earlyTarget where the Stands join the world before translucent terrain; null for the late composite */
	private void compositeAndReset(@Nullable RenderTarget earlyTarget) {
		COMPOSITE_TIMER.begin();
		StandDrainProfile.beginDrain();
		try {
			RenderTarget earlyWorld = earlyTarget != null ? Minecraft.getInstance().getMainRenderTarget() : null;
			drainBodySurfaces(earlyWorld);
			StandDrainProfile.mark(StandDrainProfile.Step.RESTORE);
			compositeToTarget(earlyWorld, earlyTarget);
			StandDrainProfile.mark(StandDrainProfile.Step.COMPOSITE);
		}
		finally {
			StandDrainProfile.endDrain();
			COMPOSITE_TIMER.end();
			preparedThisFrame = false;
			usedThisFrame = false;
		}
	}

	/** Where the drain reads the world's depth, and over which viewport. */
	private record DepthSource(int framebuffer, int x, int y, int width, int height) {}

	private DepthSource worldDepth(@Nullable RenderTarget earlyWorld, RenderTargetState current) {
		if (earlyWorld != null) {
			return new DepthSource(earlyWorld.frameBufferId, 0, 0, Math.max(1, earlyWorld.width), Math.max(1, earlyWorld.height));
		}
		// Under an Iris pack the live depth holds translucent terrain: a Stand behind water is tested against the depth from before it.
		int framebuffer = opaqueDepthCaptured ? opaqueDepthSnapshot.frameBufferId : current.drawFramebuffer();
		return new DepthSource(framebuffer, current.viewportX(), current.viewportY(),
				Math.max(1, current.viewportWidth()), Math.max(1, current.viewportHeight()));
	}

	private void compositeToTarget(@Nullable RenderTarget earlyWorld, @Nullable RenderTarget earlyTarget) {
		targetState.capture();
		GlStateBackup glState = new GlStateBackup();
		RenderSystem.backupGlState(glState);
		try {
			DepthSource world = worldDepth(earlyWorld, targetState);
			int width = world.width();
			int height = world.height();
			ensureSize(sceneDepthBuffer, width, height);
			copySceneDepthFrom(sceneDepthBuffer, world.framebuffer(), world.x(), world.y(), width, height);
			boolean behindTranslucent = earlyWorld == null && opaqueDepthCaptured;
			if (behindTranslucent) {
				if (translucentDepthBuffer == null) {
					translucentDepthBuffer = createMainTargetBuffer(Minecraft.getInstance());
				}
				ensureSize(translucentDepthBuffer, width, height);
				copySceneDepthFrom(translucentDepthBuffer, targetState.drawFramebuffer(), world.x(), world.y(), width, height);
			}
			targetState.restore();
			targetState.capture();
			if (earlyTarget != null) {
				earlyTarget.bindWrite(true);
			}

			RenderSystem.enableBlend();
			RenderSystem.blendFuncSeparate(
					com.mojang.blaze3d.platform.GlStateManager.SourceFactor.ONE,
					com.mojang.blaze3d.platform.GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA,
					com.mojang.blaze3d.platform.GlStateManager.SourceFactor.ONE,
					com.mojang.blaze3d.platform.GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA);
			if (earlyTarget == null) {
				drawDepthAwareComposite(CompositePass.late(behindTranslucent ? translucentDepthBuffer : sceneDepthBuffer,
						behindTranslucent ? IRIS_TRANSLUCENT_COVER : 1.0F));
			}
			else {
				drawDepthAwareComposite(CompositePass.early(earlyTarget != earlyWorld));
			}
		}
		finally {
			targetState.restore();
			RenderSystem.restoreGlState(glState);
		}
	}

	/**
	 * One composite of the Stand layer. Late: over the finished image, no depth written. Early: into the world before translucent
	 * terrain, writing the Stand's depth so that terrain behind it is not drawn over it; Fabulous's item-entity layer keeps the
	 * depth of every covered texel, which its transparency pass sorts against translucent terrain, and all four channels, which
	 * that pass reads as premultiplied coverage.
	 */
	record CompositePass(boolean early, boolean entityLayer, @Nullable RenderTarget translucentDepth, float translucentCover) {
		static CompositePass late(RenderTarget translucentDepth, float translucentCover) {
			return new CompositePass(false, false, translucentDepth, translucentCover);
		}

		static CompositePass early(boolean entityLayer) {
			return new CompositePass(true, entityLayer, null, 1.0F);
		}

		float depthWriteAlpha() {
			return entityLayer ? 0.0F : MAIN_DEPTH_WRITE_ALPHA;
		}
	}

	private void drawDepthAwareComposite(CompositePass pass) {
		if (compositeShader == null) {
			return;
		}

		RenderSystem.colorMask(true, true, true, pass.entityLayer());
		if (pass.early()) {
			// The shader has already tested the world's depth; the item-entity layer also keeps its own nearer translucent entities.
			RenderSystem.enableDepthTest();
			RenderSystem.depthFunc(pass.entityLayer() ? GL11.GL_LEQUAL : GL11.GL_ALWAYS);
			RenderSystem.depthMask(true);
		}
		else {
			RenderSystem.disableDepthTest();
			RenderSystem.depthMask(false);
		}
		try {
			compositeShader.setSampler("StandColorSampler", buffer.getColorTextureId());
			compositeShader.setSampler("StandDepthSampler", buffer.getDepthTextureId());
			compositeShader.setSampler("SceneDepthSampler", sceneDepthBuffer.getDepthTextureId());
			compositeShader.setSampler("TranslucentDepthSampler", (pass.translucentDepth() != null
					? pass.translucentDepth() : sceneDepthBuffer).getDepthTextureId());
			compositeShader.safeGetUniform("TranslucentCover").set(pass.translucentCover());
			compositeShader.safeGetUniform("MovedShellDepth").set(movedShellDepth);
			compositeShader.safeGetUniform("DepthWriteAlpha").set(pass.depthWriteAlpha());
			compositeShader.apply();

			BufferBuilder builder = RenderSystem.renderThreadTesselator().begin(
					VertexFormat.Mode.QUADS, DefaultVertexFormat.BLIT_SCREEN);
			builder.addVertex(0.0F, 0.0F, 0.0F);
			builder.addVertex(1.0F, 0.0F, 0.0F);
			builder.addVertex(1.0F, 1.0F, 0.0F);
			builder.addVertex(0.0F, 1.0F, 0.0F);
			BufferUploader.draw(builder.buildOrThrow());
		}
		finally {
			compositeShader.clear();
			RenderSystem.depthMask(true);
			RenderSystem.enableDepthTest();
			RenderSystem.colorMask(true, true, true, true);
		}
	}
}
