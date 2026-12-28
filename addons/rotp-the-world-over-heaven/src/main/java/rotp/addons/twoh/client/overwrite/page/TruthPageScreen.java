package rotp.addons.twoh.client.overwrite.page;

import static rotp.addons.twoh.client.overwrite.page.PageDraw.ERROR;
import static rotp.addons.twoh.client.overwrite.page.PageDraw.INK;
import static rotp.addons.twoh.client.overwrite.page.PageDraw.INK_FAINT;
import static rotp.addons.twoh.client.overwrite.page.PageDraw.INK_SOFT;
import static rotp.addons.twoh.client.overwrite.page.PageDraw.LINE;
import static rotp.addons.twoh.client.overwrite.page.PageDraw.LINE_SOFT;
import static rotp.addons.twoh.client.overwrite.page.PageDraw.PENDING;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Consumer;

import javax.annotation.Nullable;

import org.lwjgl.glfw.GLFW;

import com.mojang.blaze3d.systems.RenderSystem;

import rotp.addons.twoh.client.TwohClientState;
import rotp.addons.twoh.client.TwohStands;
import rotp.addons.twoh.client.overwrite.AttrCatalogue;
import rotp.addons.twoh.client.overwrite.AttrText;
import rotp.addons.twoh.client.overwrite.AttrUi;
import rotp.addons.twoh.client.overwrite.CorpseLimitText;
import rotp.addons.twoh.client.overwrite.EnchantmentChoice;
import rotp.addons.twoh.client.overwrite.HoldTime;
import rotp.addons.twoh.client.overwrite.IndividualTime;
import rotp.addons.twoh.client.overwrite.IndividualTimeStates;
import rotp.addons.twoh.client.overwrite.OwCodes;
import rotp.addons.twoh.client.overwrite.OwCodes.Group;
import rotp.addons.twoh.client.overwrite.OwCodes.StateCode;
import rotp.addons.twoh.client.overwrite.OwCodes.TargetKind;
import rotp.addons.twoh.client.overwrite.OwModel;
import rotp.addons.twoh.client.overwrite.OwModel.CrosshairRow;
import rotp.addons.twoh.client.overwrite.OwModel.DeadRow;
import rotp.addons.twoh.client.overwrite.OwModel.Defs;
import rotp.addons.twoh.client.overwrite.OwModel.LedgerEntry;
import rotp.addons.twoh.client.overwrite.OwModel.MarkRow;
import rotp.addons.twoh.client.overwrite.OwModel.OpDef;
import rotp.addons.twoh.client.overwrite.OwModel.Page;
import rotp.addons.twoh.client.overwrite.OwModel.Preset;
import rotp.addons.twoh.client.overwrite.OwModel.ProcessEntry;
import rotp.addons.twoh.client.overwrite.OwModel.StandRow;
import rotp.addons.twoh.client.overwrite.OwModel.StateRecord;
import rotp.addons.twoh.client.overwrite.OwModel.Truth;
import rotp.addons.twoh.client.overwrite.OwPricing;
import rotp.addons.twoh.client.overwrite.OwQuotes;
import rotp.addons.twoh.client.overwrite.OwRequests;
import rotp.addons.twoh.client.overwrite.EchoQuery;
import rotp.addons.twoh.client.overwrite.PositionEchoes;
import rotp.addons.twoh.client.overwrite.ProjectileRelease;
import rotp.addons.twoh.client.overwrite.RestoreOutcomes;
import rotp.addons.twoh.client.overwrite.OwState;
import rotp.addons.twoh.client.overwrite.OwText;
import rotp.addons.twoh.client.overwrite.OwItems;
import rotp.addons.twoh.client.overwrite.WorldModel;
import rotp.addons.twoh.client.overwrite.QuickSlots;
import rotp.addons.twoh.client.overwrite.WriteReceipts;
import rotp.addons.twoh.client.overwrite.edit.ItemTooltipLines;
import rotp.addons.twoh.client.overwrite.fx.HeldShots;
import rotp.addons.twoh.client.overwrite.fx.OwFx;
import rotp.addons.twoh.client.overwrite.fx.preview.PreviewChoice;
import rotp.addons.twoh.client.overwrite.line.LineControl.Switch;
import rotp.addons.twoh.client.overwrite.line.LineOffer;
import rotp.addons.twoh.client.overwrite.past.PastSentences;
import rotp.addons.twoh.client.overwrite.quick.QuickEntry;
import rotp.addons.twoh.client.overwrite.quick.QuickRow;
import rotp.addons.twoh.client.overwrite.quick.QuickSeat;
import rotp.addons.twoh.client.overwrite.quick.QuickWrites;
import rotp.core.api.client.hud.SkillFrames;
import rotp.core.api.world.DimensionNames;
import rotp.core.client.ui.utils.tooltip.TooltipParams;
import rotp.addons.twoh.client.overwrite.timeflow.TimeFlowTab;
import rotp.addons.twoh.net.OverwriteWire;
import rotp.addons.twoh.net.OverwriteWire.HoldKey;
import rotp.addons.twoh.net.OverwriteWire.SessionNonce;
import rotp.addons.twoh.overwrite.limits.TwohCorpseLimits.Limits;
import rotp.core.config.client.screen.PaperKit;

import net.minecraft.ChatFormatting;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.PlayerFaceRenderer;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;

/**
 * The Truth Page (frontend brief 5), in the core's paper style (owner, 2026-11-26): the JoJo menu's paper window with
 * the page's tabs on its right, the settings screen's header, two columns. A view of the server's snapshot that never
 * invents state. Tabs: Marks (search, tick boxes, favourites, the crosshair target, the marked, the marked Stands when
 * there are any, the dead; the batch bar at the foot; on the right a batch's detail), Target, Self, Held item, World
 * ({@link WorldTab}), Time Flow ({@link TimeFlowTab}), My Overwrites (search, too) and Presets. Every list that can
 * overflow has the paper list's bar: the wheel, dragging, a click on the track (a page), Page Up and Page Down, Home and
 * End. Controls stay local until Inscribe or Pin, and an inscription is real at once (owner, 2026-12-11: no channel, no
 * waiting list); the game does not pause; closing is instant and tells the server.
 */
public final class TruthPageScreen extends Screen {
    private enum Tab {
        MARKS("marks"), TARGET("target"), SELF("self"), HELD("held"), WORLD("world"), TIME_FLOW("time_flow"),
        LEDGER("ledger"), PRESETS("presets");

        final String key;

        Tab(String key) {
            this.key = key;
        }

        Component label() {
            return Component.translatable("gui.rotp_twoh.page.tab." + key);
        }
    }

    /** A click target; {@code clipTop}/{@code clipBottom} keep a scrolled row's part outside its list from counting. */
    private record Hit(int x, int y, int w, int h, int clipTop, int clipBottom, Runnable action) {
        boolean contains(double mx, double my) {
            return mx >= x && my >= y && mx < x + w && my < y + h && my >= clipTop && my < clipBottom;
        }
    }

    /** A scrolled list this frame: its area (for the wheel and the paging keys) and its bar's column. */
    private record Region(int x0, int y0, int x1, int y1, PaperScroll scroll, int rowH, int barX) {
        boolean contains(double mx, double my) {
            return mx >= x0 && mx < x1 + 2 && my >= y0 && my < y1;
        }

        boolean onBar(double mx, double my) {
            return scroll.scrolls() && mx >= barX - 1 && mx < barX + PaperScroll.BAR_W + 1 && my >= y0 && my < y1;
        }
    }

    /** An amount slider this frame, for the wheel over it. */
    private record SliderArea(int x, int y, int w, int h, boolean batch) {
        boolean contains(double mx, double my) {
            return mx >= x && my >= y && mx < x + w && my < y + h;
        }
    }

    /** The search field and the room below it. */
    private static final int SEARCH_H = 21;
    private static final int FOLD_H = 13;
    private static final int CROSS_H = 26;
    private static final int MARK_H = 22;
    private static final int DEAD_H = 32;
    private static final int STAND_H = 22;
    private static final int OP_H = 22;
    /** An operation row whose line under the name takes two lines (no ellipsis at 640 x 400: 16:4x review). */
    private static final int OP_H2 = OP_H + 10;
    /** The header over one mod's own operations in the list. */
    private static final int OWNER_H = 14;
    private static final int BATCH_ROW_H = 18;
    private static final int LEDGER_H = 22;
    private static final int PROC_H = 26;
    private static final int BATCH_BAR_H = 45;
    private static final int REG_H = 20;
    private static final int VESSEL_H = 22;
    /** Where the value of a fact begins behind its label, and the least room between the two. */
    private static final int VALUE_X = 58;
    private static final int VALUE_GAP = 4;
    /** The erased badge after an erased mark's name, as the dead rows' badge after theirs. */
    private static final ResourceLocation ERASED_BADGE = PageDraw.sprite("overwrite/dead/erased");
    private static final ResourceLocation TAB_MARKS = PageDraw.sprite("overwrite/tab/marks");
    private static final ResourceLocation TAB_TARGET = PageDraw.sprite("overwrite/tab/target");
    private static final ResourceLocation TAB_PRESETS = PageDraw.sprite("overwrite/tab/presets");
    /** The realm's own 9 x 9 mark (its overtime glyph), after a state written inside his Heaven. */
    private static final ResourceLocation REALM_BOUND = PageDraw.sprite("overwrite/overtime/realm");
    private static final ResourceLocation HEART = ResourceLocation.withDefaultNamespace("hud/heart/full");
    private static final ResourceLocation PLAYER = ResourceLocation.withDefaultNamespace("player");
    /** The searches of the marks and of My Overwrites stay while the game runs, as the core's pickers keep theirs. */
    private static String search = "";
    private static String ledgerSearch = "";

    private Page page;
    private Tab tab = Tab.MARKS;
    private TargetKind selKind = TargetKind.NONE;
    private int selRow = -1;
    @Nullable
    private Group group;
    /** What the rules of rows, drafts and answers read; the times he confirmed in the detail's box count at once. */
    private final PageSession session = new ClientSession() {
        @Override
        public Page page() {
            return TruthPageScreen.this.page;
        }

        @Override
        int seconds(HoldKey key) {
            return hold.seconds(key);
        }
    };
    private final OpList opList = new OpList(session);
    private final PageAnswers answers = new PageAnswers(session);
    private final WrittenStates written = new WrittenStates(session, answers);
    /** What he wrote last from a detail or the form picker, while it is still what is chosen there. */
    private final WrittenChoice wrote = new WrittenChoice(session::receiptsAfter);
    /** The operation whose detail is open; null for none. */
    @Nullable
    private PageDraft draft;
    /** This frame's restore button under the pointer, on himself or a mark: its record, or -1 (the position echo). */
    private int echoRecord = -1;
    private TargetKind echoKind = TargetKind.NONE;
    private int echoRow = -1;
    private static final int SHAPE_H = 14;
    private boolean pinning;
    private final SlotPicker slots = new SlotPicker();
    private final MarkSelection ticked = new MarkSelection();
    private int batchOp = -1;
    private double batchMagnitude;
    /** What the answers to the last batch say, all together: one for each of its requests. */
    private final List<WriteReceipts.Line> batchLines = new ArrayList<>();
    /** What that batch left unwritten (one line, or null), and why each of these ticked rows stayed as it was. */
    @Nullable
    private Component batchFailures;
    private Map<Integer, Component> batchReasons = Map.of();
    /** How many of its answers are still to come, and until when they are waited for (game ticks). */
    private int batchWaits;
    private long batchUntil;
    private final OnePress enter = new OnePress();
    private final RowGuard ledgerGuard = new RowGuard();
    private final RowGuard processGuard = new RowGuard();
    /** The second click of a double click in a list must not fall on what the closing list uncovers. */
    private static final long LIST_SETTLE_MILLIS = 250;
    private long listClosedAt = -LIST_SETTLE_MILLIS;
    private boolean crossOpen = true;
    /** The Held item tab shows the off hand. */
    private boolean heldOff;
    /** The form picker fills the right column while it is open (canon brief 8). */
    private boolean picking;
    /** The hover window every part of the page names its small lines' notes to (ui-text TEXT-RULES). */
    private final PageHover hover = new PageHover();
    private final FormPicker picker = new FormPicker(hover, new FormPicker.Host() {
        @Override
        public void sound() {
            playSound(false);
        }

        @Override
        public void close() {
            closeLists();
        }
    });
    /** The attribute or Curios slot list, or that of the noted places, fills the right column while it is open (round 36). */
    private boolean attrPicking;
    private final AttributePicker attrPicker = new AttributePicker(hover, new AttributePicker.Host() {
        @Override
        @Nullable
        public AttrCatalogue.View catalogue() {
            return session.catalogue(currentKind(), currentRow());
        }

        @Override
        public List<EnchantmentChoice.Entry> enchantments() {
            return draft == null ? List.of() : draft.enchantments();
        }

        @Override
        @Nullable
        public OpDef op() {
            return draft == null ? null : draft.op();
        }

        @Override
        public String chosen() {
            return draft == null ? "" : draft.chosen();
        }

        @Override
        public void choose(String key) {
            if (draft != null) {
                draft.choose(key);
            }
        }

        @Override
        public void sound() {
            playSound(false);
        }

        @Override
        public void close() {
            closeLists();
        }
    });
    /** The World tab draws and takes its input itself (frontend brief 5.5, 16.3). */
    private final WorldTab world = new WorldTab(hover, new WorldTab.Host() {
        @Override
        public SessionNonce nonce() {
            return page.nonce();
        }

        @Override
        public long souls() {
            return page.souls();
        }

        @Override
        public boolean insideOwnRealm() {
            return page.insideOwnRealm();
        }

        @Override
        @Nullable
        public String playerName() {
            return minecraft != null && minecraft.player != null ? minecraft.player.getGameProfile().getName() : null;
        }

        @Override
        public List<Preset> presets() {
            return page.presets();
        }

        @Override
        public SlotPicker slots() {
            return slots;
        }

        @Override
        public ExternalDetail external() {
            return external;
        }

        @Override
        public String modName(String namespace) {
            return TruthPageScreen.this.modName(namespace);
        }

        @Override
        public void sound() {
            playSound(false);
        }
    });
    /** The Time Flow tab (ADDENDUM-62 A) draws and takes its input itself, as the World tab does. */
    private final TimeFlowTab timeFlow = new TimeFlowTab(hover, () -> playSound(false));
    /** A position operation's destination in the detail (audit C9). */
    private final PositionPicker positions = new PositionPicker(ClientPlaces.INSTANCE);
    /** A process's time before it stops by itself (GO P4). */
    private final HoldField hold = new HoldField();
    private final PositionPicker.Page positionsUi = new PositionPicker.Page() {
        @Override
        public boolean hover(int x, int y, int w, int h) {
            return TruthPageScreen.this.hover(x, y, w, h);
        }

        @Override
        public void hit(int x, int y, int w, int h, Runnable action) {
            TruthPageScreen.this.hit(x, y, w, h, action);
        }

        @Override
        public void tip(Component... lines) {
            TruthPageScreen.this.tip(lines);
        }

        @Override
        public void note(GuiGraphics g, int x, int y, int w, int h, Component... lines) {
            hover.zone(g, x, y, w, h, lines);
        }

        @Override
        public void sound() {
            playSound(false);
        }
    };
    /** The detail of an operation another mod provides, on the operation column and on the World tab (R775). */
    private final ExternalDetail external = new ExternalDetail(hover, new ExternalDetail.Host() {
        @Override
        public SessionNonce nonce() {
            return page.nonce();
        }

        @Override
        public long souls() {
            return page.souls();
        }

        @Override
        public List<Preset> presets() {
            return page.presets();
        }

        @Override
        public List<MarkRow> marks() {
            return page.marks();
        }

        @Override
        @Nullable
        public CrosshairRow crosshair() {
            return page.crosshair();
        }

        @Override
        @Nullable
        public Component targetName(TargetKind kind, int row) {
            return PageOps.name(page, kind, row);
        }

        @Override
        @Nullable
        public WriteReceipts.Line receipt(OpDef op, TargetKind kind, int row) {
            return answers.to(kind, row, op);
        }

        @Override
        @Nullable
        public Component busy(TargetKind kind, int row) {
            return opList.busy(kind, row);
        }

        @Override
        public SlotPicker slots() {
            return slots;
        }

        @Override
        public void openPlaces(List<AttributePicker.Place> places) {
            TruthPageScreen.this.openPlaces(places);
        }

        @Override
        public boolean list(GuiGraphics g) {
            return attrList(g);
        }

        @Override
        public void closeLists() {
            TruthPageScreen.this.closeLists();
        }

        @Override
        public void sound() {
            playSound(false);
        }
    });
    private float partialTick;
    /** The race group (ADDENDUM-57): chosen on the ops column instead of a server group; it draws itself. */
    private static final ResourceLocation RACE_GROUP = PageDraw.sprite("overwrite/group/race");
    private boolean raceGroup;
    /** Whether the column showed it last: a target with no other group shows it without a choice. */
    private boolean raceShown;
    private final RaceTab race = new RaceTab(hover, new RaceTab.Host() {
        @Override
        public SessionNonce nonce() {
            return page.nonce();
        }

        @Override
        public TargetKind kind() {
            return tab == Tab.SELF ? TargetKind.SELF : selKind;
        }

        @Override
        public int row() {
            return tab == Tab.SELF ? -1 : selRow;
        }

        @Override
        public boolean self() {
            return tab == Tab.SELF;
        }

        @Override
        public long souls() {
            return page.souls();
        }

        @Override
        public void sound() {
            playSound(false);
        }

        @Override
        public java.util.function.Predicate<String> has() {
            return net.minecraft.locale.Language.getInstance()::has;
        }
    });
    /** All that the target has lived through, a group of its own as well; at most one of the two is chosen. */
    private static final ResourceLocation PAST_GROUP = PageDraw.sprite("overwrite/group/past");
    private boolean pastGroup;
    private final PastTab past = new PastTab(new PastTab.Host() {
        @Override
        public PageSession session() {
            return session;
        }

        @Override
        public TargetKind kind() {
            return currentKind();
        }

        @Override
        public int row() {
            return currentRow();
        }

        @Override
        public void sound() {
            playSound(false);
        }

        @Override
        public void race() {
            pastGroup = false;
            raceGroup = true;
            playSound(false);
        }
    });
    /** Set while this page hands the screen to the effect editor: the session goes on. */
    private boolean handingOver;
    private boolean marksOpen = true;
    private boolean standsOpen = true;
    private boolean registeredOpen = true;
    private boolean deadOpen = true;
    private boolean vesselsOpen = true;
    /** The Stand row the Target tab showed last, so a Stand that is gone can still be named (TARGET_LOST). */
    @Nullable
    private StandRow lastStand;

    private final PaperScroll marksScroll = new PaperScroll();
    private final PaperScroll batchScroll = new PaperScroll();
    private final PaperScroll truthScroll = new PaperScroll();
    private final PaperScroll opsScroll = new PaperScroll();
    private final PaperScroll ledgerScroll = new PaperScroll();
    private final PaperScroll procScroll = new PaperScroll();
    @Nullable
    private PaperScroll dragging;
    /** The magnitude slider being dragged: its x, width and whether it is the batch's. */
    private int sliderX;
    private int sliderW;
    private boolean sliderDrag;
    private boolean sliderBatch;

    private PageLayout layout = PageLayout.of(420, 300);
    /** The search field of each tab that has one. */
    private final Map<Tab, PageField> searchBoxes = new EnumMap<>(Tab.class);
    @Nullable
    private LedgerRows ledgerRows;
    private int mouseX;
    private int mouseY;
    private final List<Hit> hits = new ArrayList<>();
    private final List<Region> regions = new ArrayList<>();
    private final List<SliderArea> sliders = new ArrayList<>();
    @Nullable
    private List<FormattedCharSequence> tooltip;
    /** The rows the number keys select on the Target and Self tabs, top to bottom. */
    private final List<OpDef> shownOps = new ArrayList<>();
    private final Map<String, String> modNames = new HashMap<>();

    private TruthPageScreen(Page page) {
        super(Component.translatable("gui.rotp_twoh.page.title"));
        this.page = page;
        positions.newPage();
        selectOpening(page);
    }

