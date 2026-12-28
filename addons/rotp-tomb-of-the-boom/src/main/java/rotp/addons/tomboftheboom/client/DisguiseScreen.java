package rotp.addons.tomboftheboom.client;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

import javax.annotation.Nullable;

import com.mojang.blaze3d.systems.RenderSystem;

import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.PlayerFaceRenderer;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import org.lwjgl.glfw.GLFW;
import rotp.addons.tomboftheboom.TombOfTheBoomAddon;
import rotp.addons.tomboftheboom.client.DisguiseLayout.Rect;
import rotp.core.client.ui.hamonkit.HamonLayout;
import rotp.core.client.ui.hamonkit.HamonLayout.Box;
import rotp.core.client.ui.hamonkit.HamonTheme;
import rotp.core.client.ui.hamonkit.HamonThemes;
import rotp.core.client.ui.hamonkit.HamonWindow;
import rotp.core.client.ui.utils.HoverTip;
import rotp.core.client.ui.utils.ScrollGrip;
import rotp.core.client.ui.utils.SearchQuery;
import rotp.core.config.client.screen.PaperKit;

/**
 * Picks the face for the next Iron-Face Disguise in the 1.16 Hamon window, in the Stand's colours: a player in this
 * world (one click), any name, or none.
 */
public final class DisguiseScreen extends Screen {
    private static final String KEY = TombOfTheBoomAddon.MOD_ID + ".disguise_screen.";
    private static final int NAME_LENGTH = 16;
    private static final ResourceLocation TEXT_FIELD = ResourceLocation.withDefaultNamespace("widget/text_field");
    private static final ResourceLocation TEXT_FIELD_FOCUSED = ResourceLocation.withDefaultNamespace("widget/text_field_highlighted");
    /** The core's 1.16 lifeform window art, for the clear cross as Gold Experience's picker draws it. */
    private static final ResourceLocation LIFEFORM_CHOOSE = ResourceLocation.fromNamespaceAndPath("jojo_ripples",
            "textures/gui/lifeform_choose.png");

    private final List<AbstractClientPlayer> players = new ArrayList<>();
    private final List<AbstractClientPlayer> shown = new ArrayList<>();
    private final HoverTip hover = new HoverTip(0x100010, 0x5000FF, 0xFFFFFF);
    private String searchText = "";
    private String nameText = "";
    @Nullable private EditBox search;
    @Nullable private EditBox nameField;
    @Nullable private Button useName;
    private HamonTheme theme;
    private DisguiseLayout layout = DisguiseLayout.of(0, 0, 0, 0, 0);
    private double scroll;
    private final ScrollGrip grip = new ScrollGrip(new ScrollGrip.Target() {
        @Override
        public double amount() {
            return scroll;
        }

        @Override
        public double max() {
            return layout.maxScroll(shown.size());
        }

        @Override
        public double viewport() {
            return layout.viewport();
        }

        @Override
        public void scrollTo(double amount) {
            scroll = Mth.clamp(amount, 0.0D, layout.maxScroll(shown.size()));
        }
    }, HamonLayout.MIN_THUMB);

    public DisguiseScreen() {
        super(Component.translatable(KEY + "title"));
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    protected void init() {
        theme = HamonThemes.current();
        players.clear();
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != null && mc.player != null) {
            for (AbstractClientPlayer player : mc.level.players()) {
                if (player != mc.player && player.isAlive() && !player.isSpectator()) players.add(player);
            }
        }
        players.sort(Comparator.comparing(player -> player.getGameProfile().getName(), String.CASE_INSENSITIVE_ORDER));
        int widest = 0;
        for (AbstractClientPlayer player : players) widest = Math.max(widest, font.width(player.getGameProfile().getName()));
        Component useText = Component.translatable(KEY + "name.use");
        Component dropText = Component.translatable(KEY + "clear");
        layout = DisguiseLayout.of(width, height, widest, buttonWidth(useText), buttonWidth(dropText));

        Rect searchBox = layout.search();
        search = new EditBox(font, searchBox.x() + 4, searchBox.y() + 6, searchBox.w() - 18, 12,
                Component.translatable(KEY + "search"));
        search.setBordered(false);
        search.setMaxLength(64);
        search.setHint(Component.translatable(KEY + "search").withStyle(ChatFormatting.DARK_GRAY));
        search.setValue(searchText);
        search.setResponder(value -> {
            searchText = value == null ? "" : value;
            filter();
        });
        addRenderableWidget(search);

        Rect nameBox = layout.name();
        nameField = new EditBox(font, nameBox.x() + 4, nameBox.y() + 6, nameBox.w() - 8, 12,
                Component.translatable(KEY + "name.hint"));
        nameField.setBordered(false);
        nameField.setMaxLength(NAME_LENGTH);
        nameField.setFilter(text -> text.matches("[A-Za-z0-9_]*"));
        nameField.setHint(Component.translatable(KEY + "name.hint").withStyle(ChatFormatting.DARK_GRAY));
        nameField.setValue(nameText);
        nameField.setResponder(value -> {
            nameText = value == null ? "" : value;
            if (useName != null) useName.active = !nameText.isEmpty();
        });
        addRenderableWidget(nameField);
        useName = addRenderableWidget(Button.builder(useText, button -> chooseName()).bounds(layout.use().x(), layout.use().y(),
                layout.use().w(), layout.use().h()).build());
        useName.active = !nameText.isEmpty();
        addRenderableWidget(Button.builder(dropText, button -> dropDisguise()).bounds(layout.drop().x(), layout.drop().y(),
                layout.drop().w(), layout.drop().h()).build());
        setInitialFocus(search);
        filter();
    }

    private int buttonWidth(Component label) {
        return Math.max(50, font.width(label) + 16);
    }

