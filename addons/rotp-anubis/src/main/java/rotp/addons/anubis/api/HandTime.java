package rotp.addons.anubis.api;

/**
 * What a hand has done with the spirit's sword so far, for a {@link HostKind} to judge by.
 *
 * @param ticksInHand how long it has been in this hand; 0 for as long as its holder has put it to sleep there
 * @param used whether the holder strikes or guards with this hand now
 * @param awake whether the spirit has a hold on the holder already
 */
public record HandTime(int ticksInHand, boolean used, boolean awake) {}
