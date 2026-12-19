package rotp.core.impl.stands.goldexperience.client;

import rotp.core.client.ui.utils.CjkText;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import javax.annotation.Nullable;

import org.lwjgl.glfw.GLFW;

import rotp.core.api.creature.LifeformBudget;
import rotp.core.client.input.InputHandler;
import rotp.core.client.input.controlscheme.ClientKey;
import rotp.core.client.ui.hamonkit.HamonLayout;
import rotp.core.client.ui.hamonkit.HamonLayout.Box;
import rotp.core.client.ui.hamonkit.HamonSearchField;
import rotp.core.client.ui.hamonkit.HamonTheme;
import rotp.core.client.ui.hamonkit.HamonThemes;
import rotp.core.client.ui.hamonkit.HamonWindow;
import rotp.core.client.ui.screen.follower.RowHoverClock;
import rotp.core.client.ui.screen_jojomenu.IJojoMenuScreen;
import rotp.core.client.ui.screen_jojomenu.JojoMenuTabs;
import rotp.core.client.ui.screen_jojomenu.Tab;
import rotp.core.client.textsymbols.IconSymbols;
import rotp.core.client.ui.utils.SearchQuery;
import rotp.core.client.ui.screen_jojomenu.TabCategory;
import rotp.core.config.client.screen.PaperKit;
import rotp.core.impl.stands.goldexperience.GECreatedLifeformEffect;
import rotp.core.impl.stands.goldexperience.GETransformationEntity;
import rotp.core.impl.stands.goldexperience.GoldExperienceLifeformRoster;
import rotp.core.impl.stands.goldexperience.GoldExperienceLifeformRoster.Answer;
import rotp.core.impl.stands.goldexperience.GoldExperienceLifeformRoster.Row;
import rotp.core.network.c2s.ClGELifeformRosterPacket;
import rotp.core.network.s2c.TrGELifeformRosterPacket;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.standpower.StandPower;
import com.mojang.blaze3d.platform.InputConstants;

import net.minecraft.ChatFormatting;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.tooltip.BelowOrAboveWidgetTooltipPositioner;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipPositioner;
import net.minecraft.client.gui.screens.inventory.tooltip.DefaultTooltipPositioner;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * The menu of a Gold Experience user's lifeforms, a page of the JoJo menu in the Hamon window as Choose Lifeform's:
 * the life points over the long bar, every lifeform he made, nearest first, each in its slot with its own Revert (or
 * Remove) button, and the search under them. Revert opens it when it is pressed aimed at none of them. The server sends
 * the rows and decides every revert; this only asks.
 */
public class GoldExperienceLifeformsScreen extends Screen implements IJojoMenuScreen {
    private static final String TEXT = GoldExperienceLifeformText.TEXT;
    // from the inside's top, as Choose Lifeform: the points line, the long bar, the first slot
    private static final int TEXT_Y = 5;
    private static final int BAR_Y = 16;
    private static final int LIST_Y = 28;
    // the search's row, this far above the inside's bottom; the slots end GAP above it
    private static final int BOTTOM = 26;
    private static final int GAP = 4;
    private static String savedSearch = "";
    private static final int REFRESH_TICKS = 10;
    private static final long NOTICE_MILLIS = 4000;
    private static final long TOOLTIP_DELAY_MILLIS = 350;
    private static final long REVERT_SPACING_MILLIS = 400;

