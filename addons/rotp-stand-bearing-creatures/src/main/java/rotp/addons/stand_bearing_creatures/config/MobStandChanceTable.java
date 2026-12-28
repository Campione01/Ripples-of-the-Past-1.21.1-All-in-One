package rotp.addons.stand_bearing_creatures.config;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

import javax.annotation.Nullable;

import com.google.gson.JsonElement;
import com.mojang.logging.LogUtils;

import org.slf4j.Logger;
import net.minecraft.resources.ResourceLocation;
import rotp.core.util.mod.LogOnce;
import rotp.addons.stand_bearing_creatures.util.MobStandPoolPreview.Pool;
import rotp.addons.stand_bearing_creatures.util.MobStandPoolPreview.Reason;
import rotp.addons.stand_bearing_creatures.util.MobStandPoolPreview.Row;
import rotp.addons.stand_bearing_creatures.util.MobStandTiers;
import rotp.addons.stand_bearing_creatures.util.MobStandTiers.Entry;
import rotp.addons.stand_bearing_creatures.util.MobStandTiers.Tier;

/**
 * What the chance table for standTierOverrides edits, without its screen: every Stand of the server's roll with the choice
 * the setting gives it, the lines saved (only the Stands whose choice differs from what the tables give them, and every
 * line the table does not know, unchanged), and each Stand's share as the server last answered.
 */
public final class MobStandChanceTable {
    private static final Logger LOGGER = LogUtils.getLogger();
    /** The settings the table reads, by their path in rotp_mwp's settings as the settings screen names them. */
    public static final String PATH = "Settings.standTierOverrides";
    /** The tier weights, in the order of the tiers. */
    public static final List<String> WEIGHT_PATHS = List.of("Settings.commonStandWeight", "Settings.uncommonStandWeight",
            "Settings.rareStandWeight", "Settings.veryRareStandWeight");
    public static final String DEFAULT_TIER_PATH = "Settings.defaultStandTier";
    /** The settings' defaults, in the same order: what the table counts with for one the screen does not show. */
    public static final List<Double> WEIGHT_DEFAULTS = List.of(10.0D, 5.0D, 2.0D, 0.5D);
    public static final String DEFAULT_TIER = "uncommon";

    /** What a row offers: a tier, or a weight of its own. */
    public enum Choice {
        COMMON(Tier.COMMON), UNCOMMON(Tier.UNCOMMON), RARE(Tier.RARE), VERY_RARE(Tier.VERY_RARE), OUT(Tier.OUT), CUSTOM(null);

        private final @Nullable Tier tier;

        Choice(@Nullable Tier tier) {
            this.tier = tier;
        }

        public String id() {
            return name().toLowerCase(Locale.ROOT);
        }

        public Choice next(boolean back) {
            Choice[] all = values();
            return all[(ordinal() + (back ? all.length - 1 : 1)) % all.length];
        }
    }

    /** What a row says under the Stand's name about this world's records. */
    public enum Note {
        ON_DISC, DEFEATED;

        public String id() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    private final Map<ResourceLocation, Entry> chosen = new LinkedHashMap<>();
    private final Map<ResourceLocation, Row> rows = new LinkedHashMap<>();
    private final List<String> linesBefore;
    // what the setting's own lines give each Stand: a line too long or too late for a request still counts
    private final Map<ResourceLocation, Entry> overridesBefore;
    // the Stands chosen here: every other one follows the setting's line, else what the tables give it in the last answer
    private final Set<ResourceLocation> edited = new HashSet<>();
    private boolean resetToDefaults;
    // the Stands whose weight box holds no weight: a CUSTOM one keeps the table from being saved
    private final Set<ResourceLocation> unreadable = new HashSet<>();
    private @Nullable Pool pool;
    private boolean touched;
    private List<Row> answerRows = List.of();
    private @Nullable Edits edits;

    private record Edits(List<String> lines, boolean dirty) {}

