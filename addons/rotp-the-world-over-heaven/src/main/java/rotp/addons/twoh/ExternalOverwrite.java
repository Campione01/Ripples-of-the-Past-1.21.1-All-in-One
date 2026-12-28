package rotp.addons.twoh;

import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import com.mojang.logging.LogUtils;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.common.NeoForge;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;
import rotp.addons.twoh.ExternalOverwriteTargets.Selection;
import rotp.addons.twoh.TwohOverwriteRuntime.Bound;
import rotp.addons.twoh.TwohOverwriteRuntime.Check;
import rotp.addons.twoh.net.OverwriteQuotes.Detail;
import rotp.addons.twoh.net.OverwriteWire.ResultCode;
import rotp.addons.twoh.net.OverwriteWire.TargetKind;
import rotp.addons.twoh.net.OverwriteWire.TargetMode;
import rotp.addons.twoh.overwrite.CorpseMiracles;
import rotp.addons.twoh.overwrite.ExternalLedger;
import rotp.addons.twoh.overwrite.OverwriteAvailability;
import rotp.addons.twoh.overwrite.OverwriteAvailability.Code;
import rotp.addons.twoh.overwrite.OverwriteDefinitions;
import rotp.addons.twoh.overwrite.OverwriteOperationDefinition;
import rotp.addons.twoh.overwrite.OverwriteOperationDefinition.RealmPrice;
import rotp.addons.twoh.overwrite.limits.TwohCorpseLimits;
import rotp.addons.twoh.overwrite.rewind.TwohRewindJournal;
import rotp.core.api.overwrite.ApplyContext;
import rotp.core.api.overwrite.OperationSchema;
import rotp.core.api.overwrite.OverwriteProvider;
import rotp.core.api.overwrite.OverwriteProvider.Choice;
import rotp.core.api.overwrite.PriceTerms;
import rotp.core.api.overwrite.Receipt;
import rotp.core.api.overwrite.Refusal;
import rotp.core.api.overwrite.RestoreContext;
import rotp.core.api.overwrite.RestoreOutcome;
import rotp.core.api.overwrite.SubjectRef;
import rotp.core.api.overwrite.SubjectRef.Kind;
import rotp.core.api.overwrite.WritePlan;
import rotp.core.api.overwrite.WritePlan.Ready;
import rotp.core.api.overwrite.WriteRequest;
import rotp.core.api.overwrite.WriteRequest.Parameters;
import rotp.core.api.overwrite.WriteRequest.Route;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;

/** One server decision for external previews, immediate writes, fist contact and writes he speaks. */
final class ExternalOverwrite {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final ResourceLocation STAMINA = ResourceLocation.parse("jojo_ripples:stand_stamina");
    /** What is already in the log of plans that throw: a page or a price on the screen asks for the same plan all the time. */
    private static final Set<String> LOGGED_PLANS = ConcurrentHashMap.newKeySet();

    private ExternalOverwrite() {}

    record Plan(Check check, @Nullable WriteRequest request, @Nullable Ready ready, @Nullable LivingEntity target,
                @Nullable Detail detail, @Nullable Double clampedTo, @Nullable TwohItemWriteTarget stack, long revision) {}

    /** Native data and the callback are borrowed for the current call only. The page caches just the Plan. */
    private record Prepared(Plan plan, @Nullable OverwriteProvider provider, @Nullable Ready nativePlan,
                            Set<LivingEntity> resisted) {}

    private static Prepared refused(Code code) {
        return refused(code, null);
    }

    private static Prepared refused(Refusal refusal, Map<String, List<Choice>> choices) {
        // A provider says TARGET_LOST when its effect is not on the target; the target itself was just found alive.
        Code code = refusal.code() == Refusal.Code.TARGET_LOST ? Code.WRONG_TARGET : OverwriteAvailability.refusal(refusal.code());
        return refused(code, Detail.refused(refusal.detail().orElse(null), choices));
    }

