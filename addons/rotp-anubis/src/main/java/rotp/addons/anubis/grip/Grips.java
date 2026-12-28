package rotp.addons.anubis.grip;

import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Objects;
import java.util.Set;

import javax.annotation.Nullable;

import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetCarriedItemPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayer;
import rotp.addons.anubis.AnubisLine;
import rotp.addons.anubis.api.AnubisServices;
import rotp.addons.anubis.api.BladeBonds;
import rotp.addons.anubis.api.BladeInfusion;
import rotp.addons.anubis.api.BladeInfusions;
import rotp.addons.anubis.api.Cue;
import rotp.addons.anubis.api.Dwelling;
import rotp.addons.anubis.api.EndReason;
import rotp.addons.anubis.api.HolderAct;
import rotp.addons.anubis.api.HostKind;
import rotp.addons.anubis.api.Outcome;
import rotp.addons.anubis.api.SwordIdentity;
import rotp.addons.anubis.api.SwordPart;
import rotp.addons.anubis.api.SwordStacks;
import rotp.addons.anubis.api.WillPhase;
import rotp.addons.anubis.api.Wielder;
import rotp.addons.anubis.dwelling.Dwellings;
import rotp.addons.anubis.flight.FlyingBlade;
import rotp.addons.anubis.host.Hosts;
import rotp.addons.anubis.ledger.Sighting;
import rotp.addons.anubis.ledger.SpiritLedger;
import rotp.addons.anubis.ledger.SpiritRecord;
import rotp.addons.anubis.net.AnubisPackets;
import rotp.addons.anubis.strike.Rests;
import rotp.core.api.simulation.EntitySimulations;
import rotp.core.api.time.EntityTimeRates;
import rotp.core.subsystems.timestop.TimeStopState;

/**
 * Where the spirit's hold on somebody begins, lives and ends: the only place that wakes it in a hand, lends the blade to a Stand,
 * breaks it, knocks it away or puts it to sleep. Everything here checks first and then does all of it, and a request that comes
 * late or twice does nothing. Server thread only.
 */
public final class Grips {
    /** By identity: an entity that takes the place of another has its id, and entities are equal by id. */
    private static final Set<LivingEntity> HOLDERS = Collections.newSetFromMap(new IdentityHashMap<>());
    /** What is left in a creature's hand falls beside it, while the broken-off half flies away. */
    private static final Vec3 DROPS_BLOCKS_PER_TICK = new Vec3(0, 0.1, 0);
    /** The server tick in which the sword last left a hand awake: whatever of it falls to the ground in that tick stands in it. */
    private static int leftAwakeTick = -1;

    private Grips() {}

    /** The hold the spirit has on this being, or null. */
    @Nullable
    public static Grip of(LivingEntity holder) {
        return holder.getExistingDataOrNull(GripAttachments.GRIP.get());
    }

    /**
     * Whether the sun leaves this being alone, as the game burns the undead and as the core does: the first morning would end what
     * nobody has met yet. True of a creature for as long as the sword has it, never of a player. A client knows of no hold: there it
     * is always false.
     */
    public static boolean keepsFromTheSun(LivingEntity being) {
        return being instanceof Mob && of(being) != null;
    }

    /** Whether time stands still for this being, so that neither they nor the spirit can do anything. */
    public static boolean timeStandsStillFor(LivingEntity being) {
        return TimeStopState.shouldFreezeOnServer(being) || EntityTimeRates.isPersonallyFrozen(being);
    }

    /** Whether the spirit holds on to anybody through this piece, in their own hand or in that of their Stand. */
    public static boolean isHeld(@Nullable SwordIdentity identity) {
        return HOLDERS.stream().map(Grips::of).filter(Objects::nonNull).anyMatch(grip -> grip.holds(identity));
    }

    /** Whether the spirit holds on to this being through this very stack, and they have it themself. */
    public static boolean holdsBare(LivingEntity holder, ItemStack stack) {
        Grip grip = of(holder);
        return grip != null && grip.loan() == null && grip.holds(SwordStacks.identity(stack));
    }

    /**
     * Whether a player uses the sword anew. As long as the use button stays down the game goes on using it every few ticks, but one
     * press is one try. To be asked once for each use.
     */
    public static boolean usesAnew(ServerPlayer player) {
        return player.getData(GripAttachments.HANDS.get()).usesAnew(server(player).getTickCount());
    }

    // -- Waking ------------------------------------------------------------------------------------------------------------