    private final Tab tab;
    // the key that opened it from Revert: once let go, pressing it again closes the menu
    @Nullable private final ClientKey openedBy;
    private boolean openKeyReleased;
    // a key GLFW knows only by its scancode cannot be asked whether it is down: it is while the input handler holds its
    // press (the menu opens inside that press; a release before the menu ends it there, one after comes here)
    private boolean scancodeLetGo;
    private HamonTheme theme = HamonThemes.neutral();
    private Box window = new Box(0, 0, HamonLayout.WIDTH, HamonLayout.HEIGHT);
    // the long bar's units, and its ends, which the list and the search line up with
    private int barUnits;
    private int left;
    private int right;
    @Nullable private GoldExperienceLifeformList list;
    @Nullable private List<Row> rows;
    private final Set<UUID> pending = new HashSet<>();
    private int ticks;
    private int ticksSinceRows;
    @Nullable private Component notice;
    private boolean noticeGood;
    private long noticeUntil;
    private final RowHoverClock rowHover = new RowHoverClock();
    private long lastRevertAsked = Long.MIN_VALUE / 2;
    // the user's life points as the last rows came with them, and the records holding them (NONE until rows come)
    private LifeformBudgetView budget = LifeformBudgetView.NONE;
    private SearchQuery query = SearchQuery.parse(savedSearch);
    @Nullable private HamonSearchField searchBox;
    @Nullable private ScreenRectangle meterBox;

    public GoldExperienceLifeformsScreen(Tab tab, @Nullable ClientKey openedBy) {
        super(Component.translatable(TEXT + "title"));
        this.tab = tab;
        this.openedBy = openedBy;
    }

