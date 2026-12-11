package rotp.addons.d4c.world;

import java.util.List;

import rotp.addons.d4c.D4CAddon;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.RandomizableContainer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.TemplateStructurePiece;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceSerializationContext;
import net.minecraft.world.level.levelgen.structure.templatesystem.BlockIgnoreProcessor;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;
import net.minecraft.world.level.storage.loot.LootTable;

/**
 * The natural Devil's Palm: the Finder's own template, centred on its start, air and structure blocks left out so the
 * ground is not carved. It writes only inside the box of the chunk being placed. Its first trapped chest (template
 * order) gets {@code rotp_d4c:chests/devil_palm}, which issues a part when the chest is first opened, on the server
 * thread.
 */
public final class DevilPalmPiece extends TemplateStructurePiece {
    public static final ResourceLocation TEMPLATE = D4CAddon.id("devil_palm");
    public static final ResourceKey<LootTable> LOOT =
            ResourceKey.create(Registries.LOOT_TABLE, D4CAddon.id("chests/devil_palm"));

    public DevilPalmPiece(StructureTemplateManager templates, BlockPos center) {
        super(D4CAddon.DEVIL_PALM_PIECE.get(), 0, templates, TEMPLATE, TEMPLATE.toString(), settings(),
                corner(templates.getOrCreate(TEMPLATE), center));
    }

    public DevilPalmPiece(StructurePieceSerializationContext context, CompoundTag tag) {
        super(D4CAddon.DEVIL_PALM_PIECE.get(), tag, context.structureTemplateManager(), id -> settings());
    }

    static StructurePlaceSettings settings() {
        return new StructurePlaceSettings()
                .setRotation(Rotation.NONE)
                .setMirror(Mirror.NONE)
                .addProcessor(BlockIgnoreProcessor.STRUCTURE_AND_AIR);
    }

    static BlockPos corner(StructureTemplate template, BlockPos center) {
        Vec3i size = template.getSize();
        return center.offset(-size.getX() / 2, 0, -size.getZ() / 2);
    }

    /** The chest that gets the part's loot table: the template's first trapped chest. */
    public BlockPos lootChest() {
        List<StructureTemplate.StructureBlockInfo> chests =
                template.filterBlocks(templatePosition, placeSettings, Blocks.TRAPPED_CHEST);
        return chests.isEmpty() ? null : chests.get(0).pos();
    }

    @Override
    protected void handleDataMarker(String name, BlockPos pos, ServerLevelAccessor level, RandomSource random,
            BoundingBox box) {}

    @Override
    public void postProcess(WorldGenLevel level, StructureManager structures, ChunkGenerator generator,
            RandomSource random, BoundingBox box, ChunkPos chunk, BlockPos pivot) {
        super.postProcess(level, structures, generator, random, box, chunk, pivot);
        BlockPos chest = lootChest();
        if (chest != null && box.isInside(chest)) {
            RandomizableContainer.setBlockEntityLootTable(level, random, chest, LOOT);
        }
    }
}
