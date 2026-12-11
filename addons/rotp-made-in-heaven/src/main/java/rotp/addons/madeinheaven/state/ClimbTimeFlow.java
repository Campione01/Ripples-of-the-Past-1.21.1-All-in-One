package rotp.addons.madeinheaven.state;

import java.util.List;
import java.util.UUID;

import rotp.addons.madeinheaven.MadeInHeavenAddon;
import rotp.addons.madeinheaven.MadeInHeavenServerConfig;
import rotp.core.api.time.TimeFlowFields;
import rotp.core.api.time.TimeImmunities;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;

/** The new climb's world acceleration and the additional slowdown while its owner is still. */
final class ClimbTimeFlow {
    private static final List<TimeFlowFields.ThoughtStage> STAGES = List.of(
            new TimeFlowFields.ThoughtStage(0.20F, 1.0F / 2.0F),
            new TimeFlowFields.ThoughtStage(0.40F, 1.0F / 4.0F),
            new TimeFlowFields.ThoughtStage(0.60F, 1.0F / 8.0F),
            new TimeFlowFields.ThoughtStage(0.80F, 1.0F / 16.0F),
            new TimeFlowFields.ThoughtStage(0.95F, 1.0F / 40.0F));

    private ClimbTimeFlow() {}

    static float progress(int climbTicks) {
        int topHold = Math.max(1, MadeInHeavenServerConfig.universe().topPhaseHoldTicks());
        return Math.min(1.0F, (float) climbTicks / (TimeAccelerationService.TOP_PHASE_START + topHold));
    }

    static float thoughtRate(float progress) {
        float rate = 1.0F;
        for (TimeFlowFields.ThoughtStage stage : STAGES) {
            if (progress < stage.progress()) {
                break;
            }
            rate = stage.rate();
        }
        return rate;
    }

    /** Returns whether the client needs an immediate update about the thought trigger. */
    static boolean refresh(MinecraftServer server, TimeAccelerationState state, boolean enablesThought) {
        UUID owner = state.ownerUuid();
        if (!state.active() || !state.isMergedClimb() || owner == null) {
            return false;
        }
        float progress = progress(state.tickCounter());
        TimeFlowFields.Thought thought = enablesThought
                ? new TimeFlowFields.Thought(owner, progress, STAGES,
                        entity -> TimeLagService.affectedByThought(entity, owner))
                : null;
        TimeFlowFields.Field field = new TimeFlowFields.Field(MadeInHeavenAddon.id("time_acceleration"),
                TimeFlowFields.Scope.dimension(Level.OVERWORLD), state.worldTickMultiplier(),
                entity -> baseAffects(entity, owner), thought);
        if (state.flowField == null || !TimeFlowFields.update(server, state.flowField, field)) {
            state.flowField = TimeFlowFields.add(server, field);
        }
        boolean thinking = thought != null && !Float.isNaN(thought.rate())
                && owner.equals(TimeFlowFields.activeThoughtTrigger(server));
        boolean changed = thinking != state.thinkingActive;
        state.thinkingActive = thinking;
        return changed;
    }

    private static boolean baseAffects(Entity entity, UUID owner) {
        if (entity instanceof LivingEntity living) {
            return living.isAlive()
                    && (owner.equals(entity.getUUID()) || TimeImmunities.sharesAcceleration(entity));
        }
        return !TimeAccelerationRates.keepsOwnTime(entity);
    }

    static void remove(MinecraftServer server, TimeAccelerationState state) {
        if (state.flowField != null) {
            TimeFlowFields.remove(server, state.flowField);
            state.flowField = null;
        }
        state.thinkingActive = false;
    }
}
