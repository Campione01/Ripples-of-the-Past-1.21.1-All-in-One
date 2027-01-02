package rotp.core.client.rendertype;

import java.util.Optional;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.function.Supplier;

import javax.annotation.Nullable;

import rotp.core.api.client.render.ClientRenderCompatibility;
import rotp.core.api.client.render.EntityMaskPostEffect;
import rotp.core.compat.v1_21_4.renderstate.RenderStateCrutches;
import rotp.core.client.entityrender.stand.StandEntityRenderState;
import rotp.core.client.shader.ModShaders;
import rotp.core.client.shader.StandDrainProfile;
import rotp.core.client.shader.StandSurfaceComparison;
import rotp.core.client.shader.StandSurfaceDraw;
import rotp.core.client.shader.StandTranslucencyFramebuffer;
import rotp.core.client.shader.SurfaceCrowd;
import rotp.core.client.shader.SurfaceRange;
import rotp.core.client.shader.core.RenderTargetState;
import rotp.core.core.JojoMod;
import com.google.common.base.Suppliers;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat.Mode;

import net.minecraft.Util;
import net.minecraft.client.renderer.RenderStateShard;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FastColor;
import net.minecraft.util.Mth;

public final class ModRenderTypes extends RenderType {
	private static final RenderStateShard.ShaderStateShard RENDERTYPE_STAND_TRANSLUCENT_SHADER =
			new RenderStateShard.ShaderStateShard(() -> ModShaders.getInstance().coreStandTranslucent);
	private static final RenderStateShard.ShaderStateShard RENDERTYPE_STAND_TRANSLUCENT_UNLIT_SHADER =
			new RenderStateShard.ShaderStateShard(() -> standProgram(true));
	private static final RenderStateShard.TransparencyStateShard STAND_SURFACE_DIAGNOSTIC_TRANSPARENCY =
			new RenderStateShard.TransparencyStateShard(JojoMod.MOD_ID + ":stand_surface_diagnostic",
					() -> {
						// Keep only the nearest surface's premultiplied RGBA in the body scratch target.
						RenderSystem.enableBlend();
						RenderSystem.blendFuncSeparate(
								GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ZERO,
								GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ZERO);
					}, () -> {
						RenderSystem.disableBlend();
						RenderSystem.defaultBlendFunc();
					});
	private static final RenderStateShard.TransparencyStateShard STAND_SURFACE_GLOW_TRANSPARENCY =
			new RenderStateShard.TransparencyStateShard(JojoMod.MOD_ID + ":stand_surface_glow",
					() -> {
						// Binary glow texels replace lit RGB without adding a second coverage layer.
						RenderSystem.enableBlend();
						RenderSystem.blendFuncSeparate(
								GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ZERO,
								GlStateManager.SourceFactor.ZERO, GlStateManager.DestFactor.ONE);
					}, () -> {
						RenderSystem.disableBlend();
						RenderSystem.defaultBlendFunc();
					});
	private static final RenderStateShard.TransparencyStateShard STAND_VIEW_VEIL_TRANSPARENCY =
			new RenderStateShard.TransparencyStateShard(JojoMod.MOD_ID + ":stand_view_veil",
					() -> {
						// Nothing of its own: it only takes away from the premultiplied colour and coverage drawn before it.
						RenderSystem.enableBlend();
						RenderSystem.blendFuncSeparate(
								GlStateManager.SourceFactor.ZERO, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA,
								GlStateManager.SourceFactor.ZERO, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA);
					}, () -> {
						RenderSystem.disableBlend();
						RenderSystem.defaultBlendFunc();
					});
	private static final Function<ResourceLocation, RenderType> STAND_VIEW_VEIL = Util.memoize(texture -> {
		RenderType.CompositeState state = RenderType.CompositeState.builder()
				.setShaderState(RENDERTYPE_STAND_TRANSLUCENT_SHADER)
				.setTextureState(new RenderStateShard.TextureStateShard(texture, false, false))
				.setTransparencyState(STAND_VIEW_VEIL_TRANSPARENCY)
				.setCullState(NO_CULL)
				.setLightmapState(LIGHTMAP)
				.setOverlayState(OVERLAY)
				.setOutputState(MAIN_TARGET)
				.setWriteMaskState(COLOR_WRITE)
				.createCompositeState(false);
		return create(JojoMod.MOD_ID + ":stand_view_veil", DefaultVertexFormat.NEW_ENTITY,
				VertexFormat.Mode.QUADS, 1536, false, false, state);
	});
	private static final RenderStateShard.ShaderStateShard STAND_GLOW_SHADER =
			new RenderStateShard.ShaderStateShard(() -> ModShaders.getInstance().coreStandGlow);
	private static final RenderStateShard.TransparencyStateShard STAND_GLOW_TRANSPARENCY =
			new RenderStateShard.TransparencyStateShard(JojoMod.MOD_ID + ":stand_glow",
					() -> {
						// The program has multiplied the source alpha in, as the queue's premultiplied targets need.
						RenderSystem.enableBlend();
						RenderSystem.blendFuncSeparate(
								GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE,
								GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE);
					}, () -> {
						RenderSystem.disableBlend();
						RenderSystem.defaultBlendFunc();
					});
	private static final RenderTargetState STAND_OUTLINE_TARGET_STATE = new RenderTargetState();
	private static boolean restoreIrisWorldTargetAfterOutline;
	private static final RenderStateShard.OutputStateShard STAND_TRANSLUCENCY_TARGET =
			new RenderStateShard.OutputStateShard(JojoMod.MOD_ID + ":stand_translucency_target",
					ModRenderTypes::bindStandTranslucencyTarget,
					ModRenderTypes::restoreStandTranslucencyTarget);
	private static final RenderStateShard.OutputStateShard STAND_OUTLINE_TARGET =
			new RenderStateShard.OutputStateShard(JojoMod.MOD_ID + ":stand_outline_target",
					ModRenderTypes::bindStandOutlineTarget,
					ModRenderTypes::restoreStandOutlineTarget);

