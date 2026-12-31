package rotp.core.client.ui;

import java.io.IOException;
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
import rotp.core.client.input.controlscheme.WheelPlacementRules.Placement;
import rotp.core.client.input.controlscheme.WheelPlacementRules.Target;

/**
 * The ability selection wheel and the HUD skill bar, without a game client. The bar is not drawn while any wheel is open, in
 * either look and at any size, so the classic wheel stands over the crosshair and leaves it only where the screen is too small:
 * checked on small, normal and 4K windows at GUI scales 1..6. Also what a pointer that did not move picks from a wheel placed
 * anew. The R775 wheel's places are WheelFramesSmokeTest's.
 */
public final class WheelSkillBarLayoutSmokeTest {
	private static final int LINE_HEIGHT = 9;
	private static final double EXTRA_ROW_HIGHLIGHT_SCALE = 1.05;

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

	private static final List<String> FAILURES = new ArrayList<>();
	private static int checks;

	private WheelSkillBarLayoutSmokeTest() {}

	/** A classic wheel: the width of each sector's number, -1 for none, and the same for the slots of an add-on's row. */
	private record Wheel(String name, int[] labelWidths, int[] rowLabelWidths, int rowTitleWidth) {
		List<Box> ring() {
			return WheelPlacementRules.ring(labelWidths.length, labelWidths, LINE_HEIGHT, true);
		}

		List<Box> row() {
			return rowLabelWidths.length == 0 ? List.of()
					: WheelPlacementRules.extraRow(rowLabelWidths.length, rowLabelWidths, rowTitleWidth, LINE_HEIGHT, EXTRA_ROW_HIGHLIGHT_SCALE);
		}

		Placement placed(int guiWidth, int guiHeight) {
			return WheelPlacementRules.place(guiWidth, guiHeight, ring(), row());
		}

		/** What it draws, where AbilitySelectionWheel draws it, but its disc. */
		List<Box> drawn(Placement at) {
			List<Box> boxes = new ArrayList<>();
			int x = at.centreX();
			int y = at.centreY();
			float scale = at.scale();
			for (int i = 0; i < labelWidths.length; i++) {
				boxes.add(WheelPlacementRules.sectorIconBox(x, y, scale, i, labelWidths.length, true));
				if (labelWidths[i] >= 0) {
					boxes.add(WheelPlacementRules.sectorLabelBox(x, y, scale, i, labelWidths.length, labelWidths[i], LINE_HEIGHT, true));
				}
			}
			int slots = rowLabelWidths.length;
			if (slots == 0) {
				return boxes;
			}
			boxes.addAll(WheelPlacementRules.extraArcBoxes(x, y, scale, slots, EXTRA_ROW_HIGHLIGHT_SCALE));
			boolean labels = false;
			for (int i = 0; i < slots; i++) {
				int[] icon = WheelPlacementRules.extraSlotPos(x, y, scale, i, slots, WheelExtraRowRules.ICON_RADIUS);
				boxes.add(WheelPlacementRules.scaledAnchorBox(icon[0], icon[1], -8, -8, 16, 16, scale));
				if (rowLabelWidths[i] >= 0) {
					labels = true;
					int[] label = WheelPlacementRules.extraSlotPos(x, y, scale, i, slots, WheelPlacementRules.EXTRA_LABEL_RADIUS);
					boxes.add(WheelPlacementRules.scaledAnchorBox(label[0], label[1], -rowLabelWidths[i] / 2, -LINE_HEIGHT / 2,
							rowLabelWidths[i] + 1, LINE_HEIGHT + 1, scale));
				}
			}
			int titleY = WheelPlacementRules.extraTitleY(y, scale, labels, LINE_HEIGHT, EXTRA_ROW_HIGHLIGHT_SCALE);
			boxes.add(WheelPlacementRules.scaledAnchorBox(x, titleY, -rowTitleWidth / 2, 0, rowTitleWidth + 1, LINE_HEIGHT + 1, scale));
			return boxes;
		}
	}

	/** Gold Experience Requiem's eleven skills, ten with a number key. */
	private static final Wheel ELEVEN = new Wheel("eleven skills", new int[] { 5, 5, 5, 5, 5, 5, 5, 5, 5, 5, -1 }, new int[0], 0);
	/** The World Over Heaven's ten with the row of its form, whose slots have no number key left. */
	private static final Wheel WITH_ROW = new Wheel("ten and a row of two", new int[] { 5, 5, 5, 5, 5, 5, 5, 5, 5, 5 }, new int[] { -1, -1 }, 68);
	private static final Wheel EIGHT = new Wheel("eight skills", new int[] { 5, 5, 5, 5, 5, 5, 5, 5 }, new int[0], 0);

