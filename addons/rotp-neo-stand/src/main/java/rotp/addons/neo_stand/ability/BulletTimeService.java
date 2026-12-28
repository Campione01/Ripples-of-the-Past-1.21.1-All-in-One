package rotp.addons.neo_stand.ability;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.function.ToDoubleFunction;

import rotp.core.api.perception.PerceptionBlockers;
import rotp.core.api.stand.WorldEffects;
import rotp.core.api.stand.WorldEffects.Bounds;
import rotp.core.api.stand.WorldEffects.Effect;
import rotp.core.api.stand.WorldEffects.Magnitude;
import rotp.core.api.stand.WorldEffects.Type;
import rotp.core.api.time.EntityTimeRates;
import rotp.core.api.time.LevelTimeRates;
import rotp.core.api.time.TimeImmunities;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.subsystems.timestop.TimeStopState;
import rotp.addons.neo_stand.NeoStandAddon;
import rotp.addons.neo_stand.network.BulletTimeSyncPayload;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.network.PacketDistributor;

public final class BulletTimeService {
    public static final int DURATION_TICKS = 60;
    public static final int RADIUS_BLOCKS = 12 * 16;
    public static final double DILATION_FACTOR = 0.25D;
    public static final ResourceLocation TIME_RATE_OWNER =
            NeoStandAddon.id("bullet_time");

    // Same positive float range as the Bullet Time sync payload.
    private static final Bounds RATE_BOUNDS = new Bounds(Float.MIN_VALUE, 1.0D);
    private static final Map<UUID, ActiveField> ACTIVE =
            new HashMap<>();
    private static volatile Predicate<UUID> clientOwnerActive =
            owner -> false;
    private static volatile ToDoubleFunction<Entity> clientFieldDilation =
            entity -> 1.0D;
    private static final ThreadLocal<boolean[]> ASKING_OTHER_RATES =
            ThreadLocal.withInitial(() -> new boolean[1]);

    private BulletTimeService() {}

    /**
     * Owner Q7 / rule G4: bullet time answers the core's time rates, so
     * that with another slowdown or speed-up (Made in Heaven) only the
     * slowest acts. BEING is the rate it holds a being to by its own means
     * (the velocity scaling below). ENTITY_TICK 1 for an object it slows:
     * the object keeps its normal tick, so a faster tick rate from another
     * source (Made in Heaven's mode B) does not undo the slower bullet time.
     */
    public static void registerTimeRates() {
        EntityTimeRates.register(
                TIME_RATE_OWNER, BulletTimeService::timeRate);
    }

    public static void registerWorldEffects() {
        WorldEffects.register(NeoStandAddon.MOD_ID, BulletTimeService::worldEffects);
        WorldEffects.registerCoverage(NeoStandAddon.MOD_ID, BulletTimeService::worldEffectCovers);
    }

    private static List<Effect> worldEffects(ServerLevel level) {
        return ACTIVE.values().stream()
                .filter(field -> field.dimension().equals(level.dimension())
                        && field.remainingTicks() > 0
                        && field.owner.level() == level
                        && field.owner.isAlive()
                        && !field.owner.isRemoved())
                .map(field -> new Effect(field.id, field.owner, Type.SLOW_FIELD,
                        Component.translatable("effect.neojojostand.bullet_time"),
                        new Magnitude(field.dilationFactor, "multiplier"), RATE_BOUNDS,
                        by -> {
                            cancel(field.owner);
                            return true;
                        },
                        (by, value) -> {
                            field.dilationFactor = value.floatValue();
                            broadcast(level, field.owner.getUUID(), field, field.remainingTicks(), true);
                            return true;
                        }))
                .toList();
    }

    private static float timeRate(
            Entity entity, EntityTimeRates.Channel channel) {
        if (channel != EntityTimeRates.Channel.BEING
                && channel != EntityTimeRates.Channel.ENTITY_TICK) {
            return EntityTimeRates.NO_RATE;
        }
        float dilation = dilationFor(entity);
        if (dilation >= 1.0F) {
            return EntityTimeRates.NO_RATE;
        }
        return channel == EntityTimeRates.Channel.BEING
                ? dilation
                : 1.0F;
    }

