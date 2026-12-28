package rotp.addons.twoh.client.overwrite;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Predicate;

import javax.annotation.Nullable;

import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.client.hud.CorpsePart;
import rotp.addons.twoh.client.overwrite.CorpseCaps.Entry;
import rotp.addons.twoh.client.overwrite.CorpseCaps.Need;
import rotp.addons.twoh.overwrite.blockstate.BlockFact;
import rotp.addons.twoh.overwrite.limits.TwohCorpseLimits.Gate;
import rotp.addons.twoh.overwrite.limits.TwohCorpseLimits.Limits;
import rotp.addons.twoh.overwrite.limits.TwohCorpseLimits.Requirement;
import rotp.addons.twoh.overwrite.limits.TwohCorpseLimits.Tier;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

/**
 * rotp_twoh:corpse_limits as the page reads it: the holder's limits now, by operation (the full ones without rotp-d4c or with
 * corpseUnlocks off), what of the Saint's Corpse would allow what they do not, and for {@link CorpseCaps} which parts raise an
 * operation's limit and which thresholds he does not meet.
 */
public final class CorpseLimitText {
    /** The ends of a range: a limit of whatever operation has them. */
    private static final Set<String> RANGES = Set.of("min", "max", "min_health_fraction", "max_health_fraction",
            "min_gravity", "max_gravity", "min_percent", "max_percent");
    /**
     * By operation path, what limits it besides a range: a part raises the operation when it changes one of these. A price, and
     * what only goes along with a limit, is not among them.
     */
    private static final Map<String, Set<String>> LIMITS = new HashMap<>();
    /** The ones of them that the parts switch on. */
    private static final Map<String, Set<String>> SWITCHES = new HashMap<>();
    /** Where an operation another mod provides finds them when it has none of its own: what their limit files share. */
    private static final String EXTERNAL = "external";

    static {
        // life and status (heart)
        switches("restore_full", "touched_targets");
        for (String path : List.of("cleanse", "purge")) {
            limits(path, "max_effects", "all_effects");
        }
        for (String path : List.of("effect_beneficial", "effect_hostile")) {
            limits(path, "max_effects");
        }
        switches("undying", "touched_targets");
        limits("undying", "recovery_fraction");
        limits("infuse", "dissolve_seconds");
        switches("revive", "general_targets");
        // will and behaviour (head)
        switches("will_ally", "humanoid_and_stand_targets");
        limits("will_ally", "max_allies");
        limits("will_pacify", "player_duration_seconds");
        limits("will_enrage", "radius");
        limits("will_stop", "radius");
        switches("will_forbid", "all_actions");
        limits("will_forbid", "player_duration_seconds", "stand_duration_seconds");
        // position (legs)
        switches("pos_pull", "cross_dimension", "multiple_targets");
        switches("pos_swap", "marked_pair");
        switches("pos_banish", "cross_dimension", "multiple_targets", "midair");
        limits("pos_banish", "return_block_ticks");
        switches("pos_recall", "marked_target");
        limits("pos_recall", "slots", "same_dimension_range", "cross_dimension");
        limits("pos_rewind", "ticks", "restore_motion_and_facing");
        switches("pos_momentum", "throw");
        limits("pos_anchor", "radius", "deny_teleports");
        // blocks (ears)
        for (String path : List.of("block_harden", "block_fireproof", "block_no_fall", "block_stasis")) {
            limits(path, "cube_radius", "vein_blocks", "total");
        }
        for (BlockFact fact : BlockFact.values()) {
            limits(fact.operation(), "cube_radius", "vein_blocks");
        }
        limits("block_lock", "total");
        // projectiles and attacks (right arm)
        limits("proj_redirect", "area_radius");
        limits("proj_stasis", "max_concurrent");
        switches("negate_attacks", "all_attacks");
        // items (left arm)
        limits("item_aura", "max_effects", "max_level");
        limits("item_durability", "max_bonus_percent");
        limits("item_unbreakable", "max_durability");
        limits("item_never_consumed", "preserve_chance");
        limits("item_enchant", "compatible_only", "vanilla_max_only", "max_level", "server_max");
        // existence (spine); a form change has thresholds only, by what becomes what (FormVariants)
        limits("erase", "max_radius", "boss", "player");
        // negation (the left eye its reach, the right eye its durations)
        limits("recall_stand", "lock_seconds");
        limits("seal_ability", "max_abilities", "duration_seconds");
        limits("world_effect_cancel", "max_radius", "whole_dimension");
        limits("seal_all", "max_ticks", "permanent");
        // the world rules (ears, all ten)
        switches("world_rule", "written");
        limits("world_rule", "max_radius", "max_active", "sanctuary", "keep_inventory", "dimension", "lock_weather",
                "lock_time", "lock_gravity");
        limits(EXTERNAL, "duration_ticks", "radius", "max_targets");
    }

