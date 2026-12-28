package rotp.core.api.client.camera;

import java.util.ArrayList;
import java.util.List;

import org.jetbrains.annotations.ApiStatus;

import rotp.core.config.client.ClientModSettings;

/**
 * A short camera shake that fades out, for the core's heavy hits and for add-ons, so that each does not roll its own.
 * It follows the player's Camera shake setting (off by default, then nothing is kept), its strength, and vanilla's
 * Distortion Effects (Screen Effect Scale) accessibility option: at 0 there is no shake. Only the angles the view is drawn
 * with move; the player's own rotation, aim and movement do not. Client thread only.
 */
public final class CameraShake {
	/** Degrees at the peak of a shake of strength 1, with the player's strength and Distortion Effects at full. */
	public static final float MAX_DEGREES = 2.0F;
	/** The longest shake, 2 seconds. */
	public static final int MAX_TICKS = 40;
	/** Shakes kept at once; a new one beyond this replaces the oldest. */
	public static final int MAX_SHAKES = 8;

	private static final Shakes CLIENT = new Shakes();

	private CameraShake() {}

	/**
	 * Shakes the local player's view.
	 * @param strength 0 to 1 (clamped): 1 peaks at {@link #MAX_DEGREES} before the player's own scales
	 * @param ticks how long it takes to fade out, 1 to {@link #MAX_TICKS} (clamped)
	 */
	public static void request(float strength, int ticks) {
		ClientModSettings.Settings settings = ClientModSettings.getInstance() != null ? ClientModSettings.getSettingsReadOnly() : null;
		if (settings != null && settings.cameraShake && settings.cameraShakeStrength > 0.0F) {
			CLIENT.add(strength, ticks);
		}
	}

	@ApiStatus.Internal
	public static Shakes client() {
		return CLIENT;
	}

	/** The running shakes on a clock of their own, advanced once per unpaused client tick. */
	@ApiStatus.Internal
	public static final class Shakes {
		// about 13, 10 and 16 Hz on the three axes, so the view does not trace a line
		private static final float PITCH_RATE = 0.65F * 2.0F * (float) Math.PI;
		private static final float YAW_RATE = 0.5F * 2.0F * (float) Math.PI;
		private static final float ROLL_RATE = 0.8F * 2.0F * (float) Math.PI;
		private static final float GOLDEN_ANGLE = 2.3999631F;

		private final List<Shake> shakes = new ArrayList<>();
		private long clock;
		private int added;

		private static final class Shake {
			final float strength;
			final int ticks;
			final float phase;
			/**
			 * Its start on the clock, partial ticks in: the first frame that draws it, else the first tick after it came. A
			 * request made between two ticks or inside one gets its whole length from then on, its peak included.
			 */
			double start = Double.NaN;

			Shake(float strength, int ticks, float phase) {
				this.strength = strength;
				this.ticks = ticks;
				this.phase = phase;
			}

			float envelope(float elapsed) {
				if (elapsed < 0.0F || elapsed >= ticks) {
					return 0.0F;
				}
				float left = 1.0F - elapsed / ticks;
				return strength * left * left;
			}
		}

		public void add(float strength, int ticks) {
			float unit = Float.isFinite(strength) ? Math.max(0.0F, Math.min(1.0F, strength)) : 0.0F;
			if (unit <= 0.0F) {
				return;
			}
			if (shakes.size() >= MAX_SHAKES) {
				shakes.removeFirst();
			}
			shakes.add(new Shake(unit, Math.max(1, Math.min(MAX_TICKS, ticks)), ++added * GOLDEN_ANGLE));
		}

		public void tick() {
			clock++;
			for (Shake shake : shakes) {
				if (Double.isNaN(shake.start)) {
					shake.start = clock;
				}
			}
			shakes.removeIf(shake -> clock - shake.start >= shake.ticks);
		}

		public boolean isEmpty() {
			return shakes.isEmpty();
		}

		public void clear() {
			shakes.clear();
		}

		/**
		 * Pitch, yaw and roll in degrees to add to the view now. The strongest shake leads; shakes do not add up, so no
		 * angle ever passes {@link #MAX_DEGREES}.
		 * @param playerStrength the player's Camera shake strength, 0 to 1
		 * @param distortionEffects vanilla's Distortion Effects option, 0 to 1
		 * @return false when nothing moves
		 */
		public boolean angles(float partialTick, float playerStrength, float distortionEffects, float[] out) {
			out[0] = out[1] = out[2] = 0.0F;
			double now = clock + (double) partialTick;
			for (Shake shake : shakes) {
				if (Double.isNaN(shake.start)) {
					shake.start = now;
				}
			}
			float scale = unit(playerStrength) * unit(distortionEffects);
			Shake lead = null;
			float peak = 0.0F;
			float leadElapsed = 0.0F;
			if (scale > 0.0F) {
				for (Shake shake : shakes) {
					float elapsed = (float) (now - shake.start);
					float envelope = shake.envelope(elapsed);
					if (envelope > peak) {
						peak = envelope;
						lead = shake;
						leadElapsed = elapsed;
					}
				}
			}
			if (lead == null) {
				return false;
			}
			float degrees = MAX_DEGREES * peak * scale;
			out[0] = degrees * (float) Math.sin(leadElapsed * PITCH_RATE + lead.phase);
			out[1] = degrees * 0.8F * (float) Math.sin(leadElapsed * YAW_RATE + lead.phase * 1.7F);
			out[2] = degrees * 0.6F * (float) Math.sin(leadElapsed * ROLL_RATE + lead.phase * 2.3F);
			return true;
		}

		private static float unit(float value) {
			return Float.isFinite(value) ? Math.max(0.0F, Math.min(1.0F, value)) : 0.0F;
		}
	}
}
