package rotp.core.client.ui.screen_jojomenu;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.function.ToIntFunction;

import javax.annotation.Nullable;

import org.lwjgl.glfw.GLFW;

import rotp.core.api.creature.CommanderProfile;
import rotp.core.api.creature.CreatureOrders;
import rotp.core.client.ClientProxy;
import rotp.core.client.creature.ClientBirthPresets;
import rotp.core.client.input.InputHandler;
import rotp.core.client.input.controlscheme.ClientKey;
import rotp.core.client.standskin.StandSkinsLoader;
import rotp.core.client.textsymbols.IconSymbols;
import rotp.core.client.ui.ScreenLetsUseWASD;
import rotp.core.client.ui.hamonkit.HamonLayout;
import rotp.core.client.ui.hamonkit.HamonLayout.Box;
import rotp.core.client.ui.hamonkit.HamonSlotGrid;
import rotp.core.client.ui.hamonkit.HamonTheme;
import rotp.core.client.ui.hamonkit.HamonThemes;
import rotp.core.client.ui.hamonkit.HamonWindow;
import rotp.core.client.ui.hamonkit.ModGroups;
import rotp.core.client.ui.utils.HoverTip;
import rotp.core.client.ui.utils.ScrollGrip;
import rotp.core.client.ui.utils.SearchQuery;
import rotp.core.config.client.screen.PaperKit;
import rotp.core.core.JojoMod;
import rotp.core.impl.stands.goldexperience.GoldExperienceBirthOrders;
import rotp.core.impl.stands.goldexperience.GoldExperienceExtractGeneAbility;
import rotp.core.impl.stands.goldexperience.GoldExperienceLifeformState;
import rotp.core.impl.stands.goldexperience.GoldExperienceLifeformVariants;
import rotp.core.impl.stands.goldexperience.GoldExperienceLifeforms;
import rotp.core.impl.stands.goldexperience.client.LifeformBudgetData;
import rotp.core.impl.stands.goldexperience.client.LifeformBudgetSync;
import rotp.core.impl.stands.goldexperience.client.LifeformBudgetView;
import rotp.core.impl.stands.goldexperience.client.LifeformBudgetView.Fit;
import rotp.core.impl.stands.goldexperience.client.LifeformPointsMeter;
import rotp.core.impl.stands.goldexperience.client.LifeformSlotIcon;
import rotp.core.impl.stands.goldexperience.client.LifeformStandHead;
import rotp.core.impl.stands.goldexperience.client.LifeformTileLook;
import rotp.core.impl.stands.goldexperience.client.LifeformTooltip;
import rotp.core.impl.stands.goldexperience.client.LifeformVariantsView;
import rotp.core.network.c2s.ClGELifeformUiPacket;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.util.mc.entitysubtype.EntitySubtype;
import rotp.core.util.mc.entitysubtype.SubtypeResourceLocation;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.systems.RenderSystem;

import net.minecraft.ChatFormatting;
import net.minecraft.Util;
import net.minecraft.client.InputType;
import net.minecraft.ResourceLocationException;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.tooltip.DefaultTooltipPositioner;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * Choose Lifeform in the Hamon window, as 1.16 drew its lifeform grid: the creatures met in slots, grouped under their
 * mods (Minecraft first), each drawn as its model; above them the life points and the one chosen, and on the long bar
 * the points held and what the one under the cursor would add. Tabs at the left: All, Favourites, New (marked while there
 * are new ones) and Genes once the user may draw on them. A click or Enter chooses and closes; a kind with variants or a
 * baby form first opens a strip of them under its row. A right click marks a favourite, or in the Genes tab deletes a
 * gene at its second press. Holding the key that opened the window and letting go chooses the one under the cursor, as
 * 1.16 did. The New marks go when the window closes; a birth order is saved as it changes.
 */
public class GoldExperienceChooseLifeformScreen extends Screen implements ScreenLetsUseWASD {
    private static final String TEXT = "jojo_ripples.choose_lifeform.";
    private static final String POINTS = LifeformPointsMeter.TEXT;
    static final ResourceLocation LIFEFORM_CHOOSE = JojoMod.resLoc("textures/gui/lifeform_choose.png");
    private static final ResourceLocation TEXT_FIELD = ResourceLocation.withDefaultNamespace("widget/text_field");
    private static final ResourceLocation TEXT_FIELD_FOCUSED = ResourceLocation.withDefaultNamespace("widget/text_field_highlighted");
    private static final int TOOLTIP_WRAP = 200;
    /** Over the creatures' models (an item is drawn at 150): the marks and the Stand heads. */
    private static final float MARKS_Z = 300F;
    private static final int PITCH = GoldExperienceChooseLifeformLayout.PITCH;
    private static final int SLOT = GoldExperienceChooseLifeformLayout.SLOT;
    private static final String ITEM_KEY = "item:";
    private static final String STRIP_KEY = "strip:";
    private static final String LEAD_KEY = "lead:";
    private static String savedSearchFilter = "";
    private static FilterMode savedFilterMode = FilterMode.ALL;
    private static ViewMode savedViewMode = ViewMode.GRID;

