package rotp.addons.twoh.client.overwrite.page;

import static rotp.addons.twoh.client.overwrite.page.PageDraw.ERROR;
import static rotp.addons.twoh.client.overwrite.page.PageDraw.INK;
import static rotp.addons.twoh.client.overwrite.page.PageDraw.INK_FAINT;
import static rotp.addons.twoh.client.overwrite.page.PageDraw.INK_SOFT;
import static rotp.addons.twoh.client.overwrite.page.PageDraw.PENDING;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import javax.annotation.Nullable;

import org.lwjgl.glfw.GLFW;

import rotp.addons.twoh.client.hud.CorpsePower;
import rotp.addons.twoh.client.overwrite.CorpseCaps;
import rotp.addons.twoh.client.overwrite.CorpseLimitText;
import rotp.addons.twoh.client.overwrite.FormVariants;
import rotp.addons.twoh.client.overwrite.ItemPricing;
import rotp.addons.twoh.client.overwrite.OwCodes.FormKind;
import rotp.addons.twoh.client.overwrite.OwCodes.TargetKind;
import rotp.addons.twoh.client.overwrite.OwItems;
import rotp.addons.twoh.client.overwrite.OwModel.OpDef;
import rotp.addons.twoh.client.overwrite.OwPricing;
import rotp.addons.twoh.client.overwrite.OwQuotes;
import rotp.addons.twoh.client.overwrite.OwState;
import rotp.addons.twoh.client.overwrite.OwText;
import rotp.addons.twoh.net.OverwriteWire.SessionNonce;
import rotp.addons.twoh.overwrite.OverwriteEntityCatalogue;
import rotp.addons.twoh.overwrite.limits.TwohCorpseLimits.Limits;
import rotp.core.config.client.screen.PaperKit;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.flag.FeatureFlagSet;
import net.minecraft.world.flag.FeatureFlags;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.BaseFireBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.LiquidBlock;
import net.neoforged.fml.ModList;

/**
 * The form picker (frontend brief 5.4, canon brief 8) in the Truth Page's right column: what a form change can turn its
 * source into. Items and blocks only as the server lists them for this player (ordinary items he has held, never
 * enchanted ones; a block through its item); blocks without an item (fluids, fire), creatures and objects from the
 * registries. A search over name, id and mod; seven filters; recent and pinned at hand; for an item a count from 1 to
 * its stack size, its price for that count from the shared price code and, when the 20-minute window raises it, how
 * many were made in it. What the Saint's Corpse does not allow yet from this source is greyed with a lock and says what
 * it takes ({@link FormVariants}); an item made from empty space keeps to the left arm's count, scarcity and rarity.
 */
final class FormPicker {
    static final int ALL = 0, BLOCKS = 1, FLUIDS = 2, ITEMS = 3, CREATURES = 4, OBJECTS = 5, PINNED = 6;
    static final String[] FILTER_KEYS = {"all", "blocks", "fluids", "items", "creatures", "objects", "pinned"};
    private static final int TILE = 22;
    private static final int GAP = 2;
    private static final int COLS = 8;
    /**
     * Below the grid (pass H1-D4): a gap, the chosen line (13), its count or shapes (16), then the note, then the price
     * and the charge (24 above the buttons); the note gets a line of its own, one line kept for it always so the grid
     * does not jump when a tile is chosen.
     */
    static final int FOOTER = 5 + 13 + 16 + 24;
    static final int NOTE_MIN = 12;

    /**
     * One thing a form can become. {@code group}: BLOCKS, FLUIDS, ITEMS, CREATURES or OBJECTS. A block result with an
     * item is priced and counted as that item ({@code itemRaw}); -1 otherwise.
     */
    record Entry(FormKind kind, int raw, ResourceLocation id, String name, String mod, int group, double scarcity,
            String rarity, int maxStack, int itemRaw) {
        String key() {
            return kind + ":" + id;
        }
    }

    /** What the page gives the picker: its session, its souls, and where an inscription goes. */
    interface Host {
        SessionNonce nonce();

        long souls();

        TargetKind targetKind();

        int targetRow();

        int opIndex();

        /** What the change starts from; null when the target cannot be changed. */
        @Nullable
        FormVariants.Source source();

        void sound();

        void close();
    }

