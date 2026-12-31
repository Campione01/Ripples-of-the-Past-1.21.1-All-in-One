package rotp.core.client.ui.hud_power;

import java.util.Objects;
import java.util.function.DoubleSupplier;

import rotp.core.client.ui.hud_power.BarSprites.Kind;
import rotp.core.client.ui.hud_power.BarSprites.Metal;
import rotp.core.client.ui.hud_power.BarSprites.Shaft;
import rotp.core.client.ui.hud_power.BarSprites.Sprite;
import rotp.core.client.ui.utils.BlitFloat;
import rotp.core.client.ui.utils.ColorRuns;
import rotp.core.client.ui.utils.GuiSprites;

import com.mojang.blaze3d.vertex.PoseStack;

import net.minecraft.util.Mth;

/** Draws the ability bars of the R775 look out of their pictures ({@link BarSprites}). Client only. */
public final class AbilityBars {
	/** In resolve mode the light on the rim moves on by a pixel in this time. */
	private static final int GLINT_STEP_MILLIS = 180;
	/** Under this much of resolve mode's strength the light on the rim goes out. */
	private static final float GLINT_STRENGTH = 0.25F;

	private static final StaminaPaint STAMINA = new StaminaPaint();
	private static final int[] SPARK_PIXELS = new int[StaminaPaint.SPARK_NUMBERS];

	private static DoubleSupplier gilding = () -> 0;

	private AbilityBars() {}

	/**
	 * Lets an add-on gild the rim of every big bar from the left: {@code share} is asked for each bar drawn, 0 for no gold to
	 * 1 for the whole rim, and must not be null. There is one supplier, the last one given.
	 */
	public static void gildBy(DoubleSupplier share) {
		gilding = Objects.requireNonNull(share);
	}

	/**
	 * A bar with its shaft's left end at {@code x} and {@code y} the upper edge of a big shaft, in GUI units; a slim one stands
	 * a pixel lower, on the same middle. {@code wide}: at its full length ({@link BarSprites#wide}).
	 */
	public static void render(PoseStack pose, float x, float y, boolean wide, BarLook look) {
		render(pose, x, y, look.kind.shaft(wide), look);
	}

	/** The same in the shaft given: one of the bar's own (a power's page has its own length). */
	public static void render(PoseStack pose, float x, float y, Shaft shaft, BarLook look) {
		Kind kind = look.kind;
		boolean locked = look.locked && shaft.troughLocked != null;
		boolean resolve = look.resolve && !shaft.slim;
		float top = y + shaft.drop();
		StaminaFlow flow = locked ? null : look.flow;
		int end = locked ? 0 : flow != null ? flow.end() : shaft.columns(look.fill);
		if (flow != null) {
			ColorRuns.drawPicture(pose, x + BarSprites.RIM, top + BarSprites.RIM, STAMINA.paint(flow), flow.shaft().inner(), flow.shaft().rows);
		}
		else {
			draw(pose, locked ? shaft.troughLocked : shaft.trough, x + BarSprites.RIM, top + BarSprites.RIM);
			if (!locked) {
				fill(pose, x + BarSprites.RIM, top + BarSprites.RIM, shaft, look, end);
			}
		}

		Metal metal = locked ? Metal.LOCKED : resolve ? Metal.RESOLVE : Metal.NORMAL;
		boolean full = end == shaft.inner();
		rim(pose, x, top, shaft, kind, metal, shaft.length);
		// over the metal: the flash of a try without energy
		boolean alert = metal == Metal.NORMAL && !shaft.slim && look.alert && kind.has(Metal.ALERT);
		if (alert) {
			rim(pose, x, top, shaft, kind, Metal.ALERT, shaft.length);
		}
		if (!shaft.slim) {
			rim(pose, x, top, shaft, kind, Metal.RESOLVE, Mth.ceil(shaft.length * Mth.clamp(gilding.getAsDouble(), 0, 1)));
		}
		if (flow != null && flow.churns() && flow.strength() > GLINT_STRENGTH) {
			draw(pose, BarSprites.GLINT, x + flow.rimLight(GLINT_STEP_MILLIS) - 1, top);
		}
		Metal emblem = metal != Metal.NORMAL ? metal : flow != null && end == 0 ? Metal.LOCKED : look.low ? Metal.LOW : metal;
		ends(pose, x, top, shaft, kind, emblem, metal, full);
		if (alert) {
			ends(pose, x, top, shaft, kind, Metal.ALERT, Metal.ALERT, full);
		}
		if (flow != null) {
			ColorRuns.drawPixels(pose, x, top, SPARK_PIXELS, STAMINA.paintSparks(flow, SPARK_PIXELS));
		}
	}

