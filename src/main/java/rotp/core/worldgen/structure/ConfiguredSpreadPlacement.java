package rotp.core.worldgen.structure;

import java.util.Optional;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import rotp.core.api.world.StructureSpreadSettings;
import rotp.core.init.ModStructures;

import net.minecraft.core.Vec3i;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadType;
import net.minecraft.world.level.levelgen.structure.placement.StructurePlacementType;

/**
 * Vanilla's random spread with the spacing and separation of the settings ({@link StructureSpreadSettings}). They are read
 * once, while a world's structure sets load and before any of its chunks generate; generation threads read no setting.
 */
public final class ConfiguredSpreadPlacement extends RandomSpreadStructurePlacement {
    public static final MapCodec<ConfiguredSpreadPlacement> CODEC = RecordCodecBuilder.mapCodec(instance -> placementCodec(instance)
            .and(instance.group(
                    Numbers.CODEC.forGetter(placement -> new Numbers(placement.spacing(), placement.separation(), placement.spreadType())),
                    ResourceLocation.CODEC.fieldOf("settings").forGetter(placement -> placement.settings)))
            .apply(instance, ConfiguredSpreadPlacement::load));

    private final ResourceLocation settings;

    private ConfiguredSpreadPlacement(Vec3i locateOffset, FrequencyReductionMethod frequencyReduction, float frequency, int salt,
            Optional<ExclusionZone> exclusionZone, StructureSpreadSettings.Spread spread, RandomSpreadType type, ResourceLocation settings) {
        super(locateOffset, frequencyReduction, frequency, salt, exclusionZone, spread.spacing(), spread.separation(), type);
        this.settings = settings;
    }

    private static ConfiguredSpreadPlacement load(Vec3i locateOffset, FrequencyReductionMethod frequencyReduction, float frequency, int salt,
            Optional<ExclusionZone> exclusionZone, Numbers file, ResourceLocation settings) {
        return new ConfiguredSpreadPlacement(locateOffset, frequencyReduction, frequency, salt, exclusionZone,
                StructureSpreadSettings.resolve(settings, file.spacing(), file.separation()), file.type(), settings);
    }

    @Override
    public StructurePlacementType<?> type() {
        return ModStructures.CONFIGURED_SPREAD.get();
    }

    // the fields of vanilla's random_spread; a record codec has no room for them beside the shared five and the settings
    private record Numbers(int spacing, int separation, RandomSpreadType type) {
        private static final MapCodec<Numbers> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
                Codec.intRange(0, StructureSpreadSettings.MAX_SPACING).fieldOf("spacing").forGetter(Numbers::spacing),
                Codec.intRange(0, StructureSpreadSettings.MAX_SPACING).fieldOf("separation").forGetter(Numbers::separation),
                RandomSpreadType.CODEC.optionalFieldOf("spread_type", RandomSpreadType.LINEAR).forGetter(Numbers::type))
                .apply(instance, Numbers::new));
    }
}
