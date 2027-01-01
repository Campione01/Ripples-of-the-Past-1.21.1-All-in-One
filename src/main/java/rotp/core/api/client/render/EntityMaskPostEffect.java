package rotp.core.api.client.render;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.SequencedMap;
import java.util.function.BiFunction;
import java.util.function.Function;

import javax.annotation.Nullable;

import org.jetbrains.annotations.ApiStatus;
import org.joml.Matrix4f;
import org.joml.Matrix4fStack;
import org.joml.Vector4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL30;
import org.lwjgl.system.MemoryStack;

import rotp.core.client.cosmos.CosmosRenderExtent;
import rotp.core.client.hitfeel.HitStop;
import rotp.core.client.rendertype.ModRenderTypes;
import rotp.core.client.shader.ModShaders;
import rotp.core.client.shader.core.RenderTargetState;
import rotp.core.client.util.functions.ClientUtil;
import rotp.core.core.JojoMod;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexSorting;

import net.minecraft.Util;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderStateShard;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import net.neoforged.neoforge.client.GlStateBackup;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

/**
 * Owner-keyed exact-entity mask rerender and private-target compositor.
 *
 * <p>The core owns every offscreen target. Requests are identity-keyed,
 * drained before capture, and rerendered through the registered entity
 * renderer into a forced mask buffer. The compositor can sample only that
 * mask, its entity-depth attachment, the public current main-target depth, and
 * a copy of the picture so far (EntityMaskCompositeContext.copyScene).
 * No Iris or Super Resolution target or texture is acquired or replaced.</p>
 */
@OnlyIn(Dist.CLIENT)
public final class EntityMaskPostEffect implements AutoCloseable {
	private static final int TRACKED_TEXTURE_UNITS = 12;
	private static final ResourceLocation WHITE_TEXTURE =
			ResourceLocation.withDefaultNamespace(
					"textures/misc/white.png");
	private static final Object REGISTRY_LOCK = new Object();
	private static final Map<ResourceLocation, EntityMaskPostEffect>
			REGISTERED = new HashMap<>();
	private static final Comparator<EntityMaskPostEffect> ORDERING =
			Comparator.comparingInt(EntityMaskPostEffect::order)
					.thenComparing(effect -> effect.id().toString());
	private static volatile List<EntityMaskPostEffect> snapshot =
			List.of();
	private static final ThreadLocal<Integer> CAPTURE_DEPTH =
			ThreadLocal.withInitial(() -> 0);
	private static final VertexConsumer DISCARDING_VERTICES =
			new DiscardingVertexConsumer();
	/** An enchanted item writes to its glint and to itself in one, which must not be the same consumer twice. */
	private static final VertexConsumer DISCARDING_GLINT =
			new DiscardingVertexConsumer();
	private static final MaskBuffers MASK_BUFFERS = new MaskBuffers();

	@Nullable private static TextureTarget maskTarget;
	@Nullable private static TextureTarget auraTarget;
	/** Under an Iris pack: the world's depth at the mask's size, read from the pack's final target (see packSceneDepth). */
	@Nullable private static TextureTarget packSceneDepth;
	/** As large as the last effect of another scale wanted it: two scales in one frame would each make it anew every frame. */
	@Nullable private static TextureTarget restingAuraTarget;
	/** The picture before an effect that draws its entities anew, only made for one that asks (see copyScene). */
	@Nullable private static TextureTarget sceneColour;
	private static int maskTargetWidth = -1;
	private static int maskTargetHeight = -1;
	private static int auraTargetWidth = -1;
	private static int auraTargetHeight = -1;
	/** Of the group whose mask was drawn last. */
	private static final MaskExtent MASK_EXTENT = new MaskExtent();
	/** Where the mask holds the group drawn last; null when that is not known, and all of it has to be cleared. */
	@Nullable private static ScreenRect maskUsed;
	/**
	 * Room past an effect's reach, in texels of the aura target: one for the soft edge ({@code uAntiAlias} is a texel's
	 * height), one for a texel whose middle lies outside the quad, one for the mask's own pixels.
	 */
	private static final int ROOM_TEXELS = 3;
	private static final OutlineField OUTLINE_FIELD = new OutlineField(true);
	private static final OutlineField ROUGH_OUTLINE_FIELD = new OutlineField(false);
	/** Texels of the aura target to one of the rough field, each way. */
	static final int ROUGH_TEXELS = 4;
	/** What a pass costs is reckoned and not measured: the rough field has to save so many times what it takes. */
	private static final int ROUGH_SAVES_TIMES = 2;
	private static final Matrix4f CLIP_SPACE = new Matrix4f();

	private final ResourceLocation id;
	private final int order;
	private final Compositor compositor;
	private final Object queueLock = new Object();
	/** By the entity or the {@link MaskSubject}. */
	private final IdentityHashMap<Object, QueuedRequest> queued =
			new IdentityHashMap<>();
	private final List<Object> queueOrder = new ArrayList<>();
	private final FailureEpisodeLatch runtimeFailure =
			new FailureEpisodeLatch();
	private boolean closed;
	private volatile float outputScale = 1.0F;

	private EntityMaskPostEffect(
			ResourceLocation id,
			int order,
			Compositor compositor) {
		this.id = id;
		this.order = order;
		this.compositor = compositor;
	}

	/**
	 * Registers one owner. Lower order values composite first.
	 */
	public static EntityMaskPostEffect register(
			ResourceLocation id,
			int order,
			Compositor compositor) {
		EntityMaskPostEffect effect = new EntityMaskPostEffect(
				Objects.requireNonNull(id, "id"),
				order,
				Objects.requireNonNull(compositor, "compositor"));
		synchronized (REGISTRY_LOCK) {
			if (REGISTERED.putIfAbsent(id, effect) != null) {
				throw new IllegalStateException(
						"An entity mask post effect is already "
								+ "registered as "
								+ id);
			}
			publishSnapshot();
		}
		return effect;
	}

	public ResourceLocation id() {
		return id;
	}

	public int order() {
		return order;
	}

	public void setOutputScale(float outputScale) {
		requireOpen();
		if (!Float.isFinite(outputScale)) {
			throw new IllegalArgumentException(
					"Entity mask output scale must be finite");
		}
		this.outputScale = Mth.clamp(
				outputScale, 0.125F, 1.0F);
	}

	/**
	 * How far an effect reaches past its entities' silhouette, asked once its group's scales are known. Client, render
	 * thread.
	 */
	@FunctionalInterface
	public interface Reach {
		/**
		 * @param auraThicknessScale {@link EntityMaskCompositeContext#auraThicknessScale()} of the group
		 * @param blockScale         {@link EntityMaskCompositeContext#blockScale()} of the group
		 * @return the reach in shape units (half the screen's height = 1), not below 0. What the effect draws farther out
		 *         is cut off; what it does not need is paid for in every frame.
		 */
		float shapeUnits(float auraThicknessScale, float blockScale);
	}

	/**
	 * Queues the exact object identity for this frame, with the same reach at every distance: {@code shapePadding}
	 * shape units, held to 0 to 1. See {@link #queue(Entity, Object, Reach)}.
	 */
	public boolean queue(
			Entity entity,
			Object groupKey,
			float shapePadding) {
		float boundedPadding =
				Mth.clamp(shapePadding, 0.0F, 1.0F);
		return queue(entity, groupKey, (auraThicknessScale, blockScale) -> boundedPadding);
	}

	/**
	 * Queues the exact object identity for this frame.
	 *
	 * <p>A later request for the same object replaces its group and reach
	 * without moving its stable queue position.</p>
	 *
	 * @return false where nothing was queued: while a mask is being drawn, or without a world depth to read
	 */
	public boolean queue(
			Entity entity,
			Object groupKey,
			Reach reach) {
		Objects.requireNonNull(entity, "entity");
		return enqueue(entity, new QueuedRequest(entity, null, groupKey, reach, false));
	}

	/**
	 * As {@link #queue(Entity, Object, Reach)}, for an effect that draws a Stand anew ({@link
	 * EntityMaskCompositeContext#copyScene}). Under a shader pack Stands are laid over the pack's finished image after the other
	 * effects; this one then comes after them, and so finds the Stand in the picture.
	 */
	public boolean queueOverStands(
			Entity entity,
			Object groupKey,
			Reach reach) {
		Objects.requireNonNull(entity, "entity");
		return enqueue(entity, new QueuedRequest(entity, null, groupKey, reach, true));
	}

	/** As {@link #queue(Entity, Object, Reach)}, for what is no entity. */
	public boolean queue(
			MaskSubject subject,
			Object groupKey,
			Reach reach) {
		Objects.requireNonNull(subject, "subject");
		return enqueue(subject, new QueuedRequest(null, subject, groupKey, reach, false));
	}

	/**
	 * As {@link #queueOverStands(Entity, Object, Reach)}, for what is no entity: where it is nearer than the Stands. They are
	 * tested against the pack's own depth, which does not know it, and would be laid over it.
	 *
	 * @param groupKey what the compositor gets as {@link EntityMaskCompositeContext#groupKey()}, never null
	 * @return as {@link #queue(Entity, Object, Reach)}
	 */
	public boolean queueOverStands(
			MaskSubject subject,
			Object groupKey,
			Reach reach) {
		Objects.requireNonNull(subject, "subject");
		return enqueue(subject, new QueuedRequest(null, subject, groupKey, reach, true));
	}