    /**
     * The holder draws the sword in this hand on purpose. One that only claims to be the spirit's home comes out as well, as
     * plain steel.
     *
     * @param act {@link HolderAct#DRAW}, or a stroke that begins in the scabbard
     */
    public static Outcome draw(LivingEntity holder, InteractionHand hand, HolderAct act) {
        ItemStack stack = holder.getItemInHand(hand);
        Outcome check = mayTouch(holder, stack);
        if (!check.done()) {
            return check;
        }
        if (!isHome(holder, stack)) {
            Hosts.kindOf(stack).setBare(stack, true);
            AnubisServices.cues().send(holder, Cue.DULL);
            Outcome.refused(AnubisLine.ONLY_STEEL.text()).tell(holder);
            return Outcome.DONE;
        }
        // Last, and for the real sword only: its answer may leave a mark, so this is asked once for each try.
        check = willAllows(holder, stack, act);
        if (check.done()) {
            wake(holder, hand, stack, false);
        }
        return check;
    }

    /**
     * A sword that was in nobody's hands comes into this one. With its blade out it is drawn by that, and the spirit takes hold of
     * whoever has it now; in its scabbard it sleeps on until somebody draws it. A creature always has the blade out. Nobody asks the
     * will: only to a scabbard does it cling. Takes any sword, also one that nothing lives in.
     *
     * @param hand empty, or with this very stack in it already; else {@link Outcome#BUSY}
     * @param sword the stack itself, no copy of it. Once this is done it is theirs: whoever had it lets go of it at once
     * @param bare whether its blade is out
     */
    public static Outcome takeUp(LivingEntity being, InteractionHand hand, ItemStack sword, boolean bare) {
        Outcome check = checkTakeUp(being, hand, sword);
        if (!check.done()) {
            return check;
        }
        boolean home = isHome(being, sword);
        if (being.getItemInHand(hand) != sword) {
            being.setItemInHand(hand, sword);
        }
        boolean creature = !(being instanceof Player);
        if (home && of(being) == null && (bare || creature)) {
            wake(being, hand, sword, false);
        } else if (creature) {
            Hosts.kindOf(sword).setBare(sword, true);
        } else if (home) {
            ledger(being).held(SwordStacks.identity(sword), Sighting.of(being, sword));
            sleepsOn(being, hand);
        }
        return Outcome.DONE;
    }

    /** Whether {@link #takeUp} would give it to them now, with the same answers. Changes nothing. */
    public static Outcome checkTakeUp(LivingEntity being, InteractionHand hand, ItemStack sword) {
        ItemStack inHand = being.getItemInHand(hand);
        if (!inHand.isEmpty() && inHand != sword) {
            return Outcome.BUSY;
        }
        return sword.isEmpty() || SwordStacks.isLent(sword) || !canHaveIt(being)
                || Dwelling.of(sword) != null && !BladeBonds.canWield(being) ? Outcome.OUT_OF_REACH : Outcome.DONE;
    }

    /** Nobody dead or looking on, no machine's hand, and no copy of somebody in which another only foresees what they will do. */
    private static boolean canHaveIt(LivingEntity being) {
        return being.isAlive() && !being.isSpectator() && !(being instanceof FakePlayer) && !EntitySimulations.isSimulated(being);
    }

    private static Outcome mayTouch(LivingEntity holder, ItemStack stack) {
        if (Dwelling.of(stack) == null || !canHaveIt(holder) || !BladeBonds.canWield(holder)) {
            return Outcome.NOT_IN_HAND;
        }
        if (SwordStacks.isLent(stack)) {
            return Outcome.STAND_HAS_IT;
        }
        if (of(holder) != null) {
            return holdsBare(holder, stack) ? Outcome.ALREADY_BARE : Outcome.refused(AnubisLine.ONE_AT_A_TIME.text());
        }
        return Outcome.DONE;
    }

    /**
     * Whether the spirit lives in this stack, found out now that it is used. Two that say the same come from a bug or a creative
     * hand: the one that is awake is its home, the other is steel.
     */
    private static boolean isHome(LivingEntity holder, ItemStack stack) {
        if (!Dwellings.settle(holder, stack)) {
            return false;
        }
        if (isHeld(SwordStacks.identity(stack))) {
            Dwellings.leave(stack);
            return false;
        }
        return true;
    }

    private static Outcome willAllows(LivingEntity holder, ItemStack stack, HolderAct act) {
        Component refusal = AnubisServices.will().refuses(holder, stack, act);
        return refusal == null ? Outcome.DONE : Outcome.refused(refusal);
    }

