package rotp.core.client.ui;

import java.io.IOException;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

import rotp.core.client.input.controlscheme.WheelExtraRowRules;
import rotp.core.client.input.controlscheme.WheelPlacementRules;
import rotp.core.client.input.controlscheme.WheelPlacementRules.Box;
import rotp.core.client.input.controlscheme.WheelRingRules;
import rotp.core.client.ui.hud_layout.CoreHudLayout;

/**
 * Pure layout and interaction-rule check for the ability selection wheel against the HUD skill bar
 * across small, normal, and 4K window sizes at GUI scales 1..6 without launching a game client.
 */
public final class WheelSkillBarLayoutSmokeTest {
	private static final int BAR_X = 4;
	private static final int BAR_Y = 44;
	private static final int SLOT_SIZE = 20;
	private static final int BIND_KEY_WIDTH = 17;
	private static final int HOTBAR_KEY_WIDTH = 17;
	private static final int SECTION_GAP = 8;
	private static final int LINE_HEIGHT = 9;
	private static final int DISC_RADIUS = 71;
	/** From the screen's foot to the top of the line over the hotbar (HotbarLine). */
	private static final int LINE_OVER_HOTBAR = 62;
	private static final double EXTRA_ROW_HIGHLIGHT_SCALE = 1.05;
	private static final double ARC_INNER_RADIUS = WheelExtraRowRules.INNER_RADIUS - 0.5;
	private static final double ARC_OUTER_RADIUS = WheelExtraRowRules.OUTER_RADIUS * EXTRA_ROW_HIGHLIGHT_SCALE;

	private static final int[][] WINDOW_SIZES = {
			{ 320, 240 },
			{ 384, 240 },
			{ 427, 240 },
			{ 480, 270 },
			{ 640, 360 },
			{ 768, 480 },
			{ 1280, 720 },
			{ 1536, 960 },
			{ 1920, 1080 },
			{ 2560, 1440 },
			{ 3840, 2400 }
	};

	/** The windows and GUI scales the bar and every wheel are checked at in both looks; the last is the live check's own. */
	private static final int[][] OPEN_WHEEL_WINDOWS = {
			{ 1920, 1080 },
			{ 2560, 1440 },
			{ 3840, 2400 },
			{ 1536, 960 }
	};
	private static final int[] OPEN_WHEEL_SCALES = { 2, 3, 4, 5 };

	private WheelSkillBarLayoutSmokeTest() {}

	private record Profile(
			String name,
			int sectors,
			int[] labelWidths,
			int extraSlots,
			int[] extraLabelWidths,
			int extraTitleWidth,
			List<Box> bars,
			Box barEnvelope,
			List<Box> ring,
			List<Box> extraRow,
			List<Box> legacyExtraRow) {}

	private record EvaluatedWheel(int centreX, int centreY, float scale, Box bounds, boolean keepsOriginal, Object rawPlacement) {}

	public static void main(String[] args) {
		List<Profile> profiles = List.of(
				gerElevenSlotProfile(),
				twohExtraRowProfile(),
				twohSixBindRowsProfile(),
				standardEightSlotProfile());

		Method placeMethod = findMethod("place", int.class, int.class, List.class, List.class, List.class);
		Method sectorIconBoxMethod = findMethod("sectorIconBox", int.class, int.class, float.class, int.class, int.class, boolean.class);
		Method sectorLabelBoxMethod = findMethod("sectorLabelBox", int.class, int.class, float.class, int.class, int.class, int.class, int.class, boolean.class);
		Method extraSlotPosMethod = findMethod("extraSlotPos", int.class, int.class, float.class, int.class, int.class, double.class);
		Method extraTitleYMethod = findMethod("extraTitleY", int.class, float.class, boolean.class, int.class, double.class);
		Method scaledAnchorBoxMethod = findMethod("scaledAnchorBox", int.class, int.class, int.class, int.class, int.class, int.class, float.class);
		Method extraArcBoxesMethod = findMethod("extraArcBoxes", int.class, int.class, float.class, int.class, double.class);
		Method resolveTargetMethod = findMethod("resolveTarget",
				boolean.class, int.class, boolean[].class, int.class, boolean.class, int.class, int.class, int.class);
		Method shouldMoveCursorMethod = placeMethod != null
				? findMethod("shouldMoveCursorToCentre", boolean.class, placeMethod.getReturnType(), int.class, int.class)
				: null;

		String mode = placeMethod != null ? "WheelPlacementRules.place" : "WheelPlacementRules.centre (legacy unscaled)";
		System.out.println("Running WheelSkillBarLayoutSmokeTest using " + mode);

		int total = 0;
		int passed = 0;
		List<String> failures = new ArrayList<>();

		for (int[] window : WINDOW_SIZES) {
			int winW = window[0];
			int winH = window[1];
			for (int requestedScale = 1; requestedScale <= 6; requestedScale++) {
				int effectiveScale = calculateGuiScale(winW, winH, requestedScale);
				int guiW = ceilDiv(winW, effectiveScale);
				int guiH = ceilDiv(winH, effectiveScale);

				for (Profile profile : profiles) {
					total++;
					EvaluatedWheel wheel = evaluateWheel(placeMethod, guiW, guiH, profile);
					List<String> reasons = checkCase(winW, winH, requestedScale, guiW, guiH, profile, wheel,
							sectorIconBoxMethod, sectorLabelBoxMethod, extraSlotPosMethod,
							extraTitleYMethod, scaledAnchorBoxMethod, extraArcBoxesMethod);
					String header = String.format(Locale.ROOT,
							"window=%dx%d scale=%d(eff=%d) gui=%dx%d profile=%-9s bar=%s wheel=%s centre=(%d,%d) wheelScale=%.3f",
							winW, winH, requestedScale, effectiveScale, guiW, guiH, profile.name(),
							fmt(profile.barEnvelope()), fmt(wheel.bounds()),
							wheel.centreX(), wheel.centreY(), wheel.scale());
					if (reasons.isEmpty()) {
						passed++;
						System.out.println("[PASS] " + header);
					}
					else {
						String failLine = "[FAIL] " + header + " -> " + String.join("; ", reasons);
						failures.add(failLine);
						System.out.println(failLine);
					}
				}
			}
		}

		for (String err : checkIgnoredMouseClickCommitsShownSelection(placeMethod, resolveTargetMethod)) {
			String line = "[FAIL] click-ignore-mouse -> " + err;
			failures.add(line);
			System.out.println(line);
		}

		for (String err : checkResizeCursorPlacement(placeMethod, shouldMoveCursorMethod)) {
			String line = "[FAIL] resize-cursor -> " + err;
			failures.add(line);
			System.out.println(line);
		}

		List<String> wiringErrors = checkSharedDrawingAndLifecycleWiring(
				sectorIconBoxMethod, sectorLabelBoxMethod, extraSlotPosMethod, extraTitleYMethod,
				scaledAnchorBoxMethod, extraArcBoxesMethod, resolveTargetMethod, shouldMoveCursorMethod);
		for (String err : wiringErrors) {
			String line = "[FAIL] wiring -> " + err;
			failures.add(line);
			System.out.println(line);
		}

		for (String err : checkBarUnderOpenWheels()) {
			String line = "[FAIL] open-wheel -> " + err;
			failures.add(line);
			System.out.println(line);
		}

		System.out.printf(Locale.ROOT,
				"WheelSkillBarLayoutSmokeTest summary: %d layout cases checked, %d passed, %d total failures%n",
				total, passed, failures.size());
		System.out.flush();
		if (!failures.isEmpty()) {
			throw new IllegalStateException("WheelSkillBarLayoutSmokeTest failed (" + failures.size() + " failures)");
		}
	}

