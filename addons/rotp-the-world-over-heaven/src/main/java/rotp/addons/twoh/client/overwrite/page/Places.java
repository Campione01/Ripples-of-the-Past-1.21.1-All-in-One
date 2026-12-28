package rotp.addons.twoh.client.overwrite.page;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

import javax.annotation.Nullable;

import rotp.addons.twoh.client.overwrite.CorpseLimitText;
import rotp.addons.twoh.client.overwrite.OwCodes.TargetKind;
import rotp.addons.twoh.client.overwrite.OwModel;
import rotp.addons.twoh.client.overwrite.OwModel.OpDef;
import rotp.addons.twoh.client.overwrite.PositionChoice;
import rotp.addons.twoh.client.overwrite.PositionChoice.Destination;
import rotp.addons.twoh.client.overwrite.PositionChoice.Saved;
import rotp.addons.twoh.client.overwrite.PositionChoice.Way;
import rotp.addons.twoh.overwrite.position.PositionInput;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;

/**
 * Where his position operations send their target, as he has chosen it (audit C9): the quote, the write and the pin of
 * one carry the same destination, so the price shown is the price of that very place. Any other operation has none.
 * Draws nothing.
 */
public abstract class Places {
    private PositionChoice choice = new PositionChoice();

    /** Where he stands, in blocks. */
    protected abstract Vec3 here();

    /** The dimension he is in. */
    protected abstract ResourceLocation world();

    protected abstract Vec3 look();

    /** His return points as the server last sent them. */
    protected abstract List<Saved> saved();

    PositionChoice choice() {
        return choice;
    }

    /** What he typed and chose belongs to a world he has left. */
    void forget() {
        choice = new PositionChoice();
    }

    // ---------------------------------------------------------------------------------------------- what goes out
    /** The way he has chosen; null for an operation without one. */
    @Nullable
    Way way(OpDef op, TargetKind kind) {
        return choice.way(op.id().getPath(), kind, saved());
    }

    /** The destinations the list tries, the chosen one first; none for an operation without one. */
    public List<Destination> offers(OpDef op, TargetKind kind) {
        String path = op.id().getPath();
        return PositionChoice.takesDestination(path) ? choice.offers(path, kind, saved(), here(), world(), look())
                : List.of();
    }

    /** The destination a quote, a write and a pin carry alike; null for the plain one and for none. */
    @Nullable
    public PositionInput input(OpDef op, TargetKind kind) {
        Way way = way(op, kind);
        return way == null ? null : choice.input(way, here(), world(), look());
    }

    /** The second marked target's row; -1 for none. */
    public int secondRow(OpDef op, TargetKind kind) {
        Way way = way(op, kind);
        return way == null ? -1 : choice.secondRow(way);
    }

    // ---------------------------------------------------------------------------------------------- what holds it back
    /** What he has to name before it can be written (coordinates, a saved point, the second mark); null for nothing. */
    @Nullable
    public Component missing(OpDef op, TargetKind kind, int row, OwModel.Page page) {
        Way way = way(op, kind);
        String problem = way == null ? null : choice.problem(way, kind, row, here(), world(), saved(), bodies(page));
        return problem == null ? null : Component.translatable("gui.rotp_twoh.position.problem." + problem);
    }

    /** The marks that have a body; an erased one has none until Restore Truth brings it back. */
    private static Set<Integer> bodies(OwModel.Page page) {
        Set<Integer> rows = new HashSet<>();
        for (OwModel.MarkRow mark : page.marks()) {
            if (!mark.erased()) {
                rows.add(mark.row());
            }
        }
        return rows;
    }

    /** What of the Saint's Corpse would open the chosen way as it is set now; null when it is open. */
    @Nullable
    public Component lock(OpDef op, TargetKind kind) {
        Way way = way(op, kind);
        return way == null ? null : lock(op, choice.requirement(way, kind, world(), saved()));
    }

    /** What would open a way before anything of it is set; coordinates are always open, since only another world is shut. */
    @Nullable
    Component wayLock(OpDef op, TargetKind kind, Way way) {
        return way == Way.COORDINATES ? null : lock(op, choice.requirement(way, kind, world(), saved()));
    }

    /** What would open each return slot for this way, by the slot's place; null where it is open. */
    List<Component> slotLocks(OpDef op, TargetKind kind, Way way) {
        List<Saved> saved = saved();
        int chosen = choice.slot();
        List<Component> locks = new ArrayList<>();
        for (int slot = 0; slot < PositionChoice.MAX_SLOTS; slot++) {
            choice.slot(slot);
            locks.add(lock(op, choice.requirement(way, kind, world(), saved)));
        }
        choice.slot(chosen);
        return locks;
    }

    /** What would open another dimension than his; null when they are open. */
    @Nullable
    Component worldLock(OpDef op) {
        return lock(op, values -> values.getOrDefault("cross_dimension", 0.0) != 0);
    }

    @Nullable
    private static Component lock(OpDef op, Predicate<Map<String, Double>> needs) {
        return needs.test(CorpseLimitText.values(op.id())) ? null : CorpseLimitText.unlock(op.id(), needs).reason();
    }
}
