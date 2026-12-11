package rotp.addons.twoh.client.overwrite;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Predicate;

import javax.annotation.Nullable;

import rotp.addons.twoh.client.hud.CorpsePart;
import rotp.addons.twoh.client.overwrite.CorpseCaps.Cap;
import rotp.addons.twoh.client.overwrite.CorpseCaps.Entry;
import rotp.addons.twoh.client.overwrite.CorpseCaps.Limit;
import rotp.addons.twoh.client.overwrite.CorpseCaps.Need;
import rotp.addons.twoh.client.overwrite.CorpseCaps.Step;
import rotp.addons.twoh.client.overwrite.OwModel.Magnitude;
import rotp.addons.twoh.client.overwrite.OwModel.OpDef;
import rotp.addons.twoh.client.overwrite.page.MagnitudeText;
import rotp.addons.twoh.overwrite.limits.TwohCorpseLimits.Gate;
import rotp.addons.twoh.overwrite.limits.TwohCorpseLimits.Limits;
import rotp.addons.twoh.overwrite.limits.TwohCorpseLimits.Requirement;
import rotp.addons.twoh.overwrite.limits.TwohCorpseLimits.Tier;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

/**
 * rotp_twoh:corpse_limits (ADDENDUM-53, the corpse-limits lane's draft) as the page reads it: one limit in words per
 * operation, joined from a phrase per value the server sends ("same dimension, one at a time"); each part, each tier of
 * parts and all ten become a step that names only what it changes. The server's values are the holder's limits now
 * (the full ones without rotp-d4c or with corpseUnlocks off), so a step that changes nothing is left out and a
 * threshold the server says he meets is no lock; a variant's threshold he does not meet is kept by its name. A value this
 * client has no words for is not shown. An operation whose values fall into parts that read apart (a form change:
 * creating an item, and changing a form) has one limit per part, each with its own label.
 */
public final class CorpseLimitText {
    /** How a value reads. */
    enum Kind {
        COUNT, BLOCKS, SECONDS, TICKS, SHARE, PERCENT, LEVEL, SIDE, CUBE_RADIUS, FLAG, HIDDEN
    }

    /** 0 has words of its own; 0 is not shown; no limit has words; a flag that is off has words; 100% has words. */
    static final int ZERO = 1, ZERO_HIDDEN = 2, UNLIMITED = 4, OFF = 8, FULL = 16;

    /** A form change's two limits: creating an owned item from empty space, and changing what is there. */
    public static final String CREATION = "gui.rotp_twoh.cap.section.creation";
    public static final String CHANGE = "gui.rotp_twoh.cap.section.change";

    /**
     * One value of an operation: its key in the server's map, how it reads, which special words it has, and the label of
     * the limit it belongs to ("" for the operation's one limit).
     */
    record Spec(String key, Kind kind, int special, String section) {
        boolean has(int flag) {
            return (special & flag) != 0;
        }

        Spec in(String label) {
            return new Spec(key, kind, special, label);
        }
    }

    /**
     * Whether a value the page needs is allowed: now, or with the first part, tier or all ten that allows it ({@code
     * need}); neither is {@link #NEVER}.
     */
    public record Unlock(boolean allowed, @Nullable Need need) {
        public static final Unlock NOW = new Unlock(true, null);
        public static final Unlock NEVER = new Unlock(false, null);

        /** What to say: what it takes, or that no part lifts it. */
        public Component reason() {
            return need != null ? need.needs() : Component.translatable("gui.rotp_twoh.cap.beyond");
        }
    }

    /**
     * Two values read as one range ("-25% to +50%"), in the operation's unit unless the pair names its own; a pair with
     * a word of its own ("gravity %s") is named after the other values, an operation's own amount before them.
     */
    record Pair(String min, String max, @Nullable String unit, double scale, @Nullable String word) {}

    static final List<Pair> PAIRS = List.of(new Pair("min", "max", null, 1, null),
            new Pair("min_health_fraction", "max_health_fraction", "share", 100, null),
            new Pair("min_gravity", "max_gravity", "factor", 1, "gravity"),
            new Pair("min_percent", "max_percent", "percent", 1, null));

    /** The values with words, by operation path, in the order a limit names them. */
    static final Map<String, List<Spec>> SPECS = new LinkedHashMap<>();

