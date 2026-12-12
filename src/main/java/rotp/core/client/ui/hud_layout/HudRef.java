package rotp.core.client.ui.hud_layout;

/**
 * The vanilla boxes an element can be anchored to, computed once per frame ({@link HudRefs}). They are read, never moved.
 * <ul>
 * <li>{@link #HOTBAR_MAIN}: the hotbar attack indicator's slot, on the main arm's side.</li>
 * <li>{@link #HOTBAR_OFF}: the offhand frame, on the other side.</li>
 * <li>{@link #STATUS_LEFT}, {@link #STATUS_RIGHT}, {@link #STATUS_TOP}: the top line of the left and right status
 * columns (hearts, food...) and of both, from the last frame's {@code leftHeight} and {@code rightHeight}.</li>
 * <li>{@link #ACTION_BAR}: the action bar's box, reserved whether or not a message shows.</li>
 * <li>{@link #EFFECTS}: vanilla's effect rows; {@link #BOSS_BARS}: the boss bars of the last frame, where vanilla places
 * them. They may be drawn further right ({@link HudLayout#bossBars}), never lower.</li>
 * </ul>
 */
public enum HudRef {
	SCREEN,
	HOTBAR,
	HOTBAR_MAIN,
	HOTBAR_OFF,
	XP_SLOT,
	STATUS_LEFT,
	STATUS_RIGHT,
	STATUS_TOP,
	ACTION_BAR,
	CROSSHAIR,
	EFFECTS,
	BOSS_BARS
}
