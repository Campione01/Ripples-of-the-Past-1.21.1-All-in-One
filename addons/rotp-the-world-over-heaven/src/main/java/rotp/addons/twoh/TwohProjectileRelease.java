package rotp.addons.twoh;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.entity.ProjectileImpactEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;
import org.jetbrains.annotations.Nullable;
import rotp.addons.twoh.net.ProjectileReleasePayloads;
import rotp.addons.twoh.net.ProjectileReleasePayloads.Fx;
import rotp.addons.twoh.net.ProjectileReleasePayloads.Phase;
import rotp.addons.twoh.net.ProjectileReleasePayloads.Request;
import rotp.addons.twoh.overwrite.OverwriteAvailability;
import rotp.addons.twoh.overwrite.OverwriteDefinitions;
import rotp.core.api.perception.PerceptionBlockers;
import rotp.core.api.time.EntityTimeRates;
import rotp.core.customobjects.entity_projectile.KnifeEntity;
import rotp.core.customobjects.entity_projectile.OwnerBoundProjectileEntity;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.init.ModStatusEffects;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.subsystems.timestop.TimeStopState;

final class TwohProjectileRelease {
    private static final int INTERVAL = 3;
    private static final Map<ServerPlayer, Sequence> SEQUENCES = new WeakHashMap<>();
    private static final Map<Projectile, Launch> LAUNCHES = new WeakHashMap<>();
    // Live knives only. A null value means flying, ZERO a deferred impact owned by KnifeEntity.
    private static final Map<KnifeEntity, Vec3> KNIVES = new WeakHashMap<>();

    private TwohProjectileRelease() {}

    static void register(PayloadRegistrar registrar) {
        registrar.playToServer(Request.TYPE, Request.STREAM_CODEC, (payload, context) -> {
            if (context.player() instanceof ServerPlayer player) {
                request(player, payload.volley());
            }
        });
        registrar.playToClient(Fx.TYPE, Fx.STREAM_CODEC, (payload, context) -> ProjectileReleasePayloads.receive(payload));
    }

    static void registerEvents(IEventBus bus) {
        bus.addListener(TwohProjectileRelease::tick);
        bus.addListener(TwohProjectileRelease::startTracking);
        bus.addListener(EventPriority.LOWEST, TwohProjectileRelease::join);
        bus.addListener(TwohProjectileRelease::leave);
        bus.addListener(EventPriority.LOWEST, EntityTickEvent.Pre.class, TwohProjectileRelease::observeKnife);
        bus.addListener(EventPriority.LOWEST, EntityTickEvent.Post.class, TwohProjectileRelease::observeKnife);
        bus.addListener(EventPriority.LOWEST, TwohProjectileRelease::impact);
    }

    private record Cast(ServerPlayer player, StandEntity stand, OverwriteAvailability.Rules rules) {}
    private record Held(int id, UUID uuid, @Nullable UUID record, long segment, float speed) {}
    private record Launch(UUID author, long segment) {}
    private record Sequence(ResourceKey<Level> dimension, UUID stand, long nextTick, Deque<Held> remaining) {}

    private static @Nullable Cast caster(ServerPlayer player) {
        StandEntity stand = TwohOverwriteRuntime.standFor(player);
        if (!TwohAttacks.activeStand(player, stand) || !StandPower.get(player).canUsePower()
                || player.connection == null || !player.connection.getConnection().isConnected()
                || ModStatusEffects.isStunned(stand) || TimeStopState.shouldFreezeOnServer(player)
                || TimeStopState.shouldFreezeOnServer(stand)
                || EntityTimeRates.rate(EntityTimeRates.Channel.STAND_ACTIONS, player) <= 0) {
            return null;
        }
        var rules = TwohOverwriteView.rules();
        return rules.allowProjectileOverwrite() ? new Cast(player, stand, rules) : null;
    }

    static int request(ServerPlayer player, boolean volley) {
        if (!TwohOverwriteSession.acceptRequest(player) || !volley && SEQUENCES.containsKey(player)) {
            return 0;
        }
        Cast cast = caster(player);
        int flown = cast == null ? 0 : release(cast, volley);
        if (flown == 0) player.displayClientMessage(Component.translatable("message.rotp_twoh.projectile_release.none"), true);
        return flown;
    }