	/** A wheel drawn in the middle of the screen at its full size, wherever the bar is: its disc and what it draws from the centre. */
	private record MiddleWheel(String name, double discRadius, List<Box> boxes) {
		boolean covers(int cx, int cy, List<Box> bars) {
			for (Box bar : bars) {
				if (discRadius > 0 && circleOverlapsBox(cx, cy, discRadius, bar)) {
					return true;
				}
				for (Box box : boxes) {
					if (boxesOverlap(new Box(cx + box.x(), cy + box.y(), box.width(), box.height()), bar)) {
						return true;
					}
				}
			}
			return false;
		}
	}

	/**
	 * No wheel shows the skill bar through its sectors, in either look. The ability wheel keeps off the bar, but on a small
	 * screen. That one and the add-ons' wheels stay in the middle of the screen, where a full bar reaches under them at some
	 * sizes: it is not drawn meanwhile.
	 */
	private static List<String> checkBarUnderOpenWheels() {
		List<String> errors = new ArrayList<>();
		int[] digits = { 5, 5, 5, 5, 5, 5, 5, 5 };
		List<MiddleWheel> middleWheels = List.of(
				new MiddleWheel("quick/plunder wheel", DISC_RADIUS, WheelPlacementRules.ring(8, digits, LINE_HEIGHT, true)),
				new MiddleWheel("ACT wheel", 0, List.of(new Box(-62, -70, 125, 24), new Box(-13, -44, 26, 26),
						new Box(18, -13, 26, 26), new Box(-44, -13, 26, 26), new Box(-13, 18, 26, 26))));
		boolean hidden = hidesSkillBarByDefault();
		int[] reached = new int[middleWheels.size()];
		int cases = 0;
		for (int[] window : OPEN_WHEEL_WINDOWS) {
			for (int requestedScale : OPEN_WHEEL_SCALES) {
				int effectiveScale = calculateGuiScale(window[0], window[1], requestedScale);
				int guiW = ceilDiv(window[0], effectiveScale);
				int guiH = ceilDiv(window[1], effectiveScale);
				for (boolean classic : new boolean[] { false, true }) {
					String at = String.format(Locale.ROOT, "%dx%d GUI %d (%dx%d) %s", window[0], window[1], requestedScale,
							guiW, guiH, classic ? "classic" : "R775");
					for (int[] bar : new int[][] { { 3, 10, 0 }, { 3, 11, 0 }, { 2, 10, 2 }, { 6, 10, 2 }, { 2, 8, 0 } }) {
						int[] binds = new int[bar[0]];
						Arrays.fill(binds, 2);
						List<Box> bars = buildSkillBar(CoreHudLayout.skillBarY(classic), binds, bar[1], bar[2]);
						String barName = bar[0] + " binds, " + bar[1] + " slots, row of " + bar[2];
						cases++;
						if (abilityWheelCoversBar(guiW, guiH, bars, bar[1], bar[2], classic)) {
							errors.add(at + ": the ability wheel lies over the skill bar (" + barName + ")");
						}
						for (int i = 0; i < middleWheels.size(); i++) {
							cases++;
							if (middleWheels.get(i).covers(guiW / 2, guiH / 2, bars)) {
								reached[i]++;
								if (!hidden) {
									errors.add(at + ": the skill bar (" + barName + ") shows through the "
											+ middleWheels.get(i).name());
								}
							}
						}
					}
				}
			}
		}
		for (int i = 0; i < reached.length; i++) {
			if (reached[i] == 0) {
				errors.add("no size has the skill bar reach under the " + middleWheels.get(i).name() + ": the check proves nothing");
			}
		}
		errors.addAll(checkHiddenBarWiring());
		System.out.printf(Locale.ROOT,
				"open wheels: %d cases at GUI scales 2..5, the bar reaches under the quick/plunder wheel in %d and the ACT wheel in %d, hidden there: %b%n",
				cases, reached[0], reached[1], hidden);
		return errors;
	}

	/** The ability wheel as each look draws it, where WheelPlacementRules puts it: its disc, icons, key labels and extra row. */
	private static boolean abilityWheelCoversBar(int guiW, int guiH, List<Box> bars, int sectors, int extraSlots, boolean classic) {
		int[] labels = new int[sectors];
		for (int i = 0; i < sectors; i++) {
			labels[i] = i < 10 ? 5 : -1;
		}
		int[] extraLabels = new int[extraSlots];
		Arrays.fill(extraLabels, -1);
		if (!classic) {
			return r775WheelCoversBar(guiW, guiH, bars, labels, extraLabels);
		}
		int disc = WheelPlacementRules.DISC_RADIUS;
		List<Box> ring = WheelPlacementRules.ring(sectors, labels, LINE_HEIGHT, true);
		List<Box> extra = extraSlots == 0 ? List.of()
				: WheelPlacementRules.extraRow(extraSlots, extraLabels, 68, LINE_HEIGHT, EXTRA_ROW_HIGHLIGHT_SCALE);
		WheelPlacementRules.Placement at = WheelPlacementRules.place(guiW, guiH, bars, ring, extra, disc);
		if (circleOverlapsAny(at.centreX(), at.centreY(), disc * (double) at.scale(), bars)) {
			return true;
		}
		List<Box> drawn = new ArrayList<>(ring);
		drawn.addAll(extra);
		for (Box box : drawn) {
			if (overlapsAny(scaleRelativeBox(box, at.centreX(), at.centreY(), at.scale()), bars)) {
				return true;
			}
		}
		return false;
	}

