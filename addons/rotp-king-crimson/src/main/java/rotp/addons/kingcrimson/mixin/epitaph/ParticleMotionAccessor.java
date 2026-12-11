package rotp.addons.kingcrimson.mixin.epitaph;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import net.minecraft.client.particle.Particle;

/** Where a particle of a clip was a tick ago and how it moves, so that it is moved whole and does not streak. */
@Mixin(Particle.class)
public interface ParticleMotionAccessor {
    @Accessor("xo")
    void kingCrimson$setXo(double xo);

    @Accessor("yo")
    void kingCrimson$setYo(double yo);

    @Accessor("zo")
    void kingCrimson$setZo(double zo);

    @Accessor("xd")
    double kingCrimson$xd();

    @Accessor("yd")
    double kingCrimson$yd();

    @Accessor("zd")
    double kingCrimson$zd();
}
