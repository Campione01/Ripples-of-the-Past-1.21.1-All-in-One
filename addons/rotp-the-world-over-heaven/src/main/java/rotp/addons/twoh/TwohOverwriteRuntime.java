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

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityTravelToDimensionEvent;
import net.neoforged.neoforge.event.entity.living.LivingConversionEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.jetbrains.annotations.Nullable;
import rotp.addons.twoh.net.OverwriteCreatablePayload;
import rotp.addons.twoh.net.OverwriteFxPayload;
import rotp.addons.twoh.net.TouchMarksV2Payload;
import rotp.addons.twoh.net.TouchPress;
import rotp.addons.twoh.net.OverwriteWire.*;
import rotp.addons.twoh.overwrite.*;
import rotp.addons.twoh.overwrite.FormTrials;
import rotp.addons.twoh.overwrite.OverwriteAvailability.Code;
import rotp.addons.twoh.overwrite.OverwriteOperationDefinition.Handler;
import rotp.addons.twoh.overwrite.OverwriteTargetLock;
import rotp.addons.twoh.overwrite.area.AreaOverwrites;
import rotp.addons.twoh.overwrite.conversion.ConversionService;
import rotp.addons.twoh.overwrite.conversion.ConversionService.RecordView;
import rotp.addons.twoh.overwrite.limits.CorpseLimitsPayload;
import rotp.addons.twoh.overwrite.limits.TwohCorpseLimits;
import rotp.addons.twoh.overwrite.revive.ReviveService;
import rotp.addons.twoh.realm.RealmPricing;
import rotp.addons.twoh.overwrite.stand.StandOverwriteMarks.Key;
import rotp.addons.twoh.overwrite.undo.WriteLog;
import rotp.addons.twoh.overwrite.undo.WritePress;
import rotp.addons.twoh.overwrite.worldeffects.WorldEffectOverwrites;
import rotp.addons.twoh.time.ZeroingContest;
import rotp.addons.twoh.timeflow.TimeFlowPayloads;
import rotp.addons.twoh.timeflow.TimeFlowSpec;
import rotp.addons.twoh.timeflow.TwohTimeFlow;
import rotp.core.api.entity.BossLikeEntities;
import rotp.core.api.timestop.TimeStopLifecycleEvent;
import rotp.core.api.timestop.TimeStopRestrictions;
import rotp.core.init.ModSpecialActions;
import rotp.core.powersystem.standpower.StandInstance.StandPart;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.EntityStandType;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.subsystems.target.ActionTarget;

import static rotp.addons.twoh.net.OverwriteWire.MAX_MARKS;

import static rotp.addons.twoh.TwohOverwriteCharges.*;
import static rotp.addons.twoh.TwohOverwriteChecks.*;
import static rotp.addons.twoh.TwohOverwritePlans.*;
import static rotp.addons.twoh.TwohOverwriteSession.*;
import static rotp.addons.twoh.TwohOverwriteWrites.*;

public final class TwohOverwriteRuntime implements TwohOverwriteInputs.Handler {
    static final Map<ServerPlayer, UserState> USERS = new WeakHashMap<>();
    static final int SYNC_TICKS = 10;

    /** So long after its end a press may still have been meant to stop a write, where the client does not say. */
    private static final int LATE_STOP_TICKS = 10;

    static final Bound WORLD = new Bound(TargetKind.WORLD, null, false);
    static final TargetRef WORLD_REF = new TargetRef(TargetKind.WORLD, -1);
    static final TargetRef SELF_REF = new TargetRef(TargetKind.SELF, -1);

