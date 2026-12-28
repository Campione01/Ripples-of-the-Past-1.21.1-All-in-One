package rotp.addons.scarymonsters.client;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import javax.annotation.Nullable;

import org.lwjgl.glfw.GLFW;

import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.network.PacketDistributor;
import rotp.addons.scarymonsters.ChoosePartPayload;
import rotp.addons.scarymonsters.DinosaurParts.Part;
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
import rotp.core.api.entity.PlayerVessels;
import rotp.core.client.ui.hamonkit.HamonLayout;
import rotp.core.client.ui.hamonkit.HamonLayout.Box;
import rotp.core.client.ui.hamonkit.HamonSlotGrid;
import rotp.core.client.ui.hamonkit.HamonTheme;
import rotp.core.client.ui.hamonkit.HamonThemes;
import rotp.core.client.ui.hamonkit.HamonWindow;
import rotp.core.client.ui.utils.CjkText;
import rotp.core.client.ui.utils.HoverTip;
import rotp.core.client.ui.utils.ScrollGrip;
import rotp.core.client.ui.utils.SearchQuery;
import rotp.core.config.client.screen.PaperKit;

/**
 * Choose Dinosaur, the kind a source turns into among those of its size, in the Hamon window, as the Gold Experience
 * picker: creatures or objects on the left tabs; walking, flying or swimming sources on the right tabs (under objects
 * the swimming ones are boats), a tab marked while a kind is chosen for it. Each size class that Make Dinosaur turns a source into has its slots: Random,
 * a kind of the source's own family, which every slot starts on, then every kind of that size of any family, each its
 * model, the chosen one gold. One click or Enter chooses: the choice goes to the server at once when it is not what the
 * server holds, and the window stays for the other slots. The part buttons on the top line send the next form of a part
 * of the user's own Dinosaur Form at once. The search (mod: words) is on the bottom line; the bar drags and pages.
 */
public final class ChooseDinosaurScreen extends Screen {
    private static final String TEXT = "scary_monsters.choose_dinosaur.";
    private static final String PARTS = "gui.scary_monsters.parts";
    // a part choice the server has not echoed yet is dropped after this many ticks
    private static final int PART_ECHO_TICKS = 40;
    /** Over the kinds' models (a model is drawn at 50, an item at 150): the cursor's ring and the tabs' marks. */
    static final float MARKS_Z = 300F;
    static final int TOOLTIP_WRAP = 200;
    private static final int PITCH = DinosaurPanelLayout.PITCH;
    private static final int SLOT = DinosaurPanelLayout.SLOT;
    private static final KindList[] LISTS = {KindList.LIVING, KindList.OBJECT};
    private static final Body[] FAMILIES = {Body.GROUND, Body.FLYING, Body.AQUATIC};
    private static KindList shownList = KindList.LIVING;
    private static Body shownFamily = Body.GROUND;
    // kept while the game runs, as the Gold Experience picker keeps its search
    private static String searchText = "";

