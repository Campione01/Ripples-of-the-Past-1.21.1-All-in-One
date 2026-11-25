package rotp.core.powersystem.standpower.type;

/**
 * The owner's rulings on the mouse buttons of a Stand that is not out. The right button (R773 pass 4f,
 * 「替身收回後不應該再因為右鍵防禦自動召喚；長按右鍵防禦只在替身召喚時為替身防禦，替身收回時右鍵為正常操作」) and the left one
 * (D5, 「替身收回時，左鍵要不要也改成一般操作」 - 「yes,all」): they drive the Stand only while it is out, its arms alone too.
 * With it recalled, taken away by a skill that leaves its bar up, or with the bar opened while it is away (the Stand HUD
 * key), every click is the player's own - an attack, a block mined, an item used, a shield raised - and none of the
 * Stand's punch, barrage, guard, heavy punch or grab brings it out, whatever modifier is held. A Stand that never comes
 * out ({@link NoSummonStandType}: Mr. President, Burning Down the House, Cheap Trick, Lonesome Me) has its bar as its only
 * controls and keeps both buttons. No game class here: the client's InputHandler and the HUD ask it.
 */
public final class StandAwayMouseButtons {
	private StandAwayMouseButtons() {}

	/** Whether a press of this key goes to vanilla instead of the Stand's controls. */
	public static boolean staysVanilla(boolean mouseButton, boolean standControls, boolean standOut) {
		return mouseButton && standControls && !standOut;
	}

	/** The own Stand is out for the mouse buttons: summoned, the arms alone too, and not on its way back. */
	public static boolean standOut(boolean hasStand, boolean neverSummons, boolean summoned, boolean fullBodyUnsummoning) {
		return hasStand && (neverSummons || summoned && !fullBodyUnsummoning);
	}

	/** The keys the rulings cover: the left and the right mouse button, which 1.16's attack and ability bars took. */
	public static boolean isMouseButton(boolean leftButton, boolean rightButton) {
		return leftButton || rightButton;
	}
}