	private boolean enqueue(Object subject, QueuedRequest request) {
		requireOpen();
		Objects.requireNonNull(request.groupKey(), "groupKey");
		Objects.requireNonNull(request.reach(), "reach");
		if (isCapturePass()) {
			return false;
		}
		Minecraft minecraft = Minecraft.getInstance();
		if (!canSampleSceneDepth(
				minecraft, minecraft.getMainRenderTarget())) {
			return false;
		}
		synchronized (queueLock) {
			if (!queued.containsKey(subject)) {
				queueOrder.add(subject);
			}
			queued.put(subject, request);
		}
		return true;
	}

	public boolean queue(Entity entity, Object groupKey) {
		return queue(entity, groupKey, 0.18F);
	}

	public static boolean isCapturePass() {
		return CAPTURE_DEPTH.get() > 0;
	}

	@Override
	public void close() {
		boolean release;
		synchronized (REGISTRY_LOCK) {
			if (closed) {
				return;
			}
			closed = true;
			REGISTERED.remove(id, this);
			publishSnapshot();
			release = REGISTERED.isEmpty();
		}
		clearQueue();
		if (release) {
			closeLoadedTargets();
		}
	}

	private void requireOpen() {
		if (closed) {
			throw new IllegalStateException(
					"Entity mask post effect " + id + " is closed");
		}
	}

	private static void publishSnapshot() {
		List<EntityMaskPostEffect> next =
				new ArrayList<>(REGISTERED.values());
		next.sort(ORDERING);
		snapshot = List.copyOf(next);
	}

	private List<QueuedRequest> drainQueue() {
		synchronized (queueLock) {
			if (queueOrder.isEmpty()) {
				return List.of();
			}
			List<QueuedRequest> drained =
					new ArrayList<>(queueOrder.size());
			for (Object subject : queueOrder) {
				QueuedRequest request = queued.get(subject);
				if (request != null) {
					drained.add(request);
				}
			}
			queued.clear();
			queueOrder.clear();
			return List.copyOf(drained);
		}
	}

	private void clearQueue() {
		synchronized (queueLock) {
			queued.clear();
			queueOrder.clear();
		}
	}

	@ApiStatus.Internal
	public static void onFrame(RenderLevelStageEvent event) {
		if (event.getStage()
				!= RenderLevelStageEvent.Stage.AFTER_LEVEL) {
			return;
		}
		runFrame(event, null);
	}

	/**
	 * Called by the core just before the level's translucent terrain, with no shader pack: the effects join the world there,
	 * as the Stand queue does, so water, stained glass and ice drawn after them blend over them. Fabulous takes them in its
	 * item-entity layer, which its transparency pass sorts against translucent terrain; by AFTER_LEVEL that pass has also
	 * cleared the main depth, which let an aura show through nearer entities. An Iris pack owns its world targets and gets no
	 * mask effects (their compositors fall back to in-world shells).
	 */
	@ApiStatus.Internal
	public static void beforeTranslucentTerrain(LevelRenderer levelRenderer, Matrix4f projectionMatrix) {
		if (isCapturePass() || ClientRenderCompatibility.snapshot().irisShaderPackInUse()) {
			return;
		}
		Minecraft minecraft = Minecraft.getInstance();
		RenderTarget itemEntityLayer = levelRenderer.getItemEntityTarget();
		// Inside renderLevel the model-view stack already holds the camera's view: the event's own model-view is identity.
		RenderLevelStageEvent event = new RenderLevelStageEvent(RenderLevelStageEvent.Stage.AFTER_LEVEL, levelRenderer, null,
				new Matrix4f(), projectionMatrix, levelRenderer.getTicks(), minecraft.getTimer(),
				minecraft.gameRenderer.getMainCamera(), levelRenderer.getFrustum());
		runFrame(event, new WorldTarget(
				itemEntityLayer != null ? itemEntityLayer : minecraft.getMainRenderTarget(), itemEntityLayer != null));
	}

	/** Where an effect joins the world before translucent terrain; null composites over the finished frame. */
	record WorldTarget(RenderTarget target, boolean entityLayer) {
		/** Coverage from which an aura texel keeps its entity's depth: vanilla's translucent-entity cutoff in the main target. */
		float depthWriteAlpha() {
			return entityLayer ? 0.0F : 0.1F;
		}
	}

	@Nullable
	private static WorldTarget compositeIntoWorld;

