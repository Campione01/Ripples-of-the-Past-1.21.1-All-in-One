package rotp.core.client.entityanim;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.LoggerContext;
import org.apache.logging.log4j.core.appender.AbstractAppender;
import org.apache.logging.log4j.core.config.Property;
import org.joml.Vector3f;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import net.minecraft.client.animation.AnimationChannel;
import net.minecraft.resources.ResourceLocation;

import rotp.core.client.entityanim.molang.KeyframesMolangEngine;
import rotp.core.client.entityanim.molang.animelement.AnimationChannelQuery;
import rotp.core.client.entityanim.molang.animelement.IAnimationChannel;
import rotp.core.client.entityanim.molang.animelement.KeyframeQuery;
import rotp.core.core.JojoMod;

/**
 * Bedrock and GeckoLib read a bone's scale given as one number or one Molang string as that scale on all three
 * axes: for the whole channel, for one keyframe, and as a keyframe's {@code vector} or {@code post}. The parser
 * used to throw on it and the loader dropped the whole clip (R775 PFB-7: a player's Dark Blue Moon clips).
 * Vectors read as before, and a channel the parser still rejects is reported with its file, clip, bone and channel.
 */
public final class AnimationScalarScaleSmokeTest {
	private AnimationScalarScaleSmokeTest() {}

	private static final ResourceLocation FILE = ResourceLocation.fromNamespaceAndPath(
			JojoMod.MOD_ID, "animations/fixture_scalar_scale.animation.json");
	private static final String PACK = "mod/" + JojoMod.MOD_ID;
	private static final float S = 1.5F;

	private record Scalar(String scale, float[] times, boolean molang) {}

	/** Clip name: its scale channel, where each keyframe is the same as [1.5, 1.5, 1.5]. Names end in no digit. */
	private static final Map<String, Scalar> SCALARS = new LinkedHashMap<>();
	static {
		SCALARS.put("channel_number", new Scalar("1.5", times(0), false));
		SCALARS.put("channel_number_text", new Scalar("\"1.5\"", times(0), false));
		SCALARS.put("channel_molang", new Scalar("\"0.75 * 2\"", times(0), true));
		SCALARS.put("keyframe_numbers", new Scalar("{ \"0.0\": 1.5, \"0.5\": 1.5 }", times(0, 0.5F), false));
		SCALARS.put("keyframe_molang", new Scalar("{ \"0.0\": \"0.75 * 2\", \"0.5\": \"3 / 2\" }", times(0, 0.5F), true));
		SCALARS.put("keyframe_vector_field", new Scalar(
				"{ \"0.0\": { \"vector\": 1.5, \"easing\": \"linear\" }, \"0.5\": { \"vector\": \"0.75 * 2\" } }", times(0, 0.5F), false));
		SCALARS.put("single_keyframe_object", new Scalar("{ \"vector\": 1.5 }", times(0), false));
		SCALARS.put("bedrock_post", new Scalar("{ \"0.0\": { \"post\": 1.5, \"lerp_mode\": \"linear\" } }", times(0), false));
		SCALARS.put("bedrock_pre_post", new Scalar(
				"{ \"0.0\": { \"pre\": 0.5, \"post\": 1.5 }, \"0.5\": { \"pre\": \"0.25 * 2\", \"post\": \"0.75 * 2\" } }",
				times(0, 0.5F), false));
		SCALARS.put("gecko_post_vector", new Scalar(
				"{ \"0.0\": { \"post\": { \"vector\": 1.5 } }, \"0.5\": { \"pre\": { \"vector\": 0.5 }, \"post\": { \"vector\": \"3 / 2\" } } }",
				times(0, 0.5F), false));
	}

	private static final String VECTORS = """
			{ "animation_length": 2, "bones": { "a": {
				"scale": { "0.0": [1, 2, 3], "0.5": { "vector": [4, 5, 6], "easing": "linear" }, "1.0": { "post": [7, 8, 9] },
					"1.5": { "pre": [0, 0, 0], "post": { "vector": [10, 11, "6 * 2"] } } },
				"rotation": [10, 20, 30],
				"position": { "0.0": ["0.5 * 2", 2, 3] } } } }""";

