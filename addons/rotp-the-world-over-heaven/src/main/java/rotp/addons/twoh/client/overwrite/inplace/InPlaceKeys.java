package rotp.addons.twoh.client.overwrite.inplace;

import java.util.HashSet;
import java.util.Set;
import java.util.function.Predicate;

import com.mojang.blaze3d.platform.InputConstants;

import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.core.event.client.PreKeyInputEvent;

import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.InputEvent;

/**
 * Hands the scroll, the mouse buttons and the number keys to what stands in front of him, before anything else gets them:
 * first to the strip of quick writes, then to the lines beside a target. What neither takes goes on to the steering of the
 * Stand, the choice of a skill and the hotbar as if nothing were there. Only presses are taken, never what lets go: a bow
 * that is drawn has to be let go, and a held skill has to end.
 */
@EventBusSubscriber(modid = TheWorldOverHeavenAddon.MOD_ID, value = Dist.CLIENT)
public final class InPlaceKeys {
    /** Keys whose press was taken: what they repeat while they are held is taken as well. */
    private static final Set<InputConstants.Key> TAKEN = new HashSet<>();

    private InPlaceKeys() {}

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onScroll(InputEvent.MouseScrollingEvent event) {
        double by = event.getScrollDeltaY() != 0 ? event.getScrollDeltaY() : -event.getScrollDeltaX();
        if (by != 0 && InPlace.possible() && scroll(by > 0)) {
            event.setCanceled(true);
        }
    }

    private static boolean scroll(boolean up) {
        return QuickStrip.control().scroll(up) || TargetLines.scroll(up);
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onButton(InputEvent.MouseButton.Pre event) {
        if (event.getAction() != InputConstants.PRESS) {
            letGo(key -> key.matchesMouse(event.getButton()));
        }
        else if (InPlace.possible() && press(key -> key.matchesMouse(event.getButton()))) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onKey(PreKeyInputEvent event) {
        InputConstants.Key key = InputConstants.getKey(event.getKey(), event.getScanCode());
        switch (event.getAction()) {
            case InputConstants.PRESS -> {
                TAKEN.remove(key);
                if (InPlace.possible() && press(each -> each.matches(event.getKey(), event.getScanCode()))) {
                    TAKEN.add(key);
                    event.setCanceled(true);
                }
            }
            case InputConstants.REPEAT -> {
                if (TAKEN.contains(key)) {
                    event.setCanceled(true);
                }
            }
            default -> {
                TAKEN.remove(key);
                letGo(each -> each.matches(event.getKey(), event.getScanCode()));
            }
        }
    }

    private static void letGo(Predicate<KeyMapping> is) {
        if (is.test(Minecraft.getInstance().options.keyUse)) {
            TargetLines.backLetGo();
        }
    }

    /** By what the button or key is bound to, so that whoever strikes with another button writes with it as well. */
    private static boolean press(Predicate<KeyMapping> is) {
        Options options = Minecraft.getInstance().options;
        boolean strip = QuickStrip.isOpen();
        if (is.test(options.keyUse)) {
            return strip ? QuickStrip.close() : TargetLines.back();
        }
        for (int i = 0; i < options.keyHotbarSlots.length; i++) {
            if (is.test(options.keyHotbarSlots[i])) {
                return strip ? QuickStrip.control().digit(i + 1) : TargetLines.digit(i + 1);
            }
        }
        // while the strip is up his fists are his
        return !strip && (is.test(options.keyAttack) && TargetLines.press() || is.test(options.keyPickItem) && TargetLines.whole());
    }
}