    /** @param backAgain they had it in hand when they came into the world, and have not drawn it just now */
    private static Wielder wake(LivingEntity holder, InteractionHand hand, ItemStack stack, boolean backAgain) {
        SwordIdentity identity = ledger(holder).use(SwordStacks.identity(stack), holder.getUUID());
        // A held stack is written to only when somebody new has it: anything more would break into the moves of its own mod.
        Dwellings.inhabit(stack, identity);
        Hosts.kindOf(stack).setBare(stack, true);
        Wielder wielder = begin(holder, hand, stack, identity, backAgain);
        if (!backAgain) {
            AnubisServices.cues().send(holder, Cue.DRAWN);
        }
        return wielder;
    }

    private static Wielder begin(LivingEntity holder, InteractionHand hand, ItemStack stack, SwordIdentity identity,
            boolean backAgain) {
        SpiritLedger ledger = ledger(holder);
        SpiritRecord record = Objects.requireNonNull(ledger.spirit());
        record.drawnBy(identity.part(), holder.getUUID(), holder instanceof Player);
        Grip grip = new Grip(identity, hand);
        holder.setData(GripAttachments.GRIP.get(), grip);
        HOLDERS.add(holder);
        if (holder instanceof Player) {
            ledger.held(identity, Sighting.of(holder, stack));
        } else {
            // Whatever a creature carries, nobody has.
            ledger.alone(identity, Sighting.of(holder, stack));
        }
        Wielder wielder = new Wielder(holder, holder, hand, stack, record, grip);
        if (!backAgain) {
            AnubisServices.attunement().drawn(wielder);
        }
        AnubisServices.will().begin(wielder, backAgain);
        show(wielder);
        return wielder;
    }

    /**
     * Somebody is back in the world with the sword in hand. A creature has the blade out, always, and the spirit with it. On a
     * player its hold goes on if they were the last to have it bare; otherwise a blade with a scabbard goes back in, for nobody is
     * taken without having drawn it. A login calls this; whoever lets creatures hold the sword calls it when one of them is loaded.
     */
    public static void resume(LivingEntity holder) {
        for (InteractionHand hand : InteractionHand.values()) {
            ItemStack stack = holder.getItemInHand(hand);
            if (Dwelling.of(stack) == null || of(holder) != null) {
                continue;
            }
            HostKind kind = Hosts.kindOf(stack);
            if (!(holder instanceof Player)) {
                // Their Stand has let go of it when they left the world.
                SwordStacks.setLent(stack, false);
                if (BladeBonds.canWield(holder) && isHome(holder, stack)) {
                    wake(holder, hand, stack, true);
                } else {
                    kind.setBare(stack, true);
                }
            } else if (kind.hasScabbard() && kind.isBare(stack) && !SwordStacks.isLent(stack)) {
                // Of other swords their hands decide anew (watch).
                if (BladeBonds.canWield(holder) && wasLastHolder(holder, stack) && isHome(holder, stack)) {
                    wake(holder, hand, stack, true);
                } else {
                    kind.setBare(stack, false);
                }
            }
        }
    }

    private static boolean wasLastHolder(LivingEntity being, ItemStack stack) {
        SwordIdentity identity = SwordStacks.identity(stack);
        SpiritRecord record = ledger(being).spirit();
        return identity != null && record != null && being.getUUID().equals(record.lastHolder(identity.part()));
    }

    public static Outcome infuse(Wielder wielder) {
        LivingEntity holder = wielder.holder();
        Grip grip = wielder.grip();
        if (grip.infusion != null) return Outcome.BUSY;
        if (Rests.ticksLeft(holder, HolderAct.INFUSE) > 0) return Outcome.STILL_RESTS;
        BladeInfusion infusion = BladeInfusions.of(holder);
        if (infusion == null || !infusion.pay(wielder)) return Outcome.NO_SUCH_MOVE;
        grip.infusion = infusion;
        grip.infusedUntil = holder.level().getGameTime() + BladeInfusions.RUNS_TICKS;
        show(wielder);
        return Outcome.DONE;
    }

    /** Recheck after a bond spends charge, before the next target in the same stroke. */
    public static void updateInfusion(Wielder wielder) {
        LivingEntity holder = wielder.holder();
        Grip grip = wielder.grip();
        if (grip.infusion != null && (holder.level().getGameTime() >= grip.infusedUntil
                || !grip.infusion.isThere(holder) || !grip.infusion.lasts(wielder))) {
            endInfusion(holder, grip);
            show(wielder);
        }
    }