    private void filter() {
        shown.clear();
        SearchQuery query = SearchQuery.parse(searchText);
        for (AbstractClientPlayer player : players) {
            String name = player.getGameProfile().getName();
            if (query.matches(List.of(name, player.getDisplayName().getString()), List.of())) shown.add(player);
        }
        scroll = Mth.clamp(scroll, 0.0D, layout.maxScroll(shown.size()));
    }

    private void choosePlayer(UUID id) {
        DisguiseClient.selectPlayer(id);
        onClose();
    }

    private void chooseName() {
        if (nameText.isEmpty()) return;
        DisguiseClient.selectNickname(nameText);
        onClose();
    }

    private void dropDisguise() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null) DisguiseClient.selectPlayer(mc.player.getUUID());
        onClose();
    }

    // -- drawing: the inside, the page, then the frame and the title; the fields and buttons over them

    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.renderBackground(graphics, mouseX, mouseY, partialTick);
        HamonWindow.inside(graphics, theme, box(layout.inside()));
        renderPage(graphics, mouseX, mouseY);
        HamonWindow.frame(graphics, theme, box(layout.window()));
        HamonWindow.title(graphics, font, title, box(layout.window()));
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        hover.render(graphics, font, mouseX, mouseY);
    }

    private void renderPage(GuiGraphics graphics, int mouseX, int mouseY) {
        renderField(graphics, layout.search(), search);
        renderField(graphics, layout.name(), nameField);
        if (search != null && !search.getValue().isEmpty()) {
            RenderSystem.enableBlend();
            graphics.blit(LIFEFORM_CHOOSE, layout.clearX(), layout.search().y() + 6, 40, overClear(mouseX, mouseY) ? 120 : 112,
                    8, 7, 128, 128);
            RenderSystem.disableBlend();
        }
        Rect list = layout.list();
        int over = grip.held() ? -1 : layout.indexAt(mouseX, mouseY, scroll, shown.size());
        graphics.enableScissor(list.x(), list.y(), layout.rowRight(), list.bottom());
        for (int i = 0; i < shown.size(); i++) {
            int y = layout.cellY(i, scroll);
            if (y + DisguiseLayout.SLOT > list.y() && y < list.bottom()) {
                renderPlayer(graphics, shown.get(i), layout.cellX(i), y, i == over, mouseX, mouseY);
            }
        }
        graphics.disableScissor();
        grip.bar(layout.scrollX(), list.y(), HamonLayout.SCROLL_BAR_WIDTH, layout.viewport())
                .area(list.x(), list.y(), layout.rowRight(), list.bottom());
        grip.renderHamon(graphics, theme);
    }

    // vanilla's text field drawn whole, the borderless field inside it
    private void renderField(GuiGraphics graphics, Rect at, @Nullable EditBox field) {
        graphics.blitSprite(field != null && field.isFocused() ? TEXT_FIELD_FOCUSED : TEXT_FIELD, at.x(), at.y(), at.w(), at.h());
    }

    // the player's face in a slot, lit under the face while the mouse is on it, the name beside it; a name cut short is
    // whole in the hover box
    private void renderPlayer(GuiGraphics graphics, AbstractClientPlayer player, int x, int y, boolean over, int mouseX,
            int mouseY) {
        int inset = (DisguiseLayout.SLOT - DisguiseLayout.FACE) / 2;
        HamonWindow.slot(graphics, theme, x, y, HamonWindow.Slot.OPEN);
        if (over) HamonWindow.slotHover(graphics, theme, x, y);
        PlayerFaceRenderer.draw(graphics, player.getSkin().texture(), x + inset, y + inset, DisguiseLayout.FACE);
        String name = player.getGameProfile().getName();
        String line = PaperKit.oneLine(font, name, layout.textWidth());
        HamonWindow.text(graphics, font, theme, Component.literal(line), x + DisguiseLayout.TEXT_X,
                y + (DisguiseLayout.SLOT - 8) / 2, over ? theme.heading : theme.text);
        if (over && !line.equals(name)) {
            hover.offer(player.getUUID(), x, y, layout.columnWidth(), DisguiseLayout.SLOT, mouseX, mouseY,
                    () -> List.of(Component.literal(name)));
        }
    }

    private boolean overClear(double mouseX, double mouseY) {
        return search != null && !search.getValue().isEmpty() && mouseX >= layout.clearX() && mouseX < layout.clearX() + 8
                && mouseY >= layout.search().y() + 6 && mouseY < layout.search().y() + 13;
    }

    private static Box box(Rect rect) {
        return new Box(rect.x(), rect.y(), rect.w(), rect.h());
    }

    private void click() {
        minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F));
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        hover.cancel();
        scroll = Mth.clamp(scroll - scrollY * DisguiseLayout.PITCH, 0.0D, layout.maxScroll(shown.size()));
        return true;
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        hover.cancel();
        if (button == 0 && overClear(mouseX, mouseY)) {
            click();
            search.setValue("");
            return true;
        }
        if (grip.mouseClicked(mouseX, mouseY, button)) return true;
        if (super.mouseClicked(mouseX, mouseY, button)) return true;
        int index = button == 0 ? layout.indexAt(mouseX, mouseY, scroll, shown.size()) : -1;
        if (index >= 0) {
            click();
            choosePlayer(shown.get(index).getUUID());
            return true;
        }
        return false;
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        hover.cancel();
        return grip.mouseDragged(mouseY, button) || super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        boolean released = grip.mouseReleased(button);
        return super.mouseReleased(mouseX, mouseY, button) || released;
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        boolean typing = search != null && search.isFocused() || nameField != null && nameField.isFocused();
        if (grip.pageKey(keyCode, !typing)) return true;
        if (nameField != null && nameField.isFocused() && (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER)) {
            chooseName();
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }
}
