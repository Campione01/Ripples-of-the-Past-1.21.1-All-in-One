package rotp.addons.scarymonsters.client;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import javax.annotation.Nullable;

import com.mojang.blaze3d.systems.RenderSystem;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Renderable;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.narration.NarratableEntry;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.neoforged.neoforge.network.PacketDistributor;
import rotp.addons.scarymonsters.ScaryMonstersAddon;
import rotp.addons.scarymonsters.command.DinosaurCommand.Active;
import rotp.addons.scarymonsters.command.DinosaurCommand.Row;
import rotp.addons.scarymonsters.entity.ScaryDinosaurType;
import rotp.addons.scarymonsters.kind.DinosaurKinds;
import rotp.addons.scarymonsters.network.DinosaurOrderPayload;
import rotp.addons.scarymonsters.network.DinosaurRosterPayload;
import rotp.addons.scarymonsters.network.DinosaurRosterRequestPayload;
import rotp.core.api.creature.CoreOrders;
import rotp.core.api.creature.Stance;
import rotp.core.client.ui.hamonkit.HamonLayout;
import rotp.core.client.ui.hamonkit.HamonLayout.Box;
import rotp.core.client.ui.hamonkit.HamonTheme;
import rotp.core.client.ui.hamonkit.HamonThemes;
import rotp.core.client.ui.hamonkit.HamonWindow;
import rotp.core.client.ui.screen_jojomenu.JojoMenuTabTooltips;
import rotp.core.client.ui.utils.ScrollGrip;
import rotp.core.client.ui.utils.SearchQuery;
import rotp.core.config.client.screen.PaperKit;
import rotp.core.network.c2s.ClFollowerPanelPacket;

/**
 * Dinosaur Orders (Scary's panel until the core's shared order screen) in the Hamon window, with the core JoJo menu's
 * right-side tabs (design 7.1): Dinosaurs and Dinosaurized Tools ({@link DinosaurToolsTab}); the panel opens on the tab
 * last open. Dinosaurs: the user's dinosaurs within the core's order reach, each with its model and its live orders, and
 * the core's orders for those he ticks. An order that needs a target, a point or a hiding place takes what he aimed at as
 * he opened the panel; a Stance order takes the stance shown. The list has the Gold Experience picker's search (mod:
 * words) and the window's bar to drag and page; an order goes to the ticked dinosaurs the search shows. A row's arrow
 * opens that dinosaur's own page (the core's creature panel), where the orders of its kind, size and source are. The game
 * goes on behind it, and the roster is asked for again every second.
 */
public final class DinosaurOrderScreen extends Screen {
    private static final String TEXT = "scary_monsters.orders.";
    private static final int DINOSAURS = 0;
    private static final int TOOLS = 1;
    private static final List<ResourceLocation> TAB_ICONS = List.of(ScaryMonstersAddon.id("textures/ability/dinosaur_orders.png"),
            ScaryMonstersAddon.id("textures/ability/dinosaurize_tool.png"));
    private static final List<String> TAB_NAMES = List.of(DinosaurToolPage.TEXT + "tab.dinosaurs", DinosaurToolPage.TEXT + "tab.tools");
    private static int tab = DINOSAURS;
    private static final List<ResourceLocation> ORDERS = List.of(CoreOrders.FOLLOW.getId(), CoreOrders.STAY.getId(),
            CoreOrders.GO_TO.getId(), CoreOrders.ATTACK.getId(), CoreOrders.GUARD.getId(), CoreOrders.STANCE.getId(),
            CoreOrders.RECALL.getId(), CoreOrders.CLEAR.getId(), CoreOrders.DISGUISE.getId());
    private static final Stance[] STANCES = {Stance.PASSIVE, Stance.DEFENSIVE, Stance.AGGRESSIVE};
    private static final int ROW = DinosaurPanelLayout.ROW;
    /** Vanilla's check box, as its Checkbox draws it: 17 square, lit while the pointer is on it. */
    private static final int CHECK = 17;
    private static final ResourceLocation CHECKBOX = ResourceLocation.withDefaultNamespace("widget/checkbox");
    private static final ResourceLocation CHECKBOX_LIT = ResourceLocation.withDefaultNamespace("widget/checkbox_highlighted");
    private static final ResourceLocation CHECKED = ResourceLocation.withDefaultNamespace("widget/checkbox_selected");
    private static final ResourceLocation CHECKED_LIT = ResourceLocation.withDefaultNamespace("widget/checkbox_selected_highlighted");
    private static final int PORTRAIT = 18;
    private static final int REFRESH_TICKS = 20;
    private static int stance = 1;
    private static String searchText = "";

