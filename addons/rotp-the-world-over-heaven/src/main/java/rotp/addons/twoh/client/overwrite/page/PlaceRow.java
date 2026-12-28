package rotp.addons.twoh.client.overwrite.page;

import java.util.List;
import java.util.UUID;
import java.util.function.ToIntFunction;

import javax.annotation.Nullable;

import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import rotp.addons.twoh.TwohOverwriteView;
import rotp.addons.twoh.client.overwrite.OwModel.LedgerEntry;
import rotp.addons.twoh.client.overwrite.OwModel.Preset;
import rotp.addons.twoh.overwrite.area.AreaOverwrites;
import rotp.core.api.overwrite.WriteRequest;

/**
 * A noted place in the first line of its row in My Overwrites, among those to choose from, and on the card of a quick slot
 * that brings it back: its name, the day and the time. Day and time tell two notes of one place apart and are never cut;
 * a name that is too long is.
 */
public final class PlaceRow {
    /** What the server calls such a place: its name or its land, the day, the time. */
    private static final String PLACE = "overwrite.rotp_twoh.area.place";
    /** The day and the time alone. */
    private static final String UNNAMED = PLACE + ".unnamed";
    private static final String DOTS = "...";

    private PlaceRow() {}

    /**
     * Pure.
     *
     * @param width   the room for it, in the unit of {@code measure}
     * @param measure how wide a text is
     * @return null when the target is not a noted place
     */
    @Nullable
    public static Component line(Component target, int width, ToIntFunction<Component> measure) {
        if (!(target.getContents() instanceof TranslatableContents place) || !place.getKey().equals(PLACE)
                || place.getArgs().length != 3) {
            return null;
        }
        int whole = measure.applyAsInt(target);
        if (whole <= width) {
            return target;
        }
        FitAudit.cut(target, whole, width);
        String name = place.getArgs()[0] instanceof Component land ? land.getString() : place.getArgs()[0].toString();
        return called(cut(name, width - measure.applyAsInt(called("", place)), measure), place);
    }

    /** As much of a name as has room in {@code room} with the dots after it; the dots alone when no letter has. Pure. */
    static String cut(String name, int room, ToIntFunction<Component> measure) {
        int end = name.length();
        while (end > 0 && measure.applyAsInt(Component.literal(name.substring(0, end) + DOTS)) > room) {
            end = name.offsetByCodePoints(end, -1);
        }
        return name.substring(0, end) + DOTS;
    }

    /** As {@link #line}, for the narrow card of a quick slot: with no room for one letter of the name, the day and the time alone. */
    @Nullable
    public static Component card(Component target, int width, ToIntFunction<Component> measure) {
        Component line = line(target, width, measure);
        return line != null && line.getContents() instanceof TranslatableContents place && place.getArgs()[0].equals(DOTS)
                ? Component.translatable(UNNAMED, place.getArgs()[1], place.getArgs()[2]) : line;
    }

    /**
     * What the card of a quick slot says, uncut: the name he gave the place, else the place as its row has it. Pure.
     *
     * @param written his own writes, as My Overwrites lists them
     * @return null when the slot names no place, or one that is not in the list, as after he has forgotten it
     */
    @Nullable
    public static Component held(Preset slot, List<LedgerEntry> written) {
        if (slot.external() == null || !slot.external().operationId().equals(AreaOverwrites.RETURN)
                || !(slot.external().parameters().inputs().get(AreaOverwrites.PLACE_INPUT) instanceof WriteRequest.Selection chosen)) {
            return null;
        }
        long row;
        try {
            row = TwohOverwriteView.authoredStateId(UUID.fromString(chosen.key()));
        } catch (IllegalArgumentException noId) {
            return null; // no noted place has such a key
        }
        Component place = written.stream().filter(entry -> entry.id() == row).map(LedgerEntry::target).findFirst().orElse(null);
        if (place == null || !(place.getContents() instanceof TranslatableContents words) || !words.getKey().equals(PLACE)) {
            return place;
        }
        // a land is a text to translate, a name is what he typed
        return words.getArgs()[0] instanceof Component land && land.getContents() instanceof TranslatableContents ? place
                : Component.literal(words.getArgs()[0] instanceof Component name ? name.getString() : words.getArgs()[0].toString());
    }

    private static Component called(String name, TranslatableContents place) {
        return Component.translatable(PLACE, name, place.getArgs()[1], place.getArgs()[2]);
    }
}
