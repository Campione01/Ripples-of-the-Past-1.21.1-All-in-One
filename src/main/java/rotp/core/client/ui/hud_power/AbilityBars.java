package rotp.core.client.ui.hud_power;

import java.util.Objects;
import java.util.function.DoubleSupplier;

import rotp.core.client.ui.hud_power.BarSprites.Kind;
import rotp.core.client.ui.hud_power.BarSprites.Metal;
import rotp.core.client.ui.hud_power.BarSprites.Shaft;
import rotp.core.client.ui.hud_power.BarSprites.Sprite;
import rotp.core.client.ui.utils.BlitFloat;
import rotp.core.client.ui.utils.GuiSprites;
import rotp.core.compat.v1_21_4.missingmethods.ARGB;

import com.mojang.blaze3d.vertex.PoseStack;

import net.minecraft.Util;
import net.minecraft.util.Mth;

/** Draws the ability bars of the R775 look out of their pictures ({@link BarSprites}). Client only. */
public final class AbilityBars {
	/** What is low breathes between its red metal and half of it, once in this time. */
	private static final int LOW_BREATH_MILLIS = 1200;
	/** In resolve mode the light on the fill moves on by a pixel in this time. */
	private static final int GLINT_STEP_MILLIS = 240;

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
		Kind kind = look.kind;
		Shaft shaft = kind.shaft(wide);
		boolean locked = look.locked && !shaft.slim;
		boolean resolve = look.resolve && !shaft.slim;
		float top = y + shaft.drop();
		int end = locked ? 0 : shaft.columns(look.fill);
		draw(pose, locked ? shaft.troughLocked : shaft.trough, x + BarSprites.RIM, top + BarSprites.RIM, BlitFloat.NO_TINT);
		if (!locked) {
			fill(pose, x + BarSprites.RIM, top + BarSprites.RIM, shaft, look, end, resolve);
		}

		Metal metal = locked ? Metal.LOCKED : resolve ? Metal.RESOLVE : Metal.NORMAL;
		boolean full = end == shaft.inner();
		int red = metal != Metal.NORMAL ? 0 : ARGB.white(look.low ? Math.max(breath(), look.alert) : look.alert);
		boolean isRed = red >>> 24 != 0 && !shaft.slim;
		rim(pose, x, top, shaft, kind, metal, shaft.length, BlitFloat.NO_TINT);
		if (isRed) {
			rim(pose, x, top, shaft, kind, Metal.LOW, shaft.length, red);
		}
		if (!shaft.slim) {
			rim(pose, x, top, shaft, kind, Metal.RESOLVE, Mth.ceil(shaft.length * Mth.clamp(gilding.getAsDouble(), 0, 1)), BlitFloat.NO_TINT);
		}
		ends(pose, x, top, shaft, kind, metal, full, BlitFloat.NO_TINT);
		if (isRed && kind.has(Metal.LOW)) {
			ends(pose, x, top, shaft, kind, Metal.LOW, full, red);
		}
	}

	/** What lies in the trough, whose corner is (x, y): the fill up to column {@code end}, and the reserve past it. */
	private static void fill(PoseStack pose, float x, float y, Shaft shaft, BarLook look, int end, boolean resolve) {
		Kind kind = look.kind;
		int half = shaft.halfColumn();
		int held = shaft.reserve != null ? Math.max(end, shaft.columns(look.reserve)) : end;
		boolean shadow = held == end && end > 0 && end < shaft.inner();
		if (held <= half && !(shadow && end == half)) {
			part(pose, BarSprites.HALF_EMPTY, 0, 0, x + half, y, 1, shaft.rows, BlitFloat.NO_TINT);
		}
		if (held > end) {
			part(pose, shaft.reserve, end, 0, x + end, y, held - end, shaft.rows, BlitFloat.NO_TINT);
			part(pose, BarSprites.RESERVE_EDGE, 0, 0, x + held - 1, y, 1, shaft.rows, BlitFloat.NO_TINT);
		}
		else if (shadow) {
			part(pose, BarSprites.SHADOW, 0, 0, x + end, y, 1, shaft.rows, BlitFloat.NO_TINT);
		}
		if (end <= 0) {
			return;
		}
		part(pose, shaft == kind.shaft(true) ? kind.fill : kind.fillShort, 0, 0, x, y, end, shaft.rows, BlitFloat.NO_TINT);
		if (resolve) {
			int step = (int) (Util.getMillis() / GLINT_STEP_MILLIS % shaft.glint.height());
			part(pose, shaft.glint, 0, step, x, y, end, 1, BlitFloat.NO_TINT);
		}
		if (end < shaft.inner()) {
			part(pose, kind.edge, shaft.cell(end - 1), 0, x + end - 1, y, 1, kind.edge.height(), BlitFloat.NO_TINT);
		}
		if (end > half) {
			part(pose, BarSprites.HALF, 0, 0, x + half, y, 1, shaft.rows, BlitFloat.NO_TINT);
		}
	}

	/** The first {@code columns} of the shaft's rim, with the stamina bar's mark at one half. */
	private static void rim(PoseStack pose, float x, float y, Shaft shaft, Kind kind, Metal metal, int columns, int tint) {
		Sprite rim = shaft.slim ? BarSprites.RIM_SLIM : metal.rim;
		int height = shaft.height();
		part(pose, rim, 0, 0, x, y, Math.min(columns, shaft.length - 1), height, tint);
		if (columns >= shaft.length) {
			part(pose, rim, rim.width() - 1, 0, x + shaft.length - 1, y, 1, height, tint);
		}
		int half = BarSprites.RIM + shaft.inner() / 2;
		if (kind == Kind.STAMINA && columns > half) {
			draw(pose, metal.tick, x + half, y, tint);
		}
	}

	/** The emblem and the end piece, and the pixel a full bar lights in its right end wall. */
	private static void ends(PoseStack pose, float x, float y, Shaft shaft, Kind kind, Metal metal, boolean full, int tint) {
		draw(pose, kind.emblem(metal), x + kind.emblemX, y + kind.emblemY, tint);
		draw(pose, kind.end(metal), x + shaft.length - BarSprites.END_OVERLAP, y + kind.endY, tint);
		if (full && metal.full != null) {
			draw(pose, metal.full, x + shaft.length - 1, y + 1, tint);
		}
	}

	private static float breath() {
		return 0.75F + 0.25F * Mth.cos(Util.getMillis() % LOW_BREATH_MILLIS * Mth.TWO_PI / LOW_BREATH_MILLIS);
	}

	private static void draw(PoseStack pose, Sprite sprite, float x, float y, int tint) {
		GuiSprites.draw(pose, sprite.id(), x, y, sprite.width(), sprite.height(), tint);
	}

	private static void part(PoseStack pose, Sprite sprite, int u, int v, float x, float y, int width, int height, int tint) {
		GuiSprites.drawPart(pose, sprite.id(), sprite.width(), sprite.height(), u, v, x, y, width, height, tint);
	}
}