    /** Recent choices and pinned ones, for this client session only (brief 5.4). */
    private static final Set<String> RECENT_SET = new LinkedHashSet<>();
    private static final Set<String> PINNED_SET = new LinkedHashSet<>();
    private static final int RECENT_MAX = 16;

    private final Host host;
    private int filter = ALL;
    private String query = "";
    @Nullable
    private PaperKit.Field field;
    private final PaperScroll scroll = new PaperScroll();
    private final List<Entry> entries = new ArrayList<>();
    private final Map<String, ItemStack> icons = new HashMap<>();
    @Nullable
    private Entry chosen;
    private int count = 1;
    /** The chosen shape's place in the catalogue's list, for a block made from a block. */
    private int shape;
    @Nullable
    private PaperKit.Field countField;
    private final List<Runnable> clicks = new ArrayList<>();
    private final List<int[]> boxes = new ArrayList<>();
    private int gridTop;
    private int gridBottom;
    private int gridX;

    private final PageHover hover;

    FormPicker(PageHover hover, Host host) {
        this.hover = hover;
        this.host = host;
    }

    // ---------------------------------------------------------------------------------------------- the list
    /** Builds the list once per opening, from what the server lists and the game's registries. */
    void open() {
        entries.clear();
        icons.clear();
        chosen = null;
        count = 1;
        shape = 0;
        scroll.home();
        Set<Integer> creatable = new java.util.HashSet<>();
        OwItems.creatableItems().forEach(creatable::add);
        for (int raw : creatable) {
            Item item = BuiltInRegistries.ITEM.byId(raw);
            if (item == Items.AIR) {
                continue;
            }
            ItemStack stack = new ItemStack(item);
            add(new Entry(FormKind.ITEM, raw, BuiltInRegistries.ITEM.getKey(item), stack.getHoverName().getString(),
                    mod(BuiltInRegistries.ITEM.getKey(item)), ITEMS, OwItems.scarcity(FormKind.ITEM, raw),
                    stack.getRarity().name(), stack.getMaxStackSize(), raw), stack);
        }
        for (Block block : BuiltInRegistries.BLOCK) {
            Item item = block.asItem();
            int raw = BuiltInRegistries.BLOCK.getId(block);
            ResourceLocation id = BuiltInRegistries.BLOCK.getKey(block);
            if (item != Items.AIR) {
                int itemRaw = BuiltInRegistries.ITEM.getId(item);
                if (creatable.contains(itemRaw)) {
                    ItemStack stack = new ItemStack(item);
                    add(new Entry(FormKind.BLOCK, raw, id, block.getName().getString(), mod(id), BLOCKS,
                            OwItems.scarcity(FormKind.ITEM, itemRaw), stack.getRarity().name(), 1, itemRaw), stack);
                }
            }
            else if (block instanceof LiquidBlock || block instanceof BaseFireBlock) {
                ItemStack icon = block instanceof LiquidBlock
                        ? new ItemStack(block.defaultBlockState().getFluidState().getType().getBucket())
                        : new ItemStack(Items.FLINT_AND_STEEL);
                add(new Entry(FormKind.BLOCK, raw, id, block.getName().getString(), mod(id), FLUIDS,
                        OwItems.scarcity(FormKind.BLOCK, raw), "COMMON", 1, -1), icon);
            }
        }
        // the server's form catalogue: no Stand bodies or ability products (its synced list), nothing it forbids
        // or has disabled, and one kind per name (final acceptance H1-D21)
        Set<ResourceLocation> standProducts = OwState.excludedEntityKinds();
        var level = Minecraft.getInstance().level;
        FeatureFlagSet enabled = level != null ? level.enabledFeatures() : FeatureFlags.DEFAULT_FLAGS;
        Set<String> names = new HashSet<>();
        for (EntityType<?> type : BuiltInRegistries.ENTITY_TYPE) {
            ResourceLocation id = BuiltInRegistries.ENTITY_TYPE.getKey(type);
            String name = type.getDescription().getString();
            if (!OverwriteEntityCatalogue.formKind(type, enabled) || !offered(id, name, standProducts, names)) {
                continue;
            }
            int raw = BuiltInRegistries.ENTITY_TYPE.getId(type);
            add(new Entry(FormKind.ENTITY, raw, id, name, mod(id),
                    type.getCategory() == MobCategory.MISC ? OBJECTS : CREATURES,
                    OwItems.scarcity(FormKind.ENTITY, raw), "COMMON", 1, -1), ItemStack.EMPTY);
        }
        if (field != null) {
            field.setValue(query);
        }
    }