    private static Prepared refused(Code code, @Nullable Detail detail) {
        var plan = new Plan(new Check(code, -1), null, null, null,
                detail != null && detail.encodable() ? detail : null, null, null, OverwriteDefinitions.revision());
        return new Prepared(plan, null, null, Set.of());
    }

    static Plan plan(ServerPlayer writer, Bound bound, TwohOverwriteOrder order) {
        return prepare(writer, bound, order).plan();
    }

    private static Prepared prepare(ServerPlayer writer, Bound bound, TwohOverwriteOrder order) {
        var stand = TwohOverwriteRuntime.standFor(writer);
        var catalogue = OverwriteDefinitions.current();
        var definition = catalogue.operation(order.id());
        var registration = catalogue.binding(order.id());
        var schema = catalogue.schema(order.id());
        if (stand == null || !stand.isAlive() || stand.level() != writer.level() || writer.isRemoved()
                || definition == null || registration == null || schema == null
                || TwohConfig.overwriteBlocked(writer.level())) return refused(Code.DISABLED);
        var rules = TwohOverwriteView.rules();
        Code enabled = OverwriteAvailability.checkEnabled(definition, rules, order.magnitude());
        if (enabled != Code.OK) return refused(enabled);
        String option = definition.resolvedOption(order.option());
        var mode = schema.modes().get(option);
        if (mode == null || !definition.acceptsParameters(order.magnitude(), option, order.shape())
                || order.record() != null || order.result() != null || order.positionInput() != null
                || order.secondMark() != null || order.grant() != null || order.worldRule() != null
                || order.timeFlow() != null) return refused(Code.WRONG_TARGET);

        if (mode.inputs().containsKey("enchantment") && (!rules.allowEnchantOverwrite()
                || rules.enchantOverwriteMaxLevel() > 0 && order.magnitude() > rules.enchantOverwriteMaxLevel())) {
            return refused(Code.DISABLED);
        }
        Selection primary = ExternalOverwriteTargets.resolve(writer, stand, bound, order.mode());
        if (primary.code() != Code.OK) return refused(primary.code());
        SubjectRef subject = primary.subject();
        // A single mode can either increase or reduce a native timer. Check unconditional gates first.
        Code permission = ExternalOverwriteTargets.permission(writer, definition, rules, subject, primary.entity(),
                OperationSchema.Intent.NEUTRAL);
        if (permission != Code.OK) return refused(permission);
        if (subject.kind() == Kind.AREA && !definition.group().equals("corpse")
                && !TwohConfig.allowWorldEffectOverwrite()) return refused(Code.DISABLED);

        if (!mode.targets().contains(subject.kind())) return refused(Code.WRONG_TARGET);

        var decision = TwohCorpseLimits.check(writer, definition, new TwohCorpseLimits.Params(order.magnitude(), option, 1));
        if (decision.status() == TwohCorpseLimits.Status.DENY) return refused(TwohOverwriteChecks.corpseRefusal(decision));
        if (decision.params().targetCount() < 1) return refused(Code.LIMIT_REACHED);
        var tier = TwohCorpseLimits.tierView(writer, definition);
        Route route = primary.route();
        if (order.mode() == TargetMode.WORLD && route != Route.WORLD) {
            if (route != Route.MARK || subject.kind() != Kind.MOB) return refused(Code.WRONG_TARGET);
            if (tier.number("radius", 0) <= 0 || tier.number("max_targets", 1) <= 1) {
                return refused(Code.CORPSE_PART_REQUIRED);
            }
            route = Route.DOMAIN;
        }
        boolean lasting = order.permanent() && definition.realmPrice() == RealmPrice.BOUND && TwohRealm.isInOwnRealm(writer);
        var params = new Parameters(decision.params().magnitude(), option, order.shape(), lasting, order.inputs());
        if (!definition.acceptsParameters(params.magnitude(), option, params.shape())) return refused(Code.LIMIT_REACHED);
        for (var input : params.inputs().entrySet()) {
            var field = mode.inputs().get(input.getKey());
            if (field == null || !field.accepts(input.getValue())) return refused(Code.WRONG_TARGET);
        }
        Code related = ExternalOverwriteTargets.related(writer, stand, primary, params, definition, rules,
                OperationSchema.Intent.NEUTRAL);
        if (related != Code.OK) return refused(related);

        var mark = bound.kind() == TargetKind.MARK || bound.kind() == TargetKind.STAND && !bound.inContact()
                ? Optional.ofNullable(bound.identity()) : Optional.<UUID>empty();
        var evidence = new WriteRequest.Evidence(mark, Optional.ofNullable(bound.contact()),
                TwohRealm.ownSessionId(writer), Optional.empty());
        var request = new WriteRequest(writer.serverLevel(), writer, writer.server.overworld().getGameTime(),
                order.id(), registration.handlerId(), subject, route, params, tier, evidence);
        try {
            return preview(stand, order, definition, primary, rules, schema, mode, registration.provider(), request, lasting);
        } catch (RuntimeException | LinkageError failure) {
            if (LOGGED_PLANS.add(order.id() + " " + cause(failure))) {
                LOGGER.error("[TWOH-OVERWRITE] Cannot plan {} with {}. Said once for this cause", order.id(),
                        registration.handlerId(), failure);
            }
            return refused(Code.DISABLED);
        }
    }

