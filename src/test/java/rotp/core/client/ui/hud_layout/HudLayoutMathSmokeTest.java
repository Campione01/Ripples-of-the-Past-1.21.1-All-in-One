package rotp.core.client.ui.hud_layout;

import java.util.ArrayList;
import java.util.List;

import rotp.core.config.client.ClientModSettings.HudPlacement;

/**
 * The HUD layout's anchors, stored offsets and scale: a box survives the trip to an offset and back at every size, an
 * offset keeps its distance from its anchor when the screen changes, the scale is whole screen pixels, clamping keeps a
 * placed element on the screen without touching what is stored, outward anchors follow the arm, and sizing from a corner
 * or the wheel keeps the right point still.
 */
public final class HudLayoutMathSmokeTest {
	/** The owner's 640x400, the sizes of the design's call 7, and vanilla's own choice at 1440p, 4K, 720p and 854x480. */
	static final int[][] SIZES = {{640, 400}, {768, 480}, {960, 540}, {640, 360}, {480, 270}, {853, 480}, {683, 384}, {427, 240}};
	private static int checks;

	private HudLayoutMathSmokeTest() {}

	public static void main(String[] args) {
		roundTripIsExact();
		resolutionChangeKeepsTheAnchorDistance();
		scaleIsWholeScreenPixels();
		clampingKeepsPlacedBoxesOnScreen();
		outwardAnchorsFollowTheArm();
		cornerAndWheelKeepTheirFixedPoint();
		cornerDragTakesTheNearestStep();
		scaledRectanglesCoverEveryPixel();
		edgeBoxesKeepTheirLastPixel();
		System.out.println("HUD layout math smoke test passed (" + checks + " checks).");
	}

	// a long thin bar dragged by its corner to half its width: the half-size step puts the corner 6 px from the pointer, the
	// unchanged one 76 px
	private static void cornerDragTakesTheNearestStep() {
		HudBox bar = new HudBox(0, 0, 152, 12);
		check(HudPlacementMath.stepsToReach(bar, bar, 76, 12, true, true, 2) == 1, "the corner goes nearest the pointer");
		HudBox moved = new HudBox(200, 100, 152, 12);
		check(HudPlacementMath.stepsToReach(moved, bar, moved.right() - 76, moved.bottom() - 12, false, false, 2) == 1,
				"from the top-left corner as well");
		check(HudPlacementMath.stepsToReach(bar, bar, 304, 0, true, true, 2) == 4, "and twice as wide: the largest step");
	}

	// a rectangle of the element's own coordinates on the screen covers every pixel it touches there
	private static void scaledRectanglesCoverEveryPixel() {
		Placement.Fixed half = new Placement.Fixed(true, true, new HudBox(0, 0, 40, 20), new HudBox(0, 0, 60, 30), 1.5F);
		check(half.toScreen(new HudBox(1, 0, 6, 4)).equals(new HudBox(1, 0, 10, 6)),
				"[1.5, 10.5) scaled covers the pixels 1 to 10: " + half.toScreen(new HudBox(1, 0, 6, 4)));
		Placement.Fixed third = new Placement.Fixed(true, true, new HudBox(0, 0, 30, 30), new HudBox(10, 10, 20, 20), 2.0F / 3);
		check(third.toScreen(new HudBox(3, 3, 3, 3)).equals(new HudBox(12, 12, 2, 2)),
				"edges that fall on pixel lines stay there at 2/3: " + third.toScreen(new HudBox(3, 3, 3, 3)));
		check(third.toScreen(new HudBox(3, 3, 0, 3)).w() == 0 && half.toScreen(new HudBox(1, 1, 2, 0)).h() == 0,
				"an empty rectangle stays empty");
		check(Placement.IDENTITY.toScreen(new HudBox(5, 7, 11, 13)).equals(new HudBox(5, 7, 11, 13)), "unscaled, unchanged");
	}

