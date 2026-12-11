package rotp.addons.tusk.client.particle;

import com.mojang.blaze3d.vertex.VertexConsumer;
import javax.annotation.Nullable;
import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleProvider;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.client.particle.TextureSheetParticle;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;
import rotp.addons.tusk.entity.NailHoleEntity;

/** The hole's opening sprite, flat on the surface and lit up as it opens (0.8.0 NailHoleParticle). */
public final class NailHoleParticle extends TextureSheetParticle {
    private final SpriteSet sprites;
    private final Direction normal;
    @Nullable
    private NailHoleEntity source;

    private NailHoleParticle(ClientLevel level, double x, double y, double z, Direction normal, SpriteSet sprites) {
        super(level, x, y, z, 0.0, 0.0, 0.0);
        this.normal = normal;
        this.sprites = sprites;
        xd = yd = zd = 0.0;
        hasPhysics = false;
        age = 0;
        lifetime = 8;
        quadSize = 0.55F;
        rCol = gCol = bCol = 0.99F;
        setSpriteFromAge(sprites);
    }

    @Override
    public void tick() {
        xo = x;
        yo = y;
        zo = z;
        if (age++ >= lifetime) {
            remove();
        } else {
            setSpriteFromAge(sprites);
        }
    }

    @Override
    public void render(VertexConsumer buffer, Camera camera, float partial) {
        Vec3 anchor = camera.getPosition();
        float px = (float) (Mth.lerp(partial, xo, x) - anchor.x);
        float py = (float) (Mth.lerp(partial, yo, y) - anchor.y);
        float pz = (float) (Mth.lerp(partial, zo, z) - anchor.z);
        float half = getQuadSize(partial) * 0.5F * (source == null ? 1.0F : source.visualWidth(partial));
        Vector3f[] corners = {new Vector3f(-half, 0.0F, -half), new Vector3f(-half, 0.0F, half),
                new Vector3f(half, 0.0F, half), new Vector3f(half, 0.0F, -half)};
        float[] u = {getU1(), getU1(), getU0(), getU0()};
        float[] v = {getV1(), getV0(), getV0(), getV1()};
        int light = getLightColor(partial);
        for (int i = 0; i < 4; i++) {
            Vector3f point = corners[i].rotate(normal.getRotation()).add(px, py, pz);
            buffer.addVertex(point.x, point.y, point.z).setUv(u[i], v[i]).setColor(rCol, gCol, bCol, alpha)
                    .setLight(light);
        }
    }

    @Override
    public int getLightColor(float partial) {
        int light = super.getLightColor(partial);
        int block = light & 0xFF;
        int sky = light >> 16 & 0xFF;
        float progress = Mth.clamp((age + partial) / lifetime, 0.0F, 1.0F);
        return Math.min(240, block + (int) (progress * 240.0F)) | sky << 16;
    }

    @Override
    public ParticleRenderType getRenderType() {
        return ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT;
    }

    public static final class Provider implements ParticleProvider<SimpleParticleType> {
        private final SpriteSet sprites;

        public Provider(SpriteSet sprites) {
            this.sprites = sprites;
        }

        @Override
        public Particle createParticle(SimpleParticleType type, ClientLevel level, double x, double y, double z,
                double normal, double sourceId, double unused) {
            NailHoleParticle particle = new NailHoleParticle(level, x, y, z, Direction.from3DDataValue((int) normal),
                    sprites);
            if (level.getEntity((int) sourceId) instanceof NailHoleEntity hole) {
                particle.source = hole;
            }
            return particle;
        }
    }
}