    /**
     * Whether a kind the catalogue accepts is offered: not a Stand product, and the first of its name (the registry
     * lists the game's own kinds before a mod's); a later namesake is left out, as the time flow's kinds list does.
     */
    static boolean offered(ResourceLocation id, String name, Set<ResourceLocation> standProducts, Set<String> names) {
        return !standProducts.contains(id) && names.add(name.strip().toLowerCase(Locale.ROOT));
    }

    private void add(Entry e, ItemStack icon) {
        entries.add(e);
        icons.put(e.key(), icon);
    }

    private static String mod(ResourceLocation id) {
        return ModList.get().getModContainerById(id.getNamespace()).map(c -> c.getModInfo().getDisplayName())
                .orElse(id.getNamespace());
    }

    /**
     * The entries a filter and a search show, in the list's order; PINNED shows the pinned first, then the recent.
     * Pure.
     */
    static List<Entry> shown(List<Entry> all, int filter, SearchQuery query, Set<String> pinned, Set<String> recent) {
        List<Entry> out = new ArrayList<>();
        if (filter == PINNED) {
            for (Set<String> set : List.of(pinned, recent)) {
                for (String key : set) {
                    for (Entry e : all) {
                        if (e.key().equals(key) && !out.contains(e) && matches(e, query)) {
                            out.add(e);
                        }
                    }
                }
            }
            return out;
        }
        for (Entry e : all) {
            if ((filter == ALL || e.group() == filter) && matches(e, query)) {
                out.add(e);
            }
        }
        return out;
    }

    private static boolean matches(Entry e, SearchQuery query) {
        return query.isEmpty() || query.matches(e.name(), e.id().toString(), e.mod());
    }

    /** The count a stepper may hold: 1 to the stack size for an item; a block result is the shape's own count. */
    static int clampCount(@Nullable Entry e, int wanted) {
        if (e == null || e.kind() != FormKind.ITEM) {
            return 1;
        }
        return Math.max(1, Math.min(e.maxStack(), wanted));
    }

    /** As {@link #clampCount(Entry, int)}, held to {@code cap} as well (the left arm's count for one creation). */
    static int clampCount(@Nullable Entry e, int wanted, int cap) {
        return Math.min(clampCount(e, wanted), Math.max(1, cap));
    }

    /** Whether an entry is a living thing as a result: a creature. */
    static boolean living(Entry e) {
        return e.kind() == FormKind.ENTITY && e.group() == CREATURES;
    }

    /**
     * Why this entry cannot be made from {@code source} now, or null: a threshold of the change's variants that the
     * parts in {@code mask} do not meet, else, for an item from empty space, a scarcity or rarity past the values now
     * (with the part that lifts it). Pure.
     */
    @Nullable
    static Component lockReason(@Nullable FormVariants.Source source, Entry e, CorpseCaps.Entry corpse, int mask,
            @Nullable Limits limits) {
        if (source == null) {
            return null;
        }
        List<String> variants = FormVariants.of(source, e.kind(), living(e));
        CorpseCaps.Need gate = CorpseCaps.lock(corpse, mask, variants);
        if (gate != null) {
            return gate.needs();
        }
        if (variants.contains(FormVariants.ITEM_CREATION)) {
            CorpseLimitText.Unlock u = CorpseLimitText.unlock(limits,
                    v -> FormVariants.creationAllows(v, e.scarcity(), e.rarity()));
            if (!u.allowed()) {
                return u.reason();
            }
        }
        return null;
    }

    /** How many of this item one creation may make from this source: the left arm's count from empty space. */
    static int countCap(@Nullable FormVariants.Source source, Entry e, @Nullable Limits limits) {
        if (source != FormVariants.Source.EMPTY || e.kind() != FormKind.ITEM || limits == null) {
            return e.maxStack();
        }
        return FormVariants.maxCount(limits.values(), e.maxStack());
    }

    @Nullable
    private net.minecraft.resources.ResourceLocation formId() {
        return OwState.defs().op(host.opIndex()).map(OpDef::id).orElse(null);
    }

