package rotp.addons.maidinheaven.compat.tlm;

import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import com.github.tartaricacid.touhoulittlemaid.entity.task.TaskManager;
import com.google.common.collect.ImmutableMap;

import rotp.addons.maidinheaven.ops.MihMaids;
import rotp.addons.maidinheaven.ops.MihScheduler;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.ai.behavior.Behavior;

/**
 * The job's only behaviour: every 100 ticks of her brain, if her Stand left the job's family, she goes back to the idle
 * job after the tick (setTask rebuilds her brain, so never inside it).
 */
public final class MihJobGuard extends Behavior<EntityMaid> {
    public static final int PERIOD = 100;

    public MihJobGuard() {
        super(ImmutableMap.of());
    }

    @Override
    protected boolean checkExtraStartConditions(ServerLevel level, EntityMaid maid) {
        return maid.tickCount % PERIOD == 0 && !MihMaids.hasJobStand(maid);
    }

    @Override
    protected void start(ServerLevel level, EntityMaid maid, long gameTime) {
        MihScheduler.later(0, () -> {
            if (maid.isAlive() && MihTask.isMihJob(maid) && !MihMaids.hasJobStand(maid)) {
                maid.setTask(TaskManager.getIdleTask());
            }
        });
    }
}
