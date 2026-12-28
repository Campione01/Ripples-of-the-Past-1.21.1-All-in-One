package rotp.addons.twoh;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.BiFunction;

import net.minecraft.SharedConstants;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import org.jetbrains.annotations.Nullable;
import rotp.addons.twoh.net.OverwriteArmedPayload;
import rotp.addons.twoh.net.OverwriteChargeV2Payload;
import rotp.addons.twoh.net.OverwriteClientPayloads;
import rotp.addons.twoh.net.OverwriteCellPayloads;
import rotp.addons.twoh.net.OverwriteQuotes;
import rotp.addons.twoh.net.OverwriteZoneStopPayload;
import rotp.addons.twoh.net.RaceOverwritePayloads;
import rotp.addons.twoh.net.TouchMarksV2Payload;
import rotp.addons.twoh.net.TouchPress;
import rotp.addons.twoh.net.OverwriteWire.*;
import rotp.addons.twoh.overwrite.*;
import rotp.addons.twoh.overwrite.FormTrials;
import rotp.addons.twoh.overwrite.OverwriteAvailability.Code;
import rotp.addons.twoh.overwrite.OverwriteOperationDefinition.Handler;
import rotp.addons.twoh.overwrite.OverwriteTargetLock;
import rotp.addons.twoh.overwrite.block.BlockOverwrites;
import rotp.addons.twoh.overwrite.conversion.ConversionService;
import rotp.addons.twoh.overwrite.conversion.ConversionService.RecordView;
import rotp.addons.twoh.overwrite.limits.CorpseLimitsPayload;
import rotp.addons.twoh.overwrite.revive.ReviveRecords;
import rotp.addons.twoh.overwrite.revive.ReviveService;
import rotp.addons.twoh.overwrite.stand.StandOverwriteMarks;
import rotp.addons.twoh.overwrite.stand.StandOverwriteMarks.Key;
import rotp.addons.twoh.overwrite.undo.StateWrites;
import rotp.addons.twoh.timeflow.TimeFlowPayloads;
import rotp.addons.twoh.timeflow.TwohTimeFlow;
import rotp.addons.twoh.worldrules.TwohWorldRules;
import rotp.addons.twoh.worldrules.WorldRuleDefinition.Scope;
import rotp.core.api.entity.TargetContacts;
import rotp.core.impl.stands._entitybase.StandMeleeReach;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.subsystems.target.StandPrecisionRay;
import rotp.core.subsystems.target.ActionTarget;

import static rotp.addons.twoh.net.OverwriteWire.PRESET_SLOTS;

import static rotp.addons.twoh.TwohOverwriteCharges.*;
import static rotp.addons.twoh.TwohOverwriteChecks.*;
import static rotp.addons.twoh.TwohOverwritePlans.*;
import static rotp.addons.twoh.TwohOverwriteRuntime.*;

/** Resolves touches, marks and page targets and keeps each reader in sync with TwohOverwriteRuntime. */
final class TwohOverwriteSession {
    /** What the server takes of each kind of request from one player within a second; his client keeps to it as well. */
    static final int ACCEPTED_PER_SECOND = 10;

    static void syncRecords(ServerPlayer player) {
        TwohPayloads.syncOverwrites(player);
        var data = USERS.get(player);
        if (data != null && data.session != null && data.session.alive(player)) {
            TwohPayloads.send(player, data.session.update(player, data));
        }
    }

    /**
     * What this press meets, within the fist's reach: what stood before it on his own screen, or what stands before it here
     * when that is not there any more or he named nothing.
     */
    static @Nullable OverwriteReach.Target fistHit(ServerPlayer player, StandEntity stand, @Nullable TouchPress.Met met) {
        var named = met == null ? null : OverwriteReach.named(player, stand, met);
        if (named != null) return named;
        var hit = OverwriteReach.contact(player.serverLevel(), player, stand);
        return hit != null && OverwriteReach.withinFist(player, stand, entityOf(player, hit), hit) ? hit : null;
    }

    static @Nullable Entity entityOf(ServerPlayer player, OverwriteReach.Target hit) {
        return hit.entity() == null ? null : player.serverLevel().getEntity(hit.entity());
    }

