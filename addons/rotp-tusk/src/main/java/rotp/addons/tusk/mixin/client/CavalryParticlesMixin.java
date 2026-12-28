package rotp.addons.tusk.mixin.client;

import com.google.common.collect.EvictingQueue;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.Iterator;
import java.util.Map;
import java.util.Queue;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleEngine;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleType;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import rotp.addons.tusk.TuskAddon;
import rotp.addons.tusk.client.spin.TuskStoppedParticles;
import rotp.addons.tusk.entity.NailEntity;
import rotp.addons.tusk.entity.NailHoleEntity;
import rotp.addons.tusk.entity.TuskEntity;
import rotp.addons.tusk.time.TuskTimeStop;
import rotp.addons.tusk.util.TuskParticleEmitter;
import rotp.addons.tusk.util.TuskParticleSources;
import rotp.core.client.ClientTimeStopHandler;

/** 0.8.0 CavalryParticlesMixin: remembers which Tusk thing made a particle, and ticks it through stopped time. */
@Mixin(value = ParticleEngine.class, priority = 1100)
public abstract class CavalryParticlesMixin implements TuskStoppedParticles {
    @Shadow
    @Final
    private Map<ParticleRenderType, Queue<Particle>> particles;

    @Shadow
    @Final
    private Queue<Particle> particlesToAdd;

    @Shadow
    protected ClientLevel level;

    @Unique
    private final Map<Particle, Entity> rotp_t$sources = TuskParticleSources.newTable();

    // a source that is gone, or of another level, no longer moves its particles
    @Unique
    private boolean rotp_t$live(Particle particle) {
        Entity source = rotp_t$sources.get(particle);
        return source != null && !source.isRemoved() && source.level() == level && TuskTimeStop.moves(source);
    }

    @Inject(method = "createParticle(Lnet/minecraft/core/particles/ParticleOptions;DDDDDD)Lnet/minecraft/client/particle/Particle;",
            at = @At("RETURN"))
    private void rotp_t$rememberSource(ParticleOptions options, double x, double y, double z, double dx, double dy,
            double dz, CallbackInfoReturnable<Particle> result) {
        Particle particle = result.getReturnValue();
        if (particle == null || level == null) {
            return;
        }
        // the emitter itself: the scope a Tusk thing makes its particle in, or the id its particle carries
        Entity source = TuskParticleEmitter.current();
        ParticleType<?> type = options.getType();
        if (source != null) {
            source = source.level() == level ? source : null;
        } else if (type == TuskAddon.NAIL_HOLE.get() || type == TuskAddon.HOLE_VORTEX.get()
                || type == TuskAddon.STEEL_SPIN_TRAIL.get()) {
            Entity candidate = level.getEntity((int) dy);
            if (candidate instanceof NailEntity || candidate instanceof NailHoleEntity) {
                source = candidate;
            }
        } else if (type == TuskAddon.GOLD_IMPACT_A.get() || type == TuskAddon.GOLD_IMPACT_B.get()
                || type == TuskAddon.GOLD_IMPACT_C.get()) {
            if (level.getEntity(TuskParticleEmitter.id(dy, dz)) instanceof TuskEntity stand
                    && stand.getAct() == TuskAddon.ACT_4) {
                source = stand;
            }
        }
        if (source != null) {
            rotp_t$sources.put(particle, source);
        }
    }

    /** The engine drops its particles with the level (login, respawn, disconnect); their sources go with them. */
    @Inject(method = "setLevel(Lnet/minecraft/client/multiplayer/ClientLevel;)V", at = @At("HEAD"))
    private void rotp_t$forgetSources(ClientLevel level, CallbackInfo ci) {
        rotp_t$sources.clear();
    }

    @Override
    public void rotp_t$tickStoppedParticles() {
        // no Tusk particle remembered: nothing of the engine's queues to walk
        if (rotp_t$sources.isEmpty()) {
            return;
        }
        rotp_t$sources.keySet().removeIf(particle -> !particle.isAlive());
        if (!ClientTimeStopHandler.isTimeStoppedStatic()) {
            return;
        }
        for (Queue<Particle> queue : particles.values()) {
            Iterator<Particle> iterator = queue.iterator();
            while (iterator.hasNext()) {
                Particle particle = iterator.next();
                if (rotp_t$live(particle)) {
                    particle.tick();
                    if (!particle.isAlive()) {
                        iterator.remove();
                        rotp_t$sources.remove(particle);
                    }
                }
            }
        }
        Iterator<Particle> pending = particlesToAdd.iterator();
        while (pending.hasNext()) {
            Particle particle = pending.next();
            if (rotp_t$live(particle)) {
                pending.remove();
                particles.computeIfAbsent(particle.getRenderType(), type -> EvictingQueue.create(16384)).add(particle);
            }
        }
    }

    @Redirect(method = "render(Lnet/minecraft/client/renderer/LightTexture;Lnet/minecraft/client/Camera;FLnet/minecraft/client/renderer/culling/Frustum;Ljava/util/function/Predicate;)V",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/client/particle/Particle;render(Lcom/mojang/blaze3d/vertex/VertexConsumer;Lnet/minecraft/client/Camera;F)V"))
    private void rotp_t$liveFrame(Particle particle, VertexConsumer consumer, Camera camera, float partial) {
        particle.render(consumer, camera, !rotp_t$sources.isEmpty() && rotp_t$live(particle)
                ? Minecraft.getInstance().getTimer().getGameTimeDeltaPartialTick(true) : partial);
    }
}