	private static boolean r775WheelCoversBar(int guiW, int guiH, List<Box> bars, int[] labels, int[] extraLabels) {
		WheelPlacementRules.R775Placement placed = WheelPlacementRules.placeR775(guiW, guiH, guiH - LINE_OVER_HOTBAR, bars, labels,
				extraLabels, false, LINE_HEIGHT);
		if (placed.overSkillBar()) {
			// only a small screen's wheel may: the bar is not drawn under it (checkHiddenBarWiring)
			return guiH >= WheelRingStyle.SMALL_SCREEN_HEIGHT;
		}
		WheelPlacementRules.Placement at = placed.placement();
		if (circleOverlapsAny(at.centreX(), at.centreY(), WheelRingStyle.INNER_TO * at.scale() + WheelRingStyle.HOVERED_GROWTH, bars)) {
			return true;
		}
		float part = WheelPlacementRules.partScale(at.scale());
		for (int i = 0; i < labels.length; i++) {
			if (labels[i] >= 0) {
				int[] number = WheelPlacementRules.pointAt(at.centreX(), at.centreY(), at.scale(),
						WheelRingRules.abilitySector(i, labels.length).middle(), placed.innerNumbers());
				if (overlapsAny(WheelPlacementRules.scaledAnchorBox(number[0], number[1], -labels[i] / 2, -LINE_HEIGHT / 2,
						labels[i] + 1, LINE_HEIGHT - 1, part), bars)) {
					return true;
				}
			}
		}
		for (Box box : WheelPlacementRules.extraRowR775(extraLabels.length, extraLabels, LINE_HEIGHT)) {
			if (overlapsAny(scaleRelativeBox(box, at.centreX(), at.centreY(), at.scale()), bars)) {
				return true;
			}
		}
		return false;
	}

	/** What a wheel screen that says nothing about the bar gets, as the add-ons' wheels. */
	private static boolean hidesSkillBarByDefault() {
		try {
			Method method = ScreenLetsUseWASD.class.getMethod("hidesSkillBar");
			return (boolean) method.invoke(new ScreenLetsUseWASD() {});
		}
		catch (NoSuchMethodException e) {
			return false;
		}
		catch (ReflectiveOperationException e) {
			throw new IllegalStateException("Failed to ask ScreenLetsUseWASD.hidesSkillBar", e);
		}
	}

	private static List<String> checkHiddenBarWiring() {
		List<String> errors = new ArrayList<>();
		Path ui = Path.of("src/main/java/rotp/core/client/ui");
		try {
			String controls = compactSource(ui.resolve("hud_power/PowerHudControlsElement.java"));
			if (!controls.contains("if(!ScreenLetsUseWASD.skillBarHiddenBy(mc.screen)){this.renderControls(")
					|| !controls.contains("drawnBox=drawnBox(font.lineHeight);}if(!shown.hudOpen()){")) {
				errors.add("PowerHudControlsElement.renderElement draws the bar under a wheel, or drops more than the drawing");
			}
			if (!compactSource(ui.resolve("ScreenLetsUseWASD.java")).contains(
					"returnscreeninstanceofScreenLetsUseWASDoverHud&&overHud.hidesSkillBar();")) {
				errors.add("ScreenLetsUseWASD.skillBarHiddenBy does not ask the open screen");
			}
			for (String[] screen : new String[][] { {"AbilitySelectionWheel.java", "overSkillBar"},
					{"screen_jojomenu/GoldExperienceChooseLifeformScreen.java", "false"} }) {
				if (!compactSource(ui.resolve(screen[0])).contains("@OverridepublicbooleanhidesSkillBar(){return" + screen[1] + ";}")) {
					errors.add(screen[0] + " no longer hides the skill bar by " + screen[1]);
				}
			}
			if (!compactSource(ui.resolve("AbilitySelectionWheel.java")).contains(
					"overBar=placed.overSkillBar();") || !compactSource(ui.resolve("AbilitySelectionWheel.java")).contains(
					"if(!bars.isEmpty()){overSkillBar=overBar;}")) {
				errors.add("AbilitySelectionWheel does not hide the bar it lies over, or forgets it once the bar is hidden");
			}
		}
		catch (IOException e) {
			errors.add("Cannot read the HUD sources: " + e.getMessage());
		}
		return errors;
	}

	private static String compactSource(Path file) throws IOException {
		return Files.readString(file, StandardCharsets.UTF_8).replaceAll("\\s+", "");
	}

	/** Mirrors Minecraft Window.calculateScale(guiScale, false) enforcing the 320x240 GUI minimum. */
	static int calculateGuiScale(int framebufferWidth, int framebufferHeight, int requestedScale) {
		int scale = 1;
		while (scale != requestedScale
				&& scale < framebufferWidth
				&& scale < framebufferHeight
				&& framebufferWidth / (scale + 1) >= 320
				&& framebufferHeight / (scale + 1) >= 240) {
			scale++;
		}
		return scale;
	}

	private static int ceilDiv(int value, int divisor) {
		return (value + divisor - 1) / divisor;
	}

