package rotp.addons.anubis.api;

/**
 * What the blade does in one body's hand before a stroke adds to it.
 *
 * @param reachBlocks from the body's middle to the tip
 * @param damagePoints health points of a plain stroke, growth and momentum counted in
 * @param strokesPerSecond how fast plain strokes follow each other
 * @param staminaPerStroke points of the holder's Stand stamina; nothing for a holder without a Stand
 */
public record WieldProfile(double reachBlocks, float damagePoints, float strokesPerSecond, float staminaPerStroke) {}
