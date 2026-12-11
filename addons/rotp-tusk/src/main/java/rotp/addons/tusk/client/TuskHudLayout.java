package rotp.addons.tusk.client;

import net.minecraft.client.gui.Gui;

/** Where the Tusk bars sit above the vanilla status bars (0.8.0 TuskHudLayout). */
public final class TuskHudLayout {
    public static int x(int width) {
        return width / 2 - 91;
    }

    public static int nailsY(Gui gui, int height) {
        return Math.max(20, height - Math.max(49, Math.max(gui.leftHeight, gui.rightHeight)) - 9);
    }

    public static void reserve(Gui gui, int height, int top) {
        int reserved = height - top + 5;
        gui.leftHeight = Math.max(gui.leftHeight, reserved);
        gui.rightHeight = Math.max(gui.rightHeight, reserved);
    }

    public static int spinY(Gui gui, int height) {
        return nailsY(gui, height) - 13;
    }

    private TuskHudLayout() {}
}
