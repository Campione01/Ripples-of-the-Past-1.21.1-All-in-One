package rotp.addons.anubis.world;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.TemplateStructurePiece;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceSerializationContext;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;
import rotp.addons.anubis.AnubisAddon;

/** The building, from the structure file, with the air of its chamber. */
final class RuinPiece extends TemplateStructurePiece {
    static final ResourceLocation TEMPLATE = AnubisAddon.id("buried_ruin");
    private static final int FLOOR_PLATES_Y = -1;
    /** Below the floor there may be a cave. */
    private static final int FOOTING_AT_MOST_BLOCKS = 16;

    RuinPiece(StructureTemplateManager templates, RuinSite site) {
        super(WorldSetup.RUIN_PIECE.get(), 0, templates, TEMPLATE, TEMPLATE.toString(), settings(site.turn()),
                site.toWorld(0, FLOOR_PLATES_Y, 0));
    }

    RuinPiece(StructureTemplateManager templates, CompoundTag tag) {
        super(WorldSetup.RUIN_PIECE.get(), tag, templates, name -> settings(turnOf(tag)));
    }

    /** The shapes stand as they are in the file: asking the neighbours would let the sand fall that hangs over the chamber. */
    private static StructurePlaceSettings settings(Rotation turn) {
        return new StructurePlaceSettings().setRotation(turn).setKnownShape(true);
    }

    RuinSite site() {
        return new RuinSite(templatePosition.above(-FLOOR_PLATES_Y), getRotation());
    }

    @Override
    protected void addAdditionalSaveData(StructurePieceSerializationContext context, CompoundTag tag) {
        super.addAdditionalSaveData(context, tag);
        writeTurn(tag, getRotation());
    }

    static void writeTurn(CompoundTag tag, Rotation turn) {
        tag.putString("turn", turn.getSerializedName());
    }

    static Rotation turnOf(CompoundTag tag) {
        for (Rotation turn : Rotation.values()) {
            if (turn.getSerializedName().equals(tag.getString("turn"))) {
                return turn;
            }
        }
        throw new IllegalArgumentException("A ruin turned " + tag.getString("turn"));
    }

    @Override
    public void postProcess(WorldGenLevel level, StructureManager structures, ChunkGenerator generator, RandomSource random,
            BoundingBox box, ChunkPos chunk, BlockPos pivot) {
        super.postProcess(level, structures, generator, random, box, chunk, pivot);
        for (int x = 0; x < RuinSite.WIDTH_BLOCKS; x++) {
            for (int z = 0; z < RuinSite.LENGTH_BLOCKS; z++) {
                BlockPos below = site().toWorld(x, FLOOR_PLATES_Y - 1, z);
                for (int i = 0; i < FOOTING_AT_MOST_BLOCKS && box.isInside(below) && isReplaceableByStructures(level.getBlockState(below)); i++) {
                    level.setBlock(below, Blocks.SANDSTONE.defaultBlockState(), 2);
                    below = below.below();
                }
            }
        }
    }

    @Override
    protected void handleDataMarker(String name, BlockPos position, ServerLevelAccessor level, RandomSource random, BoundingBox box) {}
}
