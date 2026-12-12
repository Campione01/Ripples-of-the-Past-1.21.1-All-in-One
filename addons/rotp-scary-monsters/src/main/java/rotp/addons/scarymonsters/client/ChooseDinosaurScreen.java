package rotp.addons.scarymonsters.client;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import javax.annotation.Nullable;

import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import net.neoforged.neoforge.network.PacketDistributor;
import rotp.addons.scarymonsters.ScaryMonstersAddon;
import rotp.addons.scarymonsters.entity.ScaryDinosaurType;
import rotp.addons.scarymonsters.kind.DinosaurKind;
import rotp.addons.scarymonsters.kind.DinosaurKind.Body;
import rotp.addons.scarymonsters.kind.DinosaurKind.KindList;
import rotp.addons.scarymonsters.kind.DinosaurKindRules;
import rotp.addons.scarymonsters.kind.DinosaurKinds;
import rotp.addons.scarymonsters.network.ChooseDinosaurPayload;
import rotp.addons.scarymonsters.network.MakeDinosaurCostsPayload;
import rotp.addons.scarymonsters.skill.CostClass;
import rotp.addons.scarymonsters.skill.MakeDinosaurCosts;
import rotp.addons.scarymonsters.state.DinosaurChoices;
import rotp.core.client.ui.utils.ScrollGrip;
import rotp.core.client.ui.utils.SearchQuery;
import rotp.core.config.client.screen.PaperKit;

/**
 * Choose Dinosaur (owner: 轉化種類可在同體型中選擇): for creatures and for objects, and for walking, flying and swimming
 * sources apart, one kind per size class that Make Dinosaur turns a source into - any kind of that size, of any family -
 * or Random, a kind of the source's own family, which every slot starts on. On paper like Gold Experience's Choose
 * Lifeform, with its search (mod: words) and the paper bar to drag and page. Done sends only the slots changed here
 * (DinosaurPanelRules.changedSlots); the others follow the server's answers while the page is open. A family tab with a
 * kind chosen carries a dot; under Objects the swimming sources are boats.
 */
public final class ChooseDinosaurScreen extends Screen {
    private static final String TEXT = "scary_monsters.choose_dinosaur.";
    static final String SEARCH = "scary_monsters.search";
    private static final int CELL_WIDTH = 52;
    private static final int CELL_HEIGHT = 50;
    private static final int PORTRAIT = 30;
    private static final int SECTION_HEADER = 14;
    private static final int GAP = 4;
    private static final int WHEEL_STEP = 18;
    private static KindList shownList = KindList.LIVING;
    private static Body shownFamily = Body.GROUND;
    // kept while the game runs, as the Gold Experience picker keeps its search
    private static String searchText = "";