    private static int release(Cast cast, boolean volley) {
        ServerPlayer player = cast.player();
        ServerLevel level = player.serverLevel();
        List<Held> shots = new ArrayList<>();
        for (var row : TwohProjectileStasis.Ledger.get(level).ofAuthor(player.getUUID())) {
            if (row.dimension().equals(level.dimension().location())
                    && level.getEntity(row.target()) instanceof Projectile projectile) {
                Held shot = held(cast, projectile);
                if (shot != null && row.id().equals(shot.record())) shots.add(shot);
            }
        }
        if (TimeStopState.getOwnMovementStop(player) != null) {
            for (KnifeEntity knife : KNIVES.keySet()) {
                if (knife.level() == level && knife.ownedBy(player) && TwohProjectileStasis.state(knife) == null) {
                    Held shot = held(cast, knife);
                    if (shot != null) shots.add(shot);
                }
            }
        }
        shots.sort(Comparator.comparingInt(Held::id));
        SEQUENCES.remove(player);
        return fire(cast, new ArrayDeque<>(shots), volley);
    }

    private static void tick(LevelTickEvent.Post event) {
        if (!(event.getLevel() instanceof ServerLevel level) || SEQUENCES.isEmpty()) return;
        for (var player : List.copyOf(SEQUENCES.keySet())) {
            if (player.level() != level) continue;
            Sequence sequence = SEQUENCES.get(player);
            if (sequence == null) continue;
            Cast cast = caster(player);
            if (cast == null || !sequence.dimension().equals(level.dimension())
                    || !sequence.stand().equals(cast.stand().getUUID())) {
                SEQUENCES.remove(player);
            }
            else if (level.getGameTime() >= sequence.nextTick()) {
                SEQUENCES.remove(player);
                fire(cast, sequence.remaining(), false);
            }
        }
    }

    private static int fire(Cast cast, Deque<Held> shots, boolean volley) {
        if (shots.isEmpty()) return 0;
        ServerPlayer player = cast.player();
        ServerLevel level = player.serverLevel();
        LivingEntity aim = cast.stand().aimsWithoutUser() ? cast.stand() : player;
        Vec3 point = crosshair(aim, cast.stand());
        int count = 0;
        while (!shots.isEmpty()) {
            Held shot = shots.removeFirst();
            // Never let a queued shot consume a later hold, a replacement entity or a later stop.
            if (!(level.getEntity(shot.id()) instanceof Projectile projectile)
                    || !shot.equals(held(cast, projectile))) continue;
            if (shot.record() != null && !TwohProjectileStasis.release(projectile, shot.record())) continue;
            if (projectile instanceof KnifeEntity knife) {
                KNIVES.put(knife, null);
                TwohKnifeAttack.release(knife, shot.segment() != 0);
            }
            boolean taken = !projectile.ownedBy(player);
            if (taken) {
                if (projectile instanceof AbstractArrow arrow) {
                    var pickup = arrow.pickup;
                    arrow.setOwner(player);
                    arrow.pickup = pickup;
                }
                else {
                    projectile.setOwner(player);
                }
            }
            projectile.leftOwner = false;
            Vec3 direction = point.subtract(projectile.position());
            if (direction.lengthSqr() < 1.0E-8) direction = aim.getLookAngle();
            projectile.shoot(direction.x, direction.y, direction.z, shot.speed(), 0);
            projectile.hasImpulse = true;
            if (taken) pairAgain(level, projectile);
            LAUNCHES.put(projectile, new Launch(player.getUUID(), shot.segment()));
            broadcast(projectile, Phase.RELEASED);
            ++count;
            if (!volley) break;
        }
        if (!shots.isEmpty()) {
            SEQUENCES.put(player, new Sequence(level.dimension(), cast.stand().getUUID(),
                    level.getGameTime() + INTERVAL, shots));
        }
        return count;
    }

    /**
     * A client learns a projectile's owner only from its spawn packet: those that already see a taken shot see it
     * anew, or they steer it (a loyal trident's return) and spare it (its own owner) as the old owner's.
     */
    private static void pairAgain(ServerLevel level, Projectile projectile) {
        var chunks = level.getChunkSource();
        if (!chunks.chunkMap.getPlayersWatching(projectile).isEmpty()) {
            chunks.removeEntity(projectile);
            chunks.addEntity(projectile);
        }
    }