    /**
     * The rate bullet time gives this entity on its side: the field's
     * factor inside a running field, 1 outside every field and for those it
     * leaves alone (the field owners and their Stands, an entity the
     * field's owner cannot perceive such as an erasing King Crimson, and
     * the Made in Heaven owner while his acceleration runs, and an entity
     * with slowdown immunity or a projectile whose owner has it).
     */
    public static float dilationFor(Entity entity) {
        if (entity == null) {
            return 1.0F;
        }
        double factor = entity.level().isClientSide()
                ? clientFieldDilation.applyAsDouble(entity)
                : serverFieldDilation(entity);
        if (!(factor < 1.0D)
                || TimeImmunities.exemptFromSlow(entity)
                || entity instanceof Projectile projectile
                        && TimeImmunities.exemptFromSlow(projectile.getOwner())
                || isMadeInHeavenOwner(entity)) {
            return 1.0F;
        }
        return (float) factor;
    }

    public static void installClientFieldDilationLookup(
            ToDoubleFunction<Entity> lookup) {
        clientFieldDilation =
                Objects.requireNonNull(lookup, "lookup");
    }

    public static void activate(ServerPlayer user) {
        ServerLevel level = user.serverLevel();
        ActiveField field = new ActiveField(user, level.dimension(), user.blockPosition());
        ACTIVE.put(user.getUUID(), field);
        applyMarker(user, DURATION_TICKS);
        StandPower power = StandPower.get(user);
        StandEntity stand =
                power != null ? power.getSummonedStandEntity() : null;
        if (stand != null) {
            applyMarker(stand, DURATION_TICKS);
        }
        broadcast(
                level,
                user.getUUID(),
                field,
                DURATION_TICKS,
                true);
    }

    public static void cancel(LivingEntity user) {
        ActiveField field = ACTIVE.remove(user.getUUID());
        clearMarker(user);
        MinecraftServer server = user.level().getServer();
        ServerLevel level = field != null && server != null
                ? server.getLevel(field.dimension())
                : null;
        if (field != null && level != null) {
            broadcast(
                    level,
                    user.getUUID(),
                    field,
                    0,
                    false);
        }
    }

    /**
     * Disabler row NS1: the owners of the running fields of this level whose circle (RADIUS_BLOCKS around its centre)
     * meets the box.
     */
    public static List<UUID> ownersOfFieldsMeeting(ServerLevel level, AABB box) {
        List<UUID> owners = new ArrayList<>();
        double radiusSqr = (double) RADIUS_BLOCKS * RADIUS_BLOCKS;
        for (Map.Entry<UUID, ActiveField> entry : ACTIVE.entrySet()) {
            ActiveField field = entry.getValue();
            if (!field.dimension().equals(level.dimension())) {
                continue;
            }
            double x = field.center().getX() + 0.5D;
            double z = field.center().getZ() + 0.5D;
            double dx = x - Math.max(box.minX, Math.min(x, box.maxX));
            double dz = z - Math.max(box.minZ, Math.min(z, box.maxZ));
            if (dx * dx + dz * dz <= radiusSqr) {
                owners.add(entry.getKey());
            }
        }
        return owners;
    }

    /** Disabler row NS1: the field of this owner ends, as his cancel key ends it; one who is not here loses only the field. */
    public static void cancel(ServerLevel level, UUID owner) {
        ServerPlayer user = level.getServer().getPlayerList().getPlayer(owner);
        Entity here = user != null ? user : level.getEntity(owner);
        if (here instanceof LivingEntity living) {
            cancel(living);
            return;
        }
        ActiveField field = ACTIVE.remove(owner);
        if (field != null) {
            broadcast(level, owner, field, 0, false);
        }
    }

    public static boolean isActive(LivingEntity user) {
        if (user == null) {
            return false;
        }
        ActiveField field = ACTIVE.get(user.getUUID());
        return field != null
                && field.dimension().equals(user.level().dimension())
                && field.remainingTicks() > 0;
    }

    public static void installClientOwnerActiveLookup(
            Predicate<UUID> lookup) {
        clientOwnerActive =
                Objects.requireNonNull(lookup, "lookup");
    }

    public static boolean isClientOwnerActive(UUID owner) {
        return owner != null && clientOwnerActive.test(owner);
    }

