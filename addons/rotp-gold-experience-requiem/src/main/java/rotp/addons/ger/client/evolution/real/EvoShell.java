package rotp.addons.ger.client.evolution.real;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;

import org.joml.Matrix4f;
import org.joml.Vector3f;

import rotp.addons.ger.client.evolution.real.EvoModel.Face;
import rotp.addons.ger.client.evolution.real.EvoModel.Part;
import rotp.addons.ger.client.evolution.real.EvoModel.Skin;

/**
 * Gold Experience's skin as a shell that breaks into plates, and Requiem's as what stands under it. The skin is taken texel by
 * texel; each plate grows from its seed over the surface of one rigid part, and a crack is dear to cross, so the plates part
 * along the cracks that are to be seen. Worked out once for a skin, off the render thread.
 */
public final class EvoShell {
    /** Of a plate, in blocks: a little less than a model pixel. */
    static final float THICKNESS = 0.85F / 16.0F;
    private static final float WALL_INSET = 0.05F / 16.0F;
    /** A texel under another cube of the same part, no farther out than this, is not to be seen. */
    private static final float COVERED = 4.0F / 16.0F;
    private static final float CRACK_COST = 14.0F;
    /** What a vertex carries: position, normal, texture, and three numbers for the shader. */
    public static final int FLOATS = 11;

    /** Which side of a plate a face is; Requiem's skin is {@link #UNDER}. */
    static final int OUTER = 0;
    static final int INNER = 1;
    static final int EDGE = 2;
    static final int UNDER = 3;

    /** One face on its texels, in its part's space, with a plate for each texel, -1 where nothing is. */
    private static final class Grid {
        final Face face;
        final Part part;
        final Vector3f at;
        final Vector3f du;
        final Vector3f dv;
        final Vector3f normal;
        final int nu;
        final int nv;
        final int[] plate;

        Grid(EvoModel model, Face face, Part part, Skin skin) {
            this.face = face;
            this.part = part;
            Matrix4f into = model.between(face.bone(), model.carrier(part));
            at = into.transformPosition(face.at(), new Vector3f());
            nu = Math.max(1, Math.round(Math.abs(face.u1() - face.u0()) * skin.width()));
            nv = Math.max(1, Math.round(Math.abs(face.v1() - face.v0()) * skin.height()));
            du = into.transformDirection(face.alongU(), new Vector3f()).div(nu);
            dv = into.transformDirection(face.alongV(), new Vector3f()).div(nv);
            normal = into.transformDirection(face.normal(), new Vector3f()).normalize();
            plate = new int[nu * nv];
            Arrays.fill(plate, -1);
        }

        Vector3f middle(float i, float j) {
            return new Vector3f(at).fma(i + 0.5F, du).fma(j + 0.5F, dv);
        }

        int texelX(int i, Skin skin) {
            float u = face.u0() + (face.u1() - face.u0()) * (i + 0.5F) / nu;
            return Math.clamp((int) (u * skin.width()), 0, skin.width() - 1);
        }

        int texelY(int j, Skin skin) {
            float v = face.v0() + (face.v1() - face.v0()) * (j + 0.5F) / nv;
            return Math.clamp((int) (v * skin.height()), 0, skin.height() - 1);
        }
    }

    private record Node(Grid grid, int cell, Vector3f at, boolean cracked) {}

    private record Reached(int node, float cost, int plate) {}

    /** The extent of a part's skin in its own space. */
    private record Box(Vector3f low, Vector3f high) {
        static Box of(List<Vector3f> points) {
            Vector3f low = new Vector3f(Float.MAX_VALUE);
            Vector3f high = new Vector3f(-Float.MAX_VALUE);
            points.forEach(p -> {
                low.min(p);
                high.max(p);
            });
            return new Box(low, high);
        }

        Vector3f at(Vector3f share) {
            return new Vector3f(high).sub(low).mul(share.x * 0.5F + 0.5F, share.y * 0.5F + 0.5F, share.z * 0.5F + 0.5F).add(low);
        }

        /** The point of this box that lies where {@code p} does in {@code other}. */
        Vector3f from(Box other, Vector3f p) {
            Vector3f size = new Vector3f(other.high).sub(other.low);
            return new Vector3f((p.x - other.low.x) / Math.max(size.x, 1.0E-4F) * (high.x - low.x) + low.x,
                    (p.y - other.low.y) / Math.max(size.y, 1.0E-4F) * (high.y - low.y) + low.y,
                    (p.z - other.low.z) / Math.max(size.z, 1.0E-4F) * (high.z - low.z) + low.z);
        }
    }

