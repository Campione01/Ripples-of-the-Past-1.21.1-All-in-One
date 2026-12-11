package rotp.addons.twoh.client.overwrite;

import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import javax.annotation.Nullable;

import rotp.addons.twoh.client.hud.CorpsePart;
import rotp.addons.twoh.client.overwrite.OwCodes.StateCode;
import rotp.addons.twoh.client.overwrite.OwModel.Magnitude;
import rotp.addons.twoh.client.overwrite.page.MagnitudeText;

import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;

/**
 * What the Saint's Corpse does to an operation (ADDENDUM-50 as the owner corrected it, 2026-11-26; PROPOSAL-50 v2):
 * every operation has a limited version that parts relax, so the page shows the limit now and what relaxes it to what
 * ("16 blocks (Legs: 48 blocks)"). A limit is a number, a range ("-25% to +50%") or a text the server names ("your own
 * followers" to "anyone you touched"), and a step can ask for one part, a number of parts with some among them, or all
 * ten. A few operations need such a threshold before they can be used at all, as a whole or in one of their variants
 * (a form change: three parts with the spine for most changes, all ten for one from nothing; creating an owned item
 * from empty space needs none), and are shown locked until it is met. The server sends the data in its order, weakest step first; the
 * client only picks which apply to the parts he has. Entries are kept by operation id ({@link CorpseLimitText} builds
 * them from rotp_twoh:corpse_limits), so a reload of the definitions does not move them.
 */
public final class CorpseCaps {
    /** What a step or a lock takes: at least {@code minParts} parts, every part of {@code requiredMask} among them. */
    public record Need(int minParts, int requiredMask) {
        public static final Need ALL = new Need(CorpsePart.values().length, 0);

        public static Need part(CorpsePart part) {
            return new Need(0, part.bit());
        }

        public boolean met(int mask) {
            int held = mask & CorpsePart.ALL;
            return Integer.bitCount(held) >= minParts && (held & requiredMask) == requiredMask;
        }

        private int count() {
            return Math.max(minParts, Integer.bitCount(requiredMask & CorpsePart.ALL));
        }

        /** Short, before a step's limit: "Legs", "Left Eye", "All ten", "3 incl. Spine", "4 parts". */
        public Component who() {
            List<CorpsePart> required = CorpsePart.shown(requiredMask);
            if (count() >= CorpsePart.values().length) {
                return Component.translatable("gui.rotp_twoh.cap.all_nine");
            }
            if (required.isEmpty()) {
                return Component.translatable("gui.rotp_twoh.cap.who.count", count());
            }
            if (count() <= required.size()) {
                return CorpsePart.list(required);
            }
            return Component.translatable("gui.rotp_twoh.cap.who.count_with", count(), CorpsePart.list(required));
        }

        /** The corpse-limits lane's requirement: a part (null for none), at least so many parts, or all ten. */
        public static Need of(@Nullable CorpsePart part, int minimumParts, boolean allTen) {
            return of(part != null ? part.bit() : 0, minimumParts, allTen);
        }

        /** As above with the parts as a mask: an old data pack's eyes condition names both eyes. */
        public static Need of(int partMask, int minimumParts, boolean allTen) {
            return allTen ? ALL : new Need(minimumParts, partMask & CorpsePart.ALL);
        }

        /**
         * Long, on a lock: "Needs at least 3 parts of the Saint's Corpse, the Spine among them", "Needs the Saint's
         * Corpse's Right Eye", or shorter; an eye is always named by its side.
         */
        public Component needs() {
            List<CorpsePart> required = CorpsePart.shown(requiredMask);
            if (count() >= CorpsePart.values().length) {
                return Component.translatable("message.rotp_twoh.corpse.needs_all");
            }
            if (required.isEmpty()) {
                return Component.translatable("message.rotp_twoh.corpse.needs_count", count());
            }
            if (count() <= required.size()) {
                return Component.translatable("message.rotp_twoh.corpse.needs_parts", CorpsePart.list(required));
            }
            return Component.translatable("message.rotp_twoh.corpse.needs_count_with", count(),
                    CorpsePart.list(required));
        }
    }