    @Nullable
    private Limits limits() {
        net.minecraft.resources.ResourceLocation id = formId();
        return id != null ? CorpseLimitText.limits(id) : null;
    }

    @Nullable
    private Component lockReason(Entry e) {
        net.minecraft.resources.ResourceLocation id = formId();
        return lockReason(host.source(), e, id != null ? CorpseCaps.of(id) : CorpseCaps.Entry.NONE, CorpsePower.mask(),
                limits());
    }

    private int countCap(Entry e) {
        return countCap(host.source(), e, limits());
    }

    /** The count an inscription of this entry sends: an item's chosen count, else one. */
    private int sentCount(Entry e) {
        return e.kind() == FormKind.ITEM ? clampCount(e, count, countCap(e)) : 1;
    }

    /** The shape an inscription of this entry sends: the chosen one for a block made from a block, else single. */
    private int sentShape(Entry e) {
        return shapesOffered(e) ? Math.max(0, Math.min(shape, shapes().size() - 1)) : 0;
    }

    /** The server's word on this very inscription (overwrite_quote v1 with its result), or null before it answers. */
    @Nullable
    private OwQuotes.Answer quote(Entry e) {
        Minecraft mc = Minecraft.getInstance();
        long now = mc.level != null ? mc.level.getGameTime() : 0;
        return OwQuotes.answer(host.nonce(), OwQuotes.Key.form(host.targetKind(), host.targetRow(), host.opIndex(),
                sentShape(e), e.kind(), e.raw(), sentCount(e)), now);
    }

    /**
     * The price for this source: the server's quote of this very inscription once it came; before it (or with no quote
     * channel), an item or a block with an item by the shared creation price, else the old formula.
     */
    private long price(Entry e) {
        return OwQuotes.priceOr(quote(e), () -> e.itemRaw() >= 0
                ? ItemPricing.get().creation(e.scarcity(), e.rarity(), OwItems.createdInWindow(e.itemRaw()), sentCount(e))
                : ItemPricing.get().form(host.opIndex(), host.targetKind().name(), host.targetRow(), e.kind().name(),
                        e.raw()));
    }


    // ---------------------------------------------------------------------------------------------- shapes
    /** The catalogue's shapes of the form change (single, vein, cube1..3), in their order. */
    private List<String> shapes() {
        return OwState.defs().op(host.opIndex()).map(OpDef::shapes).orElse(List.of());
    }

    /** A block made from a block (not from empty space, not from a dropped item) takes a shape (Arm v5). */
    private boolean shapesOffered(Entry e) {
        return e.kind() == FormKind.BLOCK && host.source() == FormVariants.Source.BLOCK && shapes().size() > 1;
    }

    /** A shape's side in blocks: a cube's edge, one for the single block and the vein (its reach follows the limit). */
    static int side(String shape) {
        return switch (shape) {
            case "cube1" -> 3;
            case "cube2" -> 5;
            case "cube3" -> 7;
            default -> 1;
        };
    }

    /** The largest side the Saint's Corpse allows now (the server's max_side, 1 to 7; 7 when it sets none). */
    static int maxSide(java.util.Map<String, Double> values) {
        return (int) Math.max(1, Math.min(7, values.getOrDefault("max_side", 7.0)));
    }

    /** Why a shape cannot be chosen now (a cube past the side his parts allow, with what lifts it), or null. Pure. */
    @Nullable
    static Component shapeLock(String shape, @Nullable Limits limits) {
        int side = side(shape);
        if (limits == null || side <= maxSide(limits.values())) {
            return null;
        }
        CorpseLimitText.Unlock u = CorpseLimitText.unlock(limits, v -> maxSide(v) >= side);
        return u.reason();
    }

    // ---------------------------------------------------------------------------------------------- drawing
    void initFields(net.minecraft.client.gui.Font font, java.util.function.Consumer<PaperKit.Field> adder) {
        field = new PaperKit.Field(font, Component.translatable("gui.rotp_twoh.form.search"));
        field.setMaxLength(80);
        field.setHint(Component.translatable("gui.rotp_twoh.form.search").withColor(INK_FAINT & 0xFFFFFF));
        field.setValue(query);
        field.setResponder(value -> {
            if (!value.equals(query)) {
                query = value;
                scroll.home();
            }
        });
        adder.accept(field);
        countField = new PaperKit.Field(font, Component.translatable("gui.rotp_twoh.form.count"));
        countField.setMaxLength(3);
        countField.setFilter(s -> s.isEmpty() || s.chars().allMatch(Character::isDigit));
        countField.setResponder(value -> {
            if (!value.isEmpty()) {
                count = chosen != null ? clampCount(chosen, Integer.parseInt(value), countCap(chosen)) : 1;
            }
        });
        adder.accept(countField);
    }

