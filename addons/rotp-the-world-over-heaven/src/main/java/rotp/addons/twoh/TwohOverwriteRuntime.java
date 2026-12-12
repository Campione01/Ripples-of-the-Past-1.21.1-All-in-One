package rotp.addons.twoh;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;

import com.mojang.logging.LogUtils;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import org.jetbrains.annotations.Nullable;
import rotp.addons.twoh.net.OverwriteArmedPayload;
import rotp.addons.twoh.net.OverwriteChargeV2Payload;
import rotp.addons.twoh.net.OverwriteClientPayloads;
import rotp.addons.twoh.net.OverwriteFxPayload;
import rotp.addons.twoh.net.OverwriteZoneStopPayload;
import rotp.addons.twoh.net.TouchMarksV2Payload;
import rotp.addons.twoh.net.OverwriteWire.*;
import rotp.addons.twoh.overwrite.*;
import rotp.addons.twoh.overwrite.OverwriteAvailability.Code;
import rotp.addons.twoh.overwrite.OverwriteOperationDefinition.Handler;
import rotp.addons.twoh.overwrite.OverwriteTargetLock;
import rotp.addons.twoh.overwrite.block.BlockOverwrites;
import rotp.addons.twoh.overwrite.conversion.ConversionResult;
import rotp.addons.twoh.overwrite.conversion.ConversionService;
import rotp.addons.twoh.overwrite.conversion.ConversionService.RecordView;
import rotp.addons.twoh.overwrite.conversion.VesselLocations;
import rotp.addons.twoh.overwrite.individualtime.IndividualTimePolicy;
import rotp.addons.twoh.overwrite.limits.CorpseLimitsPayload;
import rotp.addons.twoh.overwrite.limits.TwohCorpseLimits;
import rotp.addons.twoh.overwrite.limits.TwohCorpseLimits.FormTarget;
import rotp.addons.twoh.overwrite.revive.ReviveRecords;
import rotp.addons.twoh.overwrite.revive.ReviveService;
import rotp.addons.twoh.overwrite.rewind.TwohRewindJournal;
import rotp.addons.twoh.realm.RealmPricing;
import rotp.addons.twoh.overwrite.stand.StandOverwriteMarks;
import rotp.addons.twoh.overwrite.stand.StandOverwriteMarks.Key;
import rotp.addons.twoh.overwrite.stand.StandOverwrites;
import rotp.addons.twoh.overwrite.worldeffects.WorldEffectOverwrites;
import rotp.addons.twoh.timeflow.TimeFlowPayloads;
import rotp.addons.twoh.timeflow.TwohTimeFlow;
import rotp.addons.twoh.worldrules.TwohWorldRules;
import rotp.core.impl.stands._entitybase.StandMeleeReach;
import rotp.core.powersystem.standpower.StandInstance.StandPart;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.subsystems.target.StandPrecisionRay;
import rotp.core.subsystems.target.ActionTarget;

import static rotp.addons.twoh.net.OverwriteWire.MAX_BATCH_MARKS;
import static rotp.addons.twoh.net.OverwriteWire.MAX_MARKS;

public final class TwohOverwriteRuntime implements TwohOverwriteInputs.Handler {
    private static final Map<ServerPlayer, UserState> USERS = new WeakHashMap<>();
    private static final int SYNC_TICKS = 10;
    /** The shortest hold of a world write, so a tap never casts one. */
    static final int WORLD_HOLD_MIN_TICKS = 10;
    private static final Bound WORLD = new Bound(TargetKind.WORLD, null, false);

    record Bound(TargetKind kind, @Nullable UUID identity, boolean inContact, @Nullable OverwriteTargetLock object,
                 boolean areaOrigin, @Nullable TwohOverwritePage.WorldRestore worldRestore, @Nullable Key standKey,
                 @Nullable WorldEffectOverwrites.Lock worldEffect) {
        Bound(TargetKind kind, @Nullable UUID identity, boolean inContact, @Nullable OverwriteTargetLock object,
                boolean areaOrigin) {
            this(kind, identity, inContact, object, areaOrigin, null, null, null);
        }

        static Bound worldRestore(TwohOverwritePage.WorldRestore restore) {
            return new Bound(TargetKind.WORLD, null, false, null, false, restore, null, null);
        }

        static Bound stand(Key key) {
            return new Bound(TargetKind.STAND, key.userId(), false, null, false, null, key, null);
        }
        static Bound worldEffect(WorldEffectOverwrites.Lock lock) {
            return new Bound(TargetKind.WORLD, null, false, null, false, null, null, lock);
        }

        Bound(TargetKind kind, @Nullable UUID identity, boolean inContact) {
            this(kind, identity, inContact, null, false);
        }

        Bound(TargetKind kind, @Nullable UUID identity, boolean inContact, boolean areaOrigin) {
            this(kind, identity, inContact, null, areaOrigin);
        }

        static Bound object(TargetKind kind, OverwriteTargetLock lock) {
            return new Bound(kind, lock.selection().entity(), false, lock, false);
        }
    }
    record Entry(Bound bound, TargetRef ref, TwohOverwriteOrder order, TargetDescriptor descriptor, long cost,
            int ritualTicks, @Nullable TwohTimeFlow.Quote timeFlowQuote, @Nullable RealmPricing.Quote realmQuote) {
        Entry(Bound bound, TargetRef ref, TwohOverwriteOrder order, TargetDescriptor descriptor, long cost) {
            this(bound, ref, order, descriptor, cost, 0, null, null);
        }
    }
    record Check(Code code, long cost, int ritualTicks, @Nullable RealmPricing.Quote realmQuote) {
        Check(Code code, long cost) { this(code, cost, 0, null); }
        Check(Code code, long cost, int ritualTicks) { this(code, cost, ritualTicks, null); }
    }

    private record DirectPlan(Check check, @Nullable LivingEntity target,
                              @Nullable java.util.function.LongSupplier perform, double clampedTo) {
        private DirectPlan(Check check, @Nullable LivingEntity target, @Nullable java.util.function.LongSupplier perform) {
            this(check, target, perform, Double.NaN);
        }

        private DirectPlan(Code code) { this(new Check(code, 0), null, null); }

        /** The same plan, writing {@code written} where {@code asked} was asked: the corpse held it to its limit. */
        private DirectPlan held(double asked, double written) {
            return new DirectPlan(check, target, perform, clampedBy(asked, written) ? written : Double.NaN);
        }

        private static DirectPlan fullPayment(Check check, @Nullable LivingEntity target,
                @Nullable java.util.function.BooleanSupplier action) {
            return new DirectPlan(check, target, action == null ? null : () -> action.getAsBoolean() ? check.cost() : -1);
        }
    }

    /** A held charge: Over Heaven's, or a world write's ({@code world} is then its order; owner decision 10). */
    private record Charge(List<Entry> entries, long total, int required, long startedAt,
            @Nullable TwohOverwriteOrder world) {}

    static final class UserState {
        final Map<UUID, TouchMarksV2Payload.Mark> sentMarks = new LinkedHashMap<>();
        @Nullable TwohOverwritePage session;
        @Nullable TwohOverwriteOrder pinnedWorld;
        @Nullable Charge charge;
        @Nullable CorpseLimitsPayload lastCorpseLimits;
        @Nullable TimeFlowPayloads.State lastTimeFlow;
        final TimeFlowPayloads.EditReceiver timeFlowEdits = new TimeFlowPayloads.EditReceiver();
        int lastChargeUpdate;
        final ArrayDeque<Long> acceptedRequests = new ArrayDeque<>(10);
        long lastBadPacket = Long.MIN_VALUE / 2;
    }

    static void register() {
        TwohOverwriteInputs.setHandler(new TwohOverwriteRuntime());
        OverwriteMarks.setSync(TwohOverwriteRuntime::syncMarks);
        DisplacedPlayers.setSync(TwohOverwriteRuntime::worldCatalogueChanged);
        var bus = NeoForge.EVENT_BUS;
        CorpseInterventions.register(bus);
        CorpseMiracles.register(bus);
        bus.addListener(PlayerTickEvent.Post.class, TwohOverwriteRuntime::tickPlayer);
        bus.addListener(PlayerEvent.PlayerLoggedOutEvent.class, e -> clear(e.getEntity()));
        bus.addListener(PlayerEvent.PlayerChangedDimensionEvent.class, e -> {
            clear(e.getEntity());
            if (e.getEntity() instanceof ServerPlayer player && available(player)) {
                resetMarks(player);
                syncArmed(player);
            }
        });
        bus.addListener(PlayerEvent.PlayerLoggedInEvent.class, e -> {
            if (e.getEntity() instanceof ServerPlayer player && available(player)) {
                resetMarks(player);
                syncArmed(player);
                if (!TwohTimeFlow.rows(player).isEmpty()) syncTimeFlow(player);
            }
        });
    }

    static UserState state(ServerPlayer player) {
        return USERS.computeIfAbsent(player, key -> new UserState());
    }

    /** Optional D4C hook. The trigger owns its cooldown and calls this once per nearby ally. */
    public static boolean clearCorpseLight(LivingEntity holder, LivingEntity target) {
        return CorpseMiracles.clear(holder, target, TwohOverwriteRuntime::syncRecords);
    }

    static void restoreOwn(ServerPlayer author, long id) {
        if (id < TwohOverwriteView.AUTHORED_STATE_ID_MIN) return;
        var record = OverwriteStates.authored(author).stream()
                .filter(row -> TwohOverwriteView.authoredStateId(row.id()) == id).findFirst().orElse(null);
        if (record == null) return;
        var target = OverwriteStates.loadedEntityTarget(author.server, record);
        var active = target == null ? null : OverwriteStates.find(target, record.id());
        if (active == null || !active.author().equals(author.getUUID())
                || !OverwriteStates.restore(target, record.id())) return;
        if (target.level() instanceof ServerLevel level) {
            TwohVoice.overwriteSound(level, target.position(), TwohVoice.WriteSound.NEGATE);
        }
        syncRecords(author);
        if (target instanceof ServerPlayer player && player != author) syncRecords(player);
    }

    private static void syncRecords(ServerPlayer player) {
        TwohPayloads.syncOverwrites(player);
        var data = USERS.get(player);
        if (data != null && data.session != null && data.session.alive(player)) {
            TwohPayloads.send(player, data.session.update(player, data));
        }
    }

    static boolean available(ServerPlayer player) {
        return TwohConfig.enabled() && player.isAlive()
                && (!player.isSpectator() || ConversionService.keepsOverwriteAccess(player))
                && TheWorldOverHeavenAddon.isTwoh(player);
    }

    static @Nullable StandEntity standFor(ServerPlayer player) {
        if (!available(player)) {
            return null;
        }
        var power = StandPower.get(player);
        if (power == null || power.getStandInstance().filter(instance -> instance.hasPart(StandPart.ARMS)).isEmpty()) {
            return null;
        }
        return power.getSummonedStandEntity();
    }

    @Override
    public ActionTarget strikeTarget(ServerPlayer player) {
        var stand = standFor(player);
        var order = selectedOrder(player);
        if (stand == null || order != null && order.mode() != TargetMode.CROSSHAIR
                && order.mode() != TargetMode.CROSSHAIR_FRONT) return ActionTarget.EMPTY;
        var hit = OverwriteReach.contact(player.serverLevel(), player, stand);
        if (hit == null || !withinFistReach(player, stand, hit)) return ActionTarget.EMPTY;
        if (hit.entity() != null) {
            var target = player.serverLevel().getEntity(hit.entity());
            return target == null ? ActionTarget.EMPTY : new ActionTarget(target).withClipPos(Optional.of(hit.hit()));
        }
        return new ActionTarget(hit.position(), hit.face()).withClipPos(Optional.of(hit.hit()));
    }

    @Override
    public void strike(ServerPlayer player) {
        var stand = standFor(player);
        if (stand == null) return;
        var data = state(player);
        var order = selectedOrder(player);
        Bound binding;
        if (order == null || order.mode() == TargetMode.CROSSHAIR || order.mode() == TargetMode.CROSSHAIR_FRONT) {
            var hit = OverwriteReach.contact(player.serverLevel(), player, stand);
            if (hit == null || !withinFistReach(player, stand, hit)) return;
            binding = fistContact(player, order, hit);
        } else {
            binding = quickTarget(player, order);
            if (binding == null && order.mode() == TargetMode.LATEST_DEAD) {
                player.displayClientMessage(Component.translatable("message.rotp_twoh.overwrite.no_dead_record"), true);
            }
        }
        if (binding == null || order == null) return;
        var ref = TwohOverwriteView.descriptor(player, data, binding).target();
        var result = writeOrders(player, List.of(new WriteRequest(binding, ref, order)), true).getFirst();
        if (order == data.pinnedWorld && written(result)) {
            data.pinnedWorld = null;
            syncTimeFlow(player, data, null);
            syncArmed(player);
        }
    }

    @Override
    public boolean writeWithoutContact(ServerPlayer player) {
        var order = selectedOrder(player);
        if (order == null || order.mode() == TargetMode.CROSSHAIR || order.mode() == TargetMode.CROSSHAIR_FRONT) return false;
        if (order.mode() == TargetMode.WORLD) {
            // owner decision 10: a world rule, a time flow or an area write is cast by holding, never by a tap
            player.displayClientMessage(Component.translatable("message.rotp_twoh.overwrite.hold_to_cast"), true);
            return true;
        }
        strike(player);
        return true;
    }

    /** The world hold's length: the ritual's own, else the charge its price asks, never shorter than a tap. */
    static int worldHoldTicks(int ritualTicks, int priceTicks) {
        return Math.max(WORLD_HOLD_MIN_TICKS, ritualTicks > 0 ? ritualTicks : priceTicks);
    }

    @Override
    public boolean startWorldHold(ServerPlayer player) {
        var data = state(player);
        var order = selectedOrder(player);
        if (standFor(player) == null || data.charge != null || order == null || order.mode() != TargetMode.WORLD) {
            return false;
        }
        var ref = TwohOverwriteView.descriptor(player, data, WORLD).target();
        var entries = new ArrayList<Entry>();
        var skipped = new ArrayList<ChargeSkip>();
        collect(player, data, WORLD, ref, order, entries, skipped);
        if (entries.isEmpty()) {
            var results = skipped.stream().map(skip -> new ChargeResult(skip.target(), refusedWrite(skip.code()),
                    skip.number())).toList();
            TwohPayloads.send(player, new OverwriteChargeV2Payload(ChargePhase.END, false, List.of(), 0, 0, 0,
                    false, List.of(), results));
            return false;
        }
        int ritual = 0;
        for (Entry entry : entries) {
            ritual = Math.max(ritual, entry.timeFlowQuote() != null ? entry.timeFlowQuote().ritualTicks() : entry.ritualTicks());
        }
        long total = sum(entries);
        int priceTicks = scaledChargeTicks(player, new OverwriteCost(OverwriteDefinitions.current().tuning()).requiredTicks(total));
        Charge charge = new Charge(List.copyOf(entries), total, worldHoldTicks(ritual, priceTicks),
                player.level().getGameTime(), order);
        data.charge = charge;
        data.lastChargeUpdate = 0;
        syncCharge(player, charge, ChargePhase.START, List.of(), List.of());
        broadcast(player, charge, FxKind.CHARGE_START);
        if (order.worldRule() != null) TwohVoice.startWorldRitual(player);
        return true;
    }

    /** The world hold let go in time: its order is written as a strike would, and a pinned one is used up. */
    private static boolean releaseWorld(ServerPlayer player, UserState data, Charge charge) {
        var order = charge.world();
        var ref = TwohOverwriteView.descriptor(player, data, WORLD).target();
        var results = writeOrders(player, List.of(new WriteRequest(WORLD, ref, order)), true);
        boolean wrote = results.stream().anyMatch(TwohOverwriteRuntime::written);
        if (!wrote) {
            if (order.worldRule() != null) TwohVoice.stopWorldRitual(player);
            broadcast(player, charge, FxKind.CHARGE_END);
        } else if (order == data.pinnedWorld) {
            data.pinnedWorld = null;
            syncTimeFlow(player, data, null);
            syncArmed(player);
        }
        return wrote;
    }

    private static @Nullable TwohOverwriteOrder selectedOrder(ServerPlayer player) {
        var selected = state(player).pinnedWorld;
        if (selected != null) return selected;
        var order = TwohOverwriteOrder.armed(player);
        return order != null && TwohRealm.isInOwnRealm(player)
                ? order.withPermanent(TwohOvertimePreferences.get(player).realmPermanent()) : order;
    }

    private static boolean withinFistReach(ServerPlayer player, StandEntity stand, OverwriteReach.Target hit) {
        if (hit.entity() != null && player.serverLevel().getEntity(hit.entity()) instanceof LivingEntity body) {
            return inReach(player, stand, body);
        }
        return hit.distance() <= Math.min(objectReach(), StandMeleeReach.baseReach(stand, player));
    }

