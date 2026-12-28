package rotp.core.client.ui.utils;

import javax.annotation.Nullable;

import org.joml.Matrix4f;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;

import net.minecraft.client.renderer.GameRenderer;

/**
 * Draws a small picture that is worked out anew every frame straight from its colours, without a texture to fill and load:
 * all in one draw, a rectangle for each run of equal pixels in a row. A pixel is a GUI unit, colours are ARGB. Client only,
 * on the render thread.
 */
public final class ColorRuns {
	private ColorRuns() {}

	/** {@code rows} rows of {@code width} pixels each with their upper left corner at (x, y); nothing is drawn for alpha 0. */
	public static void drawPicture(PoseStack pose, float x, float y, int[] argb, int width, int rows) {
		upload(picture(pose.last().pose(), x, y, argb, width, rows));
	}

	/** The first {@code count} of single pixels, each of them three numbers: column and row from (x, y), and its colour. */
	public static void drawPixels(PoseStack pose, float x, float y, int[] pixels, int count) {
		if (count <= 0) {
			return;
		}
		Matrix4f place = pose.last().pose();
		BufferBuilder mesh = begin();
		for (int i = 0; i < count * 3; i += 3) {
			run(mesh, place, x + pixels[i], y + pixels[i + 1], 1, pixels[i + 2]);
		}
		upload(mesh.build());
	}

	/** Null for a picture without a pixel. */
	@Nullable
	static MeshData picture(Matrix4f place, float x, float y, int[] argb, int width, int rows) {
		BufferBuilder mesh = begin();
		for (int row = 0; row < rows; row++) {
			int first = row * width;
			int from = 0;
			while (from < width) {
				int color = argb[first + from];
				int to = from + 1;
				while (to < width && argb[first + to] == color) {
					to++;
				}
				if (color >>> 24 != 0) {
					run(mesh, place, x + from, y + row, to - from, color);
				}
				from = to;
			}
		}
		return mesh.build();
	}

	private static BufferBuilder begin() {
		return Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
	}

	private static void run(BufferBuilder mesh, Matrix4f place, float x, float y, int width, int argb) {
		mesh.addVertex(place, x, y, 0).setColor(argb);
		mesh.addVertex(place, x, y + 1, 0).setColor(argb);
		mesh.addVertex(place, x + width, y + 1, 0).setColor(argb);
		mesh.addVertex(place, x + width, y, 0).setColor(argb);
	}

	private static void upload(@Nullable MeshData mesh) {
		if (mesh == null) {
			return;
		}
		RenderSystem.enableBlend();
		RenderSystem.defaultBlendFunc();
		RenderSystem.setShader(GameRenderer::getPositionColorShader);
		BufferUploader.drawWithShader(mesh);
	}
}
