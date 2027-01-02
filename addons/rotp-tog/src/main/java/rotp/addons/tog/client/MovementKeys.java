package rotp.addons.tog.client;

import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;

/** The movement keys held now; the player's own input is empty while a Stand is steered. Client. */
public final class MovementKeys {
    private MovementKeys() {}

    /** 1 forward, -1 back, 0 neither or both. */
    public static int forward() {
        var options = Minecraft.getInstance().options;
        return pair(options.keyUp, options.keyDown);
    }

    /** 1 left, -1 right, 0 neither or both. */
    public static int left() {
        var options = Minecraft.getInstance().options;
        return pair(options.keyLeft, options.keyRight);
    }

    private static int pair(KeyMapping positive, KeyMapping negative) {
        return (positive.isDown() ? 1 : 0) - (negative.isDown() ? 1 : 0);
    }
}
