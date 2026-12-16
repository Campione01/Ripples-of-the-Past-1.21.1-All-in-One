package rotp.core.client.ui.hud_power;

import rotp.core.client.ui.utils.BlitFloat;
import rotp.core.client.ui.utils.GuiIcon;
import rotp.core.core.JojoMod;
import rotp.core.compat.v1_21_4.missingmethods.ARGB;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;

import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;

/**
 * The HUD bars in the even-rim cold steel style (R775 v1), the default look: a 152 x 10 bar (ink outline, steel rails
 * and end caps alike on every side, a dark trench, a recessed bed, a fill of four stepped tones) with its power's icon in
 * a socket over its left end, and a 152 x 5 mini bar. The classic look is {@link Bars}, whose textures and API stay as
 * they were; every housing here still goes through {@link Bars#_renderHorizontalBar}, which add-ons hook.
 */
public final class SteelBars {
	public static final int LENGTH = 152;
	public static final int WIDTH = 10;
	public static final int LENGTH_MINI = 152;
	public static final int WIDTH_MINI = 5;

	public static final ResourceLocation HOUSING = texture("bar_horizontal_empty.png");
	/** The housing of a bar out of use: iron rails, a hatched bed. */
	public static final ResourceLocation HOUSING_LOCKED = texture("bar_horizontal_locked.png");
	/** The states every power shares; the rows are the {@code STATES_*} constants. */
	public static final ResourceLocation STATES = texture("bar_horizontal_states.png");
	/** The powers' fill atlases, laid out as {@link #renderStyled} reads them. */
	public static final ResourceLocation STAMINA = texture("bar_horizontal_stamina.png");
	public static final ResourceLocation HAMON = texture("bar_horizontal_hamon.png");
	public static final ResourceLocation VAMPIRE = texture("bar_horizontal_vampire.png");
	public static final ResourceLocation PILLARMAN = texture("bar_horizontal_pillarman.png");
	public static final ResourceLocation ZOMBIE = texture("bar_horizontal_zombie.png");
	/** The 20 x 20 icon sockets (normal, alert, resolve, locked along v 0) and the lock crossbars (steel, red at v 20). */
	public static final ResourceLocation SOCKET = texture("bar_socket.png");
	public static final ResourceLocation MINI_HOUSING = texture("bar_horizontal_mini_empty.png");
	/** The mini bar's notches: v 0..4 over the fill, v 5..9 over the bed. */
	public static final ResourceLocation MINI_NOTCHES = texture("bar_horizontal_mini_scale.png");
	/** The stamina mini bar's fill (v 0..4) and its lit edge for each column (v 5..9). */
	public static final ResourceLocation MINI_STAMINA = texture("bar_horizontal_mini_stamina.png");

	/** The fill runs over columns 2..149 of the bar; a full bar also lights the jewel in the end cap at 150. */
	public static final int FILL_START = 2;
	public static final int FILL_SPAN = 148;
	public static final int FILL_LIMIT = FILL_START + FILL_SPAN;
	/** The fill's rows: 3..6. */
	public static final int FILL_Y = 3;
	public static final int FILL_ROWS = 4;
	public static final int JEWEL_X = 150;
	public static final int CLASP_X = 75;
	/** The vampire's pin at 80 % (VampirismData.isHighOnBlood), lit with the bar's jewel. */
	public static final int VAMPIRE_PIN_X = 121;
	/** The regen shimmer's eight frames: a three-column glint at x = 6 + 18 * frame, six columns wide in all. */
	public static final int SHIMMER_FIRST_X = 6;
	public static final int SHIMMER_STEP = 18;

	// a power's fill atlas (152 x 15)
	static final int ATLAS_HEIGHT = 15;
	static final int ATLAS_FILL_V = 0;
	static final int ATLAS_EDGE_V = 4;
	static final int ATLAS_SHIMMER_V = 8;
	static final int ATLAS_BEAD_V = 12;
	// the shared states (152 x 45)
	static final int STATES_HEIGHT = 45;
	static final int STATES_ALERT_V = 0;
	static final int STATES_RESOLVE_V = 10;
	static final int STATES_GHOST_V = 20;
	static final int STATES_RESERVE_V = 24;
	static final int STATES_SHEEN_V = 28;
	static final int STATES_WHITE_V = 32;
	static final int STATES_SPRITES_V = 35;
	static final int SPRITE_CEILING_PIN_U = 0;
	static final int SPRITE_RESOLVE_JEWEL_U = 2;
	static final int SPRITE_CLASP_U = 4;
	static final int SPRITE_CLASP_LOW_U = 6;
	static final int SPRITE_CLASP_RESOLVE_U = 8;
	static final int SPRITE_PIN_DIM_U = 10;
	static final int SPRITE_PIN_LIT_U = 11;
	static final int SPRITE_SHADOW_U = 12;