	/**
	 * The small bar of a held power while another one is chosen: its shaft's corner at (x, y), {@code share} (0 to 1) of it
	 * filled, the power told by the round {@code emblem}; without the end piece and the notch at one half.
	 */
	static void renderSmall(PoseStack pose, float x, float y, Kind kind, Sprite emblem, float share) {
		Shaft shaft = Shaft.SMALL;
		float left = x + BarSprites.RIM;
		float top = y + BarSprites.RIM;
		int end = shaft.columns(share);
		draw(pose, shaft.trough, left, top);
		if (end > 0) {
			part(pose, kind.fill(shaft), 0, 0, left, top, end, shaft.rows);
			if (end < shaft.inner()) {
				part(pose, BarSprites.SHADOW, 0, 0, left + end, top, 1, shaft.rows);
				part(pose, kind.edge, shaft.cell(end - 1), 0, left + end - 1, top, 1, kind.edge.height());
			}
		}
		rim(pose, x, y, shaft, kind, Metal.NORMAL, shaft.length);
		draw(pose, emblem, x - BarSprites.SMALL_LEFT, y - BarSprites.SMALL_RISE);
	}

	/** What lies in the trough, whose corner is (x, y): the fill up to column {@code end}, and the reserve past it. */
	private static void fill(PoseStack pose, float x, float y, Shaft shaft, BarLook look, int end) {
		Kind kind = look.kind;
		int half = shaft.halfColumn();
		int held = shaft.reserve != null ? Math.max(end, shaft.columns(look.reserve)) : end;
		boolean shadow = held == end && end > 0 && end < shaft.inner();
		if (held <= half && !(shadow && end == half)) {
			part(pose, BarSprites.HALF_EMPTY, 0, 0, x + half, y, 1, shaft.rows);
		}
		if (held > end) {
			part(pose, shaft.reserve, end, 0, x + end, y, held - end, shaft.rows);
			part(pose, BarSprites.RESERVE_EDGE, 0, 0, x + held - 1, y, 1, shaft.rows);
		}
		else if (shadow) {
			part(pose, BarSprites.SHADOW, 0, 0, x + end, y, 1, shaft.rows);
		}
		if (end <= 0) {
			return;
		}
		part(pose, kind.fill(shaft), 0, 0, x, y, end, shaft.rows);
		if (end < shaft.inner()) {
			part(pose, kind.edge, shaft.cell(end - 1), 0, x + end - 1, y, 1, kind.edge.height());
		}
		if (end > half) {
			part(pose, BarSprites.HALF, 0, 0, x + half, y, 1, shaft.rows);
		}
	}

	/** The first {@code columns} of the shaft's rim, with the stamina bar's mark at one half. */
	private static void rim(PoseStack pose, float x, float y, Shaft shaft, Kind kind, Metal metal, int columns) {
		Sprite rim = shaft.slim ? BarSprites.RIM_SLIM : metal.rim;
		int height = shaft.height();
		part(pose, rim, 0, 0, x, y, Math.min(columns, shaft.length - 1), height);
		if (columns >= shaft.length) {
			part(pose, rim, rim.width() - 1, 0, x + shaft.length - 1, y, 1, height);
		}
		int half = BarSprites.RIM + shaft.inner() / 2;
		if (kind == Kind.STAMINA && columns > half) {
			draw(pose, metal.tick, x + half, y);
		}
	}

	/** The emblem and the end piece, and the pixel a full bar lights in its right end wall. */
	private static void ends(PoseStack pose, float x, float y, Shaft shaft, Kind kind, Metal emblem, Metal metal, boolean full) {
		draw(pose, kind.emblem(emblem), x + kind.emblemX, y + kind.emblemY);
		draw(pose, kind.end(metal), x + shaft.length - BarSprites.END_OVERLAP, y + kind.endY);
		if (full && metal.full != null) {
			draw(pose, metal.full, x + shaft.length - 1, y + 1);
		}
	}

	private static void draw(PoseStack pose, Sprite sprite, float x, float y) {
		GuiSprites.draw(pose, sprite.id(), x, y, sprite.width(), sprite.height(), BlitFloat.NO_TINT);
	}

	private static void part(PoseStack pose, Sprite sprite, int u, int v, float x, float y, int width, int height) {
		GuiSprites.drawPart(pose, sprite.id(), sprite.width(), sprite.height(), u, v, x, y, width, height, BlitFloat.NO_TINT);
	}
}