	public static void main(String[] args) throws IOException {
		for (int[] window : WINDOW_SIZES) {
			for (int requestedScale = 1; requestedScale <= 6; requestedScale++) {
				int guiScale = calculateGuiScale(window[0], window[1], requestedScale);
				for (Wheel wheel : List.of(ELEVEN, WITH_ROW, EIGHT)) {
					standsOverTheCrosshair(wheel, ceilDiv(window[0], guiScale), ceilDiv(window[1], guiScale));
				}
			}
		}
		aStillPointerKeepsTheShownSelection();
		theCursorGoesToAWheelOffTheMiddleOnceItOpens();
		noWheelLetsTheBarBeDrawn();
		theWheelDrawsAndPicksByTheRules();
		System.out.println("Wheel and skill bar layout smoke test: " + checks + " checks, " + FAILURES.size() + " failures");
		System.out.flush();
		if (!FAILURES.isEmpty()) {
			throw new IllegalStateException("WheelSkillBarLayoutSmokeTest failed\n" + String.join("\n", FAILURES));
		}
	}

	private static void expect(boolean ok, String failure) {
		checks++;
		if (!ok) {
			FAILURES.add(failure);
			System.out.println("[FAIL] " + failure);
		}
	}

	/** Full size over the crosshair where the screen holds that; else moved no further than its edge; smaller only where no place holds it. */
	private static void standsOverTheCrosshair(Wheel wheel, int width, int height) {
		Placement at = wheel.placed(width, height);
		String what = String.format(Locale.ROOT, "%s on %d x %d: %s", wheel.name(), width, height, at);
		List<Box> drawn = new ArrayList<>(wheel.drawn(at));
		int disc = (int) Math.ceil(WheelPlacementRules.DISC_RADIUS * (double) at.scale());
		drawn.add(new Box(at.centreX() - disc, at.centreY() - disc, 2 * disc, 2 * disc));
		for (Box box : drawn) {
			expect(box.x() >= 0 && box.y() >= 0 && box.right() <= width && box.bottom() <= height, what + " draws off the screen: " + box);
		}

		int[] full = extent(wheel);
		boolean holdsFullSize = full[2] - full[0] <= width && full[3] - full[1] <= height;
		expect(holdsFullSize == (at.scale() == 1.0F) && at.scale() > 0 && at.scale() <= 1, what + " has its full size where the screen holds it");
		if (holdsFullSize) {
			expect(at.centreX() == nearest(width / 2, -full[0], width - full[2]) && at.centreY() == nearest(height / 2, -full[1], height - full[3]),
					what + " stands over the crosshair, or as near to it as the screen lets it");
		}
		else {
			Box bounds = at.bounds();
			int air = 2 * WheelPlacementRules.MARGIN + 4;
			expect(bounds.width() >= width - air || bounds.height() >= height - air, what + " is smaller than it has to be: " + bounds);
		}
	}

	/** Its disc and all it draws from the centre at full size: left, top, right, bottom. */
	private static int[] extent(Wheel wheel) {
		int disc = WheelPlacementRules.DISC_RADIUS;
		int[] extent = { -disc, -disc, disc, disc };
		List<Box> boxes = new ArrayList<>(wheel.ring());
		boxes.addAll(wheel.row());
		for (Box box : boxes) {
			extent[0] = Math.min(extent[0], box.x());
			extent[1] = Math.min(extent[1], box.y());
			extent[2] = Math.max(extent[2], box.right());
			extent[3] = Math.max(extent[3], box.bottom());
		}
		return extent;
	}

	private static int nearest(int to, int least, int most) {
		return Math.max(least, Math.min(most, to));
	}

	/** The window grows smaller under a pointer that rests on the wheel's own ring until it lies on the add-on's row. */
	private static void aStillPointerKeepsTheShownSelection() {
		Placement before = WITH_ROW.placed(427, 240);
		Placement after = WITH_ROW.placed(384, 240);
		int[] pointer = null;
		for (int y = 0; y < 240 && pointer == null; y++) {
			for (int x = 0; x < 384 && pointer == null; x++) {
				if (rowSlotAt(x, y, before) == -1 && rowSlotAt(x, y, after) == 0) {
					pointer = new int[] { x, y };
				}
			}
		}
		expect(pointer != null, "no pointer passes from the ring to the row when the window goes from 427 to 384 wide: the check proves nothing");
		boolean[] selectable = new boolean[10];
		Arrays.fill(selectable, true);
		expect(WheelPlacementRules.resolveTarget(true, 6, selectable, 2, false, 0, 0, 5).equals(new Target(6, -1)),
				"a click with a still pointer takes the slot shown and not the row's under the pointer");
		expect(WheelPlacementRules.resolveTarget(true, 6, selectable, 2, true, 1, 0, 5).equals(new Target(-1, 1)),
				"a click with a still pointer takes the row's slot while the row has the focus");
		expect(WheelPlacementRules.resolveTarget(false, 6, selectable, 2, false, 0, 0, 5).equals(new Target(-1, 0)),
				"once the pointer moves it picks what it is on");
		selectable[6] = false;
		expect(WheelPlacementRules.resolveTarget(true, 6, selectable, 2, false, 0, 0, 5).equals(new Target(-1, -1)),
				"a shown slot that cannot be selected is not taken");
	}

