package rotp.core.client.entityrender.stand;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.joml.Matrix4f;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;

import rotp.core.client.util.functions.ClientUtil;

/**
 * Silver Chariot's burning rapier on the client: when the blade catches fire and goes out as the cue and the flag tell it
 * (one event each, whichever comes first), how strongly it burns over time, that it burns with Magician's Red's own fire
 * (its sprites, quads, light, sound and flame particle, sized as Red Bind's rope flames), and what is cleared when the
 * player leaves the world.
 */
public final class RapierFireChecks {
	private static final String STAND = "src/main/java/rotp/core/client/entityrender/stand/";
	private static final String MR = "src/main/java/rotp/core/impl/stands/magiciansred/client/";
	private static int checks;

	private RapierFireChecks() {}

	public static int runChecks(Path root) throws IOException {
		checks = 0;
		verifyFlagWithoutCue();
		verifyCueBeforeFlag();
		verifyFlagBeforeCue();
		verifyStrength();
		verifyUncollectedEffectsExpire(root);
		verifyForget();
		verifyCueIds(root);
		verifyBladePoints();
		verifyMagiciansRedLook(root);
		verifyFlameMesh();
		verifyMagiciansRedSoundAndParticle(root);
		return checks;
	}

	/** A player outside the interplay gets no cue: the flag alone tells the fire's start and end. */
	private static void verifyFlagWithoutCue() {
		RapierFire.State state = new RapierFire.State();
		check(state.observe(false, false, 5) == RapierFire.Event.NONE, "an unlit blade that stays unlit is no event");
		check(state.observe(true, false, 10) == RapierFire.Event.IGNITE, "the flag turning on lights the blade");
		check(state.burst && state.lit, "lighting the blade leaves a burst of flame to show");
		check(state.observe(true, false, 11) == RapierFire.Event.NONE, "a blade that keeps burning is no new event");
		check(state.observe(false, true, 40) == RapierFire.Event.DOUSE, "the flag turning off in water or rain is a douse");
		check(state.steam && !state.smoke, "a douse leaves steam, not smoke");
		check(state.observe(false, true, 41) == RapierFire.Event.NONE, "an unlit blade in the rain is no second douse");

		RapierFire.State burnsOut = new RapierFire.State();
		burnsOut.observe(true, false, 10);
		check(burnsOut.observe(false, false, 310) == RapierFire.Event.BURN_OUT, "the flag turning off when dry is a burn-out");
		check(burnsOut.smoke && !burnsOut.steam, "a burn-out leaves smoke, not steam");
		check(burnsOut.observe(true, false, 330) == RapierFire.Event.IGNITE, "the blade can catch again later");
	}

	/** The players in the interplay get the cue before the flag reaches them: the flag's change is the same event. */
	private static void verifyCueBeforeFlag() {
		RapierFire.State state = new RapierFire.State();
		check(state.cue(true, 100) == RapierFire.Event.IGNITE, "the ignition cue lights the blade at once");
		check(state.observe(false, false, 101) == RapierFire.Event.NONE && state.lit,
				"the flag still off right after the ignition cue is old, not a burn-out");
		check(state.observe(true, false, 102) == RapierFire.Event.NONE, "the flag catching up with the cue is no second ignition");
		check(state.cue(true, 150) == RapierFire.Event.NONE, "a cue for a blade already burning is no second ignition");

		check(state.cue(false, 200) == RapierFire.Event.DOUSE, "the extinguish cue puts the blade out at once");
		check(!state.lit && state.steam, "the extinguish cue leaves steam");
		check(state.observe(true, false, 201) == RapierFire.Event.NONE && !state.lit,
				"the flag still on right after the extinguish cue is old, not a new fire");
		check(state.observe(false, false, 202) == RapierFire.Event.NONE, "the flag catching up with the douse is no burn-out");
		check(!state.smoke, "a douse the cue told is no burn-out smoke");
		check(state.observe(true, false, 200 + RapierFire.SAME_EVENT_TICKS + 5) == RapierFire.Event.IGNITE,
				"a flag on well after the douse is a new fire");
	}

