package rotp.core.api.client.render;

import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Read-only view of the running shader pack's programs, as Iris parsed them (includes expanded, preprocessed with the
 * pack's option values), for an addon that needs to know what the pack does with a pass. It carries no pack name.
 *
 * @param packKey identity of the loaded pack: the same object while the pack stays loaded, a new one after a pack load,
 *     an option change or a reload; compare with {@code ==}
 * @param dimension the dimension id whose program set was read ({@code minecraft:overworld})
 * @param weather the program Iris draws weather with ({@code gbuffers_weather}, or its fallback), if any
 * @param readers the programs that run after the weather pass, in pipeline order: per composite index its compute
 *     programs then its fragment program, then {@code final}
 * @param customVariables the pack's custom uniforms and variables, name to expression text; empty when unreadable
 */
public record ShaderPackPrograms(
		Object packKey,
		String dimension,
		Optional<Program> weather,
		List<Program> readers,
		Optional<Map<String, String>> customVariables) {

	public ShaderPackPrograms {
		readers = List.copyOf(readers);
		customVariables = customVariables.map(Map::copyOf);
	}

	/**
	 * One program.
	 *
	 * @param name the program's name ({@code gbuffers_weather}, {@code composite1}, {@code composite3_a})
	 * @param source the fragment source (the compute source for a compute program)
	 * @param drawBuffers the colour buffers it writes, by output location
	 * @param unknownDrawBuffers Iris found no draw buffer directive it could read
	 * @param programBlend the program's blend override
	 * @param bufferBlends per-buffer blend overrides, keyed by colour buffer number
	 */
	public record Program(
			String name,
			String source,
			List<Integer> drawBuffers,
			boolean unknownDrawBuffers,
			Blend programBlend,
			Map<Integer, Blend> bufferBlends) {

		public Program {
			drawBuffers = List.copyOf(drawBuffers);
			bufferBlends = Map.copyOf(bufferBlends);
		}
	}

	/** A blend setting; the four factors are GL enums and only meaningful for {@link Kind#MODE}. */
	public record Blend(Kind kind, int srcRgb, int dstRgb, int srcAlpha, int dstAlpha) {
		public static final Blend DEFAULT = new Blend(Kind.DEFAULT, 0, 0, 0, 0);
		public static final Blend OFF = new Blend(Kind.OFF, 0, 0, 0, 0);
		public static final Blend UNREADABLE = new Blend(Kind.UNREADABLE, 0, 0, 0, 0);

		public static Blend mode(int srcRgb, int dstRgb, int srcAlpha, int dstAlpha) {
			return new Blend(Kind.MODE, srcRgb, dstRgb, srcAlpha, dstAlpha);
		}

		public enum Kind {
			/** No override: the draw's own blend state. */
			DEFAULT,
			/** Blending disabled: the output replaces the target. */
			OFF,
			/** The given factors. */
			MODE,
			/** An override exists but could not be read. */
			UNREADABLE
		}
	}
}
