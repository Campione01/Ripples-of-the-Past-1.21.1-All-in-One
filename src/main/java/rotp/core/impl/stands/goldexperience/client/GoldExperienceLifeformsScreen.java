package rotp.core.impl.stands.goldexperience.client;

import rotp.core.client.ui.utils.CjkText;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;

import javax.annotation.Nullable;

import org.lwjgl.glfw.GLFW;

import rotp.core.api.creature.LifeformBudget;
import rotp.core.client.input.InputHandler;
import rotp.core.client.input.controlscheme.ClientKey;
import rotp.core.client.input.controlscheme.VariationKey;
import rotp.core.client.input.controlscheme.VariationKeyName;
import rotp.core.client.ui.screen.follower.RowHoverClock;
import rotp.core.client.ui.screen_jojomenu.IJojoMenuScreen;
import rotp.core.client.ui.screen_jojomenu.JojoMenuTabs;
import rotp.core.client.ui.screen_jojomenu.Tab;
import rotp.core.client.textsymbols.IconSymbols;
import rotp.core.client.ui.utils.SearchQuery;
import rotp.core.client.ui.screen_jojomenu.TabCategory;
import rotp.core.client.ui.utils.tooltip.TooltipParams;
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
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.tooltip.BelowOrAboveWidgetTooltipPositioner;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.settings.KeyModifier;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * The menu of a Gold Experience user's lifeforms, a page of the JoJo menu: every one he made, nearest first, and a
 * click reverts it. Revert opens it when it is pressed aimed at none of them. The server sends the rows and decides
 * every revert; this only asks.
 */
public class GoldExperienceLifeformsScreen extends Screen implements IJojoMenuScreen {
    private static final String TEXT = GoldExperienceLifeformText.TEXT;
    private static final int MAX_WIDTH = 320;
    private static final int MAX_HEIGHT = 300;
    private static final int MIN_WIDTH = 180;
    private static final int SIDE_TABS = 60;
    private static final int TITLE_Y = 7;
    private static final int SEARCH_Y = 19;
    private static final int HEADER = SEARCH_Y + PaperKit.CONTROL_HEIGHT + 6;
    private static final int MARGIN = 9;
    // the modifier keys of both sides: one of them may be the variation key's other side (left or right Ctrl)
    private static final int[] MODIFIER_KEYS = {GLFW.GLFW_KEY_LEFT_CONTROL, GLFW.GLFW_KEY_RIGHT_CONTROL, GLFW.GLFW_KEY_LEFT_SHIFT,
            GLFW.GLFW_KEY_RIGHT_SHIFT, GLFW.GLFW_KEY_LEFT_ALT, GLFW.GLFW_KEY_RIGHT_ALT, GLFW.GLFW_KEY_LEFT_SUPER,
            GLFW.GLFW_KEY_RIGHT_SUPER};
    private static String savedSearch = "";
    private static final int FOOTER = 26;
    private static final int REFRESH_TICKS = 10;
    private static final long NOTICE_MILLIS = 4000;
    private static final long TOOLTIP_DELAY_MILLIS = 350;
    private static final long REVERT_SPACING_MILLIS = 400;

    private final Tab tab;
    // the key that opened it from Revert: once let go, pressing it again closes the menu
    @Nullable private final ClientKey openedBy;
    private boolean openKeyReleased;
    private int windowWidth = DEFAULT_WIDTH;
    private int windowHeight = DEFAULT_HEIGHT;
    @Nullable private GoldExperienceLifeformList list;
    @Nullable private List<Row> rows;
    private final Set<UUID> pending = new HashSet<>();
    private int ticks;
    private int ticksSinceRows;
    @Nullable private Component notice;
    private int noticeColor;
    private long noticeUntil;
    private final RowHoverClock rowHover = new RowHoverClock();
    private long lastRevertAsked = Long.MIN_VALUE / 2;
    // the user's life points as the last rows came with them, and the records holding them (NONE until rows come)
    private LifeformBudgetView budget = LifeformBudgetView.NONE;
    private SearchQuery query = SearchQuery.parse(savedSearch);
    @Nullable private PaperKit.Field searchBox;
    @Nullable private LifeformClearButton clearSearchButton;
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

    @Override
    public int getWindowX(Screen screen) {
        return (screen.width - windowWidth) / 2;
    }

    @Override
    public int getWindowY(Screen screen) {
        return (screen.height - windowHeight) / 2;
    }

    @Override
    public int getWindowWidth() {
        return windowWidth;
    }

    @Override
    public int getWindowHeight() {
        return windowHeight;
    }

    @Override
    public TabCategory getTabCategory() {
        return tab.getCategory();
    }

    @Override
    public Tab getTab() {
        return tab;
    }

    private int headerHeight() {
        return HEADER;
    }

