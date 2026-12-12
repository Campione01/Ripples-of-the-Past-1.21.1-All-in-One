package rotp.addons.highwaystar.client;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import javax.annotation.Nullable;

import rotp.core.client.ui.utils.ScrollGrip;
import rotp.core.client.ui.utils.SearchQuery;
import rotp.core.config.client.screen.PaperKit;
import rotp.core.powersystem.standpower.entity.StandEntity;

import rotp.addons.highwaystar.entity.HighwayStarSoleEntity;
import rotp.addons.highwaystar.network.HighwayStarPayloads;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.components.PlayerFaceRenderer;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.tags.EntityTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.monster.Slime;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.SpawnEggItem;

/** 1.16 TrackingScreen: the creatures the user has smelled, with a name search and filters, on the core's paper. */
public final class TrackingScreen extends Screen {
    private static final int PADDING = 12;
    private static final int GAP = 4;
    private static final int TILE = PaperKit.SLOT_FRAME;
    private static final int STEP = TILE + GAP;
    private static final int WHEEL_STEP = STEP;
    private static final String SEARCH = "gui.highwaystar.tracking.search";

    private final List<UUID> allValidTargets = new ArrayList<>();
    private final List<LivingEntity> shown = new ArrayList<>();
    private FilterType currentFilter = FilterType.ALL;
    private String searchText = "";
    @Nullable private PaperKit.Field searchField;
    private double scroll;
    private int left;
    private int top;
    private int windowWidth;
    private int windowHeight;
    private int columns;
    private int listTop;
    private int listBottom;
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
            return listBottom - listTop;
        }

        @Override
        public void scrollTo(double amount) {
            scroll = Mth.clamp(amount, 0.0D, maxScroll());
        }
    }, 12);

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
        windowWidth = Math.min(width - 16, 220);
        windowHeight = Math.min(height - 16, 200);
        left = (width - windowWidth) / 2;
        top = (height - windowHeight) / 2;
        int inner = windowWidth - 2 * PADDING;
        searchField = new PaperKit.Field(font, Component.translatable(SEARCH));
        searchField.setMaxLength(64);
        searchField.setHint(Component.translatable(SEARCH).withColor(PaperKit.INK_FAINT & 0xFFFFFF));
        searchField.place(left + PADDING, top + 24, inner, PaperKit.CONTROL_HEIGHT);
        searchField.setValue(searchText);
        searchField.setTooltip(Tooltip.create(Component.translatable(SEARCH + ".tip")));
        searchField.setResponder(value -> {
            searchText = value == null ? "" : value;
            updateFilteredList();
        });
        addRenderableWidget(searchField);
        FilterType[] modes = FilterType.values();
        int tabY = top + 24 + PaperKit.CONTROL_HEIGHT + GAP;
        int tabWidth = (inner - (modes.length - 1) * 2) / modes.length;
        for (int i = 0; i < modes.length; i++) {
            addRenderableWidget(new FilterTab(left + PADDING + i * (tabWidth + 2), tabY, tabWidth, modes[i]));
        }
        listTop = tabY + PaperKit.CONTROL_HEIGHT + 8;
        listBottom = top + windowHeight - PADDING;
        columns = Math.max(1, (inner - PaperKit.SCROLL_BAR_WIDTH - 2 + GAP) / STEP);
        setInitialFocus(searchField);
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
        scroll = Mth.clamp(scroll, 0.0D, maxScroll());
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

    private double maxScroll() {
        return TrackingGrid.maxScroll(shown.size(), columns, TILE, STEP, listBottom - listTop);
    }

    private int barX() {
        return left + windowWidth - 8 - PaperKit.SCROLL_BAR_WIDTH;
    }

    @Override
    public void renderBackground(GuiGraphics gui, int mouseX, int mouseY, float partialTick) {
        super.renderBackground(gui, mouseX, mouseY, partialTick);
        gui.blitSprite(PaperKit.WINDOW, left, top, windowWidth, windowHeight);
    }

    @Override
    public void render(GuiGraphics gui, int mouseX, int mouseY, float partialTick) {
        super.render(gui, mouseX, mouseY, partialTick);
        Component name = title.copy().withStyle(ChatFormatting.BOLD);
        PaperKit.text(gui, font, name, left + (windowWidth - font.width(name)) / 2, top + 9, PaperKit.INK);
        gui.fill(left + 8, listTop - 3, left + windowWidth - 8, listTop - 2, PaperKit.LINE_SOFT);
        int x0 = left + PADDING;
        int y0 = listTop - (int) scroll;
        LivingEntity hovered = null;
        gui.enableScissor(left + 8, listTop, barX() - 1, listBottom);
        for (int i = 0; i < shown.size(); i++) {
            LivingEntity entity = shown.get(i);
            int x = x0 + (i % columns) * STEP;
            int y = y0 + (i / columns) * STEP;
            if (y + TILE < listTop || y > listBottom) {
                continue;
            }
            PaperKit.slotFrame(gui, x, y);
            drawIcon(gui, entity, x + 2, y + 2);
            boolean over = mouseX >= x && mouseX < x + TILE && mouseY >= y && mouseY < y + TILE
                    && mouseY >= listTop && mouseY < listBottom && !grip.held();
            if (over) {
                gui.fill(x + 1, y + 1, x + TILE - 1, y + TILE - 1, 0x40FFFFFF);
                hovered = entity;
            }
        }
        gui.disableScissor();
        if (shown.isEmpty()) {
            PaperKit.text(gui, font, Component.translatable("gui.highwaystar.tracking.none"), x0, listTop + 4,
                    PaperKit.INK_SOFT);
        }
        double max = maxScroll();
        PaperKit.scrollShadows(gui, left + 8, listTop, barX() - 1, listBottom, scroll > 0.5D,
                max > 0 && scroll < max - 0.5D);
        grip.bar(barX(), listTop, PaperKit.SCROLL_BAR_WIDTH, listBottom - listTop)
                .area(left + 8, listTop, barX(), listBottom)
                .renderPaper(gui, mouseX, mouseY);
        if (hovered != null) {
            gui.renderTooltip(font, hovered.getDisplayName(), mouseX, mouseY);
        }
    }

    // a player's face, a creature's spawn egg, else the name's first letter
    private void drawIcon(GuiGraphics gui, LivingEntity entity, int x, int y) {
        if (entity instanceof AbstractClientPlayer player) {
            PlayerFaceRenderer.draw(gui, player.getSkin().texture(), x, y, 16);
            return;
        }
        SpawnEggItem egg = SpawnEggItem.byId(entity.getType());
        if (egg != null) {
            gui.renderItem(new ItemStack(egg), x, y);
            return;
        }
        String name = nameOf(entity);
        String letter = name.isEmpty() ? "?" : name.substring(0, 1).toUpperCase(Locale.ROOT);
        gui.drawString(font, letter, x + 8 - font.width(letter) / 2, y + 4, 0xFFFFFF, true);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        scroll = Mth.clamp(scroll - scrollY * WHEEL_STEP, 0.0D, maxScroll());
        return true;
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (grip.mouseClicked(mouseX, mouseY, button)) {
            return true;
        }
        if (super.mouseClicked(mouseX, mouseY, button)) {
            return true;
        }
        if (button != 0 || mouseY < listTop || mouseY >= listBottom) {
            return false;
        }
        int x0 = left + PADDING;
        int y0 = listTop - (int) scroll;
        for (int i = 0; i < shown.size(); i++) {
            int x = x0 + (i % columns) * STEP;
            int y = y0 + (i / columns) * STEP;
            if (mouseX >= x && mouseX < x + TILE && mouseY >= y && mouseY < y + TILE) {
                HighwayStarPayloads.sendTrackTarget(shown.get(i).getUUID());
                Minecraft.getInstance().setScreen(null);
                return true;
            }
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
        if (grip.pageKey(keyCode, searchField == null || !searchField.isFocused())) {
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

    /** A filter; the one in use is drawn pressed in. */
    private final class FilterTab extends AbstractButton {
        private final FilterType type;

        private FilterTab(int x, int y, int width, FilterType type) {
            super(x, y, width, PaperKit.CONTROL_HEIGHT, type.name);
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
            boolean chosen = currentFilter == type;
            PaperKit.pressable(gui, getX(), getY(), width, height,
                    chosen ? PaperKit.Press.SUNKEN : PaperKit.Press.RAISED, isHoveredOrFocused() && !chosen);
            String label = PaperKit.oneLine(font, getMessage().getString(), width - 4);
            PaperKit.text(gui, font, Component.literal(label), getX() + (width - font.width(label)) / 2,
                    getY() + (height - 8) / 2, chosen ? PaperKit.ACCENT : PaperKit.INK);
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
