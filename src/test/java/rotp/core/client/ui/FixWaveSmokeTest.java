package rotp.core.client.ui;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import rotp.core.client.input.controlscheme.WheelPlacementRules;
import rotp.core.client.input.controlscheme.WheelPlacementRules.Box;
import rotp.core.client.ui.hud_power.HudTooltipRules;
import rotp.core.client.ui.hud_power.HudTooltipRules.Rect;
import rotp.core.client.ui.screen.follower.RowHoverClock;

/**
 * Checks the ability wheel, HUD warning tooltip, and both roster tooltips without launching the game.
 * An optional worktree path supplies the sources for the wiring checks.
 */
public final class FixWaveSmokeTest {
	private FixWaveSmokeTest() {}

	public static void main(String[] args) {
		if (args.length > 1) {
			throw new IllegalArgumentException("Usage: FixWaveSmokeTest [worktree]");
		}
		Path sourceRoot = Path.of(args.length == 0 ? "." : args[0]).resolve("src/main/java/rotp/core");
		List<String> failures = new ArrayList<>();
		verify(failures, "7fe87e3ff5e25b2514ba5494 ability wheel", () -> {
			verifyWheelOverTheCrosshair();
			verifyWheelWiring(sourceRoot);
		});
		verify(failures, "e8b4cbfe350309ffae438210 HUD tooltip", () -> {
			verifyTooltipOffWarnings();
			verifyTooltipWiring(sourceRoot);
		});
		verify(failures, "1c27df5b27e50e0696beec94 follower roster", () -> {
			verifyRowHoverAfterClick();
			verifyRowHoverWiring(sourceRoot);
		});
		verify(failures, "54b3b9b13562b1a3114b884f Gold Experience lifeforms", () -> {
			verifyLifeformHoverAcrossRebuilds();
			verifyLifeformHoverWiring(sourceRoot);
		});
		if (!failures.isEmpty()) {
			throw new IllegalStateException("FixWaveSmokeTest failed\n" + String.join("\n", failures));
		}
		System.out.println("Fix wave smoke test passed");
	}

	private static void verify(List<String> failures, String name, Runnable check) {
		try {
			check.run();
		}
		catch (IllegalStateException e) {
			failures.add(name + ": " + e.getMessage());
		}
	}

	// KEY-7-V: GER's eleven sectors, ten with a key label, on 480x270, where its long bar reached under the ring. The wheel stepped
	// off the bar then; now the bar is away while the wheel is open (WheelSkillBarLayoutSmokeTest) and the wheel over the crosshair
	private static void verifyWheelOverTheCrosshair() {
		List<Box> ring = gerRing();
		WheelPlacementRules.Placement middle = WheelPlacementRules.place(480, 270, ring, List.of());
		require(middle.centreX() == 240 && middle.centreY() == 135 && middle.scale() == 1.0F, "the wheel is not over the crosshair: " + middle);
		WheelPlacementRules.Placement odd = WheelPlacementRules.place(427, 241, ring, List.of());
		require(odd.centreX() == 213 && odd.centreY() == 120, "the middle of an odd screen is not width/2, height/2: " + odd);
		// a screen too low for it: smaller, whole on the screen
		WheelPlacementRules.Placement cramped = WheelPlacementRules.place(320, 180, ring, List.of());
		Box bounds = cramped.bounds();
		require(cramped.scale() < 1.0F && bounds.x() >= 0 && bounds.y() >= 0 && bounds.right() <= 320 && bounds.bottom() <= 180,
				"the wheel on 320x180 did not shrink onto the screen: " + cramped);
		// a click while mouseIgnorePos holds after re-layout commits the kept shown selection instead of sampling under the still pointer
		boolean[] tenSelectable = { true, true, true, true, true, true, true, true, true, true };
		WheelPlacementRules.Target stillClick = WheelPlacementRules.resolveTarget(true, 6, tenSelectable, 2, false, 0, 0, 5);
		require(stillClick.slotIndex() == 6 && stillClick.extraSlot() == -1, "still-pointer click switched off the kept main slot: " + stillClick);
		// the pointer's direction is read from the same centre: a sector point at the new centre is its own sector's
		double[] third = WheelPlacementRules.sectorOffset(2, 11, 50, true);
		double angle = Math.atan2(third[0], -third[1]);
		double fromUp = (2 * Math.PI - (angle < 0 ? angle + 2 * Math.PI : angle)) % (2 * Math.PI);
		require((int) Math.floor(11 * fromUp / (2 * Math.PI)) == 2, "a sector's own point reads as another sector");
	}