	/** The flag reached this player first and was taken for a burn-out: the cue right after says it was water. */
	private static void verifyFlagBeforeCue() {
		RapierFire.State state = new RapierFire.State();
		state.observe(true, false, 10);
		check(state.observe(false, false, 50) == RapierFire.Event.BURN_OUT, "a dry flag change alone reads as a burn-out");
		check(state.cue(false, 51) == RapierFire.Event.DOUSE, "the extinguish cue right after turns the burn-out into a douse");
		check(state.steam && !state.smoke, "the douse replaces the burn-out smoke with steam");
		check(state.cue(false, 52) == RapierFire.Event.NONE, "a second extinguish cue is no second hiss");

		RapierFire.State late = new RapierFire.State();
		late.observe(true, false, 10);
		late.observe(false, false, 50);
		check(late.cue(false, 50 + RapierFire.SAME_EVENT_TICKS + 1) == RapierFire.Event.NONE,
				"an extinguish cue long after the blade went out is another event, not this one");
	}

	private static void verifyStrength() {
		RapierFire.State state = new RapierFire.State();
		check(state.strength(0.0F) == 0.0F, "a blade never lit shows no flame");
		check(!state.flashing(0), "a blade never lit shows no flash");
		state.observe(true, false, 10);
		check(state.strength(10.0F) == 0.0F, "the flame starts from nothing as the blade catches");
		check(near(state.strength(10.0F + RapierFire.RAMP_TICKS * 0.5F), 0.5F), "the flame grows over its first ticks");
		check(state.strength(10.0F + RapierFire.RAMP_TICKS) == 1.0F, "then burns fully");
		check(state.strength(200.0F) == 1.0F, "and keeps burning fully");
		check(state.flashing(10) && state.flashing(10 + RapierFire.FLASH_TICKS - 1),
				"Magician's Red's flames flash round the blade as it catches");
		check(!state.flashing(10 + RapierFire.FLASH_TICKS), "for a moment only");

		state.observe(false, false, 300);
		check(state.strength(300.0F) == 1.0F, "a burn-out starts from the full flame");
		check(near(state.strength(300.0F + RapierFire.DIE_DOWN_TICKS * 0.5F), 0.5F), "and dies down");
		check(state.strength(300.0F + RapierFire.DIE_DOWN_TICKS) == 0.0F, "until it is gone");
		check(!state.flashing(301), "an unlit blade does not flash");

		RapierFire.State doused = new RapierFire.State();
		doused.observe(true, false, 10);
		doused.observe(false, true, 300);
		check(doused.strength(300.0F) == 0.0F, "water puts the flame out at once");

		RapierFire.State seen = new RapierFire.State();
		seen.lit = true;
		check(seen.strength(5.0F) == 1.0F && !seen.flashing(5), "a blade that came into view burning burns fully, no flash");

		check(!state.finished(305), "a dying flame is kept while it fades");
		state.smoke = false;
		state.burst = false;
		check(state.finished(300 + RapierFire.DIE_DOWN_TICKS + 3), "a flame gone out, its bursts shown, is forgotten");
		RapierFire.State waiting = new RapierFire.State();
		waiting.observe(true, false, 10);
		waiting.observe(false, false, 300);
		check(!waiting.finished(300 + RapierFire.DIE_DOWN_TICKS + 3), "its smoke not yet shown keeps it a while");
		check(waiting.finished(300 + RapierFire.FORGET_TICKS + 1), "but not for ever, when the Stand is never drawn");
		check(!seen.finished(1000), "a burning blade is never forgotten");
	}

	/*
	 * R775 review F16, N4: a burning blade is never forgotten, so the flash of its catching and the steam or smoke of an
	 * earlier going out, kept for a draw that did not come (the Stand out of view), came out whenever it was next drawn,
	 * seconds later, from a blade burning on.
	 */
	private static void verifyUncollectedEffectsExpire(Path root) throws IOException {
		RapierFire.State caught = new RapierFire.State();
		caught.observe(true, false, 10);
		caught.expire(10 + RapierFire.FORGET_TICKS);
		check(caught.burst, "the flash of a blade catching waits for a draw as long as an unlit state does");
		caught.expire(10 + RapierFire.FORGET_TICKS + 1);
		check(!caught.burst && !caught.pending() && caught.lit, "a blade first drawn long after it caught burns on with no flash");

		RapierFire.State relit = new RapierFire.State();
		relit.observe(true, false, 10);
		relit.burst = false;
		relit.observe(false, true, 100);
		check(relit.observe(true, false, 120) == RapierFire.Event.IGNITE && relit.steam, "fixture: a douse not yet drawn, then a new fire");
		relit.expire(100 + RapierFire.FORGET_TICKS);
		check(relit.steam && relit.burst, "both wait for a draw a while");
		relit.expire(100 + RapierFire.FORGET_TICKS + 1);
		check(!relit.steam && !relit.smoke && relit.burst, "the old douse's steam does not puff from the new fire later");
		relit.expire(120 + RapierFire.FORGET_TICKS + 1);
		check(!relit.pending() && relit.lit, "nor the new fire's flash");

		RapierFire.State burntOut = new RapierFire.State();
		burntOut.observe(true, false, 10);
		burntOut.burst = false;
		burntOut.observe(false, false, 300);
		check(burntOut.observe(true, false, 320) == RapierFire.Event.IGNITE && burntOut.smoke && !burntOut.steam,
				"fixture: a burn-out not yet drawn, then a new fire");
		burntOut.expire(300 + RapierFire.FORGET_TICKS);
		check(burntOut.smoke, "a burn-out's smoke waits for a draw a while");
		burntOut.expire(300 + RapierFire.FORGET_TICKS + 1);
		check(!burntOut.smoke, "the old burn-out's smoke does not rise from the new fire later");

		String fire = Files.readString(root.resolve(STAND + "RapierFire.java"));
		check(section(fire, "public static void onEntityTick(EntityTickEvent.Post event) {", "\n\t}\n").contains("state.expire(tick);"),
				"every tick of the Stand drops what waited too long");
	}

