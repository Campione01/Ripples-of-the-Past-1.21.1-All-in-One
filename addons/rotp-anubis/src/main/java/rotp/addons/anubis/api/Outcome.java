package rotp.addons.anubis.api;

import java.util.Objects;

import javax.annotation.Nullable;

import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;

/**
 * What became of something a holder asked for: done, or refused, and why. A refusal has changed nothing in the world. It has a line
 * only where they cannot see the reason for themself; the constants are the refusals they can see, or that no button of theirs leads to.
 */
public final class Outcome {
    public static final Outcome DONE = new Outcome(true, "done", null);
    /** Not now: what they began last still goes on, somebody has the blade fast, or their hand is full. */
    public static final Outcome BUSY = seen("busy");
    /** They have no sword for this in hand, or are not there to use it. */
    public static final Outcome NOT_IN_HAND = seen("not in hand");
    /** It is not there any more, or whoever they mean is too far away. */
    public static final Outcome OUT_OF_REACH = seen("out of reach");
    public static final Outcome ALREADY_BARE = seen("bare already");
    /** It is in its scabbard, or it is a sword without one and the spirit in it is asleep. */
    public static final Outcome NOT_BARE = seen("not bare");
    /** The sword it lives in has no such move. */
    public static final Outcome NO_SUCH_MOVE = seen("no such move");
    /** The move has to rest a while yet, as its slot in the sword's row shows. */
    public static final Outcome STILL_RESTS = seen("still rests");
    /** Their other hand has no sword that it could enter. */
    public static final Outcome NO_OTHER_SWORD = seen("no other sword");
    public static final Outcome STAND_HAS_IT = seen("their Stand has it");
    /** Not called, on its way back, in another world, or only its arms have come for a blow. */
    public static final Outcome STAND_NOT_HERE = seen("their Stand is not here");
    public static final Outcome TIME_STANDS_STILL = seen("time stands still");

    private final boolean done;
    /** For logs and tests, never for a player. */
    private final String word;
    @Nullable
    private final Component refusal;

    private Outcome(boolean done, String word, @Nullable Component refusal) {
        this.done = done;
        this.word = word;
        this.refusal = refusal;
    }

    private static Outcome seen(String word) {
        return new Outcome(false, word, null);
    }

    /** Why it was not done, in words of this world. Never null. */
    public static Outcome refused(Component why) {
        return new Outcome(false, "refused", Objects.requireNonNull(why, "why"));
    }

    public boolean done() {
        return done;
    }

    /** Null when it was done, and when they see why it was not. */
    @Nullable
    public Component refusal() {
        return refusal;
    }

    /** Server: shows a refusal to a player above their hotbar, once; says nothing when there is no line for it, or to a mob. */
    public Outcome tell(LivingEntity holder) {
        if (refusal != null && holder instanceof ServerPlayer player) {
            player.displayClientMessage(refusal, true);
        }
        return this;
    }

    @Override
    public String toString() {
        return refusal == null ? word : word + ": " + refusal.getString();
    }
}
