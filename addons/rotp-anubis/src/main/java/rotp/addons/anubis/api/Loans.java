package rotp.addons.anubis.api;

import java.util.function.BooleanSupplier;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import rotp.addons.anubis.grip.Grip;

/**
 * The Stand's side of a loan: its hand, the copy it shows there and what the blade gives it. The real stack stays with the
 * holder without its blade, and everything on the holder's side belongs to {@code Grips}: whoever wants to lend asks
 * {@code Grips.lend}, whoever wants a loan to end {@code Grips.endLoan}. Server only.
 */
public interface Loans {
    /** Whether the holder's Stand could take the blade now: it is there, near enough and has a hand for it. Changes nothing. */
    Outcome check(LivingEntity holder);

    /**
     * Puts a copy of the blade into the Stand's hand and gives the Stand what the blade adds. Only {@code Grips} calls this,
     * right after {@link #check} has allowed it.
     *
     * @param sword the real stack; what the Stand shows is {@code Dwellings.displayOf} it
     * @return which Stand has it, and in which hand
     */
    Grip.Loan give(LivingEntity holder, ItemStack sword);

    /**
     * Takes the copy out of the Stand's hand, and with it whatever the blade gave the Stand; nothing when it is gone already.
     * Only {@code Grips} calls this.
     */
    void clear(LivingEntity holder, Grip.Loan loan);

    /**
     * In a fit the spirit has need of the holder's Stand itself: it calls Silver Chariot and gives it the blade. As soon as it needs
     * it no longer, or the Stand cannot hold it any more, the holder has it in their own hand again, out as before, and the Stand is
     * theirs. Nothing happens with any other Stand, with one that has the blade already, and with one that cannot take it now.
     *
     * @param needed asked at once, and then in every tick
     */
    void lendWhile(Wielder wielder, BooleanSupplier needed);

    /** Every server tick of a live grip, before the will: ends a loan whose Stand can no longer hold the blade. */
    void tick(Wielder wielder);
}
