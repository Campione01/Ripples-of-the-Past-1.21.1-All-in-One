package rotp.core.client.ui.utils;

import org.joml.Matrix4f;
import org.joml.Vector3f;

import rotp.core.client.shader.ModShaders;
import rotp.core.core.JojoMod;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.util.Mth;
import net.neoforged.neoforge.client.event.RegisterShadersEvent;

/**
 * An ability icon that is still cooling: its upper rows grey and dark, the lower ones as they are. Nothing is laid over what
 * the icon stands on (owner 12-22: the inside of a slot stays the original), so the icon itself is drawn twice, cut at the row
 * the cooldown has come to.
 */
public final class CoolingIcon {
	public static final int SIZE = 16;
	/** What is left of the brightness of the rows that still cool. */
	public static final float DARK = 0.45F;
	/** What an icon may draw past its square before the cut takes it. */
	private static final int MARGIN = 4;
	private static ShaderInstance greyShader;
	private static boolean drawingGrey;

	private CoolingIcon() {}

	public static void loadCoreShader(RegisterShadersEvent event) {
		greyShader = null;
		ModShaders.loadCoreShader(event, JojoMod.resLoc("icon_cooling"), DefaultVertexFormat.POSITION_TEX_COLOR,
				shader -> greyShader = shader);
	}

	/** How many of the icon's rows still cool, from the top; {@code ratio}: the share of the cooldown still to run. */
	public static int rows(float ratio) {
		return Math.round(SIZE * Mth.clamp(ratio, 0.0F, 1.0F));
	}

	/**
	 * Runs {@code icon}, which draws an icon at ({@code x}, {@code y}), once for the rows that cool and once for the rest. An
	 * icon with a second cooldown may do so inside its own drawing.
	 */
	public static void draw(GuiGraphics guiGraphics, float x, float y, float ratio, Runnable icon) {
		int rows = rows(ratio);
		if (rows == 0) {
			icon.run();
			return;
		}
		cut(guiGraphics, x, y - MARGIN, y + rows);
		float[] set = RenderSystem.getShaderColor();
		float red = set[0];
		float green = set[1];
		float blue = set[2];
		float alpha = set[3];
		guiGraphics.setColor(red * DARK, green * DARK, blue * DARK, alpha);
		boolean greyBefore = drawingGrey;
		drawingGrey = true;
		try {
			icon.run();
		}
		finally {
			drawingGrey = greyBefore;
			guiGraphics.setColor(red, green, blue, alpha);
			guiGraphics.disableScissor();
		}
		if (rows == SIZE) {
			return;
		}
		cut(guiGraphics, x, y + rows, y + SIZE + MARGIN);
		try {
			icon.run();
		}
		finally {
			guiGraphics.disableScissor();
		}
	}

	// GuiGraphics cuts in the screen's own units; both parts round the row between them alike, so that it is in one of them
	private static void cut(GuiGraphics guiGraphics, float x, float top, float bottom) {
		Matrix4f pose = guiGraphics.pose().last().pose();
		Vector3f from = pose.transformPosition(x - MARGIN, top, 0.0F, new Vector3f());
		Vector3f to = pose.transformPosition(x + SIZE + MARGIN, bottom, 0.0F, new Vector3f());
		guiGraphics.enableScissor(Mth.floor(from.x), Math.round(from.y), Mth.ceil(to.x), Math.round(to.y));
	}

	/** Whether {@link BlitFloat} draws grey now. */
	static boolean isDrawingGrey() {
		return drawingGrey;
	}

	/** With no shader of its own (it did not load, which was logged) the icon is only dark. */
	static ShaderInstance greyShader() {
		return greyShader != null ? greyShader : GameRenderer.getPositionTexColorShader();
	}
}