    /**
     * {@code inContact}: his fist has met it with the very press that writes on it, which lets it be a little farther away by
     * now. {@code place}: where a spoken write was begun. He may walk away or look elsewhere until it is done.
     */
    record Bound(TargetKind kind, @Nullable UUID identity, boolean inContact, @Nullable OverwriteTargetLock object,
                 boolean areaOrigin, @Nullable TwohOverwritePage.WorldRestore worldRestore, @Nullable Key standKey,
                 @Nullable WorldEffectOverwrites.Lock worldEffect, @Nullable Vec3 contact, @Nullable Vec3 place,
                 @Nullable TwohCells.Lock cell) {
        Bound(TargetKind kind, @Nullable UUID identity, boolean inContact, @Nullable OverwriteTargetLock object,
                boolean areaOrigin, @Nullable TwohOverwritePage.WorldRestore worldRestore, @Nullable Key standKey,
                @Nullable WorldEffectOverwrites.Lock worldEffect, @Nullable Vec3 contact, @Nullable Vec3 place) {
            this(kind, identity, inContact, object, areaOrigin, worldRestore, standKey, worldEffect, contact, place, null);
        }
        Bound(TargetKind kind, @Nullable UUID identity, boolean inContact, @Nullable OverwriteTargetLock object,
                boolean areaOrigin, @Nullable TwohOverwritePage.WorldRestore worldRestore, @Nullable Key standKey,
                @Nullable WorldEffectOverwrites.Lock worldEffect, @Nullable Vec3 contact) {
            this(kind, identity, inContact, object, areaOrigin, worldRestore, standKey, worldEffect, contact, null);
        }
        Bound(TargetKind kind, @Nullable UUID identity, boolean inContact, @Nullable OverwriteTargetLock object,
                boolean areaOrigin, @Nullable TwohOverwritePage.WorldRestore worldRestore, @Nullable Key standKey,
                @Nullable WorldEffectOverwrites.Lock worldEffect) {
            this(kind, identity, inContact, object, areaOrigin, worldRestore, standKey, worldEffect, null);
        }
        Bound(TargetKind kind, @Nullable UUID identity, boolean inContact, @Nullable OverwriteTargetLock object,
                boolean areaOrigin) {
            this(kind, identity, inContact, object, areaOrigin, null, null, null);
        }

        /** Whether it is this being or its Stand that is written on. */
        boolean isOf(LivingEntity being) {
            return identity != null && (identity.equals(being.getUUID())
                    || ZeroingContest.isHimOrHisStand(being, TwohOperatorOverwrites.loaded(being.getServer(), identity)));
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
        static Bound cell(TwohCells.Lock lock) {
            return new Bound(TargetKind.CELL, null, false, null, false, null, null, null, null, null, lock);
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

        static Bound touchedObject(TargetKind kind, OverwriteTargetLock lock) {
            return new Bound(kind, lock.selection().entity(), true, lock, false);
        }

        Bound at(Vec3 begun) {
            return new Bound(kind, identity, inContact, object, areaOrigin, worldRestore, standKey, worldEffect, contact, begun, cell);
        }

        Vec3 origin(ServerPlayer writer) {
            return place == null ? writer.position() : place;
        }

        BlockPos block(ServerPlayer writer) {
            return place == null ? writer.blockPosition() : BlockPos.containing(place);
        }

        /** Neither a restore nor another user's effect: a world rule, a time flow or an area write. */
        boolean plainWorld() {
            return kind == TargetKind.WORLD && worldRestore == null && worldEffect == null;
        }
    }
    record Entry(Bound bound, TargetRef ref, TwohOverwriteOrder order, TargetDescriptor descriptor, long cost,
            @Nullable TwohTimeFlow.Quote timeFlowQuote, @Nullable RealmPricing.Quote realmQuote,
            @Nullable ExternalOverwrite.Plan external, @Nullable BlockForm form) {
        Entry(Bound bound, TargetRef ref, TwohOverwriteOrder order, TargetDescriptor descriptor, long cost,
                @Nullable TwohTimeFlow.Quote timeFlowQuote, @Nullable RealmPricing.Quote realmQuote) {
            this(bound, ref, order, descriptor, cost, timeFlowQuote, realmQuote, null, null);
        }
        Entry(Bound bound, TargetRef ref, TwohOverwriteOrder order, TargetDescriptor descriptor, long cost) {
            this(bound, ref, order, descriptor, cost, null, null);
        }
    }
    /**
     * {@code refused}: the one change of an item edit that a refusal is about. {@code form}: the prepared blocks a form
     * writes. {@code area}: the plan this answers for, where an erase takes all around its target.
     */
    record Check(Code code, long cost, @Nullable RealmPricing.Quote realmQuote, @Nullable ResourceLocation refused,
            @Nullable BlockForm form, @Nullable TwohEraseArea.Plan area) {
        Check(Code code, long cost) { this(code, cost, null); }
        Check(Code code, long cost, @Nullable RealmPricing.Quote realmQuote) { this(code, cost, realmQuote, null, null); }
        Check(Code code, long cost, @Nullable RealmPricing.Quote realmQuote, @Nullable ResourceLocation refused,
                @Nullable BlockForm form) {
            this(code, cost, realmQuote, refused, form, null);
        }
    }

    /** A form with blocks as its result, prepared for one place or for an area. */
    record BlockForm(@Nullable TwohBlockForms.Plan plan, @Nullable TwohBlockFormArea.Plan area) {
        /** The writes on beings that its commit has made by now. */
        Set<UUID> reshaped() {
            var writes = new LinkedHashSet<UUID>();
            for (var part : area == null ? List.of(plan) : area.cells().stream().map(TwohBlockFormArea.Cell::form).toList()) {
                if (part.reshaped() != null) writes.add(part.reshaped());
            }
            return writes;
        }
    }

    static final class UserState {
        final Map<UUID, TouchMarksV2Payload.Mark> sentMarks = new LinkedHashMap<>();
        @Nullable TwohOverwritePage session;
        @Nullable Charge charge;
        /** What changes blocks and things writes through it, so that he can take it back. */
        @Nullable WritePress press;
        /** The area time flow whose place he is choosing with the crosshair, after the page has closed. */
        @Nullable TimeFlowSpec aimedFlow;
        @Nullable CorpseLimitsPayload lastCorpseLimits;
        @Nullable OverwriteCreatablePayload lastPicker;
        @Nullable TimeFlowPayloads.State lastTimeFlow;
        final TimeFlowPayloads.EditReceiver timeFlowEdits = new TimeFlowPayloads.EditReceiver();
        int lastChargeUpdate;
        /** The world time at which the last write he spoke was done, stopped or refused. */
        long spokenEndedAt = Long.MIN_VALUE / 2;
        /** The price of the chosen world write that his client was last told, in souls. */
        long toldPrice;
        final ArrayDeque<Long> acceptedRequests = new ArrayDeque<>(ACCEPTED_PER_SECOND);
        /** What he only asked: the page's prices never keep one of his presses out. */
        final ArrayDeque<Long> acceptedQuestions = new ArrayDeque<>(ACCEPTED_PER_SECOND);
        final ArrayDeque<Long> pricedAreas = new ArrayDeque<>(ACCEPTED_PER_SECOND);
        long lastBadPacket = Long.MIN_VALUE / 2;
        /** The number of his last press that wants the facts of what it meets, until it has met something. */
        int awaitedTouch = TouchPress.NO_FACTS;
        /**
         * Whether his last press of a key of the overwrite came in the arms' mode. What he does after it without a key, on the
         * strip or in the words beside its target, brings his Stand the same way.
         */
        boolean byArms;
        /** What the game has made in this tick of the one he touched for {@code session}. */
        @Nullable Turned turned;
    }

    /** @param held the mark on the old one had run out before, and only the page still stood at it */
    private record Turned(UUID from, LivingEntity into, boolean held) {}

    static void register() {
        TwohOverwriteInputs.setHandler(new TwohOverwriteRuntime());
        OverwriteMarks.setSync(TwohOverwriteSession::syncMarks);
        OverwriteMarks.setHeld(TwohOverwriteSession::heldReach);
        DisplacedPlayers.setSync(TwohOverwriteSession::worldCatalogueChanged);
        ReviveService.setRegistrationSync((server, author) -> {
            for (var level : server.getAllLevels()) {
                if (level.getEntity(author) instanceof ServerPlayer player) {
                    worldCatalogueChanged(player);
                    break;
                }
            }
        });
        var bus = NeoForge.EVENT_BUS;
        CorpseInterventions.register(bus);
        CorpseMiracles.register(bus);
        bus.addListener(EventPriority.LOW, TwohOverwriteRuntime::onDefeat);
        bus.addListener(TimeStopLifecycleEvent.Added.class, TwohOverwriteRuntime::onStopAdded);
        OwnWrites.register(bus);
        FormTrials.register(bus, TwohPayloads::syncFormKinds);
        FormWatch.register(bus);
        FormBodies.register(bus);
        bus.addListener(PlayerTickEvent.Post.class, TwohOverwriteRuntime::tickPlayer);
        bus.addListener(ServerTickEvent.Post.class, TwohOverwriteRuntime::tickSpoken);
        bus.addListener(LivingConversionEvent.Post.class, TwohOverwriteRuntime::onConverted);
        bus.addListener(ServerTickEvent.Post.class, TwohOverwriteRuntime::followTurned);
        bus.addListener(PlayerEvent.StartTracking.class, TwohOverwriteCharges::showCharge);
        bus.addListener(PlayerEvent.PlayerLoggedOutEvent.class, e -> clear(e.getEntity()));
        // his next body has the same id, so what stayed under the old one would pass for its own
        bus.addListener(PlayerEvent.Clone.class, e -> clear(e.getOriginal()));
        bus.addListener(PlayerEvent.PlayerRespawnEvent.class, e -> {
            if (e.getEntity() instanceof ServerPlayer player && available(player)) {
                resetMarks(player);
                syncMarks(player);
                syncArmed(player, List.of(), TwohOverwriteOrder.presets(player));
                syncTimeFlow(player);
            }
        });
        // while he is still here: those he leaves must see and hear the end too
        bus.addListener(EventPriority.LOWEST, EntityTravelToDimensionEvent.class, e -> {
            if (e.getEntity() instanceof ServerPlayer player && e.getDimension() != player.level().dimension()) {
                cancel(player, ResultCode.CANCELLED);
            }
        });
        bus.addListener(PlayerEvent.PlayerChangedDimensionEvent.class, e -> {
            clear(e.getEntity());
            if (e.getEntity() instanceof ServerPlayer player && available(player)) {
                resetMarks(player);
                syncArmed(player, List.of(), TwohOverwriteOrder.presets(player));
            }
        });
        bus.addListener(PlayerEvent.PlayerLoggedInEvent.class, e -> {
            if (e.getEntity() instanceof ServerPlayer player && available(player)) {
                resetMarks(player);
                syncArmed(player, List.of(), TwohOverwriteOrder.presets(player));
                if (!TwohTimeFlow.rows(player).isEmpty()) syncTimeFlow(player);
            }
        });
    }

    static UserState state(ServerPlayer player) {
        return USERS.computeIfAbsent(player, key -> new UserState());
    }

    /** Optional D4C hook. The trigger owns its cooldown and calls this once per nearby ally. */
    public static boolean clearCorpseLight(LivingEntity holder, LivingEntity target) {
        return CorpseMiracles.clear(holder, target, TwohOverwriteSession::syncRecords);
    }

    static void restoreOwn(ServerPlayer author, long id) {
        if (id >= TwohOverwriteView.AUTHORED_STATE_ID_MIN) OwnWrites.restore(author, id);
    }

    static boolean available(ServerPlayer player) {
        return TwohConfig.enabled() && player.isAlive()
                && (!player.isSpectator() || ConversionService.keepsOverwriteAccess(player))
                && TheWorldOverHeavenAddon.isTwoh(player);
    }

    static boolean canOverwrite(ServerPlayer player) {
        return available(player) && !TimeStopRestrictions.isHeldByAbsoluteStop(player);
    }

    static @Nullable StandEntity standFor(ServerPlayer player) {
        if (!canOverwrite(player)) {
            return null;
        }
        var power = StandPower.get(player);
        if (power == null || power.getStandInstance().filter(instance -> instance.hasPart(StandPart.ARMS)).isEmpty()) {
            return null;
        }
        return power.getSummonedStandEntity();
    }

    /**
     * His Stand for a write that he presses now: it comes by itself when it is away, and stays when he was putting it away. In
     * the arms' mode ({@link UserState#byArms}) both its arms come instead, for a moment.
     *
     * @return null when it cannot come: he may not write at all now, he is held still, or it has lost its arms
     */
    static @Nullable StandEntity callStand(ServerPlayer player) {
        var power = StandPower.get(player);
        boolean byArms = state(player).byArms;
        var stand = standFor(player);
        if (stand != null && isBeingPutAway(stand)) {
            // he has gone over to the arms' mode, and its body is still leaving
            if (byArms && !stand.isArmsOnlyMode() && !silenced(player) && power.getPowerType() instanceof EntityStandType type) {
                type.finishRecall(player, power, stand);
                stand = standFor(player);
            } else {
                stand.stopRetraction();
            }
        }
        if (stand == null) {
            if (!canOverwrite(player) || silenced(player) || power == null || power.isSummoned()
                    || power.getStandInstance().filter(instance -> instance.hasPart(StandPart.ARMS)).isEmpty()
                    || !(power.getPowerType() instanceof EntityStandType type)
                    || !type.summon(player, power, prepared -> {
                        if (byArms) prepared.setArmsOnlyMode();
                    }, false)) return null;
            if (byArms) power.getSummonedStandEntity().markArmsOfMode();
            type.finalizeStandSummonFromAction(player, power, power.getSummonedStandEntity(), true);
            stand = standFor(player);
        }
        if (stand != null && stand.isArmsOfMode()) {
            if (byArms) {
                stand.setArmsOnlyMode();
                stand.keepArmsOfMode();
            } else {
                stand.fullSummonFromArms();
            }
        }
        return stand;
    }

    static boolean isBeingPutAway(StandEntity stand) {
        var action = stand.getCurStandAction();
        return action != null && action.ability == ModSpecialActions.STAND_UNSUMMON.get();
    }

    @Override
    public ActionTarget strikeTarget(ServerPlayer player, TouchPress press) {
        var stand = standFor(player);
        var order = pressedOrder(player, press);
        boolean meets = order == null ? !press.writesSlot() : onCrosshair(order);
        var hit = stand == null || !meets ? null : fistHit(player, stand, press.met());
        if (hit == null) return ActionTarget.EMPTY;
        if (hit.entity() != null) {
            var target = entityOf(player, hit);
            return target == null ? ActionTarget.EMPTY : new ActionTarget(target).withClipPos(Optional.of(hit.hit()));
        }
        return new ActionTarget(hit.position(), hit.face()).withClipPos(Optional.of(hit.hit()));
    }

    @Override
    public void strike(ServerPlayer player, TouchPress press) {
        var stand = standFor(player);
        if (stand == null) return;
        var data = state(player);
        var order = pressedOrder(player, press);
        // the slot may have been emptied or refilled since he pressed
        if (order == null ? press.writesSlot() : spokenMode(order)) return;
        Bound binding;
        if (order == null || onCrosshair(order)) {
            var hit = fistHit(player, stand, press.met());
            if (hit == null) {
                player.displayClientMessage(Component.translatable("overwrite.rotp_twoh.state.out_of_reach"), true);
                return;
            }
            if (!mayTouch(player, hit)) return;
            markTouched(player, hit);
            if (order == null) {
                if (press.number() != TouchPress.NO_FACTS && press.number() == data.awaitedTouch) showTouched(player, data, hit);
                return;
            }
            binding = fistBound(player, order, hit);
        } else {
            var living = registrable(player, stand, order, press.met());
            if (living != null) {
                registerRevive(player, living, order);
                return;
            }
            binding = quickTarget(player, order);
            if (binding == null && order.mode() == TargetMode.LATEST_DEAD) {
                player.displayClientMessage(Component.translatable("message.rotp_twoh.overwrite.no_dead_record"), true);
            }
        }
        if (binding == null) return;
        press(player, new WriteRequest(binding, TwohOverwriteView.descriptor(player, data, binding).target(), order), true);
    }

    @Override
    public void awaitFacts(ServerPlayer player, int number) {
        state(player).awaitedTouch = number;
    }

    /**
     * What he has just touched comes up in words beside it on his own screen: a page of that alone, with the number of his
     * press. A Stand is shown by its user, on whom every write goes.
     */
    private static void showTouched(ServerPlayer player, UserState data, OverwriteReach.Target hit) {
        int number = data.awaitedTouch;
        data.awaitedTouch = TouchPress.NO_FACTS;
        var met = entityOf(player, hit);
        var being = met == null ? null : beingOf(OverwriteReach.whoIsTouched(player, met));
        data.session = new TwohOverwritePage(player, being,
                being == null ? OverwriteTargetLock.fromTouch(player.serverLevel(), hit) : null, number);
        sendOpenPage(player, data);
    }

    /**
     * A press that means this one write, by the page's button or the key, {@code quick} by the key. What he does to the
     * world or to himself is charged, everything else is done at once.
     */
    static void press(ServerPlayer player, WriteRequest write, boolean quick) {
        if (AreaOverwrites.isDoneAtOnce(write.order().id())) {
            AreaOverwrites.pressed(player);
            callStand(player);
            if (writeOrders(player, List.of(write), quick).stream().noneMatch(TwohOverwriteWrites::written)) {
                AreaOverwrites.tellWhy(player, write.order().id());
            }
        } else if (write.bound().plainWorld()) speak(player, write);
        else if (TwohSelfOverwrites.charges(player, write.bound(), write.order())) speakOnHimself(player, write, quick);
        else {
            callStand(player);
            writeOrders(player, List.of(write), quick);
        }
    }

    @Override
    public boolean writeWithoutContact(ServerPlayer player, TouchPress press) {
        var order = pressedOrder(player, press);
        if (order == null || onCrosshair(order) || spokenMode(order)) return false;
        strike(player, press);
        return true;
    }

    static boolean onCrosshair(TwohOverwriteOrder order) {
        return order.mode() == TargetMode.CROSSHAIR || order.mode() == TargetMode.CROSSHAIR_FRONT;
    }

    /** What needs no touch is taken at the press, and an older strike never begins it. */
    private static boolean spokenMode(TwohOverwriteOrder order) {
        return order.mode() == TargetMode.WORLD || order.mode() == TargetMode.SELF;
    }

    @Override
    public boolean stopWrite(ServerPlayer player, @Nullable Boolean shown) {
        if (speaking(player)) {
            cancel(player, ResultCode.CANCELLED);
            return true;
        }
        if (shown != null) return shown;
        var data = USERS.get(player);
        return data != null && player.level().getGameTime() - data.spokenEndedAt < LATE_STOP_TICKS;
    }

    @Override
    public boolean pressSpoken(ServerPlayer player, TouchPress press) {
        var order = pressedOrder(player, press);
        if (order == null && press.writesSlot()) {
            tellEmptySlot(player);
            return true;
        }
        if (order == null || !spokenMode(order)) return false;
        press(player, order.mode() == TargetMode.WORLD ? new WriteRequest(WORLD, WORLD_REF, order)
                : new WriteRequest(quickTarget(player, order), SELF_REF, order), true);
        return true;
    }

    @Override
    public void quickWheel(ServerPlayer player) {
        if (available(player) && !state(player).byArms) callStand(player);
    }

    /** What this press writes: what the slot it names holds, or what he has chosen for the key. Null for nothing. */
    private static @Nullable TwohOverwriteOrder pressedOrder(ServerPlayer player, TouchPress press) {
        if (press.slot() == null) return TwohOverwriteOrder.armed(player);
        return press.writesSlot() ? TwohOverwriteOrder.preset(player, press.slot()) : null;
    }

    /** D4C settles the remaining parts at LOWEST. Only the selected write on this hit can precede it. */
    private static void onDefeat(LivingDeathEvent event) {
        var target = event.getEntity();
        if (!(target.level() instanceof ServerLevel level) || target instanceof ServerPlayer) return;
        var player = OverwriteMarks.defeatingAuthor(event);
        if (player == null || standFor(player) == null) return;
        var order = TwohOverwriteOrder.armed(player);
        if (order == null || !CorpseInterventions.HANDOVER.equals(order.id()) || order.mode() != TargetMode.CROSSHAIR
                || TwohConfig.overwriteBlocked(player.level())) return;
        var definition = order.definition();
        if (definition == null || definition.handler() != Handler.CORPSE_INTERVENTION) return;
        var plan = corpsePlan(player, target, TargetKind.CROSSHAIR, definition, order);
        if (plan.check().code() == Code.OK && applyDirect(player, 0, new ArrayList<>(), definition, plan, new ClampNote())
                == ResultCode.SUCCESS) {
            TwohWriteFx.show(level, target, target.position(), definition.group(), definition.id());
            TwohVoice.overwriteSound(level, target.position(),
                    writeSound(player, order, new Bound(TargetKind.CROSSHAIR, target.getUUID(), false)));
        }
    }

    @Override
    public boolean openPage(ServerPlayer player) {
        var stand = callStand(player);
        return openSyncedPage(player, stand == null ? null : touchedByTheWay(player, stand));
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
                        && (TwohConfig.allowBossAllies() || !BossLikeEntities.is(living))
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
                    "", definition.defaultOption(), false, null);
            var binding = new Bound(TargetKind.CROSSHAIR, candidate.getUUID(), false);
            Check check = check(player, binding, order);
            if (check.code() == Code.OK) {
                var descriptor = TwohOverwriteView.descriptor(player, data, binding);
                entries.add(new Entry(binding, descriptor.target(), order, descriptor, check.cost(), null, check.realmQuote()));
            }
        }
        if (entries.isEmpty()) {
            return false;
        }
        var cost = new OverwriteCost(OverwriteDefinitions.current().tuning());
        int required = scaledChargeTicks(player, cost.overHeavenRequiredTicks());
        begin(player, data, new Charge(List.copyOf(entries), sum(entries), required, player.level().getGameTime(), null));
        TwohVoice.overHeaven(player, false);
        return true;
    }

