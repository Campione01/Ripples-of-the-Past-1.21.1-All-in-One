package rotp.core.client.ui.hud_power;

import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import javax.annotation.Nullable;

import rotp.core.core.JojoMod;

import net.minecraft.resources.ResourceLocation;

/**
 * The ability bars' pieces in the R775 look, each a sprite of the GUI atlas in {@code bars/}, with their sizes and where they
 * lie, all in GUI units. A bar is a shaft (a trough of ten cells in a rim of one pixel) with an emblem over its left end and
 * its power's own piece at the right one; everything is placed from the shaft's upper left corner. Free of the
 * game's classes until a picture is drawn, for the layout and the tests.
 */
public final class BarSprites {
	/** On a screen this wide or wider the bars have their full length. */
	public static final int WIDE_SCREEN_WIDTH = 640;
	public static final int CELLS = 10;
	/** The rim round the trough. */
	public static final int RIM = 1;
	/** The end piece starts this far before the shaft's right end. */
	public static final int END_OVERLAP = 2;
	/** From the shaft's right end to the number beside it. */
	public static final int NUMBER_GAP = 15;

	/** What any bar with a big shaft may cover: left of the shaft, above it, past its right end, and the rows in all. */
	public static final int BIG_LEFT = 8;
	public static final int BIG_RISE = 3;
	public static final int BIG_PAST_END = 10;
	public static final int BIG_ROWS = 13;
	/** The same of a slim one, whose rows start with the big shaft's. */
	public static final int SLIM_LEFT = 2;
	public static final int SLIM_PAST_END = 8;
	public static final int SLIM_ROWS = 8;
	/** A small bar's round emblem, 11 x 11: so far left of the shaft and above it. */
	public static final int SMALL_LEFT = 8;
	public static final int SMALL_RISE = 3;
	public static final int SMALL_ROWS = 11;

	/** One picture: {@code path} under the GUI sprites, and its size. */
	public static final class Sprite {
		private final String path;
		private final int width;
		private final int height;
		@Nullable private ResourceLocation id;

		private Sprite(String path, int width, int height) {
			this.path = path;
			this.width = width;
			this.height = height;
		}

		public String path() {
			return path;
		}

		public int width() {
			return width;
		}

		public int height() {
			return height;
		}

		/** Its id in the GUI atlas, made when it is first drawn: add-ons' tests ask the layout for sizes without the game's classes. */
		public ResourceLocation id() {
			if (id == null) {
				id = ResourceLocation.fromNamespaceAndPath(JojoMod.MOD_ID, path);
			}
			return id;
		}

		private static Sprite of(int width, int height, String... name) {
			StringBuilder path = new StringBuilder("bars/");
			for (int i = 0; i < name.length; i++) {
				path.append(i > 0 && !name[i].isEmpty() ? "_" : "").append(name[i]);
			}
			return new Sprite(path.toString(), width, height);
		}
	}

	/**
	 * The state a bar shows: its metal as it is, gold in resolve mode, dull iron out of use, lit in red after a try without
	 * energy. LOW is the stamina bar's emblem alone.
	 */
	public enum Metal {
		NORMAL(""), LOW("low"), RESOLVE("resolve"), LOCKED("locked"), ALERT("alert");

		final String suffix;
		/** The big shaft's rim at its full length: a shorter one is its left part with its last column. Null for LOW. */
		@Nullable final Sprite rim;
		/** The stamina bar's mark at one half, in the rim; null for ALERT, which that bar does not show, and LOW. */
		@Nullable final Sprite tick;
		/** The bright pixel in the right end wall of a full bar; null for a locked bar, an empty one's alert and LOW. */
		@Nullable final Sprite full;

		Metal(String suffix) {
			this.suffix = suffix;
			boolean low = "low".equals(suffix);
			boolean alert = "alert".equals(suffix);
			this.rim = low ? null : Sprite.of(182, 7, "rim", suffix);
			this.tick = low || alert ? null : Sprite.of(1, 7, "tick", suffix);
			this.full = low || alert || "locked".equals(suffix) ? null : Sprite.of(1, 1, "full", suffix);
		}
	}

	public enum Shaft {
		WIDE(182, 5, false, "", true, true), NARROW(118, 5, false, "short", true, true),
		SLIM_WIDE(182, 4, true, "", false, false), SLIM_NARROW(68, 4, true, "short", false, false),
		/** The bars on two powers' pages, as long at every screen width: Hamon's introduction, the vampire's numbers. */
		HAMON_PAGE(156, 5, false, "156", false, true), VAMPIRE_PAGE(164, 5, false, "164", false, false),
		/** The small bar of a held power while another one is chosen, as long at every screen width ({@link HeldEnergyRow}). */
		SMALL(42, 4, true, "small", false, false);