    // ---------------------------------------------------------------------------------------------- sessions
    /** A new session from the server: open the page, or rebuild the open one from the new snapshot (brief 5.6). */
    public static void openOrRebuild(Page page) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null || !TwohStands.isTwoh(minecraft.player) || OwState.twohDisabled()) {
            return;
        }
        if (minecraft.screen instanceof TruthPageScreen open) {
            if (!OwModel.sameSession(open.page.nonce(), page.nonce())) {
                open.rebuild(page);
            }
            return;
        }
        if (minecraft.screen == null) {
            minecraft.setScreen(new TruthPageScreen(page));
        }
    }

    public static void closeIfOpen() {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.screen instanceof TruthPageScreen open) {
            open.onClose();
        }
    }

    /** A session of its own, not the old one renewed: its rows are others, and all that was chosen starts again. */
    private void rebuild(Page opening) {
        page = opening;
        ticked.clear();
        batchWaits = 0;
        selectOpening(opening);
        world.newSession();
        race.newSession();
        timeFlow.newSession();
        positions.newPage();
        timeFlow.shown(tab == Tab.TIME_FLOW);
    }

    private void selectOpening(Page opening) {
        closeLists();
        selKind = opening.openKind();
        selRow = opening.openRow();
        lastStand = null;
        tab = Tab.MARKS;
        draft = null;
        group = null;
        pinning = false;
        batchOp = -1;
        opList.forget();
        answers.newTarget();
        touched();
        syncSelectedMark();
    }

    private void select(TargetKind kind, int row) {
        // a list lies over the detail of the target it was opened for
        closeLists();
        selKind = kind;
        selRow = row;
        answers.newTarget();
        marksScroll.showChosenAgain();
        lastStand = kind == TargetKind.STAND ? page.stand(row).orElse(null) : null;
        draft = null;
        group = null;
        opsScroll.home();
        truthScroll.home();
        pinning = false;
        syncSelectedMark();
        setTab(Tab.TARGET);
    }

    private void syncSelectedMark() {
        int entity = selKind == TargetKind.MARK ? page.mark(selRow).map(MarkRow::entityId).orElse(-1) : -1;
        OwState.selectMarkEntity(entity);
    }

    private void setTab(Tab next) {
        if (tab != next) {
            closeLists();
            hold.stopTyping();
            timeFlow.shown(next == Tab.TIME_FLOW);
            world.shown(next == Tab.WORLD);
            tab = next;
            draft = null;
            group = null;
            opsScroll.home();
            truthScroll.home();
            pinning = false;
            searchBoxes.values().forEach(field -> field.setFocused(false));
            setFocused(null);
            playSound(true);
        }
    }

    private void playSound(boolean turn) {
        minecraft.getSoundManager().play(SimpleSoundInstance.forUI(
                turn ? SoundEvents.BOOK_PAGE_TURN : SoundEvents.UI_BUTTON_CLICK.value(), 1F, 0.35F));
    }

    // ---------------------------------------------------------------------------------------------- screen
    @Override
    protected void init() {
        hover.reset();
        layout = PageLayout.of(width, height);
        searchBoxes.put(Tab.MARKS, searchField(search, value -> {
            if (!value.equals(search)) {
                search = value;
                marksScroll.home();
            }
        }));
        searchBoxes.put(Tab.LEDGER, searchField(ledgerSearch, value -> {
            if (!value.equals(ledgerSearch)) {
                ledgerSearch = value;
                ledgerScroll.home();
            }
        }));
        picker.initFields(font, this::addWidget);
        picker.hideFields();
        attrPicker.initFields(font, this::addWidget);
        attrPicker.hideFields();
        timeFlow.initFields(font, this::addWidget);
        world.initFields(font, this::addWidget);
        positions.initFields(font, this::addWidget);
        external.initFields(font, this::addWidget);
        hold.initFields(font, this::addWidget);
        past.initFields(font, this::addWidget);
        timeFlow.shown(tab == Tab.TIME_FLOW);
        world.shown(tab == Tab.WORLD);
        enter.shown();
        handingOver = false;
    }

    /** The search field over a tab's list, with what he typed there before. */
    private PageField searchField(String typed, Consumer<String> changed) {
        PageField field = PageField.search(font, Component.translatable("gui.rotp_twoh.page.search"));
        field.setMaxLength(80);
        field.setHint(Component.translatable("gui.rotp_twoh.page.search.hint"));
        field.setValue(typed);
        field.place(layout.leftX(), layout.top(), layout.leftW(), PaperKit.CONTROL_HEIGHT);
        field.setResponder(changed);
        return addWidget(field);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void removed() {
        if (handingOver) {
            super.removed();
            return;
        }
        OwRequests.pageClose(page.nonce());
        // a price asked for the closed page would reach the server after the close and be refused as bad input
        OwQuotes.reset();
        OwState.selectMarkEntity(-1);
        super.removed();
    }

    @Override
    public void tick() {
        switch (ClientSession.turn(page)) {
            case OVER -> {
                onClose();
                return;
            }
            case ANOTHER -> rebuild(OwState.page());
            case RENEWED -> {
                page = OwState.page();
                goOn();
            }
            case SAME -> {
                page = OwState.page();
                syncSelectedMark();
            }
        }
        if (tab == Tab.TIME_FLOW) {
            timeFlow.tick();
        }
        past.tick(pastOn());
        for (WriteReceipts.Receipt receipt : answers.arrived()) {
            if (receipt.batch()) {
                // the rows written leave the batch; those refused stay ticked and are named under the total
                WriteReceipts.writtenMarks(receipt.lines()).forEach(ticked::untick);
                batchLines.addAll(receipt.lines());
                batchFailures = WriteReceipts.batchFailures(batchLines);
                batchReasons = WriteReceipts.batchReasons(batchLines);
                batchWaits = Math.max(0, batchWaits - 1);
            }
        }
        follow();
        answers.backInReach(selKind, selRow);
        ticked.keepListed(page.marks());
        if (ticked.isEmpty()) {
            batchOp = -1;
            forgetBatch();
        }
    }

    private void forgetBatch() {
        batchLines.clear();
        batchFailures = null;
        batchReasons = Map.of();
    }

    /**
     * H5-D2 part 2: the same page in a renewed session keeps its tab, scroll and ticks; rows keep their numbers, so only
     * a selection the new snapshot no longer lists goes. After a change of form it goes on with what the target became,
     * and the answer to that write goes with it.
     */
    private void goOn() {
        PageOps.Target shown = new PageOps.Target(selKind, selRow);
        PageOps.Target became = answers.changed(page, shown);
        PageOps.Target next = became != null ? became : PageOps.renewed(page, shown, null);
        boolean replaced = PageOps.replaced(page, shown);
        if (became != null || replaced || !next.equals(shown)) {
            goOnWith(next, became != null || replaced);
        }
        syncSelectedMark();
    }

    /** A cell that something else lies in now has another row. */
    private void follow() {
        PageOps.Target shown = new PageOps.Target(selKind, selRow);
        PageOps.Target now = PageOps.now(shown);
        if (now != shown) {
            goOnWith(now, true);
        }
    }

    /** {@code kept}: what he has set up goes along as far as it fits. */
    private void goOnWith(PageOps.Target next, boolean kept) {
        opList.forget();
        lastStand = null;
        if (tab == Tab.TARGET) {
            closeLists();
            pinning = false;
            if (!kept) {
                draft = null;
                group = null;
            }
            else if (draft != null) {
                draft.became(next.kind(), next.row());
            }
        }
        selKind = next.kind();
        selRow = next.row();
    }

    /** From here on the answers so far told of something else than what the page offers. */
    private void touched() {
        answers.touched();
        slots.forget();
    }

    /** Whether what the open detail holds is written already, by his last write: then nothing is told against it. */
    private boolean stands() {
        return draft != null && (draft.op().external() ? external.stands(draft.op(), draft.kind(), draft.row())
                : draft.stands());
    }

    private boolean hover(int x, int y, int w, int h) {
        return mouseX >= x && mouseY >= y && mouseX < x + w && mouseY < y + h;
    }

    private void hit(int x, int y, int w, int h, Runnable action) {
        hits.add(new Hit(x, y, w, h, Integer.MIN_VALUE, Integer.MAX_VALUE, action));
    }

    private void hit(int x, int y, int w, int h, int clipTop, int clipBottom, Runnable action) {
        if (y + h > clipTop && y < clipBottom) {
            hits.add(new Hit(x, y, w, h, clipTop, clipBottom, action));
        }
    }

    private void tip(Component... lines) {
        tooltip = PageText.tip(lines);
    }

    /** Not while a noted place is previewed in the world behind the page (owner, 2026-12-23); the darkening stays. */
    @Override
    protected void renderBlurredBackground(float partialTick) {
        if (PreviewChoice.stands()) {
            // all that the game does here with its blur set to none
            RenderSystem.disableDepthTest();
        }
        else {
            super.renderBlurredBackground(partialTick);
        }
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        renderBackground(g, mouseX, mouseY, partialTick);
        layout = PageLayout.of(width, height);
        hits.clear();
        regions.clear();
        sliders.clear();
        tooltip = null;
        shownOps.clear();
        this.mouseX = mouseX;
        this.mouseY = mouseY;
        this.partialTick = partialTick;
        echoRecord = -1;
        hover.begin(mouseX, mouseY);
        positions.beginFrame();
        external.beginFrame();
        hold.beginFrame();
        past.beginFrame();
        PageDraw.window(g, layout);
        PageDraw.divider(g, layout);
        switch (tab) {
            case MARKS -> {
                marksColumn(g);
                // with nothing ticked the right page stays blank: the tick boxes say how a batch starts
                if (batchOp >= 0 && !ticked.isEmpty()) {
                    batchColumn(g);
                }
            }
            case TARGET -> {
                targetTruth(g);
                opsColumn(g, selKind, selRow);
            }
            case SELF -> {
                selfTruth(g);
                opsColumn(g, TargetKind.SELF, -1);
            }
            case HELD -> {
                heldTruth(g);
                opsColumn(g, TargetKind.HELD, heldOff ? 1 : 0);
            }
            case LEDGER -> {
                ledgerColumn(g);
                processesColumn(g);
            }
            case WORLD -> {
                List<FormattedCharSequence> worldTip = world.render(g, layout, mouseX, mouseY, partialTick);
                if (worldTip != null) {
                    tooltip = worldTip;
                }
                if (!external.drawn()) {
                    // the list of noted places goes with the write it was opened for
                    closeLists();
                }
            }
            case TIME_FLOW -> {
                List<FormattedCharSequence> flowTip = timeFlow.render(g, layout, mouseX, mouseY, partialTick);
                if (flowTip != null) {
                    tooltip = flowTip;
                }
            }
            case PRESETS -> {
                presetsColumn(g);
                slotsRow(g);
                // his own overtime and Heaven choices (audit C8), at the foot of the slots' page
                PrefsPanel.draw(g, positionsUi, layout.rightX(), layout.bottom() - PrefsPanel.height(), layout.rightW());
            }
        }
        positions.endFrame();
        external.endFrame();
        hold.endFrame();
        past.endFrame();
        echoSelection();
        PageDraw.frame(g, layout, head());
        tabs(g);
        searchBoxes.forEach((of, field) -> {
            field.visible = of == tab;
            if (field.visible) {
                field.place(layout.leftX(), layout.top(), layout.leftW(), PaperKit.CONTROL_HEIGHT);
                field.render(g, mouseX, mouseY, partialTick);
            }
        });
        if (tooltip != null) {
            // The tips are written in the ink of the paper (PageText.tip), so they go on the core's paper tooltip.
            TooltipParams.set(TooltipParams.paperStyle(1));
            g.renderTooltip(font, tooltip, mouseX, mouseY);
        }
        hover.end(g, width, height);
    }

    /** The words on the frame: the page and its tab. */
    private Component head() {
        return Component.translatable("gui.rotp_twoh.page.title").append(" · ").append(tab.label());
    }

    /**
     * Which position echo this frame asks for (PositionEchoes): a restore button under the pointer on himself or a
     * mark, else Rewind Position chosen for himself or a mark, else Restore Truth on an erasure or vessel.
     */
    private void echoSelection() {
        EchoQuery.Source source = EchoQuery.Source.NONE;
        TargetKind kind = TargetKind.NONE;
        int row = -1;
        int record = -1;
        if (echoRecord >= 0) {
            source = EchoQuery.Source.RESTORE;
            kind = echoKind;
            row = echoRow;
            record = echoRecord;
        }
        else if (tab == Tab.TARGET || tab == Tab.SELF) {
            OpDef op = draft == null ? null : draft.op();
            TargetKind k = currentKind();
            if (PositionEchoes.isRewind(op) && (k == TargetKind.SELF || k == TargetKind.MARK)) {
                source = EchoQuery.Source.REWIND;
                kind = k;
                row = k == TargetKind.SELF ? -1 : currentRow();
            }
            else if (PositionEchoes.isRestore(op) && page.restoreStatus(k, currentRow()).isPresent()) {
                source = EchoQuery.Source.RESTORE;
                kind = k;
                row = currentRow();
            }
        }
        PositionEchoes.page(page.nonce(), source, kind, row, record);
    }

    /** The target the right column works on now: the selected row, the user himself, or a held stack. */
    private TargetKind currentKind() {
        return switch (tab) {
            case SELF -> TargetKind.SELF;
            case HELD -> TargetKind.HELD;
            default -> selKind;
        };
    }

    private int currentRow() {
        return switch (tab) {
            case SELF -> -1;
            case HELD -> heldOff ? 1 : 0;
            default -> selRow;
        };
    }

    // ---------------------------------------------------------------------------------------------- tabs
    private void tabs(GuiGraphics g) {
        Tab[] all = Tab.values();
        for (int i = 0; i < all.length; i++) {
            PageDraw.tab(g, layout, i, all[i] == tab);
        }
        for (int i = 0; i < all.length; i++) {
            int ix = PageDraw.tabIconX(layout);
            int iy = PageDraw.tabIconY(layout, i);
            switch (all[i]) {
                case MARKS -> g.blitSprite(TAB_MARKS, ix, iy, 16, 16);
                case TARGET -> g.blitSprite(TAB_TARGET, ix, iy, 16, 16);
                case SELF -> {
                    if (minecraft.player != null) {
                        PlayerFaceRenderer.draw(g, minecraft.player.getSkin(), ix, iy, 16);
                    }
                }
                case HELD -> g.renderItem(new ItemStack(Items.IRON_SWORD), ix, iy);
                case WORLD -> g.renderItem(new ItemStack(Items.GRASS_BLOCK), ix, iy);
                case TIME_FLOW -> g.blitSprite(TimeFlowTab.TAB_ICON, ix, iy, 16, 16);
                case LEDGER -> g.renderItem(new ItemStack(Items.WRITABLE_BOOK), ix, iy);
                case PRESETS -> g.blitSprite(TAB_PRESETS, ix, iy, 16, 16);
            }
        }
        int at = PageDraw.tabAt(layout, mouseX, mouseY, all.length);
        if (at >= 0) {
            tip(all[at].label());
        }
    }

    // ---------------------------------------------------------------------------------------------- Marks: lists
    private String modName(String namespace) {
        return modNames.computeIfAbsent(namespace, AttrText::mod);
    }

    private boolean listed(Component name, ResourceLocation type, SearchQuery query) {
        return query.isEmpty() || query.matches(name.getString(), type.toString(), modName(type.getNamespace()));
    }

    private List<MarkRow> shownMarks(SearchQuery query) {
        List<MarkRow> out = new ArrayList<>();
        for (MarkRow row : page.marks()) {
            if (listed(row.name(), row.type(), query)) {
                out.add(row);
            }
        }
        return out;
    }

    /** The marked Stands the search keeps: by the Stand's name, its user's name, its id or its mod. */
    private List<StandRow> shownStands(SearchQuery query) {
        List<StandRow> out = new ArrayList<>();
        for (StandRow row : page.stands()) {
            if (!StandOps.listed(row)) {
                continue;
            }
            if (query.isEmpty() || query.matches(row.standName().getString(), row.standId().toString(),
                    modName(row.standId().getNamespace())) || query.matches(row.userName().getString(), "", "")) {
                out.add(row);
            }
        }
        return out;
    }

    private List<DeadRow> shownDead(SearchQuery query) {
        List<DeadRow> out = new ArrayList<>();
        for (DeadRow row : DeadOrder.sorted(page.dead())) {
            if (listed(row.name(), row.type(), query)) {
                out.add(row);
            }
        }
        return out;
    }

    private List<OverwriteWire.RegisteredRow> shownRegistered(SearchQuery query) {
        List<OverwriteWire.RegisteredRow> out = new ArrayList<>();
        for (OverwriteWire.RegisteredRow row : page.registered()) {
            if (listed(row.name(), row.type(), query)) {
                out.add(row);
            }
        }
        return out;
    }

    private List<OwModel.RestorableRow> shownVessels(SearchQuery query) {
        List<OwModel.RestorableRow> out = new ArrayList<>();
        for (OwModel.RestorableRow row : page.restorable()) {
            if (listed(row.name(), row.type(), query)) {
                out.add(row);
            }
        }
        return out;
    }

    private void marksColumn(GuiGraphics g) {
        int x = layout.leftX();
        int w = layout.leftW();
        // the search box draws itself, its cross with it
        int y = layout.top() + SEARCH_H;
        SearchQuery query = SearchQuery.parse(search);
        List<MarkRow> marks = shownMarks(query);
        List<DeadRow> dead = shownDead(query);
        if (!page.marks().isEmpty()) {
            selectionRow(g, marks, x, y, w);
            y += 20;
        }
        int batchTop = ticked.isEmpty() ? layout.bottom() : layout.bottom() - BATCH_BAR_H;
        int listTop = y;
        int listBottom = ticked.isEmpty() ? layout.bottom() : batchTop - 2;
        int rowW = w - PaperScroll.BAR_W - 3;
        g.enableScissor(x - PageDraw.POINTER_ROOM, listTop, x + w, listBottom);
        int start = listTop - marksScroll.offset();
        int at = start;
        // where the chosen target's row is down the list, -1 while it is not listed (folded, searched away)
        int chosenTop = -1;
        int chosenH = 0;
        // the crosshair target: locked when the page opened
        at = foldRow(g, x, at, rowW, Component.translatable("gui.rotp_twoh.page.crosshair.title"), -1, crossOpen,
                () -> crossOpen = !crossOpen, listTop, listBottom);
        if (crossOpen) {
            CrosshairRow cross = page.crosshair();
            if (cross != null) {
                if (selKind == TargetKind.CROSSHAIR) {
                    chosenTop = at - start;
                    chosenH = CROSS_H;
                }
                crosshairRow(g, cross, x, at, rowW, listTop, listBottom);
                at += CROSS_H;
            }
        }
        at = foldRow(g, x, at, rowW, Component.translatable("gui.rotp_twoh.page.marked.fold"), marks.size(), marksOpen,
                () -> marksOpen = !marksOpen, listTop, listBottom);
        // an empty fold says nothing: its count says it
        if (marksOpen) {
            for (MarkRow row : marks) {
                if (selKind == TargetKind.MARK && selRow == row.row()) {
                    chosenTop = at - start;
                    chosenH = MARK_H;
                }
                if (at + MARK_H > listTop && at < listBottom) {
                    markRow(g, row, x, at, rowW, listTop, listBottom);
                }
                at += MARK_H;
            }
        }
        // the marked Stands (the v8 page), only when the server lists any; his own is on the Self tab
        if (page.stands().stream().anyMatch(StandOps::listed)) {
            List<StandRow> stands = shownStands(query);
            at = foldRow(g, x, at, rowW, Component.translatableWithFallback("gui.rotp_twoh.page.stands.fold",
                    "Marked Stands"), stands.size(), standsOpen, () -> standsOpen = !standsOpen, listTop, listBottom);
            if (standsOpen) {
                for (StandRow row : stands) {
                    if (selKind == TargetKind.STAND && selRow == row.row()) {
                        chosenTop = at - start;
                        chosenH = STAND_H;
                    }
                    if (at + STAND_H > listTop && at < listBottom) {
                        standRow(g, row, x, at, rowW, listTop, listBottom);
                    }
                    at += STAND_H;
                }
            }
        }
        // who he registered for Revive (R775), only when the server lists anyone
        if (!page.registered().isEmpty()) {
            List<OverwriteWire.RegisteredRow> registered = shownRegistered(query);
            at = foldRow(g, x, at, rowW, Component.translatableWithFallback("gui.rotp_twoh.page.registered.fold",
                    "Registered"), registered.size(), registeredOpen, () -> registeredOpen = !registeredOpen, listTop,
                    listBottom);
            if (registeredOpen) {
                for (OverwriteWire.RegisteredRow row : registered) {
                    if (at + REG_H > listTop && at < listBottom) {
                        registeredRow(g, row, x, at, rowW, listTop, listBottom);
                    }
                    at += REG_H;
                }
            }
        }
        at = foldRow(g, x, at, rowW, Component.translatable("gui.rotp_twoh.page.dead.fold"), dead.size(), deadOpen,
                () -> deadOpen = !deadOpen, listTop, listBottom);
        if (deadOpen) {
            for (DeadRow row : dead) {
                if (selKind == TargetKind.DEAD && selRow == row.row()) {
                    chosenTop = at - start;
                    chosenH = DEAD_H;
                }
                if (at + DEAD_H > listTop && at < listBottom) {
                    deadRow(g, row, x, at, rowW, listTop, listBottom);
                }
                at += DEAD_H;
            }
        }
        // what Change Form left of a target (R775), which only Restore Truth gives back, only when there is any
        if (!page.restorable().isEmpty()) {
            List<OwModel.RestorableRow> vessels = shownVessels(query);
            at = foldRow(g, x, at, rowW, Component.translatableWithFallback("gui.rotp_twoh.page.vessels.fold",
                    "Reshaped"), vessels.size(), vesselsOpen, () -> vesselsOpen = !vesselsOpen, listTop,
                    listBottom);
            if (vesselsOpen) {
                for (OwModel.RestorableRow row : vessels) {
                    if (selKind == row.target() && selRow == row.row()) {
                        chosenTop = at - start;
                        chosenH = VESSEL_H;
                    }
                    if (at + VESSEL_H > listTop && at < listBottom) {
                        vesselRow(g, row, x, at, rowW, listTop, listBottom);
                    }
                    at += VESSEL_H;
                }
            }
        }
        g.disableScissor();
        // the chosen target whole in view from the next frame (the rows' places are known only once drawn)
        marksScroll.layout(listTop, listBottom - listTop, at - start);
        marksScroll.keepInView(chosenTop >= 0 ? selKind + ":" + selRow : null, chosenTop, chosenH);
        list(g, marksScroll, x - 2, listTop, x + w - PaperScroll.BAR_W, listBottom, at - start, MARK_H);
        if (!ticked.isEmpty()) {
            batchBar(g, x, batchTop, w);
        }
    }

    /** One scrolled list's frame: its height for the next frame, the shadows, the bar, and its region. */
    private void list(GuiGraphics g, PaperScroll scroll, int x0, int top, int barX, int bottom, int content, int rowH) {
        scroll.layout(top, bottom - top, content);
        PageDraw.shadows(g, scroll, x0, barX - x0 - 1, top, bottom);
        Region region = new Region(x0, top, barX, bottom, scroll, rowH, barX);
        PageDraw.scrollbar(g, scroll, barX, top, bottom, region.onBar(mouseX, mouseY));
        regions.add(region);
    }

    private int foldRow(GuiGraphics g, int x, int y, int w, Component label, int count, boolean open, Runnable toggle,
            int clipTop, int clipBottom) {
        PageDraw.fold(g, x, y + 2, w, label, count, open);
        hit(x, y, w, FOLD_H, clipTop, clipBottom, () -> {
            toggle.run();
            playSound(false);
        });
        return y + FOLD_H;
    }

    private void selectionRow(GuiGraphics g, List<MarkRow> marks, int x, int y, int w) {
        boolean any = !ticked.isEmpty();
        PageDraw.tickBox(g, x, y + 3, any, hover(x, y + 2, 13, 13));
        List<MarkRow> living = TraceRows.living(marks);
        hit(x, y + 2, 13, 13, () -> {
            if (ticked.isEmpty()) {
                ticked.tickAll(living);
            }
            else {
                ticked.clear();
            }
            playSound(false);
        });
        int bx = x + 15;
        bx = selectionButton(g, Component.translatable("gui.rotp_twoh.page.select.all"), bx, y,
                () -> ticked.tickAll(living));
        bx = selectionButton(g, Component.translatable("gui.rotp_twoh.page.select.invert"), bx, y,
                () -> ticked.invert(living));
        selectionButton(g, Component.translatable("gui.rotp_twoh.page.select.clear"), bx, y, ticked::clear);
        PageDraw.textRight(g, Component.translatable("gui.rotp_twoh.page.select.count", ticked.size()), x + w, y + 4,
                INK_SOFT);
    }

    private int selectionButton(GuiGraphics g, Component label, int x, int y, Runnable action) {
        int bw = PageDraw.buttonWidth(label, false);
        PageDraw.button(g, label, x, y, bw, 16, true, hover(x, y, bw, 16), null);
        hit(x, y, bw, 16, () -> {
            action.run();
            playSound(false);
        });
        return x + bw + 2;
    }

    private void crosshairRow(GuiGraphics g, CrosshairRow row, int x, int y, int w, int top, int bottom) {
        boolean selected = selKind == TargetKind.CROSSHAIR;
        PageDraw.rowBack(g, x - 2, y, w + 2, CROSS_H - 2, selected, hover(x, y, w, CROSS_H - 2));
        PageDraw.name(g, row.name(), x + 11, y + 2, w - 11, selected && row.present(), row.present() ? INK : INK_FAINT);
        Component missed = missed(row);
        PageDraw.fitText(g, missed != null ? missed : row.kind().label(), x + 11, y + 12, w - 11,
                missed != null && row.present() ? ERROR : INK_SOFT);
        hit(x, y, w, CROSS_H - 2, top, bottom, () -> select(TargetKind.CROSSHAIR, -1));
    }

    /** Why nothing can be written on what the crosshair was on; null when it is there within reach. */
    @Nullable
    private static Component missed(CrosshairRow row) {
        return !row.present() ? Component.translatable("gui.rotp_twoh.page.crosshair.gone")
                : row.inReach() ? null : StateCode.OUT_OF_REACH.label();
    }

    private void markRow(GuiGraphics g, MarkRow row, int x, int y, int w, int top, int bottom) {
        if (row.erased()) {
            erasedRow(g, row, x, y, w, top, bottom);
            return;
        }
        if (row.isTrace()) {
            traceRow(g, row, x, y, w, top, bottom);
            return;
        }
        boolean selected = selKind == TargetKind.MARK && selRow == row.row();
        boolean rowHover = hover(x, y, w, MARK_H);
        PageDraw.rowBack(g, x - 2, y, w + 2, MARK_H, selected, rowHover);
        boolean box = hover(x, y + 3, 13, 15);
        PageDraw.tickBox(g, x, y + 5, ticked.isTicked(row.row()), box);
        hit(x, y + 3, 13, 15, top, bottom, () -> {
            ticked.toggle(row.row());
            playSound(false);
        });
        PageDraw.typeIcon(g, row.type(), row.entityId(), x + 14, y + 3, false);
        int tx = x + 34;
        PageDraw.name(g, row.name(), tx, y + 2, w - 34 - 58, selected, INK);
        Component dist = Component.translatable("gui.rotp_twoh.page.dist", Math.round(row.distance()));
        int direction = directionTo(row.entityId());
        int right = x + w - 22;
        if (direction >= 0) {
            PageDraw.arrow(g, right - 7, y + 2, direction, INK_SOFT);
            right -= 9;
        }
        PageDraw.textRight(g, dist, right, y + 2, INK_SOFT);
        PageDraw.star(g, x + w - 20, y + 2, row.favourite());
        hit(x + w - 21, y + 1, 11, 11, top, bottom, () -> {
            OwRequests.favourite(page.nonce(), row.row(), !row.favourite());
            playSound(false);
        });
        boolean crossHover = hover(x + w - 10, y + 1, 10, 10);
        PageDraw.cross(g, x + w - 9, y + 2, crossHover);
        hit(x + w - 10, y + 1, 10, 10, top, bottom, () -> OwRequests.forget(page.nonce(), TargetKind.MARK, row.row()));
        PageDraw.health(g, tx, y + 14, 36, row.truth().health(), row.truth().maxHealth());
        Component left = markLeft(TwohClientState.markTicksLeft(row.entityId()));
        if (left != null) {
            PageDraw.fitText(g, left, tx + 40, y + 12, x + w - 22 - tx - 40, INK_SOFT);
        }
        hit(x + 13, y, w - 13 - 22, MARK_H, top, bottom, () -> select(TargetKind.MARK, row.row()));
    }

    /** What a Truth Mark has left: its time, permanent for one that never runs out, nothing for a mark this client lost. */
    @Nullable
    static Component markLeft(long ticks) {
        if (ticks < 0) {
            return null;
        }
        if (ticks == MarkLists.PERMANENT) {
            return Component.translatableWithFallback("gui.rotp_twoh.page.mark.permanent", "Permanent");
        }
        return Component.translatableWithFallback("gui.rotp_twoh.page.mark.left", "%s left",
                MarkLists.clock(MarkLists.seconds(ticks)));
    }

    /** A marked Stand's own mark, from the game-time deadline the page carries; nothing for his own Stand's row. */
    @Nullable
    private Component standMarkLeft(StandRow row) {
        long expires = row.markExpiresAt();
        if (expires < 0) {
            return null;
        }
        return markLeft(expires == Long.MAX_VALUE ? MarkLists.PERMANENT : Math.max(0, expires - gameTime()));
    }

    /**
     * An erased mark (R775): the person or creature is gone until Restore Truth brings them back, so it has no health,
     * distance, tick box or preview; its icon faded, its erased badge, and why it cannot be restored now when it
     * cannot.
     */
    private void erasedRow(GuiGraphics g, MarkRow row, int x, int y, int w, int top, int bottom) {
        boolean selected = selKind == TargetKind.MARK && selRow == row.row();
        PageDraw.rowBack(g, x - 2, y, w + 2, MARK_H, selected, hover(x, y, w, MARK_H));
        PageDraw.typeIcon(g, row.type(), -1, x + 14, y + 3, true);
        int tx = x + 34;
        Component erased = Component.translatable("gui.rotp_twoh.page.dead.erased");
        int nameW = Math.min(PageDraw.width(row.name()), w - 34 - 24 - 10);
        PageDraw.name(g, row.name(), tx, y + 2, w - 34 - 24 - 10, selected, INK_FAINT);
        g.blitSprite(ERASED_BADGE, tx + nameW + 3, y + 3, 7, 7);
        PageDraw.star(g, x + w - 20, y + 2, row.favourite());
        hit(x + w - 21, y + 1, 11, 11, top, bottom, () -> {
            OwRequests.favourite(page.nonce(), row.row(), !row.favourite());
            playSound(false);
        });
        boolean ready = row.restoreStatus() == StateCode.OK;
        PageDraw.fitText(g, ready ? erased : row.restoreStatus().label(), tx, y + 12, w - 34, ready ? INK_SOFT : ERROR);
        hit(x, y, w - 22, MARK_H, top, bottom, () -> select(TargetKind.MARK, row.row()));
    }

    /**
     * A mark whose entity left this dimension (canon brief 7): greyed, where it went and how long the trace lasts; no
     * tick box, since its one operation, the summon, is written on it alone.
     */
    private void traceRow(GuiGraphics g, MarkRow row, int x, int y, int w, int top, int bottom) {
        boolean selected = selKind == TargetKind.MARK && selRow == row.row();
        PageDraw.rowBack(g, x - 2, y, w + 2, MARK_H, selected, hover(x, y, w, MARK_H));
        PageDraw.typeIcon(g, row.type(), -1, x + 14, y + 3, true);
        int tx = x + 34;
        PageDraw.name(g, row.name(), tx, y + 2, w - 34 - 24, selected, INK_FAINT);
        PageDraw.star(g, x + w - 20, y + 2, row.favourite());
        hit(x + w - 21, y + 1, 11, 11, top, bottom, () -> {
            OwRequests.favourite(page.nonce(), row.row(), !row.favourite());
            playSound(false);
        });
        PageDraw.cross(g, x + w - 9, y + 2, hover(x + w - 10, y + 1, 10, 10));
        hit(x + w - 10, y + 1, 10, 10, top, bottom, () -> OwRequests.forget(page.nonce(), TargetKind.MARK, row.row()));
        Component line = Component.translatable("gui.rotp_twoh.page.trace.line", dimensionName(row.trace().dimension()),
                TraceRows.clock(TraceRows.secondsLeft(row.trace(), gameTime())));
        PageDraw.fitText(g, line, tx, y + 12, w - 34, INK_SOFT);
        hit(x, y, w - 22, MARK_H, top, bottom, () -> select(TargetKind.MARK, row.row()));
    }

    /** A recalled Stand's head is drawn at half strength. */
    private static final int RECALLED_TINT = 0x80FFFFFF;

    /** Whether the Stand is out or recalled, in words. */
    static Component standState(StandRow row) {
        if (StandOps.erased(row, OwState.defs()::op)) {
            return Component.translatableWithFallback("gui.rotp_twoh.page.stand.erased", "Erased");
        }
        return row.out() ? Component.translatableWithFallback("gui.rotp_twoh.page.stand.out", "Summoned")
                : Component.translatableWithFallback("gui.rotp_twoh.page.stand.recalled", "Recalled");
    }

    /** Its user and resolve, for the row's second line; an erased one has no resolve to show. */
    static Component standLine(StandRow row) {
        // the resolve of a Stand whose user is away is not known
        return row.maxResolveLevel() <= 0 || StandOps.erased(row, OwState.defs()::op) ? row.userName()
                : Component.translatableWithFallback("gui.rotp_twoh.page.stand.line", "%1$s · resolve %2$s/%3$s",
                        row.userName(), row.resolveLevel(), row.maxResolveLevel());
    }

    /**
     * A marked Stand (the v8 page): its own head, faded while recalled; its name and whether it is out on the first
     * line, its user and resolve on the second. No tick box (the batch takes living marks) and no star (favourites
     * are the marks'); the cross forgets this one Stand's mark, and is not there without one.
     */
    private void standRow(GuiGraphics g, StandRow row, int x, int y, int w, int top, int bottom) {
        boolean selected = selKind == TargetKind.STAND && selRow == row.row();
        PageDraw.rowBack(g, x - 2, y, w + 2, STAND_H, selected, hover(x, y, w, STAND_H));
        StandIcons.draw(g, row.standId(), x + 14, y + 3, 16, row.out() ? 0xFFFFFFFF : RECALLED_TINT);
        int tx = x + 34;
        Component state = standState(row);
        int stateRight = x + w - 13;
        PageDraw.textRight(g, state, stateRight, y + 2, row.out() ? INK_SOFT : INK_FAINT);
        PageDraw.name(g, row.standName(), tx, y + 2, stateRight - PageDraw.width(state) - 4 - tx, selected,
                row.out() ? INK : INK_SOFT);
        if (StandOps.marked(row)) {
            PageDraw.cross(g, x + w - 9, y + 2, hover(x + w - 10, y + 1, 10, 10));
            hit(x + w - 10, y + 1, 10, 10, top, bottom, () -> {
                OwRequests.forget(page.nonce(), TargetKind.STAND, row.row());
                playSound(false);
            });
        }
        Component left = standMarkLeft(row);
        int leftW = left != null ? PageDraw.width(left) + 4 : 0;
        if (left != null) {
            PageDraw.textRight(g, left, x + w, y + 12, INK_SOFT);
        }
        PageDraw.fitText(g, standLine(row), tx, y + 12, w - 34 - leftW, INK_SOFT);
        hit(x, y, w - 12, STAND_H, top, bottom, () -> select(TargetKind.STAND, row.row()));
    }

    private long gameTime() {
        return minecraft.level != null ? minecraft.level.getGameTime() : 0;
    }

    /** Which of the eight arrows points at a tracked entity, relative to where the player looks; -1 untracked. */
    private int directionTo(int entityId) {
        Entity entity = minecraft.level != null ? minecraft.level.getEntity(entityId) : null;
        if (entity == null || minecraft.player == null) {
            return -1;
        }
        Vec3 d = entity.position().subtract(minecraft.player.position());
        float yaw = (float) Math.toDegrees(Math.atan2(-d.x, d.z));
        float rel = Mth.wrapDegrees(yaw - minecraft.player.getYRot());
        return Math.floorMod(Math.round(rel / 45F), 8);
    }

    private void deadRow(GuiGraphics g, DeadRow row, int x, int y, int w, int top, int bottom) {
        boolean selected = selKind == TargetKind.DEAD && selRow == row.row();
        PageDraw.rowBack(g, x - 2, y, w + 2, DEAD_H - 1, selected, hover(x, y, w, DEAD_H - 1));
        PageDraw.typeIcon(g, row.type(), -1, x, y + 3, true);
        int tx = x + 20;
        Component shownName = selected ? row.name().copy().withStyle(ChatFormatting.BOLD) : row.name();
        int nameW = Math.min(PageDraw.width(shownName), w - 20 - 64);
        PageDraw.name(g, row.name(), tx, y + 2, w - 20 - 64, selected, INK);
        g.blitSprite(row.category().sprite(), tx + nameW + 3, y + 3, 7, 7);
        boolean blocked = row.state() != StateCode.OK;
        Component price = Component.translatable("gui.rotp_twoh.page.revive_price", OwText.price(row.price()));
        PageDraw.textRight(g, price, x + w, y + 2, blocked ? INK_FAINT : row.price() > page.souls() ? ERROR : INK);
        long now = minecraft.level != null ? minecraft.level.getGameTime() : 0;
        Object[] ago = OwText.ago(OwText.secondsAgo(row.secondsAgo(), row.receivedAt(), now));
        Component when = Component.translatable("gui.rotp_twoh.page.ago." + ago[0], ago[1]);
        Component where = Component.translatable("gui.rotp_twoh.page.where", dimensionName(row.dimension()),
                row.pos().getX(), row.pos().getY(), row.pos().getZ());
        PageDraw.fitText(g, Component.translatable("gui.rotp_twoh.page.died", when, where), tx, y + 12, w - 20 - 12,
                INK_SOFT);
        PageDraw.cross(g, x + w - 9, y + 12, hover(x + w - 10, y + 11, 10, 10));
        hit(x + w - 10, y + 11, 10, 10, top, bottom, () -> OwRequests.forget(page.nonce(), TargetKind.DEAD,
                row.row()));
        int ly = y + 22;
        if (blocked) {
            PageDraw.fitText(g, row.state().label(), tx, ly, w - 20, ERROR);
        }
        else {
            Truth rec = row.record();
            g.blitSprite(HEART, tx, ly - 1, 9, 9);
            String hp = Math.round(rec.health()) + "/" + Math.round(rec.maxHealth());
            PageDraw.text(g, hp, tx + 11, ly, INK);
            int ex = tx + 11 + font.width(hp) + 4;
            for (OwModel.EffectView e : rec.effects()) {
                if (ex + 9 > x + w - 50) {
                    break;
                }
                PageDraw.effect(g, e, ex, ly - 1);
                ex += 10;
            }
            if (row.price() > page.souls()) {
                PageDraw.text(g, Component.translatable("gui.rotp_twoh.page.short",
                        OwText.souls(row.price() - page.souls())), ex + 2, ly, ERROR);
            }
            else if (rec.owner() != null) {
                PageDraw.fitText(g, Component.translatable("gui.rotp_twoh.page.owner", rec.owner()), ex + 2, ly,
                        x + w - ex - 2, INK_SOFT);
            }
        }
        hit(x, y, w - 12, DEAD_H - 1, top, bottom, () -> select(TargetKind.DEAD, row.row()));
    }

    /** The death a registration leads to for Revive, once that death's row is on the page and can be revived. */
    private int reviveRow(OverwriteWire.RegisteredRow row) {
        return MarkLists.reviveRow(row, dead -> page.deadRow(dead).map(d -> d.state() == StateCode.OK).orElse(false));
    }

    /**
     * A registration for Revive (R775): its icon, faded once it fell; its name; alive, fallen or erased on the right,
     * or that it cannot be revived. A fallen one whose death is on the page opens that death, where Revive is.
     */
    private void registeredRow(GuiGraphics g, OverwriteWire.RegisteredRow row, int x, int y, int w, int top,
            int bottom) {
        int dead = reviveRow(row);
        boolean selected = dead >= 0 && selKind == TargetKind.DEAD && selRow == dead;
        boolean alive = row.state() == OverwriteWire.RegistrationState.ALIVE;
        PageDraw.rowBack(g, x - 2, y, w + 2, REG_H - 1, selected, dead >= 0 && hover(x, y, w, REG_H - 1));
        PageDraw.typeIcon(g, row.type(), -1, x, y + 1, !alive);
        int tx = x + 20;
        Component state = switch (row.state()) {
            case ALIVE -> Component.translatableWithFallback("gui.rotp_twoh.page.registered.alive", "Alive");
            case FALLEN -> row.revivable()
                    ? Component.translatableWithFallback("gui.rotp_twoh.page.registered.fallen", "Fallen")
                    : Component.translatableWithFallback("gui.rotp_twoh.page.registered.no_revive",
                            "Cannot be revived");
            case ERASED -> Component.translatable("gui.rotp_twoh.page.dead.erased");
        };
        boolean refused = row.state() == OverwriteWire.RegistrationState.FALLEN && !row.revivable();
        PageDraw.textRight(g, state, x + w, y + 5, refused ? ERROR : INK_SOFT);
        PageDraw.name(g, row.name(), tx, y + 5, x + w - PageDraw.width(state) - 4 - tx, selected,
                alive || dead >= 0 ? INK : INK_FAINT);
        if (dead >= 0) {
            hit(x, y, w, REG_H - 1, top, bottom, () -> select(TargetKind.DEAD, dead));
        }
    }

    /**
     * What Change Form left of a target (R775): the thing it is now, where it is, and Restore Truth's price, or why
     * it cannot be restored now. Its one operation is Restore Truth, on the Target tab.
     */
    private void vesselRow(GuiGraphics g, OwModel.RestorableRow row, int x, int y, int w, int top, int bottom) {
        boolean selected = selKind == row.target() && selRow == row.row();
        PageDraw.rowBack(g, x - 2, y, w + 2, VESSEL_H - 1, selected, hover(x, y, w, VESSEL_H - 1));
        PageDraw.typeIcon(g, row.type(), -1, x, y + 3, false);
        int tx = x + 20;
        boolean ready = row.status() == StateCode.OK;
        Component price = Component.translatable("gui.rotp_twoh.page.restore_price", OwText.price(row.restorePrice()));
        PageDraw.textRight(g, price, x + w, y + 2, !ready ? INK_FAINT : row.restorePrice() > page.souls() ? ERROR
                : INK);
        PageDraw.name(g, row.name(), tx, y + 2, x + w - PageDraw.width(price) - 4 - tx, selected, INK);
        Component line = ready ? Component.translatable("gui.rotp_twoh.page.where", dimensionName(row.dimension()),
                row.position().getX(), row.position().getY(), row.position().getZ()) : row.status().label();
        PageDraw.fitText(g, line, tx, y + 12, w - 20, ready ? INK_SOFT : ERROR);
        hit(x, y, w, VESSEL_H - 1, top, bottom, () -> select(row.target(), row.row()));
    }

    private Component dimensionName(ResourceLocation dimension) {
        return DimensionNames.of(dimension);
    }

    // ---------------------------------------------------------------------------------------------- Marks: batch
    /** The operations a batch offers: those whose definition fits living marks and is one of the batched kinds. */
    private List<OpDef> batchOps() {
        List<OpDef> out = new ArrayList<>();
        for (OpDef op : OwState.defs().ops()) {
            String path = op.id().getPath();
            if (op.fits(OwModel.T_LIVING) && ("harm".equals(path) || "erase".equals(path))) {
                out.add(op);
            }
        }
        return out;
    }

    private List<MarkRow> tickedRows() {
        return ticked.targets(page.marks(), false);
    }

    private void batchBar(GuiGraphics g, int x, int y, int w) {
        g.fill(x, y, x + w, y + 1, LINE_SOFT);
        int bx = x;
        int by = y + 4;
        Component forget = Component.translatable("gui.rotp_twoh.page.batch.forget");
        int bw = PageDraw.buttonWidth(forget, false);
        PageDraw.button(g, forget, bx, by, bw, 16, true, hover(bx, by, bw, 16), null);
        hit(bx, by, bw, 16, () -> {
            OwRequests.forgetRows(page.nonce(), rowsOf(ticked.targets(page.marks(), true)));
            ticked.clear();
            batchOp = -1;
            playSound(false);
        });
        int ix = x;
        int iy = y + 24;
        for (OpDef op : batchOps()) {
            boolean on = op.index() == batchOp;
            PageDraw.iconFilter(g, op.icon(), 16, ix, iy, 19, on, hover(ix, iy, 19, 19));
            if (hover(ix, iy, 19, 19)) {
                tip(op.name());
            }
            hit(ix, iy, 19, 19, () -> {
                batchOp = on ? -1 : op.index();
                OwModel.Magnitude range = batchRange(op);
                batchMagnitude = range != null ? range.initial() : PageDraft.initial(op);
                forgetBatch();
                batchScroll.home();
                playSound(false);
            });
            ix += 20;
        }
    }

    private static List<Integer> rowsOf(List<MarkRow> rows) {
        List<Integer> out = new ArrayList<>();
        for (MarkRow r : rows) {
            out.add(r.row());
        }
        return out;
    }

    private void batchColumn(GuiGraphics g) {
        OpDef op = OwState.defs().op(batchOp).orElse(null);
        if (op == null) {
            batchOp = -1;
            return;
        }
        int x = layout.rightX();
        int w = layout.rightW();
        int y = layout.top();
        g.blitSprite(op.icon(), x, y, 16, 16);
        PageDraw.bold(g, op.name(), x + 20, y + 4, w - 20, INK);
        y += 20;
        List<MarkRow> rows = tickedRows();
        boolean several = rows.size() > 1;
        OwModel.Magnitude mag = batchRange(op);
        if (mag != null) {
            batchMagnitude = mag.clamp(batchMagnitude);
            Component unit = Component.translatable("overwrite.rotp_twoh.unit." + mag.unit());
            PageDraw.text(g, unit, x, y + 5, INK_SOFT);
            int sx = x + Math.max(28, PageDraw.width(unit) + 6);
            slider(g, AmountScale.of(mag), batchMagnitude, Component.literal(MagnitudeText.slider(mag, batchMagnitude)),
                    sx, y, x + w - sx, true);
            y += 22;
        }
        List<BatchTotals.Entry> entries = new ArrayList<>();
        Map<Integer, Long> prices = new HashMap<>();
        int footer = 50;
        int listTop = y;
        int listBottom = Math.max(listTop + BATCH_ROW_H, layout.bottom() - footer);
        int rowW = w - PaperScroll.BAR_W - 3;
        g.enableScissor(x - PageDraw.POINTER_ROOM, listTop, x + w, listBottom);
        int at = listTop - batchScroll.offset();
        for (MarkRow r : rows) {
            OwPricing.Query q = new OwPricing.Query(op, TargetKind.MARK, r.row(), batchMagnitude, 0, false, -1);
            StateCode state = OwPricing.availability(q);
            boolean favPassed = several && r.favourite();
            long price = OwPricing.price(q);
            entries.add(new BatchTotals.Entry(r.row(), price, state == StateCode.OK, r.favourite()));
            prices.put(r.row(), price);
            if (at + BATCH_ROW_H > listTop && at < listBottom) {
                PageDraw.typeIcon(g, r.type(), r.entityId(), x, at + 1, false);
                boolean skip = favPassed || state != StateCode.OK;
                Component stayed = batchReasons.get(r.row());
                int room = stayed == null ? 70 : Math.min(PageDraw.width(stayed), (rowW - 20) * 3 / 5) + 4;
                PageDraw.fitText(g, r.name(), x + 20, at + 5, rowW - 20 - room, skip ? INK_FAINT : INK);
                if (stayed != null) {
                    PageDraw.fitText(g, stayed, x + rowW - room + 4, at + 5, room - 4, ERROR);
                    hover.named(g, x, at, rowW, BATCH_ROW_H, r.name(), PageDraw.width(r.name()) > rowW - 20 - room,
                            PageDraw.width(stayed) > room - 4 ? stayed : null);
                }
                else {
                    Component right = favPassed ? Component.translatable("gui.rotp_twoh.page.batch.fav_skip")
                            : state != StateCode.OK ? Component.translatable("gui.rotp_twoh.page.batch.skip",
                                    state.label()) : Component.literal(OwText.price(price));
                    PageDraw.textRight(g, right, x + rowW, at + 5, favPassed ? INK_FAINT : state != StateCode.OK ? ERROR
                            : INK);
                }
            }
            at += BATCH_ROW_H;
        }
        g.disableScissor();
        list(g, batchScroll, x - 2, listTop, x + w - PaperScroll.BAR_W, listBottom, rows.size() * BATCH_ROW_H,
                BATCH_ROW_H);
        BatchTotals.Result result = BatchTotals.of(entries);
        long total = result.total();
        int count = result.count();
        List<Integer> send = result.rows();
        y = listBottom + 2;
        g.fill(x, y, x + w, y + 1, LINE_SOFT);
        y += 4;
        PageDraw.fitText(g, Component.translatable("gui.rotp_twoh.page.batch.total",
                OwText.price(result.known() ? total : PagePrices.PENDING), OwText.souls(page.souls())), x, y, w,
                total > page.souls() ? ERROR : INK);
        if (batchFailures != null) {
            PageDraw.fitText(g, batchFailures, x, y + 11, w, ERROR);
        }
        int by = layout.bottom() - 18;
        Component write = Component.translatable("gui.rotp_twoh.page.batch.write", count);
        int bw = Math.max(64, PageDraw.buttonWidth(write, false));
        // the rows stay ticked until they are answered, and a second press before that would write them again
        boolean waits = batchWaits > 0 && gameTime() < batchUntil;
        boolean can = count > 0 && result.known() && total <= page.souls() && !waits;
        PageDraw.button(g, write, x, by, bw, 18, can, can && hover(x, by, bw, 18), null);
        if (can) {
            double amount = batchMagnitude;
            // written at once; the batch stays open so a row the server refused still shows why
            hit(x, by, bw, 18, () -> {
                forgetBatch();
                batchWaits = OwRequests.inscribeRows(page.nonce(), send, op.index(), amount, 0, false,
                        session.holdSeconds(op), prices);
                batchUntil = gameTime() + OwRequests.answerTicks(batchWaits);
                playSound(false);
            });
        }
        Component cancel = Component.translatable("gui.rotp_twoh.page.cancel");
        int cw = Math.max(44, PageDraw.buttonWidth(cancel, false));
        PageDraw.button(g, cancel, x + bw + 3, by, cw, 18, true, hover(x + bw + 3, by, cw, 18), null);
        hit(x + bw + 3, by, cw, 18, () -> {
            batchOp = -1;
            forgetBatch();
            playSound(false);
        });
    }

    // ---------------------------------------------------------------------------------------------- Target: truth
    /** The left column scrolls as one when the truth is longer than the page. */
    private int truthStart() {
        return layout.top() - truthScroll.offset();
    }

    private void truthEnd(GuiGraphics g, int start, int end) {
        g.disableScissor();
        int x = layout.leftX();
        int w = layout.leftW();
        list(g, truthScroll, x - 2, layout.top(), x + w - PaperScroll.BAR_W, layout.bottom(), end - start, 12);
    }

    private void targetTruth(GuiGraphics g) {
        int x = layout.leftX();
        g.enableScissor(x - PageDraw.POINTER_ROOM, layout.top(), x + layout.leftW(), layout.bottom());
        int start = truthStart();
        int end;
        switch (selKind) {
            case MARK -> {
                Optional<MarkRow> row = page.mark(selRow);
                end = row.isEmpty() ? lost(g, x, start) : row.get().erased() ? erasedTruth(g, row.get(), start)
                        : row.get().isTrace() ? traceTruth(g, row.get(), start)
                        : truth(g, row.get().name(), row.get().type(),
                        row.get().entityId(), Component.translatable(row.get().player() ? "gui.rotp_twoh.page.kind.player"
                                : "gui.rotp_twoh.page.kind.creature"), row.get().truth(), row.get().distance(),
                        TargetKind.MARK, row.get().row(), "gui.rotp_twoh.page.written_on_it", start, null);
            }
            case DEAD -> {
                // one record index for a death (Revive) and a changed form (Restore Truth)
                Optional<DeadRow> row = page.deadRow(selRow);
                Optional<OwModel.RestorableRow> vessel = page.restorableRow(selRow);
                end = row.isPresent() ? deadTruth(g, row.get(), start)
                        : vessel.isPresent() ? vesselTruth(g, vessel.get(), start) : lost(g, x, start);
            }
            case CROSSHAIR, CROSSHAIR_FRONT -> {
                CrosshairRow row = page.crosshair();
                end = row == null ? lost(g, x, start) : crosshairTruth(g, row, start);
            }
            case STAND -> {
                Optional<StandRow> row = page.stand(selRow);
                if (row.isPresent()) {
                    lastStand = row.get();
                    end = standTruth(g, row.get(), start);
                }
                else {
                    end = lostStand(g, start);
                }
            }
            case CELL -> end = cellTruth(g, x, start);
            // nothing chosen: the page stays blank
            default -> end = start;
        }
        truthEnd(g, start, end);
    }

    /** What lies in a cell; of an empty one, and of all that lies in a chest at once, there is only the name. */
    private int cellTruth(GuiGraphics g, int x, int y) {
        int w = layout.leftW() - PaperScroll.BAR_W - 3;
        OwItems.Held held = PageOps.stack(page, selKind, selRow);
        if (held != null) {
            return stackTruth(g, held, selKind, selRow, x, y, w);
        }
        Component name = PageOps.name(page, selKind, selRow);
        if (name == null) {
            return lost(g, x, y);
        }
        PageDraw.bold(g, name, x, y + 4, w, INK);
        return y + 18;
    }

    private int lost(GuiGraphics g, int x, int y) {
        if (!answers.tookAway(selKind, selRow)) {
            PageDraw.bold(g, Component.translatable("gui.rotp_twoh.page.target.lost"), x, y + 4, layout.leftW() - 8,
                    INK_SOFT);
        }
        return y + 18;
    }

    /**
     * A marked Stand the server no longer lists (TARGET_LOST: its user lost it or took another Stand): the Stand it
     * was, faded, and why it is gone; with nothing remembered, the plain lost line.
     */
    private int lostStand(GuiGraphics g, int y0) {
        int x = layout.leftX();
        StandRow was = lastStand != null && lastStand.row() == selRow ? lastStand : null;
        if (was == null) {
            return lost(g, x, y0);
        }
        int w = layout.leftW() - PaperScroll.BAR_W - 3;
        StandIcons.draw(g, was.standId(), x, y0 + 2, 32, RECALLED_TINT);
        PageDraw.bold(g, was.standName(), x + 38, y0 + 8, w - 38, INK_FAINT);
        PageDraw.fitText(g, Component.translatableWithFallback("gui.rotp_twoh.page.stand.kind", "%s's Stand",
                was.userName()), x + 38, y0 + 20, w - 38, INK_FAINT);
        int y = y0 + 42;
        if (!answers.tookAway(selKind, selRow)) {
            y += PageDraw.band(g, x, y, w, Component.translatableWithFallback("gui.rotp_twoh.page.stand.lost",
                    "This Stand is gone: its user lost it or took another"), PaperKit.Glyph.WARNING, ERROR, null) + 4;
        }
        return y;
    }

    /**
     * A marked Stand (the v8 page): its own head, faded while recalled; who uses it, his resolve, whether it is out,
     * and what is written on it with each record's restore. No health and no revive record: a Stand has neither.
     */
    private int standTruth(GuiGraphics g, StandRow row, int y0) {
        int x = layout.leftX();
        int w = layout.leftW() - PaperScroll.BAR_W - 3;
        StandIcons.draw(g, row.standId(), x, y0 + 2, 32, row.out() ? 0xFFFFFFFF : RECALLED_TINT);
        PageDraw.bold(g, row.standName(), x + 38, y0 + 8, w - 38, INK);
        PageDraw.fitText(g, Component.translatableWithFallback("gui.rotp_twoh.page.stand.kind", "%s's Stand",
                row.userName()), x + 38, y0 + 20, w - 38, INK_SOFT);
        int y = y0 + 42;
        Component resolve = Component.translatableWithFallback("gui.rotp_twoh.page.stat.resolve", "Resolve");
        Component state = Component.translatableWithFallback("gui.rotp_twoh.page.stat.state", "State");
        int vx = x + valueColumn(VALUE_X, resolve, state);
        PageDraw.text(g, resolve, x, y, INK_SOFT);
        PageDraw.text(g, row.maxResolveLevel() <= 0 || StandOps.erased(row, OwState.defs()::op) ? Component.literal("—")
                : Component.translatableWithFallback("gui.rotp_twoh.page.stand.resolve", "%s / %s",
                row.resolveLevel(), row.maxResolveLevel()), vx, y, INK);
        y += 11;
        PageDraw.text(g, state, x, y, INK_SOFT);
        PageDraw.text(g, standState(row), vx, y, row.out() ? INK : INK_SOFT);
        y += 15;
        return writtenStates(g, TargetKind.STAND, row.row(), x, y, w, "gui.rotp_twoh.page.written_on_it");
    }

    /** The big icon and the name: a Stand's own head where there is one, else the creature's. */
    private void head(GuiGraphics g, ResourceLocation type, int entityId, boolean faded, @Nullable ResourceLocation stand,
            Component name, Component kindLine, int x, int y, int w) {
        if (stand == null || !StandIcons.draw(g, stand, x, y, 32)) {
            PageDraw.typeIcon(g, type, entityId, x, y, faded, 32);
        }
        PageDraw.bold(g, name, x + 38, y + 6, w - 38, INK);
        PageDraw.fitText(g, kindLine, x + 38, y + 18, w - 38, INK_SOFT);
    }

    private int truth(GuiGraphics g, Component name, ResourceLocation type, int entityId, Component kindLine, Truth t,
            double distance, TargetKind kind, int row, String statesHeading, int y0, @Nullable ResourceLocation stand) {
        int x = layout.leftX();
        int w = layout.leftW() - PaperScroll.BAR_W - 3;
        head(g, type, entityId, false, stand, name, kindLine, x, y0 + 2, w);
        int y = y0 + 40;
        int vx = x + valueColumn(VALUE_X, stat("health"), stat("armor"), stat("attack"), stat("speed"), stat("distance"),
                stat("soul"), stat("stand"), stat("owner"), stat("effects"));
        y = statRow(g, x, vx, y, w, "health", null, t);
        y = statRow(g, x, vx, y, w, "armor", t.armor(), t);
        y = statRow(g, x, vx, y, w, "attack", t.attack(), t);
        y = statRow(g, x, vx, y, w, "speed", t.speed(), t);
        if (distance >= 0) {
            PageDraw.text(g, stat("distance"), x, y, INK_SOFT);
            PageDraw.text(g, Component.translatable("gui.rotp_twoh.page.dist", Math.round(distance)), vx, y, INK);
            y += 11;
        }
        if (t.soulValue() > 0) {
            PageDraw.text(g, stat("soul"), x, y, INK_SOFT);
            PageDraw.text(g, OwText.souls(t.soulValue()), vx, y, INK);
            y += 11;
        }
        PageDraw.text(g, stat("stand"), x, y, INK_SOFT);
        ResourceLocation standId = stand != null ? stand : StandIcons.byName(t.stand());
        int sx = vx;
        if (t.stand() != null && StandIcons.draw(g, standId, sx, y - 2, 12)) {
            sx += 14;
        }
        PageDraw.fitText(g, t.stand() != null ? t.stand() : Component.literal("—"), sx, y, x + w - sx, INK);
        y += 11;
        if (t.owner() != null) {
            PageDraw.text(g, stat("owner"), x, y, INK_SOFT);
            PageDraw.fitText(g, t.owner(), vx, y, Math.max(0, x + w - vx), INK);
            y += 11;
        }
        PageDraw.text(g, stat("effects"), x, y, INK_SOFT);
        if (t.effects().isEmpty()) {
            PageDraw.text(g, Component.translatable("gui.rotp_twoh.page.none"), vx, y, INK);
        }
        int ex = vx;
        for (OwModel.EffectView e : t.effects()) {
            if (ex + 9 > x + w) {
                break;
            }
            PageDraw.effect(g, e, ex, y - 1);
            ex += 10;
        }
        y += 15;
        return writtenStates(g, kind, row, x, y, w, statesHeading);
    }

    private static Component stat(String key) {
        return Component.translatable("gui.rotp_twoh.page.stat." + key);
    }

    /** How far behind their labels the values of one block of facts begin: {@code least}, or clear of the widest label. */
    private static int valueColumn(int least, Component... labels) {
        int column = least;
        for (Component label : labels) {
            column = Math.max(column, PageDraw.width(label) + VALUE_GAP);
        }
        return column;
    }

    /** A bar at {@code vx} in a row of {@code w} from {@code x}, with room for its numbers behind it. */
    private static int barWidth(int x, int vx, int w) {
        return Math.max(0, Math.min(60, x + w - vx - 40));
    }

    private int statRow(GuiGraphics g, int x, int vx, int y, int w, String key, @Nullable Float value, Truth t) {
        if (value != null && Float.isNaN(value)) {
            return y;
        }
        PageDraw.text(g, stat(key), x, y, INK_SOFT);
        if (value == null) {
            if (Float.isNaN(t.maxHealth())) {
                return y;
            }
            int barW = barWidth(x, vx, w);
            PageDraw.health(g, vx, y + 2, barW, t.health(), t.maxHealth());
            PageDraw.text(g, Math.round(t.health()) + "/" + Math.round(t.maxHealth()), vx + barW + 4, y, INK_SOFT);
        }
        else {
            PageDraw.text(g, trim(value), vx, y, INK);
        }
        return y + 11;
    }

    private static String trim(float v) {
        return v == Math.rint(v) ? Long.toString((long) v) : String.format(java.util.Locale.ROOT, "%.2f", v);
    }

    /**
     * The states written on this target, each with its restore button showing its price (a quarter of the original). A
     * record the server gives no restore price for shows the button greyed and says it cannot be restored now; only one
     * TWOH exists, so the words never name another writer (owner, 2026-11-26).
     */
    private int writtenStates(GuiGraphics g, TargetKind kind, int row, int x, int y, int w, String headingKey) {
        List<WrittenStates.Entry> states = written.on(kind, row);
        if (states.isEmpty()) {
            return y;
        }
        PageDraw.fold(g, x, y, w, Component.translatable(headingKey), states.size(), true);
        y += 14;
        int top = layout.top();
        int bottom = layout.bottom();
        for (WrittenStates.Entry entry : states) {
            StateRecord record = entry.record();
            if (entry.op() != null) {
                g.blitSprite(entry.op().icon(), x, y + 1, 16, 16);
            }
            // restoring his own write is free (owner, 2026-12-11): no price on the button then
            Component tag = record.restorePrice() == 0 ? Component.translatable("gui.rotp_twoh.page.restore")
                    : Component.translatable("gui.rotp_twoh.page.restore_price", OwText.price(record.restorePrice()));
            int bw = PageDraw.buttonWidth(tag, false);
            int labelW = w - 24 - bw;
            if (record.realmBound()) {
                labelW -= 12;
            }
            FormattedCharSequence label = PageDraw.fit(WrittenStates.fitted(entry.label(), labelW, PageDraw::width), labelW);
            PageDraw.text(g, label, x + 20, y + 5, INK);
            if (record.realmBound()) {
                // written inside his Heaven (StateRow.realmBound): the realm's mark after the name
                g.blitSprite(REALM_BOUND, x + 20 + PageDraw.font().width(label) + 3, y + 4, 9, 9);
            }
            boolean over = hover(x + w - bw, y, bw, 18) && y + 18 > top && y < bottom;
            PageDraw.button(g, tag, x + w - bw, y, bw, 18, entry.takes(), entry.takes() && over, null);
            if (entry.open() && over && (kind == TargetKind.SELF || kind == TargetKind.MARK)
                    && record.recordIndex() >= 0) {
                echoRecord = record.recordIndex();
                echoKind = kind;
                echoRow = kind == TargetKind.SELF ? -1 : row;
            }
            if (entry.takes()) {
                hit(x + w - bw, y, bw, 18, top, bottom, () -> {
                    if (written.takeBack(kind, row, entry)) {
                        playSound(false);
                    }
                });
            }
            else if (record.restorePrice() < 0 && over) {
                hover.zone(g, x + w - bw, y, bw, 18,
                        Component.translatable("gui.rotp_twoh.page.restore.unquoted"));
            }
            y += 21;
        }
        return y + 4;
    }

    private int deadTruth(GuiGraphics g, DeadRow row, int y0) {
        int x = layout.leftX();
        int w = layout.leftW() - PaperScroll.BAR_W - 3;
        Truth rec = row.record();
        Component kindLine = rec.owner() != null
                ? Component.translatable("gui.rotp_twoh.page.dead.kind_owner", row.category().label(), rec.owner())
                : row.category().label();
        head(g, row.type(), -1, true, null, row.name(), kindLine, x, y0 + 2, w);
        int y = y0 + 40;
        long now = minecraft.level != null ? minecraft.level.getGameTime() : 0;
        Object[] ago = OwText.ago(OwText.secondsAgo(row.secondsAgo(), row.receivedAt(), now));
        Component when = Component.translatable("gui.rotp_twoh.page.ago." + ago[0], ago[1]);
        Component where = Component.translatable("gui.rotp_twoh.page.where", dimensionName(row.dimension()),
                row.pos().getX(), row.pos().getY(), row.pos().getZ());
        y += PageDraw.wrap(g, Component.translatable("gui.rotp_twoh.page.died", when, where), x, y, w, INK_SOFT,
                Integer.MAX_VALUE) + 4;
        PageDraw.fold(g, x, y, w, Component.translatable("gui.rotp_twoh.page.dead.record"), -1, true);
        y += 14;
        Component back = Component.translatable("gui.rotp_twoh.page.dead.returns_with");
        int vx = x + valueColumn(VALUE_X + VALUE_GAP, back, stat("effects"), stat("stand"));
        PageDraw.text(g, back, x, y, INK_SOFT);
        PageDraw.health(g, vx, y + 2, 50, rec.health(), rec.maxHealth());
        PageDraw.text(g, Math.round(rec.health()) + "/" + Math.round(rec.maxHealth()), vx + 54, y, INK_SOFT);
        y += 11;
        PageDraw.text(g, stat("effects"), x, y, INK_SOFT);
        int ex = vx;
        if (rec.effects().isEmpty()) {
            PageDraw.text(g, Component.translatable("gui.rotp_twoh.page.none"), vx, y, INK);
        }
        for (OwModel.EffectView e : rec.effects()) {
            PageDraw.effect(g, e, ex, y - 1);
            ex += 10;
        }
        y += 11;
        PageDraw.text(g, stat("stand"), x, y, INK_SOFT);
        int sx = vx;
        if (rec.stand() != null && StandIcons.draw(g, StandIcons.byName(rec.stand()), sx, y - 2, 12)) {
            sx += 14;
        }
        PageDraw.fitText(g, rec.stand() != null ? rec.stand() : Component.literal("—"), sx, y, x + w - sx, INK);
        y += 15;
        if (row.state() != StateCode.OK) {
            y += PageDraw.band(g, x, y, w, row.state().label(), PaperKit.Glyph.WARNING, ERROR, null) + 4;
        }
        return y;
    }

    /**
     * An erased mark (R775): no body to read, so no stats and no preview; its name and that it is erased, and why
     * Restore Truth cannot bring it back now when it cannot. Restore Truth is its one operation, on the right.
     */
    private int erasedTruth(GuiGraphics g, MarkRow row, int y0) {
        int x = layout.leftX();
        int w = layout.leftW() - PaperScroll.BAR_W - 3;
        head(g, row.type(), -1, true, null, row.name(), Component.translatable("gui.rotp_twoh.page.dead.erased"), x,
                y0 + 2, w);
        int y = y0 + 40;
        if (row.restoreStatus() != StateCode.OK) {
            y += PageDraw.band(g, x, y, w, row.restoreStatus().label(), PaperKit.Glyph.WARNING, ERROR, null) + 4;
        }
        return y;
    }

    /**
     * What Change Form left of a target (R775): the thing it is now, where, and why it cannot be restored now when it
     * cannot. It has no death record; Restore Truth is its one operation, on the right.
     */
    private int vesselTruth(GuiGraphics g, OwModel.RestorableRow row, int y0) {
        int x = layout.leftX();
        int w = layout.leftW() - PaperScroll.BAR_W - 3;
        head(g, row.type(), -1, false, null, row.name(),
                Component.translatable("overwrite.rotp_twoh.op.rotp_twoh.form"), x, y0 + 2, w);
        int y = y0 + 40;
        y += PageDraw.wrap(g, Component.translatable("gui.rotp_twoh.page.where", dimensionName(row.dimension()),
                row.position().getX(), row.position().getY(), row.position().getZ()), x, y, w, INK_SOFT,
                Integer.MAX_VALUE) + 4;
        if (row.status() != StateCode.OK) {
            y += PageDraw.band(g, x, y, w, row.status().label(), PaperKit.Glyph.WARNING, ERROR, null) + 4;
        }
        return y;
    }

    private int traceTruth(GuiGraphics g, MarkRow row, int y0) {
        int x = layout.leftX();
        int w = layout.leftW() - PaperScroll.BAR_W - 3;
        head(g, row.type(), -1, true, null, row.name(), Component.translatable("gui.rotp_twoh.page.trace.kind"), x,
                y0 + 2, w);
        int y = y0 + 40;
        Component where = Component.translatable("gui.rotp_twoh.page.trace.where");
        Component fades = Component.translatable("gui.rotp_twoh.page.trace.left");
        int vx = x + valueColumn(VALUE_X, where, fades);
        PageDraw.text(g, where, x, y, INK_SOFT);
        PageDraw.fitText(g, dimensionName(row.trace().dimension()), vx, y, Math.max(0, x + w - vx), INK);
        y += 11;
        long left = TraceRows.secondsLeft(row.trace(), gameTime());
        PageDraw.text(g, fades, x, y, INK_SOFT);
        PageDraw.text(g, TraceRows.clock(left), vx, y, left <= 10 ? ERROR : INK);
        return y + 15;
    }

    private int crosshairTruth(GuiGraphics g, CrosshairRow row, int y0) {
        int x = layout.leftX();
        int w = layout.leftW() - PaperScroll.BAR_W - 3;
        PageDraw.bold(g, row.name(), x, y0 + 4, w, row.present() ? INK : INK_FAINT);
        PageDraw.text(g, row.kind().label(), x, y0 + 16, INK_SOFT);
        int y = y0 + 32;
        if (row.pos() != null) {
            PageDraw.text(g, Component.translatable("gui.rotp_twoh.page.position", row.pos().getX(), row.pos().getY(),
                    row.pos().getZ()), x, y, INK);
            y += 12;
        }
        Component missed = missed(row);
        if (missed != null && (row.present() || !answers.tookAway(selKind, -1))) {
            y += PageDraw.wrap(g, missed, x, y, w, row.present() ? ERROR : INK, Integer.MAX_VALUE) + 2;
        }
        if (PageOps.hasFront(row)) {
            y = frontChoice(g, row, x, y, w);
        }
        y += 6;
        return writtenStates(g, TargetKind.CROSSHAIR, -1, x, y, w, "gui.rotp_twoh.page.written_on_it");
    }

    /** The target the right column works on: the block itself, or the space in front of it, for making from nothing. */
    private int frontChoice(GuiGraphics g, CrosshairRow row, int x, int y, int w) {
        int bx = x;
        Component[] labels = {row.kind().label(), Component.translatable("gui.rotp_twoh.page.crosshair.front")};
        TargetKind[] kinds = {TargetKind.CROSSHAIR, TargetKind.CROSSHAIR_FRONT};
        for (int i = 0; i < 2; i++) {
            int bw = PageDraw.width(labels[i]) + 14;
            boolean on = selKind == kinds[i];
            boolean over = hover(bx, y, bw, 16);
            PageDraw.filter(g, labels[i], bx, y, bw, 16, on, over);
            TargetKind kind = kinds[i];
            hit(bx, y, bw, 16, layout.top(), layout.bottom(), () -> {
                if (selKind != kind) {
                    select(kind, -1);
                    playSound(false);
                }
            });
            bx += bw + 2;
        }
        return y + 18;
    }

    // ---------------------------------------------------------------------------------------------- Self
    /** The user himself, with his Stand's own head beside its name; whatever is written on him is his own. */
    private void selfTruth(GuiGraphics g) {
        int x = layout.leftX();
        g.enableScissor(x - PageDraw.POINTER_ROOM, layout.top(), x + layout.leftW(), layout.bottom());
        int start = truthStart();
        int end = truth(g, page.selfName(), PLAYER, minecraft.player != null ? minecraft.player.getId() : -1,
                Component.translatable("gui.rotp_twoh.page.kind.self"), page.self(), -1, TargetKind.SELF, -1,
                "gui.rotp_twoh.page.written_on_you", start, StandIcons.TWOH);
        // his own Stand's row (main's R7): not a mark, reached from here; it takes the awakening and its restore
        Optional<StandRow> own = page.stands().stream().filter(StandOps::own).findFirst();
        if (own.isPresent()) {
            end = ownStandEntry(g, own.get(), x, end + 4, layout.leftW() - PaperScroll.BAR_W - 3);
        }
        truthEnd(g, start, end);
    }

    /** The door from the Self tab to his own Stand's row: its head, name and resolve; a click selects it. */
    private int ownStandEntry(GuiGraphics g, StandRow row, int x, int y, int w) {
        PageDraw.fold(g, x, y, w, Component.translatableWithFallback("gui.rotp_twoh.page.self.stand", "Your Stand"),
                -1, true);
        y += 12;
        PageDraw.rowBack(g, x - 2, y, w + 2, STAND_H, false, hover(x, y, w, STAND_H));
        StandIcons.draw(g, row.standId(), x + 2, y + 3, 16, row.out() ? 0xFFFFFFFF : RECALLED_TINT);
        int tx = x + 22;
        Component state = standState(row);
        PageDraw.textRight(g, state, x + w - 2, y + 2, row.out() ? INK_SOFT : INK_FAINT);
        PageDraw.name(g, row.standName(), tx, y + 2, x + w - 2 - PageDraw.width(state) - 4 - tx, false, INK);
        PageDraw.fitText(g, Component.translatableWithFallback("gui.rotp_twoh.page.stand.resolve_line",
                "Resolve %s / %s", row.resolveLevel(), row.maxResolveLevel()), tx, y + 12, x + w - tx, INK_SOFT);
        hit(x, y, w, STAND_H, layout.top(), layout.bottom(), () -> select(TargetKind.STAND, row.row()));
        return y + STAND_H;
    }

    // ---------------------------------------------------------------------------------------------- Held item
    /** The stack in the main or the off hand (frontend brief 5.1, 5.2). */
    private void heldTruth(GuiGraphics g) {
        int x = layout.leftX();
        int w = layout.leftW() - PaperScroll.BAR_W - 3;
        g.enableScissor(x - PageDraw.POINTER_ROOM, layout.top(), x + layout.leftW(), layout.bottom());
        int start = truthStart();
        int y = start;
        int bx = x;
        for (boolean off : new boolean[] {false, true}) {
            Component label = Component.translatable(off ? "gui.rotp_twoh.item_edit.where.off"
                    : "gui.rotp_twoh.item_edit.where.main");
            int bw = PageDraw.width(label) + 14;
            PageDraw.filter(g, label, bx, y, bw, 16, heldOff == off, hover(bx, y, bw, 16));
            hit(bx, y, bw, 16, layout.top(), layout.bottom(), () -> {
                if (heldOff != off) {
                    heldOff = off;
                    draft = null;
                    group = null;
                    closeLists();
                    playSound(false);
                }
            });
            bx += bw + 2;
        }
        y += 22;
        OwItems.Held held = OwItems.held(heldOff);
        truthEnd(g, start, held == null ? y : stackTruth(g, held, TargetKind.HELD, heldOff ? 1 : 0, x, y, w));
    }

    /** One stack: its facts, its grants, the editor's door. Returns where it ends. */
    private int stackTruth(GuiGraphics g, OwItems.Held held, TargetKind kind, int row, int x, int y0, int w) {
        int y = y0;
        g.pose().pushPose();
        g.pose().translate(x, y, 0);
        g.pose().scale(2F, 2F, 1F);
        g.renderItem(held.picture(), 0, 0);
        g.pose().popPose();
        PageDraw.bold(g, held.name(), x + 38, y + 6, w - 38, INK);
        PageDraw.fitText(g, Component.translatable("gui.rotp_twoh.page.held.line", held.count(),
                Component.translatable("gui.rotp_twoh.page.rarity." + held.rarity().toLowerCase(java.util.Locale.ROOT))),
                x + 38, y + 18, w - 38, INK_SOFT);
        y += 38;
        int vx = x + valueColumn(VALUE_X, stat("durability"), stat("scarcity"), stat("enchantments"));
        int valueW = Math.max(0, x + w - vx);
        if (held.maxDamage() > 0) {
            PageDraw.text(g, stat("durability"), x, y, INK_SOFT);
            int now = held.maxDamage() - held.damage();
            int barW = barWidth(x, vx, w);
            PageDraw.health(g, vx, y + 2, barW, now, held.maxDamage());
            PageDraw.text(g, now + "/" + held.maxDamage(), vx + barW + 4, y, INK_SOFT);
            y += 11;
        }
        if (held.scarcity() >= 0) {
            PageDraw.text(g, stat("scarcity"), x, y, INK_SOFT);
            PageDraw.fitText(g, Component.translatable("gui.rotp_twoh.form.scarcity", OwText.oneDecimal(held.scarcity()),
                    Component.translatable("gui.rotp_twoh.form.tier." + OwItems.tier(held.scarcity()))), vx, y, valueW, INK);
            y += 11;
        }
        PageDraw.text(g, stat("enchantments"), x, y, INK_SOFT);
        if (held.enchantments().isEmpty()) {
            PageDraw.text(g, Component.translatable("gui.rotp_twoh.page.none"), vx, y, INK);
            y += 11;
        }
        for (OwModel.EffectView e : held.enchantments()) {
            Component name = Component.translatableWithFallback("enchantment." + e.effect().getNamespace() + "."
                    + e.effect().getPath(), OwText.words(e.effect().toString())).append(" ")
                    .append(Component.translatableWithFallback("enchantment.level." + e.amplifier(),
                            Integer.toString(e.amplifier())));
            PageDraw.fitText(g, name, vx, y, valueW, INK);
            y += 10;
        }
        y += 4;
        OwItems.Props p = held.props();
        PageDraw.fold(g, x, y, w, Component.translatable("gui.rotp_twoh.page.held.props"), -1, true);
        y += 14;
        List<Component> lines = new ArrayList<>(ItemTooltipLines.grantLines(p, true));
        if (lines.isEmpty()) {
            PageDraw.text(g, Component.translatable("gui.rotp_twoh.page.none"), x + 11, y, INK_FAINT);
            y += 12;
        }
        for (Component line : lines) {
            y += PageDraw.wrap(g, line, x, y, w, INK, Integer.MAX_VALUE);
        }
        y += 4;
        Component open = Component.translatable("gui.rotp_twoh.item_edit.open");
        int ow = Math.min(w, PageDraw.buttonWidth(open, false));
        boolean any = !OwItems.rules().aura().isEmpty() || !OwItems.rules().meal().isEmpty() || p.damageable()
                || !p.neverUses().isEmpty();
        PageDraw.button(g, open, x, y, ow, 18, any, any && hover(x, y, ow, 18), null);
        if (any) {
            hit(x, y, ow, 18, layout.top(), layout.bottom(), () -> openEditor(kind, row));
        }
        return y + 22;
    }

    // ---------------------------------------------------------------------------------------------- operations
    /** The race group is on the right page now and takes the input. */
    private boolean raceOn() {
        return raceShown && !picking && !attrPicking
                && (tab == Tab.SELF || tab == Tab.TARGET && PageOps.takesRace(page, selKind, selRow));
    }

    /** The past is on the right page now and takes the input. */
    private boolean pastOn() {
        return pastGroup && !picking && !attrPicking && (tab == Tab.SELF || tab == Tab.TARGET)
                && PageOps.tellsPast(page, session.operations(), currentKind(), currentRow());
    }

    /** Whether the page shows the race group now, where a refusal of the race write is told (RaceFeedback). */
    public boolean showsRace() {
        return raceOn();
    }

    /** The batch's amount: the same for every ticked mark, so the corpse's limits only. */
    @Nullable
    private static OwModel.Magnitude batchRange(OpDef op) {
        return SliderRange.narrow(op.magnitude(), CorpseLimitText.values(op.id()), Double.NaN);
    }

    private void opsColumn(GuiGraphics g, TargetKind kind, int row) {
        raceShown = false;
        if (picking) {
            List<FormattedCharSequence> tip = picker.render(g, layout, mouseX, mouseY, minecraft.getTimer()
                    .getGameTimeDeltaPartialTick(false));
            if (tip != null) {
                tooltip = tip;
            }
            return;
        }
        if (attrList(g)) {
            return;
        }
        int x = layout.rightX();
        int w = layout.rightW();
        if (kind == TargetKind.NONE) {
            return;
        }
        if (PageOps.bits(page, kind, row) == 0 || !PageOps.exists(page, kind, row)) {
            WriteReceipts.Line told = answers.beside(kind, row, null);
            if ((told == null || PageDraw.receipt(g, told.result(), x, layout.top() + 4, w) == 0)
                    && !answers.tookAway(kind, row)) {
                PageDraw.wrap(g, PageOps.gone(kind), x, layout.top() + 4, w, INK_SOFT, layout.bottom());
            }
            return;
        }
        PageOps.Listing listing = opList.on(kind, row, draft == null ? -1 : draft.op().index());
        if (listing == null) {
            return;
        }
        if (draft != null) {
            draft.refresh();
        }
        List<Group> groups = new ArrayList<>();
        for (PageOps.Row each : listing.rows()) {
            if (!groups.contains(each.op().group()) && !PageOps.isPast(each.op())) {
                groups.add(each.op().group());
            }
        }
        groups.sort(null);
        // ADDENDUM-57: the race group after the server's groups, for a marked creature or the reader himself
        boolean raceOffered = PageOps.takesRace(page, kind, row);
        boolean pastOffered = PageOps.tellsPast(page, session.operations(), kind, row);
        boolean pastShown = pastOffered && pastGroup;
        int y = layout.top();
        OpDef open = draft != null && draft.op().group() == group
                && listing.rows().stream().anyMatch(each -> each.op() == draft.op()) ? draft.op() : null;
        // the past says on its lines what came of a write
        WriteReceipts.Line told = pastShown ? null : answers.beside(kind, row, open);
        if (told != null) {
            y += PageDraw.receipt(g, told.result(), x, y, w);
        }
        if (groups.isEmpty() && listing.nothing() != null) {
            y += PageDraw.wrap(g, listing.nothing().label(), x, y + 4, w, INK_SOFT, layout.bottom()) + 8;
        }
        if (groups.isEmpty() && !raceOffered) {
            return;
        }
        raceShown = raceOffered && !pastShown && (raceGroup || groups.isEmpty());
        if (!raceShown && !pastShown && (group == null || !groups.contains(group))) {
            group = groups.get(0);
        }
        // eleven icons do not fit one row of a narrow page: closer together first, then a second row
        int icons = groups.size() + (raceOffered ? 1 : 0) + (pastOffered ? 1 : 0);
        int pitch = icons * 20 <= w + 2 ? 20 : 18;
        int perRow = Math.max(1, (w + 2) / pitch);
        int rows = (icons + perRow - 1) / perRow;
        for (int i = 0; i < groups.size(); i++) {
            Group each = groups.get(i);
            int gx = x + (i % perRow) * pitch;
            int gy = y + (i / perRow) * 20;
            boolean on = !raceShown && !pastShown && each == group;
            boolean over = hover(gx, gy, 18, 18);
            PageDraw.iconFilter(g, each.sprite(), 9, gx, gy, 18, on, over);
            if (over) {
                tip(each.label());
            }
            hit(gx, gy, 18, 18, () -> {
                group = each;
                raceGroup = false;
                pastGroup = false;
                draft = null;
                opsScroll.home();
                pinning = false;
                playSound(false);
            });
        }
        if (raceOffered) {
            int i = groups.size();
            int gx = x + (i % perRow) * pitch;
            int gy = y + (i / perRow) * 20;
            boolean over = hover(gx, gy, 18, 18);
            PageDraw.iconFilter(g, RACE_GROUP, 9, gx, gy, 18, raceShown, over);
            if (over) {
                tip(Component.translatable("overwrite.rotp_twoh.group.race"));
            }
            hit(gx, gy, 18, 18, () -> {
                raceGroup = true;
                pastGroup = false;
                draft = null;
                pinning = false;
                playSound(false);
            });
        }
        if (pastOffered) {
            int gx = x + ((icons - 1) % perRow) * pitch;
            int gy = y + ((icons - 1) / perRow) * 20;
            boolean over = hover(gx, gy, 18, 18);
            PageDraw.iconFilter(g, PAST_GROUP, 9, gx, gy, 18, pastShown, over);
            if (over) {
                tip(PastSentences.title());
            }
            hit(gx, gy, 18, 18, () -> {
                pastGroup = true;
                raceGroup = false;
                draft = null;
                pinning = false;
                playSound(false);
            });
        }
        y += rows * 20;
        if (pastShown) {
            past.render(g, x, y, w, layout.bottom(), mouseX, mouseY, partialTick);
            return;
        }
        // the group's name on its own line under the icons: beside nine icons it was cut to one character
        PageDraw.fitText(g, raceShown ? Component.translatable("overwrite.rotp_twoh.group.race") : group.label(),
                x, y + 1, w, INK);
        y += 11;
        if (raceShown) {
            List<FormattedCharSequence> raceTip = race.render(g, x, y, w, layout.bottom(), mouseX, mouseY);
            if (raceTip != null) {
                tooltip = raceTip;
            }
            return;
        }
        List<OpDef> offeredOps = new ArrayList<>();
        for (PageOps.Row each : listing.rows()) {
            if (each.op().group() == group && !PageOps.isPast(each.op())) {
                offeredOps.add(each.op());
            }
        }
        // ours first, those of our own providers last among them, then each other mod's under its name (R775 overwrite host)
        offeredOps.sort(Comparator.comparing(OpDef::external));
        List<ExternalPageRules.Entry<OpDef>> ops = ExternalPageRules.byOwner(offeredOps,
                op -> op.external() && !"rotp_twoh".equals(op.id().getNamespace()) ? op.id().getNamespace() : null,
                this::modName);
        PageDraft shown = draft != null && offeredOps.contains(draft.op()) ? draft : null;
        int detailTop = shown == null ? layout.bottom() + PageLayout.DETAIL_GAP
                : PageLayout.detailTop(y, layout.bottom(), detailHeight(shown, w), OP_H);
        if (detailTop > y) {
            opsList(g, ops, shown == null ? null : shown.op(), kind, row, x, y, w, detailTop - PageLayout.DETAIL_GAP);
        }
        if (shown != null) {
            g.fill(x, detailTop - 2, x + w, detailTop - 1, LINE_SOFT);
            detail(g, shown, x, detailTop + 2, w);
        }
    }

    private void opsList(GuiGraphics g, List<ExternalPageRules.Entry<OpDef>> ops, @Nullable OpDef selected,
            TargetKind kind, int row, int x, int listTop, int w, int listBottom) {
        // 8 px between the prices and the bar, so a price never touches the track
        int rowW = w - PaperScroll.BAR_W - 8;
        int[] heights = new int[ops.size()];
        int total = 0;
        int chosenTop = -1;
        int chosenH = 0;
        for (int i = 0; i < ops.size(); i++) {
            OpDef op = ops.get(i).op();
            heights[i] = op == null ? OWNER_H : opRowHeight(op, kind, row, rowW);
            if (op != null && op == selected) {
                chosenTop = total;
                chosenH = heights[i];
            }
            total += heights[i];
        }
        // the chosen row whole in view, also when its detail grows and the list's room shrinks under it
        opsScroll.layout(listTop, listBottom - listTop, total);
        opsScroll.keepInView(selected != null ? selected.index() : null, chosenTop, chosenH);
        if (!opsScroll.dragging()) {
            // the top row is never cut in half: the offset rests on a row's top
            opsScroll.setOffset(PaperScroll.rowTop(heights, opsScroll.offset(), opsScroll.maxOffset()));
        }
        g.enableScissor(x - PageDraw.POINTER_ROOM, listTop, x + w, listBottom);
        int at = listTop - opsScroll.offset();
        for (int i = 0; i < ops.size(); i++) {
            ExternalPageRules.Entry<OpDef> entry = ops.get(i);
            OpDef op = entry.op();
            int h = heights[i];
            if (at + h > listTop && at < listBottom) {
                if (op == null) {
                    ownerRow(g, entry.owner(), x, at, rowW, listTop, listBottom);
                }
                else {
                    if (at >= listTop - 1) {
                        shownOps.add(op);
                    }
                    opRow(g, op, kind, row, x, at, rowW, h, op == selected, listTop, listBottom);
                }
            }
            at += h;
        }
        g.disableScissor();
        list(g, opsScroll, x - 2, listTop, x + w - PaperScroll.BAR_W, listBottom, total, OP_H);
    }

    /** The header of one mod's operations: its first Stand's head, its name, a dotted rule to the end. */
    private void ownerRow(GuiGraphics g, @Nullable String owner, int x, int y, int w, int top, int bottom) {
        if (owner == null) {
            return;
        }
        int tx = x;
        if (StandIcons.draw(g, StandIcons.firstOf(owner), x, y + 2, 10)) {
            tx += 13;
        }
        Component name = Component.literal(modName(owner));
        PageDraw.fitText(g, name, tx, y + 3, x + w - tx, INK_SOFT);
        int end = tx + Math.min(PageDraw.width(name), x + w - tx) + 4;
        if (end < x + w) {
            PageDraw.dotted(g, end, x + w, y + 7, LINE_SOFT);
        }
        if (y + OWNER_H > top && y < bottom) {
            hover.named(g, x, y, w, OWNER_H - 1, name, PageDraw.width(name) > x + w - tx);
        }
    }

    /** What a row says under its name (a lock, a refusal, else what it does), its left edge offset, room and colour. */
    private record OpSecond(Component text, int dx, int room, int colour) {}

    /** Whether the open detail is this operation's. */
    private boolean drafted(OpDef op) {
        return draft != null && draft.op() == op;
    }

    /** Why this operation is shut on the target; null when it can be written. */
    @Nullable
    private OpList.Shut shut(OpDef op, TargetKind kind, int row) {
        return opList.shut(op, kind, row, drafted(op) && draft.area());
    }

    @Nullable
    private OpSecond opSecond(OpDef op, TargetKind kind, int row, int w) {
        OpList.Shut shut = shut(op, kind, row);
        if (shut != null && shut.lock()) {
            return new OpSecond(shut.reason(), 31, w - 31, INK_SOFT);
        }
        if (shut != null && !(drafted(op) && stands())) {
            return new OpSecond(shut.reason(), 20, w - 20, ERROR);
        }
        Component desc = op.desc();
        return desc.getString().isBlank() ? null : new OpSecond(desc, 20, w - 20 - 12, INK_SOFT);
    }

    /** One line under the name, or two when it does not fit in one: never an ellipsis. */
    private int opRowHeight(OpDef op, TargetKind kind, int row, int w) {
        OpSecond second = opSecond(op, kind, row, w);
        return second != null && PageDraw.wrapHeight(second.text(), second.room()) > 10 ? OP_H2 : OP_H;
    }

    private void opRow(GuiGraphics g, OpDef op, TargetKind kind, int row, int x, int y, int w, int h, boolean selected,
            int top, int bottom) {
        // a built-in operation's at its first amount; none while a provider's mode needs a field first
        OwPricing.Query shownQuery = opList.row(op, kind, row).query();
        OpList.Shut shut = shut(op, kind, row);
        boolean usable = shut == null;
        PageDraw.rowBack(g, x - 2, y, w + 2, h - 1, selected, hover(x, y, w, h - 1));
        g.blitSprite(op.icon(), x, y + 2, 16, 16);
        OpSecond under = opSecond(op, kind, row, w);
        boolean second = under != null;
        int ny = second ? y + 1 : y + 6;
        PageDraw.name(g, op.name(), x + 20, ny, w - 20 - 40, selected && usable, usable ? INK : INK_FAINT);
        if (shut != null && shut.lock()) {
            PaperKit.glyph(g, PaperKit.Glyph.LOCK, x + 20, y + 11, INK_SOFT);
        }
        underLines(g, under, x, y, h);
        if (usable) {
            // seven wide, clear of the frame of a chosen row, whose right side is at x + w - 1
            int kx = x + w - 9;
            int ky = second ? y + 12 : y + 7;
            if (shownQuery != null) {
                long price = OwPricing.price(shownQuery);
                Component shown = Component.literal(OwText.price(price));
                int px = second ? x + w : kx - 3;
                PageDraw.textRight(g, shown, px, ny, price > page.souls() ? ERROR : INK);
            }
            g.blitSprite(op.kind().sprite(), kx, ky, 7, 7);
            if (hover(kx - 2, ky - 2, 9, 9) && showKindTip(op, kind, row, shownQuery)) {
                tip(op.kind().label());
            }
        }
        if (y + h > top && y < bottom) {
            hover.named(g, x, y, w - 10, h - 1, op.name(), PageDraw.width(op.name()) > w - 20 - 40);
        }
        hit(x, y, w - 10, h - 1, top, bottom, () -> selectOp(op));
    }

    private boolean showKindTip(OpDef op, TargetKind kind, int row, @Nullable OwPricing.Query shown) {
        if (op.kind() != OwCodes.Kind.STATE) return true;
        if (drafted(op)) return op.external() ? external.showsKind(op) : !draft.ends();
        return !PageDraft.ends(session, op, kind, row, shown);
    }

    /** The line under the name, wrapped into the row's room (one or two lines); a third would be audited as cut. */
    private static void underLines(GuiGraphics g, @Nullable OpSecond under, int x, int y, int h) {
        if (under == null) {
            return;
        }
        if (PageDraw.wrapHeight(under.text(), under.room()) > h - 12) {
            FitAudit.cut(under.text(), PageDraw.width(under.text()), under.room() * ((h - 12) / 10));
        }
        PageDraw.wrap(g, under.text(), x + under.dx(), y + 11, under.room(), under.colour(), y + h);
    }

    private void selectOp(OpDef op) {
        TargetKind kind = currentKind();
        int row = currentRow();
        draft = new PageDraft(session, opList, wrote, op, kind, row);
        opsScroll.showChosenAgain();
        pinning = false;
        if (op.external()) {
            external.select(op, kind, row, opList.row(op, kind, row).query());
        }
        playSound(false);
    }

    /**
     * The detail's height: the name (13), the price line (12), room for a two-line reason band (26) and the buttons
     * (4 + 18); the target (11), the amount slider (22), the option row (20), the shapes and the slot picker when there.
     */
    private int detailHeight(PageDraft draft, int w) {
        OpDef op = draft.op();
        TargetKind kind = draft.kind();
        if (op.external()) {
            return external.height(op, kind, draft.row(), w);
        }
        int h = 13 + 12 + 26 + 4 + 18;
        if (PageOps.namesTarget(kind)) {
            h += 11;
        }
        if (op.magnitude() != null) {
            h += 22;
        }
        if (!draft.options().isEmpty()) {
            h += 20;
        }
        if (AttrUi.family(op)) {
            h += attrHeight(op);
        }
        if (EnchantmentChoice.is(op)) {
            h += CHOICE_H;
        }
        if (IndividualTime.is(op) && session.timeOf(kind, draft.row()) != null) {
            h += 11;
        }
        if (BlockShapes.offered(op, TargetKind.CROSSHAIR)) {
            h += ChipRows.height(shapePlaces(op, 0, w)) + (BlockShapes.erases(op) ? 15 : 4);
        }
        h += PositionPicker.height(op, kind, draft.row(), page, w);
        // a process runs until stopped or for the seconds he sets (GO P4), and some states last as long as he sets
        if (op.timed()) {
            h += HoldField.HEIGHT;
        }
        if (!switches(draft).isEmpty()) {
            h += SHAPE_H + 4;
        }
        if (pinning) {
            h += SlotPicker.HEIGHT;
        }
        return h;
    }

    /** What he can turn over in the detail; where the change is chosen in a window of its own, that has it. */
    private static List<Switch> switches(PageDraft draft) {
        return draft.opens() ? List.of() : draft.switches();
    }

    private void detail(GuiGraphics g, PageDraft draft, int x, int top, int w) {
        OpDef op = draft.op();
        TargetKind kind = draft.kind();
        int row = draft.row();
        if (op.external()) {
            external.render(g, op, kind, row, x, top, w, layout.bottom(), mouseX, mouseY, partialTick);
            return;
        }
        int y = top;
        boolean ends = draft.ends();
        FormattedCharSequence shownTitle = PageDraw.fit(op.name().copy().withStyle(ChatFormatting.BOLD),
                KindLine.nameRoom(op.kind(), ends, w));
        var heading = PageLayout.detailTitle(PageDraw.font().width(shownTitle));
        PageDraw.text(g, shownTitle, x, y, INK);
        if (KindLine.shown(op.kind(), ends)) {
            PageDraw.kind(g, op.kind(), x + heading.iconOffset(), y, null, heading.labelGap());
        }
        y += 13;
        if (AttrUi.family(op)) {
            y = attrHead(g, draft, x, y, w);
        }
        if (EnchantmentChoice.is(op)) {
            EnchantmentChoice.Entry named = draft.enchantment();
            choiceButton(g, named != null ? named.name() : Component.translatable("gui.rotp_twoh.enchant.open"), null,
                    x, y, w, AttributePicker.Choices.ENCHANTMENTS);
            y += CHOICE_H;
        }
        AmountScale scale = draft.scale();
        if (scale != null) {
            if (AttrUi.toggle(op)) {
                toggleSwitch(g, draft, x, y, w);
            }
            else {
                int sx = x;
                if (scale.time() != null && PageDraft.who(page, kind, row) != IndividualTime.Who.SELF) {
                    sx += stillChip(g, draft, scale.time(), x, y + 1) + 3;
                }
                else {
                    Component unit = Component.translatable("overwrite.rotp_twoh.unit." + scale.range().unit());
                    PageDraw.text(g, unit, x, y + 5, INK_SOFT);
                    sx += Math.max(28, PageDraw.width(unit) + 6);
                }
                slider(g, scale, draft.amount(), draft.word(draft.amount()), sx, y, x + w - sx, false);
            }
            y += 22;
        }
        if (IndividualTime.is(op)) {
            y = timeNow(g, draft, x, y, w);
        }
        if (!draft.options().isEmpty()) {
            optionCycler(g, draft, x, y, w);
            y += 20;
        }
        if (BlockShapes.offered(op, kind)) {
            y += shapeChips(g, draft, x, y, w) + 4;
        }
        int destination = PositionPicker.height(op, kind, row, page, w);
        if (destination > 0) {
            positions.draw(g, positionsUi, op, kind, row, page, x, y, w, mouseX, mouseY, partialTick);
            y += destination;
        }
        if (op.timed()) {
            HoldKey key = PageOps.holdKey(op);
            int boxX = x + Math.max(28, PageDraw.width(Component.translatable(HoldField.LABEL)) + 6);
            y += hold.draw(g, key, op.kind() == OwCodes.Kind.STATE, draft.longestSeconds(), hold.seconds(key),
                    seconds -> hold.send(page.nonce(), key, seconds), x, boxX, y, w, mouseX, mouseY, partialTick);
        }
        if (!switches(draft).isEmpty()) {
            switchChips(g, draft, x, y);
            y += SHAPE_H + 4;
        }
        // in a window too small for all of it the target goes unnamed
        boolean tight = top - 2 + detailHeight(draft, w) > layout.bottom();
        Component targetName = PageOps.namesTarget(kind) ? PageOps.name(page, kind, row) : null;
        if (targetName != null && !tight) {
            PageDraw.fitText(g, Component.translatable("gui.rotp_twoh.page.target_line", targetName), x, y, w, INK);
            y += 11;
        }
        PageDraft.Taken taken = draft.taken();
        if (taken != null) {
            // whom an area takes; every name on hover
            PageDraw.fitText(g, taken.line(), x, y, w, INK);
            hover.zone(g, x, y, w, 11, taken.names());
            y += 11;
        }
        LineOffer offer = draft.offer();
        long price = draft.price();
        int by = layout.bottom() - 18;
        int floor = by - (pinning ? SlotPicker.HEIGHT : 0);
        PageDraw.Note note = note(draft, offer);
        int noteH = note == null ? 0 : note.height(w);
        // where there is no room for both, why it cannot be written stands in the place of the price
        boolean both = !tight || y + 12 + noteH <= floor;
        if (both) {
            boolean short_ = price > page.souls();
            Component priceLine = short_ ? Component.translatable("gui.rotp_twoh.page.price_short", OwText.price(price),
                    OwText.souls(price - page.souls())) : Component.translatable("gui.rotp_twoh.page.price",
                            OwText.price(price), OwText.souls(page.souls()));
            PageDraw.fitText(g, priceLine, x, y, w, short_ ? ERROR : INK);
            y += 12;
        }
        if (note != null && (both || y + noteH <= floor)) {
            note.draw(g, x, y, w);
        }
        if (pinning) {
            slotPicker(g, draft, x, floor, w);
        }
        if (draft.opens()) {
            Component open = Component.translatable(PageOps.isForm(op) ? "gui.rotp_twoh.form.open"
                    : "gui.rotp_twoh.item_edit.open");
            boolean can = opensNow(offer);
            int ow = Math.min(w, PageDraw.buttonWidth(open, false));
            PageDraw.button(g, open, x, by, ow, 18, can, can && hover(x, by, ow, 18), null);
            if (can) {
                hit(x, by, ow, 18, () -> openChoice(draft));
            }
            return;
        }
        Component inscribe = Component.translatable("gui.rotp_twoh.page.inscribe");
        Component pin = Component.translatable("gui.rotp_twoh.page.pin");
        boolean canInscribe = offer.ready() && draft.takes();
        int bx = x;
        int bw = Math.max(44, PageDraw.buttonWidth(inscribe, false));
        PageDraw.button(g, inscribe, bx, by, bw, 18, canInscribe, canInscribe && hover(bx, by, bw, 18), null);
        if (canInscribe) {
            hit(bx, by, bw, 18, () -> inscribe(draft));
        }
        hover.zone(g, bx, by, bw, 18, draft.busy());
        bx += bw + 3;
        bw = Math.min(x + w - bx, PageDraw.buttonWidth(pin, true));
        boolean canPin = draft.pinnable();
        PageDraw.button(g, pin, bx, by, bw, 18, canPin, canPin && hover(bx, by, bw, 18), PageDraw.PIN);
        if (canPin) {
            hit(bx, by, bw, 18, () -> pinning = !pinning);
        }
    }

    /**
     * What the detail says under the price: the answer to his press, else why what is chosen cannot be written now, else
     * what goes with it. Once it is written there is nothing to say of it.
     */
    @Nullable
    private PageDraw.Note note(PageDraft draft, LineOffer offer) {
        WriteReceipts.Line told = answers.to(draft.kind(), draft.row(), draft.op());
        PageDraw.Note answer = told == null ? null : PageDraw.Note.of(told.result());
        if (answer != null) {
            return answer;
        }
        Component notPinned = slots.refusal();
        if (notPinned != null) {
            return PageDraw.Note.answer(notPinned, false);
        }
        if (draft.stands()) {
            return null;
        }
        // the souls he lacks stand in the price line
        Component why = offer.state() == LineOffer.State.SHORT ? null
                : offer.reason() != null ? offer.reason() : draft.waits();
        if (why != null) {
            return PageDraw.Note.locked(why);
        }
        return offer.details().isEmpty() ? null
                : new PageDraw.Note(offer.details().getFirst(), PaperKit.Glyph.WARNING, INK_SOFT);
    }

    /** Whether the window where the change itself is chosen can be opened. */
    private static boolean opensNow(LineOffer offer) {
        return offer.state() == LineOffer.State.UNCHOSEN && offer.reason() == null;
    }

    private void openChoice(PageDraft draft) {
        if (PageOps.isForm(draft.op())) {
            openPicker(new FormDraft(session, draft));
        }
        else {
            openEditor(draft.kind(), draft.row());
        }
    }

    private void openPicker(FormDraft form) {
        stopTyping();
        picking = true;
        picker.open(form);
        playSound(true);
    }

    /** A list opens over the detail: its boxes let go of the keyboard, or the next Enter or Escape would be theirs. */
    private void stopTyping() {
        hold.stopTyping();
        positions.stopTyping();
        external.stopTyping();
        setFocused(null);
    }

    private void closeLists() {
        if (picking || attrPicking) {
            listClosedAt = Util.getMillis();
        }
        picking = false;
        picker.hideFields();
        attrPicking = false;
        attrPicker.hideFields();
    }

    // ---------------------------------------------------------------------------------------------- individual time
    /**
     * "Still" before the slider: chosen at once; locked, with what lifts it, while this target may not be stilled.
     * Returns its width.
     */
    private int stillChip(GuiGraphics g, PageDraft draft, IndividualTime.Range time, int x, int y) {
        Component label = IndividualTime.rate(0);
        boolean locked = !time.freeze();
        int cw = PageDraw.chipWidth(label, locked);
        PageDraw.filter(g, label, x, y, cw, 14, draft.amount() <= 0, hover(x, y, cw, 14), locked);
        hover.zone(g, x, y, cw, 14, draft.stillLock());
        if (!locked) {
            hit(x, y, cw, 14, () -> {
                draft.amount(0);
                playSound(false);
            });
        }
        return cw;
    }

    /** The time this target has now, with what is left of it; nothing for the time of everything around it. */
    private int timeNow(GuiGraphics g, PageDraft draft, int x, int y, int w) {
        IndividualTimeStates.State now = session.timeOf(draft.kind(), draft.row());
        if (now == null) {
            return y;
        }
        int left = IndividualTime.secondsLeft(now.expiresAt(), gameTime());
        Component line = left >= 0 ? Component.translatable("gui.rotp_twoh.individual_time.remaining",
                IndividualTime.rate(now.rate()), left) : Component.translatable(
                        "gui.rotp_twoh.individual_time.current", IndividualTime.rate(now.rate()));
        PageDraw.fitText(g, line, x, y, w, INK);
        return y + 11;
    }

    // ---------------------------------------------------------------------------------------------- attributes
    private void openAttrPicker(AttributePicker.Choices choices) {
        stopTyping();
        attrPicking = true;
        attrPicker.open(choices);
        playSound(true);
    }

    private void openPlaces(List<AttributePicker.Place> places) {
        stopTyping();
        attrPicking = true;
        attrPicker.open(places);
        playSound(true);
    }

    /** The open attribute, slot, enchantment or place list in the right column; false while none is open. */
    private boolean attrList(GuiGraphics g) {
        if (!attrPicking) {
            return false;
        }
        attrPicker.render(g, layout, mouseX, mouseY, minecraft.getTimer().getGameTimeDeltaPartialTick(false));
        return true;
    }

    /** The button that names what is chosen from a list and opens it, and the gap below. */
    private static final int CHOICE_H = 20;

    private void choiceButton(GuiGraphics g, Component name, @Nullable String slot, int x, int y, int w,
            AttributePicker.Choices choices) {
        int nx = x + (slot != null ? 21 : 5);
        PageDraw.choiceButton(g, name, nx, x, y, w, true, hover(x, y, w, 18));
        if (slot != null) {
            AttrText.slotIcon(g, slot, x + 2, y + 1);
        }
        hover.named(g, x, y, w, 18, name, PageDraw.width(name) > PageDraw.choiceRoom(nx, x, w));
        hit(x, y, w, 18, () -> openAttrPicker(choices));
    }

    /** The editor's rows: the choice when there is one, the two ways (16) for a number, and the target's line (11). */
    private static int attrHeight(OpDef op) {
        if (AttrUi.attribute(op)) {
            return (AttrUi.fixed(op) ? 0 : CHOICE_H) + (AttrUi.toggle(op) ? 0 : 16) + 11;
        }
        return AttrUi.slots(op) ? CHOICE_H + 11 : 11;
    }

    private int attrHead(GuiGraphics g, PageDraft draft, int x, int y, int w) {
        OpDef op = draft.op();
        AttrCatalogue.View cat = draft.catalogue();
        ResourceLocation attr = draft.attribute();
        boolean slots = AttrUi.slots(op);
        if (AttrUi.attribute(op) && !AttrUi.fixed(op) || slots) {
            String slot = slots ? AttrUi.slotAt(cat, draft.option()) : null;
            Component name = slots ? slot != null ? AttrText.slotName(slot)
                    : Component.translatable(cat == null ? "gui.rotp_twoh.attr.wait" : "gui.rotp_twoh.slots.no_curios")
                    : attr != null ? AttrText.name(attr) : Component.literal("?");
            choiceButton(g, name, slot, x, y, w, slots ? AttributePicker.Choices.SLOTS : AttributePicker.Choices.ATTRIBUTES);
            y += CHOICE_H;
        }
        if (AttrUi.attribute(op) && !AttrUi.toggle(op)) {
            ways(g, draft, x, y);
            y += 16;
        }
        // its value and what may be written, its slot count before and after, its growth stage
        Component now = draft.now();
        if (now != null) {
            PageDraw.fitText(g, now, x, y, w, INK_SOFT);
        }
        return y + 11;
    }

    /** The value way and the percent way of a number attribute, as two choices; the attribute stays. */
    private void ways(GuiGraphics g, PageDraft draft, int x, int y) {
        int cx = x;
        for (boolean percent : new boolean[] {false, true}) {
            String key = percent ? "gui.rotp_twoh.attr.way.percent" : "gui.rotp_twoh.attr.way.value";
            Component label = Component.translatable(key);
            int cw = PageDraw.chipWidth(label, false);
            boolean on = AttrUi.percent(draft.op()) == percent;
            PageDraw.filter(g, label, cx, y, cw, 14, on, hover(cx, y, cw, 14));
            if (!on && AttrUi.otherWay(OwState.defs().ops(), draft.op()) != null) {
                hit(cx, y, cw, 14, () -> {
                    draft.takeOtherWay();
                    playSound(false);
                });
            }
            cx += cw + 2;
        }
    }

    /** An on/off attribute's switch: the state it is written to, in NeoForge's words. */
    private void toggleSwitch(GuiGraphics g, PageDraft draft, int x, int y, int w) {
        ResourceLocation attr = draft.attribute();
        boolean on = draft.amount() > 0.5;
        Component state = attr != null ? AttrText.value(attr, on ? 1 : 0) : Component.literal(on ? "1" : "0");
        int hw = 32 + PageDraw.width(state);
        boolean over = hover(x, y + 1, hw, 14);
        PageDraw.notch(g, x, y + 1, 26, 14, over ? INK : INK_SOFT);
        int kx = on ? x + 14 : x + 2;
        g.fill(kx, y + 3, kx + 10, y + 13, on ? INK : INK_FAINT);
        PageDraw.fitText(g, state, x + 32, y + 5, w - 32, INK);
        hit(x, y + 1, hw, 14, () -> {
            draft.amount(on ? 0 : 1);
            playSound(false);
        });
    }

    private void openEditor(TargetKind kind, int row) {
        OwItems.Held held = PageOps.stack(page, kind, row);
        if (held == null) {
            return;
        }
        handingOver = true;
        minecraft.setScreen(new ItemEditorScreen(this, head(), page.nonce(), new PageOps.Target(kind, row), held));
        playSound(true);
    }

    private void inscribe(PageDraft draft) {
        if (draft.write()) {
            playSound(false);
        }
    }

    private static int[][] shapePlaces(OpDef op, int x, int w) {
        Limits limits = CorpseLimitText.limits(op.id());
        return ChipRows.place(op.shapes().stream().mapToInt(name -> PageDraw.chipWidth(BlockShapes.label(name),
                BlockShapes.lock(name, limits) != null)).toArray(), x, w, 0, SHAPE_H);
    }

    /**
     * A block property's shapes as chips (the single block, the connected blocks of its kind, the three cubes); one past
     * the Saint's Corpse's limits is drawn locked and says what lifts it. Each shape is priced by the server on its own
     * (the detail's quote names the chosen one). Returns their height.
     */
    private int shapeChips(GuiGraphics g, PageDraft draft, int x, int y, int w) {
        OpDef op = draft.op();
        int[][] at = shapePlaces(op, x, w);
        int chosen = draft.shape();
        for (int i = 0; i < op.shapes().size(); i++) {
            String name = op.shapes().get(i);
            Component locked = BlockShapes.lock(name, CorpseLimitText.limits(op.id()));
            int cx = at[i][0];
            int cy = y + at[i][1];
            int cw = at[i][2];
            PageDraw.filter(g, BlockShapes.label(name), cx, cy, cw, SHAPE_H, i == chosen, hover(cx, cy, cw, SHAPE_H),
                    locked != null);
            hover.zone(g, cx, cy, cw, SHAPE_H, locked);
            int index = i;
            hit(cx, cy, cw, SHAPE_H, () -> {
                draft.shape(index);
                playSound(false);
            });
        }
        return ChipRows.height(at);
    }

    /** What can be turned over, side by side as in the window of a change of form. */
    private void switchChips(GuiGraphics g, PageDraft draft, int x, int y) {
        for (Switch each : switches(draft)) {
            int cw = PageDraw.chipWidth(each.name(), false);
            PageDraw.filter(g, each.name(), x, y, cw, SHAPE_H, each.on(), hover(x, y, cw, SHAPE_H));
            hit(x, y, cw, SHAPE_H, () -> {
                draft.turn(each.id());
                playSound(false);
            });
            x += cw + 2;
        }
    }

    private void slotPicker(GuiGraphics g, PageDraft draft, int x, int y, int w) {
        SlotPicker.draw(g, page.presets(), x, y, w, mouseX, mouseY);
        for (int i = 0; i < SlotPicker.SLOTS; i++) {
            int[] at = SlotPicker.slot(i, x, y, w);
            int slot = i;
            hit(at[0], at[1], at[2], at[3], () -> {
                draft.pin(slot);
                slots.pinned(draft.op().index());
                pinning = false;
                playSound(false);
            });
        }
    }

    /** The core's slider for a stepped amount: a click or a drag sets it; the value shows in its middle. */
    private void slider(GuiGraphics g, AmountScale scale, double value, Component word, int x0, int y, int w0,
            boolean batch) {
        sliders.add(new SliderArea(x0, y, w0, 16, batch));
        int x = x0;
        int w = w0;
        if (w0 >= 3 * 16 + 24) {
            // one step at each end, as the option row's arrows
            PageDraw.button(g, Component.literal("<"), x0, y, 16, 16, true, hover(x0, y, 16, 16), null);
            hit(x0, y, 16, 16, () -> nudge(batch, -1));
            int rx = x0 + w0 - 16;
            PageDraw.button(g, Component.literal(">"), rx, y, 16, 16, true, hover(rx, y, 16, 16), null);
            hit(rx, y, 16, 16, () -> nudge(batch, 1));
            x = x0 + 18;
            w = w0 - 36;
        }
        boolean hot = hover(x, y, w, 16) || sliderDrag && sliderBatch == batch;
        PageDraw.slider(g, x, y, w, 16, scale.fraction(value), word.getString(), hot);
        // the time-flow page's stops as marks along the frame's top, above the value; x1 longer, in the middle
        for (double mark : scale.marks()) {
            int mx = x + 2 + (int) (scale.fraction(mark) * (w - 4));
            boolean one = mark == 1;
            g.fill(mx, y + 1, mx + 1, y + (one ? 4 : 3), one ? INK_SOFT : LINE);
        }
        int bodyX = x;
        int bodyW = w;
        hit(x, y, w, 16, () -> {
            if (batch) {
                forgetBatch();
            }
            sliderX = bodyX;
            sliderW = bodyW;
            sliderBatch = batch;
            sliderDrag = true;
            slideTo(mouseX);
        });
    }

    /** The batch's way of its amount; null without one. */
    @Nullable
    private AmountScale batchScale() {
        return OwState.defs().op(batchOp).map(TruthPageScreen::batchRange).map(AmountScale::of).orElse(null);
    }

    /** The buttons and the wheel: one step (ten with Shift), held to the slider's range. */
    private void nudge(boolean batch, int steps) {
        if (batch) {
            AmountScale scale = batchScale();
            batchMagnitude = scale == null ? batchMagnitude : scale.nudge(batchMagnitude, steps);
            forgetBatch();
        }
        else if (draft != null) {
            draft.nudge(steps);
            touched();
        }
        playSound(false);
    }

    private void slideTo(double mx) {
        double fraction = Mth.clamp((mx - sliderX - 1) / Math.max(1, sliderW - 4), 0, 1);
        if (sliderBatch) {
            AmountScale scale = batchScale();
            batchMagnitude = scale == null ? batchMagnitude : scale.at(fraction);
        }
        else if (draft != null) {
            draft.slide(fraction);
        }
    }

    private void optionCycler(GuiGraphics g, PageDraft draft, int x, int y, int w) {
        PageDraw.button(g, Component.literal("<"), x, y, 16, 16, true, hover(x, y, 16, 16), null);
        hit(x, y, 16, 16, () -> {
            draft.turn(-1);
            playSound(false);
        });
        PageDraw.fitText(g, draft.options().get(draft.option()).name(), x + 20, y + 4, w - 40, INK);
        PageDraw.button(g, Component.literal(">"), x + w - 16, y, 16, 16, true, hover(x + w - 16, y, 16, 16), null);
        hit(x + w - 16, y, 16, 16, () -> {
            draft.turn(1);
            playSound(false);
        });
    }

    // ---------------------------------------------------------------------------------------------- My Overwrites
    private void ledgerColumn(GuiGraphics g) {
        int x = layout.leftX();
        int w = layout.leftW();
        Defs defs = OwState.defs();
        if (ledgerRows == null || !ledgerRows.isFor(page.ledger(), defs, ledgerSearch)) {
            ledgerRows = LedgerRows.of(page.ledger(), defs, ledgerSearch, this::modName);
        }
        List<LedgerEntry> shown = ledgerRows.shown();
        long now = gameTime();
        RestoreOutcomes.ledger(ledgerRows.ids(), now);
        ledgerGuard.show(Tab.LEDGER, ledgerRows.ids(), now);
        int top = layout.top() + SEARCH_H;
        int listTop = top;
        // which of his last Restore presses brought nothing back, above the list these writes have left
        List<RestoreOutcomes.Outcome> gone = RestoreOutcomes.gone();
        for (RestoreOutcomes.Outcome outcome : gone.subList(Math.max(0, gone.size() - 2), gone.size())) {
            PageDraw.fitText(g, outcome.text(), x, listTop + 1, w, ERROR);
            hover.zone(g, x, listTop, w, 11, outcome.name(), outcome.text());
            listTop += 12;
        }
        if (listTop > top) {
            g.fill(x, listTop, x + w, listTop + 1, LINE_SOFT);
            listTop += 3;
        }
        int listBottom = layout.bottom();
        int rowW = w - PaperScroll.BAR_W - 3;
        g.enableScissor(x - PageDraw.POINTER_ROOM, listTop, x + w, listBottom);
        int at = listTop - ledgerScroll.offset();
        for (LedgerEntry e : shown) {
            if (at + LEDGER_H > listTop && at < listBottom) {
                int iy = at;
                Component restore = undoWord(e);
                int bw = PageDraw.buttonWidth(restore, false);
                defs.op(e.opIndex()).ifPresent(op -> g.blitSprite(op.icon(), x, iy + 2, 16, 16));
                Component what = LedgerRows.what(e, defs);
                Component where = LedgerRows.where(e);
                // a Restore that did not undo it says why in the place's stead for a while; the place in the hover
                RestoreOutcomes.Outcome outcome = RestoreOutcomes.of(e.id());
                if (outcome != null) {
                    ledgerGuard.refused(e.id());
                }
                Component below = outcome != null ? outcome.text() : where;
                int textW = rowW - 20 - bw - 4;
                Component place = PlaceRow.line(e.target(), textW, PageDraw::width);
                PageDraw.fitText(g, place != null ? place : what, x + 20, at + 1, textW, INK);
                PageDraw.fitText(g, below, x + 20, at + 11, textW, outcome != null ? ERROR : INK_SOFT);
                if (outcome != null || PageDraw.width(what) > textW || PageDraw.width(below) > textW) {
                    hover.zone(g, x + 20, at, textW, LEDGER_H - 1, outcome == null ? List.of(what, where)
                            : List.of(what, outcome.text(), where));
                }
                // his own write goes back for free, as a process stops (owner, 2026-12-11); on himself he speaks first
                int bx = x + rowW - bw;
                long id = e.id();
                boolean takes = ledgerGuard.takes(id, now);
                boolean over = takes && hover(bx, at + 2, bw, 16) && at + 2 >= listTop && at + 18 <= listBottom;
                PageDraw.button(g, restore, bx, at + 2, bw, 16, takes, over, null);
                if (takes) {
                    hit(bx, at + 2, bw, 16, listTop, listBottom, () -> {
                        ledgerGuard.press(id, now);
                        RestoreOutcomes.pressed(id, what, now);
                        OwRequests.restoreOwn(id);
                        playSound(false);
                    });
                }
            }
            at += LEDGER_H;
        }
        g.disableScissor();
        list(g, ledgerScroll, x - 2, listTop, x + w - PaperScroll.BAR_W, listBottom,
                Math.max(1, shown.size()) * LEDGER_H, LEDGER_H);
    }

    /** Restore, or the operation's own word where nothing comes back: a place he noted down is forgotten. */
    private static Component undoWord(LedgerEntry e) {
        String restore = "gui.rotp_twoh.page.restore";
        return OwState.defs().op(e.opIndex()).<Component>map(op -> Component.translatableWithFallback(op.key() + ".undo",
                Component.translatable(restore).getString())).orElseGet(() -> Component.translatable(restore));
    }

    private void processesColumn(GuiGraphics g) {
        int x = layout.rightX();
        int w = layout.rightW();
        int y = layout.top();
        PageDraw.bold(g, Component.translatable("gui.rotp_twoh.page.processes"), x, y + 2, w, INK);
        y += 16;
        int listTop = y;
        long total = page.processes().stream().mapToLong(ProcessEntry::perSecond).reduce(0, OwText::saturatedAdd);
        boolean release = ProjectileRelease.channel() && OwFx.heldShots() != HeldShots.NONE;
        int totalH = total > 0 ? release ? 13 : 12 : 0;
        int listBottom = layout.bottom() - totalH - (release ? 18 * releaseRows(w) : 0);
        int rowW = w - PaperScroll.BAR_W - 3;
        g.enableScissor(x - PageDraw.POINTER_ROOM, listTop, x + w, listBottom);
        int at = listTop - procScroll.offset();
        long now = gameTime();
        processGuard.show(Tab.LEDGER, page.processes().stream().map(ProcessEntry::id).toList(), now);
        for (ProcessEntry p : page.processes()) {
            if (at + PROC_H > listTop && at < listBottom) {
                g.blitSprite(PageDraw.sprite("overwrite/kind/process"), x, at + 2, 7, 7);
                Component end = Component.translatable("gui.rotp_twoh.page.end");
                int bw = PageDraw.buttonWidth(end, false);
                PageDraw.fitText(g, p.name(), x + 11, at + 1, rowW - 11 - bw - 4, INK);
                Component rate = p.seconds() >= 0 ? Component.translatable("gui.rotp_twoh.page.processes.rate",
                        OwText.souls(p.perSecond()), p.seconds())
                        : Component.translatable("gui.rotp_twoh.page.processes.rate_only", OwText.souls(p.perSecond()));
                // the time he set, counting down at the line's end; at 0 the server ends it
                long left = HoldTime.secondsLeft(p.ticksLeft(now));
                Component leftLine = left >= 0 ? Component.translatable("gui.rotp_twoh.hold.left", left) : null;
                int lw = leftLine != null ? PageDraw.width(leftLine) + 4 : 0;
                PageDraw.fitText(g, rate, x + 11, at + 12, rowW - 11 - bw - 4 - lw, ERROR);
                if (leftLine != null) {
                    PageDraw.text(g, leftLine, x + rowW - bw - lw, at + 12, INK);
                }
                int bx = x + rowW - bw;
                boolean takes = processGuard.takes(p.id(), now);
                PageDraw.button(g, end, bx, at + 3, bw, 16, takes, takes && hover(bx, at + 3, bw, 16), null);
                if (takes) {
                    hit(bx, at + 3, bw, 16, listTop, listBottom, () -> {
                        processGuard.press(p.id(), now);
                        OwRequests.endProcess(p.id());
                        playSound(false);
                    });
                }
            }
            at += PROC_H;
        }
        g.disableScissor();
        list(g, procScroll, x - 2, listTop, x + w - PaperScroll.BAR_W, listBottom,
                Math.max(1, page.processes().size()) * PROC_H, PROC_H);
        if (release) {
            releaseButtons(g, x, listBottom + 2, w);
        }
        if (total > 0) {
            PageDraw.text(g, Component.translatable("gui.rotp_twoh.page.processes.total", OwText.souls(total)), x,
                    layout.bottom() - 10, INK);
        }
    }

    private static final String RELEASE_SEQUENCE = "gui.rotp_twoh.projectile_release.sequence";
    private static final String RELEASE_VOLLEY = "gui.rotp_twoh.projectile_release.volley";

    /** The release buttons side by side, or one above the other when a label would not fit half the column. */
    private static int releaseRows(int w) {
        int half = (w - 3) / 2;
        return PageDraw.buttonWidth(Component.translatable(RELEASE_SEQUENCE), false) > half
                || PageDraw.buttonWidth(Component.translatable(RELEASE_VOLLEY), false) > w - half - 3 ? 2 : 1;
    }

    /** Fire the projectiles he holds still: one by one, or all together; the page closes so he sees them fly. */
    private void releaseButtons(GuiGraphics g, int x, int y, int w) {
        boolean stacked = releaseRows(w) == 2;
        int half = (w - 3) / 2;
        for (int i = 0; i < 2; i++) {
            boolean volley = i == 1;
            String key = volley ? RELEASE_VOLLEY : RELEASE_SEQUENCE;
            int bx = stacked ? x : x + i * (half + 3);
            int by = stacked ? y + i * 18 : y;
            int bw = stacked ? w : volley ? w - half - 3 : half;
            PageDraw.button(g, Component.translatable(key), bx, by, bw, 16, true, hover(bx, by, bw, 16), null);
            hit(bx, by, bw, 16, () -> {
                if (ProjectileRelease.send(volley)) {
                    playSound(false);
                    onClose();
                }
            });
        }
    }

    // ---------------------------------------------------------------------------------------------- Presets
    private void presetsColumn(GuiGraphics g) {
        int x = layout.leftX();
        int w = layout.leftW();
        int y = layout.top() + 2;
        List<Preset> presets = page.presets();
        int cellW = (w - 3) / 2;
        int cellH = Math.max(30, Math.min(46, (layout.bottom() - y) / 4 - 3));
        for (int i = 0; i < 8; i++) {
            int sx = x + (i % 2) * (cellW + 3);
            int sy = y + (i / 2) * (cellH + 3);
            Preset p = i < presets.size() ? presets.get(i) : null;
            OpDef op = p != null && !p.empty() ? OwState.defs().op(p.opIndex()).orElse(null) : null;
            WorldModel.RuleDef rule = p != null && p.world() != null ? WorldModel.def(p.world().ruleIndex()) : null;
            boolean filled = op != null || rule != null;
            PageDraw.notch(g, sx, sy, cellW, cellH, filled && hover(sx, sy, cellW, cellH) ? LINE : LINE_SOFT);
            PageDraw.text(g, Integer.toString(i + 1), sx + 4, sy + 4, filled ? INK_SOFT : INK_FAINT);
            if (filled) {
                g.blitSprite(op != null ? op.icon() : rule.icon(), sx + 14, sy + 3, 16, 16);
                PageDraw.fitText(g, op != null ? op.name() : rule.nameWith(p.world()), sx + 4, sy + 21, cellW - 8, INK);
                if (rule != null && cellH >= 40) {
                    PageDraw.fitText(g, WorldModel.scopeLabel(p.world().scope(), p.world().radius(), null, true),
                            sx + 4, sy + 31, cellW - 8, INK_SOFT);
                }
                Component noted = PlaceRow.held(p, page.ledger());
                Component choice = noted != null ? noted : op != null ? QuickSlots.choice(op, p) : null;
                if (choice != null && cellH >= 40) {
                    Component place = PlaceRow.card(choice, cellW - 8, PageDraw::width);
                    PageDraw.fitText(g, place != null ? place : choice, sx + 4, sy + 31, cellW - 8, INK_SOFT);
                }
                if (op != null && "revive".equals(op.id().getPath()) && OwState.latestDead() != null && cellH >= 40) {
                    PageDraw.fitText(g, Component.translatable("gui.rotp_twoh.page.presets.revive",
                            OwState.latestDead().name(), OwText.souls(OwState.latestDead().price())), sx + 4, sy + 31,
                            cellW - 8, PENDING);
                }
                // the time pinned with the slot: a later setting does not change it
                hover.zone(g, sx, sy, cellW, cellH, choice, p.holdSeconds() > 0
                        ? Component.translatable("gui.rotp_twoh.hold.set", p.holdSeconds()) : null);
                PageDraw.cross(g, sx + cellW - 11, sy + 4, hover(sx + cellW - 12, sy + 3, 10, 10));
                int slot = i;
                hit(sx + cellW - 12, sy + 3, 10, 10, () -> {
                    OwRequests.unpin(page.nonce(), slot);
                    playSound(false);
                });
            }
        }
    }

    /** The slots in the cells of the strip over the hotbar, with what the strip has in them, and the number of each over it. */
    private void slotsRow(GuiGraphics g) {
        int x = layout.rightX() + (layout.rightW() - SkillFrames.rowWidth(SlotPicker.SLOTS)) / 2;
        // his own choices (PrefsPanel) take the foot of the column
        int y = (layout.top() + layout.bottom() - PrefsPanel.height() - SkillFrames.ROW_HEIGHT) / 2;
        SkillFrames.row(g, x, y, SlotPicker.SLOTS, SkillFrames.Material.PLATINUM, 1);
        QuickRow row = QuickWrites.row();
        for (QuickSeat seat : row.seats()) {
            if (seat.number() == 0) {
                // what comes and goes by itself has no slot
                continue;
            }
            int cellX = x + (seat.number() - 1) * SkillFrames.SLOT_STEP;
            QuickEntry entry = row.entry(seat.id());
            if (entry != null) {
                boolean locked = entry.lock() != null;
                SkillFrames.icon(g, entry.icon(), cellX, y, locked, 1);
                if (locked) {
                    SkillFrames.padlock(g, cellX, y, 1);
                }
            }
            String n = Integer.toString(seat.number());
            PageDraw.text(g, n, cellX + (SkillFrames.rowWidth(1) - font.width(n)) / 2, y - 11, INK_SOFT);
        }
    }

    // ---------------------------------------------------------------------------------------------- input
    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        hover.cancel();
        if (!hold.over(mouseX, mouseY)) {
            // a click elsewhere confirms the time first, so a write or pin it starts carries it
            hold.stopTyping();
        }
        if (button == 0) {
            if (Util.getMillis() - listClosedAt < LIST_SETTLE_MILLIS) {
                return true;
            }
            touched();
            int tabAt = PageDraw.tabAt(layout, mouseX, mouseY, Tab.values().length);
            if (tabAt >= 0) {
                setTab(Tab.values()[tabAt]);
                return true;
            }
            if (picking && picker.click(mouseX, mouseY)) {
                dragging = picker.grid().dragging() ? picker.grid() : null;
                return true;
            }
            if (attrPicking && attrPicker.click(mouseX, mouseY)) {
                dragging = attrPicker.list().dragging() ? attrPicker.list() : null;
                return true;
            }
            if (external.click(mouseX, mouseY)) {
                return true;
            }
            if (tab == Tab.WORLD && world.click(mouseX, mouseY)) {
                return true;
            }
            if (tab == Tab.TIME_FLOW && timeFlow.click(mouseX, mouseY)) {
                return true;
            }
            if (raceOn() && race.click(mouseX, mouseY)) {
                return true;
            }
            if (pastOn() && past.click(mouseX, mouseY)) {
                return true;
            }
            for (Region region : regions) {
                if (region.onBar(mouseX, mouseY)) {
                    region.scroll().press(mouseY, region.rowH());
                    dragging = region.scroll().dragging() ? region.scroll() : null;
                    return true;
                }
            }
            for (int i = hits.size() - 1; i >= 0; i--) {
                Hit hit = hits.get(i);
                if (hit.contains(mouseX, mouseY)) {
                    PageField searchBox = searchBoxes.get(tab);
                    if (searchBox != null && !(searchBox.isMouseOver(mouseX, mouseY))) {
                        searchBox.setFocused(false);
                    }
                    hit.action().run();
                    return true;
                }
            }
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        hover.cancel();
        if (dragging != null) {
            dragging.drag(mouseY);
            return true;
        }
        if (sliderDrag) {
            slideTo(mouseX);
            return true;
        }
        if (external.drag(mouseX)) {
            return true;
        }
        if (tab == Tab.WORLD && world.drag(mouseX, mouseY)) {
            return true;
        }
        if (tab == Tab.TIME_FLOW && timeFlow.drag(mouseX, mouseY)) {
            return true;
        }
        if (raceOn() && race.drag(mouseX, mouseY)) {
            return true;
        }
        if (past.drag(mouseY)) {
            return true;
        }
        return super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        if (dragging != null) {
            dragging.release();
            dragging = null;
            return true;
        }
        if (sliderDrag) {
            sliderDrag = false;
            playSound(false);
            return true;
        }
        if (external.release()) {
            return true;
        }
        if (tab == Tab.WORLD && world.release()) {
            return true;
        }
        if (tab == Tab.TIME_FLOW && timeFlow.release()) {
            return true;
        }
        if (raceOn() && race.release()) {
            return true;
        }
        if (past.release()) {
            return true;
        }
        return super.mouseReleased(mouseX, mouseY, button);
    }

    @Nullable
    private Region regionAt(double mx, double my) {
        for (Region region : regions) {
            if (region.contains(mx, my)) {
                return region;
            }
        }
        return null;
    }

    /** The list the paging keys move: the one under the pointer, else the tab's main list. */
    @Nullable
    private Region pagingTarget() {
        Region under = regionAt(mouseX, mouseY);
        if (under != null) {
            return under;
        }
        PaperScroll main = switch (tab) {
            case MARKS -> marksScroll;
            case TARGET, SELF, HELD -> opsScroll;
            case LEDGER -> ledgerScroll;
            case WORLD, TIME_FLOW, PRESETS -> null;
        };
        for (Region region : regions) {
            if (region.scroll() == main) {
                return region;
            }
        }
        return null;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (scrollY == 0) {
            return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
        }
        hover.cancel();
        if (picking && picker.scroll(mouseX, mouseY, scrollY)) {
            return true;
        }
        if (attrPicking && attrPicker.scroll(mouseX, mouseY, scrollY)) {
            return true;
        }
        if (external.scroll(mouseX, mouseY, scrollY, hasShiftDown())) {
            touched();
            return true;
        }
        if (tab == Tab.WORLD && world.scroll(mouseX, mouseY, scrollY)) {
            return true;
        }
        if (tab == Tab.TIME_FLOW && timeFlow.scroll(mouseX, mouseY, scrollY)) {
            return true;
        }
        if (raceOn() && race.scroll(mouseX, mouseY, scrollY)) {
            return true;
        }
        if (pastOn() && past.scroll(mouseX, mouseY, scrollY)) {
            return true;
        }
        for (SliderArea s : sliders) {
            if (s.contains(mouseX, mouseY)) {
                nudge(s.batch(), (scrollY > 0 ? 1 : -1) * (hasShiftDown() ? 10 : 1));
                return true;
            }
        }
        Region region = regionAt(mouseX, mouseY);
        if (region != null) {
            region.scroll().wheel(scrollY, region.rowH());
        }
        return true;
    }

    @Override
    public boolean keyReleased(int key, int scan, int modifiers) {
        if (OnePress.enter(key)) {
            enter.released();
        }
        return super.keyReleased(key, scan, modifiers);
    }

    @Override
    public boolean keyPressed(int key, int scan, int modifiers) {
        if (OnePress.enter(key) && !enter.begins()) {
            return true;
        }
        PageField searchBox = searchBoxes.get(tab);
        if ((picking || attrPicking) && getFocused() != null && getFocused() != searchBox) {
            if (OnePress.enter(key) || key == GLFW.GLFW_KEY_ESCAPE) {
                setFocused(null);
                if (attrPicking && OnePress.enter(key)) {
                    touched();
                    attrPicker.enter();
                }
                return true;
            }
            return super.keyPressed(key, scan, modifiers);
        }
        if ((picking || attrPicking) && OnePress.enter(key)) {
            // what lies behind a list is not on the page now, so Enter is the list's own
            touched();
            if (picking) {
                picker.enter();
            }
            else {
                attrPicker.enter();
            }
            return true;
        }
        if (picking && key == GLFW.GLFW_KEY_ESCAPE) {
            closeLists();
            return true;
        }
        if (picking && picker.key(key)) {
            return true;
        }
        if (attrPicking) {
            PaperScroll list = attrPicker.list();
            boolean took = true;
            switch (key) {
                case GLFW.GLFW_KEY_ESCAPE -> closeLists();
                case GLFW.GLFW_KEY_PAGE_UP -> list.page(-1, attrPicker.rowHeight());
                case GLFW.GLFW_KEY_PAGE_DOWN -> list.page(1, attrPicker.rowHeight());
                case GLFW.GLFW_KEY_HOME -> list.home();
                case GLFW.GLFW_KEY_END -> list.end();
                default -> took = false;
            }
            if (took) {
                return true;
            }
        }
        if (hold.typing()) {
            if (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER || key == GLFW.GLFW_KEY_ESCAPE) {
                hold.stopTyping();
                setFocused(null);
                return true;
            }
            return super.keyPressed(key, scan, modifiers);
        }
        if (past.typing()) {
            if (past.endTyping(key)) {
                setFocused(null);
                return true;
            }
            return super.keyPressed(key, scan, modifiers);
        }
        if (positions.typing()) {
            if (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER || key == GLFW.GLFW_KEY_ESCAPE) {
                positions.stopTyping();
                setFocused(null);
                return true;
            }
            return super.keyPressed(key, scan, modifiers);
        }
        if (external.typing()) {
            if (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER || key == GLFW.GLFW_KEY_ESCAPE) {
                external.stopTyping();
                setFocused(null);
                return true;
            }
            return super.keyPressed(key, scan, modifiers);
        }
        if (tab == Tab.TIME_FLOW && timeFlow.typing()) {
            if (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER || key == GLFW.GLFW_KEY_ESCAPE) {
                timeFlow.stopTyping();
                setFocused(null);
                return true;
            }
            return super.keyPressed(key, scan, modifiers);
        }
        if (tab == Tab.WORLD && world.typing()) {
            if (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER || key == GLFW.GLFW_KEY_ESCAPE) {
                world.stopTyping();
                setFocused(null);
                return true;
            }
            return super.keyPressed(key, scan, modifiers);
        }
        if (searchBox != null && searchBox.isFocused()) {
            if (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) {
                searchBox.setFocused(false);
                setFocused(null);
                return true;
            }
            return super.keyPressed(key, scan, modifiers);
        }
        if (tab == Tab.WORLD && (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER)) {
            world.enter();
            return true;
        }
        if (tab == Tab.WORLD && world.key(key)) {
            return true;
        }
        if (tab == Tab.TIME_FLOW && (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER)) {
            timeFlow.enter();
            return true;
        }
        if (tab == Tab.TIME_FLOW && timeFlow.key(key)) {
            return true;
        }
        if (raceOn() && race.key(key)) {
            return true;
        }
        if (pastOn() && past.key(key)) {
            return true;
        }
        Region paging = switch (key) {
            case GLFW.GLFW_KEY_PAGE_UP, GLFW.GLFW_KEY_PAGE_DOWN, GLFW.GLFW_KEY_HOME, GLFW.GLFW_KEY_END -> pagingTarget();
            default -> null;
        };
        if (paging != null) {
            switch (key) {
                case GLFW.GLFW_KEY_PAGE_UP -> paging.scroll().page(-1, paging.rowH());
                case GLFW.GLFW_KEY_PAGE_DOWN -> paging.scroll().page(1, paging.rowH());
                case GLFW.GLFW_KEY_HOME -> paging.scroll().home();
                default -> paging.scroll().end();
            }
            return true;
        }
        if (key == GLFW.GLFW_KEY_TAB) {
            Tab[] all = Tab.values();
            setTab(all[(tab.ordinal() + 1) % all.length]);
            return true;
        }
        if ((tab == Tab.TARGET || tab == Tab.SELF || tab == Tab.HELD) && key >= GLFW.GLFW_KEY_1 && key <= GLFW.GLFW_KEY_9) {
            int i = key - GLFW.GLFW_KEY_1;
            if (i < shownOps.size()) {
                touched();
                selectOp(shownOps.get(i));
            }
            return true;
        }
        if ((key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER)
                && (tab == Tab.TARGET || tab == Tab.SELF || tab == Tab.HELD)) {
            touched();
            if (draft == null) {
                return true;
            }
            if (draft.op().external()) {
                if (PageOps.exists(page, draft.kind(), draft.row())) {
                    external.enter(draft.op(), draft.kind(), draft.row());
                }
            }
            else if (!draft.opens()) {
                inscribe(draft);
            }
            else if (opensNow(draft.offer())) {
                openChoice(draft);
            }
            return true;
        }
        return super.keyPressed(key, scan, modifiers);
    }
}
