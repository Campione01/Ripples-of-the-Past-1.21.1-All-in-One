package rotp.addons.scarymonsters.client;

import java.util.function.Consumer;

import com.mojang.blaze3d.systems.RenderSystem;

import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;

/**
 * The Gold Experience picker's search in the Hamon window, for Scary's panels: vanilla's text field drawn whole, the
 * borderless field inside it, and 1.16's clear cross at its end once something is typed. The screen adds
 * {@link #field} as its widget and draws the rest before its widgets.
 */
final class DinosaurSearch {
    static final String SEARCH = "scary_monsters.search";
    static final int HEIGHT = DinosaurPanelLayout.CONTROL;
    /** The core's 1.16 lifeform window art, for the clear cross as Gold Experience's picker draws it. */
    private static final ResourceLocation LIFEFORM_CHOOSE = ResourceLocation.fromNamespaceAndPath("jojo_ripples",
            "textures/gui/lifeform_choose.png");
    private static final ResourceLocation TEXT_FIELD = ResourceLocation.withDefaultNamespace("widget/text_field");
    private static final ResourceLocation TEXT_FIELD_FOCUSED = ResourceLocation.withDefaultNamespace("widget/text_field_highlighted");

    final EditBox field;
    private final int x;
    private final int y;
    private final int width;

    DinosaurSearch(Font font, int x, int y, int width, String value, Consumer<String> searched) {
        this.x = x;
        this.y = y;
        this.width = width;
        field = new EditBox(font, x + 4, y + 6, width - 18, 12, Component.translatable(SEARCH)) {
            @Override
            protected boolean clicked(double mouseX, double mouseY) {
                return over(mouseX, mouseY);
            }

            @Override
            public boolean isMouseOver(double mouseX, double mouseY) {
                return clicked(mouseX, mouseY);
            }
        };
        field.setBordered(false);
        field.setMaxLength(80);
        field.setHint(Component.translatable(SEARCH).withStyle(ChatFormatting.DARK_GRAY));
        field.setValue(value);
        field.setResponder(searched);
    }

    boolean typing() {
        return field.visible && field.isFocused();
    }

    void render(GuiGraphics graphics, int mouseX, int mouseY) {
        if (!field.visible) return;
        graphics.blitSprite(field.isFocused() ? TEXT_FIELD_FOCUSED : TEXT_FIELD, x, y, width, HEIGHT);
        if (!field.getValue().isEmpty()) {
            RenderSystem.enableBlend();
            graphics.blit(LIFEFORM_CHOOSE, clearX(), y + 6, 40, overClear(mouseX, mouseY) ? 120 : 112, 8, 7, 128, 128);
            RenderSystem.disableBlend();
        }
    }

    private int clearX() {
        return x + width - 12;
    }

    boolean overClear(double mouseX, double mouseY) {
        return field.visible && !field.getValue().isEmpty() && mouseX >= clearX() && mouseX < clearX() + 8
                && mouseY >= y + 6 && mouseY < y + 13;
    }

    boolean over(double mouseX, double mouseY) {
        return field.visible && mouseX >= x && mouseX < x + width && mouseY >= y && mouseY < y + HEIGHT;
    }

    /** A left click on the cross empties the field. */
    boolean clicked(double mouseX, double mouseY, int button) {
        if (button != 0 || !overClear(mouseX, mouseY)) return false;
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F));
        field.setValue("");
        return true;
    }
}
