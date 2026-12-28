package rotp.addons.twoh.client.overwrite.body.mixin;

import net.minecraft.client.particle.Particle;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Where a particle was in the last tick: between that and its place it is drawn. */
@Mixin(Particle.class)
public interface ParticleOrigin {
    @Accessor("xo")
    void twoh$cameFromX(double x);

    @Accessor("yo")
    void twoh$cameFromY(double y);

    @Accessor("zo")
    void twoh$cameFromZ(double z);
}
