package rotp.addons.anubis.will;

import java.util.List;

import javax.annotation.Nullable;

import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.entity.LivingEntity;
import rotp.core.init.ModSpecialActions;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.ability.AbilityId;
import rotp.core.powersystem.ability.EntityActionAbility;
import rotp.core.powersystem.ability.condition.ConditionCheck;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.ability.input.AbilityInput;
import rotp.core.powersystem.entityaction.EntityActionInputState.HeldInputEntry;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.subsystems.target.ActionTarget;

/**
 * Works the holder's own Stand for the will, through the same door as a key. It uses plain moves only, never one that is the
 * Stand's own secret or that costs its user something rare. One for each grip; server thread only.
 */
final class StandDriver {
    static final String PUNCH = "punch";
    static final String HEAVY_PUNCH = "heavy_punch";
    static final String BARRAGE = "barrage";
    static final String GUARD = "guard";
    /** Silver Chariot's, in place of the first three: it has no punch. */
    static final String LIGHT_ATTACK = "light_attack";
    static final String SWEEPING_ATTACK = "sweeping_attack";
    static final String MELEE_BARRAGE = "melee_barrage";
    private static final List<String> PLAIN_MOVES =
            List.of(PUNCH, HEAVY_PUNCH, BARRAGE, GUARD, LIGHT_ATTACK, SWEEPING_ATTACK, MELEE_BARRAGE);
    private static final List<String> LONG_HOLDS = List.of(BARRAGE, MELEE_BARRAGE, GUARD);

    private static final int LONGEST_HOLD_TICKS = 120;
    private static final int USUAL_BARRAGE_OR_GUARD_TICKS = 20;
    private static final int USUAL_HOLD_TICKS = 12;

    /** The move under way, from just before its press until its action is over: the core asks for refusals all that time. */
    @Nullable
    private AbilityId pressing;
    @Nullable
    private EntityActionInstance action;
    /** The key of the move while it is down. */
    @Nullable
    private HeldInputEntry held;
    private int heldTicks;

    /** Whether this move is the will's own doing. */
    boolean presses(Ability ability) {
        return pressing != null && pressing.equals(ability.abilityId);
    }

    /** Lets go of every key the holder has down for a power of theirs and tells their client, so that nothing of theirs runs on. */
    static void takeOver(LivingEntity user) {
        AbilityInput.interruptHeldInputs(user, PowerClass.STAND);
        AbilityInput.interruptHeldInputs(user, PowerClass.PLAYER_POWER);
    }

    /**
     * What the holder and their Stand strike at. To be said every tick before the level ticks: the holder's client goes on
     * sending where they look.
     *
     * @param foe null: nothing
     */
    static void aim(LivingEntity user, @Nullable StandEntity stand, @Nullable LivingEntity foe) {
        ActionTarget aim = foe == null ? ActionTarget.EMPTY : new ActionTarget(foe);
        LivingComponentAction.getComponent(user).entityAim.setTarget(aim);
        if (stand != null) {
            LivingComponentAction.getComponent(stand).entityAim.setTarget(aim.copy());
        }
    }

    /** Whether its user has sent it away: a press would only call it back. */
    static boolean isCalledBack(StandEntity stand) {
        EntityActionInstance action = stand.getCurStandAction();
        return action != null && action.ability == ModSpecialActions.STAND_UNSUMMON.get();
    }

    /**
     * Presses one of the plain moves and keeps its key down as long as such a move is usually held ({@link #tick}).
     *
     * @param prey whom it is meant for; {@link WorkedStand} lets it go past everybody else to its end
     * @return false when the Stand cannot do it now; then nothing has happened, and the holder is told nothing, for it was not
     * their press
     */
    boolean press(StandPower power, String move, LivingEntity prey) {
        if (!PLAIN_MOVES.contains(move)) {
            throw new IllegalArgumentException("Not a move the sword may use: " + move);
        }
        LivingEntity user = power.getUser();
        // Asked like this the core does not take it for a mistake when a Stand has no such move.
        Ability ability = power.getMoveset().getAbility(move);
        if (pressing != null || !(ability instanceof EntityActionAbility pressed) || !isWayOpen(ability, power)
                || ability.getStaminaCost(power) > power.getStamina() || pressed.wouldBufferInput(user)) {
            return false;
        }
        // Said before the check: our own refusal of the holder's presses is part of it.
        pressing = ability.abilityId;
        try {
            ConditionCheck check = ability.checkConditions(power);
            if (check.isPositive() || check.shouldContinueHold()) {
                held = AbilityInput.keyPressMob(ability, user, new FriendlyByteBuf(Unpooled.EMPTY_BUFFER), InputMethod.HOLD);
            }
        } finally {
            if (held == null) {
                pressing = null;
            }
        }
        if (held == null) {
            return false;
        }
        action = held.action instanceof EntityActionInstance started ? started : null;
        if (action != null) {
            WorkedStand.remember(action, prey);
        }
        heldTicks = 0;
        return true;
    }

    /** A finisher comes when the blows before it have opened the way. The core asks for that at a key, not at a press like ours. */
    private static boolean isWayOpen(Ability ability, StandPower power) {
        StandEntity stand = power.getSummonedStandEntity();
        return ability.isStandFinisherOf == null || stand != null && ability.isAbilityUnlocked(power)
                && stand.getFinisherMeter() >= ability.isStandFinisherOf.minFinisherValue();
    }

    /** Whether a move of the will is under way. */
    boolean busy() {
        return pressing != null;
    }

    /** Every tick of a fit: lets go of the key when the move has had its time. */
    void tick(LivingEntity user) {
        if (held != null) {
            heldTicks++;
            if (hasHadItsTime()) {
                letGo(user);
            }
        }
        if (held == null && (action == null || action.isOver())) {
            pressing = null;
            action = null;
        }
    }

    /** Lets go of the key now; what the move does afterwards by itself goes on. Nothing when none is down. */
    void letGo(LivingEntity user) {
        if (held != null) {
            short key = held.keyId;
            held = null;
            AbilityInput.keyRelease(key, user);
        }
    }

    /** The fit is over: the key goes up, and from now on the move is judged as if the holder had pressed it. */
    void stop(LivingEntity user) {
        letGo(user);
        pressing = null;
        action = null;
    }

    // Down while letting go would cut the move short, up when a charge is full or a move without an end of its own has run
    // as long as people hold it.
    private boolean hasHadItsTime() {
        if (action == null) {
            return true;
        }
        if (action.isOver() || heldTicks >= LONGEST_HOLD_TICKS || !(action.ability instanceof EntityActionAbility ability)
                || !ability.canBeStoppedByOriginalHoldCancel(action)) {
            return true;
        }
        int usualTicks = LONG_HOLDS.contains(ability.name()) ? USUAL_BARRAGE_OR_GUARD_TICKS : USUAL_HOLD_TICKS;
        float phaseLengthTicks = action.getCurPhaseLength();
        if (phaseLengthTicks > LONGEST_HOLD_TICKS) {
            return action.getPhaseTick() >= usualTicks;
        }
        return switch (action.getPhase()) {
            case BUTTON_CHARGE, WINDUP -> action.getPhaseTick() >= phaseLengthTicks;
            case PERFORM -> ability.isActionHeld(action) && action.getPhaseTick() >= usualTicks;
            default -> true;
        };
    }
}