    private final Map<KindList, Map<ScaryDinosaurType, Map<Body, ResourceLocation>>> picked = new EnumMap<>(KindList.class);
    private final Set<Slot> touched = new LinkedHashSet<>();
    private int buttonsLeft;
    private final List<Cell> cells = new ArrayList<>();
    private final Map<ScaryDinosaurType, Integer> sectionY = new EnumMap<>(ScaryDinosaurType.class);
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
    }, 18);
    private int left;
    private int top;
    private int windowWidth;
    private int windowHeight;
    private int listTop;
    private int listBottom;
    private double scroll;
    private int contentHeight;
    @Nullable private PaperKit.Field search;
    @Nullable private PaperKit.Action clearSearch;

    public ChooseDinosaurScreen() {
        super(Component.translatable("scary_monsters.ability.choose_dinosaur"));
        DinosaurChoices choices = choices();
        for (KindList list : KindList.values()) {
            Map<ScaryDinosaurType, Map<Body, ResourceLocation>> bySize = new EnumMap<>(ScaryDinosaurType.class);
            for (ScaryDinosaurType size : ScaryDinosaurType.values()) {
                Map<Body, ResourceLocation> byFamily = new EnumMap<>(Body.class);
                for (Body family : Body.values()) {
                    ResourceLocation kind = choices != null ? choices.get(list, size, family) : null;
                    if (kind != null) byFamily.put(family, kind);
                }
                bySize.put(size, byFamily);
            }
            picked.put(list, bySize);
        }
    }

    public static void open() {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.screen == null) minecraft.setScreen(new ChooseDinosaurScreen());
    }

    @Nullable
    private static DinosaurChoices choices() {
        Minecraft minecraft = Minecraft.getInstance();
        return minecraft.player != null ? minecraft.player.getData(ScaryMonstersAddon.CHOICES) : null;
    }

    @Override
    protected void init() {
        windowWidth = Math.min(width - 16, 6 * (CELL_WIDTH + GAP) + 28 + PaperKit.SCROLL_BAR_WIDTH);
        windowHeight = Math.min(height - 16, 340);
        left = (width - windowWidth) / 2;
        top = (height - windowHeight) / 2;
        int tabY = top + 24;
        int listTabWidth = (windowWidth - 24 - GAP) / 2;
        addRenderableWidget(new ListTab(left + 12, tabY, listTabWidth, KindList.LIVING));
        addRenderableWidget(new ListTab(left + 12 + listTabWidth + GAP, tabY, listTabWidth, KindList.OBJECT));
        int familyY = tabY + PaperKit.CONTROL_HEIGHT + GAP;
        int familyTabWidth = (windowWidth - 24 - 2 * GAP) / 3;
        for (Body family : Body.values()) {
            addRenderableWidget(new FamilyTab(left + 12 + family.ordinal() * (familyTabWidth + GAP), familyY,
                    familyTabWidth, family));
        }
        int searchY = familyY + PaperKit.CONTROL_HEIGHT + GAP;
        int clearX = left + windowWidth - 12 - PaperKit.CONTROL_HEIGHT;
        search = new PaperKit.Field(font, Component.translatable(SEARCH));
        search.setMaxLength(80);
        search.setHint(Component.translatable(SEARCH).withColor(PaperKit.INK_FAINT & 0xFFFFFF));
        search.place(left + 12, searchY, clearX - GAP - left - 12, PaperKit.CONTROL_HEIGHT);
        search.setValue(searchText);
        search.setTooltip(Tooltip.create(Component.translatable(SEARCH + ".tip")));
        search.setResponder(this::searched);
        addRenderableWidget(search);
        clearSearch = addRenderableWidget(new PaperKit.Action(clearX, searchY, PaperKit.CONTROL_HEIGHT,
                PaperKit.CONTROL_HEIGHT, Component.literal("×"), () -> {
                    if (search != null) search.setValue("");
                }));
        clearSearch.setTooltip(Tooltip.create(Component.translatable(SEARCH + ".clear")));
        clearSearch.active = !searchText.isEmpty();
        listTop = searchY + PaperKit.CONTROL_HEIGHT + 6;
        listBottom = top + windowHeight - PaperKit.CONTROL_HEIGHT - 14;
        int buttonsY = top + windowHeight - PaperKit.CONTROL_HEIGHT - 8;
        int buttonWidth = Math.max(60, font.width(CommonComponents.GUI_DONE) + 16);
        addRenderableWidget(new PaperKit.Action(left + windowWidth - 12 - buttonWidth, buttonsY, buttonWidth,
                PaperKit.CONTROL_HEIGHT, CommonComponents.GUI_DONE, this::done));
        buttonsLeft = left + windowWidth - 12 - 2 * buttonWidth - GAP;
        addRenderableWidget(new PaperKit.Action(buttonsLeft, buttonsY, buttonWidth,
                PaperKit.CONTROL_HEIGHT, CommonComponents.GUI_CANCEL, this::onClose));
        layoutCells();
    }

    private void searched(String value) {
        searchText = value;
        scroll = 0.0D;
        layoutCells();
        if (clearSearch != null) clearSearch.active = !value.isEmpty();
    }

    /** The shown list's cells by size: Random first while nothing is searched, then the kinds the search shows. */
    private void layoutCells() {
        cells.clear();
        sectionY.clear();
        SearchQuery query = SearchQuery.parse(searchText);
        List<DinosaurKind> kinds = DinosaurKinds.all(true);
        int perRow = Math.max(1, (windowWidth - 24 - PaperKit.SCROLL_BAR_WIDTH - 2 + GAP) / (CELL_WIDTH + GAP));
        int y = 0;
        for (ScaryDinosaurType size : ScaryDinosaurType.values()) {
            List<DinosaurKind> row = new ArrayList<>();
            if (DinosaurPanelRules.showsRandom(query)) row.add(null);
            for (DinosaurKind kind : DinosaurKindRules.choices(kinds, shownList, size)) {
                if (DinosaurPanelRules.shows(query, Component.translatable(kind.translationKey()).getString(),
                        kind.id().toString())) {
                    row.add(kind);
                }
            }
            if (row.isEmpty()) continue;
            sectionY.put(size, y);
            y += SECTION_HEADER;
            for (int index = 0; index < row.size(); index++) {
                int column = index % perRow;
                if (index > 0 && column == 0) y += CELL_HEIGHT + GAP;
                cells.add(new Cell(size, row.get(index), column * (CELL_WIDTH + GAP), y));
            }
            y += CELL_HEIGHT + GAP + 2;
        }
        contentHeight = y;
        scroll = Mth.clamp(scroll, 0.0D, maxScroll());
    }

    private double maxScroll() {
        return DinosaurPanelRules.maxScroll(contentHeight, listBottom - listTop);
    }

    private int barX() {
        return left + windowWidth - 8 - PaperKit.SCROLL_BAR_WIDTH;
    }

    private Map<Body, ResourceLocation> slot(KindList list, ScaryDinosaurType size) {
        return picked.get(list).get(size);
    }

    /** A slot of the choices: the list, the size class and the family of the sources. */
    private record Slot(KindList list, ScaryDinosaurType size, Body family) {}

    private Map<Slot, ResourceLocation> changes() {
        DinosaurChoices choices = choices();
        Map<Slot, ResourceLocation> staged = new HashMap<>();
        for (Slot slot : touched) staged.put(slot, slot(slot.list(), slot.size()).get(slot.family()));
        return DinosaurPanelRules.changedSlots(staged, touched,
                slot -> choices == null ? null : choices.get(slot.list(), slot.size(), slot.family()));
    }

    private void done() {
        DinosaurChoices choices = choices();
        changes().forEach((slot, kind) -> {
            PacketDistributor.sendToServer(new ChooseDinosaurPayload(slot.list(), slot.size(), slot.family(), kind));
            if (choices != null) choices.set(slot.list(), slot.size(), slot.family(), kind);
        });
        onClose();
    }

    /** The slots not changed here show what the server holds now, a late answer to an earlier page too. */
    @Override
    public void tick() {
        super.tick();
        DinosaurChoices choices = choices();
        if (choices == null) return;
        for (KindList list : KindList.values()) {
            for (ScaryDinosaurType size : ScaryDinosaurType.values()) {
                for (Body family : Body.values()) {
                    if (touched.contains(new Slot(list, size, family))) continue;
                    ResourceLocation held = choices.get(list, size, family);
                    if (held != null) slot(list, size).put(family, held);
                    else slot(list, size).remove(family);
                }
            }
        }
    }

    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.renderBackground(graphics, mouseX, mouseY, partialTick);
        graphics.blitSprite(PaperKit.WINDOW, left, top, windowWidth, windowHeight);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        Component name = title.copy().withStyle(ChatFormatting.BOLD);
        PaperKit.text(graphics, font, name, left + (windowWidth - font.width(name)) / 2, top + 9, PaperKit.INK);
        graphics.fill(left + 8, listTop - 3, left + windowWidth - 8, listTop - 2, PaperKit.LINE_SOFT);
        graphics.fill(left + 8, listBottom + 2, left + windowWidth - 8, listBottom + 3, PaperKit.LINE_SOFT);
        int x0 = left + 12;
        int y0 = listTop - (int) scroll;
        graphics.enableScissor(left + 8, listTop, left + windowWidth - 8, listBottom);
        for (Map.Entry<ScaryDinosaurType, Integer> section : sectionY.entrySet()) {
            Component label = Component.translatable(TEXT + "size." + section.getKey().id()).withStyle(ChatFormatting.BOLD);
            PaperKit.text(graphics, font, label, x0, y0 + section.getValue() + 3, PaperKit.INK_SOFT);
            PaperKit.text(graphics, font, costLine(section.getKey()), x0 + font.width(label) + 6,
                    y0 + section.getValue() + 3, PaperKit.INK_SOFT);
        }
        Cell hovered = null;
        for (Cell cell : cells) {
            int x = x0 + cell.x;
            int y = y0 + cell.y;
            if (y + CELL_HEIGHT < listTop || y > listBottom) continue;
            boolean over = mouseX >= x && mouseX < x + CELL_WIDTH && mouseY >= y && mouseY < y + CELL_HEIGHT
                    && mouseY >= listTop && mouseY < listBottom && !grip.held();
            if (over) hovered = cell;
            cell.render(graphics, x, y, over);
        }
        graphics.disableScissor();
        if (cells.isEmpty()) {
            PaperKit.text(graphics, font, Component.translatable(TEXT + "no_match"), x0, listTop + 4, PaperKit.INK_SOFT);
        }
        double max = maxScroll();
        PaperKit.scrollShadows(graphics, left + 8, listTop, left + windowWidth - 8, listBottom, scroll > 0.5D,
                max > 0 && scroll < max - 0.5D);
        grip.bar(barX(), listTop, PaperKit.SCROLL_BAR_WIDTH, listBottom - listTop)
                .area(left + 8, listTop, barX(), listBottom)
                .renderPaper(graphics, mouseX, mouseY);
        if (!changes().isEmpty()) {
            String pending = PaperKit.oneLine(font, Component.translatable(TEXT + "pending").getString(), buttonsLeft - left - 20);
            PaperKit.text(graphics, font, Component.literal(pending), left + 12,
                    top + windowHeight - PaperKit.CONTROL_HEIGHT - 8 + (PaperKit.CONTROL_HEIGHT - 8) / 2, PaperKit.INK_SOFT);
        }
        if (hovered != null) graphics.renderTooltip(font, hovered.tooltip(), mouseX, mouseY);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (grip.mouseClicked(mouseX, mouseY, button)) return true;
        if (mouseY >= listTop && mouseY < listBottom) {
            int x0 = left + 12;
            int y0 = listTop - (int) scroll;
            for (Cell cell : cells) {
                int x = x0 + cell.x;
                int y = y0 + cell.y;
                if (mouseX >= x && mouseX < x + CELL_WIDTH && mouseY >= y && mouseY < y + CELL_HEIGHT) {
                    Map<Body, ResourceLocation> slot = slot(shownList, cell.size);
                    if (cell.kind == null) slot.remove(shownFamily);
                    else slot.put(shownFamily, cell.kind.id());
                    touched.add(new Slot(shownList, cell.size, shownFamily));
                    return true;
                }
            }
        }
        return super.mouseClicked(mouseX, mouseY, button);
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
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        scroll = Mth.clamp(scroll - scrollY * WHEEL_STEP, 0.0D, maxScroll());
        return true;
    }

    /** Page Up and Page Down turn a page of the list; Home and End go to its ends unless the search has the keys. */
    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (grip.pageKey(keyCode, search == null || !search.isFocused())) return true;
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void removed() {
        DinosaurPortrait.clear();
        super.removed();
    }

    /** The shown tab's cost and the user's count against its cap (design 0.6.4), as the server last sent them. */
    private static Component costLine(ScaryDinosaurType size) {
        MakeDinosaurCostsPayload.Line line = MakeDinosaurCostsPayload.latest().get(CostClass.base(shownList, size));
        return line == null ? Component.empty()
                : Component.translatable(TEXT + "cost", Math.round(line.cost()), line.used(), line.cap());
    }

    private static String lower(Enum<?> value) {
        return value.name().toLowerCase(Locale.ROOT);
    }

    /** A kind (or Random, kind null) for one size class of the shown list and family. */
    private final class Cell {
        private final ScaryDinosaurType size;
        @Nullable private final DinosaurKind kind;
        private final int x;
        private final int y;

        private Cell(ScaryDinosaurType size, @Nullable DinosaurKind kind, int x, int y) {
            this.size = size;
            this.kind = kind;
            this.x = x;
            this.y = y;
        }

        private boolean chosen() {
            ResourceLocation current = slot(shownList, size).get(shownFamily);
            return kind == null ? current == null : kind.id().equals(current);
        }

        private Component name() {
            return kind == null ? Component.translatable(TEXT + "random") : Component.translatable(kind.translationKey());
        }

        // the Gold Experience picker's tile: the accent when chosen, the paper's hover shade under the mouse
        private void render(GuiGraphics graphics, int x, int y, boolean over) {
            boolean on = chosen();
            graphics.fill(x, y, x + CELL_WIDTH, y + CELL_HEIGHT, on ? PaperKit.ACCENT : PaperKit.LINE_SOFT);
            graphics.fill(x + 1, y + 1, x + CELL_WIDTH - 1, y + CELL_HEIGHT - 1, on ? PaperKit.ACCENT_FILL : PaperKit.PAPER_LIGHT);
            if (over && !on) graphics.fill(x + 1, y + 1, x + CELL_WIDTH - 1, y + CELL_HEIGHT - 1, PaperKit.HOVER);
            int portraitX = x + (CELL_WIDTH - PORTRAIT) / 2;
            if (kind != null) {
                DinosaurPortrait.render(graphics, kind, size, portraitX, y + 3, PORTRAIT);
            }
            else {
                Component dice = Component.literal("?").withStyle(ChatFormatting.BOLD);
                graphics.pose().pushPose();
                graphics.pose().translate(x + CELL_WIDTH / 2.0F, y + 3 + PORTRAIT / 2.0F, 0.0F);
                graphics.pose().scale(2.0F, 2.0F, 1.0F);
                PaperKit.text(graphics, font, dice, -font.width(dice) / 2, -4, PaperKit.INK_SOFT);
                graphics.pose().popPose();
            }
            graphics.pose().pushPose();
            // over the portrait, which the inventory drawing puts in front of the page
            graphics.pose().translate(0.0F, 0.0F, 300.0F);
            String label = PaperKit.oneLine(font, name().getString(), CELL_WIDTH - 4);
            PaperKit.text(graphics, font, Component.literal(label), x + (CELL_WIDTH - font.width(label)) / 2,
                    y + CELL_HEIGHT - 11, on ? PaperKit.ACCENT : PaperKit.INK);
            graphics.pose().popPose();
        }

        private List<FormattedCharSequence> tooltip() {
            List<FormattedCharSequence> lines = new ArrayList<>();
            lines.add(name().getVisualOrderText());
            Component hint = kind == null ? Component.translatable(TEXT + "random.hint",
                    Component.translatable(TEXT + "size." + size.id()),
                    Component.translatable(TEXT + "body." + lower(shownFamily)))
                    : Component.translatable(TEXT + "body." + lower(kind.body()));
            lines.addAll(font.split(hint.copy().withStyle(ChatFormatting.GRAY), 200));
            // a kind with a trait class of its own costs more (a ride-flight kind)
            MakeDinosaurCostsPayload.Line extra = MakeDinosaurCostsPayload.latest().get(CostClass.RIDE_FLIGHT);
            if (kind != null && extra != null && MakeDinosaurCosts.classesOf(shownList, size, java.util.Set.of(), kind)
                    .contains(CostClass.RIDE_FLIGHT)) {
                lines.add(Component.translatable(TEXT + "extra_cost", Math.round(extra.cost()),
                        Component.translatable(CostClass.RIDE_FLIGHT.translationKey())).withStyle(ChatFormatting.GOLD)
                        .getVisualOrderText());
            }
            return lines;
        }
    }

    /** Creatures or objects: the one shown is filled. */
    private final class ListTab extends AbstractButton {
        private final KindList list;

        private ListTab(int x, int y, int width, KindList list) {
            super(x, y, width, PaperKit.CONTROL_HEIGHT, Component.translatable(TEXT + "list." + lower(list)));
            this.list = list;
        }

        @Override
        public void onPress() {
            if (shownList != list) {
                shownList = list;
                scroll = 0.0D;
                layoutCells();
            }
        }

        @Override
        protected void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
            tab(graphics, this, shownList == list);
        }

        @Override
        protected void updateWidgetNarration(NarrationElementOutput output) {
            defaultButtonNarrationText(output);
        }
    }

    /** Walking, flying or swimming sources: each has its own choices, which start on Random of its own family. */
    private final class FamilyTab extends AbstractButton {
        private final Body family;

        private FamilyTab(int x, int y, int width, Body family) {
            super(x, y, width, PaperKit.CONTROL_HEIGHT, Component.translatable(TEXT + "family." + lower(family)));
            this.family = family;
        }

        @Override
        public void onPress() {
            if (shownFamily != family) {
                shownFamily = family;
                scroll = 0.0D;
            }
        }

        @Override
        protected void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
            Component name = Component.translatable(DinosaurPanelRules.familyKey(shownList == KindList.OBJECT, lower(family)));
            setMessage(DinosaurPanelRules.familyHasChoice(picked.get(shownList).values(), family)
                    ? Component.translatable(TEXT + "family.marked", name) : name);
            tab(graphics, this, shownFamily == family);
        }

        @Override
        protected void updateWidgetNarration(NarrationElementOutput output) {
            defaultButtonNarrationText(output);
        }
    }

    // the Gold Experience picker's filter buttons: the one in force filled with the accent, the others paper buttons
    private void tab(GuiGraphics graphics, AbstractButton button, boolean on) {
        if (on) {
            graphics.fill(button.getX(), button.getY(), button.getRight(), button.getBottom(), PaperKit.ACCENT);
            graphics.fill(button.getX() + 1, button.getY() + 1, button.getRight() - 1, button.getBottom() - 1, PaperKit.ACCENT_FILL);
        }
        else {
            PaperKit.pressable(graphics, button.getX(), button.getY(), button.getWidth(), button.getHeight(),
                    PaperKit.Press.RAISED, button.isHovered());
        }
        Component text = button.getMessage();
        PaperKit.text(graphics, font, text, button.getX() + (button.getWidth() - font.width(text)) / 2,
                button.getY() + (button.getHeight() - 8) / 2, on ? PaperKit.ACCENT : PaperKit.INK);
        if (button.isFocused()) {
            graphics.renderOutline(button.getX() - 1, button.getY() - 1, button.getWidth() + 2, button.getHeight() + 2, PaperKit.INK);
        }
    }
}
