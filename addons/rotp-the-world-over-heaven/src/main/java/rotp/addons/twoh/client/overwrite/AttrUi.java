package rotp.addons.twoh.client.overwrite;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import javax.annotation.Nullable;
import net.minecraft.resources.ResourceLocation;
import rotp.addons.twoh.client.overwrite.OwModel.OpDef;
import rotp.addons.twoh.net.AttributeEditorPayloads.AttributeRow;
import rotp.addons.twoh.net.AttributeEditorPayloads.Current;
import rotp.addons.twoh.client.overwrite.AttrCatalogue.View;

/**
 * The page's rules for the attribute editor (round 36 HANDOFF-CLIENT), without the game: which operations it serves,
 * which of them takes an attribute, the groups of the attribute list and their order, and the amount each choice
 * offers from the server's bounds for the target.
 */
public final class AttrUi {
    public static final String SET = "attr_set", PERCENT = "attr_percent", TOGGLE = "attr_toggle",
            SLOTS = "curios_slots", GROWTH = "growth";
    private static final String OURS = "rotp_twoh";
    public static final ResourceLocation DEFAULT_LIMIT = ResourceLocation.fromNamespaceAndPath(OURS,
            "attribute_registry_default");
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
        return ours(op, SET) || ours(op, PERCENT) || ours(op, TOGGLE);
    }

    public static boolean toggle(OpDef op) {
        return ours(op, TOGGLE);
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
     * The operation that writes the attribute: the current one when it lists it, else the toggle for an on/off
     * attribute, else the value way (the percent way when that is the current one and lists it).
     */
    @Nullable
    public static OpDef opFor(List<OpDef> ops, OpDef current, ResourceLocation attribute) {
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
        for (String path : new String[] {SET, PERCENT, TOGGLE}) {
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
        if (catalogue != null) {
            for (var s : catalogue.slots()) {
                if (s.id().equals(slot)) {
                    return s.count();
                }
            }
        }
        return -1;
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
            double min = row.percent().min();
            double max = row.percent().max();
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

    // ---------------------------------------------------------------------------------------------- limits
    /**
     * Where the Saint's Corpse's limit for an attribute is filed: a game attribute under its own operation
     * (rotp_twoh:attr/&lt;key&gt;, as the server's canonical keys), any other under attribute_id/&lt;ns&gt;/&lt;path&gt;
     * or attribute_namespace/&lt;ns&gt; when the data has one, else the shared registry default.
     */
    public static ResourceLocation limitId(ResourceLocation attribute, Set<ResourceLocation> filed) {
        String key = canonicalKey(attribute);
        if (key != null) {
            return ResourceLocation.fromNamespaceAndPath(OURS, "attr/" + key);
        }
        ResourceLocation exact = ResourceLocation.fromNamespaceAndPath(OURS,
                "attribute_id/" + attribute.getNamespace() + "/" + attribute.getPath());
        if (filed.contains(exact)) {
            return exact;
        }
        ResourceLocation namespace = ResourceLocation.fromNamespaceAndPath(OURS,
                "attribute_namespace/" + attribute.getNamespace());
        return filed.contains(namespace) ? namespace : DEFAULT_LIMIT;
    }

    /** The server's canonical key of a game attribute (CorpseAttributeLimits.canonicalKey), or null. */
    @Nullable
    static String canonicalKey(ResourceLocation attribute) {
        if (!"minecraft".equals(attribute.getNamespace())) {
            return null;
        }
        String path = attribute.getPath();
        return switch (path) {
            case "generic.armor", "generic.armor_toughness" -> "armor";
            case "player.block_interaction_range", "player.entity_interaction_range" -> "interaction_range";
            case "generic.attack_damage", "generic.attack_knockback", "generic.attack_speed", "generic.burning_time",
                    "generic.explosion_knockback_resistance", "generic.fall_damage_multiplier", "generic.flying_speed",
                    "generic.follow_range", "generic.gravity", "generic.jump_strength", "generic.knockback_resistance",
                    "generic.luck", "generic.max_absorption", "generic.max_health", "generic.movement_efficiency",
                    "generic.movement_speed", "generic.oxygen_bonus", "generic.safe_fall_distance", "generic.scale",
                    "generic.step_height", "generic.water_movement_efficiency", "player.block_break_speed",
                    "player.mining_efficiency", "player.sneaking_speed", "player.submerged_mining_speed",
                    "player.sweeping_damage_ratio", "zombie.spawn_reinforcements" -> path.substring(path.indexOf('.') + 1);
            default -> null;
        };
    }
}