    /** What was thrown and where. Not its message, which may name another number or entity every time. */
    private static String cause(Throwable failure) {
        var trace = failure.getStackTrace();
        return trace.length == 0 ? failure.getClass().getName() : failure.getClass().getName() + " " + trace[0];
    }

    private static Prepared preview(StandEntity stand, TwohOverwriteOrder order, OverwriteOperationDefinition definition,
            Selection primary,
            OverwriteAvailability.Rules rules, OperationSchema schema, OperationSchema.Mode mode, OverwriteProvider provider,
            WriteRequest request, boolean lasting) {
        // Only the server-side plan knows the direction of a live change. An incomplete or refused mode
        // retains its declared intent. No preview, choice list or native reason is exposed before authorization.
        WritePlan result = schema.accepts(request.target().kind(), request.parameters()) ? provider.plan(request) : null;
        if (result instanceof Refusal && request.parameters().permanent()) {
            // Not every provider has a lasting write. The ordinary one costs the full price then and does not end with the arena.
            return preview(stand, order, definition, primary, rules, schema, mode, provider, notPermanent(request), lasting);
        }
        var intent = result instanceof Ready ready ? ready.price().intent() : mode.intent();
        var permission = ExternalOverwriteTargets.permission(request.writer(), definition, rules,
                primary.subject(), primary.entity(), intent);
        if (permission != Code.OK) return refused(permission);
        var parameters = result instanceof Ready ready ? ready.effective() : request.parameters();
        var related = ExternalOverwriteTargets.related(request.writer(), stand, primary, parameters, definition, rules, intent);
        if (related != Code.OK) return refused(related);
        ExternalOverwriteGroup group = null;
        if (result instanceof Ready ready) {
            if (!schema.accepts(request.target().kind(), parameters)
                    || !definition.acceptsParameters(parameters.magnitude(), parameters.option(), parameters.shape())
                    || !parameters.option().equals(request.parameters().option())
                    || !parameters.shape().equals(request.parameters().shape())
                    || request.parameters().permanent() && !parameters.permanent()) return refused(Code.WRONG_TARGET);
            // A provider can say of what has no way back that it lasts in any case. It costs the full price then.
            group = ExternalOverwriteGroup.evaluate(request, primary, definition, rules, ready, lasting || parameters.permanent());
            if (group.check().code() != Code.OK) return refused(group.check().code());
        }
        var choices = new LinkedHashMap<String, List<Choice>>();
        boolean missingChoice = false;
        for (var field : mode.inputs().entrySet()) {
            String name = field.getKey();
            var values = List.copyOf(provider.choices(request, name));
            if (!values.isEmpty()) choices.put(name, values);
            if (request.parameters().inputs().get(name) instanceof WriteRequest.Selection selected
                    && (field.getValue().choices().isEmpty() || !values.isEmpty())
                    && values.stream().noneMatch(choice -> choice.key().equals(selected.key()))) {
                missingChoice = true;
            }
            if (request.parameters().inputs().get(name) instanceof WriteRequest.RegistryId id && !values.isEmpty()
                    && values.stream().noneMatch(choice -> choice.key().equals(id.id().toString()))) missingChoice = true;
        }
        if (missingChoice || result == null) {
            return refused(Code.WRONG_TARGET, Detail.refused(null, choices));
        }
        if (result instanceof Refusal refusal) return refused(refusal, choices);
        if (!(result instanceof Ready ready) || group == null) return refused(Code.DISABLED);
        var effective = ready.effective();
        var blocked = ExternalLedger.check(forCapacity(request, group.check()), group.effective());
        if (blocked != null) return refused(blocked, choices);
        double stamina = ready.price().resourceCosts().getOrDefault(STAMINA, 0.0);
        if (stamina > 0) {
            var power = StandPower.get(request.writer());
            if (power == null || !power.isStaminaInfinite() && power.getStamina() < stamina) {
                return refused(new Refusal(Refusal.Code.INSUFFICIENT_RESOURCE), choices);
            }
        }
        Detail detail = new Detail(effective, group.effective().durationTicks(), group.affected(),
                ready.price().resourceCosts(), ready.preview().orElse(null), choices);
        if (!detail.encodable()) return refused(Code.DISABLED);
        Double clamped = TwohOverwriteWrites.clampedBy(order.magnitude(), effective.magnitude()) ? effective.magnitude() : null;
        var plan = new Plan(group.check(), request, group.effective(), primary.living(), detail, clamped,
                primary.stack(), OverwriteDefinitions.revision());
        return new Prepared(plan, provider, group.forProvider(ready), group.resisted());
    }

