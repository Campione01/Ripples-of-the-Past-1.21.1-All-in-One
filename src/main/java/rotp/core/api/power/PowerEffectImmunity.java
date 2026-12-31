package rotp.core.api.power;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;

import javax.annotation.Nullable;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import rotp.core.api.stand.HitAnswerExemptions;
import rotp.core.api.stand.StandNullificationEvent;
import rotp.core.core.JojoMod;
import rotp.core.powersystem.PowerClass;
import rotp.core.subsystems.powerimmunity.PowerImmunityTarget;

public final class PowerEffectImmunity {
    public enum Kind { DISPLACEMENT, CONTROL, STATE, TRANSFORM, POWER, INVENTORY, VITALS, PERCEPTION, RESTORE }
    public enum Intent { HARMFUL, NEUTRAL, BENEFICIAL }
    public enum Verdict { PASS, VOID, RETURNED }
    public enum Mode { VOID, RETURN }

    public record Query(Entity target, @Nullable LivingEntity sourceUser, @Nullable PowerClass<?> sourceClass,
            @Nullable ResourceLocation sourceId, Kind kind, Intent intent, boolean consented, @Nullable Entity direct) {
        public Query {
            Objects.requireNonNull(target, "target");
            Objects.requireNonNull(kind, "kind");
            Objects.requireNonNull(intent, "intent");
        }
    }

    public interface Provider {
        Mode mode();
        boolean protects(Entity entity);
        Verdict test(Query query);
        Verdict commit(Query query);
    }

    public interface Registration extends AutoCloseable {
        @Override
        void close();
    }

    private record Entry(ResourceLocation owner, int priority, Provider provider) {}

    private static final ResourceLocation DEFAULT_OWNER = JojoMod.resLoc("power_effect_immunity");
    private static volatile List<Entry> providers = List.of();
    @Nullable private static Allowed allowed;

    private record Allowed(Entity target, Kind kind, @Nullable PowerAbilityScope.Scope scope) {}

    private PowerEffectImmunity() {}

    /** Higher priorities examine the effect first. For equal priorities, registration order is used. */
    public static synchronized Registration register(ResourceLocation owner, int priority, Provider provider) {
        Objects.requireNonNull(owner, "owner");
        Objects.requireNonNull(provider, "provider");
        if (providers.stream().anyMatch(entry -> entry.owner().equals(owner))) {
            throw new IllegalArgumentException("Duplicate power immunity provider: " + owner);
        }
        var added = new Entry(owner, priority, provider);
        var updated = new ArrayList<>(providers);
        updated.add(added);
        updated.sort(Comparator.comparingInt(Entry::priority).reversed());
        providers = List.copyOf(updated);
        return () -> unregister(added);
    }

    private static synchronized void unregister(Entry entry) {
        providers = providers.stream().filter(candidate -> candidate != entry).toList();
    }

    public static void protect(Entity entity) {
        protect(DEFAULT_OWNER, entity);
    }

    public static void unprotect(Entity entity) {
        unprotect(DEFAULT_OWNER, entity);
    }

    /** A provider owns its mark until it removes it at the corresponding lifecycle boundary. */
    public static void protect(ResourceLocation owner, Entity entity) {
        if (!entity.level().isClientSide() && entity instanceof PowerImmunityTarget target) {
            target.rotp$protectPowerEffects(owner);
        }
    }

    public static void unprotect(ResourceLocation owner, Entity entity) {
        if (entity instanceof PowerImmunityTarget target) {
            target.rotp$unprotectPowerEffects(owner);
        }
    }

    public static boolean isProtected(Entity entity) {
        return entity instanceof PowerImmunityTarget target && target.rotp$isPowerEffectProtected();
    }

    public static Verdict test(Query query) {
        return judge(query, false);
    }

    public static Verdict resolve(Query query) {
        return judge(query, true);
    }

