package rotp.addons.anubis.client.input;

import javax.annotation.Nullable;

import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import rotp.addons.anubis.api.HolderAct;
import rotp.addons.anubis.api.HostKind;
import rotp.addons.anubis.host.Hosts;

/**
 * One click of the use button on its way. Whatever the player looks at has it first, then the main hand, then the other one, and it
 * ends at whoever has a use for it. The guard of our own blade takes only what nobody has taken, so that shield, food, torch and block
 * in the other hand do what they do beside any sword. Names no class of the client.
 */
final class UseClick {
    private boolean hasPassedTheBlade;

    /**
     * Whether a click ends before this hand has its turn, because the press it belongs to has asked for the blade before. One press draws
     * once, though the blade may stick; held on it leads into the guard, and the other hand has its turn with the next press.
     *
     * @param sword what the main hand holds by now
     */
    static boolean endsAfterADraw(InteractionHand turn, ItemStack sword) {
        HostKind kind = Hosts.kindOf(sword);
        return kind.hasScabbard() && (turn == InteractionHand.OFF_HAND || !kind.isBare(sword));
    }

    /** The drawn blade in the main hand has left the click alone; the other hand is next. */
    void passTheBlade() {
        hasPassedTheBlade = true;
    }

    /**
     * The click is at its end and nobody has taken it.
     *
     * @return what it asks of the blade, or null when it has never come to it
     */
    @Nullable
    HolderAct left() {
        HolderAct asked = hasPassedTheBlade ? HolderAct.GUARD : null;
        forget();
        return asked;
    }

    /** Another click begins, or somebody has taken this one: of that the game says nothing. */
    void forget() {
        hasPassedTheBlade = false;
    }
}