    public static void tickServer(MinecraftServer server) {
        Iterator<Map.Entry<UUID, ActiveField>> iterator =
                ACTIVE.entrySet().iterator();
        while (iterator.hasNext()) {
            Map.Entry<UUID, ActiveField> entry = iterator.next();
            ActiveField field = entry.getValue();
            ServerLevel level = server.getLevel(field.dimension());
            ServerPlayer user = server.getPlayerList()
                    .getPlayer(entry.getKey());
            if (level == null
                    || user == null
                    || !user.isAlive()
                    || user.isRemoved()
                    || !field.dimension().equals(
                            user.level().dimension())
                    || field.remainingTicks() <= 0) {
                iterator.remove();
                if (user != null) {
                    clearMarker(user);
                }
                if (level != null) {
                    broadcast(
                            level,
                            entry.getKey(),
                            field,
                            0,
                            false);
                }
                continue;
            }
            boolean suspended = level
                    .getData(ModDataAttachmentTypes.TIME_STOP.get())
                    .isTimeStopped(
                            new ChunkPos(field.center()));
            if (suspended) {
                if (!field.suspended()) {
                    field.setSuspended(true);
                    clearMarker(user);
                    broadcast(
                            level,
                            entry.getKey(),
                            field,
                            field.remainingTicks(),
                            true);
                }
                continue;
            }
            if (field.suspended()) {
                field.setSuspended(false);
                applyMarker(user, field.remainingTicks());
                StandPower power = StandPower.get(user);
                StandEntity stand = power != null
                        ? power.getSummonedStandEntity()
                        : null;
                if (stand != null) {
                    applyMarker(stand, field.remainingTicks());
                }
                broadcast(
                        level,
                        entry.getKey(),
                        field,
                        field.remainingTicks(),
                        true);
            }
            field.tick();
            if (field.remainingTicks() <= 0) {
                iterator.remove();
                clearMarker(user);
                broadcast(
                        level,
                        entry.getKey(),
                        field,
                        0,
                        false);
            }
        }
    }

    public static void syncTo(ServerPlayer observer) {
        for (Map.Entry<UUID, ActiveField> entry : ACTIVE.entrySet()) {
            ActiveField field = entry.getValue();
            if (!field.dimension().equals(
                            observer.level().dimension())) {
                continue;
            }
            int remaining = field.remainingTicks();
            if (remaining > 0) {
                sendToObserver(
                        observer,
                        payload(
                                entry.getKey(),
                                field,
                                remaining,
                                true));
            }
        }
    }

    public static void tickEntity(Entity entity) {
        if (entity.level().isClientSide()
                || ACTIVE.isEmpty()
                || entity.getDeltaMovement().lengthSqr() < 1.0E-8D) {
            return;
        }
        long gameTime = entity.level().getGameTime();
        if (gameTime % 3L != 0L) {
            return;
        }
        float dilation = dilationFor(entity);
        if (dilation >= 1.0F
                || !slowestIsBulletTime(entity, dilation)) {
            return;
        }
        entity.setDeltaMovement(
                entity.getDeltaMovement().scale(dilation));
        entity.hurtMarked = true;
    }

    // Rule G4: a slower source acts alone. Made in Heaven holds a being
    // back by its own means once it governs BEING; an object's tick rate
    // the core applies itself, so a source holding it at or below bullet
    // time's rate already slows it enough.
    private static boolean slowestIsBulletTime(Entity entity, float dilation) {
        if (entity instanceof LivingEntity) {
            return EntityTimeRates.governs(
                    EntityTimeRates.Channel.BEING,
                    entity,
                    TIME_RATE_OWNER);
        }
        return EntityTimeRates.rateExcluding(
                        EntityTimeRates.Channel.ENTITY_TICK,
                        entity,
                        TIME_RATE_OWNER)
                > dilation;
    }

    private static boolean worldEffectCovers(ServerLevel level, String effectId, LivingEntity entity) {
        if (entity.level() != level || isExempt(entity) || isMadeInHeavenOwner(entity)) {
            return false;
        }
        return ACTIVE.values().stream().anyMatch(field -> field.id.equals(effectId)
                && field.dilationFactor < 1.0F && fieldCovers(field, entity));
    }

    private static double serverFieldDilation(Entity entity) {
        if (ACTIVE.isEmpty() || isExempt(entity)) {
            return 1.0D;
        }
        double factor = 1.0D;
        for (ActiveField field : ACTIVE.values()) {
            if (fieldCovers(field, entity)) {
                factor = Math.min(factor, field.dilationFactor);
            }
        }
        return factor;
    }

    private static boolean fieldCovers(ActiveField field, Entity entity) {
        double radiusSqr = (double) RADIUS_BLOCKS * RADIUS_BLOCKS;
        if (!field.dimension().equals(entity.level().dimension())
                || field.remainingTicks() <= 0 || field.suspended()
                || entity.distanceToSqr(field.center().getX() + 0.5D, entity.getY(),
                        field.center().getZ() + 0.5D) > radiusSqr) {
            return false;
        }
        // Bullet time cannot slow what the field's owner cannot perceive.
        MinecraftServer server = entity.getServer();
        ServerPlayer viewer = server != null ? server.getPlayerList().getPlayer(field.owner.getUUID()) : null;
        return !PerceptionBlockers.isBlocked(viewer, entity);
    }

