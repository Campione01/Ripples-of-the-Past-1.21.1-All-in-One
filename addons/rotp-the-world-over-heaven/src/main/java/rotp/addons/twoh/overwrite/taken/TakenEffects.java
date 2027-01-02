package rotp.addons.twoh.overwrite.taken;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import org.jetbrains.annotations.Nullable;
import rotp.core.powersystem.playerpower.PassiveEffects;

/** The effects one blow gave, and those it covered or took away. */
public final class TakenEffects {
    private final Map<Holder<MobEffect>, Given> given = new HashMap<>();
    private final Map<Holder<MobEffect>, Earlier> taken = new HashMap<>();
    /** Those of its own that ended or were renewed since, as they were last seen: a later blow may have covered them. */
    private final Map<Holder<MobEffect>, Given> over = new HashMap<>();

    /** An effect as it was last seen, to notice when somebody else renews it. */
    private record Given(int amplifier, int duration, @Nullable Earlier covered) {
        boolean is(@Nullable Earlier earlier) {
            return earlier != null && earlier.effect().getAmplifier() == amplifier && earlier.effect().getDuration() == duration;
        }

        Given without(Given gone) {
            return gone.is(covered) ? new Given(amplifier, duration, gone.covered()) : this;
        }
    }

    private record Earlier(MobEffectInstance effect, long at) {
        @Nullable
        MobEffectInstance left(long clock) {
            if (effect.isInfiniteDuration()) return new MobEffectInstance(effect);
            int duration = (int) (effect.getDuration() - (clock - at));
            return duration <= 0 ? null : new MobEffectInstance(effect.getEffect(), duration, effect.getAmplifier(),
                    effect.isAmbient(), effect.isVisible(), effect.showIcon());
        }
    }

    /**
     * The harmful effect that deals this damage. An effect hurts while it is due, before its time counts down, and its
     * damage names nobody, or is of a type of the effect's own mod.
     */
    @Nullable
    public static Holder<MobEffect> dealing(LivingEntity being, DamageSource source) {
        if (being.getActiveEffects().isEmpty()) return null;
        boolean nameless = (source.getEntity() == null || source.getEntity() == being)
                && (source.getDirectEntity() == null || source.getDirectEntity() == being)
                && source.sourcePositionRaw() == null
                && (!source.is(HitSource.SURROUNDINGS) || source.is(DamageTypes.DROWN) && being.getAirSupply() > 0);
        String mod = source.typeHolder().unwrapKey().map(type -> type.location().getNamespace())
                .filter(name -> !name.equals(ResourceLocation.DEFAULT_NAMESPACE)).orElse(null);
        Holder<MobEffect> dealing = null;
        for (MobEffectInstance effect : being.getActiveEffects()) {
            MobEffect type = effect.getEffect().value();
            int time = effect.isInfiniteDuration() ? being.tickCount : effect.getDuration();
            if (type.getCategory() == MobEffectCategory.BENEFICIAL || !type.shouldApplyEffectTickThisTick(time, effect.getAmplifier())) {
                continue;
            }
            ResourceLocation id = BuiltInRegistries.MOB_EFFECT.getKey(type);
            if (id != null && id.getNamespace().equals(mod)) return effect.getEffect();
            if (nameless) dealing = effect.getEffect();
        }
        return dealing;
    }

    boolean isEmpty() {
        return given.isEmpty() && taken.isEmpty();
    }

    boolean brought(Holder<MobEffect> effect) {
        return given.containsKey(effect);
    }

    boolean gave() {
        return !given.isEmpty();
    }

    /** Whether one the blow gave is still on the body, or one it ended still has time left. */
    boolean returns(ServerPlayer player, long clock) {
        return given.keySet().stream().anyMatch(player::hasEffect)
                || taken.keySet().stream().anyMatch(effect -> !player.hasEffect(effect) && bringsBack(effect, clock));
    }

    boolean bringsBack(Holder<MobEffect> effect, long clock) {
        var mine = given.get(effect);
        var earlier = mine != null && mine.covered() != null ? mine.covered() : taken.get(effect);
        return earlier != null && earlier.left(clock) != null;
    }

