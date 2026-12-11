package rotp.addons.tusk.client.execution;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.Entity;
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
import rotp.addons.tusk.util.ExitRingSchedule;
import rotp.addons.tusk.util.TuskParticleEmitter;

/**
 * The drill's exit rings, one per tick of the drill (as TuskExecutionCombat sent them from the server before), made
 * here from the Stand's synced stage, ticks and heading so each ring is known to be its Stand's: in stopped time the
 * rings of a Stand that may move keep expanding with it. ExitRingSchedule decides which ticks are due.
 */
@EventBusSubscriber(modid = TuskAddon.MOD_ID, value = Dist.CLIENT)
public final class ExecutionExitRings {
    // per Stand id in the current level: the stage and drill tick it was last seen at
    private static final Map<Integer, int[]> LAST = new HashMap<>();
    private static final Set<Integer> SEEN = new HashSet<>();
    @Nullable private static ClientLevel level;

    private ExecutionExitRings() {}

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != level) {
            LAST.clear();
            level = mc.level;
        }
        if (mc.level == null || mc.isPaused()) {
            return;
        }
        SEEN.clear();
        for (TuskEntity stand : TuskSceneIndex.stands()) {
            if (!TuskSceneIndex.live(stand) || !stand.isExecutionCombat()) {
                continue;
            }
            int stage = stand.getExecutionCombatStage();
            int age = stand.getNailTicks();
            SEEN.add(stand.getId());
            int[] last = LAST.get(stand.getId());
            int from = last == null ? ExitRingSchedule.firstDue(false, 0, 0, stage, age)
                    : ExitRingSchedule.firstDue(true, last[0], last[1], stage, age);
            for (int tick = from; tick <= age; tick++) {
                if (ExecutionCombatTiming.exitRingDue(stage, tick)) {
                    ring(mc, stand, tick);
                }
            }
            if (last == null) {
                LAST.put(stand.getId(), new int[] {stage, age});
            } else {
                last[0] = stage;
                last[1] = age;
            }
        }
        LAST.keySet().retainAll(SEEN);
    }

    private static void ring(Minecraft mc, TuskEntity stand, int age) {
        Vec3 drill = ExecutionTargets.strikeDirection(stand, 1.0F);
        Vec3 at = ExecutionCombatMotion.ringOrigin(stand.getEyePosition(), drill, age);
        Entity previous = TuskParticleEmitter.begin(stand);
        try {
            mc.level.addParticle(TuskAddon.EXECUTION_EXIT_RING.get(), at.x, at.y, at.z, -drill.x, -drill.y, -drill.z);
        } finally {
            TuskParticleEmitter.end(previous);
        }
    }
}
