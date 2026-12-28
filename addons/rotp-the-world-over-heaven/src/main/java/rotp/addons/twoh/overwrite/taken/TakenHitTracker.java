package rotp.addons.twoh.overwrite.taken;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Predicate;

import net.minecraft.core.Holder;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;
import rotp.addons.twoh.overwrite.taken.TakenHit.Phase;
import rotp.core.api.time.EntityTimeRates;
import rotp.core.subsystems.timestop.TimeStopState;

/**
 * Watches one holder's body: what changed between two looks at it belongs to the hit in between, also when it went past
 * the damage events. Its clock stands while the holder is held in stopped time.
 */
final class TakenHitTracker {
    private static int lastId;

    private final ServerPlayer player;
    /** In the order of their last hits. */
    private final List<TakenHit> hits = new ArrayList<>();
    private final Deque<Attempt> attempts = new ArrayDeque<>();
    private final List<WornPiece> worn = new ArrayList<>();
    private final Map<Holder<MobEffect>, UUID> givers = new HashMap<>();
    private BodySample last;
    private long clock;
    private boolean paused;
    /** The hit that this tick's changes belong to since it came; null before the first one, or when that is no blow. */
    @Nullable private TakenHit current;
    private boolean struck;
    private boolean totem;
    @Nullable private TakenHit held;
    private long heldAt;
    @Nullable private TakenHitView told;
    private long toldAt;
    /** What the client was told before: a press on its way can still mean that one. */
    private int toldBefore;
    private long toldBeforeUntil;
    private boolean tellAgain;

    /** A hit on its way. Without a source of its own it only goes on with an earlier blow. */
    private record Attempt(DamageSource source, @Nullable TakenHit hit, @Nullable HitSource by) {}

    TakenHitTracker(ServerPlayer player) {
        this.player = player;
        last = BodySample.of(player);
    }

    ServerPlayer player() {
        return player;
    }

    void incoming(DamageSource source) {
        BodySample now = BodySample.of(player);
        if (struck) {
            boolean kindles = source.is(DamageTypeTags.IS_FIRE)
                    || source.getDirectEntity() != null && source.getDirectEntity().isOnFire();
            credit(current, kindles ? now.withFire(last.fire()) : now, Phase.AFTER);
        } else {
            worn.addAll(WornPiece.armour(player));
        }
        Attempt attempt = attempt(source);
        credit(attempt.hit(), now, Phase.BEFORE);
        if (attempt.hit() != null) attempt.hit().met(now);
        attempts.push(attempt);
        current = attempt.hit();
        struck = true;
    }

    void landed(DamageSource source) {
        if (attempts.stream().noneMatch(attempt -> attempt.source() == source)) return;
        Attempt attempt = attempts.pop();
        while (attempt.source() != source) attempt = attempts.pop();
        TakenHit hit = attempt.hit();
        credit(hit, BodySample.of(player), Phase.DURING);
        current = hit;
        if (hit != null && attempt.by() != null) {
            hit.strike(attempt.by(), clock);
            hits.remove(hit);
            hits.add(hit);
        }
    }

    private Attempt attempt(DamageSource reported) {
        DamageSource source = HitSource.unlinked(reported);
        if (HitSource.isNone(player, source)) return new Attempt(reported, null, null);
        TakenHitRules rules = TakenHitRules.current();
        var effect = TakenEffects.dealing(player, source);
        if (effect != null || source.is(DamageTypes.ON_FIRE)) {
            HitSource alone = HitSource.running(player, source, effect);
            TakenHit hit = newest(other -> other.source().running() ? other.source().key().equals(alone.key()) && other.open(clock, rules)
                    : effect != null ? other.effects().brought(effect) : other.burns());
            if (hit != null && !hit.source().running()) return new Attempt(reported, hit, null);
            if (hit == null) hit = begin(alone);
            if (effect != null) hit.effects().give(player.getEffect(effect), null, clock);
            else hit.burn(player.getRemainingFireTicks());
            return new Attempt(reported, hit, alone);
        }
        if (source.is(DamageTypes.FREEZE)) {
            TakenHit hit = newest(TakenHit::freezes);
            if (hit != null) return new Attempt(reported, hit, null);
        }
        if (source.getEntity() == null && (source.is(DamageTypeTags.IS_FALL) || source.is(DamageTypes.FLY_INTO_WALL))) {
            TakenHit hit = newest(other -> other.place().inFlight());
            if (hit != null) return new Attempt(reported, hit, hit.source());
        }
        HitSource by = HitSource.of(player, source);
        if (by == null) return new Attempt(reported, null, null);
        TakenHit joined = newest(other -> other != held && other.joins(by, clock, rules));
        return new Attempt(reported, joined != null ? joined : begin(by), by);
    }

