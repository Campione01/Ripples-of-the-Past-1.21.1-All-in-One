package rotp.addons.twoh;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;

import com.mojang.datafixers.util.Either;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Inventory;
import org.jetbrains.annotations.Nullable;
import rotp.addons.twoh.net.OverwriteWire.*;
import rotp.addons.twoh.overwrite.*;
import rotp.addons.twoh.overwrite.KindNames;
import rotp.addons.twoh.overwrite.OverwriteAvailability.Code;
import rotp.addons.twoh.overwrite.OverwriteOperationDefinition.Handler;
import rotp.addons.twoh.overwrite.OverwriteTargetLock;
import rotp.addons.twoh.overwrite.block.BlockOverwrites;
import rotp.addons.twoh.overwrite.conversion.ConversionResult;
import rotp.addons.twoh.overwrite.limits.TwohCorpseLimits;
import rotp.addons.twoh.overwrite.limits.TwohCorpseLimits.FormTarget;
import rotp.addons.twoh.overwrite.slots.CellLedger;
import rotp.addons.twoh.overwrite.slots.CellRef;
import rotp.addons.twoh.overwrite.rewind.TwohRewindJournal;
import rotp.addons.twoh.realm.RealmPricing;
import rotp.addons.twoh.overwrite.stand.StandOverwriteMarks;
import rotp.addons.twoh.overwrite.stand.StandOverwriteMarks.Key;
import rotp.addons.twoh.overwrite.stand.StandOverwrites;
import rotp.addons.twoh.overwrite.undo.FormWrites;
import rotp.addons.twoh.overwrite.undo.StateWrites;
import rotp.addons.twoh.overwrite.undo.WriteLog;
import rotp.addons.twoh.overwrite.worldeffects.WorldEffectOverwrites;
import rotp.core.powersystem.standpower.entity.StandEntity;

import static rotp.addons.twoh.TwohOverwriteChecks.*;
import static rotp.addons.twoh.TwohOverwriteRuntime.*;
import static rotp.addons.twoh.TwohOverwriteSession.*;
import static rotp.addons.twoh.TwohOverwriteWrites.*;

/** Prepares the operations on each target for TwohOverwriteChecks and TwohOverwriteWrites. */
final class TwohOverwritePlans {
    /** What a plan settles at when there is no room at the place it leads to, or it is unsafe on arrival. */
    static final long UNSAFE_LANDING = -2;
    /** What a plan settles at when it is not done yet and goes on by itself: as soon as its thing can be reached. */
    static final long WAITS_FOR_THING = -3;
    /** The same: as soon as its place is free. */
    static final long WAITS_FOR_PLACE = -4;
    /** The same: with the next ticks. */
    static final long UNDER_WAY = -5;

    /** {@code parts}: the changes of an item edit, each announced with its own price; empty for the one operation. */
    record DirectPlan(Check check, @Nullable LivingEntity target,
                              @Nullable java.util.function.LongSupplier perform, double clampedTo,
                              List<TwohItemOverwrite.Part> parts) {
        private DirectPlan(Check check, @Nullable LivingEntity target, @Nullable java.util.function.LongSupplier perform) {
            this(check, target, perform, Double.NaN, List.of());
        }

        private DirectPlan(Code code) { this(new Check(code, 0), null, null); }

        /** The same plan, writing {@code written} where {@code asked} was asked: the corpse held it to its limit. */
        private DirectPlan held(double asked, double written) {
            return new DirectPlan(check, target, perform, clampedBy(asked, written) ? written : Double.NaN, parts);
        }

        private DirectPlan split(List<TwohItemOverwrite.Part> changes) {
            return new DirectPlan(check, target, perform, clampedTo, changes);
        }

        static DirectPlan fullPayment(Check check, @Nullable LivingEntity target,
                @Nullable java.util.function.BooleanSupplier action) {
            return new DirectPlan(check, target, action == null ? null : () -> action.getAsBoolean() ? check.cost() : -1);
        }
    }