	// R775 UI review, N6/N7: a scaled box holds all that is drawn, so one placed against the right or bottom edge keeps its last
	// screen pixel; a pushed box exactly as wide or tall as the screen comes back onto it
	private static void edgeBoxesKeepTheirLastPixel() {
		for (int g = 1; g <= 6; g++) {
			for (int k = HudPlacementMath.scaleSteps(HudPlacementMath.MIN_SCALE, g); k <= 2 * g; k++) {
				for (int length = 0; length <= 64; length++) {
					int scaled = HudPlacementMath.scaled(length, k, g);
					check(scaled * g >= length * k && (scaled - 1) * g < length * k || length == 0 && scaled == 0,
							"the scaled box does not hold " + length + " at " + k + "/" + g + ": " + scaled);
				}
				HudFrameState frame = frame(641, 397, g);
				Placement.Fixed placed = HudResolver.resolve(spec(HudAnchor.TOP_LEFT), new HudBox(0, 0, 20, 11),
						new HudPlacement(5000, 5000, k / (float) g), null, frame);
				check(placed.screenBox().right() == frame.width() && placed.screenBox().bottom() == frame.height()
						&& placed.screenBox().x() + 20 * (double) k / g <= frame.width() + 1e-9
						&& placed.screenBox().y() + 11 * (double) k / g <= frame.height() + 1e-9,
						"a box against the edge is drawn past it at " + k + "/" + g + ": " + placed.screenBox());
			}
		}
		HudFrameState frame = frame(320, 240, 2);
		check(HudResolver.clampPushed(new HudBox(7, 9, 320, 20), frame).x() == 0
				&& HudResolver.clampPushed(new HudBox(7, 9, 20, 240), frame).y() == 0,
				"a pushed box as wide or tall as the screen stays pushed off it");
		check(HudResolver.clampPushed(new HudBox(7, 9, 321, 20), frame).x() == 7, "a box wider than the screen is moved");
	}

	static HudFrameState frame(int width, int height, int guiScale) {
		return HudFrameState.plain(width, height, guiScale, text -> 0);
	}

	private static List<HudAnchor> anchors() {
		List<HudAnchor> anchors = new ArrayList<>();
		float[] fractions = {0, 0.5F, 1};
		for (HudRef ref : HudRef.values()) {
			for (float fx : fractions) {
				for (float fy : fractions) {
					anchors.add(new HudAnchor(ref, fx, fy, fx, fy, false));
					anchors.add(new HudAnchor(ref, fx, fy, 1 - fx, 1 - fy, false));
				}
			}
		}
		anchors.add(HudAnchor.outward(HudRef.HOTBAR_MAIN));
		anchors.add(HudAnchor.outward(HudRef.HOTBAR_OFF));
		return anchors;
	}

	private static HudSpec spec(HudAnchor anchor) {
		return HudSpec.builder("test:element", "test").anchor(anchor).build();
	}

	// (1) box -> (dx, dy) -> box, for every ref and pivot, at every size, G 1..6 and either arm
	private static void roundTripIsExact() {
		List<HudAnchor> anchors = anchors();
		for (int[] size : SIZES) {
			int w = size[0];
			int h = size[1];
			HudBox[] boxes = {new HudBox(0, 0, 1, 1), new HudBox(5, 7, 30, 12), new HudBox(w - 41, h - 23, 41, 23),
					new HudBox(w / 2 - 16, h / 2 - 9, 33, 19), new HudBox(-20, -10, 25, 15)};
			for (int g = 1; g <= 6; g++) {
				for (boolean rightArm : new boolean[] {true, false}) {
					HudFrameState frame = frame(w, h, g).withArm(rightArm);
					for (HudAnchor anchor : anchors) {
						for (HudBox box : boxes) {
							int[] offset = HudPlacementMath.offsetOf(anchor, frame, box);
							HudBox back = HudPlacementMath.target(anchor, frame, offset[0], offset[1], box.w(), box.h());
							check(back.equals(box), "round trip " + anchor + " " + box + " at " + w + "x" + h + " G" + g + " -> " + back);
							if (box.x() >= 0 && box.y() >= 0 && box.right() <= w && box.bottom() <= h) {
								Placement.Fixed placed = HudResolver.resolve(spec(anchor), box,
										new HudPlacement(offset[0], offset[1], 1), null, frame);
								check(placed.screenBox().equals(box) && placed.scale() == 1 && HudResolver.isIdentity(placed),
										"a stored default offset draws where the default does: " + anchor + " " + box);
							}
						}
					}
				}
			}
		}
	}

