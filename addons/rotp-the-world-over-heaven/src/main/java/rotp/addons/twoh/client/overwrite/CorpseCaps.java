package rotp.addons.twoh.client.overwrite;

import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import javax.annotation.Nullable;

import rotp.addons.twoh.client.hud.CorpsePart;
import rotp.addons.twoh.client.overwrite.OwCodes.StateCode;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

/**
 * What the Saint's Corpse does to an operation: the parts that raise its limit, and the threshold it needs to be used at all, as
 * a whole or in one of its variants (a form change: three parts with the spine for most changes, every part for one from nothing;
 * creating an owned item from empty space needs none). Entries are kept by operation id ({@link CorpseLimitText} builds them
 * from rotp_twoh:corpse_limits), so a reload of the definitions does not move them.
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

        /** Short: "Left Eye", "Left Leg and Right Leg", "all eleven", "3 incl. Spine", "4 parts". */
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

        /** The corpse-limits lane's requirement: a part (null for none), at least so many parts, or every one. */
        public static Need of(@Nullable CorpsePart part, int minimumParts, boolean every) {
            return of(part != null ? part.bit() : 0, minimumParts, every);
        }

        /** As above with the parts as a mask: a condition can name both legs or both eyes. */
        public static Need of(int partMask, int minimumParts, boolean every) {
            return every ? ALL : new Need(minimumParts, partMask & CorpsePart.ALL);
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
     * What the corpse does to one operation: what raises its limit as it is now, weakest first, the threshold it needs to be
     * used at all, if any, and the thresholds of its variants he does not meet yet, by the variant's name.
     */
    public record Entry(List<Need> raises, @Nullable Need gate, Map<String, Need> variants) {
        public static final Entry NONE = new Entry(List.of(), null, Map.of());

        public Entry {
            raises = List.copyOf(raises);
            variants = Map.copyOf(variants);
        }

        public Entry(List<Need> raises, @Nullable Need gate) {
            this(raises, gate, Map.of());
        }
    }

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
     * them"; past a limit, "Past your limit: needs the Heart"), else the code's own words.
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

    /** What raises the operation's limit next; null when nothing is ahead. */
    @Nullable
    public static Need raise(Entry e, int mask) {
        for (Need need : e.raises()) {
            if (!need.met(mask)) {
                return need;
            }
        }
        return null;
    }

    public static void reset() {
        BY_OP.clear();
    }
}
