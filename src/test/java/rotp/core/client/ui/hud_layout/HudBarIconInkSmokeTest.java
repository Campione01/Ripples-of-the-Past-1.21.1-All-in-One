package rotp.core.client.ui.hud_layout;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Path;
import java.util.Arrays;

import javax.imageio.ImageIO;

/**
 * The bars' boxes take their icons' ink, not the 20 px sprites, so that the packer keeps the bars apart by what is drawn:
 * the ink constants of CoreHudLayout must be the alpha bounds of the textures.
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
		for (CoreHudLayout.Energy energy : CoreHudLayout.Energy.values()) {
			HudBox box = CoreHudLayout.energy(energy);
			int[] ink = energy.ink();
			check(box.x() == Math.min(77 + ink[0], 89) && box.y() == Math.min(22 + ink[1], 28)
					&& box.right() == 241 && box.bottom() == Math.max(22 + ink[3] + 1, 36), energy + " box is the bar and the ink");
		}
		check(CoreHudLayout.stamina(false).equals(HudBox.ofEdges(82, 13, 241, 27)), "stamina covers (82,13)-(241,27)");
		check(CoreHudLayout.energy(CoreHudLayout.Energy.HAMON).equals(HudBox.ofEdges(82, 27, 241, 37)), "Hamon (82,27)-(241,37)");
		check(CoreHudLayout.energy(CoreHudLayout.Energy.VAMPIRE).equals(HudBox.ofEdges(82, 25, 241, 39)), "vampire (82,25)-(241,39)");
		check(CoreHudLayout.energy(CoreHudLayout.Energy.PILLAR_MAN).equals(HudBox.ofEdges(81, 23, 241, 40)), "Pillar Man (81,23)-(241,40)");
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