    @Override
    public boolean tickCharge(ServerPlayer player) {
        var charge = state(player).charge;
        if (charge == null || charge.spoken() != null) {
            return false;
        }
        if (standFor(player) == null || charge.entries().stream()
                .noneMatch(entry -> check(player, entry.bound(), entry.order()).code() == Code.OK)) {
            cancel(player, ResultCode.TARGET_LOST);
            return false;
        }
        return true;
    }

    @Override
    public boolean releaseCharge(ServerPlayer player, boolean fire) {
        var data = state(player);
        var charge = data.charge;
        if (charge == null || charge.spoken() != null) return false;
        if (!fire || held(player, charge) < charge.required()) {
            cancel(player, ResultCode.CANCELLED);
            return false;
        }
        data.charge = null;
        var results = new ArrayList<ChargeResult>();
        var written = new ArrayList<Entry>();
        var operations = new ArrayList<OverwriteFxPayload.OperationFx>();
        var viewers = new LinkedHashSet<ServerPlayer>();
        boolean insufficient = false;
        for (var entry : charge.entries()) {
            addTargetFxPlayers(player.serverLevel(), entry.descriptor(), viewers);
            var clamp = new ClampNote();
            var result = insufficient ? ResultCode.NO_SOULS : apply(player, entry, written.size(), operations, clamp);
            if (result == ResultCode.SUCCESS) written.add(entry);
            insufficient |= result == ResultCode.NO_SOULS;
            results.add(result == ResultCode.SUCCESS ? clamp.result(entry) : new ChargeResult(entry.descriptor(), result,
                    result == ResultCode.NO_SOULS ? Double.valueOf(entry.cost()) : clamp.clampedTo));
        }
        if (!written.isEmpty()) {
            broadcast(player, written, operations, viewers, OverwriteFxPayload.Pose.NONE);
            TwohVoice.overHeaven(player, true);
        } else {
            broadcast(player, viewers, picture(player, charge, FxKind.CHARGE_END));
        }
        if (insufficient) TwohVoice.noSouls(player);
        syncCharge(player, charge, ChargePhase.END, List.of(), results);
        return !written.isEmpty();
    }

