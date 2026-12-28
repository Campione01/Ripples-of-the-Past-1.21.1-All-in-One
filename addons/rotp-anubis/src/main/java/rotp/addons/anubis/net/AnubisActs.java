package rotp.addons.anubis.net;

import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import rotp.addons.anubis.AnubisLine;
import rotp.addons.anubis.api.AnubisServices;
import rotp.addons.anubis.api.BladeInfusions;
import rotp.addons.anubis.api.EndReason;
import rotp.addons.anubis.api.HolderAct;
import rotp.addons.anubis.api.HostKind;
import rotp.addons.anubis.api.Outcome;
import rotp.addons.anubis.api.Wielder;
import rotp.addons.anubis.grip.Grips;
import rotp.addons.anubis.grip.HeldFast;
import rotp.addons.anubis.grip.Wielders;
import rotp.addons.anubis.ground.GroundKeeper;
import rotp.addons.anubis.ground.LooseBlade;
import rotp.addons.anubis.host.Hosts;
import rotp.core.init.ModStatusEffects;

/**
 * Everything a player asks of the sword with a button goes through here, once: are they able to, is it theirs, does the will
 * allow it, then the part that does it. Server thread only.
 */
public final class AnubisActs {
    private AnubisActs() {}

    /** Their button went down. The caller tells them a refusal ({@link Outcome#tell}). */
    public static Outcome press(ServerPlayer player, HolderAct act) {
        // The way out stays open whatever else holds the player.
        if (act == HolderAct.SHEATHE) {
            return Grips.sheathe(player);
        }
        Outcome able = act.sentByClient() ? able(player) : Outcome.NOT_IN_HAND;
        if (!able.done()) {
            return able;
        }
        Wielder wielder = Wielders.of(player);
        return wielder == null ? pressAsleep(player, act) : pressAwake(player, wielder, act);
    }

    private static Outcome able(ServerPlayer player) {
        if (!player.isAlive() || player.isSpectator()) {
            return Outcome.NOT_IN_HAND;
        }
        if (Grips.timeStandsStillFor(player)) {
            return Outcome.TIME_STANDS_STILL;
        }
        if (HeldFast.is(player)) {
            return Outcome.BUSY;
        }
        return ModStatusEffects.isStunned(player) ? Outcome.refused(AnubisLine.BODY_DISOBEYS.text()) : Outcome.DONE;
    }

    private static Outcome pressAwake(ServerPlayer player, Wielder wielder, HolderAct act) {
        boolean lent = wielder.grip().loan() != null;
        if (act == HolderAct.LEND) {
            return Grips.lend(player, wielder.sword());
        }
        if (act == HolderAct.DRAW || act == HolderAct.TAKE_BACK && !lent) {
            return lent ? Outcome.STAND_HAS_IT : Outcome.ALREADY_BARE;
        }
        // What a Stand can do hangs on the Stand and not on the sword: the moves know it.
        boolean infusedDraw = act == HolderAct.DRAW_SLASH && BladeInfusions.runs(player);
        if (!lent && !infusedDraw && !hasMove(wielder.sword(), act)) {
            return Outcome.NO_SUCH_MOVE;
        }
        if (!lent && !infusedDraw && isOutOfTheMousesReach(wielder.hand(), act)) {
            return Outcome.NOT_IN_HAND;
        }
        Component refusal = AnubisServices.will().refuses(player, wielder.sword(), act);
        if (refusal != null) {
            return Outcome.refused(refusal);
        }
        return switch (act) {
            case INFUSE -> Grips.infuse(wielder);
            case TAKE_BACK -> {
                Grips.endLoan(player, EndReason.TAKEN_BACK);
                yield Outcome.DONE;
            }
            case MOVE_OVER -> AnubisServices.moving().start(wielder);
            default -> AnubisServices.moves().start(wielder, act);
        };
    }

    private static Outcome pressAsleep(ServerPlayer player, HolderAct act) {
        if (act == HolderAct.INFUSE) return Outcome.NOT_BARE;
        InteractionHand hand = Grips.handWithSpirit(player);
        if (hand == null || isOutOfTheMousesReach(hand, act)) {
            return Outcome.NOT_IN_HAND;
        }
        ItemStack sword = player.getItemInHand(hand);
        HostKind kind = Hosts.kindOf(sword);
        return switch (act) {
            case DRAW -> Grips.draw(player, hand, act);
            case LEND -> Grips.lend(player, sword);
            case TAKE_BACK -> kind.hasScabbard() ? Outcome.NOT_BARE : Outcome.ALREADY_BARE;
            case DRAW_SLASH -> kind.hasScabbard() ? drawAnd(player, hand, act) : Outcome.NO_SUCH_MOVE;
            // Out of a scabbard only one stroke comes; without one, asking for something is as good as holding it on purpose.
            default -> kind.hasScabbard() ? Outcome.NOT_BARE : hasMove(sword, act) ? drawAnd(player, hand, act) : Outcome.NO_SUCH_MOVE;
        };
    }

    private static boolean hasMove(ItemStack sword, HolderAct act) {
        return !act.needsAntiqueSword() || Hosts.kindOf(sword).hasScabbard();
    }

    /** Our own client takes the mouse for the blade only where it strikes: in the main hand. A changed one can ask for more. */
    private static boolean isOutOfTheMousesReach(InteractionHand hand, HolderAct act) {
        return hand != InteractionHand.MAIN_HAND && act.needsAntiqueSword();
    }

    private static Outcome drawAnd(ServerPlayer player, InteractionHand hand, HolderAct act) {
        Outcome check = act == HolderAct.MOVE_OVER ? Outcome.DONE : AnubisServices.moves().check(player, act);
        if (!check.done()) {
            return check;
        }
        Outcome drawn = Grips.draw(player, hand, act);
        Wielder wielder = Wielders.of(player);
        if (!drawn.done() || wielder == null) {
            // Plain steel comes out without a will and without its strokes.
            return drawn;
        }
        return act == HolderAct.MOVE_OVER ? AnubisServices.moving().start(wielder) : AnubisServices.moves().start(wielder, act);
    }

    /** Their button went up: only what lasts while it is down takes notice. */
    public static void release(ServerPlayer player, HolderAct act) {
        Wielder wielder = act.held() ? Wielders.of(player) : null;
        if (wielder == null) {
            return;
        }
        if (act == HolderAct.MOVE_OVER) {
            AnubisServices.moving().release(wielder);
        } else {
            AnubisServices.moves().release(wielder, act);
        }
    }

    /** They reach with an empty hand for a sword that stands or lies there; the game has seen to the distance. The caller tells them a refusal. */
    public static Outcome takeUp(ServerPlayer player, LooseBlade blade) {
        // One press is one act: as long as the button stays down it takes the sword up and does not draw it too.
        if (!Grips.usesAnew(player)) {
            return Outcome.BUSY;
        }
        Outcome able = able(player);
        return able.done() ? GroundKeeper.takeUp(player, blade) : able;
    }
}
