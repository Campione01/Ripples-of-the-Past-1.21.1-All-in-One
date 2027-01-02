package rotp.addons.twoh;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.stream.Stream;

import net.minecraft.core.GlobalPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import org.jetbrains.annotations.Nullable;
import rotp.addons.twoh.net.OverwriteChargeV2Payload;
import rotp.addons.twoh.net.OverwriteFxPayload;
import rotp.addons.twoh.net.OverwriteWire.*;
import rotp.addons.twoh.overwrite.*;
import rotp.addons.twoh.overwrite.OverwriteAvailability.Code;
import rotp.addons.twoh.overwrite.OverwriteOperationDefinition.Handler;
import rotp.addons.twoh.overwrite.area.AreaOverwrites;
import rotp.addons.twoh.selfoverwrite.SelfOverwriteAct;
import rotp.addons.twoh.timeflow.TwohTimeFlow;
import rotp.addons.twoh.worldrules.WorldRuleDefinition.Scope;
import rotp.addons.twoh.worldrules.WorldRuleViews;
import rotp.core.api.history.WorldHistory;
import rotp.core.api.time.EntityTimeRates;
import rotp.core.init.ModStatusEffects;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.subsystems.timestop.TimeStopState;

import static rotp.addons.twoh.TwohOverwriteChecks.*;
import static rotp.addons.twoh.TwohOverwriteRuntime.*;
import static rotp.addons.twoh.TwohOverwriteSession.*;
import static rotp.addons.twoh.TwohOverwriteWrites.*;

/** Runs spoken and held charges for TwohOverwriteRuntime and sends their progress and effects. */
final class TwohOverwriteCharges {
    /**
     * The one charge a player can have. Over Heaven's lasts as long as its key is held and has no {@code spoken}; every
     * other runs by itself for {@code required} ticks of world time and then writes.
     */
    record Charge(List<Entry> entries, long total, int required, long startedAt, @Nullable Spoken spoken) {
        /** How he is seen while he writes on himself; null for every other charge. */
        @Nullable TwohSelfOverwrites.Show self() {
            return spoken == null ? null : spoken.self();
        }
    }

    /**
     * What a charge that needs no key says and shows, and what comes of it. {@code shown} is the whole of it in one name
     * and one price; {@code self} is null when he speaks to the world.
     */
    private record Spoken(ChargeEntry shown, TwohVoice.ChargeLine line, @Nullable TwohSelfOverwrites.Show self, Ending ending) {}

    /** A spoken charge ends in one of two ways, once. */
    private interface Ending {
        /**
         * He has said it. Everything is checked again, written and paid, and he is told how it went.
         *
         * @return whether anything was written
         */
        boolean write(ServerPlayer player, Charge charge);

        /** It was stopped: nothing is written or paid, and what was kept for it is free again. */
        default void giveBack() {}
    }

    static boolean speaking(ServerPlayer player) {
        var data = USERS.get(player);
        return data != null && data.charge != null && data.charge.spoken() != null;
    }

    /** Whether he speaks to the world, which takes all of his Stand. Beside a charge on himself it does what it always does. */
    static boolean changingWorld(ServerPlayer player) {
        return speaking(player) && state(player).charge.self() == null;
    }

    /** One charge at a time. He hears and sees what he is at, so nothing is said of a press that this refuses. */
    static boolean charging(ServerPlayer player) {
        return state(player).charge != null || BlackHoleAbility.charging(player);
    }