    private final Map<Part, Body> requestedParts = new EnumMap<>(Part.class);
    private final Map<Part, Integer> requestedAge = new EnumMap<>(Part.class);
    private final HoverTip hover = new HoverTip(0x100010, 0x5000FF, 0xFFFFFF);
    private final List<ScaryDinosaurType> sections = new ArrayList<>();
    private final List<Cell> cells = new ArrayList<>();
    private final ItemStack livingIcon = new ItemStack(Items.COW_SPAWN_EGG);
    private final ItemStack objectIcon = new ItemStack(Items.CHEST);
    private final ItemStack groundIcon = new ItemStack(Items.GRASS_BLOCK);
    private final ItemStack flyingIcon = new ItemStack(Items.FEATHER);
    private final ItemStack swimmingIcon = new ItemStack(Items.COD);
    private final ItemStack boatIcon = new ItemStack(Items.OAK_BOAT);
    private HamonSlotGrid grid = HamonSlotGrid.of(new int[0], 0, 1, PITCH, PITCH, SLOT, null, 1);
    private DinosaurPanelLayout.Picker layout = DinosaurPanelLayout.Picker.forScreen(0, 0);
    private HamonTheme theme = HamonThemes.neutral();
    @Nullable private DinosaurSearch search;
    private int cursor = -1;
    // after an arrow key the mouse has no say until it moves
    private boolean keysMoved;
    private int lastMouseX = Integer.MIN_VALUE;
    private int lastMouseY = Integer.MIN_VALUE;
    private double scroll;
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
            scroll = Mth.clamp(amount, 0.0D, maxScroll());
        }
    }, HamonLayout.MIN_THUMB);

    public ChooseDinosaurScreen() {
        super(Component.translatable("scary_monsters.ability.choose_dinosaur"));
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
        theme = HamonThemes.current();
        layout = DinosaurPanelLayout.Picker.forScreen(width, height);
        int label = partsLabel();
        for (Part part : Part.values()) {
            addRenderableWidget(new PartButton(layout.partX(label, part.ordinal()), layout.partsY(),
                    layout.partWidth(label, part.ordinal()), part));
        }
        search = new DinosaurSearch(font, layout.left(), layout.searchY(), layout.width(), searchText, this::searched);
        addRenderableWidget(search.field);
        layoutCells();
    }

    private int partsLabel() {
        return layout.partsLabel(font.width(Component.translatable(PARTS)));
    }

    /** The room for the words of the parts' label. */
    private int partsRoom() {
        return partsLabel() - 6;
    }

    private static Body syncedPart(Part part) {
        Minecraft minecraft = Minecraft.getInstance();
        return minecraft.player != null ? minecraft.player.getData(ScaryMonstersAddon.PARTS).form(part) : Body.GROUND;
    }

    /** The choice just sent while its echo is on the way, else what the server last synced. */
    private Body shownPart(Part part) {
        Body requested = requestedParts.get(part);
        return requested != null ? requested : syncedPart(part);
    }

    private static boolean possessed() {
        Minecraft minecraft = Minecraft.getInstance();
        return minecraft.player != null && PlayerVessels.isBound(minecraft.player);
    }

    private static Component partEntry(Part part, Body form) {
        return Component.translatable(PARTS + ".entry", Component.translatable(PARTS + "." + lower(part)),
                Component.translatable(PARTS + "." + lower(form)));
    }

    private List<Component> partHover(Part part) {
        Body form = shownPart(part);
        return withRefusal(partEntry(part, form).copy().withStyle(ChatFormatting.BOLD),
                Component.translatable(PARTS + "." + lower(part) + "." + lower(form)));
    }

    /** The lines, and during possession why the parts cannot be changed. */
    private static List<Component> withRefusal(Component... says) {
        List<Component> lines = new ArrayList<>(List.of(says));
        if (possessed()) lines.add(Component.translatable(PARTS + ".possessed").withStyle(ChatFormatting.GRAY));
        return lines;
    }

    private void searched(String value) {
        searchText = value;
        scroll = 0.0D;
        layoutCells();
    }

    /** The shown list's slots by size class: Random first while nothing is searched, then the kinds the search shows. */
    private void layoutCells() {
        Cell under = cursor >= 0 && cursor < cells.size() ? cells.get(cursor) : null;
        cells.clear();
        sections.clear();
        SearchQuery query = SearchQuery.parse(searchText);
        List<DinosaurKind> kinds = DinosaurKinds.all(true);
        List<Integer> sizes = new ArrayList<>();
        for (ScaryDinosaurType size : ScaryDinosaurType.values()) {
            List<Cell> row = new ArrayList<>();
            if (DinosaurPanelRules.showsRandom(query)) row.add(new Cell(size, null));
            for (DinosaurKind kind : DinosaurKindRules.choices(kinds, shownList, size)) {
                if (DinosaurPanelRules.shows(query, Component.translatable(kind.translationKey()).getString(),
                        kind.id().toString())) {
                    row.add(new Cell(size, kind));
                }
            }
            if (row.isEmpty()) continue;
            sections.add(size);
            sizes.add(row.size());
            cells.addAll(row);
        }
        grid = HamonSlotGrid.of(sizes.stream().mapToInt(Integer::intValue).toArray(), DinosaurPanelLayout.HEADING,
                layout.columns(), PITCH, PITCH, SLOT, null, 1);
        cursor = under != null ? cells.indexOf(under) : -1;
        scroll = Mth.clamp(scroll, 0.0D, maxScroll());
    }

    private double maxScroll() {
        return DinosaurPanelRules.maxScroll(grid.height(), layout.viewport());
    }

    @Nullable
    private static ResourceLocation held(KindList list, ScaryDinosaurType size, Body family) {
        DinosaurChoices choices = choices();
        return choices == null ? null : choices.get(list, size, family);
    }

    private static boolean chosen(Cell cell) {
        ResourceLocation current = held(shownList, cell.size(), shownFamily);
        return cell.kind() == null ? current == null : cell.kind().id().equals(current);
    }

    /** One click: the slot's choice goes to the server at once, unless the server holds it already. */
    private void choose(Cell cell) {
        ResourceLocation kind = cell.kind() == null ? null : cell.kind().id();
        if (!DinosaurPanelRules.sends(held(shownList, cell.size(), shownFamily), kind)) return;
        PacketDistributor.sendToServer(new ChooseDinosaurPayload(shownList, cell.size(), shownFamily, kind));
        DinosaurChoices choices = choices();
        if (choices != null) choices.predict(shownList, cell.size(), shownFamily, kind);
    }

    /** A family tab is marked while a size class of the shown list has a kind chosen for that family (not Random). */
    private static boolean familyHasChoice(Body family) {
        DinosaurChoices choices = choices();
        if (choices == null) return false;
        for (ScaryDinosaurType size : ScaryDinosaurType.values()) {
            if (choices.get(shownList, size, family) != null) return true;
        }
        return false;
    }

    private void setList(KindList list) {
        if (shownList != list) {
            shownList = list;
            scroll = 0.0D;
            cursor = -1;
            layoutCells();
        }
    }

    private void setFamily(Body family) {
        if (shownFamily != family) {
            shownFamily = family;
            scroll = 0.0D;
        }
    }

    @Override
    public void tick() {
        super.tick();
        for (Part part : Part.values()) {
            Body requested = requestedParts.get(part);
            if (requested == null) continue;
            int age = requestedAge.merge(part, 1, Integer::sum);
            if (requested == syncedPart(part) || age > PART_ECHO_TICKS) {
                requestedParts.remove(part);
                requestedAge.remove(part);
            }
        }
    }

    // -- drawing: the inside, the slots, the search's field, then the frame, the tabs and the title

    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.renderBackground(graphics, mouseX, mouseY, partialTick);
        Box window = layout.window();
        HamonWindow.inside(graphics, theme, layout.inside());
        String parts = PaperKit.oneLine(font, Component.translatable(PARTS).getString(), partsRoom());
        HamonWindow.text(graphics, font, theme, Component.literal(parts), layout.left(),
                layout.partsY() + (DinosaurPanelLayout.CONTROL - 8) / 2, theme.heading);
        renderGrid(graphics);
        if (search != null) search.render(graphics, mouseX, mouseY);
        HamonWindow.frame(graphics, theme, window);
        renderTabs(graphics);
        HamonWindow.title(graphics, font, title, window);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        if (mouseX != lastMouseX || mouseY != lastMouseY) {
            lastMouseX = mouseX;
            lastMouseY = mouseY;
            keysMoved = false;
            int hovered = cellAt(mouseX, mouseY);
            if (hovered >= 0) cursor = hovered;
        }
        super.render(graphics, mouseX, mouseY, partialTick);
        renderTooltips(graphics, mouseX, mouseY);
        Component parts = Component.translatable(PARTS);
        // otherwise the box would only repeat the label
        if (possessed() || font.width(parts) > partsRoom()) {
            hover.offer(PARTS, layout.left(), layout.partsY(), partsLabel(), DinosaurPanelLayout.CONTROL, mouseX, mouseY,
                    () -> withRefusal(parts));
        }
        for (var child : children()) {
            if (child instanceof PartButton button) hover.offer(button, mouseX, mouseY, () -> partHover(button.part));
        }
        hover.render(graphics, font, mouseX, mouseY);
    }

    private void renderGrid(GuiGraphics graphics) {
        int left = layout.gridLeft();
        int top = layout.gridTop();
        int viewport = layout.viewport();
        int originY = top - (int) Math.round(scroll);
        graphics.enableScissor(left - 3, top - 3, layout.scrollX() - 1, layout.gridBottom());
        if (cells.isEmpty()) {
            graphics.disableScissor();
        }
        else {
            for (int group = 0; group < grid.groups(); group++) {
                int y = originY + grid.headingY(group);
                if (y + DinosaurPanelLayout.HEADING > top && y < top + viewport) {
                    renderHeading(graphics, sections.get(group), left, y + 2);
                }
            }
            for (int row = grid.firstRowBelow(scroll - 4); row < grid.rows(); row++) {
                if (grid.rowY(row) - scroll > viewport + 4) break;
                for (int cell = grid.rowFirst(row); cell < grid.rowEnd(row); cell++) {
                    renderCell(graphics, cells.get(grid.index(cell)), left + grid.x(cell), originY + grid.y(cell),
                            cell == cursor);
                }
            }
            graphics.disableScissor();
        }
        grip.bar(layout.scrollX(), top, HamonLayout.SCROLL_BAR_WIDTH, viewport)
                .area(left, top, layout.scrollX() + HamonLayout.SCROLL_BAR_WIDTH, layout.gridBottom());
        grip.renderHamon(graphics, theme);
    }

    // the size class in the heading's colour, then what Make Dinosaur costs for it and the user's count against its cap
    private void renderHeading(GuiGraphics graphics, ScaryDinosaurType size, int x, int y) {
        int end = HamonWindow.text(graphics, font, theme, Component.translatable(TEXT + "size." + size.id()), x, y, theme.heading);
        String cost = costLine(size).getString();
        int room = x + layout.gridWidth() - end - 6;
        if (!cost.isEmpty() && room > 8) {
            HamonWindow.text(graphics, font, theme, Component.literal(PaperKit.oneLine(font, cost, room)), end + 6, y, theme.soft);
        }
    }

    private void renderCell(GuiGraphics graphics, Cell cell, int x, int y, boolean cursorOn) {
        HamonWindow.slot(graphics, theme, x, y, chosen(cell) ? HamonWindow.Slot.CHOSEN : HamonWindow.Slot.OPEN);
        // the ring's translucent fill would wash a model drawn under it, so it goes right after the slot
        if (cursorOn) {
            HamonWindow.slotHover(graphics, theme, x, y);
        }
        if (cell.kind() != null) {
            DinosaurPortrait.render(graphics, cell.kind(), cell.size(), x + 3, y + 3, SLOT - 6);
        }
        else {
            // Random: a question mark twice the font's size, in the title's grey
            graphics.pose().pushPose();
            graphics.pose().translate(x + SLOT / 2.0F, y + SLOT / 2.0F, 0.0F);
            graphics.pose().scale(2.0F, 2.0F, 1.0F);
            graphics.drawString(font, "?", -font.width("?") / 2, -4, 0xFF000000 | HamonTheme.TITLE, false);
            graphics.pose().popPose();
        }
    }

    // creatures and objects on the left, the families on the right, each family marked while a kind is chosen for it
    private void renderTabs(GuiGraphics graphics) {
        Box window = layout.window();
        for (int i = 0; i < LISTS.length; i++) {
            HamonWindow.leftTab(graphics, theme, window, i, LISTS[i] == shownList);
        }
        for (int i = 0; i < FAMILIES.length; i++) {
            HamonWindow.tab(graphics, theme, DinosaurPanelLayout.rightTabX(window), DinosaurPanelLayout.rightTabY(window, i),
                    DinosaurToolPage.tabU(i), DinosaurToolPage.tabV(FAMILIES[i] == shownFamily));
        }
        for (int i = 0; i < LISTS.length; i++) {
            graphics.renderItem(LISTS[i] == KindList.OBJECT ? objectIcon : livingIcon, HamonWindow.leftTabX(window) + 10,
                    HamonWindow.leftTabY(window, i) + 6);
        }
        for (int i = 0; i < FAMILIES.length; i++) {
            int x = DinosaurPanelLayout.rightTabX(window) + 6;
            int y = DinosaurPanelLayout.rightTabY(window, i) + 6;
            graphics.renderItem(familyIcon(FAMILIES[i]), x, y);
            if (familyHasChoice(FAMILIES[i])) {
                graphics.pose().pushPose();
                graphics.pose().translate(0.0F, 0.0F, MARKS_Z);
                HamonWindow.mark(graphics, x + 14, y - 3, HamonWindow.Mark.GREEN);
                graphics.pose().popPose();
            }
        }
    }

    private ItemStack familyIcon(Body family) {
        return switch (family) {
            case GROUND -> groundIcon;
            case FLYING -> flyingIcon;
            case AQUATIC -> shownList == KindList.OBJECT ? boatIcon : swimmingIcon;
        };
    }

    private static Component familyName(Body family) {
        return Component.translatable(DinosaurPanelRules.familyKey(shownList == KindList.OBJECT, lower(family)));
    }

    private void renderTooltips(GuiGraphics graphics, int mouseX, int mouseY) {
        Box window = layout.window();
        List<Component> lines = null;
        int anchorX = mouseX;
        int anchorY = mouseY;
        int list = -1;
        for (int i = 0; i < LISTS.length; i++) {
            if (HamonWindow.overLeftTab(window, i, mouseX, mouseY)) list = i;
        }
        int family = DinosaurPanelLayout.rightTabAt(window, FAMILIES.length, mouseX, mouseY);
        int hovered = cellAt(mouseX, mouseY);
        if (list >= 0) {
            lines = List.of(Component.translatable(TEXT + "list." + lower(LISTS[list])));
        }
        else if (family >= 0) {
            lines = List.of(familyName(FAMILIES[family]));
        }
        else if (keysMoved && cursor >= 0 && cursor < grid.cells()) {
            lines = cells.get(grid.index(cursor)).tooltip();
            anchorX = layout.gridLeft() + grid.x(cursor) + 18;
            anchorY = layout.gridTop() + grid.y(cursor) - (int) Math.round(scroll) + 16;
        }
        else if (hovered >= 0) {
            lines = cells.get(grid.index(hovered)).tooltip();
        }
        if (lines != null) tooltip(graphics, font, lines, anchorX, anchorY);
    }

    /** Vanilla's tooltip, its lines cut to {@link #TOOLTIP_WRAP} as Chinese text cuts. */
    static void tooltip(GuiGraphics graphics, Font font, List<Component> lines, int x, int y) {
        List<FormattedCharSequence> split = new ArrayList<>();
        for (Component line : lines) split.addAll(CjkText.split(font, line, TOOLTIP_WRAP));
        graphics.renderTooltip(font, split, x, y);
    }

    // -- input

    private boolean overGrid(double mouseX, double mouseY) {
        return mouseX >= layout.gridLeft() - 2 && mouseX < layout.gridLeft() + layout.gridWidth() + 2
                && mouseY >= layout.gridTop() && mouseY < layout.gridBottom();
    }

    private int cellAt(double mouseX, double mouseY) {
        if (!overGrid(mouseX, mouseY) || grip.held()) return -1;
        return grid.at(mouseX - layout.gridLeft(), DinosaurPanelRules.drawnOffset(mouseY - layout.gridTop(), scroll),
                PITCH, PITCH);
    }

    // a size class's first row comes into sight with its heading
    private void reveal(int cell) {
        int top = grid.y(cell);
        for (int group = 0; group < grid.groups(); group++) {
            if (grid.headingY(group) + DinosaurPanelLayout.HEADING == top) top = grid.headingY(group);
        }
        scroll = Mth.clamp(HamonSlotGrid.reveal(top, grid.y(cell) + SLOT, scroll, layout.viewport()), 0.0D, maxScroll());
    }

    private void playClick() {
        minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F));
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        hover.cancel();
        Box window = layout.window();
        for (int i = 0; i < LISTS.length; i++) {
            if (HamonWindow.overLeftTab(window, i, mouseX, mouseY)) {
                if (button == GLFW.GLFW_MOUSE_BUTTON_LEFT) {
                    playClick();
                    setList(LISTS[i]);
                }
                return true;
            }
        }
        int family = DinosaurPanelLayout.rightTabAt(window, FAMILIES.length, mouseX, mouseY);
        if (family >= 0) {
            if (button == GLFW.GLFW_MOUSE_BUTTON_LEFT) {
                playClick();
                setFamily(FAMILIES[family]);
            }
            return true;
        }
        if (search != null && search.clicked(mouseX, mouseY, button)) return true;
        if (grip.mouseClicked(mouseX, mouseY, button)) return true;
        int cell = cellAt(mouseX, mouseY);
        if (cell >= 0 && button == GLFW.GLFW_MOUSE_BUTTON_LEFT) {
            cursor = cell;
            playClick();
            choose(cells.get(grid.index(cell)));
            return true;
        }
        return super.mouseClicked(mouseX, mouseY, button);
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
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        hover.cancel();
        if (overGrid(mouseX, mouseY) || grip.over(mouseX, mouseY)) {
            scroll = Mth.clamp(scroll - scrollY * PITCH, 0.0D, maxScroll());
            // the grid moved under a still mouse: the next frame takes the slot now under it as the cursor
            lastMouseX = Integer.MIN_VALUE;
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    /**
     * The arrow keys move between the slots as 1.16's grid did (left and right only while the search has not the keys),
     * Enter chooses; Page Up and Page Down turn a page, Home and End go to the ends unless the search has the keys.
     */
    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        boolean typing = search != null && search.typing();
        HamonSlotGrid.Move move = switch (keyCode) {
            case GLFW.GLFW_KEY_LEFT -> typing ? null : HamonSlotGrid.Move.LEFT;
            case GLFW.GLFW_KEY_RIGHT -> typing ? null : HamonSlotGrid.Move.RIGHT;
            case GLFW.GLFW_KEY_UP -> HamonSlotGrid.Move.UP;
            case GLFW.GLFW_KEY_DOWN -> HamonSlotGrid.Move.DOWN;
            default -> null;
        };
        if (move != null && grid.cells() > 0) {
            cursor = grid.move(cursor, move, (modifiers & GLFW.GLFW_MOD_CONTROL) != 0);
            keysMoved = true;
            reveal(cursor);
            return true;
        }
        if ((keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER)
                && DinosaurPanelRules.gridTakesEnter(getFocused() instanceof AbstractButton, cursor, grid.cells())) {
            playClick();
            choose(cells.get(grid.index(cursor)));
            return true;
        }
        if (grip.pageKey(keyCode, search == null || !search.typing())) return true;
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

    /** The size class's cost and the user's count against its cap (design 0.6.4), as the server last sent them. */
    private static Component costLine(ScaryDinosaurType size) {
        MakeDinosaurCostsPayload.Line line = MakeDinosaurCostsPayload.latest().get(CostClass.base(shownList, size));
        return line == null ? Component.empty()
                : Component.translatable(TEXT + "cost", Math.round(line.cost()), line.used(), line.cap());
    }

    private static String lower(Enum<?> value) {
        return value.name().toLowerCase(Locale.ROOT);
    }

    /** A kind (or Random, kind null) of one size class of the shown list. */
    private record Cell(ScaryDinosaurType size, @Nullable DinosaurKind kind) {
        private Component name() {
            return kind == null ? Component.translatable(TEXT + "random") : Component.translatable(kind.translationKey());
        }

        // the name; what the slot turns a source into; a ride-flight kind's extra cost
        private List<Component> tooltip() {
            List<Component> lines = new ArrayList<>();
            lines.add(name());
            Component hint = kind == null ? Component.translatable(TEXT + "random.hint",
                    Component.translatable(TEXT + "size." + size.id()),
                    Component.translatable(TEXT + "body." + lower(shownFamily)))
                    : Component.translatable(TEXT + "body." + lower(kind.body()));
            lines.add(hint.copy().withStyle(ChatFormatting.GRAY));
            MakeDinosaurCostsPayload.Line extra = MakeDinosaurCostsPayload.latest().get(CostClass.RIDE_FLIGHT);
            if (kind != null && extra != null && MakeDinosaurCosts.classesOf(shownList, size, Set.of(), kind)
                    .contains(CostClass.RIDE_FLIGHT)) {
                lines.add(Component.translatable(TEXT + "extra_cost", Math.round(extra.cost()),
                        Component.translatable(CostClass.RIDE_FLIGHT.translationKey())).withStyle(ChatFormatting.GOLD));
            }
            return lines;
        }
    }

    /**
     * A part of the user's own Dinosaur Form, apart from the kinds: a click sends the next form at once, as the part
     * shortcuts do, and the button follows the synced parts. A forced possession leaves the parts as they are.
     */
    private final class PartButton extends AbstractButton {
        private final Part part;

        private PartButton(int x, int y, int width, Part part) {
            super(x, y, width, DinosaurPanelLayout.CONTROL, partEntry(part, Body.GROUND));
            this.part = part;
        }

        @Override
        public void onPress() {
            Body next = switch (shownPart(part)) {
                case GROUND -> Body.AQUATIC;
                case AQUATIC -> Body.FLYING;
                case FLYING -> Body.GROUND;
            };
            PacketDistributor.sendToServer(new ChoosePartPayload(part, null));
            requestedParts.put(part, next);
            requestedAge.put(part, 0);
        }

        @Override
        protected void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
            active = !possessed();
            setMessage(partEntry(part, shownPart(part)));
            super.renderWidget(graphics, mouseX, mouseY, partialTick);
        }

        @Override
        protected void updateWidgetNarration(NarrationElementOutput output) {
            defaultButtonNarrationText(output);
        }
    }
}