	/** Clip name: its bone, its channel and the channel the parser still rejects. */
	private static final Map<String, String[]> REJECTED = new LinkedHashMap<>();
	static {
		// only a scale stands for three axes as one value
		REJECTED.put("rotation_number", new String[] { "arm", "rotation", "5" });
		REJECTED.put("position_molang", new String[] { "arm", "position", "\"0.75 * 2\"" });
		REJECTED.put("scale_without_value", new String[] { "leg", "scale", "{ \"0.0\": { \"lerp_mode\": \"linear\" } }" });
		REJECTED.put("scale_two_values", new String[] { "leg", "scale", "[1, 2]" });
		REJECTED.put("scale_flag", new String[] { "leg", "scale", "true" });
	}

	public static void main(String[] args) {
		KeyframesMolangEngine.init();
		List<LogEvent> events = captureLoaderLog();

		StringBuilder clips = new StringBuilder();
		SCALARS.forEach((name, scalar) -> clip(clips, name,
				"{ \"animation_length\": 1, \"bones\": { \"a\": { \"scale\": " + scalar.scale() + " } } }"));
		clip(clips, "vectors", VECTORS);
		REJECTED.forEach((name, channel) -> clip(clips, name, "{ \"animation_length\": 1, \"bones\": { \""
				+ channel[0] + "\": { \"" + channel[1] + "\": " + channel[2] + " } } }"));
		JsonObject file = JsonParser.parseString("{ \"geckolib_format_version\": 2, \"animations\": { " + clips + " } }")
				.getAsJsonObject();

		AnimationSet.Builder set = new AnimationSet.Builder();
		AnimationLoader.addAnimsToAnimSet(file, set, FILE, PACK);

		int keyframes = 0;
		for (Map.Entry<String, Scalar> entry : SCALARS.entrySet()) {
			String name = entry.getKey();
			Scalar scalar = entry.getValue();
			KeyframeQuery[] scale = channel(set, name, "a", AnimationChannel.Targets.SCALE);
			check(scale.length == scalar.times().length, name + ": " + scale.length + " scale keyframes, not " + scalar.times().length);
			for (int i = 0; i < scale.length; i++) {
				check(scale[i].getKeyframe().timestamp() == scalar.times()[i],
						name + ": keyframe " + i + " at " + scale[i].getKeyframe().timestamp() + ", not " + scalar.times()[i]);
				scale[i].evaluate();
				check(scale[i].getKeyframe().target().equals(new Vector3f(S, S, S)),
						name + ": keyframe " + i + " scales by " + scale[i].getKeyframe().target() + ", not [" + S + ", " + S + ", " + S + "]");
				keyframes++;
			}
			if (scalar.molang()) {
				check(!scale[0].isNumericLiteral(), name + ": a Molang scale was read as a fixed number");
			}
		}

		KeyframeQuery[] scale = channel(set, "vectors", "a", AnimationChannel.Targets.SCALE);
		float[][] expected = { { 1, 2, 3 }, { 4, 5, 6 }, { 7, 8, 9 }, { 10, 11, 12 } };
		check(scale.length == expected.length, "vectors: " + scale.length + " scale keyframes, not " + expected.length);
		for (int i = 0; i < expected.length; i++) {
			scale[i].evaluate();
			checkVector("vectors scale keyframe " + i, scale[i], expected[i]);
		}
		KeyframeQuery[] rotation = channel(set, "vectors", "a", AnimationChannel.Targets.ROTATION);
		checkVector("vectors rotation", rotation[0], new float[] { 10, 20, 30 });
		KeyframeQuery[] position = channel(set, "vectors", "a", AnimationChannel.Targets.POSITION);
		position[0].evaluate();
		checkVector("vectors position", position[0], new float[] { 1, 2, 3 });

		for (Map.Entry<String, String[]> entry : REJECTED.entrySet()) {
			String name = entry.getKey();
			String bone = entry.getValue()[0];
			String channel = entry.getValue()[1];
			check(!set.namedAnimations.containsKey(name), name + ": a malformed " + channel + " channel was loaded");
			List<String> lines = events.stream()
					.filter(event -> event.getLevel() == Level.ERROR)
					.map(event -> event.getMessage().getFormattedMessage())
					.filter(line -> line.contains("animation " + name + " "))
					.toList();
			check(lines.size() == 1, name + ": " + lines.size() + " error lines, not 1");
			String line = lines.get(0);
			for (String part : List.of(FILE.toString(), PACK, "bone " + bone, "channel " + channel)) {
				check(line.contains(part), name + ": the error does not name " + part + ": " + line);
			}
		}
		long otherErrors = events.stream()
				.filter(event -> event.getLevel().isMoreSpecificThan(Level.WARN))
				.filter(event -> REJECTED.keySet().stream().noneMatch(name -> mentions(event, "animation " + name + " ")))
				.count();
		check(otherErrors == 0, otherErrors + " warning or error line(s) for clips that read");

		System.out.println("Animation scalar scale smoke test passed: " + SCALARS.size() + " clips with one-value scales ("
				+ keyframes + " keyframes) read as [s, s, s], vector scale, rotation and position read as before, and "
				+ REJECTED.size() + " malformed channels are errors naming file, clip, bone and channel.");
	}