    // A paused Stand action cannot tick its hold, but the charge still uses world time.
    private static void onStopAdded(TimeStopLifecycleEvent.Added event) {
        if (!event.getInstance().absolute()) return;
        for (var player : event.getLevel().players()) {
            var data = USERS.get(player);
            if (data != null && data.charge != null && TimeStopRestrictions.isHeldByAbsoluteStop(player)) {
                cancel(player, ResultCode.CANCELLED);
            }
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
        if (data.charge != null && data.charge.spoken() == null) {
            if (TimeStopRestrictions.isHeldByAbsoluteStop(player)) cancel(player, ResultCode.CANCELLED);
            else updateCharge(player, data, data.charge);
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
                syncCells(player, data);
            }
            else {
                data.session = null;
            }
        }
        if (data.lastTimeFlow != null || !TwohTimeFlow.rows(player).isEmpty()) {
            syncTimeFlow(player, data, null);
        }
        var chosen = TwohOverwriteOrder.armed(player);
        if (chosen != null && chosen.external() && worldPrice(player, chosen) != data.toldPrice) syncArmed(player);
    }

    /**
     * The game makes something else of the one whom he has touched, as a zombie that drowns. The old body is gone by now, and its
     * mark with it; the new one may not be in the level yet.
     */
    private static void onConverted(LivingConversionEvent.Post event) {
        var from = event.getEntity();
        if (from.level().isClientSide()) return;
        USERS.forEach((player, data) -> {
            if (data.session != null && data.session.alive(player) && data.session.wasOn(player, from)) {
                data.turned = new Turned(from.getUUID(), event.getOutcome(), data.session.holds(player, from.getUUID()));
            }
        });
    }

