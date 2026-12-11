package rotp.addons.tusk.client.render;

import javax.annotation.Nullable;
import rotp.core.client.entityrender.stand.StandEntityRenderState;
import rotp.core.client.standskin.StandSkin;
import rotp.core.powersystem.entityaction.ActionPhase;

/** Tusk's render state: the ACT, and what drives ACT4's chains and skirt (0.8.0 TuskModel.poseChainMotion). */
public final class TuskRenderState extends StandEntityRenderState {
    public enum ChainMotion { IDLE, BARRAGE, HEAVY }

    public int act;
    /** The skin whose texture is drawn: the per-ACT packages carry the same pixels under their own paths. */
    @Nullable
    public StandSkin textureSkin;
    public ChainMotion chainMotion = ChainMotion.IDLE;
    public ActionPhase actionPhase;
    public float phaseCompletion;
    /** TuskEntity nail phase (6 = Mounted Assault's entrance). */
    public int nailPhase;
    /** Whether a heavy punch is thrown with the right hand (its lead leg is the left). */
    public boolean heavyRightHand = true;
    /** How far ACT4 has straightened along the execution drill (0.8.0 TuskModel.poseExecutionDrill). */
    public float drillBlend;
    /** The combat execution's stage (-1 none) and its age, for the barrage-to-heavy blend (ExecutionPoseBlend). */
    public int combatStage = -1;
    /** ACT4 standing idle: the rig is held in the upright template (Act4IdlePose). */
    public boolean act4Idle;
    public float combatAge;
}
