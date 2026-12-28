package rotp.addons.twoh;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.mojang.logging.LogUtils;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.ItemStack;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import org.jetbrains.annotations.Nullable;
import rotp.addons.twoh.net.OverwriteChargeV2Payload;
import rotp.addons.twoh.net.OverwriteClientPayloads;
import rotp.addons.twoh.net.OverwriteQuotes;
import rotp.addons.twoh.net.SlotPricesPayload;
import rotp.addons.twoh.net.OverwriteWire.*;
import rotp.addons.twoh.overwrite.*;
import rotp.addons.twoh.overwrite.OverwriteAvailability.Code;
import rotp.addons.twoh.overwrite.OverwriteOperationDefinition.Handler;
import rotp.addons.twoh.overwrite.OverwriteTargetLock;
import rotp.addons.twoh.overwrite.conversion.ConversionService;
import rotp.addons.twoh.overwrite.conversion.ConversionService.RecordView;
import rotp.addons.twoh.overwrite.conversion.FormTable;
import rotp.addons.twoh.overwrite.individualtime.IndividualTimePolicy;
import rotp.addons.twoh.overwrite.limits.TwohCorpseLimits;
import rotp.addons.twoh.overwrite.limits.TwohCorpseLimits.FormTarget;
import rotp.addons.twoh.realm.RealmPricing;
import rotp.addons.twoh.overwrite.stand.StandOverwrites;
import rotp.addons.twoh.overwrite.undo.Contents;
import rotp.addons.twoh.overwrite.worldeffects.WorldEffectOverwrites;
import rotp.addons.twoh.timeflow.TwohTimeFlow;
import rotp.addons.twoh.worldrules.TwohWorldRules;
import rotp.core.api.overwrite.OperationSchema.Label;
import rotp.core.powersystem.standpower.entity.StandEntity;

import static rotp.addons.twoh.net.OverwriteWire.PRESET_SLOTS;

import static rotp.addons.twoh.TwohOverwriteCharges.*;
import static rotp.addons.twoh.TwohOverwritePlans.*;
import static rotp.addons.twoh.TwohOverwriteRuntime.*;
import static rotp.addons.twoh.TwohOverwriteSession.*;
import static rotp.addons.twoh.TwohOverwriteWrites.*;

/** Prices page selections and checks whether TwohOverwriteWrites may carry them out. */
final class TwohOverwriteChecks {
    static void quoteOperations(ServerPlayer player, rotp.addons.twoh.net.OverwriteQuotes.Request request) {
        var page = state(player).session;
        // Admission already extended the idle expiry. A heartbeat does not need a quote reply.
        if (page == null || !page.matches(player, request.nonce()) || request.selections().isEmpty()) return;
        // The page asks for one area at a time; the price of each is the price of all it takes.
        for (var selection : request.selections()) {
            if (asksArea(selection) && !accept(player, state(player).pricedAreas)) return;
        }
        var quotes = request.selections().stream().map(selection -> {
            var definition = OverwriteDefinitions.current().operation(selection.operation().operationIndex());
            if (definition != null && definition.handler() == Handler.EXTERNAL) {
                var order = TwohOverwriteOrder.fromWire(selection.operation(), null);
                var bound = page.resolve(selection.target());
                if (bound == null || order == null) return new OverwriteQuotes.Quote(selection, Code.WRONG_TARGET, -1);
                var plan = ExternalOverwrite.plan(player, bound, order);
                var check = plan.check();
                boolean ok = check.code() == Code.OK;
                UUID quote = ok ? page.quote(selection.target(), selection.operation(), plan) : null;
                return new OverwriteQuotes.Quote(selection, check.code(), ok ? check.cost() : -1, plan.detail(), quote);
            }
            var check = previewSelection(player, page, selection);
            if (check.code() != Code.OK) {
                return new OverwriteQuotes.Quote(selection, check.code(), -1,
                        OverwriteDefinitions.current().indexOf(check.refused()));
            }
            var detail = check.area() != null ? check.area().detail()
                    : goesWith(player, page.resolve(selection.target()), definition, check, selection.operation());
            return new OverwriteQuotes.Quote(selection, Code.OK, check.cost(), detail);
        }).toList();
        TwohPayloads.send(player, new rotp.addons.twoh.net.OverwriteQuotes.Reply(request.nonce(), request.requestId(), quotes));
    }