		/** From end wall to end wall. */
		public final int length;
		/** The trough's rows, those of the fill. */
		public final int rows;
		public final boolean slim;
		final String suffix;
		final Sprite trough;
		/** Hatched, for a bar out of use; null for the shafts that never are: the slim ones, the pages'. */
		@Nullable final Sprite troughLocked;
		/** The room from the fill to what the breath still holds; null for the shafts Hamon's bar has not. */
		@Nullable final Sprite reserve;

		Shaft(int length, int rows, boolean slim, String suffix, boolean locks, boolean breath) {
			this.length = length;
			this.rows = rows;
			this.slim = slim;
			this.suffix = suffix;
			this.trough = Sprite.of(inner(), rows, "trough", slim ? "slim" : "", suffix);
			this.troughLocked = locks ? Sprite.of(inner(), rows, "trough", suffix, "locked") : null;
			this.reserve = breath ? Sprite.of(inner(), rows, "reserve", suffix) : null;
		}

		public static Shaft of(boolean slim, int screenWidth) {
			boolean wide = screenWidth >= WIDE_SCREEN_WIDTH;
			return slim ? wide ? SLIM_WIDE : SLIM_NARROW : wide ? WIDE : NARROW;
		}

		/** The trough's columns. */
		public int inner() {
			return length - 2 * RIM;
		}

		/** The shaft's rows with its rim. */
		public int height() {
			return rows + 2 * RIM;
		}

		/** How far under the big shaft's upper edge this one starts, so that the two share their middle. */
		public int drop() {
			return slim ? 1 : 0;
		}

		/** How many of the trough's columns a share (0 to 1) fills. */
		public int columns(float share) {
			return Math.round(inner() * Math.max(0, Math.min(1, share)));
		}

		/** The column of the notch between the fifth cell and the sixth. */
		int halfColumn() {
			return inner() / 2 - 1;
		}

		/** The cell, from 0 on, a column of the trough lies in. */
		int cell(int column) {
			int cell = 0;
			while (cell < CELLS - 1 && column >= Math.round(inner() * (cell + 1) / (float) CELLS)) {
				cell++;
			}
			return cell;
		}
	}

	/** Whose bar it is: its fill, its emblem and its end piece. The stamina bar's inside is painted: {@link StaminaPaint}. */
	public enum Kind {
		STAMINA(true, false, new int[] {-8, -3, 11, 13}, new int[] {-2, 11, 11}, null, Metal.LOW, Metal.RESOLVE, Metal.LOCKED),
		HAMON(false, new int[] {-8, -2, 11, 11}, new int[] {-2, 11, 11}, Shaft.HAMON_PAGE, Metal.ALERT, Metal.LOCKED),
		VAMPIRE(false, new int[] {-8, -2, 11, 11}, new int[] {-1, 11, 10}, Shaft.VAMPIRE_PAGE),
		PILLARMAN(false, new int[] {-8, -2, 11, 11}, new int[] {-2, 11, 10}, Metal.LOCKED),
		ZOMBIE(false, new int[] {-8, -2, 11, 11}, new int[] {-1, 12, 9}),
		/** The Ultimate Lifeform (rotp-ultimate-lifeform). */
		LIFEFORM(false, new int[] {-2, 0, 2, 7}, new int[] {-1, 11, 9}),
		/** The slim bar of the Spin and of Speedwagon (rotp-spin, rotp-speedwagon). */
		SPIN(true, new int[] {-2, 0, 2, 6}, new int[] {-1, 10, 8});

		public final boolean slim;
		/** The emblem's place from the shaft's upper left corner, and the row of the end piece. */
		final int emblemX;
		final int emblemY;
		final int endY;
		/** The fill's bright last column, one column for every cell it may lie in; null for the stamina bar. */
		@Nullable final Sprite edge;
		private final Map<Shaft, Sprite> fills = new EnumMap<>(Shaft.class);
		private final Map<Metal, Sprite> emblems = new EnumMap<>(Metal.class);
		private final Map<Metal, Sprite> ends = new EnumMap<>(Metal.class);

		/** {@code emblem}: x, y, width, height; {@code end}: y, width, height; {@code own}: the metals it has pieces of its own in. */
		Kind(boolean slim, int[] emblem, int[] end, Metal... own) {
			this(false, slim, emblem, end, null, own);
		}

