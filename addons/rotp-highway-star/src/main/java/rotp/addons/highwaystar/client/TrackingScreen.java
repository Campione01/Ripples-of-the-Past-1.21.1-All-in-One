package rotp.addons.highwaystar.client;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import javax.annotation.Nullable;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.systems.RenderSystem;

import rotp.core.client.ui.hamonkit.HamonLayout;
import rotp.core.client.ui.hamonkit.HamonTheme;
import rotp.core.client.ui.hamonkit.HamonThemes;
import rotp.core.client.ui.hamonkit.HamonWindow;
import rotp.core.client.ui.hamonkit.ModGroups;
import rotp.core.client.ui.utils.ScrollGrip;
import rotp.core.client.ui.utils.SearchQuery;
import rotp.core.impl.stands.goldexperience.client.LifeformSlotIcon;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.util.mc.entitysubtype.EntitySubtype;

import rotp.addons.highwaystar.entity.HighwayStarSoleEntity;
import rotp.addons.highwaystar.network.HighwayStarPayloads;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.PlayerFaceRenderer;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.EntityTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.monster.Slime;
import net.minecraft.world.entity.player.Player;

/**
 * 1.16 TrackingScreen: the creatures the user has smelled, with a name search and filters, in the Hamon window. A
 * creature's slot shows it as the Gold Experience window shows a lifeform, a player's their face; one click tracks it.
 */
public final class TrackingScreen extends Screen {
    private static final String SEARCH = "gui.highwaystar.tracking.search";
    private static final ResourceLocation TEXT_FIELD = ResourceLocation.withDefaultNamespace("widget/text_field");
    private static final ResourceLocation TEXT_FIELD_FOCUSED =
            ResourceLocation.withDefaultNamespace("widget/text_field_highlighted");
    // the filter in use: vanilla's button pressed in
    private static final ResourceLocation CHOSEN_TAB = ResourceLocation.withDefaultNamespace("widget/button_disabled");
    // 1.16's clear cross, as the Gold Experience window's search has it
    private static final ResourceLocation CLEAR = ResourceLocation.fromNamespaceAndPath("jojo_ripples",
            "textures/gui/lifeform_choose.png");
    private static final Component HINT = Component.translatable(SEARCH).withStyle(ChatFormatting.DARK_GRAY);
    private static final int FACE_INSET = (TrackingLayout.SLOT - 16) / 2;

