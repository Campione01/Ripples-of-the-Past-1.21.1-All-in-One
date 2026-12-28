package rotp.addons.twoh.client.overwrite.page;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Predicate;
import java.util.function.ToIntFunction;
import java.util.stream.Stream;

import javax.annotation.Nullable;

import rotp.addons.twoh.ItemCreation;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.client.overwrite.CorpseCaps;
import rotp.addons.twoh.client.overwrite.CorpseLimitText;
import rotp.addons.twoh.client.overwrite.FormVariants;
import rotp.addons.twoh.client.overwrite.HoldTime;
import rotp.addons.twoh.client.overwrite.ItemPricing;
import rotp.addons.twoh.client.overwrite.OwCodes.FormKind;
import rotp.addons.twoh.client.overwrite.OwCodes.TargetKind;
import rotp.addons.twoh.client.overwrite.OwItems;
import rotp.addons.twoh.client.overwrite.OwQuotes;
import rotp.addons.twoh.client.overwrite.OwRequests;
import rotp.addons.twoh.client.overwrite.OwRows;
import rotp.addons.twoh.client.overwrite.OwState;
import rotp.addons.twoh.client.overwrite.OwText;
import rotp.addons.twoh.client.overwrite.line.LineControl.Choice;
import rotp.addons.twoh.client.overwrite.line.LineControl.Option;
import rotp.addons.twoh.client.overwrite.line.LineControl.Switch;
import rotp.addons.twoh.client.overwrite.line.LineControl.Typed;
import rotp.addons.twoh.client.overwrite.line.LineOffer;
import rotp.addons.twoh.net.FormKindsPayload;
import rotp.addons.twoh.overwrite.FormTrials;
import rotp.addons.twoh.overwrite.KindNames;
import rotp.addons.twoh.overwrite.Looks;
import rotp.addons.twoh.overwrite.OverwriteAvailability;
import rotp.addons.twoh.overwrite.OverwriteEntityCatalogue;
import rotp.addons.twoh.overwrite.conversion.FormAnswers;
import rotp.addons.twoh.overwrite.conversion.FormSwitch;
import rotp.addons.twoh.overwrite.conversion.FormTable;
import rotp.addons.twoh.overwrite.conversion.FormTable.Into;
import rotp.addons.twoh.overwrite.conversion.portal.PortalForm;
import rotp.addons.twoh.overwrite.limits.TwohCorpseLimits;
import rotp.addons.twoh.overwrite.limits.TwohCorpseLimits.Limits;
import rotp.core.api.entity.BossLikeEntities;

import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.flag.FeatureFlagSet;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseFireBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.SoulFireBlock;
import net.neoforged.fml.ModList;

/**
 * A change of form as he has set it up so far: what can come of its target, what of that he has picked, how many of it,
 * how far it reaches and how long it lasts. All there is stands in the list, what he can pick first. Then comes what the
 * Saint's Corpse does not allow yet from this source, which says what it takes ({@link FormVariants}), and last what the
 * server does not let this player make, an item he never had or a block of one. All of that keeps its place when he asks for
 * the look alone, and what can be nothing but a look comes behind it. An item made from empty space keeps to the left arm's
 * count, scarcity and rarity. Whether the change can be written, and for how much, is answered here once ({@link #offer}).
 * Draws nothing. Client thread.
 */
public final class FormDraft {
    /** What an {@link Entry} is, by its group. */
    public static final int BLOCKS = 1, FLUIDS = 2, ITEMS = 3, CREATURES = 4, OBJECTS = 5;
    /** The {@link #choices} by their ids: how far a block's change reaches, how large a portal is, how long the change lasts. */
    static final String AREA = "area", SIZE = "size", TIME = "time";
    /** The id of {@link #ownTime}. */
    static final String SECONDS = "seconds";
    /** One block of a portal or a small one, which comes first. */
    private static final List<String> PORTAL_SHAPES = List.of("vein", "single");
    /** The times that have words of their own, in seconds; 0 is until it is undone. */
    private static final List<Integer> NAMED_SECONDS = List.of(0, 60, 300, 600);
    private static final TagKey<Block> FORBIDDEN_BLOCKS = tag(Registries.BLOCK, "form_forbidden");
    /** What no player can be changed into: kinds no body can wear. */
    private static final TagKey<EntityType<?>> FORBIDDEN_MORPHS = tag(Registries.ENTITY_TYPE, "morph_forbidden");
    /** What he wrote last, by {@link Entry#key}, the newest at the end; for this client session only (brief 5.4). */
    private static final Set<String> RECENT = new LinkedHashSet<>();
    private static final int RECENT_MAX = 16;
    /** The scarcity of what is only looked like: it changes neither the price nor what he may. */
    private static final double UNGRADED = -1;
    /** What locks an entry that no part of the Saint's Corpse would open: there is nothing to say about it. */
    static final Component NOT_HIS = CommonComponents.EMPTY;

