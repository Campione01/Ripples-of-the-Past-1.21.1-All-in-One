package rotp.addons.sugarmountain;

import java.util.Optional;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import net.minecraft.core.BlockPos;
import net.minecraft.core.QuartPos;
import net.minecraft.core.Vec3i;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureType;
import net.minecraft.world.level.levelgen.structure.TemplateStructurePiece;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceSerializationContext;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceType;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadType;
import net.minecraft.world.level.levelgen.structure.placement.StructurePlacementType;
import net.minecraft.world.level.levelgen.structure.templatesystem.LiquidSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;
import net.minecraft.world.level.material.PushReaction;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/** A hollow, south-facing tree. The entire pool, guardian ledge and fruit sockets fit in its start chunk. */
public final class GreatTree extends Structure {
    private static final String MOD = SugarMountainAddon.MOD_ID;
    static final ResourceLocation TEMPLATE = ResourceLocation.fromNamespaceAndPath(MOD, "great_tree");
    private static final MapCodec<GreatTree> CODEC = simpleCodec(GreatTree::new);
    private static final DeferredRegister<Block> BLOCKS = DeferredRegister.create(Registries.BLOCK, MOD);
    public static final DeferredHolder<Block, SpringBlock> SPRING = BLOCKS.register("spring",
            () -> new SpringBlock(BlockBehaviour.Properties.of().noCollission().noOcclusion()
                    .strength(-1.0F, 3600000.0F).noLootTable().pushReaction(PushReaction.BLOCK)));
    static final DeferredHolder<Block, GreatTreeFruitBlock> FRUIT = BLOCKS.register("wooden_fruit",
            () -> new GreatTreeFruitBlock(BlockBehaviour.Properties.ofFullCopy(Blocks.SPRUCE_WOOD)
                    .noLootTable().pushReaction(PushReaction.BLOCK)));
    private static final DeferredRegister<StructureType<?>> TYPES = DeferredRegister.create(Registries.STRUCTURE_TYPE, MOD);
    private static final DeferredRegister<StructurePieceType> PIECES = DeferredRegister.create(Registries.STRUCTURE_PIECE, MOD);
    private static final DeferredRegister<StructurePlacementType<?>> PLACEMENTS =
            DeferredRegister.create(Registries.STRUCTURE_PLACEMENT, MOD);
    private static final DeferredHolder<StructureType<?>, StructureType<GreatTree>> TREE =
            TYPES.register("great_tree", () -> () -> CODEC);
    private static final DeferredHolder<StructurePieceType, StructurePieceType> PIECE =
            PIECES.register("great_tree", () -> (StructurePieceType) Piece::new);
    private static final DeferredHolder<StructurePlacementType<?>, StructurePlacementType<Spread>> SPREAD =
            PLACEMENTS.register("great_tree", () -> () -> Spread.CODEC);

    // about one tree per 23,000 x 23,000 blocks of vanilla land, none measured nearer than 2,900 to the next
    private static final int DEFAULT_SPACING = 192;
    private static final ModConfigSpec CONFIG;
    static final ModConfigSpec.IntValue SPACING;
    static {
        ModConfigSpec.Builder builder = new ModConfigSpec.Builder();
        SPACING = builder.comment("Chunks per side of a Great Tree candidate region. Only new terrain after restart.")
                .translation(MOD + ".configuration.greatTreeSpacingChunks").worldRestart()
                .defineInRange("greatTreeSpacingChunks", DEFAULT_SPACING, 16, 4096);
        CONFIG = builder.build();
    }

    public static void register(IEventBus bus, ModContainer container) {
        BLOCKS.register(bus);
        TYPES.register(bus);
        PIECES.register(bus);
        PLACEMENTS.register(bus);
        container.registerConfig(ModConfig.Type.COMMON, CONFIG);
    }

    private GreatTree(StructureSettings settings) {
        super(settings);
    }

    public static BlockPos source(BlockPos trunk) {
        return trunk.south(7);
    }

    @Override
    public StructureType<?> type() {
        return TREE.get();
    }