    public static void openOnRevert() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen == null) {
            mc.setScreen(new GoldExperienceLifeformsScreen(JojoMenuTabs.STAND_LIFEFORMS, InputHandler.lastActionKey));
        }
    }

    public static void onRoster(TrGELifeformRosterPacket packet) {
        if (Minecraft.getInstance().screen instanceof GoldExperienceLifeformsScreen screen) {
            screen.receive(packet);
        }
    }

    /** Whether the Stand has a Revert (Gold Experience's, or one an add-on reuses), which this menu belongs to. */
    public static boolean hasMenu(@Nullable StandPower power) {
        Ability revert = power != null ? GoldExperienceLifeformRoster.revertAbility(power) : null;
        return revert != null && revert.isAbilityUnlocked(power);
    }

    Font font() {
        return font;
    }

    HamonTheme theme() {
        return theme;
    }

    @Override
    public int getWindowX(Screen screen) {
        return (screen.width - window.width()) / 2;
    }

    @Override
    public int getWindowY(Screen screen) {
        return (screen.height - window.height()) / 2;
    }

    @Override
    public int getWindowWidth() {
        return window.width();
    }

    @Override
    public int getWindowHeight() {
        return window.height();
    }

    @Override
    public TabCategory getTabCategory() {
        return tab.getCategory();
    }

    @Override
    public Tab getTab() {
        return tab;
    }

    private int textY() {
        return window.inside().y() + TEXT_Y;
    }

    private int barY() {
        return window.inside().y() + BAR_Y;
    }

    private int listTop() {
        return window.inside().y() + LIST_Y;
    }

    private int bottomY() {
        return window.inside().bottom() - BOTTOM;
    }

    @Override
    protected void init() {
        theme = HamonThemes.current();
        window = HamonLayout.window(width, height);
        Box inside = window.inside();
        barUnits = HamonLayout.barUnitsFor(inside.width() - 16);
        left = inside.x() + (inside.width() - HamonLayout.barLength(barUnits)) / 2;
        right = left + HamonLayout.barLength(barUnits);
        // the search first, as Tab goes: the permanent lifeforms only add up
        searchBox = new HamonSearchField(font, Component.translatable("jojo.ge_lifeform.search_field"));
        searchBox.setHint(Component.translatable("jojo_ripples.config.screen.search.hint"));
        searchBox.place(left, bottomY(), right - left, HamonSearchField.HEIGHT);
        searchBox.setValue(savedSearch);
        searchBox.setResponder(value -> {
            savedSearch = value;
            query = SearchQuery.parse(value);
            if (list != null && rows != null) {
                list.show(shownRows(), false);
            }
        });
        addRenderableWidget(searchBox);
        double scroll = list != null ? list.getScrollAmount() : 0;
        // the list reaches 6 left of the slots, where its rows start, and ends with its bar at the long bar's end
        int listY = listTop() - GoldExperienceLifeformList.SLOT_TOP;
        int listBottom = bottomY() - GAP + GoldExperienceLifeformList.SLOT_TOP;
        list = addRenderableWidget(new GoldExperienceLifeformList(minecraft, this, left - 6, listY, right - left + 6,
                Math.max(GoldExperienceLifeformList.ROW_HEIGHT, listBottom - listY)));
        if (rows != null) {
            list.show(shownRows(), false);
        }
        list.setScrollAmount(scroll);
        if (rows == null) {
            askForRows();
        }
    }

    private void askForRows() {
        PacketDistributor.sendToServer(ClGELifeformRosterPacket.list());
    }

    void requestRevert(Row row) {
        long now = Util.getMillis();
        // the rows close up as one goes: the second click of a double click would land on the next one
        if (now - lastRevertAsked >= REVERT_SPACING_MILLIS && pending.add(row.id())) {
            lastRevertAsked = now;
            PacketDistributor.sendToServer(ClGELifeformRosterPacket.revert(row.id()));
        }
    }

    // a permanent lifeform's row: its Forget button takes it off the panel; the creature stays
    void requestForget(Row row) {
        long now = Util.getMillis();
        if (now - lastRevertAsked >= REVERT_SPACING_MILLIS && pending.add(row.id())) {
            lastRevertAsked = now;
            PacketDistributor.sendToServer(ClGELifeformRosterPacket.forget(row.id()));
        }
    }

    boolean isPending(UUID id) {
        return pending.contains(id);
    }

    private void receive(TrGELifeformRosterPacket packet) {
        rows = packet.rows();
        ticksSinceRows = 0;
        budget = budgetView(packet.budget(), rows, minecraft != null && minecraft.level != null ? minecraft.level.getGameTime() : 0L);
        if (packet.answer() != Answer.NONE) {
            pending.clear();
            showAnswer(packet.answer(), packet.subject());
        }
        else {
            pending.removeIf(id -> rows.stream().noneMatch(row -> row.id().equals(id)));
        }
        if (list != null) {
            list.show(shownRows(), keepsOrder());
        }
    }

    // the rows the search keeps: by the lifeform's name, its kind's name and id, its mod, and a gene copy's Stand
    private List<Row> shownRows() {
        if (rows == null || query.isEmpty()) {
            return rows != null ? rows : List.of();
        }
        return rows.stream().filter(row -> {
            String kind = TrGELifeformRosterPacket.kindName(row.type()).getString();
            ResourceLocation stand = row.standId();
            return rowMatches(query, row.name() != null ? row.name().getString() : kind, kind,
                    row.type() != null ? row.type().toString() : "", stand != null ? LifeformStandHead.name(stand).getString() : null);
        }).toList();
    }

    /** A lifeform by its own name, its kind's name and id (mod: by the id's mod), and a gene copy's Stand's name. */
    public static boolean rowMatches(SearchQuery query, String name, String kindName, String kindId, @Nullable String standName) {
        if (query.isEmpty()) {
            return true;
        }
        String modName = SearchQuery.modName(SearchQuery.namespace(kindId));
        return standName != null ? query.matchesId(name, kindId, modName, kindName, standName)
                : query.matchesId(name, kindId, modName, kindName);
    }

    /** A gene copy's ticks left now, counted on from the row; -1 for a lifeform that is no copy. */
    long copyTicksLeft(Row row) {
        return copyTicksLeft(row, ticksSinceRows);
    }

    /** A gene copy's ticks left {@code elapsed} ticks after its row came; -1 for a lifeform that is no copy. */
    public static long copyTicksLeft(Row row, long elapsed) {
        long sent = row.geneCopyTicksLeft();
        return sent < 0 ? -1L : Math.max(0L, sent - Math.max(0L, elapsed));
    }

    /** Its Stand, a gene copy's or one it was born with; null for none. */
    @Nullable
    ResourceLocation standId(Row row) {
        return row.standId();
    }

    /**
     * The meter's view of the roster packet's budget: the rows that still hold points are its records, each with the
     * ticks it had left when the rows came ({@code heardAt}, game time): a copy until it turns back, any other until it
     * turns permanent. NONE until the server has told a budget.
     */
    public static LifeformBudgetView budgetView(@Nullable LifeformBudget budget, List<Row> rows, long heardAt) {
        if (budget == null) {
            return LifeformBudgetView.NONE;
        }
        List<LifeformBudgetView.Held> held = new ArrayList<>();
        for (Row row : rows) {
            if (row.lifeformPoints() <= 0) {
                continue;
            }
            boolean copy = row.geneCopyTicksLeft() >= 0;
            long left = copy ? row.geneCopyTicksLeft() : Math.max(0L, GECreatedLifeformEffect.COUNTED_TICKS - row.age());
            String name = row.name() != null ? row.name().getString() : TrGELifeformRosterPacket.kindName(row.type()).getString();
            held.add(new LifeformBudgetView.Held(name, row.lifeformPoints(), left, copy));
        }
        return new LifeformBudgetView(budget.used(), budget.cap(), held, heardAt);
    }

    /**
     * What a row says of its points: the time icon and "counts 6:41 · 2 points" while it counts, "gene · 0:42 left · 8
     * points" for a gene copy, "permanent" once it is; a narrow row only the time and the points.
     */
    @Nullable
    Component holdsText(Row row, boolean roomy) {
        String key;
        long left;
        long copyLeft = copyTicksLeft(row);
        if (copyLeft >= 0) {
            key = "menu.copy";
            left = copyLeft;
        }
        else if (liveCounts(row)) {
            key = "menu.counting";
            left = GECreatedLifeformEffect.COUNTED_TICKS - liveAge(row);
        }
        else {
            return isPending(row.id()) ? null : Component.translatable(LifeformPointsMeter.TEXT + "menu.permanent");
        }
        return holdsText(key, GoldExperienceLifeformText.age(left), row.lifeformPoints(), roomy);
    }

    /**
     * A row tooltip's line on life points: what it holds and until when (a gene copy until it turns back into its item,
     * any other until it turns permanent), or that it holds none any more.
     */
    public static Component holdsLine(long copyLeft, boolean counts, long countedLeft, int points) {
        if (points > 0 && copyLeft >= 0) {
            return Component.translatable(TEXT + "tooltip.holds_copy", LifeformPointsMeter.points(points),
                    GoldExperienceLifeformText.age(copyLeft));
        }
        if (points > 0 && counts) {
            return Component.translatable(TEXT + "tooltip.holds", LifeformPointsMeter.points(points),
                    GoldExperienceLifeformText.age(countedLeft));
        }
        return Component.translatable(TEXT + "tooltip.holds_none");
    }

    public static MutableComponent holdsText(String key, String time, int points, boolean roomy) {
        MutableComponent text = Component.literal(IconSymbols.TIME + " ");
        text.append(roomy ? Component.translatable(LifeformPointsMeter.TEXT + key, time) : Component.literal(time));
        if (points > 0) {
            text.append(" · ").append(LifeformPointsMeter.points(points));
        }
        return text;
    }

    // the row under the pointer or the keyboard stays where it is until they leave the list
    private boolean keepsOrder() {
        if (list == null || minecraft == null) {
            return false;
        }
        double mouseX = minecraft.mouseHandler.xpos() * width / minecraft.getWindow().getScreenWidth();
        double mouseY = minecraft.mouseHandler.ypos() * height / minecraft.getWindow().getScreenHeight();
        return list.isMouseOver(mouseX, mouseY) || list.getFocused() != null && minecraft.getLastInputType().isKeyboard();
    }

    private void showAnswer(Answer answer, @Nullable Component subject) {
        Component name = subject != null ? subject : Component.empty();
        notice = switch (answer) {
            case REVERTED -> Component.translatable(TEXT + "answer.reverted", name);
            case GONE -> Component.translatable(TEXT + "answer.gone");
            case NOT_HERE -> Component.translatable(TEXT + "answer.not_here");
            case REFUSED -> Component.translatable(TEXT + "answer.refused");
            case PERMANENT -> Component.translatable(TEXT + "answer.permanent");
            case FORGOTTEN -> Component.translatable(TEXT + "answer.forgotten", name);
            case NONE -> null;
        };
        noticeGood = answer == Answer.REVERTED || answer == Answer.FORGOTTEN;
        noticeUntil = Util.getMillis() + NOTICE_MILLIS;
    }

    @Nullable
    private Entity clientEntity(Row row) {
        if (row.entityId() < 0 || minecraft == null || minecraft.level == null) {
            return null;
        }
        Entity entity = minecraft.level.getEntity(row.entityId());
        return entity != null && entity.isAlive() && entity.getUUID().equals(row.id()) ? entity : null;
    }

    /** Where the lifeform is now: as this client sees it when it can, else where the server last said. */
    @Nullable
    Vec3 livePos(Row row, float partialTick) {
        Entity entity = clientEntity(row);
        return entity != null ? entity.getPosition(partialTick) : row.pos();
    }

    /** The lifeform itself to draw, when this client has it (not while it still forms). */
    @Nullable
    Entity liveEntity(Row row) {
        Entity entity = clientEntity(row);
        return entity instanceof GETransformationEntity ? null : entity;
    }

    long liveAge(Row row) {
        return row.age() + ticksSinceRows;
    }

    boolean liveCounts(Row row) {
        return row.counts() && liveAge(row) < GECreatedLifeformEffect.COUNTED_TICKS;
    }

    @Override
    public void tick() {
        ticks++;
        ticksSinceRows++;
        if (ticks % REFRESH_TICKS == 0) {
            askForRows();
        }
        if (openedBy != null && !openKeyReleased && !isDown(openedBy)) {
            openKeyReleased = true;
        }
        if (!hasMenu(JojoMenuTabs.getPowerForMenu(PowerClass.STAND))) {
            onClose();
        }
    }

    private boolean isDown(ClientKey key) {
        InputConstants.Key vanillaKey = key.getVanillaKey();
        long window = minecraft.getWindow().getWindow();
        return switch (vanillaKey.getType()) {
            case MOUSE -> GLFW.glfwGetMouseButton(window, vanillaKey.getValue()) == GLFW.GLFW_PRESS;
            case KEYSYM -> GLFW.glfwGetKey(window, vanillaKey.getValue()) == GLFW.GLFW_PRESS;
            case SCANCODE -> !scancodeLetGo && minecraft.isWindowActive() && InputHandler.getInstance().isHeld(key, null);
        };
    }

    @Override
    public boolean keyReleased(int keyCode, int scanCode, int modifiers) {
        if (releasesOpeningScancode(openedBy, keyCode, scanCode)) {
            scancodeLetGo = true;
        }
        return super.keyReleased(keyCode, scanCode, modifiers);
    }

    /** Whether a release the menu hears is that of the scancode key that opened it. */
    public static boolean releasesOpeningScancode(@Nullable ClientKey openedBy, int keyCode, int scanCode) {
        return keyCode == GLFW.GLFW_KEY_UNKNOWN && openedBy != null
                && openedBy.equals(ClientKey.make(InputConstants.Type.SCANCODE, scanCode));
    }

    private boolean isOpeningKey(ClientKey pressed) {
        return openedBy != null && openKeyReleased && openedBy.equals(pressed);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        ClientKey pressed = ClientKey.make(keyCode == GLFW.GLFW_KEY_UNKNOWN ? InputConstants.Type.SCANCODE : InputConstants.Type.KEYSYM,
                keyCode == GLFW.GLFW_KEY_UNKNOWN ? scanCode : keyCode);
        // a letter typed into the search is not the key that opened the menu
        if (!(getFocused() instanceof EditBox) && isOpeningKey(pressed)) {
            onClose();
            return true;
        }
        // Page Up / Page Down turn the list's pages even from the search; Home and End stay the field's while it has the keys
        if (list != null && list.pageKey(keyCode, getFocused())) {
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button == GLFW.GLFW_MOUSE_BUTTON_LEFT && getTabAt(mouseX, mouseY, this) == tab) {
            return true;
        }
        if (clickTab(mouseX, mouseY, button, this)) {
            return true;
        }
        UUID clickedLifeform = hoveredLifeform(mouseX, mouseY);
        if (super.mouseClicked(mouseX, mouseY, button)) {
            rowHover.clicked(clickedLifeform);
            return true;
        }
        if (isOpeningKey(ClientKey.make(InputConstants.Type.MOUSE, button))) {
            onClose();
            return true;
        }
        return false;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    // as Choose Lifeform: the inside, the points line, the frame, the tabs and the title on it
    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.renderBackground(graphics, mouseX, mouseY, partialTick);
        HamonWindow.inside(graphics, theme, window.inside());
        renderTopLine(graphics);
        HamonWindow.frame(graphics, theme, window);
        renderTabs(graphics, this, theme);
        HamonWindow.title(graphics, font, title, window);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        renderEmptyMessage(graphics);
        renderRowTooltip(mouseX, mouseY);
        renderTips(graphics, mouseX, mouseY);
        renderTabTooltip(graphics, this, mouseX, mouseY, false);
    }

    // the life points at the left, an answer at the right for a while, the long bar under them
    private void renderTopLine(GuiGraphics graphics) {
        int y = textY();
        Component shownNotice = notice != null && Util.getMillis() < noticeUntil ? notice : null;
        int leftEnd = left;
        meterBox = null;
        if (budget.known()) {
            Component label = LifeformPointsMeter.label();
            Component amount = LifeformPointsMeter.amount(budget);
            int withLabel = font.width(label) + GAP + font.width(amount);
            if (meterLabel(right - left, shownNotice != null ? font.width(shownNotice) : 0, withLabel)) {
                leftEnd = HamonWindow.text(graphics, font, theme, label, leftEnd, y, theme.text) + GAP;
            }
            leftEnd = HamonWindow.text(graphics, font, theme, amount, leftEnd, y, budget.over() ? theme.bad : theme.text);
            meterBox = new ScreenRectangle(left, y - 1, right - left, barY() + HamonLayout.BAR_HEIGHT - y + 1);
        }
        if (shownNotice != null) {
            int room = right - leftEnd - 8;
            if (room >= 16) {
                String shown = PaperKit.oneLine(font, shownNotice.getString(), room);
                HamonWindow.text(graphics, font, theme, Component.literal(shown), right - font.width(shown), y,
                        noticeGood ? theme.good : theme.bad);
            }
        }
        float full = budget.known() && budget.cap() > 0 ? Math.min(1F, (float) budget.used() / budget.cap()) : 0F;
        HamonWindow.longBar(graphics, theme, left, barY(), barUnits, full, 0F);
    }

    /** Whether the points keep their label: only beside the whole answer and a gap of 8. */
    public static boolean meterLabel(int inner, int titleWidth, int meterWithLabel) {
        return inner - titleWidth - 8 >= meterWithLabel;
    }

    // only while the list is asked for: an empty list or search says nothing
    private void renderEmptyMessage(GuiGraphics graphics) {
        if (rows != null) {
            return;
        }
        Component text = Component.translatable(TEXT + "loading");
        List<FormattedCharSequence> lines = PaperKit.fit(font, text.getString(), right - left - 24, 3);
        int bottom = bottomY() - GAP;
        int y = listTop() + (bottom - listTop()) / 2 - lines.size() * 5;
        for (FormattedCharSequence line : lines) {
            HamonWindow.text(graphics, font, theme, line, left + (right - left - font.width(line)) / 2, y, theme.soft);
            y += 10;
        }
    }

    // over the points at once: the points held and by whom, each with its time counted on; the search's tip
    private void renderTips(GuiGraphics graphics, int mouseX, int mouseY) {
        List<Component> lines = null;
        ClientTooltipPositioner positioner = DefaultTooltipPositioner.INSTANCE;
        if (meterBox != null && meterBox.containsPoint(mouseX, mouseY)) {
            long now = minecraft.level != null ? minecraft.level.getGameTime() : 0L;
            List<Component> meter = LifeformPointsMeter.tooltip(budget, now);
            lines = new ArrayList<>();
            for (int i = 0; i < meter.size(); i++) {
                Component line = meter.get(i);
                lines.add(line.getStyle().getColor() != null ? line
                        : line.copy().withStyle(i == 0 ? ChatFormatting.WHITE : i == meter.size() - 1 ? ChatFormatting.DARK_GRAY
                                : ChatFormatting.GRAY));
            }
            positioner = new BelowOrAboveWidgetTooltipPositioner(meterBox);
        }
        else if (searchBox != null && !searchBox.overClear(mouseX, mouseY) && !searchBox.isFocused()
                && searchBox.isMouseOver(mouseX, mouseY)) {
            lines = List.of(Component.translatable("jojo_ripples.choose_lifeform.search_tip"));
        }
        if (lines != null) {
            LifeformTooltip.renderVanilla(graphics, font, lines, Math.min(230, Math.max(120, width - 40)), positioner,
                    mouseX, mouseY);
        }
    }

    @Nullable
    private UUID hoveredLifeform(double mouseX, double mouseY) {
        GoldExperienceLifeformList.Entry hovered = list != null ? list.entryAt(mouseX, mouseY) : null;
        return hovered != null ? hovered.id() : null;
    }

    private void renderRowTooltip(int mouseX, int mouseY) {
        if (list == null) {
            return;
        }
        GoldExperienceLifeformList.Entry hovered = list.entryAt(mouseX, mouseY);
        boolean due = rowHover.due(hovered != null ? hovered.id() : null, Util.getMillis(), TOOLTIP_DELAY_MILLIS);
        GoldExperienceLifeformList.Entry shown = null;
        int anchorX = mouseX;
        if (hovered != null && due) {
            shown = hovered;
        }
        else if (hovered == null && minecraft.getLastInputType().isKeyboard() && list.getFocused() != null) {
            shown = list.getFocused();
            anchorX = left + (right - left) / 2;
        }
        if (shown == null) {
            return;
        }
        int top = list.topOf(shown);
        if (top + GoldExperienceLifeformList.ROW_HEIGHT < list.getY() || top > list.getBottom()) {
            return;
        }
        int wrap = Math.min(230, Math.max(120, width - 40));
        List<FormattedCharSequence> lines = new ArrayList<>();
        List<Component> text = shown.tooltip();
        for (int i = 0; i < text.size(); i++) {
            lines.addAll(CjkText.split(font, text.get(i).copy().withStyle(i == 0 ? ChatFormatting.WHITE : ChatFormatting.GRAY),
                    wrap));
        }
        int clampedTop = Mth.clamp(top - 2, list.getY(), list.getBottom());
        setTooltipForNextRenderPass(lines, new BelowOrAboveWidgetTooltipPositioner(
                new ScreenRectangle(anchorX, clampedTop, 1, GoldExperienceLifeformList.ROW_HEIGHT - 2)), true);
    }
}
