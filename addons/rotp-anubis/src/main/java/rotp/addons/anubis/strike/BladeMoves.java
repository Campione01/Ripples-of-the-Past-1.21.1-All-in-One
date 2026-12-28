package rotp.addons.anubis.strike;

import javax.annotation.Nullable;

import net.minecraft.world.entity.LivingEntity;
import rotp.addons.anubis.AnubisLine;
import rotp.addons.anubis.api.BladeInfusions;
import rotp.addons.anubis.api.HolderAct;
import rotp.addons.anubis.api.Moves;
import rotp.addons.anubis.api.Outcome;
import rotp.addons.anubis.api.WantedRule;
import rotp.addons.anubis.api.Wielder;
import rotp.addons.anubis.grip.Grip;
import rotp.addons.anubis.grip.Grips;
import rotp.addons.anubis.grip.HeldFast;
import rotp.addons.anubis.grip.Wielders;
import rotp.addons.anubis.host.Hosts;
import rotp.addons.anubis.stand.StandHands;
import rotp.addons.anubis.strike.RunningMove.Wish;
import rotp.core.init.ModStatusEffects;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.entityaction.netcode.SyncType;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;

/**
 * Starts, joins and ends the moves with the blade. A move is weighed as a whole before it begins; from then on it runs as an action
 * of its body. What is asked for while another one runs comes right after it, and of several such wishes the last one.
 */
final class BladeMoves implements Moves {
    private static final int COMBO_REMEMBERED_TICKS = 12;
    /** So long a wish waits for the body to come out of a move that is none of the blade's. */
    private static final int WAITS_FOR_THE_BODY_TICKS = 10;
    /** Whoever has lowered the guard for less than this does not strike out with it when it comes up again. */
    private static final int GUARD_LOWERED_AT_LEAST_TICKS = 10;
    /** To and fro. The third slash is a holder's own. */
    private static final int SLASHES_OF_A_STAND = 2;

    /** Where a holder is in their moves, kept in the grip. In ticks of the server. */
    private static final class Flow {
        private int nextSlash;
        private int slashEndedAtTick;
        /** As long as the button of the guard is down, whatever else they do in between; otherwise null. */
        @Nullable
        private Wish guard;
        private int guardLoweredAtTick = -GUARD_LOWERED_AT_LEAST_TICKS;
        @Nullable
        private Wish waiting;
        private int waitsUntilTick;
    }

    private static Flow flow(Grip grip) {
        return grip.state(Flow.class, Flow::new);
    }

    private static int now(LivingEntity being) {
        return being.level().getServer().getTickCount();
    }

    // -- Asking ------------------------------------------------------------------------------------------------------------

    @Override
    public Outcome check(LivingEntity holder, HolderAct act) {
        Move move = Move.of(act);
        if (move == null) {
            return Outcome.NO_SUCH_MOVE;
        }
        Wielder wielder = Wielders.of(holder);
        LivingEntity body = wielder == null ? holder : wielder.body();
        Outcome able = able(holder, body, move);
        return able.done() && isBusyOtherwise(body, move) ? Outcome.BUSY : able;
    }

    private static Outcome able(LivingEntity holder, LivingEntity body, Move move) {
        if (HeldFast.is(holder)) {
            return Outcome.BUSY;
        }
        if (body != holder && move != Move.PHASING && !isStrokeOfAStand(body, move)
                && !(move == Move.DRAW_SLASH && BladeInfusions.runs(holder))) {
            return Outcome.STAND_HAS_IT;
        }
        if (Grips.timeStandsStillFor(holder)) {
            return Outcome.TIME_STANDS_STILL;
        }
        if (ModStatusEffects.isStunned(body)) {
            return Outcome.refused(AnubisLine.BODY_DISOBEYS.text());
        }
        if (Rests.ticksLeft(holder, move.act()) > 0) {
            return move == Move.DRAW_SLASH ? Outcome.refused(AnubisLine.STILL_TREMBLES.text()) : Outcome.STILL_RESTS;
        }
        // One stamina for both, but never two barrages at once.
        if (move == Move.FLURRY && standBarrages(holder)) {
            return Outcome.BUSY;
        }
        // A plain slash is always left to them: it takes what strength there is.
        return move == Move.SLASH || Exertion.canPay(holder, move.staminaPoints()) ? Outcome.DONE
                : Outcome.refused(AnubisLine.NO_STRENGTH.text());
    }