    /**
     * One thing a form can become. {@code group}: BLOCKS, FLUIDS, ITEMS, CREATURES or OBJECTS. A block result with an
     * item is priced and counted as that item ({@code itemRaw}); -1 otherwise.
     */
    public record Entry(FormKind kind, int raw, ResourceLocation id, String name, String mod, int group, double scarcity,
            String rarity, int maxStack, int itemRaw) {
        String key() {
            return kind + ":" + id;
        }

        boolean matches(SearchQuery query) {
            return query.isEmpty() || query.matches(name, id.toString(), mod);
        }
    }

    /** What decides which entries there are and which of them he can pick. */
    private record Basis(@Nullable FormTable.Source source, int parts, @Nullable Limits limits, Set<Integer> creatable,
            FormKindsPayload kinds, int scarcityRevision) {}

    /** The entries in their order, and what locks those he cannot pick. */
    private record Listing(Basis basis, List<Entry> entries, Map<Entry, Component> locks) {}

    private final PageSession session;
    private final PageDraft of;
    /** By {@link #looksOnly}. Each goes through everything there is, so it is made only when it is asked for on another basis. */
    private final Map<Boolean, Listing> listings;
    private final Map<String, ItemStack> stacks = new HashMap<>();
    @Nullable
    private Entry chosen;
    private int chosenRevision;
    private int count = 1;
    /** The chosen shape's place in the catalogue's list, for a block made from a block. */
    private int shape;
    /** A portal's size as he set it; null for as large as he can make it. */
    @Nullable
    private String portalShape;
    /** How long it is to last as he set it, in seconds, 0 until it is undone; null for as long as it does by itself. */
    @Nullable
    private Integer seconds;
    /** The same as he typed it; empty while he takes one that has words, or none. */
    private String typedSeconds = "";
    /** What he has switched on. This and the time stay when he picks something else, where that takes them too. */
    private final Set<FormSwitch> switched = EnumSet.noneOf(FormSwitch.class);

    /** With nothing picked yet; {@code of} is the form operation's draft on the target that is changed. */
    FormDraft(PageSession session, PageDraft of) {
        this(session, of, new HashMap<>());
    }

    /** The same change with a pick of its own. */
    FormDraft(FormDraft other) {
        this(other.session, other.of, other.listings);
    }

    private FormDraft(PageSession session, PageDraft of, Map<Boolean, Listing> listings) {
        this.session = session;
        this.of = of;
        this.listings = listings;
    }

    // ---------------------------------------------------------------------------------------------- what can come of it
    private Listing listing() {
        return listing(looksOnly());
    }

    private Listing listing(boolean looksOnly) {
        Basis now = new Basis(source(), session.corpseParts(), limits(), OwItems.creatableItems(), OwState.formKinds(),
                OwItems.scarcityRevision());
        Listing kept = listings.get(looksOnly);
        if (kept == null || !kept.basis().equals(now)) {
            kept = list(now, looksOnly);
            listings.put(looksOnly, kept);
        }
        return kept;
    }

    private Listing list(Basis basis, boolean looksOnly) {
        Level level = session.level();
        List<Entry> all = level == null || basis.source() == null ? List.of()
                : results(basis.source(), basis.creatable(), basis.kinds(), level, looksOnly);
        CorpseCaps.Entry corpse = CorpseCaps.of(of.op().id());
        Component look = lookLock();
        Map<Entry, Component> locks = new HashMap<>();
        for (Entry e : all) {
            Component lock = looksOnly && isLook(basis.source(), into(e)) ? look
                    : lockReason(basis.source(), e, basis.creatable(), corpse, basis.parts(), basis.limits());
            if (lock != null) {
                locks.put(e, lock);
            }
        }
        ToIntFunction<Entry> place = looksOnly ? placesWithoutLook() : e -> {
            Component lock = locks.get(e);
            return lock == null ? 0 : lock != NOT_HIS ? 1 : 2;
        };
        return new Listing(basis, all.stream().sorted(Comparator.comparingInt(place)).toList(), locks);
    }

    /** Where he finds each while he does not ask for the look alone; one place behind all of them for what is not there then. */
    private ToIntFunction<Entry> placesWithoutLook() {
        Map<String, Integer> places = new HashMap<>();
        listing(false).entries().forEach(e -> places.put(e.key(), places.size()));
        return e -> places.getOrDefault(e.key(), places.size());
    }

