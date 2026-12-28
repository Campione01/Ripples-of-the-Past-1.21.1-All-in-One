package rotp.addons.sbrextras.client.guns;

/** Where the ammo readout sits beside the hotbar. Pure. */
public final class GunAmmoReadout {
    public static final int LINE = 10;

    private GunAmmoReadout() {}

    /** From the attack indicator's hotbar slot outward, on the main arm's side. */
    public static int x(int guiWidth, int textWidth, boolean mainArmRight) {
        int centre = guiWidth / 2;
        return mainArmRight ? centre + 97 : centre - 97 - textWidth;
    }

    /** Centred on the hotbar's middle row, one line per held gun. */
    public static int y(int guiHeight, int lines, int lineHeight) {
        return guiHeight - 11 - (height(lines, lineHeight) + 1) / 2;
    }

    public static int height(int lines, int lineHeight) {
        return Math.max(0, lines - 1) * LINE + lineHeight;
    }
}