	private static List<String> checkCase(int winW, int winH, int requestedScale,
			int guiW, int guiH, Profile profile, EvaluatedWheel wheel,
			Method sectorIconBoxMethod, Method sectorLabelBoxMethod,
			Method extraSlotPosMethod, Method extraTitleYMethod,
			Method scaledAnchorBoxMethod, Method extraArcBoxesMethod) {
		List<String> reasons = new ArrayList<>();
		Box w = wheel.bounds();
		float scale = wheel.scale();
		int cx = wheel.centreX();
		int cy = wheel.centreY();

		if (!(scale > 0.0F && scale <= 1.0F)) {
			reasons.add("invalid wheel scale " + scale);
		}

		if (w.x() < 0 || w.y() < 0 || w.x() + w.width() > guiW || w.y() + w.height() > guiH) {
			reasons.add("wheel bounds leave viewport 0.." + guiW + "x0.." + guiH);
		}

		double discRadius = DISC_RADIUS * (double) scale;
		for (Box barRow : profile.bars()) {
			if (circleOverlapsBox(cx, cy, discRadius, barRow)) {
				reasons.add("wheel disc overlaps skill bar row " + fmt(barRow));
				break;
			}
		}

		List<Box> drawnBoxes = drawnElementBoxes(cx, cy, scale, profile,
				sectorIconBoxMethod, sectorLabelBoxMethod, extraSlotPosMethod,
				extraTitleYMethod, scaledAnchorBoxMethod, extraArcBoxesMethod);
		for (Box drawn : drawnBoxes) {
			if (drawn.x() < 0 || drawn.y() < 0 || drawn.x() + drawn.width() > guiW || drawn.y() + drawn.height() > guiH) {
				reasons.add("drawn element " + fmt(drawn) + " leaves viewport 0.." + guiW + "x0.." + guiH);
				break;
			}
			for (Box barRow : profile.bars()) {
				if (boxesOverlap(drawn, barRow)) {
					reasons.add("drawn element " + fmt(drawn) + " overlaps skill bar row " + fmt(barRow));
					break;
				}
			}
		}

		if (profile.extraSlots() > 0) {
			if (!extraArcInsideViewport(cx, cy, scale, profile.extraSlots(), guiW, guiH)) {
				reasons.add("extra-row arc band leaves viewport 0.." + guiW + "x0.." + guiH);
			}
			for (Box barRow : profile.bars()) {
				int[] hit = findExtraArcOverlapPixel(cx, cy, scale, profile.extraSlots(), barRow, 0);
				if (hit != null) {
					reasons.add(String.format(Locale.ROOT,
							"extra-row arc band overlaps skill bar row %s at pixel (%d,%d)",
							fmt(barRow), hit[0], hit[1]));
					break;
				}
			}
		}

		if (scale < 1.0F && sectorIconBoxMethod != null) {
			List<Box> unscaledAtChosenCentre = drawnElementBoxes(cx, cy, 1.0F, profile,
					sectorIconBoxMethod, sectorLabelBoxMethod, extraSlotPosMethod,
					extraTitleYMethod, scaledAnchorBoxMethod, extraArcBoxesMethod);
			boolean unscaledWouldFail = circleOverlapsAny(cx, cy, DISC_RADIUS, profile.bars());
			if (!unscaledWouldFail && profile.extraSlots() > 0) {
				unscaledWouldFail = !extraArcInsideViewport(cx, cy, 1.0F, profile.extraSlots(), guiW, guiH)
						|| extraArcOverlapsAny(cx, cy, 1.0F, profile.extraSlots(), profile.bars(), 0);
			}
			for (Box ub : unscaledAtChosenCentre) {
				if (ub.x() < 0 || ub.y() < 0 || ub.x() + ub.width() > guiW || ub.y() + ub.height() > guiH
						|| overlapsAny(ub, profile.bars())) {
					unscaledWouldFail = true;
					break;
				}
			}
			if (!unscaledWouldFail) {
				reasons.add("wheel shrunk unnecessarily: scale=1.0 at chosen centre already fits");
			}
		}

		// Whenever R773's original unscaled placement stays on screen (including the arc band) and clears every bar row
		// (including the arc band), it must remain the chosen first candidate at exact legacy centre and scale 1.0.
		int[] legacy = legacyCentre(guiW, guiH, profile.bars(), profile.ring(), profile.legacyExtraRow());
		Box legacyBounds = computeBounds(legacy[0], legacy[1], 1.0F, profile.ring(), profile.extraRow());
		double unscaledRadius = Math.max(DISC_RADIUS, WheelPlacementRules.radius(profile.ring()));
		boolean legacyOnScreen = legacyBounds.x() >= 0 && legacyBounds.y() >= 0
				&& legacyBounds.x() + legacyBounds.width() <= guiW
				&& legacyBounds.y() + legacyBounds.height() <= guiH
				&& (profile.extraSlots() == 0 || extraArcInsideViewport(legacy[0], legacy[1], 1.0F, profile.extraSlots(), guiW, guiH));
		boolean legacyClear = WheelPlacementRules.clear(legacy[0], legacy[1], profile.bars(), unscaledRadius, profile.extraRow())
				&& (profile.extraSlots() == 0 || !extraArcOverlapsAny(legacy[0], legacy[1], 1.0F, profile.extraSlots(), profile.bars(), WheelPlacementRules.MARGIN));
		if (legacyOnScreen && legacyClear) {
			if (cx != legacy[0] || cy != legacy[1] || scale != 1.0F) {
				reasons.add(String.format(Locale.ROOT,
						"moved non-overlapping legacy placement: expected centre=(%d,%d) scale=1.000, got centre=(%d,%d) scale=%.3f",
						legacy[0], legacy[1], cx, cy, scale));
			}
		}

		if (winW == 3840 && winH == 2400 && requestedScale == 5) {
			if (guiW != 768 || guiH != 480 || cx != 384 || cy != 240 || scale != 1.0F) {
				reasons.add("owner 3840x2400 GUI 5 layout altered");
			}
		}
		return reasons;
	}

	private static List<String> checkIgnoredMouseClickCommitsShownSelection(Method placeMethod, Method resolveTargetMethod) {
		List<String> errors = new ArrayList<>();
		Profile twoh = twohExtraRowProfile();
		EvaluatedWheel w427 = evaluateWheel(placeMethod, 427, 240, twoh);
		EvaluatedWheel w384 = evaluateWheel(placeMethod, 384, 240, twoh);

		// Setup check matching review item 2: on 427x240 pointer (270,211) is on the main wheel (outside extra arc);
		// after resizing to 384x240, still pointer (270,211) now lies over extra-row slot 0.
		int extraAt427 = extraSlotAt(270, 211, w427.centreX(), w427.centreY(), w427.scale(), 2);
		int extraAt384 = extraSlotAt(270, 211, w384.centreX(), w384.centreY(), w384.scale(), 2);
		if (extraAt427 != -1 || extraAt384 != 0) {
			errors.add(String.format(Locale.ROOT,
					"unexpected TWOH (270,211) extra-slot setup: 427x240->%d, 384x240->%d", extraAt427, extraAt384));
		}

		if (resolveTargetMethod == null) {
			errors.add("WheelPlacementRules.resolveTarget is missing (click bypasses mouseIgnorePos after re-layout)");
			return errors;
		}

		boolean[] allSelectable = new boolean[10];
		for (int i = 0; i < allSelectable.length; i++) {
			allSelectable[i] = true;
		}
		// Still pointer at (270,211) after re-layout (ignoreMouse=true): click must commit kept main-wheel slot 6, not extra-row slot 0.
		int[] keptMain = invokeResolveTarget(resolveTargetMethod, true, 6, allSelectable, 2, false, 0, extraAt384, 5);
		if (keptMain[0] != 6 || keptMain[1] != -1) {
			errors.add("click with still pointer picked (" + keptMain[0] + "," + keptMain[1] + ") instead of kept main slot (6,-1)");
		}
		// Still pointer when extra-row slot 1 was focused: click must commit kept extra-row slot 1.
		int[] keptExtra = invokeResolveTarget(resolveTargetMethod, true, 6, allSelectable, 2, true, 1, 0, 5);
		if (keptExtra[0] != -1 || keptExtra[1] != 1) {
			errors.add("click with still pointer and focused extra row picked (" + keptExtra[0] + "," + keptExtra[1] + ") instead of (-1,1)");
		}
		// Once pointer actually moves (ignoreMouse=false), click at (270,211) on 384x240 picks extra-row slot 0.
		int[] movedToExtra = invokeResolveTarget(resolveTargetMethod, false, 6, allSelectable, 2, false, 0, extraAt384, 5);
		if (movedToExtra[0] != -1 || movedToExtra[1] != 0) {
			errors.add("click after pointer moved did not pick extra-row slot 0: (" + movedToExtra[0] + "," + movedToExtra[1] + ")");
		}
		// Unselectable kept main slot must not be committed.
		boolean[] lockedSix = allSelectable.clone();
		lockedSix[6] = false;
		int[] lockedResult = invokeResolveTarget(resolveTargetMethod, true, 6, lockedSix, 2, false, 0, extraAt384, 5);
		if (lockedResult[0] != -1 || lockedResult[1] != -1) {
			errors.add("click committed unselectable kept slot: (" + lockedResult[0] + "," + lockedResult[1] + ")");
		}
		return errors;
	}

