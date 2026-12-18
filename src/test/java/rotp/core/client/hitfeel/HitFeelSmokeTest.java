package rotp.core.client.hitfeel;

import java.io.IOException;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import rotp.core.api.client.camera.CameraShake;
import rotp.core.client.hitfeel.HitFeel.Hit;
import rotp.core.client.hitfeel.HitFeel.Kind;
import rotp.core.client.hitfeel.HitFeel.Options;
import rotp.core.client.hitfeel.HitFeel.Reaction;
import rotp.core.client.hitfeel.HitFeel.Viewer;
import rotp.core.config.client.ClientModSettings;

/**
 * Hit-stop and camera shake off the game: off by default and nothing at all when off, a Stand hit the player deals or takes
 * stopping the Stand and its target, the caps on how long and how far, the barrage's rate cap, and Distortion Effects at 0
 * meaning no shake, and the client wiring no game test reaches. Which hits of the game reach this is HitFeelGameTests'.
 */
public final class HitFeelSmokeTest {
	private static final int PLAYER = 1;
	private static final int OWN_STAND = 2;
	private static final int OTHER = 3;
	private static final int OTHER_STAND = 4;
	private static final int ZOMBIE = 5;
	private static final Viewer VIEWER = new Viewer(PLAYER, PLAYER, OWN_STAND);
	private static final Options ON = new Options(true, 1.0F, true, 1.0F);
	private static final long MS = 1_000_000L;

	private HitFeelSmokeTest() {}

	public static void main(String[] args) throws ReflectiveOperationException, IOException {
		defaults();
		off();
		dealtAndTaken();
		caps();
		barrageRate();
		shake();
		shakeStartsWhenItIsFirstSeen();
		hold();
		wiring();
		System.out.println("HitFeelSmokeTest: all checks passed");
	}

	// the client half no game test reaches: the damage event hook, the held pose and the held model
	private static void wiring() throws IOException {
		String mixins = Files.readString(Path.of("src/main/resources/jojo_ripples.mixins.json"));
		check(mixins.contains("\"client.hitfeel.LivingEntityHitFeelMixin\"") && mixins.contains("\"client.hitfeel.LevelRendererHitStopMixin\""),
				"both hit feel mixins must be registered");
		String hook = Files.readString(Path.of("src/main/java/rotp/core/mixin/client/hitfeel/LivingEntityHitFeelMixin.java"));
		check(hook.contains("@Inject(method = \"handleDamageEvent\"") && hook.contains("HitFeelClient.onDamageEvent(entity, source);"),
				"the damage event must reach HitFeelClient");
		String client = Files.readString(Path.of("src/main/java/rotp/core/client/hitfeel/HitFeelClient.java"));
		check(client.contains("if (!options.any()) {\n\t\t\treturn;") && client.contains("HitStop.hold(id, ")
				&& client.contains("CameraShake.request(reaction.shake(), reaction.shakeTicks());")
				&& client.contains("HitStop.frame(Util.getNanos());") && client.contains("CameraShake.client().tick();")
				&& client.contains("options.screenEffectScale().get()"), "HitFeelClient must stop at once with both settings off, "
						+ "hold the hit's entities, shake through CameraShake by Distortion Effects, and keep both clocks");
		String pose = Files.readString(Path.of("src/main/java/rotp/core/client/entityanim/PreFrameEntityAnimCalc.java"));
		check(pose.contains("if (HitStop.holds(entity.getId())) {\n\t\t\t\tcontinue;"), "a held entity must keep its pose");
		String model = Files.readString(Path.of("src/main/java/rotp/core/mixin/client/hitfeel/LevelRendererHitStopMixin.java"));
		check(model.contains("HitStop.partialTick(entity.getId(), entity.tickCount, partialTick)")
				&& model.contains("original.call(dispatcher, entity, x, y, z, yaw, held, poseStack, buffers, light);"),
				"a held entity's model must be drawn at its held moment, at the place of this frame");
	}

