package rotp.addons.oasis.client;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import it.unimi.dsi.fastutil.ints.IntArrayFIFOQueue;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import rotp.addons.oasis.OasisConfig;
import rotp.addons.oasis.OasisSpec;
import rotp.addons.oasis.client.GroundPicture.Detail;
import rotp.addons.oasis.client.GroundWaves.Area;
import rotp.addons.oasis.client.GroundWaves.Source;
import rotp.addons.oasis.client.GroundWaves.Standing;
import rotp.addons.oasis.ground.DomainView;
import rotp.addons.oasis.ground.SoftGround;

/**
 * The ground of one domain on this client. It is far too large to be painted anew all at once, so it is painted tile by tile,
 * coarser and less often the further away, and only what is in the picture.
 */
final class DomainPicture {
    private static final int SIDE = OasisSpec.DOMAIN_SIDE_BLOCKS;
    private static final int TILE_BLOCKS = 5;
    private static final int LOOKED_AT_ANEW_TICKS = 20;
    private static final int CLIMBS_BLOCKS = 1;
    private static final int DROPS_BLOCKS = 3;
    private static final int NONE = Integer.MIN_VALUE;

    private static final double SEEN_WITHIN_BLOCKS = 48;
    private static final double FINE_WITHIN_BLOCKS = 8;
    private static final int FINE_ANEW_TICKS = 2;
    private static final int COARSE_ANEW_TICKS = 5;

    private static final double FRONT_BLOCKS_PER_TICK = 0.8;
    private static final double FRONT_STRENGTH = 1.5;
    private static final double SWELL = 0.85;
    private static final double RIM_BLOCKS = 1.5;
    /** Whoever is deeper leaves nothing to be seen above. */
    private static final double SEEN_DOWN_TO_BLOCKS = 1.25;

    private static final class Tile {
        final List<BlockPos> ground = new ArrayList<>();
        AABB box;
        GroundPicture picture;
        /** Which of its turns to be painted it had last. */
        long turn;
    }

    private final Tile[] tiles = new Tile[Mth.square(SIDE / TILE_BLOCKS)];
    /** The height of the soft block one walks on in each column, or NONE. */
    private final int[] groundY = new int[SIDE * SIDE];
    private Standing walls = Standing.NONE;
    private List<Source> stirred = List.of();
    private long stirredAt;
    private long lookedAt;
    private DomainView view;

    /** Whether its ground has to be looked at anew. The view for that is read out of a tag, so not in every frame. */
    boolean isOld(long now) {
        return view == null || now - lookedAt >= LOOKED_AT_ANEW_TICKS || now < lookedAt;
    }

    boolean has(BlockPos pos) {
        int x = pos.getX() - minX(), z = pos.getZ() - minZ();
        return x >= 0 && x < SIDE && z >= 0 && z < SIDE && groundY[index(x, z)] == pos.getY();
    }

    private int minX() {
        return view.middle().getX() - SIDE / 2;
    }

    private int minZ() {
        return view.middle().getZ() - SIDE / 2;
    }

    private static int index(int x, int z) {
        return x * SIDE + z;
    }

    // ---- which blocks are its ground