    /**
     * A world rule, a time flow or an area write, by the page's button or the key: he says his line and the world changes
     * as it ends. All of it is checked before he begins, so that he never speaks for a write that cannot be.
     *
     * @return whether he began
     */
    static boolean speak(ServerPlayer player, WriteRequest write) {
        var data = state(player);
        var order = write.order();
        if (charging(player)) return false;
        var flow = order.timeFlow();
        boolean aimed = flow != null && flow.aimedAt() != null;
        var place = aimed ? Vec3.atBottomCenterOf(flow.aimedAt()) : player.position();
        var entries = new ArrayList<Entry>();
        var refused = new ArrayList<ChargeSkip>();
        boolean silenced = silenced(player);
        AreaOverwrites.pressed(player);
        if (!silenced) {
            callStand(player);
            gather(player, data, aimed ? new WriteRequest(WORLD.at(place), write.ref(), order) : write, entries, refused);
        }
        if (order.worldRule() != null && !entries.isEmpty()) {
            // a preview does not ask for building rights
            var code = order.worldRule().quote(player, player.blockPosition()).status();
            if (code != Code.OK) {
                refused.add(new ChargeSkip(entries.getFirst().descriptor(), code, null));
                entries.clear();
            }
        }
        var subject = worldSubject(player, WORLD.at(place), write.ref(), order);
        long total = sum(entries);
        boolean moved = !entries.isEmpty() && priceMoved(write, total);
        boolean affordable = moved || TwohSoulEnergy.get(player) >= total;
        if (entries.isEmpty() || moved || !affordable) {
            var results = silenced ? List.of(new ChargeResult(subject, ResultCode.INTERRUPTED, null))
                    : moved ? List.of(new ChargeResult(subject, ResultCode.PRICE_CHANGED, (double) total))
                    : affordable ? List.<ChargeResult>of() : List.of(new ChargeResult(subject, ResultCode.NO_SOULS, (double) total));
            TwohPayloads.send(player, new OverwriteChargeV2Payload(ChargePhase.END, false, List.of(chargeEntry(order, total, subject)),
                    total, 0, 0, affordable, refused, results));
            if (results.isEmpty()) AreaOverwrites.tellWhy(player, order.id());
            // the page prices a world write by what it was told of him and his Heaven
            if (moved) syncOpenPage(player);
            return false;
        }
        var line = wide(order) ? TwohVoice.ChargeLine.TRUTH_AS_I_WILL : TwohVoice.ChargeLine.THIS_IS_THE_TRUTH;
        // while he speaks the price of each stands on his screen
        var writes = entries.stream().map(entry -> new WriteRequest(entry.bound().at(place), entry.ref(),
                entry.order().placed(), entry.external(), entry.cost())).toList();
        data.aimedFlow = null;
        begin(player, data, new Charge(List.copyOf(entries), total, line.ticks, player.level().getGameTime(),
                new Spoken(chargeEntry(order, total, subject), line, null, new WorldEnding(player, writes, refused))));
        AreaOverwrites.hold(player, order.id(), line.ticks);
        syncTimeFlow(player, data, null);
        return true;
    }

    /** {@code refused}: what was refused from the start. */
    private record WorldEnding(ServerPlayer writer, List<WriteRequest> writes, List<ChargeSkip> refused) implements Ending {
        @Override
        public boolean write(ServerPlayer player, Charge charge) {
            boolean written = false;
            AreaOverwrites.pressed(player);
            try {
                written = writeWorld(player, charge, writes, refused);
            } finally {
                AreaOverwrites.release(player, written);
            }
            return written;
        }

        @Override
        public void giveBack() {
            AreaOverwrites.release(writer, false);
        }
    }

    /**
     * A write on himself, by the page's button or a chosen slot. It is checked before he begins and again at the end, where
     * it costs what it costs then: he may have been hit or have walked on. An add-on's quote still holds, or it is refused.
     */
    static void speakOnHimself(ServerPlayer player, WriteRequest asked, boolean quick) {
        if (charging(player)) return;
        var order = asked.order();
        var subject = himself(asked.ref(), Component.translatable(order.definition().nameKey()));
        if (silenced(player)) {
            interrupted(player, chargeEntry(order, 0, subject));
            return;
        }
        var stand = callStand(player);
        var entries = new ArrayList<Entry>();
        gather(player, state(player), asked, entries, new ArrayList<>());
        long total = sum(entries);
        if (stand == null || entries.isEmpty() || priceMoved(asked, total) || TwohSoulEnergy.get(player) < total) {
            // it comes to nothing, and he reads why in the words of every other write
            writeOrders(player, List.of(asked), quick);
            return;
        }
        var place = player.position();
        var writes = entries.stream().map(entry -> new WriteRequest(entry.bound().at(place), entry.ref(), entry.order(),
                entry.external())).toList();
        beginOnHimself(player, stand, chargeEntry(order, total, subject),
                TwohSelfOverwrites.act(order.definition(), quick), (speaker, charge) ->
                        writeOrders(speaker, writes, true, false, charge.required()).stream()
                                .anyMatch(result -> written(result)
                                        || order.positionInput() != null && result.code() == ResultCode.RUNNING));
    }

