package rotp.addons.tusk.entity;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Direction.Axis;
import net.minecraft.core.Direction.AxisDirection;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ClipContext.Block;
import net.minecraft.world.level.ClipContext.Fluid;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.HitResult.Type;
import net.minecraft.world.phys.shapes.VoxelShape;

public final class SurfacePath {
    public static final double GAP = 0.015;
    private static final double EPS = 1.0E-6;

    private SurfacePath() {
    }

    public static Vec3 normal(Direction d) {
        return Vec3.atLowerCornerOf(d.getNormal());
    }

    private static Axis u(Axis a) {
        return a == Axis.X ? Axis.Y : Axis.X;
    }

    private static Axis v(Axis a) {
        return a == Axis.Z ? Axis.Y : Axis.Z;
    }

    private static double coord(Vec3 p, Axis a) {
        return a.choose(p.x, p.y, p.z);
    }

    private static Vec3 vector(Axis a, double plane, double x, double y) {
        return switch (a) {
            case X -> new Vec3(plane, x, y);
            case Y -> new Vec3(x, plane, y);
            case Z -> new Vec3(x, y, plane);
        };
    }

    private static double plane(SurfacePath.Face f) {
        return f.patch.plane + coord(Vec3.atLowerCornerOf(f.block), f.normal.getAxis());
    }

    private static double low(SurfacePath.Face f, Axis a) {
        return (a == u(f.normal.getAxis()) ? f.patch.minU : f.patch.minV) + coord(Vec3.atLowerCornerOf(f.block), a);
    }

    private static double high(SurfacePath.Face f, Axis a) {
        return (a == u(f.normal.getAxis()) ? f.patch.maxU : f.patch.maxV) + coord(Vec3.atLowerCornerOf(f.block), a);
    }

    private static Vec3 center(SurfacePath.Face f) {
        SurfacePath.Patch p = f.patch;
        return vector(f.normal.getAxis(), p.plane, (p.minU + p.maxU) / 2.0, (p.minV + p.maxV) / 2.0)
            .add(Vec3.atLowerCornerOf(f.block))
            .add(normal(f.normal).scale(0.015));
    }

    private static double clamp(double x, double lo, double hi) {
        return Math.max(lo, Math.min(hi, x));
    }

    private static SurfacePath.Face nearest(List<SurfacePath.Face> faces, Direction n, Vec3 hit) {
        SurfacePath.Face best = null;
        double distance = Double.POSITIVE_INFINITY;

        for (SurfacePath.Face f : faces) {
            if (f.normal == n) {
                Axis a = n.getAxis();
                double d = Math.pow(coord(hit, a) - plane(f), 2.0)
                    + Math.pow(coord(hit, u(a)) - clamp(coord(hit, u(a)), low(f, u(a)), high(f, u(a))), 2.0)
                    + Math.pow(coord(hit, v(a)) - clamp(coord(hit, v(a)), low(f, v(a)), high(f, v(a))), 2.0);
                if (d < distance) {
                    distance = d;
                    best = f;
                }
            }
        }

        return best;
    }

    public static SurfacePath.Face faceAt(Level w, BlockPos b, Direction n, Vec3 hit) {
        SurfacePath.Face face = nearest(new SurfacePath.Geometry(w).faces(b), n, hit);
        return face == null ? new SurfacePath.Face(b, n) : face;
    }

    private static SurfacePath.Face resolve(SurfacePath.Geometry geometry, SurfacePath.Face f) {
        if (f.patch != null) {
            return f;
        } else {
            List<AABB> boxes = geometry.boxes(f.block);
            if (boxes.isEmpty()) {
                return null;
            } else {
                AABB bounds = boxes.get(0);

                for (AABB b : boxes) {
                    bounds = bounds.minmax(b);
                }

                Vec3 hit = bounds.getCenter().add(Vec3.atLowerCornerOf(f.block));
                return nearest(geometry.faces(f.block), f.normal, hit);
            }
        }
    }

    public static Vec3 point(Level w, SurfacePath.Face f) {
        if (f == null) {
            return null;
        } else {
            SurfacePath.Face resolved = resolve(new SurfacePath.Geometry(w), f);
            return resolved == null ? null : center(resolved);
        }
    }

