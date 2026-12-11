package com.github.tartaricacid.touhoulittlemaid.api;

import com.github.tartaricacid.touhoulittlemaid.entity.task.TaskManager;

/** Compile-time stand-in for Touhou Little Maid 1.5.3: only the members RotP Maid in Heaven uses; not packaged. */
public interface ILittleMaid {
    default void addMaidTask(TaskManager manager) {
    }
}