    private static Vec3 crosshair(LivingEntity aim, StandEntity stand) {
        Vec3 from = aim.getEyePosition();
        Vec3 to = from.add(aim.getLookAngle().scale(TwohTuning.KNIFE_AIM_RANGE));
        Vec3 end = TwohRaycast.loadedBlocks(aim.level()).clip(new ClipContext(from, to,
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, aim)).getLocation();
        var hit = TwohRaycast.clipEntities(aim.level(), aim, from, end, entity -> entity.isPickable()
                && !entity.isSpectator() && !(entity instanceof Projectile)
                && (entity instanceof LivingEntity living ? TwohAttacks.canAffect(stand, living)
                        && !PerceptionBlockers.isBlocked(aim, living, PerceptionBlockers.Sight.AIM)
                        : stand.canAttackEntity(entity)), 0);
        return hit == null ? end : hit.getLocation();
    }

    private static boolean flies(Projectile projectile) {
        return projectile.isAlive() && !(projectile instanceof OwnerBoundProjectileEntity)
                && !(projectile instanceof AbstractArrow arrow && (arrow.inGround || arrow.isNoPhysics()))
                && !projectile.getType().is(TwohProjectileErasure.IMMUNE);
    }

    /** A knife let go in a stop of time hangs still again after its few free ticks, and stays there for the rest of it. */
    private static boolean flewIn(long segment, KnifeEntity knife) {
        Launch previous = LAUNCHES.get(knife);
        return segment != 0 && previous != null && previous.segment() == segment;
    }

    private static @Nullable Held held(Cast cast, Projectile projectile) {
        if (!flies(projectile) || EntityTimeRates.isPersonallyFrozen(projectile)) return null;
        ServerPlayer player = cast.player();
        var state = TwohProjectileStasis.state(projectile);
        if (state != null) {
            if (!state.author().equals(player.getUUID()) || !TwohProjectileStasis.held(projectile, state)) return null;
            var operation = OverwriteDefinitions.current().operation(state.operation());
            if (operation == null || OverwriteAvailability.checkEnabled(operation, cast.rules(),
                    operation.defaultMagnitude()) != OverwriteAvailability.Code.OK) return null;
        }
        long segment = 0;
        Vec3 motion = state != null ? state.originalMovement() : projectile.getDeltaMovement();
        if (projectile instanceof KnifeEntity knife) {
            segment = stopSegment(player, knife);
            if (segment < 0 || state == null && (segment == 0 || knife.canMoveInStoppedTime())) return null;
            if (state == null && flewIn(segment, knife)) return null;
            Vec3 paused = KNIVES.get(knife);
            if (Vec3.ZERO.equals(paused)) return null;
            motion = TwohKnifeAttack.releaseMotion(knife, player, cast.stand(), paused != null ? paused : motion);
        }
        else if (state == null || TimeStopState.shouldFreezeOnServer(projectile)) {
            return null;
        }
        if (motion == null || StandProof.carriesProtected(projectile)) return null;
        float speed = (float) motion.length();
        if (!Float.isFinite(speed)) return null;
        // An explicitly held projectile can have been stationary when written. Use the same
        // launch speed as projectile redirection in that case. A stop alone must retain real flight.
        if (speed < 1.0E-4F) {
            if (state == null) return null;
            speed = 1.0F;
        }
        return new Held(projectile.getId(), projectile.getUUID(), state == null ? null : state.id(), segment, speed);
    }

    /** Positive only for the thrower's current stop. A foreign overlapping stop always wins. */
    private static long stopSegment(ServerPlayer player, KnifeEntity knife) {
        var level = player.serverLevel();
        if (!level.hasData(ModDataAttachmentTypes.TIME_STOP.get())) return 0;
        var time = level.getData(ModDataAttachmentTypes.TIME_STOP.get());
        long segment = 0;
        for (var stop : time.getInstances()) {
            if (!stop.isActive() || !stop.covers(knife.chunkPosition())) continue;
            if (!knife.ownedBy(player) || stop.userId() != player.getId() || !stop.covers(player.chunkPosition())) {
                return -1;
            }
            segment = time.getMovementSegmentToken(stop);
        }
        return segment;
    }

    private static void join(EntityJoinLevelEvent event) {
        if (event.getLevel() instanceof ServerLevel && event.getEntity() instanceof KnifeEntity knife) {
            KNIVES.put(knife, null);
        }
    }

    private static void leave(EntityLeaveLevelEvent event) {
        if (!(event.getLevel() instanceof ServerLevel)) return;
        if (event.getEntity() instanceof ServerPlayer player) SEQUENCES.remove(player);
        if (event.getEntity() instanceof Projectile projectile) {
            LAUNCHES.remove(projectile);
            if (projectile instanceof KnifeEntity knife) KNIVES.remove(knife);
        }
    }

