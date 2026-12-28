package rotp.core.client.ui.hud_layout;

import javax.annotation.Nullable;

import rotp.core.config.client.ClientModSettings.HudPlacement;

/**
 * Where one element is drawn this pass. Placed by the player: its pivot at the stored offset from its anchor, at the
 * stored scale, then clamped onto the screen (the stored values are never rewritten). Not placed: its default box, or its
 * compact one where packing took that, moved by packing when it had to make room, clamped only then. An XP slot loser is
 * hidden.
 */
public final class HudResolver {
	private HudResolver() {}

	public static Placement.Fixed resolve(@Nullable HudSpec spec, HudBox box, @Nullable HudPlacement entry,
			@Nullable HudPacker.Result packed, HudFrame frame) {
		if (spec == null) {
			return new Placement.Fixed(true, false, box, box, 1);
		}
		if (entry != null) {
			int g = Math.max(1, frame.guiScale());
			int steps = spec.scalable() ? HudPlacementMath.scaleSteps(entry.scale, g) : g;
			int width = HudPlacementMath.scaled(box.w(), steps, g);
			int height = HudPlacementMath.scaled(box.h(), steps, g);
			HudBox target = HudPlacementMath.target(spec.anchor(), frame, HudPlacementMath.clampOffset(entry.dx),
					HudPlacementMath.clampOffset(entry.dy), width, height);
			target = HudPlacementMath.clamp(target, frame.width(), frame.height());
			return new Placement.Fixed(true, true, box, target, steps / (float) g);
		}
		if (packed != null && packed.slotLosers().contains(spec.id())) {
			return new Placement.Fixed(false, false, box, box, 1);
		}
		if (packed != null && packed.compacted().contains(spec.id())) {
			box = packed.defaults().get(spec.id());
		}
		int[] shift = packed != null ? packed.shift(spec.id()) : new int[] {0, 0};
		if (shift[0] == 0 && shift[1] == 0) {
			return new Placement.Fixed(true, false, box, box, 1);
		}
		HudBox target = clampPushed(box.moved(shift[0], shift[1]), frame);
		return new Placement.Fixed(true, false, box, target, 1);
	}

	/** A pushed box comes back onto the screen, except on an axis where it is larger than the screen. */
	static HudBox clampPushed(HudBox box, HudFrame frame) {
		int x = box.w() > frame.width() ? box.x() : Math.max(0, Math.min(frame.width() - box.w(), box.x()));
		int y = box.h() > frame.height() ? box.y() : Math.max(0, Math.min(frame.height() - box.h(), box.y()));
		return box.at(x, y);
	}

	/** Whether the placement draws exactly where the element's code does, so no pose is pushed. */
	public static boolean isIdentity(Placement.Fixed placement) {
		return placement.scale() == 1 && placement.screenBox().x() == placement.defaultBox().x()
				&& placement.screenBox().y() == placement.defaultBox().y();
	}
}
