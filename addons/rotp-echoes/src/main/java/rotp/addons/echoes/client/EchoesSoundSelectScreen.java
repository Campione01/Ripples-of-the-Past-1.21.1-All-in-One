package rotp.addons.echoes.client;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Consumer;

import javax.annotation.Nullable;

import org.lwjgl.glfw.GLFW;

import com.mojang.blaze3d.systems.RenderSystem;

import rotp.addons.echoes.RotpEchoes;
import rotp.addons.echoes.client.EchoesSoundIndex.Filter;
import rotp.addons.echoes.client.EchoesSoundIndex.Row;
import rotp.addons.echoes.network.EchoesSoundPayloads;
import rotp.addons.echoes.state.EchoesSoundService;
import rotp.core.client.ui.hamonkit.HamonLayout;
import rotp.core.client.ui.hamonkit.HamonLayout.Box;
import rotp.core.client.ui.hamonkit.HamonTheme;
import rotp.core.client.ui.hamonkit.HamonThemes;
import rotp.core.client.ui.hamonkit.HamonWindow;
import rotp.core.client.ui.hamonkit.ModGroups;
import rotp.core.client.ui.utils.ScrollGrip;
import rotp.core.client.ui.utils.SearchQuery;
import rotp.core.config.client.screen.PaperKit;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.narration.NarratedElementType;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.sounds.WeighedSoundEvents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * R772 F11: ACT1's sound picker (the master's SoundSelectScreen, SoundSelectListScreen, SoundList, SoundEntry,
 * SoundIcon and SoundRenameScreen) in the Hamon window: every registered sound under its mod's heading, each with its
 * mob's icon and its name (the player's own, else its subtitle), the sound in force in the heading colour; the search
 * over the list, the filters and "Clear Sound" at the right. The list is built once when the window opens. A click on a
 * name chooses it; the star at a row's left keeps it in the Favourites (the master kept that filter with no way to fill
 * it), the pen at its right renames it. The keyboard lights a row with Up and Down and chooses it with Enter; Tab reaches
 * the lit row's star and pen after the search.
 */
public final class EchoesSoundSelectScreen extends Screen {
    private static final ResourceLocation TEXT_FIELD = ResourceLocation.withDefaultNamespace("widget/text_field");
    private static final ResourceLocation TEXT_FIELD_FOCUSED =
            ResourceLocation.withDefaultNamespace("widget/text_field_highlighted");
    // 1.16's clear cross, as the Gold Experience window's search has it
    private static final ResourceLocation CLEAR = ResourceLocation.fromNamespaceAndPath("jojo_ripples",
            "textures/gui/lifeform_choose.png");
    private static final String STAR_ON = "★";
    private static final String STAR_OFF = "☆";
    private static final String PEN = "✎";
    /** The mods the player folded (true) or opened (false) this session; the others follow the list's length. */
    private static final Map<String, Boolean> FOLDS = new HashMap<>();
    private static final Map<ResourceLocation, Optional<ResourceLocation>> ICONS = new HashMap<>();
    private static final Map<String, String> ICON_ALIASES = Map.of(
            "mooshroom", "red_mooshroom",
            "horse", "horse_white",
            "parrot", "parrot_red_blue",
            "tropical_fish", "tropical_a",
            "ender_dragon", "dragon",
            "turtle", "big_sea_turtle",
            "polar_bear", "polarbear",
            "snow_golem", "snowman");
    private static String savedSearch = "";
    private static Filter savedFilter = Filter.ALL;

