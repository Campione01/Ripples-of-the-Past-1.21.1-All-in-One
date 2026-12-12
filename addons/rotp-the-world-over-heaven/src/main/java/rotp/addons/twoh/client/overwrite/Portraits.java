package rotp.addons.twoh.client.overwrite;

/**
 * Whether a creature's icon is its own portrait (the core's Gold Experience lifeform drawing) rather than a stand-in: a
 * living one this client sees, a kind with a spawn egg, or any kind that is a creature at all (a modded follower or
 * NPC often has no egg). Only the rest (a minecart, a boat) keeps an item or the plain glyph.
 */
public final class Portraits {
    private Portraits() {}

    public static boolean drawn(boolean livingHere, boolean hasEgg, boolean creatureKind) {
        return livingHere || hasEgg || creatureKind;
    }
}
