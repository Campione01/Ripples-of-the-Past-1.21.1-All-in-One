package rotp.addons.tusk.client.hole;

import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.network.chat.Component;

/** The four movement keys as currently bound, for the hole hints: "WASD" by default, "ZQSD" on AZERTY. */
public final class MovementKeyNames {
    private MovementKeyNames() {}

    public static Component get() {
        Options options = Minecraft.getInstance().options;
        return Component.literal(label(List.of(options.keyUp.getTranslatedKeyMessage().getString(),
                options.keyLeft.getTranslatedKeyMessage().getString(),
                options.keyDown.getTranslatedKeyMessage().getString(),
                options.keyRight.getTranslatedKeyMessage().getString())));
    }

    /** Single-letter names read as one word; longer ones (arrow keys, mouse buttons) are separated. */
    public static String label(List<String> names) {
        boolean letters = names.stream().allMatch(name -> name.codePointCount(0, name.length()) == 1);
        return String.join(letters ? "" : "/", names);
    }
}
