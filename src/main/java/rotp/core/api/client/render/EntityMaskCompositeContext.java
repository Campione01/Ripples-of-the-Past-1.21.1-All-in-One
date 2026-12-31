package rotp.core.api.client.render;

import java.util.List;
import java.util.Objects;

import com.mojang.blaze3d.pipeline.RenderTarget;

import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.world.entity.Entity;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

/**
 * One exact-entity mask group ready for a private-target composite.
 *
 * <p>The target and texture ownership stays inside the core. Addons can bind a
 * core shader and its uniforms without receiving mutable framebuffer access.</p>
 */
@OnlyIn(Dist.CLIENT)
public final class EntityMaskCompositeContext {
	private final Object groupKey;
	private final List<Entity> entities;
	private final float partialTick;
	private final float auraThicknessScale;
	private final float blockScale;
	private final float anchorX;
	private final float anchorY;
	private final float minU;
	private final float minV;
	private final float maxU;
	private final float maxV;
	private final int outputWidth;
	private final int outputHeight;
	private final int sourceWidth;
	private final int sourceHeight;
	private final RenderTarget maskTarget;
	private final RenderTarget auraTarget;
	private final RenderTarget sceneTarget;
	private final EntityMaskPostEffect.DepthRange depthRange;
	private final float reach;
	private int outlineTexture;
	private boolean drewComposite;

	EntityMaskCompositeContext(
			Object groupKey,
			List<Entity> entities,
			float partialTick,
			float auraThicknessScale,
			float blockScale,
			float anchorX,
			float anchorY,
			float minU,
			float minV,
			float maxU,
			float maxV,
			int outputWidth,
			int outputHeight,
			int sourceWidth,
			int sourceHeight,
			RenderTarget maskTarget,
			RenderTarget auraTarget,
			RenderTarget sceneTarget,
			EntityMaskPostEffect.DepthRange depthRange,
			float reach) {
		this.groupKey = Objects.requireNonNull(groupKey, "groupKey");
		this.entities = List.copyOf(entities);
		this.partialTick = partialTick;
		this.auraThicknessScale = auraThicknessScale;
		this.blockScale = blockScale;
		this.anchorX = anchorX;
		this.anchorY = anchorY;
		this.minU = minU;
		this.minV = minV;
		this.maxU = maxU;
		this.maxV = maxV;
		this.outputWidth = outputWidth;
		this.outputHeight = outputHeight;
		this.sourceWidth = sourceWidth;
		this.sourceHeight = sourceHeight;
		this.maskTarget = maskTarget;
		this.auraTarget = auraTarget;
		this.sceneTarget = sceneTarget;
		this.depthRange = depthRange;
		this.reach = reach;
	}

	public Object groupKey() {
		return groupKey;
	}

	public List<Entity> entities() {
		return entities;
	}

	public Entity primaryEntity() {
		return entities.get(0);
	}

	public float partialTick() {
		return partialTick;
	}

	public float auraThicknessScale() {
		return auraThicknessScale;
	}

	/**
	 * Shape units (half the source height = 1, the composite's p = uv * 2 - 1 with x times the aspect) per world block
	 * at the group's nearest entity, unclamped: what a world-sized effect such as a mist so many blocks wide needs.
	 */
	public float blockScale() {
		return blockScale;
	}

	/** The primary entity's bounding-box centre in shape space (x times the aspect), where a world-anchored pattern starts. */
	public float anchorX() {
		return anchorX;
	}

	public float anchorY() {
		return anchorY;
	}

	public int width() {
		return outputWidth;
	}

	public int height() {
		return outputHeight;
	}

	public int sourceWidth() {
		return sourceWidth;
	}

	public int sourceHeight() {
		return sourceHeight;
	}

	/** Whether {@link #findOutline} can be used: false while its shaders are not loaded. Client, render thread. */
	public static boolean canFindOutline() {
		return OutlineField.ready();
	}

