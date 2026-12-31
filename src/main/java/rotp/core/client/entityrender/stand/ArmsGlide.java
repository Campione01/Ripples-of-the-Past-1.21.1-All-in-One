package rotp.core.client.entityrender.stand;

import java.util.ArrayList;
import java.util.List;

import javax.annotation.Nullable;

import org.joml.Quaternionf;
import org.joml.Vector3f;

import rotp.core.client.entityrender.stand.GuardInView.Move;

/**
 * Takes the jumps out of what {@link GuardInView} does to a Stand's arms while its user looks around: where an arm touches the
 * crosshair the place wanted for it changes from one frame to the next. The arms follow every steady change at once; at a
 * jump they keep the difference to where they were and lose it over {@link #GLIDE_TICKS}, so that they rest exactly where
 * they are wanted. One for each Stand entity, on the client's render thread; by the frame's own time, so a frame drawn in
 * several passes gets the same answer in each.
 */
public final class ArmsGlide {
	public static final float GLIDE_TICKS = 4;
	/** A step from one frame to the next that is no jump: a quick turn of the head moves the arms by less. */
	private static final float STEADY_DEGREES = 6;
	private static final float STEADY_PX = 0.75F;
	/** The arms were not drawn in between, or the clock went back: they start anew. */
	private static final float LONGEST_FRAME_TICKS = 2;

	private static final class Arm {
		final Quaternionf wantedTurn = new Quaternionf();
		final Vector3f wantedShift = new Vector3f();
		/** Added to the wanted turn and shift where the glide began. */
		final Quaternionf offTurn = new Quaternionf();
		final Vector3f offShift = new Vector3f();
		float glideStart = Float.NEGATIVE_INFINITY;
	}

	/** What the arms do. */
	public enum Doing { GUARD, BLOW, REST_FROM_BARRAGE }

	private final List<Arm> arms = new ArrayList<>(2);
	@Nullable private Doing doing;
	private float lastTicks = Float.NEGATIVE_INFINITY;

	/**
	 * @param doing with something else than in the last frame the arms are where they are wanted at once
	 * @param ticks the Stand's age with the part of a tick of this frame
	 * @param wanted one for each arm, or none at all for arms that stay as they are
	 * @param count how many arms there are
	 * @return one for each arm, or none where nothing is to be done
	 */
	public List<Move> follow(Doing doing, float ticks, List<Move> wanted, int count) {
		boolean anew = doing != this.doing || ticks < lastTicks || ticks - lastTicks > LONGEST_FRAME_TICKS || arms.size() != count;
		this.doing = doing;
		lastTicks = ticks;
		if (anew) {
			arms.clear();
			for (int i = 0; i < count; i++) arms.add(new Arm());
		}
		boolean glides = false;
		List<Move> now = new ArrayList<>(count);
		for (int i = 0; i < count; i++) {
			Arm arm = arms.get(i);
			Quaternionf turn = wanted.isEmpty() ? new Quaternionf() : new Quaternionf(wanted.get(i).turn());
			Vector3f shift = wanted.isEmpty() ? new Vector3f() : new Vector3f(wanted.get(i).shift());
			if (!anew && isJump(arm, turn, shift)) {
				float left = left(arm, ticks);
				// where it was a moment ago, seen from where it is wanted now
				Quaternionf was = new Quaternionf().slerp(arm.offTurn, left).mul(arm.wantedTurn);
				Vector3f wasShift = new Vector3f(arm.wantedShift).fma(left, arm.offShift);
				arm.offTurn.set(was).mul(new Quaternionf(turn).conjugate()).normalize();
				arm.offShift.set(wasShift).sub(shift);
				arm.glideStart = ticks;
			}
			arm.wantedTurn.set(turn);
			arm.wantedShift.set(shift);
			float left = left(arm, ticks);
			if (left > 0) {
				glides = true;
				turn = new Quaternionf().slerp(arm.offTurn, left).mul(turn);
				shift.fma(left, arm.offShift);
			}
			now.add(new Move(turn, shift));
		}
		return glides ? now : wanted;
	}

	private static boolean isJump(Arm arm, Quaternionf turn, Vector3f shift) {
		// between two turns: their dot is the cosine of half the angle
		float cosine = Math.min(Math.abs(arm.wantedTurn.dot(turn)), 1);
		return Math.toDegrees(2 * Math.acos(cosine)) > STEADY_DEGREES || arm.wantedShift.distance(shift) > STEADY_PX;
	}

	/** Of the difference at the glide's start: quick at first, still at its end. */
	private static float left(Arm arm, float ticks) {
		float togo = 1 - (ticks - arm.glideStart) / GLIDE_TICKS;
		return togo > 0 ? togo * togo : 0;
	}
}
