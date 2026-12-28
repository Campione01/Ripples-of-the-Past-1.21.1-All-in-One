package rotp.addons.anubis.api;

import net.minecraft.world.entity.LivingEntity;

/** What the spirit thinks of whoever has its sword: how much they weigh with it, and whether it does as they ask. Server only. */
public interface Attunement {
    /** By their Resolve, their Stand, or what else they are. Never null; {@link Weight#NONE} for a mob. */
    Weight weigh(LivingEntity holder);

    /** Whether it does now what this holder asks of it: for good, or only while their Resolve lasts. */
    boolean obeys(Wielder wielder);

    /**
     * Somebody has drawn it just now. Comes before {@link Will#begin}, so that whoever it bows to has tamed it by the time the
     * will decides what to do with them.
     */
    void drawn(Wielder wielder);

    /** The holder has torn themself out of a fit by their own strength. */
    void brokeFree(Wielder wielder);

    /** A fit has run its full time: the holder has not torn themself out of it. */
    void gaveIn(Wielder wielder);
}