    /**
     * What a source can become, by the table of forms ({@link FormTable#makes}), whether he can have it or not: the
     * {@linkplain KnownItems items} the game shows, with those the server lists for him; the block of each of them, and those
     * without an item that everybody knows, the fluids with a bucket and the fires; the kinds that the
     * server says can be made: no Stand bodies or ability products, nothing it forbids or has disabled, and one of several
     * that are the same to whoever sees them (final acceptance H1-D21).
     *
     * @param creatable the registry ids of the items the server lists for him
     * @param kinds     what the server says a change of form ends in
     * @param looksOnly he has switched on that only the picture changes: where the table lets him, everything there is to see
     *                  is listed, for nobody has to own it and no body has to wear it
     */
    public static List<Entry> results(FormTable.Source source, Set<Integer> creatable,
            FormKindsPayload kinds, Level level, boolean looksOnly) {
        FeatureFlagSet enabled = level.enabledFeatures();
        List<Entry> out = new ArrayList<>();
        Predicate<Into> made = into -> FormTable.makes(source, into);
        Predicate<Into> looks = into -> looksOnly && isLook(source, into);
        if (made.test(Into.PORTAL)) {
            // Among all the blocks nobody would look for them.
            for (PortalForm.Kind kind : PortalForm.Kind.values()) {
                Block block = kind.state().getBlock();
                int raw = BuiltInRegistries.BLOCK.getId(block);
                ResourceLocation id = BuiltInRegistries.BLOCK.getKey(block);
                out.add(new Entry(FormKind.BLOCK, raw, id, block.getName().getString(), mod(id), BLOCKS,
                        OwItems.scarcity(FormKind.BLOCK, raw), "COMMON", 1, -1));
            }
        }
        Set<Item> known = KnownItems.in(level);
        creatable.stream().sorted().map(BuiltInRegistries.ITEM::byId).forEach(known::add);
        known.removeIf(ItemCreation::technical);
        List<Item> items = Stream.concat(known.stream(), looksOnly
                ? BuiltInRegistries.ITEM.stream().filter(item -> !known.contains(item)) : Stream.empty())
                .filter(item -> item != Items.AIR && item.isEnabled(enabled)
                        && !kinds.items().contains(BuiltInRegistries.ITEM.getKey(item))).toList();
        boolean anyItem = looks.test(Into.ITEM);
        for (Item item : items) {
            ItemStack stack = item.getDefaultInstance();
            if (anyItem || made.test(Into.ITEM) && known.contains(item)) {
                int raw = BuiltInRegistries.ITEM.getId(item);
                ResourceLocation id = BuiltInRegistries.ITEM.getKey(item);
                out.add(new Entry(FormKind.ITEM, raw, id, KindNames.of(stack).getString(), mod(id), ITEMS,
                        anyItem ? UNGRADED : OwItems.scarcity(FormKind.ITEM, raw), stack.getRarity().name(), stack.getMaxStackSize(), raw));
            }
        }
        Predicate<Block> fits = block -> {
            Into into = Into.of(block);
            return !kinds.blocks().contains(BuiltInRegistries.BLOCK.getKey(block)) && (looks.test(into)
                    ? block.isEnabled(enabled) && Looks.isVisible(block.defaultBlockState())
                    : made.test(into) && !block.builtInRegistryHolder().is(FORBIDDEN_BLOCKS));
        };
        Map<Item, Block> blocks = new HashMap<>();
        for (Block block : BuiltInRegistries.BLOCK) {
            Item item = block.asItem();
            if (item != Items.AIR) {
                // one for each item: a torch on a wall and a filled cauldron have its picture too
                if (item instanceof BlockItem own && own.getBlock() == block) {
                    blocks.put(item, block);
                }
                else {
                    blocks.putIfAbsent(item, block);
                }
            }
            else if ((sprite(block) != null || bucket(block) != Items.AIR) && fits.test(block)) {
                int raw = BuiltInRegistries.BLOCK.getId(block);
                ResourceLocation id = BuiltInRegistries.BLOCK.getKey(block);
                out.add(new Entry(FormKind.BLOCK, raw, id, KindNames.of(block).getString(), mod(id), FLUIDS,
                        looks.test(Into.of(block)) ? UNGRADED : OwItems.scarcity(FormKind.BLOCK, raw), "COMMON", 1, -1));
            }
        }
        for (Item item : items) {
            Block block = blocks.get(item);
            boolean look = block != null && looks.test(Into.of(block));
            if (block != null && (look || known.contains(item)) && fits.test(block)) {
                int itemRaw = BuiltInRegistries.ITEM.getId(item);
                ResourceLocation id = BuiltInRegistries.BLOCK.getKey(block);
                out.add(new Entry(FormKind.BLOCK, BuiltInRegistries.BLOCK.getId(block), id, KindNames.of(block).getString(), mod(id), BLOCKS,
                        look ? UNGRADED : OwItems.scarcity(FormKind.ITEM, itemRaw), item.getDefaultInstance().getRarity().name(), 1, itemRaw));
            }
        }
        Map<String, List<EntityType<?>>> named = new HashMap<>();
        boolean worn = (source == FormTable.Source.PLAYER || source == FormTable.Source.SELF) && !looks.test(Into.CREATURE);
        for (EntityType<?> type : BuiltInRegistries.ENTITY_TYPE) {
            ResourceLocation id = BuiltInRegistries.ENTITY_TYPE.getKey(type);
            String name = KindNames.of(type).getString();
            boolean living = kinds.creatures().contains(id);
            if ((living || kinds.things().contains(id)) && made.test(living ? Into.CREATURE : Into.OBJECT)
                    && !(worn && living && type.is(FORBIDDEN_MORPHS))
                    && isNew(type, named.computeIfAbsent(id.getNamespace() + ":" + name.strip().toLowerCase(Locale.ROOT),
                            key -> new ArrayList<>()), level)) {
                int raw = BuiltInRegistries.ENTITY_TYPE.getId(type);
                out.add(new Entry(FormKind.ENTITY, raw, id, name, mod(id), living ? CREATURES : OBJECTS,
                        living && looks.test(Into.CREATURE) ? UNGRADED : OwItems.scarcity(FormKind.ENTITY, raw), "COMMON", 1, -1));
            }
        }
        return out;
    }

