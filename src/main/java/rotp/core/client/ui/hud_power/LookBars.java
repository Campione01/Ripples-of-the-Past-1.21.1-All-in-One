package rotp.core.client.ui.hud_power;

import java.util.List;

import javax.annotation.Nullable;

import org.joml.Matrix4f;

import rotp.core.client.ui.utils.BlitFloat;
import rotp.core.client.ui.utils.GuiIcon;
import rotp.core.compat.v1_21_4.missingmethods.ARGB;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;

import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.resources.ResourceLocation;

/**
 * Draws the big HUD bars of a look from its picture and its table ({@link LookAtlas}): a shaft cut to the screen's length, the
 * fill cut at the value, the two ends. Every measure is the table's. Client side only, in GUI pixels.
 */
public final class LookBars {
	private static final int SHIMMER_TINT = 0xC0FFFFFF;

	private LookBars() {}

	/**
	 * A bar whose shaft starts at column {@code x}; {@code y} is the row the layout gives the bar.
	 *
	 * @param picture the look's picture, the one {@code atlas} is the table of
	 * @param sign the power's own 20 px sign, null for none; drawn only where the table has a place for it
	 */
	public static void render(PoseStack pose, ResourceLocation picture, LookAtlas atlas, float x, float y, LookAtlas.Bar bar, int screenWidth,
			BarLook look, @Nullable GuiIcon sign) {
		Quads quads = new Quads(pose, picture, atlas);
		paint(quads, atlas, x, y, bar, screenWidth, look);
		quads.draw();
		float top = y + atlas.size(bar).y();
		if (sign != null && bar.sign().isPresent()) {
			List<Integer> at = bar.sign().get();
			sign.render(pose, x + at.get(0), top + at.get(1), SteelBars.iconTint(look.fill, look.locked));
		}
		if (look.locked && bar.padlock().isPresent()) {
			Quads over = new Quads(pose, picture, atlas);
			piece(over, atlas.piece(bar.padlock().get()), x, top, LookAtlas.State.LOCKED, 0);
			over.draw();
		}
	}

	/** All of the bar but its sign and the padlock, from the back to the front. */
	static void paint(Canvas canvas, LookAtlas atlas, float x, float y, LookAtlas.Bar bar, int screenWidth, BarLook look) {
		LookAtlas.Size size = atlas.size(bar);
		LookAtlas.Shaft shaft = size.shaft(screenWidth);
		LookAtlas.State state = look.locked ? LookAtlas.State.LOCKED : look.resolve ? LookAtlas.State.RESOLVE : LookAtlas.State.NORMAL;
		float top = y + size.y();
		float fill = Math.max(0, Math.min(1, look.fill));
		Trough trough = new Trough(canvas, size, shaft, x, top + size.rails());

		trough.rails(atlas.strip(size.railStrip()), state, BlitFloat.NO_TINT);
		if (look.alert > 0) {
			trough.rails(atlas.strip(size.railStrip()), LookAtlas.State.ALERT, ARGB.white(look.alert));
		}
		trough.run(atlas.strip(look.locked ? size.groundLocked().orElse(size.ground()) : size.ground()), 0, 1);
		if (!look.locked) {
			if (look.reserve > fill && size.reserve().isPresent()) {
				trough.run(atlas.strip(size.reserve().get()), fill, look.reserve);
			}
			if (look.ghost > fill) {
				trough.run(atlas.strip(size.ghost()), fill, look.ghost);
			}
			if (size.shade().isPresent() && fill > 0 && fill < 1 && look.ghost <= fill) {
				trough.column(atlas.strip(size.shade().get()), trough.end(fill));
			}
			trough.run(atlas.strip(bar.fill()), 0, fill);
			if (look.resolve && size.resolve().isPresent()) {
				trough.run(atlas.strip(size.resolve().get()), 0, fill);
			}
			light(trough, atlas.strip(bar.edge()), fill, look);
		}
		if (bar.mark().isPresent()) {
			LookAtlas.Piece mark = atlas.piece(bar.mark().get());
			boolean lit = look.jewel && !look.locked;
			canvas.add(x + Math.round(shaft.length() * bar.markAt()) + mark.x(), top + mark.y(), mark.width(), mark.height(),
					mark.u(), mark.v() + (lit ? mark.height() : 0), mark.width(), mark.height(), BlitFloat.NO_TINT);
		}
		piece(canvas, atlas.piece(bar.end()), x + shaft.length(), top, state, look.alert);
		boolean dark = bar.startDark() && fill <= 0 && !look.resolve;
		piece(canvas, atlas.piece(bar.start()), x, top, dark ? LookAtlas.State.LOCKED : state, look.alert);
	}

	/** The fill's last column, the light of a value that rises and Resolve's over every cell. */
	private static void light(Trough trough, LookAtlas.Strip edge, float fill, BarLook look) {
		float end = trough.end(fill);
		if (fill > 0 && fill < 1) {
			trough.edge(edge, end - (look.bead == 0 ? 2 : 1), end, end, BlitFloat.NO_TINT);
		}
		int length = trough.shaft.length();
		float room = fill < 1 ? end : trough.full();
		if (look.shimmer >= 0) {
			float at = (look.shimmer + 0.5F) * length / BarMotion.SHIMMER_FRAMES;
			trough.edge(edge, at, at + trough.size.shimmerWidth(), room, SHIMMER_TINT);
		}
		if (look.resolve && look.sheen >= 0) {
			float cell = (float) length / trough.size.cells();
			for (int i = 0; i < trough.size.cells(); i++) {
				float at = (i + (look.sheen + 0.5F) / BarMotion.SHEEN_FRAMES) * cell;
				trough.edge(edge, at, at + trough.size.sheenWidth(), room, SHIMMER_TINT);
			}
		}
	}