    public static boolean exposed(Level w, SurfacePath.Face f) {
        if (f != null && w.hasChunkAt(f.block)) {
            Vec3 p = point(w, f);
            if (p == null) {
                return false;
            } else {
                Vec3 n = normal(f.normal);
                BlockHitResult hit = w.getBlockState(f.block).getCollisionShape(w, f.block).clip(p.add(n.scale(0.01)), p.subtract(n.scale(0.04)), f.block);
                return hit != null
                    && hit.getDirection() == f.normal
                    && w.noCollision(new AABB(p.x - 0.002, p.y - 0.002, p.z - 0.002, p.x + 0.002, p.y + 0.002, p.z + 0.002));
            }
        } else {
            return false;
        }
    }

    public static boolean clear(Level w, Vec3 a, Vec3 b) {
        if (a.distanceToSqr(b) < 1.0E-10) {
            return true;
        } else if (w.clip(new ClipContext(a, b, Block.COLLIDER, Fluid.NONE, CollisionContext.empty())).getType() != Type.MISS) {
            return false;
        } else {
            for (VoxelShape shape : w.getBlockCollisions(null, new AABB(a, b).inflate(1.0E-6))) {
                if (shape.clip(a, b, BlockPos.ZERO) != null) {
                    return false;
                }
            }

            return true;
        }
    }

    public static BlockHitResult clip(Level w, Vec3 a, Vec3 b) {
        BlockHitResult hit = w.clip(new ClipContext(a, b, Block.COLLIDER, Fluid.NONE, CollisionContext.empty()));
        double nearest = hit.getType() == Type.BLOCK ? a.distanceToSqr(hit.getLocation()) : Double.POSITIVE_INFINITY;
        AABB bounds = new AABB(a, b);

        for (BlockPos pos : BlockPos.betweenClosed(
            BlockPos.containing(bounds.minX, bounds.minY, bounds.minZ).offset(-1, -1, -1),
            BlockPos.containing(bounds.maxX, bounds.maxY, bounds.maxZ).offset(1, 1, 1)
        )) {
            if (w.hasChunkAt(pos)) {
                BlockState state = w.getBlockState(pos);
                if (state.hasLargeCollisionShape()) {
                    BlockHitResult candidate = state.getCollisionShape(w, pos).clip(a, b, pos.immutable());
                    if (candidate != null) {
                        double distance = a.distanceToSqr(candidate.getLocation());
                        if (distance < nearest) {
                            nearest = distance;
                            hit = candidate;
                        }
                    }
                }
            }
        }

        return hit;
    }

    private static void subtract(SurfacePath.Patch p, double a, double b, double c, double d, List<SurfacePath.Patch> out) {
        double x = Math.max(p.minU, a);
        double xx = Math.min(p.maxU, b);
        double y = Math.max(p.minV, c);
        double yy = Math.min(p.maxV, d);
        if (!(xx - x <= 1.0E-6) && !(yy - y <= 1.0E-6)) {
            if (x - p.minU > 1.0E-6) {
                out.add(new SurfacePath.Patch(p.plane, p.minU, x, p.minV, p.maxV));
            }

            if (p.maxU - xx > 1.0E-6) {
                out.add(new SurfacePath.Patch(p.plane, xx, p.maxU, p.minV, p.maxV));
            }

            if (y - p.minV > 1.0E-6) {
                out.add(new SurfacePath.Patch(p.plane, x, xx, p.minV, y));
            }

            if (p.maxV - yy > 1.0E-6) {
                out.add(new SurfacePath.Patch(p.plane, x, xx, yy, p.maxV));
            }
        } else {
            out.add(p);
        }
    }

    private static double[] interval(SurfacePath.Face f, Vec3 x, Vec3 y) {
        double lo = 0.0;
        double hi = 1.0;

        for (Axis axis : new Axis[]{u(f.normal.getAxis()), v(f.normal.getAxis())}) {
            double start = coord(x, axis);
            double delta = coord(y, axis) - start;
            if (Math.abs(delta) < 1.0E-6) {
                if (start < low(f, axis) - 1.0E-6 || start > high(f, axis) + 1.0E-6) {
                    return null;
                }
            } else {
                double a = (low(f, axis) - start) / delta;
                double b = (high(f, axis) - start) / delta;
                lo = Math.max(lo, Math.min(a, b));
                hi = Math.min(hi, Math.max(a, b));
            }
        }

        return hi + 1.0E-6 >= lo ? new double[]{lo, hi} : null;
    }

