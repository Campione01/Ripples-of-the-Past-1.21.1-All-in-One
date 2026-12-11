package rotp.addons.maidinheaven.compat.tlm.client;

import rotp.addons.maidinheaven.MaidInHeavenAddon;
import rotp.core.init.ModItems;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

/**
 * Her disc backpack as one more of TLM's top tabs: the sixth place of TLM's tab strip (main, task, config use the first
 * three), a Stand disc for its icon, raised like TLM's own tab while the backpack page is in sight.
 */
public final class MihDiscTab extends Button {
    /** From TLM's screen origin: TLM's tabs stand at 94, 119 and 144, 25 apart, on a strip with six places. */
    public static final int X = 219;
    public static final int Y = 5;
    private static final String KEY = MaidInHeavenAddon.MOD_ID + ".button.backpack";

    private final ItemStack icon = new ItemStack(ModItems.STAND_DISC.get());
    private final boolean raised;

    public MihDiscTab(int leftPos, int topPos, boolean raised, OnPress onPress) {
        super(leftPos + X, topPos + Y, MihUi.TAB_WIDTH, MihUi.TAB_HEIGHT, Component.translatable(KEY), onPress,
                DEFAULT_NARRATION);
        this.raised = raised;
        this.active = !raised;
        setTooltip(Tooltip.create(tooltip()));
    }

    static Component tooltip() {
        return Component.translatable(KEY).append("\n").append(Component.translatable(KEY + ".tooltip"));
    }

    @Override
    protected void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        if (raised) {
            MihUi.sprite(graphics, MihUi.TAB_RAISED, getX(), getY(), MihUi.TAB_WIDTH, MihUi.TAB_HEIGHT);
        }
        graphics.renderItem(icon, getX() + 4, getY() + 6);
    }
}
