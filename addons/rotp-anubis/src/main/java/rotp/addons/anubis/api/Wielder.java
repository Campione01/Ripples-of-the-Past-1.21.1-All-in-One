package rotp.addons.anubis.api;

import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import rotp.addons.anubis.grip.Grip;
import rotp.addons.anubis.ledger.SpiritRecord;

/**
 * Whoever fights with the spirit's sword at this moment, on the server: a player's own hand, their Stand, or a mob. The
 * strikes, the memory, the will and the moves know nothing else about them, so all three can do the same. Made anew for
 * each use ({@code Wielders.of}) and never kept: every part of it can change with the next tick.
 *
 * @param holder whose sword it is: the player or mob whose storage it lies in; never a Stand
 * @param body who strikes: the holder, or their Stand while the sword is lent to it
 * @param hand the hand of the body the blade is in
 * @param sword the real stack in the holder's storage, never the copy in a Stand's hand; empty only in the call that
 * ends a grip because the sword has been taken away
 * @param record what the spirit itself knows and is
 * @param grip its hold on the holder
 */
public record Wielder(LivingEntity holder, LivingEntity body, InteractionHand hand, ItemStack sword, SpiritRecord record,
        Grip grip) {
    /** Whether the holder's Stand strikes with it. */
    public boolean lent() {
        return body != holder;
    }
}
