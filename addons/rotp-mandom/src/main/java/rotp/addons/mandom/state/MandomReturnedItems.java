package rotp.addons.mandom.state;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import rotp.core.api.history.BlockCopy;
import rotp.core.api.history.ItemForm;
import rotp.core.api.history.ItemWatch.Holder;
import rotp.core.api.history.ItemWatch.Kind;
import rotp.core.api.history.WorldCopies;
import rotp.core.subsystems.history.HistoryRuntime;
import rotp.core.subsystems.history.copy.BlockCopies;
import rotp.core.subsystems.history.image.StackForms;
import rotp.core.subsystems.history.items.ItemWatcher;

/** Match the changes along the links Mandom actually reversed, including a chain through an empty hopper. */
final class MandomReturnedItems {
    private final ServerLevel level;
    private final ItemWatcher items;
    private final Map<Object, Holder> holders = new HashMap<>();
    private final Map<Object, List<Object>> out = new LinkedHashMap<>();
    private final Map<Object, Map<ItemForm, Long>> changes = new LinkedHashMap<>();
    private final List<Runnable> settled = new ArrayList<>();

    private MandomReturnedItems(ServerLevel level, ItemWatcher items) {
        this.level = level;
        this.items = items;
    }

    static List<Runnable> stage(ServerLevel level, MandomRewindPlan plan, List<BlockCopy> replaced,
            List<MandomTransferHistory.Link> inverse) {
        if (inverse.isEmpty() || !HistoryRuntime.anySquare) return List.of();
        HistoryRuntime runtime = HistoryRuntime.of(level.getServer());
        if (runtime == null || !runtime.items.followsRewinds()) return List.of();
        MandomReturnedItems book = new MandomReturnedItems(level, runtime.items);
        for (var link : inverse) {
            book.out.computeIfAbsent(link.from(), ignored -> new ArrayList<>()).add(link.to());
        }
        for (BlockCopy before : replaced) {
            BlockPos pos = before.pos();
            if (!before.state().hasBlockEntity() && !level.getBlockState(pos).hasBlockEntity()) continue;
            book.holders.put(pos, new Holder(Kind.PLACE, null, level, pos));
            before.forEachForm(level.registryAccess(), (form, count) -> book.add(pos, form, -count));
            BlockCopy after = WorldCopies.takeBlock(level, pos);
            if (after != null) after.forEachForm(level.registryAccess(), (form, count) -> book.add(pos, form, count));
        }
        for (var step : plan.entities()) {
            if (plan.retained().contains(step.uuid())) continue;
            if (step.present() != null) book.count(step.present(), -1);
            if (step.target() != null) book.count(step.target(), 1);
        }
        book.out.keySet().forEach(book::follow);
        return book.settled;
    }

    private void count(MandomEntitySnapshot snapshot, int sign) {
        Kind kind = switch (snapshot.kind()) {
            case PLAYER -> Kind.PLAYER;
            case ITEM -> Kind.ITEM;
            default -> Kind.BEING;
        };
        holders.put(snapshot.uuid(), new Holder(kind, snapshot.uuid(), level, BlockPos.containing(snapshot.position())));
        if (snapshot.copy() != null) {
            snapshot.copy().forEachForm(level.registryAccess(), (form, count) -> add(snapshot.uuid(), form, sign * count));
        }
        else {
            BlockCopies.forEachStack(snapshot.tag(), (stack, size) -> StackForms.forEach(stack, size, level.registryAccess(),
                    (form, count) -> add(snapshot.uuid(), form, sign * count)));
        }
    }

    private void add(Object key, ItemForm form, long count) {
        changes.computeIfAbsent(key, ignored -> new LinkedHashMap<>()).merge(form, count, Long::sum);
    }

    private void follow(Object from) {
        Map<ItemForm, Long> lost = changes.get(from);
        if (lost == null || lost.values().stream().noneMatch(value -> value < 0)) return;
        Set<Object> seen = new HashSet<>();
        seen.add(from);
        ArrayDeque<Object> queue = new ArrayDeque<>(out.get(from));
        while (!queue.isEmpty()) {
            Object to = queue.removeFirst();
            if (!seen.add(to)) continue;
            Map<ItemForm, Long> gains = changes.get(to);
            if (gains != null) {
                lost.forEach((form, count) -> {
                    if (count >= 0) return;
                    match(from, to, form, form);
                    for (ItemForm back : gains.keySet()) {
                        if (lost.get(form) < 0 && form.standsFor(back)) match(from, to, form, back);
                    }
                });
            }
            queue.addAll(out.getOrDefault(to, List.of()));
        }
    }

    private void match(Object from, Object to, ItemForm form, ItemForm back) {
        long count = Math.min(-changes.get(from).get(form), changes.get(to).getOrDefault(back, 0L));
        if (count <= 0) return;
        add(from, form, count);
        add(to, back, -count);
        Holder giver = holders.get(from);
        Holder taker = holders.get(to);
        settled.add(() -> items.reversed(giver, taker, form, back, count));
    }
}
