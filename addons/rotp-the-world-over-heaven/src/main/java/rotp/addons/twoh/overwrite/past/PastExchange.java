package rotp.addons.twoh.overwrite.past;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import com.google.common.math.IntMath;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;
import rotp.addons.twoh.overwrite.past.PastBack.Answer;
import rotp.addons.twoh.overwrite.past.PastBack.Cells;
import rotp.addons.twoh.overwrite.past.PastBack.Deal;
import rotp.addons.twoh.overwrite.past.PastBack.Facet;
import rotp.addons.twoh.overwrite.past.PastBack.Given;
import rotp.addons.twoh.overwrite.past.PastBack.Returns;
import rotp.addons.twoh.overwrite.past.PastBack.Taken;
import rotp.addons.twoh.overwrite.past.PastBack.Tie;
import rotp.addons.twoh.overwrite.past.PastCells.Cell;
import rotp.addons.twoh.overwrite.past.PastClaims.Found;
import rotp.core.api.history.WorldHistory;

/**
 * Takes back what a rewrite exchanged: what came goes again, and what went comes back for it. By hand that is done whole or not at
 * all. What ends by itself goes back as far as its parts are still whole, and the rest stays on both sides as it is. So nothing is
 * there twice and nobody loses anything. All of it is looked for before any of it is moved. Server thread.
 */
final class PastExchange {
    /** One exchange that can go back, and what has been found that goes again. */
    private record Way(Tie tie, List<Found> goes) {
        /**
         * Moves what another mod may keep from coming, and before that what goes out of a bag, so that there is room.
         *
         * @param back gets what takes each of these moves back, the last one first
         * @return false when something could not come
         */
        boolean move(PastScene scene, Deque<Runnable> back) {
            for (Found thing : goes) {
                if (thing.holder() == null) continue;
                back.push(PastPockets.asItIs(thing.holder()));
                thing.take().run();
            }
            for (Taken thing : tie.only(Taken.class)) {
                Runnable away = thing.comesBack(scene);
                if (away == null) return false;
                back.push(away);
            }
            return true;
        }

        /** Moves the rest, once nothing can fail any longer: another mod may not let it lie there again. */
        void finish(PastScene scene) {
            for (Found thing : goes) {
                if (thing.holder() == null) thing.take().run();
            }
            for (Facet<?> facet : tie.only(Facet.class)) facet.undo(scene);
        }
    }

    private PastExchange() {}

    /**
     * These pieces as one: the blocks among them for all the others, or without blocks things for things.
     *
     * @param owner through whose bag they went
     */
    static PastBack of(UUID owner, List<PastBack> pieces) {
        for (PastBack piece : pieces) {
            if (piece instanceof Cells blocks) {
                return blocks.with(new Tie(blocks.cells().cells().stream().map(Cell::pos).toList(),
                        pieces.stream().filter(other -> other != blocks).toList()));
            }
        }
        var all = new Tie(List.of(), pieces);
        return new Deal(owner, all.only(Given.class), all.only(Taken.class));
    }

    static Answer undo(Deal deal, PastScene scene) {
        List<List<Given>> came = kinds(deal.came(), Given::stack);
        List<List<Taken>> went = kinds(deal.went(), Taken::stack);
        // Several trades that were told as one can be told apart again by what all their numbers have in common.
        int parts = Stream.concat(came.stream().map(kind -> count(kind, Given::stack)), went.stream().map(kind -> count(kind, Taken::stack)))
                .reduce(0, IntMath::gcd);
        List<ItemEntity> heaps = Given.heaps(deal.came(), scene.server());
        for (int whole = parts; whole > 0; whole--) {
            Way way = way(came, went, whole, parts, heaps, scene);
            var back = new ArrayDeque<Runnable>();
            if (way != null && way.move(scene, back)) {
                way.finish(scene);
                return whole == parts ? Answer.DONE : Answer.PARTLY;
            }
            back.forEach(Runnable::run);
            if (scene.byHand()) return Answer.KEPT;
        }
        return Answer.MISSING;
    }

    /** So many of all the parts, or null when one of them is not there or has no place. */
    @Nullable
    private static Way way(List<List<Given>> came, List<List<Taken>> went, int whole, int parts, List<ItemEntity> heaps, PastScene scene) {
        var claims = new PastClaims();
        var goes = new ArrayList<Found>();
        for (List<Given> kind : came) {
            int missing = count(kind, Given::stack) / parts * whole;
            for (Given piece : kind) missing = piece.find(scene, claims, heaps, missing, goes::add);
            if (missing > 0) return null;
        }
        var comes = new ArrayList<PastBack>();
        for (List<Taken> kind : went) {
            int left = count(kind, Taken::stack) / parts * whole;
            for (Taken piece : kind) {
                int some = Math.min(left, piece.stack().getCount());
                if (some == 0) continue;
                if (!piece.hasPlace(scene)) return null;
                comes.add(new Taken(piece.being(), piece.stack().copyWithCount(some), piece.from()));
                left -= some;
            }
        }
        return new Way(new Tie(List.of(), comes), goes);
    }