	// (2) from the owner's screen to each other size: the offset holds from the edge, centre or vanilla box it hangs on
	private static void resolutionChangeKeepsTheAnchorDistance() {
		HudFrameState from = frame(640, 400, 6);
		HudBox topLeft = new HudBox(12, 34, 50, 10);
		HudBox topRight = new HudBox(640 - 60, 4, 50, 10);
		HudBox centre = new HudBox(320 + 20 - 25, 200 - 30 - 5, 50, 10);
		HudBox hotbar = from.ref(HudRef.HOTBAR);
		HudBox aboveHotbar = new HudBox(hotbar.x() + 30, hotbar.y() - 17, 40, 12);
		HudBox bottomRight = new HudBox(640 - 45, 400 - 30, 40, 20);
		int[] tl = HudPlacementMath.offsetOf(HudAnchor.TOP_LEFT, from, topLeft);
		int[] tr = HudPlacementMath.offsetOf(HudAnchor.TOP_RIGHT, from, topRight);
		int[] c = HudPlacementMath.offsetOf(HudAnchor.CENTRE, from, centre);
		int[] ah = HudPlacementMath.offsetOf(HudAnchor.above(HudRef.HOTBAR), from, aboveHotbar);
		int[] br = HudPlacementMath.offsetOf(HudAnchor.BOTTOM_RIGHT, from, bottomRight);
		for (int[] size : SIZES) {
			for (int g = 1; g <= 6; g++) {
				HudFrameState to = frame(size[0], size[1], g);
				int w = size[0];
				int h = size[1];
				HudBox a = HudPlacementMath.target(HudAnchor.TOP_LEFT, to, tl[0], tl[1], 50, 10);
				check(a.x() == 12 && a.y() == 34, "top-left keeps x and y at " + w + "x" + h);
				HudBox b = HudPlacementMath.target(HudAnchor.TOP_RIGHT, to, tr[0], tr[1], 50, 10);
				check(w - b.right() == 10 && b.y() == 4, "top-right keeps its distance from the right edge at " + w + "x" + h);
				HudBox d = HudPlacementMath.target(HudAnchor.BOTTOM_RIGHT, to, br[0], br[1], 40, 20);
				check(w - d.right() == 5 && h - d.bottom() == 10, "bottom-right keeps both distances at " + w + "x" + h);
				HudBox e = HudPlacementMath.target(HudAnchor.CENTRE, to, c[0], c[1], 50, 10);
				check(Math.abs(e.x() + 25 - w / 2.0 - 20) <= 1 && Math.abs(e.y() + 5 - h / 2.0 + 30) <= 1,
						"centre keeps its offset from the centre at " + w + "x" + h);
				HudBox bar = to.ref(HudRef.HOTBAR);
				HudBox f = HudPlacementMath.target(HudAnchor.above(HudRef.HOTBAR), to, ah[0], ah[1], 40, 12);
				check(f.x() - bar.x() == 30 && bar.y() - f.bottom() == 5, "hotbar-anchored keeps its offset from the hotbar at " + w + "x" + h);
			}
		}
	}