    private final DinosaurToolsTab tools = new DinosaurToolsTab(this);
    private final DinosaurHoverBox hoverBox = new DinosaurHoverBox();
    // what each order button of the Dinosaurs page does, said in the hover box
    private final Map<Button, List<Component>> orderHovers = new IdentityHashMap<>();
    private final Set<Integer> picked = new LinkedHashSet<>();
    private List<Row> rows = List.of();
    private List<Row> shown = List.of();
    private int seen = -1;
    private DinosaurPanelLayout.Orders layout = DinosaurPanelLayout.Orders.forScreen(0, 0);
    private HamonTheme theme = HamonThemes.neutral();
    private double scroll;
    private int ticks;
    private Component status;
    private Button stanceButton;
    @Nullable private DinosaurSearch search;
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

    public DinosaurOrderScreen() {
        super(Component.translatable("scary_monsters.ability.dinosaur_orders"));
    }

    public static void open() {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.screen == null) minecraft.setScreen(new DinosaurOrderScreen());
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    protected void init() {
        theme = HamonThemes.current();
        layout = DinosaurPanelLayout.Orders.forScreen(width, height);
        search = null;
        orderHovers.clear();
        if (tab == TOOLS) tools.init(DinosaurPanelLayout.Tools.forScreen(width, height));
        else initDinosaurs();
    }

    Font font() {
        return font;
    }

    Minecraft minecraft() {
        return minecraft;
    }

    HamonTheme theme() {
        return theme;
    }

    <T extends GuiEventListener & Renderable & NarratableEntry> T add(T widget) {
        return addRenderableWidget(widget);
    }

    private Button button(int x, int y, int width, Component message, Runnable press) {
        return addRenderableWidget(Button.builder(message, pressed -> press.run())
                .bounds(x, y, width, DinosaurPanelLayout.CONTROL).build());
    }

    private void initDinosaurs() {
        search = new DinosaurSearch(font, layout.left(), layout.searchY(), layout.width(), searchText, this::searched);
        addRenderableWidget(search.field);
        for (int index = 0; index < ORDERS.size(); index++) {
            ResourceLocation id = ORDERS.get(index);
            Button button = button(layout.buttonX(index), layout.buttonY(index), layout.buttonWidth(),
                    Component.translatable("jojo_ripples.order." + id.getPath()), () -> order(id));
            String says = "jojo_ripples.order." + id.getPath() + ".desc";
            if (Language.getInstance().has(says)) orderHovers.put(button, List.of(Component.translatable(says)));
        }
        int lastY = layout.lastRowY();
        int quarter = layout.quarter();
        int step = quarter + DinosaurPanelLayout.GAP;
        stanceButton = button(layout.left(), lastY, quarter, stanceLabel(), this::cycleStance);
        button(layout.left() + step, lastY, quarter, Component.translatable(TEXT + "all"), this::pickAll);
        button(layout.left() + 2 * step, lastY, quarter, Component.translatable(TEXT + "none"), picked::clear);
        button(layout.left() + 3 * step, lastY, layout.width() - 3 * step, Component.translatable(TEXT + "refresh"),
                this::refresh);
        seen = -1;
        readRoster();
    }

    private Component stanceLabel() {
        return Component.translatable(TEXT + "stance", Component.translatable(STANCES[stance].translationKey()));
    }

    private void cycleStance() {
        stance = (stance + 1) % STANCES.length;
        stanceButton.setMessage(stanceLabel());
    }

    /** All the dinosaurs the search shows. */
    private void pickAll() {
        for (Row row : shown) picked.add(row.entityId());
        status = null;
    }

    private void refresh() {
        PacketDistributor.sendToServer(DinosaurRosterRequestPayload.INSTANCE);
    }

    private void order(ResourceLocation id) {
        List<Integer> targets = DinosaurPanelRules.ordered(picked, shown.stream().map(Row::entityId).toList());
        if (targets.isEmpty()) {
            status = Component.translatable(TEXT + "none_picked");
            return;
        }
        status = null;
        PacketDistributor.sendToServer(new DinosaurOrderPayload(targets, id, STANCES[stance].id()));
    }

    private void searched(String value) {
        searchText = value;
        scroll = 0.0D;
        filter();
    }

    private void readRoster() {
        if (DinosaurRosterPayload.received() == seen) return;
        seen = DinosaurRosterPayload.received();
        rows = DinosaurRosterPayload.latest();
        Set<Integer> present = new LinkedHashSet<>();
        for (Row row : rows) present.add(row.entityId());
        picked.retainAll(present);
        filter();
    }

    private void filter() {
        SearchQuery query = SearchQuery.parse(searchText);
        List<Row> kept = new ArrayList<>();
        for (Row row : rows) {
            if (DinosaurPanelRules.shows(query, line(row).getString(), row.kind().toString())) kept.add(row);
        }
        shown = kept;
        scroll = Mth.clamp(scroll, 0.0D, maxScroll());
    }