    private static int ground(GenerationContext context, int x, int z) {
        return context.chunkGenerator().getFirstOccupiedHeight(x, z, Heightmap.Types.OCEAN_FLOOR_WG,
                context.heightAccessor(), context.randomState());
    }

    @Override
    protected Optional<GenerationStub> findGenerationPoint(GenerationContext context) {
        int x = context.chunkPos().getMiddleBlockX();
        int z = context.chunkPos().getMinBlockZ() + 5;
        int sea = context.chunkGenerator().getSeaLevel();
        if (!context.validBiome().test(context.biomeSource().getNoiseBiome(QuartPos.fromBlock(x),
                QuartPos.fromBlock(sea), QuartPos.fromBlock(z), context.randomState().sampler()))) {
            return Optional.empty();
        }
        int y = ground(context, x, z);
        if (y < sea || y + 36 >= context.heightAccessor().getMaxBuildHeight()) {
            return Optional.empty();
        }
        // Reject steep slopes and flooded banks before creating a locatable start.
        for (int dx : new int[] {-5, 5}) {
            for (int dz : new int[] {-5, 10}) {
                int corner = ground(context, x + dx, z + dz);
                if (corner < sea || Math.abs(corner - y) > 2) {
                    return Optional.empty();
                }
            }
        }
        BlockPos trunk = new BlockPos(x, y, z);
        return Optional.of(new GenerationStub(trunk,
                builder -> builder.addPiece(new Piece(context.structureTemplateManager(), trunk))));
    }

    /** Snapshot the common config when decoding the structure set, never on a generation worker. */
    private static final class Spread extends RandomSpreadStructurePlacement {
        private static final MapCodec<Spread> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
                Codec.INT.fieldOf("salt").forGetter(Spread::treeSalt)).apply(instance, Spread::new));

        private Spread(int salt) {
            // raw: get() keeps a world-restart value from the first world until the game closes
            this(salt, CONFIG.isLoaded() ? SPACING.getRaw() : DEFAULT_SPACING);
        }

        private Spread(int salt, int spacing) {
            super(Vec3i.ZERO, FrequencyReductionMethod.DEFAULT, 1.0F, salt, Optional.empty(), spacing, spacing / 2,
                    RandomSpreadType.LINEAR);
        }

        private int treeSalt() {
            return salt();
        }

        @Override
        public StructurePlacementType<?> type() {
            return SPREAD.get();
        }
    }

    static final class Piece extends TemplateStructurePiece {
        // Template origin is three blocks below the ground and sixteen blocks north and west of the trunk.
        private static final BlockPos OFFSET = new BlockPos(16, 3, 16);

        Piece(StructureTemplateManager manager, BlockPos trunk) {
            super(PIECE.get(), 0, manager, TEMPLATE, TEMPLATE.toString(), settings(), trunk.subtract(OFFSET));
        }

        private Piece(StructurePieceSerializationContext context, CompoundTag tag) {
            super(PIECE.get(), tag, context.structureTemplateManager(), ignored -> settings());
        }

        private static StructurePlaceSettings settings() {
            return new StructurePlaceSettings().setKnownShape(true).setIgnoreEntities(true)
                    .setLiquidSettings(LiquidSettings.IGNORE_WATERLOGGING);
        }

        @Override
        protected void handleDataMarker(String marker, BlockPos pos, ServerLevelAccessor level,
                RandomSource random, BoundingBox box) {}

        @Override
        public void postProcess(WorldGenLevel level, StructureManager structures, ChunkGenerator generator,
                RandomSource random, BoundingBox box, ChunkPos chunk, BlockPos pivot) {
            // Different chunks may be placed concurrently. Never mutate the shared piece's placement settings.
            if (template.placeInWorld(level, templatePosition, pivot, settings().setBoundingBox(box),
                    random, Block.UPDATE_CLIENTS)) {
                BlockPos spring = source(templatePosition.offset(OFFSET));
                if (box.isInside(spring) && level.getBlockState(spring).is(SPRING.get())) {
                    level.scheduleTick(spring, SPRING.get(), 20);
                }
            }
        }
    }
}