	// (3) the scale drawn is k / G with k whole, between ceil(G/2) and 2G, so one sprite pixel covers whole screen pixels
	private static void scaleIsWholeScreenPixels() {
		float[] scales = {-1, 0, 0.1F, 0.3F, 0.5F, 0.6F, 0.75F, 0.9F, 1, 1.1F, 1.2F, 1.25F, 1.5F, 1.99F, 2, 2.5F, 10,
				Float.NaN, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY};
		HudBox box = new HudBox(100, 100, 37, 23);
		for (int g = 1; g <= 6; g++) {
			HudFrameState frame = frame(640, 400, g);
			for (float scale : scales) {
				int k = HudPlacementMath.scaleSteps(scale, g);
				check(k >= Math.max(1, (g + 1) / 2) && k <= 2 * g, "steps " + k + " out of range at G" + g + " for " + scale);
				float effective = HudPlacementMath.effectiveScale(scale, g);
				check(isWhole(effective * g, k), "effective scale times G is the whole steps at G" + g + " for " + scale);
				check(effective >= 0.5F && effective <= 2, "effective scale within [0.5, 2] at G" + g + " for " + scale);
				Placement.Fixed placed = HudResolver.resolve(spec(HudAnchor.TOP_LEFT), box, new HudPlacement(0, 0, scale), null, frame);
				check(isWhole(placed.scale() * g, k), "drawn scale is whole steps at G" + g + " for " + scale);
				check(placed.screenBox().w() == Math.ceilDiv(37 * k, g) && placed.screenBox().h() == Math.ceilDiv(23 * k, g),
						"scaled box is the whole pixels that hold it at G" + g + " for " + scale);
			}
		}
		check(HudPlacementMath.scaleSteps(0.5F, 6) == 3 && HudPlacementMath.scaleSteps(2, 6) == 12
				&& HudPlacementMath.scaleSteps(1, 6) == 6 && HudPlacementMath.scaleSteps(1.25F, 6) == 8, "G6 steps");
		check(HudPlacementMath.scaleSteps(0.5F, 2) == 1 && HudPlacementMath.scaleSteps(0.75F, 2) == 2
				&& HudPlacementMath.scaleSteps(1.5F, 2) == 3, "G2 steps are 0.5, 1, 1.5, 2");
		check(HudPlacementMath.scaleSteps(0.5F, 3) == 2 && HudPlacementMath.scaleSteps(0.5F, 1) == 1
				&& HudPlacementMath.scaleSteps(2, 1) == 2, "the smallest step is ceil(G/2)");
		check(HudPlacementMath.scaleSteps(Float.NaN, 5) == 5 && HudPlacementMath.scaleSteps(Float.POSITIVE_INFINITY, 5) == 5,
				"a broken scale draws at 1");
		HudSpec fixed = HudSpec.builder("test:fixed", "test").scalable(false).build();
		Placement.Fixed unscaled = HudResolver.resolve(fixed, box, new HudPlacement(0, 0, 2), null, frame(640, 400, 6));
		check(unscaled.scale() == 1 && unscaled.screenBox().w() == 37, "an element that does not scale ignores the stored scale");
	}