	private static void defaults() throws ReflectiveOperationException {
		ClientModSettings.Settings settings = new ClientModSettings.Settings();
		check(!settings.hitStop && !settings.cameraShake, "hit-stop and camera shake must default to off");
		check(settings.hitStopStrength == 0.5F && settings.cameraShakeStrength == 0.5F, "both strengths must default to 0.5");
		check(!Options.of(settings).any() && !Options.of(null).any(), "the default settings must ask for nothing");

		Method sanitize = ClientModSettings.Settings.class.getDeclaredMethod("sanitize");
		sanitize.setAccessible(true);
		settings.hitStopStrength = 7.0F;
		settings.cameraShakeStrength = -2.0F;
		sanitize.invoke(settings);
		check(settings.hitStopStrength == 1.0F && settings.cameraShakeStrength == 0.0F,
				"a saved strength must load within 0 to 1: " + settings.hitStopStrength + ", " + settings.cameraShakeStrength);
		settings.hitStopStrength = Float.NaN;
		settings.cameraShakeStrength = 1.0F;
		sanitize.invoke(settings);
		check(settings.hitStopStrength == 0.5F && settings.cameraShakeStrength == 1.0F, "a broken strength must load as 0.5");
	}

	private static void off() {
		HitFeel feel = new HitFeel();
		for (Options options : List.of(Options.OFF, new Options(false, 1.0F, false, 1.0F), new Options(true, 0.0F, true, 0.0F))) {
			for (Kind kind : Kind.values()) {
				check(feel.react(options, dealt(kind), VIEWER, 0) == Reaction.NONE, "off, a dealt " + kind + " hit must do nothing");
				check(feel.react(options, taken(kind), VIEWER, 0) == Reaction.NONE, "off, a taken " + kind + " hit must do nothing");
			}
		}
		CameraShake.request(1.0F, 10);
		check(CameraShake.client().isEmpty(), "with the setting off (here: no settings at all) a requested shake must not be kept");
		CameraShake.Shakes shakes = new CameraShake.Shakes();
		shakes.add(1.0F, 10);
		float[] angles = new float[3];
		check(!shakes.angles(0.5F, 0.0F, 1.0F, angles) && zero(angles), "a camera shake strength of 0 must not move the view");
	}

	private static void dealtAndTaken() {
		HitFeel feel = new HitFeel();
		Reaction punch = feel.react(new Options(true, 0.5F, false, 0.5F), dealt(Kind.LIGHT), VIEWER, 0);
		check(punch.holdMillis() == 25 && punch.held().equals(List.of(OWN_STAND, ZOMBIE)),
				"a punch of the player's Stand must stop its Stand and the target: " + punch);
		check(punch.shake() == 0.0F, "with camera shake off, no shake: " + punch);

		Reaction heavy = feel.react(ON, dealt(Kind.HEAVY), VIEWER, 0);
		check(heavy.holdMillis() == 70 && heavy.held().equals(List.of(OWN_STAND, ZOMBIE)) && heavy.shake() > 0.0F
				&& heavy.shakeTicks() > 0, "a dealt heavy punch must stop the picture and shake the view: " + heavy);
		Reaction stopOnly = feel.react(new Options(true, 1.0F, false, 1.0F), dealt(Kind.HEAVY), VIEWER, 0);
		check(stopOnly.holdMillis() > 0 && stopOnly.shake() == 0.0F && stopOnly.shakeTicks() == 0,
				"with camera shake off a heavy punch only stops the picture: " + stopOnly);
		Reaction shakeOnly = feel.react(new Options(false, 1.0F, true, 1.0F), taken(Kind.HEAVY), VIEWER, 0);
		check(shakeOnly.holdMillis() == 0 && shakeOnly.held().isEmpty() && shakeOnly.shake() > 0.0F,
				"with hit-stop off a heavy punch only shakes the view: " + shakeOnly);
		Reaction light = feel.react(ON, dealt(Kind.LIGHT), VIEWER, 0);
		check(light.holdMillis() > 0 && light.shake() == 0.0F, "a light punch stops the picture but does not shake: " + light);

		Reaction taken = feel.react(ON, taken(Kind.HEAVY), VIEWER, 0);
		check(taken.holdMillis() == 70 && taken.held().equals(List.of(OTHER_STAND)) && taken.shake() > 0.0F,
				"a heavy punch taken must stop the other Stand, never the player, and shake the view: " + taken);
		Reaction onOwnStand = feel.react(ON, new Hit(OTHER_STAND, OTHER, OWN_STAND, Kind.FINISHER), VIEWER, 0);
		check(onOwnStand.held().equals(List.of(OTHER_STAND, OWN_STAND)) && onOwnStand.shake() == 1.0F,
				"a finisher on the player's Stand counts as taken: " + onOwnStand);
		Reaction others = feel.react(ON, new Hit(OTHER_STAND, OTHER, ZOMBIE, Kind.FINISHER), VIEWER, 0);
		check(others == Reaction.NONE, "a hit between others must do nothing here: " + others);
		Reaction unknownUser = feel.react(ON, new Hit(OTHER_STAND, -1, ZOMBIE, Kind.HEAVY), VIEWER, 0);
		check(unknownUser == Reaction.NONE, "a Stand whose user this client does not know is not the player's: " + unknownUser);

		Reaction spectated = feel.react(ON, dealt(Kind.HEAVY), new Viewer(PLAYER, ZOMBIE, OWN_STAND), 0);
		check(spectated.held().equals(List.of(OWN_STAND)), "the camera entity is never held: " + spectated);
	}

