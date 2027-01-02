package rotp.core.client.rendertype;

import java.util.Optional;

import javax.annotation.Nullable;

import rotp.core.core.JojoMod;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;

import net.minecraft.client.renderer.RenderStateShard;
import net.minecraft.client.renderer.RenderType;

/**
 * What the Stand queue draws a layer with that asks for an ordinary type while it lies on a part in the queue
 * (ModRenderTypes.overLayeredPart): that type's own texture and state, blended as the queue's targets need.
 */
final class QueuedLayerMaterial extends RenderType {
	private static final RenderStateShard.TransparencyStateShard LIGHT_TRANSPARENCY =
			new RenderStateShard.TransparencyStateShard(JojoMod.MOD_ID + ":queued_layer_light",
					() -> {
						// Vanilla's additive blending would add coverage too, and the queue would hide the world behind the light.
						RenderSystem.enableBlend();
						RenderSystem.blendFuncSeparate(
								GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE,
								GlStateManager.SourceFactor.ZERO, GlStateManager.DestFactor.ONE);
					}, () -> {
						RenderSystem.disableBlend();
						RenderSystem.defaultBlendFunc();
					});

	enum Blend {
		/** Blended by its own state. */
		TRANSLUCENT,
		/** Opaque whatever its alpha is; in the queue it fades with the part it lies on. */
		CUT_OUT,
		/** Light added to what it lies on. */
		LIGHT,
		/** An enchantment's glint, only on the very surface of the piece drawn before it (ModRenderTypes.layerGlint). */
		GLINT,
		/** The same on an item, which has no depth bias (ModRenderTypes.itemGlint). */
		ITEM_GLINT;

		/** By vanilla's names, which the core's own types keep; null for a type that is not queued by itself. */
		@Nullable
		static Blend of(RenderType layer) {
			if (layer.format() != DefaultVertexFormat.NEW_ENTITY) {
				return null;
			}
			return switch (layer.name) {
				case "entity_translucent", "entity_translucent_cull" -> TRANSLUCENT;
				case "armor_cutout_no_cull", "entity_cutout", "entity_cutout_no_cull", "entity_cutout_no_cull_z_offset" -> CUT_OUT;
				case "eyes", "energy_swirl" -> LIGHT;
				// CustomRenderType.skinOverlay, and an add-on's own type of that kind
				default -> layer.name.endsWith("_skin_overlay") ? TRANSLUCENT : null;
			};
		}
	}

	private final RenderType layer;
	private final Blend blend;
	private final boolean inQueue;

	/** @param inQueue false for the draw the queue does not take, which goes into the Stand target with everything else of a Stand */
	QueuedLayerMaterial(RenderType layer, Blend blend, boolean inQueue) {
		// A glint's own format has no colour, and the queue fades it by that.
		super(JojoMod.MOD_ID + ":queued_layer_" + layer.name, DefaultVertexFormat.NEW_ENTITY, layer.mode(), layer.bufferSize(),
				layer.affectsCrumbling(), true, () -> {}, () -> {});
		this.layer = layer;
		this.blend = blend;
		this.inQueue = inQueue;
	}

	/** The type the layer asked for. */
	RenderType layer() {
		return layer;
	}

	boolean isLight() {
		return blend == Blend.LIGHT || blend == Blend.GLINT || blend == Blend.ITEM_GLINT;
	}

	@Override
	public void setupRenderState() {
		layer.setupRenderState();
		switch (blend) {
			case TRANSLUCENT, ITEM_GLINT -> {}
			case CUT_OUT -> {
				TRANSLUCENT_TRANSPARENCY.setupRenderState();
				// In place of the view offset armour has over what lies flat on the skin: the queue draws with the view it captured.
				CustomRenderType.SKIN_OVERLAY_DEPTH_BIAS.setupRenderState();
			}
			case LIGHT -> LIGHT_TRANSPARENCY.setupRenderState();
			// The bias of the piece it must lie on; the glint's own blending leaves the coverage alone.
			case GLINT -> CustomRenderType.SKIN_OVERLAY_DEPTH_BIAS.setupRenderState();
		}
		if (!inQueue) {
			ModRenderTypes.bindStandTranslucencyTarget();
			RenderSystem.setShader(() -> ModRenderTypes.queueProgram(this));
		}
	}

	@Override
	public void clearRenderState() {
		if (!inQueue) {
			ModRenderTypes.restoreStandTranslucencyTarget();
		}
		switch (blend) {
			case TRANSLUCENT, ITEM_GLINT -> {}
			case CUT_OUT -> {
				CustomRenderType.SKIN_OVERLAY_DEPTH_BIAS.clearRenderState();
				TRANSLUCENT_TRANSPARENCY.clearRenderState();
			}
			case LIGHT -> LIGHT_TRANSPARENCY.clearRenderState();
			case GLINT -> CustomRenderType.SKIN_OVERLAY_DEPTH_BIAS.clearRenderState();
		}
		layer.clearRenderState();
	}

	@Override
	public Optional<RenderType> outline() {
		return layer.outline();
	}

	@Override
	public boolean isOutline() {
		return layer.isOutline();
	}
}