    private static boolean covered(SurfacePath.Face a, SurfacePath.Face b) {
        Vec3 x = center(a);
        Vec3 y = center(b);
        double[] one = interval(a, x, y);
        double[] two = interval(b, x, y);
        return one != null && two != null && one[0] <= 1.0E-6 && two[1] >= 0.999999 && one[1] + 1.0E-6 >= two[0];
    }

    private static Vec3 link(Level w, SurfacePath.Face a, SurfacePath.Face b) {
        Axis axis = a.normal.getAxis();
        Vec3 x = center(a);
        Vec3 y = center(b);
        if (axis == b.normal.getAxis()) {
            if (a.normal == b.normal && !(Math.abs(plane(a) - plane(b)) > 1.0E-6)) {
                double loU = Math.max(low(a, u(axis)), low(b, u(axis)));
                double hiU = Math.min(high(a, u(axis)), high(b, u(axis)));
                double loV = Math.max(low(a, v(axis)), low(b, v(axis)));
                double hiV = Math.min(high(a, v(axis)), high(b, v(axis)));
                if (!(hiU < loU - 1.0E-6) && !(hiV < loV - 1.0E-6) && (!(hiU - loU <= 1.0E-6) || !(hiV - loV <= 1.0E-6))) {
                    Vec3 edge = vector(axis, coord(x, axis), (loU + hiU) / 2.0, (loV + hiV) / 2.0);
                    return clear(w, x, edge) && clear(w, edge, y) ? edge : null;
                } else {
                    return null;
                }
            } else {
                return null;
            }
        } else {
            Axis other = b.normal.getAxis();
            Axis common = Arrays.stream(Axis.values()).filter(d -> d != axis && d != other).findFirst().orElseThrow();
            if (!(plane(b) < low(a, other) - 1.0E-6)
                && !(plane(b) > high(a, other) + 1.0E-6)
                && !(plane(a) < low(b, axis) - 1.0E-6)
                && !(plane(a) > high(b, axis) + 1.0E-6)) {
                double lo = Math.max(low(a, common), low(b, common));
                double hi = Math.min(high(a, common), high(b, common));
                if (hi - lo <= 1.0E-6) {
                    return null;
                } else {
                    double[] xyz = new double[3];
                    xyz[axis.ordinal()] = coord(x, axis);
                    xyz[other.ordinal()] = coord(y, other);
                    xyz[common.ordinal()] = (lo + hi) / 2.0;
                    Vec3 edge = new Vec3(xyz[0], xyz[1], xyz[2]);
                    return clear(w, x, edge) && clear(w, edge, y) ? edge : null;
                }
            } else {
                return null;
            }
        }
    }

    private static List<SurfacePath.Link> neighbors(SurfacePath.Geometry g, SurfacePath.Face from) {
        Set<BlockPos> blocks = new LinkedHashSet<>();
        blocks.add(from.block);

        for (Direction d : Direction.values()) {
            blocks.add(from.block.relative(d));
        }

        for (Direction d : Direction.values()) {
            if (d.getAxis() != from.normal.getAxis()) {
                blocks.add(from.block.relative(from.normal).relative(d));
                blocks.add(from.block.relative(from.normal.getOpposite()).relative(d));
            }
        }

        ArrayList<SurfacePath.Link> result = new ArrayList<>();

        for (BlockPos b : blocks) {
            for (SurfacePath.Face f : g.faces(b)) {
                if (!f.equals(from)) {
                    Vec3 edge = link(g.world, from, f);
                    if (edge != null && g.available(f)) {
                        boolean direct = from.normal == f.normal && covered(from, f) && clear(g.world, center(from), center(f));
                        result.add(new SurfacePath.Link(f, direct ? null : edge));
                    }
                }
            }
        }

        return result;
    }

    public static double distanceToBox(Vec3 p, AABB b) {
        double x = Math.max(b.minX - p.x, Math.max(0.0, p.x - b.maxX));
        double y = Math.max(b.minY - p.y, Math.max(0.0, p.y - b.maxY));
        double z = Math.max(b.minZ - p.z, Math.max(0.0, p.z - b.maxZ));
        return Math.sqrt(x * x + y * y + z * z);
    }

