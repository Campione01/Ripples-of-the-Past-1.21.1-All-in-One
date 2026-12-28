package rotp.addons.anubis.client.render;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.util.function.Consumer;

import org.slf4j.Logger;

import com.mojang.logging.LogUtils;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.Event;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.ICancellableEvent;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.client.event.RenderLivingEvent;
import net.neoforged.neoforge.common.NeoForge;
import rotp.addons.anubis.api.SwordStacks;

/**
 * A blade of SlashBlade that its holder's Stand has: at their own hip and before their own eyes only the scabbard is left. That mod
 * knows nothing of a loan, but asks everybody before it draws a part, and the parts of the blade are refused then. So are those at
 * the waist of a creature that has just been drawn with the bare blade in its hand ({@link BareSlashBlade}).
 */
final class LentSlashBlade {
    private static final String MOD_ID = "slashblade";
    private static final String EVENT = "mods.flammpfeil.slashblade.event.client.RenderOverrideEvent";
    /** Guard and grip belong to it, and so do its broken form and the glow of both; the pictures in a slot are called otherwise. */
    private static final String PARTS_OF_THE_BLADE = "blade";
    private static final Logger LOGGER = LogUtils.getLogger();

    private final Class<? extends Event> partIsDrawn;
    private final MethodHandle stack;
    private final MethodHandle part;
    /** It has answered in a way we do not know: its blades are drawn whole from then on. */
    private boolean silent;

    private LentSlashBlade() throws ReflectiveOperationException {
        MethodHandles.Lookup lookup = MethodHandles.publicLookup();
        partIsDrawn = Class.forName(EVENT, false, LentSlashBlade.class.getClassLoader()).asSubclass(Event.class);
        if (!ICancellableEvent.class.isAssignableFrom(partIsDrawn)) {
            throw new NoSuchMethodException(EVENT + " cannot be cancelled");
        }
        stack = lookup.unreflect(partIsDrawn.getMethod("getStack"));
        part = lookup.unreflect(partIsDrawn.getMethod("getOriginalTarget"));
    }

    /** While the mod is built. If SlashBlade has another shape than we know, the log says so and a lent blade is seen twice. */
    static void registerIfThere() {
        if (!ModList.get().isLoaded(MOD_ID)) {
            return;
        }
        try {
            LentSlashBlade known = new LentSlashBlade();
            listen(known.partIsDrawn, known::onPart);
        } catch (ReflectiveOperationException | LinkageError unknown) {
            LOGGER.warn("This SlashBlade is not the one Anubis knows; a blade that a Stand or a creature has is seen at the hip as well", unknown);
        }
        NeoForge.EVENT_BUS.addListener((RenderLivingEvent.Post<?, ?> event) -> BareSlashBlade.bodyIsDrawn());
    }

    private static <E extends Event> void listen(Class<E> event, Consumer<Event> listener) {
        NeoForge.EVENT_BUS.addListener(EventPriority.NORMAL, false, event, listener::accept);
    }

    private void onPart(Event event) {
        if (silent) {
            return;
        }
        try {
            ItemStack blade = (ItemStack) stack.invoke(event);
            if ((SwordStacks.isLent(blade) || BareSlashBlade.isInHand(blade)) && ((String) part.invoke(event)).startsWith(PARTS_OF_THE_BLADE)) {
                ((ICancellableEvent) event).setCanceled(true);
            }
        } catch (VirtualMachineError fatal) {
            throw fatal;
        } catch (Throwable unknown) {
            silent = true;
            LOGGER.error("SlashBlade draws its blades in a way Anubis does not know; one that a Stand or a creature has is seen twice from now on", unknown);
        }
    }
}
