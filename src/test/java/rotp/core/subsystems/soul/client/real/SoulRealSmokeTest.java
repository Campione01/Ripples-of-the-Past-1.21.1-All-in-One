package rotp.core.subsystems.soul.client.real;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.CRC32;

import rotp.core.client.postfx.PostFxProgram;
import rotp.core.subsystems.soul.SoulRealLook;
import rotp.core.subsystems.soul.SoulRealLook.Shot;
import rotp.core.subsystems.soul.SoulRealLook.Slot;

/**
 * The realistic soul clouds' parts that run without a GPU: the noise baked as the offline prototype bakes it, byte for
 * byte, and a blue-noise tile that spreads; the ascension's and the descent's timelines and the crown's peaks as the
 * prototype has them (tools/preview_realistic.py, approved 12-17); the shaders' slots and grids as the Java packs them,
 * and every program's source found; the fallback: a program that does not build leaves none built, logs one line and
 * sends every soul back to its pixel look until a reload, as do frames drawn without the pass; which souls are drawn as
 * volumes, and their pixel clouds left out; the budget's steps.
 */
public final class SoulRealSmokeTest {
	private static final Path SHADERS = Path.of("src/main/resources/assets/jojo_ripples/shaders/soul_real");
	private static final float EPSILON = 2.0E-5F;
	private static final List<String> FAULTS = new ArrayList<>();

	private SoulRealSmokeTest() {}

	public static void run() throws IOException {
		FAULTS.clear();
		noise();
		timeline();
		peaks();
		shaders();
		fallback();
		claims();
		budget();
		if (!FAULTS.isEmpty()) {
			throw new AssertionError("The realistic soul clouds: " + String.join("; ", FAULTS));
		}
	}

	public static void main(String[] args) throws IOException {
		run();
		System.out.println("Realistic soul clouds: noise, timeline, peaks, shaders, fallback, claims and budget checked");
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