    private TakenHit begin(HitSource source) {
        TakenHit hit = new TakenHit(++lastId, source, last, clock);
        hits.add(hit);
        return hit;
    }

    @Nullable
    private TakenHit newest(Predicate<TakenHit> which) {
        for (int index = hits.size() - 1; index >= 0; index--) {
            if (which.test(hits.get(index))) return hits.get(index);
        }
        return null;
    }

    private void credit(@Nullable TakenHit hit, BodySample now, Phase phase) {
        worn.forEach(piece -> piece.compare(hit));
        if (hit != null) hit.lose(player, last, now, phase, givers, totem, clock);
        last = now;
    }

    void wears(EquipmentSlot slot, ItemStack stack, boolean totem) {
        if (worn.stream().noneMatch(piece -> piece.is(stack))) worn.add(new WornPiece(slot, stack, totem));
        this.totem |= totem;
    }

    void pushed(double blocksPerTick) {
        if (current != null) current.place().push(blocksPerTick);
    }

    /** A jump of the body's own is no throw. */
    void jumped() {
        last = last.withMotion(player.getDeltaMovement());
    }

    void given(Holder<MobEffect> effect, @Nullable UUID giver) {
        if (giver == null) givers.remove(effect);
        else givers.put(effect, giver);
    }

    /** Brings the record up to this moment, before something that is no blow changes the body. */
    void look() {
        if (struck) credit(current, BodySample.of(player), Phase.AFTER);
    }

    /** What changed since the last look is nobody's blow. */
    void overlook() {
        credit(null, BodySample.of(player), Phase.AFTER);
    }

    void tickEnd() {
        if (player.isDeadOrDying()) {
            clear();
        } else {
            BodySample now = BodySample.of(player);
            if (struck) credit(current, now, Phase.AFTER);
            else unseen(now);
        }
        attempts.clear();
        worn.clear();
        givers.clear();
        current = null;
        struck = false;
        totem = false;
        paused = TimeStopState.shouldFreezeOnServer(player) || EntityTimeRates.isPersonallyFrozen(player)
                || !player.level().tickRateManager().runsNormally();
        if (!paused) clock++;
        TakenHitRules rules = TakenHitRules.current();
        for (TakenHit hit : hits) hit.follow(player, paused);
        if (held != null && clock - heldAt > rules.windowTicks()) held = null;
        if (!hits.isEmpty()) {
            drop(hits.stream().filter(hit -> hit != held
                    && (hit.age(clock) > rules.windowTicks() + rules.graceTicks() || hit.isEmpty(rules))).toList());
        }
        tell();
    }

