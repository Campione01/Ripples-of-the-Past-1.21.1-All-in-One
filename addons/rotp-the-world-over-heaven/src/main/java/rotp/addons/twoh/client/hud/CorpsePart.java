package rotp.addons.twoh.client.hud;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import javax.annotation.Nullable;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

/**
 * The parts of the Saint's Corpse in corpse_power's wire order (v4): the bit of each in the part mask is its ordinal. Eyes
 * and legs were pairs once: the left one kept the pair's bit, the right one took the next free bit. Each part has its name
 * (rotp-d4c's own, without the "Saint Corpse" prefix); the soul row shows them grouped as a body is: the head's four, the
 * trunk's three, the limbs' four.
 */
public enum CorpsePart {
    EARS, LEFT_EYE, HEAD, HEART, LEFT_ARM, RIGHT_ARM, LEFT_LEG, THORAX, SPINE, RIGHT_EYE, RIGHT_LEG;

    public static final int ALL = (1 << values().length) - 1;
    /** The soul row's order: head (ears, left eye, right eye, head), trunk (heart, thorax, spine), limbs. */
    public static final List<CorpsePart> SHOWN = List.of(EARS, LEFT_EYE, RIGHT_EYE, HEAD, HEART, THORAX, SPINE,
            LEFT_ARM, RIGHT_ARM, LEFT_LEG, RIGHT_LEG);
    /** How many parts of {@link #SHOWN} each group of the row holds. */
    public static final List<Integer> GROUPS = List.of(4, 3, 4);
    public static final int BOTH_EYES = LEFT_EYE.bit() | RIGHT_EYE.bit();
    public static final int BOTH_LEGS = LEFT_LEG.bit() | RIGHT_LEG.bit();
    /** What a corpse-limits condition may name besides a part: the legs, and an old data pack's eyes. */
    private static final Map<String, Integer> PAIRS = Map.of("eyes", BOTH_EYES, "legs", BOTH_LEGS);

    public int bit() {
        return 1 << ordinal();
    }

    public boolean in(int mask) {
        return (mask & bit()) != 0;
    }

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    public Component label() {
        return Component.translatable("gui.rotp_twoh.corpse.part." + id());
    }

    /** The part of a rotp-d4c part item id ({@code rotp_d4c:saint_corpse_<part>}), or null for any other id. */
    @Nullable
    public static CorpsePart fromItem(@Nullable ResourceLocation item) {
        String id = d4cPart(item);
        if (id == null) {
            return null;
        }
        for (CorpsePart p : values()) {
            if (p.id().equals(id)) {
                return p;
            }
        }
        return null;
    }

    /**
     * The parts a rotp-d4c id stands for in the corpse-limits data: a part's own bit, both of a pair, 0 for any other id.
     */
    public static int maskOf(@Nullable ResourceLocation item) {
        CorpsePart part = fromItem(item);
        if (part != null) {
            return part.bit();
        }
        String name = d4cPart(item);
        return name == null ? 0 : PAIRS.getOrDefault(name, 0);
    }

    /** Where an id's step goes among the others: the row's order of its part, a pair right after its last; -1 for no part. */
    public static int order(@Nullable ResourceLocation item) {
        List<CorpsePart> parts = shown(maskOf(item));
        return parts.isEmpty() ? -1 : 2 * SHOWN.indexOf(parts.getLast()) + (parts.size() > 1 ? 1 : 0);
    }

    @Nullable
    private static String d4cPart(@Nullable ResourceLocation item) {
        if (item == null || !"rotp_d4c".equals(item.getNamespace()) || !item.getPath().startsWith("saint_corpse_")) {
            return null;
        }
        return item.getPath().substring("saint_corpse_".length());
    }

    /** The parts of {@code mask}, in rotp-d4c's order. */
    public static List<CorpsePart> of(int mask) {
        List<CorpsePart> out = new ArrayList<>();
        for (CorpsePart p : values()) {
            if (p.in(mask)) {
                out.add(p);
            }
        }
        return out;
    }

    /** The parts of {@code mask} in the soul row's order. */
    public static List<CorpsePart> shown(int mask) {
        List<CorpsePart> out = new ArrayList<>();
        for (CorpsePart p : SHOWN) {
            if (p.in(mask)) {
                out.add(p);
            }
        }
        return out;
    }

    /** "Heart, Head and Spine" as the language joins a list. */
    public static Component list(List<CorpsePart> parts) {
        Component out = Component.empty();
        for (int i = 0; i < parts.size(); i++) {
            if (i == 0) {
                out = parts.get(i).label();
            }
            else {
                out = Component.translatable(i == parts.size() - 1 ? "gui.rotp_twoh.corpse.join_last"
                        : "gui.rotp_twoh.corpse.join", out, parts.get(i).label());
            }
        }
        return out;
    }
}
