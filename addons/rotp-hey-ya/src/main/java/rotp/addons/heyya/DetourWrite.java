package rotp.addons.heyya;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.OptionalLong;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import rotp.core.api.overwrite.ApplyContext;
import rotp.core.api.overwrite.OperationSchema;
import rotp.core.api.overwrite.OverwriteLifecycle;
import rotp.core.api.overwrite.Receipt;
import rotp.core.api.overwrite.Refusal;
import rotp.core.api.overwrite.RestoreContext;
import rotp.core.api.overwrite.RestoreOutcome;
import rotp.core.api.overwrite.SubjectRef;
import rotp.core.api.overwrite.WritePlan;
import rotp.core.api.overwrite.WriteRequest;

/** Only the rider owns the overlay. A mount derives its speed from all current passengers. */
@EventBusSubscriber(modid = HeyYaMod.MOD_ID)
public final class DetourWrite extends HeyYaWrite {
    private static final String KEY = "Detour";

    DetourWrite() {
        super("detour", Set.of(SubjectRef.Kind.SELF, SubjectRef.Kind.MOB),
                Map.of("grant", OperationSchema.Intent.BENEFICIAL, "remove", OperationSchema.Intent.HOSTILE));
    }

    @Override
    WritePlan prepare(WriteRequest r, LivingEntity rider) {
        Entity vehicle = rider.getVehicle();
        if (vehicle == null && rider != r.writer()
                || vehicle != null && (!(vehicle instanceof Mob) || !vehicle.isAlive())) {
            return new Refusal(Refusal.Code.WRONG_TARGET);
        }
        boolean grant = r.parameters().option().equals("grant");
        if (!grant && !effective(rider)) return new Refusal(Refusal.Code.TARGET_LOST);
        var plan = new CompoundTag();
        plan.putBoolean("Grant", grant);
        plan.putLong("NativeUntil", HeyYaState.view(rider).detourUntil());
        CompoundTag current = top(rider);
        String generation = plan.getLong("NativeUntil") + "/" + (current == null ? "native" : current.getUUID("Record"));
        var participants = new ArrayList<WritePlan.Participant>();
        participants.add(new WritePlan.Participant(r.target(), handler, generation, OptionalLong.empty()));
        if (vehicle != null) {
            plan.putUUID("Mount", vehicle.getUUID());
            var mount = new SubjectRef.Entity(SubjectRef.Kind.MOB, r.target().dimension(), vehicle.getUUID());
            participants.add(new WritePlan.Participant(mount, HeyYaMod.id("detour/passenger/" + rider.getUUID()),
                    generation, OptionalLong.empty()));
        }
        return ready(r, 200, participants, 1, plan);
    }

    @Override
    ApplyResult commit(ApplyContext ctx, WritePlan.Ready ready, LivingEntity rider) {
        long limit = ctx.gameTime() + ready.durationTicks();
        long until = Math.min(limit, ctx.expiresAt().orElse(limit));
        // A ride is indivisible even when only one participant resists its removal.
        for (var member : ready.participants()) {
            until = Math.min(until, ctx.gameTime() + member.durationTicks().orElse(ready.durationTicks()));
        }
        if (until <= ctx.gameTime()) return new Refusal(Refusal.Code.TARGET_LOST);
        var plan = ready.nativePlan();
        var state = new CompoundTag();
        state.putBoolean("Grant", plan.getBoolean("Grant"));
        state.putLong("NativeUntil", plan.getLong("NativeUntil"));
        if (plan.hasUUID("Mount")) state.putUUID("Mount", plan.getUUID("Mount"));
        state.putLong("Until", until);
        var result = receipt(ctx, state);
        ListTag layers = peek(rider).getList(KEY, Tag.TAG_COMPOUND);
        layers.add(result.data());
        data(rider).put(KEY, layers);
        changed(rider);
        return result;
    }

    @Override public RestoreOutcome restore(RestoreContext ctx, Receipt receipt) {
        return resolveRecord(ctx, receipt, true);
    }

    @Override public RestoreOutcome reconcile(RestoreContext ctx, Receipt receipt) {
        return resolveRecord(ctx, receipt, false);
    }

    private RestoreOutcome resolveRecord(RestoreContext ctx, Receipt receipt, boolean undo) {
        if (receipt.version() != 1) return RestoreOutcome.UNAVAILABLE;
        var saved = receipt.data();
        if (!ctx.handlerId().equals(handler) || !ctx.operationId().equals(operation)
                || !saved.hasUUID("Record") || !ctx.recordId().equals(saved.getUUID("Record"))
                || !saved.hasUUID("Target") || saved.getBoolean("Grant") != ctx.effective().option().equals("grant")
                || ctx.participants().isEmpty() || !(ctx.participants().getFirst().subject() instanceof SubjectRef.Entity target)
                || !target.entityId().equals(saved.getUUID("Target"))) return RestoreOutcome.CONFLICT;
        var rider = resolve(ctx.server(), saved.getUUID("Target"));
        if (rider == null) return RestoreOutcome.UNAVAILABLE;
        ListTag layers = peek(rider).getList(KEY, Tag.TAG_COMPOUND);
        for (int i = 0; i < layers.size(); i++) {
            CompoundTag entry = layers.getCompound(i);
            if (!entry.hasUUID("Record") || !ctx.recordId().equals(entry.getUUID("Record"))) continue;
            if (!entry.equals(saved)) return RestoreOutcome.CONFLICT;
            boolean live = rider.isAlive() && matches(rider, entry) && ctx.gameTime() < entry.getLong("Until");
            if (undo || !live) {
                layers.remove(i);
                if (layers.isEmpty()) data(rider).remove(KEY);
            }
            changed(rider);
            if (!live) return RestoreOutcome.FINISHED;
            return undo ? RestoreOutcome.RESTORED : RestoreOutcome.ACTIVE;
        }
        return RestoreOutcome.FINISHED;
    }

