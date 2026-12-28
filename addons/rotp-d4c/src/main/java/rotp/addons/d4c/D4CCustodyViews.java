package rotp.addons.d4c;

import java.util.List;
import java.util.UUID;
import javax.annotation.Nullable;

import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import rotp.addons.d4c.D4CCustodyOverwrite.Op;
import rotp.addons.d4c.network.CustodyViewPayload;
import rotp.addons.d4c.network.D4CPayloads;
import rotp.core.api.entity.BossLikeEntities;
import rotp.core.api.overwrite.OverwriteLifecycle;
import rotp.core.api.overwrite.RestoreContext;
import rotp.core.api.overwrite.RestoreOutcome;
import rotp.core.powersystem.standpower.entity.StandEntity;

/** Server-side private windows. The only durable authority is the host's receipt. */
@EventBusSubscriber(modid = D4CAddon.MOD_ID)
public final class D4CCustodyViews {
    private D4CCustodyViews() {}

    record Window(UUID id, Op op, ResourceLocation dimension, long until, @Nullable UUID holder,
            @Nullable UUID user, long generation, double radius, int limit) {
        static Window from(Op op, CompoundTag data, ResourceLocation dimension, long until) {
            return new Window(data.getUUID("record"), op, dimension, until,
                    data.hasUUID("holder") ? data.getUUID("holder") : null,
                    data.hasUUID("user") ? data.getUUID("user") : null,
                    data.getLong("generation"), data.getDouble("radius"), data.getInt("limit"));
        }

        private Snapshot snapshot(ServerPlayer writer, long now) {
            if (now >= until || !writer.isAlive() || writer.isRemoved()
                    || !dimension.equals(writer.level().dimension().location())) return Snapshot.FINISHED;
            int ticks = (int) Math.min(op.duration, until - now);
            if (op == Op.SPRINGS) {
                return Snapshot.active(new CustodyViewPayload(id, op.id, ticks,
                        D4CCustodyEvidence.springs(writer, radius), List.of(), Vec3.ZERO, Component.empty()));
            }
            var found = writer.serverLevel().getEntity(holder);
            if (found == null) {
                // A companion in an unloaded chunk is not proof of its death. Never move the ticket or the target.
                if (op == Op.DIRECTION || inAnotherLevel(writer)) {
                    return Snapshot.FINISHED;
                }
                return Snapshot.UNAVAILABLE;
            }
            if (!(found instanceof LivingEntity living) || !living.isAlive() || living.isRemoved()
                    || living instanceof Player || living instanceof StandEntity) return Snapshot.FINISHED;
            if (op == Op.LINK) {
                var linked = D4CCustodyEvidence.linkedUser(living);
                if (linked == null || !linked.getUUID().equals(user)
                        || generation != D4CLoveTrainManga.linkGeneration(living)) return Snapshot.FINISHED;
                return Snapshot.active(new CustodyViewPayload(id, op.id, ticks, List.of(), List.of(), Vec3.ZERO,
                        linked.getName().copy()));
            }
            if (!D4CCustodyEvidence.companion(living)) return Snapshot.FINISHED;
            if (op == Op.DIRECTION) {
                if (writer.distanceToSqr(living) > radius * radius
                        || !D4CCustodyEvidence.report(living).offersMissing(D4CCustodyEvidence.held(writer))) {
                    return Snapshot.FINISHED;
                }
                Vec3 direction = living.position().subtract(writer.position()).normalize();
                return Snapshot.active(new CustodyViewPayload(id, op.id, ticks, List.of(), List.of(), direction,
                        Component.empty()));
            }
            if (BossLikeEntities.is(living)) return Snapshot.FINISHED;
            var parts = D4CCustodyEvidence.report(living).parts();
            if (parts.isEmpty()) return Snapshot.FINISHED;
            return Snapshot.active(new CustodyViewPayload(id, op.id, ticks, List.of(),
                    parts.subList(0, Math.min(limit, parts.size())), Vec3.ZERO, Component.empty()));
        }

        private boolean inAnotherLevel(ServerPlayer writer) {
            for (var level : writer.server.getAllLevels()) {
                if (level != writer.level() && level.getEntity(holder) != null) return true;
            }
            return false;
        }
    }

    private record Snapshot(RestoreOutcome status, @Nullable CustodyViewPayload payload) {
        static final Snapshot FINISHED = new Snapshot(RestoreOutcome.FINISHED, null);
        static final Snapshot UNAVAILABLE = new Snapshot(RestoreOutcome.UNAVAILABLE, null);

        static Snapshot active(CustodyViewPayload payload) {
            return new Snapshot(RestoreOutcome.ACTIVE, payload);
        }
    }

