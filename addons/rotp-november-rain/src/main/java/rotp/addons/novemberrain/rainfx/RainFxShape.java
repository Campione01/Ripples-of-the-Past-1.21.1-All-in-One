package rotp.addons.novemberrain.rainfx;

import javax.annotation.Nullable;

import rotp.addons.novemberrain.ability.BarrageRainAbility;
import rotp.addons.novemberrain.ability.DestroyItemAbility;
import rotp.addons.novemberrain.ability.HeavyRainAbility;
import rotp.addons.novemberrain.ability.LightRainAbility;
import rotp.addons.novemberrain.ability.NovemberRainStandAbility;
import rotp.addons.novemberrain.ability.RainBarrierAbility;
import rotp.addons.novemberrain.ability.RainShieldAbility;
import rotp.core.powersystem.entityaction.ActionPhase;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.standpower.entity.StandEntity;

/**
 * The drawn rain of each November Rain action: its layout, how strong it is and how fast its streaks run against
 * vanilla rain's. A pure function of the action, so the client and the GameTests read the same thing.
 */
public enum RainFxShape {
    LIGHT(0.65F, 0.85F),
    HEAVY(1.0F, 1.35F),
    CURTAIN(1.0F, 1.2F),
    SHIELD(0.85F, 1.2F),
    BURST(1.0F, 1.6F),
    DROP(1.0F, 2.0F),
    NONE(0.0F, 0.0F);

    /** Barrage Rain's burst under the Stand, from the action's start. */
    public static final int BURST_TICKS = 6;
    /** Precision Drop's single column. */
    public static final int DROP_TICKS = 6;
    /** The recovery of the rain pose plays this much of the light_rain clip, as the action clip timeline has it. */
    private static final double PERFORM_END = 0.05D;
    private static final double CLIP_END = 1.05D;
    /** ActionAnimationTiming's caps on how much faster than real time a phase may play its clip section. */
    private static final double PERFORM_CAP = 2.0D;
    private static final double RECOVERY_CAP = 2.25D;

    private final float intensity;
    private final float speed;

    RainFxShape(float intensity, float speed) {
        this.intensity = intensity;
        this.speed = speed;
    }

    /** The shape's full intensity (the alpha factor of its streaks). */
    public float intensity() {
        return intensity;
    }

    /** Its streaks' speed against vanilla rain's. */
    public float speed() {
        return speed;
    }

    public static RainFxShape of(StandEntity stand) {
        if (!stand.isAlive() || stand.isBeingRetracted() || stand.isRemoved()) {
            return NONE;
        }
        return of(stand.getCurStandAction());
    }

    public static RainFxShape of(@Nullable EntityActionInstance action) {
        if (action == null || action.isOver()) {
            return NONE;
        }
        if (action.ability instanceof BarrageRainAbility) {
            return action.getFullTicksPassed() < BURST_TICKS ? BURST : NONE;
        }
        if (action.getPhase() != ActionPhase.PERFORM) {
            return NONE;
        }
        if (action.ability instanceof LightRainAbility || action.ability instanceof DestroyItemAbility) {
            return LIGHT;
        }
        if (action.ability instanceof HeavyRainAbility) {
            return HEAVY;
        }
        if (action.ability instanceof RainBarrierAbility) {
            return CURTAIN;
        }
        if (action.ability instanceof RainShieldAbility) {
            return SHIELD;
        }
        return NONE;
    }

    /** The action's intensity now: the burst fades out over its ticks, the rest hold their shape's. */
    public static float intensity(@Nullable EntityActionInstance action) {
        RainFxShape shape = of(action);
        if (shape == BURST) {
            return Math.max(0.0F, 1.0F - action.getFullTicksPassed() / (float) BURST_TICKS);
        }
        return shape.intensity;
    }

    /**
     * Where the light_rain clip stands for the Stand's action, in seconds, as the action clip timeline maps it (PERFORM
     * over 0-0.05 s, RECOVERY over 0.05-1.05 s); -1 when the Stand does not hold the rain pose.
     */
    public static double sinkSeconds(@Nullable EntityActionInstance action) {
        if (action == null || action.isOver() || !(action.ability instanceof NovemberRainStandAbility rain)
                || rain.getEntityAnim(action) != NovemberRainStandAbility.RAIN_ANIM) {
            return -1.0D;
        }
        float completion = Math.min(Math.max(action.getPhaseRatio(), 0.0F), 1.0F);
        return switch (action.getPhase()) {
            case PERFORM -> fit(0.0D, PERFORM_END, action.getCurPhaseLength(), completion, PERFORM_CAP);
            case RECOVERY -> fit(PERFORM_END, CLIP_END, action.getCurPhaseLength(), completion, RECOVERY_CAP);
            default -> -1.0D;
        };
    }

    private static double fit(double start, double end, float lengthTicks, float completion, double cap) {
        double playable = lengthTicks * cap / 20.0D;
        if (lengthTicks > 0 && playable < end - start) {
            return start + completion * playable;
        }
        return start + (end - start) * completion;
    }
}
