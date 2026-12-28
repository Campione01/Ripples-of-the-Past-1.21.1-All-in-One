package rotp.addons.twoh.client.overwrite;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

import javax.annotation.Nullable;

import rotp.addons.twoh.client.overwrite.OwCodes.TargetKind;
import rotp.addons.twoh.overwrite.OverwritePosition;
import rotp.addons.twoh.overwrite.position.PositionInput;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;

/**
 * Where a position overwrite sends its target (audit C9; PROPOSAL-50-v2 by ADDENDUM-53): Banish to the crosshair or to
 * typed coordinates (another dimension with the legs), Recall to one of his saved return points or saving one where he
 * stands, Momentum stopping or throwing along his view, Swap with himself or with a second marked target. Pure: the page
 * gives it where he stands, his view, his saved points and his mark rows, and sends what {@link #input} and
 * {@link #secondRow} say in the same Operation as the quote and the inscription (the server plans with it as sent).
 */
public final class PositionChoice {
    public enum Way { CROSSHAIR, COORDINATES, GO_BACK, SAVE_HERE, STOP, THROW, WITH_YOU, WITH_MARK }

    /** The server keeps at most four return points (OverwritePosition.returnSlots). */
    public static final int MAX_SLOTS = 4;
    /** Coordinates past this are refused here already (the world border is 29,999,984). */
    static final double MAX_HORIZONTAL = 30_000_000;
    static final double MAX_VERTICAL = 4_096;

    /** A return point as the server last sent it (CorpseLimitsPayload.returnPoints). */
    public record Saved(int slot, ResourceLocation dimension, Vec3 position) {}

    private final Map<String, Way> chosen = new HashMap<>();
    @Nullable
    private ResourceLocation dimension;
    private String x = "";
    private String y = "";
    private String z = "";
    private int slot;
    private int second = -1;

    /** The ways an operation offers on a target, its default first; none for an operation without a destination. */
    public static List<Way> ways(String op, TargetKind kind) {
        return switch (op) {
            case "pos_banish" -> List.of(Way.CROSSHAIR, Way.COORDINATES);
            // only he can stand where a point is saved; a marked target is only sent back to one
            case "pos_recall" -> kind == TargetKind.SELF ? List.of(Way.GO_BACK, Way.SAVE_HERE) : List.of(Way.GO_BACK);
            case "pos_momentum" -> List.of(Way.STOP, Way.THROW);
            case "pos_swap" -> List.of(Way.WITH_YOU, Way.WITH_MARK);
            default -> List.of();
        };
    }

    public static boolean takesDestination(String op) {
        return !ways(op, TargetKind.SELF).isEmpty();
    }

    /**
     * The way chosen for this operation and target, else its default. Recall on himself starts at saving a point while
     * the chosen slot is empty, since going back to nothing is refused. A slot that holds a point, in whatever world,
     * starts at going back: one press never writes over it, and the page says what the way there lacks.
     */
    @Nullable
    public Way way(String op, TargetKind kind, List<Saved> saved) {
        List<Way> offered = ways(op, kind);
        if (offered.isEmpty()) {
            return null;
        }
        Way way = chosen.get(op);
        if (way != null && offered.contains(way)) {
            return way;
        }
        if ("pos_recall".equals(op) && saved(saved, slot) == null && offered.contains(Way.SAVE_HERE)) {
            return Way.SAVE_HERE;
        }
        return offered.getFirst();
    }

    public void choose(String op, Way way) {
        chosen.put(op, way);
    }

    // ---------------------------------------------------------------------------------------------- the details
    @Nullable
    public ResourceLocation dimension() {
        return dimension;
    }

    public void dimension(ResourceLocation id) {
        dimension = id;
    }

    public String x() {
        return x;
    }

    public String y() {
        return y;
    }

    public String z() {
        return z;
    }

    public void coordinates(String x, String y, String z) {
        this.x = x.trim();
        this.y = y.trim();
        this.z = z.trim();
    }

    /** Coordinates start where he stands, in his dimension, the first time they are offered. */
    public void fill(Vec3 here, ResourceLocation hereDimension) {
        if (dimension == null) {
            dimension = hereDimension;
        }
        if (x.isEmpty() && y.isEmpty() && z.isEmpty()) {
            x = Integer.toString((int) Math.floor(here.x));
            y = Integer.toString((int) Math.floor(here.y));
            z = Integer.toString((int) Math.floor(here.z));
        }
    }

    public int slot() {
        return slot;
    }

    public void slot(int value) {
        slot = Math.clamp(value, 0, MAX_SLOTS - 1);
    }

    public int second() {
        return second;
    }

    public void second(int row) {
        second = row;
    }

    /** A new page: the second mark named a row of the old one. */
    public void newPage() {
        second = -1;
    }

