package rotp.addons.twoh.client.canonfx.overwrite.pixel;

import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import rotp.addons.twoh.client.canonfx.overwrite.real.BlockFront;
import rotp.addons.twoh.client.canonfx.overwrite.real.RealBlockChange.Change;
import rotp.addons.twoh.client.canonfx.overwrite.real.RealOverwrite;
import rotp.addons.twoh.client.canonfx.refvideo.RefTwirlPass;
import rotp.addons.twoh.client.overwrite.fx.Written;

/**
 * The front that runs over a block as it is written, and over a thing that is taken away, in cells half as large as the
 * block's own texels: its light before, its black behind, and then nothing, for the new block is clean. The old block lies
 * before it, texel by texel, as in the realistic picture ({@link RealOverwrite#solids}).
 */
@OnlyIn(Dist.CLIENT)
final class PixelBlocks {
    private static final int TICKS = 2;
    private static final int FACES = 6;
    private static final int FACES_A_ROW = 3;
    private static final double CELLS_OF_BLOCK = 32.0;
    /** Of the front's way, whose slopes are at most this steep, in blocks of a block's length. */
    private static final double STEEPEST = 1.12;
    /** Before the old block, which itself lies a little before the new one. */
    private static final float LIFT = 0.012F;
    /** Behind the front, in cells: so long the light grows deeper, so long it goes over into black, so long it is black. */
    private static final double LIGHT_CELLS = 4.0;
    private static final double DUSK_CELLS = 5.2;
    private static final double INK_CELLS = 7.4;

    /** Where every cell lies on the front's way; worked out by the worker as it first paints it. */
    private static final class Way {
        final Change change;
        final BlockFront front;
        final int[] across = new int[FACES];
        final int[] high = new int[FACES];
        final float[][] lies = new float[FACES][];
        PixelSlot slot;
        PixelBeat beat = new PixelBeat();
        /** The write's age in ticks in the frame that was last asked for, and in the one that is shown. */
        float askedAge;
        float shownAge;

        Way(Change change, Vec3 seenFrom) {
            this.change = change;
            front = new BlockFront(change, seenFrom.x, seenFrom.y, seenFrom.z);
            for (int face = 0; face < FACES; face++) {
                across[face] = cells(size(change, axis(face, 0)));
                high[face] = cells(size(change, axis(face, 1)));
            }
        }

        private static int cells(double blocks) {
            return (int) Math.clamp(Math.round(blocks * CELLS_OF_BLOCK), 1L, PixelPlaces.FACE);
        }

        boolean is(Change other) {
            return change.x() == other.x() && change.y() == other.y() && change.z() == other.z() && change.sizeX() == other.sizeX()
                    && change.sizeY() == other.sizeY() && change.sizeZ() == other.sizeZ();
        }

        void paint(PixelPicture picture, float age) {
            picture.clear();
            double reached = BlockFront.reached(age);
            for (int face = 0; face < FACES; face++) {
                if (!change.open()[face]) {
                    continue;
                }
                if (lies[face] == null) {
                    lies[face] = lies(face);
                }
                int left = face % FACES_A_ROW * PixelPlaces.FACE;
                int low = face / FACES_A_ROW * PixelPlaces.FACE;
                for (int i = 0; i < lies[face].length; i++) {
                    double behind = (reached - lies[face][i]) * CELLS_OF_BLOCK / STEEPEST;
                    if (behind >= 0.0 && behind < INK_CELLS) {
                        PixelHues hues = PixelHues.PLAIN;
                        picture.put(left + i % across[face], low + i / across[face], behind < LIGHT_CELLS ? hues.of(1.0 - 0.27 * behind)
                                : behind < DUSK_CELLS ? hues.dusk : hues.ink);
                    } else if (behind >= INK_CELLS) {
                        picture.put(left + i % across[face], low + i / across[face], PixelPicture.PASSED);
                    }
                }
            }
            picture.close(PixelPlaces.FACE);
        }

        private float[] lies(int face) {
            float[] out = new float[across[face] * high[face]];
            double[] p = new double[3];
            for (int i = 0; i < out.length; i++) {
                p[face(face)] = face % 2 == 0 ? 0.0 : size(change, face(face));
                p[axis(face, 0)] = (i % across[face] + 0.5) / across[face] * size(change, axis(face, 0));
                p[axis(face, 1)] = (i / across[face] + 0.5) / high[face] * size(change, axis(face, 1));
                out[i] = front.lies(p[0], p[1], p[2]);
            }
            return out;
        }
    }

    private final PixelRoster places = new PixelRoster(PixelPlaces.BLOCKS, PixelPlaces::block);
    private final Map<Long, Way> ways = new HashMap<>();
    /** Where this frame's fronts are, as {@link RefTwirlPass.Keep} has them. */
    private final float[] keptFrom = new float[4 * RefTwirlPass.Keep.MOST];
    private final float[] keptSize = new float[4 * RefTwirlPass.Keep.MOST];
    private int kept;

    void clear() {
        places.clear();
        ways.clear();
        kept = 0;
    }

    /** What the bend of a write is to leave whole in this frame, or null. */
    @Nullable
    RefTwirlPass.Keep fronts(int sheet) {
        return kept == 0 ? null : new RefTwirlPass.Keep(sheet, kept, keptFrom, keptSize, (float) CELLS_OF_BLOCK, PixelPlaces.FACE, LIFT);
    }

