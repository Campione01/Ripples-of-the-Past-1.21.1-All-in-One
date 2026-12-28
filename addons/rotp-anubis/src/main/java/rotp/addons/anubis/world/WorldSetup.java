package rotp.addons.anubis.world;

import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.levelgen.structure.StructureType;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceType;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModLoadingContext;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import rotp.addons.anubis.AnubisAddon;
import rotp.core.api.trade.ContextualVillagerTrades;
import rotp.core.api.world.StructureSpreadSettings;

/** Lane ruin: the place in the desert where it is found, and the map that leads there. */
public final class WorldSetup {
    private static final DeferredRegister<StructureType<?>> STRUCTURES =
            DeferredRegister.create(Registries.STRUCTURE_TYPE, AnubisAddon.MOD_ID);
    private static final DeferredRegister<StructurePieceType> PIECES =
            DeferredRegister.create(Registries.STRUCTURE_PIECE, AnubisAddon.MOD_ID);

    static final DeferredHolder<StructureType<?>, StructureType<RuinStructure>> RUIN =
            STRUCTURES.register("buried_ruin", () -> () -> RuinStructure.CODEC);
    static final DeferredHolder<StructurePieceType, StructurePieceType> RUIN_PIECE =
            PIECES.register("buried_ruin", () -> (StructurePieceType.StructureTemplateType) RuinPiece::new);
    static final DeferredHolder<StructurePieceType, StructurePieceType> RUIN_DUNES =
            PIECES.register("buried_ruin_dunes", () -> (StructurePieceType.ContextlessType) RuinDunes::new);

    private WorldSetup() {}

    public static void register(IEventBus modBus) {
        STRUCTURES.register(modBus);
        PIECES.register(modBus);
        ModLoadingContext.get().getActiveContainer().registerConfig(ModConfig.Type.COMMON, RuinConfig.SPEC);
        StructureSpreadSettings.register(AnubisAddon.id("buried_ruin"), RuinConfig.SPACING_CHUNKS, RuinConfig.SEPARATION_CHUNKS);
        ContextualVillagerTrades.register(RuinMapTrade.ID, RuinMapTrade.ID, new RuinMapTrade(ServerLevel::findNearestMapStructure));
    }
}
