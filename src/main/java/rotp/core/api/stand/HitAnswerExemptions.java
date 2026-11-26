package rotp.core.api.stand;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.function.BiPredicate;

import javax.annotation.Nullable;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import rotp.core.api.power.PowerEffectImmunity.Registration;

public final class HitAnswerExemptions {
    private static final Map<ResourceLocation, BiPredicate<LivingEntity, DamageSource>> PREDICATES = new LinkedHashMap<>();
    private static volatile Map<ResourceLocation, BiPredicate<LivingEntity, DamageSource>> snapshot = Map.of();

    private HitAnswerExemptions() {}

    public static synchronized Registration register(ResourceLocation owner, BiPredicate<LivingEntity, DamageSource> predicate) {
        Objects.requireNonNull(owner, "owner");
        Objects.requireNonNull(predicate, "predicate");
        if (PREDICATES.putIfAbsent(owner, predicate) != null) {
            throw new IllegalArgumentException("Duplicate hit answer exemption: " + owner);
        }
        snapshot = Map.copyOf(PREDICATES);
        return () -> unregister(owner, predicate);
    }

    private static synchronized void unregister(ResourceLocation owner, BiPredicate<LivingEntity, DamageSource> predicate) {
        PREDICATES.remove(owner, predicate);
        snapshot = Map.copyOf(PREDICATES);
    }

    public static boolean isExempt(LivingEntity victim, DamageSource source) {
        return snapshot.values().stream().anyMatch(predicate -> predicate.test(victim, source));
    }

    /** Carries the source and direct entity of an ability effect without reporting a damage event. */
    public static boolean isExempt(Entity victim, @Nullable LivingEntity user, @Nullable Entity direct) {
        if (snapshot.isEmpty() || !(victim instanceof LivingEntity living)) {
            return false;
        }
        return isExempt(living, new DamageSource(victim.damageSources().generic().typeHolder(), direct, user));
    }
}
