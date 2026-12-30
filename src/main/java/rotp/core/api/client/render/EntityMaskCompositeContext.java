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
			EntityMaskPostEffect.DepthRange depthRange) {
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