    private static @Nullable Bound fistContact(ServerPlayer player, @Nullable TwohOverwriteOrder order,
            OverwriteReach.Target hit) {
        Entity entity = hit.entity() == null ? null : player.serverLevel().getEntity(hit.entity());
        LivingEntity owner = entity instanceof StandEntity stand ? stand.getUser()
                : entity instanceof LivingEntity living ? living : null;
        if (owner != null) {
            if (!OverwriteMarks.canContact(player, owner)) return null;
            // the marks preference is for ordinary hits: the touch always marks (decision 6)
            OverwriteMarks.contact(player, owner, hit.hit());
            if (entity instanceof StandEntity manifestation) StandOverwriteMarks.contact(player, manifestation);
            var definition = order == null ? null : order.definition();
            if (definition != null && standOperation(definition.handler()) != null
                    && entity instanceof StandEntity manifestation) {
                return new Bound(TargetKind.STAND, owner.getUUID(), true, null, false, null,
                        new Key(owner.getUUID(), manifestation.getStandType()), null);
            }
            return new Bound(TargetKind.CROSSHAIR, owner.getUUID(), true);
        }
        if (order == null) return null;
        return Bound.object(order.mode() == TargetMode.CROSSHAIR_FRONT ? TargetKind.CROSSHAIR_FRONT : TargetKind.CROSSHAIR,
                OverwriteTargetLock.fromHit(player.serverLevel(), hit));
    }

    private static @Nullable LivingEntity aimedLiving(ServerPlayer player, StandEntity stand, boolean markDistance) {
        double reach = markDistance ? stand.getMaxRange() : StandMeleeReach.baseReach(stand, player);
        Entity aimed = aimedContact(player, stand, reach).getMainEntity();
        return aimed instanceof LivingEntity target && OverwriteMarks.canContact(player, target) ? target : null;
    }

    private static ActionTarget aimedContact(ServerPlayer player, StandEntity stand, double reach) {
        LivingEntity eye = stand.aimsWithoutUser() ? stand : player;
        return StandPrecisionRay.crosshair(eye, stand, reach, false, true,
                entity -> entity instanceof LivingEntity living && living != stand && living != player
                        && living.isAlive() && !living.isSpectator());
    }

    private static boolean inReach(ServerPlayer player, StandEntity stand, LivingEntity target) {
        double reach = StandMeleeReach.baseReach(stand, player);
        return target.isAlive() && target.level() == player.level()
                && target.getBoundingBox().distanceToSqr(stand.getEyePosition()) <= reach * reach
                && stand.hasLineOfSight(target);
    }

    @Override
    public boolean openPage(ServerPlayer player) {
        return openSyncedPage(player);
    }

    private static boolean openSyncedPage(ServerPlayer player) {
        var stand = standFor(player);
        if (stand == null) {
            return false;
        }
        UserState data = state(player);
        var object = OverwriteTargetLock.capture(player.serverLevel(), player, stand);
        LivingEntity aimed = object == null ? aimedLiving(player, stand, true) : null;
        data.session = new TwohOverwritePage(player, aimed, object);
        sendOpenPage(player, data);
        return true;
    }

    static void renewPage(ServerPlayer player, OverwriteClientPayloads.PageRenew request) {
        if (!acceptRequest(player)) return;
        var data = state(player);
        var page = data.session;
        if (page == null || !page.matches(player, request.nonce())) {
            badRequest(player);
            return;
        }
        if (!page.withinRenewalWindow(player)) return;
        data.session = page.renewed(player, standFor(player));
        sendOpenPage(player, data);
    }

    private static void sendOpenPage(ServerPlayer player, UserState data) {
        syncCorpseLimits(player, data);
        TwohOvertimePreferences.syncCurrent(player);
        TwohPayloads.send(player, data.session.openPaged(player, data));
        syncTimeFlow(player, data, null);
        syncArmed(player);
        TwohPayloads.send(player, ItemCreation.picker(player));
    }

    static void worldCatalogueChanged(ServerPlayer player) {
        if (!available(player)) return;
        var data = state(player);
        if (data.session == null) return;
        if (data.session.alive(player)) {
            TwohPayloads.send(player, data.session.update(player, data));
        } else {
            data.session = null;
            openSyncedPage(player);
        }
    }

    static boolean acceptRequest(ServerPlayer player) {
        if (!available(player)) {
            return false;
        }
        UserState data = state(player);
        long now = player.serverLevel().getGameTime();
        while (!data.acceptedRequests.isEmpty() && now - data.acceptedRequests.getFirst() >= 20) {
            data.acceptedRequests.removeFirst();
        }
        if (data.acceptedRequests.size() >= 10) {
            return false;
        }
        data.acceptedRequests.addLast(now);
        return true;
    }

    static boolean acceptRequest(ServerPlayer player, SessionNonce nonce) {
        if (!acceptRequest(player)) return false;
        var data = state(player);
        var page = data.session;
        if (page == null || !page.matches(player, nonce)) {
            badRequest(player);
            return false;
        }
        if (page.renew(player)) {
            TwohPayloads.send(player, page.update(player, data));
        }
        return true;
    }

    static void editTimeFlow(ServerPlayer player, TimeFlowPayloads.Edit request) {
        UserState data = state(player);
        var page = data.session;
        if (page == null || !page.matches(player, request.nonce())) {
            badRequest(player);
            return;
        }
        long now = player.serverLevel().getGameTime();
        data.timeFlowEdits.retain(page.nonce(), now);
        request = data.timeFlowEdits.accept(request, now);
        if (request == null) return;
        var selection = TwohTimeFlow.select(player, request.spec());
        var quote = standFor(player) == null
                ? new TwohTimeFlow.Quote(Code.DISABLED, 0, 0) : TwohTimeFlow.quote(player, selection);
        var code = quote.code();
        boolean armed = false;
        if (request.arm() && code == Code.OK) {
            data.pinnedWorld = TwohOverwriteOrder.timeFlow(selection);
            syncArmed(player);
            armed = true;
        }
        syncTimeFlow(player, data, new TimeFlowPayloads.Reply(request.revision(), armed, request.spec(), code,
                code == Code.OK ? quote.souls() : 0, 0));
    }

    static boolean stopTimeFlow(ServerPlayer player, TimeFlowPayloads.Stop request) {
        UserState data = state(player);
        if (data.session == null || !data.session.matches(player, request.nonce())
                || !available(player) || !TwohTimeFlow.stop(player, request.field())) return false;
        syncTimeFlow(player, data, null);
        return true;
    }

    static void syncTimeFlow(ServerPlayer player) {
        syncTimeFlow(player, state(player), null);
    }

    private static void syncTimeFlow(ServerPlayer player, UserState data, @Nullable TimeFlowPayloads.Reply reply) {
        var page = data.session;
        var order = data.pinnedWorld;
        var armed = order == null || order.timeFlow() == null ? null : order.timeFlow().spec();
        var nonce = page == null || !page.alive(player) ? null : page.nonce();
        data.timeFlowEdits.retain(nonce, player.serverLevel().getGameTime());
        var view = new TimeFlowPayloads.State(nonce, TwohTimeFlow.limits(player), armed, null, TwohTimeFlow.rows(player));
        if (reply != null || !view.equals(data.lastTimeFlow)) {
            TwohPayloads.sendTimeFlow(player, reply == null ? view
                    : new TimeFlowPayloads.State(nonce, view.limits(), armed, reply, view.fields()));
            data.lastTimeFlow = view;
        }
    }

    static void queryAttributes(ServerPlayer player, rotp.addons.twoh.net.AttributeEditorPayloads.Query request) {
        var page = state(player).session;
        if (page == null || !page.matches(player, request.nonce())) return;
        var bound = page.resolve(request.target());
        var target = bound == null || bound.kind() == TargetKind.WORLD ? null : living(player, bound);
        TwohPayloads.send(player, rotp.addons.twoh.overwrite.AttributeEditor.view(player, target, request));
    }

    static void quoteOperations(ServerPlayer player, rotp.addons.twoh.net.OverwriteQuotes.Request request) {
        var page = state(player).session;
        // Admission already extended the idle expiry. A heartbeat does not need a quote reply.
        if (page == null || !page.matches(player, request.nonce()) || request.selections().isEmpty()) return;
        var quotes = request.selections().stream().map(selection -> {
            var check = previewSelection(player, page, selection);
            return new rotp.addons.twoh.net.OverwriteQuotes.Quote(selection, check.code(),
                    check.code() == Code.OK ? check.cost() : -1);
        }).toList();
        TwohPayloads.send(player, new rotp.addons.twoh.net.OverwriteQuotes.Reply(request.nonce(), request.requestId(), quotes));
    }

    private static Check previewSelection(ServerPlayer player, TwohOverwritePage page,
            rotp.addons.twoh.net.OverwriteQuotes.Selection selection) {
        var input = selection.operation();
        if (protectedFormResult(input.result())) return new Check(Code.SPECIAL, 0);
        var reference = selection.target();
        if (reference.kind() == TargetKind.WORLD && input.recordIndex() >= 0) {
            var definition = OverwriteDefinitions.current().operation(input.operationIndex());
            var selected = page.resolveWorldRestore(input.recordIndex());
            if (selected == null) return new Check(Code.TARGET_LOST, 0);
            if (definition == null || definition.handler() != Handler.RESTORE_TRUTH) return new Check(Code.WRONG_TARGET, 0);
            return check(player, Bound.worldRestore(selected),
                    new TwohOverwriteOrder(definition.id(), TargetMode.WORLD, 0, "", "", false, null));
        }
        var bound = page.resolve(reference);
        if (bound == null) {
            return new Check(reference.kind() == TargetKind.WORLD && reference.row() >= 0 ? Code.TARGET_LOST : Code.WRONG_TARGET, 0);
        }
        if (protectedHeldItem(player, bound.kind())) return new Check(Code.SPECIAL, 0);
        var target = living(player, bound);
        var sealable = target == null ? List.<ResourceLocation>of() : LivingOverwriteHandlers.sealableAbilities(target);
        var second = input.secondMarkRow() < 0 ? null : page.resolve(new TargetRef(TargetKind.MARK, input.secondMarkRow()));
        var order = TwohOverwriteOrder.fromWire(player, input, resolveRecord(player, bound, input.recordIndex()),
                sealable, second == null ? null : second.identity());
        if (order == null) return new Check(Code.WRONG_TARGET, 0);
        if (bound.object() != null && !bound.object().initialHitInReach(objectReach())) return new Check(Code.OUT_OF_REACH, 0);
        return check(player, bound, captureItemTarget(player, bound, order));
    }


    static void arm(ServerPlayer player, OverwriteClientPayloads.Arm request) {
        UserState data = state(player);
        var page = data.session;
        if (page == null || !page.matches(player, request.nonce())) {
            badRequest(player);
            return;
        }
        if (request.target().equals(TargetRef.NONE) && request.presetSlot() >= 0
                && request.operation().operationIndex() == -1 && request.operation().result() == null
                && request.operation().recordIndex() == -1 && request.markRows().isEmpty()
                && request.itemEdit() == null && request.worldRule() == null) {
            TwohOverwriteOrder.clearPreset(player, request.presetSlot());
            TwohPayloads.send(player, page.update(player, data));
            return;
        }
        if (request.worldRule() != null) {
            if (request.itemEdit() != null || !request.markRows().isEmpty()) {
                badRequest(player);
                return;
            }
            armWorldRule(player, data, page, request);
            return;
        }
        if (request.itemEdit() != null && !request.markRows().isEmpty()) {
            // These parameters require their own validated execution plan.
            syncArmed(player, List.of(new ArmSkip(request.target(), Code.DISABLED)));
            return;
        }
        if (protectedFormResult(request.operation().result())) {
            syncArmed(player, List.of(new ArmSkip(request.target(), Code.SPECIAL)));
            return;
        }
        if (!request.markRows().isEmpty()) {
            armBatch(player, page, request);
            return;
        }
        TargetRef reference = request.target();
        if (reference.kind() == TargetKind.WORLD && request.operation().recordIndex() >= 0) {
            armWorldRestore(player, page, request);
            return;
        }
        Bound bound = page.resolve(reference);
        if (reference.kind() != TargetKind.NONE && bound == null) {
            syncArmed(player, List.of(new ArmSkip(reference, Code.TARGET_LOST)));
            return;
        }
        if (request.operation().operationIndex() == -1 && bound != null) {
            if (bound.equals(WORLD)) {
                data.pinnedWorld = null;
                syncTimeFlow(player, data, null);
                syncArmed(player);
            }
            return;
        }
        if (bound != null && protectedHeldItem(player, bound.kind())) {
            syncArmed(player, List.of(new ArmSkip(reference, Code.SPECIAL)));
            return;
        }
        UUID record = resolveRecord(player, bound, request.operation().recordIndex());
        var selectedTarget = bound == null ? null : living(player, bound);
        var sealable = selectedTarget == null ? List.<ResourceLocation>of()
                : LivingOverwriteHandlers.sealableAbilities(selectedTarget);
        int secondRow = request.operation().secondMarkRow();
        var secondMark = secondRow < 0 ? null : page.resolve(new TargetRef(TargetKind.MARK, secondRow));
        var order = TwohOverwriteOrder.fromWire(player, request.operation(), record, sealable,
                secondMark == null ? null : secondMark.identity());
        if (request.itemEdit() != null && order != null) {
            var kind = TwohItemOverwrite.kind(order.definition());
            if (kind == null) {
                syncArmed(player, List.of(new ArmSkip(reference, Code.WRONG_TARGET)));
                return;
            }
            var edit = request.itemEdit();
            order = switch (kind) {
                case AURA, MEAL -> order.withGrant(edit);
                case DURABILITY -> order.withMagnitude(edit.extraDurability());
                case UNBREAKABLE -> order.withMagnitude(edit.unbreakable() ? 1 : 0);
                case NEVER_CONSUMED -> order.withMagnitude(edit.neverConsumed() ? 1 : 0);
                default -> order;
            };
        }
        if (order == null || order.definition() == null
                || bound == null && (worldEffectAction(order.definition().handler()) != null || !modeFits(order))
                || OverwriteAvailability.checkEnabled(order.definition(), TwohOverwriteView.rules(), order.magnitude()) != Code.OK) {
            badRequest(player);
            return;
        }
        if (bound != null) {
            if (request.presetSlot() >= 0) {
                badRequest(player);
                return;
            }
            write(player, bound, reference, order);
        }
        else {
            if (request.presetSlot() < 0) {
                badRequest(player);
                return;
            }
            TwohOverwriteOrder.store(player, order, request.presetSlot());
            TwohPayloads.send(player, page.update(player, data));
            syncArmed(player);
        }
    }


    private static void armWorldRestore(ServerPlayer player, TwohOverwritePage page,
            OverwriteClientPayloads.Arm request) {
        var input = request.operation();
        var operation = OverwriteDefinitions.current().operation(input.operationIndex());
        if (request.target().row() != -1 || request.presetSlot() != -1 || !request.markRows().isEmpty()
                || operation == null || operation.handler() != Handler.RESTORE_TRUTH || input.magnitude() != 0
                || input.result() != null || input.positionInput() != null || input.secondMarkRow() >= 0) {
            badRequest(player);
            return;
        }
        var selected = page.resolveWorldRestore(input.recordIndex());
        if (selected == null) {
            syncArmed(player, List.of(new ArmSkip(request.target(), Code.TARGET_LOST)));
            return;
        }
        var bound = Bound.worldRestore(selected);
        var order = new TwohOverwriteOrder(operation.id(), TargetMode.WORLD, 0, "", "", false, null);
        write(player, bound, request.target(), order);
    }

    private static void armWorldRule(ServerPlayer player, UserState data, TwohOverwritePage page,
            OverwriteClientPayloads.Arm request) {
        var input = request.operation();
        var reference = request.target();
        if (input.operationIndex() != -1 || input.recordIndex() != -1 || input.positionInput() != null
                || input.secondMarkRow() != -1 || input.result() != null || reference.row() != -1) {
            badRequest(player);
            return;
        }
        var choice = page.resolveWorldRule(request.worldRule());
        if (choice == null) {
            syncArmed(player, List.of(new ArmSkip(reference, Code.WRONG_TARGET)));
            return;
        }
        var order = TwohOverwriteOrder.worldRule(choice);
        var verdict = check(player, WORLD, order);
        if (verdict.code() != Code.OK) {
            syncArmed(player, List.of(new ArmSkip(reference, verdict.code())));
            return;
        }
        if (request.presetSlot() >= 0) {
            TwohOverwriteOrder.store(player, order, request.presetSlot());
            TwohPayloads.send(player, page.update(player, data));
        } else {
            data.pinnedWorld = order;
        }
        syncTimeFlow(player, data, null);
        syncArmed(player);
    }

    private static void armBatch(ServerPlayer player, TwohOverwritePage page,
            OverwriteClientPayloads.Arm request) {
        var order = TwohOverwriteOrder.fromWire(request.operation(), null);
        if (request.presetSlot() >= 0 || order == null || order.definition() == null || !order.definition().batch()) {
            badRequest(player);
            return;
        }
        var writes = new ArrayList<WriteRequest>();
        for (int row : request.markRows()) {
            var ref = new TargetRef(TargetKind.MARK, row);
            writes.add(new WriteRequest(page.resolve(ref), ref, order));
        }
        writeOrders(player, writes, false);
    }