	public static final int SOCKET_SIZE = 20;
	/** The socket and its icon sit this far left of the bar and {@link #SOCKET_RISE} above it. */
	public static final int SOCKET_INSET = 16;
	public static final int SOCKET_RISE = 5;
	public enum Socket { NORMAL, ALERT, RESOLVE, LOCKED }
	/** The lock over a locked bar's icon: a steel slash (Stone Form), a red cross (out of breath). */
	public enum Crossbar { NONE, STEEL, RED }
	/** The icon as drawn over an empty bar, and over a locked one (multiplied: the icon's own art is kept). */
	public static final int EMPTY_ICON_TINT = 0xFFA5A5A5;
	public static final int LOCKED_ICON_TINT = 0xFF7A808C;

	private SteelBars() {}

	private static ResourceLocation texture(String name) {
		return JojoMod.resLoc("textures/hud/v1/bars/" + name);
	}

	/** The fill's end column: the bar's {@code inset}-pixel ends hold no fill. */
	public static int fillEnd(float length, int inset, float fill) {
		float safeFill = Math.max(0.0F, Math.min(1.0F, fill));
		return inset + Math.round((length - 2 * inset) * safeFill);
	}

	/** Where the fill of a 152 x 10 bar ends: {@link #FILL_START} empty, {@link #FILL_LIMIT} full. */
	public static int fillEnd(float fill) {
		return fillEnd(LENGTH, FILL_START, fill);
	}

	/**
	 * A bar in its power's own tones and its state. Draws, from the back: the housing (iron when locked, through
	 * {@link Bars#_renderHorizontalBar}), the gold or alert rims, Hamon's breath reserve and its ceiling pin, the ghost of
	 * a drop, the fill with its lit leading edge, the resolve sheen, the regen shimmer, the fill's ink shadow, the regen
	 * bead, the bar's mark and the jewel. A power's atlas (152 x 15) holds at v 0..3 its fill (bar rows 3..6) and the
	 * jewel at column 150, at v 4..7 the leading edge for each column, at v 8..11 the eight shimmer frames side by
	 * side, at v 12..14 the bead's light tone (bar rows 2..4).
	 */
	public static void renderStyled(PoseStack poseStack, float x, float y, BarLook look) {
		Minecraft mc = Minecraft.getInstance();
		RenderSystem.enableBlend();
		RenderSystem.defaultBlendFunc();
		Bars._renderHorizontalBar(poseStack, x, y, 0, LENGTH, WIDTH, look.locked ? HOUSING_LOCKED : HOUSING, null, null,
				BlitFloat.NO_TINT, 1);
		if (look.resolve) {
			states(poseStack, mc, x, y, 0, LENGTH, 0, STATES_RESOLVE_V, WIDTH, BlitFloat.NO_TINT);
		}
		else if (look.alert > 0) {
			states(poseStack, mc, x, y, 0, LENGTH, 0, STATES_ALERT_V, WIDTH, ARGB.white(look.alert));
		}
		int end = fillEnd(look.fill);
		boolean full = end >= FILL_LIMIT;
		if (!look.locked) {
			int ghostEnd = look.ghost >= 0 ? fillEnd(look.ghost) : end;
			if (look.reserve >= 0) {
				int reserveEnd = fillEnd(look.reserve);
				states(poseStack, mc, x, y, end, reserveEnd, FILL_Y, STATES_RESERVE_V, FILL_ROWS, BlitFloat.NO_TINT);
				if (FILL_START < reserveEnd && reserveEnd < FILL_LIMIT) {
					sprite(poseStack, mc, x, y, reserveEnd - 1, 2, SPRITE_CEILING_PIN_U, 1, 5);
				}
			}
			if (ghostEnd > end) {
				states(poseStack, mc, x, y, end, ghostEnd, FILL_Y, STATES_GHOST_V, FILL_ROWS, BlitFloat.NO_TINT);
			}
			if (end > FILL_START) {
				atlas(poseStack, mc, look.atlas, x, y, FILL_START, end, FILL_Y, ATLAS_FILL_V, FILL_ROWS);
				if (!full) {
					atlas(poseStack, mc, look.atlas, x, y, end - 1, end, FILL_Y, ATLAS_EDGE_V, FILL_ROWS);
				}
				if (look.resolve && look.sheen >= 0) {
					states(poseStack, mc, x, y, FILL_START, end, FILL_Y, STATES_SHEEN_V + look.sheen, 1, BlitFloat.NO_TINT);
				}
				if (look.shimmer >= 0) {
					int glint = SHIMMER_FIRST_X + SHIMMER_STEP * look.shimmer;
					atlas(poseStack, mc, look.atlas, x, y, Math.max(FILL_START, glint - 3), Math.min(end, glint + 3),
							FILL_Y, ATLAS_SHIMMER_V, FILL_ROWS);
				}
				if (!full) {
					if (ghostEnd <= end) {
						sprite(poseStack, mc, x, y, end, FILL_Y, SPRITE_SHADOW_U, 1, FILL_ROWS);
					}
					if (look.bead >= 0 && end - FILL_START >= 3) {
						bead(poseStack, mc, look, x, y, end);
					}
				}
			}
		}
		switch (look.mark) {
			case STAMINA_CLASP -> sprite(poseStack, mc, x, y, CLASP_X, 0,
					look.resolve ? SPRITE_CLASP_RESOLVE_U
							: look.fill > 0 && look.fill < 0.5F && !look.locked ? SPRITE_CLASP_LOW_U : SPRITE_CLASP_U,
					2, WIDTH);
			case VAMPIRE_PIN -> sprite(poseStack, mc, x, y, VAMPIRE_PIN_X, 0,
					look.jewel && !look.locked ? SPRITE_PIN_LIT_U : SPRITE_PIN_DIM_U, 1, WIDTH);
			case NONE -> {}
		}
		if (!look.locked && look.resolve) {
			sprite(poseStack, mc, x, y, JEWEL_X, FILL_Y, SPRITE_RESOLVE_JEWEL_U, 1, FILL_ROWS);
		}
		else if (!look.locked && look.jewel) {
			atlas(poseStack, mc, look.atlas, x, y, JEWEL_X, JEWEL_X + 1, FILL_Y, ATLAS_FILL_V, FILL_ROWS);
		}
	}

