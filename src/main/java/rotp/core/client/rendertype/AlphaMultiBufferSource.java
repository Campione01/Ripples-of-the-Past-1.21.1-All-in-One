package rotp.core.client.rendertype;

import javax.annotation.Nullable;

import com.mojang.blaze3d.vertex.VertexConsumer;

import rotp.core.impl.stands.goldexperience.client.GEImbuedGlint;

import it.unimi.dsi.fastutil.floats.FloatArrayList;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.util.Mth;

public final class AlphaMultiBufferSource implements MultiBufferSource {
	private final MultiBufferSource source;
	private final float alphaMultiplier;
	@Nullable private RenderType lastType;
	private final boolean keepsGlint;
	@Nullable private ItemGlint glint;

	private AlphaMultiBufferSource(MultiBufferSource source, float alphaMultiplier, boolean ofItems) {
		this.source = source;
		this.alphaMultiplier = Mth.clamp(alphaMultiplier, 0.0F, 1.0F);
		this.keepsGlint = ofItems && this.alphaMultiplier < 1.0F;
	}

	public static MultiBufferSource wrap(MultiBufferSource source, float alphaMultiplier) {
		return new AlphaMultiBufferSource(source, alphaMultiplier, false);
	}

	/**
	 * A {@link #wrap} for items, with {@link #endItem} after each. The enchantment glint of an item that goes to the Stand
	 * queue follows it there: vanilla's own is drawn before the queue and finds no surface to lie on.
	 */
	public static AlphaMultiBufferSource wrapItems(MultiBufferSource source, float alphaMultiplier) {
		return new AlphaMultiBufferSource(source, alphaMultiplier, true);
	}

	/** The item is drawn: its last glint may follow it. */
	public void endItem() {
		drawGlint();
	}

	/** What {@code source} multiplies the alpha of all drawn through it by: 1 for a source that is not a wrap. */
	public static float alphaOf(MultiBufferSource source) {
		return source instanceof AlphaMultiBufferSource alpha ? alpha.alphaMultiplier : 1.0F;
	}

	/** The type last drawn in through {@code source}; null for a source that is not a wrap, and before the first one. */
	@Nullable
	public static RenderType lastTypeOf(MultiBufferSource source) {
		return source instanceof AlphaMultiBufferSource alpha ? alpha.lastType : null;
	}

	@Override
	public VertexConsumer getBuffer(RenderType renderType) {
		// vanilla asks for the glint first and then for what it lies on
		RenderType inQueue = keepsGlint ? ItemGlint.inQueue(renderType) : null;
		if (inQueue != null) {
			drawGlint();
			lastType = renderType;
			glint = new ItemGlint(new AlphaVertexConsumer(source.getBuffer(renderType), alphaMultiplier), inQueue);
			return glint;
		}
		if (glint != null && (glint.item != null || !isItemSheet(renderType))) {
			drawGlint();
		}
		lastType = ModRenderTypes.overLayeredPart(alphaCompatibleRenderType(renderType));
		VertexConsumer vertices = new AlphaVertexConsumer(source.getBuffer(lastType), alphaMultiplier);
		if (glint != null) {
			glint.item = lastType;
		}
		return vertices;
	}

	private void drawGlint() {
		ItemGlint drawn = glint;
		glint = null;
		if (drawn != null && drawn.item != null) {
			ModRenderTypes.drawLayersOver(drawn.item, () -> drawn.draw(
					source.getBuffer(ModRenderTypes.itemGlint(drawn.inQueue)), ModRenderTypes.layerGlintColor(this)));
		}
	}

	/**
	 * The glint of one piece of an item. It is vanilla's until the piece turns out to go to the Stand queue; then its corners
	 * are kept until the piece is written, as the two share a buffer there.
	 */
	private static final class ItemGlint implements VertexConsumer {
		private static final int FLOATS_PER_CORNER = 5;
		private final VertexConsumer vanilla;
		private final RenderType inQueue;
		private final FloatArrayList corners = new FloatArrayList();
		/** The queue's type of the piece; null while the glint is vanilla's. */
		@Nullable private RenderType item;