    private static boolean matches(LivingEntity rider, CompoundTag entry) {
        if (!entry.hasUUID("Mount")) return !rider.isPassenger();
        return rider.getVehicle() instanceof Mob mount && mount.isAlive()
                && entry.getUUID("Mount").equals(mount.getUUID());
    }

    private static CompoundTag top(LivingEntity rider) {
        if (!rider.hasData(HeyYaMod.WRITES) || !peek(rider).contains(KEY)) return null;
        ListTag layers = peek(rider).getList(KEY, Tag.TAG_COMPOUND);
        long now = rider.level().getGameTime();
        for (int i = layers.size() - 1; i >= 0; i--) {
            var entry = layers.getCompound(i);
            if (now < entry.getLong("Until") && matches(rider, entry)) return entry;
        }
        return null;
    }

    static boolean effective(LivingEntity rider) {
        var entry = top(rider);
        return entry == null ? HeyYaState.view(rider).detourUntil() > rider.level().getGameTime()
                : entry.getBoolean("Grant");
    }

    static boolean granted(LivingEntity rider) {
        var entry = top(rider);
        return entry != null && entry.getBoolean("Grant");
    }

    // Native Detour follows its rider. A write ends with its original ride, even on a same-tick remount.
    static void rideChanged(LivingEntity rider, boolean leaving) {
        if (rider.hasData(HeyYaMod.WRITES) && peek(rider).contains(KEY)) {
            finish(rider, entry -> entry.hasUUID("Mount") == leaving);
        }
    }

    @SubscribeEvent
    public static void tick(EntityTickEvent.Post event) {
        Entity root = event.getEntity();
        if (root.level().isClientSide() || root.isPassenger()) return;
        tickRider(root);
        if (root.isVehicle()) {
            for (Entity passenger : root.getIndirectPassengers()) tickRider(passenger);
        }
    }

    private static void tickRider(Entity entity) {
        if (!(entity instanceof LivingEntity rider)) return;
        HeyYaState.endWithoutStand(rider);
        // a rewind has taken the write; the speed it gave is not saved
        if (Detour.leftOver(rider)) changed(rider);
        if (!rider.hasData(HeyYaMod.WRITES)) return;
        // Passengers do not receive their own EntityTickEvent.
        WindowEffects.checkpoint(rider);
        if (!peek(rider).contains(KEY)) return;
        long now = rider.level().getGameTime();
        finish(rider, entry -> !rider.isAlive() || now >= entry.getLong("Until") || !matches(rider, entry));
        // A native timer already calls Detour.tick, including the particle trail.
        if (peek(rider).contains(KEY) && HeyYaState.view(rider).detourUntil() == 0) Detour.tick(rider);
    }

    private static void finish(LivingEntity rider, Predicate<CompoundTag> condition) {
        ListTag layers = peek(rider).getList(KEY, Tag.TAG_COMPOUND);
        List<UUID> ended = new ArrayList<>();
        for (int i = layers.size() - 1; i >= 0; i--) {
            var entry = layers.getCompound(i);
            if (condition.test(entry)) {
                ended.add(entry.getUUID("Record"));
                layers.remove(i);
            }
        }
        if (ended.isEmpty()) return;
        if (layers.isEmpty()) data(rider).remove(KEY);
        changed(rider);
        var server = ((ServerLevel) rider.level()).getServer();
        for (var record : ended) OverwriteLifecycle.complete(server, HeyYaMod.id("detour"), record);
    }

    private static void changed(LivingEntity rider) {
        Detour.refresh(rider);
        PacketDistributor.sendToPlayersTrackingEntityAndSelf(rider, DetourSnapshot.of(rider, top(rider)));
    }

    @SubscribeEvent
    public static void tracking(PlayerEvent.StartTracking event) {
        if (event.getEntity() instanceof ServerPlayer player && event.getTarget() instanceof LivingEntity rider
                && rider.hasData(HeyYaMod.WRITES) && peek(rider).contains(KEY)) {
            PacketDistributor.sendToPlayer(player, DetourSnapshot.of(rider, top(rider)));
        }
    }

    @SubscribeEvent public static void login(PlayerEvent.PlayerLoggedInEvent event) { refreshSelf(event); }
    @SubscribeEvent public static void respawn(PlayerEvent.PlayerRespawnEvent event) { refreshSelf(event); }
    @SubscribeEvent public static void dimension(PlayerEvent.PlayerChangedDimensionEvent event) { refreshSelf(event); }

    private static void refreshSelf(PlayerEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            PacketDistributor.sendToPlayer(player, DetourSnapshot.of(player, top(player)));
        }
    }

    static void predict(LivingEntity rider, long until, boolean grant, UUID mount) {
        if (until <= rider.level().getGameTime()) {
            peek(rider).remove(KEY);
            return;
        }
        var entry = new CompoundTag();
        entry.putLong("Until", until);
        entry.putBoolean("Grant", grant);
        if (mount != null) entry.putUUID("Mount", mount);
        ListTag layers = new ListTag();
        layers.add(entry);
        data(rider).put(KEY, layers);
    }
}