    /**
     * Owner Q7 (T3-27): the user of Made in Heaven (stand id, not its
     * classes) is not slowed while an acceleration runs in his level (its
     * TIME rate above 1), unless another source holds him back, as mode A
     * does with every user but the one who accelerates. His Stand counts
     * as him.
     */
    private static boolean isMadeInHeavenOwner(Entity entity) {
        Entity body = entity instanceof StandEntity stand
                ? stand.getUser()
                : entity;
        if (!(body instanceof LivingEntity living)
                || !(LevelTimeRates.rate(
                                LevelTimeRates.Channel.TIME,
                                living.level())
                        > 1.0F)) {
            return false;
        }
        StandPower power = StandPower.get(living);
        StandInstance standInstance = power != null
                ? power.getStandInstance().orElse(null)
                : null;
        if (standInstance == null
                || !NeoStandAddon.MADE_IN_HEAVEN.equals(
                        standInstance.getStandId())) {
            return false;
        }
        // another provider that asks the rates from inside its own answer
        // must not loop back through this one
        boolean[] asking = ASKING_OTHER_RATES.get();
        if (asking[0]) {
            return true;
        }
        asking[0] = true;
        try {
            return !(EntityTimeRates.rateExcluding(
                            EntityTimeRates.Channel.BEING,
                            living,
                            TIME_RATE_OWNER)
                    < 1.0F);
        }
        finally {
            asking[0] = false;
        }
    }

    private static boolean isExempt(Entity entity) {
        if (entity instanceof LivingEntity living
                && living.hasEffect(
                        NeoStandAddon.BULLET_TIME_EFFECT)) {
            return true;
        }
        if (entity instanceof StandEntity stand) {
            LivingEntity user = stand.getUser();
            return user != null && isActive(user);
        }
        return ACTIVE.containsKey(entity.getUUID());
    }

    private static void applyMarker(
            LivingEntity entity, int durationTicks) {
        entity.addEffect(new MobEffectInstance(
                NeoStandAddon.BULLET_TIME_EFFECT,
                Math.max(durationTicks, 1),
                0,
                false,
                true,
                true));
    }

    private static void clearMarker(LivingEntity user) {
        user.removeEffect(NeoStandAddon.BULLET_TIME_EFFECT);
        StandPower power = StandPower.get(user);
        StandEntity stand =
                power != null ? power.getSummonedStandEntity() : null;
        if (stand != null) {
            stand.removeEffect(NeoStandAddon.BULLET_TIME_EFFECT);
        }
    }

    private static void broadcast(
            ServerLevel level,
            UUID owner,
            ActiveField field,
            int remainingTicks,
            boolean active) {
        BulletTimeSyncPayload payload = payload(
                owner,
                field,
                remainingTicks,
                active);
        for (ServerPlayer observer : level.players()) {
            sendToObserver(observer, payload);
        }
    }

    private static void sendToObserver(
            ServerPlayer observer,
            BulletTimeSyncPayload payload) {
        if (observer.connection != null
                && observer.connection.hasChannel(
                        BulletTimeSyncPayload.TYPE)) {
            PacketDistributor.sendToPlayer(observer, payload);
        }
    }

    private static BulletTimeSyncPayload payload(
            UUID owner,
            ActiveField field,
            int remainingTicks,
            boolean active) {
        return new BulletTimeSyncPayload(
                owner,
                field.dimension().location(),
                field.center(),
                RADIUS_BLOCKS,
                remainingTicks,
                field.dilationFactor,
                active);
    }

    private static final class ActiveField {
        private final String id = UUID.randomUUID().toString();
        private final ServerPlayer owner;
        private final ResourceKey<Level> dimension;
        private final BlockPos center;
        private int remainingTicks = DURATION_TICKS;
        private float dilationFactor = (float) DILATION_FACTOR;
        private boolean suspended;

        private ActiveField(
                ServerPlayer owner,
                ResourceKey<Level> dimension,
                BlockPos center) {
            this.owner = owner;
            this.dimension = dimension;
            this.center = center;
        }

        private ResourceKey<Level> dimension() {
            return dimension;
        }

        private BlockPos center() {
            return center;
        }

        private int remainingTicks() {
            return remainingTicks;
        }

        private boolean suspended() {
            return suspended;
        }

        private void setSuspended(boolean suspended) {
            this.suspended = suspended;
        }

        private void tick() {
            remainingTicks--;
        }
    }
}
