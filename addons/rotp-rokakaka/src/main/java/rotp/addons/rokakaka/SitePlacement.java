package rotp.addons.rokakaka;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadType;
import net.minecraft.world.level.levelgen.structure.placement.StructurePlacementType;

/**
 * Snapshot the common config when the structure set loads, before generation starts. Raw values: get() keeps those
 * that wait for the world to be reopened from the first world until the game closes.
 */
final class SitePlacement extends RandomSpreadStructurePlacement {
    static final MapCodec<SitePlacement> CODEC = RecordCodecBuilder.mapCodec(builder -> builder.group(
            Sites.Kind.CODEC.fieldOf("site").forGetter(value -> value.kind),
            Codec.INT.fieldOf("salt").forGetter(value -> value.salt())
    ).apply(builder, SitePlacement::new));

    final Sites.Kind kind;
    final boolean enabled;
    final int footprint;
    final int minimum;
    final double extraFruitChance;

    private SitePlacement(Sites.Kind kind, int salt) {
        this(kind, salt, kind.spacing.getRaw(), kind.separation.getRaw());
    }

    SitePlacement(Sites.Kind kind, int salt, int spacing, int separation) {
        super(cellSpacing(spacing, separation), Math.max(0, separation - cellSpacing(spacing, separation)),
                RandomSpreadType.LINEAR, salt);
        this.kind = kind;
        this.enabled = kind.enabled.getRaw();
        this.footprint = kind.radius.getRaw();
        this.minimum = separation;
        this.extraFruitChance = SiteLoot.extraFruitChance.getRaw();
    }

    static int cellSpacing(int spacing, int separation) {
        return Math.max(spacing, separation / 2 + 1);
    }

    ChunkPos candidate(long seed, int cellX, int cellZ) {
        return getPotentialStructureChunk(seed, cellX * spacing(), cellZ * spacing());
    }

    @Override
    public StructurePlacementType<?> type() {
        return Sites.PLACEMENT.get();
    }
}
