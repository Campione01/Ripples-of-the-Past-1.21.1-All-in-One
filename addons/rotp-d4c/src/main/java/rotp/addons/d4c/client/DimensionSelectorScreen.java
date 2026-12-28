package rotp.addons.d4c.client;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import javax.annotation.Nullable;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.systems.RenderSystem;

import rotp.addons.d4c.network.OpenDimensionSelectorPayload;
import rotp.addons.d4c.network.SelectDimensionPayload;
import rotp.addons.d4c.travel.D4CDimensionRules;
import rotp.addons.d4c.travel.D4CDimensionTargets;
import rotp.addons.d4c.travel.D4CParallelLevels;
import rotp.core.client.ui.hamonkit.HamonLayout;
import rotp.core.client.ui.hamonkit.HamonTheme;
import rotp.core.client.ui.hamonkit.HamonThemes;
import rotp.core.client.ui.hamonkit.HamonWindow;
import rotp.core.client.ui.utils.ScrollGrip;
import rotp.core.client.ui.utils.SearchQuery;
import rotp.core.config.client.screen.PaperKit;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * The dimension list in the Hamon window: the one in force on top, then a row per dimension, its slot gold when it is
 * the one in force; one click chooses. A row shows the dimension's name alone, never its id; on hover a tooltip names
 * the mod it comes from. A list longer than the window scrolls with the core's bar; the search under it finds a
 * dimension by its name or id, and with {@code mod:} by its mod, as the Gold Experience window's search does.
 */
public final class DimensionSelectorScreen extends Screen {
    private static final ResourceLocation TEXT_FIELD = ResourceLocation.withDefaultNamespace("widget/text_field");
    private static final ResourceLocation TEXT_FIELD_FOCUSED =
            ResourceLocation.withDefaultNamespace("widget/text_field_highlighted");
    // 1.16's clear cross, as the Gold Experience window's search has it
    private static final ResourceLocation CLEAR = ResourceLocation.fromNamespaceAndPath("jojo_ripples",
            "textures/gui/lifeform_choose.png");
    // vanilla's own search hint: D4C's lang files are pinned byte for byte by its resource closure
    private static final String SEARCH_KEY = "gui.recipebook.search_hint";

    private final UUID sessionId;
    private final long expiryGameTick;
    private final List<ResourceLocation> targets;
    private final ResourceLocation selected;
    private final Map<ResourceLocation, ItemStack> icons = new HashMap<>();
    private final Map<ResourceLocation, String> names = new HashMap<>();
    /** The targets the search keeps; the rows. */
    private List<ResourceLocation> shown;
    @Nullable
    private EditBox searchBox;
    private HamonTheme theme = HamonThemes.neutral();
    private D4CSlotList list = D4CSlotList.withSearch(0, 0, D4CSlotList.BELOW_TEXT, 0);
    private double scroll;
    private int cursor = -1;
    private boolean keysMoved;
    private int lastMouseX = Integer.MIN_VALUE;
    private int lastMouseY = Integer.MIN_VALUE;
    private final ScrollGrip grip = new ScrollGrip(new ScrollGrip.Target() {
        @Override
        public double amount() {
            return scroll;
        }

        @Override
        public double max() {
            return list.maxScroll();
        }

        @Override
        public double viewport() {
            return list.viewport();
        }

        @Override
        public void scrollTo(double amount) {
            scroll = Mth.clamp(amount, 0, list.maxScroll());
        }
    }, HamonLayout.MIN_THUMB);

    public DimensionSelectorScreen(
            OpenDimensionSelectorPayload payload) {
        super(Component.translatable(
                "rotp_d4c.screen.dimension_selector"));
        sessionId = payload.sessionId();
        expiryGameTick = payload.expiryGameTick();
        targets = payload.targets();
        selected = payload.selected();
        shown = targets;
    }

    @Override
    protected void init() {
        theme = HamonThemes.current();
        icons.clear();
        names.clear();
        for (ResourceLocation target : targets) {
            icons.put(target, new ItemStack(
                    D4CDimensionTargets.OVERWORLD.equals(target) ? Items.GRASS_BLOCK
                            : D4CDimensionTargets.NETHER.equals(target) ? Items.NETHERRACK
                            : D4CDimensionTargets.END.equals(target) ? Items.END_STONE
                            : Items.MAP));
            names.put(target, D4CDimensionTargets.label(target).getString());
        }
        list = D4CSlotList.withSearch(width, height, D4CSlotList.BELOW_TEXT, shown.size());
        // the field itself, without its border, inside vanilla's text field drawn whole; its text kept on a resize
        // (restored after the limit: copying the old box would cut it to the default 32 characters)
        String typed = searchBox != null ? searchBox.getValue() : "";
        searchBox = new EditBox(font, list.fieldX() + 4, list.fieldY() + 6, list.fieldWidth() - 18, 12,
                Component.translatable(SEARCH_KEY));
        searchBox.setBordered(false);
        searchBox.setMaxLength(80);
        searchBox.setValue(typed);
        searchBox.setHint(Component.translatable(SEARCH_KEY).withStyle(ChatFormatting.DARK_GRAY));
        searchBox.setResponder(value -> refresh());
        addRenderableWidget(searchBox);
        refresh();
    }