    static @Nullable DirectPlan directPlan(ServerPlayer player, StandEntity stand, Bound binding,
            OverwriteOperationDefinition definition, TwohOverwriteOrder order, ClampNote note) {
        if (binding.cell() != null) {
            var plan = TwohCells.plan(player, stand, binding.cell(), definition, order);
            return new DirectPlan(plan.check(), plan.target(), plan.perform()).split(plan.parts());
        }
        var inCells = definition.handler() == Handler.RESTORE_TRUTH && order.record() != null
                ? CellLedger.find(player.server, order.record()) : null;
        if (inCells != null) {
            var enabled = OverwriteAvailability.checkEnabled(definition, TwohOverwriteView.rules(), order.magnitude());
            return enabled != Code.OK || !inCells.author().equals(player.getUUID())
                    ? new DirectPlan(enabled != Code.OK ? enabled : Code.NOT_OWNED)
                    : new DirectPlan(new Check(Code.OK, 0), null, () -> settlesAt(OwnWrites.restoreCells(player, inCells)));
        }
        var made = definition.handler() == Handler.RESTORE_TRUTH && order.record() != null
                ? WriteLog.find(player.server, order.record()) : null;
        if (made != null && FormWrites.is(made)) return restoreFormPlan(player, made, definition, order, note);
        if (binding.kind() == TargetKind.STAND || standOperation(definition.handler()) != null) {
            return standPlan(player, binding, definition, order);
        }
        if (TwohItemOverwrite.kind(definition) != null || TwohLooks.isOnStack(binding, order)) {
            return directItemPlan(player, stand, binding, definition, order);
        }
        var handler = definition.handler();
        if (handler == Handler.CORPSE_INTERVENTION) {
            if (binding.object() != null) return new DirectPlan(Code.WRONG_TARGET);
            var target = living(player, binding);
            if (target == null) return new DirectPlan(Code.TARGET_LOST);
            if (target != player) {
                if (target instanceof ServerPlayer) return new DirectPlan(Code.WRONG_TARGET);
                if (!(binding.inContact() && inReach(player, stand, target))) {
                    var near = OverwriteMarks.pageReach(player, target);
                    if (near != Code.OK) return new DirectPlan(near);
                }
                double maxDistance = TwohConfig.value(TwohConfig.MARK_OVERWRITE_MAX_DISTANCE);
                if (maxDistance > 0 && target.distanceToSqr(player) > maxDistance * maxDistance) {
                    return new DirectPlan(Code.OUT_OF_REACH);
                }
            }
            return corpsePlan(player, target, binding.kind(), definition, order);
        }
        if (handler == Handler.FORM && order.result() != null && (binding.object() != null || isHeld(binding))) {
            if (order.result().kind() == FormKind.ENTITY) return entityFormPlan(player, stand, binding, definition, order, note);
            if (isHeld(binding)) return heldItemFormPlan(player, stand, binding, definition, order);
        }
        if (handler == Handler.FORM && binding.object() != null && order.answers().looksOnly()
                && order.result() != null && order.result().kind() == FormKind.BLOCK) {
            return blockLookPlan(player, stand, binding, definition, order);
        }

        if (handler == Handler.RESTORE_TRUTH && binding.object() != null) {
            // a being that is a block or a thing goes back as it does from everywhere else
            return conversion(player, binding, order) != null ? null : restoreObjectPlan(player, stand, binding, definition, order);
        }
        if (handler == Handler.INDIVIDUAL_TIME && binding.object() != null) {
            return individualTimeObjectPlan(player, stand, binding, definition, order);
        }
        if (handler == Handler.POSITION) {
            return positionPlan(player, stand, binding, definition, order);
        }
        if (handler != Handler.BLOCK_PROPERTY && handler != Handler.BLOCK_STATE && handler != Handler.PROJECTILE
                && handler != Handler.NEGATE_ATTACKS) {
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
        if (handler == Handler.BLOCK_PROPERTY || handler == Handler.BLOCK_STATE) {
            if (object == null || object.position() == null || object.state() == null) {
                return new DirectPlan(Code.WRONG_TARGET);
            }
            var allowed = OverwriteAvailability.check(definition, TwohOverwriteView.objectFacts(object).availability(),
                    TwohOverwriteView.rules(), order.magnitude(), order.option(), order.shape());
            if (allowed != Code.OK) return new DirectPlan(allowed);
            var realm = RealmPricing.ground(player, definition.realmPrice(), object.position(), order.permanent());
            if (handler == Handler.BLOCK_STATE) {
                var states = TwohBlockStates.plan(player, object, definition, order.option(), order.shape(), realm);
                return new DirectPlan(new Check(states.code(), states.souls(), realm), null, () -> TwohBlockStates.write(player, states,
                        state(player).press.run(definition.id(), states.result(), 0, realm.binding())));
            }
            var target = new BlockOverwrites.Target(player.level().dimension(), object.position(), object.state().getBlock(),
                    objectReach(binding));
            double multiplier = TwohConfig.value(TwohConfig.SOUL_COST_MULTIPLIER)
                    * TwohConfig.value(TwohConfig.COST_MULTIPLIER_BLOCK) * realm.factor();
            var quote = BlockOverwrites.quote(player, stand, target, definition, order.shape(),
                    TwohConfig.value(TwohConfig.MAX_BLOCKS_PER_OVERWRITE), multiplier);
            return DirectPlan.fullPayment(new Check(quote.code(), quote.souls(), realm), null,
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
                order.option(), order.shape(), order.permanent(), order.holdSeconds(), objectReach(binding));
        return DirectPlan.fullPayment(new Check(plan.code(), plan.cost()), target instanceof LivingEntity living ? living : null,
                () -> TwohProjectileOverwrites.apply(player, plan)).held(order.magnitude(), decision.params().magnitude());
    }

    static DirectPlan corpsePlan(ServerPlayer player, LivingEntity target, TargetKind kind,
            OverwriteOperationDefinition definition, TwohOverwriteOrder order) {
        var facts = TwohOverwriteView.facts(player, kind, target).availability();
        boolean defeated = target.isDeadOrDying();
        if (defeated) {
            // The dying NPC's state limit does not apply to a receipt stored on the writer.
            facts = new OverwriteAvailability.Facts(facts.target(), facts.standUser(), facts.boss(),
                    facts.hostilePlayerAllowed(), facts.status());
        }
        var allowed = OverwriteAvailability.check(definition, facts, TwohOverwriteView.rules(),
                order.magnitude(), order.option(), order.shape());
        if (allowed != Code.OK) return new DirectPlan(allowed);
        var option = definition.resolvedOption(order.option());
        var quote = CorpseInterventions.quote(player, target, definition.id(), option);
        return DirectPlan.fullPayment(new Check(quote.code(), quote.cost()), target,
                () -> target.isDeadOrDying() == defeated
                        && CorpseInterventions.apply(player, target, definition.id(), option, quote.cost()));
    }

    static @Nullable WorldEffectOverwrites.Action worldEffectAction(Handler handler) {
        return switch (handler) {
            case WORLD_EFFECT_CANCEL -> WorldEffectOverwrites.Action.CANCEL;
            case WORLD_EFFECT_ALTER -> WorldEffectOverwrites.Action.ALTER;
            default -> null;
        };
    }

    static @Nullable StandOverwrites.Operation standOperation(Handler handler) {
        return switch (handler) {
            case SEAL_ALL -> StandOverwrites.Operation.SEAL_ALL;
            case STAND_ERASE -> StandOverwrites.Operation.STAND_ERASE;
            case STAND_AWAKENING -> StandOverwrites.Operation.STAND_AWAKENING;
            default -> null;
        };
    }

    static DirectPlan standPlan(ServerPlayer player, Bound bound, OverwriteOperationDefinition definition,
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
        if (restore && (order.record() == null
                || !ExternalLedger.onStand(player.server, order.record(), key.userId(), key.standId()))) {
            return restoreStandWrite(player, key, definition, order);
        }

        var target = resolveStand(player, bound);
        if (target != null && !bound.inContact()) {
            var near = standReach(player, target);
            if (near != Code.OK) return new DirectPlan(near);
        }
        var quote = checkStandWrite(player, target, definition, order, operation);
        if (quote.code() != Code.OK) return new DirectPlan(quote.code());
        return DirectPlan.fullPayment(quote, target.user(), () -> {
            var current = resolveStand(player, bound);
            // Protection listeners can invalidate the lock between the release quote and the write.
            if (current == null || !quote.equals(checkStandWrite(player, current, definition, order, operation))) return false;
            return restore ? OverwriteStates.restore(player, current.user(), order.record())
                    : StandOverwrites.apply(player, current, operation, order.magnitude(), order.holdSeconds(),
                            quote.cost(), quote.realmQuote().binding());
        });
    }

    /** His own record on a Stand is enough: undoing it asks for no mark, no contact and no reach. */
    private static DirectPlan restoreStandWrite(ServerPlayer player, Key key, OverwriteOperationDefinition definition,
            TwohOverwriteOrder order) {
        var row = order.record() == null ? null : StandOverwrites.row(player.server, order.record());
        if (row == null || !row.key().equals(key)) return new DirectPlan(Code.TARGET_LOST);
        Code status = OverwriteAvailability.checkEnabled(definition, TwohOverwriteView.rules(), order.magnitude());
        if (status == Code.OK) status = StandOverwrites.canRestore(player, row.id());
        if (status != Code.OK) return new DirectPlan(status);
        return DirectPlan.fullPayment(new Check(Code.OK, 0), StandOverwrites.loadedUser(player.server, row),
                () -> StandOverwrites.restore(player, row.id()));
    }

    /** His own Stand, or one with his mark on it. */
    static @Nullable StandOverwrites.Target markedStand(ServerPlayer player, StandOverwriteMarks.Key key) {
        if (key.userId().equals(player.getUUID())) {
            return StandOverwrites.target(player, key.standId());
        }
        return StandOverwriteMarks.resolve(player, key);
    }

    /** The same, or one at which his open page still stands after the mark on it has run out. */
    static @Nullable StandOverwrites.Target resolveStand(ServerPlayer player, StandOverwriteMarks.Key key) {
        var marked = markedStand(player, key);
        var page = marked == null ? alivePage(player) : null;
        return page == null ? marked : page.held(player, key);
    }

    /**
     * What {@link OverwriteMarks#pageReach} says of a living one, for a Stand of {@link #resolveStand}: {@code OK} or
     * {@code OUT_OF_REACH}. It is met where it stands, a recalled one at its user.
     */
    static Code standReach(ServerPlayer player, StandOverwrites.Target target) {
        if (markedStand(player, target.key()) != null) return Code.OK;
        var manifestation = target.power().getSummonedStandEntity();
        return touchReach(player, manifestation == null ? target.user() : manifestation);
    }

    static @Nullable StandOverwrites.Target resolveStand(ServerPlayer player, Bound bound) {
        var key = java.util.Objects.requireNonNull(bound.standKey());
        if (!bound.inContact()) return resolveStand(player, key);
        if (!(player.serverLevel().getEntity(key.userId()) instanceof LivingEntity owner)
                || !OverwriteMarks.canContact(player, owner)) return null;
        var target = StandOverwrites.target(owner, key.standId());
        return target != null && target.power().getSummonedStandEntity() != null ? target : null;
    }

    static TwohOverwriteOrder captureItemTarget(ServerPlayer player, Bound bound, TwohOverwriteOrder order) {
        boolean onStack = TwohItemOverwrite.kind(order.definition()) != null || TwohLooks.isOnStack(bound, order)
                || isHeld(bound) && order.definition() != null && order.definition().handler() == Handler.FORM;
        if (!onStack || order.itemTarget() != null) {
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
        Supplier<RealmPricing.Quote> share = () -> RealmPricing.written(player, definition.realmPrice(), entity, null, order.permanent());
        var realm = share.get();
        var arena = realm.binding().orElse(null);
        Supplier<TwohItemOverwrite.Preparation> prepare = () -> order.edit() != null
                ? TwohItemOverwrite.prepareEdit(player, lock, entity, definition, order.edit(), arena)
                : order.answers().looksOnly() ? TwohLooks.prepare(player, lock, entity, definition, order, arena)
                : TwohItemOverwrite.prepare(player, lock, entity, definition, order.magnitude(), order.option(), order.grant(), arena);
        var prepared = prepare.get();
        var check = new Check(prepared.code(), realm.of(prepared.cost()), realm, prepared.refused(), null);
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
            var quote = prepare.get();
            if (quote.code() != Code.OK || quote.cost() != prepared.cost() || quote.plan() == null || !realm.equals(share.get())) {
                return false;
            }
            var replacement = quote.plan().replacement();
            if (replacement == null || !lock.replace(player, entity, replacement)) {
                return false;
            }
            var identity = entity == null ? player.getUUID() : entity.getUUID();
            TwohRewindJournal.recordEntity(player.serverLevel(), identity, TwohConfig.value(TwohConfig.REWIND_JOURNAL_MAX_ENTRIES));
            return true;
        }).split(TwohItemOverwrite.Part.share(prepared.parts(), realm));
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

    private static void recordObjectTimeChange(ServerPlayer player, Entity target) {
        TwohRewindJournal.recordEntity(player.serverLevel(), target.getUUID(),
                TwohConfig.value(TwohConfig.REWIND_JOURNAL_MAX_ENTRIES));
    }

    /** Takes back what made the target out of a block or a thing. */
    private static DirectPlan restoreFormPlan(ServerPlayer player, WriteLog.Write write, OverwriteOperationDefinition definition,
            TwohOverwriteOrder order, ClampNote note) {
        var enabled = OverwriteAvailability.checkEnabled(definition, TwohOverwriteView.rules(), order.magnitude());
        if (enabled != Code.OK || !write.author().equals(player.getUUID())) {
            return new DirectPlan(enabled != Code.OK ? enabled : Code.NOT_OWNED);
        }
        return new DirectPlan(new Check(Code.OK, 0), null, () -> {
            var outcome = OwnWrites.restoreForm(player, write);
            if (outcome == OwnWrites.Outcome.DONE) note.back = write.place();
            return settlesAt(outcome);
        });
    }

    /** What a plan settles at that takes one of his writes back, by what has come of that. */
    private static long settlesAt(OwnWrites.Outcome outcome) {
        return switch (outcome) {
            case DONE -> 0;
            case NO_ROOM, KEPT, SUPERSEDED -> UNSAFE_LANDING;
            case AWAY, LATER -> WAITS_FOR_THING;
            case OCCUPIED -> WAITS_FOR_PLACE;
            case RUNNING -> UNDER_WAY;
            default -> -1;
        };
    }

    private static DirectPlan restoreObjectPlan(ServerPlayer player, StandEntity stand, Bound binding,
            OverwriteOperationDefinition definition, TwohOverwriteOrder order) {
        var object = objectTarget(player, stand, binding);
        if (object.code() != Code.OK) {
            return new DirectPlan(object.code());
        }
        Code enabled = OverwriteAvailability.checkEnabled(definition, TwohOverwriteView.rules(), order.magnitude());
        if (enabled != Code.OK || order.record() == null) {
            return new DirectPlan(enabled == Code.OK ? Code.ALREADY_EXISTS : enabled);
        }
        if (object.position() == null) {
            Entity target = object.entity();
            if (target instanceof net.minecraft.world.entity.item.ItemEntity drop
                    && OwnItems.writes(drop.getItem(), player).contains(order.record())) {
                return DirectPlan.fullPayment(new Check(Code.OK, 0), null, () -> {
                    var current = objectTarget(player, stand, binding);
                    return standFor(player) == stand && current.code() == Code.OK && current.entity() == target
                            && OwnItems.undo(player, drop, order.record());
                });
            }
            var external = target == null ? null : OverwriteStates.visibleFind(target, order.record());
            if (external != null && external.handler() == Handler.EXTERNAL) {
                if (!external.author().equals(player.getUUID())) return new DirectPlan(Code.NOT_OWNED);
                return DirectPlan.fullPayment(new Check(Code.OK, 0), null, () -> {
                    var current = objectTarget(player, stand, binding);
                    return standFor(player) == stand && current.code() == Code.OK && current.entity() == target
                            && OverwriteStates.restore(player, target, order.record());
                });
            }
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
                    if (!OverwriteStates.restore(player, target, order.record())) return false;
                    recordObjectTimeChange(player, target);
                    return true;
                });
            }
            var plan = TwohProjectileOverwrites.prepareRestore(player, stand, target, definition, order.record(),
                    order.permanent(), objectReach(binding));
            return DirectPlan.fullPayment(new Check(plan.code(), plan.cost()), null, () -> TwohProjectileOverwrites.apply(player, plan));
        }
        if (object.state() == null || !TwohOverwriteView.rules().allowBlockOverwrite()) {
            return new DirectPlan(Code.DISABLED);
        }
        var target = new BlockOverwrites.Target(player.level().dimension(), object.position(), object.state().getBlock(),
                objectReach(binding));
        Code contact = BlockOverwrites.contact(player, stand, target);
        if (contact != Code.OK) {
            return new DirectPlan(contact);
        }
        var level = player.serverLevel();
        if (StateWrites.on(level, target.pos(), player.getUUID()).stream().anyMatch(write -> write.id().equals(order.record()))) {
            return DirectPlan.fullPayment(new Check(Code.OK, 0), null,
                    () -> StateWrites.takeBack(level, target.pos(), player.getUUID(), order.record()));
        }
        var row = BlockOverwrites.restorable(player, target.pos()).stream()
                .filter(record -> record.id().equals(order.record())).findFirst().orElse(null);
        if (row == null) {
            return new DirectPlan(Code.ALREADY_EXISTS);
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
        if (binding.kind() == TargetKind.MARK) {
            if (!(target instanceof LivingEntity marked)) return new DirectPlan(Code.TARGET_LOST);
            var near = OverwriteMarks.pageReach(player, marked);
            if (near != Code.OK && (!pull || OverwriteMarks.resolveTrace(player, marked.getUUID()) != marked)) {
                return new DirectPlan(near);
            }
        }
        if (locked == null && binding.inContact() && target instanceof LivingEntity contacted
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
        for (var moved : targets) {
            var facts = moved instanceof LivingEntity living
                    ? TwohOverwriteView.facts(player, moved == target ? binding.kind() : TargetKind.MARK, living)
                    : TwohOverwriteView.objectFacts(java.util.Objects.requireNonNull(locked));
            var allowed = OverwriteAvailability.check(definition, facts.availability(), TwohOverwriteView.rules());
            if (allowed != Code.OK) return new DirectPlan(allowed);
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
                case PVP_OFF -> Code.PVP_OFF;
                case IMMUNE -> Code.IMMUNE;
                case PROTECTED -> Code.PROTECTED;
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
        UUID paidIn = null;
        var reservedByTarget = new LinkedHashMap<UUID, Long>();
        for (var item : plan.charges()) {
            var realm = RealmPricing.quote(player, item.target(), definition.realmPrice(), order.permanent());
            if (realm.binding().isPresent()) paidIn = realm.binding().get();
            long reserved = Math.min(Long.MAX_VALUE - price, positionPrice(player, formula, item, realm.factor(), multiplier).souls());
            reservedByTarget.merge(item.target().getUUID(), reserved, Long::sum);
            price += reserved;
        }
        long charged = price;
        UUID session = paidIn;
        return new DirectPlan(new Check(Code.OK, charged), target instanceof LivingEntity living ? living : null, () -> {
            var applied = OverwritePosition.apply(plan, charged, session);
            for (Entity moved : applied.targets()) {
                if (moved.level() instanceof ServerLevel level) {
                    TwohRewindJournal.recordEntity(level, moved, TwohConfig.value(TwohConfig.REWIND_JOURNAL_MAX_ENTRIES),
                            player.getUUID());
                }
            }
            if (applied.changed()) return settledPositionPrice(reservedByTarget, applied.targets());
            return applied.unsafe() ? UNSAFE_LANDING : -1;
        });
    }

    static double objectReach() {
        return OverwriteReach.objectReach();
    }

    private static double objectReach(Bound binding) {
        // The reach of an area is that of the target it was chosen around.
        return binding.areaOrigin() ? Double.POSITIVE_INFINITY
                : objectReach() + (binding.inContact() ? OverwriteReach.SLOW_LINE_BLOCKS : 0);
    }

    static OverwriteTargetLock.Resolution objectTarget(
            ServerPlayer player, @Nullable StandEntity stand, Bound binding) {
        return java.util.Objects.requireNonNull(binding.object())
                .revalidate(player.serverLevel(), stand, binding.kind(), objectReach(binding));
    }

    private static DirectPlan blockLookPlan(ServerPlayer player, StandEntity stand, Bound bound,
            OverwriteOperationDefinition definition, TwohOverwriteOrder order) {
        var source = objectTarget(player, stand, bound);
        var quote = TwohBlockLooks.quote(player, source, definition, order);
        return DirectPlan.fullPayment(new Check(quote.code(), quote.souls()), null, () -> {
            if (standFor(player) != stand) return false;
            var current = objectTarget(player, stand, bound);
            return current.state() == source.state() && quote.equals(TwohBlockLooks.quote(player, current, definition, order))
                    && TwohBlockLooks.write(player, quote, order);
        });
    }

    /** One item in his hand becomes another as in a cell of his bag, for which it stands: same limits, same price, same undo. */
    private static DirectPlan heldItemFormPlan(ServerPlayer player, StandEntity stand, Bound bound,
            OverwriteOperationDefinition definition, TwohOverwriteOrder order) {
        var held = order.itemTarget();
        if (held == null || held.current(player, null).isEmpty()) return new DirectPlan(Code.TARGET_LOST);
        int slot = bound.kind() == TargetKind.HELD_OFF ? Inventory.SLOT_OFFHAND : held.selected();
        var cell = new CellRef(Either.right(player.getUUID()), CellRef.Part.BAG, slot, "");
        var plan = TwohCells.plan(player, stand, new TwohCells.Lock(-1, new Bound(TargetKind.SELF, null, false),
                List.of(new TwohCells.Shown(cell, held.snapshot())), false), definition, order);
        return new DirectPlan(plan.check(), plan.target(), plan.perform()).split(plan.parts());
    }

    private static DirectPlan entityFormPlan(ServerPlayer player, StandEntity stand, Bound bound,
            OverwriteOperationDefinition definition, TwohOverwriteOrder order, ClampNote note) {
        if (TwohBlockFormArea.multiple(order.shape())) {
            return new DirectPlan(Code.WRONG_TARGET);
        }
        boolean held = isHeld(bound);
        Supplier<OverwriteTargetLock.Resolution> aimed = () -> held ? TwohEntityForms.HAND : objectTarget(player, stand, bound);
        var source = aimed.get();
        if (source.code() != Code.OK) return new DirectPlan(source.code());
        var facts = held ? new OverwriteAvailability.Facts(OverwriteOperationDefinition.Target.HELD_ITEM)
                : TwohOverwriteView.objectFacts(source).availability();
        var allowed = OverwriteAvailability.check(definition, facts, TwohOverwriteView.rules(), order.magnitude(), order.option(),
                order.shape());
        if (allowed != Code.OK) return new DirectPlan(allowed);

        FormTarget sourceKind;
        if (bound.kind() == TargetKind.CROSSHAIR_FRONT) {
            sourceKind = FormTarget.EMPTY;
        } else if (held || source.entity() instanceof ItemEntity) {
            sourceKind = FormTarget.ITEM;
        } else if (source.entity() != null) {
            sourceKind = FormTarget.OBJECT;
        } else if (source.position() != null && source.state() != null && !source.state().isAir()) {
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
        if (sourceKind == FormTarget.EMPTY || sourceKind == FormTarget.FLUID && livingResult) {
            return new DirectPlan(Code.FORM_FORBIDDEN);
        }
        Code creatureStatus = livingResult ? TwohLivingForms.creatureStatus(player, definition, type)
                : TwohItemForms.ownMaterialsOnly(player) ? Code.NOT_OWNED : Code.OK;
        if (creatureStatus != Code.OK) return new DirectPlan(creatureStatus);

        var stack = held ? order.itemTarget() : source.entity() instanceof ItemEntity drop
                ? TwohItemWriteTarget.capture(player, TargetKind.CROSSHAIR, drop) : null;
        var prepared = TwohEntityForms.prepare(player, source, stack, type, livingResult);
        var plan = prepared.plan();
        if (plan == null) return new DirectPlan(prepared.code());
        // A being that becomes a creature was alive before.
        boolean creates = livingResult && (held || ObjectErasure.being(level, source).isEmpty());
        if (creates && TwohCreatedCreatures.atLimit(player)) return new DirectPlan(Code.LIMIT_REACHED);
        int seconds = formSeconds(order);
        var realm = formRealm(player, source, order);
        long cost = entityFormPrice(player, result, type, livingResult, seconds, realm);
        return DirectPlan.fullPayment(new Check(Code.OK, cost, realm), null, () -> {
            var entity = plan.commit(player, () -> {
                if (player.serverLevel() != level || standFor(player) != stand
                        || TwohCorpseLimits.check(player, definition, params).status() == TwohCorpseLimits.Status.DENY
                        || (livingResult ? TwohLivingForms.creatureStatus(player, definition, type) != Code.OK
                                : TwohItemForms.ownMaterialsOnly(player))
                        || creates && TwohCreatedCreatures.atLimit(player)
                        || !realm.equals(formRealm(player, source, order))
                        || entityFormPrice(player, result, type, livingResult, seconds, realm) != cost) {
                    return new OverwriteTargetLock.Resolution(Code.TARGET_LOST, 0, null, null, null);
                }
                return aimed.get();
            }, state(player).press.run(definition.id(), KindNames.of(type), seconds, realm.binding()));
            if (entity == null) return false;
            FormWatch.watch(player, entity, result, cost);
            note.stands = standing(entity);
            if (livingResult && entity instanceof LivingEntity creature) {
                if (creates) TwohCreatedCreatures.record(creature, player.getUUID());
                // the page has a row for a living being only by his mark
                if (OverwriteMarks.carry(player, creature)) note.became = TwohOverwritePage.Became.body(creature);
            } else {
                note.became = TwohOverwritePage.Became.thing(OverwriteTargetLock.on(entity, stand));
            }
            return true;
        });
    }

    /** How long what this order makes of a target lasts where no part of the Corpse shortens it, in seconds; 0 until it is undone. */
    static int formSeconds(TwohOverwriteOrder order) {
        return TwohCorpseLimits.formSeconds(Map.of(), order.answers().seconds(), TwohConfig.value(TwohConfig.FORM_MAX_SECONDS));
    }

    /** The share of its price until undone; only for what nobody can take along as an item. */
    static double formTime(int seconds) {
        return OverwriteCost.timeFactor(20L * seconds, false);
    }

    static RealmPricing.Quote formRealm(ServerPlayer player, OverwriteTargetLock.Resolution source, TwohOverwriteOrder order) {
        var mode = order.definition().realmPrice();
        return source.entity() == null && order.result().kind() == FormKind.BLOCK
                ? RealmPricing.ground(player, mode, source.position(), order.permanent())
                : RealmPricing.written(player, mode, source.entity(), source.position(), order.permanent());
    }

    private static long entityFormPrice(ServerPlayer player, ConversionResult result, EntityType<?> type,
            boolean livingResult, int seconds, RealmPricing.Quote realm) {
        var formula = TwohOverwriteView.cost();
        var resultKind = livingResult ? OverwriteCost.FormKind.LIFE : OverwriteCost.FormKind.OBJECT;
        double resultFactor = livingResult ? TwohLivingForms.resultFactor(player, formula, type) : 1.0;
        return formula.form(OverwriteCost.FormKind.MATTER, resultKind,
                TwohItemScarcity.entityValue(player.server, result.id()), 1, resultFactor, false, OverwriteCost.Price.FREE, realm.factor(),
                TwohConfig.value(TwohConfig.SOUL_COST_MULTIPLIER)).total().times(livingResult ? formTime(seconds) : 1).souls();
    }

    static Check prepareBlockForm(ServerPlayer player, Bound bound,
            TwohOverwriteOrder order, OverwriteTargetLock.Resolution source) {
        var output = order.result() == null ? null : order.result().block();
        if (output == null || order.definition() == null) {
            return new Check(Code.WRONG_TARGET, 0);
        }
        boolean front = bound.kind() == TargetKind.CROSSHAIR_FRONT;
        var hitFace = bound.object().selection().face();
        var face = hitFace == null ? net.minecraft.core.Direction.UP : hitFace;
        boolean isThing = source.entity() != null;
        var sourceType = front ? FormTarget.EMPTY : !isThing ? FormTarget.BLOCK
                : source.entity() instanceof ItemEntity ? FormTarget.ITEM : FormTarget.OBJECT;
        var params = TwohCorpseLimits.formParams(sourceType, FormTarget.BLOCK, false, order.magnitude(), 1);
        var eligibility = TwohCorpseLimits.check(player, order.definition(), params);
        if (eligibility.status() == TwohCorpseLimits.Status.DENY) {
            return new Check(corpseRefusal(eligibility), 0);
        }
        if (TwohBlockFormArea.multiple(order.shape())) {
            if (front || isThing) return new Check(Code.WRONG_TARGET, 0);
            int radius = TwohBlockFormArea.radius(player, order.definition());
            if (radius == 0) return new Check(Code.CORPSE_SPINE_AND_THREE_REQUIRED, 0);
            var group = TwohBlockFormArea.prepare(player, source, output, order.shape(), radius, face);
            return blockFormArea(player, group.code(), group.plan(), formSeconds(order), formRealm(player, source, order));
        }
        var prepared = TwohBlockForms.prepare(player, source, output, front, face);
        var plan = prepared.plan();
        if (plan == null) return new Check(prepared.code(), 0);
        var item = plan.item();
        OverwriteCost.Price price;
        if (item != null) {
            price = new OverwriteCost.Price(ItemCreation.price(player, item, 1, TwohItemScarcity.value(player.server, item)), true);
        } else {
            var formula = new OverwriteCost(OverwriteDefinitions.current().tuning());
            var sourceKind = front ? OverwriteCost.FormKind.VOID
                    : sourceType == FormTarget.ITEM ? OverwriteCost.FormKind.ITEM : OverwriteCost.FormKind.MATTER;
            price = formula.form(sourceKind, OverwriteCost.FormKind.MATTER,
                    TwohItemScarcity.blockValue(player.server, output), 1, 1, false, OverwriteCost.Price.FREE,
                    1, TwohConfig.value(TwohConfig.SOUL_COST_MULTIPLIER)).total().times(formTime(formSeconds(order)));
        }
        var realm = formRealm(player, source, order);
        return new Check(Code.OK, price.times(realm.factor()).souls(), realm, null, new BlockForm(plan, null));
    }

    static Check blockFormArea(ServerPlayer player, Code refusal, @Nullable TwohBlockFormArea.Plan area, int seconds,
            RealmPricing.Quote realm) {
        return area == null ? new Check(refusal, 0)
                : new Check(Code.OK, realm.of(area.price(player, area.cells().size(), formTime(seconds))), realm, null,
                        new BlockForm(null, area));
    }

    static TwohItemForms.Preparation prepareItemForm(ServerPlayer player,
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
        if (item == null || !(source.entity() instanceof ItemEntity) && requested.count() != 1) {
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

    static long itemFormPrice(ServerPlayer player, TwohItemForms.Plan plan, RealmPricing.Quote realm) {
        return new OverwriteCost.Price(ItemCreation.price(player, plan.item(), plan.count(),
                TwohItemScarcity.value(player.server, plan.item())), true).times(realm.factor()).souls();
    }
}
