package rotp.addons.stand_bearing_creatures.util;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Supplier;
import java.util.regex.Pattern;

import javax.annotation.Nullable;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.logging.LogUtils;

import rotp.core.powersystem.standpower.type.StandType;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimpleJsonResourceReloadListener;
import net.minecraft.util.GsonHelper;
import net.minecraft.util.profiling.ProfilerFiller;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.AddReloadListenerEvent;
import org.slf4j.Logger;
import rotp.addons.stand_bearing_creatures.MobsWithPowersAddon;
import rotp.addons.stand_bearing_creatures.config.MobPowerConfig;

/**
 * The tier of each Stand in a creature's roll (R773 STANDPOOL), and what it weighs there. A creature's roll only: the
 * Arrow and the Stands' own random weights are untouched. The tier comes from the config's standTierOverrides, else the
 * merged data/{namespace}/mob_stand_pool/*.json, else OUT for a Stand whose own random weight is 0 (its author wanted no
 * random roll for it), else the config's defaultStandTier. An override may give a weight of its own instead of a tier
 * (R775: "namespace:path=7.5", 0 keeps the Stand out).
 */
public final class MobStandTiers {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final Gson GSON = new GsonBuilder().create();
    public static final String DIRECTORY = "mob_stand_pool";
    /** The most an override's own weight may be: as much as a tier's. */
    public static final double MAX_WEIGHT = 1000.0D;
    // digits with an optional fraction: no sign, exponent, NaN or Infinity
    private static final Pattern NUMBER = Pattern.compile("\\d{1,4}(?:\\.\\d{1,6})?");
    private static final ThreadLocal<Draft> DRAFT = new ThreadLocal<>();

    public enum Tier {
        COMMON, UNCOMMON, RARE, VERY_RARE, OUT;

        public String id() {
            return name().toLowerCase(Locale.ROOT);
        }

        @Nullable
        public static Tier parse(@Nullable String id) {
            if (id == null) {
                return null;
            }
            for (Tier tier : values()) {
                if (tier.id().equals(id.trim().toLowerCase(Locale.ROOT))) {
                    return tier;
                }
            }
            return null;
        }
    }

    /**
     * A table entry: its tier, and its own weight if the entry sets one (NaN otherwise). An override that gives only a
     * number has no tier: {@link #number}.
     */
    public record Entry(@Nullable Tier tier, double weight) {
        public static Entry of(Tier tier) {
            return new Entry(tier, Double.NaN);
        }

        public static Entry number(double weight) {
            return new Entry(null, weight);
        }

        public boolean isNumber() {
            return tier == null;
        }
    }

    /**
     * The settings a weight is read from, as a pool preview has them before they are saved: the override lines, the four
     * tier weights and the default tier. Outside {@link #withDraft} the config's.
     */
    public record Draft(Map<ResourceLocation, Entry> overrides, double common, double uncommon, double rare, double veryRare,
            Tier defaultTier) {
        public Draft {
            overrides = Map.copyOf(overrides);
        }
    }

    /** Runs {@code body} with the weights read from {@code draft} on this thread, as a pool preview does. */
    public static <T> T withDraft(Draft draft, Supplier<T> body) {
        Draft before = DRAFT.get();
        DRAFT.set(draft);
        try {
            return body.get();
        }
        finally {
            if (before == null) {
                DRAFT.remove();
            }
            else {
                DRAFT.set(before);
            }
        }
    }

    // Pool filtering, the total and the draw share one read of the overrides. A surrounding preview already has them.
    static <T> T withRollWeights(Supplier<T> body) {
        if (DRAFT.get() != null) {
            return body.get();
        }
        Draft weights = new Draft(overrideEntries(), tierWeight(Tier.COMMON), tierWeight(Tier.UNCOMMON),
                tierWeight(Tier.RARE), tierWeight(Tier.VERY_RARE), defaultTier());
        return withDraft(weights, body);
    }

    private static volatile Map<ResourceLocation, Entry> table = Map.of();

    public static Map<ResourceLocation, Entry> table() {
        return table;
    }

    /** The Stand's tier; null for one the config gives a weight of its own. */
    @Nullable
    public static Tier tierOf(StandType stand) {
        return entryOf(stand).tier();
    }

    /** Where the Stand stands in a creature's roll: the config's override, else its table entry, else its tier. */
    public static Entry entryOf(StandType stand) {
        return entryOf(stand.getId(), ownWeight(stand), table, overrideEntries(), defaultTier());
    }