    /** Null for a Stand and for a thing, as an armour stand is one. */
    static @Nullable LivingEntity beingOf(@Nullable Entity met) {
        return met instanceof LivingEntity living && !(met instanceof StandEntity) && !OverwriteReach.isObject(met) ? living : null;
    }

    /** On whom a write goes when the fist meets this: a Stand's user, or the being itself. Null for a thing. */
    private static @Nullable LivingEntity ownerOf(@Nullable Entity met) {
        return met instanceof StandEntity stand ? stand.getUser() : beingOf(met);
    }

    static boolean mayTouch(ServerPlayer player, OverwriteReach.Target hit) {
        var owner = ownerOf(entityOf(player, hit));
        return owner == null || OverwriteMarks.canContact(player, owner);
    }

    static void markTouched(ServerPlayer player, OverwriteReach.Target hit) {
        var entity = entityOf(player, hit);
        var owner = ownerOf(entity);
        if (owner == null) return;
        // the marks preference is for ordinary hits: the touch always marks (decision 6)
        OverwriteMarks.contact(player, owner, hit.hit());
        if (entity instanceof StandEntity manifestation) StandOverwriteMarks.contact(player, manifestation);
    }

    /** What the order is written on when the fist has met this. It marks nobody. */
    static Bound fistBound(ServerPlayer player, TwohOverwriteOrder order, OverwriteReach.Target hit) {
        var entity = entityOf(player, hit);
        var owner = ownerOf(entity);
        if (owner == null) {
            return Bound.touchedObject(order.mode() == TargetMode.CROSSHAIR_FRONT ? TargetKind.CROSSHAIR_FRONT : TargetKind.CROSSHAIR,
                    OverwriteTargetLock.fromTouch(player.serverLevel(), hit));
        }
        var definition = order.definition();
        if (definition != null && (standOperation(definition.handler()) != null
                || definition.handler() == Handler.EXTERNAL && definition.targets().contains(OverwriteOperationDefinition.Target.STAND))
                && entity instanceof StandEntity manifestation) {
            return new Bound(TargetKind.STAND, owner.getUUID(), true, null, false, null,
                    new Key(owner.getUUID(), manifestation.getStandType()), null, hit.hit());
        }
        return new Bound(TargetKind.CROSSHAIR, owner.getUUID(), true, null, false,
                null, null, null, hit.hit());
    }

    /** Whom a revival is prepared for instead of bringing back the dead: the living one he aims at. */
    static @Nullable LivingEntity registrable(ServerPlayer player, StandEntity stand, TwohOverwriteOrder order,
            @Nullable TouchPress.Met met) {
        if (order.mode() != TargetMode.LATEST_DEAD || order.definition() == null
                || order.definition().handler() != Handler.REVIVE) return null;
        var named = met == null ? null : OverwriteReach.named(player, stand, met);
        var touched = named == null ? null : ownerOf(entityOf(player, named));
        if (touched != null) return touched;
        return aimedContact(player, stand, stand.getMaxRange(), true).getMainEntity() instanceof LivingEntity living ? living : null;
    }

    private static @Nullable LivingEntity aimedLiving(ServerPlayer player, StandEntity stand, boolean markDistance) {
        double reach = markDistance ? stand.getMaxRange() : StandMeleeReach.baseReach(stand, player);
        Entity aimed = aimedContact(player, stand, reach, false).getMainEntity();
        return aimed instanceof LivingEntity target && OverwriteMarks.canContact(player, target) ? target : null;
    }

    private static ActionTarget aimedContact(ServerPlayer player, StandEntity stand, double reach, boolean allies) {
        LivingEntity eye = stand.aimsWithoutUser() ? stand : player;
        return StandPrecisionRay.crosshair(eye, stand, reach, allies, true,
                entity -> TargetContacts.owner(entity) instanceof LivingEntity living && living != stand && living != player
                        && living.isAlive() && !living.isSpectator());
    }

    /** Whether one whom the fist has met is still near enough for the write of that press. */
    static boolean inReach(ServerPlayer player, StandEntity stand, LivingEntity target) {
        return OverwriteReach.reachesBody(player, stand, target, OverwriteReach.SLOW_LINE_BLOCKS);
    }

