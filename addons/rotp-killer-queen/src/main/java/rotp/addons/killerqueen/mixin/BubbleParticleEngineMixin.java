package rotp.addons.killerqueen.mixin;

import java.util.Map;
import java.util.Queue;
import java.util.UUID;

import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import rotp.addons.killerqueen.client.BubbleBombClientVisibility;
import rotp.addons.killerqueen.client.BubblePathSources;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleEngine;
import net.minecraft.client.particle.ParticleRenderType;

@Mixin(ParticleEngine.class)
abstract class BubbleParticleEngineMixin {
    @Shadow @Final private Map<ParticleRenderType, Queue<Particle>> particles;
    @Unique private final Map<Particle, UUID> kq$pathSources = BubblePathSources.newTable();

    @Inject(method = "tick()V", at = @At("TAIL"))
    private void captureBubblesParticleView(CallbackInfo callback) {
        BubbleBombClientVisibility.recordParticles((ParticleEngine) (Object) this, particles, kq$pathSources);
    }

    @Inject(method = "add(Lnet/minecraft/client/particle/Particle;)V", at = @At("HEAD"))
    private void tagBubblePathParticle(Particle particle, CallbackInfo callback) {
        UUID source = BubbleBombClientVisibility.pathEffectSource();
        if (source != null) {
            kq$pathSources.put(particle, source);
        }
    }
}