    /**
     * The same for a write that is no order of the catalogue. Once he has begun, one of its two ends is called, once.
     *
     * @return whether he began. If not he has been told why, unless he is at another write
     */
    static boolean speakOnHimself(ServerPlayer player, TwohSelfOverwrites.SelfWrite write) {
        if (charging(player)) return false;
        var shown = new ChargeEntry(-1, write.souls(), himself(SELF_REF, write.name()));
        if (silenced(player)) {
            interrupted(player, shown);
            return false;
        }
        var stand = callStand(player);
        if (stand == null && !write.withoutStand()) {
            player.displayClientMessage(Component.translatable("jojo.message.action_condition.no_stand_part.arms"), true);
            return false;
        }
        beginOnHimself(player, stand, shown, write.act(), new Ending() {
            @Override
            public boolean write(ServerPlayer speaker, Charge charge) {
                // first the end of the charge, which takes its line off his screen, then what the write has to say
                TwohPayloads.send(speaker, new OverwriteChargeV2Payload(ChargePhase.END, false, List.of(shown), shown.cost(),
                        charge.required(), charge.required(), true, List.of(), List.of()));
                return write.finish().getAsBoolean();
            }

            @Override
            public void giveBack() {
                write.giveBack().run();
            }
        });
        return true;
    }

    private static void beginOnHimself(ServerPlayer player, @Nullable StandEntity stand, ChargeEntry shown, SelfOverwriteAct act,
            Ending ending) {
        begin(player, state(player), new Charge(List.of(), shown.cost(), act.chargeTicks(), player.level().getGameTime(),
                new Spoken(shown, TwohSelfOverwrites.line(act), TwohSelfOverwrites.Show.begin(player, stand, act), ending)));
    }

    /** What he writes on himself is named after the write: that it is on him he knows. */
    private static TargetDescriptor himself(TargetRef ref, Component write) {
        return new TargetDescriptor(ref, -1, write, null);
    }

    /** A stunned Stand or a body held still in time cannot begin to speak. */
    private static void interrupted(ServerPlayer player, ChargeEntry shown) {
        TwohPayloads.send(player, new OverwriteChargeV2Payload(ChargePhase.END, false, List.of(shown), shown.cost(), 0, 0,
                true, List.of(), List.of(new ChargeResult(shown.target(), ResultCode.INTERRUPTED, null))));
    }

    /** Whether the write reaches a whole dimension or the universe, which he says with the longer line. */
    private static boolean wide(TwohOverwriteOrder order) {
        if (order.worldRule() != null) return order.worldRule().global();
        var scope = order.timeFlow() == null ? Scope.AREA : order.timeFlow().spec().scope();
        return scope == Scope.DIMENSION || scope == Scope.UNIVERSE;
    }

    static void begin(ServerPlayer player, UserState data, Charge charge) {
        data.charge = charge;
        data.lastChargeUpdate = 0;
        syncCharge(player, charge, ChargePhase.START, List.of(), List.of());
        if (charge.self() == null) broadcast(player, charge, FxKind.CHARGE_START);
        if (charge.spoken() != null) TwohVoice.startChargeLine(player, charge.spoken().line());
    }

    /** He has said it: it is written, if it still may be. */
    static void finishSpoken(ServerPlayer player, UserState data, Charge charge) {
        data.charge = null;
        data.spokenEndedAt = player.level().getGameTime();
        if (!TwohVoice.withoutLine(player, () -> charge.spoken().ending().write(player, charge))) breakOff(player, charge);
    }

    /** {@code notAllowed}: what was refused from the start; the other writes keep their place and the provider's quote. */
    private static boolean writeWorld(ServerPlayer player, Charge charge, List<WriteRequest> writes, List<ChargeSkip> notAllowed) {
        var paid = new ArrayList<ChargeEntry>();
        var refused = new ArrayList<>(notAllowed);
        var results = new ArrayList<ChargeResult>();
        for (var write : writes) {
            // Whoever was taken out of it since, see spare.
            if (charge.entries().stream().noneMatch(entry -> java.util.Objects.equals(entry.bound().identity(), write.bound().identity()))) {
                continue;
            }
            var entries = new ArrayList<Entry>();
            gather(player, state(player), write, entries, refused);
            if (repriced(write, entries, paid, results)) continue;
            for (var entry : entries) {
                paid.add(chargeEntry(entry.order(), entry.cost(), entry.descriptor()));
                results.add(commitWrite(player, entry, OverwriteFxPayload.Pose.WORLD, new ClampNote()));
            }
        }
        var shown = charge.spoken().shown();
        if (paid.isEmpty()) paid.add(new ChargeEntry(shown.operationIndex(), 0, shown.target()));
        TwohPayloads.send(player, new OverwriteChargeV2Payload(ChargePhase.END, false, paid, total(paid), charge.required(),
                charge.required(), results.stream().noneMatch(result -> result.code() == ResultCode.NO_SOULS), refused, results));
        boolean written = results.stream().anyMatch(TwohOverwriteWrites::written);
        if (!written) writes.forEach(write -> AreaOverwrites.tellWhy(player, write.order().id()));
        syncOpenPage(player);
        return written;
    }