    // ---------------------------------------------------------------------------------------------- what goes out
    /**
     * The wire's input: the crosshair, the parsed coordinates, a return slot to use or save, or a throw along his view;
     * null for a stop and both swaps, and while typed coordinates do not read (the page then shows why, not a price).
     * The plain input goes out as null because the wire writes PositionInput.Default and null alike and reads both
     * back as null: a quote sent with Default would never match its own echo and its price would never show.
     */
    @Nullable
    public PositionInput input(Way way, Vec3 here, ResourceLocation hereDimension, Vec3 look) {
        return switch (way) {
            case CROSSHAIR -> PositionInput.Crosshair.INSTANCE;
            case COORDINATES -> {
                Vec3 at = parse(x, y, z, here);
                yield at == null ? null
                        : new PositionInput.Coordinates(dimension != null ? dimension : hereDimension, at);
            }
            case GO_BACK -> new PositionInput.ReturnPoint(slot, false);
            case SAVE_HERE -> new PositionInput.ReturnPoint(slot, true);
            case THROW -> new PositionInput.Throw(look);
            case STOP, WITH_YOU, WITH_MARK -> null;
        };
    }

    /** The second marked target's row: only a swap with a mark names one. */
    public int secondRow(Way way) {
        return way == Way.WITH_MARK ? second : -1;
    }

    /**
     * What the Saint's Corpse must allow for this way (CorpseLimitsPayload values; the page shows the part that lifts
     * it): another dimension, typed or the one the chosen slot's point lies in, a throw, a marked pair, a slot past the
     * first, a marked target sent back. Where no recall leads, no part of it opens the way ({@link #problem}).
     */
    public Predicate<Map<String, Double>> requirement(Way way, TargetKind kind, ResourceLocation hereDimension,
            List<Saved> saved) {
        return switch (way) {
            case COORDINATES -> dimension == null || dimension.equals(hereDimension) ? values -> true
                    : values -> on(values, "cross_dimension");
            case THROW -> values -> on(values, "throw");
            case WITH_MARK -> values -> on(values, "marked_pair");
            case GO_BACK, SAVE_HERE -> {
                int s = slot;
                Saved point = way == Way.GO_BACK ? saved(saved, s) : null;
                boolean across = point != null && !point.dimension().equals(hereDimension)
                        && !OverwritePosition.recallCloses(hereDimension, point.dimension());
                yield values -> number(values, "slots", 1) > s && (!across || on(values, "cross_dimension"))
                        && (kind == TargetKind.SELF || on(values, "marked_target"));
            }
            default -> values -> true;
        };
    }

    /**
     * Why it cannot be written yet, as the key's last word under gui.rotp_twoh.position.problem, or null: coordinates
     * that do not read, an empty slot or one no recall leads to, no second mark (or the target itself).
     */
    @Nullable
    public String problem(Way way, TargetKind kind, int row, Vec3 here, ResourceLocation hereDimension,
            List<Saved> saved, Set<Integer> markRows) {
        return switch (way) {
            case COORDINATES -> parse(x, y, z, here) == null ? "coordinates" : null;
            case GO_BACK -> {
                Saved point = saved(saved, slot);
                yield point == null ? "slot_empty"
                        : OverwritePosition.recallCloses(hereDimension, point.dimension()) ? "slot_elsewhere" : null;
            }
            case WITH_MARK -> second < 0 || !markRows.contains(second) || kind == TargetKind.MARK && second == row
                    ? "second" : null;
            default -> null;
        };
    }

    /** Where a position operation sends its target: the wire's input, and the second marked row of a swap. */
    public record Destination(@Nullable PositionInput input, int secondRow) {}

    /**
     * The destinations the operation can be written with now, the chosen one first: each way that lacks nothing, every
     * point he saved, and where he stands. None for another operation, or one that no way leads anywhere for.
     */
    public List<Destination> offers(String op, TargetKind kind, List<Saved> saved, Vec3 here,
            ResourceLocation hereDimension, Vec3 look) {
        Saved point = saved(saved, slot);
        Way first = way(op, kind, saved);
        Set<Destination> out = new LinkedHashSet<>();
        if (first != null && !lacks(first, point, here)) {
            out.add(destination(first, here, hereDimension, look));
        }
        for (Way way : ways(op, kind)) {
            if (way == Way.GO_BACK) {
                saved.forEach(each -> out.add(new Destination(new PositionInput.ReturnPoint(each.slot(), false), -1)));
                continue;
            }
            if (!lacks(way, point, here)) {
                out.add(destination(way, here, hereDimension, look));
            }
            if (way == Way.COORDINATES) {
                // the block he stands in, so that a step within it asks nothing new
                out.add(new Destination(new PositionInput.Coordinates(hereDimension,
                        Vec3.atBottomCenterOf(BlockPos.containing(here))), -1));
            }
        }
        return List.copyOf(out);
    }

    private Destination destination(Way way, Vec3 here, ResourceLocation hereDimension, Vec3 look) {
        return new Destination(input(way, here, hereDimension, look), secondRow(way));
    }

    private boolean lacks(Way way, @Nullable Saved point, Vec3 here) {
        return switch (way) {
            case COORDINATES -> parse(x, y, z, here) == null;
            case GO_BACK -> point == null;
            case WITH_MARK -> second < 0;
            default -> false;
        };
    }

