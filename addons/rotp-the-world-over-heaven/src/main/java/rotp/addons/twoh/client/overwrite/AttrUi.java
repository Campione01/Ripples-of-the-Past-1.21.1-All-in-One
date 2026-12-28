package rotp.addons.twoh.client.overwrite;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;
import javax.annotation.Nullable;
import net.minecraft.resources.ResourceLocation;
import rotp.addons.twoh.client.overwrite.OwModel.OpDef;
import rotp.addons.twoh.net.AttributeEditorPayloads.AttributeRow;
import rotp.addons.twoh.net.AttributeEditorPayloads.Current;
import rotp.addons.twoh.client.overwrite.AttrCatalogue.View;
import rotp.addons.twoh.overwrite.slots.CuriosSlotOverwrites.SlotView;

/**
 * The page's rules for the attribute editor (round 36 HANDOFF-CLIENT), without the game: which operations it serves,
 * which of them takes an attribute, the groups of the attribute list and their order, and the amount each choice
 * offers from the server's bounds for the target.
 */
public final class AttrUi {
    public static final String SET = "attr_set", PERCENT = "attr_percent", TOGGLE = "attr_toggle",
            SLOTS = "curios_slots", GROWTH = "growth", FLIGHT = "flight";
    private static final String OURS = "rotp_twoh";

    /** The game's attribute categories, in the list's order; a category not named here follows them. */
    static final List<String> VANILLA = List.of("generic", "player", "zombie");
    /** The mods that follow the game's categories, in this order; every other mod after them by its name. */
    static final List<String> MODS = List.of("neoforge", "apothic_attributes", "puffish_attributes");

    private AttrUi() {}

    private static boolean ours(OpDef op, String path) {
        return OURS.equals(op.id().getNamespace()) && path.equals(op.id().getPath());
    }

    /** An operation that writes one registry attribute, chosen from its options. */
    public static boolean attribute(OpDef op) {
        return ours(op, SET) || ours(op, PERCENT) || toggle(op);
    }

    public static boolean toggle(OpDef op) {
        return ours(op, TOGGLE) || fixed(op);
    }

    /** Flight: an on/off attribute with an operation of its own, which offers no other. */
    public static boolean fixed(OpDef op) {
        return ours(op, FLIGHT);
    }

    public static boolean percent(OpDef op) {
        return ours(op, PERCENT);
    }

    public static boolean slots(OpDef op) {
        return ours(op, SLOTS);
    }

    public static boolean growth(OpDef op) {
        return ours(op, GROWTH);
    }

    /** The operations whose detail reads the target's catalogue. */
    public static boolean family(OpDef op) {
        return attribute(op) || slots(op) || growth(op);
    }

    /** Whether the page lists the operation: the on/off one only while it holds an attribute without its own. */
    public static boolean listed(OpDef op, List<OpDef> ops) {
        return !ours(op, TOGGLE) || opening(op, ops, null) >= 0;
    }

    /**
     * The option an attribute operation opens with: the attribute chosen last, else its first; the on/off one passes
     * over an attribute that has its own operation, and gives -1 when it holds no other.
     */
    public static int opening(OpDef op, List<OpDef> ops, @Nullable ResourceLocation chosen) {
        int last = optionOf(op, chosen);
        OpDef own = ours(op, TOGGLE) ? find(ops, FLIGHT) : null;
        if (own == null) {
            return Math.max(0, last);
        }
        if (last >= 0 && optionOf(own, chosen) < 0) {
            return last;
        }
        for (int i = 0; i < op.options().size(); i++) {
            if (optionOf(own, attributeAt(op, i)) < 0) {
                return i;
            }
        }
        return -1;
    }

    /** The place of an attribute among the operation's options, or -1. */
    public static int optionOf(OpDef op, @Nullable ResourceLocation attribute) {
        if (attribute == null) {
            return -1;
        }
        String id = attribute.toString();
        for (int i = 0; i < op.options().size(); i++) {
            if (op.options().get(i).id().equals(id)) {
                return i;
            }
        }
        return -1;
    }