	private static void verifyForget() {
		RapierFire.forget();
		RapierFire.trackForTest(1);
		RapierFire.trackForTest(2);
		check(RapierFire.trackedForTest() == 2, "the test hook tracks blades");
		RapierFire.forget();
		check(RapierFire.trackedForTest() == 0, "leaving the world or the server forgets every blade");
	}

	private static void verifyCueIds(Path root) throws IOException {
		String stand = Files.readString(root.resolve("src/main/java/rotp/core/powersystem/standpower/entity/StandEntity.java"));
		check(stand.contains("JojoMod.resLoc(\"" + RapierFire.FLAME_RAPIER.getPath() + "\")")
				&& RapierFire.FLAME_RAPIER.getNamespace().equals("jojo_ripples"),
				"the ignition cue the client plays is the one StandEntity sends");
		check(stand.contains("JojoMod.resLoc(\"" + RapierFire.RAPIER_EXTINGUISH.getPath() + "\")")
				&& RapierFire.RAPIER_EXTINGUISH.getNamespace().equals("jojo_ripples"),
				"the extinguish cue the client plays is the one StandEntity sends");
		String fire = Files.readString(root.resolve(STAND + "RapierFire.java"));
		check(fire.contains("onLevelUnload(LevelEvent.Unload event)") && fire.contains("onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event)")
				&& count(fire, "forget();") == 2 && fire.contains("onLeave(EntityLeaveLevelEvent event)")
				&& fire.contains("STATES.remove(event.getEntity().getId())"),
				"the blades are forgotten on unload, on logging out and when a Stand leaves");
	}

	private static void verifyBladePoints() {
		float[] points = new float[RapierFire.POINTS * 3];
		float scale = RapierFire.bladePoints(new Matrix4f(), points, 0);
		check(near(scale, 1.0F), "an unscaled blade has scale one: " + scale);
		check(near(points[2], RapierFire.BLADE_FROM / 16.0F) && near(points[points.length - 1], RapierFire.BLADE_TO / 16.0F),
				"smoke and flashes come from past the guard to the tip along the blade");
		for (int i = 0; i < RapierFire.POINTS; i++) {
			check(points[i * 3] == 0.0F && points[i * 3 + 1] == 0.0F, "the points lie on the blade's line");
		}
		float[] big = new float[RapierFire.POINTS * 3 + 6];
		float bigScale = RapierFire.bladePoints(new Matrix4f().translate(1.0F, 2.0F, 3.0F).scale(2.0F), big, 6);
		check(near(bigScale, 2.0F), "a Stand drawn twice as large has twice the blade: " + bigScale);
		check(near(big[6], 1.0F) && near(big[7], 2.0F), "the pose places the points, written from the offset");
		check(big[0] == 0.0F, "nothing is written before the offset");
	}