    /** A Stand without a cut of its own has these two of a holder's moves, with whatever sword it has been lent. */
    static boolean isStrokeOfAStand(LivingEntity body, @Nullable Move move) {
        return (move == Move.SLASH || move == Move.FLURRY) && body instanceof StandEntity stand && StandHands.cutsLikeAHolder(stand);
    }

    static boolean standBarrages(LivingEntity holder) {
        return StandBarrage.runs(summonedStand(holder));
    }

    @Nullable
    private static StandEntity summonedStand(LivingEntity user) {
        StandPower power = StandPower.get(user);
        return power == null ? null : power.getSummonedStandEntity();
    }

    private static boolean isBusyOtherwise(LivingEntity body, Move move) {
        EntityActionInstance current = LivingComponentAction.getCurEntityAction(body);
        return current != null && !current.isOver() && !(current instanceof RunningMove)
                && !current.canBeCancelledInto(MoveAction.of(move));
    }

    // -- Starting ----------------------------------------------------------------------------------------------------------

    @Override
    public Outcome start(Wielder wielder, HolderAct act) {
        return ask(wielder, act, null);
    }

    @Override
    public Outcome start(Wielder wielder, HolderAct act, WantedRule wanted) {
        return ask(wielder, act, wanted);
    }

    private static Outcome ask(Wielder wielder, HolderAct act, @Nullable WantedRule wanted) {
        Move move = Move.of(act);
        LivingEntity body = wielder.body();
        boolean infusedDraw = move == Move.DRAW_SLASH && BladeInfusions.runs(wielder.holder());
        boolean foreignBlow = !infusedDraw && act.needsAntiqueSword() && !Hosts.kindOf(wielder.sword()).hasScabbard()
                && !isStrokeOfAStand(body, move);
        if (move == null || foreignBlow && (wanted == null || move != Move.SLASH)) {
            return Outcome.NO_SUCH_MOVE;
        }
        if (move == Move.DRAW_SLASH && !infusedDraw && wanted == null && !Vigor.hasJustBeenDrawn(wielder.grip())) {
            return Outcome.ALREADY_BARE;
        }
        Outcome able = able(wielder.holder(), body, move);
        if (!able.done()) {
            return able;
        }
        RunningMove running = RunningMove.of(body);
        if (foreignBlow) {
            return running != null || isBusyOtherwise(body, move) ? Outcome.BUSY : ForeignBlow.strike(wielder, wanted);
        }
        if (running != null && running.move() == move && act.held() && running.getPhase() != ActionPhase.RECOVERY) {
            return Outcome.DONE;
        }
        Wish wish = new Wish(move, wanted);
        Flow flow = flow(wielder.grip());
        if (move == Move.GUARD) {
            flow.guard = wish;
        }
        if (running != null && !running.move().givesWayTo(move, running.getPhase())) {
            running.setNext(wish);
            return Outcome.DONE;
        }
        if (isBusyOtherwise(body, move)) {
            // A guard whose button is down comes up by itself as soon as it can.
            if (move != Move.GUARD) {
                flow.waiting = wish;
                flow.waitsUntilTick = now(body) + WAITS_FOR_THE_BODY_TICKS;
            }
            return Outcome.DONE;
        }
        return begin(wielder, wish, true);
    }

    /** @param pressed whether they have asked for it just now, and it does not only come back */
    private static Outcome begin(Wielder wielder, Wish wish, boolean pressed) {
        Move move = wish.move();
        Flow flow = flow(wielder.grip());
        int tick = now(wielder.holder());
        RunningMove before = RunningMove.of(wielder.body());
        boolean flows = before != null && before.move() == Move.SLASH || tick - flow.slashEndedAtTick <= COMBO_REMEMBERED_TICKS;
        int slashesInARow = wielder.lent() ? SLASHES_OF_A_STAND : Move.SLASH.steps();
        int step = move == Move.SLASH && flows ? flow.nextSlash % slashesInARow : 0;
        boolean strikesOut = pressed && tick - flow.guardLoweredAtTick >= GUARD_LOWERED_AT_LEAST_TICKS;
        RunningMove next = RunningMove.of(wielder, wish, step, strikesOut);
        if (LivingComponentAction.getComponent(wielder.body()).setAction(next, wielder.holder(), SyncType.TRACKING_AND_SELF) == null) {
            return Outcome.BUSY;
        }
        flow.waiting = null;
        if (move == Move.SLASH) {
            flow.nextSlash = (step + 1) % slashesInARow;
        }
        if (move != Move.FLURRY) {
            Exertion.pay(wielder.holder(), move.staminaPoints());
        }
        if (move.restTicks() > 0) {
            Rests.begin(wielder.holder(), move.act(), move.restTicks());
        }
        return Outcome.DONE;
    }