    /** {@link #inReach} for a write from the page. While his Stand is away nothing is written: a press calls it, and is checked then. */
    static Code touchReach(ServerPlayer player, LivingEntity target) {
        var stand = standFor(player);
        return stand == null || inReach(player, stand, target) ? Code.OK : Code.OUT_OF_REACH;
    }

    static @Nullable TwohOverwritePage alivePage(ServerPlayer player) {
        var data = USERS.get(player);
        return data == null || data.session == null || !data.session.alive(player) ? null : data.session;
    }

    /** The half of {@link OverwriteMarks#pageReach} that asks the open page, for one on whom he has no mark. */
    static Code heldReach(ServerPlayer player, LivingEntity target) {
        var page = alivePage(player);
        return page == null || page.held(player, target.getUUID()) != target ? Code.TARGET_LOST : touchReach(player, target);
    }

    /** Whether the last positions of this one are kept: he bears a mark, or an open page still stands at him without it. */
    static boolean keepsPositions(LivingEntity target) {
        if (OverwriteMarks.hasPositionHistoryMark(target)) return true;
        for (var user : USERS.entrySet()) {
            var page = user.getValue().session;
            if (page != null && page.alive(user.getKey()) && page.holds(user.getKey(), target.getUUID())) return true;
        }
        return false;
    }

    /**
     * Whom the key alone would touch now, marked as it does it; nothing else comes of it.
     *
     * @return null for nobody, of which nothing is said: what he pressed for comes all the same
     */
    static @Nullable LivingEntity touchedByTheWay(ServerPlayer player, StandEntity stand) {
        if (speaking(player) || silenced(player) || !TwohOverwriteInputs.canTouch(player)) return null;
        var hit = fistHit(player, stand, null);
        var owner = hit == null ? null : ownerOf(entityOf(player, hit));
        if (owner == null || !mayTouch(player, hit)) return null;
        markTouched(player, hit);
        return owner;
    }