    /**
     * Credits the blow with what came between two looks at the body. What the attacker is not known to have given is the
     * blow's only when it came with the hit itself or with a totem, or when it is harmful.
     */
    void compare(BodySample last, BodySample now, @Nullable UUID attacker, Map<Holder<MobEffect>, UUID> givers,
            boolean direct, long clock) {
        now.effects().forEach((type, effect) -> {
            var before = last.effects().get(type);
            UUID giver = givers.get(type);
            boolean theirs = giver != null ? giver.equals(attacker) : direct || !type.value().isBeneficial();
            if (theirs && (renewed(before, effect) || direct && replaced(before, effect))) give(effect, before, clock);
        });
        if (direct) {
            last.effects().forEach((type, before) -> {
                if (!now.effects().containsKey(type)) take(before, clock);
            });
        }
    }

    void give(MobEffectInstance now, @Nullable MobEffectInstance before, long clock) {
        var known = given.get(now.getEffect());
        var covered = known != null ? known.covered() : before == null ? null : new Earlier(before, clock);
        given.put(now.getEffect(), new Given(now.getAmplifier(), now.getDuration(), covered));
    }

    /** Remembers an effect that the blow itself ends. */
    void take(@Nullable MobEffectInstance before, long clock) {
        if (before == null) return;
        var known = given.remove(before.getEffect());
        var earlier = known != null ? known.covered() : new Earlier(before, clock);
        if (earlier != null) taken.putIfAbsent(before.getEffect(), earlier);
    }

    static boolean renewed(@Nullable MobEffectInstance before, MobEffectInstance now) {
        return before == null || renewed(before.getAmplifier(), before.getDuration(), now);
    }

    /** Stronger, or as strong and longer. A weaker one that lasts longer only shows again from under a stronger one. */
    private static boolean renewed(int amplifier, int duration, MobEffectInstance now) {
        return now.getAmplifier() > amplifier || now.getAmplifier() == amplifier && duration != MobEffectInstance.INFINITE_DURATION
                && (now.isInfiniteDuration() || now.getDuration() > duration);
    }

    /** A totem clears the effects before it gives its own, so a weaker or shorter one is another one too. */
    private static boolean replaced(MobEffectInstance before, MobEffectInstance now) {
        return now.getAmplifier() != before.getAmplifier() || now.isInfiniteDuration() != before.isInfiniteDuration()
                || !now.isInfiniteDuration() && Math.abs(before.getDuration() - now.getDuration()) > 1;
    }

    /** Lets go of what ran out, was cured, or belongs to somebody who renewed it. */
    void follow(ServerPlayer player) {
        given.entrySet().removeIf(entry -> {
            var now = player.getEffect(entry.getKey());
            var seen = entry.getValue();
            if (now == null || now.getAmplifier() != seen.amplifier() || renewed(seen.amplifier(), seen.duration(), now)) {
                over.put(entry.getKey(), seen);
                return true;
            }
            entry.setValue(new Given(seen.amplifier(), now.getDuration(), seen.covered()));
            return false;
        });
    }

    /** What a blow that never landed had given was not there for this one to cover. */
    void forget(TakenEffects undone) {
        undone.over.forEach((effect, gone) -> {
            given.computeIfPresent(effect, (type, mine) -> mine.without(gone));
            over.computeIfPresent(effect, (type, mine) -> mine.without(gone));
            taken.computeIfPresent(effect, (type, earlier) -> gone.is(earlier) ? gone.covered() : earlier);
        });
    }

    /** False when none of them was there any more. */
    boolean clear(ServerPlayer player) {
        boolean cleared = false;
        for (Holder<MobEffect> effect : given.keySet()) cleared |= player.removeEffect(effect);
        return cleared;
    }

    /** False when there was nothing to bring back. */
    boolean bringBack(ServerPlayer player, long clock) {
        boolean back = false;
        for (var entry : given.entrySet()) back |= bringBack(player, entry.getKey(), entry.getValue().covered(), clock);
        for (var entry : taken.entrySet()) back |= bringBack(player, entry.getKey(), entry.getValue(), clock);
        return back;
    }

    private static boolean bringBack(ServerPlayer player, Holder<MobEffect> effect, @Nullable Earlier earlier, long clock) {
        var left = earlier == null || player.hasEffect(effect) ? null : earlier.left(clock);
        if (left == null || !player.addEffect(left)) return false;
        PassiveEffects.settle(player, effect);
        return true;
    }
}