    /**
     * Whether a kind is another one than those of its name in its mod, and counts it among them: the same body twice is one to him,
     * a head and its tail are two.
     */
    private static boolean isNew(EntityType<?> type, List<EntityType<?>> named, Level level) {
        boolean isNew = named.stream().noneMatch(other -> {
            Entity one = FormTrials.sample(type, level);
            Entity twin = FormTrials.sample(other, level);
            return one == null || twin == null || one.getClass() == twin.getClass() && type.getDimensions().equals(other.getDimensions());
        });
        named.add(type);
        return isNew;
    }

    /** Whether he can switch on that only the picture changes, by the table of forms. */
    private static boolean isLook(@Nullable FormTable.Source source, Into into) {
        return source != null && FormTable.switches(source, into, FormTable.natural(source, into)).contains(FormSwitch.LOOKS_ONLY);
    }

    /** The same, and he has. */
    private boolean isLook(Into into) {
        return looksOnly() && isLook(source(), into);
    }

    /** Whether he has switched on that only the picture changes; it is so where a change has that switch. */
    boolean looksOnly() {
        return switched.contains(FormSwitch.LOOKS_ONLY);
    }

    private static <T> TagKey<T> tag(ResourceKey<Registry<T>> registry, String path) {
        return TagKey.create(registry, ResourceLocation.fromNamespaceAndPath(TheWorldOverHeavenAddon.MOD_ID,
                "overwrite/" + path));
    }

    private static String mod(ResourceLocation id) {
        return ModList.get().getModContainerById(id.getNamespace()).map(c -> c.getModInfo().getDisplayName())
                .orElse(id.getNamespace());
    }

    private static Item bucket(Block block) {
        return block instanceof LiquidBlock ? block.defaultBlockState().getFluidState().getType().getBucket() : Items.AIR;
    }

    /** The sprite of the game's GUI atlas that shows a block which has neither an item nor a bucket: any fire. Else null. */
    @Nullable
    private static ResourceLocation sprite(Block block) {
        return block instanceof SoulFireBlock ? TheWorldOverHeavenAddon.id("form/soul_fire")
                : block instanceof BaseFireBlock ? TheWorldOverHeavenAddon.id("form/fire") : null;
    }

    /** The same for an entry; null for one that has a {@link #stack} or a picture of its kind. */
    @Nullable
    static ResourceLocation sprite(Entry e) {
        return e.kind() == FormKind.BLOCK ? sprite(BuiltInRegistries.BLOCK.byId(e.raw())) : null;
    }

    /**
     * All of it as it is set: what he can pick, then what a part of the Saint's Corpse would open, then the rest, each in the
     * order of {@link #results}; for the look alone in the same places, and then what can be nothing else. The same list until
     * one of these changes for him.
     */
    public List<Entry> entries() {
        return listing().entries();
    }

    /** What locks those of the {@link #entries} that he cannot pick, each as {@link #lock(Entry)} has it. */
    Map<Entry, Component> locks() {
        return listing().locks();
    }

    /** What the change starts from; null when the target cannot be changed. */
    @Nullable
    FormTable.Source source() {
        return PageOps.source(session.page(), of.kind(), of.row());
    }

    /** What the table of forms calls this entry. */
    public static Into into(Entry e) {
        return switch (e.kind()) {
            case ITEM -> Into.ITEM;
            case BLOCK -> Into.of(BuiltInRegistries.BLOCK.byId(e.raw()));
            case ENTITY -> living(e) ? Into.CREATURE : Into.OBJECT;
        };
    }

    /** The portal a being walks about as when it is made this, or null. */
    @Nullable
    static PortalForm.Kind portal(Entry e) {
        return e.kind() == FormKind.BLOCK ? PortalForm.Kind.of(BuiltInRegistries.BLOCK.byId(e.raw())) : null;
    }

    /** Whether an entry is a living thing as a result: a creature. */
    public static boolean living(Entry e) {
        return e.kind() == FormKind.ENTITY && e.group() == CREATURES;
    }

