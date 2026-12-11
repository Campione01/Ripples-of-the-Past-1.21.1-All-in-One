package rotp.addons.tusk.client.execution;

import javax.annotation.Nullable;
import net.minecraft.util.Mth;
import rotp.addons.tusk.TuskAddon;
import rotp.addons.tusk.client.breach.BreachScene;
import rotp.addons.tusk.entity.TuskEntity;
import rotp.addons.tusk.util.ExecutionCombatTiming;
import rotp.core.api.RotpAddonApi;
import rotp.core.api.client.animation.AddonStandAnimations;
import rotp.core.api.client.animation.AddonStandAnimations.StandAnimationState;
import rotp.core.powersystem.standpower.entity.StandEntity;

/**
 * ACT4's poses through its executions, as scene clips (rotp_t:tusk_scenes): the mounted execution's unfolding into
 * the captured poses, and the combat execution's stages (0.8.0 TuskModel.executionCombatPose: the barrage held at its
 * start before it runs, then the heavy punch's windup and hit, held through the drill).
 */
public final class ExecutionClips {
    private static final float HEAVY_WINDUP_TICKS = 12.0F;
    private static final float HEAVY_PERFORM_TICKS = 1.0F;
    private static final float HEAVY_START = ExecutionCombatTiming.HEAVY_START_CUE;
    private static final float HEAVY_WINDUP_CUES = 5.1666718F;
    private static final int MOUNTED_CLIP_TICKS = 60;

    private ExecutionClips() {}

    public static void register() {
        if (RotpAddonApi.supportsFeature(RotpAddonApi.FEATURE_ADDON_STAND_ANIMATIONS_V1)) {
            AddonStandAnimations.register(TuskAddon.id("execution"), 10, ExecutionClips::clip);
        }
    }

    @Nullable
    private static StandAnimationState clip(StandEntity entity, float partial) {
        if (!(entity instanceof TuskEntity stand) || stand.getAct() != TuskAddon.ACT_4) {
            return null;
        }
        if (ExecutionStandPose.active(stand, partial)) {
            float age = Mth.clamp(stand.getExecutionTicks(partial), 0.0F, MOUNTED_CLIP_TICKS);
            return new StandAnimationState(BreachScene.SCENES, "act4_execution", age);
        }
        if (!stand.isExecutionCombat()) {
            return null;
        }
        int stage = stand.getExecutionCombatStage();
        float age = Math.max(0.0F, stand.getNailAnimationTicks(partial));
        return switch (stage) {
            case ExecutionCombatTiming.WINDUP -> new StandAnimationState(BreachScene.SCENES, "combat_barrage", 0.0F);
            case ExecutionCombatTiming.BARRAGE -> null;
            case ExecutionCombatTiming.HEAVY_WINDUP -> {
                float cue = ExecutionCombatTiming.cueTicks(stage, age);
                float p = Mth.clamp((cue - HEAVY_START) / HEAVY_WINDUP_CUES, 0.0F, 1.0F);
                yield new StandAnimationState(BreachScene.SCENES, "combat_heavy",
                        HEAVY_WINDUP_TICKS * p * p * (3.0F - 2.0F * p));
            }
            case ExecutionCombatTiming.HEAVY_HIT -> new StandAnimationState(BreachScene.SCENES, "combat_heavy",
                    HEAVY_WINDUP_TICKS + HEAVY_PERFORM_TICKS * Math.min(1.0F, age / 0.83332825F));
            default -> new StandAnimationState(BreachScene.SCENES, "combat_heavy",
                    HEAVY_WINDUP_TICKS + HEAVY_PERFORM_TICKS);
        };
    }
}
