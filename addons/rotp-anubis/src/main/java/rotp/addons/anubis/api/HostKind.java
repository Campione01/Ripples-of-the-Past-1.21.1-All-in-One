package rotp.addons.anubis.api;

import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;

/**
 * A kind of sword the spirit can live in: how one tells that its holder has the blade out, whether it has a scabbard of ours, and
 * what can become of its steel. {@code Hosts} knows which kind a stack is. Nothing here may write to a stack except
 * {@link #setBare}, {@link #breakOff} and {@link #rust}.
 */
public interface HostKind {
    /** Whether this stack is of this kind, inhabited or not. Both sides. */
    boolean includes(ItemStack stack);

    /**
     * Whether the holder has the blade out now. The server asks every tick while the spirit's sword is in a player's hand,
     * before it takes hold of them and for as long as it does. To lie in the hand is not enough: whoever only turns past it
     * in their hotbar must not be taken.
     */
    boolean isDrawn(LivingEntity holder, InteractionHand hand, ItemStack stack, HandTime time);

    /** How many ticks the blade has to be away before the hold ends; more than 0 for one that is sheathed between two blows. */
    default int restTicks() {
        return 0;
    }

    /** Whether it has a scabbard out of which only our own button draws it. Both sides. */
    default boolean hasScabbard() {
        return false;
    }

    /**
     * Whether its own mod gives it a scabbard. Nothing on the stack says then whether the blade is out: only {@link #isDrawn} does while somebody has
     * it, and in the world whoever has let it go remembers it ({@code LooseBlade}). Both sides.
     */
    default boolean hasScabbardOfItsOwn() {
        return false;
    }

    /** Whether the steel is out of our scabbard; always for a kind without one. Both sides. */
    default boolean isBare(ItemStack stack) {
        return true;
    }

    /** Server: draws it or puts it back; nothing for a kind without a scabbard of ours. */
    default void setBare(ItemStack stack, boolean bare) {}

    /** Which piece of a sword this stack is, whether the spirit lives in it or not. Both sides. */
    default SwordPart part(ItemStack stack) {
        return SwordPart.WHOLE;
    }

    /**
     * Server: the blade breaks in two. The stack is the half with the grip from then on.
     *
     * @return the other half; empty when this sword cannot break, or has done so already: nothing has changed then
     */
    default ItemStack breakOff(ItemStack stack) {
        return ItemStack.EMPTY;
    }

    /**
     * Server: rust eats one stage further into it.
     *
     * @return false when this steel does not rust, or has nothing left to lose: nothing has changed then
     */
    default boolean rust(ItemStack stack) {
        return false;
    }
}
