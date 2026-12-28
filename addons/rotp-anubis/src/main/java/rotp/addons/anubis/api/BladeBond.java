package rotp.addons.anubis.api;

import java.util.List;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;

/** What a power of the one who has the sword does with it while the spirit lives in it, whatever sword that is. One for each power. */
public interface BladeBond {
    /**
     * Server. The awake blade has hurt somebody, once for a blow: a stroke of its own, a combo of the sword it lives in, or a blow
     * with it by the Stand that has it. Harm done in here is no blow of the blade.
     */
    default void onBlow(Wielder wielder, LivingEntity struck) {}

    /**
     * Both sides. What share of its test of will this holder has to stand with this sword: how fast it takes hold of them, how many
     * rounds a trial has, how long they struggle in a fit. 1 as everybody, 0 none at all: it neither grows nor takes them.
     */
    default float willShare(LivingEntity holder, ItemStack sword) {
        return 1;
    }

    /** Both sides. Whether this holder's body can wield a sword at all now. If not, a grip on them ends as when the sword is put away, and none begins. */
    default boolean canWield(LivingEntity holder) {
        return true;
    }

    /**
     * Server, every tick while the blade is awake in somebody's hand. What this power lays on the blade now for everybody to see; empty
     * for nothing. It is told with the hold, so a client has to know nothing of the power itself.
     */
    default List<BladeCoat> coats(Wielder wielder) {
        return List.of();
    }

    /** Client. Nothing of a sword in this holder's hand is seen: not the blade, not the second one behind it, no light, no trail. */
    default boolean isUnseen(LivingEntity holder) {
        return false;
    }
}
