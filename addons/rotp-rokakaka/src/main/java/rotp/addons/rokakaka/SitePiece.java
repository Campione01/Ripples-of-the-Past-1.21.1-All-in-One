package rotp.addons.rokakaka;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LadderBlock;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceSerializationContext;

/** The entire layout fits in its start chunk, including every blessed block. */
final class SitePiece extends StructurePiece {
    static final int HEIGHT = 6;
    private final Sites.Kind kind;
    private final double extraFruitChance;
    private boolean placed;

    SitePiece(Sites.Kind kind, BlockPos center, double extraFruitChance) {
        super(Sites.PIECE.get(), 0, bounds(kind, center));
        this.kind = kind;
        this.extraFruitChance = extraFruitChance;
        setOrientation(null);
    }

    SitePiece(StructurePieceSerializationContext context, CompoundTag tag) {
        super(Sites.PIECE.get(), tag);
        kind = Sites.Kind.valueOf(tag.getString("Site"));
        extraFruitChance = tag.getDouble("ExtraFruitChance");
        placed = tag.getBoolean("Placed");
    }

    @Override
    protected void addAdditionalSaveData(StructurePieceSerializationContext context, CompoundTag tag) {
        tag.putString("Site", kind.name());
        tag.putDouble("ExtraFruitChance", extraFruitChance);
        tag.putBoolean("Placed", placed);
    }

    static int depth(Sites.Kind kind) {
        return kind == Sites.Kind.WALL_EYES ? 6 : 1;
    }

    private static BoundingBox bounds(Sites.Kind kind, BlockPos center) {
        int r = kind == Sites.Kind.WALL_EYES ? 7 : 5;
        return BoundingBox.fromCorners(center.offset(-r, -depth(kind), -r), center.offset(r, HEIGHT, r));
    }

    private BlockPos center() {
        return new BlockPos(boundingBox.getCenter().getX(), boundingBox.maxY() - HEIGHT, boundingBox.getCenter().getZ());
    }

    BlockPos supplies() {
        return switch (kind) {
            case WALL_EYES -> center().offset(4, 1, -5);
            case GROVE -> center().offset(-3, 1, -2);
            case LAB -> center().offset(2, 1, -3);
        };
    }

    @Override
    public void postProcess(WorldGenLevel level, StructureManager manager, ChunkGenerator generator,
            RandomSource random, BoundingBox clip, ChunkPos chunk, BlockPos pivot) {
        BlockPos center = center();
        if (placed || !clip.isInside(center)) {
            return;
        }
        placed = true;
        Layout layout = new Layout(level, clip, center);
        switch (kind) {
            case WALL_EYES -> layout.orchard();
            case GROVE -> layout.grove(random.nextDouble() < extraFruitChance ? 2 : 1);
            case LAB -> layout.lab();
        }
        createChest(level, clip, random, supplies(), kind.loot, Blocks.CHEST.defaultBlockState());
    }

    private final class Layout {
        private final WorldGenLevel level;
        private final BoundingBox clip;
        private final BlockPos origin;

        Layout(WorldGenLevel level, BoundingBox clip, BlockPos origin) {
            this.level = level;
            this.clip = clip;
            this.origin = origin;
        }

        private void put(int x, int y, int z, Block block) {
            put(x, y, z, block.defaultBlockState());
        }

        private void put(int x, int y, int z, BlockState state) {
            placeBlock(level, state, origin.getX() + x, origin.getY() + y, origin.getZ() + z, clip);
        }

        private void base(int radius, Block top, Block foundation) {
            for (int x = -radius; x <= radius; x++) {
                for (int z = -radius; z <= radius; z++) {
                    fillColumnDown(level, foundation.defaultBlockState(), origin.getX() + x, origin.getY() - 1,
                            origin.getZ() + z, clip);
                    put(x, 0, z, top);
                    for (int y = 1; y <= HEIGHT; y++) {
                        put(x, y, z, Blocks.AIR);
                    }
                }
            }
        }

