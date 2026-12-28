package rotp.addons.heyya;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.function.Predicate;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import rotp.core.api.overwrite.ApplyContext;
import rotp.core.api.overwrite.OperationSchema;
import rotp.core.api.overwrite.OverwriteLifecycle;
import rotp.core.api.overwrite.Receipt;
import rotp.core.api.overwrite.RestoreContext;
import rotp.core.api.overwrite.RestoreOutcome;
import rotp.core.api.overwrite.SubjectRef;
import rotp.core.api.overwrite.WritePlan;

/** Ordered layers in the save, independent of who currently has the chunk or the Stand loaded. */
@EventBusSubscriber(modid = HeyYaMod.MOD_ID)
public abstract class LuckWrites extends HeyYaWrite {
    private static final String LAYERS = "LuckLayers";

    LuckWrites(String path, Set<SubjectRef.Kind> targets, Map<String, OperationSchema.Intent> modes) {
        super(path, targets, modes);
    }

    LuckWrites(String path, Map<String, OperationSchema.Mode> modes) {
        super(path, modes);
    }

    static ListTag layers(MinecraftServer server) {
        var state = server.overworld().getExistingDataOrNull(HeyYaMod.WRITES);
        return state == null ? null : state.getList(LAYERS, Tag.TAG_COMPOUND);
    }

    private record Key(String channel, String subject) {}

    // Rebuild on a save reload. The attachment holds no copies of the authoritative rows.
    static final class Index {
        private ListTag source;
        private final Map<Key, List<CompoundTag>> bySubject = new HashMap<>();
        private final TreeMap<Long, List<CompoundTag>> deadlines = new TreeMap<>();

        private static <K> void update(Map<K, List<CompoundTag>> index, K key, CompoundTag row, boolean add) {
            if (add) index.computeIfAbsent(key, ignored -> new ArrayList<>()).add(row);
            else {
                var rows = index.get(key);
                rows.remove(row);
                if (rows.isEmpty()) index.remove(key);
            }
        }

        private void update(CompoundTag row, boolean add) {
            String channel = row.getString("Channel");
            if (row.contains("Members")) {
                for (String member : row.getCompound("Members").getAllKeys()) {
                    update(bySubject, new Key(channel, member), row, add);
                }
            } else {
                String subject = row.hasUUID("Target") ? row.getUUID("Target").toString() : row.getString("Dimension");
                update(bySubject, new Key(channel, subject), row, add);
            }
            long end = row.getLong("Until");
            if (end != Long.MAX_VALUE) update(deadlines, end, row, add);
        }
    }

    private static Index index(MinecraftServer server, ListTag list) {
        var index = server.overworld().getData(HeyYaMod.LUCK_INDEX);
        if (index.source != list) {
            index.bySubject.clear();
            index.deadlines.clear();
            for (var tag : list) index.update((CompoundTag) tag, true);
            index.source = list;
        }
        return index;
    }

    static CompoundTag top(MinecraftServer server, String channel, String subject, Predicate<CompoundTag> matches) {
        var list = layers(server);
        if (list == null || list.isEmpty()) return null;
        var rows = index(server, list).bySubject.get(new Key(channel, subject));
        if (rows == null) return null;
        long now = server.overworld().getGameTime();
        for (int i = rows.size() - 1; i >= 0; --i) {
            var row = rows.get(i);
            if (row.getLong("Until") > now && matches.test(row)) return row;
        }
        return null;
    }

    static void consumeMember(MinecraftServer server, CompoundTag row, String member) {
        var index = index(server, layers(server));
        Index.update(index.bySubject, new Key(row.getString("Channel"), member), row, false);
        var members = row.getCompound("Members");
        members.remove(member);
        if (members.isEmpty()) {
            remove(index, row);
            OverwriteLifecycle.complete(server, HeyYaMod.id("mob_luck_state"), row.getUUID("Record"));
        }
    }

    private static void remove(Index index, CompoundTag row) {
        index.update(row, false);
        index.source.remove(row);
    }

