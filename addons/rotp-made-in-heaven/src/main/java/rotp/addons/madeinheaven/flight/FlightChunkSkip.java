package rotp.addons.madeinheaven.flight;

import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;
import rotp.addons.madeinheaven.network.FlightChunkSkipPayloads;
import rotp.addons.madeinheaven.state.TimeAccelerationService;
import rotp.core.api.control.PlayerFlightTransit;
import rotp.core.api.gravity.DirectionalGravityApi;
import rotp.core.init.ModStatusEffects;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;

/** The MiH climb owns the flight. The server stores an accepted cursor beside its anchored player. */
public final class FlightChunkSkip implements PlayerFlightTransit.Controller {
    public static final FlightChunkSkip INSTANCE = new FlightChunkSkip();
    private static final double ENTER_SPEED_SQUARED = 8.0 * 8.0;
    private static final double EXIT_SPEED_SQUARED = 6.0 * 6.0;
    private static final int ENTER_TICKS = 3;
    private static final int EXIT_TICKS = 6;
    private static final int MAX_FLIGHTS = 4;
    private static final int OFFER_TICKS = 20;
    private static final int CRUISE_TICKS = 160;
    private static final int NO_SAMPLE_TICKS = 20;
    private static final int APPROACH_TICKS = 100;
    private static final int COMMITTED_TICKS = 40;
    private static final int TICKET_LEASE = 20;
    private static final int REENTRY_TICKS = 40;
    private static final double MAX_DISTANCE = 2048.0;
    private static final double MAX_HORIZONTAL_STEP = 48.0;
    private static final double MAX_VERTICAL_STEP = 24.0;

    private enum Phase { OFFERED, TRANSIT, APPROACH, COMMITTED_WAIT }
    // Clone runs before vanilla assigns the replacement player its final network entity ID.
    private final Map<ServerPlayer, Flyer> flyers = new IdentityHashMap<>();
    private final Map<ServerLevel, Long> eraseTicks = new WeakHashMap<>();
    private long sequence;

    private FlightChunkSkip() {}

    private static final class Flyer {
        boolean enabled;
        int fastTicks;
        long reenterAt;
        Vec3 normalDisplacement = Vec3.ZERO;
        @Nullable Flight flight;
    }

    private static final class Flight {
        final long id;
        final ServerLevel level;
        Phase phase = Phase.OFFERED;
        long deadline;
        Vec3 anchor = Vec3.ZERO;
        Vec3 cursor = Vec3.ZERO;
        Vec3 previousStep = Vec3.ZERO;
        Vec3 motionForTick = Vec3.ZERO;
        Vec3 motionSinceTick = Vec3.ZERO;
        float yaw;
        float pitch;
        long lastSampleTick;
        long lastSequence;
        int slowTicks;
        int descendingTicks;
        @Nullable Sample pending;
        @Nullable FlightChunkLanding landing;
        long ticketDeadline;
        int teleportId;
        @Nullable ChunkPos landingCenter;
        List<ChunkPos> landingChunks = List.of();
        boolean teleportAck;
        boolean terrainReady;
        boolean handedBack;
        boolean viewReleased;

        Flight(long id, ServerLevel level) {
            this.id = id;
            this.level = level;
            deadline = level.getGameTime() + OFFER_TICKS;
        }

        boolean anchored() {
            return phase == Phase.TRANSIT || phase == Phase.APPROACH;
        }
    }

    private record Sample(Vec3 position, float yaw, float pitch, boolean land) {}

    public void preference(ServerPlayer player, boolean enabled) {
        if (enabled && FlightChunkSkipPayloads.available(player)) {
            flyers.computeIfAbsent(player, ignored -> new Flyer()).enabled = true;
        } else {
            Flyer flyer = flyers.get(player);
            if (flyer != null) {
                flyer.enabled = false;
                interrupt(player);
                removeInactive(player, flyer);
            }
        }
    }

    @Override
    public void acceptedMove(ServerPlayer player, Vec3 displacement) {
        Flyer flyer = flyers.get(player);
        if (flyer != null && flyer.enabled && (flyer.flight == null || flyer.flight.phase == Phase.OFFERED)) {
            flyer.normalDisplacement = flyer.normalDisplacement.add(displacement);
        }
    }