	/**
	 * Magician's Red draws all its fire (its body flames, Red Bind, Crossfire Hurricane) with the same quads; the rapier,
	 * in Silver Chariot's hand or thrown, draws the same ones with the same sprites, render type and light.
	 */
	private static void verifyMagiciansRedLook(Path root) throws IOException {
		String layer = plain(Files.readString(root.resolve(STAND + "SilverChariotRapierFlameLayer.java")));
		String thrown = plain(Files.readString(root.resolve("src/main/java/rotp/core/impl/stands/silverchariot/client/SCRapierRenderer.java")));
		String body = plain(Files.readString(root.resolve(STAND + "MagiciansRedFlameLayer.java")));
		String bind = plain(Files.readString(root.resolve(MR + "MRRedBindRenderer.java")));
		String hurricane = plain(Files.readString(root.resolve(MR + "MRCrossfireHurricaneRenderer.java")));
		List<String> quads = List.of(
				"for (int yRot = 0; yRot < 4; yRot++) {",
				"float flameScale = width * 1.4F;",
				"poseStack.scale(flameScale, flameScale, flameScale);",
				"float xHalfWidth = 0.5F;",
				"float heightLeft = height / flameScale;",
				"poseStack.mulPose(Axis.YP.rotation(yRot * Mth.HALF_PI));",
				"poseStack.translate(0.0D, 0.0D, -0.4F + (int) heightLeft * 0.02F);",
				"for (int i = 0; heightLeft > 0.0F; i++) {",
				"if (i / 2 % 2 == 0) {",
				"xHalfWidth - xOffset, xOffset - yOffset, zOffset, texU1, texV1",
				"-xHalfWidth - xOffset, xOffset - yOffset, zOffset, texU0, texV1",
				"-xHalfWidth - xOffset, 1.4F - yOffset, zOffset, texU0, texV0",
				"xHalfWidth - xOffset, 1.4F - yOffset, zOffset, texU1, texV0",
				"heightLeft -= 0.45F;",
				"yOffset -= 0.45F;",
				"xHalfWidth *= 0.9F;",
				"zOffset += 0.03F;");
		for (String line : quads) {
			check(body.contains(line) && bind.contains(line) && hurricane.contains(line),
					"Magician's Red draws its fire with: " + line);
			check(layer.contains(line), "the rapier in Silver Chariot's hand burns with Magician's Red's quads: " + line);
			check(thrown.contains(line), "a thrown rapier burns with Magician's Red's quads: " + line);
		}
		for (String sprite : List.of("JojoMod.resLoc(\"block/mr_fire_0\")", "JojoMod.resLoc(\"block/mr_fire_1\")")) {
			check(body.contains(sprite) && bind.contains(sprite), "Magician's Red's fire is " + sprite);
			check(layer.contains(sprite) && thrown.contains(sprite), "the burning rapier shows " + sprite);
		}
		check(SilverChariotRapierFlameLayer.MR_FIRE_0.toString().equals("jojo_ripples:block/mr_fire_0")
				&& SilverChariotRapierFlameLayer.MR_FIRE_1.toString().equals("jojo_ripples:block/mr_fire_1"),
				"the layer names Magician's Red's two fire sprites");
		for (String text : List.of(layer, thrown)) {
			check(!text.contains("withDefaultNamespace(\"block/fire"), "the rapier no longer burns with Minecraft's fire");
		}
		String type = "ModRenderTypes.standTranslucent(InventoryMenu.BLOCK_ATLAS)";
		check(body.contains(type) && bind.contains(type) && layer.contains(type) && thrown.contains(type),
				"the rapier's fire blends as Magician's Red's does");
		check(body.contains("poseStack.mulPose(Axis.XP.rotationDegrees(180));") && body.contains(".setNormal(pose, 0, 1, 0);")
				&& layer.contains(".setNormal(0.0F, 1.0F, 0.0F);") && thrown.contains(".setNormal(0.0F, 1.0F, 0.0F);"),
				"Magician's Red's body flames rise and face up; the rapier's face up as they do");
		check(body.contains(".setLight(ClientUtil.MAX_LIGHT)") && bind.contains("int flameLight = ClientUtil.MAX_LIGHT;")
				&& layer.contains(".setLight(ClientUtil.MAX_LIGHT)") && thrown.contains(".setLight(ClientUtil.MAX_LIGHT)"),
				"Magician's Red's fire and the rapier's glow at full light, day or night");
		check(layer.contains("FastColor.ARGB32.color(FastColor.as8BitChannel(alpha), 0xFFFFFFFF)")
				&& body.contains("FastColor.ARGB32.color(FastColor.as8BitChannel(renderState.alpha), 0xFFFFFFFF)"),
				"untinted, its sprites' own colours, fading only with the Stand");
		check(layer.contains("RenderType.outline(InventoryMenu.BLOCK_ATLAS)") && body.contains("RenderType.outline(InventoryMenu.BLOCK_ATLAS)"),
				"the fire keeps its outline under glowing");

		// Red Bind's rope flame: its width and length, one every REPEATING_PART_LENGTH along the rope
		Matcher flame = Pattern.compile("addFlame\\(0, 1\\.0F, 0, ([0-9.]+)F, ([0-9.]+)F, Direction\\.NORTH\\);").matcher(bind);
		check(flame.find(), "Red Bind's rope flame is found");
		float width = Float.parseFloat(flame.group(1));
		float height = Float.parseFloat(flame.group(2));
		check(SilverChariotRapierFlameLayer.FLAME_WIDTH == width && SilverChariotRapierFlameLayer.FLAME_HEIGHT == height,
				"the rapier's flames are Red Bind's size: " + width + " by " + height);
		Matcher repeat = Pattern.compile("REPEATING_PART_LENGTH = ([0-9.]+)F / 16F;").matcher(bind);
		check(repeat.find(), "Red Bind's flame spacing is found");
		float spacing = Float.parseFloat(repeat.group(1));
		float[] starts = SilverChariotRapierFlameLayer.FLAME_STARTS;
		for (int i = 1; i < starts.length; i++) {
			float step = starts[i - 1] - starts[i];
			check(step > 0.0F && step <= spacing, "the flames follow one another down the blade as along Red Bind: " + step);
		}
		check(count(thrown, ", " + (int) width + ", " + (int) height + ", Direction.NORTH)") == starts.length,
				"a thrown rapier has as many flames of the same size");
	}

