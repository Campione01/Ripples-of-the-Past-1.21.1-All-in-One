package rotp.core.client.input.controlscheme;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import com.mojang.blaze3d.platform.InputConstants;

/**
 * A hotbar's switch key on a mouse button opened the ability wheel and closed it in the same press: vanilla handed the
 * press on to the wheel, which took it as a click on a sector. The core now ends the press that opened the wheel, in both
 * looks; a click in a wheel already open still picks. Checks the rule and the mouse path. Run by WheelFramesSmokeTest.
 */
public final class WheelPressSmokeTest {
	private static final String HANDLER = "client/input/InputHandler.java";
	private static final String WHEEL = "client/ui/AbilitySelectionWheel.java";
	private static int checks;

	private WheelPressSmokeTest() {}

	public static void main(String[] args) {
		run();
		System.out.println("Wheel press smoke test passed (" + checks + " checks)");
	}

	public static void run() {
		verifyRule();
		verifyMousePath();
		verifyWheelClick();
	}

	private static void verifyRule() {
		require(WheelPressRules.endsOpeningPress(InputConstants.PRESS, false, true), "the press that opened the wheel ends there");
		require(!WheelPressRules.endsOpeningPress(InputConstants.PRESS, true, true), "a click in a wheel already open still reaches it");
		require(!WheelPressRules.endsOpeningPress(InputConstants.PRESS, false, false),
				"a press that opens no wheel goes on to vanilla (attack, use, a screen's click)");
		require(!WheelPressRules.endsOpeningPress(InputConstants.PRESS, true, false), "a press that took the wheel down is not ended here");
		require(!WheelPressRules.endsOpeningPress(InputConstants.RELEASE, false, true)
				&& !WheelPressRules.endsOpeningPress(InputConstants.RELEASE, true, true)
				&& !WheelPressRules.endsOpeningPress(InputConstants.REPEAT, false, true),
				"a release or a repeat is never ended here");
	}

	private static void verifyMousePath() {
		String handler = compact(source(HANDLER));
		String mouse = body(handler, "publicvoidhandleMouseInput(");
		require(mouse.contains("booleanwheelBefore=mc.screeninstanceofAbilitySelectionWheel;"
						+ "handleInputEvent(button,event.getAction(),event.getModifiers(),event);"
						+ "if(WheelPressRules.endsOpeningPress(event.getAction(),wheelBefore,mc.screeninstanceofAbilitySelectionWheel)){"
						+ "event.setCanceled(true);}}"),
				"the mouse press that opened the wheel is cancelled after the core handled it, so vanilla never hands it to the wheel");
		require(mouse.indexOf("rawMouseClicks.rawPress(button)") >= 0
						&& mouse.indexOf("rawMouseClicks.rawPress(button)") < mouse.indexOf("handleInputEvent(button"),
				"the raw press is still noted before the core handles it");
		require(!mouse.contains("UiLook"), "the fix applies in both looks");
		require(count(handler, "mc.setScreen(newAbilitySelectionWheel(") == 1
						&& count(handler, "checkStartHotbarSelection(") == 2
						&& handler.contains("if(heldAbility==null&&clickAbility==null&&mc.screen==null){checkStartHotbarSelection(key,controlScheme);}"),
				"the wheel opens in one place only, on a press made with no screen open: the rule covers every press that opens it");
		require(!body(handler, "publicvoidhandleKeyInput(").contains("WheelPressRules"),
				"a key press is left alone: the wheel takes no pick from a key");
	}

	private static void verifyWheelClick() {
		String wheel = compact(source(WHEEL));
		require(body(wheel, "publicbooleanmouseClicked(").contains("if(pickAbilityAt((int)mouseX,(int)mouseY)){onClose();returntrue;}"),
				"a click on a sector of the open wheel still picks it and closes the wheel");
		require(!wheel.contains("publicbooleankeyPressed("), "the wheel takes no pick from a key press");
	}

	private static int count(String text, String part) {
		int n = 0;
		for (int at = text.indexOf(part); at >= 0; at = text.indexOf(part, at + 1)) {
			n++;
		}
		return n;
	}

	/** The compacted text from {@code start} to the brace that closes the block it opens. */
	private static String body(String compact, String start) {
		int at = compact.indexOf(start);
		require(at >= 0, "found " + start);
		int open = compact.indexOf('{', at);
		int depth = 0;
		for (int i = open; i < compact.length(); i++) {
			char c = compact.charAt(i);
			if (c == '{') {
				depth++;
			}
			else if (c == '}' && --depth == 0) {
				return compact.substring(at, i + 1);
			}
		}
		throw new IllegalStateException("WheelPressSmokeTest: no end to " + start);
	}

	/** The source without its line comments and white space. */
	private static String compact(String text) {
		return text.replaceAll("//[^\n]*", "").replaceAll("\\s+", "");
	}

	private static String source(String file) {
		Path path = Path.of(System.getProperty("user.dir")).resolve("src/main/java/rotp/core").resolve(file);
		try {
			return Files.readString(path);
		}
		catch (IOException e) {
			throw new IllegalStateException("WheelPressSmokeTest: cannot read " + path, e);
		}
	}

	private static void require(boolean condition, String message) {
		if (!condition) {
			throw new IllegalStateException("WheelPressSmokeTest: " + message);
		}
		checks++;
	}
}