    public void acceptOffer(ServerPlayer player, long id, Vec3 localPosition) {
        Flyer flyer = flyers.get(player);
        Flight flight = flyer == null ? null : flyer.flight;
        if (flight == null || flight.phase != Phase.OFFERED || flight.id != id) {
            return;
        }
        if (!entryPermitted(player, flyer) || !player.position().equals(localPosition)
                || player.serverLevel().getGameTime() >= flight.deadline) {
            finish(player, flyer, true, true);
            return;
        }

        flight.anchor = player.position();
        flight.cursor = flight.anchor;
        flight.yaw = player.getYRot();
        flight.pitch = player.getXRot();
        if (flyer.normalDisplacement.lengthSqr() > 0.0) {
            flight.previousStep = flyer.normalDisplacement;
        }
        flight.phase = Phase.TRANSIT;
        flight.deadline = flight.level.getGameTime() + CRUISE_TICKS;
        flight.lastSampleTick = flight.level.getGameTime();
        clearMotion(player, false);
        FlightChunkSkipPayloads.begin(player, id, flight.anchor, player.getYRot(), player.getXRot());
    }

    public void sample(ServerPlayer player, long id, long number, Vec3 position, float yaw, float pitch, boolean land) {
        Flight flight = flight(player);
        if (flight == null || flight.phase != Phase.TRANSIT || flight.id != id || number <= flight.lastSequence) {
            return;
        }
        if (!canContinue(player, flight, position)) {
            interrupt(player);
            return;
        }
        flight.lastSequence = number;
        flight.pending = new Sample(position, yaw, pitch, land);
    }

    public void tickStart(MinecraftServer server) {
        if (!server.tickRateManager().runsNormally()) {
            return;
        }
        for (ServerPlayer player : List.copyOf(flyers.keySet())) {
            Flight flight = flight(player);
            if (player.getServer() == server && flight != null && flight.anchored()) {
                flight.motionForTick = flight.motionSinceTick;
                flight.motionSinceTick = Vec3.ZERO;
                if (!canContinue(player, flight, flight.cursor)) {
                    interrupt(player);
                }
            }
        }
    }

    public void tickEnd(MinecraftServer server) {
        for (ServerPlayer player : List.copyOf(flyers.keySet())) {
            if (player.getServer() != server) {
                continue;
            }
            Flyer flyer = flyers.get(player);
            Flight flight = flyer.flight;
            if (flight == null) {
                considerOffer(player, flyer);
            } else if (flight.phase == Phase.OFFERED) {
                if (!entryPermitted(player, flyer) || flight.level.getGameTime() >= flight.deadline) {
                    finish(player, flyer, !PlayerFlightTransit.awaitingTeleport(player), true);
                }
            } else if (flight.phase == Phase.COMMITTED_WAIT) {
                tickCommitted(player, flyer, flight);
            } else if (!canContinue(player, flight, flight.cursor)) {
                interrupt(player);
            } else if (flight.phase == Phase.TRANSIT) {
                tickTransit(player, flyer, flight);
            } else {
                tickApproach(player, flyer, flight);
            }
            flyer.normalDisplacement = Vec3.ZERO;
            removeInactive(player, flyer);
        }
    }

    private void considerOffer(ServerPlayer player, Flyer flyer) {
        if (!entryPermitted(player, flyer) || flyer.normalDisplacement.horizontalDistanceSqr() < ENTER_SPEED_SQUARED) {
            flyer.fastTicks = 0;
            return;
        }
        if (++flyer.fastTicks < ENTER_TICKS || flyers.entrySet().stream().filter(entry ->
                entry.getKey().getServer() == player.getServer() && entry.getValue().flight != null).count() >= MAX_FLIGHTS) {
            return;
        }
        Flight flight = new Flight(++sequence, player.serverLevel());
        flight.previousStep = flyer.normalDisplacement;
        flyer.flight = flight;
        FlightChunkSkipPayloads.offer(player, flight.id);
    }

    private boolean entryPermitted(ServerPlayer player, Flyer flyer) {
        Vec3 position = player.position();
        return flyer.enabled && player.serverLevel().getGameTime() >= flyer.reenterAt
                && !PlayerFlightTransit.awaitingTeleport(player)
                && basicFlight(player) && aboveBuildLimit(player.serverLevel(), position)
                && withinBorder(player, position)
                && movementPermitted(player, position)
                && player.containerMenu == player.inventoryMenu && !player.isUsingItem()
                && FlightChunkLanding.allowsSegment(player.serverLevel(), position, position);
    }