    /** The attribute an option names, or null. */
    @Nullable
    public static ResourceLocation attributeAt(OpDef op, int option) {
        return attribute(op) && option >= 0 && option < op.options().size()
                ? ResourceLocation.tryParse(op.options().get(option).id()) : null;
    }

    /** One operation of this editor by its path, or null. */
    @Nullable
    public static OpDef find(List<OpDef> ops, String path) {
        for (OpDef op : ops) {
            if (ours(op, path)) {
                return op;
            }
        }
        return null;
    }

    /**
     * The operation that writes the attribute: its own when it has one, else the current one when it lists it, else the
     * toggle for an on/off attribute, else the value way (the percent way when that is the current one and lists it).
     */
    @Nullable
    public static OpDef opFor(List<OpDef> ops, OpDef current, ResourceLocation attribute) {
        OpDef own = find(ops, FLIGHT);
        if (own != null && optionOf(own, attribute) >= 0) {
            return own;
        }
        if (optionOf(current, attribute) >= 0) {
            return current;
        }
        for (String path : new String[] {TOGGLE, SET, PERCENT}) {
            OpDef op = find(ops, path);
            if (op != null && optionOf(op, attribute) >= 0) {
                return op;
            }
        }
        return null;
    }

    /** The other way to write a number: the percent way for the value way and back; null for anything else. */
    @Nullable
    public static OpDef otherWay(List<OpDef> ops, OpDef op) {
        return ours(op, SET) ? find(ops, PERCENT) : ours(op, PERCENT) ? find(ops, SET) : null;
    }

    /** Every attribute the editor offers, once each, in the operations' order (value way, then on/off). */
    public static List<ResourceLocation> attributes(List<OpDef> ops) {
        Map<String, ResourceLocation> out = new LinkedHashMap<>();
        for (String path : new String[] {SET, PERCENT, TOGGLE, FLIGHT}) {
            OpDef op = find(ops, path);
            if (op == null) {
                continue;
            }
            for (OwModel.Option o : op.options()) {
                ResourceLocation id = ResourceLocation.tryParse(o.id());
                if (id != null) {
                    out.putIfAbsent(id.toString(), id);
                }
            }
        }
        return List.copyOf(out.values());
    }

    @Nullable
    public static AttributeRow row(@Nullable View catalogue, @Nullable ResourceLocation attribute) {
        if (catalogue == null || attribute == null) {
            return null;
        }
        for (AttributeRow r : catalogue.attributes()) {
            if (r.id().equals(attribute)) {
                return r;
            }
        }
        return null;
    }

    /** The target's count of a Curios slot, or -1 when it has none of that kind. */
    public static int slotCount(@Nullable View catalogue, String slot) {
        var row = slotRow(catalogue, slot);
        return row == null ? -1 : row.count();
    }

    @Nullable
    public static SlotView slotRow(@Nullable View catalogue, @Nullable String slot) {
        if (catalogue != null) {
            for (var s : catalogue.slots()) {
                if (s.id().equals(slot)) {
                    return s;
                }
            }
        }
        return null;
    }

    /** The slot a choice names: its place in the catalogue's list of every slot kind; null when there is none. */
    @Nullable
    public static String slotAt(@Nullable View catalogue, int option) {
        return catalogue != null && option >= 0 && option < catalogue.slotIds().size()
                ? catalogue.slotIds().get(option) : null;
    }

    /** The first slot kind the target has, as its place in the catalogue's list; 0 when it has none. */
    public static int firstSlot(@Nullable View catalogue) {
        if (catalogue != null) {
            for (int i = 0; i < catalogue.slotIds().size(); i++) {
                if (slotCount(catalogue, catalogue.slotIds().get(i)) >= 0) {
                    return i;
                }
            }
        }
        return 0;
    }

    /** Growth: 0 adult, 1 baby, as the operation's options; the way the target can go first. */
    public static int growthOption(@Nullable View catalogue) {
        return catalogue != null && !catalogue.adult() && catalogue.baby() ? 1 : 0;
    }

    /** Whether growth can go the chosen way on this target (true while the catalogue is not in yet). */
    public static boolean growthOpen(@Nullable View catalogue, int option) {
        return catalogue == null || (option == 1 ? catalogue.baby() : catalogue.adult());
    }

