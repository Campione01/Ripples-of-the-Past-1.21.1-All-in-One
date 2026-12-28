package rotp.addons.wired;

import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.Vec3;

/** Fixed-size map columns, in world X/Z order. No chunk requests, block entities or inventory data. */
public final class WiredViewTerrain {
    public static final int SIZE = 36;
    public static final int DEPTH = 6;
    private static final int STRIDE = Short.BYTES + DEPTH;
    private static final int MISSING = Short.MIN_VALUE;

    private final int minX;
    private final int minZ;
    private final byte[] columns = new byte[SIZE * SIZE * STRIDE];

    private WiredViewTerrain(int minX, int minZ) {
        this.minX = minX;
        this.minZ = minZ;
    }

    static int origin(double center) {
        return Mth.floor(center + 0.5) - SIZE / 2;
    }

    static WiredViewTerrain capture(ServerLevel level, Vec3 exit) {
        WiredViewTerrain terrain = new WiredViewTerrain(origin(exit.x), origin(exit.z));
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int z = 0; z < SIZE; z++) {
            int wz = terrain.minZ + z;
            LevelChunk chunk = null;
            for (int x = 0; x < SIZE; x++) {
                int wx = terrain.minX + x;
                if (x == 0 || (wx & 15) == 0) {
                    chunk = level.getChunkSource().getChunkNow(wx >> 4, wz >> 4);
                }
                int top = chunk == null ? MISSING : chunk.getHeight(Heightmap.Types.WORLD_SURFACE, wx, wz);
                int index = index(x, z);
                terrain.columns[index] = (byte) (top >> 8);
                terrain.columns[index + 1] = (byte) top;
                if (chunk == null) continue;
                for (int depth = 0; depth < DEPTH && top - depth >= level.getMinBuildHeight(); depth++) {
                    pos.set(wx, top - depth, wz);
                    MapColor color = chunk.getBlockState(pos).getMapColor(chunk, pos);
                    terrain.columns[index + 2 + depth] = (byte) color.id;
                }
            }
        }
        return terrain;
    }

    public int minX() {
        return minX;
    }

    public int minZ() {
        return minZ;
    }

    private static int index(int x, int z) {
        return (z * SIZE + x) * STRIDE;
    }

    private int top(int index) {
        return (columns[index] << 8) | (columns[index + 1] & 255);
    }

    /** Look through clear blocks, shade water by actual depth and give slopes a directional shadow. */
    public int color(int x, int z) {
        int index = index(x, z);
        int y = top(index);
        if (y == MISSING) return 0x243E57;
        int depth = 0;
        while (depth < DEPTH && columns[index + 2 + depth] == MapColor.NONE.id) depth++;
        if (depth == DEPTH) return 0x345775;
        int material = columns[index + 2 + depth] & 63;
        if (material == MapColor.WATER.id) {
            int bottom = depth + 1;
            while (bottom < DEPTH && columns[index + 2 + bottom] == material) bottom++;
            return 0x509EE2 - (bottom - depth) * 0x050808;
        }
        int north = z == 0 ? y : top(index - SIZE * STRIDE);
        int shade = north == MISSING || north == y ? 205 : north < y ? 231 : 165;
        int rgb = MapColor.byId(material).col;
        int r = ((rgb >> 16) * shade + 74 * (256 - shade)) >> 8;
        int g = (((rgb >> 8) & 255) * shade + 143 * (256 - shade)) >> 8;
        int b = ((rgb & 255) * shade + 212 * (256 - shade)) >> 8;
        return (r << 16) | (g << 8) | b;
    }

    void write(RegistryFriendlyByteBuf buffer) {
        buffer.writeInt(minX);
        buffer.writeInt(minZ);
        buffer.writeBytes(columns);
    }

    static WiredViewTerrain read(RegistryFriendlyByteBuf buffer) {
        WiredViewTerrain terrain = new WiredViewTerrain(buffer.readInt(), buffer.readInt());
        buffer.readBytes(terrain.columns);
        return terrain;
    }
}
