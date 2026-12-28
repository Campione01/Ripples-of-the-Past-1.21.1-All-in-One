package rotp.addons.anubis.api;

import javax.annotation.Nullable;

import net.minecraft.world.entity.LivingEntity;

/** The moves a holder makes with the sword at the press of a button, by their own hand or through their Stand. Server only. */
public interface Moves {
    /**
     * Whether the holder could start this move now (strength left, not stunned, not still in the last one). Changes nothing.
     * Also asked while the spirit is asleep, before a stroke that wakes it.
     */
    Outcome check(LivingEntity holder, HolderAct act);

    /**
     * Starts a move its holder has asked for and the will has not refused; it cuts whom the holder means. A
     * {@link HolderAct#held} one goes on until {@link #release}. {@link Outcome#BUSY} while the last one still goes on.
     */
    Outcome start(Wielder wielder, HolderAct act);

    /**
     * The same for another mind, the sword's own in a fit or a mob's: it cuts whom that mind means and nobody else. With a sword
     * that is not our antique sword {@link HolderAct#SLASH} is one blow of that sword's own, as its holder would strike it, so that the
     * combos of its mod run on it; the other strokes of our antique sword are refused.
     */
    Outcome start(Wielder wielder, HolderAct act, WantedRule wanted);

    /** The button of a held move is up. Nothing when none is held. */
    void release(Wielder wielder, HolderAct act);

    /** The move the body is in the middle of, or null; as long as there is one, nothing else may use the blade. */
    @Nullable
    HolderAct running(Wielder wielder);

    /** Breaks off whatever runs: a fit begins, or the blade leaves this body. Nothing when nothing runs. */
    void stop(Wielder wielder);
}
