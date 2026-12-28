package rotp.addons.twoh.overwrite.area;

import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.mojang.logging.LogUtils;
import net.minecraft.server.level.ServerPlayer;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;
import rotp.addons.twoh.overwrite.area.AreaLooks.Look;
import rotp.addons.twoh.overwrite.area.AreaLooks.Place;
import rotp.addons.twoh.overwrite.rewind.OverwriteRewind;

/**
 * What a writer is shown of the noted place they have chosen, while they stand in it: the blocks a write would change now.
 * They are told again only when that is something else, and nobody else is told at all. Server thread.
 */
final class AreaPreviews {
    /** What is shown is as old as this at least before the place is gone through again. */
    private static final int RENEWED_TICKS = 20;
    /** As for a look: going through a place all the time costs a tenth of a millisecond a tick at most. */
    private static final int TICKS_PER_MILLISECOND = 10;
    /** A place where somebody builds all the time is told no faster. */
    private static final int BYTES_PER_TICK = 4 * 1024;
    private static final byte[] NOTHING = {};
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final Map<UUID, AreaPreviews> BY_WRITER = new HashMap<>();

    private final ServerPlayer writer;
    private final int choice;
    private final @Nullable String key;
    /** This choice has had its turn among the writer's questions. One too many waits for it, as their client asks only once. */
    private boolean answered;
    private @Nullable Look shown;
    private byte[] told = NOTHING;
    private int notBeforeTick;

    private AreaPreviews(ServerPlayer writer, AreaPreviewChoicePayload chosen) {
        this.writer = writer;
        choice = chosen.choice();
        key = chosen.place().isEmpty() ? null : chosen.place();
    }

    static void choose(ServerPlayer writer, AreaPreviewChoicePayload asked) {
        var before = BY_WRITER.remove(writer.getUUID());
        if (before != null) before.tell(NOTHING);
        if (asked.chosen()) BY_WRITER.put(writer.getUUID(), new AreaPreviews(writer, asked));
    }

    static void tick() {
        List.copyOf(BY_WRITER.values()).forEach(AreaPreviews::show);
    }

    static void forget(UUID writer) {
        BY_WRITER.remove(writer);
    }

    static void forgetAll() {
        BY_WRITER.clear();
    }

    private void show() {
        var place = place();
        if (place == null) {
            shown = null;
            tell(NOTHING);
            return;
        }
        int now = writer.server.getTickCount();
        if (now < notBeforeTick || !answered && !(answered = AreaOverwrites.answersNow(writer))) return;
        var look = AreaLooks.of(writer).seen(writer, writer.serverLevel(), place);
        if (look == shown) return;
        shown = look;
        long began = System.nanoTime();
        var bytes = changes(look);
        int milliseconds = (int) Math.min((System.nanoTime() - began) / 1_000_000, 1_000);
        int sent = tell(bytes) ? bytes.length : 0;
        notBeforeTick = now + Math.max(RENEWED_TICKS, Math.max(TICKS_PER_MILLISECOND * milliseconds, sent / BYTES_PER_TICK));
    }

    /** @return the chosen place if they stand in it and could write it back this moment; null while a charge already does */
    private @Nullable Place place() {
        if (writer.isRemoved() || !AreaOverwrites.mayReturn(writer) || AreaLooks.of(writer).holds()) return null;
        var level = writer.serverLevel();
        var pos = writer.blockPosition();
        var note = AreaPlaces.meant(AreaPlaces.of(writer.server, writer.getUUID()), key, level, pos);
        return note != null && AreaPlaces.isHere(note, level, pos) ? Place.noted(note) : null;
    }

    private static byte[] changes(Look look) {
        if (!look.plan().ready()) return NOTHING;
        var changes = OverwriteRewind.onOnePlace(() -> AreaChanges.of(look.place().shape(), look.plan()));
        var bytes = changes == null ? null : changes.write();
        if (bytes != null) return bytes;
        LOGGER.debug("The preview of the noted place {} is too large to be told, or could not be made", look.place());
        return NOTHING;
    }

    /** @return whether that was news */
    private boolean tell(byte[] bytes) {
        if (Arrays.equals(told, bytes)) return false;
        told = bytes;
        AreaPreviewPayload.tell(writer, choice, bytes);
        return true;
    }
}