    private static WriteRequest notPermanent(WriteRequest request) {
        var asked = request.parameters();
        return new WriteRequest(request.level(), request.writer(), request.gameTime(), request.operationId(),
                request.handlerId(), request.target(), request.route(),
                new Parameters(asked.magnitude(), asked.option(), asked.shape(), false, asked.inputs()),
                request.tier(), request.evidence());
    }

    /** Quota replacement applies only to a bound overlay. Native planning still sees the actual caster session. */
    private static WriteRequest forCapacity(WriteRequest request, Check check) {
        var evidence = request.evidence();
        var binding = check.realmQuote().binding();
        if (evidence.realmSession().equals(binding)) return request;
        return new WriteRequest(request.level(), request.writer(), request.gameTime(), request.operationId(),
                request.handlerId(), request.target(), request.route(), request.parameters(), request.tier(),
                new WriteRequest.Evidence(evidence.mark(), evidence.contact(), binding, Optional.empty()));
    }

    /** Never redeem a quote for a replacement target, another generation, or a more expensive selection. */
    static boolean matches(@Nullable Plan quoted, @Nullable Plan current) {
        if (!sameWrite(quoted, current) || !quoted.request().target().equals(current.request().target())) return false;
        var a = quoted.ready();
        var b = current.ready();
        if (!a.dependency().equals(b.dependency()) || !a.price().equals(b.price())
                || a.participants().size() != b.participants().size()) return false;
        for (int i = 0; i < a.participants().size(); i++) {
            var old = a.participants().get(i);
            var fresh = b.participants().get(i);
            if (!old.subject().equals(fresh.subject()) || !old.conflictKey().equals(fresh.conflictKey())
                    || !old.generation().equals(fresh.generation()) || !durationMatches(
                    old.durationTicks().orElse(a.durationTicks()), fresh.durationTicks().orElse(b.durationTicks()))) return false;
        }
        return true;
    }

