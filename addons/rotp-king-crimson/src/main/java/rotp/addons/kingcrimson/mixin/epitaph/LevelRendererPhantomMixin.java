package rotp.addons.kingcrimson.mixin.epitaph;

import javax.annotation.Nullable;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import net.minecraft.client.particle.Particle;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.world.phys.Vec3;
import rotp.addons.kingcrimson.client.epitaph.EpitaphClientSession;
import rotp.addons.kingcrimson.client.epitaph.EpitaphClipClient;
import rotp.addons.kingcrimson.client.epitaph.PhantomContext;

/**
 * A particle of a clip is made where the eye of now sees it as the eye of the future would, before the game's limit of
 * 32 blocks from the camera of now is applied: one beside a future eye far from the live one is not lost. What led up
 * to a clip makes none; a block's own event keeps its block's place.
 */
@Mixin(value = LevelRenderer.class, priority = 900)
public abstract class LevelRendererPhantomMixin {
    @Shadow
    @Nullable
    private Particle addParticleInternal(ParticleOptions options, boolean force, boolean decreased, double x, double y, double z,
            double xSpeed, double ySpeed, double zSpeed) {
        throw new AssertionError();
    }

    @Inject(method = "addParticleInternal(Lnet/minecraft/core/particles/ParticleOptions;ZZDDDDDD)Lnet/minecraft/client/particle/Particle;",
            at = @At("HEAD"), cancellable = true)
    private void kingCrimson$clipParticle(ParticleOptions options, boolean force, boolean decreased, double x, double y, double z,
            double xSpeed, double ySpeed, double zSpeed, CallbackInfoReturnable<Particle> cir) {
        if (!PhantomContext.active) {
            return;
        }
        if (PhantomContext.silent) {
            cir.setReturnValue(null);
            return;
        }
        if (PhantomContext.placing || PhantomContext.worldPlaced || !EpitaphClientSession.isClip()) {
            return;
        }
        Vec3 at = EpitaphClipClient.remap(new Vec3(x, y, z));
        PhantomContext.placing = true;
        try {
            cir.setReturnValue(addParticleInternal(options, force, decreased, at.x, at.y, at.z, xSpeed, ySpeed, zSpeed));
        }
        finally {
            PhantomContext.placing = false;
        }
    }
}