    /** The setting's lines as the settings screen shows them. */
    public MobStandChanceTable(List<String> lines) {
        linesBefore = List.copyOf(lines);
        overridesBefore = MobStandTiers.parseOverrides(linesBefore);
    }

    public List<String> linesBefore() {
        return linesBefore;
    }

    /** The tier weights the settings screen shows ({@code shown}: a setting by its path), in the order of the tiers. */
    public static double[] tierWeights(Function<String, JsonElement> shown) {
        double[] weights = new double[WEIGHT_PATHS.size()];
        for (int i = 0; i < weights.length; i++) {
            weights[i] = numberOr(WEIGHT_PATHS.get(i), shown.apply(WEIGHT_PATHS.get(i)), WEIGHT_DEFAULTS.get(i));
        }
        return weights;
    }

    private static double numberOr(String path, @Nullable JsonElement value, double fallback) {
        if (value == null || !value.isJsonPrimitive() || value.getAsJsonPrimitive().isBoolean()) {
            return fallback;
        }
        try {
            double number = value.getAsDouble();
            return Double.isFinite(number) ? number : fallback;
        }
        catch (NumberFormatException notNumber) {
            LogOnce.warn(LOGGER, path, "Setting {} is no number: {}; the table shows the default {}", path, value, fallback);
            return fallback;
        }
    }

    /** The default tier the settings screen shows, by name; the setting's own default for anything else. */
    public static String defaultTier(Function<String, JsonElement> shown) {
        JsonElement value = shown.apply(DEFAULT_TIER_PATH);
        Tier tier = value != null && value.isJsonPrimitive() ? Tier.parse(value.getAsString()) : null;
        // the tier's own name: a padded one the setting reads would not fit the request
        return tier != null ? tier.id() : DEFAULT_TIER;
    }

    // the Stand a well-formed line is about, null for a line the setting skips
    @Nullable
    private static ResourceLocation idOf(String line) {
        int separator = line.lastIndexOf('=');
        if (separator <= 0 || MobStandTiers.parseOverride(line.substring(separator + 1)) == null) {
            return null;
        }
        return ResourceLocation.tryParse(line.substring(0, separator).trim());
    }

    public boolean answered() {
        return pool != null;
    }

    /**
     * The server's answer: each Stand not chosen here takes what the setting's lines give it, else what the tables give
     * it now (a datapack reload may have changed that), and every row its weight, its share and why it is left out.
     * Returns the Stands whose choice the answer changed.
     */
    public Set<ResourceLocation> accept(Pool answer) {
        pool = answer;
        rows.clear();
        Set<ResourceLocation> moved = new HashSet<>();
        for (Row row : answer.rows()) {
            rows.put(row.id(), row);
            if (!edited.contains(row.id())) {
                Entry base = resetToDefaults ? null : overridesBefore.get(row.id());
                Entry before = chosen.put(row.id(), base != null ? base : row.defaultEntry());
                if (before != null && !before.equals(chosen.get(row.id()))) {
                    moved.add(row.id());
                }
            }
        }
        answerRows = List.copyOf(rows.values());
        edits = null;
        return moved;
    }

    public List<Row> rows() {
        return answerRows;
    }

    /** The Stand's row in the server's last answer, null when it had none. */
    @Nullable
    public Row row(ResourceLocation id) {
        return rows.get(id);
    }

    /** The rows whose name or id holds every word of {@code query}, any case. */
    public List<Row> filtered(String query, Function<Row, String> name) {
        String[] words = query.trim().toLowerCase(Locale.ROOT).split("\\s+");
        List<Row> found = new ArrayList<>();
        for (Row row : rows.values()) {
            String text = (name.apply(row) + " " + row.id()).toLowerCase(Locale.ROOT);
            boolean all = true;
            for (String word : words) {
                all &= text.contains(word);
            }
            if (all) {
                found.add(row);
            }
        }
        return found;
    }

    public Entry entry(ResourceLocation id) {
        Entry entry = chosen.get(id);
        return entry != null ? entry : Entry.of(Tier.OUT);
    }