		/** {@code page}: the shaft of its own that its page has. */
		Kind(boolean slim, int[] emblem, int[] end, @Nullable Shaft page, Metal... own) {
			this(false, slim, emblem, end, page, own);
		}

		/** {@code painted}: without pictures of its fill. */
		Kind(boolean painted, boolean slim, int[] emblem, int[] end, @Nullable Shaft page, Metal... own) {
			this.slim = slim;
			this.emblemX = emblem[0];
			this.emblemY = emblem[1];
			this.endY = end[0];
			String name = name().toLowerCase(Locale.ROOT);
			for (Shaft shaft : Shaft.values()) {
				if (!painted && (shaft == shaft(true) || shaft == shaft(false) || shaft == page || shaft == Shaft.SMALL)) {
					fills.put(shaft, Sprite.of(shaft.inner(), shaft.rows, "fill", name, shaft.suffix));
				}
			}
			this.edge = painted ? null : Sprite.of(CELLS, 3, "edge", name);
			List<Metal> metals = new ArrayList<>(List.of(own));
			metals.add(Metal.NORMAL);
			for (Metal metal : metals) {
				emblems.put(metal, Sprite.of(emblem[2], emblem[3], "emblem", name, metal.suffix));
				if (metal != Metal.LOW) {
					ends.put(metal, Sprite.of(end[1], end[2], "end", name, metal.suffix));
				}
			}
		}

		public Shaft shaft(boolean wide) {
			return Shaft.of(slim, wide ? WIDE_SCREEN_WIDTH : 0);
		}

		/** Its fill in a shaft it is drawn in; null in another, and for the stamina bar, whose inside is painted. */
		@Nullable
		Sprite fill(Shaft shaft) {
			return fills.get(shaft);
		}

		boolean has(Metal metal) {
			return emblems.containsKey(metal);
		}

		/** Its emblem in that metal, the normal one where it has none of its own. */
		Sprite emblem(Metal metal) {
			return emblems.getOrDefault(metal, emblems.get(Metal.NORMAL));
		}

		Sprite end(Metal metal) {
			return ends.getOrDefault(metal, ends.get(Metal.NORMAL));
		}
	}

	/** The slim shaft's rim, in its one metal. */
	static final Sprite RIM_SLIM = Sprite.of(182, 6, "rim", "slim");
	/** One column over the notch at one half: in the empty trough, over the fill. */
	static final Sprite HALF_EMPTY = Sprite.of(1, 5, "half", "empty");
	static final Sprite HALF = Sprite.of(1, 5, "half");
	/** The dark column right after the fill, and the bright one that ends the reserve. */
	static final Sprite SHADOW = Sprite.of(1, 5, "shadow");
	static final Sprite RESERVE_EDGE = Sprite.of(1, 5, "reserve", "edge");
	/** The light that runs along the stamina bar's upper rim in resolve mode. */
	static final Sprite GLINT = Sprite.of(3, 1, "glint");
	/**
	 * Round emblems as Hamon's has, for the powers whose own bar has but a cap at its left end ({@link Kind#SPIN},
	 * {@link Kind#LIFEFORM}), where a power is told by its emblem.
	 */
	public static final Sprite ROUND_SPIN = Sprite.of(11, 11, "emblem", "spin", "round");
	public static final Sprite ROUND_SPEEDWAGON = Sprite.of(11, 11, "emblem", "speedwagon", "round");
	public static final Sprite ROUND_LIFEFORM = Sprite.of(11, 11, "emblem", "lifeform", "round");

	private BarSprites() {}

	/** Whether the bars have their full length on a screen so many GUI units wide. */
	public static boolean wide(int screenWidth) {
		return screenWidth >= WIDE_SCREEN_WIDTH;
	}

	/** Every picture of the bars. */
	static Collection<Sprite> all() {
		List<Sprite> all = new ArrayList<>(List.of(RIM_SLIM, HALF_EMPTY, HALF, SHADOW, RESERVE_EDGE, GLINT,
				ROUND_SPIN, ROUND_SPEEDWAGON, ROUND_LIFEFORM));
		for (Metal metal : Metal.values()) {
			all.add(metal.rim);
			all.add(metal.tick);
			all.add(metal.full);
		}
		for (Shaft shaft : Shaft.values()) {
			all.add(shaft.trough);
			all.add(shaft.troughLocked);
			all.add(shaft.reserve);
		}
		for (Kind kind : Kind.values()) {
			all.addAll(kind.fills.values());
			all.add(kind.edge);
			all.addAll(kind.emblems.values());
			all.addAll(kind.ends.values());
		}
		all.removeIf(sprite -> sprite == null);
		return all;
	}
}