    /** Where a plate sits on its part: its middle, which way it faces, and how far it reaches from there. */
    public record Seat(Part part, Vector3f middle, Vector3f normal, float reach) {}

    private final List<EvoPlates.Plate> plates;
    private final Map<Part, List<Node>> nodes = new HashMap<>();
    private final Map<Part, Box> boxes = new HashMap<>();
    private final List<Grid> grids = new ArrayList<>();
    private final Skin skin;
    /** By plate; null for one whose part the model does not have. */
    private final Seat[] seats;
    private float pitch;

    public EvoShell(EvoModel model, Skin skin, List<EvoPlates.Plate> plates) {
        this.plates = plates;
        this.skin = skin;
        this.seats = new Seat[plates.size()];
        for (Face face : model.faces()) {
            Part part = model.partOf(face.bone());
            if (part != null) {
                grids.add(new Grid(model, face, part, skin));
            }
        }
        for (Part part : Part.values()) {
            List<Grid> own = grids.stream().filter(grid -> grid.part == part).toList();
            List<Node> seen = seen(own);
            if (!seen.isEmpty()) {
                nodes.put(part, seen);
                boxes.put(part, Box.of(seen.stream().map(Node::at).toList()));
                grow(part, seen);
            }
        }
    }

    public Seat seat(int plate) {
        return seats[plate];
    }

    // ---- the plates ----

    private List<Node> seen(List<Grid> own) {
        List<Node> seen = new ArrayList<>();
        for (Grid grid : own) {
            pitch = Math.max(pitch, Math.max(grid.du.length(), grid.dv.length()));
            for (int cell = 0; cell < grid.plate.length; cell++) {
                int i = cell % grid.nu;
                int j = cell / grid.nu;
                int x = grid.texelX(i, skin);
                int y = grid.texelY(j, skin);
                Vector3f at = grid.middle(i, j);
                if (skin.opaque(x, y) && !covered(own, grid, at)) {
                    seen.add(new Node(grid, cell, at, skin.cracked(x, y)));
                }
            }
        }
        return seen;
    }

    private boolean covered(List<Grid> own, Grid mine, Vector3f at) {
        Vector3f from = new Vector3f();
        for (Grid other : own) {
            float facing = other.normal.dot(mine.normal);
            if (other == mine || Math.abs(facing) < 1.0E-3F) {
                continue;
            }
            float away = from.set(other.at).sub(at).dot(other.normal) / facing;
            if (away < 5.0E-4F || away > COVERED) {
                continue;
            }
            from.set(at).fma(away, mine.normal).sub(other.at);
            int i = (int) Math.floor(from.dot(other.du) / other.du.lengthSquared());
            int j = (int) Math.floor(from.dot(other.dv) / other.dv.lengthSquared());
            if (i >= 0 && j >= 0 && i < other.nu && j < other.nv && skin.opaque(other.texelX(i, skin), other.texelY(j, skin))) {
                return true;
            }
        }
        return false;
    }