    private static void endInfusion(LivingEntity holder, Grip grip) {
        if (grip.infusion == null) return;
        grip.infusion = null;
        grip.infusedUntil = 0;
        Rests.afterInfusion(holder);
    }

    // -- Lending ----------------------------------------------------------------------------------------------------------

    /**
     * The holder gives the blade to their Stand, whether they have it out or not.
     *
     * @param sword the real stack, in the holder's own storage; it stays there without its blade
     */
    public static Outcome lend(LivingEntity holder, ItemStack sword) {
        Grip grip = of(holder);
        Wielder wielder = grip == null ? null : Wielders.of(holder, grip);
        if (grip != null && grip.loan() != null) {
            return Outcome.STAND_HAS_IT;
        }
        if (grip != null && (wielder == null || wielder.sword() != sword)) {
            return Outcome.refused(AnubisLine.ONE_AT_A_TIME.text());
        }
        Outcome check = grip == null ? mayTouch(holder, sword) : BladeBonds.canWield(holder) ? Outcome.DONE : Outcome.NOT_IN_HAND;
        if (check.done() && Hosts.partOf(sword) == SwordPart.POINT) {
            check = Outcome.refused(AnubisLine.STAND_CANNOT_HOLD.text());
        }
        if (check.done()) {
            check = AnubisServices.loans().check(holder);
        }
        if (check.done() && grip == null && !isHome(holder, sword)) {
            check = Outcome.refused(AnubisLine.ONLY_STEEL.text());
        }
        if (check.done()) {
            check = willAllows(holder, sword, HolderAct.LEND);
        }
        if (!check.done()) {
            return check;
        }
        if (wielder == null) {
            wielder = wake(holder, Objects.requireNonNullElse(handWith(holder, sword), InteractionHand.MAIN_HAND), sword, false);
        }
        AnubisServices.moves().stop(wielder);
        AnubisServices.moving().stop(wielder);
        wielder.grip().setLoan(AnubisServices.loans().give(holder, sword));
        Hosts.kindOf(sword).setBare(sword, false);
        SwordStacks.setLent(sword, true);
        AnubisServices.cues().send(holder, Cue.LENT);
        return Outcome.DONE;
    }

    /**
     * The Stand gives the blade back; nothing when it has none. Taken back on purpose while the rest of it is in the holder's
     * hand, it stays out and the hold goes on; in every other case it is put away and the hold is over.
     */
    public static void endLoan(LivingEntity holder, EndReason why) {
        if (!why.endsLoan()) {
            throw new IllegalArgumentException("Not a reason to end a loan: " + why);
        }
        Grip grip = of(holder);
        Grip.Loan loan = grip == null ? null : grip.loan();
        if (loan == null) {
            return;
        }
        Wielder wielder = Wielders.of(holder, grip);
        InteractionHand hand = wielder == null ? null : handWith(holder, wielder.sword());
        if (why != EndReason.TAKEN_BACK || hand == null) {
            release(holder, EndReason.SHEATHED);
            sleepsOn(holder, hand);
            return;
        }
        AnubisServices.moves().stop(wielder);
        boolean infused = grip.infusion != null;
        endInfusion(holder, grip);
        AnubisServices.loans().clear(holder, loan);
        grip.setLoan(null);
        grip.setHand(hand);
        SwordStacks.setLent(wielder.sword(), false);
        Hosts.kindOf(wielder.sword()).setBare(wielder.sword(), true);
        if (infused) show(Wielders.of(holder, grip));
        AnubisServices.cues().send(holder, Cue.TAKEN_BACK);
    }

    /** A stack a player carries that says their Stand has the blade though none has: it is whole again. */
    public static void refillUnlessLent(ServerPlayer carrier, ItemStack stack) {
        Grip grip = of(carrier);
        if (grip == null || grip.loan() == null || !grip.holds(SwordStacks.identity(stack))) {
            SwordStacks.setLent(stack, false);
        }
    }

    @Nullable
    private static InteractionHand handWith(LivingEntity holder, ItemStack stack) {
        for (InteractionHand hand : InteractionHand.values()) {
            if (holder.getItemInHand(hand) == stack) {
                return hand;
            }
        }
        return null;
    }

    // -- Moving into another sword ----------------------------------------------------------------------------------------