    /** The same without the config's override: what the tables and the default tier give it. */
    public static Entry defaultEntryOf(StandType stand) {
        return entryOf(stand.getId(), ownWeight(stand), table, Map.of(), defaultTier());
    }

    public static Entry entryOf(ResourceLocation id, double ownWeight, Map<ResourceLocation, Entry> table,
            Map<ResourceLocation, Entry> overrides, Tier defaultTier) {
        Entry override = overrides.get(id);
        if (override != null) {
            return override;
        }
        Entry entry = table.get(id);
        if (entry != null) {
            return entry;
        }
        return Entry.of(ownWeight > 0.0D ? defaultTier : Tier.OUT);
    }

    public static Tier tierOf(ResourceLocation id, double ownWeight, Map<ResourceLocation, Entry> table,
            Map<ResourceLocation, Tier> overrides, Tier defaultTier) {
        Tier override = overrides.get(id);
        if (override != null) {
            return override;
        }
        Entry entry = table.get(id);
        if (entry != null) {
            return entry.tier();
        }
        return ownWeight > 0.0D ? defaultTier : Tier.OUT;
    }

    /** What the Stand weighs in a creature's roll: 0 when OUT. */
    public static double weight(StandType stand) {
        return weight(entryOf(stand)) * MobStandHistory.multiplier(stand.getId());
    }

    /** An entry's own weight where it sets one, else its tier's; 0 for OUT and for no positive number. */
    public static double weight(Entry entry) {
        return entry.isNumber() ? positive(entry.weight()) : weight(entry.tier(), entry);
    }

    private static double positive(double weight) {
        return Double.isFinite(weight) && weight > 0.0D ? weight : 0.0D;
    }

    /** A tier's weight, or the table entry's own weight where it sets one. */
    public static double weight(Tier tier, @Nullable Entry entry) {
        if (tier == Tier.OUT) {
            return 0.0D;
        }
        double weight = entry != null && !Double.isNaN(entry.weight()) ? entry.weight() : tierWeight(tier);
        return Double.isFinite(weight) && weight > 0.0D ? weight : 0.0D;
    }

    public static double tierWeight(Tier tier) {
        Draft draft = DRAFT.get();
        return switch (tier) {
            case COMMON -> draft != null ? draft.common() : MobPowerConfig.COMMON_STAND_WEIGHT.get();
            case UNCOMMON -> draft != null ? draft.uncommon() : MobPowerConfig.UNCOMMON_STAND_WEIGHT.get();
            case RARE -> draft != null ? draft.rare() : MobPowerConfig.RARE_STAND_WEIGHT.get();
            case VERY_RARE -> draft != null ? draft.veryRare() : MobPowerConfig.VERY_RARE_STAND_WEIGHT.get();
            case OUT -> 0.0D;
        };
    }

    public static Tier defaultTier() {
        Draft draft = DRAFT.get();
        if (draft != null) {
            return draft.defaultTier();
        }
        Tier tier = Tier.parse(MobPowerConfig.DEFAULT_STAND_TIER.get());
        return tier != null ? tier : Tier.UNCOMMON;
    }

    /** The config's "namespace:path=tier" entries; a malformed one, and one with a number, is skipped. */
    public static Map<ResourceLocation, Tier> overrides() {
        Map<ResourceLocation, Tier> tiers = new HashMap<>();
        overrideEntries().forEach((id, entry) -> {
            if (!entry.isNumber()) {
                tiers.put(id, entry.tier());
            }
        });
        return tiers;
    }

    /** The config's "namespace:path=tier" and "namespace:path=weight" entries; a malformed one is skipped. */
    public static Map<ResourceLocation, Entry> overrideEntries() {
        Draft draft = DRAFT.get();
        return draft != null ? draft.overrides() : parseOverrides(MobPowerConfig.STAND_TIER_OVERRIDES.get());
    }

    /** The lines in order, a later line for a Stand winning; a malformed one is skipped. */
    public static Map<ResourceLocation, Entry> parseOverrides(List<? extends String> lines) {
        Map<ResourceLocation, Entry> parsed = new HashMap<>();
        for (String line : lines) {
            int separator = line.lastIndexOf('=');
            if (separator <= 0) {
                continue;
            }
            ResourceLocation id = ResourceLocation.tryParse(line.substring(0, separator).trim());
            Entry entry = parseOverride(line.substring(separator + 1));
            if (id != null && entry != null) {
                parsed.put(id, entry);
            }
        }
        return parsed;
    }