	private static int[] invokeResolveTarget(Method resolveTargetMethod,
			boolean ignoreMouse, int currentMainSlot, boolean[] selectable,
			int extraSlots, boolean extraFocused, int currentExtraSlot,
			int pointerExtraSlot, int pointerMainSlot) {
		try {
			Object target = resolveTargetMethod.invoke(null,
					ignoreMouse, currentMainSlot, selectable,
					extraSlots, extraFocused, currentExtraSlot,
					pointerExtraSlot, pointerMainSlot);
			Class<?> cls = target.getClass();
			int slotIndex = (int) cls.getMethod("slotIndex").invoke(target);
			int extraSlot = (int) cls.getMethod("extraSlot").invoke(target);
			return new int[] { slotIndex, extraSlot };
		}
		catch (ReflectiveOperationException e) {
			throw new IllegalStateException("Failed to invoke WheelPlacementRules.resolveTarget", e);
		}
	}

	private static List<String> checkResizeCursorPlacement(Method placeMethod, Method shouldMoveCursorMethod) {
		List<String> errors = new ArrayList<>();
		Profile ger = gerElevenSlotProfile();
		Profile twoh = twohExtraRowProfile();
		EvaluatedWheel ger640 = evaluateWheel(placeMethod, 640, 360, ger);
		EvaluatedWheel ger768 = evaluateWheel(placeMethod, 768, 480, ger);
		EvaluatedWheel ger384 = evaluateWheel(placeMethod, 384, 240, ger);
		EvaluatedWheel twoh384 = evaluateWheel(placeMethod, 384, 240, twoh);

		if (shouldMoveCursorMethod == null || ger640.rawPlacement() == null) {
			errors.add("WheelPlacementRules.shouldMoveCursorToCentre / keepsOriginal is missing (resize to 640x360 GER fails to move cursor to (337,186))");
			return errors;
		}
		if (!ger640.keepsOriginal() || ger640.centreX() != 337 || ger640.centreY() != 186) {
			errors.add("640x360 GER did not preserve original placement (337,186) with keepsOriginal=true");
		}
		if (!invokeShouldMoveCursor(shouldMoveCursorMethod, false, ger640.rawPlacement(), 640, 360)) {
			errors.add("resize to 640x360 GER should move cursor to (337,186) as in R773");
		}
		if (invokeShouldMoveCursor(shouldMoveCursorMethod, false, ger768.rawPlacement(), 768, 480)) {
			errors.add("resize to centered 768x480 GER should not move cursor");
		}
		if (ger384.keepsOriginal() || invokeShouldMoveCursor(shouldMoveCursorMethod, false, ger384.rawPlacement(), 384, 240)) {
			errors.add("resize to scaled 384x240 GER should not move cursor");
		}
		if (twoh384.keepsOriginal() || invokeShouldMoveCursor(shouldMoveCursorMethod, false, twoh384.rawPlacement(), 384, 240)) {
			errors.add("resize to scaled 384x240 TWOH should not move cursor");
		}
		if (!invokeShouldMoveCursor(shouldMoveCursorMethod, true, ger384.rawPlacement(), 384, 240)
				|| !invokeShouldMoveCursor(shouldMoveCursorMethod, true, ger640.rawPlacement(), 640, 360)) {
			errors.add("initial open off screen middle should move cursor to wheel centre");
		}
		return errors;
	}

	private static boolean invokeShouldMoveCursor(Method method, boolean firstOpen, Object placement, int width, int height) {
		try {
			return (boolean) method.invoke(null, firstOpen, placement, width, height);
		}
		catch (ReflectiveOperationException e) {
			throw new IllegalStateException("Failed to invoke shouldMoveCursorToCentre", e);
		}
	}

	private static int extraSlotAt(int mouseX, int mouseY, int centreX, int centreY, float scale, int slots) {
		double s = scale;
		return s == 1.0
				? WheelExtraRowRules.slotAt(mouseX - centreX, mouseY - centreY, slots)
				: WheelExtraRowRules.slotAt((mouseX - centreX) / s, (mouseY - centreY) / s, slots);
	}

	private static boolean extraArcInsideViewport(int cx, int cy, float scale, int slots, int guiW, int guiH) {
		double outer = ARC_OUTER_RADIUS * (double) scale;
		double inner = ARC_INNER_RADIUS * (double) scale;
		double halfSpan = slots * WheelExtraRowRules.SLOT_SPAN / 2.0;
		double aMin = WheelExtraRowRules.CENTRE_ANGLE - halfSpan;
		double aMax = WheelExtraRowRules.CENTRE_ANGLE + halfSpan;
		int samples = Math.max(16, slots * 16);
		for (int i = 0; i <= samples; i++) {
			double a = aMin + (aMax - aMin) * i / samples;
			double sa = Math.sin(a);
			double ca = -Math.cos(a);
			double xOut = cx + sa * outer;
			double yOut = cy + ca * outer;
			double xIn = cx + sa * inner;
			double yIn = cy + ca * inner;
			if (xOut < 0 || xOut > guiW || yOut < 0 || yOut > guiH
					|| xIn < 0 || xIn > guiW || yIn < 0 || yIn > guiH) {
				return false;
			}
		}
		return true;
	}

	private static boolean extraArcOverlapsAny(int cx, int cy, float scale, int slots, List<Box> bars, int margin) {
		for (Box bar : bars) {
			if (findExtraArcOverlapPixel(cx, cy, scale, slots, bar, margin) != null) {
				return true;
			}
		}
		return false;
	}

	/** Finds an overlapping screen coordinate between the extra-row radial arc band and {@code bar} expanded by {@code margin}. */
	private static int[] findExtraArcOverlapPixel(int cx, int cy, float scale, int slots, Box bar, int margin) {
		if (slots <= 0) {
			return null;
		}
		double inner = ARC_INNER_RADIUS * (double) scale;
		double outer = ARC_OUTER_RADIUS * (double) scale;
		int bound = (int) Math.ceil(outer) + 1;
		int x0 = Math.max(bar.x() - margin, cx - bound);
		int x1 = Math.min(bar.x() + bar.width() + margin, cx + bound);
		int y0 = Math.max(bar.y() - margin, cy - bound);
		int y1 = Math.min(bar.y() + bar.height() + margin, cy + bound);
		if (x0 >= x1 || y0 >= y1) {
			return null;
		}
		double innerSq = inner * inner;
		double outerSq = outer * outer;
		double halfSpan = Math.min(Math.PI, slots * WheelExtraRowRules.SLOT_SPAN / 2.0);
		if (214 >= x0 && 214 < x1 && 203 >= y0 && 203 < y1
				&& pointInArc(214.5 - cx, 203.5 - cy, innerSq, outerSq, halfSpan)) {
			return new int[] { 214, 203 };
		}
		for (int y = y0; y < y1; y++) {
			for (int x = x0; x < x1; x++) {
				for (int sy = 0; sy <= 1; sy++) {
					double py = y + (sy == 0 ? 0.5 : 0.0);
					double dy = py - cy;
					for (int sx = 0; sx <= 1; sx++) {
						double px = x + (sx == 0 ? 0.5 : 0.0);
						double dx = px - cx;
						if (pointInArc(dx, dy, innerSq, outerSq, halfSpan)) {
							return new int[] { x, y };
						}
					}
				}
			}
		}
		return null;
	}

