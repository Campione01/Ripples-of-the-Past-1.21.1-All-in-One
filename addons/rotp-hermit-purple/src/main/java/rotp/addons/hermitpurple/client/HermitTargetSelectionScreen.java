package rotp.addons.hermitpurple.client;

import java.text.Collator;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

import javax.annotation.Nullable;

import org.lwjgl.glfw.GLFW;

import rotp.addons.hermitpurple.HermitPurpleAddon;
import rotp.addons.hermitpurple.HermitPurpleSpec;
import rotp.addons.hermitpurple.entity.HermitPurpleStandEntity;
import rotp.addons.hermitpurple.network.HermitTargetEntry;
import rotp.addons.hermitpurple.network.OpenHermitTargetPayload;
import rotp.addons.hermitpurple.network.SelectHermitTargetPayload;
import rotp.core.api.client.hud.HidesModHud;
import rotp.core.client.standskin.StandSkin;
import rotp.core.client.standskin.StandSkinsLoader;
import rotp.core.client.ui.utils.ScrollGrip;
import rotp.core.impl.stands.goldexperience.client.LifeformPortrait;
import rotp.core.impl.stands.goldexperience.client.LifeformStandHead;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.narration.NarratedElementType;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.components.PlayerFaceRenderer;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * Hermit Purple's target picker in its 1.16 art: the hp_target.png box with the five tabs in a row on it, the search
 * under the magnifier, the targets in 24-pixel rows (an icon, the name, the hp_widgets pick button) grouped by mod, the
 * purple bar, and Random under the box. A click on a row or its button chooses that target and closes.
 * 1.16's tabs, rows and Random were buttons the keyboard reached: Tab reaches the tabs and Random (Enter or Space
 * presses them), the up and down keys walk the targets, scrolled into sight and lit, and Enter chooses the lit one.
 */
public final class HermitTargetSelectionScreen extends Screen implements HidesModHud {
    private static final ResourceLocation BOX = HermitPurpleAddon.id("textures/gui/hp_target.png");
    private static final ResourceLocation WIDGETS = HermitPurpleAddon.id("textures/gui/hp_widgets.png");
    private static final int[] MODES = {
            HermitPurpleSpec.TARGET_MODE_PLAYER, HermitPurpleSpec.TARGET_MODE_ENTITY,
            HermitPurpleSpec.TARGET_MODE_STRUCTURE, HermitPurpleSpec.TARGET_MODE_STAND,
            HermitPurpleSpec.TARGET_MODE_BIOME };
    private static final String[] TAB_KEYS = {
            "gui.hermitpurpletarget.tab_all", "gui.hermitpurpletarget.tab_hidden", "gui.hermitpurpletarget.tab_blocked",
            "gui.hermitpurpletarget.tab_stands", "gui.hermitpurpletarget.tab_biomes" };
    private static final Component RANDOM = Component.translatable("gui.hermitpurpletarget.random");
    private static final Component SEARCH_HINT = Component.translatable("gui.socialInteractions.search_hint")
            .withStyle(ChatFormatting.ITALIC, ChatFormatting.GRAY);
    private static final Component SEARCH_EMPTY = Component.translatable("gui.hermitpurpletarget.search_empty")
            .withStyle(ChatFormatting.GRAY);
    private static final int TRACK = 0xFF694B74;
    private static final int THUMB = 0xFFB69BCF;
    private static final int THUMB_FACE = 0xFFC0C0C0;
    private static final int HEADING = 0xFFAAAAAA;
    private static final int HEADING_RULE = 0x80FFFFFF;
    private static final int MIN_THUMB = 32;

    private final List<HermitTargetEntry> entries;
    private final ScrollGrip grip = new ScrollGrip(new ScrollGrip.Target() {
        @Override
        public double amount() {
            return scroll;
        }

        @Override
        public double max() {
            return maxScroll();
        }

        @Override
        public double viewport() {
            return layout.viewport();
        }

        @Override
        public void scrollTo(double amount) {
            scroll = Mth.clamp(amount, 0, maxScroll());
        }
    }, MIN_THUMB);
    private HermitTargetLayout layout = new HermitTargetLayout(0, 0);
    private List<HermitTargetRows.Row> rows = List.of();
    private EditBox search;
    private String searchText = "";
    private int tab = -1;
    private double scroll;
    private int focusedRow = -1;
    private final List<AbstractButton> tabKeys = new ArrayList<>();
    @Nullable
    private AbstractButton randomKey;