    private static Map<ResourceLocation, Limits> received = Map.of();

    private CorpseLimitText() {}

    private static void limits(String path, String... values) {
        LIMITS.computeIfAbsent(path, key -> new HashSet<>()).addAll(List.of(values));
    }

    private static void switches(String path, String... values) {
        SWITCHES.put(path, Set.of(values));
        limits(path, values);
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

    /** The payload's operations; the page's limits follow at once. */
    public static void accept(Map<ResourceLocation, Limits> operations) {
        received = Map.copyOf(operations);
        Map<ResourceLocation, Entry> entries = new HashMap<>();
        received.forEach((id, limits) -> {
            Entry e = entry(id, limits);
            if (e != Entry.NONE) {
                entries.put(id, e);
            }
        });
        CorpseCaps.accept(entries);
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

    /** What switches on everything of an operation that the parts can; null when nothing of it is switched off. */
    @Nullable
    static Need whole(ResourceLocation op) {
        Set<String> switches = SWITCHES.getOrDefault(filedAs(op), Set.of());
        return unlock(op, values -> switches.stream().allMatch(key -> values.getOrDefault(key, 1.0) != 0)).need();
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

    private static Entry entry(ResourceLocation id, Limits limits) {
        List<Need> raises = raises(filedAs(id), limits);
        Gate whole = limits.gates().get("");
        Need gate = whole != null && !whole.available() ? need(whole.requirement()) : null;
        Map<String, Need> variants = new HashMap<>();
        limits.gates().forEach((variant, g) -> {
            if (!variant.isEmpty() && !g.available()) {
                variants.put(variant, need(g.requirement()));
            }
        });
        if (raises.isEmpty() && gate == null && variants.isEmpty()) {
            return Entry.NONE;
        }
        return new Entry(raises, gate, variants);
    }

    /** The path an operation's limits are listed under here: its own, or the shared one of a provider's operation. */
    private static String filedAs(ResourceLocation id) {
        String path = id.getPath();
        return LIMITS.containsKey(path) || TheWorldOverHeavenAddon.MOD_ID.equals(id.getNamespace()) ? path : EXTERNAL;
    }

    /** What of the corpse changes a limit of the operation as it is now, in the row's order: parts, tiers, all ten. */
    private static List<Need> raises(String path, Limits limits) {
        Set<String> own = LIMITS.getOrDefault(path, Set.of());
        Predicate<Map<String, Double>> raising = step -> step.entrySet().stream().anyMatch(e ->
                (own.contains(e.getKey()) || RANGES.contains(e.getKey()))
                        && !Objects.equals(limits.values().get(e.getKey()), e.getValue()));
        List<Need> out = new ArrayList<>();
        for (Map.Entry<ResourceLocation, Map<String, Double>> e : partSteps(limits)) {
            if (raising.test(e.getValue())) {
                out.add(Need.of(CorpsePart.maskOf(e.getKey()), 0, false));
            }
        }
        for (Tier tier : limits.tiers()) {
            if (raising.test(tier.values())) {
                out.add(need(tier.requirement()));
            }
        }
        if (raising.test(limits.peak())) {
            out.add(Need.ALL);
        }
        return out;
    }

    /** The lane's requirement in the page's terms. */
    public static Need need(Requirement r) {
        return Need.of(CorpsePart.maskOf(r.part()), r.minimumParts(), r.allNine());
    }
}
