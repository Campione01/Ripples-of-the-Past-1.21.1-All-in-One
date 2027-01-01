package rotp.core.api.client.render;

import com.mojang.blaze3d.vertex.PoseStack;

import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

/**
 * What an {@link EntityMaskPostEffect} can cut out of the picture besides entities: a block, the last picture of a body that is
 * gone. Client, render thread.
 */
@OnlyIn(Dist.CLIENT)
public interface MaskSubject {
	/** Its box in the world, in blocks, never null: the scales of its group are taken from it, not its outline. */
	AABB bounds();

	/**
	 * Draws it where the level has it, in materials of an entity's or a block's format. The mask covers what their pictures cover.
	 *
	 * @param pose   its origin is the camera, its axes are the world's
	 * @param camera in the world, in blocks
	 */
	void draw(PoseStack pose, Vec3 camera, MultiBufferSource buffers);
}
