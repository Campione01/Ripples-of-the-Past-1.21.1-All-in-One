package rotp.addons.tusk.client.particle;

import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleProvider;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.client.particle.TextureSheetParticle;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import rotp.addons.tusk.client.fx.PixelFx;
import rotp.addons.tusk.entity.NailHoleEntity;

/**
 * The dark swirl rising out of a hole (0.8.0 HoleVortexParticle): two arcs on a tilting, slightly elliptic frame,
 * squashed toward the surface and widened with the hole. Each arc is rasterised on a pixel grid in its own plane,
 * two cells thick in its middle and one at its ends, instead of 0.8.0's smooth taper.
 */
public final class HoleVortexParticle extends TextureSheetParticle {
    private static final float DARK_R = 0.012F;
    private static final float DARK_G = 0.009F;
    private static final float DARK_B = 0.016F;
    private final NailHoleEntity source;
    private final float riseSpeed;
    private final Quaternionf frame = new Quaternionf();
    private final Vector3f corner = new Vector3f();
    private final float phase;
    private final float phase2;
    private final float startRadius;
    private final float endRadius;
    private final float ellipse;
    private final float spin;
    private final float cell;
    private float planarScale = 1.0F;

    private HoleVortexParticle(ClientLevel level, NailHoleEntity source, SpriteSet sprites) {
        super(level, source.getX(), source.getY(), source.getZ(), 0.0, 0.0, 0.0);
        this.source = source;
        pickSprite(sprites);
        riseSpeed = 0.025F + random.nextFloat() * 0.002F;
        xd = yd = zd = 0.0;
        friction = 1.0F;
        gravity = 0.0F;
        hasPhysics = false;
        lifetime = 18;
        setSize(1.0F, 1.0F);
        phase = random.nextFloat() * (float) (Math.PI * 2);
        phase2 = random.nextFloat() * (float) (Math.PI * 2);
        startRadius = 0.035F + random.nextFloat() * 0.008F;
        endRadius = 0.35F + random.nextFloat() * 0.01F;
        ellipse = 0.88F + random.nextFloat() * 0.12F;
        spin = 0.75F + random.nextFloat() * 0.2F;
        cell = PixelFx.gridFor(endRadius);
    }

    @Override
    public ParticleRenderType getRenderType() {
        return ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT;
    }

    @Override
    public int getLightColor(float partial) {
        return 0xF000F0;
    }

    @Override
    public void tick() {
        if (source.isRemoved()) {
            remove();
            return;
        }
        super.tick();
        if (age >= lifetime) {
            remove();
            return;
        }
        Direction n = source.getSurfaceNormal();
        double lift = (0.035 + age * riseSpeed) * 2.0 / 3.0;
        Vec3 anchor = source.vortexAnchor(1.0F);
        setPos(anchor.x + n.getStepX() * lift, anchor.y + n.getStepY() * lift, anchor.z + n.getStepZ() * lift);
    }