	// (4) a placed element is shifted onto the screen when drawn; what is stored stays as the player left it
	private static void clampingKeepsPlacedBoxesOnScreen() {
		for (int[] size : SIZES) {
			int w = size[0];
			int h = size[1];
			HudFrameState frame = frame(w, h, 3);
			check(HudPlacementMath.clamp(new HudBox(-10, 5, 30, 10), w, h).equals(new HudBox(0, 5, 30, 10)), "left edge clamp");
			check(HudPlacementMath.clamp(new HudBox(w - 5, h - 5, 30, 20), w, h).equals(new HudBox(w - 30, h - 20, 30, 20)),
					"bottom-right clamp");
			check(HudPlacementMath.clamp(new HudBox(40, -7, w + 10, 10), w, h).equals(new HudBox(0, 0, w + 10, 10)),
					"wider than the screen is pinned left");
			check(HudPlacementMath.clamp(new HudBox(40, 30, 10, h + 3), w, h).equals(new HudBox(40, 0, 10, h + 3)),
					"taller than the screen is pinned to the top");
			for (int[] offset : new int[][] {{5000, 0}, {-5000, 0}, {0, 5000}, {0, -5000}, {w, h}, {-w, -h}, {200, -300}}) {
				for (HudAnchor anchor : new HudAnchor[] {HudAnchor.TOP_LEFT, HudAnchor.BOTTOM_RIGHT, HudAnchor.CENTRE,
						HudAnchor.above(HudRef.HOTBAR), HudAnchor.outward(HudRef.HOTBAR_MAIN)}) {
					HudPlacement entry = new HudPlacement(offset[0], offset[1], 1.5F);
					Placement.Fixed placed = HudResolver.resolve(spec(anchor), new HudBox(10, 10, 40, 16), entry, null, frame);
					HudBox shown = placed.screenBox();
					check(shown.x() >= 0 && shown.y() >= 0 && shown.right() <= w && shown.bottom() <= h,
							"placed box off the screen: " + shown + " at " + w + "x" + h + " for " + anchor);
					check(entry.dx == offset[0] && entry.dy == offset[1] && entry.scale == 1.5F, "resolving rewrote the stored entry");
				}
			}
			HudBox pushed = HudResolver.clampPushed(new HudBox(10, h - 5, 20, 20), frame);
			check(pushed.equals(new HudBox(10, h - 20, 20, 20)), "a default pushed off the screen comes back");
			HudBox huge = HudResolver.clampPushed(new HudBox(-4, h - 5, w + 8, 20), frame);
			check(huge.x() == -4 && huge.y() == h - 20, "a pushed default wider than the screen keeps its x");
		}
		check(HudPlacementMath.clampOffset(9000) == HudPlacementMath.MAX_OFFSET
				&& HudPlacementMath.clampOffset(-9000) == -HudPlacementMath.MAX_OFFSET && HudPlacementMath.clampOffset(17) == 17,
				"stored offsets are read within the limit");
	}

	// (5) the side slots measure x away from the hotbar, so one stored value serves either arm; the refs keep vanilla's
	// own +6 px right and +4 px left
	private static void outwardAnchorsFollowTheArm() {
		for (int[] size : SIZES) {
			int w = size[0];
			int h = size[1];
			int centre = w / 2;
			HudFrameState right = frame(w, h, 2).withArm(true);
			HudFrameState left = frame(w, h, 2).withArm(false);
			HudBox hotbar = right.ref(HudRef.HOTBAR);
			HudBox mainRight = right.ref(HudRef.HOTBAR_MAIN);
			HudBox mainLeft = left.ref(HudRef.HOTBAR_MAIN);
			check(mainRight.x() - hotbar.right() == 6 && hotbar.x() - mainLeft.right() == 4, "vanilla's +6/+4 slot asymmetry");
			HudAnchor leap = HudAnchor.outward(HudRef.HOTBAR_MAIN);
			int[] zero = HudPlacementMath.offsetOf(leap, right, mainRight);
			int[] zeroLeft = HudPlacementMath.offsetOf(leap, left, mainLeft);
			check(zero[0] == 0 && zero[1] == 0 && zeroLeft[0] == 0 && zeroLeft[1] == 0, "the slot itself is offset 0 on both arms");
			HudBox outRight = HudPlacementMath.target(leap, right, 10, -5, 18, 18);
			HudBox outLeft = HudPlacementMath.target(leap, left, 10, -5, 18, 18);
			check(outRight.x() == centre + 97 + 10 && outRight.y() == h - 25, "outward is to the right for a right arm");
			check(outLeft.right() == centre - 95 - 10 && outLeft.y() == h - 25, "outward is to the left for a left arm");
			HudAnchor shell = HudAnchor.outward(HudRef.HOTBAR_OFF);
			HudBox offRight = HudPlacementMath.target(shell, right, 8, 0, 29, 24);
			HudBox offLeft = HudPlacementMath.target(shell, left, 8, 0, 29, 24);
			check(hotbar.x() - offRight.right() == 8 && offLeft.x() - hotbar.right() == 8,
					"the offhand side mirrors too, 8 px out from the hotbar on either side");
			int[] stored = HudPlacementMath.offsetOf(leap, left, outLeft);
			check(stored[0] == 10 && stored[1] == -5, "a box placed left-handed stores the same outward offset");
		}
	}

