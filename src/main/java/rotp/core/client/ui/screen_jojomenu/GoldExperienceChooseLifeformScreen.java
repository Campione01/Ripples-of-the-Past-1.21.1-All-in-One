package rotp.core.client.ui.screen_jojomenu;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

import javax.annotation.Nullable;

import org.lwjgl.glfw.GLFW;

import rotp.core.api.creature.BirthOrder;
import rotp.core.api.creature.CommanderProfile;
import rotp.core.api.creature.CreatureOrders;
import rotp.core.client.ClientProxy;
import rotp.core.client.creature.ClientBirthPresets;
import rotp.core.client.input.InputHandler;
import rotp.core.client.input.controlscheme.ClientKey;
import rotp.core.client.textsymbols.IconSymbols;
import rotp.core.client.ui.ScreenLetsUseWASD;
import rotp.core.client.ui.utils.HoverTip;
import rotp.core.client.ui.utils.SearchQuery;
import rotp.core.config.client.screen.PaperKit;
import rotp.core.impl.stands.goldexperience.GoldExperienceBirthOrders;
import rotp.core.impl.stands.goldexperience.GoldExperienceLifeformState;
import rotp.core.impl.stands.goldexperience.client.LifeformBudgetData;
import rotp.core.impl.stands.goldexperience.client.LifeformBudgetSync;
import rotp.core.impl.stands.goldexperience.client.LifeformBudgetView;
import rotp.core.impl.stands.goldexperience.client.LifeformBudgetView.Fit;
import rotp.core.impl.stands.goldexperience.client.LifeformClearButton;
import rotp.core.impl.stands.goldexperience.client.LifeformFrame;
import rotp.core.impl.stands.goldexperience.client.LifeformPointsMeter;
import rotp.core.impl.stands.goldexperience.client.LifeformStandHead;
import rotp.core.impl.stands.goldexperience.client.LifeformTileLook;
import rotp.core.impl.stands.goldexperience.client.LifeformTooltip;
import rotp.core.network.c2s.ClGELifeformUiPacket;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.util.mc.entitysubtype.EntitySubtype;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.systems.RenderSystem;

import net.minecraft.ChatFormatting;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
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
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * Choose Lifeform: the lifeforms Gold Experience has met, to pick the one Create Lifeform makes. On paper like the
 * lifeform menu beside it: 1.16's framed portraits in a grid or a list, each with its life points as an item's count; a
 * search with mod: words; the All / Favourites / New filters, and Genes once the user may draw on them. The meter under
 * the title shows the points held and what the chosen one would take. A choice is only sent with Done; holding the key
 * that opened it and letting go closes it, as before.
 */
public class GoldExperienceChooseLifeformScreen extends Screen implements ScreenLetsUseWASD {
    private static final String TEXT = "jojo_ripples.choose_lifeform.";
    private static final String POINTS = LifeformPointsMeter.TEXT;
    private static final long TOOLTIP_DELAY_MILLIS = 350;
    private static String savedSearchFilter = "";
    private static FilterMode savedFilterMode = FilterMode.ALL;
    private static ViewMode savedViewMode = ViewMode.GRID;

    @Nullable private final ClientKey keyHeld;
    private final LifeformBudgetData data = new LifeformBudgetSync(PacketDistributor::sendToServer);
    private SearchQuery query = SearchQuery.parse(savedSearchFilter);
    private List<EntitySubtype<?>> visibleChoices = List.of();
    // the kinds of the list in force (the kinds met, or in creative mode every kind), whatever the filter and the search
    private final Set<String> listedIds = new HashSet<>();
    private List<LifeformBudgetData.Gene> visibleGenes = List.of();
    @Nullable private String selectedLifeformId;
    @Nullable private String selectedGeneId;
    private int ticksKeyHeld;
    private boolean holdsButton = true;
    private boolean holdMode;
    private boolean selectionDirty;
    private boolean geneSelectionDirty;
    // what the server had when the window opened: a choice that differs is shown as not saved until Done
    @Nullable private String savedLifeformId;
    @Nullable private String savedGeneId;
    // the birth slots' orders while changed and not yet saved by Done; kept across a rebuild
    @Nullable private List<BirthOrder> stagedBirth;
    @Nullable private ResourceLocation birthProfileId;
    private int rosterRevision = -1;
    private boolean revealChosen = true;
    private boolean genesButton;
    private boolean newButton;
    private final TwoPress deletePress = new TwoPress();
    private GoldExperienceChooseLifeformLayout layout;
    @Nullable private GoldExperienceChooseLifeformList list;
    @Nullable private PaperKit.Field searchBox;
    @Nullable private LifeformClearButton clearSearchButton;
    private final List<FilterButton> filterButtons = new ArrayList<>();
    private final List<ViewButton> viewButtons = new ArrayList<>();
    @Nullable private PaperKit.Action favoriteButton;
    @Nullable private PaperKit.Action clearNewButton;
    @Nullable private PaperKit.Action deleteGeneButton;
    @Nullable private PaperKit.Action cancelButton;
    @Nullable private PaperKit.Action doneButton;
    @Nullable private ScreenRectangle meterBox;
    @Nullable private ScreenRectangle geneCountBox;
    @Nullable private Object hoverTarget;
    private long hoverSince;
    private final HoverTip hoverTip = HoverTip.onPaper();
    private final List<BirthOrderSlot> birthSlots = new ArrayList<>();
    private final BirthOrderMenu birthMenu = new BirthOrderMenu();

    enum FilterMode {
        ALL("jojo.ui.lifeform_ui_mode.all"),
        FAVORITES("jojo.ui.lifeform_ui_mode.favs"),
        NEW("jojo.ui.lifeform_ui_mode.new"),
        GENES(POINTS + "filter.genes");

        private final String translationKey;

        FilterMode(String translationKey) {
            this.translationKey = translationKey;
        }

        Component label() {
            return Component.translatable(translationKey);
        }

        /**
         * The filters shown: New only with the kinds met (the creative list marks none new), the Genes tab only while the
         * user may draw on genes.
         */
        static List<FilterMode> shown(boolean genes, boolean newMarks) {
            List<FilterMode> shown = new ArrayList<>(4);
            shown.add(ALL);
            shown.add(FAVORITES);
            if (newMarks) {
                shown.add(NEW);
            }
            if (genes) {
                shown.add(GENES);
            }
            return List.copyOf(shown);
        }

        /** The filter in force: Genes falls back to All once genes may not be used, New in the creative list. */
        static FilterMode inForce(FilterMode saved, boolean genes, boolean newMarks) {
            return saved == GENES && !genes || saved == NEW && !newMarks ? ALL : saved;
        }
    }

    enum ViewMode {
        GRID("jojo.ge_lifeform.view.grid", LifeformFrame.VIEW_GRID),
        LIST("jojo.ge_lifeform.view.list", LifeformFrame.VIEW_LIST);

