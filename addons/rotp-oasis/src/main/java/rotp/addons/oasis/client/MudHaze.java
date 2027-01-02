package rotp.addons.oasis.client;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.TextureSheetParticle;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/** The thin brown haze round somebody who melts: the game's own smoke of a campfire, hardly to be seen, rising slowly. */
final class MudHaze extends TextureSheetParticle {
    private static final int LIFE_TICKS = 34;
    private static final float MOST_ALPHA = 0.2F;
    private static final double RISES_BLOCKS_PER_TICK = 0.012;
    /** Half its width in blocks. */
    private static final float SMALLEST_BLOCKS = 0.3F;
    private static final float LARGEST_BLOCKS = 0.5F;
    private static final int FIRST_PICTURE = 5;
    private static final int LAST_PICTURE = 9;

    MudHaze(ClientLevel level, Vec3 at) {
        super(level, at.x, at.y, at.z);
        lifetime = LIFE_TICKS;
        hasPhysics = false;
        quadSize = Mth.randomBetween(random, SMALLEST_BLOCKS, LARGEST_BLOCKS);
        yd = RISES_BLOCKS_PER_TICK;
        setColor(0.70F, 0.60F, 0.46F);
        setAlpha(0);
        setSprite(MudDrips.picture("big_smoke_" + Mth.nextInt(random, FIRST_PICTURE, LAST_PICTURE)));
    }

    @Override
    public void tick() {
        xo = x;
        yo = y;
        zo = z;
        if (age++ >= lifetime) {
            remove();
            return;
        }
        move(xd, yd, zd);
        setAlpha(MOST_ALPHA * Mth.sin(Mth.PI * age / lifetime));
    }

    @Override
    public ParticleRenderType getRenderType() {
        return ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT;
    }
}
