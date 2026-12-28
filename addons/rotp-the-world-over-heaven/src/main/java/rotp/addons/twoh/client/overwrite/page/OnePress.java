package rotp.addons.twoh.client.overwrite.page;

import com.mojang.blaze3d.platform.InputConstants;

import org.lwjgl.glfw.GLFW;

import net.minecraft.client.Minecraft;

/**
 * Enter writes once for one press. The game sends a held key again and again, and each time would be another write at
 * another price; a screen asks here first, whatever part of it would take the key.
 */
public final class OnePress {
    private boolean down;

    public static boolean enter(int key) {
        return key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER;
    }

    /** Whether this key event is the key going down; false for each one the game adds while it is held. */
    public boolean begins() {
        boolean begins = !down;
        down = true;
        return begins;
    }

    public void released() {
        down = false;
    }

    /** The screen comes to the front: a key held already was pressed for the screen before it. */
    public void shown() {
        long window = Minecraft.getInstance().getWindow().getWindow();
        shown(InputConstants.isKeyDown(window, GLFW.GLFW_KEY_ENTER)
                || InputConstants.isKeyDown(window, GLFW.GLFW_KEY_KP_ENTER));
    }

    void shown(boolean held) {
        down = held;
    }
}
