package rotp.addons.sbrextras;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import com.electronwill.nightconfig.core.CommentedConfig;
import com.electronwill.nightconfig.core.Config;
import com.electronwill.nightconfig.core.UnmodifiableConfig;

/**
 * The values of one world. Only camp placement is latched at world open. Its file holds what the world has of its own;
 * the camps and chances it leaves out follow {@link ExtrasDefaults}.
 */
public record ExtrasConfig(Set<Feature> enabled, Camps camps, Map<Chance, Double> loot, boolean uniqueNumbers) {
    public static final String FILE = ExtrasAddon.MOD_ID + "-server.toml";
    private static final String CAMP = "worldgen.camps.";
    /** A decimal this short comes back from a double unchanged, so a cut chance never makes the draw overfull. */
    private static final MathContext EXACT = new MathContext(15, RoundingMode.DOWN);
    /** Missing in a file from before the settings screen had these numbers. */
    private static final String VERSION = "fileVersion";
    /** Written into every world of those days. */
    private static final Camps OLD_CAMPS = new Camps(96, 48, 3, 2, 2, 1);
    /** What a new player's settings hold. */
    static final ExtrasConfig BUILT_IN = new ExtrasConfig(EnumSet.allOf(Feature.class), new Camps(96, 76, 3, 2, 2, 1),
            Arrays.stream(Chance.values()).collect(Collectors.toMap(chance -> chance, chance -> chance.defaultChance)), true);

    public enum Feature {
        CAMP("camp"),
        GUNS("guns"),
        EXPLOSIVES("explosives"),
        CIGARETTES("cigarettes"),
        TEDDY_BEAR("teddyBear"),
        NUMBER_TAGS("numberTags"),
        CLOTHING_AND_TACK("clothingAndTack");

        public final String path;

        Feature(String key) {
            path = "features." + key;
        }
    }

    public enum Chance {
        REVOLVER("outpost.revolver", "outpostRevolverChance", 0.01),
        SHOTGUN("outpost.shotgun", "outpostShotgunChance", 0.005),
        WINCHESTER("outpost.winchesterRifle", "outpostWinchesterRifleChance", 0.005),
        DEADEYE("outpost.deadeye", "outpostDeadeyeChance", 0.005),
        KICKBACK("outpost.kickback", "outpostKickbackChance", 0.005),
        FAST_RELOAD("outpost.fastReload", "outpostFastReloadChance", 0.005),
        PLAINS_BEAR("plainsHouseTeddyBear", "plainsHouseTeddyBearChance", 0.01),
        CAMP_BEAR("villagerCampTeddyBear", "villagerCampTeddyBearChance", 0.05);

        public final String path;
        /** The key in the settings' own file. */
        final String setting;
        public final double defaultChance;

        Chance(String key, String setting, double defaultChance) {
            path = "loot." + key;
            this.setting = setting;
            this.defaultChance = defaultChance;
        }

        /** The outpost's finds share one draw. */
        boolean outpost() {
            return path.startsWith("loot.outpost.");
        }
    }

    public record Camps(int spacing, int separation, int villager, int bandit,
                        int abandonedVillager, int abandonedBandit) {
        public Camps {
            if (separation < 0 || separation >= spacing || spacing > 4096) {
                throw new IllegalArgumentException("Camp placement requires 0 <= separation < spacing <= 4096");
            }
            if (villager < 1 || bandit < 1 || abandonedVillager < 1 || abandonedBandit < 1
                    || (long) villager + bandit + abandonedVillager + abandonedBandit > Integer.MAX_VALUE) {
                throw new IllegalArgumentException("Camp weights must be positive with a positive int total");
            }
        }

        static Camps read(UnmodifiableConfig file, Camps otherwise) {
            // with only one of the two in the file, the other makes room for it
            int separation = file.getIntOrElse(CAMP + "separation", otherwise.separation);
            int spacing = file.getIntOrElse(CAMP + "spacing", Math.max(otherwise.spacing, separation + 1));
            return new Camps(spacing,
                    file.contains(CAMP + "separation") ? separation : Math.min(separation, spacing - 1),
                    file.getIntOrElse(CAMP + "villagerWeight", otherwise.villager),
                    file.getIntOrElse(CAMP + "banditWeight", otherwise.bandit),
                    file.getIntOrElse(CAMP + "abandonedVillagerWeight", otherwise.abandonedVillager),
                    file.getIntOrElse(CAMP + "abandonedBanditWeight", otherwise.abandonedBandit));
        }

        void write(Config file) {
            file.set(CAMP + "spacing", spacing);
            file.set(CAMP + "separation", separation);
            file.set(CAMP + "villagerWeight", villager);
            file.set(CAMP + "banditWeight", bandit);
            file.set(CAMP + "abandonedVillagerWeight", abandonedVillager);
            file.set(CAMP + "abandonedBanditWeight", abandonedBandit);
        }

        static void remove(Config file) {
            for (String key : List.of("spacing", "separation", "villagerWeight", "banditWeight", "abandonedVillagerWeight",
                    "abandonedBanditWeight")) {
                file.remove(CAMP + key);
            }
        }
    }

