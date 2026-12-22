package rotp.core.client.ui.hud_power;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import com.google.gson.JsonParser;
import com.mojang.serialization.Codec;
import com.mojang.serialization.JsonOps;
import com.mojang.serialization.codecs.RecordCodecBuilder;

/**
 * The table of a HUD look's one picture: where each piece lies in it, where it goes on a bar, how long the bars are and how
 * they are cut. A look is a picture and this table beside it ({@code <name>.png}, {@code <name>.json}), written together by the
 * art's script; {@link LookBars} draws by the table alone, so a new look brings its own two files and no code. Every length is
 * in pixels of the picture, which are GUI pixels on the screen. Kept free of client classes for the layout and the tests.
 *
 * @param width  the picture's own width
 * @param height its height
 * @param pieces what is drawn whole: a bar's ends, its mark, a slot and its states
 * @param strips what is as long as a bar's shaft, one under another at each shaft's {@code u}
 * @param sizes  the bars' measures, one entry for each thickness
 * @param bars   the bars by power: its size, its fill, its two ends
 * @param row    how a row of slots is cut
 */
public record LookAtlas(int width, int height, Map<String, Piece> pieces, Map<String, Strip> strips, Map<String, Size> sizes,
		Map<String, Bar> bars, Row row) {
	/** The state a bar shows in: a piece or a strip with four copies has them in this order under one another. */
	public enum State { NORMAL, ALERT, RESOLVE, LOCKED }

	/** {@code x}, {@code y}: from its host's upper left pixel (the shaft's start, or its end for a bar's end piece, or the slot's). */
	public record Piece(int u, int v, int width, int height, int x, int y, int states) {
		static final Codec<Piece> CODEC = RecordCodecBuilder.create(piece -> piece.group(
				Codec.INT.fieldOf("u").forGetter(Piece::u),
				Codec.INT.fieldOf("v").forGetter(Piece::v),
				Codec.INT.fieldOf("width").forGetter(Piece::width),
				Codec.INT.fieldOf("height").forGetter(Piece::height),
				Codec.INT.optionalFieldOf("x", 0).forGetter(Piece::x),
				Codec.INT.optionalFieldOf("y", 0).forGetter(Piece::y),
				Codec.INT.optionalFieldOf("states", 1).forGetter(Piece::states)).apply(piece, Piece::new));

		public int v(State state) {
			return v + copy(state, states) * height;
		}
	}

	/** {@code rows}: the height of one copy. */
	public record Strip(int v, int rows, int states) {
		static final Codec<Strip> CODEC = RecordCodecBuilder.create(strip -> strip.group(
				Codec.INT.fieldOf("v").forGetter(Strip::v),
				Codec.INT.fieldOf("rows").forGetter(Strip::rows),
				Codec.INT.optionalFieldOf("states", 1).forGetter(Strip::states)).apply(strip, Strip::new));

		public int v(State state) {
			return v + copy(state, states) * rows;
		}
	}

	/** A shaft drawn for its own length, so that its cells come out whole. {@code fromScreenWidth}: the narrowest screen it is for. */
	public record Shaft(int length, int u, int fromScreenWidth) {
		static final Codec<Shaft> CODEC = RecordCodecBuilder.create(shaft -> shaft.group(
				Codec.INT.fieldOf("length").forGetter(Shaft::length),
				Codec.INT.fieldOf("u").forGetter(Shaft::u),
				Codec.INT.fieldOf("from_screen_width").forGetter(Shaft::fromScreenWidth)).apply(shaft, Shaft::new));
	}

	/**
	 * A thickness of bars.
	 *
	 * @param y           the shaft's first row, from the row the layout gives the bar
	 * @param rails       the shaft's rows over its fill, and as many under it: the {@code rails} strip holds the upper ones, then the lower
	 * @param rows        the fill's rows
	 * @param slant       how many pixels further left each row of the fill ends than the one above it; 0 for an upright edge
	 * @param wholePixels the fill ends on a whole pixel, as vanilla's bars do, else at the value's exact place
	 * @param cells       the cells a shaft is divided in, for the light that runs over each
	 * @param shafts      from the one for the widest screen to the one for any ({@code fromScreenWidth} 0)
	 * @param ground      strip under the fill; {@code groundLocked} instead of it on a bar out of use
	 * @param ghost       strip of what a drop took, {@code reserve} of what is set aside, {@code resolve} over the fill in Resolve,
	 *                    {@code shade} the one column right of the fill's end
	 */
	public record Size(int y, int rails, int rows, int slant, boolean wholePixels, int cells, int shimmerWidth, int sheenWidth,
			List<Shaft> shafts, String railStrip, String ground, Optional<String> groundLocked, String ghost, Optional<String> reserve,
			Optional<String> resolve, Optional<String> shade) {
		static final Codec<Size> CODEC = RecordCodecBuilder.create(size -> size.group(
				Codec.INT.optionalFieldOf("y", 0).forGetter(Size::y),
				Codec.INT.fieldOf("rails").forGetter(Size::rails),
				Codec.INT.fieldOf("rows").forGetter(Size::rows),
				Codec.INT.optionalFieldOf("slant", 0).forGetter(Size::slant),
				Codec.BOOL.optionalFieldOf("whole_pixels", true).forGetter(Size::wholePixels),
				Codec.INT.fieldOf("cells").forGetter(Size::cells),
				Codec.INT.fieldOf("shimmer_width").forGetter(Size::shimmerWidth),
				Codec.INT.fieldOf("sheen_width").forGetter(Size::sheenWidth),
				Shaft.CODEC.listOf().fieldOf("shafts").forGetter(Size::shafts),
				Codec.STRING.fieldOf("rail_strip").forGetter(Size::railStrip),
				Codec.STRING.fieldOf("ground").forGetter(Size::ground),
				Codec.STRING.optionalFieldOf("ground_locked").forGetter(Size::groundLocked),
				Codec.STRING.fieldOf("ghost").forGetter(Size::ghost),
				Codec.STRING.optionalFieldOf("reserve").forGetter(Size::reserve),
				Codec.STRING.optionalFieldOf("resolve").forGetter(Size::resolve),
				Codec.STRING.optionalFieldOf("shade").forGetter(Size::shade)).apply(size, Size::new));

		/** All of the shaft's rows. */
		public int height() {
			return rows + 2 * rails;
		}

		/** The shaft for a screen so many GUI pixels wide. */
		public Shaft shaft(int screenWidth) {
			for (Shaft shaft : shafts) {
				if (screenWidth >= shaft.fromScreenWidth) {
					return shaft;
				}
			}
			return shafts.getLast();
		}
	}

	/**
	 * A power's bar.
	 *
	 * @param edge   strip: how the fill's last column looks at each place, and the light that crosses the fill
	 * @param start  piece over the shaft's left end; {@code startDark}: it shows as locked while the bar is empty
	 * @param end    piece at the shaft's right end
	 * @param mark   piece on the shaft at {@code markAt} (0..1), its first copy dim, its second lit
	 * @param sign   where the power's own 20 px sign goes, from the shaft's start; none for a bar whose start piece has it
	 * @param padlock piece over a locked bar
	 */
	public record Bar(String size, String fill, String edge, String start, boolean startDark, String end, Optional<String> mark, float markAt,
			Optional<List<Integer>> sign, Optional<String> padlock) {
		static final Codec<Bar> CODEC = RecordCodecBuilder.create(bar -> bar.group(
				Codec.STRING.fieldOf("size").forGetter(Bar::size),
				Codec.STRING.fieldOf("fill").forGetter(Bar::fill),
				Codec.STRING.fieldOf("edge").forGetter(Bar::edge),
				Codec.STRING.fieldOf("start").forGetter(Bar::start),
				Codec.BOOL.optionalFieldOf("start_dark", false).forGetter(Bar::startDark),
				Codec.STRING.fieldOf("end").forGetter(Bar::end),
				Codec.STRING.optionalFieldOf("mark").forGetter(Bar::mark),
				Codec.FLOAT.optionalFieldOf("mark_at", 0.0F).forGetter(Bar::markAt),
				Codec.INT.listOf(2, 2).optionalFieldOf("sign").forGetter(Bar::sign),
				Codec.STRING.optionalFieldOf("padlock").forGetter(Bar::padlock)).apply(bar, Bar::new));
	}

	/**
	 * A row of slots, cut from a picture of three.
	 *
	 * @param piece the picture of three slots; {@code alone} the one of a single slot
	 * @param first where the picture is cut: the first slot with the line after it
	 * @param step  from one slot to the next
	 */
	public record Row(String piece, String alone, int first, int step) {
		static final Codec<Row> CODEC = RecordCodecBuilder.create(row -> row.group(
				Codec.STRING.fieldOf("piece").forGetter(Row::piece),
				Codec.STRING.fieldOf("alone").forGetter(Row::alone),
				Codec.INT.fieldOf("first").forGetter(Row::first),
				Codec.INT.fieldOf("step").forGetter(Row::step)).apply(row, Row::new));
	}

	/** Part of a picture: {@code width} columns from {@code u} on, drawn {@code x} columns from the row's first. */
	public record Cut(int x, int u, int width) {}

	public static final Codec<LookAtlas> CODEC = RecordCodecBuilder.create(atlas -> atlas.group(
			Codec.INT.fieldOf("width").forGetter(LookAtlas::width),
			Codec.INT.fieldOf("height").forGetter(LookAtlas::height),
			Codec.unboundedMap(Codec.STRING, Piece.CODEC).fieldOf("pieces").forGetter(LookAtlas::pieces),
			Codec.unboundedMap(Codec.STRING, Strip.CODEC).fieldOf("strips").forGetter(LookAtlas::strips),
			Codec.unboundedMap(Codec.STRING, Size.CODEC).fieldOf("sizes").forGetter(LookAtlas::sizes),
			Codec.unboundedMap(Codec.STRING, Bar.CODEC).fieldOf("bars").forGetter(LookAtlas::bars),
			Row.CODEC.fieldOf("row").forGetter(LookAtlas::row)).apply(atlas, LookAtlas::new));

	/** Refuses a table that names what it does not have or reaches out of its picture: such a look would draw rubbish. */
	public LookAtlas {
		pieces.forEach((name, piece) -> check(inside(piece.u, piece.width, width) && inside(piece.v, piece.height * piece.states, height),
				"piece " + name + " lies outside the picture"));
		strips.forEach((name, strip) -> check(inside(strip.v, strip.rows * strip.states, height), "strip " + name + " lies outside the picture"));
		sizes.forEach((name, size) -> {
			check(!size.shafts.isEmpty() && size.shafts.getLast().fromScreenWidth == 0, "size " + name + " has no shaft for a narrow screen");
			for (int i = 0; i < size.shafts.size(); i++) {
				Shaft shaft = size.shafts.get(i);
				check(inside(shaft.u, shaft.length, width), "a shaft of size " + name + " lies outside the picture");
				check(i == 0 || shaft.fromScreenWidth < size.shafts.get(i - 1).fromScreenWidth, "the shafts of size " + name + " are not in order");
			}
			checkStrip(strips, size.railStrip, 2 * size.rails);
			checkStrip(strips, size.ground, size.rows);
			checkStrip(strips, size.ghost, size.rows);
			size.groundLocked.ifPresent(strip -> checkStrip(strips, strip, size.rows));
			size.reserve.ifPresent(strip -> checkStrip(strips, strip, size.rows));
			size.resolve.ifPresent(strip -> checkStrip(strips, strip, size.rows));
			size.shade.ifPresent(strip -> checkStrip(strips, strip, size.rows));
		});
		bars.forEach((name, bar) -> {
			Size size = named(sizes, bar.size, "size");
			checkStrip(strips, bar.fill, size.rows);
			checkStrip(strips, bar.edge, size.rows);
			named(pieces, bar.start, "piece");
			named(pieces, bar.end, "piece");
			bar.mark.ifPresent(piece -> check(named(pieces, piece, "piece").states == 2, "mark " + piece + " has no dim and lit copy"));
			bar.padlock.ifPresent(piece -> named(pieces, piece, "piece"));
		});
		named(pieces, row.alone, "piece");
		check(named(pieces, row.piece, "piece").width > row.first + row.step, "the row's picture holds no three slots");
	}

	/** The table at {@code assets/<namespace>/<path>.json} in the mod's own files. */
	public static LookAtlas load(String namespace, String path) {
		String file = "/assets/" + namespace + "/" + path + ".json";
		try (InputStream in = LookAtlas.class.getResourceAsStream(file)) {
			if (in == null) {
				throw new IllegalStateException("No table of a HUD look at " + file);
			}
			return read(new InputStreamReader(in, StandardCharsets.UTF_8), file);
		}
		catch (IOException e) {
			throw new IllegalStateException("Cannot read the table of a HUD look at " + file, e);
		}
	}

	static LookAtlas read(Reader json, String name) {
		try {
			return CODEC.parse(JsonOps.INSTANCE, JsonParser.parseReader(json)).getOrThrow(IllegalArgumentException::new);
		}
		catch (IllegalArgumentException e) {
			throw new IllegalStateException("The table of a HUD look at " + name + " is wrong: " + e.getMessage(), e);
		}
	}

	public Piece piece(String name) {
		return named(pieces, name, "piece");
	}

	public Bar bar(String name) {
		return named(bars, name, "bar");
	}

	public Size size(Bar bar) {
		return named(sizes, bar.size, "size");
	}

	/** Columns left of the shaft that a bar covers, and right of its last one: what the layout has to leave for its ends. */
	public int reachLeft(Bar bar) {
		return Math.max(0, -piece(bar.start).x);
	}

	public int reachRight(Bar bar) {
		Piece end = piece(bar.end);
		return Math.max(0, end.x + end.width);
	}

	/** The width of a row of {@code slots} slots. */
	public int rowWidth(int slots) {
		return slots <= 0 ? 0 : (slots - 1) * row.step + piece(row.alone).width;
	}

	/** The cuts of a row of {@code slots} slots: the first slot with the line after it, the middle ones, the last. */
	public List<Cut> rowCuts(int slots) {
		if (slots <= 0) {
			return List.of();
		}
		if (slots == 1) {
			Piece alone = piece(row.alone);
			return List.of(new Cut(0, alone.u, alone.width));
		}
		Piece three = piece(row.piece);
		Cut[] cuts = new Cut[slots];
		cuts[0] = new Cut(0, three.u, row.first);
		for (int slot = 1; slot + 1 < slots; slot++) {
			cuts[slot] = new Cut(row.first + (slot - 1) * row.step, three.u + row.first, row.step);
		}
		int last = three.width - row.first - row.step;
		cuts[slots - 1] = new Cut(rowWidth(slots) - last, three.u + three.width - last, last);
		return List.of(cuts);
	}

	Strip strip(String name) {
		return named(strips, name, "strip");
	}

	private static void checkStrip(Map<String, Strip> strips, String name, int rows) {
		check(named(strips, name, "strip").rows == rows, "strip " + name + " is not " + rows + " rows high");
	}

	private static int copy(State state, int states) {
		return state.ordinal() < states ? state.ordinal() : 0;
	}

	private static boolean inside(int from, int length, int picture) {
		return from >= 0 && length > 0 && from + length <= picture;
	}

	private static <T> T named(Map<String, T> entries, String name, String what) {
		T entry = entries.get(name);
		check(entry != null, "there is no " + what + " " + name);
		return entry;
	}

	private static void check(boolean right, String wrong) {
		if (!right) {
			throw new IllegalArgumentException(wrong);
		}
	}
}