    private void keep(PixelFrame frame, Change change, PixelSheet.Place place) {
        if (kept < RefTwirlPass.Keep.MOST) {
            int o = 4 * kept++;
            keptFrom[o] = frame.ctx().rx(change.x());
            keptFrom[o + 1] = frame.ctx().ry(change.y());
            keptFrom[o + 2] = frame.ctx().rz(change.z());
            keptFrom[o + 3] = place.u();
            keptSize[o] = (float) change.sizeX();
            keptSize[o + 1] = (float) change.sizeY();
            keptSize[o + 2] = (float) change.sizeZ();
            keptSize[o + 3] = place.v();
        }
    }

    /** What has been painted since is shown from now on: before the old blocks are drawn, which end where its fronts lie. */
    void receive(PixelSheet sheet) {
        for (Way way : ways.values()) {
            if (way.slot.receive(sheet)) {
                way.shownAge = way.askedAge;
            }
        }
    }

    /** The age in ticks at which this write's front is shown in this frame; its own while it has no place here. */
    float shownAge(Written written) {
        Way way = ways.get((long) written.seed());
        return way == null ? written.age() : way.shownAge;
    }

    void render(PixelFrame frame, List<Written> written) {
        kept = 0;
        Vec3 eye = frame.ctx().camera();
        List<Written> near = written.stream().filter(w -> !w.flares()).sorted(Comparator.comparingDouble(w -> w.feet().distanceToSqr(eye)))
                .limit(PixelPlaces.BLOCKS).toList();
        Set<Long> keys = new HashSet<>();
        for (Written w : near) {
            keys.add((long) w.seed());
        }
        places.keep(keys);
        ways.keySet().retainAll(keys);
        for (Written w : near) {
            long key = w.seed();
            Change change = RealOverwrite.changeOf(frame.level(), w);
            Way way = ways.get(key);
            if (way == null || !way.is(change)) {
                Way before = way;
                way = new Way(change, w.seenFrom());
                way.slot = places.of(key);
                if (before != null) {
                    // its cells lie on another box; the old block stays as far as it was until the new ones are painted
                    way.shownAge = before.shownAge;
                    way.beat = before.beat;
                    way.slot.forget();
                }
                ways.put(key, way);
            }
            PixelSlot slot = way.slot;
            // a write that does not grow older is held in a stopped time
            double now = way.beat.now(frame.now(), true, w.age(), PixelBeat.NONE);
            double at = slot.due(now, TICKS, 0L);
            if (!Double.isNaN(at)) {
                Way painted = way;
                float age = Math.max(w.age() - (float) (now - at), 0.0F);
                way.askedAge = age;
                slot.ask(frame.worker(), at, TICKS, (painter, into) -> painted.paint(into[0], age));
            }
            PixelPicture picture = slot.picture(0);
            if (picture != null) {
                lay(frame, way, slot.places[0], picture);
                keep(frame, way.change, slot.places[0]);
            }
        }
    }

    private static void lay(PixelFrame frame, Way way, PixelSheet.Place place, PixelPicture picture) {
        VertexConsumer out = PixelSheet.buffer(frame.ctx().buffers());
        Change change = way.change;
        Vector3f corner = frame.relative(new Vec3(change.x(), change.y(), change.z()));
        short[] c = picture.corners;
        for (int o = 0; o < 4 * picture.rects; o += 4) {
            int face = c[o + 1] / PixelPlaces.FACE * FACES_A_ROW + c[o] / PixelPlaces.FACE;
            int left = face % FACES_A_ROW * PixelPlaces.FACE;
            int low = face / FACES_A_ROW * PixelPlaces.FACE;
            float[] from = {c[o] - left, c[o + 1] - low};
            float[] to = {c[o + 2] - left, c[o + 3] - low};
            // counter-clockwise as seen from outside: a row and the rows turn inwards on the upper, the northern and the eastern face
            boolean turned = (face(face) == 2) == (face % 2 == 0);
            for (int k = 0; k < 4; k++) {
                int corner4 = turned ? 3 - k : k;
                boolean far = corner4 == 1 || corner4 == 2;
                boolean up = corner4 >= 2;
                float i = far ? to[0] : from[0];
                float j = up ? to[1] : from[1];
                float[] p = new float[3];
                p[face(face)] = face % 2 == 0 ? -LIFT : (float) size(change, face(face)) + LIFT;
                p[axis(face, 0)] = lifted(i / way.across[face], size(change, axis(face, 0)));
                p[axis(face, 1)] = lifted(j / way.high[face], size(change, axis(face, 1)));
                PixelSheet.corner(out, frame.ctx().pose(), corner.x + p[0], corner.y + p[1], corner.z + p[2], place.u() + left + i,
                        place.v() + low + j, -1);
            }
        }
    }

    /** Along a face, {@code share} 0 to 1: its ends reach out as far as the next face is lifted, or the block shows between them. */
    private static float lifted(float share, double size) {
        return share * (float) size + (share <= 0.0F ? -LIFT : share >= 1.0F ? LIFT : 0.0F);
    }

    // the faces in the game's order: down, up, north, south, west, east

    /** Which axis a face looks along: 0 x, 1 y, 2 z. */
    private static int face(int face) {
        return face < 2 ? 1 : face < 4 ? 2 : 0;
    }

    /** The axis its cells are counted along, {@code which} 0 for a row and 1 for the rows. */
    private static int axis(int face, int which) {
        return switch (face(face)) {
            case 0 -> which == 0 ? 2 : 1;
            case 1 -> which == 0 ? 0 : 2;
            default -> which == 0 ? 0 : 1;
        };
    }

    private static double size(Change change, int axis) {
        return axis == 0 ? change.sizeX() : axis == 1 ? change.sizeY() : change.sizeZ();
    }
}