    /** @param touched whom he has touched with the press that opens it, and on whom it opens; null for nobody */
    static boolean openSyncedPage(ServerPlayer player, @Nullable LivingEntity touched) {
        var stand = standFor(player);
        if (stand == null) {
            return false;
        }
        UserState data = state(player);
        var object = touched != null ? null : OverwriteTargetLock.capture(player.serverLevel(), player, stand);
        LivingEntity aimed = touched != null || object != null ? touched : aimedLiving(player, stand, true);
        data.aimedFlow = null;
        // the book is before him now: what an earlier press still meets does not take its place
        data.awaitedTouch = TouchPress.NO_FACTS;
        data.session = new TwohOverwritePage(player, aimed, object, TouchPress.NO_FACTS);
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

    /** He looks into a chest, a body or his own bag, or away from it. */
    static void watchCells(ServerPlayer player, OverwriteCellPayloads.Watch request) {
        // His client asks for this once, on whatever page: a look that is refused stays bad input.
        if (!acceptQuestion(player) || !onPage(player, request.nonce())) return;
        var data = state(player);
        data.session.cells().watch(request.holder());
        syncCells(player, data);
    }

    static void syncCells(ServerPlayer player, UserState data) {
        var news = data.session.cells().news(player, data.session);
        if (news != null) TwohPayloads.send(player, news);
    }

    static void sendOpenPage(ServerPlayer player, UserState data) {
        // What has not been tried yet would be missing in his lists.
        FormTrials.finish(player.server);
        syncCorpseLimits(player, data);
        var page = data.session.openPaged(player, data);
        if (data.session.isWhole()) {
            sendBook(player, data, page);
            return;
        }
        // words beside a target are there at once, on a slow line too: what only the book reads waits for pageRest
        TwohPayloads.send(player, page);
        syncCells(player, data);
        if (!ItemCreation.picker(player).equals(data.lastPicker)) sendPicker(player);
    }

    /** {@code page}: a page that has everything, or what has made it so; with it goes what the book reads beside it. */
    private static void sendBook(ServerPlayer player, UserState data, CustomPacketPayload page) {
        TwohOvertimePreferences.syncCurrent(player);
        TwohPayloads.send(player, page);
        syncCells(player, data);
        syncTimeFlow(player, data, null);
        syncArmed(player);
        sendPicker(player);
    }

    /** The words beside a target turn into the book, or a grid opens on them: the page gets what it has left out, once. */
    static void pageRest(ServerPlayer player) {
        var data = state(player);
        if (!available(player) || data.session == null || !data.session.alive(player)) return;
        var rest = data.session.rest(player, data);
        if (rest != null) sendBook(player, data, rest);
    }

    static void sendPicker(ServerPlayer player) {
        var picker = ItemCreation.picker(player);
        state(player).lastPicker = picker;
        TwohPayloads.send(player, picker);
    }

    static void worldCatalogueChanged(ServerPlayer player) {
        if (!available(player)) return;
        var data = state(player);
        if (data.session == null) return;
        if (data.session.alive(player)) {
            TwohPayloads.send(player, data.session.update(player, data));
        } else {
            boolean book = data.session.touch() == TouchPress.NO_FACTS;
            data.session = null;
            // what he touched may be out of his reach by now, and he did not ask for the book
            if (book) openSyncedPage(player, null);
        }
    }

    static boolean acceptRequest(ServerPlayer player) {
        return canOverwrite(player) && withinRequestLimit(player);
    }

    private static boolean withinRequestLimit(ServerPlayer player) {
        return accept(player, state(player).acceptedRequests);
    }

    /** Whether one more fits into this second of the player's; {@code accepted} holds the game times of those that did. */
    static boolean accept(ServerPlayer player, ArrayDeque<Long> accepted) {
        long now = player.serverLevel().getGameTime();
        while (!accepted.isEmpty() && now - accepted.getFirst() >= SharedConstants.TICKS_PER_SECOND) {
            accepted.removeFirst();
        }
        if (accepted.size() >= ACCEPTED_PER_SECOND) return false;
        accepted.addLast(now);
        return true;
    }

    static boolean acceptRequest(ServerPlayer player, SessionNonce nonce) {
        return acceptRequest(player) && onPage(player, nonce);
    }

    /**
     * Whether this press writes. One that left before the page was renewed names the page before: nothing of it is
     * written, and each of its rows says what is against it now, else that he may try again.
     */
    static boolean acceptWrite(ServerPlayer player, OverwriteClientPayloads.Arm press) {
        boolean batch = !press.markRows().isEmpty();
        var rows = batch ? press.markRows().stream().map(row -> new TargetRef(TargetKind.MARK, row)).toList()
                : List.of(press.target());
        var operation = press.operation().withQuoteId(null);
        return acceptWrite(player, press.nonce(), rows, batch, operation.operationIndex(),
                (page, row) -> press.worldRule() != null ? Code.OK : previewSelection(player, page,
                        new OverwriteQuotes.Selection(row, operation, press.itemEdit())).code());
    }

    /** The same for a change of race; its tab asks for the price anew by itself. */
    static boolean acceptWrite(ServerPlayer player, RaceOverwritePayloads.Request press) {
        return acceptWrite(player, press.nonce(), List.of(press.target()), false, -1, (page, row) -> Code.OK);
    }

    private static boolean acceptWrite(ServerPlayer player, SessionNonce nonce, List<TargetRef> rows, boolean batch,
            int operation, BiFunction<TwohOverwritePage, TargetRef, Code> against) {
        if (!acceptRequest(player)) return false;
        var data = state(player);
        var page = data.session;
        if (page == null || !page.renews(nonce) || !page.alive(player)) return onPage(player, nonce);
        var entries = new ArrayList<ChargeEntry>();
        var results = new ArrayList<ChargeResult>();
        for (var row : rows) {
            var now = page.now(row);
            var bound = page.resolve(now);
            var target = bound == null || bound.plainWorld() ? new TargetDescriptor(now, -1, Component.empty(), null)
                    : TwohOverwriteView.descriptor(player, data, bound);
            Code code = bound != null ? against.apply(page, now) : now.equals(TargetRef.NONE) ? Code.OK : Code.TARGET_LOST;
            entries.add(new ChargeEntry(operation, 0, target));
            results.add(new ChargeResult(target, code == Code.OK ? ResultCode.TRY_AGAIN : refusedWrite(code), null));
        }
        TwohPayloads.send(player, new OverwriteChargeV2Payload(ChargePhase.END, batch, entries, 0, 0, 0, true, List.of(),
                results));
        TwohPayloads.send(player, page.update(player, data));
        return false;
    }

    /** A request that asks for a price or a list and changes nothing. */
    static boolean acceptQuestion(ServerPlayer player) {
        return canOverwrite(player) && accept(player, state(player).acceptedQuestions);
    }

    /**
     * Whether this question is answered. One that left before the page was renewed names the page before, as the prices do
     * that the book asks for right after a change of form. That is no bad input: his client asks again under the new number.
     */
    static boolean acceptQuestion(ServerPlayer player, SessionNonce nonce) {
        if (!acceptQuestion(player)) return false;
        var page = state(player).session;
        return (page == null || !page.renews(nonce)) && onPage(player, nonce);
    }

    private static boolean onPage(ServerPlayer player, SessionNonce nonce) {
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
        if (request.purpose() != TimeFlowPayloads.Purpose.PREVIEW) callStand(player);
        var selection = TwohTimeFlow.select(player, request.spec());
        var quote = standFor(player) == null
                ? new TwohTimeFlow.Quote(Code.DISABLED, 0) : TwohTimeFlow.quote(player, selection);
        boolean ok = quote.code() == Code.OK;
        boolean taken = switch (request.purpose()) {
            case PREVIEW -> false;
            case WRITE -> speak(player, selection, request.shownSouls());
            case AIM -> {
                boolean aimable = ok && data.charge == null && request.spec().scope() == Scope.AREA;
                if (aimable) data.aimedFlow = request.spec();
                yield aimable;
            }
        };
        syncTimeFlow(player, data, new TimeFlowPayloads.Reply(request.revision(), taken, request.spec(), quote.code(),
                ok ? quote.souls() : 0));
    }

    static boolean stopTimeFlow(ServerPlayer player, TimeFlowPayloads.Stop request) {
        UserState data = state(player);
        if (data.session == null || !data.session.matches(player, request.nonce())
                || !available(player) || !TwohTimeFlow.stop(player, request.field())) return false;
        OverwriteLog.undone(OverwriteLog.name(player), "time flow " + request.field());
        TwohWriteFx.undone(player, player);
        syncTimeFlow(player, data, null);
        return true;
    }

    static void syncTimeFlow(ServerPlayer player) {
        syncTimeFlow(player, state(player), null);
    }

    static void syncTimeFlow(ServerPlayer player, UserState data, @Nullable TimeFlowPayloads.Reply reply) {
        var page = data.session;
        var nonce = page == null || !page.alive(player) ? null : page.nonce();
        data.timeFlowEdits.retain(nonce, player.serverLevel().getGameTime());
        var view = new TimeFlowPayloads.State(nonce, TwohTimeFlow.limits(player), data.aimedFlow, null,
                TwohTimeFlow.rows(player));
        if (reply != null || !view.equals(data.lastTimeFlow)) {
            TwohPayloads.sendTimeFlow(player, reply == null ? view
                    : new TimeFlowPayloads.State(nonce, view.limits(), view.aimed(), reply, view.fields()));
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

    static void queryPast(ServerPlayer player, rotp.addons.twoh.net.PastPayloads.Query request) {
        var page = state(player).session;
        if (page == null || !page.matches(player, request.nonce())) return;
        var bound = page.resolve(request.target());
        boolean lives = bound != null && (bound.kind() == TargetKind.SELF || bound.kind() == TargetKind.MARK);
        TwohPayloads.send(player, TwohPastView.of(player, page, lives ? living(player, bound) : null, request));
    }

    static void setHold(ServerPlayer player, OverwriteClientPayloads.SetHold request) {
        if (!acceptRequest(player, request.nonce())) return;
        if (request.holdSeconds() < 0 || !TwohOvertimePreferences.supportsHold(request.key())) {
            badRequest(player);
            return;
        }
        TwohOvertimePreferences.setHold(player, request.key(), request.holdSeconds());
    }

    static boolean validHold(OverwriteClientPayloads.Arm request) {
        if (request.holdSeconds() == 0) return true;
        if (request.holdSeconds() < 0) return false;
        if (request.worldRule() != null) return request.worldRule().form() == RuleForm.MAINTAINED;
        var definition = OverwriteDefinitions.current().operation(request.operation().operationIndex());
        return definition != null && definition.timed()
                && request.operation().recordIndex() == -1 && request.itemEdit() == null;
    }

    static boolean stopWorldRule(ServerPlayer player, OverwriteZoneStopPayload request) {
        var data = state(player);
        var page = data.session;
        if (page == null || !page.matches(player, request.nonce())
                || !TwohWorldRules.stop(player, request.zoneId())) return false;
        OverwriteLog.undone(OverwriteLog.name(player), "world rule " + request.zoneId());
        TwohWriteFx.undone(player, player);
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

    static boolean modeFits(TwohOverwriteOrder order) {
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
                syncOpenPage(player);
            }
            return;
        }
        if (bound.kind() == TargetKind.MARK && bound.identity() != null) {
            OverwriteMarks.forget(player, bound.identity());
        }
        else if (bound.kind() == TargetKind.DEAD && bound.identity() != null) {
            var records = ReviveRecords.get(player.server);
            if (records.findDead(player.getUUID(), bound.identity()) != null) {
                records.forgetDead(bound.identity());
            }
        }
        syncArmed(player);
    }

    static void pick(ServerPlayer player, OverwriteClientPayloads.PresetPick request) {
        var data = state(player);
        if (request.slot() == -1) {
            TwohOverwriteOrder.clearSelection(player);
            syncArmed(player);
            return;
        }
        var preset = TwohOverwriteOrder.preset(player, request.slot());
        if (preset == null) {
            tellEmptySlot(player);
            syncArmed(player);
            return;
        }
        Code usable = preset.worldRule() != null ? check(player, WORLD, preset).code()
                : preset.definition() == null ? Code.WRONG_TARGET : OverwriteAvailability.checkEnabled(
                        preset.definition(), TwohOverwriteView.rules(), preset.magnitude());
        if (usable != Code.OK) {
            refuse(player, TargetRef.NONE, preset.wire(-1).operationIndex(), usable);
            return;
        }
        TwohOverwriteOrder.select(player, preset, request.slot());
        syncArmed(player);
    }

    static void tellEmptySlot(ServerPlayer player) {
        player.displayClientMessage(Component.translatable("message.rotp_twoh.quick.empty"), true);
    }

    static void close(ServerPlayer player, OverwriteClientPayloads.PageClose request) {
        if (!available(player) || !withinRequestLimit(player)) return;
        UserState data = state(player);
        if (data.session != null && data.session.matches(player, request.nonce())) {
            data.session = null;
            syncTimeFlow(player, data, null);
        }
    }

    static @Nullable UUID resolveRecord(ServerPlayer player, @Nullable Bound binding, int index) {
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
            var page = state(player).session;
            if (object.position() != null) {
                UUID record = page == null ? null : page.blockRestoreId(object.position(), index);
                var form = OwnWrites.form(player, object);
                if (form != null && form.id().equals(record)) return record;
                return BlockOverwrites.restorable(player, object.position()).stream().anyMatch(write -> write.id().equals(record))
                        || TwohCells.written(player, object.position()).stream().anyMatch(write -> write.id().equals(record))
                        || StateWrites.on(player.serverLevel(), object.position(), player.getUUID()).stream()
                                .anyMatch(write -> write.id().equals(record)) ? record : null;
            }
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
        return binding.kind() == TargetKind.MARK && binding.identity() != null
                ? DisplacedPlayers.rows(player).stream().filter(row -> row.id().equals(binding.identity())).findFirst().orElse(null)
                : null;
    }

    static @Nullable RecordView conversionVessel(ServerPlayer player, Bound binding) {
        if (binding.kind() != TargetKind.DEAD || binding.identity() == null) return null;
        return ConversionService.record(player.server, binding.identity())
                .filter(record -> TwohOverwriteView.conversionMatchesVessel(player, record)).orElse(null);
    }

    static @Nullable RecordView livingConversion(ServerPlayer player, LivingEntity target, TwohOverwriteOrder order) {
        if (order.record() == null || order.definition() == null || order.definition().handler() != Handler.RESTORE_TRUTH) {
            return null;
        }
        return ConversionService.record(player.server, order.record())
                .filter(record -> record.active() && record.author().equals(player.getUUID())
                        && TwohOverwriteView.conversionMatchesLiving(target, record)).orElse(null);
    }

    /** The being in another form that this undo is for: one that walks, one that is a block or a thing, or one that has a row. */
    static @Nullable RecordView conversion(ServerPlayer player, Bound binding, TwohOverwriteOrder order) {
        if (binding.object() != null) {
            if (order.record() == null || order.definition() == null || order.definition().handler() != Handler.RESTORE_TRUTH) {
                return null;
            }
            return ConversionService.record(player.server, order.record())
                    .filter(record -> record.active() && record.author().equals(player.getUUID())).orElse(null);
        }
        var target = living(player, binding);
        return target == null ? conversionVessel(player, binding) : livingConversion(player, target, order);
    }

    /** Whether the block or thing before him is himself, or this gives him his own form back. */
    static boolean isOnHisOwnForm(ServerPlayer player, Bound binding, TwohOverwriteOrder order) {
        var form = TwohSelfOverwrites.takesBack(order) ? conversion(player, binding, order) : null;
        if (form == null && binding.kind() == TargetKind.CROSSHAIR && binding.object() != null) {
            form = ObjectErasure.being(player.serverLevel(), objectTarget(player, standFor(player), binding)).orElse(null);
        }
        return form != null && form.subject().equals(player.getUUID());
    }

    /** Whom the write brings to its place when he is not there yet: erased, in a vessel or a form, or gone from the level. */
    static @Nullable UUID returning(ServerPlayer player, Entry entry) {
        var bound = entry.bound();
        var erased = displaced(player, bound);
        if (erased != null) return erased.targetId();
        var form = conversion(player, bound, entry.order());
        return form != null ? form.subject() : bound.identity();
    }

    static void registerRevive(ServerPlayer player, LivingEntity target, TwohOverwriteOrder order) {
        var code = reviveEnabled(player, order);
        if (code == Code.OK) code = TwohOverwriteView.reviveStatus(ReviveService.registerRevive(player, target));
        if (code == Code.OK) return;
        var descriptor = new TargetDescriptor(new TargetRef(TargetKind.CROSSHAIR, -1), target.getId(), target.getDisplayName(), null);
        var refusal = new ChargeResult(descriptor, refusedWrite(code), null);
        // The client needs the operation to name the missing part, even for free registration.
        var entry = new ChargeEntry(order.wire(-1).operationIndex(), 0, descriptor);
        TwohPayloads.send(player, new OverwriteChargeV2Payload(ChargePhase.END, false, List.of(entry), 0, 0, 0,
                false, List.of(), List.of(refusal)));
    }

    /** The record of whom his quick write that revives would bring back now; null when no slot holds one or nobody can be. */
    static @Nullable UUID revivedBySlot(ServerPlayer player) {
        for (int slot = 0; slot < PRESET_SLOTS; slot++) {
            var order = TwohOverwriteOrder.preset(player, slot);
            if (order == null || order.mode() != TargetMode.LATEST_DEAD) continue;
            var fallen = quickTarget(player, order);
            return fallen == null ? null : fallen.identity();
        }
        return null;
    }

    static @Nullable Bound quickTarget(ServerPlayer player, TwohOverwriteOrder order) {
        return switch (order.mode()) {
            case SELF -> new Bound(TargetKind.SELF, null, false);
            case HELD_MAIN -> new Bound(TargetKind.HELD_MAIN, null, false);
            case HELD_OFF -> new Bound(TargetKind.HELD_OFF, null, false);
            case LATEST_DEAD -> {
                Bound blocked = null;
                for (var death : ReviveRecords.get(player.server).deadFor(player.getUUID())) {
                    var status = ReviveService.check(player, death);
                    if (status == ReviveService.Check.OK) yield new Bound(TargetKind.DEAD, death.id(), false);
                    if (blocked == null && (status == ReviveService.Check.CORPSE_PART_REQUIRED
                            || status == ReviveService.Check.CORPSE_ALL_NINE_REQUIRED)) {
                        blocked = new Bound(TargetKind.DEAD, death.id(), false);
                    }
                }
                // Only when none can be revived, let the normal write check explain the missing parts.
                yield blocked;
            }
            default -> null;
        };
    }

    static void syncOpenPage(ServerPlayer player) {
        var state = USERS.get(player);
        if (state == null) return;
        if (state.session != null && state.session.alive(player)) {
            TwohPayloads.send(player, state.session.update(player, state));
        }
    }

    static void syncArmed(ServerPlayer player) {
        syncArmed(player, List.of());
    }

    static void syncArmed(ServerPlayer player, List<ArmSkip> skipped) {
        syncArmed(player, skipped, null);
    }

    static void syncArmed(ServerPlayer player, List<ArmSkip> skipped, @Nullable List<Preset> presets) {
        var armed = TwohOverwriteOrder.armed(player);
        long price = worldPrice(player, armed);
        state(player).toldPrice = price;
        TwohPayloads.send(player, new OverwriteArmedPayload(armed == null ? null : armed.wire(-1),
                TwohOverwriteOrder.selectedSlot(player), price, skipped,
                armed == null ? 0 : armed.holdSeconds(), presets));
    }

    static void setMarksEnabled(ServerPlayer player, boolean enabled) {
        if (TwohOvertimePreferences.get(player).marksEnabled() != enabled) {
            TwohOvertimePreferences.setMarksEnabled(player, enabled);
            TwohPayloads.send(player, new TouchMarksV2Payload(List.of(), List.of(), false,
                    TwohOvertimePreferences.get(player).marksEnabled()));
        }
    }

    static void syncMarks(ServerPlayer player, OverwriteMarks.MarksChange change) {
        var data = state(player);
        var removed = new ArrayList<Integer>();
        var updates = new ArrayList<TouchMarksV2Payload.Mark>();
        for (UUID identity : change.removed()) {
            var old = data.sentMarks.remove(identity);
            if (old != null) {
                removed.add(old.entityId());
            }
            if (data.session != null) data.session.markEnded(player, identity);
        }
        for (var mark : change.added()) {
            var target = OverwriteMarks.resolve(player, mark);
            if (target != null) {
                updateMark(data, mark, target.getId(), updates, removed);
            } else if (OverwriteMarks.isTrace(player, mark.targetId())) {
                var previous = data.sentMarks.remove(mark.targetId());
                if (previous != null) removed.add(previous.entityId());
            }
        }
        sendMarkChange(player, updates, removed);
        if (change.invalidated()) worldCatalogueChanged(player);
    }

    static void syncMarks(ServerPlayer player) {
        var data = state(player);
        var updates = new ArrayList<TouchMarksV2Payload.Mark>();
        var removed = new ArrayList<Integer>();
        for (var mark : OverwriteMarks.marks(player)) {
            var target = OverwriteMarks.resolve(player, mark);
            if (target != null) {
                updateMark(data, mark, target.getId(), updates, removed);
            }
        }
        sendMarkChange(player, updates, removed);
    }

    private static void updateMark(UserState data, OverwriteMarks.Mark mark, int entityId,
            List<TouchMarksV2Payload.Mark> updates, List<Integer> removals) {
        var payload = new TouchMarksV2Payload.Mark(entityId, false, false, mark.expiresAt());
        var old = data.sentMarks.put(mark.targetId(), payload);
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

    static void resetMarks(ServerPlayer player) {
        var data = USERS.get(player);
        if (data != null) {
            data.sentMarks.clear();
        }
        TwohPayloads.send(player, new TouchMarksV2Payload(List.of(), List.of(), true,
                TwohOvertimePreferences.get(player).marksEnabled()));
    }

    static void syncCorpseLimits(ServerPlayer player, UserState data) {
        var limits = CorpseLimitsPayload.forPlayer(player);
        if (!limits.equals(data.lastCorpseLimits)) {
            data.lastCorpseLimits = limits;
            TwohPayloads.send(player, limits);
        }
    }
}