    /** Nothing came of the charge: its picture goes out on every screen. */
    private static void breakOff(ServerPlayer player, Charge charge) {
        if (charge.self() != null) charge.self().breakOff(player);
        else broadcast(player, charge, FxKind.CHARGE_END);
    }

    static ChargeEntry chargeEntry(TwohOverwriteOrder order, long cost, TargetDescriptor target) {
        return new ChargeEntry(order.wire(-1).operationIndex(), cost, target);
    }

    static long total(List<ChargeEntry> entries) {
        return entries.stream().mapToLong(ChargeEntry::cost).reduce(0L, (a, b) -> a + Math.min(Long.MAX_VALUE - a, b));
    }

    /** World rules, time flows and area writes have no target of their own: they are named after what they write. */
    static TargetDescriptor worldSubject(ServerPlayer player, Bound binding, TargetRef ref, TwohOverwriteOrder order) {
        var rule = order.worldRule() == null ? null : WorldRuleViews.definition(order.worldRule().id());
        var definition = order.definition();
        var name = rule != null ? Component.translatable(rule.nameKey())
                : definition != null ? Component.translatable(definition.nameKey()) : Component.empty();
        return new TargetDescriptor(ref, -1, name, binding.block(player));
    }

    static boolean speak(ServerPlayer player, TwohTimeFlow.Selection selection) {
        return speak(player, selection, -1);
    }

    /** {@code shownSouls}: the price he presses for, -1 for none. */
    static boolean speak(ServerPlayer player, TwohTimeFlow.Selection selection, long shownSouls) {
        return speak(player, new WriteRequest(WORLD, WORLD_REF, TwohOverwriteOrder.timeFlow(selection), null, shownSouls));
    }

    /**
     * Shows an undo, and an arrival, on the body that is there now, or at the place where there is none any more. False: the
     * usual broadcast has its target.
     *
     * @param item where the item is that the undone write was on, {@link TargetRef#NONE} when it was on anything else
     */
    static boolean showReturned(ServerPlayer player, Entry entry, @Nullable UUID returning, @Nullable GlobalPos back,
            TargetRef item) {
        var definition = entry.order().definition();
        if (definition == null) return false;
        var chosen = entry.descriptor();
        boolean undo = definition.handler() == Handler.RESTORE_TRUTH;
        if (!undo && (chosen.entityId() >= 0 || chosen.position() != null)) return false;
        Entity body = chosen.entityId() < 0 ? null : player.serverLevel().getEntity(chosen.entityId());
        if (body == null && returning != null) body = TwohWriteFx.find(player.server, returning);
        var place = chosen.position() == null ? back : GlobalPos.of(player.level().dimension(), chosen.position());
        if (undo && body == null && place != null) {
            TwohWriteFx.undone(player, player.server.getLevel(place.dimension()), null, Vec3.atCenterOf(place.pos()), item);
        } else if (undo) {
            TwohWriteFx.undone(player, body == null ? player : body, item);
        } else if (body != null) {
            TwohWriteFx.show((ServerLevel) body.level(), body, body.position(), definition.group(), definition.id());
        }
        return undo || body != null;
    }

    static int scaledChargeTicks(ServerPlayer player, int base) {
        return Math.max(1, (int) Math.round(base * TwohCorpsePower.of(player).overwriteChargeMultiplier()));
    }

    static long sum(List<Entry> entries) {
        long total = 0;
        for (Entry entry : entries) {
            long quote = entry.cost();
            total = quote > Long.MAX_VALUE - total ? Long.MAX_VALUE : total + quote;
        }
        return total;
    }

