package rotp.addons.d4c.client;

import com.mojang.blaze3d.platform.InputConstants;

import rotp.addons.d4c.D4CAddon;
import rotp.addons.d4c.network.SelectMinionAiModePayload;
import rotp.core.client.ui.hamonkit.HamonTheme;
import rotp.core.client.ui.hamonkit.HamonThemes;
import rotp.core.client.ui.hamonkit.HamonWindow;
import rotp.core.config.client.screen.PaperKit;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * 1.16 minion AI selector (015 com/mrlang/rotp_d4c/ad/ad/ab.java), opened by minion_ai_control, in the Hamon window: a
 * row per minion mode, its item in a slot (D4C's head for the Stand attack) and its name, the description on hover; a
 * click sends the mode to the server and closes the screen.
 */
public final class MinionAiSelectorScreen extends Screen {
    private HamonTheme theme = HamonThemes.neutral();
    private D4CSlotList list = MinionAiSelectorLayout.rows(0, 0);
    private ItemStack[] icons = new ItemStack[0];
    private int cursor = -1;
    private boolean keysMoved;
    private int lastMouseX = Integer.MIN_VALUE;
    private int lastMouseY = Integer.MIN_VALUE;

    public MinionAiSelectorScreen() {
        super(Component.translatable(MinionAiSelectorLayout.TITLE_KEY));
    }

    // ab.java:30: the Colt, a diamond sword, an orange bed, iron boots, a barrier (drawn as D4C's icon), an enchanted book
    private static ItemStack[] icons() {
        return new ItemStack[] {
                new ItemStack(D4CAddon.COLT_CUSTOM.get()),
                new ItemStack(Items.DIAMOND_SWORD),
                new ItemStack(Items.ORANGE_BED),
                new ItemStack(Items.IRON_BOOTS),
                new ItemStack(Items.BARRIER),
                new ItemStack(Items.ENCHANTED_BOOK)};
    }

    @Override
    protected void init() {
        theme = HamonThemes.current();
        list = MinionAiSelectorLayout.rows(width, height);
        icons = icons();
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        if (mouseX != lastMouseX || mouseY != lastMouseY) {
            lastMouseX = mouseX;
            lastMouseY = mouseY;
            keysMoved = false;
            int hovered = list.rowAt(mouseX, mouseY, 0);
            if (hovered >= 0) {
                cursor = hovered;
            }
        }
        super.render(graphics, mouseX, mouseY, partialTick);
        int mode = keysMoved ? cursor : list.rowAt(mouseX, mouseY, 0);
        if (mode >= 0 && mode < MinionAiSelectorLayout.BUTTONS && MinionAiSelectorLayout.hasDescription(mode)) {
            // the row shows the mode's name; its description on hover (ab.java:131-140)
            int x = keysMoved ? list.left() + D4CSlotList.NAME_X : mouseX;
            int y = keysMoved ? list.rowY(mode, 0) + D4CSlotList.SLOT : mouseY;
            graphics.renderTooltip(font, font.split(
                    Component.translatable(MinionAiSelectorLayout.DESC_KEYS[mode]), 200), x, y);
        }
    }

    // the world behind the window as every Hamon window draws it: vanilla's background, blurred as the player set it
    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.renderBackground(graphics, mouseX, mouseY, partialTick);
        HamonWindow.inside(graphics, theme, list.inside());
        int left = list.left();
        int nameRoom = list.nameRight() - left - D4CSlotList.NAME_X;
        for (int mode = 0; mode < MinionAiSelectorLayout.BUTTONS; mode++) {
            int y = list.rowY(mode, 0);
            HamonWindow.slot(graphics, theme, left, y, HamonWindow.Slot.OPEN);
            if (mode == cursor) {
                HamonWindow.slotHover(graphics, theme, left, y);
            }
            int x = left + D4CSlotList.ICON_INSET;
            int iconY = y + D4CSlotList.ICON_INSET;
            if (mode == MinionAiSelectorLayout.STAND_ICON_BUTTON) {
                D4CStandHead.render(graphics, x, iconY);
            }
            else if (mode < icons.length) {
                graphics.renderItem(icons[mode], x, iconY);
            }
            String name = PaperKit.oneLine(font,
                    Component.translatable(MinionAiSelectorLayout.MODE_KEYS[mode]).getString(), nameRoom);
            HamonWindow.text(graphics, font, theme, Component.literal(name), left + D4CSlotList.NAME_X,
                    y + D4CSlotList.NAME_Y, mode == cursor ? theme.heading : theme.text);
        }
        HamonWindow.frame(graphics, theme, list.window());
        // the frame's title in 1.16's grey: the donor's bold gold codes would not read on it
        HamonWindow.title(graphics, font, Component.literal(ChatFormatting.stripFormatting(title.getString())),
                list.window());
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        int mode = list.rowAt(mouseX, mouseY, 0);
        if (mode >= 0 && button == InputConstants.MOUSE_BUTTON_LEFT) {
            cursor = mode;
            playClick();
            select(mode);
            return true;
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (keyCode == InputConstants.KEY_UP || keyCode == InputConstants.KEY_DOWN) {
            cursor = cursor < 0 ? 0 : list.step(cursor, keyCode == InputConstants.KEY_DOWN);
            keysMoved = true;
            return true;
        }
        if ((keyCode == InputConstants.KEY_RETURN || keyCode == InputConstants.KEY_NUMPADENTER) && cursor >= 0) {
            playClick();
            select(cursor);
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    private void playClick() {
        if (minecraft != null) {
            minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F));
        }
    }

    private void select(int mode) {
        PacketDistributor.sendToServer(new SelectMinionAiModePayload(mode));
        onClose();
    }
}
