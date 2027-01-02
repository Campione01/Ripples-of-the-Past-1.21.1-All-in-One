package rotp.addons.twoh.overwrite.area;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;
import rotp.addons.twoh.overwrite.rewind.OverwriteRewind;
import rotp.core.api.history.AreaEntry;
import rotp.core.api.history.AreaHistory;
import rotp.core.api.history.AreaPlan;
import rotp.core.api.history.AreaRefusal;
import rotp.core.api.history.AreaShape;
import rotp.core.api.overwrite.OperationSchema.Label;
import rotp.core.api.overwrite.Refusal;

/**
 * What one writer has last found at the places they ask about. A page and a chosen slot ask for the same price again and
 * again, and a look at a wide circle takes some milliseconds, so what was found counts for a while. A press looks anew,
 * and what it has found counts until its charge ends: the seconds go back from the press, and the price stands. Server
 * thread.
 */
final class AreaLooks {
    private static final int KEPT_TICKS = 20;
    /** With this, asking for one place all the time costs a tenth of a millisecond a tick at most. */
    private static final int KEPT_TICKS_PER_MILLISECOND = 10;
    private static final int MOST_KEPT = 8;
    private static final Map<UUID, AreaLooks> BY_WRITER = new HashMap<>();

    /**
     * @param ticksAgo the moment the place goes back to, counted from the look; 0 for a noted place
     * @param note     the noted place that is written back; null for a moment
     */
    record Place(ResourceKey<Level> dimension, AreaShape shape, int ticksAgo, @Nullable UUID note) {
        static Place noted(AreaEntry note) {
            return new Place(note.dimension(), note.shape(), 0, note.label().id());
        }
    }

    /** @param untilServerTick when it has to be looked at again */
    record Look(Place place, AreaPlan plan, double bossWorth, int untilServerTick) {}

    private record Why(ResourceLocation operation, Component words) {}

    private final Map<Place, Look> kept = new LinkedHashMap<>();
    private @Nullable Look last;
    private @Nullable AreaPress press;
    private @Nullable Why why;

    private AreaLooks() {}

    static AreaLooks of(ServerPlayer writer) {
        return BY_WRITER.computeIfAbsent(writer.getUUID(), id -> new AreaLooks());
    }

    static List<AreaLooks> all() {
        return List.copyOf(BY_WRITER.values());
    }

    static void forget(UUID writer) {
        BY_WRITER.remove(writer);
    }

    static void forgetAll() {
        BY_WRITER.clear();
    }

    Look at(ServerPlayer writer, ServerLevel level, Place place) {
        if (press != null && press.look().place().equals(place)) return press.look();
        last = seen(writer, level, place);
        return last;
    }

    /** As {@link #at}, for those who only show it: a charge that begins does not go by it. */
    Look seen(ServerPlayer writer, ServerLevel level, Place place) {
        int now = writer.server.getTickCount();
        var look = kept.get(place);
        if (look == null || look.untilServerTick() <= now) {
            long began = System.nanoTime();
            var plan = OverwriteRewind.onOnePlace(() -> plan(writer, level, place));
            double bosses = plan.ready() ? AreaPrices.bossWorth(level, place.shape(), plan.counts()) : 0;
            int milliseconds = (int) Math.min((System.nanoTime() - began) / 1_000_000, 1_000);
            look = new Look(place, plan, bosses, now + Math.max(KEPT_TICKS, KEPT_TICKS_PER_MILLISECOND * milliseconds));
            kept.remove(place);
            if (kept.size() >= MOST_KEPT) kept.remove(kept.keySet().iterator().next());
            kept.put(place, look);
        }
        return look;
    }

    private static AreaPlan plan(ServerPlayer writer, ServerLevel level, Place place) {
        if (place.note() == null) return AreaHistory.planMoment(level, place.shape(), place.ticksAgo(),
                new WriterRules(writer, AreaOverwrites.REWIND));
        var plan = AreaHistory.planNote(level.getServer(), place.note(), new WriterRules(writer, AreaOverwrites.RETURN));
        // its writer stands in it, so only the edge is missing: it is there for the next look
        if (plan.refusal() == AreaRefusal.NOT_LOADED) AreaHistory.fetch(level.getServer(), place.note());
        return plan;
    }

    void pressed() {
        kept.clear();
        last = null;
        why = null;
    }

    void hold(ServerPlayer writer, int chargeTicks) {
        if (last != null && last.plan().ready()) press = new AreaPress(writer, last, chargeTicks);
    }

    boolean holds() {
        return press != null;
    }

    Place heldPlace() {
        return press.look().place();
    }

    void release(boolean written) {
        if (press == null) return;
        var over = press;
        press = null;
        kept.clear();
        over.end(written);
    }

    void tick() {
        if (press != null) press.tick();
    }

    void refused(ResourceLocation operation, Refusal refusal) {
        why = refusal.detail().map(Label::component).map(words -> new Why(operation, words)).orElse(null);
    }

    /** @return the words of the last refusal if it was one of this operation; null if it had none */
    @Nullable Component why(ResourceLocation operation) {
        return why != null && why.operation().equals(operation) ? why.words() : null;
    }
}