    /** The words beside him go on with the new body, which takes over his mark if he still had one. */
    private static void followTurned(ServerTickEvent.Post event) {
        for (var player : new ArrayList<>(USERS.keySet())) {
            var data = state(player);
            if (player.server != event.getServer() || data.turned == null) continue;
            var turned = data.turned;
            data.turned = null;
            // null as well when the write that turned it has led them on already
            var row = data.session == null || !data.session.alive(player) ? null : data.session.touchedBeing(turned.from());
            if (row == null || !(turned.held() ? OverwriteMarks.canContact(player, turned.into())
                    : OverwriteMarks.carry(player, turned.into()))) continue;
            goOn(player, data, row, TwohOverwritePage.Became.body(turned.into()));
        }
    }

    /**
     * A form was taken back, and not on the page: whoever has it open on that being, or on the thing or the block it was, goes
     * on with what it is now. To be called before he is sent anything else: his words fold at the first news that it is gone.
     */
    static void formEnded(RecordView form, ConversionService.Outcome now) {
        var body = now.representation();
        // it was in this body all along
        if (body != null && body.getUUID().equals(form.site().entity())) return;
        for (var player : readers()) {
            var data = state(player);
            var row = data.session.rowOf(form);
            var became = row == null ? null : became(player, null, now);
            if (became != null) goOn(player, data, row, became);
        }
    }

