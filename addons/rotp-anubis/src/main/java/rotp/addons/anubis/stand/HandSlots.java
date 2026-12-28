package rotp.addons.anubis.stand;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.ItemStack;
import rotp.addons.anubis.api.HolderAct;
import rotp.addons.anubis.api.SwordStacks;
import rotp.addons.anubis.grip.Grip;
import rotp.addons.anubis.grip.Grips;
import rotp.addons.anubis.net.AnubisActs;
import rotp.core.subsystems.entity_externalcontainer._stand.StandHandsContainerMenu;

/**
 * The slots of a Stand's hands beside a container screen. To the core a locked hand is shut for every click; whoever takes hold of
 * the lent blade there, or hands over its empty scabbard, wants it back. Asked by our mixin before the core looks at the click, on
 * both sides; only the server does anything.
 */
public final class HandSlots {
    private HandSlots() {}

    /** Somebody clicks on a slot of the Stand's hands. Whether it was for the sword and nobody else has to look at it. */
    public static boolean answersClick(StandHandsContainerMenu hands, int slotId, ClickType click, Player player) {
        if (click != ClickType.PICKUP && click != ClickType.QUICK_MOVE || !(player instanceof ServerPlayer holder)) {
            return false;
        }
        Grip grip = Grips.of(holder);
        Grip.Loan loan = grip == null ? null : grip.loan();
        ItemStack onCursor = hands.getCarried();
        if (loan == null || slotId != loan.standHand().ordinal() || !loan.stand().equals(hands.standEntity.getUUID())
                || !onCursor.isEmpty() && !SwordStacks.isLent(onCursor)) {
            return false;
        }
        takeBack(holder);
        return true;
    }

    /** Something out of the screen itself is to go into the Stand's hands. As above. */
    public static boolean answersHandover(ItemStack thing, Player player) {
        if (!SwordStacks.isLent(thing)) {
            return false;
        }
        if (player instanceof ServerPlayer holder) {
            takeBack(holder);
        }
        return true;
    }

    private static void takeBack(ServerPlayer holder) {
        AnubisActs.press(holder, HolderAct.TAKE_BACK).tell(holder);
    }
}
