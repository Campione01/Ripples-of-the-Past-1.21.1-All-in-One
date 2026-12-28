package rotp.addons.twoh.overwrite.area;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

import net.minecraft.Util;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import rotp.addons.twoh.overwrite.area.AreaPicturePayload.Piece;
import rotp.addons.twoh.overwrite.area.AreaPicturePayload.Stage;
import rotp.addons.twoh.overwrite.rewind.OverwriteRewind;
import rotp.core.api.history.AreaHistory;
import rotp.core.api.history.AreaShape;

/** A place that is about to go back, from the press until its charge ends, and what everybody near sees of it. */
final class AreaPress {
    /** How long before the end the blocks set out. */
    private static final int PIECES_TICKS = 30;
    /** Of all blocks that change, so many are looked through for each viewer's own. */
    private static final int MOST_KNOWN_PIECES = 8_192;
    /** From the middle of the largest place to its edge. */
    private static final int PIECES_RANGE_BLOCKS = AreaOverwrites.RANGES_BLOCKS.getLast();
    /** How far from its edge a circle can be seen. */
    private static final int RING_RANGE_BLOCKS = 64;
    private static int lastId;

    private final int id = ++lastId;
    private final ServerLevel level;
    private final AreaLooks.Look look;
    private final long endsAt;
    private boolean piecesShown;

    AreaPress(ServerPlayer writer, AreaLooks.Look look, int chargeTicks) {
        this.level = writer.serverLevel();
        this.look = look;
        this.endsAt = level.getGameTime() + chargeTicks;
        // for five seconds, longer than any line
        if (look.place().note() != null) AreaHistory.fetch(level.getServer(), look.place().note());
        show(id, Stage.BEGINS, level, look.place().shape(), chargeTicks, viewer -> List.of());
    }

    AreaLooks.Look look() {
        return look;
    }

    void tick() {
        long left = endsAt - level.getGameTime();
        if (piecesShown || left > PIECES_TICKS) return;
        piecesShown = true;
        var pieces = pieces();
        show(id, Stage.COMES, level, look.place().shape(), (int) Math.max(0, left), viewer -> near(pieces, viewer));
    }

    void end(boolean written) {
        show(id, written ? Stage.WRITTEN : Stage.STOPPED, level, look.place().shape(), 0, viewer -> List.of());
    }

    private static void show(int id, Stage stage, ServerLevel level, AreaShape shape, int ticks,
            Function<ServerPlayer, List<Piece>> pieces) {
        double sight = shape.radiusBlocks() + RING_RANGE_BLOCKS;
        for (var viewer : level.players()) {
            if (viewer.blockPosition().distSqr(shape.centre()) > sight * sight) continue;
            new AreaPicturePayload(id, stage, shape.centre(), shape.radiusBlocks(), ticks, pieces.apply(viewer)).send(viewer);
        }
    }

    /** In no order. Only what flies through the open or stands in it: the rest changes unseen. */
    private List<Piece> pieces() {
        var random = RandomSource.create();
        var pieces = new ArrayList<Piece>();
        int[] seen = {0};
        OverwriteRewind.onOnePlace(() -> look.plan().visitBlocks((pos, now, then) -> {
            var piece = piece(pos, now, then);
            if (piece == null) return;
            seen[0]++;
            if (pieces.size() < MOST_KNOWN_PIECES) {
                pieces.add(piece);
            } else {
                int slot = random.nextInt(seen[0]);
                if (slot < MOST_KNOWN_PIECES) pieces.set(slot, piece);
            }
        }));
        Util.shuffle(pieces, random);
        return pieces;
    }

    private static Piece piece(BlockPos pos, BlockState now, BlockState then) {
        boolean open = now.canBeReplaced();
        if (open && isSeen(then)) return new Piece(pos, then, true);
        return !open && isSeen(now) && then.canBeReplaced() ? new Piece(pos, now, false) : null;
    }

    private static boolean isSeen(BlockState state) {
        return state.getRenderShape() != RenderShape.INVISIBLE;
    }

    private static List<Piece> near(List<Piece> pieces, ServerPlayer viewer) {
        var eyes = viewer.getEyePosition();
        return pieces.stream().filter(piece -> piece.pos().closerToCenterThan(eyes, PIECES_RANGE_BLOCKS))
                .limit(AreaPicturePayload.MOST_PIECES).toList();
    }
}