    /** How scarce it is; null when the server has not said. */
    @Nullable
    static Component scarcity(Entry e) {
        return e.scarcity() < 0 ? null : Component.translatable("gui.rotp_twoh.form.scarcity",
                OwText.oneDecimal(e.scarcity()), Component.translatable("gui.rotp_twoh.form.tier."
                        + OwItems.tier(e.scarcity())));
    }

    /** The stack that shows an entry, the same one each time; an empty one for a creature, a portal and what has a {@link #sprite}. */
    ItemStack stack(Entry e) {
        return stacks.computeIfAbsent(e.key(), key -> {
            if (e.itemRaw() >= 0) {
                return BuiltInRegistries.ITEM.byId(e.itemRaw()).getDefaultInstance();
            }
            if (e.kind() == FormKind.BLOCK) {
                return bucket(BuiltInRegistries.BLOCK.byId(e.raw())).getDefaultInstance();
            }
            Item thing = living(e) ? null : OverwriteEntityCatalogue.thing(BuiltInRegistries.ENTITY_TYPE.byId(e.raw()), session.level());
            return thing == null ? ItemStack.EMPTY : thing.getDefaultInstance();
        });
    }

    /** What he wrote last, by {@link Entry#key}, the newest at the end. */
    static Set<String> recent() {
        return RECENT;
    }

    // ---------------------------------------------------------------------------------------------- what the Corpse allows
    @Nullable
    private Limits limits() {
        return CorpseLimitText.limits(of.op().id());
    }

    /**
     * Why this entry cannot be made from {@code source} now, or null: a threshold of the change's variants that the
     * parts in {@code mask} do not meet, else a scarcity or rarity past the values now (with the part that lifts it):
     * for an item from empty space or of a stack, for a creature a change ends in, and for a block or item while a change is held to
     * what one could own, which neither fire nor a boat is; of himself he can make those from the start. Without a word
     * ({@link #NOT_HIS}) where no part opens it: an item, or the block of one, that is not {@code creatable}. Pure.
     */
    @Nullable
    public static Component lockReason(@Nullable FormTable.Source source, Entry e, Set<Integer> creatable, CorpseCaps.Entry corpse,
            int mask, @Nullable Limits limits) {
        if (source == null) {
            return null;
        }
        if (e.itemRaw() >= 0 && !creatable.contains(e.itemRaw())) {
            return NOT_HIS;
        }
        List<String> variants = FormVariants.of(source, e.kind(), living(e));
        CorpseCaps.Need gate = CorpseCaps.lock(corpse, mask, variants);
        if (gate != null) {
            return gate.needs();
        }
        Predicate<Map<String, Double>> allows = null;
        if (FormVariants.makesStack(source, e.kind())) {
            allows = v -> FormVariants.creationAllows(v, e.scarcity(), e.rarity());
        }
        else if (e.itemRaw() >= 0 || variants.contains(FormVariants.CHANGE)) {
            allows = living(e) ? v -> FormVariants.creatureChangeAllows(v, e.scarcity(),
                    BossLikeEntities.is(BuiltInRegistries.ENTITY_TYPE.byId(e.raw())))
                    : e.itemRaw() >= 0 ? v -> FormVariants.ownChangeAllows(v, e.scarcity(), e.rarity())
                    : v -> !FormVariants.ownOnly(v);
        }
        if (allows != null) {
            CorpseLimitText.Unlock u = CorpseLimitText.unlock(limits, allows);
            if (!u.allowed()) {
                return u.reason();
            }
        }
        return null;
    }

    /**
     * What it takes to make this entry of the target, whatever size or time is set; {@link #NOT_HIS} for one that no part
     * opens, null when he can.
     */
    @Nullable
    Component lock(Entry e) {
        return locks().get(e);
    }

    /** What it takes to change only the picture of the target; null when he can. */
    @Nullable
    private Component lookLock() {
        FormTable.Source source = source();
        CorpseCaps.Need look = source == null ? null : CorpseCaps.lock(CorpseCaps.of(of.op().id()), session.corpseParts(),
                List.of(TwohCorpseLimits.lookVariant(source, isBoss())));
        return look == null ? null : look.needs();
    }

    private boolean isBoss() {
        return of.kind() == TargetKind.MARK && session.page().mark(of.row())
                .filter(mark -> BossLikeEntities.is(BuiltInRegistries.ENTITY_TYPE.get(mark.type()))).isPresent();
    }

    /** What it takes to make anything of this kind of the target, whichever he picks and switches on; null when he can make some of it. */
    @Nullable
    Component shut(Into into) {
        return isLook(source(), into) && lookLock() == null ? null : gate(into);
    }

    /** The same as it is set now. */
    @Nullable
    Component lock(Into into) {
        return isLook(into) ? lookLock() : gate(into);
    }

