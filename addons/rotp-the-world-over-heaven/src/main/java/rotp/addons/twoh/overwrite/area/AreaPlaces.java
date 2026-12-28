package rotp.addons.twoh.overwrite.area;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import org.jetbrains.annotations.Nullable;
import rotp.core.api.history.AreaEntry;
import rotp.core.api.history.AreaHistory;

/** The places a writer has noted down. The core keeps them, and nothing else does. Server thread. */
final class AreaPlaces {
    private AreaPlaces() {}

    /** Newest first. */
    static List<AreaEntry> of(MinecraftServer server, UUID writer) {
        var places = new ArrayList<AreaEntry>();
        for (var note : AreaHistory.notes(server)) {
            if (note.label().source().equals(AreaOverwrites.NOTE) && writer.equals(note.label().owner())) places.addFirst(note);
        }
        return places;
    }

    static boolean isHere(AreaEntry place, ServerLevel level, BlockPos pos) {
        return place.dimension().equals(level.dimension()) && place.shape().contains(pos);
    }

    /**
     * The one of these places that is chosen.
     *
     * @param key what it is called on the wire, wherever it lies; null for the last one noted down where {@code pos} is
     */
    static @Nullable AreaEntry meant(List<AreaEntry> places, @Nullable String key, ServerLevel level, BlockPos pos) {
        return key != null ? find(places, key) : places.stream().filter(place -> isHere(place, level, pos)).findFirst().orElse(null);
    }

    /** @param key what the place is called on the wire */
    static @Nullable AreaEntry find(List<AreaEntry> places, String key) {
        return places.stream().filter(place -> key(place).equals(key)).findFirst().orElse(null);
    }

    static String key(AreaEntry place) {
        return place.label().id().toString();
    }
}
