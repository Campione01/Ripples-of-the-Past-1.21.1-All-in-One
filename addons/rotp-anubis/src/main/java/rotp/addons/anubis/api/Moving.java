package rotp.addons.anubis.api;

/**
 * The spirit goes over into the sword in its holder's other hand while they hold the button down. It never does so by itself.
 * The going over is one act of {@code Grips.moveOver}; what leads up to it is here. Server only.
 */
public interface Moving {
    /** How long the button has to be down. */
    int HOLD_TICKS = 30;

    /** The button is down. Refused at once when it could not go over anyway ({@code Grips.checkMoveOver}). */
    Outcome start(Wielder wielder);

    /** The button is up. If it was too early, nothing has changed; nothing when none was down. */
    void release(Wielder wielder);

    /** Every server tick of a live grip, after the will. */
    void tick(Wielder wielder);

    /** Something else has come between: nothing has changed. Nothing when none was under way. */
    void stop(Wielder wielder);
}