    // ---------------------------------------------------------------------------------------------- the lists
    private static final List<ResourceLocation> VANILLA = List.of(ResourceLocation.withDefaultNamespace("overworld"),
            ResourceLocation.withDefaultNamespace("the_nether"), ResourceLocation.withDefaultNamespace("the_end"));

    /**
     * The dimensions in the order the page offers them: his own first, then the vanilla three, then the rest by id (a
     * large pack names dozens, so the ones he uses most come first and the rest are found by typing). A world that no
     * overwrite leads to is left out.
     */
    public static List<ResourceLocation> orderDimensions(Collection<ResourceLocation> all, ResourceLocation here) {
        List<ResourceLocation> out = new ArrayList<>(new java.util.LinkedHashSet<>(all));
        out.removeIf(dimension -> OverwritePosition.recallCloses(here, dimension));
        if (!out.contains(here)) {
            out.add(here);
        }
        out.sort(Comparator.comparing((ResourceLocation d) -> !d.equals(here))
                .thenComparingInt(d -> VANILLA.contains(d) ? VANILLA.indexOf(d) : VANILLA.size())
                .thenComparing(ResourceLocation::toString));
        return out;
    }

    /** Whether any of the names holds what he typed, case, spaces and underscores aside; nothing typed keeps everything. */
    public static boolean matches(String query, String... names) {
        String q = fold(query);
        if (q.isEmpty()) {
            return true;
        }
        for (String name : names) {
            if (name != null && fold(name).contains(q)) {
                return true;
            }
        }
        return false;
    }

    private static String fold(String text) {
        // "the nether" finds minecraft:the_nether
        return text.toLowerCase(Locale.ROOT).replace(" ", "").replace("_", "");
    }

    /** The next page of a chip list that showed {@code shown} of {@code total} from {@code offset}; past the end, the first. */
    /**
     * What a quick-wheel slot says about a pinned position operation's destination (the server keeps it since
     * TWOH-LIMITS 12-03): the key under {@code gui.rotp_twoh.position} and its arguments (a slot counts from 1,
     * coordinates are the dimension and the block). A throw and a point that is saved go by the name of their way. Null
     * when the pin keeps the operation's default.
     */
    public record Pinned(String key, List<Object> args) {}

    @Nullable
    public static Pinned pinned(@Nullable PositionInput input) {
        return switch (input) {
            case null -> null;
            case PositionInput.ReturnPoint r -> r.save() ? new Pinned("way.save_here", List.of())
                    : new Pinned("pinned.go_back", List.of(r.slot() + 1));
            case PositionInput.Coordinates c -> new Pinned("pinned.coordinates", List.of(c.dimension(),
                    (int) Math.floor(c.position().x), (int) Math.floor(c.position().y), (int) Math.floor(c.position().z)));
            case PositionInput.Crosshair c -> new Pinned("pinned.crosshair", List.of());
            case PositionInput.Throw t -> new Pinned("way.throw", List.of());
            case PositionInput.Default d -> null;
        };
    }

    public static int nextOffset(int offset, int shown, int total) {
        int next = offset + Math.max(1, shown);
        return next < total ? next : 0;
    }

    @Nullable
    public static Saved saved(List<Saved> saved, int slot) {
        for (Saved point : saved) {
            if (point.slot() == slot) {
                return point;
            }
        }
        return null;
    }

    /**
     * Typed coordinates: a number, "~" for where he stands on that axis or "~n" from there; a whole x or z stands for
     * its block's centre. Null when an axis does not read or lies past the world.
     */
    @Nullable
    static Vec3 parse(String x, String y, String z, Vec3 here) {
        Double px = axis(x, here.x, true);
        Double py = axis(y, here.y, false);
        Double pz = axis(z, here.z, true);
        if (px == null || py == null || pz == null || Math.abs(px) > MAX_HORIZONTAL || Math.abs(pz) > MAX_HORIZONTAL
                || Math.abs(py) > MAX_VERTICAL) {
            return null;
        }
        return new Vec3(px, py, pz);
    }

    @Nullable
    private static Double axis(String text, double here, boolean centre) {
        String t = text.trim();
        if (t.isEmpty()) {
            return null;
        }
        boolean relative = t.startsWith("~");
        String number = relative ? t.substring(1) : t;
        double value;
        if (number.isEmpty()) {
            value = 0;
        }
        else {
            try {
                value = Double.parseDouble(number);
            } catch (NumberFormatException e) {
                return null;
            }
            if (!Double.isFinite(value)) {
                return null;
            }
        }
        if (relative) {
            return here + value;
        }
        boolean whole = number.indexOf('.') < 0 && number.indexOf('e') < 0 && number.indexOf('E') < 0;
        return centre && whole ? value + 0.5 : value;
    }

    private static boolean on(Map<String, Double> values, String key) {
        return number(values, key, 0) != 0;
    }

    private static double number(Map<String, Double> values, String key, double fallback) {
        Double value = values.get(key);
        return value != null ? value : fallback;
    }
}