	private static float[] times(float... times) {
		return times;
	}

	private static void clip(StringBuilder clips, String name, String json) {
		if (clips.length() > 0) clips.append(", ");
		clips.append('"').append(name).append("\": ").append(json);
	}

	private static KeyframeQuery[] channel(AnimationSet.Builder set, String clip, String bone, AnimationChannel.Target target) {
		check(set.namedAnimations.containsKey(clip), clip + ": the clip was not loaded");
		RotpAnimDefinition anim = set.namedAnimations.get(clip).get(0);
		List<IAnimationChannel> channels = anim.boneChannels(bone);
		check(channels != null, clip + ": no channels on " + bone);
		for (IAnimationChannel channel : channels) {
			if (channel.target() == target && channel instanceof AnimationChannelQuery query) {
				return query.rotpKeyframes();
			}
		}
		throw new AssertionError(clip + ": no " + target + " channel on " + bone);
	}

	private static void checkVector(String where, KeyframeQuery keyframe, float[] expected) {
		Vector3f actual = keyframe.getKeyframe().target();
		check(actual.equals(new Vector3f(expected[0], expected[1], expected[2])),
				where + " is " + actual + ", not [" + expected[0] + ", " + expected[1] + ", " + expected[2] + "]");
	}

	private static boolean mentions(LogEvent event, String text) {
		return event.getMessage().getFormattedMessage().contains(text);
	}

	private static List<LogEvent> captureLoaderLog() {
		List<LogEvent> events = Collections.synchronizedList(new ArrayList<>());
		AbstractAppender appender = new AbstractAppender("scalar-scale-capture", null, null, true, Property.EMPTY_ARRAY) {
			@Override
			public void append(LogEvent event) {
				events.add(event.toImmutable());
			}
		};
		appender.start();
		LoggerContext context = (LoggerContext) LogManager.getContext(false);
		context.getConfiguration().getRootLogger().addAppender(appender, Level.ALL, null);
		context.updateLoggers();
		JojoMod.getLogger().error("scalar scale capture probe");
		check(events.stream().anyMatch(event -> mentions(event, "scalar scale capture probe")),
				"the test cannot see the loader's log, so it could not tell an error from silence");
		events.clear();
		return events;
	}

	private static void check(boolean condition, String message) {
		if (!condition) {
			throw new AssertionError(message);
		}
	}
}
