package rotp.core.client.shader.core;

import java.nio.file.Files;
import java.nio.file.Path;

/**
 * The classic Stand outline goes through the entity outline post chain (sobel, two box blurs). Vanilla's passes scale the
 * colour by the covered share of the window, so a thin outline reads as a dark line. This test runs both versions of the
 * passes, as written in GLSL, over a lit silhouette on a CPU grid with the target's 8-bit rounding, and checks that the
 * shipped override files keep to the version that holds the colour.
 */
public final class EntityOutlineColourSmokeTest {
	private static final int SIZE = 40;
	private static final float[] COLOUR = {0.68F, 0.85F, 0.90F};

	private EntityOutlineColourSmokeTest() {}

	public static void main(String[] args) throws Exception {
		float[][][] vanilla = run(false);
		float[][][] fixed = run(true);
		int pixels = 0;
		float worstFixed = 0.0F;
		float darkestVanilla = 1.0F;
		for (int y = 0; y < SIZE; y++) {
			for (int x = 0; x < SIZE; x++) {
				if (vanilla[y][x][3] >= 0.99F) {
					darkestVanilla = Math.min(darkestVanilla, vanilla[y][x][0] / COLOUR[0]);
				}
				if (fixed[y][x][3] >= 0.99F) {
					pixels++;
					for (int channel = 0; channel < 3; channel++) {
						worstFixed = Math.max(worstFixed, Math.abs(fixed[y][x][channel] - COLOUR[channel]));
					}
				}
			}
		}
		check(pixels > 40, "the outline has no solid pixels: " + pixels);
		check(darkestVanilla < 0.5F,
				"the vanilla passes no longer fade the outline: darkest share " + darkestVanilla);
		check(worstFixed <= 2.0F / 255.0F,
				"the override passes change the outline's colour by " + worstFixed + " at a solid pixel");
		checkAlphaMatchesVanilla(vanilla, fixed);
		verifyShipped(Path.of(requiredProperty("coreProjectDir")));
		System.out.println("Entity outline colour smoke test passed: solidPixels=" + pixels
				+ ", vanillaDarkestShare=" + darkestVanilla + ", overrideColourError=" + worstFixed);
	}

	private static void checkAlphaMatchesVanilla(float[][][] vanilla, float[][][] fixed) {
		for (int y = 0; y < SIZE; y++) {
			for (int x = 0; x < SIZE; x++) {
				check(Math.abs(vanilla[y][x][3] - fixed[y][x][3]) <= 1.0F / 255.0F,
						"the outline's shape changed at " + x + "," + y);
			}
		}
	}

	private static void verifyShipped(Path root) throws Exception {
		Path programs = root.resolve("src/main/resources/assets/minecraft/shaders/program");
		String sobel = Files.readString(programs.resolve("entity_sobel.fsh"));
		String blur = Files.readString(programs.resolve("entity_outline_box_blur.fsh"));
		check(sobel.contains("outColor / coverage") && !sobel.contains("outColor * 0.2"),
				"entity_sobel.fsh scales the colour by 0.2 again, so thin outlines fade to black");
		check(sobel.contains("float total = clamp(leftDiff + rightDiff + upDiff + downDiff, 0.0, 1.0);"),
				"entity_sobel.fsh no longer keeps the vanilla edge alpha");
		check(blur.contains("colour += sampled.rgb * sampled.a;") && blur.contains("colour / coverage"),
				"entity_outline_box_blur.fsh no longer weights the colour by alpha");
		check(blur.contains("coverage * 0.5") && blur.contains("tap = -2; tap <= 2"),
				"entity_outline_box_blur.fsh no longer keeps the vanilla window and alpha");
		check(!blur.contains("blurred.rgb / (radius + 0.5)"),
				"entity_outline_box_blur.fsh still divides the colour by the window, as vanilla does");
	}

	private static float[][][] run(boolean override) {
		float[][][] image = new float[SIZE][SIZE][4];
		for (int y = 12; y < 28; y++) {
			for (int x = 10; x < 30; x++) {
				image[y][x] = new float[] {COLOUR[0], COLOUR[1], COLOUR[2], 1.0F};
			}
		}
		image = sobel(image, override);
		image = blur(image, 1, 0, override);
		image = blur(image, 0, 1, override);
		return image;
	}