    static boolean stopWorldRule(ServerPlayer player, OverwriteZoneStopPayload request) {
        var data = state(player);
        var page = data.session;
        if (page == null || !page.matches(player, request.nonce())
                || !rotp.addons.twoh.worldrules.TwohWorldRules.stop(player, request.zoneId())) {
            return false;
        }
        TwohPayloads.send(player, page.update(player, data));
        return true;
    }

    static void favorite(ServerPlayer player, OverwriteClientPayloads.Favorite request) {
        UserState data = state(player);
        var page = data.session;
        if (page == null || !page.matches(player, request.nonce())) {
            badRequest(player);
            return;
        }
        var bound = page.resolve(new TargetRef(TargetKind.MARK, request.rowIndex()));
        var target = bound == null ? null : living(player, bound);
        if (target == null || !OverwriteMarks.hasMark(player, target)
                || !TwohOvertimePreferences.setFavorite(player, bound.identity(), request.favorite())) {
            badRequest(player);
            return;
        }
        TwohPayloads.send(player, page.update(player, data));
    }

    private static boolean modeFits(TwohOverwriteOrder order) {
        var targets = order.definition().targets();
        return switch (order.mode()) {
            case SELF -> targets.contains(OverwriteOperationDefinition.Target.SELF);
            case WORLD -> targets.contains(OverwriteOperationDefinition.Target.AREA);
            case LATEST_DEAD -> targets.contains(OverwriteOperationDefinition.Target.DEAD);
            case HELD_MAIN, HELD_OFF -> targets.contains(OverwriteOperationDefinition.Target.HELD_ITEM);
            case CROSSHAIR -> targets.stream().anyMatch(target -> switch (target) {
                case MOB, PLAYER, LIVING, STAND_USER, STAND, BLOCK, ITEM_ENTITY, PROJECTILE, OBJECT -> true;
                default -> false;
            });
            case CROSSHAIR_FRONT -> targets.contains(OverwriteOperationDefinition.Target.EMPTY);
        };
    }

    static void forget(ServerPlayer player, OverwriteClientPayloads.MarkForget request) {
        UserState data = state(player);
        if (!request.markRows().isEmpty()) {
            var page = data.session;
            if (page == null || !page.matches(player, request.nonce())) {
                badRequest(player);
                return;
            }
            var targets = new ArrayList<UUID>();
            var favorites = TwohOvertimePreferences.get(player).favorites();
            for (int row : request.markRows()) {
                var bound = page.resolve(new TargetRef(TargetKind.MARK, row));
                if (bound != null && bound.identity() != null
                        && (request.markRows().size() == 1 || !favorites.contains(bound.identity()))) {
                    targets.add(bound.identity());
                }
            }
            OverwriteMarks.forget(player, targets);
            return;
        }
        Bound bound = data.session == null || !data.session.matches(player, request.nonce())
                ? null : data.session.resolve(request.target());
        if (bound == null) {
            badRequest(player);
            return;
        }
        if (bound.standKey() != null) {
            if (!StandOverwriteMarks.forget(player, bound.standKey())) {
                syncStandRows(player);
            }
            return;
        }
        if (bound.kind() == TargetKind.MARK && bound.identity() != null) {
            OverwriteMarks.forget(player, bound.identity());
        }
        else if (bound.kind() == TargetKind.DEAD && bound.identity() != null) {
            var records = ReviveRecords.get(player.server);
            if (records.findDead(player.getUUID(), bound.identity()) != null) {
                records.forget(bound.identity());
            }
        }
        syncArmed(player);
    }

    static void pick(ServerPlayer player, OverwriteClientPayloads.PresetPick request) {
        var data = state(player);
        if (request.slot() == -1) {
            TwohOverwriteOrder.clearSelection(player);
            data.pinnedWorld = null;
            syncTimeFlow(player, data, null);
            syncArmed(player);
            return;
        }
        var preset = TwohOverwriteOrder.preset(player, request.slot());
        if (preset == null) {
            player.displayClientMessage(Component.translatable("message.rotp_twoh.quick.empty"), true);
            return;
        }
        if (preset.worldRule() != null
                ? check(player, WORLD, preset).code() != Code.OK
                : preset.definition() == null || OverwriteAvailability.checkEnabled(
                        preset.definition(), TwohOverwriteView.rules(), preset.magnitude()) != Code.OK) {
            badRequest(player);
            return;
        }
        data.pinnedWorld = null;
        TwohOverwriteOrder.select(player, preset, request.slot());
        syncTimeFlow(player, data, null);
        syncArmed(player);
    }

    static void close(ServerPlayer player, OverwriteClientPayloads.PageClose request) {
        UserState data = state(player);
        if (data.session != null && data.session.matches(player, request.nonce())) {
            data.session = null;
            syncTimeFlow(player, data, null);
        }
    }

    private static void badRequest(ServerPlayer player) {
        UserState data = state(player);
        long now = player.server.getTickCount();
        if (now - data.lastBadPacket >= 1200) {
            data.lastBadPacket = now;
            LogUtils.getLogger().warn("[TWOH-OVERWRITE] Rejected overwrite input from {} ({})",
                    player.getScoreboardName(), player.getUUID());
        }
    }

    private static @Nullable UUID resolveRecord(ServerPlayer player, @Nullable Bound binding, int index) {
        if (binding == null || index < 0) {
            return null;
        }
        if (binding.standKey() != null) {
            var page = state(player).session;
            return page == null ? null : page.standRestoreId(binding.standKey(), index);
        }
        if (binding.object() != null) {
            var stand = standFor(player);
            var object = stand == null ? null : objectTarget(player, stand, binding);
            if (object == null || object.code() != Code.OK) {
                return null;
            }
            if (object.position() != null) {
                var records = BlockOverwrites.restorable(player, object.position());
                return index < records.size() ? records.get(index).id() : null;
            }
            var page = state(player).session;
            return page == null || object.entity() == null ? null : page.objectRestoreId(object.entity().getUUID(), index);
        }
        var target = living(player, binding);
        if (target == null) {
            return null;
        }
        return TwohOverwriteView.restorableRecordId(player, target, index);
    }

    static @Nullable LivingEntity living(ServerPlayer player, Bound binding) {
        if (binding.kind() == TargetKind.SELF || binding.kind() == TargetKind.WORLD) {
            return player;
        }
        if (binding.kind() == TargetKind.STAND) {
            return null;
        }
        Entity entity = binding.identity() == null ? null : player.serverLevel().getEntity(binding.identity());
        return entity instanceof LivingEntity target && target.isAlive() ? target : null;
    }

    static @Nullable ReviveRecords.DeadRecord dead(ServerPlayer player, Bound binding) {
        return binding.kind() == TargetKind.DEAD && binding.identity() != null
                ? ReviveRecords.get(player.server).findDead(player.getUUID(), binding.identity()) : null;
    }

    static @Nullable DisplacedPlayers.Row displaced(ServerPlayer player, Bound binding) {
        return binding.kind() == TargetKind.DEAD && binding.identity() != null
                ? DisplacedPlayers.rows(player).stream().filter(row -> row.id().equals(binding.identity())).findFirst().orElse(null)
                : null;
    }

    static @Nullable RecordView conversionVessel(ServerPlayer player, Bound binding) {
        if (binding.kind() != TargetKind.DEAD || binding.identity() == null) return null;
        return ConversionService.record(player.server, binding.identity())
                .filter(record -> TwohOverwriteView.conversionMatchesVessel(player, record)).orElse(null);
    }

    private static @Nullable RecordView livingConversion(ServerPlayer player, LivingEntity target, TwohOverwriteOrder order) {
        if (order.record() == null || order.definition() == null || order.definition().handler() != Handler.RESTORE_TRUTH) {
            return null;
        }
        return ConversionService.record(player.server, order.record())
                .filter(record -> record.active() && record.author().equals(player.getUUID())
                        && TwohOverwriteView.conversionMatchesLiving(target, record)).orElse(null);
    }

    private static Check checkConversionRestore(ServerPlayer player, RecordView record,
            OverwriteOperationDefinition definition, TwohOverwriteOrder order) {
        Code code = OverwriteAvailability.checkEnabled(definition, TwohOverwriteView.rules(), order.magnitude());
        if (code == Code.OK) {
            code = TwohLivingForms.code(ConversionService.restoreRefusal(player, record.id(), () -> true));
        }
        return new Check(code, 0);
    }

    private static boolean protectedFormResult(@Nullable ResultRef result) {
        if (result == null) {
            return false;
        }
        var item = switch (result.kind()) {
            case ITEM -> BuiltInRegistries.ITEM.byId(result.registryIndex());
            case BLOCK -> {
                var block = BuiltInRegistries.BLOCK.byId(result.registryIndex());
                yield block == null ? null : block.asItem();
            }
            case ENTITY -> null;
        };
        return item != null && StandProof.protects(item.getDefaultInstance());
    }

    private static boolean protectedHeldItem(ServerPlayer player, TargetKind target) {
        ItemStack stack = switch (target) {
            case HELD_MAIN -> player.getMainHandItem();
            case HELD_OFF -> player.getOffhandItem();
            default -> ItemStack.EMPTY;
        };
        return StandProof.protects(stack);
    }

    static Check check(ServerPlayer player, Bound binding, TwohOverwriteOrder order) {
        var stand = standFor(player);
        var definition = order.definition();
        if (stand == null || TwohConfig.value(TwohConfig.OVERWRITE_BLOCKED_DIMENSIONS)
                        .contains(player.level().dimension().location().toString())) {
            return new Check(Code.DISABLED, 0);
        }
        if (order.worldRule() != null) {
            if (binding.kind() != TargetKind.WORLD) return new Check(Code.WRONG_TARGET, 0);
            var preview = order.worldRule().preview(player);
            return new Check(preview.status(), preview.openingSouls(), preview.ritualTicks());
        }
        if (definition == null) return new Check(Code.DISABLED, 0);
        var action = worldEffectAction(definition.handler());
        if (binding.worldEffect() != null || action != null) {
            if (binding.worldEffect() == null || action == null || order.mode() != TargetMode.WORLD || !order.id().equals(action.id())
                    || order.record() != null || order.result() != null || order.positionInput() != null) {
                return new Check(Code.WRONG_TARGET, 0);
            }
            Code allowed = OverwriteAvailability.checkEnabled(definition, TwohOverwriteView.rules(), order.magnitude());
            if (allowed != Code.OK) return new Check(allowed, 0);
            var quote = WorldEffectOverwrites.quote(player, binding.worldEffect(), action, order.magnitude());
            return new Check(quote.code(), quote.cost());
        }
        if (binding.kind() == TargetKind.STAND || standOperation(definition.handler()) != null) {
            return standPlan(player, binding, definition, order).check();
        }
        if (binding.worldRestore() != null) {
            var selected = binding.worldRestore();
            var position = TwohOverwritePage.worldTarget(player, selected.target());
            var quote = TwohWorldRules.quoteRestore(player, selected.zone(), position);
            return new Check(quote.status(), quote.openingSouls());
        }
        if (definition.handler() == Handler.TIME_FLOW) {
            if (binding.kind() != TargetKind.WORLD || order.timeFlow() == null) return new Check(Code.WRONG_TARGET, 0);
            var quote = TwohTimeFlow.quote(player, order.timeFlow());
            return new Check(quote.code(), quote.souls());
        }
        if (binding.kind() == TargetKind.MARK && OverwriteMarks.isTrace(player, binding.identity())
                && !OverwriteAvailability.tracePull(definition)) {
            return new Check(Code.WRONG_TARGET, 0);
        }
        if (definition.handler() == Handler.INFUSION && binding.kind() != TargetKind.MARK && !binding.inContact()) {
            return new Check(Code.WRONG_TARGET, 0);
        }
        var direct = directPlan(player, stand, binding, definition, order);
        if (direct != null) {
            return direct.check();
        }
        if (protectedHeldItem(player, binding.kind())) {
            return new Check(Code.SPECIAL, 0);
        }
        if (definition.handler() == Handler.FIST_ERASE) {
            if (binding.kind() != TargetKind.SELF || TwohFistErasure.processId(player) >= 0) {
                return new Check(Code.WRONG_TARGET, 0);
            }
            Code status = OverwriteAvailability.check(definition,
                    TwohOverwriteView.facts(player, TargetKind.SELF, player).availability(), TwohOverwriteView.rules(),
                    order.magnitude(), order.option(), order.shape());
            return new Check(status, status == Code.OK ? TwohFistErasure.openingCost(player) : 0);
        }
        if (binding.object() != null) {
            var target = objectTarget(player, stand, binding);
            if (target.code() != Code.OK) {
                return new Check(target.code(), 0);
            }
            var status = OverwriteAvailability.check(definition, TwohOverwriteView.objectFacts(target).availability(),
                    TwohOverwriteView.rules(), order.magnitude(), order.option(), order.shape());
            if (status != Code.OK) {
                return new Check(status, 0);
            }
            if (definition.handler() == Handler.FORM) {
                if (order.result() != null && order.result().kind() == FormKind.BLOCK) {
                    return prepareBlockForm(player, binding, order, target).check();
                }
                var form = prepareItemForm(player, target, order, binding.kind());
                if (form.plan() == null) return new Check(form.code(), 0);
                if (binding.kind() != TargetKind.CROSSHAIR_FRONT) {
                    FormTarget source = target.entity() != null ? FormTarget.ITEM : FormTarget.BLOCK;
                    var params = TwohCorpseLimits.formParams(source, FormTarget.ITEM, false, order.magnitude(), 1);
                    var decision = TwohCorpseLimits.check(player, definition, params);
                    if (decision.status() == TwohCorpseLimits.Status.DENY) {
                        return new Check(corpseRefusal(decision), 0);
                    }
                }
                return new Check(Code.OK, itemFormPrice(player, form.plan()));
            }
            return definition.handler() == Handler.ERASE && (order.shape().isEmpty() || order.shape().equals("single"))
                    ? ObjectErasure.quote(player, target) : new Check(Code.WRONG_TARGET, 0);
        }
        if (binding.kind() == TargetKind.DEAD) {
            var conversion = conversionVessel(player, binding);
            if (conversion != null) {
                return definition.handler() == Handler.RESTORE_TRUTH
                        ? checkConversionRestore(player, conversion, definition, order) : new Check(Code.WRONG_TARGET, 0);
            }
            var erased = displaced(player, binding);
            if (erased != null) {
                if (definition.handler() != Handler.RESTORE_TRUTH) return new Check(Code.WRONG_TARGET, 0);
                var allowed = OverwriteAvailability.checkEnabled(definition, TwohOverwriteView.rules(), order.magnitude());
                if (allowed != Code.OK) return new Check(allowed, 0);
                boolean restorable = DisplacedPlayers.canRestore(player, erased.id());
                return new Check(restorable ? Code.OK : Code.NO_PERMISSION, 0);
            }
            var death = dead(player, binding);
            if (death == null) {
                return new Check(Code.TARGET_LOST, 0);
            }
            if (definition.handler() != Handler.REVIVE) return new Check(Code.WRONG_TARGET, 0);
            var fact = TwohOverwriteView.deadFacts(player, death);
            Code status = OverwriteAvailability.check(definition, fact, TwohOverwriteView.rules(), order.magnitude(),
                    order.option(), order.shape());
            return new Check(status, status == Code.OK ? TwohOverwriteView.revivePrice(player, death) : 0);
        }

        var target = living(player, binding);
        if (target == null) {
            return new Check(Code.TARGET_LOST, 0);
        }
        if (binding.areaOrigin()) {
            double area = TwohCorpseLimits.limitsFor(player, definition).number("radius", 0);
            if (area <= 0 || target.distanceToSqr(player) > area * area) return new Check(Code.NO_PERMISSION, 0);
        }
        if (binding.kind() == TargetKind.MARK && !OverwriteMarks.hasMark(player, target)) {
            return new Check(Code.TARGET_LOST, 0);
        }
        if (definition.handler() == Handler.NEGATE_TARGET) {
            if (!OverwriteMarks.canContact(player, target)
                    || (binding.kind() != TargetKind.MARK
                        && (binding.kind() != TargetKind.CROSSHAIR || !binding.inContact()))) {
                return new Check(Code.WRONG_TARGET, 0);
            }
            if (!LivingOverwriteHandlers.inNegateTargetRange(player, target)) {
                return new Check(Code.OUT_OF_REACH, 0);
            }
        } else {
            double maxDistance = TwohConfig.value(TwohConfig.MARK_OVERWRITE_MAX_DISTANCE);
            if (target != player && maxDistance > 0 && target.distanceToSqr(player) > maxDistance * maxDistance) {
                return new Check(Code.OUT_OF_REACH, 0);
            }
        }
        if (binding.inContact() && !inReach(player, stand, target) && !OverwriteMarks.hasMark(player, target)) {
            return new Check(Code.TARGET_LOST, 0);
        }
        if (definition.handler() == Handler.ERASE && DisplacedPlayers.hasProtectedCargo(target)) {
            return new Check(Code.SPECIAL, 0);
        }
        var facts = TwohOverwriteView.facts(player, binding.kind(), target);
        if (!definition.acceptsParameters(order.magnitude(), order.option(), order.shape())) {
            return new Check(Code.WRONG_TARGET, 0);
        }
        if (definition.handler() == Handler.FORM) {
            if (TwohBlockFormArea.multiple(order.shape())) return new Check(Code.WRONG_TARGET, 0);
            Code status = OverwriteAvailability.check(definition, facts.availability(), TwohOverwriteView.rules(),
                    order.magnitude(), order.option(), order.shape(), player == target);
            if (status != Code.OK) return new Check(status, 0);
            var quote = TwohLivingForms.quote(player, target, definition, order);
            return new Check(quote.code(), quote.cost());
        }
        var eligibility = livingCorpseCheck(player, target, definition, order);
        if (eligibility.status() == TwohCorpseLimits.Status.DENY) {
            return new Check(corpseRefusal(eligibility), 0);
        }
        order = effectiveOrder(player, target, definition, order, eligibility);
        Code status = OverwriteAvailability.check(definition, facts.availability(), TwohOverwriteView.rules(),
                order.magnitude(), order.option(), order.shape(),
                LivingOverwriteHandlers.beneficial(target, definition, order.option(), order.magnitude()));
        if (status == Code.OK) {
            var conversion = livingConversion(player, target, order);
            if (conversion != null) return checkConversionRestore(player, conversion, definition, order);
        }
        if (status == Code.OK && definition.handler() == Handler.GROWTH
                && !rotp.addons.twoh.overwrite.growth.GrowthOverwrite.canApply(target, order.option())) {
            status = Code.WRONG_TARGET;
        }
        if (status == Code.OK && definition.handler() == Handler.INDIVIDUAL_TIME) {
            status = order.record() == null ? IndividualTimeOverwrite.check(player, target, order.magnitude()) : Code.WRONG_TARGET;
        }
        if (status == Code.OK && !LivingOverwriteHandlers.valid(player, target, definition, order.option(),
                order.magnitude(), order.record())) {
            status = Code.NO_PERMISSION;
        }
        if (status == Code.OK && !rotp.addons.twoh.overwrite.BodyScaleOverwrite.canFit(
                target, definition, order.option(), order.magnitude())) {
            status = Code.POSITION_UNSAFE;
        }
        if (status != Code.OK) return new Check(status, 0);
        var realm = RealmPricing.quote(player, target, definition.realmPrice(), order.permanent());
        return new Check(Code.OK, TwohOverwriteView.livingPrice(player, target, definition, order, realm.factor()), 0, realm);
    }

