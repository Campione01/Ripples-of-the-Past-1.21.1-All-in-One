package rotp.addons.oasis.client;

import javax.annotation.Nullable;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import rotp.addons.oasis.OasisAddon;
import rotp.addons.oasis.OasisSpec;
import rotp.addons.oasis.ability.DomainAbility;
import rotp.addons.oasis.ability.DragUnderAbility;
import rotp.addons.oasis.ability.GrabAbility;
import rotp.addons.oasis.ability.GroundShockAbility;
import rotp.addons.oasis.ability.OasisBarrageAbility;
import rotp.addons.oasis.ability.OasisGuardAbility;
import rotp.addons.oasis.ability.OasisHeavyPunchAbility;
import rotp.addons.oasis.ability.OasisPunchAbility;
import rotp.addons.oasis.ability.SpikeRainAbility;
import rotp.addons.oasis.ability.SpitStonesAbility;
import rotp.addons.oasis.entity.OasisControllerEntity;
import rotp.core.api.client.animation.AddonPlayerAnimations.PlayerAnimationState;
import rotp.core.core.JojoMod;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.entityaction.LivingComponentAction;

/** What the wearer's own body does during a move: the action is the unseen controller's, the clip is played on him. */
final class WearerPoses {
    private static final ResourceLocation CORE_CLIPS = JojoMod.resLoc("hamon");
    private static final String BARRAGE = "punch_barrage";
    private static final String HEAVY = "sunlight_yellow_overdrive";
    /** Where that clip holds the fist back, where it lets it fly, how long until it lands, and where it is over. */
    private static final float HEAVY_HELD_BACK_TICK = 79;
    private static final float HEAVY_LET_FLY_TICK = 80;
    private static final float HEAVY_FLIES_TICKS = 4;
    private static final float HEAVY_OVER_TICK = 91;

    // "_user" tells the check for broken motion that these move a player's body.
    private static final ResourceLocation OWN_CLIPS = OasisAddon.id("oasis_user");
    /** When the fist of this clip lands, and when it is over. */
    private static final float ELBOW_LANDS_TICK = 4;
    private static final float ELBOW_OVER_TICK = 10;
    /** When the arms are up in this clip, and how long the rest of it is, which closes to a ring. */
    private static final float GUARD_UP_TICKS = 4;
    private static final float GUARD_SWAY_TICKS = 64;

    private WearerPoses() {}

    @Nullable
    static PlayerAnimationState of(Player player, float partialTick) {
        OasisControllerEntity stand = OasisAddon.controller(player);
        if (stand == null) {
            return null;
        }
        EntityActionInstance action = LivingComponentAction.getCurEntityAction(stand);
        PlayerAnimationState move = action != null && !action.isOver() ? move(stand, action, action.getPhaseTick() + partialTick) : null;
        if (move != null) {
            return move;
        }
        return stand.strikesWithElbow() ? own("swim", player.tickCount + partialTick) : null;
    }

    private static PlayerAnimationState own(String clip, float tick) {
        return new PlayerAnimationState(OWN_CLIPS, clip, tick);
    }

    @Nullable
    private static PlayerAnimationState move(OasisControllerEntity stand, EntityActionInstance action, float inPhase) {
        ActionPhase phase = action.getPhase();
        if (action.ability instanceof OasisBarrageAbility) {
            return phase == ActionPhase.PERFORM ? new PlayerAnimationState(CORE_CLIPS, BARRAGE, inPhase) : null;
        }
        if (action.ability instanceof OasisHeavyPunchAbility) {
            float flying = sinceItWentOff(action, inPhase) + HEAVY_FLIES_TICKS;
            float tick = flying < 0 ? Math.min(inPhase, HEAVY_HELD_BACK_TICK) : HEAVY_LET_FLY_TICK + flying;
            return tick <= HEAVY_OVER_TICK ? new PlayerAnimationState(CORE_CLIPS, HEAVY, tick) : null;
        }
        if (action.ability instanceof OasisPunchAbility) {
            float tick = ELBOW_LANDS_TICK + sinceItWentOff(action, inPhase);
            // On firm ground it is the player's own swing.
            return stand.strikesWithElbow() && tick <= ELBOW_OVER_TICK ? own("elbow_punch", Math.max(tick, 0)) : null;
        }
        if (action.ability instanceof GrabAbility) {
            return phase == ActionPhase.PERFORM ? own("grab", inPhase) : null;
        }
        if (action.ability instanceof SpitStonesAbility) {
            return own("spit", sinceItWentOff(action, inPhase));
        }
        if (action.ability instanceof SpikeRainAbility) {
            return own("spit_up", OasisSpec.CHARGE_TICKS + sinceItWentOff(action, inPhase));
        }
        if (action.ability instanceof GroundShockAbility) {
            return own("ground_shock", OasisSpec.CHARGE_TICKS + sinceItWentOff(action, inPhase));
        }
        if (action.ability instanceof OasisGuardAbility) {
            float swaying = inPhase - GUARD_UP_TICKS;
            return phase == ActionPhase.PERFORM ? own("guard", swaying < 0 ? inPhase : GUARD_UP_TICKS + swaying % GUARD_SWAY_TICKS) : null;
        }
        if (action.ability instanceof DomainAbility) {
            // While one is open the same key ends it, and there is nothing to knead.
            return phase == ActionPhase.BUTTON_CHARGE && stand.hasDomain() ? null
                    : own("domain", OasisSpec.DOMAIN_CHARGE_TICKS + sinceItWentOff(action, inPhase));
        }
        if (action.ability instanceof DragUnderAbility) {
            if (phase != ActionPhase.PERFORM) {
                return own("drag_ready", inPhase);
            }
            return stand.dragsUnder() ? own("drag_under", inPhase) : new PlayerAnimationState(CORE_CLIPS, BARRAGE, inPhase);
        }
        return null;
    }

    /** In ticks, below 0 while he winds up or holds the key. */
    private static float sinceItWentOff(EntityActionInstance action, float inPhase) {
        return switch (action.getPhase()) {
            case PERFORM -> inPhase;
            case RECOVERY -> action.phasesLength.getFloat(ActionPhase.PERFORM) + inPhase;
            default -> inPhase - action.phasesLength.getFloat(action.getPhase());
        };
    }
}