	private static void caps() {
		for (Kind kind : Kind.values()) {
			int full = HitFeel.holdMillis(kind, 1.0F);
			check(full >= 40 && full <= HitFeel.MAX_HOLD_MILLIS, kind + " at full strength must stop 40 to 90 ms: " + full);
			check(HitFeel.holdMillis(kind, 25.0F) == full, kind + " above full strength must be capped: " + HitFeel.holdMillis(kind, 25.0F));
			check(HitFeel.holdMillis(kind, -1.0F) == 0 && HitFeel.holdMillis(kind, Float.NaN) == 0, kind + " below 0 must not stop");
			check(HitFeel.holdMillis(kind, 0.5F) < full, kind + " at half strength must stop shorter: " + HitFeel.holdMillis(kind, 0.5F));
			check(kind.shake() <= 1.0F && kind.shakeTicks() <= CameraShake.MAX_TICKS, kind + " asks for no more than a full shake");
		}
		check(HitFeel.holdMillis(Kind.LIGHT, 0.1F) == 0, "a stop shorter than a frame is left out");
		check(HitFeel.holdMillis(Kind.FINISHER, 1.0F) > HitFeel.holdMillis(Kind.HEAVY, 1.0F)
				&& HitFeel.holdMillis(Kind.HEAVY, 1.0F) > HitFeel.holdMillis(Kind.LIGHT, 1.0F)
				&& HitFeel.holdMillis(Kind.LIGHT, 1.0F) > HitFeel.holdMillis(Kind.BARRAGE, 1.0F), "a harder hit stops longer");
		Reaction unclamped = new HitFeel().react(new Options(true, 9.0F, true, 9.0F), dealt(Kind.FINISHER), VIEWER, 0);
		check(unclamped.holdMillis() <= HitFeel.MAX_HOLD_MILLIS, "a strength above 1 must not pass the cap: " + unclamped);

		CameraShake.Shakes shakes = new CameraShake.Shakes();
		for (int i = 0; i < 20; i++) {
			shakes.add(50.0F, 1000);
		}
		float[] angles = new float[3];
		float largest = 0.0F;
		for (int tick = 0; tick < CameraShake.MAX_TICKS + 5; tick++) {
			for (float partial = 0.0F; partial < 1.0F; partial += 0.125F) {
				shakes.angles(partial, 7.0F, 3.0F, angles);
				for (float angle : angles) {
					largest = Math.max(largest, Math.abs(angle));
				}
			}
			shakes.tick();
		}
		check(largest > 1.0F && largest <= CameraShake.MAX_DEGREES, "stacked shakes beyond every cap must stay within "
				+ CameraShake.MAX_DEGREES + " degrees: " + largest);
		check(shakes.isEmpty(), "a shake must end within " + CameraShake.MAX_TICKS + " ticks");
	}