        private final String translationKey;
        private final ResourceLocation icon;

        ViewMode(String translationKey, ResourceLocation icon) {
            this.translationKey = translationKey;
            this.icon = icon;
        }

        Component label() {
            return Component.translatable(translationKey);
        }
    }

    public GoldExperienceChooseLifeformScreen() {
        this(InputHandler.lastActionKey);
    }

    private GoldExperienceChooseLifeformScreen(@Nullable ClientKey keyHeld) {
        super(Component.translatable("jojo_ripples.ability.choose_lifeform"));
        this.keyHeld = keyHeld;
    }

    public static void openWindowOnClick() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen == null) {
            ClientProxy.openScreen(new GoldExperienceChooseLifeformScreen(InputHandler.lastActionKey));
        }
    }

    Font font() {
        return font;
    }

    private boolean genesTab() {
        return savedFilterMode == FilterMode.GENES;
    }

    @Override
    protected void init() {
        super.init();
        StandPower power = minecraft.player != null ? StandPower.get(minecraft.player) : null;
        CommanderProfile profile = CreatureOrders.profile(GoldExperienceBirthOrders.profileIdOf(power));
        layout = GoldExperienceChooseLifeformLayout.forScreen(width, height, profile != null && profile.birthOrderSlots() > 0);
        genesButton = data.genesUsable();
        newButton = !data.creativeList();
        savedFilterMode = FilterMode.inForce(savedFilterMode, genesButton, newButton);
        GoldExperienceLifeformState state = playerState();
        if (!selectionDirty) {
            selectedLifeformId = state != null && Minecraft.getInstance().level != null
                    ? state.selectedOrFirstMetId(Minecraft.getInstance().level) : null;
            savedLifeformId = selectedLifeformId;
        }
        if (!geneSelectionDirty) {
            selectedGeneId = data.chosenGene();
            savedGeneId = selectedGeneId;
        }
        filterButtons.clear();
        viewButtons.clear();
        birthSlots.clear();
        birthMenu.close();

        addSearchRow(profile, power);
        if (layout.birthRow()) {
            addBirthSlots(profile, power, layout.left(), layout.birthY(), layout.inner());
        }
        addFilterRow();
        double scroll = list != null && list.genes() == genesTab() ? list.getScrollAmount() : 0;
        int rows = genesTab() ? GoldExperienceChooseLifeformLayout.GENE_TILE_HEIGHT : GoldExperienceChooseLifeformLayout.LIST_ROW;
        list = addRenderableWidget(new GoldExperienceChooseLifeformList(minecraft, this, layout.x() + 2, layout.listTop(),
                layout.width() - 4, Math.max(rows, layout.listBottom() - layout.listTop()), savedViewMode == ViewMode.GRID,
                genesTab()));
        list.setScrollAmount(scroll);
        addFooter();
        updateChoiceButtons();
    }

    private void addSearchRow(@Nullable CommanderProfile profile, @Nullable StandPower power) {
        int y = layout.searchY();
        int right = layout.right();
        // the birth orders its next lifeform is born with (創生後指令): a row of their own, or at the end of the search
        // row when the window is too short for that row
        boolean birthShown = profile != null && profile.birthOrderSlots() > 0 && !layout.birthRow();
        int slots = birthShown ? profile.birthOrderSlots() : 0;
        int birthWidth = birthShown ? Math.min(slots * Math.max(70, font.width(BirthOrderSlot.widest()) + 14),
                layout.inner() * slots / (slots + 2)) : 0;
        int clearRight = right - (birthShown ? birthWidth + GoldExperienceChooseLifeformLayout.GAP : 0);
        int fieldRight = clearRight - PaperKit.CONTROL_HEIGHT - GoldExperienceChooseLifeformLayout.GAP;
        // added in the order Tab goes through them: the search first
        searchBox = new PaperKit.Field(font, Component.translatable("jojo.ge_lifeform.search_field"));
        searchBox.setMaxLength(80);
        searchBox.setHint(Component.translatable("jojo_ripples.config.screen.search.hint")
                .withColor(PaperKit.INK_FAINT & 0xFFFFFF));
        searchBox.place(layout.left(), y, fieldRight - layout.left(), PaperKit.CONTROL_HEIGHT);
        searchBox.setValue(savedSearchFilter);
        searchBox.setResponder(value -> {
            savedSearchFilter = value;
            query = SearchQuery.parse(value);
            updateChoiceButtons();
        });
        addRenderableWidget(searchBox);
        clearSearchButton = addRenderableWidget(new LifeformClearButton(clearRight - PaperKit.CONTROL_HEIGHT, y,
                Component.translatable(TEXT + "clear_search"), () -> {
                    if (searchBox != null) {
                        searchBox.setValue("");
                    }
                }));
        if (birthShown) {
            addBirthSlots(profile, power, clearRight + GoldExperienceChooseLifeformLayout.GAP, y, birthWidth);
        }
    }

    private void addBirthSlots(CommanderProfile profile, @Nullable StandPower power, int x, int y, int width) {
        List<BirthOrderSlot> slots = new ArrayList<>();
        if (!profile.id().equals(birthProfileId)) {
            birthProfileId = profile.id();
            stagedBirth = null;
        }
        List<BirthOrder> saved = stagedBirth != null ? stagedBirth : ClientBirthPresets.get(profile.id());
        int count = profile.birthOrderSlots();
        int gap = GoldExperienceChooseLifeformLayout.GAP;
        int each = (width - (count - 1) * gap) / count;
        for (int i = 0; i < count; i++) {
            BirthOrderSlot slot = new BirthOrderSlot(x + i * (each + gap), y, each, PaperKit.CONTROL_HEIGHT,
                    profile, power, slots, saved, birthMenu, () -> stagedBirth = BirthOrderSlot.orders(birthSlots));
            slots.add(addRenderableWidget(slot));
            birthSlots.add(slot);
            // its variant chevron, shown at its right end while the order picked has variants
            addRenderableWidget(slot.variantButton());
        }
    }

    private void addFilterRow() {
        int y = layout.filterY();
        List<FilterMode> modes = FilterMode.shown(genesButton, newButton);
        for (int i = 0; i < modes.size(); i++) {
            filterButtons.add(addRenderableWidget(new FilterButton(layout.filterX(i, modes.size()), y,
                    layout.filterWidth(i, modes.size()), modes.get(i))));
        }
        for (ViewMode view : ViewMode.values()) {
            viewButtons.add(addRenderableWidget(new ViewButton(layout.viewButtonX(view == ViewMode.LIST), y, view)));
        }
    }

    private void addFooter() {
        Component favorite = Component.translatable("jojo_ripples.lifeform.favorite");
        Component unfavorite = Component.translatable("jojo_ripples.lifeform.unfavorite");
        Component clearNew = Component.translatable("jojo_ripples.lifeform.clear_new");
        Component deleteGene = Component.translatable(POINTS + "genes.delete");
        Component deleteAgain = Component.translatable(POINTS + "genes.delete.confirm");
        int y = layout.buttonsY();
        int lastY = layout.lastButtonsY();
        int gap = GoldExperienceChooseLifeformLayout.GAP;
        int favoriteWidth;
        int clearNewWidth;
        int cancelWidth;
        int doneWidth;
        if (layout.twoFooterRows()) {
            favoriteWidth = clearNewWidth = cancelWidth = doneWidth = (layout.inner() - gap) / 2;
        }
        else {
            favoriteWidth = Math.max(52, Math.max(font.width(favorite), font.width(unfavorite)) + 16);
            clearNewWidth = Math.max(52, font.width(clearNew) + 16);
            cancelWidth = Math.max(52, font.width(CommonComponents.GUI_CANCEL) + 16);
            doneWidth = Math.max(52, font.width(CommonComponents.GUI_DONE) + 16);
            int room = layout.inner() - 3 * gap - 6;
            int needed = favoriteWidth + clearNewWidth + cancelWidth + doneWidth;
            if (needed > room) {
                favoriteWidth = clearNewWidth = cancelWidth = doneWidth = room / 4;
            }
        }
        if (genesTab()) {
            // in the Genes tab the left of the footer deletes the chosen gene, the second press confirming it
            int deleteWidth = layout.twoFooterRows() ? favoriteWidth
                    : Math.min(favoriteWidth + clearNewWidth, Math.max(52, Math.max(font.width(deleteGene), font.width(deleteAgain)) + 16));
            deleteGeneButton = addRenderableWidget(new PaperKit.Action(layout.left(), y, deleteWidth, PaperKit.CONTROL_HEIGHT,
                    deleteGene, this::deleteChosenGene));
            favoriteButton = null;
            clearNewButton = null;
        }
        else {
            deleteGeneButton = null;
            favoriteButton = addRenderableWidget(new PaperKit.Action(layout.left(), y, favoriteWidth, PaperKit.CONTROL_HEIGHT,
                    favorite, () -> {
                        if (selectedLifeformId != null) {
                            toggleFavorite(selectedLifeformId);
                        }
                    }));
            clearNewButton = addRenderableWidget(new PaperKit.Action(layout.left() + favoriteWidth + gap, y, clearNewWidth,
                    PaperKit.CONTROL_HEIGHT, clearNew, () -> {
                        GoldExperienceLifeformState currentState = playerState();
                        if (currentState != null) {
                            PacketDistributor.sendToServer(ClGELifeformUiPacket.clearUnseen());
                            currentState.clearNewUnseenLifeformsFromSync();
                            updateChoiceButtons();
                        }
                    }));
        }
        int right = layout.right();
        cancelButton = addRenderableWidget(new PaperKit.Action(right - doneWidth - gap - cancelWidth, lastY, cancelWidth,
                PaperKit.CONTROL_HEIGHT, CommonComponents.GUI_CANCEL, this::onClose));
        doneButton = addRenderableWidget(new PaperKit.Action(right - doneWidth, lastY, doneWidth, PaperKit.CONTROL_HEIGHT,
                CommonComponents.GUI_DONE, this::done));
    }

    // the choice goes before CLOSE (sent in removed()): the server takes a gene only while the window is open
    private void done() {
        boolean geneListed = selectedGeneId != null && data.genes().stream().anyMatch(gene -> gene.id().equals(selectedGeneId));
        GoldExperienceLifeformSelection.done(genesTab(), selectedLifeformId, listed(selectedLifeformId), selectedGeneId,
                geneListed, playerState(), PacketDistributor::sendToServer);
        if (stagedBirth != null && birthProfileId != null) {
            BirthOrderSlot.save(birthProfileId, stagedBirth);
        }
        onClose();
    }

    /** Whether the window holds a choice Done would save: a kind or gene other than the server's, or changed birth orders. */
    private boolean pending() {
        boolean choice = genesTab() ? geneSelectionDirty && !Objects.equals(selectedGeneId, savedGeneId)
                : selectionDirty && !Objects.equals(selectedLifeformId, savedLifeformId);
        return choice || stagedBirth != null && birthProfileId != null
                && !stagedBirth.equals(ClientBirthPresets.get(birthProfileId));
    }

    /** The header's "Selected:" words, or "Not saved:" while Done would still save the choice. */
    static String selectedKey(boolean pending) {
        return pending ? "jojo_ripples.lifeform.selected.pending" : "jojo_ripples.lifeform.selected";
    }

    @Override
    public void added() {
        super.added();
        GoldExperienceLifeformSelection.open(PacketDistributor::sendToServer);
    }

    @Override
    public void removed() {
        GoldExperienceLifeformSelection.close(PacketDistributor::sendToServer);
        super.removed();
    }

    /** Whether the kind is one of the list in force: only such a kind is chosen, made a favourite or sent. */
    private boolean listed(@Nullable String lifeformId) {
        return lifeformId != null && listedIds.contains(lifeformId);
    }

    private void refreshListed(GoldExperienceLifeformState state, List<EntitySubtype<?>> listed) {
        listedIds.clear();
        listed.forEach(kind -> listedIds.add(kind.getId().toString()));
        rosterRevision = state.rosterRevision();
    }

    private void deleteChosenGene() {
        if (selectedGeneId != null && deletePress.press(selectedGeneId, Util.getMillis())) {
            data.deleteGene(selectedGeneId);
            selectedGeneId = null;
            geneSelectionDirty = true;
        }
        updateChoiceButtons();
    }

    private void setFilterMode(FilterMode filterMode) {
        if (savedFilterMode == filterMode) {
            return;
        }
        boolean tabChanges = (filterMode == FilterMode.GENES) != genesTab();
        savedFilterMode = filterMode;
        deletePress.reset();
        if (tabChanges) {
            // the genes are another list, with taller tiles and their own footer
            list = null;
            revealChosen = true;
            rebuildWidgets();
        }
        else {
            updateChoiceButtons();
        }
    }

    void choose(GoldExperienceChooseLifeformList.Cell cell) {
        if (cell.gene != null) {
            selectedGeneId = cell.id;
            geneSelectionDirty = true;
            deletePress.reset();
        }
        else {
            selectedLifeformId = cell.id;
            selectionDirty = true;
        }
        updateChoiceButtons();
    }

    boolean isChosen(GoldExperienceChooseLifeformList.Cell cell) {
        return cell.id.equals(cell.gene != null ? selectedGeneId : selectedLifeformId);
    }

    boolean isFavorite(String lifeformId) {
        GoldExperienceLifeformState state = playerState();
        return state != null && state.isFavorite(lifeformId);
    }

    boolean isNew(String lifeformId) {
        GoldExperienceLifeformState state = playerState();
        return state != null && state.isNewUnseen(lifeformId);
    }

    private int points(GoldExperienceChooseLifeformList.Cell cell) {
        return cell.gene != null ? cell.gene.points() : data.points(cell.id);
    }

    private Fit fit(GoldExperienceChooseLifeformList.Cell cell) {
        if (cell.gene != null) {
            return LifeformTileLook.fit(data.budget(), cell.gene.points(), cell.gene.humanoid(), data.makesHumanoids());
        }
        return LifeformTileLook.fit(data.budget(), data.points(cell.id), data.humanoid(cell.id), data.makesHumanoids());
    }

    /** How a choice looks; {@code cursor}: under the mouse or the keyboard. */
    LifeformTileLook look(GoldExperienceChooseLifeformList.Cell cell, boolean cursor) {
        return LifeformTileLook.of(fit(cell), points(cell), isChosen(cell), cursor, cell.gene == null && isNew(cell.id));
    }

    /** A list row's "12 points", or a humanoid's "Requiem only · 3 points"; null when there is nothing to say. */
    @Nullable
    MutableComponent rowPoints(GoldExperienceChooseLifeformList.Cell cell) {
        int points = points(cell);
        MutableComponent text = points > 0 ? LifeformPointsMeter.points(points) : null;
        if (fit(cell) == Fit.HUMANOID) {
            MutableComponent words = Component.translatable(POINTS + "status.humanoid");
            return text != null ? words.append(" · ").append(text) : words;
        }
        return text;
    }

    int rowPointsColor(GoldExperienceChooseLifeformList.Cell cell) {
        return fit(cell).paperColor();
    }

    /** "Coco Jumbo Turtle (gene)". */
    static Component geneName(LifeformBudgetData.Gene gene) {
        return Component.translatable(POINTS + "gene.name", gene.name());
    }

    /** "21 s", a copy's time limit in whole seconds. */
    static Component seconds(long ticks) {
        return Component.translatable(POINTS + "gene.seconds", Math.max(0L, ticks) / 20L);
    }

    /** The time icon and a copy's time limit, under a gene's tile. */
    static Component timeLimit(LifeformBudgetData.Gene gene) {
        return Component.literal(IconSymbols.TIME + " ").append(seconds(gene.timeLimitTicks()));
    }

    @Override
    public void tick() {
        super.tick();
        if (holdsButton) {
            if (!isKeyBeingHeld()) {
                holdsButton = false;
            }
            else if (++ticksKeyHeld == 5) {
                holdMode = true;
            }
        }
        if (data.genesUsable() != genesButton || data.creativeList() == newButton) {
            // the Genes tab comes with the highest Resolve and goes when it is lost; New goes with the kinds met
            savedFilterMode = FilterMode.inForce(savedFilterMode, data.genesUsable(), !data.creativeList());
            list = null;
            rebuildWidgets();
            return;
        }
        GoldExperienceLifeformState state = playerState();
        if (state != null && rosterRevision != state.rosterRevision() && minecraft.level != null) {
            refreshListed(state, state.visibleLifeforms(minecraft.level));
            if (!selectionDirty || !listed(selectedLifeformId)) {
                selectedLifeformId = null;
                selectionDirty = false;
                revealChosen = true;
            }
            updateChoiceButtons();
        }
        else if (genesTab()) {
            updateChoiceButtons();
        }
    }

    private boolean isKeyBeingHeld() {
        if (keyHeld == null) {
            return false;
        }

        InputConstants.Key vanillaKey = keyHeld.getVanillaKey();
        long window = Minecraft.getInstance().getWindow().getWindow();
        return switch (vanillaKey.getType()) {
            case MOUSE -> GLFW.glfwGetMouseButton(window, vanillaKey.getValue()) == GLFW.GLFW_PRESS;
            case KEYSYM -> GLFW.glfwGetKey(window, vanillaKey.getValue()) == GLFW.GLFW_PRESS;
            case SCANCODE -> false;
        };
    }

    private void updateChoiceButtons() {
        GoldExperienceLifeformState state = playerState();
        if (genesTab()) {
            List<LifeformBudgetData.Gene> library = data.genes();
            visibleGenes = library.stream().filter(this::shown).toList();
            if (selectedGeneId != null && library.stream().noneMatch(gene -> gene.id().equals(selectedGeneId))) {
                selectedGeneId = null;
            }
        }
        else if (state != null && Minecraft.getInstance().level != null) {
            List<EntitySubtype<?>> listed = state.visibleLifeforms(Minecraft.getInstance().level);
            refreshListed(state, listed);
            visibleChoices = filterChoices(listed, state);
        }
        else {
            visibleChoices = List.of();
        }
        if (selectedLifeformId == null && state != null && Minecraft.getInstance().level != null) {
            selectedLifeformId = state.selectedOrFirstMetId(Minecraft.getInstance().level);
        }
        if (list != null) {
            String chosen = genesTab() ? selectedGeneId : selectedLifeformId;
            if (genesTab()) {
                list.showGenes(visibleGenes);
            }
            else {
                list.show(visibleChoices);
            }
            if (revealChosen && chosen != null) {
                list.reveal(chosen);
                revealChosen = false;
            }
        }

        boolean hasSelectedMet = state != null && listed(selectedLifeformId);
        if (doneButton != null) {
            doneButton.active = genesTab() ? selectedGeneId != null : hasSelectedMet;
        }
        if (favoriteButton != null) {
            favoriteButton.active = hasSelectedMet;
            boolean favorite = hasSelectedMet && state.isFavorite(selectedLifeformId);
            favoriteButton.setMessage(Component.translatable(favorite
                    ? "jojo_ripples.lifeform.unfavorite"
                    : "jojo_ripples.lifeform.favorite"));
        }
        if (clearNewButton != null) {
            clearNewButton.active = state != null && state.hasAnyNewUnseenLifeforms();
        }
        if (deleteGeneButton != null) {
            deleteGeneButton.active = selectedGeneId != null;
            boolean armed = selectedGeneId != null && deletePress.armed(selectedGeneId, Util.getMillis());
            deleteGeneButton.setMessage(Component.translatable(POINTS + (armed ? "genes.delete.confirm" : "genes.delete")));
        }
        if (clearSearchButton != null) {
            clearSearchButton.active = searchBox != null && !searchBox.getValue().isEmpty();
        }
        for (FilterButton button : filterButtons) {
            boolean on = button.mode == savedFilterMode;
            button.setPressed(on);
            button.active = !on;
        }
        for (ViewButton button : viewButtons) {
            boolean on = button.view == savedViewMode;
            button.setPressed(on);
            button.active = !on;
        }
    }

    private List<EntitySubtype<?>> filterChoices(List<EntitySubtype<?>> choices, GoldExperienceLifeformState state) {
        return choices.stream()
                .filter(choice -> filterModeMatches(state, choice))
                .filter(choice -> kindMatches(query, choice.getDescription().getString(), choice.getId().toString()))
                .toList();
    }

    private static boolean filterModeMatches(GoldExperienceLifeformState state, EntitySubtype<?> choice) {
        String id = choice.getId().toString();
        return switch (savedFilterMode) {
            case ALL, GENES -> true;
            case FAVORITES -> state.isFavorite(id);
            case NEW -> state.isNewUnseen(id);
        };
    }

    /** A kind by its name, its id and its mod (mod:); the same words as every list of the menu. */
    static boolean kindMatches(SearchQuery query, String name, String id) {
        return query.isEmpty() || query.matchesId(name, id, SearchQuery.modName(SearchQuery.namespace(id)));
    }

    /** A gene by its creature's name, its kind's name and id, its mod, and its Stand's name. */
    static boolean geneMatches(SearchQuery query, String name, String kindName, String kindId, @Nullable String standName) {
        if (query.isEmpty()) {
            return true;
        }
        String modName = SearchQuery.modName(SearchQuery.namespace(kindId));
        return standName != null ? query.matchesId(name, kindId, modName, kindName, standName)
                : query.matchesId(name, kindId, modName, kindName);
    }

    private boolean shown(LifeformBudgetData.Gene gene) {
        EntitySubtype<?> kind = kindOf(gene);
        String kindName = kind != null ? kind.getDescription().getString() : "";
        String standName = gene.standId() != null ? LifeformStandHead.name(gene.standId()).getString() : null;
        return geneMatches(query, gene.name().getString(), kindName, gene.kindId(), standName);
    }

    @Nullable
    private static EntitySubtype<?> kindOf(LifeformBudgetData.Gene gene) {
        try {
            return EntitySubtype.getSubtype(new rotp.core.util.mc.entitysubtype.SubtypeResourceLocation(gene.kindId()));
        }
        catch (RuntimeException notAnId) {
            return null;
        }
    }

    @Nullable
    private static GoldExperienceLifeformState playerState() {
        return Minecraft.getInstance().player != null
                ? GoldExperienceLifeformState.get(Minecraft.getInstance().player)
                : null;
    }

    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.renderBackground(graphics, mouseX, mouseY, partialTick);
        graphics.blitSprite(PaperKit.WINDOW, layout.x(), layout.y(), layout.width(), layout.height());
    }

    @Override
    public void render(GuiGraphics gui, int mouseX, int mouseY, float partialTick) {
        super.render(gui, mouseX, mouseY, partialTick);
        renderHeader(gui);
        renderEmptyMessage(gui);
        renderFooterText(gui);
        renderTooltips(gui, mouseX, mouseY);
        for (BirthOrderSlot slot : birthSlots) {
            slot.offerHoverTips(hoverTip, mouseX, mouseY);
        }
        hoverTip.render(gui, font, mouseX, mouseY);
        birthMenu.render(gui, font, mouseX, mouseY);
        if (!holdsButton && holdMode) {
            onClose();
        }
    }

    // what the header says of the chosen one: its name, the points it takes and how it stands, or null for none
    private record Chosen(Component name, int points, Fit fit) {}

    @Nullable
    private Chosen chosen() {
        if (genesTab()) {
            LifeformBudgetData.Gene gene = data.genes().stream().filter(g -> g.id().equals(selectedGeneId)).findFirst()
                    .orElse(null);
            if (gene == null) {
                return null;
            }
            return new Chosen(geneName(gene), gene.points(),
                    LifeformTileLook.fit(data.budget(), gene.points(), gene.humanoid(), data.makesHumanoids()));
        }
        GoldExperienceLifeformState state = playerState();
        if (state == null || !state.hasAnyMetLifeforms() || selectedLifeformId == null) {
            return null;
        }
        return new Chosen(rotp.core.impl.stands.goldexperience.GoldExperienceLifeforms.displayName(selectedLifeformId),
                data.points(selectedLifeformId),
                LifeformTileLook.fit(data.budget(), data.points(selectedLifeformId), data.humanoid(selectedLifeformId),
                        data.makesHumanoids()));
    }

    private void renderHeader(GuiGraphics graphics) {
        int x = layout.x();
        int y = layout.y();
        Component name = title.copy().withStyle(ChatFormatting.BOLD);
        LifeformBudgetView budget = data.budget();
        Chosen chosen = chosen();
        meterBox = null;
        if (layout.summaryLine()) {
            int titleWidth = font.width(name);
            PaperKit.text(graphics, font, name, x + (layout.width() - titleWidth) / 2, layout.titleY(), PaperKit.INK);
            if (data.creativeList()) {
                // beside the centred title, never into it
                String creative = PaperKit.oneLine(font, Component.translatable(POINTS + "creative").getString(),
                        (layout.inner() - titleWidth) / 2 - 6);
                PaperKit.text(graphics, font, Component.literal(creative), layout.right() - font.width(creative), layout.titleY(),
                        PaperKit.INK_FAINT);
            }
            int lineRight = layout.right();
            if (budget.known()) {
                int withLabel = font.width(LifeformPointsMeter.label()) + LifeformPointsMeter.GAP + meterWithoutLabel(budget);
                SelectedParts parts = chosen != null ? selectedParts(chosen) : null;
                boolean label = parts == null ? layout.meterLabel(withLabel)
                        : layout.meterLabel(withLabel, parts.prefix(), parts.name(), parts.pointsWidth(), parts.statusWidth());
                lineRight = renderMeter(graphics, layout.summaryY(), budget, chosen, label);
            }
            renderSelected(graphics, chosen, layout.left(), layout.summaryY(), lineRight);
        }
        else {
            String shownTitle = PaperKit.oneLine(font, name.getString(), layout.inner() / 2);
            PaperKit.text(graphics, font, Component.literal(shownTitle).withStyle(ChatFormatting.BOLD), layout.left(),
                    layout.titleY(), PaperKit.INK);
            int lineRight = budget.known() ? renderMeter(graphics, layout.titleY(), budget, chosen, false) : layout.right();
            renderSelected(graphics, chosen, layout.left() + font.width(shownTitle) + 8, layout.titleY(), lineRight);
        }
        int lineY = layout.listTop() - 3;
        graphics.fill(x + 8, lineY, x + layout.width() - 8, lineY + 1, PaperKit.LINE_SOFT);
        int footerY = layout.footerTop();
        graphics.fill(x + 8, footerY, x + layout.width() - 8, footerY + 1, PaperKit.LINE_SOFT);
    }

    private int meterWithoutLabel(LifeformBudgetView budget) {
        return LifeformPointsMeter.LENGTH + LifeformPointsMeter.GAP + font.width(LifeformPointsMeter.amount(budget));
    }

    // the meter ending at the window's right on this line of text; where the words before it must end
    private int renderMeter(GuiGraphics graphics, int textY, LifeformBudgetView budget, @Nullable Chosen chosen, boolean label) {
        int barY = textY - (LifeformPointsMeter.HEIGHT - 7) / 2;
        LifeformPointsMeter.Layout meter = LifeformPointsMeter.render(graphics, font, layout.right(), barY, budget,
                chosen != null ? chosen.points() : 0, chosen != null ? chosen.fit() : Fit.FITS, LifeformPointsMeter.standRgb(),
                label);
        meterBox = new ScreenRectangle(meter.left(), textY - 1, layout.right() - meter.left(), 9);
        return meter.left() - GoldExperienceChooseLifeformLayout.GAP;
    }

    // the parts of "Selected: Horse · 12 points  Only 9 left" and their widths: the status is null when there is none to say
    private record SelectedParts(Component points, @Nullable Component status, boolean lock, int prefix, int name,
            int pointsWidth, int statusWidth) {}

    private SelectedParts selectedParts(Chosen chosen) {
        Component points = chosen.points() > 0
                ? Component.literal(" · ").append(LifeformPointsMeter.points(chosen.points())) : Component.empty();
        Component status = statusWords(data.budget(), chosen.fit());
        boolean lock = status != null && (chosen.fit() == Fit.TOO_BIG || chosen.fit() == Fit.HUMANOID);
        int statusWidth = status == null ? 0 : 4 + (lock ? 10 : 0) + font.width(status);
        return new SelectedParts(points, status, lock, font.width(Component.translatable(selectedKey(pending()), "")),
                font.width(chosen.name()), font.width(points), statusWidth);
    }

    // "Selected: Horse · 12 points  Only 9 left": the name gives way first, then the status, then the points
    private void renderSelected(GuiGraphics graphics, @Nullable Chosen chosen, int x, int y, int right) {
        if (right - x < GoldExperienceChooseLifeformLayout.NAME_MIN) {
            return;
        }
        if (chosen == null) {
            if (genesTab()) {
                return;
            }
            String none = PaperKit.oneLine(font, Component.translatable("jojo_ripples.lifeform.none").getString(), right - x);
            PaperKit.text(graphics, font, Component.literal(none), x, y, PaperKit.INK_SOFT);
            return;
        }
        SelectedParts parts = selectedParts(chosen);
        Component points = parts.points();
        Component status = parts.status();
        boolean lock = parts.lock();
        GoldExperienceChooseLifeformLayout.Summary fit = GoldExperienceChooseLifeformLayout.summary(right - x, parts.prefix(),
                parts.name(), parts.pointsWidth(), parts.statusWidth());
        String name = PaperKit.oneLine(font, chosen.name().getString(), Math.max(8, fit.nameWidth()));
        boolean pending = pending();
        Component selected = Component.translatable(selectedKey(pending), name);
        PaperKit.text(graphics, font, selected, x, y, pending ? PaperKit.PENDING : PaperKit.INK_SOFT);
        int at = x + font.width(selected);
        if (fit.points()) {
            PaperKit.text(graphics, font, points, at, y, PaperKit.INK_SOFT);
            at += font.width(points);
        }
        if (fit.status() && status != null) {
            at += 4;
            int color = chosen.fit().statusColor();
            if (lock) {
                PaperKit.glyph(graphics, PaperKit.Glyph.LOCK, at, y - 1, color);
                at += 10;
            }
            PaperKit.text(graphics, font, status, at, y, color);
        }
    }

    // a fit's words; without a known budget only a humanoid's, which needs none
    @Nullable
    private Component statusWords(LifeformBudgetView budget, Fit fit) {
        return fit == Fit.HUMANOID || budget.known() ? LifeformPointsMeter.status(budget, fit) : null;
    }

    private void renderEmptyMessage(GuiGraphics graphics) {
        if (genesTab() ? !visibleGenes.isEmpty() : !visibleChoices.isEmpty()) {
            return;
        }
        GoldExperienceLifeformState state = playerState();
        Component text;
        if (genesTab()) {
            text = data.genes().isEmpty() ? emptyGenesLine(data.hiddenGenes()) : Component.translatable(TEXT + "no_match");
        }
        else {
            text = state != null && state.hasAnyMetLifeforms() ? Component.translatable(TEXT + "no_match")
                    : Component.translatable("jojo_ripples.lifeform.none");
        }
        List<FormattedCharSequence> lines = PaperKit.fit(font, text.getString(), layout.inner() - 20, 3);
        int y = (layout.listTop() + layout.listBottom()) / 2 - lines.size() * 5;
        for (FormattedCharSequence line : lines) {
            PaperKit.text(graphics, font, line, layout.x() + (layout.width() - font.width(line)) / 2, y, PaperKit.INK_SOFT);
            y += 10;
        }
    }

    // the Genes tab's footer: "Genes 8 / 16" beside the delete button (amber when full), or the question it asks
    private void renderFooterText(GuiGraphics graphics) {
        geneCountBox = null;
        if (deleteGeneButton == null) {
            return;
        }
        int x = deleteGeneButton.getRight() + 6;
        int right = layout.twoFooterRows() || cancelButton == null ? layout.right() : cancelButton.getX() - 6;
        boolean armed = selectedGeneId != null && deletePress.armed(selectedGeneId, Util.getMillis());
        int count = data.genes().size();
        int hidden = data.hiddenGenes();
        Component text = armed ? Component.translatable(POINTS + "genes.delete.question")
                : geneCountLine(count, data.geneCap(), hidden);
        int color = armed || count >= data.geneCap() ? PaperKit.PENDING : PaperKit.INK_SOFT;
        String shown = PaperKit.oneLine(font, text.getString(), right - x);
        PaperKit.text(graphics, font, Component.literal(shown), x, deleteGeneButton.getY() + 5, color);
        if (!armed && hidden > 0) {
            geneCountBox = new ScreenRectangle(x, deleteGeneButton.getY() + 4, font.width(shown), 10);
        }
    }

    /** The Genes tab's count: "Genes 8 / 16", and the undead genes hidden while the server refuses undead lifeforms. */
    static Component geneCountLine(int count, int cap, int hidden) {
        return hidden > 0 ? Component.translatable(POINTS + "genes.count.hidden", count, cap, hidden)
                : Component.translatable(POINTS + "genes.count", count, cap);
    }

    /** What the Genes tab says with no gene to show: how to get one, or that the library's undead genes are hidden. */
    static Component emptyGenesLine(int hidden) {
        return hidden > 0 ? Component.translatable(POINTS + "genes.empty.hidden", hidden)
                : Component.translatable(POINTS + "genes.empty");
    }

    private void renderTooltips(GuiGraphics graphics, int mouseX, int mouseY) {
        long now = Util.getMillis();
        Object hovered = null;
        List<Component> text = null;
        ScreenRectangle anchor = null;
        GoldExperienceChooseLifeformList.Cell cell = list != null ? list.cellAt(mouseX, mouseY) : null;
        ViewButton view = viewButtons.stream().filter(button -> button.isMouseOver(mouseX, mouseY)).findFirst().orElse(null);
        if (cell != null) {
            hovered = cell;
        }
        else if (searchBox != null && searchBox.isMouseOver(mouseX, mouseY) && !searchBox.isFocused()) {
            hovered = searchBox;
        }
        else if (clearSearchButton != null && clearSearchButton.active && clearSearchButton.isMouseOver(mouseX, mouseY)) {
            hovered = clearSearchButton;
        }
        else if (view != null) {
            hovered = view;
        }
        else if (meterBox != null && meterBox.containsPoint(mouseX, mouseY)) {
            hovered = meterBox;
        }
        else if (geneCountBox != null && geneCountBox.containsPoint(mouseX, mouseY)) {
            hovered = geneCountBox;
        }
        // by value: the meter's and the gene count's boxes are made anew each frame
        if (!Objects.equals(hovered, hoverTarget)) {
            hoverTarget = hovered;
            hoverSince = now;
        }
        if (hovered != null && now - hoverSince >= TOOLTIP_DELAY_MILLIS) {
            if (hovered == cell) {
                text = choiceTooltip(cell);
                anchor = cellRectangle(cell, mouseX);
            }
            else if (hovered == searchBox) {
                text = List.of(LifeformTooltip.ink(Component.translatable(TEXT + "search_tip")));
                anchor = rectangle(searchBox);
            }
            else if (hovered == clearSearchButton) {
                text = List.of(LifeformTooltip.ink(Component.translatable(TEXT + "clear_search")));
                anchor = rectangle(clearSearchButton);
            }
            else if (hovered == view) {
                text = List.of(LifeformTooltip.ink(view.view.label()));
                anchor = rectangle(view);
            }
            else if (hovered == geneCountBox) {
                text = List.of(LifeformTooltip.ink(Component.translatable(POINTS + "genes.hidden.tooltip", data.hiddenGenes())));
                anchor = geneCountBox;
            }
            else {
                text = meterTooltip();
                anchor = meterBox;
            }
        }
        else if (hovered == null && minecraft.getLastInputType().isKeyboard() && list != null && list.focusedCell() != null
                && getFocused() == list) {
            GoldExperienceChooseLifeformList.Cell focused = list.focusedCell();
            text = choiceTooltip(focused);
            anchor = cellRectangle(focused, focused.getX() + focused.getWidth() / 2);
        }
        if (text == null || anchor == null) {
            return;
        }
        int wrap = Math.min(220, Math.max(120, width - 40));
        LifeformTooltip.render(graphics, font, text, wrap, new BelowOrAboveWidgetTooltipPositioner(anchor), mouseX, mouseY);
    }

    private List<Component> meterTooltip() {
        long now = minecraft.level != null ? minecraft.level.getGameTime() : 0L;
        List<Component> lines = new ArrayList<>();
        List<Component> meter = LifeformPointsMeter.tooltip(data.budget(), now);
        for (int i = 0; i < meter.size(); i++) {
            lines.add(meter.get(i).getStyle().getColor() != null ? meter.get(i)
                    : LifeformTooltip.line(meter.get(i), i == 0 ? PaperKit.INK : i == meter.size() - 1 ? PaperKit.INK_FAINT
                            : PaperKit.INK_SOFT));
        }
        return lines;
    }

    private List<Component> choiceTooltip(GoldExperienceChooseLifeformList.Cell cell) {
        // the server counts its size, health, attack and traits: asked once, the first time its tooltip shows
        data.ask(cell.gene != null ? cell.gene.kindId() : cell.id, cell.gene != null ? cell.gene.id() : null);
        return cell.gene != null ? geneTooltip(cell.gene) : kindTooltip(cell);
    }

    // name, mod; points, size, health and attack; humanoid; how it stands; the hint
    private List<Component> kindTooltip(GoldExperienceChooseLifeformList.Cell cell) {
        List<Component> lines = new ArrayList<>();
        lines.add(LifeformTooltip.ink(cell.name()).withStyle(ChatFormatting.BOLD));
        lines.add(LifeformTooltip.line(Component.literal(SearchQuery.modName(SearchQuery.namespace(cell.id))), PaperKit.INK_FAINT));
        int points = data.points(cell.id);
        if (points > 0) {
            lines.add(LifeformTooltip.line(Component.translatable(POINTS + "kind.points", points), PaperKit.INK_SOFT));
        }
        LifeformBudgetData.KindFacts facts = data.facts(cell.id);
        if (facts != null) {
            addFacts(lines, facts, LifeformBudgetData.Weakening.NONE);
        }
        if (data.humanoid(cell.id)) {
            lines.add(LifeformTooltip.line(Component.translatable(POINTS + (data.makesHumanoids()
                    ? "humanoid.requiem" : "status.humanoid.tooltip")), PaperKit.ACCENT));
        }
        addUndeadNote(lines, data.allowedUndead(cell.id));
        addStatus(lines, fit(cell), points);
        lines.add(LifeformTooltip.line(Component.translatable(TEXT + "hint"), PaperKit.INK_FAINT));
        return lines;
    }

    // the gene's creature, its Stand and Resolve; points with the Stand's share; facts as the copy has them; its time;
    // how Gold Experience weakens it; how it stands; the hint
    private List<Component> geneTooltip(LifeformBudgetData.Gene gene) {
        List<Component> lines = new ArrayList<>();
        lines.add(LifeformTooltip.ink(geneName(gene)).withStyle(ChatFormatting.BOLD));
        if (gene.standId() != null) {
            lines.add(LifeformTooltip.line(Component.translatable(POINTS + "gene.stand", LifeformStandHead.name(gene.standId()),
                    gene.standResolve()), PaperKit.INK_SOFT));
            lines.add(LifeformTooltip.line(Component.translatable(POINTS + "gene.points", gene.points(),
                    gene.points() - gene.standPoints(), gene.standPoints()), PaperKit.INK_SOFT));
        }
        else {
            lines.add(LifeformTooltip.line(Component.translatable(POINTS + "kind.points", gene.points()), PaperKit.INK_SOFT));
        }
        if (gene.facts() != null) {
            addFacts(lines, gene.facts(), gene.weakening());
        }
        lines.add(Component.empty().append(LifeformTooltip.icon(IconSymbols.TIME)).append(LifeformTooltip.line(
                Component.translatable(POINTS + "gene.time", gene.timeLimitTicks() / 20L), PaperKit.INK_SOFT)));
        LifeformBudgetData.Weakening weakening = gene.weakening();
        if (weakening.weakens()) {
            lines.add(LifeformTooltip.line(Component.translatable(POINTS + "gene.weakened", percent(weakening.health()),
                    percent(weakening.attack()), percent(weakening.stand())), PaperKit.INK_SOFT));
        }
        if (gene.humanoid() && !data.makesHumanoids()) {
            lines.add(LifeformTooltip.line(Component.translatable(POINTS + "status.humanoid.tooltip"), PaperKit.ACCENT));
        }
        addUndeadNote(lines, data.allowedUndead(gene.kindId()));
        addStatus(lines, LifeformTileLook.fit(data.budget(), gene.points(), gene.humanoid(), data.makesHumanoids()),
                gene.points());
        lines.add(LifeformTooltip.line(Component.translatable(POINTS + "gene.hint"), PaperKit.INK_FAINT));
        return lines;
    }

    // an undead kind or gene is listed only while the server allows undead lifeforms; its tooltip says so
    static void addUndeadNote(List<Component> lines, boolean allowedUndead) {
        if (allowedUndead) {
            lines.add(LifeformTooltip.line(Component.translatable(POINTS + "undead"), PaperKit.INK_SOFT));
        }
    }

    static String percent(float share) {
        return Math.round(share * 100F) + "%";
    }

    private static void addFacts(List<Component> lines, LifeformBudgetData.KindFacts facts, LifeformBudgetData.Weakening weakening) {
        lines.add(LifeformTooltip.factsLine(facts, weakening, PaperKit.INK_SOFT));
        if (!facts.traits().isEmpty()) {
            MutableComponent traits = Component.empty();
            for (int i = 0; i < facts.traits().size(); i++) {
                traits.append(i == 0 ? Component.empty() : Component.translatable(POINTS + "traits.separator"))
                        .append(facts.traits().get(i));
            }
            lines.add(LifeformTooltip.line(Component.translatable(POINTS + "traits", traits), PaperKit.INK_SOFT));
        }
    }

    // how it stands against the points, in the status's colour, and how points are freed while it waits
    private void addStatus(List<Component> lines, Fit fit, int points) {
        LifeformBudgetView budget = data.budget();
        if (fit == Fit.HUMANOID) {
            return;
        }
        if (budget.known()) {
            lines.add(LifeformTooltip.line(LifeformPointsMeter.statusTooltip(budget, fit, points), fit.statusColor()));
            if (fit == Fit.WAITS) {
                lines.add(LifeformTooltip.line(Component.translatable(POINTS + "tooltip.release"), PaperKit.INK_SOFT));
            }
        }
    }

    @Nullable
    private ScreenRectangle cellRectangle(GoldExperienceChooseLifeformList.Cell cell, int anchorX) {
        if (list == null) {
            return null;
        }
        int top = cell.getY();
        if (top + cell.getHeight() < list.getY() || top > list.getBottom()) {
            return null;
        }
        int clampedTop = Mth.clamp(top, list.getY(), list.getBottom());
        int clampedBottom = Mth.clamp(top + cell.getHeight(), list.getY(), list.getBottom());
        return new ScreenRectangle(anchorX, clampedTop, 1, Math.max(1, clampedBottom - clampedTop));
    }

    private static ScreenRectangle rectangle(AbstractWidget widget) {
        return new ScreenRectangle(widget.getX(), widget.getY(), widget.getWidth(), widget.getHeight());
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (birthMenu.mouseClicked(mouseX, mouseY, button)) {
            return true;
        }
        if (button == GLFW.GLFW_MOUSE_BUTTON_RIGHT && list != null) {
            GoldExperienceChooseLifeformList.Cell cell = list.cellAt(mouseX, mouseY);
            if (cell != null && cell.gene == null) {
                toggleFavorite(cell.id);
                return true;
            }
        }
        hoverTip.cancel();
        if (super.mouseClicked(mouseX, mouseY, button)) {
            hoverSince = Long.MAX_VALUE;
            return true;
        }
        return closeOnSecondClick(ClientKey.make(InputConstants.Type.MOUSE, button));
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        hoverTip.cancel();
        return birthMenu.mouseScrolled(scrollY) || super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        hoverTip.cancel();
        return birthMenu.mouseDragged(mouseY, button) || super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        return birthMenu.mouseReleased(button) || super.mouseReleased(mouseX, mouseY, button);
    }

    // the open birth menu keeps the keys from the search
    @Override
    public boolean charTyped(char codePoint, int modifiers) {
        return birthMenu.isOpen() || super.charTyped(codePoint, modifiers);
    }

    private void toggleFavorite(String lifeformId) {
        GoldExperienceLifeformState currentState = playerState();
        if (currentState == null || !listed(lifeformId)) {
            return;
        }
        if (currentState.isFavorite(lifeformId)) {
            PacketDistributor.sendToServer(ClGELifeformUiPacket.removeFavorite(lifeformId));
            currentState.setFavoriteFromSync(lifeformId, false);
        }
        else {
            PacketDistributor.sendToServer(ClGELifeformUiPacket.addFavorite(lifeformId));
            currentState.setFavoriteFromSync(lifeformId, true);
        }
        updateChoiceButtons();
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (birthMenu.keyPressed(keyCode)) {
            return true;
        }
        // a letter typed into the search is not the key that opened the window
        if (!(getFocused() instanceof EditBox) && closeOnSecondClick(ClientKey.make(keyCode == GLFW.GLFW_KEY_UNKNOWN
                ? InputConstants.Type.SCANCODE
                : InputConstants.Type.KEYSYM, keyCode == GLFW.GLFW_KEY_UNKNOWN ? scanCode : keyCode))) {
            return true;
        }
        // Page Up / Page Down turn the list's pages even from the search; Home and End stay the field's while it has the keys
        if (list != null && list.pageKey(keyCode, getFocused())) {
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    private boolean closeOnSecondClick(ClientKey keyPressed) {
        if (!holdMode && keyHeld != null && keyHeld.equals(keyPressed)) {
            onClose();
            return true;
        }
        return false;
    }

    /** One of the All / Favourites / New / Genes filters: the one in force is the paper's sunken button. */
    private final class FilterButton extends PaperKit.Action {
        private final FilterMode mode;

        private FilterButton(int x, int y, int width, FilterMode mode) {
            super(x, y, width, PaperKit.CONTROL_HEIGHT, mode.label(), () -> setFilterMode(mode));
            this.mode = mode;
        }
    }

    /** The grid or the list view, by 1.16's two icons: the view shown is sunken. */
    private final class ViewButton extends PaperKit.Action {
        private final ViewMode view;

        private ViewButton(int x, int y, ViewMode view) {
            super(x, y, PaperKit.CONTROL_HEIGHT, PaperKit.CONTROL_HEIGHT, Component.empty(), () -> {
                savedViewMode = view;
                // the other view starts at the top, with the chosen one in sight
                list = null;
                revealChosen = true;
                rebuildWidgets();
            });
            this.view = view;
        }

        @Override
        public void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
            super.renderWidget(graphics, mouseX, mouseY, partialTick);
            RenderSystem.enableBlend();
            graphics.blitSprite(view.icon, getX() + (width - 16) / 2, getY() + (height - 16) / 2, 16, 16);
        }

        @Override
        protected MutableComponent createNarrationMessage() {
            return wrapDefaultNarrationMessage(view.label());
        }
    }
}