    private void refresh() {
        // The cursor stays on its dimension, not on an index the new filter gives to another one.
        ResourceLocation pointed = shown != null && cursor >= 0 && cursor < shown.size() ? shown.get(cursor) : null;
        shown = D4CDimensionSearch.kept(targets, SearchQuery.parse(searchBox != null ? searchBox.getValue() : ""),
                target -> names.getOrDefault(target, target.toString()), SearchQuery::modName);
        list = D4CSlotList.withSearch(width, height, D4CSlotList.BELOW_TEXT, shown.size());
        scroll = Mth.clamp(scroll, 0, list.maxScroll());
        cursor = pointed == null ? -1 : shown.indexOf(pointed);
        if (cursor >= shown.size()) {
            cursor = -1;
        }
    }

    @Override
    public void tick() {
        super.tick();
        if (minecraft != null
                && minecraft.level != null
                && minecraft.level.getGameTime() > expiryGameTick) {
            onClose();
        }
    }

    @Override
    public void render(
            GuiGraphics graphics,
            int mouseX,
            int mouseY,
            float partialTick) {
        if (mouseX != lastMouseX || mouseY != lastMouseY) {
            lastMouseX = mouseX;
            lastMouseY = mouseY;
            keysMoved = false;
            int hovered = list.rowAt(mouseX, mouseY, scroll);
            if (hovered >= 0) {
                cursor = hovered;
            }
        }
        super.render(graphics, mouseX, mouseY, partialTick);
        int row = keysMoved ? cursor : list.rowAt(mouseX, mouseY, scroll);
        if (row >= 0 && row < shown.size() && !grip.held()) {
            // the name alone on the row; the mod it comes from on hover, never the id
            Component mod = Component.literal(SearchQuery.modName(
                    D4CDimensionRules.sourceNamespace(shown.get(row).toString())))
                    .withStyle(ChatFormatting.BLUE, ChatFormatting.ITALIC);
            int x = keysMoved ? list.left() + D4CSlotList.NAME_X : mouseX;
            int y = keysMoved ? list.rowY(row, scroll) + D4CSlotList.SLOT : mouseY;
            graphics.renderTooltip(font, mod, x, y);
        }
    }

    /** The world behind the window as every Hamon window draws it: vanilla's background, blurred as the player set it. */
    @Override
    public void renderBackground(
            GuiGraphics graphics,
            int mouseX,
            int mouseY,
            float partialTick) {
        super.renderBackground(graphics, mouseX, mouseY, partialTick);
        HamonWindow.inside(graphics, theme, list.inside());
        renderCurrent(graphics);
        renderRows(graphics);
        renderSearchField(graphics, mouseX, mouseY);
        HamonWindow.frame(graphics, theme, list.window());
        HamonWindow.title(graphics, font, title, list.window());
    }

    private void renderCurrent(GuiGraphics graphics) {
        int room = list.nameRight() - list.left();
        Component line = Component.translatable("rotp_d4c.screen.dimension_selector.current",
                D4CDimensionTargets.label(selected).copy().withColor(theme.heading));
        if (font.width(line) > room) {
            line = Component.literal(PaperKit.oneLine(font, line.getString(), room));
        }
        HamonWindow.text(graphics, font, theme, line, list.left(),
                list.inside().y() + D4CSlotList.TEXT_Y, theme.text);
    }