    private static Verdict judge(Query query, boolean commit) {
        Entity target = query.target();
        if (!isProtected(target) || target.level().isClientSide()) {
            return Verdict.PASS;
        }
        LivingEntity source = query.sourceUser() != null ? StandNullificationEvent.standUserOf(query.sourceUser())
                : StandNullificationEvent.standUserOf(query.direct());
        if (source != null && source == StandNullificationEvent.standUserOf(target)) {
            return Verdict.PASS;
        }
        for (Entry entry : providers) {
            Provider provider = entry.provider();
            if (provider.mode() == Mode.RETURN && HitAnswerExemptions.isExempt(target, source, query.direct())) {
                continue;
            }
            if (!provider.protects(target)) {
                continue;
            }
            var decision = provider.test(query);
            if (decision != Verdict.PASS) {
                if (!commit) {
                    return decision;
                }
                var result = provider.commit(query);
                if (result != Verdict.PASS && source instanceof ServerPlayer player) {
                    player.displayClientMessage(Component.translatable(result == Verdict.VOID
                            ? "message.jojo_ripples.power_effect.void" : "message.jojo_ripples.power_effect.returned"), true);
                }
                return result;
            }
        }
        return Verdict.PASS;
    }

    /**
     * Whether the target turns away what strikes it once: the answer is given, shown and paid for. What meets the same
     * target every tick asks {@link #isProof} instead.
     */
    public static boolean isImmune(Entity target, @Nullable LivingEntity sourceUser, Kind kind) {
        return isProtected(target) && resolve(harm(target, sourceUser, kind)) != Verdict.PASS;
    }

    public static boolean isImmune(Entity target, @Nullable LivingEntity sourceUser,
            @Nullable PowerClass<?> sourceClass, @Nullable ResourceLocation sourceId, Kind kind) {
        return isProtected(target) && resolve(new Query(target, sourceUser, sourceClass, sourceId, kind,
                Intent.HARMFUL, false, null)) != Verdict.PASS;
    }

    /** Whether the target would turn this away: only a question, unanswered and free, for fields and whatever else asks every tick. */
    public static boolean isProof(Entity target, @Nullable LivingEntity sourceUser, Kind kind) {
        return isProtected(target) && test(harm(target, sourceUser, kind)) != Verdict.PASS;
    }

    public static boolean isProof(Entity target, @Nullable LivingEntity sourceUser,
            @Nullable PowerClass<?> sourceClass, @Nullable ResourceLocation sourceId, Kind kind) {
        return isProtected(target) && test(new Query(target, sourceUser, sourceClass, sourceId, kind,
                Intent.HARMFUL, false, null)) != Verdict.PASS;
    }

    // Inside an ability of that user the harm is that ability's.
    private static Query harm(Entity target, @Nullable LivingEntity sourceUser, Kind kind) {
        var scope = PowerAbilityScope.current();
        return scope != null && (sourceUser == null || StandNullificationEvent.standUserOf(sourceUser) == scope.user())
                ? new Query(target, scope.user(), scope.powerClass(), scope.sourceId(), kind, Intent.HARMFUL, false, scope.direct())
                : new Query(target, sourceUser, null, null, kind, Intent.HARMFUL, false, null);
    }

    /** Carries the already-resolved effect through its immediate core sink. */
    @org.jetbrains.annotations.ApiStatus.Internal
    public static void runAfterPass(Entity target, Kind kind, Runnable action) {
        if (!isProtected(target) || !(target.level() instanceof net.minecraft.server.level.ServerLevel level)
                || !level.getServer().isSameThread()) {
            action.run();
            return;
        }
        Allowed previous = allowed;
        allowed = new Allowed(target, kind, PowerAbilityScope.current());
        try {
            action.run();
        } finally {
            allowed = previous;
        }
    }

    @org.jetbrains.annotations.ApiStatus.Internal
    public static boolean isAfterPass(Entity target, Kind kind) {
        Allowed approval = allowed;
        return approval != null && approval.target() == target && approval.kind() == kind
                && approval.scope() == PowerAbilityScope.current()
                && target.level() instanceof net.minecraft.server.level.ServerLevel level && level.getServer().isSameThread();
    }

    /** Removes only targets whose own effect was refused. */
    public static <E extends Entity> void removeImmune(Collection<E> targets, @Nullable LivingEntity sourceUser, Kind kind) {
        targets.removeIf(target -> isImmune(target, sourceUser, kind));
    }
}
