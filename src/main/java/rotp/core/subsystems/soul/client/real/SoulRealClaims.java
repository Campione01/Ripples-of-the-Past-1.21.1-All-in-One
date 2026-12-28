package rotp.core.subsystems.soul.client.real;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import rotp.core.subsystems.soul.SoulRealLook;

/**
 * Which souls the realistic pass draws in a frame: those that may take the realistic look (under an open sky, still
 * rising) and that the camera sees within {@link SoulRealLook#MAX_DISTANCE}, the soul the camera is first, then the
 * nearest, at most {@link SoulRealLook#MAX_VOLUMES}. Every other soul keeps its pixel look. The frame's camera is placed
 * only when the level is drawn, so the souls in reach are found at frame start ({@link #inReach}, for the scene's depth
 * and the targets) and chosen from among them then ({@link #choose}). No GL and no Minecraft class here.
 */
public final class SoulRealClaims {
	/**
	 * At frame start, how much farther than {@link SoulRealLook#MAX_DISTANCE} from the camera entity's eyes a soul may be
	 * and still be in reach: the camera behind them in third person, and the frame's motion.
	 */
	public static final double REACH_SLACK = 8.0;

	private SoulRealClaims() {}

	/**
	 * A soul near the camera this frame.
	 *
	 * @param distance from the camera, blocks
	 * @param eligible it may take the realistic look (open sky, still rising) and, when chosen, the camera sees it
	 * @param own      the camera is this soul (its own view)
	 */
	public record Candidate<T>(T soul, double distance, boolean eligible, boolean own) {}

	/**
	 * At frame start, with distances from the camera entity's eyes: every soul that may take the realistic look and that
	 * the frame's camera may have within {@link SoulRealLook#MAX_DISTANCE}, however many; none unless the pass is
	 * {@code ready}.
	 */
	public static <T> List<Candidate<T>> inReach(List<Candidate<T>> candidates, boolean ready) {
		List<Candidate<T>> out = new ArrayList<>();
		if (!ready) {
			return out;
		}
		for (Candidate<T> c : candidates) {
			if (c.eligible() && (c.own() || c.distance() <= SoulRealLook.MAX_DISTANCE + REACH_SLACK)) {
				out.add(c);
			}
		}
		return out;
	}

	/**
	 * The souls drawn as volumes, in the order of their slots in the pass; none unless the pass is {@code ready} (built,
	 * its noise baked, nothing failed since the last reload).
	 */
	public static <T> List<T> choose(List<Candidate<T>> candidates, boolean ready) {
		if (!ready) {
			return List.of();
		}
		List<Candidate<T>> chosen = new ArrayList<>();
		for (Candidate<T> c : candidates) {
			if (c.eligible() && (c.own() || c.distance() <= SoulRealLook.MAX_DISTANCE)) {
				chosen.add(c);
			}
		}
		chosen.sort(Comparator.<Candidate<T>, Boolean>comparing(c -> !c.own()).thenComparingDouble(Candidate::distance));
		List<T> out = new ArrayList<>(SoulRealLook.MAX_VOLUMES);
		for (int i = 0; i < chosen.size() && i < SoulRealLook.MAX_VOLUMES; i++) {
			out.add(chosen.get(i).soul());
		}
		return out;
	}
}
