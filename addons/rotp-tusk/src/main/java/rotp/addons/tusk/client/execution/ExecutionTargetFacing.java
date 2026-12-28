package rotp.addons.tusk.client.execution;

import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Set;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import rotp.addons.tusk.TuskAddon;
import rotp.addons.tusk.client.TuskSceneIndex;
import rotp.addons.tusk.entity.TuskEntity;
import rotp.addons.tusk.util.ExecutionCombatMotion;
import rotp.addons.tusk.util.ExecutionCombatTiming;
import rotp.core.subsystems.timestop.TimeStopState;

/**
 * 0.8.0 ExecutionTargetFacing: the client keeps the combat execution's victim turned to the drill (the server does
 * the same each tick), until the head is out; it is held, so it does not spin under Infinite Spin either.
 */
@EventBusSubscriber(modid = TuskAddon.MOD_ID, value = Dist.CLIENT)
public final class ExecutionTargetFacing {
    private static final Set<LivingEntity> TARGETS = Collections.newSetFromMap(new IdentityHashMap<>());
    @Nullable private static Level level;

    private ExecutionTargetFacing() {}

    public static boolean active(LivingEntity victim) {
        return victim.level() == level && TARGETS.contains(victim);
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        TARGETS.clear();
        level = mc.level;
        if (mc.level == null || mc.isPaused()) {
            return;
        }
        for (TuskEntity stand : TuskSceneIndex.stands()) {
            if (!TuskSceneIndex.live(stand) || !stand.isExecutionCombat()) {
                continue;
            }
            int stage = stand.getExecutionCombatStage();
            float age = stand.getNailAnimationTicks(0.0F);
            if (stage >= ExecutionCombatTiming.RETURN || stage == ExecutionCombatTiming.HEAD
                    && age >= ExecutionCombatTiming.headLaunchTick(stand.isBreachExecution()) + 8) {
                continue;
            }
            LivingEntity victim = ExecutionTargets.victim(stand);
            if (victim == null || !victim.isAlive()) {
                continue;
            }
            TARGETS.add(victim);
            if (TimeStopState.shouldFreezeClientEntity(victim)) {
                continue;
            }
            Vec3 forward = Vec3.directionFromRotation(0.0F, stand.getExecutionFacingForCombat(1.0F));
            Vec3 point = ExecutionCombatMotion.strikingEye(ExecutionCombatMotion.belly(victim), forward);
            Vec3 aim = point.subtract(victim.getEyePosition());
            if (aim.multiply(1.0, 0.0, 1.0).lengthSqr() < 0.001) {
                continue;
            }
            float yaw = (float) Math.toDegrees(Mth.atan2(-aim.x, aim.z));
            float pitch = (float) Math.toDegrees(Mth.atan2(-aim.y, aim.horizontalDistance()));
            victim.setYRot(yaw);
            victim.setXRot(pitch);
            victim.yBodyRot = yaw;
            victim.yHeadRot = yaw;
        }
    }
}