    @Override
    public void render(VertexConsumer consumer, Camera camera, float partial) {
        if (source.isRemoved()) {
            return;
        }
        planarScale = source.visualWidth(partial);
        float time = age + partial;
        float p = Math.min(1.0F, time / lifetime);
        float fade = Math.max(0.0F, (p - 0.6F) / 0.4F);
        float alpha = PixelFx.stepAlpha(1.0F - fade * fade * (3.0F - 2.0F * fade));
        if (alpha <= 0.0F) {
            return;
        }
        float jitter = 1.0F + 0.035F * (float) Math.sin(time * 1.9F + phase) + 0.015F * (float) Math.sin(time * 3.1F + phase2);
        float radius = (startRadius + (endRadius - startRadius) * (float) Math.pow(p, 0.65)) * jitter;
        float tilt = (float) Math.toRadians(8.0 + 26.0 * (0.5 + 0.5 * Math.sin(time * 0.35 + phase2)));
        float axis = phase + time * 0.27F + 0.25F * (float) Math.sin(time * 0.43 + phase2);
        Direction normal = source.getSurfaceNormal();
        frame.set(normal.getRotation()).rotateAxis(tilt, (float) Math.cos(axis), 0.0F, (float) Math.sin(axis));
        Vec3 eye = camera.getPosition();
        Vec3 anchor = source.vortexAnchor(partial);
        double lift = (0.035 + time * riseSpeed) * 2.0 / 3.0;
        float x = (float) (anchor.x + normal.getStepX() * lift - eye.x);
        float y = (float) (anchor.y + normal.getStepY() * lift - eye.y);
        float z = (float) (anchor.z + normal.getStepZ() * lift - eye.z);
        float rotation = phase + time * spin;
        float u = (sprite.getU0() + sprite.getU1()) * 0.5F;
        float v = (sprite.getV0() + sprite.getV1()) * 0.5F;
        for (int arc = 0; arc < 2; arc++) {
            float start = rotation + arc * (float) Math.PI + 0.15F * (float) Math.sin(time * 0.4 + phase2 + arc);
            float length = arc == 0 ? 2.65F : 2.35F;
            float thick = arc == 0 ? cell : cell * 0.82F;
            stroke(consumer, x, y, z, normal, radius, cell * 0.5F, start, length * 0.2F, u, v, alpha);
            stroke(consumer, x, y, z, normal, radius, thick, start + length * 0.2F, length * 0.6F, u, v, alpha);
            stroke(consumer, x, y, z, normal, radius, cell * 0.5F, start + length * 0.8F, length * 0.2F, u, v, alpha);
        }
    }

    private void stroke(VertexConsumer consumer, float x, float y, float z, Direction normal, float radius,
            float halfWidth, float start, float length, float u, float v, float alpha) {
        // Both windings: back-face culling keeps exactly one, whichever side the camera is on.
        PixelFx.arcCells(radius, halfWidth, start, length, cell, (cx, cy) -> {
            vertex(consumer, x, y, z, normal, cx, cy, u, v, alpha);
            vertex(consumer, x, y, z, normal, cx + cell, cy, u, v, alpha);
            vertex(consumer, x, y, z, normal, cx + cell, cy + cell, u, v, alpha);
            vertex(consumer, x, y, z, normal, cx, cy + cell, u, v, alpha);
            vertex(consumer, x, y, z, normal, cx, cy + cell, u, v, alpha);
            vertex(consumer, x, y, z, normal, cx + cell, cy + cell, u, v, alpha);
            vertex(consumer, x, y, z, normal, cx + cell, cy, u, v, alpha);
            vertex(consumer, x, y, z, normal, cx, cy, u, v, alpha);
        });
    }

    /** One cell corner: 0.8.0's ellipse, a third of the frame's height flattened, then the hole's width. */
    private void vertex(VertexConsumer consumer, float x, float y, float z, Direction normal, float px, float py,
            float u, float v, float alpha) {
        Vector3f q = corner.set(px, 0.0F, py * ellipse).rotate(frame);
        float nx = normal.getStepX();
        float ny = normal.getStepY();
        float nz = normal.getStepZ();
        float height = (q.x * nx + q.y * ny + q.z * nz) / 3.0F;
        q.add(-nx * height, -ny * height, -nz * height);
        float normalPart = q.x * nx + q.y * ny + q.z * nz;
        q.mul(planarScale).add(nx * normalPart * (1.0F - planarScale), ny * normalPart * (1.0F - planarScale),
                nz * normalPart * (1.0F - planarScale));
        consumer.addVertex(x + q.x, y + q.y, z + q.z).setUv(u, v).setColor(DARK_R, DARK_G, DARK_B, alpha)
                .setLight(0xF000F0);
    }

    public static final class Provider implements ParticleProvider<SimpleParticleType> {
        private final SpriteSet sprites;

        public Provider(SpriteSet sprites) {
            this.sprites = sprites;
        }

        @Override
        public Particle createParticle(SimpleParticleType type, ClientLevel level, double x, double y, double z,
                double normal, double sourceId, double unused) {
            return level.getEntity((int) sourceId) instanceof NailHoleEntity hole
                    ? new HoleVortexParticle(level, hole, sprites) : null;
        }
    }
}