    public HermitTargetSelectionScreen(OpenHermitTargetPayload payload) {
        super(Component.translatable("gui.hermitpurpletarget.title"));
        entries = payload.entries();
    }

    @Override
    protected void init() {
        layout = new HermitTargetLayout(width, height);
        search = new EditBox(font, layout.searchX(), HermitTargetLayout.SEARCH_Y, HermitTargetLayout.SEARCH_WIDTH,
                HermitTargetLayout.SEARCH_HEIGHT, SEARCH_HINT) {
            @Override
            protected MutableComponent createNarrationMessage() {
                MutableComponent message = super.createNarrationMessage();
                return noHit() ? message.append(", ").append(SEARCH_EMPTY) : message;
            }
        };
        search.setBordered(false);
        search.setMaxLength(50);
        search.setTextColor(0xFFFFFF);
        search.setHint(SEARCH_HINT);
        search.setValue(searchText);
        search.setResponder(value -> {
            searchText = value;
            scroll = 0;
            rebuild();
        });
        addRenderableWidget(search);
        tabKeys.clear();
        for (int i = 0; i < MODES.length; i++) {
            int next = i;
            tabKeys.add(addRenderableWidget(new KeyTarget(layout.tabX(i), HermitTargetLayout.TAB_Y,
                    HermitTargetLayout.TAB_WIDTH, HermitTargetLayout.TAB_HEIGHT, Component.translatable(TAB_KEYS[i]),
                    () -> showTab(next))));
        }
        int randomWidth = randomWidth();
        randomKey = addRenderableWidget(new KeyTarget((width - randomWidth) / 2, layout.randomY(), randomWidth,
                HermitTargetLayout.BUTTON_HEIGHT, RANDOM, () -> select(HermitPurpleSpec.TARGET_MODE_RANDOM, "random")));
        if (tab < 0) {
            tab = firstTab();
        }
        rebuild();
        setInitialFocus(search);
    }

    // the tab of the target being followed, else Players when someone else is online, else Entities
    private int firstTab() {
        Target followed = followed();
        if (followed != null) {
            for (int i = 0; i < MODES.length; i++) {
                if (MODES[i] == followed.mode()) {
                    return i;
                }
            }
        }
        return entries.stream().anyMatch(entry -> entry.mode() == HermitPurpleSpec.TARGET_MODE_PLAYER) ? 0 : 1;
    }

    private void rebuild() {
        rows = HermitTargetRows.build(entries, MODES[tab], searchText, order());
        scroll = Mth.clamp(scroll, 0, maxScroll());
        focusedRow = -1;
    }

    private Comparator<String> order() {
        String code = minecraft != null ? minecraft.getLanguageManager().getSelected() : "en_us";
        Collator collator = Collator.getInstance(Locale.forLanguageTag(code.replace('_', '-')));
        collator.setStrength(Collator.PRIMARY);
        return collator::compare;
    }

    private boolean noHit() {
        return rows.isEmpty() && !searchText.isEmpty();
    }

    private double maxScroll() {
        return Math.max(0, HermitTargetRows.height(rows) - layout.viewport());
    }