    static boolean aboveBuildLimit(ServerLevel level, Vec3 position) {
        return position.y > level.getMaxBuildHeight();
    }

    private static boolean basicFlight(ServerPlayer player) {
        StandPower power = StandPower.get(player);
        StandEntity stand = power == null ? null : power.getSummonedStandEntity();
        return TimeAccelerationService.hasActiveFlightClimb(player) && player.isAlive() && !player.isRemoved()
                && !player.isSpectator() && !player.isChangingDimension() && !player.wonGame && !player.onGround()
                && !player.isPassenger() && !player.isVehicle() && !player.isSleeping()
                && !ModStatusEffects.isStunned(player) && DirectionalGravityApi.getEffectiveDirection(player) == Direction.DOWN
                && (player.isFallFlying() || player.mayFly() && player.getAbilities().flying)
                && (stand == null || !stand.isManuallyControlled() && stand.getCurStandAction() == null);
    }

    private boolean canContinue(ServerPlayer player, Flight flight, Vec3 position) {
        return player.serverLevel() == flight.level && basicFlight(player)
                && movementPermitted(player, flight.anchor) && movementPermitted(player, position);
    }

    private boolean movementPermitted(ServerPlayer player, Vec3 position) {
        ServerLevel level = player.serverLevel();
        return eraseTicks.getOrDefault(level, Long.MIN_VALUE) < level.getGameTime()
                && PlayerFlightTransit.movementPermitted(player, new ChunkPos(BlockPos.containing(position)));
    }

    private void tickTransit(ServerPlayer player, Flyer flyer, Flight flight) {
        long now = flight.level.getGameTime();
        Sample sample = flight.pending;
        flight.pending = null;
        if (sample != null) {
            acceptSample(player, flyer, flight, sample, now);
        } else if (now - flight.lastSampleTick >= NO_SAMPLE_TICKS) {
            interrupt(player);
        } else if (now >= flight.deadline) {
            approach(player, flight);
        }
    }

    private void acceptSample(ServerPlayer player, Flyer flyer, Flight flight, Sample sample, long now) {
        Vec3 position = sample.position();
        Vec3 step = position.subtract(flight.cursor);
        if (!canContinue(player, flight, position) || !withinBorder(player, position)
                || !Float.isFinite(sample.yaw()) || !Float.isFinite(sample.pitch())
                || step.horizontalDistanceSqr() > MAX_HORIZONTAL_STEP * MAX_HORIZONTAL_STEP
                || Math.abs(step.y) > MAX_VERTICAL_STEP
                || step.lengthSqr() - flight.previousStep.lengthSqr() > PlayerFlightTransit.speedLimitSquared(player)
                || !FlightChunkLanding.allowsSegment(flight.level, flight.cursor, position)) {
            finish(player, flyer, true, true);
            return;
        }
        flight.yaw = Mth.wrapDegrees(sample.yaw());
        flight.pitch = Mth.clamp(Mth.wrapDegrees(sample.pitch()), -90.0F, 90.0F);
        if (!aboveBuildLimit(flight.level, position) || position.distanceToSqr(flight.anchor) >= MAX_DISTANCE * MAX_DISTANCE) {
            approach(player, flight);
            return;
        }
        flight.cursor = position;
        flight.previousStep = step;
        flight.motionSinceTick = step;
        flight.lastSampleTick = now;
        flight.slowTicks = step.horizontalDistanceSqr() <= EXIT_SPEED_SQUARED ? flight.slowTicks + 1 : 0;
        flight.descendingTicks = step.y <= -0.75 ? flight.descendingTicks + 1 : 0;
        player.resetLastActionTime();
        if (sample.land() || flight.descendingTicks >= 2 || flight.slowTicks >= EXIT_TICKS || now >= flight.deadline) {
            approach(player, flight);
        }
    }