    private static @Nullable DirectPlan directPlan(ServerPlayer player, StandEntity stand, Bound binding,
            OverwriteOperationDefinition definition, TwohOverwriteOrder order) {
        if (binding.kind() == TargetKind.STAND || standOperation(definition.handler()) != null) {
            return standPlan(player, binding, definition, order);
        }
        if (TwohItemOverwrite.kind(definition) != null) {
            return directItemPlan(player, stand, binding, definition, order);
        }
        var handler = definition.handler();
        if (handler == Handler.CORPSE_INTERVENTION) {
            var target = living(player, binding);
            if (target == null) return new DirectPlan(Code.TARGET_LOST);
            if (target instanceof ServerPlayer && target != player) return new DirectPlan(Code.WRONG_TARGET);
            if (target != player && CorpseMiracles.repels(target)) return new DirectPlan(Code.PROTECTED);
            var facts = TwohOverwriteView.facts(player, binding.kind(), target).availability();
            var allowed = OverwriteAvailability.check(definition, facts, TwohOverwriteView.rules(),
                    order.magnitude(), order.option(), order.shape());
            if (allowed != Code.OK) return new DirectPlan(allowed);
            var option = definition.resolvedOption(order.option());
            var quote = CorpseInterventions.quote(player, target, definition.id(), option);
            return DirectPlan.fullPayment(new Check(quote.code(), quote.cost()), target,
                    () -> CorpseInterventions.apply(player, target, definition.id(), option, quote.cost()));
        }
        if (handler == Handler.FORM && binding.object() != null
                && order.result() != null && order.result().kind() == FormKind.ENTITY) {
            return blockEntityFormPlan(player, stand, binding, definition, order);
        }

        if (handler == Handler.RESTORE_TRUTH && binding.object() != null) {
            return restoreObjectPlan(player, stand, binding, definition, order);
        }
        if (handler == Handler.INDIVIDUAL_TIME && binding.object() != null) {
            return individualTimeObjectPlan(player, stand, binding, definition, order);
        }
        if (handler == Handler.POSITION) {
            return positionPlan(player, stand, binding, definition, order);
        }
        if (handler != Handler.BLOCK_PROPERTY && handler != Handler.PROJECTILE && handler != Handler.NEGATE_ATTACKS) {
            return null;
        }
        if (!definition.acceptsParameters(order.magnitude(), order.option(), order.shape())) {
            return new DirectPlan(Code.WRONG_TARGET);
        }
        var decision = TwohCorpseLimits.check(player, definition,
                new TwohCorpseLimits.Params(order.magnitude(), order.option(), 1));
        if (decision.status() == TwohCorpseLimits.Status.DENY) {
            return new DirectPlan(corpseRefusal(decision));
        }
        var object = binding.object() == null ? null : objectTarget(player, stand, binding);
        if (object != null && object.code() != Code.OK) {
            return new DirectPlan(object.code());
        }
        if (handler == Handler.BLOCK_PROPERTY) {
            if (!TwohOverwriteView.rules().allowBlockOverwrite()) {
                return new DirectPlan(Code.DISABLED);
            }
            if (object == null || object.position() == null || object.state() == null) {
                return new DirectPlan(Code.WRONG_TARGET);
            }
            var target = new BlockOverwrites.Target(player.level().dimension(), object.position(), object.state().getBlock());
            double multiplier = TwohConfig.value(TwohConfig.SOUL_COST_MULTIPLIER)
                    * TwohConfig.value(TwohConfig.COST_MULTIPLIER_BLOCK);
            var quote = BlockOverwrites.quote(player, stand, target, definition, order.shape(),
                    TwohConfig.value(TwohConfig.MAX_BLOCKS_PER_OVERWRITE), multiplier);
            return DirectPlan.fullPayment(new Check(quote.code(), quote.souls()), null,
                    quote.plan() == null ? null : () -> BlockOverwrites.apply(player, stand, quote.plan(), quote.souls()));
        }
        Entity target = switch (binding.kind()) {
            case SELF -> player;
            case CROSSHAIR -> object != null ? object.entity()
                    : binding.identity() != null ? player.serverLevel().getEntity(binding.identity()) : null;
            default -> null;
        };
        if (handler == Handler.PROJECTILE && !TwohProjectileOverwrites.areaReverse(player, definition)
                && binding.kind() != TargetKind.CROSSHAIR) {
            return new DirectPlan(Code.WRONG_TARGET);
        }
        var plan = TwohProjectileOverwrites.prepare(player, stand, target, definition, decision.params().magnitude(),
                order.option(), order.shape(), order.permanent());
        return DirectPlan.fullPayment(new Check(plan.code(), plan.cost()), target instanceof LivingEntity living ? living : null,
                () -> TwohProjectileOverwrites.apply(player, plan)).held(order.magnitude(), decision.params().magnitude());
    }

    private static @Nullable WorldEffectOverwrites.Action worldEffectAction(Handler handler) {
        return switch (handler) {
            case WORLD_EFFECT_CANCEL -> WorldEffectOverwrites.Action.CANCEL;
            case WORLD_EFFECT_ALTER -> WorldEffectOverwrites.Action.ALTER;
            default -> null;
        };
    }

    private static @Nullable StandOverwrites.Operation standOperation(Handler handler) {
        return switch (handler) {
            case SEAL_ALL -> StandOverwrites.Operation.SEAL_ALL;
            case STAND_ERASE -> StandOverwrites.Operation.STAND_ERASE;
            case STAND_AWAKENING -> StandOverwrites.Operation.STAND_AWAKENING;
            default -> null;
        };
    }

    private static DirectPlan standPlan(ServerPlayer player, Bound bound, OverwriteOperationDefinition definition,
            TwohOverwriteOrder order) {
        var key = bound.standKey();
        var operation = standOperation(definition.handler());
        boolean restore = definition.handler() == Handler.RESTORE_TRUTH;
        if (key == null || (!restore && (operation == null || order.record() != null))) {
            return new DirectPlan(Code.WRONG_TARGET);
        }
        if (!restore && !TwohConfig.allowStandOverwrite()) return new DirectPlan(Code.DISABLED);
        if (!restore && key.userId().equals(player.getUUID()) && operation != StandOverwrites.Operation.STAND_AWAKENING) {
            return new DirectPlan(Code.WRONG_TARGET);
        }
        var target = resolveStand(player, bound);
        if (restore && target == null) return restoreErasedStand(player, bound, definition, order);

        var quote = checkStandWrite(player, target, definition, order, operation);
        if (quote.code() != Code.OK) return new DirectPlan(quote.code());
        return DirectPlan.fullPayment(quote, target.user(), () -> {
            var current = resolveStand(player, bound);
            // Protection listeners can invalidate the lock between the release quote and the write.
            if (current == null || !quote.equals(checkStandWrite(player, current, definition, order, operation))) return false;
            return restore ? StandOverwrites.restore(player, order.record())
                    : StandOverwrites.apply(player, current, operation, order.magnitude(),
                            quote.cost(), quote.realmQuote().binding());
        });
    }

    static @Nullable StandOverwrites.Target resolveStand(ServerPlayer player, StandOverwriteMarks.Key key) {
        if (key.userId().equals(player.getUUID())) {
            return StandOverwrites.target(player, key.standId());
        }
        return StandOverwriteMarks.resolve(player, key);
    }

    private static @Nullable StandOverwrites.Target resolveStand(ServerPlayer player, Bound bound) {
        var key = java.util.Objects.requireNonNull(bound.standKey());
        if (!bound.inContact()) return resolveStand(player, key);
        if (!(player.serverLevel().getEntity(key.userId()) instanceof LivingEntity owner)
                || !OverwriteMarks.canContact(player, owner)) return null;
        var target = StandOverwrites.target(owner, key.standId());
        return target != null && target.power().getSummonedStandEntity() != null ? target : null;
    }

    private static @Nullable StandOverwrites.Row erasedStandRecord(ServerPlayer player, Bound bound, @Nullable UUID id) {
        if (id == null) return null;
        return StandOverwrites.authored(player).stream()
                .filter(row -> row.operation() == StandOverwrites.Operation.STAND_ERASE
                        && row.id().equals(id) && row.key().equals(bound.standKey()))
                .findFirst().orElse(null);
    }

    private static DirectPlan restoreErasedStand(ServerPlayer player, Bound bound, OverwriteOperationDefinition definition,
            TwohOverwriteOrder order) {
        var row = erasedStandRecord(player, bound, order.record());
        if (row == null) return new DirectPlan(Code.TARGET_LOST);
        Code status = StandOverwrites.canRestore(player, row.id());
        if (status != Code.OK) return new DirectPlan(status);
        if (!(player.serverLevel().getEntity(row.key().userId()) instanceof LivingEntity owner)) {
            return new DirectPlan(Code.TARGET_LOST);
        }
        status = standOwnerStatus(player, owner, definition, order);
        if (status != Code.OK) return new DirectPlan(status);
        return DirectPlan.fullPayment(new Check(Code.OK, 0), owner,
                () -> standOwnerStatus(player, owner, definition, order) == Code.OK && StandOverwrites.restore(player, row.id()));
    }

    private static Code standOwnerStatus(ServerPlayer player, LivingEntity user, OverwriteOperationDefinition definition,
            TwohOverwriteOrder order) {
        if (player != user && !OverwriteMarks.canContact(player, user)) return Code.TARGET_LOST;
        double distance = TwohConfig.value(TwohConfig.MARK_OVERWRITE_MAX_DISTANCE);
        if (distance > 0 && user.distanceToSqr(player) > distance * distance) return Code.OUT_OF_REACH;
        var owner = TwohOverwriteView.facts(player, player == user ? TargetKind.SELF : TargetKind.MARK, user).availability();
        return OverwriteAvailability.checkStand(definition, owner, TwohOverwriteView.rules(),
                order.magnitude(), order.option(), order.shape());
    }

    private static Check checkStandWrite(ServerPlayer player, @Nullable StandOverwrites.Target target,
            OverwriteOperationDefinition definition, TwohOverwriteOrder order, @Nullable StandOverwrites.Operation operation) {
        if (target == null) return new Check(Code.TARGET_LOST, 0);
        Code code = standOwnerStatus(player, target.user(), definition, order);
        if (code != Code.OK) return new Check(code, 0);
        var realm = RealmPricing.quote(player, target.user(), definition.realmPrice(), order.permanent());
        if (operation == null) {
            var row = StandOverwrites.records(target.user()).stream()
                    .filter(record -> record.key().equals(target.key()) && record.id().equals(order.record()))
                    .findFirst().orElse(null);
            if (row == null) return new Check(Code.TARGET_LOST, 0);
            code = StandOverwrites.canRestore(player, row.id());
            return new Check(code, 0, 0, realm);
        }
        code = StandOverwrites.check(player, target, operation, order.magnitude());
        long price = code == Code.OK ? StandOverwrites.price(TwohOverwriteView.cost(), definition.baseCost(),
                player, target, operation, (int) order.magnitude(), realm.factor(), TwohOverwriteView.multiplier()).souls() : 0;
        return new Check(code, price, 0, realm);
    }

    private static TwohOverwriteOrder captureItemTarget(ServerPlayer player, Bound bound, TwohOverwriteOrder order) {
        if (TwohItemOverwrite.kind(order.definition()) == null || order.itemTarget() != null) {
            return order;
        }
        var object = bound.object() == null ? null : objectTarget(player, standFor(player), bound);
        return order.withItemTarget(TwohItemWriteTarget.capture(player, bound.kind(),
                object == null ? null : object.entity()));
    }

    private static DirectPlan directItemPlan(ServerPlayer player, StandEntity stand, Bound bound,
            OverwriteOperationDefinition definition, TwohOverwriteOrder order) {
        double amount = definition.handler() == Handler.ITEM_DURABILITY ? 0 : order.magnitude();
        if (!definition.acceptsParameters(amount, order.option(), order.shape())) {
            return new DirectPlan(Code.WRONG_TARGET);
        }
        var object = bound.object() == null ? null : objectTarget(player, stand, bound);
        if (object != null && object.code() != Code.OK) {
            return new DirectPlan(object.code());
        }
        Entity entity = object == null ? null : object.entity();
        var lock = order.itemTarget();
        var prepared = TwohItemOverwrite.prepare(player, lock, entity, definition, order.magnitude(),
                order.option(), order.grant());
        var check = new Check(prepared.code(), prepared.cost());
        if (prepared.plan() == null || lock == null) {
            return new DirectPlan(check, null, null);
        }
        return DirectPlan.fullPayment(check, object == null ? player : null, () -> {
            var liveStand = standFor(player);
            if (liveStand == null || liveStand != stand) {
                return false;
            }
            var current = bound.object() == null ? null : objectTarget(player, liveStand, bound);
            if (current != null && (current.code() != Code.OK || current.entity() != entity)) {
                return false;
            }
            var quote = TwohItemOverwrite.prepare(player, lock, entity, definition, order.magnitude(),
                    order.option(), order.grant());
            if (quote.code() != Code.OK || quote.cost() != check.cost() || quote.plan() == null) {
                return false;
            }
            var replacement = quote.plan().replacement();
            if (replacement == null || !lock.replace(player, entity, replacement)) {
                return false;
            }
            var identity = entity == null ? player.getUUID() : entity.getUUID();
            TwohRewindJournal.recordEntity(player.serverLevel(), identity, TwohConfig.value(TwohConfig.REWIND_JOURNAL_MAX_ENTRIES));
            return true;
        });
    }

    private static DirectPlan individualTimeObjectPlan(ServerPlayer player, StandEntity stand, Bound binding,
            OverwriteOperationDefinition definition, TwohOverwriteOrder order) {
        if (binding.kind() != TargetKind.CROSSHAIR || order.record() != null) return new DirectPlan(Code.WRONG_TARGET);
        var object = objectTarget(player, stand, binding);
        var check = checkIndividualTimeObject(player, object, definition, order);
        if (check.code() != Code.OK) return new DirectPlan(check.code());
        Entity target = object.entity();
        return DirectPlan.fullPayment(check, target instanceof LivingEntity living ? living : null, () -> {
            if (standFor(player) != stand) return false;
            var current = objectTarget(player, stand, binding);
            if (current.entity() != target || !check.equals(checkIndividualTimeObject(player, current, definition, order))) {
                return false;
            }
            if (!IndividualTimeOverwrite.write(player, target, order.magnitude(), check.cost(),
                    check.realmQuote().binding().orElse(null))) return false;
            recordObjectTimeChange(player, target);
            return true;
        });
    }