	private static float[][][] sobel(float[][][] in, boolean override) {
		float[][][] out = new float[SIZE][SIZE][4];
		for (int y = 0; y < SIZE; y++) {
			for (int x = 0; x < SIZE; x++) {
				float[] center = texel(in, x, y);
				float[][] around = {texel(in, x - 1, y), texel(in, x + 1, y), texel(in, x, y - 1), texel(in, x, y + 1)};
				float total = 0.0F;
				float coverage = center[3];
				float[] sum = {center[0] * center[3], center[1] * center[3], center[2] * center[3]};
				for (float[] sample : around) {
					total += Math.abs(center[3] - sample[3]);
					coverage += sample[3];
					for (int channel = 0; channel < 3; channel++) {
						sum[channel] += sample[channel] * sample[3];
					}
				}
				for (int channel = 0; channel < 3; channel++) {
					out[y][x][channel] = quantize(override ? (coverage > 0.0F ? sum[channel] / coverage : 0.0F)
							: sum[channel] * 0.2F);
				}
				out[y][x][3] = quantize(total);
			}
		}
		return out;
	}

	private static float[][][] blur(float[][][] in, int dx, int dy, boolean override) {
		float[][][] out = new float[SIZE][SIZE][4];
		for (int y = 0; y < SIZE; y++) {
			for (int x = 0; x < SIZE; x++) {
				float[] result = new float[4];
				if (override) {
					float coverage = 0.0F;
					float[] sum = new float[3];
					for (int tap = -2; tap <= 2; tap++) {
						float[] sample = texel(in, x + dx * tap, y + dy * tap);
						coverage += sample[3];
						for (int channel = 0; channel < 3; channel++) {
							sum[channel] += sample[channel] * sample[3];
						}
					}
					for (int channel = 0; channel < 3; channel++) {
						result[channel] = coverage > 0.0F ? sum[channel] / coverage : 0.0F;
					}
					result[3] = coverage * 0.5F;
				}
				else {
					// vanilla: taps at -1.5 and 0.5 texels, then half a tap at +2, read through the linear filter
					float[] sum = new float[4];
					for (float tap : new float[] {-1.5F, 0.5F}) {
						add(sum, linear(in, x + dx * tap, y + dy * tap), 1.0F);
					}
					add(sum, linear(in, x + dx * 2.0F, y + dy * 2.0F), 0.5F);
					for (int channel = 0; channel < 3; channel++) {
						result[channel] = sum[channel] / 2.5F;
					}
					result[3] = sum[3];
				}
				for (int channel = 0; channel < 4; channel++) {
					out[y][x][channel] = quantize(result[channel]);
				}
			}
		}
		return out;
	}

	private static void add(float[] sum, float[] sample, float weight) {
		for (int channel = 0; channel < 4; channel++) {
			sum[channel] += sample[channel] * weight;
		}
	}

	private static float[] linear(float[][][] image, float x, float y) {
		int x0 = (int) Math.floor(x);
		int y0 = (int) Math.floor(y);
		float fx = x - x0;
		float fy = y - y0;
		float[] result = new float[4];
		add(result, texel(image, x0, y0), (1.0F - fx) * (1.0F - fy));
		add(result, texel(image, x0 + 1, y0), fx * (1.0F - fy));
		add(result, texel(image, x0, y0 + 1), (1.0F - fx) * fy);
		add(result, texel(image, x0 + 1, y0 + 1), fx * fy);
		return result;
	}

	private static float[] texel(float[][][] image, int x, int y) {
		if (x < 0 || y < 0 || x >= SIZE || y >= SIZE) {
			return new float[4];
		}
		return image[y][x];
	}

	private static float quantize(float value) {
		return Math.round(Math.max(0.0F, Math.min(1.0F, value)) * 255.0F) / 255.0F;
	}

	private static String requiredProperty(String name) {
		String value = System.getProperty(name);
		if (value == null) {
			throw new AssertionError("missing system property " + name);
		}
		return value;
	}

	private static void check(boolean condition, String message) {
		if (!condition) {
			throw new AssertionError(message);
		}
	}
}