    /** The same for what is more than a picture. */
    @Nullable
    private Component gate(Into into) {
        FormTable.Source source = source();
        FormKind kind = switch (into) {
            case ITEM -> FormKind.ITEM;
            case CREATURE, OBJECT -> FormKind.ENTITY;
            case BLOCK, FLUID, FIRE, PORTAL -> FormKind.BLOCK;
        };
        CorpseCaps.Need gate = source == null ? null : CorpseCaps.lock(CorpseCaps.of(of.op().id()), session.corpseParts(),
                FormVariants.of(source, kind, into == Into.CREATURE));
        return gate == null ? null : gate.needs();
    }

    /** What it takes for the picked one as it is set now: itself, its reach, its size or its time; null when he can. */
    @Nullable
    private Component lock() {
        Component lock = lock(chosen);
        return lock != null ? lock : choices().stream().map(choice -> choice.options().stream()
                        .filter(option -> option.id().equals(choice.chosen())).findFirst().map(Option::lock).orElse(null))
                .filter(Objects::nonNull).findFirst().orElse(null);
    }

    // ---------------------------------------------------------------------------------------------- how many
    /** The count a stepper may hold: 1 to the stack size for an item; a block result is the shape's own count. */
    static int clampCount(Entry e, int wanted) {
        if (e.kind() != FormKind.ITEM) {
            return 1;
        }
        return Math.max(1, Math.min(e.maxStack(), wanted));
    }

    /** As {@link #clampCount(Entry, int)}, held to {@code cap} as well (the left arm's count for one creation). */
    static int clampCount(Entry e, int wanted, int cap) {
        return Math.min(clampCount(e, wanted), Math.max(1, cap));
    }

    /** How many of this item he may make from this source at once: the left arm's count of nothing or of a stack, else one. */
    public static int countCap(@Nullable FormTable.Source source, Entry e, @Nullable Limits limits) {
        if (source == null || !FormVariants.makesStack(source, e.kind())) {
            return 1;
        }
        return limits == null ? e.maxStack() : FormVariants.maxCount(limits.values(), e.maxStack());
    }

    /** The same for the picked one; 1 while nothing is. */
    int countCap() {
        return chosen == null ? 1 : countCap(source(), chosen, limits());
    }

    int count() {
        return count;
    }

    /** Held to what one creation may make of the picked one. */
    void count(int wanted) {
        count = chosen != null ? clampCount(chosen, wanted, countCap()) : 1;
    }

    // ---------------------------------------------------------------------------------------------- how it is set
    /** What he has picked; null for nothing yet. */
    @Nullable
    Entry chosen() {
        if (chosen != null && chosenRevision != OwItems.scarcityRevision()) {
            chosen = entries().stream().filter(e -> e.key().equals(chosen.key())).findFirst().orElse(null);
            chosenRevision = OwItems.scarcityRevision();
        }
        return chosen;
    }

    /** Picks an entry of the list. */
    void choose(Entry e) {
        chosen = e;
        chosenRevision = OwItems.scarcityRevision();
        count(count);
    }

    /**
     * What there is to choose about the picked one besides itself: a portal's size, how far the change of a block reaches,
     * and how long it lasts. A choice that a part of the Saint's Corpse would open can be set too, and says what it takes.
     */
    List<Choice> choices() {
        return chosen == null ? List.of() : choices(into(chosen));
    }

    /** The same about whatever he picks next of this kind; what he set before stays. */
    List<Choice> choices(Into into) {
        List<Choice> out = new ArrayList<>();
        if (into == Into.PORTAL) {
            out.add(new Choice(SIZE, PORTAL_SHAPES.stream().map(this::portalSize).toList(), portalShape()));
        }
        if (shapesOffered(into)) {
            Limits limits = limits();
            out.add(new Choice(AREA, shapes().stream()
                    .map(name -> new Option(name, BlockShapes.label(name), shapeLock(name, limits))).toList(),
                    shapes().get(blockShape())));
        }
        if (takesTime(into)) {
            int now = seconds(into);
            out.add(new Choice(TIME, Stream.concat(NAMED_SECONDS.stream().filter(named -> named <= longestSeconds()), Stream.of(now))
                    .distinct().sorted().map(each -> time(into, each)).toList(), Integer.toString(now)));
        }
        return out;
    }

    /** Sets one of the {@link #choices} to an option by its id. */
    void set(String choice, String option) {
        switch (choice) {
            case AREA -> shape = Math.max(0, shapes().indexOf(option));
            case SIZE -> portalShape = option;
            case TIME -> {
                seconds = Integer.parseInt(option);
                typedSeconds = "";
            }
            default -> throw new IllegalArgumentException("A change of form has no " + choice);
        }
    }

    /**
     * What would not happen by itself and he can ask for, by the table of forms: each is off until he turns it. After these
     * the {@linkplain PageDraft#switches() switches} that any other write has as well.
     */
    List<Switch> switches() {
        return chosen == null ? List.of() : switches(into(chosen));
    }

