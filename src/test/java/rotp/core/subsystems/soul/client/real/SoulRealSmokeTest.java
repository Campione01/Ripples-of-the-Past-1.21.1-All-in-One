package rotp.core.subsystems.soul.client.real;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.CRC32;

import org.joml.Matrix4f;

import rotp.core.client.postfx.PostFxProgram;
import rotp.core.subsystems.soul.SoulAscensionMotion;
import rotp.core.subsystems.soul.SoulRealLook;
import rotp.core.subsystems.soul.SoulRealLook.Shot;
import rotp.core.subsystems.soul.SoulRealLook.Slot;

import net.minecraft.client.DeltaTracker;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * The realistic soul clouds' parts that run without a GPU: the noise baked as the offline prototype bakes it, byte for
 * byte, and a blue-noise tile that spreads; the ascension's and the descent's timelines and the crown's peaks as the
 * prototype has them (tools/preview_realistic.py, approved 12-17); the shaders' slots and grids as the Java packs them,
 * and every program's source found; the light over the opening as the composite tones it; a descent as it was drawn, and
 * an ascending soul's clouds, light and filaments where the pixel look has them, along its slanted way; a soul's own view
 * without the three long filaments, every other view with them; the fallback: a program that does not build leaves none
 * built, logs one line and sends every soul back to its pixel look until a reload, as do frames drawn without the pass;
 * which souls are drawn as volumes (in reach at frame start, then seen by the frame's camera), and their pixel clouds left
 * out; the time blend's history; the budget's steps.
 */
public final class SoulRealSmokeTest {
	private static final Path SHADERS = Path.of("src/main/resources/assets/jojo_ripples/shaders/soul_real");
	private static final Path REAL = Path.of("src/main/java/rotp/core/subsystems/soul/client/real");
	private static final float EPSILON = 2.0E-5F;
	// soul_tone.glsl's tone curve, which coreLight() follows
	private static final String TONE = """
			vec3 tone(vec3 c) {
			    float lum = dot(c, REC709);
			    float lt = lum < SHOULDER ? lum
			            : SHOULDER + (1.0 - SHOULDER) * (1.0 - exp(-(lum - SHOULDER) / (1.0 - SHOULDER)));
			    vec3 c1 = c * (lt / max(lum, 1.0e-6));
			    vec3 ivory = TONE_IVORY * (lt / dot(TONE_IVORY, REC709));
			    float mx = maxOf(c1);
			    float need = clamp((mx - 1.0) / max(mx - maxOf(ivory), 1.0e-6), 0.0, 1.0);
			    float k = max(need, 0.55 * smoothstep(0.8, 1.0, lt));
			    return clamp(c1 + (ivory - c1) * k, 0.0, 1.0);
			}
			""";
	// the filaments approved on 12-17: bearing, distance out at the top, lean, width (degrees, blocks); their light. A
	// descent keeps them; an ascension's fall aslant (SoulAscensionMotion.filament), as wide and as bright
	private static final double[][] APPROVED_FILAMENTS = {{20.0, 0.25, 3.0, 0.22}, {200.0, 0.45, 5.0, 0.24},
			{115.0, 0.55, 2.0, 0.38}, {300.0, 1.75, 6.0, 0.28}, {165.0, 1.9, 7.0, 0.30}};
	private static final double[] APPROVED_FILAMENT_LIGHT = {1.6, 1.35, 1.1, 0.9, 0.75};
	// a 70-degree frame 1080 pixels high; a dying player's eyes over the soul's feet
	private static final double PIXEL_ANGLE = Math.toRadians(70.0) / 1080.0;
	private static final double OWN_EYES = 0.85 * 1.8;
	// an ascension toward the south-south-west, of a soul of 200 ticks, under the open sky
	private static final float WAY = 25.0F;
	private static final SoulAscensionMotion.Span SPAN = SoulAscensionMotion.span(200);
	private static final double CROWN = SPAN.crownUp();
	// lives up to the game's longest (450 ticks, Resolve 5 in hardcore) and an add-on's longer one
	private static final int[] LIVES = {100, 137, 200, 280, 400, 450, 600};
	// a short life, one whose strands are gone before its end under a lower crown than the design's, the design's, the
	// game's longest and an add-on's longer one; ages along each
	private static final int[] SPANNED = {60, 100, 200, 450, 600};
	private static final int[][] SPANNED_AGES = {{0, 6, 18, 36, 59}, {0, 10, 30, 61, 99}, {0, 20, 60, 122, 199},
			{0, 45, 135, 274, 448}, {0, 60, 180, 366, 598}};
	private static final List<String> FAULTS = new ArrayList<>();

	private SoulRealSmokeTest() {}

	public static void run() throws IOException {
		FAULTS.clear();
		noise();
		timeline();
		peaks();
		shaders();
		coreLight();
		descentPacked();
		ascentPacked();
		ownView();
		marching();
		fallback();
		claims();
		reach();
		seen();
		bounds();
		history();
		frames();
		budget();
		if (!FAULTS.isEmpty()) {
			throw new AssertionError("The realistic soul clouds: " + String.join("; ", FAULTS));
		}
	}

	public static void main(String[] args) throws IOException {
		run();
		System.out.println("Realistic soul clouds: noise, timeline, peaks, shaders, core light, descent, slanted ascent,"
				+ " own view, marching, fallback, claims, reach, sight, bounds, history, frames and budget checked");
	}

	private static void noise() {
		byte[] volume = SoulRealNoise.bakeVolume();
		CRC32 crc = new CRC32();
		crc.update(volume);
		long[] sums = new long[4];
		for (int i = 0; i < volume.length; i++) {
			sums[i & 3] += volume[i] & 0xFF;
		}
		check(volume.length == 64 * 64 * 64 * 4 && crc.getValue() == 0x444F4562L,
				"the noise volume's CRC-32 is " + Long.toHexString(crc.getValue()) + "; tools/real_noise.py bakes 444f4562");
		check(sums[0] == 38563302L && sums[1] == 31749303L && sums[2] == 31856118L && sums[3] == 33468134L,
				"the noise channels sum to " + sums[0] + ", " + sums[1] + ", " + sums[2] + ", " + sums[3]
						+ "; the prototype's 38563302, 31749303, 31856118, 33468134");
		float mean = SoulRealNoise.erosionMean(volume);
		check(Math.abs(mean - 0.395478328F) < 1.0E-6F, "the erosion's mean is " + mean + "; the prototype's 0.395478328");

		short[] ranks = SoulRealNoise.bakeBlue();
		boolean[] seen = new boolean[ranks.length];
		boolean permutation = ranks.length == 4096;
		for (short rank : ranks) {
			if (rank < 0 || rank >= ranks.length || seen[rank]) {
				permutation = false;
				break;
			}
			seen[rank] = true;
		}
		check(permutation, "the blue noise's ranks are not each of 0 to 4095 once");
		byte[] little = new byte[ranks.length * 2];
		for (int i = 0; i < ranks.length; i++) {
			little[2 * i] = (byte) ranks[i];
			little[2 * i + 1] = (byte) (ranks[i] >> 8);
		}
		CRC32 blue = new CRC32();
		blue.update(little);
		check(blue.getValue() == 0x71FBA3A1L, "the blue noise's CRC-32 is " + Long.toHexString(blue.getValue())
				+ "; it was 71fba3a1 (the bake is fixed by its seed)");
		// at any threshold the texels under it keep apart: white noise puts neighbours side by side
		for (int count : new int[] {16, 64, 256}) {
			double spacing = Math.sqrt(4096.0 / count);
			double closest = closest(ranks, count);
			check(closest >= 0.6 * spacing, "the first " + count + " blue-noise texels come within " + closest
					+ " texels of each other; at least " + 0.6 * spacing);
		}
	}

	private static double closest(short[] ranks, int count) {
		List<int[]> points = new ArrayList<>();
		for (int i = 0; i < ranks.length; i++) {
			if (ranks[i] < count) {
				points.add(new int[] {i % 64, i / 64});
			}
		}
		double best = Double.POSITIVE_INFINITY;
		for (int a = 0; a < points.size(); a++) {
			for (int b = a + 1; b < points.size(); b++) {
				int dx = Math.abs(points.get(a)[0] - points.get(b)[0]);
				int dy = Math.abs(points.get(a)[1] - points.get(b)[1]);
				dx = Math.min(dx, 64 - dx);
				dy = Math.min(dy, 64 - dy);
				best = Math.min(best, Math.sqrt(dx * dx + dy * dy));
			}
		}
		return best;
	}

	private static void timeline() {
		// the prototype's ascension (tools/preview_realistic.py, life 200): coverage, erosion, opening, skirt, strands,
		// strand head, key, portal, soul, core, glow, cone, filament, retract, ground, flash; then the five reaches
		float[][] cases = {
				{8, 192, 0, .2263655F, .9310856F, .65F, 0, .2074074F, 1.7801626F, 1, .7037037F, 1.792F, .7407407F,
						.1685185F, 0, 1, 0, 0, 0, 0, 0, 0, 0, 0},
				{30, 170, 1, .4612772F, .7625620F, .65F, .42525F, .8F, 3.1265362F, 1, .95F, 2, 1, .6695764F, .896F, 1, 0,
						.0440469F, 0, .896F, .71825F, .352F, .06075F, 0},
				{100, 100, 0, .66F, .62F, .65F, 1, 0, 5, 1, .95F, 2, 1, .85F, 1, 1, 0, .45F, 0, 1, 1, 1, 1, 1},
				{160, 40, 0, .66F, .62F, .7409621F, 1, 0, 5, 1.1516035F, 1.0940233F, 2.3638484F, 1.1516035F, 1.1077259F,
						1.1819242F, 1.1819242F, 0, .45F, 0, 1, 1, 1, 1, 1},
				{190, 10, 1, .23232F, .89864F, .8F, 1, 0, 5, .9259259F, .8796296F, .9152F, .44F, .4488F, .4576F, .4576F,
						.6F, .1584F, 0, 1, 1, 1, 1, 1}};
		String[] names = {"coverage", "erosion", "opening", "skirt", "strands", "strand head", "key light",
				"opening's light", "soul's light", "core", "glow", "cone", "filaments", "retreat", "ground light", "flash"};
		for (float[] c : cases) {
			Shot s = SoulRealLook.ascension(c[0], c[1], c[2]);
			float[] actual = {s.coverage(), s.erode(), s.opening(), s.skirt(), s.wisps(), s.wispHead(), s.key(), s.portal(),
					s.soul(), s.core(), s.glow(), s.cone(), s.filament(), s.retract(), s.ground(), s.flash()};
			for (int i = 0; i < actual.length; i++) {
				near(names[i] + " at tick " + c[0], actual[i], c[3 + i]);
			}
			for (int i = 0; i < SoulRealLook.FILAMENTS; i++) {
				near("filament " + i + "'s reach at tick " + c[0], s.reach()[i], c[3 + actual.length + i]);
			}
		}
		Shot own = SoulRealLook.ascension(30.0F, 170.0F, 0.0F).ownView();
		check(own.glow() == 0.0F && own.wisps() == 0.0F && own.coverage() > 0.4F,
				"the dying player's own view keeps a glow of " + own.glow() + " and strands of " + own.wisps()
						+ "; it shows neither, and keeps the clouds");

		// the prototype's descent of 50 ticks, the same values; the soul's light and glow fade with its form
		float[][] descents = {
				{3, 0, .3667383F, .8250781F, .4722656F, 0, .3F, 4.9651635F, .84375F, .8015625F, 1, .028F, .425F, 0, 1, 0,
						0, 0, 0, 0, 0, 0, 0, 0},
				{12, 1, .66F, .62F, .65F, .972F, .6F, 4.5122893F, 1, .95F, 2, 1, .85F, .784F, 1, 0, .0218667F, 0, 1, 1,
						.8017493F, .393586F, .0553936F},
				{25, 0, .66F, .62F, .65F, 1, .6F, 3.32F, 1, .95F, 2, 1, .85F, 1, 1, 0, .45F, 0, 1, 1, 1, 1, 1},
				{47, 0, .66F, .62F, .65F, 1, .4704F, 1.6748365F, 1, .95F, 1, 1, .425F, 1, 1, 0, .45F, 0, 1, 1, 1, 1, 1},
				{50, 1, .66F, .62F, .65F, 1, .2112F, 1.64F, 1, .95F, 0, 1, 0, 1, 1, 0, 1.45F, 1, 1, 1, 1, 1, 1},
				{60, 0, .33F, .835F, .65F, 1, 0, 1.64F, .5F, .475F, 0, .25F, 0, .25F, .5F, 0, .1125F, 0, .5F, .5F, .5F,
						.5F, .5F},
				{70, 0, 0, 1.05F, .65F, 1, 0, 1.64F, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0}};
		for (float[] c : descents) {
			Shot s = SoulRealLook.descent(c[0], 50, c[1]);
			float[] actual = {s.coverage(), s.erode(), s.opening(), s.skirt(), s.wisps(), s.wispHead(), s.key(), s.portal(),
					s.soul(), s.core(), s.glow(), s.cone(), s.filament(), s.retract(), s.ground(), s.flash()};
			for (int i = 0; i < actual.length; i++) {
				near("descent " + names[i] + " at tick " + c[0], actual[i], c[2 + i]);
			}
			for (int i = 0; i < SoulRealLook.FILAMENTS; i++) {
				near("descent filament " + i + "'s reach at tick " + c[0], s.reach()[i], c[2 + actual.length + i]);
			}
			near("descent clock at tick " + c[0], s.clock(), 100.0F + c[0]);
		}
	}

	private static void peaks() {
		// the prototype's Cloud.peak at entries 0, 37, 128, 200 and 255, for two seeds a float holds exactly
		check(SoulRealLook.PEAK_TABLE == 256, "the peak table has " + SoulRealLook.PEAK_TABLE + " entries; 256");
		peakRow(0.375F, new float[] {.3308823F, .6640429F, .4424774F, .2184282F, .3393159F}, .7514921F, .4142076F);
		peakRow(0.8125F, new float[] {.8762780F, .8369436F, .6073266F, .3493003F, .8826313F}, .9599506F, .5672879F);
	}

	private static void peakRow(float seed, float[] at, float max, float mean) {
		float[] table = SoulRealLook.peakTable(seed);
		int[] entries = {0, 37, 128, 200, 255};
		for (int i = 0; i < entries.length; i++) {
			near("the crown's peak at entry " + entries[i] + " for seed " + seed, table[entries[i]], at[i]);
		}
		float highest = 0.0F;
		double sum = 0.0;
		for (float v : table) {
			highest = Math.max(highest, v);
			sum += v;
		}
		near("the crown's highest peak for seed " + seed, highest, max);
		near("the crown's mean height for seed " + seed, (float) (sum / table.length), mean);
	}

	private static void shaders() throws IOException {
		String common = read(SHADERS.resolve("include/soul_common.glsl"));
		Map<String, Integer> defines = new HashMap<>();
		Matcher m = Pattern.compile("(?m)^#define (\\w+) (\\d+)\\s*$").matcher(common);
		while (m.find()) {
			defines.put(m.group(1), Integer.parseInt(m.group(2)));
		}
		for (int i = 0; i < Slot.NAMES.length; i++) {
			Integer glsl = defines.get("SLOT_" + Slot.NAMES[i]);
			check(glsl != null && glsl == Slot.VALUES[i], "slot " + Slot.NAMES[i] + " is " + Slot.VALUES[i]
					+ " in SoulRealLook and " + glsl + " in soul_common.glsl");
		}
		long slots = defines.keySet().stream().filter(name -> name.startsWith("SLOT_")).count();
		check(slots == Slot.NAMES.length, "soul_common.glsl has " + slots + " slots; SoulRealLook packs " + Slot.NAMES.length);
		check(defines.getOrDefault("SHAPE_SIDE", -1) == SoulRealLook.GRID_SIDE
				&& defines.getOrDefault("SHAPE_LAYERS", -1) == SoulRealLook.GRID_LAYERS
				&& defines.getOrDefault("SHAPE_TILES", -1) == SoulRealLook.GRID_TILES,
				"the grids are " + defines.get("SHAPE_SIDE") + "/" + defines.get("SHAPE_LAYERS") + "/"
						+ defines.get("SHAPE_TILES") + " in the shaders and " + SoulRealLook.GRID_SIDE + "/"
						+ SoulRealLook.GRID_LAYERS + "/" + SoulRealLook.GRID_TILES + " in the Java");
		int vec4s = defines.getOrDefault("SOUL_VEC4S", -1);
		check(vec4s * 4 == SoulRealLook.STRIDE && common.contains("uniform vec4 Soul[" + vec4s * SoulRealLook.MAX_VOLUMES
				+ "];"), "a soul takes " + vec4s + " vec4s in soul_common.glsl; SoulRealLook packs " + SoulRealLook.STRIDE
						+ " floats for each of " + SoulRealLook.MAX_VOLUMES);
		// every program's sources are there and start as GL 3.3 core (the first real compile is the game's)
		for (String program : SoulRealGpu.PROGRAMS) {
			for (String file : List.of("fullscreen.vsh", program + ".fsh")) {
				String source;
				try {
					source = PostFxProgram.expand(file, path -> {
						try {
							return read(SHADERS.resolve(PostFxProgram.normalize(path)));
						}
						catch (IOException e) {
							throw new IllegalStateException("no shader file " + path, e);
						}
					});
				}
				catch (IllegalStateException e) {
					check(false, "program " + program + "'s " + file + " does not expand: " + e.getMessage());
					continue;
				}
				check(source.startsWith("#version 330 core\n") && !source.contains("#include"),
						"program " + program + "'s " + file + " does not start as GL 3.3 core with every include in");
			}
		}
	}

	private static void coreLight() throws IOException {
		// The light over the opening (owner 12-17: a warm gold light, no cartoon sun) as the composite tones it, at its
		// strongest: gold where it is brightest and falling off softly, not a flat white disc with an edge (RC-A-22); at
		// night gone within a short reach, or it lays a brown haze over the dark sky in the opening.
		String cloud = read(SHADERS.resolve("include/soul_cloud.glsl")).replace("\r\n", "\n");
		String toneSource = read(SHADERS.resolve("include/soul_tone.glsl")).replace("\r\n", "\n");
		check(cloud.contains("air += coreLight * seen.x * step(0.0, core.x) * CORE_GOLD;")
				&& cloud.contains("air *= mix(vec3(1.0), NIGHT_WARM, s.night);"),
				"the light over the opening is not CORE_GOLD, warmed at night");
		check(toneSource.contains(TONE), "soul_tone.glsl's tone() is not the curve this check follows");
		double[] gold = vec3(cloud, "CORE_GOLD");
		double[] warm = vec3(cloud, "NIGHT_WARM");
		double[] ivory = vec3(toneSource, "TONE_IVORY");
		double[] rec709 = vec3(read(SHADERS.resolve("include/soul_common.glsl")), "REC709");
		double shoulder = constant(toneSource, "SHOULDER");
		double coreI = constant(cloud, "CORE_I");
		double coreSigma = constant(cloud, "CORE_SIGMA");
		double haloI = constant(cloud, "HALO_I");
		double haloSigma = constant(cloud, "HALO_SIGMA");
		if (Double.isNaN(gold[0] + warm[0] + ivory[0] + rec709[0] + shoulder + coreI + coreSigma + haloI + haloSigma)) {
			check(false, "soul_cloud.glsl or soul_tone.glsl lacks a constant of the light over the opening (CORE_GOLD,"
					+ " NIGHT_WARM, CORE_I, CORE_SIGMA, HALO_I, HALO_SIGMA, TONE_IVORY, SHOULDER)");
			return;
		}
		float strongest = 0.0F;
		for (int age = 0; age <= 200; age++) {
			strongest = Math.max(strongest, SoulRealLook.ascension(age, 200 - age, 0.0F).core());
		}
		for (int tick = 0; tick <= 70; tick++) {
			strongest = Math.max(strongest, SoulRealLook.descent(tick, 50, 0.0F).core());
		}
		for (boolean night : new boolean[] {false, true}) {
			double[] colour = night ? new double[] {gold[0] * warm[0], gold[1] * warm[1], gold[2] * warm[2]} : gold;
			double[] centre = null;
			double brightest = 0.0;
			double flat = 0.0;
			double half = 0.0;
			double reach = 0.0;
			for (int i = 0; i <= 600; i++) {
				double r = i / 100.0;
				double light = strongest * (coreI * Math.exp(-r * r / (2.0 * coreSigma * coreSigma))
						+ haloI * Math.exp(-r * r / (2.0 * haloSigma * haloSigma)));
				double[] toned = tone(new double[] {colour[0] * light, colour[1] * light, colour[2] * light}, shoulder, ivory,
						rec709);
				double lum = dot(toned, rec709);
				if (i == 0) {
					centre = toned;
					brightest = lum;
				}
				flat = lum >= 0.97 * brightest ? r : flat;
				half = lum >= 0.5 * brightest ? r : half;
				reach = lum >= 0.02 ? r : reach;
			}
			String when = night ? " at night" : " by day";
			check(centre[2] <= 0.75 * centre[0], "the light over the opening tones to " + Arrays.toString(centre) + when
					+ " where it is brightest; a gold keeps its blue under 0.75 of its red");
			check(half - flat >= 0.6, "the light over the opening falls from 97 % to half its brightness within "
					+ (half - flat) + " blocks" + when + "; under 0.6 it reads as a disc with an edge");
			check(!night || reach <= 2.3, "at night the light over the opening still shows " + reach
					+ " blocks from its middle; within 2.3, or it hazes the dark sky in the opening brown");
		}
	}

	// soul_tone.glsl tone(), as TONE has it
	private static double[] tone(double[] c, double shoulder, double[] toneIvory, double[] rec709) {
		double lum = dot(c, rec709);
		double lt = lum < shoulder ? lum
				: shoulder + (1.0 - shoulder) * (1.0 - Math.exp(-(lum - shoulder) / (1.0 - shoulder)));
		double[] c1 = new double[3];
		double[] ivory = new double[3];
		for (int k = 0; k < 3; k++) {
			c1[k] = c[k] * (lt / Math.max(lum, 1.0E-6));
			ivory[k] = toneIvory[k] * (lt / dot(toneIvory, rec709));
		}
		double mx = Math.max(c1[0], Math.max(c1[1], c1[2]));
		double need = Mth.clamp((mx - 1.0) / Math.max(mx - Math.max(ivory[0], Math.max(ivory[1], ivory[2])), 1.0E-6), 0.0,
				1.0);
		double t = Mth.clamp((lt - 0.8) / 0.2, 0.0, 1.0);
		double k = Math.max(need, 0.55 * t * t * (3.0 - 2.0 * t));
		double[] out = new double[3];
		for (int i = 0; i < 3; i++) {
			out[i] = Mth.clamp(c1[i] + (ivory[i] - c1[i]) * k, 0.0, 1.0);
		}
		return out;
	}

	private static double dot(double[] a, double[] b) {
		return a[0] * b[0] + a[1] * b[1] + a[2] * b[2];
	}

	private static double[] vec3(String source, String name) {
		Matcher m = Pattern.compile("const vec3 " + name + " = vec3\\(([0-9.]+), ([0-9.]+), ([0-9.]+)\\);").matcher(source);
		return m.find() ? new double[] {Double.parseDouble(m.group(1)), Double.parseDouble(m.group(2)),
				Double.parseDouble(m.group(3))} : new double[] {Double.NaN, Double.NaN, Double.NaN};
	}

	private static void descentPacked() {
		// a descent stands upright over the body as before the ascension slanted (12-21): the world's axes, everything on
		// the crown's axis, the filaments approved on 12-17
		float[] s = new float[SoulRealLook.STRIDE];
		Shot shot = SoulRealLook.descent(30.0F, 50, 0.0F);
		SoulRealLook.pack(s, 0, 3.0F, -1.6F, 5.0F, 10.5F, 2.0F, 2.9F, 0.9F, 0.5F, shot);
		values("a descent's cloud's frame", s, Slot.AXIS, 3.0, -1.6, 5.0);
		values("a descent's way", s, Slot.OUT, 1.0, 0.0, 0.0, 0.0, 1.0, 0.0);
		values("a descent's slant and walls", s, Slot.SLANT, 0.0, 0.0, 0.0);
		values("a descent's rise, its strands' coil's", s, Slot.RISE, SoulRealLook.STRANDS_RISE);
		values("a descent's place, its soul's light and glow", s, Slot.ANCHOR, 0.0, 0.0, 0.0, 3.0, 0.0, 2.9, 0.9);
		values("a descent's light on the ground", s, Slot.GROUND_AT, 3.0, -0.4, 5.0);
		values("a descent's column of light", s, Slot.BEAM_FOOT, 0.0, 0.0, 0.0, 1.0, 9.2, 1.0, 1.5);
		double azimuth = 2.0 * Math.PI * 0.5;
		double elevation = Math.toRadians(65.0);
		values("a descent's light from heaven", s, Slot.KEY_DIR, Math.cos(elevation) * Math.cos(azimuth),
				Math.sin(elevation), Math.cos(elevation) * Math.sin(azimuth));
		check(s[Slot.LOW] == 0.0F && shot.wisps() > 0.0F, "a descent's cloud reaches down to " + s[Slot.LOW]
				+ " while its strands rise from the body; to the ground");
		SoulRealLook.pack(s, 0, 3.0F, -1.6F, 5.0F, 10.5F, 2.0F, 2.9F, 0.9F, 0.5F, SoulRealLook.descent(62.0F, 50, 0.0F));
		check(s[Slot.LOW] == 6.0F, "without its strands a descent's cloud reaches down to " + s[Slot.LOW]
				+ "; to the skirt's hem, 4.5 under the crown");
		double farthest = 0.0;
		for (int i = 0; i < SoulRealLook.FILAMENTS; i++) {
			double[] placed = APPROVED_FILAMENTS[i];
			double top = 10.5 - (i < 3 ? 0.15 : 0.9);
			double length = i < 3 ? top - 0.5 : 0.4 * 10.5;
			double a = Math.toRadians(placed[0]);
			double foot = placed[1] + Math.tan(Math.toRadians(placed[2])) * length;
			values("a descent's filament " + i, s, Slot.FILAMENTS + 6 * i, Math.cos(a) * placed[1], top,
					Math.sin(a) * placed[1], Math.cos(a) * foot, top - length, Math.sin(a) * foot);
			farthest = Math.max(farthest, Math.max(placed[1], foot));
		}
		values("how far a descent's filaments stand off its column", s, Slot.FILAMENTS_OUT, farthest);
	}

	private static void ascentPacked() throws IOException {
		// an ascending soul's clouds and light where the pixel look has them (SoulAscensionMotion), seen from 9 blocks
		// beside its way
		float[] s = new float[SoulRealLook.STRIDE];
		Vec3 eye = new Vec3(6.0, 1.62, 7.0);
		Vec3 soul = SoulAscensionMotion.offset(122.0, 200, WAY, 1.0F);
		Shot shot = SoulRealLook.ascension(122.0F, 78.0F, 0.0F);
		packAscent(s, eye, soul, shot);
		SoulAscensionMotion.CrownFrame crown = SoulAscensionMotion.crown(WAY, 1.0F, CROWN, SPAN);
		at("the crown's middle", s, eye, new double[] {0.0, s[Slot.CROWN], 0.0}, crown.middle());
		at("the light in the opening", s, eye, new double[] {0.0, s[Slot.CROWN] + 1.5, 0.0},
				crown.at(0.0, SoulAscensionMotion.REAL_LIGHT_ABOVE, 0.0));
		at("the place of death", s, eye, new double[] {s[Slot.ANCHOR], s[Slot.ANCHOR + 1], 0.0}, Vec3.ZERO);
		at("the soul's light", s, eye, new double[] {s[Slot.SOUL_LIGHT_AT], s[Slot.SOUL_LIGHT_AT + 1], 0.0},
				soul.add(0.0, 1.0, 0.0));
		at("the soul's glow", s, eye, new double[] {s[Slot.GLOW_AT], s[Slot.GLOW_AT + 1], 0.0}, soul.add(0.0, 0.9, 0.0));
		Vec3 foot = SoulAscensionMotion.lightFoot(WAY, 1.0F);
		at("the column's foot", s, eye, new double[] {s[Slot.BEAM_FOOT], s[Slot.BEAM_FOOT + 1], 0.0}, foot);
		double up = s[Slot.BEAM_TOP] + 1.3;
		at("the column's top", s, eye, new double[] {s[Slot.BEAM_FOOT] + s[Slot.BEAM] * up,
				s[Slot.BEAM_FOOT + 1] + s[Slot.BEAM + 1] * up, 0.0}, crown.middle());
		values("the light on the ground round the place of death", s, Slot.GROUND_AT, -eye.x, 1.2 - eye.y, -eye.z);
		for (int i = 0; i < SoulRealLook.FILAMENTS; i++) {
			int slot = Slot.FILAMENTS + 6 * i;
			SoulAscensionMotion.Line line = SoulAscensionMotion.filament(i, WAY, 1.0F, CROWN, 1.0, SPAN);
			at("filament " + i + "'s top", s, eye, new double[] {s[slot], s[slot + 1], s[slot + 2]}, line.top());
			at("filament " + i + "'s foot", s, eye, new double[] {s[slot + 3], s[slot + 4], s[slot + 5]}, line.foot());
		}
		// the light from heaven is the world's: the same for the soul's descent
		float[] descent = new float[SoulRealLook.STRIDE];
		SoulRealLook.pack(descent, 0, 0.0F, 0.0F, 0.0F, 10.5F, 2.0F, 2.9F, 0.9F, 0.375F, shot);
		Vec3 key = world(s, new double[] {s[Slot.KEY_DIR], s[Slot.KEY_DIR + 1], s[Slot.KEY_DIR + 2]});
		values("the light from heaven, in the world,", descent, Slot.KEY_DIR, key.x, key.y, key.z);
		// the path of each life, as soul_shape.glsl reads it between an eighth of its rise and the next
		float[] spanned = new float[SoulRealLook.STRIDE];
		for (int life : SPANNED) {
			SoulAscensionMotion.Span span = SoulAscensionMotion.span(life);
			packAscent(spanned, eye, SoulAscensionMotion.offset(life * 0.61, life, WAY, 1.0F), shot, life);
			check(spanned[Slot.RISE] == (float) span.rise(), "a soul of " + life + " ticks packs a rise of "
					+ spanned[Slot.RISE] + "; " + span.rise());
			for (double y = 0.0; y < span.rise(); y += span.rise() / 80.0) {
				double at = Math.min(8.0 * y / spanned[Slot.RISE], 7.999);
				int k = (int) at;
				double out = Mth.lerp(at - k, spanned[Slot.PATH + k], spanned[Slot.PATH + k + 1]);
				double expected = SoulAscensionMotion.outAt(y, 1.0F, span);
				check(Math.abs(out - expected) < 0.08 * span.away() / 6.4, "the shaders' path of a soul of " + life
						+ " ticks is " + out + " out where it passes " + y + " up; " + expected);
			}
			// how far its filaments stand off the light's column, from its foot by the place of death to the crown's
			// middle
			Vec3 column = SoulAscensionMotion.crown(WAY, 1.0F, span.crownUp(), span).middle().subtract(foot)
					.normalize();
			double farthest = 0.0;
			for (int i = 0; i < SoulRealLook.FILAMENTS; i++) {
				SoulAscensionMotion.Line line = SoulAscensionMotion.filament(i, WAY, 1.0F, span.crownUp(), 1.0, span);
				farthest = Math.max(farthest, Math.max(line.top().subtract(foot).cross(column).length(),
						line.foot().subtract(foot).cross(column).length()));
			}
			check(Math.abs(spanned[Slot.FILAMENTS_OUT] - farthest) < 1.0E-4, "the filaments of a soul of " + life
					+ " ticks are packed as " + spanned[Slot.FILAMENTS_OUT] + " off the light's column at most; "
					+ farthest);
		}
		String shape = read(SHADERS.resolve("include/soul_shape.glsl")).replace("\r\n", "\n");
		check(shape.contains("float at = clamp(8.0 * y / max(s.rise, 0.05), 0.0, 7.999);")
				&& shape.contains("return STRANDS_RISE / max(s.rise, 0.05);")
				&& shape.contains("float y = p.y * strandsAlong(s);") && !shape.contains("coil.x * p.y")
				&& shape.contains("(s.wispHead + 0.8) / along - q.y")
				&& constant(shape, "STRANDS_RISE") == SoulRealLook.STRANDS_RISE
				&& shape.contains("return s.crown / WALL_CROWN * vec2(WALL_LOW, WALL_TOP);")
				&& constant(shape, "WALL_CROWN") == 10.5 && occurrences(shape, "wallHeights(s)") == 3
				&& !shape.contains("WALL_TOP - q.y") && !shape.contains("WALL_LOW - q.y"),
				"the shaders do not stretch the path, the strands and the walls over a soul's own rise and crown");
		// the wall between the eye and the soul thins, the other stays
		check(s[Slot.WALLS] > 0.0F && s[Slot.WALLS + 1] > 0.0F
				&& Math.abs(Math.min(s[Slot.WALLS], s[Slot.WALLS + 1]) - 0.2F) < 1.0E-6F
				&& Math.max(s[Slot.WALLS], s[Slot.WALLS + 1]) == 1.0F,
				"beside the path the walls show " + s[Slot.WALLS] + " and " + s[Slot.WALLS + 1]
						+ "; the one before the soul at 0.2, the one behind it whole");
		// from an eye off the light's axis nothing fades; on it the column and the filaments do; the column by night too
		float cone = s[Slot.CONE];
		float filament = s[Slot.FILAMENT];
		packAscent(s, soul.add(0.0, OWN_EYES, 0.0), soul, shot);
		check(cone == shot.cone() && filament == shot.filament() && Math.abs(s[Slot.CONE] - 0.32F * cone) < 1.0E-6F
				&& Math.abs(s[Slot.FILAMENT] - 0.32F * filament) < 1.0E-6F, "beside the light its column and filaments are "
						+ cone + " and " + filament + ", on its axis " + s[Slot.CONE] + " and " + s[Slot.FILAMENT]
						+ "; whole, then 0.32 of it");
		packAscent(s, eye, soul, SoulRealLook.ascension(122.0F, 78.0F, 1.0F));
		check(Math.abs(s[Slot.CONE] - 0.55F * cone) < 1.0E-6F, "at night the light's column is at " + s[Slot.CONE]
				+ "; 0.55 of the day's " + cone);
		// the shaders keep an ascension's light and clouds off the eye by the pixel look's distances
		String common = read(SHADERS.resolve("include/soul_common.glsl"));
		check(constant(common, "NEAR_EYE_CLEAR") == SoulAscensionMotion.NEAR_EYE_CLEAR
				&& constant(common, "NEAR_EYE_FULL") == SoulAscensionMotion.NEAR_EYE_FULL
				&& common.contains("return s.slant > 0.0 ? smoothstep(NEAR_EYE_CLEAR, NEAR_EYE_FULL, away) : 1.0;"),
				"near the eye the shaders fade an ascension by other distances than the pixel look, or a descent too");
	}

	private static void packAscent(float[] out, Vec3 eye, Vec3 soul, Shot shot) {
		packAscent(out, eye, soul, shot, 200);
	}

	// a soul of {@code life} ticks under the open sky
	private static void packAscent(float[] out, Vec3 eye, Vec3 soul, Shot shot, int life) {
		SoulAscensionMotion.Span span = SoulAscensionMotion.span(life);
		SoulRealLook.pack(out, 0, new SoulRealLook.Ascent(eye.reverse(), WAY, 1.0F, span, span.crownUp(),
				soul.subtract(eye)), 0.9, 0.375F, shot);
	}

	// a direction of the soul's frame in the world
	private static Vec3 world(float[] s, double[] v) {
		Vec3 out = new Vec3(s[Slot.OUT], s[Slot.OUT + 1], s[Slot.OUT + 2]);
		Vec3 up = new Vec3(s[Slot.UP], s[Slot.UP + 1], s[Slot.UP + 2]);
		return out.scale(v[0]).add(up.scale(v[1])).add(out.cross(up).scale(v[2]));
	}

	// soul_common.glsl turned()
	private static double[] turned(float[] s, Vec3 v) {
		Vec3 out = new Vec3(s[Slot.OUT], s[Slot.OUT + 1], s[Slot.OUT + 2]);
		Vec3 up = new Vec3(s[Slot.UP], s[Slot.UP + 1], s[Slot.UP + 2]);
		return new double[] {v.dot(out), v.dot(up), v.dot(out.cross(up))};
	}

	private static Vec3 axis(float[] s) {
		return new Vec3(s[Slot.AXIS], s[Slot.AXIS + 1], s[Slot.AXIS + 2]);
	}

	// a point of the packed soul's frame, whose camera is at eye, both from the place of death
	private static void at(String what, float[] s, Vec3 eye, double[] point, Vec3 expected) {
		Vec3 actual = axis(s).add(world(s, point)).add(eye);
		check(actual.distanceTo(expected) < 1.0E-4, what + " is packed at " + actual + ", expected " + expected);
	}

	private static void values(String what, float[] s, int slot, double... expected) {
		for (int i = 0; i < expected.length; i++) {
			check(Math.abs(s[slot + i] - expected[i]) < 1.0E-5, what + " has " + s[slot + i] + " at " + i + ", expected "
					+ expected[i]);
		}
	}

	private static void ownView() throws IOException {
		// Owner 12-20, immersion first: a soul's own view draws none of the three filaments that reach the ground (they
		// hang past its eyes as bright bars) and keeps the clouds, the short filaments and the air's light; every other
		// view has all five.
		String lines = read(SHADERS.resolve("include/soul_lines.glsl")).replace("\r\n", "\n");
		String common = read(SHADERS.resolve("include/soul_common.glsl")).replace("\r\n", "\n");
		double[] widths = filamentValues(lines, "FILAMENT_WIDTH");
		double[] light = filamentValues(lines, "FILAMENT_LIGHT");
		check(Arrays.equals(widths, Arrays.stream(APPROVED_FILAMENTS).mapToDouble(row -> row[3]).toArray())
				&& Arrays.equals(light, APPROVED_FILAMENT_LIGHT),
				"soul_lines.glsl's filaments are " + Arrays.toString(widths) + " wide, lit " + Arrays.toString(light)
						+ "; as approved, " + Arrays.deepToString(APPROVED_FILAMENTS) + ", lit "
						+ Arrays.toString(APPROVED_FILAMENT_LIGHT));
		int gate = slot("LONG_FILAMENTS");
		check(gate >= 0 && common.contains("s.longFilaments = soulValue(i, SLOT_LONG_FILAMENTS);")
				&& lines.contains("if (reach <= 0.0 || light <= 0.0 || i < 3 && s.longFilaments <= 0.0) {\n"
						+ "            continue;"),
				"the shaders are not told a soul's own view: no LONG_FILAMENTS slot that leaves its three long"
						+ " filaments out");
		check(common.contains("s.filamentsOut = soulValue(i, SLOT_FILAMENTS_OUT);")
				&& lines.contains("float reachOut = max(2.2 + 0.09 * s.crown, s.filamentsOut);"),
				"soul_lines.glsl gives up on rays that pass as far from the light's column as a long life's short"
						+ " filaments hang: FILAMENTS_OUT is not read");
		// the same threads as the pixel look's own view leaves out (SoulAscensionFx.drawLight: each that reaches the
		// ground); only souls under an open sky take this look, the camera's own too (a low ceiling's single thread stays
		// the pixel look's); its ascensions and descents alike take the own view
		String pixel = read(Path.of("src/main/java/rotp/core/subsystems/soul/client/SoulAscensionFx.java"))
				.replace("\r\n", "\n");
		check(SoulAscensionMotion.LONG_FILAMENTS == 3
				&& pixel.contains("boolean toGround = low || i < SoulAscensionMotion.LONG_FILAMENTS;\n\t\t\tif (toGround &&"
						+ " scene.ownView()) {"), "the pixel look's own view leaves out other filaments than the first three");
		String souls = read(REAL.resolve("SoulRealSouls.java")).replace("\r\n", "\n");
		check(souls.contains("boolean openSky = SoulAscensionFx.site(soul).mode() == Mode.OPEN_SKY;")
				&& souls.contains("boolean openSky = SoulDescentFx.site(body).mode() == Mode.OPEN_SKY;")
				&& occurrences(souls, "own ? shot.ownView() : shot);") == 2
				&& SoulRealClaims.choose(List.of(new SoulRealClaims.Candidate<>("own", 1.0, false, true)), true)
						.isEmpty(),
				"the realistic look takes a soul under a ceiling, or packs an ascension's or a descent's own view as"
						+ " another view");
		if (widths == null || light == null || widths.length != SoulRealLook.FILAMENTS) {
			return;
		}

		// every frame of lives from 100 to 450 ticks, and of descents: the own view differs from the others only in the
		// soul's glow, its strands (and how far down the box reaches for them) and the long filaments, and every other
		// view draws those
		Tally changed = new Tally("the soul's own view changes more than its glow, strands and long filaments");
		Tally shown = new Tally("a soul's own view draws its long filaments");
		Tally hidden = new Tally("a view other than the soul's own leaves the long filaments out");
		float[] other = new float[SoulRealLook.STRIDE];
		float[] own = new float[SoulRealLook.STRIDE];
		for (int life : LIVES) {
			for (int age = 0; age <= life; age++) {
				Shot shot = SoulRealLook.ascension(age, life - age, 0.0F);
				Vec3 soul = SoulAscensionMotion.offset(age, life, WAY, 1.0F);
				packAscent(other, soul.add(0.0, OWN_EYES, 0.0), soul, shot, life);
				packAscent(own, soul.add(0.0, OWN_EYES, 0.0), soul, shot.ownView(), life);
				compareViews(other, own, gate, "life " + life + ", age " + age, changed, shown, hidden);
			}
		}
		for (int ticks : new int[] {20, 30, 50, 80, 120}) {
			for (int tick = 0; tick <= ticks + 20; tick++) {
				Shot shot = SoulRealLook.descent(tick, ticks, 0.0F);
				SoulRealLook.pack(other, 0, 0.0F, -1.6F, 0.0F, 10.5F, 2.0F, 2.9F, 0.9F, 0.5F, shot);
				SoulRealLook.pack(own, 0, 0.0F, -1.6F, 0.0F, 10.5F, 2.0F, 2.9F, 0.9F, 0.5F, shot.ownView());
				compareViews(other, own, gate, "a descent of " + ticks + " ticks, tick " + tick, changed, shown,
						hidden);
			}
		}

		// as soul_lines.glsl draws them at age 60 of each life, all five down: from the ground round the place of death at
		// every bearing, near, at the bystander's place and far, each filament shows toward its middle, the short ones
		// near their feet too (a long life's hang farther out than its crown's height tells); from the soul's own
		// eyes, looking every way, no long filament shows, and the short ones still do toward a quarter, the middle or
		// three quarters down them (but where all of those hang within the fade near the eyes, as under a short
		// life's low crown)
		Tally missed = new Tally("a view other than the soul's own misses a filament");
		Tally ownLong = new Tally("a soul's own view shows a long filament");
		Tally ownShort = new Tally("a soul's own view loses a short filament");
		for (int life : LIVES) {
			int age = 60;
			Shot shot = SoulRealLook.ascension(age, life - age, 0.0F);
			Vec3 soul = SoulAscensionMotion.offset(age, life, WAY, 1.0F);
			for (int bearing = 0; bearing < 360; bearing += 15) {
				for (double out : new double[] {3.0, 10.44, 19.0}) {
					double a = Math.toRadians(bearing);
					Vec3 eye = new Vec3(out * Math.cos(a), 1.62, out * Math.sin(a));
					packAscent(other, eye, soul, shot, life);
					for (int i = 0; i < SoulRealLook.FILAMENTS; i++) {
						for (double down : i < 3 ? new double[] {0.5} : new double[] {0.5, 0.85}) {
							double g = filamentGlow(other, gate, widths, light, i,
									filamentAt(i, life, down).subtract(eye));
							if (g <= 1.0E-4) {
								missed.add("filament " + i + " " + down + " down it from bearing " + bearing + ", "
										+ out + " blocks out, life " + life + " ("
										+ String.format(Locale.ROOT, "%.4f", g) + ")");
							}
						}
					}
				}
			}
			Vec3 eyes = soul.add(0.0, OWN_EYES, 0.0);
			packAscent(own, eyes, soul, shot.ownView(), life);
			for (int i = 0; i < SoulRealLook.FILAMENTS; i++) {
				double g = filamentGlow(own, gate, widths, light, i, filamentMiddle(i, life).subtract(eyes));
				if (i >= 3) {
					double most = 0.0;
					double farthest = 0.0;
					for (double down : new double[] {0.25, 0.5, 0.75}) {
						Vec3 at = filamentAt(i, life, down).subtract(eyes);
						most = Math.max(most, filamentGlow(own, gate, widths, light, i, at));
						farthest = Math.max(farthest, at.length());
					}
					if (most <= 1.0E-4 && farthest > SoulAscensionMotion.NEAR_EYE_FULL) {
						ownShort.add("filament " + i + ", life " + life);
					}
					continue;
				}
				if (g > 0.0) {
					ownLong.add("filament " + i + " toward its middle, life " + life + " ("
							+ String.format(Locale.ROOT, "%.3f", g) + ")");
				}
				for (int yaw = 0; yaw < 360; yaw += 15) {
					for (int pitch = -75; pitch <= 75; pitch += 15) {
						double y = Math.toRadians(yaw);
						double p = Math.toRadians(pitch);
						Vec3 d = new Vec3(Math.cos(p) * Math.cos(y), Math.sin(p), Math.cos(p) * Math.sin(y));
						if (filamentGlow(own, gate, widths, light, i, d) > 0.0) {
							ownLong.add("filament " + i + " looking " + yaw + " degrees round, " + pitch + " up, life "
									+ life);
						}
					}
				}
			}
		}
		for (Tally t : List.of(changed, shown, hidden, missed, ownLong, ownShort)) {
			check(t.count == 0, t.what + " in " + t.count + " cases, first " + t.first);
		}
	}

	private static void compareViews(float[] other, float[] own, int gate, String when, Tally changed, Tally shown,
			Tally hidden) {
		for (int k = 0; k < SoulRealLook.STRIDE; k++) {
			if (k != Slot.GLOW && k != Slot.WISPS && k != gate && !(k == Slot.LOW && other[Slot.WISPS] > 0.0F)
					&& Float.floatToIntBits(own[k]) != Float.floatToIntBits(other[k])) {
				changed.add("slot " + k + " at " + when + ": " + own[k] + ", not " + other[k]);
			}
		}
		for (int i = 0; i < 3; i++) {
			if (other[Slot.REACH + i] > 0.0F && other[Slot.FILAMENT] > 0.0F) {
				if (gate >= 0 && other[gate] <= 0.0F) {
					hidden.add("filament " + i + " at " + when);
				}
				if (gate < 0 || own[gate] > 0.0F) {
					shown.add("filament " + i + " at " + when);
				}
			}
		}
	}

	/** Faults of one kind: how many and the first. */
	private static final class Tally {
		final String what;
		int count;
		String first;

		Tally(String what) {
			this.what = what;
		}

		void add(String example) {
			if (count++ == 0) {
				first = example;
			}
		}
	}

	private static int slot(String name) {
		for (int i = 0; i < Slot.NAMES.length; i++) {
			if (Slot.NAMES[i].equals(name)) {
				return Slot.VALUES[i];
			}
		}
		return -1;
	}


	private static int occurrences(String text, String part) {
		int count = 0;
		for (int at = text.indexOf(part); at >= 0; at = text.indexOf(part, at + part.length())) {
			count++;
		}
		return count;
	}

	private static double[] filamentValues(String lines, String name) {
		Matcher m = Pattern.compile("const float " + name + "\\[5\\] = float\\[5\\]\\(([^)]*)\\);").matcher(lines);
		return m.find() ? Arrays.stream(m.group(1).split(",")).mapToDouble(v -> Double.parseDouble(v.trim())).toArray()
				: null;
	}

	// a filament of the ascension of a soul of {@code life} ticks toward WAY, from the place of death
	private static Vec3 filamentMiddle(int i, int life) {
		return filamentAt(i, life, 0.5);
	}

	// how far down it from its top
	private static Vec3 filamentAt(int i, int life, double down) {
		SoulAscensionMotion.Span span = SoulAscensionMotion.span(life);
		SoulAscensionMotion.Line line = SoulAscensionMotion.filament(i, WAY, 1.0F, span.crownUp(), 1.0, span);
		return line.top().add(line.foot().subtract(line.top()).scale(down));
	}

	/**
	 * soul_lines.glsl filaments() for filament {@code i} of a packed soul along a ray from the camera (the world's
	 * directions), with nothing in front of it or behind, before the noise breaks it; the long filaments left out where the
	 * packed LONG_FILAMENTS ({@code gate}, none without the slot) is 0.
	 */
	private static double filamentGlow(float[] s, int gate, double[] widths, double[] light, int i, Vec3 ray) {
		double crown = s[Slot.CROWN];
		if (s[Slot.FILAMENT] <= 0.0F) {
			return 0.0;
		}
		double[] eye = turned(s, axis(s).reverse());
		Vec3 eyeAt = new Vec3(eye[0], eye[1], eye[2]);
		double[] d = turned(s, ray.normalize());
		Vec3 along = new Vec3(d[0], d[1], d[2]);
		// pastBeam(): where the ray passes the light's column
		Vec3 beam = new Vec3(s[Slot.BEAM], s[Slot.BEAM + 1], 0.0);
		Vec3 fromFoot = eyeAt.subtract(s[Slot.BEAM_FOOT], s[Slot.BEAM_FOOT + 1], 0.0);
		Vec3 dAcross = along.subtract(beam.scale(along.dot(beam)));
		Vec3 fromAcross = fromFoot.subtract(beam.scale(fromFoot.dot(beam)));
		double tBeam = Math.max(-fromAcross.dot(dAcross) / Math.max(dAcross.lengthSqr(), 1.0E-8), 0.0);
		double reachOut = Math.max(2.2 + 0.09 * crown, s[Slot.FILAMENTS_OUT]);
		double far = fromFoot.length() + crown + reachOut;
		if (fromAcross.add(dAcross.scale(tBeam)).length() > reachOut + 3.0 * Math.max(0.15, 1.2 * PIXEL_ANGLE * far)) {
			return 0.0;
		}
		double reach = s[Slot.REACH + i];
		double strength = light[i] * s[Slot.FILAMENT];
		if (reach <= 0.0 || strength <= 0.0 || i < 3 && gate >= 0 && s[gate] <= 0.0F) {
			return 0.0;
		}
		int slot = Slot.FILAMENTS + 6 * i;
		double[] from = {s[slot], s[slot + 1], s[slot + 2]};
		double[] u = {s[slot + 3] - from[0], s[slot + 4] - from[1], s[slot + 5] - from[2]};
		double top = from[1];
		double bottomY = top + u[1] * reach;
		bottomY += (top - bottomY) * s[Slot.RETRACT];
		double uu = dot(u, u);
		double[] w0 = {eye[0] - from[0], eye[1] - from[1], eye[2] - from[2]};
		double b = dot(d, u);
		double dd = dot(d, d);
		double dw = dot(d, w0);
		double e = dot(w0, u);
		double den = Math.max(dd * uu - b * b, 1.0E-9);
		double tr = (b * e - uu * dw) / den;
		double sl = Mth.clamp((dd * e - b * dw) / den, 0.0, 1.0);
		double[] gap = new double[3];
		for (int k = 0; k < 3; k++) {
			gap[k] = eye[k] + d[k] * tr - (from[k] + u[k] * sl);
		}
		double dist = Math.sqrt(dot(gap, gap));
		double half = 0.5 * widths[i] * 0.35 * (1.0 + 1.2 * sl);
		double wide = Math.max(half, PIXEL_ANGLE * Math.max(tr, 0.05) * 1.2);
		double y = from[1] + u[1] * sl;
		double taper = smoothstep(bottomY, bottomY + 1.5, y) * (1.0 - smoothstep(top - 0.9, top + 0.05, y));
		double shown = s[Slot.SLANT] > 0.0F ? SoulAscensionMotion.nearEyeFade(tr) : 1.0;
		return tr > 0.05 ? strength * (half / wide) * Math.exp(-(dist / wide) * (dist / wide)) * taper * shown : 0.0;
	}

	private static double smoothstep(double e0, double e1, double x) {
		double t = Mth.clamp((x - e0) / (e1 - e0), 0.0, 1.0);
		return t * t * (3.0 - 2.0 * t);
	}

	private static void fallback() {
		// a program that does not compile: the ones built before it go, none is kept
		List<String> deleted = new ArrayList<>();
		List<String> made = new ArrayList<>();
		String driverLog = "post pass shader volume volume.fsh does not compile: 0(41) : error C1503: undefined variable"
				+ " \"g\"\n0(42) : error C1503: undefined variable \"h\"\n";
		RuntimeException thrown = null;
		try {
			SoulRealState.allOrNone(SoulRealGpu.PROGRAMS, name -> {
				if (name.equals("volume")) {
					throw new IllegalStateException(driverLog);
				}
				made.add(name);
				return name;
			}, deleted::add);
		}
		catch (IllegalStateException e) {
			thrown = e;
		}
		check(thrown != null && made.equals(List.of("shape", "light")) && deleted.equals(made),
				"a program that does not compile left " + made + " built and " + deleted + " deleted (thrown: " + thrown
						+ "); every one built before it goes, and the failure is passed on");

		// its failure: one line, the objects released, every soul back to the pixel look until a reload
		SoulRealState state = new SoulRealState();
		List<String> log = new ArrayList<>();
		int[] released = new int[1];
		Runnable release = () -> released[0]++;
		boolean built = state.attempt("building the programs", () -> {
			throw new IllegalStateException(driverLog);
		}, log::add, release);
		check(!built && !state.usable() && released[0] == 1 && log.size() == 1,
				"a program that does not build: ran " + built + ", usable " + state.usable() + ", released " + released[0]
						+ " times, " + log.size() + " lines logged; expected false, false, once, one line");
		String line = log.isEmpty() ? "" : log.get(0);
		check(line.equals("Realistic soul clouds: building the programs failed (post pass shader volume volume.fsh does not"
				+ " compile: 0(41) : error C1503: undefined variable \"g\"); every soul takes the pixel look until the"
				+ " resources reload."), "the failure's line is: " + line);
		List<SoulRealClaims.Candidate<String>> souls = List.of(new SoulRealClaims.Candidate<>("near", 5.0, true, false));
		check(SoulRealClaims.choose(souls, state.usable()).isEmpty(), "after a failure a soul is still drawn as a volume");

		// later failures before the reload: nothing runs, nothing more is logged, however many frames
		boolean[] ran = new boolean[1];
		for (int frame = 0; frame < 100; frame++) {
			state.attempt("drawing the clouds", () -> ran[0] = true, log::add, release);
			state.fail("drawing the clouds", new RuntimeException("GL error 0x502"), log::add, release);
			state.settle(true, true, false, null, log::add, release);
		}
		check(!ran[0] && log.size() == 1 && state.failures() == 101,
				"after the first failure the pass ran " + ran[0] + " and " + log.size() + " lines were logged over "
						+ state.failures() + " failures; nothing runs and one line in all");

		// a reload tries again
		state.reset();
		check(state.usable() && state.attempt("building the programs", () -> {}, log::add, release)
				&& SoulRealClaims.choose(souls, state.usable()).equals(List.of("near")),
				"after a reload the clouds are not tried again");

		// a release that throws (a lost context) is not passed on
		SoulRealState lost = new SoulRealState();
		lost.fail("making the targets", null, log::add, () -> {
			throw new IllegalStateException("no context");
		});
		check(!lost.usable() && log.get(log.size() - 1).equals(
				"Realistic soul clouds: making the targets failed; every soul takes the pixel look until the resources reload."),
				"a failure without a cause logs " + log.get(log.size() - 1));

		// frames drawn without the pass while its souls lost their pixel look: the second in a row fails it
		SoulRealState frames = new SoulRealState();
		List<String> framesLog = new ArrayList<>();
		frames.settle(true, true, false, null, framesLog::add, release);
		frames.settle(true, false, false, null, framesLog::add, release);
		frames.settle(false, true, false, null, framesLog::add, release);
		frames.settle(true, true, true, null, framesLog::add, release);
		check(frames.usable() && framesLog.isEmpty(), "one frame without the pass (then a frame with no level drawn, one"
				+ " with no soul, one drawn) already failed the clouds");
		frames.settle(true, true, false, null, framesLog::add, release);
		frames.settle(true, false, false, null, framesLog::add, release);
		frames.settle(true, true, false, "no copy of the scene's depth", framesLog::add, release);
		check(!frames.usable() && framesLog.equals(List.of("Realistic soul clouds: drawing the clouds failed ("
				+ SoulRealState.LOST_LIMIT + " frames in a row went without them: no copy of the scene's depth); every soul takes"
				+ " the pixel look until the resources reload.")), "two frames in a row drawn without the pass logged " + framesLog
						+ " and left the clouds usable " + frames.usable());

		check(SoulRealState.firstLine("post pass shader x does not compile:\n0(3) : error C0000: syntax error\nmore")
				.equals("post pass shader x does not compile: 0(3) : error C0000: syntax error"),
				"a driver log's error on its second line is not kept");
		check(SoulRealState.line("drawing the clouds", new NullPointerException("pass")).contains("(NullPointerException: pass)"),
				"an exception's kind is not named in its line");
	}

	private static void claims() throws IOException {
		// a soul handed to the pass is not drawn in its pixel look too: neither by its renderer nor as the camera's own
		Path client = Path.of("src/main/java/rotp/core/subsystems/soul/client");
		String renderer = read(client.resolve("SoulRenderer.java")).replace("\r\n", "\n");
		String fx = read(client.resolve("SoulAscensionFx.java")).replace("\r\n", "\n");
		check(renderer.contains("if (!SoulRealFx.claims(soulEntity)) {\n\t\t\t\tSoulAscensionFx.render(soulEntity,"),
				"SoulRenderer draws the pixel look of a soul the realistic pass draws");
		check(fx.contains("|| soul.isInvisibleTo(minecraft.player) || SoulRealFx.claims(soul)) {\n\t\t\treturn;"),
				"the camera's own soul is drawn in its pixel look while the realistic pass draws it");
		// a descent the pass draws keeps its forms from the pixel look's code, and only them
		String descent = read(client.resolve("SoulDescentClient.java")).replace("\r\n", "\n");
		check(descent.contains("private static boolean realisticReady() {\n\t\treturn pixelReady() && SoulRealFx.ready();"),
				"a descent never takes the realistic look, or takes it without the pixel look's forms");
		check(descent.contains("if (!SoulRealFx.claims(shot.body())) {\n\t\t\t\tpixel.add(shot);")
				&& descent.contains("for (SoulDescentFx.Shot shot : pixel) {\n\t\t\t\tSoulDescentFx.drawLight(")
				&& descent.contains("for (SoulDescentFx.Shot shot : pixel) {\n\t\t\t\tSoulDescentFx.drawCloudGlow(")
				&& descent.contains("for (SoulDescentFx.Shot shot : pixel) {\n\t\t\t\tbuffers.endBatch(SoulDescentFx.drawClouds("),
				"SoulDescentClient draws the pixel clouds and light of a descent the realistic pass draws");

		List<SoulRealClaims.Candidate<String>> candidates = List.of(
				new SoulRealClaims.Candidate<>("far", 40.0, true, false),
				new SoulRealClaims.Candidate<>("beyond", SoulRealLook.MAX_DISTANCE + 1.0, true, false),
				new SoulRealClaims.Candidate<>("ceiling", 3.0, false, false),
				new SoulRealClaims.Candidate<>("near", 8.0, true, false),
				new SoulRealClaims.Candidate<>("own", 30.0, true, true),
				new SoulRealClaims.Candidate<>("middle", 20.0, true, false));
		List<String> chosen = SoulRealClaims.choose(candidates, true);
		check(chosen.equals(List.of("own", "near")), "the souls drawn as volumes are " + chosen
				+ "; the camera's own first, then the nearest under an open sky, two at most");
		List<String> others = SoulRealClaims.choose(candidates.subList(0, 4), true);
		check(others.equals(List.of("near", "far")), "without the camera's own soul the volumes are " + others
				+ "; the two nearest under an open sky within " + SoulRealLook.MAX_DISTANCE + " blocks");
		check(SoulRealLook.MAX_VOLUMES == 2 && SoulRealLook.MAX_DISTANCE == 64.0,
				"volumes " + SoulRealLook.MAX_VOLUMES + " within " + SoulRealLook.MAX_DISTANCE + "; two within 64");
	}

	private static void reach() {
		// at frame start, before the frame's camera is placed: every soul it may have in reach, however many, with room
		// for a camera behind the eyes
		List<SoulRealClaims.Candidate<String>> candidates = List.of(
				new SoulRealClaims.Candidate<>("a", 10.0, true, false),
				new SoulRealClaims.Candidate<>("b", 20.0, true, false),
				new SoulRealClaims.Candidate<>("c", 30.0, true, false),
				new SoulRealClaims.Candidate<>("behind the eyes", SoulRealLook.MAX_DISTANCE + 4.0, true, false),
				new SoulRealClaims.Candidate<>("beyond", SoulRealLook.MAX_DISTANCE + SoulRealClaims.REACH_SLACK + 1.0, true,
						false),
				new SoulRealClaims.Candidate<>("ceiling", 3.0, false, false),
				new SoulRealClaims.Candidate<>("own", 500.0, true, true));
		List<String> reached = new ArrayList<>();
		for (SoulRealClaims.Candidate<String> c : SoulRealClaims.inReach(candidates, true)) {
			reached.add(c.soul());
		}
		check(reached.equals(List.of("a", "b", "c", "behind the eyes", "own")), "the souls in reach at frame start are "
				+ reached + "; every one that may take the look within " + SoulRealLook.MAX_DISTANCE + " blocks and "
				+ SoulRealClaims.REACH_SLACK + " more, and the camera's own");
		check(SoulRealClaims.inReach(candidates, false).isEmpty(), "after a failure souls are still found in reach");
	}

	/** A soul in reach at frame start, standing on the ground 1.6 under the camera's eyes. */
	private record Soul(String name, Vec3 at) implements SoulRealSouls.Volume {
		Soul(String name, double x, double z) {
			this(name, new Vec3(x, -1.6, z));
		}

		@Override
		public Object key() {
			return name;
		}

		@Override
		public UUID id() {
			return UUID.nameUUIDFromBytes(name.getBytes(StandardCharsets.UTF_8));
		}

		@Override
		public Vec3 position() {
			return at;
		}

		@Override
		public AABB bounds() {
			return SoulRealLook.bounds(at.x, at.y, at.z, 10.0, 0.9);
		}

		@Override
		public float seed() {
			return 0.5F;
		}

		@Override
		public void pack(float[] out, int base, Vec3 camera, DeltaTracker timer) {
			// not drawn here
		}
	}

	private static void seen() throws IOException {
		// the frame's camera at the origin, looking along -z, 70 degrees high on a 16:9 frame
		Matrix4f projection = new Matrix4f().perspective((float) Math.toRadians(70.0), 16.0F / 9.0F, 0.05F, 1024.0F);
		Frustum frustum = new Frustum(new Matrix4f(), projection);
		frustum.prepare(0.0, 0.0, 0.0);
		float span = SoulRealSouls.frameSpan(projection);
		near("the frame's height a block away", span, (float) (2.0 * Math.tan(Math.toRadians(35.0))));

		// a soul whose bloom alone reaches into the frame: two blocks past its right edge, 30 blocks ahead
		double tanHalf = 16.0 / 9.0 * Math.tan(Math.toRadians(35.0));
		Vec3 out = new Vec3(1.0, 0.0, tanHalf).normalize();
		Vec3 edge = new Vec3(30.0 * tanHalf, 0.0, -30.0);
		AABB justOut = cube(edge.add(out.scale(out.x + out.z + 2.0)));
		AABB farOut = cube(edge.add(out.scale(out.x + out.z + 30.0)));
		double d = justOut.getCenter().length();
		check(!SoulRealSouls.seen(frustum, justOut, d, 0.0F) && SoulRealSouls.seen(frustum, justOut, d, span),
				"a soul out of the frame whose bloom reaches into it is left out, or one out of it without a bloom is drawn");
		check(!SoulRealSouls.seen(frustum, farOut, farOut.getCenter().length(), span),
				"a soul well out of the frame is drawn as a volume");

		// two souls just behind the camera and a third ahead: the third is drawn, the two nearest keep their pixel look
		List<String> chosen = chosen(frustum, span, Vec3.ZERO, List.of(
				new SoulRealClaims.Candidate<>(new Soul("behind", 3.0, 22.0), 22.0, true, false),
				new SoulRealClaims.Candidate<>(new Soul("behind too", -4.0, 24.0), 24.0, true, false),
				new SoulRealClaims.Candidate<>(new Soul("ceiling", 5.0, -20.0), 20.0, false, false),
				new SoulRealClaims.Candidate<>(new Soul("ahead", 0.0, -40.0), 40.0, true, false)));
		check(chosen.equals(List.of("ahead")), "with two souls just behind the camera and one ahead the volumes are " + chosen
				+ "; the one ahead alone");
		// the camera's own soul is drawn wherever it stands
		chosen = chosen(frustum, span, Vec3.ZERO, List.of(
				new SoulRealClaims.Candidate<>(new Soul("behind", 3.0, 22.0), 22.0, true, false),
				new SoulRealClaims.Candidate<>(new Soul("own", 0.0, 1.0), 1.0, true, true),
				new SoulRealClaims.Candidate<>(new Soul("ahead", 0.0, -40.0), 40.0, true, false)));
		check(chosen.equals(List.of("own", "ahead")), "with the camera's own soul the volumes are " + chosen
				+ "; its own, then the one ahead");
		// distances from the frame's camera, not from the eyes at frame start (a camera moved since, or put elsewhere)
		chosen = chosen(frustum, span, Vec3.ZERO, List.of(
				new SoulRealClaims.Candidate<>(new Soul("left behind", 0.0, -70.0), 10.0, true, false),
				new SoulRealClaims.Candidate<>(new Soul("come near", 0.0, -30.0), SoulRealLook.MAX_DISTANCE + 6.0, true,
						false)));
		check(chosen.equals(List.of("come near")), "the volumes chosen by the frame's camera are " + chosen
				+ "; the soul 30 blocks from it, not the one 70 away that was near the eyes at frame start");
		// in the game: the souls in reach at frame start, chosen from after the sky by the frame's camera
		String fx = read(REAL.resolve("SoulRealFx.java")).replace("\r\n", "\n");
		check(fx.contains("SoulRealClaims.inReach(candidates, STATE.usable());")
				&& fx.contains("if (stage == RenderLevelStageEvent.Stage.AFTER_SKY) {\n\t\t\tchoose(event);\n\t\t\treturn;")
				&& fx.contains("SoulRealSouls.seenFrom(REACHED,\n\t\t\t\tevent.getCamera().getPosition(), event.getFrustum(),"
						+ " SoulRealSouls.frameSpan(event.getProjectionMatrix()));"),
				"the souls drawn are not chosen after the sky by the frame's camera from those in reach at frame start");
	}

	private static List<String> chosen(Frustum frustum, float span, Vec3 camera,
			List<SoulRealClaims.Candidate<SoulRealSouls.Volume>> reached) {
		List<String> names = new ArrayList<>();
		for (SoulRealSouls.Volume volume : SoulRealClaims.choose(SoulRealSouls.seenFrom(reached, camera, frustum, span),
				true)) {
			names.add((String) volume.key());
		}
		return names;
	}

	private static AABB cube(Vec3 centre) {
		return new AABB(centre.x - 1.0, centre.y - 1.0, centre.z - 1.0, centre.x + 1.0, centre.y + 1.0, centre.z + 1.0);
	}

	private static void bounds() throws IOException {
		// the box and the light on the ground as the shaders draw them (its middle and the box's foot are packed)
		String common = read(SHADERS.resolve("include/soul_common.glsl"));
		String composite = read(SHADERS.resolve("composite.fsh"));
		check(constant(common, "BOX_R") == SoulRealLook.BOX_R && constant(common, "BOX_ABOVE") == SoulRealLook.BOX_ABOVE
				&& constant(common, "BASE_BELOW") == 1.3
				&& constant(composite, "GROUND_RADIUS") == SoulRealLook.GROUND_RADIUS
				&& composite.contains("vec3 lv = s.groundAt - surface.xyz;"),
				"the bounds' box or ground light is not the shaders'");
		// everything a descent draws lies in its bounds: the box, the ground light round its axis, a tall soul's glow
		double crown = 12.0;
		AABB b = SoulRealLook.bounds(10.0, 64.0, -5.0, crown, 0.9);
		check(b.minX <= 10.0 - SoulRealLook.BOX_R && b.maxX >= 10.0 + SoulRealLook.BOX_R
				&& b.minZ <= -5.0 - SoulRealLook.BOX_R && b.maxZ >= -5.0 + SoulRealLook.BOX_R
				&& b.minY <= 64.0 + SoulRealLook.GROUND_UP - SoulRealLook.GROUND_RADIUS
				&& b.minY <= 64.0 + crown - SoulRealLook.BOX_BELOW - 0.5 && b.maxY >= 64.0 + crown + SoulRealLook.BOX_ABOVE,
				"a soul's bounds " + b + " leave out part of its box or of its light on the ground");
		AABB tall = SoulRealLook.bounds(0.0, 0.0, 0.0, crown, 3.0);
		check(tall.maxY >= crown + 3.0 + 3.0 * 0.55, "a tall soul's glow over the crown is out of its bounds " + tall);
		ascentBounds();
	}

	private static void ascentBounds() {
		// an ascending soul's cloud, its strands and the walls beside its path (at their heights under its crown) lie
		// in the box the shaders march, and that box, its filaments, the light on the ground round the place of death
		// and the soul's glow in its bounds, whichever way it takes, whatever its life
		float[] s = new float[SoulRealLook.STRIDE];
		for (int l = 0; l < SPANNED.length; l++) {
			for (int turn = 0; turn < 360; turn += 30) {
				for (int age : SPANNED_AGES[l]) {
					ascentInBounds(s, SPANNED[l], turn, age);
				}
			}
		}
	}

	private static void ascentInBounds(float[] s, int life, int turn, int age) {
		SoulAscensionMotion.Span span = SoulAscensionMotion.span(life);
		double crown = span.crownUp();
		Vec3 soul = SoulAscensionMotion.offset(age, life, turn, 1.0F);
		Shot shot = SoulRealLook.ascension(age, life - age, 0.0F);
		SoulRealLook.pack(s, 0, new SoulRealLook.Ascent(Vec3.ZERO, turn, 1.0F, span, crown, soul), 0.9, 0.375F, shot);
		AABB bounds = SoulRealLook.bounds(Vec3.ZERO, turn, 1.0F, span, crown, soul);
		String when = "a soul of " + life + " ticks toward " + turn + " at tick " + age;
		for (int i = 0; i < 72; i++) {
			double x = SoulRealLook.BOX_R * Math.cos(Math.toRadians(5.0 * i));
			double z = SoulRealLook.BOX_R * Math.sin(Math.toRadians(5.0 * i));
			for (double y : new double[] {s[Slot.LOW], crown + SoulRealLook.BOX_ABOVE}) {
				Vec3 corner = axis(s).add(world(s, new double[] {x, y, z}));
				check(bounds.contains(corner), "a soul's box reaches " + corner + ", out of its bounds " + bounds + " "
						+ when);
			}
			double ground = SoulRealLook.GROUND_RADIUS;
			check(bounds.contains(ground * Math.cos(Math.toRadians(5.0 * i)), 0.0,
					ground * Math.sin(Math.toRadians(5.0 * i))), "the light on the ground is out of the bounds "
							+ bounds);
		}
		check(bounds.contains(soul.add(0.0, 0.9 + 3.0 * 0.55, 0.0)), "a soul's glow is out of its bounds " + bounds
				+ " " + when);
		for (int i = 0; i < SoulRealLook.FILAMENTS; i++) {
			SoulAscensionMotion.Line line = SoulAscensionMotion.filament(i, turn, 1.0F, crown, 1.0, span);
			check(bounds.contains(line.top()) && bounds.contains(line.foot()), "filament " + i + " of " + when
					+ " runs from " + line.top() + " to " + line.foot() + ", out of its bounds " + bounds);
		}
		if (shot.wisps() > 0.0F) {
			for (int i = 0; i <= 10; i++) {
				inBox(s, SoulAscensionMotion.strand(i % 2, i / 10.0, age, turn, 1.0F, span), 0.6, "a strand " + when);
			}
		}
		if (shot.skirt() > 0.0F) {
			for (double up : new double[] {3.6, 5.4, 7.8}) {
				double high = up * crown / 10.5;
				inBox(s, SoulAscensionMotion.beside(high, 3.4, turn, 1.0F, span), 1.05, "a wall " + when);
				inBox(s, SoulAscensionMotion.beside(high, -3.4, turn, 1.0F, span), 1.05, "a wall " + when);
			}
		}
	}

	// both hang level: they reach out as far as radius, and little lower than their middle
	private static void inBox(float[] s, Vec3 point, double radius, String what) {
		double[] p = turned(s, point.subtract(axis(s)));
		check(Math.hypot(p[0], p[2]) + radius <= SoulRealLook.BOX_R && p[1] - 0.5 * radius >= s[Slot.LOW]
				&& p[1] + radius <= s[Slot.CROWN] + SoulRealLook.BOX_ABOVE, what + " at " + point
						+ " is out of the box from " + s[Slot.LOW] + " up");
	}

	private static double constant(String source, String name) {
		Matcher m = Pattern.compile("const float " + name + " = ([0-9.]+);").matcher(source);
		return m.find() ? Double.parseDouble(m.group(1)) : Double.NaN;
	}

	private static void history() throws IOException {
		// the time blend takes the last frame's result only into the next frame, with the same souls in the same slots
		SoulRealHistory history = new SoulRealHistory();
		UUID a = new UUID(1L, 2L);
		UUID b = new UUID(3L, 4L);
		check(!history.continues(List.of(a), 1), "the first frame drawn blends in a history it never had");
		history.drawn(List.of(a, b), 7);
		check(history.continues(List.of(a, b), 8), "the frame after one drawn with the same souls leaves its history out");
		check(!history.continues(List.of(a, b), 9) && !history.continues(List.of(b, a), 8)
				&& !history.continues(List.of(a), 8),
				"a frame after a gap, or with the souls swapped or one gone, blends in the last frame's history");
		history.forget();
		check(!history.continues(List.of(a, b), 8) && history.size() == 0,
				"a forgotten history is blended in, or still holds " + history.size() + " souls");
		// forgotten on leaving the world and on release, and held by UUID: no entity, and so no level, outlives them
		String fx = read(REAL.resolve("SoulRealFx.java")).replace("\r\n", "\n");
		check(fx.contains("public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {\n\t\tCLAIMED.clear();"
				+ "\n\t\tREACHED.clear();\n\t\tHISTORY.forget();")
				&& fx.contains("private static void releaseAll() {\n\t\tCLAIMED.clear();\n\t\tREACHED.clear();\n\t\tHISTORY.forget();")
				&& !fx.contains("List<Object>"),
				"leaving the world or releasing the pass keeps the souls of its last frames");
	}

	private static void marching() throws IOException {
		// two clouds on one ray go over each other nearest first on it: their slots go by their souls' distance
		String cloud = read(SHADERS.resolve("include/soul_cloud.glsl")).replace("\r\n", "\n");
		String volume = read(SHADERS.resolve("volume.fsh")).replace("\r\n", "\n");
		check(cloud.contains("if (rho.x > 1.0e-4) {\n                    first = min(first, t);")
				&& cloud.contains("return Marched(l, alpha, air, front, first < NO_SURFACE ? first : beam.y);")
				&& volume.contains("if (Souls == 2 && m[1].at < m[0].at) {\n        Marched nearer = m[1];\n"
						+ "        m[1] = m[0];\n        m[0] = nearer;"),
				"two clouds on one ray are laid over each other in the order of their slots, not nearest first");
		// out of the skirt's ring or under its hem the march skips: its profile there is 0, not a distance
		String shape = read(SHADERS.resolve("include/soul_shape.glsl")).replace("\r\n", "\n");
		check(shape.contains("float beyond = max(abs(g.r - 0.5 * (SKIRT_IN + SKIRT_OUT)) - 0.5 * (SKIRT_OUT - SKIRT_IN),\n"
				+ "                s.crown - SKIRT_DOWN - p.y);\n")
				&& shape.contains("d = max(d, beyond > 0.0 ? -beyond : 0.5 * skirtAt(s, g, p.y).x);")
				&& shape.contains("d = max(d, past > 0.0 ? -SLOPE * past : 0.5 * max(wallsAt(s, q).x, 0.0));")
				&& cloud.contains("int steps = s.slant > 0.0 ? MAX_STEPS_ALONG_PATH : MAX_STEPS;"),
				"the bound under the ring is 0 below the skirt's hem or outside an ascension's walls, so the march runs out"
						+ " of steps before the ring");
	}

	private static void frames() throws IOException {
		// the targets are remade, in a saved step, only when the frame's size or the march's divisor changed
		SoulRealGpu gpu = new SoulRealGpu();
		gpu.width = 1920;
		gpu.height = 1080;
		gpu.divisor = 2;
		check(!gpu.sized(1920, 1080, 2), "a pass with no targets counts as sized");
		gpu.copyFbo = 7;
		check(gpu.sized(1920, 1080, 2) && !gpu.sized(1920, 1080, 3) && !gpu.sized(1280, 1080, 2)
				&& !gpu.sized(1920, 720, 2), "the targets count as sized for another frame size or divisor, or not for"
						+ " their own");
		String fx = read(REAL.resolve("SoulRealFx.java")).replace("\r\n", "\n");
		check(fx.contains("if (GPU.sized(width, height, divisor(height))\n\t\t\t\t|| attempt(\"making the targets\","
				+ " () -> PostFxGl.saving(() -> size(width, height)))) {"),
				"each frame start saves and puts back the GL state round targets that are already made");
		// a timed frame takes a free slot of the ring; while the GPU is behind, the frame goes untimed
		String timer = read(REAL.resolve("SoulRealTimer.java")).replace("\r\n", "\n");
		check(timer.contains("boolean begin() {\n\t\tif (issued[next]) {\n\t\t\treturn false;\n\t\t}")
				&& fx.contains("boolean timed = TIMER.begin();") && fx.contains("if (timed) {\n\t\t\tTIMER.end("),
				"a frame's timing is issued over a slot whose time the GPU has yet to give");
	}

	private static void budget() {
		near("the budget at 1920x1080", SoulRealLook.budgetMs(1920, 1080), 1.0F);
		near("the budget at 1280x720", SoulRealLook.budgetMs(1280, 720), 1.0F);
		near("the budget at 2560x1440", SoulRealLook.budgetMs(2560, 1440), 1.3387097F);
		near("the budget at 3840x2400", SoulRealLook.budgetMs(3840, 2400), 2.5F);
		check(SoulRealLook.volumeDivisor(1080, 0) == 2 && SoulRealLook.volumeDivisor(1799, 1) == 3
				&& SoulRealLook.volumeDivisor(2400, 0) == 3 && SoulRealLook.volumeDivisor(2400, 2) == 5
				&& SoulRealLook.volumeDivisor(2400, 7) == 5, "the volume's divisors are "
						+ SoulRealLook.volumeDivisor(1080, 0) + ", " + SoulRealLook.volumeDivisor(1799, 1) + ", "
						+ SoulRealLook.volumeDivisor(2400, 0) + ", " + SoulRealLook.volumeDivisor(2400, 2) + ", "
						+ SoulRealLook.volumeDivisor(2400, 7) + "; expected 2, 3, 3, 5, 5");

		SoulRealBudget b = new SoulRealBudget();
		int changedAt = -1;
		for (int frame = 1; frame <= SoulRealBudget.OVER_FRAMES; frame++) {
			if (b.measured(1.2F, 1920, 1080, 2)) {
				changedAt = frame;
			}
		}
		check(changedAt == SoulRealBudget.OVER_FRAMES && b.step() == 1,
				"30 frames over budget stepped at frame " + changedAt + " to step " + b.step() + "; at the 30th to 1");
		for (int frame = 0; frame < 3 * SoulRealBudget.OVER_FRAMES; frame++) {
			b.measured(1.2F, 1920, 1080, 3);
		}
		check(b.step() == SoulRealLook.MAX_STEP, "a GPU still over budget is at step " + b.step() + "; it stays at "
				+ SoulRealLook.MAX_STEP);
		for (int frame = 0; frame < SoulRealBudget.UNDER_FRAMES - 1; frame++) {
			b.measured(0.5F, 1920, 1080, 4);
		}
		b.measured(0.8F, 1920, 1080, 4);
		b.measured(0.5F, 1920, 1080, 4);
		check(b.step() == SoulRealLook.MAX_STEP, "a frame between 0.6 and 1 of the budget did not start the count again");
		for (int frame = 0; frame < SoulRealBudget.UNDER_FRAMES; frame++) {
			b.measured(0.5F, 1920, 1080, 4);
		}
		check(b.step() == SoulRealLook.MAX_STEP - 1, "120 frames under 0.6 of the budget left step " + b.step()
				+ "; one step finer");
		String episode = b.endEpisode();
		check(episode != null && episode.contains(" frames, GPU ") && episode.contains(" p95, ")
				&& episode.contains("at 1920x1080, volume 1/4") && b.frames() == 0 && b.endEpisode() == null,
				"the episode's line is " + episode);
		check(b.debugLine(2).startsWith("Soul clouds: 2 drawn, 0.50 ms GPU (budget 1.00), volume 1/4, step 1"),
				"the F3 line is " + b.debugLine(2));
	}

	private static String read(Path file) throws IOException {
		return Files.readString(file, StandardCharsets.UTF_8);
	}

	private static void near(String what, float actual, float expected) {
		if (Math.abs(actual - expected) > EPSILON) {
			FAULTS.add(what + " is " + actual + ", expected " + expected);
		}
	}

	private static void check(boolean condition, String fault) {
		if (!condition) {
			FAULTS.add(fault);
		}
	}
}
