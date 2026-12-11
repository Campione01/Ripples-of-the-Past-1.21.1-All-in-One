package com.github.tartaricacid.touhoulittlemaid.entity.task;

import java.util.Optional;

import com.github.tartaricacid.touhoulittlemaid.api.task.IMaidTask;

import net.minecraft.resources.ResourceLocation;

/** Compile-time stand-in for Touhou Little Maid 1.5.3: only the members RotP Maid in Heaven uses; not packaged. */
public final class TaskManager {
    private TaskManager() {
    }

    public static Optional<IMaidTask> findTask(ResourceLocation uid) {
        throw new UnsupportedOperationException();
    }

    public static IMaidTask getIdleTask() {
        throw new UnsupportedOperationException();
    }

    public void add(IMaidTask task) {
        throw new UnsupportedOperationException();
    }
}