	/** The flames' actual quads, drawn into a recorder: where they stand on the blade, their light, colour and sprites. */
	private static void verifyFlameMesh() {
		float[] uv = {0.0F, 0.0F, 0.25F, 0.5F, 0.5F, 0.5F, 0.75F, 1.0F};
		int color = 0x80FFFFFF;
		Recorder recorder = new Recorder();
		SilverChariotRapierFlameLayer.renderRapierFlames(new PoseStack(), recorder, uv, color);
		List<Recorder.Vertex> vertices = recorder.vertices;
		float[] starts = SilverChariotRapierFlameLayer.FLAME_STARTS;
		int perFlame = vertices.size() / starts.length;
		check(vertices.size() == starts.length * 4 * 3 * 4,
				"each flame is Red Bind's: four sides of three stacked quads: " + vertices.size());
		float tip = Float.MAX_VALUE;
		boolean first = false;
		boolean second = false;
		for (int k = 0; k < starts.length; k++) {
			float near = -Float.MAX_VALUE;
			float far = Float.MAX_VALUE;
			for (int v = k * perFlame; v < (k + 1) * perFlame; v++) {
				Recorder.Vertex vertex = vertices.get(v);
				float x = vertex.x * 16.0F;
				float y = vertex.y * 16.0F;
				float z = vertex.z * 16.0F;
				near = Math.max(near, z);
				far = Math.min(far, z);
				check(Math.sqrt(x * x + y * y) <= 2.0, "the fire wraps the blade closely: " + x + ", " + y);
				check(vertex.color == color, "the flame is drawn in its colour");
				check(vertex.light == ClientUtil.MAX_LIGHT, "at full light");
				boolean inFirst = corner(vertex.u, uv[0], uv[2]) && corner(vertex.v, uv[1], uv[3]);
				boolean inSecond = corner(vertex.u, uv[4], uv[6]) && corner(vertex.v, uv[5], uv[7]);
				check(inFirst || inSecond, "every quad shows one of the two fire sprites whole");
				first |= inFirst;
				second |= inSecond;
			}
			check(Math.abs(near - starts[k]) < 1.0E-3F, "flame " + k + " rises from its place on the blade: " + near);
			check(near - far > 6.0F && near - far < 7.0F, "flame " + k + " is as long as Red Bind's: " + (near - far));
			tip = Math.min(tip, far);
		}
		check(first && second, "both of Magician's Red's fire sprites burn on the blade");
		check(starts[0] >= -2.5F, "the fire starts at the guard: " + starts[0]);
		check(tip <= -19.0F && tip >= -20.0F, "the fire reaches the tip and licks just past it: " + tip);

		// held level, raised or pointing away, the blade's fire is lit from above as Magician's Red's rising body flames
		Recorder tilted = new Recorder();
		PoseStack held = new PoseStack();
		held.mulPose(Axis.YP.rotationDegrees(70.0F));
		held.mulPose(Axis.XP.rotationDegrees(-30.0F));
		SilverChariotRapierFlameLayer.renderRapierFlames(held, tilted, uv, color);
		boolean up = tilted.vertices.size() == vertices.size();
		for (Recorder.Vertex vertex : tilted.vertices) {
			up &= near(vertex.normalX, 0.0F) && near(vertex.normalY, 1.0F) && near(vertex.normalZ, 0.0F);
		}
		check(up, "the flames face up whichever way the blade points, lit as Magician's Red's body flames");
	}