    @Override
    protected void init() {
        windowWidth = Math.max(Math.min(MIN_WIDTH, width - 8), Math.min(MAX_WIDTH, width - SIDE_TABS));
        windowHeight = Math.min(MAX_HEIGHT, height - 8);
        int x = getWindowX(this);
        int y = getWindowY(this);
        // the search first, as Tab goes: the permanent lifeforms only add up
        int clearX = x + windowWidth - MARGIN - PaperKit.CONTROL_HEIGHT;
        searchBox = new PaperKit.Field(font, Component.translatable("jojo.ge_lifeform.search_field"));
        searchBox.setMaxLength(80);
        searchBox.setHint(Component.translatable("jojo_ripples.config.screen.search.hint").withColor(PaperKit.INK_FAINT & 0xFFFFFF));
        searchBox.place(x + MARGIN, y + SEARCH_Y, clearX - 4 - x - MARGIN, PaperKit.CONTROL_HEIGHT);
        searchBox.setValue(savedSearch);
        searchBox.setResponder(value -> {
            savedSearch = value;
            query = SearchQuery.parse(value);
            if (clearSearchButton != null) {
                clearSearchButton.active = !value.isEmpty();
            }
            if (list != null && rows != null) {
                list.show(shownRows(), false);
            }
        });
        addRenderableWidget(searchBox);
        clearSearchButton = addRenderableWidget(new LifeformClearButton(clearX, y + SEARCH_Y,
                Component.translatable("jojo_ripples.choose_lifeform.clear_search"), () -> {
                    if (searchBox != null) {
                        searchBox.setValue("");
                    }
                }));
        clearSearchButton.active = !savedSearch.isEmpty();
        double scroll = list != null ? list.getScrollAmount() : 0;
        int listY = y + headerHeight();
        int listHeight = Math.max(GoldExperienceLifeformList.ROW_HEIGHT, y + windowHeight - FOOTER - listY);
        list = addRenderableWidget(new GoldExperienceLifeformList(minecraft, this, x + 2, listY, windowWidth - 4, listHeight));
        if (rows != null) {
            list.show(shownRows(), false);
        }
        list.setScrollAmount(scroll);

        int doneWidth = Math.max(50, font.width(CommonComponents.GUI_DONE) + 16);
        addRenderableWidget(new PaperKit.Action(x + windowWidth - 9 - doneWidth, y + windowHeight - FOOTER + 5, doneWidth,
                PaperKit.CONTROL_HEIGHT, CommonComponents.GUI_DONE, this::onClose));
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

    // a permanent lifeform's row: a click with the variation key held takes it off the panel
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
        noticeColor = answer == Answer.REVERTED || answer == Answer.FORGOTTEN ? PaperKit.ON : PaperKit.ERROR;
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
            case SCANCODE -> false;
        };
    }

    /** Whether the player holds the core's variation key (rebindable, Ctrl by default), counted as the HUD counts it. */
    boolean variationHeld() {
        InputHandler input = InputHandler.getInstance();
        KeyMapping mapping = input != null && input.vanillaKeybinds != null ? input.vanillaKeybinds.variationKey : null;
        InputConstants.Key key = mapping != null ? mapping.getKey()
                : InputConstants.Type.KEYSYM.getOrCreate(GLFW.GLFW_KEY_LEFT_CONTROL);
        return variationHeld(key, held -> isDown(ClientKey.make(held.getType(), held.getValue())));
    }

    /**
     * Whether the variation key {@code variationKey} counts as held, {@code down} telling which keys are: the key itself,
     * or for a modifier key its other side too ({@link VariationKey#heldAs}); an unbound key never.
     */
    public static boolean variationHeld(InputConstants.Key variationKey, Predicate<InputConstants.Key> down) {
        if (variationKey.getType() == InputConstants.Type.KEYSYM && variationKey.getValue() == GLFW.GLFW_KEY_UNKNOWN) {
            return false;
        }
        if (down.test(variationKey)) {
            return true;
        }
        KeyModifier wanted = VariationKey.modifierOf(variationKey);
        for (int code : MODIFIER_KEYS) {
            InputConstants.Key key = InputConstants.Type.KEYSYM.getOrCreate(code);
            if (down.test(key) && VariationKey.heldAs(key, variationKey) == wanted) {
                return true;
            }
        }
        return false;
    }

    /** A permanent row's last tooltip line: hold the variation key, named as it is bound now, and click to take it off. */
    public static Component forgetHint() {
        return Component.translatable(TEXT + "tooltip.permanent.forget", VariationKeyName.get());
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

    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.renderBackground(graphics, mouseX, mouseY, partialTick);
        graphics.blitSprite(PaperKit.WINDOW, getWindowX(this), getWindowY(this), windowWidth, windowHeight);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        renderHeader(graphics);
        renderEmptyMessage(graphics);
        renderFooter(graphics);
        renderTabs(graphics, this);
        renderRowTooltip(mouseX, mouseY);
        renderMeterTooltip(graphics, mouseX, mouseY);
        renderTabTooltip(graphics, this, mouseX, mouseY);
    }

    // the title at the left, the life points meter at the right (with its label when there is room)
    private void renderHeader(GuiGraphics graphics) {
        int x = getWindowX(this);
        int y = getWindowY(this);
        int right = x + windowWidth - MARGIN;
        int textY = y + TITLE_Y;
        int titleRoom = windowWidth - 2 * MARGIN;
        meterBox = null;
        if (budget.known()) {
            int amount = font.width(LifeformPointsMeter.amount(budget));
            int bare = LifeformPointsMeter.LENGTH + LifeformPointsMeter.GAP + amount;
            int withLabel = font.width(LifeformPointsMeter.label()) + LifeformPointsMeter.GAP + bare;
            boolean label = meterLabel(windowWidth - 2 * MARGIN, font.width(title), withLabel);
            int barY = textY - (LifeformPointsMeter.HEIGHT - 7) / 2;
            LifeformPointsMeter.Layout meter = LifeformPointsMeter.render(graphics, font, right, barY, budget, 0,
                    LifeformBudgetView.Fit.FITS, LifeformPointsMeter.standRgb(), label);
            meterBox = new ScreenRectangle(meter.left(), textY - 1, right - meter.left(), 9);
            titleRoom = meter.left() - 8 - x - MARGIN;
        }
        String name = PaperKit.oneLine(font, title.getString(), titleRoom);
        PaperKit.text(graphics, font, Component.literal(name).withStyle(ChatFormatting.BOLD), x + MARGIN, textY, PaperKit.INK);
        int lineY = y + headerHeight() - 2;
        graphics.fill(x + 8, lineY, x + windowWidth - 8, lineY + 1, PaperKit.LINE_SOFT);
        int footerY = y + windowHeight - FOOTER;
        graphics.fill(x + 8, footerY, x + windowWidth - 8, footerY + 1, PaperKit.LINE_SOFT);
    }

    // over the meter at once: the points held and by whom, each with its time counted on
    private void renderMeterTooltip(GuiGraphics graphics, int mouseX, int mouseY) {
        if (meterBox == null || !meterBox.containsPoint(mouseX, mouseY)) {
            return;
        }
        long now = minecraft.level != null ? minecraft.level.getGameTime() : 0L;
        List<Component> meter = LifeformPointsMeter.tooltip(budget, now);
        List<Component> lines = new ArrayList<>();
        for (int i = 0; i < meter.size(); i++) {
            lines.add(meter.get(i).getStyle().getColor() != null ? meter.get(i)
                    : LifeformTooltip.line(meter.get(i), i == 0 ? PaperKit.INK : i == meter.size() - 1 ? PaperKit.INK_FAINT
                            : PaperKit.INK_SOFT));
        }
        LifeformTooltip.render(graphics, font, lines, Math.min(230, Math.max(120, width - 40)),
                new BelowOrAboveWidgetTooltipPositioner(meterBox), mouseX, mouseY);
    }

    /** Whether the meter keeps its label: only beside the whole title and a gap of 8. */
    public static boolean meterLabel(int inner, int titleWidth, int meterWithLabel) {
        return inner - titleWidth - 8 >= meterWithLabel;
    }

    private void renderEmptyMessage(GuiGraphics graphics) {
        if (rows != null && !rows.isEmpty() && (list == null || !list.children().isEmpty())) {
            return;
        }
        Component text = rows != null && !rows.isEmpty() ? Component.translatable("jojo_ripples.choose_lifeform.no_match")
                : Component.translatable(TEXT + (rows == null ? "loading" : "empty"));
        List<FormattedCharSequence> lines = PaperKit.fit(font, text.getString(), windowWidth - 40, 3);
        int y = getWindowY(this) + headerHeight() + (windowHeight - headerHeight() - FOOTER) / 2 - lines.size() * 5;
        for (FormattedCharSequence line : lines) {
            PaperKit.text(graphics, font, line, getWindowX(this) + (windowWidth - font.width(line)) / 2, y, PaperKit.INK_SOFT);
            y += 10;
        }
    }

    private void renderFooter(GuiGraphics graphics) {
        int x = getWindowX(this);
        int doneWidth = Math.max(50, font.width(CommonComponents.GUI_DONE) + 16);
        int left = x + 9;
        int right = x + windowWidth - 9 - doneWidth - 6;
        int y = getWindowY(this) + windowHeight - FOOTER + 10;
        Component text;
        int color;
        if (notice != null && Util.getMillis() < noticeUntil) {
            text = notice;
            color = noticeColor;
        }
        else if (rows != null && !rows.isEmpty()) {
            text = Component.translatable(TEXT + "hint");
            color = PaperKit.INK_FAINT;
        }
        else {
            return;
        }
        String shown = PaperKit.oneLine(font, text.getString(), right - left);
        PaperKit.text(graphics, font, Component.literal(shown), left, y, color);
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
            anchorX = getWindowX(this) + windowWidth / 2;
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
            int color = i == 0 ? PaperKit.INK : PaperKit.INK_SOFT;
            lines.addAll(CjkText.split(font, text.get(i).copy().withColor(color & 0xFFFFFF), wrap));
        }
        int clampedTop = Mth.clamp(top - 2, list.getY(), list.getBottom());
        setTooltipForNextRenderPass(lines, new BelowOrAboveWidgetTooltipPositioner(
                new ScreenRectangle(anchorX, clampedTop, 1, GoldExperienceLifeformList.ROW_HEIGHT - 2)), true);
        TooltipParams.set(TooltipParams.paperStyle(1));
    }
}
