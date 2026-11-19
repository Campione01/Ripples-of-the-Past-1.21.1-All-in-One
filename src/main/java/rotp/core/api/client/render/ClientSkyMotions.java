package rotp.core.api.client.render;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import javax.annotation.Nullable;

import org.jetbrains.annotations.ApiStatus;

import rotp.core.core.JojoMod;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

/**
 * Owner-keyed motion for the vanilla client sky: a cloud-time offset that makes the clouds race, and a star trail.
 *
 * <p>Among active providers the highest priority wins; equal priorities are ordered by owner ID. Registration order
 * does not matter. With no provider registered, or none that answers for the level, the clouds and stars are
 * vanilla's and a frame costs one empty-list check per hook. A provider that fails is logged once and left out.</p>
 *
 * <p>Clouds: the offset is added to the game time the vanilla clouds scroll by, in LevelRenderer.renderClouds, so it
 * does nothing where the sky is replaced ({@link ClientSkyRenderers}), the clouds are suppressed, or a shader pack
 * draws its own clouds.</p>
 *
 * <p>Stars: the star buffer (vanilla's, or a {@link ClientStarFields} field's) is drawn again at earlier rotations
 * of the sky, each with a lower brightness, so that every star leaves a fading arc. Each extra draw costs one pass
 * over the buffer; there are at most {@value #MAX_TRAIL_SAMPLES} in all. Shader packs draw their own stars, and no
 * trail is drawn with one in use.</p>
 */
@OnlyIn(Dist.CLIENT)
public final class ClientSkyMotions {
	public static final int DEFAULT_PRIORITY = 0;
	/** A longer trail is cut to this. */
	public static final float MAX_TRAIL_DEGREES = 90.0F;
	/** A shorter trail is not drawn. */
	public static final float MIN_TRAIL_DEGREES = 0.05F;
	/** Draws of the star buffer for one frame, the star itself included. */
	public static final int MAX_TRAIL_SAMPLES = 24;
	/** Samples are spaced about this far apart, so that a star (about 0.25 degrees wide) leaves a line, not dots. */
	public static final float DEGREES_PER_SAMPLE = 0.5F;
	/** The brightest part of the trail, next to the star, as a share of the star's own brightness. */
	public static final float TRAIL_PEAK_ALPHA = 0.6F;

	private static final Map<ResourceLocation, Registration> PROVIDERS = new LinkedHashMap<>();
	private static final Set<String> REPORTED = new HashSet<>();
	private static volatile List<Registration> snapshot = List.of();

	private ClientSkyMotions() {}

	public static synchronized void register(ResourceLocation owner, ClientSkyMotionProvider provider) {
		register(owner, DEFAULT_PRIORITY, provider);
	}

	public static synchronized void register(ResourceLocation owner, int priority, ClientSkyMotionProvider provider) {
		Objects.requireNonNull(owner, "owner");
		Objects.requireNonNull(provider, "provider");
		if (PROVIDERS.putIfAbsent(owner, new Registration(owner, priority, provider)) != null) {
			throw new IllegalStateException("Duplicate client sky motion provider: " + owner);
		}
		publishSnapshot();
	}

	/** Ticks added to the vanilla clouds' time this frame; 0 with no motion, and for a value that is not a finite number. */
	@ApiStatus.Internal
	public static double cloudTimeOffsetTicks(@Nullable ClientLevel level, float partialTick) {
		Resolved resolved = resolve(level);
		if (resolved == null) {
			return 0.0D;
		}
		try {
			double offset = resolved.motion().cloudTimeOffsetTicks(partialTick);
			return Double.isFinite(offset) ? offset : 0.0D;
		}
		catch (RuntimeException error) {
			logFailure(resolved.owner(), "cloud time", error);
			return 0.0D;
		}
	}

