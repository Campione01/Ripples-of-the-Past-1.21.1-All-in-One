package rotp.addons.anubis.api;

/** The blade's blows, the same for a hand, a Stand and a mob. Server only. */
public interface Strikes {
    /**
     * One stroke, complete, now. A hit is an ordinary attack of the wielder's body with the real sword, so enchantments,
     * kill credit, team rules and other mods see a normal blow. {@link Will#strokeScale} counts here, and nowhere else.
     */
    StrikeResult slash(Wielder wielder, SlashShape shape, WantedRule wanted);

    /** What the blade does in this body's hand now, growth and momentum counted in. */
    WieldProfile profile(Wielder wielder);

    /**
     * The fight goes on: a blow has landed, or one has been parried or learnt. Momentum rises by that many steps and begins to
     * fade anew.
     */
    void carryOn(Wielder wielder, int steps);

    /** Every server tick of a live grip, after the will: momentum fades here. */
    void tick(Wielder wielder);
}
