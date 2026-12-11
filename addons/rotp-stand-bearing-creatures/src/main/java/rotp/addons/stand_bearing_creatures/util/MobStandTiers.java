package rotp.addons.stand_bearing_creatures.util;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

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
 * random roll for it), else the config's defaultStandTier.
 */
public final class MobStandTiers {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final Gson GSON = new GsonBuilder().create();
    public static final String DIRECTORY = "mob_stand_pool";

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

    /** A table entry: its tier, and its own weight if the entry sets one (NaN otherwise). */
    public record Entry(Tier tier, double weight) {
        public static Entry of(Tier tier) {
            return new Entry(tier, Double.NaN);
        }
    }

    private static volatile Map<ResourceLocation, Entry> table = Map.of();

    public static Map<ResourceLocation, Entry> table() {
        return table;
    }

    public static Tier tierOf(StandType stand) {
        return tierOf(stand.getId(), ownWeight(stand), table, overrides(), defaultTier());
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
        Tier tier = tierOf(stand);
        if (tier == Tier.OUT) {
            return 0.0D;
        }
        return weight(tier, overrides().containsKey(stand.getId()) ? null : table.get(stand.getId()));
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
        return switch (tier) {
            case COMMON -> MobPowerConfig.COMMON_STAND_WEIGHT.get();
            case UNCOMMON -> MobPowerConfig.UNCOMMON_STAND_WEIGHT.get();
            case RARE -> MobPowerConfig.RARE_STAND_WEIGHT.get();
            case VERY_RARE -> MobPowerConfig.VERY_RARE_STAND_WEIGHT.get();
            case OUT -> 0.0D;
        };
    }

    public static Tier defaultTier() {
        Tier tier = Tier.parse(MobPowerConfig.DEFAULT_STAND_TIER.get());
        return tier != null ? tier : Tier.UNCOMMON;
    }

    /** The config's "namespace:path=tier" entries; a malformed one is skipped. */
    public static Map<ResourceLocation, Tier> overrides() {
        Map<ResourceLocation, Tier> parsed = new HashMap<>();
        for (String entry : MobPowerConfig.STAND_TIER_OVERRIDES.get()) {
            int separator = entry.lastIndexOf('=');
            if (separator <= 0) {
                continue;
            }
            ResourceLocation id = ResourceLocation.tryParse(entry.substring(0, separator).trim());
            Tier tier = Tier.parse(entry.substring(separator + 1));
            if (id != null && tier != null) {
                parsed.put(id, tier);
            }
        }
        return parsed;
    }

    public static boolean isOverrideEntry(Object value) {
        if (!(value instanceof String entry)) {
            return false;
        }
        int separator = entry.lastIndexOf('=');
        return separator > 0 && ResourceLocation.tryParse(entry.substring(0, separator).trim()) != null
                && Tier.parse(entry.substring(separator + 1)) != null;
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
            try {
                JsonObject root = GsonHelper.convertToJsonObject(files.get(file), "mob stand pool");
                if (GsonHelper.getAsBoolean(root, "replace", false)) {
                    merged.clear();
                }
                JsonObject stands = GsonHelper.getAsJsonObject(root, "stands", new JsonObject());
                for (Map.Entry<String, JsonElement> stand : stands.entrySet()) {
                    ResourceLocation id = ResourceLocation.tryParse(stand.getKey());
                    Entry entry = parseEntry(stand.getValue());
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
            catch (RuntimeException exception) {
                LOGGER.error("Could not parse mob stand pool resource {}", file, exception);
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