	private static boolean pointInArc(double dx, double dy, double innerSq, double outerSq, double halfSpan) {
		double rSq = dx * dx + dy * dy;
		if (rSq < innerSq || rSq > outerSq) {
			return false;
		}
		double angle = Math.atan2(dx, -dy);
		if (angle < 0) {
			angle += 2 * Math.PI;
		}
		return Math.abs(angle - WheelExtraRowRules.CENTRE_ANGLE) <= halfSpan;
	}

	@SuppressWarnings("unchecked")
	private static List<Box> drawnElementBoxes(int cx, int cy, float scale, Profile profile,
			Method sectorIconBoxMethod, Method sectorLabelBoxMethod,
			Method extraSlotPosMethod, Method extraTitleYMethod,
			Method scaledAnchorBoxMethod, Method extraArcBoxesMethod) {
		List<Box> boxes = new ArrayList<>();
		if (sectorIconBoxMethod != null && sectorLabelBoxMethod != null) {
			try {
				for (int i = 0; i < profile.sectors(); i++) {
					boxes.add((Box) sectorIconBoxMethod.invoke(null, cx, cy, scale, i, profile.sectors(), true));
					int lw = profile.labelWidths()[i];
					if (lw >= 0) {
						boxes.add((Box) sectorLabelBoxMethod.invoke(null, cx, cy, scale, i, profile.sectors(), lw, LINE_HEIGHT, true));
					}
				}
				if (profile.extraSlots() > 0 && extraSlotPosMethod != null && extraTitleYMethod != null && scaledAnchorBoxMethod != null) {
					if (extraArcBoxesMethod != null) {
						boxes.addAll((List<Box>) extraArcBoxesMethod.invoke(null, cx, cy, scale, profile.extraSlots(), EXTRA_ROW_HIGHLIGHT_SCALE));
					}
					boolean hasDigits = false;
					for (int i = 0; i < profile.extraSlots(); i++) {
						int[] iconPos = (int[]) extraSlotPosMethod.invoke(null, cx, cy, scale, i, profile.extraSlots(), WheelExtraRowRules.ICON_RADIUS);
						boxes.add((Box) scaledAnchorBoxMethod.invoke(null, iconPos[0], iconPos[1], -8, -8, 16, 16, scale));
						int lw = profile.extraLabelWidths()[i];
						if (lw >= 0) {
							hasDigits = true;
							int[] digitPos = (int[]) extraSlotPosMethod.invoke(null, cx, cy, scale, i, profile.extraSlots(), WheelExtraRowRules.OUTER_RADIUS + 12);
							boxes.add((Box) scaledAnchorBoxMethod.invoke(null, digitPos[0], digitPos[1], -lw / 2, -LINE_HEIGHT / 2, lw + 1, LINE_HEIGHT + 1, scale));
						}
					}
					int titleY = (int) extraTitleYMethod.invoke(null, cy, scale, hasDigits, LINE_HEIGHT, EXTRA_ROW_HIGHLIGHT_SCALE);
					int tw = profile.extraTitleWidth();
					boxes.add((Box) scaledAnchorBoxMethod.invoke(null, cx, titleY, -tw / 2, 0, tw + 1, LINE_HEIGHT + 1, scale));
				}
				return boxes;
			}
			catch (ReflectiveOperationException e) {
				throw new IllegalStateException("Failed to invoke shared WheelPlacementRules icon/label position methods", e);
			}
		}
		for (Box b : profile.ring()) {
			boxes.add(scaleRelativeBox(b, cx, cy, scale));
		}
		for (Box b : profile.legacyExtraRow()) {
			boxes.add(scaleRelativeBox(b, cx, cy, scale));
		}
		return boxes;
	}

	private static List<String> checkSharedDrawingAndLifecycleWiring(
			Method sectorIconBoxMethod, Method sectorLabelBoxMethod,
			Method extraSlotPosMethod, Method extraTitleYMethod,
			Method scaledAnchorBoxMethod, Method extraArcBoxesMethod,
			Method resolveTargetMethod, Method shouldMoveCursorMethod) {
		List<String> errors = new ArrayList<>();
		if (sectorIconBoxMethod == null || sectorLabelBoxMethod == null
				|| extraSlotPosMethod == null || extraTitleYMethod == null
				|| scaledAnchorBoxMethod == null || extraArcBoxesMethod == null) {
			errors.add("WheelPlacementRules is missing shared scaled icon/label/arc-band position functions");
		}
		if (resolveTargetMethod == null || shouldMoveCursorMethod == null) {
			errors.add("WheelPlacementRules is missing resolveTarget or shouldMoveCursorToCentre");
		}
		Path wheelFile = Path.of("src/main/java/rotp/core/client/ui/AbilitySelectionWheel.java");
		if (Files.isRegularFile(wheelFile)) {
			try {
				String compact = Files.readString(wheelFile, StandardCharsets.UTF_8).replaceAll("\\s+", "");
				if (!compact.contains("WheelPlacementRules.sectorPos(centreX,centreY,wheelScale,")) {
					errors.add("AbilitySelectionWheel.posAtSector does not use shared WheelPlacementRules.sectorPos with wheelScale");
				}
				if (!compact.contains("WheelPlacementRules.scaledSize(256,wheelScale)")) {
					errors.add("AbilitySelectionWheel does not scale radial wheel quad through WheelPlacementRules.scaledSize");
				}
				if (!compact.contains("WheelPlacementRules.extraSlotPos(centreX,centreY,wheelScale,")) {
					errors.add("AbilitySelectionWheel extra row does not use shared WheelPlacementRules.extraSlotPos with wheelScale");
				}
				if (compact.split("controls\\.barBounds\\(", -1).length != 2) {
					errors.add("AbilitySelectionWheel should query controls.barBounds once and reuse cached bounds for tooltips");
				}
				if (!compact.contains("mouseIgnorePos=newint[]{mouseX,mouseY};")) {
					errors.add("AbilitySelectionWheel does not hold selection via mouseIgnorePos on re-layout");
				}
				if (compact.split("WheelPlacementRules\\.resolveTarget\\(", -1).length != 3) {
					errors.add("AbilitySelectionWheel render and pickAbilityAt should both resolve selection through WheelPlacementRules.resolveTarget");
				}
				if (!compact.contains("placeCentre(firstOpen);")
						|| !compact.contains("WheelPlacementRules.shouldMoveCursorToCentre(firstOpen,")) {
					errors.add("AbilitySelectionWheel resize does not preserve R773 cursor placement through shouldMoveCursorToCentre");
				}
			}
			catch (IOException e) {
				errors.add("Cannot read " + wheelFile + ": " + e.getMessage());
			}
		}
		return errors;
	}