	// the bead: three pixels up the fill's last column into the trench, one beside it
	private static void bead(PoseStack poseStack, Minecraft mc, BarLook look, float x, float y, int end) {
		if (look.bead == 0) {
			states(poseStack, mc, x, y, end - 1, end, 2, STATES_WHITE_V, 3, BlitFloat.NO_TINT);
			states(poseStack, mc, x, y, end - 2, end - 1, FILL_Y, STATES_WHITE_V, 1, BlitFloat.NO_TINT);
		}
		else {
			atlas(poseStack, mc, look.atlas, x, y, end - 1, end, 2, ATLAS_BEAD_V, 3);
			atlas(poseStack, mc, look.atlas, x, y, end - 2, end - 1, FILL_Y, ATLAS_BEAD_V + 1, 1);
		}
	}

	/** Columns {@code from}..{@code to} of the atlas rows {@code v}.., drawn at bar row {@code row}. */
	private static void atlas(PoseStack poseStack, Minecraft mc, ResourceLocation atlas, float x, float y,
			int from, int to, int row, int v, int rows) {
		if (to > from) {
			BlitFloat.blit(poseStack, mc, atlas, x + from, y + row, to - from, rows, 0,
					from, v, to - from, rows, LENGTH, ATLAS_HEIGHT, BlitFloat.NO_TINT);
		}
	}

	private static void states(PoseStack poseStack, Minecraft mc, float x, float y, int from, int to, int row, int v,
			int rows, int tint) {
		if (to > from) {
			BlitFloat.blit(poseStack, mc, STATES, x + from, y + row, to - from, rows, 0,
					from, v, to - from, rows, LENGTH, STATES_HEIGHT, tint);
		}
	}

	/** A small sprite of the states' last rows ({@code u}, its own rows from {@code row}) at bar column {@code column}. */
	private static void sprite(PoseStack poseStack, Minecraft mc, float x, float y, int column, int row, int u,
			int width, int rows) {
		BlitFloat.blit(poseStack, mc, STATES, x + column, y + row, width, rows, 0,
				u, STATES_SPRITES_V + row, width, rows, LENGTH, STATES_HEIGHT, BlitFloat.NO_TINT);
	}