    /** A loss without any hit in the tick: the last blow's, if it was just now, or one of an unknown kind. */
    private void unseen(BodySample now) {
        TakenHitRules rules = TakenHitRules.current();
        boolean lost = now.health() < last.health()
                || now.absorption() < last.absorption() && now.maxAbsorption() >= last.maxAbsorption();
        if (lost && Objects.equals(now.form(), last.form())) {
            TakenHit hit = newest(other -> other != held && !other.source().running() && other.age(clock) <= rules.joinTicks());
            // Health above a lowered maximum is cut off, often a tick later. A blow did that only if it lowered the maximum.
            boolean cutOff = last.health() > now.maxHealth();
            if (hit == null && !cutOff) {
                hit = begin(HitSource.UNKNOWN);
                hit.strike(HitSource.UNKNOWN, clock);
            }
            if (hit != null && (!cutOff || hit.before().maxHealth() > now.maxHealth())) {
                credit(hit, now, Phase.AFTER);
                return;
            }
        }
        givers.forEach((effect, giver) -> {
            var came = now.effects().get(effect);
            var before = last.effects().get(effect);
            TakenHit hit = came == null || !TakenEffects.renewed(before, came) ? null
                    : newest(other -> giver.equals(other.source().attacker()) && other.age(clock) <= rules.joinTicks());
            if (hit != null) hit.effects().give(came, before, clock);
        });
        last = now;
    }

    private void drop(List<TakenHit> over) {
        if (over.isEmpty()) return;
        hits.removeAll(over);
        over.forEach(hit -> hit.gear().release(player, hits));
    }

    void clear() {
        held = null;
        current = null;
        drop(List.copyOf(hits));
        last = BodySample.of(player);
    }

    void tellAgain() {
        tellAgain = true;
    }

    /** The holder is none any more: their client forgets the offer too. */
    void end() {
        clear();
        tell();
    }

    /** The newest blow that took points, else the newest one that a known blow did not bring, else any. */
    @Nullable
    private TakenHit newest() {
        if (held != null) return held;
        TakenHit hit = newest(other -> other.points() > 0 && !other.source().running());
        if (hit == null) hit = newest(other -> other.points() > 0);
        return hit != null ? hit : newest(other -> true);
    }

    /** Null when there is no blow, or nothing of it is left to take back. */
    @Nullable
    private TakenHit offered() {
        look();
        TakenHit hit = newest();
        return hit != null && hit.returns(player, TakenHitRules.current(), clock) ? hit : null;
    }

    private Optional<TakenHitView> view(@Nullable TakenHit hit) {
        return hit == null ? Optional.empty()
                : Optional.of(hit.view(player, TakenHitRules.current(), clock, paused));
    }

    private void tell() {
        if (hits.isEmpty() && told == null && !tellAgain) return;
        TakenHitView view = view(offered()).orElse(null);
        if (tellAgain || (view == null ? told != null : told == null || view.differs(told, (int) (clock - toldAt)))) {
            new TakenHitPayload(Optional.ofNullable(view)).send(player);
            if (told != null && (view == null || view.id() != told.id())) {
                toldBefore = told.id();
                toldBeforeUntil = clock + TakenHitRules.current().graceTicks();
            }
            told = view;
            toldAt = clock;
            tellAgain = false;
        }
    }

    Optional<TakenHitView> offer() {
        return view(offered());
    }

    Optional<TakenHitView> hold(int id) {
        TakenHit hit = offered();
        if (hit == null || hit.id() != id) {
            hit = toldBefore != id || clock > toldBeforeUntil ? null
                    : newest(other -> other.id() == id && other.returns(player, TakenHitRules.current(), clock));
        }
        if (hit != null && hit != held) {
            held = hit;
            heldAt = clock;
        }
        return view(hit);
    }

    void release() {
        held = null;
    }

    Optional<TakenHitResult> undo() {
        TakenHit hit = offered();
        held = null;
        if (hit == null) return Optional.empty();
        int place = hits.indexOf(hit);
        List<TakenHit> later = List.copyOf(hits.subList(place + 1, hits.size()));
        TakenHitResult result = hit.undo(player, TakenHitRules.current(), clock, later);
        // Used once, and nothing older than it is offered any more.
        drop(List.copyOf(hits.subList(0, place + 1)));
        if (!hits.contains(current)) current = null;
        last = BodySample.of(player);
        tell();
        return Optional.ofNullable(result);
    }
}