    private final List<Button> filterButtons = new ArrayList<>();
    private final EchoesSoundIndex index;
    private int knownChanges = EchoesSoundClient.changesFromServer();
    private HamonTheme theme = HamonThemes.neutral();
    private EchoesSoundLayout layout = EchoesSoundLayout.of(0, 0, 0);
    private List<Row> rows = List.of();
    @Nullable
    private EditBox searchBox;
    @Nullable
    private KeyTarget favoriteKey;
    @Nullable
    private KeyTarget renameKey;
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
            return layout.maxScroll();
        }

        @Override
        public double viewport() {
            return layout.viewport();
        }

        @Override
        public void scrollTo(double amount) {
            scroll = Mth.clamp(amount, 0, layout.maxScroll());
            followScroll();
        }
    }, HamonLayout.MIN_THUMB);

    public EchoesSoundSelectScreen() {
        super(Component.translatable("rotp_echoes.message.sound_select_title"));
        index = EchoesSoundIndex.of(BuiltInRegistries.SOUND_EVENT.keySet(), id -> displayName(id).getString(),
                ModGroups::modName);
    }

    public static void openWindowOnClick(LivingEntity user) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen == null && mc.player != null && user == mc.player) {
            mc.setScreen(new EchoesSoundSelectScreen());
        }
    }

    @Override
    protected void init() {
        theme = HamonThemes.current();
        layout = EchoesSoundLayout.of(width, height, rows.size());
        // added in the order Tab goes through them: the search first
        searchBox = new EditBox(font, layout.listX() + 4, layout.fieldY() + 6, layout.fieldWidth() - 18, 12,
                Component.translatable("rotp_echoes.message.sound_select_search"));
        searchBox.setBordered(false);
        searchBox.setHint(Component.translatable("rotp_echoes.message.sound_select_search")
                .withStyle(ChatFormatting.DARK_GRAY));
        searchBox.setValue(savedSearch);
        searchBox.setResponder(value -> {
            savedSearch = value;
            refresh();
        });
        addRenderableWidget(searchBox);
        // the lit row's star and pen for the keyboard (Tab, then Enter or Space); the mouse has them on the row
        favoriteKey = addRenderableWidget(new KeyTarget(Component.translatable(Filter.FAVORITES.translationKey()),
                () -> litSound(this::toggleFavorite)));
        renameKey = addRenderableWidget(new KeyTarget(
                Component.translatable("rotp_echoes.message.sound_select.rename_title"),
                () -> litSound(id -> minecraft.setScreen(new RenameScreen(id, this)))));
        filterButtons.clear();
        Filter[] filters = Filter.values();
        for (int i = 0; i < filters.length; i++) {
            Filter filter = filters[i];
            filterButtons.add(addRenderableWidget(Button.builder(Component.translatable(filter.translationKey()), b -> {
                        savedFilter = filter;
                        refresh();
                    })
                    .bounds(layout.filterX(), layout.filterY(i), layout.filterWidth(), EchoesSoundLayout.CONTROL)
                    .build()));
        }
        addRenderableWidget(Button.builder(Component.translatable("rotp_echoes.message.sound_select_clear"), b -> {
                    PacketDistributor.sendToServer(new EchoesSoundPayloads.Select(""));
                    onClose();
                })
                .bounds(layout.filterX(), layout.clearY(), layout.filterWidth(), EchoesSoundLayout.CONTROL).build());
        refresh();
    }

    @Override
    public void tick() {
        if (knownChanges != EchoesSoundClient.changesFromServer()) {
            knownChanges = EchoesSoundClient.changesFromServer();
            index.renamedAny();
            refresh();
        }
    }

    private void refresh() {
        for (int i = 0; i < filterButtons.size(); i++) {
            filterButtons.get(i).active = Filter.values()[i] != savedFilter;
        }
        rows = index.rows(savedFilter, EchoesSoundClient::isFavorite, SearchQuery.parse(savedSearch), FOLDS);
        layout = EchoesSoundLayout.of(width, height, rows.size());
        scroll = Mth.clamp(scroll, 0, layout.maxScroll());
        if (cursor >= rows.size()) {
            cursor = -1;
        }
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        if (mouseX != lastMouseX || mouseY != lastMouseY) {
            lastMouseX = mouseX;
            lastMouseY = mouseY;
            keysMoved = false;
            cursor = layout.row(mouseX, mouseY, scroll);
        }
        boolean onSound = cursor >= 0 && cursor < rows.size() && !rows.get(cursor).heading();
        if (favoriteKey != null && renameKey != null) {
            favoriteKey.active = onSound;
            renameKey.active = onSound;
        }
        super.render(graphics, mouseX, mouseY, partialTick);
        renderTooltip(graphics, mouseX, mouseY);
    }

    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.renderBackground(graphics, mouseX, mouseY, partialTick);
        HamonWindow.inside(graphics, theme, layout.inside());
        renderRows(graphics, mouseX);
        renderSearchField(graphics, mouseX, mouseY);
        HamonWindow.frame(graphics, theme, layout.window());
        HamonWindow.title(graphics, font, title, layout.window());
    }

    private void renderRows(GuiGraphics graphics, int mouseX) {
        int left = layout.listX();
        int right = layout.rowRight();
        ResourceLocation inForce = EchoesSoundClient.sound();
        graphics.enableScissor(layout.inside().x(), layout.listTop(), layout.scrollX() - 1, layout.listBottom());
        for (int i = Math.max(0, (int) (scroll / EchoesSoundLayout.PITCH)); i < rows.size(); i++) {
            int y = layout.rowY(i, scroll);
            if (y >= layout.listBottom()) {
                break;
            }
            Row row = rows.get(i);
            boolean hovered = i == cursor;
            int textY = y + 2;
            if (row.heading()) {
                String sign = row.folded() ? "+" : "-";
                HamonWindow.text(graphics, font, theme, Component.literal(sign), left + 2, textY,
                        hovered ? theme.heading : theme.soft);
                String name = PaperKit.oneLine(font, row.modName(), right - left - EchoesSoundLayout.STAR);
                HamonWindow.text(graphics, font, theme, Component.literal(name), left + EchoesSoundLayout.STAR, textY,
                        theme.heading);
                continue;
            }
            ResourceLocation id = row.sound();
            int nameX = left + EchoesSoundLayout.NAME_X;
            if (hovered) {
                graphics.fill(nameX - 2, y, right, y + EchoesSoundLayout.PITCH - 1, 0xFF000000 | theme.selectionOutline);
                graphics.fill(nameX - 1, y + 1, right - 1, y + EchoesSoundLayout.PITCH - 2, 0xFF000000 | theme.selectionFill);
            }
            boolean favorite = EchoesSoundClient.isFavorite(id);
            if (favorite || hovered) {
                boolean keyed = hovered && favoriteKey != null && favoriteKey.isFocused();
                HamonWindow.text(graphics, font, theme, Component.literal(favorite ? STAR_ON : STAR_OFF), left, textY,
                        keyed ? theme.heading : favorite ? theme.wait : theme.soft);
            }
            ResourceLocation texture = icon(id);
            if (texture != null) {
                RenderSystem.enableBlend();
                graphics.blit(texture, left + EchoesSoundLayout.STAR + 1, y + 2, EchoesSoundLayout.ICON,
                        EchoesSoundLayout.ICON, 0.0F, 0.0F, 16, 16, 16, 16);
                RenderSystem.disableBlend();
            }
            int nameRoom = (hovered ? right - EchoesSoundLayout.PEN : right) - nameX - 2;
            String name = PaperKit.oneLine(font, index.shownName(id), nameRoom);
            HamonWindow.text(graphics, font, theme, Component.literal(name), nameX, textY,
                    id.equals(inForce) ? theme.heading : theme.text);
            if (hovered) {
                HamonWindow.text(graphics, font, theme, Component.literal(PEN), right - EchoesSoundLayout.PEN, textY,
                        layout.overPen(mouseX) && !keysMoved || renameKey != null && renameKey.isFocused()
                                ? theme.heading : theme.soft);
            }
        }
        graphics.disableScissor();
        grip.bar(layout.scrollX(), layout.listTop(), HamonLayout.SCROLL_BAR_WIDTH, layout.viewport())
                .area(left, layout.listTop(), layout.listRight(), layout.listBottom());
        grip.renderHamon(graphics, theme);
    }

    // vanilla's text field drawn whole; the field itself, without its border, inside it; 1.16's clear cross at its end
    private void renderSearchField(GuiGraphics graphics, int mouseX, int mouseY) {
        if (searchBox == null) {
            return;
        }
        graphics.blitSprite(searchBox.isFocused() ? TEXT_FIELD_FOCUSED : TEXT_FIELD, layout.listX(), layout.fieldY(),
                layout.fieldWidth(), EchoesSoundLayout.CONTROL);
        if (!searchBox.getValue().isEmpty()) {
            RenderSystem.enableBlend();
            graphics.blit(CLEAR, clearX(), layout.fieldY() + 6, 40, overClear(mouseX, mouseY) ? 120 : 112, 8, 7, 128, 128);
            RenderSystem.disableBlend();
        }
    }

    private int clearX() {
        return layout.listX() + layout.fieldWidth() - 12;
    }

    private boolean overClear(double mouseX, double mouseY) {
        return searchBox != null && !searchBox.getValue().isEmpty() && mouseX >= clearX() && mouseX < clearX() + 8
                && mouseY >= layout.fieldY() + 6 && mouseY < layout.fieldY() + 13;
    }

    private void renderTooltip(GuiGraphics graphics, int mouseX, int mouseY) {
        if (keysMoved || grip.held() || cursor < 0 || cursor >= rows.size() || rows.get(cursor).heading()) {
            return;
        }
        ResourceLocation id = rows.get(cursor).sound();
        if (layout.overStar(mouseX)) {
            graphics.renderTooltip(font, Component.translatable(Filter.FAVORITES.translationKey()), mouseX, mouseY);
        }
        else if (layout.overPen(mouseX)) {
            graphics.renderTooltip(font, Component.translatable("rotp_echoes.message.sound_select.rename_title"),
                    mouseX, mouseY);
        }
        else if (mouseX >= layout.listX() + EchoesSoundLayout.NAME_X) {
            // a name cut short by the row shows whole
            String name = index.shownName(id);
            int room = layout.rowRight() - EchoesSoundLayout.PEN - layout.listX() - EchoesSoundLayout.NAME_X - 2;
            if (font.width(name) > room) {
                graphics.renderTooltip(font, Component.literal(name), mouseX, mouseY);
            }
        }
    }

    @Override
    protected void updateNarrationState(NarrationElementOutput output) {
        super.updateNarrationState(output);
        if (cursor >= 0 && cursor < rows.size()) {
            // a level below the focused widget's, so neither replaces the other
            NarrationElementOutput row = output.nest().nest();
            row.add(NarratedElementType.TITLE, EchoesNarration.soundRow(rows.get(cursor), index::shownName));
            row.add(NarratedElementType.POSITION, EchoesNarration.position(cursor, rows.size()));
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (overClear(mouseX, mouseY) && button == GLFW.GLFW_MOUSE_BUTTON_LEFT) {
            playClick();
            searchBox.setValue("");
            return true;
        }
        if (ScrollGrip.clicked(mouseX, mouseY, button, grip)) {
            return true;
        }
        int at = layout.row(mouseX, mouseY, scroll);
        if (at >= 0 && button == GLFW.GLFW_MOUSE_BUTTON_LEFT) {
            cursor = at;
            Row row = rows.get(at);
            playClick();
            if (row.heading()) {
                fold(row);
            }
            else if (layout.overStar(mouseX)) {
                toggleFavorite(row.sound());
            }
            else if (layout.overPen(mouseX)) {
                minecraft.setScreen(new RenameScreen(row.sound(), this));
            }
            else {
                choose(row.sound());
            }
            return true;
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (grip.over(mouseX, mouseY)) {
            scroll = Mth.clamp(scroll - scrollY * EchoesSoundLayout.WHEEL_ROWS * EchoesSoundLayout.PITCH, 0,
                    layout.maxScroll());
            // the wheel is the mouse's: the row under it is lit
            keysMoved = false;
            cursor = layout.row(mouseX, mouseY, scroll);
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
        if ((keyCode == GLFW.GLFW_KEY_UP || keyCode == GLFW.GLFW_KEY_DOWN) && !rows.isEmpty()) {
            boolean down = keyCode == GLFW.GLFW_KEY_DOWN;
            // walking the rows takes the keys from a focused button, so Enter goes to the lit row
            if (getFocused() instanceof AbstractButton) {
                setFocused(searchBox);
            }
            cursor = cursor < 0 ? (down ? 0 : rows.size() - 1) : Math.floorMod(cursor + (down ? 1 : -1), rows.size());
            keysMoved = true;
            scroll = layout.reveal(cursor, scroll);
            return true;
        }
        if ((keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) && cursor >= 0
                && cursor < rows.size() && !(getFocused() instanceof AbstractButton)) {
            playClick();
            Row row = rows.get(cursor);
            if (row.heading()) {
                fold(row);
            }
            else {
                choose(row.sound());
            }
            return true;
        }
        // Page Up / Page Down turn the list's pages even from the search; Home and End stay the field's while it has the keys
        if (grip.pageKey(keyCode, !typing)) {
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    // the lit row follows the list: the one under the mouse while the mouse leads, else it is kept in sight
    private void followScroll() {
        cursor = keysMoved ? layout.inView(cursor, scroll) : layout.row(lastMouseX, lastMouseY, scroll);
    }

    private void litSound(Consumer<ResourceLocation> action) {
        if (cursor >= 0 && cursor < rows.size() && !rows.get(cursor).heading()) {
            action.accept(rows.get(cursor).sound());
        }
    }

    private void playClick() {
        if (minecraft != null) {
            minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F));
        }
    }

    private void fold(Row heading) {
        FOLDS.put(heading.namespace(), !heading.folded());
        refresh();
    }

    private void toggleFavorite(ResourceLocation id) {
        boolean now = !EchoesSoundClient.isFavorite(id);
        PacketDistributor.sendToServer(new EchoesSoundPayloads.Favorite(id.toString(), now));
        EchoesSoundClient.putFavorite(id, now);
        if (savedFilter == Filter.FAVORITES) {
            refresh();
        }
    }

    private void choose(ResourceLocation id) {
        PacketDistributor.sendToServer(new EchoesSoundPayloads.Select(id.toString()));
        onClose();
    }

    static Component displayName(ResourceLocation id) {
        String own = EchoesSoundClient.name(id);
        if (own != null && !own.isEmpty()) {
            return Component.literal(own);
        }
        return defaultName(id);
    }

    /**
     * The name a sound has without the player's own: its subtitle, else its mob and its last word, as the master named
     * Minecraft's sounds. A mod's sound is also found by the subtitle its mod gave it under any key, its mob by its mod's
     * name for it, and with neither it is named by the words of its id.
     */
    static Component defaultName(ResourceLocation id) {
        boolean minecraft = ModGroups.MINECRAFT.equals(id.getNamespace());
        // a mod's sound by its own subtitle first: its path can be a Minecraft sound's, whose subtitle is not its own
        if (!minecraft) {
            WeighedSoundEvents events = Minecraft.getInstance().getSoundManager().getSoundEvent(id);
            Component own = events != null ? events.getSubtitle() : null;
            if (own != null) {
                return own;
            }
        }
        String subtitle = "subtitles." + id.getPath().replace('/', '.');
        if (I18n.exists(subtitle)) {
            return Component.translatable(subtitle);
        }
        String[] parts = id.getPath().split("\\.");
        if (parts.length >= 3) {
            String mob = mobName(id.getNamespace(), parts[1]);
            if (mob != null || minecraft) {
                return Component.literal((mob != null ? mob : parts[1]) + " - " + parts[parts.length - 1]);
            }
        }
        if (!minecraft) {
            return Component.literal(ModGroups.title(id.getPath()));
        }
        return Component.literal(parts.length == 2 ? parts[0] + " - " + parts[1] : id.getPath());
    }

    @Nullable
    private static String mobName(String namespace, String word) {
        for (String key : List.of("entity." + namespace + "." + word, "entity.minecraft." + word)) {
            if (I18n.exists(key)) {
                return I18n.get(key);
            }
        }
        return null;
    }

    /** Resource packs can add or take away icons: they are looked up again. */
    public static void forgetIcons(ResourceManager resources) {
        ICONS.clear();
    }

    // master SoundIcon: the mob's icon by the sound's second (and third) word, with a few renamed mobs
    @Nullable
    private static ResourceLocation icon(ResourceLocation id) {
        return ICONS.computeIfAbsent(id, key -> {
            String[] parts = key.getPath().split("\\.");
            if (parts.length < 2) {
                return Optional.empty();
            }
            List<String> names = new ArrayList<>();
            if (parts.length >= 3) {
                names.add(parts[1] + "_" + parts[2]);
            }
            names.add(parts[1]);
            String alias = ICON_ALIASES.get(names.get(0));
            names.add(alias != null ? alias : ICON_ALIASES.getOrDefault(parts[1], parts[1]));
            for (String name : names) {
                ResourceLocation texture = RotpEchoes.id("textures/entity_icon/" + name + ".png");
                if (Minecraft.getInstance().getResourceManager().getResource(texture).isPresent()) {
                    return Optional.of(texture);
                }
            }
            return Optional.empty();
        }).orElse(null);
    }

    /** A focusable control with nothing of its own to draw: the screen draws what it stands for. */
    private static final class KeyTarget extends AbstractButton {
        private final Runnable press;

        KeyTarget(Component message, Runnable press) {
            super(0, 0, 0, 0, message);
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

    /**
     * master SoundRenameScreen in a small Hamon window: the sound's own name above the field; an empty name drops the
     * player's.
     */
    private static final class RenameScreen extends Screen {
        private final ResourceLocation id;
        private final EchoesSoundSelectScreen parent;
        private HamonTheme theme = HamonThemes.neutral();
        private Box window = EchoesSoundLayout.renameWindow(0, 0);
        private EditBox field;

        RenameScreen(ResourceLocation id, EchoesSoundSelectScreen parent) {
            super(Component.translatable("rotp_echoes.message.sound_select.rename_title"));
            this.id = id;
            this.parent = parent;
        }

        @Override
        protected void init() {
            theme = parent.theme;
            window = EchoesSoundLayout.renameWindow(width, height);
            Box inside = window.inside();
            int x = inside.x() + EchoesSoundLayout.PAD;
            int w = inside.width() - 2 * EchoesSoundLayout.PAD;
            field = new EditBox(font, x, inside.y() + 16, w, EchoesSoundLayout.CONTROL,
                    Component.translatable("rotp_echoes.message.sound_select.rename_hint"));
            field.setMaxLength(EchoesSoundService.MAX_NAME_LENGTH);
            field.setHint(Component.translatable("rotp_echoes.message.sound_select.rename_hint"));
            // a resize builds the field again: what was typed stays
            String current = field != null ? field.getValue() : EchoesSoundClient.name(id);
            if (current != null) {
                field.setValue(current);
            }
            addRenderableWidget(field);
            setInitialFocus(field);
            int half = (w - 4) / 2;
            int buttonY = inside.y() + 40;
            addRenderableWidget(Button.builder(Component.translatable("rotp_echoes.message.sound_select.rename_confirm"),
                    b -> {
                        PacketDistributor.sendToServer(new EchoesSoundPayloads.Rename(id.toString(), field.getValue()));
                        EchoesSoundClient.putName(id, field.getValue());
                        parent.index.renamed(id);
                        onClose();
                    }).bounds(x, buttonY, half, EchoesSoundLayout.CONTROL).build());
            addRenderableWidget(Button.builder(Component.translatable("rotp_echoes.message.sound_select.rename_cancel"),
                    b -> onClose()).bounds(x + w - half, buttonY, half, EchoesSoundLayout.CONTROL).build());
        }

        @Override
        public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
            super.renderBackground(graphics, mouseX, mouseY, partialTick);
            Box inside = window.inside();
            HamonWindow.inside(graphics, theme, inside);
            int x = inside.x() + EchoesSoundLayout.PAD;
            String name = PaperKit.oneLine(font, defaultName(id).getString(), inside.width() - 2 * EchoesSoundLayout.PAD);
            HamonWindow.text(graphics, font, theme, Component.literal(name), x, inside.y() + 5, theme.soft);
            HamonWindow.frame(graphics, theme, window);
            HamonWindow.title(graphics, font, title, window);
        }

        @Override
        public void onClose() {
            minecraft.setScreen(parent);
        }

        @Override
        public boolean isPauseScreen() {
            return false;
        }
    }
}