    static void updateCharge(ServerPlayer player, UserState data, Charge charge) {
        int elapsed = held(player, charge);
        boolean full = elapsed >= charge.required();
        boolean reachedRequiredTicks = full && data.lastChargeUpdate < charge.required();
        if (elapsed - data.lastChargeUpdate >= SYNC_TICKS || reachedRequiredTicks) {
            data.lastChargeUpdate = elapsed;
            syncCharge(player, charge, ChargePhase.UPDATE, List.of(), List.of());
        }
    }

    static void cancel(ServerPlayer player, ResultCode code) {
        var data = USERS.get(player);
        if (data == null || data.charge == null) return;
        var charge = data.charge;
        var spoken = charge.spoken();
        data.charge = null;
        if (spoken != null) {
            data.spokenEndedAt = player.level().getGameTime();
            TwohVoice.stopChargeLine(player, spoken.line());
            spoken.ending().giveBack();
        }
        var rows = spoken != null ? List.of(new ChargeResult(spoken.shown().target(), code, null))
                : charge.entries().stream().map(entry -> new ChargeResult(entry.descriptor(), code, null)).toList();
        syncCharge(player, charge, ChargePhase.END, List.of(), rows);
        breakOff(player, charge);
    }

    /**
     * Takes one being out of every write that is still being charged. The others are written when their time comes; a charge
     * that has nobody left breaks off.
     *
     * @param writers whose writes may be stopped
     * @return those who had charged something for him
     */
    static Set<UUID> spare(LivingEntity being, Predicate<UUID> writers) {
        var stopped = new LinkedHashSet<UUID>();
        for (var player : List.copyOf(USERS.keySet())) {
            var data = USERS.get(player);
            if (data.charge == null || player.server != being.getServer()) continue;
            var charge = data.charge;
            var left = charge.entries().stream().filter(entry -> !entry.bound().isOf(being)).toList();
            if (left.size() == charge.entries().size() || !writers.test(player.getUUID())) continue;
            if (left.isEmpty()) cancel(player, ResultCode.TARGET_LOST);
            else data.charge = new Charge(left, sum(left), charge.required(), charge.startedAt(), charge.spoken());
            stopped.add(player.getUUID());
        }
        return stopped;
    }

    static int held(ServerPlayer player, Charge charge) {
        return (int) Math.min(Integer.MAX_VALUE, Math.max(0, player.level().getGameTime() - charge.startedAt()));
    }

    static void syncCharge(ServerPlayer player, Charge charge, ChargePhase phase, List<ChargeSkip> skipped,
            List<ChargeResult> results) {
        var spoken = charge.spoken();
        var entries = spoken != null ? List.of(spoken.shown())
                : charge.entries().stream().map(entry -> chargeEntry(entry.order(), entry.cost(), entry.descriptor())).toList();
        TwohPayloads.send(player, new OverwriteChargeV2Payload(phase, spoken == null, entries, charge.total(),
                charge.required(), held(player, charge), TwohSoulEnergy.get(player) >= charge.total(), skipped, results));
    }

    static void broadcast(ServerPlayer player, Charge charge, FxKind kind) {
        var viewers = new LinkedHashSet<ServerPlayer>();
        for (Entry entry : charge.entries()) {
            addTargetFxPlayers(player.serverLevel(), entry.descriptor(), viewers);
        }
        broadcast(player, viewers, picture(player, charge, kind));
    }

    static OverwriteFxPayload picture(ServerPlayer player, Charge charge, FxKind kind) {
        boolean starts = kind == FxKind.CHARGE_START;
        return picture(player, charge.entries(), null, kind, List.of(), starts ? charge.required() : 0,
                starts ? charge.startedAt() : 0, charge.spoken() == null ? OverwriteFxPayload.Pose.NONE : OverwriteFxPayload.Pose.WORLD);
    }

    /** Who comes into sight while a charge runs sees it as far as it is. */
    static void showCharge(PlayerEvent.StartTracking event) {
        if (!(event.getEntity() instanceof ServerPlayer viewer) || !(event.getTarget() instanceof ServerPlayer player)) return;
        var data = USERS.get(player);
        if (data == null || data.charge == null) return;
        if (data.charge.self() != null) data.charge.self().showTo(viewer, player);
        else TwohPayloads.send(viewer, picture(player, data.charge, FxKind.CHARGE_START));
    }