	private static void barrageRate() {
		HitFeel feel = new HitFeel();
		int stops = 0;
		int otherStops = 0;
		for (long millis = 0; millis < 1000; millis += 50) {
			Reaction reaction = feel.react(ON, dealt(Kind.BARRAGE), VIEWER, millis);
			if (reaction.holdMillis() > 0) {
				stops++;
				check(reaction.holdMillis() <= 40, "a barrage stop is a light one: " + reaction);
			}
			if (feel.react(ON, taken(Kind.BARRAGE), VIEWER, millis).holdMillis() > 0) {
				otherStops++;
			}
		}
		check(stops >= 2 && stops <= 4, "a barrage of 20 hits a second must stop the picture 2 to 4 times: " + stops);
		check(otherStops == stops, "each Stand's barrage keeps its own rate: " + otherStops + " and " + stops);
		check(feel.react(ON, dealt(Kind.HEAVY), VIEWER, 990).holdMillis() > 0, "the barrage's rate does not hold back a heavy punch");
	}

	private static void shake() {
		CameraShake.Shakes shakes = new CameraShake.Shakes();
		float[] angles = new float[3];
		check(!shakes.angles(0.0F, 1.0F, 1.0F, angles), "no shake, no movement");
		shakes.add(1.0F, 9);
		float peak = peakOver(shakes, 1.0F, 1.0F, 3);
		check(peak > 0.5F && peak <= CameraShake.MAX_DEGREES, "a full shake moves the view up to the cap: " + peak);
		check(peakOver(shakes, 0.5F, 1.0F, 3) < peak && peakOver(shakes, 1.0F, 0.5F, 3) < peak,
				"the player's strength and Distortion Effects both scale it down");
		check(!shakes.angles(0.3F, 1.0F, 0.0F, angles) && zero(angles), "Distortion Effects at 0 must mean no shake");
		check(peakOver(shakes, 1.0F, 0.0F, 3) == 0.0F, "Distortion Effects at 0 must mean no shake at any moment");
		for (int i = 0; i < 6; i++) {
			shakes.tick();
		}
		float late = peakOver(shakes, 1.0F, 1.0F, 2);
		check(late < peak / 2, "a shake fades out: " + late + " after " + peak);
		for (int i = 0; i < 3; i++) {
			shakes.tick();
		}
		check(shakes.isEmpty() && !shakes.angles(0.0F, 1.0F, 1.0F, angles), "a shake ends when its ticks are over");
	}

	/*
	 * R775 review F15: a shake started on the clock's last whole tick, so one asked for late in a tick, or during one (a
	 * damage packet in a frame that also ticks), lost up to its first tick, its strongest, and a one-tick shake asked for
	 * inside a tick was gone before any frame drew it.
	 */
	private static void shakeStartsWhenItIsFirstSeen() {
		CameraShake.Shakes oneTick = new CameraShake.Shakes();
		float[] angles = new float[3];
		oneTick.add(1.0F, 1);
		oneTick.tick();
		check(!oneTick.isEmpty() && oneTick.angles(0.5F, 1.0F, 1.0F, angles),
				"a one-tick shake asked for inside a tick must still be drawn after it");
		oneTick.tick();
		check(oneTick.isEmpty(), "and last one tick");

		CameraShake.Shakes onTheTick = new CameraShake.Shakes();
		CameraShake.Shakes lateInTheTick = new CameraShake.Shakes();
		float[] expected = new float[3];
		onTheTick.add(1.0F, 6);
		lateInTheTick.add(1.0F, 6);
		onTheTick.angles(0.0F, 1.0F, 1.0F, expected);
		lateInTheTick.angles(0.7F, 1.0F, 1.0F, angles);
		check(same(expected, angles), "a shake asked for late in a tick must start from its peak where it is first drawn");
		onTheTick.angles(0.4F, 1.0F, 1.0F, expected);
		lateInTheTick.tick();
		lateInTheTick.angles(0.1F, 1.0F, 1.0F, angles);
		check(same(expected, angles), "and run on from there across the tick");

		CameraShake.Shakes inATickingFrame = new CameraShake.Shakes();
		inATickingFrame.add(1.0F, 6);
		inATickingFrame.tick();
		inATickingFrame.angles(0.3F, 1.0F, 1.0F, angles);
		onTheTick.angles(0.3F, 1.0F, 1.0F, expected);
		check(same(expected, angles), "a shake asked for in a frame that ticks before it draws must start from its peak");

		CameraShake.Shakes first = new CameraShake.Shakes();
		first.add(1.0F, 1);
		first.angles(0.5F, 1.0F, 1.0F, angles);
		check(Math.abs(angles[0]) > 0.5F && Math.abs(angles[1]) > 0.5F && Math.abs(angles[2]) > 0.5F,
				"a session's first shake moves the view in the frame that first draws it: " + java.util.Arrays.toString(angles));

		CameraShake.Shakes hoursIn = new CameraShake.Shakes();
		for (int i = 0; i < 1 << 20; i++) {
			hoursIn.tick();
		}
		CameraShake.Shakes justStarted = new CameraShake.Shakes();
		hoursIn.add(1.0F, 6);
		justStarted.add(1.0F, 6);
		hoursIn.angles(0.10F, 1.0F, 1.0F, angles);
		justStarted.angles(0.10F, 1.0F, 1.0F, expected);
		hoursIn.angles(0.15F, 1.0F, 1.0F, angles);
		justStarted.angles(0.15F, 1.0F, 1.0F, expected);
		check(same(expected, angles), "fourteen hours into a session a shake still moves between frames of one tick");
	}