	/** The queue's materials drawn with the unlit program; the queue's draw picks its program by them. */
	private static final Set<RenderType> UNLIT_MATERIALS = ConcurrentHashMap.newKeySet();
	private static final BiFunction<ResourceLocation, StandTranslucentState, RenderType> STAND_TRANSLUCENT = Util.memoize(
			(texture, renderState) -> {
				RenderType.CompositeState state = RenderType.CompositeState.builder()
						.setShaderState(renderState.unlit ? RENDERTYPE_STAND_TRANSLUCENT_UNLIT_SHADER
								: RENDERTYPE_STAND_TRANSLUCENT_SHADER)
						.setTextureState(new RenderStateShard.TextureStateShard(texture, false, false))
						.setTransparencyState(renderState.coverageGlow ? STAND_SURFACE_GLOW_TRANSPARENCY
								: renderState.nearestSurface ? STAND_SURFACE_DIAGNOSTIC_TRANSPARENCY : TRANSLUCENT_TRANSPARENCY)
						.setCullState(renderState.cull ? CULL : NO_CULL)
						.setLightmapState(LIGHTMAP)
						.setOverlayState(OVERLAY)
						.setOutputState(renderState.isolatedOutput ? MAIN_TARGET : STAND_TRANSLUCENCY_TARGET)
						.setWriteMaskState(renderState.depthWrite ? COLOR_DEPTH_WRITE : COLOR_WRITE)
						.setLayeringState(renderState.skinOverlay ? CustomRenderType.SKIN_OVERLAY_DEPTH_BIAS : NO_LAYERING)
						.createCompositeState(renderState.outline);
				String suffix = (renderState.nearestSurface ? "_surface_diagnostic" : "")
						+ (renderState.coverageGlow ? "_surface_glow" : "")
						+ (renderState.cull ? "_cull" : "")
						+ (renderState.depthWrite ? "" : "_no_depth_write")
						+ (renderState.unlit ? "_unlit" : "")
						+ (renderState.skinOverlay ? "_skin_overlay" : "");
				RenderType type = create(JojoMod.MOD_ID + ":stand_translucent" + suffix, DefaultVertexFormat.NEW_ENTITY,
						VertexFormat.Mode.QUADS, 1536, true, true, state);
				if (renderState.unlit) {
					UNLIT_MATERIALS.add(type);
				}
				return type;
			});
	/** The queue's materials drawn with the glow program. */
	private static final Set<RenderType> GLOW_MATERIALS = ConcurrentHashMap.newKeySet();
	private static final Function<StandGlowState, RenderType> STAND_GLOW = Util.memoize(glow -> {
		RenderType.CompositeState state = RenderType.CompositeState.builder()
				.setShaderState(STAND_GLOW_SHADER)
				.setTransparencyState(STAND_GLOW_TRANSPARENCY)
				.setCullState(glow.cull ? CULL : NO_CULL)
				.setOutputState(MAIN_TARGET)
				.setWriteMaskState(glow.depthWrite ? COLOR_DEPTH_WRITE : COLOR_WRITE)
				.createCompositeState(false);
		RenderType type = create(JojoMod.MOD_ID + ":stand_glow" + (glow.cull ? "_cull" : "")
				+ (glow.depthWrite ? "" : "_no_depth_write"), DefaultVertexFormat.POSITION_COLOR, glow.mode, glow.bufferSize,
				false, glow.sorted, state);
		GLOW_MATERIALS.add(type);
		return type;
	});
	private static final Function<ResourceLocation, RenderType> STAND_OUTLINE = Util.memoize(texture -> {
		RenderType.CompositeState state = RenderType.CompositeState.builder()
				.setShaderState(RENDERTYPE_OUTLINE_SHADER)
				.setTextureState(new RenderStateShard.TextureStateShard(texture, false, false))
				.setCullState(NO_CULL)
				.setDepthTestState(NO_DEPTH_TEST)
				.setOutputState(STAND_OUTLINE_TARGET)
				.createCompositeState(OutlineProperty.IS_OUTLINE);
		return create(JojoMod.MOD_ID + ":stand_outline", DefaultVertexFormat.POSITION_TEX_COLOR,
				VertexFormat.Mode.QUADS, 1536, false, false, state);
	});
	private static final int OUTLINE_FADE_STEPS = 64;
	// The game's outline program takes no opacity from its vertices, only from the shader colour, so each step is a material.
	private static final BiFunction<ResourceLocation, Integer, RenderType> FADED_OUTLINE = Util.memoize((texture, step) -> {
		RenderType.CompositeState state = RenderType.CompositeState.builder()
				.setShaderState(RENDERTYPE_OUTLINE_SHADER)
				.setTextureState(new RenderStateShard.TextureStateShard(texture, false, false))
				.setTexturingState(new RenderStateShard.TexturingStateShard(JojoMod.MOD_ID + ":faded_outline_" + step,
						() -> RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, (float) step / OUTLINE_FADE_STEPS),
						() -> RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F)))
				.setCullState(NO_CULL)
				.setDepthTestState(NO_DEPTH_TEST)
				.setOutputState(STAND_OUTLINE_TARGET)
				.createCompositeState(OutlineProperty.IS_OUTLINE);
		return create(JojoMod.MOD_ID + ":faded_outline", DefaultVertexFormat.POSITION_TEX_COLOR,
				VertexFormat.Mode.QUADS, 1536, false, false, state);
	});
	// RenderType.entityTranslucent without its depth write, for the Iris shadow pass of standTranslucentNoDepthWrite
	private static final Function<ResourceLocation, RenderType> ENTITY_TRANSLUCENT_NO_DEPTH_WRITE = Util.memoize(texture -> {
		RenderType.CompositeState state = RenderType.CompositeState.builder()
				.setShaderState(RENDERTYPE_ENTITY_TRANSLUCENT_SHADER)
				.setTextureState(new RenderStateShard.TextureStateShard(texture, false, false))
				.setTransparencyState(TRANSLUCENT_TRANSPARENCY)
				.setCullState(NO_CULL)
				.setLightmapState(LIGHTMAP)
				.setOverlayState(OVERLAY)
				.setWriteMaskState(COLOR_WRITE)
				.createCompositeState(false);
		return create(JojoMod.MOD_ID + ":entity_translucent_no_depth_write", DefaultVertexFormat.NEW_ENTITY,
				VertexFormat.Mode.QUADS, 1536, true, true, state);
	});
	private static final RenderStateShard.WriteMaskStateShard NO_WRITE = new RenderStateShard.WriteMaskStateShard(false, false);
	private static final RenderType NO_SHADOW = new NoShadowRenderType();
	// The pack-lit nearest-surface body (StandShaderLitSurface): vanilla's entityTranslucent[Cull] with the alpha factors
	// (ONE_MINUS_DST_ALPHA, ONE). The stored alpha a + d - a*d is vanilla's (ONE, ONE_MINUS_SRC_ALPHA) rearranged, so any pack
	// sees the same picture; the factors let a pack tell the Stand body apart through Iris's blendFunc uniform (ITRP t85).
	private static final RenderStateShard.TransparencyStateShard STAND_SHADER_LIT_TRANSPARENCY =
			new RenderStateShard.TransparencyStateShard(JojoMod.MOD_ID + ":stand_shader_lit",
					() -> {
						RenderSystem.enableBlend();
						RenderSystem.blendFuncSeparate(
								GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA,
								GlStateManager.SourceFactor.ONE_MINUS_DST_ALPHA, GlStateManager.DestFactor.ONE);
					}, () -> {
						RenderSystem.disableBlend();
						RenderSystem.defaultBlendFunc();
					});
	private static final BiFunction<ResourceLocation, Boolean, RenderType> STAND_SHADER_LIT = Util.memoize(
			(texture, cull) -> {
				RenderType.CompositeState state = RenderType.CompositeState.builder()
						.setShaderState(cull ? RENDERTYPE_ENTITY_TRANSLUCENT_CULL_SHADER : RENDERTYPE_ENTITY_TRANSLUCENT_SHADER)
						.setTextureState(new RenderStateShard.TextureStateShard(texture, false, false))
						.setTransparencyState(STAND_SHADER_LIT_TRANSPARENCY)
						.setCullState(cull ? CULL : NO_CULL)
						.setLightmapState(LIGHTMAP)
						.setOverlayState(OVERLAY)
						.createCompositeState(true);
				return create(JojoMod.MOD_ID + ":stand_shader_lit" + (cull ? "_cull" : ""), DefaultVertexFormat.NEW_ENTITY,
						VertexFormat.Mode.QUADS, 1536, true, true, state);
			});

	private static final Function<ResourceLocation, RenderType> STAND_EMISSIVE_QUADS = Util.memoize(texture ->
			new StandQuadsRenderType(
					STAND_TRANSLUCENT.apply(texture, new StandTranslucentState(true, true, false, true).withUnlit(true)),
					STAND_TRANSLUCENT.apply(texture, new StandTranslucentState(true, true).withUnlit(true)),
					NO_SHADOW));

	private static final FrameScopedPool<SurfaceShape, StandSurfaceRenderType> SURFACE_TYPES =
			new FrameScopedPool<>(StandSurfaceRenderType::new);
	/** False only while a measuring client compares the earlier drawing (StandSurfaceComparison); read once per frame. */
	private static boolean surfaceFastPaths = true;
	/** The materials of a queued layer, per ordinary type it asks for; those types are themselves kept for good. */
	private static final Function<RenderType, SurfaceShape> QUEUED_LAYERS = Util.memoize(ModRenderTypes::queuedLayer);
	private static final Supplier<SurfaceShape> QUEUED_GLINT = Suppliers.memoize(() ->
			queuedLayer(RenderType.armorEntityGlint(), QueuedLayerMaterial.Blend.GLINT, NO_SHADOW));
	private static final Function<RenderType, SurfaceShape> QUEUED_ITEM_GLINTS = Util.memoize(glint ->
			queuedLayer(glint, QueuedLayerMaterial.Blend.ITEM_GLINT, NO_SHADOW));
	/** A swirl moves by being a new type at every use: kept in QUEUED_LAYERS, each of them would stay for good. */
	private static final FrameScopedPool<SwirlKind, SwirlSlot> QUEUED_SWIRLS = new FrameScopedPool<>(SwirlSlot::new);
	/** What the layers being drawn lie on; null while a surface is a thing of its own. */
	@Nullable private static StandSurfaceRenderType layeredPart;
	private static int layeredPartOrder;

	@Deprecated
	private ModRenderTypes(String name, VertexFormat format, Mode mode, int bufferSize,
			boolean affectsCrumbling, boolean sortOnUpload, Runnable setupState, Runnable clearState) {
		super(name, format, mode, bufferSize, affectsCrumbling, sortOnUpload, setupState, clearState);
	}

	public static RenderType standTranslucent(ResourceLocation texture, boolean outline) {
		return queuedStandTranslucent(texture, outline, false);
	}

	public static RenderType standTranslucent(ResourceLocation texture) {
		return standTranslucent(texture, true);
	}

	public static RenderType standTranslucentCull(ResourceLocation texture) {
		return queuedStandTranslucent(texture, true, true);
	}

	/**
	 * {@link #standTranslucent(ResourceLocation, boolean)} for an effect that gives off its own light, such as fire: drawn
	 * unlit, in its vertex colours. Vanilla's entity lighting gives the same to a face whose normal is within 51.8 degrees
	 * of up; a shader pack writes each quad's face normal over the one given, so through the lit program a flame facing the
	 * camera darkened as the camera looked up. As light it casts no shadow: a pack's shadow pass draws nothing of it.
	 */
	public static RenderType standEmissive(ResourceLocation texture, boolean outline) {
		return queuedStandTranslucent(texture, outline, false, true);
	}

	public static RenderType standEmissive(ResourceLocation texture) {
		return standEmissive(texture, true);
	}

	public static RenderType standEmissiveCull(ResourceLocation texture) {
		return queuedStandTranslucent(texture, true, true, true);
	}

	/**
	 * {@link #standEmissiveCull(ResourceLocation)} for quads that are each a small thing of their own and come by the hundred,
	 * such as particles or bullet trails. A texture has one type, so its quads share a mesh; the Stand queue sorts each of
	 * them among the other surfaces by its own depth, as a type per quad would have it. Whoever writes a quad must not end
	 * the batch: a particle writes into StandParticleBatch, which is ended once for all of them.
	 */
	public static RenderType standEmissiveQuads(ResourceLocation texture) {
		return surfaceFastPaths ? STAND_EMISSIVE_QUADS.apply(texture) : standEmissiveCull(texture);
	}

	/** Whether this is a type of {@link #standEmissiveQuads}, the same one at every use. */
	public static boolean isStandQuads(RenderType renderType) {
		return renderType instanceof StandQuadsRenderType;
	}

	/**
	 * {@link #standTranslucent(ResourceLocation)} for an effect that must not hide what lies behind it, such as a dome
	 * around a Stand user (1.16 DomainRenderer drew its spheres with depthMask false): the same blending and queue, no
	 * culling, no outline, and no depth write, so the far side of a sphere, another layer inside it and a Stand within it
	 * blend through its near side. The world still hides it.
	 */
	public static RenderType standTranslucentNoDepthWrite(ResourceLocation texture) {
		return queuedNoDepthWrite(texture, false);
	}

	/** {@link #standTranslucentNoDepthWrite(ResourceLocation)} for an effect that gives off its own light (see standEmissive). */
	public static RenderType standEmissiveNoDepthWrite(ResourceLocation texture) {
		return queuedNoDepthWrite(texture, true);
	}

	/** {@link #standTranslucent} or {@link #standTranslucentCull} with the depth bias of {@link CustomRenderType#skinOverlay}. */
	public static RenderType standSkinOverlay(ResourceLocation texture, boolean outline, boolean cull) {
		return queuedSkinOverlay(texture, new StandTranslucentState(outline, cull, false, true),
				new StandTranslucentState(outline, cull), CustomRenderType.skinOverlay(texture));
	}

	/** {@link #standEmissiveNoDepthWrite} with the depth bias of {@link CustomRenderType#skinOverlay}. */
	public static RenderType standSkinOverlayEmissiveNoDepthWrite(ResourceLocation texture) {
		return queuedSkinOverlay(texture, new StandTranslucentState(false, false, false, true, false, false).withUnlit(true),
				new StandTranslucentState(false, false, false, false, false, false).withUnlit(true),
				ENTITY_TRANSLUCENT_NO_DEPTH_WRITE.apply(texture));
	}

	/**
	 * {@link RenderType#lightning()} for a glow that is no bolt of lightning, such as an energy column or a light trail. A
	 * shader pack draws that type with its own lightning program, which may darken the glow: under a pack it goes through
	 * the Stand queue instead, additive and in its vertex colours, and casts no shadow. Without one this is vanilla's type
	 * itself.
	 */
	public static RenderType standGlow() {
		return standGlow(RenderType.lightning(), true, true);
	}

	/**
	 * {@link #standGlow()} for a type of the caller's own: positions and colours, drawn with vanilla's lightning shader and
	 * additive blending. Under a pack every call gives another type, so a caller that ends its batch keeps the one it drew in.
	 *
	 * @param cull whether {@code glow} culls back faces
	 * @param depthWrite whether {@code glow} writes its depth
	 */
	public static RenderType standGlow(RenderType glow, boolean cull, boolean depthWrite) {
		return ClientRenderCompatibility.snapshot().irisShaderPackInUse() && ModShaders.getInstance().coreStandGlow != null
				? queuedGlow(glow, cull, depthWrite) : glow;
	}

	static RenderType queuedGlow(RenderType glow, boolean cull, boolean depthWrite) {
		int ownerId = RenderStateCrutches.currentStandEntityRenderState instanceof StandEntityRenderState state
				? state.entityId : 0;
		RenderType material = STAND_GLOW.apply(
				new StandGlowState(glow.mode(), glow.bufferSize(), glow.sortOnUpload(), cull, depthWrite));
		return surfaceType(material, material, glow, NO_SHADOW, 0.0, ownerId, true, surfaceGroupKey(), nextSurfaceOrder(),
				false, false, false, null, false);
	}

	private static RenderType queuedSkinOverlay(ResourceLocation texture, StandTranslucentState queued,
			StandTranslucentState fallback, RenderType shadowMaterial) {
		int ownerId = RenderStateCrutches.currentStandEntityRenderState instanceof StandEntityRenderState state
				? state.entityId : 0;
		RenderType material = STAND_TRANSLUCENT.apply(texture, queued.withSkinOverlay());
		return surfaceType(material, material, STAND_TRANSLUCENT.apply(texture, fallback.withSkinOverlay()), shadowMaterial,
				0.0, ownerId, true, surfaceGroupKey(), nextSurfaceOrder(), false, false, false, null, false);
	}

	private static RenderType queuedNoDepthWrite(ResourceLocation texture, boolean unlit) {
		int ownerId = RenderStateCrutches.currentStandEntityRenderState instanceof StandEntityRenderState state
				? state.entityId : 0;
		StandTranslucentState queued = new StandTranslucentState(false, false, false, true, false, false).withUnlit(unlit);
		StandTranslucentState fallback = new StandTranslucentState(false, false, false, false, false, false).withUnlit(unlit);
		return surfaceType(STAND_TRANSLUCENT.apply(texture, queued), STAND_TRANSLUCENT.apply(texture, queued),
				STAND_TRANSLUCENT.apply(texture, fallback), unlit ? NO_SHADOW : ENTITY_TRANSLUCENT_NO_DEPTH_WRITE.apply(texture), 0.0,
				ownerId, true, surfaceGroupKey(), nextSurfaceOrder(), false, false, false, null, false);
	}

	private static RenderType queuedStandTranslucent(ResourceLocation texture, boolean outline, boolean cull) {
		return queuedStandTranslucent(texture, outline, cull, false);
	}

	private static RenderType queuedStandTranslucent(ResourceLocation texture, boolean outline, boolean cull, boolean unlit) {
		int ownerId = RenderStateCrutches.currentStandEntityRenderState instanceof StandEntityRenderState state
				? state.entityId : 0;
		// Ordinary effects/trails keep their blending, but must share the body queue's depth ordering.
		return surfaceType(
				STAND_TRANSLUCENT.apply(texture, new StandTranslucentState(outline, cull, false, true).withUnlit(unlit)),
				STAND_TRANSLUCENT.apply(texture, new StandTranslucentState(outline, cull, false, true).withUnlit(unlit)),
				STAND_TRANSLUCENT.apply(texture, new StandTranslucentState(outline, cull).withUnlit(unlit)),
				unlit ? NO_SHADOW : RenderType.entityTranslucent(texture), 0.0, ownerId, true,
				surfaceGroupKey(), nextSurfaceOrder(), false, false, false, null, false);
	}

	private static Object surfaceGroupKey() {
		if (RenderStateCrutches.currentStandEntityRenderState instanceof StandEntityRenderState state
				&& state.surfaceDrawGroup != null) {
			return state.surfaceDrawGroup;
		}
		return layeredPart != null ? layeredPart.groupKey : new Object();
	}

	private static int nextSurfaceOrder() {
		if (RenderStateCrutches.currentStandEntityRenderState instanceof StandEntityRenderState state
				&& state.surfaceDrawGroup != null) {
			return state.surfaceDrawSequence++;
		}
		return layeredPart != null ? ++layeredPartOrder : 0;
	}

	/**
	 * Draws layers that lie on something drawn just before them outside a Stand's render, such as the clothes on a limb that
	 * is away from its body. Where that is in the Stand queue, all they queue joins its group, in the order they are drawn:
	 * in groups of their own, whichever has the farther middle would be covered by the other. What they ask an
	 * AlphaMultiBufferSource for by an ordinary type is queued too (overLayeredPart).
	 *
	 * @param part the type of what they lie on; null or a type outside the queue changes nothing
	 */
	public static void drawLayersOver(@Nullable RenderType part, Runnable layers) {
		StandSurfaceRenderType outerPart = layeredPart;
		int outerOrder = layeredPartOrder;
		layeredPart = part instanceof StandSurfaceRenderType surface ? surface : null;
		layeredPartOrder = layeredPart != null ? layeredPart.emissionOrder : 0;
		try {
			layers.run();
		}
		finally {
			layeredPart = outerPart;
			layeredPartOrder = outerOrder;
		}
	}

	/**
	 * What a layer that asks for {@code layer} is drawn in: on a part in the Stand queue, a type of that part's group. An
	 * ordinary type is drawn before the queue, whose depth test then leaves out the part's own skin beneath it, and a
	 * cut-out one stays opaque on a part that fades. A type the queue has or cannot take is left as it is.
	 */
	static RenderType overLayeredPart(RenderType layer) {
		if (layeredPart == null || layer instanceof StandSurfaceRenderType || QueuedLayerMaterial.Blend.of(layer) == null) {
			return layer;
		}
		return queuedOverPart(layer.name.equals("energy_swirl") ? queuedSwirl(layer) : QUEUED_LAYERS.apply(layer));
	}

	/**
	 * The enchantment glint of a layer, for a pass of its own over the piece just drawn. On a part in the Stand queue, where
	 * the piece is queued too (overLayeredPart), it follows the piece there; everywhere else it is vanilla's armour glint.
	 * Never both through one VertexMultiConsumer: a queued glint shares its buffer with the piece.
	 */
	public static RenderType layerGlint() {
		return layeredPart != null ? queuedOverPart(QUEUED_GLINT.get()) : RenderType.armorEntityGlint();
	}

	/**
	 * The enchantment glint of an item in the Stand queue, to be asked for within {@link #drawLayersOver} that item and drawn
	 * in {@link #layerGlintColor}.
	 *
	 * @param glint the ordinary type of it, one that draws into the bound target
	 */
	static RenderType itemGlint(RenderType glint) {
		return queuedOverPart(QUEUED_ITEM_GLINTS.apply(glint));
	}

	/**
	 * The colour to draw {@link #layerGlint} in: the strength the player has set for glints, faded with the part. A glint
	 * outside the queue takes no colour.
	 */
	public static int layerGlintColor(MultiBufferSource buffers) {
		// The glint's blending squares the colour.
		int light = Math.round(255.0F * RenderSystem.getShaderGlintAlpha() * Mth.sqrt(AlphaMultiBufferSource.alphaOf(buffers)));
		return FastColor.ARGB32.color(255, light, light, light);
	}

	private static RenderType queuedOverPart(SurfaceShape shape) {
		return surfaceType(shape.surfaceMaterial(), shape.ordinaryMaterial(), shape.fallbackMaterial(), shape.shadowMaterial(),
				0.0, layeredPart.ownerId, shape.consolidate(), surfaceGroupKey(), nextSurfaceOrder(), false, false, false, null,
				false);
	}

	private static SurfaceShape queuedSwirl(RenderType swirl) {
		SwirlKind kind = new SwirlKind(swirl.name, swirl.mode(), swirl.bufferSize(), swirl.affectsCrumbling());
		SwirlSlot slot = surfaceFastPaths && RenderSystem.isOnRenderThread() ? QUEUED_SWIRLS.acquire(kind) : new SwirlSlot(kind);
		slot.swirl = swirl;
		return slot.queued;
	}

	private static SurfaceShape queuedLayer(RenderType layer) {
		return queuedLayer(layer, QueuedLayerMaterial.Blend.of(layer), layer);
	}

	private static SurfaceShape queuedLayer(RenderType layer, QueuedLayerMaterial.Blend blend, RenderType shadowMaterial) {
		RenderType material = new QueuedLayerMaterial(layer, blend, true);
		return new SurfaceShape(material, material, new QueuedLayerMaterial(layer, blend, false), shadowMaterial, true, false,
				false, false, null, false, false);
	}

	/**
	 * A surface type for one use. Iris batches by RenderType identity, so every use within a frame needs its own instance;
	 * the same instances are handed out again in the next frame (see beginSurfaceFrame), or Iris would keep a vertex buffer
	 * per instance of every frame for ten seconds.
	 */
	private static StandSurfaceRenderType surfaceType(RenderType surfaceMaterial, RenderType ordinaryMaterial,
			RenderType fallbackMaterial, RenderType shadowMaterial, double viewDepth, int ownerId, boolean consolidate,
			Object groupKey, int emissionOrder, boolean bodyPass, boolean nearestSurface, boolean requiresSurfaceBody,
			Supplier<ShaderInstance> replayShader, boolean requiresQueuedBody) {
		return surfaceType(surfaceMaterial, ordinaryMaterial, fallbackMaterial, shadowMaterial, viewDepth, ownerId,
				consolidate, groupKey, emissionOrder, bodyPass, nearestSurface, requiresSurfaceBody, replayShader,
				requiresQueuedBody, false);
	}

	private static StandSurfaceRenderType surfaceType(RenderType surfaceMaterial, RenderType ordinaryMaterial,
			RenderType fallbackMaterial, RenderType shadowMaterial, double viewDepth, int ownerId, boolean consolidate,
			Object groupKey, int emissionOrder, boolean bodyPass, boolean nearestSurface, boolean requiresSurfaceBody,
			Supplier<ShaderInstance> replayShader, boolean requiresQueuedBody, boolean barrageBatch) {
		SurfaceShape shape = new SurfaceShape(surfaceMaterial, ordinaryMaterial, fallbackMaterial, shadowMaterial,
				consolidate, bodyPass, nearestSurface, requiresSurfaceBody, replayShader, requiresQueuedBody, barrageBatch);
		// An overlay's replay shader is often a new lambda per call: such shapes would only fill the pool.
		StandSurfaceRenderType type = surfaceFastPaths && replayShader == null && RenderSystem.isOnRenderThread()
				? SURFACE_TYPES.acquire(shape)
				: new StandSurfaceRenderType(shape);
		return type.use(viewDepth, ownerId, groupKey, emissionOrder);
	}

	/**
	 * Called at the start of every level render, before the shadow pass and the entities: the surface types handed out in
	 * the previous frame have all been drawn by then and may be handed out again.
	 */
	public static void beginSurfaceFrame() {
		surfaceFastPaths = !StandSurfaceComparison.earlierDrawing();
		SURFACE_TYPES.beginFrame();
		QUEUED_SWIRLS.beginFrame();
	}

	public static RenderType asStandBody(RenderType renderType) {
		if (renderType instanceof StandSurfaceRenderType surface) {
			if (surface.replayShader != null) {
				return renderType;
			}
			StandSurfaceRenderType body = surfaceType(surface.surfaceMaterial, surface.ordinaryMaterial,
					surface.fallbackMaterial, surface.shadowMaterial,
					surface.viewDepth, surface.ownerId, surface.consolidate, surface.groupKey,
					surface.emissionOrder, true, surface.nearestSurface, false, null, false);
			body.shaderLitMaterial = surface.shaderLitMaterial;
			return body;
		}
		return renderType;
	}

	/**
	 * For one of many small things drawn at once, such as a string of a net or a toy soldier of a squad: its surface may
	 * share a scratch pass of the Stand queue with its neighbours instead of having one of its own. Within the pass they hide
	 * one another where they cross, while separate passes laid the one with the nearer centre over the other. A Stand's own
	 * layer and a nearest-surface body keep their passes.
	 */
	public static RenderType asStandCrowd(RenderType renderType) {
		if (surfaceFastPaths && renderType instanceof StandSurfaceRenderType surface && !surface.bodyPass
				&& !surface.nearestSurface && surface.groupKey != surfaceGroupKey()) {
			surface.groupKey = new SurfaceCrowd();
		}
		return renderType;
	}

	public static MultiBufferSource separateSurfaceBarrage(MultiBufferSource delegate, Object bodyGroup) {
		return new MultiBufferSource() {
			private final IdentityHashMap<Object, Object> barrageGroups = new IdentityHashMap<>();
			private final IdentityHashMap<StandSurfaceRenderType, FistBatch> fistBatches = new IdentityHashMap<>();
			private final SurfaceBodyState bodyState = new SurfaceBodyState();

			@Override
			public com.mojang.blaze3d.vertex.VertexConsumer getBuffer(RenderType renderType) {
				if (renderType instanceof StandSurfaceRenderType surface && surface.requiresQueuedBody) {
					renderType = surface.resolveQueuedBody(bodyState.hasQueuedBody(surface.groupKey == bodyGroup));
				}
				else if (renderType instanceof StandSurfaceRenderType surface && surface.requiresSurfaceBody) {
					renderType = surface.resolveSurfaceBody(bodyState.hasNearestBody(surface.groupKey == bodyGroup));
				}
				var body = delegate.getBuffer(renderType);
				if (!(renderType instanceof StandSurfaceRenderType surface)) {
					return body;
				}
				if (surface.groupKey == bodyGroup) {
					bodyState.observe(surface.bodyPass, surface.nearestSurface);
					if (bodyState.hasNearestBody(true)) {
						// Each translucent fist keeps its nearest surface, while distinct fists still blend together.
						FistBatch batch = surfaceFastPaths && surface.replayShader == null
								? fistBatches.computeIfAbsent(surface, key -> new FistBatch(delegate, key)) : null;
						return new BarrageVertexConsumer(body, swing -> {
							Object fistGroup = barrageGroups.computeIfAbsent(swing, key -> new Object());
							if (batch != null) {
								return batch.writer(fistGroup);
							}
							StandSurfaceRenderType fist = surfaceType(surface.surfaceMaterial,
									surface.ordinaryMaterial, surface.fallbackMaterial, surface.shadowMaterial,
									surface.viewDepth, surface.ownerId, false, fistGroup,
									surface.emissionOrder, surface.bodyPass, surface.nearestSurface,
									false, surface.replayShader, false);
							fist.shaderLitMaterial = surface.shaderLitMaterial;
							return new SurfaceVertexConsumer(delegate.getBuffer(fist));
						});
					}
				}
				return new SurfaceVertexConsumer(body);
			}
		};
	}

	/**
	 * The barrage fists of one Stand body in one render type: one Iris batch, one upload and, under a shader pack, one shader
	 * setup instead of one of each per fist. Each fist still gets its own group and its own run of the batch's mesh.
	 */
	private static final class FistBatch {
		private final StandSurfaceRenderType type;
		private final Supplier<com.mojang.blaze3d.vertex.VertexConsumer> buffer;

		private FistBatch(MultiBufferSource delegate, StandSurfaceRenderType body) {
			StandSurfaceRenderType batchType = surfaceType(body.surfaceMaterial, body.ordinaryMaterial,
					body.fallbackMaterial, body.shadowMaterial, body.viewDepth, body.ownerId, true, body.groupKey,
					body.emissionOrder, body.bodyPass, body.nearestSurface, false, null, false, true);
			batchType.shaderLitMaterial = body.shaderLitMaterial;
			this.type = batchType;
			this.buffer = () -> new SurfaceVertexConsumer(delegate.getBuffer(batchType));
		}

		private com.mojang.blaze3d.vertex.VertexConsumer writer(Object fistGroup) {
			return new BarrageRangeWriter(type.ranges, buffer, fistGroup);
		}
	}

	static final class SurfaceBodyState {
		private boolean nearestBody;
		private boolean queuedBody;

		void observe(boolean bodyPass, boolean nearestSurface) {
			nearestBody |= nearestSurface;
			queuedBody |= bodyPass || nearestSurface;
		}

		boolean hasNearestBody(boolean sameGroup) {
			return sameGroup && nearestBody;
		}

		boolean hasQueuedBody(boolean sameGroup) {
			return sameGroup && queuedBody;
		}
	}

	/**
	 * Replays a custom overlay after the current queued body, or uses the native fallback.
	 * The private material must leave the caller-bound framebuffer intact. Its shader must
	 * accept the supplied mesh format and use already-transformed UVs, not mutable texture state.
	 */
	public static RenderType standSurfaceOverlay(RenderType privateMaterial,
			Supplier<ShaderInstance> replayShader, RenderType nativeFallback, RenderType shadowFallback) {
		Objects.requireNonNull(privateMaterial, "privateMaterial");
		Objects.requireNonNull(replayShader, "replayShader");
		Objects.requireNonNull(nativeFallback, "nativeFallback");
		Objects.requireNonNull(shadowFallback, "shadowFallback");
		int ownerId = RenderStateCrutches.currentStandEntityRenderState instanceof StandEntityRenderState state
				? state.entityId : 0;
		return surfaceType(privateMaterial, privateMaterial, nativeFallback, shadowFallback,
				0.0, ownerId, false, surfaceGroupKey(), nextSurfaceOrder(), false, false,
				false, replayShader, true);
	}

	/** For binary glow masks contained within an opted-in body's texture coverage. */
	public static RenderType standSurfaceGlow(ResourceLocation texture, boolean cull) {
		int ownerId = RenderStateCrutches.currentStandEntityRenderState instanceof StandEntityRenderState state
				? state.entityId : 0;
		return surfaceType(
				STAND_TRANSLUCENT.apply(texture, new StandTranslucentState(true, cull, false, true, true)),
				STAND_TRANSLUCENT.apply(texture, new StandTranslucentState(true, cull, false, true)),
				STAND_TRANSLUCENT.apply(texture, new StandTranslucentState(true, cull)),
				RenderType.entityTranslucent(texture), 0.0, ownerId, false,
				surfaceGroupKey(), nextSurfaceOrder(), false, false, true, null, false);
	}

	public static RenderType standSurfaceDiagnostic(ResourceLocation texture, boolean cull) {
		return standSurfaceDiagnostic(texture, cull, 0.0, 0, true);
	}

	public static RenderType standSurfaceDiagnostic(ResourceLocation texture, boolean cull,
			double viewDepth, int ownerId) {
		return standSurfaceDiagnostic(texture, cull, viewDepth, ownerId, true);
	}

	/** @param shaderLit false while the Stand fades or is dimmed: the body then keeps the composited path under a pack too */
	public static RenderType standSurfaceDiagnostic(ResourceLocation texture, boolean cull,
			double viewDepth, int ownerId, boolean shaderLit) {
		// Iris batches by RenderType identity without consulting canConsolidateConsecutiveGeometry.
		StandSurfaceRenderType surface = surfaceType(
				STAND_TRANSLUCENT.apply(texture, new StandTranslucentState(true, cull, true)),
				STAND_TRANSLUCENT.apply(texture, new StandTranslucentState(true, cull, false, true)),
				STAND_TRANSLUCENT.apply(texture, new StandTranslucentState(true, cull)),
				RenderType.entityTranslucent(texture), viewDepth, ownerId, false,
				surfaceGroupKey(), nextSurfaceOrder(), true, true, false, null, false);
		if (shaderLit) {
			surface.shaderLitMaterial = STAND_SHADER_LIT.apply(texture, cull);
		}
		return surface;
	}

	/**
	 * Takes away from the first half of the Stand's group in the queue (StandSurfaceDraw.SECOND_HALF_ORDER) where it lies
	 * behind this geometry, by the geometry's own alpha. Drawn after all of that half; outside the queue it draws nothing.
	 */
	public static RenderType standViewVeil(ResourceLocation texture) {
		int ownerId = RenderStateCrutches.currentStandEntityRenderState instanceof StandEntityRenderState state
				? state.entityId : 0;
		RenderType material = STAND_VIEW_VEIL.apply(texture);
		return surfaceType(material, material, NO_SHADOW, NO_SHADOW, 0.0, ownerId, true, surfaceGroupKey(),
				StandSurfaceDraw.SECOND_HALF_ORDER - 1, false, false, false, null, false);
	}

	public static RenderType standTranslucentDirectCull(ResourceLocation texture) {
		return RenderType.entityTranslucentCull(texture);
	}

	public static RenderType standOutline(ResourceLocation texture) {
		return STAND_OUTLINE.apply(texture);
	}

	/** An outline with a share of its opacity left, 0 to 1; a whole one stays the material it is. */
	public static RenderType standOutline(RenderType whole, ResourceLocation texture, float share) {
		return share >= 1.0F ? whole
				: FADED_OUTLINE.apply(texture, Mth.clamp(Math.round(share * OUTLINE_FADE_STEPS), 0, OUTLINE_FADE_STEPS));
	}

	/** The Stand queue's program: the unlit one for an unlit material, the lit one if the unlit one failed to load. */
	private static ShaderInstance standProgram(boolean unlit) {
		ModShaders shaders = ModShaders.getInstance();
		ShaderInstance program = unlit ? shaders.coreStandTranslucentUnlit : null;
		return program != null ? program : shaders.coreStandTranslucent;
	}

	static ShaderInstance queueProgram(RenderType material) {
		ShaderInstance swirl = material instanceof QueuedLayerMaterial layer && layer.isLight()
				? ModShaders.privateTargetSwirl() : null;
		if (swirl != null) {
			return swirl;
		}
		return GLOW_MATERIALS.contains(material) ? ModShaders.getInstance().coreStandGlow
				: standProgram(UNLIT_MATERIALS.contains(material));
	}

	static void bindStandTranslucencyTarget() {
		ModShaders shaders = ModShaders.getInstance();
		StandTranslucencyFramebuffer framebuffer = shaders != null ? shaders.standTranslucencyFramebuffer : null;
		if (framebuffer != null) {
			framebuffer.bindForWrite();
		}
	}

	static void restoreStandTranslucencyTarget() {
		ModShaders shaders = ModShaders.getInstance();
		StandTranslucencyFramebuffer framebuffer = shaders != null ? shaders.standTranslucencyFramebuffer : null;
		if (framebuffer != null) {
			framebuffer.restoreRenderTarget();
		}
	}

	private static void bindStandOutlineTarget() {
		if (net.minecraft.client.Minecraft.getInstance().levelRenderer.entityTarget() != null) {
			restoreIrisWorldTargetAfterOutline =
					ClientRenderCompatibility.snapshot().irisShaderPackInUse()
					&& !EntityMaskPostEffect.isCapturePass();
			STAND_OUTLINE_TARGET_STATE.bind(net.minecraft.client.Minecraft.getInstance().levelRenderer.entityTarget());
		}
	}

	private static void restoreStandOutlineTarget() {
		if (restoreIrisWorldTargetAfterOutline) {
			STAND_OUTLINE_TARGET_STATE.restoreAfterLogicalMainTarget(
					net.minecraft.client.Minecraft.getInstance().getMainRenderTarget());
		}
		else {
			STAND_OUTLINE_TARGET_STATE.restore();
		}
		restoreIrisWorldTargetAfterOutline = false;
	}

	/**
	 * What a type of the Stand queue is drawn in where nothing is queued, as in an entity mask: the ordinary type that has its
	 * texture. The queue's own types tell nothing of that, and setting one up binds and clears the queue's target. Any type
	 * outside the queue is given back as it is.
	 *
	 * @return null for a type that draws nothing outside the queue
	 */
	@Nullable
	public static RenderType unqueued(RenderType type) {
		return switch (type) {
			case StandSurfaceRenderType surface -> unqueued(surface.fallbackMaterial);
			case StandQuadsRenderType quads -> unqueued(quads.fallbackMaterial);
			case QueuedLayerMaterial queued -> unqueued(queued.layer());
			case SwirlSlot slot -> unqueued(slot.swirl);
			case NoShadowRenderType ignored -> null;
			default -> type;
		};
	}

	private static final class StandSurfaceRenderType extends RenderType {
		private final RenderType surfaceMaterial;
		private final RenderType ordinaryMaterial;
		private final RenderType fallbackMaterial;
		private final RenderType shadowMaterial;
		private final boolean consolidate;
		private final boolean bodyPass;
		private final boolean nearestSurface;
		private final boolean requiresSurfaceBody;
		private final Supplier<ShaderInstance> replayShader;
		private final boolean requiresQueuedBody;
		/** A Stand's barrage fist batch (FistBatch): which run of its mesh is which fist; null for every other surface. */
		private final BarrageRanges ranges;
		// Per use: a pooled instance is handed out again in later frames (surfaceType).
		private double viewDepth;
		private int ownerId;
		private Object groupKey;
		private int emissionOrder;
		/** The pack-lit material of a nearest-surface body (StandShaderLitSurface); null for every other surface. */
		private RenderType shaderLitMaterial;
		private RenderType stateSetUp;

		private StandSurfaceRenderType(SurfaceShape shape) {
			// A fist batch sorts each fist's quads apart when it is drawn: sorted together, the fists' quads would interleave.
			super(shape.surfaceMaterial().name + (shape.barrageBatch() ? "_barrage" : "_isolated"),
					shape.surfaceMaterial().format(), shape.surfaceMaterial().mode(),
					shape.surfaceMaterial().bufferSize(), shape.surfaceMaterial().affectsCrumbling(),
					!shape.barrageBatch() && shape.surfaceMaterial().sortOnUpload(), () -> {}, () -> {});
			this.ranges = shape.barrageBatch() ? new BarrageRanges() : null;
			this.surfaceMaterial = shape.surfaceMaterial();
			this.ordinaryMaterial = shape.ordinaryMaterial();
			this.fallbackMaterial = shape.fallbackMaterial();
			this.shadowMaterial = shape.shadowMaterial();
			this.consolidate = shape.consolidate();
			this.bodyPass = shape.bodyPass();
			this.nearestSurface = shape.nearestSurface();
			this.requiresSurfaceBody = shape.requiresSurfaceBody();
			this.replayShader = shape.replayShader();
			this.requiresQueuedBody = shape.requiresQueuedBody();
		}

		private StandSurfaceRenderType use(double viewDepth, int ownerId, Object groupKey, int emissionOrder) {
			this.viewDepth = viewDepth;
			this.ownerId = ownerId;
			this.groupKey = groupKey;
			this.emissionOrder = emissionOrder;
			this.shaderLitMaterial = null;
			this.stateSetUp = null;
			if (ranges != null) {
				ranges.reset();
			}
			return this;
		}

		private RenderType resolveQueuedBody(boolean present) {
			if (!present) {
				return ClientRenderCompatibility.isIrisShadowPass() ? shadowMaterial : fallbackMaterial;
			}
			return surfaceType(surfaceMaterial, ordinaryMaterial, fallbackMaterial, shadowMaterial,
					viewDepth, ownerId, consolidate, groupKey, emissionOrder, false, false,
					false, replayShader, false);
		}

		private StandSurfaceRenderType resolveSurfaceBody(boolean present) {
			return surfaceType(present ? surfaceMaterial : ordinaryMaterial, ordinaryMaterial,
					fallbackMaterial, shadowMaterial, viewDepth, ownerId, consolidate, groupKey,
					emissionOrder, bodyPass, nearestSurface, false, null, false);
		}

		@Override
		public boolean canConsolidateConsecutiveGeometry() {
			return consolidate;
		}

		@Override
		public Optional<RenderType> outline() {
			return fallbackMaterial.outline();
		}

		@Override
		public boolean isOutline() {
			return fallbackMaterial.isOutline();
		}

		// Reached only by a renderer that draws this type without draw(MeshData), as Accelerated Rendering does: it gets the
		// native fallback; with no state of its own, the state the previous draw left drew the geometry black.
		@Override
		public void setupRenderState() {
			// The shader-lit body never touches the private queue, whose setup would bind and clear its target for nothing.
			RenderType material = drawsShaderLit() ? shaderLitMaterial
					: ClientRenderCompatibility.isIrisShadowPass() ? shadowMaterial : fallbackMaterial;
			material.setupRenderState();
			stateSetUp = material;
		}

		@Override
		public void clearRenderState() {
			RenderType material = stateSetUp;
			stateSetUp = null;
			if (material != null) {
				material.clearRenderState();
			}
		}

		private boolean drawsShaderLit() {
			return shaderLitMaterial != null && replayShader == null && !requiresQueuedBody && !requiresSurfaceBody
					&& StandShaderLitSurface.active();
		}

		@Override
		public void draw(MeshData meshData) {
			if (shadowMaterial == NO_SHADOW && ClientRenderCompatibility.isIrisShadowPass()) {
				meshData.close();
				return;
			}
			long profileStart = StandDrainProfile.ENABLED ? System.nanoTime() : 0L;
			if (ranges != null) {
				drawFistBatch(meshData, profileStart);
				return;
			}
			if (drawsShaderLit()) {
				StandShaderLitSurface.draw(meshData, shaderLitMaterial);
				StandDrainProfile.litDraw(profileStart);
				return;
			}
			ModShaders shaders = ModShaders.getInstance();
			StandTranslucencyFramebuffer framebuffer = shaders != null ? shaders.standTranslucencyFramebuffer : null;
			if (!requiresQueuedBody && framebuffer != null && framebuffer.canResolveBodySurface()
					&& !EntityMaskPostEffect.isCapturePass() && !ClientRenderCompatibility.isIrisShadowPass()) {
				if (replayShader == null) {
					RenderType queued = requiresSurfaceBody ? ordinaryMaterial : surfaceMaterial;
					framebuffer.drawStandSurface(meshData, queued, queueProgram(queued),
							viewDepth, ownerId, groupKey, emissionOrder, bodyPass);
				}
				else {
					try (meshData) {
						framebuffer.drawBodySurface(meshData, surfaceMaterial,
								Objects.requireNonNull(replayShader.get(), "overlay replay shader"),
								viewDepth, ownerId, groupKey, emissionOrder, false);
					}
				}
			}
			else if (fallbackMaterial == NO_SHADOW) {
				meshData.close();
			}
			else {
				RenderType material = ClientRenderCompatibility.isIrisShadowPass() ? shadowMaterial : fallbackMaterial;
				try (meshData) {
					try {
						material.setupRenderState();
						BufferUploader.drawWithShader(meshData);
					}
					finally {
						material.clearRenderState();
					}
				}
			}
		}

		/**
		 * A Stand's barrage fists in one mesh, drawn as the fists' own surface types drew them: each fist's quads sorted apart,
		 * and each fist its own group in the Stand queue or its own depth-then-colour pass under a shader pack.
		 */
		private void drawFistBatch(MeshData meshData, long profileStart) {
			MeshData.DrawState state = meshData.drawState();
			List<SurfaceRange> fists = ranges.take(state.vertexCount(), state.mode() == Mode.QUADS);
			if (fists == null) {
				if (!fistBatchMismatchReported) {
					fistBatchMismatchReported = true;
					JojoMod.getLogger().warn("A barrage fist batch of {} vertices did not match its recorded fists; "
							+ "its fists share one nearest surface", state.vertexCount());
				}
				if (state.mode() != Mode.QUADS || state.vertexCount() <= 0 || state.vertexCount() % 4 != 0) {
					meshData.close();
					return;
				}
				fists = List.of(new SurfaceRange(new Object(), 0, state.vertexCount()));
			}
			if (surfaceMaterial.sortOnUpload()) {
				meshData.sortQuads(fistIndexStorage(), BarrageRanges.withinRanges(fists, RenderSystem.getVertexSorting()));
			}
			if (drawsShaderLit()) {
				StandShaderLitSurface.drawRanges(meshData, shaderLitMaterial, fists);
				StandDrainProfile.litDraw(profileStart);
				return;
			}
			ModShaders shaders = ModShaders.getInstance();
			StandTranslucencyFramebuffer framebuffer = shaders != null ? shaders.standTranslucencyFramebuffer : null;
			if (framebuffer != null && framebuffer.canResolveBodySurface()
					&& !EntityMaskPostEffect.isCapturePass() && !ClientRenderCompatibility.isIrisShadowPass()) {
				ShaderInstance program = queueProgram(surfaceMaterial);
				framebuffer.drawBodySurfaceRanges(meshData, surfaceMaterial, program, viewDepth, ownerId, emissionOrder, bodyPass, fists);
			}
			else {
				RenderType material = ClientRenderCompatibility.isIrisShadowPass() ? shadowMaterial : fallbackMaterial;
				try (meshData) {
					try {
						material.setupRenderState();
						BufferUploader.drawWithShader(meshData);
					}
					finally {
						material.clearRenderState();
					}
				}
			}
		}
	}

	/** The type of {@link #standEmissiveQuads}. */
	private static final class StandQuadsRenderType extends RenderType {
		private final RenderType surfaceMaterial;
		private final RenderType fallbackMaterial;
		private final RenderType shadowMaterial;
		private RenderType stateSetUp;

		private StandQuadsRenderType(RenderType surfaceMaterial, RenderType fallbackMaterial, RenderType shadowMaterial) {
			// Sorted when drawn: the queue orders surfaces by their depth, not by their distance.
			super(surfaceMaterial.name + "_quads", surfaceMaterial.format(), surfaceMaterial.mode(),
					surfaceMaterial.bufferSize(), surfaceMaterial.affectsCrumbling(), false, () -> {}, () -> {});
			this.surfaceMaterial = surfaceMaterial;
			this.fallbackMaterial = fallbackMaterial;
			this.shadowMaterial = shadowMaterial;
		}

		@Override
		public Optional<RenderType> outline() {
			return fallbackMaterial.outline();
		}

		// As StandSurfaceRenderType's: for a renderer that draws this type without draw(MeshData).
		@Override
		public void setupRenderState() {
			stateSetUp = unqueuedMaterial();
			stateSetUp.setupRenderState();
		}

		@Override
		public void clearRenderState() {
			RenderType material = stateSetUp;
			stateSetUp = null;
			if (material != null) {
				material.clearRenderState();
			}
		}

		private RenderType unqueuedMaterial() {
			return ClientRenderCompatibility.isIrisShadowPass() ? shadowMaterial : fallbackMaterial;
		}

		@Override
		public void draw(MeshData meshData) {
			if (shadowMaterial == NO_SHADOW && ClientRenderCompatibility.isIrisShadowPass()) {
				meshData.close();
				return;
			}
			ModShaders shaders = ModShaders.getInstance();
			StandTranslucencyFramebuffer framebuffer = shaders != null ? shaders.standTranslucencyFramebuffer : null;
			if (framebuffer != null && framebuffer.canResolveBodySurface()
					&& !EntityMaskPostEffect.isCapturePass() && !ClientRenderCompatibility.isIrisShadowPass()) {
				framebuffer.drawQuadSurfaces(meshData, surfaceMaterial, queueProgram(surfaceMaterial), fistIndexStorage());
				return;
			}
			RenderType material = unqueuedMaterial();
			try (meshData) {
				meshData.sortQuads(fistIndexStorage(), RenderSystem.getVertexSorting());
				try {
					material.setupRenderState();
					BufferUploader.drawWithShader(meshData);
				}
				finally {
					material.clearRenderState();
				}
			}
		}
	}

	private static boolean fistBatchMismatchReported;
	private static ByteBufferBuilder fistIndices;

	/** Where the sorted indices of a fist batch or a quad mesh go; they are freed with the mesh. */
	private static ByteBufferBuilder fistIndexStorage() {
		RenderSystem.assertOnRenderThread();
		if (fistIndices == null) {
			fistIndices = new ByteBufferBuilder(1536);
		}
		return fistIndices;
	}

	/**
	 * The shadow material of light, such as a glow or an effect that gives off its own light: a shader pack's shadow pass
	 * draws nothing of it, so light casts no shadow on the ground. A renderer that sets the state up and draws without
	 * draw(MeshData) has every write masked off.
	 */
	private static final class NoShadowRenderType extends RenderType {
		private NoShadowRenderType() {
			super(JojoMod.MOD_ID + ":no_shadow", DefaultVertexFormat.POSITION, VertexFormat.Mode.QUADS, 256, false, false,
					NO_WRITE::setupRenderState, NO_WRITE::clearRenderState);
		}

		@Override
		public void draw(MeshData meshData) {
			meshData.close();
		}
	}

	/** Stands in its materials for the swirl of this use, so that they and the surface type are the same ones in the next frame. */
	private static final class SwirlSlot extends RenderType {
		private final SurfaceShape queued;
		/** The swirl drawn in this use (queuedSwirl). */
		private RenderType swirl;

		private SwirlSlot(SwirlKind kind) {
			super(kind.name(), DefaultVertexFormat.NEW_ENTITY, kind.mode(), kind.bufferSize(), kind.affectsCrumbling(), true,
					() -> {}, () -> {});
			this.queued = queuedLayer(this);
		}

		@Override
		public void setupRenderState() {
			swirl.setupRenderState();
		}

		@Override
		public void clearRenderState() {
			swirl.clearRenderState();
		}

		@Override
		public Optional<RenderType> outline() {
			return swirl.outline();
		}

		@Override
		public boolean isOutline() {
			return swirl.isOutline();
		}
	}

	private record SwirlKind(String name, Mode mode, int bufferSize, boolean affectsCrumbling) {}

	/** What a surface type is drawn with and how it routes, as opposed to the per-use fields set by StandSurfaceRenderType.use. */
	private record SurfaceShape(RenderType surfaceMaterial, RenderType ordinaryMaterial, RenderType fallbackMaterial,
			RenderType shadowMaterial, boolean consolidate, boolean bodyPass, boolean nearestSurface,
			boolean requiresSurfaceBody, Supplier<ShaderInstance> replayShader, boolean requiresQueuedBody,
			boolean barrageBatch) {}

	private record StandGlowState(Mode mode, int bufferSize, boolean sorted, boolean cull, boolean depthWrite) {}

	private record StandTranslucentState(boolean outline, boolean cull, boolean nearestSurface, boolean isolatedOutput,
			boolean coverageGlow, boolean depthWrite, boolean unlit, boolean skinOverlay) {
		private StandTranslucentState(boolean outline, boolean cull, boolean nearestSurface, boolean isolatedOutput,
				boolean coverageGlow, boolean depthWrite) {
			this(outline, cull, nearestSurface, isolatedOutput, coverageGlow, depthWrite, false, false);
		}
		private StandTranslucentState(boolean outline, boolean cull, boolean nearestSurface, boolean isolatedOutput,
				boolean coverageGlow) {
			this(outline, cull, nearestSurface, isolatedOutput, coverageGlow, true);
		}
		private StandTranslucentState(boolean outline, boolean cull, boolean nearestSurface, boolean isolatedOutput) {
			this(outline, cull, nearestSurface, isolatedOutput, false);
		}
		private StandTranslucentState(boolean outline, boolean cull) {
			this(outline, cull, false, false);
		}

		private StandTranslucentState(boolean outline, boolean cull, boolean nearestSurface) {
			this(outline, cull, nearestSurface, nearestSurface);
		}

		private StandTranslucentState withUnlit(boolean unlit) {
			return new StandTranslucentState(outline, cull, nearestSurface, isolatedOutput, coverageGlow, depthWrite, unlit,
					skinOverlay);
		}

		private StandTranslucentState withSkinOverlay() {
			return new StandTranslucentState(outline, cull, nearestSurface, isolatedOutput, coverageGlow, depthWrite, unlit, true);
		}
	}
}
