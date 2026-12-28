package rotp.addons.anubis.stand;

import java.util.Objects;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

import javax.annotation.Nullable;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import rotp.addons.anubis.AnubisAddon;
import rotp.addons.anubis.AnubisLine;
import rotp.addons.anubis.api.EndReason;
import rotp.addons.anubis.api.Loans;
import rotp.addons.anubis.api.Outcome;
import rotp.addons.anubis.api.SwordIdentity;
import rotp.addons.anubis.api.SwordStacks;
import rotp.addons.anubis.api.Wielder;
import rotp.addons.anubis.dwelling.Dwellings;
import rotp.addons.anubis.grip.Grip;
import rotp.addons.anubis.grip.Grips;
import rotp.core.api.stand.StandHeldItemLocks;
import rotp.core.powersystem.ability.condition.ConditionCheck;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.subsystems.entity_externalcontainer._stand.input.StandItemInput;

/**
 * What a Stand has of the sword while it is lent: a copy of the bare blade in a hand that is locked for everybody else. The real
 * stack never leaves its holder, so however a Stand comes to its end, nothing is lost with it. Server thread only.
 */
final class StandLoans implements Loans {
    private static final ResourceLocation LOCK = AnubisAddon.id("loan");

    /** The hand of the Stand in which the real sword lies at this moment ({@link #outOf}). */
    @Nullable
    private static InteractionHand alreadyIn;

    /** Lends a sword that has been in this hand of the Stand itself until now, so that it stays there. */
    static Outcome outOf(InteractionHand standHand, Supplier<Outcome> lend) {
        alreadyIn = standHand;
        try {
            return lend.get();
        } finally {
            alreadyIn = null;
        }
    }

    @Override
    public Outcome check(LivingEntity holder) {
        StandEntity stand = StandHands.beside(holder);
        if (stand == null) {
            return Outcome.STAND_NOT_HERE;
        }
        if (!StandHands.canHold(StandPower.get(holder), stand)) {
            return Outcome.refused(AnubisLine.STAND_CANNOT_HOLD.text());
        }
        ConditionCheck near = StandItemInput.distanceCondition(stand, holder);
        if (!near.isPositive()) {
            return Outcome.refused(near.getWarning());
        }
        return StandHands.handFor(stand, alreadyIn) == null ? Outcome.refused(AnubisLine.STAND_HANDS_FULL.text()) : Outcome.DONE;
    }

    @Override
    public Grip.Loan give(LivingEntity holder, ItemStack sword) {
        StandEntity stand = StandHands.beside(holder);
        InteractionHand hand = stand == null ? null : StandHands.handFor(stand, alreadyIn);
        if (hand == null || !StandHeldItemLocks.lock(stand, hand, LOCK)) {
            throw new IllegalStateException("The Stand of " + holder + " cannot take the sword: this has to be asked first");
        }
        show(stand, hand, sword);
        SecondBlade.keep(stand);
        if (!OpenLoan.isOpenFor(holder)) {
            TwoSwordStyle.opens(holder, stand, Objects.requireNonNull(Grips.of(holder)));
        }
        return new Grip.Loan(stand.getUUID(), hand);
    }

    private static void show(StandEntity stand, InteractionHand hand, ItemStack sword) {
        ItemStack copy = Dwellings.displayOf(sword);
        if (!ItemStack.matches(copy, stand.getItemInHand(hand))) {
            StandHeldItemLocks.set(stand, hand, LOCK, copy);
        }
    }

    @Override
    public void clear(LivingEntity holder, Grip.Loan loan) {
        StandEntity stand = find(holder, loan.stand());
        if (stand == null) {
            return;
        }
        OpeningPose.end(stand);
        StandHeldItemLocks.unlock(stand, loan.standHand(), LOCK);
        if (SwordStacks.isDisplay(stand.getItemInHand(loan.standHand()))) {
            stand.setItemInHand(loan.standHand(), ItemStack.EMPTY);
        }
        SecondBlade.lose(stand);
    }

    /** Null when it is gone, and with it all it had. Out of loaded chunks no level knows it, but its user still does. */
    @Nullable
    private static StandEntity find(LivingEntity holder, UUID id) {
        StandPower power = StandPower.get(holder);
        StandEntity theirs = power == null ? null : power.getSummonedStandEntity();
        if (theirs != null && theirs.getUUID().equals(id)) {
            return theirs;
        }
        for (ServerLevel level : holder.getServer().getAllLevels()) {
            if (level.getEntity(id) instanceof StandEntity stand) {
                return stand;
            }
        }
        return null;
    }

    @Override
    public void lendWhile(Wielder wielder, BooleanSupplier needed) {
        FitLoan.begin(wielder, needed);
    }

    @Override
    public void tick(Wielder wielder) {
        Grip.Loan loan = wielder.grip().loan();
        if (loan == null) {
            return;
        }
        EndReason over = whyOver(wielder, loan);
        if (FitLoan.isRunning(wielder.grip())) {
            if (over != null || !FitLoan.goesOn(wielder)) {
                Grips.endLoan(wielder.holder(), EndReason.TAKEN_BACK);
                return;
            }
        } else if (over != null) {
            SwordIdentity identity = SwordStacks.identity(wielder.sword());
            Grips.endLoan(wielder.holder(), over);
            OpenLoan.leave(wielder.holder(), identity);
            return;
        }
        StandEntity stand = (StandEntity) wielder.body();
        show(stand, loan.standHand(), wielder.sword());
        SecondBlade.keep(stand);
        TwoSwordStyle.tick(wielder, stand);
    }

    /** Null while the Stand can go on holding it. */
    @Nullable
    private static EndReason whyOver(Wielder wielder, Grip.Loan loan) {
        if (!(wielder.body() instanceof StandEntity stand) || !stand.isAlive()) {
            return EndReason.STAND_AWAY;
        }
        if (stand.level() != wielder.holder().level()) {
            return EndReason.CHANGED_DIMENSION;
        }
        if (!StandHands.canHold(StandPower.get(wielder.holder()), stand)
                || !LOCK.equals(StandHeldItemLocks.owner(stand, loan.standHand()))) {
            return EndReason.STAND_CHANGED;
        }
        return StandHands.hasStrayed(stand, wielder.holder()) ? EndReason.OUT_OF_RANGE : null;
    }
}