	private static boolean same(float[] expected, float[] actual) {
		return Math.abs(expected[0] - actual[0]) < 1.0E-4F && Math.abs(expected[1] - actual[1]) < 1.0E-4F
				&& Math.abs(expected[2] - actual[2]) < 1.0E-4F;
	}

	private static void hold() {
		HitStop.clear();
		long now = 1_000 * MS;
		HitStop.frame(now);
		check(!HitStop.holds(ZOMBIE) && HitStop.partialTick(ZOMBIE, 10, 0.3F) == 0.3F, "nothing held, nothing changes");
		HitStop.hold(ZOMBIE, 0, now);
		check(HitStop.isEmpty(), "a stop of no time holds nothing");
		HitStop.hold(ZOMBIE, 50 * MS, now);
		HitStop.hold(OWN_STAND, 50 * MS, now);
		HitStop.frame(now + 5 * MS);
		check(HitStop.holds(ZOMBIE) && HitStop.holds(OWN_STAND) && !HitStop.holds(PLAYER), "the hit's two are held, nobody else");
		check(HitStop.partialTick(ZOMBIE, 10, 0.4F) == 0.4F, "the first held frame is drawn as it is");
		HitStop.frame(now + 20 * MS);
		check(HitStop.partialTick(ZOMBIE, 10, 0.8F) == 0.4F, "later frames keep the moment of the first");
		check(HitStop.partialTick(ZOMBIE, 11, 0.1F) == 0.0F, "after a tick it is drawn at the start of its tick");
		HitStop.hold(ZOMBIE, 10 * MS, now + 20 * MS);
		HitStop.frame(now + 45 * MS);
		check(HitStop.holds(ZOMBIE), "a shorter stop does not cut a running one short");
		HitStop.frame(now + 50 * MS);
		check(!HitStop.holds(ZOMBIE) && HitStop.partialTick(ZOMBIE, 11, 0.6F) == 0.6F && HitStop.isEmpty(),
				"the stop ends on time and lets go");
		HitStop.hold(ZOMBIE, 90 * MS, now);
		HitStop.clear();
		check(!HitStop.holds(ZOMBIE), "clear lets go of everything");
	}

	private static Hit dealt(Kind kind) {
		return new Hit(OWN_STAND, PLAYER, ZOMBIE, kind);
	}

	private static Hit taken(Kind kind) {
		return new Hit(OTHER_STAND, OTHER, PLAYER, kind);
	}

	private static float peakOver(CameraShake.Shakes shakes, float strength, float distortion, int steps) {
		float[] angles = new float[3];
		float peak = 0.0F;
		for (int i = 0; i < steps * 16; i++) {
			shakes.angles(i / 16.0F, strength, distortion, angles);
			for (float angle : angles) {
				peak = Math.max(peak, Math.abs(angle));
			}
		}
		return peak;
	}

	private static boolean zero(float[] angles) {
		return angles[0] == 0.0F && angles[1] == 0.0F && angles[2] == 0.0F;
	}

	private static void check(boolean condition, String message) {
		if (!condition) {
			throw new AssertionError(message);
		}
	}
}