    /** From every seed at once, the nearest way over the skin first. */
    private void grow(Part part, List<Node> seen) {
        float reach = pitch * 1.45F;
        Map<Long, List<Integer>> near = new HashMap<>();
        for (int n = 0; n < seen.size(); n++) {
            near.computeIfAbsent(key(seen.get(n).at, reach, 0, 0, 0), k -> new ArrayList<>()).add(n);
        }
        float[] cost = new float[seen.size()];
        Arrays.fill(cost, Float.MAX_VALUE);
        PriorityQueue<Reached> front = new PriorityQueue<>((a, b) -> Float.compare(a.cost, b.cost));
        for (int p = 0; p < plates.size(); p++) {
            if (plates.get(p).part() == part) {
                front.add(new Reached(seed(seen, plates.get(p).at()), 0.0F, p));
            }
        }
        while (!front.isEmpty()) {
            Reached reached = front.poll();
            Node node = seen.get(reached.node);
            if (reached.cost >= cost[reached.node]) {
                continue;
            }
            cost[reached.node] = reached.cost;
            node.grid.plate[node.cell] = reached.plate;
            for (int x = -1; x <= 1; x++) {
                for (int y = -1; y <= 1; y++) {
                    for (int z = -1; z <= 1; z++) {
                        for (int n : near.getOrDefault(key(node.at, reach, x, y, z), List.of())) {
                            Node next = seen.get(n);
                            float way = next.at.distance(node.at);
                            if (way <= reach) {
                                float dear = next.cracked ? CRACK_COST : 1.0F;
                                float all = reached.cost + Math.max(way, pitch * 0.25F) * dear;
                                if (all < cost[n]) {
                                    front.add(new Reached(n, all, reached.plate));
                                }
                            }
                        }
                    }
                }
            }
        }
        // what hangs on nothing, a string or a wing, goes with the nearest
        for (int n = 0; n < seen.size(); n++) {
            Node node = seen.get(n);
            if (cost[n] == Float.MAX_VALUE) {
                int best = -1;
                float least = Float.MAX_VALUE;
                for (int m = 0; m < seen.size(); m++) {
                    float way = cost[m] < Float.MAX_VALUE ? seen.get(m).at.distanceSquared(node.at) : Float.MAX_VALUE;
                    if (way < least) {
                        least = way;
                        best = m;
                    }
                }
                if (best >= 0) {
                    node.grid.plate[node.cell] = seen.get(best).grid.plate[seen.get(best).cell];
                }
            }
        }
        for (int p = 0; p < plates.size(); p++) {
            if (plates.get(p).part() == part) {
                seats[p] = seat(part, seen, p);
            }
        }
    }

    private static Seat seat(Part part, List<Node> seen, int plate) {
        List<Node> own = seen.stream().filter(node -> node.grid.plate[node.cell] == plate).toList();
        if (own.isEmpty()) {
            return null;
        }
        Vector3f middle = new Vector3f();
        Vector3f normal = new Vector3f();
        own.forEach(node -> {
            middle.add(node.at);
            normal.add(node.grid.normal);
        });
        middle.div(own.size());
        if (normal.lengthSquared() < 1.0E-6F) {
            normal.set(0, 0, -1);
        }
        float reach = 0.0F;
        for (Node node : own) {
            reach = Math.max(reach, node.at.distance(middle));
        }
        return new Seat(part, middle, normal.normalize(), reach);
    }

    /** @param share where in the part's extent, -1 to 1 along each axis, up positive */
    private int seed(List<Node> seen, Vector3f share) {
        Box box = Box.of(seen.stream().map(Node::at).toList());
        Vector3f wanted = box.at(new Vector3f(share.x, -share.y, share.z));
        Vector3f outward = new Vector3f(share.x, -share.y, share.z).normalize();
        int best = 0;
        float least = Float.MAX_VALUE;
        for (int n = 0; n < seen.size(); n++) {
            float off = seen.get(n).at.distance(wanted) + 0.12F * (1.0F - seen.get(n).grid.normal.dot(outward));
            if (off < least) {
                least = off;
                best = n;
            }
        }
        return best;
    }

    private static long key(Vector3f at, float size, int x, int y, int z) {
        long a = (long) Math.floor(at.x / size) + x & 0x1FFFFFL;
        long b = (long) Math.floor(at.y / size) + y & 0x1FFFFFL;
        long c = (long) Math.floor(at.z / size) + z & 0x1FFFFFL;
        return a << 42 | b << 21 | c;
    }

    // ---- the meshes ----

    /** Vertices of the plates, four to a face, each in its part's space; the first number is its plate, the second its side. */
    public float[] plateMesh() {
        Mesh mesh = new Mesh();
        for (Grid grid : grids) {
            Vector3f in = new Vector3f(grid.normal).mul(-THICKNESS);
            Vector3f back = new Vector3f(grid.normal).negate();
            rectangles(grid.plate, grid.nu, grid.nv, (plate, i0, j0, i1, j1) -> {
                mesh.quad(grid, i0, j0, i1, j1, new Vector3f(), grid.normal, plate, OUTER, 0.0F);
                mesh.quad(grid, i0, j0, i1, j1, in, back, plate, INNER, 0.0F);
            });
            for (int j = 0; j < grid.nv; j++) {
                for (int i = 0; i < grid.nu; i++) {
                    int plate = grid.plate[j * grid.nu + i];
                    if (plate >= 0) {
                        edges(mesh, grid, i, j, plate, in);
                    }
                }
            }
        }
        return mesh.done();
    }