    /**
     * The amount the detail offers for the chosen attribute or slot, from the server's bounds for this target: the
     * value way from the target's value bounds, starting at its value; the percent way from its percent bounds; the
     * on/off way 0 or 1, starting at the other state; a slot change from the slot bounds. Null without the bounds.
     */
    @Nullable
    public static OwModel.Magnitude range(OpDef op, int option, @Nullable View catalogue) {
        if (catalogue == null) {
            return null;
        }
        if (slots(op)) {
            int min = Math.min(catalogue.slotMin(), catalogue.slotMax());
            int max = Math.max(catalogue.slotMin(), catalogue.slotMax());
            double start = Math.max(min, Math.min(max, 1));
            return new OwModel.Magnitude(min, max, 1, start, "slots");
        }
        AttributeRow row = row(catalogue, attributeAt(op, option));
        if (row == null || !attribute(op)) {
            return null;
        }
        Current now = row.current();
        if (toggle(op)) {
            double start = now != null && now.value() > 0 ? 0 : 1;
            return new OwModel.Magnitude(0, 1, 1, start, "attribute");
        }
        if (percent(op)) {
            double max = row.percent().max();
            // the steps go on from here: from -96.15 none of them would be a whole number
            double min = Math.min(max, Math.ceil(row.percent().min()));
            double start = Math.max(min, Math.min(max, op.magnitude() != null ? op.magnitude().initial() : 0));
            return new OwModel.Magnitude(min, max, 1, start, "percent");
        }
        if (now == null) {
            return null;
        }
        double min = now.absolute().min();
        double max = now.absolute().max();
        double step = op.magnitude() != null && op.magnitude().step() > 0 ? op.magnitude().step() : 0.1;
        if (max - min <= 10) {
            step = Math.min(step, 0.01);
        }
        double start = Math.max(min, Math.min(max, now.value()));
        return new OwModel.Magnitude(min, max, step, start, "attribute");
    }

    // ---------------------------------------------------------------------------------------------- groups
    /** An attribute's group: the game's category ("minecraft:generic") or its mod's namespace. */
    public static String group(ResourceLocation id) {
        if (!"minecraft".equals(id.getNamespace())) {
            return id.getNamespace();
        }
        int dot = id.getPath().indexOf('.');
        return "minecraft:" + (dot > 0 ? id.getPath().substring(0, dot) : "other");
    }

    /** The groups' order: the game's categories, then NeoForge, Apothic Attributes, Puffish Attributes, then the rest. */
    static int rank(String group) {
        if (group.startsWith("minecraft:")) {
            int i = VANILLA.indexOf(group.substring("minecraft:".length()));
            return i >= 0 ? i : VANILLA.size();
        }
        int i = MODS.indexOf(group);
        return i >= 0 ? 10 + i : 20;
    }

    /** One group of the list: its key ({@link #group}) and its entries in order. */
    public record Section<T>(String group, List<T> rows) {}

    /**
     * The entries in their groups: groups by {@link #rank}, the rest by their mod's name; entries by name, then id.
     */
    public static <T> List<Section<T>> sections(List<T> entries, Function<T, ResourceLocation> id,
            Function<T, String> name, Function<String, String> modName) {
        Map<String, List<T>> byGroup = new LinkedHashMap<>();
        for (T e : entries) {
            byGroup.computeIfAbsent(group(id.apply(e)), k -> new ArrayList<>()).add(e);
        }
        List<String> groups = new ArrayList<>(byGroup.keySet());
        groups.sort(Comparator.comparingInt(AttrUi::rank)
                .thenComparing(g -> g.startsWith("minecraft:") ? g : modName.apply(g).toLowerCase(Locale.ROOT))
                .thenComparing(g -> g));
        List<Section<T>> out = new ArrayList<>();
        for (String g : groups) {
            List<T> rows = new ArrayList<>(byGroup.get(g));
            rows.sort(Comparator.comparing((T e) -> name.apply(e).toLowerCase(Locale.ROOT))
                    .thenComparing(e -> id.apply(e).toString()));
            out.add(new Section<>(g, List.copyOf(rows)));
        }
        return out;
    }
}
