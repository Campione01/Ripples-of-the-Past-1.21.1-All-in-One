package rotp.addons.twoh.client.overwrite.fx;

import java.util.Arrays;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import rotp.addons.twoh.client.canonfx.overwrite.lasting.RealPlace;

/**
 * An aimed time-flow area before it is written (rotp_twoh:time_flow_landing): the square of chunks it would cover, its
 * edge on the ground along the chunk boundary itself (the field is the chunks, so the line is where the field ends, not a
 * circle), stepping up and down with the terrain, and a frame on the block aimed at; {@link RealPlace} says how the line
 * looks, in either style. Only the part of the edge near him is kept, read from the client's height map a slice a tick (the
 * leaves of a tree skipped, so the line stays on the ground under it); a column whose chunk this client has not loaded is
 * left out. Nothing here keeps the level. Render thread only.
 */
final class AreaLineFx implements RealPlace.Source {
    /** A column not read yet, or whose chunk this client does not have. */
    private static final int NO_GROUND = Integer.MIN_VALUE;
    private static final int READ_PER_TICK = 1024;
    private static final int RENEW_PER_TICK = 256;
    private static final float LIFT = 0.02F;
    /** Of the line's light while he only aims; whole once he writes. */
    private static final float AIMED_LINE = 0.7F;
    private static final int LONGEST_STRETCH_BLOCKS = 16;

    private boolean shown;
    private boolean pinned;
    /** The square in blocks: x0 and z0 its first blocks, x1 and z1 just past its last. */
    private int x0;
    private int z0;
    private int x1;
    private int z1;
    private int hitX;
    private int hitY;
    private int hitZ;
    /** Per edge (north, east, south, west): the first and the end of its kept stretch, and where it starts in heights. */
    private final int[] from = new int[4];
    private final int[] to = new int[4];
    private final int[] start = new int[5];
    private int[] heights = new int[0];
    private int read;
    private int renew;
    /** The block around which the edge is kept; moved when he goes a chunk away from it. */
    private int keptX = Integer.MIN_VALUE;
    private int keptZ = Integer.MIN_VALUE;
    private int keptReach;
    private final BlockPos.MutableBlockPos probe = new BlockPos.MutableBlockPos();

    AreaLineFx() {
        RealPlace.INSTANCE.from(this);
    }

    /** Shows (or moves) the square {@code radius} chunks around the centre chunk, the block aimed at, chosen or not. */
    void show(int centreX, int centreZ, int radius, int hitX, int hitY, int hitZ, boolean pinned) {
        int nx0 = TimeVisualMath.areaFirstBlock(centreX, radius), nx1 = TimeVisualMath.areaEndBlock(centreX, radius);
        int nz0 = TimeVisualMath.areaFirstBlock(centreZ, radius), nz1 = TimeVisualMath.areaEndBlock(centreZ, radius);
        if (!shown || nx0 != x0 || nx1 != x1 || nz0 != z0 || nz1 != z1) {
            x0 = nx0;
            x1 = nx1;
            z0 = nz0;
            z1 = nz1;
            keptX = Integer.MIN_VALUE;
        }
        shown = true;
        this.pinned = pinned;
        this.hitX = hitX;
        this.hitY = hitY;
        this.hitZ = hitZ;
    }

    void hide() {
        shown = false;
        pinned = false;
        keptX = Integer.MIN_VALUE;
    }

    @Override
    public boolean shown() {
        return shown;
    }

    // ---------------------------------------------------------------------------------------------- the ground
    /** Edge {@code e}'s column {@code at} along it: x, or z for the east and west edges. */
    private int columnX(int e, int at) {
        return switch (e) {
            case 1 -> x1 - 1;
            case 3 -> x0;
            default -> at;
        };
    }

    private int columnZ(int e, int at) {
        return switch (e) {
            case 0 -> z0;
            case 2 -> z1 - 1;
            default -> at;
        };
    }

    /** Keeps the stretch of each edge within {@code reach} blocks of his column, read anew. */
    private void keep(int px, int pz, int reach) {
        keptX = px;
        keptZ = pz;
        keptReach = reach;
        int total = 0;
        for (int e = 0; e < 4; e++) {
            boolean alongX = e == 0 || e == 2;
            int lo = alongX ? x0 : z0, hi = alongX ? x1 : z1, centre = alongX ? px : pz;
            int fixed = alongX ? columnZ(e, 0) : columnX(e, 0);
            int across = alongX ? pz : px;
            // an edge farther off than the reach across is not kept at all
            boolean near = Math.abs((long) fixed - across) <= reach;
            from[e] = near ? (int) Math.max(lo, (long) centre - reach) : 0;
            to[e] = near ? (int) Math.min(hi, (long) centre + reach) : 0;
            if (to[e] < from[e]) {
                to[e] = from[e];
            }
            start[e] = total;
            total += to[e] - from[e];
        }
        start[4] = total;
        if (heights.length < total) {
            heights = new int[Math.max(total, heights.length * 2)];
        }
        Arrays.fill(heights, 0, total, NO_GROUND);
        read = 0;
        renew = 0;
    }

