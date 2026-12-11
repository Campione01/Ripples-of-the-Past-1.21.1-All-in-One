package rotp.addons.tusk.client.execution;

import javax.annotation.Nullable;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import rotp.addons.tusk.entity.TuskEntity;
import rotp.addons.tusk.util.ExecutionCombatMotion;
import rotp.core.powersystem.entityaction.EntityActionInstance;

/** The combat execution's victim on the client: the task target the core syncs with the Stand's action. */
public final class ExecutionTargets {
    private ExecutionTargets() {}

    @Nullable
    public static LivingEntity victim(TuskEntity stand) {
        EntityActionInstance action = stand.getCurStandAction();
        Entity target = action != null ? action.getTaskTarget(stand.level()).getEntity() : null;
        return target instanceof LivingEntity living ? living : null;
    }

    public static Vec3 strikeDirection(TuskEntity stand, float partial) {
        return ExecutionCombatMotion.strikeDirection(
                Vec3.directionFromRotation(0.0F, stand.getExecutionFacingForCombat(partial)));
    }
}