    /**
     * As {@link #matches}, except that people may have come into or left an area, and that what the writer has spoken his
     * line for may have moved on in him meanwhile, as long as it costs no more.
     *
     * @param spoken whether {@code quoted} is what the charge began with that ends now
     */
    static boolean redeems(@Nullable Plan quoted, @Nullable Plan current, boolean spoken) {
        return matches(quoted, current) || sameWrite(quoted, current)
                && (spoken || quoted.request().target().kind() == Kind.AREA && current.request().target().kind() == Kind.AREA)
                && costsNoMore(quoted.ready().price(), current.ready().price());
    }

    private static boolean costsNoMore(PriceTerms quoted, PriceTerms current) {
        return current.intent() == quoted.intent() && current.resourceCosts().entrySet().stream()
                .allMatch(cost -> cost.getValue() <= quoted.resourceCosts().getOrDefault(cost.getKey(), 0.0));
    }

    /** The same write with the same strength for the same writer at no higher price, whoever it reaches. */
    private static boolean sameWrite(@Nullable Plan quoted, @Nullable Plan current) {
        if (quoted == null || current == null || quoted.check().code() != Code.OK || current.check().code() != Code.OK
                || quoted.revision() != current.revision() || current.check().cost() > quoted.check().cost()
                || quoted.target() != current.target() || !sameStack(quoted.stack(), current.stack())) return false;
        var before = quoted.request();
        var now = current.request();
        if (before.writer() != now.writer() || before.level() != now.level()
                || !before.operationId().equals(now.operationId()) || !before.handlerId().equals(now.handlerId())
                || before.route() != now.route()
                || !before.parameters().equals(now.parameters()) || !before.evidence().equals(now.evidence())
                || !before.tier().equals(now.tier()) || !Objects.equals(quoted.clampedTo(), current.clampedTo())) return false;
        var original = quoted.check().realmQuote();
        var actual = current.check().realmQuote();
        if (actual.factor() > original.factor() || !actual.binding().equals(original.binding())) return false;
        return quoted.ready().effective().equals(current.ready().effective())
                && durationMatches(quoted.ready().durationTicks(), current.ready().durationTicks());
    }

    private static boolean durationMatches(long quoted, long current) {
        return current == quoted || current > 0 && current < quoted;
    }

    private static boolean sameStack(@Nullable TwohItemWriteTarget before, @Nullable TwohItemWriteTarget now) {
        if (before == null || now == null) return before == now;
        return before.reference() == now.reference() && before.selected() == now.selected()
                && ItemStack.matches(before.snapshot(), now.snapshot());
    }

    static ResultCode commit(ServerPlayer writer, Plan quoted, Bound bound, TwohOverwriteOrder order) {
        var before = plan(writer, bound, order);
        if (before.check().code() != Code.OK) return TwohOverwriteChecks.refusedWrite(before.check().code());
        if (!matches(quoted, before)) {
            return before.check().cost() > quoted.check().cost() ? ResultCode.PRICE_CHANGED : ResultCode.TARGET_LOST;
        }
        var event = new RealityOverwriteEvent.Pre(writer, order.id(), before.target(), before.check().cost());
        if (NeoForge.EVENT_BUS.post(event).isCanceled()) return ResultCode.REFUSED_PROTECTED;

        // A protection listener can change participants or the writer's powers.
        var prepared = prepare(writer, bound, order);
        var current = prepared.plan();
        if (current.check().code() != Code.OK) return TwohOverwriteChecks.refusedWrite(current.check().code());
        if (before.check().cost() != current.check().cost()) return ResultCode.PRICE_CHANGED;
        if (!matches(before, current)) return ResultCode.TARGET_LOST;
        var request = current.request();
        long now = request.gameTime();
        long duration = current.ready().durationTicks();
        if (duration > 0 && now > Long.MAX_VALUE - duration) return ResultCode.REFUSED;
        var expiry = duration == 0 ? OptionalLong.empty() : OptionalLong.of(now + duration);
        var context = new ApplyContext(request, UUID.randomUUID(), now, expiry, current.check().realmQuote().binding());
        long amount = current.check().cost();
        if (!TwohSoulEnergy.trySpend(writer, amount)) return ResultCode.NO_SOULS;
        ResultCode result = apply(prepared, context, amount);
        if (result != ResultCode.SUCCESS) return result;

        journal(request, current.ready());
        for (var target : prepared.resisted()) CorpseMiracles.showResistance(writer, target);
        NeoForge.EVENT_BUS.post(new RealityOverwriteEvent.Post(writer, order.id(), current.target(), amount));
        return ResultCode.SUCCESS;
    }