    /** Whether the spirit would go over now into what its holder has in their other hand. Changes nothing. */
    public static Outcome checkMoveOver(LivingEntity holder) {
        Grip grip = of(holder);
        Wielder wielder = grip == null ? null : Wielders.of(holder, grip);
        if (wielder == null) {
            return Outcome.NOT_IN_HAND;
        }
        if (HeldFast.is(holder)) {
            return Outcome.BUSY;
        }
        if (grip.loan() != null) {
            return Outcome.STAND_HAS_IT;
        }
        // Obeying for as long as a Resolve lasts is not enough: only its tamer sends it from sword to sword.
        if (!wielder.record().holder(holder.getUUID()).tamed()) {
            return Outcome.refused(AnubisLine.DOES_NOT_OBEY.text());
        }
        ItemStack next = holder.getItemInHand(Wielders.other(wielder.hand()));
        return Hosts.canHost(next) && Dwellings.keepsTheSpirit(next) ? Outcome.DONE : Outcome.NO_OTHER_SWORD;
    }

    /**
     * The spirit leaves the sword its holder has in hand and lives in the one in their other hand from now on, with everything it
     * knows and with its hold on them. The sword it leaves is what it was before. It does this for one it obeys and never by
     * itself.
     */
    public static Outcome moveOver(LivingEntity holder) {
        Outcome check = checkMoveOver(holder);
        if (!check.done()) {
            return check;
        }
        Grip grip = Objects.requireNonNull(of(holder));
        Wielder wielder = Objects.requireNonNull(Wielders.of(holder, grip));
        InteractionHand into = Wielders.other(wielder.hand());
        ItemStack next = holder.getItemInHand(into);
        AnubisServices.moves().stop(wielder);
        SwordIdentity home = Dwellings.goOver(server(holder), wielder.sword(), next);
        grip.follow(home, into);
        Hosts.kindOf(next).setBare(next, true);
        ledger(holder).held(home, Sighting.of(holder, next));
        AnubisServices.cues().send(holder, Cue.MOVED_OVER);
        return Outcome.DONE;
    }

    // -- Torn out of the hand, broken, thrown -----------------------------------------------------------------------------

    /**
     * Something snaps the blade that this being has out, in their own hand or in that of their Stand. The half with the grip
     * stays where the sword was, the other whirls away and comes to stand somewhere. The spirit lives on in both: it goes on with
     * a holder it obeys, and lets go of any other; out of a creature's hand the rest of the sword falls as well.
     *
     * @param velocity of the half that flies off, in blocks a tick
     * @return false when they have none out that can break: nothing has changed then
     */
    public static boolean breakBlade(LivingEntity holder, Vec3 velocity) {
        Grip grip = of(holder);
        Wielder wielder = grip == null ? null : Wielders.of(holder, grip);
        if (wielder == null || grip.part() != SwordPart.WHOLE) {
            return false;
        }
        ItemStack sword = wielder.sword();
        ItemStack point = Hosts.kindOf(sword).breakOff(sword);
        if (point.isEmpty()) {
            return false;
        }
        LivingEntity body = wielder.body();
        meet(holder);
        AnubisServices.moves().stop(wielder);
        AnubisServices.moving().stop(wielder);
        grip.follow(Dwellings.breakInTwo(server(holder), sword, point), grip.hand());
        SwordStacks.setLent(sword, grip.loan() != null);
        AnubisServices.cues().send(body, Cue.BROKEN);
        FlyingBlade.knockAway(body, point, velocity);
        if (!(holder instanceof Player)) {
            disarm(holder, DROPS_BLOCKS_PER_TICK);
            return true;
        }
        ledger(holder).held(SwordStacks.identity(sword), Sighting.of(holder, sword));
        if (!AnubisServices.attunement().obeys(Objects.requireNonNull(Wielders.of(holder, grip)))) {
            release(holder, EndReason.BROKEN);
        }
        return true;
    }

    /**
     * The sword is knocked out of this being's hand, or out of that of their Stand, and whirls away. The spirit lets go of them,
     * and the sword itself loses nothing by it.
     *
     * @param velocity in blocks a tick
     * @return false when they have none out: nothing has changed then
     */
    public static boolean disarm(LivingEntity holder, Vec3 velocity) {
        Grip grip = of(holder);
        Wielder wielder = grip == null ? null : Wielders.of(holder, grip);
        if (wielder == null) {
            return false;
        }
        LivingEntity body = wielder.body();
        ItemStack sword = wielder.sword();
        meet(holder);
        release(holder, EndReason.DISARMED);
        FlyingBlade.knockAway(body, sword.copyAndClear(), velocity);
        return true;
    }