    void hideFields() {
        if (field != null) {
            field.visible = false;
        }
        if (countField != null) {
            countField.visible = false;
        }
    }

    private void click(int x, int y, int w, int h, Runnable action) {
        boxes.add(new int[] {x, y, w, h});
        clicks.add(action);
    }

    /** Draws the picker in the right column; returns a tooltip for the hovered tile, if any. */
    @Nullable
    List<FormattedCharSequence> render(GuiGraphics g, PageLayout l, int mouseX, int mouseY, float partialTick) {
        Minecraft mc = Minecraft.getInstance();
        boxes.clear();
        clicks.clear();
        List<FormattedCharSequence> tip = null;
        int rx = l.rightX();
        int rw = l.rightW();
        int y = l.top() + 1;
        PageDraw.bold(g, Component.translatable("gui.rotp_twoh.form.title"), rx, y + 4, rw, INK);
        y += 18;
        if (field != null) {
            field.visible = true;
            field.place(rx, y, rw - 20, PaperKit.CONTROL_HEIGHT);
            field.render(g, mouseX, mouseY, partialTick);
        }
        boolean canClear = !query.isEmpty();
        PageDraw.button(g, Component.empty(), rx + rw - 18, y, 18, 18, canClear, canClear && in(mouseX, mouseY, rx + rw - 18,
                y, 18, 18), null);
        PageDraw.cross(g, rx + rw - 13, y + 5, canClear && in(mouseX, mouseY, rx + rw - 18, y, 18, 18));
        if (canClear) {
            click(rx + rw - 18, y, 18, 18, () -> {
                if (field != null) {
                    field.setValue("");
                }
            });
        }
        y += 21;
        ItemStack[] filterIcons = {new ItemStack(Items.COMPASS), new ItemStack(Items.GRASS_BLOCK),
            new ItemStack(Items.WATER_BUCKET), new ItemStack(Items.DIAMOND), new ItemStack(Items.ZOMBIE_SPAWN_EGG),
            new ItemStack(Items.MINECART), ItemStack.EMPTY};
        for (int i = 0; i < FILTER_KEYS.length; i++) {
            int fx = rx + i * 20;
            boolean on = filter == i;
            boolean over = in(mouseX, mouseY, fx, y, 18, 18);
            if (i < PINNED) {
                PageDraw.filter(g, Component.empty(), fx, y, 18, 18, on, over);
                g.renderItem(filterIcons[i], fx + 1, y + 1);
            }
            else {
                PageDraw.iconFilter(g, PageDraw.STAR_ON, 9, fx, y, 18, on, over);
            }
            if (over) {
                tip = PageText.tip(Component.translatable("gui.rotp_twoh.form.filter." + FILTER_KEYS[i]));
            }
            final int f = i;
            click(fx, y, 18, 18, () -> {
                filter = f;
                scroll.home();
                host.sound();
            });
        }
        PageDraw.fitText(g, Component.translatable("gui.rotp_twoh.form.filter." + FILTER_KEYS[filter]),
                rx + FILTER_KEYS.length * 20 + 3, y + 5, rw - FILTER_KEYS.length * 20 - 3, INK);
        y += 21;
        List<Entry> list = shown(entries, filter, SearchQuery.parse(query), PINNED_SET, RECENT_SET);
        int fy = l.bottom() - 18;
        // the chosen tile's note (its lock, the server's refusal or the 20-minute window), measured before the grid
        Entry sel = chosen;
        Component chosenLock = sel != null ? lockReason(sel) : null;
        if (sel != null && chosenLock == null && shapesOffered(sel)) {
            chosenLock = shapeLock(shapes().get(sentShape(sel)), limits());
        }
        OwQuotes.Answer refused = sel != null ? quote(sel) : null;
        boolean serverRefused = refused != null && !refused.priced();
        Component window = sel != null && sel.itemRaw() >= 0 && OwItems.createdInWindow(sel.itemRaw()) > 0
                ? Component.translatable("gui.rotp_twoh.form.window", OwItems.windowMinutes(),
                        OwItems.createdInWindow(sel.itemRaw())) : null;
        int noteH = chosenLock != null ? PageDraw.bandHeight(chosenLock, rw)
                : serverRefused ? PageDraw.bandHeight(refused.state().label(), rw)
                : window != null ? PageDraw.wrapHeight(window, rw) + 2 : 0;
        gridX = rx;
        gridTop = y;
        int rows = gridRows(y, fy, noteH);
        gridBottom = y + rows * (TILE + GAP) - GAP;
        int total = (list.size() + COLS - 1) / COLS;
        if (list.isEmpty()) {
            Component empty = filter == ITEMS && !OwItems.creatableItems().iterator().hasNext()
                    ? Component.translatable("gui.rotp_twoh.form.empty_items") : Component.translatable("gui.rotp_twoh.form.none");
            PageDraw.wrap(g, empty, rx, y + 4, rw, INK_SOFT, gridBottom);
        }
        g.enableScissor(rx - 1, gridTop, rx + rw, gridBottom);
        int start = scroll.offset() / (TILE + GAP);
        for (int i = start * COLS; i < list.size() && i < (start + rows + 1) * COLS; i++) {
            Entry e = list.get(i);
            int gx = rx + (i % COLS) * (TILE + GAP);
            int gy = gridTop + (i / COLS - start) * (TILE + GAP);
            boolean over = in(mouseX, mouseY, gx, gy, TILE, TILE) && mouseY < gridBottom;
            PageDraw.tile(g, gx, gy, TILE, chosen != null && chosen.key().equals(e.key()), over);
            ItemStack icon = icons.get(e.key());
            if (e.kind() == FormKind.ENTITY) {
                PageDraw.typeIcon(g, e.id(), -1, gx + 3, gy + 3, false);
            }
            else if (icon != null && !icon.isEmpty()) {
                g.renderItem(icon, gx + 3, gy + 3);
            }
            Component locked = lockReason(e);
            if (locked != null) {
                // the core's "cannot use": the tile faded under paper, the lock in its corner
                g.fill(gx + 1, gy + 1, gx + TILE - 1, gy + TILE - 1, (PageDraw.PAPER_LIGHT & 0xFFFFFF) | 0xA0000000);
                PaperKit.glyph(g, PaperKit.Glyph.LOCK, gx + TILE - 9, gy + 1, INK_SOFT);
            }
            if (over) {
                // dark ink on the paper, as every page tooltip (pass H1-D2: these were left white)
                List<Component> lines = new ArrayList<>();
                lines.add(Component.literal(e.name()));
                lines.add(Component.literal(e.id() + " · " + e.mod()));
                if (e.scarcity() >= 0) {
                    lines.add(scarcityLine(e));
                }
                if (locked != null) {
                    lines.add(locked);
                }
                tip = PageText.tip(lines);
            }
            if (gy >= gridTop && gy + TILE <= gridBottom) {
                click(gx, gy, TILE, TILE, () -> choose(e));
            }
        }
        g.disableScissor();
        scroll.layout(gridTop, gridBottom - gridTop, Math.max(1, total) * (TILE + GAP));
        PageDraw.scrollbar(g, scroll, rx + rw - PaperScroll.BAR_W, gridTop, gridBottom, false);
        y = gridBottom + 5;
        if (countField != null) {
            countField.visible = chosen != null && chosen.kind() == FormKind.ITEM;
        }
        if (chosen != null) {
            Entry e = chosen;
            int cap = countCap(e);
            PageDraw.star(g, rx, y, PINNED_SET.contains(e.key()));
            click(rx - 1, y - 1, 11, 11, () -> {
                if (!PINNED_SET.remove(e.key())) {
                    PINNED_SET.add(e.key());
                }
                host.sound();
            });
            PageDraw.fitText(g, Component.translatable("gui.rotp_twoh.form.chosen", e.name()), rx + 12, y,
                    rw - 12 - 80, INK);
            if (e.scarcity() >= 0) {
                PageDraw.textRight(g, scarcityLine(e), rx + rw, y, INK_SOFT);
            }
            y += 13;
            if (e.kind() == FormKind.ITEM) {
                Component label = Component.translatable("gui.rotp_twoh.form.count");
                PageDraw.text(g, label, rx, y + 2, INK_SOFT);
                int sx = rx + Math.max(28, PageDraw.width(label) + 6);
                PageDraw.button(g, Component.literal("-"), sx, y, 12, 12, count > 1, in(mouseX, mouseY, sx, y, 12, 12),
                        null);
                click(sx, y, 12, 12, () -> setCount(count - 1));
                if (countField != null) {
                    countField.place(sx + 14, y - 2, 30, 16);
                    countField.render(g, mouseX, mouseY, partialTick);
                }
                PageDraw.button(g, Component.literal("+"), sx + 46, y, 12, 12, count < cap,
                        in(mouseX, mouseY, sx + 46, y, 12, 12), null);
                click(sx + 46, y, 12, 12, () -> setCount(count + 1));
                PageDraw.text(g, "/ " + cap, sx + 62, y + 2, INK_SOFT);
                if (cap < e.maxStack()) {
                    // the left arm's count: what one creation may make now, and what lifts it to the stack
                    int stack = e.maxStack();
                    CorpseLimitText.Unlock u = CorpseLimitText.unlock(limits(),
                            v -> FormVariants.maxCount(v, stack) >= stack);
                    if (u.need() != null) {
                        hover.zone(g, sx + 62, y, PageDraw.width(Component.literal("/ " + cap)), 12,
                                Component.translatable("gui.rotp_twoh.form.count_cap", cap, u.need().who(), stack));
                    }
                }
            }
            else if (shapesOffered(e)) {
                shapeChips(g, rx, y, rw, mouseX, mouseY);
            }
            else if (e.itemRaw() >= 0) {
                PageDraw.text(g, Component.translatable("gui.rotp_twoh.form.blocks_changed", 1), rx, y + 2, INK_SOFT);
            }
            y += 16;
            // the note on its own lines, above the price (pass H1-D4: the lock was drawn over the price line)
            if (chosenLock != null) {
                PageDraw.band(g, rx, y, rw, chosenLock, PaperKit.Glyph.LOCK, INK_SOFT, null);
            }
            else if (serverRefused) {
                // the server's refusal of this very inscription (its quote), e.g. stand_proof or what cannot be made
                PageDraw.band(g, rx, y, rw, refused.state().label(), PaperKit.Glyph.WARNING, ERROR, null);
            }
            else if (window != null) {
                PageDraw.wrap(g, window, rx, y, rw, PENDING, fy - 26);
            }
            long price = price(e);
            long souls = host.souls();
            boolean short_ = price > souls;
            Component line = price < 0 ? Component.translatable("gui.rotp_twoh.form.price", "—", OwText.souls(souls))
                    : short_ ? Component.translatable("gui.rotp_twoh.form.price_short", OwText.souls(price),
                            OwText.souls(price - souls))
                    : Component.translatable("gui.rotp_twoh.form.price", OwText.souls(price), OwText.souls(souls));
            PageDraw.fitText(g, line, rx, fy - 24, rw, short_ ? ERROR : INK);
            int ticks = price > 0 ? OwPricing.chargeTicks(price) : 0;
            if (ticks > 0) {
                PageDraw.text(g, Component.translatable("gui.rotp_twoh.page.charge", OwText.oneDecimal(ticks / 20.0)), rx,
                        fy - 13, INK_SOFT);
            }
        }
        Component inscribe = Component.translatable("gui.rotp_twoh.page.inscribe");
        int bw = Math.max(44, PageDraw.buttonWidth(inscribe, false));
        boolean can = chosen != null && chosenLock == null && !serverRefused;
        PageDraw.button(g, inscribe, rx, fy, bw, 18, can, can && in(mouseX, mouseY, rx, fy, bw, 18), null);
        if (can) {
            click(rx, fy, bw, 18, this::inscribe);
        }
        Component back = Component.translatable("gui.rotp_twoh.form.back");
        int kw = Math.max(44, PageDraw.buttonWidth(back, false));
        PageDraw.button(g, back, rx + bw + 3, fy, kw, 18, true, in(mouseX, mouseY, rx + bw + 3, fy, kw, 18), null);
        click(rx + bw + 3, fy, kw, 18, host::close);
        return tip;
    }