    private static Check checkIndividualTimeObject(ServerPlayer player, OverwriteTargetLock.Resolution object,
            OverwriteOperationDefinition definition, TwohOverwriteOrder order) {
        if (object.code() != Code.OK) return new Check(object.code(), 0);
        Entity target = object.entity();
        if (target == null) return new Check(Code.WRONG_TARGET, 0);
        double rate = order.magnitude();
        Code status = OverwriteAvailability.check(definition, TwohOverwriteView.objectFacts(object).availability(),
                TwohOverwriteView.rules(), rate, order.option(), order.shape(), rate > 1);
        if (status == Code.OK) status = IndividualTimeOverwrite.check(player, target, rate);
        if (status != Code.OK) return new Check(status, 0);
        var realm = RealmPricing.quote(player, target, definition.realmPrice(), order.permanent());
        long price = IndividualTimePolicy.price(TwohOverwriteView.cost(), definition.optionBaseCost(order.option()),
                rate, 1, realm.factor(), TwohOverwriteView.multiplier());
        return new Check(Code.OK, price, 0, realm);
    }

    static Check checkIndividualTimeObjectRestore(ServerPlayer player, Entity target,
            OverwriteOperationDefinition definition, UUID recordId, boolean permanent) {
        Code enabled = OverwriteAvailability.checkEnabled(definition, TwohOverwriteView.rules(), 0);
        if (enabled != Code.OK) return new Check(enabled, 0);
        var record = IndividualTimeOverwrite.state(target);
        if (record == null || !record.id().equals(recordId) || !record.author().equals(player.getUUID())
                || !OverwriteStates.active(target, record)) return new Check(Code.NO_PERMISSION, 0);
        var realm = RealmPricing.quote(player, target, definition.realmPrice(), permanent);
        return new Check(Code.OK, 0, 0, realm);
    }

    private static void recordObjectTimeChange(ServerPlayer player, Entity target) {
        TwohRewindJournal.recordEntity(player.serverLevel(), target.getUUID(),
                TwohConfig.value(TwohConfig.REWIND_JOURNAL_MAX_ENTRIES));
    }

    private static DirectPlan restoreObjectPlan(ServerPlayer player, StandEntity stand, Bound binding,
            OverwriteOperationDefinition definition, TwohOverwriteOrder order) {
        var object = objectTarget(player, stand, binding);
        if (object.code() != Code.OK) {
            return new DirectPlan(object.code());
        }
        Code enabled = OverwriteAvailability.checkEnabled(definition, TwohOverwriteView.rules(), order.magnitude());
        if (enabled != Code.OK || order.record() == null) {
            return new DirectPlan(enabled == Code.OK ? Code.NO_PERMISSION : enabled);
        }
        if (object.position() == null) {
            Entity target = object.entity();
            var individual = target == null ? null : IndividualTimeOverwrite.state(target);
            if (individual != null && individual.id().equals(order.record())) {
                var check = checkIndividualTimeObjectRestore(player, target, definition, order.record(), order.permanent());
                if (check.code() != Code.OK) return new DirectPlan(check.code());
                return DirectPlan.fullPayment(check, target instanceof LivingEntity living ? living : null, () -> {
                    if (standFor(player) != stand) return false;
                    var current = objectTarget(player, stand, binding);
                    if (current.code() != Code.OK || current.entity() != target || !check.equals(
                            checkIndividualTimeObjectRestore(player, target, definition, order.record(), order.permanent()))) {
                        return false;
                    }
                    if (!OverwriteStates.restore(target, order.record())) return false;
                    recordObjectTimeChange(player, target);
                    return true;
                });
            }
            var plan = TwohProjectileOverwrites.prepareRestore(player, stand, target, definition, order.record(),
                    order.permanent());
            return DirectPlan.fullPayment(new Check(plan.code(), plan.cost()), null, () -> TwohProjectileOverwrites.apply(player, plan));
        }
        if (object.state() == null || !TwohOverwriteView.rules().allowBlockOverwrite()) {
            return new DirectPlan(Code.DISABLED);
        }
        var target = new BlockOverwrites.Target(player.level().dimension(), object.position(), object.state().getBlock());
        Code contact = BlockOverwrites.contact(player, stand, target);
        if (contact != Code.OK) {
            return new DirectPlan(contact);
        }
        var row = BlockOverwrites.restorable(player, target.pos()).stream()
                .filter(record -> record.id().equals(order.record())).findFirst().orElse(null);
        if (row == null) {
            return new DirectPlan(Code.NO_PERMISSION);
        }
        return DirectPlan.fullPayment(new Check(Code.OK, 0), null,
                () -> BlockOverwrites.restore(player, target.pos(), row.id()));
    }

    private static DirectPlan positionPlan(ServerPlayer player, StandEntity stand, Bound binding,
            OverwriteOperationDefinition definition, TwohOverwriteOrder order) {
        var locked = binding.object() == null ? null : objectTarget(player, stand, binding);
        if (locked != null && locked.code() != Code.OK) {
            return new DirectPlan(locked.code());
        }
        boolean pull = OverwriteAvailability.tracePull(definition);
        Entity target = locked == null ? living(player, binding) : locked.entity();
        if (target == null && pull && binding.kind() == TargetKind.MARK && binding.identity() != null) {
            target = OverwriteMarks.resolveTrace(player, binding.identity());
            if (target == null && OverwriteMarks.isTrace(player, binding.identity())) {
                return new DirectPlan(Code.TARGET_LOST);
            }
        }
        if (target == null || binding.kind() == TargetKind.WORLD || binding.kind() == TargetKind.DEAD) {
            return new DirectPlan(Code.WRONG_TARGET);
        }
        if (binding.kind() == TargetKind.MARK
                && (!(target instanceof LivingEntity marked)
                    || !OverwriteMarks.hasMark(player, marked)
                        && (!pull || OverwriteMarks.resolveTrace(player, marked.getUUID()) != marked))) {
            return new DirectPlan(Code.TARGET_LOST);
        }
        if (binding.inContact() && target instanceof LivingEntity contacted
                && !inReach(player, stand, contacted) && !OverwriteMarks.hasMark(player, contacted)) {
            return new DirectPlan(Code.OUT_OF_REACH);
        }
        var targets = new ArrayList<Entity>();
        targets.add(target);
        if (order.secondMark() != null) {
            Entity other = player.serverLevel().getEntity(order.secondMark());
            if (other == null && pull) other = OverwriteMarks.resolveTrace(player, order.secondMark());
            if (!(other instanceof LivingEntity marked) || !OverwriteMarks.hasMark(player, marked)
                    && (!pull || OverwriteMarks.resolveTrace(player, order.secondMark()) != marked)) {
                return new DirectPlan(Code.TARGET_LOST);
            }
            targets.add(marked);
        }
        var decision = TwohCorpseLimits.check(player, definition,
                new TwohCorpseLimits.Params(order.magnitude(), order.option(), targets.size()));
        if (decision.status() == TwohCorpseLimits.Status.DENY) {
            return new DirectPlan(corpseRefusal(decision));
        }
        if (decision.params().targetCount() < targets.size()) {
            return new DirectPlan(Code.CORPSE_PART_REQUIRED);
        }
        var input = order.positionInput();
        if (input == null) {
            input = definition.defaultOption().equals("banish")
                    ? rotp.addons.twoh.overwrite.position.PositionInput.Crosshair.INSTANCE
                    : rotp.addons.twoh.overwrite.position.PositionInput.Default.INSTANCE;
        }
        var check = OverwritePosition.plan(player, definition, targets, input);
        var plan = check.plan();
        if (plan == null) {
            return new DirectPlan(switch (check.status()) {
                case WRONG_TARGET -> Code.WRONG_TARGET;
                case DISABLED -> Code.DISABLED;
                case CORPSE_PART_REQUIRED -> Code.CORPSE_PART_REQUIRED;
                case OUT_OF_REACH -> Code.OUT_OF_REACH;
                case LIMIT_REACHED -> Code.LIMIT_REACHED;
                case SPECIAL -> Code.SPECIAL;
                case POSITION_UNSAFE -> Code.POSITION_UNSAFE;
                case POSITION_RETURN_LOCKED -> Code.POSITION_RETURN_LOCKED;
                case POSITION_HISTORY_UNAVAILABLE -> Code.POSITION_HISTORY_UNAVAILABLE;
                case POSITION_RETURN_POINT_UNAVAILABLE -> Code.POSITION_RETURN_POINT_UNAVAILABLE;
                default -> Code.NO_PERMISSION;
            });
        }
        var formula = new OverwriteCost(OverwriteDefinitions.current().tuning());
        double multiplier = TwohConfig.value(TwohConfig.SOUL_COST_MULTIPLIER)
                * TwohConfig.value(TwohConfig.COST_MULTIPLIER_LIVING);
        long price = 0;
        var reservedByTarget = new LinkedHashMap<UUID, Long>();
        for (var item : plan.charges()) {
            double factor = item.target() instanceof LivingEntity living
                    ? TwohOverwriteView.facts(player, TargetKind.CROSSHAIR, living).kindMassFactor() : 1;
            double realm = rotp.addons.twoh.realm.RealmPricing.quote(player, item.target(), definition.realmPrice(),
                    order.permanent()).factor();
            long amount = formula.price(item.baseCost(), item.factor(), factor, 1, false, realm, multiplier).souls();
            long reserved = Math.min(Long.MAX_VALUE - price, amount);
            reservedByTarget.merge(item.target().getUUID(), reserved, Long::sum);
            price += reserved;
        }
        long charged = price;
        return new DirectPlan(new Check(Code.OK, charged), target instanceof LivingEntity living ? living : null, () -> {
            var applied = OverwritePosition.apply(plan, charged);
            for (Entity moved : applied.targets()) {
                if (moved.level() instanceof ServerLevel level) {
                    TwohRewindJournal.recordEntity(level, moved.getUUID(),
                            TwohConfig.value(TwohConfig.REWIND_JOURNAL_MAX_ENTRIES));
                }
            }
            return applied.changed() ? settledPositionPrice(reservedByTarget, applied.targets()) : -1;
        });
    }

    static long settledPositionPrice(Map<UUID, Long> reservedByTarget, List<? extends Entity> successful) {
        return successful.stream().map(Entity::getUUID).distinct().mapToLong(
                id -> reservedByTarget.getOrDefault(id, 0L)).sum();
    }

    static double objectReach() {
        return TwohConfig.value(TwohConfig.OVERWRITE_OBJECT_REACH);
    }

    private static OverwriteTargetLock.Resolution objectTarget(
            ServerPlayer player, @Nullable StandEntity stand, Bound binding) {
        return java.util.Objects.requireNonNull(binding.object())
                .revalidate(player.serverLevel(), stand, binding.kind(), objectReach());
    }

    private static TwohCorpseLimits.Decision livingCorpseCheck(ServerPlayer player, LivingEntity target,
            OverwriteOperationDefinition definition, TwohOverwriteOrder order) {
        String variant = order.option();
        if (definition.handler() == Handler.ERASE) {
            variant = target instanceof ServerPlayer ? "player"
                    : TwohOverwriteView.facts(player, TargetKind.CROSSHAIR, target).availability().boss() ? "boss" : "";
        }
        return TwohCorpseLimits.check(player, definition,
                new TwohCorpseLimits.Params(order.magnitude(), variant, 1));
    }

    private static Code corpseRefusal(TwohCorpseLimits.Decision eligibility) {
        return switch (eligibility.requirement().rejection()) {
            case CORPSE_PART_REQUIRED -> Code.CORPSE_PART_REQUIRED;
            case CORPSE_SPINE_AND_THREE_REQUIRED -> Code.CORPSE_SPINE_AND_THREE_REQUIRED;
            case CORPSE_ALL_NINE_REQUIRED -> Code.CORPSE_ALL_NINE_REQUIRED;
        };
    }

    private static TwohOverwriteOrder effectiveOrder(ServerPlayer player, LivingEntity target,
            OverwriteOperationDefinition definition, TwohOverwriteOrder order, TwohCorpseLimits.Decision eligibility) {
        double requested = switch (definition.handler()) {
            case ATTRIBUTE, ATTR_SET -> order.magnitude();
            default -> eligibility.params().magnitude();
        };
        double magnitude = LivingOverwriteHandlers.normalizedMagnitude(player, target, definition, order.option(), requested);
        return new TwohOverwriteOrder(order.id(), order.mode(), magnitude, order.shape(), order.option(),
                order.permanent(), order.record(), order.result());
    }

    private record WriteRequest(@Nullable Bound bound, TargetRef ref, TwohOverwriteOrder order) {}

    static ChargeResult write(ServerPlayer player, Bound bound, TargetRef ref, TwohOverwriteOrder order) {
        return writeOrders(player, List.of(new WriteRequest(bound, ref, order)), false).getFirst();
    }

    private static List<ChargeResult> writeOrders(ServerPlayer player, List<WriteRequest> writes, boolean quick) {
        var data = state(player);
        var results = new ArrayList<ChargeResult>();
        var quotes = new ArrayList<ChargeEntry>();
        var refusals = new ArrayList<ArmSkip>();
        for (var write : writes) {
            var entries = new ArrayList<Entry>();
            var skipped = new ArrayList<ChargeSkip>();
            if (write.bound() == null) {
                skipped.add(new ChargeSkip(new TargetDescriptor(write.ref(), -1, Component.empty(), null), Code.TARGET_LOST, null));
            } else {
                collect(player, data, write.bound(), write.ref(), write.order(), entries, skipped);
            }
            for (var skip : skipped) {
                results.add(new ChargeResult(skip.target(), refusedWrite(skip.code()), skip.number()));
                refusals.add(new ArmSkip(skip.target().target(), skip.code()));
            }
            for (var entry : entries) {
                quotes.add(new ChargeEntry(entry.order().wire(-1).operationIndex(), entry.cost(), entry.descriptor()));
                results.add(commitWrite(player, entry, quick));
            }
        }
        if (!refusals.isEmpty() && !quick) {
            syncArmed(player, refusals.stream().limit(MAX_BATCH_MARKS).toList());
        }
        long total = quotes.stream().mapToLong(ChargeEntry::cost).reduce(0L, (a, b) -> a + Math.min(Long.MAX_VALUE - a, b));
        boolean batch = writes.size() > 1 || results.size() > 1;
        TwohPayloads.send(player, new OverwriteChargeV2Payload(ChargePhase.END, batch, quotes, total,
                0, 0, results.stream().noneMatch(result -> result.code() == ResultCode.NO_SOULS), List.of(), results));
        if (data.session != null && data.session.alive(player)) {
            TwohPayloads.send(player, data.session.update(player, data));
        }
        return results;
    }

    private static ChargeResult commitWrite(ServerPlayer player, Entry entry, boolean quick) {
        var operations = new ArrayList<OverwriteFxPayload.OperationFx>();
        var viewers = new LinkedHashSet<ServerPlayer>();
        addTargetFxPlayers(player.serverLevel(), entry.descriptor(), viewers);
        var clamp = new ClampNote();
        ResultCode result = apply(player, entry, 0, operations, clamp);
        Double detail = null;
        if (result == ResultCode.SUCCESS) {
            addTargetFxPlayers(player.serverLevel(), entry.descriptor(), viewers);
            broadcast(player, List.of(entry), FxKind.SUCCESS, operations, viewers, 0, 0);
            if (quick) {
                var target = entry.descriptor().name();
                var definition = entry.order().definition();
                player.displayClientMessage(entry.bound().kind() == TargetKind.WORLD || target.getString().isEmpty()
                        ? Component.translatable("message.rotp_twoh.quick.applied", entry.cost())
                        : Component.translatable("message.rotp_twoh.quick.written",
                                definition == null ? target : Component.translatable(definition.nameKey()), target, entry.cost()), true);
            }
            if (clamp.clampedTo != null) {
                result = ResultCode.CLAMPED;
                detail = clamp.clampedTo;
            }
        } else if (result == ResultCode.NO_SOULS) {
            TwohVoice.noSouls(player);
            detail = (double) entry.cost();
            if (quick) {
                player.displayClientMessage(Component.translatable("message.rotp_twoh.quick.no_souls", entry.cost()), true);
            }
        } else if (result == ResultCode.OUT_OF_REACH && entry.bound().object() != null) {
            detail = objectTarget(player, standFor(player), entry.bound()).distance();
        }
        return new ChargeResult(entry.descriptor(), result, detail);
    }

    private static boolean written(ChargeResult result) {
        return result.code() == ResultCode.SUCCESS || result.code() == ResultCode.CLAMPED;
    }

    private static ResultCode refusedWrite(Code code) {
        return switch (code) {
            case TARGET_LOST -> ResultCode.TARGET_LOST;
            case OUT_OF_REACH -> ResultCode.OUT_OF_REACH;
            case OFFLINE -> ResultCode.OFFLINE;
            case ALREADY_EXISTS -> ResultCode.ALREADY_EXISTS;
            case IMMUNE, PROTECTED, PVP_OFF -> ResultCode.REFUSED_PROTECTED;
            default -> itemFormResult(code);
        };
    }

