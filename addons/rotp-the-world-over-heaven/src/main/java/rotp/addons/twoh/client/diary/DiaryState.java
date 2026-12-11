package rotp.addons.twoh.client.diary;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

import javax.annotation.Nullable;

import rotp.addons.twoh.TwohAscensionRequirements.DiaryData;
import rotp.addons.twoh.net.DiaryStatusPayload;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;

/**
 * The server's word on an Over Heaven reader's diary (ADDENDUM-56): the snapshot it sends each time he uses the diary
 * and when the rite begins, one per hand. The diary's pages read the last one; nothing here is guessed on the client.
 */
public final class DiaryState {
    /** One phrase's row as the server judged it: its advancement, that advancement's name, done or not, a hint. */
    record Row(ResourceLocation advancement, Component title, boolean done, @Nullable Component hint) {}

    /** The snapshot in the diary's terms; {@code friend} is the trusted friend's name, null when none is near. */
    record Snapshot(boolean world, @Nullable String friend, boolean souls, List<Row> phrases, boolean courage,
            boolean place, boolean star) {}

    private static final Map<InteractionHand, Snapshot> LATEST = new EnumMap<>(InteractionHand.class);

    private DiaryState() {}

    static Snapshot of(DiaryData data) {
        List<Row> rows = new ArrayList<>();
        for (var p : data.phrases()) {
            rows.add(new Row(p.advancement(), p.title(), p.complete(), p.hint().orElse(null)));
        }
        return new Snapshot(data.summonedWorld(), data.friend().map(Component::getString).orElse(null), data.souls(),
                List.copyOf(rows), data.courage(), data.place(), data.star());
    }

    /** A snapshot arrived: kept for its hand; true when the server asks the book to open (a friend or phrase short). */
    public static boolean accept(DiaryStatusPayload payload) {
        LATEST.put(payload.hand(), of(payload.data()));
        return payload.open();
    }

    @Nullable
    static Snapshot latest(InteractionHand hand) {
        return LATEST.get(hand);
    }

    public static void reset() {
        LATEST.clear();
    }
}