    private static boolean withinBorder(ServerPlayer player, Vec3 position) {
        var border = player.serverLevel().getWorldBorder();
        double halfWidth = player.getBbWidth() / 2.0;
        return Double.isFinite(position.y) && Math.abs(position.y) <= 2.0E7
                && position.x - halfWidth > border.getMinX() && position.x + halfWidth < border.getMaxX()
                && position.z - halfWidth > border.getMinZ() && position.z + halfWidth < border.getMaxZ();
    }

    private static void approach(ServerPlayer player, Flight flight) {
        flight.landing = new FlightChunkLanding(player, flight.cursor, flight.previousStep, flight.id);
        flight.phase = Phase.APPROACH;
        flight.deadline = flight.level.getGameTime() + APPROACH_TICKS;
        FlightChunkSkipPayloads.approach(player, flight.id);
    }

    private void tickApproach(ServerPlayer player, Flyer flyer, Flight flight) {
        if (flight.level.getGameTime() >= flight.deadline) {
            finish(player, flyer, true, true);
            return;
        }
        FlightChunkLanding landing = flight.landing;
        if (!landing.request()) {
            return;
        }
        Vec3 destination = landing.readyPosition();
        if (destination == null) {
            return;
        }
        if (!canContinue(player, flight, destination)) {
            finish(player, flyer, true, true);
            return;
        }

        long now = flight.level.getGameTime();
        flight.deadline = now + COMMITTED_TICKS;
        flight.ticketDeadline = now + TICKET_LEASE;
        clearMotion(player, true);
        flight.landingCenter = new ChunkPos(BlockPos.containing(destination));
        flight.landingChunks = landing.requiredChunks(destination);
        PlayerFlightTransit.teleport(player, destination, flight.yaw, flight.pitch, id -> announceCommit(player, flight, id));
        flight.phase = Phase.COMMITTED_WAIT;
        flight.level.getChunkSource().move(player);
        player.onUpdateAbilities();
    }

    private void tickCommitted(ServerPlayer player, Flyer flyer, Flight flight) {
        if (flight.landing != null && (flight.landing.normalSourceReady(player)
                || flight.level.getGameTime() >= flight.ticketDeadline)) {
            closeLanding(flight);
        }
        if (flight.level.getGameTime() >= flight.deadline || !movementPermitted(player, player.position())
                || !TimeAccelerationService.hasActiveFlightClimb(player)) {
            flight.handedBack = true;
        }
        if (flight.teleportAck && flight.terrainReady) {
            flight.handedBack = true;
            if (flight.landing == null) {
                finish(player, flyer, false, true);
            } else {
                FlightChunkSkipPayloads.finish(player, flight.id);
                flight.terrainReady = false;
                flight.viewReleased = true;
            }
        } else if (flight.viewReleased && flight.landing == null) {
            finish(player, flyer, false, false);
        }
    }

    @Override
    public void confirmedTeleport(ServerPlayer player, int id) {
        Flight flight = flight(player);
        if (flight != null && flight.phase == Phase.COMMITTED_WAIT && flight.teleportId == id) {
            flight.teleportAck = true;
        }
    }

    @Override
    public boolean resendingTeleport(ServerPlayer player, int id) {
        Flight flight = flight(player);
        if (flight == null || flight.phase != Phase.COMMITTED_WAIT || flight.teleportAck) {
            return false;
        }
        announceCommit(player, flight, id);
        return true;
    }

    private static void announceCommit(ServerPlayer player, Flight flight, int id) {
        flight.teleportId = id;
        flight.terrainReady = false;
        FlightChunkSkipPayloads.commit(player, flight.id, id, flight.landingCenter, flight.landingChunks);
    }

    public void clientReady(ServerPlayer player, long id, int teleportId) {
        Flight flight = flight(player);
        if (flight != null && flight.phase == Phase.COMMITTED_WAIT && flight.id == id && flight.teleportId == teleportId
                && !flight.viewReleased) {
            flight.terrainReady = true;
        }
    }

    @Override
    public boolean holdsBody(ServerPlayer player) {
        Flight flight = flight(player);
        return flight != null && flight.anchored();
    }

    @Override
    public boolean blocksMove(ServerPlayer player) {
        Flight flight = flight(player);
        return flight != null && (flight.anchored()
                || flight.phase == Phase.COMMITTED_WAIT && !flight.handedBack);
    }

    @Override
    @Nullable
    public Vec3 displacement(ServerPlayer player) {
        Flight flight = flight(player);
        return flight == null || !flight.anchored() ? null : flight.motionForTick;
    }

