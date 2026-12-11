package rotp.addons.twoh.client.hud;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import javax.annotation.Nullable;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

/**
 * The ten parts of the Saint's Corpse in corpse_power's wire order (v3): the bit of each in the part mask is its ordinal.
 * The eyes are two parts since the split (2026-12-03): the left eye kept the old eyes' bit 1, the right eye took the
 * next free bit, 9. Each part has its name (rotp-d4c's own, without the "Saint Corpse" prefix) and the domain of truth
 * it governs (ADDENDUM-50 3.2; the left eye range and the world, the right eye time and judgement); the soul row shows
 * them grouped as a body is: the head's four, the trunk's three, the limbs' three.
 */
public enum CorpsePart {
    EARS, LEFT_EYE, HEAD, HEART, LEFT_ARM, RIGHT_ARM, LEGS, THORAX, SPINE, RIGHT_EYE;

    public static final int ALL = (1 << 10) - 1;
    /** The soul row's order: head (ears, left eye, right eye, head), trunk (heart, thorax, spine), limbs. */
    public static final List<CorpsePart> SHOWN = List.of(EARS, LEFT_EYE, RIGHT_EYE, HEAD, HEART, THORAX, SPINE,
            LEFT_ARM, RIGHT_ARM, LEGS);
    /** How many parts of {@link #SHOWN} each group of the row holds. */
    public static final List<Integer> GROUPS = List.of(4, 3, 3);
    /** An old data pack's eyes condition ({@code rotp_d4c:saint_corpse_eyes}): both eyes. */
    public static final String LEGACY_EYES = "eyes";
    public static final int BOTH_EYES = (1 << LEFT_EYE.ordinal()) | (1 << RIGHT_EYE.ordinal());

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

    /** What the part opens: "life and status", "will and behaviour" and so on. */
    public Component domain() {
        return Component.translatable("gui.rotp_twoh.corpse.domain." + id());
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
     * The parts a rotp-d4c id stands for in the corpse-limits data: a part's own bit, both eyes for the old eyes
     * condition, 0 for any other id.
     */
    public static int maskOf(@Nullable ResourceLocation item) {
        CorpsePart part = fromItem(item);
        if (part != null) {
            return part.bit();
        }
        return LEGACY_EYES.equals(d4cPart(item)) ? BOTH_EYES : 0;
    }

    /**
     * Where an id's step goes among the others: the row's order of its first part, the old both-eyes condition right
     * after the right eye; -1 for an id that is no part.
     */
    public static int order(@Nullable ResourceLocation item) {
        CorpsePart part = fromItem(item);
        if (part != null) {
            return 2 * SHOWN.indexOf(part);
        }
        return maskOf(item) != 0 ? 2 * SHOWN.indexOf(RIGHT_EYE) + 1 : -1;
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

    /** "Heart, Head and Legs" as the language joins a list. */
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