    /**
     * The shapes a block made from a block can take, as filter chips in one row (single, connected same blocks, the
     * three cubes); a cube past the side his parts allow is drawn locked and says what lifts it in the hover window.
     */
    private void shapeChips(GuiGraphics g, int x, int y, int w, int mouseX, int mouseY) {
        List<String> all = shapes();
        Limits limits = limits();
        int cx = x;
        for (int i = 0; i < all.size(); i++) {
            String name = all.get(i);
            Component label = Component.translatableWithFallback("gui.rotp_twoh.form.shape." + name, name);
            Component lock = shapeLock(name, limits);
            int cw = PageDraw.chipWidth(label, lock != null);
            if (cx + cw > x + w) {
                break;
            }
            boolean over = in(mouseX, mouseY, cx, y - 2, cw, 14);
            PageDraw.filter(g, label, cx, y - 2, cw, 14, i == shape, over, lock != null);
            hover.zone(g, cx, y - 2, cw, 14, Component.translatableWithFallback(
                    "gui.rotp_twoh.form.shape." + name + ".desc", ""), lock);
            int index = i;
            click(cx, y - 2, cw, 14, () -> {
                shape = index;
                host.sound();
            });
            cx += cw + 2;
        }
    }

    /**
     * How many rows of tiles fit between {@code top} and the buttons at {@code fy} with the footer below them and a note
     * {@code noteH} high (one line kept at least): the note then ends above the price line. Pure.
     */
    static int gridRows(int top, int fy, int noteH) {
        return Math.max(1, (fy - FOOTER - Math.max(NOTE_MIN, noteH) - top + GAP) / (TILE + GAP));
    }

