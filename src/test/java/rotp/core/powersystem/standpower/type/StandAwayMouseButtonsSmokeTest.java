package rotp.core.powersystem.standpower.type;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The owner's rulings on a Stand that is not out (R773 pass 4f for the right button, D5 「yes,all」 for the left): both mouse
 * buttons are the player's own until the Stand is out, its arms alone too; a Stand that never comes out keeps them; other
 * powers' moves are not touched. The client wiring and the texts are read from the sources: the client classes do not
 * load here.
 */
public final class StandAwayMouseButtonsSmokeTest {
	private StandAwayMouseButtonsSmokeTest() {}

	public static void main(String[] args) {
		run();
		System.out.println("StandAwayMouseButtonsSmokeTest passed");
	}

	public static void run() {
		for (boolean left : new boolean[] { false, true }) {
			for (boolean right : new boolean[] { false, true }) {
				require(StandAwayMouseButtons.isMouseButton(left, right) == (left || right),
						"the rulings cover the left button " + left + " / the right button " + right + " wrongly");
			}
		}
		for (boolean mouseButton : new boolean[] { false, true }) {
			for (boolean standControls : new boolean[] { false, true }) {
				for (boolean standOut : new boolean[] { false, true }) {
					require(StandAwayMouseButtons.staysVanilla(mouseButton, standControls, standOut)
							== (mouseButton && standControls && !standOut),
							"a press (mouse button " + mouseButton + ", Stand controls " + standControls + ", Stand out "
									+ standOut + ") went the wrong way");
				}
			}
		}
		for (boolean hasStand : new boolean[] { false, true }) {
			for (boolean neverSummons : new boolean[] { false, true }) {
				for (boolean summoned : new boolean[] { false, true }) {
					for (boolean recalling : new boolean[] { false, true }) {
						require(StandAwayMouseButtons.standOut(hasStand, neverSummons, summoned, recalling)
								== (hasStand && (neverSummons || summoned && !recalling)),
								"the Stand counted as out wrongly (Stand " + hasStand + ", never summons " + neverSummons
										+ ", summoned " + summoned + ", recalling " + recalling + ")");
					}
				}
			}
		}
		require(StandAwayMouseButtons.staysVanilla(StandAwayMouseButtons.isMouseButton(true, false), true,
				StandAwayMouseButtons.standOut(true, false, false, false)), "a left click with the Stand recalled is not vanilla");
		require(!StandAwayMouseButtons.staysVanilla(StandAwayMouseButtons.isMouseButton(true, false), true,
				StandAwayMouseButtons.standOut(true, true, false, false)), "a Stand that never comes out lost its left button");

		String input = compact(source("src/main/java/rotp/core/client/input/InputHandler.java"));
		require(input.contains("publicstaticbooleanisMouseButton(@NullableClientKeykey){"
				+ "returnStandAwayMouseButtons.isMouseButton(LMB.equals(key),RMB.equals(key));}"),
				"InputHandler.isMouseButton does not give the rule both buttons");
		require(input.contains("StandAwayMouseButtons.staysVanilla(isMouseButton(key),"
				+ "controlScheme.powerClassCosmetic==PowerClass.STAND,isOwnStandOutForMouseButtons())?null:controlScheme;"),
				"a press's control scheme does not pass the rulings for both buttons");
		require(input.contains("StandAwayMouseButtons.staysVanilla(isMouseButton(ClientKey.fromVanillaKeybind(keyMapping)),"),
				"a Stand key mapping on a mouse button stays active with the Stand away");
		String hud = compact(source("src/main/java/rotp/core/client/ui/hud_power/PowerHudControlsElement.java"));
		require(hud.contains("if(InputHandler.isMouseButton(key)&&controlScheme.powerClassCosmetic==PowerClass.STAND"
				+ "&&!modInput.standTakesMouseButtons()){continue;}"), "the HUD still shows a mouse-button row with the Stand away");

		for (String[] lang : new String[][] { { "en_us", "left" }, { "zh_tw", "左鍵" }, { "zh_cn", "左键" } }) {
			String texts = source("src/main/resources/assets/jojo_ripples/lang/" + lang[0] + ".json");
			for (String key : new String[] { "jojo_ripples.key.stand_mode.desc", "jojo.chat.command.controls.stand" }) {
				require(text(texts, key).contains(lang[1]), lang[0] + " " + key + " says nothing of the left button");
			}
		}
	}

	private static String text(String json, String key) {
		Matcher matcher = Pattern.compile("\"" + Pattern.quote(key) + "\"\\s*:\\s*\"((?:[^\"\\\\]|\\\\.)*)\"").matcher(json);
		require(matcher.find(), "no text " + key);
		return matcher.group(1);
	}

	private static String compact(String text) {
		return text.replaceAll("\\s+", "");
	}

	private static String source(String file) {
		Path path = Path.of(System.getProperty("user.dir")).resolve(file);
		try {
			return Files.readString(path);
		}
		catch (IOException e) {
			throw new IllegalStateException("StandAwayMouseButtonsSmokeTest: cannot read " + path, e);
		}
	}

	private static void require(boolean condition, String message) {
		if (!condition) {
			throw new AssertionError("StandAwayMouseButtonsSmokeTest: " + message);
		}
	}
}