    public static Vec3 contactPoint(Level world, SurfacePath.Face face, AABB target) {
        SurfacePath.Face f = resolve(new SurfacePath.Geometry(world), face);
        if (f == null) {
            return null;
        } else {
            Axis a = f.normal.getAxis();
            Vec3 c = target.getCenter();
            return vector(a, plane(f), clamp(coord(c, u(a)), low(f, u(a)), high(f, u(a))), clamp(coord(c, v(a)), low(f, v(a)), high(f, v(a))))
                .add(normal(f.normal).scale(0.015));
        }
    }

    public static List<SurfacePath.Step> find(Level world, SurfacePath.Face requested, AABB target) {
        SurfacePath.Geometry geometry = new SurfacePath.Geometry(world);
        SurfacePath.Face start = resolve(geometry, requested);
        if (start != null && geometry.available(start)) {
            Vec3 origin = center(start);
            Map<SurfacePath.Face, Double> cost = new HashMap<>();
            Map<SurfacePath.Face, SurfacePath.Face> previous = new HashMap<>();
            Map<SurfacePath.Face, Vec3> corners = new HashMap<>();
            Set<SurfacePath.Face> visited = new HashSet<>();
            PriorityQueue<SurfacePath.Open> open = new PriorityQueue<>(Comparator.comparingDouble(SurfacePath.Open::score));
            double bestDistance = distanceToBox(origin, target);
            SurfacePath.Face best = start;
            cost.put(start, 0.0);
            open.add(new SurfacePath.Open(start, bestDistance));
            SurfacePath.Face goal = null;

            while (!open.isEmpty() && visited.size() < 2048) {
                SurfacePath.Face current = open.poll().face;
                if (visited.add(current)) {
                    Vec3 p = center(current);
                    double distance = distanceToBox(p, target);
                    if (distance < bestDistance) {
                        bestDistance = distance;
                        best = current;
                    }

                    if (distance <= 0.65 && clear(world, p, target.getCenter())) {
                        goal = current;
                        break;
                    }

                    for (SurfacePath.Link link : neighbors(geometry, current)) {
                        SurfacePath.Face next = link.face;
                        Vec3 q = center(next);
                        if (!(q.distanceToSqr(origin) > 1024.0) && !visited.contains(next)) {
                            double length = link.corner == null ? p.distanceTo(q) : p.distanceTo(link.corner) + link.corner.distanceTo(q);
                            double candidate = cost.get(current) + length;
                            if (!(candidate >= cost.getOrDefault(next, Double.POSITIVE_INFINITY))) {
                                cost.put(next, candidate);
                                previous.put(next, current);
                                corners.remove(next);
                                if (link.corner != null) {
                                    corners.put(next, link.corner);
                                }

                                open.add(new SurfacePath.Open(next, candidate + distanceToBox(q, target)));
                            }
                        }
                    }
                }
            }

            if (goal == null) {
                if (best.equals(start) || distanceToBox(origin, target) - bestDistance < 0.25) {
                    return List.of();
                }

                goal = best;
            }

            List<SurfacePath.Face> faces = new ArrayList<>();

            for (SurfacePath.Face f = goal; f != null; f = previous.get(f)) {
                faces.add(f);
            }

            Collections.reverse(faces);
            List<SurfacePath.Step> steps = new ArrayList<>();
            steps.add(new SurfacePath.Step(origin, start.normal, start));

            for (int i = 1; i < faces.size(); i++) {
                SurfacePath.Face old = faces.get(i - 1);
                SurfacePath.Face next = faces.get(i);
                Vec3 edge = corners.get(next);
                if (edge != null) {
                    steps.add(new SurfacePath.Step(edge, old.normal, old));
                    if (old.normal != next.normal) {
                        steps.add(new SurfacePath.Step(edge, next.normal, next));
                    }
                }

                steps.add(new SurfacePath.Step(center(next), next.normal, next));
            }

            return steps;
        } else {
            return List.of();
        }
    }