    /** The same about whatever he picks next of this kind. */
    List<Switch> switches(Into into) {
        FormAnswers answers = answers(into);
        return Stream.concat(turnable(into, answers).stream().map(each -> new Switch(id(each), each.label(), answers.has(each), null)),
                of.switches().stream()).toList();
    }

    private List<FormSwitch> turnable(Into into, FormAnswers answers) {
        FormTable.Source source = source();
        return source == null ? List.of() : FormTable.switches(source, into, answers);
    }

    private static String id(FormSwitch each) {
        return each.name().toLowerCase(Locale.ROOT);
    }

    /** Turns one of the {@link #switches} over by its id, and says whether there is one. What is picked stays if it is still there. */
    boolean turn(Into into, String id) {
        FormAnswers answers = answers(into);
        FormSwitch turned = turnable(into, answers).stream().filter(each -> id(each).equals(id)).findFirst().orElse(null);
        if (turned == null) {
            return of.turn(id);
        }
        FormTable.Change change = FormTable.change(source(), into);
        FormAnswers next = change.with(answers, turned, !answers.has(turned));
        change.switches().forEach(each -> {
            if (next.has(each)) {
                switched.add(each);
            }
            else {
                switched.remove(each);
            }
        });
        if (chosen != null) {
            chosen = entries().stream().filter(e -> e.key().equals(chosen.key()) && lock(e) != NOT_HIS).findFirst().orElse(null);
            count(count);
        }
        return true;
    }

    // ---------------------------------------------------------------------------------------------- shapes
    /** The catalogue's shapes of the form change (single, vein, cube1..3), in their order. */
    private List<String> shapes() {
        return of.op().shapes();
    }

    /** A block made from a block (not from empty space, not from a dropped item) takes a shape (Arm v5). */
    private boolean shapesOffered(Into into) {
        return (into == Into.BLOCK || into == Into.FLUID || into == Into.FIRE) && source() == FormTable.Source.BLOCK
                && shapes().size() > 1;
    }

