package rotp.core.powersystem.standpower.type;

/**
 * The owner's rulings on the mouse buttons of a Stand that is not out. The right button (R773 pass 4f,
 * 「替身收回後不應該再因為右鍵防禦自動召喚；長按右鍵防禦只在替身召喚時為替身防禦，替身收回時右鍵為正常操作」) and the left one
 * (D5, 「替身收回時，左鍵要不要也改成一般操作」 - 「yes,all」): they drive the Stand only while it is out, its arms alone too.
 * With it recalled, or taken away by a skill that leaves its bar up, every click is the player's own - an attack, a block
 * mined, an item used, a shield raised - and none of the Stand's punch, barrage, guard, heavy punch or grab brings it out,
 * whatever modifier is held. A Stand that never comes out ({@link NoSummonStandType}: Mr. President, Burning Down the
 * House, Cheap Trick, Lonesome Me) has its bar as its only controls and keeps both buttons.
 * <p>
 * One exception, the arms' mode (R778 #802, 「進入明確的「手臂模式」，左右鍵與技能欄由替身手臂接管」; #812,
 * 「替身未召喚時按 變體鍵＋召喚鍵 進入手臂模式（開替身欄＋替身色滑鼠列）」, 「未進手臂模式且替身未召喚時，滑鼠左右鍵歸玩家」):
 * in it the clicks the arms alone can do go to them ({@link #armsTake}) and every other one stays the player's, a right
 * click with an item that has a use of its own too ({@link UsableInHand}).
 * <p>
 * No game class here: the client's InputHandler and the HUD ask it.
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

	/**
	 * Whether the Stand's arms take the clicks they can do.
	 *
	 * @param armsMode the arms' mode is on ({@link NoSummonStandType#standHudAfterArmsKey})
	 * @param wholeStandOut the Stand is out with its body, which takes every click then
	 * @param armsHaveAMove at least one move on the two buttons can be done by the arms alone
	 */
	public static boolean armsTake(boolean armsMode, boolean wholeStandOut, boolean armsHaveAMove) {
		return armsMode && !wholeStandOut && armsHaveAMove;
	}

	/** The keys the rulings cover: the left and the right mouse button, which 1.16's attack and ability bars took. */
	public static boolean isMouseButton(boolean leftButton, boolean rightButton) {
		return leftButton || rightButton;
	}
}