    public static record Face(BlockPos block, Direction normal, SurfacePath.Patch patch) {
        public Face(BlockPos block, Direction normal, SurfacePath.Patch patch) {
            block = block.immutable();
            this.block = block;
            this.normal = normal;
            this.patch = patch;
        }

        public Face(BlockPos block, Direction normal) {
            this(block, normal, null);
        }
    }

    private static final class Geometry {
        final Level world;
        final Map<BlockPos, List<AABB>> shapes = new HashMap<>();
        final Map<BlockPos, List<SurfacePath.Face>> patches = new HashMap<>();
        final Map<SurfacePath.Face, Boolean> exposed = new HashMap<>();

        Geometry(Level w) {
            this.world = w;
        }

        List<AABB> boxes(BlockPos b) {
            return this.shapes.computeIfAbsent(b.immutable(), p -> this.world.hasChunkAt(p) ? this.world.getBlockState(p).getCollisionShape(this.world, p).toAabbs() : List.of());
        }

        boolean available(SurfacePath.Face f) {
            return this.exposed.computeIfAbsent(f, p -> SurfacePath.exposed(this.world, p));
        }

        List<SurfacePath.Face> faces(BlockPos b) {
            return this.patches.computeIfAbsent(b.immutable(), this::build);
        }

        List<SurfacePath.Face> build(BlockPos b) {
            List<AABB> own = this.boxes(b);
            if (own.isEmpty()) {
                return List.of();
            } else {
                ArrayList<AABB> nearby = new ArrayList<>();

                for (int x = -1; x <= 1; x++) {
                    for (int y = -1; y <= 1; y++) {
                        for (int z = -1; z <= 1; z++) {
                            for (AABB box : this.boxes(b.offset(x, y, z))) {
                                nearby.add(box.move((double)x, (double)y, (double)z));
                            }
                        }
                    }
                }

                Set<SurfacePath.Face> result = new LinkedHashSet<>();

                for (AABB box : own) {
                    for (Direction n : Direction.values()) {
                        Axis axis = n.getAxis();
                        double plane = n.getAxisDirection() == AxisDirection.POSITIVE ? box.max(axis) : box.min(axis);
                        double probe = plane + (double)n.getAxisDirection().getStep() * 0.015;
                        List<SurfacePath.Patch> parts = List.of(
                            new SurfacePath.Patch(
                                plane,
                                box.min(SurfacePath.u(axis)),
                                box.max(SurfacePath.u(axis)),
                                box.min(SurfacePath.v(axis)),
                                box.max(SurfacePath.v(axis))
                            )
                        );

                        for (AABB cover : nearby) {
                            if (!(probe <= cover.min(axis) + 1.0E-6) && !(probe >= cover.max(axis) - 1.0E-6)) {
                                ArrayList<SurfacePath.Patch> cut = new ArrayList<>();

                                for (SurfacePath.Patch part : parts) {
                                    SurfacePath.subtract(
                                        part,
                                        cover.min(SurfacePath.u(axis)),
                                        cover.max(SurfacePath.u(axis)),
                                        cover.min(SurfacePath.v(axis)),
                                        cover.max(SurfacePath.v(axis)),
                                        cut
                                    );
                                }

                                parts = cut;
                                if (cut.isEmpty()) {
                                    break;
                                }
                            }
                        }

                        for (SurfacePath.Patch p : parts) {
                            if (p.valid()) {
                                result.add(new SurfacePath.Face(b, n, p));
                            }
                        }
                    }
                }

                return List.copyOf(result);
            }
        }
    }

    private static record Link(SurfacePath.Face face, Vec3 corner) {
    }

    private static record Open(SurfacePath.Face face, double score) {
    }

    public static record Patch(double plane, double minU, double maxU, double minV, double maxV) {
        public boolean valid() {
            return Double.isFinite(this.plane + this.minU + this.maxU + this.minV + this.maxV)
                && Math.abs(this.plane) < 16.0
                && Math.abs(this.minU) < 16.0
                && Math.abs(this.maxU) < 16.0
                && Math.abs(this.minV) < 16.0
                && Math.abs(this.maxV) < 16.0
                && this.maxU - this.minU > 1.0E-6
                && this.maxV - this.minV > 1.0E-6;
        }
    }

    public static record Step(Vec3 point, Direction normal, SurfacePath.Face face) {
    }
}
