package rotp.addons.inasilentway.client;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import javax.annotation.Nullable;

import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;

import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import rotp.addons.inasilentway.InASilentWayAddon;
import rotp.addons.inasilentway.SoundBank;
import rotp.addons.inasilentway.SoundKind;
import rotp.addons.inasilentway.construct.client.KanaRenderer;
import rotp.core.client.ui.hamonkit.HamonLayout;
import rotp.core.client.ui.hamonkit.HamonLayout.Box;
import rotp.core.client.ui.hamonkit.HamonTheme;
import rotp.core.client.ui.hamonkit.HamonThemes;
import rotp.core.client.ui.hamonkit.HamonWindow;
import rotp.core.client.ui.hud_power.PowerHud;
import rotp.core.client.ui.utils.GuiIcon;
import rotp.core.client.ui.utils.HoverTip;
import rotp.core.client.ui.utils.ScrollGrip;
import rotp.core.client.ui.utils.SearchQuery;
import rotp.core.config.client.screen.PaperKit;
import rotp.core.powersystem.standpower.StandPower;

/**
 * The Sound Library in the 1.16 Hamon window, in the Stand's colours: No Sound and every sound in the library's order,
 * each in a slot with the kana the Stand casts for it (gold the active one, light a learned one; one not learned yet
 * shows 1.16's padlock instead), its name and one line (its stamina price, or that it is not learned yet; No Sound has
 * its name only); how it is learned in the hover. One click on a learned sound chooses it; Esc keeps the one from before.
 * The search (mod: words) is on the bottom row.
 */
public final class SoundLibraryScreen extends Screen {
    static final String PREFIX = "rotp_inasilentway.";
    private static final int SLOT = SoundLibraryLayout.SLOT;
    private static final int PITCH = SoundLibraryLayout.PITCH;
    private static final int TITLE_ICON = 12;
    /** The kana at one GUI pixel per stencil pixel. */
    private static final int KANA = 20;
    private static final ResourceLocation TEXT_FIELD = ResourceLocation.withDefaultNamespace("widget/text_field");
    private static final ResourceLocation TEXT_FIELD_FOCUSED =
            ResourceLocation.withDefaultNamespace("widget/text_field_highlighted");
    /** The core's 1.16 lifeform window art, for the clear cross as Gold Experience's picker draws it. */
    private static final ResourceLocation LIFEFORM_CHOOSE = ResourceLocation.fromNamespaceAndPath("jojo_ripples",
            "textures/gui/lifeform_choose.png");

    private final SoundKind active;
    private final HoverTip hover = new HoverTip(0x100010, 0x5000FF, 0xFFFFFF);
    private SoundLibraryLayout layout = SoundLibraryLayout.of(0, 0, 0);
    private HamonTheme theme;
    @Nullable private EditBox search;
    private List<SoundKind> rows = List.of();
    private double scroll;
    private boolean revealed;
    private final ScrollGrip scrollBar = new ScrollGrip(new ScrollGrip.Target() {
        @Override public double amount() { return scroll; }
        @Override public double max() { return layout.maxScroll(rows.size()); }
        @Override public double viewport() { return layout.viewport(); }
        @Override public void scrollTo(double amount) { scroll = Mth.clamp(amount, 0, layout.maxScroll(rows.size())); }
    }, HamonLayout.MIN_THUMB);

    SoundLibraryScreen(SoundKind active) {
        super(Component.translatable(PREFIX + "screen.sounds"));
        this.active = active;
    }

    public static String nameKey(SoundKind kind) {
        return PREFIX + "sound." + kind.name().toLowerCase(Locale.ROOT);
    }

    @Override
    protected void init() {
        theme = HamonThemes.current();
        layout = SoundLibraryLayout.of(width, height, widestText());
        String query = search != null ? search.getValue() : "";
        SoundLibraryLayout.Rect field = layout.search();
        Component hint = Component.translatable("gui.recipebook.search_hint");
        search = new EditBox(font, field.x() + 4, field.y() + 6, field.w() - 18, 12, hint);
        search.setBordered(false);
        search.setHint(hint.copy().withStyle(ChatFormatting.DARK_GRAY));
        search.setValue(query);
        search.setResponder(text -> refill());
        addRenderableWidget(search);
        refill();
        if (!revealed) {
            revealed = true;
            int index = rows.indexOf(active);
            if (index >= 0) {
                scroll = layout.reveal(index, scroll, rows.size());
            }
        }
    }

