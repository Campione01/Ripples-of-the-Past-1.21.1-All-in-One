package rotp.addons.bdth;

import java.util.List;
import java.util.function.Consumer;

import net.minecraft.network.chat.Component;

/** What common code asks of the client; the client installs the real actions at its setup. */
public final class BdthClientHooks {
    public static volatile Runnable openGhostBook = () -> {};
    public static volatile Runnable openGhostComputer = () -> {};
    public static volatile Consumer<List<Component>> computerResult = lines -> {};
    public static volatile SquashHandler squash = (entityId, normalX, normalZ, duration, squashing) -> {};

    private BdthClientHooks() {}

    @FunctionalInterface
    public interface SquashHandler {
        void start(int entityId, int normalX, int normalZ, int duration, boolean squashing);
    }
}