    private static ResultCode apply(Prepared prepared, ApplyContext context, long amount) {
        var request = context.request();
        var writer = request.writer();
        var plan = prepared.plan().ready();
        var power = plan.price().resourceCosts().containsKey(STAMINA) ? StandPower.get(writer) : null;
        float stamina = power == null ? 0 : power.getStamina();
        boolean committed = false;
        Receipt receipt = null;
        try {
            var result = prepared.provider().apply(context, prepared.nativePlan());
            if (result instanceof Refusal refusal) {
                return TwohOverwriteChecks.refusedWrite(OverwriteAvailability.refusal(refusal.code()));
            }
            if (!(result instanceof Receipt applied)) return ResultCode.REFUSED;
            receipt = applied;
            var schema = OverwriteDefinitions.current().schema(request.operationId());
            if (schema == null || receipt.version() != schema.receiptVersion()) return ResultCode.REFUSED;
            committed = ExternalLedger.commit(context, plan, receipt, amount);
            return committed ? ResultCode.SUCCESS : ResultCode.REFUSED;
        } catch (RuntimeException | LinkageError failure) {
            LOGGER.error("[TWOH-OVERWRITE] Cannot commit {} using {}", request.operationId(), request.handlerId(), failure);
            return ResultCode.REFUSED;
        } finally {
            if (!committed) {
                if (receipt != null) rollback(prepared.provider(), context, plan, receipt);
                // Providers own their native costs. A failed publication must also undo a debit made by apply.
                if (power != null && power.getStamina() < stamina) power.setStamina(stamina);
                TwohSoulEnergy.add(writer, amount);
            }
        }
    }

    private static void rollback(OverwriteProvider provider, ApplyContext context, Ready plan, Receipt receipt) {
        var request = context.request();
        var restore = new RestoreContext(request.server(), context.recordId(), request.writer().getUUID(),
                request.operationId(), request.handlerId(), plan.effective(), plan.participants(), plan.dependency(),
                context.gameTime(), context.expiresAt(), context.realmSession(), context.gameTime(),
                Optional.of(request.writer()), RestoreContext.Reason.CLEANUP);
        try {
            var outcome = provider.restore(restore, receipt);
            if (outcome != RestoreOutcome.RESTORED && outcome != RestoreOutcome.FINISHED) {
                LOGGER.error("[TWOH-OVERWRITE] Rollback of {} returned {}", context.recordId(), outcome);
            }
        } catch (RuntimeException | LinkageError failure) {
            LOGGER.error("[TWOH-OVERWRITE] Rollback failed for {}", context.recordId(), failure);
        }
    }

    private static void journal(WriteRequest request, Ready plan) {
        int limit = TwohConfig.value(TwohConfig.REWIND_JOURNAL_MAX_ENTRIES);
        var affected = new HashSet<UUID>();
        for (var member : plan.participants()) {
            switch (member.subject()) {
                case SubjectRef.Entity entity -> affected.add(entity.entityId());
                case SubjectRef.Item item -> affected.add(item.holder());
                case SubjectRef.Stand stand -> {
                    affected.add(stand.userId());
                    stand.manifestation().ifPresent(affected::add);
                }
                // A world overlay changes no block at its origin.
                case SubjectRef.Area ignored -> {}
            }
        }
        for (var id : affected) TwohRewindJournal.recordLasting(request.level(), id, limit, request.writer().getUUID());
    }
}