    private void renderRows(GuiGraphics graphics) {
        int left = list.left();
        int nameRoom = list.nameRight() - left - D4CSlotList.NAME_X;
        graphics.enableScissor(list.inside().x(), list.top(), list.scrollX() - 1, list.bottom());
        for (int row = 0; row < shown.size(); row++) {
            int y = list.rowY(row, scroll);
            if (y + D4CSlotList.SLOT <= list.top() || y >= list.bottom()) {
                continue;
            }
            ResourceLocation target = shown.get(row);
            HamonWindow.slot(graphics, theme, left, y,
                    target.equals(selected) ? HamonWindow.Slot.CHOSEN : HamonWindow.Slot.OPEN);
            int iconX = left + D4CSlotList.ICON_INSET;
            int iconY = y + D4CSlotList.ICON_INSET;
            if (row == cursor) {
                HamonWindow.slotHover(graphics, theme, left, y);
            }
            if (D4CParallelLevels.isParallel(target)) {
                D4CStandHead.render(graphics, iconX, iconY);
            }
            else {
                graphics.renderItem(icons.getOrDefault(target, ItemStack.EMPTY), iconX, iconY);
            }
            String name = PaperKit.oneLine(font, names.getOrDefault(target, target.toString()), nameRoom);
            HamonWindow.text(graphics, font, theme, Component.literal(name), left + D4CSlotList.NAME_X,
                    y + D4CSlotList.NAME_Y, row == cursor ? theme.heading : theme.text);
        }
        graphics.disableScissor();
        grip.bar(list.scrollX(), list.top(), HamonLayout.SCROLL_BAR_WIDTH, list.viewport())
                .area(left, list.top(), list.scrollX() + HamonLayout.SCROLL_BAR_WIDTH, list.bottom());
        grip.renderHamon(graphics, theme);
    }

    // vanilla's text field drawn whole; 1.16's clear cross at its end once there is text
    private void renderSearchField(GuiGraphics graphics, int mouseX, int mouseY) {
        if (searchBox == null) {
            return;
        }
        graphics.blitSprite(searchBox.isFocused() ? TEXT_FIELD_FOCUSED : TEXT_FIELD, list.fieldX(), list.fieldY(),
                list.fieldWidth(), D4CSlotList.CONTROL);
        if (!searchBox.getValue().isEmpty()) {
            RenderSystem.enableBlend();
            graphics.blit(CLEAR, clearX(), list.fieldY() + 6, 40, overClear(mouseX, mouseY) ? 120 : 112, 8, 7, 128, 128);
            RenderSystem.disableBlend();
        }
    }

    private int clearX() {
        return list.fieldX() + list.fieldWidth() - 12;
    }

    private boolean overClear(double mouseX, double mouseY) {
        return searchBox != null && !searchBox.getValue().isEmpty() && mouseX >= clearX() && mouseX < clearX() + 8
                && mouseY >= list.fieldY() + 6 && mouseY < list.fieldY() + 13;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (overClear(mouseX, mouseY) && button == InputConstants.MOUSE_BUTTON_LEFT) {
            playClick();
            searchBox.setValue("");
            return true;
        }
        if (ScrollGrip.clicked(mouseX, mouseY, button, grip)) {
            return true;
        }
        int row = list.rowAt(mouseX, mouseY, scroll);
        if (row >= 0 && row < shown.size() && button == InputConstants.MOUSE_BUTTON_LEFT) {
            cursor = row;
            playClick();
            select(shown.get(row));
            return true;
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (grip.over(mouseX, mouseY)) {
            scroll = Mth.clamp(scroll - scrollY * D4CSlotList.PITCH, 0, list.maxScroll());
            // The wheel moves the rows under a still pointer; the cursor follows the row now under it.
            keysMoved = false;
            cursor = list.rowAt(mouseX, mouseY, scroll);
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        return ScrollGrip.dragged(mouseY, button, grip) || super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        return ScrollGrip.released(button, grip) || super.mouseReleased(mouseX, mouseY, button);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        boolean typing = getFocused() instanceof EditBox;
        if ((keyCode == InputConstants.KEY_UP || keyCode == InputConstants.KEY_DOWN) && !shown.isEmpty()) {
            cursor = cursor < 0 ? Math.max(0, shown.indexOf(selected))
                    : list.step(cursor, keyCode == InputConstants.KEY_DOWN);
            keysMoved = true;
            scroll = list.reveal(cursor, scroll);
            return true;
        }
        if ((keyCode == InputConstants.KEY_RETURN || keyCode == InputConstants.KEY_NUMPADENTER)
                && cursor >= 0 && cursor < shown.size() && list.reveal(cursor, scroll) == scroll) {
            playClick();
            select(shown.get(cursor));
            return true;
        }
        // Page Up / Page Down turn the list's pages even from the search; Home and End stay the field's while it has the keys
        if (grip.pageKey(keyCode, !typing)) {
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    private void playClick() {
        if (minecraft != null) {
            minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F));
        }
    }

    private void select(ResourceLocation target) {
        if (!targets.contains(target)) {
            return;
        }
        PacketDistributor.sendToServer(
                new SelectDimensionPayload(sessionId, target));
        onClose();
    }
}
