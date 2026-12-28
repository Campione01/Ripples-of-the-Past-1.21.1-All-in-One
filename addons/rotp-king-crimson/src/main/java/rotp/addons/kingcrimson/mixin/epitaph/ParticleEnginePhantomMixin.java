package rotp.addons.kingcrimson.mixin.epitaph;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.client.Minecraft;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleEngine;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.world.entity.Entity;
import rotp.addons.kingcrimson.client.epitaph.EpitaphClipClient;
import rotp.addons.kingcrimson.client.epitaph.PhantomContext;
import rotp.addons.kingcrimson.client.epitaph.EpitaphClientSession;

/**
 * A particle made while the phantoms are handled is a particle of the foreseen future: it takes its look. One of a
 * clip stands where the eye of the future would see it, and an emitter of a clip is the clip's own; what led up to a clip
 * makes none. A block's own event keeps its block's place. The flags speak for the client thread only: AsyncParticles
 * also adds particles from its tick workers, and none of those is a phantom's.
 */
@Mixin(value = ParticleEngine.class, priority = 900)
public abstract class ParticleEnginePhantomMixin {
    @Inject(method = "add(Lnet/minecraft/client/particle/Particle;)V", at = @At("HEAD"), cancellable = true)
    private void kingCrimson$phantomParticle(Particle effect, CallbackInfo ci) {
        if (!PhantomContext.active || !Minecraft.getInstance().isSameThread()) {
            return;
        }
        if (PhantomContext.silent) {
            ci.cancel();
            return;
        }
        EpitaphClientSession.look().tint(effect);
        if (EpitaphClientSession.isClip() && !PhantomContext.worldPlaced) {
            EpitaphClipClient.remap(effect, PhantomContext.placing);
        }
    }

    @Inject(method = "createTrackingEmitter(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/core/particles/ParticleOptions;)V",
            at = @At("HEAD"), cancellable = true)
    private void kingCrimson$phantomEmitter(Entity entity, ParticleOptions particle, CallbackInfo ci) {
        if (!PhantomContext.active || !Minecraft.getInstance().isSameThread()) {
            return;
        }
        // The game's own lifetime of an emitter made this way.
        if (PhantomContext.silent || EpitaphClientSession.adoptEmitter(entity, particle, 3)) {
            ci.cancel();
        }
    }

    @Inject(method = "createTrackingEmitter(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/core/particles/ParticleOptions;I)V",
            at = @At("HEAD"), cancellable = true)
    private void kingCrimson$phantomEmitterFor(Entity entity, ParticleOptions particle, int lifetime, CallbackInfo ci) {
        if (!PhantomContext.active || !Minecraft.getInstance().isSameThread()) {
            return;
        }
        if (PhantomContext.silent || EpitaphClientSession.adoptEmitter(entity, particle, lifetime)) {
            ci.cancel();
        }
    }
}