    static {
        // life and status (heart)
        add("restore_full", spec("touched_targets", Kind.FLAG, OFF));
        for (String path : new String[] {"cleanse", "purge"}) {
            add(path, spec("max_effects", Kind.COUNT, 0), spec("all_effects", Kind.FLAG, 0));
        }
        for (String path : new String[] {"effect_beneficial", "effect_hostile"}) {
            add(path, spec("max_effects", Kind.COUNT, 0), spec("data_level_cap", Kind.HIDDEN, 0));
        }
        add("undying", spec("touched_targets", Kind.FLAG, OFF), spec("recovery_fraction", Kind.SHARE, 0));
        add("infuse", spec("dissolve_seconds", Kind.SECONDS, 0));
        add("revive", spec("general_targets", Kind.FLAG, OFF));
        // will and behaviour (head)
        add("will_ally", spec("humanoid_and_stand_targets", Kind.FLAG, OFF), spec("max_allies", Kind.COUNT, 0));
        add("will_pacify", spec("player_duration_seconds", Kind.SECONDS, ZERO));
        add("will_enrage", spec("radius", Kind.BLOCKS, ZERO));
        add("will_stop", spec("radius", Kind.BLOCKS, ZERO));
        // the stand option follows the right eye (the coordinator, 2026-11-27; the eyes split, 2026-12-03); the others
        // follow the head
        add("will_forbid", spec("all_actions", Kind.FLAG, OFF), spec("player_duration_seconds", Kind.SECONDS, ZERO),
                spec("stand_duration_seconds", Kind.SECONDS, ZERO));
        // position (legs)
        add("pos_pull", spec("cross_dimension", Kind.FLAG, OFF), spec("multiple_targets", Kind.FLAG, OFF));
        add("pos_swap", spec("marked_pair", Kind.FLAG, OFF));
        add("pos_banish", spec("cross_dimension", Kind.FLAG, OFF), spec("multiple_targets", Kind.FLAG, OFF),
                spec("midair", Kind.FLAG, OFF), spec("return_block_ticks", Kind.TICKS, ZERO_HIDDEN));
        add("pos_recall", spec("slots", Kind.COUNT, 0), spec("same_dimension_range", Kind.BLOCKS, 0),
                spec("cross_dimension", Kind.FLAG, 0), spec("marked_target", Kind.FLAG, OFF));
        add("pos_rewind", spec("ticks", Kind.TICKS, 0), spec("restore_motion_and_facing", Kind.FLAG, 0));
        add("pos_momentum", spec("throw", Kind.FLAG, OFF), spec("throw_speed", Kind.HIDDEN, 0),
                spec("throw_base_cost", Kind.HIDDEN, 0));
        add("pos_anchor", spec("radius", Kind.BLOCKS, 0), spec("deny_teleports", Kind.FLAG, 0));
        // blocks (ears)
        for (String path : new String[] {"block_harden", "block_fireproof", "block_no_fall", "block_stasis"}) {
            add(path, spec("cube_radius", Kind.CUBE_RADIUS, 0), spec("vein", Kind.HIDDEN, 0),
                    spec("vein_blocks", Kind.COUNT, ZERO_HIDDEN), spec("total", Kind.COUNT, 0));
        }
        add("block_lock", spec("total", Kind.COUNT, 0));
        // projectiles and attacks (right arm)
        add("proj_redirect", spec("area_radius", Kind.BLOCKS, ZERO));
        add("proj_stasis", spec("max_concurrent", Kind.COUNT, 0));
        add("negate_attacks", spec("all_attacks", Kind.FLAG, OFF));
        // items (left arm)
        add("item_aura", spec("max_effects", Kind.COUNT, 0), spec("max_level", Kind.LEVEL, 0));
        add("item_durability", spec("max_bonus_percent", Kind.PERCENT, 0), spec("infinite", Kind.FLAG, 0));
        add("item_unbreakable", spec("max_durability", Kind.COUNT, UNLIMITED));
        add("item_never_consumed", spec("preserve_chance", Kind.SHARE, FULL));
        add("item_enchant", spec("compatible_only", Kind.FLAG, OFF), spec("vanilla_max_only", Kind.FLAG, 0),
                spec("max_level", Kind.LEVEL, ZERO_HIDDEN), spec("server_max", Kind.FLAG, 0));
        // existence (spine)
        add("erase", spec("max_radius", Kind.BLOCKS, ZERO), spec("max_targets", Kind.HIDDEN, 0),
                spec("boss", Kind.FLAG, 0), spec("player", Kind.FLAG, 0));
        // a form change (the coordinator, 2026-11-27): an owned item from empty space by the left arm's tiers; any
        // other change three parts with the spine; from nothing, living to non-living and back, a player, all ten
        add("form", spec("max_count", Kind.COUNT, 0).in(CREATION), spec("max_scarcity", Kind.COUNT, UNLIMITED).in(CREATION),
                spec("common_only", Kind.FLAG, OFF).in(CREATION), spec("previously_owned", Kind.HIDDEN, 0).in(CREATION),
                spec("max_side", Kind.SIDE, ZERO_HIDDEN).in(CHANGE), spec("create_from_nothing", Kind.FLAG, 0).in(CHANGE),
                spec("entity_non_entity", Kind.FLAG, 0).in(CHANGE), spec("transform_player", Kind.FLAG, 0).in(CHANGE));
        // negation (the left eye its reach, the right eye its durations)
        add("recall_stand", spec("lock_seconds", Kind.SECONDS, 0));
        add("seal_ability", spec("max_abilities", Kind.COUNT, 0), spec("duration_seconds", Kind.SECONDS, ZERO));
        add("world_effect_cancel", spec("max_radius", Kind.BLOCKS, 0), spec("whole_dimension", Kind.FLAG, 0));
        add("seal_all", spec("max_ticks", Kind.TICKS, ZERO), spec("permanent", Kind.FLAG, 0));
        // the world rules (ears, all ten): one limit for the World tab, under the lane's id rotp_twoh:world_rule
        add("world_rule", spec("max_radius", Kind.BLOCKS, 0), spec("max_active", Kind.COUNT, UNLIMITED),
                spec("maintained", Kind.HIDDEN, 0), spec("written", Kind.FLAG, OFF), spec("sanctuary", Kind.FLAG, 0),
                spec("keep_inventory", Kind.FLAG, 0), spec("dimension", Kind.FLAG, 0),
                spec("lock_weather", Kind.FLAG, 0), spec("lock_time", Kind.FLAG, 0), spec("lock_gravity", Kind.FLAG, 0));
    }

