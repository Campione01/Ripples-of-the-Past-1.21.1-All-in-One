package rotp.addons.twoh;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.UUID;

import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import org.jetbrains.annotations.Nullable;
import rotp.addons.twoh.net.OverwriteChargeV2Payload;
import rotp.addons.twoh.net.OverwriteClientPayloads;
import rotp.addons.twoh.net.OverwriteFxPayload;
import rotp.addons.twoh.net.OverwriteWire.*;
import rotp.addons.twoh.overwrite.*;
import rotp.addons.twoh.overwrite.FormTrials;
import rotp.addons.twoh.overwrite.KindNames;
import rotp.addons.twoh.overwrite.OverwriteAvailability.Code;
import rotp.addons.twoh.overwrite.OverwriteOperationDefinition.Handler;
import rotp.addons.twoh.overwrite.OverwriteTargetLock;
import rotp.addons.twoh.overwrite.conversion.ConversionResult;
import rotp.addons.twoh.overwrite.conversion.ConversionService;
import rotp.addons.twoh.overwrite.limits.TwohCorpseLimits;
import rotp.addons.twoh.overwrite.position.PositionInput;
import rotp.addons.twoh.overwrite.revive.ReviveService;
import rotp.addons.twoh.overwrite.rewind.TwohRewindJournal;
import rotp.addons.twoh.realm.RealmPricing;
import rotp.addons.twoh.overwrite.undo.WritePress;
import rotp.addons.twoh.overwrite.undo.WriteRun;
import rotp.addons.twoh.overwrite.worldeffects.WorldEffectOverwrites;
import rotp.addons.twoh.timeflow.TwohTimeFlow;
import rotp.addons.twoh.worldrules.TwohWorldRules;

import static rotp.addons.twoh.net.OverwriteWire.MAX_BATCH_MARKS;
import static rotp.addons.twoh.net.OverwriteWire.MAX_MARKS;

import static rotp.addons.twoh.TwohOverwriteCharges.*;
import static rotp.addons.twoh.TwohOverwriteChecks.*;
import static rotp.addons.twoh.TwohOverwritePlans.*;
import static rotp.addons.twoh.TwohOverwriteRuntime.*;
import static rotp.addons.twoh.TwohOverwriteSession.*;

