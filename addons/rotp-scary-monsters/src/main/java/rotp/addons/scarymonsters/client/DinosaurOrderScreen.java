package rotp.addons.scarymonsters.client;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import javax.annotation.Nullable;

import com.mojang.blaze3d.systems.RenderSystem;

import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Renderable;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.narration.NarratableEntry;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.neoforged.neoforge.network.PacketDistributor;
import rotp.addons.scarymonsters.ScaryMonstersAddon;
import rotp.addons.scarymonsters.command.DinosaurCommand.Active;
import rotp.addons.scarymonsters.command.DinosaurCommand.Row;
import rotp.addons.scarymonsters.network.DinosaurOrderPayload;
import rotp.addons.scarymonsters.network.DinosaurRosterPayload;
import rotp.addons.scarymonsters.network.DinosaurRosterRequestPayload;
import rotp.core.api.creature.CoreOrders;
import rotp.core.api.creature.Stance;
import rotp.core.client.ui.screen_jojomenu.IJojoMenuScreen;
import rotp.core.client.ui.screen_jojomenu.JojoMenuTabTooltips;
import rotp.core.client.ui.utils.ScrollGrip;
import rotp.core.client.ui.utils.SearchQuery;
import rotp.core.client.ui.utils.tooltip.TooltipParams;
import rotp.core.config.client.screen.PaperKit;
import rotp.core.network.c2s.ClFollowerPanelPacket;

