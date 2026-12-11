package rotp.addons.maidinheaven.compat.tlm;

import java.util.ArrayList;
import java.util.List;

import com.github.tartaricacid.touhoulittlemaid.api.ILittleMaid;
import com.github.tartaricacid.touhoulittlemaid.entity.task.TaskManager;

/** Loaded from the guarded task-registration hook instead of TLM's eager annotation scanner. */
public final class MihLittleMaidExtension implements ILittleMaid {
    private MihLittleMaidExtension() {}

    public static List<?> appendTo(List<?> extensions) {
        List<Object> copy = new ArrayList<>(extensions);
        copy.add(new MihLittleMaidExtension());
        return copy;
    }

    @Override
    public void addMaidTask(TaskManager manager) {
        manager.add(MihTask.INSTANCE);
    }
}