    // every name and line either state can show, so the columns stay put as sounds are learned
    private int widestText() {
        int widest = font.width(Component.translatable(PREFIX + "screen.locked"));
        for (SoundKind kind : SoundKind.values()) {
            widest = Math.max(widest, font.width(Component.translatable(nameKey(kind))));
            widest = Math.max(widest, font.width(line(kind, true)));
        }
        return widest;
    }

    private void refill() {
        SearchQuery query = SearchQuery.parse(search.getValue());
        String modName = SearchQuery.modName(InASilentWayAddon.MOD_ID);
        List<SoundKind> found = new ArrayList<>();
        for (SoundKind kind : SoundKind.values()) {
            String id = InASilentWayAddon.MOD_ID + ":" + kind.name().toLowerCase(Locale.ROOT);
            if (query.matchesId(Component.translatable(nameKey(kind)).getString(), id, modName)) {
                found.add(kind);
            }
        }
        rows = List.copyOf(found);
        scroll = Mth.clamp(scroll, 0, layout.maxScroll(rows.size()));
    }

    private boolean usable(SoundKind kind) {
        return kind == SoundKind.NONE || minecraft.player != null && SoundBank.get(minecraft.player).has(kind);
    }

    // Esc or any other way out sends nothing: the press left the old sound active
    private void choose(SoundKind kind) {
        minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F));
        SoundLibraryClient.close(kind);
        minecraft.setScreen(null);
    }

    // the world as vanilla draws it, the inside, the sounds and the search, then the frame and the title
    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.renderBackground(graphics, mouseX, mouseY, partialTick);
        Box window = layout.window().box();
        HamonWindow.inside(graphics, theme, layout.inside().box());
        renderSounds(graphics, mouseX, mouseY);
        renderSearch(graphics, mouseX, mouseY);
        HamonWindow.frame(graphics, theme, window);
        renderTitle(graphics, window);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        hover.render(graphics, font, mouseX, mouseY);
    }

    private void renderSounds(GuiGraphics graphics, int mouseX, int mouseY) {
        SoundLibraryLayout.Rect list = layout.list();
        int over = scrollBar.held() ? -1 : layout.indexAt(mouseX, mouseY, scroll, rows.size());
        graphics.enableScissor(list.x(), list.y(), layout.rowRight(), list.bottom());
        for (int i = 0; i < rows.size(); i++) {
            int y = layout.cellY(i, scroll);
            if (y + PITCH <= list.y() || y >= list.bottom()) continue;
            renderSound(graphics, rows.get(i), layout.cellX(i), y, i == over, mouseX, mouseY);
        }
        graphics.disableScissor();
        scrollBar.bar(layout.scrollX(), list.y(), HamonLayout.SCROLL_BAR_WIDTH, layout.viewport())
                .area(list.x(), list.y(), layout.rowRight(), list.bottom());
        scrollBar.renderHamon(graphics, theme);
    }

    // the slot with the sound's kana, or 1.16's padlock alone while it is not learned; the name and the short line
    // beside it
    private void renderSound(GuiGraphics graphics, SoundKind kind, int x, int y, boolean over, int mouseX, int mouseY) {
        boolean usable = usable(kind);
        HamonWindow.Slot look = kind == active ? HamonWindow.Slot.CHOSEN
                : usable ? HamonWindow.Slot.OPEN : HamonWindow.Slot.LOCKED;
        HamonWindow.slot(graphics, theme, x, y, look);
        if (look != HamonWindow.Slot.LOCKED) {
            renderKana(graphics, kind, x, y);
        }
        if (over && usable) {
            HamonWindow.slotHover(graphics, theme, x, y);
        }
        int textX = x + SoundLibraryLayout.TEXT_X;
        int room = layout.textWidth();
        String name = Component.translatable(nameKey(kind)).getString();
        String line = line(kind, usable);
        HamonWindow.text(graphics, font, theme, Component.literal(PaperKit.oneLine(font, name, room)), textX,
                line.isEmpty() ? y + (SLOT - 8) / 2 : y + 4, usable ? theme.text : theme.soft);
        if (!line.isEmpty()) {
            HamonWindow.text(graphics, font, theme, Component.literal(PaperKit.oneLine(font, line, room)), textX, y + 15,
                    theme.soft);
        }
        if (over && kind != SoundKind.NONE) {
            SoundLibraryLayout.Rect list = layout.list();
            int top = Math.max(list.y(), y);
            hover.offer(kind, x, top, layout.columnWidth(), Math.min(list.bottom(), y + PITCH) - top, mouseX, mouseY,
                    () -> hoverLines(kind));
        }
    }

    // the kana as the Stand casts it in the world, face on and lit as a flat item; the y flip is the one renderItem makes
    private void renderKana(GuiGraphics graphics, SoundKind kind, int x, int y) {
        PoseStack pose = graphics.pose();
        pose.pushPose();
        pose.translate(x + SLOT / 2F, y + SLOT / 2F, 150F);
        pose.scale(1F, -1F, 1F);
        Lighting.setupForFlatItems();
        KanaRenderer.draw(pose, graphics.bufferSource(), LightTexture.FULL_BRIGHT, kind, KANA);
        graphics.flush();
        Lighting.setupFor3DItems();
        pose.popPose();
    }

    // vanilla's text field drawn whole, the borderless field inside it, and 1.16's clear cross once something is typed
    private void renderSearch(GuiGraphics graphics, int mouseX, int mouseY) {
        if (search == null) return;
        SoundLibraryLayout.Rect field = layout.search();
        graphics.blitSprite(search.isFocused() ? TEXT_FIELD_FOCUSED : TEXT_FIELD, field.x(), field.y(), field.w(), field.h());
        if (!search.getValue().isEmpty()) {
            RenderSystem.enableBlend();
            graphics.blit(LIFEFORM_CHOOSE, layout.clearX(), field.y() + 6, 40, overClear(mouseX, mouseY) ? 120 : 112, 8, 7,
                    128, 128);
            RenderSystem.disableBlend();
        }
    }

    private boolean overClear(double mouseX, double mouseY) {
        SoundLibraryLayout.Rect field = layout.search();
        return search != null && !search.getValue().isEmpty() && mouseX >= layout.clearX() && mouseX < layout.clearX() + 8
                && mouseY >= field.y() + 6 && mouseY < field.y() + 13;
    }

    // the Stand's head before the title on the frame, as the paper panel had it
    private void renderTitle(GuiGraphics graphics, Box window) {
        int x = window.x() + HamonLayout.TITLE_X;
        GuiIcon icon = minecraft.player != null ? PowerHud.getStandIcon(StandPower.get(minecraft.player)) : null;
        if (icon != null) {
            RenderSystem.enableBlend();
            icon.render(graphics.pose(), x, window.y() + HamonLayout.TITLE_Y - 2, TITLE_ICON, TITLE_ICON, 0xFFFFFFFF);
            RenderSystem.disableBlend();
            x += TITLE_ICON + 3;
        }
        String text = PaperKit.oneLine(font, title.getString(), window.right() - HamonLayout.TITLE_X - x);
        graphics.drawString(font, text, x, window.y() + HamonLayout.TITLE_Y, 0xFF000000 | HamonTheme.TITLE, false);
    }

    @Override
    public boolean keyPressed(int key, int scanCode, int modifiers) {
        return scrollBar.pageKey(key, getFocused() != search) || super.keyPressed(key, scanCode, modifiers);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        hover.cancel();
        if (button == 0 && overClear(mouseX, mouseY)) {
            minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F));
            search.setValue("");
            return true;
        }
        if (scrollBar.mouseClicked(mouseX, mouseY, button) || super.mouseClicked(mouseX, mouseY, button)) {
            return true;
        }
        if (button == 0) {
            int index = layout.indexAt(mouseX, mouseY, scroll, rows.size());
            if (index >= 0 && usable(rows.get(index))) {
                choose(rows.get(index));
                return true;
            }
        }
        return false;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        hover.cancel();
        if (!scrollBar.over(mouseX, mouseY)) {
            return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
        }
        scroll = Mth.clamp(scroll - scrollY * PITCH, 0, layout.maxScroll(rows.size()));
        return true;
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        hover.cancel();
        return scrollBar.mouseDragged(mouseY, button) || super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        return scrollBar.mouseReleased(button) || super.mouseReleased(mouseX, mouseY, button);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    private static String line(SoundKind kind, boolean usable) {
        if (kind == SoundKind.NONE) {
            return "";
        }
        return usable ? Component.translatable(PREFIX + "screen.stamina", kind.stamina()).getString()
                : Component.translatable(PREFIX + "screen.locked").getString();
    }

    // how it is learned; its name is beside the slot already
    private static List<Component> hoverLines(SoundKind kind) {
        List<Component> lines = new ArrayList<>();
        for (String line : Component.translatable(nameKey(kind) + ".hint").getString().split("\n")) {
            lines.add(Component.literal(line));
        }
        return lines;
    }
}
