package rotp.addons.twoh.client.overwrite.inplace;

import java.util.function.Function;

import javax.annotation.Nullable;

import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.client.overwrite.line.LineTarget;
import rotp.addons.twoh.client.overwrite.line.TruthLines;
import rotp.core.client.input.InputHandler;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;

/**
 * What is special about a target and what can be rewritten of it, by short names beside it and without a screen: he walks,
 * looks about and strikes as before. Client thread only.
 * <p>
 * To open them:
 * <ol>
 * <li>Reality Overwrite touches something with the rewriting on the spot chosen: {@link #pressed} says whether the press was
 * for the words that stand there already (they fold); if not, the touch is sent with a number, and {@link #touched} is told
 * that number.</li>
 * <li>The server answers with the facts and the number: {@link #awaits} says whether he still waits for them. He does not
 * once a second has passed, somebody has hit him, his Stand has begun something else or a screen has opened: then the answer
 * is dropped and its session ended.</li>
 * <li>{@link #open} puts the words beside the target.</li>
 * </ol>
 * From there on they look after themselves: they take the scroll, the mouse buttons and the number keys as they need them,
 * follow the target, and fold away when he looks at something else ({@link LinesPatience}), when it is out of sight or left
 * behind, when the fight goes on, when a screen opens and when the Stand is called back. While the strip of quick writes is up
 * they are not seen, and are there again after it.
 */
@EventBusSubscriber(modid = TheWorldOverHeavenAddon.MOD_ID, value = Dist.CLIENT)
public final class TargetLines {
    private static final int AWAIT_TICKS = 20;
    /** For how long after they are folded they are still what he has just seen there. */
    private static final int JUST_FOLDED_TICKS = 40;
    private static final int NONE = 0;

    private static int awaited = NONE;
    /** What the touch that is waited for met. */
    @Nullable
    private static LineTarget awaitedAt;
    private static int awaitTicks;
    @Nullable
    private static FightWatch awaitWatch;
    @Nullable
    private static LinesView view;
    /** Folded, still fading. */
    @Nullable
    private static LinesView leaving;
    /** What they stood beside until a moment ago. */
    @Nullable
    private static LineTarget foldedFrom;
    private static int foldedTicks;
    private static StepPause pause = new StepPause();

    private TargetLines() {}

    // ---------------------------------------------------------------------------------------------- opening
    /**
     * A touch with this number (not 0) is on its way to the server; an earlier one is not waited for any more.
     *
     * @param at what it meets on this client; null for nothing
     */
    public static void touched(int number, @Nullable LineTarget at) {
        if (number == NONE) {
            throw new IllegalArgumentException("A touch that is waited for has a number");
        }
        awaited = number;
        awaitedAt = at;
        awaitTicks = 0;
        awaitWatch = new FightWatch();
    }

    private static void waitNoMore() {
        awaited = NONE;
        awaitedAt = null;
        awaitWatch = null;
    }

    /** Whether the facts for the touch with this number are still wanted. */
    public static boolean awaits(int number) {
        return number != NONE && number == awaited && InPlace.possible();
    }

    /**
     * Puts the words of this source beside its target, in place of those that stand somewhere now.
     *
     * @return whether they opened; if not (he has another Stand, or a screen is open), the source is still the caller's to
     *         close
     */
    public static boolean open(TruthLines source) {
        waitNoMore();
        if (!InPlace.possible()) {
            return false;
        }
        close();
        view = new LinesView(source);
        return true;
    }

    /**
     * Reality Overwrite is pressed at this, with the rewriting on the spot chosen; null for nothing. Folds the words when they
     * are open and this is no other target than theirs. Chosen in the strip, where he asks for them by name, they come back
     * instead as he left them.
     *
     * @return whether the press was for them, and is done with
     */
    public static boolean pressed(@Nullable LineTarget at) {
        return view != null && (at == null || view.source().target().isSame(at)) && (QuickStrip.isOpen() || close());
    }

    public static boolean isOpen() {
        return view != null;
    }

    /** What the words that stand there speak of; null when none are open. */
    @Nullable
    public static TruthLines source() {
        return view == null ? null : view.source();
    }

    static boolean isOpenOn(TruthLines source) {
        return view != null && view.source() == source;
    }

    /** Whether they stand beside this entity, may come up there any moment, or were folded there a moment ago. */
    public static boolean isAbout(int entityId) {
        return isAbout(awaitedAt, entityId) || view != null && isAbout(view.source().target(), entityId)
                || isAbout(foldedFrom, entityId);
    }

    private static boolean isAbout(@Nullable LineTarget target, int entityId) {
        return target instanceof LineTarget.Being being && being.entityId() == entityId;
    }

    /** Folds them. Returns whether they were open. */
    public static boolean close() {
        if (view == null) {
            return false;
        }
        foldedFrom = view.source().target();
        foldedTicks = 0;
        view.fold();
        leaving = view;
        view = null;
        return true;
    }

    // ---------------------------------------------------------------------------------------------- what he does to them
    static boolean scroll(boolean up) {
        return !InputHandler.getInstance().isSelectingAnyHotbar() && toWords(words -> words.scroll(up, Screen.hasShiftDown()));
    }

    static boolean press() {
        return toWords(LinesControl::press);
    }

    static boolean back() {
        if (pause.takes()) {
            return true;
        }
        if (view == null || !view.isUp()) {
            return false;
        }
        if (!toWords(LinesControl::back)) {
            // pale words take nothing else
            steppedBack(true);
            close();
        }
        return true;
    }

    /** The button of {@link #back} was let go. */
    static void backLetGo() {
        pause.letGo();
    }

    /** See {@link LinesControl.Host#steppedBack}. */
    static void steppedBack(boolean byHim) {
        pause.begin(byHim);
    }

    static boolean whole() {
        return toWords(LinesControl::whole);
    }

    static boolean digit(int number) {
        return toWords(words -> words.digit(number));
    }

    private static boolean toWords(Function<LinesControl, Boolean> act) {
        LinesView open = view;
        LinesControl words = open == null ? null : open.control();
        if (words == null || !act.apply(words)) {
            return false;
        }
        open.changed();
        if (open.isFolded() && open == view) {
            close();
        }
        return true;
    }

    // ---------------------------------------------------------------------------------------------- time and picture
    @SubscribeEvent
    public static void onTick(ClientTickEvent.Post event) {
        pause.tick();
        if (awaitWatch != null) {
            awaitWatch.tick();
            if (++awaitTicks > AWAIT_TICKS || awaitWatch.hit() || awaitWatch.struck() || !InPlace.possible()) {
                waitNoMore();
            }
        }
        if (foldedFrom != null && ++foldedTicks > JUST_FOLDED_TICKS) {
            foldedFrom = null;
        }
        if (view != null && (view.covered() || !InPlace.present() || !view.tick())) {
            close();
        }
    }

    static void draw(GuiGraphics g) {
        boolean strip = QuickStrip.isUp();
        if (leaving != null && !leaving.draw(g, strip)) {
            leaving = null;
        }
        if (view != null) {
            view.draw(g, strip);
        }
    }

    @SubscribeEvent
    public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        close();
        leaving = null;
        foldedFrom = null;
        waitNoMore();
        pause = new StepPause();
    }
}
