package rotp.addons.anubis.client.input;

import javax.annotation.Nullable;

import rotp.addons.anubis.api.HolderAct;

/**
 * What one press of the attack button asks of our own blade. A tap is one stroke, which comes at once; whoever keeps the button
 * down goes on with a flurry. A press on a block within reach mines, as it does with every sword, and only a tap there is a
 * stroke, once the button is up. Names no class of the client.
 */
final class AttackPress {
    /** A button that is down for longer than this is held. */
    static final int TAP_TICKS = 4;

    private enum Phase {
        UP,
        /** The first stroke has come. */
        STROKE,
        ON_A_BLOCK,
        /** Whatever this press could ask for has been asked. */
        SPENT
    }

    private Phase phase = Phase.UP;
    private int ticksDown;

    /**
     * The button goes down.
     *
     * @param onBlock whether there is a block the player means to mine
     * @param sheathed whether the blade is still in its scabbard
     * @return the stroke that begins now, or null
     */
    @Nullable
    HolderAct down(boolean onBlock, boolean sheathed) {
        ticksDown = 0;
        phase = onBlock ? Phase.ON_A_BLOCK : sheathed ? Phase.SPENT : Phase.STROKE;
        return onBlock ? null : stroke(sheathed);
    }

    /** Once a client tick while the button is down. Returns what begins now because it still is, or null. */
    @Nullable
    HolderAct stillDown() {
        ticksDown++;
        if (phase != Phase.STROKE || ticksDown <= TAP_TICKS) {
            return null;
        }
        phase = Phase.SPENT;
        return HolderAct.FLURRY;
    }

    /** The button is up, now or for a while already. Returns the stroke of a tap on a block, or null. */
    @Nullable
    HolderAct up(boolean sheathed) {
        boolean tapOnBlock = phase == Phase.ON_A_BLOCK && ticksDown <= TAP_TICKS;
        phase = Phase.UP;
        return tapOnBlock ? stroke(sheathed) : null;
    }

    /** The button belongs to somebody else from now on. */
    void forget() {
        phase = Phase.UP;
    }

    boolean isUp() {
        return phase == Phase.UP;
    }

    boolean isOnBlock() {
        return phase == Phase.ON_A_BLOCK;
    }

    private static HolderAct stroke(boolean sheathed) {
        return sheathed ? HolderAct.DRAW_SLASH : HolderAct.SLASH;
    }
}