	// (6) a corner drag keeps the opposite corner; the wheel keeps the pivot
	private static void cornerAndWheelKeepTheirFixedPoint() {
		HudBox base = new HudBox(100, 50, 40, 20);
		for (int g = 1; g <= 6; g++) {
			int low = HudPlacementMath.scaleSteps(HudPlacementMath.MIN_SCALE, g);
			int high = HudPlacementMath.scaleSteps(HudPlacementMath.MAX_SCALE, g);
			for (int k = low; k <= high; k++) {
				HudBox grownBottomRight = HudPlacementMath.scaledFromCorner(base, base, k, g, true, true);
				check(grownBottomRight.x() == base.x() && grownBottomRight.y() == base.y(), "bottom-right drag keeps the top-left");
				HudBox grownTopLeft = HudPlacementMath.scaledFromCorner(base, base, k, g, false, false);
				check(Math.abs(grownTopLeft.right() - base.right()) <= 1 && Math.abs(grownTopLeft.bottom() - base.bottom()) <= 1,
						"top-left drag keeps the bottom-right");
				HudBox grownTopRight = HudPlacementMath.scaledFromCorner(base, base, k, g, true, false);
				check(grownTopRight.x() == base.x() && Math.abs(grownTopRight.bottom() - base.bottom()) <= 1,
						"top-right drag keeps the bottom-left");
				double pointerX = base.x() + base.w() * (double) k / g;
				double pointerY = base.y() + base.h() * (double) k / g;
				check(HudPlacementMath.stepsToReach(base, base, pointerX, pointerY, true, true, g) == k,
						"a pointer on the scaled corner asks for its steps at G" + g + ", k" + k);
			}
			check(HudPlacementMath.stepsToReach(base, base, base.x() + 1000, base.y() + 1000, true, true, g) == high,
					"far beyond the corner stops at the largest step");
			check(HudPlacementMath.stepsToReach(base, base, base.x(), base.y(), true, true, g) == low,
					"onto the fixed corner stops at the smallest step");

			HudFrameState frame = frame(640, 400, g);
			for (HudAnchor anchor : new HudAnchor[] {HudAnchor.CENTRE, HudAnchor.TOP_RIGHT, HudAnchor.below(HudRef.CROSSHAIR)}) {
				HudSpec spec = spec(anchor);
				HudBox reference = frame.ref(anchor.ref());
				int anchorX = HudPlacementMath.anchorX(anchor, reference, false) - 3;
				int anchorY = HudPlacementMath.anchorY(anchor, reference) + 4;
				for (int k = low; k <= high; k++) {
					Placement.Fixed placed = HudResolver.resolve(spec, new HudBox(10, 10, 40, 16),
							new HudPlacement(-3, 4, k / (float) g), null, frame);
					HudBox shown = placed.screenBox();
					int pivotX = shown.x() + HudPlacementMath.pivotX(anchor, shown.w(), false);
					int pivotY = shown.y() + HudPlacementMath.pivotY(anchor, shown.h());
					check(pivotX == anchorX && pivotY == anchorY, "a wheel step moved the pivot of " + anchor + " at G" + g + ", k" + k);
				}
			}
		}
	}

	private static boolean isWhole(float steps, int expected) {
		return Math.abs(steps - expected) < 1.0E-4F;
	}

	private static void check(boolean condition, String message) {
		checks++;
		if (!condition) {
			throw new AssertionError(message);
		}
	}
}