        private void orchard() {
            base(7, Blocks.GRASS_BLOCK, Blocks.DIRT);
            for (int n = -7; n <= 7; n++) {
                put(-7, 1, n, Blocks.STONE_BRICKS);
                put(7, 1, n, Blocks.STONE_BRICKS);
                put(n, 1, -7, Blocks.STONE_BRICKS);
                if (Math.abs(n) > 1) put(n, 1, 7, Blocks.STONE_BRICKS);
            }
            for (int x = -2; x <= 2; x++) {
                for (int z = -2; z <= 2; z++) {
                    String soil = x == 0 && z == 0 ? "wall_eyes_burial_soil" : "wall_eyes_soil";
                    put(x, -1, z, Plants.bless(Content.block(soil).defaultBlockState()));
                    put(x, 0, z, Blocks.AIR);
                }
                for (int side : new int[]{-1, 1}) {
                    if (side == 1 && x == 0) continue;
                    for (int y = 1; y <= 4 - Math.abs(x); y++) {
                        put(x, y, side * 3, Content.block("wall_eyes_ridge"));
                    }
                }
            }
            tree(-5, -4, Blocks.CHERRY_LOG, Blocks.CHERRY_LEAVES);
            tree(-5, 3, Blocks.OAK_LOG, Blocks.OAK_LEAVES);
            tree(-2, 5, Blocks.CHERRY_LOG, Blocks.CHERRY_LEAVES);
            tree(4, 5, Blocks.SPRUCE_LOG, Blocks.SPRUCE_LEAVES);
            for (int x = 2; x <= 6; x++) {
                for (int z = -6; z <= -3; z++) {
                    put(x, 4, z, Blocks.SPRUCE_PLANKS);
                    if (x == 2 || x == 6 || z == -6 || z == -3 && x != 4) {
                        for (int y = 1; y <= 3; y++) put(x, y, z, Blocks.OAK_PLANKS);
                    }
                }
            }
            vault();
        }

        private void tree(int x, int z, Block trunk, Block leaves) {
            for (int y = 1; y <= 3; y++) put(x, y, z, trunk);
            BlockState crown = leaves.defaultBlockState().setValue(LeavesBlock.PERSISTENT, true);
            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) put(x + dx, 4, z + dz, crown);
            }
            put(x, 5, z, crown);
        }

        private void vault() {
            // Centre the recessed basin on the shrine, with an unobstructed ladder to the spruce trapdoor.
            for (int x = 0; x <= 6; x++) {
                for (int z = 1; z <= 7; z++) {
                    boolean edge = x == 0 || x == 6 || z == 1 || z == 7;
                    boolean basin = Math.abs(x - 3) <= 1 && Math.abs(z - 4) <= 1;
                    put(x, -6, z, Blocks.DEEPSLATE_TILES);
                    for (int y = -5; y <= -2; y++) {
                        put(x, y, z, edge || y == -2 || y == -5 && !basin ? Blocks.DEEPSLATE_BRICKS : Blocks.AIR);
                    }
                }
            }
            put(3, -5, 4, Content.block("higashikata_shrine_stone"));
            put(3, -2, 4, Blocks.SHROOMLIGHT);
            put(6, -1, 4, Blocks.DEEPSLATE_BRICKS);
            for (int y = -4; y < 0; y++) {
                put(5, y, 4, Blocks.LADDER.defaultBlockState().setValue(LadderBlock.FACING, Direction.WEST));
            }
            put(5, 0, 4, Blocks.SPRUCE_TRAPDOOR.defaultBlockState()
                    .setValue(TrapDoorBlock.HALF, Half.TOP).setValue(TrapDoorBlock.FACING, Direction.WEST));
        }

        private void grove(int fruits) {
            base(5, Blocks.MOSS_BLOCK, Blocks.DIRT);
            for (int x = -5; x <= 5; x++) {
                for (int z = -5; z <= 5; z++) {
                    if (Math.max(Math.abs(x), Math.abs(z)) == 5 && (z != 5 || Math.abs(x) > 1)) {
                        put(x, 1, z, Blocks.MOSSY_COBBLESTONE);
                        if ((x + z) % 3 != 0) put(x, 2, z, Blocks.MOSSY_COBBLESTONE);
                    }
                }
            }
            put(3, 1, -3, Blocks.FERN);
            put(-3, 1, 2, Blocks.FERN);
            put(0, 1, 0, Plants.ripeTree(Content.block("rokakaka_tree_lower").defaultBlockState(), fruits));
            put(0, 2, 0, Plants.ripeTree(Content.block("rokakaka_tree_upper").defaultBlockState(), fruits));
        }

        private void lab() {
            base(5, Blocks.POLISHED_DIORITE, Blocks.STONE_BRICKS);
            for (int x = -4; x <= 4; x++) {
                for (int z = -4; z <= 4; z++) {
                    put(x, 5, z, Blocks.SMOOTH_STONE);
                    if (Math.abs(x) == 4 || Math.abs(z) == 4) {
                        for (int y = 1; y <= 4; y++) {
                            if (z == 4 && x == 0 && y <= 2) continue;
                            put(x, y, z, y == 3 ? Blocks.GLASS : Blocks.STONE_BRICKS);
                        }
                    }
                }
            }
            for (int x = -3; x <= -1; x++) {
                put(x, 1, -3, Blocks.CHISELED_QUARTZ_BLOCK);
                put(x, 1, 0, Blocks.QUARTZ_BLOCK);
                put(x, 2, 0, Blocks.GLASS);
            }
            put(-2, 2, -3, Blocks.BREWING_STAND);
            put(0, 5, 0, Blocks.SEA_LANTERN);
        }
    }
}