    /**
     * Tells him what each of his slots would cost now, by the checks of the write itself. It marks nobody, and as on the page
     * nobody is asked for building rights. A question for more areas than a second allows gets no answer.
     */
    static void slotPrices(ServerPlayer player, OverwriteClientPayloads.SlotPricesAsk ask) {
        var orders = new LinkedHashMap<Integer, TwohOverwriteOrder>();
        for (int slot = 0; slot < PRESET_SLOTS; slot++) {
            var order = TwohOverwriteOrder.preset(player, slot);
            if (order == null) continue;
            if (TwohEraseArea.asked(order.definition(), order) && !accept(player, state(player).pricedAreas)) return;
            orders.put(slot, order);
        }
        var stand = standFor(player);
        var hit = stand == null ? null : fistHit(player, stand, ask.met());
        var prices = new ArrayList<SlotPricesPayload.Price>();
        orders.forEach((slot, order) -> {
            var living = stand == null ? null : registrable(player, stand, order, ask.met());
            if (living != null) {
                boolean allowed = reviveEnabled(player, order) == Code.OK && OverwriteMarks.canContact(player, living);
                prices.add(new SlotPricesPayload.Price(slot, SlotPricesPayload.On.TARGET, allowed ? 0 : SlotPricesPayload.NOT_NOW));
            } else {
                var on = onCrosshair(order) ? SlotPricesPayload.On.TARGET
                        : order.mode() == TargetMode.SELF ? SlotPricesPayload.On.HIMSELF : SlotPricesPayload.On.ELSE;
                prices.add(new SlotPricesPayload.Price(slot, on, slotPrice(player, order, hit)));
            }
        });
        TwohPayloads.send(player, new SlotPricesPayload(ask.number(), prices));
    }

    /** @return the souls, or {@link SlotPricesPayload#NOT_NOW} */
    private static long slotPrice(ServerPlayer player, TwohOverwriteOrder order, @Nullable OverwriteReach.Target hit) {
        if (order.mode() == TargetMode.WORLD) {
            var entries = new ArrayList<Entry>();
            collect(player, state(player), WORLD, WORLD_REF, order, entries, new ArrayList<>());
            return entries.isEmpty() ? SlotPricesPayload.NOT_NOW : sum(entries);
        }
        var bound = !onCrosshair(order) ? quickTarget(player, order)
                : hit == null || !mayTouch(player, hit) ? null : fistBound(player, order, hit);
        var check = bound == null ? null : check(player, bound, captureItemTarget(player, bound, order));
        return check == null || check.code() != Code.OK ? SlotPricesPayload.NOT_NOW : check.cost();
    }

    private static boolean asksArea(OverwriteQuotes.Selection selection) {
        var order = TwohOverwriteOrder.fromWire(selection.operation(), null);
        return order != null && TwohEraseArea.asked(order.definition(), order);
    }