    /** The ground is what one can walk to from its middle, and the floors of the rooms that are at that height. */
    void look(ClientLevel level, DomainView anew, long now) {
        view = anew;
        lookedAt = now;
        int start = view.middle().getY() - 1;
        int[] walked = new int[SIDE * SIDE];
        Arrays.fill(walked, NONE);
        IntArrayFIFOQueue open = new IntArrayFIFOQueue();
        go(level, walked, open, SIDE / 2, SIDE / 2, start);
        while (!open.isEmpty()) {
            int from = open.dequeueInt();
            for (Direction way : Direction.Plane.HORIZONTAL) {
                go(level, walked, open, from / SIDE + way.getStepX(), from % SIDE + way.getStepZ(), walked[from]);
            }
        }
        for (int i = 0; i < walked.length; i++) {
            go(level, walked, open, i / SIDE, i % SIDE, start);
        }
        walls = walls.with(OasisConfig.buildingsSink() ? findWalls(level, walked, start) : List.of());
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int i = 0; i < walked.length; i++) {
            groundY[i] = walked[i] != NONE
                    && SoftGround.isSoft(level, at(pos, i / SIDE, walked[i], i % SIDE), level.getBlockState(pos), view.hardLand()) ? walked[i] : NONE;
        }
        lay();
    }

    private BlockPos.MutableBlockPos at(BlockPos.MutableBlockPos pos, int x, int y, int z) {
        return pos.set(minX() + x, y, minZ() + z);
    }

    private void go(ClientLevel level, int[] walked, IntArrayFIFOQueue open, int x, int z, int fromY) {
        if (x < 0 || x >= SIDE || z < 0 || z >= SIDE || walked[index(x, z)] != NONE) {
            return;
        }
        int y = step(level, x, z, fromY);
        if (y != NONE && y < view.middle().getY() + OasisSpec.DOMAIN_UP_BLOCKS && y >= view.middle().getY() - 1 - OasisSpec.DOMAIN_DOWN_BLOCKS) {
            walked[index(x, z)] = y;
            open.enqueue(index(x, z));
        }
    }

    /** The block one comes to stand on there from ground at this height, or NONE before a wall or a deep hole. */
    private int step(ClientLevel level, int x, int z, int fromY) {
        BlockPos.MutableBlockPos pos = at(new BlockPos.MutableBlockPos(), x, fromY + CLIMBS_BLOCKS + 1, z);
        if (!level.hasChunkAt(pos) || isFirm(level, pos)) {
            return NONE;
        }
        for (int y = fromY + CLIMBS_BLOCKS; y >= fromY - DROPS_BLOCKS; y--) {
            if (isFirm(level, pos.setY(y))) {
                return y;
            }
        }
        return NONE;
    }

    private static boolean isFirm(ClientLevel level, BlockPos pos) {
        return !level.getBlockState(pos).getCollisionShape(level, pos).isEmpty();
    }

    // What stands on the ground goes down in it, and the waves come from its corners.
    private List<Source> findWalls(ClientLevel level, int[] walked, int start) {
        List<Source> corners = new ArrayList<>();
        boolean[] wall = new boolean[SIDE * SIDE];
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int i = 0; i < wall.length; i++) {
            wall[i] = walked[i] == NONE && level.hasChunkAt(at(pos, i / SIDE, start + 1, i % SIDE)) && isFirm(level, pos)
                    && isFirm(level, pos.setY(start + 2));
        }
        for (int x = 0; x < SIDE; x++) {
            for (int z = 0; z < SIDE; z++) {
                if (wall[index(x, z)]) {
                    boolean goesOnInX = isWall(wall, x - 1, z) && isWall(wall, x + 1, z), goesOnInZ = isWall(wall, x, z - 1) && isWall(wall, x, z + 1);
                    if (!goesOnInX && !goesOnInZ) {
                        corners.add(Source.wall(minX() + x + 0.5, minZ() + z + 0.5));
                    }
                }
            }
        }
        return corners;
    }

    // One that goes on over the edge has no corner there.
    private static boolean isWall(boolean[] wall, int x, int z) {
        return x < 0 || x >= SIDE || z < 0 || z >= SIDE || wall[index(x, z)];
    }

    private void lay() {
        for (int i = 0; i < tiles.length; i++) {
            Tile tile = tiles[i] == null ? tiles[i] = new Tile() : tiles[i];
            tile.ground.clear();
            int fromX = i / (SIDE / TILE_BLOCKS) * TILE_BLOCKS, fromZ = i % (SIDE / TILE_BLOCKS) * TILE_BLOCKS;
            int lowest = Integer.MAX_VALUE, highest = Integer.MIN_VALUE;
            for (int x = fromX; x < fromX + TILE_BLOCKS; x++) {
                for (int z = fromZ; z < fromZ + TILE_BLOCKS; z++) {
                    int y = groundY[index(x, z)];
                    if (y != NONE) {
                        tile.ground.add(new BlockPos(minX() + x, y, minZ() + z));
                        lowest = Math.min(lowest, y);
                        highest = Math.max(highest, y);
                    }
                }
            }
            tile.box = tile.ground.isEmpty() ? null
                    : new AABB(minX() + fromX, lowest, minZ() + fromZ, minX() + fromX + TILE_BLOCKS, highest + 2, minZ() + fromZ + TILE_BLOCKS);
        }
    }

    // ---- how it looks

    void draw(ClientLevel level, Vec3 camera, Frustum frustum, long now, double turn, List<GroundPicture> to) {
        double gone = Math.max(now - view.since(), 0) * FRONT_BLOCKS_PER_TICK;
        double front = gone < SIDE ? gone : -1;
        if (now - stirredAt >= FINE_ANEW_TICKS || now < stirredAt) {
            stirredAt = now;
            stirred = GroundStir.in(level, new AABB(view.middle()).inflate(SIDE / 2.0, OasisSpec.DOMAIN_UP_BLOCKS, SIDE / 2.0), body -> {
                int x = body.getBlockX() - minX(), z = body.getBlockZ() - minZ();
                return x >= 0 && x < SIDE && z >= 0 && z < SIDE && groundY[index(x, z)] != NONE
                        && groundY[index(x, z)] + 1 - body.getEyeY() < SEEN_DOWN_TO_BLOCKS;
            });
        }
        Vec3 middle = Vec3.atBottomCenterOf(view.middle());
        Area area = Area.square(minX(), minZ(), SIDE, RIM_BLOCKS);
        for (int i = 0; i < tiles.length; i++) {
            Tile tile = tiles[i];
            double away = tile.box == null ? Double.MAX_VALUE : Math.sqrt(tile.box.distanceToSqr(camera));
            if (away > SEEN_WITHIN_BLOCKS || !frustum.isVisible(tile.box)) {
                continue;
            }
            Detail detail = away < FINE_WITHIN_BLOCKS ? Detail.FINE : Detail.COARSE;
            int anewTicks = detail == Detail.FINE || front >= 0 ? FINE_ANEW_TICKS : COARSE_ANEW_TICKS;
            // Never all of them in one frame.
            long paintedIn = Math.floorDiv(now + i, anewTicks) * anewTicks - i;
            if (tile.picture == null || tile.turn != paintedIn) {
                tile.turn = paintedIn;
                AABB box = tile.box;
                GroundWaves waves = new GroundWaves(middle, area,
                        stirred.stream().filter(source -> source.reaches(box.minX, box.minZ, box.maxX, box.maxZ)).toList(),
                        walls, front, FRONT_STRENGTH, SWELL * Math.min(gone / SIDE, 1), turn);
                tile.picture = GroundPicture.of(level, view.middle(), tile.ground, waves, detail, now);
            }
            to.add(tile.picture);
        }
    }
}