/**
 * Dinosaur Orders (Scary's panel until the core's shared order screen), with the core JoJo menu's right-side tabs
 * (design 7.1): Dinosaurs and Dinosaurized Tools ({@link DinosaurToolsTab}); the panel opens on the tab last open.
 * Dinosaurs: the user's dinosaurs within the core's order reach with their live orders, and the core's orders for those
 * he picks. An order that needs a target, a point or a hiding place takes what he aimed at as he opened the panel; a
 * Stance order takes the stance shown. The list has the Gold Experience picker's search (mod: words) and the paper bar
 * to drag and page; an order goes to the ticked dinosaurs the search shows. A row's arrow opens that dinosaur's own page
 * (the core's creature panel), where the orders of its kind, size and source are. The game goes on behind it, and the
 * roster is asked for again every second. The Tools tab shows the server's answers to its buttons on the tab.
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
    private static final int ROW_HEIGHT = 14;
    private static final int GAP = 4;
    private static final int COLUMNS = 3;
    private static final int REFRESH_TICKS = 20;
    private static int stance = 1;
    private static String searchText = "";

    private final DinosaurToolsTab tools = new DinosaurToolsTab(this);
    private final DinosaurHoverBox hoverBox = new DinosaurHoverBox();
    // what each order button of the Dinosaurs page does, said in the hover box
    private final Map<PaperKit.Action, Component> orderHovers = new IdentityHashMap<>();
    private final Set<Integer> picked = new LinkedHashSet<>();
    private List<Row> rows = List.of();
    private List<Row> shown = List.of();
    private int seen = -1;
    private int left;
    private int top;
    private int windowWidth;
    private int windowHeight;
    private int listTop;
    private int listBottom;
    private double scroll;
    private int ticks;
    private Component status;
    private PaperKit.Action stanceButton;
    @Nullable private PaperKit.Field search;
    @Nullable private PaperKit.Action clearSearch;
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

    /** The window stays centred; the tabs stand out of its right side, so it leaves them room. */
    @Override
    protected void init() {
        windowWidth = Math.min(width - 16 - 2 * (IJojoMenuScreen.TAB_LENGTH - 4), 330);
        windowHeight = Math.min(height - 16, 270);
        left = (width - windowWidth) / 2;
        top = (height - windowHeight) / 2;
        orderHovers.clear();
        if (tab == TOOLS) tools.init(left, top, windowWidth, windowHeight);
        else initDinosaurs();
    }

    Font font() {
        return font;
    }

    Minecraft minecraft() {
        return minecraft;
    }

    <T extends GuiEventListener & Renderable & NarratableEntry> T add(T widget) {
        return addRenderableWidget(widget);
    }

    private void initDinosaurs() {
        int inner = windowWidth - 24;
        int step = PaperKit.CONTROL_HEIGHT + GAP;
        int searchY = top + 22;
        int clearX = left + windowWidth - 12 - PaperKit.CONTROL_HEIGHT;
        search = new PaperKit.Field(font, Component.translatable(ChooseDinosaurScreen.SEARCH));
        search.setMaxLength(80);
        search.setHint(Component.translatable(ChooseDinosaurScreen.SEARCH).withColor(PaperKit.INK_FAINT & 0xFFFFFF));
        search.place(left + 12, searchY, clearX - GAP - left - 12, PaperKit.CONTROL_HEIGHT);
        search.setValue(searchText);
        search.setTooltip(Tooltip.create(Component.translatable(ChooseDinosaurScreen.SEARCH + ".tip")));
        search.setResponder(this::searched);
        addRenderableWidget(search);
        clearSearch = addRenderableWidget(new PaperKit.Action(clearX, searchY, PaperKit.CONTROL_HEIGHT,
                PaperKit.CONTROL_HEIGHT, Component.literal("×"), () -> {
                    if (search != null) search.setValue("");
                }));
        clearSearch.setTooltip(Tooltip.create(Component.translatable(ChooseDinosaurScreen.SEARCH + ".clear")));
        clearSearch.active = !searchText.isEmpty();
        int buttonsTop = top + windowHeight - 8 - 4 * step + GAP;
        int buttonWidth = (inner - (COLUMNS - 1) * GAP) / COLUMNS;
        for (int index = 0; index < ORDERS.size(); index++) {
            ResourceLocation id = ORDERS.get(index);
            PaperKit.Action button = addRenderableWidget(new PaperKit.Action(
                    left + 12 + (index % COLUMNS) * (buttonWidth + GAP), buttonsTop + (index / COLUMNS) * step,
                    buttonWidth, PaperKit.CONTROL_HEIGHT, Component.translatable("jojo_ripples.order." + id.getPath()),
                    () -> order(id)));
            orderHovers.put(button, Component.translatable("jojo_ripples.order." + id.getPath() + ".desc"));
        }
        int lastY = buttonsTop + 3 * step;
        int quarter = (inner - 3 * GAP) / 4;
        stanceButton = addRenderableWidget(new PaperKit.Action(left + 12, lastY, quarter, PaperKit.CONTROL_HEIGHT,
                stanceLabel(), this::cycleStance));
        addRenderableWidget(new PaperKit.Action(left + 12 + quarter + GAP, lastY, quarter, PaperKit.CONTROL_HEIGHT,
                Component.translatable(TEXT + "all"), this::pickAll));
        addRenderableWidget(new PaperKit.Action(left + 12 + 2 * (quarter + GAP), lastY, quarter, PaperKit.CONTROL_HEIGHT,
                Component.translatable(TEXT + "none"), picked::clear));
        addRenderableWidget(new PaperKit.Action(left + 12 + 3 * (quarter + GAP), lastY, quarter, PaperKit.CONTROL_HEIGHT,
                Component.translatable(TEXT + "refresh"), this::refresh));
        listTop = searchY + PaperKit.CONTROL_HEIGHT + 6;
        listBottom = buttonsTop - 22;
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
        if (clearSearch != null) clearSearch.active = !value.isEmpty();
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
        return DinosaurPanelRules.maxScroll(shown.size() * ROW_HEIGHT, listBottom - listTop);
    }

    private int barX() {
        return left + windowWidth - 8 - PaperKit.SCROLL_BAR_WIDTH;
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

    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.renderBackground(graphics, mouseX, mouseY, partialTick);
        graphics.blitSprite(PaperKit.WINDOW, left, top, windowWidth, windowHeight);
        renderTabs(graphics);
    }

    /** IJojoMenuScreen.renderTabs' right side: over the window's edge, each with its ability's icon. */
    private void renderTabs(GuiGraphics graphics) {
        int x = left + windowWidth - 4;
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        for (int index = 0; index < DinosaurToolPage.TABS; index++) {
            int y = top + index * IJojoMenuScreen.TAB_WIDTH;
            graphics.blit(IJojoMenuScreen.TABS_TEXTURE, x, y, DinosaurToolPage.tabU(index), DinosaurToolPage.tabV(index == tab),
                    IJojoMenuScreen.TAB_LENGTH, IJojoMenuScreen.TAB_WIDTH);
            graphics.blit(TAB_ICONS.get(index), x + 6, y + 6, 16, 16, 0.0F, 0.0F, 32, 32, 32, 32);
        }
        RenderSystem.disableBlend();
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        Component name = Component.translatable(DinosaurPanelRules.titleKey(tab == TOOLS)).withStyle(ChatFormatting.BOLD);
        PaperKit.text(graphics, font, name, left + (windowWidth - font.width(name)) / 2, top + 9, PaperKit.INK);
        if (tab == TOOLS) tools.render(graphics, mouseX, mouseY);
        else renderDinosaurs(graphics, mouseX, mouseY);
        int over = DinosaurToolPage.tabAt(mouseX, mouseY, left, top, windowWidth);
        if (over >= 0) {
            setTooltipForNextRenderPass(JojoMenuTabTooltips.lines(Component.translatable(TAB_NAMES.get(over)), List.of(), font::split));
            TooltipParams.set(TooltipParams.paperStyle());
        }
        orderHovers.forEach((button, says) -> hoverBox.offer(button, says, mouseX, mouseY));
        hoverBox.render(graphics, font, mouseX, mouseY);
    }

    private void renderDinosaurs(GuiGraphics graphics, int mouseX, int mouseY) {
        graphics.fill(left + 8, listTop - 3, left + windowWidth - 8, listTop - 2, PaperKit.LINE_SOFT);
        graphics.fill(left + 8, listBottom + 2, left + windowWidth - 8, listBottom + 3, PaperKit.LINE_SOFT);
        if (rows.isEmpty()) {
            PaperKit.text(graphics, font, Component.translatable(TEXT + "empty"), left + 14, listTop + 4, PaperKit.INK_SOFT);
        }
        else if (shown.isEmpty()) {
            PaperKit.text(graphics, font, Component.translatable(TEXT + "no_match"), left + 14, listTop + 4, PaperKit.INK_SOFT);
        }
        graphics.enableScissor(left + 8, listTop, left + windowWidth - 8, listBottom);
        int y = listTop - (int) scroll;
        for (Row row : shown) {
            if (y + ROW_HEIGHT >= listTop && y <= listBottom) renderRow(graphics, row, y, mouseX, mouseY);
            y += ROW_HEIGHT;
        }
        graphics.disableScissor();
        double max = maxScroll();
        PaperKit.scrollShadows(graphics, left + 8, listTop, left + windowWidth - 8, listBottom, scroll > 0.5D,
                max > 0 && scroll < max - 0.5D);
        grip.bar(barX(), listTop, PaperKit.SCROLL_BAR_WIDTH, listBottom - listTop)
                .area(left + 8, listTop, barX(), listBottom)
                .renderPaper(graphics, mouseX, mouseY);
        Component hint = status != null ? status : Component.translatable(TEXT + "aim_hint");
        PaperKit.text(graphics, font, Component.literal(PaperKit.oneLine(font, hint.getString(), windowWidth - 24)),
                left + 12, listBottom + 7, status != null ? PaperKit.ERROR : PaperKit.INK_FAINT);
    }

    private void renderRow(GuiGraphics graphics, Row row, int y, int mouseX, int mouseY) {
        int x = left + 12;
        boolean over = mouseX >= left + 8 && mouseX < barX() - 2 && mouseY >= y && mouseY < y + ROW_HEIGHT
                && mouseY >= listTop && mouseY < listBottom && !grip.held();
        if (over) graphics.fill(left + 8, y, barX() - 2, y + ROW_HEIGHT, PaperKit.HOVER);
        PaperKit.tickBox(graphics, x, y + 1, picked.contains(row.entityId()), true, over);
        PaperKit.text(graphics, font, Component.literal(PaperKit.oneLine(font, line(row).getString(),
                windowWidth - 46 - DinosaurPanelRules.PAGE_ARROW)), x + 15, y + 3, PaperKit.INK);
        int arrowRight = barX() - 2;
        boolean onArrow = over && DinosaurPanelRules.opensPage(mouseX, arrowRight);
        Component arrow = Component.literal("›").withStyle(ChatFormatting.BOLD);
        PaperKit.text(graphics, font, arrow, arrowRight - (DinosaurPanelRules.PAGE_ARROW + font.width(arrow)) / 2, y + 3,
                onArrow ? PaperKit.INK : PaperKit.INK_FAINT);
        if (onArrow) setTooltipForNextRenderPass(Component.translatable(TEXT + "open_page"));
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
        int clicked = DinosaurToolPage.tabAt(mouseX, mouseY, left, top, windowWidth);
        if (button == 0 && clicked >= 0) {
            if (clicked != tab) {
                tab = clicked;
                minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.BOOK_PAGE_TURN, 1.0F));
                rebuildWidgets();
                if (tab == DINOSAURS) refresh();
            }
            return true;
        }
        if (tab == TOOLS) return super.mouseClicked(mouseX, mouseY, button);
        if (grip.mouseClicked(mouseX, mouseY, button)) return true;
        if (button == 0 && mouseY >= listTop && mouseY < listBottom && mouseX >= left + 8 && mouseX < barX() - 2) {
            int index = (int) ((mouseY - listTop + scroll) / ROW_HEIGHT);
            if (index >= 0 && index < shown.size()) {
                if (DinosaurPanelRules.opensPage(mouseX, barX() - 2)) {
                    openPage(shown.get(index));
                    return true;
                }
                int id = shown.get(index).entityId();
                if (!picked.remove(id)) picked.add(id);
                status = null;
                return true;
            }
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
        if (tab == DINOSAURS && mouseY >= listTop && mouseY < listBottom) {
            scroll = Mth.clamp(scroll - scrollY * ROW_HEIGHT, 0.0D, maxScroll());
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    /** Page Up and Page Down turn a page of the list; Home and End go to its ends unless the search has the keys. */
    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (tab == TOOLS) return tools.pageKey(keyCode) || super.keyPressed(keyCode, scanCode, modifiers);
        if (grip.pageKey(keyCode, search == null || !search.isFocused())) return true;
        return super.keyPressed(keyCode, scanCode, modifiers);
    }
}
