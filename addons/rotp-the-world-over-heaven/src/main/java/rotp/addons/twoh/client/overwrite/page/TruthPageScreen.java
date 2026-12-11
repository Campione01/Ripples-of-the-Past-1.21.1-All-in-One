package rotp.addons.twoh.client.overwrite.page;

import static rotp.addons.twoh.client.overwrite.page.PageDraw.ERROR;
import static rotp.addons.twoh.client.overwrite.page.PageDraw.INK;
import static rotp.addons.twoh.client.overwrite.page.PageDraw.INK_FAINT;
import static rotp.addons.twoh.client.overwrite.page.PageDraw.INK_SOFT;
import static rotp.addons.twoh.client.overwrite.page.PageDraw.LINE;
import static rotp.addons.twoh.client.overwrite.page.PageDraw.LINE_SOFT;
import static rotp.addons.twoh.client.overwrite.page.PageDraw.PENDING;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import javax.annotation.Nullable;

import org.lwjgl.glfw.GLFW;

import rotp.addons.twoh.client.TwohStands;
import rotp.addons.twoh.client.hud.CorpsePower;
import rotp.addons.twoh.client.overwrite.BodySize;
import rotp.addons.twoh.client.overwrite.CorpseCaps;
import rotp.addons.twoh.client.overwrite.AttrCatalogue;
import rotp.addons.twoh.client.overwrite.AttrText;
import rotp.addons.twoh.client.overwrite.AttrUi;
import rotp.addons.twoh.client.overwrite.CorpseLimitText;
import rotp.addons.twoh.client.overwrite.FormVariants;
import rotp.addons.twoh.client.overwrite.IndividualTime;
import rotp.addons.twoh.client.overwrite.IndividualTimeStates;
import rotp.addons.twoh.client.overwrite.OwCodes;
import rotp.addons.twoh.client.overwrite.OwCodes.DeadCategory;
import rotp.addons.twoh.client.overwrite.OwCodes.Group;
import rotp.addons.twoh.client.overwrite.OwCodes.StateCode;
import rotp.addons.twoh.client.overwrite.OwCodes.TargetKind;
import rotp.addons.twoh.client.overwrite.OwModel;
import rotp.addons.twoh.client.overwrite.OwModel.Assignment;
import rotp.addons.twoh.client.overwrite.OwModel.CrosshairRow;
import rotp.addons.twoh.client.overwrite.OwModel.DeadRow;
import rotp.addons.twoh.client.overwrite.OwModel.LedgerEntry;
import rotp.addons.twoh.client.overwrite.OwModel.MarkRow;
import rotp.addons.twoh.client.overwrite.OwModel.OpDef;
import rotp.addons.twoh.client.overwrite.OwModel.Page;
import rotp.addons.twoh.client.overwrite.OwModel.Pending;
import rotp.addons.twoh.client.overwrite.OwModel.Preset;
import rotp.addons.twoh.client.overwrite.OwModel.ProcessEntry;
import rotp.addons.twoh.client.overwrite.OwModel.StandRow;
import rotp.addons.twoh.client.overwrite.OwModel.StateRecord;
import rotp.addons.twoh.client.overwrite.OwModel.Truth;
import rotp.addons.twoh.client.overwrite.OwPricing;
import rotp.addons.twoh.client.overwrite.DimensionNames;
import rotp.addons.twoh.client.overwrite.OwQuotes;
import rotp.addons.twoh.client.overwrite.OwRequests;
import rotp.addons.twoh.client.overwrite.OwRows;
import rotp.addons.twoh.client.overwrite.PositionChoice;
import rotp.addons.twoh.client.overwrite.OwState;
import rotp.addons.twoh.client.overwrite.OwText;
import rotp.addons.twoh.client.overwrite.OwItems;
import rotp.addons.twoh.client.overwrite.WorldModel;
import rotp.addons.twoh.client.overwrite.edit.ItemTooltipLines;
import rotp.addons.twoh.client.overwrite.fx.IndividualTimeFx;
import rotp.addons.twoh.client.overwrite.timeflow.TimeFlowTab;
import rotp.addons.twoh.net.AttributeEditorPayloads;
import rotp.addons.twoh.net.OverwriteWire.SessionNonce;
import rotp.core.client.ui.utils.tooltip.TooltipParams;
import rotp.core.config.client.screen.PaperKit;

import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.PlayerFaceRenderer;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.ModList;