    private double maxScroll() {
        return DinosaurPanelRules.maxScroll(shown.size() * ROW, layout.viewport());
    }

    @Override
    public void tick() {
        super.tick();
        if (tab == TOOLS) {
            tools.tick();
            return;
        }
        readRoster();
        if (++ticks % REFRESH_TICKS == 0) refresh();
    }

    // -- drawing: the inside, the page, then the frame, the tabs and the title; the widgets over them

    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.renderBackground(graphics, mouseX, mouseY, partialTick);
        Box window = layout.window();
        HamonWindow.inside(graphics, theme, window.inside());
        if (tab == TOOLS) tools.render(graphics, mouseX, mouseY);
        else renderDinosaurs(graphics, mouseX, mouseY);
        HamonWindow.frame(graphics, theme, window);
        renderTabs(graphics);
        HamonWindow.title(graphics, font, Component.translatable(DinosaurPanelRules.titleKey(tab == TOOLS)), window);
    }

    /** IJojoMenuScreen.renderTabs' right side in the window's colour: over its edge, each with its ability's icon. */
    private void renderTabs(GuiGraphics graphics) {
        Box window = layout.window();
        int x = DinosaurPanelLayout.rightTabX(window);
        for (int index = 0; index < DinosaurToolPage.TABS; index++) {
            int y = DinosaurPanelLayout.rightTabY(window, index);
            HamonWindow.tab(graphics, theme, x, y, DinosaurToolPage.tabU(index), DinosaurToolPage.tabV(index == tab));
            RenderSystem.enableBlend();
            graphics.blit(TAB_ICONS.get(index), x + 6, y + 6, 16, 16, 0.0F, 0.0F, 32, 32, 32, 32);
            RenderSystem.disableBlend();
        }
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        Box window = layout.window();
        int over = DinosaurToolPage.tabAt(mouseX, mouseY, window.x(), window.y(), window.width());
        if (over >= 0) {
            setTooltipForNextRenderPass(JojoMenuTabTooltips.vanillaLines(Component.translatable(TAB_NAMES.get(over)), List.of(), font::split));
        }
        else if (tab == TOOLS) {
            tools.renderTooltip(mouseX, mouseY);
        }
        else if (rowAt(mouseX, mouseY) != null && DinosaurPanelRules.opensPage(mouseX, layout.rowRight())) {
            setTooltipForNextRenderPass(font.split(Component.translatable(TEXT + "open_page"), ChooseDinosaurScreen.TOOLTIP_WRAP));
        }
        orderHovers.forEach((button, says) -> hoverBox.offer(button, says, mouseX, mouseY));
        hoverBox.render(graphics, font, mouseX, mouseY);
    }

    private void renderDinosaurs(GuiGraphics graphics, int mouseX, int mouseY) {
        int left = layout.left();
        int top = layout.listTop();
        int bottom = layout.listBottom();
        if (search != null) search.render(graphics, mouseX, mouseY);
        graphics.enableScissor(left, top, layout.rowRight(), bottom);
        int offset = (int) Math.round(scroll);
        int first = offset / ROW;
        int y = top - offset % ROW;
        for (int i = first; i < shown.size() && y < bottom; i++) {
            renderRow(graphics, shown.get(i), y, mouseX, mouseY);
            y += ROW;
        }
        graphics.disableScissor();
        grip.bar(layout.scrollX(), top, HamonLayout.SCROLL_BAR_WIDTH, layout.viewport())
                .area(left, top, layout.rowRight(), bottom);
        grip.renderHamon(graphics, theme);
        if (status != null) {
            HamonWindow.text(graphics, font, theme, Component.literal(PaperKit.oneLine(font, status.getString(), layout.width())),
                    left, layout.statusY(), theme.bad);
        }
    }

    // vanilla's check box, the dinosaur's model, its line, and the arrow to its own page at the row's end
    private void renderRow(GuiGraphics graphics, Row row, int y, int mouseX, int mouseY) {
        int x = layout.left();
        boolean over = row == rowAt(mouseX, mouseY);
        boolean onArrow = over && DinosaurPanelRules.opensPage(mouseX, layout.rowRight());
        boolean ticked = picked.contains(row.entityId());
        boolean lit = over && !onArrow;
        RenderSystem.enableBlend();
        graphics.blitSprite(ticked ? lit ? CHECKED_LIT : CHECKED : lit ? CHECKBOX_LIT : CHECKBOX, x, y + (ROW - CHECK) / 2,
                CHECK, CHECK);
        RenderSystem.disableBlend();
        ScaryDinosaurType size = ScaryDinosaurType.fromId(row.size());
        DinosaurPortrait.render(graphics, DinosaurKinds.resolve(true, row.kind(), size), size, x + CHECK + 3, y + 1, PORTRAIT);
        int textX = x + CHECK + 3 + PORTRAIT + 3;
        int room = layout.rowRight() - DinosaurPanelRules.PAGE_ARROW - textX - 2;
        HamonWindow.text(graphics, font, theme, Component.literal(PaperKit.oneLine(font, line(row).getString(), room)), textX,
                y + (ROW - 8) / 2, lit ? theme.heading : theme.text);
        Component arrow = Component.literal("›");
        HamonWindow.text(graphics, font, theme, arrow,
                layout.rowRight() - (DinosaurPanelRules.PAGE_ARROW + font.width(arrow)) / 2, y + (ROW - 8) / 2,
                onArrow ? theme.heading : theme.soft);
    }

    @Nullable
    private Row rowAt(double mouseX, double mouseY) {
        if (tab != DINOSAURS || grip.held() || mouseX < layout.left() || mouseX >= layout.rowRight()
                || mouseY < layout.listTop() || mouseY >= layout.listBottom()) {
            return null;
        }
        int index = (int) (DinosaurPanelRules.drawnOffset(mouseY - layout.listTop(), scroll) / ROW);
        return index >= 0 && index < shown.size() ? shown.get(index) : null;
    }

    /** That dinosaur's own page, the core's creature panel; the server checks it as for a right-click, near or far. */
    private void openPage(Row row) {
        PacketDistributor.sendToServer(ClFollowerPanelPacket.open(row.uuid()));
    }

    /** A dinosaur's row: kind, size, health, hidden, live orders. */
    private static MutableComponent line(Row row) {
        MutableComponent line = Component.translatable("dinosaur_kind." + row.kind().getNamespace() + "." + row.kind().getPath())
                .append(" ")
                .append(Component.translatable("scary_monsters.choose_dinosaur.size." + row.size()))
                .append(" ")
                .append(Component.translatable(TEXT + "health", Mth.ceil(row.health()), Mth.ceil(row.maxHealth())));
        if (row.hidden()) line.append(" ").append(Component.translatable(TEXT + "hidden"));
        for (Active order : row.orders()) line.append("  ").append(describe(order));
        return line;
    }

    private static Component describe(Active order) {
        Component name = Component.translatable(
                DinosaurPanelRules.orderKey(order.id().getNamespace(), order.id().getPath(), order.mode()));
        if (order.unlimited()) return name;
        int seconds = Math.max(0, order.ticksLeft() / 20);
        return Component.translatable(TEXT + "active", name, seconds / 60, String.format("%02d", seconds % 60));
    }

    /** A tab opens its page with the core menu's page turn; the page it leaves keeps nothing on screen. */
    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        hoverBox.cancel();
        Box window = layout.window();
        int clicked = DinosaurToolPage.tabAt(mouseX, mouseY, window.x(), window.y(), window.width());
        if (button == 0 && clicked >= 0) {
            if (clicked != tab) {
                tab = clicked;
                minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.BOOK_PAGE_TURN, 1.0F));
                rebuildWidgets();
                if (tab == DINOSAURS) refresh();
            }
            return true;
        }
        if (tab == TOOLS) return tools.mouseClicked(mouseX, mouseY, button) || super.mouseClicked(mouseX, mouseY, button);
        if (search != null && search.clicked(mouseX, mouseY, button)) return true;
        if (grip.mouseClicked(mouseX, mouseY, button)) return true;
        Row row = rowAt(mouseX, mouseY);
        if (button == 0 && row != null) {
            if (DinosaurPanelRules.opensPage(mouseX, layout.rowRight())) {
                openPage(row);
                return true;
            }
            int id = row.entityId();
            if (!picked.remove(id)) picked.add(id);
            minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F));
            status = null;
            return true;
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        hoverBox.cancel();
        if (tab == TOOLS) return super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
        return grip.mouseDragged(mouseY, button) || super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        if (tab == TOOLS) return super.mouseReleased(mouseX, mouseY, button);
        boolean released = grip.mouseReleased(button);
        return super.mouseReleased(mouseX, mouseY, button) || released;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        hoverBox.cancel();
        if (tab == DINOSAURS && grip.over(mouseX, mouseY)) {
            scroll = Mth.clamp(scroll - scrollY * ROW, 0.0D, maxScroll());
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    /** Page Up and Page Down turn a page of the list; Home and End go to its ends unless the search has the keys. */
    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (tab == TOOLS) return tools.pageKey(keyCode) || super.keyPressed(keyCode, scanCode, modifiers);
        if (grip.pageKey(keyCode, search == null || !search.typing())) return true;
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public void removed() {
        DinosaurPortrait.clear();
        super.removed();
    }
}