    private static <T> List<List<T>> kinds(List<T> pieces, Function<T, ItemStack> stack) {
        var kinds = new ArrayList<List<T>>();
        for (T piece : pieces) {
            List<T> kind = kinds.stream().filter(known -> ItemStack.isSameItemSameComponents(stack.apply(known.getFirst()), stack.apply(piece)))
                    .findFirst().orElse(null);
            if (kind == null) kinds.add(kind = new ArrayList<>());
            kind.add(piece);
        }
        return kinds;
    }

    private static <T> int count(List<T> pieces, Function<T, ItemStack> stack) {
        return pieces.stream().map(stack).mapToInt(ItemStack::getCount).sum();
    }

    /** Blocks that were exchanged for nothing go back one by one, as far as nobody has changed their place since. */
    static Answer undo(Cells blocks, PastScene scene) {
        PastCells cells = blocks.cells();
        ServerLevel level = blocks.world(scene.server());
        // The ground is gone with all that stood on it. Only the body that went for its blocks can still come, without them.
        if (level == null) return blocks.only(Returns.class).stream().findFirst().map(body -> body.undo(scene)).orElse(Answer.MISSING);
        Map<BlockPos, Cell> at = cells.cells().stream().collect(Collectors.toMap(Cell::pos, Function.identity()));
        // Things of several blocks can lie in one heap by now.
        List<ItemEntity> heaps = Given.heaps(blocks.only(Given.class), scene.server());
        var claims = new PastClaims();
        var ways = new ArrayList<Way>();
        var left = new HashSet<BlockPos>();
        int broken = 0;
        for (Tie tie : blocks.ties()) {
            List<Cell> its = tie.places().stream().map(at::get).toList();
            if (isBack(level, its, tie, scene)) {
                left.addAll(tie.places());
                continue;
            }
            Way way = way(level, its, tie, heaps, claims, scene);
            if (way != null) {
                ways.add(way);
                continue;
            }
            if (scene.byHand()) return Answer.KEPT;
            left.addAll(tie.places());
            broken += its.size();
        }
        PastBlocks.Put put;
        while (true) {
            put = PastBlocks.put(level, cells.without(left), null);
            var back = new ArrayDeque<Runnable>();
            Way failed = failed(ways, put.back(), scene, back);
            if (failed == null) break;
            back.forEach(Runnable::run);
            PastBlocks.restore(level, put.back(), null);
            if (scene.byHand()) return Answer.KEPT;
            ways.remove(failed);
            left.addAll(failed.tie().places());
            broken += failed.tie().places().size();
        }
        ways.forEach(way -> way.finish(scene));
        List<BlockPos> filled = put.back().filled();
        if (!filled.isEmpty()) WorldHistory.tellWritten(level, filled, scene.since());
        int kept = put.kept() + broken;
        return kept == 0 ? Answer.DONE : kept < cells.count() ? Answer.PARTLY : put.kept() > 0 ? Answer.KEPT : Answer.MISSING;
    }

    /** Whether somebody has brought it about already: the blocks are as they were, and nothing has to move for it. */
    private static boolean isBack(ServerLevel level, List<Cell> its, Tie tie, PastScene scene) {
        return its.stream().allMatch(cell -> PastBlocks.isThere(level, cell)) && tie.pieces().stream()
                .allMatch(piece -> piece instanceof Given || piece instanceof Facet<?> facet && facet.isBack(scene));
    }

    /** Null when what has to go for it is not there any more, or what comes back has no place. */
    @Nullable
    private static Way way(ServerLevel level, List<Cell> its, Tie tie, List<ItemEntity> heaps, PastClaims claims, PastScene scene) {
        if (!its.stream().allMatch(cell -> PastBlocks.canGoBack(level, cell))) return null;
        var goes = new ArrayList<Found>();
        for (PastBack piece : tie.pieces()) {
            boolean ready = switch (piece) {
                case Given given -> given.find(scene, claims, heaps, given.stack().getCount(), goes::add) == 0;
                case Taken taken -> taken.hasPlace(scene);
                case Facet<?> facet -> facet.isStill(scene);
                // There is room for a body only once the blocks are gone, see failed.
                case Returns returns -> true;
                default -> false;
            };
            if (!ready) return null;
        }
        return new Way(tie, goes);
    }

    /**
     * The first one whose blocks, things or body did not come after all, or null when all of them have.
     *
     * @param back see {@link Way#move}
     */
    @Nullable
    private static Way failed(List<Way> ways, PastCells came, PastScene scene, Deque<Runnable> back) {
        var places = came.cells().stream().map(Cell::pos).collect(Collectors.toSet());
        for (Way way : ways) {
            if (!places.containsAll(way.tie().places()) || !way.move(scene, back)) return way;
        }
        for (Way way : ways) {
            if (!way.tie().only(Returns.class).stream().allMatch(body -> body.undo(scene) == Answer.DONE)) return way;
        }
        return null;
    }
}
