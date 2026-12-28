package rotp.addons.twoh;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.OptionalLong;
import java.util.Set;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import org.jetbrains.annotations.Nullable;
import rotp.addons.twoh.ExternalOverwriteTargets.Selection;
import rotp.addons.twoh.TwohOverwriteRuntime.Check;
import rotp.addons.twoh.overwrite.OverwriteAvailability;
import rotp.addons.twoh.overwrite.OverwriteAvailability.Code;
import rotp.addons.twoh.overwrite.CorpseMiracles;
import rotp.addons.twoh.overwrite.OverwriteCost;
import rotp.addons.twoh.overwrite.OverwriteOperationDefinition;
import rotp.addons.twoh.overwrite.OverwriteOperationDefinition.Category;
import rotp.addons.twoh.overwrite.OverwriteOperationDefinition.RealmPrice;
import rotp.addons.twoh.overwrite.limits.TwohCorpseLimits;
import rotp.addons.twoh.overwrite.revive.ReviveSnapshot;
import rotp.addons.twoh.realm.RealmPricing;
import rotp.core.api.overwrite.OperationSchema.Intent;
import rotp.core.api.overwrite.SubjectRef;
import rotp.core.api.overwrite.WritePlan.Participant;
import rotp.core.api.overwrite.WritePlan.Ready;
import rotp.core.api.overwrite.WriteRequest;

/** Host decisions for a single, indivisible native grant, including every additional participant. */
record ExternalOverwriteGroup(Check check, Ready effective, int affected, Set<LivingEntity> resisted) {
    private static ExternalOverwriteGroup refused(Code code) {
        return new ExternalOverwriteGroup(new Check(code, -1), null, 0, Set.of());
    }

    /** @param lasting what he answered, also where the provider knows no lasting write and is asked for its ordinary one */
    static ExternalOverwriteGroup evaluate(WriteRequest request, Selection primary, OverwriteOperationDefinition definition,
            OverwriteAvailability.Rules rules, Ready raw, boolean lasting) {
        var writer = request.writer();
        var intent = raw.price().intent();
        var subjects = new LinkedHashMap<SubjectRef, Entity>();
        for (var member : raw.participants()) {
            var subject = member.subject();
            if (subjects.containsKey(subject)) continue;
            var entity = ExternalOverwriteTargets.entity(writer, subject);
            var allowed = ExternalOverwriteTargets.permission(writer, definition, rules, subject, entity, intent);
            if (allowed != Code.OK) return refused(allowed);
            subjects.put(subject, entity);
        }
        var params = new TwohCorpseLimits.Params(raw.effective().magnitude(), raw.effective().option(), subjects.size());
        var decision = TwohCorpseLimits.check(writer, definition, params);
        if (decision.status() == TwohCorpseLimits.Status.DENY) {
            return refused(TwohOverwriteChecks.corpseRefusal(decision));
        }
        // Providers select up to the tier limit in plan(). Trimming a finished group would split its native receipt.
        if (decision.status() == TwohCorpseLimits.Status.CLAMP) return refused(Code.LIMIT_REACHED);

        var realm = realm(writer, primary, definition.realmPrice(), lasting, subjects);
        var formula = TwohOverwriteView.cost();
        boolean living = definition.category() == Category.LIVING && !definition.group().equals("corpse");
        boolean beneficial = intent == Intent.BENEFICIAL;
        double primaryFactor = factor(formula, living, primary.living(), beneficial);
        var factors = new ArrayList<Double>(subjects.size());
        var resisted = new LinkedHashSet<LivingEntity>();
        for (var entry : subjects.entrySet()) {
            var entity = entry.getValue();
            factors.add(factor(formula, living, entity, beneficial));
            if (intent == Intent.HOSTILE && entity instanceof LivingEntity target
                    && (definition.kind() == OverwriteOperationDefinition.Kind.STATE || raw.durationTicks() > 0)
                    && CorpseMiracles.resists(writer, target)) {
                resisted.add(target);
            }
        }
        var terms = raw.price();
        String selector = definition.options().contains(terms.baseSelector())
                ? terms.baseSelector() : raw.effective().option();
        double base = definition.optionBaseCost(selector);
        var curve = definition.magnitude();
        double magnitude = curve == null ? 1.0
                : OverwriteCost.magnitudeFactor(raw.effective().magnitude(), curve.reference(), curve.exponent());
        double multiplier = switch (definition.category()) {
            case LIVING -> TwohOverwriteView.multiplier();
            case BLOCK -> TwohOverwriteView.blockMultiplier();
            default -> TwohConfig.value(TwohConfig.SOUL_COST_MULTIPLIER);
        };
        long souls = formula.external(base, magnitude, terms.factor(), terms.units(), primaryFactor, factors,
                realm.factor(), multiplier).souls();

        long latest = 0;
        boolean untimed = false;
        var participants = new ArrayList<Participant>(raw.participants().size());
        for (var member : raw.participants()) {
            long duration = member.durationTicks().orElse(raw.durationTicks());
            if (resisted.contains(subjects.get(member.subject()))) {
                duration = CorpseMiracles.resistedDuration(duration);
                member = new Participant(member.subject(), member.conflictKey(), member.generation(), OptionalLong.of(duration));
            }
            participants.add(member);
            if (duration == 0) untimed = true;
            latest = Math.max(latest, duration);
        }
        // A cached quote carries only the public plan and the server-side generation guards.
        Ready adjusted = new Ready(raw.effective(), untimed ? 0 : latest, terms, participants, raw.dependency(),
                raw.preview(), new CompoundTag());
        return new ExternalOverwriteGroup(new Check(Code.OK, souls, realm), adjusted, subjects.size(), Set.copyOf(resisted));
    }

    /** Preserve the native equality guard whenever the common ApplyContext deadline expresses the whole adjustment. */
    Ready forProvider(Ready raw) {
        if (resisted.isEmpty() || effective.participants().stream().allMatch(member ->
                member.durationTicks().orElse(raw.durationTicks()) == effective.durationTicks())) return raw;
        return new Ready(raw.effective(), effective.durationTicks(), raw.price(), effective.participants(),
                raw.dependency(), raw.preview(), raw.nativePlan());
    }

    private static double factor(OverwriteCost formula, boolean livingPrice, @Nullable Entity entity, boolean beneficial) {
        if (!livingPrice || !(entity instanceof LivingEntity target)) return 1;
        var kind = TwohOverwriteView.livingKind(ReviveSnapshot.kindBitsOf(target));
        return formula.livingFactor(kind, target.getMaxHealth(), beneficial);
    }

    private static RealmPricing.Quote realm(ServerPlayer writer, Selection primary, RealmPrice mode,
            boolean lasting, Map<SubjectRef, Entity> members) {
        // What is over at once has no share on a thing in the hand, as on a drop.
        if (mode == RealmPrice.EVENT && primary.subject().kind() == SubjectRef.Kind.HELD_ITEM) return RealmPricing.FULL_PRICE;
        var quote = realm(writer, primary.subject(), primary.entity(), mode, lasting);
        for (var member : members.entrySet()) {
            if (!quote.equals(realm(writer, member.getKey(), member.getValue(), mode, lasting))) return RealmPricing.FULL_PRICE;
        }
        return quote;
    }

    private static RealmPricing.Quote realm(ServerPlayer writer, SubjectRef member, @Nullable Entity entity, RealmPrice mode,
            boolean lasting) {
        return member instanceof SubjectRef.Area place && place.dimension().equals(writer.level().dimension().location())
                ? RealmPricing.written(writer, mode, null, place.origin(), lasting) : RealmPricing.quote(writer, entity, mode, lasting);
    }
}
