package rotp.addons.anubis.client.render;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.TextureSheetParticle;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/** One of the puffs that make up the wisp of smoke over a broken blade: a picture of the game's own smoke, rising slowly. */
final class Puff extends TextureSheetParticle {
    private static final float UNIT_BLOCKS = 1 / 16F;
    private static final int LIFE_TICKS = 24;
    /** From the thickest picture to the thinnest. */
    private static final int PICTURES = 8;
    private static final float BORN_LARGE_UNITS = 1.6F;
    private static final float DIES_LARGE_UNITS = 2.8F;
    private static final float BORN_ALPHA = 0.75F;
    private static final float DIES_ALPHA = 0.1F;
    private static final double RISES_BLOCKS_PER_TICK = 0.02;
    private static final float SWAYS_BLOCKS_PER_TICK = 0.05F * UNIT_BLOCKS;
    private static final float SWAYS_RADIANS_PER_TICK = 0.12F;

    private final float swayFrom;
    private final float swayTo;

    Puff(ClientLevel level, Vec3 at) {
        super(level, at.x, at.y, at.z);
        lifetime = LIFE_TICKS;
        hasPhysics = false;
        setColor(0.70F, 0.69F, 0.74F);
        swayFrom = random.nextFloat() * Mth.TWO_PI;
        swayTo = random.nextFloat() * Mth.TWO_PI;
        show(0);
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
        float sway = SWAYS_BLOCKS_PER_TICK * Mth.sin(swayFrom + age * SWAYS_RADIANS_PER_TICK);
        move(sway * Mth.cos(swayTo), RISES_BLOCKS_PER_TICK, sway * Mth.sin(swayTo));
        show(Math.min(1, (float) age / LIFE_TICKS));
    }

    private void show(float share) {
        int picture = Math.max(0, PICTURES - 1 - (int) (share * PICTURES));
        setSprite(Grains.picture(ResourceLocation.withDefaultNamespace("generic_" + picture)));
        setAlpha(Mth.lerp(share, BORN_ALPHA, DIES_ALPHA));
    }

    @Override
    public float getQuadSize(float partialTick) {
        return Mth.lerp(Math.min(1, (age + partialTick) / LIFE_TICKS), BORN_LARGE_UNITS, DIES_LARGE_UNITS) / 2 * UNIT_BLOCKS;
    }

    @Override
    public ParticleRenderType getRenderType() {
        return ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT;
    }
}
