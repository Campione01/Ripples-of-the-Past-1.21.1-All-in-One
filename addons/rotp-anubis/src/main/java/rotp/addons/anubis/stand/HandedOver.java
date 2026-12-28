package rotp.addons.anubis.stand;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import rotp.addons.anubis.api.Dwelling;
import rotp.addons.anubis.api.SwordPart;
import rotp.addons.anubis.dwelling.Dwellings;
import rotp.addons.anubis.grip.Grips;
import rotp.addons.anubis.host.Hosts;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;

/**
 * The real sword in a Stand's hand: its user has put it there beside a container screen. As soon as the two are near each other
 * that becomes a loan like any other, the stack itself in the user's inventory. Until then, and while no slot is free there, the
 * Stand carries it like any thing, and the spirit sleeps; so it always carries the broken-off point, which has no grip. Server
 * thread only.
 */
final class HandedOver {
    private HandedOver() {}

    /** Once a tick, after the grips: whoever had it awake in their own hand until now has let go of it. */
    static void tick(ServerPlayer player) {
        StandEntity stand = StandHands.beside(player);
        if (stand == null) {
            return;
        }
        for (InteractionHand hand : InteractionHand.values()) {
            ItemStack thing = stand.getItemInHand(hand);
            if (Dwelling.of(thing) != null && Hosts.partOf(thing) != SwordPart.POINT) {
                becomesALoan(player, stand, hand);
                return;
            }
        }
    }

    private static void becomesALoan(ServerPlayer user, StandEntity stand, InteractionHand hand) {
        Inventory inventory = user.getInventory();
        ItemStack sword = stand.getItemInHand(hand);
        int slot = inventory.getFreeSlot();
        boolean ready = slot >= 0 && Grips.of(user) == null && user.isAlive() && !user.isSpectator() && !Grips.timeStandsStillFor(user)
                && StandHands.canHold(StandPower.get(user), stand) && StandHands.isWithinReach(stand, user)
                && StandHands.handFor(stand, hand) != null;
        if (!ready || !Dwellings.settle(user, sword)) {
            return;
        }
        stand.setItemInHand(hand, ItemStack.EMPTY);
        inventory.setItem(slot, sword);
        Grips.refillUnlessLent(user, sword);
        if (!StandLoans.outOf(hand, () -> Grips.lend(user, sword)).done()) {
            inventory.setItem(slot, ItemStack.EMPTY);
            stand.setItemInHand(hand, sword);
        }
    }
}
