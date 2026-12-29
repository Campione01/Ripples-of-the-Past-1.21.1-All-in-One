package rotp.addons.maidinheaven.compat.tlm.client;

import java.util.List;

import com.github.tartaricacid.touhoulittlemaid.api.task.IMaidTask;
import com.github.tartaricacid.touhoulittlemaid.client.gui.entity.maid.AbstractMaidContainerGui;
import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;

import rotp.addons.maidinheaven.compat.tlm.MihTask;
import rotp.addons.maidinheaven.compat.tlm.hooks.TlmHooks;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

/**
 * The job's name in TLM's maid screens, whole. "Maid in Heaven" (a pun, never translated) is longer than TLM's rooms for
 * a name: of the task switch TLM draws the first line it splits at 42 px, "Maid in", and in the list of jobs it lets the
 * name run over the row's edge. For this job the name is drawn in the smaller letters TLM takes for its own tight
 * labels (the unicode font's stay as large as they are), on two lines in the switch and on one in the list, at TLM's
 * place and colour. Any other job, or a name that fits, is left to TLM. If a member the switch calls is gone after all, it stands aside for good after its one WARN line.
 */
public final class MihTaskName {
    // TLM's layout of the task switch (AbstractMaidContainerGui.drawCurrentTaskText and its 71 x 21 button at 4, 159)
    private static final int TLM_ROOM = 42;
    private static final int ICON_X = 6;
    private static final int ICON_Y = 161;
    private static final int TEXT_X = 28;
    private static final int TEXT_ROOM = 44;
    private static final int FIRST_LINE_Y = 162;
    private static final int LINE_STEP = 8;
    private static final int LINES = 2;
    private static final int TLM_TEXT = 0xFF333333;
    // from the name's place in a row of the list to 3 px before its edge (TaskButton: 83 px wide, the name at 23)
    private static final int ROW_ROOM = 57;
    /** TLM's own size for tight labels (MaidAIChatConfigButton). */
    private static final float SMALL = 0.75F;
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
            // The unicode font's thin letters fit as they are and would lose strokes.
            boolean thin = Minecraft.getInstance().isEnforceUnicode();
            float size = thin ? 1.0F : SMALL;
            int first = top + (thin ? FIRST_LINE_Y - 1 : FIRST_LINE_Y);
            List<FormattedCharSequence> lines = font.split(name, (int) (TEXT_ROOM / size));
            for (int i = 0; i < Math.min(LINES, lines.size()); i++) {
                line(graphics, font, lines.get(i), left + TEXT_X, first + i * LINE_STEP, TEXT_ROOM, size, TLM_TEXT);
            }
            return true;
        }
        catch (LinkageError gone) {
            unavailable = true;
            TlmHooks.unavailable(TlmHooks.TASK_NAME, TlmHooks.MAID_SCREEN, TlmHooks.TASK_NAME_SELECTOR, gone);
            return false;
        }
    }

    /** True when it drew the name of this row of TLM's list of jobs, at the place TLM gave it (TLM then does not). */
    public static boolean drawInRow(IMaidTask task, GuiGraphics graphics, Font font, Component name, int x, int y,
            int colour) {
        if (!MihTask.UID.equals(task.getUid()) || font.width(name) <= ROW_ROOM) {
            return false;
        }
        line(graphics, font, name.getVisualOrderText(), x, y + 1, ROW_ROOM, SMALL, colour);
        return true;
    }

    // a font of a resource pack may be wider than the game's: then smaller still, never past the room
    private static void line(GuiGraphics graphics, Font font, FormattedCharSequence line, int x, int y, int room,
            float size, int colour) {
        float scale = Math.min(size, (float) room / Math.max(1, font.width(line)));
        graphics.pose().pushPose();
        graphics.pose().translate(x, y, 0.0F);
        graphics.pose().scale(scale, scale, 1.0F);
        graphics.drawString(font, line, 0, 0, colour, false);
        graphics.pose().popPose();
    }
}
