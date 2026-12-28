package rotp.addons.anubis.api;

import net.minecraft.world.entity.LivingEntity;

/** A power that its Stand can put into the blade for a while. One for each Stand that can; registered like a {@link BladeBond}. */
public interface BladeInfusion {
    /** Names its keys and pictures: row.rotp_anubis.NAME, NAME_phasing, NAME_draw_slash. */
    String name();

    /** Both sides. Whether the one who has the sword could do it now: the Stand it takes is there and has the sword, or its user holds it. */
    boolean isThere(LivingEntity holder);

    /** Both sides. Whether they have what it costs now; {@link #pay} goes by the same rule. The slot in the skill bar is dim while not. */
    default boolean canPay(LivingEntity holder) {
        return true;
    }

    /** Server. Takes what it costs. False, and nothing taken, when they cannot pay. */
    boolean pay(Wielder wielder);

    /** Server. Whether it can go on running. */
    default boolean lasts(Wielder wielder) {
        return true;
    }

    /** Server. What lies on the blade while it runs. */
    BladeCoat coat(Wielder wielder);

    /** Server. One of its two strokes has hurt somebody. The harm of the stroke itself is raised already. */
    void onStroke(Wielder wielder, LivingEntity struck);

    /** Server. Additional share of armour passed by either infused stroke. */
    default float armourPassed() { return 0; }

    /** Both sides. How long the wind-up and the dash of its two strokes take, as a share of the usual. */
    default float haste() {
        return 1;
    }
}
