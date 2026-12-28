package rotp.addons.twoh.client.overwrite.quick;

/**
 * Where an entry sits, whether it is there now or not. A view with fixed places keeps one for each seat, so that nothing
 * moves in it when something comes or goes.
 *
 * @param id     the id of the entry that sits here
 * @param number the number key that goes to it, from 1; 0 for none
 */
public record QuickSeat(String id, int number) {}