    static String generation(CompoundTag row) {
        return row == null ? "native" : row.getUUID("Record").toString();
    }

    @Override Receipt commit(ApplyContext ctx, WritePlan.Ready ready, LivingEntity target) {
        var row = ready.nativePlan();
        row.putUUID("Record", ctx.recordId());
        row.putString("Handler", path);
        row.putString("Mode", ready.effective().option());
        long deadline = ready.durationTicks() == 0 ? Long.MAX_VALUE : ctx.gameTime() + ready.durationTicks();
        row.putLong("Until", Math.min(deadline, ctx.expiresAt().orElse(Long.MAX_VALUE)));
        if (row.contains("Members")) {
            var members = row.getCompound("Members");
            for (var participant : ready.participants()) {
                var ref = (SubjectRef.Entity) participant.subject();
                long ticks = participant.durationTicks().orElse(ready.durationTicks());
                members.putLong(ref.entityId().toString(), Math.min(row.getLong("Until"), ctx.gameTime() + ticks));
            }
        }
        if (target != null) row.putUUID("Target", target.getUUID());
        var state = ctx.request().server().overworld().getData(HeyYaMod.WRITES);
        if (!state.contains(LAYERS)) state.put(LAYERS, new ListTag());
        var list = state.getList(LAYERS, Tag.TAG_COMPOUND);
        index(ctx.request().server(), list).update(row, true);
        list.add(row);
        if (target instanceof ServerPlayer player) FortuneWrites.refresh(player);
        return receipt(ctx, row);
    }

    @Override public RestoreOutcome restore(RestoreContext ctx, Receipt receipt) {
        return inspect(ctx, receipt, true);
    }

    @Override public RestoreOutcome reconcile(RestoreContext ctx, Receipt receipt) {
        return inspect(ctx, receipt, ctx.expiresAt().orElse(Long.MAX_VALUE) <= ctx.gameTime());
    }

    private RestoreOutcome inspect(RestoreContext ctx, Receipt receipt, boolean release) {
        if (receipt.version() != 1) return RestoreOutcome.UNAVAILABLE;
        var tag = receipt.data();
        if (!handler.equals(ctx.handlerId()) || !operation.equals(ctx.operationId())
                || !tag.hasUUID("Record") || !ctx.recordId().equals(tag.getUUID("Record"))
                || !path.equals(tag.getString("Handler"))) return RestoreOutcome.CONFLICT;
        var list = layers(ctx.server());
        if (list == null) return RestoreOutcome.FINISHED;
        for (int i = 0; i < list.size(); i++) {
            var row = list.getCompound(i);
            if (!ctx.recordId().equals(row.getUUID("Record"))) continue;
            if (release) remove(index(ctx.server(), list), row);
            refreshTarget(ctx.server(), row);
            return release ? RestoreOutcome.RESTORED : RestoreOutcome.ACTIVE;
        }
        return RestoreOutcome.FINISHED;
    }

    private static void refreshTarget(MinecraftServer server, CompoundTag row) {
        if (row.hasUUID("Target") && resolve(server, row.getUUID("Target")) instanceof ServerPlayer player) {
            FortuneWrites.refresh(player);
        }
    }

    @SubscribeEvent
    public static void login(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) FortuneWrites.refresh(player);
    }

    @SubscribeEvent
    public static void respawn(PlayerEvent.PlayerRespawnEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) FortuneWrites.refresh(player);
    }

    @SubscribeEvent
    public static void expire(ServerTickEvent.Post event) {
        var server = event.getServer();
        var list = layers(server);
        if (list == null || list.isEmpty()) return;
        long now = server.overworld().getGameTime();
        var index = index(server, list);
        while (!index.deadlines.isEmpty() && index.deadlines.firstKey() <= now) {
            var row = index.deadlines.firstEntry().getValue().getLast();
            remove(index, row);
            refreshTarget(server, row);
            OverwriteLifecycle.complete(server, HeyYaMod.id(row.getString("Handler")), row.getUUID("Record"));
        }
    }
}