    /** The creature that has brought it into the world has found somebody who fights it. */
    private static void meet(LivingEntity holder) {
        if (holder instanceof Mob creature) {
            Dwellings.creatureMet(creature);
        }
    }

    /**
     * Somebody throws the broken-off point out of this hand, whether Anubis lives in it or not. It never holds on to them: it flies
     * at somebody.
     *
     * @param way where to; how far that is does not matter
     * @param onlyAt whom alone it is meant for, or null for whoever comes into its way
     * @return false when they have no point in that hand or are {@link HeldFast}: nothing has changed then
     */
    public static boolean throwPoint(LivingEntity thrower, InteractionHand hand, Vec3 way, @Nullable LivingEntity onlyAt) {
        ItemStack point = thrower.getItemInHand(hand);
        if (Hosts.partOf(point) != SwordPart.POINT || HeldFast.is(thrower)) {
            return false;
        }
        Dwellings.settle(thrower, point);
        if (holdsBare(thrower, point)) {
            release(thrower, EndReason.LEFT_HAND);
        }
        // The stack itself stays what it is: emptied, the game would take it for one that has broken in use.
        thrower.setItemInHand(hand, ItemStack.EMPTY);
        FlyingBlade.throwPoint(thrower, point, way, onlyAt);
        return true;
    }

    /**
     * Only for {@code Dwellings}, and after time was turned back: the piece this being has is another one from now on. A hold it had
     * on them goes on.
     */
    public static void becomes(LivingEntity holder, SwordIdentity before, SwordIdentity now) {
        Grip grip = of(holder);
        if (grip != null && grip.holds(before)) {
            grip.follow(now, grip.hand());
        }
    }

    // -- Ending -----------------------------------------------------------------------------------------------------------

    /** The holder puts it away. Never asks the will: this is the way out for everybody it has taken. */
    public static Outcome sheathe(LivingEntity holder) {
        if (HeldFast.is(holder)) {
            return Outcome.BUSY;
        }
        Grip grip = of(holder);
        if (grip == null) {
            return handWithSpirit(holder) == null ? Outcome.NOT_IN_HAND : Outcome.NOT_BARE;
        }
        Wielder wielder = Wielders.of(holder, grip);
        release(holder, EndReason.SHEATHED);
        sleepsOn(holder, wielder == null ? null : handWith(holder, wielder.sword()));
        return Outcome.DONE;
    }

    /** Without a scabbard it lies in their hand as before, and must not wake by itself there. */
    private static void sleepsOn(LivingEntity holder, @Nullable InteractionHand hand) {
        if (hand != null && holder instanceof ServerPlayer player) {
            player.getData(GripAttachments.HANDS.get()).sleepsIn(hand);
        }
    }

    /** The spirit lets go of its holder, and with it everything it had begun with them. Nothing when it has no hold on them. */
    public static void release(LivingEntity holder, EndReason why) {
        if (!why.endsGrip()) {
            throw new IllegalArgumentException("Not a reason to let go: " + why);
        }
        Grip grip = of(holder);
        if (grip == null) {
            return;
        }
        Wielder wielder = Wielders.of(holder, grip);
        if (wielder == null) {
            wielder = Wielders.parting(holder, grip);
        }
        // Off first: whatever the services do now cannot end it a second time.
        HOLDERS.remove(holder);
        endInfusion(holder, grip);
        holder.removeData(GripAttachments.GRIP.get());
        holder.removeData(GripAttachments.VIEW.get());
        Grip.Loan loan = grip.loan();
        if (wielder != null) {
            AnubisServices.moves().stop(wielder);
            AnubisServices.moving().stop(wielder);
            AnubisServices.will().end(wielder, why);
        }
        if (loan != null) {
            AnubisServices.loans().clear(holder, loan);
            grip.setLoan(null);
        }
        if (leavesTheHandAwake(why, loan != null)) {
            leftAwakeTick = server(holder).getTickCount();
        }
        if (wielder != null && !wielder.sword().isEmpty()) {
            SwordStacks.setLent(wielder.sword(), false);
            Hosts.kindOf(wielder.sword()).setBare(wielder.sword(), staysOut(why, loan != null));
        }
        if (why == EndReason.SHEATHED) {
            AnubisServices.cues().send(holder, Cue.SHEATHED);
        }
    }