    /**
     * The same after a write was taken back: a page on what it had made goes on with what that was made of.
     *
     * @param back the thing that is in the world again; null when it was a block, in the write's place
     */
    static void writeEnded(ServerLevel level, WriteLog.Write write, @Nullable Entity back) {
        var place = write.place().pos();
        for (var player : readers()) {
            var data = state(player);
            var stand = standFor(player);
            var row = data.session.rowOf(level, stand, write.made().keySet(), place);
            var became = row == null ? null : TwohOverwritePage.Became.thing(back != null ? OverwriteTargetLock.on(back, stand)
                    : OverwriteTargetLock.on(level, place, null, stand));
            if (became != null) goOn(player, data, row, became);
        }
    }

    /** The same after something else was taken back: a page on a cell goes on with the block that stands there again. */
    static void blocksTurned(ServerLevel level) {
        for (var player : readers()) {
            var data = state(player);
            var became = TwohOverwritePage.Became.thing(data.session.turnedBlock(level, standFor(player)));
            if (became != null) goOn(player, data, new TargetRef(TargetKind.CROSSHAIR, -1), became);
        }
    }

    /** Everyone who has the book open, or the words beside a target. */
    private static List<ServerPlayer> readers() {
        return USERS.keySet().stream().filter(player -> state(player).session != null && state(player).session.alive(player)).toList();
    }