    /** The target's resistance and the server's player limit can end an otherwise lasting write. */
    private static long stateTimer(ServerPlayer player, Bound bound, OverwriteOperationDefinition definition,
            Check check, Operation input) {
        int limit = TwohConfig.playerStateAutoEndSeconds();
        if (bound.kind() == TargetKind.STAND) {
            var stand = resolveStand(player, bound);
            if (stand == null || definition.handler() == Handler.STAND_ERASE) return 0;
            if (stand.user() == player || !(stand.user() instanceof ServerPlayer)) limit = 0;
            long ticks = definition.handler() == Handler.SEAL_ALL ? StandOverwrites.sealTicks(player, stand, 0) : 0;
            return LivingOverwriteHandlers.chosenTicks(ticks, limit);
        }
        var target = living(player, bound);
        if (target == null || definition.handler() == Handler.CORPSE_INTERVENTION) return 0;
        if (!(target instanceof ServerPlayer) || check.realmQuote() != null && check.realmQuote().binding().isPresent()) limit = 0;
        // Other targets always have a timer. On himself only the optional player limit can end a slow rate.
        if (definition.handler() == Handler.INDIVIDUAL_TIME) return target == player && input.magnitude() < 1 ? 20L * limit : 0;
        if (limit == 0 && !CorpseMiracles.resists(player, target)) return 0;
        var sealable = definition.handler() == Handler.SEAL_ABILITY
                ? LivingOverwriteHandlers.sealableAbilities(target) : List.<ResourceLocation>of();
        var order = TwohOverwriteOrder.fromWire(player, input, null, sealable, null);
        if (order == null) return 0;
        if (definition.handler() != Handler.POSITION) {
            order = effectiveOrder(player, target, definition, order, livingCorpseCheck(player, target, definition, order));
        }
        var option = order.option();
        double amount = order.magnitude();
        long ticks = LivingOverwriteHandlers.durationTicks(player, target, definition, option, amount, 0);
        boolean hostile = AttributeWrites.handles(definition.handler())
                ? AttributeWrites.harms(target, definition, option, amount, player == target)
                : !LivingOverwriteHandlers.beneficial(player, target, definition, option, amount);
        return hostile ? LivingOverwriteHandlers.chosenTicks(ticks, limit) : ticks;
    }

    /** The time of a state, or the contents that go with an erased or reshaped chest or cart. */
    private static @Nullable OverwriteQuotes.Detail goesWith(ServerPlayer player, @Nullable Bound bound,
            OverwriteOperationDefinition definition, Check check, Operation input) {
        if (bound != null && definition.kind() == OverwriteOperationDefinition.Kind.STATE) {
            long ticks = stateTimer(player, bound, definition, check, input);
            return ticks > 0 ? new OverwriteQuotes.Detail(null, ticks, 0, Map.of(), null, Map.of()) : null;
        }
        if (bound == null || bound.object() == null
                || definition.handler() != Handler.ERASE && definition.handler() != Handler.FORM) return null;
        int items = 0;
        if (check.form() != null && check.form().area() != null) {
            for (var cell : check.form().area().cells()) {
                items = Contents.plus(items, ObjectErasure.contents(player.serverLevel(), cell.source()));
            }
        } else {
            items = ObjectErasure.contents(player.serverLevel(), objectTarget(player, standFor(player), bound));
        }
        if (items == 0) return null;
        var label = items == Contents.UNOPENED ? new Label("gui.rotp_twoh.page.contents.unopened", List.of())
                : new Label("gui.rotp_twoh.page.contents", List.of(Integer.toString(items)));
        return new OverwriteQuotes.Detail(null, 0, 0, Map.of(), label, Map.of());
    }

    static Check previewSelection(ServerPlayer player, TwohOverwritePage page,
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
        if (selection.itemEdit() != null) {
            order = edited(order, selection.itemEdit(), true);
            if (order == null) return new Check(Code.WRONG_TARGET, 0);
        }
        return check(player, bound, captureItemTarget(player, bound, order).withOwnSeconds(player));
    }

    /**
     * The order with what the item editor asks of it: every change at once for a press on a stack ({@code whole}), its
     * own operation's part for a quick-write slot. Null for an operation that edits no item.
     */
    static @Nullable TwohOverwriteOrder edited(TwohOverwriteOrder order, ItemEdit edit, boolean whole) {
        var kind = TwohItemOverwrite.kind(order.definition());
        if (kind == null) return null;
        var own = switch (kind) {
            case AURA, MEAL -> order.withGrant(edit);
            case DURABILITY -> order.withMagnitude(edit.extraDurability());
            case UNBREAKABLE -> order.withMagnitude(edit.unbreakable() ? 1 : 0);
            case NEVER_CONSUMED -> order.withMagnitude(edit.neverConsumed() ? 1 : 0);
            case REPAIR, UNCURSE, ENCHANT -> null;
        };
        return own == null ? order : whole ? own.withEdit(edit) : own;
    }

