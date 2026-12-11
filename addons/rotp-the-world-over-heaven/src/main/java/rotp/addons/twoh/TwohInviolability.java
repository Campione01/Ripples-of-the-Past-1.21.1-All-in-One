package rotp.addons.twoh;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.function.Function;
import java.util.function.ToDoubleFunction;

import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import org.jetbrains.annotations.Nullable;
import rotp.addons.twoh.net.OverwriteWire.Process;
import rotp.addons.twoh.overwrite.OverwriteAvailability;
import rotp.addons.twoh.overwrite.OverwriteDefinitions;
import rotp.addons.twoh.overwrite.OverwriteOperationDefinition;
import rotp.addons.twoh.overwrite.OverwriteOperationDefinition.Handler;
import rotp.addons.twoh.overwrite.limits.TwohCorpseLimits.Limits;
import rotp.core.api.stand.StandNullificationEvent;
import rotp.core.powersystem.standpower.StandInstance.StandPart;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.powersystem.standpower.entity.StandLinkDamageSource;

public final class TwohInviolability {
    private static final Map<ServerPlayer, Running> RUNNING = new WeakHashMap<>();
    private static final BigDecimal MAX_SOULS = BigDecimal.valueOf(Long.MAX_VALUE);
    private static final int SECOND = 20;
    private static long nextProcessId = 1L << Integer.SIZE;
    private static ToDoubleFunction<ServerPlayer> realmFactor = player -> 1;

    private TwohInviolability() {}

    public static void setRealmFactor(ToDoubleFunction<ServerPlayer> factor) {
        realmFactor = Objects.requireNonNull(factor);
    }

    static void register(IEventBus bus) {
        // The corpse snapshot is refreshed at LOW on this same event.
        bus.addListener(EventPriority.LOWEST, PlayerTickEvent.Post.class, event -> {
            if (event.getEntity() instanceof ServerPlayer player) {
                tick(player);
            }
        });
        bus.addListener(PlayerEvent.PlayerLoggedOutEvent.class, event -> {
            if (event.getEntity() instanceof ServerPlayer player) {
                RUNNING.remove(player);
            }
        });
        bus.addListener(PlayerEvent.PlayerChangedDimensionEvent.class, event -> {
            if (event.getEntity() instanceof ServerPlayer player) {
                clear(player);
            }
        });
        bus.addListener(EventPriority.LOWEST, LivingDeathEvent.class, event -> {
            if (event.getEntity() instanceof ServerPlayer player) {
                clear(player);
            }
        });
    }

    static long openingCost(ServerPlayer player, OverwriteOperationDefinition definition) {
        return payment(player, BigDecimal.valueOf(definition.openingCost()), BigDecimal.ZERO).souls();
    }

    static boolean start(ServerPlayer player, StandEntity stand, OverwriteOperationDefinition definition,
            Function<ServerPlayer, Limits> resolveLimits) {
        if (!TwohOverwriteRuntime.available(player) || !stand.isAlive()
                || process(player) != null || stand != summonedStand(player)) {
            return false;
        }
        var opening = payment(player, BigDecimal.valueOf(definition.openingCost()), BigDecimal.ZERO);
        RUNNING.put(player, new Running(nextProcessId++, stand.getUUID(), player.level().dimension(), definition.id(),
                resolveLimits, resolveLimits.apply(player).enabled("all_attacks"), player.level().getGameTime(),
                opening.carry()));
        return true;
    }

    public static @Nullable Process process(ServerPlayer player) {
        Running active = RUNNING.get(player);
        var definition = active == null ? null : activeDefinition(player, active, summonedStand(player));
        if (definition == null) {
            return null;
        }
        int elapsedSeconds = (int) Math.min(Integer.MAX_VALUE, Math.max(0L,
                (player.level().getGameTime() - active.started) / SECOND));
        return new Process(active.id, active.operation, maintenance(player, active, definition).souls(), elapsedSeconds);
    }

    public static boolean end(ServerPlayer player, long id) {
        Running active = RUNNING.get(player);
        if (active == null || active.id != id) {
            return false;
        }
        clear(player);
        return true;
    }

    public static void clear(ServerPlayer player) {
        if (RUNNING.remove(player) != null) {
            TwohPayloads.syncOverwrites(player);
        }
    }