    private static void edges(Mesh mesh, Grid grid, int i, int j, int plate, Vector3f in) {
        Vector3f corner = new Vector3f(grid.at).fma(i, grid.du).fma(j, grid.dv);
        if (i == 0 || grid.plate[j * grid.nu + i - 1] != plate) {
            mesh.edge(grid, i, j, corner, grid.dv, in, new Vector3f(grid.du).negate(), plate);
        }
        if (i == grid.nu - 1 || grid.plate[j * grid.nu + i + 1] != plate) {
            mesh.edge(grid, i, j, new Vector3f(corner).add(grid.du), grid.dv, in, grid.du, plate);
        }
        if (j == 0 || grid.plate[(j - 1) * grid.nu + i] != plate) {
            mesh.edge(grid, i, j, corner, grid.du, in, new Vector3f(grid.dv).negate(), plate);
        }
        if (j == grid.nv - 1 || grid.plate[(j + 1) * grid.nu + i] != plate) {
            mesh.edge(grid, i, j, new Vector3f(corner).add(grid.dv), grid.du, in, grid.dv, plate);
        }
    }

    /** @param bones the model's bones that carry something: a vertex names its bone by the place in here */
    public record Under(float[] vertices, int[] bones) {}

    /**
     * Vertices of the model that stands under the shell, each in its bone's space: the first number is the bone, the second
     * the plate over it, the third how far it reaches out of the shell, in model pixels.
     */
    public Under underMesh(EvoModel under, Skin underSkin) {
        int[] bones = under.faces().stream().filter(face -> under.partOf(face.bone()) != null)
                .mapToInt(face -> under.moving(face.bone())).distinct().sorted().toArray();
        Map<Part, List<Grid>> byPart = new HashMap<>();
        for (Face face : under.faces()) {
            Part part = under.partOf(face.bone());
            if (part != null && nodes.containsKey(part)) {
                byPart.computeIfAbsent(part, p -> new ArrayList<>()).add(new Grid(under, face, part, underSkin));
            }
        }
        Mesh mesh = new Mesh();
        byPart.forEach((part, own) -> {
            List<Vector3f> all = new ArrayList<>();
            own.forEach(grid -> {
                for (int cell = 0; cell < grid.plate.length; cell++) {
                    all.add(grid.middle(cell % grid.nu, cell / grid.nu));
                }
            });
            Box from = Box.of(all);
            for (Grid grid : own) {
                underPlates(grid, part, from, underSkin);
                int bone = under.moving(grid.face.bone());
                Matrix4f onto = under.between(grid.face.bone(), bone);
                rectangles(grid.plate, grid.nu, grid.nv, (id, i0, j0, i1, j1) ->
                        mesh.boneQuad(grid, i0, j0, i1, j1, onto, Arrays.binarySearch(bones, bone), id >> 8, (id & 255) / 8.0F));
            }
        });
        return new Under(mesh.done(), bones);
    }

    /** Two by two texels at a time: the plate over them, and in the low byte how far they reach out, in eighths of a pixel. */
    private void underPlates(Grid grid, Part part, Box from, Skin underSkin) {
        Box box = boxes.get(part);
        List<Node> shell = nodes.get(part);
        for (int j = 0; j < grid.nv; j += 2) {
            for (int i = 0; i < grid.nu; i += 2) {
                Vector3f at = grid.middle(i + 0.5F, j + 0.5F);
                Vector3f wanted = box.from(from, at);
                Node best = shell.getFirst();
                float least = Float.MAX_VALUE;
                for (Node node : shell) {
                    float off = node.at.distanceSquared(wanted) - 0.0012F * node.grid.normal.dot(grid.normal);
                    if (off < least) {
                        least = off;
                        best = node;
                    }
                }
                wanted.set(at.x, wanted.y, at.z);
                float out = wanted.sub(best.at).dot(best.grid.normal) * 16.0F;
                int id = best.grid.plate[best.cell] << 8 | Math.clamp(Math.round((out - 0.15F) * 8.0F), 0, 255);
                for (int cell = 0; cell < 4; cell++) {
                    int x = i + (cell & 1);
                    int y = j + (cell >> 1);
                    if (x < grid.nu && y < grid.nv && underSkin.opaque(grid.texelX(x, underSkin), grid.texelY(y, underSkin))) {
                        grid.plate[y * grid.nu + x] = id;
                    }
                }
            }
        }
    }

