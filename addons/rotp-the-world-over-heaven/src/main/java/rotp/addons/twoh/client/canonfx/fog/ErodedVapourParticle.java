package rotp.addons.twoh.client.canonfx.fog;

import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleProvider;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.client.particle.TextureSheetParticle;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import rotp.addons.twoh.client.canonfx.FxClock;
import rotp.addons.twoh.client.canonfx.fog.real.RealErosion;
import rotp.addons.twoh.client.canonfx.real.RealFx;

/**
 * Black vapour off an eroded entity (CANON-FX.md 3.6): the {@code rotp_twoh:eroded} effect's own particle, which vanilla
 * syncs to everyone who sees the entity and spawns about five times a second. Each spawn gives three wisps: a black (one
 * in four dark violet) square that rises, sways, grows and shrinks in texel steps (3, 4, 5, 5, 4, 3) and fades over 24
 * ticks. Near the eye the squares fade out (FogShapes.vapourEyeFade): vanilla spawns an effect's particles on the local
 * player too, so in first person his own vapour would cross the middle of his view.
 */
@OnlyIn(Dist.CLIENT)
public final class ErodedVapourParticle extends TextureSheetParticle {
    static final int LIFE = 24;
    static final int[] SIZES = {3, 4, 5, 5, 4, 3};
    static final int BLACK = 0x0A0710;
    static final int VIOLET = 0x2A1238;
    private final float sway;

    ErodedVapourParticle(ClientLevel level, double x, double y, double z, SpriteSet sprites, RandomSource random, boolean violet) {
        super(level, x, y, z);
        pickSprite(sprites);
        int c = violet ? VIOLET : BLACK;
        setColor(((c >> 16) & 255) / 255.0F, ((c >> 8) & 255) / 255.0F, (c & 255) / 255.0F);
        lifetime = LIFE;
        gravity = 0.0F;
        hasPhysics = false;
        xd = 0.0;
        yd = 0.04;
        zd = 0.0;
        sway = random.nextFloat() * 6.28F;
        alpha = 0.92F;
        quadSize = SIZES[0] / 32.0F;
    }

    /** The texel size at an age: one step of {@link #SIZES} every 4 ticks. */
    static int texels(int age) {
        return SIZES[Math.min(SIZES.length - 1, Math.max(0, age / 4))];
    }

    static float alphaAt(int age) {
        return 0.92F * (float) Math.pow(Math.max(0.0F, 1.0F - age / (float) LIFE), 0.7);
    }

    @Override
    public void tick() {
        super.tick();
        xd = 0.004 * Math.sin(age * 0.4 + sway);
        yd = 0.04;
        quadSize = texels(age) / 32.0F;
        alpha = alphaAt(age);
    }

    /** Not drawn while the realistic version draws the vapour (CANON-FX.md 12.4.6); it keeps living, so a switch back
     * shows it at once. */
    @Override
    public void render(VertexConsumer buffer, Camera camera, float partial) {
        if (!RealFx.draws(RealFx.Item.EROSION)) {
            renderNearEye(buffer, camera, partial);
        }
    }

    private void renderNearEye(VertexConsumer buffer, Camera camera, float partial) {
        float near = nearEye(camera.getPosition(), Mth.lerp(partial, xo, x), Mth.lerp(partial, yo, y), Mth.lerp(partial, zo, z));
        if (near < FogShapes.EYE_DROP) {
            return;
        }
        float base = alpha;
        alpha = base * near;
        super.render(buffer, camera, partial);
        alpha = base;
    }

    /** How much of a square at (x, y, z) is drawn for an eye at {@code eye}. */
    static float nearEye(Vec3 eye, double x, double y, double z) {
        double dx = x - eye.x, dy = y - eye.y, dz = z - eye.z;
        return FogShapes.vapourEyeFade(Math.sqrt(dx * dx + dy * dy + dz * dz));
    }

    @Override
    public ParticleRenderType getRenderType() {
        return ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT;
    }

    /** One vanilla effect spawn: this particle and two more around it. */
    public record Provider(SpriteSet sprites) implements ParticleProvider<SimpleParticleType> {
        @Override
        public Particle createParticle(SimpleParticleType type, ClientLevel level, double x, double y, double z, double xs,
                                       double ys, double zs) {
            RealErosion.spawned(level, x, y, z, FxClock.ticks(level));
            if (RealFx.draws(RealFx.Item.EROSION)) {
                return null;
            }
            RandomSource random = level.getRandom();
            for (int i = 0; i < 2; i++) {
                Minecraft.getInstance().particleEngine.add(new ErodedVapourParticle(level,
                        x + (random.nextDouble() - 0.5) * 0.3, y + (random.nextDouble() - 0.5) * 0.3,
                        z + (random.nextDouble() - 0.5) * 0.3, sprites, random, random.nextInt(4) == 0));
            }
            return new ErodedVapourParticle(level, x, y, z, sprites, random, random.nextInt(4) == 0);
        }
    }
}
