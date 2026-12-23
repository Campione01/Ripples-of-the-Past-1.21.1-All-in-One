package rotp.core.client.ui.hud_layout;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Path;
import java.util.Arrays;

import javax.imageio.ImageIO;

/**
 * The ink constants of CoreHudLayout must be the alpha bounds of the bars' icons: in the classic look the packer keeps the
 * bars apart by the icons' ink, not by the sprites' empty margins. The R775 look's bars have emblems of their own
 * (HudBarsSmokeTest).
 */
public final class HudBarIconInkSmokeTest {
	private static final String HUD = "src/main/resources/assets/jojo_ripples/textures/hud/";
	private static int checks;

	private HudBarIconInkSmokeTest() {}

	public static void main(String[] args) throws IOException {
		verify("stand_stamina.png", CoreHudLayout.INK_STAMINA);
		verify("energy_hamon.png", CoreHudLayout.INK_HAMON);
		verify("energy_vampire.png", CoreHudLayout.INK_VAMPIRE);
		verify("energy_pillarman.png", CoreHudLayout.INK_PILLARMAN);
		// the classic look: the 20 px icon at (bar x - 12, y - 6) over the official 202 x 8 bar, packed by its ink
		for (CoreHudLayout.Energy energy : CoreHudLayout.Energy.values()) {
			HudBox box = CoreHudLayout.energy(energy, true, 640);
			int[] ink = energy.ink();
			check(box.x() == Math.min(77 + ink[0], 89) && box.y() == Math.min(10 + ink[1], 16)
					&& box.right() == 291 && box.bottom() == Math.max(10 + ink[3] + 1, 24), energy + " classic box is the bar and the ink");
			HudBox under = CoreHudLayout.classicEnergy(energy, true);
			check(under.equals(box.moved(0, 12)), energy + " classic box under the stamina bar is 12 lower");
		}
		check(CoreHudLayout.stamina(false, true, 640).equals(HudBox.ofEdges(82, 13, 291, 27)), "classic stamina covers (82,13)-(291,27)");
		check(CoreHudLayout.energy(CoreHudLayout.Energy.HAMON, true, 640).equals(HudBox.ofEdges(82, 15, 291, 25)), "classic Hamon (82,15)-(291,25)");
		check(CoreHudLayout.energy(CoreHudLayout.Energy.VAMPIRE, true, 640).equals(HudBox.ofEdges(82, 13, 291, 27)), "classic vampire (82,13)-(291,27)");
		check(CoreHudLayout.energy(CoreHudLayout.Energy.PILLAR_MAN, true, 640).equals(HudBox.ofEdges(81, 11, 291, 28)),
				"classic Pillar Man (81,11)-(291,28)");
		// the classic mini bar: the icon at half size at (bar x - 6, y - 3), packed by its ink
		int[] ink = CoreHudLayout.INK_STAMINA;
		check(CoreHudLayout.stamina(true, true, 640).equals(HudBox.ofEdges(83 + ink[0] / 2, 13 + ink[1] / 2, 241, 13 + (ink[3] + 2) / 2)),
				"classic mini stamina covers (85,14)-(241,22)");
		System.out.println("HUD bar icon ink smoke test passed (" + checks + " checks).");
	}

	private static void verify(String file, int[] expected) throws IOException {
		BufferedImage image = ImageIO.read(Path.of(HUD, file).toFile());
		check(image != null && image.getWidth() == 20 && image.getHeight() == 20, file + " is a 20 px icon");
		int minX = Integer.MAX_VALUE;
		int minY = Integer.MAX_VALUE;
		int maxX = -1;
		int maxY = -1;
		for (int y = 0; y < image.getHeight(); y++) {
			for (int x = 0; x < image.getWidth(); x++) {
				if ((image.getRGB(x, y) >>> 24) != 0) {
					minX = Math.min(minX, x);
					minY = Math.min(minY, y);
					maxX = Math.max(maxX, x);
					maxY = Math.max(maxY, y);
				}
			}
		}
		int[] found = {minX, minY, maxX, maxY};
		check(Arrays.equals(found, expected), file + " ink is " + Arrays.toString(found) + ", the layout says " + Arrays.toString(expected));
	}

	private static void check(boolean condition, String message) {
		checks++;
		if (!condition) {
			throw new AssertionError(message);
		}
	}
}
