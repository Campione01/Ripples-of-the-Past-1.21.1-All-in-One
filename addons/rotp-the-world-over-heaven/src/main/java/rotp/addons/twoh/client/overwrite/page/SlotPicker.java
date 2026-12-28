package rotp.addons.twoh.client.overwrite.page;

import java.util.List;

import javax.annotation.Nullable;

import rotp.addons.twoh.client.overwrite.OwCodes.TargetKind;
import rotp.addons.twoh.client.overwrite.OwFeedback;
import rotp.addons.twoh.client.overwrite.OwModel.Defs;
import rotp.addons.twoh.client.overwrite.OwModel.Preset;
import rotp.addons.twoh.client.overwrite.OwState;
import rotp.addons.twoh.client.overwrite.QuickSlots;
import rotp.addons.twoh.client.overwrite.WriteReceipts;
import rotp.addons.twoh.net.OverwriteWire;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;

import static rotp.addons.twoh.client.overwrite.page.PageDraw.INK;

/** The quick slots to pin to, one row over a detail's buttons, and why the last pin was refused; every detail shares it. */
final class SlotPicker {
    static final int SLOTS = OverwriteWire.PRESET_SLOTS;
    /** The line for what the slot under the pointer holds, the slots and the gap to the buttons. */
    static final int HEIGHT = 32;
    private static final int HELD_H = 11;
    private static final int SLOT_H = 18;
    private static final int GAP = 2;

    /** The last pin: its operation, -1 for a world rule, and when he pressed, in client game time. */
    private record Pin(int opIndex, long at) {}

    @Nullable
    private Pin pin;

    /** The place of slot {@code i} when the picker stands at x, y: x, y, width, height. */
    static int[] slot(int i, int x, int y, int w) {
        int width = Math.clamp((w - GAP * (SLOTS - 1)) / SLOTS, 14, 20);
        return new int[] {x + i * (width + GAP), y + HELD_H, width, SLOT_H};
    }

    /** Each slot shows the icon of what it holds, an empty one its number; the pointer names what would be replaced. */
    static void draw(GuiGraphics g, List<Preset> slots, int x, int y, int w, int mouseX, int mouseY) {
        Defs defs = OwState.defs();
        for (int i = 0; i < SLOTS; i++) {
            int[] at = slot(i, x, y, w);
            boolean over = mouseX >= at[0] && mouseY >= at[1] && mouseX < at[0] + at[2] && mouseY < at[1] + at[3];
            Preset held = QuickSlots.at(slots, i);
            ResourceLocation icon = QuickSlots.icon(held, defs);
            PageDraw.filter(g, icon != null ? Component.empty() : Component.literal(Integer.toString(i + 1)), at[0],
                    at[1], at[2], at[3], false, over);
            if (icon == null) {
                continue;
            }
            int size = Math.min(16, at[2] - 2);
            g.blitSprite(icon, at[0] + (at[2] - size) / 2, at[1] + (at[3] - size) / 2, size, size);
            if (over) {
                MutableComponent name = Component.literal(i + 1 + " · ").append(QuickSlots.name(held, defs));
                Component choice = defs.op(held.opIndex()).map(op -> QuickSlots.choice(op, held)).orElse(null);
                PageDraw.fitText(g, choice != null ? name.append(" · ").append(choice) : name, x, y, w, INK);
            }
        }
    }

    /** He pinned this operation, or a world rule (-1). The slot shows what it holds, so only a refusal is told. */
    void pinned(int opIndex) {
        pin = new Pin(opIndex, OwState.now());
    }

    void forget() {
        pin = null;
    }

    /** Why his last pin was refused; null when it was not. */
    @Nullable
    Component refusal() {
        // a pin names no target
        WriteReceipts.Line line = pin == null ? null
                : WriteReceipts.lineFor(OwState.receiptsSince(pin.at()), TargetKind.NONE, -1, pin.opIndex());
        return line == null ? null : OwFeedback.line(List.of(line.result()));
    }

    /** The height of {@link #answer}. */
    int answerHeight(int w) {
        Component line = refusal();
        return line == null ? 0 : PageDraw.bandHeight(line, w);
    }

    /** Why his last pin was refused, as a band; returns its height, 0 when it was not. */
    int answer(GuiGraphics g, int x, int y, int w) {
        Component line = refusal();
        return line == null ? 0 : PageDraw.answer(g, line, false, x, y, w);
    }
}
