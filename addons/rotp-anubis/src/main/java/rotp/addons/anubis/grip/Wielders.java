package rotp.addons.anubis.grip;

import java.util.ArrayList;
import java.util.List;

import javax.annotation.Nullable;

import net.minecraft.server.MinecraftServer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import rotp.addons.anubis.api.SwordStacks;
import rotp.addons.anubis.api.Wielder;
import rotp.addons.anubis.host.Hosts;
import rotp.addons.anubis.ledger.SpiritLedger;
import rotp.addons.anubis.ledger.SpiritRecord;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;

/** Who fights with a waking sword now. Server thread only. */
public final class Wielders {
    private Wielders() {}

    /**
     * The wielder this being is part of: a holder, or the Stand their sword is lent to. Null for everybody else, and when the
     * real sword is no longer where its grip says.
     */
    @Nullable
    public static Wielder of(LivingEntity being) {
        if (being instanceof StandEntity stand) {
            LivingEntity user = stand.getUser();
            Wielder wielder = user == null ? null : of(user);
            return wielder != null && wielder.body() == stand ? wielder : null;
        }
        Grip grip = Grips.of(being);
        return grip == null ? null : of(being, grip);
    }

    @Nullable
    static Wielder of(LivingEntity holder, Grip grip) {
        SpiritRecord record = record(holder, grip);
        ItemStack real = realStack(holder, grip);
        if (record == null || real.isEmpty()) {
            return null;
        }
        Grip.Loan loan = grip.loan();
        if (loan == null) {
            return new Wielder(holder, holder, grip.hand(), real, record, grip);
        }
        StandPower power = StandPower.get(holder);
        StandEntity stand = power == null ? null : power.getSummonedStandEntity();
        // A Stand that has gone leaves the holder as the body until the loans have seen it in this tick.
        return stand != null && stand.getUUID().equals(loan.stand())
                ? new Wielder(holder, stand, loan.standHand(), real, record, grip)
                : new Wielder(holder, holder, grip.hand(), real, record, grip);
    }

    /** For the end of a grip whose sword has been taken away: the wielder with an empty stack. */
    @Nullable
    static Wielder parting(LivingEntity holder, Grip grip) {
        SpiritRecord record = record(holder, grip);
        return record == null ? null : new Wielder(holder, holder, grip.hand(), ItemStack.EMPTY, record, grip);
    }

    @Nullable
    private static SpiritRecord record(LivingEntity holder, Grip grip) {
        MinecraftServer server = holder.getServer();
        if (server == null) {
            throw new IllegalStateException("A grip is the server's business");
        }
        SpiritRecord record = SpiritLedger.get(server).spirit();
        return record != null && record.token().equals(grip.token()) ? record : null;
    }

    /**
     * The real stack of this grip: out in one of the holder's hands, or lent and anywhere in their storage. Empty when it is
     * neither. Follows it when it changes hands.
     */
    private static ItemStack realStack(LivingEntity holder, Grip grip) {
        if (grip.loan() != null) {
            for (ItemStack stack : storage(holder)) {
                if (grip.holds(SwordStacks.identity(stack)) && SwordStacks.isLent(stack)) {
                    return stack;
                }
            }
            return ItemStack.EMPTY;
        }
        for (InteractionHand hand : List.of(grip.hand(), other(grip.hand()))) {
            ItemStack stack = holder.getItemInHand(hand);
            if (isOut(grip, stack)) {
                grip.setHand(hand);
                return stack;
            }
        }
        return ItemStack.EMPTY;
    }

    /** Whether this is the stack the grip holds on by, with its blade there and out. */
    static boolean isOut(Grip grip, ItemStack stack) {
        return grip.holds(SwordStacks.identity(stack)) && !SwordStacks.isLent(stack) && Hosts.kindOf(stack).isBare(stack);
    }

    /** Everything the holder carries themself, the stack on their cursor included. */
    public static List<ItemStack> storage(LivingEntity holder) {
        List<ItemStack> stacks = new ArrayList<>();
        if (holder instanceof Player player) {
            Inventory inventory = player.getInventory();
            for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
                stacks.add(inventory.getItem(slot));
            }
            stacks.add(player.containerMenu.getCarried());
        } else {
            for (InteractionHand hand : InteractionHand.values()) {
                stacks.add(holder.getItemInHand(hand));
            }
        }
        return stacks;
    }

    public static InteractionHand other(InteractionHand hand) {
        return hand == InteractionHand.MAIN_HAND ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
    }
}
