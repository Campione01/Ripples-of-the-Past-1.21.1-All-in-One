package rotp.addons.ger.state;

import rotp.core.api.entity.MobAiPause;
import rotp.core.api.time.event.BitesTheDustDetonateEvent;

import net.minecraft.world.entity.Mob;

/**
 * Where Requiem meets the core API that round R772.1 added for it (core
 * 15b2c710). Each method is the whole of one meeting.
 */
public final class GerCoreSeams {
    private GerCoreSeams() {}

    /**
     * The rewind stops the thinking of its user's enemies for a moment: their
     * AI only, never saved, and never shortening a pause that already runs.
     */
    public static void pauseAi(Mob mob, int ticks) {
        MobAiPause.pause(mob, ticks);
    }

    /**
     * Bites the Dust on a user whose Requiem is out vanishes as it would go
     * off: defused, so that Killer Queen takes the bomb away with no
     * explosion, no damage and no loop. Cancelling would only hold it.
     */
    public static void returnDetonationToZero(
            BitesTheDustDetonateEvent event) {
        event.defuse();
    }
}