	/** The star trail this frame in degrees: 0 with none (or too short to draw), cut to {@link #MAX_TRAIL_DEGREES}. */
	@ApiStatus.Internal
	public static float starTrailDegrees(@Nullable ClientLevel level, float partialTick) {
		Resolved resolved = resolve(level);
		if (resolved == null) {
			return 0.0F;
		}
		try {
			return limitTrail(resolved.motion().starTrailDegrees(partialTick));
		}
		catch (RuntimeException error) {
			logFailure(resolved.owner(), "star trail", error);
			return 0.0F;
		}
	}

	static float limitTrail(float degrees) {
		if (!Float.isFinite(degrees) || Math.abs(degrees) < MIN_TRAIL_DEGREES) {
			return 0.0F;
		}
		return Math.max(-MAX_TRAIL_DEGREES, Math.min(MAX_TRAIL_DEGREES, degrees));
	}

	/** How many times the star buffer is drawn for a trail of this length, the star's own draw included; 1 with no trail. */
	@ApiStatus.Internal
	public static int trailSampleCount(float trailDegrees) {
		float length = Math.abs(limitTrail(trailDegrees));
		if (length == 0.0F) {
			return 1;
		}
		return Math.max(2, Math.min(MAX_TRAIL_SAMPLES, (int) Math.ceil(length / DEGREES_PER_SAMPLE) + 1));
	}

	/**
	 * The turn of the sky, in degrees about its axis, for each draw: 0 for the star itself, then back along the trail
	 * (a positive trail goes back in time, so its turns are negative) to the trail's full length.
	 */
	@ApiStatus.Internal
	public static float[] trailTurns(float trailDegrees) {
		float length = limitTrail(trailDegrees);
		int samples = trailSampleCount(length);
		float[] turns = new float[samples];
		for (int k = 1; k < samples; k++) {
			turns[k] = -length * k / (samples - 1);
		}
		return turns;
	}

	/**
	 * The brightness of draw k of n, as a share of the star's own: 1 for the star, then {@link #TRAIL_PEAK_ALPHA}
	 * falling to near 0 at the far end of the trail.
	 */
	@ApiStatus.Internal
	public static float trailAlpha(int k, int n) {
		if (k <= 0) {
			return 1.0F;
		}
		float rest = 1.0F - (float) k / n;
		return TRAIL_PEAK_ALPHA * rest * rest;
	}

	@Nullable
	private static Resolved resolve(@Nullable ClientLevel level) {
		List<Registration> registrations = snapshot;
		if (registrations.isEmpty()) {
			return null;
		}
		ClientSkyMotionQuery query = new ClientSkyMotionQuery(level);
		for (Registration registration : registrations) {
			try {
				ClientSkyMotion motion = registration.provider().motion(query);
				if (motion != null) {
					return new Resolved(registration.owner(), motion);
				}
			}
			catch (RuntimeException error) {
				logFailure(registration.owner(), "motion resolution", error);
			}
		}
		return null;
	}

	private static void logFailure(ResourceLocation owner, String phase, RuntimeException error) {
		boolean first;
		synchronized (REPORTED) {
			first = REPORTED.add(owner + "/" + phase);
		}
		if (first) {
			JojoMod.getLogger().error("Client sky motion provider {} failed during {}.", owner, phase, error);
		}
	}

	private static void publishSnapshot() {
		List<Registration> registrations = new ArrayList<>(PROVIDERS.values());
		registrations.sort(Comparator.<Registration>comparingInt(Registration::priority).reversed().thenComparing(Registration::owner));
		snapshot = List.copyOf(registrations);
	}

	static synchronized List<ResourceLocation> registeredOwners() {
		return List.copyOf(PROVIDERS.keySet());
	}

	static List<ResourceLocation> resolutionOrder() {
		return snapshot.stream().map(Registration::owner).toList();
	}

	static synchronized void resetForTests() {
		PROVIDERS.clear();
		snapshot = List.of();
		synchronized (REPORTED) {
			REPORTED.clear();
		}
	}

	private record Registration(ResourceLocation owner, int priority, ClientSkyMotionProvider provider) {}

	private record Resolved(ResourceLocation owner, ClientSkyMotion motion) {}
}