    /** Returns whether the running process owns this hit's defense slot, including hits it leaves to the game. */
    static boolean protect(LivingIncomingDamageEvent event) {
        var target = event.getEntity();
        var owner = target instanceof StandEntity stand ? stand.getUser() : target;
        if (!(owner instanceof ServerPlayer player)) {
            return false;
        }
        Running active = RUNNING.get(player);
        if (active == null) {
            return false;
        }
        StandEntity stand = summonedStand(player);
        if (activeDefinition(player, active, stand) == null) {
            clear(player);
            return false;
        }
        if (target != owner && target != stand) {
            return false;
        }

        var source = event.getSource();
        float damage = event.getAmount();
        boolean projectile = source.is(DamageTypeTags.IS_PROJECTILE) || source.getDirectEntity() instanceof Projectile;
        boolean attributed = source.getEntity() != null || source.getDirectEntity() instanceof LivingEntity;
        if (!event.isCanceled() && damage > 0 && Float.isFinite(damage)
                && !(source instanceof StandLinkDamageSource)
                && !source.is(DamageTypes.FELL_OUT_OF_WORLD) && !source.is(DamageTypes.GENERIC_KILL)
                && (projectile || active.allAttacks && attributed)) {
            var tuning = OverwriteDefinitions.current().tuning().negation();
            var attacker = StandNullificationEvent.standUserOf(source.getEntity());
            if (attacker == null) {
                attacker = StandNullificationEvent.standUserOf(source.getDirectEntity());
            }
            var attackerPower = attacker == null ? null : StandPower.get(attacker);
            BigDecimal base = BigDecimal.valueOf(tuning.attackBase()).add(BigDecimal.valueOf(tuning.attackPerDamage())
                    .multiply(new BigDecimal(Float.toString(damage))));
            if (attackerPower != null && attackerPower.hasPower()) {
                base = base.multiply(BigDecimal.valueOf(tuning.standAttackerFactor()));
            }
            if (pay(player, active, payment(player, base, active.carry))) {
                event.setCanceled(true);
            }
        }
        return true;
    }

    static void tick(ServerPlayer player) {
        Running active = RUNNING.get(player);
        if (active == null) {
            return;
        }
        var definition = activeDefinition(player, active, summonedStand(player));
        if (definition == null) {
            clear(player);
            return;
        }
        long now = player.level().getGameTime();
        if (now >= active.nextPaymentTick) {
            if (!pay(player, active, maintenance(player, active, definition))) {
                clear(player);
                return;
            }
            active.nextPaymentTick = now + SECOND;
        }
    }

    private static @Nullable StandEntity summonedStand(ServerPlayer player) {
        var power = StandPower.get(player);
        return power != null && power.getStandInstance().filter(instance -> instance.hasPart(StandPart.ARMS)).isPresent()
                ? power.getSummonedStandEntity() : null;
    }

    private static @Nullable OverwriteOperationDefinition activeDefinition(ServerPlayer player, Running active,
            @Nullable StandEntity stand) {
        var definition = OverwriteDefinitions.current().operation(active.operation);
        var rules = TwohOverwriteView.rules();
        return TwohOverwriteRuntime.available(player) && active.dimension.equals(player.level().dimension())
                && stand != null && stand.isAlive() && active.stand.equals(stand.getUUID())
                && definition != null && definition.handler() == Handler.NEGATE_ATTACKS
                && rules.allowProjectileOverwrite()
                && OverwriteAvailability.check(definition, new OverwriteAvailability.Facts(
                        OverwriteOperationDefinition.Target.SELF), rules) == OverwriteAvailability.Code.OK
                && (!active.allAttacks || active.resolveLimits.apply(player).enabled("all_attacks")) ? definition : null;
    }

    private static Payment maintenance(ServerPlayer player, Running active, OverwriteOperationDefinition definition) {
        return payment(player, BigDecimal.valueOf(definition.costPerSecond()), active.carry);
    }

    private static Payment payment(ServerPlayer player, BigDecimal base, BigDecimal carry) {
        double factor = realmFactor.applyAsDouble(player);
        BigDecimal scaled = base.multiply(BigDecimal.valueOf(TwohConfig.value(TwohConfig.SOUL_COST_MULTIPLIER)))
                .multiply(BigDecimal.valueOf(TwohConfig.value(TwohConfig.COST_MULTIPLIER_LIVING)));
        if (factor == 1) {
            return new Payment(scaled.setScale(0, RoundingMode.CEILING).min(MAX_SOULS).longValueExact(), carry);
        }
        BigDecimal debt = scaled.multiply(BigDecimal.valueOf(factor)).add(carry);
        BigDecimal whole = debt.setScale(0, RoundingMode.FLOOR);
        return new Payment(whole.min(MAX_SOULS).longValueExact(), debt.subtract(whole));
    }

    private static boolean pay(ServerPlayer player, Running running, Payment payment) {
        if (!TwohSoulEnergy.trySpend(player, payment.souls())) {
            return false;
        }
        running.carry = payment.carry();
        return true;
    }

    private record Payment(long souls, BigDecimal carry) {}

    private static final class Running {
        final long id;
        final UUID stand;
        final ResourceKey<Level> dimension;
        final ResourceLocation operation;
        final Function<ServerPlayer, Limits> resolveLimits;
        final boolean allAttacks;
        final long started;
        long nextPaymentTick;
        BigDecimal carry;

        Running(long id, UUID stand, ResourceKey<Level> dimension, ResourceLocation operation,
                Function<ServerPlayer, Limits> resolveLimits, boolean allAttacks, long started, BigDecimal carry) {
            this.id = id;
            this.stand = stand;
            this.dimension = dimension;
            this.operation = operation;
            this.resolveLimits = resolveLimits;
            this.allAttacks = allAttacks;
            this.started = started;
            this.nextPaymentTick = started + SECOND;
            this.carry = carry;
        }
    }
}
