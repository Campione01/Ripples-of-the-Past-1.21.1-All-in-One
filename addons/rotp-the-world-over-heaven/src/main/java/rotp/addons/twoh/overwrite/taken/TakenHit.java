package rotp.addons.twoh.overwrite.taken;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

import net.minecraft.core.Holder;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.food.FoodData;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import rotp.core.api.entity.PlayerForms;

/** One blow: everything the body lost to it since the look before its first hit, and the way to give that back. */
final class TakenHit {
    /** Hunger by itself takes at most this much in one tick, and cold gives as much. */
    private static final float NATURAL_STEP = 1.01F;

    /** When a change was seen: in the hit's tick before it, while it ran, or in the rest of the tick. */
    enum Phase { BEFORE, DURING, AFTER }

    private final int id;
    private final BodySample before;
    private final long begunAt;
    private final TakenEffects effects = new TakenEffects();
    private final TakenGear gear = new TakenGear();
    private final TakenPlace place;
    private HitSource source;
    private long struckAt;
    private int hits;
    private float healthBefore;
    private float absorptionBefore;
    private float health;
    private float absorption;
    private int foodBefore;
    private float saturationBefore;
    private int food;
    private float saturation;
    private int fireBefore;
    private int fire;
    private boolean lit;
    private int frost;

    TakenHit(int id, HitSource source, BodySample before, long clock) {
        this.id = id;
        this.source = source;
        this.before = before;
        begunAt = clock;
        struckAt = clock;
        place = new TakenPlace(before);
        healthBefore = before.health();
        absorptionBefore = before.absorption();
        foodBefore = before.food();
        saturationBefore = before.saturation();
        fireBefore = Math.max(0, before.fire());
    }

    int id() { return id; }
    HitSource source() { return source; }
    BodySample before() { return before; }
    TakenEffects effects() { return effects; }
    TakenGear gear() { return gear; }
    TakenPlace place() { return place; }
    boolean burns() { return fire > 0; }
    boolean freezes() { return frost > 0; }

    long age(long clock) {
        return clock - struckAt;
    }

    /** One blow never reaches over more than the time in which it can be taken back. */
    boolean open(long clock, TakenHitRules rules) {
        return clock - begunAt <= rules.windowTicks();
    }

    boolean joins(HitSource next, long clock, TakenHitRules rules) {
        return source.key().equals(next.key()) && open(clock, rules)
                && age(clock) <= (next.lasting() ? rules.joinTicksWithoutAttacker() : rules.joinTicks());
    }

    void strike(HitSource by, long clock) {
        source = by;
        struckAt = clock;
        hits++;
    }

    /** What the body regained before this hit reached it is the blow's to give back too. */
    void met(BodySample now) {
        healthBefore = Math.max(healthBefore, now.health());
        absorptionBefore = Math.max(absorptionBefore, now.absorption());
    }

    /** A fire that no known blow lit is all of its own. */
    void burn(int ticks) {
        fireBefore = 0;
        fire = ticks;
        lit = true;
    }

    void lose(ServerPlayer player, BodySample last, BodySample now, Phase phase, Map<Holder<MobEffect>, UUID> givers,
            boolean totem, long clock) {
        // Another form or a lower maximum takes health along that nobody struck away.
        if (Objects.equals(last.form(), now.form()) && (phase != Phase.BEFORE || last.health() <= now.maxHealth())) {
            health += Math.max(0, last.health() - now.health());
            // The end of an absorption effect takes its points as well.
            if (phase == Phase.DURING || now.maxAbsorption() >= last.maxAbsorption()) {
                absorption += Math.max(0, last.absorption() - now.absorption());
                // The effect behind golden hearts ends by itself, a tick after the last of them.
                if (last.absorption() > 0 && now.absorption() == 0) effects.take(last.effects().get(MobEffects.ABSORPTION), clock);
            }
        }
        if (last.food() - now.food() + last.saturation() - now.saturation() > NATURAL_STEP) {
            food += Math.max(0, last.food() - now.food());
            saturation += Math.max(0, last.saturation() - now.saturation());
        }
        if (now.fire() > Math.max(0, last.fire())) {
            fire = now.fire();
            lit = true;
        }
        if (now.frost() - last.frost() > NATURAL_STEP) frost += now.frost() - last.frost();
        effects.compare(last, now, source.attacker(), givers, phase == Phase.DURING || totem, clock);
        // What moved the body before the hit was not the hit.
        if (phase != Phase.BEFORE) place.compare(player, last, now);
    }

    void follow(ServerPlayer player, boolean paused) {
        effects.follow(player);
        fire = player.getRemainingFireTicks() > fire ? 0 : Math.max(0, player.getRemainingFireTicks());
        frost = Math.min(frost, player.getTicksFrozen());
        if (!paused) place.follow(player);
    }

    boolean isEmpty(TakenHitRules rules) {
        return points() == 0 && effects.isEmpty() && gear.isEmpty() && fire == 0 && frost == 0 && food == 0 && saturation == 0
                && !place.inFlight() && !place.thrown(rules);
    }

    /** Whether anything of it is still there to take back. */
    boolean returns(ServerPlayer player, TakenHitRules rules, long clock) {
        return rounded(back(player, clock)) > 0 || !gear.isEmpty() || fire > 0 || frost > 0 || effects.returns(player, clock)
                || foodBack(player.getFoodData()) > 0 || saturationBack(player.getFoodData()) > 0
                || place.returns(player, rules) || StandHolds.any(player, this);
    }

