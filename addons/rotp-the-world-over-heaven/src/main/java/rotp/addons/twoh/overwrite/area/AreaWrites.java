package rotp.addons.twoh.overwrite.area;

import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;

import net.minecraft.core.GlobalPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.phys.AABB;
import org.jetbrains.annotations.Nullable;
import rotp.addons.twoh.overwrite.rewind.OverwriteRewind;
import rotp.core.api.history.AreaEntry;
import rotp.core.api.history.AreaHistory;
import rotp.core.api.history.AreaLabel;
import rotp.core.api.history.AreaRefusal;
import rotp.core.api.history.WorldHistory;

/** The noted places and the places that went back, for the lists of what somebody wrote, and their undo. Server thread. */
public final class AreaWrites {
    /**
     * @param noted  a place that is noted down; otherwise one that went back
     * @param writer null for nobody
     * @param centre the middle of the circle
     */
    public record Row(UUID id, ResourceLocation operation, boolean noted, @Nullable UUID writer, Component name,
            GlobalPos centre, AABB bounds, long gameTime) {}

    public enum Undone {
        DONE,
        /** Some of it is not loaded yet, or something else is being written just now. Ask again. */
        NOT_YET,
        /** All that it had changed is something else by now. There is nothing left to undo. */
        NOTHING_LEFT,
        MISSING,
        FAILED
    }

    private AreaWrites() {}

    public static List<Row> of(MinecraftServer server, UUID writer) {
        return Stream.concat(noted(server), back(server)).filter(row -> writer.equals(row.writer())).toList();
    }

    /** Every place that went back, whoever wrote it. */
    public static List<Row> all(MinecraftServer server) {
        return back(server).toList();
    }

    /** A place that went back and can be given back; null if there is none with this id. */
    public static @Nullable Row find(MinecraftServer server, UUID id) {
        return back(server).filter(row -> row.id().equals(id)).findFirst().orElse(null);
    }

    private static Stream<Row> noted(MinecraftServer server) {
        return AreaHistory.notes(server).stream().filter(note -> note.label().source().equals(AreaOverwrites.NOTE))
                .map(note -> row(note, true));
    }

    private static Stream<Row> back(MinecraftServer server) {
        return AreaHistory.writes(server).stream().filter(write -> write.label().source().equals(AreaOverwrites.REWIND)
                || write.label().source().equals(AreaOverwrites.RETURN)).map(write -> row(write, false));
    }

    private static Row row(AreaEntry entry, boolean noted) {
        var label = entry.label();
        return new Row(label.id(), label.source(), noted, label.owner(), AreaMemo.read(label.memo()).shown(),
                new GlobalPos(entry.dimension(), entry.shape().centre()), entry.shape().bounds(), entry.gameTime());
    }

    public static Undone forgetNote(MinecraftServer server, UUID id) {
        if (AreaHistory.forgetNote(server, id)) return Undone.DONE;
        return noted(server).anyMatch(row -> row.id().equals(id)) ? Undone.FAILED : Undone.MISSING;
    }

    /**
     * Gives back what a write took, wherever it is. Outside the safe point it only asks for what is not loaded.
     *
     * @param pressed whether its writer asks for it. Nobody else's undo touches the writer's bag: a block that the write had
     *                handed them stays away
     */
    public static Undone undo(MinecraftServer server, UUID id, boolean pressed) {
        var write = AreaHistory.writes(server).stream().filter(entry -> entry.label().id().equals(id)).findFirst().orElse(null);
        if (write == null) return Undone.MISSING;
        var loaded = AreaHistory.fetch(server, id);
        if (loaded != AreaRefusal.NONE) return of(loaded);
        if (!WorldHistory.atSafePoint(server)) return Undone.NOT_YET;
        var label = new AreaLabel(UUID.randomUUID(), write.label().source(), write.label().owner(), new CompoundTag());
        var refusal = OverwriteRewind.onOnePlace(() -> {
            var plan = AreaHistory.planUndo(server, id, new WriterRules.OfAnUndo(!pressed));
            return plan.ready() ? plan.write(label).refusal() : plan.refusal();
        });
        if (refusal != AreaRefusal.NOTHING_TO_CHANGE) return of(refusal);
        return AreaHistory.forgetWrite(server, id) ? Undone.NOTHING_LEFT : Undone.FAILED;
    }

    private static Undone of(AreaRefusal refusal) {
        return switch (refusal) {
            case NONE -> Undone.DONE;
            case NOT_LOADED, WRITE_IN_PROGRESS -> Undone.NOT_YET;
            case UNKNOWN_ID -> Undone.MISSING;
            default -> Undone.FAILED;
        };
    }
}