    static void addTargetFxPlayers(ServerLevel level, TargetDescriptor descriptor, Set<ServerPlayer> viewers) {
        Entity target = descriptor.entityId() >= 0 ? level.getEntity(descriptor.entityId()) : null;
        if (target != null) {
            TwohPayloads.addTrackingPlayers(level, target, viewers);
            TwohPayloads.addNearbyFxPlayers(level, target.position(), viewers);
        }
        if (descriptor.position() != null) {
            TwohPayloads.addNearbyFxPlayers(level, Vec3.atCenterOf(descriptor.position()), viewers);
        }
    }

    static void broadcast(ServerPlayer player, List<Entry> entries, List<OverwriteFxPayload.OperationFx> operations,
            Set<ServerPlayer> viewers, OverwriteFxPayload.Pose pose) {
        broadcast(player, viewers, picture(player, entries, null, FxKind.SUCCESS, operations, 0, 0, pose));
    }

    /** {@code became}: what the entry's target was turned into; null where it is still itself. */
    static void broadcast(ServerPlayer player, Entry entry, @Nullable TargetDescriptor became,
            List<OverwriteFxPayload.OperationFx> operations, Set<ServerPlayer> viewers, OverwriteFxPayload.Pose pose) {
        broadcast(player, viewers, picture(player, List.of(entry), became, FxKind.SUCCESS, operations, 0, 0, pose));
    }

    static void broadcast(ServerPlayer player, Set<ServerPlayer> viewers, OverwriteFxPayload payload) {
        var level = player.serverLevel();
        TwohPayloads.addTrackingPlayers(level, player, viewers);
        TwohPayloads.addNearbyFxPlayers(level, player.position(), viewers);
        TwohWriteFx.send(viewers, payload);
    }

    private static OverwriteFxPayload picture(ServerPlayer player, List<Entry> entries, @Nullable TargetDescriptor became, FxKind kind,
            List<OverwriteFxPayload.OperationFx> operations, int ticks, long startedAt, OverwriteFxPayload.Pose pose) {
        var definition = entries.getFirst().order().definition();
        var targets = Stream.concat(entries.stream().map(entry -> shown(player, entry)), Stream.ofNullable(became)).toList();
        return new OverwriteFxPayload(kind, definition == null ? "world" : definition.group(), player.getId(),
                targets, 1.0, null, false, Vec3.ZERO, operations, ticks, startedAt, pose);
    }

    /** The target as the picture names it: of a cell where on its holder it is, not its row on his page. */
    private static TargetDescriptor shown(ServerPlayer player, Entry entry) {
        var chosen = entry.descriptor();
        return chosen.target().kind() != TargetKind.CELL ? chosen
                : new TargetDescriptor(shownCell(player, entry), chosen.entityId(), chosen.name(), chosen.position());
    }

    /** Of an entry whose target is a cell. */
    static TargetRef shownCell(ServerPlayer player, Entry entry) {
        var holder = player.serverLevel().getEntity(entry.descriptor().entityId());
        return TwohWriteFx.itemIn(entry.bound().cell().cells().stream().map(TwohCells.Shown::cell).toList(), holder);
    }

    /** A place goes back when everything else in this tick is done, and only if he can still go on then. */
    static void finishBetweenTicks(ServerPlayer player, UserState data, Charge charge) {
        boolean waits = WorldHistory.runAtSafePoint(player.server, () -> {
            if (data.charge == charge && canGoOn(player, charge)) finishSpoken(player, data, charge);
        });
        if (!waits) cancel(player, ResultCode.CANCELLED);
        else AreaOverwrites.announce(player);
    }

    /** His Stand is with him, unless he began alone, and nothing holds them still; and he is still the one he began to write on. */
    static boolean canGoOn(ServerPlayer player, Charge charge) {
        var stand = standFor(player);
        var self = charge.self();
        return (self != null && self.alone() ? canOverwrite(player) : stand != null && !isBeingPutAway(stand))
                && !silenced(player) && (self == null || self.sameForm(player));
    }

    /** Neither he nor his Stand can go on, or his key could not stop him any more. */
    static boolean silenced(ServerPlayer player) {
        var stand = standFor(player);
        return stand != null && ModStatusEffects.isStunned(stand) || TimeStopState.shouldFreezeOnServer(player)
                || EntityTimeRates.isPersonallyFrozen(player);
    }
}