    // -- drawing

    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.renderBackground(graphics, mouseX, mouseY, partialTick);
        ResourceLocation box = skinned(BOX);
        int x = layout.boxX();
        int y = HermitTargetLayout.BOX_TOP;
        graphics.blit(box, x, y, 1, 1, HermitTargetLayout.BOX_WIDTH, 8);
        for (int unit = 0; unit < layout.units(); unit++) {
            graphics.blit(box, x, y + 8 + 16 * unit, 1, 10, HermitTargetLayout.BOX_WIDTH, 16);
        }
        graphics.blit(box, x, y + 8 + 16 * layout.units(), 1, 27, HermitTargetLayout.BOX_WIDTH, 8);
        graphics.blit(box, layout.magnifierX(), HermitTargetLayout.SEARCH_Y - 2, 243, 1, 12, 12);
    }

    // 1.16 darkened the world without blurring it
    @Override
    protected void renderBlurredBackground(float partialTick) {}

    @Override
    protected void renderMenuBackground(GuiGraphics graphics) {
        renderTransparentBackground(graphics);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        graphics.drawCenteredString(font, title, width / 2, HermitTargetLayout.TITLE_Y, HermitTargetLayout.TITLE_COLOR);
        for (int i = 0; i < MODES.length; i++) {
            int x = layout.tabX(i);
            boolean over = inside(mouseX, mouseY, x, HermitTargetLayout.TAB_Y, HermitTargetLayout.TAB_WIDTH,
                    HermitTargetLayout.TAB_HEIGHT);
            Component label = Component.translatable(TAB_KEYS[i]);
            boolean keyed = i < tabKeys.size() && tabKeys.get(i).isFocused();
            button(graphics, x, HermitTargetLayout.TAB_Y, HermitTargetLayout.TAB_WIDTH, HermitTargetLayout.TAB_HEIGHT,
                    i == tab ? label.copy().withStyle(ChatFormatting.UNDERLINE) : label, i == tab || over || keyed ? 2 : 1);
        }
        HermitTargetRows.Row hovered = renderRows(graphics, mouseX, mouseY);
        renderBar(graphics);
        int randomWidth = randomWidth();
        int randomX = (width - randomWidth) / 2;
        button(graphics, randomX, layout.randomY(), randomWidth, HermitTargetLayout.BUTTON_HEIGHT, RANDOM,
                inside(mouseX, mouseY, randomX, layout.randomY(), randomWidth, HermitTargetLayout.BUTTON_HEIGHT)
                        || randomKey != null && randomKey.isFocused() ? 2 : 1);
        if (hovered != null) {
            graphics.renderComponentTooltip(font, tooltip(hovered), mouseX, mouseY);
        }
        else if (focusedRow >= 0 && focusedRow < rows.size()) {
            int rowY = HermitTargetLayout.LIST_TOP + HermitTargetRows.top(rows, focusedRow) - (int) Math.round(scroll);
            if (rowY >= HermitTargetLayout.LIST_TOP && rowY + HermitTargetLayout.ROW_HEIGHT <= layout.listEnd()) {
                graphics.renderComponentTooltip(font, tooltip(rows.get(focusedRow)), layout.rowLeft(),
                        rowY + HermitTargetLayout.ROW_HEIGHT + 12);
            }
        }
    }

    @Nullable
    private HermitTargetRows.Row renderRows(GuiGraphics graphics, int mouseX, int mouseY) {
        int top = HermitTargetLayout.LIST_TOP;
        int end = layout.listEnd();
        if (rows.isEmpty()) {
            if (noHit()) {
                graphics.drawCenteredString(font, SEARCH_EMPTY, width / 2, (top + end) / 2, -1);
            }
            return null;
        }
        Target followed = followed();
        boolean inList = mouseY >= top && mouseY < end && !grip.held();
        HermitTargetRows.Row hovered = null;
        int left = layout.rowLeft();
        graphics.enableScissor(left, top, layout.barX(), end);
        int y = top - (int) Math.round(scroll);
        for (int index = 0; index < rows.size(); index++) {
            HermitTargetRows.Row row = rows.get(index);
            int height = row.height();
            if (y + height > top && y < end) {
                if (row.heading()) {
                    graphics.drawString(font, row.name(), left, y + 5, HEADING);
                    graphics.fill(left + font.width(row.name()) + 4, y + 9, left + HermitTargetLayout.ROW_WIDTH, y + 10,
                            HEADING_RULE);
                }
                else {
                    boolean over = inList && inside(mouseX, mouseY, left, y, layout.pickX() + HermitTargetLayout.PICK - left,
                            HermitTargetLayout.ROW_HEIGHT);
                    if (over) {
                        hovered = row;
                    }
                    renderRow(graphics, row, y,
                            over || index == focusedRow || followed != null && followed.is(row.entry()));
                }
            }
            y += height;
        }
        graphics.disableScissor();
        return hovered;
    }

    private void renderRow(GuiGraphics graphics, HermitTargetRows.Row row, int y, boolean lit) {
        HermitTargetEntry entry = row.entry();
        boolean icon = renderIcon(graphics, entry, layout.rowLeft(), y + 2);
        Component name = row.name();
        int room = layout.nameWidth(icon);
        Component shown = font.width(name) <= room ? name
                : Component.literal(font.plainSubstrByWidth(name.getString(), room - font.width("…")) + "…");
        graphics.drawString(font, shown, layout.nameX(icon), y + 6, 0xFFFFFF);
        button(graphics, layout.pickX(), y, HermitTargetLayout.PICK, HermitTargetLayout.PICK, Component.empty(), lit ? 2 : 1);
    }

    /** @return whether the row has an icon (players, creatures, Stands; structures and biomes have none) */
    private boolean renderIcon(GuiGraphics graphics, HermitTargetEntry entry, int x, int y) {
        int size = HermitTargetLayout.ICON;
        switch (entry.mode()) {
            case HermitPurpleSpec.TARGET_MODE_PLAYER -> {
                PlayerInfo info = minecraft.getConnection() != null ? minecraft.getConnection().getPlayerInfo(entry.id()) : null;
                PlayerSkin skin = info != null ? info.getSkin() : DefaultPlayerSkin.get(UUIDUtil.createOfflinePlayerUUID(entry.id()));
                PlayerFaceRenderer.draw(graphics, skin, x, y, size);
                return true;
            }
            case HermitPurpleSpec.TARGET_MODE_ENTITY -> {
                ResourceLocation type = ResourceLocation.tryParse(entry.id());
                if (type != null) {
                    LifeformPortrait.render(graphics, null, type, x, y, size, false, 1.0F);
                }
                return true;
            }
            case HermitPurpleSpec.TARGET_MODE_STAND -> {
                ResourceLocation stand = ResourceLocation.tryParse(entry.id());
                if (stand != null) {
                    LifeformStandHead.render(graphics, stand, x, y, size);
                    RenderSystem.disableBlend();
                }
                return true;
            }
            default -> {
                return false;
            }
        }
    }

    private void renderBar(GuiGraphics graphics) {
        int top = HermitTargetLayout.LIST_TOP;
        grip.bar(layout.barX(), top, HermitTargetLayout.BAR_WIDTH, layout.viewport())
                .area(layout.rowLeft(), top, layout.barX(), layout.listEnd());
        if (!grip.scrolls()) {
            return;
        }
        int x = layout.barX();
        graphics.fill(x, top, x + HermitTargetLayout.BAR_WIDTH, layout.listEnd(), TRACK);
        int thumbY = grip.thumbY();
        int thumb = grip.thumb();
        graphics.fill(x, thumbY, x + HermitTargetLayout.BAR_WIDTH, thumbY + thumb, THUMB);
        graphics.fill(x, thumbY, x + HermitTargetLayout.BAR_WIDTH - 1, thumbY + thumb - 1, THUMB_FACE);
    }

    /** 1.16's HPButton: the hp_widgets.png strip of its state (1 normal, 2 lit), its two ends, the label centred. */
    private void button(GuiGraphics graphics, int x, int y, int w, int h, Component label, int state) {
        ResourceLocation widgets = skinned(WIDGETS);
        int v = 46 + state * 20;
        RenderSystem.enableBlend();
        graphics.blit(widgets, x, y, 0, v, w / 2, h);
        graphics.blit(widgets, x + w / 2, y, 200 - (w - w / 2), v, w - w / 2, h);
        RenderSystem.disableBlend();
        if (!label.getString().isEmpty()) {
            graphics.drawCenteredString(font, label, x + w / 2, y + (h - 8) / 2, 0xFFFFFF);
        }
    }

    private List<Component> tooltip(HermitTargetRows.Row row) {
        List<Component> lines = new ArrayList<>();
        lines.add(row.name());
        if (!row.modName().isEmpty()) {
            lines.add(Component.literal(row.modName()).withStyle(ChatFormatting.BLUE, ChatFormatting.ITALIC));
        }
        return lines;
    }

    private ResourceLocation skinned(ResourceLocation texture) {
        StandSkin skin = StandSkinsLoader.getInstance() != null ? StandSkinsLoader.getCurSkin() : null;
        return skin != null ? skin.getTexture(texture) : texture;
    }

    private int randomWidth() {
        return font.width(RANDOM) + 40;
    }

    // -- input

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (ScrollGrip.clicked(mouseX, mouseY, button, grip)) {
            return true;
        }
        if (button == GLFW.GLFW_MOUSE_BUTTON_LEFT) {
            for (int i = 0; i < MODES.length; i++) {
                if (inside(mouseX, mouseY, layout.tabX(i), HermitTargetLayout.TAB_Y, HermitTargetLayout.TAB_WIDTH,
                        HermitTargetLayout.TAB_HEIGHT)) {
                    showTab(i);
                    return true;
                }
            }
            int randomWidth = randomWidth();
            if (inside(mouseX, mouseY, (width - randomWidth) / 2, layout.randomY(), randomWidth,
                    HermitTargetLayout.BUTTON_HEIGHT)) {
                select(HermitPurpleSpec.TARGET_MODE_RANDOM, "random");
                return true;
            }
            HermitTargetRows.Row row = rowAt(mouseX, mouseY);
            if (row != null) {
                select(row.entry().mode(), row.entry().id());
                return true;
            }
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Nullable
    private HermitTargetRows.Row rowAt(double mouseX, double mouseY) {
        int left = layout.rowLeft();
        if (mouseY < HermitTargetLayout.LIST_TOP || mouseY >= layout.listEnd() || mouseX < left
                || mouseX >= layout.pickX() + HermitTargetLayout.PICK) {
            return null;
        }
        double y = HermitTargetLayout.LIST_TOP - Math.round(scroll);
        for (HermitTargetRows.Row row : rows) {
            if (mouseY >= y && mouseY < y + row.height()) {
                return row.heading() ? null : row;
            }
            y += row.height();
        }
        return null;
    }

    private void showTab(int next) {
        if (next != tab) {
            tab = next;
            scroll = 0;
            rebuild();
        }
    }

    private void select(int mode, String id) {
        PacketDistributor.sendToServer(new SelectHermitTargetPayload(mode, id));
        onClose();
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        return ScrollGrip.dragged(mouseY, button, grip) || super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        return ScrollGrip.released(button, grip) | super.mouseReleased(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (maxScroll() > 0 && scrollY != 0) {
            scroll = Mth.clamp(scroll - scrollY * HermitTargetLayout.ROW_HEIGHT, 0, maxScroll());
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    // The search keeps the typing and its cursor; up and down walk the targets from any focus, Enter chooses.
    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (keyCode == GLFW.GLFW_KEY_UP || keyCode == GLFW.GLFW_KEY_DOWN) {
            int next = HermitTargetRows.step(rows, focusedRow, keyCode == GLFW.GLFW_KEY_DOWN ? 1 : -1);
            if (next >= 0) {
                if (getFocused() != search) {
                    setFocused(search);
                }
                focusedRow = next;
                scroll = Mth.clamp(HermitTargetRows.reveal(rows, next, scroll, layout.viewport()), 0, maxScroll());
            }
            return true;
        }
        if (super.keyPressed(keyCode, scanCode, modifiers)) {
            return true;
        }
        if ((keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER)
                && focusedRow >= 0 && focusedRow < rows.size()) {
            HermitTargetEntry entry = rows.get(focusedRow).entry();
            select(entry.mode(), entry.id());
            return true;
        }
        return ScrollGrip.keyPressed(keyCode, grip);
    }

    // a tab or Random taking the focus leaves the targets unlit
    @Override
    public void setFocused(@Nullable GuiEventListener listener) {
        super.setFocused(listener);
        if (listener != search) {
            focusedRow = -1;
        }
    }

    @Override
    protected void updateNarrationState(NarrationElementOutput output) {
        super.updateNarrationState(output);
        if (focusedRow >= 0 && focusedRow < rows.size()) {
            int place = 0;
            int count = 0;
            for (int i = 0; i < rows.size(); i++) {
                if (!rows.get(i).heading()) {
                    count++;
                    if (i <= focusedRow) {
                        place = count;
                    }
                }
            }
            NarrationElementOutput row = output.nest();
            row.add(NarratedElementType.TITLE, rows.get(focusedRow).name());
            row.add(NarratedElementType.POSITION, Component.translatable("narrator.position.list", place, count));
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    private static boolean inside(double mouseX, double mouseY, int x, int y, int w, int h) {
        return mouseX >= x && mouseX < x + w && mouseY >= y && mouseY < y + h;
    }

    // A tab or Random as the keyboard and the narrator know it; the screen draws it in the 1.16 art.
    private static final class KeyTarget extends AbstractButton {
        private final Runnable press;

        KeyTarget(int x, int y, int width, int height, Component message, Runnable press) {
            super(x, y, width, height, message);
            this.press = press;
        }

        @Override
        public void onPress() {
            press.run();
        }

        @Override
        protected void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {}

        @Override
        protected void updateWidgetNarration(NarrationElementOutput output) {
            defaultButtonNarrationText(output);
        }
    }

    // -- the target Hermit Purple follows now

    private record Target(int mode, String id) {
        boolean is(@Nullable HermitTargetEntry entry) {
            return entry != null && entry.mode() == mode && entry.id().equals(id);
        }
    }

    @Nullable
    private Target followed() {
        HermitPurpleStandEntity controller = minecraft != null ? HermitPurpleAddon.controller(minecraft.player) : null;
        return controller != null ? new Target(controller.getTargetMode(), controller.getTarget()) : null;
    }
}