    float points() {
        return rounded(health + absorption);
    }

    /** The points that would come back now: healing since then counts, and never more than there was before. */
    private float back(ServerPlayer player, long clock) {
        // Golden hearts need their effect: the one on the body, or the one that comes back with them.
        float most = Math.max(player.getMaxAbsorption(), effects.bringsBack(MobEffects.ABSORPTION, clock) ? before.maxAbsorption() : 0);
        // Those that came with the blow, from a totem, go with it.
        float golden = effects.brought(MobEffects.ABSORPTION) ? 0 : player.getAbsorptionAmount();
        float absorptionBack = back(golden, absorption, Math.min(absorptionBefore, most));
        return healthBack(player) + absorptionBack;
    }

    private float healthBack(ServerPlayer player) {
        // Another form has another maximum and took its health along in proportion.
        boolean sameForm = Objects.equals(before.form(), PlayerForms.form(player).orElse(null)) || before.maxHealth() <= 0;
        float scale = sameForm ? 1 : player.getMaxHealth() / before.maxHealth();
        // A maximum that the blow lowered rises again with the end of what lowered it.
        boolean rises = sameForm && (source.power() || effects.gave());
        float most = rises ? Math.max(player.getMaxHealth(), before.maxHealth()) : player.getMaxHealth();
        return back(player.getHealth(), health * scale, Math.min(healthBefore * scale, most));
    }

    private static float back(float now, float lost, float before) {
        return Math.max(0, Math.min(now + lost, before) - now);
    }

    private int foodBack(FoodData hunger) {
        return (int) back(hunger.getFoodLevel(), food, foodBefore);
    }

    private float saturationBack(FoodData hunger) {
        return back(hunger.getSaturationLevel(), saturation, saturationBefore);
    }

    private static float rounded(float points) {
        return Math.round(points * 100) / 100F;
    }

    TakenHitView view(ServerPlayer player, TakenHitRules rules, long clock, boolean paused) {
        float back = rounded(back(player, clock));
        return new TakenHitView(id, Math.max(1, hits), points(), back, rules.price(player, back),
                (int) Math.max(0, rules.windowTicks() - age(clock)), rules.windowTicks(), paused, source.kind(),
                Optional.ofNullable(source.who()), source.what());
    }

    /** Null when nothing of it could be taken back. The later blows then found the body with what this one gives back. */
    @Nullable
    TakenHitResult undo(ServerPlayer player, TakenHitRules rules, long clock, List<TakenHit> later) {
        // Whatever somebody renewed since the last tick is not the blow's any more.
        effects.follow(player);
        float most = back(player, clock);
        boolean held = StandHolds.any(player, this);
        boolean stateLeft = StandHolds.end(player, this);
        boolean changed = held && !StandHolds.any(player, this);
        changed |= effects.clear(player);
        float absorbed = player.getAbsorptionAmount();
        changed |= effects.bringBack(player, clock);
        if (fire > 0 && player.getRemainingFireTicks() <= fire) {
            player.setRemainingFireTicks((int) Math.max(0, fireBefore - (clock - begunAt)));
            changed = true;
        }
        if (frost > 0) {
            player.setTicksFrozen(Math.max(0, player.getTicksFrozen() - frost));
            changed = true;
        }
        // Counted from the body itself: a point it cannot hold is none that came back.
        float hurt = player.getHealth();
        player.setHealth(hurt + Math.min(healthBack(player), most));
        float healthBack = player.getHealth() - hurt;
        player.setAbsorptionAmount(absorbed + Math.min(back(absorbed, absorption, absorptionBefore), most - healthBack));
        float absorptionBack = player.getAbsorptionAmount() - absorbed;
        var hunger = player.getFoodData();
        int foodBack = foodBack(hunger);
        float saturationBack = saturationBack(hunger);
        if (foodBack > 0 || saturationBack > 0) {
            hunger.setFoodLevel(hunger.getFoodLevel() + foodBack);
            hunger.setSaturation(hunger.getSaturationLevel() + saturationBack);
            changed = true;
        }
        for (TakenHit hit : later) {
            hit.healthBefore += healthBack;
            hit.absorptionBefore += absorptionBack;
            hit.foodBefore += foodBack;
            hit.saturationBefore += saturationBack;
            if (lit) hit.fireBefore = (int) Math.min(hit.fireBefore, Math.max(0, fireBefore - (hit.begunAt - begunAt)));
            hit.effects.forget(effects);
        }
        var restored = gear.restore(player);
        boolean flying = place.inFlight();
        boolean away = place.returns(player, rules);
        boolean placed = away && place.bringBack(player);
        if (flying && !placed) {
            player.setDeltaMovement(Vec3.ZERO);
            player.resetFallDistance();
            player.hurtMarked = true;
        }
        float points = rounded(healthBack + absorptionBack);
        return points > 0 || changed || placed || flying || restored != TakenGear.Restored.NONE
                ? new TakenHitResult(points, rules.price(player, points), away && !placed,
                        restored != TakenGear.Restored.ALL && !gear.isEmpty(), stateLeft) : null;
    }
}
