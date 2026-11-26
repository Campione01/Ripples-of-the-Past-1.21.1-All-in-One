package rotp.core.api.power;

import java.util.IdentityHashMap;
import java.util.Map;

import javax.annotation.Nullable;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.neoforge.server.ServerLifecycleHooks;
import rotp.core.JojoModConfig;
import rotp.core.api.stand.StandNullificationEvent;
import rotp.core.powersystem.PowerClass;

public final class PowerAbilityScope {
    @Nullable private static Scope active;
    @Nullable private static Scope guarded;

    private PowerAbilityScope() {}

    public static void run(LivingEntity user, PowerClass<?> powerClass, ResourceLocation sourceId, Runnable action) {
        try (var scope = open(user, powerClass, sourceId, null)) {
            action.run();
        }
    }

    public static void administrative(Runnable action) {
        var server = ServerLifecycleHooks.getCurrentServer();
        if (server == null || !server.isSameThread()) {
            action.run();
            return;
        }
        try (var scope = new Scope(null, null, null, null, false)) {
            action.run();
        }
    }

    @Nullable
    public static Scope open(@Nullable LivingEntity user, @Nullable PowerClass<?> powerClass,
            @Nullable ResourceLocation sourceId, @Nullable Entity direct) {
        if (user == null || !(user.level() instanceof ServerLevel level) || !level.getServer().isSameThread()) {
            return null;
        }
        return new Scope(StandNullificationEvent.standUserOf(user), powerClass, sourceId, direct,
                JojoModConfig.getCommonConfigInstance(false).powerAbilityGuards.get());
    }

    @Nullable
    public static Scope current() {
        Scope scope = active;
        return scope != null && scope.user != null && scope.onCurrentThread() ? scope : null;
    }

    public static boolean isAdministrative() {
        Scope scope = active;
        return scope != null && scope.user == null && scope.onCurrentThread();
    }

    /** Internal fast-path lookup. Check the scope thread before acting on a protected entity. */
    @Nullable
    public static Scope guarded() {
        return guarded;
    }

    public static final class Scope implements AutoCloseable {
        @Nullable private final Scope previous;
        @Nullable private final Scope previousGuarded;
        @Nullable private final LivingEntity user;
        @Nullable private final PowerClass<?> powerClass;
        @Nullable private final ResourceLocation sourceId;
        @Nullable private final Entity direct;
        private final Thread thread = Thread.currentThread();
        @Nullable private Map<Entity, Long> landedHits;

        private Scope(@Nullable LivingEntity user, @Nullable PowerClass<?> powerClass,
                @Nullable ResourceLocation sourceId, @Nullable Entity direct, boolean guard) {
            this.user = user;
            this.powerClass = powerClass;
            this.sourceId = sourceId;
            this.direct = direct;
            this.previous = active;
            this.previousGuarded = guarded;
            active = this;
            guarded = guard ? this : null;
        }

        @Nullable public LivingEntity user() { return user; }
        @Nullable public PowerClass<?> powerClass() { return powerClass; }
        @Nullable public ResourceLocation sourceId() { return sourceId; }
        @Nullable public Entity direct() { return direct; }

        public void recordHit(Entity entity) {
            if (landedHits == null) {
                landedHits = new IdentityHashMap<>();
            }
            landedHits.put(entity, entity.level().getGameTime());
        }

        public boolean landedThisTick(Entity entity) {
            Long tick = landedHits != null ? landedHits.get(entity) : null;
            return tick != null && tick == entity.level().getGameTime();
        }

        public boolean onCurrentThread() {
            return thread == Thread.currentThread();
        }

        @Override
        public void close() {
            if (!onCurrentThread() || active != this) {
                throw new IllegalStateException("Power ability scopes must close in stack order");
            }
            active = previous;
            guarded = previousGuarded;
        }
    }
}
