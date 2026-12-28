package rotp.core.client.ui.hud_layout;

/** An element's box at its default place this frame, at scale 1. */
@FunctionalInterface
public interface HudBoxSource {
	HudBox box(HudFrame frame);
}