    /** How a row shows its entry: a tier, or CUSTOM for a weight of its own (an override's, or a table entry's). */
    public static Choice choiceOf(Entry entry) {
        if (entry.tier() == Tier.OUT) {
            return Choice.OUT;
        }
        if (entry.isNumber() || !Double.isNaN(entry.weight())) {
            return Choice.CUSTOM;
        }
        return Choice.valueOf(entry.tier().name());
    }

    public Choice choice(ResourceLocation id) {
        return choiceOf(entry(id));
    }

    /** The number its CUSTOM shows: the entry's own weight, else what its tier weighs with these tier weights. */
    public double number(ResourceLocation id, Function<Tier, Double> tierWeight) {
        Entry entry = entry(id);
        if (entry.tier() == Tier.OUT) {
            return 0.0D;
        }
        if (entry.isNumber() || !Double.isNaN(entry.weight())) {
            return entry.weight();
        }
        return tierWeight.apply(entry.tier());
    }

    /**
     * What the row's weight box shows: a weight of its own as an override writes it (six decimals), else what it weighs,
     * to two decimals.
     */
    public String boxText(ResourceLocation id, Function<Tier, Double> tierWeight) {
        Entry entry = entry(id);
        if (entry.tier() != Tier.OUT && (entry.isNumber() || !Double.isNaN(entry.weight())) && Double.isFinite(entry.weight())) {
            String own = MobStandTiers.numberText(entry.weight());
            if (MobStandTiers.parseOverride(own) != null) {
                return own;
            }
        }
        return weightText(number(id, tierWeight));
    }

    public void choose(ResourceLocation id, Choice choice, double number) {
        if (rows.containsKey(id)) {
            chosen.put(id, choice.tier != null ? Entry.of(choice.tier) : Entry.number(number));
            edited.add(id);
            edits = null;
            touched = true;
        }
    }

    /**
     * The row's next choice ({@code back}: the one before it) as its button goes round them; a weight of its own starts at
     * what the Stand weighed, as an override can write it (else to two decimals).
     */
    public Choice cycle(ResourceLocation id, boolean back, Function<Tier, Double> tierWeight) {
        Choice next = choice(id).next(back);
        double weighed = number(id, tierWeight);
        Entry exact = Double.isFinite(weighed) ? MobStandTiers.parseOverride(MobStandTiers.numberText(weighed)) : null;
        choose(id, next, exact != null && exact.isNumber() ? exact.weight() : Double.parseDouble(weightText(weighed)));
        unreadable.remove(id);
        return next;
    }

    /** A weight typed in the row's box: whether it is one (0 to 1000); a CUSTOM row takes it as its weight. */
    public boolean typed(ResourceLocation id, String text) {
        Entry entry = MobStandTiers.parseOverride(text);
        if (entry == null || !entry.isNumber()) {
            unreadable.add(id);
            return false;
        }
        unreadable.remove(id);
        if (choice(id) == Choice.CUSTOM && entry.weight() != entry(id).weight()) {
            choose(id, Choice.CUSTOM, entry.weight());
        }
        return true;
    }

    /** Whether every row with a weight of its own has one in its box: else the table cannot be saved. */
    public boolean readable() {
        return unreadable.stream().noneMatch(id -> choice(id) == Choice.CUSTOM);
    }

    /** Every Stand back to what the tables give it: the setting keeps only the lines the table does not know. */
    public void resetAll() {
        rows.forEach((id, row) -> chosen.put(id, row.defaultEntry()));
        // every Stand now follows what the tables give it, not the setting's old lines
        edited.clear();
        resetToDefaults = true;
        unreadable.clear();
        edits = null;
        touched = true;
    }

    /** Whether the row's choice is not what the tables give the Stand: the setting saves a line for it. */
    public boolean changed(ResourceLocation id) {
        Row row = rows.get(id);
        return row != null && !same(entry(id), row.defaultEntry());
    }