    /** Lets go of everybody, and answers whom. */
    public static List<LivingEntity> releaseAll(EndReason why) {
        List<LivingEntity> holders = List.copyOf(HOLDERS);
        holders.forEach(holder -> release(holder, why));
        return holders;
    }

    private static boolean staysOut(EndReason why, boolean wasLent) {
        return switch (why) {
            // It falls as it was held.
            case DIED, DISARMED -> true;
            // Bare in their own hand it waits for them, or stays there as steel; the Stand is gone with its user.
            case LEFT_WORLD, WENT_BACK -> !wasLent;
            default -> false;
        };
    }

    private static boolean leavesTheHandAwake(EndReason why, boolean wasLent) {
        return switch (why) {
            case DIED, DISARMED -> true;
            case LEFT_HAND -> !wasLent;
            default -> false;
        };
    }

    /**
     * A player throws the sword away.
     *
     * @param thrown on its way to the ground already
     * @return false when the will refuses to leave their hand: the sword is back in it then
     */
    public static boolean letsThrow(ServerPlayer holder, ItemStack thrown) {
        Grip grip = of(holder);
        if (grip == null || !grip.holds(SwordStacks.identity(thrown))) {
            return true;
        }
        Inventory inventory = holder.getInventory();
        // Out of an open inventory it goes: there is no hand it could stay in. In a fit they do not let go of an empty scabbard either.
        boolean outOfHand = (grip.loan() == null || grip.phase() == WillPhase.FIT) && inventory.getSelected().isEmpty()
                && holder.containerMenu.getCarried().isEmpty();
        if (outOfHand && (HeldFast.is(holder) || !willAllows(holder, thrown, HolderAct.DROP).tell(holder).done())) {
            inventory.setItem(inventory.selected, thrown);
            return false;
        }
        release(holder, EndReason.LEFT_HAND);
        return true;
    }

    /**
     * Whether this stack, on its way to the ground now, was awake until this moment, so that it stands there. Lets go of whoever
     * it was taken from.
     */
    public static boolean fallsAwake(MinecraftServer server, ItemStack stack) {
        SwordIdentity identity = SwordStacks.identity(stack);
        for (LivingEntity holder : List.copyOf(HOLDERS)) {
            Grip grip = of(holder);
            if (grip != null && grip.holds(identity)) {
                release(holder, grip.loan() == null ? EndReason.DISARMED : EndReason.LEFT_HAND);
            }
        }
        HostKind kind = Hosts.kindOf(stack);
        return leftAwakeTick == server.getTickCount() || kind.hasScabbard() && kind.isBare(stack);
    }

    // -- Every tick -------------------------------------------------------------------------------------------------------