    @Override
    public boolean startOverHeaven(ServerPlayer player) {
        var stand = standFor(player);
        var data = state(player);
        if (stand == null || data.charge != null) {
            return false;
        }
        var entries = new ArrayList<Entry>();
        double radius = TwohCorpseLimits.overHeavenRadius(player);
        var candidates = player.serverLevel().getEntitiesOfClass(LivingEntity.class,
                stand.getBoundingBox().inflate(radius), living -> (living instanceof net.minecraft.world.entity.Mob
                        && !(living instanceof StandEntity) || living instanceof ServerPlayer)
                        && living != player && living.isAlive() && !living.isSpectator()
                        && living.distanceToSqr(stand) <= radius * radius);
        candidates.sort(java.util.Comparator.comparingDouble(stand::distanceToSqr));
        for (var candidate : candidates) {
            if (entries.size() == rotp.addons.twoh.net.OverwriteWire.MAX_MARKS) {
                break;
            }
            String name = candidate instanceof ServerPlayer ? "will_pacify" : "will_ally";
            var definition = OverwriteDefinitions.current().operation(TheWorldOverHeavenAddon.id(name));
            if (definition == null) {
                continue;
            }
            var order = new TwohOverwriteOrder(definition.id(), TargetMode.CROSSHAIR, definition.defaultMagnitude(),
                    "", definition.defaultOption(), TwohOvertimePreferences.get(player).realmPermanent(), null);
            var binding = new Bound(TargetKind.CROSSHAIR, candidate.getUUID(), false);
            Check check = check(player, binding, order);
            if (check.code() == Code.OK) {
                var descriptor = TwohOverwriteView.descriptor(player, data, binding);
                entries.add(new Entry(binding, descriptor.target(), order, descriptor, check.cost(), 0, null, check.realmQuote()));
            }
        }
        if (entries.isEmpty()) {
            return false;
        }
        var cost = new OverwriteCost(OverwriteDefinitions.current().tuning());
        int required = scaledChargeTicks(player, cost.overHeavenRequiredTicks());
        Charge charge = new Charge(List.copyOf(entries), sum(entries), required, player.level().getGameTime(), null);
        data.charge = charge;
        data.lastChargeUpdate = 0;
        syncCharge(player, charge, ChargePhase.START, List.of(), List.of());
        broadcast(player, charge, FxKind.CHARGE_START);
        TwohVoice.overHeaven(player, false);
        return true;
    }

    private static void collect(ServerPlayer player, UserState state, Bound binding, TargetRef ref, TwohOverwriteOrder order,
            List<Entry> entries, List<ChargeSkip> skipped) {
        order = captureItemTarget(player, binding, order);
        var definition = order.definition();
        if (binding.kind() == TargetKind.WORLD && definition != null
                && (definition.handler() == Handler.WILL_ENRAGE || definition.handler() == Handler.WILL_STOP)) {
            for (var target : LivingOverwriteHandlers.areaTargets(player, definition)) {
                if (entries.size() + skipped.size() >= MAX_MARKS) break;
                collect(player, state, new Bound(TargetKind.CROSSHAIR, target.getUUID(), false, true),
                        new TargetRef(TargetKind.CROSSHAIR, -1), order, entries, skipped);
            }
            if (entries.isEmpty() && skipped.isEmpty()) {
                skipped.add(new ChargeSkip(TwohOverwriteView.descriptor(player, state, binding), Code.NO_PERMISSION, null));
            }
            return;
        }
        var timeFlow = definition != null && definition.handler() == Handler.TIME_FLOW
                && binding.kind() == TargetKind.WORLD && binding.worldRestore() == null && order.timeFlow() != null
                ? TwohTimeFlow.quote(player, order.timeFlow()) : null;
        Check check = check(player, binding, order);
        var world = order.worldRule() == null ? null
                : rotp.addons.twoh.worldrules.WorldRuleViews.definition(order.worldRule().id());
        var descriptor = world == null ? TwohOverwriteView.descriptor(player, state, binding)
                : new TargetDescriptor(ref, -1, Component.translatable(world.nameKey()), player.blockPosition());
        descriptor = new TargetDescriptor(ref, descriptor.entityId(), descriptor.name(), descriptor.position());
        Code code = check.code();
        Double distance = null;
        if (binding.object() != null) {
            var target = objectTarget(player, standFor(player), binding);
            if (code == Code.OUT_OF_REACH) {
                distance = target.distance();
            } else if (code == Code.OK && definition != null && definition.handler() == Handler.FORM
                    && order.result() != null && order.result().kind() == FormKind.BLOCK) {
                var form = prepareBlockForm(player, binding, order, target);
                if (form.area() == null) {
                    code = form.plan() == null ? form.check().code() : form.plan().probe(player, target);
                } else {
                    var permitted = form.area().permitted(player);
                    if (permitted.cells().isEmpty()) {
                        code = Code.NO_PERMISSION;
                    } else {
                        check = new Check(Code.OK, permitted.price(player, permitted.cells().size()));
                    }
                }
            } else if (code == Code.OK && TwohItemOverwrite.kind(definition) == null
                    && binding.kind() != TargetKind.CROSSHAIR_FRONT && !ObjectErasure.permitted(player, target)) {
                code = Code.NO_PERMISSION;
            }
        }
        if (code != Code.OK) {
            if (code == Code.PROTECTED && definition != null && definition.handler() == Handler.CORPSE_INTERVENTION) {
                player.displayClientMessage(Component.translatable("message.rotp_twoh.corpse.repels"), true);
            }
            skipped.add(new ChargeSkip(descriptor, code, distance));
        } else {
            entries.add(new Entry(binding, descriptor.target(), order, descriptor, check.cost(), check.ritualTicks(),
                    timeFlow, check.realmQuote()));
        }
    }

    static int scaledChargeTicks(ServerPlayer player, int base) {
        return Math.max(1, (int) Math.round(base * TwohCorpsePower.of(player).overwriteChargeMultiplier()));
    }

    private static long sum(List<Entry> entries) {
        long total = 0;
        for (Entry entry : entries) {
            long quote = entry.cost();
            total = quote > Long.MAX_VALUE - total ? Long.MAX_VALUE : total + quote;
        }
        return total;
    }

    private static @Nullable Bound quickTarget(ServerPlayer player, TwohOverwriteOrder order) {
        return switch (order.mode()) {
            case SELF -> new Bound(TargetKind.SELF, null, false);
            case HELD_MAIN -> new Bound(TargetKind.HELD_MAIN, null, false);
            case HELD_OFF -> new Bound(TargetKind.HELD_OFF, null, false);
            case WORLD -> WORLD;
            case LATEST_DEAD -> ReviveRecords.get(player.server).deadFor(player.getUUID()).stream()
                    .filter(death -> ReviveService.check(player, death) == ReviveService.Check.OK)
                    .findFirst().map(death -> new Bound(TargetKind.DEAD, death.id(), false)).orElse(null);
            default -> null;
        };
    }

    @Override
    public boolean tickCharge(ServerPlayer player) {
        var charge = state(player).charge;
        if (charge == null) {
            return false;
        }
        if (standFor(player) == null || charge.entries().stream()
                .noneMatch(entry -> check(player, entry.bound(), entry.order()).code() == Code.OK)) {
            cancel(player, ResultCode.TARGET_LOST);
            return false;
        }
        return true;
    }

    private static void updateCharge(ServerPlayer player, UserState data, Charge charge) {
        int elapsed = held(player, charge);
        boolean full = elapsed >= charge.required();
        boolean reachedRequiredTicks = full && data.lastChargeUpdate < charge.required();
        if (elapsed - data.lastChargeUpdate >= SYNC_TICKS || reachedRequiredTicks) {
            data.lastChargeUpdate = elapsed;
            syncCharge(player, charge, ChargePhase.UPDATE, List.of(), List.of());
        }
    }

    @Override
    public boolean releaseCharge(ServerPlayer player, boolean fire) {
        var data = state(player);
        var charge = data.charge;
        if (charge == null) return false;
        if (!fire || held(player, charge) < charge.required()) {
            cancel(player, ResultCode.CANCELLED);
            return false;
        }
        data.charge = null;
        if (charge.world() != null) {
            return releaseWorld(player, data, charge);
        }
        var results = new ArrayList<ChargeResult>();
        var operations = new ArrayList<OverwriteFxPayload.OperationFx>();
        var viewers = new LinkedHashSet<ServerPlayer>();
        boolean insufficient = false;
        for (int i = 0; i < charge.entries().size(); i++) {
            var entry = charge.entries().get(i);
            addTargetFxPlayers(player.serverLevel(), entry.descriptor(), viewers);
            var clamp = new ClampNote();
            var result = insufficient ? ResultCode.NO_SOULS : apply(player, entry, i, operations, clamp);
            insufficient |= result == ResultCode.NO_SOULS;
            Double detail = result == ResultCode.NO_SOULS ? Double.valueOf(entry.cost()) : clamp.clampedTo;
            results.add(new ChargeResult(entry.descriptor(), result == ResultCode.SUCCESS && detail != null
                    ? ResultCode.CLAMPED : result, detail));
        }
        if (!operations.isEmpty()) {
            broadcast(player, charge.entries(), FxKind.SUCCESS, operations, viewers, 0, 0);
            TwohVoice.overHeaven(player, true);
        }
        if (insufficient) TwohVoice.noSouls(player);
        syncCharge(player, charge, ChargePhase.END, List.of(), results);
        return !operations.isEmpty();
    }

    /** The value the Saint's Corpse held a write to (ADDENDUM-53), when apply wrote less than was asked. */
    private static final class ClampNote {
        @Nullable Double clampedTo;
    }

    /** Whether a write was held to a limit: a finite value other than the one asked. */
    static boolean clampedBy(double asked, double written) {
        return Double.isFinite(asked) && Double.isFinite(written) && Math.abs(asked - written) > 1e-9;
    }

    private static ResultCode apply(ServerPlayer player, Entry entry, int targetIndex,
            List<OverwriteFxPayload.OperationFx> operations, ClampNote clamp) {
        var level = player.serverLevel();
        var target = entry.descriptor().entityId() < 0 ? null : level.getEntity(entry.descriptor().entityId());
        var block = entry.descriptor().position();
        Vec3 point = target != null ? target.position() : block != null ? Vec3.atCenterOf(block) : player.position();
        var cue = writeSound(player, entry.order(), entry.bound());
        var result = applyWrite(player, entry, targetIndex, operations, clamp);
        if (result == ResultCode.SUCCESS) TwohVoice.overwriteSound(level, point, cue);
        return result;
    }

    private static TwohVoice.WriteSound writeSound(ServerPlayer player, TwohOverwriteOrder order, Bound bound) {
        var definition = order.definition();
        if (definition == null || definition.handler() == Handler.TIME_FLOW || definition.handler() == Handler.REVIVE) {
            return TwohVoice.WriteSound.SUPPORT;
        }
        if (definition.voice() == OverwriteOperationDefinition.Voice.NEGATE
                || definition.handler() == Handler.NEGATE_ATTACKS
                || (definition.handler() == Handler.PROJECTILE && order.option().equals("stasis"))) {
            return TwohVoice.WriteSound.NEGATE;
        }
        var selected = living(player, bound);
        boolean supports = selected == null ? definition.isBeneficial(order.magnitude(), order.option())
                : LivingOverwriteHandlers.beneficial(selected, definition, order.option(), order.magnitude());
        return supports ? TwohVoice.WriteSound.SUPPORT : TwohVoice.WriteSound.OFFENSE;
    }

    private static ResultCode applyWrite(ServerPlayer player, Entry entry, int targetIndex,
                                    List<OverwriteFxPayload.OperationFx> operations, ClampNote clamp) {
        TwohOverwriteOrder order = entry.order();
        Bound bound = entry.bound();
        Check check = check(player, bound, order);
        if (check.code() != Code.OK) {
            return switch (check.code()) {
                case TARGET_LOST -> ResultCode.TARGET_LOST;
                case OUT_OF_REACH -> ResultCode.OUT_OF_REACH;
                case OFFLINE -> ResultCode.OFFLINE;
                case ALREADY_EXISTS -> ResultCode.ALREADY_EXISTS;
                case SPECIAL, NOT_OWNED, TOO_RARE, FORM_FORBIDDEN, NOT_EDIBLE,
                        CORPSE_PART_REQUIRED, CORPSE_SPINE_AND_THREE_REQUIRED, CORPSE_ALL_NINE_REQUIRED,
                        POSITION_UNSAFE, POSITION_RETURN_LOCKED, POSITION_HISTORY_UNAVAILABLE, POSITION_RETURN_POINT_UNAVAILABLE
                        -> itemFormResult(check.code());
                default -> bound.worldEffect() != null && check.code() == Code.NO_PERMISSION
                        ? ResultCode.REFUSED : ResultCode.REFUSED_PROTECTED;
            };
        }
        if (bound.worldEffect() != null) {
            var result = WorldEffectOverwrites.apply(player, bound.worldEffect(),
                    worldEffectAction(order.definition().handler()), order.magnitude(), order.id(), entry.cost());
            if (result == ResultCode.SUCCESS) {
                operations.add(new OverwriteFxPayload.OperationFx(targetIndex, order.id(),
                        OverwriteFxPayload.AttributeDelta.NONE, List.of()));
                TwohVoice.overwrite(player, order.definition().voice(), null);
            }
            return result;
        }
        if (order.worldRule() != null) {
            return castWorldRule(player, order.worldRule(), targetIndex, operations, clamp);
        }
        if (bound.worldRestore() != null) {
            var selected = bound.worldRestore();
            var cast = TwohWorldRules.restoreCast(player, selected.zone(), TwohOverwritePage.worldTarget(player, selected.target()));
            if (!cast.success()) return worldResult(cast);
            operations.add(new OverwriteFxPayload.OperationFx(targetIndex, order.id(),
                    OverwriteFxPayload.AttributeDelta.NONE, List.of()));
            TwohVoice.overwrite(player, order.definition().voice(), null);
            return ResultCode.SUCCESS;
        }
        var target = bound.object() == null ? living(player, bound) : null;
        var object = bound.object() == null ? null : objectTarget(player, standFor(player), bound);
        var record = dead(player, bound);
        var erased = displaced(player, bound);
        var definition = order.definition();
        var stand = standFor(player);
        if (entry.timeFlowQuote() != null) {
            if (definition == null || stand == null || check.cost() != entry.cost()) return ResultCode.REFUSED_PROTECTED;
            return applyDirect(player, targetIndex, operations, definition, DirectPlan.fullPayment(check, null,
                    () -> standFor(player) == stand && TwohTimeFlow.install(player, entry.order().timeFlow(), entry.timeFlowQuote())));
        }
        var direct = definition == null || stand == null ? null : directPlan(player, stand, bound, definition, order);
        if (direct != null) {
            if (realmQuoteWorsened(entry.realmQuote(), direct.check().realmQuote())) return ResultCode.TARGET_LOST;
            ResultCode code = applyDirect(player, targetIndex, operations, definition, direct);
            if (code == ResultCode.SUCCESS && !Double.isNaN(direct.clampedTo())) {
                clamp.clampedTo = direct.clampedTo();
            }
            return code;
        }
        if (definition != null && definition.handler() == Handler.FORM && object != null) {
            if (order.result() != null && order.result().kind() == FormKind.BLOCK) {
                return applyBlockForm(player, entry, targetIndex, operations, check.cost());
            }
            return applyItemForm(player, entry, targetIndex, operations, object);
        }
        var form = target != null && definition != null && definition.handler() == Handler.FORM
                ? TwohLivingForms.quote(player, target, definition, order) : null;
        var conversion = definition != null && definition.handler() == Handler.RESTORE_TRUTH
                ? target != null ? livingConversion(player, target, order) : conversionVessel(player, bound)
                : null;
        if (form != null && form.code() != Code.OK) return itemFormResult(form.code());
        if (target != null && definition != null && form == null && conversion == null) {
            var eligibility = livingCorpseCheck(player, target, definition, order);
            if (eligibility.status() == TwohCorpseLimits.Status.DENY) {
                return itemFormResult(corpseRefusal(eligibility));
            }
            order = effectiveOrder(player, target, definition, order, eligibility);
            if (clampedBy(entry.order().magnitude(), order.magnitude())) {
                clamp.clampedTo = order.magnitude();
            }
        }
        var realm = check.realmQuote();
        if (realmQuoteWorsened(entry.realmQuote(), realm)) return ResultCode.TARGET_LOST;
        if (definition == null || NeoForge.EVENT_BUS.post(
                new RealityOverwriteEvent.Pre(player, definition.id(), target, check.cost())).isCanceled()) {
            return ResultCode.REFUSED_PROTECTED;
        }
        if (realm != null && !realm.equals(RealmPricing.quote(player, target, definition.realmPrice(), order.permanent()))) {
            return ResultCode.TARGET_LOST;
        }
        if (definition.handler() == Handler.FIST_ERASE) {
            return switch (TwohFistErasure.start(player)) {
                case STARTED -> {
                    NeoForge.EVENT_BUS.post(new RealityOverwriteEvent.Post(player, definition.id(), target, check.cost()));
                    operations.add(new OverwriteFxPayload.OperationFx(targetIndex, definition.id(),
                            OverwriteFxPayload.AttributeDelta.NONE, List.of()));
                    yield ResultCode.SUCCESS;
                }
                case NO_SOULS -> ResultCode.NO_SOULS;
                default -> ResultCode.REFUSED;
            };
        }
        if (form != null || conversion != null) {
            var rechecked = check(player, bound, order);
            if (rechecked.code() != Code.OK) return itemFormResult(rechecked.code());
            if (rechecked.cost() != check.cost()) return ResultCode.REFUSED;
        }
        if (!TwohSoulEnergy.trySpend(player, check.cost())) {
            return ResultCode.NO_SOULS;
        }
        var returning = new ArrayList<Integer>();
        var direction = attributeDelta(target, order, definition);
        ConversionService.Outcome outcome = null;
        if (form != null) {
            var formOrder = order;
            outcome = ConversionService.convert(player, target, form.result(), check.cost(), form.realm(),
                    () -> TwohLivingForms.status(player, target, definition, formOrder, form.result()) == Code.OK);
        } else if (conversion != null) {
            outcome = ConversionService.restore(player, conversion.id(), () -> true);
        }
        boolean changed = outcome != null ? outcome.success()
                : object != null ? ObjectErasure.apply(player, object)
                : erased != null ? DisplacedPlayers.restore(player, erased.id())
                : record != null ? ReviveService.restore(player, record, returning) == ReviveService.Check.OK
                : target != null && LivingOverwriteHandlers.applyRealmPriced(player, target, definition, order.option(),
                        order.magnitude(), order.record(), check.cost(), realm == null ? null : realm.binding().orElse(null));
        if (!changed) {
            TwohSoulEnergy.add(player, check.cost());
            return outcome == null ? ResultCode.REFUSED : outcome.code();
        }
        if (form != null && form.createdItem() != null) {
            TwohPayloads.send(player, ItemCreation.picker(player));
        }
        int journalLimit = TwohConfig.value(TwohConfig.REWIND_JOURNAL_MAX_ENTRIES);
        if (outcome != null) {
            var written = form == null ? conversion : ConversionService.record(player.server, outcome.recordId()).orElse(null);
            var site = written == null ? null : written.site();
            var level = site == null ? null : player.server.getLevel(site.dimension());
            if (site != null && level != null && site.kind() == VesselLocations.Kind.BLOCK) {
                TwohRewindJournal.recordBlock(level, net.minecraft.core.BlockPos.containing(site.position()), journalLimit);
            }
            if (outcome.representation() != null && outcome.representation().level() instanceof ServerLevel restoredLevel) {
                TwohRewindJournal.recordEntity(restoredLevel, outcome.representation().getUUID(), journalLimit);
            }
        }
        if (object != null) {
            if (object.position() != null) {
                TwohRewindJournal.recordBlock(player.serverLevel(), object.position(), journalLimit);
            } else if (object.entity() != null) {
                TwohRewindJournal.recordEntity(player.serverLevel(), object.entity().getUUID(), journalLimit);
            }
        } else if (target != null && target.level() instanceof ServerLevel level) {
            TwohRewindJournal.recordEntity(level, target.getUUID(), journalLimit);
            if (definition.handler() == Handler.POSITION && order.option().equals("swap")) {
                TwohRewindJournal.recordEntity(player.serverLevel(), player.getUUID(), journalLimit);
            }
        } else if (record != null) {
            TwohRewindJournal.recordEntity(player.serverLevel(), record.identity(), journalLimit);
        } else if (erased != null) {
            var restored = player.server.getPlayerList().getPlayer(erased.targetId());
            if (restored != null) {
                TwohRewindJournal.recordEntity(restored.serverLevel(), restored.getUUID(), journalLimit);
            }
        }
        NeoForge.EVENT_BUS.post(new RealityOverwriteEvent.Post(player, definition.id(), target, check.cost()));
        operations.add(new OverwriteFxPayload.OperationFx(targetIndex, definition.id(), direction, returning));
        TwohVoice.overwrite(player, definition.voice(), target);
        TwohPayloads.syncOverwrites(player);
        if (target instanceof ServerPlayer other && other != player) {
            TwohPayloads.syncOverwrites(other);
        }
        if (TwohConfig.value(TwohConfig.OVERWRITE_LOG) && (record != null || target instanceof ServerPlayer)) {
            LogUtils.getLogger().info("[TWOH-OVERWRITE] {} ({}) {} target={} dimension={} magnitude={} option={} souls={}",
                    player.getScoreboardName(), player.getUUID(), definition.id(), entry.descriptor().name(),
                    player.level().dimension().location(), order.magnitude(), order.option(), check.cost());
        }
        return ResultCode.SUCCESS;
    }

