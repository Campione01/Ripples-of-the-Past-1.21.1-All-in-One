package rotp.addons.maidinheaven.compat.tlm.client;

import com.github.tartaricacid.touhoulittlemaid.api.task.IMaidTask;
import com.github.tartaricacid.touhoulittlemaid.client.gui.entity.maid.AbstractMaidContainerGui;
import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;

import rotp.addons.maidinheaven.compat.tlm.MihTask;
import rotp.addons.maidinheaven.compat.tlm.hooks.TlmHooks;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

/**
 * The job's name in the task switch of TLM's maid screens. TLM draws only the first 42 px of it, which cuts
 * "Maid in Heaven" (a pun, never translated) to "Maid in"; for this job the whole name scrolls back and forth in the
 * switch's room as vanilla's long button labels do, at TLM's place and colour. Any other job, or a name that fits, is
 * left to TLM. If a member it calls is gone after all, the branch stands aside for good after its one WARN line.
 */
public final class MihTaskName {
    // TLM's layout of the task switch (AbstractMaidContainerGui.drawCurrentTaskText and its 71 x 21 button at 4, 159)
    private static final int TLM_ROOM = 42;
    private static final int ICON_X = 6;
    private static final int ICON_Y = 161;
    private static final int TEXT_X = 28;
    private static final int TEXT_RIGHT = 72;
    private static final int TEXT_TOP = 161;
    private static final int TEXT_BOTTOM = 176;
    private static final int TLM_TEXT = 0xFF333333;
    private static boolean unavailable;

    private MihTaskName() {}

    /** True when it drew the switch's icon and name (TLM then draws neither). */
    public static boolean draw(AbstractMaidContainerGui<?> screen, GuiGraphics graphics) {
        if (unavailable) {
            return false;
        }
        try {
            EntityMaid maid = screen.getMaid();
            IMaidTask task = maid != null ? maid.getTask() : null;
            if (task == null || !MihTask.UID.equals(task.getUid())) {
                return false;
            }
            Font font = Minecraft.getInstance().font;
            Component name = task.getName();
            if (font.width(name) <= TLM_ROOM) {
                return false;
            }
            int left = screen.getGuiLeft();
            int top = screen.getGuiTop();
            graphics.renderItem(task.getIcon(), left + ICON_X, top + ICON_Y);
            MihUi.line(graphics, font, name, left + TEXT_X, top + TEXT_TOP, left + TEXT_RIGHT, top + TEXT_BOTTOM,
                    TLM_TEXT, false, false);
            return true;
        }
        catch (LinkageError gone) {
            unavailable = true;
            TlmHooks.unavailable(TlmHooks.TASK_NAME, TlmHooks.MAID_SCREEN, TlmHooks.TASK_NAME_SELECTOR, gone);
            return false;
        }
    }
}