    public ExtrasConfig {
        enabled = Set.copyOf(enabled);
        loot = Map.copyOf(loot);
        BigDecimal outpost = BigDecimal.ZERO;
        for (Chance chance : Chance.values()) {
            double value = loot.get(chance);
            if (!(value >= 0 && value <= 1)) {
                throw new IllegalArgumentException(chance.path + " must be between 0 and 1");
            }
            if (chance.outpost()) {
                outpost = outpost.add(BigDecimal.valueOf(value));
            }
        }
        if (outpost.compareTo(BigDecimal.ONE) > 0) {
            throw new IllegalArgumentException("Outpost chances exceed one draw");
        }
    }

    /** What the file leaves out has the built-in number, whatever the settings say. */
    public static ExtrasConfig read(UnmodifiableConfig file) {
        return read(file, BUILT_IN);
    }

    static ExtrasConfig read(UnmodifiableConfig file, ExtrasConfig otherwise) {
        EnumSet<Feature> enabled = EnumSet.noneOf(Feature.class);
        for (Feature feature : Feature.values()) {
            if (file.getOrElse(feature.path, otherwise.enabled.contains(feature))) {
                enabled.add(feature);
            }
        }
        return new ExtrasConfig(enabled, Camps.read(file, otherwise.camps), chances(file, otherwise.loot),
                file.getOrElse("race.uniqueNumbers", otherwise.uniqueNumbers));
    }

    /** The file's own chances stand. The others of the outpost get, in their order, what is left of its one draw. */
    static Map<Chance, Double> chances(UnmodifiableConfig file, Map<Chance, Double> otherwise) {
        Map<Chance, Double> loot = new EnumMap<>(Chance.class);
        BigDecimal left = BigDecimal.ONE;
        for (Chance chance : Chance.values()) {
            Number own = file.get(chance.path);
            if (own != null) {
                loot.put(chance, own.doubleValue());
                if (chance.outpost()) {
                    left = left.subtract(BigDecimal.valueOf(own.doubleValue()));
                }
            }
        }
        for (Chance chance : Chance.values()) {
            if (loot.containsKey(chance)) {
                continue;
            }
            BigDecimal value = BigDecimal.valueOf(otherwise.get(chance));
            if (chance.outpost()) {
                value = value.min(left.max(BigDecimal.ZERO).round(EXACT));
                left = left.subtract(value);
            }
            loot.put(chance, value.doubleValue());
        }
        return loot;
    }

    public void write(Config file) {
        for (Feature feature : Feature.values()) {
            file.set(feature.path, enabled.contains(feature));
        }
        camps.write(file);
        loot.forEach((chance, value) -> file.set(chance.path, value));
        file.set("race.uniqueNumbers", uniqueNumbers);
    }

    /** Leaves out what the world gets from {@code otherwise} anyway, so that it goes on following it. */
    void write(CommentedConfig file, ExtrasConfig otherwise) {
        write(file);
        if (camps.equals(otherwise.camps)) {
            Camps.remove(file);
        }
        List<String> paths = new ArrayList<>(List.of(Feature.CAMP.path));
        for (Chance chance : Chance.values()) {
            paths.add(chance.path);
        }
        for (String path : paths) {
            Object own = file.remove(path);
            if (!read(file, otherwise).equals(this)) {
                file.set(path, own);
            }
        }
        for (String table : List.of("worldgen.camps", "worldgen", "loot.outpost", "loot")) {
            if (file.get(table) instanceof UnmodifiableConfig values && values.isEmpty()) {
                file.remove(table);
            }
        }
        file.set(VERSION, 2);
        file.setComment(VERSION, " Camps and chances that are not in this file follow config/" + ExtrasAddon.MOD_ID
                + "-common.toml.");
    }

    static boolean isFromBefore(UnmodifiableConfig file) {
        return !file.contains(VERSION);
    }

    /** Nobody chose the numbers such a file was born with. Camps somebody did change stay whole. */
    static void removeOldDefaults(Config file) {
        Camps camps = Camps.read(file, OLD_CAMPS);
        if (camps.equals(OLD_CAMPS)) {
            Camps.remove(file);
        } else {
            camps.write(file);
        }
        for (Chance chance : Chance.values()) {
            if (file.get(chance.path) instanceof Number own && own.doubleValue() == chance.defaultChance) {
                file.remove(chance.path);
            }
        }
        if (file.getOrElse(Feature.CAMP.path, true)) {
            file.remove(Feature.CAMP.path);
        }
    }
}