	/**
	 * Under an Iris pack, AFTER_LEVEL's bound framebuffer holds the pack's final image and the world's depth: the effects are
	 * composited there and the depth read from there, as the Stand queue's late composite does, never through the main
	 * target's logical binding (rebinding it under a pack lost the player once, 2026-08-25).
	 */
	record PackFinalTarget(int framebuffer, int x, int y, int width, int height) {
		void bind() {
			GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, framebuffer);
			GlStateManager._viewport(x, y, width, height);
		}
	}

	@Nullable
	private static PackFinalTarget compositeOverPack;

	/** Of the frame being drawn under an Iris pack, what waits until its Stands are in the picture; null for none. */
	private record FrameOverStands(List<FrameEffect> effects, RenderLevelStageEvent event) {}

	@Nullable
	private static FrameOverStands frameOverStands;

	private static void runFrame(RenderLevelStageEvent event, @Nullable WorldTarget worldTarget) {
		boolean standsComeLater = worldTarget == null && ClientRenderCompatibility.snapshot().irisShaderPackInUse();
		List<FrameEffect> frameEffects = new ArrayList<>();
		List<FrameEffect> overStands = new ArrayList<>();
		for (EntityMaskPostEffect effect : snapshot) {
			List<QueuedRequest> requests = effect.drainQueue();
			if (requests.isEmpty()) {
				continue;
			}
			List<QueuedRequest> now = new ArrayList<>();
			List<QueuedRequest> later = new ArrayList<>();
			for (QueuedRequest request : requests) {
				(standsComeLater && request.overStands() ? later : now).add(request);
			}
			if (!now.isEmpty()) {
				frameEffects.add(
						new FrameEffect(effect, now));
			}
			if (!later.isEmpty()) {
				overStands.add(new FrameEffect(effect, later));
			}
		}
		frameOverStands = overStands.isEmpty() ? null : new FrameOverStands(overStands, event);
		drawFrame(frameEffects, event, worldTarget);
	}

	/** Called by the core once the Stands are laid over a pack's finished image, before the hand clears its depth. */
	@ApiStatus.Internal
	public static void afterStands() {
		FrameOverStands frame = frameOverStands;
		frameOverStands = null;
		if (frame != null) {
			drawFrame(frame.effects(), frame.event(), null);
		}
	}

	private static void drawFrame(List<FrameEffect> frameEffects, RenderLevelStageEvent event, @Nullable WorldTarget worldTarget) {
		if (frameEffects.isEmpty()) {
			return;
		}

		Minecraft minecraft = Minecraft.getInstance();
		RenderTarget mainTarget = minecraft.getMainRenderTarget();
		if (!canSampleSceneDepth(minecraft, mainTarget)) {
			return;
		}

		RenderStateScope state = RenderStateScope.capture();
		// The mask's shader moves its picture by this matrix, which the game's entity shaders do not look at.
		RenderSystem.resetTextureMatrix();
		compositeIntoWorld = worldTarget;
		PackFinalTarget pack = worldTarget == null && ClientRenderCompatibility.snapshot().irisShaderPackInUse()
				? state.packFinalTarget() : null;
		compositeOverPack = pack;
		try {
			RenderTarget sceneTarget = mainTarget;
			if (pack != null) {
				sceneTarget = preparePackSceneDepth(mainTarget, pack);
				if (sceneTarget == null) {
					return;
				}
			}
			ensureMaskTarget(
					mainTarget.viewWidth,
					mainTarget.viewHeight);
			for (FrameEffect frameEffect : frameEffects) {
				renderEffect(
						frameEffect,
						event,
						minecraft,
						mainTarget,
						sceneTarget);
			}
		}
		catch (RuntimeException exception) {
			JojoMod.getLogger().error(
					"Entity mask post effects failed; "
							+ "the captured render target was restored.",
					exception);
		}
		finally {
			state.restore(pack != null ? mainTarget : null);
			compositeIntoWorld = null;
			compositeOverPack = null;
		}
	}

	/**
	 * The world's depth under an Iris pack, copied from the pack's final framebuffer into a target of the mask's size. An
	 * upscaler (Super Resolution) leaves the world in the lower-left corner of that depth: the copy stretches that extent.
	 */
	@Nullable
	private static RenderTarget preparePackSceneDepth(RenderTarget mainTarget, PackFinalTarget pack) {
		int width = mainTarget.viewWidth;
		int height = mainTarget.viewHeight;
		if (packSceneDepth == null) {
			packSceneDepth = new TextureTarget(width, height, true, Minecraft.ON_OSX);
		}
		else if (packSceneDepth.viewWidth != width || packSceneDepth.viewHeight != height) {
			packSceneDepth.resize(width, height, Minecraft.ON_OSX);
		}
		// A depth blit needs the same format on both sides: with a stencil the main target's depth is combined with it.
		if (mainTarget.isStencilEnabled() && !packSceneDepth.isStencilEnabled()) {
			packSceneDepth.enableStencil();
		}
		int[] extent = CosmosRenderExtent.scaledOrNull(pack.width(), pack.height());
		int sourceWidth = extent != null ? Math.clamp(extent[0], 1, pack.width()) : pack.width();
		int sourceHeight = extent != null ? Math.clamp(extent[1], 1, pack.height()) : pack.height();
		GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, pack.framebuffer());
		GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, packSceneDepth.frameBufferId);
		GL30.glBlitFramebuffer(pack.x(), pack.y(), pack.x() + sourceWidth, pack.y() + sourceHeight,
				0, 0, width, height, GL11.GL_DEPTH_BUFFER_BIT, GL11.GL_NEAREST);
		pack.bind();
		return packSceneDepth;
	}

	private static boolean canSampleSceneDepth(
			Minecraft minecraft,
			RenderTarget mainTarget) {
		return minecraft.level != null
				&& mainTarget.useDepth
				&& mainTarget.getDepthTextureId() > 0
				&& mainTarget.viewWidth > 0
				&& mainTarget.viewHeight > 0;
	}

	private static void renderEffect(
			FrameEffect frameEffect,
			RenderLevelStageEvent event,
			Minecraft minecraft,
			RenderTarget mainTarget,
			RenderTarget sceneTarget) {
		int outputWidth = Math.max(
				1,
				Math.round(
						mainTarget.viewWidth
								* frameEffect.effect().outputScale));
		int outputHeight = Math.max(
				1,
				Math.round(
						mainTarget.viewHeight
								* frameEffect.effect().outputScale));
		ensureAuraTarget(outputWidth, outputHeight);
		TextureTarget currentAuraTarget = auraTarget;
		if (currentAuraTarget == null) {
			return;
		}
		currentAuraTarget.setClearColor(0.0F, 0.0F, 0.0F, 0.0F);
		currentAuraTarget.bindWrite(true);
		// A depth clear needs depth writes, which an earlier composite may have left off.
		RenderSystem.depthMask(true);
		currentAuraTarget.clear(Minecraft.ON_OSX);

		Matrix4f maskModelView = captureModelView(
				RenderSystem.getModelViewMatrix(), event.getModelViewMatrix());
		Map<Object, RenderGroup> groups = groupRequests(
				frameEffect.requests(),
				event,
				mainTarget,
				maskModelView);
		boolean renderedAny = false;
		boolean attemptedGroup = false;
		boolean groupFailed = false;
		float aspect = (float) mainTarget.viewWidth
				/ Math.max(mainTarget.viewHeight, 1);
		DepthRange depthRange = DepthRange.of(event.getProjectionMatrix());
		maskUsed = null;
		for (RenderGroup group : groups.values()) {
			attemptedGroup = true;
			try {
				MASK_EXTENT.begin(maskModelView, event.getProjectionMatrix());
				renderGroupMask(
						minecraft,
						event,
						group.requests(),
						maskModelView);
				maskUsed = MASK_EXTENT.around(
						0.0F,
						aspect,
						1.0F / Math.max(maskTargetWidth, 1),
						1.0F / Math.max(maskTargetHeight, 1));
				ScreenRect bounds = MASK_EXTENT.around(
						group.reach(),
						aspect,
						(float) ROOM_TEXELS / currentAuraTarget.viewWidth,
						(float) ROOM_TEXELS / currentAuraTarget.viewHeight);
				if (bounds.isEmpty()) {
					continue;
				}
				EntityMaskCompositeContext context =
						new EntityMaskCompositeContext(
								group.key(),
								group.entities(),
								group.requests().getFirst().partialTick(),
								group.auraThicknessScale(),
								group.blockScale(),
								group.anchorX(),
								group.anchorY(),
								bounds.minU(),
								bounds.minV(),
								bounds.maxU(),
								bounds.maxV(),
								currentAuraTarget.viewWidth,
								currentAuraTarget.viewHeight,
								mainTarget.viewWidth,
								mainTarget.viewHeight,
								Objects.requireNonNull(maskTarget),
								currentAuraTarget,
								sceneTarget,
								depthRange,
								group.reach());
				frameEffect.effect().compositor.composite(context);
				renderedAny |= context.drewComposite();
			}
			catch (VirtualMachineError fatal) {
				throw fatal;
			}
			catch (Throwable throwable) {
				if (throwable.getClass().getName()
						.equals("java.lang.ThreadDeath")) {
					throw (Error) throwable;
				}
				groupFailed = true;
				frameEffect.effect().logRuntimeFailure(throwable);
			}
		}
		frameEffect.effect().runtimeFailure.settleBatch(
				attemptedGroup, groupFailed);
		if (renderedAny) {
			WorldTarget worldTarget = compositeIntoWorld;
			if (worldTarget != null) {
				blitAuraIntoWorld(currentAuraTarget, worldTarget);
			}
			else if (compositeOverPack != null) {
				blitAuraOverPack(currentAuraTarget, compositeOverPack);
			}
			else {
				blitAuraToMain(currentAuraTarget, mainTarget);
			}
		}
	}

	private void logRuntimeFailure(Throwable throwable) {
		if (!runtimeFailure.tryReportFailure()) {
			return;
		}
		JojoMod.getLogger().error(
				"Entity mask post effect {} failed; "
						+ "later effects will continue.",
				id,
				throwable);
	}

	private static Map<Object, RenderGroup> groupRequests(
			List<QueuedRequest> requests,
			RenderLevelStageEvent event,
			RenderTarget mainTarget,
			Matrix4f maskModelView) {
		Map<Object, MutableRenderGroup> mutable =
				new LinkedHashMap<>();
		EntityRenderDispatcher dispatcher =
				Minecraft.getInstance().getEntityRenderDispatcher();
		for (QueuedRequest request : requests) {
			PreparedRequest prepared;
			AABB box;
			if (request.subject() != null) {
				prepared = new PreparedRequest(request, null, Vec3.ZERO, 0.0F);
				box = request.subject().bounds();
			}
			else {
				if (!canRender(request.entity())) {
					continue;
				}
				prepared = prepareRequest(
						dispatcher, request, ClientUtil.partialTick(event.getPartialTick(), request.entity()));
				box = drawnBox(prepared);
			}
			ProjectedScale projected = projectScale(
					box,
					event,
					maskModelView,
					mainTarget.viewWidth,
					mainTarget.viewHeight);
			mutable.computeIfAbsent(
					request.groupKey(),
					MutableRenderGroup::new)
					.add(prepared, projected);
		}
		Map<Object, RenderGroup> groups = new LinkedHashMap<>();
		mutable.forEach((key, group) ->
				groups.put(key, group.freeze()));
		return groups;
	}

	private static boolean canRender(Entity entity) {
		Minecraft minecraft = Minecraft.getInstance();
		return !entity.isRemoved()
				&& entity.level() == minecraft.level;
	}

	private static void renderGroupMask(
			Minecraft minecraft,
			RenderLevelStageEvent event,
			List<PreparedRequest> requests,
			Matrix4f maskModelView) {
		Matrix4f projection = new Matrix4f(RenderSystem.getProjectionMatrix());
		VertexSorting sorting = RenderSystem.getVertexSorting();
		Matrix4fStack modelView = RenderSystem.getModelViewStack();
		modelView.pushMatrix();
		try {
			modelView.set(maskModelView);
			RenderSystem.applyModelViewMatrix();
			RenderSystem.setProjectionMatrix(event.getProjectionMatrix(), sorting);
			renderGroupMaskGeometry(minecraft, event, requests);
		}
		finally {
			try {
				RenderSystem.setProjectionMatrix(projection, sorting);
			}
			finally {
				modelView.popMatrix();
				RenderSystem.applyModelViewMatrix();
			}
		}
	}

	static Matrix4f captureModelView(Matrix4f parentModelView, Matrix4f cameraModelView) {
		// AFTER_LEVEL has popped the camera matrix that normal entity rendering multiplies here.
		return new Matrix4f(parentModelView).mul(cameraModelView);
	}

	private static void renderGroupMaskGeometry(
			Minecraft minecraft,
			RenderLevelStageEvent event,
			List<PreparedRequest> requests) {
		TextureTarget currentMaskTarget = maskTarget;
		if (currentMaskTarget == null) {
			return;
		}
		// Composite disables depth writes; both this clear and the next mask draw require them.
		RenderSystem.depthMask(true);
		currentMaskTarget.setClearColor(
				0.0F, 0.0F, 0.0F, 0.0F);
		currentMaskTarget.bindWrite(true);
		clearUsedMask(currentMaskTarget);

		MultiBufferSource.BufferSource delegate =
				MASK_BUFFERS.begin();
		MultiBufferSource forcedMask =
				new ForcedMaskBuffer(delegate, MASK_BUFFERS);
		boolean drawn = false;
		try {
			runCapturePass(() -> {
				Vec3 cameraPosition =
						event.getCamera().getPosition();
				for (PreparedRequest request : requests) {
					MaskSubject subject = request.request().subject();
					if (subject != null) {
						subject.draw(copyTopPose(event.getPoseStack()), cameraPosition, forcedMask);
						continue;
					}
					Entity entity = request.entity();
					if (!canRender(entity)) {
						continue;
					}
					float partialTick = request.partialTick();
					double renderX = Mth.lerp(
							partialTick,
							entity.xOld,
							entity.getX()) - cameraPosition.x;
					double renderY = Mth.lerp(
							partialTick,
							entity.yOld,
							entity.getY()) - cameraPosition.y;
					double renderZ = Mth.lerp(
							partialTick,
							entity.zOld,
							entity.getZ()) - cameraPosition.z;
					float yaw = Mth.lerp(
							partialTick,
							entity.yRotO,
							entity.getYRot());
					renderRegisteredEntityOnly(
							request,
							renderX,
							renderY,
							renderZ,
							yaw,
							partialTick,
							copyTopPose(event.getPoseStack()),
							forcedMask);
				}
			});
			delegate.endBatch();
			drawn = true;
		}
		finally {
			if (!drawn) {
				// What a failed group had written would be drawn as part of the next one.
				MASK_BUFFERS.release();
			}
		}
	}

	/**
	 * Clears what the last group left: with a group for each body, the whole mask each time would be most of the work. What
	 * is used is not known again until the next group has been drawn whole.
	 */
	private static void clearUsedMask(TextureTarget mask) {
		ScreenRect used = maskUsed;
		maskUsed = null;
		if (used == null) {
			mask.clear(Minecraft.ON_OSX);
			return;
		}
		if (used.isEmpty()) {
			return;
		}
		int left = Mth.floor(used.minU() * mask.viewWidth);
		int bottom = Mth.floor(used.minV() * mask.viewHeight);
		RenderSystem.enableScissor(
				left,
				bottom,
				Mth.ceil(used.maxU() * mask.viewWidth) - left,
				Mth.ceil(used.maxV() * mask.viewHeight) - bottom);
		try {
			mask.clear(Minecraft.ON_OSX);
		}
		finally {
			RenderSystem.disableScissor();
		}
	}

	@SuppressWarnings({"rawtypes", "unchecked"})
	private static PreparedRequest prepareRequest(
			EntityRenderDispatcher dispatcher,
			QueuedRequest request,
			float partialTick) {
		Entity entity = request.entity();
		EntityRenderer renderer = dispatcher.getRenderer(entity);
		Vec3 renderOffset =
				renderer.getRenderOffset(entity, partialTick);
		return new PreparedRequest(
				request, renderer, renderOffset, partialTick);
	}

	@SuppressWarnings({"rawtypes", "unchecked"})
	private static void renderRegisteredEntityOnly(
			PreparedRequest request,
			double renderX,
			double renderY,
			double renderZ,
			float yaw,
			float partialTick,
			PoseStack poseStack,
			MultiBufferSource forcedMask) {
		Entity entity = request.entity();
		EntityRenderer renderer = request.renderer();
		Vec3 renderOffset = request.renderOffset();
		poseStack.pushPose();
		try {
			poseStack.translate(
					renderX + renderOffset.x,
					renderY + renderOffset.y,
					renderZ + renderOffset.z);
			renderer.render(
					entity,
					yaw,
					HitStop.partialTick(entity.getId(), entity.tickCount, partialTick),
					poseStack,
					forcedMask,
					LightTexture.FULL_BRIGHT);
		}
		finally {
			poseStack.popPose();
		}
	}

	private static PoseStack copyTopPose(PoseStack source) {
		PoseStack copy = new PoseStack();
		copy.last().pose().set(source.last().pose());
		copy.last().normal().set(source.last().normal());
		return copy;
	}

	/** @return the picture {@link EntityMaskCompositeContext#copyScene} promises */
	static RenderTarget copyScene(EntityMaskCompositeContext context) {
		int width = context.maskTarget().viewWidth;
		int height = context.maskTarget().viewHeight;
		if (sceneColour == null) {
			sceneColour = new TextureTarget(width, height, true, Minecraft.ON_OSX);
		}
		else if (sceneColour.viewWidth != width || sceneColour.viewHeight != height) {
			sceneColour.resize(width, height, Minecraft.ON_OSX);
		}
		sceneColour.setFilterMode(GL11.GL_LINEAR);
		int left = Mth.floor(context.minU() * width);
		int bottom = Mth.floor(context.minV() * height);
		int right = Mth.ceil(context.maxU() * width);
		int top = Mth.ceil(context.maxV() * height);
		PackFinalTarget pack = compositeOverPack;
		RenderTarget main = Minecraft.getInstance().getMainRenderTarget();
		int fromX = pack != null ? pack.x() : 0;
		int fromY = pack != null ? pack.y() : 0;
		float scaleX = pack != null ? (float) pack.width() / width : 1.0F;
		float scaleY = pack != null ? (float) pack.height() / height : 1.0F;
		GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, pack != null ? pack.framebuffer() : main.frameBufferId);
		GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, sceneColour.frameBufferId);
		GL30.glBlitFramebuffer(
				fromX + Math.round(left * scaleX), fromY + Math.round(bottom * scaleY),
				fromX + Math.round(right * scaleX), fromY + Math.round(top * scaleY),
				left, bottom, right, top, GL11.GL_COLOR_BUFFER_BIT, GL11.GL_NEAREST);
		if (compositeIntoWorld != null && compositeIntoWorld.entityLayer()) {
			layOverScene(context, main, compositeIntoWorld.target());
		}
		return sceneColour;
	}

	/**
	 * Fabulous holds Stands and translucent entities in a layer of their own until its transparency pass: the copied picture
	 * gets them too, and as its depth the nearer one of the world's and theirs.
	 */
	private static void layOverScene(EntityMaskCompositeContext context, RenderTarget main, RenderTarget layer) {
		TextureTarget scene = Objects.requireNonNull(sceneColour);
		ShaderInstance blit = ModShaders.privateTargetBlit();
		ShaderInstance depth = ModShaders.privateTargetDepthResolve();
		if (blit == null || depth == null) {
			return;
		}
		RenderSystem.disableCull();
		RenderSystem.depthMask(true);
		scene.bindWrite(true);
		RenderSystem.clearDepth(1.0D);
		RenderSystem.clear(GL11.GL_DEPTH_BUFFER_BIT, Minecraft.ON_OSX);
		RenderSystem.enableBlend();
		blendPremultiplied();
		RenderSystem.disableDepthTest();
		RenderSystem.colorMask(true, true, true, true);
		// As in blitAuraIntoWorld: the draw fills Sampler0 from slot 0.
		RenderSystem.setShaderTexture(0, layer.getColorTextureId());
		blit.setSampler("Sampler0", layer.getColorTextureId());
		drawPart(blit, scene, context);
		RenderSystem.disableBlend();
		RenderSystem.colorMask(false, false, false, false);
		RenderSystem.enableDepthTest();
		RenderSystem.depthFunc(GL11.GL_LEQUAL);
		try {
			depth.setSampler("DepthSampler", main.getDepthTextureId());
			drawPart(depth, scene, context);
			depth.setSampler("DepthSampler", layer.getDepthTextureId());
			drawPart(depth, scene, context);
		}
		finally {
			RenderSystem.colorMask(true, true, true, true);
		}
	}

	private static void drawPart(ShaderInstance shader, RenderTarget into, EntityMaskCompositeContext context) {
		drawClipQuad(shader, () -> into.bindWrite(true), context.minU(), context.minV(), context.maxU(), context.maxV());
	}

	/** @return the texture {@link EntityMaskCompositeContext#findOutline} promises */
	static int findOutline(EntityMaskCompositeContext context, float trailX, float trailY) {
		return OUTLINE_FIELD.find(
				context.maskTarget(), context.width(), context.height(), part(context), reachTexels(context), trailX, trailY);
	}

	/** See {@link EntityMaskCompositeContext#outlinePays}. */
	static boolean outlinePays(EntityMaskCompositeContext context, int readsOtherwise) {
		return OutlineField.pays(
				context.width(), context.height(), part(context), reachTexels(context), readsOtherwise);
	}

	/** @return the texture {@link EntityMaskCompositeContext#findRoughOutline} promises */
	static int findRoughOutline(EntityMaskCompositeContext context) {
		return ROUGH_OUTLINE_FIELD.find(
				context.maskTarget(), rough(context.width()), rough(context.height()), part(context), roughReachTexels(context), 0.0F, 0.0F);
	}

	/** See {@link EntityMaskCompositeContext#roughOutlinePays}. */
	static boolean roughOutlinePays(EntityMaskCompositeContext context, int readsSaved) {
		return OutlineField.pays(
				rough(context.width()), rough(context.height()), part(context), roughReachTexels(context),
				readsSaved * ROUGH_TEXELS * ROUGH_TEXELS / ROUGH_SAVES_TIMES);
	}

	private static int rough(int texels) {
		return Mth.positiveCeilDiv(texels, ROUGH_TEXELS);
	}

	private static int roughReachTexels(EntityMaskCompositeContext context) {
		return rough(reachTexels(context)) + ROOM_TEXELS;
	}

	private static ScreenRect part(EntityMaskCompositeContext context) {
		return new ScreenRect(context.minU(), context.minV(), context.maxU(), context.maxV());
	}

	private static int reachTexels(EntityMaskCompositeContext context) {
		return Mth.ceil(Math.min(context.reach() * 0.5F, 1.0F) * context.height()) + ROOM_TEXELS;
	}

	/** Of the picture an effect joins: with Fabulous graphics the depth of its layer is in the copied picture alone. */
	static int sceneDepthTexture(EntityMaskCompositeContext context) {
		WorldTarget worldTarget = compositeIntoWorld;
		boolean layerInPicture = context.sceneColour() != null && worldTarget != null && worldTarget.entityLayer();
		RenderTarget scene = layerInPicture ? context.sceneColour() : context.sceneTarget();
		return scene.getDepthTextureId();
	}

	static void drawComposite(
			EntityMaskCompositeContext context,
			ShaderInstance shader,
			EntityMaskCompositeContext.UniformUpdater
					uniformUpdater) {
		RenderTarget mask = context.maskTarget();
		RenderTarget aura = context.auraTarget();
		WorldTarget worldTarget = compositeIntoWorld;
		RenderSystem.enableBlend();
		// A straight-alpha shader into the cleared target leaves premultiplied colour over its coverage; the coverage
		// accumulates as "over" so that a later group does not replace an earlier one's.
		RenderSystem.blendFuncSeparate(
				GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA,
				GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA);
		if (worldTarget != null) {
			// Joining the world: each texel keeps its entity's depth in the aura target, nearest group first.
			RenderSystem.enableDepthTest();
			RenderSystem.depthFunc(GL11.GL_LEQUAL);
			RenderSystem.depthMask(true);
		}
		else {
			RenderSystem.disableDepthTest();
			RenderSystem.depthMask(false);
		}
		RenderSystem.disableCull();
		RenderSystem.colorMask(true, true, true, true);
		shader.safeGetUniform("uDepthWriteAlpha").set(
				worldTarget != null ? worldTarget.depthWriteAlpha() : 2.0F);
		shader.safeGetUniform("uDepthRange").set(
				context.depthRange().near(), context.depthRange().nearOverFar());

		shader.setSampler(
				"uMaskTex", mask.getColorTextureId());
		shader.setSampler(
				"uEntityDepthTex", mask.getDepthTextureId());
		shader.setSampler(
				"uSceneDepthTex", sceneDepthTexture(context));
		// A shader keeps its samplers from draw to draw, and an outline of long ago may have been deleted.
		shader.setSampler(
				"uNearestTex", context.outlineTexture() != 0 ? context.outlineTexture() : mask.getColorTextureId());
		RenderTarget picture = context.sceneColour() != null ? context.sceneColour() : mask;
		shader.setSampler("uSceneColorTex", picture.getColorTextureId());
		shader.safeGetUniform("uMaskSize").set((float) mask.viewWidth, (float) mask.viewHeight);
		shader.safeGetUniform("uTexelSize").set(
				1.0F / Math.max(mask.viewWidth, 1),
				1.0F / Math.max(mask.viewHeight, 1));
		shader.safeGetUniform("uMaskUvMin").set(0.0F, 0.0F);
		shader.safeGetUniform("uMaskUvMax").set(1.0F, 1.0F);
		shader.safeGetUniform("uAspect").set(
				(float) context.sourceWidth()
						/ Math.max(context.sourceHeight(), 1));
		shader.safeGetUniform("uAntiAlias").set(Math.max(
				2.0F / Math.max(context.width(), 1),
				2.0F / Math.max(context.height(), 1)));
		uniformUpdater.update(shader, context);
		drawClipQuad(
				shader,
				() -> aura.bindWrite(true),
				context.minU(),
				context.minV(),
				context.maxU(),
				context.maxV());
		context.markDrewComposite();
	}

	private static void blitAuraToMain(
			RenderTarget aura,
			RenderTarget mainTarget) {
		blitAura(aura, () -> mainTarget.bindWrite(true));
	}

	/** Over an Iris pack's final image, in its own framebuffer (see PackFinalTarget). */
	private static void blitAuraOverPack(
			RenderTarget aura,
			PackFinalTarget pack) {
		blitAura(aura, pack::bind);
	}

	private static void blitAura(
			RenderTarget aura,
			Runnable bindDrawTarget) {
		RenderSystem.enableBlend();
		blendPremultiplied();
		RenderSystem.disableDepthTest();
		RenderSystem.depthMask(false);
		RenderSystem.disableCull();
		RenderSystem.colorMask(true, true, true, true);
		RenderSystem.setShaderTexture(
				0, aura.getColorTextureId());
		ShaderInstance shader = ModShaders.privateTargetBlit();
		if (shader == null) {
			shader = GameRenderer.getPositionTexShader();
		}
		shader.setSampler("Sampler0", aura.getColorTextureId());
		drawClipQuad(
				shader,
				bindDrawTarget,
				0.0F,
				0.0F,
				1.0F,
				1.0F);
	}

	/**
	 * The aura into the world before translucent terrain: its colour, then its entities' depth where it covers, so that water
	 * behind it is not drawn over it and water in front of it is.
	 */
	private static void blitAuraIntoWorld(
			RenderTarget aura,
			WorldTarget worldTarget) {
		RenderTarget target = worldTarget.target();
		// Fabulous's transparency pass reads its item-entity layer as premultiplied colour over coverage, as the aura is.
		RenderSystem.enableBlend();
		blendPremultiplied();
		RenderSystem.disableDepthTest();
		RenderSystem.depthMask(false);
		RenderSystem.disableCull();
		RenderSystem.colorMask(true, true, true, true);
		// The draw refills Sampler0 from shader texture slot 0, which the mask pass left on its white texture.
		RenderSystem.setShaderTexture(0, aura.getColorTextureId());
		ShaderInstance blit = ModShaders.privateTargetBlit();
		if (blit == null) {
			blit = GameRenderer.getPositionTexShader();
		}
		blit.setSampler("Sampler0", aura.getColorTextureId());
		drawClipQuad(blit, () -> target.bindWrite(true), 0.0F, 0.0F, 1.0F, 1.0F);

		ShaderInstance depth = ModShaders.privateTargetDepthResolve();
		if (depth == null) {
			return;
		}
		RenderSystem.disableBlend();
		RenderSystem.colorMask(false, false, false, false);
		RenderSystem.enableDepthTest();
		RenderSystem.depthFunc(GL11.GL_LEQUAL);
		RenderSystem.depthMask(true);
		depth.setSampler("DepthSampler", aura.getDepthTextureId());
		try {
			drawClipQuad(depth, () -> target.bindWrite(true), 0.0F, 0.0F, 1.0F, 1.0F);
		}
		finally {
			RenderSystem.colorMask(true, true, true, true);
		}
	}

	/**
	 * The aura target holds premultiplied colour (see drawComposite): its colour is added as it is, never multiplied by
	 * its alpha a second time (which drew colour x alpha^2, a band darker than the sky behind a light aura by day).
	 */
	private static void blendPremultiplied() {
		RenderSystem.blendFuncSeparate(
				GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA,
				GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA);
	}

	static void drawClipQuad(
			ShaderInstance shader,
			Runnable bindDrawTarget,
			float minU,
			float minV,
			float maxU,
			float maxV) {
		float minX = clipCoordinate(minU);
		float minY = clipCoordinate(minV);
		float maxX = clipCoordinate(maxU);
		float maxY = clipCoordinate(maxV);
		// The corners are in clip space: the shader is handed identities, and the game's own matrices are left alone.
		shader.setDefaultUniforms(
				VertexFormat.Mode.QUADS,
				CLIP_SPACE,
				CLIP_SPACE,
				Minecraft.getInstance().getWindow());
		shader.apply();
		try {
			bindDrawTarget.run();
			BufferBuilder builder = Tesselator.getInstance().begin(
					VertexFormat.Mode.QUADS,
					DefaultVertexFormat.POSITION_TEX);
			builder.addVertex(minX, minY, 0.0F)
					.setUv(minU, minV);
			builder.addVertex(maxX, minY, 0.0F)
					.setUv(maxU, minV);
			builder.addVertex(maxX, maxY, 0.0F)
					.setUv(maxU, maxV);
			builder.addVertex(minX, maxY, 0.0F)
					.setUv(minU, maxV);
			BufferUploader.draw(builder.buildOrThrow());
		}
		finally {
			shader.clear();
		}
	}

	static float clipCoordinate(float framebufferUv) {
		return framebufferUv * 2.0F - 1.0F;
	}

	/** An entity's box where it is drawn, with a little room. */
	private static AABB drawnBox(PreparedRequest request) {
		Entity entity = request.entity();
		float partialTick = request.partialTick();
		double interpolatedX = Mth.lerp(
				partialTick, entity.xOld, entity.getX());
		double interpolatedY = Mth.lerp(
				partialTick, entity.yOld, entity.getY());
		double interpolatedZ = Mth.lerp(
				partialTick, entity.zOld, entity.getZ());
		return entity.getBoundingBox()
				.move(
						interpolatedX - entity.getX(),
						interpolatedY - entity.getY(),
						interpolatedZ - entity.getZ())
				.move(request.renderOffset())
				.inflate(0.25D);
	}

	private static ProjectedScale projectScale(
			AABB box,
			RenderLevelStageEvent event,
			Matrix4f modelView,
			int width,
			int height) {
		ProjectedHeight projectedHeight =
				new ProjectedHeight();
		Vec3 camera = event.getCamera().getPosition();
		Matrix4f projection = event.getProjectionMatrix();
		float aspectRatio = (float) Math.max(width, 1) / Math.max(height, 1);
		Vec3 centre = box.getCenter();
		Vector4f projectedCentre = projectPosition(centre.x, centre.y, centre.z, camera, modelView, projection);
		float blockScale = shapeUnitsPerBlock(projection, projectedCentre.w);
		float anchorX = 0.0F;
		float anchorY = 0.0F;
		if (projectedCentre.w > 0.0001F) {
			anchorX = projectedCentre.x / projectedCentre.w * aspectRatio;
			anchorY = projectedCentre.y / projectedCentre.w;
		}
		double[] xs = {box.minX, box.maxX};
		double[] ys = {box.minY, box.maxY};
		double[] zs = {box.minZ, box.maxZ};
		for (double x : xs) {
			for (double y : ys) {
				for (double z : zs) {
					if (!projectCorner(
							projectedHeight,
							x,
							y,
							z,
							camera,
							modelView,
							projection)) {
						return new ProjectedScale(
								estimateThicknessByDistance(
										box, camera),
								blockScale, anchorX, anchorY);
					}
				}
			}
		}
		if (!projectedHeight.hasProjectedPoint) {
			return new ProjectedScale(
					estimateThicknessByDistance(
							box, camera),
					blockScale, anchorX, anchorY);
		}

		float projectedHeightInShapeSpace = Math.max(
				(projectedHeight.maxV
						- projectedHeight.minV) * 2.0F,
				0.0001F);
		float worldHeight =
				Math.max((float) box.getYsize(), 0.0001F);
		float thicknessScale = Mth.clamp(
				projectedHeightInShapeSpace
						/ worldHeight * 8.0F,
				0.18F,
				2.6F);
		return new ProjectedScale(
				thicknessScale,
				blockScale, anchorX, anchorY);
	}

	/**
	 * Shape units (half the source height = 1) per world block at a point whose clip-space w is {@code clipW}: the
	 * projection's vertical scale over the depth, unclamped (the aura thickness scale clamps a box-based estimate).
	 */
	static float shapeUnitsPerBlock(Matrix4f projection, float clipW) {
		return projection.m11() / Math.max(clipW, 0.05F);
	}

	/**
	 * What turns a depth into a distance: a depth d lies near / ((1 - d) + d x nearOverFar) blocks before the eye.
	 *
	 * @param near        the near plane, in blocks
	 * @param nearOverFar the near plane over the far one, 0 without a far one
	 */
	record DepthRange(float near, float nearOverFar) {
		/** Of a perspective projection, also one that view bobbing or a hurt tilt has been multiplied into. */
		static DepthRange of(Matrix4f projection) {
			float length = projection.m03() * projection.m03() + projection.m13() * projection.m13()
					+ projection.m23() * projection.m23();
			float scale = -(projection.m02() * projection.m03() + projection.m12() * projection.m13()
					+ projection.m22() * projection.m23()) / length;
			float offset = projection.m32() + scale * projection.m33();
			return new DepthRange(offset / (scale - 1.0F), Math.max((scale + 1.0F) / (scale - 1.0F), 0.0F));
		}
	}

	private static boolean projectCorner(
			ProjectedHeight height,
			double x,
			double y,
			double z,
			Vec3 camera,
			Matrix4f modelView,
			Matrix4f projection) {
		Vector4f corner = projectPosition(x, y, z, camera, modelView, projection);
		if (corner.w <= 0.0001F) {
			return false;
		}
		float inverseW = 1.0F / corner.w;
		float ndcX = corner.x * inverseW;
		float ndcY = corner.y * inverseW;
		float ndcZ = corner.z * inverseW;
		if (!Float.isFinite(ndcX)
				|| !Float.isFinite(ndcY)
				|| !Float.isFinite(ndcZ)) {
			return false;
		}
		if (ndcZ >= -1.0F && ndcZ <= 1.0F) {
			height.include(ndcY * 0.5F + 0.5F);
		}
		return true;
	}

	static Vector4f projectPosition(double x, double y, double z, Vec3 camera,
			Matrix4f modelView, Matrix4f projection) {
		Vector4f corner = new Vector4f(
				(float) (x - camera.x), (float) (y - camera.y), (float) (z - camera.z), 1.0F);
		modelView.transform(corner);
		return projection.transform(corner);
	}

	private static float estimateThicknessByDistance(
			AABB box,
			Vec3 camera) {
		double distance = Math.sqrt(Math.max(
				box.getCenter().distanceToSqr(camera),
				0.0001D));
		return Mth.clamp(
				8.0F / Math.max((float) distance, 0.25F),
				0.18F,
				2.6F);
	}

	private static void ensureMaskTarget(int width, int height) {
		if (maskTarget != null
				&& maskTargetWidth == width
				&& maskTargetHeight == height) {
			return;
		}
		if (maskTarget != null) {
			maskTarget.destroyBuffers();
		}
		maskTarget = new TextureTarget(
				width, height, true, Minecraft.ON_OSX);
		maskTargetWidth = width;
		maskTargetHeight = height;
	}

	private static void ensureAuraTarget(int width, int height) {
		if (auraTarget != null
				&& auraTargetWidth == width
				&& auraTargetHeight == height) {
			return;
		}
		TextureTarget rested = restingAuraTarget;
		restingAuraTarget = auraTarget;
		auraTargetWidth = width;
		auraTargetHeight = height;
		if (rested != null && rested.width == width && rested.height == height) {
			auraTarget = rested;
			return;
		}
		if (rested != null) {
			rested.destroyBuffers();
		}
		// The depth holds each aura texel's entity depth when the aura joins the world before translucent terrain.
		auraTarget = new TextureTarget(
				width, height, true, Minecraft.ON_OSX);
		// It is smaller than the screen: enlarged texel by texel its edges would be stairs.
		auraTarget.setFilterMode(GL11.GL_LINEAR);
	}

	private static void releaseTargetsRaw() {
		if (maskTarget != null) {
			maskTarget.destroyBuffers();
			maskTarget = null;
		}
		if (auraTarget != null) {
			auraTarget.destroyBuffers();
			auraTarget = null;
		}
		if (restingAuraTarget != null) {
			restingAuraTarget.destroyBuffers();
			restingAuraTarget = null;
		}
		if (packSceneDepth != null) {
			packSceneDepth.destroyBuffers();
			packSceneDepth = null;
		}
		if (sceneColour != null) {
			sceneColour.destroyBuffers();
			sceneColour = null;
		}
		MASK_BUFFERS.release();
		ROUGH_OUTLINE_FIELD.release();
		OUTLINE_FIELD.release();
		maskTargetWidth = -1;
		maskTargetHeight = -1;
		auraTargetWidth = -1;
		auraTargetHeight = -1;
	}

	@ApiStatus.Internal
	public static void onClientTick() {
		if (Minecraft.getInstance().level != null) {
			return;
		}
		for (EntityMaskPostEffect effect : snapshot) {
			effect.clearQueue();
		}
		closeLoadedTargets();
	}

	@ApiStatus.Internal
	public static void onResourceManagerReload(
		ResourceManager resourceManager) {
		for (EntityMaskPostEffect effect : snapshot) {
			effect.runtimeFailure.reset();
			effect.clearQueue();
		}
		closeLoadedTargets();
	}

	@ApiStatus.Internal
	public static void resize(int width, int height) {
		closeLoadedTargets();
	}

	@ApiStatus.Internal
	public static void closeLoadedTargets() {
		if (maskTarget == null && auraTarget == null && packSceneDepth == null) {
			return;
		}
		Minecraft minecraft = Minecraft.getInstance();
		Runnable release = () -> {
			RenderStateScope state = RenderStateScope.capture();
			try {
				releaseTargetsRaw();
			}
			finally {
				state.restore(null);
			}
		};
		if (RenderSystem.isOnRenderThread()) {
			release.run();
		}
		else {
			minecraft.execute(release);
		}
	}

	/**
	 * Called by the core on the render thread when the game closes. The drawing state is not kept: Minecraft has freed its
	 * textures by then, and binding one of them again is a GL error.
	 */
	@ApiStatus.Internal
	public static void closeAtShutdown() {
		releaseTargetsRaw();
	}

	private static void runCapturePass(Runnable action) {
		int previous = CAPTURE_DEPTH.get();
		CAPTURE_DEPTH.set(previous + 1);
		try {
			action.run();
		}
		finally {
			if (previous == 0) {
				CAPTURE_DEPTH.remove();
			}
			else {
				CAPTURE_DEPTH.set(previous);
			}
		}
	}

	static void runCapturePassForTest(Runnable action) {
		runCapturePass(action);
	}

	static List<ResourceLocation> registeredOwnersForTest() {
		List<ResourceLocation> owners = new ArrayList<>();
		for (EntityMaskPostEffect effect : snapshot) {
			owners.add(effect.id());
		}
		return List.copyOf(owners);
	}

	static boolean supportsCaptureFormatForTest(
			VertexFormat format) {
		return ForcedMaskBuffer.supportsFormat(format);
	}

	/**
	 * What {@code source}, a material of an entity's format or a block's, is drawn into the mask in: whole where its picture
	 * covers. All materials with one picture have one type, whatever else they are drawn with, and so take one draw.
	 *
	 * @return null for what has no outline of its own: a glint, and what only the Stand queue draws
	 */
	@Nullable
	static RenderType maskRenderType(RenderType source) {
		if (source.format() == DefaultVertexFormat.BLOCK) {
			return new MaskRedirectRenderType(source);
		}
		RenderType material = ModRenderTypes.unqueued(source);
		if (material == null) {
			return null;
		}
		if (material instanceof RenderType.CompositeRenderType composite) {
			RenderType.CompositeState state = composite.state();
			if (state.transparencyState == RenderStateShard.GLINT_TRANSPARENCY) {
				return null;
			}
			// This shader draws the whole face, whatever its picture's alpha.
			if (state.shaderState == RenderStateShard.RENDERTYPE_ENTITY_SOLID_SHADER
					|| state.textureState == RenderStateShard.NO_TEXTURE) {
				return MaskRenderTypes.BY_PICTURE.apply(WHITE_TEXTURE, source.mode());
			}
			if (state.texturingState == RenderStateShard.DEFAULT_TEXTURING
					&& state.textureState instanceof RenderStateShard.TextureStateShard picture
					&& picture.texture.isPresent()) {
				return MaskRenderTypes.BY_PICTURE.apply(picture.texture.get(), source.mode());
			}
		}
		return new MaskRedirectRenderType(material, MaskRenderTypes.WITHOUT_PICTURE.apply(source.mode()));
	}

	private static RenderType createMaskRenderType(
			VertexFormat.Mode mode,
			RenderStateShard.EmptyTextureStateShard picture) {
		RenderStateShard.OutputStateShard output =
				new RenderStateShard.OutputStateShard(
						"jojo_ripples_entity_mask_target",
						() -> {
							TextureTarget target = maskTarget;
							if (target != null) {
								target.bindWrite(false);
							}
						},
						() -> {});
		RenderType.CompositeState state =
				RenderType.CompositeState.builder()
						.setTextureState(picture)
						.setShaderState(
								new RenderStateShard
										.ShaderStateShard(
												ModShaders::privateTargetEntityMask))
						.setTransparencyState(
								RenderStateShard.NO_TRANSPARENCY)
						.setDepthTestState(
								RenderStateShard.LEQUAL_DEPTH_TEST)
						.setCullState(RenderStateShard.NO_CULL)
						.setLightmapState(
								RenderStateShard.LIGHTMAP)
						.setOverlayState(RenderStateShard.OVERLAY)
						.setOutputState(output)
						.setWriteMaskState(
								RenderStateShard.COLOR_DEPTH_WRITE)
						.createCompositeState(false);
		return new MaskRedirectRenderType(RenderType.create(
				"jojo_ripples_entity_mask",
				DefaultVertexFormat.NEW_ENTITY,
				mode,
				RenderType.BIG_BUFFER_SIZE,
				false,
				false,
				state));
	}

	@FunctionalInterface
	public interface Compositor {
		void composite(EntityMaskCompositeContext context);
	}

	/** Of one of the two: an entity or a subject. */
	private record QueuedRequest(
			@Nullable Entity entity,
			@Nullable MaskSubject subject,
			Object groupKey,
			Reach reach,
			boolean overStands) {}

	private record FrameEffect(
			EntityMaskPostEffect effect,
			List<QueuedRequest> requests) {}

	private record PreparedRequest(
			QueuedRequest request,
			@Nullable EntityRenderer<?> renderer,
			Vec3 renderOffset,
			float partialTick) {
		@Nullable
		private Entity entity() {
			return request.entity();
		}

		private Object groupKey() {
			return request.groupKey();
		}

		private Reach reach() {
			return request.reach();
		}
	}

	private record RenderGroup(
			Object key,
			List<PreparedRequest> requests,
			List<Entity> entities,
			float reach,
			float auraThicknessScale,
			float blockScale,
			float anchorX,
			float anchorY) {}

	private static final class MutableRenderGroup {
		private final Object key;
		private final List<PreparedRequest> requests =
				new ArrayList<>();
		private float auraThicknessScale = 0.18F;
		private float blockScale;
		private float anchorX;
		private float anchorY;

		private MutableRenderGroup(Object key) {
			this.key = key;
		}

		private void add(
				PreparedRequest request,
				ProjectedScale projected) {
			if (requests.isEmpty()) {
				anchorX = projected.anchorX();
				anchorY = projected.anchorY();
			}
			requests.add(request);
			auraThicknessScale = Math.max(
					auraThicknessScale,
					projected.auraThicknessScale());
			blockScale = Math.max(blockScale, projected.blockScale());
		}

		private RenderGroup freeze() {
			List<Entity> entities = requests.stream()
					.map(PreparedRequest::entity)
					.filter(Objects::nonNull)
					.toList();
			float reach = 0.0F;
			for (PreparedRequest request : requests) {
				reach = Math.max(reach, request.reach().shapeUnits(auraThicknessScale, blockScale));
			}
			return new RenderGroup(
					key,
					List.copyOf(requests),
					entities,
					reach,
					auraThicknessScale,
					blockScale,
					anchorX,
					anchorY);
		}
	}

	private record ProjectedScale(
			float auraThicknessScale,
			float blockScale,
			float anchorX,
			float anchorY) {}

	static final class FailureEpisodeLatch {
		private boolean reported;

		boolean tryReportFailure() {
			if (reported) {
				return false;
			}
			reported = true;
			return true;
		}

		void settleBatch(
				boolean attemptedGroup,
				boolean groupFailed) {
			if (attemptedGroup && !groupFailed) {
				reported = false;
			}
		}

		boolean isReported() {
			return reported;
		}

		void reset() {
			reported = false;
		}
	}

	/** A part of the screen in framebuffer UV, 0 to 1. */
	record ScreenRect(
			float minU,
			float minV,
			float maxU,
			float maxV) {
		static ScreenRect empty() {
			return new ScreenRect(
					0.0F, 0.0F, 0.0F, 0.0F);
		}

		static ScreenRect fromUnclamped(
				float minU,
				float minV,
				float maxU,
				float maxV) {
			if (maxU <= 0.0F
					|| minU >= 1.0F
					|| maxV <= 0.0F
					|| minV >= 1.0F) {
				return empty();
			}
			return new ScreenRect(
					Mth.clamp(minU, 0.0F, 1.0F),
					Mth.clamp(minV, 0.0F, 1.0F),
					Mth.clamp(maxU, 0.0F, 1.0F),
					Mth.clamp(maxV, 0.0F, 1.0F));
		}

		boolean isEmpty() {
			return maxU <= minU || maxV <= minV;
		}
	}

	private static final class ProjectedHeight {
		private boolean hasProjectedPoint;
		private float minV = Float.POSITIVE_INFINITY;
		private float maxV = Float.NEGATIVE_INFINITY;

		private void include(float v) {
			hasProjectedPoint = true;
			minV = Math.min(minV, v);
			maxV = Math.max(maxV, v);
		}
	}

	/** What a renderer draws in a group's capture, of one group. */
	static final class ForcedMaskBuffer
			implements MultiBufferSource {
		private final MultiBufferSource.BufferSource delegate;
		private final MaskBuffers buffers;
		private final IdentityHashMap<RenderType, RenderType>
				maskRenderTypes = new IdentityHashMap<>();

		ForcedMaskBuffer(
				MultiBufferSource.BufferSource delegate,
				MaskBuffers buffers) {
			this.delegate = delegate;
			this.buffers = buffers;
		}

		@Override
		public VertexConsumer getBuffer(RenderType renderType) {
			VertexFormat format = renderType.format();
			if (format == DefaultVertexFormat.POSITION_TEX) {
				return DISCARDING_GLINT;
			}
			if (supportsFormat(format)) {
				RenderType maskRenderType =
						maskRenderTypes.computeIfAbsent(
								renderType,
								EntityMaskPostEffect::maskRenderType);
				if (maskRenderType != null) {
					buffers.keepOpen(maskRenderType);
					return delegate.getBuffer(maskRenderType);
				}
			}
			return DISCARDING_VERTICES;
		}

		private static boolean supportsFormat(
				VertexFormat format) {
			return format == DefaultVertexFormat.NEW_ENTITY
					|| format == DefaultVertexFormat.BLOCK;
		}
	}

	/**
	 * The buffers of a group: one for each mask type, all open until the group is drawn. Whatever turns a renderer asks for
	 * its materials in, each is one draw, and what it was given before stays good to write to. They go through the game's own
	 * buffer source, which Iris and the batching mods know. The memory is kept from group to group. Render thread.
	 */
	static final class MaskBuffers {
		/** Holds a player's model; a larger one lets it grow. */
		private static final int FIRST_BYTES = 32768;
		private final List<ByteBufferBuilder> memory =
				new ArrayList<>();
		private final SequencedMap<RenderType, ByteBufferBuilder>
				open = new LinkedHashMap<>();

		/** The source of the next group; the one before must be drawn. */
		MultiBufferSource.BufferSource begin() {
			open.clear();
			return MultiBufferSource.immediateWithBuffers(
					open, memory(0));
		}

		private void keepOpen(RenderType maskRenderType) {
			if (!open.containsKey(maskRenderType)) {
				open.put(maskRenderType, memory(open.size() + 1));
			}
		}

		private ByteBufferBuilder memory(int index) {
			if (index == memory.size()) {
				memory.add(new ByteBufferBuilder(FIRST_BYTES));
			}
			return memory.get(index);
		}

		void release() {
			open.clear();
			memory.forEach(ByteBufferBuilder::close);
			memory.clear();
		}
	}

	/** Draws into the mask, whatever its source draws into, and notes in {@link #MASK_EXTENT} what it covers. */
	private static final class MaskRedirectRenderType
			extends RenderType {
		private final RenderType source;

		/** A material whose picture only its own state knows: one that moves, several at once, a class of its own. */
		private MaskRedirectRenderType(
				RenderType material,
				RenderType mask) {
			super(
					"jojo_ripples_entity_mask_own_picture",
					mask.format(),
					mask.mode(),
					mask.bufferSize(),
					false,
					false,
					() -> {
						// Without a picture of its own it stays whole.
						RenderSystem.setShaderTexture(0, WHITE_TEXTURE);
						material.setupRenderState();
						RenderSystem.colorMask(true, true, true, true);
						RenderSystem.depthMask(true);
						mask.setupRenderState();
					},
					() -> {
						mask.clearRenderState();
						material.clearRenderState();
					});
			this.source = material;
		}

		private MaskRedirectRenderType(RenderType source) {
			super(
					"jojo_ripples_entity_mask_redirect",
					source.format(),
					source.mode(),
					source.bufferSize(),
					source.affectsCrumbling(),
					source.sortOnUpload(),
					() -> {
						source.setupRenderState();
						TextureTarget target = maskTarget;
						if (target != null) {
							target.bindWrite(false);
						}
					},
					source::clearRenderState);
			this.source = source;
		}

		@Override
		public void draw(MeshData mesh) {
			MASK_EXTENT.add(mesh);
			super.draw(mesh);
		}

		@Override
		public String toString() {
			return name + "[" + source + "]";
		}
	}

	private static final class DiscardingVertexConsumer
			implements VertexConsumer {
		@Override
		public VertexConsumer addVertex(
				float x, float y, float z) {
			return this;
		}

		@Override
		public VertexConsumer setColor(
				int red, int green, int blue, int alpha) {
			return this;
		}

		@Override
		public VertexConsumer setUv(float u, float v) {
			return this;
		}

		@Override
		public VertexConsumer setUv1(int u, int v) {
			return this;
		}

		@Override
		public VertexConsumer setUv2(int u, int v) {
			return this;
		}

		@Override
		public VertexConsumer setNormal(
				float x, float y, float z) {
			return this;
		}

		// Sodium's VertexBufferWriter, which the core's mixin plugin adds to this class when Sodium is present; its raw
		// writes are dropped as the vertex-by-vertex ones are (sodium$-prefixed in newer Sodium, plain in older).
		public void sodium$push(MemoryStack stack, long pointer, int count, VertexFormat format) {
		}

		public void push(MemoryStack stack, long pointer, int count, VertexFormat format) {
		}
	}

	private static final class MaskRenderTypes {
		private static final BiFunction<ResourceLocation, VertexFormat.Mode, RenderType>
				BY_PICTURE = Util.memoize((picture, mode) ->
						createMaskRenderType(mode,
								new RenderStateShard.TextureStateShard(
										picture, false, false)));
		private static final Function<VertexFormat.Mode, RenderType>
				WITHOUT_PICTURE = Util.memoize(mode ->
						createMaskRenderType(mode,
								RenderStateShard.NO_TEXTURE));
	}

	private static final class RenderStateScope {
		private final RenderTargetState targetState;
		private final GlStateBackup glState;
		/** The backup keeps the scissor's switch alone. */
		private final int[] scissorBox;
		private final float[] shaderColor;
		@Nullable private final ShaderInstance shader;
		private final Matrix4f projection;
		private final VertexSorting vertexSorting;
		private final Matrix4f modelView;
		private final Matrix4f textureMatrix;
		private final int activeTexture;
		private final int[] textureBindings;
		private final int[] shaderTextures;

		private RenderStateScope(
				RenderTargetState targetState,
				GlStateBackup glState,
				int[] scissorBox,
				float[] shaderColor,
				@Nullable ShaderInstance shader,
				Matrix4f projection,
				VertexSorting vertexSorting,
				Matrix4f modelView,
				Matrix4f textureMatrix,
				int activeTexture,
				int[] textureBindings,
				int[] shaderTextures) {
			this.targetState = targetState;
			this.glState = glState;
			this.scissorBox = scissorBox;
			this.shaderColor = shaderColor;
			this.shader = shader;
			this.projection = projection;
			this.vertexSorting = vertexSorting;
			this.modelView = modelView;
			this.textureMatrix = textureMatrix;
			this.activeTexture = activeTexture;
			this.textureBindings = textureBindings;
			this.shaderTextures = shaderTextures;
		}

		private static RenderStateScope capture() {
			RenderTargetState targetState =
					new RenderTargetState();
			GlStateBackup glState = new GlStateBackup();
			float[] shaderColor =
					RenderSystem.getShaderColor().clone();
			ShaderInstance shader = RenderSystem.getShader();
			Matrix4f projection = new Matrix4f(
					RenderSystem.getProjectionMatrix());
			VertexSorting vertexSorting =
					RenderSystem.getVertexSorting();
			Matrix4f modelView = new Matrix4f(
					RenderSystem.getModelViewMatrix());
			Matrix4f textureMatrix = new Matrix4f(
					RenderSystem.getTextureMatrix());
			int activeTexture =
					GlStateManager._getActiveTexture();
			int[] textureBindings =
					new int[TRACKED_TEXTURE_UNITS];
			int[] shaderTextures =
					new int[TRACKED_TEXTURE_UNITS];
			for (int i = 0;
					i < TRACKED_TEXTURE_UNITS;
					i++) {
				GlStateManager._activeTexture(
						GL13.GL_TEXTURE0 + i);
				textureBindings[i] = GL11.glGetInteger(
						GL11.GL_TEXTURE_BINDING_2D);
				shaderTextures[i] =
						RenderSystem.getShaderTexture(i);
			}
			GlStateManager._activeTexture(activeTexture);
			targetState.capture();
			RenderSystem.backupGlState(glState);
			int[] scissorBox = new int[4];
			GL11.glGetIntegerv(GL11.GL_SCISSOR_BOX, scissorBox);
			return new RenderStateScope(
					targetState,
					glState,
					scissorBox,
					shaderColor,
					shader,
					projection,
					vertexSorting,
					modelView,
					textureMatrix,
					activeTexture,
					textureBindings,
					shaderTextures);
		}

		private PackFinalTarget packFinalTarget() {
			return new PackFinalTarget(targetState.drawFramebuffer(), targetState.viewportX(), targetState.viewportY(),
					Math.max(1, targetState.viewportWidth()), Math.max(1, targetState.viewportHeight()));
		}

		/** @param logicalMainTarget under an Iris pack, the main target that takes the logical binding back first */
		private void restore(@Nullable RenderTarget logicalMainTarget) {
			if (logicalMainTarget != null) {
				targetState.restoreAfterLogicalMainTarget(logicalMainTarget);
			}
			else {
				targetState.restore();
			}
			RenderSystem.restoreGlState(glState);
			GlStateManager._scissorBox(scissorBox[0], scissorBox[1], scissorBox[2], scissorBox[3]);
			RenderSystem.setProjectionMatrix(
					projection, vertexSorting);
			RenderSystem.getModelViewStack().set(modelView);
			RenderSystem.applyModelViewMatrix();
			RenderSystem.setTextureMatrix(textureMatrix);
			RenderSystem.setShaderColor(
					shaderColor[0],
					shaderColor[1],
					shaderColor[2],
					shaderColor[3]);
			for (int i = 0;
					i < TRACKED_TEXTURE_UNITS;
					i++) {
				GlStateManager._activeTexture(
						GL13.GL_TEXTURE0 + i);
				GlStateManager._bindTexture(
						textureBindings[i]);
				RenderSystem.setShaderTexture(
						i, shaderTextures[i]);
			}
			GlStateManager._activeTexture(activeTexture);
			RenderSystem.setShader(() -> shader);
		}

	}

}