    private static Map<ResourceLocation, Limits> received = Map.of();

    private CorpseLimitText() {}

    private static Spec spec(String key, Kind kind, int special) {
        return new Spec(key, kind, special, "");
    }

    private static void add(String path, Spec... specs) {
        SPECS.put(path, List.of(specs));
    }

    /** The payload's operations; the page's limits follow at once. */
    public static void accept(Map<ResourceLocation, Limits> operations) {
        received = Map.copyOf(operations);
        rebuild();
    }

    /** Again after the definitions change: a range reads in its operation's unit. */
    public static void rebuild() {
        Map<ResourceLocation, String> units = new HashMap<>();
        for (OpDef op : OwState.defs().ops()) {
            units.put(op.id(), op.magnitude() != null ? op.magnitude().unit() : "");
        }
        CorpseCaps.accept(entries(received, id -> units.getOrDefault(id, "")));
    }

    public static void reset() {
        received = Map.of();
        CorpseCaps.reset();
    }

    /** The holder's data of an operation as the server sent it, or null. */
    @Nullable
    public static Limits limits(ResourceLocation op) {
        return received.get(op);
    }

    /** Every name the server filed limits under (operations, and the registry attributes' own entries). */
    public static Set<ResourceLocation> filed() {
        return received.keySet();
    }

    /** The holder's values of an operation now; empty when the corpse limits it in nothing. */
    public static Map<String, Double> values(ResourceLocation op) {
        Limits limits = received.get(op);
        return limits != null ? limits.values() : Map.of();
    }

    public static Unlock unlock(ResourceLocation op, Predicate<Map<String, Double>> ok) {
        return unlock(received.get(op), ok);
    }

    /**
     * Whether the values allow something now, or else the first step that would: each part in rotp-d4c's order, each
     * tier, all ten, each laid over the values now.
     */
    public static Unlock unlock(@Nullable Limits limits, Predicate<Map<String, Double>> ok) {
        if (limits == null || ok.test(limits.values())) {
            return Unlock.NOW;
        }
        Map<String, Double> now = limits.values();
        for (Map.Entry<ResourceLocation, Map<String, Double>> e : partSteps(limits)) {
            if (ok.test(over(now, e.getValue()))) {
                return new Unlock(false, Need.of(CorpsePart.maskOf(e.getKey()), 0, false));
            }
        }
        for (Tier tier : limits.tiers()) {
            if (ok.test(over(now, tier.values()))) {
                return new Unlock(false, need(tier.requirement()));
            }
        }
        if (!limits.peak().isEmpty() && ok.test(over(now, limits.peak()))) {
            return new Unlock(false, Need.ALL);
        }
        return Unlock.NEVER;
    }