    /** His page goes on with what the target of this row has become. */
    static void goOn(ServerPlayer player, UserState data, TargetRef row, TwohOverwritePage.Became became) {
        data.session = data.session.following(player, standFor(player), row, became);
        sendOpenPage(player, data);
    }

    /** No key and no Stand action carries a spoken charge, and a player whose own time stands still has no tick. */
    private static void tickSpoken(ServerTickEvent.Post event) {
        for (var player : new ArrayList<>(USERS.keySet())) {
            if (player.server != event.getServer() || !speaking(player)) continue;
            var data = state(player);
            // the arms of the arms' mode do nothing while he speaks, and would go
            var stand = standFor(player);
            if (stand != null) stand.keepArmsOfMode();
            if (!canGoOn(player, data.charge)) cancel(player, ResultCode.CANCELLED);
            else if (held(player, data.charge) < data.charge.required()) updateCharge(player, data, data.charge);
            else if (AreaOverwrites.holds(player)) finishBetweenTicks(player, data, data.charge);
            else finishSpoken(player, data, data.charge);
        }
    }

    static void clear(Entity entity) {
        if (entity instanceof ServerPlayer player && USERS.containsKey(player)) {
            cancel(player, ResultCode.CANCELLED);
            USERS.remove(player);
        }
    }
}
