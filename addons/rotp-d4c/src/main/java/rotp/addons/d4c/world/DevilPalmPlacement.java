package rotp.addons.d4c.world;

import java.util.Optional;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import rotp.addons.d4c.D4CAddon;
import rotp.addons.d4c.D4CConfig;

import net.minecraft.core.Vec3i;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadType;
import net.minecraft.world.level.levelgen.structure.placement.StructurePlacementType;

/**
 * Where natural Devil's Palms may start: vanilla random spread, one candidate per cell of {@link #cellSpacing} chunks,
 * with the values from the D4C config instead of the datapack. Candidates two or more cells apart are always more than
 * the configured separation apart ({@code cellSpacing + cellSeparation = separation}); between neighbouring cells
 * {@link DevilPalmStructure} lets the earlier one win. The values are read once when the structure set is loaded,
 * before any worldgen thread runs, so worldgen only does the vanilla seed arithmetic for a chunk; a changed value takes
 * effect at the next start and for chunks generated from then on. {@code /locate} uses the same spread.
 */
public final class DevilPalmPlacement extends RandomSpreadStructurePlacement {
    public static final MapCodec<DevilPalmPlacement> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
                    Codec.INT.fieldOf("salt").forGetter(DevilPalmPlacement::palmSalt))
            .apply(instance, DevilPalmPlacement::new));

    public DevilPalmPlacement(int salt) {
        this(salt, cellSpacing(D4CConfig.palmSpacingChunks(), D4CConfig.palmSeparationChunks()),
                cellSeparation(D4CConfig.palmSpacingChunks(), D4CConfig.palmSeparationChunks()));
    }

    /** A placement with exactly this cell spacing and candidate separation (the latter below the former). */
    public DevilPalmPlacement(int salt, int cellSpacing, int cellSeparation) {
        super(Vec3i.ZERO, FrequencyReductionMethod.DEFAULT, 1.0F, salt, Optional.empty(), cellSpacing, cellSeparation,
                RandomSpreadType.LINEAR);
    }

    /** The cell side: the configured spacing, but more than half the separation. */
    public static int cellSpacing(int spacing, int separation) {
        return Math.max(spacing, separation / 2 + 1);
    }

    /** The candidates' separation inside the spread, so that two cells apart are more than {@code separation}. */
    public static int cellSeparation(int spacing, int separation) {
        return Math.max(0, separation - cellSpacing(spacing, separation));
    }

    public int palmSalt() {
        return salt();
    }

    @Override
    public StructurePlacementType<?> type() {
        return D4CAddon.DEVIL_PALM_PLACEMENT.get();
    }
}
