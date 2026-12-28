package rotp.addons.emperor.action;

import rotp.core.powersystem.entityaction.ActionAnimIdentifier;
import rotp.core.powersystem.entityaction.ActionAnimIdentifier.ActionAnimIdHandsided;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.entityaction.netcode.SyncType;
import rotp.core.powersystem.entityaction.type.EntityActionType;
import rotp.core.powersystem.entityaction.type.SpecialEntityActionType;

import rotp.addons.emperor.EmperorAddon;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.Player;

/**
 * R775: the pose of a shot from the gun, Makuta Zeml's 1.21.1 clips (migration/author-1211-model): the gun arm raised along
 * the look, the other hand at the chest. It only poses the user; the shot itself is EmperorItem's.
 */
public final class EmperorShotAction extends SpecialEntityActionType {
    /** His single-shot clip is 0.25 s and holds its last frame; the aim stays up a quarter second after. */
    public static final int SHOT_TICKS = 10;
    /** His burst clip, 0.6667 s. */
    public static final int BURST_TICKS = 14;
    public static final String ANIMATION_SET_ID = "rotp_zemperor:emperor_shots";
    public static final ResourceLocation ANIMATION_SET = ResourceLocation.parse(ANIMATION_SET_ID);
    public static final ActionAnimIdHandsided SHOT =
            new ActionAnimIdHandsided(ActionAnimIdentifier.getOrCreate("emperor_shot", false));
    public static final ActionAnimIdHandsided BURST =
            new ActionAnimIdHandsided(ActionAnimIdentifier.getOrCreate("emperor_burst", false));

    private final boolean burst;

    private EmperorShotAction(ResourceLocation id, boolean burst) {
        super(null, id);
        this.burst = burst;
        animSet = ANIMATION_SET;
        anim = (burst ? BURST : SHOT).get(HumanoidArm.RIGHT);
    }

    public static EmperorShotAction single(ResourceLocation id) {
        return new EmperorShotAction(id, false);
    }

    public static EmperorShotAction burst(ResourceLocation id) {
        return new EmperorShotAction(id, true);
    }

    @Override
    public EntityActionInstance createActionObj() {
        return new ShotInstance(this, burst ? BURST_TICKS : SHOT_TICKS);
    }

    @Override
    public ActionAnimIdentifier getEntityAnim(EntityActionInstance action) {
        return (burst ? BURST : SHOT).get(EmperorSummonAction.gunArm(action.getPerformer()));
    }

    /**
     * Poses the player for a shot. Another action in progress (a summon, a move of another power) keeps going: the pose is
     * never worth cutting one short. A burst already posing keeps its clip running through its shots.
     */
    public static void play(Player player, boolean burst) {
        if (player.level().isClientSide()) {
            return;
        }
        LivingComponentAction actions = LivingComponentAction.getComponent(player);
        EntityActionInstance current = actions.getAction();
        EmperorShotAction type = (burst ? EmperorAddon.EMPEROR_BURST_ACTION : EmperorAddon.EMPEROR_SHOT_ACTION).get();
        if (!posesOver(current != null ? current.ability : null, type)) {
            return;
        }
        ShotInstance action = new ShotInstance(type, type.burst ? BURST_TICKS : SHOT_TICKS);
        action.setStartingPhase();
        actions.setAction(action, player, SyncType.TRACKING_AND_SELF);
    }

    /** Whether a shot's pose may start over the action in progress: none, or a single shot's pose before another shot. */
    static boolean posesOver(EntityActionType current, EmperorShotAction shot) {
        if (current == null) {
            return true;
        }
        return current instanceof EmperorShotAction posing && !posing.burst;
    }

    public static final class ShotInstance extends EntityActionInstance {
        private ShotInstance(EntityActionType ability, int ticks) {
            super(ability);
            phasesLength.put(ActionPhase.PERFORM, ticks);
        }

        @Override
        public boolean canBeCancelledInto(EntityActionType cancellingAbility) {
            return true;
        }
    }
}