    // -- Going on ----------------------------------------------------------------------------------------------------------

    /**
     * In every tick of the recovery of a move: what has been asked for in between has its turn as soon as this one gives way, and
     * at its end at the latest.
     */
    static void goOn(Wielder wielder, RunningMove running) {
        Wish wish = running.next();
        boolean isAtItsEnd = running.getPhaseTicksLeft() <= 1;
        if (wish != null && (isAtItsEnd || running.move().givesWayTo(wish.move(), running.getPhase()))) {
            running.setNext(null);
            follow(wielder, wish);
        } else if (wish == null && isAtItsEnd) {
            raiseGuardAgain(wielder);
        }
    }

    /** It is weighed anew: much may have changed since they asked. */
    private static void follow(Wielder wielder, Wish wish) {
        Outcome able = able(wielder.holder(), wielder.body(), wish.move());
        (able.done() ? begin(wielder, wish, true) : able).tell(wielder.holder());
    }

    /** Their hand has been on it all the while. When it cannot come up any more, they have to raise it anew. */
    private static void raiseGuardAgain(Wielder wielder) {
        Flow flow = flow(wielder.grip());
        Wish guard = flow.guard;
        if (guard != null && !(able(wielder.holder(), wielder.body(), Move.GUARD).done() && begin(wielder, guard, false).done())) {
            flow.guard = null;
        }
    }

    /** Every tick of a live grip: whatever waits for the body. */
    static void tick(Wielder wielder) {
        Flow flow = flow(wielder.grip());
        LivingEntity body = wielder.body();
        Wish wish = flow.waiting;
        if (wish != null && !isBusyOtherwise(body, wish.move())) {
            flow.waiting = null;
            follow(wielder, wish);
        } else if (wish != null && now(body) >= flow.waitsUntilTick) {
            flow.waiting = null;
        } else if (wish == null && flow.guard != null && RunningMove.of(body) == null && !ModStatusEffects.isStunned(body)
                && !isBusyOtherwise(body, Move.GUARD)) {
            raiseGuardAgain(wielder);
        }
    }

    // -- Ending ------------------------------------------------------------------------------------------------------------

    static void ended(RunningMove move, Grip grip) {
        if (move.move() == Move.SLASH) {
            flow(grip).slashEndedAtTick = now(move.getPerformer());
        } else if (move.move() == Move.GUARD) {
            flow(grip).guardLoweredAtTick = now(move.getPerformer());
        }
    }

    @Override
    public void release(Wielder wielder, HolderAct act) {
        Move move = act.held() ? Move.of(act) : null;
        if (move == null) {
            return;
        }
        Flow flow = flow(wielder.grip());
        if (move == Move.GUARD) {
            flow.guard = null;
        }
        if (flow.waiting != null && flow.waiting.move() == move) {
            flow.waiting = null;
        }
        RunningMove running = RunningMove.of(wielder.body());
        if (running == null || !running.isOf(wielder.grip())) {
            return;
        }
        if (running.next() != null && running.next().move() == move) {
            running.setNext(null);
        }
        if (running.move() == move) {
            if (move == Move.GUARD) {
                end(wielder.body());
            } else {
                running.startRecovery();
            }
        }
    }

    static void breakGuard(Wielder wielder) {
        flow(wielder.grip()).guard = null;
        RunningMove running = RunningMove.of(wielder.body());
        if (running != null && running.move() == Move.GUARD && running.isOf(wielder.grip())) {
            end(wielder.body());
            Outcome.refused(AnubisLine.NO_STRENGTH.text()).tell(wielder.holder());
        }
    }

    @Override
    @Nullable
    public HolderAct running(Wielder wielder) {
        RunningMove running = RunningMove.of(wielder.body());
        return running != null && running.isOf(wielder.grip()) ? running.move().act() : null;
    }

    @Override
    public void stop(Wielder wielder) {
        Flow flow = flow(wielder.grip());
        flow.waiting = null;
        flow.guard = null;
        endOf(wielder.holder(), wielder.grip());
        StandEntity stand = summonedStand(wielder.holder());
        if (stand != null) {
            endOf(stand, wielder.grip());
        }
    }

    private static void endOf(LivingEntity body, Grip grip) {
        RunningMove running = RunningMove.of(body);
        if (running != null && running.isOf(grip)) {
            end(body);
        }
    }

    private static void end(LivingEntity body) {
        LivingComponentAction.getComponent(body).setAction(null, SyncType.TRACKING_AND_SELF);
    }
}