	private static List<Box> gerRing() {
		int[] widths = new int[11];
		for (int i = 0; i < widths.length; i++) {
			widths[i] = i < 10 ? 5 : -1;
		}
		return new ArrayList<>(WheelPlacementRules.ring(11, widths, 9, true));
	}

	private static void verifyWheelWiring(Path sourceRoot) {
		String wheel = compact(source(sourceRoot, "client/ui/AbilitySelectionWheel.java"));
		require(wheel.contains("WheelPlacementRules.place(this.width,this.height,ring,extra)"), "the wheel does not place its centre");
		require(wheel.contains("intxCenter=centreX;intyCenter=centreY;") && wheel.contains("mouseX-centreX,mouseY-centreY"),
				"the pointer's sector and the row's arc are not read from the wheel's centre");
		require(wheel.contains("pose.translate(centreX,centreY,0);") && wheel.contains("floatx=(this.width-width)/2f+centreX-this.width/2;"),
				"the ring is not drawn at the wheel's centre");
		require(wheel.contains("ClientCursorUtil.moveCursor(minecraft,centreX/(double)window.getGuiScaledWidth()"),
				"the cursor does not go to the new centre when the wheel opens");
		require(!wheel.contains("this.width/2,this.height/2,0"), "the wheel still translates about the screen's middle");
	}

	// PF-2-V: slot 2 at (40,122) 22x22 on a 426x240 screen; its tooltip, 170 wide by 34, would lie on the warning drawn
	// at (4,155) as wide as its text
	private static void verifyTooltipOffWarnings() {
		Rect slot = new Rect(40, 122, 22, 22);
		Rect warning = new Rect(4, 153, 18 + 191, 16);
		int[] vanilla = HudTooltipRules.below(426, 240, slot, 170, 34);
		require(vanilla[0] == 43 && vanilla[1] == 148, "setup: vanilla's place is not below the slot: " + vanilla[0] + "," + vanilla[1]);
		Rect vanillaFrame = new Rect(vanilla[0] - 4, vanilla[1] - 4, 178, 42);
		require(vanillaFrame.x() < warning.x() + warning.width() && warning.y() < vanillaFrame.y() + vanillaFrame.height()
				&& vanillaFrame.y() < warning.y() + warning.height(), "setup: vanilla's place is clear of the warning");
		int[] placed = HudTooltipRules.place(426, 240, slot, 170, 34, List.of(warning));
		Rect frame = new Rect(placed[0] - 4, placed[1] - 4, 178, 42);
		boolean overlaps = frame.x() < warning.x() + warning.width() && warning.x() < frame.x() + frame.width()
				&& frame.y() < warning.y() + warning.height() && warning.y() < frame.y() + frame.height();
		require(!overlaps, "the tooltip still lies on the warning: " + placed[0] + "," + placed[1]);
		require(frame.x() >= 0 && frame.y() >= 0 && frame.x() + frame.width() <= 426 && frame.y() + frame.height() <= 240,
				"the tooltip left the screen");
		int[] free = HudTooltipRules.place(426, 240, slot, 170, 34, List.of());
		require(free[0] == vanilla[0] && free[1] == vanilla[1], "with no warning the tooltip left vanilla's place");
		int[] elsewhere = HudTooltipRules.place(426, 240, slot, 170, 34, List.of(new Rect(300, 200, 100, 20)));
		require(elsewhere[0] == vanilla[0] && elsewhere[1] == vanilla[1], "a warning far off moved the tooltip");
		int[] flipped = HudTooltipRules.below(426, 240, new Rect(40, 215, 22, 22), 170, 34);
		require(flipped[1] == 215 - 34 - 4, "vanilla's flip above the slot at the screen's foot changed");
	}

	private static void verifyTooltipWiring(Path sourceRoot) {
		String hud = compact(source(sourceRoot, "client/ui/hud_power/PowerHudControlsElement.java"));
		require(hud.split("offTheWarnings\\(rectangle\\),true\\)", -1).length == 3, "a skill or row slot tooltip does not keep off the warnings");
		require(!hud.contains("BelowOrAboveWidgetTooltipPositioner"), "a slot tooltip still uses the plain positioner");
		require(hud.contains("avoid=warningBounds()") && hud.contains("HudTooltipRules.place(screenWidth,screenHeight,at,width,height,avoid)"),
				"the tooltip positioner does not use the current warning bounds");
	}

