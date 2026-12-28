package rotp.core.powersystem.standpower.client_screens;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * The Stand info page's Eject Stand Disc: shown only for the player's own Stand while the server allows it, in the same
 * place in both looks, clear of the stats, the model and the description, and pressed it asks before anything is sent:
 * the classic look through the vanilla confirm screen, the paper look through the paper card.
 */
public final class StandEjectButtonSmokeTest {
	private static final Path SCREEN = Path.of("src/main/java/rotp/core/powersystem/standpower/client_screens/StandInfoScreen.java");
	// the page (IJojoMenuScreen): 230 x 227; the stats end at 63, the description starts at 160, the model drawn at the left
	// reaches about 78 (its figures at + 45 and + 60)
	private static final int PAGE_WIDTH = 230;
	private static final int STATS_BOTTOM = 63;
	private static final int DESCRIPTION_TOP = 160;
	private static final int MODEL_RIGHT = 80;
	private static int checks;

	private StandEjectButtonSmokeTest() {}

	public static void main(String[] args) throws IOException {
		whenItShows();
		whereItIs();
		bothLooksAskFirst();
		System.out.println("Stand eject button smoke test passed (" + checks + " checks)");
	}

	private static void whenItShows() {
		for (boolean allowed : new boolean[] { false, true }) {
			for (boolean hasStand : new boolean[] { false, true }) {
				for (boolean own : new boolean[] { false, true }) {
					boolean shown = StandEjectButton.shown(allowed, hasStand, own);
					check(shown == (allowed && hasStand && own), "shown(allowed " + allowed + ", Stand " + hasStand + ", own "
							+ own + ") is " + shown);
				}
			}
		}
	}

	private static void whereItIs() {
		for (int[] window : new int[][] { { 0, 0 }, { 37, 11 }, { 245, 140 } }) {
			int x = window[0];
			int y = window[1];
			for (int label : new int[] { 0, 30, 54, 85, 97, 200 }) {
				int[] at = StandEjectButton.bounds(x, y, label);
				String where = "label " + label + " on a page at " + x + "," + y + ": " + at[0] + "," + at[1] + " " + at[2] + "x" + at[3];
				check(at[2] >= StandEjectButton.MIN_WIDTH && at[2] <= 98 && (label + 12 > 98 || at[2] >= label + 12),
						"the button is not wide enough for its label, or wider than the free part: " + where);
				check(at[3] == StandEjectButton.HEIGHT, "the button is not a control's height: " + where);
				check(at[0] + at[2] == x + 224 && at[0] >= x + MODEL_RIGHT && at[0] + at[2] <= x + PAGE_WIDTH,
						"the button is not at the right, clear of the model: " + where);
				check(at[1] > y + STATS_BOTTOM && at[1] + at[3] <= y + DESCRIPTION_TOP,
						"the button is not between the stats and the description: " + where);
				check(at[1] >= y + 67 + StandEjectButton.blocksHeight(true),
						"the button lies under the add-ons' blocks: " + where);
			}
		}
		check(StandEjectButton.blocksHeight(false) == 90, "without the button the blocks keep their whole area");
	}

	private static void bothLooksAskFirst() throws IOException {
		String source = Files.readString(SCREEN);
		check(source.contains("JojoModConfig.getCommonConfigInstance(true).playersCanEjectStandDisc.get()")
						&& source.contains("standData.getUser() == minecraft.player"),
				"the button does not follow the server's setting and the player's own Stand");
		check(source.contains("ejectButton.visible = ejectShown();") && source.contains("ejectButton.render(")
						&& source.contains("StandEjectButton.blocksHeight(ejectButton.visible)")
						&& source.contains("|| ejectButton.visible), y, 35)"),
				"the page does not show, draw and make room for the button");
		int looks = source.indexOf("ClassicLook.on()\n\t\t\t\t? Button.builder(ejectLabel, button -> askEject())");
		check(looks >= 0 && source.indexOf(": new PaperKit.Action(at[0], at[1], at[2], at[3], ejectLabel, this::askEject)", looks) > looks,
				"the classic look does not get the vanilla button and the paper look the paper one, both asking");
		int ask = source.indexOf("private void askEject()");
		int question = source.indexOf("ResetConfirmation.ask(", ask);
		int classic = source.indexOf("new ResetConfirmScreen(this, title, question, yes, answer)", ask);
		int paper = source.indexOf("new PaperConfirmScreen(this, title, question, yes, answer)", ask);
		int yes = source.indexOf("() -> {", ask);
		int send = source.indexOf("PacketDistributor.sendToServer(new ClStandEjectPacket(standId));");
		check(ask >= 0 && question > ask && classic > question && paper > question && yes > Math.max(classic, paper) && send > yes,
				"the press does not ask, in the look's own dialog, before it sends");
		check(source.indexOf("new ClStandEjectPacket(") == source.indexOf("new ClStandEjectPacket(", send)
						&& source.indexOf("new ClStandEjectPacket(", send + "PacketDistributor.sendToServer(new".length()) < 0,
				"the request is sent from somewhere else too");
		for (String key : new String[] { "\"title\"", "\"confirm\"", "\"confirm_button\"", "\"button\"" }) {
			check(source.contains("StandEjectButton.TEXT + " + key), "the page lacks the text " + key);
		}
	}

	private static void check(boolean condition, String message) {
		checks++;
		if (!condition) {
			throw new AssertionError(message);
		}
	}
}