    /** A tier's name, or a weight of its own from 0 to {@link #MAX_WEIGHT} written as digits with an optional fraction. */
    @Nullable
    public static Entry parseOverride(String value) {
        Tier tier = Tier.parse(value);
        if (tier != null) {
            return Entry.of(tier);
        }
        String number = value.trim();
        if (!NUMBER.matcher(number).matches()) {
            return null;
        }
        double weight = Double.parseDouble(number);
        return weight <= MAX_WEIGHT ? Entry.number(weight) : null;
    }

    /** The line an override is written as: "namespace:path=tier", or "namespace:path=weight" for a number. */
    public static String overrideLine(ResourceLocation id, Entry entry) {
        return id + "=" + (entry.isNumber() ? numberText(entry.weight()) : entry.tier().id());
    }

    /** A weight as an override writes it: no exponent, no trailing zeros. */
    public static String numberText(double weight) {
        return BigDecimal.valueOf(weight).stripTrailingZeros().toPlainString();
    }

    public static boolean isOverrideEntry(Object value) {
        if (!(value instanceof String entry)) {
            return false;
        }
        int separator = entry.lastIndexOf('=');
        return separator > 0 && ResourceLocation.tryParse(entry.substring(0, separator).trim()) != null
                && parseOverride(entry.substring(separator + 1)) != null;
    }

    /** The Stand's own random weight, which the Arrow uses; only its zero matters here. */
    static double ownWeight(StandType stand) {
        double weight = stand.getStandStats().getRandomWeight();
        return Double.isFinite(weight) && weight > 0.0D
                ? weight
                : 0.0D;
    }

    /**
     * Merges the files in sorted id order: a file with "replace": true drops what came before it, and a later file's
     * entry for a Stand wins over an earlier one's. A bad entry is logged and skipped.
     */
    public static Map<ResourceLocation, Entry> merge(Map<ResourceLocation, JsonElement> files) {
        Map<ResourceLocation, Entry> merged = new HashMap<>();
        List<ResourceLocation> ids = new ArrayList<>(files.keySet());
        ids.sort(null);
        for (ResourceLocation file : ids) {
            // a file that cannot be read changes nothing, not even by its "replace"
            boolean replace;
            JsonObject stands;
            try {
                JsonObject root = GsonHelper.convertToJsonObject(files.get(file), "mob stand pool");
                replace = GsonHelper.getAsBoolean(root, "replace", false);
                stands = GsonHelper.getAsJsonObject(root, "stands", new JsonObject());
            }
            catch (RuntimeException exception) {
                LOGGER.error("Could not parse mob stand pool resource {}", file, exception);
                continue;
            }
            if (replace) {
                merged.clear();
            }
            for (Map.Entry<String, JsonElement> stand : stands.entrySet()) {
                ResourceLocation id = ResourceLocation.tryParse(stand.getKey());
                Entry entry;
                try {
                    entry = parseEntry(stand.getValue());
                }
                catch (RuntimeException malformed) {
                    entry = null;
                }
                if (id == null || entry == null) {
                    LOGGER.warn("Skipping mob stand pool entry {} in {}", stand.getKey(), file);
                    continue;
                }
                Entry before = merged.put(id, entry);
                if (before != null && !before.equals(entry)) {
                    LOGGER.warn("Mob stand pool entry {} in {} replaces an earlier one", id, file);
                }
            }
        }
        return Map.copyOf(merged);
    }

    @Nullable
    private static Entry parseEntry(JsonElement value) {
        if (value.isJsonPrimitive()) {
            Tier tier = Tier.parse(value.getAsString());
            return tier != null ? Entry.of(tier) : null;
        }
        if (value.isJsonObject()) {
            JsonObject object = value.getAsJsonObject();
            Tier tier = Tier.parse(GsonHelper.getAsString(object, "tier", null));
            if (tier == null) {
                return null;
            }
            double weight = GsonHelper.getAsDouble(object, "weight", Double.NaN);
            return Double.isNaN(weight) || Double.isFinite(weight) && weight >= 0.0D ? new Entry(tier, weight) : null;
        }
        return null;
    }

    private static final class ReloadListener extends SimpleJsonResourceReloadListener {
        private ReloadListener() {
            super(GSON, DIRECTORY);
        }

        @Override
        protected void apply(Map<ResourceLocation, JsonElement> files, ResourceManager resourceManager,
                ProfilerFiller profiler) {
            table = merge(files);
        }
    }

    @EventBusSubscriber(modid = MobsWithPowersAddon.MOD_ID)
    public static final class Events {
        @SubscribeEvent
        public static void onAddReloadListeners(AddReloadListenerEvent event) {
            event.addListener(new ReloadListener());
        }

        private Events() {}
    }

    private MobStandTiers() {}
}