    /**
     * The single-part upgrades in the row's order (ears, left eye, right eye, head...), an old data pack's both-eyes
     * step right after the eyes; ids that are no part are left out.
     */
    static List<Map.Entry<ResourceLocation, Map<String, Double>>> partSteps(Limits limits) {
        List<Map.Entry<ResourceLocation, Map<String, Double>>> out = new ArrayList<>();
        for (Map.Entry<ResourceLocation, Map<String, Double>> e : limits.upgrades().entrySet()) {
            if (CorpsePart.order(e.getKey()) >= 0) {
                out.add(e);
            }
        }
        out.sort(java.util.Comparator.comparingInt(e -> CorpsePart.order(e.getKey())));
        return out;
    }

    private static Map<String, Double> over(Map<String, Double> now, Map<String, Double> step) {
        Map<String, Double> out = new HashMap<>(now);
        out.putAll(step);
        return out;
    }

    /** Every operation that has a limit in words or a threshold he does not meet. */
    public static Map<ResourceLocation, Entry> entries(Map<ResourceLocation, Limits> operations,
            Function<ResourceLocation, String> unitOf) {
        Map<ResourceLocation, Entry> out = new HashMap<>();
        operations.forEach((id, limits) -> {
            Entry e = entry(id, limits, Objects.requireNonNullElse(unitOf.apply(id), ""));
            if (e != Entry.NONE) {
                out.put(id, e);
            }
        });
        return out;
    }

    static Entry entry(ResourceLocation id, Limits limits, String unit) {
        String path = id.getPath();
        List<Cap> caps = new ArrayList<>();
        for (String section : sections(path)) {
            Cap cap = cap(path, unit, limits, section);
            if (cap != null) {
                caps.add(cap);
            }
        }
        Gate whole = limits.gates().get("");
        Need gate = whole != null && !whole.available() ? need(whole.requirement()) : null;
        Map<String, Need> variants = new HashMap<>();
        limits.gates().forEach((variant, g) -> {
            if (!variant.isEmpty() && !g.available()) {
                variants.put(variant, need(g.requirement()));
            }
        });
        if (caps.isEmpty() && gate == null && variants.isEmpty()) {
            return Entry.NONE;
        }
        return new Entry(caps, gate, variants);
    }

    /** The labels of an operation's limits, the unlabelled one first. */
    static List<String> sections(String path) {
        Set<String> out = new LinkedHashSet<>();
        out.add("");
        for (Spec s : SPECS.getOrDefault(path, List.of())) {
            out.add(s.section());
        }
        return List.copyOf(out);
    }

    /** One limit: the words now, and a step for each part, tier and all ten that changes something it names. */
    @Nullable
    private static Cap cap(String path, String unit, Limits limits, String section) {
        Map<String, Double> now = limits.values();
        List<Step> steps = new ArrayList<>();
        for (Map.Entry<ResourceLocation, Map<String, Double>> e : partSteps(limits)) {
            step(steps, path, unit, now, Need.of(CorpsePart.maskOf(e.getKey()), 0, false), e.getValue(), section);
        }
        for (Tier tier : limits.tiers()) {
            step(steps, path, unit, now, need(tier.requirement()), tier.values(), section);
        }
        if (!limits.peak().isEmpty()) {
            step(steps, path, unit, now, Need.ALL, limits.peak(), section);
        }
        Component text = phrase(path, unit, now, null, section);
        if (text == null && steps.isEmpty()) {
            return null;
        }
        Limit base = Limit.text(text != null ? text : Component.translatable("gui.rotp_twoh.cap.none"));
        return new Cap("text", base, steps, section.isEmpty() ? null : section, true);
    }

    /** The lane's requirement in the page's terms. */
    public static Need need(Requirement r) {
        return Need.of(CorpsePart.maskOf(r.part()), r.minimumParts(), r.allNine());
    }

    private static void step(List<Step> steps, String path, String unit, Map<String, Double> now, Need need,
            Map<String, Double> values, String section) {
        Map<String, Double> merged = new HashMap<>(now);
        Set<String> changed = new HashSet<>();
        values.forEach((k, v) -> {
            if (!Objects.equals(now.get(k), v)) {
                changed.add(k);
            }
            merged.put(k, v);
        });
        Component text = changed.isEmpty() ? null : phrase(path, unit, merged, changed, section);
        if (text != null) {
            steps.add(new Step(need, Limit.text(text)));
        }
    }

