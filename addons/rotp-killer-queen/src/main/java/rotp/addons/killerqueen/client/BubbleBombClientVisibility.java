package rotp.addons.killerqueen.client;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.UUID;

import javax.annotation.Nullable;

import rotp.addons.killerqueen.KillerQueenAddon;
import rotp.addons.killerqueen.entity.BubbleBombEntity;
import rotp.addons.killerqueen.entity.BubbleBombSettings;
import rotp.addons.killerqueen.entity.BubbleBombVisibility;
import rotp.addons.killerqueen.network.BubbleBombPathBreakPayload;
import rotp.core.client.ClientGlobals;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleEngine;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.AreaEffectCloud;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.LevelEvent;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

@EventBusSubscriber(modid = KillerQueenAddon.MOD_ID, value = Dist.CLIENT)
public final class BubbleBombClientVisibility {
    // the path break's own thread: a particle AsyncParticles' workers add meanwhile is not the bubble's
    private static final ThreadLocal<UUID> PATH_EFFECT_SOURCE = new ThreadLocal<>();
    @Nullable
    private static ParticleView tickedParticles;

    private BubbleBombClientVisibility() {}

    public static void recordParticles(ParticleEngine engine, Map<ParticleRenderType, Queue<Particle>> queues,
            Map<Particle, UUID> sources) {
        tickedParticles = new ParticleView(engine, queues != null ? queues.values() : List.of(), sources);
    }

    @Nullable
    public static UUID pathEffectSource() {
        return PATH_EFFECT_SOURCE.get();
    }

    private record ParticleView(ParticleEngine engine, Collection<Queue<Particle>> queues, Map<Particle, UUID> sources) {}

    private static final class ParticleReveal {
        private final BubbleBombEntity bubble;
        private final Vec3 centre;
        private boolean revealed;

        private ParticleReveal(BubbleBombEntity bubble, Vec3 centre) {
            this.bubble = bubble;
            this.centre = centre;
        }
    }

    static void playPathBreak(BubbleBombPathBreakPayload payload) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) {
            return;
        }
        UUID previous = PATH_EFFECT_SOURCE.get();
        PATH_EFFECT_SOURCE.set(payload.bubble());
        try {
            level.levelEvent(LevelEvent.PARTICLES_DESTROY_BLOCK, payload.pos(), payload.stateId());
        }
        finally {
            PATH_EFFECT_SOURCE.set(previous);
        }
    }

    // the next server sends its own at login
    @SubscribeEvent
    public static void onLoggingOut(net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent.LoggingOut event) {
        BubbleBombSettings.receive(null);
    }

    @SubscribeEvent
    public static void afterClientTick(ClientTickEvent.Post event) {
        Minecraft minecraft = Minecraft.getInstance();
        ParticleView particles = tickedParticles != null && tickedParticles.engine() == minecraft.particleEngine
                ? tickedParticles : null;
        tickedParticles = null;
        ClientLevel level = minecraft.level;
        Entity camera = minecraft.getCameraEntity();
        if (level == null || minecraft.player == null || camera == null || minecraft.isPaused()) {
            return;
        }
        boolean checkEnvironment = ClientGlobals.canSeeStands && !BubbleBombSettings.visibleToOthers();
        double radius = BubbleBombSettings.revealParticleRadius();
        List<ParticleReveal> pending = new ArrayList<>();
        for (Entity entity : level.entitiesForRendering()) {
            if (!(entity instanceof BubbleBombEntity bubble)) {
                continue;
            }
            if (!checkEnvironment || bubble.isOwnedBy(minecraft.player.getUUID())
                    || !bubble.shouldRender(camera.getX(), camera.getY(), camera.getZ())) {
                bubble.setClientRevealed(false);
                continue;
            }
            AABB bounds = bubble.getBoundingBox();
            Vec3 centre = bounds.getCenter();
            if (intersectsFluid(level, bounds) || insideCloud(level, bounds, centre)) {
                bubble.setClientRevealed(true);
            }
            else if (particles != null) {
                pending.add(new ParticleReveal(bubble, centre));
            }
            else {
                bubble.setClientRevealed(false);
            }
        }
        if (particles != null && !pending.isEmpty()) {
            scanParticles(particles, pending, radius);
            for (ParticleReveal reveal : pending) {
                reveal.bubble.setClientRevealed(reveal.revealed);
            }
        }
    }

    private static boolean intersectsFluid(ClientLevel level, AABB bounds) {
        for (BlockPos pos : BlockPos.betweenClosed(BlockPos.containing(bounds.minX, bounds.minY, bounds.minZ),
                BlockPos.containing(bounds.maxX, bounds.maxY, bounds.maxZ))) {
            FluidState fluid = level.getFluidState(pos);
            if (!fluid.isEmpty()) {
                for (AABB shape : fluid.getShape(level, pos).toAabbs()) {
                    if (bounds.intersects(shape.move(pos))) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    private static boolean insideCloud(ClientLevel level, AABB bounds, Vec3 centre) {
        for (AreaEffectCloud cloud : level.getEntitiesOfClass(AreaEffectCloud.class, bounds, Entity::isAlive)) {
            double dx = centre.x - cloud.getX();
            double dz = centre.z - cloud.getZ();
            double radius = cloud.getRadius();
            if (dx * dx + dz * dz <= radius * radius) {
                return true;
            }
        }
        return false;
    }

    private static void scanParticles(ParticleView view, List<ParticleReveal> pending, double radius) {
        double radiusSquared = radius * radius;
        // Cells wider than the radius keep all matches in the same or an adjoining cell, including rounded boundaries.
        double cellSize = 2.0D * Math.max(1.0D, Math.abs(radius));
        Map<BlockPos, List<ParticleReveal>> cells = new HashMap<>();
        for (ParticleReveal reveal : pending) {
            BlockPos cell = particleCell(reveal.centre, cellSize);
            for (BlockPos neighbor : BlockPos.betweenClosed(cell.offset(-1, -1, -1), cell.offset(1, 1, 1))) {
                cells.computeIfAbsent(neighbor.immutable(), ignored -> new ArrayList<>()).add(reveal);
            }
        }

        int remaining = pending.size();
        try {
            for (Queue<Particle> queue : view.queues()) {
                for (Particle particle : queue) {
                    if (!particle.isAlive()) {
                        continue;
                    }
                    Vec3 pos = particle.getPos();
                    List<ParticleReveal> nearby = cells.get(particleCell(pos, cellSize));
                    if (nearby == null) {
                        continue;
                    }
                    UUID source = view.sources().get(particle);
                    for (ParticleReveal reveal : nearby) {
                        if (!reveal.revealed && BubbleBombVisibility.particleReveals(true,
                                reveal.bubble.getUUID().equals(source), pos.distanceToSqr(reveal.centre),
                                radiusSquared)) {
                            reveal.revealed = true;
                            if (--remaining == 0) {
                                return;
                            }
                        }
                    }
                }
            }
        }
        catch (RuntimeException | LinkageError unavailable) {
            // A replacement particle engine can leave its queues unreadable.
        }
    }

    private static BlockPos particleCell(Vec3 pos, double size) {
        return BlockPos.containing(pos.x / size, pos.y / size, pos.z / size);
    }
}