    static boolean open(ServerPlayer writer, Op op, CompoundTag data, ResourceLocation dimension, long until) {
        var window = Window.from(op, data, dimension, until);
        return writer.getData(D4CSaintCorpse.CUSTODY_VIEWS).putIfAbsent(window.id, window) == null;
    }

    private static @Nullable ServerPlayer author(RestoreContext context) {
        var writer = context.server().getPlayerList().getPlayer(context.authorId());
        if (writer != null) return writer;
        var dimension = context.participants().getFirst().subject().dimension();
        var level = context.server().getLevel(ResourceKey.create(Registries.DIMENSION, dimension));
        if (level != null && level.getEntity(context.authorId()) instanceof ServerPlayer local) return local;
        return context.actor().filter(player -> player.server == context.server()
                && context.authorId().equals(player.getUUID())).orElse(null);
    }

    static RestoreOutcome close(RestoreContext context, Op op) {
        var writer = author(context);
        if (writer == null) return RestoreOutcome.FINISHED;
        var views = writer.getExistingDataOrNull(D4CSaintCorpse.CUSTODY_VIEWS);
        if (views == null || !views.containsKey(context.recordId())) return RestoreOutcome.FINISHED;
        if (views.get(context.recordId()).op != op) return RestoreOutcome.CONFLICT;
        clear(writer, views.get(context.recordId()), context.reason() != RestoreContext.Reason.CLEANUP);
        return RestoreOutcome.RESTORED;
    }

    static RestoreOutcome reconnect(RestoreContext context, Op op, CompoundTag data) {
        var writer = author(context);
        long until = context.expiresAt().orElseThrow();
        if (context.gameTime() >= until) {
            close(context, op);
            return RestoreOutcome.FINISHED;
        }
        if (writer == null) return RestoreOutcome.UNAVAILABLE;
        var window = Window.from(op, data, context.participants().getFirst().subject().dimension(), until);
        var views = writer.getData(D4CSaintCorpse.CUSTODY_VIEWS);
        var existing = views.get(window.id);
        if (existing != null && !existing.equals(window)) return RestoreOutcome.CONFLICT;
        var snapshot = window.snapshot(writer, context.gameTime());
        if (snapshot.status == RestoreOutcome.FINISHED) {
            if (existing != null) clear(writer, existing, true);
        } else {
            views.put(window.id, window);
            if (snapshot.status == RestoreOutcome.UNAVAILABLE && existing != null) {
                send(writer, CustodyViewPayload.clear(window.id, op.id));
            }
        }
        return snapshot.status;
    }

    static void sync(RestoreContext context, ServerPlayer writer) {
        var views = writer.getExistingDataOrNull(D4CSaintCorpse.CUSTODY_VIEWS);
        if (views == null) return;
        var window = views.get(context.recordId());
        if (window != null && window.op.id.equals(context.operationId())) {
            update(writer, window, context.gameTime(), false);
        }
    }

    @SubscribeEvent
    public static void afterTick(PlayerTickEvent.Post event) {
        if (event.getEntity() instanceof ServerPlayer writer) tick(writer);
    }

    static void tick(ServerPlayer writer) {
        var views = writer.getExistingDataOrNull(D4CSaintCorpse.CUSTODY_VIEWS);
        if (views == null || views.isEmpty()) return;
        long now = writer.server.overworld().getGameTime();
        for (var window : List.copyOf(views.values())) {
            if (writer.tickCount % 10 == 0 || now >= window.until || !writer.isAlive()
                    || !window.dimension.equals(writer.level().dimension().location())) {
                update(writer, window, now, true);
            }
        }
    }

    private static void update(ServerPlayer writer, Window window, long now, boolean notifyHost) {
        var snapshot = window.snapshot(writer, now);
        if (snapshot.status == RestoreOutcome.FINISHED) {
            clear(writer, window, true);
            if (notifyHost) OverwriteLifecycle.complete(writer.server, D4CCustodyOverwrite.HANDLER, window.id);
        } else {
            send(writer, snapshot.payload != null ? snapshot.payload : CustodyViewPayload.clear(window.id, window.op.id));
        }
    }

    private static void clear(ServerPlayer writer, Window window, boolean published) {
        var views = writer.getExistingDataOrNull(D4CSaintCorpse.CUSTODY_VIEWS);
        if (views == null || !views.remove(window.id, window)) return;
        if (views.isEmpty()) writer.removeData(D4CSaintCorpse.CUSTODY_VIEWS);
        if (published) send(writer, CustodyViewPayload.clear(window.id, window.op.id));
    }

    private static void send(ServerPlayer writer, CustodyViewPayload payload) {
        if (D4CPayloads.canReceive(writer, CustodyViewPayload.TYPE)) {
            PacketDistributor.sendToPlayer(writer, payload);
        }
    }
}