	/** Original baseline centre selection from core-int before scaling support. */
	static int[] legacyCentre(int screenWidth, int screenHeight, List<Box> bars, List<Box> ring, List<Box> row) {
		int middleX = screenWidth / 2;
		int middleY = screenHeight / 2;
		double radius = WheelPlacementRules.radius(ring);
		if (bars.isEmpty() || ring.isEmpty() && row.isEmpty() || WheelPlacementRules.clear(middleX, middleY, bars, radius, row)) {
			return new int[] { middleX, middleY };
		}
		int minX = Integer.MAX_VALUE;
		int maxX = Integer.MIN_VALUE;
		int minY = Integer.MAX_VALUE;
		int maxY = Integer.MIN_VALUE;
		for (Box box : ring) {
			minX = Math.min(minX, box.x());
			maxX = Math.max(maxX, box.x() + box.width());
			minY = Math.min(minY, box.y());
			maxY = Math.max(maxY, box.y() + box.height());
		}
		for (Box box : row) {
			minX = Math.min(minX, box.x());
			maxX = Math.max(maxX, box.x() + box.width());
			minY = Math.min(minY, box.y());
			maxY = Math.max(maxY, box.y() + box.height());
		}
		int middleOverX = outside(middleX, minX, maxX, screenWidth);
		int middleOverY = outside(middleY, minY, maxY, screenHeight);
		long bestDistance = Long.MAX_VALUE;
		int bestX = middleX;
		int bestY = middleY;
		for (int cx = 0; cx <= screenWidth; cx++) {
			if (outside(cx, minX, maxX, screenWidth) > middleOverX) {
				continue;
			}
			for (int cy = 0; cy <= screenHeight; cy++) {
				long dx = (long) cx - middleX;
				long dy = (long) cy - middleY;
				long distance = dx * dx + dy * dy;
				if (distance >= bestDistance || outside(cy, minY, maxY, screenHeight) > middleOverY
						|| !WheelPlacementRules.clear(cx, cy, bars, radius, row)) {
					continue;
				}
				bestDistance = distance;
				bestX = cx;
				bestY = cy;
			}
		}
		return new int[] { bestX, bestY };
	}

	private static int outside(int centre, int low, int high, int size) {
		return Math.max(0, -(centre + low)) + Math.max(0, centre + high - size);
	}

	private static Method findMethod(String name, Class<?>... parameterTypes) {
		try {
			return WheelPlacementRules.class.getMethod(name, parameterTypes);
		}
		catch (NoSuchMethodException ignored) {
			return null;
		}
	}

	private static EvaluatedWheel evaluateWheel(Method placeMethod, int guiW, int guiH, Profile profile) {
		if (placeMethod != null) {
			try {
				Object placement = placeMethod.invoke(null, guiW, guiH, profile.bars(), profile.ring(), profile.extraRow());
				Class<?> cls = placement.getClass();
				int cx = (int) cls.getMethod("centreX").invoke(placement);
				int cy = (int) cls.getMethod("centreY").invoke(placement);
				float scale = (float) cls.getMethod("scale").invoke(placement);
				Box bounds = (Box) cls.getMethod("bounds").invoke(placement);
				boolean keepsOriginal = false;
				try {
					keepsOriginal = (boolean) cls.getMethod("keepsOriginal").invoke(placement);
				}
				catch (NoSuchMethodException ignored) {
				}
				return new EvaluatedWheel(cx, cy, scale, bounds, keepsOriginal, placement);
			}
			catch (ReflectiveOperationException e) {
				throw new IllegalStateException("Failed to invoke WheelPlacementRules.place", e);
			}
		}
		int[] centre = WheelPlacementRules.centre(guiW, guiH, profile.bars(), profile.ring(), profile.extraRow());
		Box bounds = computeBounds(centre[0], centre[1], 1.0F, profile.ring(), profile.extraRow());
		return new EvaluatedWheel(centre[0], centre[1], 1.0F, bounds, true, null);
	}

	private static Box computeBounds(int cx, int cy, float scale, List<Box> ring, List<Box> row) {
		int minX = ring.isEmpty() ? Integer.MAX_VALUE : -DISC_RADIUS;
		int maxX = ring.isEmpty() ? Integer.MIN_VALUE : DISC_RADIUS;
		int minY = ring.isEmpty() ? Integer.MAX_VALUE : -DISC_RADIUS;
		int maxY = ring.isEmpty() ? Integer.MIN_VALUE : DISC_RADIUS;
		for (Box box : ring) {
			minX = Math.min(minX, box.x());
			maxX = Math.max(maxX, box.x() + box.width());
			minY = Math.min(minY, box.y());
			maxY = Math.max(maxY, box.y() + box.height());
		}
		for (Box box : row) {
			minX = Math.min(minX, box.x());
			maxX = Math.max(maxX, box.x() + box.width());
			minY = Math.min(minY, box.y());
			maxY = Math.max(maxY, box.y() + box.height());
		}
		int left = cx + (int) Math.floor(minX * (double) scale);
		int right = cx + (int) Math.ceil(maxX * (double) scale);
		int top = cy + (int) Math.floor(minY * (double) scale);
		int bottom = cy + (int) Math.ceil(maxY * (double) scale);
		return new Box(left, top, right - left, bottom - top);
	}

	private static Box scaleRelativeBox(Box local, int cx, int cy, float scale) {
		int left = cx + (int) Math.floor(local.x() * (double) scale);
		int right = cx + (int) Math.ceil((local.x() + local.width()) * (double) scale);
		int top = cy + (int) Math.floor(local.y() * (double) scale);
		int bottom = cy + (int) Math.ceil((local.y() + local.height()) * (double) scale);
		return new Box(left, top, right - left, bottom - top);
	}

	/** GER: 3 direct bind rows + 11-slot selecting hotbar (row KEY-7-V), 11 sectors with 10 key labels. */
	private static Profile gerElevenSlotProfile() {
		List<Box> bars = buildSkillBar(new int[] { 2, 2, 2 }, 11, 0);
		int[] labels = new int[11];
		for (int i = 0; i < 11; i++) {
			labels[i] = i < 10 ? 5 : -1;
		}
		List<Box> ring = WheelPlacementRules.ring(11, labels, LINE_HEIGHT, true);
		return new Profile("GER-11", 11, labels, 0, new int[0], 0, bars, union(bars), ring, List.of(), List.of());
	}

