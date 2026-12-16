package rotp.core.client.entityanim.barrage;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.joml.Vector3f;

import rotp.core.config.client.BarrageAfterimageStyle;
import rotp.core.config.client.ClientModSettings;

/** The two barrage afterimage styles' opacity and arm closing, and the setting that picks one. */
public final class BarrageAfterimageStyleSmokeTest {
	private static final float EPS = 1.0e-5F;
	private static final float PI = (float) Math.PI;

	private BarrageAfterimageStyleSmokeTest() {}

	public static void run() throws IOException {
		swing();
		alpha();
		roll();
		converge();
		setting();
	}

	public static void main(String[] args) throws IOException {
		run();
		System.out.println("Barrage afterimage styles: opacity, arm closing and the setting's default checked");
	}

	private static void swing() {
		float[][] cases = {{0, 0}, {0.25F, 0.5F}, {0.5F, 1}, {0.75F, 0.5F}, {1, 0}};
		for (float[] c : cases) {
			near(AfterimageStyleMath.swingAmount(c[0]), c[1], "swing amount at " + c[0]);
		}
	}

	private static void alpha() {
		for (float swing : new float[] {0, 0.5F, 1}) {
			near(AfterimageStyleMath.alpha(BarrageAfterimageStyle.CLASSIC, swing), 0.75F, "classic opacity stays 0.75 at " + swing);
		}
		near(AfterimageStyleMath.alpha(BarrageAfterimageStyle.OFFICIAL, 0), 0, "official opacity starts at 0");
		near(AfterimageStyleMath.alpha(BarrageAfterimageStyle.OFFICIAL, 0.5F), 0.375F, "official opacity follows the swing");
		near(AfterimageStyleMath.alpha(BarrageAfterimageStyle.OFFICIAL, 1), 0.75F, "official opacity peaks at 0.75");
	}

	private static void roll() {
		near(AfterimageStyleMath.offsetRoll(0.3, -0.2, 0), 0, "no spread, no roll");
		near(AfterimageStyleMath.offsetRoll(0, 0.4, 1), PI / 2, "an offset straight to the side rolls a quarter turn");
		near(AfterimageStyleMath.offsetRoll(0.3, 0, 1), 0, "an offset straight up does not roll");
		near(AfterimageStyleMath.offsetRoll(0, -0.4, 1), -PI / 2, "the other side rolls the other way");
		near(AfterimageStyleMath.offsetRoll(-0.2, -0.2, 1), -3 * PI / 4, "a roll past half a turn wraps into [-PI, PI)");
		near(AfterimageStyleMath.coneRoll(BarrageAfterimageStyle.OFFICIAL, 0.4F), 0.5F, "the official cone rolls 1.25 times the offset");
		near(AfterimageStyleMath.coneRoll(BarrageAfterimageStyle.CLASSIC, 0.4F), 0, "the classic style adds no roll");
	}

	private static void converge() {
		Vector3f classic = new Vector3f(0.3F, -0.6F, 0.2F);
		AfterimageStyleMath.converge(BarrageAfterimageStyle.CLASSIC, classic, 1, 0.4F);
		check(classic.equals(new Vector3f(0.3F, -0.6F, 0.2F)), "the classic style keeps the clip's arm: " + classic);

		Vector3f start = new Vector3f(0.3F, -0.6F, 0.2F);
		AfterimageStyleMath.converge(BarrageAfterimageStyle.OFFICIAL, start, 0, 0.4F);
		check(start.equals(new Vector3f(0.3F, -0.6F, 0.2F)), "at the swing's start the official arm is the clip's: " + start);

		Vector3f peak = new Vector3f(0.3F, -0.6F, 0.2F);
		AfterimageStyleMath.converge(BarrageAfterimageStyle.OFFICIAL, peak, 1, 0.4F);
		near(peak.x, -PI / 2, "at the peak the official arm points ahead");
		near(peak.y, 0, "at the peak the official arm does not turn aside");
		near(peak.z, 0.2F + 0.5F, "at the peak the official arm rolls by its cone roll");

		Vector3f half = new Vector3f(0.3F, -0.6F, 0.2F);
		AfterimageStyleMath.converge(BarrageAfterimageStyle.OFFICIAL, half, 0.5F, 0.4F);
		near(half.x, (0.3F - PI / 2) / 2, "half way the arm is half way ahead");
		near(half.y, -0.3F, "half way the arm is half way straight");
		near(half.z, 0.2F + 0.25F, "half way the arm has half its roll");
	}

	private static void setting() throws IOException {
		check(BarrageAfterimageStyle.DEFAULT == BarrageAfterimageStyle.OFFICIAL
				&& new ClientModSettings.Settings().barrageAfterimageStyle == BarrageAfterimageStyle.OFFICIAL,
				"the afterimages take the official look by default (owner, 12-15)");
		Path dir = Files.createTempDirectory("rotp-barrage-style");
		try {
			check(read(dir, "{\"barrageAfterimageStyle\":\"CLASSIC\"}") == BarrageAfterimageStyle.CLASSIC,
					"the classic style is kept in the settings file");
			check(read(dir, "{\"barrageAfterimageStyle\":\"SPARKLY\"}") == BarrageAfterimageStyle.OFFICIAL,
					"an unknown style reads as the default one");
			check(read(dir, "{\"barrageAfterimageStyle\":null}") == BarrageAfterimageStyle.OFFICIAL,
					"a missing style reads as the default one");
		}
		finally {
			try (var files = Files.list(dir)) {
				for (Path file : files.toList()) {
					Files.deleteIfExists(file);
				}
			}
			Files.deleteIfExists(dir);
		}
	}

	private static BarrageAfterimageStyle read(Path dir, String json) throws IOException {
		File file = dir.resolve("settings.json").toFile();
		Files.writeString(file.toPath(), json, StandardCharsets.UTF_8);
		return ClientModSettings.readDetached(file).barrageAfterimageStyle;
	}

	private static void near(float actual, float expected, String message) {
		check(Math.abs(actual - expected) <= EPS, message + ": " + actual + " instead of " + expected);
	}

	private static void check(boolean condition, String message) {
		if (!condition) {
			throw new AssertionError(message);
		}
	}
}