	// FUI-8: the click, the list rebuilt under the pointer, the server's next answer: the same follower, new rows
	private static void verifyRowHoverAfterClick() {
		UUID a = new UUID(1, 1);
		UUID b = new UUID(1, 2);
		RowHoverClock clock = new RowHoverClock();
		require(!clock.due(a, 0L, 350L) && !clock.due(a, 349L, 350L) && clock.due(a, 350L, 350L), "a row's tooltip is not due after 350 ms");
		clock.clicked(a);
		require(!clock.due(a, 400L, 350L), "the tooltip showed at once after the click");
		UUID rebuilt = new UUID(1, 1);
		require(!clock.due(rebuilt, 800L, 350L) && !clock.due(rebuilt, 100_000L, 350L),
				"the tooltip came back on the clicked follower after the list was rebuilt");
		require(!clock.due(b, 100_001L, 350L) && !clock.due(b, 100_350L - 1, 350L) && clock.due(b, 100_351L, 350L),
				"another follower's tooltip did not start its own count");
		require(!clock.due(null, 100_400L, 350L), "a tooltip showed with the pointer off the rows");
		require(!clock.due(a, 100_500L, 350L) && clock.due(a, 100_850L, 350L), "the pointer returning to the follower did not count again");
		clock.clicked(null);
		require(!clock.due(null, 1L, 350L), "a click on no row showed a tooltip");
	}

	private static void verifyRowHoverWiring(Path sourceRoot) {
		String screen = compact(source(sourceRoot, "client/ui/screen/follower/FollowerRosterScreen.java"));
		require(screen.contains("UUIDclickedFollower=hoveredFollower(mouseX,mouseY);if(super.mouseClicked(mouseX,mouseY,button)){")
				&& screen.contains("rowHover.clicked(clickedFollower);"), "the click does not take the follower before it rebuilds the list");
		require(screen.contains("hovered=list!=null?list.entryAt(mouseX,mouseY):null;returnhovered!=null?hovered.followerId():null;"),
				"the click does not look up the follower at its coordinates");
		require(screen.contains("rowHover.due(hovered!=null?hovered.followerId():null,Util.getMillis(),TOOLTIP_DELAY_MILLIS)"),
				"the row's tooltip does not count by the follower");
		require(!screen.contains("hoverEntry") && !screen.contains("hoverSince"), "the row's count still follows the row's object");
	}

	private static void verifyLifeformHoverAcrossRebuilds() {
		UUID original = new UUID(2, 1);
		UUID rebuilt = new UUID(2, 1);
		UUID other = new UUID(2, 2);
		RowHoverClock clock = new RowHoverClock();
		require(!clock.due(original, 0L, 350L) && !clock.due(rebuilt, 120L, 350L) && !clock.due(rebuilt, 349L, 350L)
				&& clock.due(rebuilt, 350L, 350L), "rebuilding the lifeform row reset the hover delay");
		require(clock.due(original, 351L, 350L), "rebuilding the hovered lifeform row hid a due tooltip");
		clock.clicked(original);
		require(!clock.due(rebuilt, 1_000L, 350L), "the clicked lifeform tooltip reappeared on the rebuilt row");
		require(!clock.due(other, 1_001L, 350L) && !clock.due(other, 1_350L, 350L) && clock.due(other, 1_351L, 350L),
				"a different lifeform under the pointer did not start its own hover delay");
	}

	private static void verifyLifeformHoverWiring(Path sourceRoot) {
		String screen = compact(source(sourceRoot, "impl/stands/goldexperience/client/GoldExperienceLifeformsScreen.java"));
		require(screen.contains("UUIDclickedLifeform=hoveredLifeform(mouseX,mouseY);if(super.mouseClicked(mouseX,mouseY,button)){")
				&& screen.contains("rowHover.clicked(clickedLifeform);"), "the click does not take the lifeform before it rebuilds the list");
		require(screen.contains("hovered=list!=null?list.entryAt(mouseX,mouseY):null;returnhovered!=null?hovered.id():null;"),
				"the click does not look up the lifeform at its coordinates");
		require(screen.contains("rowHover.due(hovered!=null?hovered.id():null,Util.getMillis(),TOOLTIP_DELAY_MILLIS)"),
				"the lifeform tooltip does not count by UUID");
		require(screen.contains("hovered==null&&minecraft.getLastInputType().isKeyboard()&&list.getFocused()!=null"),
				"the focused lifeform lost its keyboard tooltip");
		require(!screen.contains("hoverEntry") && !screen.contains("hoverSince"), "the lifeform tooltip still follows the row's object");
	}

	private static String compact(String text) {
		return text.replaceAll("\\s+", "");
	}

	private static String source(Path sourceRoot, String file) {
		Path path = sourceRoot.resolve(file);
		try {
			return Files.readString(path);
		}
		catch (IOException e) {
			throw new IllegalStateException("cannot read " + path, e);
		}
	}

	private static void require(boolean condition, String message) {
		if (!condition) {
			throw new IllegalStateException(message);
		}
	}
}