/**
 * The Truth Page (frontend brief 5), in the core's paper style (owner, 2026-11-26): the JoJo menu's paper window with
 * the page's tabs on its right, the settings screen's header, two columns. A view of the server's snapshot that never
 * invents state. Tabs: Marks (search, tick boxes, favourites, the crosshair target, the marked, the marked Stands when
 * there are any, the dead; the batch
 * bar at the foot; on the right what waits, or a batch's detail), Target, Self, Held item, World ({@link WorldTab}),
 * Time Flow ({@link TimeFlowTab}), My Overwrites and Presets. Every list that can overflow has the paper list's bar:
 * the wheel, dragging, a click on the track (a page), Page Up and Page Down, Home and End. Controls stay local until
 * Inscribe, Remove or Pin;
 * the game does not pause; closing is instant and tells the server.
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

    private static final int FOLD_H = 13;
    private static final int CROSS_H = 26;
    private static final int MARK_H = 22;
    private static final int DEAD_H = 32;
    private static final int STAND_H = 22;
    private static final int QUEUE_H = 24;
    private static final int OP_H = 22;
    /** An operation row whose line under the name takes two lines (no ellipsis at 640 x 400: 16:4x review). */
    private static final int OP_H2 = OP_H + 10;
    private static final int BATCH_ROW_H = 18;
    private static final int LEDGER_H = 22;
    private static final int PROC_H = 26;
    private static final int BATCH_BAR_H = 56;
    private static final ResourceLocation TAB_MARKS = PageDraw.sprite("overwrite/tab/marks");
    private static final ResourceLocation TAB_TARGET = PageDraw.sprite("overwrite/tab/target");
    private static final ResourceLocation TAB_PRESETS = PageDraw.sprite("overwrite/tab/presets");
    /** The realm's own 9 x 9 mark (its overtime glyph), after a state written inside his Heaven. */
    private static final ResourceLocation REALM_BOUND = PageDraw.sprite("overwrite/overtime/realm");
    private static final ResourceLocation HEART = ResourceLocation.withDefaultNamespace("hud/heart/full");
    private static final ResourceLocation PLAYER = ResourceLocation.withDefaultNamespace("player");
    /** The search stays while the game runs, as the core's pickers keep theirs. */
    private static String search = "";

    private Page page;
    private Tab tab = Tab.MARKS;
    private TargetKind selKind = TargetKind.NONE;
    private int selRow = -1;
    @Nullable
    private Group group;
    private int selOp = -1;
    private double magnitude;
    private int option;
    /** The chosen block shape's place in the catalogue's list (BlockShapes), for a block property's detail. */
    private int shape;
    private boolean pinning;
    private final MarkSelection ticked = new MarkSelection();
    private int batchOp = -1;
    private double batchMagnitude;
    private boolean crossOpen = true;
    /** The Held item tab shows the off hand. */
    private boolean heldOff;
    /** The form picker fills the right column while it is open (canon brief 8). */
    private boolean picking;
    /** The hover window every part of the page names its small lines' notes to (ui-text TEXT-RULES). */
    private final PageHover hover = new PageHover();
    private final FormPicker picker = new FormPicker(hover, new FormPicker.Host() {
        @Override
        public SessionNonce nonce() {
            return page.nonce();
        }

        @Override
        public long souls() {
            return page.souls();
        }

        @Override
        public TargetKind targetKind() {
            return currentKind();
        }

        @Override
        public int targetRow() {
            return currentRow();
        }

        @Override
        public int opIndex() {
            return selOp;
        }

        @Override
        @Nullable
        public FormVariants.Source source() {
            return sourceOf(currentKind(), currentRow());
        }

        @Override
        public void sound() {
            playSound(false);
        }

        @Override
        public void close() {
            picking = false;
            picker.hideFields();
        }
    });
    /** The attribute or Curios slot list fills the right column while it is open (round 36). */
    private boolean attrPicking;
    /** The attribute chosen last, kept across the value, percent and on/off ways. */
    @Nullable
    private ResourceLocation chosenAttr;
    /** The Curios slot kind chosen last. */
    private String chosenSlot = "";
    /** The operation and target whose amount and choice were last set from the target's catalogue. */
    private String seeded = "";
    /** The slider's words for the detail's amount when the attribute writes its values itself; null for the unit's. */
    @Nullable
    private java.util.function.DoubleFunction<String> sliderWords;
    private final AttributePicker attrPicker = new AttributePicker(hover, new AttributePicker.Host() {
        @Override
        @Nullable
        public AttrCatalogue.View catalogue() {
            return attrCatalogue(currentKind(), currentRow());
        }

        @Override
        @Nullable
        public OpDef op() {
            return OwState.defs().op(selOp).orElse(null);
        }

        @Override
        public String chosen() {
            OpDef op = op();
            return op != null && AttrUi.slots(op) ? chosenSlot : chosenAttr != null ? chosenAttr.toString() : "";
        }

        @Override
        public void choose(String key) {
            chooseAttr(key);
        }

        @Override
        public void sound() {
            playSound(false);
        }

        @Override
        public void close() {
            closeAttrPicker();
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
        public WorldModel.Order pendingWorld() {
            for (Assignment a : page.assignments()) {
                if (a.world() != null) {
                    return a.world();
                }
            }
            return null;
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
        public void sound() {
            playSound(false);
        }
    });
    /** The Time Flow tab (ADDENDUM-62 A) draws and takes its input itself, as the World tab does. */
    private final TimeFlowTab timeFlow = new TimeFlowTab(hover, () -> playSound(false));
    /** A position operation's destination in the detail (audit C9). */
    private final PositionPicker positions = new PositionPicker();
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
    private float partialTick;
    /** The race group (ADDENDUM-57): chosen on the ops column instead of a server group; it draws itself. */
    private static final ResourceLocation RACE_GROUP = PageDraw.sprite("overwrite/group/race");
    private boolean raceGroup;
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
    /** Set while this page hands the screen to the effect editor: the session goes on. */
    private boolean handingOver;
    private boolean marksOpen = true;
    private boolean standsOpen = true;
    private boolean deadOpen = true;
    /** The Stand row the Target tab showed last, so a Stand that is gone can still be named (TARGET_LOST). */
    @Nullable
    private StandRow lastStand;

    private final PaperScroll marksScroll = new PaperScroll();
    private final PaperScroll queueScroll = new PaperScroll();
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
    @Nullable
    private PaperKit.Field searchBox;
    private int mouseX;
    private int mouseY;
    private final List<Hit> hits = new ArrayList<>();
    private final List<Region> regions = new ArrayList<>();
    @Nullable
    private List<FormattedCharSequence> tooltip;
    /** The rows the number keys select on the Target and Self tabs, top to bottom. */
    private final List<OpDef> shownOps = new ArrayList<>();
    private final Map<String, String> modNames = new HashMap<>();

    private TruthPageScreen(Page page) {
        super(Component.translatable("gui.rotp_twoh.page.title"));
        this.page = page;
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
                open.page = page;
                open.selectOpening(page);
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

    private void selectOpening(Page opening) {
        selKind = opening.openKind();
        selRow = opening.openRow();
        lastStand = null;
        tab = Tab.MARKS;
        selOp = -1;
        group = null;
        pinning = false;
        batchOp = -1;
        syncSelectedMark();
    }

    private void select(TargetKind kind, int row) {
        selKind = kind;
        selRow = row;
        marksScroll.showChosenAgain();
        lastStand = kind == TargetKind.STAND ? page.stand(row).orElse(null) : null;
        selOp = -1;
        group = null;
        opsScroll.home();
        truthScroll.home();
        pinning = false;
        syncSelectedMark();
        setTab(Tab.TARGET);
    }

    private boolean selectionListed() {
        return switch (selKind) {
            case MARK -> page.mark(selRow).isPresent();
            case DEAD -> page.deadRow(selRow).isPresent();
            case STAND -> page.stand(selRow).isPresent();
            default -> true;
        };
    }

    private void syncSelectedMark() {
        int entity = selKind == TargetKind.MARK ? page.mark(selRow).map(MarkRow::entityId).orElse(-1) : -1;
        OwState.selectMarkEntity(entity);
    }

    private void setTab(Tab next) {
        if (tab != next) {
            picking = false;
            picker.hideFields();
            closeAttrPicker();
            timeFlow.shown(next == Tab.TIME_FLOW);
            world.shown(next == Tab.WORLD);
            tab = next;
            selOp = -1;
            group = null;
            opsScroll.home();
            truthScroll.home();
            pinning = false;
            if (searchBox != null) {
                searchBox.setFocused(false);
            }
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
        searchBox = new PaperKit.Field(font, Component.translatable("gui.rotp_twoh.page.search"));
        searchBox.setMaxLength(80);
        searchBox.setHint(Component.translatable("gui.rotp_twoh.page.search.hint")
                .withColor(INK_FAINT & 0xFFFFFF));
        searchBox.setValue(search);
        searchBox.place(layout.leftX(), layout.top(), layout.leftW() - 20, PaperKit.CONTROL_HEIGHT);
        searchBox.setResponder(value -> {
            if (!value.equals(search)) {
                search = value;
                marksScroll.home();
            }
        });
        addWidget(searchBox);
        picker.initFields(font, this::addWidget);
        picker.hideFields();
        attrPicker.initFields(font, this::addWidget);
        attrPicker.hideFields();
        timeFlow.initFields(font, this::addWidget);
        world.initFields(font, this::addWidget);
        positions.initFields(font, this::addWidget);
        timeFlow.shown(tab == Tab.TIME_FLOW);
        world.shown(tab == Tab.WORLD);
        handingOver = false;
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
        Page latest = OwState.page();
        long now = minecraft.level != null ? minecraft.level.getGameTime() : 0;
        if (latest == null || now > latest.expiresAt() || minecraft.player == null
                || !TwohStands.isTwoh(minecraft.player) || OwState.twohDisabled()) {
            onClose();
            return;
        }
        PageKeepAlive.tick(latest.nonce(), now);
        PageRenewal.tick(latest.nonce(), now);
        boolean newSession = !OwModel.sameSession(latest.nonce(), page.nonce());
        boolean renewal = newSession && OwState.renewalOf(latest.nonce(), page.nonce());
        page = latest;
        if (renewal) {
            // H5-D2 part 2: the same page in a renewed session keeps its tab, scroll and ticks; rows keep their
            // numbers, so only a selection the new snapshot no longer lists goes
            if (!selectionListed()) {
                selKind = TargetKind.NONE;
                selRow = -1;
                lastStand = null;
                selOp = -1;
                group = null;
            }
            syncSelectedMark();
        }
        else if (newSession) {
            ticked.clear();
            selectOpening(latest);
            world.newSession();
            race.newSession();
            timeFlow.newSession();
        positions.newPage();
            timeFlow.shown(tab == Tab.TIME_FLOW);
        }
        else {
            syncSelectedMark();
        }
        if (tab == Tab.TIME_FLOW) {
            timeFlow.tick();
        }
        ticked.keepListed(page.marks());
        if (ticked.isEmpty()) {
            batchOp = -1;
        }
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

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        renderBackground(g, mouseX, mouseY, partialTick);
        layout = PageLayout.of(width, height);
        hits.clear();
        regions.clear();
        tooltip = null;
        shownOps.clear();
        this.mouseX = mouseX;
        this.mouseY = mouseY;
        this.partialTick = partialTick;
        hover.begin(mouseX, mouseY);
        positions.beginFrame();
        PageDraw.window(g, layout);
        tabs(g);
        PageDraw.header(g, layout, tab.label());
        switch (tab) {
            case MARKS -> {
                marksColumn(g);
                if (batchOp >= 0 && !ticked.isEmpty()) {
                    batchColumn(g);
                }
                else {
                    queueColumn(g);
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
            }
            case TIME_FLOW -> {
                List<FormattedCharSequence> flowTip = timeFlow.render(g, layout, mouseX, mouseY, partialTick);
                if (flowTip != null) {
                    tooltip = flowTip;
                }
            }
            case PRESETS -> {
                presetsColumn(g);
                wheelPreview(g);
                // his own overtime and Heaven choices (audit C8), at the foot of the wheel's page
                PrefsPanel.draw(g, positionsUi, layout.rightX(), layout.bottom() - PrefsPanel.height(), layout.rightW());
            }
        }
        positions.endFrame();
        if (searchBox != null) {
            searchBox.visible = tab == Tab.MARKS;
            if (searchBox.visible) {
                searchBox.place(layout.leftX(), layout.top(), layout.leftW() - 20, PaperKit.CONTROL_HEIGHT);
                searchBox.render(g, mouseX, mouseY, partialTick);
            }
        }
        if (tooltip != null) {
            // opaque paper (pass H1-D2): the see-through one let the tiles and text under it through its words
            TooltipParams.set(TooltipParams.paperStyle(1F));
            g.renderTooltip(font, tooltip, mouseX, mouseY);
        }
        hover.end(g, width, height);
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
            int ix = layout.tabsX() + 6;
            int iy = layout.y() + i * 28 + 6;
            switch (all[i]) {
                case MARKS -> g.blitSprite(TAB_MARKS, ix, iy, 16, 16);
                case TARGET -> g.blitSprite(TAB_TARGET, ix, iy, 16, 16);
                case SELF -> {
                    if (minecraft.player != null) {
                        PlayerFaceRenderer.draw(g, minecraft.player.getSkin(), ix, iy, 16);
                    }
                }
                case HELD -> g.renderItem(minecraft.player != null && !minecraft.player.getMainHandItem().isEmpty()
                        ? minecraft.player.getMainHandItem() : new ItemStack(Items.IRON_SWORD), ix, iy);
                case WORLD -> g.renderItem(new ItemStack(Items.CLOCK), ix, iy);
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
        return modNames.computeIfAbsent(namespace, ns -> ModList.get().getModContainerById(ns)
                .map(c -> c.getModInfo().getDisplayName()).orElse(ns));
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
            if (StandOps.own(row)) {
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

    private void marksColumn(GuiGraphics g) {
        int x = layout.leftX();
        int w = layout.leftW();
        int y = layout.top();
        // the search's clear button, beside the field (the field draws itself)
        boolean canClear = !search.isEmpty();
        PageDraw.button(g, Component.empty(), x + w - 18, y, 18, 18, canClear, canClear && hover(x + w - 18, y, 18, 18),
                null);
        PageDraw.cross(g, x + w - 13, y + 5, canClear && hover(x + w - 18, y, 18, 18));
        if (canClear) {
            hit(x + w - 18, y, 18, 18, () -> {
                if (searchBox != null) {
                    searchBox.setValue("");
                }
                playSound(false);
            });
        }
        y += 21;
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
            else {
                at += PageDraw.wrap(g, Component.translatable("gui.rotp_twoh.page.crosshair.none"), x + 11, at, rowW - 11,
                        INK_SOFT, Integer.MAX_VALUE) + 4;
            }
        }
        at = foldRow(g, x, at, rowW, Component.translatable("gui.rotp_twoh.page.marked.fold"), marks.size(), marksOpen,
                () -> marksOpen = !marksOpen, listTop, listBottom);
        if (marksOpen) {
            if (marks.isEmpty()) {
                PageDraw.text(g, Component.translatable(page.marks().isEmpty() ? "gui.rotp_twoh.page.marked.none"
                        : "gui.rotp_twoh.page.search.no_match"), x + 11, at + 2, INK_SOFT);
                at += 14;
            }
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
        if (page.stands().stream().anyMatch(s -> !StandOps.own(s))) {
            List<StandRow> stands = shownStands(query);
            at = foldRow(g, x, at, rowW, Component.translatableWithFallback("gui.rotp_twoh.page.stands.fold",
                    "Marked Stands"), stands.size(), standsOpen, () -> standsOpen = !standsOpen, listTop, listBottom);
            if (standsOpen) {
                if (stands.isEmpty()) {
                    PageDraw.text(g, Component.translatable("gui.rotp_twoh.page.search.no_match"), x + 11, at + 2,
                            INK_SOFT);
                    at += 14;
                }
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
        at = foldRow(g, x, at, rowW, Component.translatable("gui.rotp_twoh.page.dead.fold"), dead.size(), deadOpen,
                () -> deadOpen = !deadOpen, listTop, listBottom);
        if (deadOpen) {
            if (dead.isEmpty()) {
                PageDraw.text(g, Component.translatable(page.dead().isEmpty() ? "gui.rotp_twoh.page.dead.none"
                        : "gui.rotp_twoh.page.search.no_match"), x + 11, at + 2, INK_SOFT);
                at += 14;
            }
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
        boolean in = row.inReach();
        PageDraw.rowBack(g, x - 2, y, w + 2, CROSS_H - 2, selected, hover(x, y, w, CROSS_H - 2));
        PageDraw.name(g, row.name(), x + 11, y + 2, w - 11 - 60, selected && row.present(),
                row.present() ? INK : INK_FAINT);
        Component line;
        if (!row.present()) {
            line = Component.translatable("gui.rotp_twoh.page.crosshair.gone");
        }
        else if (!in) {
            line = Component.translatable("gui.rotp_twoh.page.crosshair.out", OwText.oneDecimal(row.distance()),
                    OwText.oneDecimal(row.reach()));
        }
        else {
            line = Component.translatable("gui.rotp_twoh.page.crosshair.in", row.kind().label(),
                    OwText.oneDecimal(row.distance()), OwText.oneDecimal(row.reach()));
        }
        PageDraw.fitText(g, line, x + 11, y + 12, w - 11 - 36, row.present() && !in ? ERROR : INK_SOFT);
        if (row.present()) {
            // the reach as a short bar: distance against the limit
            int bx = x + w - 32;
            g.fill(bx, y + 14, bx + 30, y + 17, LINE_SOFT);
            double frac = row.reach() > 0 ? Math.min(1, row.distance() / row.reach()) : 1;
            g.fill(bx, y + 14, bx + (int) (30 * frac), y + 17, in ? INK_SOFT : ERROR);
        }
        pendingTag(g, row.pending(), x + w, y + 2, true);
        hit(x, y, w, CROSS_H - 2, top, bottom, () -> select(TargetKind.CROSSHAIR, -1));
    }

    /** The operation waiting on a row: the quill, its name and price, in the core's waiting colour. */
    private void pendingTag(GuiGraphics g, @Nullable Pending pending, int at, int y, boolean rightAligned) {
        if (pending == null) {
            return;
        }
        OwState.defs().op(pending.opIndex()).ifPresent(op -> {
            Component label = Component.translatable("gui.rotp_twoh.page.pending", op.name(),
                    OwText.price(pending.cost()));
            int w = PageDraw.width(label);
            int x = rightAligned ? at - w : at + 9;
            g.blitSprite(PageDraw.INSCRIBE, x - 9, y + 1, 7, 7);
            PageDraw.text(g, label, x, y, PENDING);
        });
    }

    private void markRow(GuiGraphics g, MarkRow row, int x, int y, int w, int top, int bottom) {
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
        pendingTag(g, row.pending(), tx + 42, y + 12, false);
        hit(x + 13, y, w - 13 - 22, MARK_H, top, bottom, () -> select(TargetKind.MARK, row.row()));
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
        int lineW = w - 34;
        if (row.pending() != null) {
            pendingTag(g, row.pending(), x + w, y + 12, true);
            lineW = w - 34 - 70;
        }
        PageDraw.fitText(g, line, tx, y + 12, lineW, INK_SOFT);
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
        if (StandOps.erased(row, OwState.defs()::op)) {
            return Component.translatableWithFallback("gui.rotp_twoh.page.stand.line_erased",
                    "%1$s · erased, your Restore Truth gives it back", row.userName());
        }
        return Component.translatableWithFallback("gui.rotp_twoh.page.stand.line", "%1$s · resolve %2$s/%3$s",
                row.userName(), row.resolveLevel(), row.maxResolveLevel());
    }

    /**
     * A marked Stand (the v8 page): its own head, faded while recalled; its name and whether it is out on the first
     * line, its user and resolve on the second. No tick box (the batch takes living marks) and no star (favourites
     * are the marks'); the cross forgets this one Stand.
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
        PageDraw.cross(g, x + w - 9, y + 2, hover(x + w - 10, y + 1, 10, 10));
        hit(x + w - 10, y + 1, 10, 10, top, bottom, () -> {
            OwRequests.forget(page.nonce(), TargetKind.STAND, row.row());
            playSound(false);
        });
        int lineW = w - 34;
        if (row.pending() != null) {
            int tagW = pendingWidth(row.pending());
            pendingTag(g, row.pending(), x + w, y + 12, true);
            lineW -= tagW + 6;
        }
        PageDraw.fitText(g, standLine(row), tx, y + 12, lineW, INK_SOFT);
        hit(x, y, w - 12, STAND_H, top, bottom, () -> select(TargetKind.STAND, row.row()));
    }

    /** The width {@link #pendingTag} takes with its quill, or 0 when nothing waits. */
    private int pendingWidth(@Nullable Pending pending) {
        if (pending == null) {
            return 0;
        }
        return OwState.defs().op(pending.opIndex()).map(op -> PageDraw.width(Component.translatable(
                "gui.rotp_twoh.page.pending", op.name(), OwText.price(pending.cost()))) + 9).orElse(0);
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
        // an erased player (the v2 wire's ERASED row): his price restores his truth, and the times are his erasure's
        boolean erased = row.category() == DeadCategory.ERASED;
        if (row.pending() != null) {
            pendingTag(g, row.pending(), x + w, y + 2, true);
        }
        else {
            Component price = Component.translatable(erased ? "gui.rotp_twoh.page.restore_price"
                    : "gui.rotp_twoh.page.revive_price", OwText.price(row.price()));
            PageDraw.textRight(g, price, x + w, y + 2, blocked ? INK_FAINT : row.price() > page.souls() ? ERROR : INK);
        }
        long now = minecraft.level != null ? minecraft.level.getGameTime() : 0;
        Object[] ago = OwText.ago(OwText.secondsAgo(row.secondsAgo(), row.receivedAt(), now));
        Component when = Component.translatable("gui.rotp_twoh.page.ago." + ago[0], ago[1]);
        Component where = Component.translatable("gui.rotp_twoh.page.where", dimensionName(row.dimension()),
                row.pos().getX(), row.pos().getY(), row.pos().getZ());
        PageDraw.fitText(g, Component.translatable(erased ? "gui.rotp_twoh.page.erased_at" : "gui.rotp_twoh.page.died",
                when, where), tx, y + 12, w - 20 - 12, INK_SOFT);
        PageDraw.cross(g, x + w - 9, y + 12, hover(x + w - 10, y + 11, 10, 10));
        hit(x + w - 10, y + 11, 10, 10, top, bottom, () -> OwRequests.forget(page.nonce(), TargetKind.DEAD,
                row.row()));
        int ly = y + 22;
        if (blocked) {
            PageDraw.fitText(g, row.state().label(), tx, ly, w - 20, ERROR);
        }
        else if (erased) {
            // no record of his body (its icon and the line above already say erased): only what is still missing
            if (row.price() > page.souls()) {
                PageDraw.text(g, Component.translatable("gui.rotp_twoh.page.short",
                        OwText.souls(row.price() - page.souls())), tx, ly, ERROR);
            }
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

    private boolean favouritePassed() {
        List<MarkRow> rows = tickedRows();
        return rows.size() > 1 && rows.stream().anyMatch(MarkRow::favourite);
    }

    private void batchBar(GuiGraphics g, int x, int y, int w) {
        g.fill(x, y, x + w, y + 1, LINE_SOFT);
        PageDraw.text(g, Component.translatable("gui.rotp_twoh.page.batch.title", ticked.size()), x, y + 4, INK);
        if (favouritePassed()) {
            Component note = Component.translatable("gui.rotp_twoh.page.batch.fav_passed");
            int nx = x + w - PageDraw.width(note);
            PageDraw.star(g, nx - 11, y + 3, true);
            PageDraw.text(g, note, nx, y + 4, INK_SOFT);
        }
        int bx = x;
        int by = y + 15;
        Component forget = Component.translatable("gui.rotp_twoh.page.batch.forget");
        int bw = PageDraw.buttonWidth(forget, false);
        PageDraw.button(g, forget, bx, by, bw, 16, true, hover(bx, by, bw, 16), null);
        hit(bx, by, bw, 16, () -> {
            OwRequests.forgetRows(page.nonce(), rowsOf(ticked.targets(page.marks(), true)));
            ticked.clear();
            batchOp = -1;
            playSound(false);
        });
        bx += bw + 3;
        List<Integer> waiting = new ArrayList<>();
        for (MarkRow r : tickedRows()) {
            if (r.pending() != null) {
                waiting.add(r.row());
            }
        }
        Component clear = Component.translatable("gui.rotp_twoh.page.batch.clear_pending");
        bw = PageDraw.buttonWidth(clear, false);
        PageDraw.button(g, clear, bx, by, bw, 16, !waiting.isEmpty(), !waiting.isEmpty() && hover(bx, by, bw, 16), null);
        if (!waiting.isEmpty()) {
            hit(bx, by, bw, 16, () -> {
                OwRequests.clearRows(page.nonce(), waiting);
                playSound(false);
            });
        }
        int ix = x;
        for (OpDef op : batchOps()) {
            boolean on = op.index() == batchOp;
            PageDraw.iconFilter(g, op.icon(), 16, ix, y + 35, 19, on, hover(ix, y + 35, 19, 19));
            if (hover(ix, y + 35, 19, 19)) {
                tip(op.name());
            }
            hover.zone(g, ix, y + 35, 19, 19, opNote(op, true));
            hit(ix, y + 35, 19, 19, () -> {
                batchOp = on ? -1 : op.index();
                batchMagnitude = initial(op);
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
            queueColumn(g);
            return;
        }
        int x = layout.rightX();
        int w = layout.rightW();
        int y = layout.top();
        g.blitSprite(op.icon(), x, y, 16, 16);
        PageDraw.bold(g, Component.translatable("gui.rotp_twoh.page.batch.detail", op.name()), x + 20, y + 4, w - 20,
                INK);
        y += 20;
        List<MarkRow> rows = tickedRows();
        boolean several = rows.size() > 1;
        if (op.magnitude() != null) {
            OwModel.Magnitude mag = op.magnitude();
            Component unit = Component.translatable("overwrite.rotp_twoh.unit." + mag.unit());
            PageDraw.text(g, unit, x, y + 5, INK_SOFT);
            int sx = x + Math.max(28, PageDraw.width(unit) + 6);
            magnitudeSlider(g, mag, sx, y, x + w - sx, batchMagnitude, true);
            y += 22;
        }
        PageDraw.fold(g, x, y, w, Component.translatable("gui.rotp_twoh.page.batch.targets"), rows.size(), true);
        y += 12;
        List<BatchTotals.Entry> entries = new ArrayList<>();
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
            if (at + BATCH_ROW_H > listTop && at < listBottom) {
                PageDraw.typeIcon(g, r.type(), r.entityId(), x, at + 1, false);
                boolean skip = favPassed || state != StateCode.OK;
                PageDraw.fitText(g, r.name(), x + 20, at + 5, rowW - 20 - 70, skip ? INK_FAINT : INK);
                Component right = favPassed ? Component.translatable("gui.rotp_twoh.page.batch.fav_skip")
                        : state != StateCode.OK ? Component.translatable("gui.rotp_twoh.page.batch.skip", state.label())
                        : Component.literal(OwText.price(price));
                PageDraw.textRight(g, right, x + rowW, at + 5, favPassed ? INK_FAINT : state != StateCode.OK ? ERROR
                        : INK);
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
        PageDraw.fitText(g, Component.translatable("gui.rotp_twoh.page.batch.total", count, OwText.souls(total),
                OwText.souls(page.souls())), x, y, w, total > page.souls() ? ERROR : INK);
        y += 10;
        int ticks = BatchTotals.chargeTicks(OwPricing.chargeTicks(total));
        if (ticks > 0) {
            PageDraw.fitText(g, Component.translatable("gui.rotp_twoh.page.charge",
                    OwText.oneDecimal(ticks / 20.0)), x, y, w, INK_SOFT);
        }
        int by = layout.bottom() - 18;
        Component write = Component.translatable("gui.rotp_twoh.page.batch.write", count);
        int bw = Math.max(64, PageDraw.buttonWidth(write, false));
        boolean can = count > 0;
        PageDraw.button(g, write, x, by, bw, 18, can, can && hover(x, by, bw, 18), null);
        if (can) {
            double mag = batchMagnitude;
            int opIndex = op.index();
            hit(x, by, bw, 18, () -> {
                OwRequests.inscribeRows(page.nonce(), send, opIndex, mag, 0, false);
                batchOp = -1;
                playSound(false);
            });
        }
        Component cancel = Component.translatable("gui.rotp_twoh.page.cancel");
        int cw = Math.max(44, PageDraw.buttonWidth(cancel, false));
        PageDraw.button(g, cancel, x + bw + 3, by, cw, 18, true, hover(x + bw + 3, by, cw, 18), null);
        hit(x + bw + 3, by, cw, 18, () -> {
            batchOp = -1;
            playSound(false);
        });
    }

    // ---------------------------------------------------------------------------------------------- Waiting
    private void queueColumn(GuiGraphics g) {
        int x = layout.rightX();
        int w = layout.rightW();
        List<Assignment> queue = page.assignments();
        int y = layout.top();
        PageDraw.bold(g, Component.translatable("gui.rotp_twoh.page.waiting", queue.size()), x, y + 2, w, INK);
        y += 15;
        int footer = 34;
        int listTop = y;
        int listBottom = layout.bottom() - footer;
        int rowW = w - PaperScroll.BAR_W - 3;
        g.enableScissor(x - PageDraw.POINTER_ROOM, listTop, x + w, listBottom);
        int at = listTop - queueScroll.offset();
        if (queue.isEmpty()) {
            PageDraw.wrap(g, Component.translatable("gui.rotp_twoh.page.waiting.none"), x, at, rowW, INK_SOFT,
                    Integer.MAX_VALUE);
        }
        for (int i = 0; i < queue.size(); i++) {
            if (at + QUEUE_H > listTop && at < listBottom) {
                queueRow(g, queue.get(i), i, x, at, rowW, listTop, listBottom);
            }
            at += QUEUE_H;
        }
        g.disableScissor();
        list(g, queueScroll, x - 2, listTop, x + w - PaperScroll.BAR_W, listBottom, Math.max(1, queue.size()) * QUEUE_H,
                QUEUE_H);
        y = listBottom + 4;
        long total = page.waitingTotal();
        PageDraw.fitText(g, Component.translatable("gui.rotp_twoh.page.total", OwText.souls(total),
                OwText.souls(page.souls())), x, y, w, total > page.souls() ? ERROR : INK);
        int ticks = OwPricing.chargeTicks(total);
        if (!queue.isEmpty() && ticks > 0) {
            PageDraw.text(g, Component.translatable("gui.rotp_twoh.page.charge", OwText.oneDecimal(ticks / 20.0)), x,
                    y + 11, INK_SOFT);
        }
        Component clear = Component.translatable("gui.rotp_twoh.page.clear_all");
        int bw = PageDraw.buttonWidth(clear, false);
        boolean can = !queue.isEmpty();
        PageDraw.button(g, clear, x + w - bw, y + 4, bw, 16, can, can && hover(x + w - bw, y + 4, bw, 16), null);
        if (can) {
            hit(x + w - bw, y + 4, bw, 16, this::clearAll);
        }
    }

    private void queueRow(GuiGraphics g, Assignment a, int i, int x, int y, int w, int top, int bottom) {
        PageDraw.rowBack(g, x - 2, y, w + 2, QUEUE_H - 2, false, hover(x, y, w, QUEUE_H - 2));
        PageDraw.text(g, (i + 1) + ".", x, y + 6, INK_SOFT);
        int entity = a.target() == TargetKind.MARK ? page.mark(a.row()).map(MarkRow::entityId).orElse(-1) : -1;
        if (a.target() == TargetKind.MARK) {
            page.mark(a.row()).ifPresent(m -> PageDraw.typeIcon(g, m.type(), entity, x + 12, y + 2, false));
        }
        else if (a.target() == TargetKind.DEAD) {
            page.deadRow(a.row()).ifPresent(d -> PageDraw.typeIcon(g, d.type(), -1, x + 12, y + 2, true));
        }
        else if (a.target() == TargetKind.STAND && page.stand(a.row()).isPresent()) {
            StandRow s = page.stand(a.row()).get();
            StandIcons.draw(g, s.standId(), x + 12, y + 2, 16, s.out() ? 0xFFFFFFFF : RECALLED_TINT);
        }
        else if (worldRule(a) != null) {
            g.blitSprite(worldRule(a).icon(), x + 12, y + 2, 16, 16);
        }
        else {
            g.blitSprite(PageDraw.INSCRIBE, x + 16, y + 6, 7, 7);
        }
        WorldModel.RuleDef rule = worldRule(a);
        if (rule != null) {
            // H1-D14: a world rule waits under its own name, where and how, as the World tab's zone rows read
            WorldModel.Order o = a.world();
            PageDraw.fitText(g, rule.nameWith(o), x + 32, y + 1, w - 32 - 34, INK);
            PageDraw.fitText(g, Component.translatable("gui.rotp_twoh.world.zone_line",
                    Component.translatable("gui.rotp_twoh.world.owner.you"),
                    WorldModel.scopeLabel(o.scope(), o.radius(), null, true), o.form().label()), x + 32, y + 11,
                    w - 32 - 34, INK_SOFT);
        }
        else {
            PageDraw.fitText(g, queueName(a), x + 32, y + 1, w - 32 - 34, INK);
            OwState.defs().op(a.opIndex()).ifPresent(op -> {
                int nw = Math.min(70, PageDraw.width(op.name()));
                PageDraw.fitText(g, op.name(), x + 32, y + 11, 70, INK_SOFT);
                g.blitSprite(op.kind().sprite(), x + 32 + nw + 4, y + 12, 7, 7);
            });
        }
        PageDraw.textRight(g, Component.literal(OwText.price(a.cost())), x + w, y + 6, INK);
        hit(x, y, w, QUEUE_H - 2, top, bottom, () -> select(a.target(), a.row()));
    }

    /** The world rule a waiting assignment writes, as the catalogue knows it; null for any other. */
    @Nullable
    private static WorldModel.RuleDef worldRule(Assignment a) {
        return a.world() != null ? WorldModel.def(a.world().ruleIndex()) : null;
    }

    /**
     * A waiting assignment's target name; a restore of a zone, which the server sends nameless, takes the zone's rule
     * (H1-D14).
     */
    private static Component queueName(Assignment a) {
        if (a.target() == TargetKind.WORLD && a.row() >= 0 && Component.empty().equals(a.targetName())
                && OwState.defs().op(a.opIndex()).map(op -> "restore_truth".equals(op.id().getPath())).orElse(false)) {
            List<WorldModel.Zone> zones = WorldModel.view().zones();
            if (a.row() < zones.size()) {
                WorldModel.Zone zone = zones.get(a.row());
                WorldModel.RuleDef def = WorldModel.def(zone.ruleIndex());
                if (def != null) {
                    return def.nameWith(zone.optionIndex(), zone.integerValue());
                }
            }
        }
        return a.targetName();
    }

    /** One clear per assignment; the request limit paces them. */
    private void clearAll() {
        for (Assignment a : page.assignments()) {
            OwRequests.clear(page.nonce(), a.target(), a.row());
        }
        playSound(false);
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
                end = row.isEmpty() ? lost(g, x, start) : row.get().isTrace() ? traceTruth(g, row.get(), start)
                        : truth(g, row.get().name(), row.get().type(),
                        row.get().entityId(), Component.translatable(row.get().player() ? "gui.rotp_twoh.page.kind.player"
                                : "gui.rotp_twoh.page.kind.creature"), row.get().truth(), row.get().distance(),
                        TargetKind.MARK, row.get().row(), "gui.rotp_twoh.page.written_on_it", start, null);
            }
            case DEAD -> {
                Optional<DeadRow> row = page.deadRow(selRow);
                end = row.isEmpty() ? lost(g, x, start) : deadTruth(g, row.get(), start);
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
            default -> end = start + PageDraw.wrap(g, Component.translatable("gui.rotp_twoh.page.target.none"), x,
                    start + 4, layout.leftW() - 8, INK_SOFT, Integer.MAX_VALUE) + 4;
        }
        truthEnd(g, start, end);
    }

    private int lost(GuiGraphics g, int x, int y) {
        PageDraw.bold(g, Component.translatable("gui.rotp_twoh.page.target.lost"), x, y + 4, layout.leftW() - 8,
                INK_SOFT);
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
        y += PageDraw.band(g, x, y, w, Component.translatableWithFallback("gui.rotp_twoh.page.stand.lost",
                "This Stand is gone: its user lost it or took another one"), PaperKit.Glyph.WARNING, ERROR, null) + 4;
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
        PageDraw.text(g, Component.translatableWithFallback("gui.rotp_twoh.page.stat.user", "User"), x, y, INK_SOFT);
        PageDraw.fitText(g, row.userName(), x + 58, y, w - 58, INK);
        y += 11;
        PageDraw.text(g, Component.translatableWithFallback("gui.rotp_twoh.page.stat.resolve", "Resolve"), x, y,
                INK_SOFT);
        PageDraw.text(g, StandOps.erased(row, OwState.defs()::op) ? Component.literal("—")
                : Component.translatableWithFallback("gui.rotp_twoh.page.stand.resolve", "%s / %s",
                row.resolveLevel(), row.maxResolveLevel()), x + 58, y, INK);
        y += 11;
        PageDraw.text(g, Component.translatableWithFallback("gui.rotp_twoh.page.stat.state", "State"), x, y, INK_SOFT);
        PageDraw.text(g, standState(row), x + 58, y, row.out() ? INK : INK_SOFT);
        y += 15;
        return writtenStates(g, row.states(), TargetKind.STAND, row.row(), x, y, w, "gui.rotp_twoh.page.written_on_it");
    }

    /** The big icon and the name: a Stand's own head where there is one, else the creature's. */
    private void head(GuiGraphics g, ResourceLocation type, int entityId, boolean faded, @Nullable ResourceLocation stand,
            Component name, Component kindLine, int x, int y, int w) {
        if (stand == null || !StandIcons.draw(g, stand, x, y, 32)) {
            g.pose().pushPose();
            g.pose().translate(x, y, 0);
            g.pose().scale(2F, 2F, 1F);
            PageDraw.typeIcon(g, type, entityId, 0, 0, faded);
            g.pose().popPose();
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
        y = statRow(g, x, y, w, "health", null, t);
        y = statRow(g, x, y, w, "armor", t.armor(), t);
        y = statRow(g, x, y, w, "attack", t.attack(), t);
        y = statRow(g, x, y, w, "speed", t.speed(), t);
        if (distance >= 0) {
            PageDraw.text(g, Component.translatable("gui.rotp_twoh.page.stat.distance"), x, y, INK_SOFT);
            PageDraw.text(g, Component.translatable("gui.rotp_twoh.page.dist", Math.round(distance)), x + 58, y, INK);
            y += 11;
        }
        if (t.soulValue() >= 0) {
            PageDraw.text(g, Component.translatable("gui.rotp_twoh.page.stat.soul"), x, y, INK_SOFT);
            PageDraw.text(g, OwText.souls(t.soulValue()), x + 58, y, INK);
            y += 11;
        }
        PageDraw.text(g, Component.translatable("gui.rotp_twoh.page.stat.stand"), x, y, INK_SOFT);
        ResourceLocation standId = stand != null ? stand : StandIcons.byName(t.stand());
        int sx = x + 58;
        if (t.stand() != null && StandIcons.draw(g, standId, sx, y - 2, 12)) {
            sx += 14;
        }
        PageDraw.fitText(g, t.stand() != null ? t.stand() : Component.literal("—"), sx, y, x + w - sx, INK);
        y += 11;
        if (t.owner() != null) {
            PageDraw.text(g, Component.translatable("gui.rotp_twoh.page.stat.owner"), x, y, INK_SOFT);
            PageDraw.fitText(g, t.owner(), x + 58, y, w - 58, INK);
            y += 11;
        }
        PageDraw.text(g, Component.translatable("gui.rotp_twoh.page.stat.effects"), x, y, INK_SOFT);
        if (t.effects().isEmpty()) {
            PageDraw.text(g, Component.translatable("gui.rotp_twoh.page.none"), x + 58, y, INK);
        }
        int ex = x + 58;
        for (OwModel.EffectView e : t.effects()) {
            if (ex + 9 > x + w) {
                break;
            }
            PageDraw.effect(g, e, ex, y - 1);
            ex += 10;
        }
        y += 15;
        return writtenStates(g, t, kind, row, x, y, w, statesHeading);
    }

    private int statRow(GuiGraphics g, int x, int y, int w, String key, @Nullable Float value, Truth t) {
        if (value != null && Float.isNaN(value)) {
            return y;
        }
        PageDraw.text(g, Component.translatable("gui.rotp_twoh.page.stat." + key), x, y, INK_SOFT);
        if (value == null) {
            if (Float.isNaN(t.maxHealth())) {
                return y;
            }
            PageDraw.health(g, x + 58, y + 2, Math.min(60, w - 58 - 40), t.health(), t.maxHealth());
            PageDraw.text(g, Math.round(t.health()) + "/" + Math.round(t.maxHealth()), x + 58 + Math.min(60,
                    w - 58 - 40) + 4, y, INK_SOFT);
        }
        else {
            PageDraw.text(g, trim(value), x + 58, y, INK);
        }
        return y + 11;
    }

    private static String trim(float v) {
        return v == Math.rint(v) ? Long.toString((long) v) : String.format(java.util.Locale.ROOT, "%.2f", v);
    }

    private int writtenStates(GuiGraphics g, Truth t, TargetKind kind, int row, int x, int y, int w, String headingKey) {
        return writtenStates(g, t.states(), kind, row, x, y, w, headingKey);
    }

    /**
     * The states written on this target, each with its restore button showing its price (a quarter of the original):
     * restore_truth with the record's index in the operation (recordIndex). A record the server gives no restore price
     * for (-1) shows the button greyed and says it cannot be restored now; only one TWOH exists, so the words never
     * name another writer (owner, 2026-11-26).
     */
    private int writtenStates(GuiGraphics g, List<StateRecord> states, TargetKind kind, int row, int x, int y, int w,
            String headingKey) {
        PageDraw.fold(g, x, y, w, Component.translatable(headingKey), states.size(), true);
        y += 14;
        OpDef restore = restoreOp();
        int top = layout.top();
        int bottom = layout.bottom();
        for (StateRecord record : states) {
            OpDef op = OwState.defs().op(record.opIndex()).orElse(null);
            if (op != null) {
                g.blitSprite(op.icon(), x, y + 1, 16, 16);
            }
            Component tag = Component.translatable("gui.rotp_twoh.page.restore_price",
                    OwText.price(record.restorePrice()));
            int bw = PageDraw.buttonWidth(tag, false);
            int labelW = w - 24 - bw;
            if (record.realmBound()) {
                // written inside his Heaven (StateRow.realmBound): the realm's mark after the name, why in its tooltip
                labelW -= 12;
                int lw = Math.min(labelW, PageDraw.width(record.label()));
                g.blitSprite(REALM_BOUND, x + 20 + lw + 3, y + 4, 9, 9);
                if (y + 18 > top && y < bottom) {
                    hover.zone(g, x + 20, y + 1, lw + 12, 16, Component.translatableWithFallback(
                            "gui.rotp_twoh.page.state.realm_bound", "Ends when it leaves this Heaven"));
                }
            }
            int left = StateTimes.secondsLeft(record.expiresAt(), gameTime());
            // a record with an end shows what is left of it (main's R9: StateRow.expiresGameTime)
            Component label = left >= 0 ? Component.translatableWithFallback("gui.rotp_twoh.page.state.left",
                    "%1$s · %2$s s left", record.label(), left) : record.label();
            PageDraw.fitText(g, label, x + 20, y + 5, labelW, INK);
            boolean quoted = record.restorePrice() >= 0;
            boolean can = restore != null && quoted;
            boolean over = hover(x + w - bw, y, bw, 18) && y + 18 > top && y < bottom;
            PageDraw.button(g, tag, x + w - bw, y, bw, 18, can, can && over, null);
            if (can) {
                hit(x + w - bw, y, bw, 18, top, bottom, () -> {
                    OwRequests.inscribe(page.nonce(), kind, row, restore.index(), 0, -1, false, record.recordIndex());
                    playSound(false);
                });
            }
            else if (!quoted && over) {
                hover.zone(g, x + w - bw, y, bw, 18, Component.translatableWithFallback(
                        "gui.rotp_twoh.page.restore.unquoted", "Cannot be restored now"));
            }
            y += 21;
        }
        return y + 4;
    }

    @Nullable
    private static OpDef restoreOp() {
        for (OpDef op : OwState.defs().ops()) {
            if ("restore_truth".equals(op.id().getPath())) {
                return op;
            }
        }
        return null;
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
        int vx = x + Math.max(PageDraw.width(back), 58) + 4;
        PageDraw.text(g, back, x, y, INK_SOFT);
        PageDraw.health(g, vx, y + 2, 50, rec.health(), rec.maxHealth());
        PageDraw.text(g, Math.round(rec.health()) + "/" + Math.round(rec.maxHealth()), vx + 54, y, INK_SOFT);
        y += 11;
        PageDraw.text(g, Component.translatable("gui.rotp_twoh.page.stat.effects"), x, y, INK_SOFT);
        int ex = vx;
        if (rec.effects().isEmpty()) {
            PageDraw.text(g, Component.translatable("gui.rotp_twoh.page.none"), vx, y, INK);
        }
        for (OwModel.EffectView e : rec.effects()) {
            PageDraw.effect(g, e, ex, y - 1);
            ex += 10;
        }
        y += 11;
        PageDraw.text(g, Component.translatable("gui.rotp_twoh.page.stat.stand"), x, y, INK_SOFT);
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

    private int traceTruth(GuiGraphics g, MarkRow row, int y0) {
        int x = layout.leftX();
        int w = layout.leftW() - PaperScroll.BAR_W - 3;
        head(g, row.type(), -1, true, null, row.name(), Component.translatable("gui.rotp_twoh.page.trace.kind"), x,
                y0 + 2, w);
        int y = y0 + 40;
        PageDraw.text(g, Component.translatable("gui.rotp_twoh.page.trace.where"), x, y, INK_SOFT);
        PageDraw.fitText(g, dimensionName(row.trace().dimension()), x + 58, y, w - 58, INK);
        y += 11;
        long left = TraceRows.secondsLeft(row.trace(), gameTime());
        PageDraw.text(g, Component.translatable("gui.rotp_twoh.page.trace.left"), x, y, INK_SOFT);
        PageDraw.text(g, TraceRows.clock(left), x + 58, y, left <= 10 ? ERROR : INK);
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
        Component reach = !row.present() ? Component.translatable("gui.rotp_twoh.page.crosshair.gone")
                : row.inReach() ? Component.translatable("gui.rotp_twoh.page.crosshair.reach",
                        OwText.oneDecimal(row.distance()), OwText.oneDecimal(row.reach()))
                : Component.translatable("gui.rotp_twoh.page.crosshair.out", OwText.oneDecimal(row.distance()),
                        OwText.oneDecimal(row.reach()));
        y += PageDraw.wrap(g, reach, x, y, w, row.present() && !row.inReach() ? ERROR : INK, Integer.MAX_VALUE) + 2;
        if (hasFront(row)) {
            y = frontChoice(g, row, x, y, w);
        }
        y += 6;
        return writtenStates(g, row.truth(), TargetKind.CROSSHAIR, -1, x, y, w, "gui.rotp_twoh.page.written_on_it");
    }

    /** A block or fluid the page locked has a face, and the empty space in front of it is a target too (brief 5.1a). */
    private static boolean hasFront(@Nullable CrosshairRow row) {
        return row != null && row.present() && row.pos() != null && row.kind() != OwCodes.CrosshairKind.ENTITY;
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
        y += 18;
        if (row.frontPending() != null) {
            pendingTag(g, row.frontPending(), x, y, false);
            y += 11;
        }
        return y;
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
    /** The stack in the main or the off hand (frontend brief 5.1, 5.2): its facts, its grants, the editor's door. */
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
                    selOp = -1;
                    group = null;
                    picking = false;
                    picker.hideFields();
                    closeAttrPicker();
                    playSound(false);
                }
            });
            bx += bw + 2;
        }
        y += 22;
        OwItems.Held held = OwItems.held(heldOff);
        if (held == null) {
            y += PageDraw.wrap(g, Component.translatable("gui.rotp_twoh.page.held.none"), x, y, w, INK_SOFT,
                    Integer.MAX_VALUE) + 4;
            truthEnd(g, start, y);
            return;
        }
        ItemStack stack = net.minecraft.core.registries.BuiltInRegistries.ITEM.getOptional(held.item())
                .map(ItemStack::new).orElse(ItemStack.EMPTY);
        g.pose().pushPose();
        g.pose().translate(x, y, 0);
        g.pose().scale(2F, 2F, 1F);
        g.renderItem(stack, 0, 0);
        g.pose().popPose();
        PageDraw.bold(g, held.name(), x + 38, y + 6, w - 38, INK);
        PageDraw.fitText(g, Component.translatable("gui.rotp_twoh.page.held.line", held.count(),
                Component.translatable("gui.rotp_twoh.page.rarity." + held.rarity().toLowerCase(java.util.Locale.ROOT))),
                x + 38, y + 18, w - 38, INK_SOFT);
        y += 38;
        if (held.maxDamage() > 0) {
            PageDraw.text(g, Component.translatable("gui.rotp_twoh.page.stat.durability"), x, y, INK_SOFT);
            int now = held.maxDamage() - held.damage();
            PageDraw.health(g, x + 58, y + 2, Math.min(60, w - 58 - 40), now, held.maxDamage());
            PageDraw.text(g, now + "/" + held.maxDamage(), x + 58 + Math.min(60, w - 58 - 40) + 4, y, INK_SOFT);
            y += 11;
        }
        if (held.scarcity() >= 0) {
            PageDraw.text(g, Component.translatable("gui.rotp_twoh.page.stat.scarcity"), x, y, INK_SOFT);
            PageDraw.fitText(g, Component.translatable("gui.rotp_twoh.form.scarcity", OwText.oneDecimal(held.scarcity()),
                    Component.translatable("gui.rotp_twoh.form.tier." + OwItems.tier(held.scarcity()))), x + 58, y,
                    w - 58, INK);
            y += 11;
        }
        PageDraw.text(g, Component.translatable("gui.rotp_twoh.page.stat.enchantments"), x, y, INK_SOFT);
        if (held.enchantments().isEmpty()) {
            PageDraw.text(g, Component.translatable("gui.rotp_twoh.page.none"), x + 58, y, INK);
            y += 11;
        }
        for (OwModel.EffectView e : held.enchantments()) {
            Component name = Component.translatable("enchantment." + e.effect().getNamespace() + "."
                    + e.effect().getPath()).append(" ").append(Component.translatableWithFallback(
                            "enchantment.level." + e.amplifier(), Integer.toString(e.amplifier())));
            PageDraw.fitText(g, name, x + 58, y, w - 58, INK);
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
            boolean off = heldOff;
            hit(x, y, ow, 18, layout.top(), layout.bottom(), () -> openEditor(off));
        }
        y += 22;
        truthEnd(g, start, y);
    }

    // ---------------------------------------------------------------------------------------------- operations
    /** The race group's targets (ADDENDUM-57): a marked creature or player, and the reader himself. */
    private boolean raceTarget(TargetKind kind, int row) {
        return kind == TargetKind.SELF || kind == TargetKind.MARK && page.mark(row).isPresent();
    }

    /** The race group is on the right page now and takes the input. */
    private boolean raceOn() {
        return raceGroup && !picking && !attrPicking && (tab == Tab.SELF || tab == Tab.TARGET && raceTarget(selKind, selRow));
    }

    /** Whether the page shows the race group now, where a refusal of the race write is told (RaceFeedback). */
    public boolean showsRace() {
        return raceOn();
    }

    private int targetBits(TargetKind kind, int row) {
        return switch (kind) {
            case MARK -> page.mark(row).map(m -> m.player() ? OwModel.T_PLAYER | OwModel.T_LIVING
                    : OwModel.T_LIVING).orElse(0);
            case DEAD -> OwModel.T_DEAD;
            case SELF -> OwModel.T_SELF;
            case HELD -> OwModel.T_ITEM;
            case CROSSHAIR -> page.crosshair() == null ? 0 : switch (page.crosshair().kind()) {
                case BLOCK -> OwModel.T_BLOCK;
                case FLUID -> OwModel.T_FLUID;
                case ENTITY -> OwModel.T_OBJECT;
            };
            case CROSSHAIR_FRONT -> hasFront(page.crosshair()) ? OwModel.T_FRONT : 0;
            case STAND -> page.stand(row).isPresent() ? OwModel.T_STAND : 0;
            default -> 0;
        };
    }

    private static boolean isRestore(OpDef op) {
        return "restore_truth".equals(op.id().getPath());
    }

    /**
     * Whether the operation list offers {@code op} on this target: it fits, a trace allows it, and on a Stand row it is
     * not the restore (a Stand's records are restored one by one from what is written on it). The space in front of
     * the crosshair takes the form change too: an item or a block made there from nothing (Arm v5, CROSSHAIR_FRONT).
     */
    private boolean offered(OpDef op, int bits, TargetKind kind, int row) {
        if (kind == TargetKind.CROSSHAIR_FRONT && isForm(op)) {
            return bits != 0;
        }
        return op.fits(bits) && traceAllows(kind, row, op) && !(kind == TargetKind.STAND && isRestore(op))
                && (kind != TargetKind.STAND
                        || page.stand(row).map(s -> StandOps.offers(op, s, OwState.defs()::op)).orElse(true));
    }

    /** A state's note: its fixed duration when its limits give one (a seal), never "no time limit" then. */
    private static Component kindNote(OpDef op) {
        int seconds = op.kind() == OwCodes.Kind.STATE ? StateTimes.opSeconds(op.id(), CorpseLimitText.values(op.id())) : -1;
        return seconds > 0 ? Component.translatableWithFallback("gui.rotp_twoh.page.state.lasts", "lasts %s s", seconds)
                : op.kind().note();
    }

    /** The amount the detail offers: the awakening's levels on its Stand row, any other operation's own. */
    @Nullable
    private OwModel.Magnitude range(OpDef op, TargetKind kind, int row) {
        if (IndividualTime.is(op)) {
            IndividualTime.Range r = timeRange(kind, row);
            return r == null ? null : new OwModel.Magnitude(r.freeze() ? 0 : r.min(), r.max(), IndividualTime.STEP,
                    IndividualTime.snap(r, 1), "multiplier");
        }
        if (AttrUi.family(op)) {
            OwModel.Magnitude own = AttrUi.range(op, option, attrCatalogue(kind, row));
            if (own != null) {
                return own;
            }
        }
        return StandOps.range(op, kind == TargetKind.STAND ? page.stand(row).orElse(null) : null);
    }

    /** What a form change on this target starts from; null for a target it cannot change. */
    @Nullable
    private FormVariants.Source sourceOf(TargetKind kind, int row) {
        boolean player = kind == TargetKind.MARK && page.mark(row).map(MarkRow::player).orElse(false);
        CrosshairRow cross = page.crosshair();
        return FormVariants.source(kind, player, cross != null ? cross.kind() : null);
    }

    private static boolean isForm(OpDef op) {
        return "form".equals(op.id().getPath());
    }

    /** The variants every use of the operation on this target has: a form change's by its source; none otherwise. */
    private List<String> variants(OpDef op, TargetKind kind, int row) {
        FormVariants.Source source = isForm(op) ? sourceOf(kind, row) : null;
        return source != null ? FormVariants.mandatory(source) : List.of();
    }

    @Nullable
    private CorpseCaps.Need corpseLock(OpDef op, TargetKind kind, int row) {
        return CorpseCaps.lock(CorpseCaps.of(op.id()), CorpsePower.mask(), variants(op, kind, row));
    }

    private boolean targetExists(TargetKind kind, int row) {
        return switch (kind) {
            case MARK -> page.mark(row).isPresent();
            case DEAD -> page.deadRow(row).isPresent();
            case CROSSHAIR -> page.crosshair() != null && page.crosshair().present();
            case CROSSHAIR_FRONT -> hasFront(page.crosshair());
            case SELF -> true;
            case HELD -> OwItems.held(row == 1) != null;
            case STAND -> page.stand(row).isPresent();
            default -> false;
        };
    }

    @Nullable
    private Pending pendingOn(TargetKind kind, int row) {
        return switch (kind) {
            case MARK -> page.mark(row).map(MarkRow::pending).orElse(null);
            case DEAD -> page.deadRow(row).map(DeadRow::pending).orElse(null);
            case CROSSHAIR -> page.crosshair() != null ? page.crosshair().pending() : null;
            case CROSSHAIR_FRONT -> page.crosshair() != null ? page.crosshair().frontPending() : null;
            case HELD -> OwItems.held(row == 1) != null ? OwItems.held(row == 1).pending() : null;
            case STAND -> page.stand(row).map(StandRow::pending).orElse(null);
            case SELF -> page.assignments().stream().filter(a -> a.target() == TargetKind.SELF).findFirst()
                    .map(a -> new Pending(a.opIndex(), a.cost())).orElse(null);
            default -> null;
        };
    }

    private OwPricing.Query query(OpDef op, TargetKind kind, int row, double mag, int opt) {
        return query(op, kind, row, mag, opt, 0);
    }

    private OwPricing.Query query(OpDef op, TargetKind kind, int row, double mag, int opt, int shapeIndex) {
        // a position operation is priced with the destination it would be written with (audit C9)
        return new OwPricing.Query(op, kind, row, mag, opt, false, -1, shapeIndex, positions.input(op, kind),
                positions.secondRow(op, kind));
    }

    @Nullable
    private MarkRow traceRowOf(TargetKind kind, int row) {
        return kind == TargetKind.MARK ? page.mark(row).filter(MarkRow::isTrace).orElse(null) : null;
    }

    private boolean traceAllows(TargetKind kind, int row, OpDef op) {
        return traceRowOf(kind, row) == null || TraceRows.allows(op.id().getPath());
    }

    /** A preview's price: on a trace the summon's price as the server quoted it, else the shared price code's. */
    private long price(OwPricing.Query q) {
        MarkRow trace = traceRowOf(q.target(), q.row());
        return trace != null ? trace.trace().summonPrice() : OwPricing.price(q);
    }

    private void opsColumn(GuiGraphics g, TargetKind kind, int row) {
        if (picking) {
            List<FormattedCharSequence> tip = picker.render(g, layout, mouseX, mouseY, minecraft.getTimer()
                    .getGameTimeDeltaPartialTick(false));
            if (tip != null) {
                tooltip = tip;
            }
            return;
        }
        if (attrPicking) {
            attrPicker.render(g, layout, mouseX, mouseY, minecraft.getTimer().getGameTimeDeltaPartialTick(false));
            return;
        }
        int x = layout.rightX();
        int w = layout.rightW();
        int bits = targetBits(kind, row);
        if (kind == TargetKind.NONE) {
            return;
        }
        if (bits == 0 || !targetExists(kind, row)) {
            PageDraw.wrap(g, Component.translatable("gui.rotp_twoh.page.target.lost"), x, layout.top() + 4, w, INK_SOFT,
                    layout.bottom());
            return;
        }
        List<Group> groups = new ArrayList<>();
        for (OpDef op : OwState.defs().ops()) {
            if (offered(op, bits, kind, row) && !groups.contains(op.group())) {
                groups.add(op.group());
            }
        }
        groups.sort(null);
        // ADDENDUM-57: the race group after the server's groups, for a marked creature or the reader himself
        boolean raceOffered = raceTarget(kind, row);
        if (groups.isEmpty() && !raceOffered) {
            PageDraw.wrap(g, Component.translatable("gui.rotp_twoh.page.ops.none"), x, layout.top() + 4, w, INK_SOFT,
                    layout.bottom());
            return;
        }
        boolean raceShown = raceOffered && (raceGroup || groups.isEmpty());
        if (!raceShown && (group == null || !groups.contains(group))) {
            group = groups.get(0);
        }
        int y = layout.top();
        int gx = x;
        for (Group each : groups) {
            boolean on = !raceShown && each == group;
            boolean over = hover(gx, y, 18, 18);
            PageDraw.iconFilter(g, each.sprite(), 9, gx, y, 18, on, over);
            if (over) {
                tip(each.label());
            }
            Group target = each;
            hit(gx, y, 18, 18, () -> {
                group = target;
                raceGroup = false;
                selOp = -1;
                opsScroll.home();
                pinning = false;
                playSound(false);
            });
            gx += 20;
        }
        if (raceOffered) {
            boolean over = hover(gx, y, 18, 18);
            PageDraw.iconFilter(g, RACE_GROUP, 9, gx, y, 18, raceShown, over);
            if (over) {
                tip(Component.translatable("overwrite.rotp_twoh.group.race"));
            }
            hit(gx, y, 18, 18, () -> {
                raceGroup = true;
                selOp = -1;
                pinning = false;
                playSound(false);
            });
            gx += 20;
        }
        PageDraw.fitText(g, raceShown ? Component.translatable("overwrite.rotp_twoh.group.race") : group.label(),
                gx + 4, y + 5, x + w - gx - 4, INK);
        y += 22;
        if (raceShown) {
            List<FormattedCharSequence> raceTip = race.render(g, x, y, w, layout.bottom(), mouseX, mouseY);
            if (raceTip != null) {
                tooltip = raceTip;
            }
            return;
        }
        List<OpDef> ops = new ArrayList<>();
        for (OpDef op : OwState.defs().ops()) {
            if (op.group() == group && offered(op, bits, kind, row)) {
                ops.add(op);
            }
        }
        OpDef selected = OwState.defs().op(selOp).filter(ops::contains).orElse(null);
        int detailTop = selected != null ? Math.max(y + 2 * OP_H, layout.bottom() - detailHeight(selected, w)) : 0;
        int listTop = y;
        int listBottom = selected != null ? detailTop - 4 : layout.bottom();
        int rowW = w - PaperScroll.BAR_W - 3;
        int[] heights = new int[ops.size()];
        int total = 0;
        int chosenTop = -1;
        int chosenH = 0;
        for (int i = 0; i < ops.size(); i++) {
            heights[i] = opRowHeight(ops.get(i), kind, row, rowW);
            if (ops.get(i) == selected) {
                chosenTop = total;
                chosenH = heights[i];
            }
            total += heights[i];
        }
        // the chosen row whole in view, also when its detail grows and the list's room shrinks under it
        opsScroll.layout(listTop, listBottom - listTop, total);
        opsScroll.keepInView(selected != null ? selected.index() : null, chosenTop, chosenH);
        g.enableScissor(x - PageDraw.POINTER_ROOM, listTop, x + w, listBottom);
        int at = listTop - opsScroll.offset();
        for (int i = 0; i < ops.size(); i++) {
            OpDef op = ops.get(i);
            int h = heights[i];
            if (at + h > listTop && at < listBottom) {
                if (at >= listTop - 1) {
                    shownOps.add(op);
                }
                opRow(g, op, kind, row, x, at, rowW, h, op == selected, listTop, listBottom);
            }
            at += h;
        }
        g.disableScissor();
        list(g, opsScroll, x - 2, listTop, x + w - PaperScroll.BAR_W, listBottom, total, OP_H);
        if (selected != null) {
            g.fill(x, detailTop - 2, x + w, detailTop - 1, LINE_SOFT);
            detail(g, selected, kind, row, x, detailTop + 2, w);
        }
    }

    /** What a row says under its name (a lock, a refusal, else what it does), its left edge offset, room and colour. */
    private record OpSecond(Component text, int dx, int room, int colour) {}

    @Nullable
    private OpSecond opSecond(OpDef op, TargetKind kind, int row, int w) {
        StateCode state = OwPricing.availability(query(op, kind, row, initial(op), 0));
        CorpseCaps.Need lock = corpseLock(op, kind, row);
        if (lock != null) {
            return new OpSecond(Component.translatable("gui.rotp_twoh.cap.needs_short", lock.who()), 31, w - 31,
                    INK_SOFT);
        }
        if (state != StateCode.OK) {
            return new OpSecond(state.label(), 20, w - 20, ERROR);
        }
        Component desc = op.desc();
        return desc.getString().isBlank() ? null : new OpSecond(desc, 20, w - 20 - 12, INK_SOFT);
    }

    /**
     * An operation's hover window: what it does when the row shows a lock or a refusal instead, every limit the Saint's
     * Corpse sets with all its steps, and its own note ({@code .tip}) when it has one.
     */
    private List<Component> opNote(OpDef op, boolean withDesc) {
        List<Component> out = new ArrayList<>();
        if (withDesc) {
            out.add(op.desc());
        }
        if (IndividualTime.is(op)) {
            // the rates and how long they last differ by whom they are written on: this target's, step by step
            out.addAll(IndividualTime.window(IndividualTime.ladder(CorpseLimitText.limits(IndividualTime.ID)),
                    timeWho(currentKind(), currentRow()), CorpsePower.mask()));
        }
        else {
            for (CorpseCaps.Cap cap : CorpseCaps.of(limitOf(op)).caps()) {
                out.add(limitLine(cap));
            }
        }
        out.add(Component.translatableWithFallback(op.key() + ".tip", ""));
        return out;
    }

    /**
     * Where an operation's limits are filed: for a number attribute the chosen attribute's own (a game attribute's
     * under its operation), the registry default while none is chosen; any other operation's under its id.
     */
    private ResourceLocation limitOf(OpDef op) {
        if (AttrUi.attribute(op) && !AttrUi.toggle(op)) {
            ResourceLocation attr = op.index() == selOp ? AttrUi.attributeAt(op, option) : null;
            return attr != null ? AttrUi.limitId(attr, CorpseLimitText.filed()) : AttrUi.DEFAULT_LIMIT;
        }
        return op.id();
    }

    /** One line under the name, or two when it does not fit in one: never an ellipsis. */
    private int opRowHeight(OpDef op, TargetKind kind, int row, int w) {
        OpSecond second = opSecond(op, kind, row, w);
        return second != null && PageDraw.wrapHeight(second.text(), second.room()) > 10 ? OP_H2 : OP_H;
    }

    private void opRow(GuiGraphics g, OpDef op, TargetKind kind, int row, int x, int y, int w, int h, boolean selected,
            int top, int bottom) {
        StateCode state = OwPricing.availability(query(op, kind, row, initial(op), 0));
        CorpseCaps.Need lock = corpseLock(op, kind, row);
        boolean corpseLocked = lock != null;
        boolean usable = state == StateCode.OK && !corpseLocked;
        PageDraw.rowBack(g, x - 2, y, w + 2, h - 1, selected, hover(x, y, w, h - 1));
        g.blitSprite(op.icon(), x, y + 2, 16, 16);
        OpSecond under = opSecond(op, kind, row, w);
        boolean second = under != null;
        int ny = second ? y + 1 : y + 6;
        PageDraw.name(g, op.name(), x + 20, ny, w - 20 - 40, selected && usable, usable ? INK : INK_FAINT);
        if (corpseLocked) {
            // a threshold of the Saint's Corpse: greyed with the lock, and what it takes
            PaperKit.glyph(g, PaperKit.Glyph.LOCK, x + 20, y + 11, INK_SOFT);
        }
        underLines(g, under, x, y, h);
        if (usable) {
            long price = price(query(op, kind, row, initial(op), 0));
            Component shown = Component.literal(OwText.price(price));
            int ky = second ? y + 12 : y + 7;
            int px = second ? x + w : x + w - 10;
            PageDraw.textRight(g, shown, px, ny, price > page.souls() ? ERROR : INK);
            g.blitSprite(op.kind().sprite(), x + w - 7, ky, 7, 7);
            if (hover(x + w - 9, ky - 2, 9, 9)) {
                tip(op.kind().label(), op.kind().note());
            }
        }
        if (y + h > top && y < bottom) {
            hover.zone(g, x, y, w - 10, h - 1, opNote(op, !usable));
        }
        hit(x, y, w - 10, h - 1, top, bottom, () -> selectOp(op));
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

    /** A limit the Saint's Corpse sets: now, and every step that relaxes it. */
    private static Component limitLine(CorpseCaps.Cap cap) {
        return Component.translatable("gui.rotp_twoh.cap.limit",
                CorpseCaps.line(cap, CorpsePower.mask(), CorpseCaps.ALL_STEPS));
    }

    private static double initial(OpDef op) {
        return op.magnitude() != null ? op.magnitude().initial() : 0;
    }

    private void selectOp(OpDef op) {
        selOp = op.index();
        opsScroll.showChosenAgain();
        option = AttrUi.attribute(op) ? Math.max(0, AttrUi.optionOf(op, chosenAttr)) : 0;
        seeded = "";
        OwModel.Magnitude mag = range(op, currentKind(), currentRow());
        magnitude = mag != null ? mag.initial() : initial(op);
        shape = 0;
        pinning = false;
        playSound(false);
    }

    /**
     * The detail's height: the name (13), the target (11), the price (10) and charge (12) lines, room for a two-line
     * reason band (26) and the buttons (4 + 18); the amount slider (22), the option row (20) and the slot picker (30)
     * when there.
     */
    private int detailHeight(OpDef op, int w) {
        int h = 13 + 11 + 10 + 12 + 26 + 4 + 18;
        if (op.magnitude() != null) {
            h += 22;
        }
        if (OwRows.cycles(op, currentKind(), currentRow())) {
            h += 20;
        }
        if (AttrUi.family(op)) {
            h += attrHeight(op);
        }
        if (IndividualTime.is(op)) {
            h += timeHeight(currentKind(), currentRow());
        }
        if (BlockShapes.offered(op, TargetKind.CROSSHAIR)) {
            h += 18;
        }
        h += PositionPicker.height(op);
        if (pinning) {
            h += 30;
        }
        return h;
    }

    private void detail(GuiGraphics g, OpDef op, TargetKind kind, int row, int x, int top, int w) {
        int y = top;
        Component title = op.name();
        FormattedCharSequence shownTitle = PageDraw.fit(title.copy().withStyle(ChatFormatting.BOLD), w / 2);
        var heading = PageLayout.detailTitle(w, PageDraw.width(title), PageDraw.font().width(shownTitle));
        PageDraw.text(g, shownTitle, x, y, INK);
        PageDraw.kind(g, op.kind(), x + heading.iconOffset(), y, kindNote(op), heading.labelGap());
        y += 13;
        Component attrBlock = null;
        if (AttrUi.family(op)) {
            y = attrHead(g, op, kind, row, x, y, w);
            attrBlock = attrBlock(op, kind, row);
        }
        OwModel.Magnitude mag = range(op, kind, row);
        IndividualTime.Range time = IndividualTime.is(op) ? timeRange(kind, row) : null;
        if (IndividualTime.is(op) && time == null) {
            // nothing may be chosen before the server's limits have come
            attrBlock = Component.translatable("gui.rotp_twoh.individual_time.waiting");
        }
        if (time != null && mag != null) {
            magnitude = IndividualTime.snap(time, magnitude);
            int sx = x;
            if (timeWho(kind, row) == IndividualTime.Who.SELF) {
                Component unit = Component.translatable("overwrite.rotp_twoh.unit." + mag.unit());
                PageDraw.text(g, unit, x, y + 5, INK_SOFT);
                sx += Math.max(28, PageDraw.width(unit) + 6);
            }
            else {
                sx += stillChip(g, time, kind, row, x, y + 1) + 3;
            }
            magnitudeSlider(g, mag, sx, y, x + w - sx, magnitude, false);
            y += 22;
            y = timeLines(g, time, kind, row, x, y, w);
        }
        else if (mag != null) {
            // a Stand row's range can move under a kept choice (its level or maximum changed by a write)
            magnitude = mag.clamp(magnitude);
            if (AttrUi.toggle(op)) {
                toggleSwitch(g, op, x, y, w);
            }
            else {
                Component unit = Component.translatable("overwrite.rotp_twoh.unit." + mag.unit());
                PageDraw.text(g, unit, x, y + 5, INK_SOFT);
                int sx = x + Math.max(28, PageDraw.width(unit) + 6);
                sliderWords = attrWords(op);
                magnitudeSlider(g, mag, sx, y, x + w - sx, magnitude, false);
                sliderWords = null;
            }
            y += 22;
        }
        if (OwRows.cycles(op, kind, row)) {
            optionCycler(g, OwRows.choices(op, kind, row), x, y, w);
            y += 20;
        }
        boolean shapes = BlockShapes.offered(op, kind);
        if (shapes) {
            shapeChips(g, op, x, y, w);
            y += 18;
        }
        int destination = PositionPicker.height(op);
        if (destination > 0) {
            positions.draw(g, positionsUi, op, kind, row, page, x, y, w, mouseX, mouseY, partialTick);
            y += destination;
        }
        Component targetName = switch (kind) {
            case MARK -> page.mark(row).map(MarkRow::name).orElse(null);
            case DEAD -> page.deadRow(row).map(DeadRow::name).orElse(null);
            case CROSSHAIR -> page.crosshair() != null ? page.crosshair().name() : null;
            case CROSSHAIR_FRONT -> page.crosshair() != null ? Component.translatable(
                    "gui.rotp_twoh.page.crosshair.front_of", page.crosshair().name()) : null;
            case SELF -> Component.translatable("gui.rotp_twoh.page.self");
            case HELD -> OwItems.held(row == 1) != null ? OwItems.held(row == 1).name() : null;
            case STAND -> page.stand(row).map(StandRow::standName).orElse(null);
            default -> null;
        };
        if (targetName != null) {
            PageDraw.fitText(g, Component.translatable("gui.rotp_twoh.page.target_line", targetName), x, y, w, INK);
            y += 11;
        }
        OwPricing.Query q = query(op, kind, row, magnitude, option, shapes ? chosenShape(op) : 0);
        StateCode state = OwPricing.availability(q);
        CorpseCaps.Need lock = corpseLock(op, kind, row);
        Component shapeLock = shapes ? BlockShapes.lock(op.shapes().get(chosenShape(op)),
                CorpseLimitText.limits(op.id())) : null;
        Component positionLock = positions.blocked(op, kind, row, page);
        boolean corpseLocked = lock != null || shapeLock != null || positionLock != null || attrBlock != null;
        // the limits wait over the name, as over the row
        hover.zone(g, x, top, w, 11, opNote(op, lock != null || OwPricing.availability(
                query(op, kind, row, initial(op), 0)) != StateCode.OK));
        long price = price(q);
        boolean short_ = price > page.souls();
        Component priceLine = short_ ? Component.translatable("gui.rotp_twoh.page.price_short", OwText.price(price),
                OwText.souls(price - page.souls())) : Component.translatable("gui.rotp_twoh.page.price",
                        OwText.price(price), OwText.souls(page.souls()));
        PageDraw.fitText(g, priceLine, x, y, w, short_ ? ERROR : INK);
        y += 10;
        int ticks = OwPricing.chargeTicks(price);
        if (ticks > 0) {
            PageDraw.text(g, Component.translatable("gui.rotp_twoh.page.charge", OwText.oneDecimal(ticks / 20.0)), x, y,
                    INK_SOFT);
        }
        y += 12;
        if (corpseLocked) {
            PageDraw.band(g, x, y, w, lock != null ? lock.needs() : shapeLock != null ? shapeLock
                    : positionLock != null ? positionLock : attrBlock, PaperKit.Glyph.LOCK, INK_SOFT, null);
        }
        else if (state != StateCode.OK) {
            Component why = BodySize.is(op) && state == StateCode.POSITION_UNSAFE
                    ? Component.translatable("gui.rotp_twoh.page.size.no_room") : state.label();
            PageDraw.band(g, x, y, w, why, PaperKit.Glyph.LOCK, INK_SOFT, null);
        }
        int by = layout.bottom() - 18;
        if (pinning) {
            slotPicker(g, op, x, by - 30, w);
        }
        String path = op.id().getPath();
        if ("form".equals(path) || EDITOR_OPS.contains(path) && kind == TargetKind.HELD) {
            boolean form = "form".equals(path);
            Component open = Component.translatable(form ? "gui.rotp_twoh.form.open" : "gui.rotp_twoh.item_edit.open");
            boolean can = state == StateCode.OK && !corpseLocked;
            int ow = Math.min(w, PageDraw.buttonWidth(open, false));
            PageDraw.button(g, open, x, by, ow, 18, can, can && hover(x, by, ow, 18), null);
            if (can) {
                hit(x, by, ow, 18, form ? this::openPicker : () -> openEditor(row == 1));
            }
            return;
        }
        Component inscribe = Component.translatable("gui.rotp_twoh.page.inscribe");
        Component remove = Component.translatable("gui.rotp_twoh.page.remove");
        Component pin = Component.translatable("gui.rotp_twoh.page.pin");
        boolean canInscribe = state == StateCode.OK && !corpseLocked;
        boolean canRemove = pendingOn(kind, row) != null;
        int bx = x;
        int bw = Math.max(44, PageDraw.buttonWidth(inscribe, false));
        PageDraw.button(g, inscribe, bx, by, bw, 18, canInscribe, canInscribe && hover(bx, by, bw, 18), null);
        if (canInscribe) {
            hit(bx, by, bw, 18, () -> inscribe(op, kind, row));
        }
        bx += bw + 3;
        bw = PageDraw.buttonWidth(remove, false);
        PageDraw.button(g, remove, bx, by, bw, 18, canRemove, canRemove && hover(bx, by, bw, 18), null);
        if (canRemove) {
            hit(bx, by, bw, 18, () -> {
                OwRequests.clear(page.nonce(), kind, row);
                playSound(false);
            });
        }
        bx += bw + 3;
        bw = Math.min(x + w - bx, PageDraw.buttonWidth(pin, true));
        // a quick-wheel slot fires at the crosshair: an operation that takes only a marked Stand cannot be pinned
        boolean canPin = !op.standOnly();
        PageDraw.button(g, pin, bx, by, bw, 18, canPin, canPin && hover(bx, by, bw, 18), PageDraw.PIN);
        if (canPin) {
            hit(bx, by, bw, 18, () -> pinning = !pinning);
        }
    }

    /** The operations the effect editor writes; on a held stack their detail opens it. */
    private static final java.util.Set<String> EDITOR_OPS = java.util.Set.of("item_aura", "item_meal", "item_durability",
            "item_never_consumed");

    private void openPicker() {
        picking = true;
        picker.open();
        playSound(true);
    }

    // ---------------------------------------------------------------------------------------------- individual time
    /** The body a target names in this world: him, a marked one, or the one under the crosshair. */
    @Nullable
    private Entity targetEntity(TargetKind kind, int row) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            return null;
        }
        return switch (kind) {
            case SELF -> mc.player;
            case MARK -> page.mark(row).map(m -> mc.level.getEntity(m.entityId())).orElse(null);
            case CROSSHAIR -> mc.hitResult instanceof EntityHitResult hit ? hit.getEntity() : null;
            default -> null;
        };
    }

    private IndividualTime.Who timeWho(TargetKind kind, int row) {
        boolean player = kind == TargetKind.MARK ? page.mark(row).map(MarkRow::player).orElse(false)
                : kind == TargetKind.CROSSHAIR && targetEntity(kind, row) instanceof Player;
        return IndividualTime.who(kind, player);
    }

    @Nullable
    private IndividualTime.Range timeRange(TargetKind kind, int row) {
        var limits = CorpseLimitText.limits(IndividualTime.ID);
        return limits != null ? IndividualTime.range(limits.values(), timeWho(kind, row)) : null;
    }

    /**
     * The rate slider's range when the slider is the individual time's: the chosen target's in the detail; in the
     * batch, the positive rates every marked target may get ("still" is written one target at a time).
     */
    @Nullable
    private IndividualTime.Range timeSlider(boolean batch) {
        OpDef op = OwState.defs().op(batch ? batchOp : selOp).orElse(null);
        if (!IndividualTime.is(op)) {
            return null;
        }
        if (!batch) {
            return timeRange(currentKind(), currentRow());
        }
        var limits = CorpseLimitText.limits(IndividualTime.ID);
        IndividualTime.Range r = limits != null ? IndividualTime.range(limits.values(), IndividualTime.Who.PLAYER)
                : null;
        return r != null ? new IndividualTime.Range(r.min(), r.max(), r.seconds(), 0) : null;
    }

    @Nullable
    private IndividualTimeStates.State timeState(TargetKind kind, int row) {
        Entity e = targetEntity(kind, row);
        return e != null ? IndividualTimeFx.states().of(e.getId(), e.getUUID()) : null;
    }

    /** The lines under the slider: what this target may get (11), and its state now when it has one (11). */
    private int timeHeight(TargetKind kind, int row) {
        return 11 + (timeState(kind, row) != null ? 11 : 0);
    }

    /**
     * "Still" before the slider: chosen at once; locked, with what lifts it, while this target may not be stilled.
     * Returns its width.
     */
    private int stillChip(GuiGraphics g, IndividualTime.Range time, TargetKind kind, int row, int x, int y) {
        Component label = IndividualTime.rate(0);
        boolean locked = !time.freeze();
        int cw = PageDraw.chipWidth(label, locked);
        boolean on = magnitude <= 0;
        PageDraw.filter(g, label, x, y, cw, 14, on, hover(x, y, cw, 14), locked);
        Component why = null;
        if (locked) {
            IndividualTime.Ladder ladder = IndividualTime.ladder(CorpseLimitText.limits(IndividualTime.ID));
            for (IndividualTime.Step s : ladder != null ? IndividualTime.steps(ladder, timeWho(kind, row),
                    CorpsePower.mask()) : List.<IndividualTime.Step>of()) {
                if (s.range().freeze()) {
                    why = s.need().needs();
                    break;
                }
            }
            if (why == null) {
                why = Component.translatable("gui.rotp_twoh.cap.beyond");
            }
        }
        hover.zone(g, x, y, cw, 14, Component.translatable("gui.rotp_twoh.individual_time.freeze.desc"), why);
        if (!locked) {
            hit(x, y, cw, 14, () -> {
                magnitude = 0;
                playSound(false);
            });
        }
        return cw;
    }

    /** What this target may get now (its steps in the window), and the state it has, with what is left of it. */
    private int timeLines(GuiGraphics g, IndividualTime.Range time, TargetKind kind, int row, int x, int y, int w) {
        IndividualTime.Who who = timeWho(kind, row);
        PageDraw.fitText(g, IndividualTime.allowed(time, who), x, y, w, INK_SOFT);
        hover.zone(g, x, y, w, 10, IndividualTime.window(IndividualTime.ladder(CorpseLimitText.limits(
                IndividualTime.ID)), who, CorpsePower.mask()));
        y += 11;
        IndividualTimeStates.State now = timeState(kind, row);
        if (now != null) {
            int left = IndividualTime.secondsLeft(now.expiresAt(), gameTime());
            Component line = left >= 0 ? Component.translatable("gui.rotp_twoh.individual_time.remaining",
                    IndividualTime.rate(now.rate()), left) : Component.translatable(
                            "gui.rotp_twoh.individual_time.current", IndividualTime.rate(now.rate()));
            PageDraw.fitText(g, line, x, y, w, INK);
            y += 11;
        }
        return y;
    }

    // ---------------------------------------------------------------------------------------------- attributes
    @Nullable
    private AttrCatalogue.View attrCatalogue(TargetKind kind, int row) {
        return kind != TargetKind.NONE ? AttrCatalogue.of(page.nonce(), kind, row, net.minecraft.Util.getMillis())
                : null;
    }

    private void openAttrPicker(boolean slots) {
        attrPicking = true;
        attrPicker.open(slots);
        playSound(true);
    }

    private void closeAttrPicker() {
        attrPicking = false;
        attrPicker.hideFields();
    }

    /** A choice from the list: the operation that writes it and its option; the amount is set anew from its bounds. */
    private void chooseAttr(String key) {
        OpDef op = OwState.defs().op(selOp).orElse(null);
        if (op == null) {
            return;
        }
        if (AttrUi.slots(op)) {
            AttrCatalogue.View cat = attrCatalogue(currentKind(), currentRow());
            chosenSlot = key;
            option = cat != null ? Math.max(0, cat.slotIds().indexOf(key)) : 0;
        }
        else {
            ResourceLocation id = ResourceLocation.tryParse(key);
            OpDef to = id != null ? AttrUi.opFor(OwState.defs().ops(), op, id) : null;
            if (to == null) {
                return;
            }
            chosenAttr = id;
            selOp = to.index();
            option = AttrUi.optionOf(to, id);
        }
        seeded = "";
    }

    /** The editor's rows: the choice (20), the two ways (16) for a number attribute, and the target's line (11). */
    private static int attrHeight(OpDef op) {
        if (AttrUi.attribute(op)) {
            return 20 + (AttrUi.toggle(op) ? 0 : 16) + 11;
        }
        return AttrUi.slots(op) ? 20 + 11 : 11;
    }

    /**
     * The first catalogue for an operation on a target sets the choice (the first slot the target has, the way growth
     * can go) and the amount (the value now, the other state, one slot); later ones leave the reader's choice.
     */
    private void seed(OpDef op, TargetKind kind, int row, @Nullable AttrCatalogue.View cat) {
        String key = op.index() + "|" + kind + "|" + row;
        if (cat == null || key.equals(seeded)) {
            return;
        }
        seeded = key;
        if (AttrUi.slots(op)) {
            int at = cat.slotIds().indexOf(chosenSlot);
            option = at >= 0 ? at : AttrUi.firstSlot(cat);
            String slot = AttrUi.slotAt(cat, option);
            chosenSlot = slot != null ? slot : "";
        }
        else if (AttrUi.growth(op)) {
            option = AttrUi.growthOption(cat);
        }
        OwModel.Magnitude m = AttrUi.range(op, option, cat);
        if (m != null) {
            magnitude = m.initial();
        }
    }

    private int attrHead(GuiGraphics g, OpDef op, TargetKind kind, int row, int x, int y, int w) {
        AttrCatalogue.View cat = attrCatalogue(kind, row);
        seed(op, kind, row, cat);
        boolean slots = AttrUi.slots(op);
        if (AttrUi.attribute(op) || slots) {
            String slot = slots ? AttrUi.slotAt(cat, option) : null;
            ResourceLocation attr = AttrUi.attributeAt(op, option);
            Component name = slots ? slot != null ? AttrText.slotName(slot)
                    : Component.translatable(cat == null ? "gui.rotp_twoh.attr.wait" : "gui.rotp_twoh.slots.no_curios")
                    : attr != null ? AttrText.name(attr) : Component.literal("?");
            PageDraw.button(g, Component.empty(), x, y, w, 18, true, hover(x, y, w, 18), null);
            int nx = x + 5;
            if (slot != null) {
                AttrText.slotIcon(g, slot, x + 2, y + 1);
                nx = x + 21;
            }
            PageDraw.fitText(g, name, nx, y + 5, x + w - 14 - nx, INK);
            PageDraw.arrow(g, x + w - 11, y + 6, 4, INK_SOFT);
            String id = slot != null ? "curios:" + slot : attr != null ? attr + " · " + AttrText.mod(attr.getNamespace())
                    : "";
            if (!id.isEmpty()) {
                hover.zone(g, x, y, w, 18, Component.literal(id));
            }
            hit(x, y, w, 18, () -> openAttrPicker(slots));
            y += 20;
        }
        if (AttrUi.attribute(op) && !AttrUi.toggle(op)) {
            ways(g, op, x, y);
            y += 16;
        }
        Component now = nowLine(op, cat);
        if (now != null) {
            PageDraw.fitText(g, now, x, y, w, INK_SOFT);
            AttributeEditorPayloads.AttributeRow r = AttrUi.row(cat, AttrUi.attributeAt(op, option));
            if (r != null && r.contextual()) {
                hover.zone(g, x, y, Math.min(w, PageDraw.width(now)), 10,
                        Component.translatable("gui.rotp_twoh.attr.contextual"));
            }
        }
        return y + 11;
    }

    /** The value way and the percent way of a number attribute, as two choices; the attribute stays. */
    private void ways(GuiGraphics g, OpDef op, int x, int y) {
        int cx = x;
        for (boolean percent : new boolean[] {false, true}) {
            String key = percent ? "gui.rotp_twoh.attr.way.percent" : "gui.rotp_twoh.attr.way.value";
            Component label = Component.translatable(key);
            int cw = PageDraw.chipWidth(label, false);
            boolean on = AttrUi.percent(op) == percent;
            PageDraw.filter(g, label, cx, y, cw, 14, on, hover(cx, y, cw, 14));
            hover.zone(g, cx, y, cw, 14, Component.translatable(key + ".tip"));
            OpDef other = on ? null : AttrUi.otherWay(OwState.defs().ops(), op);
            if (other != null) {
                hit(cx, y, cw, 14, () -> {
                    ResourceLocation attr = AttrUi.attributeAt(op, option);
                    selOp = other.index();
                    option = Math.max(0, AttrUi.optionOf(other, attr));
                    seeded = "";
                    playSound(false);
                });
            }
            cx += cw + 2;
        }
    }

    /** The target's line: its value and what may be written, its slot count before and after, its growth stage. */
    @Nullable
    private Component nowLine(OpDef op, @Nullable AttrCatalogue.View cat) {
        if (cat == null) {
            return Component.translatable("gui.rotp_twoh.attr.wait");
        }
        if (AttrUi.slots(op)) {
            String slot = AttrUi.slotAt(cat, option);
            int count = slot != null ? AttrUi.slotCount(cat, slot) : -1;
            return count < 0 ? null : Component.translatable("gui.rotp_twoh.slots.now_after", count,
                    Math.max(0, count + (int) Math.round(magnitude)));
        }
        if (AttrUi.growth(op)) {
            return cat.adult() ? Component.translatable("gui.rotp_twoh.growth.now.baby")
                    : cat.baby() ? Component.translatable("gui.rotp_twoh.growth.now.adult") : null;
        }
        ResourceLocation attr = AttrUi.attributeAt(op, option);
        AttributeEditorPayloads.AttributeRow r = AttrUi.row(cat, attr);
        if (attr == null || r == null || r.current() == null) {
            return null;
        }
        Component value = AttrText.value(attr, r.current().value());
        if (AttrUi.toggle(op)) {
            return Component.translatable("gui.rotp_twoh.attr.now", value);
        }
        Component allowed = AttrUi.percent(op) ? AttrText.percentRange(r.percent().min(), r.percent().max())
                : AttrText.range(attr, r.current().absolute().min(), r.current().absolute().max());
        return Component.translatable("gui.rotp_twoh.attr.now_allowed", value, allowed);
    }

    /** Why the chosen attribute, slot or growth way cannot be written on this target; null when it can. */
    @Nullable
    private Component attrBlock(OpDef op, TargetKind kind, int row) {
        AttrCatalogue.View cat = attrCatalogue(kind, row);
        if (cat == null) {
            return null;
        }
        if (AttrUi.slots(op)) {
            String slot = AttrUi.slotAt(cat, option);
            return slot == null ? Component.translatable("gui.rotp_twoh.slots.no_curios")
                    : AttrUi.slotCount(cat, slot) < 0 ? Component.translatable("gui.rotp_twoh.slots.absent") : null;
        }
        if (AttrUi.growth(op)) {
            return AttrUi.growthOpen(cat, option) ? null : Component.translatable(cat.adult() || cat.baby()
                    ? "gui.rotp_twoh.growth.already" : "gui.rotp_twoh.growth.none");
        }
        AttributeEditorPayloads.AttributeRow r = AttrUi.row(cat, AttrUi.attributeAt(op, option));
        return r == null || r.current() == null ? Component.translatable("gui.rotp_twoh.attr.absent") : null;
    }

    /** An on/off attribute's switch: the state it is written to, in NeoForge's words. */
    private void toggleSwitch(GuiGraphics g, OpDef op, int x, int y, int w) {
        ResourceLocation attr = AttrUi.attributeAt(op, option);
        Component label = Component.translatable("gui.rotp_twoh.attr.toggle.to");
        PageDraw.text(g, label, x, y + 5, INK_SOFT);
        int sx = x + Math.max(28, PageDraw.width(label) + 6);
        boolean on = magnitude > 0.5;
        Component state = attr != null ? AttrText.value(attr, on ? 1 : 0) : Component.literal(on ? "1" : "0");
        int hw = 32 + PageDraw.width(state);
        boolean over = hover(sx, y + 1, hw, 14);
        PageDraw.notch(g, sx, y + 1, 26, 14, over ? INK : INK_SOFT);
        int kx = on ? sx + 14 : sx + 2;
        g.fill(kx, y + 3, kx + 10, y + 13, on ? INK : INK_FAINT);
        PageDraw.fitText(g, state, sx + 32, y + 5, x + w - sx - 32, INK);
        hit(sx, y + 1, hw, 14, () -> {
            magnitude = on ? 0 : 1;
            playSound(false);
        });
    }

    /** The slider's words: a value in the attribute's own format, a slot change signed; null for the unit's. */
    @Nullable
    private java.util.function.DoubleFunction<String> attrWords(OpDef op) {
        if (AttrUi.slots(op)) {
            return v -> (v > 0 ? "+" : "") + Math.round(v);
        }
        ResourceLocation attr = AttrUi.attribute(op) && !AttrUi.percent(op) ? AttrUi.attributeAt(op, option) : null;
        return attr != null ? v -> AttrText.value(attr, v).getString() : null;
    }

    private void openEditor(boolean offHand) {
        OwItems.Held held = OwItems.held(offHand);
        if (held == null) {
            return;
        }
        handingOver = true;
        minecraft.setScreen(new ItemEditorScreen(this, page.nonce(), offHand, held));
        playSound(true);
    }

    private void inscribe(OpDef op, TargetKind kind, int row) {
        if (PositionChoice.takesDestination(op.id().getPath())) {
            OwRequests.inscribePosition(page.nonce(), kind, row, op.index(), magnitude, option,
                    positions.input(op, kind), positions.secondRow(op, kind));
        }
        else {
            OwRequests.inscribe(page.nonce(), kind, row, op.index(), magnitude, option, false, -1,
                    BlockShapes.offered(op, kind) ? chosenShape(op) : 0);
        }
        playSound(false);
    }

    /** The chosen shape, held to the catalogue's list of this operation. */
    private int chosenShape(OpDef op) {
        return Math.max(0, Math.min(shape, op.shapes().size() - 1));
    }

    /**
     * A block property's shapes as chips in one row (the single block, the connected blocks of its kind, the three
     * cubes); one past the Saint's Corpse's limits is drawn locked and says what lifts it. Each shape is priced by
     * the server on its own (the detail's quote names the chosen one).
     */
    private void shapeChips(GuiGraphics g, OpDef op, int x, int y, int w) {
        int cx = x;
        int chosen = chosenShape(op);
        for (int i = 0; i < op.shapes().size(); i++) {
            String name = op.shapes().get(i);
            Component label = Component.translatableWithFallback("gui.rotp_twoh.form.shape." + name, name);
            Component locked = BlockShapes.lock(name, CorpseLimitText.limits(op.id()));
            int cw = PageDraw.chipWidth(label, locked != null);
            if (cx + cw > x + w) {
                break;
            }
            boolean over = hover(cx, y, cw, 14);
            PageDraw.filter(g, label, cx, y, cw, 14, i == chosen, over, locked != null);
            hover.zone(g, cx, y, cw, 14, Component.translatableWithFallback(
                    "gui.rotp_twoh.page.shape." + name + ".desc", ""), locked);
            int index = i;
            hit(cx, y, cw, 14, () -> {
                shape = index;
                playSound(false);
            });
            cx += cw + 2;
        }
    }

    private void slotPicker(GuiGraphics g, OpDef op, int x, int y, int w) {
        PageDraw.text(g, Component.translatable("gui.rotp_twoh.page.pin_to"), x, y, INK);
        int sw = Math.max(14, Math.min(20, (w - 7 * 2) / 8));
        for (int i = 0; i < 8; i++) {
            int sx = x + i * (sw + 2);
            boolean taken = i < page.presets().size() && !page.presets().get(i).empty();
            Component n = Component.literal(Integer.toString(i + 1));
            PageDraw.filter(g, n, sx, y + 11, sw, 16, false, hover(sx, y + 11, sw, 16));
            if (taken) {
                g.fill(sx + 2, y + 24, sx + sw - 2, y + 25, PENDING);
            }
            int slot = i;
            hit(sx, y + 11, sw, 16, () -> {
                if (PositionChoice.takesDestination(op.id().getPath())) {
                    OwRequests.pinPosition(page.nonce(), op.index(), magnitude, option, slot,
                            positions.input(op, currentKind()), currentKind() == TargetKind.SELF);
                }
                else {
                    OwRequests.pin(page.nonce(), op.index(), magnitude, option, slot,
                            currentKind() == TargetKind.SELF);
                }
                pinning = false;
                playSound(false);
            });
        }
    }

    /** The core's slider for a stepped amount: a click or a drag sets it; the value shows in its middle. */
    private void magnitudeSlider(GuiGraphics g, OwModel.Magnitude mag, int x, int y, int w, double value,
            boolean batch) {
        IndividualTime.Range time = timeSlider(batch);
        double frac = time != null ? IndividualTime.frac(time, value)
                : BodySize.UNIT.equals(mag.unit()) ? BodySize.frac(mag, value)
                : mag.max() > mag.min() ? (value - mag.min()) / (mag.max() - mag.min()) : 1;
        boolean hot = hover(x, y, w, 16) || sliderDrag && sliderBatch == batch;
        PageDraw.slider(g, x, y, w, 16, frac, time != null ? IndividualTime.rate(value).getString()
                : !batch && sliderWords != null ? sliderWords.apply(value) : MagnitudeText.format(mag, value), hot);
        if (time != null) {
            // the time-flow page's stops as marks along the frame's top, above the value; x1 longer, in the middle
            for (double mark : IndividualTime.marks(time)) {
                int mx = x + 2 + (int) (IndividualTime.frac(time, mark) * (w - 4));
                boolean one = mark == 1;
                g.fill(mx, y + 1, mx + 1, y + (one ? 4 : 3), one ? INK_SOFT : LINE);
            }
        }
        hit(x, y, w, 16, () -> {
            sliderX = x;
            sliderW = w;
            sliderBatch = batch;
            sliderDrag = true;
            slideTo(mouseX);
        });
    }

    private void slideTo(double mx) {
        OpDef op = OwState.defs().op(sliderBatch ? batchOp : selOp).orElse(null);
        if (op == null || op.magnitude() == null) {
            return;
        }
        OwModel.Magnitude mag = sliderBatch ? op.magnitude() : range(op, currentKind(), currentRow());
        double frac = Mth.clamp((mx - sliderX - 1) / Math.max(1, sliderW - 4), 0, 1);
        IndividualTime.Range time = timeSlider(sliderBatch);
        double v = time != null ? IndividualTime.at(time, frac)
                : BodySize.UNIT.equals(mag.unit()) ? BodySize.at(mag, frac)
                : mag.clamp(mag.min() + frac * (mag.max() - mag.min()));
        if (sliderBatch) {
            batchMagnitude = v;
        }
        else {
            magnitude = v;
        }
    }

    private void optionCycler(GuiGraphics g, List<OwModel.Option> options, int x, int y, int w) {
        option = Mth.clamp(option, 0, options.size() - 1);
        PageDraw.button(g, Component.literal("<"), x, y, 16, 16, true, hover(x, y, 16, 16), null);
        hit(x, y, 16, 16, () -> {
            option = Math.floorMod(option - 1, options.size());
            playSound(false);
        });
        PageDraw.fitText(g, options.get(option).name(), x + 20, y + 4, w - 40, INK);
        PageDraw.button(g, Component.literal(">"), x + w - 16, y, 16, 16, true, hover(x + w - 16, y, 16, 16), null);
        hit(x + w - 16, y, 16, 16, () -> {
            option = Math.floorMod(option + 1, options.size());
            playSound(false);
        });
    }

    // ---------------------------------------------------------------------------------------------- My Overwrites
    private void ledgerColumn(GuiGraphics g) {
        int x = layout.leftX();
        int w = layout.leftW();
        List<LedgerEntry> ledger = page.ledger();
        int listTop = layout.top();
        int listBottom = layout.bottom();
        int rowW = w - PaperScroll.BAR_W - 3;
        g.enableScissor(x - PageDraw.POINTER_ROOM, listTop, x + w, listBottom);
        int at = listTop - ledgerScroll.offset();
        if (ledger.isEmpty()) {
            PageDraw.text(g, Component.translatable("gui.rotp_twoh.page.ledger.none"), x, at + 2, INK_SOFT);
        }
        for (LedgerEntry e : ledger) {
            if (at + LEDGER_H > listTop && at < listBottom) {
                int iy = at;
                OwState.defs().op(e.opIndex()).ifPresent(op -> g.blitSprite(op.icon(), x, iy + 2, 16, 16));
                Component name = OwState.defs().op(e.opIndex()).map(OpDef::name).orElse(Component.literal("?"));
                PageDraw.fitText(g, name, x + 20, at + 1, rowW - 20, INK);
                Component target = e.where() != null
                        ? Component.translatable("gui.rotp_twoh.page.ledger.at", e.target(), e.where()) : e.target();
                PageDraw.fitText(g, target, x + 20, at + 11, rowW - 20, INK_SOFT);
            }
            at += LEDGER_H;
        }
        g.disableScissor();
        list(g, ledgerScroll, x - 2, listTop, x + w - PaperScroll.BAR_W, listBottom,
                Math.max(1, ledger.size()) * LEDGER_H, LEDGER_H);
    }

    private void processesColumn(GuiGraphics g) {
        int x = layout.rightX();
        int w = layout.rightW();
        int y = layout.top();
        PageDraw.bold(g, Component.translatable("gui.rotp_twoh.page.processes"), x, y + 2, w, INK);
        y += 16;
        int listTop = y;
        int listBottom = layout.bottom() - 12;
        int rowW = w - PaperScroll.BAR_W - 3;
        long total = 0;
        g.enableScissor(x - PageDraw.POINTER_ROOM, listTop, x + w, listBottom);
        int at = listTop - procScroll.offset();
        if (page.processes().isEmpty()) {
            PageDraw.text(g, Component.translatable("gui.rotp_twoh.page.processes.none"), x, at + 2, INK_SOFT);
        }
        for (ProcessEntry p : page.processes()) {
            if (at + PROC_H > listTop && at < listBottom) {
                g.blitSprite(PageDraw.sprite("overwrite/kind/process"), x, at + 2, 7, 7);
                Component end = Component.translatable("gui.rotp_twoh.page.end");
                int bw = PageDraw.buttonWidth(end, false);
                PageDraw.fitText(g, p.name(), x + 11, at + 1, rowW - 11 - bw - 4, INK);
                Component rate = p.seconds() >= 0 ? Component.translatable("gui.rotp_twoh.page.processes.rate",
                        OwText.souls(p.perSecond()), p.seconds())
                        : Component.translatable("gui.rotp_twoh.page.processes.rate_only", OwText.souls(p.perSecond()));
                PageDraw.fitText(g, rate, x + 11, at + 12, rowW - 11 - bw - 4, ERROR);
                int bx = x + rowW - bw;
                PageDraw.button(g, end, bx, at + 3, bw, 16, true, hover(bx, at + 3, bw, 16), null);
                hit(bx, at + 3, bw, 16, listTop, listBottom, () -> {
                    OwRequests.endProcess(p.id());
                    playSound(false);
                });
            }
            total = OwText.saturatedAdd(total, p.perSecond());
            at += PROC_H;
        }
        g.disableScissor();
        list(g, procScroll, x - 2, listTop, x + w - PaperScroll.BAR_W, listBottom,
                Math.max(1, page.processes().size()) * PROC_H, PROC_H);
        y = listBottom + 2;
        PageDraw.text(g, Component.translatable("gui.rotp_twoh.page.processes.total", OwText.souls(total)), x, y, INK);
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
                Component destination = op != null ? PositionPicker.pinned(p.position()) : null;
                if (destination != null && cellH >= 40) {
                    // where a pinned position operation goes: the server keeps it with the wheel (C9)
                    PageDraw.fitText(g, destination, sx + 4, sy + 31, cellW - 8, INK_SOFT);
                }
                if (op != null && "revive".equals(op.id().getPath()) && OwState.latestDead() != null && cellH >= 40) {
                    PageDraw.fitText(g, Component.translatable("gui.rotp_twoh.page.presets.revive",
                            OwState.latestDead().name(), OwText.souls(OwState.latestDead().price())), sx + 4, sy + 31,
                            cellW - 8, PENDING);
                }
                PageDraw.cross(g, sx + cellW - 11, sy + 4, hover(sx + cellW - 12, sy + 3, 10, 10));
                int slot = i;
                hit(sx + cellW - 12, sy + 3, 10, 10, () -> {
                    OwRequests.unpin(page.nonce(), slot);
                    playSound(false);
                });
            }
        }
    }

    /** The wheel as it will show: the eight icons on the sectors' centres, the digits outside them. */
    private void wheelPreview(GuiGraphics g) {
        int x = layout.rightX();
        int w = layout.rightW();
        int cx = x + w / 2;
        // his own choices (PrefsPanel) take the foot of the column
        int radius = Math.max(36, Math.min(56, (layout.bottom() - layout.top() - 60 - PrefsPanel.height()) / 2 - 12));
        int cy = layout.top() + radius + 18;
        List<Preset> presets = page.presets();
        for (int i = 0; i < 8; i++) {
            double[] at = OwText.wheelSectorCentre(i, 8, radius);
            int ix = cx + (int) Math.round(at[0]);
            int iy = cy + (int) Math.round(at[1]);
            Preset p = i < presets.size() ? presets.get(i) : null;
            OpDef op = p != null && !p.empty() ? OwState.defs().op(p.opIndex()).orElse(null) : null;
            WorldModel.RuleDef rule = p != null && p.world() != null ? WorldModel.def(p.world().ruleIndex()) : null;
            PageDraw.tile(g, ix - 11, iy - 11, 22, false, false);
            if (op != null) {
                g.blitSprite(op.icon(), ix - 8, iy - 8, 16, 16);
            }
            else if (rule != null) {
                g.blitSprite(rule.icon(), ix - 8, iy - 8, 16, 16);
            }
            double[] dt = OwText.wheelSectorCentre(i, 8, radius + 18);
            String n = Integer.toString(i + 1);
            PageDraw.text(g, n, cx + (int) Math.round(dt[0]) - font.width(n) / 2, cy + (int) Math.round(dt[1]) - 4,
                    INK_SOFT);
        }
    }

    // ---------------------------------------------------------------------------------------------- input
    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        hover.cancel();
        if (button == 0) {
            int tabAt = PageDraw.tabAt(layout, mouseX, mouseY, Tab.values().length);
            if (tabAt >= 0) {
                setTab(Tab.values()[tabAt]);
                return true;
            }
            if (picking && picker.click(mouseX, mouseY)) {
                return true;
            }
            if (attrPicking && attrPicker.click(mouseX, mouseY)) {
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
        if (tab == Tab.WORLD && world.drag(mouseX, mouseY)) {
            return true;
        }
        if (tab == Tab.TIME_FLOW && timeFlow.drag(mouseX, mouseY)) {
            return true;
        }
        if (raceOn() && race.drag(mouseX, mouseY)) {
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
        if (tab == Tab.WORLD && world.release()) {
            return true;
        }
        if (tab == Tab.TIME_FLOW && timeFlow.release()) {
            return true;
        }
        if (raceOn() && race.release()) {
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
        if (tab == Tab.WORLD && world.scroll(mouseX, mouseY, scrollY)) {
            return true;
        }
        if (tab == Tab.TIME_FLOW && timeFlow.scroll(mouseX, mouseY, scrollY)) {
            return true;
        }
        if (raceOn() && race.scroll(mouseX, mouseY, scrollY)) {
            return true;
        }
        Region region = regionAt(mouseX, mouseY);
        if (region != null) {
            region.scroll().wheel(scrollY, region.rowH());
        }
        return true;
    }

    @Override
    public boolean keyPressed(int key, int scan, int modifiers) {
        if ((picking || attrPicking) && getFocused() != null && getFocused() != searchBox) {
            if (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER || key == GLFW.GLFW_KEY_ESCAPE) {
                setFocused(null);
                return true;
            }
            return super.keyPressed(key, scan, modifiers);
        }
        if (picking && key == GLFW.GLFW_KEY_ESCAPE) {
            picking = false;
            picker.hideFields();
            return true;
        }
        if (picking && picker.key(key)) {
            return true;
        }
        if (attrPicking) {
            PaperScroll list = attrPicker.list();
            boolean took = true;
            switch (key) {
                case GLFW.GLFW_KEY_ESCAPE -> closeAttrPicker();
                case GLFW.GLFW_KEY_PAGE_UP -> list.page(-1, AttributePicker.ROW_H);
                case GLFW.GLFW_KEY_PAGE_DOWN -> list.page(1, AttributePicker.ROW_H);
                case GLFW.GLFW_KEY_HOME -> list.home();
                case GLFW.GLFW_KEY_END -> list.end();
                default -> took = false;
            }
            if (took) {
                return true;
            }
        }
        if (positions.typing()) {
            if (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER || key == GLFW.GLFW_KEY_ESCAPE) {
                positions.stopTyping();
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
                selectOp(shownOps.get(i));
            }
            return true;
        }
        if ((key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER)
                && (tab == Tab.TARGET || tab == Tab.SELF || tab == Tab.HELD)) {
            TargetKind kind = currentKind();
            int row = currentRow();
            OwState.defs().op(selOp).ifPresent(op -> {
                boolean shapes = BlockShapes.offered(op, kind);
                int sh = shapes ? chosenShape(op) : 0;
                if (!targetExists(kind, row) || OwPricing.availability(query(op, kind, row, magnitude, option, sh))
                        != StateCode.OK || corpseLock(op, kind, row) != null
                        || positions.blocked(op, kind, row, page) != null
                        || shapes && BlockShapes.lock(op.shapes().get(sh), CorpseLimitText.limits(op.id())) != null) {
                    return;
                }
                String path = op.id().getPath();
                if ("form".equals(path)) {
                    openPicker();
                }
                else if (EDITOR_OPS.contains(path) && kind == TargetKind.HELD) {
                    openEditor(row == 1);
                }
                else {
                    inscribe(op, kind, row);
                }
            });
            return true;
        }
        return super.keyPressed(key, scan, modifiers);
    }
}