	/** The tint for a bar's icon: none on a bar with something in it, dimmed on an empty one, slate on a locked one. */
	public static int iconTint(float fill, boolean locked) {
		return locked ? LOCKED_ICON_TINT : fill <= 0 ? EMPTY_ICON_TINT : BlitFloat.NO_TINT;
	}

	/**
	 * A bar's icon in its socket, at ({@code barX} - 16, {@code barY} - 5) over the bar's left end: the socket in its
	 * state, the alert socket over it at {@code alert}, the power's own icon untouched but for {@code iconTint}, and
	 * the lock's crossbar.
	 */
	public static void renderSocket(PoseStack poseStack, float barX, float barY, Socket socket, float alert,
			GuiIcon icon, int iconTint, Crossbar crossbar) {
		Minecraft mc = Minecraft.getInstance();
		float x = barX - SOCKET_INSET;
		float y = barY - SOCKET_RISE;
		RenderSystem.enableBlend();
		RenderSystem.defaultBlendFunc();
		socket(poseStack, mc, x, y, socket.ordinal() * SOCKET_SIZE, 0, BlitFloat.NO_TINT);
		if (alert > 0 && socket != Socket.ALERT) {
			socket(poseStack, mc, x, y, Socket.ALERT.ordinal() * SOCKET_SIZE, 0, ARGB.white(alert));
		}
		icon.render(poseStack, x, y, iconTint);
		if (crossbar != Crossbar.NONE) {
			socket(poseStack, mc, x, y, (crossbar.ordinal() - 1) * SOCKET_SIZE, SOCKET_SIZE, BlitFloat.NO_TINT);
		}
	}

	private static void socket(PoseStack poseStack, Minecraft mc, float x, float y, int u, int v, int tint) {
		BlitFloat.blit(poseStack, mc, SOCKET, x, y, SOCKET_SIZE, SOCKET_SIZE, 0,
				u, v, SOCKET_SIZE, SOCKET_SIZE, 4 * SOCKET_SIZE, 2 * SOCKET_SIZE, tint);
	}

	/**
	 * The 152 px mini bar in its power's tones: the housing (through {@link Bars#_renderHorizontalBar}), the fill
	 * ({@code atlas} 152 x 10: v 0..4 the fill, v 5..9 its lit edge for each column) and the notches.
	 */
	public static void renderStyledMini(PoseStack poseStack, float x, float y, float fill, ResourceLocation atlas) {
		Minecraft mc = Minecraft.getInstance();
		RenderSystem.enableBlend();
		RenderSystem.defaultBlendFunc();
		Bars._renderHorizontalBar(poseStack, x, y, 0, LENGTH_MINI, WIDTH_MINI, MINI_HOUSING, null, null, BlitFloat.NO_TINT, 1);
		int end = fillEnd(LENGTH_MINI, 1, fill);
		if (end > 1) {
			BlitFloat.blit(poseStack, mc, atlas, x + 1, y + 1, end - 1, 3, 0,
					1, 1, end - 1, 3, LENGTH_MINI, 2 * WIDTH_MINI, BlitFloat.NO_TINT);
			if (end < LENGTH_MINI - 1) {
				BlitFloat.blit(poseStack, mc, atlas, x + end - 1, y + 1, 1, 3, 0,
						end - 1, WIDTH_MINI + 1, 1, 3, LENGTH_MINI, 2 * WIDTH_MINI, BlitFloat.NO_TINT);
			}
		}
		// v 0..4 of the notches over the fill, v 5..9 over the bed
		BlitFloat.blit(poseStack, mc, MINI_NOTCHES, x, y, end, WIDTH_MINI, 0, 0, 0, end, WIDTH_MINI,
				LENGTH_MINI, 2 * WIDTH_MINI, BlitFloat.NO_TINT);
		BlitFloat.blit(poseStack, mc, MINI_NOTCHES, x + end, y, LENGTH_MINI - end, WIDTH_MINI, 0,
				end, WIDTH_MINI, LENGTH_MINI - end, WIDTH_MINI, LENGTH_MINI, 2 * WIDTH_MINI, BlitFloat.NO_TINT);
	}
}
