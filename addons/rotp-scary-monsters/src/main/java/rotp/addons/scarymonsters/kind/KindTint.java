package rotp.addons.scarymonsters.kind;

import java.util.Map;

import net.minecraft.world.level.material.MapColor;

/**
 * How an object dinosaur takes its source's colour (owner 2026-11-25, design 4.2): its material colour mixed 35% toward
 * white, on the whole model unless its kind gives rules by bone (realism g1: maiasaura's blanket takes the bed's colour,
 * its pillow none, its frame wood). A rule is {@link #SOURCE}, {@link #NONE} or a map colour's name; {@link #OTHERS}
 * is the rule for every bone the kind does not name.
 */
public final class KindTint {
    public static final String SOURCE = "source";
    public static final String NONE = "none";
    public static final String OTHERS = "*";
    public static final int MAX_BONES = 32;
    public static final int MAX_NAME = 64;
    private static final Map<String, MapColor> NAMED = Map.ofEntries(
            Map.entry("wood", MapColor.WOOD), Map.entry("stone", MapColor.STONE), Map.entry("metal", MapColor.METAL),
            Map.entry("wool", MapColor.WOOL), Map.entry("snow", MapColor.SNOW), Map.entry("plant", MapColor.PLANT),
            Map.entry("dirt", MapColor.DIRT), Map.entry("sand", MapColor.SAND), Map.entry("fire", MapColor.FIRE),
            Map.entry("quartz", MapColor.QUARTZ));

    private KindTint() {}

    /** A material colour mixed 35% toward white, opaque; -1 (none) for none. */
    public static int mix(int material) {
        if (material < 0) return -1;
        return 0xFF000000 | channel(material >> 16 & 0xFF) << 16 | channel(material >> 8 & 0xFF) << 8
                | channel(material & 0xFF);
    }

    private static int channel(int channel) {
        return channel + Math.round((255 - channel) * 0.35F);
    }

    /**
     * The bone a baked part draws for: the core's loader moves a cube with its own rotation into a child part named
     * {@code <bone>_r<N>}, which keeps its bone's colour.
     */
    public static String boneOf(String parent, String part) {
        String prefix = parent + "_r";
        if (parent.isEmpty() || part.length() <= prefix.length() || !part.startsWith(prefix)) return part;
        for (int i = prefix.length(); i < part.length(); i++) {
            if (!Character.isDigit(part.charAt(i))) return part;
        }
        return parent;
    }

    /** Whether a rule is known. */
    public static boolean valid(String rule) {
        return SOURCE.equals(rule) || NONE.equals(rule) || NAMED.containsKey(rule);
    }

    /**
     * The colour a bone of a dinosaur with this material takes under its kind's rules; -1 for none. A creature's
     * dinosaur (no material) is never tinted; a kind without rules tints its whole model.
     */
    public static int boneColor(Map<String, String> rules, String bone, int material) {
        if (material < 0) return -1;
        String rule = rules.isEmpty() ? SOURCE : rules.getOrDefault(bone, rules.getOrDefault(OTHERS, SOURCE));
        if (SOURCE.equals(rule)) return mix(material);
        if (NONE.equals(rule)) return -1;
        return mix(NAMED.get(rule).col);
    }
}