	private static void verifyMagiciansRedSoundAndParticle(Path root) throws IOException {
		String fire = Files.readString(root.resolve(STAND + "RapierFire.java"));
		String burst = Files.readString(root.resolve("src/main/java/rotp/core/impl/stands/magiciansred/MagiciansRedFlameBurstAbility.java"));
		check(burst.contains("ModSoundEvents.MAGICIANS_RED_FIRE_BLAST.get()"), "Magician's Red's fire sounds with its fire blast");
		String ignite = section(fire, "case IGNITE -> {", "}");
		check(ignite.contains("sound = ModSoundEvents.MAGICIANS_RED_FIRE_BLAST.get();"),
				"the blade catches fire with Magician's Red's fire sound");
		check(section(fire, "case DOUSE -> {", "}").contains("sound = HISS;"), "and hisses when water puts it out");
		String streams = Files.readString(root.resolve("src/main/java/rotp/core/client/entityrender/entities/FlameRenderer.java"));
		check(streams.contains("ModParticles.FLAME_ONE_TICK.get()"), "Magician's Red's flame streams are its one-tick flame");
		String emit = section(fire, "static void emit(StandEntity stand, float[] points, int count, float scale) {", "\n\t}\n");
		check(emit.contains("level.addParticle(ModParticles.FLAME_ONE_TICK.get(),")
				&& emit.contains("if (state.burst || state.flashing(tick)) {"),
				"the blade flashes with that flame as it catches");
		check(!emit.contains("ParticleTypes.FLAME") && !emit.contains("ParticleTypes.SMALL_FLAME") && !emit.contains("ParticleTypes.LAVA"),
				"and no Minecraft flame or lava of another look");
		check(fire.contains("SoundEvents.FIRE_AMBIENT"), "it crackles as Magician's Red's fire does");
	}

	private static boolean corner(float value, float from, float to) {
		return value == from || value == to;
	}

	/** One source's fire code as the checks read it: Magician's Red's {@code flame.} fields as the layer's plain names. */
	private static String plain(String source) {
		return source.replace("flame.width", "width").replace("flame.height", "height");
	}

	private static String section(String text, String start, String end) {
		int from = text.indexOf(start);
		check(from >= 0, "found: " + start);
		int to = text.indexOf(end, from + start.length());
		return text.substring(from, to < 0 ? text.length() : to);
	}

	/** Position, colour, uv and light of each vertex. */
	private static final class Recorder implements VertexConsumer {
		static final class Vertex {
			float x;
			float y;
			float z;
			int color;
			float u;
			float v;
			int light;
			float normalX;
			float normalY;
			float normalZ;
		}

		final List<Vertex> vertices = new ArrayList<>();
		private Vertex current;

		@Override
		public VertexConsumer addVertex(float x, float y, float z) {
			current = new Vertex();
			current.x = x;
			current.y = y;
			current.z = z;
			vertices.add(current);
			return this;
		}

		@Override
		public VertexConsumer setColor(int red, int green, int blue, int alpha) {
			current.color = alpha << 24 | red << 16 | green << 8 | blue;
			return this;
		}

		@Override
		public VertexConsumer setUv(float u, float v) {
			current.u = u;
			current.v = v;
			return this;
		}

		@Override
		public VertexConsumer setUv1(int u, int v) {
			return this;
		}

		@Override
		public VertexConsumer setUv2(int u, int v) {
			current.light = v << 16 | u;
			return this;
		}

		@Override
		public VertexConsumer setNormal(float x, float y, float z) {
			current.normalX = x;
			current.normalY = y;
			current.normalZ = z;
			return this;
		}
	}

	private static int count(String text, String part) {
		int count = 0;
		for (int at = text.indexOf(part); at >= 0; at = text.indexOf(part, at + 1)) {
			count++;
		}
		return count;
	}

	private static boolean near(float a, float b) {
		return Math.abs(a - b) < 1.0E-4F;
	}

	private static void check(boolean condition, String message) {
		checks++;
		if (!condition) {
			throw new AssertionError(message);
		}
	}
}
