package rotp.addons.twoh.client.overwrite.inplace;

import javax.annotation.Nullable;

import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.client.overwrite.OwHud;
import rotp.addons.twoh.client.overwrite.fx.preview.PreviewChoice;
import rotp.addons.twoh.client.overwrite.line.LinePress;
import rotp.addons.twoh.client.overwrite.quick.QuickWrites;
import rotp.addons.twoh.client.overwrite.quick.SlotsSource;
import rotp.core.client.input.HeldKeyTimer;
import rotp.core.client.input.InputHandler;
import rotp.core.client.input.controlscheme.ClientKey;

import net.minecraft.SharedConstants;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;

/**
 * The strip of quick writes in front of him. It is open for as long as the key that opened it is held, and begins on what he
 * has chosen for the key in the wheel: the scroll goes along its entries and a number key to its slot, and letting go writes
 * the one he has gone to on what is under the crosshair. Without that, or with the right button, it closes and writes nothing.
 * He walks, looks about and strikes as before.
 * <p>
 * Whoever opens it is done with that: from there on it watches its key, and closes by itself without writing when a screen
 * opens, the window is left, the Stand is called back, or he dies or leaves. Client thread only.
 */
@EventBusSubscriber(modid = TheWorldOverHeavenAddon.MOD_ID, value = Dist.CLIENT)
public final class QuickStrip {
    /** From the press to the first picture of the strip. */
    private static final int COMES_UP_MS = 120;

    private static final StripControl CONTROL = new StripControl(QuickWrites::row);
    /** Its key was pressed since the last frame. */
    @Nullable
    private static ClientKey pressed;
    @Nullable
    private static ClientKey heldBy;
    private static StandWatch stand = new StandWatch();
    private static long openedAt;

    private QuickStrip() {}

    /**
     * Its key is pressed: it opens with the next frame. Said from within the core's handling of that press, where the key does
     * not count as held yet.
     */
    public static void pressed(ClientKey key) {
        pressed = key;
    }

    /**
     * Opens it for as long as {@code key} is held. His Stand may still be on its way.
     *
     * @return whether it opened: not while it is open, when the key is up already, when a screen is open or he has another
     *         Stand, or when he has nothing to choose from
     */
    static boolean open(ClientKey key) {
        HeldKeyTimer held = InputHandler.getInstance().getHeldKeyTimer(key);
        if (held == null || !InPlace.possible() || !CONTROL.open()) {
            return false;
        }
        heldBy = key;
        stand = new StandWatch();
        // how long the core took to tell this hold from a click counts
        openedAt = Util.getMillis() - Math.min(COMES_UP_MS, (long) (held.getRealTimeTicks() * SharedConstants.MILLIS_PER_TICK));
        return true;
    }

    public static boolean isOpen() {
        return CONTROL.isOpen();
    }

    /** Closes it without writing. Returns whether it was open. */
    public static boolean close() {
        heldBy = null;
        return CONTROL.close();
    }

    static StripControl control() {
        return CONTROL;
    }

    /** Whether it can be seen, which it can once its key has been held for a little. */
    static boolean isUp() {
        return isOpen() && upFor() >= 0;
    }

    /** For how many milliseconds it has been there to be seen; less than 0 until it is. */
    static long upFor() {
        return Util.getMillis() - openedAt - COMES_UP_MS;
    }

    /** The key is asked for every frame, so that what he aimed at as he let go is still what is written on. */
    @SubscribeEvent
    public static void onFrame(RenderFrameEvent.Pre event) {
        if (pressed != null) {
            open(pressed);
            pressed = null;
        }
        if (!CONTROL.isOpen()) {
            return;
        }
        // leaving the window lets go of every key, which is not letting go of this one
        if (heldBy == null || !InPlace.possible() || stand.calledBack() || !Minecraft.getInstance().isWindowActive()) {
            close();
        }
        else if (!InputHandler.getInstance().isHeld(heldBy, null)) {
            LinePress press = CONTROL.release();
            heldBy = null;
            if (press.why() != null) {
                OwHud.say(press.why(), true);
            }
        }
        else {
            CONTROL.keepUp();
            PreviewChoice.chosen(SlotsSource.slot(CONTROL.chosen()));
        }
    }

    @SubscribeEvent
    public static void onTick(ClientTickEvent.Post event) {
        CONTROL.tick();
    }
}