	private static int rowSlotAt(int x, int y, Placement at) {
		return WheelExtraRowRules.slotAt((x - at.centreX()) / (double) at.scale(), (y - at.centreY()) / (double) at.scale(), 2);
	}

	private static void theCursorGoesToAWheelOffTheMiddleOnceItOpens() {
		Placement middle = ELEVEN.placed(640, 360);
		Placement off = WITH_ROW.placed(480, 270);
		expect(middle.centreX() == 320 && middle.centreY() == 180 && off.centreY() < 135, "the wheels are where this check wants them: " + middle + ", " + off);
		expect(!WheelPlacementRules.shouldMoveCursorToCentre(true, middle, 640, 360), "over the crosshair the cursor is there already");
		expect(WheelPlacementRules.shouldMoveCursorToCentre(true, off, 480, 270), "a wheel that opens off the middle has the cursor in its centre");
		expect(!WheelPlacementRules.shouldMoveCursorToCentre(false, off, 480, 270), "a resize does not take the cursor from the player");
	}

	/** Every wheel screen, the add-ons' too, hides the bar by the interface's own rule; the lifeform window says no. */
	private static void noWheelLetsTheBarBeDrawn() throws IOException {
		expect(new ScreenLetsUseWASD() {}.hidesSkillBar(), "a wheel screen that says nothing about the bar hides it");
		try {
			expect(AbilitySelectionWheel.class.getMethod("hidesSkillBar").getDeclaringClass() == ScreenLetsUseWASD.class,
					"the ability wheel has a rule of its own for the bar");
		}
		catch (NoSuchMethodException e) {
			expect(false, "the ability wheel is no screen that can hide the bar: " + e);
		}
		expect(source("screen_jojomenu/GoldExperienceChooseLifeformScreen.java").contains("@OverridepublicbooleanhidesSkillBar(){returnfalse;}"),
				"the lifeform window, which is no wheel, hides the bar");
		expect(source("ScreenLetsUseWASD.java").contains("returnscreeninstanceofScreenLetsUseWASDoverHud&&overHud.hidesSkillBar();"),
				"ScreenLetsUseWASD.skillBarHiddenBy does not ask the open screen");
		String controls = source("hud_power/PowerHudControlsElement.java");
		expect(controls.contains("if(!ScreenLetsUseWASD.skillBarHiddenBy(mc.screen)&&!SkillBarHiding.isHidden()){this.renderControls(")
						&& controls.contains("drawnBox=drawnBox(font.lineHeight);}if(!shown.hudOpen()){"),
				"PowerHudControlsElement.renderElement draws the bar under a wheel or while the player hides it, or drops more than the drawing");
	}

	private static void theWheelDrawsAndPicksByTheRules() throws IOException {
		String wheel = source("AbilitySelectionWheel.java");
		expect(wheel.contains("WheelPlacementRules.sectorPos(centreX,centreY,wheelScale,") && wheel.contains("WheelPlacementRules.scaledSize(256,wheelScale)")
						&& wheel.contains("WheelPlacementRules.extraSlotPos(centreX,centreY,wheelScale,"),
				"the wheel draws its ring, its icons and the row by the places checked here");
		expect(wheel.contains("mouseIgnorePos=newint[]{mouseX,mouseY};") && wheel.split("WheelPlacementRules\\.resolveTarget\\(", -1).length == 3,
				"the wheel holds the selection when it is placed anew, and render and click ask the same rule");
		expect(wheel.contains("placeCentre(firstOpen);") && wheel.contains("WheelPlacementRules.shouldMoveCursorToCentre(firstOpen,"),
				"the wheel asks the rule for the cursor");
	}

	private static String source(String file) throws IOException {
		return Files.readString(Path.of("src/main/java/rotp/core/client/ui").resolve(file), StandardCharsets.UTF_8).replaceAll("\\s+", "");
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
}