    void tick(ClientLevel level) {
        if (!shown) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        Vec3 eye = mc.gameRenderer.getMainCamera().getPosition();
        int px = (int) Math.floor(eye.x), pz = (int) Math.floor(eye.z);
        int reach = (mc.options.getEffectiveRenderDistance() + 1) * 16;
        if (keptX == Integer.MIN_VALUE || reach != keptReach || Math.abs(px - keptX) > 16 || Math.abs(pz - keptZ) > 16) {
            keep(px, pz, reach);
        }
        int total = start[4];
        if (read < total) {
            int end = Math.min(total, read + READ_PER_TICK);
            for (int i = read; i < end; i++) {
                heights[i] = groundOf(level, i);
            }
            read = end;
        }
        else if (total > 0) {
            for (int n = 0; n < RENEW_PER_TICK && n < total; n++) {
                heights[renew] = groundOf(level, renew);
                renew = (renew + 1) % total;
            }
        }
    }

    private int groundOf(ClientLevel level, int i) {
        int e = edgeOf(i);
        int at = from[e] + i - start[e];
        return ground(level, columnX(e, at), columnZ(e, at));
    }

    private int edgeOf(int i) {
        return i < start[1] ? 0 : i < start[2] ? 1 : i < start[3] ? 2 : 3;
    }

    /** The first free height above the ground of a column, under any leaves; NO_GROUND where the chunk is not here. */
    private int ground(ClientLevel level, int x, int z) {
        // ClientLevel.hasChunk is always true; the chunk cache knows which chunks this client really has
        if (level.getChunkSource().getChunk(x >> 4, z >> 4, ChunkStatus.FULL, false) == null) {
            return NO_GROUND;
        }
        int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z);
        int floor = level.getMinBuildHeight();
        for (int k = 0; k < 48 && top > floor; k++) {
            BlockState state = level.getBlockState(probe.set(x, top - 1, z));
            if (!state.isAir() && !state.is(BlockTags.LEAVES)) {
                return top;
            }
            top--;
        }
        // a void column, or no ground within the search: nothing to draw on
        return NO_GROUND;
    }

    // ---------------------------------------------------------------------------------------------- what is to be seen
    /** The edge along the ground and up its steps, and the frame round the block aimed at; fainter until he writes. */
    @Override
    public void trace(RealPlace.Border border) {
        if (!shown || keptX == Integer.MIN_VALUE) {
            return;
        }
        float much = pinned ? 1F : AIMED_LINE;
        for (int e = 0; e < 4; e++) {
            boolean alongX = e == 0 || e == 2;
            Direction.Axis across = alongX ? Direction.Axis.Z : Direction.Axis.X;
            double line = switch (e) {
                case 0 -> z0;
                case 1 -> x1;
                case 2 -> z1;
                default -> x0;
            };
            int i = start[e];
            while (i < start[e + 1]) {
                int h = heights[i], first = i;
                // level ground is one stretch, but none so long that its ends know nothing of its middle's distance
                do {
                    i++;
                } while (i < start[e + 1] && heights[i] == h && i - first < LONGEST_STRETCH_BLOCKS);
                if (h == NO_GROUND) {
                    continue;
                }
                double a = from[e] + first - start[e], b = from[e] + i - start[e];
                border.stretch(alongX ? a : line, h, alongX ? line : a, alongX ? b : line, h, alongX ? line : b, (float) (a - from[e]),
                        across, much);
                if (i < start[e + 1] && heights[i] != NO_GROUND && heights[i] != h) {
                    // up the face of the higher column, a little out into the lower one's air
                    double face = b + (h < heights[i] ? -LIFT : LIFT);
                    border.stretch(alongX ? face : line, h, alongX ? line : face, alongX ? face : line, heights[i], alongX ? line : face,
                            (float) (b - from[e]), across, much);
                }
            }
        }
        double y = hitY + 1;
        border.stretch(hitX, y, hitZ, hitX + 1, y, hitZ, 0F, Direction.Axis.Z, much);
        border.stretch(hitX, y, hitZ + 1, hitX + 1, y, hitZ + 1, 2F, Direction.Axis.Z, much);
        border.stretch(hitX, y, hitZ, hitX, y, hitZ + 1, 4F, Direction.Axis.X, much);
        border.stretch(hitX + 1, y, hitZ, hitX + 1, y, hitZ + 1, 6F, Direction.Axis.X, much);
    }
}