    private static void observeKnife(EntityTickEvent event) {
        if (!(event.getEntity() instanceof KnifeEntity knife) || !(knife.level() instanceof ServerLevel level)
                || !knife.isAlive()) return;
        Vec3 paused = KNIVES.get(knife);
        if (Vec3.ZERO.equals(paused) && level.hasData(ModDataAttachmentTypes.TIME_STOP.get())
                && level.getData(ModDataAttachmentTypes.TIME_STOP.get()).isTimeStopped(knife)) return;
        if (!knife.inGround && !knife.canMoveInStoppedTime() && knife.getOwner() instanceof ServerPlayer player
                && TheWorldOverHeavenAddon.isTwoh(player) && stopSegment(player, knife) > 0) {
            // The last free tick may be the last event under an ordinary stop. Under an absolute
            // stop the next tick still runs, so also catch knives arriving with no free ticks left.
            if (paused == null && knife.getDeltaMovement().lengthSqr() > 0) {
                KNIVES.put(knife, knife.getDeltaMovement());
                broadcast(knife, Phase.HELD);
            }
        }
        else if (paused != null) {
            KNIVES.put(knife, null);
            if (!Vec3.ZERO.equals(paused)) broadcast(knife, Phase.CLEARED);
        }
    }

    private static void impact(ProjectileImpactEvent event) {
        Projectile projectile = event.getProjectile();
        if (!(projectile.level() instanceof ServerLevel level)
                || !(event.getRayTraceResult() instanceof EntityHitResult hit)) return;
        Launch launch = LAUNCHES.get(projectile);
        if (launch != null && projectile.getOwner() instanceof ServerPlayer player
                && launch.author().equals(player.getUUID())) {
            var power = StandPower.get(player);
            StandEntity stand = power == null ? null : power.getSummonedStandEntity();
            Entity target = hit.getEntity();
            if (target == player || target instanceof Player other
                    && (!level.getServer().isPvpAllowed() || !player.canHarmPlayer(other))
                    || stand != null && !stand.canAttackEntity(target)) {
                event.setCanceled(true);
                return;
            }
        }
        if (projectile instanceof KnifeEntity knife && level.hasData(ModDataAttachmentTypes.TIME_STOP.get())
                && level.getData(ModDataAttachmentTypes.TIME_STOP.get()).isTimeStopped(knife)) {
            KNIVES.put(knife, Vec3.ZERO);
        }
    }

    static void stasisChanged(Projectile projectile, boolean frozen) {
        broadcast(projectile, frozen || paused(projectile) ? Phase.HELD : Phase.CLEARED);
    }

    private static boolean paused(Projectile projectile) {
        Vec3 motion = KNIVES.get(projectile);
        return motion != null && !motion.equals(Vec3.ZERO);
    }

    private static void startTracking(PlayerEvent.StartTracking event) {
        if (event.getEntity() instanceof ServerPlayer viewer && event.getTarget() instanceof Projectile projectile) {
            var state = TwohProjectileStasis.state(projectile);
            if (paused(projectile) || state != null && TwohProjectileStasis.held(projectile, state)) {
                send(viewer, projectile, Phase.HELD);
            }
        }
    }

    static Fx cue(ServerPlayer viewer, Projectile projectile, Phase phase) {
        boolean held = phase == Phase.HELD;
        return new Fx(projectile.level().dimension().location(), projectile.getId(), projectile.getUUID(), projectile.position(),
                held ? Vec3.ZERO : projectile.getDeltaMovement(), phase, held && waitsFor(viewer, projectile));
    }

    /** Whether a press of this player's would let it fly, as far as a later message says when that is over. */
    private static boolean waitsFor(ServerPlayer player, Projectile projectile) {
        if (!flies(projectile)) return false;
        var state = TwohProjectileStasis.state(projectile);
        if (state != null) return state.author().equals(player.getUUID());
        if (!(projectile instanceof KnifeEntity knife)) return false;
        long segment = stopSegment(player, knife);
        return segment > 0 && !flewIn(segment, knife);
    }

    private static void broadcast(Projectile projectile, Phase phase) {
        if (projectile.level() instanceof ServerLevel level) {
            for (var viewer : level.getChunkSource().chunkMap.getPlayersWatching(projectile)) send(viewer, projectile, phase);
        }
    }

    private static void send(ServerPlayer viewer, Projectile projectile, Phase phase) {
        if (viewer.connection != null && viewer.connection.getConnection().isConnected()
                && viewer.connection.hasChannel(Fx.TYPE)) {
            TwohPayloads.send(viewer, cue(viewer, projectile, phase));
        }
    }
}