	private static void piece(Canvas canvas, LookAtlas.Piece piece, float x, float y, LookAtlas.State state, float alert) {
		canvas.add(x + piece.x(), y + piece.y(), piece.width(), piece.height(), piece.u(), piece.v(state), piece.width(), piece.height(),
				BlitFloat.NO_TINT);
		if (alert > 0 && piece.states() > 1) {
			canvas.add(x + piece.x(), y + piece.y(), piece.width(), piece.height(), piece.u(), piece.v(LookAtlas.State.ALERT),
					piece.width(), piece.height(), ARGB.white(alert));
		}
	}

	/** The rows between the rails, and the rails with them. */
	private record Trough(Canvas canvas, LookAtlas.Size size, LookAtlas.Shaft shaft, float x, float y) {
		/** The column a value ends at, on the middle row. */
		float end(float share) {
			float end = shaft.length() * share;
			return size.wholePixels() ? Math.round(end) : end;
		}

		/** Right of every row's end. */
		float full() {
			return shaft.length() + size.rows() * size.slant();
		}

		private float rowEnd(float end, int row) {
			return Math.max(0, Math.min(shaft.length(), end + (size.rows() / 2 - row) * size.slant()));
		}

		void rails(LookAtlas.Strip strip, LookAtlas.State state, int tint) {
			int rails = size.rails();
			int v = strip.v(state);
			canvas.add(x, y - rails, shaft.length(), rails, shaft.u(), v, shaft.length(), rails, tint);
			canvas.add(x, y + size.rows(), shaft.length(), rails, shaft.u(), v + rails, shaft.length(), rails, tint);
		}

		/** A strip from one share of the bar to another; 0 and 1 are the bar's own upright ends. */
		void run(LookAtlas.Strip strip, float from, float to) {
			int height = size.slant() == 0 ? size.rows() : 1;
			for (int row = 0; row < size.rows(); row += height) {
				float left = from <= 0 ? 0 : rowEnd(end(from), row);
				float right = to <= 0 ? 0 : to >= 1 ? shaft.length() : rowEnd(end(to), row);
				canvas.add(x + left, y + row, right - left, height, shaft.u() + left, strip.v() + row, right - left, height, BlitFloat.NO_TINT);
			}
		}

		/** The strip's column at {@code at}, short of the shaft's end. */
		void column(LookAtlas.Strip strip, float at) {
			for (int row = 0; row < size.rows(); row++) {
				float left = rowEnd(at, row);
				float right = Math.min(shaft.length(), left + 1);
				canvas.add(x + left, y + row, right - left, 1, shaft.u() + left, strip.v() + row, right - left, 1, BlitFloat.NO_TINT);
			}
		}

		/** Columns {@code from}..{@code to} of the edge, each as it looks at its place, short of {@code end}. */
		void edge(LookAtlas.Strip strip, float from, float to, float end, int tint) {
			for (int row = 0; row < size.rows(); row++) {
				float left = rowEnd(from, row);
				float right = rowEnd(Math.min(to, end), row);
				float column = Math.min(shaft.length() - 1, (int) left) + 0.5F;
				canvas.add(x + left, y + row, right - left, 1, shaft.u() + column, strip.v() + row + 0.5F, 0, 0, tint);
			}
		}
	}

	/** Takes parts of the picture in the order they lie on one another; a size of 0 in the picture is one tone for all of it. */
	interface Canvas {
		void add(float x, float y, float width, float height, float u, float v, float uWidth, float vHeight, int tint);
	}

	/** Parts of the picture for one draw call. */
	private static final class Quads implements Canvas {
		private final Matrix4f matrix;
		private final BufferBuilder buffer;
		private final LookAtlas atlas;

		Quads(PoseStack pose, ResourceLocation picture, LookAtlas atlas) {
			RenderSystem.enableBlend();
			RenderSystem.defaultBlendFunc();
			RenderSystem.setShaderTexture(0, picture);
			RenderSystem.setShader(GameRenderer::getPositionTexColorShader);
			this.atlas = atlas;
			matrix = pose.last().pose();
			buffer = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
		}

		@Override
		public void add(float x, float y, float width, float height, float u, float v, float uWidth, float vHeight, int tint) {
			if (width <= 0) {
				return;
			}
			float u0 = u / atlas.width();
			float u1 = (u + uWidth) / atlas.width();
			float v0 = v / atlas.height();
			float v1 = (v + vHeight) / atlas.height();
			buffer.addVertex(matrix, x, y, 0).setUv(u0, v0).setColor(tint);
			buffer.addVertex(matrix, x, y + height, 0).setUv(u0, v1).setColor(tint);
			buffer.addVertex(matrix, x + width, y + height, 0).setUv(u1, v1).setColor(tint);
			buffer.addVertex(matrix, x + width, y, 0).setUv(u1, v0).setColor(tint);
		}

		void draw() {
			BufferUploader.drawWithShader(buffer.buildOrThrow());
		}
	}
}
