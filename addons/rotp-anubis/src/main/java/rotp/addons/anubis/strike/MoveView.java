package rotp.addons.anubis.strike;

import javax.annotation.Nullable;

import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import rotp.addons.anubis.api.HolderAct;
import rotp.addons.anubis.api.SlashShape;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.standpower.entity.StandEntity;

/**
 * The move a body is in the middle of, as every side can see it: for trails, sounds and poses.
 *
 * @param act what was asked for
 * @param step which of the slashes that follow one another, from 0
 * @param hand the hand of the body the blade is in
 * @param phase wind-up, the stroke itself (for a flurry and a guard as long as they last), or recovery
 * @param phaseTicks how long it has been in that phase, with the part of this frame
 * @param phaseLengthTicks how long the phase takes as a whole
 * @param flurryTicks how long the flurry went on that is coming back now; 0 as long as it cuts, and for every other move
 * @param shape the stroke it leads to; null for a guard
 */
public record MoveView(HolderAct act, int step, InteractionHand hand, ActionPhase phase, float phaseTicks, float phaseLengthTicks,
        float flurryTicks, @Nullable SlashShape shape) {
    /** Both sides. The draw slash supplies its own intermediate offsets on the way out and back. */
    public static boolean usesDrawOffsets(StandEntity stand) {
        RunningMove move = RunningMove.of(stand);
        return move != null && move.move() == Move.DRAW_SLASH && move.getPhase() != ActionPhase.WINDUP;
    }

    /** Both sides; null while the body makes no move with the blade. */
    @Nullable
    public static MoveView of(LivingEntity body, float partialTick) {
        RunningMove running = RunningMove.of(body);
        if (running == null) {
            return null;
        }
        Stroke stroke = running.move().stroke(running.step());
        return new MoveView(running.move().act(), running.step(), running.hand(), running.getPhase(),
                running.getAnimPhaseTick(partialTick), running.getAnimPhaseLength(), running.flurryTicks(),
                stroke == null ? null : stroke.shape());
    }
}