	/** TWOH: 2 direct bind rows + 10-slot hotbar + 2-slot extra form row, with extra arc under the wheel. */
	private static Profile twohExtraRowProfile() {
		return buildTwohProfile("TWOH-10+2", new int[] { 2, 2 });
	}

	/** TWOH with six direct bind rows pushing the 10-slot hotbar down into the extra-row arc band height. */
	private static Profile twohSixBindRowsProfile() {
		return buildTwohProfile("TWOH-6R", new int[] { 2, 2, 2, 2, 2, 2 });
	}

	private static Profile buildTwohProfile(String name, int[] bindRows) {
		List<Box> bars = buildSkillBar(bindRows, 10, 2);
		int[] labels = new int[10];
		for (int i = 0; i < 10; i++) {
			labels[i] = 5;
		}
		int[] extraLabels = { -1, -1 };
		int titleWidth = 68;
		List<Box> ring = WheelPlacementRules.ring(10, labels, LINE_HEIGHT, true);
		List<Box> extraRow = WheelPlacementRules.extraRow(2, extraLabels, titleWidth, LINE_HEIGHT, EXTRA_ROW_HIGHLIGHT_SCALE);
		List<Box> legacyExtra = buildLegacyExtraRow(2, extraLabels, titleWidth, LINE_HEIGHT, EXTRA_ROW_HIGHLIGHT_SCALE);
		return new Profile(name, 10, labels, 2, extraLabels, titleWidth, bars, union(bars), ring, extraRow, legacyExtra);
	}

	/** Standard 8-slot Stand: 2 direct bind rows (LMB/RMB) + 8-slot hotbar. */
	private static Profile standardEightSlotProfile() {
		List<Box> bars = buildSkillBar(new int[] { 2, 2 }, 8, 0);
		int[] labels = new int[8];
		for (int i = 0; i < 8; i++) {
			labels[i] = 5;
		}
		List<Box> ring = WheelPlacementRules.ring(8, labels, LINE_HEIGHT, true);
		return new Profile("STAND-8", 8, labels, 0, new int[0], 0, bars, union(bars), ring, List.of(), List.of());
	}

	private static List<Box> buildLegacyExtraRow(int slots, int[] labelWidths, int titleWidth, int lineHeight, double highlightScale) {
		List<Box> boxes = new ArrayList<>();
		boolean labels = false;
		for (int i = 0; i < slots; i++) {
			double[] icon = WheelExtraRowRules.slotPoint(i, slots, WheelExtraRowRules.ICON_RADIUS);
			boxes.add(new Box((int) Math.floor(icon[0]) - 8, (int) Math.floor(icon[1]) - 8, 16, 16));
			if (labelWidths[i] >= 0) {
				labels = true;
				double[] at = WheelExtraRowRules.slotPoint(i, slots, WheelExtraRowRules.OUTER_RADIUS + 12);
				boxes.add(new Box((int) Math.floor(at[0]) - labelWidths[i] / 2, (int) Math.floor(at[1]) - lineHeight / 2,
						labelWidths[i] + 1, lineHeight + 1));
			}
		}
		int titleY = (int) Math.ceil(WheelExtraRowRules.OUTER_RADIUS * highlightScale) + (labels ? lineHeight + 4 : 3);
		boxes.add(new Box(-titleWidth / 2, titleY, titleWidth + 1, lineHeight + 1));
		return boxes;
	}

	/** Pure PowerHudControlsElement.barBounds computation at default HUD position (4, 44). */
	private static List<Box> buildSkillBar(int[] bindSlotCounts, int hotbarSlots, int extraRowSlots) {
		return buildSkillBar(BAR_Y, bindSlotCounts, hotbarSlots, extraRowSlots);
	}

	private static List<Box> buildSkillBar(int top, int[] bindSlotCounts, int hotbarSlots, int extraRowSlots) {
		List<Box> rows = new ArrayList<>();
		int y = 0;
		for (int slots : bindSlotCounts) {
			rows.add(new Box(BAR_X, top + y, BIND_KEY_WIDTH + slots * SLOT_SIZE + 2, SLOT_SIZE + 2));
			y += SLOT_SIZE + 2;
		}
		y += SECTION_GAP;
		int hotbarHeight = SLOT_SIZE + 2 + LINE_HEIGHT + 2;
		rows.add(new Box(BAR_X, top + y, HOTBAR_KEY_WIDTH + hotbarSlots * SLOT_SIZE + 4, hotbarHeight));
		y += hotbarHeight;
		if (extraRowSlots > 0) {
			y += SECTION_GAP;
			rows.add(new Box(BAR_X, top + y, HOTBAR_KEY_WIDTH + extraRowSlots * SLOT_SIZE + 4, hotbarHeight));
		}
		return rows;
	}

	private static Box union(List<Box> boxes) {
		int minX = Integer.MAX_VALUE;
		int minY = Integer.MAX_VALUE;
		int maxX = Integer.MIN_VALUE;
		int maxY = Integer.MIN_VALUE;
		for (Box b : boxes) {
			minX = Math.min(minX, b.x());
			minY = Math.min(minY, b.y());
			maxX = Math.max(maxX, b.x() + b.width());
			maxY = Math.max(maxY, b.y() + b.height());
		}
		return new Box(minX, minY, maxX - minX, maxY - minY);
	}

	private static boolean circleOverlapsAny(int cx, int cy, double radius, List<Box> boxes) {
		for (Box b : boxes) {
			if (circleOverlapsBox(cx, cy, radius, b)) {
				return true;
			}
		}
		return false;
	}

	private static boolean circleOverlapsBox(int cx, int cy, double radius, Box box) {
		double dx = Math.max(Math.max(box.x() - cx, 0), cx - (box.x() + box.width()));
		double dy = Math.max(Math.max(box.y() - cy, 0), cy - (box.y() + box.height()));
		return dx * dx + dy * dy < radius * radius;
	}

	private static boolean overlapsAny(Box target, List<Box> boxes) {
		for (Box b : boxes) {
			if (boxesOverlap(target, b)) {
				return true;
			}
		}
		return false;
	}

	private static boolean boxesOverlap(Box a, Box b) {
		return a.x() < b.x() + b.width() && b.x() < a.x() + a.width()
				&& a.y() < b.y() + b.height() && b.y() < a.y() + a.height();
	}

	private static String fmt(Box b) {
		return "[" + b.x() + "," + b.y() + ".." + (b.x() + b.width()) + "," + (b.y() + b.height()) + "]";
	}
}