    /** Once a server tick, before the levels tick: what the will aims at now holds for the whole tick. */
    static void tick(MinecraftServer server) {
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            // A player whom a rewind has replaced has the hold but is not on the list yet.
            if (of(player) != null) {
                HOLDERS.add(player);
            }
            if (player.isAlive() && !player.isSpectator() && !timeStandsStillFor(player)) {
                watchHands(player);
            }
        }
        for (LivingEntity holder : List.copyOf(HOLDERS)) {
            Grip grip = of(holder);
            if (grip == null || holder instanceof Player && holder.isRemoved()) {
                HOLDERS.remove(holder);
            } else if (holder.isRemoved()) {
                release(holder, EndReason.LEFT_WORLD);
            } else if (holder.isSpectator() || !BladeBonds.canWield(holder)) {
                release(holder, EndReason.SHEATHED);
            } else {
                tick(holder, grip);
            }
        }
    }

    /** Whether the blade is out is for its kind to say; what follows from it is the same for all. */
    private static void watchHands(ServerPlayer player) {
        HandWatch hands = player.getData(GripAttachments.HANDS.get());
        InteractionHand hand = handWithSpirit(player);
        hands.tick(hand);
        if (hand == null) {
            return;
        }
        ItemStack stack = player.getItemInHand(hand);
        HostKind kind = Hosts.kindOf(stack);
        boolean awake = holdsBare(player, stack);
        boolean used = player.swinging && player.swingingArm == hand || player.isUsingItem() && player.getUsedItemHand() == hand;
        boolean drawn = kind.isDrawn(player, hand, stack, hands.time(used, awake));
        if (awake) {
            // In a fit the hand is the sword's own: a blade at rest between two blows does not end it.
            boolean taken = Objects.requireNonNull(of(player)).phase() == WillPhase.FIT;
            if (!taken && hands.awayLongerThan(kind.restTicks(), drawn)) {
                release(player, EndReason.SHEATHED);
            }
        } else if (of(player) == null && hands.takesHold(drawn) && mayTouch(player, stack).done() && isHome(player, stack)) {
            // The will has no say in it: only in our scabbard can it stick, and no button of another mod is ever held back.
            wake(player, hand, stack, hands.sinceTheyCame());
        }
    }

    /** The hand in which this being has the spirit's sword with its blade, awake or not; null for neither. */
    @Nullable
    public static InteractionHand handWithSpirit(LivingEntity being) {
        for (InteractionHand hand : InteractionHand.values()) {
            ItemStack stack = being.getItemInHand(hand);
            if (Dwelling.of(stack) != null && !SwordStacks.isLent(stack)) {
                return hand;
            }
        }
        return null;
    }

    private static void tick(LivingEntity holder, Grip grip) {
        SpiritRecord spirit = ledger(holder).spirit();
        if (spirit != null && !spirit.livesIn(grip.part())) {
            // Whoever has the other half has made it whole, or let the spirit go over into another sword.
            release(holder, EndReason.WENT_BACK);
            Wielders.storage(holder).forEach(stack -> Dwellings.settle(holder, stack));
            return;
        }
        Wielder wielder = Wielders.of(holder, grip);
        if (wielder == null && holder instanceof ServerPlayer player && staysInHand(player, grip)) {
            wielder = Wielders.of(holder, grip);
        }
        if (wielder == null) {
            release(holder, EndReason.LEFT_HAND);
            return;
        }
        updateInfusion(wielder);
        if (timeStandsStillFor(holder)) {
            return;
        }
        AnubisServices.loans().tick(wielder);
        wielder = still(holder, grip);
        if (wielder != null) {
            AnubisServices.will().tick(wielder);
            wielder = still(holder, grip);
        }
        if (wielder != null) {
            AnubisServices.moving().tick(wielder);
            wielder = still(holder, grip);
        }
        if (wielder != null) {
            AnubisServices.strikes().tick(wielder);
        }
        if (of(holder) == grip && wielder != null) {
            show(wielder);
        }
    }

    /** The wielder as it is after a step that may have ended the loan, the hold or both. */
    @Nullable
    private static Wielder still(LivingEntity holder, Grip grip) {
        return of(holder) == grip ? Wielders.of(holder, grip) : null;
    }

    /**
     * The holder has turned to another slot of their hotbar. If the will does not let them, or somebody has the blade fast, their
     * hand goes back to the sword.
     */
    private static boolean staysInHand(ServerPlayer holder, Grip grip) {
        Inventory inventory = holder.getInventory();
        for (int slot = 0; slot < Inventory.getSelectionSize(); slot++) {
            ItemStack stack = inventory.getItem(slot);
            if (slot != inventory.selected && Wielders.isOut(grip, stack)) {
                if (!HeldFast.is(holder) && willAllows(holder, stack, HolderAct.SWITCH_SLOT).tell(holder).done()) {
                    return false;
                }
                inventory.selected = slot;
                holder.connection.send(new ClientboundSetCarriedItemPacket(slot));
                return true;
            }
        }
        return false;
    }

    private static void show(Wielder wielder) {
        LivingEntity holder = wielder.holder();
        GripView view = GripView.of(wielder);
        if (!view.equals(GripView.of(holder))) {
            holder.setData(GripAttachments.VIEW.get(), view);
        }
        if (holder instanceof ServerPlayer player) {
            tellWhatItKnows(player, wielder.record());
        }
    }

    /** Tells a player who has drawn it before what it knows, whenever that has changed; nothing to anybody else. */
    public static void tellWhatItKnows(ServerPlayer player, SpiritRecord record) {
        HandWatch hands = player.getData(GripAttachments.HANDS.get());
        if (hands.shownRevision != record.revision() && record.knows(player.getUUID())) {
            hands.shownRevision = record.revision();
            AnubisPackets.send(player, SwordFacts.of(record, player.getUUID()));
        }
    }

    static void forgetAll() {
        HOLDERS.clear();
        leftAwakeTick = -1;
    }

    private static SpiritLedger ledger(LivingEntity being) {
        return SpiritLedger.get(server(being));
    }

    private static MinecraftServer server(LivingEntity being) {
        MinecraftServer server = being.getServer();
        if (server == null || being.level().isClientSide()) {
            throw new IllegalStateException("The spirit wakes and sleeps on the server only");
        }
        return server;
    }
}