    /**
     * A limit: up to {@code max} (min NaN), from {@code min} to {@code max}, or a text the server names. A max of
     * {@link Double#POSITIVE_INFINITY} is "no limit".
     */
    public record Limit(double min, double max, @Nullable Component text) {
        public static Limit upTo(double max) {
            return new Limit(Double.NaN, max, null);
        }

        public static Limit range(double min, double max) {
            return new Limit(min, max, null);
        }

        public static Limit text(Component text) {
            return new Limit(Double.NaN, Double.NaN, text);
        }
    }

    /** One relaxation: with {@code need} the limit becomes {@code limit}. */
    public record Step(Need need, Limit limit) {}

    /**
     * One limit of an operation: its unit (the magnitude units, plus "blocks", "points", "seconds", "count", "size"),
     * the limit with no part, the steps that relax it, weakest first, and an optional label key when it is not the
     * operation's own amount ("At once", "Targets"). With {@code baseIsNow} the base is the holder's limit now, as the
     * server resolved it for the parts he holds (the corpse-limits payload): it is always the current limit, and a step
     * whose need he meets is behind him, never ahead, even when a stronger source has already raised past it.
     */
    public record Cap(String unit, Limit base, List<Step> steps, @Nullable String labelKey, boolean baseIsNow) {
        public Cap {
            steps = List.copyOf(steps);
        }

        public Cap(String unit, Limit base, List<Step> steps, @Nullable String labelKey) {
            this(unit, base, steps, labelKey, false);
        }

        /** The strongest step he meets, or -1 for the base. */
        public int currentIndex(int mask) {
            if (baseIsNow) {
                return -1;
            }
            for (int i = steps.size() - 1; i >= 0; i--) {
                if (steps.get(i).need().met(mask)) {
                    return i;
                }
            }
            return -1;
        }

        public Limit current(int mask) {
            int i = currentIndex(mask);
            return i < 0 ? base : steps.get(i).limit();
        }

        /** The steps past the one he has, in the server's order. */
        public List<Step> ahead(int mask) {
            if (baseIsNow) {
                return steps.stream().filter(s -> !s.need().met(mask)).toList();
            }
            return steps.subList(currentIndex(mask) + 1, steps.size());
        }
    }

    /**
     * What the corpse does to one operation: its limits, the threshold it needs to be used at all, if any, and the
     * thresholds of its variants he does not meet yet, by the variant's name.
     */
    public record Entry(List<Cap> caps, @Nullable Need gate, Map<String, Need> variants) {
        public static final Entry NONE = new Entry(List.of(), null, Map.of());

        public Entry {
            caps = List.copyOf(caps);
            variants = Map.copyOf(variants);
        }

        public Entry(List<Cap> caps, @Nullable Need gate) {
            this(caps, gate, Map.of());
        }
    }

    /** The line shows every step ahead. */
    public static final int ALL_STEPS = -1;

    private static final Map<ResourceLocation, Entry> BY_OP = new HashMap<>();

    private CorpseCaps() {}

    /** The entries by operation id; an operation with none has no limit from the corpse. */
    public static void accept(Map<ResourceLocation, Entry> byOp) {
        BY_OP.clear();
        BY_OP.putAll(byOp);
    }

    public static Entry of(ResourceLocation op) {
        return BY_OP.getOrDefault(op, Entry.NONE);
    }

    /**
     * A refusal's reason: what it takes when the server names the parts ("Needs at least 3 parts..., the Spine among
     * them"; past a limit, "Past your limit: needs the Legs"), else the code's own words.
     */
    public static Component reason(@Nullable StateCode code, @Nullable Need need) {
        if (need != null) {
            return code == StateCode.CORPSE_LIMIT
                    ? Component.translatable("overwrite.rotp_twoh.state.corpse_limit.needs", need.needs())
                    : need.needs();
        }
        return code != null ? code.label() : Component.translatable("overwrite.rotp_twoh.state.ok");
    }

    /** Whether the operation is locked for these parts: it has a threshold he does not meet. */
    public static boolean locked(Entry e, int mask) {
        return e.gate() != null && !e.gate().met(mask);
    }