    private static ResultCode castWorldRule(ServerPlayer player, TwohWorldRuleOrder order,
            int targetIndex, List<OverwriteFxPayload.OperationFx> operations, ClampNote clamp) {
        var quote = order.quote(player);
        if (quote.status() != Code.OK) return ResultCode.REFUSED_PROTECTED;
        var cast = order.cast(player);
        if (!cast.success()) return worldResult(cast);
        operations.add(new OverwriteFxPayload.OperationFx(targetIndex, order.id(),
                OverwriteFxPayload.AttributeDelta.NONE, List.of()));
        TwohVoice.worldRuleApplied(player);
        if (cast.clampedValue() != null) clamp.clampedTo = cast.clampedValue().doubleValue();
        return ResultCode.SUCCESS;
    }

    private static ResultCode worldResult(TwohWorldRules.CastResult cast) {
        if (cast.failure() == TwohWorldRules.Failure.NO_SOULS) return ResultCode.NO_SOULS;
        return cast.code() == Code.TARGET_LOST ? ResultCode.TARGET_LOST : ResultCode.REFUSED_PROTECTED;
    }

    private static boolean realmQuoteWorsened(@Nullable RealmPricing.Quote quoted, @Nullable RealmPricing.Quote current) {
        return quoted != null && current != null && (quoted.factor() < current.factor()
                || quoted.binding().isPresent() && !quoted.binding().equals(current.binding()));
    }

    private static ResultCode applyDirect(ServerPlayer player, int targetIndex,
            List<OverwriteFxPayload.OperationFx> operations, OverwriteOperationDefinition definition, DirectPlan plan) {
        if (plan.check().code() != Code.OK || plan.perform() == null) {
            return itemFormResult(plan.check().code());
        }
        long cost = plan.check().cost();
        if (NeoForge.EVENT_BUS.post(new RealityOverwriteEvent.Pre(player, definition.id(), plan.target(), cost))
                .isCanceled()) {
            return ResultCode.REFUSED_PROTECTED;
        }
        if (!TwohSoulEnergy.trySpend(player, cost)) {
            return ResultCode.NO_SOULS;
        }
        long settled = plan.perform().getAsLong();
        if (settled < 0) {
            TwohSoulEnergy.add(player, cost);
            return ResultCode.REFUSED;
        }
        if (settled < cost) {
            TwohSoulEnergy.add(player, cost - settled);
        }
        NeoForge.EVENT_BUS.post(new RealityOverwriteEvent.Post(player, definition.id(), plan.target(), settled));
        operations.add(new OverwriteFxPayload.OperationFx(targetIndex, definition.id(),
                OverwriteFxPayload.AttributeDelta.NONE, List.of()));
        TwohVoice.overwrite(player, definition.voice(), plan.target());
        TwohPayloads.syncOverwrites(player);
        return ResultCode.SUCCESS;
    }

    private static DirectPlan blockEntityFormPlan(ServerPlayer player, StandEntity stand, Bound bound,
            OverwriteOperationDefinition definition, TwohOverwriteOrder order) {
        if (TwohBlockFormArea.multiple(order.shape())) {
            return new DirectPlan(Code.WRONG_TARGET);
        }
        var source = objectTarget(player, stand, bound);
        if (source.code() != Code.OK) return new DirectPlan(source.code());
        var allowed = OverwriteAvailability.check(definition, TwohOverwriteView.objectFacts(source).availability(),
                TwohOverwriteView.rules(), order.magnitude(), order.option(), order.shape());
        if (allowed != Code.OK) return new DirectPlan(allowed);

        FormTarget sourceKind;
        if (bound.kind() == TargetKind.CROSSHAIR_FRONT) {
            sourceKind = FormTarget.EMPTY;
        } else if (source.entity() instanceof net.minecraft.world.entity.item.ItemEntity) {
            sourceKind = FormTarget.ITEM;
        } else if (source.entity() == null && source.position() != null && source.state() != null && !source.state().isAir()) {
            sourceKind = bound.object().selection().kind() == CrosshairKind.FLUID ? FormTarget.FLUID : FormTarget.BLOCK;
        } else {
            return new DirectPlan(Code.WRONG_TARGET);
        }

        var selection = order.resultRef();
        var level = player.serverLevel();
        var result = selection == null ? null : ConversionResult.fromWire(level, selection).orElse(null);
        if (result == null) return new DirectPlan(Code.FORM_FORBIDDEN);
        var type = result.entityType().orElse(null);
        if (type == null) return new DirectPlan(Code.FORM_FORBIDDEN);
        boolean livingResult = result.kind() == ConversionResult.Kind.CREATURE;
        var resultKind = livingResult ? FormTarget.ENTITY : FormTarget.OBJECT;
        var params = TwohCorpseLimits.formParams(sourceKind, resultKind, false, order.magnitude(), 1);
        var decision = TwohCorpseLimits.check(player, definition, params);
        if (decision.status() == TwohCorpseLimits.Status.DENY) return new DirectPlan(corpseRefusal(decision));
        if (decision.params().targetCount() < 1) return new DirectPlan(Code.NO_PERMISSION);
        if (sourceKind != FormTarget.BLOCK && !(sourceKind == FormTarget.FLUID && !livingResult)) {
            return new DirectPlan(Code.FORM_FORBIDDEN);
        }
        Code creatureStatus = livingResult ? TwohLivingForms.creatureStatus(player, definition, type)
                : TwohItemForms.ownMaterialsOnly(player) ? Code.NOT_OWNED : Code.OK;
        if (creatureStatus != Code.OK) return new DirectPlan(creatureStatus);

        var sourceStatus = ObjectErasure.quote(player, source).code();
        if (sourceStatus != Code.OK) return new DirectPlan(sourceStatus);
        if (livingResult && TwohCreatedCreatures.atLimit(player)) return new DirectPlan(Code.LIMIT_REACHED);
        long cost = blockEntityFormPrice(player, result, type, livingResult);
        var plan = new TwohBlockObjectForms.Plan(source, level.getBlockEntity(source.position()), type,
                livingResult, order.permanent());
        return DirectPlan.fullPayment(new Check(Code.OK, cost), null, () -> {
            var entity = plan.commit(player, () -> {
                if (player.serverLevel() != level || standFor(player) != stand
                        || TwohCorpseLimits.check(player, definition, params).status() == TwohCorpseLimits.Status.DENY
                        || (livingResult ? TwohLivingForms.creatureStatus(player, definition, type) != Code.OK
                                : TwohItemForms.ownMaterialsOnly(player))
                        || livingResult && TwohCreatedCreatures.atLimit(player)
                        || blockEntityFormPrice(player, result, type, livingResult) != cost) {
                    return new OverwriteTargetLock.Resolution(Code.TARGET_LOST, 0, null, null, null);
                }
                return objectTarget(player, stand, bound);
            });
            if (entity == null) return false;
            if (livingResult && entity instanceof LivingEntity creature) {
                TwohCreatedCreatures.record(creature, player.getUUID());
            }
            int limit = TwohConfig.value(TwohConfig.REWIND_JOURNAL_MAX_ENTRIES);
            TwohRewindJournal.recordBlock(level, source.position(), limit);
            TwohRewindJournal.recordEntity(level, entity.getUUID(), limit);
            return true;
        });
    }

    private static long blockEntityFormPrice(ServerPlayer player, ConversionResult result, EntityType<?> type,
            boolean livingResult) {
        var formula = TwohOverwriteView.cost();
        var resultKind = livingResult ? OverwriteCost.FormKind.LIFE : OverwriteCost.FormKind.OBJECT;
        double resultFactor = livingResult ? TwohLivingForms.resultFactor(player, formula, type) : 1.0;
        return formula.form(OverwriteCost.FormKind.MATTER, resultKind,
                TwohItemScarcity.entityValue(player.server, result.id()), 1, resultFactor, false, OverwriteCost.Price.FREE, 1,
                TwohConfig.value(TwohConfig.SOUL_COST_MULTIPLIER)).total().souls();
    }


    private record BlockForm(Check check, @Nullable TwohBlockForms.Plan plan, @Nullable TwohBlockFormArea.Plan area) {
        BlockForm(Check check, @Nullable TwohBlockForms.Plan plan) { this(check, plan, null); }
    }

    private static BlockForm prepareBlockForm(ServerPlayer player, Bound bound,
            TwohOverwriteOrder order, OverwriteTargetLock.Resolution source) {
        var output = order.result() == null ? null : order.result().block();
        if (output == null || order.definition() == null) {
            return new BlockForm(new Check(Code.WRONG_TARGET, 0), null);
        }
        boolean front = bound.kind() == TargetKind.CROSSHAIR_FRONT;
        var hitFace = bound.object().selection().face();
        var face = hitFace == null ? net.minecraft.core.Direction.UP : hitFace;
        boolean droppedItem = source.entity() instanceof net.minecraft.world.entity.item.ItemEntity;
        var sourceType = front ? FormTarget.EMPTY : droppedItem ? FormTarget.ITEM : FormTarget.BLOCK;
        var params = TwohCorpseLimits.formParams(sourceType, FormTarget.BLOCK, false, order.magnitude(), 1);
        var eligibility = TwohCorpseLimits.check(player, order.definition(), params);
        if (eligibility.status() == TwohCorpseLimits.Status.DENY) {
            return new BlockForm(new Check(corpseRefusal(eligibility), 0), null);
        }
        if (TwohBlockFormArea.multiple(order.shape())) {
            if (front || droppedItem) return new BlockForm(new Check(Code.WRONG_TARGET, 0), null);
            var grade = TwohCorpseLimits.limitsFor(player, order.definition());
            int side = Math.clamp((int) grade.number("max_side", 7), 1, 7);
            if (side == 1) return new BlockForm(new Check(Code.CORPSE_SPINE_AND_THREE_REQUIRED, 0), null);
            var group = TwohBlockFormArea.prepare(player, source, output, order.shape(), (side - 1) / 2, face);
            var area = group.plan();
            long price = area == null ? 0 : area.price(player, area.cells().size());
            return new BlockForm(new Check(group.code(), price), null, area);
        }
        var prepared = TwohBlockForms.prepare(player, source, output, front, face);
        var plan = prepared.plan();
        if (plan == null) return new BlockForm(new Check(prepared.code(), 0), null);
        var item = plan.item();
        long cost;
        if (item != null) {
            cost = ItemCreation.price(player, item, 1, TwohItemScarcity.value(player.server, item));
        } else {
            var formula = new OverwriteCost(OverwriteDefinitions.current().tuning());
            var sourceKind = front ? OverwriteCost.FormKind.VOID
                    : droppedItem ? OverwriteCost.FormKind.ITEM : OverwriteCost.FormKind.MATTER;
            cost = formula.form(sourceKind, OverwriteCost.FormKind.MATTER,
                    TwohItemScarcity.blockValue(player.server, output), 1, 1, false, OverwriteCost.Price.FREE,
                    1, TwohConfig.value(TwohConfig.SOUL_COST_MULTIPLIER)).total().souls();
        }
        return new BlockForm(new Check(Code.OK, cost), plan);
    }

    private static ResultCode applyBlockForm(ServerPlayer player, Entry entry, int targetIndex,
            List<OverwriteFxPayload.OperationFx> operations, long cost) {
        var bound = entry.bound();
        var order = entry.order();
        if (TwohBlockFormArea.multiple(order.shape())) {
            return applyBlockFormArea(player, bound, order, targetIndex, operations);
        }
        if (NeoForge.EVENT_BUS.post(new RealityOverwriteEvent.Pre(player, order.id(), null, cost)).isCanceled()) {
            return ResultCode.REFUSED_PROTECTED;
        }
        var prepared = prepareBlockForm(player, bound, order, objectTarget(player, standFor(player), bound));
        if (prepared.plan() == null || prepared.check().cost() != cost) {
            return prepared.plan() == null ? itemFormResult(prepared.check().code()) : ResultCode.REFUSED;
        }
        if (!TwohSoulEnergy.trySpend(player, cost)) {
            return ResultCode.NO_SOULS;
        }
        var plan = prepared.plan();
        Code result = plan.commit(player, objectTarget(player, standFor(player), bound));
        if (result != Code.OK) {
            TwohSoulEnergy.add(player, cost);
            return itemFormResult(result);
        }
        TwohRewindJournal.recordBlock(player.serverLevel(), plan.position(),
                TwohConfig.value(TwohConfig.REWIND_JOURNAL_MAX_ENTRIES));
        NeoForge.EVENT_BUS.post(new RealityOverwriteEvent.Post(player, order.id(), null, cost));
        operations.add(new OverwriteFxPayload.OperationFx(targetIndex, order.id(),
                OverwriteFxPayload.AttributeDelta.NONE, List.of()));
        TwohVoice.overwrite(player, order.definition().voice(), null);
        TwohPayloads.send(player, ItemCreation.picker(player));
        return ResultCode.SUCCESS;
    }

