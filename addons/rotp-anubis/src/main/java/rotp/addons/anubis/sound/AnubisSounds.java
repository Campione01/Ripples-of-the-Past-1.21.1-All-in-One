package rotp.addons.anubis.sound;

import java.util.List;

import net.minecraft.core.registries.Registries;
import net.minecraft.sounds.SoundEvent;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import rotp.addons.anubis.AnubisAddon;

/**
 * The sounds of the sword. When those of the blade come is known to each client by itself ({@code client/fx/BladeSounds}); the last three
 * belong to a place, and the server plays them there.
 */
public final class AnubisSounds {
    private static final DeferredRegister<SoundEvent> SOUNDS = DeferredRegister.create(Registries.SOUND_EVENT, AnubisAddon.MOD_ID);

    // -- In and out of its scabbard ---------------------------------------------------------------------------------------------------
    public static final DeferredHolder<SoundEvent, SoundEvent> DRAW = SOUNDS.register("draw", SoundEvent::createVariableRangeEvent);
    /** Out of the ground. */
    public static final DeferredHolder<SoundEvent, SoundEvent> UNEARTHED = SOUNDS.register("unearthed", SoundEvent::createVariableRangeEvent);
    public static final DeferredHolder<SoundEvent, SoundEvent> SHEATHE = SOUNDS.register("sheathe", SoundEvent::createVariableRangeEvent);
    /** The guard and the mouth of the scabbard. */
    public static final DeferredHolder<SoundEvent, SoundEvent> LATCH = SOUNDS.register("latch", SoundEvent::createVariableRangeEvent);
    public static final DeferredHolder<SoundEvent, SoundEvent> STUCK = SOUNDS.register("stuck", SoundEvent::createVariableRangeEvent);
    /** A fist closes on the hilt. */
    public static final DeferredHolder<SoundEvent, SoundEvent> GRIP = SOUNDS.register("grip", SoundEvent::createVariableRangeEvent);

    // -- Strokes ----------------------------------------------------------------------------------------------------------------------
    /** One for each of the slashes that follow one another; the last is the broadest. */
    public static final List<DeferredHolder<SoundEvent, SoundEvent>> SLASHES = List.of(
            SOUNDS.register("slash_1", SoundEvent::createVariableRangeEvent),
            SOUNDS.register("slash_2", SoundEvent::createVariableRangeEvent),
            SOUNDS.register("slash_3", SoundEvent::createVariableRangeEvent));
    public static final DeferredHolder<SoundEvent, SoundEvent> FLURRY = SOUNDS.register("flurry", SoundEvent::createVariableRangeEvent);
    /** Before a phasing slash. */
    public static final DeferredHolder<SoundEvent, SoundEvent> BREATH = SOUNDS.register("breath", SoundEvent::createVariableRangeEvent);
    public static final DeferredHolder<SoundEvent, SoundEvent> PHASING_SLASH = SOUNDS.register("phasing_slash", SoundEvent::createVariableRangeEvent);
    /** Out of the scabbard and through the air in one. */
    public static final DeferredHolder<SoundEvent, SoundEvent> DRAW_SLASH = SOUNDS.register("draw_slash", SoundEvent::createVariableRangeEvent);
    public static final DeferredHolder<SoundEvent, SoundEvent> HIT = SOUNDS.register("hit", SoundEvent::createVariableRangeEvent);

    // -- What it meets ----------------------------------------------------------------------------------------------------------------
    public static final DeferredHolder<SoundEvent, SoundEvent> CLANG = SOUNDS.register("clang", SoundEvent::createVariableRangeEvent);
    public static final DeferredHolder<SoundEvent, SoundEvent> GLANCE = SOUNDS.register("glance", SoundEvent::createVariableRangeEvent);
    public static final DeferredHolder<SoundEvent, SoundEvent> CAUGHT = SOUNDS.register("caught", SoundEvent::createVariableRangeEvent);
    public static final DeferredHolder<SoundEvent, SoundEvent> SNAP = SOUNDS.register("snap", SoundEvent::createVariableRangeEvent);
    public static final DeferredHolder<SoundEvent, SoundEvent> MENDED = SOUNDS.register("mended", SoundEvent::createVariableRangeEvent);

    // -- The spirit -------------------------------------------------------------------------------------------------------------------
    public static final DeferredHolder<SoundEvent, SoundEvent> LEARNT = SOUNDS.register("learnt", SoundEvent::createVariableRangeEvent);
    public static final DeferredHolder<SoundEvent, SoundEvent> PULL = SOUNDS.register("pull", SoundEvent::createVariableRangeEvent);
    public static final DeferredHolder<SoundEvent, SoundEvent> RESTLESS = SOUNDS.register("restless", SoundEvent::createVariableRangeEvent);
    public static final DeferredHolder<SoundEvent, SoundEvent> GROWL = SOUNDS.register("growl", SoundEvent::createVariableRangeEvent);
    public static final DeferredHolder<SoundEvent, SoundEvent> LETS_GO = SOUNDS.register("lets_go", SoundEvent::createVariableRangeEvent);
    /** No words; for its holder's ears alone. */
    public static final DeferredHolder<SoundEvent, SoundEvent> WHISPER = SOUNDS.register("whisper", SoundEvent::createVariableRangeEvent);
    public static final DeferredHolder<SoundEvent, SoundEvent> TAMED = SOUNDS.register("tamed", SoundEvent::createVariableRangeEvent);
    /** Two swords crossed; as long as {@link rotp.addons.anubis.api.Moving#HOLD_TICKS}. */
    public static final DeferredHolder<SoundEvent, SoundEvent> CROSSING = SOUNDS.register("crossing", SoundEvent::createVariableRangeEvent);
    public static final DeferredHolder<SoundEvent, SoundEvent> OVER = SOUNDS.register("over", SoundEvent::createVariableRangeEvent);

    // -- Where it stands --------------------------------------------------------------------------------------------------------------
    /** On the wind. */
    public static final DeferredHolder<SoundEvent, SoundEvent> FAR_RINGING = SOUNDS.register("far_ringing", SoundEvent::createVariableRangeEvent);
    public static final DeferredHolder<SoundEvent, SoundEvent> SAND = SOUNDS.register("sand", SoundEvent::createVariableRangeEvent);
    /** Of its ruby. */
    public static final DeferredHolder<SoundEvent, SoundEvent> GLINT = SOUNDS.register("glint", SoundEvent::createVariableRangeEvent);

    private AnubisSounds() {}

    /** Both sides, once. */
    public static void register(IEventBus modBus) {
        SOUNDS.register(modBus);
    }
}