    /** Two entries the roll weighs alike: both out, the same own weight, or the same tier by its tier weight. */
    public static boolean same(Entry a, Entry b) {
        if (out(a) || out(b)) {
            return out(a) && out(b);
        }
        boolean ownA = a.isNumber() || !Double.isNaN(a.weight());
        boolean ownB = b.isNumber() || !Double.isNaN(b.weight());
        return ownA == ownB && (ownA ? a.weight() == b.weight() : a.tier() == b.tier());
    }

    private static boolean out(Entry entry) {
        return entry.tier() == Tier.OUT || (entry.isNumber() || !Double.isNaN(entry.weight())) && !(entry.weight() > 0.0D);
    }

    /** The setting's lines: those the table does not know as they were, then one per Stand whose choice is changed. */
    public List<String> lines() {
        return pool == null ? linesBefore : edits().lines();
    }

    // The footer asks every tick. Only a new choice, reset or server answer can change the lines it compares.
    private Edits edits() {
        if (edits != null) {
            return edits;
        }
        List<String> lines = new ArrayList<>();
        for (String line : linesBefore) {
            ResourceLocation id = idOf(line);
            if (id == null || !rows.containsKey(id)) {
                lines.add(line);
            }
        }
        for (ResourceLocation id : rows.keySet()) {
            if (changed(id)) {
                lines.add(MobStandTiers.overrideLine(id, entry(id)));
            }
        }
        edits = new Edits(List.copyOf(lines), !lines.equals(linesBefore));
        return edits;
    }

    /**
     * The lines a request for the server's answer carries: one per Stand the lines give a tier or a weight, as the table
     * writes it (the server reads nothing else), and no longer line and no more lines than the server takes.
     */
    public List<String> requestLines() {
        Map<ResourceLocation, String> last = new LinkedHashMap<>();
        for (String line : lines()) {
            ResourceLocation id = idOf(line);
            if (id != null) {
                last.remove(id);
                last.put(id, MobStandTiers.overrideLine(id, MobStandTiers.parseOverride(line.substring(line.lastIndexOf('=') + 1))));
            }
        }
        return last.values().stream().filter(line -> line.length() <= MobPoolPreviewPayloads.MAX_LINE)
                .limit(MobPoolPreviewPayloads.MAX_LINES).toList();
    }

    /** Whether a choice was changed here and the lines differ: unchanged, the setting is not written at all. */
    public boolean dirty() {
        return touched && pool != null && edits().dirty();
    }

    /** The row's share of the roll as the server last answered, 0 to 1; null while it is left out. */
    @Nullable
    public Double chance(ResourceLocation id) {
        Row row = rows.get(id);
        return pool == null || row == null || row.reason() != null ? null : pool.chance(row);
    }

    /**
     * What this world's records do to the row's Stand: a disc keeps it out, or a defeat keeps it out or multiplies its
     * weight; null when they leave it alone or a reason before them leaves it out.
     */
    @Nullable
    public static Note note(Row row) {
        if (row.reason() == Reason.ON_DISC) {
            return Note.ON_DISC;
        }
        if (row.reason() == Reason.DEFEATED || row.reason() == null && row.factor() != 1.0D) {
            return Note.DEFEATED;
        }
        return null;
    }

    /** A share as the table writes it: two decimals, fewer for a whole percent, "<0.01" for a sliver. */
    public static String percent(double chance) {
        double percent = chance * 100.0D;
        if (percent > 0.0D && percent < 0.01D) {
            return "<0.01%";
        }
        String text = String.format(Locale.ROOT, "%.2f", percent);
        text = text.contains(".") ? text.replaceAll("0+$", "").replaceAll("\\.$", "") : text;
        return text + "%";
    }

    /** A weight as the table writes it: two decimals at most. */
    public static String weightText(double weight) {
        if (!Double.isFinite(weight)) {
            return "0";
        }
        return BigDecimal.valueOf(weight).setScale(2, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString();
    }
}