    @Nullable
    private Flight flight(ServerPlayer player) {
        Flyer flyer = flyers.get(player);
        return flyer == null ? null : flyer.flight;
    }

    public void interrupt(ServerPlayer player) {
        Flyer flyer = flyers.get(player);
        Flight flight = flyer == null ? null : flyer.flight;
        if (flight != null) {
            if (flight.phase == Phase.COMMITTED_WAIT) {
                flight.handedBack = true;
            } else {
                finish(player, flyer, true, true);
            }
        }
    }

    public void interruptOwner(ServerLevel level, @Nullable UUID owner) {
        if (owner != null) {
            ServerPlayer player = level.getServer().getPlayerList().getPlayer(owner);
            if (player != null) {
                interrupt(player);
            }
        }
    }

    @Override
    public void timeEraseTakesOver(ServerLevel level) {
        eraseTicks.put(level, level.getGameTime() + 1);
        for (ServerPlayer player : List.copyOf(flyers.keySet())) {
            if (player.serverLevel() == level) {
                interrupt(player);
            }
        }
    }

    @Override
    @Nullable
    public PlayerFlightTransit.ExternalTeleport externalTeleport(ServerPlayer player) {
        Flyer flyer = flyers.get(player);
        if (flyer == null) {
            return null;
        }
        flyer.normalDisplacement = Vec3.ZERO;
        flyer.fastTicks = 0;
        Flight flight = flyer.flight;
        if (flight == null) {
            return null;
        }
        finish(player, flyer, false, false);
        return new PlayerFlightTransit.ExternalTeleport(flight.phase == Phase.OFFERED,
                () -> FlightChunkSkipPayloads.finish(player, flight.id));
    }

    @Override
    public void forceDeath(ServerPlayer player) {
        leaveBody(player);
    }

    public void leaveBody(ServerPlayer player) {
        Flyer flyer = flyers.get(player);
        if (flyer != null) {
            finish(player, flyer, false, true);
        }
    }

    public void logout(ServerPlayer player) {
        Flyer flyer = flyers.remove(player);
        if (flyer != null) {
            finish(player, flyer, false, false);
        }
    }

    public void copyPreference(ServerPlayer oldPlayer, ServerPlayer replacement) {
        Flyer flyer = flyers.get(oldPlayer);
        boolean enabled = flyer != null && flyer.enabled;
        logout(oldPlayer);
        if (enabled) {
            flyers.computeIfAbsent(replacement, ignored -> new Flyer()).enabled = true;
        }
    }

    public void stop(MinecraftServer server) {
        for (ServerPlayer player : List.copyOf(flyers.keySet())) {
            if (player.getServer() == server) {
                logout(player);
            }
        }
    }

    private static void finish(ServerPlayer player, Flyer flyer, boolean returnPosition, boolean notify) {
        Flight flight = flyer.flight;
        flyer.flight = null;
        flyer.normalDisplacement = Vec3.ZERO;
        flyer.fastTicks = 0;
        if (flight == null) {
            return;
        }
        flyer.reenterAt = flight.level.getGameTime() + REENTRY_TICKS;
        closeLanding(flight);
        if (flight.anchored()) {
            clearMotion(player, true);
        }
        if (returnPosition && player.serverLevel() == flight.level && player.isAlive()) {
            PlayerFlightTransit.teleport(player, player.position(), player.getYRot(), player.getXRot(), id -> {});
            player.onUpdateAbilities();
        }
        if (notify) {
            FlightChunkSkipPayloads.finish(player, flight.id);
        }
    }

    private static void closeLanding(Flight flight) {
        if (flight.landing != null) {
            flight.landing.close();
            flight.landing = null;
        }
    }

    private static void clearMotion(ServerPlayer player, boolean stopGliding) {
        player.setDeltaMovement(Vec3.ZERO);
        player.setKnownMovement(Vec3.ZERO);
        player.resetFallDistance();
        if (stopGliding && player.isFallFlying()) {
            player.stopFallFlying();
        }
    }

    private void removeInactive(ServerPlayer player, Flyer flyer) {
        if (!flyer.enabled && flyer.flight == null) {
            flyers.remove(player);
        }
    }
}