/** Takes orders from the page and TwohOverwriteCharges, applies the writes and settles their costs. */
final class TwohOverwriteWrites {
    static void arm(ServerPlayer player, OverwriteClientPayloads.Arm request) {
        UserState data = state(player);
        var page = data.session;
        if (page == null || !page.matches(player, request.nonce())) {
            badRequest(player);
            return;
        }
        if (!validHold(request)) {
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
        int operation = request.operation().operationIndex();
        if (request.itemEdit() != null && !request.markRows().isEmpty()) {
            // These parameters require their own validated execution plan.
            refuse(player, request.target(), operation, Code.DISABLED);
            return;
        }
        if (protectedFormResult(request.operation().result())) {
            refuse(player, request.target(), operation, Code.SPECIAL);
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
            refuse(player, reference, operation, Code.TARGET_LOST);
            return;
        }
        if (request.operation().operationIndex() == -1 && bound != null) {
            badRequest(player);
            return;
        }
        if (bound != null && protectedHeldItem(player, bound.kind())) {
            refuse(player, reference, operation, Code.SPECIAL);
            return;
        }
        UUID record = resolveRecord(player, bound, request.operation().recordIndex());
        if (bound != null && request.operation().recordIndex() >= 0 && record == null) {
            boolean tooFar = bound.object() != null
                    && objectTarget(player, standFor(player), bound).code() == Code.OUT_OF_REACH;
            // within reach, what he wanted to undo is undone already
            refuse(player, reference, operation, tooFar ? Code.OUT_OF_REACH : Code.ALREADY_EXISTS);
            return;
        }
        var selectedTarget = bound == null ? null : living(player, bound);
        var sealable = selectedTarget == null ? List.<ResourceLocation>of()
                : LivingOverwriteHandlers.sealableAbilities(selectedTarget);
        int secondRow = request.operation().secondMarkRow();
        var secondMark = secondRow < 0 ? null : page.resolve(new TargetRef(TargetKind.MARK, secondRow));
        var order = TwohOverwriteOrder.fromWire(player, request.operation(), record, sealable,
                secondMark == null ? null : secondMark.identity());
        if (request.itemEdit() != null && order != null) {
            order = edited(order, request.itemEdit(), bound != null);
        }
        if (order == null || order.definition() == null
                || bound == null && (worldEffectAction(order.definition().handler()) != null || !modeFits(order))) {
            badRequest(player);
            refuse(player, reference, operation, Code.WRONG_TARGET);
            return;
        }
        Code enabled = OverwriteAvailability.checkEnabled(order.definition(), TwohOverwriteView.rules(), order.magnitude());
        if (enabled != Code.OK) {
            refuse(player, reference, operation, enabled);
            return;
        }
        order = order.withProcessSeconds(request.holdSeconds());
        if (bound != null) {
            if (request.presetSlot() >= 0) {
                badRequest(player);
                return;
            }
            if (order.external()) {
                if (page.paid(reference, request.operation())) return;
                var issued = page.redeem(reference, request.operation());
                if (issued == null) {
                    refuse(player, reference, operation, Code.TARGET_LOST);
                    return;
                }
                press(player, new WriteRequest(bound, reference, order, issued), false);
                return;
            }
            press(player, new WriteRequest(bound, reference, order, null, request.shownTotal()), false);
        }
        else {
            if (request.presetSlot() < 0) {
                badRequest(player);
                return;
            }
            if (order.external()) {
                var schema = OverwriteDefinitions.current().schema(order.id());
                var mode = schema == null ? null : schema.modes().get(order.option());
                if (mode == null || !mode.accepts(order.parameters())) {
                    refuse(player, reference, operation, Code.WRONG_TARGET);
                    return;
                }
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
            refuse(player, request.target(), input.operationIndex(), Code.TARGET_LOST);
            return;
        }
        var order = new TwohOverwriteOrder(operation.id(), TargetMode.WORLD, 0, "", "", false, null);
        press(player, new WriteRequest(Bound.worldRestore(selected), request.target(), order, null, request.shownTotal()), false);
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
            refuse(player, reference, -1, Code.WRONG_TARGET);
            return;
        }
        var order = TwohOverwriteOrder.worldRule(choice.withHoldSeconds(request.holdSeconds()).withPermanent(input.permanent()));
        if (request.presetSlot() < 0) {
            speak(player, new WriteRequest(WORLD, reference, order, null, request.shownTotal()));
            return;
        }
        var verdict = check(player, WORLD, order);
        if (verdict.code() != Code.OK) {
            refuse(player, reference, -1, verdict.code());
            return;
        }
        TwohOverwriteOrder.store(player, order, request.presetSlot());
        TwohPayloads.send(player, page.update(player, data));
        syncArmed(player);
    }

    private static void armBatch(ServerPlayer player, TwohOverwritePage page,
            OverwriteClientPayloads.Arm request) {
        var order = TwohOverwriteOrder.fromWire(request.operation(), null);
        if (request.presetSlot() >= 0 || order == null || order.definition() == null || !order.definition().batch()) {
            badRequest(player);
            return;
        }
        order = order.withProcessSeconds(request.holdSeconds());
        var writes = new ArrayList<WriteRequest>();
        for (int row : request.markRows()) {
            var ref = new TargetRef(TargetKind.MARK, row);
            var bound = page.resolve(ref);
            if (order.external()) {
                var operation = request.operation().withQuoteId(request.quoteIds().get(row));
                if (page.paid(ref, operation)) continue;
                var issued = page.redeem(ref, operation);
                writes.add(new WriteRequest(issued == null ? null : bound, ref, order, issued));
            } else {
                writes.add(new WriteRequest(bound, ref, order, null, request.shownRows().getOrDefault(row, -1L)));
            }
        }
        if (writes.isEmpty()) return;
        callStand(player);
        writeOrders(player, writes, false, true, 0);
    }

    /** {@code shownTotal}: the souls the writer pressed for, or -1 when the press names none. */
    record WriteRequest(@Nullable Bound bound, TargetRef ref, TwohOverwriteOrder order,
                                @Nullable ExternalOverwrite.Plan quoted, long shownTotal) {
        WriteRequest(@Nullable Bound bound, TargetRef ref, TwohOverwriteOrder order, @Nullable ExternalOverwrite.Plan quoted) {
            this(bound, ref, order, quoted, -1);
        }
        WriteRequest(@Nullable Bound bound, TargetRef ref, TwohOverwriteOrder order) {
            this(bound, ref, order, null);
        }
    }

    static ChargeResult write(ServerPlayer player, Bound bound, TargetRef ref, TwohOverwriteOrder order) {
        return writeOrders(player, List.of(new WriteRequest(bound, ref, order)), false).getFirst();
    }

    static List<ChargeResult> writeOrders(ServerPlayer player, List<WriteRequest> writes, boolean quick) {
        return writeOrders(player, writes, quick, false, 0);
    }

    /**
     * {@code batch}: the request named mark rows, one of them at least; its answer belongs to the list of marks.
     * {@code chargeTicks}: the length of the charge that ends with these writes, 0 when they were done at once.
     */
    static List<ChargeResult> writeOrders(ServerPlayer player, List<WriteRequest> writes, boolean quick, boolean batch,
            int chargeTicks) {
        var data = state(player);
        var results = new ArrayList<ChargeResult>();
        var quotes = new ArrayList<ChargeEntry>();
        var refusals = new ArrayList<ArmSkip>();
        TwohOverwritePage.Became became = null;
        data.press = new WritePress(player);
        for (var write : writes) {
            var entries = new ArrayList<Entry>();
            var skipped = new ArrayList<ChargeSkip>();
            gather(player, data, write, entries, skipped);
            for (var skip : skipped) {
                // a refusal is an entry too: it costs nothing and names its operation
                quotes.add(new ChargeEntry(write.order().edit() != null ? refusedChange(player, write)
                        : write.order().wire(-1).operationIndex(), 0, skip.target()));
                results.add(new ChargeResult(skip.target(), refusedWrite(skip.code()), skip.number()));
                refusals.add(new ArmSkip(skip.target().target(), skip.code()));
            }
            if (repriced(write, entries, quotes, results)) continue;
            // Recall names one target. Keep the whole write, including its one final answer, until the ground is ready.
            if (writes.size() == 1 && entries.size() == 1 && awaitReturn(player, entries.getFirst(), quick, chargeTicks)) {
                data.press.finish();
                data.press = null;
                return List.of(new ChargeResult(entries.getFirst().descriptor(), ResultCode.RUNNING, null));
            }
            for (var entry : entries) {
                var note = new ClampNote();
                results.add(commitWrite(player, entry, OverwriteFxPayload.Pose.NONE, note));
                became = note.became;
                quotes.add(note.refused == null ? chargeEntry(entry.order(), entry.cost(), entry.descriptor())
                        : new ChargeEntry(OverwriteDefinitions.current().indexOf(note.refused), 0, entry.descriptor()));
            }
        }
        data.press.finish();
        data.press = null;
        if (!refusals.isEmpty() && !quick) {
            syncArmed(player, refusals.stream().limit(MAX_BATCH_MARKS).toList());
        }
        TwohPayloads.send(player, new OverwriteChargeV2Payload(ChargePhase.END, batch, quotes, total(quotes), chargeTicks,
                chargeTicks, results.stream().noneMatch(result -> result.code() == ResultCode.NO_SOULS), List.of(), results));
        if (changingWorld(player) && results.stream().anyMatch(TwohOverwriteWrites::written)) {
            // the picture of this write has ended the charge's on every screen
            broadcast(player, data.charge, FxKind.CHARGE_START);
        }
        if (data.session != null && data.session.alive(player)) {
            // the words beside a target go on with it whatever has written on it, the book with its own writes alone
            var followed = became == null || batch ? null
                    : quick ? data.session.touched(writes.getFirst().bound()) : writes.getFirst().ref();
            if (followed != null) {
                goOn(player, data, followed, became);
            } else {
                TwohPayloads.send(player, data.session.update(player, data));
                syncCells(player, data);
            }
        }
        return results;
    }

    private static boolean awaitReturn(ServerPlayer player, Entry entry, boolean quick, int chargeTicks) {
        if (!(entry.order().positionInput() instanceof PositionInput.ReturnPoint point) || point.save()
                || !entry.order().id().equals(TheWorldOverHeavenAddon.id("pos_recall"))
                || TwohSoulEnergy.get(player) < entry.cost()) return false;
        var target = living(player, entry.bound());
        boolean pending = target != null && OverwritePosition.awaitReturn(player, target, point, status -> {
            if (status != OverwritePosition.Status.OK) {
                var result = status == OverwritePosition.Status.WRONG_TARGET ? ResultCode.TARGET_LOST
                        : ResultCode.POSITION_RETURN_POINT_UNAVAILABLE;
                TwohPayloads.send(player, new OverwriteChargeV2Payload(ChargePhase.END, false,
                        List.of(chargeEntry(entry.order(), 0, entry.descriptor())), 0, 0, 0, true,
                        List.of(), List.of(new ChargeResult(entry.descriptor(), result, null))));
                return;
            }
            // Recheck the original binding and price before spending or posting either write event.
            var writes = List.of(new WriteRequest(entry.bound(), entry.ref(), entry.order(), null, entry.cost()));
            if (chargeTicks == 0) writeOrders(player, writes, quick);
            else TwohVoice.withoutLine(player, () -> writeOrders(player, writes, quick));
        });
        // End this charge now. A later result has no charge of its own and cannot end a newer one.
        if (pending && chargeTicks > 0) {
            TwohPayloads.send(player, new OverwriteChargeV2Payload(ChargePhase.END, false,
                    List.of(chargeEntry(entry.order(), entry.cost(), entry.descriptor())), entry.cost(), chargeTicks,
                    chargeTicks, true, List.of(), List.of()));
        }
        return pending;
    }

    /** What one request would write now, or why it may not. Whether its price has moved is asked by whoever writes it. */
    static void gather(ServerPlayer player, UserState data, WriteRequest write, List<Entry> entries,
            List<ChargeSkip> skipped) {
        if (write.bound() == null) {
            skipped.add(new ChargeSkip(new TargetDescriptor(write.ref(), -1, Component.empty(), null), Code.TARGET_LOST, null));
            return;
        }
        collect(player, data, write.bound(), write.ref(), write.order(), entries, skipped);
        if (write.quoted() == null || entries.isEmpty()) return;
        var entry = entries.getFirst();
        if (priceMoved(write, entry.cost())) return;
        if (entry.external() == null
                || !ExternalOverwrite.redeems(write.quoted(), entry.external(), write.bound().place() != null)) {
            entries.clear();
            // the ground is still there, and so is he: what has changed is the write
            skipped.add(new ChargeSkip(entry.descriptor(), write.bound().plainWorld()
                    || TwohSelfOverwrites.onHimself(player, write.bound()) ? Code.NO_PERMISSION : Code.TARGET_LOST, null));
        }
    }

    /** {@code pose}: of the ritual that ends with this write, if one does. */
    static ChargeResult commitWrite(ServerPlayer player, Entry entry, OverwriteFxPayload.Pose pose, ClampNote clamp) {
        var operations = new ArrayList<OverwriteFxPayload.OperationFx>();
        var viewers = new LinkedHashSet<ServerPlayer>();
        var returning = returning(player, entry);
        var item = itemTakenBack(player, entry);
        addTargetFxPlayers(player.serverLevel(), entry.descriptor(), viewers);
        ResultCode result = apply(player, entry, 0, operations, clamp);
        Double detail = null;
        if (result == ResultCode.SUCCESS) {
            if (!showReturned(player, entry, returning, clamp.back, item)) {
                addTargetFxPlayers(player.serverLevel(), entry.descriptor(), viewers);
                if (clamp.stands != null) addTargetFxPlayers(player.serverLevel(), clamp.stands, viewers);
                broadcast(player, entry, clamp.stands, operations, viewers, pose);
            }
            return clamp.result(entry);
        } else if (result == ResultCode.NO_SOULS) {
            TwohVoice.noSouls(player);
            detail = (double) entry.cost();
        } else if (result == ResultCode.OUT_OF_REACH && entry.bound().object() != null) {
            detail = objectTarget(player, standFor(player), entry.bound()).distance();
        }
        return new ChargeResult(entry.descriptor(), result, detail);
    }

    /** Where the item is that an order takes a write off; {@link TargetRef#NONE} for any other order. Asked before it is done. */
    private static TargetRef itemTakenBack(ServerPlayer player, Entry entry) {
        if (!TwohSelfOverwrites.takesBack(entry.order())) return TargetRef.NONE;
        var target = entry.descriptor().target();
        return switch (target.kind()) {
            case CELL -> TwohOverwriteCharges.shownCell(player, entry);
            case HELD_MAIN, HELD_OFF -> target;
            default -> OwnWrites.itemOf(player, entry.order().record());
        };
    }

    static boolean written(ChargeResult result) {
        return result.code() == ResultCode.SUCCESS || result.code() == ResultCode.CLAMPED
                || result.code() == ResultCode.CLAMPED_BY_TARGET;
    }

    static void collect(ServerPlayer player, UserState state, Bound binding, TargetRef ref, TwohOverwriteOrder order,
            List<Entry> entries, List<ChargeSkip> skipped) {
        order = captureItemTarget(player, binding, order);
        var definition = order.definition();
        if (definition != null && definition.handler() == Handler.EXTERNAL && binding.cell() == null) {
            var plan = ExternalOverwrite.plan(player, binding, order);
            var descriptor = binding.plainWorld() ? worldSubject(player, binding, ref, order)
                    : TwohOverwriteView.descriptor(player, state, binding);
            descriptor = new TargetDescriptor(ref, descriptor.entityId(), descriptor.name(), descriptor.position());
            var check = plan.check();
            if (check.code() != Code.OK) {
                skipped.add(new ChargeSkip(descriptor, check.code(), null));
            } else {
                entries.add(new Entry(binding, ref, order, descriptor, check.cost(), null, check.realmQuote(), plan, null));
            }
            return;
        }
        if (binding.kind() == TargetKind.WORLD && definition != null
                && (definition.handler() == Handler.WILL_ENRAGE || definition.handler() == Handler.WILL_STOP)) {
            for (var target : LivingOverwriteHandlers.areaTargets(player, definition)) {
                if (entries.size() + skipped.size() >= MAX_MARKS) break;
                collect(player, state, new Bound(TargetKind.CROSSHAIR, target.getUUID(), false, true),
                        new TargetRef(TargetKind.CROSSHAIR, -1), order, entries, skipped);
            }
            if (entries.isEmpty() && skipped.isEmpty()) {
                skipped.add(new ChargeSkip(worldSubject(player, binding, ref, order), Code.NO_PERMISSION, null));
            }
            return;
        }
        if (TwohEraseArea.asked(definition, order) && binding.cell() == null) {
            var area = TwohEraseArea.plan(player, standFor(player), binding, order);
            for (var target : area.targets()) {
                collect(player, state, target, ref, area.single(order), entries, skipped);
            }
            if (area.targets().isEmpty()) {
                var around = TwohOverwriteView.descriptor(player, state, binding);
                skipped.add(new ChargeSkip(new TargetDescriptor(ref, around.entityId(), around.name(), around.position()),
                        area.check().code(), null));
            }
            return;
        }
        var timeFlow = definition != null && definition.handler() == Handler.TIME_FLOW
                && binding.kind() == TargetKind.WORLD && binding.worldRestore() == null && order.timeFlow() != null
                ? TwohTimeFlow.quote(player, order.timeFlow()) : null;
        Check check = check(player, binding, order);
        var descriptor = binding.plainWorld() ? worldSubject(player, binding, ref, order)
                : TwohOverwriteView.descriptor(player, state, binding);
        descriptor = new TargetDescriptor(ref, descriptor.entityId(), descriptor.name(), descriptor.position());
        Code code = check.code();
        Double distance = null;
        if (code == Code.OK && binding.cell() != null && !TwohCells.permitted(player, binding.cell())) code = Code.NO_PERMISSION;
        if (binding.object() != null) {
            var target = objectTarget(player, standFor(player), binding);
            if (code == Code.OUT_OF_REACH) {
                distance = target.distance();
            } else if (code == Code.OK && check.form() != null) {
                if (check.form().area() == null) {
                    code = check.form().plan().probe(player, target);
                } else {
                    var permitted = check.form().area().permitted(player);
                    check = blockFormArea(player, Code.NO_PERMISSION, permitted.cells().isEmpty() ? null : permitted,
                            formSeconds(order), check.realmQuote());
                    code = check.code();
                }
            } else if (code == Code.OK && TwohItemOverwrite.kind(definition) == null
                    && definition.handler() != Handler.RESTORE_TRUTH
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
            entries.add(new Entry(binding, descriptor.target(), order, descriptor, check.cost(), timeFlow, check.realmQuote(),
                    null, check.form()));
        }
    }

    /**
     * The value written when it was less than was asked, held by the writer's Saint's Corpse (ADDENDUM-53) or by the
     * target's own body, which then has {@code health} (null for the writer's limit), the one
     * change of an item edit that was refused at the last moment, whether an item write only took something off again,
     * what a change of form made of its target and what then stands in its place, where what its target was made of is again,
     * and the souls it cost in the end, null for the price of its entry.
     */
    static final class ClampNote {
        @Nullable Double clampedTo;
        @Nullable Double health;
        @Nullable Long paid;
        @Nullable ResourceLocation refused;
        boolean tookOff;
        @Nullable TwohOverwritePage.Became became;
        @Nullable TargetDescriptor stands;
        @Nullable GlobalPos back;

        /** What the writer is told of an entry that was written. */
        ChargeResult result(Entry entry) {
            if (health != null) return new ChargeResult(entry.descriptor(), ResultCode.CLAMPED_BY_TARGET, health);
            return new ChargeResult(entry.descriptor(), clampedTo == null ? ResultCode.SUCCESS : ResultCode.CLAMPED, clampedTo);
        }
    }

    /** Whether a write was held to a limit: a finite value other than the one asked. */
    static boolean clampedBy(double asked, double written) {
        return Double.isFinite(asked) && Double.isFinite(written) && Math.abs(asked - written) > 1e-9;
    }

    static ResultCode apply(ServerPlayer player, Entry entry, int targetIndex,
            List<OverwriteFxPayload.OperationFx> operations, ClampNote clamp) {
        var level = player.serverLevel();
        // The one who cancels another's world effect hears it himself, however far its owner stands.
        var target = entry.descriptor().entityId() < 0 || entry.bound().worldEffect() != null ? null
                : level.getEntity(entry.descriptor().entityId());
        var block = entry.descriptor().position();
        Vec3 point = target != null ? target.position() : block != null ? Vec3.atCenterOf(block) : player.position();
        var cue = writeSound(player, entry.order(), entry.bound());
        var particulars = particulars(player, entry);
        var record = entry.order().record() != null ? entry.order().record() : entry.bound().identity();
        var result = TwohSelfOverwrites.takesBack(entry.order())
                ? TwohVoice.withoutLine(player, () -> OwnWrites.takingBack(player, record,
                        () -> applyWrite(player, entry, targetIndex, operations, clamp)))
                : applyWrite(player, entry, targetIndex, operations, clamp);
        if (result == ResultCode.SUCCESS && cue != null) {
            TwohVoice.overwriteSound(level, point, clamp.tookOff ? TwohVoice.WriteSound.NEGATE : cue);
        }
        if (result == ResultCode.SUCCESS) {
            var name = entry.descriptor().name().getString();
            OverwriteLog.written(player, entry.order().id(), block == null ? name : name + " " + block.toShortString(),
                    clamp.clampedTo == null ? entry.order().magnitude() : clamp.clampedTo, particulars,
                    clamp.paid == null ? entry.cost() : clamp.paid);
        }
        return result;
    }

    /** What the log says of a write beside its operation and its number: the record it takes back, else what he chose. */
    private static String particulars(ServerPlayer player, Entry entry) {
        var order = entry.order();
        if (order.worldRule() != null) return order.worldRule().toString();
        if (order.timeFlow() != null) return order.timeFlow().toString();
        if (order.result() != null) return order.result().toString();
        if (order.record() == null) return order.option();
        var target = living(player, entry.bound());
        var state = target == null ? null : OverwriteStates.visibleFind(target, order.record());
        return state == null ? order.record().toString() : state.operation() + " " + state.option();
    }

    /**
     * A write that broke off after it was paid: the souls come back, and it is not said to be done. {@code failure} is
     * told to the log here and nowhere else.
     */
    private static ResultCode brokenOff(ServerPlayer player, ResourceLocation operation, long paid, Throwable failure) {
        TwohSoulEnergy.add(player, paid);
        OverwriteLog.brokeOff(player, operation, paid, failure);
        return ResultCode.REFUSED;
    }

    /** Null for restoring the truth: that sounds where its picture is, see {@link #showReturned}. */
    static @Nullable TwohVoice.WriteSound writeSound(ServerPlayer player, TwohOverwriteOrder order, Bound bound) {
        var definition = order.definition();
        if (definition == null || definition.handler() == Handler.TIME_FLOW || definition.handler() == Handler.REVIVE) {
            return TwohVoice.WriteSound.SUPPORT;
        }
        if (definition.handler() == Handler.RESTORE_TRUTH) return null;
        if (definition.voice() == OverwriteOperationDefinition.Voice.NEGATE || definition.handler() == Handler.NEGATE_ATTACKS
                || (definition.handler() == Handler.PROJECTILE && order.option().equals("stasis"))) {
            return TwohVoice.WriteSound.NEGATE;
        }
        var selected = living(player, bound);
        boolean supports = selected == null ? definition.isBeneficial(order.magnitude(), order.option())
                : LivingOverwriteHandlers.beneficial(player, selected, definition, order.option(), order.magnitude());
        return supports ? TwohVoice.WriteSound.SUPPORT : TwohVoice.WriteSound.OFFENSE;
    }

    private static ResultCode applyWrite(ServerPlayer player, Entry entry, int targetIndex,
                                    List<OverwriteFxPayload.OperationFx> operations, ClampNote clamp) {
        TwohOverwriteOrder order = entry.order();
        Bound bound = entry.bound();
        if (entry.external() != null) {
            var result = ExternalOverwrite.commit(player, entry.external(), bound, order);
            if (result == ResultCode.SUCCESS) {
                clamp.clampedTo = entry.external().clampedTo();
                operations.add(new OverwriteFxPayload.OperationFx(targetIndex, order.id(),
                        OverwriteFxPayload.AttributeDelta.NONE, List.of()));
                TwohVoice.overwrite(player, order.definition().voice(), entry.external().target());
            }
            return result;
        }
        if (entry.form() != null) return applyBlockForm(player, entry, targetIndex, operations, clamp);
        Check check = check(player, bound, order);
        if (check.code() != Code.OK) {
            return ResultCode.refused(check.code());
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
            return castWorldRule(player, order.worldRule(), bound.block(player), clamp);
        }
        if (bound.worldRestore() != null) {
            var cast = TwohWorldRules.restoreCast(player, bound.worldRestore().zone());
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
            if (definition == null || stand == null) return ResultCode.REFUSED_PROTECTED;
            if (check.cost() != entry.cost()) return ResultCode.PRICE_CHANGED;
            return applyDirect(player, targetIndex, operations, definition, DirectPlan.fullPayment(check, null,
                    () -> standFor(player) == stand && TwohTimeFlow.install(player, entry.order().timeFlow(), entry.timeFlowQuote())),
                    clamp);
        }
        var direct = definition == null || stand == null ? null : directPlan(player, stand, bound, definition, order, clamp);
        if (direct != null) {
            if (realmQuoteWorsened(entry.realmQuote(), direct.check().realmQuote())) return ResultCode.PRICE_CHANGED;
            clamp.tookOff = TwohItemOverwrite.takesOff(player, order, direct.parts());
            ResultCode code = applyDirect(player, targetIndex, operations, definition, direct, clamp,
                    clamp.tookOff ? OverwriteOperationDefinition.Voice.NONE : definition.voice());
            if (code == ResultCode.SUCCESS && !Double.isNaN(direct.clampedTo())) {
                clamp.clampedTo = direct.clampedTo();
            }
            return code;
        }
        if (definition != null && definition.handler() == Handler.FORM && object != null) {
            return applyItemForm(player, entry, targetIndex, operations, object, clamp);
        }
        var form = target != null && definition != null && definition.handler() == Handler.FORM
                ? TwohLivingForms.quote(player, target, definition, order) : null;
        var conversion = definition != null && definition.handler() == Handler.RESTORE_TRUTH
                ? conversion(player, bound, order) : null;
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
        if (realmQuoteWorsened(entry.realmQuote(), realm)) return ResultCode.PRICE_CHANGED;
        if (definition == null || NeoForge.EVENT_BUS.post(
                new RealityOverwriteEvent.Pre(player, definition.id(), target, check.cost())).isCanceled()) {
            return ResultCode.REFUSED_PROTECTED;
        }
        if (realm != null && !realm.equals(target == null
                ? RealmPricing.quote(player, null, definition.realmPrice(), order.permanent())
                : livingRealmQuote(player, target, definition, order))) {
            return ResultCode.PRICE_CHANGED;
        }
        if (definition.handler() == Handler.FIST_ERASE) {
            return switch (TwohFistErasure.start(player, order.holdSeconds())) {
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
            if (rechecked.cost() != check.cost()) return ResultCode.PRICE_CHANGED;
        }
        if (!TwohSoulEnergy.trySpend(player, check.cost())) {
            return ResultCode.NO_SOULS;
        }
        var returning = new ArrayList<Integer>();
        var direction = attributeDelta(target, order, definition);
        float healthBefore = target == null ? 0 : target.getHealth();
        float maxHealthBefore = target == null ? 0 : target.getMaxHealth();
        float heartsBefore = target == null ? 0 : LivingOverwriteHandlers.hearts(target);
        ConversionService.Outcome outcome = null;
        boolean changed;
        try {
            if (form != null && !order.answers().looksOnly()) {
                var formOrder = order;
                outcome = ConversionService.convert(player, target, form.result(),
                        TwohLivingForms.granted(player, target, definition, order, form.result()), check.cost(), form.realm(),
                        () -> TwohLivingForms.status(player, target, definition, formOrder, form.result()) == Code.OK);
            } else if (conversion != null) {
                outcome = ConversionService.restore(player, conversion.id(), () -> true);
            }
            changed = outcome != null ? outcome.success()
                    : form != null ? TwohLooks.write(player, target, definition, order, form)
                    : object != null ? ObjectErasure.apply(player, object, state(player).press.run(definition.id(), null, 0))
                    : erased != null ? DisplacedPlayers.restore(player, erased.id()) && !isAway(player, erased)
                    : record != null ? ReviveService.restore(player, record, returning, check.cost()) == ReviveService.Check.OK
                    : target != null && LivingOverwriteHandlers.applyRealmPriced(player, target, definition, order.option(),
                            order.magnitude(), order.record(), check.cost(), realm == null ? null : realm.binding().orElse(null),
                            order.holdSeconds());
        } catch (RuntimeException | LinkageError failure) {
            return brokenOff(player, definition.id(), check.cost(), failure);
        }
        if (!changed) {
            TwohSoulEnergy.add(player, check.cost());
            if (isAway(player, erased)) {
                OwnWrites.note(player, erased.id());
                return ResultCode.WAITS;
            }
            return outcome == null ? ResultCode.REFUSED : outcome.waits() ? ResultCode.WAITS : outcome.code();
        }
        long paid = check.cost();
        double share = target == null ? 1 : switch (definition.handler()) {
            case SET_HEALTH -> ValueOverwrites.healthWritten(target, healthBefore, order.magnitude());
            case HARM -> LivingOverwriteHandlers.harmWritten(target, heartsBefore, order.magnitude());
            default -> 1;
        };
        if (share < 1) {
            paid = (long) Math.ceil(paid * share);
            TwohSoulEnergy.add(player, check.cost() - paid);
            clamp.clampedTo = clamp.health = (double) target.getHealth();
        } else if (definition.handler() == Handler.HEAL && target != null) {
            double healed = Math.max(0, target.getHealth() - healthBefore);
            if (healed < TwohOverwriteView.healAsked(order, healthBefore, maxHealthBefore) - ValueOverwrites.HEALTH_TOLERANCE) {
                paid = Math.min(paid, TwohOverwriteView.healPrice(player, target, definition, order, healed,
                        healthBefore, maxHealthBefore, realm == null ? 1 : realm.factor()));
                TwohSoulEnergy.add(player, check.cost() - paid);
                clamp.clampedTo = healed;
                clamp.health = (double) target.getHealth();
            }
        }
        clamp.paid = paid;
        if (outcome != null) clamp.became = became(player, target, outcome);
        if (form != null && outcome != null && outcome.representation() != target) {
            FormWatch.watch(player, outcome.representation(), form.result(), paid);
            // whoever writes on himself is not bent
            if (target != player) clamp.stands = standing(player, outcome);
        }
        if (form != null && form.createdItem() != null) sendPicker(player);
        int journalLimit = TwohConfig.value(TwohConfig.REWIND_JOURNAL_MAX_ENTRIES);
        // Objects, forms, erased beings and revivals enter the journal where they are carried out.
        if (outcome == null && target != null && target.level() instanceof ServerLevel level) {
            TwohRewindJournal.recordEntity(level, target.getUUID(), journalLimit);
            if (definition.handler() == Handler.POSITION && order.option().equals("swap")) {
                TwohRewindJournal.recordEntity(player.serverLevel(), player.getUUID(), journalLimit);
            }
        }
        NeoForge.EVENT_BUS.post(new RealityOverwriteEvent.Post(player, definition.id(), target, paid));
        operations.add(new OverwriteFxPayload.OperationFx(targetIndex, definition.id(), direction, returning));
        TwohVoice.overwrite(player, definition.voice(), target);
        TwohPayloads.syncOverwrites(player);
        if (target instanceof ServerPlayer other && other != player) {
            TwohPayloads.syncOverwrites(other);
        }
        return ResultCode.SUCCESS;
    }

    /** What a being was turned into, as a picture names it: another body or a thing, or the cell of a block. Null for none. */
    private static @Nullable TargetDescriptor standing(ServerPlayer player, ConversionService.Outcome outcome) {
        if (outcome.representation() != null) return standing(outcome.representation());
        var cell = cellOf(player, outcome.recordId());
        return cell == null ? null : standing(cell);
    }

    /** A body or a thing, as a picture names it. */
    static TargetDescriptor standing(Entity body) {
        return new TargetDescriptor(TargetRef.NONE, body.getId(), Component.empty(), null);
    }

    /** The block in this cell, as a picture names it. */
    private static TargetDescriptor standing(BlockPos cell) {
        return new TargetDescriptor(TargetRef.NONE, -1, Component.empty(), cell);
    }

    /** The first cell of the block that the being of this form is; null where it is none. */
    private static @Nullable BlockPos cellOf(ServerPlayer player, UUID form) {
        return ConversionService.record(player.server, form).map(ConversionService.RecordView::cells)
                .filter(cells -> !cells.isEmpty()).map(List::getFirst).orElse(null);
    }

    /** Whether an erased player who was called back is offline and returns at his next login. */
    private static boolean isAway(ServerPlayer author, @Nullable DisplacedPlayers.Row erased) {
        var row = erased == null ? null : DisplacedPlayers.row(author.server, erased.id());
        return row != null && row.waiting();
    }

    /** What his target is from now on: another body, which has his mark, or what keeps its body; else null. */
    static @Nullable TwohOverwritePage.Became became(ServerPlayer player, @Nullable LivingEntity target,
            ConversionService.Outcome outcome) {
        if (outcome.representation() instanceof LivingEntity body) {
            return body != target && (OverwriteMarks.hasMark(player, body) || OverwriteMarks.carry(player, body))
                    ? TwohOverwritePage.Became.body(body) : null;
        }
        return outcome.recordId() != null ? TwohOverwritePage.Became.vessel(outcome.recordId()) : null;
    }

    /** It adds no operation to the picture: a rule is none, and one of the same id would be shown in its place. */
    private static ResultCode castWorldRule(ServerPlayer player, TwohWorldRuleOrder order, BlockPos center, ClampNote clamp) {
        var quote = order.quote(player, center);
        if (quote.status() != Code.OK) return refusedWrite(quote.status());
        var cast = order.cast(player, center);
        if (!cast.success()) return worldResult(cast);
        if (cast.clampedValue() != null) clamp.clampedTo = cast.clampedValue().doubleValue();
        return ResultCode.SUCCESS;
    }

    private static ResultCode worldResult(TwohWorldRules.CastResult cast) {
        if (cast.failure() == TwohWorldRules.Failure.NO_SOULS) return ResultCode.NO_SOULS;
        return cast.code() == Code.OK ? ResultCode.REFUSED_PROTECTED : refusedWrite(cast.code());
    }

    static ResultCode applyDirect(ServerPlayer player, int targetIndex,
            List<OverwriteFxPayload.OperationFx> operations, OverwriteOperationDefinition definition, DirectPlan plan,
            ClampNote note) {
        return applyDirect(player, targetIndex, operations, definition, plan, note, definition.voice());
    }

    private static ResultCode applyDirect(ServerPlayer player, int targetIndex,
            List<OverwriteFxPayload.OperationFx> operations, OverwriteOperationDefinition definition, DirectPlan plan,
            ClampNote note, OverwriteOperationDefinition.Voice voice) {
        if (plan.check().code() != Code.OK || plan.perform() == null) {
            note.refused = plan.check().refused();
            return itemFormResult(plan.check().code());
        }
        long cost = plan.check().cost();
        for (var part : plan.parts()) {
            if (NeoForge.EVENT_BUS.post(new RealityOverwriteEvent.Pre(player, part.id(), plan.target(), part.cost()))
                    .isCanceled()) {
                note.refused = part.id();
                return ResultCode.REFUSED_PROTECTED;
            }
        }
        if (plan.parts().isEmpty() && NeoForge.EVENT_BUS.post(
                new RealityOverwriteEvent.Pre(player, definition.id(), plan.target(), cost)).isCanceled()) {
            return ResultCode.REFUSED_PROTECTED;
        }
        if (!TwohSoulEnergy.trySpend(player, cost)) {
            return ResultCode.NO_SOULS;
        }
        long settled;
        try {
            settled = plan.perform().getAsLong();
        } catch (RuntimeException | LinkageError failure) {
            return brokenOff(player, definition.id(), cost, failure);
        }
        if (settled < 0) {
            TwohSoulEnergy.add(player, cost);
            return settled == UNSAFE_LANDING ? ResultCode.POSITION_UNSAFE
                    : settled == WAITS_FOR_THING ? ResultCode.WAITS
                    : settled == WAITS_FOR_PLACE ? ResultCode.OCCUPIED
                    : settled == UNDER_WAY ? ResultCode.RUNNING : ResultCode.REFUSED;
        }
        if (settled < cost) {
            TwohSoulEnergy.add(player, cost - settled);
        }
        note.paid = settled;
        for (var part : plan.parts()) {
            NeoForge.EVENT_BUS.post(new RealityOverwriteEvent.Post(player, part.id(), plan.target(), part.cost()));
        }
        if (plan.parts().isEmpty()) {
            NeoForge.EVENT_BUS.post(new RealityOverwriteEvent.Post(player, definition.id(), plan.target(), settled));
        }
        operations.add(new OverwriteFxPayload.OperationFx(targetIndex, definition.id(),
                OverwriteFxPayload.AttributeDelta.NONE, List.of()));
        TwohVoice.overwrite(player, voice, plan.target());
        TwohPayloads.syncOverwrites(player);
        return ResultCode.SUCCESS;
    }

    /** The form was prepared and its places were asked for permission as the write began; only the world is looked at again. */
    private static ResultCode applyBlockForm(ServerPlayer player, Entry entry, int targetIndex,
            List<OverwriteFxPayload.OperationFx> operations, ClampNote note) {
        var bound = entry.bound();
        var order = entry.order();
        var form = entry.form();
        long cost = entry.cost();
        if (NeoForge.EVENT_BUS.post(new RealityOverwriteEvent.Pre(player, order.id(), null, cost)).isCanceled()) {
            return ResultCode.REFUSED_PROTECTED;
        }
        var target = objectTarget(player, standFor(player), bound);
        if (target.code() != Code.OK) return itemFormResult(target.code());
        var realm = entry.realmQuote();
        if (!formRealm(player, target, order).equals(realm)) return ResultCode.PRICE_CHANGED;
        if (!TwohSoulEnergy.trySpend(player, cost)) return ResultCode.NO_SOULS;

        int seconds = formSeconds(order);
        var former = target.position() == null ? null : player.serverLevel().getBlockEntity(target.position());
        var run = state(player).press.run(order.id(), KindNames.of(order.result().block()), seconds, realm.binding());
        Code code = Code.OK;
        long paid = cost;
        try {
            if (form.area() == null) {
                code = form.plan().commit(player, target, run);
            } else {
                int changed = form.area().commit(player, run);
                paid = Math.min(cost, realm.of(form.area().price(player, changed, formTime(seconds))));
                if (changed == 0) code = Code.PROTECTED;
            }
        } catch (RuntimeException | LinkageError failure) {
            var broken = brokenOff(player, order.id(), cost, failure);
            // In an area any of the blocks it took the place of may have broken it off.
            if (form.area() == null && !FormTrials.isOf(failure, target.state() == null ? null : target.state().getBlock(), former)) {
                FormTrials.brokeOff(player.server, ConversionResult.block(form.plan().output().defaultBlockState()), failure.toString(), failure);
            }
            // A press makes no more than one block form, so its run holds nothing that was paid for.
            var done = form.reshaped();
            var blocks = run.breakOff();
            if (blocks != null) done.add(blocks);
            OwnWrites.takeBack(player, done);
            return broken;
        }
        if (code != Code.OK) paid = 0;
        if (paid < cost) TwohSoulEnergy.add(player, cost - paid);
        if (code != Code.OK) return itemFormResult(code);
        if (form.area() == null) {
            note.became = madeOf(player, bound, form.plan().position());
            // a being looks for its room itself; in the cell of the block before it the picture's target is the new one already
            var cell = form.plan().reshaped() == null ? form.plan().position() : cellOf(player, form.plan().reshaped());
            if (cell != null && !cell.equals(target.position())) note.stands = standing(cell);
        } else if (!objectTarget(player, standFor(player), bound).present()) {
            note.became = madeOf(player, bound, bound.object().selection().position());
        }
        note.paid = paid;
        NeoForge.EVENT_BUS.post(new RealityOverwriteEvent.Post(player, order.id(), null, paid));
        operations.add(new OverwriteFxPayload.OperationFx(targetIndex, order.id(),
                OverwriteFxPayload.AttributeDelta.NONE, List.of()));
        TwohVoice.overwrite(player, order.definition().voice(), null);
        sendPicker(player);
        return ResultCode.SUCCESS;
    }

    /** What stands in a cell he changed, seen from the side he aimed at. */
    private static TwohOverwritePage.Became madeOf(ServerPlayer player, Bound bound, BlockPos position) {
        return TwohOverwritePage.Became.thing(OverwriteTargetLock.on(player.serverLevel(), position,
                bound.object().selection().face(), standFor(player)));
    }

    private static ResultCode itemFormResult(Code code) {
        return ResultCode.refused(code);
    }

    private static ResultCode applyItemForm(ServerPlayer player, Entry entry, int targetIndex,
            List<OverwriteFxPayload.OperationFx> operations, OverwriteTargetLock.Resolution source, ClampNote note) {
        var form = prepareItemForm(player, source, entry.order(), entry.bound().kind());
        var plan = form.plan();
        if (plan == null) {
            return itemFormResult(form.code());
        }
        var realm = formRealm(player, source, entry.order());
        long cost = itemFormPrice(player, plan, realm);
        var definition = entry.order().definition();
        if (definition == null || NeoForge.EVENT_BUS.post(
                new RealityOverwriteEvent.Pre(player, definition.id(), null, cost)).isCanceled()) {
            return ResultCode.REFUSED_PROTECTED;
        }
        if (!realm.equals(formRealm(player, source, entry.order())) || itemFormPrice(player, plan, realm) != cost) {
            return ResultCode.PRICE_CHANGED;
        }
        if (!TwohSoulEnergy.trySpend(player, cost)) {
            return ResultCode.NO_SOULS;
        }
        var made = WriteRun.name(plan.item().getDefaultInstance().copyWithCount(plan.count()));
        TwohItemForms.Commit outcome;
        try {
            outcome = plan.commit(player, objectTarget(player, standFor(player), entry.bound()),
                    state(player).press.run(definition.id(), made, formSeconds(entry.order()), realm.binding()));
        } catch (RuntimeException | LinkageError failure) {
            return brokenOff(player, definition.id(), cost, failure);
        }
        if (outcome.code() != Code.OK || outcome.output() == null) {
            TwohSoulEnergy.add(player, cost);
            return itemFormResult(outcome.itemRefusal() == null ? outcome.code() : itemFormRefusal(outcome.itemRefusal()));
        }
        note.became = TwohOverwritePage.Became.thing(OverwriteTargetLock.on(outcome.output(), standFor(player)));
        note.stands = standing(outcome.output());
        NeoForge.EVENT_BUS.post(new RealityOverwriteEvent.Post(player, definition.id(), null, cost));
        operations.add(new OverwriteFxPayload.OperationFx(targetIndex, definition.id(),
                OverwriteFxPayload.AttributeDelta.NONE, List.of()));
        TwohVoice.overwrite(player, definition.voice(), null);
        sendPicker(player);
        return ResultCode.SUCCESS;
    }

    private static OverwriteFxPayload.AttributeDelta attributeDelta(@Nullable LivingEntity target,
            TwohOverwriteOrder order, OverwriteOperationDefinition definition) {
        double change = target == null || !AttributeWrites.handles(definition.handler()) ? 0
                : AttributeWrites.change(target, definition, order.option(), order.magnitude());
        return change > 0 ? OverwriteFxPayload.AttributeDelta.INCREASE
                : change < 0 ? OverwriteFxPayload.AttributeDelta.DECREASE : OverwriteFxPayload.AttributeDelta.NONE;
    }
}
