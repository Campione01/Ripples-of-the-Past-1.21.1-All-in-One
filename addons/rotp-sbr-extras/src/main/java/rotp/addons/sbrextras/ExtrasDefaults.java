package rotp.addons.sbrextras;

import java.math.BigDecimal;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Map;

import com.electronwill.nightconfig.core.Config;

import net.neoforged.fml.event.config.ModConfigEvent;
import net.neoforged.neoforge.common.ModConfigSpec;
import rotp.addons.sbrextras.ExtrasConfig.Camps;
import rotp.addons.sbrextras.ExtrasConfig.Chance;
import rotp.addons.sbrextras.ExtrasConfig.Feature;

/**
 * The camps and finds of every world that has no numbers of its own ({@link ExtrasConfig}): the rows on the settings
 * screen, {@code config/rotp_sbr_extras-common.toml}.
 */
final class ExtrasDefaults {
    static final ModConfigSpec SPEC;
    private static final ModConfigSpec.BooleanValue CAMP_SPAWN;
    private static final ModConfigSpec.IntValue SPACING_CHUNKS;
    private static final ModConfigSpec.IntValue SEPARATION_CHUNKS;
    private static final ModConfigSpec.IntValue VILLAGER_WEIGHT;
    private static final ModConfigSpec.IntValue BANDIT_WEIGHT;
    private static final ModConfigSpec.IntValue ABANDONED_VILLAGER_WEIGHT;
    private static final ModConfigSpec.IntValue ABANDONED_BANDIT_WEIGHT;
    /** In percent. */
    private static final Map<Chance, ModConfigSpec.DoubleValue> CHANCES = new EnumMap<>(Chance.class);

    static {
        ModConfigSpec.Builder builder = new ModConfigSpec.Builder();
        Camps camps = ExtrasConfig.BUILT_IN.camps();
        builder.comment("Camps in every world whose serverconfig/" + ExtrasConfig.FILE + " has no camp numbers.")
                .push("camps");
        CAMP_SPAWN = row(builder, "campSpawn", "Camps in newly generated land, and maps that lead to them.")
                .define("campSpawn", true);
        SPACING_CHUNKS = row(builder, "campSpacingChunks",
                "At most one camp per area this many chunks wide. Only new chunks of a world opened after the change.")
                .worldRestart().defineInRange("campSpacingChunks", camps.spacing(), 1, 4096);
        SEPARATION_CHUNKS = row(builder, "campSeparationChunks",
                "Two camps are more than this many chunks apart. A number above the spacing minus 1 counts as that.")
                .worldRestart().defineInRange("campSeparationChunks", camps.separation(), 0, 4095);
        VILLAGER_WEIGHT = weight(builder, "villagerCampWeight", camps.villager());
        BANDIT_WEIGHT = weight(builder, "banditCampWeight", camps.bandit());
        ABANDONED_VILLAGER_WEIGHT = weight(builder, "abandonedVillagerCampWeight", camps.abandonedVillager());
        ABANDONED_BANDIT_WEIGHT = weight(builder, "abandonedBanditCampWeight", camps.abandonedBandit());
        builder.pop();
        builder.comment("Finds in every world whose serverconfig/" + ExtrasConfig.FILE + " has no chance of its own for them, "
                + "in percent per chest. The outpost's six share one draw: what goes past 100 together is cut from the last.")
                .push("loot");
        for (Chance chance : Chance.values()) {
            double percent = BigDecimal.valueOf(chance.defaultChance).movePointRight(2).doubleValue();
            CHANCES.put(chance, row(builder, chance.setting,
                    chance == Chance.CAMP_BEAR ? "Villager camp chests." : "Only while camps are off.")
                    .defineInRange(chance.setting, percent, 0.0D, 100.0D));
        }
        builder.pop();
        SPEC = builder.build();
    }

    private ExtrasDefaults() {}

    private static ModConfigSpec.Builder row(ModConfigSpec.Builder builder, String key, String comment) {
        return builder.comment(comment).translation(ExtrasAddon.MOD_ID + ".configuration." + key);
    }

    private static ModConfigSpec.IntValue weight(ModConfigSpec.Builder builder, String key, int byDefault) {
        return row(builder, key, "How often a camp is of this kind, against the other three weights.")
                .worldRestart().defineInRange(key, byDefault, 1, 100);
    }

    /** Read past the settings' cache, which keeps the first world's camps until the game closes. */
    static ExtrasConfig current() {
        EnumSet<Feature> enabled = EnumSet.allOf(Feature.class);
        if (!CAMP_SPAWN.getRaw()) {
            enabled.remove(Feature.CAMP);
        }
        int spacing = SPACING_CHUNKS.getRaw();
        Camps camps = new Camps(spacing, Math.min(SEPARATION_CHUNKS.getRaw(), spacing - 1), VILLAGER_WEIGHT.getRaw(),
                BANDIT_WEIGHT.getRaw(), ABANDONED_VILLAGER_WEIGHT.getRaw(), ABANDONED_BANDIT_WEIGHT.getRaw());
        Map<Chance, Double> chances = new EnumMap<>(Chance.class);
        CHANCES.forEach((chance, percent) -> chances.put(chance,
                BigDecimal.valueOf(percent.getRaw()).movePointLeft(2).doubleValue()));
        return new ExtrasConfig(enabled, camps, ExtrasConfig.chances(Config.inMemory(), chances), true);
    }

    /** The screen's save, or an edited file. */
    static void changed(ModConfigEvent.Reloading event) {
        if (event.getConfig().getSpec() == SPEC) {
            FeatureState.settingsChanged();
        }
    }
}
