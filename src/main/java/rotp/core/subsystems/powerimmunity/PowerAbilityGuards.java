package rotp.core.subsystems.powerimmunity;

import java.util.HashSet;
import java.util.Set;

import javax.annotation.Nullable;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import rotp.core.api.power.PowerAbilityScope;
import rotp.core.api.power.PowerAbilityScope.Scope;
import rotp.core.api.power.PowerEffectImmunity;
import rotp.core.api.power.PowerEffectImmunity.Intent;
import rotp.core.api.power.PowerEffectImmunity.Kind;
import rotp.core.api.power.PowerEffectImmunity.Query;
import rotp.core.api.power.PowerEffectImmunity.Verdict;
import rotp.core.core.JojoMod;
import rotp.core.subsystems.powerimmunity.PowerImmunityTarget.GuardedMotion;
import rotp.core.subsystems.powerimmunity.PowerImmunityTarget.HurtFrame;

public final class PowerAbilityGuards {
    private record Warning(@Nullable ResourceLocation source, String sink) {}

    private static final Set<Warning> warnings = new HashSet<>();
    private static long guardSlowPath;
    private static long unasked;

    private PowerAbilityGuards() {}

    public static long guardSlowPath() { return guardSlowPath; }
    public static long unasked() { return unasked; }

    /** Whether an ability runs whose writes to this entity the guards look at. */
    static boolean isGuarded(Entity target) {
        Scope scope = PowerAbilityScope.guarded();
        return scope != null && PowerEffectImmunity.isProtected(target) && scope.onCurrentThread();
    }

    /** For a write that takes something whatever it says; the others are asked about through {@link GuardedWrites}. */
    public static boolean deny(Entity target, Kind kind, String sink) {
        return isGuarded(target) && denyScoped(target, PowerAbilityScope.guarded(), kind, Intent.HARMFUL, sink, false);
    }

    public static boolean denyKnockback(LivingEntity target, String sink) {
        Scope scope = PowerAbilityScope.guarded();
        if (scope == null || !PowerEffectImmunity.isProtected(target) || !scope.onCurrentThread()) {
            return false;
        }
        return denyScoped(target, scope, Kind.DISPLACEMENT, Intent.HARMFUL, sink, true);
    }

    /** The core helper already asked at its entry point, even when the automatic guards are disabled. */
    public static boolean denyExplicitKnockback(LivingEntity target) {
        Scope scope = PowerAbilityScope.current();
        if (scope == null || !PowerEffectImmunity.isProtected(target)) {
            return false;
        }
        GuardedMotion motion = ((PowerImmunityTarget) target).rotp$guardedMotion();
        return (motion == null || !scope.landedThisTick(target))
                && PowerEffectImmunity.resolve(new Query(target, scope.user(), scope.powerClass(), scope.sourceId(),
                        Kind.DISPLACEMENT, Intent.HARMFUL, false, scope.direct())) != Verdict.PASS;
    }

    public static boolean denyEffect(LivingEntity target, MobEffectInstance effect, String sink) {
        Scope scope = PowerAbilityScope.guarded();
        if (scope == null || !PowerEffectImmunity.isProtected(target) || !scope.onCurrentThread()) {
            return false;
        }
        return denyScoped(target, scope, Kind.STATE, intentOf(effect), sink, false);
    }

    static Intent intentOf(MobEffectInstance effect) {
        return switch (effect.getEffect().value().getCategory()) {
            case HARMFUL -> Intent.HARMFUL;
            case BENEFICIAL -> Intent.BENEFICIAL;
            case NEUTRAL -> Intent.NEUTRAL;
        };
    }

    public static boolean hasProtectedScope(LivingEntity target) {
        return PowerAbilityScope.current() != null && PowerEffectImmunity.isProtected(target);
    }

    public static void heal(LivingEntity target, Runnable heal) {
        Scope scope = PowerAbilityScope.current();
        if (scope == null || !PowerEffectImmunity.isProtected(target)) {
            heal.run();
            return;
        }
        if (PowerEffectImmunity.resolve(new Query(target, scope.user(), scope.powerClass(), scope.sourceId(),
                Kind.RESTORE, Intent.BENEFICIAL, false, scope.direct())) == Verdict.PASS) {
            PowerEffectImmunity.runAfterPass(target, Kind.VITALS, heal);
        }
    }

    private static boolean denyScoped(Entity target, Scope scope, Kind kind, Intent intent, String sink, boolean knockback) {
        if (PowerEffectImmunity.isAfterPass(target, kind)) {
            return false;
        }
        GuardedMotion motion = ((PowerImmunityTarget) target).rotp$guardedMotion();
        if (motion != null) {
            if (motion.hurt != null && motion.hurt.scope() == scope) {
                return false;
            }
            if (knockback && scope.landedThisTick(target)) {
                return false;
            }
            if (motion.knockback != null && motion.knockback.scope() == scope
                    && (sink.equals("Entity#setDeltaMovement") || sink.equals("Entity#push"))) {
                return false;
            }
        }
        guardSlowPath++;
        if (PowerEffectImmunity.resolve(new Query(target, scope.user(), scope.powerClass(), scope.sourceId(),
                kind, intent, false, scope.direct())) == Verdict.PASS) {
            return false;
        }
        unasked++;
        if (warnings.add(new Warning(scope.sourceId(), sink))) {
            JojoMod.LOGGER.warn("Ability {} attempted a protected {} at {} without asking", scope.sourceId(), kind, sink);
        }
        return true;
    }

    public static boolean beginKnockback(LivingEntity target) {
        Scope scope = PowerAbilityScope.guarded();
        if (scope == null || !PowerEffectImmunity.isProtected(target) || !scope.onCurrentThread()) {
            return false;
        }
        GuardedMotion motion = ((PowerImmunityTarget) target).rotp$createGuardedMotion();
        motion.knockback = new HurtFrame(scope, motion.knockback);
        return true;
    }

    public static void endKnockback(LivingEntity target) {
        GuardedMotion motion = ((PowerImmunityTarget) target).rotp$guardedMotion();
        if (motion != null && motion.knockback != null && motion.knockback.scope() == PowerAbilityScope.current()) {
            motion.knockback = motion.knockback.previous();
        }
    }

    public static void beginHurt(LivingEntity target) {
        Scope scope = PowerAbilityScope.current();
        if (scope != null && PowerEffectImmunity.isProtected(target)) {
            GuardedMotion motion = ((PowerImmunityTarget) target).rotp$createGuardedMotion();
            motion.hurt = new HurtFrame(scope, motion.hurt);
        }
    }

    public static void endHurt(LivingEntity target, boolean landed) {
        Scope scope = PowerAbilityScope.current();
        if (scope == null || !PowerEffectImmunity.isProtected(target)) {
            return;
        }
        GuardedMotion motion = ((PowerImmunityTarget) target).rotp$guardedMotion();
        if (motion != null && motion.hurt != null && motion.hurt.scope() == scope) {
            motion.hurt = motion.hurt.previous();
            if (landed) {
                scope.recordHit(target);
            }
        }
    }

}