    /**
     * The words for {@code values} of one labelled limit ({@code section}), or for those of them in {@code only}; null
     * when none of them has words. The pairs belong to the unlabelled one.
     */
    @Nullable
    static Component phrase(String path, String unit, Map<String, Double> values, @Nullable Set<String> only,
            String section) {
        List<Component> parts = new ArrayList<>();
        List<Component> named = new ArrayList<>();
        for (Pair p : section.isEmpty() ? PAIRS : List.<Pair>of()) {
            Double min = values.get(p.min());
            Double max = values.get(p.max());
            if (min == null && max == null || only != null && !only.contains(p.min()) && !only.contains(p.max())) {
                continue;
            }
            String u = p.unit() != null ? p.unit() : unit;
            Component range = min == null ? CorpseCaps.number(u, max * p.scale())
                    : max == null ? Component.translatable("gui.rotp_twoh.cap.at_least", CorpseCaps.number(u,
                            min * p.scale()))
                    : CorpseCaps.range(u, min * p.scale(), max * p.scale());
            if (p.word() != null) {
                named.add(Component.translatable(key(path, p.word()), range));
            }
            else {
                parts.add(range);
            }
        }
        for (Spec s : SPECS.getOrDefault(path, List.of())) {
            Double v = values.get(s.key());
            if (v == null || !s.section().equals(section) || only != null && !only.contains(s.key())) {
                continue;
            }
            Component c = text(path, s, v);
            if (c != null) {
                parts.add(c);
            }
        }
        parts.addAll(named);
        if (parts.isEmpty()) {
            return null;
        }
        Component out = parts.get(0);
        for (int i = 1; i < parts.size(); i++) {
            out = Component.translatable("gui.rotp_twoh.cap.and", out, parts.get(i));
        }
        return out;
    }

    /** One value's words: overwrite.rotp_twoh.limit.&lt;path&gt;.&lt;key&gt;, or its .zero, .unlimited, .full, .off. */
    @Nullable
    static Component text(String path, Spec s, double v) {
        String key = key(path, s.key());
        return switch (s.kind()) {
            case HIDDEN -> null;
            case FLAG -> v != 0 ? Component.translatable(key) : s.has(OFF) ? Component.translatable(key + ".off") : null;
            default -> {
                if (v == 0 && s.has(ZERO_HIDDEN)) {
                    yield null;
                }
                if (v == 0 && s.has(ZERO)) {
                    yield Component.translatable(key + ".zero");
                }
                if (CorpseCaps.unlimited(v) && s.has(UNLIMITED)) {
                    yield Component.translatable(key + ".unlimited");
                }
                if (v >= 1 && s.has(FULL)) {
                    yield Component.translatable(key + ".full");
                }
                yield Component.translatable(key, value(s.kind(), v));
            }
        };
    }

    static String key(String path, String value) {
        return "overwrite.rotp_twoh.limit." + path + "." + value;
    }

    /** Every key {@link #text} can build, for the language checks. */
    public static List<String> keys() {
        List<String> out = new ArrayList<>();
        SPECS.forEach((path, specs) -> {
            for (Spec s : specs) {
                if (s.kind() == Kind.HIDDEN) {
                    continue;
                }
                String key = key(path, s.key());
                out.add(key);
                if (s.has(ZERO)) {
                    out.add(key + ".zero");
                }
                if (s.has(UNLIMITED)) {
                    out.add(key + ".unlimited");
                }
                if (s.has(FULL)) {
                    out.add(key + ".full");
                }
                if (s.has(OFF)) {
                    out.add(key + ".off");
                }
            }
        });
        return out;
    }

    static Component value(Kind kind, double v) {
        return switch (kind) {
            case TICKS -> Component.literal(whole(v / 20));
            case SHARE -> Component.literal(whole(v * 100) + "%");
            case PERCENT -> Component.literal((v > 0 ? "+" : "") + whole(v) + "%");
            case LEVEL -> Component.literal(MagnitudeText.format(new Magnitude(0, 0, 0, 0, "level"), v));
            case SIDE -> Component.translatable("gui.rotp_twoh.cap.unit.size", whole(v));
            case CUBE_RADIUS -> Component.translatable("gui.rotp_twoh.cap.unit.size", whole(2 * v + 1));
            default -> Component.literal(whole(v));
        };
    }

    private static String whole(double v) {
        return MagnitudeText.format(new Magnitude(0, 0, 0, 0, "count"), v);
    }
}