    @Nullable private final ClientKey keyHeld;
    private final LifeformBudgetData data = new LifeformBudgetSync(PacketDistributor::sendToServer);
    private LifeformVariantsView variants = LifeformVariantsView.NONE;
    private SearchQuery query = SearchQuery.parse(savedSearchFilter);
    // the kinds of the list in force (the kinds met, or in creative mode every kind), whatever the filter and the search
    private final Set<String> listedIds = new HashSet<>();
    private List<ModGroups.Group<Choice>> groups = List.of();
    private List<Choice> choices = List.of();
    private HamonSlotGrid grid = HamonSlotGrid.of(new int[0], 0, 1, PITCH, PITCH, SLOT, null, 1);
    private int cursor = -1;
    @Nullable private String openKind;
    private List<LifeformVariantsView.Variant> openVariants = List.of();
    private boolean baby;
    private double scroll;
    private boolean revealCursor = true;
    private int lastMouseX = Integer.MIN_VALUE;
    private int lastMouseY = Integer.MIN_VALUE;
    // after an arrow key the mouse has no say until it moves
    private boolean keysMoved;
    private int ticksKeyHeld;
    private boolean holdsButton = true;
    private boolean holdMode;
    // a key GLFW knows only by its scancode cannot be asked whether it is down: it is while the input handler holds its
    // press (the window opens inside that press; a release before the window ends it there, one after comes here)
    private boolean scancodeLetGo;
    private int rosterRevision = -1;
    private boolean genesButton;
    private boolean newButton;
    private final TwoPress deletePress = new TwoPress();
    private GoldExperienceChooseLifeformLayout layout;
    private HamonTheme theme = HamonThemes.neutral();
    private List<FilterMode> tabs = List.of();
    @Nullable private EditBox searchBox;
    private final List<ViewButton> viewButtons = new ArrayList<>();
    private final List<BirthOrderSlot> birthSlots = new ArrayList<>();
    private final BirthOrderMenu birthMenu = new BirthOrderMenu();
    private final HoverTip hoverTip = new HoverTip(0x100010, 0x5000FF, 0xFFFFFF);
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
            scroll = Mth.clamp(amount, 0, maxScroll());
        }
    }, HamonLayout.MIN_THUMB);

    /** One slot: a kind of the list in force, or a gene. */
    record Choice(String id, Component name, String namespace, @Nullable EntitySubtype<?> kind,
            @Nullable LifeformBudgetData.Gene gene) {}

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
         * The tabs shown: New only with the kinds met (the creative list marks none new), Genes only while the user may
         * draw on genes.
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

        /** The tab in force: Genes falls back to All once genes may not be used, New in the creative list. */
        static FilterMode inForce(FilterMode saved, boolean genes, boolean newMarks) {
            return saved == GENES && !genes || saved == NEW && !newMarks ? ALL : saved;
        }
    }

    /** The grid or the list, by 1.16's two buttons (lifeform_choose.png, 20 x 20 at v 68). */
    enum ViewMode {
        GRID("jojo.ge_lifeform.view.grid", 48),
        LIST("jojo.ge_lifeform.view.list", 68);

        private final String translationKey;
        private final int u;

        ViewMode(String translationKey, int u) {
            this.translationKey = translationKey;
            this.u = u;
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

    private boolean genesTab() {
        return savedFilterMode == FilterMode.GENES;
    }

    /** A window, not a wheel: the HUD stays as it is behind it. */
    @Override
    public boolean hidesSkillBar() {
        return false;
    }

    @Override
    protected void init() {
        super.init();
        theme = HamonThemes.current();
        GoldExperienceLifeformState lifeforms = playerState();
        if (variants == LifeformVariantsView.NONE && lifeforms != null && minecraft.level != null) {
            variants = LifeformVariantsView.of(lifeforms, minecraft.level);
        }
        StandPower power = minecraft.player != null ? StandPower.get(minecraft.player) : null;
        CommanderProfile profile = CreatureOrders.profile(GoldExperienceBirthOrders.profileIdOf(power));
        int slots = profile != null ? profile.birthOrderSlots() : 0;
        layout = GoldExperienceChooseLifeformLayout.forScreen(width, height, slots);
        genesButton = data.genesUsable();
        newButton = !data.creativeList();
        savedFilterMode = FilterMode.inForce(savedFilterMode, genesButton, newButton);
        tabs = FilterMode.shown(genesButton, newButton);
        viewButtons.clear();
        birthSlots.clear();
        birthMenu.close();

        // added in the order Tab goes through them: the search first
        searchBox = new EditBox(font, layout.barX() + 4, layout.bottomY() + 6, layout.searchWidth() - 18, 12,
                searchBox, Component.translatable("jojo.ge_lifeform.search_field"));
        searchBox.setBordered(false);
        searchBox.setMaxLength(80);
        searchBox.setHint(Component.translatable("jojo.ge_lifeform.search_field").withStyle(ChatFormatting.DARK_GRAY));
        searchBox.setValue(savedSearchFilter);
        searchBox.setResponder(value -> {
            savedSearchFilter = value;
            query = SearchQuery.parse(value);
            refresh();
        });
        addRenderableWidget(searchBox);
        for (ViewMode view : ViewMode.values()) {
            viewButtons.add(addRenderableWidget(new ViewButton(layout.viewX()
                    + view.ordinal() * (GoldExperienceChooseLifeformLayout.CONTROL + 2), layout.bottomY(), view)));
        }
        if (slots > 0) {
            addBirthSlots(profile, power, slots);
        }
        Box window = layout.window();
        for (int i = 0; i < tabs.size(); i++) {
            int tabX = HamonWindow.leftTabX(window);
            addRenderableWidget(new FilterTab(tabX, HamonWindow.leftTabY(window, i), window.x() - tabX, tabs.get(i)));
        }
        refresh();
    }

    private void addBirthSlots(CommanderProfile profile, @Nullable StandPower power, int count) {
        List<BirthOrderSlot> slots = new ArrayList<>();
        ResourceLocation profileId = profile.id();
        List<rotp.core.api.creature.BirthOrder> saved = ClientBirthPresets.get(profileId);
        for (int i = 0; i < count; i++) {
            BirthOrderSlot slot = new BirthOrderSlot(layout.birthSlotX(i, count), layout.bottomY(),
                    layout.birthSlotWidth(i, count), GoldExperienceChooseLifeformLayout.CONTROL, profile, power, slots, saved,
                    birthMenu, () -> BirthOrderSlot.save(profileId, BirthOrderSlot.orders(birthSlots)));
            slots.add(addRenderableWidget(slot));
            birthSlots.add(slot);
            // its variant chevron, shown at its right end while the order picked has variants
            addRenderableWidget(slot.variantButton());
        }
    }

    @Override
    public void added() {
        super.added();
        GoldExperienceLifeformSelection.open(PacketDistributor::sendToServer);
    }

    // whatever closes the window: the New marks go, as 1.16's did, then CLOSE
    @Override
    public void removed() {
        GoldExperienceLifeformState state = playerState();
        if (state != null && state.hasAnyNewUnseenLifeforms()) {
            PacketDistributor.sendToServer(ClGELifeformUiPacket.clearUnseen());
            state.clearNewUnseenLifeformsFromSync();
        }
        GoldExperienceLifeformSelection.close(PacketDistributor::sendToServer);
        super.removed();
    }

    // -- the choices

    private void refresh() {
        String cursorId = cursorKey();
        GoldExperienceLifeformState state = playerState();
        List<Choice> shown = new ArrayList<>();
        if (genesTab()) {
            for (LifeformBudgetData.Gene gene : data.genes()) {
                if (shown(gene)) {
                    shown.add(new Choice(gene.id(), geneName(gene), SearchQuery.namespace(gene.kindId()), kindOf(gene.kindId()),
                            gene));
                }
            }
            groups = shown.isEmpty() ? List.of() : List.of(new ModGroups.Group<>("", "", List.copyOf(shown)));
        }
        else if (state != null && minecraft.level != null) {
            List<EntitySubtype<?>> listed = state.visibleLifeforms(minecraft.level);
            refreshListed(state, listed);
            for (EntitySubtype<?> kind : listed) {
                String id = kind.getId().toString();
                String name = kind.getDescription().getString();
                if (filterModeMatches(state, id) && kindMatches(query, name, id)) {
                    shown.add(new Choice(id, kind.getDescription(), SearchQuery.namespace(id), kind, null));
                }
            }
            groups = ModGroups.byMod(shown, Choice::namespace, ModGroups::modName);
        }
        else {
            groups = List.of();
        }
        List<Choice> ordered = new ArrayList<>();
        groups.forEach(group -> ordered.addAll(group.items()));
        choices = List.copyOf(ordered);
        if (openKind != null && (genesTab() || choices.stream().noneMatch(choice -> choice.id().equals(openKind)))) {
            openKind = null;
        }
        rebuildGrid();
        cursor = cursorId != null ? cellOf(cursorId) : -1;
        if (cursor < 0 && revealCursor) {
            String chosen = genesTab() ? data.chosenGene() : state != null ? state.selectedLifeformId() : null;
            cursor = chosen != null ? grid.cell(HamonSlotGrid.Kind.ITEM, indexOf(chosen)) : -1;
        }
        scroll = Mth.clamp(scroll, 0, maxScroll());
        if (revealCursor && cursor >= 0) {
            reveal(cursor);
            revealCursor = false;
        }
    }

    private void rebuildGrid() {
        int[] sizes = groups.stream().mapToInt(group -> group.items().size()).toArray();
        boolean list = savedViewMode == ViewMode.LIST;
        int columns = list ? 1 : layout.columns();
        HamonSlotGrid.Strip strip = null;
        int owner = openKind != null ? indexOf(openKind) : -1;
        if (owner >= 0) {
            boolean babyForm = variants.hasBaby(openKind);
            openVariants = variants.variants(openKind);
            strip = new HamonSlotGrid.Strip(owner, Math.max(1, openVariants.size()),
                    babyForm ? GoldExperienceChooseLifeformLayout.TOGGLE_CELLS : 0);
        }
        else {
            openKind = null;
            openVariants = List.of();
        }
        grid = HamonSlotGrid.of(sizes, GoldExperienceChooseLifeformLayout.HEADING, columns, PITCH, PITCH, SLOT, strip,
                layout.columns());
    }

    // the cursor's place by what it is on, to find it again in a new grid
    @Nullable
    private String cursorKey() {
        if (cursor < 0 || cursor >= grid.cells()) {
            return null;
        }
        int index = grid.index(cursor);
        return cellKey(grid.kind(cursor), index, index < choices.size() ? choices.get(index).id() : null);
    }

    /** A cell's key: what kind of cell and which; a kind's or a gene's id never reads as a form's place. */
    @Nullable
    static String cellKey(HamonSlotGrid.Kind kind, int index, @Nullable String id) {
        return switch (kind) {
            case ITEM -> id != null ? ITEM_KEY + id : null;
            case STRIP -> STRIP_KEY + index;
            case LEAD -> LEAD_KEY;
        };
    }

    private int cellOf(String key) {
        return cellOf(grid, key, this::indexOf);
    }

    /** The cell of a {@link #cellKey} in this grid, -1 where it is gone; {@code indexOf} finds a choice by its id. */
    static int cellOf(HamonSlotGrid grid, String key, ToIntFunction<String> indexOf) {
        if (key.startsWith(ITEM_KEY)) {
            int index = indexOf.applyAsInt(key.substring(ITEM_KEY.length()));
            return index >= 0 ? grid.cell(HamonSlotGrid.Kind.ITEM, index) : -1;
        }
        if (key.startsWith(STRIP_KEY)) {
            return grid.cell(HamonSlotGrid.Kind.STRIP, Integer.parseInt(key.substring(STRIP_KEY.length())));
        }
        return key.equals(LEAD_KEY) ? grid.cell(HamonSlotGrid.Kind.LEAD, 0) : -1;
    }

    private int indexOf(String id) {
        for (int i = 0; i < choices.size(); i++) {
            if (choices.get(i).id().equals(id)) {
                return i;
            }
        }
        return -1;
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

    private static boolean filterModeMatches(GoldExperienceLifeformState state, String id) {
        return switch (savedFilterMode) {
            case ALL, GENES -> true;
            case FAVORITES -> state.isFavorite(id);
            case NEW -> state.isNewUnseen(id);
        };
    }

    /** A kind by its name, its id and its mod (mod:, by the name its group shows); the same words as every list of the menu. */
    static boolean kindMatches(SearchQuery query, String name, String id) {
        return query.isEmpty() || query.matchesId(name, id, ModGroups.modName(SearchQuery.namespace(id)));
    }

    /** A gene by its creature's name, its kind's name and id, its mod, and its Stand's name. */
    static boolean geneMatches(SearchQuery query, String name, String kindName, String kindId, @Nullable String standName) {
        if (query.isEmpty()) {
            return true;
        }
        String modName = ModGroups.modName(SearchQuery.namespace(kindId));
        return standName != null ? query.matchesId(name, kindId, modName, kindName, standName)
                : query.matchesId(name, kindId, modName, kindName);
    }

    private boolean shown(LifeformBudgetData.Gene gene) {
        EntitySubtype<?> kind = kindOf(gene.kindId());
        String kindName = kind != null ? kind.getDescription().getString() : "";
        String standName = gene.standId() != null ? LifeformStandHead.name(gene.standId()).getString() : null;
        return geneMatches(query, gene.name().getString(), kindName, gene.kindId(), standName);
    }

    @Nullable
    private static EntitySubtype<?> kindOf(String kindId) {
        try {
            return EntitySubtype.getSubtype(new SubtypeResourceLocation(kindId));
        }
        catch (ResourceLocationException notAnId) {
            return null;
        }
    }

    @Nullable
    private static GoldExperienceLifeformState playerState() {
        return Minecraft.getInstance().player != null
                ? GoldExperienceLifeformState.get(Minecraft.getInstance().player)
                : null;
    }

    private int points(Choice choice) {
        return choice.gene() != null ? choice.gene().points() : data.points(choice.id());
    }

    private Fit fit(Choice choice) {
        if (choice.gene() != null) {
            return LifeformTileLook.fit(data.budget(), choice.gene().points(), choice.gene().humanoid(), data.makesHumanoids());
        }
        return LifeformTileLook.fit(data.budget(), data.points(choice.id()), data.humanoid(choice.id()), data.makesHumanoids());
    }

    private boolean isChosen(Choice choice) {
        if (choice.gene() != null) {
            return choice.id().equals(data.chosenGene());
        }
        GoldExperienceLifeformState state = playerState();
        return state != null && choice.id().equals(state.selectedLifeformId());
    }

    private boolean isFavorite(String id) {
        GoldExperienceLifeformState state = playerState();
        return state != null && state.isFavorite(id);
    }

    private boolean isNew(String id) {
        GoldExperienceLifeformState state = playerState();
        return state != null && state.isNewUnseen(id);
    }

    /** "Coco Jumbo Turtle (gene)". */
    static Component geneName(LifeformBudgetData.Gene gene) {
        return Component.translatable(POINTS + "gene.name", gene.name());
    }

    /** "21 s", a copy's time limit in whole seconds. */
    static Component seconds(long ticks) {
        return Component.translatable(POINTS + "gene.seconds", Math.max(0L, ticks) / 20L);
    }

    // -- choosing

    /** A click or Enter on a cell: a kind with forms opens (or folds) its strip; anything else is chosen. */
    private void activate(int cell, double mouseX) {
        if (cell < 0 || cell >= grid.cells()) {
            return;
        }
        switch (grid.kind(cell)) {
            case ITEM -> {
                Choice choice = choices.get(grid.index(cell));
                if (choice.gene() == null && variants.expands(choice.id())) {
                    toggleStrip(choice.id());
                }
                else {
                    choose(choice);
                }
            }
            case STRIP -> {
                int index = grid.index(cell);
                Choice owner = openKind != null ? choices.get(indexOf(openKind)) : null;
                if (owner != null) {
                    chooseForm(owner, index < openVariants.size() ? openVariants.get(index).id() : null, baby);
                }
            }
            case LEAD -> {
                double half = grid.x(cell) + grid.width(cell) / 2.0;
                baby = Double.isNaN(mouseX) ? !baby : mouseX - layout.gridLeft() >= half;
            }
        }
    }

    private void toggleStrip(String kindId) {
        boolean opening = !kindId.equals(openKind);
        openKind = opening ? kindId : null;
        GoldExperienceLifeformVariants.Selection chosen = opening ? chosenForm(kindId) : null;
        baby = chosen != null && chosen.baby();
        String cursorId = cursorKey();
        rebuildGrid();
        cursor = cursorId != null ? cellOf(cursorId) : -1;
        if (opening && grid.stripOpen()) {
            int ownerTop = grid.y(grid.cell(HamonSlotGrid.Kind.ITEM, indexOf(kindId)));
            scroll = HamonSlotGrid.reveal(ownerTop, grid.stripBottom(), scroll, layout.viewport());
        }
        scroll = Mth.clamp(scroll, 0, maxScroll());
    }

    // one click per pick: the form goes with the kind, and the window closes
    private void chooseForm(Choice owner, @Nullable String variantId, boolean asBaby) {
        GoldExperienceLifeformSelection.form(owner.id(), listed(owner.id()), variantId, asBaby, playerState(),
                PacketDistributor::sendToServer);
        onClose();
    }

    // the form the user's state keeps for this kind, while it is the kind chosen
    @Nullable
    private GoldExperienceLifeformVariants.Selection chosenForm(String kindId) {
        GoldExperienceLifeformState state = playerState();
        return state != null && kindId.equals(state.selectedLifeformId()) ? state.selectedVariant(kindId) : null;
    }

    // the choice goes before CLOSE (sent in removed()): the server takes a gene only while the window is open
    private void choose(Choice choice) {
        if (choice.gene() != null) {
            GoldExperienceLifeformSelection.done(true, null, false, choice.id(),
                    data.genes().stream().anyMatch(gene -> gene.id().equals(choice.id())), playerState(),
                    PacketDistributor::sendToServer);
        }
        else {
            GoldExperienceLifeformSelection.done(false, choice.id(), listed(choice.id()), null, false, playerState(),
                    PacketDistributor::sendToServer);
        }
        onClose();
    }

    private void toggleFavorite(String lifeformId) {
        GoldExperienceLifeformState state = playerState();
        if (state == null || !listed(lifeformId)) {
            return;
        }
        boolean favorite = !state.isFavorite(lifeformId);
        PacketDistributor.sendToServer(favorite ? ClGELifeformUiPacket.addFavorite(lifeformId)
                : ClGELifeformUiPacket.removeFavorite(lifeformId));
        state.setFavoriteFromSync(lifeformId, favorite);
        if (savedFilterMode == FilterMode.FAVORITES) {
            refresh();
        }
    }

    private void deletePress(String geneId) {
        if (deletePress.press(geneId, Util.getMillis())) {
            data.deleteGene(geneId);
            refresh();
        }
    }

    private void setFilterMode(FilterMode filterMode) {
        if (savedFilterMode == filterMode) {
            return;
        }
        savedFilterMode = filterMode;
        deletePress.reset();
        openKind = null;
        scroll = 0;
        cursor = -1;
        revealCursor = true;
        refresh();
    }

    private void setViewMode(ViewMode view) {
        savedViewMode = view;
        revealCursor = true;
        refresh();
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
            rebuildWidgets();
            return;
        }
        GoldExperienceLifeformState state = playerState();
        if (genesTab() || state != null && rosterRevision != state.rosterRevision()) {
            refresh();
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
            case SCANCODE -> !scancodeLetGo && minecraft.isWindowActive() && InputHandler.getInstance().isHeld(keyHeld, null);
        };
    }

    // 1.16: letting go of the held key chooses the one under the cursor (a kind with forms as it is, a form as it is shown);
    // with the birth menu open it chooses nothing and the window stays
    private void chooseCursorAndClose() {
        if (birthMenu.isOpen()) {
            holdMode = false;
            return;
        }
        if (cursor >= 0 && cursor < grid.cells()) {
            switch (grid.kind(cursor)) {
                case ITEM -> {
                    choose(choices.get(grid.index(cursor)));
                    return;
                }
                case STRIP -> {
                    if (openKind != null) {
                        int index = grid.index(cursor);
                        String variantId = index < openVariants.size() ? openVariants.get(index).id() : null;
                        chooseForm(choices.get(indexOf(openKind)), variantId, baby);
                        return;
                    }
                }
                case LEAD -> {
                }
            }
        }
        onClose();
    }

    /**
     * The cursor after the pointer: the cell under it; off the slots it stays, but while the key is held for the choice it
     * is none, as letting go there chooses nothing.
     */
    static int pointerCursor(int cursor, int underPointer, boolean holdMode) {
        return underPointer >= 0 || holdMode ? underPointer : cursor;
    }

    // -- scrolling

    private double maxScroll() {
        return Math.max(0, grid.height() - layout.viewport());
    }

    // a group's first row comes into sight with its heading
    private void reveal(int cell) {
        int top = grid.y(cell);
        for (int group = 0; group < grid.groups(); group++) {
            if (grid.headingY(group) + GoldExperienceChooseLifeformLayout.HEADING == top) {
                top = grid.headingY(group);
            }
        }
        scroll = Mth.clamp(HamonSlotGrid.reveal(top, grid.y(cell) + SLOT, scroll, layout.viewport()), 0, maxScroll());
    }

    private boolean overGrid(double mouseX, double mouseY) {
        return mouseX >= layout.gridLeft() - 2 && mouseX < layout.gridLeft() + layout.gridWidth() + 2
                && mouseY >= layout.gridTop() && mouseY < layout.gridBottom();
    }

    private int cellAt(double mouseX, double mouseY) {
        if (!overGrid(mouseX, mouseY)) {
            return -1;
        }
        // a list row is the whole row's width for the pointer
        int cell = grid.at(mouseX - layout.gridLeft(), mouseY - layout.gridTop() + scroll, PITCH, PITCH);
        if (cell < 0 && savedViewMode == ViewMode.LIST) {
            cell = grid.at(1, mouseY - layout.gridTop() + scroll, PITCH, PITCH);
            return cell >= 0 && grid.kind(cell) == HamonSlotGrid.Kind.ITEM ? cell : -1;
        }
        return cell;
    }

    // -- drawing

    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.renderBackground(graphics, mouseX, mouseY, partialTick);
        Box window = layout.window();
        HamonWindow.inside(graphics, theme, layout.inside());
        renderTopLine(graphics);
        renderGrid(graphics);
        renderSearchField(graphics, mouseX, mouseY);
        HamonWindow.frame(graphics, theme, window);
        renderTabs(graphics);
        HamonWindow.title(graphics, font, title, window);
        if (data.creativeList()) {
            // on the frame beside the title, in its grey
            String creative = PaperKit.oneLine(font, Component.translatable(POINTS + "creative").getString(),
                    window.width() / 2 - HamonLayout.TITLE_X);
            graphics.drawString(font, creative, window.right() - HamonLayout.TITLE_X - font.width(creative),
                    window.y() + HamonLayout.TITLE_Y, 0xFF000000 | HamonTheme.TITLE, false);
        }
    }

    @Override
    public void render(GuiGraphics gui, int mouseX, int mouseY, float partialTick) {
        boolean moved = mouseX != lastMouseX || mouseY != lastMouseY;
        if (moved) {
            lastMouseX = mouseX;
            lastMouseY = mouseY;
            keysMoved = false;
        }
        // held for the choice, the cursor follows the pointer each frame, the grid scrolling under it too
        if (!birthMenu.isOpen() && !keysMoved && (moved || holdMode)) {
            cursor = pointerCursor(cursor, cellAt(mouseX, mouseY), holdMode);
        }
        super.render(gui, mouseX, mouseY, partialTick);
        if (!birthMenu.isOpen()) {
            renderTooltips(gui, mouseX, mouseY);
        }
        for (BirthOrderSlot slot : birthSlots) {
            slot.offerHoverTips(hoverTip, mouseX, mouseY);
        }
        hoverTip.render(gui, font, mouseX, mouseY);
        birthMenu.render(gui, font, theme, mouseX, mouseY);
        if (!holdsButton && holdMode) {
            chooseCursorAndClose();
        }
    }

    // "Life points 7 / 12" at the bar's left, "Selected: Wolf" at its right; the bar: the points held, and what the one
    // under the cursor would add when it fits
    private void renderTopLine(GuiGraphics graphics) {
        LifeformBudgetView budget = data.budget();
        int y = layout.textY();
        int left = layout.barX();
        int leftEnd = left;
        if (budget.known()) {
            leftEnd = HamonWindow.text(graphics, font, theme, LifeformPointsMeter.label(), left, y, theme.text) + 4;
            leftEnd = HamonWindow.text(graphics, font, theme, LifeformPointsMeter.amount(budget), leftEnd, y,
                    budget.over() ? theme.bad : theme.text);
        }
        Component chosen = chosenName();
        if (chosen != null) {
            Component prefix = Component.translatable("jojo_ripples.lifeform.selected", "");
            int prefixWidth = font.width(prefix);
            int room = layout.barRight() - leftEnd - 8 - prefixWidth;
            if (room >= 16) {
                String name = PaperKit.oneLine(font, chosen.getString(), room);
                int x = layout.barRight() - font.width(name) - prefixWidth;
                HamonWindow.text(graphics, font, theme, prefix, x, y, theme.text);
                HamonWindow.text(graphics, font, theme, Component.literal(name), x + prefixWidth, y, theme.heading);
            }
        }
        float full = budget.known() ? Math.min(1F, (float) budget.used() / budget.cap()) : 0F;
        float part = 0F;
        Choice preview = previewChoice();
        if (preview != null && budget.known() && fit(preview) == Fit.FITS) {
            part = (float) points(preview) / budget.cap();
        }
        HamonWindow.longBar(graphics, theme, layout.barX(), layout.barY(), layout.barUnits(), full, part);
    }

    @Nullable
    private Component chosenName() {
        if (genesTab()) {
            String id = data.chosenGene();
            return data.genes().stream().filter(gene -> gene.id().equals(id)).findFirst().map(GoldExperienceChooseLifeformScreen::geneName)
                    .orElse(null);
        }
        GoldExperienceLifeformState state = playerState();
        String id = state != null ? state.selectedLifeformId() : null;
        return id != null && listed(id) ? GoldExperienceLifeforms.displayName(id) : null;
    }

    // the one the bar previews: under the cursor, or the kind whose strip is open
    @Nullable
    private Choice previewChoice() {
        if (cursor < 0 || cursor >= grid.cells()) {
            return null;
        }
        if (grid.kind(cursor) == HamonSlotGrid.Kind.ITEM) {
            return choices.get(grid.index(cursor));
        }
        return openKind != null ? choices.get(indexOf(openKind)) : null;
    }

    private void renderGrid(GuiGraphics graphics) {
        int left = layout.gridLeft();
        int top = layout.gridTop();
        int viewport = layout.viewport();
        int originY = top - (int) Math.round(scroll);
        graphics.enableScissor(left - 3, top - 3, layout.scrollX() - 1, layout.gridBottom());
        if (choices.isEmpty()) {
            graphics.disableScissor();
            renderEmptyMessage(graphics);
        }
        else {
            for (int group = 0; group < grid.groups(); group++) {
                int y = originY + grid.headingY(group);
                if (y + GoldExperienceChooseLifeformLayout.HEADING > top && y < top + viewport) {
                    renderHeading(graphics, groups.get(group), left, y + 2);
                }
            }
            if (grid.stripOpen()) {
                int bandTop = originY + grid.stripTop();
                int bandBottom = originY + grid.stripBottom();
                graphics.fill(left - 2, bandTop, left + layout.gridWidth() + 2, bandBottom, 0x60000000 | theme.selectionFill);
                graphics.renderOutline(left - 2, bandTop, layout.gridWidth() + 4, bandBottom - bandTop,
                        0xFF000000 | theme.selectionOutline);
            }
            boolean list = savedViewMode == ViewMode.LIST;
            for (int row = grid.firstRowBelow(scroll - 4); row < grid.rows(); row++) {
                if (grid.rowY(row) - scroll > viewport + 4) {
                    break;
                }
                for (int cell = grid.rowFirst(row); cell < grid.rowEnd(row); cell++) {
                    int x = left + grid.x(cell);
                    int y = originY + grid.y(cell);
                    switch (grid.kind(cell)) {
                        case ITEM -> renderChoice(graphics, choices.get(grid.index(cell)), x, y, cell == cursor, list);
                        case STRIP -> renderStripSlot(graphics, grid.index(cell), x, y, cell == cursor);
                        case LEAD -> renderToggle(graphics, x, y, grid.width(cell), cell == cursor);
                    }
                }
            }
            graphics.disableScissor();
        }
        grip.bar(layout.scrollX(), top, HamonLayout.SCROLL_BAR_WIDTH, viewport)
                .area(left, top, layout.scrollX() + HamonLayout.SCROLL_BAR_WIDTH, layout.gridBottom());
        grip.renderHamon(graphics, theme);
    }

    // the mod's name; in the Genes tab the library's count, or the question while a delete waits for its second press
    private void renderHeading(GuiGraphics graphics, ModGroups.Group<Choice> group, int x, int y) {
        Component text;
        int color = theme.heading;
        if (genesTab()) {
            String armed = armedGene();
            if (armed != null) {
                text = Component.translatable(POINTS + "genes.delete.question");
                color = theme.bad;
            }
            else {
                text = geneCountLine(data.genes().size(), data.geneCap(), data.hiddenGenes());
                if (data.genes().size() >= data.geneCap()) {
                    color = theme.wait;
                }
            }
        }
        else {
            text = Component.literal(group.name());
        }
        String shown = PaperKit.oneLine(font, text.getString(), layout.gridWidth());
        HamonWindow.text(graphics, font, theme, Component.literal(shown), x, y, color);
    }

    @Nullable
    private String armedGene() {
        long now = Util.getMillis();
        return choices.stream().filter(choice -> choice.gene() != null && deletePress.armed(choice.id(), now))
                .map(Choice::id).findFirst().orElse(null);
    }

    private void renderChoice(GuiGraphics graphics, Choice choice, int x, int y, boolean cursorOn, boolean list) {
        HamonWindow.Slot look = isChosen(choice) ? HamonWindow.Slot.CHOSEN
                : fit(choice) == Fit.FITS ? HamonWindow.Slot.OPEN : HamonWindow.Slot.CLOSED;
        HamonWindow.slot(graphics, theme, x, y, look);
        boolean armed = choice.gene() != null && deletePress.armed(choice.id(), Util.getMillis());
        if (armed) {
            HamonWindow.slotRing(graphics, x, y, theme.bad);
        }
        else if (cursorOn || choice.id().equals(openKind)) {
            HamonWindow.slotHover(graphics, theme, x, y);
        }
        LifeformSlotIcon.render(graphics, choice.kind(), null, x, y);
        graphics.pose().pushPose();
        graphics.pose().translate(0, 0, MARKS_Z);
        if (choice.gene() != null && choice.gene().standId() != null) {
            LifeformStandHead.render(graphics, choice.gene().standId(), x + SLOT - 3 - LifeformStandHead.LINE_SIZE, y + 3,
                    LifeformStandHead.LINE_SIZE);
        }
        if (choice.gene() == null && isNew(choice.id())) {
            HamonWindow.mark(graphics, x - 2, y - 2, HamonWindow.Mark.YELLOW);
        }
        if (choice.gene() == null && isFavorite(choice.id())) {
            RenderSystem.enableBlend();
            graphics.blit(LIFEFORM_CHOOSE, x + 19, y - 3, 119, 9, 9, 9, 128, 128);
            RenderSystem.disableBlend();
        }
        graphics.pose().popPose();
        if (list) {
            renderRowText(graphics, choice, x + SLOT + 4, y, cursorOn);
        }
    }

    // a list row: the name, and under it the points or why it cannot be made now
    private void renderRowText(GuiGraphics graphics, Choice choice, int x, int y, boolean cursorOn) {
        int room = layout.gridLeft() + layout.gridWidth() - x;
        String name = PaperKit.oneLine(font, choice.name().getString(), room);
        HamonWindow.text(graphics, font, theme, Component.literal(name), x, y + 4, cursorOn ? theme.heading : theme.text);
        Fit fit = fit(choice);
        int points = points(choice);
        Component second;
        int color = theme.soft;
        if (fit == Fit.HUMANOID) {
            second = Component.translatable(POINTS + "status.humanoid");
            color = theme.bad;
        }
        else if (choice.gene() != null) {
            second = Component.literal(IconSymbols.TIME + " ").append(seconds(choice.gene().timeLimitTicks()))
                    .append("  ").append(LifeformPointsMeter.points(points));
        }
        else if (points > 0) {
            second = LifeformPointsMeter.points(points);
            color = fit == Fit.FITS ? theme.soft : fit == Fit.WAITS || fit == Fit.OVER ? theme.wait : theme.bad;
        }
        else {
            return;
        }
        HamonWindow.text(graphics, font, theme, Component.literal(PaperKit.oneLine(font, second.getString(), room)), x,
                y + 15, color);
    }

    private void renderStripSlot(GuiGraphics graphics, int index, int x, int y, boolean cursorOn) {
        Choice owner = openKind != null ? choices.get(indexOf(openKind)) : null;
        if (owner == null) {
            return;
        }
        String variantId = index < openVariants.size() ? openVariants.get(index).id() : null;
        GoldExperienceLifeformVariants.Selection chosen = chosenForm(owner.id());
        HamonWindow.Slot look = chosen != null && Objects.equals(chosen.appearanceId(), variantId) && chosen.baby() == baby
                ? HamonWindow.Slot.CHOSEN : fit(owner) == Fit.FITS ? HamonWindow.Slot.OPEN : HamonWindow.Slot.CLOSED;
        HamonWindow.slot(graphics, theme, x, y, look);
        if (cursorOn) {
            HamonWindow.slotHover(graphics, theme, x, y);
        }
        LifeformSlotIcon.render(graphics, owner.kind(), variants.creature(owner.id(), variantId, baby), x, y);
    }

    // two slots side by side, Adult and Baby; the one in force is the gold one
    private void renderToggle(GuiGraphics graphics, int x, int y, int width, boolean cursorOn) {
        Component[] words = {Component.translatable(TEXT + "adult"), Component.translatable(TEXT + "baby")};
        int hovered = !cursorOn ? -1 : (keysMoved ? baby : lastMouseX - x >= width / 2) ? 1 : 0;
        for (int i = 0; i < 2; i++) {
            int slotX = x + i * PITCH;
            boolean on = baby == (i == 1);
            HamonWindow.slot(graphics, theme, slotX, y, on ? HamonWindow.Slot.CHOSEN : HamonWindow.Slot.OPEN);
            if (i == hovered) {
                HamonWindow.slotHover(graphics, theme, slotX, y);
            }
            String word = PaperKit.oneLine(font, words[i].getString(), SLOT - 2);
            graphics.drawString(font, word, slotX + (SLOT - font.width(word)) / 2, y + (SLOT - 8) / 2,
                    0xFF000000 | HamonTheme.TITLE, false);
        }
    }

    // an empty grid says nothing, but where the library keeps genes it hides
    private void renderEmptyMessage(GuiGraphics graphics) {
        Component text = genesTab() && data.genes().isEmpty() ? emptyGenesLine(data.hiddenGenes()) : null;
        if (text == null) {
            return;
        }
        List<FormattedCharSequence> lines = PaperKit.fit(font, text.getString(), layout.gridWidth() - 16, 3);
        int y = (layout.gridTop() + layout.gridBottom()) / 2 - lines.size() * 5;
        for (FormattedCharSequence line : lines) {
            HamonWindow.text(graphics, font, theme, line, layout.gridLeft() + (layout.gridWidth() - font.width(line)) / 2, y,
                    theme.soft);
            y += 10;
        }
    }

    // vanilla's text field drawn whole; the field itself, without its border, inside it; 1.16's clear cross at its end
    private void renderSearchField(GuiGraphics graphics, int mouseX, int mouseY) {
        if (searchBox == null) {
            return;
        }
        int x = layout.barX();
        int y = layout.bottomY();
        graphics.blitSprite(searchBox.isFocused() ? TEXT_FIELD_FOCUSED : TEXT_FIELD, x, y, layout.searchWidth(),
                GoldExperienceChooseLifeformLayout.CONTROL);
        if (!searchBox.getValue().isEmpty()) {
            RenderSystem.enableBlend();
            graphics.blit(LIFEFORM_CHOOSE, clearX(), y + 6, 40, overClear(mouseX, mouseY) ? 120 : 112, 8, 7, 128, 128);
            RenderSystem.disableBlend();
        }
    }

    private int clearX() {
        return layout.barX() + layout.searchWidth() - 12;
    }

    private boolean overClear(double mouseX, double mouseY) {
        return searchBox != null && !searchBox.getValue().isEmpty() && mouseX >= clearX() && mouseX < clearX() + 8
                && mouseY >= layout.bottomY() + 6 && mouseY < layout.bottomY() + 13;
    }

    private boolean overSearchField(double mouseX, double mouseY) {
        return mouseX >= layout.barX() && mouseX < layout.barX() + layout.searchWidth() && mouseY >= layout.bottomY()
                && mouseY < layout.bottomY() + GoldExperienceChooseLifeformLayout.CONTROL;
    }

    private void renderTabs(GuiGraphics graphics) {
        Box window = layout.window();
        GoldExperienceLifeformState state = playerState();
        for (int i = 0; i < tabs.size(); i++) {
            HamonWindow.leftTab(graphics, theme, window, i, tabs.get(i) == savedFilterMode);
        }
        for (int i = 0; i < tabs.size(); i++) {
            int x = HamonWindow.leftTabX(window) + 10;
            int y = HamonWindow.leftTabY(window, i) + 5;
            RenderSystem.enableBlend();
            switch (tabs.get(i)) {
                case ALL -> {
                    StandPower power = minecraft.player != null ? StandPower.get(minecraft.player) : null;
                    ResourceLocation stand = power != null && power.hasPower() ? power.getPowerType().getId()
                            : JojoMod.resLoc("gold_experience");
                    LifeformStandHead.render(graphics, stand, x, y, 16);
                }
                case FAVORITES -> graphics.blit(LIFEFORM_CHOOSE, x + 3, y + 3, 119, 9, 9, 9, 128, 128);
                case NEW -> {
                    graphics.renderItem(new ItemStack(Items.SPYGLASS), x, y);
                    if (state != null && state.hasAnyNewUnseenLifeforms()) {
                        graphics.pose().pushPose();
                        graphics.pose().translate(0, 0, MARKS_Z);
                        HamonWindow.mark(graphics, x - 6, y - 3, HamonWindow.Mark.YELLOW);
                        graphics.pose().popPose();
                    }
                }
                case GENES -> {
                    // the opening Stand's own gene icon: Requiem's skins ship theirs under its own namespace
                    StandSkinsLoader skins = StandSkinsLoader.getInstance();
                    if (skins != null) {
                        StandPower power = minecraft.player != null ? StandPower.get(minecraft.player) : null;
                        graphics.blit(x, y, 0, 16, 16, skins.abilityIcons.getStandAbilityIcon(GoldExperienceExtractGeneAbility.SLOT,
                                power, StandSkinsLoader.getCurSkin(), JojoMod.resLoc("gold_experience")));
                    }
                }
            }
        }
        RenderSystem.disableBlend();
    }

    // -- tooltips

    private void renderTooltips(GuiGraphics graphics, int mouseX, int mouseY) {
        List<Component> lines = null;
        int anchorX = mouseX;
        int anchorY = mouseY;
        Box window = layout.window();
        int hovered = cellAt(mouseX, mouseY);
        int tab = -1;
        for (int i = 0; i < tabs.size(); i++) {
            if (HamonWindow.overLeftTab(window, i, mouseX, mouseY)) {
                tab = i;
            }
        }
        if (!keysMoved && tab >= 0) {
            lines = List.of(tabs.get(tab).label());
        }
        else if (keysMoved && cursor >= 0 && cursor < grid.cells()) {
            lines = cellTooltip(cursor);
            anchorX = layout.gridLeft() + grid.x(cursor) + 18;
            anchorY = layout.gridTop() + grid.y(cursor) - (int) Math.round(scroll) + 16;
        }
        else if (hovered >= 0) {
            lines = cellTooltip(hovered);
        }
        else if (data.budget().known() && mouseX >= layout.barX() && mouseX < layout.barRight()
                && mouseY >= layout.textY() - 1 && mouseY < layout.barY() + HamonLayout.BAR_HEIGHT) {
            lines = meterTooltip();
        }
        else if (genesTab() && data.hiddenGenes() > 0 && overGeneHeading(mouseX, mouseY)) {
            lines = List.of(Component.translatable(POINTS + "genes.hidden.tooltip", data.hiddenGenes()));
        }
        else if (!overClear(mouseX, mouseY) && searchBox != null && !searchBox.isFocused() && overSearchField(mouseX, mouseY)) {
            lines = List.of(Component.translatable(TEXT + "search_tip"));
        }
        else {
            for (ViewButton view : viewButtons) {
                if (view.isMouseOver(mouseX, mouseY)) {
                    lines = List.of(view.view.label());
                }
            }
        }
        if (lines == null || lines.isEmpty()) {
            return;
        }
        LifeformTooltip.renderVanilla(graphics, font, lines, TOOLTIP_WRAP, DefaultTooltipPositioner.INSTANCE, anchorX, anchorY);
    }

    private boolean overGeneHeading(double mouseX, double mouseY) {
        if (grid.groups() == 0) {
            return false;
        }
        double y = layout.gridTop() + grid.headingY(0) - scroll;
        return mouseX >= layout.gridLeft() && mouseX < layout.gridLeft() + layout.gridWidth() && mouseY >= y
                && mouseY < y + GoldExperienceChooseLifeformLayout.HEADING && mouseY >= layout.gridTop();
    }

    @Nullable
    private List<Component> cellTooltip(int cell) {
        switch (grid.kind(cell)) {
            case ITEM -> {
                Choice choice = choices.get(grid.index(cell));
                // the server counts its size, health, attack and traits: asked once, the first time its tooltip shows
                data.ask(choice.gene() != null ? choice.gene().kindId() : choice.id(), choice.gene() != null ? choice.id() : null);
                return choice.gene() != null ? geneTooltip(choice.gene()) : kindTooltip(choice);
            }
            case STRIP -> {
                int index = grid.index(cell);
                Choice owner = openKind != null ? choices.get(indexOf(openKind)) : null;
                if (index < openVariants.size()) {
                    return List.of(openVariants.get(index).name());
                }
                return owner != null ? List.of(owner.name()) : null;
            }
            default -> {
                return null;
            }
        }
    }

    // name, mod; points, size, health and attack; humanoid; undead; how it stands; the hint
    private List<Component> kindTooltip(Choice choice) {
        List<Component> lines = new ArrayList<>();
        lines.add(choice.name().copy());
        lines.add(Component.literal(ModGroups.modName(choice.namespace())).withStyle(ChatFormatting.BLUE, ChatFormatting.ITALIC));
        int points = data.points(choice.id());
        if (points > 0) {
            lines.add(Component.translatable(POINTS + "kind.points", points).withStyle(ChatFormatting.GRAY));
        }
        LifeformBudgetData.KindFacts facts = data.facts(choice.id());
        if (facts != null) {
            addFacts(lines, facts, LifeformBudgetData.Weakening.NONE);
        }
        if (data.humanoid(choice.id())) {
            lines.add(Component.translatable(POINTS + (data.makesHumanoids() ? "humanoid.requiem" : "status.humanoid.tooltip"))
                    .withStyle(ChatFormatting.LIGHT_PURPLE));
        }
        addUndeadNote(lines, data.allowedUndead(choice.id()));
        addStatus(lines, fit(choice), points);
        lines.add(Component.translatable(TEXT + (variants.expands(choice.id()) ? "hint.variants" : "hint"))
                .withStyle(ChatFormatting.DARK_GRAY, ChatFormatting.ITALIC));
        return lines;
    }

    // the gene's creature, its Stand and Resolve; points with the Stand's share; facts as the copy has them; its time;
    // how Gold Experience weakens it; how it stands; the hints
    private List<Component> geneTooltip(LifeformBudgetData.Gene gene) {
        List<Component> lines = new ArrayList<>();
        lines.add(geneName(gene).copy());
        lines.add(Component.literal(ModGroups.modName(SearchQuery.namespace(gene.kindId())))
                .withStyle(ChatFormatting.BLUE, ChatFormatting.ITALIC));
        if (gene.standId() != null) {
            lines.add(Component.translatable(POINTS + "gene.stand", LifeformStandHead.name(gene.standId()), gene.standResolve())
                    .withStyle(ChatFormatting.GRAY));
            lines.add(Component.translatable(POINTS + "gene.points", gene.points(), gene.points() - gene.standPoints(),
                    gene.standPoints()).withStyle(ChatFormatting.GRAY));
        }
        else {
            lines.add(Component.translatable(POINTS + "kind.points", gene.points()).withStyle(ChatFormatting.GRAY));
        }
        if (gene.facts() != null) {
            addFacts(lines, gene.facts(), gene.weakening());
        }
        lines.add(Component.empty().append(LifeformTooltip.icon(IconSymbols.TIME)).append(
                Component.translatable(POINTS + "gene.time", gene.timeLimitTicks() / 20L).withStyle(ChatFormatting.GRAY)));
        LifeformBudgetData.Weakening weakening = gene.weakening();
        if (weakening.weakens()) {
            lines.add(Component.translatable(POINTS + "gene.weakened", percent(weakening.health()), percent(weakening.attack()),
                    percent(weakening.stand())).withStyle(ChatFormatting.GRAY));
        }
        if (gene.humanoid() && !data.makesHumanoids()) {
            lines.add(Component.translatable(POINTS + "status.humanoid.tooltip").withStyle(ChatFormatting.LIGHT_PURPLE));
        }
        addUndeadNote(lines, data.allowedUndead(gene.kindId()));
        addStatus(lines, LifeformTileLook.fit(data.budget(), gene.points(), gene.humanoid(), data.makesHumanoids()), gene.points());
        if (deletePress.armed(gene.id(), Util.getMillis())) {
            lines.add(Component.translatable(POINTS + "genes.delete.confirm").withStyle(ChatFormatting.RED));
        }
        lines.add(Component.translatable(POINTS + "gene.delete_hint").withStyle(ChatFormatting.DARK_GRAY, ChatFormatting.ITALIC));
        return lines;
    }

    private List<Component> meterTooltip() {
        long now = minecraft.level != null ? minecraft.level.getGameTime() : 0L;
        List<Component> lines = new ArrayList<>();
        List<Component> meter = LifeformPointsMeter.tooltip(data.budget(), now);
        for (int i = 0; i < meter.size(); i++) {
            Component line = meter.get(i);
            lines.add(line.getStyle().getColor() != null ? line
                    : line.copy().withStyle(i == 0 ? ChatFormatting.WHITE : i == meter.size() - 1 ? ChatFormatting.DARK_GRAY
                            : ChatFormatting.GRAY));
        }
        return lines;
    }

    // an undead kind or gene is listed only while the server allows undead lifeforms; its tooltip says so
    static void addUndeadNote(List<Component> lines, boolean allowedUndead) {
        if (allowedUndead) {
            lines.add(Component.translatable(POINTS + "undead").withStyle(ChatFormatting.GRAY));
        }
    }

    static String percent(float share) {
        return Math.round(share * 100F) + "%";
    }

    private static void addFacts(List<Component> lines, LifeformBudgetData.KindFacts facts, LifeformBudgetData.Weakening weakening) {
        lines.add(LifeformTooltip.factsLine(facts, weakening, 0xAAAAAA));
        if (!facts.traits().isEmpty()) {
            MutableComponent traits = Component.empty();
            for (int i = 0; i < facts.traits().size(); i++) {
                traits.append(i == 0 ? Component.empty() : Component.translatable(POINTS + "traits.separator"))
                        .append(facts.traits().get(i));
            }
            lines.add(Component.translatable(POINTS + "traits", traits).withStyle(ChatFormatting.GRAY));
        }
    }

    // how it stands against the points, in the status's colour, and how points are freed while it waits
    private void addStatus(List<Component> lines, Fit fit, int points) {
        LifeformBudgetView budget = data.budget();
        if (fit == Fit.HUMANOID || !budget.known()) {
            return;
        }
        lines.add(LifeformPointsMeter.statusTooltip(budget, fit, points).withColor(fit.tooltipColor()));
        if (fit == Fit.WAITS) {
            lines.add(Component.translatable(POINTS + "tooltip.release").withStyle(ChatFormatting.GRAY));
        }
    }

    /** The Genes tab's count: "Genes 8 / 16", and the undead genes hidden while the server refuses undead lifeforms. */
    static Component geneCountLine(int count, int cap, int hidden) {
        return hidden > 0 ? Component.translatable(POINTS + "genes.count.hidden", count, cap, hidden)
                : Component.translatable(POINTS + "genes.count", count, cap);
    }

    /** What the Genes tab says with no gene to show: that the library's undead genes are hidden, else nothing. */
    @Nullable
    static Component emptyGenesLine(int hidden) {
        return hidden > 0 ? Component.translatable(POINTS + "genes.empty.hidden", hidden) : null;
    }

    // -- input

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (birthMenu.mouseClicked(mouseX, mouseY, button)) {
            return true;
        }
        hoverTip.cancel();
        Box window = layout.window();
        for (int i = 0; i < tabs.size(); i++) {
            if (HamonWindow.overLeftTab(window, i, mouseX, mouseY)) {
                if (button == GLFW.GLFW_MOUSE_BUTTON_LEFT) {
                    playClick();
                    setFocused(null);
                    setFilterMode(tabs.get(i));
                }
                return true;
            }
        }
        if (overClear(mouseX, mouseY) && button == GLFW.GLFW_MOUSE_BUTTON_LEFT) {
            playClick();
            searchBox.setValue("");
            return true;
        }
        // the whole field drawn, its frame too, clicks into the text at the nearest place
        if (searchBox != null && button == GLFW.GLFW_MOUSE_BUTTON_LEFT && overSearchField(mouseX, mouseY)) {
            searchBox.mouseClicked(Mth.clamp(mouseX, searchBox.getX(), searchBox.getRight() - 1),
                    Mth.clamp(mouseY, searchBox.getY(), searchBox.getBottom() - 1), button);
            setFocused(searchBox);
            return true;
        }
        if (ScrollGrip.clicked(mouseX, mouseY, button, grip)) {
            return true;
        }
        int cell = cellAt(mouseX, mouseY);
        if (cell >= 0) {
            cursor = cell;
            // the arrow keys go to the grid again, not to the search
            setFocused(null);
            if (button == GLFW.GLFW_MOUSE_BUTTON_LEFT) {
                playClick();
                activate(cell, mouseX);
                return true;
            }
            if (button == GLFW.GLFW_MOUSE_BUTTON_RIGHT && grid.kind(cell) == HamonSlotGrid.Kind.ITEM) {
                Choice choice = choices.get(grid.index(cell));
                if (choice.gene() != null) {
                    deletePress(choice.id());
                }
                else {
                    toggleFavorite(choice.id());
                }
                return true;
            }
        }
        if (super.mouseClicked(mouseX, mouseY, button)) {
            return true;
        }
        return closeOnSecondClick(ClientKey.make(InputConstants.Type.MOUSE, button));
    }

    private void playClick() {
        minecraft.getSoundManager().play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(
                net.minecraft.sounds.SoundEvents.UI_BUTTON_CLICK, 1.0F));
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        hoverTip.cancel();
        if (birthMenu.mouseScrolled(scrollY)) {
            return true;
        }
        if (overGrid(mouseX, mouseY) || grip.over(mouseX, mouseY)) {
            scroll = Mth.clamp(scroll - scrollY * PITCH, 0, maxScroll());
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        hoverTip.cancel();
        return birthMenu.mouseDragged(mouseY, button) || ScrollGrip.dragged(mouseY, button, grip)
                || super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        return birthMenu.mouseReleased(button) || ScrollGrip.released(button, grip)
                || super.mouseReleased(mouseX, mouseY, button);
    }

    // the open birth menu keeps the keys from the search
    @Override
    public boolean charTyped(char codePoint, int modifiers) {
        return birthMenu.isOpen() || super.charTyped(codePoint, modifiers);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (birthMenu.keyPressed(keyCode)) {
            return true;
        }
        boolean typing = getFocused() instanceof EditBox;
        // a letter typed into the search is not the key that opened the window
        if (!typing && closeOnSecondClick(ClientKey.make(keyCode == GLFW.GLFW_KEY_UNKNOWN
                ? InputConstants.Type.SCANCODE
                : InputConstants.Type.KEYSYM, keyCode == GLFW.GLFW_KEY_UNKNOWN ? scanCode : keyCode))) {
            return true;
        }
        if (keyCode == GLFW.GLFW_KEY_ESCAPE && openKind != null) {
            toggleStrip(openKind);
            return true;
        }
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
        boolean enter = keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER;
        // Enter presses the control Tab went to; from the search, or after the pointer or the arrows, it takes the cursor
        if (enter && !typing && getFocused() != null && minecraft.getLastInputType() == InputType.KEYBOARD_TAB
                && super.keyPressed(keyCode, scanCode, modifiers)) {
            return true;
        }
        if (enter && cursor >= 0) {
            activate(cursor, Double.NaN);
            return true;
        }
        // Page Up / Page Down turn the grid's pages even from the search; Home and End stay the field's while it has the keys
        if (grip.pageKey(keyCode, !typing)) {
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean keyReleased(int keyCode, int scanCode, int modifiers) {
        if (releasesHeldScancode(keyHeld, keyCode, scanCode)) {
            scancodeLetGo = true;
        }
        return super.keyReleased(keyCode, scanCode, modifiers);
    }

    static boolean releasesHeldScancode(@Nullable ClientKey keyHeld, int keyCode, int scanCode) {
        return keyCode == GLFW.GLFW_KEY_UNKNOWN && keyHeld != null
                && keyHeld.equals(ClientKey.make(InputConstants.Type.SCANCODE, scanCode));
    }

    private boolean closeOnSecondClick(ClientKey keyPressed) {
        if (!holdMode && keyHeld != null && keyHeld.equals(keyPressed)) {
            onClose();
            return true;
        }
        return false;
    }

    /** A tab at the window's left for Tab and Enter: the window draws the tab, this its ring while the keys are on it. */
    private final class FilterTab extends AbstractButton {
        private final FilterMode mode;

        private FilterTab(int x, int y, int width, FilterMode mode) {
            super(x, y, width, HamonLayout.TAB_HEIGHT, mode.label());
            this.mode = mode;
        }

        @Override
        public void onPress() {
            setFilterMode(mode);
        }

        @Override
        public void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
            if (isFocused() && minecraft.getLastInputType().isKeyboard()) {
                graphics.renderOutline(getX(), getY(), getWidth(), getHeight(), 0xFF000000 | theme.selectionOutline);
            }
        }

        @Override
        protected void updateWidgetNarration(NarrationElementOutput output) {
            defaultButtonNarrationText(output);
        }
    }

    /** The grid or the list view, by 1.16's two icons: the view shown is the one that cannot be pressed. */
    private final class ViewButton extends AbstractButton {
        private final ViewMode view;

        private ViewButton(int x, int y, ViewMode view) {
            super(x, y, GoldExperienceChooseLifeformLayout.CONTROL, GoldExperienceChooseLifeformLayout.CONTROL, Component.empty());
            this.view = view;
        }

        @Override
        public void onPress() {
            setViewMode(view);
        }

        @Override
        public void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
            active = savedViewMode != view;
            super.renderWidget(graphics, mouseX, mouseY, partialTick);
            RenderSystem.enableBlend();
            graphics.blit(LIFEFORM_CHOOSE, getX(), getY(), view.u, 68, width, height, 128, 128);
            RenderSystem.disableBlend();
        }

        @Override
        protected void updateWidgetNarration(NarrationElementOutput output) {
            output.add(net.minecraft.client.gui.narration.NarratedElementType.TITLE, view.label());
        }
    }
}
