package rotp.addons.killerqueen.client;

import java.util.Collection;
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
    @Nullable
    private static UUID pathEffectSource;
    @Nullable
    private static ParticleView tickedParticles;

    private BubbleBombClientVisibility() {}

    public static void recordParticles(ParticleEngine engine, Map<ParticleRenderType, Queue<Particle>> queues,
            Map<Particle, UUID> sources) {
        tickedParticles = new ParticleView(engine, queues != null ? queues.values() : List.of(), sources);
    }

    @Nullable
    public static UUID pathEffectSource() {
        return pathEffectSource;
    }

    private record ParticleView(ParticleEngine engine, Collection<Queue<Particle>> queues, Map<Particle, UUID> sources) {}

    static void playPathBreak(BubbleBombPathBreakPayload payload) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) {
            return;
        }
        UUID previous = pathEffectSource;
        pathEffectSource = payload.bubble();
        try {
            level.levelEvent(LevelEvent.PARTICLES_DESTROY_BLOCK, payload.pos(), payload.stateId());
        }
        finally {
            pathEffectSource = previous;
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
        double radiusSquared = radius * radius;
        for (Entity entity : level.entitiesForRendering()) {
            if (entity instanceof BubbleBombEntity bubble) {
                boolean reveal = checkEnvironment && !bubble.isOwnedBy(minecraft.player.getUUID())
                        && bubble.shouldRender(camera.getX(), camera.getY(), camera.getZ())
                        && revealedInEnvironment(level, bubble, particles, radiusSquared);
                bubble.setClientRevealed(reveal);
            }
        }
    }

    private static boolean revealedInEnvironment(ClientLevel level, BubbleBombEntity bubble,
            @Nullable ParticleView particles, double radiusSquared) {
        AABB bounds = bubble.getBoundingBox();
        Vec3 centre = bounds.getCenter();
        return BubbleBombVisibility.revealed(intersectsFluid(level, bounds), insideCloud(level, bounds, centre),
                () -> hasParticle(particles, bubble.getUUID(), centre, radiusSquared));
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

    private static boolean hasParticle(@Nullable ParticleView view, UUID bubble, Vec3 centre,
            double radiusSquared) {
        if (view == null) {
            return false;
        }
        try {
            for (Queue<Particle> queue : view.queues()) {
                for (Particle particle : queue) {
                    if (BubbleBombVisibility.particleReveals(particle.isAlive(),
                            bubble.equals(view.sources().get(particle)),
                            particle.getPos().distanceToSqr(centre), radiusSquared)) {
                        return true;
                    }
                }
            }
        }
        catch (RuntimeException | LinkageError unavailable) {
            // A replacement particle engine can leave its queues unreadable.
            return false;
        }
        return false;
    }
}