    static void badRequest(ServerPlayer player) {
        UserState data = state(player);
        long now = player.server.getTickCount();
        if (now - data.lastBadPacket >= 1200) {
            data.lastBadPacket = now;
            LogUtils.getLogger().warn("[TWOH-OVERWRITE] Rejected overwrite input from {} ({})",
                    player.getScoreboardName(), player.getUUID());
        }
    }

    /** A press that cannot be written is answered as a write that failed is: it names its operation, costs nothing and says why. */
    static void refuse(ServerPlayer player, TargetRef ref, int operation, Code code) {
        var target = new TargetDescriptor(ref, -1, Component.empty(), null);
        TwohPayloads.send(player, new OverwriteChargeV2Payload(ChargePhase.END, false,
                List.of(new ChargeEntry(operation, 0, target)), 0, 0, 0, true, List.of(),
                List.of(new ChargeResult(target, refusedWrite(code), null))));
        syncArmed(player, List.of(new ArmSkip(ref, code)));
    }

    private static Check checkConversionRestore(ServerPlayer player, RecordView record,
            OverwriteOperationDefinition definition, TwohOverwriteOrder order) {
        Code code = OverwriteAvailability.checkEnabled(definition, TwohOverwriteView.rules(), order.magnitude());
        if (code == Code.OK) {
            code = TwohLivingForms.code(ConversionService.restoreRefusal(player, record.id(), () -> true));
        }
        return new Check(code, 0);
    }