    private static Component scarcityLine(Entry e) {
        return Component.translatable("gui.rotp_twoh.form.scarcity", OwText.oneDecimal(e.scarcity()),
                Component.translatable("gui.rotp_twoh.form.tier." + OwItems.tier(e.scarcity())));
    }

    private static boolean in(double mx, double my, int x, int y, int w, int h) {
        return mx >= x && my >= y && mx < x + w && my < y + h;
    }

    private void choose(Entry e) {
        chosen = e;
        count = clampCount(e, count, countCap(e));
        if (countField != null) {
            countField.setValue(Integer.toString(count));
        }
        host.sound();
    }

    private void setCount(int wanted) {
        count = chosen != null ? clampCount(chosen, wanted, countCap(chosen)) : 1;
        if (countField != null) {
            countField.setValue(Integer.toString(count));
        }
        host.sound();
    }

    private void inscribe() {
        Entry e = chosen;
        if (e == null || lockReason(e) != null
                || shapesOffered(e) && shapeLock(shapes().get(sentShape(e)), limits()) != null) {
            return;
        }
        RECENT_SET.remove(e.key());
        RECENT_SET.add(e.key());
        while (RECENT_SET.size() > RECENT_MAX) {
            RECENT_SET.remove(RECENT_SET.iterator().next());
        }
        rotp.addons.twoh.client.overwrite.OwRequests.inscribeForm(host.nonce(), host.targetKind(), host.targetRow(),
                host.opIndex(), sentShape(e), e.kind(), e.raw(), sentCount(e));
        host.sound();
        host.close();
    }

    // ---------------------------------------------------------------------------------------------- input
    boolean click(double mx, double my) {
        for (int i = boxes.size() - 1; i >= 0; i--) {
            int[] b = boxes.get(i);
            if (in(mx, my, b[0], b[1], b[2], b[3])) {
                clicks.get(i).run();
                return true;
            }
        }
        return false;
    }

    boolean scroll(double mx, double my, double amount) {
        if (in(mx, my, gridX, gridTop, COLS * (TILE + GAP) + 8, gridBottom - gridTop)) {
            scroll.wheel(amount, TILE + GAP);
            return true;
        }
        return false;
    }

    boolean key(int key) {
        switch (key) {
            case GLFW.GLFW_KEY_PAGE_UP -> scroll.page(-1, TILE + GAP);
            case GLFW.GLFW_KEY_PAGE_DOWN -> scroll.page(1, TILE + GAP);
            case GLFW.GLFW_KEY_HOME -> scroll.home();
            case GLFW.GLFW_KEY_END -> scroll.end();
            default -> {
                return false;
            }
        }
        return true;
    }

    PaperScroll grid() {
        return scroll;
    }
}
