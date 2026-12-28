package rotp.addons.anubis.grip;

import javax.annotation.Nullable;

import net.minecraft.world.InteractionHand;
import rotp.addons.anubis.api.HandTime;

/**
 * What a player's hands have been doing with the spirit's sword before it takes hold of them, and between two holds. Lies on the
 * player, is not saved and begins anew with each body. Server thread only.
 */
public final class HandWatch {
    /** While the use button is down the game presses it anew every 4 ticks; with a little room for the way through the net. */
    private static final int USE_BUTTON_REPEATS_WITHIN_TICKS = 6;

    @Nullable
    private InteractionHand hand;
    private int ticksInHand;
    private int ticksAway;
    private boolean firstLook = true;
    private boolean sinceTheyCame;
    /** Put to sleep in the hand, or come there without their doing: merely lying there does not draw it any more. */
    private boolean asleep;
    /** While asleep: the blade has been away since, so the next time it is out it has been drawn anew. */
    private boolean awaySince;
    /** {@code MinecraftServer.getTickCount()}. */
    private int lastUseTick = Integer.MIN_VALUE / 2;
    /** The {@code SpiritRecord.revision()} their client has been told of last. */
    int shownRevision = -1;

    HandWatch() {}

    /** One tick in which time passes for them, with the sword in this hand; null for in neither. */
    void tick(@Nullable InteractionHand now) {
        if (now != hand) {
            hand = now;
            ticksInHand = 0;
            ticksAway = 0;
            asleep = false;
            sinceTheyCame = firstLook;
        } else if (!asleep) {
            ticksInHand++;
        }
        firstLook = false;
    }

    /** It sleeps in this hand until they strike or guard with it, or have turned away from it once. */
    void sleepsIn(InteractionHand hand) {
        this.hand = hand;
        ticksInHand = 0;
        ticksAway = 0;
        asleep = true;
        awaySince = false;
        sinceTheyCame = false;
    }

    /** Whether the use button has gone down since the last use, and is not only still down. */
    boolean usesAnew(int serverTick) {
        boolean anew = serverTick - lastUseTick > USE_BUTTON_REPEATS_WITHIN_TICKS;
        lastUseTick = serverTick;
        return anew;
    }

    HandTime time(boolean used, boolean awake) {
        return new HandTime(ticksInHand, used, awake);
    }

    /** Whether it was in this hand already when they came into the world: they have not drawn it just now. */
    boolean sinceTheyCame() {
        return sinceTheyCame;
    }

    /** Of one that has no hold on them. */
    boolean takesHold(boolean drawn) {
        if (asleep && !awaySince) {
            awaySince = !drawn;
            return false;
        }
        return drawn;
    }

    /** Of one that has a hold on them: whether the blade has been away for longer than that. */
    boolean awayLongerThan(int ticks, boolean drawn) {
        ticksAway = drawn ? 0 : ticksAway + 1;
        return ticksAway > ticks;
    }
}