    private interface Rectangle {
        void take(int id, int i0, int j0, int i1, int j1);
    }

    /** The cells of the same id in as few rectangles as a simple sweep finds. */
    private static void rectangles(int[] ids, int nu, int nv, Rectangle out) {
        boolean[] done = new boolean[ids.length];
        for (int j = 0; j < nv; j++) {
            for (int i = 0; i < nu; i++) {
                int id = ids[j * nu + i];
                if (id < 0 || done[j * nu + i]) {
                    continue;
                }
                int i1 = i + 1;
                while (i1 < nu && ids[j * nu + i1] == id && !done[j * nu + i1]) {
                    i1++;
                }
                int j1 = j + 1;
                while (j1 < nv && row(ids, done, nu, j1, i, i1, id)) {
                    j1++;
                }
                for (int y = j; y < j1; y++) {
                    Arrays.fill(done, y * nu + i, y * nu + i1, true);
                }
                out.take(id, i, j, i1, j1);
            }
        }
    }

    private static boolean row(int[] ids, boolean[] done, int nu, int j, int i0, int i1, int id) {
        for (int i = i0; i < i1; i++) {
            if (ids[j * nu + i] != id || done[j * nu + i]) {
                return false;
            }
        }
        return true;
    }

    private static final class Mesh {
        private float[] data = new float[1 << 16];
        private int size;

        void quad(Grid grid, int i0, int j0, int i1, int j1, Vector3f off, Vector3f normal, float a, float b, float c) {
            for (int k = 0; k < 4; k++) {
                int i = k == 0 || k == 3 ? i0 : i1;
                int j = k < 2 ? j0 : j1;
                Vector3f at = new Vector3f(grid.at).fma(i, grid.du).fma(j, grid.dv).add(off);
                vertex(at, normal, u(grid, i), v(grid, j), a, b, c);
            }
        }

        void boneQuad(Grid grid, int i0, int j0, int i1, int j1, Matrix4f onto, int bone, float plate, float out) {
            Face face = grid.face;
            Vector3f normal = onto.transformDirection(face.normal(), new Vector3f()).normalize();
            for (int k = 0; k < 4; k++) {
                int i = k == 0 || k == 3 ? i0 : i1;
                int j = k < 2 ? j0 : j1;
                Vector3f at = new Vector3f(face.at()).fma((float) i / grid.nu, face.alongU()).fma((float) j / grid.nv, face.alongV());
                vertex(onto.transformPosition(at), normal, u(grid, i), v(grid, j), bone, plate, out);
            }
        }

        /** The wall between a plate's two sides along one edge of a texel, in that texel's colour. */
        void edge(Grid grid, int i, int j, Vector3f from, Vector3f along, Vector3f in, Vector3f outward, float plate) {
            Vector3f normal = new Vector3f(outward).normalize();
            float u = u(grid, i + 0.5F);
            float v = v(grid, j + 0.5F);
            // a hair inside, or it would lie in the very plane of the cube's next face
            Vector3f at = new Vector3f(from).fma(-WALL_INSET, normal);
            vertex(at, normal, u, v, plate, EDGE, 0.0F);
            vertex(new Vector3f(at).add(along), normal, u, v, plate, EDGE, 0.0F);
            vertex(new Vector3f(at).add(along).add(in), normal, u, v, plate, EDGE, 0.0F);
            vertex(new Vector3f(at).add(in), normal, u, v, plate, EDGE, 0.0F);
        }

        private static float u(Grid grid, float i) {
            return grid.face.u0() + (grid.face.u1() - grid.face.u0()) * i / grid.nu;
        }

        private static float v(Grid grid, float j) {
            return grid.face.v0() + (grid.face.v1() - grid.face.v0()) * j / grid.nv;
        }

        private void vertex(Vector3f at, Vector3f normal, float u, float v, float a, float b, float c) {
            if (size + FLOATS > data.length) {
                data = Arrays.copyOf(data, data.length * 2);
            }
            float[] row = {at.x, at.y, at.z, normal.x, normal.y, normal.z, u, v, a, b, c};
            System.arraycopy(row, 0, data, size, FLOATS);
            size += FLOATS;
        }

        float[] done() {
            return Arrays.copyOf(data, size);
        }
    }
}
