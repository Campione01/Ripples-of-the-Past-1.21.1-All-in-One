package rotp.core.subsystems.soul.client.real;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import rotp.core.subsystems.soul.SoulRealLook;

/**
 * Which souls the realistic pass draws in a frame: those that may take the realistic look (under an open sky, still
 * rising) within {@link SoulRealLook#MAX_DISTANCE} of the camera, the soul the camera is first, then the nearest, at
 * most {@link SoulRealLook#MAX_VOLUMES}. Every other soul keeps its pixel look. No GL and no Minecraft class here.
 */
public final class SoulRealClaims {
	private SoulRealClaims() {}

	/**
	 * A soul in reach of the camera this frame.
	 *
	 * @param distance from the camera, blocks
	 * @param eligible it may take the realistic look (open sky, still rising)
	 * @param own      the camera is this soul (its own view)
	 */
	public record Candidate<T>(T soul, double distance, boolean eligible, boolean own) {}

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