    private static ResultCode applyBlockFormArea(ServerPlayer player, Bound bound, TwohOverwriteOrder order,
            int targetIndex, List<OverwriteFxPayload.OperationFx> operations) {
        var current = prepareBlockForm(player, bound, order, objectTarget(player, standFor(player), bound));
        if (current.area() == null) return itemFormResult(current.check().code());
        var plan = current.area().permitted(player);
        if (plan.cells().isEmpty()) return ResultCode.REFUSED_PROTECTED;
        long debit = plan.price(player, plan.cells().size());
        if (NeoForge.EVENT_BUS.post(new RealityOverwriteEvent.Pre(player, order.id(), null, debit)).isCanceled()) {
            return ResultCode.REFUSED_PROTECTED;
        }
        current = prepareBlockForm(player, bound, order, objectTarget(player, standFor(player), bound));
        if (current.area() == null) return itemFormResult(current.check().code());
        plan = current.area().permitted(player);
        if (plan.cells().isEmpty()) return ResultCode.REFUSED_PROTECTED;
        long cost = plan.price(player, plan.cells().size());
        if (cost > debit) return ResultCode.CANCELLED;
        if (!TwohSoulEnergy.trySpend(player, cost)) return ResultCode.NO_SOULS;
        int changed = plan.commit(player);
        long actual = Math.min(cost, plan.price(player, changed));
        if (actual < cost) TwohSoulEnergy.add(player, cost - actual);
        if (changed == 0) return ResultCode.REFUSED_PROTECTED;
        NeoForge.EVENT_BUS.post(new RealityOverwriteEvent.Post(player, order.id(), null, actual));
        operations.add(new OverwriteFxPayload.OperationFx(targetIndex, order.id(),
                OverwriteFxPayload.AttributeDelta.NONE, List.of()));
        TwohVoice.overwrite(player, order.definition().voice(), null);
        TwohPayloads.send(player, ItemCreation.picker(player));
        return ResultCode.SUCCESS;
    }

    private static TwohItemForms.Preparation prepareItemForm(ServerPlayer player,
            OverwriteTargetLock.Resolution source, TwohOverwriteOrder order, TargetKind sourceKind) {
        var requested = order.result();
        var item = requested == null ? null : requested.item();
        if (TwohBlockFormArea.multiple(order.shape())) {
            return new TwohItemForms.Preparation(Code.WRONG_TARGET, null, null);
        }
        if (item != null && sourceKind == TargetKind.CROSSHAIR_FRONT) {
            var creation = TwohItemForms.prepareCreation(player, source, item, requested.count());
            return creation.itemRefusal() == null ? creation
                    : new TwohItemForms.Preparation(itemFormRefusal(creation.itemRefusal()), creation.itemRefusal(), null);
        }
        if (item == null || source.state() != null && requested.count() != 1) {
            return new TwohItemForms.Preparation(Code.WRONG_TARGET, null, null);
        }
        var invalid = ItemCreation.releaseRefusal(player, item, requested.count());
        if (invalid != null) {
            return new TwohItemForms.Preparation(itemFormRefusal(invalid), invalid, null);
        }
        var form = TwohItemForms.prepare(player, source, item);
        return form.itemRefusal() == null ? form
                : new TwohItemForms.Preparation(itemFormRefusal(form.itemRefusal()), form.itemRefusal(), null);
    }

    private static long itemFormPrice(ServerPlayer player, TwohItemForms.Plan plan) {
        return ItemCreation.price(player, plan.item(), plan.count(), TwohItemScarcity.value(player.server, plan.item()));
    }

    private static Code itemFormRefusal(ItemCreation.Refusal refusal) {
        return switch (refusal) {
            case NOT_OWNED -> Code.NOT_OWNED;
            case TOO_RARE -> Code.TOO_RARE;
            case SPECIAL -> Code.SPECIAL;
            case FORM_FORBIDDEN -> Code.FORM_FORBIDDEN;
            case INVALID_COUNT -> Code.WRONG_TARGET;
        };
    }

    private static ResultCode itemFormResult(Code code) {
        return switch (code) {
            case TARGET_LOST -> ResultCode.TARGET_LOST;
            case OUT_OF_REACH -> ResultCode.OUT_OF_REACH;
            case SPECIAL -> ResultCode.SPECIAL;
            case NOT_OWNED -> ResultCode.NOT_OWNED;
            case TOO_RARE -> ResultCode.TOO_RARE;
            case FORM_FORBIDDEN -> ResultCode.FORM_FORBIDDEN;
            case NOT_EDIBLE -> ResultCode.NOT_EDIBLE;
            case CORPSE_PART_REQUIRED -> ResultCode.CORPSE_PART_REQUIRED;
            case CORPSE_SPINE_AND_THREE_REQUIRED -> ResultCode.CORPSE_SPINE_AND_THREE_REQUIRED;
            case CORPSE_ALL_NINE_REQUIRED -> ResultCode.CORPSE_ALL_NINE_REQUIRED;
            case POSITION_UNSAFE -> ResultCode.POSITION_UNSAFE;
            case POSITION_RETURN_LOCKED -> ResultCode.POSITION_RETURN_LOCKED;
            case POSITION_HISTORY_UNAVAILABLE -> ResultCode.POSITION_HISTORY_UNAVAILABLE;
            case POSITION_RETURN_POINT_UNAVAILABLE -> ResultCode.POSITION_RETURN_POINT_UNAVAILABLE;
            default -> ResultCode.REFUSED_PROTECTED;
        };
    }

    private static ResultCode applyItemForm(ServerPlayer player, Entry entry, int targetIndex,
            List<OverwriteFxPayload.OperationFx> operations, OverwriteTargetLock.Resolution source) {
        var form = prepareItemForm(player, source, entry.order(), entry.bound().kind());
        var plan = form.plan();
        if (plan == null) {
            return itemFormResult(form.code());
        }
        long cost = itemFormPrice(player, plan);
        var definition = entry.order().definition();
        if (definition == null || NeoForge.EVENT_BUS.post(
                new RealityOverwriteEvent.Pre(player, definition.id(), null, cost)).isCanceled()) {
            return ResultCode.REFUSED_PROTECTED;
        }
        if (itemFormPrice(player, plan) != cost) return ResultCode.REFUSED;
        if (!TwohSoulEnergy.trySpend(player, cost)) {
            return ResultCode.NO_SOULS;
        }
        var outcome = plan.commit(player, objectTarget(player, standFor(player), entry.bound()));
        if (outcome.code() != Code.OK || outcome.output() == null) {
            TwohSoulEnergy.add(player, cost);
            return itemFormResult(outcome.itemRefusal() == null ? outcome.code() : itemFormRefusal(outcome.itemRefusal()));
        }
        int limit = TwohConfig.value(TwohConfig.REWIND_JOURNAL_MAX_ENTRIES);
        if (source.position() != null && !plan.createsItem()) {
            TwohRewindJournal.recordBlock(player.serverLevel(), source.position(), limit);
        } else if (source.entity() != null) {
            TwohRewindJournal.recordEntity(player.serverLevel(), source.entity().getUUID(), limit);
        }
        TwohRewindJournal.recordEntity(player.serverLevel(), outcome.output().getUUID(), limit);
        NeoForge.EVENT_BUS.post(new RealityOverwriteEvent.Post(player, definition.id(), null, cost));
        operations.add(new OverwriteFxPayload.OperationFx(targetIndex, definition.id(),
                OverwriteFxPayload.AttributeDelta.NONE, List.of()));
        TwohVoice.overwrite(player, definition.voice(), null);
        TwohPayloads.send(player, ItemCreation.picker(player));
        return ResultCode.SUCCESS;
    }

    private static OverwriteFxPayload.AttributeDelta attributeDelta(@Nullable LivingEntity target,
            TwohOverwriteOrder order, OverwriteOperationDefinition definition) {
        double change;
        if (definition.handler() == Handler.ATTRIBUTE) {
            change = order.magnitude();
        }
        else if (definition.handler() == Handler.ATTR_SET && target != null) {
            var id = net.minecraft.resources.ResourceLocation.tryParse(order.option());
            if (id == null) return OverwriteFxPayload.AttributeDelta.NONE;
            var attribute = net.minecraft.core.registries.BuiltInRegistries.ATTRIBUTE.getHolder(id).orElse(null);
            if (attribute == null || target.getAttribute(attribute) == null) return OverwriteFxPayload.AttributeDelta.NONE;
            change = attribute.value().sanitizeValue(order.magnitude()) - target.getAttributeValue(attribute);
        }
        else {
            return OverwriteFxPayload.AttributeDelta.NONE;
        }
        return change > 0 ? OverwriteFxPayload.AttributeDelta.INCREASE
                : change < 0 ? OverwriteFxPayload.AttributeDelta.DECREASE : OverwriteFxPayload.AttributeDelta.NONE;
    }

    private static void cancel(ServerPlayer player, ResultCode code) {
        var data = USERS.get(player);
        if (data == null || data.charge == null) return;
        var charge = data.charge;
        data.charge = null;
        if (charge.world() != null && charge.world().worldRule() != null) TwohVoice.stopWorldRitual(player);
        var rows = charge.entries().stream().map(entry -> new ChargeResult(entry.descriptor(), code, null)).toList();
        syncCharge(player, charge, ChargePhase.END, List.of(), rows);
        broadcast(player, charge, FxKind.CHARGE_END);
    }

    private static int held(ServerPlayer player, Charge charge) {
        return (int) Math.min(Integer.MAX_VALUE, Math.max(0, player.level().getGameTime() - charge.startedAt()));
    }

    private static void syncCharge(ServerPlayer player, Charge charge, ChargePhase phase, List<ChargeSkip> skipped,
            List<ChargeResult> results) {
        var entries = charge.entries().stream().map(entry -> new ChargeEntry(entry.order().wire(-1).operationIndex(),
                entry.cost(), entry.descriptor())).toList();
        TwohPayloads.send(player, new OverwriteChargeV2Payload(phase, charge.world() == null, entries, charge.total(),
                charge.required(), held(player, charge), TwohSoulEnergy.get(player) >= charge.total(), skipped, results));
    }

    private static void broadcast(ServerPlayer player, Charge charge, FxKind kind) {
        var viewers = new LinkedHashSet<ServerPlayer>();
        for (Entry entry : charge.entries()) {
            addTargetFxPlayers(player.serverLevel(), entry.descriptor(), viewers);
        }
        broadcast(player, charge.entries(), kind, List.of(), viewers,
                kind == FxKind.CHARGE_START ? charge.required() : 0,
                kind == FxKind.CHARGE_START ? charge.startedAt() : 0);
    }

    private static void addTargetFxPlayers(ServerLevel level, TargetDescriptor descriptor, Set<ServerPlayer> viewers) {
        Entity target = descriptor.entityId() >= 0 ? level.getEntity(descriptor.entityId()) : null;
        if (target != null) {
            TwohPayloads.addTrackingPlayers(level, target, viewers);
            TwohPayloads.addNearbyFxPlayers(level, target.position(), viewers);
        }
        if (descriptor.position() != null) {
            TwohPayloads.addNearbyFxPlayers(level, Vec3.atCenterOf(descriptor.position()), viewers);
        }
    }

    private static void broadcast(ServerPlayer player, List<Entry> entries, FxKind kind,
            List<OverwriteFxPayload.OperationFx> operations, Set<ServerPlayer> viewers, int ticks, long startedAt) {
        var targets = entries.stream().map(Entry::descriptor).toList();
        var definition = entries.getFirst().order().definition();
        var level = player.serverLevel();
        TwohPayloads.addTrackingPlayers(level, player, viewers);
        TwohPayloads.addNearbyFxPlayers(level, player.position(), viewers);
        var payload = new OverwriteFxPayload(kind, definition == null ? "life" : definition.group(),
                player.getId(), targets, 1.0, null, false, Vec3.ZERO, operations,
                ticks, startedAt);
        viewers.forEach(viewer -> TwohPayloads.send(viewer, payload));
    }

    static void syncStandRows(ServerPlayer player) {
        var state = USERS.get(player);
        if (state == null) return;
        if (state.session != null && state.session.alive(player)) {
            TwohPayloads.send(player, state.session.update(player, state));
        }
    }

    private static void syncArmed(ServerPlayer player) {
        syncArmed(player, List.of());
    }

    private static void syncArmed(ServerPlayer player, List<ArmSkip> skipped) {
        var data = state(player);
        var armed = selectedOrder(player);
        var world = armed == null ? null : armed.worldRule();
        var selected = data.pinnedWorld;
        var quote = armed == null || armed.mode() != TargetMode.WORLD ? null : check(player, WORLD, armed);
        var preview = selected == null ? List.<Assignment>of() : List.of(new Assignment(
                TwohOverwriteView.descriptor(player, data, WORLD), selected.wire(-1),
                quote == null ? 0 : quote.cost(), world == null ? null : world.wire()));
        TwohPayloads.send(player, new OverwriteArmedPayload(armed == null ? null : armed.wire(-1),
                selected == null ? TwohOverwriteOrder.selectedSlot(player) : -1, preview,
                quote == null ? 0 : quote.cost(), skipped));
    }


    static void setMarksEnabled(ServerPlayer player, boolean enabled) {
        if (TwohOvertimePreferences.get(player).marksEnabled() != enabled) {
            TwohOvertimePreferences.setMarksEnabled(player, enabled);
            TwohPayloads.send(player, new TouchMarksV2Payload(List.of(), List.of(), false,
                    TwohOvertimePreferences.get(player).marksEnabled()));
        }
    }

    private static void syncMarks(ServerPlayer player, OverwriteMarks.MarksChange change) {
        var data = state(player);
        var removed = new ArrayList<Integer>();
        var updates = new ArrayList<TouchMarksV2Payload.Mark>();
        for (UUID identity : change.removed()) {
            var old = data.sentMarks.remove(identity);
            if (old != null) {
                removed.add(old.entityId());
            }
        }
        for (var mark : change.added()) {
            var target = OverwriteMarks.resolve(player, mark);
            if (target != null) {
                updateMark(data, mark.targetId(), target.getId(), updates, removed);
            } else if (OverwriteMarks.isTrace(player, mark.targetId())) {
                var previous = data.sentMarks.remove(mark.targetId());
                if (previous != null) removed.add(previous.entityId());
            }
        }
        sendMarkChange(player, updates, removed);
    }

    private static void syncMarks(ServerPlayer player) {
        var data = state(player);
        var updates = new ArrayList<TouchMarksV2Payload.Mark>();
        var removed = new ArrayList<Integer>();
        for (var mark : OverwriteMarks.marks(player)) {
            var target = OverwriteMarks.resolve(player, mark);
            if (target != null) {
                updateMark(data, mark.targetId(), target.getId(), updates, removed);
            }
        }
        sendMarkChange(player, updates, removed);
    }

    private static void updateMark(UserState data, UUID target, int entityId,
            List<TouchMarksV2Payload.Mark> updates, List<Integer> removals) {
        var payload = new TouchMarksV2Payload.Mark(entityId, false, false);
        var old = data.sentMarks.put(target, payload);
        if (!payload.equals(old)) {
            updates.add(payload);
            if (old != null && old.entityId() != entityId) {
                removals.add(old.entityId());
            }
        }
    }

    private static void sendMarkChange(ServerPlayer player, List<TouchMarksV2Payload.Mark> updates,
            List<Integer> removals) {
        if (!updates.isEmpty() || !removals.isEmpty()) {
            TwohPayloads.send(player, new TouchMarksV2Payload(updates, removals, false,
                    TwohOvertimePreferences.get(player).marksEnabled()));
        }
    }

    private static void resetMarks(ServerPlayer player) {
        var data = USERS.get(player);
        if (data != null) {
            data.sentMarks.clear();
        }
        TwohPayloads.send(player, new TouchMarksV2Payload(List.of(), List.of(), true,
                TwohOvertimePreferences.get(player).marksEnabled()));
    }

    private static void syncCorpseLimits(ServerPlayer player, UserState data) {
        var limits = CorpseLimitsPayload.forPlayer(player);
        if (!limits.equals(data.lastCorpseLimits)) {
            data.lastCorpseLimits = limits;
            TwohPayloads.send(player, limits);
        }
    }

    private static void tickPlayer(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        var data = USERS.get(player);
        if (data == null) {
            return;
        }
        if (!available(player)) {
            clear(player);
            return;
        }
        // Charge duration uses world time. Stand action steps can skip or repeat on a world tick.
        if (data.charge != null) {
            updateCharge(player, data, data.charge);
        }
        if (player.tickCount % SYNC_TICKS != 0) {
            var page = data.session;
            if (page != null && page.hasInitialPageBacklog() && page.alive(player)) {
                TwohPayloads.send(player, page.refresh(player, data));
            }
            return;
        }
        if (data.session != null) {
            if (data.session.alive(player)) {
                syncCorpseLimits(player, data);
                TwohPayloads.send(player, data.session.refresh(player, data));
            }
            else {
                data.session = null;
            }
        }
        if (data.lastTimeFlow != null || !TwohTimeFlow.rows(player).isEmpty()) {
            syncTimeFlow(player, data, null);
        }
    }

    static void clear(Entity entity) {
        if (entity instanceof ServerPlayer player && USERS.containsKey(player)) {
            cancel(player, ResultCode.CANCELLED);
            USERS.remove(player);
        }
    }
}
