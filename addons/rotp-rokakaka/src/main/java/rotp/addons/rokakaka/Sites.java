package rotp.addons.rokakaka;

import java.util.function.Supplier;

import com.mojang.serialization.Codec;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import net.minecraft.world.level.levelgen.structure.StructureType;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceType;
import net.minecraft.world.level.levelgen.structure.placement.StructurePlacementType;
import net.minecraft.world.level.storage.loot.LootTable;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.registries.DeferredRegister;

final class Sites {
    private static final DeferredRegister<StructureType<?>> TYPES =
            DeferredRegister.create(Registries.STRUCTURE_TYPE, RokakakaAddon.MOD_ID);
    private static final DeferredRegister<StructurePlacementType<?>> PLACEMENTS =
            DeferredRegister.create(Registries.STRUCTURE_PLACEMENT, RokakakaAddon.MOD_ID);
    private static final DeferredRegister<StructurePieceType> PIECES =
            DeferredRegister.create(Registries.STRUCTURE_PIECE, RokakakaAddon.MOD_ID);

    static final Supplier<StructureType<RokakakaStructure>> STRUCTURE =
            TYPES.register("site", () -> () -> RokakakaStructure.CODEC);
    static final Supplier<StructurePlacementType<SitePlacement>> PLACEMENT =
            PLACEMENTS.register("site", () -> () -> SitePlacement.CODEC);
    static final Supplier<StructurePieceType> PIECE = PIECES.register("site", () -> SitePiece::new);

    private Sites() {}

    static void register(IEventBus bus) {
        TYPES.register(bus);
        PLACEMENTS.register(bus);
        PIECES.register(bus);
        SiteLoot.register(bus);
        OverworldGeneratorGuard.register();
    }

    static void configure(ModConfigSpec.Builder builder) {
        builder.comment("Only the Overworld generates these sites. Placement changes affect new chunks "
                + "after a world restart. Distances are measured between starts of the same kind.")
                .push("worldgen");
        for (Kind kind : Kind.values()) {
            kind.configure(builder);
        }
        SiteLoot.configure(builder);
        builder.pop();
    }

    enum Kind implements StringRepresentable {
        WALL_EYES("morioh_wall_eyes", 140, 190, 10, "0.30 to 0.50", "0.3799"),
        GROVE("new_guinea_grove", 176, 160, 8, "0.20 to 0.40", "0.3379"),
        LAB("tg_hospital_field_lab", 84, 166, 8, "0.15 to 0.30", "0.1779");

        static final Codec<Kind> CODEC = StringRepresentable.fromEnum(Kind::values);
        final String path;
        final ResourceKey<Structure> structure;
        final ResourceKey<StructureSet> set;
        final ResourceKey<LootTable> loot;
        private final int defaultSpacing;
        private final int defaultSeparation;
        private final int defaultRadius;
        private final String densityTarget;
        private final String measuredDensity;
        ModConfigSpec.BooleanValue enabled;
        ModConfigSpec.IntValue spacing;
        ModConfigSpec.IntValue separation;
        ModConfigSpec.IntValue radius;

        Kind(String path, int spacing, int separation, int radius, String densityTarget, String measuredDensity) {
            this.path = path;
            this.structure = ResourceKey.create(Registries.STRUCTURE, RokakakaAddon.id(path));
            this.set = ResourceKey.create(Registries.STRUCTURE_SET, RokakakaAddon.id(path));
            this.loot = ResourceKey.create(Registries.LOOT_TABLE, RokakakaAddon.id("chests/" + path));
            this.defaultSpacing = spacing;
            this.defaultSeparation = separation;
            this.defaultRadius = radius;
            this.densityTarget = densityTarget;
            this.measuredDensity = measuredDensity;
        }

        @Override
        public String getSerializedName() {
            return path;
        }

        private void configure(ModConfigSpec.Builder builder) {
            builder.comment("Target density on vanilla terrain with defaults: " + densityTarget
                    + " per 10,000 by 10,000 blocks. Four-seed mean: " + measuredDensity
                    + " (Devil's Palm: 1.03).").push(path);
            enabled = builder.comment("Generate this site in new terrain.").worldRestart()
                    .define("enabled", true);
            spacing = builder.comment("Candidate cell width in chunks. Raised to at least half the separation plus one.")
                    .worldRestart().defineInRange("spacingChunks", defaultSpacing, 1, 4096);
            separation = builder.comment("Minimum separation in chunks. The earlier neighbouring cell wins ties.")
                    .worldRestart().defineInRange("separationChunks", defaultSeparation, 0, 4095);
            radius = builder.comment("Check the biome at all four corners this many blocks from the centre. "
                    + "Zero checks only the centre. Wall Eyes corners must be on land.")
                    .worldRestart().defineInRange("footprintRadius", defaultRadius, 0, 512);
            builder.pop();
        }
    }
}
