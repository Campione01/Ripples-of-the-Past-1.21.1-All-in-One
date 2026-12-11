package rotp.addons.d4c.travel;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

import net.minecraft.server.level.ServerLevel;

final class D4CTravelPreparation {
    private static final int TIMEOUT_TICKS = 100;
    private static final Map<Object, Pending> PENDING = new LinkedHashMap<>();

    private D4CTravelPreparation() {}

    static boolean submit(Object key, ServerLevel source,
            Supplier<Set<D4CTravelChunks.Position>> positions, BooleanSupplier valid, BooleanSupplier complete,
            Runnable timedOut, boolean immediate) {
        if (PENDING.containsKey(key) || !valid.getAsBoolean()) {
            return false;
        }
        Set<D4CTravelChunks.Position> needed = positions.get();
        if (immediate && D4CTravelChunks.ready(needed)) {
            return complete.getAsBoolean();
        }
        D4CTravelChunks tickets = new D4CTravelChunks();
        tickets.hold(needed);
        PENDING.put(key, new Pending(source, source.getGameTime() + TIMEOUT_TICKS, tickets,
                positions, valid, complete, timedOut));
        return true;
    }

    static void tick() {
        if (PENDING.isEmpty()) {
            return;
        }
        for (var entry : List.copyOf(PENDING.entrySet())) {
            Pending pending = entry.getValue();
            boolean valid = D4CTravelChunks.available(pending.source()) && pending.valid().getAsBoolean();
            boolean expired = pending.source().getGameTime() >= pending.deadline();
            if (valid && !expired) {
                Set<D4CTravelChunks.Position> needed = pending.positions().get();
                pending.tickets().hold(needed);
                if (!D4CTravelChunks.ready(needed)) {
                    continue;
                }
            }
            PENDING.remove(entry.getKey(), pending);
            try (var tickets = pending.tickets()) {
                if (valid) {
                    if (expired) {
                        pending.timedOut().run();
                    } else {
                        pending.complete().getAsBoolean();
                    }
                }
            }
        }
    }

    static void clear() {
        PENDING.values().forEach(pending -> pending.tickets().close());
        PENDING.clear();
    }

    private record Pending(ServerLevel source, long deadline, D4CTravelChunks tickets,
            Supplier<Set<D4CTravelChunks.Position>> positions, BooleanSupplier valid,
            BooleanSupplier complete, Runnable timedOut) {}
}