    /** A thing that nobody may make can still be looked like. */
    static boolean protectedFormResult(@Nullable ResultRef result) {
        if (result == null || result.answers().looksOnly()) {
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

    static boolean protectedHeldItem(ServerPlayer player, TargetKind target) {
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
        if (stand == null || TwohConfig.overwriteBlocked(player.level())) {
            return new Check(Code.DISABLED, 0);
        }
        if (order.worldRule() != null) {
            if (binding.kind() != TargetKind.WORLD) return new Check(Code.WRONG_TARGET, 0);
            var preview = order.worldRule().preview(player, binding.block(player));
            return new Check(preview.status(), preview.openingSouls());
        }
        if (definition == null) return new Check(Code.DISABLED, 0);
        if (binding.cell() != null) return TwohCells.plan(player, stand, binding.cell(), definition, order).check();
        var erased = displaced(player, binding);
        if (erased != null) {
            if (definition.handler() != Handler.RESTORE_TRUTH || order.record() != null) return new Check(Code.WRONG_TARGET, 0);
            var allowed = OverwriteAvailability.checkEnabled(definition, TwohOverwriteView.rules(), order.magnitude());
            if (allowed != Code.OK) return new Check(allowed, 0);
            boolean restorable = DisplacedPlayers.canRestore(player, erased.id());
            return new Check(restorable ? Code.OK : Code.NO_PERMISSION, 0);
        }
        if (definition.handler() == Handler.EXTERNAL) return ExternalOverwrite.plan(player, binding, order).check();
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
            var quote = TwohWorldRules.quoteRestore(player, binding.worldRestore().zone());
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
        if (definition.handler() == Handler.FORM) {
            Code form = formRefusal(player, stand, binding, order);
            if (form != Code.OK) return new Check(form, 0);
        }
        if (TwohEraseArea.asked(definition, order)) {
            var area = TwohEraseArea.plan(player, stand, binding, order);
            return new Check(area.check().code(), area.check().cost(), null, null, null, area);
        }
        var direct = directPlan(player, stand, binding, definition, order, new ClampNote());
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
            var being = conversion(player, binding, order);
            if (being != null) return checkConversionRestore(player, being, definition, order);
            var status = OverwriteAvailability.check(definition, TwohOverwriteView.objectFacts(target).availability(),
                    TwohOverwriteView.rules(), order.magnitude(), order.option(), order.shape());
            if (status != Code.OK) {
                return new Check(status, 0);
            }
            if (definition.handler() == Handler.FORM) {
                if (order.result() != null && order.result().kind() == FormKind.BLOCK) {
                    return prepareBlockForm(player, binding, order, target);
                }
                var form = prepareItemForm(player, target, order, binding.kind());
                if (form.plan() == null) return new Check(form.code(), 0);
                if (binding.kind() != TargetKind.CROSSHAIR_FRONT) {
                    FormTarget source = target.entity() == null ? FormTarget.BLOCK
                            : target.entity() instanceof ItemEntity ? FormTarget.ITEM : FormTarget.OBJECT;
                    var params = TwohCorpseLimits.formParams(source, FormTarget.ITEM, false, order.magnitude(), 1);
                    var decision = TwohCorpseLimits.check(player, definition, params);
                    if (decision.status() == TwohCorpseLimits.Status.DENY) {
                        return new Check(corpseRefusal(decision), 0);
                    }
                }
                var realm = formRealm(player, target, order);
                return new Check(Code.OK, itemFormPrice(player, form.plan(), realm), realm);
            }
            return definition.handler() == Handler.ERASE && (order.shape().isEmpty() || order.shape().equals("single"))
                    ? ObjectErasure.eraseQuote(player, target) : new Check(Code.WRONG_TARGET, 0);
        }
        if (binding.kind() == TargetKind.DEAD) {
            var conversion = conversionVessel(player, binding);
            if (conversion != null) {
                return definition.handler() == Handler.RESTORE_TRUTH
                        ? checkConversionRestore(player, conversion, definition, order) : new Check(Code.WRONG_TARGET, 0);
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
            if (area <= 0 || target.distanceToSqr(binding.origin(player)) > area * area) return new Check(Code.NO_PERMISSION, 0);
        }
        if (binding.kind() == TargetKind.MARK) {
            var near = OverwriteMarks.pageReach(player, target);
            if (near != Code.OK) return new Check(near, 0);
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
        var facts = TwohOverwriteView.facts(player, binding.kind(), target);
        if (definition.handler() == Handler.ERASE) {
            if (OverwriteAvailability.needsAscension(definition, facts.availability(), TwohSoulEnergy.hasAscended(player))) {
                return new Check(Code.ASCENSION_REQUIRED, 0);
            }
            if (DisplacedPlayers.hasProtectedCargo(target)) return new Check(Code.SPECIAL, 0);
        }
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
        boolean denied = eligibility.status() == TwohCorpseLimits.Status.DENY;
        if (!denied) order = effectiveOrder(player, target, definition, order, eligibility);
        Code status = OverwriteAvailability.check(definition, facts.availability(), TwohOverwriteView.rules(),
                order.magnitude(), order.option(), order.shape(),
                LivingOverwriteHandlers.beneficial(player, target, definition, order.option(), order.magnitude()));
        if (status == Code.LIMIT_REACHED
                && LivingOverwriteHandlers.undoes(target, definition, order.option(), order.magnitude())) {
            status = Code.OK;
        }
        // a part of the Corpse is no reason where the write would stay shut with it
        if (denied) return new Check(status == Code.OK ? corpseRefusal(eligibility) : status, 0);
        if (status == Code.OK) {
            var conversion = livingConversion(player, target, order);
            if (conversion != null) return checkConversionRestore(player, conversion, definition, order);
        }
        if (status == Code.OK && definition.handler() == Handler.GROWTH
                && !rotp.addons.twoh.overwrite.growth.GrowthOverwrite.canApply(target, order.option())) {
            status = Code.WRONG_TARGET;
        }
        if (status == Code.OK && !MobOrders.canObey(target, definition.handler(), definition.resolvedOption(order.option()))) {
            status = Code.WRONG_TARGET;
        }
        if (status == Code.OK && LivingOverwriteHandlers.formDecides(target, definition, order.option())) {
            status = Code.FORM_DECIDES;
        }
        if (status == Code.OK && definition.handler() == Handler.INDIVIDUAL_TIME) {
            status = order.record() == null ? IndividualTimeOverwrite.check(player, target, order.magnitude()) : Code.WRONG_TARGET;
        }
        if (status != Code.OK) return new Check(status, 0);
        var realm = livingRealmQuote(player, target, definition, order);
        status = LivingOverwriteHandlers.refusal(player, target, definition, order.option(), order.magnitude(),
                order.record(), realm.binding().orElse(null), order.holdSeconds());
        if (status == Code.OK && !rotp.addons.twoh.overwrite.BodyScaleOverwrite.canFit(
                target, definition, order.option(), order.magnitude())) {
            status = Code.POSITION_UNSAFE;
        }
        if (status != Code.OK) return new Check(status, 0);
        return new Check(Code.OK, TwohOverwriteView.livingPrice(player, target, definition, order, realm.factor(),
                realm.binding().isPresent()), realm);
    }

    /** What the table of forms has against this change; {@code OK} as well where there is nothing to change or to end in. */
    private static Code formRefusal(ServerPlayer player, StandEntity stand, Bound binding, TwohOverwriteOrder order) {
        var source = formSource(player, stand, binding);
        var selection = order.resultRef();
        var into = selection == null ? null : FormTable.Into.of(player.serverLevel(), selection).orElse(null);
        return source == null || into == null ? Code.OK : FormTable.refusal(source, into, order.answers());
    }

    /** What a change of form would start from; null where the target is gone or can be none. */
    private static @Nullable FormTable.Source formSource(ServerPlayer player, StandEntity stand, Bound binding) {
        return switch (binding.kind()) {
            case SELF -> FormTable.Source.SELF;
            case CROSSHAIR_FRONT -> FormTable.Source.EMPTY;
            case HELD_MAIN, HELD_OFF -> FormTable.Source.HELD;
            // A cell is asked about where its write is made.
            case NONE, DEAD, WORLD, STAND, CELL -> null;
            case MARK, CROSSHAIR -> {
                if (binding.object() == null) {
                    var target = living(player, binding);
                    yield target == null ? null : target == player ? FormTable.Source.SELF
                            : target instanceof ServerPlayer ? FormTable.Source.PLAYER : FormTable.Source.LIVING;
                }
                var target = objectTarget(player, stand, binding);
                if (target.code() != Code.OK) yield null;
                if (target.entity() != null) {
                    yield target.entity() instanceof ItemEntity ? FormTable.Source.ITEM : FormTable.Source.OBJECT;
                }
                yield binding.object().selection().kind() == CrosshairKind.FLUID ? FormTable.Source.FLUID : FormTable.Source.BLOCK;
            }
        };
    }

    static RealmPricing.Quote livingRealmQuote(ServerPlayer player, LivingEntity target,
            OverwriteOperationDefinition definition, TwohOverwriteOrder order) {
        return RealmPricing.quote(player, target,
                LivingOverwriteHandlers.realmPrice(target, definition, order.option(), order.magnitude()), order.permanent());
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

    static Check checkStandWrite(ServerPlayer player, @Nullable StandOverwrites.Target target,
            OverwriteOperationDefinition definition, TwohOverwriteOrder order, @Nullable StandOverwrites.Operation operation) {
        if (target == null) return new Check(Code.TARGET_LOST, 0);
        Code code = standOwnerStatus(player, target.user(), definition, order);
        if (code != Code.OK) return new Check(code, 0);
        var realm = RealmPricing.quote(player, target.user(), definition.realmPrice(), order.permanent());
        if (operation == null) {
            var state = OverwriteStates.visibleFind(target.user(), order.record());
            return new Check(state != null && state.author().equals(player.getUUID()) ? Code.OK : Code.NOT_OWNED, 0);
        }
        code = StandOverwrites.check(player, target, operation, order.magnitude());
        if (code != Code.OK) return new Check(code, 0);
        int level = (int) order.magnitude();
        long ticks = operation == StandOverwrites.Operation.SEAL_ALL
                ? StandOverwrites.sealTicks(player, target, order.holdSeconds()) : 0;
        if (StandOverwrites.stands(player, target, operation, level, ticks, realm.binding().orElse(null))) {
            return new Check(Code.ALREADY_EXISTS, 0);
        }
        return new Check(Code.OK, StandOverwrites.price(TwohOverwriteView.cost(), definition.baseCost(), player, target,
                operation, level, ticks, realm.factor(), TwohOverwriteView.multiplier()).souls(), realm);
    }

    static boolean isHeld(Bound bound) {
        return bound.kind() == TargetKind.HELD_MAIN || bound.kind() == TargetKind.HELD_OFF;
    }

    static Check checkIndividualTimeObject(ServerPlayer player, OverwriteTargetLock.Resolution object,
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
        if (realm.binding().isPresent() && IndividualTimeOverwrite.currentRate(target) == rate) return new Check(Code.ALREADY_EXISTS, 0);
        long price = IndividualTimePolicy.objectPrice(TwohOverwriteView.cost(), definition.optionBaseCost(order.option()),
                rate, realm.factor(), TwohOverwriteView.multiplier());
        return new Check(Code.OK, price, realm);
    }

    static Check checkIndividualTimeObjectRestore(ServerPlayer player, Entity target,
            OverwriteOperationDefinition definition, UUID recordId, boolean permanent) {
        Code enabled = OverwriteAvailability.checkEnabled(definition, TwohOverwriteView.rules(), 0);
        if (enabled != Code.OK) return new Check(enabled, 0);
        var record = IndividualTimeOverwrite.state(target);
        if (record == null || !record.id().equals(recordId) || !record.author().equals(player.getUUID())
                || !OverwriteStates.active(target, record)) return new Check(Code.ALREADY_EXISTS, 0);
        var realm = RealmPricing.quote(player, target, definition.realmPrice(), permanent);
        return new Check(Code.OK, 0, realm);
    }

    static OverwriteCost.Price positionPrice(ServerPlayer player, OverwriteCost formula, OverwritePosition.Charge item,
            double realmFactor, double multiplier) {
        if (!(item.target() instanceof LivingEntity living)) {
            return formula.price(item.baseCost(), item.factor(), 1, 1, false, realmFactor, multiplier);
        }
        var kind = TwohOverwriteView.livingKind(player, living);
        double max = living.getMaxHealth();
        return item.way() == OverwritePosition.Way.MOVED
                ? formula.price(item.baseCost(), item.factor(), formula.livingFactor(kind, max, false), 1, false, realmFactor, multiplier)
                : formula.banishLiving(item.baseCost(), item.factor(), kind, living.getHealth(), max,
                        item.way() == OverwritePosition.Way.DROPPED, realmFactor, multiplier);
    }

    static long settledPositionPrice(Map<UUID, Long> reservedByTarget, List<? extends Entity> successful) {
        return successful.stream().map(Entity::getUUID).distinct().mapToLong(
                id -> reservedByTarget.getOrDefault(id, 0L)).sum();
    }

    static TwohCorpseLimits.Decision livingCorpseCheck(ServerPlayer player, LivingEntity target,
            OverwriteOperationDefinition definition, TwohOverwriteOrder order) {
        String variant = order.option();
        if (definition.handler() == Handler.ERASE) {
            variant = target instanceof ServerPlayer ? "player"
                    : TwohOverwriteView.facts(player, TargetKind.CROSSHAIR, target).availability().boss() ? "boss" : "creature";
        }
        return TwohCorpseLimits.check(player, definition,
                new TwohCorpseLimits.Params(order.magnitude(), variant, 1));
    }

    static Code corpseRefusal(TwohCorpseLimits.Decision eligibility) {
        return switch (eligibility.requirement().rejection()) {
            case CORPSE_PART_REQUIRED -> Code.CORPSE_PART_REQUIRED;
            case CORPSE_SPINE_AND_THREE_REQUIRED -> Code.CORPSE_SPINE_AND_THREE_REQUIRED;
            case CORPSE_ALL_NINE_REQUIRED -> Code.CORPSE_ALL_NINE_REQUIRED;
        };
    }

    static TwohOverwriteOrder effectiveOrder(ServerPlayer player, LivingEntity target,
            OverwriteOperationDefinition definition, TwohOverwriteOrder order, TwohCorpseLimits.Decision eligibility) {
        double requested = switch (definition.handler()) {
            case ATTRIBUTE, ATTR_SET -> order.magnitude();
            default -> eligibility.params().magnitude();
        };
        double magnitude = LivingOverwriteHandlers.normalizedMagnitude(player, target, definition, order.option(), requested);
        if (order.external() || definition.kind() == OverwriteOperationDefinition.Kind.PROCESS) return order.withMagnitude(magnitude);
        return new TwohOverwriteOrder(order.id(), order.mode(), magnitude, order.shape(), order.option(),
                order.permanent(), order.record(), order.result()).withProcessSeconds(order.holdSeconds());
    }

    /** Whether the write costs more, all in all, than its writer was shown; an item edit is written at that total only. */
    static boolean priceMoved(WriteRequest write, long total) {
        if (write.quoted() != null) return total > write.quoted().check().cost();
        return write.shownTotal() >= 0
                && (write.order().edit() == null ? total > write.shownTotal() : total != write.shownTotal());
    }

    /** Answers a write whose price has moved with the price now; none of it is done and it costs nothing. */
    static boolean repriced(WriteRequest write, List<Entry> entries, List<ChargeEntry> told, List<ChargeResult> results) {
        if (entries.isEmpty() || !priceMoved(write, sum(entries))) return false;
        var first = entries.getFirst();
        told.add(chargeEntry(first.order(), 0, first.descriptor()));
        results.add(new ChargeResult(first.descriptor(), ResultCode.PRICE_CHANGED, (double) sum(entries)));
        return true;
    }

    /** Which of an item edit's changes the server refused, by the catalogue's index. */
    static int refusedChange(ServerPlayer player, WriteRequest write) {
        var check = write.bound() == null ? null
                : check(player, write.bound(), captureItemTarget(player, write.bound(), write.order()));
        return check == null || check.refused() == null ? write.order().wire(-1).operationIndex()
                : OverwriteDefinitions.current().indexOf(check.refused());
    }

    static ResultCode refusedWrite(Code code) {
        return ResultCode.refused(code);
    }

    static Code reviveEnabled(ServerPlayer player, TwohOverwriteOrder order) {
        return TwohConfig.overwriteBlocked(player.level()) ? Code.DISABLED
                : OverwriteAvailability.checkEnabled(order.definition(), TwohOverwriteView.rules(), order.magnitude());
    }

    static boolean realmQuoteWorsened(@Nullable RealmPricing.Quote quoted, @Nullable RealmPricing.Quote current) {
        return quoted != null && current != null && (quoted.factor() < current.factor()
                || quoted.binding().isPresent() && !quoted.binding().equals(current.binding()));
    }

    static Code itemFormRefusal(ItemCreation.Refusal refusal) {
        return switch (refusal) {
            case NOT_OWNED -> Code.NOT_OWNED;
            case TOO_RARE -> Code.TOO_RARE;
            case SPECIAL -> Code.SPECIAL;
            case FORM_FORBIDDEN -> Code.FORM_FORBIDDEN;
            case INVALID_COUNT -> Code.WRONG_TARGET;
        };
    }

    /** The souls a tap of X takes here for the chosen world write; 0 when there is none or it has no price here. */
    static long worldPrice(ServerPlayer player, @Nullable TwohOverwriteOrder chosen) {
        return chosen == null || chosen.mode() != TargetMode.WORLD ? 0 : Math.max(0, check(player, WORLD, chosen).cost());
    }
}