	/**
	 * Finds the pixel of the group's mask nearest to each texel, as far as the group's reach, for the shader that
	 * {@link #draw} draws after it. That shader reads it with {@code texelFetch} from {@code uNearestTex} at its own texel:
	 * the pixel's index + 1 in red and green, times 65535, or 0 where there is none within reach. {@code uMaskSize} is the
	 * mask's size in pixels. Client, render thread, in the compositor; at most once a group.
	 */
	public void findOutline() {
		findOutline(0.0F, 0.0F);
	}

	/**
	 * As {@link #findOutline()}, for an effect that reaches farther from the body on one side than on the other. The nearest
	 * pixel is then the one whose distance, divided by {@code stretchToward} of {@code jojo_ripples:outline_stretch.glsl}, is
	 * the smallest; the shader has to divide by the same. {@link EntityMaskPostEffect.Reach} must hold the longer side. Client,
	 * render thread, in the compositor; at most once a group.
	 *
	 * @param trailX to the side where the effect is longer, x to the right and y up on the screen; its length, at most 0.5, is
	 *               the share by which it is longer there. 0, 0 for the plain distance
	 */
	public void findOutline(float trailX, float trailY) {
		outlineTexture = EntityMaskPostEffect.findOutline(this, trailX, trailY);
	}

	/**
	 * Whether {@link #findOutline} is less work for this group than a shader that looks for the outline by itself. A small
	 * body is not worth its passes. Client, render thread, in the compositor.
	 *
	 * @param readsOtherwise how often that shader reads the mask at one texel, at most
	 */
	public boolean outlinePays(int readsOtherwise) {
		return EntityMaskPostEffect.outlinePays(this, readsOtherwise);
	}

	/**
	 * As {@link #findOutline}, at a fraction of its cost, for a shader that only needs to know how far away the mask is at
	 * least. The field is four times coarser each way: {@code uNearestTex} has its own size, and each of its texels names a
	 * pixel of the mask. From anywhere in that texel the mask is no nearer than that pixel is to the texel's middle, less
	 * 2.5 of the field's texels. Client, render thread, in the compositor; in place of {@link #findOutline}, once a group.
	 */
	public void findRoughOutline() {
		outlineTexture = EntityMaskPostEffect.findRoughOutline(this);
	}

	/**
	 * Whether {@link #findRoughOutline} is less work for this group than what it saves. Client, render thread, in the
	 * compositor.
	 *
	 * @param readsSaved how many reads of the mask it saves the shader at one texel, in the mean
	 */
	public boolean roughOutlinePays(int readsSaved) {
		return EntityMaskPostEffect.roughOutlinePays(this, readsSaved);
	}

	/** 0 where neither {@link #findOutline} nor {@link #findRoughOutline} was called. */
	int outlineTexture() {
		return outlineTexture;
	}

	/** {@link EntityMaskPostEffect.Reach} of the group, in shape units. */
	float reach() {
		return reach;
	}

	/**
	 * Draws the clipped group into the core-owned transparent aura target.
	 */
	public void draw(
			ShaderInstance shader,
			UniformUpdater uniformUpdater) {
		EntityMaskPostEffect.drawComposite(
				this,
				Objects.requireNonNull(shader, "shader"),
				Objects.requireNonNull(
						uniformUpdater, "uniformUpdater"));
	}

	RenderTarget maskTarget() {
		return maskTarget;
	}

	RenderTarget auraTarget() {
		return auraTarget;
	}

	RenderTarget sceneTarget() {
		return sceneTarget;
	}

	/** Of the projection the world, the mask and their depths were drawn with. */
	EntityMaskPostEffect.DepthRange depthRange() {
		return depthRange;
	}

	float minU() {
		return minU;
	}

	float minV() {
		return minV;
	}

	float maxU() {
		return maxU;
	}

	float maxV() {
		return maxV;
	}

	void markDrewComposite() {
		drewComposite = true;
	}

	boolean drewComposite() {
		return drewComposite;
	}

	@FunctionalInterface
	public interface UniformUpdater {
		void update(
				ShaderInstance shader,
				EntityMaskCompositeContext context);
	}
}
