package rotp.core.client.ui;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;

import net.minecraft.client.gui.GuiGraphics;
import org.joml.Matrix4fStack;

/**
 * Entities drawn in a HUD layer. Vanilla's worn armour, trims and their glint scale the finished vertex by 0.99976
 * ({@code VIEW_OFFSET_Z_LAYERING}). That is measured in a screen, where the pose starts at 0. A HUD layer's pose starts
 * 200 above the one below it, so there the armour moves away from the viewer by 0.05 units a layer and ends up behind
 * the body it is worn on.
 */
public final class HudEntityDepth {
	private HudEntityDepth() {}

	/**
	 * Draws an entity in a HUD layer as a screen draws it: the depth of the pose (GUI units) goes to the model view, and
	 * the pose starts at 0 while {@code draw} runs. It keeps its place and its depth among the layers. What was drawn
	 * before is flushed first, and what {@code draw} leaves in the buffers after it. Client, render thread.
	 *
	 * @param graphics the graphics of the HUD layer, not null
	 * @param draw     draws the entity through the same graphics, not null
	 */
	public static void draw(GuiGraphics graphics, Runnable draw) {
		graphics.flush();
		PoseStack pose = graphics.pose();
		Matrix4fStack modelView = RenderSystem.getModelViewStack();
		modelView.pushMatrix();
		modelView.translate(0.0F, 0.0F, pose.last().pose().m32());
		RenderSystem.applyModelViewMatrix();
		pose.pushPose();
		pose.last().pose().m32(0.0F);
		try {
			draw.run();
			graphics.flush();
		} finally {
			pose.popPose();
			modelView.popMatrix();
			RenderSystem.applyModelViewMatrix();
		}
	}
}