    /** What the operation, used in these variants, still takes: its own threshold first, then the variants' in order. */
    @Nullable
    public static Need lock(Entry e, int mask, Collection<String> variants) {
        if (locked(e, mask)) {
            return e.gate();
        }
        for (String v : variants) {
            Need n = e.variants().get(v);
            if (n != null && !n.met(mask)) {
                return n;
            }
        }
        return null;
    }

    /**
     * What raises the operation's own limit next (its first limit without a label), for a write held to that limit
     * ("Written at your limit: +50% (the Thorax would raise it)"); null when nothing is ahead.
     */
    @Nullable
    public static Need raise(Entry e, int mask) {
        for (Cap c : e.caps()) {
            if (c.labelKey() == null) {
                List<Step> ahead = c.ahead(mask);
                return ahead.isEmpty() ? null : ahead.get(0).need();
            }
        }
        return null;
    }

    /** Whether any limit of the operation still has a step ahead of him. */
    public static boolean relaxable(Entry e, int mask) {
        for (Cap c : e.caps()) {
            if (!c.ahead(mask).isEmpty()) {
                return true;
            }
        }
        return false;
    }

    // ---------------------------------------------------------------------------------------------- the line
    /** The limits data's "no limit" (an int's maximum), and infinity. */
    static boolean unlimited(double v) {
        return Double.isInfinite(v) || v >= Integer.MAX_VALUE;
    }

    /** A number in the cap's unit: "16 blocks", "level I", "+50%"; no limit at infinity. */
    static Component number(String unit, double v) {
        return number(unit, v, false);
    }

    /** As {@link #number(String, double)}; {@code signed} puts a plus before a positive number (a range across zero). */
    static Component number(String unit, double v, boolean signed) {
        if (unlimited(v)) {
            return Component.translatable("gui.rotp_twoh.cap.unlimited");
        }
        String n = MagnitudeText.format(new Magnitude(0, 0, 0, 0, unit), v);
        // a size factor is never signed: ×2 reads as itself across ×1
        if (signed && v > 0 && !n.startsWith("+") && !BodySize.UNIT.equals(unit)) {
            n = "+" + n;
        }
        return Component.translatableWithFallback("gui.rotp_twoh.cap.unit." + unit, n, n);
    }

    /** A limit in the cap's unit: its text, its number, or its range. */
    public static Component value(Cap cap, Limit limit) {
        if (limit.text() != null) {
            return limit.text();
        }
        if (Double.isNaN(limit.min())) {
            return number(cap.unit(), limit.max());
        }
        return range(cap.unit(), limit.min(), limit.max());
    }

    /** "-25% to +50%", "-5 levels to +5 levels": the high end signed when the range runs across zero. */
    static Component range(String unit, double min, double max) {
        boolean across = min < 0 && max > 0;
        return Component.translatable("gui.rotp_twoh.cap.range", number(unit, min), number(unit, max, across));
    }

    /**
     * The limit now and what relaxes it: "16 blocks (Legs: 48 blocks; All ten: no limit)", at most {@code maxAhead}
     * steps ahead ({@link #ALL_STEPS} for all; the page's row shows the next one, its detail and the wheel all of them),
     * just the limit when nothing is ahead; its label in front when it has one.
     */
    public static Component line(Cap cap, int mask, int maxAhead) {
        MutableComponent now = value(cap, cap.current(mask)).copy();
        if (cap.labelKey() != null) {
            now = Component.translatable("gui.rotp_twoh.cap.labelled", Component.translatable(cap.labelKey()), now);
        }
        List<Step> ahead = cap.ahead(mask);
        if (maxAhead >= 0 && ahead.size() > maxAhead) {
            ahead = ahead.subList(0, maxAhead);
        }
        if (ahead.isEmpty()) {
            return now;
        }
        Component raises = null;
        for (Step s : ahead) {
            Component one = Component.translatable("gui.rotp_twoh.cap.raise", s.need().who(), value(cap, s.limit()));
            raises = raises == null ? one : Component.translatable("gui.rotp_twoh.cap.raise_join", raises, one);
        }
        return Component.translatable("gui.rotp_twoh.cap.line", now, raises);
    }

    public static void reset() {
        BY_OP.clear();
    }
}
