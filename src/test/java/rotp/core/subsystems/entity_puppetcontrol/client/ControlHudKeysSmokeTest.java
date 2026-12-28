package rotp.core.subsystems.entity_puppetcontrol.client;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Client edges with no game to run them in: the controlled Stand's speed bar at Auto GUI scale, the witch's mode key and
 * potion mode when her bar is not drawn, and a mouse button bound on the classic Stand toggles screen.
 */
public final class ControlHudKeysSmokeTest {
	private ControlHudKeysSmokeTest() {}

	public static void run() {
		String stand = compact(read("subsystems/entity_puppetcontrol/client/stand/ClientStandController.java"));
		// GUI scale option 0 is Auto, the default: 1 / (16 * 0) made a partly filled bar infinitely tall
		check(stand.contains("Math.min(speed,1f-1f/(16*(float)mc.getWindow().getGuiScale()))")
				&& !stand.contains("guiScale().get()"), "the speed bar divides by the GUI scale option, which is 0 at Auto");

		String mob = compact(read("subsystems/entity_puppetcontrol/client/mob/ClientMobController.java"));
		check(body(mob, "privatestaticComponentmodeKeyName(").contains(
				"returnkey!=null&&!key.equals(InputConstants.UNKNOWN)?key.getDisplayName():null;"),
				"the witch's mode key is named while it is unbound");
		check(body(mob, "publicstaticvoidrenderPreview(").contains(
				"ComponentkeyName=modeKeyName(mc);if(keyName!=null){renderModeKey(guiGraphics,mc,keyName);}"),
				"the layout editor's witch bar names an unbound mode key, which the bar itself leaves out");
		check(body(mob, "publicvoidrenderHotbarText(").contains("ComponentkeyName=modeKeyName(mc);if(keyName!=null){"),
				"the witch's bar does not name its mode key as the layout editor does");
		String setup = body(mob, "publicvoidsetInitialHotbarSlot(");
		int mode = setup.indexOf("witchPotionMode=heldItem.is(Items.POTION)?WitchPotionMode.DRINK:WitchPotionMode.SPLASH;");
		check(mode >= 0 && mode < setup.indexOf("if(!heldItem.isEmpty())") && !setup.contains("witchPotionMode=null"),
				"a witch holding no potion has no potion mode until her bar is drawn");
		for (String drawing : new String[] { "publicvoidrenderHotbar(", "publicvoidrenderHotbarText(" }) {
			String draw = body(mob, drawing);
			check(!draw.contains("setPotionMode(") && !draw.contains("setSelectedSlot("),
					"drawing the witch's bar changes her potion mode or slot: " + drawing);
		}

		String keys = compact(read("client/ui/KeybindsEditingUI.java"));
		String click = body(keys, "publicbooleanmouseClicked(intbutton)");
		check(click.startsWith("{if(selectedKey==null){returnfalse;}setKey(selectedKey,InputConstants.Type.MOUSE.getOrCreate(button));")
				&& click.contains("selectedKey=null;") && click.contains("refresh();returntrue;"),
				"a mouse button pressed on a selected classic key button does not bind it");
		String screen = compact(read("powersystem/standpower/client_screens/StandTogglesScreen.java"));
		String screenClick = body(screen, "publicbooleanmouseClicked(doublemouseX,doublemouseY,intbutton)");
		int bind = screenClick.indexOf("if(classic&&keybinds.mouseClicked(button)){returntrue;}");
		check(bind >= 0 && bind < screenClick.indexOf("clickTab("),
				"the classic toggles screen does not give a click to its selected key button first");
	}

	private static String body(String source, String signature) {
		int at = source.indexOf(signature);
		check(at >= 0, "missing " + signature);
		int open = source.indexOf('{', at);
		int depth = 0;
		for (int index = open; index < source.length(); index++) {
			char c = source.charAt(index);
			if (c == '{') {
				depth++;
			}
			else if (c == '}' && --depth == 0) {
				return source.substring(open, index + 1);
			}
		}
		throw new AssertionError("unterminated " + signature);
	}

	private static String compact(String source) {
		return source.replaceAll("\\s+", "");
	}

	private static String read(String path) {
		Path file = Path.of(System.getProperty("user.dir")).resolve("src/main/java/rotp/core").resolve(path);
		try {
			return Files.readString(file);
		}
		catch (IOException error) {
			throw new AssertionError("failed to read " + file, error);
		}
	}

	private static void check(boolean condition, String message) {
		if (!condition) {
			throw new AssertionError(message);
		}
	}
}