    private int blockShape() {
        return Math.max(0, Math.min(shape, shapes().size() - 1));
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
    static int maxSide(Map<String, Double> values) {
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

    // ---------------------------------------------------------------------------------------------- a portal's size, and the time
    /** What his parts allow him while he makes such a thing of himself; nothing limits him so in others, nor in a mere look. */
    private Map<String, Double> selfValues(Into into) {
        Limits limits = source() == FormTable.Source.SELF && into != Into.CREATURE && !isLook(into) ? limits() : null;
        return limits != null ? limits.values() : Map.of();
    }

    /** What it takes to choose this while he makes such a thing of himself, or null when he can. */
    @Nullable
    private Component selfLock(Into into, Predicate<Map<String, Double>> allows) {
        return allows.test(selfValues(into)) ? null : CorpseLimitText.unlock(limits(), allows).reason();
    }

    private String portalShape() {
        return portalShape != null ? portalShape : TwohCorpseLimits.portalPatch(selfValues(Into.PORTAL)) ? "vein" : "single";
    }

    private Option portalSize(String name) {
        return new Option(name, Component.translatable("gui.rotp_twoh.form.portal.size." + name),
                selfLock(Into.PORTAL, values -> name.equals("single") || TwohCorpseLimits.portalPatch(values)));
    }

    /** The longest time a change can be given, in seconds. */
    static int longestSeconds() {
        return OwRows.rules().formMaxSeconds();
    }

    /** Whether a change of this kind can be given a time as it is set, by the table of forms. */
    private boolean takesTime(Into into) {
        FormTable.Source source = source();
        return source != null && FormTable.refusal(source, into, untimed(into).withSeconds(1)) == OverwriteAvailability.Code.OK;
    }

    /** How long it lasts as it is set; by itself until it is undone, or as long as his parts allow him. */
    private int seconds(Into into) {
        return seconds != null ? seconds : TwohCorpseLimits.formSeconds(selfValues(into), 0, longestSeconds());
    }

    private Option time(Into into, int each) {
        return new Option(Integer.toString(each), NAMED_SECONDS.contains(each)
                ? Component.translatable("gui.rotp_twoh.form.portal.time." + each)
                : Component.translatable("gui.rotp_twoh.cap.unit.seconds", each),
                selfLock(into, values -> TwohCorpseLimits.formSeconds(values, each, longestSeconds()) == each));
    }

    /** A time of his own in whole seconds, beside the choice of {@link #TIME}; null while nothing picked takes one. */
    @Nullable
    Typed ownTime() {
        return chosen == null ? null : ownTime(into(chosen));
    }

    /** The same about whatever he picks next of this kind. */
    @Nullable
    Typed ownTime(Into into) {
        return takesTime(into) ? new Typed(SECONDS, typedSeconds, HoldTime.MAX_DIGITS,
                Component.translatable("overwrite.rotp_twoh.unit.seconds"), null) : null;
    }

    /**
     * Takes the text of {@link #ownTime}, held to the {@linkplain #longestSeconds() longest}; none, or 0, is for as long as
     * it lasts by itself. Returns whether that changed anything; what is no number changes nothing.
     */
    boolean ownTime(Into into, String text) {
        if (!takesTime(into) || !HoldTime.digits(text)) {
            return false;
        }
        int typed = Math.min(HoldTime.parse(text), longestSeconds());
        Integer next = typed == 0 ? null : typed;
        boolean changed = !Objects.equals(next, seconds) || !HoldTime.text(typed).equals(typedSeconds);
        seconds = next;
        typedSeconds = HoldTime.text(typed);
        return changed;
    }

    // ---------------------------------------------------------------------------------------------- whether it can be written
    /** The count an inscription of this entry sends: an item's chosen count, else one. */
    private int sentCount(Entry e) {
        return e.kind() == FormKind.ITEM ? clampCount(e, count, countCap()) : 1;
    }

    /** The shape an inscription of this entry sends: the chosen one for a block made from a block, else single. */
    private int sentShape(Entry e) {
        return shapesOffered(into(e)) ? blockShape() : 0;
    }

    /**
     * What an inscription that ends in this asks for beside what it ends in: how long it lasts, a portal's size, what he has
     * switched on where the change has it, else what comes by itself.
     */
    private FormAnswers answers(Into into) {
        return takesTime(into) ? untimed(into).withSeconds(seconds(into)) : untimed(into);
    }

    /** The same without a time. */
    private FormAnswers untimed(Into into) {
        FormTable.Source source = source();
        FormTable.Change change = source == null ? null : FormTable.change(source, into);
        if (change == null) {
            return FormAnswers.NONE;
        }
        FormAnswers out = into == Into.PORTAL ? change.natural().withPatch(portalShape().equals("vein")) : change.natural();
        for (FormSwitch each : switched) {
            if (turnable(into, out).contains(each)) {
                out = change.with(out, each, true);
            }
        }
        return out;
    }

    /** What the server is asked to price: this very inscription. */
    private OwQuotes.Key quoteKey(Entry e) {
        return OwQuotes.Key.form(of.kind(), of.row(), of.op().index(), sentShape(e), e.kind(), e.raw(), sentCount(e),
                answers(into(e)), of.lasts());
    }

    /** The server's word on this very inscription (overwrite_quote v1 with its result), or null before it answers. */
    @Nullable
    private OwQuotes.Answer quote(Entry e) {
        return session.answer(quoteKey(e));
    }

    /**
     * What the picked one costs in souls as it is set, as {@link PagePrices#shown} gives it; -1 while nothing is picked,
     * and for one he cannot make as it is set: the server prices the shorter or smaller change that he can.
     */
    long price() {
        return chosen() == null || lock() != null ? -1 : price(chosen);
    }

    /**
     * The local estimate is an item or a block with an item by the shared creation price, the same however many he made
     * (P-12), else the old formula.
     */
    private long price(Entry e) {
        return PagePrices.shown(quote(e), session.answers(quoteKey(e)), () -> e.itemRaw() >= 0
                ? ItemPricing.get().creation(e.scarcity(), e.rarity(), OwItems.createdInWindow(e.itemRaw()), sentCount(e))
                : ItemPricing.get().form(of.op().index(), of.kind().name(), of.row(), e.kind().name(), e.raw()));
    }

    /**
     * Whether the change can be written as it is set now, for how much, or why not; as open as the operation itself while
     * nothing is picked.
     */
    public LineOffer offer() {
        Entry e = chosen();
        if (e == null || !PageOps.exists(session.page(), of.kind(), of.row())) {
            return of.offer();
        }
        Component lock = lock();
        if (lock != null) {
            return LineOffer.locked(lock);
        }
        OwQuotes.Answer answer = quote(e);
        return answer != null && !answer.priced() ? LineOffer.refused(answer.state().label())
                : PagePrices.offer(price(e), souls(), answer);
    }

    /** What he has to pay with. */
    long souls() {
        return session.page().souls();
    }

    /** Why it has to wait now, while he speaks another write; null when it need not. */
    @Nullable
    Component busy() {
        return of.busy();
    }

    /** Whether its button {@linkplain PageDraft#takes() takes} a press now. */
    boolean takes() {
        return of.takes();
    }

    /** Sends it at the price that is shown, and says whether it was sent; as {@link PageDraft#write}. */
    public boolean write() {
        Entry e = chosen();
        LineOffer offer = offer();
        if (e == null || !offer.ready() || !takes()) {
            return false;
        }
        RECENT.remove(e.key());
        RECENT.add(e.key());
        while (RECENT.size() > RECENT_MAX) {
            RECENT.remove(RECENT.iterator().next());
        }
        of.wrote();
        OwRequests.inscribeForm(session.page().nonce(), of.kind(), of.row(), of.op().index(), sentShape(e), e.kind(),
                e.raw(), sentCount(e), answers(into(e)), of.lasts(), offer.souls());
        return true;
    }
}