    private final List<UUID> allValidTargets = new ArrayList<>();
    private final List<LivingEntity> shown = new ArrayList<>();
    private FilterType currentFilter = FilterType.ALL;
    private String searchText = "";
    @Nullable private EditBox searchBox;
    private HamonTheme theme = HamonThemes.neutral();
    private TrackingLayout layout = TrackingLayout.of(0, 0, FilterType.values().length, 0);
    private double scroll;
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
            scroll = Mth.clamp(amount, 0.0D, layout.maxScroll());
        }
    }, HamonLayout.MIN_THUMB);

    public TrackingScreen(List<UUID> targets) {
        super(Component.translatable("gui.highwaystar.tracking"));
        Player self = Minecraft.getInstance().player;
        UUID selfUUID = self != null ? self.getUUID() : null;
        for (UUID uuid : targets) {
            if (selfUUID == null || !uuid.equals(selfUUID)) {
                allValidTargets.add(uuid);
            }
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    protected void init() {
        theme = HamonThemes.current();
        FilterType[] modes = FilterType.values();
        layout = TrackingLayout.of(width, height, modes.length, shown.size());
        // the field itself, without its border, inside vanilla's text field drawn whole
        searchBox = new EditBox(font, layout.fieldX() + 4, layout.fieldY() + 6, layout.fieldWidth() - 18, 12,
                Component.translatable(SEARCH));
        searchBox.setBordered(false);
        searchBox.setMaxLength(64);
        searchBox.setHint(HINT);
        searchBox.setValue(searchText);
        searchBox.setResponder(value -> {
            searchText = value == null ? "" : value;
            updateFilteredList();
        });
        addRenderableWidget(searchBox);
        for (int i = 0; i < modes.length; i++) {
            addRenderableWidget(new FilterTab(layout.tabX(i), layout.tabY(), layout.tabWidth(), modes[i]));
        }
        setInitialFocus(searchBox);
        updateFilteredList();
    }

    private void updateFilteredList() {
        shown.clear();
        SearchQuery query = SearchQuery.parse(searchText);
        for (UUID uuid : allValidTargets) {
            LivingEntity entity = findEntity(uuid);
            if (entity != null && entity != Minecraft.getInstance().player
                    && matchesSearch(query, entity) && matchesFilter(entity)) {
                shown.add(entity);
            }
        }
        layout = TrackingLayout.of(width, height, FilterType.values().length, shown.size());
        scroll = Mth.clamp(scroll, 0.0D, layout.maxScroll());
    }

    private static String nameOf(LivingEntity entity) {
        return entity.hasCustomName() ? entity.getCustomName().getString() : entity.getType().getDescription().getString();
    }

    private static boolean matchesSearch(SearchQuery query, LivingEntity entity) {
        if (query.isEmpty()) {
            return true;
        }
        String id = BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()).toString();
        return query.matchesId(nameOf(entity), id, SearchQuery.modName(SearchQuery.namespace(id)),
                entity.getType().getDescription().getString().toLowerCase(Locale.ROOT));
    }

    private boolean matchesFilter(LivingEntity entity) {
        if (entity instanceof HighwayStarSoleEntity || entity instanceof StandEntity) {
            return false;
        }
        boolean undead = entity.getType().is(EntityTypeTags.UNDEAD);
        return switch (currentFilter) {
            case ALL -> true;
            case PLAYER -> entity instanceof Player;
            case ANIMAL -> entity instanceof Animal;
            case HOSTILE -> entity instanceof Monster || entity instanceof Slime || entity instanceof Mob && undead;
            case NEUTRAL -> entity instanceof Mob && !(entity instanceof Monster) && !(entity instanceof Animal)
                    && !(entity instanceof Slime) && !undead;
            case NAMED -> entity.hasCustomName();
        };
    }

    /** The world behind the window as every Hamon window draws it: vanilla's background, blurred as the player set it. */
    @Override
    public void renderBackground(GuiGraphics gui, int mouseX, int mouseY, float partialTick) {
        super.renderBackground(gui, mouseX, mouseY, partialTick);
        HamonWindow.inside(gui, theme, layout.inside());
        renderGrid(gui, mouseX, mouseY);
        renderSearchField(gui, mouseX, mouseY);
        HamonWindow.frame(gui, theme, layout.window());
        HamonWindow.title(gui, font, title, layout.window());
    }

    @Override
    public void render(GuiGraphics gui, int mouseX, int mouseY, float partialTick) {
        super.render(gui, mouseX, mouseY, partialTick);
        int hovered = grip.held() ? -1 : layout.cellAt(mouseX, mouseY, scroll);
        if (hovered >= 0 && hovered < shown.size()) {
            LivingEntity entity = shown.get(hovered);
            List<Component> lines = new ArrayList<>();
            lines.add(entity.getDisplayName());
            if (!(entity instanceof Player)) {
                String namespace = BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()).getNamespace();
                lines.add(Component.literal(ModGroups.modName(namespace)).withStyle(ChatFormatting.BLUE,
                        ChatFormatting.ITALIC));
            }
            gui.renderComponentTooltip(font, lines, mouseX, mouseY);
        }
    }

    private void renderGrid(GuiGraphics gui, int mouseX, int mouseY) {
        int hovered = grip.held() ? -1 : layout.cellAt(mouseX, mouseY, scroll);
        gui.enableScissor(layout.inside().x(), layout.top(), layout.scrollX() - 1, layout.bottom());
        for (int i = 0; i < shown.size(); i++) {
            int x = layout.cellX(i);
            int y = layout.cellY(i, scroll);
            if (y + TrackingLayout.SLOT <= layout.top() || y >= layout.bottom()) {
                continue;
            }
            HamonWindow.slot(gui, theme, x, y, HamonWindow.Slot.OPEN);
            if (i == hovered) {
                HamonWindow.slotHover(gui, theme, x, y);
            }
            drawIcon(gui, shown.get(i), x, y);
        }
        gui.disableScissor();
        grip.bar(layout.scrollX(), layout.top(), HamonLayout.SCROLL_BAR_WIDTH, layout.viewport())
                .area(layout.inside().x(), layout.top(), layout.scrollX() + HamonLayout.SCROLL_BAR_WIDTH, layout.bottom());
        grip.renderHamon(gui, theme);
    }

    // a player's face; a creature as the Gold Experience window draws a lifeform: its model, else its icon, egg or silhouette
    private void drawIcon(GuiGraphics gui, LivingEntity entity, int x, int y) {
        if (entity instanceof AbstractClientPlayer player) {
            PlayerFaceRenderer.draw(gui, player.getSkin().texture(), x + FACE_INSET, y + FACE_INSET, 16);
            return;
        }
        LifeformSlotIcon.render(gui, EntitySubtype.base(entity.getType()), entity, x, y);
    }

    // vanilla's text field drawn whole; 1.16's clear cross at its end once there is text
    private void renderSearchField(GuiGraphics gui, int mouseX, int mouseY) {
        if (searchBox == null) {
            return;
        }
        gui.blitSprite(searchBox.isFocused() ? TEXT_FIELD_FOCUSED : TEXT_FIELD, layout.fieldX(), layout.fieldY(),
                layout.fieldWidth(), TrackingLayout.CONTROL);
        // vanilla's box hides its hint while it has the keys, and this one has them from the start
        if (searchBox.isFocused() && searchBox.getValue().isEmpty()) {
            gui.drawString(font, HINT, searchBox.getX(), searchBox.getY(), 0xFFFFFFFF);
        }
        if (!searchBox.getValue().isEmpty()) {
            RenderSystem.enableBlend();
            gui.blit(CLEAR, clearX(), layout.fieldY() + 6, 40, overClear(mouseX, mouseY) ? 120 : 112, 8, 7, 128, 128);
            RenderSystem.disableBlend();
        }
    }

    private int clearX() {
        return layout.fieldX() + layout.fieldWidth() - 12;
    }

    private boolean overClear(double mouseX, double mouseY) {
        return searchBox != null && !searchBox.getValue().isEmpty() && mouseX >= clearX() && mouseX < clearX() + 8
                && mouseY >= layout.fieldY() + 6 && mouseY < layout.fieldY() + 13;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        scroll = Mth.clamp(scroll - scrollY * TrackingLayout.PITCH, 0.0D, layout.maxScroll());
        return true;
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (overClear(mouseX, mouseY) && button == InputConstants.MOUSE_BUTTON_LEFT) {
            searchBox.setValue("");
            return true;
        }
        if (grip.mouseClicked(mouseX, mouseY, button)) {
            return true;
        }
        if (super.mouseClicked(mouseX, mouseY, button)) {
            return true;
        }
        if (button != InputConstants.MOUSE_BUTTON_LEFT) {
            return false;
        }
        int at = layout.cellAt(mouseX, mouseY, scroll);
        if (at >= 0 && at < shown.size()) {
            HighwayStarPayloads.sendTrackTarget(shown.get(at).getUUID());
            Minecraft.getInstance().setScreen(null);
            return true;
        }
        return false;
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        return grip.mouseDragged(mouseY, button) || super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        boolean released = grip.mouseReleased(button);
        return super.mouseReleased(mouseX, mouseY, button) || released;
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (grip.pageKey(keyCode, searchBox == null || !searchBox.isFocused())) {
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Nullable
    private LivingEntity findEntity(UUID uuid) {
        if (minecraft == null || minecraft.level == null) {
            return null;
        }
        for (Entity entity : minecraft.level.entitiesForRendering()) {
            if (entity instanceof LivingEntity living && entity.getUUID().equals(uuid)) {
                return living;
            }
        }
        return null;
    }

    /** A filter as one of vanilla's buttons; the one in use is drawn pressed in. */
    private final class FilterTab extends AbstractButton {
        private final FilterType type;

        private FilterTab(int x, int y, int width, FilterType type) {
            super(x, y, width, TrackingLayout.CONTROL, type.name);
            this.type = type;
        }

        @Override
        public void onPress() {
            currentFilter = type;
            scroll = 0.0D;
            updateFilteredList();
        }

        @Override
        protected void renderWidget(GuiGraphics gui, int mouseX, int mouseY, float partialTick) {
            if (currentFilter != type) {
                super.renderWidget(gui, mouseX, mouseY, partialTick);
                return;
            }
            RenderSystem.enableBlend();
            RenderSystem.enableDepthTest();
            gui.blitSprite(CHOSEN_TAB, getX(), getY(), getWidth(), getHeight());
            renderString(gui, font, 0xFFFFFFFF);
        }

        @Override
        protected void updateWidgetNarration(NarrationElementOutput output) {
            defaultButtonNarrationText(output);
        }
    }

    public enum FilterType {
        ALL("gui.highwaystar.filter.all"),
        PLAYER("gui.highwaystar.filter.player"),
        ANIMAL("gui.highwaystar.filter.animal"),
        NEUTRAL("gui.highwaystar.filter.neutral"),
        HOSTILE("gui.highwaystar.filter.hostile"),
        NAMED("gui.highwaystar.filter.named");

        public final Component name;

        FilterType(String key) {
            this.name = Component.translatable(key);
        }
    }
}
