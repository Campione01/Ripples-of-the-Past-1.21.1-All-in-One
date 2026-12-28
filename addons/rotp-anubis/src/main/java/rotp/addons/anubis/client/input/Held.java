package rotp.addons.anubis.client.input;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Predicate;

import javax.annotation.Nullable;

import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import rotp.addons.anubis.api.Dwelling;
import rotp.addons.anubis.api.HolderAct;
import rotp.addons.anubis.api.SwordIdentity;
import rotp.addons.anubis.api.SwordStacks;
import rotp.addons.anubis.api.WillPhase;
import rotp.addons.anubis.grip.GripView;
import rotp.addons.anubis.grip.Wielders;
import rotp.addons.anubis.host.Hosts;

/**
 * What a player has of the spirit's sword now, as their own client can tell. Names no class of the client, so that a game test
 * can ask it.
 *
 * @param hand the hand in which they have the blade themself; null when their Stand has it, or when they have it nowhere
 * @param antiqueSword whether it is our own blade, whose strokes the mouse makes
 * @param known whether they have ever drawn it: before that nothing may tell them what lives in it
 * @param taken whether their body is the sword's now
 * @param canMoveOver whether it obeys them and their other hand holds a sword it could enter
 */
record Held(Place place, @Nullable InteractionHand hand, boolean antiqueSword, boolean known, boolean taken, boolean canMoveOver) {
    enum Place {
        NOWHERE,
        /** Our own blade in its scabbard. */
        SHEATHED,
        /** Any other sword in which the spirit sleeps. */
        ASLEEP,
        /** Bare in their own hand, with the spirit awake. */
        OUT,
        /** Their Stand has the blade. */
        LENT
    }

    static final Held NOTHING = new Held(Place.NOWHERE, null, false, false, false, false);

    /** @param everDrawn whether they have ever drawn the spirit with this token */
    static Held of(Player player, Predicate<UUID> everDrawn) {
        GripView view = GripView.of(player);
        boolean taken = view != null && view.phase() == WillPhase.FIT;
        InteractionHand hand = handWithItsHome(player);
        // View and stack reach a client one after the other. Whichever still speaks of the Stand is believed, for a row that is gone
        // for a single frame forgets which slot was chosen.
        if (view != null && (view.lentTo().isPresent() || hand != null && SwordStacks.isLent(player.getItemInHand(hand)))) {
            return new Held(Place.LENT, null, false, true, taken, false);
        }
        if (hand == null) {
            return NOTHING;
        }
        ItemStack sword = player.getItemInHand(hand);
        boolean antiqueSword = Hosts.kindOf(sword).hasScabbard();
        if (view == null) {
            SwordIdentity identity = SwordStacks.identity(sword);
            return new Held(antiqueSword ? Place.SHEATHED : Place.ASLEEP, hand, antiqueSword,
                    identity != null && everDrawn.test(identity.token()), false, false);
        }
        return new Held(Place.OUT, hand, antiqueSword, true, taken,
                view.phase() == WillPhase.OBEYING && Hosts.canHost(player.getItemInHand(Wielders.other(hand))));
    }

    /** The hand with the sword the spirit lives in, whoever has its blade. */
    @Nullable
    private static InteractionHand handWithItsHome(Player player) {
        for (InteractionHand hand : InteractionHand.values()) {
            if (Dwelling.of(player.getItemInHand(hand)) != null) {
                return hand;
            }
        }
        return null;
    }

    /** Whether the mouse buttons are the blade's: every other sword keeps its own, and so does the Stand that has this one. */
    boolean takesMouse() {
        return antiqueSword && hand == InteractionHand.MAIN_HAND;
    }

    /**
     * Whether sneak and the use button put the blade away now, ahead of everything else that press could mean. It is the way out of
     * the will's grip, so it hangs on nothing that happens to stand before them. In a fit every sword has a way of its own for it.
     *
     * @param standOut whether their Stand is out; while it is away, a click is the main hand's first
     * @param variation whether the variation key is down as well, which leaves the press to the Stand
     */
    boolean sheathesBySneaking(boolean standOut, boolean variation) {
        return place == Place.OUT && antiqueSword && !taken && (standOut ? !variation : hand == InteractionHand.MAIN_HAND);
    }

    /**
     * What the holder's own row of the skill bar offers, in its order. The bar takes four slots: a power that can go into the blade,
     * the phasing slash as long as the blade is out, the draw-slash while such a power is in it, and last over into the sword in the
     * other hand when the spirit can enter it, and else the hand of the Stand, for which the core has a key as well.
     *
     * @param hasStand whether they have a Stand, out or not. One that cannot hold a sword has its slot too, a closed one
     * @param canInfuse whether they have a power that can go into the blade ({@link rotp.addons.anubis.api.BladeInfusions#of})
     * @param infused whether it is in the blade now
     */
    List<HolderAct> row(boolean hasStand, boolean canInfuse, boolean infused) {
        if (!known || place == Place.NOWHERE) {
            return List.of();
        }
        List<HolderAct> acts = new ArrayList<>();
        boolean awake = place == Place.OUT || place == Place.LENT;
        if (awake && canInfuse) {
            acts.add(HolderAct.INFUSE);
        }
        if (place != Place.SHEATHED) {
            acts.add(HolderAct.PHASING);
        }
        if (awake && canInfuse && infused) {
            acts.add(HolderAct.DRAW_SLASH);
        }
        if (place == Place.LENT) {
            acts.add(HolderAct.TAKE_BACK);
        } else if (place != Place.SHEATHED && canMoveOver) {
            acts.add(HolderAct.MOVE_OVER);
        } else if (hasStand) {
            acts.add(HolderAct.LEND);
        }
        return List.copyOf(acts);
    }
}
