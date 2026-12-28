package rotp.addons.anubis.stand;

import java.util.function.BooleanSupplier;

import javax.annotation.Nullable;

import net.minecraft.network.protocol.game.ClientboundSetCarriedItemPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import rotp.addons.anubis.AnubisLine;
import rotp.addons.anubis.api.Outcome;
import rotp.addons.anubis.api.SwordPart;
import rotp.addons.anubis.api.Wielder;
import rotp.addons.anubis.grip.Grip;
import rotp.addons.anubis.grip.Grips;
import rotp.addons.anubis.grip.HeldFast;
import rotp.core.api.stand.StandSummonCommandBlockers;
import rotp.core.powersystem.standpower.StandAwakening.AwakeningStage;
import rotp.core.powersystem.standpower.StandPower;

/**
 * In a fit a holder with Silver Chariot does not strike alone: the spirit calls their Stand and gives it the blade by itself, for as
 * long as the fit has need of it. Their hand stays at the scabbard all the while, for the blade comes back there. One for each
 * grip; server thread only.
 */
final class FitLoan {
    /** The loan the spirit has made; any other is the holder's own. */
    @Nullable
    private Grip.Loan loan;
    private BooleanSupplier needed = () -> false;

    private FitLoan() {}

    private static FitLoan of(Grip grip) {
        return grip.state(FitLoan.class, FitLoan::new);
    }

    /** Whether the Stand has the blade now by the spirit's doing. */
    static boolean isRunning(Grip grip) {
        return grip.loan() != null && of(grip).loan == grip.loan();
    }

    /** {@link rotp.addons.anubis.api.Loans#lendWhile}. */
    static void begin(Wielder wielder, BooleanSupplier needed) {
        LivingEntity holder = wielder.holder();
        Grip grip = wielder.grip();
        StandPower power = StandPower.get(holder);
        if (grip.loan() != null || grip.part() == SwordPart.POINT || !SecondBlade.isSilverChariot(power) || !StandHands.canHold(power)
                || !needed.getAsBoolean()) {
            return;
        }
        TwoSwordStyle.bySpirit(holder, () -> {
            if ((power.isSummoned() || call(holder, power)) && Grips.lend(holder, wielder.sword()).done()) {
                FitLoan own = of(grip);
                own.loan = grip.loan();
                own.needed = needed;
            }
        });
    }

    /** As their own key does it, and only when that would. Without a word if not: nobody has pressed it. */
    private static boolean call(LivingEntity user, StandPower power) {
        return power.userStandAwakeningState.stage == AwakeningStage.FULL_CONTROL
                && !StandSummonCommandBlockers.isRefused(user, power, true) && power.getPowerType().summon(user, power);
    }

    /** Once a tick while it runs: whether the spirit and its holder leave the blade with the Stand. */
    static boolean goesOn(Wielder wielder) {
        return (of(wielder.grip()).needed.getAsBoolean() || HeldFast.is(wielder.holder())) && isAtHand(wielder);
    }

    /** Whoever turns away from the scabbard is turned back. False when it lies in no slot that their hand could turn to. */
    private static boolean isAtHand(Wielder wielder) {
        LivingEntity holder = wielder.holder();
        ItemStack sword = wielder.sword();
        if (holder.getMainHandItem() == sword || holder.getOffhandItem() == sword) {
            return true;
        }
        if (holder instanceof ServerPlayer player) {
            Inventory inventory = player.getInventory();
            for (int slot = 0; slot < Inventory.getSelectionSize(); slot++) {
                if (inventory.getItem(slot) == sword) {
                    Outcome.refused(AnubisLine.BODY_DISOBEYS.text()).tell(player);
                    inventory.selected = slot;
                    player.connection.send(new ClientboundSetCarriedItemPacket(slot));
                    return true;
                }
            }
        }
        return false;
    }
}