		private ItemGlint(VertexConsumer vanilla, RenderType inQueue) {
			this.vanilla = vanilla;
			this.inQueue = inQueue;
		}

		/** What the queue draws a glint as: Fabulous graphics give some of them a target of their own. Null for a type that is none. */
		@Nullable
		private static RenderType inQueue(RenderType type) {
			if (type == RenderType.glint() || type == RenderType.glintTranslucent()) {
				return RenderType.glint();
			}
			if (type == RenderType.entityGlint() || type == RenderType.entityGlintDirect()) {
				return RenderType.entityGlintDirect();
			}
			return GEImbuedGlint.inBoundTarget(type);
		}

		private void draw(VertexConsumer queue, int color) {
			for (int i = 0; i < corners.size(); i += FLOATS_PER_CORNER) {
				queue.addVertex(corners.getFloat(i), corners.getFloat(i + 1), corners.getFloat(i + 2), color,
						corners.getFloat(i + 3), corners.getFloat(i + 4), OverlayTexture.NO_OVERLAY, LightTexture.FULL_BRIGHT, 0, 1, 0);
			}
		}

		@Override
		public VertexConsumer addVertex(float x, float y, float z) {
			if (item == null) {
				vanilla.addVertex(x, y, z);
			}
			else {
				corners.add(x);
				corners.add(y);
				corners.add(z);
				corners.add(0);
				corners.add(0);
			}
			return this;
		}

		@Override
		public VertexConsumer setUv(float u, float v) {
			if (item == null) {
				vanilla.setUv(u, v);
			}
			else {
				corners.set(corners.size() - 2, u);
				corners.set(corners.size() - 1, v);
			}
			return this;
		}

		// in the queue a glint takes nothing else from the piece, neither its tint nor its light
		@Override
		public VertexConsumer setColor(int red, int green, int blue, int alpha) {
			if (item == null) {
				vanilla.setColor(red, green, blue, alpha);
			}
			return this;
		}

		@Override
		public VertexConsumer setUv1(int u, int v) {
			if (item == null) {
				vanilla.setUv1(u, v);
			}
			return this;
		}

		@Override
		public VertexConsumer setUv2(int u, int v) {
			if (item == null) {
				vanilla.setUv2(u, v);
			}
			return this;
		}

		@Override
		public VertexConsumer setNormal(float x, float y, float z) {
			if (item == null) {
				vanilla.setNormal(x, y, z);
			}
			return this;
		}
	}

	private RenderType alphaCompatibleRenderType(RenderType renderType) {
		return alphaMultiplier < 1.0F && isItemSheet(renderType) ? ModRenderTypes.standTranslucent(TextureAtlas.LOCATION_BLOCKS) : renderType;
	}

	private static boolean isItemSheet(RenderType renderType) {
		return renderType == Sheets.solidBlockSheet()
				|| renderType == Sheets.cutoutBlockSheet()
				|| renderType == Sheets.translucentItemSheet()
				|| renderType == Sheets.translucentCullBlockSheet();
	}

	/**
	 * For copies of an item that are drawn one after another, each at an opacity of its own: what they draw from the item
	 * sheets is one surface, where {@link #wrap} would make a surface for each.
	 */
	public static final class FadingCopies implements MultiBufferSource {
		private final MultiBufferSource source;
		private float alphaMultiplier = 1.0F;
		@Nullable private VertexConsumer itemSheets;

		public FadingCopies(MultiBufferSource source) {
			this.source = source;
		}

		/** Begins the next copy. */
		public void next(float alphaMultiplier) {
			this.alphaMultiplier = alphaMultiplier;
		}

		@Override
		public VertexConsumer getBuffer(RenderType renderType) {
			if (!isItemSheet(renderType)) {
				// asking the source for another type may end the shared one
				itemSheets = null;
				return new AlphaVertexConsumer(source.getBuffer(renderType), alphaMultiplier);
			}
			if (itemSheets == null) {
				itemSheets = source.getBuffer(ModRenderTypes.standTranslucent(TextureAtlas.LOCATION_BLOCKS));
			}
			return new AlphaVertexConsumer(itemSheets, alphaMultiplier);
		}
	}
}
